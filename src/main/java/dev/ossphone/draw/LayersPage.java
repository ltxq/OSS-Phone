package dev.ossphone.draw;

import dev.ossphone.os.Icons;
import dev.ossphone.os.Icons.Glyph;
import dev.ossphone.os.Lang;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** The layers and what can be done with them, each thing with its name and what it is for. */
final class LayersPage {
   private static final float ROW = 66.0F;

   /** Where something that is pulled can be put: on which layer, and in which folder. */
   private record Spot(float y, float in, Layer on, int folder) {
   }

   private final Panels p;
   private final Editor e;
   private final PhoneOS os;
   /** The folder whose buttons are shown, or 0. */
   private int folder;
   /** Touching layers chooses more of them. */
   private boolean several;
   private final List<Spot> spots = new ArrayList<>();
   private List<Layer> pulled;
   private Sheet.Folder pulledFolder;
   private float finger;
   private boolean far;
   /** What is being set with a slider, as it was before. */
   private Object target;
   private Object was;

   LayersPage(Panels p) {
      this.p = p;
      this.e = p.e;
      this.os = p.os;
   }

   private Sheet sheet() {
      return this.e.sheet;
   }

   private void step(Runnable what) {
      what.run();
      this.e.stepped();
   }

   private void look(String title, Consumer<Layer.Look> how) {
      Sheet s = this.sheet();
      s.as(title).change(() -> how.accept(s.layer().look));
      this.e.stepped();
   }

   /** A slider that is seen at once, and is one step when it is let go. */
   private <T> void live(Object of, Supplier<T> get, Consumer<T> set, T to) {
      if (this.target != of) {
         this.target = of;
         this.was = get.get();
      }

      set.accept(to);
      this.sheet().redraw();
   }

   @SuppressWarnings("unchecked")
   private <T> void settle(Object of, String title, Supplier<T> get, Consumer<T> set) {
      if (this.target == null || !this.target.equals(of) || this.p.pulling()) {
         return;
      }

      T now = get.get();
      set.accept((T)this.was);
      this.target = null;
      if (!now.equals(this.was)) {
         this.step(() -> this.sheet().as(title).change(() -> set.accept(now)));
      }

      this.was = null;
   }

   static String name(Layer l) {
      return l.look.words != null ? l.look.words.text.replace('\n', ' ') : l.look.name.matches("\\d+") ? Lang.f("Layer {}", l.look.name) : l.look.name;
   }

   /** The layer that is used now is in sight. */
   float start(float room) {
      Sheet s = this.sheet();
      float at = 150.0F;
      int last = 0;
      for (int i = s.layers.size() - 1; i > s.at; i--) {
         Sheet.Folder f = s.folder(s.layers.get(i).look.folder);
         at += (f == null || f.open ? ROW : 0.0F) + (f != null && f.id != last ? 56.0F : 0.0F);
         last = f == null ? 0 : f.id;
      }

      return at + 130.0F < room ? 0.0F : at - 110.0F;
   }

   // ------------------------------------------------------------ the list

