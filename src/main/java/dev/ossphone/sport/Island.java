package dev.ossphone.sport;

import dev.ossphone.rush.Land;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** The island of the Sports Hub as ground: a beach all around, a square in the middle and a way to every place. Metres; the sea is at 0. */
public final class Island implements Land.Shape {
   /** Where each place is (in the order of {@link Sport}), and where one stands before it. */
   static final double[][] PLACE = {{-34, 14}, {34, 8}, {0, -46}, {2, 56}};
   static final double[][] STAND = {{-34, -7}, {33, -13}, {5, -66}, {2, 33}};
   private static final double[][][] WAYS = {{{0, 0}, {-16, -6}, {-34, -5}}, {{0, 0}, {18, -8}, {32, -12}}, {{0, 0}, {-3, -16}, {-15, -34}, {-14, -58}, {4, -66}}, {{0, 0}, {3, 16}, {2, 36}}};
   static final Island HERE = new Island();
   final List<double[]> trees = new ArrayList<>();
   private Land land;
   private java.util.concurrent.CompletableFuture<Land> making;

   private Island() {
      Random r = new Random(11L);
      for (int i = 0; i < 4000 && this.trees.size() < 105; i++) {
         double x = r.nextDouble() * 130.0 - 65.0;
         double z = r.nextDouble() * 180.0 - 90.0;
         if (this.shore(x, z) < 0.13 || Math.hypot(x, z) < 14.0 || this.way(x, z) < 3.4 || this.busy(x, z) || this.trees.stream().anyMatch(t -> Math.hypot(t[0] - x, t[1] - z) < 4.0)) {
            continue;
         }

         this.trees.add(new double[]{x, z, 0.75 + r.nextDouble() * 0.5, r.nextInt(3)});
      }
   }

   private boolean busy(double x, double z) {
      return Math.hypot(x + 34.0, z - 14.0) < 21.0 || Math.abs(x + 34.0) < 7.0 && z < 0.0 && z > -20.0 || Math.abs(x - 34.0) < 13.0 && z > -24.0 && z < 29.0 || Math.abs(x - 2.0) < 24.0 && z > 24.0 && z < 80.0
         || Math.hypot((x - 1.0) / 1.15, z + 46.0) < 20.0 || Math.abs(x - 5.0) < 7.0 && z < -56.0;
   }

   /** 0 at the water's edge, more inland. */
   private double shore(double x, double z) {
      double a = Math.atan2(x, z);
      double wave = 1.0 + 0.045 * Math.sin(a * 3.0 + 0.6) + 0.035 * Math.sin(a * 5.0 + 2.0) + 0.018 * Math.sin(a * 11.0);
      return 1.0 - Math.hypot(x / 64.0, z / 90.0) / wave;
   }

   /** How far it is to the nearest way. */
   private double way(double x, double z) {
      double best = 1.0E9;
      for (double[][] w : WAYS) {
         for (int i = 1; i < w.length; i++) {
            double ax = w[i - 1][0];
            double az = w[i - 1][1];
            double dx = w[i][0] - ax;
            double dz = w[i][1] - az;
            double t = Math.max(0.0, Math.min(1.0, ((x - ax) * dx + (z - az) * dz) / (dx * dx + dz * dz)));
            best = Math.min(best, Math.hypot(x - ax - dx * t, z - az - dz * t));
         }
      }

      return best;
   }

   /** A place on the way to one of the places: 0 in the square, 1 before it. */
   static double[] on(int which, double t) {
      double[][] w = WAYS[which];
      double k = Math.max(0.0, Math.min(0.9999, t)) * (w.length - 1);
      int i = (int)k;
      return new double[]{w[i][0] + (w[i + 1][0] - w[i][0]) * (k - i), w[i][1] + (w[i + 1][1] - w[i][1]) * (k - i), Math.atan2(w[i + 1][0] - w[i][0], w[i + 1][1] - w[i][1])};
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
         this.making = java.util.concurrent.CompletableFuture.supplyAsync(() -> Land.paint(this, -100.0, 100.0, -125.0, 125.0, 0.22));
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
      if (cx < 11.5 && cz < 18.5) {
         boolean in = cx < 6.6 && cz < 14.3;
         boolean line = in && (cx > 6.25 || cz > 13.95 || Math.abs(cx - 4.9) < 0.17 || Math.abs(cz - 7.6) < 0.17 && cx < 4.9 || cx < 0.17 && cz < 7.6);
         return plain(line ? 0xFFFFFF : in ? 0x3C7BD8 : 0x37A06C);
      }

      double ax = Math.abs(x - 34.0);
      if (ax < 10.5 && z > -10.0 && z < 25.0) {
         return ax > 10.2 || Math.abs(z + 6.0) < 0.2 ? plain(0xFFFFFF) : Math.floorMod((int)Math.floor(z / 3.0), 2) == 0 ? 0x8ED458 : 0x7CC54A;
      }

      if (Math.hypot(x + 34.0, z - 14.0) < 18.5) {
         return plain(Math.floorMod((int)Math.floor(Math.hypot(x + 34.0, z - 14.0) / 1.3), 2) == 0 ? 0xDCD3F2 : 0xCFC3EC);
      }

      double w = this.way(x, z);
      double wide = 2.1 + patch * 0.35;
      if (w < wide) {
         return Land.SAND << 24 | (w > wide - 0.35 ? 0xD9BC82 : 0xF1DDAC);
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

      return Land.mix(0x74BD48, 0x58A43A, 0.5 + patch * 0.9);
   }
}
