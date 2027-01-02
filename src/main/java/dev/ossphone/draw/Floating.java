package dev.ossphone.draw;

import dev.ossphone.os.Aside;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/** Something that was lifted off a layer, or is new, and is moved, turned and pulled before it is laid down. */
final class Floating {
   final Sheet sheet;
   final Tiles tiles;
   private static final int EMPTY = 0;
   private static final int SAME = 1;
   private static final int WITHOUT = 2;
   /** What is left of the layer under it: nothing, all that was there, or what was not chosen. */
   private final int under;
   private final byte[] chosen;
   /** The same piece of other layers, which goes wherever this one goes. */
   final List<Floating> with = new ArrayList<>();
   /** Bent: places on the picture for a net of {@link #NET} by {@link #NET} points, row by row; or null. */
   float[][] net;
   static final int NET = 4;
   private int[] src;
   private int sw;
   private int sh;
   /** Its corners on the picture, clockwise from the top left. */
   float[][] at = new float[4][2];
   private float[][] first;
   private final Area shown = new Area();
   /** It was put on a layer of its own, which goes away if it is not wanted. */
   final boolean own;
   boolean smooth = true;

   private Floating(Sheet sheet, Layer layer, int under, boolean own) {
      this.sheet = sheet;
      this.tiles = new Tiles(layer);
      this.under = under;
      this.chosen = under == WITHOUT ? sheet.chosen : null;
      this.own = own;
   }

   /** What is chosen of the layer, or all that is on it; null if there is nothing. */
   static Floating lift(Sheet s) {
      return lift(s, List.of(s.now()));
   }

   /** The same of several layers, the first of them is the one that is drawn on. */
   static Floating lift(Sheet s, List<Layer> layers) {
      Area a = new Area();
      for (Layer l : layers) {
         int[] b = l.bounds();
         if (b != null) {
            a.add(b[0], b[1], b[2], b[3]);
         }
      }

      if (s.chosen != null && !a.empty()) {
         // Only as large as what is chosen.
         Area c = new Area();
         for (int y = a.y0; y < a.y1; y++) {
            for (int x = a.x0; x < a.x1; x++) {
               if (s.chosen[y * s.w + x] != 0) {
                  for (Layer l : layers) {
                     if (l.at(x, y) != 0) {
                        c.add(x, y, x + 1, y + 1);
                        break;
                     }
                  }
               }
            }
         }

         a = c;
      }

      if (a.empty()) {
         return null;
      }

      Floating first = null;
      for (Layer l : layers) {
         Floating f = new Floating(s, l, s.chosen == null ? EMPTY : WITHOUT, false);
         f.sw = a.x1 - a.x0;
         f.sh = a.y1 - a.y0;
         f.src = new int[f.sw * f.sh];
         for (int y = 0; y < f.sh; y++) {
            for (int x = 0; x < f.sw; x++) {
               int c = l.at(a.x0 + x, a.y0 + y);
               f.src[y * f.sw + x] = s.chosen == null || c == 0 ? c : Blend.scale(c, s.chosen[(a.y0 + y) * s.w + a.x0 + x] & 255);
            }
         }

         f.place(a.x0, a.y0, a.x1, a.y1);
         f.shown.add(a.x0, a.y0, a.x1, a.y1);
         if (first == null) {
            first = f;
         } else {
            first.with.add(f);
         }
      }

      return first;
   }

   /** What was there before, on all layers it is on. */
   List<Tiles> kept() {
      List<Tiles> all = new ArrayList<>();
      all.add(this.tiles);
      this.with.forEach(f -> all.add(f.tiles));
      return all;
   }

   /** As if it had never been lifted. */
   void drop() {
      Area a = new Area();
      this.kept().forEach(t -> a.add(t.restore()));
      this.sheet.redraw(a);
   }

   /** A picture for the layer that is chosen now, which is new and empty. */
   static Floating of(Sheet s, BufferedImage img, float x0, float y0, float x1, float y1) {
      Floating f = new Floating(s, s.now(), SAME, true);
      f.picture(img);
      f.place(x0, y0, x1, y1);
      f.show();
      return f;
   }

   /** What is alone on a layer, from the picture it was made of: a text that was laid down before. */
   static Floating again(Sheet s, BufferedImage img, float[][] at) {
      Floating f = new Floating(s, s.now(), EMPTY, false);
      f.picture(img);
      f.at = at;
      f.at = f.copy();
      f.first = f.copy();
      int[] b = s.now().bounds();
      if (b != null) {
         f.shown.add(b[0], b[1], b[2], b[3]);
      }

      return f;
   }