   float list(Graphics2D g, float y) {
      Sheet s = this.sheet();
      Layer.Look now = s.layer().look;
      if (!this.e.kept.knowsLayers) {
         y = this.lesson(g, y);
      }

      float cw = (this.p.w - 42.0F - 18.0F) / 4.0F;
      boolean many = !s.also.isEmpty();
      this.button(g, 21, y, cw, "Add", Icons.PLUS, s.room(), () -> this.step(() -> s.add(new Layer(s.w, s.h, this.fresh()), s.at + 1)));
      this.button(g, 27 + cw, y, cw, many ? "Merge" : "Copy", many ? Marks.MERGE : Icons.COPY, many || s.count() + (now.mask == null ? 0 : 1) < s.most(), many ? () -> this.step(s::mergePicked) : this::copy);
      this.button(g, 33 + cw * 2, y, cw, "Delete", Icons.TRASH, true, this::delete);
      this.button(g, 39 + cw * 3, y, cw, "More", Icons.MORE, true, () -> this.e.open(Panels.Kind.LAYER));
      y += 66.0F;
      this.e.slider(g, this.p.touch, new Editor.Knob("Opacity", 0.0F, 100.0F, false, () -> (float)now.opacity, v -> this.<Integer>live(now, () -> now.opacity, o -> now.opacity = o, Math.round(v)), () -> now.opacity + "%"), 22, y, this.p.w - 44);
      this.<Integer>settle(now, "Opacity", () -> now.opacity, o -> now.opacity = o);
      y += 40.0F;
      float half = (this.p.w - 48.0F) / 2.0F;
      this.p.flag(g, 21, y, half, now.mode.title, now.mode != Blend.Mode.NORMAL, () -> this.e.open(Panels.Kind.MODES));
      this.p.flag(g, 27 + half, y, half, many ? Lang.f("{} chosen", s.also.size() + 1) : "Choose Several", this.several || many, () -> {
         this.several = !this.several && !many;
         s.also.clear();
      });
      y += 48.0F;
      if (s.onMask && now.mask != null) {
         Ui.center(g, this.os.fonts.regular(15.0F), Ui.SECONDARY, "Draw to hide, rub out to show", this.p.w * 0.5F, y + 14);
         y += 24.0F;
      }

      this.spots.clear();
      int last = 0;
      for (int i = s.layers.size() - 1; i >= 0; i--) {
         Layer l = s.layers.get(i);
         Sheet.Folder box = l.look.folder == 0 ? null : s.folder(l.look.folder);
         int id = box == null ? 0 : box.id;
         if (last != 0 && id != last && s.folder(last) != null && s.folder(last).open) {
            // The end of a folder: still in it, or already below it.
            this.spots.add(new Spot(y - 12.0F, 18.0F, l, last));
         }

         if (box != null && id != last) {
            this.spots.add(new Spot(y - 3.0F, 0.0F, l, 0));
            this.spots.add(new Spot(y + 46.0F, 18.0F, l, id));
            y = this.folder(g, y, box);
         }

         last = id;
         if (box != null && !box.open) {
            continue;
         }

         if (box == null) {
            this.spots.add(new Spot(y - 3.0F, 0.0F, l, 0));
         } else if (i + 1 < s.layers.size() && s.layers.get(i + 1).look.folder == id) {
            this.spots.add(new Spot(y - 3.0F, 18.0F, l, id));
         }

         y = this.row(g, y, l, i, box);
      }

      if (last != 0 && s.folder(last) != null && s.folder(last).open) {
         this.spots.add(new Spot(y - 12.0F, 18.0F, null, last));
      }

      this.spots.add(new Spot(y - 3.0F, 0.0F, null, 0));
      this.pulling(g);
      y = this.paper(g, y);
      y = this.p.line(g, y, Icons.FOLDER, "New Folder", null, false, () -> this.step(() -> this.folder = s.fold(Lang.f("Folder {}", s.folders.size() + 1)).id));
      y = this.p.line(g, y, Marks.FILTERS, "Add a Color Layer", null, false, () -> {
         if (s.room()) {
            this.e.open(Panels.Kind.ADJUST);
         } else {
            this.os.undo("No room for another layer", null);
         }
      });
      y = this.p.line(g, y, Marks.STEPS, "All Steps", null, false, () -> this.e.open(Panels.Kind.HISTORY));
      return this.p.line(g, y, Marks.MERGE, "Make One Layer of All", Lang.f("{} of {}", s.layers.size(), s.most()), false, () -> this.step(s::mergeAll));
   }

   private float lesson(Graphics2D g, float y) {
      Font f = this.os.fonts.regular(16.5F);
      String[] says = {"Layers are clear sheets, one on the other. Draw the lines on the upper one and the colors on the one below: then neither spoils the other.",
         "Pull the dots to put a layer elsewhere. The eye hides it. Touch the chosen one again for everything else."};
      float w = this.p.w - 78.0F;
      int n = 0;
      for (String s : says) {
         n += Ui.wrap(g, f, Lang.t(s), w).size();
      }

      float h = n * 22.0F + 74.0F;
      g.setColor(Ui.alpha(Editor.ACCENT, 34));
      g.fill(Ui.round(21, y, this.p.w - 42, h, 14));
      float at = y + 30.0F;
      for (String s : says) {
         at = Ui.lines(g, f, Ui.LABEL, Lang.t(s), 39, at, w, 22.0F) + 6.0F;
      }

      this.p.flag(g, this.p.w * 0.5F - 80, y + h - 50, 160, "Got It", true, () -> {
         this.e.kept.knowsLayers = true;
         this.e.kept.save();
      });
      return y + h + 10.0F;
   }

