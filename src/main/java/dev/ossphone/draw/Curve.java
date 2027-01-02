package dev.ossphone.draw;

import java.util.ArrayList;
import java.util.List;

/** A line through a few points that says what each brightness becomes. Both go from 0 to 1. */
final class Curve {
   private static final int MOST = 12;
   private static final float APART = 0.02F;
   final List<float[]> points = new ArrayList<>();

   Curve(float... xy) {
      this.set(xy);
   }

   void set(float... xy) {
      this.points.clear();
      for (int i = 0; i + 1 < xy.length; i += 2) {
         this.points.add(new float[]{xy[i], xy[i + 1]});
      }
   }

   void straight() {
      this.set(0, 0, 1, 1);
   }

   /** The point that is there, or a new one if there is room; -1 if not. */
   int take(float x, float y, float near) {
      int best = -1;
      for (int i = 0; i < this.points.size(); i++) {
         float[] p = this.points.get(i);
         float d = (float)Math.hypot(p[0] - x, p[1] - y);
         if (d < near) {
            near = d;
            best = i;
         }
      }

      if (best >= 0 || this.points.size() >= MOST) {
         return best;
      }

      int at = 0;
      while (at < this.points.size() && this.points.get(at)[0] < x) {
         at++;
      }

      if (at > 0 && x - this.points.get(at - 1)[0] < APART) {
         return at - 1;
      } else if (at < this.points.size() && this.points.get(at)[0] - x < APART) {
         return at;
      }

      this.points.add(at, new float[]{x, y});
      return at;
   }

   /** It stays between its neighbors. */
   void move(int i, float x, float y) {
      float least = i == 0 ? 0.0F : this.points.get(i - 1)[0] + APART;
      float most = i == this.points.size() - 1 ? 1.0F : this.points.get(i + 1)[0] - APART;
      float[] p = this.points.get(i);
      p[0] = Math.max(least, Math.min(most, x));
      p[1] = Math.max(0.0F, Math.min(1.0F, y));
   }

   boolean canRemove(int i) {
      return i >= 0 && i < this.points.size() && this.points.size() > 2;
   }

   /** What 0 to 255 become. Between two points it never goes beyond them. */
   void table(float[] to, int from) {
      int n = this.points.size();
      float[] slope = new float[n - 1];
      for (int i = 0; i < n - 1; i++) {
         float[] a = this.points.get(i);
         float[] b = this.points.get(i + 1);
         slope[i] = (b[1] - a[1]) / Math.max(1.0E-4F, b[0] - a[0]);
      }

      float[] m = new float[n];
      m[0] = slope[0];
      m[n - 1] = slope[n - 2];
      for (int i = 1; i < n - 1; i++) {
         float p = slope[i - 1];
         float q = slope[i];
         // The harmonic mean: flat where it turns round.
         m[i] = p * q <= 0.0F ? 0.0F : 2.0F * p * q / (p + q);
      }

      int i = 0;
      for (int v = 0; v < 256; v++) {
         float x = v / 255.0F;
         while (i < n - 2 && x > this.points.get(i + 1)[0]) {
            i++;
         }

         float[] a = this.points.get(i);
         float[] b = this.points.get(i + 1);
         float y;
         if (x <= a[0]) {
            y = a[1];
         } else if (x >= b[0]) {
            y = b[1];
         } else {
            float w = b[0] - a[0];
            float t = (x - a[0]) / w;
            float u = 1.0F - t;
            y = u * u * (1.0F + 2.0F * t) * a[1] + t * t * (3.0F - 2.0F * t) * b[1] + w * t * u * (u * m[i] - t * m[i + 1]);
         }

         to[from + v] = Math.max(0.0F, Math.min(1.0F, y)) * 255.0F;
      }
   }
}
