package dev.ossphone.brain;

import dev.ossphone.os.Icons;
import dev.ossphone.os.Motion;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import java.awt.Color;
import java.awt.Graphics2D;
import java.util.Arrays;

/** Matching pairs on the screen. */
final class PairsTable extends Table {
   private static final float GAP = 10.0F;
   private static final double FLIP = 0.32;
   private static final double HOP = 0.55;
   /** How long a wrong pair stays open. */
   private static final double LOOK = 0.95;
   private static final Icons.Glyph[] FACES = {Icons.HEART, Icons.SUN, Icons.MOON, Icons.BOLT, Icons.CLOUD, Icons.SNOW, Icons.ROCKET, Icons.GLOBE, Icons.LAYERS, Icons.PALETTE, Icons.TACK, Icons.LOCK, Icons.VIDEO, Icons.PHOTO, Icons.ALARM};
   private static final Color[] PAINT = {new Color(0xF0506E), new Color(0xF5A524), new Color(0x6C6BE0), new Color(0xE0B400), new Color(0x3FA4EA), new Color(0x39BFD6), new Color(0xEF6B3A), new Color(0x2FAE66), new Color(0x8D5BD6), new Color(0xD64FA8),
      new Color(0xC9483C), new Color(0x5B708C), new Color(0x2B86C5), new Color(0x1D9E8C), new Color(0xA26A3A)};

   private volatile Pairs game;
   private boolean[] shownUp;
   private long[] flipAt;
   private long[] hopAt;
   private long wrongAt;
   private long cameAt;
   private long endAt;
   private float w;
   private float h;
   private float x;
   private float y;

   @Override
   void start(int level) {
      Pairs p = new Pairs(Math.max(0, Math.min(2, level)), this.random);
      int n = p.face.length;
      this.shownUp = new boolean[n];
      this.flipAt = new long[n];
      this.hopAt = new long[n];
      this.w = (WIDE - GAP * (p.w - 1)) / p.w;
      this.h = Math.min(this.w * 1.32F, (END - TOP - 20.0F - GAP * (p.h - 1)) / p.h);
      this.x = LEFT;
      this.y = TOP + (END - TOP - (this.h + GAP) * p.h + GAP) * 0.5F;
      this.wrongAt = 0L;
      this.endAt = 0L;
      this.cameAt = System.nanoTime();
      this.game = p;
   }

   @Override
   int level() {
      return this.game == null ? 0 : this.game.level;
   }

   @Override
   void press(float px, float py) {
      int cx = (int)Math.floor((px - this.x) / (this.w + GAP));
      int cy = (int)Math.floor((py - this.y) / (this.h + GAP));
      if (cx < 0 || cy < 0 || cx >= this.game.w || cy >= this.game.h || ago(this.cameAt) < 0.5) {
         return;
      }

      int i = cy * this.game.w + cx;
      Pairs.Turned t = this.game.turn(i);
      long now = System.nanoTime();
      switch (t) {
         case FIRST -> sound("item.book.page_turn", 0.6, 1.2);
         case PAIR -> {
            for (int k = 0; k < this.game.face.length; k++) {
               if (this.game.face[k] == this.game.face[i]) {
                  this.hopAt[k] = now + (long)(FLIP * 1.0E9);
                  this.fx.sparks(FLIP + 0.12, this.cx(k), this.cy(k), 12, 190.0, 6.0, PAINT[this.game.face[i]], Color.WHITE);
               }
            }

            sound("block.note_block.bell", 0.5, 0.9 + Math.min(8, this.game.row) * 0.12);
            if (this.game.row > 1) {
               this.fx.text(FLIP, this.cx(i), this.cy(i) - this.h * 0.3F, dev.ossphone.os.Lang.f("{} in a row", this.game.row), this.accent);
            }

            if (this.game.done()) {
               this.endAt = now;
               for (int k = 0; k < this.game.face.length; k++) {
                  this.hopAt[k] = now + (long)((0.6 + (k % this.game.w + k / this.game.w) * 0.06) * 1.0E9);
               }
            }
         }
         case WRONG -> {
            this.wrongAt = now;
            sound("block.note_block.bass", 0.35, 0.9);
         }
         default -> {
         }
      }
   }

   private float cx(int i) {
      return this.x + i % this.game.w * (this.w + GAP) + this.w * 0.5F;
   }

   private float cy(int i) {
      return this.y + i / this.game.w * (this.h + GAP) + this.h * 0.5F;
   }

