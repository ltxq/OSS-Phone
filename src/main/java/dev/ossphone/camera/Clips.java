package dev.ossphone.camera;

import com.google.gson.JsonObject;
import dev.ossphone.OssPhone;
import dev.ossphone.comms.Comms;
import dev.ossphone.comms.LocalHttp;
import dev.ossphone.comms.PagePipe;
import dev.ossphone.os.Device;
import dev.ossphone.os.PhotoRoll;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import net.minecraft.client.Minecraft;

/**
 * Records videos and time-lapses (MP4). The pictures go to the page that also makes the calls: the browser there has a
 * video encoder, so nothing has to be downloaded for it.
 */
public final class Clips {
   public enum State { IDLE, RECORDING, SAVING }

   public static final int MOST_SECS = 180;
   /** Pictures a second; a computer that does not manage them, or a zoomed picture, may get half of that. */
   public static final int FPS = 60;
   /** A time-lapse takes this many pictures a second, and shows 24 of them in one. */
   private static final int LAPSE_TAKEN = 2;
   private static final int LAPSE_FPS = 24;
   /** Pictures between the camera and the encoder; more than these would only fill the memory. */
   private static final int MOST_UNDER = 16;
   private static final int LAPSE_MOST = MOST_SECS * LAPSE_FPS;
   /** For a picture of 720 x 960; a larger one gets more, but three minutes still have to fit into {@link #MOST_BYTES}. */
   private static final int BITRATE = 9_000_000;
   private static final int MOST_BITRATE = 11_500_000;
   /** Pixels in a picture, and in one that is cut out of the frame 60 times a second for a zoomed video. */
   private static final double MOST_PIXELS = 1_400_000.0;
   private static final double MOST_CUT = 1_900_000.0;
   private static final int MOST_BYTES = 260 << 20;
   private static final long SAVE_MS = 90_000L;
   private static final Clips INSTANCE = new Clips();

   private volatile State state = State.IDLE;
   private boolean lapse;
   private float aspect;
   private int w;
   private int h;
   private Supplier<Float> zoom;
   private UnaryOperator<BufferedImage> look;
   private long began;
   private long beganNano;
   private volatile long lastFrame;
   private volatile int fps;
   private final Speed speed = new Speed(FPS);
   private final java.util.concurrent.atomic.AtomicInteger under = new java.util.concurrent.atomic.AtomicInteger();
   private volatile int frames;
   private int taken;
   private CompletableFuture<Void> line = CompletableFuture.completedFuture(null);
   private volatile long lastTime;
   private GameSound sound;
   private BufferedImage first;
   private volatile byte[] file;
   private String fileUrl;
   private String soundUrl;
   private long savingSince;
   private volatile String message;
   private volatile long messageAt;
   private volatile BufferedImage thumb;
   private volatile Path saved;

   private Clips() {
   }

   public static Clips get() {
      return INSTANCE;
   }

   public State state() {
      return this.state;
   }

   public boolean lapse() {
      return this.lapse;
   }

   /** How long the video is up to now. */
   public double secs() {
      return this.lapse ? (double)this.frames / LAPSE_FPS : this.lastTime / 1.0E6;
   }

   /** How long it has been recording. */
   public long recordingFor() {
      return System.currentTimeMillis() - this.began;
   }

   /** What there is to say about the last one, for a few seconds. */
   public String message() {
      return System.currentTimeMillis() - this.messageAt < 3500L ? this.message : null;
   }

   public BufferedImage takeThumb() {
      BufferedImage t = this.thumb;
      this.thumb = null;
      return t;
   }

   /** The newest video. */
   public Path saved() {
      return this.saved;
   }

   private void say(String text) {
      this.message = text;
      this.messageAt = System.currentTimeMillis();
   }

