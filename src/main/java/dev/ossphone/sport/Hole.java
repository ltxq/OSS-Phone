package dev.ossphone.sport;

import dev.ossphone.os.Aside;
import dev.ossphone.rush.Land;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** A golf hole: how the ground rises and what grows on it. Metres; the tee is at 0, 0 and the hole lies ahead (z). */
public final class Hole implements Land.Shape {
   public enum Ground {
      TEE("Tee", 1.0, 0.35, 2.4), FAIRWAY("Fairway", 1.0, 0.36, 2.2), ROUGH("Rough", 0.8, 0.22, 5.5), SAND("Sand", 0.55, 0.0, 14.0), GREEN("Green", 1.0, 0.27, 0.62), WATER("Water", 0.0, 0.0, 20.0), OUT("Out of bounds", 0.7, 0.2, 7.0);

      public final String label;
      /** What is left of a full swing from here. */
      public final double power;
      final double bounce;
      final double brake;

      Ground(String label, double power, double bounce, double brake) {
         this.label = label;
         this.power = power;
         this.bounce = bounce;
         this.brake = brake;
      }
   }

   public record Blob(Ground ground, double x, double z, double rx, double rz) {
      double at(double px, double pz) {
         double a = (px - this.x) / this.rx;
         double b = (pz - this.z) / this.rz;
         double d = a * a + b * b;
         if (d > 4.2 || d < 0.15) {
            return d;
         }

         // Drawn by hand, not with a compass.
         double way = Math.atan2(b, a);
         double r = 1.0 + (this.ground == Ground.GREEN ? 0.05 : 0.13) * Math.sin(way * 3.0 + this.x) + (this.ground == Ground.GREEN ? 0.03 : 0.07) * Math.sin(way * 5.0 + this.z * 1.7);
         return d / (r * r);
      }
   }

   public record Tree(double x, double z, double y, double size, int kind) {
   }

   public final Course course;
   public final String name;
   public final int par;
   private final Random random;
   /** Where the fairway leads, a point every few metres: x, z, how wide, how far from the tee. The first is the main way, others go round something. */
   private final List<double[][]> ways = new ArrayList<>();
   public final List<Blob> blobs = new ArrayList<>();
   public final List<Tree> trees = new ArrayList<>();
   public double cupX;
   public double cupZ;
   private final double hills;
   private final double phase;
   /** The green leans this way. */
   private final double leanX;
   private final double leanZ;
   private double[] level;
   /** Brooks: x, z, x, z..., half as wide as the last says. */
   private final List<double[]> brooks = new ArrayList<>();
   private double greenY;

   /** The sea goes across here: x, z, x, z, half the width. */
   private final List<double[]> gaps = new ArrayList<>();
   /** Small islands to look at: x, z, how big. */
   private final List<double[]> islets = new ArrayList<>();
   private final boolean sea;
   private static final double SEA = -2.2;

   private Hole(Course course, String name, int par, double hills, double phase) {
      this.course = course;
      this.sea = course == Course.ISLES;
      this.name = name;
      this.par = par;
      this.hills = hills;
      this.phase = phase;
      this.random = new Random((long)(phase * 1000.0) + par);
      this.leanX = Math.sin(phase * 3.0) * 0.022;
      this.leanZ = Math.cos(phase * 2.0) * 0.02;
   }

   // Everything on a hole is placed along its way: how far from the tee, and how far to the right of the middle.

   /** Points it goes through, bent smoothly: x, z, half as wide as the fairway is there. */
   private Hole way(double... p) {
      int n = p.length / 3;
      List<double[]> out = new ArrayList<>();
      double far = 0.0;
      for (int i = 0; i < n - 1; i++) {
         int steps = (int)Math.ceil(Math.hypot(p[i * 3 + 3] - p[i * 3], p[i * 3 + 4] - p[i * 3 + 1]) / 5.0);
         for (int k = i == 0 ? 0 : 1; k <= steps; k++) {
            double t = (double)k / steps;
            double[] q = new double[4];
            for (int c = 0; c < 3; c++) {
               double b = p[i * 3 + c];
               double e = p[i * 3 + 3 + c];
               double a = i == 0 ? c == 2 ? b : 2.0 * b - e : p[i * 3 - 3 + c];
               double f = i == n - 2 ? c == 2 ? e : 2.0 * e - b : p[i * 3 + 6 + c];
               q[c] = 0.5 * (2.0 * b + (e - a) * t + (2.0 * a - 5.0 * b + 4.0 * e - f) * t * t + (3.0 * b - a - 3.0 * e + f) * t * t * t);
            }

            if (!out.isEmpty()) {
               double[] last = out.get(out.size() - 1);
               far += Math.hypot(q[0] - last[0], q[1] - last[1]);
            }

            q[3] = far;
            out.add(q);
         }
      }

      this.ways.add(out.toArray(new double[0][]));
      return this;
   }

