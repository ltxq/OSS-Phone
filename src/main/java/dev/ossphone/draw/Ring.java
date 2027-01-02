package dev.ossphone.draw;

import dev.ossphone.os.Icons.Glyph;
import dev.ossphone.os.Lang;
import dev.ossphone.os.Ui;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;
import java.util.List;

/** Tools, brushes and colors around the place where the mouse is. */
final class Ring {
   private static final float OUT = 122.0F;
   private static final float IN = 66.0F;
   private final Editor e;
   private final Touch touch = new Touch();
   private boolean open;
   private float x;
   private float y;

   Ring(Editor e) {
      this.e = e;
   }

   boolean open() {
      return this.open;
   }

   /** @param w how large everything is, as all of it must be seen */
   void open(float x, float y, float w, float h) {
      this.x = Math.max(158.0F, Math.min(w - 158.0F, x));
      this.y = Math.max(158.0F, Math.min(h - 212.0F, y));
      this.open = true;
      this.e.bump();
   }

   void close() {
      this.open = false;
      this.e.bump();
   }

   void press(float px, float py) {
      this.close();
      this.touch.hits.press(px, py);
   }

   void render(Graphics2D g) {
      if (!this.open) {
         return;
      }

      this.touch.clear();
      g.setColor(Ui.alpha(Ui.SHEET, 236));
      g.fill(new Ellipse2D.Float(this.x - 156, this.y - 156, 312, 312));
      g.setColor(Ui.alpha(Ui.LABEL, 30));
      g.setStroke(new BasicStroke(1.5F));
      g.draw(new Ellipse2D.Float(this.x - 156, this.y - 156, 312, 312));
      Editor.Tool[] tools = {Editor.Tool.ERASER, Editor.Tool.FILL, Editor.Tool.PICK, Editor.Tool.SELECT, Editor.Tool.MOVE, Editor.Tool.HAND};
      List<String> brushes = this.e.kept.favourites;
      int n = tools.length + Math.min(6, brushes.size());
      for (int i = 0; i < n; i++) {
         // Brushes on the right, tools on the left.
         double a = -Math.PI / 2.0 + Math.PI * 2.0 * (i + 0.5) / n;
         float cx = (float)(this.x + Math.cos(a) * OUT);
         float cy = (float)(this.y + Math.sin(a) * OUT);
         int b = n - tools.length;
         if (i < b) {
            Brush k = Brush.of(brushes.get(i));
            this.item(g, cx, cy, Marks.BRUSH, k.name, this.e.tool == Editor.Tool.BRUSH && this.e.brush.name.equals(k.name), () -> {
               this.e.take(Editor.Tool.BRUSH);
               this.e.use(k);
            });
         } else {
            Editor.Tool t = tools[n - 1 - i];
            this.item(g, cx, cy, t.mark, t.title, this.e.tool == t, () -> this.e.take(t));
         }
      }

      List<Integer> before = this.e.kept.recent;
      for (int i = 0; i < Math.min(8, before.size()); i++) {
         double a = -Math.PI / 2.0 + Math.PI * i / 4.0;
         float cx = (float)(this.x + Math.cos(a) * IN);
         float cy = (float)(this.y + Math.sin(a) * IN);
         int c = before.get(i);
         this.color(g, cx, cy, 15.0F, c);
         this.touch.tap(cx - 20, cy - 20, 40, 40, () -> this.e.color(c));
      }

      this.color(g, this.x + 12, this.y + 12, 20.0F, this.e.kept.second);
      this.color(g, this.x - 5, this.y - 5, 27.0F, this.e.kept.color);
      this.touch.tap(this.x - 34, this.y - 34, 68, 68, this.e::swapColors);
      String[] says = {null, null, "100%", null, null, null};
      Glyph[] marks = {Marks.UNDO, Marks.REDO, null, Marks.LARGE, Marks.ROTATE, flipped()};
      Runnable[] does = {this.e::undo, this.e::redo, this.e::one, this.e::fit, () -> this.e.turnBy(15.0), () -> this.e.turnBy(-15.0)};
      float bx = this.x - 150;
      float by = this.y + 166;
      g.setColor(Ui.alpha(Ui.SHEET, 236));
      g.fill(Ui.round(bx, by, 300, 42, 21));
      for (int i = 0; i < 6; i++) {
         float cx = bx + 25 + i * 50;
         if (marks[i] == null) {
            Ui.center(g, this.e.os.fonts.semibold(14.0F), Ui.LABEL, says[i], cx, by + 26);
         } else {
            marks[i].draw(g, cx, by + 21, 20.0F, Ui.LABEL);
         }

         this.touch.tap(cx - 25, by, 50, 42, does[i]);
      }
   }

   static Glyph flipped() {
      return (g, cx, cy, size, c) -> {
         java.awt.geom.AffineTransform was = g.getTransform();
         g.translate(cx, cy);
         g.scale(-1.0, 1.0);
         Marks.ROTATE.draw(g, 0, 0, size, c);
         g.setTransform(was);
      };
   }

   private void item(Graphics2D g, float cx, float cy, Glyph mark, String name, boolean on, Runnable does) {
      if (on) {
         g.setColor(Ui.alpha(Editor.ACCENT, 50));
         g.fill(new Ellipse2D.Float(cx - 29, cy - 29, 58, 58));
      }

      mark.draw(g, cx, cy - 7, 22.0F, on ? Editor.ACCENT : Ui.LABEL);
      Font f = this.e.os.fonts.semibold(11.5F);
      String t = Lang.t(name);
      Ui.center(g, Ui.smaller(g, f, t, 58.0F), on ? Editor.ACCENT : Ui.SECONDARY, t, cx, cy + 17);
      this.touch.tap(cx - 29, cy - 29, 58, 58, does);
   }

   private void color(Graphics2D g, float cx, float cy, float r, int c) {
      g.setColor(Ui.PAGE);
      g.fill(new Ellipse2D.Float(cx - r - 2, cy - r - 2, r * 2 + 4, r * 2 + 4));
      g.setColor(Ui.SEPARATOR);
      g.fill(new Ellipse2D.Float(cx - r - 1, cy - r - 1, r * 2 + 2, r * 2 + 2));
      g.setColor(new Color(c));
      g.fill(new Ellipse2D.Float(cx - r, cy - r, r * 2, r * 2));
   }
}
