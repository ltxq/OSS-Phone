package dev.ossphone.sport;

import com.google.gson.JsonObject;
import java.util.Random;

/** Golf: three or six holes on one of three courses. The ball flies with drag, lift and wind, bounces, and rolls with the slope. Metres and seconds. */
public final class Golf extends Match {
   private static final double G = 9.81;
   private static final double STEP = 1.0 / 120.0;
   private static final double DRAG = 0.0042;
   private static final double LIFT = 0.0036;
   private static final double SIDE = 0.0018;
   /** Wider than a real one: it is seen on a phone. */
   public static final double CUP = 0.11;
   public static final double SWING = 0.34;
   private static final double[] PUTTS = {3.0, 6.0, 12.0, 25.0, 45.0};

   public enum Phase { AIM, SWING, FLY, REST }

   /**
    * One stroke: the club, how hard (1 is a full swing), which way (radians from straight ahead, right is more), how much it
    * curves (right is more), where the ball is met (above 0 is low on the ball: it goes up), and how far a full putt rolls.
    */
   public record Stroke(Club club, double power, double angle, double curve, double strike, double reach) {
   }

   /** Something on its way. */
   static final class Ball {
      double x;
      double y;
      double z;
      double vx;
      double vy;
      double vz;
      double spin;
      double curve;
      boolean rolls;
      boolean cup;
      /** Over the hole; it will drop; how far the edge has turned it, and for how long it was at it. */
      boolean over;
      boolean falls;
      double bent;
      double rimmed;
      boolean wet;
      double t;
      double dryX;
      double dryZ;
      double top;
      double landX = Double.NaN;
      double landZ;
      int bounces;
      String said;
      double force;
   }

   public Phase phase = Phase.AIM;
   public double t;
   public int at;
   private int turn;
   /** Where the two balls lie: x, z. */
   public final double[][] lie = new double[2][2];
   private final int[][] strokes = new int[2][Hole.RANGE];
   private final boolean[] in = new boolean[2];
   /** How many holes are played, and where. */
   public int holes = 3;
   public Hole.Course course = Hole.Course.PLAINS;
   /** How well the last swing was measured: 0 nothing to say, 1 exactly right, 2 too hard, 3 too soft. */
   public int touch;
   /** Blowing towards x and z, in metres a second. */
   public double windX;
   public double windZ;
   // How the player stands.
   public Club club = Club.DRIVER;
   public double aim;
   public double strike;
   public double pull;
   public double bend;
   public Ball ball;
   private Stroke stroke;
   private double left;
   /** Where it ends: x, z, extra strokes, 1 if it is in. */
   private double[] end;
   private double[] theirs;
   private Stroke plan;
   private double wait;
   private int best = -1;
   /** What the last stroke was: for the words on the screen. */
   public String said = "";
   public double flew;
   // The school.
   public int lesson = -1;
   public boolean passed;

   Golf(Rival rival, int level, String friend, boolean first, long seed) {
      super(Sport.GOLF, rival, level, friend, first, seed);
      this.turn = rival == Rival.FRIEND && !first ? 1 : 0;
      this.tee();
   }

   public Hole hole() {
      return Hole.of(this.course, this.at);
   }

   /** Where it is played; before the first stroke. */
   public void on(Hole.Course where, int many) {
      this.course = where;
      this.holes = many;
      this.tee();
   }

   @Override
   public int turn() {
      return this.turn;
   }

   private void tee() {
      java.util.Arrays.fill(this.in, false);
      this.lie[0] = new double[]{0.0, 0.0};
      this.lie[1] = new double[]{0.0, 0.0};
      Random r = new Random(this.seed * 17L + this.at * 101L);
      double force = this.at >= Hole.RANGE ? 0.0 : this.course.calm + r.nextDouble() * (this.course.storm - this.course.calm);
      double from = r.nextDouble() * Math.PI * 2.0;
      this.windX = Math.sin(from) * force;
      this.windZ = Math.cos(from) * force;
      this.address();
   }

   public double wind() {
      return Math.hypot(this.windX, this.windZ);
   }

   /** To the hole, from where that ball lies. */
   public double left(int who) {
      return Math.hypot(this.hole().cupX - this.lie[who][0], this.hole().cupZ - this.lie[who][1]);
   }

   public Hole.Ground ground(int who) {
      return this.hole().ground(this.lie[who][0], this.lie[who][1]);
   }

   /** Stands to the ball: towards the hole, with a club that fits. */
   private void address() {
      this.phase = Phase.AIM;
      this.t = 0.0;
      this.pull = 0.0;
      this.bend = 0.0;
      this.strike = 0.0;
      this.ball = null;
      this.aim = this.towards(this.turn);
      this.club = this.suggest(this.turn);
   }

   private double towards(int who) {
      this.advise(who);
      return this.adviceAim;
   }

   public Club suggest(int who) {
      this.advise(who);
      return this.adviceClub;
   }

   private String advised = "";
   private double adviceAim;
   private double advicePower;
   private Club adviceClub = Club.DRIVER;

