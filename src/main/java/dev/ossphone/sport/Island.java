package dev.ossphone.sport;

import dev.ossphone.os.Aside;
import dev.ossphone.rush.Land;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** The island of the Sports Hub as ground: a beach all around, a square in the middle and a way to every place. Metres; the sea is at 0. */
public final class Island implements Land.Shape {
   /** Where each place is (in the order of {@link Sport}), and where one stands before it. */
   static final double[][] PLACE = {{-34, 14}, {34, 8}, {0, -46}, {2, 56}, {-39, -36}};
   static final double[][] STAND = {{-34, -7}, {33, -13}, {5, -66}, {2, 33}, {-39, -52}};
   private static final double[][][] WAYS = {{{0, 0}, {-8, -0.5}, {-16, -7}, {-25, -9.5}, {-34, -5}}, {{0, 0}, {8, -1}, {15, -7.5}, {23, -13.5}, {33, -12}}, {{0, 0}, {-1, -9}, {-6.5, -18}, {-15.5, -26}, {-20.5, -36}, {-19.5, -48}, {-15.5, -58}, {-7, -64}, {4, -66}},
      {{0, 0}, {3.5, 9}, {-0.5, 19}, {3.5, 28}, {2, 36}}, {{0, 0}, {-1, -9}, {-6.5, -18}, {-15.5, -26}, {-20.5, -36}, {-21.5, -47}, {-28, -53}, {-38, -52}}};
   /** Narrow ones that lead from one place to another, or to a view. */
   private static final double[][][] TRAILS = {{{-20.5, -8.8}, {-25, -14}, {-22, -20}, {-17, -27}}, {{23, -13.5}, {24, -21}, {29, -29}, {26, -39}, {31, -48}}, {{0, 21}, {-8, 21.5}, {-14, 27}, {-20, 35}, {-25, 45}, {-33, 51}}, {{13, -5.5}, {19, 2}, {17.5, 12}, {21, 20}}};
   /** All of them bent, a point about every metre: x, z, how far it is to there, and which way it goes. */
   private static final double[][][] BENT = java.util.Arrays.stream(WAYS).map(Island::bent).toArray(double[][][]::new);
   private static final double[][][] NARROW = java.util.Arrays.stream(TRAILS).map(Island::bent).toArray(double[][][]::new);
   private static final int[][] CELLS = cells();
   /** The little kart circuit: x and z of its middle line, and which way it goes there. */
   static final double[][] LOOP = loop();
   /** Where the start line crosses it. */
   static final int START = 17;
   static final Island HERE = new Island();
   final List<double[]> trees = new ArrayList<>();
   /** Bushes and rocks: x, z, size, kind. */
   final List<double[]> small = new ArrayList<>();
   private Land land;
   private java.util.concurrent.CompletableFuture<Land> making;

