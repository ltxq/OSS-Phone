package dev.ossphone.brain;

import dev.ossphone.os.Icons;
import dev.ossphone.os.Keys;
import dev.ossphone.os.Motion;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.util.List;

/** 2048 on the screen. */
final class MergeTable extends Table {
   private static final int N = Merge.N;
   private static final float SIDE = 466.0F;
   private static final float X = (PhoneOS.W - SIDE) * 0.5F;
   private static final float Y = TOP + 70.0F;
   private static final float GAP = 11.0F;
   private static final float CELL = (SIDE - GAP * (N + 1)) / N;
   private static final double SLIDE = 0.13;
   private static final double LAND = 0.32;
   private static final Color[] PAINT = {new Color(0xEFE3D3), new Color(0xF3D9B4), new Color(0xF6B27A), new Color(0xF79A5F), new Color(0xF57C5E), new Color(0xF0563B),
      new Color(0xF2CF6A), new Color(0xF0C548), new Color(0xEDBB2D), new Color(0xE9AE12), new Color(0xE2A000), new Color(0x7C5CE0), new Color(0x5B45C9), new Color(0x3C8FE8), new Color(0x1F6FD0), new Color(0x14A57E), new Color(0x0B7C5E)};

   private Merge game;
   private List<Merge.Went> went = List.of();
   private long movedAt;
   private int fresh = -1;
   private long wonAt;
   private float fromX;
   private float fromY;
   private boolean swipes;
   private long bumpAt;
   private int bumpWay;
   private long gain;

   @Override
   void start(int level) {
      this.begin(new Merge(this.random));
   }

   private void begin(Merge m) {
      this.game = m;
      this.went = List.of();
      this.fresh = -1;
      this.movedAt = System.nanoTime();
      this.wonAt = 0L;
   }

   @Override
   boolean load(String kept) {
      Merge m = Merge.read(kept, this.random);
      if (m == null || m.stuck()) {
         return false;
      }

      this.begin(m);
      return true;
   }

   @Override
   String keep() {
      return this.game == null || this.game.stuck() ? null : this.game.write();
   }

   private void slide(int way) {
      if (this.over()) {
         return;
      }

      long before = this.game.score;
      List<Merge.Went> w = this.game.slide(way);
      if (w.isEmpty()) {
         // A wall: the board leans against it.
         this.bumpAt = System.nanoTime();
         this.bumpWay = way;
         sound("block.wood.hit", 0.25, 0.8);
         return;
      }

      this.went = w;
      this.movedAt = System.nanoTime();
      this.fresh = this.game.add();
      this.gain = this.game.score - before;
      int joined = 0;
      for (Merge.Went one : w) {
         if (one.gone()) {
            joined = Math.max(joined, one.value() * 2);
            this.fx.sparks(SLIDE, cx(one.to()), cy(one.to()), 7, 150.0, 5.0, paint(one.value() * 2), Color.WHITE);
         }
      }

      if (joined > 0) {
         sound("block.note_block.chime", 0.35, 0.6 + Integer.numberOfTrailingZeros(joined) * 0.11);
         this.fx.text(SLIDE, PhoneOS.W * 0.5F, Y - 26.0F, "+" + this.gain, this.accent);
         if (joined >= 512) {
            this.shake(4.0);
         }

         if (joined >= 2048 && !this.game.won) {
            this.game.won = true;
            this.wonAt = System.nanoTime();
            this.fx.paper(PhoneOS.W, PhoneOS.H);
            sound("entity.player.levelup", 0.6, 1.0);
         }
      } else {
         sound("block.wool.step", 0.3, 1.5);
      }
   }

   private static Color paint(int value) {
      return PAINT[Math.min(PAINT.length, Integer.numberOfTrailingZeros(value)) - 1];
   }

   private static float cx(int cell) {
      return X + GAP + cell % N * (CELL + GAP) + CELL * 0.5F;
   }

   private static float cy(int cell) {
      return Y + GAP + cell / N * (CELL + GAP) + CELL * 0.5F;
   }

   @Override
   void press(float x, float y) {
      this.fromX = x;
      this.fromY = y;
      this.swipes = true;
   }

   @Override
   void drag(float x, float y) {
      float dx = x - this.fromX;
      float dy = y - this.fromY;
      if (this.swipes && Math.max(Math.abs(dx), Math.abs(dy)) > 34.0F) {
         this.swipes = false;
         this.slide(Math.abs(dx) > Math.abs(dy) ? dx < 0.0F ? 0 : 1 : dy < 0.0F ? 2 : 3);
      }
   }

   @Override
   boolean walks() {
      return true;
   }

   static int way(int key) {
      return key == Keys.LEFT ? 0 : key == Keys.RIGHT ? 1 : key == Keys.UP ? 2 : key == Keys.DOWN ? 3 : -1;
   }

   @Override
   boolean key(int key) {
      int w = way(key);
      if (w < 0) {
         return false;
      }

      this.slide(w);
      return true;
   }

   @Override
   void held(int key, boolean down) {
      if (down) {
         this.key(key);
      }
   }

