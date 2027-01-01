package dev.ossphone.brain;

import dev.ossphone.os.Icons;
import dev.ossphone.os.Motion;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.util.Arrays;
import java.util.List;

/** Minesweeper on the screen. */
final class MinesTable extends Table {
   private static final float ROOM = 732.0F;
   private static final double LIFT = 0.3;
   private static final double PLANT = 0.45;
   private static final Color[] INK = {null, new Color(0x2F7BEA), new Color(0x2E9E4F), new Color(0xE2453C), new Color(0x7A4FD0), new Color(0xC9711B), new Color(0x1B9AA8), new Color(0xB0358A), new Color(0x6B7280)};
   static final Icons.Glyph FLAG = (g, cx, cy, size, c) -> {
      float s = size * 0.5F;
      g.setColor(Ui.dark() ? new Color(0xD8DCE6) : new Color(0x4B5160));
      g.fill(Ui.round(cx - s * 0.5F, cy - s * 0.85F, s * 0.18F, s * 1.7F, s * 0.09F));
      g.fill(Ui.round(cx - s * 0.85F, cy + s * 0.68F, s * 0.9F, s * 0.2F, s * 0.1F));
      Path2D.Float p = new Path2D.Float();
      p.moveTo(cx - s * 0.34F, cy - s * 0.85F);
      p.lineTo(cx + s * 0.85F, cy - s * 0.36F);
      p.lineTo(cx - s * 0.34F, cy + s * 0.14F);
      p.closePath();
      g.setColor(c);
      g.fill(p);
   };

   private volatile Mines game;
   private boolean marking;
   private long[] openAt;
   private long[] flagAt;
   private long cameAt;
   private long endAt;
   private int pressed = -1;
   private float cell;
   private float x;
   private float y;

   @Override
   void start(int level) {
      this.begin(new Mines(Math.max(0, Math.min(2, level)), this.random));
   }

   private void begin(Mines m) {
      this.openAt = new long[m.mine.length];
      this.flagAt = new long[m.mine.length];
      this.cell = Math.min(WIDE / m.w, ROOM / m.h);
      this.x = (PhoneOS.W - this.cell * m.w) * 0.5F;
      this.y = TOP + (ROOM - this.cell * m.h) * 0.5F;
      this.endAt = 0L;
      this.marking = false;
      this.cameAt = System.nanoTime();
      this.game = m;
   }

   @Override
   boolean load(String kept) {
      Mines m = Mines.read(kept, this.random);
      if (m == null || m.won()) {
         return false;
      }

      this.begin(m);
      return true;
   }

   @Override
   String keep() {
      return this.game == null || !this.game.laid || this.game.lost || this.game.won() ? null : this.game.write();
   }

   @Override
   int level() {
      return this.game == null ? 0 : this.game.level;
   }

   private int cell(float px, float py) {
      int cx = (int)Math.floor((px - this.x) / this.cell);
      int cy = (int)Math.floor((py - this.y) / this.cell);
      return cx < 0 || cy < 0 || cx >= this.game.w || cy >= this.game.h ? -1 : cy * this.game.w + cx;
   }

   private float cx(int i) {
      return this.x + (i % this.game.w + 0.5F) * this.cell;
   }

   private float cy(int i) {
      return this.y + (i / this.game.w + 0.5F) * this.cell;
   }

   @Override
   void press(float px, float py) {
      this.pressed = this.cell(px, py);
   }

   @Override
   void drag(float px, float py) {
      if (this.pressed >= 0 && this.cell(px, py) != this.pressed) {
         this.pressed = -1;
      }
   }

   @Override
   void release(float px, float py) {
      int c = this.pressed;
      this.pressed = -1;
      if (c >= 0 && this.cell(px, py) == c) {
         if (this.marking && !this.game.open[c]) {
            this.mark(c);
         } else {
            this.open(c);
         }
      }
   }

   @Override
   boolean other(float px, float py) {
      int c = this.cell(px, py);
      this.pressed = -1;
      if (c < 0) {
         return false;
      }

      this.mark(c);
      return true;
   }

   private void mark(int c) {
      if (this.game.mark(c)) {
         this.flagAt[c] = System.nanoTime();
         sound(this.game.flag[c] ? "block.wood.place" : "block.wool.break", 0.4, this.game.flag[c] ? 1.4 : 1.1);
      }
   }

