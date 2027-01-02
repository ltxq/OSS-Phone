package dev.ossphone.os.icons;

import static dev.ossphone.os.icons.Forms.*;

import dev.ossphone.os.Icons;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import java.awt.BasicStroke;
import java.awt.Color;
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
import java.time.format.TextStyle;

/** Bright tiles with things lying on them: light from above, a soft shadow below. */
final class GlassIcons {
   private static final Color SNOW = new Color(255, 255, 255);
   private final Graphics2D g;
   private final BufferedImage image;
   private Color deep = Color.BLACK;

   GlassIcons(Graphics2D g, BufferedImage image) {
      this.g = g;
      this.image = image;
   }

   void draw(String id) {
      switch (id) {
         case "weather" -> this.weather();
         case "maps" -> this.maps();
         case "clock" -> this.clock();
         case "calendar" -> this.calendar();
         case "notes" -> this.notes();
         case "calculator" -> this.calculator();
         case "convert" -> this.convert();
         case "atelier" -> this.atelier();
         case "recorder" -> this.recorder();
         case "brain" -> this.brain();
         case "translate" -> this.translate();
         case "phone" -> {
            this.tile(0x6BE585, 0x0FA544);
            this.white(handset(), 0xDDF7E4);
         }
         case "contacts" -> this.contacts();
         case "messages" -> this.messages();
         case "tiktok" -> this.tiktok();
         case "metube" -> this.metube();
         case "browser" -> this.browser();
         case "air" -> this.air();
         case "music" -> {
            this.tile(0xFF8A5C, 0xE91E73);
            this.white(notes2(), 0xFFE1EA);
         }
         case "rush" -> this.rush();
         case "pool" -> this.pool();
         case "chess" -> this.chess();
         case "sports" -> this.sports();
         case "niamania" -> this.niamania();
         case "store" -> this.store();
         case "camera" -> this.camera();
         case "photos" -> this.photos();
         default -> this.settings();
      }

      this.rim();
   }

   private static Area notes2() {
      return union(move(Forms.notes(), -2.5, 1.5));
   }

   // ------------------------------------------------------------ light

   private static Color c(int rgb) {
      return new Color(rgb);
   }

   private static Color c(int rgb, int alpha) {
      return new Color(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, alpha);
   }

   private static Color dark(Color c, double k) {
      return new Color((int)(c.getRed() * k), (int)(c.getGreen() * k), (int)(c.getBlue() * k));
   }

   private void tile(int top, int bottom) {
      this.deep = dark(c(bottom), 0.42);
      this.g.setPaint(new GradientPaint(0.0F, 0.0F, c(top), 0.0F, 100.0F, c(bottom)));
      this.g.fill(new Rectangle2D.Float(0.0F, 0.0F, 100.0F, 100.0F));
      // Light from above.
      this.g.setPaint(new RadialGradientPaint(new Point2D.Float(50.0F, -22.0F), 88.0F, new float[]{0.0F, 1.0F}, new Color[]{c(0xFFFFFF, 92), c(0xFFFFFF, 0)}));
      this.g.fill(new Rectangle2D.Float(0.0F, 0.0F, 100.0F, 100.0F));
   }

   private void rim() {
      Shape edge = Icons.squircle(0.9F, 0.9F, 98.2F);
      this.g.setStroke(new BasicStroke(1.8F));
      this.g.setPaint(new GradientPaint(0.0F, 0.0F, c(0xFFFFFF, 130), 0.0F, 60.0F, c(0xFFFFFF, 12)));
      this.g.draw(edge);
      this.g.setPaint(new GradientPaint(0.0F, 62.0F, c(0, 0), 0.0F, 100.0F, c(0, 46)));
      this.g.draw(edge);
   }

