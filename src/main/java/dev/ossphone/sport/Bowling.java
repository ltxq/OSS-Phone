package dev.ossphone.sport;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Ten-pin bowling: the ball on its lane, the pins as they fall and take each other along, and the score. Metres and seconds. */
public final class Bowling extends Match {
   public static final double HALF = 0.525;
   public static final double PINS = 18.29;
   public static final double R = 0.108;
   public static final double PIN_R = 0.0605;
   public static final double PIN_H = 0.38;
   public static final double GUTTER = HALF + 0.125;
   private static final double SIDE = HALF + 0.27;
   private static final double PIT = PINS + 1.25;
   private static final double STEP = 1.0 / 400.0;
   private static final double BALL_KG = 6.6;
   private static final double PIN_KG = 1.55;
   private static final double[][] SPOTS = {{0, 0}, {-0.1524, 0.264}, {0.1524, 0.264}, {-0.3048, 0.528}, {0, 0.528}, {0.3048, 0.528}, {-0.4572, 0.792}, {-0.1524, 0.792}, {0.1524, 0.792}, {0.4572, 0.792}};

   public enum Phase { AIM, ROLL, SWEEP }

   /** How a ball is let go: where on the line, which way (radians, right is more), how fast, and how much it turns (left is less). */
   public record Throw(double x, double angle, double speed, double spin) {
   }

   public static final class Pin {
      public double x;
      public double z;
      public double y;
      public double vx;
      public double vz;
      double vy;
      /** How far it has tipped, up to a quarter turn, and which way. */
      public double tilt;
      double tipping;
      public double dx;
      public double dz = 1.0;
      public boolean falling;
      /** In the pit, or swept away. */
      public boolean gone;

      boolean down() {
         return this.gone || this.falling;
      }
   }

   /** The ball and the pins of one throw. */
   public static final class Lane {
      public final Pin[] pins = new Pin[10];
      public double x;
      public double z;
      public double y = R;
      public double vx;
      public double vz;
      public double spin;
      public double rolled;
      public boolean rolling;
      public int gutter;
      double since;
      boolean loud;
      private final List<double[]> hits = new ArrayList<>();

      Lane(int standing) {
         for (int i = 0; i < 10; i++) {
            Pin p = this.pins[i] = new Pin();
            p.x = SPOTS[i][0];
            p.z = PINS + SPOTS[i][1];
            p.gone = (standing & 1 << i) == 0;
         }
      }

      void let(Throw t) {
         this.x = t.x;
         this.z = 0.0;
         this.vx = StrictMath.sin(t.angle) * t.speed;
         this.vz = StrictMath.cos(t.angle) * t.speed;
         this.spin = t.spin;
         this.rolling = true;
         this.since = 0.0;
      }

      public int standing() {
         int s = 0;
         for (int i = 0; i < 10; i++) {
            s |= this.pins[i].down() ? 0 : 1 << i;
         }

         return s;
      }

      /** One small step; false when nothing moves any more. */
      boolean step() {
         this.since += STEP;
         this.ball();
         boolean moves = false;
         for (Pin p : this.pins) {
            if (!p.gone && p.falling) {
               moves |= this.fall(p);
            }
         }

         for (int i = 0; i < 10; i++) {
            Pin a = this.pins[i];
            if (a.gone) {
               continue;
            }

            if (this.rolling && this.gutter == 0) {
               this.struck(a);
            }

            for (int j = i + 1; j < 10; j++) {
               if (!this.pins[j].gone && (a.falling || this.pins[j].falling)) {
                  this.knock(a, this.pins[j]);
               }
            }
         }

         return this.rolling || moves && this.since < 9.0;
      }

