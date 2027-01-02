package dev.ossphone.draw;

import dev.ossphone.os.Icons;
import dev.ossphone.os.Icons.Glyph;
import dev.ossphone.os.Menu;
import dev.ossphone.os.Ui;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.util.ArrayList;
import java.util.List;

/** Chooses a part of the picture, in eight ways, and has at hand what can be done with it. */
final class Chooser {
   enum By {
      BOX("Rectangle", Marks.SELECT), OVAL("Oval", Marks.OVAL), LASSO("Lasso", Marks.LASSO), WAND("Magic Wand", Marks.WAND), SAME("Same Color", Marks.SAME), CORNERS("Corner by Corner", Marks.CORNERS),
      MAGNET("Magnet", Marks.MAGNET), BRUSH("Selection Brush", Marks.CHOOSER);

      final String title;
      final Glyph mark;

      By(String title, Glyph mark) {
         this.title = title;
         this.mark = mark;
      }
   }

   private static final String[] HOW = {"New", "Add", "Take Away", "Only Both"};

   private final Editor e;
   By by = By.LASSO;
   /** 0 new, 1 more, 2 less, 3 only what is in both. */
   int how;
   float size = 60.0F;
   private final List<float[]> trail = new ArrayList<>();
   private float[] start;
   private float[] end;
   /** Corners are put one after the other, over several touches. */
   private boolean corners;
   private float[] mouse;
   private Edges edges;
   private byte[] before;
   private byte[] painted;
   private int boundsRev = -1;
   private int[] bounds;

   Chooser(Editor e) {
      this.e = e;
   }

   boolean corners() {
      return this.corners;
   }

   private Sheet sheet() {
      return this.e.sheet;
   }

   private int how() {
      boolean a = this.e.adds();
      boolean b = this.e.takesAway();
      return a && b ? 3 : a ? 1 : b ? 2 : this.how;
   }

   private void join(byte[] m) {
      this.e.choose(Flood.join(this.sheet().chosen, m, this.how()));
   }

   void press(float[] p) {
      if (this.corners) {
         float[] a = this.trail.get(0);
         float[] l = this.trail.get(this.trail.size() - 1);
         double near = 12.0 / this.e.zoom;
         if (this.trail.size() > 2 && (Math.hypot(a[0] - p[0], a[1] - p[1]) < near || Math.hypot(l[0] - p[0], l[1] - p[1]) < near * 0.5)) {
            this.finish();
         } else {
            this.trail.add(p);
         }

         return;
      }

      if (this.by == By.WAND || this.by == By.SAME) {
         byte[] m = this.e.area(p, this.e.allLayers, this.by == By.SAME);
         if (m != null) {
            this.join(m);
         }

         return;
      }

      this.trail.clear();
      this.start = p;
      this.end = null;
      if (this.by == By.CORNERS) {
         this.corners = true;
      } else if (this.by == By.MAGNET) {
         this.edges = new Edges(this.e.seenPixels(), this.sheet().w, this.sheet().h);
         p = this.edges.near(p[0], p[1], this.e.zoom);
      } else if (this.by == By.BRUSH) {
         Sheet s = this.sheet();
         this.before = s.chosen;
         this.painted = s.chosen == null ? new byte[s.w * s.h] : s.chosen.clone();
         this.paint(p, p);
      }

      this.trail.add(p);
   }

   boolean busy() {
      return this.start != null && !this.corners;
   }

   private void paint(float[] a, float[] b) {
      Sheet s = this.sheet();
      float r = Math.max(0.6F, this.size * 0.5F);
      boolean away = this.how() == 2;
      int x0 = Math.max(0, (int)Math.floor(Math.min(a[0], b[0]) - r));
      int x1 = Math.min(s.w, (int)Math.ceil(Math.max(a[0], b[0]) + r));
      int y0 = Math.max(0, (int)Math.floor(Math.min(a[1], b[1]) - r));
      int y1 = Math.min(s.h, (int)Math.ceil(Math.max(a[1], b[1]) + r));
      for (int y = y0; y < y1; y++) {
         for (int x = x0; x < x1; x++) {
            double d = java.awt.geom.Line2D.ptSegDist(a[0], a[1], b[0], b[1], x + 0.5, y + 0.5);
            int k = Blend.clamp((float)(r - d + 0.5) * 255.0F);
            int i = y * s.w + x;
            int was = this.painted[i] & 255;
            this.painted[i] = (byte)(away ? Math.min(was, 255 - k) : Math.max(was, k));
         }
      }

      s.chosen = this.painted;
      s.chosenRev++;
   }

