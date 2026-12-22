package dev.ossphone.rush;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

/** A picture to put on blocks, with smaller copies for far away. Sides are powers of two. */
final class Tex {
   final int[][] levels;
   final int w;
   final int h;

   private Tex(int[] argb, int w, int h) {
      this.w = w;
      this.h = h;
      int count = 1;
      while (w >> count > 0 && h >> count > 0 && count < 5) {
         count++;
      }

      this.levels = new int[count][];
      this.levels[0] = argb;
      for (int l = 1; l < count; l++) {
         this.levels[l] = half(this.levels[l - 1], w >> l - 1, h >> l - 1);
      }
   }

   private static int[] half(int[] from, int w, int h) {
      int[] out = new int[(w / 2) * (h / 2)];
      for (int y = 0; y < h / 2; y++) {
         for (int x = 0; x < w / 2; x++) {
            int r = 0;
            int g = 0;
            int b = 0;
            int solid = 0;
            for (int i = 0; i < 4; i++) {
               int c = from[(y * 2 + i / 2) * w + x * 2 + i % 2];
               if (c < 0) {
                  solid++;
                  r += c >> 16 & 255;
                  g += c >> 8 & 255;
                  b += c & 255;
               }
            }

            out[y * (w / 2) + x] = solid < 2 ? 0 : 0xFF000000 | r / solid << 16 | g / solid << 8 | b / solid;
         }
      }

      return out;
   }

   /** Only the first picture of an animated one. {@code tint} colours grey grass and leaves (0xFFFFFF: as it is). */
   static Tex of(BufferedImage image, int tint) {
      int w = Integer.highestOneBit(image.getWidth());
      int h = Math.min(Integer.highestOneBit(image.getHeight()), w);
      BufferedImage copy = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
      Graphics2D g = copy.createGraphics();
      g.drawImage(image, 0, 0, null);
      g.dispose();
      int[] px = copy.getRGB(0, 0, w, h, null, 0, w);
      for (int i = 0; i < px.length; i++) {
         int c = px[i];
         px[i] = c >>> 24 < 128 ? 0 : 0xFF000000 | (c >> 16 & 255) * (tint >> 16 & 255) / 255 << 16 | (c >> 8 & 255) * (tint >> 8 & 255) / 255 << 8 | (c & 255) * (tint & 255) / 255;
      }

      return new Tex(px, w, h);
   }

   /** One colour. */
   static Tex flat(int rgb) {
      int[] px = new int[256];
      java.util.Arrays.fill(px, 0xFF000000 | rgb);
      return new Tex(px, 16, 16);
   }

   /** A speckled colour, for when the game's picture can't be had. */
   static Tex plain(int rgb) {
      int[] px = new int[256];
      java.util.Random random = new java.util.Random(rgb);
      for (int i = 0; i < 256; i++) {
         float k = 0.86F + random.nextFloat() * 0.14F;
         px[i] = 0xFF000000 | (int)((rgb >> 16 & 255) * k) << 16 | (int)((rgb >> 8 & 255) * k) << 8 | (int)((rgb & 255) * k);
      }

      return new Tex(px, 16, 16);
   }
}
