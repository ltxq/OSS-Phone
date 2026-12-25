package dev.ossphone.music;

import com.sun.jna.Function;
import com.sun.jna.Memory;
import com.sun.jna.NativeLibrary;
import com.sun.jna.Pointer;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.win32.StdCallLibrary;
import dev.ossphone.web.HelperProcess;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * What the Spotify app on this computer plays, asked of the computer itself and never of Spotify's service: macOS lets
 * programs ask the app (the player is asked once whether the game may), Windows shows the song in the title of the
 * app's window, and on Linux playerctl knows. Looked at only while somebody wants to know.
 */
public final class NowPlaying {
   public enum State { OFF, PAUSED, PLAYING }

   /** @param title empty if only the state is known */
   public record Song(State state, String title, String artist) {
   }

   private static final Logger LOGGER = LoggerFactory.getLogger("ossphone-music");
   private static final Song NOTHING = new Song(State.OFF, "", "");
   private static final long WANTED_MS = 5000L;
   private static final String TAB = "\t";
   private static volatile Song now = NOTHING;
   private static volatile long wantedAt;
   private static volatile boolean refused;
   private static volatile Process helper;
   private static Thread worker;

   private NowPlaying() {
   }

   /** Called again and again while it is wanted. */
   public static Song get() {
      wantedAt = System.currentTimeMillis();
      if (worker == null) {
         synchronized (NowPlaying.class) {
            if (worker == null) {
               worker = Thread.ofPlatform().daemon(true).name("ossphone-now-playing").unstarted(NowPlaying::watch);
               worker.start();
               Runtime.getRuntime().addShutdownHook(new Thread(NowPlaying::end, "ossphone-now-playing-end"));
            }
         }
      }

      return now;
   }

   /** macOS: the player said no when asked whether the game may look at Spotify. */
   public static boolean refused() {
      return refused;
   }

   private static boolean wanted() {
      return System.currentTimeMillis() - wantedAt < WANTED_MS;
   }

   private static void end() {
      Process p = helper;
      if (p != null) {
         p.destroy();
      }
   }

   private static void watch() {
      long pause = 1000L;
      while (true) {
         try {
            Thread.sleep(pause);
            if (!wanted()) {
               now = NOTHING;
               continue;
            }

            if (HelperProcess.WINDOWS) {
               now = Windows.look();
            } else if (HelperProcess.MAC) {
               pause = mac();
            } else {
               pause = linux();
            }
         } catch (InterruptedException e) {
            return;
         } catch (IOException | RuntimeException | LinkageError e) {
            LOGGER.info("What plays can't be seen here: {}", e.toString());
            now = NOTHING;
            pause = 60_000L;
         }
      }
   }

   // ------------------------------------------------------------ programs that say it line by line

   /** Reads until it ends or nobody wants to know any more. Returns how it ended; what else it said is in {@code rest}. */
   private static int follow(List<String> command, StringBuilder rest) throws IOException, InterruptedException {
      Process p = new ProcessBuilder(command).redirectErrorStream(true).start();
      helper = p;
      // Whether it is still wanted has to be seen while the program says nothing, too.
      Thread guard = Thread.ofVirtual().start(() -> {
         try {
            while (wanted()) {
               Thread.sleep(1000L);
            }

            p.destroy();
         } catch (InterruptedException e) {
            // It ended by itself.
         }
      });
      try (BufferedReader in = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
         for (String l = in.readLine(); l != null; l = in.readLine()) {
            String[] s = l.split(TAB, -1);
            if (s.length >= 3) {
               State state = switch (s[0].toLowerCase(java.util.Locale.ROOT)) {
                  case "playing" -> State.PLAYING;
                  case "paused" -> State.PAUSED;
                  default -> State.OFF;
               };
               now = new Song(state, s[1], s[2]);
            } else if (rest.length() < 500) {
               rest.append(l).append(' ');
            }
         }
      } catch (IOException e) {
         // Stopped in the middle of a line.
      } finally {
         guard.interrupt();
         p.destroy();
         helper = null;
         now = NOTHING;
      }

      return p.waitFor();
   }

