package dev.ossphone.os;

import dev.ossphone.OssConfig;
import dev.ossphone.cases.Cases;
import dev.ossphone.cases.Decorator;
import dev.ossphone.cases.Look;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * What a new phone shows before its home screen: the language, light or dark, the case, and the keys. Every step can be
 * passed over. It comes until it was finished or skipped once; phones that were used before never see it. All calls come
 * under the phone's lock.
 */
final class Welcome {
   private static final int HELLO = 0;
   private static final int LANGUAGE = 1;
   private static final int LOOK = 2;
   private static final int CASE = 3;
   private static final int KEYS = 4;
   private static final int PAGES = 6;
   private static final String[] GREETINGS = {"Hello", "สวัสดี", "Привет", "Hola", "Olá", "Hallo", "Bonjour", "こんにちは"};
   private static final double GREETING = 2.4;
   private static final double TURN = 0.45;
   private static final double LEAVE = 0.5;
   private static final float BUTTON_Y = 916.0F;
   private static final float SKIP_Y = 78.0F;
   /** What the key does, and what the game calls it. */
   private static final String[][] TAUGHT = {{"open", "Take the phone out"}, {"hold", "Mouse: phone or game"}, {"rotate", "Turn it sideways"}, {"zoom", "Make it bigger"}, {"show", "Show it to others"}, {"hangup", "Hang up"}};

   private record Hit(float x, float y, float w, float h, String id, Runnable then) {
      boolean has(float px, float py) {
         return px >= this.x && py >= this.y && px < this.x + this.w && py < this.y + this.h;
      }
   }

   private final List<Hit> hits = new ArrayList<>();
   private List<Map.Entry<String, String>> looks;
   private int page;
   private int from = -1;
   private long since;
   private long leaving;
   private String tapped = "";
   private long tappedAt;
   private String hovered = "";

   /** It is there, or on its way out. */
   boolean on() {
      if (OssConfig.get().welcomes()) {
         return true;
      }

      if (this.leaving != 0L && seconds(this.leaving) < LEAVE) {
         return true;
      }

      // For when it is asked for again.
      this.leaving = 0L;
      this.page = HELLO;
      this.from = -1;
      this.since = 0L;
      this.hits.clear();
      return false;
   }

   private static double seconds(long at) {
      return (System.nanoTime() - at) / 1.0E9;
   }

   private boolean going() {
      return this.leaving != 0L;
   }

   boolean moving() {
      double t = this.since == 0L ? 0.0 : seconds(this.since);
      return this.going() || t < 1.5 || seconds(this.tappedAt) < 0.4 || this.page == HELLO && t % GREETING < 0.9;
   }

   int hash() {
      return 31 * (this.page * 7 + this.hovered.hashCode()) + Motion.beat(this.moving()) + (this.page == HELLO && this.since != 0L ? (int)(seconds(this.since) / GREETING) : 0);
   }

   int hover(float x, float y) {
      this.hovered = "";
      for (Hit h : this.hits) {
         if (h.has(x, y)) {
            this.hovered = h.id;
         }
      }

      return this.hovered.hashCode();
   }

   // ------------------------------------------------------------ input

   void press(float x, float y) {
      if (this.going()) {
         return;
      }

      for (int i = this.hits.size() - 1; i >= 0; i--) {
         Hit h = this.hits.get(i);
         if (h.has(x, y)) {
            this.tapped = h.id;
            this.tappedAt = System.nanoTime();
            h.then.run();
            return;
         }
      }
   }

   boolean key(int key) {
      if (Keys.enter(key) || key == Keys.RIGHT) {
         this.next();
         return true;
      }

      return key == Keys.LEFT && this.back();
   }

   /** One page back; false on the first. */
   boolean back() {
      if (this.going() || this.page == HELLO) {
         return false;
      }

      this.go(this.page - 1);
      return true;
   }

   private void go(int to) {
      this.from = this.page;
      this.page = to;
      this.since = System.nanoTime();
      this.hits.clear();
   }

   private void next() {
      if (!this.going()) {
         if (this.page == PAGES - 1) {
            this.finish();
         } else {
            this.go(this.page + 1);
         }
      }
   }

   private void finish() {
      this.leaving = System.nanoTime();
      this.hits.clear();
      OssConfig.get().welcomed();
   }

