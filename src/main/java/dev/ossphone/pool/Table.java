package dev.ossphone.pool;

import java.util.ArrayList;
import java.util.List;

/**
 * The table and how balls move on it: they slip, then roll, carry spin, and lose speed at the cushions. The table
 * stands upright here (the break is played upwards). Two phones work out the same shot from the same numbers, so
 * nothing in here may differ between computers: only plain sums, square roots and {@link StrictMath}.
 */
public final class Table {
   public static final double W = 392.0;
   public static final double H = 784.0;
   /** Radius of a ball. */
   public static final double R = 11.5;
   /** The break is played from below this line. */
   public static final double LINE = H * 0.75;
   static final double DT = 1.0 / 600.0;
   private static final double SLIDE = 620.0;
   private static final double ROLL = 62.0;
   private static final double FASTEST = 1750.0;
   /** Where the cushions end at the corner and at the middle pockets. */
   static final double C = 27.0;
   static final double M = 20.0;
   /** x, y, radius. The third and the fourth are the middle ones. */
   public static final double[][] POCKETS = {{-5, -5, 22}, {W + 5, -5, 22}, {-10, H / 2, 19}, {W + 10, H / 2, 19}, {-5, H + 5, 22}, {W + 5, H + 5, 22}};
   /** Outline of each cushion: its front edge runs from the second to the third point. */
   public static final double[][] CUSHIONS = cushions();
   private static final double[][] WALLS = walls();
   /** The same for a table without pockets. */
   public static final double[][] CLOSED = {{-17, -17, 0, 0, W, 0, W + 17, -17}, {-17, H + 17, 0, H, W, H, W + 17, H + 17}, {-17, -17, 0, 0, 0, H, -17, H + 17}, {W + 17, -17, W, 0, W, H, W + 17, H + 17}};
   private static final double[][] CLOSED_WALLS = {{0, 0, W, 0}, {0, H, W, H}, {0, 0, 0, H}, {W, 0, W, H}};

   /** What can be heard, with how hard it was (0 to 1 and more). */
   public enum Sound { CUE, BALL, RAIL, POT, WIN, LOSE, TICK }

   public interface Ears {
      void hear(Sound sound, double force);
   }

   /** What happened in a shot. */
   static final class Shot {
      /** The first ball the white one touched, or -1. */
      int first = -1;
      boolean rail;
      /** A table without pockets. */
      final boolean closed;
      /** Balls the white one has touched, one bit each. */
      int touched;
      /** Cushions the white one has met, and how many of them before it touched its second ball. */
      int cushions;
      int before;
      final List<Integer> potted = new ArrayList<>();
      Ears ears;

      Shot() {
         this(false);
      }

      Shot(boolean closed) {
         this.closed = closed;
      }

      void hear(Sound s, double force) {
         if (this.ears != null) {
            this.ears.hear(s, force);
         }
      }
   }

   private Table() {
   }

   private static double[][] cushions() {
      List<double[]> l = new ArrayList<>();
      l.add(new double[]{C - 15, -17, C, 0, W - C, 0, W - C + 15, -17});
      l.add(new double[]{C - 15, H + 17, C, H, W - C, H, W - C + 15, H + 17});
      for (int side = 0; side < 2; side++) {
         double x = side * W;
         double o = side == 0 ? -17 : 17;
         l.add(new double[]{x + o, C - 15, x, C, x, H / 2 - M, x + o, H / 2 - M + 5});
         l.add(new double[]{x + o, H / 2 + M - 5, x, H / 2 + M, x, H - C, x + o, H - C + 15});
      }

      return l.toArray(new double[0][]);
   }

   private static double[][] walls() {
      List<double[]> l = new ArrayList<>();
      for (double[] p : CUSHIONS) {
         for (int i = 0; i + 3 < p.length; i += 2) {
            l.add(new double[]{p[i], p[i + 1], p[i + 2], p[i + 3]});
         }
      }

      return l.toArray(new double[0][]);
   }

   /** @param sx where the cue hits, right of the middle; sy: above it (-1 to 1) */
   static void strike(Ball b, double angle, double power, double sx, double sy) {
      double v = FASTEST * power;
      double c = StrictMath.cos(angle);
      double s = StrictMath.sin(angle);
      b.vx = v * c;
      b.vy = v * s;
      b.on = true;
      double roll = sy * 1.1 * v / R;
      b.wx = -s * roll;
      b.wy = c * roll;
      b.wz = -sx * v / R;
   }

