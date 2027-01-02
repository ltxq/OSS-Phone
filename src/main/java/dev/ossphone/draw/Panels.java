package dev.ossphone.draw;

import dev.ossphone.air.AirItem;
import dev.ossphone.cases.MyPictures;
import dev.ossphone.os.Aside;
import dev.ossphone.os.Icons;
import dev.ossphone.os.Icons.Glyph;
import dev.ossphone.os.Lang;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.PhotoRoll;
import dev.ossphone.os.Ui;
import dev.ossphone.os.apps.AirApp;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** What comes up over a drawing: the tools, the brush box, colors, layers, filters and so on. */
final class Panels {
   enum Kind {
      TOOLS("Tools", 480.0F), BRUSHES("Brushes", 690.0F), TUNE("Brush Settings", 560.0F), COLOR("Color", 690.0F), LAYERS("Layers", 790.0F), LAYER("This Layer", 760.0F), STYLE("Outline, Shadow, Glow", 640.0F), ADJUST("Color Layer", 690.0F), HISTORY("All Steps", 690.0F), KEYS("Keys and Mouse", 790.0F), MODES("How It Mixes", 560.0F), GUIDES("Rulers and Mirrors", 560.0F),
      FILTERS("Filters", 690.0F), FILTER("", 0.0F), FIGURES("Shapes", 560.0F), PHOTOS("Photos", 690.0F), MORE("More", 690.0F), SIZE("Size of the Picture", 560.0F);

      final String title;
      final float high;

      Kind(String title, float high) {
         this.title = title;
         this.high = high;
      }
   }

   /** What layers can be marked with. */
   static final Color[] LABELS = {new Color(0xE5484D), new Color(0xF2903D), new Color(0xF0C22E), new Color(0x3FB36B), new Color(0x3E8EF7), new Color(0x8A63F2), new Color(0x8D93A1)};

   final Editor e;
   final PhoneOS os;
   final Touch touch = new Touch();
   private Kind kind;
   private final List<Kind> from = new ArrayList<>();
   private long since;
   private float scroll;
   private float most;
   private float x0;
   private float y0;
   float w;
   float h;
   private float top;
   private boolean held;
   private boolean moved;
   private float pressX;
   private float pressY;
   private float lastY;
   private Touch.Grab grab;
   private int changes;

   private Brush.Group group = Brush.Group.PENS;
   private Filter.Group filters = Filter.Group.COLOR;

   private Filter filter;
   private float[] knobs;
   private Layer filtered;
   private int asked;
   // The filter "Curves": for all colors, red, green and blue, and how often each brightness is there.
   private final Curve[] curves = {new Curve(0, 0, 1, 1), new Curve(0, 0, 1, 1), new Curve(0, 0, 1, 1), new Curve(0, 0, 1, 1)};
   private static final Color[] CURVE_INKS = {Ui.LABEL, new Color(0xE5484D), new Color(0x30A46C), new Color(0x3E83F7)};
   private int curve;
   private int point = -1;
   private boolean pulling;
   private volatile float[] often;
   private int shown;
   private boolean working;
   private boolean ending;
   private boolean comparing;
   private int[] result;
   private volatile int[] fresh;
   private volatile int freshOf;
   private volatile boolean failed;

   private String photoTitle = "";
   private Consumer<BufferedImage> photo;
   private List<Path> files = List.of();
   private final Map<Path, BufferedImage> thumbs = new HashMap<>();
   private final java.util.Set<Path> wanted = new java.util.HashSet<>();

   private int nw;
   private int nh;
   private boolean stretch;

   private final ColorPage colors;
   private final LayersPage layers;
   private final KeysPage keys;
   /** This one page is always there, in a place of its own beside the picture. */
   private final Kind docked;
   /** A layer that changes colors, whose settings are changed. */
   private Layer toned;
   private Adjust tonedWas;

   Panels(Editor e) {
      this(e, null);
   }

   Panels(Editor e, Kind docked) {
      this.e = e;
      this.os = e.os;
      this.docked = docked;
      this.kind = docked;
      this.colors = new ColorPage(this);
      this.layers = new LayersPage(this);
      this.keys = new KeysPage(this);
   }

   boolean docked() {
      return this.docked != null;
   }

   /** Where a docked page is. */
   void at(float x, float y, float w, float h) {
      this.x0 = x;
      this.y0 = y;
      this.w = w;
      this.h = h;
   }

   boolean over(float x, float y) {
      return x >= this.x0 && y >= this.y0 && x < this.x0 + this.w && y < this.y0 + this.h;
   }

   /** Something on the page is being pulled. */
   boolean pulling() {
      return this.held && this.grab != null;
   }

   /** What is pulled near an edge moves the page. */
   void follow(float y) {
      float by = y < this.top + 26.0F ? -9.0F : y > this.h - 60.0F ? 9.0F : 0.0F;
      float to = Math.max(0.0F, Math.min(this.most, this.scroll + by));
      if (to != this.scroll) {
         this.scroll = to;
         this.changes++;
      }
   }

   boolean waitsForKey() {
      return this.kind == Kind.KEYS && this.keys.waits();
   }

   void key(int key, boolean down) {
      this.keys.key(key, down);
      this.changes++;
   }

   boolean open() {
      return this.kind != null && this.docked == null;
   }

   boolean trying() {
      return this.filter != null;
   }

   void show(Kind k) {
      if (this.kind == null) {
         this.since = System.nanoTime();
         this.from.clear();
      } else if (this.kind != k) {
         this.from.add(this.kind);
      }

      this.kind = k;
      this.scroll = 0.0F;
      this.held = false;
      this.keys.stop();
      if (k == Kind.BRUSHES) {
         this.group = this.e.hand().group;
      } else if (k == Kind.SIZE) {
         this.nw = this.e.sheet.w;
         this.nh = this.e.sheet.h;
      } else if (k == Kind.LAYERS) {
         this.scroll = this.layers.start(this.e.wide ? 410.0F : 640.0F);
      }

      this.changes++;
   }

   void close() {
      if (this.docked != null) {
         return;
      }

      this.dropFilter();
      this.kind = null;
      this.from.clear();
      this.changes++;
   }

   boolean back() {
      if (this.kind == null || this.docked != null) {
         return false;
      }

      if (this.waitsForKey()) {
         this.keys.stop();
         this.changes++;
         return true;
      }

      if (this.kind == Kind.FILTER) {
         this.dropFilter();
      }

      if (this.from.isEmpty()) {
         this.close();
      } else {
         this.kind = this.from.remove(this.from.size() - 1);
         this.scroll = 0.0F;
         this.changes++;
      }

      return true;
   }

   void leave() {
      this.close();
   }

   int stateHash() {
      long t = this.kind == null || this.docked != null ? 0L : Math.min(200L, (System.nanoTime() - this.since) / 1_000_000L);
      return (this.changes * 31 + (int)t) * 31 + (this.kind == Kind.BRUSHES ? Samples.rev() * 7 : 0) + this.freshOf + (this.failed ? 1 : 0) + this.touch.hits.revision();
   }

   // ------------------------------------------------------------ the frame