   private Island() {
      Random r = new Random(11L);
      // Trees stand together, the tall ones in the middle; one alone here and there.
      for (int i = 0; i < 3000 && this.trees.size() < 92; i++) {
         double x = r.nextDouble() * 130.0 - 65.0;
         double z = r.nextDouble() * 180.0 - 90.0;
         if (!this.free(x, z, 0.17, 4.0)) {
            continue;
         }

         int kind = r.nextInt(3);
         int many = r.nextInt(5) == 0 ? 1 : 3 + r.nextInt(5);
         double wide = 1.6 + many * 0.55;
         double long_ = 0.6 + r.nextDouble() * 0.8;
         double turn = r.nextDouble() * Math.PI;
         for (int k = 0; k < many * 3 && many > 0; k++) {
            double a = r.nextDouble() * Math.PI * 2.0;
            double d = k == 0 ? 0.0 : Math.sqrt(r.nextDouble());
            double u = Math.cos(a) * d * wide * (1.0 + long_);
            double w = Math.sin(a) * d * wide;
            double tx = x + Math.cos(turn) * u - Math.sin(turn) * w;
            double tz = z + Math.sin(turn) * u + Math.cos(turn) * w;
            if (this.free(tx, tz, 0.13, 3.2) && this.apart(tx, tz, 2.5)) {
               this.trees.add(new double[]{tx, tz, (1.25 - 0.5 * d) * (0.85 + r.nextDouble() * 0.3), r.nextInt(6) == 0 ? r.nextInt(3) : kind});
               many--;
            }
         }

         for (int k = r.nextInt(3); k > 0; k--) {
            // Bushes at its edge.
            double a = r.nextDouble() * Math.PI * 2.0;
            this.put(x + Math.cos(a) * (wide + 1.5), z + Math.sin(a) * (wide + 1.5), 0.6 + r.nextDouble() * 0.6, r.nextInt(3), 0.12);
         }
      }

      // Palms lean over the beach.
      for (int i = 0; i < 900 && this.trees.size() < 110; i++) {
         double x = r.nextDouble() * 140.0 - 70.0;
         double z = r.nextDouble() * 190.0 - 95.0;
         double s = this.shore(x, z);
         if (s > 0.045 && s < 0.11 && this.free(x, z, 0.045, 3.0) && this.apart(x, z, r.nextInt(3) == 0 ? 3.0 : 12.0)) {
            this.trees.add(new double[]{x, z, 0.8 + r.nextDouble() * 0.45, 3});
         }
      }

      // Along the ways, now left, now right, never as in a row.
      for (double[][] w : BENT) {
         for (int i = 14; i < w.length - 5; i += 4 + r.nextInt(8)) {
            double side = (r.nextBoolean() ? 1.0 : -1.0) * (2.9 + r.nextDouble() * 1.6);
            this.put(w[i][0] + Math.cos(w[i][3]) * side, w[i][1] - Math.sin(w[i][3]) * side, 0.35 + r.nextDouble() * 0.55, r.nextInt(5) < 3 ? r.nextInt(3) : 3, 0.12);
         }
      }

      // Rocks at the water, in heaps.
      for (int i = 0; i < 400 && this.small.size() < 125; i++) {
         double a = r.nextDouble() * Math.PI * 2.0;
         double x = Math.sin(a) * 62.0;
         double z = Math.cos(a) * 87.0;
         double s = this.shore(x, z);
         if (s > -0.03 && s < 0.05) {
            for (int k = 1 + r.nextInt(3); k > 0; k--) {
               this.put(x + r.nextGaussian() * 1.6, z + r.nextGaussian() * 1.6, 0.5 + r.nextDouble() * 1.1, 3, -0.03);
            }
         }
      }

      for (int i = 0; i < 9; i++) {
         double a = i * 0.7 + r.nextDouble() * 0.5;
         this.small.add(new double[]{-9.0 + Math.sin(a) * 7.0, -52.0 + Math.cos(a) * 5.1, 0.25 + r.nextDouble() * 0.4, 3});
      }

      // Beds around the square, where no way leaves it.
      for (int i = 0; i < 26; i++) {
         double a = i * Math.PI / 13.0 + r.nextDouble() * 0.12;
         double d = 12.3 + r.nextDouble() * 1.1;
         if (this.way(Math.sin(a) * d, Math.cos(a) * d) > 3.0 && r.nextInt(5) > 0) {
            this.small.add(new double[]{Math.sin(a) * d, Math.cos(a) * d, 0.45 + r.nextDouble() * 0.35, r.nextInt(3)});
         }
      }
   }

   private boolean free(double x, double z, double shore, double way) {
      return this.shore(x, z) >= shore && Math.hypot(x, z) > 14.0 && this.way(x, z) > way && !this.busy(x, z);
   }

   private boolean apart(double x, double z, double far) {
      return this.trees.stream().allMatch(t -> Math.hypot(t[0] - x, t[1] - z) >= far);
   }

   private void put(double x, double z, double size, int kind, double shore) {
      if (this.free(x, z, shore, 2.3 + size * 0.5) && this.apart(x, z, 0.8 + size * 0.6)) {
         this.small.add(new double[]{x, z, size, kind});
      }
   }

