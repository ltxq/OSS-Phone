package dev.ossphone.music;

import dev.ossphone.web.HelperProcess;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The Spotify app on this computer, seen and steered through the computer itself: no account, no password, nothing asked
 * of Spotify's service. Windows has it in its media sessions, macOS lets programs ask the app, on Linux playerctl does it.
 * Looked at only while the phone shows it.
 */
public final class Spotify {
   /** @param nanos when {@code at} (seconds) was true  @param picture where the cover is, if it is not told otherwise
    * @param told when the app itself last said where it is, in milliseconds of the clock */
   public record Now(NowPlaying.State state, String title, String artist, String album, double duration, double at, long nanos, boolean shuffle, MusicPlayer.Repeat repeat, String picture, long told) {
      public boolean open() {
         return this.state != NowPlaying.State.OFF && !this.title.isEmpty();
      }

      public boolean playing() {
         return this.state == NowPlaying.State.PLAYING;
      }

      /** Seconds; between two looks it goes on by itself. */
      public double time(long now) {
         double t = this.at + (this.playing() ? Math.max(0L, now - this.nanos) / 1.0E9 : 0.0);
         return this.duration > 0.0 ? Math.min(t, this.duration) : t;
      }

      boolean same(Now o) {
         return this.title.equals(o.title) && this.artist.equals(o.artist) && this.album.equals(o.album);
      }

      Now with(NowPlaying.State state, double at, long nanos, boolean shuffle, MusicPlayer.Repeat repeat) {
         return new Now(state, this.title, this.artist, this.album, this.duration, at, nanos, shuffle, repeat, this.picture, this.told);
      }
   }

   private interface Job {
      void run() throws IOException, InterruptedException;
   }

   static final Now NOTHING = new Now(NowPlaying.State.OFF, "", "", "", 0.0, 0.0, 0L, false, MusicPlayer.Repeat.OFF, "", 0L);
   private static final Logger LOGGER = LoggerFactory.getLogger("ossphone-music");
   private static final long WANTED_MS = 4000L;
   private static final long QUIET_NANOS = 3_000_000_000L;
   private static final long SETTLE_NANOS = 1_200_000_000L;
   private static final long STALE_MS = 12_000L;
   private static final int COVER = 440;
   private static final String CUT = "\u001f";
   private static final Spotify INSTANCE = new Spotify();

   private final LinkedBlockingQueue<Job> jobs = new LinkedBlockingQueue<>();
   private volatile Now now = NOTHING;
   private volatile BufferedImage cover;
   private volatile long wantedAt;
   private volatile int revision;
   private volatile long changed;
   private volatile boolean failed;
   private volatile boolean refused;
   /** What was asked for shows at once; what the app tells right after may still be from before. */
   private volatile long quietUntil = System.nanoTime();
   /** When the phone last moved the song in time, or stopped it. */
   private volatile long movedAt;
   private Thread worker;
   private WindowsMedia windows;
   private int looks;

   private Spotify() {
   }

   public static Spotify get() {
      return INSTANCE;
   }

   /** Called again and again while it is on the screen. */
   public Now now() {
      this.wantedAt = System.currentTimeMillis();
      synchronized (this) {
         if (this.worker == null) {
            this.worker = Thread.ofPlatform().daemon(true).name("ossphone-spotify").start(this::watch);
         }
      }

      return this.now;
   }

   public BufferedImage cover() {
      return this.cover;
   }

   /** The song did not just change: its length is its own by now, and not that of the one before. */
   public boolean settled() {
      return System.nanoTime() - this.changed > SETTLE_NANOS;
   }

   public int revision() {
      return this.revision;
   }

   /** The last command could not be given. */
   public boolean failed() {
      return this.failed;
   }

   /** macOS: the player said no when asked whether the game may talk to Spotify. */
   public boolean refused() {
      return this.refused;
   }

   // ------------------------------------------------------------ commands