      private void ball() {
         if (!this.rolling) {
            return;
         }

         double v = Math.sqrt(this.vx * this.vx + this.vz * this.vz);
         if (this.gutter == 0) {
            // The first two thirds of a lane are oiled: only behind them does the spin bite.
            double bite = this.z < 11.0 ? 0.16 : Math.min(1.0, 0.16 + (this.z - 11.0) * 0.4);
            this.vx += this.spin * bite * STEP;
            this.spin *= 1.0 - 0.12 * STEP;
         }

         double k = 1.0 - 0.14 / Math.max(1.0, v) * STEP;
         this.vx *= k;
         this.vz *= k;
         this.x += this.vx * STEP;
         this.z += this.vz * STEP;
         this.rolled += v * STEP / R;
         if (this.gutter == 0 && Math.abs(this.x) > HALF && this.z < PINS + 0.95) {
            this.gutter = this.x < 0.0 ? -1 : 1;
            this.hits.add(new double[]{2, this.x, this.z, 0.6});
         }

         if (this.gutter != 0) {
            this.x += (this.gutter * GUTTER - this.x) * 14.0 * STEP;
            this.vx = 0.0;
            this.y = Math.max(R - 0.085, this.y - 0.9 * STEP);
         }

         if (this.z > PIT) {
            this.y -= 2.4 * STEP;
            if (this.z > PIT + 0.7 || this.vz < 0.2) {
               this.rolling = false;
               this.hits.add(new double[]{3, this.x, this.z, 0.7});
            }
         } else if (this.vz < 0.25) {
            this.rolling = false;
         }
      }

      private boolean fall(Pin p) {
         double lying = p.tilt / (Math.PI / 2.0);
         if (p.tilt < Math.PI / 2.0) {
            p.tipping += 34.0 * StrictMath.sin(p.tilt + 0.04) * STEP;
            p.tilt += p.tipping * STEP;
            if (p.tilt >= Math.PI / 2.0) {
               p.tilt = Math.PI / 2.0;
               p.tipping = 0.0;
            }
         }

         if (p.y > 0.0 || p.vy > 0.0) {
            p.vy -= 9.81 * STEP;
            p.y += p.vy * STEP;
            if (p.y < 0.0) {
               p.y = 0.0;
               p.vy = p.vy < -0.8 ? -p.vy * 0.3 : 0.0;
            }
         }

         double v = Math.sqrt(p.vx * p.vx + p.vz * p.vz);
         double slow = (p.y > 0.0 ? 0.2 : 1.6 + lying * 1.4) * STEP;
         double k = v > slow ? (v - slow) / v : 0.0;
         p.vx *= k;
         p.vz *= k;
         p.x += p.vx * STEP;
         p.z += p.vz * STEP;
         // The boards beside the pins throw them back in.
         if (Math.abs(p.x) > SIDE && p.z < PIT) {
            p.x = Math.signum(p.x) * SIDE;
            p.vx *= -0.55;
         }

         if (p.z > PIT) {
            p.y -= 0.02;
            if (p.y < -0.9) {
               p.gone = true;
            }

            p.vy = Math.min(p.vy, -1.0);
         }

         return p.tilt < Math.PI / 2.0 || k > 0.0 || p.z > PIT;
      }

      private void struck(Pin p) {
         // The place of the pin that is nearest to the ball.
         double reach = p.falling ? PIN_H * StrictMath.sin(p.tilt) : 0.0;
         double t = reach > 0.01 ? clamp(((this.x - p.x) * p.dx + (this.z - p.z) * p.dz) / reach, 0.0, 1.0) : 0.0;
         double nx = p.x + p.dx * reach * t - this.x;
         double nz = p.z + p.dz * reach * t - this.z;
         double d = Math.sqrt(nx * nx + nz * nz);
         double near = R + PIN_R * (t < 0.55 ? 1.0 : 0.55);
         if (d >= near || d < 1.0E-6 || p.y > 0.25) {
            return;
         }

         nx /= d;
         nz /= d;
         double into = (this.vx - p.vx) * nx + (this.vz - p.vz) * nz;
         double part = near - d;
         p.x += nx * part;
         p.z += nz * part;
         if (into <= 0.0) {
            return;
         }

         double j = 1.62 * into / (1.0 / BALL_KG + 1.0 / PIN_KG);
         this.vx -= nx * j / BALL_KG;
         this.vz -= nz * j / BALL_KG;
         this.push(p, nx * j / PIN_KG, nz * j / PIN_KG);
      }