   /** A round line through all the points. */
   private static double[][] bent(double[][] w) {
      List<double[]> all = new ArrayList<>();
      double far = 0.0;
      for (int i = 0; i + 1 < w.length; i++) {
         double[] a = w[Math.max(0, i - 1)];
         double[] b = w[i];
         double[] c = w[i + 1];
         double[] d = w[Math.min(w.length - 1, i + 2)];
         int n = (int)Math.max(2.0, Math.ceil(Math.hypot(c[0] - b[0], c[1] - b[1])));
         for (int k = i == 0 ? 0 : 1; k <= n; k++) {
            double t = (double)k / n;
            double[] p = new double[4];
            for (int j = 0; j < 2; j++) {
               p[j] = 0.5 * (2.0 * b[j] + (c[j] - a[j]) * t + (2.0 * a[j] - 5.0 * b[j] + 4.0 * c[j] - d[j]) * t * t + (3.0 * b[j] - a[j] - 3.0 * c[j] + d[j]) * t * t * t);
            }

            if (!all.isEmpty()) {
               double[] was = all.get(all.size() - 1);
               far += Math.hypot(p[0] - was[0], p[1] - was[1]);
            }

            p[2] = far;
            all.add(p);
         }
      }

      for (int i = 0; i < all.size(); i++) {
         double[] a = all.get(Math.max(0, i - 1));
         double[] b = all.get(Math.min(all.size() - 1, i + 1));
         all.get(i)[3] = Math.atan2(b[0] - a[0], b[1] - a[1]);
      }

      return all.toArray(double[][]::new);
   }

   /** Which pieces of the ways are near, for every 4 metres of the island. */
   private static int[][] cells() {
      List<List<Integer>> all = new ArrayList<>();
      for (int i = 0; i < 50 * 60; i++) {
         all.add(new ArrayList<>());
      }

      for (int w = 0; w < BENT.length + NARROW.length; w++) {
         double[][] p = w < BENT.length ? BENT[w] : NARROW[w - BENT.length];
         for (int i = 1; i < p.length; i++) {
            int cx = (int)Math.floor((p[i][0] + 100.0) / 4.0);
            int cz = (int)Math.floor((p[i][1] + 120.0) / 4.0);
            for (int x = Math.max(0, cx - 2); x <= Math.min(49, cx + 2); x++) {
               for (int z = Math.max(0, cz - 2); z <= Math.min(59, cz + 2); z++) {
                  all.get(z * 50 + x).add(w << 16 | i);
               }
            }
         }
      }

      return all.stream().map(l -> l.stream().mapToInt(Integer::intValue).toArray()).toArray(int[][]::new);
   }

   private static double[][] loop() {
      double[][] fine = new double[721][];
      double[] far = new double[721];
      for (int i = 0; i <= 720; i++) {
         double a = i * Math.PI / 360.0;
         fine[i] = new double[]{-39.0 + 10.4 * Math.sin(a) + 1.5 * Math.sin(a * 2.0), -36.0 + 8.4 * Math.cos(a) + 2.2 * Math.cos(a * 2.0)};
         far[i] = i == 0 ? 0.0 : far[i - 1] + Math.hypot(fine[i][0] - fine[i - 1][0], fine[i][1] - fine[i - 1][1]);
      }

      // The same distance from point to point, so that karts go evenly.
      double[][] all = new double[72][];
      int j = 0;
      for (int i = 0; i < all.length; i++) {
         while (far[j + 1] < far[720] * i / all.length) {
            j++;
         }

         all[i] = new double[]{fine[j][0], fine[j][1], Math.atan2(fine[j + 1][0] - fine[j][0], fine[j + 1][1] - fine[j][1])};
      }

      return all;
   }

   /** How far the middle of the kart circuit is, and which of its points is the nearest. */
   private static double[] circuit(double x, double z) {
      double best = 1.0E9;
      int at = 0;
      if (Math.abs(x + 39.0) < 16.0 && Math.abs(z + 36.0) < 16.0) {
         for (int i = 0; i < LOOP.length; i++) {
            double d = Math.hypot(LOOP[i][0] - x, LOOP[i][1] - z);
            if (d < best) {
               best = d;
               at = i;
            }
         }

         double dx = x - LOOP[at][0];
         double dz = z - LOOP[at][1];
         best = Math.min(best, Math.abs(dx * Math.cos(LOOP[at][2]) - dz * Math.sin(LOOP[at][2])));
      }

      return new double[]{best, at};
   }