   /** What a caddie would say: straight at the flag if that can be reached, or else along the way, round corners and trees. */
   private void advise(int who) {
      double x = this.lie[who][0];
      double z = this.lie[who][1];
      String now = this.course + "/" + this.at + "/" + this.lesson + "/" + x + "/" + z + "/" + this.windX;
      if (now.equals(this.advised)) {
         return;
      }

      this.advised = now;
      Hole h = this.hole();
      Hole.Ground g = h.ground(x, z);
      double far = this.left(who);
      double flag = Math.atan2(h.cupX - x, h.cupZ - z);
      this.adviceAim = flag;
      this.adviceClub = this.nearest(g, far);
      this.advicePower = this.adviceClub == Club.PUTTER ? 1.0 : Math.min(1.0, far / (this.adviceClub.carry * this.lies(this.adviceClub, g)));
      if (this.adviceClub == Club.PUTTER || this.lesson >= 0 || far < 45.0) {
         return;
      }

      double[] e = this.foresee(new Stroke(this.adviceClub, this.advicePower, flag, 0.0, 0.0, 1.0), x, z);
      if (this.adviceClub.carry * this.lies(this.adviceClub, g) >= far - 4.0 && e[2] < 0.5 && Math.hypot(e[0] - h.cupX, e[1] - h.cupZ) < 0.2 * far + 6.0) {
         return;
      }

      // First where each stroke would come down if nothing stood in its way, then the best of them for real.
      java.util.List<double[]> all = new java.util.ArrayList<>();
      for (int i = -26; i <= 26; i++) {
         double a = flag + i * 0.055;
         double[] best = null;
         for (Club c : Club.values()) {
            double carry = c.carry * this.lies(c, g);
            if (c == Club.PUTTER || !this.usable(c, g) || carry < 60.0) {
               continue;
            }

            carry = Math.min(carry, Math.abs(i) < 4 ? far : carry);
            double cost = this.cost(h, new double[]{x + Math.sin(a) * carry * 1.05, z + Math.cos(a) * carry * 1.05, 0.0, 0.0}) + (h.ground(x + Math.sin(a) * carry, z + Math.cos(a) * carry) == Hole.Ground.WATER ? 80.0 : 0.0);
            if (best == null || cost < best[0]) {
               best = new double[]{cost, a, c.ordinal(), carry / (c.carry * this.lies(c, g))};
            }
         }

         all.add(best);
      }

      all.sort(java.util.Comparator.comparingDouble(o -> o[0]));
      double least = 1.0E9;
      for (int i = 0; i < 16; i++) {
         double[] o = all.get(i);
         if (o[0] > least + 25.0) {
            break;
         }

         Club c = Club.values()[(int)o[2]];
         double cost = this.cost(h, this.foresee(new Stroke(c, o[3], o[1], 0.0, 0.0, 1.0), x, z));
         if (cost < least) {
            least = cost;
            this.adviceAim = o[1];
            this.adviceClub = c;
            this.advicePower = o[3];
         }
      }
   }

   private Club nearest(Hole.Ground g, double far) {
      if (g == Hole.Ground.GREEN || g == Hole.Ground.FAIRWAY && far < 16.0) {
         return Club.PUTTER;
      }

      Club best = this.usable(Club.DRIVER, g) ? Club.DRIVER : Club.WOOD;
      for (Club c : Club.values()) {
         if (c != Club.PUTTER && this.usable(c, g) && c.carry * this.lies(c, g) >= far - 4.0) {
            best = c;
         }
      }

      return g == Hole.Ground.SAND && far < 60.0 ? Club.SAND : best;
   }

   /** How bad it is for a ball to end there: how far it still is, and what it lies on. */
   private double cost(Hole h, double[] e) {
      if (e[3] > 0.5) {
         return -50.0;
      }

      double left = Math.hypot(h.cupX - e[0], h.cupZ - e[1]);
      if (left > 60.0) {
         left = Math.max(left, h.still(e[0], e[1]));
      }

      return left + e[2] * 90.0 + switch (h.ground(e[0], e[1])) {
         case SAND -> 25.0;
         case ROUGH -> 14.0;
         case WATER, OUT -> 120.0;
         default -> 0.0;
      };
   }

   /** A driver needs the tee. */
   public boolean usable(Club c, Hole.Ground g) {
      return c != Club.DRIVER || g == Hole.Ground.TEE;
   }

   /** How much of a full swing this club gets out of that ground. */
   public double lies(Club c, Hole.Ground g) {
      if (g == Hole.Ground.SAND) {
         return c == Club.SAND ? 0.88 : c == Club.PITCH ? 0.68 : c == Club.PUTTER ? 0.3 : 0.45;
      } else if (g == Hole.Ground.ROUGH || g == Hole.Ground.OUT) {
         return c == Club.PUTTER ? 0.4 : c == Club.HYBRID ? 0.92 : c.ordinal() >= Club.IRON9.ordinal() ? 0.9 : c == Club.WOOD ? 0.7 : 0.82;
      }

      return 1.0;
   }

