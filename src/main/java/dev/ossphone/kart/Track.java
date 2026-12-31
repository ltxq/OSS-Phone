package dev.ossphone.kart;

import dev.ossphone.os.Aside;
import dev.ossphone.rush.Land;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CompletableFuture;

/** A closed circuit over hills, with a way to cut it short, what stands beside it, and the quickest way round. Metres. */
public final class Track implements Land.Shape {
   /** Points: x, z, height, half the width. Bridges, gaps, caves, crests and the short cut are given in points along it. */
   public enum Place {
      BAY("Palm Bay", "Cliffs, a bridge, a beach", 0x2FB7C9, 2.6, new double[][]{{-118, -30, 3, 6}, {-118, 10, 3, 6}, {-112, 48, 4, 5.4}, {-88, 72, 5, 4.8}, {-62, 60, 6, 4.4}, {-52, 34, 6, 4.4}, {-30, 20, 5, 4.6},
         {0, 0, 3.2, 5}, {26, -26, 3, 5}, {36, -56, 3, 4.6}, {62, -74, 3.5, 4.4}, {92, -62, 6, 4.4}, {96, -34, 9, 4.2}, {76, -14, 11, 4.2}, {84, 12, 12.5, 4.2}, {112, 28, 14, 4.2}, {112, 60, 15, 4.6}, {82, 80, 14.5, 4.6},
         {48, 64, 13, 4.4}, {24, 34, 11.5, 4.2}, {2, 2, 10, 4.2}, {-22, -34, 7.5, 4.4}, {-50, -58, 5.5, 4.6}, {-60, -92, 4, 4.4}, {-88, -106, 3, 5}, {-114, -78, 3, 6}},
         new double[][]{{Road.BRIDGE, 19.35, 20.7}}, new double[][]{{17.55, 0.7}, {8.4, 0.5}}, new double[][]{{21.55, 25.75}, {-56, -57}, {-80, -69}, {-101, -62}}),
      CANYON("Red Canyon", "Hairpins up, a leap down", 0xE8703A, 2.4, new double[][]{{-120, -40, 4, 5.6}, {-120, 0, 4, 5.6}, {-118, 40, 5, 5}, {-100, 66, 6.5, 4.6}, {-78, 56, 8, 4.4}, {-74, 24, 10, 4.2}, {-68, -6, 12, 4.4},
         {-50, -18, 13, 4.8}, {-36, -2, 14.5, 4.4}, {-38, 34, 17, 4.2}, {-30, 64, 19, 4.4}, {-10, 72, 20.5, 4.8}, {4, 54, 21.5, 4.4}, {4, 20, 22.5, 4.4}, {18, -1, 23, 4.8}, {47, -2, 24, 5.2}, {80, 0, 21.5, 6}, {108, 14, 18.5, 5},
         {122, 44, 16, 4.6}, {100, 70, 14, 4.4}, {70, 60, 12, 4.2}, {61, 30, 9.5, 4.4}, {61, 0, 7.5, 4.6}, {66, -34, 6.5, 4.6}, {94, -56, 6, 4.4}, {88, -90, 5.5, 4.4}, {50, -96, 5, 4.4}, {22, -68, 5, 4.2}, {-8, -58, 4.5, 4.2},
         {-34, -80, 4, 4.4}, {-70, -94, 4, 5}, {-106, -80, 4, 5.6}},
         new double[][]{{Road.GAP, 15.12, 15.8}}, new double[][]{{29.5, 0.6}}, new double[][]{{22.75, 26.8}, {65, -46}, {60, -65}, {46, -76}}),
      RIDGE("Frost Ridge", "Downhill, one bend after another", 0x7E8CF0, 3.0, new double[][]{{-118, -20, 22, 5.6}, {-118, 18, 23, 5.4}, {-106, 52, 25, 4.8}, {-78, 70, 27, 4.4}, {-50, 58, 28, 4.4}, {-34, 30, 28.5, 4.2}, {-8, 22, 28, 4.4},
         {10, 46, 26, 4.2}, {34, 64, 23.5, 4.2}, {60, 52, 21, 4.2}, {72, 26, 18.5, 4.2}, {100, 18, 16, 4.2}, {120, -8, 13.5, 4.4}, {104, -34, 11, 4.4}, {74, -30, 9, 4.2}, {50, -10, 7.5, 4.2}, {26, -18, 6.5, 4.4}, {24, -48, 5.5, 4.2},
         {50, -66, 4.5, 4.2}, {84, -64, 4, 4.6}, {114, -84, 4, 4.4}, {96, -114, 4.5, 4.4}, {58, -110, 6, 4.2}, {20, -100, 8.5, 4.2}, {-10, -82, 11, 4.2}, {-28, -52, 13.5, 4.2}, {-52, -36, 16, 4.2}, {-74, -54, 17.5, 4.2},
         {-70, -86, 19, 4.4}, {-94, -108, 20, 4.4}, {-120, -88, 21, 5}, {-120, -54, 21.5, 5.6}},
         new double[][]{{Road.CAVE, 22.15, 23.7}}, new double[][]{{0.75, 0.65}, {8.6, 0.6}, {18.6, 0.6}, {24.5, 0.55}}, new double[][]{{18.35, 22.15}, {78, -72}, {87, -87}, {76, -103}});