   private boolean busy(double x, double z) {
      return Math.hypot(x + 39.0, z + 36.0) < 15.0 || Math.abs(x + 39.0) < 9.0 && z < -44.0 || Math.hypot(x + 34.0, z - 14.0) < 21.0 || Math.abs(x + 34.0) < 7.0 && z < 0.0 && z > -20.0 || Math.abs(x - 34.0) < 13.0 && z > -24.0 && z < 29.0 || Math.abs(x - 2.0) < 24.0 && z > 24.0 && z < 80.0
         || Math.hypot((x - 1.0) / 1.15, z + 46.0) < 20.0 || Math.abs(x - 5.0) < 7.0 && z < -56.0;
   }

   /** 0 at the water's edge, more inland. */
   private double shore(double x, double z) {
      double a = Math.atan2(x, z);
      double wave = 1.0 + 0.045 * Math.sin(a * 3.0 + 0.6) + 0.035 * Math.sin(a * 5.0 + 2.0) + 0.018 * Math.sin(a * 11.0);
      return 1.0 - Math.hypot(x / 64.0, z / 90.0) / wave;
   }

   /** How far it is to the nearest way; to a narrow one a little more. Only right up to 7 metres, a lot beyond. */
   private double way(double x, double z) {
      int cx = (int)Math.floor((x + 100.0) / 4.0);
      int cz = (int)Math.floor((z + 120.0) / 4.0);
      double best = 1.0E9;
      if (cx < 0 || cz < 0 || cx >= 50 || cz >= 60) {
         return best;
      }

      for (int c : CELLS[cz * 50 + cx]) {
         int w = c >> 16;
         double[][] p = w < BENT.length ? BENT[w] : NARROW[w - BENT.length];
         double[] a = p[(c & 0xFFFF) - 1];
         double[] b = p[c & 0xFFFF];
         double dx = b[0] - a[0];
         double dz = b[1] - a[1];
         double t = Math.max(0.0, Math.min(1.0, ((x - a[0]) * dx + (z - a[1]) * dz) / (dx * dx + dz * dz)));
         double ex = x - a[0] - dx * t;
         double ez = z - a[1] - dz * t;
         best = Math.min(best, Math.sqrt(ex * ex + ez * ez) + (w < BENT.length ? 0.0 : 0.95));
      }

      return best;
   }

   /** How long the way to a place is, in metres. */
   static double length(int which) {
      double[][] w = BENT[which];
      return w[w.length - 1][2];
   }

   /** A place on the way to one of the places, so many metres from the middle of the square: x, z, and which way it goes. */
   static double[] on(int which, double far) {
      double[][] w = BENT[which];
      int i = 1;
      while (i < w.length - 1 && w[i][2] < far) {
         i++;
      }

      double[] a = w[i - 1];
      double[] b = w[i];
      double k = Math.max(0.0, Math.min(1.0, (far - a[2]) / (b[2] - a[2])));
      return new double[]{a[0] + (b[0] - a[0]) * k, a[1] + (b[1] - a[1]) * k, a[3] + Math.IEEEremainder(b[3] - a[3], Math.PI * 2.0) * k};
   }

   /** How far it is to the edge of a field with round corners; less than 0 on it. */
   private static double field(double x, double z, double wide, double high, double round) {
      double a = Math.abs(x) - wide + round;
      double b = Math.abs(z) - high + round;
      return Math.hypot(Math.max(a, 0.0), Math.max(b, 0.0)) + Math.min(Math.max(a, b), 0.0) - round;
   }

   /** How far it is to the nearest thing that needs level ground. */
   private static double room(double x, double z) {
      double r = Math.min(Math.hypot(x, z) - 12.0, Math.min(Math.hypot(x + 34.0, z - 14.0) - 20.0, Math.hypot(x + 39.0, z + 36.0) - 15.0));
      r = Math.min(r, Math.min(field(x - 34.0, z - 3.0, 14.0, 25.0, 4.0), field(x - 2.0, z - 52.0, 24.0, 28.0, 4.0)));
      return Math.min(r, Math.min(Math.hypot((x - 1.0) / 1.15, z + 46.0) - 20.0, Math.min(Math.hypot(x + 34.0, z + 7.0), Math.hypot(x + 39.0, z + 52.0)) - 4.0));
   }

   private static double dice(int i, int j) {
      int n = i * 374761393 + j * 668265263;
      n = (n ^ n >>> 13) * 1274126177;
      return ((n ^ n >>> 16) & 0xFFFF) / 65536.0;
   }

