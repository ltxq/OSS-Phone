package dev.ossphone.draw;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.PathIterator;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.util.ArrayList;
import java.util.List;

/** Shapes that are pulled open: filled, or drawn around with the brush. */
enum Figure {
   LINE("Line"), ARROW("Arrow"), BOX("Rectangle"), ROUND("Rounded"), CIRCLE("Circle"), TRIANGLE("Triangle"), DIAMOND("Diamond"), FIVE("Pentagon"), SIX("Hexagon"), STAR("Star"),
   HEART("Heart"), BUBBLE("Speech Bubble"), CLOUD("Thought Bubble"), SHOUT("Shout"), BOLT("Bolt"), MOON("Moon"), SPIRAL("Spiral"), FOCUS("Speed Lines"), FREE("Free Shape");

   final String title;

   Figure(String title) {
      this.title = title;
   }

   /** There is nothing inside to fill. */
   boolean thin() {
      return this == LINE || this == SPIRAL;
   }

   private static Path2D corners(int n, double turn) {
      Path2D p = new Path2D.Double();
      for (int i = 0; i < n; i++) {
         double a = Math.PI * 2.0 * i / n + turn;
         if (i == 0) {
            p.moveTo(Math.cos(a), Math.sin(a));
         } else {
            p.lineTo(Math.cos(a), Math.sin(a));
         }
      }

      p.closePath();
      return p;
   }

   private static Path2D lines(double... xy) {
      Path2D p = new Path2D.Double();
      p.moveTo(xy[0], xy[1]);
      for (int i = 2; i < xy.length; i += 2) {
         p.lineTo(xy[i], xy[i + 1]);
      }

      return p;
   }

   /** From the first point to the last one. @param free the way between them, for {@link #FREE} */
   Shape shape(float x0, float y0, float x1, float y1, List<float[]> free) {
      if (this == FREE) {
         Path2D p = new Path2D.Double();
         p.moveTo(free.get(0)[0], free.get(0)[1]);
         for (float[] f : free) {
            p.lineTo(f[0], f[1]);
         }

         p.closePath();
         return p;
      }

      if (this == LINE) {
         return lines(x0, y0, x1, y1);
      }

      double dx = x1 - x0;
      double dy = y1 - y0;
      if (this == ARROW) {
         double l = Math.max(1.0, Math.hypot(dx, dy));
         AffineTransform t = AffineTransform.getTranslateInstance(x0, y0);
         t.rotate(Math.atan2(dy, dx));
         double head = Math.min(l * 0.5, l * 0.18 + 24.0);
         double half = head * 0.2;
         Path2D p = lines(0.0, -half, l - head, -half, l - head, -head * 0.55, l, 0.0, l - head, head * 0.55, l - head, half, 0.0, half);
         p.closePath();
         return t.createTransformedShape(p);
      }

      AffineTransform t = AffineTransform.getTranslateInstance((x0 + x1) * 0.5, (y0 + y1) * 0.5);
      double sx = Math.max(0.5, Math.abs(dx) * 0.5);
      double sy = Math.max(0.5, Math.abs(dy) * 0.5);
      if (this == ROUND) {
         double r = Math.min(sx, sy) * 0.5;
         return new RoundRectangle2D.Double(Math.min(x0, x1), Math.min(y0, y1), sx * 2.0, sy * 2.0, r * 1.6, r * 1.6);
      }

      t.scale(sx, sy);
      Shape s;
      switch (this) {
         case BOX -> {
            Path2D p = lines(-1.0, -1.0, 1.0, -1.0, 1.0, 1.0, -1.0, 1.0);
            p.closePath();
            s = p;
         }
         case TRIANGLE -> {
            Path2D p = lines(0.0, -1.0, 1.0, 1.0, -1.0, 1.0);
            p.closePath();
            s = p;
         }
         case DIAMOND -> s = corners(4, 0.0);
         case FIVE -> s = corners(5, -Math.PI / 2.0);
         case SIX -> s = corners(6, 0.0);
         case STAR -> s = Stamps.star(5, 0.42);
         case HEART -> s = Stamps.heart();
         case BUBBLE -> {
            java.awt.geom.Area a = new java.awt.geom.Area(new Ellipse2D.Double(-1.0, -1.0, 2.0, 1.66));
            Path2D tail = lines(-0.45, 0.4, -0.62, 1.0, -0.02, 0.55);
            tail.closePath();
            a.add(new java.awt.geom.Area(tail));
            s = a;
         }
         case CLOUD -> {
            java.awt.geom.Area a = new java.awt.geom.Area(new Ellipse2D.Double(-0.7, -0.72, 1.4, 1.1));
            for (int i = 0; i < 9; i++) {
               double w = Math.PI * 2.0 * i / 9.0;
               a.add(new java.awt.geom.Area(new Ellipse2D.Double(Math.cos(w) * 0.68 - 0.31, -0.17 + Math.sin(w) * 0.52 - 0.3, 0.62, 0.6)));
            }

            a.add(new java.awt.geom.Area(new Ellipse2D.Double(-0.66, 0.62, 0.24, 0.22)));
            a.add(new java.awt.geom.Area(new Ellipse2D.Double(-0.82, 0.86, 0.14, 0.13)));
            s = a;
         }
         case SHOUT -> s = Stamps.star(14, 0.68);
         case BOLT -> {
            Path2D p = lines(0.2, -1.0, -0.75, 0.15, -0.08, 0.15, -0.3, 1.0, 0.75, -0.25, 0.08, -0.25);
            p.closePath();
            s = p;
         }
         case MOON -> {
            java.awt.geom.Area a = new java.awt.geom.Area(new Ellipse2D.Double(-1.0, -1.0, 2.0, 2.0));
            a.subtract(new java.awt.geom.Area(new Ellipse2D.Double(-0.45, -1.05, 1.8, 1.8)));
            s = a;
         }
         case SPIRAL -> {
            Path2D p = new Path2D.Double();
            for (int i = 0; i <= 200; i++) {
               double a = i * Math.PI * 8.0 / 200.0;
               double r = i / 200.0;
               if (i == 0) {
                  p.moveTo(0.0, 0.0);
               } else {
                  p.lineTo(Math.cos(a) * r, Math.sin(a) * r);
               }
            }

            s = p;
         }
         case FOCUS -> {
            // Lines that all point to the middle, as in comics.
            Path2D p = new Path2D.Double();
            java.util.Random r = new java.util.Random(11L);
            for (int i = 0; i < 90; i++) {
               double a = Math.PI * 2.0 * (i + r.nextDouble() * 0.8) / 90.0;
               double w = 0.006 + r.nextDouble() * 0.016;
               double in = 0.45 + r.nextDouble() * 0.25;
               p.moveTo(Math.cos(a) * in, Math.sin(a) * in);
               p.lineTo(Math.cos(a - w) * 1.45, Math.sin(a - w) * 1.45);
               p.lineTo(Math.cos(a + w) * 1.45, Math.sin(a + w) * 1.45);
               p.closePath();
            }

            java.awt.geom.Area a = new java.awt.geom.Area(p);
            a.intersect(new java.awt.geom.Area(new java.awt.geom.Rectangle2D.Double(-1.0, -1.0, 2.0, 2.0)));
            s = a;
         }
         default -> s = new Arc2D.Double(-1.0, -1.0, 2.0, 2.0, 0.0, 360.0, Arc2D.CHORD);
      }

      return t.createTransformedShape(s);
   }

