package dev.ossphone.os.apps;

import dev.ossphone.os.Device;
import dev.ossphone.os.Health;
import dev.ossphone.os.Hits;
import dev.ossphone.os.Lang;
import dev.ossphone.os.Motion;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.util.List;
import java.util.function.Consumer;

/** Settings, Phone Check: goes through what the phone needs, and has a button beside whatever does not work. */
final class HealthPage {
   private static final float TOP = 254.0F;
   private static final float ROW = 79.0F;
   /** Each line comes this much after the one before, in seconds. */
   private static final double GAP = 0.13;
   private static final double TAKES = 0.5;
   private final Hits hits;
   private final Consumer<String> go;
   private long began;
   private long copied;
   private Health.State[] was = new Health.State[0];
   private long[] since = new long[0];
   private boolean moves;

   /** @param go opens another page of the settings */
   HealthPage(Hits hits, Consumer<String> go) {
      this.hits = hits;
      this.go = go;
   }

   void open() {
      this.began = System.nanoTime();
      this.was = new Health.State[0];
      Health.look();
   }

   static Color color(Health.State s) {
      return switch (s) {
         case GOOD -> Ui.GREEN;
         case WARN -> Ui.ORANGE;
         case BAD -> Ui.RED;
         default -> Ui.GRAY;
      };
   }

   void render(Graphics2D g, PhoneOS os) {
      List<Health.Check> all = Health.all(os);
      double t = (System.nanoTime() - this.began) / 1.0E9;
      if (this.was.length != all.size()) {
         this.was = new Health.State[all.size()];
         this.since = new long[all.size()];
      }

      this.moves = t < all.size() * GAP + TAKES + 1.0;
      boolean waits = Health.trying() || t < all.size() * GAP;
      long bad = all.stream().filter(c -> c.state() == Health.State.BAD || c.state() == Health.State.WARN).count();
      Health.State whole = waits ? Health.State.WAIT : all.stream().anyMatch(c -> c.state() == Health.State.BAD) ? Health.State.BAD : bad > 0 ? Health.State.WARN : Health.State.GOOD;
      this.sign(g, Ui.INSET + 52.0F, 190.0F, 36.0F, whole, waits ? 0.0 : Math.min(1.0, (t - all.size() * GAP) / 0.55));
      Font big = os.fonts.semibold(25.0F);
      String says = Lang.t(waits ? "Checking your phone\u2026" : bad == 0 ? "Everything works" : "Something needs a look");
      Ui.text(g, Ui.smaller(g, big, says, 340.0F), Ui.LABEL, says, Ui.INSET + 106.0F, 186.0F);
      Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, waits ? Lang.t("This takes a few seconds") : bad == 0 ? Lang.t(all.stream().anyMatch(c -> c.state() == Health.State.OFF) ? "The rest starts in a world" : "Nothing to do here") : Lang.f("Things to look at: {}", bad), Ui.INSET + 106.0F, 212.0F);
      Ui.card(g, TOP, ROW * all.size(), Ui.CARD);
      for (int i = 0; i < all.size(); i++) {
         double k = Motion.late(t, i, GAP, TAKES);
         if (k > 0.0) {
            Health.Check c = all.get(i);
            if (c.state() != this.was[i]) {
               this.was[i] = c.state();
               this.since[i] = System.nanoTime();
            }

            double own = (System.nanoTime() - this.since[i]) / 1.0E9;
            this.moves |= own < 0.7 || c.state() == Health.State.WAIT;
            Object[] still = Motion.scale(g, PhoneOS.W * 0.5F, TOP + ROW * (i + 0.5F), 1.0F, 1.0F, Motion.out(k * 1.6));
            g.translate(0.0, (1.0F - Motion.over(k)) * 26.0F);
            this.line(g, os, c, TOP + ROW * i, own, i < all.size() - 1);
            Motion.back(g, still);
         }
      }