   @Override
   void render(Graphics2D g, PhoneOS os, float mx, float my, double dt) {
      Font rule = os.fonts.regular(18.0F);
      Ui.text(g, Ui.smaller(g, rule, dev.ossphone.os.Lang.t("Swipe: two alike become one."), 300.0F), Ui.SECONDARY, "Swipe: two alike become one.", X + 6.0F, Y - 30.0F);
      this.button(g, os, X + SIDE - 92.0F, Y - 78.0F, 92.0F, 66.0F, Icons.REPLY, "Undo", false, () -> {
         if (this.game.undo()) {
            this.went = List.of();
            this.fresh = -1;
            this.movedAt = 0L;
            sound("block.wool.break", 0.3, 1.1);
         }
      });
      java.awt.geom.AffineTransform at = g.getTransform();
      this.tremble(g);
      double b = ago(this.bumpAt) / 0.3;
      if (b < 1.0) {
         double k = Math.sin(b * Math.PI) * 9.0 * (1.0 - b);
         g.translate(this.bumpWay == 0 ? -k : this.bumpWay == 1 ? k : 0.0, this.bumpWay == 2 ? -k : this.bumpWay == 3 ? k : 0.0);
      }

      g.setColor(Ui.dark() ? new Color(0x3A3430) : new Color(0xBBAA98));
      g.fill(Ui.round(X, Y, SIDE, SIDE, 22.0F));
      g.setColor(Ui.dark() ? new Color(0x4A433D) : new Color(0xCDBFB0));
      for (int i = 0; i < N * N; i++) {
         g.fill(Ui.round(cx(i) - CELL * 0.5F, cy(i) - CELL * 0.5F, CELL, CELL, 14.0F));
      }

      double t = ago(this.movedAt);
      if (t < SLIDE) {
         // First those that vanish into others, so that they go under them.
         for (int pass = 0; pass < 2; pass++) {
            for (Merge.Went w : this.went) {
               if (w.gone() == (pass == 0)) {
                  float k = Motion.ease(t / SLIDE);
                  float x = cx(w.from()) + (cx(w.to()) - cx(w.from())) * k;
                  float y = cy(w.from()) + (cy(w.to()) - cy(w.from())) * k;
                  float far = Math.abs(w.from() - w.to()) == 0 ? 0.0F : 0.14F * (float)Math.sin(k * Math.PI);
                  boolean flat = w.from() / N == w.to() / N;
                  this.tile(g, os, w.value(), x, y, flat ? 1.0F + far : 1.0F / (1.0F + far), flat ? 1.0F / (1.0F + far) : 1.0F + far);
               }
            }
         }
      } else {
         double after = (t - SLIDE) / LAND;
         for (int i = 0; i < N * N; i++) {
            Merge.Tile tile = this.game.cells[i];
            if (tile == null) {
               continue;
            }

            float sx = 1.0F;
            float sy = 1.0F;
            if (after < 1.0) {
               if (i == this.fresh || this.went.isEmpty()) {
                  sx = sy = Motion.over(after * 1.3);
               } else {
                  int cell = i;
                  if (this.went.stream().anyMatch(w -> w.gone() && w.to() == cell)) {
                     float k = 1.0F + 0.2F * (float)Math.sin(Math.min(1.0, after * 1.6) * Math.PI);
                     float[] f = Motion.land(after, 0.12);
                     sx = k * f[0];
                     sy = k * f[1];
                  }
               }
            }

            if (sx > 0.01F) {
               this.tile(g, os, tile.value, cx(i), cy(i), sx, sy);
            }
         }
      }

      g.setTransform(at);
      this.fx.draw(g, os.fonts.semibold(30.0F));
   }

   private void tile(Graphics2D g, PhoneOS os, int value, float x, float y, float sx, float sy) {
      Object[] still = Motion.scale(g, x, y, sx, sy, 1.0F);
      Color c = paint(value);
      if (value >= 128) {
         g.setColor(Ui.alpha(c, 70));
         g.fill(Ui.round(x - CELL * 0.5F - 4.0F, y - CELL * 0.5F - 4.0F, CELL + 8.0F, CELL + 8.0F, 18.0F));
      }

      g.setColor(c);
      g.fill(Ui.round(x - CELL * 0.5F, y - CELL * 0.5F, CELL, CELL, 14.0F));
      String s = Integer.toString(value);
      Font f = os.fonts.semibold(s.length() < 3 ? 48.0F : s.length() == 3 ? 40.0F : s.length() == 4 ? 32.0F : s.length() == 5 ? 26.0F : 21.0F);
      Ui.center(g, f, value <= 4 ? new Color(0x6E6155) : Color.WHITE, s, x, y + f.getSize2D() * 0.36F);
      Motion.back(g, still);
   }

   @Override
   long score() {
      return this.game.score;
   }

   @Override
   String[] also() {
      return new String[]{"Highest", Integer.toString(this.game.highest())};
   }

   @Override
   boolean over() {
      return this.game.stuck() && ago(this.movedAt) > 0.9;
   }

   @Override
   boolean won() {
      return this.game.won;
   }

   @Override
   boolean moving() {
      return super.moving() || this.buttonMoves() || ago(this.movedAt) < 1.0 || ago(this.bumpAt) < 0.35;
   }
}
