package dev.ossphone.kart;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.Random;

/** Three laps against five others, or alone against one's own best lap. The player's kart is the first. */
public final class Race {
   public static final int LAPS = 3;
   /** The time of who did not come in. */
   public static final double OUT = 9999.0;
   private static final double TICK = 1.0 / 120.0;
   private static final double[] EASE = {0.87, 0.93, 1.0};
   /** How much slower the bots get at most when they have left the players behind. */
   private static final double[] WAIT = {0.4, 0.3, 0.0};

   /** Something to hear or see: whose, what (see {@link Kart#event}); 10 to 12 a light, 13 go, 14 a new lap, 15 the end. */
   public record Event(int who, int what) {
   }

   public final Track track;
   public final boolean alone;
   public final int level;
   public final List<Kart> karts = new ArrayList<>();
   public final Queue<Event> events = new ArrayDeque<>();
   /** Below 0: the lights. */
   public double time = -3.6;
   private double rest;
   private final Random random = new Random();
   private final double[] lane = new double[8];
   private final double[] laneTo = new double[8];
   private final double[] laneAt = new double[8];
   private int light;
   private double gasFrom = 99.0;
   /** 1 a good start, -1 too early. */
   public int start;
   private double stall;
   public int lap;
   public double lapFrom;
   public double best;
   public double last;
   /** The best lap here so far, as it was driven: x, z, which way, height, 20 a second. */
   public List<float[]> ghost;
   private List<float[]> tape = new ArrayList<>();
   public boolean record;
   /** Drives for the player: to watch, and after the end. */
   public boolean self;

   public Race(Track track, Kart.Model mine, boolean alone, int level, List<float[]> ghost, double best) {
      this(track, mine, alone, level, ghost, best, null, true);
   }

   /** With a friend ({@code theirs}: their kart) as the second: the bots are driven by the phone of whoever is {@code first}. */
   public Race(Track track, Kart.Model mine, boolean alone, int level, List<float[]> ghost, double best, Kart.Model theirs, boolean first) {
      this.track = track;
      this.alone = alone;
      this.level = level;
      this.ghost = ghost;
      this.best = best;
      boolean two = theirs != null;
      int all = alone ? 1 : 6;
      for (int i = 0; i < all; i++) {
         // The player starts from behind, a friend beside them.
         int place = alone ? 0 : two ? i > 1 ? i - 2 : i == 0 == first ? 4 : 5 : i == 0 ? 5 : i - 1;
         Kart.Model m = i == 0 ? mine : two ? i == 1 ? theirs : Kart.Model.values()[i % 3] : Kart.Model.values()[(i + mine.ordinal()) % 3];
         Kart k = new Kart(track, m, i, 4 + place * 4, alone ? 0.0 : place % 2 == 0 ? -1.9 : 1.9);
         if (i > (two ? 1 : 0)) {
            k.ease = EASE[level] - 0.007 * i;
         }

         k.remote = two && i > 0 && (i == 1 || !first);
         this.karts.add(k);
      }
   }

   public Kart me() {
      return this.karts.getFirst();
   }

   public boolean over() {
      return this.me().done > 0.0;
   }

   /** 1 for who leads. */
   public int place(Kart k) {
      int p = 1;
      for (Kart o : this.karts) {
         if (o != k && (o.done > 0.0 ? k.done <= 0.0 || o.done < k.done : k.done <= 0.0 && o.gone > k.gone)) {
            p++;
         }
      }

      return p;
   }

   public void advance(double dt) {
      this.rest += Math.min(dt, 0.3);
      while (this.rest >= TICK) {
         this.rest -= TICK;
         this.tick();
      }
   }

