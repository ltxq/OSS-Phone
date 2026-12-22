package dev.ossphone.camera;

import java.awt.image.BufferedImage;

/** Puts views taken side by side, all level with the horizon, together into one that bends around the player. */
public final class Panorama {
   private Panorama() {
   }

   /** @param step degrees from one picture to the next
    *  @param fov degrees from top to bottom of each picture */
   public static BufferedImage join(BufferedImage[] shots, int step, float fov) {
      int w = shots[0].getWidth();
      int h = shots[0].getHeight();
      // Pixels for a picture plane one away.
      double focal = h * 0.5 / Math.tan(Math.toRadians(fov) * 0.5);
      double half = Math.toRadians(step) * 0.5;
      // Near its edges a picture shows less above and below: only the part that all have.
      int oh = (int)(h * Math.cos(half * 1.2));
      int part = (int)Math.round(focal * 2.0 * half);
      BufferedImage out = new BufferedImage(part * shots.length, oh, BufferedImage.TYPE_INT_RGB);
      int seam = Math.max(2, part / 14);
      for (int x = 0; x < out.getWidth(); x++) {
         int k = Math.min(shots.length - 1, x / part);
         int in = x - k * part;
         column(out, shots[k], x, (in + 0.5 - part * 0.5) / focal, focal, w, h, 1.0F);
         // Over the seam one picture fades into the next.
         if (in < seam && k > 0) {
            column(out, shots[k - 1], x, (in + 0.5 + part * 0.5) / focal, focal, w, h, 0.5F * (1.0F - (in + 0.5F) / seam));
         } else if (in >= part - seam && k < shots.length - 1) {
            column(out, shots[k + 1], x, (in + 0.5 - part * 1.5) / focal, focal, w, h, 0.5F * (1.0F - (part - in - 0.5F) / seam));
         }
      }

      return out;
   }

   private static void column(BufferedImage out, BufferedImage shot, int x, double angle, double focal, int w, int h, float share) {
      double sx = w * 0.5 + Math.tan(angle) * focal - 0.5;
      double stretch = 1.0 / Math.cos(angle);
      int oh = out.getHeight();
      if (sx < 0.0 || sx > w - 1.001) {
         return;
      }

      int ix = (int)sx;
      float fx = (float)(sx - ix);
      for (int y = 0; y < oh; y++) {
         double sy = h * 0.5 + (y + 0.5 - oh * 0.5) * stretch - 0.5;
         sy = Math.max(0.0, Math.min(h - 1.001, sy));
         int iy = (int)sy;
         float fy = (float)(sy - iy);
         int c = mix(mix(shot.getRGB(ix, iy), shot.getRGB(ix + 1, iy), fx), mix(shot.getRGB(ix, iy + 1), shot.getRGB(ix + 1, iy + 1), fx), fy);
         out.setRGB(x, y, share >= 1.0F ? c : mix(out.getRGB(x, y), c, share));
      }
   }

   private static int mix(int a, int b, float t) {
      int r = Math.round((a >> 16 & 255) * (1.0F - t) + (b >> 16 & 255) * t);
      int g = Math.round((a >> 8 & 255) * (1.0F - t) + (b >> 8 & 255) * t);
      int c = Math.round((a & 255) * (1.0F - t) + (b & 255) * t);
      return r << 16 | g << 8 | c;
   }
}
