package dev.ossphone.comms;

/**
 * A finger that moves on a real phone. Its moves come now early, now late, and never quite as often as the screen is drawn:
 * taken as they come, a page would follow it in small jerks. So for every picture this says where the finger was, by the
 * real phone's own clock, at one steady moment before.
 */
final class Finger {
   /** How long before the picture, and how far beyond the last move, in ms. */
   private static final double BEFORE = 6.0;
   private static final double BEYOND = 17.0;
   private static final int KEPT = 8;
   private final double[] times = new double[KEPT];
   private final float[] xs = new float[KEPT];
   private final float[] ys = new float[KEPT];
   private int n;
   private boolean down;
   /** Our clock minus theirs, for the quickest move lately. */
   private double quickest = Double.NaN;

   /** A new touch: nothing of the last one counts any more. */
   synchronized void clear() {
      this.n = 0;
      this.down = false;
   }

   /** The phone knows of the touch: from now on it may be moved. */
   synchronized void down() {
      this.down = true;
   }

   synchronized void move(double time, float x, float y, double now) {
      double way = now - time;
      this.quickest = Double.isNaN(this.quickest) || Math.abs(way - this.quickest) > 1000.0 ? way : Math.min(way, this.quickest + 0.02);
      if (this.n > 0 && time <= this.times[this.n - 1]) {
         return;
      }

      if (this.n == KEPT) {
         System.arraycopy(this.times, 1, this.times, 0, KEPT - 1);
         System.arraycopy(this.xs, 1, this.xs, 0, KEPT - 1);
         System.arraycopy(this.ys, 1, this.ys, 0, KEPT - 1);
         this.n--;
      }

      this.times[this.n] = time;
      this.xs[this.n] = x;
      this.ys[this.n] = y;
      this.n++;
   }

   /** Where it is for a picture that is drawn now, or null: there is nothing to say. */
   synchronized float[] at(double now) {
      if (!this.down || this.n == 0) {
         return null;
      }

      double when = now - this.quickest - BEFORE;
      int last = this.n - 1;
      if (this.n == 1 || when <= this.times[0]) {
         return new float[]{this.xs[0], this.ys[0]};
      }

      int i = last;
      while (i > 1 && this.times[i - 1] >= when) {
         i--;
      }

      double step = this.times[i] - this.times[i - 1];
      if (when > this.times[last]) {
         // One that rests sends nothing: then it is where it was last.
         when = step > 40.0 || when - this.times[last] > 40.0 ? this.times[last] : Math.min(when, this.times[last] + Math.min(BEYOND, step));
      }

      float part = (float)((when - this.times[i - 1]) / step);
      return new float[]{this.xs[i - 1] + (this.xs[i] - this.xs[i - 1]) * part, this.ys[i - 1] + (this.ys[i] - this.ys[i - 1]) * part};
   }
}
