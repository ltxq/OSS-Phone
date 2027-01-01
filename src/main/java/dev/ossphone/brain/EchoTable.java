package dev.ossphone.brain;

import dev.ossphone.os.Icons;
import dev.ossphone.os.Motion;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;

/** Remember the order, on the screen: the pads play a tune, and the player plays it back. */
final class EchoTable extends Table {
   private static final float GAP = 16.0F;
   private static final double GLOW = 0.45;
   private static final Color[] PAINT = {new Color(0xEF5B62), new Color(0x3E9DEB), new Color(0xF2B22C), new Color(0x3FBF73), new Color(0xA468E0), new Color(0xF08438), new Color(0x29B7BE), new Color(0xE25FA6), new Color(0x7C8798)};
   private static final double[] TUNE = {0.6, 0.75, 0.9, 1.0, 1.2, 1.35, 1.5, 1.8, 2.0};

   private enum Turn { WAIT, SHOW, PLAY, END }

   private Echo game;
   private Turn turn = Turn.WAIT;
   private long turnAt;
   private double wait;
   private int shown;
   private final long[] litAt = new long[9];
   private final long[] cameAt = new long[9];
   private int pads;
   private long wrongAt;
   private int wrongPad = -1;
   private long roundAt;

   @Override
   void start(int level) {
      this.game = new Echo(this.random);
      java.util.Arrays.fill(this.cameAt, 0L);
      java.util.Arrays.fill(this.litAt, 0L);
      this.pads = 0;
      this.wrongAt = 0L;
      this.roundAt = 0L;
      this.waits(1.0);
   }

   private void waits(double seconds) {
      this.turn = Turn.WAIT;
      this.turnAt = System.nanoTime();
      this.wait = seconds;
      int n = this.game.pads();
      for (int i = this.pads; i < n; i++) {
         this.cameAt[i] = this.turnAt + (long)((i - this.pads) * 0.07E9);
      }

      this.pads = n;
   }

   private void light(int pad) {
      this.litAt[pad] = System.nanoTime();
      sound("block.note_block.pling", 0.6, TUNE[pad]);
   }

   private void go() {
      if (this.turn == Turn.WAIT && ago(this.turnAt) > this.wait) {
         this.turn = Turn.SHOW;
         this.turnAt = System.nanoTime();
         this.shown = 0;
      }

      if (this.turn == Turn.SHOW) {
         if (this.shown < this.game.order.size()) {
            if (ago(this.turnAt) >= this.shown * this.game.pace()) {
               this.light(this.game.order.get(this.shown++));
            }
         } else if (ago(this.turnAt) >= this.shown * this.game.pace()) {
            this.turn = Turn.PLAY;
         }
      }
   }

   /** The phone was away while the pads played: they begin again. */
   @Override
   void rest() {
      if (this.turn == Turn.SHOW || this.turn == Turn.PLAY) {
         this.game.at = 0;
         this.waits(1.2);
      }
   }

   private int across() {
      return this.pads == 9 ? 3 : 2;
   }

   /** Where a pad is: left, top, width, height. */
   private float[] place(int i) {
      int w = this.across();
      int h = (this.pads + w - 1) / w;
      float side = (WIDE - GAP * (w - 1)) / w;
      float high = Math.min(side, (END - TOP - 90.0F - GAP * (h - 1)) / h);
      float top = TOP + 80.0F + (END - TOP - 80.0F - high * h - GAP * (h - 1)) * 0.5F;
      return new float[]{LEFT + i % w * (side + GAP), top + i / w * (high + GAP), side, high};
   }

   @Override
   void press(float x, float y) {
      for (int i = 0; i < this.pads && this.turn == Turn.PLAY; i++) {
         float[] p = this.place(i);
         if (x < p[0] || y < p[1] || x > p[0] + p[2] || y > p[1] + p[3]) {
            continue;
         }

         switch (this.game.tap(i)) {
            case RIGHT -> {
               this.light(i);
               this.fx.ring(0.0, x, y, 6.0, 60.0, 0.4, Color.WHITE);
            }
            case ROUND -> {
               this.light(i);
               this.roundAt = System.nanoTime();
               this.fx.sparks(0.05, p[0] + p[2] * 0.5F, p[1] + p[3] * 0.5F, 18, 240.0, 7.0, PAINT[i], Color.WHITE);
               this.fx.text(0.05, PhoneOS.W * 0.5F, TOP + 130.0F, dev.ossphone.os.Lang.f("{} remembered", this.game.order.size()), this.accent);
               this.game.more();
               this.waits(1.15);
            }
            case WRONG -> {
               this.wrongAt = System.nanoTime();
               this.wrongPad = i;
               this.shake(8.0);
               sound("block.note_block.bass", 0.7, 0.6);
               if (this.game.lives <= 0) {
                  this.turn = Turn.END;
                  this.turnAt = this.wrongAt;
                  // What it would have been.
                  this.litAt[this.game.order.get(this.game.at)] = this.wrongAt + 400_000_000L;
               } else {
                  this.waits(1.4);
               }
            }
         }

         return;
      }
   }