   private void tick() {
      double before = this.time;
      this.time += TICK;
      Kart me = this.me();
      if (this.time < 0.0) {
         int on = this.time > -1.0 ? 3 : this.time > -2.0 ? 2 : this.time > -3.0 ? 1 : 0;
         if (on > this.light) {
            this.light = on;
            this.events.add(new Event(0, 9 + on));
         }

         if (!me.gas) {
            this.gasFrom = 99.0;
         } else if (this.gasFrom > 90.0) {
            this.gasFrom = -this.time;
         }

         return;
      }

      if (before < 0.0) {
         this.events.add(new Event(0, 13));
         if (this.gasFrom < 0.75) {
            this.start = 1;
            me.push(1.1, 6.0);
         } else if (this.gasFrom < 2.7 && this.gasFrom > 1.4) {
            this.start = -1;
            this.stall = 0.7;
         }

         for (Kart k : this.karts) {
            if (k.who > 0 && !k.remote && this.random.nextInt(4) < this.level) {
               k.push(0.7, 5.0);
            }
         }
      }

      for (Kart k : this.karts) {
         if (k.remote) {
            k.follow(this.time, TICK);
            continue;
         }

         boolean help = k.help;
         if (k.who > 0 || k.done > 0.0 || this.self) {
            k.help = false;
            this.drive(k);
         }

         boolean gas = k.gas;
         if (k == me && this.stall > 0.0) {
            this.stall -= TICK;
            k.gas = false;
         }

         k.step(TICK);
         k.gas = gas;
         k.help = help;
         this.tow(k);
      }

      for (int i = 0; i < this.karts.size(); i++) {
         for (int j = i + 1; j < this.karts.size(); j++) {
            Kart.bump(this.karts.get(i), this.karts.get(j));
         }
      }

      for (Kart k : this.karts) {
         if (k.event != 0) {
            this.events.add(new Event(k.who, k.event));
            k.event = 0;
         }

         if (k.done <= 0.0 && !k.remote && k.gone >= LAPS * this.track.length) {
            k.done = this.time;
         }
      }

      if (me.done <= 0.0 || me.done == this.time) {
         if ((int)(this.time * 20.0) != (int)(before * 20.0)) {
            this.tape.add(new float[]{(float)me.x, (float)me.z, (float)me.facing(), (float)me.y});
         }

         if (me.gone >= (this.lap + 1) * this.track.length) {
            this.last = this.time - this.lapFrom;
            if (this.best <= 0.0 || this.last < this.best) {
               this.best = this.last;
               this.ghost = this.tape;
               this.record = true;
            }

            this.tape = new ArrayList<>();
            this.lapFrom = this.time;
            this.lap++;
            this.events.add(new Event(0, me.done > 0.0 ? 15 : 14));
         }
      }
   }

   /** What one of the karts does, for a friend's phone (see {@link Kart#tell}). */
   public double[] tell(int who) {
      return this.karts.get(who).tell();
   }

   /** One of the karts that are driven on the friend's phone. */
   public void hear(int who, double time, double[] v) {
      Kart k = this.karts.get(who);
      if (k.remote) {
         k.hear(time, v);
      }
   }

   /** The player is not in after a long time: the race ends without them. */
   public void giveUp() {
      if (!this.over()) {
         this.me().done = OUT;
         this.events.add(new Event(0, 15));
      }
   }

   /** Close behind somebody the air pulls along; long enough, and it gives a push. */
   private void tow(Kart k) {
      boolean in = false;
      for (Kart o : this.karts) {
         double dx = o.x - k.x;
         double dz = o.z - k.z;
         double ahead = dx * Math.sin(k.way) + dz * Math.cos(k.way);
         double side = Math.abs(dx * Math.cos(k.way) - dz * Math.sin(k.way));
         if (o != k && ahead > 1.4 && ahead < 13.0 && side < 1.35 && k.speed > 15.0 && o.speed > 13.0 && Math.abs(o.y - k.y) < 2.0) {
            in = true;
         }
      }

      k.towed = in;
      k.tow = Math.max(0.0, k.tow + (in ? TICK / 1.5 : -TICK * 1.6));
      if (k.tow >= 1.0) {
         k.tow = 0.0;
         k.push(1.1, 6.0);
         k.event = 7;
      }
   }

