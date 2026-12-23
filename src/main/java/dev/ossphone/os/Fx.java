package dev.ossphone.os;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** Small things that fly about for a moment on a game's flat picture: sparks, rings, chips, trails, paper. */
public final class Fx {
   private static final int MOST = 360;
   private static final Color[] PAPER = {new Color(0xFFD257), new Color(0xFF6B5E), new Color(0x5EC8FF), new Color(0x7FE0A0), new Color(0xC79BFF), Color.WHITE};

   private enum Kind { DOT, CHIP, RING, STREAK, PAPER, TEXT }

   private static final class Bit {
      Kind kind;
      long from;
      float life;
      float x;
      float y;
      float vx;
      float vy;
      float falls;
      float slows = 0.001F;
      float size;
      float to;
      float turn;
      float spin;
      Color color;
      String text;
   }

   private final List<Bit> bits = new ArrayList<>();

   private Bit add(Kind kind, double wait, double life, double x, double y, double size, Color color) {
      Bit b = new Bit();
      b.kind = kind;
      b.from = System.nanoTime() + (long)(wait * 1.0E9);
      b.life = (float)life;
      b.x = (float)x;
      b.y = (float)y;
      b.size = (float)size;
      b.color = color;
      if (this.bits.size() < MOST) {
         this.bits.add(b);
      }

      return b;
   }

   private static double any(double from, double to) {
      return from + ThreadLocalRandom.current().nextDouble() * (to - from);
   }

   /** Glowing points that fly apart and go out. */
   public synchronized void sparks(double wait, double x, double y, int count, double speed, double size, Color... colors) {
      for (int i = 0; i < count; i++) {
         double a = any(0.0, Math.PI * 2.0);
         double v = any(0.25, 1.0) * speed;
         Bit b = this.add(Kind.DOT, wait, any(0.3, 0.65), x, y, any(0.5, 1.0) * size, colors[i % colors.length]);
         b.vx = (float)(Math.cos(a) * v);
         b.vy = (float)(Math.sin(a) * v);
         b.slows = 4.5F;
      }
   }

   /** Splinters that are thrown up and fall. */
   public synchronized void chips(double wait, double x, double y, int count, double speed, double size, Color... colors) {
      for (int i = 0; i < count; i++) {
         Bit b = this.add(Kind.CHIP, wait, any(0.45, 0.85), x + any(-8.0, 8.0), y + any(-8.0, 8.0), any(0.45, 1.0) * size, colors[i % colors.length]);
         b.vx = (float)any(-speed, speed);
         b.vy = (float)any(-speed * 1.3, -speed * 0.2);
         b.falls = (float)(speed * 4.2);
         b.turn = (float)any(0.0, 6.0);
         b.spin = (float)any(-12.0, 12.0);
      }
   }

   public synchronized void ring(double wait, double x, double y, double from, double to, double life, Color color) {
      this.add(Kind.RING, wait, life, x, y, from, color).to = (float)to;
   }

   /** Where something went by quickly. */
   public synchronized void streak(double x, double y, double x2, double y2, double width, Color color) {
      Bit b = this.add(Kind.STREAK, 0.0, 0.2, x, y, width, color);
      b.vx = (float)x2;
      b.vy = (float)y2;
   }

   /** A word that rises and fades. */
   public synchronized void text(double wait, double x, double y, String text, Color color) {
      this.add(Kind.TEXT, wait, 0.95, x, y, 1.0, color).text = text;
   }

   /** Coloured paper from above, all over a screen this big. */
   public synchronized void paper(double w, double h) {
      for (int i = 0; i < 110; i++) {
         Bit b = this.add(Kind.PAPER, any(0.0, 0.9), any(2.2, 3.4), any(0.0, w), any(-50.0, -10.0), any(8.0, 14.0), PAPER[i % PAPER.length]);
         b.vx = (float)any(-40.0, 40.0);
         b.vy = (float)(h * any(0.3, 0.5));
         b.turn = (float)any(0.0, 6.0);
         b.spin = (float)any(3.0, 9.0);
      }
   }

   public synchronized boolean busy() {
      return !this.bits.isEmpty();
   }

   public synchronized void clear() {
      this.bits.clear();
   }

   /** {@code font}: for words; may be null where there are none. */
   public synchronized void draw(Graphics2D g, Font font) {
      if (this.bits.isEmpty()) {
         return;
      }

      long now = System.nanoTime();
      this.bits.removeIf(b -> (now - b.from) / 1.0E9 >= b.life);
      Composite full = g.getComposite();
      AffineTransform at = g.getTransform();
      for (Bit b : this.bits) {
         float t = (now - b.from) / 1.0E9F;
         if (t < 0.0F) {
            continue;
         }

         float p = t / b.life;
         float far = (1.0F - (float)Math.exp(-b.slows * t)) / b.slows;
         float x = b.x + b.vx * far;
         float y = b.y + b.vy * far + b.falls * t * t * 0.5F;
         float alpha = b.kind == Kind.PAPER || b.kind == Kind.CHIP || b.kind == Kind.TEXT ? Math.min(1.0F, (1.0F - p) * 3.0F) : 1.0F - p;
         g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0.0F, Math.min(1.0F, alpha))));
         g.setColor(b.color);
         switch (b.kind) {
            case DOT -> {
               float r = b.size * (1.0F - p * 0.6F);
               g.fill(new Ellipse2D.Float(x - r, y - r, r * 2.0F, r * 2.0F));
            }
            case RING -> {
               float r = b.size + (b.to - b.size) * out(p);
               g.setStroke(new BasicStroke(1.0F + 4.0F * (1.0F - p)));
               g.draw(new Ellipse2D.Float(b.x - r, b.y - r, r * 2.0F, r * 2.0F));
            }
            case STREAK -> {
               g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (1.0F - p) * 0.34F));
               g.setStroke(new BasicStroke(b.size * (1.0F - p * 0.5F), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
               g.draw(new Line2D.Float(b.x, b.y, b.vx, b.vy));
            }
            case TEXT -> {
               float k = 1.0F + 0.5F * (float)Math.exp(-t * 14.0F);
               g.translate(b.x, b.y - 34.0F * out(p));
               g.scale(k, k);
               Ui.center(g, font, b.color, b.text, 0.0F, 0.0F);
               g.setTransform(at);
            }
            case CHIP, PAPER -> {
               float turn = b.turn + b.spin * t;
               // Paper turns over as it falls, and sways.
               float h = b.kind == Kind.PAPER ? b.size * (0.12F + 0.55F * Math.abs((float)Math.cos(turn))) : b.size * 0.7F;
               g.translate(b.kind == Kind.PAPER ? x + Math.sin(turn * 0.5F) * 14.0 : x, y);
               g.rotate(turn * 0.6F);
               g.fill(new Rectangle2D.Float(-b.size * 0.5F, -h * 0.5F, b.size, h));
               g.setTransform(at);
            }
         }
      }

      g.setComposite(full);
   }

   // ------------------------------------------------------------ how things come and go

   /** Quick at first, then slower; {@code t} from 0 to 1. */
   public static float out(double t) {
      double k = 1.0 - Math.max(0.0, Math.min(1.0, t));
      return (float)(1.0 - k * k * k);
   }

   /** A little too far, and back. */
   public static float over(double t) {
      double k = Math.max(0.0, Math.min(1.0, t)) - 1.0;
      return (float)(1.0 + 2.4 * k * k * k + 1.4 * k * k);
   }

   /** Seconds since then. */
   public static double since(long nanos) {
      return (System.nanoTime() - nanos) / 1.0E9;
   }
}