   private void button(Graphics2D g, float x, float y, float w, String name, Glyph mark, boolean can, Runnable action) {
      g.setColor(Ui.BUTTON);
      g.fill(Ui.round(x, y, w, 56, 12));
      Color ink = can ? Ui.LABEL : Ui.TERTIARY;
      mark.draw(g, x + w * 0.5F, y + 20, 21.0F, ink);
      Font f = this.os.fonts.semibold(14.0F);
      String t = Lang.t(name);
      Ui.center(g, Ui.smaller(g, f, t, w - 8), ink, t, x + w * 0.5F, y + 46);
      this.p.touch.tap(x, y, w, 56, () -> {
         if (can) {
            action.run();
         } else {
            this.os.undo("No room for another layer", null);
         }
      });
   }

   private float row(Graphics2D g, float y, Layer l, int i, Sheet.Folder box) {
      Sheet s = this.sheet();
      float in = (l.look.clip ? 20.0F : 0.0F) + (box == null ? 0.0F : 14.0F);
      boolean on = i == s.at;
      boolean also = s.also.contains(l);
      Layer m = l.look.mask;
      float right = this.p.w - 21.0F;
      if (y + ROW > 0 && y < this.p.h) {
         boolean seen = l.look.visible && (box == null || box.visible);
         boolean lifted = this.pulled != null && this.far && this.pulled.contains(l);
         if (box != null) {
            g.setColor(Ui.alpha(Editor.ACCENT, 90));
            g.fill(Ui.round(24, y - 4, 4, ROW, 2));
         }

         Panels.box(g, 21 + in, y, this.p.w - 42 - in, ROW - 6, on || also);
         if (l.look.label > 0) {
            g.setColor(Panels.LABELS[l.look.label - 1]);
            g.fill(Ui.round(23 + in, y + 9, 5, ROW - 24, 2.5F));
         }

         if (l.look.clip) {
            Marks.CLIP.draw(g, in + 8, y + 30, 16.0F, Ui.SECONDARY);
         }

         Marks.GRIP.draw(g, 41 + in, y + 30, 22.0F, lifted ? Editor.ACCENT : Ui.SECONDARY);
         float tx = 58.0F + in;
         if (l.look.adjust != null) {
            g.setColor(Ui.BUTTON);
            g.fill(Ui.round(tx + 3, y + 7, 46, 46, 8));
            Marks.FILTERS.draw(g, tx + 26, y + 30, 26.0F, Editor.ACCENT);
         } else {
            this.small(g, this.p.thumb(l, false), tx, y - 4, on && m != null && !s.onMask);
         }

         tx += 58.0F;
         if (m != null) {
            this.small(g, this.p.thumb(m, true), tx, y - 4, on && s.onMask);
            tx += 58.0F;
         }

         Color ink = seen ? Ui.LABEL : Ui.TERTIARY;
         Font f = this.os.fonts.semibold(17.0F);
         Font small = this.os.fonts.regular(13.5F);
         float room = right - 48.0F - (on ? 30.0F : 0.0F) - tx;
         Ui.text(g, f, ink, Ui.fit(g, f, name(l), room), tx, y + 27);
         String says = l.look.locked ? Lang.t("Locked") : l.look.lines ? Lang.t("Lines for Filling") : Lang.t(l.look.mode.title) + " · " + l.look.opacity + "%";
         Ui.text(g, small, l.look.locked ? Ui.RED : Ui.SECONDARY, Ui.fit(g, small, says, room), tx, y + 47);
         if (on) {
            Icons.MORE.draw(g, right - 58, y + 30, 21.0F, Ui.SECONDARY);
         }

         if (this.several) {
            g.setColor(on || also ? Editor.ACCENT : Ui.BUTTON);
            g.fill(new Ellipse2D.Float(right - 38, y + 18, 24, 24));
            if (on || also) {
               Icons.CHECK.draw(g, right - 26, y + 30, 14.0F, Color.WHITE);
            }
         } else {
            (l.look.visible ? Marks.EYE : Marks.EYE_OFF).draw(g, right - 26, y + 30, 23.0F, ink);
         }
      }

      this.p.touch.tap(50 + in, y, this.p.w - 71 - in, ROW - 6, () -> this.touched(l, i));
      if (m != null) {
         this.p.touch.tap(114 + in, y, 58, ROW - 6, () -> {
            s.at = i;
            s.onMask = true;
         });
      }

      if (!this.several) {
         this.p.touch.tap(right - 48, y, 48, ROW - 6, () -> this.step(() -> s.as("Eye").change(() -> l.look.visible = !l.look.visible)));
      }

      this.grip(21 + in, y, ROW - 6, () -> s.also.contains(l) || l == s.layer() ? s.picked() : List.of(l), null);
      return y + ROW;
   }

