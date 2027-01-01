package dev.ossphone.brain;

import dev.ossphone.os.Icons;
import dev.ossphone.os.Keys;
import dev.ossphone.os.Motion;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Spring;
import dev.ossphone.os.Ui;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;

/** Sudoku on the screen. */
final class SudokuTable extends Table {
   private static final float CELL = 52.0F;
   private static final float X = (PhoneOS.W - CELL * 9.0F) * 0.5F;
   private static final float Y = TOP + 4.0F;
   private static final float TOOLS = Y + CELL * 9.0F + 24.0F;
   private static final float PAD = TOOLS + 96.0F;
   private static final double POP = 0.34;
   static final Icons.Glyph PENCIL = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.setStroke(new java.awt.BasicStroke(size * 0.1F, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
      Path2D.Float p = new Path2D.Float();
      float s = size * 0.5F;
      p.moveTo(cx - s * 0.8F, cy + s * 0.8F);
      p.lineTo(cx - s * 0.66F, cy + s * 0.26F);
      p.lineTo(cx + s * 0.38F, cy - s * 0.78F);
      p.lineTo(cx + s * 0.78F, cy - s * 0.38F);
      p.lineTo(cx - s * 0.26F, cy + s * 0.66F);
      p.closePath();
      g.draw(p);
   };
   static final Icons.Glyph BULB = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.setStroke(new java.awt.BasicStroke(size * 0.1F, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
      float r = size * 0.32F;
      g.draw(new java.awt.geom.Arc2D.Float(cx - r, cy - r - size * 0.1F, r * 2.0F, r * 2.0F, -50.0F, 280.0F, java.awt.geom.Arc2D.OPEN));
      g.draw(new java.awt.geom.Line2D.Float(cx - size * 0.13F, cy + size * 0.3F, cx + size * 0.13F, cy + size * 0.3F));
      g.draw(new java.awt.geom.Line2D.Float(cx - size * 0.07F, cy + size * 0.45F, cx + size * 0.07F, cy + size * 0.45F));
   };

   private volatile Sudoku game;
   private int looked = -1;
   private boolean noting;
   private final Spring sx = new Spring(0.24F, 0.78F, 0.05F);
   private final Spring sy = new Spring(0.24F, 0.78F, 0.05F);
   private final long[] popAt = new long[81];
   private final long[] waveAt = new long[81];
   private long cameAt;

   @Override
   void start(int level) {
      this.begin(Sudoku.make(level, this.random));
   }

   private void begin(Sudoku s) {
      java.util.Arrays.fill(this.popAt, 0L);
      java.util.Arrays.fill(this.waveAt, 0L);
      this.looked = -1;
      this.noting = false;
      this.cameAt = System.nanoTime();
      this.game = s;
   }

   @Override
   boolean load(String kept) {
      Sudoku s = Sudoku.read(kept);
      if (s == null || s.done()) {
         return false;
      }

      this.begin(s);
      return true;
   }

   @Override
   String keep() {
      return this.game == null || this.game.done() ? null : this.game.write();
   }

   @Override
   int level() {
      return this.game == null ? 0 : this.game.level;
   }

   private void look(int cell) {
      if (cell < 0) {
         this.looked = -1;
         return;
      }

      float tx = cell % 9 * CELL;
      float ty = cell / 9 * CELL;
      if (this.looked < 0) {
         this.sx.snap(tx);
         this.sy.snap(ty);
      }

      this.looked = cell;
      this.sx.target = tx;
      this.sy.target = ty;
      sound("block.note_block.hat", 0.15, 1.8);
   }

   private void put(int n) {
      int c = this.looked;
      if (c < 0 || n < 1 || n > 9) {
         return;
      }

      boolean was = this.game.right(c);
      if (!this.game.put(c, n, this.noting)) {
         return;
      }

      long now = System.nanoTime();
      this.popAt[c] = now;
      if (this.noting) {
         sound("block.note_block.hat", 0.3, 1.5);
      } else if (this.game.wrong(c)) {
         sound("block.note_block.bass", 0.5, 0.7);
         this.fx.sparks(0.0, X + (c % 9 + 0.5F) * CELL, Y + (c / 9 + 0.5F) * CELL, 6, 90.0, 4.0, Ui.RED);
      } else if (this.game.right(c) && !was) {
         sound("block.note_block.bell", 0.35, 0.8 + n * 0.1);
         this.full(c);
      }
   }

   /** A row, a column or a box is whole: a wave runs over it, away from the last number. */
   private void full(int cell) {
      long now = System.nanoTime();
      int lines = 0;
      for (int kind = 0; kind < 3; kind++) {
         boolean all = true;
         for (int i = 0; i < 81; i++) {
            all &= !in(kind, cell, i) || this.game.right(i);
         }

         if (all) {
            lines++;
            for (int i = 0; i < 81; i++) {
               if (in(kind, cell, i)) {
                  this.waveAt[i] = now + (long)(Math.hypot(i % 9 - cell % 9, i / 9 - cell / 9) * 0.045E9);
               }
            }
         }
      }

      if (lines > 0) {
         sound("entity.experience_orb.pickup", 0.4, 0.9 + lines * 0.2);
      }

      if (this.game.done()) {
         for (int i = 0; i < 81; i++) {
            this.waveAt[i] = now + (long)((i % 9 + i / 9) * 0.05E9);
         }
      }
   }

   private static boolean in(int kind, int a, int b) {
      return switch (kind) {
         case 0 -> a / 9 == b / 9;
         case 1 -> a % 9 == b % 9;
         default -> a / 27 == b / 27 && a % 9 / 3 == b % 9 / 3;
      };
   }

   @Override
   void press(float x, float y) {
      int cx = (int)Math.floor((x - X) / CELL);
      int cy = (int)Math.floor((y - Y) / CELL);
      if (cx >= 0 && cy >= 0 && cx < 9 && cy < 9) {
         this.look(cy * 9 + cx);
      }
   }

   @Override
   void drag(float x, float y) {
      int cx = (int)Math.floor((x - X) / CELL);
      int cy = (int)Math.floor((y - Y) / CELL);
      if (this.looked >= 0 && cx >= 0 && cy >= 0 && cx < 9 && cy < 9 && cy * 9 + cx != this.looked) {
         this.look(cy * 9 + cx);
      }
   }

   @Override
   boolean writes() {
      return true;
   }

   @Override
   boolean typed(String text) {
      for (char c : text.toCharArray()) {
         int n = Character.digit(c, 10);
         if (n > 0) {
            this.put(n);
         } else if (c == 'n' || c == 'N' || c == ' ') {
            this.noting = !this.noting;
         } else if (c == '0') {
            this.erase();
         }
      }

      return true;
   }

   @Override
   boolean key(int key) {
      int c = Math.max(0, this.looked);
      if (key == Keys.BACKSPACE || key == Keys.DELETE) {
         this.erase();
      } else if (key == Keys.LEFT) {
         this.look(c / 9 * 9 + (c + 8) % 9);
      } else if (key == Keys.RIGHT) {
         this.look(c / 9 * 9 + (c + 1) % 9);
      } else if (key == Keys.UP) {
         this.look((c + 72) % 81);
      } else if (key == Keys.DOWN) {
         this.look((c + 9) % 81);
      } else {
         return false;
      }

      return true;
   }

   private void erase() {
      if (this.looked >= 0 && this.game.erase(this.looked)) {
         sound("block.wool.break", 0.3, 1.4);
      }
   }

   private void hint() {
      int c = this.game.hint(this.looked, this.random);
      if (c >= 0) {
         this.look(c);
         this.popAt[c] = System.nanoTime();
         this.fx.ring(0.0, X + (c % 9 + 0.5F) * CELL, Y + (c / 9 + 0.5F) * CELL, 8.0, 46.0, 0.5, this.accent);
         this.full(c);
      }
   }

   @Override
   void render(Graphics2D g, PhoneOS os, float mx, float my, double dt) {
      Sudoku s = this.game;
      if (!s.done()) {
         s.seconds += Math.min(1.5, dt);
      }

      float step = (float)Math.min(0.05, dt);
      this.sx.step(step);
      this.sy.step(step);
      g.setColor(Ui.CARD);
      g.fill(Ui.round(X - 5.0F, Y - 5.0F, CELL * 9.0F + 10.0F, CELL * 9.0F + 10.0F, 16.0F));
      int looked = this.looked;
      int same = looked >= 0 ? s.value[looked] : 0;
      for (int i = 0; i < 81; i++) {
         float x = X + i % 9 * CELL;
         float y = Y + i / 9 * CELL;
         Color tint = null;
         if (looked >= 0 && i != looked) {
            tint = same != 0 && s.value[i] == same ? Ui.alpha(this.accent, 78) : Sudoku.sees(looked, i) ? Ui.alpha(this.accent, 22) : null;
         }

         if (tint != null) {
            g.setColor(tint);
            g.fill(new Rectangle2D.Float(x, y, CELL, CELL));
         }

         double w = ago(this.waveAt[i]) / 0.5;
         if (w > 0.0 && w < 1.0) {
            g.setColor(Ui.alpha(this.accent, (int)(190 * Math.sin(w * Math.PI))));
            float in = (float)(6.0 * (1.0 - Math.sin(w * Math.PI)));
            g.fill(Ui.round(x + in, y + in, CELL - in * 2.0F, CELL - in * 2.0F, 8.0F));
         }
      }

      if (looked >= 0) {
         // The mark is drawn out on its way, and keeps its size.
         float vx = Math.min(0.35F, Math.abs(this.sx.v) / 2600.0F);
         float vy = Math.min(0.35F, Math.abs(this.sy.v) / 2600.0F);
         float kx = (1.0F + vx) / (1.0F + vy);
         Object[] still = Motion.scale(g, X + this.sx.x + CELL * 0.5F, Y + this.sy.x + CELL * 0.5F, kx, 1.0F / kx, 1.0F);
         g.setColor(Ui.alpha(this.accent, 120));
         g.fill(Ui.round(X + this.sx.x + 2.0F, Y + this.sy.x + 2.0F, CELL - 4.0F, CELL - 4.0F, 10.0F));
         Motion.back(g, still);
      }

      g.setColor(Ui.SEPARATOR);
      for (int i = 1; i < 9; i++) {
         if (i % 3 != 0) {
            g.fill(new Rectangle2D.Float(X + i * CELL - 0.5F, Y, 1.0F, CELL * 9.0F));
            g.fill(new Rectangle2D.Float(X, Y + i * CELL - 0.5F, CELL * 9.0F, 1.0F));
         }
      }

      g.setColor(Ui.GRAY);
      for (int i = 3; i < 9; i += 3) {
         g.fill(new Rectangle2D.Float(X + i * CELL - 1.2F, Y, 2.4F, CELL * 9.0F));
         g.fill(new Rectangle2D.Float(X, Y + i * CELL - 1.2F, CELL * 9.0F, 2.4F));
      }

      Font own = os.fonts.regular(31.0F);
      Font given = os.fonts.semibold(31.0F);
      Font small = os.fonts.regular(14.0F);
      double since = ago(this.cameAt);
      for (int i = 0; i < 81; i++) {
         float cx = X + (i % 9 + 0.5F) * CELL;
         float cy = Y + (i / 9 + 0.5F) * CELL;
         if (s.value[i] != 0) {
            boolean wrong = s.wrong(i);
            double in = Motion.late(since, i % 9 + i / 9, 0.03, 0.4);
            double t = ago(this.popAt[i]) / POP;
            float k = Motion.over(in);
            float dx = 0.0F;
            if (t < 1.0) {
               k *= Motion.over(t * 1.2);
               dx = wrong ? (float)(Math.sin(t * 24.0) * 7.0 * (1.0 - t)) : 0.0F;
            }

            double w = ago(this.waveAt[i]) / 0.5;
            k *= w > 0.0 && w < 1.0 ? 1.0F + 0.28F * (float)Math.sin(w * Math.PI) : 1.0F;
            if (k > 0.01F) {
               Object[] still = Motion.scale(g, cx, cy, k, k, 1.0F);
               Ui.center(g, s.given[i] ? given : own, wrong ? Ui.RED : s.given[i] ? Ui.LABEL : this.accent, Integer.toString(s.value[i]), cx + dx, cy + 11.0F);
               Motion.back(g, still);
            }
         } else if (s.notes[i] != 0) {
            for (int n = 0; n < 9; n++) {
               if ((s.notes[i] & 1 << n) != 0) {
                  Ui.center(g, small, same == n + 1 ? this.accent : Ui.SECONDARY, Integer.toString(n + 1), cx + (n % 3 - 1) * 15.0F, cy + (n / 3 - 1) * 15.0F + 5.0F);
               }
            }
         }
      }

      float bw = (WIDE - 30.0F) / 4.0F;
      this.button(g, os, LEFT, TOOLS, bw, 76.0F, Icons.REPLY, "Undo", false, () -> {
         if (s.undo()) {
            sound("block.wool.break", 0.3, 1.1);
         }
      });
      this.button(g, os, LEFT + bw + 10.0F, TOOLS, bw, 76.0F, Icons.TRASH, "Erase", false, this::erase);
      this.button(g, os, LEFT + (bw + 10.0F) * 2.0F, TOOLS, bw, 76.0F, PENCIL, "Notes", this.noting, () -> this.noting = !this.noting);
      this.button(g, os, LEFT + (bw + 10.0F) * 3.0F, TOOLS, bw, 76.0F, BULB, "Hint", false, this::hint);
      float nw = WIDE / 9.0F;
      Font nf = os.fonts.regular(36.0F);
      for (int n = 1; n <= 9; n++) {
         int k = n;
         int left = s.left(n);
         float x = LEFT + (n - 1) * nw;
         g.setColor(Ui.alpha(Ui.CARD, left == 0 ? 90 : 255));
         g.fill(Ui.round(x + 2.0F, PAD, nw - 4.0F, 84.0F, 14.0F));
         Ui.center(g, nf, left == 0 ? Ui.TERTIARY : this.accent, Integer.toString(n), x + nw * 0.5F, PAD + 46.0F);
         Ui.center(g, small, Ui.SECONDARY, left == 0 ? "" : Integer.toString(left), x + nw * 0.5F, PAD + 70.0F);
         if (left > 0) {
            this.hits.add(x, PAD - 4.0F, nw, 92.0F, () -> this.put(k));
         }
      }

      this.fx.draw(g, small);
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
      return new String[]{"Mistakes", Integer.toString(this.game.mistakes)};
   }

   /** With hints it is solved, but no record. */
   @Override
   boolean record() {
      return this.game.hints == 0;
   }

   @Override
   int fingers() {
      return this.looked * 2 + (this.noting ? 1 : 0) + java.util.Arrays.hashCode(this.game.value) + java.util.Arrays.hashCode(this.game.notes);
   }

   @Override
   boolean over() {
      return this.game.done() && ago(this.waveAt[80]) > 0.6;
   }

   @Override
   boolean won() {
      return true;
   }

   @Override
   boolean moving() {
      if (super.moving() || this.buttonMoves() || ago(this.cameAt) < 1.0 || !this.sx.settled() || !this.sy.settled()) {
         return true;
      }

      for (int i = 0; i < 81; i++) {
         if (ago(this.popAt[i]) < POP + 0.05 || this.waveAt[i] != 0L && ago(this.waveAt[i]) < 0.7) {
            return true;
         }
      }

      return false;
   }
}