   /** How far a full putt goes: chosen for the distance, so that short ones can be measured out. */
   public double reach() {
      double far = this.left(this.turn);
      for (double p : PUTTS) {
         if (p > far * 1.25) {
            return p;
         }
      }

      return PUTTS[PUTTS.length - 1];
   }

   /** How far this swing should go in still air. */
   public double expects(double power) {
      return this.club == Club.PUTTER ? this.reach() * power : this.club.carry * power * this.lies(this.club, this.ground(this.turn));
   }

   // ------------------------------------------------------------ the ball

   private Ball strike(Stroke s, double x, double z) {
      Hole h = this.hole();
      Hole.Ground g = h.ground(x, z);
      Ball b = new Ball();
      b.x = b.dryX = x;
      b.z = b.dryZ = z;
      b.y = h.height(x, z);
      b.top = b.y;
      if (s.club == Club.PUTTER) {
         double v = Math.sqrt(2.0 * g.brake * s.reach * s.power) * Math.sqrt(g == Hole.Ground.GREEN ? 1.0 : 0.75);
         b.vx = Math.sin(s.angle) * v;
         b.vz = Math.cos(s.angle) * v;
         b.rolls = true;
         return b;
      }

      double v = s.club.speed() * Math.pow(Math.max(0.02, s.power) * this.lies(s.club, g), 0.58);
      double up = Math.toRadians(s.club.loft + s.strike * 6.0);
      b.vy = Math.sin(up) * v;
      b.vx = Math.sin(s.angle) * Math.cos(up) * v;
      b.vz = Math.cos(s.angle) * Math.cos(up) * v;
      b.spin = Math.max(0.1, s.club.spin * (1.0 + s.strike * 0.3) * (g == Hole.Ground.ROUGH ? 0.6 : 1.0));
      b.curve = s.curve;
      b.y += 0.05;
      return b;
   }

   private static void fly(Ball b, double windX, double windZ, double above) {
      double gust = Math.min(1.0, 0.35 + Math.max(0.0, above) / 14.0);
      double rx = b.vx - windX * gust;
      double rz = b.vz - windZ * gust;
      double v = Math.sqrt(rx * rx + b.vy * b.vy + rz * rz);
      double flat = Math.sqrt(rx * rx + rz * rz) + 1.0E-9;
      double lift = LIFT * b.spin * v;
      // The lift stands on the way it flies, away from the ground; the curve goes to the side.
      double ax = -DRAG * v * rx - lift * b.vy * rx / flat + SIDE * b.curve * v * rz;
      double az = -DRAG * v * rz - lift * b.vy * rz / flat - SIDE * b.curve * v * rx;
      double ay = -G - DRAG * v * b.vy + lift * flat;
      b.vx += ax * STEP;
      b.vy += ay * STEP;
      b.vz += az * STEP;
      b.x += b.vx * STEP;
      b.y += b.vy * STEP;
      b.z += b.vz * STEP;
      b.spin *= 1.0 - 0.05 * STEP;
   }

   /** How far a ball flies over flat ground in still air. */
   static double carry(Club c, double speed) {
      Ball b = new Ball();
      double up = Math.toRadians(c.loft);
      b.vy = Math.sin(up) * speed;
      b.vz = Math.cos(up) * speed;
      b.spin = c.spin;
      b.y = 0.02;
      while (b.y > 0.0) {
         fly(b, 0.0, 0.0, b.y);
      }

      return b.z;
   }

   /** One small step; false when it lies still, is in the hole or in the water. */
   private boolean step(Ball b) {
      Hole h = this.hole();
      b.t += STEP;
      if (b.t > 40.0) {
         return false;
      }

      if (!b.rolls) {
         double ground = h.height(b.x, b.z);
         fly(b, this.windX, this.windZ, b.y - ground);
         b.top = Math.max(b.top, b.y);
         this.leaves(b);
         ground = h.height(b.x, b.z);
         if (b.y <= ground && b.vy < 3.0) {
            b.y = ground;
            return this.bounce(b, h);
         }

         return true;
      }

      Hole.Ground g = h.ground(b.x, b.z);
      if (g == Hole.Ground.WATER) {
         return this.splash(b);
      }

      this.dry(b);
      double e = 0.25;
      double sx = (h.height(b.x + e, b.z) - h.height(b.x - e, b.z)) / (2.0 * e);
      double sz = (h.height(b.x, b.z + e) - h.height(b.x, b.z - e)) / (2.0 * e);
      double v = Math.sqrt(b.vx * b.vx + b.vz * b.vz);
      double pullX = -sx * G * 0.71;
      double pullZ = -sz * G * 0.71;
      double brake = g.brake * STEP;
      if (v <= brake * 1.5 && Math.hypot(pullX, pullZ) <= g.brake) {
         return false;
      }

      b.vx += pullX * STEP;
      b.vz += pullZ * STEP;
      v = Math.sqrt(b.vx * b.vx + b.vz * b.vz);
      double k = v > brake ? (v - brake) / v : 0.0;
      b.vx *= k;
      b.vz *= k;
      double wasX = b.x;
      double wasZ = b.z;
      b.x += b.vx * STEP;
      b.z += b.vz * STEP;
      b.y = h.height(b.x, b.z);
      return !this.rim(b, h, v);
   }