      public final String label;
      public final String line;
      public final int color;
      final double lean;
      final double[][] points;
      final double[][] parts;
      final double[][] crests;
      final double[][] cut;

      Place(String label, String line, int color, double lean, double[][] points, double[][] parts, double[][] crests, double[][] cut) {
         this.label = label;
         this.line = line;
         this.color = color;
         this.lean = lean;
         this.points = points;
         this.parts = parts;
         this.crests = crests;
         this.cut = cut;
      }
   }

   private static final Track[] ALL = new Track[Place.values().length];
   /** The road ends at its half width, the barrier stands this much further out; and beside the short cut. */
   static final double VERGE = 2.6;
   static final double CUT_VERGE = 0.9;
   private static final double EDGE = 170.0;
   private static final int CELLS = 171;
   private static final int HIGH = 341;

   public final Place place;
   public final double length;
   public final int n;
   final double step;
   public final Road road;
   /** Loose ground, but shorter. Leaves the road at one place of it and comes back at another. */
   public final Road cut;
   final int cutFrom;
   final int cutTo;
   /** The quickest way round: how far right of the middle, and how much that bends. */
   final double[] line;
   final double[] lineBend;
   /** Where the road speeds a kart up: which place, how far right of the middle, half its width. */
   final double[][] pads;
   final List<double[]> trees = new ArrayList<>();
   /** Other things beside the road: x, z, size, which way they look. */
   final List<double[]> decor = new ArrayList<>();
   /** Where no barrier stands, left and right: of the road, and of the short cut. */
   final boolean[][] open;
   final boolean[][] cutOpen;
   private final short[] near = new short[CELLS * CELLS];
   private final float[] high = new float[HIGH * HIGH];
   private CompletableFuture<Land> making;

   public static synchronized Track of(Place p) {
      if (ALL[p.ordinal()] == null) {
         ALL[p.ordinal()] = new Track(p);
      }

      return ALL[p.ordinal()];
   }