   void render(Graphics2D g, int aw, int ah) {
      if (this.kind == null) {
         return;
      }

      if (this.docked != null) {
         this.docked(g);
         return;
      }

      float t = Math.min(1.0F, (System.nanoTime() - this.since) / 1.9E8F);
      t = 1.0F - (1.0F - t) * (1.0F - t) * (1.0F - t);
      this.touch.clear();
      boolean wide = this.e.wide || this.e.full;
      float high = this.kind == Kind.FILTER ? (this.filter.curves() ? 506.0F : 150.0F + this.filter.knobs.size() * 44.0F) : this.kind.high;
      this.w = wide ? 480.0F : aw;
      this.h = wide ? ah : high;
      this.x0 = wide ? aw - this.w * t : 0.0F;
      this.y0 = wide ? 0.0F : ah - this.h * t;
      if (this.e.full) {
         // A window of its own, next to what is docked.
         java.awt.geom.Rectangle2D.Float r = this.e.table();
         this.w = 430.0F;
         this.h = Math.min(r.height - 16.0F, high + 20.0F);
         this.x0 = r.x + r.width - (this.w + 10.0F) * t;
         this.y0 = r.y + 8.0F;
      } else if (this.kind != Kind.FILTER && this.kind != Kind.GUIDES && this.kind != Kind.COLOR) {
         g.setColor(new Color(0, 0, 0, Math.round(70 * t)));
         g.fillRect(0, 0, aw, ah);
      }

      AffineTransform was = g.getTransform();
      Shape clip = g.getClip();
      g.translate(this.x0, this.y0);
      this.touch.from(this.x0, this.y0);
      g.setColor(new Color(0, 0, 0, 34));
      g.fill(Ui.round(-5, -5, this.w + 10, this.e.full ? this.h + 10 : this.h + 60, 30));
      g.setColor(Ui.SHEET);
      g.fill(this.e.full ? Ui.round(0, 0, this.w, this.h, 22) : Ui.round(0, 0, wide ? this.w + 40 : this.w, this.h + 40, 26));
      this.head(g);
      float end = this.e.full ? this.h - 10.0F : wide ? this.h - 24.0F : this.h - 54.0F;
      this.top = this.kind == Kind.BRUSHES || this.kind == Kind.FILTERS ? 108.0F : 62.0F;
      if (this.kind == Kind.BRUSHES) {
         this.groups(g);
      } else if (this.kind == Kind.FILTERS) {
         this.filterGroups(g);
      }

      this.page(g, end);
      g.setTransform(was);
      g.setClip(clip);
   }

   private void docked(Graphics2D g) {
      this.touch.clear();
      AffineTransform was = g.getTransform();
      Shape clip = g.getClip();
      g.translate(this.x0, this.y0);
      this.touch.from(this.x0, this.y0);
      g.setColor(Ui.SHEET);
      g.fill(new Rectangle2D.Float(0, 0, this.w, this.h));
      g.setColor(Ui.SEPARATOR);
      g.fill(new Rectangle2D.Float(0, 0, this.w, 1));
      g.fill(new Rectangle2D.Float(0, 0, 1, this.h));
      Ui.text(g, this.os.fonts.bold(18.0F), Ui.LABEL, this.kind.title, 21, 28);
      this.question(g, this.w - 30, 22);
      this.top = 40.0F;
      this.page(g, this.h - 4.0F);
      g.setTransform(was);
      g.setClip(clip);
   }

   /** Layers are not easy to understand: what they are is told again. */
   private void question(Graphics2D g, float x, float y) {
      if (this.kind == Kind.LAYERS) {
         g.setColor(Ui.BUTTON);
         g.fill(new Ellipse2D.Float(x - 14, y - 14, 28, 28));
         Ui.center(g, this.os.fonts.bold(17.0F), Ui.SECONDARY, "?", x, y + 6);
         this.touch.tap(x - 20, y - 20, 40, 40, () -> {
            this.e.kept.knowsLayers = !this.e.kept.knowsLayers;
            this.scroll = 0.0F;
         });
      }
   }

   private void page(Graphics2D g, float end) {
      g.clip(new Rectangle2D.Float(0, this.top, this.w, end - this.top));
      this.touch.between(this.top, end);
      float from = this.top + 4.0F - this.scroll;
      float last = switch (this.kind) {
         case TOOLS -> this.tools(g, from);
         case BRUSHES -> this.brushes(g, from);
         case TUNE -> this.tune(g, from);
         case COLOR -> this.colors.draw(g, from);
         case LAYERS -> this.layers.list(g, from);
         case LAYER -> this.layers.one(g, from);
         case STYLE -> this.layers.style(g, from);
         case ADJUST -> this.layers.adjust(g, from);
         case HISTORY -> this.layers.steps(g, from);
         case KEYS -> this.keys.draw(g, from);
         case MODES -> this.modes(g, from);
         case GUIDES -> this.guides(g, from);
         case FILTERS -> this.filters(g, from);
         case FILTER -> this.filter(g, from);
         case FIGURES -> this.figures(g, from);
         case PHOTOS -> this.photos(g, from);
         case MORE -> this.more(g, from);
         case SIZE -> this.size(g, from);
      };
      this.most = Math.max(0.0F, last + this.scroll - end + 8.0F);
      if (this.scroll > this.most) {
         this.scroll = this.most;
         this.changes++;
      }
   }

   private void head(Graphics2D g) {
      float x = 22.0F;
      if (!this.from.isEmpty() && this.kind != Kind.FILTER) {
         Icons.CHEVRON_LEFT.draw(g, 26, 34, 22.0F, Editor.ACCENT);
         this.touch.tap(0, 0, 56, 62, this::back);
         x = 50.0F;
      }

      String title = this.kind == Kind.FILTER ? this.filter.name : this.kind == Kind.PHOTOS ? this.photoTitle : this.kind.title;
      Font f = this.os.fonts.bold(23.0F);
      if (this.kind == Kind.FILTER) {
         Ui.center(g, f, Ui.LABEL, title, this.w * 0.5F, 41);
         Ui.text(g, this.os.fonts.semibold(19.0F), Ui.SECONDARY, "Cancel", 22, 40);
         Ui.right(g, this.os.fonts.semibold(19.0F), this.ending ? Ui.TERTIARY : Editor.ACCENT, "Apply", this.w - 22, 40);
         this.touch.tap(0, 0, 130, 62, this::back);
         this.touch.tap(this.w - 130, 0, 130, 62, this::apply);
      } else {
         Ui.text(g, f, Ui.LABEL, title, x, 41);
         Ui.right(g, this.os.fonts.semibold(19.0F), Editor.ACCENT, "Done", this.w - 22, 40);
         this.touch.tap(this.w - 120, 0, 120, 62, this::close);
         this.question(g, Math.min(this.w - 150, x + Ui.width(g, f, title) + 30), 34);
      }
   }

   boolean press(float x, float y) {
      if (this.kind == null) {
         return false;
      }

      this.held = true;
      this.moved = false;
      this.pressX = x;
      this.pressY = y;
      this.lastY = y;
      this.grab = null;
      if (this.e.full && this.docked == null ? !this.over(x, y) : x < this.x0 || y < this.y0) {
         if (this.kind == Kind.FILTER) {
            // How it was before, as long as the finger is there.
            this.comparing = true;
            if (this.toned != null) {
               this.tone(this.tonedWas);
            } else {
               this.e.sheet.attempt(null, null);
            }
         } else {
            this.close();
            this.held = true;
            this.moved = true;
         }

         return true;
      }

      this.grab = this.touch.grabbed(x, y);
      if (this.grab != null) {
         this.grab.pull(x, y);
         this.changes++;
      }

      return true;
   }

   boolean drag(float x, float y) {
      if (!this.held) {
         return false;
      }

      if (this.grab != null) {
         this.grab.pull(x, y);
         this.changes++;
      } else if (this.kind != null && !this.comparing) {
         if (!this.moved && Math.abs(y - this.pressY) > 8.0F) {
            this.moved = true;
            this.lastY = y;
         }

         if (this.moved) {
            this.scroll = Math.max(0.0F, Math.min(this.most, this.scroll - (y - this.lastY)));
            this.lastY = y;
            this.changes++;
         }
      }

      return true;
   }

