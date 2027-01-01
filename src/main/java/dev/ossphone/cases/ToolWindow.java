package dev.ossphone.cases;

import dev.ossphone.os.Icons;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.IntConsumer;

/**
 * What the windows for cases and for headphones have in common: a panel with tools at the right, smaller pieces elsewhere,
 * and what such tools are made of. All of it runs on the game's own thread; only the painting is done on another one
 * ({@link Pane}).
 */
public abstract class ToolWindow {
   protected static final float SIDE = 308.0F;
   protected static final float IN = 14.0F;
   protected static final float WIDE = SIDE - 4.0F * IN;
   protected static final Color GLASS = new Color(24, 25, 31, 244);
   protected static final Color LINE = new Color(255, 255, 255, 20);
   protected static final Color CARD = new Color(255, 255, 255, 15);
   protected static final Color FIELD = new Color(255, 255, 255, 24);
   protected static final Color HOVER = new Color(255, 255, 255, 22);
   protected static final Color TEXT = new Color(245, 246, 250);
   protected static final Color SOFT = new Color(235, 236, 245, 158);
   protected static final Color BLUE = new Color(10, 132, 255);
   private static final float[] SEVENTHS = {0, 1 / 6F, 2 / 6F, 3 / 6F, 4 / 6F, 5 / 6F, 1};
   protected static final Graphics2D RULER = Art.graphics(Art.canvas(1, 1));
   protected static final Icons.Glyph UNDO = arrow(true);
   protected static final Icons.Glyph REDO = arrow(false);

   private final String name;
   private final Color faint;
   protected final Pane panel = new Pane();
   protected final Pane corner = new Pane();
   protected final List<Pane> panes;
   private final Map<Pane, Page> pages = new IdentityHashMap<>();
   private volatile boolean open = true;
   protected boolean closed;
   protected float w = 1100.0F;
   protected float h = 640.0F;
   private float scale = 1.0F;

   /** @param between what there is besides the panel and the corner */
   protected ToolWindow(String name, Color faint, Pane... between) {
      this.name = name;
      this.faint = faint;
      List<Pane> all = new ArrayList<>(List.of(this.panel));
      Collections.addAll(all, between);
      all.add(this.corner);
      this.panes = List.copyOf(all);
   }

   protected void start() {
      Thread t = new Thread(this::paint, "OSS Phone " + this.name + " window");
      t.setDaemon(true);
      t.setPriority(Thread.NORM_PRIORITY - 1);
      t.start();
   }

   /** Puts on the page what is on this pane, and says where the pane is. */
   protected abstract void lay(Pane p, Page page);

   /** What the panel shows: each has its own place to be scrolled to. */
   protected abstract String place();

   /** Something is clicked that changes the look. */
   protected abstract void act(Runnable then);

   /** The same while something is pulled along; the first time when the button goes down. */
   protected abstract void pull(Runnable then, boolean first);

   private void paint() {
      while (this.open) {
         boolean any = false;
         for (Pane p : this.panes) {
            try {
               any |= p.paint();
            } catch (RuntimeException | LinkageError | OutOfMemoryError e) {
               dev.ossphone.comms.Comms.LOGGER.error("OSS Phone: could not paint the {} window", this.name, e);
            }
         }

         if (!any) {
            synchronized (this.panes) {
               try {
                  this.panes.wait(200L);
               } catch (InterruptedException e) {
                  return;
               }
            }
         }
      }
   }

   public List<Pane> panes() {
      return this.panes;
   }

   /** The player is done. */
   public boolean closed() {
      return this.closed;
   }

   /** The window goes away. */
   public void close() {
      this.open = false;
   }

   // ------------------------------------------------------------ the size of the window, and each picture

   /** The window's own units for so many pixels: about the same size to the eye on every screen. */
   static float scaleFor(int pixelsWide, int pixelsHigh) {
      return Math.max(0.5F, Math.min(pixelsWide / 1010.0F, pixelsHigh / 590.0F));
   }

