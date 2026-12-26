package dev.ossphone.os.apps;

import dev.ossphone.os.Lang;
import dev.ossphone.os.Keys;

import dev.ossphone.os.Hits;
import dev.ossphone.os.Icons;
import dev.ossphone.os.icons.AppIcons;
import dev.ossphone.os.PhoneApp;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Get and remove the optional apps. */
public final class AppStoreApp implements PhoneApp {
   private static final Lang.Dates TODAY = new Lang.Dates("EEEE d MMMM");
   private static final String[] TABS = {"Today", "Games", "Apps", "Search"};
   private static final Icons.Glyph[] TAB_ICONS = {Icons.TODAY, Icons.ROCKET, Icons.LAYERS, Icons.MAGNIFIER};
   private static final Map<String, String[]> INFO = Map.ofEntries(
      Map.entry("tiktok", new String[]{"Short videos, made for you", "Entertainment"}),
      Map.entry("metube", new String[]{"Search and watch videos", "Entertainment"}),
      Map.entry("browser", new String[]{"The web, right in your hand", "Utilities"}),
      Map.entry("music", new String[]{"Your songs, and a remote", "Music"}),
      Map.entry("weather", new String[]{"The sky above your world", "Weather"}),
      Map.entry("air", new String[]{"Friends within 100 blocks", "Social"}),
      Map.entry("sports", new String[]{"Bowling, archery, golf, tennis", "Games"}),
      Map.entry("rush", new String[]{"Run the rails as yourself", "Games"}),
      Map.entry("pool", new String[]{"Pool, snooker and billiards", "Games"}),
      Map.entry("chess", new String[]{"Your move, or a friend's", "Games"}),
      Map.entry("maps", new String[]{"Remembers where you go", "Navigation"}),
      Map.entry("notes", new String[]{"Write it down, keep it safe", "Productivity"}),
      Map.entry("translate", new String[]{"39 languages, on your computer", "Utilities"}),
      Map.entry("calculator", new String[]{"Quick sums, done right", "Utilities"})
   );
   /** Where the tab bar starts. */
   private static final float LIST_END = 958.0F;
   private static final float ROW = 100.0F;
   private static final long INSTALL_NANOS = 1_400_000_000L;
   private final Hits hits = new Hits();
   private final Map<String, Long> installing = new HashMap<>();
   private int tab = 0;
   private String query = "";
   private float scroll;
   private float scrollMax;
   private float dragY;

   @Override
   public void render(Graphics2D g, float mx, float my, PhoneOS os) {
      this.hits.clear();
      this.scrollMax = 0.0F;
      this.finishInstalls(os);
      g.setColor(Ui.PAGE);
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      switch (this.tab) {
         case 1 -> this.apps(g, os, "Games", os.optionalApps().stream().filter(AppStoreApp::game).toList(), 186.0F);
         case 2 -> this.apps(g, os, "Apps", os.optionalApps().stream().filter(e -> !game(e)).toList(), 186.0F);
         case 3 -> this.search(g, os);
         default -> this.today(g, os);
      }

      Ui.tabBar(g, os, TABS, TAB_ICONS, this.tab, Ui.BLUE, false);

      for (int i = 0; i < TABS.length; i++) {
         int index = i;
         this.hits.add((float)PhoneOS.W / TABS.length * i, LIST_END, (float)PhoneOS.W / TABS.length, 82.0F, () -> {
            this.tab = index;
            this.scroll = 0.0F;
         });
      }
   }

   @Override
   public void background(PhoneOS os) {
      this.finishInstalls(os);
   }

   private void finishInstalls(PhoneOS os) {
      long now = System.nanoTime();
      this.installing.entrySet().removeIf(e -> {
         if (now - e.getValue() >= INSTALL_NANOS) {
            os.setInstalled(e.getKey(), true);
            os.optionalApps().stream().filter(a -> a.id.equals(e.getKey())).findFirst()
               .ifPresent(a -> os.notify(a.id, a.name(), "Installed. Tap to open."));
            return true;
         } else {
            return false;
         }
      });
   }

   private void avatar(Graphics2D g, PhoneOS os, float y) {
      g.setPaint(new GradientPaint(0.0F, y - 40.0F, new Color(170, 174, 184), 0.0F, y, new Color(120, 124, 134)));
      g.fill(new Ellipse2D.Float(PhoneOS.W - Ui.MARGIN - 46.0F, y - 40.0F, 46.0F, 46.0F));
   }

