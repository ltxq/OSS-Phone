package dev.ossphone.brain;

import java.util.Random;

/** A field of digits: a rectangle that adds up to ten goes. */
public final class Tens {
   public static final int W = 9;
   public static final int H = 13;
   public static final double TIME = 100.0;
   public final int[] cells = new int[W * H];
   public int score;
   private final Random random;

   public Tens(Random random) {
      this.random = random;
      do {
         for (int i = 0; i < this.cells.length; i++) {
            this.cells[i] = 1 + random.nextInt(9);
         }
      } while (this.hint() == null);
   }

   public int sum(int x0, int y0, int x1, int y1) {
      int s = 0;
      for (int y = Math.min(y0, y1); y <= Math.max(y0, y1); y++) {
         for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++) {
            s += this.cells[y * W + x];
         }
      }

      return s;
   }

   /** How many digits went; 0 if it is no ten. */
   public int take(int x0, int y0, int x1, int y1) {
      if (this.sum(x0, y0, x1, y1) != 10) {
         return 0;
      }

      int n = 0;
      for (int y = Math.min(y0, y1); y <= Math.max(y0, y1); y++) {
         for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++) {
            n += this.cells[y * W + x] != 0 ? 1 : 0;
            this.cells[y * W + x] = 0;
         }
      }

      this.score += n;
      return n;
   }

   /** A rectangle that would do, or null. */
   public int[] hint() {
      for (int y0 = 0; y0 < H; y0++) {
         for (int x0 = 0; x0 < W; x0++) {
            for (int y1 = y0; y1 < H; y1++) {
               for (int x1 = x0; x1 < W; x1++) {
                  int s = this.sum(x0, y0, x1, y1);
                  if (s == 10) {
                     return new int[]{x0, y0, x1, y1};
                  }

                  if (s > 10) {
                     break;
                  }
               }
            }
         }
      }

      return null;
   }

   /** Nothing adds up to ten any more: what is left is laid out anew, and new digits come into the gaps. */
   public void again() {
      do {
         for (int i = 0; i < this.cells.length; i++) {
            this.cells[i] = 1 + this.random.nextInt(9);
         }
      } while (this.hint() == null);
   }
}
