package dev.ossphone.os.icons;

import static dev.ossphone.os.icons.Forms.*;

import dev.ossphone.os.Icons;
import dev.ossphone.os.PhoneOS;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.time.LocalDate;

/** Black tiles with one glowing line drawing each, all with the same pen. */
final class NeonIcons {
   private static final double PEN = 5.0;
   private final Graphics2D g;
   private final BufferedImage image;

   NeonIcons(Graphics2D g, BufferedImage image) {
      this.g = g;
      this.image = image;
   }

   void draw(String id) {
      switch (id) {
         case "weather" -> {
            Area cloud = cloud(45.0, 74.0, 58.0);
            this.light(minus(union(ring(disc(65.0, 36.0, 13.0)), rays(65.0, 36.0)), grow(cloud, 5.0)), 0xFFE066, 0xFFA62B);
            this.next(ring(cloud), 0x9FE3FF, 0x3FA0FF);
         }
         case "maps" -> this.light(union(ring(pin(50.0, 82.0, 20.0)), ring(disc(50.0, 37.0, 6.4))), 0x7CFFB2, 0x12C98A);
         case "clock" -> this.light(union(ring(disc(50.0, 50.0, 31.0)), thick(PEN, open(50.0, 31.0, 50.0, 50.0, 63.0, 57.5))), 0xFFFFFF, 0xA9B4D0);
         case "calendar" -> this.calendar();
         case "notes" -> {
            Shape pen = turn(union(box(62.0, 31.0, 11.0, 33.0, 2.5), soft(1.0, 63.0, 64.0, 72.0, 64.0, 67.5, 74.0)), 40.0, 67.5, 52.0);
            Area page = minus(union(ring(box(24.0, 21.0, 45.0, 58.0, 9.0)), thick(PEN, line(36.0, 37.0, 55.0, 37.0), line(36.0, 50.0, 49.0, 50.0))), grow(pen, 5.5));
            this.light(page, 0xFFE27A, 0xFFB020);
            this.next(ring(pen), 0xFFF3C4, 0xFFC94A);
         }
         case "calculator" -> {
            Area keys = ring(box(23.0, 19.0, 54.0, 62.0, 11.0));
            keys.add(thick(PEN, line(36.0, 34.5, 64.0, 34.5)));
            for (int i = 0; i < 5; i++) {
               keys.add(new Area(disc(36.5 + i % 3 * 13.5, 51.0 + i / 3 * 14.5, 3.7)));
            }

            this.light(keys, 0xFFC46B, 0xFF7A2F);
            this.next(disc(63.5, 65.5, 3.9), 0xFFFFFF, 0xFFFFFF);
         }
         case "brain" -> {
            this.light(union(ring(box(21.0, 52.0, 26.0, 26.0, 7.0)), ring(box(53.0, 52.0, 26.0, 26.0, 7.0)), ring(box(21.0, 20.0, 26.0, 26.0, 7.0))), 0xC9A8FF, 0x7A4DFF);
            this.next(ring(turn(box(55.0, 16.0, 26.0, 26.0, 7.0), 17.0, 68.0, 29.0)), 0xFFF0A0, 0xFFC94A);
         }
         case "atelier" -> {
            this.light(union(ring(turn(box(44.0, 12.0, 12.0, 34.0, 5.0), 42.0, 50.0, 46.0)), ring(turn(disc(50.0, 59.0, 9.0), 42.0, 50.0, 46.0))), 0xFFB0C4, 0xFF3D7A);
            this.next(thick(PEN, open(20.0, 78.0, 34.0, 70.0, 48.0, 82.0, 62.0, 73.0, 80.0, 79.0)), 0xFFF0A0, 0xFFC94A);
         }
         case "recorder" -> {
            this.light(thick(PEN, line(20.0, 44.0, 20.0, 56.0), line(32.0, 34.0, 32.0, 66.0), line(44.0, 24.0, 44.0, 76.0), line(68.0, 30.0, 68.0, 70.0), line(80.0, 43.0, 80.0, 57.0)), 0xD6DCFF, 0x8C9BFF);
            this.next(thick(PEN, line(56.0, 18.0, 56.0, 82.0)), 0xFF9A8A, 0xFF3048);
         }
         case "convert" -> {
            this.light(thick(PEN, line(20.0, 37.0, 78.0, 37.0), open(64.0, 23.0, 79.0, 37.0, 64.0, 51.0)), 0xFFE08A, 0xFF9A2F);
            this.next(thick(PEN, line(22.0, 65.0, 80.0, 65.0), open(36.0, 51.0, 21.0, 65.0, 36.0, 79.0)), 0x9CFFE3, 0x1FD6B4);
         }
         case "translate" -> {
            Area front = bubble(16.0, 20.0, 46.0, 36.0, false);
            Area back = bubble(38.0, 43.0, 46.0, 36.0, true);
            this.light(minus(union(ring(back), Forms.letterThai(67.0, 62.0, 8.0, 4.0)), grow(front, 5.0)), 0x4FB8FF, 0x2A6BFF);
            this.next(union(ring(front), Forms.letterA(39.0, 38.0, 8.5, 4.0)), 0x9CFFE3, 0x1FD6B4);
         }
         case "phone" -> this.light(ring(union(move(handset(), -1.0, 1.5))), 0x8CFF9E, 0x1FCB5B);
         case "contacts" -> this.light(union(ring(disc(50.0, 36.5, 13.5)), ring(shoulders())), 0xFFCF9E, 0xFF8A4C);
         case "messages" -> {
            Area front = bubble(36.0, 22.0, 46.0, 34.0, true);
            this.light(minus(ring(bubble(18.0, 44.0, 44.0, 30.0, false)), grow(front, 5.0)), 0x5C7BFF, 0x4A4DF0);
            this.next(union(ring(front), disc(49.0, 39.0, 3.3), disc(59.0, 39.0, 3.3), disc(69.0, 39.0, 3.3)), 0xB8C8FF, 0x7C97FF);
         }
         case "tiktok" -> {
            Shape note = move(union(ring(turn(oval(41.5, 67.0, 11.0, 8.5), -20.0, 41.5, 67.0)), thick(PEN, flag())), 0.0, 0.0);
            this.light(move(note, -2.0, -1.4), 0x25F4EE, 0x25F4EE);
            this.next(move(note, 2.0, 1.4), 0xFE2C55, 0xFE2C55);
            this.over(note, 0xFFFFFF);
         }
         case "metube" -> this.light(union(ring(box(19.0, 34.0, 62.0, 44.0, 12.0)), thick(PEN, open(39.0, 20.0, 50.0, 32.0, 61.0, 20.0)), soft(2.6, 45.0, 48.5, 45.0, 63.5, 58.5, 56.0)), 0xFF8A7A, 0xFF1F45);
         case "browser" -> this.light(union(ring(disc(50.0, 50.0, 31.0)), ring(oval(50.0, 50.0, 13.5, 31.0)), thick(PEN, line(20.0, 50.0, 80.0, 50.0))), 0x7FE0FF, 0x2F7BFF);
         case "air" -> {
            Area waves = union(disc(50.0, 50.0, 6.8));
            for (double r : new double[]{19.0, 32.0}) {
               waves.add(thick(PEN, arc(50.0, 50.0, r, -46.0, 92.0), arc(50.0, 50.0, r, 134.0, 92.0)));
            }

            this.light(waves, 0x8FF7FF, 0x17B8E8);
         }
         case "music" -> this.light(union(ring(turn(oval(33.0, 69.0, 9.5, 8.0), -16.0, 33.0, 69.0)), ring(turn(oval(65.0, 62.0, 9.5, 8.0), -16.0, 65.0, 62.0)), thick(PEN, open(42.0, 67.0, 42.0, 34.0, 74.0, 26.0, 74.0, 60.0), line(42.0, 45.0, 74.0, 37.0))), 0xFF9A76, 0xFF2E83);
         case "rush" -> {
            this.light(union(ring(union(soft(2.0, 22.0, 45.0, 78.0, 45.0, 70.0, 68.0, 30.0, 68.0))), ring(disc(38.0, 76.0, 5.0)), ring(disc(62.0, 76.0, 5.0))), 0xC9B8FF, 0x8457FF);
            this.next(minus(union(ring(turn(box(33.0, 24.0, 14.0, 14.0, 2.0), -10.0, 40.0, 31.0)), ring(turn(box(53.0, 24.0, 14.0, 14.0, 2.0), 14.0, 60.0, 31.0))), box(0.0, 39.5, 100.0, 60.0, 0.0)), 0xFFE066, 0xFFB52B);
         }
         case "chess" -> this.light(ring(dev.ossphone.chess.Pieces.knight().createTransformedArea(new java.awt.geom.AffineTransform(0.82, 0.0, 0.0, 0.82, 9.0, 8.0))), 0xFFD9A0, 0xFF8A3D);
         case "pool" -> this.light(union(ring(disc(50.0, 50.0, 28.0)), ring(disc(50.0, 44.5, 6.2)), ring(disc(50.0, 57.0, 7.4))), 0x9AD0FF, 0x2F6BFF);
         case "sports" -> {
            Shape ball = disc(66.0, 66.0, 13.0);
            Area pin = union(disc(41.0, 26.0, 8.0), soft(2.0, 36.0, 28.0, 46.0, 28.0, 52.0, 56.0, 30.0, 56.0), oval(41.0, 62.0, 13.5, 19.0));
            this.light(minus(union(ring(pin), inside(thick(PEN * 0.7F, line(20.0, 40.0, 62.0, 40.0)), pin)), disc(66.0, 66.0, 18.5)), 0xFFC07A, 0xFF5A2E);
            this.next(union(ring(ball), inside(thick(PEN * 0.6F, oval(52.5, 66.0, 8.5, 12.0)), ball)), 0xF0FF7A, 0xB8E02E);
         }
         case "niamania" -> {
            this.light(ring(box(16.0, 16.0, 68.0, 68.0, 13.0)), 0xBDEBFF, 0x58B9FF);
            this.next(GlassIcons.nia(PEN), 0xFFFFFF, 0xA6E4FF);
         }
         case "store" -> this.light(union(ring(union(soft(4.0, 27.0, 39.0, 73.0, 39.0, 76.5, 74.0, 23.5, 74.0))), thick(PEN, arc(50.0, 35.0, 11.5, 0.0, 180.0), line(50.0, 47.0, 50.0, 65.0), open(42.0, 58.0, 50.0, 66.0, 58.0, 58.0))), 0x6FDBFF, 0x2A74FF);
         case "camera" -> this.light(union(ring(union(box(18.0, 32.0, 64.0, 46.0, 11.0), soft(3.0, 39.0, 24.0, 61.0, 24.0, 66.0, 34.0, 34.0, 34.0))), ring(disc(50.0, 55.0, 12.5)), disc(71.5, 42.5, 2.8)), 0xF4F6FF, 0x9FB0D8);
         case "photos" -> {
            Shape frame = box(21.0, 24.0, 58.0, 52.0, 11.0);
            this.light(union(ring(frame), inside(thick(PEN, open(22.0, 69.0, 41.0, 49.0, 55.0, 63.0, 63.0, 55.0, 78.0, 69.0)), frame)), 0xFF9AD5, 0xB05CFF);
            this.next(disc(62.0, 40.5, 5.0), 0xFFE27A, 0xFFB93D);
         }
         default -> this.light(union(ring(gear(24.5, 8)), ring(disc(50.0, 50.0, 10.0))), 0xDDE4F5, 0x8D9ABD);
      }

      this.g.setStroke(new BasicStroke(1.6F));
      this.g.setPaint(new GradientPaint(0.0F, 0.0F, new Color(255, 255, 255, 70), 0.0F, 100.0F, new Color(255, 255, 255, 14)));
      this.g.draw(Icons.squircle(0.8F, 0.8F, 98.4F));
   }