   /** Moves everything on by {@link #DT}; false when all balls lie still. */
   static boolean step(List<Ball> balls, Shot shot) {
      boolean moving = false;
      for (Ball b : balls) {
         if (b.out || !b.on) {
            continue;
         }

         double ux = b.vx - R * b.wy;
         double uy = b.vy + R * b.wx;
         double u = Math.sqrt(ux * ux + uy * uy);
         if (u > 3.5 * SLIDE * DT) {
            double ax = -SLIDE * ux / u;
            double ay = -SLIDE * uy / u;
            b.vx += ax * DT;
            b.vy += ay * DT;
            b.wx += 2.5 / R * ay * DT;
            b.wy -= 2.5 / R * ax * DT;
         } else {
            double v = Math.sqrt(b.vx * b.vx + b.vy * b.vy);
            double n = Math.max(0.0, v - ROLL * DT);
            if (n < 1.5) {
               b.vx = b.vy = b.wx = b.wy = 0.0;
               b.on = false;
               continue;
            }

            b.vx *= n / v;
            b.vy *= n / v;
            b.wx = -b.vy / R;
            b.wy = b.vx / R;
         }

         b.wz -= Math.signum(b.wz) * Math.min(Math.abs(b.wz), 9.0 * DT);
         b.x += b.vx * DT;
         b.y += b.vy * DT;
         moving = true;
         if (b.x <= 26 || b.x >= W - 26 || b.y <= 26 || b.y >= H - 26) {
            edge(b, shot);
         }
      }

      for (int i = 0; i < balls.size(); i++) {
         Ball a = balls.get(i);
         if (a.out) {
            continue;
         }

         for (int j = i + 1; j < balls.size(); j++) {
            Ball b = balls.get(j);
            if (!b.out && (a.on || b.on)) {
               hit(a, b, shot);
            }
         }
      }

      return moving;
   }

   /** The fastest a ball may come to the middle of a pocket, and to its edge, to drop. */
   private static final double DEEP = 1450.0;
   private static final double SHALLOW = 170.0;
   /** One that was thrown back and is slower than this has no way out any more. */
   private static final double SPENT = 330.0;

   /** Whether a ball this fast, that far beside the middle, drops. */
   private static boolean slow(Ball b, double[] p, double dx, double dy) {
      double v = Math.sqrt(b.vx * b.vx + b.vy * b.vy);
      if (v < SHALLOW) {
         return true;
      }

      double in = 1.0 - Math.min(1.0, Math.abs(dx * b.vy - dy * b.vx) / v / p[2]);
      return v < SHALLOW + (DEEP - SHALLOW) * in * in * Math.sqrt(in);
   }

   /** In the mouth of a pocket: it drops at once, or goes on to the back of it. */
   private static boolean drops(Ball b, double[] p, double dx, double dy) {
      if (b.jaws == p) {
         return b.vx * b.vx + b.vy * b.vy < SHALLOW * SHALLOW;
      }

      b.jaws = p;
      return slow(b, p, dx, dy);
   }

   /** Too fast to drop, it came to the other side of the pocket: thrown back, until it is slow enough or out again. */
   private static boolean rattles(Ball b, double[] p, double dx, double dy, Shot shot) {
      double d = Math.sqrt(dx * dx + dy * dy);
      double x = dx / d;
      double y = dy / d;
      // Which way the table is.
      double tx = p[0] < 0.0 ? 1.0 : -1.0;
      double ty = p[1] < 0.0 ? 1.0 : p[1] > H ? -1.0 : 0.0;
      if ((x * tx + y * ty) / Math.sqrt(1.0 + ty * ty) > 0.72) {
         b.jaws = null;
         return false;
      }

      double vn = b.vx * x + b.vy * y;
      b.x = p[0] + x * (p[2] - 0.01);
      b.y = p[1] + y * (p[2] - 0.01);
      if (vn > 0.0) {
         b.vx -= 1.65 * vn * x;
         b.vy -= 1.65 * vn * y;
         b.vx *= 0.85;
         b.vy *= 0.85;
         b.wx *= 0.4;
         b.wy *= 0.4;
         b.wz *= 0.6;
         shot.hear(Sound.RAIL, vn / 700.0);
      }

      return b.vx * b.vx + b.vy * b.vy < SPENT * SPENT;
   }

