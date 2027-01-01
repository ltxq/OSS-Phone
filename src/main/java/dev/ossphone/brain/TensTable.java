package dev.ossphone.brain;

import dev.ossphone.os.Motion;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Spring;
import dev.ossphone.os.Ui;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;

/** Make ten, on the screen. */
final class TensTable extends Table {
   private static final int W = Tens.W;
   private static final int H = Tens.H;
   private static final float CELL = 52.0F;
   private static final float X = (PhoneOS.W - CELL * W) * 0.5F;
   private static final float BAR = TOP + 6.0F;
   private static final float Y = TOP + 74.0F;
   private static final double POP = 0.36;
   private static final Color[] PAINT = {new Color(0x3FA4EA), new Color(0x2BB0B8), new Color(0x35B36A), new Color(0x8DB52B), new Color(0xE0B021), new Color(0xF08B2C), new Color(0xEE6352), new Color(0xD957A0), new Color(0x8B63DC)};

   private Tens game;
   private double left;
   private boolean begun;
   private long cameAt;
   private long endAt;
   private int lastSecond;
   private boolean picks;
   private int x0;
   private int y0;
   private int x1;
   private int y1;
   private final Spring[] edge = {new Spring(0.16F, 0.8F, 0.05F), new Spring(0.16F, 0.8F, 0.05F), new Spring(0.16F, 0.8F, 0.05F), new Spring(0.16F, 0.8F, 0.05F)};
   private long noAt;
   private final int[] gone = new int[W * H];
   private final long[] goneAt = new long[W * H];
   private int chain;
   private long tookAt;

   @Override
   void start(int level) {
      this.game = new Tens(this.random);
      this.left = Tens.TIME;
      this.begun = false;
      this.cameAt = System.nanoTime();
      this.endAt = 0L;
      this.picks = false;
      this.chain = 0;
      java.util.Arrays.fill(this.goneAt, 0L);
   }

   private static int clamp(double v, int most) {
      return (int)Math.max(0, Math.min(most - 1, Math.floor(v)));
   }

   @Override
   void press(float x, float y) {
      if (this.endAt != 0L || y < Y - 10.0F || y > Y + H * CELL + 10.0F || ago(this.cameAt) < 0.5) {
         return;
      }

      this.begun = true;
      this.picks = true;
      this.x0 = this.x1 = clamp((x - X) / CELL, W);
      this.y0 = this.y1 = clamp((y - Y) / CELL, H);
      this.aim(true);
   }

   private void aim(boolean now) {
      float[] to = {Math.min(this.x0, this.x1) * CELL, Math.min(this.y0, this.y1) * CELL, (Math.max(this.x0, this.x1) + 1) * CELL, (Math.max(this.y0, this.y1) + 1) * CELL};
      for (int i = 0; i < 4; i++) {
         this.edge[i].target = to[i];
         if (now) {
            this.edge[i].snap(to[i]);
         }
      }
   }

   @Override
   void drag(float x, float y) {
      int nx = clamp((x - X) / CELL, W);
      int ny = clamp((y - Y) / CELL, H);
      if (this.picks && (nx != this.x1 || ny != this.y1)) {
         this.x1 = nx;
         this.y1 = ny;
         this.aim(false);
         int sum = this.game.sum(this.x0, this.y0, nx, ny);
         sound("block.note_block.hat", 0.2, sum == 10 ? 2.0 : 1.0 + Math.min(10, sum) * 0.05);
      }
   }

   @Override
   void release(float x, float y) {
      if (!this.picks) {
         return;
      }

      this.picks = false;
      if (this.endAt != 0L) {
         return;
      }

      int[] was = this.game.cells.clone();
      int n = this.game.take(this.x0, this.y0, this.x1, this.y1);
      long now = System.nanoTime();
      if (n == 0) {
         if (this.x0 != this.x1 || this.y0 != this.y1) {
            this.noAt = now;
            sound("block.note_block.bass", 0.3, 0.8);
         }

         return;
      }

      this.chain = ago(this.tookAt) < 3.0 ? this.chain + 1 : 1;
      this.tookAt = now;
      for (int i = 0; i < was.length; i++) {
         if (was[i] != 0 && this.game.cells[i] == 0) {
            double wait = Math.hypot(i % W - this.x0, i / W - this.y0) * 0.035;
            this.gone[i] = was[i];
            this.goneAt[i] = now + (long)(wait * 1.0E9);
            this.fx.sparks(wait + 0.12, X + (i % W + 0.5F) * CELL, Y + (i / W + 0.5F) * CELL, 6, 150.0, 5.0, PAINT[was[i] - 1], Color.WHITE);
         }
      }

      this.fx.text(0.05, X + (this.x0 + this.x1 + 1) * CELL * 0.5F, Y + Math.min(this.y0, this.y1) * CELL, "+" + n, this.accent);
      sound("block.note_block.chime", 0.5, 0.8 + Math.min(10, this.chain) * 0.1);
      if (this.game.hint() == null) {
         this.game.again();
         this.cameAt = now + 350_000_000L;
         sound("item.book.page_turn", 0.7, 0.9);
      }
   }

   @Override
   void rest() {
      this.picks = false;
   }

