package dev.ossphone.camera;

/**
 * Picks the frames of the game that lie nearest to an even beat. Taking a frame whenever enough time has passed gives
 * now a short and now a long gap, which is seen as jerks; here every picture belongs to a place on an even line of time,
 * and says which. Times in nanoseconds.
 */
public final class Beat {
   private static final double PAUSE = 5.0E8;
   private double next;
   private double gap;
   private double frame = 1.6E7;
   private long before;
   private boolean begun;

   /**
    * Asked for every frame. The place in time of the picture to be taken now, or -1: none now. A place that no frame was
    * near to is left out; the others stay where they are.
    */
   public long due(long now, double perSecond) {
      double g = 1.0E9 / perSecond;
      double since = now - this.before;
      this.before = now;
      if (!this.begun || g != this.gap || since > PAUSE || since < 0.0) {
         this.begun = true;
         this.gap = g;
         this.next = now;
      } else {
         this.frame += (since - this.frame) * 0.1;
      }

      // A game about as fast as the beat: every frame is one picture, or a little early and late in turn would lose some.
      boolean alike = this.frame > g * 0.8 && this.frame < g * 1.2;
      if (now + (alike ? g * 0.95 : Math.min(this.frame, g) * 0.5) < this.next) {
         return -1L;
      }

      // Behind: the place nearest to now.
      double behind = (now - this.next) / g;
      this.next += Math.max(0.0, alike ? Math.floor(behind) : Math.rint(behind)) * g;
      long place = Math.round(this.next);
      this.next += g;
      return place;
   }

   /** The next picture is taken at once, and the line of time begins with it. */
   public void restart() {
      this.begun = false;
   }

   /** Frames a second the game manages now. */
   public double pace() {
      return 1.0E9 / this.frame;
   }
}
