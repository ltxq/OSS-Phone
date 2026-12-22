package dev.ossphone.camera;

import com.google.gson.JsonObject;
import dev.ossphone.OssPhone;
import dev.ossphone.comms.Comms;
import dev.ossphone.comms.LocalHttp;
import dev.ossphone.comms.Pictures;
import dev.ossphone.os.Device;
import dev.ossphone.os.PhotoRoll;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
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
   public static final int FPS = 24;
   /** A time-lapse takes one picture in this time, and shows 24 of them in a second. */
   public static final long LAPSE_MS = 500L;
   private static final int LAPSE_MOST = MOST_SECS * FPS;
   private static final int BITRATE = 5_000_000;
   private static final int MOST_BYTES = 200 << 20;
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
   private long lastFrame;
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
      return this.lapse ? (double)this.frames / FPS : this.lastTime / 1.0E6;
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
   public synchronized boolean start(float aspect, boolean lapse, Supplier<Float> zoom, UnaryOperator<BufferedImage> look) {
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
      if (aspect < 1.0F) {
         this.w = 720;
         this.h = Math.round(720 / aspect / 2.0F) * 2;
      } else {
         this.w = 1280;
         this.h = Math.round(1280 / aspect / 2.0F) * 2;
      }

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
      this.sound = null;
      this.state = State.RECORDING;
      Comms.get().page("pp.filmStart", this.w, this.h, FPS, BITRATE);
      Device.get().film(this::frame, (int)(Math.max(this.h, 960)));
      if (!lapse) {
         GameSound s = new GameSound();
         this.sound = s;
         Minecraft.getInstance().execute(s::start);
      }

      return true;
   }

   /** Each on a thread of its own, some at the same time: only the sending is one after the other. */
   private void frame(BufferedImage all, long now) {
      CompletableFuture<Void> before;
      CompletableFuture<Void> mine = new CompletableFuture<>();
      long time;
      synchronized (this) {
         if (this.state != State.RECORDING || now <= this.lastFrame || this.lapse && this.taken > 0 && now - this.lastFrame < LAPSE_MS) {
            return;
         }

         time = this.lapse ? this.taken * 1_000_000L / FPS : Math.max(0L, now - this.began) * 1000L;
         this.taken++;
         this.lastFrame = now;
         before = this.line;
         this.line = mine;
      }

      try {
         this.send(all, time, before);
      } finally {
         mine.complete(null);
      }

      if (this.lapse ? this.frames >= LAPSE_MOST : time >= MOST_SECS * 1_000_000L) {
         this.stop();
      }
   }

   private void send(BufferedImage all, long time, CompletableFuture<Void> before) {

      BufferedImage img = Looks.cut(all, Looks.middle(all.getWidth(), all.getHeight(), this.aspect, this.zoom.get()), this.w, this.h);
      img = this.look.apply(img);
      try {
         String jpeg = Base64.getEncoder().encodeToString(Pictures.jpeg(img, 0.86F));
         before.join();
         synchronized (this) {
            if (this.state != State.RECORDING) {
               return;
            }

            if (this.first == null) {
               this.first = img;
            }

            Comms.get().page("pp.film", jpeg, time);
            this.frames++;
            this.lastTime = time;
         }
      } catch (IOException e) {
         OssPhone.LOGGER.warn("OSS Phone: a picture of a video was lost", e);
      }
   }

   /** Ends the recording; the video is saved a moment later. */
   public synchronized void stop() {
      if (this.state != State.RECORDING) {
         return;
      }

      Device.get().film(null, 0);
      GameSound s = this.sound;
      this.sound = null;
      this.state = State.SAVING;
      this.savingSince = System.currentTimeMillis();
      double secs = this.lapse ? (double)this.frames / FPS : this.lastTime / 1.0E6 + 1.0 / FPS;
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
         Comms.get().page("pp.filmEnd", this.soundUrl, GameSound.RATE, this.fileUrl);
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
      Device.get().film(null, 0);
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