   /** Another picture in the same place: text that was changed. */
   void picture(BufferedImage img) {
      BufferedImage in = Layer.picture(img.getWidth(), img.getHeight());
      Graphics2D g = in.createGraphics();
      g.drawImage(img, 0, 0, null);
      g.dispose();
      this.sw = in.getWidth();
      this.sh = in.getHeight();
      this.src = Layer.pixels(in);
   }

   private void place(float x0, float y0, float x1, float y1) {
      this.at = new float[][]{{x0, y0}, {x1, y0}, {x1, y1}, {x0, y1}};
      this.first = this.copy();
   }

   /** How it was moved, turned and scaled from where it was; null if it was done in any other way. */
   java.awt.geom.AffineTransform way() {
      float[][] a = this.first;
      float[][] b = this.at;
      if (this.net != null || a == null || Math.abs(b[0][0] + b[2][0] - b[1][0] - b[3][0]) + Math.abs(b[0][1] + b[2][1] - b[1][1] - b[3][1]) > 0.5F) {
         return null;
      }

      double w = a[1][0] - a[0][0];
      double h = a[3][1] - a[0][1];
      java.awt.geom.AffineTransform t = new java.awt.geom.AffineTransform((b[1][0] - b[0][0]) / w, (b[1][1] - b[0][1]) / w, (b[3][0] - b[0][0]) / h, (b[3][1] - b[0][1]) / h, b[0][0], b[0][1]);
      t.translate(-a[0][0], -a[0][1]);
      return t;
   }

   float[][] copy() {
      float[][] c = new float[4][];
      for (int i = 0; i < 4; i++) {
         c[i] = this.at[i].clone();
      }

      return c;
   }

   float midX() {
      return (this.at[0][0] + this.at[1][0] + this.at[2][0] + this.at[3][0]) * 0.25F;
   }

   float midY() {
      return (this.at[0][1] + this.at[1][1] + this.at[2][1] + this.at[3][1]) * 0.25F;
   }

   float aspect() {
      return (float)this.sw / this.sh;
   }

   void turn(double a) {
      float cx = this.midX();
      float cy = this.midY();
      for (float[] p : this.at) {
         float x = p[0] - cx;
         float y = p[1] - cy;
         p[0] = (float)(cx + x * Math.cos(a) - y * Math.sin(a));
         p[1] = (float)(cy + x * Math.sin(a) + y * Math.cos(a));
      }

      if (this.net != null) {
         for (float[] p : this.net) {
            float x = p[0] - cx;
            float y = p[1] - cy;
            p[0] = (float)(cx + x * Math.cos(a) - y * Math.sin(a));
            p[1] = (float)(cy + x * Math.sin(a) + y * Math.cos(a));
         }
      }
   }

   /** From now on it can be bent: the net lies where its corners are. */
   void bend() {
      this.net = new float[NET * NET][];
      for (int i = 0; i < this.net.length; i++) {
         float u = (i % NET) / (NET - 1.0F);
         float v = (i / NET) / (NET - 1.0F);
         float[] q = new float[2];
         for (int k = 0; k < 2; k++) {
            float top = this.at[0][k] + (this.at[1][k] - this.at[0][k]) * u;
            float low = this.at[3][k] + (this.at[2][k] - this.at[3][k]) * u;
            q[k] = top + (low - top) * v;
         }

         this.net[i] = q;
      }
   }

   /** A point of the bent piece, both from 0 to 1. */
   float[] bent(float u, float v) {
      float[][] row = new float[NET][];
      for (int i = 0; i < NET; i++) {
         row[i] = curve(this.net[i * NET], this.net[i * NET + 1], this.net[i * NET + 2], this.net[i * NET + 3], u);
      }

      return curve(row[0], row[1], row[2], row[3], v);
   }

