package dev.ossphone.voice;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Records and plays. The hidden page has the microphone; what it records comes over every two seconds and is written down at
 * once, so that nothing but the last moment is lost if something breaks off.
 */
public final class Tape {
   private static final Logger LOGGER = LoggerFactory.getLogger("ossphone-voice");
   public static final int LONGEST = 3600;
   private static final long QUIET = 6_000_000_000L;
   private static final long PATIENCE = 20_000_000_000L;

   public interface Host {
      /** The page is there; false: it is asked for. */
      boolean ready();

      void page(String function, Object... args);

      /** An address that takes what the page sends, one piece after the other, until it is forgotten. */
      String receive(java.util.function.Consumer<byte[]> each);

      /** An address from which the page can get this once. */
      String offer(byte[] data);

      void forget(String url);

      /** In a call the microphone belongs to that. */
      boolean calling();

      boolean held();
   }

   public enum State { OFF, STARTS, RECORDS, PAUSED, ENDS }

   private final Host host;
   private State state = State.OFF;
   private long stateAt;
   private final StringBuilder levels = new StringBuilder();
   private String problem;
   private Path part;
   private OutputStream out;
   private String url;
   /** What is recorded now goes on from there. */
   private Takes.Take onto;
   private Takes.Take done;
   private int run;
   // Playing.
   private String plays;
   private double from;
   private double at;
   private long toldAt;
   private double speed = 1.0;
   private boolean still;
   private int revision;

   public Tape(Host host) {
      this.host = host;
   }

   // ------------------------------------------------------------ recording

   public synchronized State state() {
      return this.state;
   }

   public synchronized double secs() {
      return this.levels.length() / 10.0;
   }

   public synchronized String levels() {
      return this.levels.toString();
   }

   /** Why there is no recording, or null. */
   public synchronized String problem() {
      return this.problem;
   }

   /** What was recorded last, once. */
   public synchronized Takes.Take done() {
      Takes.Take t = this.done;
      this.done = null;
      return t;
   }

   public synchronized int revision() {
      return this.revision;
   }

   private void to(State s) {
      this.state = s;
      this.stateAt = System.nanoTime();
      this.revision++;
   }

   /** @param onto what it is to be added to, or null for a new one */
   public synchronized void record(Takes.Take onto) {
      if (this.state != State.OFF) {
         return;
      }

      this.problem = null;
      if (this.host.calling()) {
         this.problem = "Not during a call";
         this.revision++;
         return;
      }

      this.stop();
      this.onto = onto;
      this.levels.setLength(0);
      this.to(State.STARTS);
      this.begin();
   }

   private void begin() {
      if (this.url != null || !this.host.ready()) {
         return;
      }

      try {
         this.part = Takes.get().growing();
         this.out = Files.newOutputStream(this.part);
      } catch (IOException e) {
         this.fail("Could not record", e);
         return;
      }

      int mine = ++this.run;
      this.url = this.host.receive(data -> this.came(mine, data));
      this.host.page("pp.tapeRecord", mine, this.url, LONGEST);
   }

   private synchronized void came(int of, byte[] data) {
      if (of == this.run && this.out != null) {
         try {
            this.out.write(data);
         } catch (IOException e) {
            LOGGER.warn("A piece of a recording is lost", e);
         }
      }
   }

   public synchronized void pause(boolean on) {
      if (this.state == (on ? State.RECORDS : State.PAUSED)) {
         this.host.page("pp.tapePause", on);
         this.to(on ? State.PAUSED : State.RECORDS);
      }
   }

   /** Ends it and keeps it. */
   public synchronized void finish() {
      if (this.state == State.STARTS) {
         this.drop();
      } else if (this.state == State.RECORDS || this.state == State.PAUSED) {
         this.to(State.ENDS);
         this.host.page("pp.tapeFinish");
      }
   }

   /** Ends it and throws it away. */
   public synchronized void drop() {
      if (this.state != State.OFF) {
         this.host.page("pp.tapeDrop");
         this.close();
         if (this.part != null) {
            try {
               Files.deleteIfExists(this.part);
            } catch (IOException e) {
               LOGGER.warn("A dropped recording stays", e);
            }
         }

         this.part = null;
         this.to(State.OFF);
      }
   }

   private void fail(String why, Exception e) {
      if (e != null) {
         LOGGER.warn("OSS Phone: no recording", e);
      }

      this.drop();
      this.problem = why;
   }

   private void close() {
      this.run++;
      if (this.url != null) {
         this.host.forget(this.url);
         this.url = null;
      }

      if (this.out != null) {
         try {
            this.out.close();
         } catch (IOException e) {
            LOGGER.warn("The end of a recording is lost", e);
         }

         this.out = null;
      }
   }

