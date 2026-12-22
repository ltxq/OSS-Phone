package dev.ossphone.os.icons;

import java.awt.image.BufferedImage;

/** Soft shadows and glows. */
final class Blur {
   private Blur() {
   }

   /** Blurs a picture with premultiplied colours: three passes of a plain average look like a real soft blur. */
   static void soften(BufferedImage image, int radius) {
      if (radius < 1) {
         return;
      }

      int w = image.getWidth();
      int h = image.getHeight();
      int[] a = image.getRGB(0, 0, w, h, null, 0, w);
      int[] b = new int[a.length];
      for (int pass = 0; pass < 3; pass++) {
         average(a, b, w, h, radius);
         average(b, a, h, w, radius);
      }

      image.setRGB(0, 0, w, h, a, 0, w);
   }

   /** Along the rows; writes turned on its side, so that doing it twice goes over the columns too. */
   private static void average(int[] from, int[] to, int w, int h, int r) {
      int n = r * 2 + 1;
      for (int y = 0; y < h; y++) {
         long alpha = 0L;
         long red = 0L;
         long green = 0L;
         long blue = 0L;
         for (int x = -r; x < w + r; x++) {
            if (x + r < w) {
               int c = from[y * w + x + r];
               int k = c >>> 24;
               alpha += k;
               red += (long)k * (c >> 16 & 255);
               green += (long)k * (c >> 8 & 255);
               blue += (long)k * (c & 255);
            }

            if (x >= 0 && x < w) {
               to[x * h + y] = alpha == 0L ? 0 : (int)(alpha / n) << 24 | (int)(red / alpha) << 16 | (int)(green / alpha) << 8 | (int)(blue / alpha);
            }

            if (x - r >= 0 && x - r < w) {
               int c = from[y * w + x - r];
               int k = c >>> 24;
               alpha -= k;
               red -= (long)k * (c >> 16 & 255);
               green -= (long)k * (c >> 8 & 255);
               blue -= (long)k * (c & 255);
            }
         }
      }
   }
}