   @Override
   void render(Graphics2D g, PhoneOS os, float mx, float my, double dt) {
      if (this.begun && this.endAt == 0L) {
         // Away with the phone, the clock waits.
         this.left = Math.max(0.0, this.left - (dt > 2.0 ? 0.0 : dt));
         int s = (int)Math.ceil(this.left);
         if (s != this.lastSecond) {
            this.lastSecond = s;
            if (s <= 5 && s > 0) {
               sound("block.note_block.hat", 0.5, 1.6);
            }
         }

         if (this.left <= 0.0) {
            this.endAt = System.nanoTime();
            this.picks = false;
            sound("block.bell.use", 0.5, 1.2);
         }
      }

      boolean hurry = this.left <= 10.0;
      g.setColor(Ui.CARD);
      g.fill(Ui.round(LEFT, BAR, WIDE, 18.0F, 9.0F));
      g.setColor(hurry ? Ui.RED : this.accent);
      g.fill(Ui.round(LEFT, BAR, Math.max(18.0F, WIDE * (float)(this.left / Tens.TIME)), 18.0F, 9.0F));
      Font small = os.fonts.regular(17.0F);
      Ui.text(g, Ui.smaller(g, small, dev.ossphone.os.Lang.t("Draw a box round digits that add up to 10."), WIDE - 74.0F), Ui.SECONDARY, "Draw a box round digits that add up to 10.", LEFT + 4.0F, BAR + 48.0F);
      Ui.right(g, os.fonts.semibold(20.0F), hurry ? Ui.RED : Ui.LABEL, time(Math.ceil(this.left)), PhoneOS.W - LEFT - 4.0F, BAR + 48.0F);
      int sum = this.picks ? this.game.sum(this.x0, this.y0, this.x1, this.y1) : 0;
      float step = (float)Math.min(0.05, dt);
      for (Spring s : this.edge) {
         s.step(step);
      }

      double no = ago(this.noAt) / 0.35;
      boolean shakes = no < 1.0 && !this.picks;
      if (this.picks || shakes) {
         float dx = shakes ? (float)(Math.sin(no * 22.0) * 7.0 * (1.0 - no)) : 0.0F;
         Color c = shakes ? Ui.RED : sum == 10 ? Ui.GREEN : this.accent;
         float bx = X + this.edge[0].x + dx;
         float by = Y + this.edge[1].x;
         java.awt.Shape box = Ui.round(bx, by, this.edge[2].x - this.edge[0].x, this.edge[3].x - this.edge[1].x, 14.0F);
         g.setColor(Ui.alpha(c, shakes ? (int)(70 * (1.0 - no)) : 60));
         g.fill(box);
         g.setColor(Ui.alpha(c, shakes ? (int)(255 * (1.0 - no)) : 255));
         g.setStroke(new java.awt.BasicStroke(3.0F));
         g.draw(box);
      }

      Font f = os.fonts.semibold(27.0F);
      double since = ago(this.cameAt);
      for (int i = 0; i < W * H; i++) {
         float cx = X + (i % W + 0.5F) * CELL;
         float cy = Y + (i / W + 0.5F) * CELL;
         double t = this.goneAt[i] == 0L ? 9.0 : ago(this.goneAt[i]) / POP;
         if (t < 1.0) {
            // Swells before it bursts.
            float k = 1.0F - Motion.wind(Math.max(0.0, t), 0.25);
            if (k > 0.02F) {
               this.digit(g, f, this.gone[i], cx, cy, k);
            }
         } else if (this.game.cells[i] != 0) {
            double in = Motion.late(since, i % W + i / W, 0.025, 0.4);
            if (in > 0.0) {
               boolean in2 = this.picks && i % W >= Math.min(this.x0, this.x1) && i % W <= Math.max(this.x0, this.x1) && i / W >= Math.min(this.y0, this.y1) && i / W <= Math.max(this.y0, this.y1);
               this.digit(g, f, this.game.cells[i], cx, cy, Motion.over(in) * (in2 ? 1.1F : 1.0F));
            }
         }
      }

      if (this.picks) {
         float bx = X + Math.max(this.x0, this.x1) * CELL + CELL;
         float by = Y + Math.min(this.y0, this.y1) * CELL - 8.0F;
         bx = Math.min(PhoneOS.W - 30.0F, bx);
         g.setColor(sum == 10 ? Ui.GREEN : sum > 10 ? Ui.RED : this.accent);
         g.fill(new Ellipse2D.Float(bx - 22.0F, by - 22.0F, 44.0F, 44.0F));
         Ui.center(g, os.fonts.semibold(22.0F), Color.WHITE, Integer.toString(sum), bx, by + 8.0F);
      }

      this.fx.draw(g, os.fonts.semibold(32.0F));
   }

   private void digit(Graphics2D g, Font f, int n, float cx, float cy, float k) {
      Object[] still = Motion.scale(g, cx, cy, k, k, 1.0F);
      float r = CELL * 0.42F;
      g.setColor(PAINT[n - 1]);
      g.fill(new Ellipse2D.Float(cx - r, cy - r, r * 2.0F, r * 2.0F));
      g.setColor(new Color(255, 255, 255, 60));
      g.fill(new Ellipse2D.Float(cx - r * 0.55F, cy - r * 0.86F, r * 1.1F, r * 0.55F));
      Ui.center(g, f, Color.WHITE, Integer.toString(n), cx, cy + 9.5F);
      Motion.back(g, still);
   }

   @Override
   long score() {
      return this.game.score;
   }

   @Override
   boolean over() {
      return this.endAt != 0L && ago(this.endAt) > 0.9;
   }

   @Override
   boolean won() {
      return false;
   }

   @Override
   boolean moving() {
      return super.moving() || this.picks || this.begun && !this.over() || ago(this.cameAt) < 1.1 || ago(this.noAt) < 0.4;
   }
}