   /** The point so far along the main way and so far to its right. */
   public double[] along(double far, double right) {
      double[][] w = this.ways.get(0);
      int i = 1;
      while (i < w.length - 1 && w[i][3] < far) {
         i++;
      }

      double t = (far - w[i - 1][3]) / (w[i][3] - w[i - 1][3]);
      double dx = w[i][0] - w[i - 1][0];
      double dz = w[i][1] - w[i - 1][1];
      double len = Math.hypot(dx, dz);
      return new double[]{w[i - 1][0] + dx * t + dz / len * right, w[i - 1][1] + dz * t - dx / len * right};
   }

   private Hole green(double rx, double rz, double cx, double cz) {
      double[] p = this.along(this.length(), 0.0);
      this.blobs.add(new Blob(Ground.GREEN, p[0], p[1], rx, rz));
      this.cupX = p[0] + cx;
      this.cupZ = p[1] + cz;
      return this;
   }

   private Hole sand(double far, double right, double rx, double rz) {
      double[] p = this.along(far, right);
      this.blobs.add(new Blob(Ground.SAND, p[0], p[1], rx, rz));
      return this;
   }

   private Hole pond(double far, double right, double rx, double rz) {
      double[] p = this.along(far, right);
      this.blobs.add(new Blob(Ground.WATER, p[0], p[1], rx, rz));
      return this;
   }

   /** A brook through these places: how far, to the right, ... and how wide. */
   private Hole brook(double half, double... at) {
      int n = at.length / 2;
      double[][] p = new double[n][];
      for (int i = 0; i < n; i++) {
         p[i] = this.along(at[i * 2], at[i * 2 + 1]);
      }

      // Round bends, five pieces to each.
      double[] b = new double[((n - 1) * 5 + 1) * 2 + 1];
      for (int i = 0; i <= (n - 1) * 5; i++) {
         int k = Math.min(n - 2, i / 5);
         double t = i / 5.0 - k;
         for (int c = 0; c < 2; c++) {
            double a = p[Math.max(0, k - 1)][c];
            double e = p[k + 1][c];
            double f = p[Math.min(n - 1, k + 2)][c];
            double d = p[k][c];
            b[i * 2 + c] = 0.5 * (2.0 * d + (e - a) * t + (2.0 * a - 5.0 * d + 4.0 * e - f) * t * t + (3.0 * d - a - 3.0 * e + f) * t * t * t);
         }
      }

      b[b.length - 1] = half;
      this.brooks.add(b);
      return this;
   }

   private Hole gap(double far, double half) {
      double[] a = this.along(far, -85.0);
      double[] b = this.along(far, 85.0);
      this.gaps.add(new double[]{a[0], a[1], b[0], b[1], half});
      return this;
   }

   /** Trees in the way, in a row from one place to another. */
   private Hole wall(double far0, double right0, double far1, double right1, int n, double size, int kind) {
      for (int i = 0; i < n; i++) {
         double t = n == 1 ? 0.0 : (double)i / (n - 1);
         double[] p = this.along(far0 + (far1 - far0) * t, right0 + (right1 - right0) * t);
         this.trees.add(new Tree(p[0], p[1], 0.0, size * (0.94 + this.random.nextDouble() * 0.12), kind));
      }

      return this;
   }