      private void knock(Pin a, Pin b) {
         double ra = a.falling ? PIN_H * StrictMath.sin(a.tilt) : 0.0;
         double rb = b.falling ? PIN_H * StrictMath.sin(b.tilt) : 0.0;
         // Between two lines on the floor: a few turns from one to the other come near enough.
         double s = 0.5;
         double t = 0.5;
         for (int i = 0; i < 3; i++) {
            double ax = a.x + a.dx * ra * s;
            double az = a.z + a.dz * ra * s;
            t = rb > 0.01 ? clamp(((ax - b.x) * b.dx + (az - b.z) * b.dz) / rb, 0.0, 1.0) : 0.0;
            double bx = b.x + b.dx * rb * t;
            double bz = b.z + b.dz * rb * t;
            s = ra > 0.01 ? clamp(((bx - a.x) * a.dx + (bz - a.z) * a.dz) / ra, 0.0, 1.0) : 0.0;
         }

         double nx = b.x + b.dx * rb * t - a.x - a.dx * ra * s;
         double nz = b.z + b.dz * rb * t - a.z - a.dz * ra * s;
         double near = PIN_R * (s < 0.55 ? 1.0 : 0.55) + PIN_R * (t < 0.55 ? 1.0 : 0.55);
         double d = Math.sqrt(nx * nx + nz * nz);
         if (d >= near || d < 1.0E-6 || Math.abs(a.y - b.y) > 0.3) {
            return;
         }

         nx /= d;
         nz /= d;
         double tipA = a.tipping * PIN_H * s * StrictMath.cos(a.tilt);
         double tipB = b.tipping * PIN_H * t * StrictMath.cos(b.tilt);
         double into = (a.vx + a.dx * tipA - b.vx - b.dx * tipB) * nx + (a.vz + a.dz * tipA - b.vz - b.dz * tipB) * nz;
         double part = (near - d) * 0.5;
         if (a.falling) {
            a.x -= nx * part;
            a.z -= nz * part;
         }

         if (b.falling) {
            b.x += nx * part;
            b.z += nz * part;
         }

         if (into <= 0.12) {
            return;
         }

         double j = 0.8 * into;
         this.push(a, -nx * j, -nz * j);
         this.push(b, nx * j, nz * j);
      }

      private void push(Pin p, double vx, double vz) {
         double v = Math.sqrt(vx * vx + vz * vz);
         if (!p.falling) {
            if (v < 0.16) {
               return;
            }

            p.falling = true;
            p.dx = vx / v;
            p.dz = vz / v;
            p.tipping = Math.min(11.0, 2.0 + v * 1.7);
            p.vy = Math.min(2.2, v * 0.22);
            this.hits.add(new double[]{1, p.x, p.z, Math.min(1.0, v / 6.0)});
         }

         p.vx += vx;
         p.vz += vz;
      }
   }

   public Phase phase = Phase.AIM;
   public Lane lane = new Lane(1023);
   /** Pins knocked down by each ball. */
   private final List<List<Integer>> rolls = List.of(new ArrayList<>(), new ArrayList<>());
   private int turn;
   public int standing = 1023;
   private int after;
   /** Seconds in this phase. */
   public double t;
   private double left;
   /** The bot has made up its mind. */
   public Throw next;
   private double wait;
   private int fell;

   Bowling(Rival rival, int level, String friend, boolean first, long seed) {
      super(Sport.BOWLING, rival, level, friend, first, seed);
      this.turn = rival == Rival.FRIEND && !first ? 1 : 0;
   }

   @Override
   public int turn() {
      return this.turn;
   }

   /** The first ball of a frame, or a new set of pins in the last one. */
   public boolean fresh() {
      return this.standing == 1023;
   }

   // ------------------------------------------------------------ playing

   /** Where all of this leads: the pins that stand afterwards. */
   private static int foresee(int standing, Throw t) {
      Lane l = new Lane(standing);
      l.let(t);
      while (l.step()) {
         l.hits.clear();
      }

      return l.standing();
   }

   /** The player lets go. */
   public void play(Throw t) {
      if (this.phase != Phase.AIM || this.turn != 0 || this.over) {
         return;
      }

      t = new Throw(clamp(t.x, -HALF + R * 0.6, HALF - R * 0.6), clamp(t.angle, -0.12, 0.12), clamp(t.speed, 4.5, 10.0), clamp(t.spin, -2.4, 2.4));
      this.after = foresee(this.standing, t);
      JsonObject o = new JsonObject();
      o.addProperty("x", t.x);
      o.addProperty("a", t.angle);
      o.addProperty("v", t.speed);
      o.addProperty("s", t.spin);
      o.addProperty("p", this.after);
      this.out.accept(o);
      this.roll(t);
   }