   /** As lines a brush can follow. */
   static List<List<float[]>> trace(Shape s) {
      List<List<float[]>> all = new ArrayList<>();
      List<float[]> now = null;
      float[] c = new float[6];
      for (PathIterator it = s.getPathIterator(null, 0.3); !it.isDone(); it.next()) {
         int kind = it.currentSegment(c);
         if (kind == PathIterator.SEG_MOVETO) {
            now = new ArrayList<>();
            all.add(now);
            now.add(new float[]{c[0], c[1]});
         } else if (kind == PathIterator.SEG_LINETO && now != null) {
            now.add(new float[]{c[0], c[1]});
         } else if (kind == PathIterator.SEG_CLOSE && now != null) {
            now.add(now.get(0).clone());
         }
      }

      return all;
   }

   /** Fills a shape into what is wet. */
   static void fill(Wet to, Shape s) {
      java.awt.Rectangle r = s.getBounds();
      Area a = new Area(r.x - 1, r.y - 1, r.x + r.width + 2, r.y + r.height + 2).in(to.w, to.h);
      if (a.empty()) {
         return;
      }

      int w = a.x1 - a.x0;
      int h = a.y1 - a.y0;
      byte[] m = mask(s, a.x0, a.y0, w, h);
      for (int y = 0; y < h; y++) {
         for (int x = 0; x < w; x++) {
            int v = m[y * w + x] & 255;
            if (v != 0) {
               int i = (a.y0 + y) * to.w + a.x0 + x;
               to.a[i] = Math.max(to.a[i], v / 255.0F);
            }
         }
      }

      to.touch(a.x0, a.y0, a.x1, a.y1);
   }

   static byte[] mask(Shape s, int x, int y, int w, int h) {
      BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_BYTE_GRAY);
      Graphics2D g = img.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
      g.translate(-x, -y);
      g.setColor(java.awt.Color.WHITE);
      g.fill(s);
      g.dispose();
      return ((DataBufferByte)img.getRaster().getDataBuffer()).getData();
   }
}
