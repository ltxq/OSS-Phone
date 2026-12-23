package dev.ossphone.os;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.util.stream.IntStream;

/** Wood that is made up: long fibres, darker rings and pores. The grain runs from side to side. */
public final class Wood {
   private Wood() {
   }

   private static double hash(int x, int y, int seed) {
      int h = x * 374761393 + y * 668265263 + seed * 1274126177;
      h = (h ^ h >>> 13) * 1103515245;
      return ((h ^ h >>> 16) & 0xFFFF) / 65535.0;
   }

   /** Soft noise, 0 to 1. */
   private static double noise(double x, double y, int seed) {
      int xi = (int)Math.floor(x);
      int yi = (int)Math.floor(y);
      double u = x - xi;
      double v = y - yi;
      u = u * u * (3.0 - 2.0 * u);
      v = v * v * (3.0 - 2.0 * v);
      double a = hash(xi, yi, seed) * (1.0 - u) + hash(xi + 1, yi, seed) * u;
      double b = hash(xi, yi + 1, seed) * (1.0 - u) + hash(xi + 1, yi + 1, seed) * u;
      return a * (1.0 - v) + b * v;
   }

   private static int mix(Color a, Color b, double t, double light) {
      int r = (int)((a.getRed() + (b.getRed() - a.getRed()) * t) * light);
      int g = (int)((a.getGreen() + (b.getGreen() - a.getGreen()) * t) * light);
      int c = (int)((a.getBlue() + (b.getBlue() - a.getBlue()) * t) * light);
      return 0xFF000000 | Math.min(255, r) << 16 | Math.min(255, g) << 8 | Math.min(255, c);
   }

   /** @param scale pixels of the picture for one of the phone's */
   public static BufferedImage make(int w, int h, double scale, int seed, Color dark, Color light, boolean upright) {
      BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
      int[] px = new int[w * h];
      IntStream.range(0, h).parallel().forEach(j -> {
         for (int i = 0; i < w; i++) {
            double x = (upright ? j : i) / scale;
            double y = (upright ? i : j) / scale;
            double bend = noise(x * 0.012, y * 0.05, seed) * 14.0;
            double rings = 0.5 + 0.5 * Math.sin((y + bend) * 0.55 + noise(x * 0.02, y * 0.12, seed + 1) * 5.0);
            double fibre = noise(x * 0.05, y * 1.7, seed + 2);
            double pore = noise(x * 0.16, y * 2.6, seed + 3);
            double t = 0.45 * rings + 0.55 * fibre;
            px[j * w + i] = mix(dark, light, t, pore > 0.8 ? 0.86 : 0.97 + 0.05 * noise(x * 0.01, y * 0.02, seed + 4));
         }
      });
      img.setRGB(0, 0, w, h, px, 0, w);

      return img;
   }
}