   public void size(int pixelsWide, int pixelsHigh) {
      float s = scaleFor(pixelsWide, pixelsHigh);
      float nw = pixelsWide / s;
      float nh = pixelsHigh / s;
      if (s != this.scale || nw != this.w || nh != this.h) {
         this.scale = s;
         this.w = nw;
         this.h = nh;
         this.all();
      }
   }

   public float scale() {
      return this.scale;
   }

   public float width() {
      return this.w;
   }

   public float height() {
      return this.h;
   }

   protected void all() {
      this.panes.forEach(p -> p.dirty = true);
   }

   protected void layout() {
      boolean any = false;
      for (Pane p : this.panes) {
         if (p.dirty) {
            p.dirty = false;
            Page page = new Page(p);
            this.lay(p, page);
            this.pages.put(p, page);
            p.put(page.ops, this.scale);
            any = true;
         }
      }

      if (any) {
         synchronized (this.panes) {
            this.panes.notifyAll();
         }
      }
   }

   // ------------------------------------------------------------ what moves in the panel

   protected final Folds folds = new Folds();
   protected final Map<String, Float> scrolls = new HashMap<>();
   protected float longest;
   protected float slide;

   protected float scrolled() {
      return this.scrolls.getOrDefault(this.place(), 0.0F);
   }

   protected void glide(double dt) {
      if (this.slide != 0.0F) {
         this.slide *= (float)Math.exp(-dt * 16.0);
         this.slide = Math.abs(this.slide) < 0.4F ? 0.0F : this.slide;
         this.panel.dirty = true;
      }

      if (this.folds.frame(dt)) {
         this.scrolls.put(this.place(), this.folds.scroll(this.scrolled(), this.longest, dt));
         this.panel.dirty = true;
      }
   }

   // ------------------------------------------------------------ what can be pressed

   protected interface Drag {
      /** first: the button just went down. Where in the thing, 0 to 1. */
      void at(float x, float y, boolean first);
   }

   protected record Hit(String id, float x, float y, float w, float h, Runnable click, Drag drag) {
      public boolean has(float px, float py) {
         return px >= this.x && py >= this.y && px < this.x + this.w && py < this.y + this.h;
      }

      /** The mouse is there in the window while this is held. */
      public void pull(Pane on, float px, float py, boolean first) {
         this.drag.at((px - on.x - this.x) / this.w, (py - on.y - this.y) / this.h, first);
      }
   }

   protected static final class Page {
      public final Pane pane;
      public final List<Consumer<Graphics2D>> ops = new ArrayList<>();
      public final List<Hit> hits = new ArrayList<>();
      public float y;
      /** Between these heights things can be pressed: the rest is scrolled away. */
      public float top = -1.0E6F;
      public float bottom = 1.0E6F;

      public Page(Pane pane) {
         this.pane = pane;
      }

      public void op(Consumer<Graphics2D> op) {
         this.ops.add(op);
      }

      public void hit(String id, float x, float y, float w, float h, Runnable click, Drag drag) {
         float a = Math.max(y, this.top);
         float b = Math.min(y + h, this.bottom);
         if (b > a) {
            // A slider half scrolled away still counts from its own edge.
            this.hits.add(new Hit(id, x, drag != null ? y : a, w, drag != null ? h : b - a, click, drag));
         }
      }

      public void fill(float x, float y, float w, float h, float r, Color c) {
         this.op(g -> {
            g.setColor(c);
            g.fill(Ui.round(x, y, w, h, r));
         });
      }

      public void ring(float x, float y, float w, float h, float r, float wide, Color c) {
         this.op(g -> {
            g.setColor(c);
            g.setStroke(new BasicStroke(wide));
            g.draw(Ui.round(x, y, w, h, r));
         });
      }

      public void text(Font f, Color c, String s, float x, float y) {
         this.op(g -> Ui.text(g, f, c, s, x, y));
      }

      public void center(Font f, Color c, String s, float x, float y) {
         this.op(g -> Ui.center(g, f, c, s, x, y));
      }

