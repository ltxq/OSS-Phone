package dev.ossphone.draw;

import dev.ossphone.os.Icons;
import dev.ossphone.os.Icons.Glyph;
import dev.ossphone.os.Lang;
import dev.ossphone.os.Ui;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;

/** The drawing table when it fills the whole window: bars above, tools on the left, color and layers on the right. */
final class Studio {
   private static final float TOP = 48.0F;
   private static final float SECOND = 44.0F;
   private static final float LEFT = 72.0F;
   private static final float RIGHT = 340.0F;
   private static final Editor.Tool[] TOOLS = Editor.Tool.values();

   private final Editor e;
   final Panels color;
   final Panels layers;
   /** Only the picture is seen. */
   boolean bare;
   private float w;
   private float h;

   Studio(Editor e) {
      this.e = e;
      this.color = new Panels(e, Panels.Kind.COLOR);
      this.layers = new Panels(e, Panels.Kind.LAYERS);
   }

   boolean docks() {
      return !this.bare && this.e.kept.dock;
   }

   /** How many pixels one of ours is. */
   static float scale(int ui, int h) {
      float[] least = {0.62F, 0.75F, 0.9F};
      float[] much = {0.8F, 1.0F, 1.25F};
      return Math.max(least[ui], much[ui] * h / 1080.0F);
   }

   Rectangle2D.Float table(float w, float h) {
      this.w = w;
      this.h = h;
      if (this.bare) {
         return new Rectangle2D.Float(0, 0, w, h);
      }

      float dock = this.docks() ? RIGHT : 0.0F;
      return new Rectangle2D.Float(LEFT, TOP + SECOND, w - LEFT - dock, h - TOP - SECOND);
   }

   void render(Graphics2D g) {
      if (this.bare) {
         return;
      }

      g.setColor(Editor.BARS);
      g.fill(new Rectangle2D.Float(0, 0, this.w, TOP + SECOND));
      g.fill(new Rectangle2D.Float(0, 0, LEFT, this.h));
      g.setColor(Ui.SEPARATOR);
      g.fill(new Rectangle2D.Float(0, TOP, this.w, 1));
      g.fill(new Rectangle2D.Float(LEFT, TOP + SECOND - 1, this.w, 1));
      g.fill(new Rectangle2D.Float(LEFT - 1, TOP, 1, this.h));
      this.top(g);
      this.second(g);
      this.left(g);
      if (this.docks()) {
         float y = TOP + 1;
         float high = Math.min(520.0F, (this.h - y) * 0.5F);
         this.color.at(this.w - RIGHT, y, RIGHT, high);
         this.layers.at(this.w - RIGHT, y + high, RIGHT, this.h - y - high);
         this.color.render(g, 0, 0);
         this.layers.render(g, 0, 0);
      }
   }

   private float button(Graphics2D g, float x, Glyph mark, String text, boolean on, boolean can, Runnable does) {
      Font f = this.e.os.fonts.semibold(15.0F);
      float bw = text == null ? 40.0F : Ui.width(g, f, text) + 18.0F;
      if (on) {
         g.setColor(Ui.alpha(Editor.ACCENT, 44));
         g.fill(Ui.round(x + 2, 7, bw - 4, 34, 10));
      }

      Color ink = on ? Editor.ACCENT : can ? Ui.LABEL : Ui.TERTIARY;
      if (text == null) {
         mark.draw(g, x + bw * 0.5F, 24, 21.0F, ink);
      } else {
         Ui.center(g, f, ink, text, x + bw * 0.5F, 29.5F);
      }

      this.e.touch.tap(x, 2, bw, TOP - 4, does);
      return x + bw;
   }

   private static float gap(Graphics2D g, float x) {
      g.setColor(Ui.SEPARATOR);
      g.fill(new Rectangle2D.Float(x + 7, 12, 1, TOP - 24));
      return x + 15.0F;
   }