   void drag(float[] p) {
      float[] l = this.trail.get(this.trail.size() - 1);
      this.end = p;
      if (this.by == By.BRUSH) {
         this.paint(l, p);
         this.trail.add(p);
      } else if (Math.hypot(p[0] - l[0], p[1] - l[1]) * this.e.zoom > (this.by == By.MAGNET ? 5.0 : 2.0)) {
         this.trail.add(this.by == By.MAGNET ? this.edges.near(p[0], p[1], this.e.zoom) : p);
      }
   }

   void release() {
      if (this.by == By.BRUSH) {
         byte[] m = this.painted;
         this.sheet().chosen = this.before;
         this.before = null;
         this.painted = null;
         this.stop();
         this.e.choose(m);
         return;
      }

      boolean pulled = this.end != null && Math.hypot(this.end[0] - this.start[0], this.end[1] - this.start[1]) * this.e.zoom > 3.0;
      if (pulled || this.trail.size() > 3) {
         this.finish();
      } else {
         boolean none = this.sheet().chosen != null && this.how() == 0;
         this.stop();
         if (none) {
            this.e.choose(null);
         }
      }
   }

   void finish() {
      if (this.corners && this.trail.size() < 3) {
         this.stop();
         return;
      }

      Shape s = this.shape();
      this.stop();
      this.join(Figure.mask(s, 0, 0, this.sheet().w, this.sheet().h));
   }

   /** What is begun is dropped. */
   void stop() {
      if (this.painted != null) {
         this.sheet().chosen = this.before;
         this.sheet().chosenRev++;
         this.painted = null;
         this.before = null;
      }

      this.start = null;
      this.end = null;
      this.corners = false;
      this.edges = null;
      this.trail.clear();
      this.e.bump();
   }

   /** One corner back. */
   void undo() {
      this.trail.remove(this.trail.size() - 1);
      if (this.trail.isEmpty()) {
         this.stop();
      }
   }

   void mouse(float[] p) {
      this.mouse = p;
   }

   private Shape shape() {
      if (this.by == By.BOX || this.by == By.OVAL) {
         return (this.by == By.BOX ? Figure.BOX : Figure.CIRCLE).shape(Math.round(this.start[0]), Math.round(this.start[1]), Math.round(this.end[0]), Math.round(this.end[1]), this.trail);
      }

      return Figure.FREE.shape(0, 0, 0, 0, this.trail);
   }

   void show(Graphics2D g, AffineTransform view) {
      if (this.start == null || this.by == By.BRUSH) {
         return;
      }

      if (!this.corners) {
         if (this.end != null) {
            Editor.twice(g, view.createTransformedShape(this.shape()), 2.0F);
         }

         return;
      }

      Path2D p = new Path2D.Float();
      for (int i = 0; i < this.trail.size(); i++) {
         float[] a = this.trail.get(i);
         if (i == 0) {
            p.moveTo(a[0], a[1]);
         } else {
            p.lineTo(a[0], a[1]);
         }
      }

      if (this.mouse != null) {
         p.lineTo(this.mouse[0], this.mouse[1]);
      }

      Editor.twice(g, view.createTransformedShape(p), 2.0F);
      for (float[] a : this.trail) {
         float[] s = {a[0], a[1]};
         view.transform(s, 0, s, 0, 1);
         g.setColor(new Color(0, 0, 0, 140));
         g.fill(new Ellipse2D.Float(s[0] - 7, s[1] - 7, 14, 14));
         g.setColor(a == this.trail.get(0) ? Editor.ACCENT : Color.WHITE);
         g.fill(new Ellipse2D.Float(s[0] - 5, s[1] - 5, 10, 10));
      }
   }

   // ------------------------------------------------------------ what can be done with it

   private int[] bounds() {
      Sheet s = this.sheet();
      if (this.boundsRev != s.chosenRev) {
         this.boundsRev = s.chosenRev;
         Area a = new Area();
         for (int y = 0; y < s.h; y++) {
            int from = -1;
            int to = -1;
            for (int x = 0, i = y * s.w; x < s.w; x++, i++) {
               if ((s.chosen[i] & 255) > 127) {
                  from = from < 0 ? x : from;
                  to = x;
               }
            }

            if (from >= 0) {
               a.add(from, y, to + 1, y + 1);
            }
         }

         this.bounds = a.empty() ? null : new int[]{a.x0, a.y0, a.x1, a.y1};
      }

      return this.bounds;
   }

   private byte[] grown(int by) {
      return Flood.grow(this.sheet().chosen, this.sheet().w, this.sheet().h, by);
   }