   public void toggle() {
      Now n = this.now;
      boolean on = !n.playing();
      long t = System.nanoTime();
      this.movedAt = System.currentTimeMillis();
      this.show(n.with(on ? NowPlaying.State.PLAYING : NowPlaying.State.PAUSED, n.time(t), t, n.shuffle, n.repeat));
      this.jobs.add(() -> {
         if (HelperProcess.WINDOWS) {
            this.windows().play(on);
         } else if (HelperProcess.MAC) {
            mac(on ? "play" : "pause");
         } else {
            linux(on ? "play" : "pause");
         }
      });
   }

   public void next() {
      this.jobs.add(() -> {
         if (HelperProcess.WINDOWS) {
            this.windows().next();
         } else if (HelperProcess.MAC) {
            mac("next track");
         } else {
            linux("next");
         }
      });
   }

   public void previous() {
      this.jobs.add(() -> {
         if (HelperProcess.WINDOWS) {
            this.windows().previous();
         } else if (HelperProcess.MAC) {
            mac("previous track");
         } else {
            linux("previous");
         }
      });
   }

   public void seek(double seconds) {
      Now n = this.now;
      double to = Math.max(0.0, n.duration > 0.0 ? Math.min(seconds, n.duration) : seconds);
      this.movedAt = System.currentTimeMillis();
      this.show(n.with(n.state, to, System.nanoTime(), n.shuffle, n.repeat));
      this.jobs.add(() -> {
         if (HelperProcess.WINDOWS) {
            this.windows().seek(to);
         } else if (HelperProcess.MAC) {
            mac("set player position to " + String.format(Locale.ROOT, "%.2f", to));
         } else {
            linux("position", String.format(Locale.ROOT, "%.2f", to));
         }
      });
   }

   public void toggleShuffle() {
      Now n = this.now;
      boolean on = !n.shuffle;
      this.show(n.with(n.state, n.at, n.nanos, on, n.repeat));
      this.jobs.add(() -> {
         if (HelperProcess.WINDOWS) {
            this.windows().shuffle(on);
         } else if (HelperProcess.MAC) {
            mac("set shuffling to " + on);
         } else {
            linux("shuffle", on ? "On" : "Off");
         }
      });
   }

   public void nextRepeat() {
      Now n = this.now;
      // The Mac app only knows on and off.
      MusicPlayer.Repeat to = switch (n.repeat) {
         case OFF -> MusicPlayer.Repeat.ALL;
         case ALL -> HelperProcess.MAC ? MusicPlayer.Repeat.OFF : MusicPlayer.Repeat.ONE;
         case ONE -> MusicPlayer.Repeat.OFF;
      };
      this.show(n.with(n.state, n.at, n.nanos, n.shuffle, to));
      this.jobs.add(() -> {
         if (HelperProcess.WINDOWS) {
            this.windows().repeat(to);
         } else if (HelperProcess.MAC) {
            mac("set repeating to " + (to != MusicPlayer.Repeat.OFF));
         } else {
            linux("loop", to == MusicPlayer.Repeat.ONE ? "Track" : to == MusicPlayer.Repeat.ALL ? "Playlist" : "None");
         }
      });
   }

   private void show(Now n) {
      this.quietUntil = System.nanoTime() + QUIET_NANOS;
      this.now = n;
      this.revision++;
   }

   // ------------------------------------------------------------ looking

   private void watch() {
      long pause = 100L;
      while (true) {
         try {
            Job job = this.jobs.poll(pause, TimeUnit.MILLISECONDS);
            if (job != null) {
               this.failed = false;
               try {
                  job.run();
               } catch (IOException | RuntimeException | LinkageError e) {
                  LOGGER.warn("Spotify did not take a command: {}", e.toString());
                  this.failed = true;
                  this.quietUntil = System.nanoTime();
               }

               this.revision++;
               pause = 150L;
               continue;
            }

            if (System.currentTimeMillis() - this.wantedAt > WANTED_MS) {
               pause = 250L;
               continue;
            }

            this.seen(this.look());
            pause = !this.now.open() ? 1500L : HelperProcess.WINDOWS ? 500L : 1000L;
         } catch (InterruptedException e) {
            return;
         } catch (IOException | RuntimeException | LinkageError e) {
            LOGGER.info("Spotify can't be seen here: {}", e.toString());
            this.windows = null;
            this.seen(NOTHING);
            pause = 5000L;
         }
      }
   }