      public void right(Font f, Color c, String s, float x, float y) {
         this.op(g -> Ui.right(g, f, c, s, x, y));
      }

      public void picture(BufferedImage p, float x, float y, float size) {
         this.op(g -> draw(g, p, x, y, size));
      }
   }

   protected String hot = "";
   protected Hit held;
   protected Pane heldPane;
   protected boolean down;

   protected boolean hot(String id) {
      return this.hot.equals(id) && (this.held == null || this.held.id.equals(id));
   }

   /** Whether the mouse is over this pane, pressed or not. */
   protected boolean over(Pane p, float x, float y) {
      return this.pages.containsKey(p) && x >= p.x && y >= p.y && x < p.x + p.w && y < p.y + p.h;
   }

   protected Hit hitAt(Pane p, float x, float y) {
      Page q = this.pages.get(p);
      Hit out = null;
      if (q != null) {
         for (Hit k : q.hits) {
            if (k.has(x - p.x, y - p.y)) {
               out = k;
            }
         }
      }

      return out;
   }

   /** The middle of something that can be pressed, or null; for tests. */
   public float[] find(String id) {
      this.layout();
      for (Map.Entry<Pane, Page> e : this.pages.entrySet()) {
         for (Hit k : e.getValue().hits) {
            if (k.id.equals(id)) {
               return new float[]{e.getKey().x + k.x + k.w * 0.5F, e.getKey().y + k.y + k.h * 0.5F};
            }
         }
      }

      return null;
   }

   // ------------------------------------------------------------ letters and small pieces

   protected static Font plain(float s) {
      return PhoneOS.FONTS.system().thai(s);
   }

   protected static Font bold(float s) {
      return PhoneOS.FONTS.system().thaiBold(s);
   }

   protected static void draw(Graphics2D g, BufferedImage p, float x, float y, float size) {
      java.awt.geom.AffineTransform at = java.awt.geom.AffineTransform.getTranslateInstance(x, y);
      at.scale(size / p.getWidth(), size / p.getWidth());
      g.drawImage(p, at, null);
   }

