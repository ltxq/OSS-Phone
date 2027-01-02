package dev.ossphone.draw;

import java.util.Random;

/** The paper under a pencil or the gaps in chalk: noise of 256 by 256 that goes on without a seam, made when it is needed. */
enum Grain {
   NONE, PAPER, CANVAS, CHALK, SAND, CLOUD;

   private float[] noise;

   synchronized float[] noise() {
      if (this.noise == null && this != NONE) {
         this.noise = this.make();
      }

      return this.noise;
   }

   private float[] make() {
      Random r = new Random(7L + this.ordinal());
      float[] n = new float[65536];
      for (int i = 0; i < n.length; i++) {
         n[i] = r.nextFloat();
      }

      switch (this) {
         case PAPER:
            n = mix(even(soft(n, 1, 1)), even(soft(n, 3, 3)), 0.35F);
            break;
         case CHALK:
            n = mix(even(soft(n, 2, 1)), even(soft(n, 6, 6)), 0.45F);
            break;
         case CLOUD:
            n = mix(even(soft(n, 9, 9)), even(soft(n, 26, 26)), 0.5F);
            break;
         case CANVAS: {
            float[] s = even(soft(n, 1, 1));
            for (int y = 0; y < 256; y++) {
               for (int x = 0; x < 256; x++) {
                  float weave = ((x >> 2) + (y >> 2) & 1) == 0 ? (x & 3) - 1.5F : (y & 3) - 1.5F;
                  s[y << 8 | x] = s[y << 8 | x] * 0.35F + 0.65F * Math.abs(weave) / 1.5F;
               }
            }

            n = s;
            break;
         }

         default:
            break;
      }

      return even(n);
   }

   private static float[] mix(float[] a, float[] b, float k) {
      float[] out = new float[a.length];
      for (int i = 0; i < a.length; i++) {
         out[i] = a[i] * (1.0F - k) + b[i] * k;
      }

      return out;
   }

   /** From 0 to 1, each value about as often as any other. */
   private static float[] even(float[] n) {
      float[] sorted = n.clone();
      java.util.Arrays.sort(sorted);
      float[] out = new float[n.length];
      for (int i = 0; i < n.length; i++) {
         int p = java.util.Arrays.binarySearch(sorted, n[i]);
         out[i] = Math.max(0, p) / (float)(n.length - 1);
      }

      return out;
   }

   private static float[] soft(float[] n, int rx, int ry) {
      float[] mid = new float[n.length];
      float[] out = new float[n.length];
      for (int y = 0; y < 256; y++) {
         for (int x = 0; x < 256; x++) {
            float s = 0.0F;
            for (int i = -rx; i <= rx; i++) {
               s += n[y << 8 | x + i & 255];
            }

            mid[y << 8 | x] = s;
         }
      }

      for (int y = 0; y < 256; y++) {
         for (int x = 0; x < 256; x++) {
            float s = 0.0F;
            for (int i = -ry; i <= ry; i++) {
               s += mid[(y + i & 255) << 8 | x];
            }

            out[y << 8 | x] = s;
         }
      }

      return out;
   }
}