   /** The fastest a ball that comes straight over the hole's middle may be to drop. */
   private static final double DROPS = 2.3;
   /** How hard the edge pulls a ball round that is half over it; and the most it can turn one. */
   private static final double PULL = 13.0;
   private static final double ROUND = 2.5;

   /**
    * The hole and its edge. A slow ball drops, and the farther from the middle it comes, the slower it has to be. One that
    * is a little too fast is swung round by the edge and thrown out to the side; straight over the middle it hits the far
    * edge and jumps. True when it is in.
    */
   private boolean rim(Ball b, Hole h, double v) {
      double x = h.cupX - b.x;
      double z = h.cupZ - b.z;
      double far = Math.hypot(x, z);
      if (far >= CUP || v < 1.0E-6) {
         if (b.over) {
            b.over = false;
            if (!b.falls && b.bent > 0.35) {
               b.said = "lip";
               b.force = Math.min(1.0, b.bent / ROUND);
            }
         }

         return false;
      }

      // How far beside the ball's way the middle is; more than 0: to its left.
      double side = (x * b.vz - z * b.vx) / v;
      if (!b.over) {
         b.over = true;
         b.bent = 0.0;
         b.rimmed = 0.0;
         double off = Math.min(1.0, Math.abs(side) / CUP);
         // The time over the hole is what there is to fall in: the way across it is shorter beside the middle.
         double most = DROPS * Math.max(0.12, (Math.sqrt(1.0 - off * off) - 0.1) / 0.9);
         b.falls = v < most;
         if (!b.falls) {
            if (off < 0.3 && v < most * 1.7) {
               // Against the far edge, and up.
               b.vx *= 0.45;
               b.vz *= 0.45;
               b.vy = 0.7 + 0.25 * v;
               b.y += 0.01;
               b.rolls = false;
               b.over = false;
               b.said = "lip";
               b.force = 1.0;
               return false;
            }

            double k = off < 0.3 ? 0.85 : 0.75;
            b.vx *= k;
            b.vz *= k;
         }
      }

      b.rimmed += STEP;
      double turn = PULL * Math.min(1.0, Math.abs(side) / (0.4 * CUP)) / Math.max(0.25, v) * STEP;
      if (!b.falls) {
         turn = Math.min(turn, ROUND - b.bent);
      }

      b.bent += turn;
      double w = side > 0.0 ? turn : -turn;
      double c = Math.cos(w);
      double s = Math.sin(w);
      double vx = b.vx * c + b.vz * s;
      b.vz = b.vz * c - b.vx * s;
      b.vx = vx;
      if (!b.falls) {
         return false;
      }

      // Round and down.
      double in = Math.min(far, (0.12 + b.rimmed * 1.2) * STEP);
      b.x += x / Math.max(far, 1.0E-6) * in;
      b.z += z / Math.max(far, 1.0E-6) * in;
      if (far < CUP * 0.35 || b.rimmed > 0.5) {
         b.cup = true;
         b.x = h.cupX;
         b.z = h.cupZ;
      }

      return b.cup;
   }

   private void dry(Ball b) {
      Hole.Ground g = this.hole().ground(b.x, b.z);
      if (g != Hole.Ground.WATER && g != Hole.Ground.OUT) {
         b.dryX = b.x;
         b.dryZ = b.z;
      }
   }

   private boolean splash(Ball b) {
      b.wet = true;
      b.said = "splash";
      b.force = 1.0;
      return false;
   }

   private boolean bounce(Ball b, Hole h) {
      Hole.Ground g = h.ground(b.x, b.z);
      if (Double.isNaN(b.landX)) {
         b.landX = b.x;
         b.landZ = b.z;
      }

      b.bounces++;
      if (g == Hole.Ground.WATER) {
         return this.splash(b);
      }

      double e = 0.3;
      double nx = -(h.height(b.x + e, b.z) - h.height(b.x - e, b.z)) / (2.0 * e);
      double nz = -(h.height(b.x, b.z + e) - h.height(b.x, b.z - e)) / (2.0 * e);
      double n = Math.sqrt(nx * nx + 1.0 + nz * nz);
      nx /= n;
      nz /= n;
      double ny = 1.0 / n;
      double into = b.vx * nx + b.vy * ny + b.vz * nz;
      double tx = b.vx - nx * into;
      double ty = b.vy - ny * into;
      double tz = b.vz - nz * into;
      // Backspin bites on the green and on the fairway.
      double keep = g == Hole.Ground.SAND ? 0.12 : g == Hole.Ground.ROUGH || g == Hole.Ground.OUT ? 0.5 : 0.74 - 0.5 * Math.min(1.0, b.spin);
      double up = -into * g.bounce;
      b.said = g == Hole.Ground.SAND ? "sand" : "bounce";
      b.force = Math.min(1.0, -into / 20.0);
      b.spin *= 0.45;
      b.curve *= 0.3;
      b.vx = tx * keep + nx * up;
      b.vy = ty * keep + ny * up;
      b.vz = tz * keep + nz * up;
      this.dry(b);
      if (up < 0.55) {
         b.rolls = true;
         b.vy = 0.0;
      }

      return true;
   }