   private void today(Graphics2D g, PhoneOS os) {
      String date = TODAY.format(LocalDate.now()).toUpperCase(Lang.locale());
      Ui.text(g, os.fonts.semibold(16.0F), Ui.SECONDARY, date, Ui.MARGIN, 118.0F);
      Ui.largeTitle(g, os, "Today", 164.0F, Ui.LABEL);
      this.avatar(g, os, 164.0F);
      // App of the day.
      float x = Ui.MARGIN;
      float y = 190.0F;
      float w = PhoneOS.W - Ui.MARGIN * 2.0F;
      Shape card = Ui.round(x, y, w, 470.0F, 22.0F);
      g.setColor(new Color(0, 0, 0, 25));
      g.fill(Ui.round(x, y + 6.0F, w, 470.0F, 22.0F));
      g.setPaint(new GradientPaint(x, y, new Color(255, 70, 110), x + w, y + 470.0F, new Color(30, 200, 220)));
      g.fill(card);
      Shape old = g.getClip();
      g.clip(card);
      g.setColor(new Color(255, 255, 255, 40));
      g.fill(new Ellipse2D.Float(x + w - 260.0F, y + 40.0F, 360.0F, 360.0F));
      g.setColor(new Color(0, 0, 0, 30));
      g.fill(new Ellipse2D.Float(x - 140.0F, y + 260.0F, 320.0F, 320.0F));
      // Bottom strip of the card with the app, inside the card's rounded corners.
      g.setColor(new Color(0, 0, 0, 70));
      g.fill(new java.awt.geom.Rectangle2D.Float(x, y + 370.0F, w, 100.0F));
      g.setClip(old);
      Ui.text(g, os.fonts.semibold(16.0F), new Color(255, 255, 255, 210), "APP OF THE DAY", x + 22.0F, y + 40.0F);
      Ui.text(g, os.fonts.bold(36.0F), Color.WHITE, "Your feed,", x + 22.0F, y + 86.0F);
      Ui.text(g, os.fonts.bold(36.0F), Color.WHITE, "in your hand", x + 22.0F, y + 128.0F);
      PhoneOS.AppEntry tiktok = os.optionalApps().stream().filter(e -> e.id.equals("tiktok")).findFirst().orElse(null);
      if (tiktok != null) {
         this.appIcon(g, tiktok, x + 18.0F, y + 386.0F, 66.0F);
         Ui.text(g, os.fonts.semibold(20.0F), Color.WHITE, tiktok.name(), x + 100.0F, y + 414.0F);
         Ui.text(g, os.fonts.regular(16.0F), new Color(255, 255, 255, 190), INFO.get("tiktok")[0], x + 100.0F, y + 438.0F);
         this.button(g, os, tiktok, x + w - 96.0F, y + 402.0F, true, true);
      }

      Ui.text(g, os.fonts.semibold(16.0F), Ui.SECONDARY, "ALSO ON YOUR PHONE", Ui.MARGIN, 712.0F);
      List<PhoneOS.AppEntry> rest = os.optionalApps().stream().filter(e -> !e.id.equals("tiktok")).limit(2).toList();
      this.list(g, os, rest, 730.0F);
   }

   private static boolean game(PhoneOS.AppEntry e) {
      return e.id.equals("rush") || e.id.equals("pool") || e.id.equals("chess") || e.id.equals("sports");
   }

   private void apps(Graphics2D g, PhoneOS os, String title, List<PhoneOS.AppEntry> apps, float top) {
      Ui.largeTitle(g, os, title, 164.0F, Ui.LABEL);
      this.avatar(g, os, 164.0F);
      this.list(g, os, apps, top);
   }

   private void search(Graphics2D g, PhoneOS os) {
      Ui.largeTitle(g, os, "Search", 164.0F, Ui.LABEL);
      this.avatar(g, os, 164.0F);
      Ui.search(g, os, Ui.MARGIN, 184.0F, PhoneOS.W - Ui.MARGIN * 2.0F, this.query.isEmpty() ? "Apps and more" : this.query, false, true);
      if (!this.query.isEmpty() && System.currentTimeMillis() / 530L % 2L == 0L) {
         g.setColor(Ui.BLUE);
         g.fillRect((int)(Ui.MARGIN + 46.0F + Ui.width(g, os.fonts.regular(22.0F), this.query)), 196, 2, 24);
      }

      String q = this.query.toLowerCase(Locale.ROOT);
      List<PhoneOS.AppEntry> found = os.optionalApps().stream().filter(e -> Lang.search(e.name()).contains(q) || INFO.getOrDefault(e.id, new String[]{"", ""})[1].toLowerCase(Locale.ROOT).contains(q)).toList();
      if (found.isEmpty()) {
         Ui.center(g, os.fonts.regular(20.0F), Ui.SECONDARY, "No results", PhoneOS.W * 0.5F, 320.0F);
      } else {
         this.list(g, os, found, 250.0F);
      }
   }

