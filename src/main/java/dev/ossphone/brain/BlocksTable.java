package dev.ossphone.brain;

import dev.ossphone.os.Icons;
import dev.ossphone.os.Keys;
import dev.ossphone.os.Motion;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.geom.Path2D;
import java.util.List;

/** Falling blocks on the screen. */
final class BlocksTable extends Table {
   private static final int W = Blocks.W;
   private static final int H = Blocks.H;
   private static final float CELL = 37.0F;
   private static final float X = LEFT;
   private static final float Y = TOP;
   private static final float SIDE = X + W * CELL + 12.0F;
   private static final float SIDE_W = PhoneOS.W - LEFT - SIDE;
   private static final float PAD = Y + H * CELL + 16.0F;
   private static final double CLEAR = 0.34;
   private static final double FALL = 0.26;
   /** A key that is held: when it repeats first, and how often then. */
   private static final double FIRST = 0.17;
   private static final double EACH = 0.045;
   private static final Color[] PAINT = {new Color(0x35C7E8), new Color(0xF6C63C), new Color(0xB36BEA), new Color(0x4C7DF0), new Color(0x58C96B), new Color(0xEF5B62), new Color(0xF59440)};
   static final Icons.Glyph TURN = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.setStroke(new java.awt.BasicStroke(size * 0.11F, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
      float r = size * 0.36F;
      g.draw(new java.awt.geom.Arc2D.Float(cx - r, cy - r, r * 2.0F, r * 2.0F, 40.0F, 280.0F, java.awt.geom.Arc2D.OPEN));
      Path2D.Float p = new Path2D.Float();
      p.moveTo(cx + r * 0.3F, cy - r * 0.62F);
      p.lineTo(cx + r * 0.82F, cy - r * 0.64F);
      p.lineTo(cx + r * 0.84F, cy - r * 1.2F);
      g.draw(p);
   };
   private static final Icons.Glyph DROP = (g, cx, cy, size, c) -> {
      Icons.ARROW_DOWN.draw(g, cx, cy - size * 0.1F, size * 0.8F, c);
      g.setColor(c);
      g.fill(Ui.round(cx - size * 0.36F, cy + size * 0.38F, size * 0.72F, size * 0.1F, size * 0.05F));
   };

   private Blocks game;
   private boolean paused;
   private boolean fast;
   private int way;
   private double heldFor;
   private int repeats;
   private int[] before;
   private List<Integer> cleared = List.of();
   private long clearedAt;
   private Blocks.Landed landed;
   private long landedAt;
   /** Where the piece is drawn: it glides after the one of the rules. */
   private float px;
   private float py;
   private float turned;
   private int shownKind = -1;
   private long overAt;
   private boolean dragged;
   private float dragX;
   private float dragY;
   private float pressY;
   private long pressAt;

   @Override
   void start(int level) {
      this.game = new Blocks(this.random);
      this.paused = false;
      this.fast = false;
      this.way = 0;
      this.cleared = List.of();
      this.landed = null;
      this.overAt = 0L;
      this.shownKind = -1;
   }

   private boolean clearing() {
      return !this.cleared.isEmpty() && ago(this.clearedAt) < CLEAR;
   }

   private boolean plays() {
      return !this.paused && !this.game.over && !this.clearing();
   }

   private void move(int dx) {
      if (this.plays() && this.game.move(dx)) {
         sound("block.note_block.hat", 0.16, 1.7);
      }
   }

   private void turn() {
      if (this.plays() && this.game.turn(false)) {
         this.turned = -1.0F;
         sound("block.note_block.hat", 0.22, 1.3);
      }
   }

   private void hold() {
      if (this.plays() && this.game.hold()) {
         sound("item.armor.equip_leather", 0.4, 1.4);
      }
   }

   private void drop() {
      if (this.plays()) {
         int[] from = this.game.cells(0);
         int room = this.game.room();
         Color c = PAINT[this.game.kind];
         this.keepField();
         Blocks.Landed l = this.game.drop();
         if (room > 1) {
            for (int i = 0; i < 8; i += 2) {
               float x = X + (from[i] + 0.5F) * CELL;
               this.fx.streak(x, Y + Math.max(0, from[i + 1]) * CELL, x, Y + (from[i + 1] + room) * CELL, CELL * 0.8, c);
            }
         }

         this.shake(Math.min(7.0, 2.0 + room * 0.3));
         this.lands(l, true);
      }
   }

   private void keepField() {
      this.before = this.game.field.clone();
   }

   private void lands(Blocks.Landed l, boolean hard) {
      if (l == null) {
         return;
      }

      this.landed = l;
      this.landedAt = System.nanoTime();
      this.fast = false;
      sound("block.wood.place", hard ? 0.6 : 0.35, hard ? 0.8 : 1.1);
      for (int i = 0; i < 8; i += 2) {
         if (l.cells()[i + 1] >= 0) {
            this.before[l.cells()[i + 1] * W + l.cells()[i]] = l.kind() + 1;
         }

         if (hard) {
            this.fx.chips(0.0, X + (l.cells()[i] + 0.5F) * CELL, Y + (l.cells()[i + 1] + 1) * CELL, 2, 90.0, 5.0, PAINT[l.kind()]);
         }
      }

      this.cleared = l.rows();
      if (!l.rows().isEmpty()) {
         this.clearedAt = this.landedAt;
         int n = l.rows().size();
         sound("block.amethyst_block.chime", 0.8, 0.8 + n * 0.2);
         float mid = Y + (l.rows().get(0) + l.rows().get(l.rows().size() - 1) + 1) * 0.5F * CELL;
         for (int r : l.rows()) {
            for (int c = 0; c < W; c += 2) {
               Color p = PAINT[Math.max(1, this.before[r * W + c]) - 1];
               this.fx.sparks(Math.abs(c - 4.5) * 0.02, X + (c + 0.5F) * CELL, Y + (r + 0.5F) * CELL, 3, 190.0, 6.0, p, Color.WHITE);
            }
         }

         String[] words = {"", "Nice!", "Double!", "Triple!", "Four at once!"};
         this.fx.text(0.05, X + W * CELL * 0.5F, mid, dev.ossphone.os.Lang.t(words[n]), Color.WHITE);
         if (this.game.chain > 1) {
            this.fx.text(0.2, X + W * CELL * 0.5F, mid + 38.0F, dev.ossphone.os.Lang.f("{} in a row", this.game.chain), new Color(0xFFD257));
         }

         if (n == 4) {
            this.shake(11.0);
            sound("entity.firework_rocket.blast", 0.6, 1.1);
         }
      }

      if (this.game.over) {
         this.overAt = System.nanoTime();
         sound("block.note_block.bass", 0.7, 0.6);
      }
   }

   @Override
   boolean walks() {
      return !this.paused;
   }

   @Override
   void held(int key, boolean down) {
      if (key == Keys.LEFT || key == Keys.RIGHT) {
         int w = key == Keys.LEFT ? -1 : 1;
         if (down) {
            this.way = w;
            this.heldFor = 0.0;
            this.repeats = 0;
            this.move(w);
         } else if (this.way == w) {
            this.way = 0;
         }
      } else if (key == Keys.DOWN) {
         this.fast = down;
      } else if (down && key == Keys.UP) {
         this.turn();
      } else if (down && key == Keys.SPACE) {
         this.drop();
      } else if (down && key == Keys.DASH) {
         this.hold();
      }
   }

   @Override
   boolean key(int key) {
      if (this.paused) {
         this.paused = false;
         return true;
      }

      return false;
   }

   @Override
   void rest() {
      this.paused = !this.game.over;
      this.fast = false;
      this.way = 0;
   }

   @Override
   void press(float x, float y) {
      if (this.paused) {
         this.paused = false;
         return;
      }

      this.dragged = false;
      this.dragX = x;
      this.dragY = y;
      this.pressY = y;
      this.pressAt = System.nanoTime();
   }

   @Override
   void drag(float x, float y) {
      while (Math.abs(x - this.dragX) > CELL) {
         int d = x < this.dragX ? -1 : 1;
         this.dragX += d * CELL;
         this.dragged = true;
         this.move(d);
      }

      this.fast = y - this.dragY > CELL * 1.5F;
      this.dragged |= this.fast;
   }

   @Override
   void release(float x, float y) {
      if (this.pressAt == 0L) {
         return;
      }

      boolean quick = ago(this.pressAt) < 0.25;
      this.pressAt = 0L;
      this.fast = false;
      if (quick && y - this.pressY > 90.0F) {
         this.drop();
      } else if (!this.dragged && quick && x < SIDE) {
         this.turn();
      }
   }

   private void go(double dt) {
      if (!this.plays()) {
         return;
      }

      if (this.way != 0) {
         this.heldFor += dt;
         while (this.heldFor > FIRST + this.repeats * EACH) {
            this.repeats++;
            this.move(this.way);
         }
      }

      this.keepField();
      this.lands(this.game.tick(dt, this.fast), false);
   }

   @Override
   void render(Graphics2D g, PhoneOS os, float mx, float my, double dt) {
      if (dt > 0.5) {
         // The phone was away, or the game stood still.
         dt = 0.0;
      }

      this.go(dt);
      java.awt.geom.AffineTransform at = g.getTransform();
      this.tremble(g);
      g.setColor(new Color(0x14161F));
      g.fill(Ui.round(X - 4.0F, Y - 4.0F, W * CELL + 8.0F, H * CELL + 8.0F, 12.0F));
      g.setColor(new Color(255, 255, 255, 12));
      for (int c = 1; c < W; c++) {
         g.fill(new java.awt.geom.Rectangle2D.Float(X + c * CELL - 0.5F, Y, 1.0F, H * CELL));
      }

      for (int r = 1; r < H; r++) {
         g.fill(new java.awt.geom.Rectangle2D.Float(X, Y + r * CELL - 0.5F, W * CELL, 1.0F));
      }

      java.awt.Shape clip = g.getClip();
      g.clip(new java.awt.geom.Rectangle2D.Float(X - 4.0F, Y - 4.0F, W * CELL + 8.0F, H * CELL + 8.0F));
      this.field(g);
      if (!this.game.over && !this.clearing()) {
         this.piece(g, dt);
      }

      g.setClip(clip);
      g.setTransform(at);
      this.side(g, os);
      this.fx.draw(g, os.fonts.semibold(34.0F));
      if (this.paused) {
         g.setColor(new Color(10, 12, 20, 190));
         g.fill(Ui.round(X - 4.0F, Y - 4.0F, W * CELL + 8.0F, H * CELL + 8.0F, 12.0F));
         Ui.center(g, os.fonts.semibold(32.0F), Color.WHITE, "Paused", X + W * CELL * 0.5F, Y + H * CELL * 0.46F);
         Ui.center(g, os.fonts.regular(19.0F), new Color(255, 255, 255, 190), "Tap to go on", X + W * CELL * 0.5F, Y + H * CELL * 0.46F + 34.0F);
      }

      float bw = (WIDE - 40.0F) / 5.0F;
      float bh = Math.min(92.0F, END - PAD);
      this.button(g, os, LEFT, PAD, bw, bh, Icons.CHEVRON_LEFT, "Left", false, () -> this.move(-1));
      this.button(g, os, LEFT + bw + 10.0F, PAD, bw, bh, Icons.CHEVRON_RIGHT, "Right", false, () -> this.move(1));
      this.button(g, os, LEFT + (bw + 10.0F) * 2.0F, PAD, bw, bh, TURN, "Turn", false, this::turn);
      this.button(g, os, LEFT + (bw + 10.0F) * 3.0F, PAD, bw, bh, Icons.FLIP, "Keep", false, this::hold);
      this.button(g, os, LEFT + (bw + 10.0F) * 4.0F, PAD, bw, bh, DROP, "Drop", true, this::drop);
   }

   private void field(Graphics2D g) {
      double t = ago(this.clearedAt);
      boolean clears = this.clearing();
      int[] cells = clears ? this.before : this.game.field;
      double over = this.overAt == 0L ? -1.0 : ago(this.overAt);
      int fallen = 0;
      for (int r = H - 1; r >= 0; r--) {
         // How far this row has still to fall: as many rows as went away below where it was.
         double lift = 0.0;
         if (!clears && !this.cleared.isEmpty() && t < CLEAR + FALL) {
            int old = r;
            for (int i = 0; i < this.cleared.size(); i++) {
               int gone = this.cleared.get(this.cleared.size() - 1 - i);
               old = old <= gone ? old - 1 : old;
            }

            fallen = r - old;
            double k = (t - CLEAR) / FALL;
            lift = fallen * (1.0 - Motion.ease(Math.min(1.0, k * 1.5))) + (k > 0.66 ? 0.0 : 0.0);
         }

         boolean full = clears && this.cleared.contains(r);
         for (int c = 0; c < W; c++) {
            int v = cells[r * W + c];
            if (v == 0) {
               continue;
            }

            float x = X + c * CELL;
            float y = (float)(Y + (r - lift) * CELL);
            float sx = 1.0F;
            float sy = 1.0F;
            float white = 0.0F;
            if (full) {
               // From the middle outwards: light, then gone.
               double k = Math.max(0.0, Math.min(1.0, (t - Math.abs(c - 4.5) * 0.022) / 0.2));
               white = (float)Math.sin(Math.min(1.0, k * 1.4) * Math.PI * 0.5);
               sx = sy = 1.0F - Motion.away(k);
               if (k >= 1.0) {
                  continue;
               }
            } else if (this.landed != null && ago(this.landedAt) < 0.28 && this.lay(r, c) && (clears || this.cleared.isEmpty())) {
               double k = ago(this.landedAt) / 0.28;
               white = (float)(0.55 * (1.0 - k));
               float[] f = Motion.land(k, 0.16);
               sx = f[0];
               sy = f[1];
            }

            boolean grey = over > 0.0 && (H - r) * 0.035 < over;
            block(g, x, y, CELL, grey ? new Color(0x5A5F6E) : PAINT[v - 1], sx, sy, white);
         }
      }
   }

   private boolean lay(int r, int c) {
      int[] at = this.landed.cells();
      for (int i = 0; i < 8; i += 2) {
         if (at[i] == c && at[i + 1] == r) {
            return true;
         }
      }

      return false;
   }

   private void piece(Graphics2D g, double dt) {
      int room = this.game.room();
      int[] ghost = this.game.cells(room);
      Color c = PAINT[this.game.kind];
      g.setStroke(new java.awt.BasicStroke(2.0F));
      for (int i = 0; i < 8; i += 2) {
         if (ghost[i + 1] >= 0) {
            g.setColor(Ui.alpha(c, 46));
            g.fill(Ui.round(X + ghost[i] * CELL + 3.0F, Y + ghost[i + 1] * CELL + 3.0F, CELL - 6.0F, CELL - 6.0F, 7.0F));
            g.setColor(Ui.alpha(c, 130));
            g.draw(Ui.round(X + ghost[i] * CELL + 3.0F, Y + ghost[i + 1] * CELL + 3.0F, CELL - 6.0F, CELL - 6.0F, 7.0F));
         }
      }

      boolean fresh = this.shownKind != this.game.kind || Math.abs(this.py - this.game.y) > 4.0F;
      this.shownKind = this.game.kind;
      if (fresh) {
         this.px = this.game.x;
         this.py = this.game.y;
      }

      // It is where the rules have it a moment later; never behind by more than a cell.
      float k = (float)(1.0 - Math.exp(-dt * 34.0));
      this.px += (this.game.x - this.px) * k;
      this.py += (this.game.y - this.py) * (float)(1.0 - Math.exp(-dt * 26.0));
      this.py = Math.max(this.py, this.game.y - 1.0F);
      this.turned *= (float)Math.exp(-dt * 22.0);
      float ox = (this.px - this.game.x) * CELL;
      float oy = (this.py - this.game.y) * CELL;
      int[] at = this.game.cells(0);
      float mx = 0.0F;
      float my = 0.0F;
      for (int i = 0; i < 8; i += 2) {
         mx += (at[i] + 0.5F) * CELL / 4.0F;
         my += (at[i + 1] + 0.5F) * CELL / 4.0F;
      }

      java.awt.geom.AffineTransform was = g.getTransform();
      g.translate(ox, oy);
      g.rotate(this.turned * 0.9, X + mx, Y + my);
      for (int i = 0; i < 8; i += 2) {
         block(g, X + at[i] * CELL, Y + at[i + 1] * CELL, CELL, c, 1.0F, 1.0F, 0.0F);
      }

      g.setTransform(was);
   }

   static void block(Graphics2D g, float x, float y, float s, Color c, float sx, float sy, float white) {
      // It stands on its foot, whatever its shape.
      Object[] still = sx == 1.0F && sy == 1.0F ? null : Motion.scale(g, x + s * 0.5F, sx < 1.0F && sy < 1.0F ? y + s * 0.5F : y + s, sx, sy, 1.0F);
      g.setColor(mix(c, Color.BLACK, 0.28F));
      g.fill(Ui.round(x + 1.0F, y + 1.0F, s - 2.0F, s - 2.0F, s * 0.2F));
      g.setColor(mix(c, Color.WHITE, white));
      g.fill(Ui.round(x + 1.0F, y + 1.0F, s - 2.0F, s - 5.0F, s * 0.2F));
      g.setColor(new Color(255, 255, 255, 70));
      g.fill(Ui.round(x + s * 0.16F, y + s * 0.13F, s * 0.68F, s * 0.17F, s * 0.08F));
      if (still != null) {
         Motion.back(g, still);
      }
   }

   static Color mix(Color a, Color b, float k) {
      float t = Math.max(0.0F, Math.min(1.0F, k));
      return new Color((int)(a.getRed() + (b.getRed() - a.getRed()) * t), (int)(a.getGreen() + (b.getGreen() - a.getGreen()) * t), (int)(a.getBlue() + (b.getBlue() - a.getBlue()) * t));
   }

   private void side(Graphics2D g, PhoneOS os) {
      Font f = os.fonts.regular(15.0F);
      int[] next = this.game.next(3);
      box(g, f, "Next", Y - 4.0F, 272.0F);
      double k = this.landed == null ? 1.0 : Math.min(1.0, ago(this.landedAt) / 0.25);
      for (int i = 0; i < 3; i++) {
         // The queue moves up when one is taken.
         float y = Y + 74.0F + i * 78.0F + (1.0F - Motion.over(k)) * 60.0F;
         small(g, next[i], SIDE + SIDE_W * 0.5F, y, i == 0 ? 19.0F : 16.0F, 1.0F);
      }

      box(g, f, "Kept", Y + 282.0F, 116.0F);
      if (this.game.held >= 0) {
         small(g, this.game.held, SIDE + SIDE_W * 0.5F, Y + 352.0F, 18.0F, 1.0F);
      }

      this.hits.add(SIDE, Y + 282.0F, SIDE_W, 116.0F, this::hold);
      box(g, f, "Rows", Y + 412.0F, 84.0F);
      Ui.center(g, os.fonts.semibold(28.0F), Ui.LABEL, Integer.toString(this.game.rows), SIDE + SIDE_W * 0.5F, Y + 476.0F);
      box(g, f, "Level", Y + 506.0F, 84.0F);
      Ui.center(g, os.fonts.semibold(28.0F), this.accent, Integer.toString(this.game.level()), SIDE + SIDE_W * 0.5F, Y + 570.0F);
      this.button(g, os, SIDE, Y + H * CELL - 62.0F, SIDE_W, 66.0F, this.paused ? Icons.CHEVRON_RIGHT : PAUSE, "Pause", false, () -> this.paused = !this.paused && !this.game.over);
   }

   private static final Icons.Glyph PAUSE = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.fill(Ui.round(cx - size * 0.28F, cy - size * 0.34F, size * 0.18F, size * 0.68F, size * 0.06F));
      g.fill(Ui.round(cx + size * 0.1F, cy - size * 0.34F, size * 0.18F, size * 0.68F, size * 0.06F));
   };

