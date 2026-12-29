package dev.ossphone.cases;

import dev.ossphone.os.Lang;
import dev.ossphone.OssConfig;
import dev.ossphone.os.Icons;
import dev.ossphone.os.Keys;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.Shape;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.IntConsumer;

/**
 * The window in which the phone is dressed: the phone in the middle, the tools on the right, what one can always do
 * along the bottom. Everything here runs on the game's own thread; only the painting is done elsewhere ({@link Pane}).
 */
public final class Decorator {
   private static final float SIDE = 308.0F;
   private static final float IN = 14.0F;
   private static final Color GLASS = new Color(24, 25, 31, 244);
   private static final Color LINE = new Color(255, 255, 255, 20);
   private static final Color CARD = new Color(255, 255, 255, 15);
   private static final Color FIELD = new Color(255, 255, 255, 24);
   private static final Color HOVER = new Color(255, 255, 255, 22);
   private static final Color TEXT = new Color(245, 246, 250);
   private static final Color SOFT = new Color(235, 236, 245, 158);
   private static final Color FAINT = new Color(235, 236, 245, 92);
   private static final Color BLUE = new Color(10, 132, 255);
   private static final Color RED = new Color(255, 105, 97);
   private static final int[] SWATCH = {0xFFFFFF, 0x1F2125, 0xEF4D5A, 0xFF8A3D, 0xFFD23F, 0x4FBF73, 0x34B6C4, 0x3D7BFF, 0x8A63F0, 0xFF8FB8};
   private static final String LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789&!?+";
   private static final int UNDOS = 80;

   private final Cases cases = Cases.get();
   private final Random random = new Random();
   public final Stage stage = new Stage();
   private final Pane panel = new Pane();
   private final Pane dock = new Pane();
   private final Pane corner = new Pane();
   private final List<Pane> panes = List.of(this.panel, this.dock, this.corner);
   private Look look;
   private final java.util.ArrayDeque<String> undo = new java.util.ArrayDeque<>();
   private final java.util.ArrayDeque<String> redo = new java.util.ArrayDeque<>();
   private int sticker = -1;
   private int bead = -1;
   private boolean stringing;
   private String tab = "case";
   private String tray = "shapes";
   private int newColor = 0xEF6F8E;
   private String letterOn = "cube";
   private int textColor = 0xEF4D5A;
   private boolean closed;
   private final ConcurrentLinkedQueue<Runnable> later = new ConcurrentLinkedQueue<>();
   private volatile boolean open = true;

   public Decorator() {
      this.cases.told();
      this.look = this.cases.look().copy();
      // It may have been changed in Settings since.
      this.look.phone = OssConfig.get().color();
      this.stage.enter();
      Thread t = new Thread(this::paint, "OSS Phone case window");
      t.setDaemon(true);
      t.setPriority(Thread.NORM_PRIORITY - 1);
      t.start();
   }

