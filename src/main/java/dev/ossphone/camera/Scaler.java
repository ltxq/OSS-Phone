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
         give(to);
      }

      g.setTransform(t);
   }

   /** As one that {@link #draw} is quick with. */
   public static BufferedImage plain(BufferedImage img) {
      if (img == null || img.getType() == BufferedImage.TYPE_INT_RGB) {
         return img;
      }

      BufferedImage to = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_RGB);
      Graphics2D g = to.createGraphics();
      g.drawImage(img, 0, 0, null);
      g.dispose();
      return to;
   }

   /**
    * Draws cells as squares, {@code side} wide, over {@code w} x {@code h}. The left and upper edge are at {@code fromX} and
    * {@code fromY}, counted in cells from the same place as {@code firstX} and {@code firstY}, the numbers of the first column and row
    * there are. The edges of a square stay together when the picture is pulled, whatever its size.
    */
   public static void squares(Graphics2D g, int[] rgb, int cols, int rows, long firstX, long firstY, double fromX, double fromY, double side, int w, int h) {
      AffineTransform t = g.getTransform();
      boolean straight = t.getShearX() == 0.0 && t.getShearY() == 0.0 && t.getScaleX() > 0.0 && t.getScaleY() > 0.0;
      double k = straight ? t.getScaleX() : 1.0;
      int left = straight ? (int)Math.floor(t.getTranslateX()) : 0;
      int top = straight ? (int)Math.floor(t.getTranslateY()) : 0;
      int dw = straight ? (int)Math.ceil(t.getTranslateX() + w * k) - left : w;
      int dh = straight ? (int)Math.ceil(t.getTranslateY() + h * t.getScaleY()) - top : h;
      if (dw <= 0 || dh <= 0) {
         return;
      }

      BufferedImage to = spare(dw, dh);
      int[] b = pixels(to);
      double cell = side * k;
      long x = Math.round(fromX * cell);
      long y = Math.round(fromY * cell);
      int[] at = new int[dw];
      for (int i = 0; i < dw; i++) {
         at[i] = (int)Math.max(0L, Math.min(cols - 1, (long)Math.floor((x + i + 0.5) / cell) - firstX));
      }

      int had = -1;
      for (int j = 0; j < dh; j++) {
         int row = (int)Math.max(0L, Math.min(rows - 1, (long)Math.floor((y + j + 0.5) / cell) - firstY));
         if (row == had) {
            System.arraycopy(b, (j - 1) * dw, b, j * dw, dw);
            continue;
         }

         had = row;
         int o = j * dw;
         int from = row * cols;
         for (int i = 0; i < dw; i++) {
            b[o + i] = rgb[from + at[i]];
         }
      }

      if (straight) {
         g.setTransform(new AffineTransform());
      }

      g.drawImage(to, left, top, null);
      g.setTransform(t);
      give(to);
   }

   /** Squares drawn before, in the size they were drawn in, for as long as the pictures they are of are kept. */
   private static final java.util.Map<BufferedImage, BufferedImage> SQUARES = new java.util.WeakHashMap<>();

   /** A square picture that stays the same and is drawn again and again, while a page is scrolled. */
   public static void square(Graphics2D g, BufferedImage img, int x, int y, int side) {
      AffineTransform t = g.getTransform();
      int n = (int)Math.ceil(side * t.getScaleX());
      if (t.getShearX() != 0.0 || t.getShearY() != 0.0 || n < 1 || n > 1024 || t.getScaleX() != t.getScaleY() || img.getType() != BufferedImage.TYPE_INT_RGB) {
         draw(g, img, x, y, x + side, y + side, 0, 0, img.getWidth(), img.getHeight());
         return;
      }

      BufferedImage to;
      synchronized (SQUARES) {
         to = SQUARES.get(img);
         if (to == null || to.getWidth() != n) {
            if (SQUARES.size() > 90) {
               SQUARES.clear();
            }

            to = new BufferedImage(n, n, BufferedImage.TYPE_INT_RGB);
            scale(img, 0, 0, img.getWidth(), img.getHeight(), to, false);
            SQUARES.put(img, to);
         }
      }

      g.setTransform(new AffineTransform());
      g.drawImage(to, (int)Math.round(t.getScaleX() * x + t.getTranslateX()), (int)Math.round(t.getScaleY() * y + t.getTranslateY()), null);
      g.setTransform(t);
   }

   private static void give(BufferedImage to) {
      synchronized (SPARE) {
         SPARE.addFirst(to);
         if (SPARE.size() > KEPT) {
            SPARE.removeLast();
         }
      }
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

   /** The middle of a picture, as large as {@code to}. Both without transparency. */
   public static void cover(BufferedImage from, BufferedImage to) {
      double k = Math.min(from.getWidth() / (double)to.getWidth(), from.getHeight() / (double)to.getHeight());
      int w = Math.max(1, Math.min(from.getWidth(), (int)Math.round(to.getWidth() * k)));
      int h = Math.max(1, Math.min(from.getHeight(), (int)Math.round(to.getHeight() * k)));
      scale(from, (from.getWidth() - w) / 2, (from.getHeight() - h) / 2, w, h, to, false);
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
      dev.ossphone.os.Aside.rows(h, y -> {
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
      });
   }

   /** Where in {@code of} the middle of pixel {@code i} of {@code n} lies, in 256ths. */
   private static int place(int i, int n, int of) {
      return (int)Math.max(0L, Math.min((of - 1) * 256L, ((2L * i + 1L) * of * 128L) / n - 128L));
   }
}
