package dev.ossphone.render;

/** The clock that everything about the phone in the hand moves by. */
public final class Moves {
   /** Nanoseconds, or 0 while the real clock is used. */
   private static volatile long held;

   private Moves() {
   }

   public static long now() {
      long h = held;
      return h != 0L ? h : System.nanoTime();
   }

   /** For a film of it, picture by picture: the clock stands still and goes on only by {@link #on}. */
   public static void hold(boolean on) {
      held = on ? System.nanoTime() : 0L;
   }

   public static void on(double seconds) {
      held += (long)(seconds * 1.0E9);
   }

   /** From 0 to 1 and still at both ends, without a jerk where it begins and ends. */
   public static float ease(float a, float b, float x) {
      float t = Math.max(0.0F, Math.min(1.0F, (x - a) / (b - a)));
      return t * t * t * (t * (t * 6.0F - 15.0F) + 10.0F);
   }

   /** Something with weight on its way: it goes a little too far and comes back, and may be sent elsewhere at any time. */
   public static final class Spring {
      public float at;
      public float speed;

      /** @param quick how fast, in radians a second; calm: 1 stops without going too far, less goes past it */
      public void go(float to, float dt, float quick, float calm) {
         int n = Math.max(1, (int)Math.ceil(dt * 240.0F));
         float h = dt / n;
         for (int i = 0; i < n; i++) {
            this.speed += (quick * quick * (to - this.at) - 2.0F * calm * quick * this.speed) * h;
            this.at += this.speed * h;
         }

         if (Math.abs(to - this.at) < 1.0E-4F && Math.abs(this.speed) < 2.0E-3F) {
            this.rest(to);
         }
      }

      public void rest(float where) {
         this.at = where;
         this.speed = 0.0F;
      }
   }
}