   /** Through four points that lie a third apart, smooth in between. */
   private static float[] curve(float[] a, float[] b, float[] c, float[] d, float t) {
      float s = t * 3.0F;
      int i = Math.min(2, (int)s);
      float f = s - i;
      float[] out = new float[2];
      for (int k = 0; k < 2; k++) {
         float p0 = i == 0 ? 2.0F * a[k] - b[k] : i == 1 ? a[k] : b[k];
         float p1 = i == 0 ? a[k] : i == 1 ? b[k] : c[k];
         float p2 = i == 0 ? b[k] : i == 1 ? c[k] : d[k];
         float p3 = i == 0 ? c[k] : i == 1 ? d[k] : 2.0F * d[k] - c[k];
         out[k] = 0.5F * (2.0F * p1 + (p2 - p0) * f + (2.0F * p0 - 5.0F * p1 + 4.0F * p2 - p3) * f * f + (3.0F * p1 - p0 - 3.0F * p2 + p3) * f * f * f);
      }

      return out;
   }

   void flip(boolean sides) {
      float[][] c = this.copy();
      int[] order = sides ? new int[]{1, 0, 3, 2} : new int[]{3, 2, 1, 0};
      for (int i = 0; i < 4; i++) {
         this.at[i] = c[order[i]];
      }

      if (this.net != null) {
         float[][] n = this.net.clone();
         for (int i = 0; i < n.length; i++) {
            int x = i % NET;
            int y = i / NET;
            this.net[i] = n[sides ? y * NET + NET - 1 - x : (NET - 1 - y) * NET + x];
         }
      }
   }

   void reset() {
      this.at = new float[4][];
      for (int i = 0; i < 4; i++) {
         this.at[i] = this.first[i].clone();
      }

      if (this.net != null) {
         this.bend();
      }
   }

   /** The point is inside. */
   boolean holds(float x, float y) {
      boolean in = false;
      for (int i = 0, k = 3; i < 4; k = i++) {
         float[] a = this.at[i];
         float[] b = this.at[k];
         if (a[1] > y != b[1] > y && x < (b[0] - a[0]) * (y - a[1]) / (b[1] - a[1]) + a[0]) {
            in = !in;
         }
      }

      return in;
   }

   /** From places on the picture to places in what floats: three rows of a matrix. */
   private static double[] back(float[][] q, double w, double h) {
      double x0 = q[0][0];
      double y0 = q[0][1];
      double dx1 = q[1][0] - q[2][0];
      double dx2 = q[3][0] - q[2][0];
      double sx = x0 - q[1][0] + q[2][0] - q[3][0];
      double dy1 = q[1][1] - q[2][1];
      double dy2 = q[3][1] - q[2][1];
      double sy = y0 - q[1][1] + q[2][1] - q[3][1];
      double det = dx1 * dy2 - dx2 * dy1;
      if (Math.abs(det) < 1.0E-6) {
         return null;
      }

      double g = (sx * dy2 - dx2 * sy) / det;
      double k = (dx1 * sy - sx * dy1) / det;
      double a = q[1][0] - x0 + g * q[1][0];
      double b = q[3][0] - x0 + k * q[3][0];
      double d = q[1][1] - y0 + g * q[1][1];
      double e = q[3][1] - y0 + k * q[3][1];
      // Turned round.
      double[] m = {e - y0 * k, x0 * k - b, b * y0 - x0 * e, y0 * g - d, a - x0 * g, x0 * d - a * y0, d * k - e * g, b * g - a * k, a * e - b * d};
      for (int i = 0; i < 3; i++) {
         m[i] *= w;
         m[i + 3] *= h;
      }

      return m;
   }

   /** Draws it where it is now. */
   void show() {
      Area a = this.put();
      for (Floating f : this.with) {
         f.at = this.at;
         f.net = this.net;
         f.smooth = this.smooth;
         a.add(f.put());
      }

      this.sheet.redraw(a);
   }

