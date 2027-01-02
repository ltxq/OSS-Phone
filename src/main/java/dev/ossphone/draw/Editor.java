package dev.ossphone.draw;

import dev.ossphone.os.Icons;
import dev.ossphone.os.Icons.Glyph;
import dev.ossphone.os.Keys;
import dev.ossphone.os.Lang;
import dev.ossphone.os.Menu;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** One drawing on the table: the picture, the tools around it, and what a finger does with them. */
final class Editor {
   enum Tool {
      BRUSH("Brush", Marks.BRUSH), ERASER("Eraser", Marks.ERASER), SHAPE("Shapes", Marks.SHAPES), PEN("Curve Pen", Marks.CURVE), FILL("Fill", Marks.FILL), GRADIENT("Gradient", Marks.GRADIENT), PICK("Pick Color", Marks.PICK),
      SELECT("Select", Marks.SELECT), MOVE("Move", Marks.MOVE), TEXT("Text", Marks.TEXT), HAND("Hand", Icons.HAND);

      final String title;
      final Glyph mark;

      Tool(String title, Glyph mark) {
         this.title = title;
         this.mark = mark;
      }

      /** The shortcut that takes it. */
      Shortcuts.Act key() {
         return Shortcuts.Act.valueOf(this.name());
      }
   }

   /** What the app does around a drawing. */
   interface Around {
      void leave();

      /** A file for a friend that is chosen now. */
      void send(java.nio.file.Path file);

      void wallpaper(BufferedImage img);

      void play();

      /** Soon, with the next picture of the screen: for what was made in the background. */
      void soon(Runnable what);
   }

   /** One of the two sliders under the picture. */
   record Knob(String name, float least, float most, boolean fine, Supplier<Float> get, Consumer<Float> set, Supplier<String> says) {
   }

   record Chip(String name, Glyph mark, boolean on, Runnable action) {
   }

   static final Color ACCENT = new Color(0xFF, 0x5C, 0x7A);
   private static final Color TABLE = Ui.shade(0xFFC9CCD4, 0xFF26282E);
   static final Color BARS = Ui.shade(0xFFF6F6F9, 0xFF15161A);

   final PhoneOS os;
   final Book book;
   final Kept kept;
   final Book.Entry entry;
   final Book.Film film;
   final Sheet sheet;
   final Panels panels;
   final Touch touch = new Touch();
   final Guide guide = new Guide();
   final Around around;
   int changes;
   Tool tool = Tool.BRUSH;
   private Tool before = Tool.BRUSH;
   Brush brush;
   Brush eraser;

   // How the tools are set.
   Figure figure = Figure.BOX;
   boolean filled;
   boolean even;
   Tone tone = Tone.FULL;
   float toneSize = 14.0F;
   int like = 12;
   int gap;
   int more = 1;
   boolean allLayers = true;
   /** 0 one area, 1 that color everywhere, 2 what is drawn around. */
   int fillBy;
   int ramp;
   boolean toClear;
   final Chooser chooser = new Chooser(this);
   final CurvePen pen = new CurvePen(this);
   final Ring ring = new Ring(this);
   boolean distort;
   boolean free;

   // The view: which place of the picture is in the middle, how large it is, how it is turned.
   private float vx;
   private float vy;
   private float vw;
   private float vh;
   private double midX;
   private double midY;
   double zoom = 1.0;
   double turn;
   boolean mirrored;
   /** How it was laid out last: 0 upright, 1 sideways, 2 in the whole window. */
   private int laid = -1;
   boolean wide;
   /** It fills the window of the game in place of the phone. */
   boolean full;
   /** That was because the phone was held close to the eyes. */
   private boolean byNear;
   final Studio studio;
   private float fw = 1600.0F;
   private float fh = 900.0F;
   /** How many pixels of the screen one of ours is. */
   float scale = 1.0F;
   /** What lies over the picture and is touched in its place. */
   private final List<Rectangle2D.Float> lids = new ArrayList<>();

   // What the finger does now.
   private Stroke stroke;
   private Stroke shaped;
   private Tiles poured;
   private final List<float[]> trail = new ArrayList<>();
   private float[] start;
   private float[] end;
   private boolean panning;
   private boolean space;
   private boolean adds;
   private boolean takesAway;
   private int wheeling = -1;
   private boolean middle;
   /** What is pulled turns the picture: as long as this is on, or the key is held. */
   private boolean spin;
   private boolean twist;
   private boolean turning;
   private double turned;
   /** The pen's other end is used. */
   private boolean rubbed;
   private Touch.Grab grab;
   private float lastX;
   private float lastY;
   private float mouseX = -1000.0F;
   private float mouseY = -1000.0F;
   private float chipsAt;
   private float chipsMost;
   private final Rectangle2D.Float chipsIn = new Rectangle2D.Float();
   private boolean chipDrag;
   private boolean chipMoved;

   /** Where the clone brush takes from: a place on the picture, and how far that is from the brush once it was used. */
   private float[] source;
   private float[] away;
   private boolean sourcing;

   Floating floating;
   private int handle = -1;
   private float[][] heldAt;
   private float[][] heldNet;
   private float[] heldFrom;
   private boolean moved;

   // Text that can still be changed.
   String words;
   int face;
   boolean thick;
   int rim;

   BufferedImage beside;
   private float besideX = 16.0F;
   private float besideY = 132.0F;
   private float besideW = 170.0F;
   private int besideHeld;

   private BufferedImage shade;
   private int shadeRev = -1;
   private volatile int savedRev;
   private long savedAt = System.nanoTime();
   private volatile boolean saving;
   private volatile int savesDone;
   private long wrongAt;

   Editor(PhoneOS os, Book book, Kept kept, Book.Entry entry, Sheet sheet, Book.Film film, Around around) {
      this.os = os;
      this.book = book;
      this.kept = kept;
      this.entry = entry;
      this.sheet = sheet;
      this.film = film;
      this.around = around;
      this.brush = kept.brush(kept.brush);
      this.eraser = kept.brush(kept.eraser);
      this.panels = new Panels(this);
      this.studio = new Studio(this);
      this.savedRev = sheet.rev;
      if (film.frames.isEmpty()) {
         film.step(sheet);
      }
   }

   void bump() {
      this.changes++;
   }

   void open(Panels.Kind k) {
      this.panels.show(k);
   }

   boolean adds() {
      return this.adds;
   }

   boolean takesAway() {
      return this.takesAway;
   }

   void lid(float x, float y, float w, float h) {
      if (!this.touch.quiet) {
         this.lids.add(new Rectangle2D.Float(x, y, w, h));
      }
   }

   private void say(String what) {
      this.os.undo(what, null);
   }

   // ------------------------------------------------------------ keeping it

   /** @param now also if it was written only a moment ago */
   void save(boolean now) {
      if (this.saving || this.savedRev == this.sheet.rev || this.busy() || !now && System.nanoTime() - this.savedAt < 45_000_000_000L) {
         return;
      }

      this.saving = true;
      int rev = this.sheet.rev;
      this.savedAt = System.nanoTime();
      this.book.save(this.entry, this.sheet, this.film, ok -> {
         this.savedRev = ok ? rev : this.savedRev;
         this.saving = false;
         this.savesDone++;
      });
   }

   /** Everything that is half done is finished, and it is written. */
   void finish() {
      this.endAll();
      this.panels.leave();
      this.kept.save();
      this.save(true);
   }

   private boolean busy() {
      return this.stroke != null || this.shaped != null || this.poured != null || this.chooser.busy() || this.panels.trying();
   }

   /** Something changed the picture: a step that can be taken back. */
   void stepped() {
      this.film.step(this.sheet);
      this.bump();
   }

   // ------------------------------------------------------------ the view

   private AffineTransform view() {
      AffineTransform t = AffineTransform.getTranslateInstance(this.vx + this.vw * 0.5, this.vy + this.vh * 0.5);
      t.rotate(this.turn);
      t.scale(this.mirrored ? -this.zoom : this.zoom, this.zoom);
      t.translate(-this.midX, -this.midY);
      return t;
   }

   float[] toPicture(float x, float y) {
      double dx = x - this.vx - this.vw * 0.5;
      double dy = y - this.vy - this.vh * 0.5;
      double c = Math.cos(-this.turn);
      double s = Math.sin(-this.turn);
      double px = (dx * c - dy * s) / this.zoom;
      double py = (dx * s + dy * c) / this.zoom;
      return new float[]{(float)((this.mirrored ? -px : px) + this.midX), (float)(py + this.midY)};
   }

   float[] toScreen(float x, float y) {
      float[] p = {x, y};
      this.view().transform(p, 0, p, 0, 1);
      return p;
   }

   void fit() {
      this.turn = 0.0;
      this.midX = this.sheet.w * 0.5;
      this.midY = this.sheet.h * 0.5;
      this.zoom = Math.min((this.vw - 20.0F) / this.sheet.w, (this.vh - 20.0F) / this.sheet.h);
      this.bump();
   }

   void zoomTo(double z, float x, float y) {
      float[] p = this.toPicture(x, y);
      this.zoom = Math.max(0.05, Math.min(64.0, z));
      float[] q = this.toPicture(x, y);
      this.midX += p[0] - q[0];
      this.midY += p[1] - q[1];
      this.keepNear();
      this.bump();
   }

   void turnTo(double a) {
      this.turn = a;
      this.bump();
   }

   private void keepNear() {
      this.midX = Math.max(0.0, Math.min(this.sheet.w, this.midX));
      this.midY = Math.max(0.0, Math.min(this.sheet.h, this.midY));
   }

   private boolean onTable(float x, float y) {
      return x >= this.vx && x < this.vx + this.vw && y >= this.vy && y < this.vy + this.vh;
   }

   Rectangle2D.Float table() {
      return new Rectangle2D.Float(this.vx, this.vy, this.vw, this.vh);
   }

   void zoomBy(double k) {
      this.zoomTo(this.zoom * k, this.vx + this.vw * 0.5F, this.vy + this.vh * 0.5F);
   }

   /** One dot of the picture is one of the screen. */
   void one() {
      this.zoomBy(1.0 / (this.zoom * this.scale));
   }

   void turnBy(double degrees) {
      this.turnTo(this.turn + Math.toRadians(degrees));
   }

   /** This place of the picture goes into the middle, both from 0 to 1. */
   void look(float fx, float fy) {
      this.midX = fx * this.sheet.w;
      this.midY = fy * this.sheet.h;
      this.keepNear();
      this.bump();
   }

   void full(boolean on) {
      if (on != this.full) {
         this.panels.leave();
         this.ring.close();
         this.letGo();
         // Everything is somewhere else now: what is being pulled ends here.
         if (this.stroke != null) {
            this.endStroke();
         }

         if (this.chooser.busy()) {
            this.chooser.stop();
         }

         this.pen.release();
         this.start = null;
         this.end = null;
         this.handle = -1;
         this.grab = null;
         this.held = null;
         this.panning = false;
         this.turning = false;
         this.full = on;
         this.byNear = false;
         this.studio.bare = false;
         this.bump();
      }
   }

   /** The phone is sideways and close to the eyes, or not any more. */
   void near(boolean on) {
      if (on && !this.full) {
         this.full(true);
         this.byNear = true;
      } else if (!on && this.byNear) {
         this.full(false);
      }
   }

   /** Keys that are held may be let go where nobody sees it. */
   private void letGo() {
      this.space = false;
      this.twist = false;
      this.adds = false;
      this.takesAway = false;
      this.wheeling = -1;
      this.kept.keys.letGo();
   }

   private void place() {
      int how = this.full ? 2 : this.os.landscapeLayout() ? 1 : 0;
      if (this.full) {
         this.wide = false;
         Rectangle2D.Float r = this.studio.table(this.fw, this.fh);
         boolean same = r.equals(this.table());
         this.vx = r.x;
         this.vy = r.y;
         this.vw = r.width;
         this.vh = r.height;
         if (this.laid != how) {
            this.fit();
         } else if (!same) {
            this.bump();
         }

         this.laid = how;
         return;
      }

      this.scale = 1.0F;
      if (how != this.laid) {
         boolean side = how == 1;
         this.wide = side;
         this.chipsAt = 0.0F;
         this.vx = side ? 78.0F : 0.0F;
         this.vy = side ? 0.0F : 120.0F;
         this.vw = side ? PhoneOS.LW - 156.0F : PhoneOS.W;
         this.vh = side ? 428.0F : 712.0F;
         this.besideX = this.vx + 12.0F;
         this.besideY = this.vy + 12.0F;
         this.laid = how;
         this.fit();
      }
   }

   // ------------------------------------------------------------ drawing it

