package dev.ossphone.camera;

import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.ArrayDeque;

/**
 * Draws pictures that change all the time, the camera's view and videos, in another size. Java's own way needs several
 * times as long, and was most of what the phone's screen cost while the camera was open.
 */
public final class Scaler {
   private static final int KEPT = 4;
   private static final ArrayDeque<BufferedImage> SPARE = new ArrayDeque<>();

   private Scaler() {
   }

   /** Like {@code g.drawImage} with the same numbers; the first corner of the target may be right of the second: mirrored. */
   public static void draw(Graphics2D g, BufferedImage img, int dx1, int dy1, int dx2, int dy2, int sx1, int sy1, int sx2, int sy2) {
      AffineTransform t = g.getTransform();
      boolean straight = t.getShearX() == 0.0 && t.getShearY() == 0.0 && t.getScaleY() > 0.0;
      double x1 = t.getScaleX() * dx1 + t.getTranslateX();
      double x2 = t.getScaleX() * dx2 + t.getTranslateX();
      int left = (int)Math.round(Math.min(x1, x2));
      int w = (int)Math.round(Math.max(x1, x2)) - left;
      int top = (int)Math.round(t.getScaleY() * dy1 + t.getTranslateY());
      int h = (int)Math.round(t.getScaleY() * dy2 + t.getTranslateY()) - top;
      if (!straight || img.getType() != BufferedImage.TYPE_INT_RGB || w <= 0 || h <= 0 || w > 4096 || h > 4096
         || sx1 < 0 || sy1 < 0 || sx2 <= sx1 || sy2 <= sy1 || sx2 > img.getWidth() || sy2 > img.getHeight()) {
         g.drawImage(img, dx1, dy1, dx2, dy2, sx1, sy1, sx2, sy2, null);
         return;
      }

      g.setTransform(new AffineTransform());
      if (x1 < x2 && w == img.getWidth() && h == img.getHeight() && sx1 == 0 && sy1 == 0 && sx2 == w && sy2 == h) {
         g.drawImage(img, left, top, null);
      } else {
         BufferedImage to = spare(w, h);
         scale(img, sx1, sy1, sx2 - sx1, sy2 - sy1, to, x1 > x2);
         g.drawImage(to, left, top, null);
         synchronized (SPARE) {
            SPARE.addFirst(to);
            if (SPARE.size() > KEPT) {
               SPARE.removeLast();
            }
         }
      }

      g.setTransform(t);
   }

   private static BufferedImage spare(int w, int h) {
      synchronized (SPARE) {
         for (BufferedImage b : SPARE) {
            if (b.getWidth() == w && b.getHeight() == h) {
               SPARE.remove(b);
               return b;
            }
         }
      }

      return new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
   }

   private static int[] pixels(BufferedImage img) {
      return ((DataBufferInt)img.getRaster().getDataBuffer()).getData();
   }

   /** Fills {@code to} with a part of {@code from}, each pixel mixed from the four nearest ones. Both without transparency (TYPE_INT_RGB). */
   static void scale(BufferedImage from, int sx, int sy, int sw, int sh, BufferedImage to, boolean mirrored) {
      int[] a = pixels(from);
      int[] b = pixels(to);
      int wide = from.getWidth();
      int w = to.getWidth();
      int h = to.getHeight();
      int[] at = new int[w];
      int[] part = new int[w];
      for (int x = 0; x < w; x++) {
         int p = place(x, w, sw);
         int i = mirrored ? w - 1 - x : x;
         at[i] = sx + (p >> 8);
         part[i] = p & 255;
      }

      int last = sx + sw - 1;
      for (int y = 0; y < h; y++) {
         int p = place(y, h, sh);
         int fy = p & 255;
         int up = (sy + (p >> 8)) * wide;
         int down = Math.min(sy + sh - 1, sy + (p >> 8) + 1) * wide;
         int o = y * w;
         for (int x = 0; x < w; x++) {
            int l = at[x];
            int r = l < last ? l + 1 : l;
            int fx = part[x];
            int c0 = a[up + l];
            int c1 = a[up + r];
            int c2 = a[down + l];
            int c3 = a[down + r];
            // Red and blue in one number, green in another.
            int rb0 = (c0 & 0xFF00FF) * (256 - fx) + (c1 & 0xFF00FF) * fx >>> 8 & 0xFF00FF;
            int rb1 = (c2 & 0xFF00FF) * (256 - fx) + (c3 & 0xFF00FF) * fx >>> 8 & 0xFF00FF;
            int g0 = (c0 & 0xFF00) * (256 - fx) + (c1 & 0xFF00) * fx >>> 8 & 0xFF00;
            int g1 = (c2 & 0xFF00) * (256 - fx) + (c3 & 0xFF00) * fx >>> 8 & 0xFF00;
            b[o + x] = (rb0 * (256 - fy) + rb1 * fy >>> 8 & 0xFF00FF) | (g0 * (256 - fy) + g1 * fy >>> 8 & 0xFF00);
         }
      }
   }

   /** Where in {@code of} the middle of pixel {@code i} of {@code n} lies, in 256ths. */
   private static int place(int i, int n, int of) {
      return (int)Math.max(0L, Math.min((of - 1) * 256L, ((2L * i + 1L) * of * 128L) / n - 128L));
   }
}