   /** {@code look} changes every picture; {@code zoom} is asked for each. */
   public synchronized boolean start(float aspect, boolean lapse, boolean mic, Supplier<Float> zoom, UnaryOperator<BufferedImage> look) {
      if (this.state != State.IDLE) {
         return false;
      }

      if (!Comms.get().pageReady()) {
         this.say(Comms.get().net() == Comms.Net.NO_BROWSER ? "Video needs Chrome or Edge" : "Not ready yet, try again");
         return false;
      }

      this.lapse = lapse;
      this.aspect = aspect;
      // Even numbers: the encoder takes no others.
      var window = Minecraft.getInstance().getWindow();
      // As many pixels as the game shows of it, and no more than an encoder does in time.
      double there = Math.min(window.getWidth(), window.getHeight() * (double)aspect);
      double wide = Math.max(aspect < 1.0F ? 720.0 : 1280.0, Math.min(there, Math.sqrt(MOST_PIXELS * aspect)));
      this.w = (int)Math.round(wide / 2.0) * 2;
      this.h = Math.round(this.w / aspect / 2.0F) * 2;
      this.mic = mic && !lapse;

      this.zoom = zoom;
      this.look = look;
      this.frames = 0;
      this.taken = 0;
      this.line = CompletableFuture.completedFuture(null);
      this.lastTime = 0L;
      this.lastFrame = 0L;
      this.first = null;
      this.message = null;
      this.began = System.currentTimeMillis();
      this.beganNano = System.nanoTime();
      this.fps = lapse ? LAPSE_TAKEN : FPS;
      this.speed.restart();
      this.under.set(0);
      this.sound = null;
      this.state = State.RECORDING;
      Comms.get().page("pp.filmStart", this.w, this.h, lapse ? LAPSE_FPS : FPS, Math.min(MOST_BITRATE, Math.round(BITRATE * (this.w * (float)this.h / 691200.0F))), this.mic);
      Device.get().film(this.film);
      if (!lapse) {
         GameSound s = new GameSound();
         this.sound = s;
         Minecraft.getInstance().execute(s::start);
      }

      return true;
   }

   private volatile boolean mic;

   /** The player's voice is recorded as well. */
   public boolean mic() {
      return this.mic;
   }

   /** Switches the microphone on or off while it records. */
   public synchronized void mic(boolean on) {
      if (this.state == State.RECORDING && !this.lapse && this.mic != on) {
         this.mic = on;
         Comms.get().page("pp.filmMic", on);
      }
   }

   /** How many pixels a zoomed picture brings back from the graphics card. */
   private double cut() {
      double high = Math.min(this.h * (double)this.zoom.get(), Minecraft.getInstance().getWindow().getHeight());
      return high * high * this.w / this.h;
   }

   private final Device.Film film = new Device.Film() {
      @Override
      public java.util.function.Consumer<BufferedImage> next(long at, double pace) {
         return Clips.this.next(at, pace);
      }

      @Override
      public int fps() {
         return Clips.this.fps > 30 && Clips.this.cut() > MOST_CUT ? 30 : Clips.this.fps;
      }

      @Override
      public int width() {
         return Clips.this.w;
      }

      @Override
      public int height() {
         return Clips.this.h;
      }
   };

   /** Render thread. The pictures are worked on at the same time; only the sending is one after the other, as they were taken. */
   private synchronized java.util.function.Consumer<BufferedImage> next(long at, double pace) {
      if (this.state != State.RECORDING) {
         return null;
      }

      if (!this.lapse) {
         this.fps = this.speed.next(at, pace);
      }

      this.lastFrame = System.currentTimeMillis();
      if (this.under.get() >= MOST_UNDER) {
         return null;
      }

      this.under.incrementAndGet();
      long time = this.lapse ? this.taken * 1_000_000L / LAPSE_FPS : Math.max(0L, at - this.beganNano) / 1000L;
      this.taken++;
      CompletableFuture<Void> before = this.line;
      CompletableFuture<Void> mine = new CompletableFuture<>();
      // One that never comes back must not hold up the others for good.
      this.line = mine.completeOnTimeout(null, 2L, java.util.concurrent.TimeUnit.SECONDS);
      return image -> {
         try {
            this.send(image, time, before);
         } finally {
            this.under.decrementAndGet();
            mine.complete(null);
         }

         if (this.lapse ? this.frames >= LAPSE_MOST : time >= MOST_SECS * 1_000_000L) {
            this.stop();
         }
      };
   }

