package dev.ossphone.os;

import dev.ossphone.os.HomeLayout.Icon;
import dev.ossphone.os.HomeLayout.Item;
import dev.ossphone.os.HomeLayout.Pic;
import dev.ossphone.os.HomeLayout.State;
import dev.ossphone.os.HomeLayout.Theme;
import dev.ossphone.os.HomeLayout.Widget;
import dev.ossphone.os.HomeLayout.Words;
import dev.ossphone.os.apps.WallpaperCrop;
import dev.ossphone.os.icons.AppIcons;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/** The pages that come up from below while the home screen is arranged: what can be added, a widget, an icon, and themes. */
final class HomeSheet {
   static final Color BACK = new Color(28, 30, 36);
   static final Color WELL = new Color(43, 46, 54);
   static final Color DIM = new Color(165, 171, 184);
   static final Color BLUE = new Color(47, 140, 255);
   private static final Color RED = new Color(255, 123, 115);
   private static final Color CHOSEN = new Color(245, 246, 248);
   private static final Color CHOSEN_INK = new Color(23, 25, 30);
   private static final float X = 24.0F;
   private static final float WIDE = PhoneOS.W - X * 2.0F;
   private static final int[] INKS = {0xFFFFFFFF, 0xFF16181D, 0xFFFFD84D, 0xFFFF6F61, 0xFFFF9ECB, 0xFF7EE0C3, 0xFF6DB7FF, 0xFFB79BFF};
   private static final int[][] BACKS = {
      {0xFFFFFFFF, 0xFFE9ECF2}, {0xFF23262E, 0xFF101216}, {0xFFFF9A76, 0xFFF2577C}, {0xFFFFD86B, 0xFFF7A13B}, {0xFF8FE0B0, 0xFF2F9E86}, {0xFF7CC4FF, 0xFF2F6FE0}, {0xFFC3A4FF, 0xFF6B4DE0}, {0xFFFFC2DC, 0xFFF08BB4}, {0xFF5C4A3C, 0xFF2E241D}
   };
   private static final int[] WHITE_BACK = BACKS[0];
   private static final int[] DARK_BACK = BACKS[1];
   private static final int DARK_INK = 0xFF16181D;
   private static final String[] SIZES = {"Small", "Wide", "Large", "Strip"};
   private static final int[][] CELLS = {{2, 2}, {4, 2}, {4, 4}, {4, 1}};

   private enum Page { NONE, GALLERY, WIDGET, ICON, STYLE, PHOTOS, BUTTON }

   private record Zone(float x, float y, float w, float h, boolean body, Runnable tap, Consumer<Float> slide) {
   }

   private final HomeGrid grid;
   private final PhoneOS os;
   private Page page = Page.NONE;
   private Page before = Page.NONE;
   private long since;
   private int revision;
   private int tab;
   private float scroll;
   private float tall;
   private final List<Zone> zones = new ArrayList<>();
   /** Between the head of the page and the end of the screen: this part scrolls. */
   private float bodyTop;
   private boolean inBody;
   private float y;

   private Item widget;
   private String app;
   private HomeCrop crop;
   private WallpaperCrop wall;
   /** What was read on another thread is put to use here. */
   private final Queue<Runnable> later = new ConcurrentLinkedQueue<>();
   private volatile boolean reading;

   HomeSheet(HomeGrid grid, PhoneOS os) {
      this.grid = grid;
      this.os = os;
   }

   boolean open() {
      return this.page != Page.NONE;
   }

   boolean moving() {
      return this.open() && System.nanoTime() - this.since < 260_000_000L;
   }

   int hash() {
      int h = this.revision * 31 + this.page.ordinal() + Math.round(this.scroll * 2.0F) * 7 + (this.reading ? 3 : 0) + this.later.size() * 5;
      h = h * 31 + (this.crop == null ? 0 : this.crop.hash() + 1) + (this.wall == null ? 0 : this.wall.revision() + 1);
      return h * 31 + (this.field == null ? 0 : this.fields.get(this.field).hashCode()) + (this.open() ? AppIcons.looks() : 0);
   }

   private void to(Page p) {
      if (this.page == Page.NONE) {
         this.since = System.nanoTime();
         this.os.hush();
      }

      this.settle();
      this.page = p;
      this.scroll = 0.0F;
      this.mixing = null;
      this.revision++;
   }

   void gallery() {
      this.to(Page.GALLERY);
   }

   void style() {
      this.to(Page.STYLE);
   }

   void widget(Item i) {
      this.widget = i;
      this.tab = !i.look.type.equals("photo") ? 3 : i.look.text != null && i.look.pic == null ? 2 : 1;
      this.to(Page.WIDGET);
   }

   void icon(String app) {
      this.app = app;
      Icon c = this.grid.state().icons.get(app);
      this.tab = c == null || !c.drawn() ? 0 : c.pic != null ? 1 : 2;
      this.to(Page.ICON);
   }

   void close() {
      this.crop = null;
      this.wall = null;
      if (this.open()) {
         this.settle();
         this.page = Page.NONE;
         this.grid.keep();
      }
   }

   void back() {
      if (this.crop != null) {
         this.crop.cancel();
      } else if (this.wall != null) {
         this.wall = null;
      } else if (this.page == Page.PHOTOS) {
         this.to(this.before);
      } else {
         this.close();
      }

      this.revision++;
   }

   /** Once for every picture of the screen, before it is drawn. */
   void tick() {
      for (Runnable r = this.later.poll(); r != null; r = this.later.poll()) {
         r.run();
         this.revision++;
      }
   }

   // ------------------------------------------------------------ parts of a page

   static void button(Graphics2D g, PhoneOS os, float x, float y, float w, String s, Color back, Color ink) {
      g.setColor(back);
      g.fill(Ui.round(x, y, w, 50.0F, 15.0F));
      Ui.center(g, os.fonts.semibold(17.0F), ink, s, x + w * 0.5F, y + 31.0F);
   }

   static void toggle(Graphics2D g, float x, float y, boolean on) {
      g.setColor(on ? new Color(52, 199, 89) : new Color(255, 255, 255, 48));
      g.fill(Ui.round(x, y, 46.0F, 27.0F, 13.5F));
      g.setColor(Color.WHITE);
      g.fill(new Ellipse2D.Float(x + (on ? 21.0F : 2.0F), y + 2.0F, 23.0F, 23.0F));
   }

   private void zone(float x, float y, float w, float h, Runnable tap) {
      this.zones.add(new Zone(x, y, w, h, this.inBody, tap, null));
   }

   private void head(Graphics2D g, float top, String title, String done) {
      g.setColor(new Color(0, 0, 0, 120));
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      this.zone(0.0F, 0.0F, PhoneOS.W, top, this::close);
      float t = Math.min(1.0F, (System.nanoTime() - this.since) / 2.4E8F);
      g.translate(0.0, (1.0F - t) * (1.0F - t) * 420.0F);
      g.setColor(BACK);
      g.fill(Ui.round(0.0F, top, PhoneOS.W, PhoneOS.H - top + 60.0F, 38.0F));
      Ui.text(g, this.os.fonts.bold(23.0F), CHOSEN, title, X, top + 52.0F);
      Font f = this.os.fonts.semibold(18.0F);
      float w = Ui.width(g, f, done) + 40.0F;
      g.setColor(WELL);
      g.fill(Ui.round(PhoneOS.W - X - w, top + 22.0F, w, 44.0F, 22.0F));
      Ui.center(g, f, CHOSEN, done, PhoneOS.W - X - w * 0.5F, top + 50.0F);
      this.zone(PhoneOS.W - X - w - 8.0F, top + 14.0F, w + 24.0F, 60.0F, this.page == Page.PHOTOS ? this::back : this::close);
   }

   private Shape clip;

   private void begin(Graphics2D g, float top) {
      this.bodyTop = top;
      this.inBody = true;
      this.scroll = Math.max(0.0F, Math.min(this.scroll, Math.max(0.0F, this.tall - (PhoneOS.H - top))));
      this.y = top - this.scroll;
      this.clip = g.getClip();
      g.clip(new Rectangle2D.Float(0.0F, top, PhoneOS.W, PhoneOS.H - top));
   }

