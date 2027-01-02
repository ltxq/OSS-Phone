package dev.ossphone.draw;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.Random;

/** The little pictures of the pattern brushes, drawn in a square from -1 to 1. */
final class Stamps {
   private Stamps() {
   }

   private static Color c(int rgb, double a) {
      return new Color(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, (int)Math.round(255.0 * a));
   }

   static int light(int rgb, float by) {
      int out = 0;
      for (int s = 16; s >= 0; s -= 8) {
         float v = rgb >> s & 255;
         out |= Blend.clamp(by >= 0.0F ? v + (255.0F - v) * by : v * (1.0F + by)) << s;
      }

      return out;
   }

   static Path2D star(int points, double in) {
      Path2D p = new Path2D.Double();
      for (int i = 0; i < points * 2; i++) {
         double a = Math.PI * i / points - Math.PI / 2.0;
         double r = i % 2 == 0 ? 1.0 : in;
         if (i == 0) {
            p.moveTo(Math.cos(a) * r, Math.sin(a) * r);
         } else {
            p.lineTo(Math.cos(a) * r, Math.sin(a) * r);
         }
      }

      p.closePath();
      return p;
   }

   static Path2D heart() {
      Path2D p = new Path2D.Double();
      p.moveTo(0.0, 0.95);
      p.curveTo(-0.5, 0.5, -1.0, 0.15, -1.0, -0.32);
      p.curveTo(-1.0, -0.72, -0.72, -0.9, -0.5, -0.9);
      p.curveTo(-0.25, -0.9, -0.08, -0.74, 0.0, -0.52);
      p.curveTo(0.08, -0.74, 0.25, -0.9, 0.5, -0.9);
      p.curveTo(0.72, -0.9, 1.0, -0.72, 1.0, -0.32);
      p.curveTo(1.0, 0.15, 0.5, 0.5, 0.0, 0.95);
      p.closePath();
      return p;
   }

   private static Path2D leaf(double wide) {
      Path2D p = new Path2D.Double();
      p.moveTo(-0.95, 0.0);
      p.curveTo(-0.4, -wide, 0.4, -wide, 0.95, 0.0);
      p.curveTo(0.4, wide, -0.4, wide, -0.95, 0.0);
      p.closePath();
      return p;
   }

