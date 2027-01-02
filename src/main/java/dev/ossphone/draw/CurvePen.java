package dev.ossphone.draw;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayDeque;
import java.util.Deque;

/** Puts points for a smooth line, and pulls them about later. The line has a layer to itself. */
final class CurvePen {
   private static final float HIT = 13.0F;

   private final Editor e;
   Bezier line;
   private Tiles tiles;
   /** The layer was made for this line. */
   private boolean own;
   private final Deque<Bezier> before = new ArrayDeque<>();
   private int point = -1;
   /** What is pulled: the point, or 1 and 2 for what bends the line before and after it. */
   private int part = -1;
   private float[] from;
   private float[] was;

   CurvePen(Editor e) {
      this.e = e;
   }

   boolean on() {
      return this.line != null;
   }

   boolean chosen() {
      return this.line != null && this.point >= 0 && this.point < this.line.at.length;
   }

   /** The line of this layer once more, if it has one. */
   void begin() {
      Layer l = this.e.sheet.layer();
      if (l.look.curve != null && this.e.may()) {
         this.e.sheet.onMask = false;
         this.line = l.look.curve.copy();
         this.tiles = new Tiles(l);
         this.own = false;
         this.before.clear();
         this.point = -1;
      }
   }

   private Brush brush() {
      Brush b = this.e.kept.brush(this.line.brush);
      return b.paints() ? b : Brush.of("Felt Tip");
   }

   private void draw() {
      if (this.line.at.length > 1) {
         this.e.sheet.redraw(Bezier.draw(this.e.sheet, this.tiles, this.line, this.brush()));
      } else {
         this.e.sheet.redraw(this.tiles.restore());
      }

      this.e.bump();
   }

   private void keep() {
      this.before.addLast(this.line.copy());
      if (this.before.size() > 60) {
         this.before.removeFirst();
      }
   }

   /** Something about the whole line is changed. */
   void change(java.util.function.Consumer<Bezier> how, boolean step) {
      if (this.line != null) {
         if (step) {
            this.keep();
         }

         how.accept(this.line);
         this.draw();
      }
   }

   void press(float[] p, double zoom) {
      float near = (float)(HIT / zoom);
      this.part = -1;
      this.from = p;
      if (this.line == null) {
         if (!this.e.sheet.room()) {
            this.e.os.undo("No room for another layer", null);
            return;
         }

         Sheet s = this.e.sheet;
         s.onMask = false;
         s.as("Curve Pen").add(new Layer(s.w, s.h, dev.ossphone.os.Lang.t("Curve")), s.at + 1);
         this.tiles = new Tiles(s.now());
         this.own = true;
         this.before.clear();
         Brush b = this.e.brush;
         this.line = new Bezier();
         this.line.brush = b.paints() ? b.name : "Felt Tip";
         this.line.size = b.size;
         this.line.opacity = Math.max(1, Math.round(b.opacity * 100.0F));
         this.line.color = this.e.kept.color;
         this.append(p);
         return;
      }

      if (this.chosen()) {
         float[] q = this.line.at[this.point];
         for (int k = 2; k <= 4; k += 2) {
            if (Math.hypot(q[k] - q[0], q[k + 1] - q[1]) > near * 0.5F && Math.hypot(q[k] - p[0], q[k + 1] - p[1]) < near) {
               this.hold(this.point, k / 2);
               return;
            }
         }
      }

      for (int i = this.line.at.length - 1; i >= 0; i--) {
         float[] q = this.line.at[i];
         if (Math.hypot(q[0] - p[0], q[1] - p[1]) < near) {
            boolean closes = i == 0 && !this.line.closed && this.line.at.length > 2 && this.point == this.line.at.length - 1;
            this.hold(i, 0);
            if (closes) {
               this.line.closed = true;
               this.draw();
            }

            return;
         }
      }

      int[] on = this.line.near(p[0], p[1], near * 0.7F);
      if (on != null) {
         this.keep();
         this.line = this.line.split(on[0]);
         this.point = on[0] + 1;
         this.part = 0;
         this.was = this.line.at[this.point].clone();
         this.draw();
      } else if (this.line.closed) {
         this.point = -1;
      } else {
         this.keep();
         this.append(p);
      }
   }

   private void hold(int i, int part) {
      this.keep();
      this.point = i;
      this.part = part;
      this.was = this.line.at[i].clone();
   }

   private void append(float[] p) {
      float[][] more = java.util.Arrays.copyOf(this.line.at, this.line.at.length + 1);
      more[more.length - 1] = new float[]{p[0], p[1], p[0], p[1], p[0], p[1]};
      this.line.at = more;
      this.point = more.length - 1;
      // Pulled at once, it bends.
      this.part = 2;
      this.was = more[this.point].clone();
      this.draw();
   }