   private void shadow(Shape s, double blur, double down, int alpha) {
      BufferedImage soft = new BufferedImage(this.image.getWidth(), this.image.getHeight(), BufferedImage.TYPE_INT_ARGB);
      Graphics2D b = AppIcons.graphics(soft);
      b.translate(0.0, down);
      b.setColor(new Color(this.deep.getRed(), this.deep.getGreen(), this.deep.getBlue(), alpha));
      b.fill(s);
      b.dispose();
      Blur.soften(soft, Math.max(1, (int)Math.round(blur * soft.getWidth() / 200.0)));
      AffineTransform t = this.g.getTransform();
      this.g.setTransform(new AffineTransform());
      this.g.drawImage(soft, 0, 0, null);
      this.g.setTransform(t);
   }

   /** Puts a thing on the tile: its shadow, its colour, a lit upper edge and a darker lower one. */
   private void lift(Shape s, Color top, Color bottom, int light, int shade) {
      this.shadow(s, 5.0, 3.2, 150);
      Rectangle2D b = s.getBounds2D();
      this.g.setPaint(new GradientPaint(0.0F, (float)b.getMinY(), top, 0.0F, (float)b.getMaxY(), bottom));
      this.g.fill(s);
      this.edges(s, light, shade);
   }

   private void edges(Shape s, int light, int shade) {
      if (light > 0) {
         this.g.setColor(c(0xFFFFFF, light));
         this.g.fill(minus(s, move(s, 0.0, 1.3)));
      }

      if (shade > 0) {
         this.g.setColor(new Color(this.deep.getRed(), this.deep.getGreen(), this.deep.getBlue(), shade));
         this.g.fill(minus(s, move(s, 0.0, -1.3)));
      }
   }

   private void white(Shape s, int bottom) {
      this.lift(s, SNOW, c(bottom), 0, 40);
   }

   private void fill(Shape s, int rgb) {
      this.g.setColor(c(rgb));
      this.g.fill(s);
   }

   private void fill(Shape s, int rgb, int alpha) {
      this.g.setColor(c(rgb, alpha));
      this.g.fill(s);
   }

   // ------------------------------------------------------------ icons

   private void weather() {
      this.tile(0x74CBFF, 0x1F72EC);
      this.g.setPaint(new RadialGradientPaint(new Point2D.Float(64.0F, 37.0F), 36.0F, new float[]{0.0F, 0.45F, 1.0F}, new Color[]{c(0xFFF0A0, 170), c(0xFFE680, 90), c(0xFFE680, 0)}));
      this.g.fill(disc(64.0, 37.0, 36.0));
      this.g.setPaint(new GradientPaint(0.0F, 20.0F, c(0xFFE95C), 0.0F, 54.0F, c(0xFFA21A)));
      this.g.fill(disc(64.0, 37.0, 17.5));
      this.white(cloud(45.0, 75.0, 62.0), 0xD9E9FC);
   }

