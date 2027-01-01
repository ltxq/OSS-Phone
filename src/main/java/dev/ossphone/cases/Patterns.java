package dev.ossphone.cases;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;

/** What is printed on a case, under its stickers: one color on the case's own. The same on every phone, so nothing here is left to chance. */
public final class Patterns {
   /** What they are called, by what is written in a look. */
   public static final Map<String, String> NAMES = new LinkedHashMap<>();
   private static final double W = Art.WIDE;
   private static final double H = Art.HIGH;

   static {
      NAMES.put("stripes", "Stripes");
      NAMES.put("dots", "Dots");
      NAMES.put("checks", "Checks");
      NAMES.put("waves", "Waves");
      NAMES.put("hearts", "Hearts");
      NAMES.put("stars", "Stars");
      NAMES.put("flowers", "Flowers");
      NAMES.put("camo", "Camo");
      NAMES.put("marble", "Marble");
      NAMES.put("chips", "Chips");
      NAMES.put("fade", "Fade");
   }

   private Patterns() {
   }

   /** Over the whole back, in millimetres from its upper left corner. */
   static void draw(Graphics2D g, String id, int ink) {
      Color c = new Color(ink);
      g.setColor(c);
      switch (id) {
         case "stripes" -> {
            g.setStroke(new BasicStroke(4.2F));
            for (double x = -H; x < W; x += 12.0) {
               g.draw(new java.awt.geom.Line2D.Double(x, H, x + H, 0.0));
            }
         }
         case "dots" -> grid(11.0, 9.5, (x, y, i) -> g.fill(new Ellipse2D.Double(x - 2.5, y - 2.5, 5.0, 5.0)));
         case "checks" -> {
            double d = W / 6.0;
            for (int y = 0; y * d < H; y++) {
               for (int x = y % 2; x < 6; x += 2) {
                  g.fill(new Rectangle2D.Double(x * d, y * d, d, d));
               }
            }
         }
         case "waves" -> {
            g.setStroke(new BasicStroke(3.0F, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
            for (double y = 2.0; y < H + 6.0; y += 10.0) {
               Path2D.Double p = new Path2D.Double();
               p.moveTo(-9.0, y);
               for (double x = -9.0; x < W + 9.0; x += 18.0) {
                  p.curveTo(x + 4.5, y - 7.0, x + 4.5, y - 7.0, x + 9.0, y);
                  p.curveTo(x + 13.5, y + 7.0, x + 13.5, y + 7.0, x + 18.0, y);
               }

               g.draw(p);
            }
         }
         case "hearts" -> grid(15.0, 13.0, (x, y, i) -> g.fill(heart(x, y, 3.9)));
         case "stars" -> grid(16.0, 13.5, (x, y, i) -> g.fill(Art.star(x, y, i % 3 == 0 ? 4.9 : 3.3, i % 3 == 0 ? 2.1 : 1.4)));
         case "flowers" -> grid(18.0, 15.0, (x, y, i) -> {
            Path2D.Double p = new Path2D.Double(Path2D.WIND_EVEN_ODD);
            java.awt.geom.Area all = new java.awt.geom.Area();
            for (int k = 0; k < 5; k++) {
               double a = k * Math.PI * 0.4 - Math.PI * 0.5;
               all.add(new java.awt.geom.Area(new Ellipse2D.Double(x + Math.cos(a) * 3.1 - 2.3, y + Math.sin(a) * 3.1 - 2.3, 4.6, 4.6)));
            }

            p.append(all, false);
            p.append(new Ellipse2D.Double(x - 1.5, y - 1.5, 3.0, 3.0), false);
            g.fill(p);
         });
         case "camo" -> {
            Random r = new Random(7L);
            for (int k = 0; k < 3; k++) {
               g.setColor(k == 0 ? c : shade(c, k == 1 ? 0.62 : 1.38));
               for (int i = 0; i < 13; i++) {
                  g.fill(blob(r, r.nextDouble() * W, (i + r.nextDouble()) * H / 13.0, 7.0 + r.nextDouble() * 6.0));
               }
            }
         }
         case "marble" -> {
            Random r = new Random(21L);
            for (int i = 0; i < 9; i++) {
               vein(g, r, c, -6.0, -30.0 + i * 24.0, r.nextDouble() * 0.5 + 0.35, i % 3 == 0 ? 1.9 : 0.8, 1);
            }
         }
         case "chips" -> {
            Random r = new Random(4L);
            int i = 0;
            for (double y = 4.0; y < H; y += 9.5) {
               for (double x = 4.0; x < W; x += 9.5) {
                  Path2D.Double p = new Path2D.Double();
                  double cx = x + r.nextDouble() * 5.0 - 2.5;
                  double cy = y + r.nextDouble() * 5.0 - 2.5;
                  double turn = r.nextDouble() * 6.0;
                  double size = 1.3 + r.nextDouble() * 2.4;
                  for (int k = 0; k < 5; k++) {
                     double a = turn + k * Math.PI * 0.4;
                     double d = size * (0.65 + r.nextDouble() * 0.6);
                     if (k == 0) {
                        p.moveTo(cx + Math.cos(a) * d, cy + Math.sin(a) * d);
                     } else {
                        p.lineTo(cx + Math.cos(a) * d, cy + Math.sin(a) * d);
                     }
                  }

                  p.closePath();
                  g.setColor(switch (i++ % 3) {
                     case 0 -> c;
                     case 1 -> shade(c, 0.66);
                     default -> shade(c, 1.4);
                  });
                  g.fill(p);
               }
            }
         }
         case "fade" -> {
            g.setPaint(new GradientPaint(0.0F, (float)(H * 0.12), new Color(ink & 0xFFFFFF, true), 0.0F, (float)(H * 0.95), c));
            g.fill(new Rectangle2D.Double(0.0, 0.0, W, H));
         }
         default -> {
         }
      }
   }

   private interface At {
      void at(double x, double y, int i);
   }

   /** Every other row half a step aside; from the middle, so that both edges look alike. */
   private static void grid(double dx, double dy, At then) {
      int i = 0;
      int row = 0;
      for (double y = H * 0.5 - Math.ceil(H * 0.5 / dy) * dy; y < H + dy; y += dy, row++) {
         for (double x = W * 0.5 - Math.ceil(W * 0.5 / dx) * dx - (row % 2) * dx * 0.5; x < W + dx; x += dx) {
            then.at(x, y, i++);
         }
      }
   }

   static Path2D heart(double x, double y, double r) {
      Path2D.Double p = new Path2D.Double();
      p.moveTo(x, y + r);
      p.curveTo(x - r * 1.9, y - r * 0.25, x - r * 0.9, y - r * 1.45, x, y - r * 0.45);
      p.curveTo(x + r * 0.9, y - r * 1.45, x + r * 1.9, y - r * 0.25, x, y + r);
      p.closePath();
      return p;
   }

   /** A soft patch without corners. */
   private static Path2D blob(Random r, double x, double y, double size) {
      int n = 8;
      double[][] at = new double[n][2];
      for (int i = 0; i < n; i++) {
         double a = i * Math.PI * 2.0 / n;
         double d = size * (0.5 + r.nextDouble() * 0.75);
         at[i][0] = x + Math.cos(a) * d * 1.35;
         at[i][1] = y + Math.sin(a) * d * 0.8;
      }

      Path2D.Double p = new Path2D.Double();
      p.moveTo((at[n - 1][0] + at[0][0]) * 0.5, (at[n - 1][1] + at[0][1]) * 0.5);
      for (int i = 0; i < n; i++) {
         double[] q = at[(i + 1) % n];
         p.quadTo(at[i][0], at[i][1], (at[i][0] + q[0]) * 0.5, (at[i][1] + q[1]) * 0.5);
      }

      p.closePath();
      return p;
   }

   private static void vein(Graphics2D g, Random r, Color c, double x, double y, double way, double wide, int deep) {
      while (x < W + 6.0 && y < H + 20.0 && wide > 0.16) {
         double a = way + (r.nextDouble() - 0.5) * 1.3;
         double l = 4.0 + r.nextDouble() * 7.0;
         double nx = x + Math.cos(a) * l;
         double ny = y + Math.sin(a) * l;
         g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), deep > 0 ? 215 : 140));
         g.setStroke(new BasicStroke((float)(wide * (0.7 + r.nextDouble() * 0.6)), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
         g.draw(new java.awt.geom.Line2D.Double(x, y, nx, ny));
         if (deep > 0 && r.nextInt(5) == 0) {
            vein(g, r, c, nx, ny, way + (r.nextBoolean() ? 0.9 : -0.9), wide * 0.5, deep - 1);
         }

         x = nx;
         y = ny;
         wide *= deep > 0 ? 0.985 : 0.86;
      }
   }

   private static Color shade(Color c, double by) {
      if (by <= 1.0) {
         return new Color((int)(c.getRed() * by), (int)(c.getGreen() * by), (int)(c.getBlue() * by));
      }

      double k = by - 1.0;
      return new Color((int)(c.getRed() + (255 - c.getRed()) * k), (int)(c.getGreen() + (255 - c.getGreen()) * k), (int)(c.getBlue() + (255 - c.getBlue()) * k));
   }
}
