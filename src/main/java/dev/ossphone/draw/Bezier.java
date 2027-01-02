package dev.ossphone.draw;

import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.util.List;

/** A line through points that can be moved again later, each with two handles that bend it. Never changed, only replaced. */
final class Bezier {
   /** x, y, the handle before it, and the handle after it: all of them places on the picture. */
   float[][] at = new float[0][];
   boolean closed;
   boolean filled;
   String brush = "";
   float size = 8.0F;
   int opacity = 100;
   /** 0xRRGGBB */
   int color;

   Bezier copy() {
      Bezier b = new Bezier();
      b.at = new float[this.at.length][];
      for (int i = 0; i < this.at.length; i++) {
         b.at[i] = this.at[i].clone();
      }

      b.closed = this.closed;
      b.filled = this.filled;
      b.brush = this.brush;
      b.size = this.size;
      b.opacity = this.opacity;
      b.color = this.color;
      return b;
   }

   /** The same on a picture that was made larger, turned or cut. */
   Bezier put(AffineTransform t) {
      Bezier b = this.copy();
      for (float[] p : b.at) {
         t.transform(p, 0, p, 0, 3);
      }

      b.size = Math.max(0.6F, b.size * (float)Math.sqrt(Math.abs(t.getDeterminant())));
      return b;
   }

   /** What comes from a file may be anything. */
   boolean fine() {
      if (this.at == null || this.at.length < 2 || this.at.length > 2000 || this.brush == null || !(this.size > 0.0F) || this.size > 2000.0F) {
         return false;
      }

      for (float[] p : this.at) {
         if (p == null || p.length != 6) {
            return false;
         }

         for (float v : p) {
            if (!(Math.abs(v) < 1.0E6F)) {
               return false;
            }
         }
      }

      this.opacity = Math.max(1, Math.min(100, this.opacity));
      return true;
   }

   Path2D path() {
      Path2D p = new Path2D.Float();
      for (int i = 0; i < this.at.length; i++) {
         float[] q = this.at[i];
         if (i == 0) {
            p.moveTo(q[0], q[1]);
         } else {
            float[] o = this.at[i - 1];
            p.curveTo(o[4], o[5], q[2], q[3], q[0], q[1]);
         }
      }

      if (this.closed && this.at.length > 1) {
         float[] o = this.at[this.at.length - 1];
         float[] q = this.at[0];
         p.curveTo(o[4], o[5], q[2], q[3], q[0], q[1]);
         p.closePath();
      }

      return p;
   }

   /** With one more point in the middle of this part; the line stays as it was. */
   Bezier split(int part) {
      Bezier b = this.copy();
      float[] a = b.at[part];
      float[] c = b.at[(part + 1) % b.at.length];
      float[] n = new float[6];
      for (int i = 0; i < 2; i++) {
         float p0 = a[i];
         float p1 = a[4 + i];
         float p2 = c[2 + i];
         float p3 = c[i];
         float l = (p0 + p1) * 0.5F;
         float m = (p1 + p2) * 0.5F;
         float r = (p2 + p3) * 0.5F;
         a[4 + i] = l;
         c[2 + i] = r;
         n[2 + i] = (l + m) * 0.5F;
         n[4 + i] = (m + r) * 0.5F;
         n[i] = (n[2 + i] + n[4 + i]) * 0.5F;
      }

      float[][] more = new float[b.at.length + 1][];
      System.arraycopy(b.at, 0, more, 0, part + 1);
      more[part + 1] = n;
      System.arraycopy(b.at, part + 1, more, part + 2, b.at.length - part - 1);
      b.at = more;
      return b;
   }

   Bezier without(int point) {
      Bezier b = this.copy();
      float[][] less = new float[b.at.length - 1][];
      System.arraycopy(b.at, 0, less, 0, point);
      System.arraycopy(b.at, point + 1, less, point, less.length - point);
      b.at = less;
      b.closed &= less.length > 2;
      return b;
   }

   /** The place on the line next to this one: the part, and how far it is; or null if it is farther than {@code most}. */
   int[] near(float x, float y, float most) {
      int best = -1;
      double far = most;
      int parts = this.closed ? this.at.length : this.at.length - 1;
      for (int i = 0; i < parts; i++) {
         float[] a = this.at[i];
         float[] c = this.at[(i + 1) % this.at.length];
         for (int k = 1; k < 24; k++) {
            float t = k / 24.0F;
            float u = 1.0F - t;
            float px = u * u * u * a[0] + 3 * u * u * t * a[4] + 3 * u * t * t * c[2] + t * t * t * c[0];
            float py = u * u * u * a[1] + 3 * u * u * t * a[5] + 3 * u * t * t * c[3] + t * t * t * c[1];
            double d = Math.hypot(px - x, py - y);
            if (d < far) {
               far = d;
               best = i;
            }
         }
      }

      return best < 0 ? null : new int[]{best};
   }

   /** Draws it on an empty layer, and what was there before is kept. */
   static Area draw(Sheet s, Tiles tiles, Bezier b, Brush brush) {
      Layer l = s.now();
      l.rev++;
      int[] had = l.bounds();
      Area all = new Area();
      if (had != null) {
         tiles.keep(had[0], had[1], had[2], had[3]);
         int[] px = l.px();
         for (int y = had[1]; y < had[3]; y++) {
            java.util.Arrays.fill(px, y * l.w + had[0], y * l.w + had[2], 0);
         }

         all.add(had[0], had[1], had[2], had[3]);
      }

      // It is laid on what is there now, and not on what was there first.
      Tiles base = new Tiles(l);
      if (b.filled) {
         Wet wet = s.wet();
         wet.clear();
         wet.fresh.clear();
         Figure.fill(wet, b.path());
         Wet.Ink ink = new Wet.Ink();
         ink.color = b.color;
         ink.opacity = b.opacity / 100.0F;
         all.add(wet.lay(s, base, ink));
         wet.clear();
         wet.fresh.clear();
      } else {
         Stroke k = new Stroke(s, base, brush, new Guide(), b.size, b.opacity / 100.0F, b.color, false, 7L);
         for (List<float[]> line : Figure.trace(b.path())) {
            k.path(line);
         }

         all.add(k.lay());
      }

      tiles.also(base);
      l.rev++;
      return all;
   }
}