   private void touched(Layer l, int i) {
      Sheet s = this.sheet();
      if (this.several || this.e.adds()) {
         if (l != s.layer()) {
            if (!s.also.remove(l)) {
               s.also.add(l);
            }
         }

         return;
      }

      if (i == s.at && !s.onMask && s.also.isEmpty()) {
         this.e.open(Panels.Kind.LAYER);
         return;
      }

      s.also.clear();
      s.at = i;
      s.onMask = false;
   }

   private void grip(float x, float y, float h, Supplier<List<Layer>> what, Sheet.Folder f) {
      float[] from = {Float.NaN};
      this.p.touch.grab(x, y, 30, h, 0, (fx, fy) -> {
         float at = y + fy * h;
         if (Float.isNaN(from[0])) {
            from[0] = at;
            this.pulled = new ArrayList<>(what.get());
            this.pulledFolder = f;
            this.far = false;
         }

         this.far |= Math.abs(at - from[0]) > 9.0F;
         this.finger = at;
      }, this::dropped);
   }

   private Spot spot() {
      Spot best = null;
      for (Spot s : this.spots) {
         if ((this.pulledFolder == null || s.folder == 0) && (best == null || Math.abs(s.y - this.finger) < Math.abs(best.y - this.finger))) {
            best = s;
         }
      }

      return best;
   }

   /** Where it would go, and a list that follows the finger. */
   private void pulling(Graphics2D g) {
      if (this.pulled != null && !this.p.pulling()) {
         // Let go somewhere where nobody was told.
         this.pulled = null;
      }

      if (this.pulled == null || !this.far) {
         return;
      }

      Spot s = this.spot();
      if (s != null) {
         g.setColor(Editor.ACCENT);
         g.fill(Ui.round(21 + s.in, s.y - 2.5F, this.p.w - 42 - s.in, 5, 2.5F));
         g.fill(new Ellipse2D.Float(16 + s.in, s.y - 6, 12, 12));
      }

      String t = this.pulledFolder != null ? this.pulledFolder.name : this.pulled.size() > 1 ? Lang.f("{} layers", this.pulled.size()) : name(this.pulled.get(0));
      Font f = this.os.fonts.semibold(16.0F);
      t = Ui.fit(g, f, t, this.p.w - 140);
      g.setColor(Ui.alpha(Editor.ACCENT, 225));
      g.fill(Ui.round(58, this.finger - 17, Ui.width(g, f, t) + 26, 34, 12));
      Ui.text(g, f, Color.WHITE, t, 71, this.finger + 5.5F);
      this.p.follow(this.finger);
   }

   private void dropped() {
      List<Layer> what = this.pulled;
      Spot to = this.far ? this.spot() : null;
      this.pulled = null;
      if (what == null || to == null) {
         return;
      }

      Sheet s = this.sheet();
      Layer on = to.on;
      if (this.pulledFolder != null) {
         int[] r = s.run(this.pulledFolder.id);
         while (on != null && s.layers.indexOf(on) >= r[0] && s.layers.indexOf(on) < r[1]) {
            on = this.below(on);
         }

         Layer there = on;
         this.step(() -> s.put(this.pulledFolder, there));
         return;
      }

      while (on != null && what.contains(on)) {
         on = this.below(on);
      }

      Layer there = on;
      this.step(() -> s.put(what, there, to.folder));
   }

   private Layer below(Layer l) {
      int i = this.sheet().layers.indexOf(l);
      return i <= 0 ? null : this.sheet().layers.get(i - 1);
   }