   /** Now that all is known: the ground, and trees that stand anywhere. */
   private Hole grow(int trees) {
      Random r = this.random;
      this.measure();
      double end = this.length();
      if (this.sea) {
         for (int i = 0; i < 60 && this.islets.size() < 10; i++) {
            double size = 6.0 + r.nextDouble() * 9.0;
            double[] p = this.along(10.0 + r.nextDouble() * (end + 40.0), (i % 2 == 0 ? 1.0 : -1.0) * (52.0 + size + r.nextDouble() * 36.0));
            if (this.see(this.edge, p[0], p[1]) > 24.0 + size) {
               this.islets.add(new double[]{p[0], p[1], size});
            }
         }
      }

      Blob green = this.blobs.get(0);
      this.greenY = this.rolling(green.x, green.z) + 0.5;
      this.level = new double[this.blobs.size()];
      for (int i = 0; i < this.blobs.size(); i++) {
         Blob b = this.blobs.get(i);
         if (b.ground == Ground.WATER) {
            double low = this.rolling(b.x, b.z);
            for (int k = 0; k < 8; k++) {
               low = Math.min(low, this.rolling(b.x + Math.cos(k * Math.PI / 4.0) * b.rx, b.z + Math.sin(k * Math.PI / 4.0) * b.rz));
            }

            this.level[i] = low - 0.5;
         }
      }

      this.trees.replaceAll(t -> new Tree(t.x, t.z, this.height(t.x, t.z), t.size, t.kind));
      int most = this.trees.size() + trees;
      for (int i = 0; i < trees * 14 && this.trees.size() < most; i++) {
         double[][] w = this.ways.get(r.nextInt(this.ways.size()));
         double[] at = this.along(8.0 + r.nextDouble() * (end + 22.0), 0.0);
         if (w != this.ways.get(0)) {
            at = w[r.nextInt(w.length)];
         }

         double a = r.nextDouble() * Math.PI * 2.0;
         double off = 8.0 + r.nextDouble() * (this.course == Course.PLAINS ? 80.0 : 62.0);
         double x = at[0] + Math.sin(a) * off;
         double z = at[1] + Math.cos(a) * off;
         double beyond = this.see(this.edge, x, z);
         boolean fits = switch (this.course) {
            case PLAINS -> beyond > 13.0 && beyond < 60.0;
            // A wall on both sides, and thinner behind it.
            case FOREST -> beyond > 3.5 && beyond < 46.0 && r.nextDouble() < 1.15 - beyond / 60.0;
            case ISLES -> beyond > 0.5 && this.shore(x, z) > 5.0;
         };
         Ground g = this.ground(x, z);
         if (fits && Math.hypot(x, z) > 13.0 && (g == Ground.ROUGH || g == Ground.OUT) && this.brook(x, z) > 2.0 && this.blobs.stream().allMatch(b -> b.at(x, z) > (b.ground == Ground.GREEN ? 3.2 : 1.7))) {
            this.trees.add(switch (this.course) {
               case PLAINS -> new Tree(x, z, this.height(x, z), 0.9 + r.nextDouble() * 0.5, r.nextInt(2));
               case FOREST -> new Tree(x, z, this.height(x, z), 1.15 + r.nextDouble() * 0.75, r.nextInt(5) < 3 ? 2 : r.nextInt(2));
               case ISLES -> new Tree(x, z, this.height(x, z), 0.95 + r.nextDouble() * 0.5, 3);
            });
         }
      }

      for (double[] o : this.islets) {
         this.trees.add(new Tree(o[0], o[1], this.height(o[0], o[1]), 0.9 + r.nextDouble() * 0.5, 3));
         if (o[2] > 9.0) {
            this.trees.add(new Tree(o[0] + 3.0, o[1] - 2.5, this.height(o[0] + 3.0, o[1] - 2.5), 0.8, 3));
         }
      }

      return this;
   }

   // Worked out once for every two metres: it is asked for very often.
   private static final double CELL = 2.0;
   private double x0;
   private double x1;
   private double z0;
   private double z1;
   private int across;
   private int down;
   /** How far outside the fairway; less than 0 is on it. */
   private float[] edge;
   /** How far from the middle of the way. */
   private float[] off;
   /** How far it still is to the green, along the way. */
   private float[] still;
   private float[] wet;

   private void measure() {
      this.x0 = this.z0 = 1.0E9;
      this.x1 = this.z1 = -1.0E9;
      for (double[][] w : this.ways) {
         for (double[] p : w) {
            this.x0 = Math.min(this.x0, p[0] - 95.0);
            this.x1 = Math.max(this.x1, p[0] + 95.0);
            this.z0 = Math.min(this.z0, p[1] - 60.0);
            this.z1 = Math.max(this.z1, p[1] + 105.0);
         }
      }

      this.across = (int)Math.ceil((this.x1 - this.x0) / CELL) + 2;
      this.down = (int)Math.ceil((this.z1 - this.z0) / CELL) + 2;
      this.edge = new float[this.across * this.down];
      this.off = new float[this.edge.length];
      this.still = new float[this.edge.length];
      this.wet = this.brooks.isEmpty() ? null : new float[this.edge.length];
      for (int j = 0; j < this.down; j++) {
         for (int i = 0; i < this.across; i++) {
            double x = this.x0 + i * CELL;
            double z = this.z0 + j * CELL;
            double e = 1.0E9;
            double o = 1.0E9;
            double s = 0.0;
            for (double[][] w : this.ways) {
               double all = w[w.length - 1][3];
               for (int k = 1; k < w.length; k++) {
                  double[] a = w[k - 1];
                  double[] b = w[k];
                  double dx = b[0] - a[0];
                  double dz = b[1] - a[1];
                  double t = Math.max(0.0, Math.min(1.0, ((x - a[0]) * dx + (z - a[1]) * dz) / (dx * dx + dz * dz)));
                  double px = a[0] + dx * t - x;
                  double pz = a[1] + dz * t - z;
                  double d = Math.sqrt(px * px + pz * pz);
                  e = Math.min(e, d - a[2] - (b[2] - a[2]) * t);
                  if (d < o) {
                     o = d;
                     s = all - a[3] - (b[3] - a[3]) * t + d;
                  }
               }
            }

            int n = j * this.across + i;
            this.edge[n] = (float)e;
            this.off[n] = (float)o;
            this.still[n] = (float)s;
            if (this.wet != null) {
               this.wet[n] = (float)this.flow(x, z);
            }
         }
      }
   }