   // ------------------------------------------------------------ pen

   private static Area ring(Shape s) {
      return thick(PEN, s);
   }

   private static Area grow(Shape s, double by) {
      return union(s, thick(by * 2.0, s));
   }

   private static Area rays(double cx, double cy) {
      Area a = new Area();
      for (int i = 0; i < 8; i++) {
         a.add(new Area(turn(thick(PEN * 0.9, line(cx, cy - 21.0, cx, cy - 23.5)), i * 45.0, cx, cy)));
      }

      return a;
   }

   private static Shape flag() {
      Path2D.Double p = new Path2D.Double();
      p.moveTo(52.5, 63.0);
      p.lineTo(52.5, 24.0);
      p.curveTo(54.0, 34.0, 70.0, 35.0, 65.0, 51.0);
      return p;
   }

   private static Shape shoulders() {
      Path2D.Double p = new Path2D.Double();
      p.moveTo(25.0, 78.0);
      p.curveTo(25.0, 64.0, 35.0, 58.5, 50.0, 58.5);
      p.curveTo(65.0, 58.5, 75.0, 64.0, 75.0, 78.0);
      p.closePath();
      return p;
   }

   private void calendar() {
      this.light(union(ring(box(20.0, 25.0, 60.0, 54.0, 11.0)), thick(PEN, line(35.0, 18.0, 35.0, 28.0), line(65.0, 18.0, 65.0, 28.0))), 0xFF9C9C, 0xFF3D5E);
      Font f = PhoneOS.FONTS.system().bold(33.0F);
      Shape number = f.createGlyphVector(this.g.getFontRenderContext(), String.valueOf(LocalDate.now().getDayOfMonth())).getOutline();
      Rectangle2D b = number.getBounds2D();
      this.next(move(number, 50.0 - b.getCenterX(), 54.5 - b.getCenterY()), 0xFFFFFF, 0xFFD5DB);
   }

