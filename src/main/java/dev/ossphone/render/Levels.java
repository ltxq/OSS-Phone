package dev.ossphone.render;

/** The screen's picture as the graphics card wants it, and its smaller copies; only the rows that changed are made anew. */
public final class Levels {
   public final int w;
   public final int h;
   private final int[][] dots;

   public Levels(int w, int h, int levels) {
      this.w = w;
      this.h = h;
      this.dots = new int[levels][];
      for (int l = 0; l < levels; l++) {
         this.dots[l] = new int[this.wide(l) * this.high(l)];
      }
   }

   public int wide(int level) {
      return Math.max(1, this.w >> level);
   }

   public int high(int level) {
      return Math.max(1, this.h >> level);
   }

   public int[] dots(int level) {
      return this.dots[level];
   }

   /** The row after the last one, in a smaller level. */
   public int end(int to, int level) {
      return end(to, this.h, this.high(level), level);
   }

   public static int end(int to, int h, int levelH, int level) {
      return to >= h ? levelH : Math.min(levelH, to >> level);
   }

   /** @param runs first row, row after the last one, and so on */
   public void update(int[] rgb, int[] runs) {
      int[] top = this.dots[0];
      for (int r = 0; r < runs.length; r += 2) {
         for (int i = runs[r] * this.w, end = runs[r + 1] * this.w; i < end; i++) {
            int v = rgb[i];
            // RGBA in memory: as a little-endian int that is ABGR, so red and blue change places.
            top[i] = 0xFF000000 | v & 0xFF00 | (v & 0xFF) << 16 | v >>> 16 & 0xFF;
         }
      }

      for (int l = 1; l < this.dots.length; l++) {
         int aw = this.wide(l - 1);
         int ah = this.high(l - 1);
         int bw = this.wide(l);
         for (int r = 0; r < runs.length; r += 2) {
            for (int y = runs[r] >> l, end = this.end(runs[r + 1], l); y < end; y++) {
               half(this.dots[l - 1], Math.min(ah - 1, y * 2) * aw, Math.min(ah - 1, y * 2 + 1) * aw, aw, this.dots[l], y * bw, bw);
            }
         }
      }
   }

   private static void half(int[] a, int y0, int y1, int aw, int[] b, int to, int bw) {
      if (aw < 2) {
         b[to] = avg(a[y0], a[y0], a[y1], a[y1]);
         return;
      }

      for (int x = 0; x < bw; x++) {
         b[to + x] = avg(a[y0 + x * 2], a[y0 + x * 2 + 1], a[y1 + x * 2], a[y1 + x * 2 + 1]);
      }
   }

   private static int avg(int a, int b, int c, int d) {
      int lo = ((a & 0x00FF00FF) + (b & 0x00FF00FF) + (c & 0x00FF00FF) + (d & 0x00FF00FF) + 0x00020002) >>> 2 & 0x00FF00FF;
      int hi = ((a >>> 8 & 0x00FF00FF) + (b >>> 8 & 0x00FF00FF) + (c >>> 8 & 0x00FF00FF) + (d >>> 8 & 0x00FF00FF) + 0x00020002) >>> 2 & 0x00FF00FF;
      return lo | hi << 8;
   }
}