   private void send(BufferedImage all, long time, CompletableFuture<Void> before) {
      BufferedImage img = all.getWidth() == this.w && all.getHeight() == this.h && this.zoom.get() == 1.0F ? all
         : Looks.cut(all, Looks.middle(all.getWidth(), all.getHeight(), this.aspect, this.zoom.get()), this.w, this.h);
      img = this.look.apply(img);
      byte[] colours = Comms.i420(img);
      before.join();
      synchronized (this) {
         if (this.state != State.RECORDING || this.frames > 0 && time <= this.lastTime) {
            return;
         }

         if (this.first == null) {
            this.first = img;
         }

         if (!Comms.get().http().pipe().send(PagePipe.Kind.FILM, colours, this.w, this.h, time)) {
            // The page is much too busy.
            return;
         }

         this.frames++;
         this.lastTime = time;
      }
   }

   /** Ends the recording; the video is saved a moment later. */
   public synchronized void stop() {
      if (this.state != State.RECORDING) {
         return;
      }

      Device.get().film(null);
      GameSound s = this.sound;
      this.sound = null;
      this.state = State.SAVING;
      this.savingSince = System.currentTimeMillis();
      double secs = this.lapse ? (double)this.frames / LAPSE_FPS : this.lastTime / 1.0E6 + 1.0 / this.fps;
      if (this.frames < 2) {
         if (s != null) {
            Minecraft.getInstance().execute(s::stop);
         }

         Comms.get().page("pp.filmDrop");
         this.state = State.IDLE;
         this.say("Too short");
         return;
      }

      Minecraft.getInstance().execute(() -> {
         if (s != null) {
            s.stop();
         }

         Thread.ofVirtual().start(() -> this.finish(s, secs));
      });
   }

   private void finish(GameSound s, double secs) {
      byte[] pcm = null;
      try {
         pcm = s == null ? null : s.mix(secs);
      } catch (RuntimeException | OutOfMemoryError e) {
         OssPhone.LOGGER.warn("OSS Phone: a video without its sound", e);
      }

      synchronized (this) {
         if (this.state != State.SAVING) {
            return;
         }

         LocalHttp http = Comms.get().http();
         this.file = null;
         this.fileUrl = http.expectUpTo(MOST_BYTES, data -> {
            this.file = data;
            return true;
         });
         this.soundUrl = pcm == null ? "" : http.offer(pcm);
         Comms.get().page("pp.filmEnd", this.soundUrl, GameSound.RATE, this.fileUrl, this.frames);
      }
   }

   /** What the page says about it. */
   public void onPage(JsonObject o) {
      String s = o.get("s").getAsString();
      if (s.equals("done")) {
         byte[] data = this.file;
         BufferedImage pic = this.first;
         double secs = o.get("secs").getAsDouble();
         Thread.ofVirtual().start(() -> this.write(data, pic, secs));
      } else if (s.equals("nomic")) {
         this.mic = false;
         this.say("Microphone unavailable");
      } else if (s.equals("error")) {
         OssPhone.LOGGER.warn("OSS Phone: no video: {}", o.get("m").getAsString());
         this.over("Couldn't save the video");
      }
   }

   private void write(byte[] data, BufferedImage pic, double secs) {
      try {
         if (data == null) {
            throw new IOException("it did not get here");
         }

         Path p = PhotoRoll.fresh("ossphone_", ".mp4");
         Files.write(p, data);
         PhotoRoll.remember(p, pic, secs);
         this.thumb = pic;
         this.saved = p;
         this.over("Saved to Photos");
      } catch (IOException | RuntimeException e) {
         OssPhone.LOGGER.warn("OSS Phone: could not save a video", e);
         this.over("Couldn't save the video");
      }
   }

   private synchronized void over(String text) {
      Device.get().film(null);
      Comms.get().http().forget(this.fileUrl);
      if (this.soundUrl != null && !this.soundUrl.isEmpty()) {
         Comms.get().http().forget(this.soundUrl);
      }

      GameSound s = this.sound;
      this.sound = null;
      if (s != null) {
         Minecraft.getInstance().execute(s::stop);
      }

      this.file = null;
      this.first = null;
      this.state = State.IDLE;
      this.say(text);
   }

   /** Game thread, every tick. */
   public void tick(Minecraft mc) {
      GameSound s = this.sound;
      if (s != null) {
         s.tick();
      }

      long now = System.currentTimeMillis();
      if (this.state == State.RECORDING && now - Math.max(this.began, this.lastFrame) > (this.lapse ? 2500L : 1500L)) {
         // The phone was put away, or the world is left.
         this.stop();
      } else if (this.state == State.SAVING && now - this.savingSince > SAVE_MS) {
         this.over("Couldn't save the video");
      }
   }
}