   /** Trees catch what flies into them. */
   private void leaves(Ball b) {
      for (Hole.Tree t : this.hole().trees) {
         double dx = b.x - t.x();
         double r = 2.3 * t.size();
         if (dx > r || dx < -r) {
            continue;
         }

         double dz = b.z - t.z();
         if (dz > r || dz < -r) {
            continue;
         }

         // The trunk throws it back.
         double trunk = 0.24 * t.size();
         if (dx * dx + dz * dz < trunk * trunk && b.y < t.y() + 3.3 * t.size() && dx * b.vx + dz * b.vz < 0.0) {
            double n = Math.sqrt(dx * dx + dz * dz) + 1.0E-6;
            double into = (b.vx * dx + b.vz * dz) / n;
            b.vx = (b.vx - 2.0 * into * dx / n) * 0.35;
            b.vz = (b.vz - 2.0 * into * dz / n) * 0.35;
            b.curve = 0.0;
            b.said = "leaves";
            b.force = 1.0;
         }

         double dy = b.y - t.y() - 4.6 * t.size();
         if (dx * dx + dz * dz + dy * dy < r * r) {
            double v = Math.sqrt(b.vx * b.vx + b.vz * b.vz);
            if (v > 5.0) {
               b.vx *= 0.9;
               b.vz *= 0.9;
               b.vy *= 0.93;
               if (b.said == null) {
                  b.said = "leaves";
                  b.force = 0.7;
               }
            }
         }
      }
   }

   /** Where it ends: x, z, extra strokes, 1 if in the hole. */
   private double[] foresee(Stroke s, double x, double z) {
      Ball b = this.strike(s, x, z);
      while (this.step(b)) {
      }

      return this.ends(b);
   }

   /**
    * Where a full swing would go from here with what is chosen now, in this wind, for the map: x, z, and 0 in the air,
    * 1 on the ground, 2 lost.
    */
   public double[][] flight() {
      Ball b = this.strike(new Stroke(this.club, 1.0, this.aim, 0.0, this.strike, this.reach()), this.lie[0][0], this.lie[0][1]);
      java.util.List<double[]> out = new java.util.ArrayList<>();
      boolean landed = b.rolls;
      double was = b.y;
      double fell = 0.0;
      out.add(new double[]{b.x, b.z, landed ? 1.0 : 0.0});
      for (int i = 0; this.step(b); i++) {
         boolean up = !b.rolls && b.y > was;
         // It comes down where it stops falling.
         boolean bounce = !landed && b.t > 0.2 && (b.rolls || up && fell < 0.0);
         fell = b.y - was;
         was = b.y;
         landed |= bounce;
         if (bounce || i % 12 == 0) {
            out.add(new double[]{b.x, b.z, landed ? 1.0 : 0.0});
         }
      }

      boolean lost = b.wet || !b.cup && this.hole().ground(b.x, b.z) == Hole.Ground.OUT;
      out.add(new double[]{b.x, b.z, lost ? 2.0 : 1.0});
      return out.toArray(new double[0][]);
   }

   private double[] ends(Ball b) {
      boolean out = b.wet || !b.cup && this.hole().ground(b.x, b.z) == Hole.Ground.OUT;
      return new double[]{out ? b.dryX : b.x, out ? b.dryZ : b.z, out ? 1.0 : 0.0, b.cup ? 1.0 : 0.0};
   }

   // ------------------------------------------------------------ playing

   public void choose(Club c) {
      if (this.mine() && this.usable(c, this.ground(0))) {
         this.club = c;
      }
   }

   public boolean mine() {
      return this.phase == Phase.AIM && this.turn == 0 && !this.over;
   }