   private Track(Place p) {
      this.place = p;
      this.road = new Road(p.points, true, 7, p.lean);
      this.length = this.road.length;
      this.n = this.road.n;
      this.step = this.road.step;
      Road r = this.road;
      for (double[] part : p.parts) {
         for (int i = 0; i < this.n; i++) {
            if (r.from[i] >= part[1] && r.from[i] < part[2]) {
               r.kind[i] = (int)part[0];
            }
         }
      }

      for (double[] crest : p.crests) {
         int m = r.of(crest[0]);
         for (int k = -13; k <= 13; k++) {
            r.h[r.i(m + k)] += crest[1] * (0.5 + 0.5 * Math.cos(k * Math.PI / 13.0));
         }
      }

      // Up to the edge of a gap the road rises.
      int lip = -1;
      for (int i = 0; i < this.n; i++) {
         if (r.kind[i] == Road.GAP && r.kind[r.i(i - 1)] != Road.GAP) {
            lip = i;
         }
      }

      if (lip >= 0) {
         for (int k = 0; k <= 12; k++) {
            double t = 1.0 - k / 12.0;
            r.h[r.i(lip - 1 - k)] += 1.5 * t * t;
         }
      }

      this.line = new double[this.n];
      this.lineBend = new double[this.n];
      this.quickest();
      this.cutFrom = r.of(p.cut[0][0]);
      this.cutTo = r.of(p.cut[0][1]);
      this.cut = this.shorter();
      for (int j = 0; j < CELLS; j++) {
         for (int i = 0; i < CELLS; i++) {
            this.near[j * CELLS + i] = (short)r.near(0, this.n / 2, -EDGE + i * 2.0, -EDGE + j * 2.0, true);
         }
      }

      this.pads = this.straights(lip);
      this.open = new boolean[2][this.n];
      this.cutOpen = new boolean[2][this.cut.n];
      for (int side = 0; side < 2; side++) {
         double to = side * 2.0 - 1.0;
         for (int i = 0; i < this.n; i++) {
            double[] q = r.on(i, to * (r.half[i] + VERGE));
            int c = this.nearCut(q[0], q[2]);
            this.open[side][i] = r.kind[i] == Road.GAP || c >= 0 && this.cut.off(c, this.cut.where(c, q[0], q[2])) < CUT_VERGE;
         }

         for (int i = 0; i < this.cut.n; i++) {
            double[] q = this.cut.on(i, to * (this.cut.half[i] + CUT_VERGE));
            int k = this.nearest(q[0], q[2]);
            this.cutOpen[side][i] = r.off(k, r.where(k, q[0], q[2])) < VERGE;
         }
      }

      Aside.rows(HIGH, j -> {
         for (int i = 0; i < HIGH; i++) {
            this.high[j * HIGH + i] = (float)this.hill(i - EDGE, j - EDGE);
         }
      });
      this.plant();
   }

   private Road shorter() {
      double[][] c = new double[this.place.cut.length + 1][];
      c[0] = new double[]{this.road.x[this.cutFrom], this.road.z[this.cutFrom], this.road.h[this.cutFrom], 2.7};
      c[c.length - 1] = new double[]{this.road.x[this.cutTo], this.road.z[this.cutTo], this.road.h[this.cutTo], 2.7};
      for (int i = 1; i < this.place.cut.length; i++) {
         c[i] = new double[]{this.place.cut[i][0], this.place.cut[i][1], 0.0, 2.7};
      }

      Road s = new Road(c, false, 0, 0.0);
      // As high as the road where it leaves it, and evenly from there to where it comes back.
      int a = 0;
      int b = s.n - 1;
      while (a < b && this.mouth(s, a, this.cutFrom)) {
         a++;
      }

      while (b > a && this.mouth(s, b, this.cutTo)) {
         b--;
      }

      a = Math.max(0, a - 1);
      b = Math.min(s.n - 1, b + 1);
      for (int i = a + 1; i < b; i++) {
         double t = (i - a) / (double)(b - a);
         s.h[i] = s.h[a] + (s.h[b] - s.h[a]) * t;
      }

      return s;
   }

   private boolean mouth(Road s, int i, int around) {
      int k = this.road.near(around, 45, s.x[i], s.z[i], true);
      double[] w = this.road.where(k, s.x[i], s.z[i]);
      s.h[i] = this.road.surface(k, w[0], w[1]);
      return this.road.off(k, w) < VERGE;
   }

   int i(int k) {
      return Math.floorMod(k, this.n);
   }

   /** An angle, from -PI to PI. */
   public static double turn(double a) {
      return Math.atan2(Math.sin(a), Math.cos(a));
   }

