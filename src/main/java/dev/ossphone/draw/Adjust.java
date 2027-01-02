package dev.ossphone.draw;

/** A change of colors that lies on the picture as a layer of its own and can be set anew at any time. Never changed, only replaced. */
final class Adjust {
   String filter = "";
   float[] knobs;
   /** 0xRRGGBB, for those that need one. */
   int color;
   private transient Filter.One one;

   Adjust() {
   }

   Adjust(Filter f, float[] knobs, int color) {
      this.filter = f.name;
      this.knobs = knobs.clone();
      this.color = color & 0xFFFFFF;
   }

   Filter filter() {
      for (Filter f : Filter.ALL) {
         if (f.name.equals(this.filter) && f.tone != null) {
            return f;
         }
      }

      return null;
   }

   /** What comes from a file may be anything. */
   boolean fine() {
      Filter f = this.filter();
      if (f == null || this.knobs == null || this.knobs.length != f.first().length) {
         return false;
      }

      for (float k : this.knobs) {
         if (!(Math.abs(k) < 1.0E6F)) {
            return false;
         }
      }

      return true;
   }

   Filter.One one() {
      if (this.one == null) {
         this.one = this.filter().tone.of(this.knobs, this.color);
      }

      return this.one;
   }

   /** @param last colors that were worked out before, and behind them what became of them: 2048 of each */
   static int of(Filter.One f, int c, int[] last) {
      int rgb = Blend.plain(c) & 0xFFFFFF;
      int i = (rgb * 0x9E3779B1 >>> 21) & 2047;
      // One more, so that an empty place is no black.
      if (last[i] != rgb + 1) {
         last[i] = rgb + 1;
         last[2048 + i] = f.of(rgb) & 0xFFFFFF;
      }

      return Blend.pre(c & 0xFF000000 | last[2048 + i]);
   }
}
