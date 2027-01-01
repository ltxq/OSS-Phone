package dev.ossphone.os.apps;

import dev.ossphone.beat.Acts;
import dev.ossphone.beat.Mod;
import dev.ossphone.beat.Mods;
import dev.ossphone.beat.Play;
import dev.ossphone.beat.Rooms;
import dev.ossphone.beat.Tempo;
import java.util.ArrayDeque;

/**
 * Looking on while somebody else plays NiaMania. What they press comes in a little later than they do it, so it is all
 * shown so much later that nothing is missing: played again here if the song is here, else the presses themselves come
 * down the lanes.
 */
final class BeatSeat {
   /** Milliseconds behind them. */
   private static final double BEHIND = 1400.0;
   /** Shorter presses are single notes. */
   private static final double TAP = 160.0;
   final Rooms.Seat of;
   /** The song is not here: no notes of its own, and no sound. */
   final boolean blank;
   private final ArrayDeque<Acts.Act> next = new ArrayDeque<>();
   private final double[] down;
   private final boolean[] known;
   private double place = Double.NaN;
   private long at;

   BeatSeat(Rooms.Seat of, boolean blank, int lanes) {
      this.of = of;
      this.blank = blank;
      this.down = new double[lanes];
      this.known = new boolean[lanes];
      java.util.Arrays.fill(this.down, Double.NaN);
   }

   /** For a song that is not here: as fast as it goes there, as far as that can be told. */
   static Tempo tempo(Mods m) {
      return m.has(Mod.WIND_UP) || m.has(Mod.WIND_DOWN) ? Tempo.PLAIN : m.tempo(Play.shown(1, m).chart);
   }

   /** Where it is to be seen from now; NaN while nothing came yet. */
   double target(double rate) {
      return this.of.live(rate) - BEHIND * rate;
   }

   /** Nothing came for so long that there is nothing left to be seen. */
   boolean starved(double now) {
      return !this.of.over() && now > this.of.latest();
   }

   /** They stopped, and all of it was seen. */
   boolean ended(double now) {
      return this.of.over() && !(now < this.of.latest());
   }

   /** The place in a song without sound: it runs by the clock and lets itself be drawn to where it should be. */
   double place() {
      return this.place;
   }

   void run(double rate) {
      long t = System.nanoTime();
      double to = this.target(rate);
      double dt = Math.min(200.0, (t - this.at) / 1.0E6);
      this.at = t;
      if (Double.isNaN(this.place) || Math.abs(to - this.place) > 2500.0) {
         this.place = to;
      } else {
         this.place += dt * rate + (to - this.place) * Math.min(1.0, dt * 0.0008);
      }

      if (this.of.over()) {
         // To its end, without waiting for more.
         this.place = Math.min(this.place, this.of.latest());
      }
   }

   /** Does what they did until then. @param hit is told the lane of each note they hit just now */
   void feed(Play p, double now, Tempo tempo, boolean[] keys, java.util.function.IntConsumer hit) {
      this.next.addAll(this.of.fresh());
      if (this.blank) {
         this.coming(p);
      }

      while (!this.next.isEmpty() && this.next.peek().at() <= now) {
         Acts.Act a = this.next.remove();
         this.seen = Math.max(0, this.seen - 1);
         double t = a.at();
         if (!this.blank) {
            p.rate(tempo.rate(t));
         }

         if (a.what() == Acts.STEP) {
            if (!this.blank) {
               p.step(t);
            }

            continue;
         }

         keys[a.lane()] = a.down();
         if (this.blank) {
            continue;
         }

         if (!a.down()) {
            p.up(a.lane(), t);
         } else if (p.down(a.lane(), t) && now - t < 250.0) {
            hit.accept(a.lane());
         }
      }

      if (this.blank) {
         Rooms.Shot s = this.of.shot(now);
         if (s != null) {
            p.shown(s.score(), s.exact(), s.combo());
         }
      }

      // Not further than is known: a press may still be on its way.
      double to = Math.min(now, this.of.latest());
      if (!Double.isNaN(to)) {
         p.rate(tempo.rate(to));
         p.step(to);
      }
   }

   private int seen;

   /** What they will press comes down like notes. */
   private void coming(Play p) {
      int i = 0;
      for (Acts.Act a : this.next) {
         if (i++ < this.seen || a.what() == Acts.STEP) {
            continue;
         }

         int lane = a.lane();
         if (a.down()) {
            this.down[lane] = a.at();
            this.known[lane] = false;
         } else if (!Double.isNaN(this.down[lane])) {
            double from = this.down[lane];
            p.shown(lane, from, a.at() - from < TAP ? from : a.at());
            this.down[lane] = Double.NaN;
         }
      }

      this.seen = this.next.size();
      for (int lane = 0; lane < this.down.length; lane++) {
         // Still down: a long one, nobody knows how long.
         if (!this.known[lane] && this.of.latest() - this.down[lane] > TAP) {
            this.known[lane] = true;
            p.shown(lane, this.down[lane], Double.POSITIVE_INFINITY);
         }
      }
   }
}