   /** The player swings: {@code power} up to 1.12, more than 1 is hard to control. */
   public void swing(double power, double curve) {
      if (!this.mine() || power < 0.03) {
         return;
      }

      power = Math.min(1.12, power);
      double angle = this.aim;
      this.touch = 0;
      if (this.club != Club.PUTTER) {
         // Stopped where it is exactly right, the ball goes dead straight; the farther off, the more it swerves.
         double off = power - this.right(curve);
         this.touch = Math.abs(off) <= EXACT ? 1 : off > 0.0 ? 2 : 3;
         double bad = clamp((Math.abs(off) - EXACT) / 0.3, 0.0, 1.0);
         double side = (this.random.nextBoolean() ? 1.0 : -1.0) * bad * (0.8 + this.random.nextDouble() * 0.4);
         angle += side * 0.075;
         curve = clamp(curve + side * 1.1, -1.5, 1.5);
      }

      Stroke s = new Stroke(this.club, power, angle, this.club == Club.PUTTER ? 0.0 : curve, this.strike, this.reach());
      this.end = this.foresee(s, this.lie[0][0], this.lie[0][1]);
      JsonObject o = new JsonObject();
      o.addProperty("c", s.club.ordinal());
      o.addProperty("p", s.power);
      o.addProperty("a", s.angle);
      o.addProperty("b", s.curve);
      o.addProperty("s", s.strike);
      o.addProperty("r", s.reach);
      o.addProperty("x", this.end[0]);
      o.addProperty("z", this.end[1]);
      o.addProperty("e", this.end[2]);
      o.addProperty("in", this.end[3]);
      this.out.accept(o);
      this.go(s);
   }

   private static final double EXACT = 0.025;

   /** How hard this swing has to be to go as far as the flag is, with the wind and the hills; a full one if that is not enough. */
   double right(double curve) {
      if (this.lesson == 0) {
         return 1.0;
      }

      double far = this.left(0);
      // Not at the flag but round a corner: all of the bar.
      if (Math.abs(Math.IEEEremainder(this.aim - Math.atan2(this.hole().cupX - this.lie[0][0], this.hole().cupZ - this.lie[0][1]), Math.PI * 2.0)) > 0.2) {
         return 1.0;
      }

      double lo = 0.03;
      double hi = 1.0;
      if (this.goes(hi, curve) <= far) {
         return hi;
      }

      for (int i = 0; i < 9; i++) {
         double mid = (lo + hi) * 0.5;
         if (this.goes(mid, curve) < far) {
            lo = mid;
         } else {
            hi = mid;
         }
      }

      return (lo + hi) * 0.5;
   }

   private double goes(double power, double curve) {
      double x = this.lie[0][0];
      double z = this.lie[0][1];
      Ball b = this.strike(new Stroke(this.club, power, this.aim, curve, this.strike, this.reach()), x, z);
      while (this.step(b)) {
      }

      return Math.hypot(b.x - x, b.z - z);
   }

   private void go(Stroke s) {
      this.stroke = s;
      this.club = s.club;
      this.aim = s.angle;
      this.pull = Math.min(1.0, s.power);
      this.phase = Phase.SWING;
      this.t = 0.0;
   }

   @Override
   public void receive(JsonObject o) {
      for (int i = 0; i < 8000 && (this.phase != Phase.AIM || this.turn != 1 || this.plan != null) && !this.over; i++) {
         this.tick(0.05);
      }

      Club c = Club.values()[(int)clamp(o.get("c").getAsInt(), 0, Club.values().length - 1)];
      this.plan = new Stroke(c, clamp(o.get("p").getAsDouble(), 0.0, 1.2), o.get("a").getAsDouble(), clamp(o.get("b").getAsDouble(), -1.5, 1.5), clamp(o.get("s").getAsDouble(), -1.0, 1.0), clamp(o.get("r").getAsDouble(), 1.0, 60.0));
      this.theirs = new double[]{o.get("x").getAsDouble(), o.get("z").getAsDouble(), clamp(o.get("e").getAsDouble(), 0.0, 1.0), o.get("in").getAsDouble()};
      this.wait = 3.0;
   }

   /** Tries strokes in its head and takes the one that ends best; then its hands do almost that. */
   private void think() {
      double x = this.lie[1][0];
      double z = this.lie[1][1];
      Hole h = this.hole();
      double ahead = this.towards(1);
      Club first = this.suggest(1);
      double reach = this.reach();
      Stroke best = null;
      double least = 1.0E9;
      int tries = new int[]{26, 60, 110}[this.level];
      for (int i = 0; i < tries; i++) {
         Club c = first;
         double power;
         double angle;
         if (c == Club.PUTTER) {
            power = clamp(this.left(1) / reach * (0.85 + this.random.nextDouble() * 0.6), 0.03, 1.0);
            angle = ahead + this.random.nextGaussian() * 0.05;
         } else {
            int k = first.ordinal() + (i % 4 == 3 ? -1 : 0);
            c = Club.values()[Math.max(this.usable(Club.DRIVER, this.ground(1)) ? 0 : 1, k)];
            power = i == 0 ? this.advicePower : clamp(this.advicePower * first.carry / c.carry * (0.78 + this.random.nextDouble() * 0.34), 0.1, 1.0);
            angle = i == 0 ? ahead : ahead + this.random.nextGaussian() * 0.09;
         }

         Stroke s = new Stroke(c, power, angle, 0.0, 0.0, reach);
         double[] e = this.foresee(s, x, z);
         double cost = this.cost(h, e);
         if (cost < least) {
            least = cost;
            best = s;
         }
      }

      double off = new double[]{1.15, 0.75, 0.42}[this.level];
      boolean putt = best.club == Club.PUTTER;
      this.plan = new Stroke(best.club, clamp(best.power * (1.0 + this.random.nextGaussian() * off * (putt ? 0.13 : 0.07)), 0.02, 1.05), best.angle + this.random.nextGaussian() * off * (putt ? 0.03 : 0.05),
         putt ? 0.0 : this.random.nextGaussian() * off * 0.3, 0.0, best.reach);
      this.theirs = null;
      this.wait = 3.7;
   }

