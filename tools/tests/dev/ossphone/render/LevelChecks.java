package dev.ossphone.render;

import java.util.Arrays;
import java.util.Random;

/** The screen's smaller copies without Minecraft: only the changed rows made anew has to be the same as all of them. */
public final class LevelChecks {
   private static boolean bad;

   private static void check(String what, boolean ok) {
      System.out.println((ok ? "PASS " : "FAIL ") + what);
      bad |= !ok;
   }

   public static void main(String[] a) {
      Random r = new Random(3);
      boolean same = true;
      for (int[] size : new int[][]{{768, 1638}, {512, 1092}, {384, 819}, {641, 1365}}) {
         int w = size[0];
         int h = size[1];
         int[] src = r.ints((long)w * h).toArray();
         Levels some = new Levels(w, h, 3);
         some.update(src, new int[]{0, h});
         for (int i = 0; i < 30; i++) {
            int from = r.nextInt(h / 16) * 16;
            int to = i % 3 == 0 ? h : Math.min(h, from + 16 * (1 + r.nextInt(9)));
            for (int k = from * w; k < to * w; k++) {
               src[k] = r.nextInt();
            }

            some.update(src, new int[]{from, to});
         }

         Levels all = new Levels(w, h, 3);
         all.update(src, new int[]{0, h});
         for (int l = 0; l < 3; l++) {
            same &= Arrays.equals(all.dots(l), some.dots(l));
         }

         int v = src[w + 1];
         same &= all.dots(0)[w + 1] == (0xFF000000 | (v & 0xFF) << 16 | v & 0xFF00 | v >>> 16 & 0xFF);
         int sum = (src[0] >>> 16 & 0xFF) + (src[1] >>> 16 & 0xFF) + (src[w] >>> 16 & 0xFF) + (src[w + 1] >>> 16 & 0xFF);
         same &= (all.dots(1)[0] & 0xFF) == (sum + 2) / 4;
      }

      check("the changed rows are enough, and the colors are right", same);
      int[] src = r.ints(768 * 1638).toArray();
      Levels l = new Levels(768, 1638, 3);
      long t = 0L;
      for (int i = 0; i < 400; i++) {
         t = i == 200 ? System.nanoTime() : t;
         l.update(src, new int[]{0, 1638});
      }

      System.out.printf("a whole screen in %.2f ms%n", (System.nanoTime() - t) / 200 / 1.0E6);
      System.exit(bad ? 1 : 0);
   }
}