   private static void edge(Ball b, Shot shot) {
      for (double[] p : shot.closed ? new double[0][] : POCKETS) {
         double dx = b.x - p[0];
         double dy = b.y - p[1];
         if (dx * dx + dy * dy < p[2] * p[2] ? drops(b, p, dx, dy) : b.jaws == p && rattles(b, p, dx, dy, shot)) {
            b.jaws = null;
            b.out = true;
            b.on = false;
            b.hole = p;
            shot.potted.add(b.n);
            shot.hear(Sound.POT, 1.0);
            return;
         }
      }

      for (double[] w : shot.closed ? CLOSED_WALLS : WALLS) {
         double dx = w[2] - w[0];
         double dy = w[3] - w[1];
         double t = Math.max(0.0, Math.min(1.0, ((b.x - w[0]) * dx + (b.y - w[1]) * dy) / (dx * dx + dy * dy)));
         double nx = w[0] + dx * t - b.x;
         double ny = w[1] + dy * t - b.y;
         double d = Math.sqrt(nx * nx + ny * ny);
         if (d >= R || d == 0.0) {
            continue;
         }

         double x = nx / d;
         double y = ny / d;
         double vn = b.vx * x + b.vy * y;
         b.x -= x * (R - d);
         b.y -= y * (R - d);
         if (vn <= 0.0) {
            continue;
         }

         // The cushion takes speed away and turns some of the spin into a push along it.
         double dv = -0.16 * (-b.vx * y + b.vy * x + b.wz * R);
         b.vx -= 1.78 * vn * x + dv * y;
         b.vy -= 1.78 * vn * y - dv * x;
         b.wz += 2.5 / R * dv;
         b.wx *= 0.55;
         b.wy *= 0.55;
         shot.rail |= shot.first >= 0;
         if (b.n == 0) {
            shot.cushions++;
         }

         shot.hear(Sound.RAIL, vn / 900.0);
      }
   }

   private static void hit(Ball a, Ball b, Shot shot) {
      double dx = b.x - a.x;
      double dy = b.y - a.y;
      double q = dx * dx + dy * dy;
      if (q >= 4 * R * R || q == 0.0) {
         return;
      }

      double d = Math.sqrt(q);
      double x = dx / d;
      double y = dy / d;
      double push = (2 * R - d) / 2 + 0.001;
      a.x -= x * push;
      a.y -= y * push;
      b.x += x * push;
      b.y += y * push;
      double v = (a.vx - b.vx) * x + (a.vy - b.vy) * y;
      if (v <= 0.0) {
         return;
      }

      double k = v * 0.975;
      a.vx -= k * x;
      a.vy -= k * y;
      b.vx += k * x;
      b.vy += k * y;
      a.on = b.on = true;
      if (shot.first < 0 && a.n * b.n == 0) {
         shot.first = a.n + b.n;
      }

      if (a.n * b.n == 0) {
         int bit = 1 << a.n + b.n;
         if (shot.touched != 0 && (shot.touched & bit) == 0 && shot.before == 0) {
            shot.before = shot.cushions;
         }

         shot.touched |= bit;
      }

      shot.hear(Sound.BALL, v / 900.0);
   }

   /** Nothing in the way of a ball going from one place to the other. */
   static boolean clear(List<Ball> balls, double x, double y, double tx, double ty, int but) {
      double dx = tx - x;
      double dy = ty - y;
      double l = dx * dx + dy * dy;
      for (Ball b : balls) {
         if (b.out || b.n == 0 || b.n == but) {
            continue;
         }

         double t = l == 0.0 ? 0.0 : Math.max(0.0, Math.min(1.0, ((b.x - x) * dx + (b.y - y) * dy) / l));
         double ex = b.x - x - dx * t;
         double ey = b.y - y - dy * t;
         if (ex * ex + ey * ey < 4 * R * R) {
            return false;
         }
      }

      return true;
   }

   /** Room for this ball there. */
   static boolean fits(List<Ball> balls, double x, double y, Ball not) {
      if (!(x >= R && x <= W - R && y >= R && y <= H - R)) {
         return false;
      }

      double far = 2 * R + 0.2;
      for (Ball b : balls) {
         if (b != not && !b.out && (b.x - x) * (b.x - x) + (b.y - y) * (b.y - y) < far * far) {
            return false;
         }
      }

      return true;
   }

   /** Moves a ball to the nearest place where it fits. */
   static void free(List<Ball> balls, Ball b) {
      for (double r = 0.0; r < 500.0; r += 6.0) {
         for (double a = 0.0; a < 6.3; a += 0.4) {
            double x = b.x + r * StrictMath.cos(a);
            double y = b.y + r * StrictMath.sin(a);
            if (fits(balls, x, y, b)) {
               b.x = x;
               b.y = y;
               return;
            }
         }
      }
   }
}