   /** Bends the least that the road allows: like a springy wire between the edges. */
   private void quickest() {
      Road r = this.road;
      int m = this.n / 4;
      double[] o = new double[m];
      double[] px = new double[m];
      double[] pz = new double[m];
      for (int round = 0; round < 6000; round++) {
         for (int i = 0; i < m; i++) {
            int k = i * this.n / m;
            px[i] = r.x[k] + Math.cos(r.way[k]) * o[i];
            pz[i] = r.z[k] - Math.sin(r.way[k]) * o[i];
         }

         for (int i = 0; i < m; i++) {
            int k = i * this.n / m;
            int a = (i + m - 1) % m;
            int b = (i + 1) % m;
            int c = (i + m - 2) % m;
            int d = (i + 2) % m;
            double most = r.half[k] - 1.25;
            double tx = (4.0 * (px[a] + px[b]) - px[c] - px[d]) / 6.0 - px[i];
            double tz = (4.0 * (pz[a] + pz[b]) - pz[c] - pz[d]) / 6.0 - pz[i];
            o[i] = Math.max(-most, Math.min(most, o[i] + 0.7 * (tx * Math.cos(r.way[k]) - tz * Math.sin(r.way[k]))));
         }
      }

      for (int i = 0; i < this.n; i++) {
         double t = i * (double)m / this.n;
         int a = (int)t;
         this.line[i] = o[a % m] + (o[(a + 1) % m] - o[a % m]) * (t - a);
      }

      double[] w = new double[this.n];
      for (int i = 0; i < this.n; i++) {
         double[] a = r.on(i - 3, this.line[this.i(i - 3)]);
         double[] b = r.on(i + 3, this.line[this.i(i + 3)]);
         w[i] = Math.atan2(b[0] - a[0], b[2] - a[2]);
      }

      for (int i = 0; i < this.n; i++) {
         this.lineBend[i] = turn(w[this.i(i + 4)] - w[this.i(i - 4)]) / (8.0 * this.step);
      }
   }

   /** Pads where the road is straight, off the quickest way; before a gap over the whole road, so that everybody can make it. */
   private double[][] straights(int lip) {
      List<double[]> all = new ArrayList<>();
      if (lip >= 0) {
         all.add(new double[]{lip - 17, 0.0, this.road.half[this.i(lip - 17)] - 0.5});
      }

      for (int i = 45; i < this.n - 30 && all.size() < 3; i++) {
         double most = 0.0;
         boolean open = true;
         for (int k = -6; k < 26; k++) {
            most = Math.max(most, Math.abs(this.road.bend[this.i(i + k)]));
            open &= this.road.kind[this.i(i + k)] == Road.OPEN;
         }

         int q = i;
         if (open && most < 0.02 && all.stream().noneMatch(a -> Math.abs(q - a[0]) < this.n / 5.0)) {
            all.add(new double[]{i, this.line[i] > 0.0 ? -this.road.half[i] * 0.5 : this.road.half[i] * 0.5, 1.5});
         }
      }

      return all.toArray(new double[0][]);
   }

   private int nearest(double qx, double qz) {
      int i = (int)Math.max(0, Math.min(CELLS - 1, Math.round((qx + EDGE) / 2.0)));
      int j = (int)Math.max(0, Math.min(CELLS - 1, Math.round((qz + EDGE) / 2.0)));
      return this.road.near(this.near[j * CELLS + i], 4, qx, qz, true);
   }

   /** The place of the short cut nearest to here, or -1 far from it. */
   private int nearCut(double qx, double qz) {
      Road c = this.cut;
      int m = c.n / 2;
      return Math.hypot(c.x[m] - qx, c.z[m] - qz) > c.length * 0.6 + 14.0 ? -1 : c.near(m, m + 1, qx, qz, false);
   }

   /** How far outside of every road on the ground. */
   private double off(double qx, double qz) {
      int i = this.nearest(qx, qz);
      double off = this.road.off(i, this.road.where(i, qx, qz));
      int c = this.nearCut(qx, qz);
      return c < 0 ? off : Math.min(off, this.cut.off(c, this.cut.where(c, qx, qz)));
   }

   // ------------------------------------------------------------ the ground

   private static double smooth(double t) {
      double k = Math.max(0.0, Math.min(1.0, t));
      return k * k * (3.0 - 2.0 * k);
   }