   @Override
   public void tick(double dt) {
      this.t += dt;
      if (this.over) {
         return;
      }

      switch (this.phase) {
         case AIM -> {
            if (this.turn == 1) {
               if (this.plan == null && this.rival == Rival.BOT) {
                  this.think();
               }

               if (this.plan != null) {
                  this.wait -= dt;
                  this.club = this.plan.club;
                  this.aim = this.plan.angle;
                  this.pull = clamp(1.0 - (this.wait - 0.1) / 0.8, 0.0, 1.0) * this.plan.power;
                  if (this.wait <= 0.0) {
                     Stroke s = this.plan;
                     this.plan = null;
                     this.end = this.theirs != null ? this.theirs : this.foresee(s, this.lie[1][0], this.lie[1][1]);
                     this.touch = 0;
                     this.go(s);
                  }
               }
            }
         }
         case SWING -> {
            if (this.t >= SWING * 0.55) {
               this.ball = this.strike(this.stroke, this.lie[this.turn][0], this.lie[this.turn][1]);
               this.phase = Phase.FLY;
               this.t = 0.0;
               this.left = 0.0;
               this.strokes[this.turn][Math.min(Hole.RANGE - 1, this.at)]++;
               this.happen(this.stroke.club == Club.PUTTER ? "putt" : this.stroke.club.wood() ? "drive" : "iron", this.ball.x, this.ball.y, this.ball.z, this.stroke.power);
            }
         }
         case FLY -> {
            this.left += dt;
            boolean on = true;
            while (this.left >= STEP && on) {
               this.left -= STEP;
               on = this.step(this.ball);
               if (this.ball.said != null) {
                  this.happen(this.ball.said, this.ball.x, this.ball.y, this.ball.z, this.ball.force);
                  this.ball.said = null;
               }
            }

            if (!on) {
               this.lies();
            }
         }
         case REST -> {
            if (this.t > (this.in[this.turn] ? 2.6 : 1.7)) {
               this.next();
            }
         }
      }
   }

   private void lies() {
      double fromX = this.lie[this.turn][0];
      double fromZ = this.lie[this.turn][1];
      // Also into the water it flew that far.
      boolean lost = this.end[2] > 0.5;
      this.flew = Math.hypot((lost ? this.ball.x : this.end[0]) - fromX, (lost ? this.ball.z : this.end[1]) - fromZ);
      this.lie[this.turn] = new double[]{this.end[0], this.end[1]};
      this.in[this.turn] = this.end[3] > 0.5;
      this.phase = Phase.REST;
      this.t = 0.0;
      int[] s = this.strokes[this.turn];
      int h = Math.min(Hole.RANGE - 1, this.at);
      if (this.end[2] > 0.5) {
         s[h]++;
         this.said = (this.ball.wet ? "In the water" : "Out of bounds") + "  +1";
      } else if (this.in[this.turn]) {
         int d = s[h] - this.hole().par;
         this.said = this.practice ? "In the hole!" : s[h] == 1 ? "Hole in one!" : d <= -3 ? "Albatross!" : d == -2 ? "Eagle!" : d == -1 ? "Birdie!" : d == 0 ? "Par" : d == 1 ? "Bogey" : d == 2 ? "Double bogey" : "+" + d;
         this.happen("cup", this.end[0], this.hole().height(this.end[0], this.end[1]), this.end[1], d < 0 ? 1.0 : 0.6);
      } else {
         this.said = this.hole().ground(this.end[0], this.end[1]).label;
      }

      if (this.practice) {
         this.judge(fromX);
         return;
      }

      if (!this.in[this.turn] && s[h] >= this.hole().par + 5) {
         // Enough of this hole.
         this.in[this.turn] = true;
         this.said = "Picked up";
      }
   }

   private void next() {
      if (this.practice) {
         if (this.lesson >= 0) {
            // Again, with the club that was chosen.
            Club c = this.club;
            this.teach(this.lesson);
            this.club = c;
         } else {
            this.tee();
         }

         return;
      }

      boolean two = this.players() == 2;
      if (this.in[0] && (!two || this.in[1])) {
         if (this.at == this.holes - 1) {
            this.end();
            return;
         }

         // Who needed fewer strokes begins; after a tie it stays as it was.
         int a = this.strokes[0][this.at];
         int b = this.strokes[1][this.at];
         int begins = !two ? 0 : a != b ? a < b ? 0 : 1 : this.best >= 0 ? this.best : this.rival == Rival.FRIEND && !this.first ? 1 : 0;
         this.best = begins;
         this.at++;
         this.turn = begins;
         this.tee();
         this.happen("hole", 0.0, 0.0, 0.0, this.at);
         return;
      }

      if (two) {
         // Whoever is farther away.
         this.turn = this.in[0] ? 1 : this.in[1] ? 0 : Math.abs(this.left(0) - this.left(1)) < 0.001 ? 1 - this.turn : this.left(0) > this.left(1) ? 0 : 1;
      }

      this.address();
   }

