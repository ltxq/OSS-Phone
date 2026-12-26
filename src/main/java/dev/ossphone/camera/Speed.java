package dev.ossphone.camera;

/**
 * How many pictures a second a clip gets: as many as wanted, or half of them while the game does not manage that. 45 on a
 * line of 60 come in twos and ones, and that looks worse than 30 that come evenly.
 */
final class Speed {
   private static final double TOO_MANY = 4.0;
   private final int full;
   private int now;
   private long before;
   private double missed;
   private int calm;
   private int wait;

   Speed(int full) {
      this.full = full;
      this.restart();
   }

   void restart() {
      this.now = this.full;
      this.before = 0L;
      this.missed = 0.0;
      this.calm = 0;
      this.wait = 3;
   }

   /** For each picture: its place in time (ns), and the frames a second the game makes. */
   int next(long at, double pace) {
      double places = this.before == 0L ? 1.0 : (at - this.before) * this.now / 1.0E9;
      this.before = at;
      if (this.now == this.full) {
         // Those of about the last half second.
         this.missed = this.missed * 0.97 + Math.min(3.0, Math.max(0.0, Math.rint(places) - 1.0));
         if (this.missed > TOO_MANY) {
            this.now = this.full / 2;
            this.missed = 0.0;
            this.calm = 0;
         }
      } else {
         this.calm = pace > this.full * 0.97 ? this.calm + 1 : 0;
         if (this.calm > this.wait * this.now) {
            // Each time it was too early for that, the next try waits longer.
            this.now = this.full;
            this.wait = Math.min(60, this.wait * 2);
         }
      }

      return this.now;
   }
}