   private void small(Graphics2D g, BufferedImage img, float x, float y, boolean on) {
      float ix = Math.round(x + (52 - img.getWidth()) * 0.5F);
      float iy = Math.round(y + 34 - img.getHeight() * 0.5F);
      g.drawImage(img, (int)ix, (int)iy, null);
      g.setColor(Ui.alpha(Ui.LABEL, 40));
      g.setStroke(new BasicStroke(1.0F));
      g.draw(new Rectangle2D.Float(ix - 0.5F, iy - 0.5F, img.getWidth(), img.getHeight()));
      if (on) {
         g.setColor(Editor.ACCENT);
         g.setStroke(new BasicStroke(2.6F));
         g.draw(new Rectangle2D.Float(ix - 1, iy - 1, img.getWidth() + 2, img.getHeight() + 2));
      }
   }

   private float paper(Graphics2D g, float y) {
      Sheet s = this.sheet();
      g.setColor(Ui.RAISED);
      g.fill(Ui.round(21, y, this.p.w - 42, 58, 13));
      this.p.swatch(g, 36, y + 12, 42, 34, s.paper == 0 ? 0xFFFFFF : s.paper & 0xFFFFFF, false);
      Font f = this.os.fonts.semibold(17.0F);
      String t = Lang.t(s.paper == 0 ? "No Paper: See-through" : "Paper");
      Ui.text(g, Ui.smaller(g, f, t, this.p.w - 250), Ui.LABEL, t, 92, y + 36);
      this.p.key(g, this.p.w - 142, y + 7, 52, Marks.FILL, null, () -> this.step(() -> s.as("Paper").change(() -> s.paper = 0xFF000000 | this.e.kept.color)));
      this.p.key(g, this.p.w - 84, y + 7, 52, s.paper == 0 ? Marks.EYE_OFF : Marks.EYE, null, () -> this.step(() -> s.as("Paper").change(() -> s.paper = s.paper == 0 ? 0xFFFFFFFF : 0)));
      return y + 66.0F;
   }

   /** The row of a folder; touched, what can be done with it comes below. */
   private float folder(Graphics2D g, float y, Sheet.Folder f) {
      Sheet s = this.sheet();
      boolean on = this.folder == f.id;
      int[] run = s.run(f.id);
      float high = on ? 140.0F : 50.0F;
      Panels.box(g, 21, y, this.p.w - 42, high, on);
      Font font = this.os.fonts.semibold(17.0F);
      Color ink = f.visible ? Ui.LABEL : Ui.TERTIARY;
      Marks.GRIP.draw(g, 41, y + 25, 22.0F, Ui.SECONDARY);
      (f.open ? Marks.OPEN : Marks.SHUT).draw(g, 66, y + 25, 16.0F, Ui.SECONDARY);
      Icons.FOLDER.draw(g, 94, y + 25, 23.0F, f.visible ? Editor.ACCENT : Ui.TERTIARY);
      Ui.text(g, font, ink, Ui.fit(g, font, f.name, this.p.w - 250), 114, y + 31);
      Ui.right(g, this.os.fonts.regular(14.0F), Ui.SECONDARY, run[1] - run[0] + " · " + f.opacity + "%", this.p.w - 78, y + 31);
      (f.visible ? Marks.EYE : Marks.EYE_OFF).draw(g, this.p.w - 47, y + 25, 23.0F, ink);
      this.p.touch.tap(82, y, this.p.w - 158, 50, () -> this.folder = on ? 0 : f.id);
      this.p.touch.tap(52, y, 30, 50, () -> f.open = !f.open);
      this.p.touch.tap(this.p.w - 72, y, 51, 50, () -> this.step(() -> s.as("Eye").change(() -> f.visible = !f.visible)));
      this.grip(21, y, 50, () -> List.copyOf(s.layers.subList(run[0], run[1])), f);
      if (!on) {
         return y + high + 6.0F;
      }

      this.e.slider(g, this.p.touch, new Editor.Knob("Opacity", 0.0F, 100.0F, false, () -> (float)f.opacity, v -> this.<Integer>live(f, () -> f.opacity, o -> f.opacity = o, Math.round(v)), () -> f.opacity + "%"), 36, y + 50, this.p.w - 72);
      this.<Integer>settle(f, "Opacity", () -> f.opacity, o -> f.opacity = o);
      float w = (this.p.w - 62.0F - 18.0F) / 4.0F;
      this.p.flag(g, 31, y + 90, w, "Name", false, () -> this.os.ask("Folder", "Name", f.name, t -> {
         if (!t.isBlank()) {
            this.step(() -> s.as("Name").change(() -> f.name = t.strip()));
         }
      }));
      this.p.flag(g, 37 + w, y + 90, w, "Merge", false, () -> this.step(() -> s.merge(f)));
      this.p.flag(g, 43 + w * 2, y + 90, w, "Unpack", false, () -> this.step(() -> s.unfold(f)));
      this.p.flag(g, 49 + w * 3, y + 90, w, "Delete", false, () -> {
         this.step(() -> s.remove(f));
         this.undoable("Folder deleted");
      });
      return y + high + 6.0F;
   }

