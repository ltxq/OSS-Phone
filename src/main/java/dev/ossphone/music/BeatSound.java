package dev.ossphone.music;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import dev.ossphone.tiktok.web.WebEngineOptions;
import dev.ossphone.web.PhonePage;
import java.io.IOException;
import java.nio.file.Path;

/**
 * Plays one song to the millisecond, for the game that is played to it. The page unpacks the whole song first and says
 * at which moment of the computer's clock its beginning was (or will be) heard; from then on nobody has to ask it.
 */
public final class BeatSound {
   public enum State { NONE, LOADING, READY, PLAYING, FAILED }

   private static final Gson GSON = new Gson();
   private final Object lock = new Object();
   private SongServer server;
   private PhonePage page;
   private boolean ready;
   private volatile Path file;
   private volatile int id;
   private volatile State state = State.NONE;
   /** When the song's beginning is heard, in milliseconds of the computer's clock. */
   private volatile double zero;
   private double wanted = Double.NaN;
   /** Counts the starts: what the page still says about the one before is not listened to. */
   private int start;
   private volatile float volume = 1.0F;

   public State state() {
      return this.state;
   }

   /** The computer's clock, finer than milliseconds. */
   public static double wall() {
      java.time.Instant i = java.time.Instant.now();
      return i.getEpochSecond() * 1000.0 + i.getNano() / 1.0E6;
   }

   /** Milliseconds of the song at a moment of {@link System#nanoTime}; only while it plays. */
   public double at(long nanos) {
      return wall() - (System.nanoTime() - nanos) / 1.0E6 - this.zero;
   }

   public Path file() {
      return this.file;
   }

   /** Gets a song ready; it does not play yet. */
   public void load(Path song) {
      synchronized (this.lock) {
         if (song.equals(this.file) && this.state != State.FAILED && this.state != State.NONE) {
            this.stop();
            return;
         }

         this.file = song;
         this.id++;
         this.wanted = Double.NaN;
         this.state = State.LOADING;
         if (this.page == null) {
            this.open();
         }

         if (this.ready) {
            this.send();
         }
      }
   }

   private void send() {
      this.page.js("beat.volume(" + this.volume + ");beat.load(" + this.id + "," + GSON.toJson(this.server.song(this.id)) + ")");
   }

   private void open() {
      try {
         this.server = new SongServer(n -> n == this.id ? this.file : null);
      } catch (IOException e) {
         this.state = State.FAILED;
         return;
      }

      String override = System.getProperty("ossphone.beat.dir");
      Path dir = override != null && !override.isBlank() ? Path.of(override) : WebEngineOptions.defaultDataDir().resolveSibling("OssPhone").resolve("Beat");
      PhonePage opened = new PhonePage(new PhonePage.Setup("beat", dir, 200, 200, 1.0, 0, this.server.page(),
         "addEventListener('DOMContentLoaded',()=>{" + PhonePage.resource("music/beat.js") + "\n});", "", true));
      this.page = opened;
      opened.onMessage(o -> this.heard(opened, o));
   }

   private void heard(PhonePage from, JsonObject o) {
      synchronized (this.lock) {
         if (from != this.page) {
            return;
         }

         String k = o.get("k").getAsString();
         if (k.equals("ready")) {
            this.ready = true;
            if (this.file != null) {
               this.send();
            }
         } else if (o.has("id") && o.get("id").getAsInt() == this.id) {
            switch (k) {
               case "loaded" -> {
                  this.state = State.READY;
                  if (!Double.isNaN(this.wanted)) {
                     this.play(this.wanted);
                  }
               }
               case "bad" -> this.state = State.FAILED;
               case "zero" -> {
                  if (!Double.isNaN(this.wanted) && o.get("n").getAsInt() == this.start) {
                     this.zero = o.get("at").getAsDouble();
                     this.state = State.PLAYING;
                  }
               }
               default -> {
               }
            }
         }
      }
   }

   /** From here on, as soon as it is ready; less than 0: with silence before it. */
   public void play(double ms) {
      synchronized (this.lock) {
         this.wanted = ms;
         if (this.state == State.READY || this.state == State.PLAYING) {
            this.state = State.READY;
            this.page.js("beat.play(" + this.id + "," + ms + "," + ++this.start + ")");
         }
      }
   }

   public void stop() {
      synchronized (this.lock) {
         this.wanted = Double.NaN;
         if (this.state == State.PLAYING || this.state == State.READY) {
            this.state = State.READY;
            this.page.js("beat.stop()");
         }
      }
   }

   public void volume(float v) {
      this.volume = v;
      synchronized (this.lock) {
         if (this.ready) {
            this.page.js("beat.volume(" + v + ")");
         }
      }
   }

   /** Every now and then, while it is needed. */
   public void watch() {
      PhonePage p;
      synchronized (this.lock) {
         p = this.page;
      }

      if (p != null) {
         p.watch();
         PhonePage.Status s = p.status();
         if (s == PhonePage.Status.FAILED || s == PhonePage.Status.NO_BROWSER) {
            this.state = State.FAILED;
         }
      }
   }

   public void close() {
      PhonePage old;
      SongServer server;
      synchronized (this.lock) {
         old = this.page;
         server = this.server;
         this.page = null;
         this.server = null;
         this.ready = false;
         this.file = null;
         this.wanted = Double.NaN;
         this.state = State.NONE;
      }

      if (old != null) {
         old.close();
      }

      if (server != null) {
         server.close();
      }
   }
}