   private static void box(Graphics2D g, Font f, String title, float y, float h) {
      g.setColor(Ui.CARD);
      g.fill(Ui.round(SIDE, y, SIDE_W, h, 14.0F));
      String s = dev.ossphone.os.Lang.t(title);
      Ui.center(g, Ui.smaller(g, f, s, SIDE_W - 8.0F), Ui.SECONDARY, title, SIDE + SIDE_W * 0.5F, y + 24.0F);
   }

   static void small(Graphics2D g, int kind, float cx, float cy, float s, float scale) {
      int[] l = Blocks.look(kind);
      float x0 = 9.0F;
      float x1 = 0.0F;
      float y0 = 9.0F;
      float y1 = 0.0F;
      for (int i = 1; i < 9; i += 2) {
         x0 = Math.min(x0, l[i]);
         x1 = Math.max(x1, l[i] + 1);
         y0 = Math.min(y0, l[i + 1]);
         y1 = Math.max(y1, l[i + 1] + 1);
      }

      for (int i = 1; i < 9; i += 2) {
         block(g, cx + (l[i] - (x0 + x1) * 0.5F) * s, cy + (l[i + 1] - (y0 + y1) * 0.5F) * s, s, PAINT[kind], scale, scale, 0.0F);
      }
   }

   @Override
   long score() {
      return this.game.score;
   }

   @Override
   boolean over() {
      return this.game.over && ago(this.overAt) > 1.1;
   }

   @Override
   boolean won() {
      return false;
   }

   @Override
   boolean moving() {
      return super.moving() || !this.paused && !this.over() || this.buttonMoves();
   }
}