   boolean release(float x, float y) {
      if (!this.held) {
         return false;
      }

      this.held = false;
      if (this.comparing) {
         this.comparing = false;
         if (this.toned != null) {
            this.tone(new Adjust(this.filter, this.knobs, this.toned.look.adjust.color));
         } else if (this.filter != null && this.result != null) {
            this.e.sheet.attempt(this.filtered, this.result);
         }
      } else if (this.grab != null) {
         Touch.Grab g = this.grab;
         this.grab = null;
         if (g.end() != null) {
            g.end().run();
         }
      } else if (this.kind != null && !this.moved && Math.abs(x - this.pressX) < 30.0F) {
         this.touch.hits.press(this.pressX, this.pressY);
      }

      this.changes++;
      return true;
   }

   boolean scroll(float x, float y, double amount) {
      if (this.kind == null) {
         return false;
      } else if (this.e.full ? this.over(x, y) : x >= this.x0 && y >= this.y0) {
         this.scroll = Math.max(0.0F, Math.min(this.most, this.scroll - (float)amount * 70.0F));
         this.changes++;
         return true;
      }

      return this.docked == null && !this.e.full && this.kind != Kind.FILTER && this.kind != Kind.GUIDES && this.kind != Kind.COLOR;
   }

   // ------------------------------------------------------------ parts that several have

   float caption(Graphics2D g, String text, float y) {
      Ui.text(g, this.os.fonts.semibold(16.0F), Ui.SECONDARY, text, 22, y + 20);
      return y + 30.0F;
   }

   static void box(Graphics2D g, float x, float y, float w, float h, boolean on) {
      g.setColor(on ? Ui.alpha(Editor.ACCENT, 40) : Ui.RAISED);
      g.fill(Ui.round(x, y, w, h, 13));
      if (on) {
         g.setColor(Editor.ACCENT);
         g.setStroke(new BasicStroke(2.2F));
         g.draw(Ui.round(x + 1, y + 1, w - 2, h - 2, 12));
      }
   }

   private void tile(Graphics2D g, float x, float y, float w, float h, String name, Glyph mark, boolean on, Runnable action) {
      box(g, x, y, w, h, on);
      mark.draw(g, x + w * 0.5F, y + h * 0.38F, Math.min(34.0F, h * 0.38F), on ? Editor.ACCENT : Ui.LABEL);
      Font f = this.os.fonts.semibold(14.5F);
      String t = Lang.t(name);
      Ui.center(g, Ui.smaller(g, f, t, w - 10), on ? Editor.ACCENT : Ui.LABEL, t, x + w * 0.5F, y + h - 13);
      this.touch.tap(x, y, w, h, action);
   }

   /** Words in rounded boxes, in as many lines as they need. */
   float pills(Graphics2D g, float y, String[] names, int on, java.util.function.IntConsumer then) {
      Font f = this.os.fonts.semibold(16.0F);
      float x = 21.0F;
      for (int i = 0; i < names.length; i++) {
         float pw = Ui.width(g, f, names[i]) + 28.0F;
         if (x + pw > this.w - 21.0F && x > 21.0F) {
            x = 21.0F;
            y += 44.0F;
         }

         g.setColor(i == on ? Editor.ACCENT : Ui.BUTTON);
         g.fill(Ui.round(x, y, pw, 36, 18));
         Ui.text(g, f, i == on ? Color.WHITE : Ui.LABEL, names[i], x + 14, y + 24);
         int n = i;
         this.touch.tap(x, y - 3, pw, 42, () -> then.accept(n));
         x += pw + 8.0F;
      }

      return y + 48.0F;
   }

   float line(Graphics2D g, float y, Glyph mark, String title, String value, boolean red, Runnable action) {
      g.setColor(Ui.RAISED);
      g.fill(Ui.round(21, y, this.w - 42, 54, 13));
      mark.draw(g, 50, y + 27, 23.0F, red ? Ui.RED : Editor.ACCENT);
      Font f = this.os.fonts.regular(20.0F);
      Ui.text(g, f, red ? Ui.RED : Ui.LABEL, Ui.fit(g, f, title, this.w - (value == null ? 120 : 260)), 78, y + 34);
      if (value != null) {
         Ui.right(g, f, Ui.SECONDARY, value, this.w - 40, y + 34);
      }

      this.touch.tap(21, y, this.w - 42, 54, action);
      return y + 60.0F;
   }

   float knob(Graphics2D g, float y, String name, float least, float most, boolean fine, java.util.function.Supplier<Float> get, Consumer<Float> set, java.util.function.Supplier<String> says) {
      this.e.slider(g, this.touch, new Editor.Knob(name, least, most, fine, get, set, says), 22, y, this.w - 44);
      return y + 44.0F;
   }

   // ------------------------------------------------------------ tools and shapes

   private float tools(Graphics2D g, float y) {
      List<Runnable> does = new ArrayList<>();
      List<String> names = new ArrayList<>();
      List<Glyph> marks = new ArrayList<>();
      List<Boolean> on = new ArrayList<>();
      for (Editor.Tool t : Editor.Tool.values()) {
         names.add(t.title);
         marks.add(t.mark);
         on.add(this.e.tool == t);
         does.add(() -> {
            this.close();
            this.e.take(t);
         });
         if (t == Editor.Tool.ERASER) {
            for (Brush.Group b : new Brush.Group[]{Brush.Group.SMUDGE, Brush.Group.LIQUIFY}) {
               names.add(b.title);
               marks.add(b == Brush.Group.SMUDGE ? Marks.SMUDGE : Marks.LIQUIFY);
               on.add(this.e.tool == Editor.Tool.BRUSH && this.e.brush.group == b);
               does.add(() -> {
                  this.e.take(Editor.Tool.BRUSH);
                  this.e.use(Brush.in(b).get(0));
                  this.close();
               });
            }
         }
      }

      this.also(names, marks, on, does, "Photo", Icons.PHOTO, () -> this.photos("Add a Photo", this.e::photo));
      this.also(names, marks, on, does, "Filters", Marks.FILTERS, this.e::filters);
      this.also(names, marks, on, does, "Rulers", Marks.RULER, () -> this.show(Kind.GUIDES));
      this.also(names, marks, on, does, "Next to It", Icons.TACK, () -> this.photos("A Picture to Look At", img -> this.e.beside = img));
      float cw = (this.w - 42.0F - 24.0F) / 4.0F;
      for (int i = 0; i < names.size(); i++) {
         this.tile(g, 21 + i % 4 * (cw + 8), y + i / 4 * 92.0F, cw, 84, names.get(i), marks.get(i), on.get(i), does.get(i));
      }

      return y + (names.size() + 3) / 4 * 92.0F;
   }

   private void also(List<String> names, List<Glyph> marks, List<Boolean> on, List<Runnable> does, String name, Glyph mark, Runnable what) {
      names.add(name);
      marks.add(mark);
      on.add(false);
      does.add(what);
   }

   private float figures(Graphics2D g, float y) {
      Figure[] all = Figure.values();
      float cw = (this.w - 42.0F - 24.0F) / 4.0F;
      for (int i = 0; i < all.length; i++) {
         Figure f = all[i];
         this.tile(g, 21 + i % 4 * (cw + 8), y + i / 4 * 92.0F, cw, 84, f.title, Marks.of(f), this.e.figure == f, () -> {
            this.e.figure = f;
            this.close();
         });
      }

      return y + (all.length + 3) / 4 * 92.0F;
   }

   // ------------------------------------------------------------ brushes

   private float groupsAt;