   @Override
   void render(Graphics2D g, PhoneOS os, float mx, float my, double dt) {
      this.go();
      Font f = os.fonts.semibold(25.0F);
      String says = switch (this.turn) {
         case PLAY -> "Your turn";
         case END -> "That was not it";
         default -> ago(this.wrongAt) < 1.4 ? "Not quite: once more" : "Watch closely";
      };
      Ui.text(g, Ui.smaller(g, f, dev.ossphone.os.Lang.t(says), 360.0F), this.turn == Turn.PLAY ? this.accent : Ui.LABEL, says, LEFT + 4.0F, TOP + 38.0F);
      for (int i = 0; i < 2; i++) {
         boolean has = i < this.game.lives;
         double lost = !has && i == this.game.lives ? ago(this.wrongAt) / 0.5 : 9.0;
         float k = lost < 1.0 ? 1.0F + 0.5F * (float)Math.sin(lost * Math.PI) : 1.0F;
         Icons.HEART.draw(g, PhoneOS.W - LEFT - 18.0F - i * 40.0F, TOP + 28.0F, 30.0F * k, has ? Ui.RED : Ui.TERTIARY);
      }

      int n = this.game.order.size();
      float dot = Math.min(16.0F, WIDE / n);
      for (int i = 0; i < n; i++) {
         boolean full = this.turn == Turn.PLAY ? i < this.game.at : this.turn == Turn.SHOW && i < this.shown;
         float r = dot * (full ? 0.38F : 0.26F);
         g.setColor(full ? this.accent : Ui.TERTIARY);
         g.fill(new java.awt.geom.Ellipse2D.Float(PhoneOS.W * 0.5F + (i - (n - 1) * 0.5F) * dot - r, TOP + 64.0F - r, r * 2.0F, r * 2.0F));
      }

      java.awt.geom.AffineTransform at = g.getTransform();
      this.tremble(g);
      for (int i = 0; i < this.pads; i++) {
         double in = ago(this.cameAt[i]) / 0.5;
         if (in <= 0.0) {
            continue;
         }

         float[] p = this.place(i);
         float cx = p[0] + p[2] * 0.5F;
         float cy = p[1] + p[3] * 0.5F;
         double t = this.litAt[i] == 0L ? 1.0 : ago(this.litAt[i]) / GLOW;
         float lit = t > 0.0 && t < 1.0 ? (float)Math.pow(1.0 - t, 1.4) : 0.0F;
         boolean bad = this.wrongPad == i && ago(this.wrongAt) < 0.6;
         float[] soft = t > 0.0 && t < 1.0 ? Motion.land(t, 0.07) : new float[]{1.0F, 1.0F};
         float k = Motion.over(in) * (1.0F + lit * 0.05F);
         Object[] still = Motion.scale(g, cx, cy, k * soft[0], k * soft[1], 1.0F);
         Color c = PAINT[i];
         float r = Math.min(p[2], p[3]) * 0.2F;
         if (lit > 0.0F) {
            for (int ring = 3; ring > 0; ring--) {
               float o = ring * 6.0F * lit;
               g.setColor(Ui.alpha(c, (int)(60 * lit)));
               g.fill(Ui.round(p[0] - o, p[1] - o, p[2] + o * 2.0F, p[3] + o * 2.0F, r + o));
            }
         }

         g.setColor(BlocksTable.mix(c, Color.BLACK, 0.3F));
         g.fill(Ui.round(p[0], p[1] + 8.0F, p[2], p[3] - 4.0F, r));
         float down = lit * 5.0F;
         Color top = bad ? new Color(0x3A3D46) : BlocksTable.mix(BlocksTable.mix(c, Color.BLACK, this.turn == Turn.PLAY ? 0.0F : 0.22F), Color.WHITE, lit * 0.62F);
         g.setColor(top);
         g.fill(Ui.round(p[0], p[1] + down, p[2], p[3] - 6.0F, r));
         g.setColor(new Color(255, 255, 255, 46));
         g.fill(Ui.round(p[0] + r * 0.6F, p[1] + 10.0F + down, p[2] - r * 1.2F, 12.0F, 6.0F));
         Motion.back(g, still);
      }

      g.setTransform(at);
      this.fx.draw(g, os.fonts.semibold(30.0F));
   }

   @Override
   long score() {
      return this.game.best;
   }

   @Override
   String counts() {
      return "Remembered";
   }

   @Override
   boolean over() {
      return this.turn == Turn.END && ago(this.turnAt) > 1.7;
   }

   @Override
   boolean won() {
      return false;
   }

   @Override
   boolean moving() {
      if (super.moving() || this.turn != Turn.PLAY && !this.over()) {
         return true;
      }

      long latest = 0L;
      for (int i = 0; i < 9; i++) {
         latest = Math.max(latest, Math.max(this.litAt[i], this.cameAt[i]));
      }

      return ago(latest) < 0.6 || ago(this.wrongAt) < 0.7;
   }
}
