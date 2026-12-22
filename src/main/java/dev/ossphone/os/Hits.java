package dev.ossphone.os;

import java.util.ArrayList;
import java.util.List;

/** Tap targets an app records while drawing, so taps match exactly what is on screen. */
public final class Hits {
   private record Hit(float x, float y, float w, float h, Runnable action) {
   }

   private final List<Hit> hits = new ArrayList<>();
   private int revision;

   public void clear() {
      this.hits.clear();
   }

   public void add(float x, float y, float w, float h, Runnable action) {
      this.hits.add(new Hit(x, y, w, h, action));
   }

   /** Runs the topmost target under the point. */
   public boolean press(float x, float y) {
      for (int i = this.hits.size() - 1; i >= 0; i--) {
         Hit h = this.hits.get(i);
         if (x >= h.x && x <= h.x + h.w && y >= h.y && y <= h.y + h.h) {
            h.action.run();
            this.revision++;
            return true;
         }
      }

      return false;
   }

   /** There is a target under the point. */
   public boolean at(float x, float y) {
      for (Hit h : this.hits) {
         if (x >= h.x && x <= h.x + h.w && y >= h.y && y <= h.y + h.h) {
            return true;
         }
      }

      return false;
   }

   public boolean over(float x, float y, float hx, float hy, float hw, float hh) {
      return x >= hx && x <= hx + hw && y >= hy && y <= hy + hh;
   }

   /** Bumped by every tap that hit something. */
   public int revision() {
      return this.revision;
   }

   public void bump() {
      this.revision++;
   }
}