   /** One line of words that is as long as it has to be; the chosen one is in sight. */
   private void row(Graphics2D g, String[] names, int on, java.util.function.IntConsumer then) {
      Font f = this.os.fonts.semibold(15.5F);
      float all = 0.0F;
      float at = 0.0F;
      float aw = 0.0F;
      for (int i = 0; i < names.length; i++) {
         float pw = Ui.width(g, f, names[i]) + 24.0F;
         if (i == on) {
            at = all;
            aw = pw;
         }

         all += pw + 6.0F;
      }

      float room = this.w - 42.0F;
      this.groupsAt = Math.max(0.0F, Math.min(Math.max(0.0F, all - 6.0F - room), at + aw * 0.5F - room * 0.5F));
      Shape clip = g.getClip();
      g.clip(new Rectangle2D.Float(0, 60, this.w, 46));
      float x = 21.0F - this.groupsAt;
      for (int i = 0; i < names.length; i++) {
         float pw = Ui.width(g, f, names[i]) + 24.0F;
         g.setColor(i == on ? Editor.ACCENT : Ui.BUTTON);
         g.fill(Ui.round(x, 64, pw, 34, 17));
         Ui.text(g, f, i == on ? Color.WHITE : Ui.LABEL, Lang.t(names[i]), x + 12, 86.5F);
         int n = i;
         this.touch.tap(x, 60, pw, 44, () -> {
            then.accept(n);
            this.scroll = 0.0F;
         });
         x += pw + 6.0F;
      }

      g.setClip(clip);
   }

   private void groups(Graphics2D g) {
      Brush.Group[] all = Brush.Group.values();
      int n = this.e.tool == Editor.Tool.ERASER ? Brush.Group.SMUDGE.ordinal() : all.length;
      String[] names = new String[n];
      for (int i = 0; i < n; i++) {
         names[i] = all[i].title;
      }

      this.row(g, names, this.group.ordinal(), i -> this.group = all[i]);
   }

   private float brushes(Graphics2D g, float y) {
      Font f = this.os.fonts.semibold(17.0F);
      for (Brush b : Brush.in(this.group)) {
         boolean on = this.e.hand().name.equals(b.name);
         box(g, 21, y, this.w - 42, 70, on);
         String t = Lang.t(b.name);
         Ui.text(g, Ui.smaller(g, f, t, 128), on ? Editor.ACCENT : Ui.LABEL, t, 36, y + 41);
         BufferedImage img = Samples.of(b);
         if (img != null) {
            g.drawImage(img, Math.round(this.w - 21 - Samples.W - 4), Math.round(y + 3), null);
         }

         this.touch.tap(21, y, this.w - 42, 70, () -> {
            if (this.e.hand().name.equals(b.name)) {
               this.show(Kind.TUNE);
            } else {
               this.e.use(b);
               this.close();
            }
         });
         y += 76.0F;
      }

      Ui.center(g, this.os.fonts.regular(15.0F), Ui.SECONDARY, "Tap the chosen one again to change it", this.w * 0.5F, y + 20);
      return y + 34.0F;
   }

   static String part(float v) {
      return Math.round(v * 100.0F) + "%";
   }

   private float tune(Graphics2D g, float y) {
      Brush b = this.e.hand();
      g.setColor(Ui.RAISED);
      g.fill(Ui.round(21, y, this.w - 42, 70, 13));
      Ui.text(g, this.os.fonts.semibold(18.0F), Ui.LABEL, b.name, 38, y + 42);
      BufferedImage img = Samples.of(Brush.of(b.name));
      if (img != null) {
         g.drawImage(img, Math.round(this.w - 21 - Samples.W - 4), Math.round(y + 3), null);
      }

      y += 82.0F;
      y = this.knob(g, y, "Size", 1.0F, 500.0F, true, () -> b.size, v -> b.size = v < 10.0F ? Math.round(v * 2.0F) / 2.0F : Math.round(v), () -> Integer.toString(Math.round(b.size)));
      y = this.knob(g, y, b.paints() ? "Opacity" : "Strength", 0.01F, 1.0F, false, () -> b.opacity, v -> b.opacity = v, () -> part(b.opacity));
      y = this.knob(g, y, "Steady", 0.0F, 10.0F, false, () -> (float)this.e.kept.steady, v -> this.e.kept.steady = Math.round(v), () -> Integer.toString(this.e.kept.steady));
      Kept kept = this.e.kept;
      this.flag(g, 21, y + 4, this.w - 42, Pen.felt() ? "Pen Pressure: It Is Felt" : "Pen Pressure (Drawing Tablet)", kept.pen, () -> kept.pen = !kept.pen);
      y += 54.0F;
      if (kept.pen) {
         y = this.knob(g, y, "Pen: Size", 0.0F, 1.0F, false, () -> kept.penSize, v -> kept.penSize = v, () -> part(kept.penSize));
         y = this.knob(g, y, "Pen: Strength", 0.0F, 1.0F, false, () -> kept.penFlow, v -> kept.penFlow = v, () -> part(kept.penFlow));
         y = this.knob(g, y, "Pen: Firmness", -1.0F, 1.0F, false, () -> kept.penFeel, v -> kept.penFeel = v, () -> part(kept.penFeel));
      }

      if (b.act != Brush.Act.PIXEL) {
         if (b.tip == Brush.Tip.ROUND) {
            y = this.knob(g, y, "Hardness", 0.0F, 1.0F, false, () -> b.hard, v -> b.hard = v, () -> part(b.hard));
         }

         y = this.knob(g, y, "Distance", 0.02F, 3.0F, true, () -> b.gap, v -> b.gap = v, () -> part(b.gap));
      }

      if (b.act == Brush.Act.PAINT) {
         y = this.knob(g, y, "Flow", 0.02F, 1.0F, false, () -> b.flow, v -> b.flow = v, () -> part(b.flow));
         y = this.knob(g, y, "Scatter", 0.0F, 3.0F, false, () -> b.scatter, v -> b.scatter = v, () -> part(b.scatter));
         y = this.knob(g, y, "Uneven Size", 0.0F, 1.0F, false, () -> b.vary, v -> b.vary = v, () -> part(b.vary));
         if (b.grain != Grain.NONE && !b.rim) {
            y = this.knob(g, y, "Paper", 0.0F, 3.0F, false, () -> b.depth, v -> b.depth = v, () -> part(b.depth));
         }
      }

      if (b.paints()) {
         y = this.knob(g, y, "Many Colors", 0.0F, 1.0F, false, () -> b.hue, v -> b.hue = v, () -> part(b.hue));
      }

      if (b.act == Brush.Act.PAINT && b.tip != Brush.Tip.STAMP) {
         g.setColor(Ui.RAISED);
         g.fill(Ui.round(21, y + 4, this.w - 42, 54, 13));
         Ui.text(g, this.os.fonts.regular(19.0F), Ui.LABEL, "Thin Ends", 38, y + 38);
         Ui.toggle(g, this.w - 102, y + 11, b.taper);
         this.touch.tap(21, y + 4, this.w - 42, 54, () -> {
            b.taper = !b.taper;
            this.e.kept.tune(b);
         });
         y += 66.0F;
      }

      if (this.held && this.grab != null) {
         this.e.kept.tune(b);
      }

      return this.line(g, y + 2, Marks.UNDO, "As It Was", null, false, () -> {
         this.e.kept.tuned.remove(b.name);
         Brush was = this.e.kept.brush(b.name);
         if (this.e.tool == Editor.Tool.ERASER) {
            this.e.eraser = was;
         } else {
            this.e.brush = was;
         }
      });
   }

   // ------------------------------------------------------------ color

   void swatch(Graphics2D g, float x, float y, float w, float h, int rgb, boolean on) {
      g.setColor(Ui.SEPARATOR);
      g.fill(Ui.round(x - 1, y - 1, w + 2, h + 2, 11));
      g.setColor(new Color(rgb));
      g.fill(Ui.round(x, y, w, h, 10));
      if (on) {
         g.setStroke(new BasicStroke(2.6F));
         g.setColor(Editor.ACCENT);
         g.draw(Ui.round(x - 3, y - 3, w + 6, h + 6, 13));
      }
   }