   private Area put() {
      Area a = new Area();
      float x0 = Float.MAX_VALUE;
      float y0 = Float.MAX_VALUE;
      float x1 = -Float.MAX_VALUE;
      float y1 = -Float.MAX_VALUE;
      float[][] rim = this.net == null ? this.at : this.fine(24);
      for (float[] p : rim) {
         x0 = Math.min(x0, p[0]);
         y0 = Math.min(y0, p[1]);
         x1 = Math.max(x1, p[0]);
         y1 = Math.max(y1, p[1]);
      }

      a.add((int)Math.floor(Math.max(-9.0E6F, x0)) - 1, (int)Math.floor(Math.max(-9.0E6F, y0)) - 1, (int)Math.ceil(Math.min(9.0E6F, x1)) + 1, (int)Math.ceil(Math.min(9.0E6F, y1)) + 1);
      a.in(this.sheet.w, this.sheet.h);
      Area both = this.shown.copy().add(a);
      if (both.empty()) {
         return both;
      }

      this.tiles.keep(both.x0, both.y0, both.x1, both.y1);
      int w = this.sheet.w;
      int[] px = this.tiles.layer.px();
      for (int y = both.y0; y < both.y1; y++) {
         if (this.under == EMPTY) {
            java.util.Arrays.fill(px, y * w + both.x0, y * w + both.x1, 0);
         } else {
            for (int x = both.x0; x < both.x1; x++) {
               int c = this.tiles.was(x, y);
               px[y * w + x] = c == 0 || this.under == SAME ? c : Blend.scale(c, 255 - (this.chosen[y * w + x] & 255));
            }
         }
      }

      if (this.net != null) {
         this.warp(px, rim, 24);
         this.shown.clear();
         this.shown.add(a);
         this.tiles.layer.rev++;
         return both;
      }

      int[] from = this.src;
      int fw = this.sw;
      int fh = this.sh;
      // Much smaller than it was: from a picture that is already smaller.
      double across = Math.max(Math.hypot(this.at[1][0] - this.at[0][0], this.at[1][1] - this.at[0][1]), Math.hypot(this.at[2][0] - this.at[3][0], this.at[2][1] - this.at[3][1]));
      double down = Math.max(Math.hypot(this.at[3][0] - this.at[0][0], this.at[3][1] - this.at[0][1]), Math.hypot(this.at[2][0] - this.at[1][0], this.at[2][1] - this.at[1][1]));
      while (this.smooth && fw > 3 && fh > 3 && across * 1.6 < fw && down * 1.6 < fh) {
         from = half(from, fw, fh);
         fw /= 2;
         fh /= 2;
      }

      double[] m = back(this.at, fw, fh);
      if (m != null && !a.empty()) {
         int[] f = from;
         int lw = fw;
         int lh = fh;
         boolean exact = !this.smooth || fw == this.sw && this.whole();
         Aside.rows(a.y1 - a.y0, r -> {
            int y = a.y0 + r;
            for (int x = a.x0; x < a.x1; x++) {
               double qx = x + 0.5;
               double qy = y + 0.5;
               double k = m[6] * qx + m[7] * qy + m[8];
               if (k == 0.0) {
                  continue;
               }

               double u = (m[0] * qx + m[1] * qy + m[2]) / k;
               double v = (m[3] * qx + m[4] * qy + m[5]) / k;
               if (u < -0.5 || v < -0.5 || u > lw + 0.5 || v > lh + 0.5) {
                  continue;
               }

               int c;
               if (exact) {
                  c = u < 0.0 || v < 0.0 || u >= lw || v >= lh ? 0 : f[(int)v * lw + (int)u];
               } else {
                  c = soft(f, lw, lh, u - 0.5, v - 0.5);
               }

               if (c != 0) {
                  int i = y * w + x;
                  px[i] = Blend.one(px[i], c, Blend.Mode.NORMAL, false);
               }
            }
         });
      }

      this.shown.clear();
      this.shown.add(a);
      this.tiles.layer.rev++;
      return both;
   }

   /** The bent net with many more points: {@code n + 1} across and down. */
   private float[][] fine(int n) {
      float[][] all = new float[(n + 1) * (n + 1)][];
      for (int i = 0; i < all.length; i++) {
         all[i] = this.bent((i % (n + 1)) / (float)n, (i / (n + 1)) / (float)n);
      }

      return all;
   }