   /** The tile, a little lit in the colour of the drawing, and the drawing. */
   private void light(Shape s, int from, int to) {
      this.g.setPaint(new GradientPaint(0.0F, 0.0F, new Color(0x2A2D3A), 0.0F, 100.0F, new Color(0x0A0B10)));
      this.g.fill(new Rectangle2D.Float(0.0F, 0.0F, 100.0F, 100.0F));
      this.g.setPaint(new RadialGradientPaint(new Point2D.Float(50.0F, 54.0F), 58.0F, new float[]{0.0F, 1.0F}, new Color[]{alpha(to, 62), alpha(to, 0)}));
      this.g.fill(new Rectangle2D.Float(0.0F, 0.0F, 100.0F, 100.0F));
      this.next(s, from, to);
   }

   private void next(Shape s, int from, int to) {
      Rectangle2D b = s.getBounds2D();
      GradientPaint paint = new GradientPaint((float)b.getMinX(), (float)b.getMinY(), new Color(from), (float)b.getMaxX(), (float)b.getMaxY(), new Color(to));
      BufferedImage glow = new BufferedImage(this.image.getWidth(), this.image.getHeight(), BufferedImage.TYPE_INT_ARGB);
      Graphics2D l = AppIcons.graphics(glow);
      l.setPaint(paint);
      l.fill(grow(s, 1.0));
      l.dispose();
      Blur.soften(glow, Math.max(1, (int)Math.round(glow.getWidth() * 0.028)));
      AffineTransform t = this.g.getTransform();
      this.g.setTransform(new AffineTransform());
      this.g.drawImage(glow, 0, 0, null);
      this.g.setTransform(t);
      this.g.setPaint(paint);
      this.g.fill(s);
   }

   private void over(Shape s, int rgb) {
      this.g.setColor(new Color(rgb));
      this.g.fill(s);
   }

   private static Color alpha(int rgb, int alpha) {
      return new Color(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, alpha);
   }
}
