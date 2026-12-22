package dev.ossphone.os;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.Locale;

/** App icons and small line symbols, all drawn in code (our own designs). */
public final class Icons {
   private Icons() {
   }

   /** Paints an app icon into a square of size s at the origin (clipped to the squircle by the caller). */
   public interface Painter {
      void paint(Graphics2D g, float s);
   }

   /** A one-color symbol centered on (cx, cy), about `size` pixels tall. */
   public interface Glyph {
      void draw(Graphics2D g, float cx, float cy, float size, Color c);
   }

   /** Rounded square with the continuous corners of phone icons (superellipse). */
   public static Shape squircle(float x, float y, float s) {
      Path2D.Float p = new Path2D.Float();
      int n = 72;
      double power = 5.0;

      for (int i = 0; i <= n; i++) {
         double t = i * Math.PI * 2.0 / n;
         double c = Math.cos(t);
         double sn = Math.sin(t);
         double px = Math.signum(c) * Math.pow(Math.abs(c), 2.0 / power);
         double py = Math.signum(sn) * Math.pow(Math.abs(sn), 2.0 / power);
         float fx = (float)(x + s * 0.5 + px * s * 0.5);
         float fy = (float)(y + s * 0.5 + py * s * 0.5);
         if (i == 0) {
            p.moveTo(fx, fy);
         } else {
            p.lineTo(fx, fy);
         }
      }

      p.closePath();
      return p;
   }

   private static void vertical(Graphics2D g, float s, Color top, Color bottom) {
      g.setPaint(new GradientPaint(0.0F, 0.0F, top, 0.0F, s, bottom));
      g.fill(new Rectangle2D.Float(0.0F, 0.0F, s, s));
   }

