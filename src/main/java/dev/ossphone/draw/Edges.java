package dev.ossphone.draw;

/** Where the picture changes its brightness: a line that is drawn near an edge is pulled onto it. */
final class Edges {
   private static final int REACH = 14;
   private static final float LEAST = 12.0F;
   private final int w;
   private final int h;
   private final int[] px;

   Edges(int[] px, int w, int h) {
      this.px = px;
      this.w = w;
      this.h = h;
   }

   private float light(int x, int y) {
      int c = this.px[Math.max(0, Math.min(this.h - 1, y)) * this.w + Math.max(0, Math.min(this.w - 1, x))];
      // What is see-through counts as paper.
      int a = 255 - (c >>> 24);
      return Blend.light((c >> 16 & 255) + a, (c >> 8 & 255) + a, (c & 255) + a);
   }

   float strong(int x, int y) {
      float gx = this.light(x + 1, y) - this.light(x - 1, y);
      float gy = this.light(x, y + 1) - this.light(x, y - 1);
      return (float)Math.hypot(gx, gy);
   }

   /** The strongest edge around here, or the place itself. @param zoom how large the picture is seen */
   float[] near(float x, float y, double zoom) {
      int r = (int)Math.max(2, Math.min(60, REACH / zoom));
      int cx = (int)Math.floor(x);
      int cy = (int)Math.floor(y);
      int step = Math.max(1, r / 14);
      float best = LEAST;
      float[] at = {x, y};
      for (int dy = -r; dy <= r; dy += step) {
         for (int dx = -r; dx <= r; dx += step) {
            double d = Math.hypot(dx, dy);
            if (d <= r && cx + dx >= 0 && cy + dy >= 0 && cx + dx < this.w && cy + dy < this.h) {
               float s = this.strong(cx + dx, cy + dy) * (float)(1.0 - d / r * 0.6);
               if (s > best) {
                  best = s;
                  at = new float[]{cx + dx + 0.5F, cy + dy + 0.5F};
               }
            }
         }
      }

      return at;
   }
}