   private void open(int c) {
      if (this.game.flag[c]) {
         // It is marked: it only shakes its head.
         this.flagAt[c] = System.nanoTime();
         return;
      }

      List<Integer> opened = this.game.tap(c);
      if (opened.isEmpty()) {
         return;
      }

      long now = System.nanoTime();
      for (int i : opened) {
         // The field opens away from the finger.
         double far = Math.hypot(i % this.game.w - c % this.game.w, i / this.game.w - c / this.game.w);
         this.openAt[i] = now + (long)(far * 0.035E9);
      }

      if (this.game.lost) {
         this.endAt = now;
         this.shake(13.0);
         sound("entity.generic.explode", 0.45, 1.3);
         int hit = opened.stream().filter(i -> this.game.mine[i]).findFirst().orElse(c);
         for (int i = 0; i < this.game.mine.length; i++) {
            if (this.game.mine[i] && !this.game.flag[i]) {
               double wait = Math.hypot(i % this.game.w - hit % this.game.w, i / this.game.w - hit / this.game.w) * 0.09;
               this.openAt[i] = now + (long)(wait * 1.0E9);
               this.fx.sparks(wait, this.cx(i), this.cy(i), i == hit ? 22 : 6, i == hit ? 320.0 : 150.0, 7.0, Ui.ORANGE, Ui.RED, new Color(0xFFD257));
               this.fx.ring(wait, this.cx(i), this.cy(i), 4.0, i == hit ? 110.0 : 44.0, 0.45, Ui.ORANGE);
            }
         }
      } else if (this.game.won()) {
         this.endAt = now;
         sound("entity.player.levelup", 0.5, 1.2);
         for (int i = 0; i < this.game.mine.length; i++) {
            if (this.game.mine[i]) {
               this.game.flag[i] = true;
               this.flagAt[i] = now + (long)((i % this.game.w + i / this.game.w) * 0.04E9);
            }
         }
      } else {
         sound(opened.size() > 4 ? "block.gravel.break" : "block.stone.break", 0.3, 1.3);
      }
   }

   @Override
   void render(Graphics2D g, PhoneOS os, float mx, float my, double dt) {
      Mines m = this.game;
      if (m.laid && this.endAt == 0L) {
         m.seconds += Math.min(1.5, dt);
      }

      java.awt.geom.AffineTransform at = g.getTransform();
      this.tremble(g);
      float s = this.cell;
      boolean dark = Ui.dark();
      Color ground = dark ? new Color(0x26282F) : new Color(0xEFE6D6);
      Color other = dark ? new Color(0x2C2E36) : new Color(0xE7DCC8);
      Color grass = dark ? new Color(0x3F7D4A) : new Color(0x8FCF6B);
      Color grass2 = dark ? new Color(0x387243) : new Color(0x84C561);
      g.setColor(ground);
      g.fill(Ui.round(this.x - 5.0F, this.y - 5.0F, s * m.w + 10.0F, s * m.h + 10.0F, 14.0F));
      Font f = os.fonts.semibold(s * 0.56F);
      double since = ago(this.cameAt);
      for (int i = 0; i < m.mine.length; i++) {
         float cx = this.cx(i);
         float cy = this.cy(i);
         boolean odd = (i % m.w + i / m.w) % 2 == 1;
         boolean shown = m.open[i] || m.lost && m.mine[i] && !m.flag[i];
         double t = this.openAt[i] == 0L ? 9.0 : ago(this.openAt[i]) / LIFT;
         if (shown && t > 0.0) {
            if (odd) {
               g.setColor(other);
               g.fill(new Rectangle2D.Float(cx - s * 0.5F, cy - s * 0.5F, s, s));
            }

            if (m.mine[i]) {
               this.bomb(g, cx, cy, s * 0.62F * Motion.over(t * 1.4), this.openAt[i] != 0L && t < 1.0);
            } else {
               int n = m.near(i);
               if (n > 0) {
                  float k = Motion.over(t * 1.2);
                  Object[] still = Motion.scale(g, cx, cy, k, k, 1.0F);
                  Ui.center(g, f, INK[n], Integer.toString(n), cx, cy + s * 0.2F);
                  Motion.back(g, still);
               }
            }
         }

         if (!shown || t < 1.0) {
            double k = shown ? Math.max(0.0, t) : 0.0;
            float in = Motion.over(Motion.late(since, i % m.w + i / m.w, 0.018, 0.35));
            float size = in * (1.0F - Motion.away(k));
            float push = this.pressed == i && !shown ? 0.9F : 1.0F;
            if (size > 0.01F) {
               // The lid is thrown up and turns as it goes.
               Object[] still = Motion.scale(g, cx, cy, size * push, size * push, 1.0F);
               if (k > 0.0) {
                  g.translate(0.0, -Math.sin(k * Math.PI) * s * 0.5);
                  g.rotate(k * (odd ? 0.9 : -0.9), cx, cy);
               }

               g.setColor(odd ? grass2 : grass);
               g.fill(Ui.round(cx - s * 0.5F + 0.5F, cy - s * 0.5F + 0.5F, s - 1.0F, s - 1.0F, s * 0.16F));
               g.setColor(new Color(255, 255, 255, dark ? 22 : 60));
               g.fill(Ui.round(cx - s * 0.42F, cy - s * 0.44F, s * 0.84F, s * 0.12F, s * 0.06F));
               Motion.back(g, still);
            }

            if (!shown) {
               this.flag(g, m, i, cx, cy);
            }
         }
      }

      g.setTransform(at);
      float by = TOP + ROOM + 18.0F;
      float bw = (WIDE - 10.0F) * 0.5F;
      float bh = Math.min(78.0F, END - by);
      this.button(g, os, LEFT, by, bw, bh, Icons.HAND, "Dig", !this.marking, () -> this.marking = false);
      this.button(g, os, LEFT + bw + 10.0F, by, bw, bh, FLAG, "Mark", this.marking, () -> this.marking = true);
      this.fx.draw(g, f);
   }

