package dev.ossphone.draw;

/** Rulers that lead the hand, and mirrors that draw along. */
final class Guide {
   enum Ruler {
      NONE("Free Hand"), STRAIGHT("Straight"), PARALLEL("Parallel"), CIRCLES("Circles"), RAYS("Rays"), CUBES("Cubes");

      final String title;

      Ruler(String title) {
         this.title = title;
      }
   }

   enum Mirror {
      NONE("No Mirror"), SIDES("Left and Right"), HEIGHT("Above and Below"), FOUR("Four Parts"), TURNED("Wheel"), KALEIDO("Kaleidoscope");

      final String title;

      Mirror(String title) {
         this.title = title;
      }
   }

   Ruler ruler = Ruler.NONE;
   Mirror mirror = Mirror.NONE;
   /** The middle, as a part of the picture's width and height. */
   float mx = 0.5F;
   float my = 0.5F;
   float angle;
   int parts = 6;

   boolean on() {
      return this.ruler != Ruler.NONE || this.mirror != Mirror.NONE;
   }

   /** Brings a point onto the line of the ruler on which the stroke began. */
   float[] lead(float sx, float sy, float x, float y, float w, float h, double chosen) {
      float cx = this.mx * w;
      float cy = this.my * h;
      switch (this.ruler) {
         case STRAIGHT:
         case CUBES:
         case PARALLEL: {
            double a = this.ruler == Ruler.PARALLEL ? Math.toRadians(this.angle) : chosen;
            double ux = Math.cos(a);
            double uy = Math.sin(a);
            double d = (x - sx) * ux + (y - sy) * uy;
            return new float[]{(float)(sx + ux * d), (float)(sy + uy * d)};
         }

         case CIRCLES: {
            double r = Math.hypot(sx - cx, sy - cy);
            double a = Math.atan2(y - cy, x - cx);
            return new float[]{(float)(cx + Math.cos(a) * r), (float)(cy + Math.sin(a) * r)};
         }

         case RAYS: {
            double a = Math.atan2(sy - cy, sx - cx);
            double d = (x - cx) * Math.cos(a) + (y - cy) * Math.sin(a);
            return new float[]{(float)(cx + Math.cos(a) * d), (float)(cy + Math.sin(a) * d)};
         }

         default:
            return new float[]{x, y};
      }
   }

   /** The way a stroke goes once it can be told: the nearest that the ruler has. */
   double way(float dx, float dy) {
      double a = Math.toDegrees(Math.atan2(dy, dx));
      if (this.ruler == Ruler.CUBES) {
         double best = 90.0;
         for (double k : new double[]{-150.0, -90.0, -30.0, 30.0, 90.0, 150.0}) {
            if (off(a, k) < off(a, best)) {
               best = k;
            }
         }

         return Math.toRadians(best);
      }

      return Math.toRadians(Math.round(a / 15.0) * 15.0);
   }

   private static double off(double a, double b) {
      double d = Math.abs(a - b) % 360.0;
      return Math.min(d, 360.0 - d);
   }

   int copies() {
      switch (this.mirror) {
         case SIDES:
         case HEIGHT:
            return 2;
         case FOUR:
            return 4;
         case TURNED:
            return this.parts;
         case KALEIDO:
            return this.parts * 2;
         default:
            return 1;
      }
   }

   /** Where the i-th of them is: x, y, and the direction in to[2] (radians). */
   void copy(int i, float[] to, float w, float h) {
      if (i == 0) {
         return;
      }

      float cx = this.mx * w;
      float cy = this.my * h;
      boolean flipX = this.mirror == Mirror.SIDES || this.mirror == Mirror.FOUR && (i & 1) == 1 || this.mirror == Mirror.KALEIDO && (i & 1) == 1;
      boolean flipY = this.mirror == Mirror.HEIGHT || this.mirror == Mirror.FOUR && i >= 2;
      float x = to[0] - cx;
      float y = to[1] - cy;
      float a = to[2];
      if (flipX) {
         x = -x;
         a = (float)Math.PI - a;
      }

      if (flipY) {
         y = -y;
         a = -a;
      }

      if (this.mirror == Mirror.TURNED || this.mirror == Mirror.KALEIDO) {
         double t = Math.PI * 2.0 * (this.mirror == Mirror.KALEIDO ? i / 2 : i) / this.parts;
         float nx = (float)(x * Math.cos(t) - y * Math.sin(t));
         y = (float)(x * Math.sin(t) + y * Math.cos(t));
         x = nx;
         a += (float)t;
      }

      to[0] = x + cx;
      to[1] = y + cy;
      to[2] = a;
   }
}
