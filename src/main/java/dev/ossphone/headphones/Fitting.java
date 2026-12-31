package dev.ossphone.headphones;

import dev.ossphone.os.Lang;
import dev.ossphone.cases.Art;
import dev.ossphone.cases.Pane;
import dev.ossphone.music.NowPlaying;
import dev.ossphone.os.Icons;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import dev.ossphone.render.FitCam;
import dev.ossphone.render.HeadRender;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.Shape;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.IntConsumer;
import org.joml.Vector3f;

/** The window in which headphones are chosen, fitted and coloured, and where the phone goes. The player is seen beside it. */
public final class Fitting {
   public static final String[] NAMES = {"None", "In-ear", "Clip-on", "Wireless"};
   private static final float SIDE = 308.0F;
   private static final float IN = 14.0F;
   private static final float WIDE = SIDE - 4.0F * IN;
   private static final Color GLASS = new Color(24, 25, 31, 244);
   private static final Color LINE = new Color(255, 255, 255, 20);
   private static final Color CARD = new Color(255, 255, 255, 15);
   private static final Color FIELD = new Color(255, 255, 255, 24);
   private static final Color HOVER = new Color(255, 255, 255, 22);
   private static final Color TEXT = new Color(245, 246, 250);
   private static final Color SOFT = new Color(235, 236, 245, 158);
   private static final Color FAINT = new Color(235, 236, 245, 110);
   private static final Color BLUE = new Color(10, 132, 255);
   private static final int[] SWATCH = {0xF4F5F7, 0x17191E, 0xE0564E, 0xFF9F43, 0xFFD23F, 0x53C98A, 0x3AA0FF, 0x7A6CF0, 0xFF8FB8};
   /** Earphone, its ring, the cord, the other parts. */
   private static final int[][] SETS = {{0xF4F5F7, 0xC9CED6, 0xF4F5F7, 0xF4F5F7}, {0x17191E, 0x4A4F5A, 0x17191E, 0x2A2E36}, {0xE0564E, 0x17191E, 0x17191E, 0xE0564E}, {0x3AA0FF, 0xF4F5F7, 0xF4F5F7, 0x3AA0FF}, {0xFF8FB8, 0xF4F5F7, 0xFFD0E0, 0xFF8FB8},
      {0x53C98A, 0xFFD23F, 0x2C7F55, 0xFFD23F}};
   private static final int[][] SHINE = {{0xCDD1D7, 0x1B1D21, 0x1F2126, 0xCFD5DC}, {0x8D8894, 0x1B1D21, 0x1F2126, 0xB9BCC4}, {0x5A5E66, 0x1B1D21, 0xE0564E, 0x8A919B}, {0x86B4E6, 0x1B1D21, 0x1F2126, 0xCFD5DC}, {0xDCB67E, 0x33241A, 0x33241A, 0xDCB67E},
      {0xE9A3BD, 0xF4F5F7, 0xF4F5F7, 0xDFE3E8}};
   private static final String[] SPOTS = {"Front", "Back", "Right side", "Left side", "Right arm", "Left arm"};

   private final HeadLook look = Headphones.look();
   private final Pane panel = new Pane();
   private final Pane corner = new Pane();
   private final List<Pane> panes = List.of(this.panel, this.corner);
   private final Map<Pane, Page> pages = new IdentityHashMap<>();
   private volatile boolean open = true;
   private boolean closed;
   private String tab = "fit";
   private boolean left;
   private boolean changed;
   private float w = 1100.0F;
   private float h = 640.0F;
   private float scale = 1.0F;
   private NowPlaying.State trying;
   private NowPlaying.Song told;

   public Fitting() {
      Headphones.fitting(true);
      FitCam.start();
      Thread t = new Thread(this::paint, "OSS Phone headphone window");
      t.setDaemon(true);
      t.setPriority(Thread.NORM_PRIORITY - 1);
      t.start();
      this.view();
   }