   private static BasicStroke stroke(float w) {
      return new BasicStroke(w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
   }

   // ------------------------------------------------------------------ app icons

   /** Short-video app: black tile with a two-tone note. */
   public static void tiktok(Graphics2D g, float s) {
      g.setColor(new Color(16, 16, 18));
      g.fill(new Rectangle2D.Float(0.0F, 0.0F, s, s));
      float k = s / 80.0F;
      note(g, 37.0F * k, 42.0F * k, k, new Color(37, 244, 238));
      note(g, 43.0F * k, 46.0F * k, k, new Color(254, 44, 85));
      note(g, 40.0F * k, 44.0F * k, k, Color.WHITE);
   }

   /** Video app: red tile, a little television with a play sign. */
   public static void metube(Graphics2D g, float s) {
      vertical(g, s, new Color(255, 84, 72), new Color(206, 18, 46));
      float k = s / 80.0F;
      g.setColor(Color.WHITE);
      g.setStroke(stroke(4.0F * k));
      g.draw(new Line2D.Float(40.0F * k, 27.0F * k, 30.0F * k, 15.0F * k));
      g.draw(new Line2D.Float(40.0F * k, 27.0F * k, 50.0F * k, 15.0F * k));
      g.fill(Ui.round(15.0F * k, 26.0F * k, 50.0F * k, 37.0F * k, 11.0F * k));
      Path2D.Float play = new Path2D.Float();
      play.moveTo(34.0F * k, 35.0F * k);
      play.lineTo(50.0F * k, 44.5F * k);
      play.lineTo(34.0F * k, 54.0F * k);
      play.closePath();
      g.setColor(new Color(220, 30, 52));
      g.fill(play);
   }

   private static void note(Graphics2D g, float cx, float cy, float k, Color c) {
      g.setColor(c);
      g.fill(new Ellipse2D.Float(cx - 15.0F * k, cy + 4.0F * k, 15.0F * k, 13.0F * k));
      g.fill(new Rectangle2D.Float(cx - 3.0F * k, cy - 22.0F * k, 4.5F * k, 33.0F * k));
      Path2D.Float flag = new Path2D.Float();
      flag.moveTo(cx + 1.5F * k, cy - 22.0F * k);
      flag.curveTo(cx + 6.0F * k, cy - 13.0F * k, cx + 14.0F * k, cy - 14.0F * k, cx + 15.0F * k, cy - 9.0F * k);
      flag.lineTo(cx + 15.0F * k, cy - 4.0F * k);
      flag.curveTo(cx + 10.0F * k, cy - 8.0F * k, cx + 6.0F * k, cy - 8.0F * k, cx + 1.5F * k, cy - 11.0F * k);
      flag.closePath();
      g.fill(flag);
   }

   /** Calculator: dark tile with a small keypad. */
   public static void calculator(Graphics2D g, float s) {
      vertical(g, s, new Color(232, 232, 234), new Color(196, 196, 200));
      float k = s / 80.0F;
      g.setColor(new Color(30, 30, 32));
      g.fill(Ui.round(20.0F * k, 12.0F * k, 40.0F * k, 56.0F * k, 8.0F * k));
      g.setColor(new Color(110, 110, 116));
      g.fill(Ui.round(25.0F * k, 17.0F * k, 30.0F * k, 11.0F * k, 2.5F * k));

      for (int r = 0; r < 3; r++) {
         for (int c = 0; c < 3; c++) {
            g.setColor(c == 2 ? new Color(255, 159, 10) : Color.WHITE);
            g.fill(new Ellipse2D.Float((25.5F + c * 10.5F) * k, (33.0F + r * 10.5F) * k, 7.5F * k, 7.5F * k));
         }
      }
   }

   /** Clock: white face on black, hour ticks. */
   public static void clock(Graphics2D g, float s) {
      g.setColor(Color.BLACK);
      g.fill(new Rectangle2D.Float(0.0F, 0.0F, s, s));
      float k = s / 80.0F;
      float c = 40.0F * k;
      g.setColor(Color.WHITE);
      g.fill(new Ellipse2D.Float(7.0F * k, 7.0F * k, 66.0F * k, 66.0F * k));
      g.setColor(new Color(40, 40, 40));
      g.setStroke(stroke(1.2F * k));

      for (int i = 0; i < 12; i++) {
         double a = i * Math.PI / 6.0;
         g.draw(new Line2D.Double(c + Math.cos(a) * 26.0F * k, c + Math.sin(a) * 26.0F * k, c + Math.cos(a) * 30.0F * k, c + Math.sin(a) * 30.0F * k));
      }

      g.setColor(Color.BLACK);
      g.setStroke(stroke(3.2F * k));
      g.draw(new Line2D.Float(c, c, c - 9.0F * k, c - 14.0F * k));
      g.draw(new Line2D.Float(c, c, c + 18.0F * k, c - 6.0F * k));
      g.setColor(new Color(255, 149, 0));
      g.setStroke(stroke(1.6F * k));
      g.draw(new Line2D.Float(c - 6.0F * k, c - 8.0F * k, c + 12.0F * k, c + 22.0F * k));
      g.fill(new Ellipse2D.Float(c - 2.5F * k, c - 2.5F * k, 5.0F * k, 5.0F * k));
   }

   /** Settings: grey tile with a gear. */
   public static void settings(Graphics2D g, float s) {
      vertical(g, s, new Color(170, 172, 178), new Color(120, 122, 128));
      float k = s / 80.0F;
      g.setColor(new Color(72, 74, 80));
      g.fill(gear(40.0F * k, 40.0F * k, 30.0F * k, 24.0F * k, 18));
      g.setColor(new Color(190, 192, 198));
      g.fill(gear(40.0F * k, 40.0F * k, 21.0F * k, 18.0F * k, 9));
      g.setColor(new Color(110, 112, 118));
      g.fill(new Ellipse2D.Float(30.0F * k, 30.0F * k, 20.0F * k, 20.0F * k));
      g.setColor(new Color(190, 192, 198));
      g.fill(new Ellipse2D.Float(35.0F * k, 35.0F * k, 10.0F * k, 10.0F * k));
   }

   private static Shape gear(float cx, float cy, float outer, float inner, int teeth) {
      Path2D.Float p = new Path2D.Float();

      for (int i = 0; i < teeth * 4; i++) {
         double a = i * Math.PI * 2.0 / (teeth * 4) ;
         float r = i % 4 < 2 ? outer : inner;
         float x = (float)(cx + Math.cos(a) * r);
         float y = (float)(cy + Math.sin(a) * r);
         if (i == 0) {
            p.moveTo(x, y);
         } else {
            p.lineTo(x, y);
         }
      }

      p.closePath();
      return p;
   }

   /** Camera: light metal tile with a dark camera body. */
   public static void camera(Graphics2D g, float s) {
      vertical(g, s, new Color(226, 226, 230), new Color(150, 150, 156));
      float k = s / 80.0F;
      g.setColor(new Color(38, 38, 40));
      g.fill(Ui.round(12.0F * k, 26.0F * k, 56.0F * k, 36.0F * k, 7.0F * k));
      g.fill(Ui.round(28.0F * k, 20.0F * k, 24.0F * k, 10.0F * k, 3.0F * k));
      g.setColor(new Color(200, 200, 205));
      g.fill(new Ellipse2D.Float(28.0F * k, 32.0F * k, 24.0F * k, 24.0F * k));
      g.setColor(new Color(30, 30, 34));
      g.fill(new Ellipse2D.Float(31.5F * k, 35.5F * k, 17.0F * k, 17.0F * k));
      g.setColor(new Color(70, 90, 140));
      g.fill(new Ellipse2D.Float(36.0F * k, 40.0F * k, 8.0F * k, 8.0F * k));
      g.setColor(new Color(255, 204, 0));
      g.fill(new Ellipse2D.Float(56.0F * k, 31.0F * k, 5.0F * k, 5.0F * k));
   }

   /** Photos: white tile with a fan of colored picture cards. */
   public static void photos(Graphics2D g, float s) {
      g.setColor(Color.WHITE);
      g.fill(new Rectangle2D.Float(0.0F, 0.0F, s, s));
      float k = s / 80.0F;
      Color[] colors = {new Color(255, 179, 64), new Color(255, 94, 108), new Color(90, 200, 250), new Color(76, 217, 100)};
      AffineTransform saved = g.getTransform();

      for (int i = 0; i < 4; i++) {
         g.setTransform(saved);
         g.translate(40.0F * k, 44.0F * k);
         g.rotate(Math.toRadians(-30 + i * 20));
         g.setColor(new Color(0, 0, 0, 25));
         g.fill(Ui.round(-14.0F * k, -27.0F * k, 28.0F * k, 34.0F * k, 4.0F * k));
         g.setColor(colors[i]);
         g.fill(Ui.round(-13.0F * k, -28.0F * k, 26.0F * k, 32.0F * k, 4.0F * k));
         g.setColor(new Color(255, 255, 255, 120));
         Path2D.Float hill = new Path2D.Float();
         hill.moveTo(-13.0F * k, 0.0F);
         hill.lineTo(-4.0F * k, -10.0F * k);
         hill.lineTo(3.0F * k, -3.0F * k);
         hill.lineTo(7.0F * k, -7.0F * k);
         hill.lineTo(13.0F * k, 0.0F);
         hill.closePath();
         g.fill(hill);
      }

      g.setTransform(saved);
   }

   /** Maps: light map with roads, water and a blue pin. */
   public static void maps(Graphics2D g, float s) {
      float k = s / 80.0F;
      g.setColor(new Color(236, 240, 226));
      g.fill(new Rectangle2D.Float(0.0F, 0.0F, s, s));
      g.setColor(new Color(170, 224, 150));
      g.fill(new Ellipse2D.Float(-20.0F * k, 44.0F * k, 60.0F * k, 50.0F * k));
      g.setColor(new Color(146, 200, 245));
      Path2D.Float river = new Path2D.Float();
      river.moveTo(52.0F * k, 0.0F);
      river.curveTo(60.0F * k, 20.0F * k, 72.0F * k, 26.0F * k, 80.0F * k, 30.0F * k);
      river.lineTo(80.0F * k, 0.0F);
      river.closePath();
      g.fill(river);
      g.setColor(Color.WHITE);
      g.setStroke(stroke(7.0F * k));
      g.draw(new Line2D.Float(-5.0F * k, 30.0F * k, 85.0F * k, 62.0F * k));
      g.setColor(new Color(255, 204, 64));
      g.setStroke(stroke(6.0F * k));
      g.draw(new Line2D.Float(30.0F * k, -5.0F * k, 46.0F * k, 85.0F * k));
      g.setColor(new Color(10, 122, 255));
      g.fill(new Ellipse2D.Float(26.0F * k, 26.0F * k, 26.0F * k, 26.0F * k));
      g.setColor(Color.WHITE);
      g.fill(new Ellipse2D.Float(29.0F * k, 29.0F * k, 20.0F * k, 20.0F * k));
      LOCATION.draw(g, 39.0F * k, 39.5F * k, 12.0F * k, new Color(10, 122, 255));
   }

   /** Weather: blue sky with sun and cloud. */
   public static void weather(Graphics2D g, float s) {
      vertical(g, s, new Color(30, 130, 240), new Color(110, 190, 250));
      float k = s / 80.0F;
      g.setPaint(new RadialGradientPaint(50.0F * k, 30.0F * k, 16.0F * k, new float[]{0.0F, 1.0F}, new Color[]{new Color(255, 232, 80), new Color(255, 196, 20)}));
      g.fill(new Ellipse2D.Float(36.0F * k, 16.0F * k, 28.0F * k, 28.0F * k));
      g.setColor(Color.WHITE);
      g.fill(cloud(36.0F * k, 48.0F * k, 46.0F * k));
   }

   /** Notes: white page with a yellow top and ruled lines. */
   public static void notes(Graphics2D g, float s) {
      float k = s / 80.0F;
      g.setColor(new Color(252, 252, 250));
      g.fill(new Rectangle2D.Float(0.0F, 0.0F, s, s));
      vertical(g, 22.0F * k, new Color(255, 214, 10), new Color(252, 196, 0));
      g.setColor(new Color(252, 252, 250));
      g.fill(new Rectangle2D.Float(0.0F, 22.0F * k, s, s));
      g.setColor(new Color(200, 200, 204));

      for (int i = 0; i < 4; i++) {
         g.fill(new Rectangle2D.Float(0.0F, (36.0F + i * 11.0F) * k, s, 1.3F * k));
      }

      g.setColor(new Color(150, 150, 150));

      for (int i = 0; i < 8; i++) {
         g.fill(new Ellipse2D.Float((6.0F + i * 9.5F) * k, 26.0F * k, 2.4F * k, 2.4F * k));
      }
   }

   /** Calendar: today's weekday in red and the day number. */
   public static void calendar(Graphics2D g, float s) {
      float k = s / 80.0F;
      g.setColor(Color.WHITE);
      g.fill(new Rectangle2D.Float(0.0F, 0.0F, s, s));
      LocalDate today = LocalDate.now();
      String day = today.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.ENGLISH).toUpperCase();
      PhoneOS.Fonts f = PhoneOS.FONTS;
      Ui.center(g, f.semibold(13.0F * k), new Color(255, 59, 48), day, 40.0F * k, 21.0F * k);
      Ui.center(g, f.light(48.0F * k), new Color(20, 20, 20), String.valueOf(today.getDayOfMonth()), 40.0F * k, 66.0F * k);
   }