   private void flag(Graphics2D g, Mines m, int i, float cx, float cy) {
      double t = this.flagAt[i] == 0L ? 9.0 : ago(this.flagAt[i]) / PLANT;
      if (m.flag[i] && t > 0.0) {
         float s = this.cell * 0.66F;
         Object[] still = Motion.scale(g, cx, cy + s * 0.5F, 1.0F, 1.0F, 1.0F);
         if (t < 1.0) {
            // Comes down, sticks, and sways.
            float fall = (float)Math.max(0.0, 1.0 - t / 0.25);
            g.translate(0.0, -fall * fall * this.cell);
            double u = Math.max(0.0, (t - 0.25) / 0.75);
            g.rotate(u > 0.0 ? Math.sin(u * 15.0) * 0.28 * Math.exp(-3.5 * u) * (1.0 - u) : 0.0, cx, cy + s * 0.5F);
         }

         FLAG.draw(g, cx, cy, s, Ui.RED);
         if (m.lost && !m.mine[i]) {
            g.setStroke(new java.awt.BasicStroke(3.0F));
            g.setColor(Ui.LABEL);
            g.draw(new java.awt.geom.Line2D.Float(cx - s * 0.5F, cy - s * 0.5F, cx + s * 0.5F, cy + s * 0.5F));
         }

         Motion.back(g, still);
      }
   }

   private void bomb(Graphics2D g, float cx, float cy, float s, boolean hot) {
      g.setColor(hot ? Ui.RED : Ui.dark() ? new Color(0xC9CEDA) : new Color(0x33363F));
      for (int k = 0; k < 4; k++) {
         java.awt.geom.AffineTransform at = g.getTransform();
         g.rotate(k * Math.PI / 4.0, cx, cy);
         g.fill(Ui.round(cx - s * 0.5F, cy - s * 0.07F, s, s * 0.14F, s * 0.07F));
         g.setTransform(at);
      }

      g.fill(new Ellipse2D.Float(cx - s * 0.36F, cy - s * 0.36F, s * 0.72F, s * 0.72F));
      g.setColor(new Color(255, 255, 255, 190));
      g.fill(new Ellipse2D.Float(cx - s * 0.2F, cy - s * 0.22F, s * 0.18F, s * 0.18F));
   }

   @Override
   long score() {
      return (long)this.game.seconds;
   }

   @Override
   String shown(long score) {
      return time(score);
   }

   @Override
   String counts() {
      return "Time";
   }

   @Override
   String[] also() {
      return new String[]{"Mines Left", Integer.toString(this.game.count - this.game.flags())};
   }

   @Override
   int fingers() {
      return this.pressed * 2 + (this.marking ? 1 : 0);
   }

   @Override
   boolean over() {
      return this.endAt != 0L && ago(this.endAt) > (this.game.lost ? 1.9 : 1.3);
   }

   @Override
   boolean won() {
      return this.game.won();
   }

   @Override
   boolean moving() {
      if (super.moving() || this.buttonMoves() || ago(this.cameAt) < 1.1 || this.endAt != 0L && !this.over()) {
         return true;
      }

      long latest = Math.max(Arrays.stream(this.openAt).max().orElse(0L), Arrays.stream(this.flagAt).max().orElse(0L));
      return latest != 0L && ago(latest) < PLANT + 0.05;
   }
}