   private void undoable(String said) {
      int rev = this.sheet().rev;
      this.os.undo(said, () -> {
         // Not if something else was done since.
         if (this.sheet().rev == rev) {
            this.e.undo();
         }
      });
   }

   String fresh() {
      int n = 1;
      for (Layer l : this.sheet().layers) {
         n = l.look.name.matches("\\d{1,6}") ? Math.max(n, Integer.parseInt(l.look.name) + 1) : n;
      }

      return Integer.toString(n);
   }

   void copy() {
      Sheet s = this.sheet();
      Layer l = s.layer().copy();
      l.look.name = Lang.f("{} copy", name(s.layer()));
      this.step(() -> s.add(l, s.at + 1));
   }

   private void delete() {
      Sheet s = this.sheet();
      boolean many = !s.also.isEmpty();
      this.step(many ? s::removePicked : s::remove);
      this.undoable(many ? "Layers deleted" : "Layer deleted");
   }

   // ------------------------------------------------------------ one layer, everything with its name

   /** What can be on or off, and what that means. */
   private float toggle(Graphics2D g, float y, String name, String why, boolean on, Runnable action) {
      float w = this.p.w - 42.0F;
      Font small = this.os.fonts.regular(14.0F);
      List<String> says = why == null ? List.of() : Ui.wrap(g, small, Lang.t(why), w - 100.0F);
      float h = Math.max(50.0F, 38.0F + says.size() * 18.0F);
      g.setColor(Ui.RAISED);
      g.fill(Ui.round(21, y, w, h, 13));
      Font f = this.os.fonts.semibold(17.0F);
      String t = Lang.t(name);
      Ui.text(g, Ui.smaller(g, f, t, w - 100), Ui.LABEL, t, 36, says.isEmpty() ? y + 31 : y + 26);
      for (int i = 0; i < says.size(); i++) {
         Ui.text(g, small, Ui.SECONDARY, says.get(i), 36, y + 46 + i * 18);
      }

      Ui.toggle(g, this.p.w - 98, y + h * 0.5F - 19, on);
      this.p.touch.tap(21, y, w, h, action);
      return y + h + 6.0F;
   }

   private float does(Graphics2D g, float y, Glyph mark, String name, Runnable action) {
      return this.p.line(g, y, mark, name, null, false, action);
   }

