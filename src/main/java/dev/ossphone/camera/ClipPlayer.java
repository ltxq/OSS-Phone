package dev.ossphone.camera;

import com.google.gson.JsonObject;
import dev.ossphone.OssPhone;
import dev.ossphone.comms.Comms;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** Plays a video on the phone: the page of the calls decodes it, plays its sound and sends the pictures. */
public final class ClipPlayer {
   private static final ClipPlayer INSTANCE = new ClipPlayer();
   private volatile Path playing;
   private volatile boolean paused;
   private volatile BufferedImage picture;
   private volatile double at;
   private volatile double length;
   private volatile int revision;
   private volatile int turn;
   private volatile String problem;
   private String pictures;

   private ClipPlayer() {
   }

   public static ClipPlayer get() {
      return INSTANCE;
   }

   public synchronized void play(Path file) {
      this.stop();
      this.problem = null;
      if (!Comms.get().pageReady()) {
         this.problem = "Videos need Chrome or Edge";
         this.revision++;
         return;
      }

      this.playing = file;
      this.paused = false;
      this.at = 0.0;
      int mine = ++this.turn;
      this.pictures = Comms.get().http().receive(data -> this.show(mine, data));
      String to = this.pictures;
      Thread.ofVirtual().start(() -> {
         try {
            String from = Comms.get().http().offer(Files.readAllBytes(file));
            if (this.turn == mine) {
               Comms.get().page("pp.clipPlay", mine, from, to);
            } else {
               Comms.get().http().forget(from);
            }
         } catch (IOException e) {
            OssPhone.LOGGER.warn("OSS Phone: could not read a video", e);
            this.problem = "Couldn't play the video";
            this.stop();
         }
      });
      this.revision++;
   }

   private void show(int mine, byte[] jpeg) {
      try {
         BufferedImage img = ImageIO.read(new ByteArrayInputStream(jpeg));
         if (img != null && this.turn == mine && this.playing != null) {
            this.picture = img;
            this.revision++;
         }
      } catch (IOException ignored) {
      }
   }

   public synchronized void pause(boolean on) {
      if (this.playing != null) {
         this.paused = on;
         Comms.get().page("pp.clipPause", on);
         this.revision++;
      }
   }

   public void seek(double secs) {
      if (this.playing != null) {
         this.at = secs;
         Comms.get().page("pp.clipSeek", secs);
         this.revision++;
      }
   }

   public synchronized void stop() {
      this.turn++;
      if (this.playing != null) {
         this.playing = null;
         Comms.get().page("pp.clipStop");
         Comms.get().http().forget(this.pictures);
      }

      this.picture = null;
      this.paused = false;
      this.revision++;
   }

   public void onPage(JsonObject o) {
      if (o.get("n").getAsInt() != this.turn || this.playing == null) {
         return;
      }

      switch (o.get("s").getAsString()) {
         case "at" -> {
            this.at = o.get("at").getAsDouble();
            this.length = o.get("of").getAsDouble();
         }
         case "end" -> {
            this.at = this.length;
            this.paused = true;
         }
         case "error" -> {
            this.stop();
            this.problem = "Couldn't play the video";
         }
         default -> {
         }
      }

      this.revision++;
   }

   public boolean plays(Path file) {
      return file.equals(this.playing);
   }

   public boolean runs() {
      return this.playing != null && !this.paused;
   }

   public boolean paused() {
      return this.paused;
   }

   public BufferedImage picture() {
      return this.picture;
   }

   public double at() {
      return this.at;
   }

   public double length() {
      return this.length;
   }

   public String problem() {
      return this.problem;
   }

   public int revision() {
      return this.revision;
   }
}
