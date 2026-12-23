package dev.ossphone.rush;

import java.util.stream.IntStream;

/**
 * The ground of a place, painted once from above: colours with soft edges and the light on every slope. Laid over the hills
 * by {@link Raster}, dot by dot, so that nothing of it looks like squares.
 */
public final class Land {
   public static final int GRASS = 0;
   public static final int SAND = 1;
   public static final int WATER = 2;
   public static final int PLAIN = 3;

   /** What the ground is like. */
   public interface Shape {
      double height(double x, double z);

      /** Kind << 24 | colour. */
      int paint(double x, double z);
   }

   final float x0;
   final float z0;
   final float k;
   final int[][] levels;
   final int w;
   final int h;
   public final Shape shape;

   private Land(Shape shape, double x0, double z0, double cell, int w, int h, int[] px) {
      this.shape = shape;
      this.x0 = (float)x0;
      this.z0 = (float)z0;
      this.k = (float)(1.0 / cell);
      this.w = w;
      this.h = h;
      this.levels = new int[5][];
      this.levels[0] = px;
      for (int l = 1; l < 5; l++) {
         int[] from = this.levels[l - 1];
         int fw = w >> l - 1;
         int nw = w >> l;
         int nh = h >> l;
         int[] to = new int[nw * nh];
         for (int y = 0; y < nh; y++) {
            for (int x = 0; x < nw; x++) {
               int a = from[y * 2 * fw + x * 2];
               int b = from[y * 2 * fw + x * 2 + 1];
               int c = from[(y * 2 + 1) * fw + x * 2];
               int d = from[(y * 2 + 1) * fw + x * 2 + 1];
               to[y * nw + x] = a & 0xFF000000 | (a >> 2 & 0x3F3F3F) + (b >> 2 & 0x3F3F3F) + (c >> 2 & 0x3F3F3F) + (d >> 2 & 0x3F3F3F);
            }
         }

         this.levels[l] = to;
      }
   }

   public static Land paint(Shape s, double x0, double x1, double z0, double z1, double cell) {
      int w = (int)((x1 - x0) / cell) & ~15;
      int h = (int)((z1 - z0) / cell) & ~15;
      int[] px = new int[w * h];
      IntStream.range(0, h).parallel().forEach(j -> {
         for (int i = 0; i < w; i++) {
            double x = x0 + (i + 0.5) * cell;
            double z = z0 + (j + 0.5) * cell;
            int r = 0;
            int g = 0;
            int b = 0;
            int kind = 0;
            for (int n = 0; n < 4; n++) {
               int c = s.paint(x + (n % 2 - 0.5) * cell * 0.5, z + (n / 2 - 0.5) * cell * 0.5);
               r += c >> 16 & 255;
               g += c >> 8 & 255;
               b += c & 255;
               kind = c >> 24;
            }

            double light = 1.0;
            if (kind != WATER) {
               // The sun stands to the left, a little behind.
               double e = 0.9;
               double sx = (s.height(x + e, z) - s.height(x - e, z)) / (2.0 * e);
               double sz = (s.height(x, z + e) - s.height(x, z - e)) / (2.0 * e);
               light = 1.0 + Math.max(-0.42, Math.min(0.3, (sx * 0.85 - sz * 0.55) * 1.25));
            }

            px[j * w + i] = kind << 24 | clamp(r * light / 4.0) << 16 | clamp(g * light / 4.0) << 8 | clamp(b * light / 4.0);
         }
      });
      return new Land(s, x0, z0, cell, w, h, px);
   }

   private static int clamp(double v) {
      return (int)Math.max(0.0, Math.min(255.0, v));
   }

   /** Smooth noise, -1 to 1. */
   public static double noise(double x, double z) {
      int i = (int)Math.floor(x);
      int j = (int)Math.floor(z);
      double u = x - i;
      double v = z - j;
      u = u * u * (3.0 - 2.0 * u);
      v = v * v * (3.0 - 2.0 * v);
      double a = dots(i, j) + (dots(i + 1, j) - dots(i, j)) * u;
      double b = dots(i, j + 1) + (dots(i + 1, j + 1) - dots(i, j + 1)) * u;
      return a + (b - a) * v;
   }

   private static double dots(int i, int j) {
      int n = i * 374761393 + j * 668265263;
      n = (n ^ n >>> 13) * 1274126177;
      return ((n ^ n >>> 16) & 0xFFFF) / 32767.5 - 1.0;
   }

   public static int mix(int a, int b, double t) {
      double k = Math.max(0.0, Math.min(1.0, t));
      int r = (int)((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * k);
      int g = (int)((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * k);
      int c = (int)((a & 255) + ((b & 255) - (a & 255)) * k);
      return r << 16 | g << 8 | c;
   }
}