   private static double smooth(double t) {
      double k = Math.max(0.0, Math.min(1.0, t));
      return k * k * (3.0 - 2.0 * k);
   }

   @Override
   public double height(double x, double z) {
      double s = this.shore(x, z);
      if (s < 0.0) {
         return 0.0;
      }

      double y = 0.9 * smooth(s / 0.07) + 0.9 * smooth((s - 0.07) / 0.1);
      // Up and down a little everywhere, but level where something stands.
      y += 1.5 * smooth(room(x, z) / 9.0) * smooth((s - 0.1) / 0.12) * (Land.noise(x * 0.06 + 3.0, z * 0.06) * 0.8 + 0.35);
      // The golf hill, and one behind the stadium.
      y += 4.6 * smooth(1.0 - Math.hypot((x - 3.0) / 1.3, z + 42.0) / 17.0);
      y += 9.0 * smooth(1.0 - Math.hypot(x - 38.0, z - 46.0) / 17.0) + 6.0 * smooth(1.0 - Math.hypot(x + 34.0, z - 52.0) / 16.0);
      double pond = Math.hypot((x + 9.0) / 1.4, z + 52.0) / 4.4;
      return pond < 1.4 ? y - 0.7 * smooth((1.4 - pond) / 0.5) : y;
   }

   public Land land() {
      this.prepare();
      if (this.land == null) {
         this.land = this.making.join();
      }

      return this.land;
   }

   public synchronized void prepare() {
      if (this.making == null) {
         this.making = Aside.later(() -> Land.paint(this, -100.0, 100.0, -125.0, 125.0, 0.22));
      }
   }

   public boolean ready() {
      this.prepare();
      return this.making.isDone();
   }

   private static int plain(int c) {
      return Land.PLAIN << 24 | c;
   }