   private void end(Graphics2D g) {
      this.tall = this.y + this.scroll - this.bodyTop + 60.0F;
      this.inBody = false;
      g.setClip(this.clip);
   }

   private void title(Graphics2D g, String s) {
      Ui.text(g, this.os.fonts.semibold(18.0F), DIM, s, X, this.y + 38.0F);
      this.y += 52.0F;
   }

   private void row(Graphics2D g, String[] names, int chosen, IntConsumer pick) {
      g.setColor(WELL);
      g.fill(Ui.round(X, this.y, WIDE, 54.0F, 15.0F));
      float w = (WIDE - 8.0F) / names.length;
      Font f = this.os.fonts.semibold(names.length > 5 ? 15.0F : 17.0F);
      for (int i = 0; i < names.length; i++) {
         float x = X + 4.0F + i * w;
         if (i == chosen) {
            g.setColor(CHOSEN);
            g.fill(Ui.round(x, this.y + 4.0F, w, 46.0F, 12.0F));
         }

         Ui.center(g, f, i == chosen ? CHOSEN_INK : DIM, names[i], x + w * 0.5F, this.y + 33.0F);
         int k = i;
         this.zone(x, this.y, w, 54.0F, () -> pick.accept(k));
      }

      this.y += 54.0F;
   }

   private void slider(Graphics2D g, String name, String value, float part, Consumer<Float> to) {
      Font f = this.os.fonts.regular(17.0F);
      Ui.text(g, f, DIM, name, X, this.y + 32.0F);
      Ui.right(g, f, DIM, value, X + WIDE, this.y + 32.0F);
      this.track(g, this.y + 57.0F, part, null, to);
      this.y += 76.0F;
   }

   private void track(Graphics2D g, float ty, float part, java.awt.Paint paint, Consumer<Float> to) {
      float x = X + 13.0F;
      float w = WIDE - 26.0F;
      g.setPaint(paint == null ? new Color(255, 255, 255, 48) : paint);
      float high = paint == null ? 7.0F : 14.0F;
      g.fill(Ui.round(X, ty - high * 0.5F, WIDE, high, high * 0.5F));
      g.setColor(new Color(0, 0, 0, 80));
      g.fill(new Ellipse2D.Float(x + part * w - 14.5F, ty - 13.0F, 29.0F, 29.0F));
      g.setColor(Color.WHITE);
      g.fill(new Ellipse2D.Float(x + part * w - 14.0F, ty - 14.0F, 28.0F, 28.0F));
      this.zones.add(new Zone(X - 10.0F, ty - 22.0F, WIDE + 20.0F, 44.0F, this.inBody, null, px -> {
         to.accept(Math.max(0.0F, Math.min(1.0F, (px - x) / w)));
         this.revision++;
      }));
   }

   private void choice(Graphics2D g, String name, boolean on, Runnable turn) {
      Ui.text(g, this.os.fonts.regular(18.0F), CHOSEN, name, X, this.y + 36.0F);
      toggle(g, X + WIDE - 46.0F, this.y + 17.0F, on);
      this.zone(X, this.y, WIDE, 60.0F, turn);
      this.y += 60.0F;
   }

   private record Button(String name, Color back, Color ink, Runnable tap) {
   }

   private void buttons(Graphics2D g, List<Button> all) {
      Font f = this.os.fonts.semibold(17.0F);
      float x = X;
      for (Button b : all) {
         float w = Ui.width(g, f, b.name) + 38.0F;
         if (x > X && x + w > X + WIDE) {
            x = X;
            this.y += 61.0F;
         }

         button(g, this.os, x, this.y, w, b.name, b.back, b.ink);
         this.zone(x, this.y, w, 50.0F, b.tap);
         x += w + 11.0F;
      }

      this.y += 50.0F;
   }

   /** The row of colors under which any other color is mixed. */
   private String mixing;

   private void colors(Graphics2D g, String id, int[][] list, int[] now, boolean auto, Consumer<int[]> pick) {
      int n = list.length + 1 + (auto ? 1 : 0);
      float step = Math.min(51.0F, (WIDE - 40.0F) / (n - 1));
      boolean known = now == null;
      for (int i = 0; i < n; i++) {
         float x = X + i * step;
         int k = i - (auto ? 1 : 0);
         boolean any = i == n - 1;
         boolean on;
         Ellipse2D.Float dot = new Ellipse2D.Float(x, this.y, 40.0F, 40.0F);
         if (any) {
            on = !known;
            for (int a = 0; a < 6; a++) {
               g.setColor(Color.getHSBColor(a / 6.0F, 0.72F, 1.0F));
               g.fill(new java.awt.geom.Arc2D.Float(x, this.y, 40.0F, 40.0F, a * 60.0F, 61.0F, java.awt.geom.Arc2D.PIE));
            }
         } else if (k < 0) {
            on = now == null;
            Device.World w = Device.get().world();
            g.setPaint(new GradientPaint(x, this.y, WeatherLook.top(w), x, this.y + 40.0F, WeatherLook.bottom(w)));
            g.fill(dot);
            WeatherLook.glyph(w).draw(g, x + 20.0F, this.y + 20.0F, 20.0F, Color.WHITE);
         } else {
            on = Arrays.equals(list[k], now);
            known |= on;
            g.setPaint(new GradientPaint(x, this.y, new Color(list[k][0]), x + 10.0F, this.y + 40.0F, new Color(list[k][list[k].length - 1])));
            g.fill(dot);
         }

         g.setColor(new Color(255, 255, 255, on ? 255 : 64));
         g.setStroke(new BasicStroke(on ? 3.0F : 2.0F));
         g.draw(on ? new Ellipse2D.Float(x - 4.5F, this.y - 4.5F, 49.0F, 49.0F) : dot);
         this.zone(x - 5.0F, this.y - 8.0F, step, 56.0F, () -> {
            this.mixing = any ? id : null;
            if (!any) {
               pick.accept(k < 0 ? null : list[k].clone());
               this.grid.keep();
            }
         });
      }

      this.y += 46.0F;
      if (id.equals(this.mixing)) {
         this.mixer(g, now == null ? 0xFF4B9BE8 : now[0], c -> pick.accept(new int[]{c, darker(c)}));
      }
   }

   private static int darker(int c) {
      return 0xFF000000 | (int)((c >> 16 & 255) * 0.72) << 16 | (int)((c >> 8 & 255) * 0.72) << 8 | (int)((c & 255) * 0.72);
   }

   /** Hue is lost in grey: what was chosen last is remembered. */
   private float hue;
   private float full;

   private void mixer(Graphics2D g, int now, Consumer<Integer> to) {
      float[] c = Color.RGBtoHSB(now >> 16 & 255, now >> 8 & 255, now & 255, null);
      if (c[2] > 0.02F && c[1] > 0.02F) {
         if (Math.abs(c[0] - this.hue) > 0.01F && Math.abs(c[0] - this.hue) < 0.99F) {
            this.hue = c[0];
         }
      }

      if (c[2] > 0.02F) {
         this.full = c[1];
      }

      float h = this.hue;
      float s = this.full;
      float b = c[2];
      Color[] ring = new Color[7];
      for (int i = 0; i < 7; i++) {
         ring[i] = Color.getHSBColor(i / 6.0F, 1.0F, 1.0F);
      }

      this.y += 14.0F;
      this.track(g, this.y + 22.0F, h, new java.awt.LinearGradientPaint(X, 0.0F, X + WIDE, 0.0F, new float[]{0.0F, 1 / 6.0F, 2 / 6.0F, 0.5F, 4 / 6.0F, 5 / 6.0F, 1.0F}, ring), v -> {
         this.hue = v;
         to.accept(Color.HSBtoRGB(v, Math.max(s, 0.03F), Math.max(b, 0.03F)));
      });
      this.track(g, this.y + 66.0F, s, new GradientPaint(X, 0.0F, Color.getHSBColor(h, 0.0F, Math.max(b, 0.3F)), X + WIDE, 0.0F, Color.getHSBColor(h, 1.0F, Math.max(b, 0.3F))), v -> {
         this.full = v;
         to.accept(Color.HSBtoRGB(h, v, Math.max(b, 0.03F)));
      });
      this.track(g, this.y + 110.0F, b, new GradientPaint(X, 0.0F, Color.BLACK, X + WIDE, 0.0F, Color.getHSBColor(h, s, 1.0F)), v -> to.accept(Color.HSBtoRGB(h, s, Math.max(v, 0.021F))));
      this.y += 134.0F;
   }

