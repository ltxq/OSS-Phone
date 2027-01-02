package dev.ossphone.os.apps;

import dev.ossphone.beat.Mod;
import dev.ossphone.beat.Mods;
import dev.ossphone.beat.Play;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Composite;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;

/** What mods lay over the lanes of NiaMania so that less is seen. It follows the player's row, and never jumps. */
final class BeatVeil {
   private static final Color NIGHT = new Color(8, 3, 13);
   private static final Color CLOTH = new Color(0x6A2F8F);
   private static final Color FOLD = new Color(0x2A103B);
   private static final Color HEM = new Color(0xFF3D7F);
   private static final float SOFT_EDGE = 96.0F;
   private static final int STEPS = 12;
   private static final int PLEATS = 6;
   /** The part of the way to the line that is covered, how high the strip of light is, and how far the blinds are closed. */
   private double part;
   private double strip;
   private double shut;
   private double pull;
   private long at;

   void reset() {
      this.at = 0L;
   }

   static boolean any(Mods m) {
      return m.has(Mod.HIDDEN) || m.has(Mod.FADE_IN) || m.has(Mod.COVER) || m.has(Mod.FLASHLIGHT) || m.has(Mod.BLINDS);
   }

   private void step(Mods m, int combo) {
      double part = m.has(Mod.COVER) ? m.amount(Mod.COVER) / 100.0 : 0.21 + Math.min(480, combo) * 0.00065;
      double strip = combo >= 200 ? 200.0 : combo >= 100 ? 260.0 : 330.0;
      double shut = Math.max(0.0, Math.min(1.0, (combo - 10) / 90.0));
      long now = System.nanoTime();
      if (this.at == 0L) {
         this.part = part;
         this.strip = strip;
         this.shut = shut;
         this.pull = 0.0;
      } else {
         double dt = Math.min(0.1, (now - this.at) / 1.0E9);
         double k = 1.0 - Math.exp(-dt * 5.0);
         this.part += (part - this.part) * k;
         this.strip += (strip - this.strip) * k;
         // A spring: they fly open, swing a little and come to rest.
         for (double left = dt; left > 0.0; left -= 0.004) {
            double d = Math.min(0.004, left);
            this.pull += ((shut - this.shut) * 130.0 - this.pull * 12.0) * d;
            this.shut += this.pull * d;
         }
      }

      this.at = now;
   }

   /** @param back what lies behind the lanes, as large as the screen's dots */
   void draw(Graphics2D g, Play p, BufferedImage back, float left, float right, float line) {
      Mods m = p.mods;
      if (!any(m)) {
         return;
      }

      this.step(m, p.combo);
      float far = line * (float)this.part;
      if (m.has(Mod.HIDDEN)) {
         for (int i = 0; i < STEPS; i++) {
            float y = line - far - SOFT_EDGE + i * SOFT_EDGE / STEPS;
            strip(g, back, left, right, y, SOFT_EDGE / STEPS, (i + 1.0F) / (STEPS + 1.0F));
         }

         strip(g, back, left, right, line - far, PhoneOS.H - line + far, 1.0F);
      } else if (m.has(Mod.FADE_IN) || m.has(Mod.COVER)) {
         strip(g, back, left, right, 0.0F, far, 1.0F);
         for (int i = 0; i < STEPS; i++) {
            strip(g, back, left, right, far + i * SOFT_EDGE / STEPS, SOFT_EDGE / STEPS, 1.0F - (i + 1.0F) / (STEPS + 1.0F));
         }
      }

      if (m.has(Mod.FLASHLIGHT)) {
         float half = (float)this.strip * 0.5F;
         float mid = line * 0.52F;
         Color none = Ui.alpha(NIGHT, 0);
         g.setColor(NIGHT);
         g.fill(new Rectangle2D.Float(left, 0.0F, right - left, mid - half));
         g.fill(new Rectangle2D.Float(left, mid + half, right - left, PhoneOS.H - mid - half));
         g.setPaint(new GradientPaint(0.0F, mid - half, NIGHT, 0.0F, mid - half + 70.0F, none));
         g.fill(new Rectangle2D.Float(left, mid - half, right - left, 70.0F));
         g.setPaint(new GradientPaint(0.0F, mid + half - 70.0F, none, 0.0F, mid + half, NIGHT));
         g.fill(new Rectangle2D.Float(left, mid + half - 70.0F, right - left, 70.0F));
      } else if (m.has(Mod.BLINDS)) {
         float half = (right - left) * 0.5F;
         // Open, they still hang at the sides.
         float w = Math.min(half, 9.0F + (half - 9.0F) * (float)Math.max(-0.1, this.shut));
         curtain(g, left, w, line);
         curtain(g, right, -w, line);
      }
   }

   /** Less than 0: from the right. */
   private static void curtain(Graphics2D g, float x, float w, float line) {
      float each = w / PLEATS;
      for (int i = 0; i < PLEATS; i++) {
         float from = x + i * each;
         g.setPaint(new GradientPaint(from, 0.0F, FOLD, from + each * 0.5F, 0.0F, CLOTH, true));
         g.fill(new Rectangle2D.Float(Math.min(from, from + each) - 0.3F, 0.0F, Math.abs(each) + 0.6F, line));
      }

      g.setColor(HEM);
      g.fill(new Rectangle2D.Float(w > 0.0F ? x + w - 4.0F : x + w, 0.0F, 4.0F, line));
   }

   /** What is behind comes to the front there. */
   private static void strip(Graphics2D g, BufferedImage back, float left, float right, float y, float h, float a) {
      AffineTransform at = g.getTransform();
      Composite was = g.getComposite();
      g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, a));
      double k = (double)back.getHeight() / PhoneOS.H;
      int from = Math.max(0, (int)Math.round(y * k));
      int to = Math.min(back.getHeight(), (int)Math.round((y + h) * k));
      int x0 = Math.max(0, (int)Math.floor(left * k));
      int x1 = Math.min(back.getWidth(), (int)Math.ceil(right * k));
      if (to > from && x1 > x0) {
         BufferedImage part = back.getSubimage(x0, from, x1 - x0, to - from);
         if (at.getShearX() == 0.0 && at.getShearY() == 0.0) {
            g.setTransform(AffineTransform.getTranslateInstance(at.getTranslateX(), at.getTranslateY()));
            g.drawImage(part, x0, from, null);
            g.setTransform(at);
         } else {
            AffineTransform turned = new AffineTransform(1.0 / k, 0.0, 0.0, 1.0 / k, x0 / k, from / k);
            g.drawImage(part, turned, null);
         }
      }

      g.setComposite(was);
   }
}