   void key(Graphics2D g, float x, float y, float w, Glyph mark, String text, Runnable action) {
      g.setColor(Ui.BUTTON);
      g.fill(Ui.round(x, y, w, 44, 11));
      if (mark != null) {
         mark.draw(g, x + w * 0.5F, y + 22, 22.0F, Ui.LABEL);
      } else {
         Ui.center(g, this.os.fonts.semibold(17.0F), Ui.LABEL, text, x + w * 0.5F, y + 28);
      }

      this.touch.tap(x, y, w, 44, action);
   }

   /** @param own the player's own ones, where more can be put, or null */
   float swatches(Graphics2D g, float y, List<Integer> all, List<Integer> own) {
      int across = 10;
      float cw = (this.w - 42.0F - (across - 1) * 7.0F) / across;
      int n = all.size() + (own != null ? 1 : 0);
      for (int i = 0; i < n; i++) {
         float x = 21 + i % across * (cw + 7.0F);
         float sy = y + i / across * (cw + 7.0F);
         if (i == all.size()) {
            g.setColor(Ui.BUTTON);
            g.fill(Ui.round(x, sy, cw, cw, 10));
            Icons.PLUS.draw(g, x + cw * 0.5F, sy + cw * 0.5F, 18.0F, Ui.LABEL);
            this.touch.tap(x, sy, cw, cw, () -> {
               if (own.size() < 60 && !own.contains(this.e.kept.color)) {
                  own.add(this.e.kept.color);
                  this.e.kept.save();
               }
            });
            continue;
         }

         int c = all.get(i);
         boolean on = c == this.e.kept.color;
         this.swatch(g, x, sy, cw, cw, c, on);
         this.touch.tap(x, sy, cw, cw, () -> {
            if (own != null && on) {
               this.os.undo("Color removed", () -> own.add(c));
               own.remove((Integer)c);
            } else {
               this.e.color(c);
            }
         });
      }

      return y + (n + across - 1) / across * (cw + 7.0F) + 4.0F;
   }

   // ------------------------------------------------------------ layers

   /** @param mask white is seen, black is hidden */
   BufferedImage thumb(Layer l, boolean mask) {
      if (l.thumb == null || l.thumbRev != l.rev) {
         float k = 50.0F / Math.max(l.w, l.h);
         int tw = Math.max(1, Math.round(l.w * k));
         int th = Math.max(1, Math.round(l.h * k));
         BufferedImage img = new BufferedImage(tw, th, BufferedImage.TYPE_INT_RGB);
         for (int y = 0; y < th; y++) {
            for (int x = 0; x < tw; x++) {
               // The strongest of a few places, or thin lines would not be seen.
               int best = 0;
               for (int i = 0; i < 16; i++) {
                  int c = l.at(Math.min(l.w - 1, (int)((x + (i % 4 + 0.5F) / 4.0F) / k)), Math.min(l.h - 1, (int)((y + (i / 4 + 0.5F) / 4.0F) / k)));
                  best = c >>> 24 > best >>> 24 ? c : best;
               }

               if (mask) {
                  img.setRGB(x, y, (255 - (best >>> 24)) * 0x10101);
                  continue;
               }

               int q = (x / 5 + y / 5) % 2 == 0 ? 0xFFFFFFFF : 0xFFDFE1E8;
               img.setRGB(x, y, Blend.one(q, best, Blend.Mode.NORMAL, false));
            }
         }

         l.thumb = img;
         l.thumbRev = l.rev;
      }

      return l.thumb;
   }

   void flag(Graphics2D g, float x, float y, float w, String name, boolean on, Runnable action) {
      g.setColor(on ? Ui.alpha(Editor.ACCENT, 46) : Ui.BUTTON);
      g.fill(Ui.round(x, y, w, 40, 11));
      String t = Lang.t(name);
      Ui.center(g, Ui.smaller(g, this.os.fonts.semibold(15.0F), t, w - 8), on ? Editor.ACCENT : Ui.LABEL, t, x + w * 0.5F, y + 26);
      this.touch.tap(x, y, w, 40, action);
   }

   private float modes(Graphics2D g, float y) {
      Blend.Mode[] all = Blend.Mode.values();
      String[] names = new String[all.length];
      for (int i = 0; i < all.length; i++) {
         names[i] = all[i].title;
      }

      return this.pills(g, y, names, this.e.sheet.layer().look.mode.ordinal(), i -> {
         this.e.sheet.as("How It Mixes").change(() -> this.e.sheet.layer().look.mode = all[i]);
         this.e.stepped();
      });
   }

   // ------------------------------------------------------------ rulers and mirrors

   private float guides(Graphics2D g, float y) {
      Guide u = this.e.guide;
      y = this.caption(g, "Ruler", y);
      String[] names = new String[Guide.Ruler.values().length];
      for (int i = 0; i < names.length; i++) {
         names[i] = Guide.Ruler.values()[i].title;
      }

      y = this.pills(g, y, names, u.ruler.ordinal(), i -> u.ruler = Guide.Ruler.values()[i]);
      if (u.ruler == Guide.Ruler.PARALLEL) {
         y = this.knob(g, y, "Angle", -90.0F, 90.0F, false, () -> u.angle, v -> u.angle = Math.round(v), () -> Math.round(u.angle) + "°");
      }

      y = this.caption(g, "Mirror", y + 4);
      names = new String[Guide.Mirror.values().length];
      for (int i = 0; i < names.length; i++) {
         names[i] = Guide.Mirror.values()[i].title;
      }

      y = this.pills(g, y, names, u.mirror.ordinal(), i -> u.mirror = Guide.Mirror.values()[i]);
      if (u.mirror == Guide.Mirror.TURNED || u.mirror == Guide.Mirror.KALEIDO) {
         y = this.knob(g, y, "Parts", 2.0F, 20.0F, false, () -> (float)u.parts, v -> u.parts = Math.round(v), () -> Integer.toString(u.parts));
      }

      y = this.line(g, y + 4, Marks.MOVE, "Move the Middle", null, false, () -> {
         this.close();
         this.e.moveMiddle();
      });
      return this.line(g, y, Marks.UNDO, "Back to the Middle", null, false, () -> {
         u.mx = 0.5F;
         u.my = 0.5F;
      });
   }

   // ------------------------------------------------------------ filters

   private void filterGroups(Graphics2D g) {
      Filter.Group[] all = Filter.Group.values();
      String[] names = new String[all.length];
      for (int i = 0; i < all.length; i++) {
         names[i] = all[i].title;
      }

      this.row(g, names, this.filters.ordinal(), i -> this.filters = all[i]);
   }

   private float filters(Graphics2D g, float y) {
      for (Filter f : Filter.ALL) {
         if (f.group == this.filters) {
            y = this.line(g, y, Marks.FILTERS, f.name, null, false, () -> this.begin(f));
         }
      }

      return y;
   }

   private void tone(Adjust a) {
      this.toned.look.adjust = a;
      this.e.sheet.redraw();
   }

   /** The settings of a layer that changes colors. */
   void tone(Layer l) {
      Adjust a = l.look.adjust;
      Filter f = a == null ? null : a.filter();
      if (f == null) {
         return;
      }

      this.show(Kind.FILTER);
      this.filter = f;
      this.toned = l;
      this.tonedWas = a;
      this.knobs = a.knobs.clone();
      this.ending = false;
      if (f.curves()) {
         // Only the finished line is kept: a few points on it stand for it.
         for (int i = 0; i < 4; i++) {
            float[] at = new float[10];
            for (int k = 0; k < 5; k++) {
               int v = Math.min(255, k * 64);
               at[k * 2] = v / 255.0F;
               at[k * 2 + 1] = this.knobs[i * 256 + v] / 255.0F;
            }

            this.curves[i].set(at);
         }

         this.curve = 0;
         this.point = -1;
         this.pulling = false;
         this.often = null;
      }
   }