   /** Little triangles, each with its part of what floats. */
   private void warp(int[] px, float[][] p, int n) {
      int w = this.sheet.w;
      int h = this.sheet.h;
      boolean[] done = new boolean[w * h];
      for (int i = 0; i < n * n; i++) {
         int x = i % n;
         int y = i / n;
         int q = y * (n + 1) + x;
         int[][] three = {{q, q + 1, q + n + 2}, {q, q + n + 2, q + n + 1}};
         for (int[] t : three) {
            float[] a = p[t[0]];
            float[] b = p[t[1]];
            float[] c = p[t[2]];
            double det = (double)(b[0] - a[0]) * (c[1] - a[1]) - (double)(c[0] - a[0]) * (b[1] - a[1]);
            if (Math.abs(det) < 1.0E-6) {
               continue;
            }

            int x0 = (int)Math.max(0.0F, (float)Math.floor(Math.min(a[0], Math.min(b[0], c[0])) - 0.5F));
            int y0 = (int)Math.max(0.0F, (float)Math.floor(Math.min(a[1], Math.min(b[1], c[1])) - 0.5F));
            int x1 = (int)Math.min(w, Math.ceil(Math.max(a[0], Math.max(b[0], c[0])) + 0.5F));
            int y1 = (int)Math.min(h, Math.ceil(Math.max(a[1], Math.max(b[1], c[1])) + 0.5F));
            for (int py = y0; py < y1; py++) {
               for (int qx = x0; qx < x1; qx++) {
                  double dx = qx + 0.5 - a[0];
                  double dy = py + 0.5 - a[1];
                  double s = (dx * (c[1] - a[1]) - (c[0] - a[0]) * dy) / det;
                  double r = ((b[0] - a[0]) * dy - dx * (b[1] - a[1])) / det;
                  int at = py * w + qx;
                  if (s < -1.0E-4 || r < -1.0E-4 || s + r > 1.0001 || done[at]) {
                     continue;
                  }

                  done[at] = true;
                  double u = (this.across(t[0], n) + (this.across(t[1], n) - this.across(t[0], n)) * s + (this.across(t[2], n) - this.across(t[0], n)) * r) * this.sw;
                  double v = (this.down(t[0], n) + (this.down(t[1], n) - this.down(t[0], n)) * s + (this.down(t[2], n) - this.down(t[0], n)) * r) * this.sh;
                  int o = this.smooth ? soft(this.src, this.sw, this.sh, u - 0.5, v - 0.5) : get(this.src, this.sw, this.sh, (int)Math.floor(u), (int)Math.floor(v));
                  if (o != 0) {
                     px[at] = Blend.one(px[at], o, Blend.Mode.NORMAL, false);
                  }
               }
            }
         }
      }
   }

   private double across(int i, int n) {
      return (double)(i % (n + 1)) / n;
   }

   private double down(int i, int n) {
      return (double)(i / (n + 1)) / n;
   }

   /** Only moved, by whole pixels: then every pixel stays as it is. */
   private boolean whole() {
      for (int i = 0; i < 4; i++) {
         float ex = i == 1 || i == 2 ? this.sw : 0.0F;
         float ey = i >= 2 ? this.sh : 0.0F;
         float dx = this.at[i][0] - ex;
         float dy = this.at[i][1] - ey;
         if (Math.abs(dx - Math.round(dx)) > 0.01F || Math.abs(dy - Math.round(dy)) > 0.01F || Math.abs(dx - this.at[0][0]) > 0.01F || Math.abs(dy - this.at[0][1]) > 0.01F) {
            return false;
         }
      }

      return true;
   }

   private static int soft(int[] f, int w, int h, double x, double y) {
      int ix = (int)Math.floor(x);
      int iy = (int)Math.floor(y);
      int kx = (int)((x - ix) * 255.0);
      int ky = (int)((y - iy) * 255.0);
      return Blend.lerp(Blend.lerp(get(f, w, h, ix, iy), get(f, w, h, ix + 1, iy), kx), Blend.lerp(get(f, w, h, ix, iy + 1), get(f, w, h, ix + 1, iy + 1), kx), ky);
   }

   private static int get(int[] f, int w, int h, int x, int y) {
      return x < 0 || y < 0 || x >= w || y >= h ? 0 : f[y * w + x];
   }

   private static int[] half(int[] f, int w, int h) {
      int nw = w / 2;
      int nh = h / 2;
      int[] out = new int[nw * nh];
      for (int y = 0; y < nh; y++) {
         for (int x = 0; x < nw; x++) {
            int a = f[y * 2 * w + x * 2];
            int b = f[y * 2 * w + x * 2 + 1];
            int c = f[(y * 2 + 1) * w + x * 2];
            int d = f[(y * 2 + 1) * w + x * 2 + 1];
            int o = 0;
            for (int s = 24; s >= 0; s -= 8) {
               o |= (a >>> s & 255) + (b >>> s & 255) + (c >>> s & 255) + (d >>> s & 255) + 2 >> 2 << s;
            }

            out[y * nw + x] = o;
         }
      }

      return out;
   }

   static void fine(Graphics2D g) {
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
      g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
   }
}
