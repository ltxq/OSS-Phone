package dev.ossphone.headphones;

import dev.ossphone.os.Lang;
import dev.ossphone.cases.Pane;
import dev.ossphone.cases.ToolWindow;
import dev.ossphone.music.NowPlaying;
import dev.ossphone.os.Icons;
import dev.ossphone.os.Ui;
import dev.ossphone.render.FitCam;
import dev.ossphone.render.HeadRender;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Rectangle2D;
import java.util.List;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.IntConsumer;
import org.joml.Vector3f;

/** The window in which headphones are chosen, fitted and coloured, and where the phone goes. The player is seen beside it. */
public final class Fitting extends ToolWindow {
   public static final String[] NAMES = {"None", "In-ear", "Clip-on", "Wireless"};
   private static final Color FAINT = new Color(235, 236, 245, 110);
   private static final int[] SWATCH = {0xF4F5F7, 0x17191E, 0xE0564E, 0xFF9F43, 0xFFD23F, 0x53C98A, 0x3AA0FF, 0x7A6CF0, 0xFF8FB8};
   /** Earphone, its ring, the cord, the other parts. */
   private static final int[][] SETS = {{0xF4F5F7, 0xC9CED6, 0xF4F5F7, 0xF4F5F7}, {0x17191E, 0x4A4F5A, 0x17191E, 0x2A2E36}, {0xE0564E, 0x17191E, 0x17191E, 0xE0564E}, {0x3AA0FF, 0xF4F5F7, 0xF4F5F7, 0x3AA0FF}, {0xFF8FB8, 0xF4F5F7, 0xFFD0E0, 0xFF8FB8},
      {0x53C98A, 0xFFD23F, 0x2C7F55, 0xFFD23F}};
   private static final int[][] SHINE = {{0xCDD1D7, 0x1B1D21, 0x1F2126, 0xCFD5DC}, {0x8D8894, 0x1B1D21, 0x1F2126, 0xB9BCC4}, {0x5A5E66, 0x1B1D21, 0xE0564E, 0x8A919B}, {0x86B4E6, 0x1B1D21, 0x1F2126, 0xCFD5DC}, {0xDCB67E, 0x33241A, 0x33241A, 0xDCB67E},
      {0xE9A3BD, 0xF4F5F7, 0xF4F5F7, 0xDFE3E8}};
   private static final String[] SPOTS = {"Front", "Back", "Right side", "Left side", "Right arm", "Left arm"};

   private final HeadLook look = Headphones.look();
   private String tab = "colors";
   private boolean left;
   private boolean changed;
   private final java.util.ArrayDeque<String> undo = new java.util.ArrayDeque<>();
   private final java.util.ArrayDeque<String> redo = new java.util.ArrayDeque<>();
   /** As it was when the mouse went down, or the first of some keys. */
   private String before = "";
   private long keyAt;
   private NowPlaying.State trying;
   private NowPlaying.Song told;

   public Fitting() {
      super("headphone", FAINT);
      Headphones.fitting(true);
      FitCam.start();
      this.start();
      this.view();
   }

   @Override
   protected void lay(Pane p, Page page) {
      if (p == this.panel) {
         this.panel(page);
      } else {
         this.corner(page);
      }
   }

   @Override
   protected String place() {
      return this.tab;
   }

   @Override
   public void close() {
      super.close();
      FitCam.stop();
      Headphones.fitting(false);
      Headphones.save();
   }

   /** Once for every picture. */
   public void frame(double dt) {
      FitCam.frame(dt, (SIDE + 14.0F) / this.w);
      NowPlaying.Song now = this.tab.equals("music") ? NowPlaying.get() : null;
      if (now != null && !now.equals(this.told)) {
         this.told = now;
         this.panel.dirty = true;
      }

      this.glide(dt);

      this.layout();
   }

   /** Something is different now. */
   private void change() {
      this.changed = true;
      this.panel.dirty = true;
   }