   private void maps() {
      this.tile(0xF4F7EC, 0xDDE8D2);
      this.deep = c(0x3A4A35);
      this.fill(closed(0, 0, 44, 0, 34, 34, 0, 46), 0xA8DD92);
      this.fill(closed(62, 100, 100, 100, 100, 58, 74, 66), 0x86CBF7);
      this.g.setStroke(new BasicStroke(12.0F, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
      Path2D.Double river = new Path2D.Double();
      river.moveTo(-6.0, 74.0);
      river.curveTo(30.0, 60.0, 60.0, 66.0, 106.0, 32.0);
      this.g.setColor(SNOW);
      this.g.draw(river);
      this.g.setStroke(new BasicStroke(15.0F, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
      this.g.setColor(c(0xEFA92A));
      Shape road = open(50, -6, 34, 40, 46, 106);
      this.g.draw(road);
      this.g.setStroke(new BasicStroke(11.0F, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
      this.g.setColor(c(0xFFD257));
      this.g.draw(road);
      this.g.setPaint(new GradientPaint(0.0F, 0.0F, c(0xFFFFFF, 70), 0.0F, 60.0F, c(0xFFFFFF, 0)));
      this.g.fill(new Rectangle2D.Float(0.0F, 0.0F, 100.0F, 100.0F));
      this.fill(oval(60.0, 77.5, 10.0, 3.6), 0x1C2A18, 60);
      Shape pin = pin(60.0, 77.0, 21.0);
      this.lift(pin, c(0xFF6F61), c(0xD81E3A), 110, 60);
      this.fill(disc(60.0, 77.0 - 21.0 * 2.25, 8.6), 0xFFFFFF);
   }

   private void clock() {
      this.tile(0x4A4E5E, 0x12131A);
      Shape face = disc(50.0, 50.0, 38.5);
      this.lift(face, SNOW, c(0xE3E7F0), 0, 60);
      this.g.setColor(c(0x3A3D49));
      for (int i = 0; i < 12; i++) {
         boolean big = i % 3 == 0;
         this.g.setStroke(new BasicStroke(big ? 3.0F : 1.7F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
         this.g.draw(turn(line(50.0, big ? 17.5 : 17.0, 50.0, big ? 23.0 : 20.0), i * 30.0, 50.0, 50.0));
      }

      this.g.setColor(c(0x181A22));
      this.g.fill(thick(5.2, line(50.0, 50.0, 38.5, 34.5)));
      this.g.fill(thick(4.4, line(50.0, 50.0, 71.5, 40.5)));
      this.g.setColor(c(0xFF7A1A));
      this.g.fill(thick(2.0, line(44.5, 41.0, 63.5, 72.0)));
      this.g.fill(disc(50.0, 50.0, 4.0));
      this.g.setColor(SNOW);
      this.g.fill(disc(50.0, 50.0, 1.5));
   }

   private void calendar() {
      this.tile(0xFFFFFF, 0xE9ECF2);
      this.g.setPaint(new GradientPaint(0.0F, 0.0F, c(0xFF7468), 0.0F, 31.0F, c(0xE8303E)));
      this.g.fill(new Rectangle2D.Float(0.0F, 0.0F, 100.0F, 31.0F));
      this.g.setPaint(new GradientPaint(0.0F, 31.0F, c(0x5A1820, 60), 0.0F, 36.0F, c(0x5A1820, 0)));
      this.g.fill(new Rectangle2D.Float(0.0F, 31.0F, 100.0F, 5.0F));
      LocalDate today = LocalDate.now();
      PhoneOS.Fonts f = PhoneOS.FONTS.system();
      Ui.center(this.g, f.bold(17.0F), SNOW, today.getDayOfWeek().getDisplayName(TextStyle.SHORT, dev.ossphone.os.Lang.locale()).toUpperCase(dev.ossphone.os.Lang.locale()), 50.0F, 23.0F);
      Ui.center(this.g, f.semibold(52.0F), c(0x23262F), String.valueOf(today.getDayOfMonth()), 50.0F, 84.0F);
   }

   private void notes() {
      this.tile(0xFFE36A, 0xFFA51E);
      this.white(turn(box(23.0, 17.0, 50.0, 64.0, 7.0), -5.0, 50.0, 50.0), 0xFFF6DF);
      for (int i = 0; i < 4; i++) {
         this.fill(turn(box(31.5, 30.0 + i * 10.0, i == 3 ? 18.0 : 33.0, 3.6, 1.8), -5.0, 50.0, 50.0), 0xE3C48A);
      }

      // A pencil across the corner.
      Area body = union(turn(box(61.0, 30.0, 12.0, 38.0, 2.0), 38.0, 67.0, 52.0));
      Area tip = union(turn(soft(0.8, 61.8, 68.0, 72.2, 68.0, 67.0, 80.0), 38.0, 67.0, 52.0));
      this.shadow(union(body, tip), 4.0, 2.6, 150);
      this.fill(tip, 0xFFE3B8);
      this.fill(inside(tip, turn(box(60.0, 75.0, 14.0, 10.0, 0.0), 38.0, 67.0, 52.0)), 0x3B3F4C);
      this.fill(body, 0x3F7BFF);
      this.fill(turn(box(61.0, 30.0, 4.0, 38.0, 1.0), 38.0, 67.0, 52.0), 0x7BA6FF);
      this.fill(inside(body, turn(box(60.0, 29.0, 14.0, 8.0, 0.0), 38.0, 67.0, 52.0)), 0xFF6F7D);
   }

   private void calculator() {
      this.tile(0x565B6B, 0x1B1D26);
      for (int i = 0; i < 4; i++) {
         double x = i % 2 == 0 ? 17.5 : 52.5;
         double y = i < 2 ? 17.5 : 52.5;
         Shape key = box(x, y, 30.0, 30.0, 9.0);
         boolean last = i == 3;
         this.lift(key, last ? c(0xFFB340) : SNOW, last ? c(0xFF7A12) : c(0xD5DAE6), last ? 110 : 0, 70);
         this.fill(sign(i, x + 15.0, y + 15.0, 7.2, 4.6), last ? 0xFFFFFF : 0x3A3E4C);
      }
   }

   /** One arrow there, one back. */
   /** Three pieces that lie, and the fourth that is about to fit. */
   private void brain() {
      this.tile(0x9B7BFF, 0x5533D6);
      this.lift(new java.awt.geom.RoundRectangle2D.Double(21.0, 52.0, 27.0, 27.0, 11.0, 11.0), c(0x7DE3FF), c(0x2FA6F0), 60, 60);
      this.lift(new java.awt.geom.RoundRectangle2D.Double(52.0, 52.0, 27.0, 27.0, 11.0, 11.0), c(0xFFE27A), c(0xFFB020), 60, 60);
      this.lift(new java.awt.geom.RoundRectangle2D.Double(21.0, 21.0, 27.0, 27.0, 11.0, 11.0), c(0xFF9DB8), c(0xF0507E), 60, 60);
      this.lift(java.awt.geom.AffineTransform.getRotateInstance(0.3, 68.0, 31.0).createTransformedShape(new java.awt.geom.RoundRectangle2D.Double(55.0, 17.0, 27.0, 27.0, 11.0, 11.0)), SNOW, c(0xE6E0FF), 0, 80);
   }

   /** A brush that has just drawn a line. */
   private void atelier() {
      this.tile(0xFF8FA8, 0xE0306E);
      Path2D line = new Path2D.Double();
      line.moveTo(20.0, 74.0);
      line.curveTo(34.0, 60.0, 44.0, 88.0, 58.0, 76.0);
      line.curveTo(66.0, 69.0, 72.0, 72.0, 80.0, 76.0);
      this.lift(new java.awt.BasicStroke(8.0F, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND).createStrokedShape(line), c(0xFFE07A), c(0xFFB52E), 0, 60);
      java.awt.geom.AffineTransform turn = java.awt.geom.AffineTransform.getRotateInstance(Math.toRadians(42.0), 50.0, 46.0);
      Area stick = new Area(turn.createTransformedShape(new java.awt.geom.RoundRectangle2D.Double(44.5, 8.0, 11.0, 42.0, 10.0, 10.0)));
      Path2D hair = new Path2D.Double();
      hair.moveTo(42.5, 53.0);
      hair.lineTo(57.5, 53.0);
      hair.curveTo(61.0, 62.0, 55.0, 70.0, 50.0, 77.0);
      hair.curveTo(45.0, 70.0, 39.0, 62.0, 42.5, 53.0);
      hair.closePath();
      this.lift(stick, SNOW, c(0xFFE3EA), 0, 80);
      this.lift(turn.createTransformedShape(hair), c(0x6B1236), c(0x420820), 60, 60);
   }

   private void recorder() {
      this.tile(0x4A4F63, 0x171923);
      double[] high = {14.0, 30.0, 50.0, 24.0, 40.0, 18.0};
      for (int i = 0; i < high.length; i++) {
         double x = 20.0 + i * 12.0;
         Shape bar = new java.awt.geom.RoundRectangle2D.Double(x - 3.4, 50.0 - high[i] / 2.0, 6.8, high[i], 6.8, 6.8);
         this.lift(bar, SNOW, c(0xD9DEEA), 0, 60);
      }

      this.lift(new java.awt.geom.RoundRectangle2D.Double(59.0, 18.0, 5.6, 64.0, 5.6, 5.6), c(0xFF8A7A), c(0xFF3040), 0, 90);
   }

   private void convert() {
      this.tile(0xFFC15A, 0xF0571E);
      this.lift(arrow(false), SNOW, c(0xFFF0DE), 0, 80);
      this.lift(arrow(true), c(0x8A2F10), c(0x641D08), 60, 60);
   }

   private static Shape arrow(boolean back) {
      Path2D p = new Path2D.Double();
      double[][] at = {{18.0, 29.0}, {58.0, 29.0}, {58.0, 18.0}, {82.0, 35.5}, {58.0, 53.0}, {58.0, 42.0}, {18.0, 42.0}};
      for (int i = 0; i < at.length; i++) {
         double x = back ? 100.0 - at[i][0] : at[i][0];
         double y = at[i][1] + (back ? 29.0 : 0.0);
         if (i == 0) {
            p.moveTo(x, y);
         } else {
            p.lineTo(x, y);
         }
      }

      p.closePath();
      return p;
   }

   /** Two bubbles: an A, and the first letter of Thai. */
   private void translate() {
      this.tile(0x4FE0C4, 0x0A7FA6);
      Area back = bubble(38.0, 42.0, 46.0, 36.0, true);
      Area front = bubble(15.0, 19.0, 46.0, 36.0, false);
      this.lift(back, c(0x17566F), c(0x0C3B52), 60, 60);
      this.fill(Forms.letterThai(66.0, 60.0, 9.0, 4.2), 0xFFFFFF);
      this.lift(front, SNOW, c(0xDDF6F1), 0, 80);
      this.fill(Forms.letterA(38.0, 37.0, 9.5, 4.4), 0x0A7FA6);
   }

   private void contacts() {
      this.tile(0xE9C39B, 0xA8713F);
      int[] tabs = {0xFF6B5E, 0xFFC23D, 0x45C46A, 0x3D8BFF};
      for (int i = 0; i < 4; i++) {
         this.lift(box(72.0, 21.5 + i * 15.0, 15.0, 12.0, 4.0), c(tabs[i]), dark(c(tabs[i]), 0.86), 90, 0);
      }

      Shape card = box(16.0, 14.5, 62.0, 71.0, 10.0);
      this.lift(card, SNOW, c(0xF3E8DC), 0, 50);
      this.g.setPaint(new GradientPaint(0.0F, 27.0F, c(0xC08A58), 0.0F, 74.0F, c(0x8E5A30)));
      this.g.fill(person(47.0, 51.0, 1.02));
   }

   private void messages() {
      this.tile(0x7D9DFF, 0x3A45E6);
      Area front = bubble(35.0, 21.0, 48.0, 36.0, true);
      Area back = bubble(16.0, 43.0, 46.0, 32.0, false);
      this.shadow(back, 5.0, 3.0, 120);
      this.g.setPaint(new GradientPaint(0.0F, 43.0F, c(0xC9D6FF), 0.0F, 82.0F, c(0x9DB0FF)));
      this.g.fill(back);
      this.white(front, 0xE3EAFF);
      for (int i = 0; i < 3; i++) {
         this.fill(disc(47.5 + i * 11.5, 39.0, 3.7), 0x5566F0);
      }
   }

   private void tiktok() {
      this.tile(0x34353F, 0x08080B);
      Shape note = move(note(), 0.0, 0.5);
      this.shadow(note, 6.0, 3.0, 200);
      this.fill(move(note, -2.6, -1.8), 0x24F0EA);
      this.fill(move(note, 2.6, 1.8), 0xFF2D5C);
      this.g.setPaint(new GradientPaint(0.0F, 20.0F, SNOW, 0.0F, 80.0F, c(0xE9EBF2)));
      this.g.fill(note);
   }

   private void metube() {
      this.tile(0xFF6A5A, 0xD0102E);
      Area tv = union(box(16.5, 33.0, 67.0, 47.0, 13.0), thick(5.2, open(37.0, 18.5, 50.0, 33.0, 63.0, 18.5)));
      this.white(tv, 0xFFE3E3);
      Area play = soft(3.4, 43.5, 47.5, 43.5, 65.5, 59.5, 56.5);
      this.g.setPaint(new GradientPaint(0.0F, 44.0F, c(0xFF5A4E), 0.0F, 70.0F, c(0xD5142F)));
      this.g.fill(play);
   }

   private void browser() {
      this.tile(0xFFFFFF, 0xDCE5F2);
      this.deep = c(0x1C3A6E);
      Shape globe = disc(50.0, 50.0, 34.0);
      this.lift(globe, c(0x5CC6FF), c(0x1559E8), 120, 70);
      this.g.setColor(c(0xFFFFFF, 205));
      Area lines = thick(2.8, line(14.0, 50.0, 86.0, 50.0), line(50.0, 14.0, 50.0, 86.0), oval(50.0, 50.0, 15.5, 34.0), arc(50.0, 3.0, 36.0, 200.0, 140.0), arc(50.0, 97.0, 36.0, 20.0, 140.0));
      this.g.fill(inside(lines, disc(50.0, 50.0, 32.7)));
      Area arrow = soft(2.2, 58.0, 55.0, 86.0, 66.0, 73.5, 71.0, 68.5, 83.5);
      this.shadow(arrow, 4.0, 2.0, 170);
      this.fill(thick(4.4, arrow), 0xFFFFFF);
      this.fill(arrow, 0x262A36);
   }

   private void air() {
      this.tile(0x7BEBF2, 0x0E9BD8);
      Area waves = union(disc(50.0, 50.0, 8.6));
      for (int i = 0; i < 2; i++) {
         double r = 20.0 + i * 13.5;
         waves.add(thick(6.4, arc(50.0, 50.0, r, -48.0, 96.0), arc(50.0, 50.0, r, 132.0, 96.0)));
      }

      this.white(waves, 0xDDF6FC);
   }

   private void rush() {
      this.tile(0x7A68D8, 0x211A56);
      for (double[] s : new double[][]{{6, 34, 20}, {10, 50, 12}, {4, 64, 18}}) {
         this.fill(box(s[0], s[1], s[2], 3.4, 1.7), 0xFFFFFF, 80);
      }

      // Rails, gold, cart, wheels.
      this.fill(box(-4.0, 84.0, 108.0, 4.4, 2.0), 0xC9CCE0);
      for (int i = 0; i < 5; i++) {
         this.fill(box(6.0 + i * 20.0, 88.4, 9.0, 4.6, 1.2), 0x8C5A32);
      }

      double[][] gold = {{42, 34, 15, -14}, {66, 33, 15, 16}, {54, 25, 17, 6}};
      for (double[] n : gold) {
         Shape cube = turn(box(n[0] - n[2] / 2, n[1] - n[2] / 2, n[2], n[2], 3.0), n[3], n[0], n[1]);
         this.lift(cube, c(0xFFE871), c(0xF7A416), 170, 70);
      }

      Area cart = soft(3.0, 30.0, 45.0, 80.0, 45.0, 74.0, 73.0, 36.0, 73.0);
      this.lift(cart, c(0xAEB4C8), c(0x5F657C), 0, 90);
      for (int i = 0; i < 3; i++) {
         this.fill(box(41.5 + i * 11.5, 53.0, 3.6, 17.0, 1.8), 0x454A60, 150);
      }

      this.lift(box(23.5, 39.5, 63.0, 9.5, 3.6), c(0xDDE1EE), c(0x9AA1B8), 150, 50);
      for (double x : new double[]{43.0, 67.0}) {
         this.fill(disc(x, 77.0, 7.4), 0x2B2E40);
         this.fill(disc(x, 77.0, 3.0), 0xC4C9DC);
      }
   }

   private void chess() {
      this.tile(0xC89562, 0x6B4326);
      this.deep = c(0x3A2212);
      // Four squares of a board behind the knight.
      this.fill(box(50.0, 0.0, 50.0, 50.0, 0.0), 0xFFFFFF, 34);
      this.fill(box(0.0, 50.0, 50.0, 50.0, 0.0), 0xFFFFFF, 34);
      Area knight = new Area(dev.ossphone.chess.Pieces.knight());
      this.lift(knight.createTransformedArea(new java.awt.geom.AffineTransform(0.84, 0.0, 0.0, 0.84, 8.5, 7.5)), c(0xFFFDF6), c(0xE2CFAE), 160, 90);
   }

   private void pool() {
      this.tile(0x4C9BEE, 0x123A78);
      this.deep = c(0x0A1E44);
      this.lift(disc(50.0, 50.0, 31.0), c(0x4A4D58), c(0x08090C), 90, 110);
      this.fill(disc(50.0, 50.0, 15.5), 0xFBF9F2);
      this.fill(union(thick(3.6, oval(50.0, 45.6, 3.4, 3.2)), thick(3.6, oval(50.0, 54.0, 4.3, 4.0))), 0x14161C);
      this.fill(turn(oval(37.0, 31.5, 7.5, 4.0), -36.0, 37.0, 31.5), 0xFFFFFF, 110);
   }

   /** A bowling pin, and a tennis ball before it. */
   private void sports() {
      this.tile(0xFFA93F, 0xF0502C);
      this.deep = c(0x7A1C0C);
      Area pin = union(disc(41.0, 25.5, 8.6), soft(2.0, 36.0, 28.0, 46.0, 28.0, 53.0, 56.0, 29.0, 56.0), oval(41.0, 62.0, 14.2, 20.0));
      this.lift(pin, c(0xFFFFFF), c(0xDDE1EA), 120, 100);
      Area bands = union(box(20.0, 36.5, 42.0, 3.4, 0.0), box(20.0, 42.5, 42.0, 3.4, 0.0));
      bands.intersect(pin);
      this.fill(bands, 0xE23A2E);
      Area ball = new Area(disc(64.0, 66.0, 15.5));
      this.lift(ball, c(0xF0FF6A), c(0xB4D42A), 90, 100);
      this.fill(inside(union(thick(2.6, oval(48.5, 66.0, 9.5, 14.0)), thick(2.6, oval(79.5, 66.0, 9.5, 14.0))), ball), 0xFFFFFF);
   }

   /** A square one, where the others are round. */
   private void niamania() {
      this.tile(0xA6E4FF, 0x5CBDF5);
      this.deep = c(0x1C6EA8);
      this.fill(turn(box(8.0, 60.0, 30.0, 30.0, 3.0), 14.0, 23.0, 75.0), 0xFFFFFF, 34);
      this.fill(turn(box(62.0, 6.0, 26.0, 26.0, 3.0), -16.0, 75.0, 19.0), 0xFFFFFF, 40);
      this.fill(turn(box(66.0, 66.0, 18.0, 18.0, 2.0), 24.0, 75.0, 75.0), 0x2F8FD0, 40);
      this.fill(turn(box(17.0, 14.0, 15.0, 15.0, 2.0), 30.0, 24.5, 21.5), 0x2F8FD0, 34);
      this.white(union(thick(6.0, box(15.0, 15.0, 70.0, 70.0, 13.0)), nia(5.8)), 0xE9F7FF);
   }

   /** "nia!", with a pen so wide. */
   static Area nia(double pen) {
      return union(
         thick(pen, line(26.0, 45.0, 26.0, 62.0), arc(31.5, 50.5, 5.5, 0.0, 180.0), line(37.0, 50.5, 37.0, 62.0)),
         thick(pen, line(46.5, 47.0, 46.5, 62.0)), disc(46.5, 37.0, pen * 0.6),
         thick(pen, oval(59.0, 54.0, 5.5, 8.0), line(64.5, 46.0, 64.5, 62.0)),
         thick(pen, line(74.0, 38.0, 74.0, 51.0)), disc(74.0, 61.5, pen * 0.6)
      );
   }

   private void store() {
      this.tile(0x4CCBFF, 0x1463F0);
      this.g.setColor(SNOW);
      Area handle = thick(5.4, arc(50.0, 35.0, 12.5, 0.0, 180.0));
      Area bag = soft(5.0, 26.0, 40.0, 74.0, 40.0, 78.0, 76.0, 22.0, 76.0);
      this.white(union(handle, bag), 0xDDEBFF);
      this.g.setPaint(new GradientPaint(0.0F, 44.0F, c(0x2FA2FF), 0.0F, 72.0F, c(0x1560EE)));
      this.g.fill(thick(5.6, line(50.0, 46.0, 50.0, 69.0), open(40.0, 60.0, 50.0, 70.0, 60.0, 60.0)));
   }

   private void camera() {
      this.tile(0xFAFBFD, 0xBFC5D2);
      this.deep = c(0x1D212C);
      Area body = union(box(13.0, 31.0, 74.0, 48.0, 11.0), soft(4.0, 38.0, 24.5, 62.0, 24.5, 67.0, 34.0, 33.0, 34.0));
      this.lift(body, c(0x555B6B), c(0x1E212B), 70, 90);
      this.fill(box(13.0, 43.0, 74.0, 3.0, 0.0), 0xFFFFFF, 22);
      this.lift(disc(50.0, 55.0, 19.5), c(0xF3F5FA), c(0xA4ABBC), 0, 60);
      this.fill(disc(50.0, 55.0, 15.6), 0x14161E);
      this.g.setPaint(new RadialGradientPaint(new Point2D.Float(46.0F, 60.0F), 17.0F, new float[]{0.0F, 0.6F, 1.0F}, new Color[]{c(0x7FA8FF), c(0x3A3FB4), c(0x161A3C)}));
      this.g.fill(disc(50.0, 55.0, 12.0));
      this.fill(oval(45.0, 49.5, 4.4, 3.2), 0xFFFFFF, 210);
      this.fill(disc(55.5, 60.5, 1.8), 0xFFFFFF, 120);
      this.fill(disc(77.0, 38.5, 3.2), 0xFFC23D);
   }

   private void photos() {
      this.tile(0xFFFFFF, 0xE4E8F1);
      this.deep = c(0x27304A);
      Shape back = turn(box(24.0, 20.0, 54.0, 54.0, 8.0), 11.0, 50.0, 50.0);
      this.lift(back, c(0xFFB45C), c(0xFF5E7E), 120, 40);
      Shape frame = turn(box(20.0, 23.0, 56.0, 56.0, 8.0), -5.0, 50.0, 50.0);
      this.white(frame, 0xF4F6FB);
      Shape view = turn(box(25.0, 28.0, 46.0, 46.0, 4.5), -5.0, 50.0, 50.0);
      this.g.setPaint(new GradientPaint(0.0F, 28.0F, c(0x58BEFF), 0.0F, 70.0F, c(0xC8EEFF)));
      this.g.fill(view);
      this.fill(disc(60.0, 39.0, 6.2), 0xFFD64A);
      this.fill(inside(view, soft(2.0, 20.0, 80.0, 41.0, 46.0, 64.0, 80.0)), 0x36B37E);
      this.fill(inside(view, soft(2.0, 40.0, 82.0, 62.0, 56.0, 86.0, 82.0)), 0x1F8A68);
   }

   private void settings() {
      this.tile(0xB4BCCB, 0x596072);
      Area gear = minus(gear(27.0, 8), disc(50.0, 50.0, 12.5));
      this.white(gear, 0xD8DEEA);
      this.fill(minus(disc(50.0, 50.0, 19.6), disc(50.0, 50.0, 17.6)), 0xB4BCCB);
   }
}