   private void list(Graphics2D g, PhoneOS os, List<PhoneOS.AppEntry> apps, float top) {
      this.scrollMax = Math.max(0.0F, apps.size() * ROW - (LIST_END - top));
      this.scroll = Math.max(0.0F, Math.min(this.scroll, this.scrollMax));
      float y = top - this.scroll;
      Shape clip = g.getClip();
      g.clipRect(0, (int)top, PhoneOS.W, (int)(LIST_END - top));

      for (int i = 0; i < apps.size(); i++, y += ROW) {
         // What is mostly out of view can not be tapped.
         boolean inView = y + 50.0F > top && y + 50.0F < LIST_END;
         if (y + ROW <= top || y >= LIST_END) {
            continue;
         }

         PhoneOS.AppEntry e = apps.get(i);
         String[] info = INFO.getOrDefault(e.id, new String[]{"", ""});
         this.appIcon(g, e, Ui.MARGIN, y + 14.0F, 72.0F);
         Ui.text(g, os.fonts.semibold(20.0F), Ui.LABEL, e.name(), Ui.MARGIN + 88.0F, y + 46.0F);
         Ui.text(g, os.fonts.regular(16.0F), Ui.SECONDARY, Ui.fit(g, os.fonts.regular(16.0F), info[0], 230.0F), Ui.MARGIN + 88.0F, y + 70.0F);
         this.button(g, os, e, PhoneOS.W - Ui.MARGIN - 84.0F, y + 32.0F, false, inView);
         if (os.installed(e.id)) {
            Icons.TRASH.draw(g, PhoneOS.W - Ui.MARGIN - 112.0F, y + 50.0F, 22.0F, Ui.GRAY);
            if (inView) {
               this.hits.add(PhoneOS.W - Ui.MARGIN - 132.0F, y + 28.0F, 40.0F, 44.0F, () -> os.setInstalled(e.id, false));
            }
         }

         if (i < apps.size() - 1) {
            g.setColor(Ui.SEPARATOR);
            g.fillRect((int)(Ui.MARGIN + 88.0F), (int)(y + 99.0F), (int)(PhoneOS.W - Ui.MARGIN * 2.0F - 88.0F), 1);
         }
      }

      g.setClip(clip);
   }

   private void appIcon(Graphics2D g, PhoneOS.AppEntry e, float x, float y, float size) {
      AppIcons.draw(g, e.id, x, y, size);
      g.setColor(new Color(0, 0, 0, 22));
      g.setStroke(new BasicStroke(1.0F));
      g.draw(AppIcons.shape(x, y, size));
   }

   /** "Get", a progress ring while it installs, or "Open". */
   private void button(Graphics2D g, PhoneOS os, PhoneOS.AppEntry e, float x, float y, boolean onDark, boolean tappable) {
      Long started = this.installing.get(e.id);
      if (started != null) {
         float t = Math.min(1.0F, (System.nanoTime() - started) / (float)INSTALL_NANOS);
         float cx = x + 42.0F;
         float cy = y + 18.0F;
         g.setStroke(new BasicStroke(3.0F));
         g.setColor(onDark ? new Color(255, 255, 255, 80) : Ui.FILL);
         g.draw(new Ellipse2D.Float(cx - 15.0F, cy - 15.0F, 30.0F, 30.0F));
         g.setColor(onDark ? Color.WHITE : Ui.BLUE);
         g.draw(new Arc2D.Float(cx - 15.0F, cy - 15.0F, 30.0F, 30.0F, 90.0F, -360.0F * t, Arc2D.OPEN));
         g.fill(Ui.round(cx - 5.0F, cy - 5.0F, 10.0F, 10.0F, 2.0F));
      } else {
         boolean have = os.installed(e.id);
         g.setColor(onDark ? new Color(255, 255, 255, 60) : Ui.FILL);
         g.fill(Ui.round(x, y, 84.0F, 36.0F, 18.0F));
         Ui.center(g, os.fonts.bold(18.0F), onDark ? Color.WHITE : Ui.BLUE, have ? "OPEN" : "GET", x + 42.0F, y + 25.0F);
         if (tappable) {
            this.hits.add(x, y, 84.0F, 36.0F, () -> {
               if (os.installed(e.id)) {
                  os.openApp(e.id);
               } else {
                  this.installing.put(e.id, System.nanoTime());
               }
            });
         }
      }
   }

   @Override
   public boolean press(float x, float y, PhoneOS os) {
      this.dragY = y;
      return !this.hits.press(x, y);
   }

   @Override
   public void drag(float x, float y, PhoneOS os) {
      this.moveList(this.dragY - y);
      this.dragY = y;
   }

   @Override
   public void scroll(float x, float y, double amount, PhoneOS os) {
      this.moveList((float)(-amount * 60.0));
   }

   private void moveList(float by) {
      this.scroll = Math.max(0.0F, Math.min(this.scroll + by, this.scrollMax));
      this.hits.bump();
   }

   @Override
   public boolean typed(String text, PhoneOS os) {
      if (this.tab == 3) {
         this.query = this.query + text;
         this.hits.bump();
         return true;
      } else {
         return false;
      }
   }

   @Override
   public boolean key(int key, PhoneOS os) {
      if (this.tab == 3 && key == Keys.BACKSPACE && !this.query.isEmpty()) {
         this.query = this.query.substring(0, this.query.length() - 1);
         this.hits.bump();
         return true;
      } else {
         return false;
      }
   }

   @Override
   public boolean wantsText() {
      return this.tab == 3;
   }

   @Override
   public int stateHash() {
      int h = this.hits.revision() * 31 + this.tab + this.query.hashCode();
      return this.installing.isEmpty() && this.tab != 3 ? h : h * 31 + (int)(System.nanoTime() / 30_000_000L);
   }
}
