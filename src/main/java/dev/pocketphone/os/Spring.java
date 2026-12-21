package dev.pocketphone.os;

/**
 * A damped spring toward a target: motion that keeps its speed when the target changes (a swipe
 * released mid-way carries on smoothly) and settles without a hard stop, the way iOS animates.
 * {@code response} is roughly how long it takes in seconds; {@code damping} 1 means no overshoot.
 */
public final class Spring {
   public float x;
   public float v;
   public float target;
   private final float response;
   private final float damping;
   private final float tolerance;

   public Spring(float response, float damping, float tolerance) {
      this.response = response;
      this.damping = damping;
      this.tolerance = tolerance;
   }

   public void step(float dt) {
      if (this.settled() || dt <= 0.0F) {
         return;
      }

      float w = (float)(Math.PI * 2.0 / this.response);
      float k = w * w;
      float c = 2.0F * this.damping * w;
      int n = Math.max(1, (int)Math.ceil(dt / 0.004F));
      float h = dt / n;

      for (int i = 0; i < n; i++) {
         float a = k * (this.target - this.x) - c * this.v;
         this.v += a * h;
         this.x += this.v * h;
      }

      if (Math.abs(this.target - this.x) < this.tolerance && Math.abs(this.v) < this.tolerance * 10.0F) {
         this.x = this.target;
         this.v = 0.0F;
      }
   }

   public boolean settled() {
      return this.x == this.target && this.v == 0.0F;
   }

   public void snap(float value) {
      this.x = value;
      this.target = value;
      this.v = 0.0F;
   }
}
