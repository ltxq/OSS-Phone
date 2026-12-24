package dev.ossphone.kart;

import java.util.ArrayList;
import java.util.List;

/** A road as places in even steps along its middle, each with a height, a width and how much it leans. Metres. */
public final class Road {
   static final int OPEN = 0;
   /** Stands on posts; whatever is below stays there. */
   static final int BRIDGE = 1;
   /** Nothing to drive on: it has to be jumped. */
   static final int GAP = 2;
   /** Under a roof of ice. */
   static final int CAVE = 3;
   final boolean round;
   public final int n;
   final double length;
   final double step;
   public final double[] x;
   public final double[] z;
   final double[] h;
   final double[] half;
   /** Which way it goes: a heading, with (sin, cos) ahead. */
   public final double[] way;
   /** How much it bends, 1/m: more than 0 to the right. */
   final double[] bend;
   /** How much lower it is for every metre to the right. */
   final double[] bank;
   final int[] kind;
   /** Of every place, counted in the points it was made from. */
   final double[] from;

   /** Points of x, z, height, half the width. */
   Road(double[][] c, boolean round, int soft, double lean) {
      this.round = round;
      List<double[]> fine = new ArrayList<>();
      int parts = round ? c.length : c.length - 1;
      int cuts = 40;
      for (int i = 0; i < parts; i++) {
         double[] a = c[round ? (i + c.length - 1) % c.length : Math.max(0, i - 1)];
         double[] b = c[i];
         double[] d = c[(i + 1) % c.length];
         double[] e = c[round ? (i + 2) % c.length : Math.min(c.length - 1, i + 2)];
         for (int k = 0; k < cuts; k++) {
            double t = k / (double)cuts;
            double[] p = new double[5];
            for (int m = 0; m < 4; m++) {
               p[m] = curve(a[m], b[m], d[m], e[m], t);
            }

            p[4] = i + t;
            fine.add(p);
         }
      }

      if (!round) {
         double[] e = c[c.length - 1];
         fine.add(new double[]{e[0], e[1], e[2], e[3], c.length - 1});
      }

      int m = fine.size();
      for (int pass = 0; pass < 2 && soft > 0; pass++) {
         List<double[]> next = new ArrayList<>();
         for (int i = 0; i < m; i++) {
            double[] s = new double[5];
            for (int k = -soft; k <= soft; k++) {
               double[] q = fine.get(Math.floorMod(i + k, m));
               for (int j = 0; j < 4; j++) {
                  s[j] += q[j] / (2 * soft + 1);
               }
            }

            s[4] = fine.get(i)[4];
            next.add(s);
         }

         fine = next;
      }

      int last = round ? m : m - 1;
      double all = 0.0;
      for (int i = 0; i < last; i++) {
         double[] a = fine.get(i);
         double[] b = fine.get((i + 1) % m);
         all += Math.hypot(b[0] - a[0], b[1] - a[1]);
      }

      this.length = all;
      this.n = (int)Math.round(all) + (round ? 0 : 1);
      this.step = all / (round ? this.n : this.n - 1);
      this.x = new double[this.n];
      this.z = new double[this.n];
      this.h = new double[this.n];
      this.half = new double[this.n];
      this.way = new double[this.n];
      this.bend = new double[this.n];
      this.bank = new double[this.n];
      this.kind = new int[this.n];
      this.from = new double[this.n];
      double gone = 0.0;
      int at = 0;
      for (int i = 0; i < last && at < this.n; i++) {
         double[] a = fine.get(i);
         double[] b = fine.get((i + 1) % m);
         double d = Math.hypot(b[0] - a[0], b[1] - a[1]);
         while (at < this.n && at * this.step <= gone + d + 1.0E-6) {
            double t = (at * this.step - gone) / d;
            this.x[at] = a[0] + (b[0] - a[0]) * t;
            this.z[at] = a[1] + (b[1] - a[1]) * t;
            this.h[at] = a[2] + (b[2] - a[2]) * t;
            this.half[at] = a[3] + (b[3] - a[3]) * t;
            this.from[at] = a[4];
            at++;
         }

         gone += d;
      }

      for (int i = 0; i < this.n; i++) {
         int a = this.i(i - 1);
         int b = this.i(i + 1);
         this.way[i] = Math.atan2(this.x[b] - this.x[a], this.z[b] - this.z[a]);
      }

      for (int i = 0; i < this.n; i++) {
         this.bend[i] = Track.turn(this.way[this.i(i + 3)] - this.way[this.i(i - 3)]) / (6.0 * this.step);
      }

      for (int i = 0; i < this.n; i++) {
         double s = 0.0;
         for (int k = -7; k <= 7; k++) {
            s += Math.max(-0.2, Math.min(0.2, this.bend[this.i(i + k)] * lean)) / 15.0;
         }

         this.bank[i] = s;
      }
   }

   private static double curve(double a, double b, double c, double d, double t) {
      return 0.5 * (2.0 * b + (c - a) * t + (2.0 * a - 5.0 * b + 4.0 * c - d) * t * t + (3.0 * b - a - 3.0 * c + d) * t * t * t);
   }

   int i(int k) {
      return this.round ? Math.floorMod(k, this.n) : Math.max(0, Math.min(this.n - 1, k));
   }

   /** The first place made from this point. */
   int of(double point) {
      for (int i = 0; i < this.n; i++) {
         if (this.from[i] >= point) {
            return i;
         }
      }

      return this.n - 1;
   }

   /** A place beside the middle: x, height, z. */
   public double[] on(int k, double right) {
      int i = this.i(k);
      return new double[]{this.x[i] + Math.cos(this.way[i]) * right, this.surface(i, 0.0, right), this.z[i] - Math.sin(this.way[i]) * right};
   }

   /** From a place of the middle: how far ahead, and how far to the right. */
   double[] where(int i, double qx, double qz) {
      double dx = qx - this.x[i];
      double dz = qz - this.z[i];
      double s = Math.sin(this.way[i]);
      double c = Math.cos(this.way[i]);
      return new double[]{dx * s + dz * c, dx * c - dz * s};
   }

   double surface(int i, double ahead, double right) {
      double t = Math.max(-1.0, Math.min(1.0, ahead / this.step));
      int o = this.i(t < 0.0 ? i - 1 : i + 1);
      double u = Math.abs(t);
      double most = this.half[i] + 1.2;
      double r = Math.max(-most, Math.min(most, right));
      return this.h[i] + (this.h[o] - this.h[i]) * u - (this.bank[i] + (this.bank[o] - this.bank[i]) * u) * r;
   }

   /** Something is there to stand on, and it is not in the air. */
   boolean ground(int i) {
      return this.kind[i] == OPEN || this.kind[i] == CAVE;
   }

   /** The place nearest to somewhere among those around another. */
   int near(int around, int reach, double qx, double qz, boolean ground) {
      int best = -1;
      double least = 1.0E18;
      for (int k = -reach; k <= reach; k++) {
         int i = this.i(around + k);
         if (ground && !this.ground(i)) {
            continue;
         }

         double d = (this.x[i] - qx) * (this.x[i] - qx) + (this.z[i] - qz) * (this.z[i] - qz);
         if (d < least) {
            least = d;
            best = i;
         }
      }

      return best;
   }

   /** How far outside of the road, less than 0 on it; round its end too. */
   double off(int i, double[] w) {
      double over = Math.max(0.0, Math.abs(w[0]) - this.step);
      double side = Math.abs(w[1]) - this.half[i];
      return over == 0.0 ? side : side > 0.0 ? Math.hypot(over, side) : over;
   }
}
