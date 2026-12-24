package dev.ossphone.os;

import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.geom.RoundRectangle2D;

/** The page of a game while it gets ready, the first time after Minecraft was started. Everything is made in peace behind it. */
public final class Loading {
   private static final double LEAST = 0.7;
   private long since;
   private long last;
   private double shown;
   private boolean done;

   /** It has not been ready yet. */
   public boolean on() {
      return !this.done;
   }

   /** Changes from picture to picture, for {@link PhoneApp#stateHash}. */
   public int beat() {
      return (int)(System.nanoTime() / 33_000_000L);
   }

   /** Draws the page and says true, until {@code part} (0 to 1) of what is needed is there. */
   public boolean show(Graphics2D g, PhoneOS os, float w, float h, String name, Color top, Color low, double part) {
      if (this.done) {
         return false;
      }

      long now = System.nanoTime();
      if (this.since == 0L || now - this.last > 1_000_000_000L) {
         this.since = now;
         this.last = now;
      }

      double dt = Math.min(0.1, (now - this.last) / 1.0E9);
      this.last = now;
      double t = (now - this.since) / 1.0E9;
      double to = Math.max(0.0, Math.min(part, t / LEAST));
      this.shown += (to - this.shown) * (1.0 - Math.exp(-dt * 12.0));
      if (part >= 1.0 && this.shown > 0.985) {
         this.done = true;
         return false;
      }

      g.setPaint(new GradientPaint(0.0F, 0.0F, top, 0.0F, h, low));
      g.fillRect(0, 0, (int)Math.ceil(w), (int)Math.ceil(h));
      float cx = w * 0.5F;
      float y = h * 0.47F;
      Ui.center(g, os.fonts.bold(44.0F), Color.WHITE, name, cx, y);
      float bw = 240.0F;
      g.setColor(new Color(255, 255, 255, 60));
      g.fill(new RoundRectangle2D.Float(cx - bw * 0.5F, y + 38.0F, bw, 10.0F, 10.0F, 10.0F));
      g.setColor(Color.WHITE);
      g.fill(new RoundRectangle2D.Float(cx - bw * 0.5F, y + 38.0F, Math.max(10.0F, bw * (float)this.shown), 10.0F, 10.0F, 10.0F));
      Ui.center(g, os.fonts.regular(18.0F), new Color(255, 255, 255, 170), "Getting ready\u2026", cx, y + 84.0F);
      return true;
   }
}