   /** A small bar next to what is chosen. */
   void bar(Graphics2D g) {
      Sheet s = this.sheet();
      if (s.chosen == null || this.start != null || this.e.floating != null || this.e.panels.open()) {
         return;
      }

      int[] b = this.bounds();
      if (b == null) {
         return;
      }

      float x0 = 1.0E9F;
      float y0 = 1.0E9F;
      float x1 = -1.0E9F;
      float y1 = -1.0E9F;
      for (int i = 0; i < 4; i++) {
         float[] p = this.e.toScreen(b[i % 3 == 0 ? 0 : 2], b[i < 2 ? 1 : 3]);
         x0 = Math.min(x0, p[0]);
         x1 = Math.max(x1, p[0]);
         y0 = Math.min(y0, p[1]);
         y1 = Math.max(y1, p[1]);
      }

      java.awt.geom.Rectangle2D.Float t = this.e.table();
      float each = 44.0F;
      float w = each * 7 + 12.0F;
      float x = Math.max(t.x + 8, Math.min(t.x + t.width - w - 8, (x0 + x1 - w) * 0.5F));
      float y = y1 + 12.0F + 46.0F < t.y + t.height ? Math.max(t.y + 8, y1 + 12.0F) : Math.max(t.y + 8, Math.min(t.y + t.height - 54, y0 - 58.0F));
      g.setColor(new Color(0, 0, 0, 60));
      g.fill(Ui.round(x - 2, y - 1, w + 4, 50, 16));
      g.setColor(Ui.SHEET);
      g.fill(Ui.round(x, y, w, 46, 14));
      Glyph[] marks = {Marks.MOVE, Icons.COPY, Icons.TRASH, Marks.FILL, turned(), Marks.CLOSE, Icons.MORE};
      Menu m = new Menu().add("Softer", null, () -> this.e.choose(Flood.soft(s.chosen, s.w, s.h, 4))).add("Wider", null, () -> this.e.choose(this.grown(4))).add("Narrower", null, () -> this.e.choose(this.grown(-4)))
         .add("Cut to a Layer", null, () -> this.e.lifted(true)).add("Crop", Marks.CROP, this.e::crop);
      float mx = x + w - 20.0F;
      Runnable[] does = {() -> this.e.take(Editor.Tool.MOVE), () -> this.e.lifted(false), this.e::clear, this.e::fillChosen, () -> this.e.choose(Flood.other(s.chosen, s.w * s.h)), () -> s.choose(null), () -> this.e.os.show(m, mx, y)};
      this.e.lid(x, y, w, 46);
      for (int i = 0; i < marks.length; i++) {
         marks[i].draw(g, x + 6 + each * (i + 0.5F), y + 23, i == 5 ? 17.0F : 22.0F, i == 2 ? Ui.RED : Ui.LABEL);
         this.e.touch.tap(x + 6 + each * i, y, each, 46, does[i]);
      }
   }

   /** What is chosen and what is not change places. */
   private static Glyph turned() {
      return (g, cx, cy, size, c) -> {
         float r = size * 0.44F;
         g.setColor(c);
         g.setStroke(new java.awt.BasicStroke(2.0F));
         g.draw(Ui.round(cx - r, cy - r, r * 2, r * 2, 5));
         g.fill(new java.awt.geom.Rectangle2D.Float(cx - r, cy - r, r, r * 2));
      };
   }

   void chips(List<Editor.Chip> l) {
      if (this.corners) {
         l.add(new Editor.Chip("Done", Icons.CHECK, true, this::finish));
         l.add(new Editor.Chip("Cancel", Marks.CLOSE, false, this::stop));
         return;
      }

      for (By b : By.values()) {
         boolean on = this.by == b;
         // The chosen one says its name; in the window there is room for all of them.
         l.add(new Editor.Chip(on || this.e.full ? b.title : null, b.mark, on, () -> this.by = b));
      }

      l.add(new Editor.Chip(HOW[this.how], null, this.how > 0, () -> this.how = (this.how + 1) % 4));
      if (this.by == By.WAND || this.by == By.SAME || this.by == By.MAGNET) {
         l.add(new Editor.Chip(this.e.allLayers ? "All Layers" : "This Layer", null, this.e.allLayers, () -> this.e.allLayers = !this.e.allLayers));
      }

      l.add(new Editor.Chip("What Is Drawn", null, false, () -> this.e.choose(this.e.drawn())));
   }

   List<Editor.Knob> knobs() {
      if (this.by == By.BRUSH) {
         return List.of(new Editor.Knob("Size", 2.0F, 500.0F, true, () -> this.size, v -> this.size = Math.round(v), () -> Integer.toString(Math.round(this.size))));
      }

      Editor.Knob like = new Editor.Knob("Likeness", 0.0F, 100.0F, false, () -> (float)this.e.like, v -> this.e.like = Math.round(v), () -> Integer.toString(this.e.like));
      return this.by == By.SAME ? List.of(like) : this.by != By.WAND ? List.of()
         : List.of(like, new Editor.Knob("Close Gaps", 0.0F, 12.0F, false, () -> (float)this.e.gap, v -> this.e.gap = Math.round(v), () -> Integer.toString(this.e.gap)));
   }
}