   private double see(float[] what, double x, double z) {
      double u = Math.max(0.0, Math.min(this.across - 1.001, (x - this.x0) / CELL));
      double v = Math.max(0.0, Math.min(this.down - 1.001, (z - this.z0) / CELL));
      int i = (int)u;
      int j = (int)v;
      u -= i;
      v -= j;
      int n = j * this.across + i;
      double a = what[n] + (what[n + 1] - what[n]) * u;
      double b = what[n + this.across] + (what[n + this.across + 1] - what[n + this.across]) * u;
      return a + (b - a) * v;
   }

   /** How far it is to the green from here, along the way. */
   double still(double x, double z) {
      return this.see(this.still, x, z);
   }

   private static double near(double x, double z, double ax, double az, double bx, double bz) {
      double dx = bx - ax;
      double dz = bz - az;
      double t = Math.max(0.0, Math.min(1.0, ((x - ax) * dx + (z - az) * dz) / (dx * dx + dz * dz)));
      return Math.hypot(ax + dx * t - x, az + dz * t - z);
   }

   /** How far from the next brook; less than 0 is in it. */
   private double brook(double x, double z) {
      return this.brooks.isEmpty() ? 99.0 : this.see(this.wet, x, z) + Math.sin(x * 0.21 + z * 0.17) * 0.6;
   }

   /** The same, worked out. */
   private double flow(double x, double z) {
      double d = 99.0;
      for (double[] b : this.brooks) {
         for (int i = 0; i + 4 < b.length; i += 2) {
            d = Math.min(d, near(x, z, b[i], b[i + 1], b[i + 2], b[i + 3]) - b[b.length - 1]);
         }
      }

      return d;
   }

   /** A place to play at, with six holes: one after the other a near one, one in between and a far one. */
   public enum Course {
      PLAINS("Open Plains", "Wide, dry and windy", 3.0, 8.0), FOREST("Deep Forest", "Narrow, between tall trees", 0.4, 2.4), ISLES("Coral Isles", "From island to island", 2.0, 6.0);

      public final String label;
      public final String line;
      /** How the wind blows there, in metres a second. */
      final double calm;
      final double storm;

      Course(String label, String line, double calm, double storm) {
         this.label = label;
         this.line = line;
         this.calm = calm;
         this.storm = storm;
      }
   }

