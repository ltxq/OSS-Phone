package dev.ossphone.cases;

/** Four-cornered pieces ready to be drawn: x y z u v each, and a color. */
public final class Batch {
   /** What they are covered with: nothing, the stickers under or on the case, the letters; or the phone's screen. */
   public enum With { NOTHING, UNDER, ON, MARKS }

   public final With with;
   public float[] v = new float[4096];
   public int[] c = new int[820];
   /** Corners: four for each piece. */
   public int n;
   /** Changes whenever it is made anew. */
   public int made;

   Batch(With with) {
      this.with = with;
   }

   void clear() {
      this.n = 0;
      this.made++;
   }

   void add(double x, double y, double z, double u, double v, int color) {
      int at = this.n * 5;
      if (at + 5 > this.v.length) {
         this.v = java.util.Arrays.copyOf(this.v, this.v.length * 2);
      }

      if (this.n >= this.c.length) {
         this.c = java.util.Arrays.copyOf(this.c, this.c.length * 2);
      }

      this.v[at] = (float)x;
      this.v[at + 1] = (float)y;
      this.v[at + 2] = (float)z;
      this.v[at + 3] = (float)u;
      this.v[at + 4] = (float)v;
      this.c[this.n++] = color;
   }
}