   void render(Graphics2D g, float mx, float my) {
      this.begin();
      int w = this.wide ? (int)PhoneOS.LW : PhoneOS.W;
      int h = this.wide ? (int)PhoneOS.LH : PhoneOS.H;
      g.setColor(BARS);
      g.fillRect(0, 0, w, h);
      this.table(g);
      if (this.wide) {
         this.sideBars(g);
      } else {
         this.topBar(g);
         this.bottomBar(g);
      }

      if (this.wide) {
         this.chips(g, this.vx + 6.0F, 444.0F, this.vw * 0.5F - 12.0F);
      } else {
         this.chips(g, 0.0F, 838.0F, PhoneOS.W);
      }

      this.knobs(g);
      this.ring.render(g);
      this.panels.render(g, w, h);
   }

   private void begin() {
      Pen.want();
      this.touch.clear();
      this.lids.clear();
      this.place();
      this.save(false);
      this.panels.take();
      this.sheet.settle();
   }

   // ------------------------------------------------------------ in the whole window

   private int painted = -1;
   /** Where the brush was seen last. */
   private final Rectangle2D.Float ringAt = new Rectangle2D.Float();

   /** Everything that changes how it looks, but for what is drawn now and where the brush is. */
   private int calm() {
      return (((((this.changes * 31 + this.sheet.chosenRev) * 31 + this.panels.stateHash()) * 31 + this.studio.color.stateHash()) * 31 + this.studio.layers.stateHash()) * 31 + this.savesDone) * 31 + Ui.LABEL.getRGB();
   }

   private Rectangle2D.Float around(float x, float y) {
      float r = (float)(this.hand().size * this.zoom * 0.5) + 6.0F;
      Rectangle2D.Float a = new Rectangle2D.Float(x - r, y - r, r * 2.0F, r * 2.0F);
      if (this.cloning()) {
         float[] s = this.sourceAt();
         if (s != null) {
            a.add(new Rectangle2D.Float(s[0] - 16.0F, s[1] - 16.0F, 32.0F, 32.0F));
         }
      }

      return a;
   }

   /** What looks different since it was painted last, if only the brush moved or drew; null if it may be anything. */
   Rectangle2D part() {
      if (this.painted != this.calm() || this.tool != Tool.BRUSH && this.tool != Tool.ERASER || this.floating != null) {
         return null;
      }

      Rectangle2D all = (Rectangle2D)this.ringAt.clone();
      Rectangle2D.Float now = this.around(this.mouseX, this.mouseY);
      Rectangle2D.union(all, now, all);
      this.ringAt.setRect(now);
      Area a = this.sheet.seen();
      if (a != null && !a.empty()) {
         Rectangle2D r = this.view().createTransformedShape(new Rectangle2D.Float(a.x0, a.y0, a.x1 - a.x0, a.y1 - a.y0)).getBounds2D();
         // What is next to it is mixed in where it is drawn smaller or larger.
         double more = 3.0 + this.zoom * 2.0;
         Rectangle2D.union(all, new Rectangle2D.Double(r.getX() - more, r.getY() - more, r.getWidth() + more * 2.0, r.getHeight() + more * 2.0), all);
         if (this.kept.map && !this.studio.bare) {
            Rectangle2D.union(all, this.studio.map(this.table()), all);
         }
      }

      return all.createIntersection(this.table());
   }

   void renderFull(Graphics2D g, float w, float h, float scale) {
      Shape clip = g.getClip();
      Rectangle2D c = clip == null ? null : clip.getBounds2D();
      if (c != null && (c.getWidth() < w - 1.0F || c.getHeight() < h - 1.0F)) {
         this.touch.quiet = true;
         try {
            this.table(g);
         } finally {
            this.touch.quiet = false;
         }

         return;
      }

      g.setColor(BARS);
      g.fill(new Rectangle2D.Float(-1.0F, -1.0F, w + 2.0F, h + 2.0F));
      this.fw = w;
      this.fh = h;
      this.scale = scale;
      this.begin();
      this.sheet.seen();
      this.ringAt.setRect(this.around(this.mouseX, this.mouseY));
      this.table(g);
      this.studio.render(g);
      this.ring.render(g);
      this.panels.render(g, Math.round(w), Math.round(h));
      this.painted = this.calm();
   }

   private void table(Graphics2D g) {
      Shape clip = g.getClip();
      g.clip(new Rectangle2D.Float(this.vx, this.vy, this.vw, this.vh));
      g.setColor(TABLE);
      g.fill(new Rectangle2D.Float(this.vx, this.vy, this.vw, this.vh));
      AffineTransform view = this.view();
      AffineTransform was = g.getTransform();
      Object hint = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
      g.transform(view);
      g.setColor(new Color(0, 0, 0, 26));
      double o = 3.0 / this.zoom;
      g.fill(new Rectangle2D.Double(-o, -o, this.sheet.w + o * 2.0, this.sheet.h + o * 2.5));
      boolean small = this.zoom * was.getScaleY() < 0.6 && this.sheet.w > 64 && this.sheet.h > 64;
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, this.zoom > 2.4 ? RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR : RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      BufferedImage flat = this.sheet.flat(small);
      g.drawImage(flat, AffineTransform.getScaleInstance((double)this.sheet.w / flat.getWidth(), (double)this.sheet.h / flat.getHeight()), null);
      if (this.sheet.chosen != null) {
         BufferedImage s = this.shade();
         g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
         g.drawImage(s, AffineTransform.getScaleInstance((double)this.sheet.w / s.getWidth(), (double)this.sheet.h / s.getHeight()), null);
      }

      g.setTransform(was);
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, hint == null ? RenderingHints.VALUE_INTERPOLATION_BILINEAR : hint);
      if (this.zoom >= 9.0) {
         this.grid(g, view);
      }

      this.guides(g);
      this.doing(g, view);
      if (this.beside != null) {
         this.beside(g);
      }

      if (this.full && this.kept.map && !this.studio.bare) {
         this.studio.map(g, this.table());
      }

      if (this.tool == Tool.SELECT) {
         this.chooser.bar(g);
      }

      if (this.wide) {
         this.larger(g);
      }