   float one(Graphics2D g, float y) {
      Sheet s = this.sheet();
      Layer l = s.layer();
      Layer.Look now = l.look;
      y = this.p.line(g, y, Icons.COMPOSE, "Name", name(l), false, () -> this.os.ask("Layer", "Name", now.name, t -> {
         if (!t.isBlank()) {
            this.look("Name", k -> k.name = t.strip());
         }
      }));
      float cw = (this.p.w - 42.0F - 7 * 8.0F) / 8.0F;
      for (int i = 0; i <= 7; i++) {
         float x = 21 + i * (cw + 8.0F);
         int n = i;
         g.setColor(i == 0 ? Ui.BUTTON : Panels.LABELS[i - 1]);
         g.fill(Ui.round(x, y, cw, 30, 9));
         if (i == 0) {
            Marks.CLOSE.draw(g, x + cw * 0.5F, y + 15, 12.0F, Ui.SECONDARY);
         }

         if (now.label == i) {
            g.setColor(Ui.LABEL);
            g.setStroke(new BasicStroke(2.2F));
            g.draw(Ui.round(x - 2, y - 2, cw + 4, 34, 11));
         }

         this.p.touch.tap(x, y - 4, cw, 38, () -> this.look("Label", k -> k.label = n));
      }

      y += 40.0F;
      if (now.adjust != null && now.adjust.filter() != null) {
         y = this.does(g, y, Marks.FILTERS, "Set the Colors Anew", () -> this.e.panels.tone(l));
      } else if (now.words != null) {
         y = this.does(g, y, Marks.TEXT, "Change the Text", () -> {
            this.p.close();
            this.e.rewriteLayer();
         });
      } else if (now.curve != null) {
         y = this.does(g, y, Marks.CURVE, "Change the Curve", () -> {
            this.p.close();
            this.e.take(Editor.Tool.PEN);
         });
      }

      if (now.adjust == null) {
         y = this.p.line(g, y, Marks.STAR, "Outline, Shadow, Glow", now.style != null && now.style.any() ? Lang.t("On") : null, false, () -> this.e.open(Panels.Kind.STYLE));
      }

      y = this.toggle(g, y, "Clip Below", "Only seen where the layer below has something. Good for shadows and light.", now.clip, () -> this.look("Clip Below", k -> k.clip = !k.clip));
      y = this.toggle(g, y, "Keep Edges", "Only what is colored already can be drawn over.", now.keep, () -> this.look("Keep Edges", k -> k.keep = !k.keep));
      y = this.toggle(g, y, "Locked", "Nothing can be drawn here by mistake.", now.locked, () -> this.look("Locked", k -> k.locked = !k.locked));
      if (now.adjust == null) {
         y = this.toggle(g, y, "Lines for Filling", "Fill stops at the lines of this layer, whichever layer you fill on.", now.lines, () -> this.look("Lines for Filling", k -> k.lines = !k.lines));
      }

      y = this.mask(g, y, now);
      y = this.p.caption(g, "Do with It", y);
      y = now.folder == 0 ? y : this.does(g, y, Icons.FOLDER, "Out of the Folder", () -> this.step(s::out));
      y = this.does(g, y, Marks.FILL, "Fill the Whole Layer", this.e::fillChosen);
      y = this.does(g, y, Marks.ERASER, "Clear the Layer", this.e::clear);
      y = !s.canMerge() ? y : this.does(g, y, Marks.MERGE, "Merge with the One Below", () -> this.step(s::mergeDown));
      return this.p.line(g, y, Icons.TRASH, "Delete Layer", null, true, () -> {
         this.p.back();
         this.delete();
      });
   }

   private float mask(Graphics2D g, float y, Layer.Look now) {
      Sheet s = this.sheet();
      y = this.p.caption(g, "Mask", y);
      if (now.mask == null) {
         return this.toggle(g, y, s.chosen == null ? "Add a Mask" : "Mask from What Is Chosen", "Hides parts of the layer without rubbing them out.", false, () -> {
            if (s.room()) {
               this.step(s::mask);
            } else {
               this.os.undo("No room for another layer", null);
            }
         });
      }

      float half = (this.p.w - 48.0F) / 2.0F;
      this.p.flag(g, 21, y, half, "On the Mask", s.onMask, () -> s.onMask = !s.onMask);
      this.p.flag(g, 27 + half, y, half, "Invert Mask", false, () -> this.step(s::turnMask));
      this.p.flag(g, 21, y + 46, half, "Apply Mask", false, () -> this.step(() -> s.unmask(true)));
      this.p.flag(g, 27 + half, y + 46, half, "Remove Mask", false, () -> this.step(() -> s.unmask(false)));
      return y + 94.0F;
   }

   // ------------------------------------------------------------ outline, shadow, glow

   private void style(Consumer<Style> how) {
      this.look("Outline, Shadow, Glow", k -> {
         Style n = k.style == null ? new Style() : k.style.copy();
         how.accept(n);
         k.style = n.any() ? n : null;
      });
   }

   private float styled(Graphics2D g, float y, String name, float least, float most, int value, String says, java.util.function.BiConsumer<Style, Integer> set) {
      Layer.Look now = this.sheet().layer().look;
      return this.p.knob(g, y, name, least, most, false, () -> (float)value, v -> {
         if (Math.round(v) != value && now.style != null) {
            Style n = now.style.copy();
            set.accept(n, Math.round(v));
            this.<Style>live(now, () -> now.style, o -> now.style = o, n);
         }
      }, () -> value + says);
   }

   private float inked(Graphics2D g, float y, int color, java.util.function.BiConsumer<Style, Integer> set) {
      this.p.swatch(g, 21, y, 52, 40, color, false);
      this.p.flag(g, 81, y, this.p.w - 102, "Take the Color That Is Chosen", false, () -> this.style(t -> set.accept(t, this.e.kept.color)));
      return y + 50.0F;
   }