   private static Hole make(Course c, int at) {
      // No hole is nearer than 270 yards (247 m), not even as the crow flies: the first stroke is one for the driver.
      return switch (c) {
         case PLAINS -> switch (at) {
            // Bends to the left round a heap of bunkers.
            case 0 -> new Hole(c, "First Light", 4, 2.2, 0.4).way(0, 0, 11, 22, 110, 21, 8, 200, 24, -38, 262, 17).green(13, 12, 2, 2)
               .sand(188, -4, 6, 7).sand(202, 7, 5, 6).sand(206, -9, 5, 6).sand(250, -20, 6, 8).sand(278, 19, 6, 7).grow(16);
            // Fourteen bunkers, and a way between them.
            case 1 -> new Hole(c, "Bunker Alley", 4, 3.0, 2.1).way(0, 0, 11, -18, 120, 24, 20, 230, 27, 4, 330, 24, -14, 374, 18).green(14, 12, -3, 2)
               .sand(118, 15, 6, 6).sand(140, -17, 6, 7).sand(168, 5, 6, 5).sand(186, -18, 7, 6).sand(192, 21, 6, 8).sand(214, 0, 5, 6).sand(236, -20, 7, 7).sand(240, 18, 6, 6).sand(262, -3, 7, 5)
               .sand(290, 17, 6, 7).sand(296, -16, 6, 6).sand(326, 3, 7, 5).sand(376, -20, 6, 9).sand(380, 20, 6, 9).grow(14);
            // All the way round a lake; or some of it across.
            case 2 -> new Hole(c, "The Horseshoe", 5, 2.6, 4.4).way(0, 0, 11, 66, 105, 20, 96, 225, 23, 62, 340, 22, -20, 392, 20, -66, 380, 17).green(14, 12, 3, -2)
               .pond(215, -84, 48, 66).pond(300, -98, 40, 46).sand(212, 22, 7, 10).sand(330, 20, 9, 7).sand(420, -22, 7, 6).sand(468, 18, 7, 6).grow(18);
            // The same brook three times.
            case 3 -> new Hole(c, "Crooked Creek", 4, 2.0, 1.3).way(0, 0, 11, -26, 100, 20, 16, 195, 22, 52, 280, 17).green(13, 12, 2, 2)
               .brook(3.4, 60, -70, 84, -18, 128, 24, 168, 22, 176, -24, 214, -34, 250, -14, 262, 24, 282, 70).sand(205, 12, 6, 7).sand(300, -19, 6, 7).grow(16);
            // Dunes of sand from one side to the other.
            case 4 -> new Hole(c, "The Dunes", 4, 5.0, 3.3).way(0, 0, 12, 24, 140, 24, 50, 250, 24, 14, 360, 21, -20, 408, 17).green(14, 12, -2, 2)
               .sand(128, -9, 17, 7).sand(150, 24, 14, 6).sand(254, 10, 20, 6).sand(264, -18, 12, 6).sand(334, -10, 16, 6).sand(346, 16, 12, 6).sand(428, 20, 6, 9).grow(12);
            // Two ways: the left one is wide and long, the right one short and thin.
            default -> new Hole(c, "The Horizon", 5, 3.6, 5.6).way(0, 0, 11, -58, 140, 21, -84, 270, 22, -46, 410, 22, 20, 520, 17).way(0, 0, 11, 40, 140, 13, 56, 280, 14, 46, 410, 14, 20, 520, 17).green(14, 13, -3, 2)
               .sand(180, 66, 15, 34).sand(270, 74, 18, 42).sand(360, 60, 14, 30).sand(236, -19, 7, 9).sand(410, -20, 7, 10).sand(530, 22, 6, 9).sand(545, -20, 7, 7).grow(18);
         };
         case FOREST -> switch (at) {
            // One huge tree in the middle of the fairway: round it, or over it.
            case 0 -> new Hole(c, "The Old Oak", 4, 1.8, 0.4).way(0, 0, 9, -8, 80, 17, 10, 180, 17, 2, 256, 14).green(12, 11, 2, 2)
               .wall(66, 0, 66, 0, 1, 3.4, 0).wall(206, 6, 206, 6, 1, 2.6, 0).sand(246, 18, 5, 8).sand(264, -17, 6, 6).grow(250);
            // Straight on, and then a corner to the right.
            case 1 -> new Hole(c, "The Elbow", 4, 2.4, 2.1).way(0, 0, 9, 0, 110, 15, 10, 186, 20, 62, 226, 17, 140, 232, 15, 196, 226, 14).green(12, 12, -2, 2)
               .wall(120, 27, 172, 30, 7, 2.8, 2).sand(208, -21, 9, 6).sand(222, 14, 5, 6).sand(350, -17, 8, 5).sand(386, 17, 7, 5).grow(330);
            // Right, left, right again.
            case 2 -> new Hole(c, "The Snake", 5, 3.0, 4.4).way(0, 0, 9, 46, 105, 15, 40, 195, 17, -30, 262, 16, -44, 340, 16, 6, 408, 15, 14, 444, 14).green(13, 12, 2, -2)
               .wall(150, -25, 205, -27, 6, 2.6, 2).wall(318, 24, 372, 25, 6, 2.6, 2).pond(250, 26, 15, 14).sand(200, 19, 6, 7).sand(440, -18, 6, 8).sand(490, 17, 6, 7).grow(380);
            // Three rows of trees, each with a gap to play through.
            case 3 -> new Hole(c, "Three Gates", 4, 2.0, 1.3).way(0, 0, 9, -8, 90, 15, -34, 180, 17, -84, 252, 14).green(12, 11, 3, -2)
               .wall(58, -19, 58, -6.5, 3, 2.5, 2).wall(58, 6.5, 58, 19, 3, 2.5, 2).wall(150, -6, 150, 19, 5, 2.7, 2).wall(226, -19, 226, 5, 5, 2.4, 2).sand(190, -15, 5, 6).sand(268, 18, 6, 6).grow(280);
            // Water left, right and in the middle.
            case 4 -> new Hole(c, "Seven Ponds", 4, 1.8, 3.3).way(0, 0, 9, 24, 100, 16, -10, 200, 19, 26, 300, 17, 62, 366, 14).green(12, 12, 2, 2)
               .pond(62, -20, 13, 14).pond(104, 23, 14, 15).pond(150, -4, 11, 9).pond(182, -28, 15, 16).pond(236, 22, 14, 14).pond(272, -9, 13, 11).pond(340, 23, 13, 15).sand(384, -17, 6, 7).grow(300);
            // Two corners, with old trees standing in both.
            default -> new Hole(c, "Long Way Home", 5, 2.6, 5.6).way(0, 0, 9, -6, 120, 15, -4, 205, 19, 62, 254, 17, 128, 282, 18, 160, 345, 16, 152, 428, 14).green(13, 12, -3, 2)
               .wall(135, 25, 190, 28, 7, 2.9, 2).wall(312, -26, 366, -28, 7, 2.9, 2).wall(286, 4, 286, 4, 1, 2.8, 0).pond(262, -30, 20, 16).sand(214, -20, 8, 7).sand(372, 17, 6, 8).sand(478, 18, 6, 9).grow(400);
         };
         case ISLES -> switch (at) {
            case 0 -> new Hole(c, "Stepping Stone", 4, 1.6, 0.4).way(0, 0, 11, 30, 105, 17, 14, 200, 21, -22, 256, 18).green(13, 12, 2, 2)
               .gap(136, 20).sand(212, -14, 6, 7).sand(258, 18, 5, 8).grow(36);
            // A long beach round a bay.
            case 1 -> new Hole(c, "The Crescent", 4, 1.6, 2.1).way(0, 0, 11, -58, 88, 16, -74, 185, 19, -34, 280, 19, 32, 314, 18).green(13, 12, 2, -2)
               .sand(180, 12, 6, 9).sand(214, -14, 6, 7).sand(300, 13, 7, 6).sand(366, -18, 7, 5).grow(50);
            case 2 -> new Hole(c, "Three Islands", 5, 1.8, 4.4).way(0, 0, 11, 44, 112, 17, 62, 222, 23, 0, 326, 22, -58, 414, 18).green(13, 12, -2, 2)
               .gap(130, 22).gap(288, 20).gap(400, 15).sand(216, 17, 6, 9).sand(236, -16, 6, 7).sand(346, -15, 6, 8).sand(458, 18, 6, 7).grow(52);
            // Out over the water, then a hook to the left.
            case 3 -> new Hole(c, "Shark Fin", 4, 1.6, 1.3).way(0, 0, 11, 14, 105, 16, 6, 200, 22, -54, 246, 18, -124, 248, 18).green(12, 12, 2, 2)
               .gap(88, 25).sand(214, 17, 7, 8).sand(228, -13, 6, 6).sand(330, 18, 7, 5).grow(44);
            // One wide island, full of holes.
            case 4 -> new Hole(c, "Blue Lagoons", 4, 1.6, 3.3).way(0, 0, 11, -16, 115, 22, 20, 225, 27, -6, 325, 24, -26, 372, 18).green(13, 12, -2, 2)
               .pond(84, 10, 11, 12).pond(120, -14, 13, 11).pond(158, 12, 13, 12).pond(196, -19, 12, 13).pond(258, 15, 14, 12).pond(276, -16, 12, 11).pond(322, 4, 13, 9).sand(384, 18, 5, 8).grow(48);
            default -> new Hole(c, "World's End", 5, 1.8, 5.6).way(0, 0, 11, -46, 104, 17, -52, 200, 22, 8, 282, 21, 84, 322, 21, 108, 392, 19, 84, 446, 18).green(13, 12, -3, 2)
               .gap(140, 20).gap(296, 18).gap(438, 14).sand(200, -15, 6, 8).sand(236, 14, 6, 7).sand(368, 15, 6, 8).sand(515, 18, 6, 7).grow(60);
         };
      };
   }