   private void begin(Filter f) {
      this.show(Kind.FILTER);
      this.toned = null;
      this.filter = f;
      this.knobs = f.first();
      this.filtered = this.e.sheet.now();
      this.result = null;
      this.fresh = null;
      this.failed = false;
      this.ending = false;
      if (f.curves()) {
         for (Curve c : this.curves) {
            c.straight();
         }

         this.curve = 0;
         this.point = -1;
         this.pulling = false;
         this.count(this.filtered.px());
      }

      this.asked++;
      this.ask();
   }

   /** One after the other: while one is being made, the next waits with the newest settings. */
   private void ask() {
      if (this.toned != null) {
         this.shown = this.asked;
         this.tone(new Adjust(this.filter, this.knobs, this.tonedWas.color));
         return;
      }

      if (this.working || this.filter == null || this.shown == this.asked) {
         return;
      }

      this.working = true;
      int of = this.asked;
      Filter f = this.filter;
      Layer l = this.filtered;
      float[] k = this.knobs.clone();
      int color = this.e.kept.color;
      byte[] chosen = this.e.sheet.chosen;
      int[] px = l.px();
      Aside.later(() -> {
         try {
            this.fresh = f.on(px, l.w, l.h, k, color, chosen);
         } catch (RuntimeException | OutOfMemoryError x) {
            Book.LOGGER.warn("OSS Phone: {} did not work", f.name, x);
            this.failed = true;
         }

         this.freshOf = of;
         this.e.around.soon(() -> {
            this.working = false;
            this.ask();
         });
         return null;
      });
   }

   /** What was made in the background is shown. */
   void take() {
      int[] px = this.fresh;
      if (this.filter == null || this.toned != null) {
         this.fresh = null;
         return;
      }

      if (this.failed) {
         this.failed = false;
         this.os.undo("This did not work", null);
         this.back();
      } else if (px != null) {
         this.fresh = null;
         this.result = px;
         this.shown = this.freshOf;
         if (!this.comparing) {
            this.e.sheet.attempt(this.filtered, px);
         }

         if (this.ending && this.shown == this.asked) {
            this.put();
         }
      }
   }

   private void apply() {
      if (this.toned != null) {
         Layer l = this.toned;
         Adjust a = l.look.adjust;
         l.look.adjust = this.tonedWas;
         this.toned = null;
         this.filter = null;
         if (a != this.tonedWas) {
            this.e.sheet.as(a.filter).change(() -> l.look.adjust = a);
            this.e.stepped();
         }

         this.close();
         return;
      }

      this.ending = true;
      if (this.result != null && this.shown == this.asked) {
         this.put();
      }
   }

   private void put() {
      Sheet s = this.e.sheet;
      Tiles t = new Tiles(this.filtered);
      t.all();
      System.arraycopy(this.result, 0, this.filtered.px(), 0, this.result.length);
      s.attempt(null, null);
      s.as(this.filter.name).done(t);
      this.filter = null;
      this.result = null;
      this.e.stepped();
      this.close();
   }

   private void dropFilter() {
      if (this.toned != null) {
         this.tone(this.tonedWas);
         this.toned = null;
         this.filter = null;
         this.comparing = false;
      } else if (this.filter != null) {
         this.filter = null;
         this.result = null;
         this.comparing = false;
         this.e.sheet.attempt(null, null);
      }
   }

   private void count(int[] px) {
      this.often = null;
      Aside.later(() -> {
         int[] n = new int[1024];
         int step = Math.max(1, px.length / 400_000);
         for (int i = 0; i < px.length; i += step) {
            int c = px[i];
            if (c >>> 24 > 8) {
               c = Blend.plain(c);
               n[Math.round(Blend.light(c >> 16 & 255, c >> 8 & 255, c & 255)) & 255]++;
               n[256 + (c >> 16 & 255)]++;
               n[512 + (c >> 8 & 255)]++;
               n[768 + (c & 255)]++;
            }
         }

         float[] out = new float[1024];
         for (int k = 0; k < 1024; k += 256) {
            int[] sorted = java.util.Arrays.copyOfRange(n, k, k + 256);
            java.util.Arrays.sort(sorted);
            // One plain area must not press all the others flat.
            float most = Math.max(1.0F, sorted[250]);
            for (int i = 0; i < 256; i++) {
               out[k + i] = (float)Math.sqrt(Math.min(1.0F, n[k + i] / most));
            }
         }

         this.often = out;
         this.e.around.soon(() -> this.changes++);
         return null;
      });
   }

   private void bent() {
      for (int i = 0; i < 4; i++) {
         this.curves[i].table(this.knobs, i * 256);
      }

      this.asked++;
      this.ask();
   }

   private void bend(float... xy) {
      this.curves[this.curve].set(xy);
      this.point = -1;
      this.bent();
   }