   /** App Store: blue tile with a white bag and a down arrow. */
   public static void store(Graphics2D g, float s) {
      vertical(g, s, new Color(24, 190, 250), new Color(18, 100, 240));
      float k = s / 80.0F;
      g.setColor(Color.WHITE);
      g.setStroke(stroke(4.0F * k));
      g.draw(Ui.arc(40.0F * k, 30.0F * k, 9.0F * k, 0.0F, 180.0F));
      g.fill(Ui.round(18.0F * k, 28.0F * k, 44.0F * k, 38.0F * k, 7.0F * k));
      g.setColor(new Color(22, 140, 245));
      g.setStroke(stroke(4.0F * k));
      g.draw(new Line2D.Float(40.0F * k, 36.0F * k, 40.0F * k, 56.0F * k));
      Path2D.Float arrow = new Path2D.Float();
      arrow.moveTo(32.0F * k, 49.0F * k);
      arrow.lineTo(40.0F * k, 57.0F * k);
      arrow.lineTo(48.0F * k, 49.0F * k);
      g.draw(arrow);
   }

   // ------------------------------------------------------------------ symbols

   public static Shape cloud(float cx, float cy, float w) {
      float u = w / 46.0F;
      Area a = new Area(Ui.round(cx - 23.0F * u, cy - 4.0F * u, 46.0F * u, 18.0F * u, 9.0F * u));
      a.add(new Area(new Ellipse2D.Float(cx - 17.0F * u, cy - 14.0F * u, 20.0F * u, 20.0F * u)));
      a.add(new Area(new Ellipse2D.Float(cx - 6.0F * u, cy - 21.0F * u, 26.0F * u, 26.0F * u)));
      return a;
   }