   private void paint() {
      while (this.open) {
         boolean any = false;
         for (Pane p : this.panes) {
            try {
               any |= p.paint();
            } catch (RuntimeException | LinkageError | OutOfMemoryError e) {
               dev.ossphone.comms.Comms.LOGGER.error("OSS Phone: could not paint the case window", e);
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
      this.cases.wear(this.look.copy());
      this.cases.settle();
   }

   // ------------------------------------------------------------ the size of the window, and each picture

   private float w = 1100.0F;
   private float h = 640.0F;
   private float scale = 1.0F;
   private long blink;

   /** The window's own units for so many pixels: about the same size to the eye on every screen. */
   public static float scaleFor(int pixelsWide, int pixelsHigh) {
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

   private void all() {
      this.panes.forEach(p -> p.dirty = true);
   }

   /** Once for every picture. */
   public void frame(double dt) {
      for (Runnable r = this.later.poll(); r != null; r = this.later.poll()) {
         r.run();
      }

      long now = System.nanoTime() / 1_000_000L;
      if (this.typing != null && now / 530L != this.blink) {
         this.blink = now / 530L;
         this.panel.dirty = true;
      }

      if (this.said != null && now > this.saidUntil) {
         this.said = null;
         this.dock.dirty = true;
      }

      if (this.slide != 0.0F) {
         this.slide *= (float)Math.exp(-dt * 16.0);
         if (Math.abs(this.slide) < 0.4F) {
            this.slide = 0.0F;
         }

         this.panel.dirty = true;
      }

      this.layout();
      Dress d = this.cases.dress();
      if (d != null) {
         float low = this.stringing ? 172.0F : 92.0F;
         double mid = (this.w - SIDE - 16.0F) / 2.0 - this.w / 2.0;
         this.stage.decorate(d, new Stage.Room(this.w, this.h, mid, (this.h - low + 14.0F) / 2.0 - this.h / 2.0, this.h - low - 14.0F), this.stringing, this.stringing ? -1 : this.sticker, this.bead, dt);
      }
   }

   private void layout() {
      boolean any = false;
      for (Pane p : this.panes) {
         if (p.dirty) {
            p.dirty = false;
            Page page = new Page(p);
            if (p == this.panel) {
               this.panel(page);
            } else if (p == this.dock) {
               this.dock(page);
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

   // ------------------------------------------------------------ what can be pressed

   private interface Drag {
      /** down: the first of them. Where in the thing, 0 to 1. */
      void at(float x, float y, boolean down);
   }

   private record Hit(String id, float x, float y, float w, float h, Runnable click, Drag drag) {
      boolean has(float px, float py) {
         return px >= this.x && py >= this.y && px < this.x + this.w && py < this.y + this.h;
      }
   }

   private final class Page {
      final Pane pane;
      final List<Consumer<Graphics2D>> ops = new ArrayList<>();
      final List<Hit> hits = new ArrayList<>();
      float y;
      /** Between these heights things can be pressed: the rest is scrolled away. */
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
            // A slider half scrolled away still counts from its own edge.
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

      void picture(BufferedImage p, float x, float y, float size) {
         this.op(g -> draw(g, p, x, y, size));
      }
   }

   private static void draw(Graphics2D g, BufferedImage p, float x, float y, float size) {
      java.awt.geom.AffineTransform at = java.awt.geom.AffineTransform.getTranslateInstance(x, y);
      at.scale(size / p.getWidth(), size / p.getWidth());
      g.drawImage(p, at, null);
   }

   private final Map<Pane, Page> pages = new java.util.IdentityHashMap<>();
   private String hot = "";
   private Pane hotPane;
   private Hit held;
   private Pane heldPane;
   private boolean down;

   private boolean hot(String id) {
      return this.hot.equals(id) && (this.held == null || this.held.id.equals(id));
   }

   private Pane paneAt(float x, float y) {
      for (Pane p : this.panes) {
         Page q = this.pages.get(p);
         if (q != null && x >= p.x && y >= p.y && x < p.x + p.w && y < p.y + p.h && (p == this.panel || this.hitAt(p, x, y) != null)) {
            return p;
         }
      }

      return null;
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

   // ------------------------------------------------------------ the mouse

   private static final int NONE = 0;
   private static final int TURN = 1;
   private static final int MOVE = 2;
   private static final int SIZE = 3;
   private static final int THREAD = 4;
   private int doing;
   private float lastX;
   private float lastY;
   private float downX;
   private float downY;
   private long lastAt;
   private boolean moved;
   private double[] grip;

   /** What the mouse points at: 0 nothing, 1 something to press, 2 something to move. */
   public int pointer() {
      return !this.hot.isEmpty() ? 1 : this.doing == MOVE || this.overSticker ? 2 : 0;
   }

   private boolean overSticker;

   public void press(float x, float y) {
      this.mouse(x, y);
      this.down = true;
      this.downX = this.lastX = x;
      this.downY = this.lastY = y;
      this.lastAt = System.nanoTime();
      this.moved = false;
      Pane p = this.paneAt(x, y);
      Hit k = p == null ? null : this.hitAt(p, x, y);
      if (this.typing != null && (k == null || !k.id.equals("type " + this.typing))) {
         this.stopTyping();
      }

      if (p != null) {
         if (k != null) {
            this.held = k;
            this.heldPane = p;
            p.dirty = true;
            if (k.drag != null) {
               k.drag.at((x - p.x - k.x) / k.w, (y - p.y - k.y) / k.h, true);
            } else if (k.id.startsWith("lane ")) {
               this.doing = THREAD;
               this.grabbed = Integer.parseInt(k.id.substring(5));
               this.goesTo = this.grabbed;
            }
         }

         return;
      }

      this.stage.held = true;
      if (this.stringing) {
         int i = this.stage.beadAt(x, y);
         if (i >= 0) {
            this.choose(i);
            this.doing = NONE;
            return;
         }
      } else {
         int handle = this.stage.handle(this.look, this.sticker, x, y);
         double[] at = this.stage.showsBack() ? this.stage.onBack(this.look, x, y) : null;
         if (handle == 0) {
            this.dropSticker();
            this.stage.held = false;
            return;
         }

         if (handle == 1 && at != null) {
            Look.Sticker s = this.look.stickers.get(this.sticker);
            this.keep();
            this.doing = SIZE;
            this.grip = new double[]{s.size, s.turn, Math.max(1.0, Math.hypot(at[0] - s.u, at[1] - s.v)), Math.atan2(s.v - at[1], at[0] - s.u)};
            return;
         }

         int i = Stage.sticker(this.look, at);
         if (i >= 0) {
            this.keep();
            this.sticker = i;
            this.show("stickers");
            this.doing = MOVE;
            this.grip = new double[]{this.look.stickers.get(i).u - at[0], this.look.stickers.get(i).v - at[1]};
            return;
         }
      }

      this.doing = TURN;
   }

   /** The mouse is there now; called for every picture too. */
   public void mouse(float x, float y) {
      if (this.down && this.held != null) {
         Pane p = this.heldPane;
         if (this.held.drag != null) {
            if (x != this.lastX || y != this.lastY) {
               this.held.drag.at((x - p.x - this.held.x) / this.held.w, (y - p.y - this.held.y) / this.held.h, false);
            }
         } else if (this.doing == THREAD) {
            this.thread(x, y);
         }

         this.lastX = x;
         this.lastY = y;
         return;
      }

      if (this.down && this.doing != NONE) {
         float dx = x - this.lastX;
         float dy = y - this.lastY;
         if (dx != 0.0F || dy != 0.0F) {
            long now = System.nanoTime();
            if (Math.hypot(x - this.downX, y - this.downY) > 3.0) {
               this.moved = true;
            }

            if (this.doing == TURN) {
               this.stage.turn(dx, dy, (now - this.lastAt) / 1.0E9);
            } else if (this.moved || this.doing == SIZE) {
               this.drag(x, y);
            }

            this.lastX = x;
            this.lastY = y;
            this.lastAt = now;
         }

         return;
      }

      Pane p = this.paneAt(x, y);
      Hit k = p == null ? null : this.hitAt(p, x, y);
      String now = k == null ? "" : k.id;
      if (!now.equals(this.hot) || p != this.hotPane) {
         if (this.hotPane != null) {
            this.hotPane.dirty = true;
         }

         if (p != null) {
            p.dirty = true;
         }

         this.hot = now;
         this.hotPane = p;
      }

      this.overSticker = p == null && !this.stringing && this.stage.showsBack() && (this.stage.handle(this.look, this.sticker, x, y) >= 0 || Stage.sticker(this.look, this.stage.onBack(this.look, x, y)) >= 0);
      this.lastX = x;
      this.lastY = y;
   }

   private void drag(float x, float y) {
      double[] at = this.stage.onBack(this.look, x, y);
      if (at == null || this.sticker < 0 || this.sticker >= this.look.stickers.size()) {
         return;
      }

      Look.Sticker s = this.look.stickers.get(this.sticker);
      if (this.doing == MOVE) {
         s.u = (float)Math.max(-37.0, Math.min(37.0, at[0] + this.grip[0]));
         s.v = (float)Math.max(-74.0, Math.min(74.0, at[1] + this.grip[1]));
      } else {
         double l = Math.hypot(at[0] - s.u, at[1] - s.v);
         double a = Math.atan2(s.v - at[1], at[0] - s.u);
         s.size = (float)Math.max(8.0, Math.min(70.0, this.grip[0] * l / this.grip[2]));
         s.turn = upright(this.grip[1] + a - this.grip[3]);
         this.panel.dirty = true;
      }

      this.wear();
   }

   /** Straight if it is nearly so. */
   private static float upright(double r) {
      r = Math.atan2(Math.sin(r), Math.cos(r));
      for (int k = -2; k <= 2; k++) {
         if (Math.abs(r - k * Math.PI / 2.0) < 0.05) {
            return (float)(k * Math.PI / 2.0);
         }
      }

      return (float)r;
   }

   public void release(float x, float y) {
      if (!this.down) {
         return;
      }

      this.mouse(x, y);
      this.down = false;
      this.stage.held = false;
      Hit k = this.held;
      Pane p = this.heldPane;
      this.held = null;
      this.heldPane = null;
      int was = this.doing;
      this.doing = NONE;
      if (k != null) {
         p.dirty = true;
         if (was == THREAD) {
            this.threaded(x, y);
         } else if (k.click != null && k.has(x - p.x, y - p.y)) {
            k.click.run();
         }
      } else if (was == TURN) {
         this.stage.letGo(System.nanoTime() - this.lastAt > 70_000_000L);
         if (!this.moved && (this.sticker >= 0 || this.bead >= 0)) {
            this.sticker = -1;
            this.bead = -1;
            this.all();
         }
      } else if (was == MOVE && !this.moved) {
         this.undo.pollLast();
         this.all();
      }

      this.mouse(x, y);
   }

   public void wheel(float x, float y, double by, double across) {
      Pane p = this.paneAt(x, y);
      if (p == this.panel) {
         float to = Math.max(0.0F, Math.min(this.longest, this.scrolled() - (float)by * 34.0F));
         this.scrolls.put(this.place(), to);
         this.panel.dirty = true;
      } else if (this.stringing && y > this.h - 172.0F) {
         this.laneAt = this.laneAt - (float)(Math.abs(across) > Math.abs(by) ? across : by) * 34.0F;
         this.dock.dirty = true;
      } else {
         this.stage.zoom(Math.exp(by * 0.11));
      }
   }

   // ------------------------------------------------------------ the keys

   private String typing;
   private String typed = "";
   private int longestText;
   private Consumer<String> whenTyped;
   private Runnable whenEntered;
   private boolean typedYet;

   public boolean typing() {
      return this.typing != null;
   }

   private void stopTyping() {
      this.typing = null;
      this.panel.dirty = true;
   }

   public void write(String s) {
      if (this.typing != null) {
         StringBuilder b = new StringBuilder();
         s.codePoints().filter(c -> c >= 32 && c != 127).forEach(b::appendCodePoint);
         this.typed(Look.cut(this.typed + b, this.longestText));
      }
   }

   private void typed(String to) {
      if (!to.equals(this.typed)) {
         if (!this.typedYet && this.whenTyped != null) {
            this.keep();
            this.typedYet = true;
         }

         this.typed = to;
         if (this.whenTyped != null) {
            this.whenTyped.accept(to);
         }

         this.panel.dirty = true;
      }
   }

   /** False if the key means nothing here. */
   public boolean key(int key, boolean command, boolean shift, boolean alt) {
      if (this.typing != null) {
         if (key == Keys.ESCAPE) {
            this.stopTyping();
         } else if (Keys.enter(key)) {
            Runnable r = this.whenEntered;
            if (r != null) {
               r.run();
            } else {
               this.stopTyping();
            }
         } else if (key == Keys.BACKSPACE && !this.typed.isEmpty()) {
            this.typed(command ? "" : this.typed.substring(0, this.typed.offsetByCodePoints(this.typed.length(), -1)));
         }

         return true;
      }

      if (key == Keys.ESCAPE) {
         this.back();
         return true;
      }

      if (key == Keys.DELETE || key == Keys.BACKSPACE) {
         if (this.stringing) {
            this.dropBead(this.bead);
         } else {
            this.dropSticker();
         }

         return true;
      }

      int dx = key == Keys.LEFT ? -1 : key == Keys.RIGHT ? 1 : 0;
      int dy = key == Keys.UP ? 1 : key == Keys.DOWN ? -1 : 0;
      if (dx != 0 && this.stringing && this.bead >= 0) {
         int to = Math.max(0, Math.min(this.look.own.size() - 1, this.bead + dx));
         if (alt) {
            this.moveBead(this.bead, to);
         } else {
            this.choose(to);
         }

         return true;
      }

      if ((dx != 0 || dy != 0) && !this.stringing && this.sticker >= 0) {
         this.keep();
         Look.Sticker s = this.look.stickers.get(this.sticker);
         s.u = Math.max(-37, Math.min(37, s.u + dx));
         s.v = Math.max(-74, Math.min(74, s.v + dy));
         this.wear();
         return true;
      }

      return false;
   }

   private void back() {
      if (this.bead >= 0 || this.sticker >= 0) {
         this.bead = -1;
         this.sticker = -1;
         this.all();
      } else if (this.stringing) {
         this.strung();
      } else {
         this.closed = true;
      }
   }

   // ------------------------------------------------------------ changes

   private void keep() {
      String now = this.look.write();
      if (!now.equals(this.undo.peekLast())) {
         this.undo.addLast(now);
         if (this.undo.size() > UNDOS) {
            this.undo.removeFirst();
         }
      }

      this.redo.clear();
      this.dock.dirty = true;
   }

   private void wear() {
      this.cases.wear(this.look.copy());
   }

   private void changed() {
      this.wear();
      this.all();
   }

   public void undo(boolean again) {
      java.util.ArrayDeque<String> from = again ? this.redo : this.undo;
      java.util.ArrayDeque<String> to = again ? this.undo : this.redo;
      String now = this.look.write();
      String s = from.pollLast();
      // What was kept without anything having changed.
      while (s != null && s.equals(now)) {
         s = from.pollLast();
      }

      Look l = Look.read(s);
      if (l == null) {
         this.dock.dirty = true;
         return;
      }

      to.addLast(now);
      this.typing = null;
      this.look = l;
      if (this.sticker >= l.stickers.size()) {
         this.sticker = -1;
      }

      if (!l.strap.equals("own")) {
         this.stringing = false;
      }

      if (!this.stringing || this.bead >= l.own.size()) {
         this.bead = -1;
      }

      this.changed();
   }

   private void put(Look l) {
      this.keep();
      this.look = l;
      this.sticker = -1;
      this.changed();
      if (!this.stage.showsBack()) {
         this.stage.face(Math.PI);
      }
   }

   private String said;
   private boolean saidUndo;
   private long saidUntil;

   private void say(String s, boolean undo) {
      this.said = s;
      this.saidUndo = undo;
      this.saidUntil = System.nanoTime() / 1_000_000L + 3400L;
      this.dock.dirty = true;
   }

   private static final float[][] SPOTS = {{0, 5}, {-14, -22}, {14, -22}, {-14, 28}, {14, 20}, {0, -48}, {-18, -50}, {18, -50}, {16, 48}, {0, -10}};

   private void addSticker(String art) {
      if (this.look.stickers.size() >= Look.MAX_STICKERS) {
         this.say(Look.MAX_STICKERS + " stickers is the most. Remove one first.", false);
         return;
      }

      this.keep();
      float u = this.random.nextInt(30) - 15;
      float v = this.random.nextInt(60) - 45;
      for (float[] s : SPOTS) {
         if (this.look.stickers.stream().allMatch(q -> Math.hypot(q.u - s[0], q.v - s[1]) > 12.0)) {
            u = s[0];
            v = s[1];
            break;
         }
      }

      this.look.stickers.add(new Look.Sticker(art, u, v, 26.0F, 0.0F, false, true));
      this.sticker = this.look.stickers.size() - 1;
      this.scrolls.put(this.place(), 0.0F);
      if (!this.stage.showsBack()) {
         this.stage.face(Math.PI);
      }

      this.changed();
   }

   private void dropSticker() {
      if (this.sticker >= 0 && this.sticker < this.look.stickers.size()) {
         this.keep();
         this.look.stickers.remove(this.sticker);
         this.sticker = -1;
         this.changed();
         this.say("Sticker removed", true);
      }
   }

   private void picture(boolean onBead) {
      dev.ossphone.os.Device.get().pickFiles("Pictures", new String[]{"png", "jpg", "jpeg", "bmp", "gif"}, files -> {
         if (!files.isEmpty()) {
            this.bring(files.get(0), onBead);
         }
      });
   }

   /** Files that were dropped on the window. */
   public void dropped(List<Path> files) {
      if (!files.isEmpty()) {
         this.bring(files.get(0), this.stringing);
      }
   }

   private void bring(Path file, boolean onBead) {
      Thread.ofVirtual().start(() -> {
         String id = MyPictures.add(file);
         this.mine = null;
         this.later.add(() -> {
            if (id == null) {
               this.say("That picture could not be read", false);
            } else if (onBead) {
               this.pictureBead("i:" + id);
            } else {
               this.addSticker("i:" + id);
            }

            this.panel.dirty = true;
         });
      });
   }

   private volatile List<String> mine;

   private List<String> mine() {
      List<String> m = this.mine;
      if (m == null) {
         this.mine = m = MyPictures.mine();
      }

      return m;
   }

   private void strap(String id) {
      if (!this.look.strap.equals(id)) {
         this.keep();
         this.look.strap = id;
         Beads.Kind k = Beads.STRAPS.get(id);
         if (k != null) {
            this.look.cols = k.colors().clone();
            this.look.cord = k.cord();
         }

         if (!id.isEmpty() && !this.look.cased()) {
            this.look.style = 's';
         }

         this.changed();
      }
   }

   private void string() {
      this.keep();
      Look l = this.look;
      if (l.own == null || !l.strap.isEmpty() && !l.strap.equals("own")) {
         boolean other = !l.strap.isEmpty() && !l.strap.equals("own");
         String from = other ? l.strap : "pearls";
         l.own = Beads.pattern(from, other ? l.cols : Beads.STRAPS.get(from).colors(), l.name);
         l.repeat = !from.equals("name");
         if (!other) {
            l.cord = Beads.STRAPS.get(from).cord();
         }
      }

      l.strap = "own";
      if (!l.cased()) {
         l.style = 's';
      }

      this.stringing = true;
      this.sticker = -1;
      this.bead = -1;
      this.laneAt = 0.0F;
      this.stage.aimZoom = 1.0;
      this.stage.face(Math.PI);
      this.changed();
   }

   private void strung() {
      this.stringing = false;
      this.bead = -1;
      this.tab = "strap";
      this.stage.aimZoom = 1.0;
      this.all();
   }

   private void addBeads(List<Look.Bead> list) {
      List<Look.Bead> b = this.look.own;
      int room = Look.MAX_BEADS - b.size();
      if (room <= 0) {
         this.say(Look.MAX_BEADS + " beads is the most. Remove one first.", false);
         return;
      }

      this.keep();
      list = list.subList(0, Math.min(room, list.size()));
      int at = this.bead >= 0 ? this.bead + 1 : b.size();
      b.addAll(at, list);
      if (this.bead >= 0) {
         this.bead += list.size();
      }

      this.shows = at + list.size() - 1;
      this.changed();
   }

   private void pictureBead(String mark) {
      if (this.look.own == null || !this.stringing) {
         return;
      }

      if (mark.startsWith("i:")) {
         java.util.Set<String> have = new java.util.HashSet<>();
         this.look.own.stream().filter(b -> b.mark.startsWith("i:")).forEach(b -> have.add(b.mark));
         if (!have.contains(mark) && have.size() >= Look.MAX_OWN_BEADS) {
            this.say(Look.MAX_OWN_BEADS + " pictures of your own is the most on one strap.", false);
            return;
         }
      }

      this.addBeads(List.of(new Look.Bead("coin", 0xFFFFFF, 1.0F, mark)));
   }

   private void choose(int i) {
      this.bead = this.bead == i ? -1 : i;
      this.shows = this.bead;
      this.all();
   }

   private void dropBead(int i) {
      if (this.stringing && i >= 0 && i < this.look.own.size()) {
         this.keep();
         this.look.own.remove(i);
         this.bead = this.bead == i ? Math.min(i, this.look.own.size() - 1) : this.bead > i ? this.bead - 1 : this.bead;
         this.changed();
      }
   }

   private void moveBead(int from, int to) {
      if (from != to) {
         this.keep();
         this.look.own.add(to, this.look.own.remove(from));
         this.bead = to;
         this.shows = to;
         this.changed();
      }
   }

   private <T> T any(List<T> of) {
      return of.get(this.random.nextInt(of.size()));
   }

   private int color() {
      return SWATCH[this.random.nextInt(SWATCH.length)];
   }

   private void mix() {
      this.keep();
      this.typing = null;
      Look l = this.look;
      if (this.stringing) {
         List<Integer> c = new ArrayList<>();
         for (int s : SWATCH) {
            c.add(s);
         }

         java.util.Collections.shuffle(c, this.random);
         String big = this.any(Beads.SHAPES.keySet().stream().filter(s -> !List.of("ball", "disc", "coin").contains(s)).toList());
         String small = this.any(List.of("ball", "ball", "cube", "oval"));
         int n = 2 + this.random.nextInt(3);
         List<Look.Bead> b = new ArrayList<>();
         for (int i = 0; i < n; i++) {
            b.add(new Look.Bead(small, c.get(i % 2), 1.0F, ""));
         }

         b.add(new Look.Bead("disc", c.get(2), 1.0F, ""));
         b.add(new Look.Bead(big, c.get(2), 1.0F, ""));
         b.add(new Look.Bead("disc", c.get(2), 1.0F, ""));
         if (this.random.nextBoolean()) {
            b.add(new Look.Bead("coin", 0xFFFFFF, 1.0F, this.any(List.of("p:heart", "p:cat", "v:smile", "v:moon", "p:ghost", "v:clover"))));
         }

         l.own = b;
         l.repeat = true;
         this.bead = -1;
         this.changed();
         return;
      }

      l.phone = this.random.nextInt(6);
      l.style = this.any(List.of('s', 's', 'b'));
      l.color = this.color();
      l.corner = this.color();
      l.solid = this.any(List.of(0.12F, 0.2F, 0.45F, 1.0F, 1.0F));
      l.matte = this.random.nextInt(3) == 0;
      l.strap = this.any(List.of("pearls", "blocks", "candy", "stars", "rope"));
      l.cols = Beads.STRAPS.get(l.strap).colors().clone();
      l.cord = Beads.STRAPS.get(l.strap).cord();
      List<String> arts = new ArrayList<>(Art.NAMES.keySet());
      java.util.Collections.shuffle(arts, this.random);
      l.stickers = new ArrayList<>();
      int most = 5 + this.random.nextInt(3);
      for (String a : arts) {
         for (int t = 0; t < 30 && l.stickers.size() < most; t++) {
            float s = 17.0F + this.random.nextFloat() * 17.0F;
            float u = (this.random.nextFloat() * 2.0F - 1.0F) * (35.0F - s * 0.55F);
            float v = (this.random.nextFloat() * 2.0F - 1.0F) * (72.0F - s * 0.55F);
            if (!(u < 4.0F && v > 38.0F - s / 2.0F) && l.stickers.stream().allMatch(q -> Math.hypot(q.u - u, q.v - v) > (q.size + s) * 0.52)) {
               l.stickers.add(new Look.Sticker(a, u, v, s, this.random.nextFloat() * 0.7F - 0.35F, l.solid < 0.5F && this.random.nextInt(3) == 0, true));
               break;
            }
         }
      }

      this.sticker = -1;
      if (!this.stage.showsBack()) {
         this.stage.face(Math.PI);
      }

      this.changed();
   }

   private static Look ready(char style, int color, int corner, float solid, boolean matte, String strap, Object... stickers) {
      Look l = new Look();
      l.style = style;
      l.color = color;
      l.corner = corner;
      l.solid = solid;
      l.matte = matte;
      l.strap = strap;
      Beads.Kind k = Beads.STRAPS.get(strap);
      if (k != null) {
         l.cols = k.colors().clone();
         l.cord = k.cord();
      }

      for (int i = 0; i < stickers.length; i += 6) {
         float[] f = new float[4];
         for (int n = 0; n < 4; n++) {
            f[n] = ((Number)stickers[i + 1 + n]).floatValue();
         }

         l.stickers.add(new Look.Sticker((String)stickers[i], f[0], f[1], f[2], f[3], (Boolean)stickers[i + 5], true));
      }

      return l;
   }

   private static final Map<String, Look> READY = new LinkedHashMap<>();

   static {
      READY.put("Clear", ready('s', 0xFFFFFF, 0xFFFFFF, 0.14F, false, "pearls"));
      READY.put("Sweet", ready('b', 0xFFFFFF, 0xFF8FB8, 0.14F, false, "pearls", "v:rainbow", 9, 12, 34, -0.1, false, "p:heart", -17, -14, 22, 0.2, false, "p:cake", 15, -24, 24, 0.12, false, "p:cat", -13, -46, 28, -0.1, false, "v:star", 19, -54, 17, 0.3, false));
      READY.put("Miner", ready('b', 0x3F7D45, 0x6B4A2E, 1.0F, true, "blocks", "p:pick", -13, 4, 32, -0.1, false, "p:gem", 16, -16, 26, 0.12, false, "p:sword", -14, -44, 32, 0, false, "p:shroom", 17, -52, 24, 0.1, false));
      READY.put("Night", ready('s', 0x2A3360, 0x2A3360, 1.0F, true, "stars", "v:moon", 10, 4, 38, 0.1, false, "v:star", -20, 24, 15, 0.2, false, "v:star", -16, -30, 20, -0.2, false, "p:ghost", 12, -46, 28, 0.08, false));
      READY.put("Sunny", ready('s', 0xFFD23F, 0xFFD23F, 0.45F, false, "candy", "v:smile", 0, -10, 40, 0, false, "v:flower", -20, -52, 20, 0.1, false, "v:flower", 21, -50, 17, 0, false));
      READY.put("Plain", ready('s', 0x1F2125, 0x1F2125, 1.0F, true, ""));
   }

   // ------------------------------------------------------------ letters and small pieces

   private static PhoneOS.Fonts fonts() {
      return PhoneOS.FONTS.system();
   }

   private static Font plain(float s) {
      return fonts().thai(s);
   }

   private static Font bold(float s) {
      return fonts().thaiBold(s);
   }

   private static final Graphics2D RULER = Art.graphics(Art.canvas(1, 1));

   private static float wide(Font f, String s) {
      return Ui.width(RULER, f, s);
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

   private static final Icons.Glyph UNDO = arrow(true);
   private static final Icons.Glyph REDO = arrow(false);
   private static final Icons.Glyph MIX = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.fill(spark(cx - size * 0.08F, cy + size * 0.06F, size * 0.4F));
      g.fill(spark(cx + size * 0.32F, cy - size * 0.28F, size * 0.19F));
   };

   private static Shape spark(float x, float y, float r) {
      Path2D.Float p = new Path2D.Float();
      p.moveTo(x, y - r);
      p.quadTo(x + r * 0.16F, y - r * 0.16F, x + r, y);
      p.quadTo(x + r * 0.16F, y + r * 0.16F, x, y + r);
      p.quadTo(x - r * 0.16F, y + r * 0.16F, x - r, y);
      p.quadTo(x - r * 0.16F, y - r * 0.16F, x, y - r);
      return p;
   }

   private void button(Page p, String id, String label, Icons.Glyph icon, float x, float y, float w, float h, Color back, Color c, Runnable then) {
      boolean hot = then != null && this.hot(id);
      p.fill(x, y, w, h, h * 0.36F, back);
      if (hot) {
         p.fill(x, y, w, h, h * 0.36F, HOVER);
      }

      Font f = bold(13.0F);
      Color ink = then == null ? FAINT : c;
      if (icon == null) {
         p.center(f, ink, label, x + w * 0.5F, y + h * 0.5F + 4.6F);
      } else {
         float all = wide(f, label) + (label.isEmpty() ? 0.0F : 22.0F);
         float from = x + (w - all) * 0.5F;
         p.op(g -> icon.draw(g, label.isEmpty() ? x + w * 0.5F : from + 7.0F, y + h * 0.5F, 15.0F, ink));
         p.text(f, ink, label, from + 22.0F, y + h * 0.5F + 4.6F);
      }

      if (then != null) {
         p.hit(id, x, y, w, h, then, null);
      }
   }

   private void label(Page p, String s, String right) {
      p.text(bold(12.5F), SOFT, s, 2.0F * IN, p.y + 12.0F);
      if (right != null) {
         p.right(plain(12.5F), FAINT, right, SIDE - 2.0F * IN, p.y + 12.0F);
      }

      p.y += 20.0F;
   }

   /** A card behind what {@code inside} puts there. */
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

   private static final float WIDE = SIDE - 4.0F * IN;

   private void choice(Page p, String id, String[] names, int now, IntConsumer then) {
      float x = 2.0F * IN;
      float y = p.y;
      float one = WIDE / names.length;
      p.fill(x, y, WIDE, 32.0F, 10.0F, FIELD);
      for (int i = 0; i < names.length; i++) {
         float at = x + one * i;
         boolean on = i == now;
         if (on) {
            p.fill(at + 2.0F, y + 2.0F, one - 4.0F, 28.0F, 8.5F, new Color(110, 113, 126));
         } else if (this.hot(id + i)) {
            p.fill(at + 2.0F, y + 2.0F, one - 4.0F, 28.0F, 8.5F, HOVER);
         }

         p.center(bold(12.5F), on ? TEXT : SOFT, names[i], at + one * 0.5F, y + 20.5F);
         int k = i;
         p.hit(id + i, at, y, one, 32.0F, on ? () -> { } : () -> then.accept(k), null);
      }

      p.y += 32.0F;
   }

   private void slider(Page p, String name, double least, double most, double now, DoubleFunction<String> shown, DoubleConsumer then) {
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
      p.hit("slide " + name, x, y - 12.0F, WIDE, 24.0F, null, (fx, fy, down) -> {
         if (down) {
            this.keep();
         }

         then.accept(least + (most - least) * Math.max(0.0, Math.min(1.0, (fx * WIDE - 9.0F) / (WIDE - 18.0F))));
         this.wear();
         this.panel.dirty = true;
         this.dock.dirty |= this.stringing;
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
         this.keep();
         then.run();
         this.changed();
      }, null);
      p.y += hint == null ? 27.0F : 34.0F;
   }

   // ---- colors

   /** The color that is being mixed, or null: only one at a time. */
   private String mixing;
   private float[] mixed = {0, 0, 0};

   private void swatch(Page p, String id, float x, float y, float d, int color, boolean on, Runnable then) {
      boolean hot = this.hot(id);
      p.op(g -> {
         float r = on ? d * 0.5F - 3.5F : d * 0.5F - (hot ? 0.0F : 1.0F);
         g.setColor(new Color(color));
         g.fill(new Ellipse2D.Float(x + d * 0.5F - r, y + d * 0.5F - r, r * 2.0F, r * 2.0F));
         g.setColor(new Color(255, 255, 255, 40));
         g.setStroke(new BasicStroke(1.0F));
         g.draw(new Ellipse2D.Float(x + d * 0.5F - r, y + d * 0.5F - r, r * 2.0F, r * 2.0F));
         if (on) {
            g.setColor(Color.WHITE);
            g.setStroke(new BasicStroke(2.0F));
            g.draw(new Ellipse2D.Float(x + 1.0F, y + 1.0F, d - 2.0F, d - 2.0F));
         }
      });
      p.hit(id, x, y, d, d, then, null);
   }

   private static final Color[] WHEEL = {new Color(0xFF453A), new Color(0xFFD60A), new Color(0x30D158), new Color(0x64D2FF), new Color(0x5E5CE6), new Color(0xFF375F), new Color(0xFF453A)};
   private static final float[] SEVENTHS = {0, 1 / 6F, 2 / 6F, 3 / 6F, 4 / 6F, 5 / 6F, 1};

   private void wheel(Page p, String id, float x, float y, float d, boolean on, Runnable then) {
      p.op(g -> {
         for (int i = 0; i < 24; i++) {
            g.setColor(Color.getHSBColor(i / 24.0F, 0.8F, 1.0F));
            g.fill(new Arc2D.Float(x + 1.0F, y + 1.0F, d - 2.0F, d - 2.0F, i * 15.0F, 16.0F, Arc2D.PIE));
         }

         g.setColor(new Color(34, 35, 42));
         g.fill(new Ellipse2D.Float(x + 4.0F, y + 4.0F, d - 8.0F, d - 8.0F));
         g.setColor(Color.WHITE);
         g.setStroke(new BasicStroke(1.8F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
         float c = x + d * 0.5F;
         float m = y + d * 0.5F;
         float r = d * 0.15F;
         g.draw(new java.awt.geom.Line2D.Float(c - r, m, c + r, m));
         if (!on) {
            g.draw(new java.awt.geom.Line2D.Float(c, m - r, c, m + r));
         }
      });
      p.hit(id, x, y, d, d, then, null);
   }

   private void open(String id, int color) {
      this.mixing = id.equals(this.mixing) ? null : id;
      Color.RGBtoHSB(color >> 16 & 255, color >> 8 & 255, color & 255, this.mixed);
      this.panel.dirty = true;
   }

   private void colors(Page p, String name, int now, IntConsumer then) {
      this.label(p, name, null);
      float d = (WIDE + 5.0F) / 11.0F - 1.0F;
      float gap = (WIDE - d * 11.0F) / 10.0F;
      for (int i = 0; i <= SWATCH.length; i++) {
         float x = 2.0F * IN + (d + gap) * i;
         if (i == SWATCH.length) {
            this.wheel(p, "wheel " + name, x, p.y, d, name.equals(this.mixing), () -> this.open(name, now));
         } else {
            int c = SWATCH[i];
            this.swatch(p, "swatch " + name + i, x, p.y, d, c, c == now, () -> {
               this.keep();
               then.accept(c);
               Color.RGBtoHSB(c >> 16 & 255, c >> 8 & 255, c & 255, this.mixed);
               this.changed();
            });
         }
      }

      p.y += d;
      this.mixer(p, name, now, then);
   }

   private void mixer(Page p, String name, int now, IntConsumer then) {
      if (!name.equals(this.mixing)) {
         return;
      }

      p.y += 12.0F;
      float x = 2.0F * IN;
      float y = p.y;
      float high = 104.0F;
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
         knob(g, x + 8.0F + (WIDE - 16.0F) * sat, y + 8.0F + (high - 16.0F) * (1.0F - bright), 7.0F, new Color(now));
         knob(g, x + 7.0F + (WIDE - 14.0F) * hue, y + high + 17.0F, 8.0F, Color.getHSBColor(hue, 1.0F, 1.0F));
      });
      Drag done = (fx, fy, down) -> {
         then.accept(Color.HSBtoRGB(this.mixed[0], this.mixed[1], this.mixed[2]) & 0xFFFFFF);
         this.wear();
         this.all();
      };
      p.hit("mix " + name, x, y, WIDE, high, null, (fx, fy, down) -> {
         if (down) {
            this.keep();
         }

         this.mixed[1] = Math.max(0.0F, Math.min(1.0F, (fx * WIDE - 8.0F) / (WIDE - 16.0F)));
         this.mixed[2] = 1.0F - Math.max(0.0F, Math.min(1.0F, (fy * high - 8.0F) / (high - 16.0F)));
         done.at(fx, fy, down);
      });
      p.hit("hue " + name, x, y + high + 5.0F, WIDE, 24.0F, null, (fx, fy, down) -> {
         if (down) {
            this.keep();
         }

         this.mixed[0] = Math.max(0.0F, Math.min(0.999F, (fx * WIDE - 7.0F) / (WIDE - 14.0F)));
         done.at(fx, fy, down);
      });
      p.y += high + 24.0F;
   }

   private static void knob(Graphics2D g, float x, float y, float r, Color c) {
      g.setColor(new Color(0, 0, 0, 80));
      g.fill(new Ellipse2D.Float(x - r - 1.0F, y - r, r * 2.0F + 2.0F, r * 2.0F + 2.0F));
      g.setColor(Color.WHITE);
      g.fill(new Ellipse2D.Float(x - r, y - r, r * 2.0F, r * 2.0F));
      g.setColor(c);
      g.fill(new Ellipse2D.Float(x - r + 2.0F, y - r + 2.0F, r * 2.0F - 4.0F, r * 2.0F - 4.0F));
   }

   /** Round wells for several colors in a row; the one that is open has its mixer below. */
   private void wells(Page p, String title, String[] names, int[] colors, java.util.function.BiConsumer<Integer, Integer> then) {
      this.label(p, title, null);
      float d = 34.0F;
      float step = Math.min(62.0F, WIDE / names.length);
      int open = -1;
      for (int i = 0; i < names.length; i++) {
         String id = title + " " + names[i];
         float x = 2.0F * IN + step * i;
         int c = colors[i];
         boolean on = id.equals(this.mixing);
         this.swatch(p, "well " + id, x + 4.0F, p.y, d, c, on, () -> this.open(id, c));
         p.center(plain(11.0F), on ? TEXT : FAINT, names[i], x + 4.0F + d * 0.5F, p.y + d + 14.0F);
         open = on ? i : open;
      }

      p.y += d + 18.0F;
      if (open >= 0) {
         int k = open;
         this.mixer(p, title + " " + names[k], colors[k], c -> then.accept(k, c));
      }
   }

   // ---- text

   private void field(Page p, String id, float x, float w, String now, String empty, int most, Consumer<String> then, Runnable enter) {
      boolean on = id.equals(this.typing);
      String shown = on ? this.typed : now;
      float y = p.y;
      p.fill(x, y, w, 34.0F, 10.0F, FIELD);
      if (on) {
         p.ring(x + 0.75F, y + 0.75F, w - 1.5F, 32.5F, 9.5F, 1.5F, BLUE);
      }

      boolean caret = on && this.blink % 2L == 0L;
      Font f = bold(14.0F);
      p.op(g -> {
         Shape clip = g.getClip();
         g.clip(new Rectangle2D.Float(x + 9.0F, y, w - 14.0F, 34.0F));
         float wide = Ui.width(g, f, shown);
         float from = x + 11.0F - Math.max(0.0F, wide - (w - 26.0F));
         if (shown.isEmpty()) {
            Ui.text(g, plain(14.0F), FAINT, empty, x + 11.0F, y + 22.0F);
         } else {
            Ui.text(g, f, TEXT, shown, from, y + 22.0F);
         }

         if (caret) {
            g.setColor(BLUE);
            g.fill(new Rectangle2D.Float(from + wide + 1.0F, y + 9.0F, 1.6F, 16.0F));
         }

         g.setClip(clip);
      });
      p.hit("type " + id, x, y, w, 34.0F, () -> {
         if (!id.equals(this.typing)) {
            this.typing = id;
            this.typed = now;
            this.longestText = most;
            this.whenTyped = then;
            this.whenEntered = enter;
            this.typedYet = false;
            this.blink = System.nanoTime() / 530_000_000L;
            this.panel.dirty = true;
         }
      }, null);
      if (on) {
         this.whenTyped = then;
         this.whenEntered = enter;
      }
   }

   // ------------------------------------------------------------ the panel on the right

   private final Map<String, Float> scrolls = new java.util.HashMap<>();
   private float longest;
   private float slide;

   private String place() {
      return this.stringing ? this.bead >= 0 ? "bead" : "tray " + this.tray : this.tab;
   }

   private float scrolled() {
      return this.scrolls.getOrDefault(this.place(), 0.0F);
   }

   private void show(String tab) {
      if (!this.tab.equals(tab)) {
         List<String> order = List.of("case", "stickers", "strap", "looks");
         this.slide = Math.signum(order.indexOf(tab) - order.indexOf(this.tab)) * 26.0F;
         this.tab = tab;
         this.mixing = null;
         this.typing = null;
         if (!tab.equals("stickers")) {
            this.sticker = -1;
         }
      }

      this.all();
   }

   private void panel(Page p) {
      Pane q = this.panel;
      q.x = this.w - SIDE - 14.0F;
      q.y = 14.0F;
      q.w = SIDE;
      q.h = this.h - 28.0F;
      p.fill(0.0F, 0.0F, SIDE, q.h, 24.0F, GLASS);
      p.ring(0.5F, 0.5F, SIDE - 1.0F, q.h - 1.0F, 23.5F, 1.0F, LINE);
      float top;
      if (this.stringing) {
         Look.Bead b = this.bead >= 0 ? this.look.own.get(this.bead) : null;
         boolean hot = this.hot("up");
         p.fill(IN, 14.0F, 32.0F, 32.0F, 16.0F, hot ? new Color(255, 255, 255, 46) : FIELD);
         p.op(g -> Icons.CHEVRON_LEFT.draw(g, IN + 15.0F, 30.0F, 15.0F, TEXT));
         p.hit("up", IN, 10.0F, 40.0F, 40.0F, b != null ? () -> this.choose(this.bead) : this::strung, null);
         p.text(bold(17.0F), TEXT, b != null ? "Bead " + (this.bead + 1) : "Your Beads", IN + 44.0F, 36.0F);
         if (b != null) {
            p.picture(Art.bead(b.shape, b.color, b.mark), SIDE - IN - 36.0F, 12.0F, 36.0F);
         }

         top = 58.0F;
         if (b == null) {
            this.tabs(p, 58.0F, new String[]{"shapes", "letters", "pictures", "string"}, new String[]{"Shapes", "Letters", "Pictures", "Strap"}, this.tray, t -> {
               this.tray = t;
               this.mixing = null;
               this.typing = null;
               this.panel.dirty = true;
            });
            top = 106.0F;
         }
      } else {
         this.tabs(p, 14.0F, new String[]{"case", "stickers", "strap", "looks"}, new String[]{"Case", "Stickers", "Strap", "Looks"}, this.tab, this::show);
         top = 62.0F;
      }

      float head = top;
      float foot = q.h - 66.0F;
      float scroll = Math.min(this.scrolled(), Math.max(0.0F, this.longest));
      p.top = head;
      p.bottom = foot;
      float side = this.slide;
      p.op(g -> {
         g.clip(new Rectangle2D.Float(0.0F, head, SIDE, foot - head));
         g.translate(side, 0.0F);
      });
      p.y = head - scroll;
      if (this.stringing) {
         if (this.bead >= 0) {
            this.beadTools(p);
         } else {
            this.trayTools(p);
         }
      } else {
         switch (this.tab) {
            case "stickers" -> this.stickerTools(p);
            case "strap" -> this.strapTools(p);
            case "looks" -> this.lookTools(p);
            default -> this.caseTools(p);
         }
      }

      float all = p.y + scroll - head;
      this.longest = Math.max(0.0F, all - (foot - head));
      if (scroll > this.longest) {
         // It got shorter.
         this.scrolls.put(this.place(), this.longest);
         q.dirty = true;
      }

      p.top = -1.0E6F;
      p.bottom = 1.0E6F;
      boolean more = this.longest > 1.0F;
      float seen = foot - head;
      float long2 = this.longest;
      p.op(g -> {
         g.translate(-side, 0.0F);
         g.setClip(null);
         if (more) {
            g.setColor(new Color(255, 255, 255, 60));
            float bar = Math.max(28.0F, seen * seen / all);
            g.fill(Ui.round(SIDE - 6.0F, head + 2.0F + (seen - bar - 4.0F) * scroll / long2, 3.0F, bar, 1.5F));
            if (scroll < long2 - 2.0F) {
               g.setPaint(new GradientPaint(0.0F, foot - 26.0F, new Color(24, 25, 31, 0), 0.0F, foot, new Color(24, 25, 31, 235)));
               g.fill(new Rectangle2D.Float(IN, foot - 26.0F, SIDE - 2.0F * IN - 1.0F, 26.0F));
            }
         }

         g.setColor(LINE);
         g.fill(new Rectangle2D.Float(IN, foot, SIDE - 2.0F * IN, 1.0F));
      });
      this.button(p, "done", "Done", null, IN, q.h - 52.0F, SIDE - 2.0F * IN, 38.0F, BLUE, Color.WHITE, this.stringing ? this::strung : () -> this.closed = true);
   }

   private void tabs(Page p, float y, String[] ids, String[] names, String now, Consumer<String> then) {
      float x = IN;
      float all = SIDE - 2.0F * IN;
      float one = all / ids.length;
      p.fill(x, y, all, 36.0F, 12.0F, FIELD);
      for (int i = 0; i < ids.length; i++) {
         boolean on = ids[i].equals(now);
         float at = x + one * i;
         if (on) {
            p.fill(at + 2.5F, y + 2.5F, one - 5.0F, 31.0F, 10.0F, new Color(245, 246, 250));
         } else if (this.hot("tab " + ids[i])) {
            p.fill(at + 2.5F, y + 2.5F, one - 5.0F, 31.0F, 10.0F, HOVER);
         }

         p.center(bold(13.0F), on ? new Color(26, 27, 33) : SOFT, names[i], at + one * 0.5F, y + 22.8F);
         String id = ids[i];
         p.hit("tab " + id, at, y, one, 36.0F, () -> then.accept(id), null);
      }
   }

   private void note(Page p, String... lines) {
      for (String s : lines) {
         for (String line : Ui.lines(RULER, plain(12.5F), s, WIDE)) {
            p.text(plain(12.5F), SOFT, line, 2.0F * IN, p.y + 13.0F);
            p.y += 18.0F;
         }
      }

      p.y += 6.0F;
   }

   // ---- case

   private void caseTools(Page p) {
      Look l = this.look;
      String[] names = {"No case", "Smooth", "Bumper"};
      String kinds = "nsb";
      float gap = 8.0F;
      float one = (SIDE - 2.0F * IN - gap * 2.0F) / 3.0F;
      for (int i = 0; i < 3; i++) {
         float x = IN + (one + gap) * i;
         float y = p.y;
         char kind = kinds.charAt(i);
         boolean on = l.style == kind;
         p.fill(x, y, one, 108.0F, 16.0F, on ? new Color(10, 132, 255, 52) : this.hot("style " + kind) ? new Color(255, 255, 255, 30) : CARD);
         if (on) {
            p.ring(x + 1.0F, y + 1.0F, one - 2.0F, 106.0F, 15.0F, 2.0F, BLUE);
         }

         int phone = OssConfig.swatch(l.phone);
         int color = l.color;
         int corner = l.corner;
         float solid = l.solid;
         p.op(g -> back(g, x + one * 0.5F, y + 44.0F, 66.0F, phone, kind, color, corner, solid, null, null));
         p.center(bold(12.5F), on ? TEXT : SOFT, names[i], x + one * 0.5F, y + 97.0F);
         p.hit("style " + kind, x, y, one, 108.0F, () -> {
            if (this.look.style != kind) {
               this.keep();
               this.look.style = kind;
               this.changed();
            }
         }, null);
      }

      p.y += 118.0F;
      if (l.cased()) {
         this.card(p, () -> {
            this.slider(p, "See-through", 0.0, 1.0, 1.0 - l.solid, v -> v > 0.985 ? Lang.of("Clear", "See-through") : v < 0.015 ? "Solid" : Math.round(v * 100.0) + "%", v -> this.look.solid = 1.0F - (float)v);
            p.y += 6.0F;
            this.toggle(p, "Matte", null, l.matte, () -> this.look.matte = !this.look.matte);
         });
         this.card(p, () -> {
            this.colors(p, "Case color", l.color, c -> this.look.color = c);
            if (l.style == 'b') {
               p.y += 14.0F;
               this.colors(p, "Corner color", l.corner, c -> this.look.corner = c);
            }
         });
      }

      this.card(p, () -> {
         this.label(p, "Phone color", OssConfig.COLOR_NAMES[Math.floorMod(l.phone, 6)]);
         float d = 34.0F;
         float step = (WIDE - d) / 5.0F;
         for (int i = 0; i < 6; i++) {
            int k = i;
            this.swatch(p, "phone " + i, 2.0F * IN + step * i, p.y, d, OssConfig.swatch(i), i == l.phone, () -> {
               this.keep();
               this.look.phone = k;
               this.changed();
            });
         }

         p.y += d;
      });
   }

   /** The back of a phone, flat; the sheets of its stickers may be there or not. */
   private static void back(Graphics2D g, float cx, float cy, float high, int phone, char style, int color, int corner, float solid, BufferedImage under, BufferedImage on) {
      double s = high / 150.0;
      java.awt.geom.AffineTransform was = g.getTransform();
      g.translate(cx, cy);
      g.scale(s, s);
      Shape body = Ui.round(-35.5F, -73.3F, 71.0F, 146.6F, 14.0F);
      g.setColor(new Color(phone));
      g.fill(body);
      g.setPaint(new GradientPaint(-30.0F, -70.0F, new Color(255, 255, 255, 60), 30.0F, 70.0F, new Color(0, 0, 0, 50)));
      g.fill(body);
      if (under != null) {
         sheet(g, under);
      }

      if (style != 'n') {
         float o = style == 'b' ? 3.2F : 2.4F;
         java.awt.geom.Area a = new java.awt.geom.Area(Ui.round(-35.5F - o, -73.3F - o, 71.0F + o * 2.0F, 146.6F + o * 2.0F, 16.0F));
         a.subtract(new java.awt.geom.Area(Ui.round(-33.0F, -70.6F, 29.5F, 29.4F, 8.0F)));
         int see = Math.round(255.0F * Math.min(1.0F, solid + (1.0F - solid) * 0.1F));
         g.setColor(new Color(color >> 16 & 255, color >> 8 & 255, color & 255, see));
         g.fill(a);
         if (solid > 0.5F) {
            g.setPaint(new GradientPaint(-30.0F, -70.0F, new Color(255, 255, 255, 44), 30.0F, 70.0F, new Color(0, 0, 0, 56)));
            g.fill(a);
         }

         Color rim = new Color(color >> 16 & 255, color >> 8 & 255, color & 255, 235);
         g.setColor(rim);
         g.setStroke(new BasicStroke(3.0F));
         g.draw(Ui.round(-36.5F, -74.3F, 73.0F, 148.6F, 15.0F));
         g.setColor(new Color(255, 255, 255, 110));
         g.setStroke(new BasicStroke(1.2F));
         g.draw(Ui.round(-33.4F, -71.0F, 30.3F, 30.2F, 8.0F));
         if (style == 'b') {
            g.setColor(new Color(corner));
            for (int i = 0; i < 4; i++) {
               float x = i % 2 == 0 ? -39.4F : 11.4F;
               float y = i < 2 ? -77.2F : 49.2F;
               g.setStroke(new BasicStroke(6.5F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
               g.draw(new Arc2D.Float(x, y, 28.0F, 28.0F, i == 0 ? 90 : i == 1 ? 0 : i == 2 ? 180 : 270, 90, Arc2D.OPEN));
            }
         }
      }

      g.setColor(mixed(phone, 0xFFFFFF, 0.22F));
      g.fill(Ui.round(-31.5F, -69.2F, 26.5F, 26.5F, 7.0F));
      for (float[] e : new float[][]{{-24.0F, -61.6F}, {-12.6F, -50.2F}}) {
         g.setColor(new Color(24, 25, 30));
         g.fill(new Ellipse2D.Float(e[0] - 6.0F, e[1] - 6.0F, 12.0F, 12.0F));
         g.setColor(new Color(74, 88, 130));
         g.fill(new Ellipse2D.Float(e[0] - 2.2F, e[1] - 2.2F, 4.4F, 4.4F));
      }

      if (on != null) {
         sheet(g, on);
      }

      g.setTransform(was);
   }

   private static void sheet(Graphics2D g, BufferedImage p) {
      java.awt.geom.AffineTransform at = java.awt.geom.AffineTransform.getTranslateInstance(-Art.WIDE / 2.0, -Art.HIGH / 2.0);
      at.scale(Art.WIDE / p.getWidth(), Art.HIGH / p.getHeight());
      g.drawImage(p, at, null);
   }

   private static Color mixed(int a, int b, float t) {
      return new Color(Math.round((a >> 16 & 255) * (1 - t) + (b >> 16 & 255) * t), Math.round((a >> 8 & 255) * (1 - t) + (b >> 8 & 255) * t), Math.round((a & 255) * (1 - t) + (b & 255) * t));
   }

   // ---- stickers

   private void stickerTools(Page p) {
      Look l = this.look;
      if (this.sticker >= 0 && this.sticker < l.stickers.size()) {
         Look.Sticker s = l.stickers.get(this.sticker);
         String art = s.art;
         this.card(p, () -> {
            float y = p.y;
            p.op(g -> draw(g, Art.sprite(art, true), 2.0F * IN - 6.0F, y - 5.0F, 42.0F));
            p.text(bold(14.5F), TEXT, name(art), 2.0F * IN + 44.0F, y + 21.0F);
            boolean hot = this.hot("sticker x");
            p.op(g -> cross(g, SIDE - 2.0F * IN - 13.0F, y + 16.0F, hot));
            p.hit("sticker x", SIDE - 2.0F * IN - 27.0F, y + 2.0F, 28.0F, 28.0F, () -> {
               this.sticker = -1;
               this.all();
            }, null);
            p.y += 42.0F;
            this.slider(p, "Size", 8.0, 70.0, s.size, v -> Math.round(v) + " mm", v -> this.chosen().size = (float)v);
            p.y += 4.0F;
            this.slider(p, "Turn", -180.0, 180.0, Math.toDegrees(s.turn), v -> Math.round(v) + "°", v -> this.chosen().turn = upright(Math.toRadians(v)));
            if (l.cased()) {
               p.y += 8.0F;
               this.choice(p, "layer", new String[]{"On the case", "Under it"}, s.under ? 1 : 0, i -> {
                  this.keep();
                  this.chosen().under = i == 1;
                  this.changed();
               });
               if (s.under && l.opaque()) {
                  p.y += 6.0F;
                  this.note(p, "Hidden: this case is solid.");
                  p.y -= 8.0F;
               }
            }

            p.y += 10.0F;
            this.toggle(p, "White edge", null, s.edge, () -> this.chosen().edge = !s.edge);
            p.y += 10.0F;
            float one = (WIDE - 16.0F) / 3.0F;
            this.button(p, "front", "To front", null, 2.0F * IN, p.y, one, 34.0F, FIELD, TEXT, this.sticker == l.stickers.size() - 1 ? null : () -> {
               this.keep();
               this.look.stickers.add(this.look.stickers.remove(this.sticker));
               this.sticker = this.look.stickers.size() - 1;
               this.changed();
            });
            this.button(p, "copy", "Copy", null, 2.0F * IN + one + 8.0F, p.y, one, 34.0F, FIELD, TEXT, () -> {
               if (this.look.stickers.size() >= Look.MAX_STICKERS) {
                  this.say(Look.MAX_STICKERS + " stickers is the most.", false);
                  return;
               }

               this.keep();
               Look.Sticker c = this.chosen().copy();
               c.u = Math.min(36.0F, c.u + 6.0F);
               c.v = Math.max(-73.0F, c.v - 6.0F);
               this.look.stickers.add(c);
               this.sticker = this.look.stickers.size() - 1;
               this.changed();
            });
            this.button(p, "remove", "Remove", null, 2.0F * IN + (one + 8.0F) * 2.0F, p.y, one, 34.0F, new Color(255, 69, 58, 46), RED, this::dropSticker);
            p.y += 34.0F;
         });
      } else {
         this.note(p, l.stickers.isEmpty() ? "Pick a sticker, then drag it into place." : "Click a sticker on the phone to change it.");
      }

      this.card(p, () -> {
         this.label(p, "Add a sticker", l.stickers.size() + " of " + Look.MAX_STICKERS);
         List<String> all = new ArrayList<>(Art.NAMES.keySet());
         this.mine().forEach(i -> all.add("i:" + i));
         this.grid(p, all, "Your picture", () -> this.picture(false), this::addSticker, (g, a) -> Art.sprite(a, true));
         p.y += 12.0F;
         this.label(p, "Your own words", null);
         String words = "sticker words";
         Runnable add = () -> {
            String t = "sticker words".equals(this.typing) ? this.typed.trim() : this.words.trim();
            if (!t.isEmpty()) {
               this.words = "";
               this.typing = null;
               this.addSticker(String.format("t:%06x:%s", this.textColor, t));
            }
         };
         this.swatch(p, "text color", 2.0F * IN, p.y, 34.0F, this.textColor, "text color".equals(this.mixing), () -> this.open("text color", this.textColor));
         this.field(p, words, 2.0F * IN + 42.0F, WIDE - 42.0F - 62.0F, this.words, "Text", 12, null, add);
         this.button(p, "add text", "Add", null, SIDE - 2.0F * IN - 54.0F, p.y, 54.0F, 34.0F, BLUE, Color.WHITE, add);
         if (words.equals(this.typing)) {
            this.words = this.typed;
         }

         p.y += 34.0F;
         this.mixer(p, "text color", this.textColor, c -> this.textColor = c);
      });
   }

   private String words = "";

   private Look.Sticker chosen() {
      return this.look.stickers.get(Math.max(0, Math.min(this.sticker, this.look.stickers.size() - 1)));
   }

   static String name(String art) {
      return art.startsWith("t:") ? art.substring(9) : Art.NAMES.getOrDefault(art, "Your picture");
   }

   private static void cross(Graphics2D g, float x, float y, boolean hot) {
      g.setColor(hot ? new Color(255, 255, 255, 70) : FIELD);
      g.fill(new Ellipse2D.Float(x - 11.0F, y - 11.0F, 22.0F, 22.0F));
      g.setColor(TEXT);
      g.setStroke(new BasicStroke(1.8F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.draw(new java.awt.geom.Line2D.Float(x - 3.6F, y - 3.6F, x + 3.6F, y + 3.6F));
      g.draw(new java.awt.geom.Line2D.Float(x - 3.6F, y + 3.6F, x + 3.6F, y - 3.6F));
   }

   private interface Face {
      BufferedImage of(Graphics2D g, String art);
   }

   private void grid(Page p, List<String> all, String more, Runnable bring, Consumer<String> then, Face face) {
      int across = 5;
      float one = WIDE / across;
      float y = p.y;
      for (int i = 0; i <= all.size(); i++) {
         float x = 2.0F * IN + one * (i % across);
         float at = y + one * (i / across);
         String art = i < all.size() ? all.get(i) : "";
         String id = "add " + art;
         boolean hot = this.hot(id) || this.hot("forget " + art);
         if (hot) {
            p.fill(x + 1.0F, at + 1.0F, one - 2.0F, one - 2.0F, 12.0F, new Color(255, 255, 255, 30));
         }

         if (i < all.size()) {
            float size = hot ? one - 4.0F : one - 8.0F;
            p.op(g -> draw(g, face.of(g, art), x + (one - size) * 0.5F, at + (one - size) * 0.5F, size));
            p.hit(id, x, at, one, one, () -> then.accept(art), null);
            if (art.startsWith("i:") && hot) {
               p.op(g -> cross(g, x + one - 9.0F, at + 9.0F, true));
               p.hit("forget " + art, x + one - 20.0F, at, 20.0F, 20.0F, () -> {
                  MyPictures.remove(art.substring(2));
                  this.mine = null;
                  this.panel.dirty = true;
               }, null);
            }
         } else {
            p.op(g -> {
               g.setColor(hot ? TEXT : SOFT);
               g.setStroke(new BasicStroke(1.4F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1.0F, new float[]{3.4F, 3.4F}, 0.0F));
               g.draw(Ui.round(x + 6.0F, at + 6.0F, one - 12.0F, one - 12.0F, 10.0F));
            });
            p.op(g -> Icons.PHOTO.draw(g, x + one * 0.5F, at + one * 0.5F, 19.0F, hot ? TEXT : SOFT));
            p.hit(id, x, at, one, one, bring, null);
         }
      }

      p.y += one * (all.size() / across + 1);
      p.text(plain(11.5F), FAINT, Lang.f("{}: click the last one, or drop a file here.", Lang.t(more)), 2.0F * IN, p.y + 10.0F);
      p.y += 14.0F;
   }

   private static final List<Look.Bead> SAMPLE = List.of(new Look.Bead("ball", 0x8A63F0, 1.0F, ""), new Look.Bead("star", 0xFFD23F, 1.0F, ""), new Look.Bead("cube", 0xFFFFFF, 1.0F, "A"), new Look.Bead("flower", 0xFF8FB8, 1.0F, ""), new Look.Bead("cat", 0xFF8A3D, 1.0F, ""), new Look.Bead("ball", 0x34B6C4, 1.0F, ""));

   // ---- strap

   private void strapTools(Page p) {
      Look l = this.look;
      List<String> ids = new ArrayList<>(Beads.STRAPS.keySet());
      ids.add("own");
      ids.add("");
      float gap = 8.0F;
      float one = (SIDE - 2.0F * IN - gap) / 2.0F;
      for (int i = 0; i < ids.size(); i++) {
         String id = ids.get(i);
         float x = IN + (one + gap) * (i % 2);
         float y = p.y + 66.0F * (i / 2);
         boolean on = id.equals(l.strapped() || id.isEmpty() ? l.strap : "-");
         p.fill(x, y, one, 58.0F, 14.0F, on ? new Color(10, 132, 255, 52) : this.hot("strap " + id) ? new Color(255, 255, 255, 30) : CARD);
         if (on) {
            p.ring(x + 1.0F, y + 1.0F, one - 2.0F, 56.0F, 13.0F, 2.0F, BLUE);
         }

         String name = id.isEmpty() ? "No strap" : id.equals("own") ? "Your beads" : Beads.STRAPS.get(id).name();
         if (!id.isEmpty()) {
            List<Look.Bead> b = id.equals("own") ? l.own != null ? copy(l.own) : SAMPLE : Beads.pattern(id, on ? l.cols.clone() : Beads.STRAPS.get(id).colors(), l.name.isBlank() ? "NAME" : l.name);
            int cord = on || id.equals("own") ? l.cord : Beads.STRAPS.get(id).cord();
            boolean rope = id.equals("rope");
            p.op(g -> chain(g, b, x + 8.0F, y + 21.0F, one - 16.0F, cord, rope));
         } else {
            p.op(g -> Icons.BLOCK.draw(g, x + one * 0.5F, y + 21.0F, 20.0F, SOFT));
         }

         p.center(bold(12.0F), on ? TEXT : SOFT, name, x + one * 0.5F, y + 49.0F);
         p.hit("strap " + id, x, y, one, 58.0F, id.equals("own") ? () -> {
            if (this.look.own == null || this.look.strap.equals("own")) {
               this.string();
            } else {
               this.strap("own");
            }
         } : () -> this.strap(id), null);
      }

      p.y += 66.0F * ((ids.size() + 1) / 2) + 2.0F;
      if (!l.strapped()) {
         if (!l.cased()) {
            this.note(p, "The strap hangs on a ring of the case.", "Picking one puts a case on.");
         }

         return;
      }

      this.button(p, "string", l.strap.equals("own") ? "Change your beads" : "Change it bead by bead", null, IN, p.y, SIDE - 2.0F * IN, 38.0F, new Color(10, 132, 255, 60), new Color(120, 188, 255), this::string);
      p.y += 48.0F;
      this.card(p, () -> {
         if (l.strap.equals("name")) {
            this.label(p, "Name on the beads", null);
            this.field(p, "name", 2.0F * IN, WIDE, l.name, "A name", 10, s -> {
               this.look.name = s;
               this.wear();
            }, null);
            p.y += 46.0F;
         }

         boolean own = l.strap.equals("own");
         int n = own ? 0 : l.strap.equals("rope") ? 2 : 3;
         String[] all = l.strap.equals("name") ? new String[]{"Letters", "Beads", "Rings"} : new String[]{"First", "Second", "Third"};
         String[] names = new String[n + 1];
         int[] colors = new int[n + 1];
         for (int i = 0; i < n; i++) {
            names[i] = all[i];
            colors[i] = l.cols[i];
         }

         names[n] = "Cord";
         colors[n] = l.cord;
         this.wells(p, "Colors", names, colors, (i, c) -> {
            if (i == n) {
               this.look.cord = c;
            } else {
               this.look.cols[i] = c;
            }
         });
         p.y += 10.0F;
         this.sizes(p);
      });
      this.card(p, () -> {
         this.label(p, "Wear it", null);
         this.choice(p, "wear", new String[]{"Hanging", "On the wrist"}, l.worn ? 1 : 0, i -> {
            this.keep();
            this.look.worn = i == 1;
            this.changed();
            if (i == 1) {
               this.say("You will see it on your wrist in the game", false);
            }
         });
         p.y += 14.0F;
         this.label(p, "Ring at the", null);
         this.choice(p, "loop", new String[]{"Left corner", "Right corner"}, l.loop > 0 ? 1 : 0, i -> {
            this.keep();
            this.look.loop = i == 1 ? 1 : -1;
            this.changed();
         });
      });
   }

   private void sizes(Page p) {
      this.slider(p, "Bead size", 50.0, 130.0, this.look.beadSize * 100.0, v -> Math.round(v) + "%", v -> this.look.beadSize = Math.round(v) / 100.0F);
      p.y += 4.0F;
      this.slider(p, "Length", 60.0, 170.0, this.look.length, v -> Math.round(v / 10.0) + " cm", v -> this.look.length = (float)v);
      p.y += 4.0F;
      this.slider(p, "Stiffness", 0.0, 100.0, this.look.stiff * 100.0, v -> Math.round(v) + "%", v -> this.look.stiff = Math.round(v) / 100.0F);
      p.y += 4.0F;
      this.note(p, "0% swings freely, 100% hardly moves.");
   }

   private static List<Look.Bead> copy(List<Look.Bead> of) {
      List<Look.Bead> out = new ArrayList<>();
      if (of != null) {
         of.forEach(b -> out.add(b.copy()));
      }

      return out;
   }

   /** Beads side by side on their cord, over and over until it is full. */
   private static void chain(Graphics2D g, List<Look.Bead> beads, float x, float y, float w, int cord, boolean rope) {
      g.setColor(new Color(cord));
      g.setStroke(new BasicStroke(rope ? 9.0F : 2.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.draw(new java.awt.geom.Line2D.Float(x + 4.0F, y, x + w - 4.0F, y));
      if (beads.isEmpty() || rope) {
         return;
      }

      float at = x + 2.0F;
      for (int i = 0; ; i++) {
         Look.Bead b = beads.get(i % beads.size());
         float size = Math.min(26.0F, 20.0F * b.size * (b.shape.equals("ball") || b.shape.equals("cube") ? 0.95F : 1.1F));
         float wide = size * (b.shape.equals("disc") ? 0.42F : 0.86F);
         if (at + wide > x + w) {
            return;
         }

         draw(g, Art.bead(b.shape, b.color, b.mark), at + (wide - size) * 0.5F, y - size * 0.5F, size);
         at += wide;
      }
   }

   // ---- looks

   private static final Map<String, BufferedImage> THUMBS = new LinkedHashMap<>(16, 0.75F, true) {
      @Override
      protected boolean removeEldestEntry(Map.Entry<String, BufferedImage> eldest) {
         return this.size() > 40;
      }
   };

   /** Painting thread only. */
   private static BufferedImage thumb(String text) {
      BufferedImage t = THUMBS.get(text);
      Look l = t != null ? null : Look.read(text);
      if (t != null || l == null) {
         return t != null ? t : Art.canvas(170, 300);
      }

      t = Art.canvas(170, 300);
      Graphics2D g = Art.graphics(t);
      BufferedImage[] sheets = new BufferedImage[2];
      for (int i = 0; i < 2; i++) {
         if (Art.any(l, i == 1)) {
            sheets[i] = Art.canvas(150, 300);
            Art.bake(l, i == 1, sheets[i]);
         }
      }

      back(g, 85.0F, 126.0F, 236.0F, OssConfig.swatch(l.phone), l.style, l.color, l.corner, l.solid, sheets[0], sheets[1]);
      if (l.strapped()) {
         List<Look.Bead> b = l.strap.equals("own") ? l.own : Beads.pattern(l.strap, l.cols, l.name);
         boolean rope = l.strap.equals("rope");
         g.translate(l.loop > 0 ? 136 : 34, 238);
         g.rotate(l.loop > 0 ? Math.PI * 0.62 : Math.PI * 0.38);
         g.scale(1.25, 1.25);
         chain(g, b, 0.0F, 0.0F, 52.0F, l.cord, rope);
      }

      g.dispose();
      THUMBS.put(text, t);
      return t;
   }

   private void lookTools(Page p) {
      this.button(p, "save", "Save this look", Icons.PLUS, IN, p.y, SIDE - 2.0F * IN, 38.0F, new Color(10, 132, 255, 60), new Color(120, 188, 255), () -> {
         if (this.cases.saved().contains(this.look.write())) {
            this.say("This look is saved already", false);
         } else {
            this.say(this.cases.keep(this.look) ? "Look saved" : Cases.MAX_SAVED + " looks is the most. Remove one first.", false);
         }

         this.panel.dirty = true;
      });
      p.y += 50.0F;
      List<String> saved = this.cases.saved();
      if (!saved.isEmpty()) {
         this.label(p, "Yours", saved.size() + " of " + Cases.MAX_SAVED);
         this.tiles(p, saved, null);
         p.y += 6.0F;
      }

      this.label(p, "Ready to wear", null);
      List<String> texts = new ArrayList<>();
      for (Look l : READY.values()) {
         Look c = l.copy();
         c.phone = this.look.phone;
         c.name = this.look.name;
         texts.add(c.write());
      }

      this.tiles(p, texts, new ArrayList<>(READY.keySet()));
   }

   private void tiles(Page p, List<String> looks, List<String> names) {
      float gap = 8.0F;
      float one = (SIDE - 2.0F * IN - gap * 2.0F) / 3.0F;
      float high = names == null ? 138.0F : 164.0F;
      for (int i = 0; i < looks.size(); i++) {
         String text = looks.get(i);
         float x = IN + (one + gap) * (i % 3);
         float y = p.y + (high + gap) * (i / 3);
         String id = "look " + (names == null ? "" : "ready ") + i;
         boolean hot = this.hot(id) || this.hot("drop " + i);
         p.fill(x, y, one, high, 16.0F, hot ? new Color(255, 255, 255, 30) : CARD);
         p.op(g -> {
            BufferedImage t = thumb(text);
            float wide = 72.0F;
            java.awt.geom.AffineTransform at = java.awt.geom.AffineTransform.getTranslateInstance(x + (one - wide) * 0.5F, y + 9.0F);
            at.scale(wide / t.getWidth(), wide / t.getWidth());
            g.drawImage(t, at, null);
         });
         if (names != null) {
            p.center(bold(12.0F), SOFT, names.get(i).equals("Clear") ? Lang.of("Clear", "See-through") : names.get(i), x + one * 0.5F, y + high - 11.0F);
         }

         p.hit(id, x, y, one, high, () -> {
            Look l = Look.read(text);
            if (l != null) {
               // What one has strung is not lost.
               if (l.own == null && this.look.own != null) {
                  l.own = copy(this.look.own);
               }

               this.put(l);
            }
         }, null);
         if (names == null && hot) {
            p.op(g -> cross(g, x + one - 13.0F, y + 13.0F, true));
            p.hit("drop " + i, x + one - 26.0F, y, 26.0F, 26.0F, () -> {
               this.cases.drop(text);
               this.panel.dirty = true;
            }, null);
         }
      }

      p.y += (high + gap) * ((looks.size() + 2) / 3);
   }

   // ---- stringing beads

   private void trayTools(Page p) {
      Look l = this.look;
      switch (this.tray) {
         case "letters" -> {
            this.card(p, () -> {
               this.label(p, "A name or word", null);
               Runnable add = () -> {
                  String t = "word".equals(this.typing) ? this.typed : this.word;
                  List<Look.Bead> b = new ArrayList<>();
                  Look.letters(t.toUpperCase(java.util.Locale.ROOT)).forEach(c -> b.add(new Look.Bead(this.letterOn, 0xFFFFFF, 1.0F, c)));
                  if (!b.isEmpty()) {
                     this.word = "";
                     this.typing = null;
                     this.addBeads(b);
                  }
               };
               this.field(p, "word", 2.0F * IN, WIDE - 62.0F, this.word, "Type here", 24, null, add);
               if ("word".equals(this.typing)) {
                  this.word = this.typed;
               }

               this.button(p, "add word", "Add", null, SIDE - 2.0F * IN - 54.0F, p.y, 54.0F, 34.0F, BLUE, Color.WHITE, add);
               p.y += 48.0F;
               this.label(p, "Letters on", null);
               String[] on = {"cube", "ball", "coin", "heart"};
               float one = WIDE / 4.0F;
               for (int i = 0; i < 4; i++) {
                  String s = on[i];
                  this.tile(p, "on " + s, 2.0F * IN + one * i, p.y, one, 64.0F, Art.bead(s, 0xFFFFFF, "A"), Beads.SHAPES.get(s).name(), s.equals(this.letterOn), () -> {
                     this.letterOn = s;
                     this.panel.dirty = true;
                  });
               }

               p.y += 64.0F;
            });
            this.card(p, () -> {
               this.label(p, "One at a time", null);
               int across = 8;
               float one = WIDE / across;
               for (int i = 0; i < LETTERS.length(); i++) {
                  String c = LETTERS.substring(i, i + 1);
                  float x = 2.0F * IN + one * (i % across);
                  float y = p.y + one * (i / across);
                  p.fill(x + 1.5F, y + 1.5F, one - 3.0F, one - 3.0F, 8.0F, this.hot("key " + c) ? new Color(255, 255, 255, 64) : FIELD);
                  p.center(bold(13.5F), TEXT, c, x + one * 0.5F, y + one * 0.5F + 5.0F);
                  p.hit("key " + c, x, y, one, one, () -> this.addBeads(List.of(new Look.Bead(this.letterOn, 0xFFFFFF, 1.0F, c))), null);
               }

               p.y += one * ((LETTERS.length() + across - 1) / across);
            });
         }
         case "pictures" -> this.card(p, () -> {
            this.label(p, "Pictures on a coin", null);
            List<String> all = new ArrayList<>(Art.NAMES.keySet());
            this.mine().forEach(i -> all.add("i:" + i));
            this.grid(p, all, "Your picture", () -> this.picture(true), this::pictureBead, (g, a) -> Art.bead("coin", 0xFFFFFF, a));
         });
         case "string" -> {
            this.card(p, () -> {
               this.toggle(p, "Repeat to the end", l.repeat ? "Down from the ring, on both sides" : "Bare cord fills the rest", l.repeat, () -> this.look.repeat = !this.look.repeat);
               p.y += 12.0F;
               this.sizes(p);
               p.y += 10.0F;
               this.colors(p, "Cord color", l.cord, c -> this.look.cord = c);
            });
            this.label(p, "Start again from", null);
            float gap = 8.0F;
            float one = (SIDE - 2.0F * IN - gap) / 2.0F;
            int i = 0;
            for (Map.Entry<String, Beads.Kind> k : Beads.STRAPS.entrySet()) {
               float x = IN + (one + gap) * (i % 2);
               float y = p.y + 66.0F * (i++ / 2);
               String id = k.getKey();
               Beads.Kind kind = k.getValue();
               p.fill(x, y, one, 58.0F, 14.0F, this.hot("from " + id) ? new Color(255, 255, 255, 30) : CARD);
               List<Look.Bead> b = Beads.pattern(id, kind.colors(), l.name.isBlank() ? "NAME" : l.name);
               p.op(g -> chain(g, b, x + 8.0F, y + 21.0F, one - 16.0F, kind.cord(), false));
               p.center(bold(12.0F), SOFT, kind.name(), x + one * 0.5F, y + 49.0F);
               p.hit("from " + id, x, y, one, 58.0F, () -> {
                  this.keep();
                  this.look.own = Beads.pattern(id, kind.colors(), this.look.name.isBlank() ? "NAME" : this.look.name);
                  this.look.repeat = !id.equals("name");
                  this.look.cord = kind.cord();
                  this.changed();
                  this.say(kind.name() + " put on the string", true);
               }, null);
            }

            p.y += 66.0F * 3.0F + 4.0F;
            this.button(p, "turn", "Turn round", null, IN, p.y, one, 36.0F, FIELD, TEXT, l.own.size() < 2 ? null : () -> {
               this.keep();
               java.util.Collections.reverse(this.look.own);
               this.changed();
            });
            this.button(p, "none", "Take all off", null, IN + one + gap, p.y, one, 36.0F, new Color(255, 69, 58, 46), RED, l.own.isEmpty() ? null : () -> {
               this.keep();
               this.look.own.clear();
               this.changed();
               this.say("All beads taken off", true);
            });
            p.y += 46.0F;
         }
         default -> {
            this.card(p, () -> {
               this.label(p, "Click to add", null);
               this.shapes(p, "shape ", null, this.newColor, s -> this.addBeads(List.of(new Look.Bead(s, this.newColor, 1.0F, ""))));
            });
            this.card(p, () -> this.colors(p, "Color of new beads", this.newColor, c -> this.newColor = c));
         }
      }
   }

   private String word = "";

   private void tile(Page p, String id, float x, float y, float w, float h, BufferedImage face, String name, boolean on, Runnable then) {
      if (on) {
         p.fill(x + 1.0F, y + 1.0F, w - 2.0F, h - 2.0F, 12.0F, new Color(10, 132, 255, 52));
         p.ring(x + 2.0F, y + 2.0F, w - 4.0F, h - 4.0F, 11.0F, 1.8F, BLUE);
      } else if (this.hot(id)) {
         p.fill(x + 1.0F, y + 1.0F, w - 2.0F, h - 2.0F, 12.0F, new Color(255, 255, 255, 30));
      }

      float size = Math.min(w, h - 22.0F) - 4.0F;
      p.picture(face, x + (w - size) * 0.5F, y + 4.0F, size);
      p.center(plain(11.0F), on ? TEXT : SOFT, name, x + w * 0.5F, y + h - 7.0F);
      p.hit(id, x, y, w, h, then, null);
   }

   private void shapes(Page p, String id, String now, int color, Consumer<String> then) {
      float one = WIDE / 4.0F;
      int i = 0;
      for (Map.Entry<String, Beads.Shape> s : Beads.SHAPES.entrySet()) {
         this.tile(p, id + s.getKey(), 2.0F * IN + one * (i % 4), p.y + 66.0F * (i / 4), one, 64.0F, Art.bead(s.getKey(), color, ""), s.getValue().name(), s.getKey().equals(now), () -> then.accept(s.getKey()));
         i++;
      }

      p.y += 66.0F * 3.0F;
   }

   private Look.Bead chosenBead() {
      return this.look.own.get(Math.max(0, Math.min(this.bead, this.look.own.size() - 1)));
   }

   private void beadTools(Page p) {
      Look l = this.look;
      Look.Bead b = this.chosenBead();
      this.card(p, () -> {
         this.colors(p, "Color", b.color, c -> this.chosenBead().color = c);
         p.y += 14.0F;
         this.slider(p, "Size", 50.0, 150.0, b.size * 100.0, v -> Math.round(v) + "%", v -> this.chosenBead().size = Math.round(v / 5.0) / 20.0F);
         p.y += 10.0F;
         if (Beads.SHAPES.get(b.shape).face() > 0.0F) {
            boolean picture = Look.picture(b.mark);
            this.label(p, "Letter on it", null);
            this.field(p, "letter", 2.0F * IN, WIDE, picture ? "" : b.mark, picture ? "It has a picture" : "None", 9, s -> {
               List<String> c = Look.letters(s.toUpperCase(java.util.Locale.ROOT));
               String one = c.isEmpty() ? "" : c.get(c.size() - 1);
               this.chosenBead().mark = one;
               this.typed = one;
               this.wear();
               this.dock.dirty = true;
            }, null);
            p.y += 34.0F;
         } else {
            p.text(plain(12.0F), FAINT, "This shape has no room for a letter.", 2.0F * IN, p.y + 12.0F);
            p.y += 16.0F;
         }
      });
      this.card(p, () -> {
         this.label(p, "Shape", null);
         this.shapes(p, "be ", b.shape, b.color, s -> {
            this.keep();
            this.chosenBead().shape = s;
            this.changed();
         });
      });
      float one = (SIDE - 2.0F * IN - 24.0F) / 4.0F;
      int at = this.bead;
      this.button(p, "bead back", "", Icons.CHEVRON_LEFT, IN, p.y, one, 36.0F, FIELD, TEXT, at == 0 ? null : () -> this.moveBead(at, at - 1));
      this.button(p, "bead on", "", Icons.CHEVRON_RIGHT, IN + one + 8.0F, p.y, one, 36.0F, FIELD, TEXT, at >= l.own.size() - 1 ? null : () -> this.moveBead(at, at + 1));
      this.button(p, "bead copy", "Copy", null, IN + (one + 8.0F) * 2.0F, p.y, one, 36.0F, FIELD, TEXT, () -> this.addBeads(List.of(this.chosenBead().copy())));
      this.button(p, "bead off", "", Icons.TRASH, IN + (one + 8.0F) * 3.0F, p.y, one, 36.0F, new Color(255, 69, 58, 46), RED, () -> this.dropBead(this.bead));
      p.y += 44.0F;
      if (l.own.stream().filter(q -> q.shape.equals(b.shape)).count() > 1L) {
         this.button(p, "same", "Same for every " + Beads.SHAPES.get(b.shape).name(), null, IN, p.y, SIDE - 2.0F * IN, 36.0F, FIELD, TEXT, () -> {
            this.keep();
            Look.Bead c = this.chosenBead();
            this.look.own.stream().filter(q -> q.shape.equals(c.shape)).forEach(q -> {
               q.color = c.color;
               q.size = c.size;
            });
            this.changed();
            this.say("Color and size copied", true);
         });
         p.y += 46.0F;
      }
   }

   // ------------------------------------------------------------ along the bottom, and the corner

   private static final float LANE = 74.0F;
   private float laneAt;
   /** This bead is to be seen. */
   private int shows = -1;
   private int grabbed;
   private int goesTo;
   private boolean pulled;
   private boolean off;
   private float[][] laid = new float[0][];

   private static float beadWide(Look.Bead b) {
      float px = 20.0F + 22.0F * b.size;
      return px * (b.shape.equals("disc") ? 0.5F : b.shape.equals("gem") || b.shape.equals("oval") ? 0.84F : 0.94F);
   }

   private void thread(float x, float y) {
      float dx = x - this.downX;
      float dy = y - this.downY;
      if (!this.pulled && Math.hypot(dx, dy) < 6.0) {
         return;
      }

      this.pulled = true;
      this.off = Math.abs(dy) > 58.0F;
      float at = this.laid[this.grabbed][0] + this.laid[this.grabbed][1] * 0.5F + dx;
      int to = 0;
      for (int i = 0; i < this.laid.length; i++) {
         if (i != this.grabbed && this.laid[i][0] + this.laid[i][1] * 0.5F < at) {
            to++;
         }
      }

      this.goesTo = to;
      this.dock.dirty = true;
   }

   private void threaded(float x, float y) {
      boolean was = this.pulled;
      this.pulled = false;
      this.dock.dirty = true;
      if (!was) {
         this.choose(this.grabbed);
      } else if (this.off) {
         this.dropBead(this.grabbed);
         this.say("Bead removed", true);
      } else {
         this.moveBead(this.grabbed, this.goesTo);
      }

      this.off = false;
   }

   private void dock(Page p) {
      Pane q = this.dock;
      float room = this.w - SIDE - 28.0F;
      q.x = 14.0F;
      q.w = room - 14.0F;
      q.h = this.stringing ? 216.0F : 130.0F;
      q.y = this.h - q.h;
      float mid = q.w * 0.5F;
      float y = q.h - 72.0F;
      record Item(String name, Icons.Glyph icon, boolean on, Runnable then) {
      }

      List<Item> items = new ArrayList<>(List.of(new Item("Undo", UNDO, !this.undo.isEmpty(), () -> this.undo(false)), new Item("Redo", REDO, !this.redo.isEmpty(), () -> this.undo(true)),
         new Item("Turn over", Icons.FLIP, true, () -> this.stage.face(this.stage.showsBack() ? 0.0 : Math.PI)), new Item("Mix it up", MIX, true, this::mix)));
      if (!this.stringing) {
         items.add(new Item("Start over", Icons.TRASH, !this.look.plain(), () -> {
            Look l = new Look();
            l.phone = this.look.phone;
            l.name = this.look.name;
            l.own = this.look.own;
            this.put(l);
            this.say("Started over", true);
         }));
      }

      float one = 72.0F;
      float all = one * items.size() + 12.0F;
      p.fill(mid - all * 0.5F, y, all, 58.0F, 20.0F, GLASS);
      p.ring(mid - all * 0.5F + 0.5F, y + 0.5F, all - 1.0F, 57.0F, 19.5F, 1.0F, LINE);
      for (int i = 0; i < items.size(); i++) {
         Item it = items.get(i);
         float x = mid - all * 0.5F + 6.0F + one * i;
         if (it.on && this.hot("dock " + it.name)) {
            p.fill(x + 2.0F, y + 5.0F, one - 4.0F, 48.0F, 15.0F, HOVER);
         }

         Color c = it.on ? TEXT : FAINT;
         p.op(g -> it.icon.draw(g, x + one * 0.5F, y + 21.0F, 20.0F, c));
         p.center(plain(11.0F), it.on ? SOFT : FAINT, it.name, x + one * 0.5F, y + 46.0F);
         if (it.on) {
            p.hit("dock " + it.name, x, y, one, 58.0F, it.then, null);
         }
      }

      float above = y - 12.0F;
      if (this.stringing) {
         above -= LANE;
         this.lane(p, 4.0F, above, q.w - 8.0F);
         above -= 10.0F;
      }

      if (this.said != null) {
         Font f = bold(13.0F);
         String s = Ui.fit(RULER, f, this.said, q.w - 110.0F);
         float text = wide(f, s);
         float w = text + 34.0F + (this.saidUndo ? 52.0F : 0.0F);
         float x = mid - w * 0.5F;
         float top = above - 34.0F;
         p.fill(x, top, w, 34.0F, 17.0F, new Color(245, 246, 250, 245));
         p.text(f, new Color(26, 27, 33), s, x + 17.0F, top + 21.8F);
         if (this.saidUndo) {
            p.text(f, new Color(0, 104, 224), "Undo", x + 17.0F + text + 14.0F, top + 21.8F);
            p.hit("say undo", x + 17.0F + text + 6.0F, top, 58.0F, 34.0F, () -> {
               this.said = null;
               this.undo(false);
            }, null);
         }
      }
   }

   private void lane(Page p, float x, float y, float w) {
      List<Look.Bead> beads = this.look.own;
      p.fill(x, y, w, LANE, 20.0F, GLASS);
      p.ring(x + 0.5F, y + 0.5F, w - 1.0F, LANE - 1.0F, 19.5F, 1.0F, LINE);
      float all = 0.0F;
      for (Look.Bead b : beads) {
         all += beadWide(b) + 2.0F;
      }

      float in = w - 32.0F;
      float before = 0.0F;
      for (int i = 0; i < beads.size() && i < this.shows; i++) {
         before += beadWide(beads.get(i)) + 2.0F;
      }

      if (this.shows >= 0 && this.shows < beads.size()) {
         float wide = beadWide(beads.get(this.shows));
         this.laneAt = Math.min(Math.max(this.laneAt, before + wide + 20.0F - in), Math.max(0.0F, before - 20.0F));
      }

      this.shows = -1;
      this.laneAt = Math.max(0.0F, Math.min(all - in, this.laneAt));
      float from = x + 16.0F + (all < in ? (in - all) * 0.5F : -this.laneAt);
      float mid = y + 33.0F;
      Color cord = new Color(this.look.cord);
      p.op(g -> {
         g.clip(Ui.round(x + 6.0F, y - 90.0F, w - 12.0F, LANE + 180.0F, 14.0F));
         g.setColor(cord);
         g.setStroke(new BasicStroke(2.6F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
         g.draw(new java.awt.geom.Line2D.Float(x + 14.0F, mid, x + w - 14.0F, mid));
      });
      this.laid = new float[beads.size()][];
      float at = from;
      for (int i = 0; i < beads.size(); i++) {
         float wide = beadWide(beads.get(i));
         this.laid[i] = new float[]{at + this.dock.x, wide};
         at += wide + 2.0F;
      }

      boolean pull = this.pulled && this.doing == THREAD && this.grabbed < beads.size();
      for (int pass = 0; pass < 2; pass++) {
         for (int i = 0; i < beads.size(); i++) {
            if ((pull && i == this.grabbed) != (pass == 1)) {
               continue;
            }

            Look.Bead b = beads.get(i);
            float px = 20.0F + 22.0F * b.size;
            float wide = this.laid[i][1];
            float bx = this.laid[i][0] - this.dock.x;
            float by = mid;
            float gone = pull ? this.laid[this.grabbed][1] + 2.0F : 0.0F;
            boolean held = pull && i == this.grabbed;
            if (held) {
               bx += this.lastX - this.downX;
               by += this.lastY - this.downY;
            } else if (pull) {
               if (i > this.grabbed && (this.off || i <= this.goesTo)) {
                  bx -= gone;
               } else if (!this.off && i < this.grabbed && i >= this.goesTo) {
                  bx += gone;
               }
            }

            float cx = bx + wide * 0.5F;
            float cy = by;
            boolean on = i == this.bead && !pull;
            boolean hot = this.hot("lane " + i);
            float size = hot && !pull ? px * 1.1F : px;
            boolean fade = held && this.off;
            BufferedImage face = Art.bead(b.shape, b.color, b.mark);
            p.op(g -> {
               if (on) {
                  g.setColor(new Color(10, 132, 255, 90));
                  g.fill(Ui.round(cx - wide * 0.5F - 2.0F, cy - 25.0F, wide + 4.0F, 50.0F, 12.0F));
               }

               java.awt.Composite c = g.getComposite();
               if (fade) {
                  g.setComposite(java.awt.AlphaComposite.SrcOver.derive(0.45F));
               }

               draw(g, face, cx - size * 0.5F, cy - size * 0.5F, size);
               g.setComposite(c);
            });
            float a = Math.max(bx, x + 6.0F);
            float z = Math.min(bx + wide, x + w - 6.0F);
            if (z > a) {
               p.hit("lane " + i, a, y + 4.0F, z - a, LANE - 22.0F, null, null);
            }
         }
      }

      p.op(g -> g.setClip(null));
      p.center(plain(11.0F), FAINT, beads.isEmpty() ? "Pick beads on the right to put them on the string" : pull && this.off ? "Let go to take it off" : Lang.f("{} of {}  ·  click to change, drag to move, pull off to remove", beads.size(), Look.MAX_BEADS), x + w * 0.5F, y + LANE - 7.0F);
   }

   private void corner(Page p) {
      Pane q = this.corner;
      q.x = 14.0F;
      q.y = 14.0F;
      q.w = 150.0F;
      q.h = 40.0F;
      String s = this.stringing ? "Strap" : "Settings";
      float w = wide(bold(14.0F), s) + 44.0F;
      p.fill(0.0F, 0.0F, w, 38.0F, 19.0F, GLASS);
      if (this.hot("leave")) {
         p.fill(0.0F, 0.0F, w, 38.0F, 19.0F, HOVER);
      }

      p.ring(0.5F, 0.5F, w - 1.0F, 37.0F, 18.5F, 1.0F, LINE);
      p.op(g -> Icons.CHEVRON_LEFT.draw(g, 19.0F, 19.0F, 15.0F, TEXT));
      p.text(bold(14.0F), TEXT, s, 30.0F, 24.0F);
      p.hit("leave", 0.0F, 0.0F, w, 38.0F, this.stringing ? this::strung : () -> this.closed = true, null);
   }

   // ------------------------------------------------------------ for tests

   Look look() {
      return this.look;
   }

   /** The middle of something that can be pressed, or null. */
   float[] find(String id) {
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
