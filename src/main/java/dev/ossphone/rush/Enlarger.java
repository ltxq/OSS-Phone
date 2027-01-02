package dev.ossphone.rush;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;

/**
 * Shows a picture of a 3D game, a page or a video as large as the screen, softly. Java's own way does it on one thread, and that took longer
 * than painting the game did. Works on its own copy, which then only has to be put down dot for dot.
 */
public final class Enlarger {
   private BufferedImage large;

   /** The same somewhere else than in the corner: a page or a video, which comes anew with every picture. */
   public void draw(Graphics2D g, BufferedImage image, int x, int y, int w, int h) {
      AffineTransform t = g.getTransform();
      g.translate(x, y);
      this.draw(g, image, w, h);
      g.setTransform(t);
   }

   /** Draws an opaque picture (TYPE_INT_RGB) over 0, 0 to w, h, as g is scaled and turned now. */
   public void draw(Graphics2D g, BufferedImage image, int w, int h) {
      AffineTransform t = g.getTransform();
      boolean upright = t.getShearX() == 0.0 && t.getShearY() == 0.0 && t.getScaleX() > 0.0 && t.getScaleY() > 0.0;
      boolean turned = t.getScaleX() == 0.0 && t.getScaleY() == 0.0;
      if (!upright && !turned || image.getType() != BufferedImage.TYPE_INT_RGB) {
         Object old = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
         g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
         g.drawImage(image, 0, 0, w, h, null);
         if (old != null) {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, old);
         }

         return;
      }

      double[] p = {0.0, 0.0, w, h};
      t.transform(p, 0, p, 0, 2);
      int x0 = (int)Math.floor(Math.min(p[0], p[2]) + 0.01);
      int y0 = (int)Math.floor(Math.min(p[1], p[3]) + 0.01);
      int dw = (int)Math.ceil(Math.max(p[0], p[2]) - 0.01) - x0;
      int dh = (int)Math.ceil(Math.max(p[1], p[3]) - 0.01) - y0;
      if (dw < 1 || dh < 1) {
         return;
      }

      if (upright && dw == image.getWidth() && dh == image.getHeight()) {
         // Dot for dot already, as a page in the whole window often is.
         g.setTransform(AffineTransform.getTranslateInstance(x0, y0));
         g.drawImage(image, 0, 0, null);
         g.setTransform(t);
         return;
      }

      if (this.large == null || this.large.getWidth() != dw || this.large.getHeight() != dh) {
         this.large = new BufferedImage(dw, dh, BufferedImage.TYPE_INT_RGB);
      }

      int[] from = ((DataBufferInt)image.getRaster().getDataBuffer()).getData();
      int[] to = ((DataBufferInt)this.large.getRaster().getDataBuffer()).getData();
      int iw = image.getWidth();
      int ih = image.getHeight();
      // Across the screen one goes along a row of the picture, or down a column of it when the phone is turned.
      int along = turned ? ih : iw;
      int down = turned ? iw : ih;
      int stepA = turned ? iw : 1;
      int stepD = turned ? 1 : iw;
      int[] a = places(dw, along, turned && t.getShearX() < 0.0);
      int[] d = places(dh, down, turned && t.getShearY() < 0.0);
      int strips = Math.min(32, dh);
      Raster.together(strips, s -> {
         int[] up = new int[dw];
         int[] low = new int[dw];
         int upAt = -1;
         int lowAt = -1;
         for (int y = dh * s / strips; y < dh * (s + 1) / strips; y++) {
            int at = d[y] >> 8;
            int part = d[y] & 255;
            int next = Math.min(down - 1, at + 1);
            if (at != upAt) {
               if (at == lowAt) {
                  int[] keep = up;
                  up = low;
                  low = keep;
                  lowAt = -1;
               } else {
                  line(from, at * stepD, stepA, along, a, up);
               }

               upAt = at;
            }

            if (next != lowAt) {
               line(from, next * stepD, stepA, along, a, low);
               lowAt = next;
            }

            int o = y * dw;
            for (int x = 0; x < dw; x++) {
               to[o + x] = mix(up[x], low[x], part);
            }
         }
      });
      g.setTransform(AffineTransform.getTranslateInstance(x0, y0));
      g.drawImage(this.large, 0, 0, null);
      g.setTransform(t);
   }

   /** For each dot of the screen where it lies in the picture, in 256ths of a dot. */
   private static int[] places(int n, int size, boolean backwards) {
      int[] out = new int[n];
      for (int i = 0; i < n; i++) {
         double at = Math.max(0.0, Math.min(size - 1.0, (i + 0.5) * size / n - 0.5));
         out[backwards ? n - 1 - i : i] = (int)(at * 256.0);
      }

      return out;
   }

   private static void line(int[] from, int start, int step, int size, int[] places, int[] to) {
      for (int x = 0; x < to.length; x++) {
         int at = places[x] >> 8;
         int o = start + at * step;
         to[x] = mix(from[o], from[at + 1 < size ? o + step : o], places[x] & 255);
      }
   }

   private static int mix(int a, int b, int part) {
      int rb = a & 0xFF00FF;
      int g = a & 0x00FF00;
      return rb + (((b & 0xFF00FF) - rb) * part >> 8) & 0xFF00FF | g + (((b & 0x00FF00) - g) * part >> 8) & 0x00FF00;
   }
}
