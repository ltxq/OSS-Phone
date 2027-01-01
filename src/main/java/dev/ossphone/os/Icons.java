package dev.ossphone.os;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;

/** Small line symbols, all drawn in code (our own designs). The app icons are in {@link dev.ossphone.os.icons.AppIcons}. */
public final class Icons {
   private Icons() {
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
   /** An arrow back to the left, and round. */
   public static final Glyph REPLY = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.setStroke(stroke(size * 0.11F));
      Path2D.Float p = new Path2D.Float();
      p.moveTo(cx - size * 0.1F, cy - size * 0.38F);
      p.lineTo(cx - size * 0.42F, cy - size * 0.08F);
      p.lineTo(cx - size * 0.1F, cy + size * 0.22F);
      g.draw(p);
      Path2D.Float q = new Path2D.Float();
      q.moveTo(cx - size * 0.4F, cy - size * 0.08F);
      q.lineTo(cx + size * 0.1F, cy - size * 0.08F);
      q.quadTo(cx + size * 0.42F, cy - size * 0.06F, cx + size * 0.42F, cy + size * 0.36F);
      g.draw(q);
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
   /** A letter A made of dots. */
   public static final Glyph LETTERS = (g, cx, cy, size, c) -> {
      g.setColor(c);
      String[] rows = {".###.", "#...#", "#...#", "#####", "#...#", "#...#", "#...#"};
      float dot = size * 0.86F / 7.0F;
      for (int y = 0; y < 7; y++) {
         for (int x = 0; x < 5; x++) {
            if (rows[y].charAt(x) == '#') {
               g.fill(new java.awt.geom.Rectangle2D.Float(cx + (x - 2.5F) * dot, cy + (y - 3.5F) * dot, dot + 0.2F, dot + 0.2F));
            }
         }
      }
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
   public static final Glyph SHARE = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.setStroke(stroke(size * 0.085F));
      Path2D.Float box = new Path2D.Float();
      box.moveTo(cx - size * 0.16F, cy - size * 0.1F);
      box.lineTo(cx - size * 0.34F, cy - size * 0.1F);
      box.lineTo(cx - size * 0.34F, cy + size * 0.46F);
      box.lineTo(cx + size * 0.34F, cy + size * 0.46F);
      box.lineTo(cx + size * 0.34F, cy - size * 0.1F);
      box.lineTo(cx + size * 0.16F, cy - size * 0.1F);
      g.draw(box);
      g.draw(new Line2D.Float(cx, cy + size * 0.2F, cx, cy - size * 0.46F));
      Path2D.Float tip = new Path2D.Float();
      tip.moveTo(cx - size * 0.17F, cy - size * 0.3F);
      tip.lineTo(cx, cy - size * 0.47F);
      tip.lineTo(cx + size * 0.17F, cy - size * 0.3F);
      g.draw(tip);
   };
   /** A map pin; its tip is at the bottom, half a size below the middle. */
   public static final Glyph PIN = (g, cx, cy, size, c) -> {
      g.setColor(c);
      Path2D.Float p = new Path2D.Float();
      p.moveTo(cx, cy + size * 0.5F);
      p.curveTo(cx - size * 0.1F, cy + size * 0.22F, cx - size * 0.34F, cy + size * 0.1F, cx - size * 0.34F, cy - size * 0.16F);
      p.curveTo(cx - size * 0.34F, cy - size * 0.6F, cx + size * 0.34F, cy - size * 0.6F, cx + size * 0.34F, cy - size * 0.16F);
      p.curveTo(cx + size * 0.34F, cy + size * 0.1F, cx + size * 0.1F, cy + size * 0.22F, cx, cy + size * 0.5F);
      p.closePath();
      g.fill(p);
      g.setColor(Color.WHITE);
      g.fill(new Ellipse2D.Float(cx - size * 0.13F, cy - size * 0.29F, size * 0.26F, size * 0.26F));
   };
   public static final Glyph COPY = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.setStroke(stroke(size * 0.085F));
      g.draw(Ui.round(cx - size * 0.16F, cy - size * 0.16F, size * 0.54F, size * 0.6F, size * 0.1F));
      Path2D.Float p = new Path2D.Float();
      p.moveTo(cx - size * 0.32F, cy + size * 0.18F);
      p.lineTo(cx - size * 0.38F, cy + size * 0.18F);
      p.lineTo(cx - size * 0.38F, cy - size * 0.42F);
      p.lineTo(cx + size * 0.16F, cy - size * 0.42F);
      p.lineTo(cx + size * 0.16F, cy - size * 0.32F);
      g.draw(p);
   };
   public static final Glyph FOLDER = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.setStroke(stroke(size * 0.085F));
      Path2D.Float p = new Path2D.Float();
      p.moveTo(cx - size * 0.44F, cy + size * 0.34F);
      p.lineTo(cx - size * 0.44F, cy - size * 0.34F);
      p.lineTo(cx - size * 0.1F, cy - size * 0.34F);
      p.lineTo(cx, cy - size * 0.2F);
      p.lineTo(cx + size * 0.44F, cy - size * 0.2F);
      p.lineTo(cx + size * 0.44F, cy + size * 0.34F);
      p.closePath();
      g.draw(p);
   };
   /** A drawing pin: stays at the top. */
   public static final Glyph TACK = (g, cx, cy, size, c) -> {
      g.setColor(c);
      Path2D.Float p = new Path2D.Float();
      p.moveTo(cx - size * 0.2F, cy - size * 0.46F);
      p.lineTo(cx + size * 0.2F, cy - size * 0.46F);
      p.lineTo(cx + size * 0.14F, cy - size * 0.1F);
      p.lineTo(cx + size * 0.32F, cy + size * 0.12F);
      p.lineTo(cx - size * 0.32F, cy + size * 0.12F);
      p.lineTo(cx - size * 0.14F, cy - size * 0.1F);
      p.closePath();
      g.fill(p);
      g.setStroke(stroke(size * 0.085F));
      g.draw(new Line2D.Float(cx, cy + size * 0.12F, cx, cy + size * 0.46F));
   };
   public static final Glyph HEART = (g, cx, cy, size, c) -> {
      g.setColor(c);
      Path2D.Float p = new Path2D.Float();
      p.moveTo(cx, cy + size * 0.42F);
      p.curveTo(cx - size * 0.7F, cy - size * 0.05F, cx - size * 0.42F, cy - size * 0.56F, cx, cy - size * 0.2F);
      p.curveTo(cx + size * 0.42F, cy - size * 0.56F, cx + size * 0.7F, cy - size * 0.05F, cx, cy + size * 0.42F);
      p.closePath();
      g.fill(p);
   };
   public static final Glyph CHECK = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.setStroke(stroke(size * 0.12F));
      g.draw(new Line2D.Float(cx - size * 0.32F, cy + size * 0.02F, cx - size * 0.08F, cy + size * 0.26F));
      g.draw(new Line2D.Float(cx - size * 0.08F, cy + size * 0.26F, cx + size * 0.34F, cy - size * 0.26F));
   };
   public static final Glyph LOCK = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.setStroke(new BasicStroke(size * 0.1F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.draw(new java.awt.geom.Arc2D.Float(cx - size * 0.2F, cy - size * 0.42F, size * 0.4F, size * 0.5F, 0.0F, 180.0F, java.awt.geom.Arc2D.OPEN));
      g.fill(new java.awt.geom.RoundRectangle2D.Float(cx - size * 0.32F, cy - size * 0.14F, size * 0.64F, size * 0.52F, size * 0.16F, size * 0.16F));
   };
   public static final Glyph BLOCK = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.setStroke(stroke(size * 0.085F));
      g.draw(new Ellipse2D.Float(cx - size * 0.42F, cy - size * 0.42F, size * 0.84F, size * 0.84F));
      g.draw(new Line2D.Float(cx - size * 0.29F, cy - size * 0.29F, cx + size * 0.29F, cy + size * 0.29F));
   };
   /** Back to how it was. */
   public static final Glyph BACK = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.setStroke(stroke(size * 0.085F));
      g.draw(new java.awt.geom.Arc2D.Float(cx - size * 0.36F, cy - size * 0.3F, size * 0.72F, size * 0.72F, 120.0F, -270.0F, java.awt.geom.Arc2D.OPEN));
      g.draw(new Line2D.Float(cx - size * 0.2F, cy - size * 0.25F, cx - size * 0.16F, cy - size * 0.46F));
      g.draw(new Line2D.Float(cx - size * 0.2F, cy - size * 0.25F, cx + size * 0.02F, cy - size * 0.18F));
   };
   /** Three dots: more can be done. */
   public static final Glyph MORE = (g, cx, cy, size, c) -> {
      g.setColor(c);
      for (int i = -1; i <= 1; i++) {
         g.fill(new Ellipse2D.Float(cx + i * size * 0.32F - size * 0.09F, cy - size * 0.09F, size * 0.18F, size * 0.18F));
      }
   };
   public static final Glyph ARROW_UP = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.setStroke(stroke(size * 0.1F));
      g.draw(new Line2D.Float(cx, cy - size * 0.36F, cx, cy + size * 0.36F));
      g.draw(new Line2D.Float(cx, cy - size * 0.36F, cx - size * 0.26F, cy - size * 0.08F));
      g.draw(new Line2D.Float(cx, cy - size * 0.36F, cx + size * 0.26F, cy - size * 0.08F));
   };
   public static final Glyph ARROW_DOWN = (g, cx, cy, size, c) -> {
      AffineTransform t = g.getTransform();
      g.rotate(Math.PI, cx, cy);
      ARROW_UP.draw(g, cx, cy, size, c);
      g.setTransform(t);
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