   // ------------------------------------------------------------ drawing

   /** How far it is gone: 0 there, 1 away. The home screen is drawn under it then. */
   float gone() {
      return this.going() ? Motion.ease(seconds(this.leaving) / LEAVE) : 0.0F;
   }

   void draw(Graphics2D g, PhoneOS os) {
      if (this.since == 0L) {
         this.since = System.nanoTime();
      }

      float gone = this.gone();
      Object[] was = Motion.scale(g, PhoneOS.W * 0.5F, PhoneOS.H * 0.5F, 1.0F + gone * 0.12F, 1.0F + gone * 0.12F, 1.0F - gone);
      g.setColor(Ui.GROUPED_BG);
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      this.hits.clear();
      double t = seconds(this.since);
      if (this.from >= 0 && t < TURN) {
         // The old page leaves the other way, and a little slower than the new one comes.
         float k = Motion.out(t / TURN);
         int way = this.page > this.from ? 1 : -1;
         Object[] old = Motion.scale(g, 0.0F, 0.0F, 1.0F, 1.0F, Math.max(0.0F, 1.0F - k * 1.6F));
         g.translate(-way * k * 150.0F, 0.0F);
         this.page(g, os, this.from, 9.0, way);
         Motion.back(g, old);
         this.hits.clear();
      }

      this.page(g, os, this.page, t, this.from > this.page ? -1 : 1);
      this.frame(g, os, t);
      if (this.going()) {
         this.hits.clear();
      }

      Motion.back(g, was);
   }

   /** The button, the dots and the way past all this. */
   private void frame(Graphics2D g, PhoneOS os, double t) {
      boolean last = this.page == PAGES - 1;
      float press = this.tapped.equals("next") ? (float)Math.max(0.0, 1.0 - seconds(this.tappedAt) / 0.25) : 0.0F;
      float[] flat = {1.0F - press * 0.04F, 1.0F - press * 0.08F};
      Object[] was = Motion.scale(g, PhoneOS.W * 0.5F, BUTTON_Y + 31.0F, flat[0], flat[1], 1.0F);
      g.setColor(Ui.BLUE);
      g.fill(Ui.round(46.0F, BUTTON_Y, PhoneOS.W - 92.0F, 62.0F, 20.0F));
      if (this.hovered.equals("next")) {
         g.setColor(new Color(255, 255, 255, 30));
         g.fill(Ui.round(46.0F, BUTTON_Y, PhoneOS.W - 92.0F, 62.0F, 20.0F));
      }

      String s = last ? "Start" : "Continue";
      Ui.center(g, Ui.smaller(g, os.fonts.semibold(23.0F), s, 380.0F), Color.WHITE, s, PhoneOS.W * 0.5F, BUTTON_Y + 39.5F);
      Motion.back(g, was);
      this.hits.add(new Hit(46.0F, BUTTON_Y, PhoneOS.W - 92.0F, 62.0F, "next", this::next));
      float turned = this.from < 0 ? this.page : this.from + (this.page - this.from) * Motion.out(t / TURN);
      for (int i = 0; i < PAGES; i++) {
         float near = Math.max(0.0F, 1.0F - Math.abs(i - turned));
         float w = 9.0F + 13.0F * near;
         // The long one pushes its neighbours.
         float x = PhoneOS.W * 0.5F + (i - (PAGES - 1) * 0.5F) * 20.0F + Math.max(-1.0F, Math.min(1.0F, i - turned)) * 6.0F;
         g.setColor(near > 0.5F ? Ui.BLUE : Ui.TERTIARY);
         g.fill(Ui.round(x - w * 0.5F, 1006.0F, w, 9.0F, 4.5F));
      }

      if (this.page > HELLO) {
         Icons.CHEVRON_LEFT.draw(g, 34.0F, SKIP_Y + 20.0F, 22.0F, Ui.BLUE);
         this.hits.add(new Hit(0.0F, SKIP_Y - 8.0F, 90.0F, 58.0F, "back", this::back));
      }

      if (!last) {
         Font f = os.fonts.regular(20.0F);
         Ui.right(g, f, Ui.BLUE, "Skip", PhoneOS.W - 30.0F, SKIP_Y + 27.0F);
         this.hits.add(new Hit(PhoneOS.W - 130.0F, SKIP_Y - 8.0F, 130.0F, 58.0F, "skip", this::finish));
      }
   }