   private void paint() {
      while (this.open) {
         boolean any = false;
         for (Pane p : this.panes) {
            try {
               any |= p.paint();
            } catch (RuntimeException | LinkageError | OutOfMemoryError e) {
               dev.ossphone.comms.Comms.LOGGER.error("OSS Phone: could not paint the headphone window", e);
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

   public boolean closed() {
      return this.closed;
   }

   public void close() {
      this.open = false;
      FitCam.stop();
      Headphones.fitting(false);
      Headphones.save();
   }

   public void size(int pixelsWide, int pixelsHigh) {
      float s = dev.ossphone.cases.Decorator.scaleFor(pixelsWide, pixelsHigh);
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

   private void all() {
      this.panes.forEach(p -> p.dirty = true);
   }

   /** Once for every picture. */
   public void frame(double dt) {
      FitCam.frame(dt, (SIDE + 14.0F) / this.w);
      NowPlaying.Song now = this.tab.equals("music") ? NowPlaying.get() : null;
      if (now != null && !now.equals(this.told)) {
         this.told = now;
         this.panel.dirty = true;
      }

      this.layout();
   }

   private void layout() {
      boolean any = false;
      for (Pane p : this.panes) {
         if (p.dirty) {
            p.dirty = false;
            Page page = new Page(p);
            if (p == this.panel) {
               this.panel(page);
            } else {
               this.corner(page);
            }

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

   /** Something is different now. */
   private void change() {
      this.changed = true;
      this.panel.dirty = true;
   }

   // ------------------------------------------------------------ where one looks from

   private void view() {
      float q = this.left ? 1.0F : -1.0F;
      if (!this.look.worn()) {
         FitCam.look(q * 0.5F, 0.06F, 42.0F, 16.0F);
         return;
      }

      switch (this.tab) {
         case "colors" -> FitCam.look(q * 0.62F, 0.06F, this.look.over() ? 32.0F : 25.0F, this.look.over() ? 24.0F : 23.0F);
         case "phone" -> FitCam.look(switch (this.look.phone.spot) {
            case "front" -> 0.45F;
            case "back" -> (float)Math.PI - 0.45F;
            case "right", "armR" -> -1.05F;
            default -> 1.05F;
         }, 0.1F, 40.0F, 15.0F);
         case "music" -> FitCam.look(0.62F, 0.1F, 38.0F, 18.0F);
         default -> FitCam.look(q * (this.look.over() ? 0.8F : 1.12F), 0.1F, this.look.over() ? 25.0F : this.look.clip() ? 18.0F : 16.0F, this.look.over() ? 28.0F : this.look.clip() ? 26.5F : 26.0F);
      }
   }

   private void show(String tab) {
      if (!this.tab.equals(tab)) {
         this.tab = tab;
         this.mixing = null;
         if (!tab.equals("music")) {
            this.trying = null;
            Headphones.tryOut(null);
         }

         Headphones.away(tab.equals("phone"));
         this.view();
      }

      this.panel.dirty = true;
   }

   // ------------------------------------------------------------ what can be pressed

   private interface Drag {
      void at(float x, float y);
   }

   private record Hit(String id, float x, float y, float w, float h, Runnable click, Drag drag) {
      boolean has(float px, float py) {
         return px >= this.x && py >= this.y && px < this.x + this.w && py < this.y + this.h;
      }
   }

   private static final class Page {
      final Pane pane;
      final List<Consumer<Graphics2D>> ops = new ArrayList<>();
      final List<Hit> hits = new ArrayList<>();
      float y;
      float top = -1.0E6F;
      float bottom = 1.0E6F;

      Page(Pane pane) {
         this.pane = pane;
      }

      void op(Consumer<Graphics2D> op) {
         this.ops.add(op);
      }

      void hit(String id, float x, float y, float w, float h, Runnable click, Drag drag) {
         float a = Math.max(y, this.top);
         float b = Math.min(y + h, this.bottom);
         if (b > a) {
            this.hits.add(new Hit(id, x, drag != null ? y : a, w, drag != null ? h : b - a, click, drag));
         }
      }

      void fill(float x, float y, float w, float h, float r, Color c) {
         this.op(g -> {
            g.setColor(c);
            g.fill(Ui.round(x, y, w, h, r));
         });
      }

      void ring(float x, float y, float w, float h, float r, float wide, Color c) {
         this.op(g -> {
            g.setColor(c);
            g.setStroke(new BasicStroke(wide));
            g.draw(Ui.round(x, y, w, h, r));
         });
      }

      void text(Font f, Color c, String s, float x, float y) {
         this.op(g -> Ui.text(g, f, c, s, x, y));
      }

      void center(Font f, Color c, String s, float x, float y) {
         this.op(g -> Ui.center(g, f, c, s, x, y));
      }

      void right(Font f, Color c, String s, float x, float y) {
         this.op(g -> Ui.right(g, f, c, s, x, y));
      }
   }

   private String hot = "";
   private Hit held;
   private Pane heldPane;
   private boolean down;
   private float lastX;
   private float lastY;
   /** What of the player is dragged: an ear's, the phone, or the view. */
   private String grip = "";
   private float gripUp;
   private float gripFront;

   private boolean hot(String id) {
      return this.hot.equals(id) && (this.held == null || this.held.id.equals(id));
   }

   private Hit hitAt(Pane p, float x, float y) {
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

   private boolean onPanel(float x, float y) {
      Pane p = this.panel;
      return x >= p.x && y >= p.y && x < p.x + p.w && y < p.y + p.h;
   }

   private Vector3f ray(float x, float y) {
      return FitCam.ray(x / this.w * 2.0F - 1.0F, 1.0F - y / this.h * 2.0F);
   }

   public void press(float x, float y) {
      this.mouse(x, y);
      this.down = true;
      this.lastX = x;
      this.lastY = y;
      for (Pane p : this.panes) {
         Hit k = this.hitAt(p, x, y);
         if (k != null) {
            this.held = k;
            this.heldPane = p;
            p.dirty = true;
            if (k.drag != null) {
               k.drag.at((x - p.x - k.x) / k.w, (y - p.y - k.y) / k.h);
            }

            return;
         }
      }

      if (this.onPanel(x, y)) {
         return;
      }

      Vector3f ray = this.ray(x, y);
      int ear = HeadRender.earAt(ray);
      if (ear != 0) {
         this.left = ear > 0;
         this.show("fit");
         float[] at = HeadRender.onHead(ray, this.left);
         if (at != null) {
            HeadLook.Ear e = this.look.set().ear(this.left);
            this.gripUp = e.up - at[0];
            this.gripFront = e.front - at[1];
            this.grip = "ear";
         }
      } else if (this.look.worn() && HeadRender.phoneAt(ray)) {
         this.show("phone");
         this.grip = "phone";
      } else {
         this.grip = "view";
      }
   }

   /** The mouse is there now; called for every picture too. */
   public void mouse(float x, float y) {
      boolean moved = x != this.lastX || y != this.lastY;
      if (this.down) {
         if (moved && this.held != null && this.held.drag != null) {
            this.held.drag.at((x - this.heldPane.x - this.held.x) / this.held.w, (y - this.heldPane.y - this.held.y) / this.held.h);
         } else if (moved && this.grip.equals("view")) {
            FitCam.drag(x - this.lastX, y - this.lastY);
         } else if (moved && this.grip.equals("ear")) {
            float[] at = HeadRender.onHead(this.ray(x, y), this.left);
            if (at != null) {
               this.set("up", at[0] + this.gripUp);
               this.set("front", at[1] + this.gripFront);
            }
         } else if (moved && this.grip.equals("phone")) {
            HeadRender.Spot s = HeadRender.spotAt(this.ray(x, y));
            if (s != null) {
               this.place(s.side(), s.x(), s.y());
            }
         }
      } else {
         String now = "";
         for (Pane p : this.panes) {
            Hit k = this.hitAt(p, x, y);
            now = k == null ? now : k.id;
         }

         if (!now.equals(this.hot)) {
            this.hot = now;
            this.all();
         }
      }

      this.lastX = x;
      this.lastY = y;
   }

   public void release(float x, float y) {
      Hit k = this.held;
      Pane p = this.heldPane;
      this.down = false;
      this.held = null;
      this.grip = "";
      this.all();
      if (k != null && k.click != null && k.has(x - p.x, y - p.y)) {
         k.click.run();
      }

      if (this.changed) {
         this.changed = false;
         Headphones.save();
      }
   }

   public void wheel(float x, float y, double by) {
      if (this.onPanel(x, y)) {
         this.scrolls.put(this.tab, Math.max(0.0F, Math.min(this.longest, this.scrolls.getOrDefault(this.tab, 0.0F) - (float)by * 34.0F)));
         this.panel.dirty = true;
      } else {
         FitCam.zoom((float)Math.exp(-by * 0.09));
      }
   }

   /** Arrow keys move the ear that is being fitted. */
   public void key(int up, int ahead) {
      if (this.tab.equals("fit") && this.look.worn()) {
         HeadLook.Ear e = this.look.set().ear(this.left);
         if (up != 0) {
            this.set("up", e.up + up * 0.25F);
         } else {
            this.set("front", e.front + (this.left ? -ahead : ahead) * 0.25F);
         }
      }
   }

   // ------------------------------------------------------------ changes

   private void set(String what, float v) {
      float[] l = this.look.limits(what);
      float to = HeadLook.clamp(v, l[0], l[1], l[0]);
      HeadLook.Set s = this.look.set();
      for (int i = 0; i < 2; i++) {
         if (s.lock || (i == 0) == this.left) {
            HeadLook.Ear e = s.ear(i == 0);
            switch (what) {
               case "up" -> e.up = to;
               case "front" -> e.front = to;
               case "out" -> e.out = to;
               default -> e.tilt = to;
            }
         }
      }

      this.change();
   }

   private void paintEar(boolean tip, int c) {
      HeadLook.Set s = this.look.set();
      for (int i = 0; i < 2; i++) {
         if (s.lock || (i == 0) == this.left) {
            if (tip) {
               s.ear(i == 0).tip = c;
            } else {
               s.ear(i == 0).bud = c;
            }
         }
      }

      this.change();
   }

   private void place(String spot, float x, float y) {
      HeadLook.Place p = this.look.phone;
      float[] r = HeadLook.room(spot);
      p.spot = spot;
      p.x = HeadLook.clamp(x, r[0], r[1], 0.0F);
      p.y = HeadLook.clamp(y, r[2], r[3], r[2]);
      this.change();
   }

   private void wear(String kind) {
      this.look.kind = kind;
      Headphones.settle();
      this.view();
      this.change();
   }

   // ------------------------------------------------------------ the pieces of the panel

   private static Font plain(float s) {
      return PhoneOS.FONTS.system().thai(s);
   }

   private static Font bold(float s) {
      return PhoneOS.FONTS.system().thaiBold(s);
   }

   private static final Graphics2D RULER = Art.graphics(new java.awt.image.BufferedImage(1, 1, java.awt.image.BufferedImage.TYPE_INT_ARGB));

   private void button(Page p, String id, String label, float x, float y, float w, float h, Color back, Runnable then) {
      p.fill(x, y, w, h, h * 0.36F, back);
      if (this.hot(id)) {
         p.fill(x, y, w, h, h * 0.36F, HOVER);
      }

      p.center(bold(13.0F), Color.WHITE, label, x + w * 0.5F, y + h * 0.5F + 4.6F);
      p.hit(id, x, y, w, h, then, null);
   }

   private void card(Page p, Runnable inside) {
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

   private void choice(Page p, String id, String[] names, int now, float x, float all, IntConsumer then) {
      float y = p.y;
      float one = all / names.length;
      p.fill(x, y, all, 34.0F, 11.0F, FIELD);
      for (int i = 0; i < names.length; i++) {
         float at = x + one * i;
         boolean on = i == now;
         if (on || this.hot(id + i)) {
            p.fill(at + 2.0F, y + 2.0F, one - 4.0F, 30.0F, 9.0F, on ? new Color(110, 113, 126) : HOVER);
         }

         p.center(bold(12.5F), on ? TEXT : SOFT, names[i], at + one * 0.5F, y + 21.5F);
         int k = i;
         p.hit(id + i, at, y, one, 34.0F, () -> then.accept(k), null);
      }

      p.y += 34.0F;
   }

   private void slider(Page p, String name, double least, double most, double step, double now, DoubleFunction<String> shown, DoubleConsumer then) {
      p.text(bold(12.5F), SOFT, name, 2.0F * IN, p.y + 12.0F);
      p.right(bold(12.5F), TEXT, shown.apply(now), SIDE - 2.0F * IN, p.y + 12.0F);
      float x = 2.0F * IN;
      float y = p.y + 29.0F;
      float t = (float)Math.max(0.0, Math.min(1.0, (now - least) / (most - least)));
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
      p.hit("slide " + name, x, y - 12.0F, WIDE, 24.0F, null, (fx, fy) -> {
         double v = least + (most - least) * Math.max(0.0, Math.min(1.0, (fx * WIDE - 9.0F) / (WIDE - 18.0F)));
         then.accept(Math.max(least, Math.min(most, Math.round(v / step) * step)));
         this.change();
      });
      p.y += 41.0F;
   }

   private void toggle(Page p, String name, String hint, boolean on, Runnable then) {
      float y = p.y;
      p.text(bold(13.0F), TEXT, name, 2.0F * IN, y + (hint == null ? 18.0F : 13.0F));
      if (hint != null) {
         p.text(plain(11.5F), FAINT, hint, 2.0F * IN, y + 28.0F);
      }

      p.op(g -> {
         float x = SIDE - 2.0F * IN - 42.0F;
         float top = y + (hint == null ? 1.0F : 4.0F);
         g.setColor(on ? new Color(48, 209, 88) : new Color(255, 255, 255, 46));
         g.fill(Ui.round(x, top, 42.0F, 25.0F, 12.5F));
         g.setColor(Color.WHITE);
         g.fill(new Ellipse2D.Float(x + (on ? 19.0F : 2.0F), top + 2.0F, 21.0F, 21.0F));
      });
      p.hit("toggle " + name, 2.0F * IN, y, WIDE, hint == null ? 27.0F : 34.0F, () -> {
         then.run();
         this.change();
      }, null);
      p.y += hint == null ? 27.0F : 34.0F;
   }

   private void note(Page p, String s) {
      Font f = plain(12.5F);
      for (String line : Ui.lines(RULER, f, s, WIDE + 8.0F)) {
         p.text(f, SOFT, line, 2.0F * IN - 4.0F, p.y + 13.0F);
         p.y += 17.5F;
      }

      p.y += 8.0F;
   }

   // ---- colors

   private String mixing;
   private final float[] mixed = new float[3];

   private void colors(Page p, String name, int now, IntConsumer then) {
      p.text(bold(12.5F), SOFT, name, 2.0F * IN, p.y + 12.0F);
      p.y += 20.0F;
      int n = SWATCH.length + 1;
      float gap = 4.0F;
      float d = (WIDE - gap * (n - 1)) / n;
      for (int i = 0; i < n; i++) {
         float x = 2.0F * IN + (d + gap) * i;
         float y = p.y;
         boolean wheel = i == SWATCH.length;
         int c = wheel ? 0 : SWATCH[i];
         boolean on = !wheel && c == now;
         boolean hot = this.hot("color " + name + i);
         boolean open = wheel && name.equals(this.mixing);
         p.op(g -> {
            float r = on ? d * 0.5F - 3.5F : d * 0.5F - (hot ? 0.0F : 1.0F);
            float cx = x + d * 0.5F;
            float cy = y + d * 0.5F;
            if (wheel) {
               for (int k = 0; k < 24; k++) {
                  g.setColor(Color.getHSBColor(k / 24.0F, 0.8F, 1.0F));
                  g.fill(new Arc2D.Float(cx - r, cy - r, r * 2.0F, r * 2.0F, k * 15.0F, 16.0F, Arc2D.PIE));
               }

               g.setColor(new Color(34, 35, 42));
               g.fill(new Ellipse2D.Float(cx - r + 3.0F, cy - r + 3.0F, r * 2.0F - 6.0F, r * 2.0F - 6.0F));
               g.setColor(Color.WHITE);
               g.setStroke(new BasicStroke(1.8F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
               g.draw(new Line2D.Float(cx - 3.5F, cy, cx + 3.5F, cy));
               if (!open) {
                  g.draw(new Line2D.Float(cx, cy - 3.5F, cx, cy + 3.5F));
               }

               return;
            }

            g.setColor(new Color(c));
            g.fill(new Ellipse2D.Float(cx - r, cy - r, r * 2.0F, r * 2.0F));
            g.setStroke(new BasicStroke(1.0F));
            g.setColor(new Color(255, 255, 255, 40));
            g.draw(new Ellipse2D.Float(cx - r, cy - r, r * 2.0F, r * 2.0F));
            if (on) {
               g.setColor(Color.WHITE);
               g.setStroke(new BasicStroke(2.0F));
               g.draw(new Ellipse2D.Float(x + 1.0F, y + 1.0F, d - 2.0F, d - 2.0F));
            }
         });
         p.hit("color " + name + i, x, y, d, d, () -> {
            if (wheel) {
               this.mixing = name.equals(this.mixing) ? null : name;
               Color.RGBtoHSB(now >> 16 & 255, now >> 8 & 255, now & 255, this.mixed);
               this.panel.dirty = true;
            } else {
               Color.RGBtoHSB(c >> 16 & 255, c >> 8 & 255, c & 255, this.mixed);
               then.accept(c);
               this.change();
            }
         }, null);
      }

      p.y += d;
      if (name.equals(this.mixing)) {
         this.mixer(p, name, now, then);
      }
   }

   private void mixer(Page p, String name, int now, IntConsumer then) {
      p.y += 12.0F;
      float x = 2.0F * IN;
      float y = p.y;
      float high = 100.0F;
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
         g.setPaint(new LinearGradientPaint(x, 0, x + WIDE, 0, new float[]{0, 1 / 6F, 2 / 6F, 3 / 6F, 4 / 6F, 5 / 6F, 1},
            new Color[]{Color.RED, Color.YELLOW, Color.GREEN, Color.CYAN, Color.BLUE, Color.MAGENTA, Color.RED}));
         g.fill(Ui.round(x, y + high + 10.0F, WIDE, 14.0F, 7.0F));
         knob(g, x + 8.0F + (WIDE - 16.0F) * sat, y + 8.0F + (high - 16.0F) * (1.0F - bright), new Color(now));
         knob(g, x + 7.0F + (WIDE - 14.0F) * hue, y + high + 17.0F, Color.getHSBColor(hue, 1.0F, 1.0F));
      });
      Runnable done = () -> {
         then.accept(Color.HSBtoRGB(this.mixed[0], this.mixed[1], this.mixed[2]) & 0xFFFFFF);
         this.change();
      };
      p.hit("mix " + name, x, y, WIDE, high, null, (fx, fy) -> {
         this.mixed[1] = Math.max(0.0F, Math.min(1.0F, (fx * WIDE - 8.0F) / (WIDE - 16.0F)));
         this.mixed[2] = 1.0F - Math.max(0.0F, Math.min(1.0F, (fy * high - 8.0F) / (high - 16.0F)));
         done.run();
      });
      p.hit("hue " + name, x, y + high + 5.0F, WIDE, 24.0F, null, (fx, fy) -> {
         this.mixed[0] = Math.max(0.0F, Math.min(0.999F, (fx * WIDE - 7.0F) / (WIDE - 14.0F)));
         done.run();
      });
      p.y += high + 24.0F;
   }

   private static void knob(Graphics2D g, float x, float y, Color c) {
      g.setColor(new Color(0, 0, 0, 80));
      g.fill(new Ellipse2D.Float(x - 9.0F, y - 8.0F, 18.0F, 18.0F));
      g.setColor(Color.WHITE);
      g.fill(new Ellipse2D.Float(x - 8.0F, y - 8.0F, 16.0F, 16.0F));
      g.setColor(c);
      g.fill(new Ellipse2D.Float(x - 6.0F, y - 6.0F, 12.0F, 12.0F));
   }

   // ------------------------------------------------------------ the panel

   private final Map<String, Float> scrolls = new HashMap<>();
   private float longest;

   private static String num(double v) {
      return String.format(java.util.Locale.ROOT, "%.2f", v + 0.0);
   }

   private static String percent(double v) {
      return Math.round(v * 100.0) + "%";
   }

   private void panel(Page p) {
      Pane q = this.panel;
      q.x = this.w - SIDE - 14.0F;
      q.y = 14.0F;
      q.w = SIDE;
      q.h = this.h - 28.0F;
      p.fill(0.0F, 0.0F, SIDE, q.h, 24.0F, GLASS);
      p.ring(0.5F, 0.5F, SIDE - 1.0F, q.h - 1.0F, 23.5F, 1.0F, LINE);
      p.y = 14.0F;
      this.choice(p, "kind", NAMES, List.of(HeadLook.KINDS).indexOf(this.look.kind), IN, SIDE - 2.0F * IN, i -> this.wear(HeadLook.KINDS[i]));
      p.y += 10.0F;
      if (this.look.worn()) {
         String[] ids = {"fit", "colors", "phone", "music"};
         String[] names = {"Fit", "Colors", "Phone", "Music"};
         float one = (SIDE - 2.0F * IN) / ids.length;
         p.fill(IN, p.y, SIDE - 2.0F * IN, 36.0F, 12.0F, FIELD);
         for (int i = 0; i < ids.length; i++) {
            boolean on = ids[i].equals(this.tab);
            float at = IN + one * i;
            if (on || this.hot("tab " + ids[i])) {
               p.fill(at + 2.5F, p.y + 2.5F, one - 5.0F, 31.0F, 10.0F, on ? new Color(245, 246, 250) : HOVER);
            }

            p.center(bold(13.0F), on ? new Color(26, 27, 33) : SOFT, names[i], at + one * 0.5F, p.y + 22.8F);
            String id = ids[i];
            p.hit("tab " + id, at, p.y, one, 36.0F, () -> this.show(id), null);
         }

         p.y += 48.0F;
      }

      float head = p.y;
      float foot = q.h - 66.0F;
      float scroll = Math.min(this.scrolls.getOrDefault(this.tab, 0.0F), Math.max(0.0F, this.longest));
      p.top = head;
      p.bottom = foot;
      p.op(g -> g.clip(new Rectangle2D.Float(0.0F, head, SIDE, foot - head)));
      p.y = head - scroll;
      if (!this.look.worn()) {
         p.y += 6.0F;
         this.note(p, "Put on headphones to change how they look and to choose where the phone goes. Without them the phone stays in the hand.");
      } else {
         switch (this.tab) {
            case "colors" -> this.colorTools(p);
            case "phone" -> this.phoneTools(p);
            case "music" -> this.musicTools(p);
            default -> this.fitTools(p);
         }
      }

      float all = p.y + scroll - head;
      this.longest = Math.max(0.0F, all - (foot - head));
      if (scroll > this.longest) {
         this.scrolls.put(this.tab, this.longest);
         q.dirty = true;
      }

      p.top = -1.0E6F;
      p.bottom = 1.0E6F;
      float seen = foot - head;
      float most = this.longest;
      p.op(g -> {
         g.setClip(null);
         if (most > 1.0F) {
            g.setColor(new Color(255, 255, 255, 60));
            float bar = Math.max(28.0F, seen * seen / all);
            g.fill(Ui.round(SIDE - 6.0F, head + 2.0F + (seen - bar - 4.0F) * scroll / most, 3.0F, bar, 1.5F));
            if (scroll < most - 2.0F) {
               g.setPaint(new GradientPaint(0.0F, foot - 26.0F, new Color(24, 25, 31, 0), 0.0F, foot, new Color(24, 25, 31, 235)));
               g.fill(new Rectangle2D.Float(IN, foot - 26.0F, SIDE - 2.0F * IN - 1.0F, 26.0F));
            }
         }

         g.setColor(LINE);
         g.fill(new Rectangle2D.Float(IN, foot, SIDE - 2.0F * IN, 1.0F));
      });
      this.button(p, "done", "Done", IN, q.h - 52.0F, SIDE - 2.0F * IN, 38.0F, BLUE, () -> this.closed = true);
   }

   private void sides(Page p) {
      this.card(p, () -> {
         this.choice(p, "ear", new String[]{"Right ear", "Left ear"}, this.left ? 1 : 0, 2.0F * IN, WIDE, i -> {
            this.left = i == 1;
            this.view();
            this.panel.dirty = true;
         });
         p.y += 10.0F;
         HeadLook.Set s = this.look.set();
         this.toggle(p, "Lock the pair", "Both sides change together", s.lock, () -> {
            s.lock = !s.lock;
            if (s.lock) {
               if (this.left) {
                  s.right = s.left.copy();
               } else {
                  s.left = s.right.copy();
               }
            }
         });
      });
   }

   private void ranged(Page p, String name, String what, double step, double now, DoubleFunction<String> shown, DoubleConsumer then) {
      float[] l = this.look.limits(what);
      this.slider(p, name, l[0], l[1], step, now, shown, then);
   }

   private void fitTools(Page p) {
      HeadLook.Set s = this.look.set();
      HeadLook.Ear e = s.ear(this.left);
      this.sides(p);
      this.note(p, this.look.over() ? "Drag a cup on the head, or use the arrow keys." : this.look.clip() ? "Drag the disc on the head, or use the arrow keys." : "Drag the earphone on the head, or use the arrow keys.");
      this.card(p, () -> {
         this.ranged(p, "Up and down", "up", 0.05, e.up, Fitting::num, v -> this.set("up", (float)v));
         this.ranged(p, "Back and front", "front", 0.05, e.front, Fitting::num, v -> this.set("front", (float)v));
         this.ranged(p, "Out from the head", "out", 0.05, e.out, Fitting::num, v -> this.set("out", (float)v));
         this.ranged(p, "Lean", "tilt", 1.0, e.tilt, v -> Math.round(v) + "°", v -> this.set("tilt", (float)v));
      });
      this.card(p, () -> {
         this.ranged(p, "Size", "size", 0.05, s.size, Fitting::percent, v -> {
            s.size = (float)v;
            float[] l = this.look.limits("up");
            for (HeadLook.Ear k : new HeadLook.Ear[]{s.left, s.right}) {
               k.up = HeadLook.clamp(k.up, l[0], l[1], l[0]);
            }
         });
         if (this.look.over()) {
            this.ranged(p, "Headband", "band", 0.1, s.band, v -> v < 2.8 ? "Round" : v < 3.9 ? "Soft" : Lang.of("Close", "Close (tight)"), v -> s.band = (float)v);
            this.ranged(p, "Headband height", "rise", 0.05, s.rise, Fitting::num, v -> s.rise = (float)v);
         } else {
            this.ranged(p, "Cord length", "length", 0.05, s.length, Fitting::percent, v -> s.length = (float)v);
            this.slider(p, "Stiffness", 0.0, 1.0, 0.05, this.look.stiff, Fitting::percent, v -> this.look.stiff = (float)v);
         }
      });
      if (!this.look.over()) {
         this.note(p, "0% swings freely, 100% hardly moves.");
      }

      this.card(p, () -> this.toggle(p, "Solid head", this.look.solid ? "Nothing goes through the head" : "They can go into the head", this.look.solid, () -> {
         this.look.solid = !this.look.solid;
         if (this.look.solid) {
            for (HeadLook.Set k : new HeadLook.Set[]{this.look.in, this.look.clip, this.look.over}) {
               k.rise = Math.max(0.0F, k.rise);
               k.left.out = Math.max(0.0F, k.left.out);
               k.right.out = Math.max(0.0F, k.right.out);
            }
         }
      }));
      this.button(p, "usual", "Back to the usual place", IN, p.y, SIDE - 2.0F * IN, 36.0F, FIELD, () -> {
         HeadLook.Set f = HeadLook.fresh(this.look.kind);
         s.band = f.band;
         s.rise = 0.0F;
         s.size = 1.0F;
         s.length = 1.0F;
         this.look.stiff = 0.5F;
         for (int i = 0; i < 2; i++) {
            HeadLook.Ear a = s.ear(i == 0);
            HeadLook.Ear b = f.ear(i == 0);
            a.up = b.up;
            a.front = b.front;
            a.out = b.out;
            a.tilt = 0.0F;
         }

         this.change();
      });
      p.y += 44.0F;
   }

   private void colorTools(Page p) {
      HeadLook.Set s = this.look.set();
      int[][] sets = this.look.clip() ? SHINE : SETS;
      float gap = 7.0F;
      float one = (SIDE - 2.0F * IN - gap * 2.0F) / 3.0F;
      for (int i = 0; i < sets.length; i++) {
         float x = IN + (one + gap) * (i % 3);
         float y = p.y + (i / 3) * 47.0F;
         int[] c = sets[i];
         String id = "set " + i;
         p.fill(x, y, one, 40.0F, 13.0F, this.hot(id) ? new Color(255, 255, 255, 34) : CARD);
         int third = this.look.over() ? 3 : 2;
         p.op(g -> {
            for (int k = 0; k < 3; k++) {
               g.setColor(new Color(c[k == 2 ? third : k]));
               Ellipse2D dot = new Ellipse2D.Float(x + one * 0.5F - 28.0F + k * 19.0F, y + 11.0F, 18.0F, 18.0F);
               g.fill(dot);
               g.setStroke(new BasicStroke(1.0F));
               g.setColor(new Color(255, 255, 255, 50));
               g.draw(dot);
            }
         });
         p.hit(id, x, y, one, 40.0F, () -> {
            for (HeadLook.Ear e : new HeadLook.Ear[]{s.left, s.right}) {
               e.bud = c[0];
               e.tip = c[1];
            }

            s.cord = c[2];
            s.part = c[3];
            this.mixing = null;
            this.change();
         }, null);
      }

      p.y += 104.0F;
      this.sides(p);
      HeadLook.Ear e = s.ear(this.left);
      this.card(p, () -> {
         this.colors(p, this.look.over() ? "Cup" : this.look.clip() ? "Metal" : "Earphone", e.bud, c -> this.paintEar(false, c));
         p.y += 14.0F;
         this.colors(p, this.look.over() ? "Cushion, ring and buttons" : this.look.clip() ? "Hook and ring" : Lang.of("Ring", "Ring (hoop)"), e.tip, c -> this.paintEar(true, c));
         if (!this.look.over()) {
            p.y += 14.0F;
            this.colors(p, "Cord", s.cord, c -> s.cord = c);
         }

         p.y += 14.0F;
         this.colors(p, this.look.over() ? "Headband" : this.look.clip() ? "Hinge, screws and plug" : "Remote, joint and plug", s.part, c -> s.part = c);
      });
   }

   private void phoneTools(Page p) {
      HeadLook.Place o = this.look.phone;
      float gap = 7.0F;
      float one = (SIDE - 2.0F * IN - gap) / 2.0F;
      for (int i = 0; i < SPOTS.length; i++) {
         String spot = HeadLook.SPOTS[i];
         boolean on = o.spot.equals(spot);
         float x = IN + (one + gap) * (i % 2);
         float y = p.y + (i / 2) * 41.0F;
         p.fill(x, y, one, 35.0F, 12.0F, on ? new Color(10, 132, 255, 90) : this.hot("spot " + spot) ? new Color(255, 255, 255, 34) : CARD);
         if (on) {
            p.ring(x + 1.0F, y + 1.0F, one - 2.0F, 33.0F, 11.0F, 1.6F, BLUE);
         }

         p.center(bold(12.5F), on ? TEXT : SOFT, i < 2 ? Lang.of(SPOTS[i], SPOTS[i] + " (body)") : SPOTS[i], x + one * 0.5F, y + 22.0F);
         p.hit("spot " + spot, x, y, one, 35.0F, () -> {
            float[] s = HeadLook.start(spot);
            this.place(spot, s[0], s[1]);
            this.view();
         }, null);
      }

      p.y += 128.0F;
      this.note(p, "Drag the phone to where it should be when it is put away.");
      float[] r = HeadLook.room(o.spot);
      boolean flat = o.spot.equals("front") || o.spot.equals("back");
      DoubleFunction<String> degrees = v -> Math.round(v) + "°";
      this.card(p, () -> {
         this.slider(p, "Up and down", r[2], r[3], 0.05, o.y, v -> num(v - r[2]), v -> o.y = (float)v);
         this.slider(p, flat ? "Side to side" : "Back and front", r[0], r[1], 0.05, o.x, Fitting::num, v -> o.x = (float)v);
         this.slider(p, "Out from the body", 0.0, 3.0, 0.05, o.out, Fitting::num, v -> o.out = (float)v);
      });
      this.card(p, () -> {
         this.slider(p, "Turn", -180.0, 180.0, 5.0, o.turn, degrees, v -> o.turn = (float)v);
         this.slider(p, "Tip", -90.0, 90.0, 5.0, o.tip, degrees, v -> o.tip = (float)v);
         this.slider(p, "Roll", -90.0, 90.0, 5.0, o.roll, degrees, v -> o.roll = (float)v);
      });
      this.card(p, () -> {
         this.toggle(p, "Screen facing out", null, o.face, () -> o.face = !o.face);
         if (o.onLeg()) {
            p.y += 10.0F;
            this.toggle(p, "Move with the leg", o.leg ? "Swings along when walking" : "Stays with the body", o.leg, () -> o.leg = !o.leg);
         }
      });
      this.button(p, "straight", "Straighten it", IN, p.y, SIDE - 2.0F * IN, 36.0F, FIELD, () -> {
         o.out = 0.0F;
         o.turn = 0.0F;
         o.tip = 0.0F;
         o.roll = 0.0F;
         o.face = true;
         o.leg = true;
         float[] s = HeadLook.start(o.spot);
         this.place(o.spot, s[0], s[1]);
      });
      p.y += 44.0F;
   }

   private void musicTools(Page p) {
      if (this.look.over()) {
         this.note(p, "These are always wireless: there is nothing to plug in. Their blue light blinks when a song starts.");
      } else {
         this.card(p, () -> this.toggle(p, "Plug in when music plays", this.look.plug ? "The hand puts the cord in" : "No cord: wireless", this.look.plug, () -> {
            this.look.plug = !this.look.plug;
            Headphones.unplug();
         }));
      }

      this.card(p, () -> {
         p.text(bold(12.5F), SOFT, "Try it", 2.0F * IN, p.y + 12.0F);
         p.y += 20.0F;
         this.choice(p, "try", new String[]{Lang.of("Play", "Play (music)"), "Pause", "Off"}, this.trying == NowPlaying.State.PLAYING ? 0 : this.trying == NowPlaying.State.PAUSED ? 1 : this.trying == NowPlaying.State.OFF ? 2 : -1, 2.0F * IN, WIDE, i -> {
            this.trying = i == 0 ? NowPlaying.State.PLAYING : i == 1 ? NowPlaying.State.PAUSED : NowPlaying.State.OFF;
            Headphones.tryOut(this.trying);
            this.panel.dirty = true;
         });
      });
      NowPlaying.Song now = this.told == null ? NowPlaying.get() : this.told;
      this.card(p, () -> {
         p.text(bold(13.0F), TEXT, "Spotify", 2.0F * IN, p.y + 13.0F);
         boolean no = NowPlaying.refused();
         p.right(plain(12.5F), SOFT, no ? "Not allowed" : now.state() == NowPlaying.State.PLAYING ? "Playing" : now.state() == NowPlaying.State.PAUSED ? "Paused" : "Not open", SIDE - 2.0F * IN, p.y + 13.0F);
         p.y += 18.0F;
         if (!now.title().isEmpty()) {
            String s = now.title() + (now.artist().isEmpty() ? "" : " · " + now.artist());
            Font f = plain(12.5F);
            while (s.length() > 4 && Ui.width(RULER, f, s) > WIDE) {
               s = s.substring(0, s.length() - 4) + "…";
            }

            p.text(f, SOFT, s, 2.0F * IN, p.y + 14.0F);
            p.y += 20.0F;
         }
      });
      this.note(p, NowPlaying.refused() ? "To let the game see what plays: System Settings, Privacy & Security, Automation. Then start the game again."
         : "In the game this follows the Spotify app on this computer, and the phone's own Music app. A pause leaves the plug in; when Spotify is closed it goes back into the pocket.");
   }

   private void corner(Page p) {
      Pane q = this.corner;
      q.x = 14.0F;
      q.y = 14.0F;
      q.w = 150.0F;
      q.h = 40.0F;
      float w = Ui.width(RULER, bold(14.0F), "Settings") + 44.0F;
      p.fill(0.0F, 0.0F, w, 38.0F, 19.0F, GLASS);
      if (this.hot("leave")) {
         p.fill(0.0F, 0.0F, w, 38.0F, 19.0F, HOVER);
      }

      p.ring(0.5F, 0.5F, w - 1.0F, 37.0F, 18.5F, 1.0F, LINE);
      p.op(g -> Icons.CHEVRON_LEFT.draw(g, 19.0F, 19.0F, 15.0F, TEXT));
      p.text(bold(14.0F), TEXT, "Settings", 30.0F, 24.0F);
      p.hit("leave", 0.0F, 0.0F, w, 38.0F, () -> this.closed = true, null);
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
}