   private double hill(double qx, double qz) {
      Road r = this.road;
      double sum = 0.0;
      double all = 0.0;
      double under = 1.0E9;
      for (int i = 0; i < this.n; i += 2) {
         double d = (r.x[i] - qx) * (r.x[i] - qx) + (r.z[i] - qz) * (r.z[i] - qz);
         if (r.ground(i)) {
            double w = 1.0 / (d * d + 1.0);
            sum += w * r.h[i];
            all += w;
         } else {
            // Room below what stands on posts.
            under = Math.min(under, r.h[i] - 6.0 + Math.max(0.0, Math.sqrt(d) - 9.0) * 1.3);
         }
      }

      double base = sum / all;
      int i = this.nearest(qx, qz);
      double[] w = r.where(i, qx, qz);
      double main = r.off(i, w);
      double off = this.off(qx, qz) - VERGE;
      double soft = Land.noise(qx * 0.013 + this.place.ordinal() * 7.3, qz * 0.013 + 3.1);
      double rough = Land.noise(qx * 0.05 + 11.0, qz * 0.05);
      double y = switch (this.place) {
         case BAY -> (base + smooth((off - 1.0) / 12.0) * (1.0 + rough + soft) * 1.7) * smooth((21.0 + rough * 7.0 + soft * 5.0 - off) / 11.0);
         case CANYON -> base + (smooth((off - 1.5 - rough * 1.5) / 4.0) * 5.0 + smooth((off - 8.0 - rough * 4.0) / 5.0) * 6.0 + smooth((off - 19.0) / 7.0) * 8.0) * (0.75 + 0.6 * Land.noise(qx * 0.021, qz * 0.021 + 5.0));
         case RIDGE -> base + smooth((off - 1.0) / 22.0) * (4.0 + rough * 6.0 + soft * 8.0);
      };
      y = Math.min(y, under);
      double blend = this.place == Place.CANYON ? 3.0 : 6.0;
      int c = this.nearCut(qx, qz);
      if (c >= 0 && main > VERGE) {
         double[] v = this.cut.where(c, qx, qz);
         double k = smooth((this.cut.off(c, v) - CUT_VERGE - 0.6) / 3.5);
         y = this.cut.surface(c, v[0], v[1]) * (1.0 - k) + y * k;
      }

      // Beside the end of a road there is nothing: a short edge.
      boolean end = Math.abs(w[0]) > r.step * 1.5;
      double k = end ? smooth(main / 2.0) : smooth((main - VERGE - 0.9) / blend);
      return r.surface(i, w[0], w[1]) * (1.0 - k) + y * k;
   }

   @Override
   public double height(double qx, double qz) {
      double u = Math.max(0.0, Math.min(HIGH - 1.001, qx + EDGE));
      double v = Math.max(0.0, Math.min(HIGH - 1.001, qz + EDGE));
      int i = (int)u;
      int j = (int)v;
      u -= i;
      v -= j;
      double a = this.high[j * HIGH + i] + (this.high[j * HIGH + i + 1] - this.high[j * HIGH + i]) * u;
      double b = this.high[(j + 1) * HIGH + i] + (this.high[(j + 1) * HIGH + i + 1] - this.high[(j + 1) * HIGH + i]) * u;
      return a + (b - a) * v;
   }

   private static int plain(int c) {
      return Land.PLAIN << 24 | c;
   }