   private void page(Graphics2D g, PhoneOS os, int which, double t, int way) {
      switch (which) {
         case HELLO -> this.hello(g, os, t);
         case LANGUAGE -> this.languages(g, os, t, way);
         case LOOK -> this.looks(g, os, t, way);
         case CASE -> this.cases(g, os, t, way);
         case KEYS -> this.keys(g, os, t, way);
         default -> this.ready(g, os, t);
      }
   }

   /** The i-th thing on a page comes a moment after the one before. */
   private static Object[] comes(Graphics2D g, double t, int i, int way) {
      float k = Motion.out(Motion.late(t, i, 0.045, 0.5));
      Object[] was = Motion.scale(g, 0.0F, 0.0F, 1.0F, 1.0F, k);
      g.translate((1.0F - k) * way * 90.0F, 0.0F);
      return was;
   }

   private static void title(Graphics2D g, PhoneOS os, double t, int way, String title, String text) {
      Object[] was = comes(g, t, 0, way);
      Ui.center(g, Ui.smaller(g, os.fonts.bold(38.0F), title, 440.0F), Ui.LABEL, title, PhoneOS.W * 0.5F, 176.0F);
      Font f = os.fonts.regular(19.0F);
      float y = 212.0F;
      for (String line : Ui.lines(g, f, text, 430.0F)) {
         Ui.center(g, f, Ui.SECONDARY, line, PhoneOS.W * 0.5F, y);
         y += 26.0F;
      }

      Motion.back(g, was);
   }