   @Override
   public void receive(JsonObject o) {
      // Whatever is still being shown is over then.
      for (int i = 0; i < 20000 && (this.phase != Phase.AIM || this.turn != 1 || this.next != null) && !this.over; i++) {
         this.tick(0.05);
      }

      this.after = o.get("p").getAsInt() & this.standing;
      this.next = new Throw(o.get("x").getAsDouble(), o.get("a").getAsDouble(), clamp(o.get("v").getAsDouble(), 4.0, 11.0), o.get("s").getAsDouble());
      this.wait = 0.9;
   }

   private void roll(Throw t) {
      this.lane = new Lane(this.standing);
      this.lane.let(t);
      this.phase = Phase.ROLL;
      this.t = 0.0;
      this.left = 0.0;
      this.happen("roll", t.x, 0.0, 0.0, t.speed / 10.0);
   }

   /** The bot tries a few throws in its head; a better one tries more, and does what it means to do. */
   private Throw think() {
      Throw best = null;
      int most = -1;
      for (int i = 0; i < new int[]{3, 8, 20}[this.level]; i++) {
         double aim = this.standing == 1023 ? (this.random.nextBoolean() ? 1 : -1) * 0.055 : this.anyPin();
         double x = this.random.nextDouble() * 0.7 - 0.35;
         double spin = this.random.nextDouble() * 1.6 - 0.8;
         double speed = 7.0 + this.random.nextDouble() * 1.6;
         // The spin carries it aside behind the oil.
         double angle = StrictMath.atan((aim - x - spin * 0.42 * 64.0 / (speed * speed)) / PINS);
         Throw t = new Throw(x, angle, speed, spin);
         int down = Integer.bitCount(this.standing) - Integer.bitCount(foresee(this.standing, t));
         if (down > most) {
            most = down;
            best = t;
         }
      }

      double off = new double[]{0.016, 0.0075, 0.003}[this.level];
      return new Throw(best.x, best.angle + this.random.nextGaussian() * off, best.speed + this.random.nextGaussian() * 0.2, best.spin + this.random.nextGaussian() * off * 12.0);
   }

   private double anyPin() {
      int n = this.random.nextInt(Integer.bitCount(this.standing));
      for (int i = 0; i < 10; i++) {
         if ((this.standing & 1 << i) != 0 && n-- == 0) {
            return SPOTS[i][0] + this.random.nextDouble() * 0.12 - 0.06;
         }
      }

      return 0.0;
   }

   @Override
   public void tick(double dt) {
      this.t += dt;
      if (this.over) {
         return;
      }

      switch (this.phase) {
         case AIM -> {
            if (this.turn == 1 && this.rival == Rival.BOT && this.next == null) {
               this.next = this.think();
               this.after = foresee(this.standing, this.next);
               this.wait = 1.7;
            }

            if (this.turn == 1 && this.next != null && (this.wait -= dt) <= 0.0) {
               Throw t = this.next;
               this.next = null;
               this.roll(t);
            }
         }
         case ROLL -> {
            this.left += dt;
            boolean on = true;
            while (this.left >= STEP && on) {
               this.left -= STEP;
               on = this.lane.step();
            }

            for (double[] h : this.lane.hits) {
               this.happen(h[0] == 1 ? "pin" : h[0] == 2 ? "gutter" : "pit", h[1], 0.1, h[2], h[3]);
            }

            this.lane.hits.clear();
            if (!on) {
               this.landed();
            }
         }
         case SWEEP -> {
            if (this.t > SWEEP) {
               this.set();
            }
         }
      }
   }

   public static final double SWEEP = 2.3;

   private void landed() {
      this.fell = Integer.bitCount(this.standing) - Integer.bitCount(this.after);
      boolean first = this.fresh();
      this.rolls.get(this.turn).add(this.fell);
      this.phase = Phase.SWEEP;
      this.t = 0.0;
      // What the other phone saw counts.
      for (int i = 0; i < 10; i++) {
         if ((this.after & 1 << i) != 0 && this.lane.pins[i].falling) {
            Pin p = this.lane.pins[i] = new Pin();
            p.x = SPOTS[i][0];
            p.z = PINS + SPOTS[i][1];
         } else if ((this.after & 1 << i) == 0) {
            this.lane.pins[i].falling = true;
         }
      }

      this.happen(first && this.fell == 10 ? "strike" : this.after == 0 ? "spare" : this.fell == 0 ? "none" : "count", 0.0, 0.5, PINS, this.fell);
   }