   private void seen(Now seen) {
      Now was = this.now;
      boolean other = !seen.same(was);
      Now n = other ? seen : fresh(seen, was, this.movedAt, System.currentTimeMillis());
      if (!other && System.nanoTime() - this.quietUntil < 0L) {
         boolean done = n.state == was.state && n.shuffle == was.shuffle && n.repeat == was.repeat && Math.abs(n.time(n.nanos) - was.time(n.nanos)) < 2.0;
         if (!done) {
            return;
         }

         this.quietUntil = System.nanoTime();
      }

      this.now = n;
      if (other) {
         this.cover = null;
         this.looks = 0;
         this.changed = System.nanoTime();
      }

      // The picture may come later than the name, and until then be the one of the song before.
      if (n.open() && (this.looks == 0 || this.looks == 3 || this.looks == 8)) {
         this.loadCover(n);
      }

      this.looks++;
      if (other || n.state != was.state || n.shuffle != was.shuffle || n.repeat != was.repeat || Math.abs(n.time(n.nanos) - was.time(n.nanos)) > 0.3) {
         this.revision++;
      }
   }

   /** Windows may go on for seconds with the place from before the phone moved it: until the app says it anew, the phone knows better. */
   static Now fresh(Now seen, Now was, long movedAt, long ms) {
      return seen.told <= movedAt && ms - movedAt < STALE_MS ? seen.with(seen.state, was.time(seen.nanos), seen.nanos, seen.shuffle, seen.repeat) : seen;
   }

   private void loadCover(Now n) {
      try {
         byte[] data = HelperProcess.WINDOWS ? this.windows().cover() : this.looks == 0 ? fetched(n.picture) : null;
         BufferedImage read = data == null ? null : ImageIO.read(new ByteArrayInputStream(data));
         if (read != null) {
            this.cover = square(read);
            this.revision++;
         }
      } catch (IOException | RuntimeException e) {
         // Without a cover, then.
      }
   }