   float style(Graphics2D g, float y) {
      Layer.Look now = this.sheet().layer().look;
      if (this.target == now) {
         this.<Style>settle(now, "Outline, Shadow, Glow", () -> now.style, o -> now.style = o);
      }

      Style t = now.style == null ? new Style() : now.style;
      y = this.toggle(g, y, "Outline", "A line around everything on the layer.", t.line, () -> this.style(n -> n.line = !n.line));
      if (t.line) {
         y = this.styled(g, y, "Width", 1, 60, t.lineSize, "", (n, v) -> n.lineSize = v);
         y = this.inked(g, y, t.lineColor, (n, v) -> n.lineColor = v);
      }

      y = this.toggle(g, y, "Shadow", "As if it floated over the paper.", t.shadow, () -> this.style(n -> n.shadow = !n.shadow));
      if (t.shadow) {
         y = this.styled(g, y, "Distance", 0, 100, t.shadowFar, "", (n, v) -> n.shadowFar = v);
         y = this.styled(g, y, "Angle", 0, 360, t.shadowAngle, "°", (n, v) -> n.shadowAngle = v);
         y = this.styled(g, y, "Softness", 0, 80, t.shadowSoft, "", (n, v) -> n.shadowSoft = v);
         y = this.styled(g, y, "Strength", 0, 100, t.shadowMuch, "%", (n, v) -> n.shadowMuch = v);
         y = this.inked(g, y, t.shadowColor, (n, v) -> n.shadowColor = v);
      }

      y = this.toggle(g, y, "Glow", "Light around it.", t.glow, () -> this.style(n -> n.glow = !n.glow));
      if (t.glow) {
         y = this.styled(g, y, "Size", 1, 100, t.glowSize, "", (n, v) -> n.glowSize = v);
         y = this.styled(g, y, "Strength", 0, 100, t.glowMuch, "%", (n, v) -> n.glowMuch = v);
         y = this.inked(g, y, t.glowColor, (n, v) -> n.glowColor = v);
      }

      return y;
   }

   // ------------------------------------------------------------ layers that change colors, and all steps

   float adjust(Graphics2D g, float y) {
      y = Ui.lines(g, this.os.fonts.regular(15.0F), Ui.SECONDARY, Lang.t("Changes the colors of everything below it. The drawing itself stays as it is, and it can be set anew at any time."), 22, y + 14, this.p.w - 44, 20.0F) + 8.0F;
      for (Filter f : Filter.ALL) {
         if (f.tone != null) {
            y = this.p.line(g, y, Marks.FILTERS, f.name, null, false, () -> {
               Sheet s = this.sheet();
               Layer l = new Layer(s.w, s.h, Lang.t(f.name));
               l.look.adjust = new Adjust(f, f.first(), this.e.kept.color);
               s.onMask = false;
               this.step(() -> s.as("Color Layer").add(l, s.at + 1));
               this.p.back();
               this.e.panels.tone(l);
            });
         }
      }

      return y;
   }

   float steps(Graphics2D g, float y) {
      Sheet s = this.sheet();
      List<String> all = s.titles();
      int at = s.steps();
      for (int i = all.size(); i >= 0; i--) {
         int n = i;
         boolean on = i == at;
         Panels.box(g, 21, y, this.p.w - 42, 42, on);
         Font f = on ? this.os.fonts.semibold(17.0F) : this.os.fonts.regular(17.0F);
         String t = Lang.t(i == 0 ? "As It Was Opened" : all.get(i - 1));
         Color ink = on ? Editor.ACCENT : i > at ? Ui.TERTIARY : Ui.LABEL;
         Ui.text(g, f, ink, Ui.fit(g, f, t, this.p.w - 130), 38, y + 27);
         Ui.right(g, this.os.fonts.regular(14.0F), Ui.TERTIARY, i == 0 ? "" : Integer.toString(i), this.p.w - 38, y + 27);
         this.p.touch.tap(21, y, this.p.w - 42, 42, () -> {
            if (n != s.steps()) {
               this.e.endAll();
               this.step(() -> s.to(n));
            }
         });
         y += 47.0F;
      }

      return y;
   }
}
