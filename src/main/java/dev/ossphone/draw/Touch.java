package dev.ossphone.draw;

import dev.ossphone.os.Hits;
import java.util.ArrayList;
import java.util.List;

/** What can be tapped and what can be pulled, as it was drawn last. Places are given from a corner that can be moved. */
final class Touch {
   interface Pull {
      /** Where it is pulled to: 0 to 1 over its area, or beyond. */
      void to(float fx, float fy);
   }

   record Grab(float x, float y, float w, float h, float in, Pull pull, Runnable end) {
      void pull(float px, float py) {
         this.pull.to((px - this.x - this.in) / (this.w - this.in * 2.0F), (py - this.y) / this.h);
      }
   }

   final Hits hits = new Hits();
   private final List<Grab> grabs = new ArrayList<>();
   private float ox;
   private float oy;
   private float top = -9999.0F;
   private float end = 9999.0F;
   /** Only a part is painted anew: everything is known already. */
   boolean quiet;

   void clear() {
      this.hits.clear();
      this.grabs.clear();
      this.from(0.0F, 0.0F);
      this.all();
   }

   void from(float x, float y) {
      this.ox = x;
      this.oy = y;
   }

   /** Only what is between these two lines can be touched: the rest is scrolled away. */
   void between(float y0, float y1) {
      this.top = y0 + this.oy;
      this.end = y1 + this.oy;
   }

   void all() {
      this.top = -9999.0F;
      this.end = 9999.0F;
   }

   void tap(float x, float y, float w, float h, Runnable what) {
      float y0 = Math.max(this.top, y + this.oy);
      float y1 = Math.min(this.end, y + h + this.oy);
      if (y1 > y0 && !this.quiet) {
         this.hits.add(x + this.ox, y0, w, y1 - y0, what);
      }
   }

   /** @param in how far from its left and right edge 0 and 1 are */
   void grab(float x, float y, float w, float h, float in, Pull pull, Runnable end) {
      if (!this.quiet && y + this.oy < this.end && y + h + this.oy > this.top) {
         this.grabs.add(new Grab(x + this.ox, y + this.oy, w, h, in, pull, end));
      }
   }

   Grab grabbed(float x, float y) {
      if (y < this.top || y > this.end) {
         return null;
      }

      for (int i = this.grabs.size() - 1; i >= 0; i--) {
         Grab g = this.grabs.get(i);
         if (x >= g.x && x <= g.x + g.w && y >= g.y && y <= g.y + g.h) {
            return g;
         }
      }

      return null;
   }
}
