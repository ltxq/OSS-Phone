package dev.ossphone.os;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** Tap targets an app records while drawing, so taps match exactly what is on screen. */
public final class Hits {
   private record Hit(float x, float y, float w, float h, Runnable action, Supplier<Menu> menu) {
   }

   private final List<Hit> hits = new ArrayList<>();
   private int revision;

   public void clear() {
      this.shift = 0.0F;
      this.hits.clear();
   }

   public void add(float x, float y, float w, float h, Runnable action) {
      this.hits.add(new Hit(x + this.shift, y, w, h, action, null));
   }

   /** The thing there has a menu, for a right click or a long press. After its own {@link #add}, before the buttons on it. */
   public void hold(float x, float y, float w, float h, Supplier<Menu> menu) {
      this.hits.add(new Hit(x + this.shift, y, w, h, null, menu));
   }

   /** The menu of what is under the point, or null: a button on top has none. */
   public Menu menu(float x, float y) {
      for (int i = this.hits.size() - 1; i >= 0; i--) {
         Hit h = this.hits.get(i);
         if (x >= h.x && x <= h.x + h.w && y >= h.y && y <= h.y + h.h) {
            this.revision++;
            return h.menu == null ? null : h.menu.get();
         }
      }

      return null;
   }

   /** Runs the topmost target under the point. */
   private float shift;

   /** What is added from now on lies that far to the right. */
   public void shift(float dx) {
      this.shift = dx;
   }

   public boolean press(float x, float y) {
      for (int i = this.hits.size() - 1; i >= 0; i--) {
         Hit h = this.hits.get(i);
         if (h.action != null && x >= h.x && x <= h.x + h.w && y >= h.y && y <= h.y + h.h) {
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