   // ------------------------------------------------------------ undo

   private static final int UNDOS = 60;

   /** Something was done since {@link #before}: one step back leads there. */
   private void keep() {
      if (!this.before.isEmpty() && !this.before.equals(this.look.write())) {
         this.undo.addLast(this.before);
         if (this.undo.size() > UNDOS) {
            this.undo.removeFirst();
         }

         this.redo.clear();
         this.corner.dirty = true;
      }

      this.before = "";
   }

   public void undo(boolean again) {
      if (this.down && this.held != null && this.held.drag() != null || !this.grip.isEmpty()) {
         return;
      }

      this.keyAt = 0L;
      String to = (again ? this.redo : this.undo).pollLast();
      if (to == null) {
         return;
      }

      (again ? this.undo : this.redo).addLast(this.look.write());
      this.look.take(HeadLook.read(to));
      this.before = "";
      this.mixing = null;
      Headphones.settle();
      this.view();
      this.change();
      this.all();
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

   private static final List<String> TABS = List.of("colors", "fit", "phone", "music");

   private void show(String tab) {
      if (!this.tab.equals(tab)) {
         this.slide = Math.signum(TABS.indexOf(tab) - TABS.indexOf(this.tab)) * 26.0F;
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

   private float lastX;
   private float lastY;
   /** What of the player is dragged: an ear's, the phone, or the view. */
   private String grip = "";
   private float gripUp;
   private float gripFront;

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
      this.keyAt = 0L;
      this.before = this.look.write();
      this.lastX = x;
      this.lastY = y;
      for (Pane p : this.panes) {
         Hit k = this.hitAt(p, x, y);
         if (k != null) {
            this.held = k;
            this.heldPane = p;
            p.dirty = true;
            if (k.drag() != null) {
               k.pull(p, x, y, true);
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
         if (moved && this.held != null && this.held.drag() != null) {
            this.held.pull(this.heldPane, x, y, false);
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
            now = k == null ? now : k.id();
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
      if (k != null && k.click() != null && k.has(x - p.x, y - p.y)) {
         k.click().run();
      }

      this.keep();
      if (this.changed) {
         this.changed = false;
         Headphones.save();
      }
   }

   public void wheel(float x, float y, double by) {
      if (this.onPanel(x, y)) {
         this.folds.stay();
         this.scrolls.put(this.tab, Math.max(0.0F, Math.min(this.longest, this.scrolls.getOrDefault(this.tab, 0.0F) - (float)by * 34.0F)));
         this.panel.dirty = true;
      } else {
         FitCam.zoom((float)Math.exp(-by * 0.09));
      }
   }

   /** Arrow keys move the ear that is being fitted. */
   public void key(int up, int ahead) {
      if (this.tab.equals("fit") && this.look.worn()) {
         // Keys one after the other are one step.
         long now = System.nanoTime();
         String was = now - this.keyAt > 900_000_000L ? this.look.write() : "";
         this.keyAt = now;
         HeadLook.Ear e = this.look.set().ear(this.left);
         if (up != 0) {
            this.set("up", e.up + up * 0.25F);
         } else {
            this.set("front", e.front + (this.left ? -ahead : ahead) * 0.25F);
         }

         this.before = was;
         this.keep();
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
      this.folds.pick("kind " + kind);
      this.look.kind = kind;
      Headphones.settle();
      this.view();
      this.change();
   }

   // ------------------------------------------------------------ the pieces of the panel

   private void button(Page p, String id, String label, float x, float y, float w, float h, Color back, Runnable then) {
      p.fill(x, y, w, h, h * 0.36F, back);
      if (this.hot(id)) {
         p.fill(x, y, w, h, h * 0.36F, HOVER);
      }

      p.center(bold(13.0F), Color.WHITE, label, x + w * 0.5F, y + h * 0.5F + 4.6F);
      p.hit(id, x, y, w, h, then, null);
   }

   /** What the kinds look like, in the colors they have now. */
   private void kinds(Page p) {
      float gap = 6.0F;
      float one = (SIDE - 2.0F * IN - gap * 3.0F) / 4.0F;
      for (int i = 0; i < HeadLook.KINDS.length; i++) {
         String kind = HeadLook.KINDS[i];
         float x = IN + (one + gap) * i;
         float y = p.y;
         boolean on = kind.equals(this.look.kind);
         p.fill(x, y, one, 84.0F, 15.0F, on ? new Color(10, 132, 255, 52) : this.hot("kind" + i) ? new Color(255, 255, 255, 30) : CARD);
         if (on) {
            p.ring(x + 1.0F, y + 1.0F, one - 2.0F, 82.0F, 14.0F, 2.0F, BLUE);
         }

         HeadLook.Set s = kind.equals(HeadLook.CLIP) ? this.look.clip : kind.equals(HeadLook.OVER) ? this.look.over : this.look.in;
         this.picture(p, kind, x + one * 0.5F, y + 35.0F, 54.0F * this.folds.pop("kind " + kind), s.right.bud, s.right.tip, s.cord, s.part, s.mark);
         p.center(bold(11.5F), on ? TEXT : SOFT, NAMES[i], x + one * 0.5F, y + 74.0F);
         p.hit("kind" + i, x, y, one, 84.0F, () -> this.wear(kind), null);
      }

      p.y += 84.0F;
   }

   private void picture(Page p, String kind, float x, float y, float size, int bud, int tip, int cord, int part, boolean mark) {
      boolean plug = this.look.plug;
      p.op(g -> HeadPictures.draw(g, kind, x, y, size, bud, tip, cord, part, plug, mark));
   }

   @Override
   protected void act(Runnable then) {
      then.run();
      this.change();
   }

   @Override
   protected void pull(Runnable then, boolean first) {
      this.act(then);
   }

   private void slider(Page p, String name, double least, double most, double step, double now, DoubleFunction<String> shown, DoubleConsumer then) {
      this.slider(p, name, (now - least) / (most - least), shown.apply(now), t -> then.accept(Math.max(least, Math.min(most, Math.round((least + (most - least) * t) / step) * step))));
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

   private void note(Page p, String s) {
      Font f = plain(12.5F);
      for (String line : Ui.lines(RULER, f, s, WIDE + 8.0F)) {
         p.text(f, SOFT, line, 2.0F * IN - 4.0F, p.y + 13.0F);
         p.y += 17.5F;
      }

      p.y += 8.0F;
   }

   // ---- colors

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
               this.open(name, now);
            } else {
               Color.RGBtoHSB(c >> 16 & 255, c >> 8 & 255, c & 255, this.mixed);
               then.accept(c);
               this.change();
            }
         }, null);
      }

      p.y += d;
      this.mixer(p, name, now, 100.0F, 8.0F, then);
   }

   // ------------------------------------------------------------ the panel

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
      this.kinds(p);
      p.y += 10.0F;
      if (this.look.worn()) {
         String[] ids = TABS.toArray(new String[0]);
         String[] names = {"Looks", "Fit", "Phone", "Music"};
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
      float side = this.slide;
      p.op(g -> {
         g.clip(new Rectangle2D.Float(0.0F, head, SIDE, foot - head));
         g.translate(side, 0.0F);
      });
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
         g.translate(-side, 0.0F);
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
         this.ranged(p, "Size", "size", 0.05, s.size, Fitting::percent, v -> {
            s.size = (float)v;
            float[] l = this.look.limits("up");
            for (HeadLook.Ear k : new HeadLook.Ear[]{s.left, s.right}) {
               k.up = HeadLook.clamp(k.up, l[0], l[1], l[0]);
            }
         });
         if (this.look.over()) {
            this.ranged(p, "Headband", "band", 0.1, s.band, v -> v < 2.8 ? "Round" : v < 3.9 ? "Soft" : Lang.of("Close", "Close (tight)"), v -> s.band = (float)v);
         } else {
            this.ranged(p, "Cord length", "length", 0.05, s.length, Fitting::percent, v -> s.length = (float)v);
         }
      });
      this.fold(p, "fit", "Fine-tune", () -> this.fine(p, s, e));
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

   private void fine(Page p, HeadLook.Set s, HeadLook.Ear e) {
      this.card(p, () -> {
         this.ranged(p, "Up and down", "up", 0.05, e.up, Fitting::num, v -> this.set("up", (float)v));
         this.ranged(p, "Back and front", "front", 0.05, e.front, Fitting::num, v -> this.set("front", (float)v));
         this.ranged(p, "Out from the head", "out", 0.05, e.out, Fitting::num, v -> this.set("out", (float)v));
         this.ranged(p, "Lean", "tilt", 1.0, e.tilt, v -> Math.round(v) + "°", v -> this.set("tilt", (float)v));
         if (this.look.over()) {
            this.ranged(p, "Headband height", "rise", 0.05, s.rise, Fitting::num, v -> s.rise = (float)v);
         } else {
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
   }

   /** Those the player kept, to be put on again. */
   private void saved(Page p) {
      List<String> all = this.look.saved;
      boolean full = all.size() >= HeadLook.MAX_SAVED;
      boolean has = all.contains(this.look.toldSet());
      String label = has ? "This look is saved already" : full ? HeadLook.MAX_SAVED + " looks is the most. Remove one first." : "Save this look";
      p.fill(IN, p.y, SIDE - 2.0F * IN, 38.0F, 13.0F, new Color(10, 132, 255, has || full ? 26 : this.hot("save") ? 92 : 60));
      Font f = bold(13.0F);
      p.center(f, has || full ? SOFT : new Color(120, 188, 255), Ui.fit(RULER, f, label, WIDE), SIDE * 0.5F, p.y + 23.6F);
      if (!has && !full) {
         p.hit("save", IN, p.y, SIDE - 2.0F * IN, 38.0F, () -> {
            this.look.saved.add(0, this.look.toldSet());
            this.folds.pick("saved 0");
            this.change();
         }, null);
      }

      p.y += 50.0F;
      if (all.isEmpty()) {
         return;
      }

      this.label(p, "Yours", all.size() + " of " + HeadLook.MAX_SAVED);
      float gap = 7.0F;
      float one = (SIDE - 2.0F * IN - gap * 2.0F) / 3.0F;
      for (int i = 0; i < all.size(); i++) {
         String text = all.get(i);
         HeadLook o = HeadLook.readSet(text);
         if (o == null) {
            continue;
         }

         float x = IN + (one + gap) * (i % 3);
         float y = p.y + (i / 3) * 79.0F;
         boolean hot = this.hot("saved " + i) || this.hot("drop " + i);
         p.fill(x, y, one, 72.0F, 14.0F, hot ? new Color(255, 255, 255, 34) : CARD);
         HeadLook.Ear e = o.set().right;
         float size = 56.0F * this.folds.pop("saved " + i);
         p.op(g -> HeadPictures.draw(g, o.kind, x + one * 0.5F, y + 36.0F, size, e.bud, e.tip, o.set().cord, o.set().part, o.plug, o.set().mark));
         int k = i;
         p.hit("saved " + i, x, y, one, 72.0F, () -> {
            this.look.wear(text);
            this.folds.pick("saved " + k);
            this.mixing = null;
            Headphones.settle();
            this.view();
            this.change();
         }, null);
         if (hot) {
            p.op(g -> Icons.BLOCK.draw(g, x + one - 13.0F, y + 13.0F, 13.0F, TEXT));
            p.hit("drop " + i, x + one - 26.0F, y, 26.0F, 26.0F, () -> {
               this.look.saved.remove(text);
               this.change();
            }, null);
         }
      }

      p.y += (all.size() + 2) / 3 * 79.0F + 6.0F;
   }

   private void colorTools(Page p) {
      HeadLook.Set s = this.look.set();
      int[][] sets = this.look.clip() ? SHINE : SETS;
      float gap = 7.0F;
      float one = (SIDE - 2.0F * IN - gap * 2.0F) / 3.0F;
      this.saved(p);
      this.label(p, "Ready to wear", null);
      for (int i = 0; i < sets.length; i++) {
         float x = IN + (one + gap) * (i % 3);
         float y = p.y + (i / 3) * 79.0F;
         int[] c = sets[i];
         String id = "set " + i;
         boolean on = s.left.bud == c[0] && s.right.bud == c[0] && s.left.tip == c[1] && s.right.tip == c[1] && s.cord == c[2] && s.part == c[3];
         p.fill(x, y, one, 72.0F, 14.0F, on ? new Color(10, 132, 255, 52) : this.hot(id) ? new Color(255, 255, 255, 34) : CARD);
         if (on) {
            p.ring(x + 1.0F, y + 1.0F, one - 2.0F, 70.0F, 13.0F, 2.0F, BLUE);
         }

         this.picture(p, this.look.kind, x + one * 0.5F, y + 36.0F, 56.0F * this.folds.pop(id), c[0], c[1], c[2], c[3], s.mark);
         p.hit(id, x, y, one, 72.0F, () -> {
            this.folds.pick(id);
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

      p.y += 164.0F;
      if (this.look.clip() || this.look.over()) {
         this.card(p, () -> this.toggle(p, "Engraved logo", null, s.mark, () -> s.mark = !s.mark));
      }

      this.fold(p, "colors", "Colors of each part", () -> this.parts(p, s));
   }

   private void parts(Page p, HeadLook.Set s) {
      this.sides(p);
      HeadLook.Ear e = s.ear(this.left);
      this.card(p, () -> {
         this.colors(p, this.look.over() ? "Cup" : this.look.clip() ? "Metal" : "Earphone", e.bud, c -> this.paintEar(false, c));
         p.y += 14.0F;
         this.colors(p, this.look.over() ? "Cushion and buttons" : this.look.clip() ? "Hook and ring" : Lang.of("Ring", "Ring (hoop)"), e.tip, c -> this.paintEar(true, c));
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
      this.card(p, () -> {
         this.toggle(p, "Screen facing out", null, o.face, () -> o.face = !o.face);
         if (o.onLeg()) {
            p.y += 10.0F;
            this.toggle(p, "Move with the leg", o.leg ? "Swings along when walking" : "Stays with the body", o.leg, () -> o.leg = !o.leg);
         }
      });
      this.fold(p, "phone", "Fine-tune", () -> this.finePhone(p, o));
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

   private void finePhone(Page p, HeadLook.Place o) {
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
      q.w = 250.0F;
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
      float x = w + 8.0F;
      p.fill(x, 0.0F, 82.0F, 38.0F, 19.0F, GLASS);
      p.ring(x + 0.5F, 0.5F, 81.0F, 37.0F, 18.5F, 1.0F, LINE);
      for (int i = 0; i < 2; i++) {
         boolean again = i == 1;
         boolean can = !(again ? this.redo : this.undo).isEmpty();
         String id = again ? "redo" : "undo";
         float at = x + 1.0F + i * 40.0F;
         if (can && this.hot(id)) {
            p.fill(at + 2.0F, 3.0F, 36.0F, 32.0F, 16.0F, HOVER);
         }

         p.op(g -> (again ? REDO : UNDO).draw(g, at + 20.0F, 19.0F, 18.0F, can ? TEXT : new Color(235, 236, 245, 60)));
         if (can) {
            p.hit(id, at, 0.0F, 40.0F, 38.0F, () -> this.undo(again), null);
         }
      }
   }

}