   /** Made when they are first asked for. */
   private static final Hole[] MADE = new Hole[Course.values().length * 6];
   /** The school's ground. */
   private static final Hole SCHOOL = new Hole(Course.PLAINS, "Practice range", 3, 0.0, 1.0).way(0, 0, 22, 0, 125, 28, 0, 260, 30).range();

   private Hole range() {
      this.blobs.add(new Blob(Ground.GREEN, 0.0, 125.0, 14.0, 13.0));
      this.cupZ = 125.0;
      return this.sand(120, -21, 7, 9).grow(40);
   }

   /** Which hole: from 0, or {@link #RANGE}. */
   public static Hole of(Course c, int at) {
      if (at >= RANGE) {
         return SCHOOL;
      }

      synchronized (MADE) {
         int i = c.ordinal() * 6 + at;
         if (MADE[i] == null) {
            MADE[i] = make(c, at);
         }

         return MADE[i];
      }
   }

   public static final int RANGE = 6;

   /** From the tee to the green, along the way. */
   public double length() {
      double[][] w = this.ways.get(0);
      return w[w.length - 1][3];
   }

   /** What there is to see of it: the least x and z, the most x and z. */
   public double[] bounds() {
      return new double[]{this.x0 + 65.0, this.z0 + 42.0, this.x1 - 65.0, this.z1 - 80.0};
   }