      float y = TOP + ROW * all.size() + 20.0F;
      float half = (PhoneOS.W - Ui.INSET * 2.0F - 12.0F) * 0.5F;
      boolean told = System.nanoTime() - this.copied < 1_600_000_000L && this.copied != 0L;
      this.moves |= told;
      button(g, os, Ui.INSET, y, half, "Check Again", Ui.BLUE, Color.WHITE);
      this.hits.add(Ui.INSET, y, half, 56.0F, () -> {
         if (!waits) {
            this.open();
         }
      });
      button(g, os, Ui.INSET + half + 12.0F, y, half, told ? "Copied" : "Copy Report", Ui.CARD, told ? Ui.GREEN : Ui.BLUE);
      this.hits.add(Ui.INSET + half + 12.0F, y, half, 56.0F, () -> {
         Device.get().copy(dev.ossphone.Troubles.get().report(Health.report(os)));
         this.copied = System.nanoTime();
      });
      Ui.lines(g, os.fonts.regular(15.0F), Ui.SECONDARY, "The report has no names and no messages in it. Paste it where you ask for help.", Ui.INSET + 14.0F, y + 80.0F, PhoneOS.W - Ui.INSET * 2.0F - 28.0F, 20.0F);
   }

   private void line(Graphics2D g, PhoneOS os, Health.Check c, float y, double own, boolean rule) {
      this.sign(g, Ui.INSET + 34.0F, y + ROW * 0.5F, 15.0F, c.state(), Math.min(1.0, own / 0.5));
      float x = Ui.INSET + 66.0F;
      float right = PhoneOS.W - Ui.INSET - 16.0F;
      if (c.fix() != Health.Fix.NONE) {
         Font bf = os.fonts.semibold(17.0F);
         String label = Lang.t(c.fix().label);
         bf = Ui.smaller(g, bf, label, 130.0F);
         float w = Math.max(76.0F, Ui.width(g, bf, label) + 28.0F);
         g.setColor(Ui.BUTTON);
         g.fill(Ui.round(right - w, y + ROW * 0.5F - 20.0F, w, 40.0F, 20.0F));
         Ui.center(g, bf, Ui.BLUE, label, right - w * 0.5F, y + ROW * 0.5F + 6.0F);
         this.hits.add(right - w - 6.0F, y + 10.0F, w + 12.0F, ROW - 20.0F, () -> {
            switch (c.fix()) {
               case SHOWN -> this.go.accept("hand");
               case FAULTS -> this.go.accept("faults");
               case REPAIR -> this.go.accept("reset");
               default -> Health.act(c.fix());
            }
         });
         right -= w + 12.0F;
      }

      Font tf = os.fonts.regular(16.0F);
      List<String> said = Ui.wrap(g, tf, Lang.t(c.says()), right - x);
      while (said.size() > 2 && tf.getSize2D() > 12.0F) {
         tf = tf.deriveFont(tf.getSize2D() - 1.0F);
         said = Ui.wrap(g, tf, Lang.t(c.says()), right - x);
      }

      float step = tf.getSize2D() + 4.0F;
      int n = Math.min(3, said.size());
      float ty = y + ROW * 0.5F - (n * step) * 0.5F + 3.0F;
      Font nf = os.fonts.regular(21.0F);
      Ui.text(g, Ui.smaller(g, nf, Lang.t(c.title()), right - x), Ui.LABEL, c.title(), x, ty);
      for (int i = 0; i < n; i++) {
         Ui.text(g, tf, Ui.SECONDARY, said.get(i), x, ty + step * (i + 1) + 1.0F);
      }

      if (rule) {
         g.setColor(Ui.SEPARATOR);
         g.fill(new java.awt.geom.Rectangle2D.Float(x, y + ROW - 1.0F, PhoneOS.W - Ui.INSET - x, 1.0F));
      }
   }

   /** Turns while it waits; the answer lands on it, and its symbol is drawn in one stroke. */
   private void sign(Graphics2D g, float cx, float cy, float r, Health.State s, double t) {
      if (s == Health.State.WAIT) {
         double now = System.nanoTime() / 1.0E9;
         g.setStroke(new BasicStroke(r * 0.2F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
         g.setColor(Ui.FILL);
         g.draw(new Ellipse2D.Float(cx - r * 0.86F, cy - r * 0.86F, r * 1.72F, r * 1.72F));
         g.setColor(Ui.BLUE);
         // Runs ahead and waits for its own tail.
         double sweep = 60.0 + 200.0 * (0.5 - 0.5 * Math.cos(now * 4.2));
         g.draw(new Arc2D.Double(cx - r * 0.86, cy - r * 0.86, r * 1.72, r * 1.72, -(now * 330.0 % 360.0), sweep, Arc2D.OPEN));
         return;
      }

      float in = Motion.over(Math.min(1.0, t * 1.5));
      float[] shape = Motion.land(Math.max(0.0, t * 1.5 - 0.5), 0.14);
      Object[] still = Motion.scale(g, cx, cy, Math.max(0.05F, in) * shape[0], Math.max(0.05F, in) * shape[1], 1.0F);
      g.setColor(color(s));
      g.fill(new Ellipse2D.Float(cx - r, cy - r, r * 2.0F, r * 2.0F));
      g.setColor(Color.WHITE);
      g.setStroke(new BasicStroke(r * 0.2F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      float draw = Motion.ease(Math.max(0.0, t * 1.4 - 0.4));
      if (s == Health.State.GOOD) {
         tick(g, cx, cy, r, draw);
      } else if (s == Health.State.OFF) {
         g.draw(new Line2D.Float(cx - r * 0.36F * draw, cy, cx + r * 0.36F * draw, cy));
      } else {
         g.draw(new Line2D.Float(cx, cy - r * 0.46F, cx, cy - r * 0.46F + r * 0.6F * draw));
         g.fill(new Ellipse2D.Float(cx - r * 0.12F, cy + r * 0.36F, r * 0.24F, r * 0.24F));
      }

      Motion.back(g, still);
   }

   /** A check mark, as far as it has been drawn. */
   static void tick(Graphics2D g, float cx, float cy, float r, float part) {
      float ax = cx - r * 0.42F;
      float ay = cy + r * 0.04F;
      float bx = cx - r * 0.1F;
      float by = cy + r * 0.36F;
      float ex = cx + r * 0.44F;
      float ey = cy - r * 0.32F;
      if (part <= 0.01F) {
         return;
      }

      Path2D.Float p = new Path2D.Float();
      p.moveTo(ax, ay);
      float first = Math.min(1.0F, part / 0.35F);
      p.lineTo(ax + (bx - ax) * first, ay + (by - ay) * first);
      if (part > 0.35F) {
         float k = (part - 0.35F) / 0.65F;
         p.lineTo(bx + (ex - bx) * k, by + (ey - by) * k);
      }

      g.draw(p);
   }

   static void button(Graphics2D g, PhoneOS os, float x, float y, float w, String s, Color back, Color ink) {
      g.setColor(back);
      g.fill(Ui.round(x, y, w, 56.0F, 14.0F));
      Font f = Ui.smaller(g, os.fonts.semibold(21.0F), Lang.t(s), w - 24.0F);
      Ui.center(g, f, ink, s, x + w * 0.5F, y + 36.0F);
   }

   int stateHash() {
      return Motion.beat(this.moves);
   }
}