   /** Windows gets it on a square with Spotify's name below: only the cover itself is taken. */
   static BufferedImage square(BufferedImage from) {
      int x = 0;
      int y = 0;
      int size = Math.min(from.getWidth(), from.getHeight());
      if (HelperProcess.WINDOWS && from.getWidth() == 300 && from.getHeight() == 300 && from.getColorModel().hasAlpha() && from.getRGB(4, 150) >>> 24 == 0 && from.getRGB(295, 150) >>> 24 == 0) {
         x = 33;
         size = 234;
      }

      BufferedImage to = new BufferedImage(COVER, COVER, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = to.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
      g.drawImage(from, 0, 0, COVER, COVER, x, y, x + size, y + size, null);
      g.dispose();
      return to;
   }

   private WindowsMedia windows() throws IOException {
      if (this.windows == null) {
         this.windows = new WindowsMedia(System.getProperty("ossphone.spotify", "spotify"));
      }

      return this.windows;
   }

   private Now look() throws IOException, InterruptedException {
      if (HelperProcess.WINDOWS) {
         return this.windows().look();
      }

      if (this.refused) {
         return NOTHING;
      }

      return HelperProcess.MAC ? parse(this.askMac(), 1000.0, 1.0) : parse(run(LINUX), 1.0E6, 1.0E6);
   }

   /** What macOS and Linux tell: nine parts. {@code length} and {@code place}: how many of theirs make a second. */
   static Now parse(String said, double length, double place) {
      // Not strip(): that would take the cuts at the end away, too.
      String[] s = said.replaceAll("[\\r\\n]", "").split(CUT, -1);
      if (s.length < 9) {
         return NOTHING;
      }

      NowPlaying.State state = switch (s[0].toLowerCase(Locale.ROOT)) {
         case "playing" -> NowPlaying.State.PLAYING;
         case "paused" -> NowPlaying.State.PAUSED;
         default -> NowPlaying.State.OFF;
      };
      MusicPlayer.Repeat repeat = switch (s[7].toLowerCase(Locale.ROOT)) {
         case "true", "playlist" -> MusicPlayer.Repeat.ALL;
         case "track" -> MusicPlayer.Repeat.ONE;
         default -> MusicPlayer.Repeat.OFF;
      };
      return new Now(state, s[1], s[2], s[3], number(s[4]) / length, number(s[5]) / place, System.nanoTime(), s[6].equalsIgnoreCase("true"), repeat, s[8], System.currentTimeMillis());
   }

   /** A Mac writes numbers the way its owner does: 12,5. */
   private static double number(String s) {
      try {
         return Math.max(0.0, Double.parseDouble(s.strip().replace(',', '.')));
      } catch (NumberFormatException e) {
         return 0.0;
      }
   }

   private static final String APP = "application id \"com.spotify.client\"";
   private static final String ASK = "if " + APP + " is not running then return \"\"\ntell " + APP
      + "\nset c to character id 31\nset t to current track\nreturn (player state as text) & c & (name of t) & c & (artist of t) & c & (album of t) & c & (duration of t) & c & (player position) & c"
      + " & (shuffling) & c & (repeating) & c & (artwork url of t)\nend tell";
   private static final List<String> LINUX = List.of("playerctl", "--player=spotify", "metadata", "--format",
      "{{status}}" + CUT + "{{title}}" + CUT + "{{artist}}" + CUT + "{{album}}" + CUT + "{{mpris:length}}" + CUT + "{{position}}" + CUT + "{{shuffle}}" + CUT + "{{loop}}" + CUT + "{{mpris:artUrl}}");

   private String askMac() throws IOException, InterruptedException {
      String said = run(List.of("/usr/bin/osascript", "-e", ASK));
      if (said.contains("-1743")) {
         this.refused = true;
         LOGGER.info("The game may not talk to Spotify (System Settings, Privacy & Security, Automation)");
      }

      return said;
   }

   private static void mac(String what) throws IOException, InterruptedException {
      String said = run(List.of("/usr/bin/osascript", "-e", "tell " + APP + " to " + what));
      if (said.contains("error")) {
         throw new IOException(said);
      }
   }

   private static void linux(String... what) throws IOException, InterruptedException {
      List<String> all = new java.util.ArrayList<>(List.of("playerctl", "--player=spotify"));
      all.addAll(List.of(what));
      String said = run(all);
      if (!said.isBlank()) {
         throw new IOException(said.strip());
      }
   }

   private static String run(List<String> command) throws IOException, InterruptedException {
      Process p = new ProcessBuilder(command).redirectErrorStream(true).start();
      Thread guard = Thread.ofVirtual().start(() -> {
         try {
            // The Mac asks the player for leave the first time: that may take a while.
            if (!p.waitFor(60L, TimeUnit.SECONDS)) {
               p.destroy();
            }
         } catch (InterruptedException e) {
            // It ended by itself.
         }
      });
      try (var in = p.getInputStream()) {
         return new String(in.readNBytes(65536), StandardCharsets.UTF_8);
      } finally {
         guard.interrupt();
         p.destroy();
      }
   }

   private static byte[] fetched(String url) throws IOException {
      try {
         return fetch(url);
      } catch (InterruptedException e) {
         Thread.currentThread().interrupt();
         return null;
      }
   }

   private static byte[] fetch(String url) throws IOException, InterruptedException {
      if (!url.startsWith("https://i.scdn.co/")) {
         return null;
      }

      try (dev.ossphone.web.Once http = new dev.ossphone.web.Once(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(6L)))) {
         HttpResponse<byte[]> r = http.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(8L)).build(), HttpResponse.BodyHandlers.ofByteArray());
         return r.statusCode() == 200 ? r.body() : null;
      }
   }
}