   /** How far from the sea, in metres; less than 0 is in it. */
   private double shore(double x, double z) {
      double wave = Math.sin(z * 0.13 + this.phase) * 1.5 + Math.sin(x * 0.17 + z * 0.05) * 1.5;
      double d = 13.0 + wave * 1.4 - this.see(this.edge, x, z);
      for (double[] g : this.gaps) {
         d = less(d, near(x, z, g[0], g[1], g[2], g[3]) - g[4] + wave);
      }

      for (double[] o : this.islets) {
         d = Math.max(d, o[2] + wave * 0.5 - Math.hypot(x - o[0], z - o[1]));
      }

      return d;
   }

   /** The smaller one, with round corners. */
   private static double less(double a, double b) {
      double k = 14.0;
      double h = Math.max(k - Math.abs(a - b), 0.0) / k;
      return Math.min(a, b) - h * h * k * 0.25;
   }

   public Ground ground(double x, double z) {
      double shore = this.sea ? this.shore(x, z) : 99.0;
      if (shore < 0.0) {
         return Ground.WATER;
      }

      for (Blob b : this.blobs) {
         if (b.at(x, z) <= 1.0) {
            return b.ground;
         }
      }

      if (Math.pow(x / 3.6, 4.0) + Math.pow(z / 4.2, 4.0) < 1.0) {
         return Ground.TEE;
      }

      if (shore < 3.6) {
         return Ground.SAND;
      }

      if (!this.brooks.isEmpty() && this.brook(x, z) < 0.0) {
         return Ground.WATER;
      }

      double out = this.see(this.edge, x, z) - Math.sin(z * 0.09 + x * 0.05 + this.phase) * 1.6 - Math.sin(z * 0.043 + x * 0.06) * 1.5;
      if (out + Math.max(0.0, 27.0 - Math.hypot(x, z)) * 1.1 < 0.0) {
         return Ground.FAIRWAY;
      }

      if (this.sea) {
         return Ground.ROUGH;
      }

      return out > (this.course == Course.PLAINS ? 60.0 : 42.0) || z < -14.0 ? Ground.OUT : Ground.ROUGH;
   }

   private Land land;
   /** Those whose ground is painted: it takes much room, so the oldest is painted over. */
   private static final java.util.ArrayDeque<Hole> PAINTED = new java.util.ArrayDeque<>();

   private static void painted(Hole h) {
      Hole old = null;
      synchronized (PAINTED) {
         PAINTED.remove(h);
         PAINTED.addLast(h);
         if (PAINTED.size() > 4) {
            old = PAINTED.removeFirst();
         }
      }

      if (old != null) {
         old.forget();
      }
   }

   /** Nobody plays: lets go of all of them. */
   public static void rest() {
      List<Hole> all;
      synchronized (PAINTED) {
         all = List.copyOf(PAINTED);
         PAINTED.clear();
      }

      all.forEach(Hole::forget);
   }

   private synchronized void forget() {
      this.land = null;
      this.making = null;
   }

   private java.util.concurrent.CompletableFuture<Land> making;

   /** Begins to paint the ground, in the background. */
   public void prepare() {
      if (this.begin()) {
         painted(this);
      }
   }

   private synchronized boolean begin() {
      if (this.land == null && this.making == null) {
         this.making = Aside.later(() -> Land.paint(this, this.x0, this.x1, this.z0, this.z1, 0.35));
         return true;
      }

      return false;
   }

   public boolean ready() {
      this.prepare();
      synchronized (this) {
         return this.land != null || this.making != null && this.making.isDone();
      }
   }

   public Land land() {
      this.prepare();
      synchronized (this) {
         if (this.land == null) {
            this.begin();
            this.land = this.making.join();
         }

         return this.land;
      }
   }

