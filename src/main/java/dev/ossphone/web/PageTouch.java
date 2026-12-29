package dev.ossphone.web;

/** A finger on a page: a tap clicks, a drag moves the page and lets it glide on. Positions are canvas pixels on the page. */
public final class PageTouch {
   private static final float TAP_SLOP = 8.0F;
   /** Shorter than this before letting go, a drag still counts as a flick. */
   private static final float FLICK_SECONDS = 0.09F;
   private static final float SLOWER = 2.6F;
   private static final float SLOWEST = 40.0F;

   private float pressX;
   private float pressY;
   private float lastX;
   private float lastY;
   private long lastNanos;
   private float speedX;
   private float speedY;
   private long glideNanos;
   private boolean down;
   private boolean dragging;

   public void press(float x, float y) {
      // Stops the page where it is, as a finger does.
      this.stop();
      this.pressX = this.lastX = x;
      this.pressY = this.lastY = y;
      this.lastNanos = System.nanoTime();
      this.down = true;
      this.dragging = false;
   }

   public void drag(PhonePage page, float x, float y, double scale) {
      if (!this.down) {
         return;
      }

      if (!this.dragging && Math.hypot(x - this.pressX, y - this.pressY) <= TAP_SLOP) {
         return;
      }

      this.dragging = true;
      float dx = this.lastX - x;
      float dy = this.lastY - y;
      long now = System.nanoTime();
      float dt = Math.max(0.001F, (now - this.lastNanos) / 1.0E9F);
      float k = Math.min(1.0F, dt / 0.05F);
      this.speedX += (dx / dt - this.speedX) * k;
      this.speedY += (dy / dt - this.speedY) * k;
      this.lastX = x;
      this.lastY = y;
      this.lastNanos = now;
      page.wheel(this.pressX / scale, this.pressY / scale, dx / scale, dy / scale);
   }

   /** Down and not moved yet. */
   public boolean resting() {
      return this.down && !this.dragging;
   }

   /** The finger was meant for something else: letting go does nothing. */
   public void cancel() {
      this.down = false;
      this.stop();
   }

   /** @return true if it was a tap, which is then clicked */
   public boolean release(PhonePage page, double scale) {
      if (!this.down) {
         return false;
      }

      this.down = false;
      if (!this.dragging) {
         page.mouseDown(this.pressX / scale, this.pressY / scale);
         page.mouseUp(this.pressX / scale, this.pressY / scale);
         return true;
      }

      long now = System.nanoTime();
      if ((now - this.lastNanos) / 1.0E9F < FLICK_SECONDS) {
         this.glideNanos = now;
      } else {
         this.stop();
      }

      return false;
   }

   /** Call every frame: moves a page that is gliding. */
   public void step(PhonePage page, double scale) {
      if (this.glideNanos == 0L) {
         return;
      }

      long now = System.nanoTime();
      float dt = Math.min(0.1F, (now - this.glideNanos) / 1.0E9F);
      this.glideNanos = now;
      page.wheel(this.pressX / scale, this.pressY / scale, this.speedX * dt / scale, this.speedY * dt / scale);
      float keep = (float)Math.exp(-SLOWER * dt);
      this.speedX *= keep;
      this.speedY *= keep;
      if (Math.hypot(this.speedX, this.speedY) < SLOWEST) {
         this.stop();
      }
   }

   public void stop() {
      this.glideNanos = 0L;
      this.speedX = 0.0F;
      this.speedY = 0.0F;
   }

   public boolean gliding() {
      return this.glideNanos != 0L;
   }
}
