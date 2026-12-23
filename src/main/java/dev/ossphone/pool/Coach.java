package dev.ossphone.pool;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;

/** Chalky, a cube of cue chalk who teaches the games. */
public final class Coach {
   private Coach() {
   }

   private static Ellipse2D disc(double x, double y, double r) {
      return new Ellipse2D.Double(x - r, y - r, r * 2, r * 2);
   }

   /**
    * @param size how wide the cube is; x, y: its middle
    * @param t seconds since it began to speak; talk: how long that takes
    */
   public static void draw(Graphics2D g, double x, double y, double size, double t, double talk, boolean glad) {
      AffineTransform at = g.getTransform();
      boolean talks = t < talk;
      double hop = glad && t < 1.1 ? Math.abs(Math.sin(t * Math.PI * 2 / 0.74)) * Math.exp(-t * 1.4) * 0.34 : talks ? Math.abs(Math.sin(t * 9.0)) * 0.035 : 0.0;
      double land = glad && t < 1.1 ? 0.1 * Math.max(0.0, 1.0 - Math.abs(Math.sin(t * Math.PI * 2 / 0.74)) * 4) * Math.exp(-t * 1.4) : 0.0;
      double k = size / 100.0;
      g.translate(x, y);
      g.scale(k, k);
      g.setColor(new Color(0, 0, 0, 70));
      g.fill(new Ellipse2D.Double(-46 + hop * 30, 46, 92 - hop * 60, 14));
      g.translate(0, -hop * 100);
      g.translate(0, 50);
      g.scale(1 + land, 1 - land);
      g.translate(0, -50);
      if (talks) {
         g.rotate(Math.sin(t * 5.0) * 0.035);
      }

      BasicStroke limb = new BasicStroke(7, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
      Color blue = new Color(0x2F78C4);
      // The arm behind, with a cue.
      double wave = glad ? -0.9 : talks ? Math.sin(t * 7.0) * 0.16 : 0.0;
      g.setStroke(new BasicStroke(5, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.setColor(new Color(0xE2BF86));
      g.draw(new Line2D.Double(70, -62, 60, 52));
      g.setColor(new Color(0x4A2A1D));
      g.draw(new Line2D.Double(63, 18, 60, 52));
      g.setStroke(limb);
      g.setColor(blue);
      g.draw(new Line2D.Double(46, 14, 64, 8));
      g.draw(new Line2D.Double(-46, 14, -46 - 20 * Math.cos(wave), 14 + 20 * Math.sin(wave) + 6));
      g.draw(new Line2D.Double(-18, 46, -18, 53));
      g.draw(new Line2D.Double(18, 46, 18, 53));
      // The cube; its top is worn hollow.
      RoundRectangle2D body = new RoundRectangle2D.Double(-46, -40, 92, 88, 24, 24);
      g.setPaint(new LinearGradientPaint(-40, -40, 40, 48, new float[]{0, 0.55F, 1}, new Color[]{new Color(0x86C5F7), new Color(0x4594DE), new Color(0x2A6BB4)}));
      g.fill(body);
      g.setColor(new Color(0x9BD2FB));
      g.fill(new Ellipse2D.Double(-43, -50, 86, 25));
      g.setColor(new Color(0x2C70B8));
      g.fill(new Ellipse2D.Double(-27, -45, 54, 14));
      g.setColor(new Color(0x1F5592));
      g.fill(new Ellipse2D.Double(-22, -44, 44, 9));
      // Paper around its lower half.
      java.awt.Shape clip = g.getClip();
      g.clip(body);
      g.setColor(new Color(0x173A6A));
      g.fill(new java.awt.geom.Rectangle2D.Double(-46, 28, 92, 24));
      g.setColor(new Color(0xF2CF8D));
      g.fill(new java.awt.geom.Rectangle2D.Double(-46, 28, 92, 2.6));
      g.setClip(clip);
      // The face.
      boolean blink = !glad && (t % 2.6 > 2.45 || t > 0.02 && t < 0.1);
      for (int e = -1; e <= 1; e += 2) {
         double ex = e * 18;
         if (glad || blink) {
            g.setColor(new Color(0x10243D));
            g.setStroke(new BasicStroke(5, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(glad ? new Arc2D.Double(ex - 9, -14, 18, 18, 20, 140, Arc2D.OPEN) : new Line2D.Double(ex - 8, -6, ex + 8, -6));
         } else {
            g.setColor(Color.WHITE);
            g.fill(new Ellipse2D.Double(ex - 11, -20, 22, 26));
            g.setColor(new Color(0x10243D));
            g.fill(disc(ex + 3, -5, 6.6));
            g.setColor(Color.WHITE);
            g.fill(disc(ex + 5, -8, 2.3));
         }
      }

      g.setColor(new Color(0xF2A0B4));
      g.fill(new Ellipse2D.Double(-36, 7, 13, 7));
      g.fill(new Ellipse2D.Double(23, 7, 13, 7));
      if (talks && !glad) {
         double open = 3 + 8 * Math.abs(Math.sin(t * 13.0) * Math.cos(t * 5.3));
         g.setColor(new Color(0x5A1626));
         g.fill(new Ellipse2D.Double(-8, 16 - open / 2, 16, open));
      } else {
         Path2D m = new Path2D.Double();
         m.moveTo(-11, 11);
         m.curveTo(-7, glad ? 26 : 19, 7, glad ? 26 : 19, 11, 11);
         if (glad) {
            m.closePath();
            g.setColor(new Color(0x5A1626));
            g.fill(m);
         } else {
            g.setColor(new Color(0x10243D));
            g.setStroke(new BasicStroke(4, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(m);
         }
      }

      g.setTransform(at);
   }
}
