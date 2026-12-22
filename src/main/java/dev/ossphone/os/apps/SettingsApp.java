package dev.ossphone.os.apps;

import dev.ossphone.OssConfig;
import dev.ossphone.os.Device;
import dev.ossphone.os.Hits;
import dev.ossphone.os.Icons;
import dev.ossphone.os.icons.AppIcons;
import dev.ossphone.os.PhoneApp;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import dev.ossphone.os.Wallpapers;
import dev.ossphone.tiktok.TikTokApp;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;

/** Grouped settings list: phone color, hand, wallpaper, video quality, about. */
public final class SettingsApp implements PhoneApp {
   private static final String[] QUALITY = {"Low", "Medium", "High"};
   private static final Color PAGE_BG = Ui.GROUPED_BG;
   private final Hits hits = new Hits();
   private final BufferedImage[] thumbs = new BufferedImage[Wallpapers.NAMES.length];
   private final HoldPage holdPage = new HoldPage(this.hits);
   private final SoundsPage soundsPage = new SoundsPage(this.hits);
   private String page = "main";

   private static OssConfig cfg() {
      return OssConfig.get();
   }

   private static int safe(java.util.function.IntSupplier s, int fallback) {
      try {
         return s.getAsInt();
      } catch (RuntimeException | LinkageError var3) {
         return fallback;
      }
   }

   @Override
   public void render(Graphics2D g, float mx, float my, PhoneOS os) {
      this.hits.clear();
      WallpaperCrop crop = this.crop;
      if (crop != null) {
         crop.render(g, os);
         return;
      }

      g.setColor(PAGE_BG);
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      switch (this.page) {
         case "color" -> this.colorPage(g, os);
         case "hand" -> this.handPage(g, os);
         case "position" -> {
            this.header(g, os, "Phone Position");
            this.holdPage.render(g, os);
         }
         case "wallpaper" -> this.wallpaperPage(g, os);
         case "quality" -> this.videoPage(g, os);
         case "icons" -> this.iconsPage(g, os);
         case "font" -> this.fontPage(g, os);
         case "alerts" -> this.alertsPage(g, os);
         case "sounds" -> {
            Ui.back(g, os, this.soundsPage.backTo(), Ui.BLUE);
            Ui.center(g, os.fonts.semibold(22.0F), Ui.LABEL, this.soundsPage.title(), PhoneOS.W * 0.5F, 102.0F);
            this.hits.add(0.0F, 66.0F, 200.0F, 58.0F, () -> this.back(os));
            this.soundsPage.render(g, os);
         }
         case "about" -> this.aboutPage(g, os);
         default -> this.mainPage(g, os, mx, my);
      }
   }

   private void mainPage(Graphics2D g, PhoneOS os, float mx, float my) {
      Ui.largeTitle(g, os, "Settings", 150.0F, Ui.LABEL);
      Ui.search(g, os, Ui.INSET, 172.0F, PhoneOS.W - Ui.INSET * 2.0F, "Search", false, true);
      // Account card.
      Device.World w = Device.get().world();
      Ui.card(g, 240.0F, 100.0F, Color.WHITE);
      g.setPaint(new GradientPaint(0.0F, 254.0F, new Color(170, 174, 184), 0.0F, 326.0F, new Color(120, 124, 134)));
      g.fill(new Ellipse2D.Float(Ui.INSET + 16.0F, 254.0F, 72.0F, 72.0F));
      String initial = w.player().isEmpty() ? "?" : w.player().substring(0, 1).toUpperCase();
      Ui.center(g, os.fonts.semibold(32.0F), Color.WHITE, initial, Ui.INSET + 52.0F, 302.0F);
      Ui.text(g, os.fonts.semibold(24.0F), Ui.LABEL, w.player(), Ui.INSET + 104.0F, 284.0F);
      Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, "Minecraft Account", Ui.INSET + 104.0F, 310.0F);
      Icons.CHEVRON_RIGHT.draw(g, PhoneOS.W - Ui.INSET - 22.0F, 290.0F, 20.0F, Ui.TERTIARY);