   private static void chosen(Graphics2D g, float cx, float cy, float size) {
      if (size <= 0.01F) {
         return;
      }

      Object[] was = Motion.scale(g, cx, cy, size, size, 1.0F);
      g.setColor(Ui.BLUE);
      g.fill(new Ellipse2D.Float(cx - 14.0F, cy - 14.0F, 28.0F, 28.0F));
      g.setColor(Color.WHITE);
      g.setStroke(new BasicStroke(3.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      Path2D.Float p = new Path2D.Float();
      p.moveTo(cx - 6.0F, cy + 0.5F);
      p.lineTo(cx - 1.5F, cy + 5.0F);
      p.lineTo(cx + 6.5F, cy - 5.0F);
      g.draw(p);
      Motion.back(g, was);
   }

   /** A thing just tapped goes past its size and comes back. */
   private float pop(String id) {
      double t = seconds(this.tappedAt) / 0.4;
      return !id.equals(this.tapped) || t >= 1.0 ? 1.0F : 0.75F + 0.25F * Motion.settle(t);
   }

   // ---- hello

   private void hello(Graphics2D g, PhoneOS os, double t) {
      // The phone drops in, flattens a little and stands.
      double fall = Math.min(1.0, t / 0.32);
      float[] flat = Motion.land((t - 0.32) / 0.7, t < 0.32 ? 0.0 : 0.16);
      float y = (float)(-420.0 * (1.0 - fall * fall));
      Object[] was = Motion.scale(g, PhoneOS.W * 0.5F, 560.0F, flat[0], flat[1], 1.0F);
      g.translate(0.0F, y);
      phone(g, PhoneOS.W * 0.5F, 420.0F, 280.0F, (float)Math.max(0.0, Math.min(1.0, (t - 0.5) / 0.4)));
      Motion.back(g, was);
      int i = (int)(t / GREETING) % GREETINGS.length;
      double in = t % GREETING;
      float k = Motion.out(in / 0.5);
      float away = Motion.away((in - GREETING + 0.25) / 0.25);
      was = Motion.scale(g, PhoneOS.W * 0.5F, 680.0F, 0.9F + 0.1F * k, 0.9F + 0.1F * k, k * (1.0F - away));
      g.translate(0.0F, (1.0F - k) * 24.0F - away * 14.0F);
      Lang.names(() -> Ui.center(g, os.fonts.bold(60.0F), Ui.LABEL, GREETINGS[i], PhoneOS.W * 0.5F, 690.0F));
      Motion.back(g, was);
      was = comes(g, t, 9, 0);
      String s = "A few steps and your phone is ready.";
      Ui.center(g, Ui.smaller(g, os.fonts.regular(21.0F), s, 440.0F), Ui.SECONDARY, s, PhoneOS.W * 0.5F, 752.0F);
      Motion.back(g, was);
   }

   /** The phone itself from the front, its screen lighting up. */
   private static void phone(Graphics2D g, float cx, float cy, float high, float lit) {
      float w = high * 0.49F;
      float x = cx - w * 0.5F;
      float y = cy - high * 0.5F;
      g.setColor(new Color(0, 0, 0, 30));
      g.fill(new Ellipse2D.Float(cx - w * 0.55F, y + high - 6.0F, w * 1.1F, 18.0F));
      g.setColor(new Color(OssConfig.get().frameColor()));
      g.fill(Ui.round(x, y, w, high, 27.0F));
      g.setColor(Color.BLACK);
      Shape screen = Ui.round(x + 5.0F, y + 5.0F, w - 10.0F, high - 10.0F, 22.0F);
      g.fill(screen);
      if (lit > 0.0F) {
         Object[] was = Motion.scale(g, cx, cy, 1.0F, 1.0F, lit);
         g.setPaint(new java.awt.GradientPaint(x, y, new Color(0x5E5CE6), x + w, y + high, new Color(0xFF7EB0)));
         g.fill(screen);
         for (int i = 0; i < 12; i++) {
            float k = Motion.over(Motion.late(lit * 0.9, i, 0.04, 0.4));
            float d = w * 0.145F * Math.max(0.0F, k);
            float ix = x + w * (0.19F + i % 3 * 0.31F);
            float iy = y + high * (0.24F + i / 3 * 0.15F);
            g.setColor(new Color(255, 255, 255, 150 + i * 31 % 90));
            g.fill(Ui.round(ix - d * 0.5F, iy - d * 0.5F, d, d, d * 0.28F));
         }

         Motion.back(g, was);
      }

      g.setColor(Color.BLACK);
      g.fill(Ui.round(cx - 21.0F, y + 13.0F, 42.0F, 12.0F, 6.0F));
   }

   // ---- language

   private void languages(Graphics2D g, PhoneOS os, double t, int way) {
      title(g, os, t, way, "Language", "You can change all of this later in Settings.");
      String now = OssConfig.get().language();
      int n = Lang.CODES.length + 1;
      float y = 286.0F;
      for (int i = 0; i < n; i++) {
         String code = i == 0 ? "" : Lang.CODES[i - 1];
         String id = "language " + code;
         Object[] was = comes(g, t, i + 1, way);
         float top = y + i * 64.0F;
         boolean on = code.equals(now);
         g.setColor(Ui.CARD);
         g.fill(Ui.round(Ui.INSET, top, PhoneOS.W - Ui.INSET * 2.0F, 57.0F, 16.0F));
         if (on || this.hovered.equals(id)) {
            g.setColor(Ui.alpha(Ui.BLUE, on ? 26 : 12));
            g.fill(Ui.round(Ui.INSET, top, PhoneOS.W - Ui.INSET * 2.0F, 57.0F, 16.0F));
         }

         Font f = on ? os.fonts.semibold(22.0F) : os.fonts.regular(22.0F);
         if (i == 0) {
            Ui.text(g, Ui.smaller(g, f, "Same as Minecraft", 380.0F), Ui.LABEL, "Same as Minecraft", Ui.INSET + 20.0F, top + 36.5F);
         } else {
            String name = Lang.NAMES[i - 1];
            float at = top + 36.5F;
            Lang.names(() -> Ui.text(g, f, Ui.LABEL, name, Ui.INSET + 20.0F, at));
         }

         if (on) {
            chosen(g, PhoneOS.W - Ui.INSET - 32.0F, top + 28.5F, this.pop(id));
         }

         Motion.back(g, was);
         this.hits.add(new Hit(Ui.INSET, top, PhoneOS.W - Ui.INSET * 2.0F, 64.0F, id, () -> OssConfig.get().setLanguage(code)));
      }
   }

   // ---- light or dark

   private void looks(Graphics2D g, PhoneOS os, double t, int way) {
      title(g, os, t, way, "Appearance", "Light by day, dark at night in your world.");
      int now = OssConfig.get().look();
      String[] names = {"Light", "Dark", "Automatic"};
      for (int i = 0; i < 3; i++) {
         int look = i;
         String id = "look " + i;
         float cx = PhoneOS.W * 0.5F + (i - 1) * 154.0F;
         Object[] was = comes(g, t, i + 1, way);
         Object[] big = Motion.scale(g, cx, 460.0F, this.pop(id), this.pop(id), 1.0F);
         sample(g, cx, 330.0F, i);
         Motion.back(g, big);
         if (now == i) {
            g.setColor(Ui.BLUE);
            g.setStroke(new BasicStroke(3.5F));
            g.draw(Ui.round(cx - 70.0F, 324.0F, 140.0F, 276.0F, 28.0F));
         }

         Ui.center(g, Ui.smaller(g, os.fonts.semibold(20.0F), names[i], 146.0F), Ui.LABEL, names[i], cx, 636.0F);
         if (now == i) {
            chosen(g, cx, 672.0F, this.pop(id));
         } else {
            g.setColor(Ui.TERTIARY);
            g.setStroke(new BasicStroke(2.0F));
            g.draw(new Ellipse2D.Float(cx - 13.0F, 659.0F, 26.0F, 26.0F));
         }

         Motion.back(g, was);
         this.hits.add(new Hit(cx - 77.0F, 316.0F, 154.0F, 390.0F, id, () -> OssConfig.get().setLook(look)));
      }
   }

   /** 0 light, 1 dark, 2 half of each. */
   private static void sample(Graphics2D g, float cx, float y, int which) {
      float x = cx - 64.0F;
      Shape box = Ui.round(x, y, 128.0F, 264.0F, 23.0F);
      Shape clip = g.getClip();
      for (int half = 0; half < (which == 2 ? 2 : 1); half++) {
         boolean dark = which == 1 || half == 1;
         if (half == 1) {
            Path2D.Float p = new Path2D.Float();
            p.moveTo(x + 128.0F, y);
            p.lineTo(x + 128.0F, y + 264.0F);
            p.lineTo(x, y + 264.0F);
            p.closePath();
            g.clip(p);
         }

         g.setColor(dark ? Color.BLACK : new Color(242, 242, 247));
         g.fill(box);
         g.setColor(dark ? new Color(255, 255, 255, 220) : new Color(0, 0, 0, 220));
         g.fill(Ui.round(x + 14.0F, y + 30.0F, 58.0F, 11.0F, 5.0F));
         for (int i = 0; i < 2; i++) {
            float top = y + 54.0F + i * 98.0F;
            g.setColor(dark ? new Color(44, 44, 46) : Color.WHITE);
            g.fill(Ui.round(x + 10.0F, top, 108.0F, 88.0F, 12.0F));
            for (int k = 0; k < 3; k++) {
               g.setColor(new Color[]{Ui.BLUE, Ui.GREEN, Ui.ORANGE, Ui.PINK, Ui.INDIGO, Ui.TEAL}[i * 3 + k]);
               g.fill(Ui.round(x + 18.0F, top + 9.0F + k * 26.0F, 17.0F, 17.0F, 5.0F));
               g.setColor(dark ? new Color(255, 255, 255, 70) : new Color(0, 0, 0, 46));
               g.fill(Ui.round(x + 43.0F, top + 14.0F + k * 26.0F, 62.0F - k * 11.0F, 7.0F, 3.5F));
            }
         }
      }

      g.setClip(clip);
      g.setColor(new Color(128, 128, 128, 90));
      g.setStroke(new BasicStroke(1.2F));
      g.draw(box);
   }

   // ---- the case

   private void cases(Graphics2D g, PhoneOS os, double t, int way) {
      title(g, os, t, way, "Your Case", "There are more in Settings, with stickers and straps to put on yourself.");
      if (this.looks == null) {
         this.looks = new ArrayList<>(Decorator.ready().entrySet());
      }

      int color = OssConfig.get().color();
      String now = Cases.get().look().write();
      for (int i = 0; i < 6; i++) {
         int k = i;
         String id = "color " + i;
         float cx = PhoneOS.W * 0.5F + (i - 2.5F) * 62.0F;
         Object[] was = comes(g, t, 1, way);
         float r = 20.0F * this.pop(id);
         g.setColor(new Color(OssConfig.swatch(i)));
         g.fill(new Ellipse2D.Float(cx - r, 300.0F - r, r * 2.0F, r * 2.0F));
         g.setColor(new Color(128, 128, 128, 110));
         g.setStroke(new BasicStroke(1.0F));
         g.draw(new Ellipse2D.Float(cx - r, 300.0F - r, r * 2.0F, r * 2.0F));
         if (i == color) {
            g.setColor(Ui.BLUE);
            g.setStroke(new BasicStroke(3.0F));
            g.draw(new Ellipse2D.Float(cx - 25.5F, 274.5F, 51.0F, 51.0F));
         }

         Motion.back(g, was);
         this.hits.add(new Hit(cx - 31.0F, 268.0F, 62.0F, 64.0F, id, () -> {
            Look l = Cases.get().look().copy();
            l.phone = k;
            this.wear(l);
         }));
      }

      int shown = Math.min(8, this.looks.size() + 1);
      for (int i = 0; i < shown; i++) {
         float x = Ui.INSET + 2.0F + i % 4 * 117.0F;
         float y = 350.0F + i / 4 * 268.0F;
         String name = i == 0 ? "No case" : this.looks.get(i - 1).getKey();
         Look l = i == 0 ? new Look() : Look.read(this.looks.get(i - 1).getValue());
         l.phone = color;
         String text = l.write();
         String id = "case " + i;
         boolean on = text.equals(now);
         Object[] was = comes(g, t, i + 2, way);
         g.setColor(Ui.CARD);
         g.fill(Ui.round(x, y, 110.0F, 256.0F, 20.0F));
         if (on || this.hovered.equals(id)) {
            g.setColor(Ui.alpha(Ui.BLUE, on ? 28 : 12));
            g.fill(Ui.round(x, y, 110.0F, 256.0F, 20.0F));
         }

         if (on) {
            g.setColor(Ui.BLUE);
            g.setStroke(new BasicStroke(3.0F));
            g.draw(Ui.round(x + 1.5F, y + 1.5F, 107.0F, 253.0F, 19.0F));
         }

         BufferedImage pic = Decorator.picture(text);
         float pop = this.pop(id);
         Object[] big = Motion.scale(g, x + 55.0F, y + 104.0F, pop, pop, 1.0F);
         g.drawImage(pic, Math.round(x + 2.0F), Math.round(y + 18.0F), 106, 187, null);
         Motion.back(g, big);
         // "Clear" is also a word for empty.
         String said = name.equals("Clear") ? Lang.of("Clear", "See-through") : name;
         Ui.center(g, Ui.smaller(g, os.fonts.semibold(17.0F), said, 100.0F), Ui.LABEL, said, x + 55.0F, y + 236.0F);
         Motion.back(g, was);
         this.hits.add(new Hit(x - 3.0F, y, 117.0F, 262.0F, id, () -> this.wear(Look.read(text))));
      }
   }

   private void wear(Look l) {
      Cases.get().wear(l);
      Cases.get().settle();
   }

   // ---- the keys

   private void keys(Graphics2D g, PhoneOS os, double t, int way) {
      title(g, os, t, way, "Keys", "You can change them in the game's Controls.");
      for (int i = 0; i < TAUGHT.length; i++) {
         float y = 284.0F + i * 72.0F;
         Object[] was = comes(g, t, i + 1, way);
         g.setColor(Ui.CARD);
         g.fill(Ui.round(Ui.INSET, y, PhoneOS.W - Ui.INSET * 2.0F, 64.0F, 17.0F));
         String key = Device.get().callKey(TAUGHT[i][0]);
         boolean none = key == null || key.isBlank();
         String cap = none ? "—" : key;
         Font f = os.fonts.semibold(21.0F);
         float[] wide = new float[1];
         Lang.names(() -> wide[0] = Math.min(150.0F, Math.max(46.0F, Ui.width(g, f, cap) + 26.0F)));
         float right = PhoneOS.W - Ui.INSET - 16.0F;
         // One after the other they are pressed once, to say what they are.
         double at = (t - 0.55 - i * 0.12) / 0.3;
         float down = at > 0.0 && at < 1.0 ? (float)Math.sin(at * Math.PI) * 3.0F : 0.0F;
         g.setColor(Ui.HANDLE);
         g.fill(Ui.round(right - wide[0], y + 13.0F, wide[0], 41.0F, 11.0F));
         g.setColor(Ui.BUTTON);
         g.fill(Ui.round(right - wide[0], y + 10.0F + down, wide[0], 40.0F, 11.0F));
         Lang.names(() -> Ui.center(g, Ui.smaller(g, f, cap, wide[0] - 14.0F), Ui.LABEL, cap, right - wide[0] * 0.5F, y + 37.5F + down));
         float room = right - wide[0] - Ui.INSET - 36.0F;
         Ui.text(g, Ui.smaller(g, os.fonts.regular(21.0F), TAUGHT[i][1], room), Ui.LABEL, TAUGHT[i][1], Ui.INSET + 20.0F, y + 39.5F);
         Motion.back(g, was);
      }

      Object[] was = comes(g, t, 8, way);
      Font f = os.fonts.regular(19.0F);
      float y = 762.0F;
      for (String s : new String[]{"Swipe up from the bottom to go home.", "Pull down the upper right corner for the Control Center."}) {
         for (String line : Ui.lines(g, f, s, 420.0F)) {
            Ui.center(g, f, Ui.SECONDARY, line, PhoneOS.W * 0.5F, y);
            y += 25.0F;
         }

         y += 9.0F;
      }

      Motion.back(g, was);
   }

   // ---- done

   private void ready(Graphics2D g, PhoneOS os, double t) {
      for (int i = 0; i < 26; i++) {
         double k = Motion.late(t, i % 5, 0.03, 1.3);
         if (k > 0.0 && k < 1.0) {
            double a = i * 2.399963;
            double far = 130.0 + i * 37 % 110;
            double x = PhoneOS.W * 0.5 + Math.cos(a) * far * Motion.out(k);
            double y = 410.0 + Math.sin(a) * far * Motion.out(k) + 190.0 * k * k;
            g.setColor(Ui.alpha(new Color[]{Ui.BLUE, Ui.PINK, Ui.YELLOW, Ui.GREEN, Ui.ORANGE}[i % 5], (int)(255 * Math.min(1.0, (1.0 - k) * 2.5))));
            java.awt.geom.AffineTransform was = g.getTransform();
            g.translate(x, y);
            g.rotate(a + k * 7.0);
            g.fill(Ui.round(-6.0F, -3.5F, 12.0F, 7.0F, 2.0F));
            g.setTransform(was);
         }
      }

      float k = Motion.settle(t / 0.9);
      Object[] was = Motion.scale(g, PhoneOS.W * 0.5F, 410.0F, k, k, 1.0F);
      g.setColor(Ui.GREEN);
      g.fill(new Ellipse2D.Float(PhoneOS.W * 0.5F - 74.0F, 336.0F, 148.0F, 148.0F));
      float drawn = Motion.out((t - 0.2) / 0.4);
      if (drawn > 0.0F) {
         g.setColor(Color.WHITE);
         g.setStroke(new BasicStroke(13.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 10.0F, new float[]{130.0F * drawn, 400.0F}, 0.0F));
         Path2D.Float p = new Path2D.Float();
         p.moveTo(PhoneOS.W * 0.5F - 32.0F, 412.0F);
         p.lineTo(PhoneOS.W * 0.5F - 9.0F, 436.0F);
         p.lineTo(PhoneOS.W * 0.5F + 34.0F, 386.0F);
         g.draw(p);
      }

      Motion.back(g, was);
      was = comes(g, t, 5, 0);
      String s = "Your phone is ready";
      Ui.center(g, Ui.smaller(g, os.fonts.bold(38.0F), s, 440.0F), Ui.LABEL, s, PhoneOS.W * 0.5F, 574.0F);
      Motion.back(g, was);
      Font f = os.fonts.regular(21.0F);
      float y = 626.0F;
      int i = 7;
      for (String line : new String[]{"More apps and games are in the App Store.", "Add your friends in Contacts to write and call."}) {
         was = comes(g, t, i++, 0);
         for (String part : Ui.lines(g, f, line, 420.0F)) {
            Ui.center(g, f, Ui.SECONDARY, part, PhoneOS.W * 0.5F, y);
            y += 28.0F;
         }

         Motion.back(g, was);
         y += 10.0F;
      }
   }
}