   @Override
   void render(Graphics2D g, PhoneOS os, float mx, float my, double dt) {
      Pairs p = this.game;
      if (p.wrong != null && ago(this.wrongAt) > LOOK) {
         p.cover();
      }

      long now = System.nanoTime();
      for (int i = 0; i < p.face.length; i++) {
         boolean up = p.up[i] || p.found[i];
         if (up != this.shownUp[i]) {
            this.shownUp[i] = up;
            this.flipAt[i] = now;
         }

         double in = Motion.late(ago(this.cameAt), i, 0.022, 0.45);
         if (in <= 0.0) {
            continue;
         }

         // Dealt from below, in an arc, the last turn just before it lies.
         float[] from = Motion.arc(PhoneOS.W * 0.5, END + 120.0, this.cx(i), this.cy(i), 60.0, Motion.out(in));
         double t = ago(this.flipAt[i]) / FLIP;
         float turn = t < 1.0 ? Motion.ease(t) : 1.0F;
         boolean face = up == turn > 0.5F;
         float wide = Math.max(0.02F, (float)Math.abs(Math.cos(turn * Math.PI)));
         float lift = (float)Math.sin(turn * Math.PI);
         float sx = wide * (1.0F + lift * 0.08F);
         float sy = 1.0F + lift * 0.08F;
         float dy = 0.0F;
         float dx = 0.0F;
         double hop = this.hopAt[i] == 0L ? 1.0 : ago(this.hopAt[i]) / HOP;
         if (hop > 0.0 && hop < 1.0) {
            // Crouches, leaps, lands.
            if (hop < 0.2) {
               float c = (float)Math.sin(hop / 0.2 * Math.PI * 0.5) * 0.1F;
               sx *= 1.0F + c;
               sy *= 1.0F - c;
            } else if (hop < 0.65) {
               double k = (hop - 0.2) / 0.45;
               dy = (float)(-Math.sin(k * Math.PI) * 26.0);
               sx *= 0.96F;
               sy *= 1.05F;
            } else {
               float[] f = Motion.land((hop - 0.65) / 0.35, 0.13);
               sx *= f[0];
               sy *= f[1];
            }
         }

         if (p.wrong != null && (p.wrong[0] == i || p.wrong[1] == i)) {
            double k = ago(this.wrongAt) - FLIP;
            dx = k > 0.0 && k < 0.4 ? (float)(Math.sin(k * 42.0) * 7.0 * (1.0 - k / 0.4)) : 0.0F;
         }

         float cx = from[0] + dx;
         float cy = from[1] + dy;
         g.setColor(new Color(0, 0, 0, (int)(26 + lift * 22.0F)));
         g.fill(Ui.round(from[0] - this.w * wide * 0.5F + lift * 4.0F, from[1] - this.h * 0.5F + 4.0F + lift * 8.0F, this.w * wide, this.h, 14.0F));
         Object[] still = Motion.scale(g, cx, cy + this.h * 0.5F, sx, sy, 1.0F);
         if (in < 1.0) {
            g.rotate((1.0 - Motion.out(in)) * (i % 2 == 0 ? 1.2 : -1.2), cx, cy);
         }

         this.card(g, cx, cy, face ? p.face[i] : -1, p.found[i]);
         Motion.back(g, still);
      }

      this.fx.draw(g, os.fonts.semibold(24.0F));
   }

   private void card(Graphics2D g, float cx, float cy, int face, boolean found) {
      float x = cx - this.w * 0.5F;
      float y = cy - this.h * 0.5F;
      if (face < 0) {
         g.setColor(this.accent);
         g.fill(Ui.round(x, y, this.w, this.h, 14.0F));
         g.setColor(new Color(255, 255, 255, 60));
         g.setStroke(new java.awt.BasicStroke(2.5F));
         g.draw(Ui.round(x + 7.0F, y + 7.0F, this.w - 14.0F, this.h - 14.0F, 9.0F));
         float r = this.w * 0.2F;
         java.awt.geom.Path2D.Float d = new java.awt.geom.Path2D.Float();
         d.moveTo(cx, cy - r);
         d.lineTo(cx + r, cy);
         d.lineTo(cx, cy + r);
         d.lineTo(cx - r, cy);
         d.closePath();
         g.fill(d);
      } else {
         Color c = PAINT[face % PAINT.length];
         g.setColor(Ui.CARD);
         g.fill(Ui.round(x, y, this.w, this.h, 14.0F));
         g.setColor(Ui.alpha(c, found ? 70 : 34));
         g.fill(Ui.round(x + 5.0F, y + 5.0F, this.w - 10.0F, this.h - 10.0F, 11.0F));
         FACES[face % FACES.length].draw(g, cx, cy, this.w * 0.52F, c);
      }
   }

   @Override
   long score() {
      return this.game.tries;
   }

   @Override
   String counts() {
      return "Tries";
   }

   @Override
   String[] also() {
      int n = 0;
      for (boolean f : this.game.found) {
         n += f ? 1 : 0;
      }

      return new String[]{"Pairs", n / 2 + "/" + this.game.face.length / 2};
   }

   @Override
   boolean over() {
      return this.endAt != 0L && ago(this.endAt) > 1.9;
   }

   @Override
   boolean won() {
      return true;
   }

   @Override
   boolean moving() {
      return super.moving() || this.game.wrong != null || this.endAt != 0L && !this.over() || ago(this.cameAt) < 1.3 || ago(Arrays.stream(this.flipAt).max().orElse(0L)) < FLIP + 0.05 || ago(Arrays.stream(this.hopAt).max().orElse(0L)) < HOP + 0.05;
   }
}