   private void top(Graphics2D g) {
      Kept k = this.e.kept;
      float x = this.button(g, 10, Icons.CHEVRON_LEFT, null, false, true, this.e.around::leave);
      x = this.button(g, x, Marks.UNDO, null, false, this.e.canUndo(), this.e::undo);
      x = gap(g, this.button(g, x, Marks.REDO, null, false, this.e.sheet.canRedo(), this.e::redo));
      // What lies on the right first: the sliders get the room that is left.
      float right = 40.0F * 12 + 58.0F + 64.0F + 15.0F * 3;
      float room = Math.min(620.0F, this.w - x - right - 20.0F);
      java.util.List<Editor.Knob> knobs = this.e.knobsOf();
      float each = (room - 14.0F) / 2.0F;
      for (int i = 0; i < Math.min(2, knobs.size()) && each > 80.0F; i++) {
         this.e.slim(g, this.e.touch, knobs.get(i), x + i * (each + 14.0F), 3.0F, each);
      }

      x = gap(g, Math.max(x + room, this.w - right - 10.0F) - 15.0F);
      x = this.button(g, x, null, "−", false, true, () -> this.e.zoomBy(1.0 / 1.25));
      float zx = x;
      x = zx + 58.0F;
      Ui.center(g, this.e.os.fonts.semibold(15.0F), Ui.LABEL, Math.round(this.e.zoom * this.e.scale * 100.0) + "%", zx + 29.0F, 29.5F);
      this.e.touch.tap(zx, 2, 58, TOP - 4, this.e::one);
      x = this.button(g, x, null, "+", false, true, () -> this.e.zoomBy(1.25));
      x = this.button(g, x, Marks.LARGE, null, false, true, this.e::fit);
      x = gap(g, this.button(g, x, Marks.MAP, null, k.map, true, () -> k.map = !k.map));
      x = this.button(g, x, Icons.PHOTO, null, false, true, () -> this.e.panels.photos("Add a Photo", this.e::photo));
      x = this.button(g, x, Marks.RULER, null, this.e.guide.on(), true, () -> this.e.panels.show(Panels.Kind.GUIDES));
      x = this.button(g, x, Marks.FILTERS, null, false, true, this.e::filters);
      x = this.button(g, x, Marks.STEPS, null, false, true, () -> this.e.panels.show(Panels.Kind.HISTORY));
      x = gap(g, this.button(g, x, Icons.MORE, null, false, true, () -> this.e.panels.show(Panels.Kind.MORE)));
      x = this.button(g, x, Marks.KEYS, null, false, true, () -> this.e.panels.show(Panels.Kind.KEYS));
      x = this.button(g, x, Marks.LETTER, null, false, true, () -> {
         k.ui = (k.ui + 1) % 3;
         this.e.os.undo(new String[]{"Everything small", "Everything medium", "Everything large"}[k.ui], null);
      });
      x = this.button(g, x, Marks.BARE, null, false, true, () -> this.e.act(Shortcuts.Act.BARE));
      x = this.button(g, x, Marks.DOCK, null, k.dock, true, () -> k.dock = !k.dock);
      this.button(g, x, Marks.SMALL, null, false, true, () -> this.e.full(false));
   }

   /** The brushes that are always at hand, and how the tool is set. */
   private void second(Graphics2D g) {
      float x = LEFT + 8.0F;
      float end = this.w - (this.docks() ? RIGHT : 0.0F);
      if (this.e.floating == null && !this.e.pen.on() && (this.e.tool == Editor.Tool.BRUSH || this.e.tool == Editor.Tool.ERASER)) {
         x = this.favourites(g, x, TOP + 6.0F, LEFT + (end - LEFT) * 0.62F);
      }

      this.e.chips(g, x, TOP + 5.0F, end - x);
   }

   private float favourites(Graphics2D g, float x, float y, float end) {
      Kept k = this.e.kept;
      Font f = this.e.os.fonts.semibold(14.5F);
      String now = this.e.hand().name;
      for (String n : k.favourites) {
         String t = Lang.t(n);
         float bw = Ui.width(g, f, t) + 22.0F;
         if (x + bw > end - 40.0F) {
            break;
         }

         boolean on = n.equals(now);
         g.setColor(on ? Editor.ACCENT : Ui.RAISED);
         g.fill(Ui.round(x, y, bw, 32, 9));
         Ui.text(g, f, on ? Color.WHITE : Ui.LABEL, t, x + 11, y + 21.5F);
         this.e.touch.tap(x, y - 3, bw, 38, () -> this.e.use(Brush.of(n)));
         x += bw + 6.0F;
      }

      boolean in = k.favourites.contains(now);
      Marks.STAR.draw(g, x + 17, y + 16, 19.0F, in ? Editor.ACCENT : Ui.TERTIARY);
      this.e.touch.tap(x, y - 3, 34, 38, () -> this.e.favourite(now));
      return x + 46.0F;
   }