   // ------------------------------------------------------------ the bots

   private void drive(Kart k) {
      if (k.who > 0) {
         Kart friend = this.karts.get(1);
         double lead = k.gone - Math.max(this.me().gone, friend.remote ? friend.gone : -1.0E9);
         k.wait = WAIT[this.level] * Math.max(0.0, Math.min(1.0, (lead - 4.0) / 45.0));
      }

      Track t = this.track;
      double v = Math.max(3.0, k.speed);
      int me = k.who;
      // Beside others, not into them.
      if (this.time > this.laneAt[me]) {
         this.laneAt[me] = this.time + 0.15;
         double to = Math.sin(this.time * 0.31 + me * 2.1) * (me == 0 ? 0.0 : 0.7 - this.level * 0.2);
         for (Kart o : this.karts) {
            double ahead = Math.IEEEremainder(o.gone - k.gone, t.length);
            if (o != k && ahead > 0.0 && ahead < 9.0 && Math.abs(o.right - k.right) < 1.5 && o.speed < k.speed + 0.5) {
               double side = o.right > 0.0 ? -1.0 : 1.0;
               to = o.right + side * 2.1 - t.line[k.at];
            }
         }

         this.laneTo[me] = to;
      }

      this.lane[me] += (this.laneTo[me] - this.lane[me]) * TICK * 3.0;
      double look = 4.5 + v * 0.34;
      int j = t.i(k.at + (int)Math.round(look / t.step));
      double most = t.road.half[j] - 0.9;
      double[] p = t.road.on(j, Math.max(-most, Math.min(most, t.line[j] + this.lane[me])));
      double dx = p[0] - k.x;
      double dz = p[2] - k.z;
      double off = Track.turn(Math.atan2(dx, dz) - k.way);
      double need = 2.0 * Math.sin(Math.max(-1.4, Math.min(1.4, off))) / Math.max(2.0, Math.hypot(dx, dz));
      double lat = need * v * v / k.model.grip;
      // What comes next: how much, and for how long the same way.
      double ahead = 0.0;
      for (int i = 2; i < 24 && t.road.kind[t.i(k.at + i)] != Road.GAP; i++) {
         ahead += t.lineBend[t.i(k.at + i)] / 22.0;
      }

      double coming = ahead * v * v / k.model.grip;
      if (k.drift == 0) {
         k.steer = Math.max(-1.0, Math.min(1.0, lat / Kart.GRIP));
         boolean go = v > 13.0 && k.wait < 0.08 && Math.abs(coming) > (this.level == 0 ? 13.5 : 10.5) && Math.signum(coming) == Math.signum(lat) && Math.abs(lat) > 8.0;
         k.hop = go;
         if (go) {
            k.steer = Math.signum(lat);
         }
      } else {
         double in = (lat * k.drift - Kart.DRIFT) / Kart.DRIFT_MORE;
         k.steer = k.drift * Math.max(-1.0, Math.min(1.0, in));
         k.hop = !(in < -1.12 || k.sparks() > 0 && coming * k.drift < 5.0);
      }

      double grip = (this.level == 0 ? 17.0 : this.level == 1 ? 18.5 : 22.5) * k.model.grip * (1.0 - k.wait * 1.6);
      boolean slow = false;
      for (int i = 0; i < 44; i += 2) {
         double b = Math.abs(t.lineBend[t.i(k.at + i)]);
         if (t.road.kind[t.i(k.at + i)] == Road.GAP) {
            break;
         }

         slow |= b > 0.01 && v * v > grip / b + 2.0 * (k.drift == 0 ? 15.0 : 5.0) * i * t.step;
      }

      // Only lets go of the pedal in a drift: braking would end it.
      k.brake = slow && k.drift == 0;
      k.gas = !slow;
      if (Math.abs(off) > 2.0) {
         k.gas = true;
         k.brake = false;
         k.steer = Math.signum(off);
      }
   }
}