   private static final String SPOTIFY = "application id \"com.spotify.client\"";
   /** Asks whether it runs, which starts nothing and needs no leave. */
   private static final String WAIT = "repeat 300 times\nif " + SPOTIFY + " is running then return\ndelay 2\nend repeat\nerror \"not yet\"";
   private static final String ASK = "repeat 1200 times\nif " + SPOTIFY + " is not running then return\ntell " + SPOTIFY
      + "\nset s to player state as text\nset t to \"\"\nset a to \"\"\ntry\nset t to name of current track\nset a to artist of current track\nend try\nend tell\n"
      + "log s & tab & t & tab & a\ndelay 1\nend repeat";

   private static long mac() throws IOException, InterruptedException {
      if (refused) {
         return 60_000L;
      }

      StringBuilder said = new StringBuilder();
      if (follow(List.of("/usr/bin/osascript", "-e", WAIT), said) != 0) {
         // Not there at all, or not started in ten minutes.
         return said.indexOf("not yet") >= 0 || !wanted() ? 1000L : 60_000L;
      }

      said.setLength(0);
      if (wanted() && follow(List.of("/usr/bin/osascript", "-e", ASK), said) != 0 && said.indexOf("-1743") >= 0) {
         refused = true;
         LOGGER.info("The game may not look at Spotify (System Settings, Privacy & Security, Automation)");
      }

      return 1000L;
   }

   private static long linux() throws IOException, InterruptedException {
      follow(List.of("playerctl", "--player=spotify", "--follow", "metadata", "--format", "{{status}}" + TAB + "{{title}}" + TAB + "{{artist}}"), new StringBuilder());
      return 3000L;
   }

   // ------------------------------------------------------------ Windows

   /** The app's window is called "Artist - Song" while it plays, and "Spotify" with its plan after it while it doesn't. */
   private static final class Windows {
      private interface Each extends StdCallLibrary.StdCallCallback {
         boolean callback(Pointer window, Pointer data);
      }

      private static final int LOOK = 0x1000;

      static Song look() {
         NativeLibrary user = NativeLibrary.getInstance("user32");
         NativeLibrary kernel = NativeLibrary.getInstance("kernel32");
         Function thread = user.getFunction("GetWindowThreadProcessId", Function.ALT_CONVENTION);
         Function title = user.getFunction("GetWindowTextW", Function.ALT_CONVENTION);
         Function kind = user.getFunction("GetClassNameW", Function.ALT_CONVENTION);
         Song[] found = {NOTHING};
         Each each = (window, data) -> {
            Memory text = new Memory(1024L);
            // Only the windows that could be it are asked whose they are.
            kind.invokeInt(new Object[]{window, text, 500});
            if (!text.getWideString(0L).startsWith("Chrome_WidgetWin")) {
               return true;
            }

            int n = title.invokeInt(new Object[]{window, text, 500});
            String s = n <= 0 ? "" : text.getWideString(0L);
            IntByReference id = new IntByReference();
            thread.invokeInt(new Object[]{window, id});
            if (s.isEmpty() || !spotify(kernel, id.getValue())) {
               return true;
            }

            int cut = s.indexOf(" - ");
            found[0] = s.startsWith("Spotify") ? new Song(State.PAUSED, "", "") : cut < 0 ? new Song(State.PLAYING, s, "") : new Song(State.PLAYING, s.substring(cut + 3), s.substring(0, cut));
            return found[0].state() != State.PLAYING;
         };
         user.getFunction("EnumWindows", Function.ALT_CONVENTION).invokeInt(new Object[]{each, null});
         return found[0];
      }

      private static boolean spotify(NativeLibrary kernel, int id) {
         Pointer p = kernel.getFunction("OpenProcess", Function.ALT_CONVENTION).invokePointer(new Object[]{LOOK, 0, id});
         if (p == null) {
            return false;
         }

         try {
            Memory path = new Memory(2080L);
            IntByReference size = new IntByReference(1030);
            int ok = kernel.getFunction("QueryFullProcessImageNameW", Function.ALT_CONVENTION).invokeInt(new Object[]{p, 0, path, size});
            return ok != 0 && path.getWideString(0L).toLowerCase(java.util.Locale.ROOT).endsWith("\\spotify.exe");
         } finally {
            kernel.getFunction("CloseHandle", Function.ALT_CONVENTION).invokeInt(new Object[]{p});
         }
      }
   }
}
