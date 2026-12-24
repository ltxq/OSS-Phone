package dev.ossphone.maps;

import dev.ossphone.os.Ui;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;

/** Colors and signs a pin can have. */
public final class PinLook {
   public static final Color[] COLORS = {
      new Color(234, 67, 53), new Color(255, 149, 0), new Color(230, 180, 0), new Color(46, 170, 84), new Color(0, 160, 175), new Color(0, 122, 255), new Color(160, 80, 220), new Color(110, 84, 66)
   };
   /** Kept by name, so that new ones can come between. */
   public static final String[] SIGNS = {"dot", "home", "star", "heart", "chest", "pick", "tree", "portal", "skull", "flag"};

   private PinLook() {
   }

   public static Color color(Places.Place p) {
      return COLORS[Math.floorMod(p.color, COLORS.length)];
   }

   /** A pin whose tip is at that point. */
   public static void pin(Graphics2D g, Places.Place p, float x, float tip, float size) {
      Path2D.Float s = new Path2D.Float();
      float r = size * 0.38F;
      float cy = tip - size + r;
      s.moveTo(x, tip);
      s.curveTo(x - size * 0.12F, tip - size * 0.24F, x - r, cy + r * 0.8F, x - r, cy);
      s.curveTo(x - r, cy - r * 1.33F, x + r, cy - r * 1.33F, x + r, cy);
      s.curveTo(x + r, cy + r * 0.8F, x + size * 0.12F, tip - size * 0.24F, x, tip);
      s.closePath();
      g.setColor(new Color(0, 0, 0, 60));
      g.setStroke(new BasicStroke(size * 0.06F));
      g.draw(s);
      g.setColor(color(p));
      g.fill(s);
      sign(g, p.sign, x, cy, size * 0.46F, Color.WHITE, color(p));
   }

   /** {@code hole}: what is seen through the openings of the sign. */
   public static void sign(Graphics2D g, String name, float cx, float cy, float size, Color c, Color hole) {
      java.awt.geom.AffineTransform old = g.getTransform();
      g.translate(cx, cy);
      g.scale(size / 20.0, size / 20.0);
      g.setColor(c);
      switch (name == null ? "dot" : name) {
         case "home" -> {
            g.fill(shape(-10, -1, 0, -10, 10, -1, 7, -1, 7, 9, -7, 9, -7, -1));
            g.setColor(hole);
            g.fill(new Rectangle2D.Float(-2.5F, 2.0F, 5.0F, 7.0F));
         }
         case "star" -> {
            Path2D.Float p = new Path2D.Float();
            for (int i = 0; i < 10; i++) {
               double a = Math.PI * i / 5.0 - Math.PI / 2.0;
               double k = i % 2 == 0 ? 11.0 : 4.8;
               if (i == 0) {
                  p.moveTo(Math.cos(a) * k, Math.sin(a) * k + 0.8);
               } else {
                  p.lineTo(Math.cos(a) * k, Math.sin(a) * k + 0.8);
               }
            }

            p.closePath();
            g.fill(p);
         }
         case "heart" -> {
            Path2D.Float p = new Path2D.Float();
            p.moveTo(0.0F, 9.5F);
            p.curveTo(-14.0F, 0.0F, -10.0F, -10.0F, -5.0F, -9.0F);
            p.curveTo(-2.0F, -8.6F, 0.0F, -6.0F, 0.0F, -4.5F);
            p.curveTo(0.0F, -6.0F, 2.0F, -8.6F, 5.0F, -9.0F);
            p.curveTo(10.0F, -10.0F, 14.0F, 0.0F, 0.0F, 9.5F);
            g.fill(p);
         }
         case "chest" -> {
            g.fill(Ui.round(-9.0F, -8.0F, 18.0F, 16.0F, 2.5F));
            g.setColor(hole);
            g.fill(new Rectangle2D.Float(-9.0F, -2.6F, 18.0F, 1.9F));
            g.fill(new Rectangle2D.Float(-2.6F, -4.5F, 5.2F, 6.2F));
            g.setColor(c);
            g.fill(new Rectangle2D.Float(-1.2F, -3.2F, 2.4F, 3.6F));
         }
         case "pick" -> {
            g.rotate(Math.PI / 4.0);
            g.fill(Ui.round(-1.6F, -8.0F, 3.2F, 20.0F, 1.6F));
            Path2D.Float p = new Path2D.Float();
            p.moveTo(-10.5F, -3.0F);
            p.quadTo(0.0F, -16.0F, 10.5F, -3.0F);
            p.quadTo(0.0F, -9.0F, -10.5F, -3.0F);
            p.closePath();
            g.fill(p);
         }
         case "tree" -> {
            g.fill(shape(0, -11, 6, -3, 3, -3, 9, 5, -9, 5, -3, -3, -6, -3));
            g.fill(new Rectangle2D.Float(-1.8F, 4.0F, 3.6F, 6.0F));
         }
         case "portal" -> {
            Area a = new Area(new Rectangle2D.Float(-7.5F, -10.0F, 15.0F, 20.0F));
            a.subtract(new Area(new Rectangle2D.Float(-3.8F, -6.3F, 7.6F, 12.6F)));
            g.fill(a);
         }
         case "skull" -> {
            g.fill(new Ellipse2D.Float(-9.0F, -10.0F, 18.0F, 16.0F));
            g.fill(new Rectangle2D.Float(-5.0F, 3.0F, 10.0F, 6.0F));
            g.setColor(hole);
            g.fill(new Ellipse2D.Float(-6.2F, -4.5F, 5.0F, 5.6F));
            g.fill(new Ellipse2D.Float(1.2F, -4.5F, 5.0F, 5.6F));
            g.fill(new Rectangle2D.Float(-0.7F, 5.0F, 1.4F, 4.0F));
         }
         case "flag" -> {
            g.fill(new Rectangle2D.Float(-7.0F, -10.0F, 2.4F, 20.0F));
            g.fill(shape(-4, -9, 9, -4, -4, 1));
         }
         default -> g.fill(new Ellipse2D.Float(-6.5F, -6.5F, 13.0F, 13.0F));
      }

      g.setTransform(old);
   }

   private static Path2D.Float shape(float... at) {
      Path2D.Float p = new Path2D.Float();
      p.moveTo(at[0], at[1]);
      for (int i = 2; i < at.length; i += 2) {
         p.lineTo(at[i], at[i + 1]);
      }

      p.closePath();
      return p;
   }
}
