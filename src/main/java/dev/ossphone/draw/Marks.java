package dev.ossphone.draw;

import dev.ossphone.os.Icons.Glyph;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;

/** The signs of the tools, in a square from -50 to 50. */
final class Marks {
   private interface Drawn {
      void on(Graphics2D g);
   }

   private Marks() {
   }

   private static Glyph of(Drawn d) {
      return (g, cx, cy, size, c) -> {
         AffineTransform was = g.getTransform();
         g.translate(cx, cy);
         g.scale(size / 100.0, size / 100.0);
         g.setColor(c);
         pen(g, 9.0F);
         d.on(g);
         g.setTransform(was);
      };
   }

   private static void pen(Graphics2D g, float w) {
      g.setStroke(new BasicStroke(w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
   }

   private static void line(Graphics2D g, double... xy) {
      g.draw(way(false, xy));
   }

   private static Path2D way(boolean closed, double... xy) {
      Path2D p = new Path2D.Double();
      p.moveTo(xy[0], xy[1]);
      for (int i = 2; i < xy.length; i += 2) {
         p.lineTo(xy[i], xy[i + 1]);
      }

      if (closed) {
         p.closePath();
      }

      return p;
   }

   private static Shape turned(Shape s, double degrees) {
      return AffineTransform.getRotateInstance(Math.toRadians(degrees)).createTransformedShape(s);
   }

   private static Glyph bent(boolean back) {
      return of(g -> {
         int s = back ? 1 : -1;
         Path2D p = new Path2D.Double();
         p.moveTo(-38 * s, -10);
         p.lineTo(12 * s, -10);
         p.curveTo(50 * s, -10, 50 * s, 36, 12 * s, 36);
         p.lineTo(-14 * s, 36);
         g.draw(p);
         line(g, -18 * s, -32, -40 * s, -10, -18 * s, 12);
      });
   }

   static final Glyph UNDO = bent(true);
   static final Glyph REDO = bent(false);
   static final Glyph BRUSH = of(g -> {
      g.draw(turned(new RoundRectangle2D.Double(-8, -52, 16, 56, 12, 12), 45));
      Path2D p = new Path2D.Double();
      p.moveTo(-2, 2);
      p.curveTo(6, 30, -14, 46, -44, 40);
      p.curveTo(-30, 30, -38, 4, -2, 2);
      p.closePath();
      g.fill(p);
      g.draw(p);
   });
   static final Glyph ERASER = of(g -> {
      g.draw(turned(new RoundRectangle2D.Double(-36, -17, 72, 34, 12, 12), -45));
      g.draw(turned(new Line2D.Double(-8, -17, -8, 17), -45));
      line(g, 4, 44, 42, 44);
   });
   static final Glyph SMUDGE = of(g -> {
      Path2D p = new Path2D.Double();
      p.moveTo(0, -46);
      p.curveTo(20, -18, 34, 0, 34, 16);
      p.curveTo(34, 52, -34, 52, -34, 16);
      p.curveTo(-34, 0, -20, -18, 0, -46);
      p.closePath();
      g.draw(p);
      g.draw(new Arc2D.Double(-18, -2, 36, 36, 200, 70, Arc2D.OPEN));
   });
   static final Glyph LIQUIFY = of(g -> {
      for (int i = -1; i <= 1; i++) {
         Path2D p = new Path2D.Double();
         p.moveTo(-42, i * 26);
         p.curveTo(-20, i * 26 - 26, 0, i * 26 + 26, 42, i * 26 - 6);
         g.draw(p);
      }
   });
   static final Glyph SHAPES = of(g -> {
      g.draw(new RoundRectangle2D.Double(-42, -10, 50, 50, 8, 8));
      g.draw(new Ellipse2D.Double(-10, -42, 52, 52));
   });
   static final Glyph FILL = of(g -> {
      g.draw(turned(way(true, -28, -22, 28, -22, 28, 30, -28, 30), -38));
      line(g, -26, -44, 6, -12);
      Path2D p = new Path2D.Double();
      p.moveTo(40, 12);
      p.curveTo(52, 32, 48, 42, 40, 42);
      p.curveTo(32, 42, 28, 32, 40, 12);
      p.closePath();
      g.fill(p);
   });
   static final Glyph GRADIENT = of(g -> {
      g.draw(new RoundRectangle2D.Double(-40, -40, 80, 80, 20, 20));
      Color c = g.getColor();
      for (int i = 0; i < 6; i++) {
         g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), c.getAlpha() * (6 - i) / 7));
         g.fill(new Rectangle2D.Double(-36 + i * 12, -36, 12.4, 72));
      }

      g.setColor(c);
   });
   static final Glyph PICK = of(g -> {
      g.draw(turned(new RoundRectangle2D.Double(-9, -12, 18, 54, 14, 14), 45));
      g.fill(turned(new RoundRectangle2D.Double(-18, -24, 36, 14, 8, 8), 45));
      g.fill(turned(new RoundRectangle2D.Double(-11, -52, 22, 32, 20, 20), 45));
   });
   static final Glyph SELECT = of(g -> {
      g.setStroke(new BasicStroke(9.0F, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 1.0F, new float[]{17.0F, 11.0F}, 8.0F));
      g.draw(new Rectangle2D.Double(-40, -40, 80, 80));
   });
   static final Glyph OVAL = of(g -> {
      g.setStroke(new BasicStroke(9.0F, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 1.0F, new float[]{17.0F, 11.0F}, 0.0F));
      g.draw(new Ellipse2D.Double(-42, -36, 84, 72));
   });
   static final Glyph LASSO = of(g -> {
      g.draw(new Ellipse2D.Double(-42, -40, 84, 54));
      Path2D p = new Path2D.Double();
      p.moveTo(-26, 8);
      p.curveTo(-40, 24, -14, 26, -20, 44);
      g.draw(p);
   });
   static final Glyph WAND = of(g -> {
      line(g, -42, 42, 6, -6);
      g.fill(AffineTransform.getTranslateInstance(20, -20).createTransformedShape(scaled(Stamps.star(4, 0.28), 28)));
      g.fill(AffineTransform.getTranslateInstance(34, 22).createTransformedShape(scaled(Stamps.star(4, 0.3), 13)));
      g.fill(AffineTransform.getTranslateInstance(-18, -32).createTransformedShape(scaled(Stamps.star(4, 0.3), 13)));
   });
   static final Glyph MOVE = of(g -> {
      line(g, -42, 0, 42, 0);
      line(g, 0, -42, 0, 42);
      line(g, -12, -32, 0, -44, 12, -32);
      line(g, -12, 32, 0, 44, 12, 32);
      line(g, -32, -12, -44, 0, -32, 12);
      line(g, 32, -12, 44, 0, 32, 12);
   });
   static final Glyph TEXT = of(g -> {
      pen(g, 11.0F);
      line(g, -34, -26, -34, -38, 34, -38, 34, -26);
      line(g, 0, -38, 0, 40);
      line(g, -14, 40, 14, 40);
   });
   static final Glyph RULER = of(g -> {
      g.draw(turned(new RoundRectangle2D.Double(-50, -18, 100, 36, 8, 8), -45));
      for (int i = -1; i <= 1; i++) {
         g.draw(turned(new Line2D.Double(i * 24, -16, i * 24, 0), -45));
      }
   });
   static final Glyph MIRROR = of(g -> {
      line(g, 0, -44, 0, 44);
      g.draw(way(true, -14, 24, -44, 24, -14, -28));
      g.fill(way(true, 14, 24, 44, 24, 14, -28));
   });
   static final Glyph FILTERS = of(g -> {
      g.draw(new Ellipse2D.Double(-22, -44, 44, 44));
      g.draw(new Ellipse2D.Double(-42, -10, 44, 44));
      g.draw(new Ellipse2D.Double(-2, -10, 44, 44));
   });
   static final Glyph EYE = of(g -> {
      Path2D p = new Path2D.Double();
      p.moveTo(-46, 0);
      p.quadTo(0, -52, 46, 0);
      p.quadTo(0, 52, -46, 0);
      p.closePath();
      g.draw(p);
      g.fill(new Ellipse2D.Double(-13, -13, 26, 26));
   });
   static final Glyph EYE_OFF = of(g -> {
      Path2D p = new Path2D.Double();
      p.moveTo(-44, -10);
      p.quadTo(0, 42, 44, -10);
      g.draw(p);
      line(g, 0, 17, 0, 32);
      line(g, -24, 10, -32, 23);
      line(g, 24, 10, 32, 23);
   });
   static final Glyph CLIP = of(g -> {
      line(g, 26, -40, -10, -40, -10, 22);
      line(g, -32, 4, -10, 28, 12, 4);
   });
   static final Glyph SWAP = of(g -> {
      line(g, -36, -16, 34, -16);
      line(g, 14, -36, 36, -16);
      line(g, 36, 16, -34, 16);
      line(g, -14, 36, -36, 16);
   });
   static final Glyph ROTATE = of(g -> {
      g.draw(new Arc2D.Double(-34, -34, 68, 68, 60, 280, Arc2D.OPEN));
      g.fill(way(true, 8, -46, 36, -30, 8, -12));
   });
   static final Glyph STEADY = of(g -> {
      Path2D p = new Path2D.Double();
      p.moveTo(-44, 24);
      p.curveTo(-20, -56, 10, 64, 44, -24);
      g.draw(p);
   });
   static final Glyph TUNE = of(g -> {
      for (int i = -1; i <= 1; i++) {
         line(g, -42, i * 28, 42, i * 28);
         g.fill(new Ellipse2D.Double((i == 0 ? 10 : -26) - 11, i * 28 - 11, 22, 22));
      }
   });
   static final Glyph MERGE = of(g -> {
      line(g, 0, -42, 0, 8);
      line(g, -20, -10, 0, 12, 20, -10);
      line(g, -40, 34, 40, 34);
   });
   static final Glyph CROP = of(g -> {
      line(g, -24, -44, -24, 24, 44, 24);
      line(g, -44, -24, 24, -24, 24, 44);
   });
   static final Glyph STICKER = of(g -> {
      g.draw(way(true, -40, -40, 40, -40, 40, 10, 10, 40, -40, 40));
      line(g, 40, 10, 10, 10, 10, 40);
   });
   static final Glyph OPEN = of(g -> line(g, -34, -16, 0, 18, 34, -16));
   static final Glyph SHUT = of(g -> line(g, -16, -34, 18, 0, -16, 34));
   static final Glyph CLOSE = of(g -> {
      line(g, -28, -28, 28, 28);
      line(g, 28, -28, -28, 28);
   });

   static final Glyph SAME = of(g -> {
      for (int i = 0; i < 4; i++) {
         Shape s = new Ellipse2D.Double(i % 2 * 46 - 40, i / 2 * 46 - 40, 34, 34);
         if (i == 0 || i == 3) {
            g.fill(s);
         } else {
            g.draw(s);
         }
      }
   });
   static final Glyph CORNERS = of(g -> {
      double[] p = {-34, 30, -24, -32, 14, -14, 38, -36, 34, 34};
      pen(g, 7.0F);
      g.draw(way(true, p));
      for (int i = 0; i < p.length; i += 2) {
         g.fill(new Ellipse2D.Double(p[i] - 10, p[i + 1] - 10, 20, 20));
      }
   });
   static final Glyph MAGNET = of(g -> {
      pen(g, 18.0F);
      Path2D p = new Path2D.Double();
      p.moveTo(-28, -32);
      p.lineTo(-28, 4);
      p.curveTo(-28, 42, 28, 42, 28, 4);
      p.lineTo(28, -32);
      g.draw(p);
   });
   static final Glyph CHOOSER = of(g -> {
      g.setStroke(new BasicStroke(8.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1.0F, new float[]{12.0F, 14.0F}, 0.0F));
      g.draw(new Ellipse2D.Double(-40, -40, 80, 80));
      pen(g, 12.0F);
      line(g, -14, 14, 14, -14);
   });
   static final Glyph GRIP = of(g -> {
      for (int i = 0; i < 6; i++) {
         g.fill(new Ellipse2D.Double(i % 2 * 30 - 24, i / 2 * 30 - 39, 18, 18));
      }
   });
   static final Glyph LARGE = of(g -> {
      for (int i = 0; i < 4; i++) {
         int a = i % 2 == 0 ? -1 : 1;
         int b = i < 2 ? -1 : 1;
         line(g, a * 16, b * 38, a * 38, b * 38, a * 38, b * 16);
      }
   });
   static final Glyph SMALL = of(g -> {
      for (int i = 0; i < 4; i++) {
         int a = i % 2 == 0 ? -1 : 1;
         int b = i < 2 ? -1 : 1;
         line(g, a * 14, b * 40, a * 14, b * 14, a * 40, b * 14);
      }
   });
   static final Glyph KEYS = of(g -> {
      pen(g, 7.0F);
      g.draw(new java.awt.geom.RoundRectangle2D.Double(-46, -28, 92, 56, 16, 16));
      for (int i = 0; i < 4; i++) {
         g.fill(new Ellipse2D.Double(i * 21 - 36, -15, 9, 9));
      }

      line(g, -18, 12, 18, 12);
   });
   static final Glyph DOCK = of(g -> {
      pen(g, 7.0F);
      g.draw(new java.awt.geom.RoundRectangle2D.Double(-44, -34, 88, 68, 14, 14));
      g.fill(new java.awt.geom.Rectangle2D.Double(10, -34, 32, 68));
   });
   static final Glyph RING = of(g -> {
      g.draw(new Ellipse2D.Double(-12, -12, 24, 24));
      for (int i = 0; i < 6; i++) {
         double a = Math.PI * i / 3.0;
         g.fill(new Ellipse2D.Double(Math.cos(a) * 36 - 9, Math.sin(a) * 36 - 9, 18, 18));
      }
   });
   static final Glyph CURVE = of(g -> {
      Path2D p = new Path2D.Double();
      p.moveTo(-36, 32);
      p.curveTo(-36, -44, 36, 44, 36, -32);
      g.draw(p);
      g.fill(new java.awt.geom.Rectangle2D.Double(-47, 21, 22, 22));
      g.fill(new java.awt.geom.Rectangle2D.Double(25, -43, 22, 22));
   });
   static final Glyph STEPS = of(g -> {
      g.draw(new Arc2D.Double(-36, -36, 72, 72, 150, -290, Arc2D.OPEN));
      line(g, -44, -34, -36, -12, -14, -18);
      line(g, 0, -18, 0, 4, 16, 12);
   });
   static final Glyph MAP = of(g -> {
      pen(g, 7.0F);
      g.draw(new java.awt.geom.Rectangle2D.Double(-42, -32, 84, 64));
      pen(g, 9.0F);
      g.draw(new java.awt.geom.Rectangle2D.Double(-22, -14, 36, 26));
   });
   static final Glyph STAR = of(g -> {
      double[] p = new double[20];
      for (int i = 0; i < 10; i++) {
         double r = i % 2 == 0 ? 44 : 19;
         double a = Math.PI * i / 5.0 - Math.PI / 2.0;
         p[i * 2] = Math.cos(a) * r;
         p[i * 2 + 1] = Math.sin(a) * r + 3;
      }

      g.fill(way(true, p));
   });
   static final Glyph BARE = of(g -> {
      pen(g, 7.0F);
      g.draw(new java.awt.geom.Rectangle2D.Double(-42, -32, 84, 64));
   });
   static final Glyph LETTER = of(g -> {
      line(g, -34, 34, -8, -34, 18, 34);
      line(g, -25, 12, 9, 12);
      line(g, 32, 34, 32, -4);
   });

   private static Shape scaled(Shape s, double k) {
      return AffineTransform.getScaleInstance(k, k).createTransformedShape(s);
   }

   static Glyph of(Figure f) {
      return of(g -> {
         java.util.List<float[]> free = java.util.List.of(new float[]{-40, 10}, new float[]{-20, -36}, new float[]{10, -14}, new float[]{40, -30}, new float[]{30, 30}, new float[]{-10, 20}, new float[]{-26, 38});
         boolean low = f == Figure.LINE || f == Figure.ARROW;
         Shape s = f.shape(-42, low ? 36 : -42, 42, low ? -36 : 42, free);
         if (f == Figure.FOCUS || f == Figure.ARROW) {
            g.fill(s);
         } else {
            pen(g, 8.0F);
            g.draw(s);
         }
      });
   }
}