   private void keep() {
      this.close();
      Path p = this.part;
      this.part = null;
      this.to(State.OFF);
      if (p == null) {
         return;
      }

      try {
         Opus sound = Opus.read(Files.readAllBytes(p));
         String loud = this.levels.toString();
         if (sound.secs() < 0.3) {
            this.problem = "That was too short";
         } else {
            Opus all = this.onto == null ? null : Takes.get().sound(this.onto).with(sound);
            if (all != null) {
               Takes.get().change(this.onto, all, this.onto.levels + loud);
               this.done = this.onto;
            } else {
               this.done = Takes.get().add(sound, loud, null);
            }
         }

         Files.deleteIfExists(p);
      } catch (IOException e) {
         // The piece stays where it is; the next start of the game tries again.
         LOGGER.warn("OSS Phone: a recording could not be kept", e);
         this.problem = "Could not record";
      }
   }

   // ------------------------------------------------------------ playing

   /** @param id what it is called by {@link #playing} */
   public synchronized void play(String id, Opus sound, double from, double speed) {
      if (this.state != State.OFF || this.host.calling()) {
         return;
      }

      this.problem = null;
      if (!this.host.ready()) {
         this.problem = "The sound is not ready yet";
         this.revision++;
         return;
      }

      this.plays = id;
      this.from = from;
      this.at = from;
      this.toldAt = 0L;
      this.speed = speed;
      this.still = false;
      this.host.page("pp.tapePlay", ++this.run, this.host.offer(sound.part(from, sound.secs() + 1.0).file()), speed);
      this.revision++;
   }

   public synchronized boolean playing(String id) {
      return id.equals(this.plays) && !this.still;
   }

   /** Where it is, in seconds; -1 if it is not this one. */
   public synchronized double at(String id) {
      if (!id.equals(this.plays)) {
         return -1.0;
      }

      // The page tells ten times a second; in between it goes on by itself.
      double since = this.toldAt == 0L || this.still ? 0.0 : Math.min(0.3, (System.nanoTime() - this.toldAt) / 1.0E9);
      return this.at + since * this.speed;
   }

   public synchronized void speed(double to) {
      this.speed = to;
      if (this.plays != null) {
         this.host.page("pp.tapeSpeed", to);
      }
   }

   public synchronized void still(boolean on) {
      if (this.plays != null && this.still != on) {
         this.at = this.at(this.plays);
         this.toldAt = 0L;
         this.still = on;
         this.host.page("pp.tapeStill", on);
         this.revision++;
      }
   }

   public synchronized void stop() {
      if (this.plays != null) {
         this.plays = null;
         this.host.page("pp.tapeStop");
         this.revision++;
      }
   }

   // ------------------------------------------------------------ from outside

   public synchronized void onPage(JsonObject o) {
      if (o.get("n").getAsInt() != this.run) {
         return;
      }

      switch (o.get("s").getAsString()) {
         case "level" -> {
            if (this.state == State.STARTS) {
               this.to(State.RECORDS);
            }

            if (this.state == State.RECORDS) {
               this.stateAt = System.nanoTime();
               this.levels.append(o.get("v").getAsString().matches("[0-9a-f]") ? o.get("v").getAsString() : "0");
               if (this.secs() >= LONGEST) {
                  this.finish();
               }
            }
         }
         case "nomic" -> this.fail("No microphone", null);
         case "done" -> {
            if (this.state != State.OFF) {
               this.keep();
            }
         }
         case "at" -> {
            if (!this.still) {
               this.at = this.from + o.get("at").getAsDouble();
               this.toldAt = System.nanoTime();
            }
         }
         case "end" -> {
            this.plays = null;
            this.revision++;
         }
         default -> {
         }
      }
   }

   /** Now and then. */
   public synchronized void tick() {
      if (this.plays != null && this.host.calling()) {
         this.stop();
      }

      if (this.state == State.OFF) {
         return;
      }

      long quiet = System.nanoTime() - this.stateAt;
      if (this.state == State.STARTS) {
         if (this.host.calling() || !this.host.held()) {
            this.drop();
         } else if (quiet > PATIENCE) {
            this.fail("The microphone is not ready yet", null);
         } else {
            this.begin();
         }
      } else if (this.state != State.ENDS && (this.host.calling() || !this.host.held())) {
         // The microphone is let go when the phone goes away or somebody calls; what there is is kept.
         this.finish();
      } else if (this.state != State.PAUSED && quiet > QUIET) {
         // The page is gone.
         this.keep();
      }
   }
}