   private static Icons.Glyph arrow(boolean back) {
      return (g, cx, cy, size, c) -> {
         float d = back ? 1.0F : -1.0F;
         g.setColor(c);
         g.setStroke(new BasicStroke(size * 0.1F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
         Path2D.Float p = new Path2D.Float();
         p.moveTo(cx - d * size * 0.1F, cy - size * 0.38F);
         p.lineTo(cx - d * size * 0.36F, cy - size * 0.14F);
         p.lineTo(cx - d * size * 0.1F, cy + size * 0.1F);
         p.moveTo(cx - d * size * 0.32F, cy - size * 0.14F);
         p.lineTo(cx + d * size * 0.1F, cy - size * 0.14F);
         p.curveTo(cx + d * size * 0.44F, cy - size * 0.14F, cx + d * size * 0.44F, cy + size * 0.34F, cx + d * size * 0.1F, cy + size * 0.34F);
         p.lineTo(cx - d * size * 0.12F, cy + size * 0.34F);
         g.draw(p);
      };
   }

   protected void label(Page p, String s, String right) {
      p.text(bold(12.5F), SOFT, s, 2.0F * IN, p.y + 12.0F);
      if (right != null) {
         p.right(plain(12.5F), this.faint, right, SIDE - 2.0F * IN, p.y + 12.0F);
      }

      p.y += 20.0F;
   }

   /** What few people need, under a line that opens it. */
   protected void fold(Page p, String id, String name, Runnable inside) {
      float y = p.y;
      float t = this.folds.part(id);
      p.fill(IN, y, SIDE - 2.0F * IN, 38.0F, 13.0F, this.hot("fold " + id) ? new Color(255, 255, 255, 30) : CARD);
      p.text(bold(13.0F), SOFT, name, 2.0F * IN, y + 24.0F);
      p.op(g -> {
         java.awt.geom.AffineTransform was = g.getTransform();
         g.translate(SIDE - 2.0F * IN - 6.0F, y + 19.0F);
         g.rotate(t * Math.PI * 0.5);
         Icons.CHEVRON_RIGHT.draw(g, 0.0F, 0.0F, 12.0F, SOFT);
         g.setTransform(was);
      });
      p.hit("fold " + id, IN, y, SIDE - 2.0F * IN, 38.0F, () -> {
         this.folds.turn(id);
         this.folds.show(id, y - p.top + this.scrolled());
         this.panel.dirty = true;
      }, null);
      p.y += 46.0F;
      if (t <= 0.0F) {
         return;
      }

      float from = p.y;
      int at = p.ops.size();
      int hits = p.hits.size();
      inside.run();
      float high = (p.y - from) * t;
      p.y = from + high;
      if (t < 1.0F) {
         // Nothing is pressed while it opens.
         p.hits.subList(hits, p.hits.size()).clear();
         Shape[] was = new Shape[1];
         p.ops.add(at, g -> {
            was[0] = g.getClip();
            g.clip(new Rectangle2D.Float(0.0F, from, SIDE, high));
         });
         p.op(g -> g.setClip(was[0]));
      }
   }

   protected void card(Page p, Runnable inside) {
      float from = p.y;
      int at = p.ops.size();
      p.y += 12.0F;
      inside.run();
      p.y += 12.0F;
      float to = p.y;
      p.ops.add(at, g -> {
         g.setColor(CARD);
         g.fill(Ui.round(IN, from, SIDE - 2.0F * IN, to - from, 16.0F));
      });
      p.y += 10.0F;
   }

   /** @param part how far along it is, 0 to 1, and what is done with that when it is pulled */
   protected void slider(Page p, String name, double part, String shown, DoubleConsumer then) {
      p.text(bold(12.5F), SOFT, name, 2.0F * IN, p.y + 12.0F);
      p.right(bold(12.5F), TEXT, shown, SIDE - 2.0F * IN, p.y + 12.0F);
      float x = 2.0F * IN;
      float y = p.y + 29.0F;
      float t = (float)Math.max(0.0, Math.min(1.0, part));
      boolean on = this.hot("slide " + name) || this.held != null && this.held.id.equals("slide " + name);
      p.op(g -> {
         float at = x + 9.0F + (WIDE - 18.0F) * t;
         g.setColor(FIELD);
         g.fill(Ui.round(x, y - 2.5F, WIDE, 5.0F, 2.5F));
         g.setColor(BLUE);
         g.fill(Ui.round(x, y - 2.5F, at - x, 5.0F, 2.5F));
         g.setColor(new Color(0, 0, 0, 70));
         g.fill(new Ellipse2D.Float(at - 9.5F, y - 8.0F, 19.0F, 19.0F));
         g.setColor(Color.WHITE);
         float r = on ? 9.5F : 8.5F;
         g.fill(new Ellipse2D.Float(at - r, y - r, r * 2.0F, r * 2.0F));
      });
      p.hit("slide " + name, x, y - 12.0F, WIDE, 24.0F, null, (fx, fy, first) -> this.pull(() -> then.accept(Math.max(0.0, Math.min(1.0, (fx * WIDE - 9.0F) / (WIDE - 18.0F)))), first));
      p.y += 41.0F;
   }

   protected void toggle(Page p, String name, String hint, boolean on, Runnable then) {
      float y = p.y;
      p.text(bold(13.0F), TEXT, name, 2.0F * IN, y + (hint == null ? 18.0F : 13.0F));
      if (hint != null) {
         p.text(plain(11.5F), this.faint, hint, 2.0F * IN, y + 28.0F);
      }

      p.op(g -> {
         float x = SIDE - 2.0F * IN - 42.0F;
         float top = y + (hint == null ? 1.0F : 4.0F);
         g.setColor(on ? new Color(48, 209, 88) : new Color(255, 255, 255, 46));
         g.fill(Ui.round(x, top, 42.0F, 25.0F, 12.5F));
         g.setColor(Color.WHITE);
         g.fill(new Ellipse2D.Float(x + (on ? 19.0F : 2.0F), top + 2.0F, 21.0F, 21.0F));
      });
      p.hit("toggle " + name, 2.0F * IN, y, WIDE, hint == null ? 27.0F : 34.0F, () -> this.act(then), null);
      p.y += hint == null ? 27.0F : 34.0F;
   }

   // ------------------------------------------------------------ any color

   /** The color that is being mixed, or null: only one at a time. */
   protected String mixing;
   protected final float[] mixed = new float[3];

   protected void open(String id, int color) {
      this.mixing = id.equals(this.mixing) ? null : id;
      Color.RGBtoHSB(color >> 16 & 255, color >> 8 & 255, color & 255, this.mixed);
      this.panel.dirty = true;
   }

   /** Every color there is, while this one is being mixed. */
   protected void mixer(Page p, String name, int now, float high, float knob, IntConsumer then) {
      if (!name.equals(this.mixing)) {
         return;
      }

      p.y += 12.0F;
      float x = 2.0F * IN;
      float y = p.y;
      float hue = this.mixed[0];
      float sat = this.mixed[1];
      float bright = this.mixed[2];
      p.op(g -> {
         Shape s = Ui.round(x, y, WIDE, high, 10.0F);
         g.setColor(Color.getHSBColor(hue, 1.0F, 1.0F));
         g.fill(s);
         g.setPaint(new GradientPaint(x, 0, Color.WHITE, x + WIDE, 0, new Color(255, 255, 255, 0)));
         g.fill(s);
         g.setPaint(new GradientPaint(0, y, new Color(0, 0, 0, 0), 0, y + high, Color.BLACK));
         g.fill(s);
         g.setPaint(new LinearGradientPaint(x, 0, x + WIDE, 0, SEVENTHS, new Color[]{Color.RED, Color.YELLOW, Color.GREEN, Color.CYAN, Color.BLUE, Color.MAGENTA, Color.RED}));
         g.fill(Ui.round(x, y + high + 10.0F, WIDE, 14.0F, 7.0F));
         knob(g, x + 8.0F + (WIDE - 16.0F) * sat, y + 8.0F + (high - 16.0F) * (1.0F - bright), knob, new Color(now));
         knob(g, x + 7.0F + (WIDE - 14.0F) * hue, y + high + 17.0F, 8.0F, Color.getHSBColor(hue, 1.0F, 1.0F));
      });
      p.hit("mix " + name, x, y, WIDE, high, null, (fx, fy, first) -> this.pull(() -> {
         this.mixed[1] = Math.max(0.0F, Math.min(1.0F, (fx * WIDE - 8.0F) / (WIDE - 16.0F)));
         this.mixed[2] = 1.0F - Math.max(0.0F, Math.min(1.0F, (fy * high - 8.0F) / (high - 16.0F)));
         then.accept(this.mix());
      }, first));
      p.hit("hue " + name, x, y + high + 5.0F, WIDE, 24.0F, null, (fx, fy, first) -> this.pull(() -> {
         this.mixed[0] = Math.max(0.0F, Math.min(0.999F, (fx * WIDE - 7.0F) / (WIDE - 14.0F)));
         then.accept(this.mix());
      }, first));
      p.y += high + 24.0F;
   }

   private int mix() {
      return Color.HSBtoRGB(this.mixed[0], this.mixed[1], this.mixed[2]) & 0xFFFFFF;
   }

   private static void knob(Graphics2D g, float x, float y, float r, Color c) {
      g.setColor(new Color(0, 0, 0, 80));
      g.fill(new Ellipse2D.Float(x - r - 1.0F, y - r, r * 2.0F + 2.0F, r * 2.0F + 2.0F));
      g.setColor(Color.WHITE);
      g.fill(new Ellipse2D.Float(x - r, y - r, r * 2.0F, r * 2.0F));
      g.setColor(c);
      g.fill(new Ellipse2D.Float(x - r + 2.0F, y - r + 2.0F, r * 2.0F - 4.0F, r * 2.0F - 4.0F));
   }
}