   @Override
   public int paint(double x, double z) {
      double patch = Land.noise(x * 0.06, z * 0.06) * 0.6 + Land.noise(x * 0.21 + 40.0, z * 0.21) * 0.4;
      Ground g = this.ground(x, z);
      switch (g) {
         case WATER -> {
            double d = this.sea ? this.shore(x, z) : 0.0;
            if (d < 0.0) {
               int c = Land.mix(0x55DAE0, 0x1C86DA, smooth(-d / 26.0 + patch * 0.06));
               // Foam where the waves come in.
               return Land.WATER << 24 | Land.mix(0xF4FDFF, c, smooth((-d - 0.2) / 1.1));
            }

            double deep = 9.0;
            for (Blob b : this.blobs) {
               if (b.ground == Ground.WATER) {
                  deep = Math.min(deep, b.at(x, z));
               }
            }

            if (!this.brooks.isEmpty()) {
               deep = Math.min(deep, Math.max(0.0, 1.0 + this.brook(x, z) / 3.0));
            }

            return Land.WATER << 24 | Land.mix(0x2F74D8, 0x6FC3EE, Math.pow(Math.min(1.0, deep), 3.0));
         }
         case SAND -> {
            return Land.SAND << 24 | Land.mix(0xEBDDAE, 0xF6EBC6, 0.5 + patch * 0.6);
         }
         case GREEN -> {
            return Math.floorMod((int)Math.floor((x + z * 0.35) / 2.2), 2) == 0 ? 0x97DB63 : 0x8ACF58;
         }
         case TEE -> {
            return Math.floorMod((int)Math.floor(x / 1.2), 2) == 0 ? 0x8FD45C : 0x83C852;
         }
         case FAIRWAY -> {
            // Mown up and down along the way it bends.
            double off = this.see(this.off, x, z) + 2.25;
            boolean light = Math.floorMod((int)Math.floor(off / 4.5), 2) == 0;
            return switch (this.course) {
               case PLAINS -> Land.mix(light ? 0x93C94F : 0x86BC46, 0x7CB043, 0.2 + patch * 0.35);
               case FOREST -> Land.mix(light ? 0x67AE46 : 0x5AA03E, 0x4F9339, 0.2 + patch * 0.35);
               case ISLES -> Land.mix(light ? 0x7ACB55 : 0x6CBE4B, 0x61B345, 0.2 + patch * 0.35);
            };
         }
         default -> {
            // A shore of sand around the water, then long grass.
            if (!this.brooks.isEmpty() && this.brook(x, z) < 0.7) {
               return Land.SAND << 24 | 0xD9C793;
            }

            for (Blob b : this.blobs) {
               if (b.ground == Ground.WATER && b.at(x, z) < 1.09) {
                  return Land.SAND << 24 | 0xD9C793;
               }
            }

            if (this.course != Course.FOREST && this != SCHOOL) {
               // Flowers.
               int spot = Float.floatToIntBits((float)(Math.floor(x / 0.45) * 57.31 + Math.floor(z / 0.45) * 131.7)) * 0x9E3779B1 >>> 16;
               if (spot % 1000 < (this.course == Course.PLAINS ? 14 : 7) && patch > -0.2) {
                  return Land.mix(this.course == Course.PLAINS ? 0xA6AC50 : 0x62B046, new int[]{0xFFFFFF, 0xFFD94A, 0xF2907E, 0xD0A2F0}[spot % 4], 0.45);
               }
            }

            int c = switch (this.course) {
               case PLAINS -> this == SCHOOL ? Land.mix(0x55933A, 0x3F7A31, 0.5 + patch * 0.9) : Land.mix(0xB9B457, 0x8FA646, 0.5 + patch * 0.9);
               case FOREST -> Land.mix(0x3E7A33, 0x2B5C2A, 0.5 + patch * 0.9);
               case ISLES -> Land.mix(0x6DBB4B, 0x55A541, 0.5 + patch * 0.9);
            };
            return g == Ground.OUT && this.course != Course.PLAINS ? Land.mix(c, 0x1F4A22, 0.5) : c;
         }
      }
   }

   private double rolling(double x, double z) {
      double tee = Math.min(1.0, Math.max(0.0, (Math.hypot(x, z) - 6.0) / 40.0));
      return (this.sea ? 0.5 : 1.0) * this.hills * tee * (Math.sin(x * 0.031 + this.phase) * 0.6 + Math.sin(z * 0.027 + this.phase * 2.0) * 0.75 + Math.sin((x + z) * 0.052 + this.phase) * 0.3);
   }

   public double height(double x, double z) {
      double y = this.rolling(x, z);
      if (this.sea) {
         double d = this.shore(x, z);
         if (d <= 0.0) {
            return SEA;
         }

         y = SEA + (y - SEA) * smooth(d / 11.0);
      }

      if (!this.brooks.isEmpty()) {
         y -= 0.7 * smooth((2.0 - this.brook(x, z)) / 2.0);
      }

      // The green (the first) comes last, so that no bunker beside it makes a hole in it.
      for (int i = this.blobs.size() - 1; i >= 0; i--) {
         Blob b = this.blobs.get(i);
         double d = b.at(x, z);
         if (d > 2.6) {
            continue;
         }

         d = Math.sqrt(d);
         if (b.ground == Ground.GREEN) {
            double in = this.greenY + (x - b.x) * this.leanX + (z - b.z) * this.leanZ + Math.sin(x * 0.35 + this.phase) * 0.03;
            y += (in - y) * smooth((1.6 - d) / 0.55);
         } else if (b.ground == Ground.WATER) {
            y += (this.level[i] - y) * smooth((1.35 - d) / 0.35);
         } else {
            y -= 0.55 * smooth((1.0 - d) / 0.45);
         }
      }

      return y;
   }

   private static double smooth(double t) {
      double k = Math.max(0.0, Math.min(1.0, t));
      return k * k * (3.0 - 2.0 * k);
   }
}