   public static final Glyph MAGNIFIER = (g, cx, cy, size, c) -> {
      float r = size * 0.36F;
      g.setColor(c);
      g.setStroke(stroke(size * 0.12F));
      g.draw(new Ellipse2D.Float(cx - r - size * 0.08F, cy - r - size * 0.08F, r * 2.0F, r * 2.0F));
      g.draw(new Line2D.Float(cx + r * 0.55F, cy + r * 0.55F, cx + size * 0.45F, cy + size * 0.45F));
   };
   public static final Glyph MIC = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.fill(Ui.round(cx - size * 0.18F, cy - size * 0.5F, size * 0.36F, size * 0.6F, size * 0.18F));
      g.setStroke(stroke(size * 0.09F));
      g.draw(Ui.arc(cx, cy - size * 0.05F, size * 0.32F, 180.0F, 180.0F));
      g.draw(new Line2D.Float(cx, cy + size * 0.27F, cx, cy + size * 0.48F));
   };
   public static final Glyph PLUS = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.setStroke(stroke(size * 0.12F));
      g.draw(new Line2D.Float(cx - size * 0.45F, cy, cx + size * 0.45F, cy));
      g.draw(new Line2D.Float(cx, cy - size * 0.45F, cx, cy + size * 0.45F));
   };
   public static final Glyph SUN = (g, cx, cy, size, c) -> {
      g.setColor(c);
      float r = size * 0.22F;
      g.fill(new Ellipse2D.Float(cx - r, cy - r, r * 2.0F, r * 2.0F));
      g.setStroke(stroke(size * 0.08F));

      for (int i = 0; i < 8; i++) {
         double a = i * Math.PI / 4.0;
         g.draw(new Line2D.Double(cx + Math.cos(a) * size * 0.34, cy + Math.sin(a) * size * 0.34, cx + Math.cos(a) * size * 0.48, cy + Math.sin(a) * size * 0.48));
      }
   };
   public static final Glyph MOON = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.fill(Ui.crescent(cx, cy, size * 0.42F));
   };
   public static final Glyph CLOUD = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.fill(cloud(cx, cy + size * 0.1F, size));
   };
   public static final Glyph RAIN = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.fill(cloud(cx, cy - size * 0.12F, size * 0.9F));
      g.setStroke(stroke(size * 0.07F));

      for (int i = -1; i <= 1; i++) {
         float x = cx + i * size * 0.22F;
         g.draw(new Line2D.Float(x, cy + size * 0.22F, x - size * 0.07F, cy + size * 0.42F));
      }
   };
   public static final Glyph SNOW = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.fill(cloud(cx, cy - size * 0.12F, size * 0.9F));

      for (int i = -1; i <= 1; i++) {
         float x = cx + i * size * 0.22F;
         g.fill(new Ellipse2D.Float(x - size * 0.05F, cy + size * 0.28F, size * 0.1F, size * 0.1F));
      }
   };
   public static final Glyph BOLT = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.fill(cloud(cx, cy - size * 0.14F, size * 0.9F));
      Path2D.Float p = new Path2D.Float();
      p.moveTo(cx + size * 0.02F, cy + size * 0.1F);
      p.lineTo(cx - size * 0.12F, cy + size * 0.32F);
      p.lineTo(cx, cy + size * 0.32F);
      p.lineTo(cx - size * 0.06F, cy + size * 0.5F);
      p.lineTo(cx + size * 0.14F, cy + size * 0.24F);
      p.lineTo(cx + size * 0.02F, cy + size * 0.24F);
      p.closePath();
      g.setColor(new Color(255, 214, 10));
      g.fill(p);
   };
   public static final Glyph LOCATION = (g, cx, cy, size, c) -> {
      g.setColor(c);
      Path2D.Float p = new Path2D.Float();
      p.moveTo(cx + size * 0.45F, cy - size * 0.45F);
      p.lineTo(cx - size * 0.45F, cy - size * 0.02F);
      p.lineTo(cx - size * 0.02F, cy + size * 0.02F);
      p.lineTo(cx + size * 0.02F, cy + size * 0.45F);
      p.closePath();
      g.fill(p);
   };
   public static final Glyph GLOBE = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.setStroke(stroke(size * 0.07F));
      float r = size * 0.42F;
      g.draw(new Ellipse2D.Float(cx - r, cy - r, r * 2.0F, r * 2.0F));
      g.draw(new Ellipse2D.Float(cx - r * 0.45F, cy - r, r * 0.9F, r * 2.0F));
      g.draw(new Line2D.Float(cx - r, cy, cx + r, cy));
   };
   public static final Glyph STOPWATCH = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.setStroke(stroke(size * 0.08F));
      float r = size * 0.38F;
      g.draw(new Ellipse2D.Float(cx - r, cy - r + size * 0.06F, r * 2.0F, r * 2.0F));
      g.draw(new Line2D.Float(cx, cy + size * 0.06F, cx, cy - size * 0.14F));
      g.draw(new Line2D.Float(cx - size * 0.1F, cy - size * 0.46F, cx + size * 0.1F, cy - size * 0.46F));
   };
   public static final Glyph TIMER = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.setStroke(stroke(size * 0.08F));
      float r = size * 0.42F;
      g.draw(Ui.arc(cx, cy, r, 100.0F, 330.0F));
      g.draw(new Line2D.Float(cx, cy, cx + size * 0.16F, cy - size * 0.16F));
   };
   public static final Glyph ALARM = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.setStroke(stroke(size * 0.08F));
      float r = size * 0.36F;
      g.draw(new Ellipse2D.Float(cx - r, cy - r + size * 0.05F, r * 2.0F, r * 2.0F));
      g.draw(new Line2D.Float(cx, cy + size * 0.05F, cx, cy - size * 0.15F));
      g.draw(new Line2D.Float(cx, cy + size * 0.05F, cx + size * 0.14F, cy + size * 0.12F));
      g.draw(Ui.arc(cx - size * 0.32F, cy - size * 0.32F, size * 0.12F, 30.0F, 120.0F));
      g.draw(Ui.arc(cx + size * 0.32F, cy - size * 0.32F, size * 0.12F, 30.0F, 120.0F));
   };
   public static final Glyph TODAY = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.fill(Ui.round(cx - size * 0.4F, cy - size * 0.42F, size * 0.8F, size * 0.36F, size * 0.08F));
      g.fill(Ui.round(cx - size * 0.4F, cy, size * 0.8F, size * 0.42F, size * 0.08F));
   };
   public static final Glyph ROCKET = (g, cx, cy, size, c) -> {
      g.setColor(c);
      Path2D.Float p = new Path2D.Float();
      p.moveTo(cx, cy - size * 0.48F);
      p.curveTo(cx + size * 0.22F, cy - size * 0.25F, cx + size * 0.16F, cy + size * 0.1F, cx + size * 0.12F, cy + size * 0.22F);
      p.lineTo(cx + size * 0.3F, cy + size * 0.42F);
      p.lineTo(cx - size * 0.3F, cy + size * 0.42F);
      p.lineTo(cx - size * 0.12F, cy + size * 0.22F);
      p.curveTo(cx - size * 0.16F, cy + size * 0.1F, cx - size * 0.22F, cy - size * 0.25F, cx, cy - size * 0.48F);
      g.fill(p);
   };
   public static final Glyph LAYERS = (g, cx, cy, size, c) -> {
      g.setColor(c);

      for (int i = 0; i < 3; i++) {
         float y = cy - size * 0.3F + i * size * 0.22F;
         Path2D.Float p = new Path2D.Float();
         p.moveTo(cx, y - size * 0.14F);
         p.lineTo(cx + size * 0.44F, y + size * 0.06F);
         p.lineTo(cx, y + size * 0.26F);
         p.lineTo(cx - size * 0.44F, y + size * 0.06F);
         p.closePath();
         g.fill(p);
      }
   };
   public static final Glyph PALETTE = (g, cx, cy, size, c) -> {
      g.setColor(c);
      Area a = new Area(new Ellipse2D.Float(cx - size * 0.44F, cy - size * 0.4F, size * 0.88F, size * 0.8F));
      a.subtract(new Area(new Ellipse2D.Float(cx + size * 0.04F, cy + size * 0.08F, size * 0.24F, size * 0.24F)));

      for (int i = 0; i < 3; i++) {
         double ang = Math.PI * (1.1 + i * 0.35);
         float x = (float)(cx + Math.cos(ang) * size * 0.24);
         float y = (float)(cy + Math.sin(ang) * size * 0.2);
         a.subtract(new Area(new Ellipse2D.Float(x - size * 0.07F, y - size * 0.07F, size * 0.14F, size * 0.14F)));
      }

      g.fill(a);
   };
   public static final Glyph HAND = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.fill(Ui.round(cx - size * 0.3F, cy - size * 0.08F, size * 0.56F, size * 0.52F, size * 0.18F));

      for (int i = 0; i < 4; i++) {
         float x = cx - size * 0.28F + i * size * 0.14F;
         float top = cy - size * (i == 0 || i == 3 ? 0.32F : 0.44F);
         g.fill(Ui.round(x, top, size * 0.11F, size * 0.5F, size * 0.055F));
      }

      g.fill(Ui.round(cx + size * 0.2F, cy - size * 0.02F, size * 0.26F, size * 0.11F, size * 0.055F));
   };
   public static final Glyph PLAY = (g, cx, cy, size, c) -> {
      g.setColor(c);
      Path2D.Float p = new Path2D.Float();
      p.moveTo(cx - size * 0.28F, cy - size * 0.38F);
      p.lineTo(cx + size * 0.38F, cy);
      p.lineTo(cx - size * 0.28F, cy + size * 0.38F);
      p.closePath();
      g.fill(p);
   };
   public static final Glyph INFO = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.fill(new Ellipse2D.Float(cx - size * 0.07F, cy - size * 0.36F, size * 0.14F, size * 0.14F));
      g.fill(Ui.round(cx - size * 0.06F, cy - size * 0.12F, size * 0.12F, size * 0.46F, size * 0.04F));
   };
   public static final Glyph PHOTO = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.setStroke(stroke(size * 0.08F));
      g.draw(Ui.round(cx - size * 0.44F, cy - size * 0.34F, size * 0.88F, size * 0.68F, size * 0.1F));
      Path2D.Float p = new Path2D.Float();
      p.moveTo(cx - size * 0.36F, cy + size * 0.24F);
      p.lineTo(cx - size * 0.1F, cy - size * 0.04F);
      p.lineTo(cx + size * 0.08F, cy + size * 0.14F);
      p.lineTo(cx + size * 0.18F, cy + size * 0.04F);
      p.lineTo(cx + size * 0.36F, cy + size * 0.24F);
      p.closePath();
      g.fill(p);
      g.fill(new Ellipse2D.Float(cx + size * 0.1F, cy - size * 0.24F, size * 0.14F, size * 0.14F));
   };
   public static final Glyph FLIP = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.setStroke(stroke(size * 0.08F));
      g.draw(Ui.arc(cx, cy, size * 0.36F, 20.0F, 150.0F));
      g.draw(Ui.arc(cx, cy, size * 0.36F, 200.0F, 150.0F));
      Path2D.Float a = new Path2D.Float();
      a.moveTo(cx + size * 0.22F, cy - size * 0.12F);
      a.lineTo(cx + size * 0.34F, cy + size * 0.02F);
      a.lineTo(cx + size * 0.46F, cy - size * 0.12F);
      g.draw(a);
      Path2D.Float b = new Path2D.Float();
      b.moveTo(cx - size * 0.22F, cy + size * 0.12F);
      b.lineTo(cx - size * 0.34F, cy - size * 0.02F);
      b.lineTo(cx - size * 0.46F, cy + size * 0.12F);
      g.draw(b);
   };
   public static final Glyph COMPOSE = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.setStroke(stroke(size * 0.08F));
      g.draw(Ui.round(cx - size * 0.42F, cy - size * 0.34F, size * 0.72F, size * 0.76F, size * 0.12F));
      g.setStroke(stroke(size * 0.1F));
      g.draw(new Line2D.Float(cx - size * 0.08F, cy + size * 0.1F, cx + size * 0.42F, cy - size * 0.42F));
   };
   public static final Glyph GRID = (g, cx, cy, size, c) -> {
      g.setColor(c);

      for (int r = 0; r < 2; r++) {
         for (int k = 0; k < 2; k++) {
            g.fill(Ui.round(cx - size * 0.4F + k * size * 0.44F, cy - size * 0.4F + r * size * 0.44F, size * 0.36F, size * 0.36F, size * 0.08F));
         }
      }
   };
   public static final Glyph LIST = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.setStroke(stroke(size * 0.08F));

      for (int i = -1; i <= 1; i++) {
         float y = cy + i * size * 0.3F;
         g.fill(new Ellipse2D.Float(cx - size * 0.46F, y - size * 0.06F, size * 0.12F, size * 0.12F));
         g.draw(new Line2D.Float(cx - size * 0.2F, y, cx + size * 0.46F, y));
      }
   };
   public static final Glyph WALLPAPER = (g, cx, cy, size, c) -> {
      g.setColor(c);
      Area a = new Area(Ui.round(cx - size * 0.3F, cy - size * 0.44F, size * 0.6F, size * 0.88F, size * 0.12F));
      a.subtract(new Area(new Ellipse2D.Float(cx - size * 0.08F, cy - size * 0.2F, size * 0.42F, size * 0.42F)));
      g.fill(a);
   };
   public static final Glyph VIDEO = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.fill(Ui.round(cx - size * 0.46F, cy - size * 0.28F, size * 0.6F, size * 0.56F, size * 0.12F));
      Path2D.Float p = new Path2D.Float();
      p.moveTo(cx + size * 0.18F, cy - size * 0.06F);
      p.lineTo(cx + size * 0.46F, cy - size * 0.24F);
      p.lineTo(cx + size * 0.46F, cy + size * 0.24F);
      p.lineTo(cx + size * 0.18F, cy + size * 0.06F);
      p.closePath();
      g.fill(p);
   };
   public static final Glyph CHEVRON_RIGHT = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.setStroke(stroke(size * 0.14F));
      Path2D.Float p = new Path2D.Float();
      p.moveTo(cx - size * 0.15F, cy - size * 0.35F);
      p.lineTo(cx + size * 0.2F, cy);
      p.lineTo(cx - size * 0.15F, cy + size * 0.35F);
      g.draw(p);
   };
   public static final Glyph CHEVRON_LEFT = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.setStroke(stroke(size * 0.14F));
      Path2D.Float p = new Path2D.Float();
      p.moveTo(cx + size * 0.15F, cy - size * 0.35F);
      p.lineTo(cx - size * 0.2F, cy);
      p.lineTo(cx + size * 0.15F, cy + size * 0.35F);
      g.draw(p);
   };
   public static final Glyph TRASH = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.setStroke(stroke(size * 0.08F));
      g.draw(new Line2D.Float(cx - size * 0.4F, cy - size * 0.3F, cx + size * 0.4F, cy - size * 0.3F));
      g.draw(new Line2D.Float(cx - size * 0.12F, cy - size * 0.42F, cx + size * 0.12F, cy - size * 0.42F));
      Path2D.Float p = new Path2D.Float();
      p.moveTo(cx - size * 0.3F, cy - size * 0.3F);
      p.lineTo(cx - size * 0.24F, cy + size * 0.44F);
      p.lineTo(cx + size * 0.24F, cy + size * 0.44F);
      p.lineTo(cx + size * 0.3F, cy - size * 0.3F);
      g.draw(p);
   };

   // ------------------------------------------------------------------ calls and chat (our own drawings)

   /** Handset shape centered on (cx, cy), about `size` long, tilted like a phone held to the ear. */
   static Shape handset(float cx, float cy, float size) {
      float u = size / 100.0F;
      Path2D.Float p = new Path2D.Float();
      // Earpiece (top left), a curved grip, mouthpiece (bottom right).
      p.moveTo(-50 * u, -30 * u);
      p.curveTo(-50 * u, -44 * u, -40 * u, -50 * u, -30 * u, -50 * u);
      p.lineTo(-14 * u, -46 * u);
      p.lineTo(-8 * u, -24 * u);
      p.lineTo(-22 * u, -14 * u);
      p.curveTo(-16 * u, 2 * u, -2 * u, 16 * u, 14 * u, 22 * u);
      p.lineTo(24 * u, 8 * u);
      p.lineTo(46 * u, 14 * u);
      p.lineTo(50 * u, 30 * u);
      p.curveTo(50 * u, 40 * u, 44 * u, 50 * u, 30 * u, 50 * u);
      p.curveTo(-12 * u, 48 * u, -48 * u, 12 * u, -50 * u, -30 * u);
      p.closePath();
      return AffineTransform.getTranslateInstance(cx, cy).createTransformedShape(p);
   }

   /** Phone: a white handset on a teal-to-green diagonal. */
   public static void phone(Graphics2D g, float s) {
      g.setPaint(new GradientPaint(0.0F, 0.0F, new Color(64, 222, 160), s, s, new Color(18, 170, 96)));
      g.fill(new Rectangle2D.Float(0.0F, 0.0F, s, s));
      g.setColor(Color.WHITE);
      g.fill(handset(s * 0.5F, s * 0.5F, s * 0.52F));
   }

   /** Contacts: a person on a soft grey card with coloured index tabs down the right edge. */
   public static void contacts(Graphics2D g, float s) {
      g.setPaint(new GradientPaint(0.0F, 0.0F, new Color(246, 246, 248), 0.0F, s, new Color(214, 214, 220)));
      g.fill(new Rectangle2D.Float(0.0F, 0.0F, s, s));
      Color[] tabs = {new Color(255, 94, 87), new Color(255, 189, 46), new Color(52, 199, 89), new Color(10, 132, 255)};
      for (int i = 0; i < tabs.length; i++) {
         g.setColor(tabs[i]);
         g.fill(new RoundRectangle2D.Float(s * 0.84F, s * (0.2F + i * 0.16F), s * 0.1F, s * 0.12F, s * 0.04F, s * 0.04F));
      }

      g.setColor(new Color(142, 142, 150));
      g.fill(new Ellipse2D.Float(s * 0.31F, s * 0.2F, s * 0.3F, s * 0.3F));
      g.fill(new Ellipse2D.Float(s * 0.18F, s * 0.54F, s * 0.56F, s * 0.5F));
   }

   /** Messages: two overlapping speech bubbles on a sky-to-indigo gradient. */
   public static void messages(Graphics2D g, float s) {
      float k = s / 80.0F;
      g.setPaint(new GradientPaint(0.0F, 0.0F, new Color(92, 190, 255), 0.0F, s, new Color(70, 96, 235)));
      g.fill(new Rectangle2D.Float(0.0F, 0.0F, s, s));
      g.setColor(new Color(255, 255, 255, 150));
      g.fill(bubble(30.0F * k, 46.0F * k, 40.0F * k, 28.0F * k, false));
      g.setColor(Color.WHITE);
      g.fill(bubble(46.0F * k, 32.0F * k, 46.0F * k, 32.0F * k, true));
   }

   /** Rounded bubble centered on (cx, cy) with a small tail at a bottom corner. */
   static Shape bubble(float cx, float cy, float w, float h, boolean tailRight) {
      Area a = new Area(new RoundRectangle2D.Float(cx - w / 2, cy - h / 2, w, h, h * 0.9F, h * 0.9F));
      Path2D.Float t = new Path2D.Float();
      float bx = tailRight ? cx + w * 0.22F : cx - w * 0.22F;
      float tip = tailRight ? cx + w * 0.42F : cx - w * 0.42F;
      t.moveTo(bx - w * 0.12F, cy + h * 0.3F);
      t.lineTo(tip, cy + h * 0.62F);
      t.lineTo(bx + w * 0.12F, cy + h * 0.3F);
      t.closePath();
      a.add(new Area(t));
      return a;
   }

   public static final Glyph HANDSET = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.fill(handset(cx, cy, size));
   };
   public static final Glyph HANDSET_DOWN = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.fill(AffineTransform.getRotateInstance(Math.toRadians(135.0), cx, cy).createTransformedShape(handset(cx, cy, size)));
   };
   public static final Glyph BUBBLE = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.fill(bubble(cx, cy - size * 0.05F, size, size * 0.72F, false));
   };
   public static final Glyph CLOCK_SMALL = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.setStroke(stroke(size * 0.09F));
      g.draw(new Ellipse2D.Float(cx - size * 0.45F, cy - size * 0.45F, size * 0.9F, size * 0.9F));
      g.draw(new Line2D.Float(cx, cy, cx, cy - size * 0.28F));
      g.draw(new Line2D.Float(cx, cy, cx + size * 0.2F, cy + size * 0.08F));
   };
   public static final Glyph PERSON = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.fill(new Ellipse2D.Float(cx - size * 0.2F, cy - size * 0.48F, size * 0.4F, size * 0.4F));
      g.fill(new Ellipse2D.Float(cx - size * 0.42F, cy + size * 0.0F, size * 0.84F, size * 0.9F));
   };
   public static final Glyph SPEAKER = (g, cx, cy, size, c) -> {
      g.setColor(c);
      Path2D.Float p = new Path2D.Float();
      p.moveTo(cx - size * 0.45F, cy - size * 0.15F);
      p.lineTo(cx - size * 0.25F, cy - size * 0.15F);
      p.lineTo(cx + size * 0.02F, cy - size * 0.4F);
      p.lineTo(cx + size * 0.02F, cy + size * 0.4F);
      p.lineTo(cx - size * 0.25F, cy + size * 0.15F);
      p.lineTo(cx - size * 0.45F, cy + size * 0.15F);
      p.closePath();
      g.fill(p);
      g.setStroke(stroke(size * 0.08F));
      g.draw(Ui.arc(cx + size * 0.05F, cy, size * 0.22F, -50.0F, 100.0F));
      g.draw(Ui.arc(cx + size * 0.05F, cy, size * 0.4F, -50.0F, 100.0F));
   };
   public static final Glyph SHIELD = (g, cx, cy, size, c) -> {
      g.setColor(c);
      Path2D.Float p = new Path2D.Float();
      p.moveTo(cx, cy - size * 0.5F);
      p.lineTo(cx + size * 0.4F, cy - size * 0.34F);
      p.curveTo(cx + size * 0.4F, cy + size * 0.1F, cx + size * 0.2F, cy + size * 0.36F, cx, cy + size * 0.5F);
      p.curveTo(cx - size * 0.2F, cy + size * 0.36F, cx - size * 0.4F, cy + size * 0.1F, cx - size * 0.4F, cy - size * 0.34F);
      p.closePath();
      g.fill(p);
   };

   /** Unused helper kept for apps that want a plain rounded card. */
   public static RoundRectangle2D.Float card(float x, float y, float w, float h, float r) {
      return new RoundRectangle2D.Float(x, y, w, h, r * 2.0F, r * 2.0F);
   }
}