   @Override
   public int paint(double x, double z) {
      double s = this.shore(x, z);
      double patch = Land.noise(x * 0.09, z * 0.09) * 0.65 + Land.noise(x * 0.33, z * 0.33) * 0.35;
      if (s < 0.0) {
         if (s > -0.006 || s > -0.03 && s < -0.024 && patch > -0.1) {
            return plain(0xF2FBFF);
         }

         return Land.WATER << 24 | Land.mix(0x63D6E4, 0x2A8EDC, Math.pow(Math.min(1.0, -s / 0.36), 0.6) + patch * 0.06);
      }

      if (s < 0.075 + patch * 0.012) {
         return Land.SAND << 24 | Land.mix(0xF7E7B8, 0xEBD59A, 0.4 + patch * 0.5);
      }

      double mid = Math.hypot(x, z);
      if (mid < 11.0) {
         int ring = (int)(mid / 1.6);
         int part = Math.floorMod((int)Math.floor((Math.atan2(x, z) / Math.PI + 1.0) * 12.0 + ring * 0.5), 2);
         return plain(mid > 10.2 ? 0xFFF7E4 : (ring + part) % 2 == 0 ? 0xF3DDB0 : 0xE6C78F);
      }

      // The court, with its lines.
      double cx = Math.abs(x - 2.0);
      double cz = Math.abs(z - 56.0);
      if (field(x - 2.0, z - 56.0, 11.5, 18.5, 2.6) < 0.0) {
         boolean in = cx < 6.6 && cz < 14.3;
         boolean line = in && (cx > 6.25 || cz > 13.95 || Math.abs(cx - 4.9) < 0.17 || Math.abs(cz - 7.6) < 0.17 && cx < 4.9 || cx < 0.17 && cz < 7.6);
         return plain(line ? 0xFFFFFF : in ? 0x3C7BD8 : 0x37A06C);
      }

      double range = field(x - 34.0, z - 7.5, 10.5, 17.5, 5.5);
      if (range < 0.0) {
         return range > -0.3 || Math.abs(z + 6.0) < 0.2 ? plain(0xFFFFFF) : Math.floorMod((int)Math.floor(z / 3.0), 2) == 0 ? 0x8ED458 : 0x7CC54A;
      }

      if (Math.hypot(x + 34.0, z - 14.0) < 18.5) {
         return plain(Math.floorMod((int)Math.floor(Math.hypot(x + 34.0, z - 14.0) / 1.3), 2) == 0 ? 0xDCD3F2 : 0xCFC3EC);
      }

      double[] road = circuit(x, z);
      if (road[0] < 2.3) {
         double[] p = LOOP[(int)road[1]];
         double along = (x - p[0]) * Math.sin(p[2]) + (z - p[1]) * Math.cos(p[2]) + road[1] * 0.75;
         if (road[0] > 1.95) {
            return plain(Math.floorMod((int)Math.floor(along / 1.1), 2) == 0 ? 0xFFFFFF : 0xE8453C);
         }

         double side = (x - p[0]) * Math.cos(p[2]) - (z - p[1]) * Math.sin(p[2]);
         if ((int)road[1] == START) {
            return plain(Math.floorMod((int)Math.floor(side / 0.5) + (int)Math.floor(along / 0.45), 2) == 0 ? 0xFFFFFF : 0x22252C);
         }

         return plain(Land.mix(0x5A5F6C, 0x4E535F, 0.5 + patch));
      }

      double w = this.way(x, z);
      if (w < 4.0) {
         // Wider here and narrower there, and the grass grows into it.
         double rough = Land.noise(x * 1.1, z * 1.1);
         double wide = 1.95 + Land.noise(x * 0.16, z * 0.16) * 0.6 + rough * 0.3 + Land.noise(x * 2.7, z * 2.7) * 0.18;
         if (w < wide) {
            double worn = smooth((wide - w) / 1.3);
            return Land.SAND << 24 | Land.mix(0xD2B579, 0xF1DDAC, worn * 0.85 + 0.15 * rough);
         } else if (w < wide + 0.45) {
            return Land.mix(0x86B04A, 0x6FA840, 0.5 + rough * 0.5);
         }
      }

      double pond = Math.hypot((x + 9.0) / 1.4, z + 52.0) / 4.4 * (1.0 + 0.1 * Math.sin(Math.atan2(x + 9.0, z + 52.0) * 3.0));
      if (pond < 1.0) {
         return Land.WATER << 24 | Land.mix(0x3FA3E8, 0x7ADDF0, pond);
      } else if (pond < 1.13) {
         return Land.SAND << 24 | 0xEBD59A;
      }

      double green = Math.hypot((x - 5.0) / 1.25, z + 41.0) / 7.0 * (1.0 + 0.07 * Math.sin(Math.atan2(x - 5.0, z + 41.0) * 3.0));
      if (green < 1.0) {
         return Math.floorMod((int)Math.floor((x + z * 0.4) / 1.6), 2) == 0 ? 0xAEEB74 : 0x9FE066;
      }

      double bunker = Math.min(Math.hypot((x - 17.0) / 1.0, (z + 45.0) / 1.5) / 3.0, Math.hypot((x + 5.0) / 1.5, z + 36.0) / 2.6);
      if (bunker < 1.0 + patch * 0.2) {
         return Land.SAND << 24 | 0xFBEFC8;
      }

      if (Math.hypot((x - 3.0) / 1.3, z + 48.0) < 17.0 + patch * 2.0) {
         return Math.floorMod((int)Math.floor((x - z * 0.2) / 3.0), 2) == 0 ? 0x86CE52 : 0x79C247;
      }

      // Meadows with flowers in them, a few together.
      double bloom = Land.noise(x * 0.075 + 9.0, z * 0.075);
      if (bloom > 0.12) {
         int i = (int)Math.floor(x / 0.7);
         int j = (int)Math.floor(z / 0.7);
         double d = dice(i, j);
         if (d < (bloom - 0.12) * 0.7 && Math.hypot(x / 0.7 - i - 0.25 - 0.5 * dice(j, i), z / 0.7 - j - 0.25 - 0.5 * dice(i + 7, j)) < 0.24) {
            return plain(new int[]{0xFFFFFF, 0xFFE27A, 0xFF9CC0, 0xC9A2FF}[(int)((Land.noise(x * 0.12, z * 0.12 + 40.0) * 0.5 + 0.5 + dice(j, i + 3) * 0.2) * 3.99) & 3]);
         }
      }

      return Land.mix(0x7CC44C, 0x529C37, 0.5 + patch * 0.9 + Land.noise(x * 1.3, z * 1.3) * 0.12);
   }
}
