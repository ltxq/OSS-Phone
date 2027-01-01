package dev.ossphone.brain;

import dev.ossphone.os.Keys;
import dev.ossphone.os.Motion;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.util.ArrayDeque;
import java.util.List;

/** The maze on the screen. */
final class MazeTable extends Table {
   private static final float ROOM = 736.0F;
   /** Cells a second; quicker if there is much still to go. */
   private static final double PACE = 17.0;
   private Maze game;
   private Path2D walls;
   private float cell;
   private float x;
   private float y;
   private final ArrayDeque<Integer> path = new ArrayDeque<>();
   private int from;
   private double part;
   private int[] order;
   private long cameAt;
   private long endAt;
   private long bumpAt;
   private int bumpWay;
   private float fromX;
   private float fromY;
   private boolean swipes;
   private List<Integer> lead = List.of();
   private long leadAt;
   private boolean[] seen;

   @Override
   void start(int level) {
      Maze m = new Maze(Math.max(1, level), this.random);
      this.cell = Math.min(WIDE / m.w, ROOM / m.h);
      this.x = (PhoneOS.W - this.cell * m.w) * 0.5F;
      this.y = TOP + 4.0F + (ROOM - this.cell * m.h) * 0.5F;
      Path2D.Float p = new Path2D.Float();
      for (int i = 0; i < m.w * m.h; i++) {
         float cx = this.x + i % m.w * this.cell;
         float cy = this.y + i / m.w * this.cell;
         if (!m.open(i, 1)) {
            p.moveTo(cx + this.cell, cy);
            p.lineTo(cx + this.cell, cy + this.cell);
         }

         if (!m.open(i, 3)) {
            p.moveTo(cx, cy + this.cell);
            p.lineTo(cx + this.cell, cy + this.cell);
         }

         if (i % m.w == 0) {
            p.moveTo(cx, cy);
            p.lineTo(cx, cy + this.cell);
         }

         if (i < m.w) {
            p.moveTo(cx, cy);
            p.lineTo(cx + this.cell, cy);
         }
      }

      this.walls = p;
      this.path.clear();
      this.from = m.at;
      this.part = 0.0;
      this.lead = List.of();
      this.endAt = 0L;
      this.seen = new boolean[m.w * m.h];
      this.seen[m.at] = true;
      this.order = java.util.stream.IntStream.range(0, m.star.length).filter(i -> m.star[i]).toArray();
      this.cameAt = System.nanoTime();
      this.game = m;
   }

   @Override
   int level() {
      return this.game == null ? 1 : this.game.number;
   }

   private void go(int way) {
      if (this.endAt != 0L || way < 0 || this.path.size() > 24) {
         return;
      }

      List<Integer> run = this.game.run(way);
      this.lead = List.of();
      if (run.isEmpty()) {
         if (this.path.isEmpty()) {
            this.bumpAt = System.nanoTime();
            this.bumpWay = way;
            sound("block.wood.hit", 0.25, 1.1);
         }

         return;
      }

      this.path.addAll(run);
      sound("block.wool.step", 0.35, 1.4);
   }

   @Override
   void press(float px, float py) {
      this.fromX = px;
      this.fromY = py;
      this.swipes = true;
   }

   @Override
   void drag(float px, float py) {
      float dx = px - this.fromX;
      float dy = py - this.fromY;
      if (this.swipes && Math.max(Math.abs(dx), Math.abs(dy)) > 30.0F) {
         // The finger may stay down and go on round the corner.
         this.fromX = px;
         this.fromY = py;
         this.go(Math.abs(dx) > Math.abs(dy) ? dx < 0.0F ? 0 : 1 : dy < 0.0F ? 2 : 3);
      }
   }

   @Override
   void release(float px, float py) {
      this.swipes = false;
   }

   @Override
   boolean walks() {
      return true;
   }

   @Override
   void held(int key, boolean down) {
      if (down) {
         this.go(MergeTable.way(key));
      }
   }

   @Override
   boolean key(int key) {
      int w = MergeTable.way(key);
      if (w < 0) {
         return key == Keys.SPACE;
      }

      this.go(w);
      return true;
   }