   public int strokes(int who, int hole) {
      return this.strokes[who][hole];
   }

   public boolean in(int who) {
      return this.in[who];
   }

   @Override
   public int score(int who) {
      int n = 0;
      for (int s : this.strokes[who]) {
         n += s;
      }

      return n;
   }

   /** Over or under par, of the holes that are done. */
   public int toPar(int who) {
      int d = 0;
      for (int i = 0; i < Hole.RANGE; i++) {
         if (i < this.at || i == this.at && this.in[who]) {
            d += this.strokes[who][i] - Hole.of(this.course, i).par;
         }
      }

      return d;
   }

   @Override
   protected int better() {
      int d = Integer.compare(this.score(1), this.score(0));
      return d > 0 ? 0 : d < 0 ? 1 : -1;
   }

   public double ballX() {
      return this.ball != null && this.phase == Phase.FLY ? this.ball.x : this.lie[this.turn][0];
   }

   public double ballY() {
      return this.ball != null && this.phase == Phase.FLY ? this.ball.y : this.hole().height(this.lie[this.turn][0], this.lie[this.turn][1]);
   }

   public double ballZ() {
      return this.ball != null && this.phase == Phase.FLY ? this.ball.z : this.lie[this.turn][1];
   }

   public boolean rolling() {
      return this.ball != null && this.phase == Phase.FLY && this.ball.rolls;
   }

   // ------------------------------------------------------------ the school

   public record Lesson(String title, String[] text, String goal, Club club) {
   }

   public static final Lesson[] LESSONS = {
      new Lesson("The long one", new String[]{"The driver has the longest shaft and", "the flattest face: low, far, and it runs.", "Pull all the way down and let go."}, "Send it past 220 yards", Club.DRIVER),
      new Lesson("The right club", new String[]{"More loft: higher, shorter, stops sooner.", "The flag is 137 yards away. Which club flies", "that far with a full swing?"}, "Stop within 16 yards of the flag", null),
      new Lesson("Into the wind", new String[]{"The arrow shows where the wind blows.", "It pushes high balls most. Aim against", "it: drag sideways to turn."}, "Stop within 16 yards of the flag", Club.IRON7),
      new Lesson("Draw and fade", new String[]{"Pull down and to a side: the ball", "leaves straight and bends that way.", "Aim away from the flag, bend it back."}, "Bend it and stop within 27 yards", Club.IRON7),
      new Lesson("Out of the sand", new String[]{"Sand swallows power. The sand wedge", "slides under the ball and lifts it out.", "Swing harder than it looks."}, "Get onto the green", Club.SAND),
      new Lesson("Putting", new String[]{"The green leans, and the ball rolls down", "that way. Aim to the high side, just", "hard enough to pass the hole."}, "Hole it", Club.PUTTER)
   };

   /** Sets up a lesson. */
   public void teach(int which) {
      this.lesson = which;
      this.practice = true;
      this.passed = false;
      this.at = Hole.RANGE;
      this.turn = 0;
      Hole h = this.hole();
      double x = 0.0;
      double z = 0.0;
      if (which == 4) {
         x = -21.0;
         z = 118.0;
      } else if (which == 5) {
         x = h.cupX - 1.5;
         z = h.cupZ - 5.0;
      }

      this.lie[0] = new double[]{x, z};
      this.windX = which == 2 ? 7.5 : 0.0;
      this.windZ = 0.0;
      this.in[0] = false;
      this.address();
      if (which == 1) {
         this.club = Club.DRIVER;
      } else if (LESSONS[which].club != null) {
         this.club = LESSONS[which].club;
      }
   }

   private void judge(double fromX) {
      if (this.lesson < 0) {
         return;
      }

      double off = this.left(0);
      boolean good = this.end[2] < 0.5 && switch (this.lesson) {
         case 0 -> this.flew >= 201.2;
         case 1, 2 -> off <= 15.0;
         case 3 -> off <= 25.0 && Math.abs(this.stroke.curve) >= 0.3;
         case 4 -> this.ground(0) == Hole.Ground.GREEN;
         default -> this.in[0];
      };
      this.passed = good;
      this.said = good ? "Well done!" : this.lesson == 0 ? Math.round(this.flew * 1.0936) + " yd" : this.lesson == 3 && off <= 25.0 ? "Now with a bend" : this.lesson == 5 ? String.format(java.util.Locale.ROOT, "%.1f yd away", off * 1.0936) : Math.round(off * 1.0936) + " yd away";
      this.happen(good ? "passed" : "again", 0.0, 0.0, 0.0, 1.0);
   }
}
