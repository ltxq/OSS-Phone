package dev.ossphone.music;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import dev.ossphone.beat.Tempo;
import dev.ossphone.comms.FriendPicture;
import dev.ossphone.tiktok.web.WebEngineOptions;
import dev.ossphone.web.PhonePage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Locale;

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
   /** From here on it is known where the song is: at {@code zero} of the computer's clock it was at {@code place}. */
   private record Mark(double zero, double place, Tempo tempo) {
   }

   private volatile Mark mark = new Mark(0.0, 0.0, Tempo.PLAIN);
   private volatile Tempo tempo = Tempo.PLAIN;
   /** Made shorter without getting higher, by this much. */
   private double squeeze = 1.0;
   /** Where drums are laid over it; null: nowhere. */
   private double[] drums;
   private float soft = 1.0F;
   private double wanted = Double.NaN;
   /** Counts the starts: what the page still says about the one before is not listened to. */
   private int start;
   private volatile float volume = 1.0F;
   /** The video behind the song, which begins at {@code filmAt} of it and is {@code filmLong} ms long; null: none. */
   private volatile Path film;
   private volatile int filmId;
   private volatile double filmAt;
   private volatile double filmLong;
   private boolean filmSeen;
   private volatile FriendPicture frames = new FriendPicture(40.0);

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
      Mark m = this.mark;
      return m.tempo.after(m.place, wall() - (System.nanoTime() - nanos) / 1.0E6 - m.zero);
   }

   public Path file() {
      return this.file;
   }

   /** Gets a song ready as it is; it does not play yet. */
   public void load(Path song) {
      this.load(song, Tempo.PLAIN, false, null);
   }

   /**
    * @param keeps it stays as high as it is, however fast; only for a speed that stays the same
    * @param drums where drums are laid over it, or null
    */
   public void load(Path song, Tempo tempo, boolean keeps, double[] drums) {
      synchronized (this.lock) {
         double squeeze = keeps ? tempo.from() : 1.0;
         boolean same = song.equals(this.file) && squeeze == this.squeeze && java.util.Arrays.equals(drums, this.drums);
         this.tempo = tempo;
         this.squeeze = squeeze;
         this.drums = drums;
         this.soft = 1.0F;
         this.loud();
         if (same && this.state != State.FAILED && this.state != State.NONE) {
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
      this.loud();
      this.page.js("beat.load(" + this.id + "," + GSON.toJson(this.server.song(this.id)) + "," + this.squeeze + "," + GSON.toJson(this.drums) + ")");
   }

   private void open() {
      try {
         this.server = new SongServer(n -> n == this.id ? this.file : null, n -> n == this.filmId ? this.film : null, d -> this.frames.take(d));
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

            this.sendFilm();
         } else if (k.equals("film")) {
            if (o.get("id").getAsInt() == this.filmId) {
               this.filmLong = o.get("ms").getAsDouble();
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
                     // Changed on the way it runs evenly from there on, else as it was told to.
                     double r = o.get("r").getAsDouble();
                     this.mark = new Mark(o.get("at").getAsDouble(), o.get("ms").getAsDouble(), this.tempo.even() ? Tempo.of(r) : this.tempo);
                     this.state = State.PLAYING;
                  }
               }
               default -> {
               }
            }
         }
      }
   }

   /** The video that runs behind the song that is loaded, or null; it is there as soon as the browser has it. */
   public void film(Path file, double at) {
      synchronized (this.lock) {
         boolean same = java.util.Objects.equals(file, this.film) && at == this.filmAt;
         this.frames = new FriendPicture(40.0);
         if (!same) {
            this.film = file;
            this.filmAt = at;
            this.filmLong = 0.0;
            this.filmId++;
            this.filmSeen = false;
            this.sendFilm();
         }
      }
   }

   private void sendFilm() {
      if (this.ready && this.page != null) {
         this.page.js("beat.film(" + this.filmId + "," + (this.film == null ? "null" : GSON.toJson(this.server.film(this.filmId))) + "," + this.filmAt + "," + GSON.toJson(this.server.frame()) + "," + this.filmSeen + ")");
      }
   }

   /** Only while somebody sees it does it cost anything. */
   public void filmSeen(boolean on) {
      synchronized (this.lock) {
         if (on != this.filmSeen) {
            this.filmSeen = on;
            if (this.ready && this.film != null) {
               this.page.js("beat.seen(" + on + ")");
            }
         }
      }
   }

   /** The video's picture, if it runs at this place of the song, or null. */
   public java.awt.image.BufferedImage film(double ms) {
      return this.film == null || ms < this.filmAt || ms > this.filmAt + this.filmLong ? null : this.frames.latest();
   }

   /** Another number for every picture. */
   public long films() {
      return this.frames.count();
   }

   /** From here on, as soon as it is ready; less than 0: with silence before it. */
   public void play(double ms) {
      synchronized (this.lock) {
         this.wanted = ms;
         if (this.state == State.READY || this.state == State.PLAYING) {
            this.state = State.READY;
            this.page.js("beat.play(" + this.id + "," + ms + "," + ++this.start + "," + this.tempo.time(Math.min(0.0, ms), 0.0) / 1000.0 + "," + this.plan(ms) + ")");
         }
      }
   }

   /** When from now on it runs how fast, for the page. */
   private String plan(double ms) {
      Tempo t = this.tempo;
      StringBuilder s = new StringBuilder("[[0,").append(t.rate(ms)).append(",0]");
      if (!t.even() && ms < t.end()) {
         if (ms < t.start()) {
            s.append(String.format(Locale.ROOT, ",[%.6f,%.6f,0]", t.time(ms, t.start()) / 1000.0, t.from()));
         }

         s.append(String.format(Locale.ROOT, ",[%.6f,%.6f,1]", t.time(ms, t.end()) / 1000.0, t.to()));
      }

      return s.append(']').toString();
   }

   /** Another speed while it plays. */
   public void rate(double r) {
      synchronized (this.lock) {
         if (this.state == State.PLAYING && this.tempo.even()) {
            this.page.js("beat.rate(" + this.start + "," + r + ")");
         }
      }
   }

   /** How fast it runs at this place. */
   public double rateAt(double ms) {
      return this.mark.tempo.rate(ms);
   }

   /** It runs down and is gone. */
   public void fall(double secs) {
      synchronized (this.lock) {
         this.wanted = Double.NaN;
         if (this.state == State.PLAYING) {
            this.state = State.READY;
            this.page.js("beat.fall(" + secs + ")");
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
      synchronized (this.lock) {
         this.volume = v;
         this.loud();
      }
   }

   /** For this go: 0 to 1 of how loud it is set. */
   public void soft(float v) {
      synchronized (this.lock) {
         if (v != this.soft) {
            this.soft = v;
            this.loud();
         }
      }
   }

   private void loud() {
      if (this.ready) {
         this.page.js("beat.volume(" + this.volume * this.soft + ")");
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
         this.film = null;
         this.filmId++;
         this.frames = new FriendPicture(40.0);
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