   private static BasicStroke pen(double w) {
      return new BasicStroke((float)w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
   }

   private static void soft(Graphics2D g, double x, double y, double r, int rgb, double a) {
      g.setPaint(new RadialGradientPaint(new java.awt.geom.Point2D.Double(x, y), (float)r, new float[]{0.0F, 0.45F, 1.0F}, new Color[]{c(rgb, a), c(rgb, a * 0.55), c(rgb, 0.0)}));
      g.fill(new Ellipse2D.Double(x - r, y - r, r * 2.0, r * 2.0));
   }

   static void draw(Graphics2D g, String what, int rgb, Random r, int n) {
      g.setColor(c(rgb, 1.0));
      switch (what) {
         case "star" -> g.fill(star(5, 0.46));
         case "heart" -> g.fill(heart());
         case "dot" -> g.fill(new Ellipse2D.Double(-0.9, -0.9, 1.8, 1.8));
         case "spark" -> {
            soft(g, 0.0, 0.0, 0.6, rgb, 0.7);
            g.setColor(c(light(rgb, 0.6F), 1.0));
            g.fill(star(4, 0.1));
         }
         case "bokeh" -> {
            g.setColor(c(rgb, 0.35));
            g.fill(new Ellipse2D.Double(-0.9, -0.9, 1.8, 1.8));
            g.setColor(c(light(rgb, 0.4F), 0.7));
            g.setStroke(pen(0.06));
            g.draw(new Ellipse2D.Double(-0.88, -0.88, 1.76, 1.76));
         }
         case "bubble" -> {
            g.setColor(c(rgb, 0.14));
            g.fill(new Ellipse2D.Double(-0.9, -0.9, 1.8, 1.8));
            g.setColor(c(rgb, 0.9));
            g.setStroke(pen(0.08));
            g.draw(new Ellipse2D.Double(-0.88, -0.88, 1.76, 1.76));
            g.setColor(c(0xFFFFFF, 0.9));
            g.setStroke(pen(0.13));
            g.draw(new java.awt.geom.Arc2D.Double(-0.62, -0.62, 1.24, 1.24, 110.0, 50.0, java.awt.geom.Arc2D.OPEN));
         }
         case "paper" -> g.fill(new Rectangle2D.Double(-0.85, -0.42, 1.7, 0.84));
         case "note" -> {
            g.fill(AffineTransform.getRotateInstance(-0.35, -0.3, 0.62).createTransformedShape(new Ellipse2D.Double(-0.68, 0.36, 0.76, 0.54)));
            g.setStroke(pen(0.14));
            g.draw(new Line2D.Double(0.0, 0.56, 0.0, -0.85));
            Path2D p = new Path2D.Double();
            p.moveTo(0.0, -0.9);
            p.curveTo(0.15, -0.4, 0.75, -0.4, 0.5, 0.2);
            p.curveTo(0.55, -0.15, 0.2, -0.25, 0.0, -0.35);
            p.closePath();
            g.fill(p);
         }
         case "block" -> {
            int[][] sides = {{0, -96, 86, -48, 0, 0, -86, -48}, {-86, -48, 0, 0, 0, 96, -86, 48}, {86, -48, 0, 0, 0, 96, 86, 48}};
            float[] by = {0.25F, -0.12F, -0.35F};
            for (int i = 0; i < 3; i++) {
               Path2D p = new Path2D.Double();
               p.moveTo(sides[i][0] / 100.0, sides[i][1] / 100.0);
               for (int k = 2; k < 8; k += 2) {
                  p.lineTo(sides[i][k] / 100.0, sides[i][k + 1] / 100.0);
               }

               p.closePath();
               g.setColor(c(light(rgb, by[i]), 1.0));
               g.fill(p);
            }
         }
         case "chain" -> {
            boolean side = n % 2 == 0;
            g.setStroke(pen(0.24));
            g.setColor(c(light(rgb, -0.35F), 1.0));
            g.draw(side ? new RoundRectangle2D.Double(-0.84, -0.46, 1.68, 0.92, 0.9, 0.9) : new Line2D.Double(-0.8, 0.0, 0.8, 0.0));
            g.setStroke(pen(0.1));
            g.setColor(c(light(rgb, 0.3F), 1.0));
            g.draw(side ? new RoundRectangle2D.Double(-0.84, -0.46, 1.68, 0.92, 0.9, 0.9) : new Line2D.Double(-0.8, -0.03, 0.8, -0.03));
         }
         case "rope" -> {
            g.setStroke(pen(0.62));
            g.setColor(c(light(rgb, -0.45F), 1.0));
            Path2D p = new Path2D.Double();
            p.moveTo(-0.45, 0.6);
            p.quadTo(0.0, 0.0, 0.45, -0.6);
            g.draw(p);
            g.setStroke(pen(0.42));
            g.setColor(c(rgb, 1.0));
            g.draw(p);
         }
         case "stitch" -> g.fill(new RoundRectangle2D.Double(-0.95, -0.2, 1.9, 0.4, 0.4, 0.4));
         case "lace" -> {
            g.setStroke(pen(0.1));
            g.draw(new java.awt.geom.Arc2D.Double(-0.9, -0.9, 1.8, 1.8, 180.0, 180.0, java.awt.geom.Arc2D.OPEN));
            g.draw(new java.awt.geom.Arc2D.Double(-0.55, -0.55, 1.1, 1.1, 180.0, 180.0, java.awt.geom.Arc2D.OPEN));
            g.draw(new Line2D.Double(-0.95, 0.0, 0.95, 0.0));
            for (int i = 0; i < 5; i++) {
               double a = Math.PI * (i + 0.5) / 5.0;
               g.fill(new Ellipse2D.Double(Math.cos(a) * 0.73 - 0.08, Math.sin(a) * 0.73 - 0.08, 0.16, 0.16));
            }
         }
         case "paw" -> {
            double y = n % 2 == 0 ? -0.35 : 0.35;
            g.fill(new Ellipse2D.Double(-0.45, y - 0.28, 0.5, 0.56));
            for (int i = 0; i < 3; i++) {
               g.fill(new Ellipse2D.Double(0.06 + (i == 1 ? 0.1 : 0.0), y - 0.36 + i * 0.25, 0.24, 0.2));
            }
         }
         case "grass" -> {
            Path2D p = new Path2D.Double();
            double lean = (r.nextDouble() - 0.5) * 1.2;
            p.moveTo(-0.1, 0.95);
            p.quadTo(-0.05 + lean * 0.2, 0.0, lean, -0.95);
            p.quadTo(0.1 + lean * 0.3, 0.1, 0.1, 0.95);
            p.closePath();
            g.fill(p);
         }
         case "leaf" -> {
            g.fill(leaf(0.62));
            g.setColor(c(light(rgb, -0.3F), 1.0));
            g.setStroke(pen(0.05));
            g.draw(new Line2D.Double(-0.95, 0.0, 0.7, 0.0));
            for (int i = 0; i < 3; i++) {
               g.draw(new Line2D.Double(-0.5 + i * 0.38, 0.0, -0.22 + i * 0.38, -0.24));
               g.draw(new Line2D.Double(-0.5 + i * 0.38, 0.0, -0.22 + i * 0.38, 0.24));
            }
         }
         case "petal" -> {
            g.fill(leaf(0.75));
            g.setColor(c(light(rgb, 0.45F), 0.6));
            g.fill(AffineTransform.getScaleInstance(0.55, 0.5).createTransformedShape(leaf(0.7)));
         }
         case "flower" -> {
            for (int i = 0; i < 5; i++) {
               AffineTransform t = AffineTransform.getRotateInstance(Math.PI * 2.0 * i / 5.0);
               t.translate(0.5, 0.0);
               t.scale(0.48, 0.48);
               g.fill(t.createTransformedShape(leaf(1.0)));
            }

            g.setColor(c(0xFFD54A, 1.0));
            g.fill(new Ellipse2D.Double(-0.22, -0.22, 0.44, 0.44));
         }
         case "snow" -> {
            g.setStroke(pen(0.13));
            for (int i = 0; i < 6; i++) {
               AffineTransform t = AffineTransform.getRotateInstance(Math.PI * i / 3.0);
               g.draw(t.createTransformedShape(new Line2D.Double(0.0, 0.0, 0.9, 0.0)));
               g.draw(t.createTransformedShape(new Line2D.Double(0.55, 0.0, 0.78, 0.24)));
               g.draw(t.createTransformedShape(new Line2D.Double(0.55, 0.0, 0.78, -0.24)));
            }
         }
         case "rain" -> {
            g.setColor(c(rgb, 0.7));
            g.setStroke(pen(0.06));
            g.draw(new Line2D.Double(0.18, -0.9, -0.18, 0.9));
         }
         case "puff" -> {
            soft(g, -0.2, 0.1, 0.75, rgb, 0.8);
            soft(g, 0.3, -0.1, 0.6, light(rgb, 0.3F), 0.6);
         }
         case "smoke" -> {
            soft(g, -0.15, 0.1, 0.8, rgb, 0.5);
            soft(g, 0.35, -0.3, 0.5, light(rgb, -0.2F), 0.45);
         }
         case "fur" -> {
            Path2D p = new Path2D.Double();
            double lean = (r.nextDouble() - 0.5) * 0.5;
            p.moveTo(-0.9, -0.08);
            p.quadTo(0.0, lean - 0.1, 0.95, lean);
            p.quadTo(0.0, lean + 0.05, -0.9, 0.08);
            p.closePath();
            g.fill(p);
         }
         case "bolt" -> {
            Path2D p = new Path2D.Double();
            p.moveTo(-0.95, 0.0);
            double y = 0.0;
            for (int i = 1; i < 8; i++) {
               y = (r.nextDouble() - 0.5) * 0.8;
               p.lineTo(-0.95 + i * 0.24, y);
            }

            p.lineTo(0.95, 0.0);
            g.setColor(c(rgb, 0.35));
            g.setStroke(pen(0.2));
            g.draw(p);
            g.setColor(c(light(rgb, 0.75F), 1.0));
            g.setStroke(pen(0.05));
            g.draw(p);
         }
         default -> g.fill(new Ellipse2D.Double(-1.0, -1.0, 2.0, 2.0));
      }
   }
}
