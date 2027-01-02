package dev.ossphone.draw;

/** What a layer was like before it was drawn on, in squares, and only those that were touched. */
final class Tiles {
   static final int SIDE = 64;
   final Layer layer;
   private final int across;
   private final int[][] old;
   private int kept;

   Tiles(Layer layer) {
      this.layer = layer;
      this.across = (layer.w + SIDE - 1) / SIDE;
      this.old = new int[this.across * ((layer.h + SIDE - 1) / SIDE)][];
   }

   boolean empty() {
      return this.kept == 0;
   }

   long bytes() {
      return (long)this.kept * SIDE * SIDE * 4L;
   }

   /** Call it before the pixels there change. */
   void keep(int x0, int y0, int x1, int y1) {
      for (int ty = y0 / SIDE; ty <= (y1 - 1) / SIDE; ty++) {
         for (int tx = x0 / SIDE; tx <= (x1 - 1) / SIDE; tx++) {
            int i = ty * this.across + tx;
            if (this.old[i] == null) {
               this.old[i] = new int[SIDE * SIDE];
               this.kept++;
               this.copy(tx, ty, this.old[i], false);
            }
         }
      }
   }

   /** What others kept is kept here as well, unless it is known already. */
   void also(Tiles t) {
      for (int i = 0; i < this.old.length; i++) {
         if (this.old[i] == null && t.old[i] != null) {
            this.old[i] = t.old[i];
            this.kept++;
         }
      }
   }

   void all() {
      this.keep(0, 0, this.layer.w, this.layer.h);
   }

   private void copy(int tx, int ty, int[] tile, boolean back) {
      int x = tx * SIDE;
      int n = Math.min(SIDE, this.layer.w - x);
      int[] px = this.layer.px();
      for (int y = ty * SIDE, r = 0; r < SIDE && y < this.layer.h; y++, r++) {
         if (back) {
            System.arraycopy(tile, r * SIDE, px, y * this.layer.w + x, n);
         } else {
            System.arraycopy(px, y * this.layer.w + x, tile, r * SIDE, n);
         }
      }
   }

   /** What was there before; the square must be kept. */
   int was(int x, int y) {
      return this.old[y / SIDE * this.across + x / SIDE][(y & SIDE - 1) * SIDE + (x & SIDE - 1)];
   }

   int[] tile(int x, int y) {
      return this.old[y / SIDE * this.across + x / SIDE];
   }

   /** Puts everything back as it was, and goes on keeping it. */
   Area restore() {
      return this.each(false);
   }

   /** What was goes on the layer, and what is there now is kept instead: once for undo, once more for redo. */
   Area swap() {
      return this.each(true);
   }

   private Area each(boolean swap) {
      Area a = new Area();
      for (int i = 0; i < this.old.length; i++) {
         if (this.old[i] != null) {
            int tx = i % this.across;
            int ty = i / this.across;
            int[] now = null;
            if (swap) {
               now = new int[SIDE * SIDE];
               this.copy(tx, ty, now, false);
            }

            this.copy(tx, ty, this.old[i], true);
            if (swap) {
               this.old[i] = now;
            }

            a.add(tx * SIDE, ty * SIDE, tx * SIDE + SIDE, ty * SIDE + SIDE);
         }
      }

      this.layer.rev++;
      return a.in(this.layer.w, this.layer.h);
   }
}