      this.brushRing(g);
      g.setClip(clip);
   }

   /** A button over the picture, as there is no better place for it on a phone that lies on its side. */
   private void larger(Graphics2D g) {
      Font f = this.os.fonts.semibold(15.0F);
      float w = Ui.width(g, f, "Full Screen") + 50.0F;
      float x = this.vx + this.vw - w - 10.0F;
      g.setColor(ACCENT);
      g.fill(Ui.round(x, this.vy + 10, w, 36, 18));
      Marks.LARGE.draw(g, x + 21, this.vy + 28, 17.0F, Color.WHITE);
      Ui.text(g, f, Color.WHITE, "Full Screen", x + 37, this.vy + 33.5F);
      this.lid(x, this.vy + 8, w, 40);
      this.touch.tap(x, this.vy + 8, w, 40, () -> this.full(true));
   }

   /** Lines between the pixels when they are large. */
   private void grid(Graphics2D g, AffineTransform view) {
      g.setStroke(new BasicStroke(0.7F));
      g.setColor(new Color(110, 116, 130, 80));
      for (int x = 0; x <= this.sheet.w; x++) {
         g.draw(view.createTransformedShape(new Line2D.Float(x, 0, x, this.sheet.h)));
      }

      for (int y = 0; y <= this.sheet.h; y++) {
         g.draw(view.createTransformedShape(new Line2D.Float(0, y, this.sheet.w, y)));
      }
   }

   /** What is not chosen lies under a blue shade, with a line where it begins. */
   private BufferedImage shade() {
      if (this.shade != null && this.shadeRev == this.sheet.chosenRev) {
         return this.shade;
      }

      int w = this.sheet.w;
      int h = this.sheet.h;
      int step = Math.max(1, Math.max(w, h) / 1000);
      int sw = (w + step - 1) / step;
      int sh = (h + step - 1) / step;
      BufferedImage s = Layer.picture(sw, sh);
      int[] px = Layer.pixels(s);
      byte[] m = this.sheet.chosen;
      int dark = Blend.pre(0x5A2F4A86);
      for (int y = 0; y < sh; y++) {
         for (int x = 0; x < sw; x++) {
            int i = y * step * w + x * step;
            boolean in = (m[i] & 255) > 127;
            boolean edge = in && (x == 0 || y == 0 || x == sw - 1 || y == sh - 1 || (m[i - step] & 255) <= 127 || (m[Math.min(m.length - 1, i + step)] & 255) <= 127 || (m[i - step * w] & 255) <= 127 || (m[Math.min(m.length - 1, i + step * w)] & 255) <= 127);
            px[y * sw + x] = edge ? (x + y) / 4 % 2 == 0 ? 0xFFFFFFFF : 0xFF2A6BFF : in ? 0 : dark;
         }
      }

      this.shade = s;
      this.shadeRev = this.sheet.chosenRev;
      return s;
   }

   private void guides(Graphics2D g) {
      if (!this.guide.on()) {
         return;
      }

      float[] c = this.toScreen(this.guide.mx * this.sheet.w, this.guide.my * this.sheet.h);
      g.setStroke(new BasicStroke(1.4F));
      g.setColor(new Color(20, 130, 255, 120));
      float far = 1600.0F;
      switch (this.guide.ruler) {
         case CIRCLES -> {
            for (int i = 1; i < 14; i++) {
               g.draw(new Ellipse2D.Float(c[0] - i * 46.0F, c[1] - i * 46.0F, i * 92.0F, i * 92.0F));
            }
         }
         case RAYS -> this.rays(g, c, 24, 0.0, far);
         case PARALLEL -> this.parallel(g, c, this.seen(Math.toRadians(this.guide.angle)), far);
         case CUBES -> {
            for (double a : new double[]{30.0, 90.0, 150.0}) {
               this.parallel(g, c, this.seen(Math.toRadians(a)), far);
            }
         }
         default -> {
         }
      }

      if (this.guide.mirror != Guide.Mirror.NONE) {
         g.setColor(new Color(255, 70, 120, 170));
         g.setStroke(new BasicStroke(2.0F, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 1.0F, new float[]{9.0F, 6.0F}, 0.0F));
         if (this.guide.mirror == Guide.Mirror.SIDES || this.guide.mirror == Guide.Mirror.FOUR) {
            this.across(g, c, this.seen(Math.PI / 2.0), far);
         }

         if (this.guide.mirror == Guide.Mirror.HEIGHT || this.guide.mirror == Guide.Mirror.FOUR) {
            this.across(g, c, this.seen(0.0), far);
         }

         if (this.guide.mirror == Guide.Mirror.TURNED || this.guide.mirror == Guide.Mirror.KALEIDO) {
            this.rays(g, c, this.guide.parts, Math.PI / 2.0, far);
         }
      }

      g.setColor(new Color(255, 255, 255, 220));
      g.fill(new Ellipse2D.Float(c[0] - 6.0F, c[1] - 6.0F, 12.0F, 12.0F));
      g.setStroke(new BasicStroke(3.0F));
      g.setColor(ACCENT);
      g.draw(new Ellipse2D.Float(c[0] - 6.0F, c[1] - 6.0F, 12.0F, 12.0F));
   }

   /** A direction on the picture as it looks on the screen. */
   private double seen(double a) {
      return (this.mirrored ? Math.PI - a : a) + this.turn;
   }

   private void across(Graphics2D g, float[] c, double a, float far) {
      g.draw(new Line2D.Double(c[0] - Math.cos(a) * far, c[1] - Math.sin(a) * far, c[0] + Math.cos(a) * far, c[1] + Math.sin(a) * far));
   }

   private void rays(Graphics2D g, float[] c, int n, double from, float far) {
      for (int i = 0; i < n; i++) {
         double a = this.seen(Math.PI * 2.0 * i / n + from);
         g.draw(new Line2D.Double(c[0], c[1], c[0] + Math.cos(a) * far, c[1] + Math.sin(a) * far));
      }
   }

   private void parallel(Graphics2D g, float[] c, double a, float far) {
      for (int i = -18; i <= 18; i++) {
         this.across(g, new float[]{(float)(c[0] - Math.sin(a) * i * 48.0), (float)(c[1] + Math.cos(a) * i * 48.0)}, a, far);
      }
   }

   static void twice(Graphics2D g, Shape s, float w) {
      g.setStroke(new BasicStroke(w + 2.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.setColor(new Color(0, 0, 0, 130));
      g.draw(s);
      g.setStroke(new BasicStroke(w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.setColor(Color.WHITE);
      g.draw(s);
   }

   /** What is still being done: an area that is pulled open, or something that is moved. */
   private void doing(Graphics2D g, AffineTransform view) {
      if (this.start != null && this.end != null && this.tool == Tool.GRADIENT) {
         float[] a = this.toScreen(this.start[0], this.start[1]);
         float[] b = this.toScreen(this.end[0], this.end[1]);
         twice(g, new Line2D.Float(a[0], a[1], b[0], b[1]), 2.5F);
         twice(g, new Ellipse2D.Float(a[0] - 8, a[1] - 8, 16, 16), 2.5F);
         twice(g, new Ellipse2D.Float(b[0] - 8, b[1] - 8, 16, 16), 2.5F);
      } else if (this.tool == Tool.SELECT) {
         this.chooser.show(g, view);
      }

      this.pen.show(g, view);

      Floating f = this.floating;
      if (f != null && f.net != null) {
         this.net(g, f);
      } else if (f != null) {
         Path2D p = new Path2D.Float();
         float[][] at = new float[4][];
         for (int i = 0; i < 4; i++) {
            at[i] = this.toScreen(f.at[i][0], f.at[i][1]);
            if (i == 0) {
               p.moveTo(at[i][0], at[i][1]);
            } else {
               p.lineTo(at[i][0], at[i][1]);
            }
         }

         p.closePath();
         twice(g, p, 1.8F);
         float[] t = this.turner();
         twice(g, new Line2D.Float((at[0][0] + at[1][0]) * 0.5F, (at[0][1] + at[1][1]) * 0.5F, t[0], t[1]), 1.8F);
         knob(g, t[0], t[1], 11.0F, ACCENT);
         for (int i = 0; i < 4; i++) {
            knob(g, at[i][0], at[i][1], 10.0F, Color.WHITE);
            if (!this.distort) {
               float[] b = at[(i + 1) % 4];
               knob(g, (at[i][0] + b[0]) * 0.5F, (at[i][1] + b[1]) * 0.5F, 7.0F, Color.WHITE);
            }
         }
      }
   }

   /** What is bent: lines through its net, and its points. */
   private void net(Graphics2D g, Floating f) {
      int last = Floating.NET - 1;
      for (int i = 0; i <= last; i++) {
         Path2D a = new Path2D.Float();
         Path2D b = new Path2D.Float();
         for (int k = 0; k <= 24; k++) {
            float t = k / 24.0F;
            float[] p = f.bent(t, (float)i / last);
            float[] q = f.bent((float)i / last, t);
            p = this.toScreen(p[0], p[1]);
            q = this.toScreen(q[0], q[1]);
            if (k == 0) {
               a.moveTo(p[0], p[1]);
               b.moveTo(q[0], q[1]);
            } else {
               a.lineTo(p[0], p[1]);
               b.lineTo(q[0], q[1]);
            }
         }

         twice(g, a, 1.2F);
         twice(g, b, 1.2F);
      }

      for (float[] p : f.net) {
         float[] s = this.toScreen(p[0], p[1]);
         knob(g, s[0], s[1], 7.5F, Color.WHITE);
      }
   }

   private static void knob(Graphics2D g, float x, float y, float r, Color c) {
      g.setColor(new Color(0, 0, 0, 120));
      g.fill(new Ellipse2D.Float(x - r - 1.5F, y - r - 0.5F, r * 2.0F + 3.0F, r * 2.0F + 3.0F));
      g.setColor(c);
      g.fill(new Ellipse2D.Float(x - r, y - r, r * 2.0F, r * 2.0F));
   }

   /** Where the handle is that turns what floats. */
   private float[] turner() {
      float[][] q = new float[4][];
      for (int i = 0; i < 4; i++) {
         q[i] = this.toScreen(this.floating.at[i][0], this.floating.at[i][1]);
      }

      float tx = (q[0][0] + q[1][0]) * 0.5F;
      float ty = (q[0][1] + q[1][1]) * 0.5F;
      float dx = tx - (q[2][0] + q[3][0]) * 0.5F;
      float dy = ty - (q[2][1] + q[3][1]) * 0.5F;
      float l = (float)Math.max(1.0, Math.hypot(dx, dy));
      return new float[]{Math.max(this.vx + 14.0F, Math.min(this.vx + this.vw - 14.0F, tx + dx / l * 42.0F)), Math.max(this.vy + 14.0F, Math.min(this.vy + this.vh - 14.0F, ty + dy / l * 42.0F))};
   }

   private void beside(Graphics2D g) {
      float h = this.besideW * this.beside.getHeight() / this.beside.getWidth();
      this.besideX = Math.max(this.vx - this.besideW + 44.0F, Math.min(this.vx + this.vw - 44.0F, this.besideX));
      this.besideY = Math.max(this.vy, Math.min(this.vy + this.vh - 44.0F, this.besideY));
      g.setColor(new Color(0, 0, 0, 70));
      g.fill(Ui.round(this.besideX - 4, this.besideY - 3, this.besideW + 8, h + 9, 10.0F));
      g.setColor(Color.WHITE);
      g.fill(Ui.round(this.besideX - 2, this.besideY - 2, this.besideW + 4, h + 4, 6.0F));
      dev.ossphone.camera.Scaler.draw(g, this.beside, Math.round(this.besideX), Math.round(this.besideY), Math.round(this.besideX + this.besideW), Math.round(this.besideY + h), 0, 0, this.beside.getWidth(), this.beside.getHeight());
      float cx = this.besideX + this.besideW - 16.0F;
      g.setColor(new Color(0, 0, 0, 150));
      g.fill(new Ellipse2D.Float(cx - 13, this.besideY + 3, 26, 26));
      Marks.CLOSE.draw(g, cx, this.besideY + 16, 15.0F, Color.WHITE);
   }

   private boolean onBeside(float x, float y) {
      return this.beside != null && x >= this.besideX && x <= this.besideX + this.besideW && y >= this.besideY && y <= this.besideY + this.besideW * this.beside.getHeight() / this.beside.getWidth();
   }

   Brush hand() {
      return this.tool == Tool.ERASER ? this.eraser : this.brush;
   }

   /** As large as the brush, where the mouse is. */
   private void brushRing(Graphics2D g) {
      if (this.panels.open() && !this.full || this.ring.open() || !this.onTable(this.mouseX, this.mouseY) || this.panning || this.space || this.spin || this.twist || this.onBeside(this.mouseX, this.mouseY)) {
         return;
      }

      if (this.cloning() && this.sourceAt() != null) {
         float[] s = this.sourceAt();
         twice(g, new Line2D.Float(s[0] - 10, s[1], s[0] + 10, s[1]), 1.6F);
         twice(g, new Line2D.Float(s[0], s[1] - 10, s[0], s[1] + 10), 1.6F);
      }

      boolean chooses = this.tool == Tool.SELECT && this.chooser.by == Chooser.By.BRUSH;
      if (this.tool == Tool.BRUSH || this.tool == Tool.ERASER || chooses) {
         float r = (float)((chooses ? this.chooser.size : this.hand().size) * this.zoom * 0.5);
         if (r < 2.5F) {
            return;
         }

         g.setStroke(new BasicStroke(2.6F));
         g.setColor(new Color(0, 0, 0, 90));
         g.draw(new Ellipse2D.Float(this.mouseX - r, this.mouseY - r, r * 2.0F, r * 2.0F));
         g.setStroke(new BasicStroke(1.2F));
         g.setColor(new Color(255, 255, 255, 230));
         g.draw(new Ellipse2D.Float(this.mouseX - r, this.mouseY - r, r * 2.0F, r * 2.0F));
      } else if (this.tool == Tool.PICK && this.start != null) {
         g.setColor(Color.WHITE);
         g.fill(new Ellipse2D.Float(this.mouseX - 32, this.mouseY - 86, 64, 64));
         g.setColor(new Color(this.kept.color));
         g.fill(new Ellipse2D.Float(this.mouseX - 27, this.mouseY - 81, 54, 54));
      }
   }

   private boolean cloning() {
      return this.tool == Tool.BRUSH && this.brush.act == Brush.Act.CLONE;
   }

   /** Where the clone brush would take from now, on the screen; or null. */
   private float[] sourceAt() {
      if (this.source == null || this.away == null && this.stroke == null) {
         return this.source == null ? null : this.toScreen(this.source[0], this.source[1]);
      }

      float[] p = this.toPicture(this.mouseX, this.mouseY);
      return this.toScreen(p[0] + this.away[0], p[1] + this.away[1]);
   }

   int hover(float mx, float my) {
      this.mouseX = mx;
      this.mouseY = my;
      if (this.chooser.corners()) {
         this.chooser.mouse(this.toPicture(mx, my));
      }

      boolean follows = this.tool == Tool.BRUSH || this.tool == Tool.ERASER || this.tool == Tool.SELECT && (this.chooser.corners() || this.chooser.by == Chooser.By.BRUSH);
      return this.onTable(mx, my) && (!this.panels.open() || this.full) && follows ? Math.round(mx) * 2048 + Math.round(my) + 1 : 0;
   }

   // ------------------------------------------------------------ the bars

   private void button(Graphics2D g, float cx, float cy, Glyph mark, float size, boolean on, boolean can, Runnable action) {
      if (on) {
         g.setColor(Ui.alpha(ACCENT, 44));
         g.fill(Ui.round(cx - 23, cy - 23, 46, 46, 13));
      }

      mark.draw(g, cx, cy, size, on ? ACCENT : can ? Ui.LABEL : Ui.TERTIARY);
      this.touch.tap(cx - 27, cy - 27, 54, 54, action);
   }

   private void topBar(Graphics2D g) {
      float y = 92.0F;
      this.button(g, 30.0F, y, Icons.CHEVRON_LEFT, 26.0F, false, true, this.around::leave);
      this.button(g, 98.0F, y, Marks.UNDO, 27.0F, false, this.canUndo(), this::undo);
      this.button(g, 158.0F, y, Marks.REDO, 27.0F, false, this.sheet.canRedo(), this::redo);
      this.button(g, 218.0F, y, Marks.LARGE, 25.0F, false, true, () -> this.full(true));
      this.button(g, 282.0F, y, Icons.PHOTO, 28.0F, false, true, () -> this.panels.photos("Add a Photo", this::photo));
      this.button(g, 346.0F, y, Marks.RULER, 28.0F, this.guide.on(), true, () -> this.panels.show(Panels.Kind.GUIDES));
      this.button(g, 410.0F, y, Marks.FILTERS, 28.0F, false, true, this::filters);
      this.button(g, 474.0F, y, Icons.MORE, 30.0F, false, true, () -> this.panels.show(Panels.Kind.MORE));
   }

   private void bottomBar(Graphics2D g) {
      float[] x = {56.0F, 156.0F, 256.0F, 356.0F, 456.0F};
      this.tools(g, x, new float[]{976.0F, 976.0F, 976.0F, 976.0F, 976.0F}, true);
   }

   private void sideBars(Graphics2D g) {
      float[] y = {50.0F, 142.0F, 234.0F, 326.0F, 418.0F};
      this.tools(g, new float[]{39.0F, 39.0F, 39.0F, 39.0F, 39.0F}, y, false);
      float x = PhoneOS.LW - 39.0F;
      this.button(g, x, 38.0F, Icons.CHEVRON_LEFT, 26.0F, false, true, this.around::leave);
      this.button(g, x, 104.0F, Marks.UNDO, 27.0F, false, this.canUndo(), this::undo);
      this.button(g, x, 166.0F, Marks.REDO, 27.0F, false, this.sheet.canRedo(), this::redo);
      this.button(g, x, 232.0F, Icons.PHOTO, 28.0F, false, true, () -> this.panels.photos("Add a Photo", this::photo));
      this.button(g, x, 298.0F, Marks.RULER, 28.0F, this.guide.on(), true, () -> this.panels.show(Panels.Kind.GUIDES));
      this.button(g, x, 364.0F, Marks.FILTERS, 28.0F, false, true, this::filters);
      this.button(g, x, 432.0F, Icons.MORE, 30.0F, false, true, () -> this.panels.show(Panels.Kind.MORE));
   }

   void filters() {
      if (this.may()) {
         this.endAll();
         this.panels.show(Panels.Kind.FILTERS);
      }
   }

   /** Tools, brush, eraser, color, layers. */
   private void tools(Graphics2D g, float[] x, float[] y, boolean names) {
      Font f = this.os.fonts.semibold(13.5F);
      boolean other = this.tool != Tool.BRUSH && this.tool != Tool.ERASER;
      this.button(g, x[0], y[0], other ? this.tool.mark : Marks.TUNE, 30.0F, other, true, () -> this.panels.show(Panels.Kind.TOOLS));
      this.button(g, x[1], y[1], this.brush.group == Brush.Group.SMUDGE ? Marks.SMUDGE : this.brush.group == Brush.Group.LIQUIFY ? Marks.LIQUIFY : Marks.BRUSH, 30.0F, this.tool == Tool.BRUSH, true, () -> {
         if (this.tool == Tool.BRUSH) {
            this.panels.show(Panels.Kind.BRUSHES);
         } else {
            this.take(Tool.BRUSH);
         }
      });
      this.button(g, x[2], y[2], Marks.ERASER, 30.0F, this.tool == Tool.ERASER, true, () -> {
         if (this.tool == Tool.ERASER) {
            this.panels.show(Panels.Kind.BRUSHES);
         } else {
            this.take(Tool.ERASER);
         }
      });
      g.setColor(Ui.SEPARATOR);
      g.fill(new Ellipse2D.Float(x[3] + 1, y[3] + 1, 23, 23));
      g.setColor(new Color(this.kept.second));
      g.fill(new Ellipse2D.Float(x[3] + 2.5F, y[3] + 2.5F, 20, 20));
      g.setColor(Ui.PAGE);
      g.fill(new Ellipse2D.Float(x[3] - 21, y[3] - 21, 38, 38));
      g.setColor(Ui.SEPARATOR);
      g.fill(new Ellipse2D.Float(x[3] - 20, y[3] - 20, 36, 36));
      g.setColor(new Color(this.kept.color));
      g.fill(new Ellipse2D.Float(x[3] - 18, y[3] - 18, 32, 32));
      this.touch.tap(x[3] - 30, y[3] - 30, 60, 60, () -> this.panels.show(Panels.Kind.COLOR));
      g.setColor(Ui.LABEL);
      g.setStroke(new BasicStroke(2.6F));
      g.draw(Ui.round(x[4] - 10, y[4] - 15, 26, 26, 6));
      g.setColor(BARS);
      g.fill(Ui.round(x[4] - 16, y[4] - 9, 26, 26, 6));
      g.setColor(Ui.LABEL);
      g.draw(Ui.round(x[4] - 16, y[4] - 9, 26, 26, 6));
      Ui.center(g, this.os.fonts.bold(15.0F), Ui.LABEL, Integer.toString(this.sheet.at + 1), x[4] - 3, y[4] + 9.5F);
      this.touch.tap(x[4] - 30, y[4] - 30, 60, 60, () -> {
         this.endAll();
         this.panels.show(Panels.Kind.LAYERS);
      });
      if (names) {
         String[] says = {other ? this.tool.title : "Tools", "Brush", "Eraser", "Color", "Layers"};
         for (int i = 0; i < 5; i++) {
            boolean on = i == 0 && other || i == 1 && this.tool == Tool.BRUSH || i == 2 && this.tool == Tool.ERASER;
            Ui.center(g, f, on ? ACCENT : Ui.SECONDARY, says[i], x[i], y[i] + 41.0F);
         }
      }
   }

   void chips(Graphics2D g, float left, float y, float wide) {
      this.chipsIn.setRect(left, y - 4.0F, wide, 42.0F);
      float x0 = left + 10.0F;
      float w = wide - 20.0F;
      Font f = this.os.fonts.semibold(15.0F);
      float x = x0 - this.chipsAt;
      Shape clip = g.getClip();
      g.clip(new Rectangle2D.Float(left, y - 2, wide, 40));
      for (Chip c : this.chipsOf()) {
         float cw = (c.name == null ? 0.0F : Ui.width(g, f, c.name) + 22.0F) + (c.mark == null ? 0.0F : c.name == null ? 42.0F : 20.0F);
         if (x + cw > left && x < left + wide) {
            g.setColor(c.on ? ACCENT : Ui.BUTTON);
            g.fill(Ui.round(x, y, cw, 34, 17));
            Color ink = c.on ? Color.WHITE : Ui.LABEL;
            if (c.mark != null) {
               c.mark.draw(g, x + (c.name == null ? 21 : 19), y + 17, 17.0F, ink);
            }

            if (c.name != null) {
               Ui.text(g, f, ink, Lang.t(c.name), x + (c.mark == null ? 11 : 31), y + 22.5F);
            }

            float from = Math.max(x, left);
            this.touch.tap(from, y - 3, Math.min(x + cw, left + wide) - from, 40, c.action);
         }

         x += cw + 7.0F;
      }

      g.setClip(clip);
      this.chipsMost = Math.max(0.0F, x + this.chipsAt - x0 - w);
      if (this.chipsAt > this.chipsMost) {
         this.chipsAt = this.chipsMost;
         this.bump();
      }
   }

   private boolean onChips(float x, float y) {
      return this.chipsIn.contains(x, y) && !(this.full && this.studio.bare);
   }

   private void pickTone(float x, float y) {
      Menu m = new Menu();
      for (Tone t : Tone.values()) {
         m.add(t.title, t == this.tone ? Icons.CHECK : null, () -> {
            this.tone = t;
            this.bump();
         });
      }

      this.os.show(m, x, y);
   }

   private List<Chip> chipsOf() {
      List<Chip> l = new ArrayList<>();
      float my = this.full ? 92.0F : this.wide ? 200.0F : 340.0F;
      if (this.floating != null) {
         l.add(new Chip("Done", Icons.CHECK, true, this::endFloating));
         l.add(new Chip("Cancel", Marks.CLOSE, false, this::dropFloating));
         if (this.words != null) {
            l.add(new Chip("Write", Icons.COMPOSE, false, this::write));
            l.add(new Chip("New Text", Icons.PLUS, false, () -> {
               this.endFloating();
               this.tool = Tool.TEXT;
               this.write();
            }));
            l.add(new Chip(Faces.NAMES.get(this.face), null, false, () -> {
               this.face = (this.face + 1) % Faces.NAMES.size();
               this.rewrite();
            }));
            l.add(new Chip("Bold", null, this.thick, () -> {
               this.thick = !this.thick;
               this.rewrite();
            }));
            l.add(new Chip(this.rim == 0 ? "No Outline" : this.rim == 1 ? "Thin Outline" : "Wide Outline", null, this.rim > 0, () -> {
               this.rim = (this.rim + 1) % 3;
               this.rewrite();
            }));
         }

         boolean bent = this.floating.net != null;
         if (this.words == null) {
            l.add(new Chip("Bend", Marks.LIQUIFY, bent, () -> this.change(f -> {
               if (f.net != null) {
                  f.net = null;
               } else {
                  f.bend();
               }
            })));
         }

         if (!bent) {
            l.add(new Chip("Distort", null, this.distort, () -> this.distort = !this.distort));
            l.add(new Chip("Any Shape", null, this.free, () -> this.free = !this.free));
         }

         l.add(new Chip(null, Icons.FLIP, false, () -> this.change(f -> f.flip(true))));
         l.add(new Chip(null, turnedFlip(), false, () -> this.change(f -> f.flip(false))));
         l.add(new Chip("90°", Marks.ROTATE, false, () -> this.change(f -> f.turn(Math.PI / 2.0))));
         l.add(new Chip("Smooth", null, this.floating.smooth, () -> this.change(f -> f.smooth = !f.smooth)));
         if (!bent) {
            l.add(new Chip("Fill the Picture", null, false, () -> this.change(this::cover)));
         }

         l.add(new Chip("Reset", null, false, () -> this.change(Floating::reset)));
         return l;
      }

      if (this.pen.on()) {
         this.penChips(l);
         return l;
      }

      switch (this.tool) {
         case BRUSH, ERASER -> {
            if (this.cloning()) {
               l.add(new Chip("Copy From…", Marks.PICK, this.sourcing, () -> this.sourcing = !this.sourcing));
               l.add(new Chip(this.allLayers ? "All Layers" : "This Layer", null, this.allLayers, () -> this.allLayers = !this.allLayers));
            }

            l.add(new Chip(this.hand().name, null, false, () -> this.panels.show(Panels.Kind.BRUSHES)));
            l.add(new Chip("Settings", Marks.TUNE, false, () -> this.panels.show(Panels.Kind.TUNE)));
            l.add(new Chip(Lang.f("Steady {}", this.kept.steady), Marks.STEADY, this.kept.steady > 0, () -> {
               this.kept.steady = this.kept.steady >= 10 ? 0 : this.kept.steady < 2 ? this.kept.steady + 1 : this.kept.steady + 2;
            }));
            l.add(new Chip(this.guide.ruler.title, Marks.RULER, this.guide.ruler != Guide.Ruler.NONE, () -> this.panels.show(Panels.Kind.GUIDES)));
            l.add(new Chip(this.guide.mirror.title, Marks.MIRROR, this.guide.mirror != Guide.Mirror.NONE, () -> this.panels.show(Panels.Kind.GUIDES)));
            l.add(this.spinner());
            if (this.turn != 0.0) {
               l.add(new Chip("Upright", null, false, () -> this.turnTo(0.0)));
            }
         }
         case SHAPE -> {
            l.add(new Chip(this.figure.title, Marks.of(this.figure), false, () -> this.panels.show(Panels.Kind.FIGURES)));
            if (!this.figure.thin()) {
               l.add(new Chip(this.filled ? "Filled" : "Only the Line", null, this.filled, () -> this.filled = !this.filled));
            }

            if (this.figure != Figure.FREE) {
               l.add(new Chip("Same Sides", null, this.even, () -> this.even = !this.even));
            }

            if (this.filled) {
               l.add(new Chip(this.tone.title, null, this.tone != Tone.FULL, () -> this.pickTone(this.vx + 200, my)));
            } else {
               l.add(new Chip(this.brush.name, Marks.BRUSH, false, () -> this.panels.show(Panels.Kind.BRUSHES)));
            }
         }
         case FILL -> {
            String[] ways = {"One Area", "Everywhere", "Draw Around"};
            l.add(new Chip(ways[this.fillBy], this.fillBy == 2 ? Marks.LASSO : null, this.fillBy > 0, () -> this.fillBy = (this.fillBy + 1) % 3));
            if (this.fillBy == 2) {
               l.add(new Chip(this.tone.title, null, this.tone != Tone.FULL, () -> this.pickTone(this.vx + 200, my)));
               break;
            }

            l.add(new Chip(this.allLayers ? "All Layers" : "This Layer", null, this.allLayers, () -> this.allLayers = !this.allLayers));
            l.add(new Chip(this.tone.title, null, this.tone != Tone.FULL, () -> this.pickTone(this.vx + 200, my)));
            l.add(new Chip(Lang.f("Wider {}", this.more), null, this.more > 0, () -> this.more = (this.more + 1) % 6));
         }
         case GRADIENT -> {
            String[] ways = {"Straight", "Round", "Both Sides", "Around"};
            l.add(new Chip(ways[this.ramp], null, false, () -> this.ramp = (this.ramp + 1) % 4));
            l.add(new Chip(this.toClear ? "To See-through" : "To Second Color", null, this.toClear, () -> this.toClear = !this.toClear));
            l.add(new Chip("Swap Colors", Marks.SWAP, false, this::swapColors));
         }
         case PICK -> l.add(new Chip(this.allLayers ? "All Layers" : "This Layer", null, this.allLayers, () -> this.allLayers = !this.allLayers));
         case SELECT -> this.chooser.chips(l);
         case PEN -> {
            l.add(new Chip(this.brush.name, Marks.BRUSH, false, () -> this.panels.show(Panels.Kind.BRUSHES)));
            l.add(new Chip("Touch: a corner. Touch and pull: a curve.", null, false, () -> {
            }));
         }
         case HAND -> {
            l.add(new Chip("Whole Picture", null, false, this::fit));
            l.add(new Chip("100%", null, false, this::one));
            l.add(new Chip("Mirror the View", Marks.MIRROR, this.mirrored, () -> {
               this.midX = this.sheet.w * 0.5;
               this.mirrored = !this.mirrored;
            }));
            l.add(this.spinner());
            l.add(new Chip("Upright", null, false, () -> this.turnTo(0.0)));
         }
         default -> {
         }
      }

      if (this.sheet.masking()) {
         l.add(0, new Chip("Mask", Marks.CLOSE, true, () -> this.sheet.onMask = false));
      }

      if (this.sheet.chosen != null && this.tool != Tool.SELECT) {
         l.add(0, new Chip("Selection", Marks.CLOSE, true, () -> this.sheet.choose(null)));
      }

      return l;
   }

   private Chip spinner() {
      long a = Math.round(Math.toDegrees(Math.IEEEremainder(this.turn, Math.PI * 2.0)));
      return new Chip(a == 0L ? "Turn" : a + "°", Marks.ROTATE, this.spin, () -> this.spin = !this.spin);
   }

   private static Glyph turnedFlip() {
      return (g, cx, cy, size, c) -> {
         AffineTransform was = g.getTransform();
         g.rotate(Math.PI / 2.0, cx, cy);
         Icons.FLIP.draw(g, cx, cy, size, c);
         g.setTransform(was);
      };
   }

   private void penChips(List<Chip> l) {
      Bezier b = this.pen.line;
      l.add(new Chip("Done", Icons.CHECK, true, this.pen::done));
      l.add(new Chip("Cancel", Marks.CLOSE, false, this.pen::cancel));
      l.add(new Chip("Closed", null, b.closed, () -> this.pen.change(k -> k.closed = !k.closed && k.at.length > 2, true)));
      l.add(new Chip("Filled", Marks.FILL, b.filled, () -> this.pen.change(k -> k.filled = !k.filled, true)));
      if (this.pen.chosen()) {
         l.add(new Chip("Corner or Curve", Marks.CURVE, false, this.pen::corner));
         l.add(new Chip("Delete Point", Icons.TRASH, false, this.pen::without));
      }

      l.add(new Chip(b.brush, Marks.BRUSH, false, () -> this.panels.show(Panels.Kind.BRUSHES)));
   }

   byte[] drawn() {
      int[] px = this.sheet.now().px();
      byte[] m = new byte[px.length];
      for (int i = 0; i < m.length; i++) {
         m[i] = (byte)(px[i] >>> 24);
      }

      return m;
   }

   List<Knob> knobsOf() {
      if (this.pen.on()) {
         Bezier b = this.pen.line;
         Knob much = new Knob("Opacity", 1.0F, 100.0F, false, () -> (float)b.opacity, v -> this.pen.change(k -> k.opacity = Math.round(v), false), () -> b.opacity + "%");
         return b.filled ? List.of(much) : List.of(new Knob("Size", 1.0F, 500.0F, true, () -> b.size, v -> this.pen.change(k -> k.size = Math.round(v), false), () -> Integer.toString(Math.round(b.size))), much);
      }

      if (this.floating != null) {
         return List.of(new Knob("Zoom", 0.05F, 32.0F, true, () -> (float)this.zoom, this::zoomMiddle, () -> Math.round(this.zoom * 100.0) + "%"));
      }

      switch (this.tool) {
         case BRUSH, ERASER, SHAPE, PEN -> {
            Brush b = this.tool == Tool.SHAPE || this.tool == Tool.PEN ? this.brush : this.hand();
            if (this.tool == Tool.SHAPE && this.filled && !this.figure.thin()) {
               return this.tone == Tone.FULL ? List.of(this.clearness(b)) : List.of(this.toneKnob(), this.clearness(b));
            }

            return List.of(new Knob("Size", 1.0F, 500.0F, true, () -> b.size, v -> {
               b.size = v < 10.0F ? Math.round(v * 2.0F) / 2.0F : Math.round(v);
               this.kept.tune(b);
            }, () -> b.size < 10.0F && b.size % 1.0F != 0.0F ? Float.toString(b.size) : Integer.toString(Math.round(b.size))), this.clearness(b));
         }
         case FILL -> {
            if (this.fillBy == 2) {
               return this.tone == Tone.FULL ? List.of() : List.of(this.toneKnob());
            }

            Knob like = new Knob("Likeness", 0.0F, 100.0F, false, () -> (float)this.like, v -> this.like = Math.round(v), () -> Integer.toString(this.like));
            return List.of(like, this.tone == Tone.FULL ? new Knob("Close Gaps", 0.0F, 12.0F, false, () -> (float)this.gap, v -> this.gap = Math.round(v), () -> Integer.toString(this.gap)) : this.toneKnob());
         }
         case GRADIENT -> {
            return List.of(this.clearness(this.brush));
         }
         case SELECT -> {
            return this.chooser.knobs();
         }
         case HAND -> {
            return List.of(new Knob("Zoom", 0.05F, 32.0F, true, () -> (float)this.zoom, this::zoomMiddle, () -> Math.round(this.zoom * 100.0) + "%"),
               new Knob("Turn", -180.0F, 180.0F, false, () -> (float)Math.toDegrees(Math.IEEEremainder(this.turn, Math.PI * 2.0)), v -> this.turnTo(Math.toRadians(Math.abs(v) < 4.0F ? 0.0F : Math.round(v))), () -> Math.round(Math.toDegrees(Math.IEEEremainder(this.turn, Math.PI * 2.0))) + "°"));
         }
         default -> {
            return List.of();
         }
      }
   }

   private void zoomMiddle(float z) {
      this.zoomTo(z, this.vx + this.vw * 0.5F, this.vy + this.vh * 0.5F);
   }

   private Knob toneKnob() {
      return new Knob("Pattern", 3.0F, 80.0F, false, () -> this.toneSize, v -> this.toneSize = Math.round(v), () -> Integer.toString(Math.round(this.toneSize)));
   }

   private Knob clearness(Brush b) {
      return new Knob(b.paints() ? "Opacity" : "Strength", 0.01F, 1.0F, false, () -> b.opacity, v -> {
         b.opacity = Math.round(v * 100.0F) / 100.0F;
         this.kept.tune(b);
      }, () -> Math.round(b.opacity * 100.0F) + "%");
   }

   private void knobs(Graphics2D g) {
      List<Knob> l = this.knobsOf();
      for (int i = 0; i < l.size(); i++) {
         if (this.wide) {
            float x = this.vx + this.vw * 0.5F + 8.0F;
            float w = (this.vx + this.vw - x - 30.0F) / 2.0F;
            this.slim(g, this.touch, l.get(i), x + i * (w + 20.0F), 438.0F, w);
         } else {
            this.slider(g, this.touch, l.get(i), 14.0F, 878.0F + i * 34.0F, PhoneOS.W - 28.0F);
         }
      }
   }

   /** The same in less width: the name and the value are above the line; 44 high. */
   void slim(Graphics2D g, Touch t, Knob k, float x, float y, float w) {
      Font f = this.os.fonts.semibold(13.0F);
      String says = k.says.get();
      Ui.right(g, f, Ui.LABEL, says, x + w, y + 15.0F);
      String name = Lang.t(k.name);
      Ui.text(g, f, Ui.SECONDARY, Ui.fit(g, f, name, w - Ui.width(g, f, says) - 8.0F), x, y + 15.0F);
      this.rail(g, t, k, x, y + 12.0F, w, 30.0F);
   }

   /** A name, a line to pull along, and the value; 34 high. */
   void slider(Graphics2D g, Touch t, Knob k, float x, float y, float w) {
      Font f = this.os.fonts.semibold(15.0F);
      String name = Lang.t(k.name);
      Ui.text(g, Ui.smaller(g, f, name, 104.0F), Ui.SECONDARY, name, x, y + 22.0F);
      Ui.right(g, f, Ui.LABEL, k.says.get(), x + w, y + 22.0F);
      this.rail(g, t, k, x + 114.0F, y, w - 114.0F - 58.0F, 34.0F);
   }

   private void rail(Graphics2D g, Touch t, Knob k, float x0, float y, float lw, float high) {
      float v = k.get.get();
      float at = k.fine ? (float)(Math.log(Math.max(k.least, v) / k.least) / Math.log(k.most / k.least)) : (v - k.least) / (k.most - k.least);
      at = Math.max(0.0F, Math.min(1.0F, at));
      g.setColor(Ui.TRACK);
      g.fill(Ui.round(x0, y + 14, lw, 6, 3));
      float zero = k.least < 0.0F ? -k.least / (k.most - k.least) : 0.0F;
      g.setColor(ACCENT);
      g.fill(Ui.round(x0 + lw * Math.min(zero, at), y + 14, lw * Math.abs(at - zero), 6, 3));
      g.setColor(new Color(0, 0, 0, 40));
      g.fill(new Ellipse2D.Float(x0 + lw * at - 11, y + 7, 22, 22));
      g.setColor(Color.WHITE);
      g.fill(new Ellipse2D.Float(x0 + lw * at - 10, y + 7, 20, 20));
      t.grab(x0 - 14, y, lw + 28, high, 14, (fx, fy) -> {
         float p = Math.max(0.0F, Math.min(1.0F, fx));
         k.set.accept(k.fine ? (float)(k.least * Math.pow(k.most / k.least, p)) : k.least + (k.most - k.least) * p);
      }, null);
   }

   // ------------------------------------------------------------ choosing

   void take(Tool t) {
      if (t != this.tool) {
         this.endAll();
         this.before = this.tool == Tool.PICK ? this.before : this.tool;
         this.tool = t;
         this.chipsAt = 0.0F;
         if (t == Tool.MOVE) {
            this.lift();
         } else if (t == Tool.TEXT) {
            this.text();
         } else if (t == Tool.PEN) {
            this.pen.begin();
         }
      }

      this.bump();
   }

   /** Among the brushes that are always at hand, or not any more. */
   void favourite(String brush) {
      List<String> l = this.kept.favourites;
      if (l.remove(brush)) {
         this.say(Lang.f("{} is no favorite any more", Lang.t(brush)));
      } else if (l.size() >= Kept.SLOTS) {
         this.say(Lang.f("Up to {} favorites", Kept.SLOTS));
      } else {
         l.add(brush);
         this.say(Lang.f("{} is always at hand now", Lang.t(brush)));
      }

      this.kept.save();
      this.bump();
   }

   void use(Brush b) {
      if (this.pen.on()) {
         this.pen.change(k -> k.brush = b.paints() ? b.name : k.brush, true);
         return;
      }

      if (this.tool == Tool.ERASER) {
         this.eraser = this.kept.brush(b.name);
         this.kept.eraser = b.name;
      } else {
         this.brush = this.kept.brush(b.name);
         this.kept.brush = b.name;
         if (this.tool != Tool.SHAPE && this.tool != Tool.PEN) {
            this.take(Tool.BRUSH);
         }
      }

      this.bump();
   }

   void color(int rgb) {
      this.kept.color = rgb & 0xFFFFFF;
      if (this.floating != null && this.words != null) {
         this.rewrite();
      }

      this.pen.change(k -> k.color = this.kept.color, false);
      this.bump();
   }

   void swapColors() {
      int c = this.kept.color;
      this.color(this.kept.second);
      this.kept.second = c;
   }

   boolean canUndo() {
      return this.sheet.canUndo() || this.pen.on() || this.chooser.corners() || this.floating != null;
   }

   void undo() {
      if (this.pen.on()) {
         this.pen.undo();
      } else if (this.chooser.corners()) {
         this.chooser.undo();
         this.bump();
      } else if (this.floating != null) {
         this.dropFloating();
      } else if (!this.busy() && this.sheet.undo()) {
         this.stepped();
      }
   }

   void redo() {
      if (!this.busy() && !this.pen.on() && this.floating == null && this.sheet.redo()) {
         this.stepped();
      }
   }

   /** The layer can be drawn on; says why if it can't. */
   boolean may() {
      Layer.Look l = this.sheet.layer().look;
      Sheet.Folder in = this.sheet.folder(l.folder);
      boolean tint = l.adjust != null && !this.sheet.masking();
      String why = l.locked ? "This layer is locked" : !l.visible || in != null && !in.visible ? "This layer is hidden" : tint ? "This layer only changes colors" : null;
      if (why != null && System.nanoTime() - this.wrongAt > 600_000_000L) {
         this.wrongAt = System.nanoTime();
         this.os.offer(why, l.locked ? "Unlock" : tint ? "New Layer" : "Show It", () -> {
            if (l.locked) {
               this.sheet.as("Locked").change(() -> l.locked = false);
            } else if (tint) {
               this.newLayer();
               return;
            } else {
               this.sheet.as("Eye").change(() -> {
                  l.visible = true;
                  if (in != null) {
                     in.visible = true;
                  }
               });
            }

            this.stepped();
         });
      }

      return why == null;
   }

   void newLayer() {
      if (!this.sheet.room()) {
         this.say("No room for another layer");
         return;
      }

      int n = 1;
      for (Layer l : this.sheet.layers) {
         n = l.look.name.matches("\\d{1,6}") ? Math.max(n, Integer.parseInt(l.look.name) + 1) : n;
      }

      this.sheet.onMask = false;
      this.sheet.as("New Layer").add(new Layer(this.sheet.w, this.sheet.h, Integer.toString(n)), this.sheet.at + 1);
      this.stepped();
   }

   void choose(byte[] m) {
      if (m != null && Flood.nothing(m)) {
         this.say("Nothing is selected");
         m = null;
         if (this.sheet.chosen == null) {
            return;
         }
      }

      this.sheet.choose(m);
      this.bump();
   }

   void clear() {
      if (!this.may()) {
         return;
      }

      Tiles t = new Tiles(this.sheet.now());
      t.all();
      int[] px = this.sheet.now().px();
      for (int i = 0; i < px.length; i++) {
         px[i] = this.sheet.chosen == null ? 0 : Blend.scale(px[i], 255 - this.sheet.chosen(i));
      }

      this.sheet.as("Clear").done(t);
      this.sheet.redraw();
      this.stepped();
   }

   void fillChosen() {
      if (!this.may()) {
         return;
      }

      byte[] all = new byte[this.sheet.w * this.sheet.h];
      java.util.Arrays.fill(all, (byte)-1);
      this.pour(all);
   }

   void lifted(boolean cut) {
      if (!this.sheet.room()) {
         this.say("No room for another layer");
         return;
      } else if (cut && !this.may()) {
         return;
      }

      this.sheet.onMask = false;
      Layer from = this.sheet.now();
      Layer l = new Layer(this.sheet.w, this.sheet.h, Lang.f("{} copy", from.look.name));
      Tiles t = new Tiles(from);
      if (cut) {
         t.all();
      }

      int[] to = l.px();
      int[] px = from.px();
      for (int i = 0; i < to.length; i++) {
         int k = this.sheet.chosen(i);
         to[i] = Blend.scale(px[i], k);
         if (cut) {
            px[i] = Blend.scale(px[i], 255 - k);
         }
      }

      if (cut) {
         this.sheet.as("Cut").done(t);
      }

      this.sheet.as("Copy to a Layer").add(l, this.sheet.at + 1);
      this.stepped();
   }

   void crop() {
      byte[] m = this.sheet.chosen;
      if (m == null) {
         return;
      }

      int w = this.sheet.w;
      int x0 = w;
      int y0 = this.sheet.h;
      int x1 = 0;
      int y1 = 0;
      for (int i = 0; i < m.length; i++) {
         if ((m[i] & 255) > 127) {
            x0 = Math.min(x0, i % w);
            x1 = Math.max(x1, i % w + 1);
            y0 = Math.min(y0, i / w);
            y1 = Math.max(y1, i / w + 1);
         }
      }

      if (x1 - x0 > 7 && y1 - y0 > 7) {
         this.remake(x1 - x0, y1 - y0, false, AffineTransform.getTranslateInstance(-x0, -y0));
      }
   }

   void remake(int w, int h, boolean smooth, AffineTransform t) {
      this.endAll();
      this.sheet.remake(w, h, smooth, t);
      this.fit();
      this.stepped();
   }

   // ------------------------------------------------------------ what floats

   private void change(Consumer<Floating> how) {
      if (this.floating != null) {
         how.accept(this.floating);
         this.moved = true;
         this.floating.show();
         this.bump();
      }
   }

   private void cover(Floating f) {
      float a = f.aspect();
      float k = Math.max(this.sheet.w / a, this.sheet.h);
      this.put(f, k * a, k);
   }

   private void put(Floating f, float w, float h) {
      float cx = this.sheet.w * 0.5F;
      float cy = this.sheet.h * 0.5F;
      f.at = new float[][]{{cx - w / 2, cy - h / 2}, {cx + w / 2, cy - h / 2}, {cx + w / 2, cy + h / 2}, {cx - w / 2, cy + h / 2}};
   }

   private void lift() {
      if (!this.may()) {
         return;
      }

      if (this.sheet.chosen == null && !this.sheet.masking() && this.sheet.layer().look.words != null) {
         // Text stays text when it is moved.
         this.again();
         return;
      }

      this.words = null;
      this.moved = false;
      List<Layer> all = new ArrayList<>();
      if (!this.sheet.masking()) {
         for (Layer l : this.sheet.picked()) {
            if (l != this.sheet.layer() && !l.look.locked && l.look.adjust == null) {
               all.add(l);
            }
         }
      }

      // The one that is drawn on leads.
      all.add(0, this.sheet.now());
      this.floating = Floating.lift(this.sheet, all);
      if (this.floating == null) {
         this.say("Nothing on this layer");
      } else {
         this.floating.smooth = Math.max(this.sheet.w, this.sheet.h) > 128;
      }
   }

   /** A picture on a layer of its own, to be put in its place. */
   void photo(BufferedImage img) {
      this.endAll();
      if (img == null) {
         this.say("Could not open this picture");
      } else if (!this.sheet.room()) {
         this.say("No room for another layer");
      } else {
         this.sheet.add(new Layer(this.sheet.w, this.sheet.h, Lang.t("Photo")), this.sheet.at + 1);
         this.words = null;
         this.before = this.tool;
         this.tool = Tool.MOVE;
         this.chipsAt = 0.0F;
         float k = Math.min(1.0F, Math.min((float)this.sheet.w / img.getWidth(), (float)this.sheet.h / img.getHeight()));
         float w = img.getWidth() * k;
         float h = img.getHeight() * k;
         float x = Math.round((this.sheet.w - w) * 0.5F);
         float y = Math.round((this.sheet.h - h) * 0.5F);
         this.floating = Floating.of(this.sheet, img, x, y, x + w, y + h);
         this.floating.smooth = Math.max(this.sheet.w, this.sheet.h) > 128;
         this.moved = true;
         this.bump();
      }
   }

   void rewriteLayer() {
      this.endFloating();
      this.tool = Tool.TEXT;
      this.text();
   }

   /** The text of this layer, or a new one. */
   void text() {
      this.sheet.onMask = false;
      if (this.floating == null && this.sheet.layer().look.words != null) {
         if (this.may()) {
            this.again();
         }
      } else {
         this.write();
      }
   }

   private BufferedImage letters() {
      return Faces.write(this.os, this.words, this.face, this.thick, this.rim, this.kept.color, this.kept.second);
   }

   /** What was written on the layer can be changed once more. */
   private void again() {
      Words w = this.sheet.layer().look.words;
      this.words = w.text;
      this.face = w.face;
      this.thick = w.thick;
      this.rim = w.rim;
      this.kept.color = w.color;
      this.kept.second = w.second;
      this.floating = Floating.again(this.sheet, this.letters(), w.at);
      this.floating.smooth = w.smooth;
      this.moved = false;
      this.chipsAt = 0.0F;
      this.bump();
   }

   private Words written() {
      if (this.words == null) {
         return null;
      }

      Words w = new Words();
      w.text = this.words;
      w.face = this.face;
      w.thick = this.thick;
      w.rim = this.rim;
      w.color = this.kept.color;
      w.second = this.kept.second;
      w.smooth = this.floating.smooth;
      w.at = this.floating.copy();
      return w;
   }

   private void write() {
      this.os.ask("Text", "What to write", this.words == null ? "" : this.words, s -> {
         String t = s.strip();
         if (t.isEmpty()) {
            if (this.floating == null) {
               this.take(Tool.BRUSH);
            }
         } else if (this.floating != null && this.words != null) {
            this.words = t;
            this.rewrite();
         } else if (!this.sheet.room()) {
            this.say("No room for another layer");
         } else {
            this.sheet.add(new Layer(this.sheet.w, this.sheet.h, t.length() > 18 ? t.substring(0, t.offsetByCodePoints(0, Math.min(16, t.codePointCount(0, t.length())))) : t), this.sheet.at + 1);
            this.words = t;
            BufferedImage img = this.letters();
            float k = Math.min(this.sheet.w * 0.7F / img.getWidth(), this.sheet.h * 0.3F / img.getHeight());
            float w = img.getWidth() * k;
            float h = img.getHeight() * k;
            float x = (this.sheet.w - w) * 0.5F;
            float y = (this.sheet.h - h) * 0.5F;
            this.floating = Floating.of(this.sheet, img, x, y, x + w, y + h);
            this.moved = true;
         }

         this.bump();
      });
   }

   /** The same words with another look stay as high as they were. */
   private void rewrite() {
      Floating f = this.floating;
      if (f == null || this.words == null) {
         return;
      }

      float was = f.aspect();
      f.picture(this.letters());
      this.moved = true;
      float k = f.aspect() / was;
      for (int i = 0; i < 4; i += 3) {
         float[] a = f.at[i];
         float[] b = f.at[i == 0 ? 1 : 2];
         b[0] = a[0] + (b[0] - a[0]) * k;
         b[1] = a[1] + (b[1] - a[1]) * k;
      }

      f.show();
      this.bump();
   }

   void endFloating() {
      Floating f = this.floating;
      if (f != null) {
         Words w = this.written();
         this.floating = null;
         this.words = null;
         if (f.own) {
            // The layer is new: one step takes both away.
            f.tiles.layer.rev++;
            f.tiles.layer.look.words = w;
            this.stepped();
         } else if (this.moved) {
            List<Object[]> made = new ArrayList<>();
            for (Tiles t : f.kept()) {
               made.add(new Object[]{t == f.tiles ? w : null, this.sheet.chosen == null ? this.follow(f, t) : null});
            }

            this.sheet.as("Move").done(f.kept(), made);
            if (this.sheet.chosen != null && w == null) {
               // What was chosen is somewhere else now.
               this.sheet.chosen = null;
               this.sheet.chosenRev++;
            }

            this.stepped();
         } else {
            f.drop();
         }

         if (this.tool == Tool.MOVE || this.tool == Tool.TEXT) {
            this.tool = this.before == Tool.MOVE || this.before == Tool.TEXT ? Tool.BRUSH : this.before;
            this.chipsAt = 0.0F;
         }

         this.bump();
      }
   }

   /** A line that can be changed later goes along with what was moved, if that was not bent; else null. */
   private Bezier follow(Floating f, Tiles t) {
      Bezier b = t.layer.look.curve;
      AffineTransform way = b == null ? null : f.way();
      if (way == null) {
         return null;
      }

      Bezier to = b.put(way);
      if (t == f.tiles && !this.sheet.masking()) {
         // Drawn anew it is as sharp as before.
         Brush k = this.kept.brush(to.brush);
         this.sheet.redraw(Bezier.draw(this.sheet, t, to, k.paints() ? k : Brush.of("Felt Tip")));
      }

      return to;
   }

   private void dropFloating() {
      Floating f = this.floating;
      if (f != null) {
         f.drop();
         this.floating = null;
         this.words = null;
         if (f.own) {
            this.sheet.undo();
         }

         if (this.tool == Tool.MOVE || this.tool == Tool.TEXT) {
            this.tool = this.before == Tool.MOVE || this.before == Tool.TEXT ? Tool.BRUSH : this.before;
         }

         this.chipsAt = 0.0F;
         this.bump();
      }
   }

   void endAll() {
      if (this.stroke != null) {
         this.endStroke();
      }

      if (this.shaped != null || this.poured != null) {
         this.endShape();
      }

      if (this.chooser.busy() || this.chooser.corners()) {
         this.chooser.stop();
      }

      this.start = null;
      this.end = null;
      this.pen.done();
      this.endFloating();
   }

   // ------------------------------------------------------------ filling

   /** Lays color where the mask is. */
   private void pour(byte[] m) {
      Wet wet = this.sheet.wet();
      wet.clear();
      wet.fresh.clear();
      for (int i = 0; i < m.length; i++) {
         wet.a[i] = (m[i] & 255) / 255.0F;
      }

      wet.touch(0, 0, this.sheet.w, this.sheet.h);
      Tiles t = new Tiles(this.sheet.now());
      this.sheet.redraw(wet.lay(this.sheet, t, this.ink(this.tone)));
      wet.clear();
      this.sheet.done(t);
      this.kept.used(this.kept.color);
      this.stepped();
   }

   private Wet.Ink ink(Tone tone) {
      Wet.Ink ink = new Wet.Ink();
      ink.color = this.kept.color;
      ink.tone = tone;
      ink.toneSize = this.toneSize;
      ink.opacity = this.tool == Tool.SHAPE || this.tool == Tool.GRADIENT ? this.brush.opacity : 1.0F;
      return ink;
   }

   /** What is looked at to choose by color: all of the picture, or this layer. */
   int[] seenPixels() {
      return this.allLayers ? Layer.pixels(this.sheet.whole(false)) : this.sheet.now().px();
   }

   byte[] area(float[] p, boolean all, boolean everywhere) {
      int x = (int)Math.floor(p[0]);
      int y = (int)Math.floor(p[1]);
      if (x < 0 || y < 0 || x >= this.sheet.w || y >= this.sheet.h) {
         return null;
      }

      // Lines that are there for it say where an area ends, whatever else is drawn.
      int[] lines = this.tool == Tool.FILL && !everywhere ? this.sheet.lines() : null;
      int[] px = lines != null ? lines : all ? Layer.pixels(this.sheet.whole(false)) : this.sheet.now().px();
      return everywhere ? Flood.same(px, px[y * this.sheet.w + x], this.like) : Flood.area(px, this.sheet.w, this.sheet.h, x, y, this.like, this.gap);
   }

   private void fillAt(float[] p) {
      if (!this.may()) {
         return;
      }

      byte[] m = this.area(p, this.allLayers, this.fillBy == 1);
      if (m != null) {
         boolean tiny = Math.max(this.sheet.w, this.sheet.h) <= 128;
         m = Flood.grow(m, this.sheet.w, this.sheet.h, tiny ? 0 : this.more);
         this.pour(m);
      }
   }

   // ------------------------------------------------------------ shapes

   private void shape() {
      boolean around = this.tool == Tool.FILL;
      Figure figure = around ? Figure.FREE : this.figure;
      float x1 = this.end[0];
      float y1 = this.end[1];
      if (this.even && figure != Figure.FREE) {
         float dx = x1 - this.start[0];
         float dy = y1 - this.start[1];
         if (figure == Figure.LINE || figure == Figure.ARROW) {
            double a = Math.round(Math.atan2(dy, dx) / Math.PI * 12.0) * Math.PI / 12.0;
            double l = dx * Math.cos(a) + dy * Math.sin(a);
            x1 = (float)(this.start[0] + Math.cos(a) * l);
            y1 = (float)(this.start[1] + Math.sin(a) * l);
         } else {
            float s = Math.max(Math.abs(dx), Math.abs(dy));
            x1 = this.start[0] + (dx < 0.0F ? -s : s);
            y1 = this.start[1] + (dy < 0.0F ? -s : s);
         }
      }

      Shape s = figure.shape(this.start[0], this.start[1], x1, y1, this.trail);
      if (around || this.filled && !figure.thin()) {
         Wet wet = this.sheet.wet();
         if (this.poured == null) {
            wet.clear();
            wet.fresh.clear();
            this.poured = new Tiles(this.sheet.now());
         } else {
            wet.clear();
         }

         Wet.Ink ink = this.ink(this.tone);
         Figure.fill(wet, s);
         this.sheet.redraw(wet.lay(this.sheet, this.poured, ink));
      } else {
         Area was = this.shaped == null ? null : this.shaped.cancel();
         Brush b = this.brush.paints() ? this.brush : Brush.of("Felt Tip");
         this.shaped = new Stroke(this.sheet, b, new Guide(), this.brush.size, this.brush.opacity, this.kept.color, false, 5L);
         for (List<float[]> l : Figure.trace(s)) {
            this.shaped.path(l);
         }

         Area now = this.shaped.lay();
         this.sheet.redraw(was == null ? now : was.add(now));
      }
   }

   private void endShape() {
      Tiles t = this.shaped != null ? this.shaped.tiles() : this.poured;
      this.shaped = null;
      this.poured = null;
      this.sheet.wet().clear();
      this.sheet.done(t);
      this.kept.used(this.kept.color);
      this.stepped();
   }

   private void gradient(boolean last) {
      if (!last && (long)this.sheet.w * this.sheet.h > 1_300_000L) {
         return;
      }

      Wet wet = this.sheet.wet();
      if (this.poured == null) {
         wet.clear();
         wet.fresh.clear();
         this.poured = new Tiles(this.sheet.now());
      }

      Wet.Ink ink = this.ink(Tone.FULL);
      ink.many = true;
      Flood.gradient(wet, this.start[0], this.start[1], this.end[0], this.end[1], this.kept.color, this.kept.second, this.toClear, this.ramp);
      this.sheet.redraw(wet.lay(this.sheet, this.poured, ink));
   }

   private void endStroke() {
      Stroke s = this.stroke;
      this.stroke = null;
      this.sheet.redraw(s.up((float)this.zoom));
      this.sheet.as(this.rubbed ? "Eraser" : this.brush.name).done(s.tiles());
      if (!this.rubbed && this.brush.paints()) {
         this.kept.used(this.kept.color);
      }

      this.stepped();
   }

   // ------------------------------------------------------------ the finger

   private void pick(float[] p, float x, float y) {
      int c;
      if (this.onBeside(x, y)) {
         float k = this.beside.getWidth() / this.besideW;
         c = this.beside.getRGB(Math.min(this.beside.getWidth() - 1, (int)((x - this.besideX) * k)), Math.max(0, Math.min(this.beside.getHeight() - 1, (int)((y - this.besideY) * k)))) | 0xFF000000;
      } else {
         c = this.sheet.color((int)Math.floor(p[0]), (int)Math.floor(p[1]), this.allLayers);
      }

      if (c >>> 24 > 0) {
         this.color(c);
      }
   }

   boolean secondaryClick() {
      if (this.ring.open()) {
         this.ring.close();
         return true;
      }

      if ((!this.panels.open() || this.full) && this.onTable(this.mouseX, this.mouseY) && this.stroke == null && this.start == null) {
         if (this.kept.keys.right == 0) {
            this.ring();
         } else if (this.kept.keys.right == 1) {
            this.pick(this.toPicture(this.mouseX, this.mouseY), this.mouseX, this.mouseY);
            this.bump();
         }

         return true;
      }

      return false;
   }

   private void ring() {
      this.ring.open(this.mouseX, this.mouseY, this.full ? this.fw : this.wide ? PhoneOS.LW : PhoneOS.W, this.full ? this.fh : this.wide ? PhoneOS.LH : PhoneOS.H);
   }

   /** The docked page that is there, or null. */
   private Panels dock(float x, float y) {
      if (!this.full || !this.studio.docks()) {
         return null;
      }

      return this.studio.color.over(x, y) ? this.studio.color : this.studio.layers.over(x, y) ? this.studio.layers : null;
   }

   private Panels held;

   /** The wheel of the mouse is pressed like a button. */
   void wheel(float x, float y, int step) {
      if (step == 0) {
         if (this.onTable(x, y) && this.stroke == null && this.start == null && !this.chooser.busy() && !this.panels.trying()) {
            this.wheeling = this.kept.keys.middle;
            this.panning = this.wheeling == 0;
            this.turning = this.wheeling == 1;
            this.turned = this.turn;
            this.lastX = x;
            this.lastY = y;
         }
      } else if (this.wheeling >= 0 && step == 1) {
         if (this.wheeling == 2) {
            this.zoomBy(Math.pow(1.008, this.lastY - y));
            this.lastY = y;
         } else {
            this.drag(x, y);
         }
      } else if (this.wheeling >= 0) {
         this.wheeling = -1;
         this.panning = false;
         this.turning = false;
      }

      this.bump();
   }

   boolean press(float x, float y) {
      this.lastX = x;
      this.lastY = y;
      this.mouseX = x;
      this.mouseY = y;
      this.grab = null;
      this.bump();
      if (this.ring.open()) {
         this.ring.press(x, y);
         return false;
      }

      if (this.panels.press(x, y)) {
         return true;
      }

      this.held = this.dock(x, y);
      if (this.held != null) {
         if (this.held == this.studio.layers) {
            // It belongs to the layer that was used until now.
            this.endAll();
         }

         return this.held.press(x, y);
      }

      for (Rectangle2D.Float l : this.lids) {
         if (l.contains(x, y)) {
            this.grab = this.touch.grabbed(x, y);
            if (this.grab != null) {
               this.grab.pull(x, y);
               return true;
            }

            this.touch.hits.press(x, y);
            return false;
         }
      }

      if (this.onBeside(x, y) && this.tool != Tool.PICK) {
         if (x > this.besideX + this.besideW - 34 && y < this.besideY + 34) {
            this.beside = null;
            return false;
         }

         this.besideHeld = 1;
         return true;
      }

      if (this.onTable(x, y)) {
         this.pressTable(x, y);
         return true;
      }

      this.grab = this.touch.grabbed(x, y);
      if (this.grab != null) {
         this.grab.pull(x, y);
         return true;
      }

      if (this.onChips(x, y)) {
         this.chipDrag = true;
         this.chipMoved = false;
         return true;
      }

      this.touch.hits.press(x, y);
      return false;
   }

   private void pressTable(float x, float y) {
      float[] p = this.toPicture(x, y);
      if (this.middle) {
         this.middle(p);
         return;
      }

      if (this.spin || this.twist) {
         this.turning = true;
         this.turned = this.turn;
         return;
      }

      if (this.space || this.tool == Tool.HAND) {
         this.panning = true;
         return;
      }

      if (this.floating != null) {
         this.pressFloating(x, y, p);
         return;
      }

      switch (this.tool) {
         case BRUSH, ERASER -> {
            if (this.cloning() && (this.sourcing || this.takesAway || this.source == null)) {
               this.source = p;
               this.away = null;
               this.sourcing = false;
               this.say("It copies from here: now draw somewhere else");
            } else if (this.may()) {
               float force = this.kept.force(this.os.penForce());
               this.rubbed = this.tool == Tool.ERASER || this.kept.pen && this.os.penRubs();
               Brush b = this.rubbed ? this.eraser : this.brush;
               this.stroke = new Stroke(this.sheet, b, this.guide, b.size, b.opacity, this.kept.color, this.rubbed, System.nanoTime());
               this.stroke.steady(this.kept.steady);
               this.stroke.pen(this.kept.penSize, this.kept.penFlow);
               this.stroke.force(force);
               if (this.cloning()) {
                  this.away = this.away == null ? new float[]{this.source[0] - p[0], this.source[1] - p[1]} : this.away;
                  this.stroke.from(this.away[0], this.away[1], this.allLayers && !this.sheet.masking() ? Layer.pixels(this.sheet.whole(true)) : null);
               }

               this.sheet.redraw(this.stroke.down(p[0], p[1]));
            }
         }
         case FILL -> {
            if (this.fillBy != 2) {
               this.fillAt(p);
            } else if (this.may()) {
               this.startAt(p);
            }
         }
         case PEN -> this.pen.press(p, this.zoom);
         case PICK -> {
            this.start = p;
            this.pick(p, x, y);
         }
         case MOVE -> this.lift();
         case TEXT -> this.text();
         case SELECT -> this.chooser.press(p);
         default -> {
            if (this.may()) {
               this.startAt(p);
            }
         }
      }
   }

   private void startAt(float[] p) {
      this.start = p;
      this.end = null;
      this.trail.clear();
      this.trail.add(p);
   }

   /** The next touch says where the middle of rulers and mirrors is. */
   void moveMiddle() {
      this.middle = true;
      this.say("Touch where the middle goes");
   }

   private void middle(float[] p) {
      this.guide.mx = Math.max(0.0F, Math.min(1.0F, p[0] / this.sheet.w));
      this.guide.my = Math.max(0.0F, Math.min(1.0F, p[1] / this.sheet.h));
      if (Math.abs(this.guide.mx - 0.5F) < 0.015F) {
         this.guide.mx = 0.5F;
      }

      if (Math.abs(this.guide.my - 0.5F) < 0.015F) {
         this.guide.my = 0.5F;
      }
   }

   void drag(float x, float y) {
      this.mouseX = x;
      this.mouseY = y;
      float dx = x - this.lastX;
      float dy = y - this.lastY;
      if (this.held != null ? this.held.drag(x, y) : this.panels.drag(x, y)) {
         this.lastX = x;
         this.lastY = y;
         this.bump();
         return;
      }

      float[] p = this.toPicture(x, y);
      if (this.besideHeld > 0) {
         this.besideX += dx;
         this.besideY += dy;
      } else if (this.grab != null) {
         this.grab.pull(x, y);
      } else if (this.chipDrag) {
         this.chipMoved |= Math.abs(dx) > 7.0F;
         if (!this.chipMoved) {
            return;
         }

         this.chipsAt = Math.max(0.0F, Math.min(this.chipsMost, this.chipsAt - dx));
      } else if (this.middle) {
         this.middle(p);
      } else if (this.turning) {
         double cx = this.vx + this.vw * 0.5;
         double cy = this.vy + this.vh * 0.5;
         this.turned += Math.IEEEremainder(Math.atan2(y - cy, x - cx) - Math.atan2(this.lastY - cy, this.lastX - cx), Math.PI * 2.0);
         // It stays a little where it is straight.
         double near = Math.round(this.turned / (Math.PI / 4.0)) * (Math.PI / 4.0);
         this.turnTo(Math.abs(this.turned - near) < 0.06 ? near : this.turned);
      } else if (this.panning) {
         float[] q = this.toPicture(this.lastX, this.lastY);
         this.midX -= p[0] - q[0];
         this.midY -= p[1] - q[1];
         this.keepNear();
      } else if (this.stroke != null) {
         this.stroke.force(this.kept.force(this.os.penForce()));
         this.sheet.redraw(this.stroke.move(p[0], p[1], (float)this.zoom));
      } else if (this.floating != null && this.handle >= 0) {
         this.dragFloating(x, y, p);
      } else if (this.chooser.busy()) {
         this.chooser.drag(p);
      } else if (this.pen.on()) {
         this.pen.drag(p, this.zoom);
      } else if (this.start != null) {
         if (this.tool == Tool.PICK) {
            this.pick(p, x, y);
         } else {
            this.end = p;
            float[] l = this.trail.get(this.trail.size() - 1);
            if (Math.hypot(p[0] - l[0], p[1] - l[1]) * this.zoom > 2.0) {
               this.trail.add(p);
            }

            if (this.tool == Tool.SHAPE || this.tool == Tool.FILL) {
               this.shape();
            } else if (this.tool == Tool.GRADIENT) {
               this.gradient(false);
            }
         }
      }

      this.lastX = x;
      this.lastY = y;
      if (this.stroke != null) {
         this.moves++;
      } else {
         this.bump();
      }
   }

   /** Counts what a stroke does: only the picture changes with it, nothing around it. */
   private int moves;

   void release(float x, float y) {
      this.bump();
      Panels dock = this.held;
      this.held = null;
      if (dock != null ? dock.release(x, y) : this.panels.release(x, y)) {
         return;
      }

      if (this.chipDrag && !this.chipMoved) {
         this.touch.hits.press(x, y);
      }

      this.chipDrag = false;
      this.besideHeld = 0;
      if (this.grab != null && this.grab.end() != null) {
         this.grab.end().run();
      }

      this.grab = null;
      this.middle = false;
      this.panning = false;
      this.turning = false;
      this.handle = -1;
      this.pen.release();
      if (this.stroke != null) {
         this.endStroke();
      } else if (this.chooser.busy()) {
         this.chooser.release();
      } else if (this.start != null) {
         boolean pulled = this.end != null && Math.hypot(this.end[0] - this.start[0], this.end[1] - this.start[1]) * this.zoom > 3.0;
         if (this.tool == Tool.PICK) {
            this.kept.used(this.kept.color);
            this.start = null;
            this.take(this.before);
         } else if (this.tool == Tool.GRADIENT && pulled) {
            this.gradient(true);
            this.endShape();
         } else if (this.shaped != null || this.poured != null) {
            this.endShape();
         }

         this.start = null;
         this.end = null;
      }
   }

   private void pressFloating(float x, float y, float[] p) {
      this.handle = -1;
      if (this.floating.net != null) {
         for (int i = 0; i < this.floating.net.length && this.handle < 0; i++) {
            float[] a = this.toScreen(this.floating.net[i][0], this.floating.net[i][1]);
            this.handle = Math.hypot(x - a[0], y - a[1]) < 18.0 ? 100 + i : -1;
         }

         this.handle = this.handle < 0 ? 10 : this.handle;
         this.heldAt = this.floating.copy();
         this.heldNet = new float[this.floating.net.length][];
         for (int i = 0; i < this.heldNet.length; i++) {
            this.heldNet[i] = this.floating.net[i].clone();
         }

         this.heldFrom = p;
         return;
      }

      float[] t = this.turner();
      if (Math.hypot(x - t[0], y - t[1]) < 24.0) {
         this.handle = 20;
      }

      for (int i = 0; i < 4 && this.handle < 0; i++) {
         float[] a = this.toScreen(this.floating.at[i][0], this.floating.at[i][1]);
         if (Math.hypot(x - a[0], y - a[1]) < 22.0) {
            this.handle = i;
         }
      }

      for (int i = 0; i < 4 && this.handle < 0 && !this.distort; i++) {
         float[] a = this.toScreen(this.floating.at[i][0], this.floating.at[i][1]);
         float[] b = this.toScreen(this.floating.at[(i + 1) % 4][0], this.floating.at[(i + 1) % 4][1]);
         if (Math.hypot(x - (a[0] + b[0]) * 0.5F, y - (a[1] + b[1]) * 0.5F) < 18.0) {
            this.handle = 4 + i;
         }
      }

      // Anywhere else it is moved: a small thing is hard to hit.
      this.handle = this.handle < 0 ? 10 : this.handle;
      this.heldAt = this.floating.copy();
      this.heldFrom = p;
   }

   private void dragFloating(float x, float y, float[] p) {
      Floating f = this.floating;
      float dx = p[0] - this.heldFrom[0];
      float dy = p[1] - this.heldFrom[1];
      float[][] h = this.heldAt;
      if (this.handle >= 100) {
         float[] a = this.heldNet[this.handle - 100];
         f.net[this.handle - 100] = new float[]{a[0] + dx, a[1] + dy};
      } else if (this.handle == 10) {
         // By whole pixels: nothing gets blurred by moving it.
         dx = Math.round(dx);
         dy = Math.round(dy);
         for (int i = 0; i < 4; i++) {
            f.at[i] = new float[]{h[i][0] + dx, h[i][1] + dy};
         }

         for (int i = 0; f.net != null && i < f.net.length; i++) {
            f.net[i] = new float[]{this.heldNet[i][0] + dx, this.heldNet[i][1] + dy};
         }
      } else if (this.handle == 20) {
         float cx = (h[0][0] + h[1][0] + h[2][0] + h[3][0]) * 0.25F;
         float cy = (h[0][1] + h[1][1] + h[2][1] + h[3][1]) * 0.25F;
         double a = Math.atan2(p[1] - cy, p[0] - cx) - Math.atan2(this.heldFrom[1] - cy, this.heldFrom[0] - cx);
         double now = Math.atan2(h[1][1] - h[0][1], h[1][0] - h[0][0]) + a;
         double near = Math.round(now / (Math.PI / 4.0)) * (Math.PI / 4.0);
         a += Math.abs(now - near) < 0.05 ? near - now : 0.0;
         f.at = h.clone();
         for (int i = 0; i < 4; i++) {
            f.at[i] = h[i].clone();
         }

         f.turn(a);
      } else if (this.distort) {
         f.at[this.handle] = new float[]{h[this.handle][0] + dx, h[this.handle][1] + dy};
      } else if (this.handle < 4) {
         // The corner across stays; along both sides, or the same for both.
         int o = (this.handle + 2) % 4;
         float[] u = {h[(this.handle + 3) % 4][0] - h[o][0], h[(this.handle + 3) % 4][1] - h[o][1]};
         float[] v = {h[(this.handle + 1) % 4][0] - h[o][0], h[(this.handle + 1) % 4][1] - h[o][1]};
         float det = u[0] * v[1] - u[1] * v[0];
         if (Math.abs(det) > 1.0E-3F) {
            float ax = h[this.handle][0] + dx - h[o][0];
            float ay = h[this.handle][1] + dy - h[o][1];
            float s = (ax * v[1] - ay * v[0]) / det;
            float t = (u[0] * ay - u[1] * ax) / det;
            if (!this.free) {
               float[] d = {u[0] + v[0], u[1] + v[1]};
               s = (ax * d[0] + ay * d[1]) / (d[0] * d[0] + d[1] * d[1]);
               t = s;
            }

            s = Math.abs(s) < 0.02F ? 0.02F : s;
            t = Math.abs(t) < 0.02F ? 0.02F : t;
            f.at[(this.handle + 3) % 4] = new float[]{h[o][0] + u[0] * s, h[o][1] + u[1] * s};
            f.at[(this.handle + 1) % 4] = new float[]{h[o][0] + v[0] * t, h[o][1] + v[1] * t};
            f.at[this.handle] = new float[]{h[o][0] + u[0] * s + v[0] * t, h[o][1] + u[1] * s + v[1] * t};
         }
      } else {
         // The middle of a side: only across.
         int a = this.handle - 4;
         int b = (a + 1) % 4;
         int c = (a + 2) % 4;
         int d = (a + 3) % 4;
         float[] out = {h[a][0] - h[d][0], h[a][1] - h[d][1]};
         float s = 1.0F + (dx * out[0] + dy * out[1]) / Math.max(1.0E-3F, out[0] * out[0] + out[1] * out[1]);
         s = Math.abs(s) < 0.02F ? 0.02F : s;
         f.at[a] = new float[]{h[d][0] + out[0] * s, h[d][1] + out[1] * s};
         f.at[b] = new float[]{h[c][0] + (h[b][0] - h[c][0]) * s, h[c][1] + (h[b][1] - h[c][1]) * s};
      }

      this.moved = true;
      f.show();
   }

   void scroll(float x, float y, double amount) {
      this.bump();
      if (this.ring.open()) {
         this.ring.close();
         return;
      }

      Panels dock = this.panels.open() && this.panels.over(x, y) ? null : this.dock(x, y);
      if (dock != null ? dock.scroll(x, y, amount) : this.panels.scroll(x, y, amount)) {
         return;
      }

      if (this.onBeside(x, y)) {
         this.besideW = (float)Math.max(90.0, Math.min(this.vw - 40.0, this.besideW * Math.pow(1.1, amount)));
      } else if (this.onTable(x, y)) {
         double by = Math.max(-4.0, Math.min(4.0, amount));
         int way = this.kept.keys.control() ? 0 : this.kept.keys.wheel;
         if (way == 1) {
            this.brushSize((float)Math.pow(1.12, by));
         } else if (way == 2) {
            float[] a = this.toPicture(0.0F, 0.0F);
            float[] b = this.toPicture(this.adds ? (float)by * 70.0F : 0.0F, this.adds ? 0.0F : (float)by * 70.0F);
            this.midX -= b[0] - a[0];
            this.midY -= b[1] - a[1];
            this.keepNear();
         } else {
            this.zoomTo(this.zoom * Math.pow(1.16, by), x, y);
         }
      } else if (this.onChips(x, y)) {
         this.chipsAt = Math.max(0.0F, Math.min(this.chipsMost, this.chipsAt - (float)amount * 60.0F));
      }
   }

   boolean back() {
      this.bump();
      if (this.ring.open()) {
         this.ring.close();
         return true;
      } else if (this.panels.back()) {
         return true;
      } else if (this.pen.on()) {
         this.pen.cancel();
         return true;
      } else if (this.chooser.corners()) {
         this.chooser.stop();
         return true;
      } else if (this.floating != null) {
         this.dropFloating();
         return true;
      } else if (this.middle) {
         this.middle = false;
         return true;
      } else if (this.spin) {
         this.spin = false;
         return true;
      } else if (this.full) {
         this.full(false);
         return true;
      }

      return false;
   }

   private static boolean walks(String name) {
      return name.length() == 1 && "WASD".contains(name);
   }

   /** The keys that are for this now, and not for the game. */
   int[] keys() {
      if (this.panels.waitsForKey()) {
         return Keys.labelled();
      } else if (this.panels.open() && !this.full) {
         return null;
      }

      Shortcuts k = this.kept.keys;
      boolean chooses = this.tool == Tool.SELECT || this.cloning();
      return java.util.Arrays.stream(Keys.labelled()).filter(key -> {
         String name = Keys.label(key);
         if (name == null) {
            return false;
         } else if (Shortcuts.modifier(key)) {
            return this.full || k.combined(name) || chooses && k.alone(name);
         } else if (walks(name)) {
            // On the phone one can still walk about.
            return this.full || k.any() && k.combined(name);
         }

         return k.alone(name) || k.any() && k.combined(name);
      }).toArray();
   }

   void held(int key, boolean down) {
      Shortcuts k = this.kept.keys;
      k.down(key, down);
      if (this.panels.waitsForKey()) {
         this.panels.key(key, down);
         this.bump();
         return;
      }

      Shortcuts.Act a = down ? k.act(key) : null;
      String name = Keys.label(key);
      for (Shortcuts.Act h : down ? a == null || !a.held() ? new Shortcuts.Act[0] : new Shortcuts.Act[]{a} : Shortcuts.Act.values()) {
         if (h.held() && k.of(h).equals(name)) {
            switch (h) {
               case PAN -> this.space = down;
               case TWIST -> this.twist = down;
               case ADD -> this.adds = down;
               default -> this.takesAway = down;
            }

            this.bump();
         }
      }

      if (a != null && !a.held() && this.stroke == null && this.start == null && !this.chooser.busy() && !this.panels.open()) {
         this.ring.close();
         this.act(a);
         this.bump();
      }
   }

   private void brushSize(float k) {
      if (this.tool == Tool.SELECT) {
         this.chooser.size = Math.max(2.0F, Math.min(500.0F, this.chooser.size * k));
         return;
      } else if (this.pen.on()) {
         this.pen.change(l -> l.size = Math.max(1.0F, Math.min(500.0F, l.size * k)), false);
         return;
      }

      Brush b = this.hand();
      b.size = Math.max(1.0F, Math.min(500.0F, b.size < 6.0F ? b.size + (k > 1.0F ? 1.0F : -1.0F) : Math.round(b.size * k)));
      this.kept.tune(b);
   }

   void act(Shortcuts.Act a) {
      Sheet s = this.sheet;
      switch (a) {
         case BRUSH, ERASER, FILL, GRADIENT, PICK, SELECT, MOVE, SHAPE, PEN, TEXT, HAND -> this.take(Tool.valueOf(a.name()));
         case UNDO -> this.undo();
         case REDO -> this.redo();
         case SWAP -> this.swapColors();
         case SMALLER -> this.brushSize(1.0F / 1.18F);
         case LARGER -> this.brushSize(1.18F);
         case DELETE -> {
            if (this.pen.on()) {
               this.pen.without();
            } else if (this.floating == null && s.chosen != null) {
               this.clear();
            }
         }
         case NONE -> {
            if (s.chosen != null) {
               this.choose(null);
            }
         }
         case INVERT -> {
            if (s.chosen != null) {
               this.choose(Flood.other(s.chosen, s.w * s.h));
            }
         }
         case BARE -> {
            if (this.full) {
               this.studio.bare = !this.studio.bare;
            }
         }
         case FULL -> this.full(!this.full);
         case ONE -> this.one();
         case FIT -> this.fit();
         case CLOSER -> this.zoomBy(1.25);
         case FARTHER -> this.zoomBy(1.0 / 1.25);
         case LEFT -> this.turnBy(-15.0);
         case RIGHT -> this.turnBy(15.0);
         case UPRIGHT -> this.turnTo(0.0);
         case RING -> {
            if (this.onTable(this.mouseX, this.mouseY)) {
               this.ring();
            }
         }
         case NEW -> {
            this.endAll();
            this.newLayer();
         }
         case ABOVE, BELOW -> {
            int to = s.at + (a == Shortcuts.Act.ABOVE ? 1 : -1);
            if (to >= 0 && to < s.layers.size()) {
               this.endAll();
               s.also.clear();
               s.onMask = false;
               s.at = to;
               this.say(LayersPage.name(s.layer()));
            }
         }
         case EYE -> {
            this.endAll();
            Layer.Look l = s.layer().look;
            s.as("Eye").change(() -> l.visible = !l.visible);
            this.stepped();
         }
         default -> {
         }
      }
   }

   int stateHash() {
      int docks = this.full ? this.studio.color.stateHash() * 7 + this.studio.layers.stateHash() : 0;
      return (((this.changes * 31 + this.moves) * 31 + this.sheet.rev) * 31 + this.sheet.chosenRev) * 31 + this.panels.stateHash() + this.savesDone + docks;
   }
}