      float y = 364.0F;
      Ui.card(g, y, Ui.ROW * 6.0F, Color.WHITE);
      String color = OssConfig.COLOR_NAMES[safe(() -> cfg().color(), 0)];
      String hand = new String[]{"Off Hand", "Right", "Left"}[safe(() -> cfg().hand(), 0)];
      String wall = cfg().customWallpaper(false) ? "Photo" : Wallpapers.NAMES[cfg().wallpaper()];
      this.navRow(g, os, y, Ui.ORANGE, Icons.PALETTE, "Phone Color", color, "color", true);
      this.navRow(g, os, y + Ui.ROW, Ui.BLUE, Icons.HAND, "Hold Phone In", hand, "hand", true);
      this.navRow(g, os, y + Ui.ROW * 2.0F, Ui.RED, Icons.FLIP, "Phone Position", HoldPage.summary(), "position", true);
      this.navRow(g, os, y + Ui.ROW * 3.0F, Ui.TEAL, Icons.WALLPAPER, "Wallpaper", wall, "wallpaper", true);
      this.navRow(g, os, y + Ui.ROW * 4.0F, Ui.INDIGO, Icons.GRID, "App Icons", AppIcons.pack().label, "icons", true);
      this.navRow(g, os, y + Ui.ROW * 5.0F, Ui.GREEN, Icons.LETTERS, "Font", FONT[safe(() -> cfg().font(), 0)], "font", false);
      y += Ui.ROW * 6.0F + 36.0F;
      Ui.card(g, y, Ui.ROW * 4.0F, Color.WHITE);
      this.navRow(g, os, y, Ui.PINK, Icons.VIDEO, "Video Quality", null, "quality", true);
      float by = y + Ui.ROW;
      Ui.row(g, os, by, Ui.TEAL, Icons.PERSON, "Blur Selfie Background", null, false, true, false);
      Ui.toggle(g, PhoneOS.W - Ui.INSET - 84.0F, by + (Ui.ROW - 40.0F) * 0.5F, cfg().blurBackground());
      this.hits.add(Ui.INSET, by, PhoneOS.W - Ui.INSET * 2.0F, Ui.ROW, () -> cfg().setBlurBackground(!cfg().blurBackground()));
      this.navRow(g, os, y + Ui.ROW * 2.0F, Ui.RED, Icons.ALARM, "Notifications", ALERTS[cfg().alerts()], "alerts", true);
      this.navRow(g, os, y + Ui.ROW * 3.0F, Ui.PINK, Icons.SPEAKER, "Sounds & Mic", SoundsPage.summary(), "sounds", false);
      y += Ui.ROW * 4.0F + 36.0F;
      Ui.card(g, y, Ui.ROW, Color.WHITE);
      this.navRow(g, os, y, Ui.GRAY, Icons.INFO, "About", null, "about", false);
   }

   private void navRow(Graphics2D g, PhoneOS os, float y, Color icon, Icons.Glyph glyph, String title, String value, String target, boolean separator) {
      Ui.row(g, os, y, icon, glyph, title, value, true, separator, false);
      this.hits.add(Ui.INSET, y, PhoneOS.W - Ui.INSET * 2.0F, Ui.ROW, () -> {
         this.soundsPage.open();
         this.page = target;
      });
   }

   private void header(Graphics2D g, PhoneOS os, String title) {
      Ui.back(g, os, "Settings", Ui.BLUE);
      Ui.center(g, os.fonts.semibold(22.0F), Ui.LABEL, title, PhoneOS.W * 0.5F, 102.0F);
      this.hits.add(0.0F, 66.0F, 200.0F, 58.0F, () -> {
         Device.get().askCallKey(null);
         this.page = "main";
      });
   }

   private void colorPage(Graphics2D g, PhoneOS os) {
      this.header(g, os, "Phone Color");
      int selected = safe(() -> cfg().color(), 0);
      // Back of the phone, as a preview.
      float pw = 170.0F;
      float ph = 350.0F;
      float px = (PhoneOS.W - pw) * 0.5F;
      float py = 160.0F;
      Color back = new Color(OssConfig.swatch(selected));
      g.setColor(new Color(0, 0, 0, 30));
      g.fill(Ui.round(px + 4.0F, py + 6.0F, pw, ph, 30.0F));
      g.setPaint(new GradientPaint(px, py, back.brighter(), px + pw, py + ph, back.darker()));
      g.fill(Ui.round(px, py, pw, ph, 30.0F));
      g.setColor(back.darker());
      g.fill(Ui.round(px + 12.0F, py + 12.0F, 74.0F, 74.0F, 20.0F));
      g.setColor(new Color(24, 24, 28));
      g.fill(new Ellipse2D.Float(px + 18.0F, py + 18.0F, 30.0F, 30.0F));
      g.fill(new Ellipse2D.Float(px + 50.0F, py + 50.0F, 30.0F, 30.0F));
      g.setColor(new Color(60, 70, 110));
      g.fill(new Ellipse2D.Float(px + 27.0F, py + 27.0F, 12.0F, 12.0F));
      g.fill(new Ellipse2D.Float(px + 59.0F, py + 59.0F, 12.0F, 12.0F));
      Ui.center(g, os.fonts.semibold(24.0F), Ui.LABEL, OssConfig.COLOR_NAMES[selected], PhoneOS.W * 0.5F, 560.0F);
      Ui.card(g, 600.0F, 110.0F, Color.WHITE);
      int n = OssConfig.COLOR_NAMES.length;
      float step = (PhoneOS.W - Ui.INSET * 2.0F) / n;

      for (int i = 0; i < n; i++) {
         float cx = Ui.INSET + step * (i + 0.5F);
         float cy = 655.0F;
         g.setColor(new Color(OssConfig.swatch(i)));
         g.fill(new Ellipse2D.Float(cx - 22.0F, cy - 22.0F, 44.0F, 44.0F));
         g.setStroke(new BasicStroke(1.0F));
         g.setColor(new Color(0, 0, 0, 40));
         g.draw(new Ellipse2D.Float(cx - 22.0F, cy - 22.0F, 44.0F, 44.0F));
         if (i == selected) {
            g.setStroke(new BasicStroke(3.0F));
            g.setColor(Ui.BLUE);
            g.draw(new Ellipse2D.Float(cx - 29.0F, cy - 29.0F, 58.0F, 58.0F));
         }

         int index = i;
         this.hits.add(cx - step * 0.5F, 600.0F, step, 110.0F, () -> cfg().setColor(index));
      }
   }

   private void videoPage(Graphics2D g, PhoneOS os) {
      this.header(g, os, "Video Quality");
      float y = this.levels(g, os, 180.0F, "Video Calls", cfg().callQuality(), i -> cfg().setCallQuality(i));
      y = this.levels(g, os, y + 40.0F, "TokTok", safe(() -> cfg().tiktokQuality(), 2), i -> TikTokApp.get().setQuality(i));
      Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, "Lower quality uses less CPU and network.", Ui.INSET + 18.0F, y + 32.0F);
   }

   private float levels(Graphics2D g, PhoneOS os, float y, String title, int selected, java.util.function.IntConsumer pick) {
      Ui.caption(g, os, title, y, false);
      y += 14.0F;
      Ui.card(g, y, Ui.ROW * QUALITY.length, Color.WHITE);
      for (int i = 0; i < QUALITY.length; i++) {
         float ry = y + i * Ui.ROW;
         Ui.row(g, os, ry, null, null, QUALITY[i], null, false, i < QUALITY.length - 1, false);
         if (i == selected) {
            check(g, PhoneOS.W - Ui.INSET - 30.0F, ry + Ui.ROW * 0.5F);
         }

         int index = i;
         this.hits.add(Ui.INSET, ry, PhoneOS.W - Ui.INSET * 2.0F, Ui.ROW, () -> pick.accept(index));
      }

      return y + Ui.ROW * QUALITY.length;
   }

   private void choicePage(Graphics2D g, PhoneOS os, String title, String[] options, int selected, java.util.function.IntConsumer pick) {
      this.header(g, os, title);
      this.choices(g, os, 160.0F, options, selected, pick);
   }

   private void choices(Graphics2D g, PhoneOS os, float y, String[] options, int selected, java.util.function.IntConsumer pick) {
      Ui.card(g, y, Ui.ROW * options.length, Color.WHITE);

      for (int i = 0; i < options.length; i++) {
         float ry = y + i * Ui.ROW;
         Ui.row(g, os, ry, null, null, options[i], null, false, i < options.length - 1, false);
         if (i == selected) {
            check(g, PhoneOS.W - Ui.INSET - 30.0F, ry + Ui.ROW * 0.5F);
         }

         int index = i;
         this.hits.add(Ui.INSET, ry, PhoneOS.W - Ui.INSET * 2.0F, Ui.ROW, () -> pick.accept(index));
      }

   }

   private static final String[] SHOWN = {"Friends", "Everyone Nearby", "Nobody"};

   private void handPage(Graphics2D g, PhoneOS os) {
      this.choicePage(g, os, "Hold Phone In", new String[]{"Off Hand (Automatic)", "Right Hand", "Left Hand"}, safe(() -> cfg().hand(), 0), i -> cfg().setHand(i));
      float y = 160.0F + Ui.ROW * 3.0F + 60.0F;
      Ui.caption(g, os, "Who sees it in my hand", y, false);
      y += 14.0F;
      this.choices(g, os, y, SHOWN, cfg().shownTo(), i -> cfg().setShownTo(i));
      y += Ui.ROW * 3.0F + 32.0F;
      Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, "Players with OSS Phone see that you hold it,", Ui.INSET + 18.0F, y);
      Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, "never what is on it. Nobody does while Air is off.", Ui.INSET + 18.0F, y + 24.0F);
   }

   private static final String[] ALERTS = {"On Phone", "On Screen"};

   private void alertsPage(Graphics2D g, PhoneOS os) {
      this.choicePage(g, os, "Notifications", ALERTS, cfg().alerts(), i -> cfg().setAlerts(i));
      float y = 160.0F + Ui.ROW * 2.0F + 32.0F;
      boolean screen = cfg().alerts() == 1;
      Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, screen ? "Calls and messages show at the edge of the" : "Calls and messages show on the phone. It comes", Ui.INSET + 18.0F, y);
      Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, screen ? "game while the phone is put away." : "up by itself when someone calls.", Ui.INSET + 18.0F, y + 24.0F);
      y += 66.0F;
      Ui.caption(g, os, "Keys for calls", y, false);
      y += 14.0F;
      Ui.card(g, y, Ui.ROW * 2.0F, Color.WHITE);
      this.keyRow(g, os, y, Ui.GREEN, Icons.HANDSET, "Answer", "answer", true);
      this.keyRow(g, os, y + Ui.ROW, Ui.RED, Icons.HANDSET_DOWN, "Hang Up", "hangup", false);
      boolean asked = Device.get().askedCallKey() != null;
      Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, asked ? "Press the key you want. Esc: no key." : "They work while you play, without the phone.", Ui.INSET + 18.0F, y + Ui.ROW * 2.0F + 32.0F);
   }

   private void keyRow(Graphics2D g, PhoneOS os, float y, Color color, Icons.Glyph glyph, String title, String what, boolean line) {
      boolean asked = what.equals(Device.get().askedCallKey());
      String key = Device.get().callKey(what);
      Ui.row(g, os, y, color, glyph, title, asked ? "Press a key" : key == null ? "Not set" : key, true, line, false);
      this.hits.add(Ui.INSET, y, PhoneOS.W - Ui.INSET * 2.0F, Ui.ROW, () -> Device.get().askCallKey(asked ? null : what));
   }

   /** Apps shown for each set of icons. */
   private static final String[] SAMPLES = {"weather", "maps", "phone", "messages", "music", "camera", "metube", "rush", "photos", "settings"};

   private void iconsPage(Graphics2D g, PhoneOS os) {
      this.header(g, os, "App Icons");
      // The whole sets, so that the home screen is ready when one is chosen.
      for (AppIcons.Pack pack : AppIcons.Pack.values()) {
         AppIcons.prepare(pack);
      }

      float h = 274.0F;
      float size = 72.0F;
      float gap = (PhoneOS.W - Ui.INSET * 2.0F - 36.0F - size * 5.0F) / 4.0F;
      AppIcons.Pack chosen = AppIcons.pack();
      for (AppIcons.Pack pack : AppIcons.Pack.values()) {
         float y = 146.0F + pack.ordinal() * (h + 18.0F);
         Ui.card(g, y, h, Color.WHITE);
         for (int i = 0; i < SAMPLES.length; i++) {
            AppIcons.draw(g, pack, SAMPLES[i], Ui.INSET + 18.0F + i % 5 * (size + gap), y + 20.0F + i / 5 * (size + 16.0F), size);
         }

         Ui.text(g, os.fonts.semibold(22.0F), Ui.LABEL, pack.label, Ui.INSET + 18.0F, y + 222.0F);
         Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, pack.about, Ui.INSET + 18.0F, y + 248.0F);
         if (pack == chosen) {
            check(g, PhoneOS.W - Ui.INSET - 32.0F, y + 226.0F);
         }

         this.hits.add(Ui.INSET, y, PhoneOS.W - Ui.INSET * 2.0F, h, () -> cfg().setIconPack(pack.ordinal()));
      }
   }

   private static final String[] FONT = {"System", "Minecraft"};

   private void fontPage(Graphics2D g, PhoneOS os) {
      this.header(g, os, "Font");
      int chosen = safe(() -> cfg().font(), 0);
      float h = 226.0F;
      for (int i = 0; i < 2; i++) {
         float y = 146.0F + i * (h + 18.0F);
         int which = i;
         Ui.card(g, y, h, Color.WHITE);
         PhoneOS.Fonts system = os.fonts.system();
         java.awt.Font big = i == 0 ? system.bold(34.0F) : os.fonts.sample(true, 34.0F);
         java.awt.Font small = i == 0 ? system.regular(20.0F) : os.fonts.sample(false, 20.0F);
         java.awt.Font thai = i == 0 ? system.thai(20.0F) : small;
         float x = Ui.INSET + 22.0F;
         if (big == null) {
            Ui.text(g, system.regular(20.0F), Ui.SECONDARY, "Reading the game's letters…", x, y + 80.0F);
         } else {
            Ui.text(g, big, Ui.LABEL, "Hello 12:45", x, y + 56.0F);
            Ui.text(g, small, Ui.LABEL, "The quick brown fox jumps", x, y + 92.0F);
            Ui.text(g, thai, Ui.LABEL, "\u0e2a\u0e27\u0e31\u0e2a\u0e14\u0e35 \u0e27\u0e31\u0e19\u0e19\u0e35\u0e49\u0e02\u0e38\u0e14\u0e40\u0e08\u0e2d\u0e40\u0e1e\u0e0a\u0e23", x, y + 126.0F);
         }

         g.setColor(Ui.SEPARATOR);
         g.fill(new java.awt.geom.Rectangle2D.Float(x, y + 154.0F, PhoneOS.W - Ui.INSET * 2.0F - 22.0F, 1.0F));
         Ui.text(g, os.fonts.semibold(22.0F), Ui.LABEL, FONT[i], x, y + 196.0F);
         if (i == chosen) {
            check(g, PhoneOS.W - Ui.INSET - 32.0F, y + 189.0F);
         }

         this.hits.add(Ui.INSET, y, PhoneOS.W - Ui.INSET * 2.0F, h, () -> cfg().setFont(which));
      }

      Ui.caption(g, os, "From your own Minecraft", 146.0F + 2.0F * (h + 18.0F) + 12.0F, false);
   }

   static void check(Graphics2D g, float cx, float cy) {
      g.setColor(Ui.BLUE);
      g.setStroke(new BasicStroke(3.5F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      Path2D.Float p = new Path2D.Float();
      p.moveTo(cx - 10.0F, cy);
      p.lineTo(cx - 3.0F, cy + 8.0F);
      p.lineTo(cx + 11.0F, cy - 9.0F);
      g.draw(p);
   }


   /** Which screen a new wallpaper is for: 0 = both, 1 = the lock screen, 2 = the home screen. */
   private int wallFor;
   private static final String[] WALL_FOR = {"Both", "Lock Screen", "Home Screen"};
   private static final int SMALL_W = 126;
   private static final int SMALL_H = 268;
   private final BufferedImage[] small = new BufferedImage[2];
   private final long[] smallKey = {Long.MIN_VALUE, Long.MIN_VALUE};
   private volatile int smallMade;

   /** What the lock or the home screen shows now, small; made on another thread. */
   private BufferedImage small(boolean lock) {
      int at = lock ? 0 : 1;
      long key = cfg().wallpaperKey(lock);
      if (key != this.smallKey[at]) {
         this.smallKey[at] = key;
         int index = cfg().wallpaper(lock);
         java.nio.file.Path file = cfg().customWallpaperFile(lock);
         Thread.ofVirtual().start(() -> {
            BufferedImage img = null;
            if (key < 0L) {
               try {
                  img = Wallpapers.fit(javax.imageio.ImageIO.read(file.toFile()), SMALL_W * 2, SMALL_H * 2);
               } catch (java.io.IOException | RuntimeException e) {
                  // The painted one, as on the phone itself.
               }
            }

            this.small[at] = img != null ? img : Wallpapers.make(index, SMALL_W * 2, SMALL_H * 2);
            this.smallMade++;
         });
      }

      return this.small[at];
   }

   private void screen(Graphics2D g, PhoneOS os, boolean lock, float x, float y) {
      Shape box = Ui.round(x, y, SMALL_W, SMALL_H, 22.0F);
      Shape old = g.getClip();
      g.setColor(new Color(229, 229, 234));
      g.fill(box);
      g.clip(box);
      BufferedImage img = this.small(lock);
      if (img != null) {
         g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
         g.drawImage(img, (int)x, (int)y, SMALL_W, SMALL_H, null);
      }

      g.setColor(new Color(255, 255, 255, 215));
      if (lock) {
         Ui.center(g, os.fonts.semibold(34.0F), new Color(255, 255, 255, 235), java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")), x + SMALL_W * 0.5F, y + 72.0F);
         g.fill(new Ellipse2D.Float(x + 14.0F, y + SMALL_H - 34.0F, 18.0F, 18.0F));
         g.fill(new Ellipse2D.Float(x + SMALL_W - 32.0F, y + SMALL_H - 34.0F, 18.0F, 18.0F));
      } else {
         for (int i = 0; i < 16; i++) {
            g.fill(Ui.round(x + 14.0F + i % 4 * 26.5F, y + 30.0F + i / 4 * 32.0F, 18.0F, 18.0F, 6.0F));
         }

         g.setColor(new Color(255, 255, 255, 110));
         g.fill(Ui.round(x + 7.0F, y + SMALL_H - 37.0F, SMALL_W - 14.0F, 30.0F, 13.0F));
      }

      g.setClip(old);
      boolean on = this.wallFor == 0 || this.wallFor == (lock ? 1 : 2);
      if (on) {
         g.setStroke(new BasicStroke(4.0F));
         g.setColor(Ui.BLUE);
         g.draw(Ui.round(x - 5.0F, y - 5.0F, SMALL_W + 10.0F, SMALL_H + 10.0F, 26.0F));
      }

      this.hits.add(x - 10.0F, y - 5.0F, SMALL_W + 20.0F, SMALL_H + 10.0F, () -> this.wallFor = lock ? 1 : 2);
   }

   private void wallpaperPage(Graphics2D g, PhoneOS os) {
      this.header(g, os, "Wallpaper");
      float mid = PhoneOS.W * 0.5F;
      this.screen(g, os, true, mid - SMALL_W - 22.0F, 146.0F);
      this.screen(g, os, false, mid + 22.0F, 146.0F);
      // Which of the two to change.
      float sy = 438.0F;
      float sw = (PhoneOS.W - Ui.INSET * 2.0F) / 3.0F;
      g.setColor(new Color(118, 118, 128, 36));
      g.fill(Ui.round(Ui.INSET, sy, sw * 3.0F, 46.0F, 14.0F));
      for (int i = 0; i < 3; i++) {
         float x = Ui.INSET + i * sw;
         if (i == this.wallFor) {
            g.setColor(Color.WHITE);
            g.fill(Ui.round(x + 3.0F, sy + 3.0F, sw - 6.0F, 40.0F, 12.0F));
         }

         Ui.center(g, i == this.wallFor ? os.fonts.semibold(17.0F) : os.fonts.regular(17.0F), Ui.LABEL, WALL_FOR[i], x + sw * 0.5F, sy + 29.0F);
         int index = i;
         this.hits.add(x, sy - 4.0F, sw, 54.0F, () -> this.wallFor = index);
      }

      boolean lock = this.wallFor != 2;
      boolean home = this.wallFor != 1;
      boolean alike = !lock || !home || cfg().wallpaperKey(true) == cfg().wallpaperKey(false);
      boolean custom = cfg().customWallpaper(!home);
      int selected = !alike ? -1 : custom ? 3 : cfg().wallpaper(!home);
      float gap = 16.0F;
      float tw = (PhoneOS.W - gap * 5.0F) / 4.0F;
      float th = tw * PhoneOS.H / PhoneOS.W;
      float y = 512.0F;

      for (int i = 0; i < 4; i++) {
         float x = gap + i * (tw + gap);
         Shape box = Ui.round(x, y, tw, th, 18.0F);
         Shape old = g.getClip();
         g.clip(box);
         BufferedImage mine = custom ? this.small(!home) : null;
         if (i < 3) {
            if (this.thumbs[i] == null) {
               this.thumbs[i] = Wallpapers.make(i, (int)tw, (int)th);
            }

            g.drawImage(this.thumbs[i], (int)x, (int)y, (int)tw, (int)th, null);
         } else if (mine != null && alike) {
            g.drawImage(mine, (int)x, (int)y, (int)tw, (int)th, null);
         } else {
            g.setColor(new Color(229, 229, 234));
            g.fill(box);
            Icons.PLUS.draw(g, x + tw * 0.5F, y + th * 0.5F, 26.0F, Ui.SECONDARY);
         }

         g.setClip(old);
         if (i == selected) {
            g.setStroke(new BasicStroke(4.0F));
            g.setColor(Ui.BLUE);
            g.draw(Ui.round(x - 5.0F, y - 5.0F, tw + 10.0F, th + 10.0F, 22.0F));
         }

         Ui.center(g, os.fonts.regular(16.0F), Ui.LABEL, i < 3 ? Wallpapers.NAMES[i] : "Photo", x + tw * 0.5F, y + th + 30.0F);
         int index = i;
         this.hits.add(x, y, tw, th + 40.0F, () -> {
            if (index < 3) {
               cfg().setWallpaper(index, lock, home);
            } else {
               this.pickFromComputer(os);
            }
         });
      }

      float ry = y + th + 58.0F;
      Ui.card(g, ry, Ui.ROW * 2.0F, Color.WHITE);
      Ui.row(g, os, ry, Ui.BLUE, Icons.PHOTO, "Choose from Photos", "", true, true, false);
      Ui.row(g, os, ry + Ui.ROW, Ui.TEAL, Icons.WALLPAPER, "Choose from Computer", "", true, false, false);
      this.hits.add(0.0F, ry, PhoneOS.W, Ui.ROW, () -> os.openApp("photos"));
      this.hits.add(0.0F, ry + Ui.ROW, PhoneOS.W, Ui.ROW, () -> this.pickFromComputer(os));
      Ui.text(g, os.fonts.regular(15.0F), Ui.SECONDARY, "In Photos, open a picture and tap Use as Wallpaper.", 34.0F, ry + Ui.ROW * 2.0F + 30.0F);
   }

   /** A picture of the computer that is being moved and scaled. */
   private volatile WallpaperCrop crop;

   private void pickFromComputer(PhoneOS os) {
      int where = this.wallFor == 0 ? 2 : this.wallFor - 1;
      Device.get().pickImage(path -> {
         try {
            BufferedImage img = javax.imageio.ImageIO.read(path.toFile());
            if (img == null) {
               os.notify("settings", "Wallpaper", "That file is not a picture.");
            } else {
               this.crop = new WallpaperCrop(img, where, what -> {
                  this.crop = null;
                  this.smallMade++;
                  if (what != null) {
                     os.notify("settings", "Wallpaper", what + ".");
                  }
               });
               this.smallMade++;
            }
         } catch (Exception var3) {
            os.notify("settings", "Wallpaper", "Could not open that picture.");
         }
      });
   }

   private void aboutPage(Graphics2D g, PhoneOS os) {
      this.header(g, os, "About");
      String[][] rows = {
         {"Name", "OSS Phone"}, {"Software Version", "0.2.0"}, {"Model", "OSS Phone 6.1\""}, {"Owner", Device.get().world().player()},
         {"Apps", String.valueOf(os.optionalApps().stream().filter(e -> os.installed(e.id)).count() + 7)}
      };
      float y = 160.0F;
      Ui.card(g, y, Ui.ROW * rows.length, Color.WHITE);

      for (int i = 0; i < rows.length; i++) {
         Ui.row(g, os, y + i * Ui.ROW, null, null, rows[i][0], rows[i][1], false, i < rows.length - 1, false);
      }

      Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, "TokTok plays in Chrome or Edge on this PC.", Ui.INSET + 18.0F, y + Ui.ROW * rows.length + 32.0F);
   }

   @Override
   public boolean press(float x, float y, PhoneOS os) {
      WallpaperCrop crop = this.crop;
      if (crop != null) {
         return crop.press(x, y);
      }

      if (this.page.equals("position") && this.holdPage.press(x, y)) {
         return true;
      }

      if (this.page.equals("sounds") && this.soundsPage.press(x, y)) {
         return true;
      }

      this.hits.press(x, y);
      return false;
   }

   @Override
   public void drag(float x, float y, PhoneOS os) {
      WallpaperCrop crop = this.crop;
      if (crop != null) {
         crop.drag(x, y);
      } else if (this.page.equals("sounds")) {
         this.soundsPage.drag(x);
      } else {
         this.holdPage.drag(x, y);
      }
   }

   @Override
   public void scroll(float x, float y, double amount, PhoneOS os) {
      WallpaperCrop crop = this.crop;
      if (crop != null) {
         crop.scroll(x, y, amount);
      } else if (this.page.equals("sounds")) {
         this.soundsPage.scroll(amount);
      }
   }

   @Override
   public void release(float x, float y, PhoneOS os) {
      WallpaperCrop crop = this.crop;
      if (crop != null) {
         crop.release();
      }

      this.holdPage.release();
      this.soundsPage.release();
   }

   @Override
   public void closed() {
      this.crop = null;
      this.holdPage.release();
      this.soundsPage.closed();
      Device.get().askCallKey(null);
   }

   @Override
   public boolean back(PhoneOS os) {
      Device.get().askCallKey(null);
      if (this.crop != null) {
         this.crop = null;
         this.hits.bump();
         return true;
      }

      if (this.page.equals("sounds") && this.soundsPage.back()) {
         return true;
      }

      if (!this.page.equals("main")) {
         this.page = "main";
         this.hits.bump();
         return true;
      } else {
         return false;
      }
   }

   @Override
   public void opened(PhoneOS os) {
      this.page = "main";
   }

   @Override
   public boolean darkStatusBar() {
      return this.crop != null;
   }

   @Override
   public int stateHash() {
      WallpaperCrop crop = this.crop;
      return (crop == null ? 0 : crop.revision() * 509 + 1) + (this.hits.revision() * 31 + this.page.hashCode() + this.smallMade * 131) * 31 + (this.page.equals("icons") ? AppIcons.looks() : 0) + (this.page.equals("alerts") ? java.util.Objects.hash(Device.get().callKey("answer"), Device.get().callKey("hangup"), Device.get().askedCallKey()) : 0) + (this.page.equals("sounds") ? this.soundsPage.stateHash() : 0) + (this.page.equals("position") ? this.holdPage.stateHash() : 0);
   }
}