   @Override
   public int paint(double qx, double qz) {
      Road r = this.road;
      int i = this.nearest(qx, qz);
      double[] w = r.where(i, qx, qz);
      double side = Math.abs(w[1]);
      double patch = Land.noise(qx * 0.09, qz * 0.09) * 0.65 + Land.noise(qx * 0.33, qz * 0.33) * 0.35;
      double grain = Land.noise(qx * 2.9, qz * 2.9);
      double off = r.off(i, w);
      double half = r.half[i];
      double s = i * this.step + w[0];
      if (off <= 0.0) {
         // The start: squares over the whole road.
         double along = s > this.length * 0.5 ? s - this.length : s;
         if (Math.abs(along) < 1.2) {
            return plain(Math.floorMod((int)Math.floor(along / 0.8 + 9.0) + (int)Math.floor(w[1] / 0.8 + 90.0), 2) == 0 ? 0xF6F4EE : 0x23252B);
         }

         for (double[] p : this.pads) {
            double a = s - p[0] * this.step;
            double b = Math.abs(w[1] - p[1]);
            if (a > -2.4 && a < 2.4 && b < p[2]) {
               double arrow = (a + b % 1.5 * 0.9 + 6.0) % 1.6;
               return plain(b > p[2] - 0.18 || Math.abs(a) > 2.2 ? 0xFFFFFF : arrow < 0.8 ? 0xFFD23F : 0xFF7A2E);
            }
         }

         // The last metres before a gap.
         if (r.kind[this.i(i + 7)] == Road.GAP) {
            return plain(Math.floorMod((int)Math.floor((s + side) / 1.3), 2) == 0 ? 0xFFD23F : 0x23252B);
         }

         if (side > half - 0.34 && side < half - 0.14) {
            return plain(0xEFEDE6);
         }

         // Darker where everybody drives.
         double worn = Math.exp(-Math.pow((w[1] - this.line[i]) / 1.3, 2.0));
         int road = switch (this.place) {
            case BAY -> 0x646974;
            case CANYON -> 0x6E625E;
            case RIDGE -> r.kind[i] == Road.CAVE ? 0x6E9CC4 : 0x5C6478;
         };
         return plain(Land.mix(Land.mix(road, 0x2E3038, worn * 0.42), 0xFFFFFF, Math.max(0.0, 0.05 + grain * 0.05 + patch * 0.05)));
      }

      int c = this.nearCut(qx, qz);
      double loose = c < 0 ? 99.0 : this.cut.off(c, this.cut.where(c, qx, qz));
      if (loose <= 0.35 + patch * 0.3) {
         double[] v = this.cut.where(c, qx, qz);
         double track = Math.exp(-Math.pow((Math.abs(v[1]) - 0.75) / 0.28, 2.0));
         int mud = this.place == Place.BAY ? 0xE3C98C : this.place == Place.CANYON ? 0xC98450 : 0xAFC3E2;
         return (this.place == Place.RIDGE ? Land.PLAIN : Land.SAND) << 24 | Land.mix(mud, 0x6B5136, 0.1 + track * 0.3 + patch * 0.12);
      }

      // Kerbs inside a bend, and at the way out of it.
      double most = Math.max(Math.abs(r.bend[i]), Math.max(Math.abs(r.bend[this.i(i - 9)]), Math.abs(r.bend[this.i(i + 6)])));
      if (off < 0.95 && most > 0.02 && r.ground(this.i(i + 1)) && r.ground(this.i(i - 1))) {
         return plain(Math.floorMod((int)Math.floor(s / 1.5), 2) == 0 ? 0xE5383B : 0xFAF8F2);
      }

      double far = Math.min(off, loose);
      double y = this.height(qx, qz);
      return switch (this.place) {
         case BAY -> {
            if (y < 0.03) {
               yield Land.WATER << 24 | Land.mix(0x63D6E4, 0x2A8EDC, Math.min(1.0, (far - 18.0) / 40.0) + patch * 0.06);
            }

            double e = 1.0;
            double steep = Math.hypot(this.height(qx + e, qz) - this.height(qx - e, qz), this.height(qx, qz + e) - this.height(qx, qz - e)) * 0.5;
            if (steep > 0.62 + patch * 0.1) {
               yield plain(Land.mix(0xB9AE98, 0x8F8573, 0.5 + 0.5 * Math.sin(y * 2.4 + patch * 2.0) + grain * 0.1));
            }

            if (far < 1.3 + patch * 0.5 || y < 1.1 + patch * 0.3) {
               yield Land.SAND << 24 | Land.mix(0xF7E7B8, 0xEBD59A, 0.4 + patch * 0.5);
            }

            yield Land.mix(0x74BD48, 0x58A43A, 0.5 + patch * 0.9);
         }
         case CANYON -> {
            double band = Math.floorMod((int)Math.floor((y + patch * 0.7) / 1.7), 3);
            // The walls of the leap are rock, not sand.
            double steep = Math.hypot(this.height(qx + 1.0, qz) - this.height(qx - 1.0, qz), this.height(qx, qz + 1.0) - this.height(qx, qz - 1.0)) * 0.5;
            yield far < VERGE + 0.8 && steep < 1.1 ? Land.SAND << 24 | Land.mix(0xEBB277, 0xD9935A, 0.5 + patch * 0.8) : plain(Land.mix(band == 0 ? 0xC9603A : band == 1 ? 0xDB7F4A : 0xB4512F, 0xF0B47C, 0.18 + patch * 0.3 + grain * 0.05));
         }
         case RIDGE -> plain(Land.mix(far < 1.3 + patch * 0.5 ? 0xD3DCEC : 0xF4F8FF, 0xBFD0EE, 0.25 + patch * 0.5 + grain * 0.04));
      };
   }