   private void left(Graphics2D g) {
      float room = this.h - TOP - 84.0F;
      float each = Math.min(66.0F, room / TOOLS.length);
      float y = TOP + 6.0F;
      for (Editor.Tool t : TOOLS) {
         boolean on = this.e.tool == t;
         if (on) {
            g.setColor(Ui.alpha(Editor.ACCENT, 44));
            g.fill(Ui.round(5, y + 1, LEFT - 11, each - 3, 11));
         }

         Color ink = on ? Editor.ACCENT : Ui.LABEL;
         t.mark.draw(g, LEFT * 0.5F - 3, y + each * 0.36F, Math.min(25.0F, each * 0.42F), ink);
         String n = Lang.t(t.title);
         Ui.center(g, Ui.smaller(g, this.e.os.fonts.semibold(12.0F), n, LEFT - 14), on ? ink : Ui.SECONDARY, n, LEFT * 0.5F, y + each - 9);
         Shortcuts.Act a = t.key();
         String key = a == null ? "" : k(a);
         if (!key.isEmpty() && key.length() < 3) {
            Ui.right(g, this.e.os.fonts.semibold(11.0F), Ui.TERTIARY, key, LEFT - 8, y + 14);
         }

         this.e.touch.tap(0, y, LEFT, each, () -> this.e.take(t));
         y += each;
      }

      float cy = this.h - 40.0F;
      this.dot(g, LEFT * 0.5F + 11, cy + 11, 15.0F, this.e.kept.second);
      this.dot(g, LEFT * 0.5F - 7, cy - 6, 20.0F, this.e.kept.color);
      this.e.touch.tap(0, cy - 32, LEFT, 64, () -> {
         if (this.docks()) {
            this.e.swapColors();
         } else {
            this.e.panels.show(Panels.Kind.COLOR);
         }
      });
   }

   private String k(Shortcuts.Act a) {
      return this.e.kept.keys.of(a);
   }

   private void dot(Graphics2D g, float x, float y, float r, int c) {
      g.setColor(Ui.PAGE);
      g.fill(new Ellipse2D.Float(x - r - 2, y - r - 2, r * 2 + 4, r * 2 + 4));
      g.setColor(Ui.SEPARATOR);
      g.fill(new Ellipse2D.Float(x - r - 1, y - r - 1, r * 2 + 2, r * 2 + 2));
      g.setColor(new Color(c));
      g.fill(new Ellipse2D.Float(x - r, y - r, r * 2, r * 2));
   }

   // ------------------------------------------------------------ the whole picture, small

   Rectangle2D.Float map(Rectangle2D.Float table) {
      float k = Math.min(190.0F / this.e.sheet.w, 150.0F / this.e.sheet.h);
      float mw = this.e.sheet.w * k;
      float mh = this.e.sheet.h * k;
      return new Rectangle2D.Float(table.x + 12, table.y + table.height - 12 - mh, mw, mh);
   }

   void map(Graphics2D g, Rectangle2D.Float table) {
      Rectangle2D.Float r = this.map(table);
      g.setColor(new Color(0, 0, 0, 50));
      g.fill(Ui.round(r.x - 5, r.y - 4, r.width + 10, r.height + 10, 9));
      g.setColor(Ui.SHEET);
      g.fill(Ui.round(r.x - 4, r.y - 4, r.width + 8, r.height + 8, 7));
      BufferedImage flat = this.e.sheet.flat(true);
      Object hint = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      java.awt.geom.AffineTransform t = java.awt.geom.AffineTransform.getTranslateInstance(r.x, r.y);
      t.scale(r.width / flat.getWidth(), r.height / flat.getHeight());
      g.drawImage(flat, t, null);
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, hint == null ? RenderingHints.VALUE_INTERPOLATION_BILINEAR : hint);
      float k = r.width / this.e.sheet.w;
      Path2D p = new Path2D.Float();
      float[][] c = {{table.x, table.y}, {table.x + table.width, table.y}, {table.x + table.width, table.y + table.height}, {table.x, table.y + table.height}};
      for (int i = 0; i < 4; i++) {
         float[] q = this.e.toPicture(c[i][0], c[i][1]);
         if (i == 0) {
            p.moveTo(r.x + q[0] * k, r.y + q[1] * k);
         } else {
            p.lineTo(r.x + q[0] * k, r.y + q[1] * k);
         }
      }

      p.closePath();
      Shape clip = g.getClip();
      g.clip(r);
      g.setStroke(new BasicStroke(2.0F));
      g.setColor(Editor.ACCENT);
      g.draw(p);
      g.setClip(clip);
      this.e.lid(r.x - 4, r.y - 4, r.width + 8, r.height + 8);
      this.e.touch.grab(r.x, r.y, r.width, r.height, 0, (fx, fy) -> this.e.look(fx, fy), null);
   }
}