   /** Who throws next, and at what. */
   private void set() {
      List<Integer> r = this.rolls.get(this.turn);
      boolean done = this.practice || frameOver(r);
      this.standing = done || this.after == 0 ? 1023 : this.after;
      if (done && !this.practice) {
         if (this.players() == 2) {
            this.turn = 1 - this.turn;
         }

         if (frames(this.rolls.get(this.turn)) == 10) {
            this.end();
         }
      }

      this.lane = new Lane(this.standing);
      this.phase = Phase.AIM;
      this.t = 0.0;
      this.next = null;
      this.happen("set", 0.0, 0.0, PINS, 1.0);
   }

   // ------------------------------------------------------------ the score

   /** After this ball a frame is over. */
   static boolean frameOver(List<Integer> r) {
      int i = 0;
      for (int f = 0; f < 9; f++) {
         if (i >= r.size()) {
            return i == r.size();
         }

         i += r.get(i) == 10 ? 1 : 2;
         if (i == r.size()) {
            return true;
         } else if (i > r.size()) {
            return false;
         }
      }

      int n = r.size() - i;
      return n == 3 || n == 2 && r.get(i) + r.get(i + 1) < 10;
   }

   /** How many frames are over. */
   static int frames(List<Integer> r) {
      int i = 0;
      for (int f = 0; f < 9; f++) {
         if (i >= r.size()) {
            return f;
         }

         i += r.get(i) == 10 ? 1 : 2;
         if (i > r.size()) {
            return f;
         }
      }

      int n = r.size() - i;
      return n == 3 || n == 2 && r.get(i) + r.get(i + 1) < 10 ? 10 : 9;
   }

   /** The sum after each frame; -1 where it is not known yet. */
   static int[] sums(List<Integer> r) {
      int[] out = new int[10];
      java.util.Arrays.fill(out, -1);
      int i = 0;
      int sum = 0;
      for (int f = 0; f < 10; f++) {
         boolean strike = i < r.size() && r.get(i) == 10;
         boolean spare = !strike && i + 1 < r.size() && r.get(i) + r.get(i + 1) == 10;
         int need = strike || spare ? 3 : 2;
         if (i + need > r.size()) {
            break;
         }

         for (int k = 0; k < need; k++) {
            sum += r.get(i + k);
         }

         out[f] = sum;
         i += strike ? 1 : 2;
      }

      return out;
   }

   /** What stands in the small boxes of a frame ("X", "7", "/", "-"), and the sum below. */
   public String[] frame(int who, int f) {
      List<Integer> r = this.rolls.get(who);
      int i = 0;
      for (int k = 0; k < f; k++) {
         if (i >= r.size()) {
            return new String[]{"", "", "", ""};
         }

         i += r.get(i) == 10 ? 1 : 2;
      }

      String[] out = {"", "", "", ""};
      int up = 10;
      for (int k = 0; k < (f == 9 ? 3 : 2) && i + k < r.size(); k++) {
         int n = r.get(i + k);
         boolean whole = up == 10;
         up -= n;
         out[k] = up == 0 ? whole ? "X" : "/" : n == 0 ? "-" : "" + n;
         if (up == 0) {
            if (f < 9) {
               break;
            }

            up = 10;
         }
      }

      int sum = sums(r)[f];
      out[3] = sum < 0 ? "" : "" + sum;
      return out;
   }

   public int frameOf(int who) {
      return Math.min(9, frames(this.rolls.get(who)));
   }

   /** Pins that fell with the last ball. */
   public int fell() {
      return this.fell;
   }

   @Override
   public int score(int who) {
      // Before the bonus is known, the pins themselves count.
      int best = 0;
      for (int s : sums(this.rolls.get(who))) {
         best = Math.max(best, s);
      }

      return best;
   }

   /** Begins a lesson anew with these pins. */
   void drill(int pins) {
      this.standing = pins;
      this.lane = new Lane(pins);
      this.phase = Phase.AIM;
      this.t = 0.0;
   }
}