   // ------------------------------------------------------------ writing

   private final Map<String, TextEdit> fields = new HashMap<>();
   private final Map<String, Consumer<String>> writers = new HashMap<>();
   private String field;

   boolean writing() {
      return this.open() && this.field != null && this.crop == null && this.wall == null;
   }

   /** What is being written is done. */
   private void settle() {
      this.field = null;
      this.fields.clear();
      this.writers.clear();
   }

   private void write() {
      this.writers.get(this.field).accept(this.fields.get(this.field).text());
      this.revision++;
   }

   void typed(String s) {
      TextEdit e = this.fields.get(this.field);
      e.insert(this.field.equals("text") ? s.replaceAll("\\R", "\n") : s.replaceAll("\\R", " "));
      this.write();
   }

   void key(int key) {
      TextEdit e = this.fields.get(this.field);
      if (Keys.enter(key)) {
         if (this.field.equals("text") && e.text().chars().filter(c -> c == '\n').count() < 7L) {
            e.insert("\n");
            this.write();
         } else if (!this.field.equals("text")) {
            this.settle();
            this.grid.keep();
         }
      } else if (e.key(key)) {
         this.write();
      }
   }

   private void field(Graphics2D g, String id, String now, String hint, int longest, Consumer<String> to) {
      TextEdit e = this.fields.computeIfAbsent(id, k -> new TextEdit(now, longest));
      this.writers.put(id, to);
      boolean on = id.equals(this.field);
      Font f = this.os.fonts.thai(20.0F);
      boolean many = id.equals("text");
      List<String> lines = many ? List.of(e.text().split("\n", -1)) : List.of(e.text());
      float h = 32.0F + lines.size() * 28.0F;
      g.setColor(WELL);
      g.fill(Ui.round(X, this.y, WIDE, h, 15.0F));
      if (on) {
         g.setColor(BLUE);
         g.setStroke(new BasicStroke(2.0F));
         g.draw(Ui.round(X, this.y, WIDE, h, 15.0F));
      }

      float fy = this.y;
      if (!many) {
         e.line(g, f, CHOSEN, BLUE, hint, X + 16.0F, this.y + 37.0F, WIDE - 32.0F, on);
         this.zone(X, this.y, WIDE, h, () -> this.focus(id));
      } else {
         this.lines(g, f, e, lines, hint, on);
         this.zone(X, this.y, WIDE, h, () -> {
            this.focus(id);
            this.caret(e, lines, f, this.pressX, this.pressY - fy);
         });
      }

      this.y += h;
   }

   private void focus(String id) {
      if (!id.equals("text")) {
         this.fields.get(id).pressLine(this.pressX);
      }

      this.field = id;
   }

   private Graphics2D ruler;

   private Graphics2D ruler() {
      if (this.ruler == null) {
         this.ruler = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB).createGraphics();
         Ui.quality(this.ruler);
      }