   private float cx(int i) {
      return this.x + (i % this.game.w + 0.5F) * this.cell;
   }

   private float cy(int i) {
      return this.y + (i / this.game.w + 0.5F) * this.cell;
   }

   private void roll(double dt) {
      double go = Math.min(0.1, dt) * PACE * (1.0 + this.path.size() * 0.08);
      while (go > 0.0 && !this.path.isEmpty()) {
         double need = 1.0 - this.part;
         if (go < need) {
            this.part += go;
            return;
         }

         go -= need;
         this.part = 0.0;
         this.from = this.path.poll();
         this.seen[this.from] = true;
         for (int k = 0; k < this.order.length; k++) {
            if (this.order[k] == this.from) {
               this.order[k] = -1;
               this.fx.sparks(0.0, this.cx(this.from), this.cy(this.from), 14, 190.0, 6.0, new Color(0xFFC933), Color.WHITE);
               sound("entity.experience_orb.pickup", 0.5, 1.3);
            }
         }

         if (this.from == this.game.exit && this.path.isEmpty()) {
            this.endAt = System.nanoTime();
            this.fx.ring(0.0, this.cx(this.from), this.cy(this.from), 6.0, 130.0, 0.7, this.accent);
            this.fx.sparks(0.0, this.cx(this.from), this.cy(this.from), 26, 300.0, 7.0, this.accent, Ui.GREEN, Color.WHITE);
            sound("entity.player.levelup", 0.5, 1.3);
         }
      }
   }