   public synchronized void prepare() {
      if (this.making == null) {
         this.making = Aside.later(() -> Land.paint(this, -EDGE, EDGE, -EDGE, EDGE, 0.2));
      }
   }

   public synchronized boolean ready() {
      this.prepare();
      return this.making.isDone();
   }

   synchronized Land land() {
      this.prepare();
      return this.making.join();
   }

   /** Lets the painted grounds go: some megabytes each. */
   public static synchronized void rest() {
      for (Track t : ALL) {
         if (t != null) {
            synchronized (t) {
               t.making = null;
            }
         }
      }
   }

   private void plant() {
      Random r = new Random(5L + this.place.ordinal());
      int most = this.place == Place.CANYON ? 95 : 190;
      for (int k = 0; k < 14000 && this.trees.size() < most; k++) {
         double qx = r.nextDouble() * 310.0 - 155.0;
         double qz = r.nextDouble() * 310.0 - 155.0;
         double off = this.off(qx, qz) - VERGE;
         int any = this.road.near(0, this.n / 2, qx, qz, false);
         if (off < (this.place == Place.CANYON ? 0.8 : 1.6) || off > (this.place == Place.CANYON ? 7.0 : 24.0) || Math.hypot(this.road.x[any] - qx, this.road.z[any] - qz) < this.road.half[any] + 4.5
            || this.place == Place.BAY && this.height(qx, qz) < 0.9 || this.trees.stream().anyMatch(t -> Math.hypot(t[0] - qx, t[1] - qz) < 4.2)) {
            continue;
         }

         // Not in the stand beside the start.
         double[] w = this.road.where(0, qx, qz);
         if (Math.abs(w[0]) < 24.0 && w[1] < 0.0 && w[1] > -26.0) {
            continue;
         }

         this.trees.add(new double[]{qx, qz, 0.75 + r.nextDouble() * 0.55, r.nextInt(3)});
      }

      // Rock towers, cabins, or huts.
      int things = this.place == Place.CANYON ? 26 : 9;
      double from = this.place == Place.CANYON ? 13.0 : 5.0;
      double to = this.place == Place.CANYON ? 40.0 : 11.0;
      for (int k = 0; k < 9000 && this.decor.size() < things; k++) {
         double qx = r.nextDouble() * 300.0 - 150.0;
         double qz = r.nextDouble() * 300.0 - 150.0;
         double off = this.off(qx, qz) - VERGE;
         int any = this.road.near(0, this.n / 2, qx, qz, false);
         double[] w = this.road.where(0, qx, qz);
         if (off < from || off > to || Math.hypot(this.road.x[any] - qx, this.road.z[any] - qz) < this.road.half[any] + from + 2.0 || Math.abs(w[0]) < 28.0 && Math.abs(w[1]) < 30.0
            || this.place == Place.BAY && this.height(qx, qz) < 1.6 || this.decor.stream().anyMatch(t -> Math.hypot(t[0] - qx, t[1] - qz) < 17.0)) {
            continue;
         }

         this.trees.removeIf(t -> Math.hypot(t[0] - qx, t[1] - qz) < 5.0);
         this.decor.add(new double[]{qx, qz, 0.8 + r.nextDouble() * 0.6, Math.atan2(this.road.x[any] - qx, this.road.z[any] - qz)});
      }
   }
}