      return this.ruler;
   }

   /** How far a line too long for the field is moved to the left. */
   private static float shift(Graphics2D g, Font f, String upTo) {
      return Math.max(0.0F, Ui.width(g, f, upTo) - (WIDE - 40.0F));
   }

   private void lines(Graphics2D g, Font f, TextEdit e, List<String> lines, String hint, boolean on) {
      Shape old = g.getClip();
      g.clip(new Rectangle2D.Float(X + 14.0F, this.y, WIDE - 26.0F, 32.0F + lines.size() * 28.0F));
      if (e.text().isEmpty()) {
         Ui.text(g, f, DIM, hint, X + 16.0F, this.y + 37.0F);
      }

      int at = 0;
      for (int i = 0; i < lines.size(); i++) {
         String s = lines.get(i);
         float base = this.y + 37.0F + i * 28.0F;
         int in = e.caret() - at;
         boolean here = on && in >= 0 && in <= s.length();
         float x = X + 16.0F - (here ? shift(g, f, s.substring(0, in)) : 0.0F);
         if (on && e.chosen() && e.from() <= at + s.length() && e.to() > at) {
            float a = Ui.width(g, f, s.substring(0, Math.max(0, e.from() - at)));
            float b = Ui.width(g, f, s.substring(0, Math.min(s.length(), e.to() - at)));
            g.setColor(Ui.alpha(BLUE, 110));
            g.fill(new Rectangle2D.Float(x + a, base - 21.0F, Math.max(4.0F, b - a), 28.0F));
         }

         Ui.text(g, f, CHOSEN, s, x, base);
         if (here && System.currentTimeMillis() / 530L % 2L == 0L) {
            g.setColor(BLUE);
            g.fill(new Rectangle2D.Float(x + Ui.width(g, f, s.substring(0, in)), base - 20.0F, 2.5F, 27.0F));
         }

         at += s.length() + 1;
      }

      g.setClip(old);
   }

   private void caret(TextEdit e, List<String> lines, Font f, float px, float py) {
      int row = Math.max(0, Math.min(lines.size() - 1, (int)((py - 14.0F) / 28.0F)));
      int at = 0;
      for (int i = 0; i < row; i++) {
         at += lines.get(i).length() + 1;
      }

      String s = lines.get(row);
      int best = 0;
      float least = Float.MAX_VALUE;
      for (int i = 0; i <= s.length(); i++) {
         float d = Math.abs(X + 16.0F + Ui.width(this.ruler(), f, s.substring(0, i)) - px);
         if (d < least) {
            least = d;
            best = i;
         }
      }

      e.go(Math.min(e.text().length(), at + best), false);
   }

   // ------------------------------------------------------------ choosing a picture

   /** Where a picture goes that is being chosen: the size of the place, and who gets it. */
   private record Place(float w, float h, float r, Consumer<Pic> set, boolean wallpaper) {
   }

   private Place place;

   private void pictures(Graphics2D g, Pic now, String chosen, Place place) {
      List<String> all = new ArrayList<>(HomePictures.OURS);
      if (!place.wallpaper) {
         all.addAll(HomePictures.mine().stream().limit(9L).toList());
      } else {
         all.sort((a, b) -> a.charAt(0) - b.charAt(0));
      }

      float step = (WIDE - 82.0F) / 4.0F;
      for (int i = 0; i < all.size(); i++) {
         String id = all.get(i);
         float x = X + i % 5 * step;
         float ty = this.y + i / 5 * 76.0F;
         Shape box = Ui.round(x, ty, 82.0F, 64.0F, 14.0F);
         if (ty > this.bodyTop - 80.0F && ty < PhoneOS.H) {
            this.thumb(g, HomePictures.small(id, 164, 128), box);
         }

         if (id.equals(chosen)) {
            g.setColor(Color.WHITE);
            g.setStroke(new BasicStroke(3.0F));
            g.draw(Ui.round(x - 4.0F, ty - 4.0F, 90.0F, 72.0F, 17.0F));
         }

         this.zone(x, ty, 82.0F, 64.0F, () -> {
            if (place.wallpaper && id.charAt(0) == 'c') {
               this.setWall(id.charAt(1) - '0');
            } else if (place.wallpaper) {
               this.read(() -> HomePictures.whole(id), place);
            } else {
               this.crop(new Pic(id, 0.5, 0.5, 1.0), place);
            }
         });
      }

      this.y += (all.size() + 4) / 5 * 76.0F + 4.0F;
      List<Button> b = new ArrayList<>();
      b.add(new Button("From Photos", BLUE, Color.WHITE, () -> {
         this.place = place;
         this.photos = PhotoRoll.all();
         this.before = this.page;
         this.to(Page.PHOTOS);
      }));
      b.add(new Button("From Computer", BLUE, Color.WHITE, () -> Device.get().pickFiles("Pictures", new String[]{"png", "jpg", "jpeg", "bmp", "gif"}, files -> {
         if (!files.isEmpty()) {
            this.read(() -> HomePictures.open(files.get(0)), place);
         }
      })));
      if (now != null) {
         b.add(new Button("Crop again", WELL, CHOSEN, () -> this.crop(now, place)));
         b.add(new Button("Remove", WELL, RED, () -> {
            place.set.accept(null);
            this.grid.keep();
         }));
      }

      this.buttons(g, b);
      if (this.reading) {
         Ui.text(g, this.os.fonts.regular(17.0F), DIM, "Getting it ready\u2026", X, this.y + 30.0F);
         this.y += 36.0F;
      }
   }

   private void thumb(Graphics2D g, BufferedImage p, Shape box) {
      g.setColor(WELL);
      g.fill(box);
      if (p != null) {
         Shape old = g.getClip();
         g.clip(box);
         Rectangle2D r = box.getBounds2D();
         AffineTransform at = AffineTransform.getTranslateInstance(r.getX(), r.getY());
         at.scale(r.getWidth() / p.getWidth(), r.getHeight() / p.getHeight());
         g.drawImage(p, at, null);
         g.setClip(old);
      }
   }

   private interface Source {
      BufferedImage get() throws java.io.IOException;
   }

   /** Any thread: a picture is read, kept, and then the player chooses the part of it. */
   private void read(Source from, Place place) {
      this.reading = true;
      Thread.ofVirtual().start(() -> {
         BufferedImage p = null;
         String id = null;
         try {
            p = from.get();
            id = p == null || place.wallpaper ? null : HomePictures.add(p);
         } catch (java.io.IOException | RuntimeException | OutOfMemoryError e) {
            p = null;
         }

         String name = id;
         WallpaperCrop cut = p == null || !place.wallpaper ? null : new WallpaperCrop(p, this.grid.lock ? 0 : 1, what -> this.later.add(() -> {
            this.wall = null;
            this.grid.keep();
         }));
         this.later.add(() -> {
            this.reading = false;
            if (!this.open()) {
               return;
            }

            if (cut != null) {
               this.grid.wall.keep();
               this.wall = cut;
            } else if (name != null) {
               this.crop(new Pic(name, 0.5, 0.5, 1.0), place);
            } else {
               this.os.undo("That picture could not be read", null);
            }
         });
      });
   }

   private void crop(Pic from, Place place) {
      this.crop = new HomeCrop(from, place.w, place.h, place.r, part -> {
         this.crop = null;
         if (part != null) {
            place.set.accept(part);
            this.grid.keep();
         }
      });
   }

   private void setWall(int index) {
      this.grid.wall.keep();
      this.grid.wall.set(index);
      this.grid.keep();
   }

   private List<Path> photos = List.of();

   private void photosPage(Graphics2D g) {
      this.head(g, 82.0F, "Photos", "Back");
      this.begin(g, 160.0F);
      if (this.photos.isEmpty()) {
         Ui.center(g, this.os.fonts.regular(19.0F), DIM, "No photos yet. Take one with Camera.", PhoneOS.W * 0.5F, 420.0F);
      }

      float s = (WIDE - 16.0F) / 3.0F;
      for (int i = 0; i < this.photos.size(); i++) {
         Path p = this.photos.get(i);
         float x = X + i % 3 * (s + 8.0F);
         float ty = this.y + i / 3 * (s + 8.0F);
         if (ty > PhoneOS.H || ty + s < this.bodyTop) {
            continue;
         }

         this.thumb(g, HomePictures.small(p, 288, 288), Ui.round(x, ty, s, s, 14.0F));
         this.zone(x, ty, s, s, () -> {
            Place to = this.place;
            this.to(this.before);
            this.read(() -> HomePictures.open(p), to);
         });
      }

      this.y += (this.photos.size() + 2) / 3 * (s + 8.0F);
      this.end(g);
   }

   // ------------------------------------------------------------ what can be added

   private record Preset(String name, int w, int h, Widget look) {
   }

   private static Widget look(String type, int[] bg, int ink) {
      Widget d = new Widget();
      d.type = type;
      d.bg = bg;
      d.ink = ink;
      return d;
   }

   private static Widget photo(String img, double cx, Words text) {
      Widget d = look("photo", DARK_BACK.clone(), 0xFFFFFFFF);
      d.pic = img == null ? null : new Pic(img, cx, 0.5, 1.0);
      d.text = text;
      return d;
   }

   private static Words words(String s, String font, float size, float y) {
      Words t = new Words();
      t.s = s;
      t.font = font;
      t.size = size;
      t.y = y;
      return t;
   }

   private static Widget with(Widget d, Consumer<Widget> change) {
      change.accept(d);
      return d;
   }

   private static Widget big(String font, int rows) {
      return with(look("time", DARK_BACK.clone(), 0xFFFFFFFF), d -> {
         d.op = 0.0F;
         d.font = font;
         d.face = rows;
      });
   }

   /** The wallpaper is seen through it. */
   private static Widget clear(String type) {
      return with(look(type, DARK_BACK.clone(), 0xFFFFFFFF), d -> d.op = 0.35F);
   }

   /** What suits the lock screen comes first there. */
   private static final List<Preset> LOCKS = List.of(
      new Preset("Large time", 4, 2, big("", 0)),
      new Preset("Tall time", 4, 4, big("Heavy", 1)),
      new Preset("Classic time", 4, 2, big("Serif", 0)),
      new Preset("Game time", 4, 2, with(big("Pixel", 0), d -> d.game = true)),
      new Preset("Weather strip", 4, 1, clear("weather")),
      new Preset("Music strip", 4, 1, clear("music")),
      new Preset("Date strip", 4, 1, clear("calendar")),
      new Preset("Note strip", 4, 1, clear("notes"))
   );
   private static final List<Preset> PRESETS = List.of(
      new Preset("Picture", 2, 2, photo("s3", 0.5, null)),
      new Preset("Picture and text", 2, 2, with(photo("s0", 0.35, words("Hello", "Heavy", 42.0F, 0.76F)), d -> d.dim = 0.15F)),
      new Preset("Text", 2, 2, with(photo(null, 0.5, words("Have a\ngood day", "Heavy", 36.0F, 0.5F)), d -> d.bg = BACKS[2].clone())),
      new Preset("Clock", 2, 2, look("clock", WHITE_BACK, DARK_INK)),
      new Preset("Digital clock", 2, 2, with(look("clock", BACKS[5], 0xFFFFFFFF), d -> d.face = 1)),
      new Preset("Game time", 2, 2, with(look("clock", BACKS[8], 0xFFFFFFFF), d -> d.face = 2)),
      new Preset("Calendar", 2, 2, look("calendar", WHITE_BACK, DARK_INK)),
      new Preset("Weather", 2, 2, look("weather", null, 0xFFFFFFFF)),
      new Preset("Music", 2, 2, look("music", BACKS[6], 0xFFFFFFFF)),
      new Preset("Notes", 2, 2, look("notes", BACKS[3], DARK_INK)),
      new Preset("Coordinates", 2, 2, look("coords", BACKS[4], DARK_INK)),
      new Preset("Large picture", 4, 4, photo("s1", 0.6, null)),
      new Preset("Wide picture", 4, 2, photo("s2", 0.4, null)),
      new Preset("Wide calendar", 4, 2, look("calendar", DARK_BACK, 0xFFFFFFFF)),
      new Preset("Wide weather", 4, 2, look("weather", null, 0xFFFFFFFF)),
      new Preset("Wide music", 4, 2, look("music", BACKS[2], 0xFFFFFFFF)),
      new Preset("Text strip", 4, 1, with(photo(null, 0.5, words("Keep going", "Serif", 32.0F, 0.5F)), d -> d.op = 0.35F)),
      new Preset("Coordinate strip", 4, 1, with(look("coords", DARK_BACK, 0xFFFFFFFF), d -> d.op = 0.45F))
   );

   private void galleryPage(Graphics2D g) {
      List<Preset> presets = new ArrayList<>(this.grid.lock ? LOCKS : PRESETS);
      presets.addAll(this.grid.lock ? PRESETS : LOCKS);
      this.head(g, 82.0F, this.grid.lock ? "Add to Lock Screen" : "Add to Home Screen", "Close");
      this.begin(g, 160.0F);
      List<String> away = this.grid.away();
      if (!away.isEmpty()) {
         this.title(g, "Apps that are not on it");
         for (int i = 0; i < away.size(); i++) {
            String a = away.get(i);
            float x = X + 8.0F + i % 4 * 121.0F;
            float ty = this.y + i / 4 * 124.0F;
            this.grid.icon(g, a, x, ty, 84.0F);
            Font f = this.os.fonts.semibold(15.5F);
            Ui.center(g, f, CHOSEN, Ui.fit(g, f, this.grid.apps().get(a).name(), 116.0F), x + 42.0F, ty + 105.0F);
            this.zone(x, ty, 84.0F, 110.0F, () -> {
               this.grid.add(Item.app(a));
               this.close();
            });
         }

         this.y += (away.size() + 3) / 4 * 124.0F;
         this.title(g, "Widgets");
      }

      float w = (WIDE - 16.0F) * 0.5F;
      for (int i = 0; i < presets.size(); i++) {
         Preset p = presets.get(i);
         float x = X + i % 2 * (w + 16.0F);
         float ty = this.y + i / 2 * 250.0F;
         if (ty > PhoneOS.H || ty + 250.0F < this.bodyTop) {
            continue;
         }

         g.setColor(WELL);
         g.fill(Ui.round(x, ty, w, 234.0F, 22.0F));
         float ww = HomeWidgets.width(p.w);
         float wh = HomeWidgets.height(p.h);
         float k = Math.min(196.0F / ww, 180.0F / wh);
         AffineTransform old = g.getTransform();
         g.translate(x + (w - ww * k) * 0.5F, ty + 14.0F + (180.0F - wh * k) * 0.5F);
         g.scale(k, k);
         HomeWidgets.draw(g, this.os, p.look, p.w, p.h, 0.0F, 0.0F);
         g.setTransform(old);
         Ui.center(g, this.os.fonts.regular(16.0F), CHOSEN, p.name, x + w * 0.5F, ty + 219.0F);
         this.zone(x, ty, w, 234.0F, () -> {
            boolean room = this.grid.add(Item.widget(p.w, p.h, p.look).copy());
            this.close();
            if (room) {
               this.os.undo("Drag it anywhere, tap it to change it", null);
            }
         });
      }

      this.y += (presets.size() + 1) / 2 * 250.0F;
      this.end(g);
   }

   // ------------------------------------------------------------ a widget

   private static final float SHOW_Y = 154.0F;
   private static final float SHOW_H = 300.0F;
   private float showK;
   private float showX;
   private float showY;
   private boolean movingText;

   private void show(Graphics2D g, float h) {
      Shape box = Ui.round(X, SHOW_Y, WIDE, h, 26.0F);
      Shape old = g.getClip();
      g.clip(box);
      BufferedImage w = this.wall();
      if (w != null) {
         g.drawImage(w, (int)X, (int)SHOW_Y - 160, (int)WIDE, (int)(WIDE * PhoneOS.H / PhoneOS.W), null);
      }

      g.setClip(old);
   }

   private void widgetPage(Graphics2D g) {
      Item i = this.widget;
      Widget d = i.look;
      this.head(g, 76.0F, "Widget", "Done");
      this.show(g, SHOW_H);
      float w = HomeWidgets.width(i.w);
      float h = HomeWidgets.height(i.h);
      this.showK = Math.min(1.0F, Math.min(440.0F / w, 272.0F / h));
      this.showX = (PhoneOS.W - w * this.showK) * 0.5F;
      this.showY = SHOW_Y + (SHOW_H - h * this.showK) * 0.5F;
      AffineTransform old = g.getTransform();
      g.translate(this.showX, this.showY);
      g.scale(this.showK, this.showK);
      HomeWidgets.draw(g, this.os, d, i.w, i.h, 0.0F, 0.0F);
      if (d.text != null && this.tab == 2) {
         float[] b = HomeWidgets.box(g, this.os, d.text, w);
         g.setColor(new Color(255, 255, 255, 170));
         g.setStroke(new BasicStroke(2.0F, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 1.0F, new float[]{6.0F, 5.0F}, 0.0F));
         g.draw(Ui.round(b[0] - 5.0F, d.text.y * h - b[3] * 0.5F - 3.0F, b[2] + 10.0F, b[3] + 6.0F, 5.0F));
      }

      g.setTransform(old);
      this.y = SHOW_Y + SHOW_H + 14.0F;
      this.row(g, new String[]{"Size", "Picture", "Text", "Look"}, this.tab, this::turnTo);
      this.begin(g, SHOW_Y + SHOW_H + 76.0F);
      switch (this.tab) {
         case 0 -> {
            this.title(g, "Size");
            int now = 0;
            for (int k = 0; k < CELLS.length; k++) {
               now = CELLS[k][0] == i.w && CELLS[k][1] == i.h ? k : now;
            }

            this.row(g, SIZES, now, k -> this.grid.resize(i, CELLS[k][0], CELLS[k][1]));
            this.title(g, "This widget");
            this.buttons(g, List.of(new Button("Make a Copy", WELL, CHOSEN, () -> {
               boolean room = this.grid.add(i.copy());
               this.close();
               if (room) {
                  this.os.undo("Copied", this.grid::undo);
               }
            }), new Button("Remove", WELL, RED, () -> {
               this.grid.remove(i);
               this.close();
               this.os.undo("Widget removed", this.grid::undo);
            })));
         }
         case 1 -> {
            this.title(g, "Picture behind it");
            this.pictures(g, d.pic, d.pic == null ? null : d.pic.img, new Place(w, h, d.rad, p -> d.pic = p, false));
            if (d.pic != null) {
               this.slider(g, "Darken", Math.round(d.dim * 100.0F) + "%", d.dim / 0.7F, v -> d.dim = v * 0.7F);
            }
         }
         case 2 -> this.textPart(g, d);
         default -> this.lookPart(g, d);
      }

      this.end(g);
   }

   private void turnTo(int tab) {
      this.settle();
      this.grid.keep();
      this.tab = tab;
      this.scroll = 0.0F;
      this.mixing = null;
   }

   private void set(Runnable change) {
      change.run();
      this.grid.keep();
   }

   private void textPart(Graphics2D g, Widget d) {
      Words t = d.text;
      this.choice(g, "Text on it", t != null, () -> {
         this.settle();
         if (d.text == null) {
            d.text = words("Hello", "Heavy", 36.0F, 0.5F);
            boolean light = d.pic == null && d.bg != null && d.op > 0.5F && Color.RGBtoHSB(d.bg[0] >> 16 & 255, d.bg[0] >> 8 & 255, d.bg[0] & 255, null)[1] < 0.2F && (d.bg[0] & 255) > 180;
            d.text.color = light ? DARK_INK : 0xFFFFFFFF;
         } else {
            d.text = null;
         }

         this.grid.keep();
      });
      if (t == null) {
         return;
      }

      this.field(g, "text", t.s, "Write something", 160, s -> t.s = s);
      this.title(g, "Drag the text above to move it");
      this.row(g, fontNames(HomeWidgets.FONTS), HomeWidgets.FONTS.indexOf(t.font), k -> {
         t.font = HomeWidgets.FONTS.get(k);
         this.grid.keep();
      });
      this.slider(g, "Size", String.valueOf(Math.round(t.size)), (t.size - 14.0F) / 116.0F, v -> t.size = Math.round(14.0F + v * 116.0F));
      this.title(g, "Color");
      this.colors(g, "text color", inks(), new int[]{t.color}, false, c -> t.color = c[0]);
      this.title(g, "Lines");
      this.row(g, new String[]{"Left", "Middle", "Right"}, t.align, k -> {
         t.align = k;
         this.grid.keep();
      });
   }

   private static String[] fontNames(List<String> fonts) {
      return fonts.stream().map(f -> f.equals("Light") ? Lang.of("Light", "Light (font)") : f).toArray(String[]::new);
   }

   private static int[][] inks() {
      return Arrays.stream(INKS).mapToObj(c -> new int[]{c}).toArray(int[][]::new);
   }

   private void lookPart(Graphics2D g, Widget d) {
      if (d.type.equals("time")) {
         this.title(g, "Clock");
         this.row(g, new String[]{"One line", "Two lines"}, d.face, k -> this.set(() -> d.face = k));
         this.y += 10.0F;
         List<String> fonts = new ArrayList<>(HomeWidgets.FONTS);
         fonts.add(0, "Phone");
         this.row(g, fontNames(fonts), Math.max(0, fonts.indexOf(d.font)), k -> this.set(() -> d.font = k == 0 ? "" : fonts.get(k)));
         this.slider(g, "Size", Math.round(d.big * 100.0F) + "%", (d.big - 0.4F) / 1.2F, v -> d.big = 0.4F + v * 1.2F);
         this.row(g, new String[]{"Left", "Middle", "Right"}, d.align, k -> this.set(() -> d.align = k));
         this.y += 10.0F;
         this.row(g, new String[]{"Date above", "Date below", "No date"}, d.day, k -> this.set(() -> d.day = k));
         this.choice(g, "Time in the game", d.game, () -> this.set(() -> d.game = !d.game));
      }

      if (d.type.equals("clock")) {
         this.title(g, "Clock");
         this.row(g, new String[]{"Hands", "Digits", "Game time"}, d.face, k -> {
            d.face = k;
            this.grid.keep();
         });
      }

      this.title(g, "Background");
      this.colors(g, "back", BACKS, d.bg, d.type.equals("weather"), c -> d.bg = c);
      this.slider(g, "Background strength", Math.round(d.op * 100.0F) + "%", d.op, v -> d.op = v);
      this.slider(g, "Round corners", String.valueOf(Math.round(d.rad)), d.rad / 60.0F, v -> d.rad = v * 60.0F);
      if (!d.type.equals("photo")) {
         this.title(g, "Color of the writing");
         this.colors(g, "ink", inks(), new int[]{d.ink}, false, c -> d.ink = c[0]);
      }

      this.y += 8.0F;
      this.choice(g, "Name under it", d.label, () -> {
         this.settle();
         d.label = !d.label;
         if (d.name.isEmpty()) {
            d.name = d.type.equals("photo") ? "Widget" : d.type.equals("coords") ? "Coordinates" : d.type.equals("time") ? "Clock" : Character.toUpperCase(d.type.charAt(0)) + d.type.substring(1);
         }

         this.grid.keep();
      });
      if (d.label) {
         this.field(g, "label", d.name, "Name", 24, s -> d.name = s);
      }
   }

   // ------------------------------------------------------------ an app's icon

   private Icon mine(String app) {
      return this.grid.state().icons.computeIfAbsent(app, k -> new Icon());
   }

   private void iconPage(Graphics2D g) {
      String a = this.app;
      Map<String, Icon> all = this.grid.state().icons;
      Icon c = all.get(a);
      this.head(g, 76.0F, "Icon", "Done");
      this.show(g, 220.0F);
      this.grid.icon(g, a, PhoneOS.W * 0.5F - 56.0F, SHOW_Y + 34.0F, 112.0F);
      String name = this.grid.name(this.grid.state(), a);
      PhoneOS.shadowed(g, this.os.fonts.thaiBold(20.0F), name, PhoneOS.W * 0.5F, SHOW_Y + 180.0F);
      this.y = SHOW_Y + 234.0F;
      this.row(g, new String[]{"Name", "Picture", "Symbol"}, this.tab, this::turnTo);
      this.begin(g, SHOW_Y + 296.0F);
      if (this.tab == 0) {
         String usual = this.grid.apps().containsKey(a) ? this.grid.apps().get(a).name() : a;
         this.title(g, "Name");
         this.field(g, "name", c == null || c.name.isEmpty() ? usual : c.name, usual, 24, s -> this.mine(a).name = s.strip().equals(usual) ? "" : s.strip());
         this.y += 4.0F;
         this.choice(g, "Show the name", c == null || !c.hide, () -> {
            Icon own = this.mine(a);
            own.hide = !own.hide;
            this.grid.keep();
         });
         this.y += 10.0F;
         List<Button> b = new ArrayList<>();
         if (c != null) {
            b.add(new Button("Back to the original", WELL, CHOSEN, () -> {
               this.settle();
               all.remove(a);
               this.grid.keep();
            }));
         }

         b.add(new Button("Remove from Home", WELL, RED, () -> {
            this.close();
            this.grid.hide(a);
            this.os.undo("Find it again under +", this.grid::undo);
         }));
         this.buttons(g, b);
      } else if (this.tab == 1) {
         this.title(g, "Picture as the icon");
         Pic now = c == null ? null : c.pic;
         this.pictures(g, now, now == null ? null : now.img, new Place(84.0F, 84.0F, 20.0F, p -> {
            Icon own = this.mine(a);
            own.pic = p;
            own.sign = null;
         }, false));
      } else {
         this.title(g, "Symbol");
         float step = (WIDE - 58.0F) / 6.0F;
         for (int i = 0; i < HomeSigns.NAMES.size(); i++) {
            String s = HomeSigns.NAMES.get(i);
            float x = X + i % 7 * step;
            float ty = this.y + i / 7 * 68.0F;
            g.setColor(c != null && s.equals(c.sign) ? BLUE : WELL);
            g.fill(Ui.round(x, ty, 58.0F, 58.0F, 15.0F));
            HomeSigns.draw(g, s, x + 13.0F, ty + 13.0F, 32.0F, Color.WHITE);
            this.zone(x, ty, 58.0F, 58.0F, () -> {
               Icon own = this.mine(a);
               own.sign = s;
               own.pic = null;
               own.bg = own.bg == null ? BACKS[5].clone() : own.bg;
               this.grid.keep();
            });
         }

         this.y += (HomeSigns.NAMES.size() + 6) / 7 * 68.0F;
         if (c != null && c.sign != null) {
            this.title(g, "Background");
            this.colors(g, "icon back", BACKS, c.bg, false, v -> c.bg = v);
            this.title(g, "Color of the symbol");
            this.colors(g, "icon ink", inks(), new int[]{c.ink}, false, v -> c.ink = v[0]);
         }
      }

      this.end(g);
   }

   // ------------------------------------------------------------ themes

   private List<Theme> ready;
   private int readyFor;

   private List<Theme> ready() {
      List<String> ids = List.copyOf(this.grid.apps().keySet());
      if (this.ready == null || this.readyFor != ids.hashCode()) {
         this.readyFor = ids.hashCode();
         this.ready = this.grid.lock ? locks() : List.of(new Theme("Original", HomeGrid.usual(ids, List.of())), fairway(ids), midnight(ids), craft(ids));
      }

      return this.ready;
   }

   private static List<Theme> locks() {
      Widget big = big("Serif", 0);
      Widget rows = with(big("Heavy", 1), d -> {
         d.align = 0;
         d.day = 1;
      });
      Widget game = with(big("Pixel", 0), d -> {
         d.game = true;
         d.big = 0.85F;
      });
      Words hello = words("Have a good day", "Serif", 30.0F, 0.5F);
      State paper = start(Item.widget(4, 2, big), Item.widget(4, 1, with(photo(null, 0.5, hello), d -> d.op = 0.0F)).at(0.0F, 2.0F));
      State stack = start(Item.widget(4, 4, rows), Item.widget(4, 1, clear("music")).at(0.0F, 5.0F));
      stack.wall = 1L;
      State craft = start(Item.widget(4, 2, game), Item.widget(4, 1, with(clear("coords"), d -> d.rad = 8.0F)).at(0.0F, 2.0F), Item.widget(4, 1, with(clear("weather"), d -> d.rad = 8.0F)).at(0.0F, 5.0F));
      craft.wall = 2L;
      craft.left = "maps";
      List<Theme> all = List.of(new Theme("Original", HomeGrid.usualLock()), new Theme("Paper", paper), new Theme("Tall", stack), new Theme("Craft", craft));
      all.forEach(t -> HomeLayout.clean(HomeGrid.buttons(t.state)));
      return all;
   }

   /** Fills these places with the apps that are wanted there, or with others if they are not installed. */
   private static Theme theme(String name, List<String> ids, State s, List<String> dock, List<String> want, int[][] cells) {
      List<String> left = new ArrayList<>(ids);
      for (String a : dock) {
         if (left.remove(a)) {
            s.dock.add(a);
         }
      }

      List<Item> page = s.pages.get(0);
      for (int i = 0; i < cells.length; i++) {
         String a = left.contains(want.get(i)) ? want.get(i) : left.stream().filter(o -> !want.contains(o)).findFirst().orElse(left.isEmpty() ? null : left.get(0));
         if (a != null) {
            left.remove(a);
            page.add(Item.app(a).at(cells[i][0], cells[i][1]));
         }
      }

      if (!left.isEmpty()) {
         s.pages.add(new ArrayList<>());
         left.forEach(a -> HomeLayout.later(s, 1, Item.app(a)));
      }

      return new Theme(name, HomeLayout.clean(s).copy());
   }

   private static State start(Item... widgets) {
      State s = new State();
      s.pages.add(new ArrayList<>(List.of(widgets)));
      return s;
   }

   private static final List<String> USUAL_DOCK = List.of("store", "camera", "photos", "settings");

   private static Theme fairway(List<String> ids) {
      Words hello = words("Good morning", "Heavy", 44.0F, 0.8F);
      hello.x = 0.41F;
      Widget view = photo("s2", 0.3, hello);
      view.pic.z = 1.15;
      view.pic.cy = 0.45;
      State s = start(Item.widget(4, 2, view), Item.widget(2, 2, look("clock", WHITE_BACK, DARK_INK)).at(0.0F, 2.0F), Item.widget(4, 1, with(look("coords", DARK_BACK, 0xFFFFFFFF), d -> d.op = 0.45F)).at(0.0F, 5.0F));
      return theme("Fairway", ids, s, USUAL_DOCK, List.of("messages", "phone", "maps", "music"), new int[][]{{2, 2}, {3, 2}, {2, 3}, {3, 3}});
   }

   private static Theme midnight(List<String> ids) {
      State s = start(Item.widget(4, 2, with(look("clock", DARK_BACK, 0xFFFFFFFF), d -> {
         d.op = 0.0F;
         d.face = 1;
      })), Item.widget(2, 2, look("music", BACKS[6], 0xFFFFFFFF)).at(0.0F, 2.0F), Item.widget(2, 2, with(look("calendar", DARK_BACK, 0xFFFFFFFF), d -> d.op = 0.5F)).at(2.0F, 2.0F));
      s.pack = 2;
      s.wall = 1L;
      List<String> dock = new ArrayList<>(List.of("phone", ids.contains("browser") ? "browser" : "maps", ids.contains("music") ? "music" : "clock", "settings"));
      return theme("Midnight", ids, s, dock, List.of("messages", "contacts", "camera", "photos"), new int[][]{{0, 5}, {1, 5}, {2, 5}, {3, 5}});
   }

   private static Theme craft(List<String> ids) {
      Widget base = photo("s1", 0.5, words("HOME BASE", "Pixel", 46.0F, 0.24F));
      base.pic.cy = 0.4;
      base.pic.z = 1.1;
      State s = start(Item.widget(2, 2, look("coords", BACKS[4], DARK_INK)), Item.widget(4, 2, base).at(0.0F, 2.0F), Item.widget(2, 2, look("notes", BACKS[3], DARK_INK)).at(2.0F, 4.0F));
      s.pages.get(0).forEach(i -> i.look.rad = 8.0F);
      s.pack = 1;
      s.wall = 2L;
      return theme("Craft", ids, s, List.of("store", "photos", ids.contains("music") ? "music" : "calendar", "settings"), List.of("maps", "camera", "rush", "chess", "messages", "phone", "sports", "pool"),
         new int[][]{{2, 0}, {3, 0}, {2, 1}, {3, 1}, {0, 4}, {1, 4}, {0, 5}, {1, 5}});
   }

   private final Map<Integer, BufferedImage> small = new LinkedHashMap<>(16, 0.75F, true) {
      @Override
      protected boolean removeEldestEntry(Map.Entry<Integer, BufferedImage> eldest) {
         return this.size() > 24;
      }
   };

   private BufferedImage wall() {
      return this.grid.lock ? this.os.lockWall() : this.os.homeWall();
   }

   private BufferedImage wallOf(State s) {
      return s.wall < 0L && s.wall == this.grid.wall.now() ? this.wall() : HomePictures.small(HomeWall.name(s.wall), 256, 546);
   }

   private BufferedImage preview(Theme t, double scale) {
      BufferedImage wall = this.wallOf(t.state);
      int key = ((HomeLayout.write(t.state).hashCode() * 31 + HomePictures.made()) * 31 + AppIcons.looks()) * 31 + AppIcons.made() + this.os.fonts.revision() + (int)(System.currentTimeMillis() / 60000L);
      BufferedImage has = this.small.get(key);
      if (has == null) {
         int w = (int)Math.round(145.0 * scale);
         int h = (int)Math.round(309.0 * scale);
         has = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
         Graphics2D g = has.createGraphics();
         Ui.quality(g);
         g.scale(145.0 * scale / PhoneOS.W, 145.0 * scale / PhoneOS.W);
         this.grid.preview(g, t.state, wall);
         g.dispose();
         this.small.put(key, has);
      }

      return has;
   }

   private void themes(Graphics2D g, List<Theme> all, boolean own) {
      double scale = Math.abs(g.getTransform().getScaleX());
      float step = (WIDE - 145.0F) * 0.5F;
      for (int i = 0; i < all.size(); i++) {
         Theme t = all.get(i);
         float x = X + i % 3 * step;
         float ty = this.y + i / 3 * 352.0F;
         if (ty > PhoneOS.H || ty + 352.0F < this.bodyTop) {
            continue;
         }

         BufferedImage p = this.preview(t, scale);
         Shape old = g.getClip();
         g.clip(Ui.round(x, ty, 145.0F, 309.0F, 22.0F));
         AffineTransform at = AffineTransform.getTranslateInstance(x, ty);
         at.scale(145.0 / p.getWidth(), 309.0 / p.getHeight());
         g.drawImage(p, at, null);
         g.setClip(old);
         Font f = this.os.fonts.regular(16.0F);
         Ui.center(g, f, CHOSEN, Ui.fit(g, f, t.name, 140.0F), x + 72.5F, ty + 332.0F);
         this.zone(x, ty, 145.0F, 340.0F, () -> {
            this.close();
            this.grid.wear(t.state);
         });
         if (own) {
            HomeGrid.badge(g, x + 6.0F, ty + 6.0F);
            this.zone(x - 16.0F, ty - 16.0F, 44.0F, 44.0F, () -> {
               List<Theme> themes = this.grid.themes();
               int k = themes.indexOf(t);
               themes.remove(t);
               this.grid.save();
               this.os.undo(Lang.f("{} deleted", t.name), () -> {
                  themes.add(Math.max(0, Math.min(k, themes.size())), t);
                  this.grid.save();
               });
            });
         }
      }

      this.y += (all.size() + 2) / 3 * 352.0F;
   }

   private void stylePage(Graphics2D g) {
      this.head(g, 82.0F, "Style and themes", "Done");
      this.begin(g, 160.0F);
      this.title(g, "Ready-made");
      this.themes(g, this.ready(), false);
      this.title(g, "Yours");
      this.themes(g, this.grid.themes(), true);
      if (this.grid.themes().size() < 30) {
         this.buttons(g, List.of(new Button("Save this one", BLUE, Color.WHITE, this.grid::rememberTheme)));
      }

      if (!this.grid.lock) {
         this.title(g, "Icons");
         this.row(g, Arrays.stream(AppIcons.Pack.values()).map(p -> p.label).toArray(String[]::new), AppIcons.pack().ordinal(), k -> {
            HomeGrid.pack(k);
            this.grid.keep();
         });
      }

      this.title(g, "Wallpaper");
      long wall = this.grid.wall.now();
      this.pictures(g, null, wall < 0L ? null : HomeWall.name(wall), new Place(PhoneOS.W, PhoneOS.H, 0.0F, p -> {
      }, true));
      if (!this.grid.lock) {
         this.title(g, "Lock Screen");
         this.buttons(g, List.of(new Button("Change the Lock Screen", WELL, CHOSEN, this.os::arrangeLock)));
      }

      this.end(g);
   }

   // ------------------------------------------------------------ a button of the lock screen

   private boolean leftButton;

   void button(boolean left) {
      this.leftButton = left;
      this.to(Page.BUTTON);
   }

   private void buttonPage(Graphics2D g) {
      State s = this.grid.state();
      String now = this.leftButton ? s.left : s.right;
      this.head(g, 260.0F, this.leftButton ? "Left button" : "Right button", "Done");
      this.begin(g, 340.0F);
      List<String> all = new ArrayList<>(List.of("torch", "none"));
      all.addAll(this.os.appIds());
      Font f = this.os.fonts.semibold(15.5F);
      for (int i = 0; i < all.size(); i++) {
         String id = all.get(i);
         float x = X + 18.0F + i % 4 * 121.0F;
         float ty = this.y + 12.0F + i / 4 * 118.0F;
         if (id.equals(now)) {
            g.setColor(BLUE);
            g.fill(Ui.round(x - 9.0F, ty - 9.0F, 82.0F, 82.0F, 22.0F));
         }

         if (i < 2) {
            g.setColor(WELL);
            g.fill(new Ellipse2D.Float(x, ty, 64.0F, 64.0F));
            if (i == 0) {
               PhoneOS.torch(g, x + 32.0F, ty + 32.0F, Color.WHITE);
            }
         } else {
            this.os.icon(g, id, x, ty, 64.0F);
         }

         Ui.center(g, f, CHOSEN, i == 0 ? "Flashlight" : i == 1 ? "Nothing" : Ui.fit(g, f, this.os.appName(id), 112.0F), x + 32.0F, ty + 94.0F);
         this.zone(x - 16.0F, ty - 8.0F, 96.0F, 108.0F, () -> {
            if (this.leftButton) {
               s.left = id;
            } else {
               s.right = id;
            }

            this.close();
         });
      }

      this.y += (all.size() + 3) / 4 * 118.0F;
      this.end(g);
   }

   // ------------------------------------------------------------ drawing and fingers

   void draw(Graphics2D g) {
      if (!this.open()) {
         return;
      }

      if (this.wall != null) {
         this.wall.render(g, this.os);
         return;
      }

      if (this.crop != null) {
         this.crop.draw(g, this.os);
         return;
      }

      if (this.page == Page.WIDGET && this.grid.state().pages.stream().noneMatch(p -> p.contains(this.widget))) {
         // Undo made it another one, or none.
         this.close();
         return;
      }

      this.zones.clear();
      this.inBody = false;
      AffineTransform at = g.getTransform();
      switch (this.page) {
         case GALLERY -> this.galleryPage(g);
         case WIDGET -> this.widgetPage(g);
         case ICON -> this.iconPage(g);
         case PHOTOS -> this.photosPage(g);
         case BUTTON -> this.buttonPage(g);
         default -> this.stylePage(g);
      }

      g.setTransform(at);
   }

   private boolean down;
   private boolean moved;
   private float pressX;
   private float pressY;
   private float lastX;
   private float lastY;
   private Zone sliding;

   private Zone zoneAt(float x, float y) {
      for (int i = this.zones.size() - 1; i >= 0; i--) {
         Zone z = this.zones.get(i);
         if (x >= z.x && x <= z.x + z.w && y >= z.y && y <= z.y + z.h && (!z.body || y >= this.bodyTop)) {
            return z;
         }
      }

      return null;
   }

   void press(float x, float y) {
      if (this.wall != null) {
         this.wall.press(x, y);
         return;
      } else if (this.crop != null) {
         this.crop.press(x, y);
         return;
      }

      this.down = true;
      this.moved = false;
      this.pressX = this.lastX = x;
      this.pressY = this.lastY = y;
      Zone z = this.zoneAt(x, y);
      this.sliding = z != null && z.slide != null ? z : null;
      if (this.sliding != null) {
         this.sliding.slide.accept(x);
      }

      this.movingText = this.page == Page.WIDGET && this.tab == 2 && this.widget.look.text != null && y > SHOW_Y && y < SHOW_Y + SHOW_H;
   }

   void drag(float x, float y) {
      if (this.wall != null) {
         this.wall.drag(x, y);
         return;
      } else if (this.crop != null) {
         this.crop.drag(x, y);
         return;
      } else if (!this.down) {
         return;
      }

      if (this.sliding != null) {
         this.sliding.slide.accept(x);
      } else if (this.movingText) {
         Words t = this.widget.look.text;
         t.x = pull(t.x + (x - this.lastX) / this.showK / HomeWidgets.width(this.widget.w));
         t.y = pull(t.y + (y - this.lastY) / this.showK / HomeWidgets.height(this.widget.h));
         this.moved = true;
         this.revision++;
      } else {
         this.moved |= Math.hypot(x - this.pressX, y - this.pressY) > 10.0;
         if (this.moved && this.pressY >= this.bodyTop) {
            this.scroll = Math.max(0.0F, this.scroll - (y - this.lastY));
         }
      }

      this.lastX = x;
      this.lastY = y;
   }

   private static float pull(float v) {
      return Math.max(0.0F, Math.min(1.0F, v));
   }

   void release(float x, float y) {
      if (this.wall != null) {
         this.wall.release();
         return;
      } else if (this.crop != null) {
         this.crop.release();
         return;
      } else if (!this.down) {
         return;
      }

      this.down = false;
      if (this.sliding != null || this.movingText) {
         if (this.movingText && this.moved) {
            // Nearly in the middle is in the middle.
            Words t = this.widget.look.text;
            t.x = Math.abs(t.x - 0.5F) < 0.025F ? 0.5F : t.x;
            t.y = Math.abs(t.y - 0.5F) < 0.025F ? 0.5F : t.y;
         }

         this.sliding = null;
         this.movingText = false;
         this.grid.keep();
         return;
      }

      if (!this.moved) {
         Zone z = this.zoneAt(this.pressX, this.pressY);
         if (this.field != null) {
            this.field = null;
            this.grid.keep();
         }

         if (z != null && z.tap != null) {
            z.tap.run();
         }

         this.revision++;
      }
   }

   void scroll(float x, float y, double amount) {
      if (this.wall != null) {
         this.wall.scroll(x, y, amount);
      } else if (this.crop != null) {
         this.crop.scroll(x, y, amount);
      } else {
         this.scroll = Math.max(0.0F, Math.min(Math.max(0.0F, this.tall - (PhoneOS.H - this.bodyTop)), this.scroll - (float)amount * 70.0F));
         this.revision++;
      }
   }
}