   private float curves(Graphics2D g, float y) {
      String[] names = {"All", "Red", "Green", "Blue"};
      y = this.pills(g, y, names, this.curve, i -> {
         this.curve = i;
         this.point = -1;
      });
      float x = 30.0F;
      float cw = this.w - 60.0F;
      float ch = 226.0F;
      float top = y + 4.0F;
      Curve c = this.curves[this.curve];
      g.setColor(Ui.RAISED);
      g.fill(Ui.round(x - 9, top - 8, cw + 18, ch + 16, 12));
      float[] many = this.often;
      if (many != null) {
         java.awt.geom.Path2D.Float p = new java.awt.geom.Path2D.Float();
         p.moveTo(x, top + ch);
         for (int i = 0; i < 256; i++) {
            p.lineTo(x + cw * i / 255.0F, top + ch - many[this.curve * 256 + i] * ch * 0.8F);
         }

         p.lineTo(x + cw, top + ch);
         p.closePath();
         g.setColor(Ui.alpha(CURVE_INKS[this.curve], 34));
         g.fill(p);
      }

      g.setStroke(new BasicStroke(1.0F));
      g.setColor(Ui.alpha(Ui.LABEL, 30));
      for (int i = 0; i <= 4; i++) {
         g.draw(new java.awt.geom.Line2D.Float(x + cw * i / 4.0F, top, x + cw * i / 4.0F, top + ch));
         g.draw(new java.awt.geom.Line2D.Float(x, top + ch * i / 4.0F, x + cw, top + ch * i / 4.0F));
      }

      g.draw(new java.awt.geom.Line2D.Float(x, top + ch, x + cw, top));
      java.awt.geom.Path2D.Float line = new java.awt.geom.Path2D.Float();
      for (int i = 0; i < 256; i++) {
         float ly = top + ch - this.knobs[this.curve * 256 + i] / 255.0F * ch;
         if (i == 0) {
            line.moveTo(x, ly);
         } else {
            line.lineTo(x + cw * i / 255.0F, ly);
         }
      }

      g.setStroke(new BasicStroke(3.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.setColor(CURVE_INKS[this.curve]);
      g.draw(line);
      for (int i = 0; i < c.points.size(); i++) {
         float[] p = c.points.get(i);
         float px = x + cw * p[0];
         float py = top + ch - ch * p[1];
         g.setColor(i == this.point ? Editor.ACCENT : CURVE_INKS[this.curve]);
         g.fill(new java.awt.geom.Ellipse2D.Float(px - 8, py - 8, 16, 16));
         g.setColor(Color.WHITE);
         g.fill(new java.awt.geom.Ellipse2D.Float(px - 4.5F, py - 4.5F, 9, 9));
      }

      // The finger may be a little beside the picture of it.
      this.touch.grab(x - 12, top - 12, cw + 24, ch + 24, 12, (fx, fy) -> {
         float vx = Math.max(0.0F, Math.min(1.0F, fx));
         float vy = 1.0F - Math.max(0.0F, Math.min(1.0F, (fy * (ch + 24) - 12) / ch));
         if (!this.pulling) {
            this.pulling = true;
            this.point = c.take(vx, vy, 0.07F);
         }

         if (this.point >= 0) {
            c.move(this.point, vx, vy);
            this.bent();
         }
      }, () -> this.pulling = false);
      y = top + ch + 18.0F;
      String[] does = {"Delete Point", "Start Over", "More Contrast", "Less Contrast", "Lighter", "Darker", "Faded"};
      return this.pills(g, y, does, -1, i -> {
         switch (i) {
            case 0 -> {
               if (c.canRemove(this.point)) {
                  c.points.remove(this.point);
                  this.point = -1;
                  this.bent();
               } else {
                  this.os.undo("Touch a point first", null);
               }
            }
            case 1 -> this.bend(0, 0, 1, 1);
            case 2 -> this.bend(0, 0, 0.25F, 0.17F, 0.75F, 0.83F, 1, 1);
            case 3 -> this.bend(0, 0.06F, 0.25F, 0.31F, 0.75F, 0.69F, 1, 0.94F);
            case 4 -> this.bend(0, 0, 0.5F, 0.62F, 1, 1);
            case 5 -> this.bend(0, 0, 0.5F, 0.38F, 1, 1);
            default -> this.bend(0, 0.16F, 0.3F, 0.34F, 0.75F, 0.77F, 1, 0.93F);
         }
      });
   }

   private float filter(Graphics2D g, float y) {
      if (this.filter.curves()) {
         y = this.curves(g, y);
      }

      for (int i = 0; i < this.filter.knobs.size(); i++) {
         Filter.Knob k = this.filter.knobs.get(i);
         int n = i;
         y = this.knob(g, y, k.name(), k.least(), k.most(), false, () -> this.knobs[n], v -> {
            float to = k.most() - k.least() <= 5.0F ? Math.round(v * 20.0F) / 20.0F : Math.round(v);
            if (to != this.knobs[n]) {
               this.knobs[n] = to;
               this.asked++;
               this.ask();
            }
         }, () -> this.knobs[n] % 1.0F == 0.0F ? Integer.toString(Math.round(this.knobs[n])) : Float.toString(this.knobs[n]));
      }

      Ui.center(g, this.os.fonts.regular(15.0F), Ui.SECONDARY, this.shown != this.asked ? "Working…" : "Hold the picture to see how it was", this.w * 0.5F, y + 20);
      return y + 28.0F;
   }

   // ------------------------------------------------------------ photos

   void photos(String title, Consumer<BufferedImage> then) {
      this.photoTitle = title;
      this.photo = then;
      this.files = PhotoRoll.all();
      this.show(Kind.PHOTOS);
   }

   private void chosen(Path p, Consumer<BufferedImage> then) {
      this.close();
      Aside.later(() -> {
         BufferedImage img = read(p, 2000);
         this.e.around.soon(() -> then.accept(img));
         return null;
      });
   }

   /** Not larger than it has to be; null if it is no picture. */
   static BufferedImage read(Path p, int most) {
      try {
         dev.ossphone.comms.Pictures.Picture known = dev.ossphone.comms.Pictures.read(Files.readAllBytes(p));
         BufferedImage img = known != null ? known.image() : javax.imageio.ImageIO.read(p.toFile());
         return img == null || Math.max(img.getWidth(), img.getHeight()) <= most ? img : dev.ossphone.comms.Pictures.fit(img, most);
      } catch (java.io.IOException | RuntimeException | OutOfMemoryError e) {
         Book.LOGGER.warn("OSS Phone: could not open a picture", e);
         return null;
      }
   }

   private float photos(Graphics2D g, float y) {
      y = this.line(g, y, Icons.FOLDER, "From the Computer", null, false, () -> {
         Consumer<BufferedImage> then = this.photo;
         PhotoRoll.bring(added -> this.e.around.soon(() -> {
            if (!added.isEmpty()) {
               this.chosen(added.get(0), then);
            }
         }));
      });
      if (this.files.isEmpty()) {
         Ui.center(g, this.os.fonts.regular(18.0F), Ui.SECONDARY, "No photos yet", this.w * 0.5F, y + 60);
         return y + 90.0F;
      }

      float cw = (this.w - 42.0F - 12.0F) / 3.0F;
      for (int i = 0; i < this.files.size(); i++) {
         Path p = this.files.get(i);
         float x = 21 + i % 3 * (cw + 6);
         float ty = y + i / 3 * (cw + 6);
         if (ty + cw > 0 && ty < this.h) {
            BufferedImage img = this.thumbs.get(p);
            if (img != null) {
               g.drawImage(img, Math.round(x), Math.round(ty), Math.round(cw), Math.round(cw), null);
            } else {
               g.setColor(Ui.BLANK);
               g.fill(new Rectangle2D.Float(x, ty, cw, cw));
               if (this.wanted.add(p)) {
                  Aside.later(() -> {
                     BufferedImage big = read(p, 900);
                     BufferedImage small = new BufferedImage(160, 160, BufferedImage.TYPE_INT_RGB);
                     if (big != null) {
                        int side = Math.min(big.getWidth(), big.getHeight());
                        int ox = (big.getWidth() - side) / 2;
                        int oy = (big.getHeight() - side) / 2;
                        Graphics2D q = small.createGraphics();
                        q.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                        q.drawImage(big, 0, 0, 160, 160, ox, oy, ox + side, oy + side, null);
                        q.dispose();
                     }

                     this.e.around.soon(() -> this.thumbs.put(p, small));
                     return null;
                  });
               }
            }

            this.touch.tap(x, ty, cw, cw, () -> this.chosen(p, this.photo));
         }
      }

      return y + (this.files.size() + 2) / 3 * (cw + 6);
   }

   // ------------------------------------------------------------ out into the phone

   /** As a file of its own kind: see-through only as PNG can be. */
   private static BufferedImage plain(BufferedImage in, boolean clear) {
      BufferedImage out = new BufferedImage(in.getWidth(), in.getHeight(), clear ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
      Graphics2D g = out.createGraphics();
      if (!clear) {
         g.setColor(Color.WHITE);
         g.fillRect(0, 0, out.getWidth(), out.getHeight());
      }

      g.drawImage(in, 0, 0, null);
      g.dispose();
      return out;
   }

   /** A small picture is saved larger, or it would only be a dot; its pixels stay square. */
   private static BufferedImage large(BufferedImage in) {
      int k = Math.max(1, 512 / Math.max(in.getWidth(), in.getHeight()));
      if (k == 1) {
         return in;
      }

      BufferedImage out = Layer.picture(in.getWidth() * k, in.getHeight() * k);
      Graphics2D g = out.createGraphics();
      g.drawImage(in, 0, 0, out.getWidth(), out.getHeight(), null);
      g.dispose();
      return out;
   }

   private void file(boolean clear, Consumer<Path> then) {
      this.e.endAll();
      BufferedImage all = this.e.sheet.whole(clear);
      boolean through = clear || this.e.sheet.paper == 0;
      Aside.later(() -> {
         Path p = null;
         try {
            p = PhotoRoll.fresh("ossphone_", ".png");
            if (!javax.imageio.ImageIO.write(plain(large(all), through), "png", p.toFile())) {
               throw new java.io.IOException("no PNG");
            }
         } catch (java.io.IOException | RuntimeException | OutOfMemoryError x) {
            Book.LOGGER.warn("OSS Phone: could not save the picture", x);
            try {
               if (p != null) {
                  Files.deleteIfExists(p);
               }
            } catch (java.io.IOException y) {
               Book.LOGGER.warn("OSS Phone: an empty picture stays", y);
            }

            p = null;
         }

         Path done = p;
         this.e.around.soon(() -> {
            if (done == null) {
               this.os.undo("Could not save the picture", null);
            } else {
               then.accept(done);
            }
         });
         return null;
      });
   }

   private void sticker() {
      this.e.endAll();
      BufferedImage all = this.e.sheet.whole(true);
      Aside.later(() -> {
         boolean ok = false;
         try {
            Layer l = new Layer(all.getWidth(), all.getHeight(), "");
            System.arraycopy(Layer.pixels(all), 0, l.px(), 0, l.w * l.h);
            int[] b = l.bounds();
            if (b != null) {
               Path p = Files.createTempFile("ossphone", ".png");
               try {
                  javax.imageio.ImageIO.write(plain(large(all.getSubimage(b[0], b[1], b[2] - b[0], b[3] - b[1])), true), "png", p.toFile());
                  ok = MyPictures.add(p) != null;
               } finally {
                  Files.deleteIfExists(p);
               }
            }
         } catch (java.io.IOException | RuntimeException | OutOfMemoryError x) {
            Book.LOGGER.warn("OSS Phone: could not make a sticker", x);
         }

         boolean done = ok;
         this.e.around.soon(() -> this.os.undo(done ? "Now among your case stickers" : "Nothing to make a sticker of", null));
         return null;
      });
   }

   private float more(Graphics2D g, float y) {
      y = this.line(g, y, Icons.PHOTO, "Save to Photos", null, false, () -> {
         this.close();
         this.file(false, p -> this.os.undo("Saved to Photos", null));
      });
      y = this.line(g, y, Marks.EYE_OFF, "Save Without the Paper", null, false, () -> {
         this.close();
         this.file(true, p -> this.os.undo("Saved to Photos", null));
      });
      y = this.line(g, y, Icons.BUBBLE, "Send to a Friend", null, false, () -> {
         this.close();
         this.file(false, this.e.around::send);
      });
      y = this.line(g, y, Icons.SHARE, "Share Nearby", null, false, () -> {
         this.close();
         this.file(false, p -> AirApp.share(this.os, AirItem.photo(p)));
      });
      y = this.line(g, y, Marks.STICKER, "Make a Case Sticker", null, false, () -> {
         this.close();
         this.sticker();
      });
      y = this.line(g, y, Icons.PALETTE, "Use as Wallpaper", null, false, () -> {
         this.close();
         this.e.endAll();
         this.e.around.wallpaper(this.e.sheet.whole(false));
      });
      y = this.line(g, y, Icons.PLAY, "See How It Was Made", null, false, () -> {
         this.close();
         this.e.endAll();
         this.e.around.play();
      });
      y = this.line(g, y, Icons.TACK, this.e.beside == null ? "A Picture to Look At" : "Take the Picture Away", null, false, () -> {
         if (this.e.beside == null) {
            this.photos("A Picture to Look At", img -> this.e.beside = img);
         } else {
            this.e.beside = null;
         }
      });
      y = this.line(g, y, Marks.CROP, "Size of the Picture", this.e.sheet.w + " × " + this.e.sheet.h, false, () -> this.show(Kind.SIZE));
      y = this.line(g, y, Marks.ROTATE, "Turn to the Right", null, false, () -> this.turned(0));
      y = this.line(g, y, Icons.FLIP, "Swap Left and Right", null, false, () -> this.turned(1));
      y = this.line(g, y, Marks.MIRROR, "Swap Top and Bottom", null, false, () -> this.turned(2));
      y = this.line(g, y, Icons.COMPOSE, "Name", this.e.entry.name, false, () -> this.os.ask("Drawing", "Name", this.e.entry.name, s -> {
         if (!s.isBlank()) {
            this.e.entry.name = s.strip();
            this.e.sheet.rev++;
         }
      }));
      y = this.line(g, y, Marks.KEYS, "Keys and Mouse", null, false, () -> this.show(Kind.KEYS));
      if (this.e.full) {
         return this.line(g, y, Marks.SMALL, "Back to the Phone", null, false, () -> this.e.full(false));
      }

      y = this.line(g, y, Marks.LARGE, "Full Screen", null, false, () -> this.e.full(true));
      return this.line(g, y, Icons.ROCKET, this.e.wide ? "Turn the Phone Upright" : "Turn the Phone Sideways", null, false, () -> {
         this.close();
         this.os.setLandscape(!this.e.wide);
      });
   }

   private void turned(int how) {
      Sheet s = this.e.sheet;
      AffineTransform t = how == 0 ? new AffineTransform(0, 1, -1, 0, s.h, 0) : how == 1 ? new AffineTransform(-1, 0, 0, 1, s.w, 0) : new AffineTransform(1, 0, 0, -1, 0, s.h);
      this.e.remake(how == 0 ? s.h : s.w, how == 0 ? s.w : s.h, false, t);
   }

   private float size(Graphics2D g, float y) {
      Sheet s = this.e.sheet;
      y = this.pills(g, y, new String[]{"Only the Paper", "Scale the Drawing"}, this.stretch ? 1 : 0, i -> this.stretch = i == 1);
      y = this.line(g, y, Marks.SWAP, "Width", Integer.toString(this.nw), false, () -> this.number("Width", this.nw, v -> {
         this.nh = this.stretch ? Math.max(8, Math.round((float)v * s.h / s.w)) : this.nh;
         this.nw = v;
      }));
      y = this.line(g, y, Marks.SWAP, "Height", Integer.toString(this.nh), false, () -> this.number("Height", this.nh, v -> {
         this.nw = this.stretch ? Math.max(8, Math.round((float)v * s.w / s.h)) : this.nw;
         this.nh = v;
      }));
      boolean ok = fits(this.nw, this.nh);
      Ui.center(g, this.os.fonts.regular(15.5F), ok ? Ui.SECONDARY : Ui.RED, ok ? Lang.f("Up to {} layers", Sheet.most(this.nw, this.nh)) : Lang.t("Too large for the phone"), this.w * 0.5F, y + 20);
      y += 32.0F;
      return this.line(g, y, Icons.CHECK, "Change It", null, false, () -> {
         if (!ok || this.nw == s.w && this.nh == s.h) {
            return;
         }

         if (Sheet.most(this.nw, this.nh) < s.layers.size()) {
            this.os.undo("Too many layers for this size", null);
            return;
         }

         AffineTransform t = this.stretch ? AffineTransform.getScaleInstance((double)this.nw / s.w, (double)this.nh / s.h) : AffineTransform.getTranslateInstance(Math.floorDiv(this.nw - s.w, 2), Math.floorDiv(this.nh - s.h, 2));
         boolean smooth = this.stretch && Math.max(s.w, s.h) > 128;
         int w = this.nw;
         int h = this.nh;
         this.close();
         this.e.remake(w, h, smooth, t);
      });
   }

   static boolean fits(int w, int h) {
      return w >= 8 && h >= 8 && w <= Sheet.MOST_SIDE && h <= Sheet.MOST_SIDE && (long)w * h <= Sheet.MOST_PIXELS;
   }

   private void number(String title, int now, java.util.function.IntConsumer then) {
      number(this.os, title, now, v -> {
         then.accept(v);
         this.changes++;
      });
   }

   static void number(PhoneOS os, String title, int now, java.util.function.IntConsumer then) {
      os.ask(title, "8 to 2400", Integer.toString(now), t -> {
         String s = t.strip();
         if (s.matches("\\d{1,5}")) {
            then.accept(Math.max(8, Math.min(Sheet.MOST_SIDE, Integer.parseInt(s))));
         }
      });
   }
}
