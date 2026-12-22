package dev.ossphone.music;

import com.sun.jna.Function;
import com.sun.jna.NativeLibrary;
import dev.ossphone.web.HelperProcess;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Controls whatever plays on this computer, the way the media keys of a keyboard do: Windows and macOS hand the command
 * to the program that played last. Which one that is, and what it plays, is not known here.
 */
public final class MediaRemote {
   public enum Command { TOGGLE, NEXT, PREVIOUS, LOUDER, QUIETER, MUTE }

   private static final Logger LOGGER = LoggerFactory.getLogger("ossphone-music");
   private static final int KEY_UP = 2;
   private static final int VOLUME_STEP = 6;
   /** One after the other, and never on the game's own thread. */
   private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> Thread.ofPlatform().daemon(true).name("ossphone-media-remote").unstarted(r));
   private static volatile boolean failed;

   private MediaRemote() {
   }

   public static void send(Command c) {
      WORKER.execute(() -> {
         try {
            if (HelperProcess.WINDOWS) {
               windows(c);
            } else if (HelperProcess.MAC) {
               mac(c);
            } else {
               linux(c);
            }

            failed = false;
         } catch (IOException | InterruptedException | RuntimeException | LinkageError e) {
            LOGGER.warn("A media command did not work: {}", e.toString());
            failed = true;
         }
      });
   }

   /** The last command could not be given on this computer. */
   public static boolean failed() {
      return failed;
   }

   private static void windows(Command c) {
      int key = switch (c) {
         case TOGGLE -> 0xB3;
         case NEXT -> 0xB0;
         case PREVIOUS -> 0xB1;
         case LOUDER -> 0xAF;
         case QUIETER -> 0xAE;
         case MUTE -> 0xAD;
      };
      Function press = NativeLibrary.getInstance("user32").getFunction("keybd_event", Function.ALT_CONVENTION);
      // A step of the volume key is 2 of 100.
      int times = c == Command.LOUDER || c == Command.QUIETER ? VOLUME_STEP / 2 : 1;
      for (int i = 0; i < times; i++) {
         press.invokeVoid(new Object[]{(byte)key, (byte)0, 0, null});
         press.invokeVoid(new Object[]{(byte)key, (byte)0, KEY_UP, null});
      }
   }

   private static void mac(Command c) throws IOException, InterruptedException {
      switch (c) {
         case TOGGLE -> macCommand(2);
         case NEXT -> macCommand(4);
         case PREVIOUS -> macCommand(5);
         case MUTE -> run(List.of("osascript", "-e", "set volume output muted (not (output muted of (get volume settings)))"));
         default -> run(List.of("osascript", "-e", "set volume output volume ((output volume of (get volume settings)) "
            + (c == Command.LOUDER ? "+ " : "- ") + VOLUME_STEP + ")"));
      }
   }

   private static void macCommand(int number) throws IOException {
      Function send = NativeLibrary.getInstance("/System/Library/PrivateFrameworks/MediaRemote.framework/MediaRemote").getFunction("MRMediaRemoteSendCommand");
      if ((send.invokeInt(new Object[]{number, null}) & 0xFF) == 0) {
         throw new IOException("macOS refused");
      }
   }

   private static void linux(Command c) throws IOException, InterruptedException {
      run(switch (c) {
         case TOGGLE -> List.of("playerctl", "play-pause");
         case NEXT -> List.of("playerctl", "next");
         case PREVIOUS -> List.of("playerctl", "previous");
         case LOUDER -> List.of("pactl", "set-sink-volume", "@DEFAULT_SINK@", "+" + VOLUME_STEP + "%");
         case QUIETER -> List.of("pactl", "set-sink-volume", "@DEFAULT_SINK@", "-" + VOLUME_STEP + "%");
         case MUTE -> List.of("pactl", "set-sink-mute", "@DEFAULT_SINK@", "toggle");
      });
   }

   private static void run(List<String> command) throws IOException, InterruptedException {
      Process p = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
      if (!p.waitFor(5L, TimeUnit.SECONDS)) {
         p.destroy();
         throw new IOException(command.get(0) + " takes too long");
      } else if (p.exitValue() != 0) {
         throw new IOException(command.get(0) + " ended with " + p.exitValue());
      }
   }
}