   @Override
   void render(Graphics2D g, PhoneOS os, float mx, float my, double dt) {
      Maze m = this.game;
      this.roll(dt);
      float s = this.cell;
      double in = ago(this.cameAt);
      g.setColor(Ui.CARD);
      g.fill(Ui.round(this.x - 6.0F, this.y - 6.0F, s * m.w + 12.0F, s * m.h + 12.0F, 14.0F));
      g.setColor(Ui.alpha(this.accent, 34));
      for (int i = 0; i < this.seen.length; i++) {
         if (this.seen[i]) {
            g.fill(Ui.round(this.cx(i) - s * 0.5F, this.cy(i) - s * 0.5F, s, s, s * 0.2F));
         }
      }

      // The exit breathes, so that it is found.
      float breath = 1.0F + 0.1F * (float)Math.sin(ago(this.leadAt) < 2.5 || in < 2.5 ? in * 7.0 : 0.0);
      g.setColor(Ui.alpha(Ui.GREEN, 90));
      float r = s * 0.42F * breath;
      g.fill(Ui.round(this.cx(m.exit) - r, this.cy(m.exit) - r, r * 2.0F, r * 2.0F, r * 0.7F));
      g.setColor(Ui.GREEN);
      r *= 0.6F;
      g.fill(Ui.round(this.cx(m.exit) - r, this.cy(m.exit) - r, r * 2.0F, r * 2.0F, r * 0.7F));
      for (int k = 0; k < this.order.length; k++) {
         if (this.order[k] >= 0) {
            float pop = Motion.over(Motion.late(in, k, 0.12, 0.45) * (in > 0.3 ? 1.0 : 0.0));
            if (pop > 0.01F) {
               star(g, this.cx(this.order[k]), this.cy(this.order[k]), s * 0.34F * pop, new Color(0xFFB800));
            }
         }
      }

      double l = ago(this.leadAt);
      if (l < 2.6) {
         for (int k = 0; k < this.lead.size(); k++) {
            double t = Motion.late(l, k, 0.07, 0.3);
            float fade = (float)Math.min(1.0, (2.6 - l) / 0.5);
            if (t > 0.0) {
               float d = s * 0.14F * Motion.over(t);
               g.setColor(Ui.alpha(Ui.ORANGE, (int)(230 * fade)));
               g.fill(new Ellipse2D.Float(this.cx(this.lead.get(k)) - d, this.cy(this.lead.get(k)) - d, d * 2.0F, d * 2.0F));
            }
         }
      }

      java.awt.Shape clip = g.getClip();
      if (in < 0.8) {
         // The walls grow out from where one stands.
         float far = Motion.out(in / 0.8) * 1000.0F;
         g.clip(new Ellipse2D.Float(this.cx(0) - far, this.cy(0) - far, far * 2.0F, far * 2.0F));
      }

      g.setColor(Ui.LABEL);
      g.setStroke(new java.awt.BasicStroke(Math.max(2.6F, s * 0.11F), java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
      g.draw(this.walls);
      g.setClip(clip);
      this.ball(g, in);
      float by = TOP + ROOM + 20.0F;
      float bw = (WIDE - 10.0F) * 0.5F;
      float bh = Math.min(74.0F, END - by);
      this.button(g, os, LEFT, by, bw, bh, SudokuTable.BULB, "Hint", false, () -> {
         this.lead = this.game.lead(10);
         this.leadAt = System.nanoTime();
      });
      this.button(g, os, LEFT + bw + 10.0F, by, bw, bh, BlocksTable.TURN, "Other Maze", false, () -> this.start(this.game.number));
      this.fx.draw(g, os.fonts.semibold(28.0F));
   }

   private void ball(Graphics2D g, double in) {
      float s = this.cell;
      float bx = this.cx(this.from);
      float by = this.cy(this.from);
      float sx = 1.0F;
      float sy = 1.0F;
      if (!this.path.isEmpty()) {
         int to = this.path.peek();
         float dx = this.cx(to) - bx;
         float dy = this.cy(to) - by;
         bx += dx * (float)this.part;
         by += dy * (float)this.part;
         float k = 1.0F + Math.min(0.25F, this.path.size() * 0.07F);
         sx = dx != 0.0F ? k : 1.0F / k;
         sy = 1.0F / sx;
      }

      double b = ago(this.bumpAt) / 0.3;
      if (b < 1.0) {
         float push = (float)(Math.sin(b * Math.PI) * s * 0.16 * (1.0 - b));
         bx += Maze.DX[this.bumpWay] * push;
         by += Maze.DY[this.bumpWay] * push;
         float flat = 1.0F - 0.2F * (float)Math.sin(b * Math.PI);
         sx = Maze.DX[this.bumpWay] != 0 ? flat : 1.0F / flat;
         sy = 1.0F / sx;
      }

      float grow = Motion.over(in / 0.5);
      if (this.endAt != 0L) {
         grow *= 1.0F - Motion.away(ago(this.endAt) / 0.5);
      }

      if (grow > 0.01F) {
         Object[] still = Motion.scale(g, bx, by, sx * grow, sy * grow, 1.0F);
         float r = s * 0.32F;
         g.setColor(this.accent);
         g.fill(new Ellipse2D.Float(bx - r, by - r, r * 2.0F, r * 2.0F));
         g.setColor(new Color(255, 255, 255, 130));
         g.fill(new Ellipse2D.Float(bx - r * 0.55F, by - r * 0.65F, r * 0.6F, r * 0.5F));
         Motion.back(g, still);
      }
   }

   static void star(Graphics2D g, float cx, float cy, float r, Color c) {
      Path2D.Float p = new Path2D.Float();
      for (int i = 0; i < 10; i++) {
         double a = -Math.PI / 2.0 + i * Math.PI / 5.0;
         double d = i % 2 == 0 ? r : r * 0.48;
         if (i == 0) {
            p.moveTo(cx + Math.cos(a) * d, cy + Math.sin(a) * d);
         } else {
            p.lineTo(cx + Math.cos(a) * d, cy + Math.sin(a) * d);
         }
      }

      p.closePath();
      g.setColor(c);
      g.fill(p);
   }

   @Override
   long score() {
      return this.game.number;
   }

   @Override
   String counts() {
      return "Maze";
   }

   @Override
   String[] also() {
      return new String[]{"Stars", this.game.stars + "/3"};
   }

   @Override
   boolean over() {
      return this.endAt != 0L && ago(this.endAt) > 1.0;
   }

   @Override
   boolean won() {
      return true;
   }

   @Override
   boolean moving() {
      return super.moving() || this.buttonMoves() || !this.path.isEmpty() || ago(this.cameAt) < 2.6 || ago(this.leadAt) < 2.7 || ago(this.bumpAt) < 0.35 || this.endAt != 0L && !this.over();
   }
}