   void drag(float[] p, double zoom) {
      if (!this.chosen() || this.part < 0) {
         return;
      }

      float[] q = this.line.at[this.point];
      float dx = p[0] - this.from[0];
      float dy = p[1] - this.from[1];
      if (Math.hypot(dx, dy) * zoom < 3.0 && this.part != 0) {
         return;
      }

      if (this.part == 0) {
         for (int i = 0; i < 6; i++) {
            q[i] = this.was[i] + (i % 2 == 0 ? dx : dy);
         }
      } else {
         int k = this.part * 2;
         int o = 6 - k;
         q[k] = this.was[k] + dx;
         q[k + 1] = this.was[k + 1] + dy;
         if (!this.e.takesAway()) {
            // The other side stays in line with it.
            q[o] = q[0] * 2.0F - q[k];
            q[o + 1] = q[1] * 2.0F - q[k + 1];
         }
      }

      this.draw();
   }

   void release() {
      this.part = -1;
   }

   void without() {
      if (this.chosen() && this.line.at.length > 1) {
         this.keep();
         this.line = this.line.without(this.point);
         this.point = Math.min(this.point, this.line.at.length - 1);
         this.draw();
      }
   }

   /** From a corner to a curve and back. */
   void corner() {
      if (!this.chosen()) {
         return;
      }

      this.keep();
      int n = this.line.at.length;
      float[] q = this.line.at[this.point];
      boolean bent = Math.hypot(q[2] - q[0], q[3] - q[1]) + Math.hypot(q[4] - q[0], q[5] - q[1]) > 0.01;
      float[] a = this.line.at[this.line.closed ? (this.point + n - 1) % n : Math.max(0, this.point - 1)];
      float[] b = this.line.at[this.line.closed ? (this.point + 1) % n : Math.min(n - 1, this.point + 1)];
      float hx = bent ? 0.0F : (b[0] - a[0]) / 6.0F;
      float hy = bent ? 0.0F : (b[1] - a[1]) / 6.0F;
      q[2] = q[0] - hx;
      q[3] = q[1] - hy;
      q[4] = q[0] + hx;
      q[5] = q[1] + hy;
      this.draw();
   }

   void undo() {
      if (this.before.isEmpty()) {
         this.cancel();
      } else {
         this.line = this.before.removeLast();
         this.point = Math.min(this.point, this.line.at.length - 1);
         this.draw();
      }
   }

   void done() {
      if (this.line == null) {
         return;
      }

      if (this.line.at.length < 2 || !this.own && this.before.isEmpty()) {
         this.cancel();
         return;
      }

      Bezier b = this.line;
      this.line = null;
      if (this.own) {
         // The layer is new: one step takes both away.
         this.tiles.layer.look.curve = b;
         this.tiles.layer.rev++;
      } else {
         this.e.sheet.as("Curve Pen").done(this.tiles, null, b);
      }

      this.tiles = null;
      this.e.kept.used(b.color);
      this.e.stepped();
   }

   void cancel() {
      if (this.line != null) {
         this.line = null;
         this.e.sheet.redraw(this.tiles.restore());
         this.tiles = null;
         if (this.own) {
            this.e.sheet.undo();
         }

         this.e.bump();
      }
   }

   void show(Graphics2D g, AffineTransform view) {
      if (this.line == null) {
         return;
      }

      if (this.line.at.length > 1) {
         Editor.twice(g, view.createTransformedShape(this.line.path()), 1.2F);
      }

      for (int i = 0; i < this.line.at.length; i++) {
         float[] s = new float[6];
         view.transform(this.line.at[i], 0, s, 0, 3);
         boolean on = i == this.point;
         if (on) {
            for (int k = 2; k <= 4; k += 2) {
               if (Math.hypot(s[k] - s[0], s[k + 1] - s[1]) > 2.0) {
                  Editor.twice(g, new Line2D.Float(s[0], s[1], s[k], s[k + 1]), 1.2F);
                  g.setColor(Editor.ACCENT);
                  g.fill(new Ellipse2D.Float(s[k] - 6, s[k + 1] - 6, 12, 12));
               }
            }
         }

         g.setColor(new Color(0, 0, 0, 150));
         g.fill(new Rectangle2D.Float(s[0] - 7, s[1] - 7, 14, 14));
         g.setColor(on ? Editor.ACCENT : Color.WHITE);
         g.fill(new Rectangle2D.Float(s[0] - 5.5F, s[1] - 5.5F, 11, 11));
      }
   }
}
