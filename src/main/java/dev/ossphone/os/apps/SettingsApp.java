package dev.ossphone.os.apps;

import dev.ossphone.os.Lang;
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
   private final AnglePage anglePage = new AnglePage(this.hits);
   private final SoundsPage soundsPage = new SoundsPage(this.hits);
   private final RemotePage remotePage = new RemotePage(this.hits, () -> this.page = "mirror");
   private final MirrorPage mirror = new MirrorPage(this, this::unmirror);
   private final HealthPage healthPage = new HealthPage(this.hits, to -> this.go(to, null));
   private final FaultsPage faultsPage = new FaultsPage(this.hits);
   private final BackupPage backupPage = new BackupPage(this.hits);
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
         case "look" -> this.lookPage(g, os);
         case "quiet" -> this.quietPage(g, os);
         case "color" -> this.colorPage(g, os);
         case "hand" -> this.handPage(g, os);
         case "position" -> {
            this.header(g, os, "Phone Position");
            this.holdPage.render(g, os);
         }
         case "angle" -> {
            this.header(g, os, "Video Call Angle");
            this.anglePage.render(g, os);
         }
         case "mirror" -> {
            this.mirror.render(g, mx, my, os);
            if (!this.mirror.shown() && !os.landscapeLayout()) {
               this.header(g, os, "Real Phone");
            }
         }
         case "remote" -> {
            this.header(g, os, "Real Phone");
            this.remotePage.render(g, os);
         }
         case "wallpaper" -> this.wallpaperPage(g, os);
         case "quality" -> this.videoPage(g, os);
         case "icons" -> this.iconsPage(g, os);
         case "font" -> this.fontPage(g, os);
         case "language" -> this.languagePage(g, os);
         case "alerts" -> this.alertsPage(g, os);
         case "sounds" -> {
            Ui.back(g, os, this.soundsPage.backTo(), Ui.BLUE);
            Ui.center(g, os.fonts.semibold(22.0F), Ui.LABEL, this.soundsPage.title(), PhoneOS.W * 0.5F, 102.0F);
            this.hits.add(0.0F, 66.0F, 200.0F, 58.0F, () -> this.back(os));
            this.soundsPage.render(g, os);
         }
         case "lock" -> this.lockPage(g, os);
         case "health" -> {
            this.header(g, os, "Phone Check");
            this.healthPage.render(g, os);
         }
         case "faults" -> {
            Ui.back(g, os, "Phone Check", Ui.BLUE);
            Ui.center(g, os.fonts.semibold(22.0F), Ui.LABEL, "Problems", PhoneOS.W * 0.5F, 102.0F);
            this.hits.add(0.0F, 66.0F, 200.0F, 58.0F, () -> this.back(os));
            this.faultsPage.render(g, os);
         }
         case "backup" -> {
            this.header(g, os, "Backup");
            this.backupPage.render(g, os);
         }
         case "reset" -> this.resetPage(g, os);
         case "about" -> this.aboutPage(g, os);
         default -> this.mainPage(g, os, mx, my);
      }
   }

   // ------------------------------------------------------------ first page and search

   /** The rows of the first page, card by card. */
   private static final String[][] CARDS = {{"case", "headphones", "look", "color", "wallpaper", "icons", "font", "language"}, {"hand", "position", "others", "lock"}, {"quiet", "alerts", "sounds"}, {"quality", "angle", "blur"}, {"remote"}, {"health", "backup", "reset", "about"}};
   private static final String[] LOOK = {"Light", "Dark", "Automatic"};
   private static final String[] QUIET = {"Off", "On", "In Fights"};
   private float mainScroll;
   private float mainMax;
   private boolean searching;
   private String typed = "";
   private float pressX;
   private float pressY;
   private float lastY;
   private boolean pressed;
   private boolean moved;

   private static String value(String page) {
      return switch (page) {
         case "look" -> LOOK[cfg().look()];
         case "case" -> safe(() -> dev.ossphone.cases.Cases.get().look().cased() ? 1 : 0, 0) == 1 ? "On" : "None";
         case "headphones" -> dev.ossphone.headphones.Fitting.NAMES[Math.max(0, safe(() -> java.util.List.of(dev.ossphone.headphones.HeadLook.KINDS).indexOf(cfg().headphones().kind), 0))];
         case "color" -> OssConfig.COLOR_NAMES[safe(() -> cfg().color(), 0)];
         case "hand" -> new String[]{"Off Hand", "Right", "Left"}[safe(() -> cfg().hand(), 0)];
         case "position" -> HoldPage.summary();
         case "angle" -> AnglePage.summary();
         case "remote" -> RemotePage.summary();
         case "wallpaper" -> cfg().customWallpaper(false) ? "Photo" : Wallpapers.NAMES[cfg().wallpaper()];
         case "icons" -> AppIcons.pack().label;
         case "font" -> FONT[safe(() -> cfg().font(), 0)];
         case "language" -> cfg().language().isEmpty() ? "Automatic" : language(cfg().language());
         case "quiet" -> QUIET[cfg().quiet()];
         case "alerts" -> ALERTS[cfg().alerts()];
         case "sounds" -> SoundsPage.summary();
         case "health" -> dev.ossphone.Troubles.get().grave() == 0 ? null : Lang.f("Noted: {}", dev.ossphone.Troubles.get().grave());
         case "about" -> dev.ossphone.Updates.newer() == null ? null : "Update";
         default -> null;
      };
   }

   /** Something to find: its name, more words people look for, the page it is on and, for sounds, the page in there. */
   private record Find(String title, String words, String page, String part) {
   }

   private static final Find[] FINDS = {
      new Find("Case & Strap", "cover bumper clear stickers beads charm lanyard string back decorate เคส สติกเกอร์ สายคล้อง ลูกปัด ตกแต่ง หลังเครื่อง", "case", null),
      new Find("Headphones", "earphones earbuds in-ear clip-on wireless bluetooth cord cable music spotify plug wear \u0e2b\u0e39\u0e1f\u0e31\u0e07 \u0e40\u0e1e\u0e25\u0e07 \u0e2a\u0e32\u0e22", "headphones", null),
      new Find("Appearance", "dark mode light night theme automatic \u0e42\u0e2b\u0e21\u0e14\u0e21\u0e37\u0e14 \u0e18\u0e35\u0e21 \u0e2a\u0e27\u0e48\u0e32\u0e07 \u0e01\u0e25\u0e32\u0e07\u0e04\u0e37\u0e19", "look", null),
      new Find("Phone Color", "frame colour \u0e2a\u0e35\u0e40\u0e04\u0e23\u0e37\u0e48\u0e2d\u0e07 \u0e2a\u0e35\u0e21\u0e37\u0e2d\u0e16\u0e37\u0e2d", "color", null),
      new Find("Wallpaper", "background picture photo lock home screen \u0e27\u0e2d\u0e25\u0e40\u0e1b\u0e40\u0e1b\u0e2d\u0e23\u0e4c \u0e1e\u0e37\u0e49\u0e19\u0e2b\u0e25\u0e31\u0e07 \u0e23\u0e39\u0e1b", "wallpaper", null),
      new Find("App Icons", "glass craft neon pack \u0e44\u0e2d\u0e04\u0e2d\u0e19", "icons", null),
      new Find("Font", "letters text minecraft \u0e1f\u0e2d\u0e19\u0e15\u0e4c \u0e15\u0e31\u0e27\u0e2d\u0e31\u0e01\u0e29\u0e23", "font", null),
      new Find("Language", "\u0e20\u0e32\u0e29\u0e32 \u0e44\u0e17\u0e22 \u0e41\u0e1b\u0e25 \u044f\u0437\u044b\u043a idioma lingua sprache langue \u8a00\u8a9e english thai russian spanish portuguese german french japanese translate menu", "language", null),
      new Find("Hold Phone In", "hand left right \u0e21\u0e37\u0e2d \u0e16\u0e37\u0e2d", "hand", null),
      new Find("Who Sees My Phone", "friends everyone nobody privacy others \u0e04\u0e19\u0e2d\u0e37\u0e48\u0e19\u0e40\u0e2b\u0e47\u0e19 \u0e04\u0e27\u0e32\u0e21\u0e40\u0e1b\u0e47\u0e19\u0e2a\u0e48\u0e27\u0e19\u0e15\u0e31\u0e27", "hand", null),
      new Find("Phone Position", "tilt lean size move sideways upright flat screen item hide \u0e15\u0e34\u0e14\u0e08\u0e2d \u0e0b\u0e48\u0e2d\u0e19\u0e02\u0e2d\u0e07 \u0e15\u0e33\u0e41\u0e2b\u0e19\u0e48\u0e07 \u0e40\u0e2d\u0e35\u0e22\u0e07 \u0e02\u0e19\u0e32\u0e14", "position", null),
      new Find("Do Not Disturb", "silence focus quiet dnd fight boss pvp \u0e2b\u0e49\u0e32\u0e21\u0e23\u0e1a\u0e01\u0e27\u0e19 \u0e40\u0e07\u0e35\u0e22\u0e1a", "quiet", null),
      new Find("People Who May Call", "allow contacts do not disturb \u0e2d\u0e19\u0e38\u0e0d\u0e32\u0e15 \u0e42\u0e17\u0e23", "quiet", null),
      new Find("Red Numbers on Icons", "badges count unread missed notifications \u0e41\u0e08\u0e49\u0e07\u0e40\u0e15\u0e37\u0e2d\u0e19 \u0e15\u0e31\u0e27\u0e40\u0e25\u0e02 \u0e27\u0e07\u0e01\u0e25\u0e21\u0e41\u0e14\u0e07", "alerts", null),
      new Find("Notifications", "alerts banner messages on screen \u0e41\u0e08\u0e49\u0e07\u0e40\u0e15\u0e37\u0e2d\u0e19", "alerts", null),
      new Find("Reply Key", "message answer notification keyboard button \u0e1b\u0e38\u0e48\u0e21 \u0e15\u0e2d\u0e1a \u0e02\u0e49\u0e2d\u0e04\u0e27\u0e32\u0e21", "alerts", null),
      new Find("Answer Key", "call keyboard button accept \u0e1b\u0e38\u0e48\u0e21 \u0e23\u0e31\u0e1a\u0e2a\u0e32\u0e22", "alerts", null),
      new Find("Hang Up Key", "call keyboard button decline end \u0e1b\u0e38\u0e48\u0e21 \u0e27\u0e32\u0e07\u0e2a\u0e32\u0e22", "alerts", null),
      new Find("Sounds & Mic", "volume loud ring vibrate silent \u0e40\u0e2a\u0e35\u0e22\u0e07 \u0e2a\u0e31\u0e48\u0e19", "sounds", "main"),
      new Find("Ringtone", "call sound music disc \u0e40\u0e2a\u0e35\u0e22\u0e07\u0e40\u0e23\u0e35\u0e22\u0e01\u0e40\u0e02\u0e49\u0e32", "sounds", "ring"),
      new Find("Message Sound", "tone chat \u0e40\u0e2a\u0e35\u0e22\u0e07\u0e02\u0e49\u0e2d\u0e04\u0e27\u0e32\u0e21", "sounds", "message"),
      new Find("Other Alerts", "tone sound notification \u0e40\u0e2a\u0e35\u0e22\u0e07\u0e41\u0e08\u0e49\u0e07\u0e40\u0e15\u0e37\u0e2d\u0e19", "sounds", "alert"),
      new Find("Tap Sound", "touch click \u0e40\u0e2a\u0e35\u0e22\u0e07\u0e01\u0e14", "sounds", "tap"),
      new Find("Ringtones for People", "contacts own tone \u0e40\u0e2a\u0e35\u0e22\u0e07\u0e40\u0e23\u0e35\u0e22\u0e01\u0e40\u0e02\u0e49\u0e32\u0e41\u0e15\u0e48\u0e25\u0e30\u0e04\u0e19", "sounds", "people"),
      new Find("Microphone", "mic voice noise reduce hear yourself \u0e44\u0e21\u0e04\u0e4c \u0e44\u0e21\u0e42\u0e04\u0e23\u0e42\u0e1f\u0e19", "sounds", "mic"),
      new Find("Video Quality", "calls toktok low medium high \u0e04\u0e38\u0e13\u0e20\u0e32\u0e1e\u0e27\u0e34\u0e14\u0e35\u0e42\u0e2d \u0e27\u0e34\u0e14\u0e35\u0e42\u0e2d\u0e04\u0e2d\u0e25", "quality", null),
      new Find("Video Call Angle", "facetime selfie front camera arm height distance zoom มุมกล้อง เฟซไทม์ วิดีโอคอล แขน ซูม", "angle", null),
      new Find("Others' Headphones", "hide players earphones see show \u0e2b\u0e39\u0e1f\u0e31\u0e07 \u0e04\u0e19\u0e2d\u0e37\u0e48\u0e19 \u0e0b\u0e48\u0e2d\u0e19", "others", null),
      new Find("Blur Selfie Background", "camera call \u0e40\u0e1a\u0e25\u0e2d \u0e1e\u0e37\u0e49\u0e19\u0e2b\u0e25\u0e31\u0e07", "blur", null),
      new Find("Real Phone", "remote control android app link pair qr code camera มือถือจริง รีโมต ควบคุม แอป กล้องจริง", "remote", null),
      new Find("Screen Lock", "lock key button side power sleep off \u0e25\u0e47\u0e2d\u0e01 \u0e2b\u0e19\u0e49\u0e32\u0e08\u0e2d \u0e1b\u0e34\u0e14\u0e08\u0e2d", "lock", null),
      new Find("Phone Check", "health test internet connection network problem not working diagnose see each other ตรวจ สุขภาพ อินเทอร์เน็ต เน็ต เชื่อมต่อ ไม่เห็นกัน ปัญหา เช็ก", "health", null),
      new Find("Problems", "bug error crash report log fault slow บัค บั๊ก ล็อก รายงาน แจ้งปัญหา ข้อผิดพลาด เด้ง แครช", "faults", null),
      new Find("Backup", "save restore move new computer file export import สำรอง กู้คืน ย้ายเครื่อง ข้อมูล", "backup", null),
      new Find("Look for Updates", "update version newer notify รุ่นใหม่ อัปเดต เวอร์ชัน", "about", null),
      new Find("Reset & Repair", "factory default bug broken fix clear toktok metube browser webview \u0e23\u0e35\u0e40\u0e0b\u0e47\u0e15 \u0e04\u0e48\u0e32\u0e42\u0e23\u0e07\u0e07\u0e32\u0e19 \u0e1a\u0e31\u0e01 \u0e0b\u0e48\u0e2d\u0e21", "reset", null),
      new Find("About", "version software owner name \u0e40\u0e01\u0e35\u0e48\u0e22\u0e27\u0e01\u0e31\u0e1a \u0e40\u0e27\u0e2d\u0e23\u0e4c\u0e0a\u0e31\u0e19", "about", null)
   };

   /** What fits the words typed, best first. */
   private static java.util.List<Find> find(String typed) {
      String[] words = typed.strip().toLowerCase(java.util.Locale.ROOT).split("\\s+");
      java.util.List<Find> out = new java.util.ArrayList<>();
      for (Find f : FINDS) {
         String all = (Lang.search(f.title) + " " + f.words).toLowerCase(java.util.Locale.ROOT);
         if (java.util.Arrays.stream(words).allMatch(all::contains)) {
            out.add(f);
         }
      }

      out.sort(java.util.Comparator.comparingInt(f -> {
         String title = Lang.search(f.title);
         return title.startsWith(words[0]) ? 0 : title.contains(words[0]) ? 1 : 2;
      }));
      return out;
   }

   private static Color color(String page) {
      return switch (page) {
         case "case" -> Ui.PINK;
         case "headphones", "others" -> Ui.GREEN;
         case "color" -> Ui.ORANGE;
         case "hand", "angle", "remote", "lock" -> Ui.BLUE;
         case "position", "alerts", "reset" -> Ui.RED;
         case "wallpaper", "blur" -> Ui.TEAL;
         case "look", "icons", "quiet" -> Ui.INDIGO;
         case "font" -> Ui.GREEN;
         case "language" -> Ui.BLUE;
         case "health" -> Ui.GREEN;
         case "faults" -> Ui.ORANGE;
         case "backup" -> Ui.TEAL;
         case "quality", "sounds" -> Ui.PINK;
         default -> Ui.GRAY;
      };
   }

   private static Icons.Glyph glyph(String page) {
      return switch (page) {
         case "look" -> HALF;
         case "case" -> Icons.HEART;
         case "headphones", "others" -> HEADPHONES;
         case "color" -> Icons.PALETTE;
         case "hand" -> Icons.HAND;
         case "position", "angle" -> Icons.FLIP;
         case "wallpaper" -> Icons.WALLPAPER;
         case "icons" -> Icons.GRID;
         case "font" -> Icons.LETTERS;
         case "language" -> GLOBE;
         case "quiet" -> MOON;
         case "alerts" -> Icons.ALARM;
         case "sounds" -> Icons.SPEAKER;
         case "quality" -> Icons.VIDEO;
         case "blur" -> Icons.PERSON;
         case "reset" -> Icons.FLIP;
         case "lock" -> Icons.LOCK;
         case "remote" -> RemotePage.PHONE;
         case "health" -> Icons.HEART;
         case "faults" -> Icons.INFO;
         case "backup" -> Icons.SHIELD;
         default -> Icons.INFO;
      };
   }

   private static final Icons.Glyph HEADPHONES = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.setStroke(new java.awt.BasicStroke(size * 0.1F, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
      g.draw(new java.awt.geom.Arc2D.Float(cx - size * 0.4F, cy - size * 0.4F, size * 0.8F, size * 0.84F, 0.0F, 180.0F, java.awt.geom.Arc2D.OPEN));
      for (int s = -1; s <= 1; s += 2) {
         g.fill(new java.awt.geom.RoundRectangle2D.Float(cx + s * size * 0.35F - size * 0.11F, cy + size * 0.02F, size * 0.22F, size * 0.38F, size * 0.16F, size * 0.16F));
      }
   };

   private static final Icons.Glyph MOON = (g, cx, cy, size, c) -> {
      g.setColor(c);
      java.awt.geom.Area a = new java.awt.geom.Area(new Ellipse2D.Float(cx - size * 0.46F, cy - size * 0.46F, size * 0.92F, size * 0.92F));
      a.subtract(new java.awt.geom.Area(new Ellipse2D.Float(cx - size * 0.12F, cy - size * 0.56F, size * 0.8F, size * 0.8F)));
      g.fill(a);
   };
   private static final Icons.Glyph HALF = (g, cx, cy, size, c) -> {
      float r = size * 0.44F;
      g.setColor(c);
      g.setStroke(new BasicStroke(size * 0.1F));
      g.draw(new Ellipse2D.Float(cx - r, cy - r, r * 2.0F, r * 2.0F));
      g.fill(new java.awt.geom.Arc2D.Float(cx - r, cy - r, r * 2.0F, r * 2.0F, -90.0F, 180.0F, java.awt.geom.Arc2D.PIE));
   };

   private void mainPage(Graphics2D g, PhoneOS os, float mx, float my) {
      if (this.searching) {
         this.searchPage(g, os);
         return;
      }

      this.mainScroll = Math.max(0.0F, Math.min(this.mainMax, this.mainScroll));
      float y = -this.mainScroll;
      Ui.largeTitle(g, os, "Settings", y + 150.0F, Ui.LABEL);
      Ui.search(g, os, Ui.INSET, y + 172.0F, PhoneOS.W - Ui.INSET * 2.0F, "Search", false, false);
      this.hits.add(Ui.INSET, y + 166.0F, PhoneOS.W - Ui.INSET * 2.0F, 58.0F, () -> {
         this.searching = true;
         this.typed = "";
      });
      // Account card.
      Device.World w = Device.get().world();
      y += 240.0F;
      Ui.card(g, y, 100.0F, Ui.CARD);
      g.setPaint(new GradientPaint(0.0F, y + 14.0F, new Color(170, 174, 184), 0.0F, y + 86.0F, new Color(120, 124, 134)));
      g.fill(new Ellipse2D.Float(Ui.INSET + 16.0F, y + 14.0F, 72.0F, 72.0F));
      String initial = w.player().isEmpty() ? "?" : w.player().substring(0, 1).toUpperCase();
      Ui.center(g, os.fonts.semibold(32.0F), Color.WHITE, initial, Ui.INSET + 52.0F, y + 62.0F);
      Ui.text(g, os.fonts.semibold(24.0F), Ui.LABEL, w.player(), Ui.INSET + 104.0F, y + 44.0F);
      Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, "Minecraft Account", Ui.INSET + 104.0F, y + 70.0F);
      y += 124.0F;
      for (String[] card : CARDS) {
         Ui.card(g, y, Ui.ROW * card.length, Ui.CARD);
         for (int i = 0; i < card.length; i++) {
            this.entry(g, os, y, card[i], title(card[i]), value(card[i]), null, i < card.length - 1);
            y += Ui.ROW;
         }

         y += 24.0F;
      }

      this.mainMax = Math.max(0.0F, y + this.mainScroll + 40.0F - PhoneOS.H);
      // The status bar stays readable over what is scrolled under it.
      if (this.mainScroll > 0.0F) {
         g.setPaint(new GradientPaint(0.0F, 62.0F, PAGE_BG, 0.0F, 84.0F, Ui.alpha(PAGE_BG, 0)));
         g.fillRect(0, 0, PhoneOS.W, 84);
      }
   }

   private static String title(String page) {
      for (Find f : FINDS) {
         if (f.page.equals(page)) {
            return f.title;
         }
      }

      return page;
   }

   /** One row, on the first page or found; the switch for the blur works right there. */
   private void entry(Graphics2D g, PhoneOS os, float y, String page, String title, String value, String part, boolean line) {
      if (page.equals("blur")) {
         Ui.row(g, os, y, color(page), glyph(page), title, null, false, line, false);
         Ui.toggle(g, PhoneOS.W - Ui.INSET - 84.0F, y + (Ui.ROW - 40.0F) * 0.5F, cfg().blurBackground());
         this.hits.add(Ui.INSET, y, PhoneOS.W - Ui.INSET * 2.0F, Ui.ROW, () -> cfg().setBlurBackground(!cfg().blurBackground()));
         return;
      }

      if (page.equals("others")) {
         Ui.row(g, os, y, color(page), glyph(page), title, null, false, line, false);
         Ui.toggle(g, PhoneOS.W - Ui.INSET - 84.0F, y + (Ui.ROW - 40.0F) * 0.5F, cfg().othersHeadphones());
         this.hits.add(Ui.INSET, y, PhoneOS.W - Ui.INSET * 2.0F, Ui.ROW, () -> cfg().setOthersHeadphones(!cfg().othersHeadphones()));
         return;
      }

      Ui.row(g, os, y, color(page), glyph(page), title, value, true, line, false);
      this.hits.add(Ui.INSET, y, PhoneOS.W - Ui.INSET * 2.0F, Ui.ROW, () -> this.go(page, part));
   }

   private void go(String page, String part) {
      this.sure = "";
      this.settingsReset = false;
      dev.ossphone.web.Repair.seen();
      if (page.equals("case")) {
         Device.get().decorate();
         return;
      }

      if (page.equals("headphones")) {
         Device.get().fitHeadphones();
         return;
      }

      this.soundsPage.open(part == null ? "main" : part);
      this.page = page;
      if (page.equals("health")) {
         this.healthPage.open();
      } else if (page.equals("faults")) {
         this.faultsPage.open();
      } else if (page.equals("backup")) {
         this.backupPage.open();
      }
   }

   private static final float FOUND_Y = 158.0F;

   private void searchPage(Graphics2D g, PhoneOS os) {
      float w = PhoneOS.W - Ui.INSET * 2.0F - 88.0F;
      float y = 84.0F;
      if (this.typed.isBlank()) {
         Ui.center(g, os.fonts.regular(19.0F), Ui.SECONDARY, "Type what you want to change.", PhoneOS.W * 0.5F, 220.0F);
      } else {
         java.util.List<Find> found = find(this.typed);
         if (found.isEmpty()) {
            Ui.center(g, os.fonts.semibold(23.0F), Ui.LABEL, "No Results", PhoneOS.W * 0.5F, 230.0F);
            Ui.center(g, os.fonts.thai(18.0F), Ui.SECONDARY, Lang.f("Nothing in Settings fits \u201c{}\u201d.", Ui.fit(g, os.fonts.thai(18.0F), this.typed.strip(), 180.0F)), PhoneOS.W * 0.5F, 262.0F);
         } else {
            int n = Math.min(14, found.size());
            Ui.card(g, FOUND_Y, Ui.ROW * n, Ui.CARD);
            for (int i = 0; i < n; i++) {
               Find f = found.get(i);
               String in = title(f.page);
               this.entry(g, os, FOUND_Y + i * Ui.ROW, f.page, f.title, f.title.equals(in) ? null : in, f.part, i < n - 1);
            }
         }
      }

      g.setColor(Ui.FILL);
      g.fill(Ui.round(Ui.INSET, y, w, 46.0F, 12.0F));
      Icons.MAGNIFIER.draw(g, Ui.INSET + 24.0F, y + 23.0F, 20.0F, Ui.SECONDARY);
      java.awt.Font f = os.fonts.thai(22.0F);
      float tx = Ui.INSET + 44.0F;
      // The end of a long line is what is being typed.
      String shown = this.typed;
      while (Ui.width(g, f, shown) > w - 64.0F) {
         shown = shown.substring(shown.offsetByCodePoints(0, 1));
      }

      if (shown.isEmpty()) {
         Ui.text(g, f, Ui.SECONDARY, "Search", tx, y + 31.0F);
      } else {
         Ui.text(g, f, Ui.LABEL, shown, tx, y + 31.0F);
      }

      if (System.currentTimeMillis() / 530L % 2L == 0L) {
         g.setColor(Ui.BLUE);
         g.fillRect((int)(tx + (shown.isEmpty() ? -3.0F : Ui.width(g, f, shown) + 1.0F)), (int)y + 11, 2, 25);
      }

      Ui.right(g, os.fonts.regular(21.0F), Ui.BLUE, "Cancel", PhoneOS.W - Ui.INSET, y + 31.0F);
      this.hits.add(PhoneOS.W - 112.0F, y - 8.0F, 112.0F, 62.0F, this::stopSearch);
   }

   private void stopSearch() {
      this.searching = false;
      this.typed = "";
   }

   private boolean typing() {
      return this.searching && this.page.equals("main") && this.crop == null;
   }

   @Override
   public boolean wantsText() {
      return this.mirrors() ? this.mirror.wantsText() : this.typing();
   }

   @Override
   public boolean typed(String text, PhoneOS os) {
      if (this.mirrors()) {
         return this.mirror.typed(text, os);
      }

      if (!this.typing()) {
         return false;
      }

      if (this.typed.length() < 40) {
         this.typed += text;
      }

      this.hits.bump();
      return true;
   }

   @Override
   public boolean key(int key, PhoneOS os) {
      if (this.mirrors()) {
         return this.mirror.key(key, os);
      }

      if (!this.typing()) {
         return false;
      } else if (key == dev.ossphone.os.Keys.BACKSPACE) {
         if (!this.typed.isEmpty()) {
            this.typed = this.typed.substring(0, this.typed.offsetByCodePoints(this.typed.length(), -1));
         }
      } else if (dev.ossphone.os.Keys.enter(key)) {
         java.util.List<Find> found = this.typed.isBlank() ? java.util.List.of() : find(this.typed);
         if (!found.isEmpty() && !found.get(0).page.equals("blur") && !found.get(0).page.equals("others")) {
            this.go(found.get(0).page, found.get(0).part);
         }
      } else {
         return false;
      }

      this.hits.bump();
      return true;
   }

   // ------------------------------------------------------------ light and dark

   private void lookPage(Graphics2D g, PhoneOS os) {
      this.header(g, os, "Appearance");
      int look = cfg().look();
      Ui.card(g, 146.0F, 392.0F, Ui.CARD);
      for (int i = 0; i < 2; i++) {
         float x = PhoneOS.W * 0.5F + (i == 0 ? -168.0F : 30.0F);
         this.sample(g, os, x, 172.0F, i == 1);
         Ui.center(g, os.fonts.regular(20.0F), Ui.LABEL, LOOK[i], x + 69.0F, 466.0F);
         float cx = x + 69.0F;
         boolean on = look == i;
         g.setStroke(new BasicStroke(2.0F));
         g.setColor(on ? Ui.BLUE : Ui.TERTIARY);
         Ellipse2D ring = new Ellipse2D.Float(cx - 14.0F, 482.0F, 28.0F, 28.0F);
         g.draw(ring);
         if (on) {
            g.fill(ring);
            g.setColor(Color.WHITE);
            g.setStroke(new BasicStroke(3.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            Path2D.Float p = new Path2D.Float();
            p.moveTo(cx - 6.0F, 496.5F);
            p.lineTo(cx - 1.5F, 501.0F);
            p.lineTo(cx + 6.5F, 491.0F);
            g.draw(p);
         }

         int which = i;
         this.hits.add(x - 20.0F, 156.0F, 178.0F, 370.0F, () -> cfg().setLook(which));
      }

      float y = 562.0F;
      Ui.card(g, y, Ui.ROW, Ui.CARD);
      Ui.row(g, os, y, null, null, "Automatic", null, false, false, false);
      Ui.toggle(g, PhoneOS.W - Ui.INSET - 84.0F, y + (Ui.ROW - 40.0F) * 0.5F, look == 2);
      this.hits.add(Ui.INSET, y, PhoneOS.W - Ui.INSET * 2.0F, Ui.ROW, () -> cfg().setLook(look == 2 ? (Ui.dark() ? 1 : 0) : 2));
      Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, "Light by day, dark at night in your world.", Ui.INSET + 18.0F, y + Ui.ROW + 32.0F);
   }

   /** A small phone with a list on it, as the apps look then. */
   private void sample(Graphics2D g, PhoneOS os, float x, float y, boolean dark) {
      Shape box = Ui.round(x, y, 138.0F, 262.0F, 22.0F);
      g.setColor(dark ? Color.BLACK : new Color(242, 242, 247));
      g.fill(box);
      Color ink = dark ? Color.WHITE : Color.BLACK;
      Ui.text(g, os.fonts.bold(17.0F), ink, "Messages", x + 14.0F, y + 46.0F);
      Color card = dark ? new Color(44, 44, 46) : Color.WHITE;
      Color[] dots = {Ui.BLUE, Ui.GREEN, Ui.ORANGE, Ui.PINK};
      for (int i = 0; i < 4; i++) {
         float ry = y + 60.0F + i * 46.0F;
         g.setColor(card);
         g.fill(Ui.round(x + 10.0F, ry, 118.0F, 38.0F, 10.0F));
         g.setColor(dots[i]);
         g.fill(new Ellipse2D.Float(x + 18.0F, ry + 9.0F, 20.0F, 20.0F));
         g.setColor(Ui.alpha(ink, 200));
         g.fill(Ui.round(x + 46.0F, ry + 10.0F, 46.0F + i * 7 % 13, 6.0F, 3.0F));
         g.setColor(Ui.alpha(ink, 80));
         g.fill(Ui.round(x + 46.0F, ry + 22.0F, 70.0F - i * 11 % 17, 6.0F, 3.0F));
      }

      g.setColor(Ui.SEPARATOR);
      g.setStroke(new BasicStroke(1.5F));
      g.draw(box);
   }

   // ------------------------------------------------------------ do not disturb

   private static final int CALLERS = 7;
   private int firstCaller;

   private static java.util.List<dev.ossphone.comms.CommsStore.Contact> contacts() {
      dev.ossphone.comms.CommsStore store = dev.ossphone.comms.Comms.get().store();
      return store == null ? java.util.List.of() : store.contacts();
   }

   private void quietPage(Graphics2D g, PhoneOS os) {
      int mode = cfg().quiet();
      this.choicePage(g, os, "Do Not Disturb", new String[]{"Off", "On", "Only in Fights"}, mode, i -> cfg().setQuiet(i));
      float y = 160.0F + Ui.ROW * 3.0F + 32.0F;
      String[] about = mode == 2 ? new String[]{"Turns on by itself near a boss and while you fight", "another player, and off soon after."}
         : new String[]{"Calls don't ring and messages stay silent. What", "came in shows once it is off again."};
      Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, about[0], Ui.INSET + 18.0F, y);
      Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, about[1], Ui.INSET + 18.0F, y + 24.0F);
      y += 74.0F;
      Ui.caption(g, os, "People who may call anyway", y, false);
      y += 14.0F;
      java.util.List<dev.ossphone.comms.CommsStore.Contact> people = contacts();
      if (people.isEmpty()) {
         Ui.card(g, y, Ui.ROW, Ui.CARD);
         Ui.text(g, os.fonts.regular(20.0F), Ui.SECONDARY, "People you add in Contacts show here.", Ui.INSET + 18.0F, y + 36.0F);
         return;
      }

      this.firstCaller = Math.max(0, Math.min(this.firstCaller, people.size() - CALLERS));
      int n = Math.min(CALLERS, people.size());
      Ui.card(g, y, Ui.ROW * n, Ui.CARD);
      for (int i = 0; i < n; i++) {
         dev.ossphone.comms.CommsStore.Contact c = people.get(this.firstCaller + i);
         java.util.UUID id = java.util.UUID.fromString(c.uuid);
         boolean may = cfg().mayCall(id);
         float ry = y + i * Ui.ROW;
         Ui.row(g, os, ry, Ui.GRAY, Icons.PERSON, Ui.fit(g, os.fonts.regular(22.0F), c.name, 280.0F), null, false, i < n - 1, false);
         Ui.toggle(g, PhoneOS.W - Ui.INSET - 84.0F, ry + (Ui.ROW - 40.0F) * 0.5F, may);
         this.hits.add(Ui.INSET, ry, PhoneOS.W - Ui.INSET * 2.0F, Ui.ROW, () -> cfg().setMayCall(id, !may));
      }

      if (people.size() > n) {
         Ui.center(g, os.fonts.regular(17.0F), Ui.SECONDARY, "Scroll for more", PhoneOS.W * 0.5F, y + Ui.ROW * n + 28.0F);
      }
   }

   private void header(Graphics2D g, PhoneOS os, String title) {
      Ui.back(g, os, "Settings", Ui.BLUE);
      Ui.center(g, os.fonts.semibold(22.0F), Ui.LABEL, title, PhoneOS.W * 0.5F, 102.0F);
      this.hits.add(0.0F, 66.0F, 200.0F, 58.0F, () -> {
         Device.get().askCallKey(null);
         if (this.mirrors()) {
            this.unmirror();
         } else {
            this.page = "main";
         }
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
      Ui.card(g, 600.0F, 110.0F, Ui.CARD);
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
      Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, "In a call this is the picture you send. How your", Ui.INSET + 18.0F, y + 62.0F);
      Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, "friend looks to you is set on their phone.", Ui.INSET + 18.0F, y + 86.0F);
   }

   private float levels(Graphics2D g, PhoneOS os, float y, String title, int selected, java.util.function.IntConsumer pick) {
      Ui.caption(g, os, title, y, false);
      y += 14.0F;
      Ui.card(g, y, Ui.ROW * QUALITY.length, Ui.CARD);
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
      Ui.card(g, y, Ui.ROW * options.length, Ui.CARD);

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
      Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, "and its screen only when you hold it out to them.", Ui.INSET + 18.0F, y + 24.0F);
      y += 72.0F;
      Ui.caption(g, os, "Whose screen I see", y, false);
      y += 14.0F;
      this.choices(g, os, y, SHOWN, cfg().looksAt(), i -> cfg().setLooksAt(i));
      y += Ui.ROW * 3.0F + 20.0F;
      Ui.card(g, y, Ui.ROW, Ui.CARD);
      this.keyRow(g, os, y, Ui.BLUE, Icons.HAND, "Show My Screen", "show", false);
   }

   private void lockPage(Graphics2D g, PhoneOS os) {
      this.header(g, os, "Screen Lock");
      float y = 160.0F;
      Ui.card(g, y, Ui.ROW * 2.0F, Ui.CARD);
      Ui.row(g, os, y, Ui.BLUE, Icons.LOCK, "Lock When Put Away", null, false, true, false);
      Ui.toggle(g, PhoneOS.W - Ui.INSET - 84.0F, y + (Ui.ROW - 40.0F) * 0.5F, cfg().locksAway());
      this.hits.add(Ui.INSET, y, PhoneOS.W - Ui.INSET * 2.0F, Ui.ROW, () -> cfg().setLocksAway(!cfg().locksAway()));
      this.keyRow(g, os, y + Ui.ROW, Ui.GRAY, Icons.LETTERS, "Lock Key", "lock", false);
      y += Ui.ROW * 2.0F + 32.0F;
      Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, "Click the button on the phone's right side:", Ui.INSET + 18.0F, y);
      Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, "the screen goes off, and on again.", Ui.INSET + 18.0F, y + 24.0F);
   }

   private static final String[] ALERTS = {"On Phone", "On Screen"};

   private void alertsPage(Graphics2D g, PhoneOS os) {
      this.choicePage(g, os, "Notifications", ALERTS, cfg().alerts(), i -> cfg().setAlerts(i));
      float y = 160.0F + Ui.ROW * 2.0F + 32.0F;
      boolean screen = cfg().alerts() == 1;
      Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, screen ? "Calls and messages show at the edge of the" : "Calls and messages show on the phone. It comes", Ui.INSET + 18.0F, y);
      Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, screen ? "game while the phone is put away." : "up by itself when someone calls.", Ui.INSET + 18.0F, y + 24.0F);
      y += 50.0F;
      Ui.card(g, y, Ui.ROW, Ui.CARD);
      Ui.row(g, os, y, Ui.RED, Icons.GRID, "Red Numbers on Icons", null, false, false, false);
      Ui.toggle(g, PhoneOS.W - Ui.INSET - 84.0F, y + (Ui.ROW - 40.0F) * 0.5F, cfg().badgesShown());
      this.hits.add(Ui.INSET, y, PhoneOS.W - Ui.INSET * 2.0F, Ui.ROW, () -> cfg().setBadgesShown(!cfg().badgesShown()));
      y += Ui.ROW + 42.0F;
      Ui.caption(g, os, "Keys", y, false);
      y += 14.0F;
      Ui.card(g, y, Ui.ROW * 3.0F, Ui.CARD);
      this.keyRow(g, os, y, Ui.GREEN, Icons.HANDSET, "Answer", "answer", true);
      this.keyRow(g, os, y + Ui.ROW, Ui.RED, Icons.HANDSET_DOWN, "Hang Up", "hangup", true);
      this.keyRow(g, os, y + Ui.ROW * 2.0F, Ui.BLUE, Icons.BUBBLE, "Reply to a New Message", "reply", false);
      boolean asked = Device.get().askedCallKey() != null;
      Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, asked ? "Press the key you want. Esc: no key." : "They work while you play, without the phone.", Ui.INSET + 18.0F, y + Ui.ROW * 3.0F + 32.0F);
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
         Ui.card(g, y, h, Ui.CARD);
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

   private static final Icons.Glyph GLOBE = (g, cx, cy, size, c) -> {
      float r = size * 0.44F;
      g.setColor(c);
      g.setStroke(new BasicStroke(size * 0.085F));
      g.draw(new Ellipse2D.Float(cx - r, cy - r, r * 2.0F, r * 2.0F));
      g.draw(new Ellipse2D.Float(cx - r * 0.45F, cy - r, r * 0.9F, r * 2.0F));
      g.draw(new java.awt.geom.Line2D.Float(cx - r, cy, cx + r, cy));
   };

   private static String language(String code) {
      return Lang.NAMES[Math.max(0, java.util.List.of(Lang.CODES).indexOf(code))];
   }

   private void languagePage(Graphics2D g, PhoneOS os) {
      this.header(g, os, "Language");
      String chosen = cfg().language();
      Ui.card(g, 146.0F, Ui.ROW, Ui.CARD);
      this.languageRow(g, os, 146.0F, "Same as Minecraft", "", chosen.isEmpty(), false);
      float y = 146.0F + Ui.ROW + 30.0F;
      Ui.card(g, y, Ui.ROW * Lang.CODES.length, Ui.CARD);
      for (int i = 0; i < Lang.CODES.length; i++) {
         this.languageRow(g, os, y + i * Ui.ROW, Lang.NAMES[i], Lang.CODES[i], Lang.CODES[i].equals(chosen), i < Lang.CODES.length - 1);
      }

      y += Ui.ROW * Lang.CODES.length + 34.0F;
      for (String line : Ui.lines(g, os.fonts.regular(17.0F), "For the menus of the phone. Messages, names and web pages stay as they are.", PhoneOS.W - Ui.INSET * 2.0F - 36.0F)) {
         Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, line, Ui.INSET + 18.0F, y);
         y += 24.0F;
      }
   }

   private void languageRow(Graphics2D g, PhoneOS os, float y, String name, String code, boolean on, boolean line) {
      Ui.row(g, os, y, null, null, name, null, false, line, false);
      if (on) {
         check(g, PhoneOS.W - Ui.INSET - 32.0F, y + Ui.ROW * 0.5F);
      }

      this.hits.add(Ui.INSET, y, PhoneOS.W - Ui.INSET * 2.0F, Ui.ROW, () -> cfg().setLanguage(code));
   }

   private void fontPage(Graphics2D g, PhoneOS os) {
      this.header(g, os, "Font");
      int chosen = safe(() -> cfg().font(), 0);
      float h = 226.0F;
      for (int i = 0; i < 2; i++) {
         float y = 146.0F + i * (h + 18.0F);
         int which = i;
         Ui.card(g, y, h, Ui.CARD);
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
      g.setColor(Ui.BLANK);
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
            g.setColor(Ui.CHOSEN);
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
            g.setColor(Ui.BLANK);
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
      Ui.card(g, ry, Ui.ROW * 2.0F, Ui.CARD);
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

   /** What the next tap does for sure: "apps" or "settings"; and until when. */
   private String sure = "";
   private long sureUntil;
   private boolean settingsReset;

   private void resetPage(Graphics2D g, PhoneOS os) {
      this.header(g, os, "Reset & Repair");
      dev.ossphone.web.Repair.State apps = dev.ossphone.web.Repair.state();
      String said = switch (apps) {
         case WORKING -> "Working…";
         case DONE -> "Done. Open the app again.";
         case IN_USE -> "Some files are in use. Restart the game, then try again.";
         default -> "";
      };
      float y = this.resetRow(g, os, 160.0F, "apps", "Repair Apps", said, () -> dev.ossphone.web.Repair.start(),
         "When TokTok, MeTube, Browser, Music or", "Translate don't work. You sign in there again.");
      this.resetRow(g, os, y, "settings", "Reset All Settings", this.settingsReset ? "Done" : "", () -> {
         cfg().reset();
         this.settingsReset = true;
      }, "Everything in Settings as it was at first.", "Messages, friends, photos and scores stay.");
      float top = PhoneOS.H - 190.0F;
      Ui.card(g, top, Ui.ROW, Ui.CARD);
      Ui.row(g, os, top, null, null, "Show the First Pages Again", null, true, false, false);
      this.hits.add(Ui.INSET, top, PhoneOS.W - Ui.INSET * 2.0F, Ui.ROW, () -> cfg().welcomeAgain());
   }

   private float resetRow(Graphics2D g, PhoneOS os, float y, String what, String title, String said, Runnable run, String line1, String line2) {
      boolean ask = this.sure.equals(what) && System.currentTimeMillis() < this.sureUntil;
      Ui.card(g, y, Ui.ROW, Ui.CARD);
      String t = Lang.t(ask ? "Tap again to confirm" : title);
      Ui.text(g, Ui.smaller(g, os.fonts.regular(22.0F), t, PhoneOS.W - Ui.INSET * 2.0F - 36.0F), Ui.RED, t, Ui.INSET + 18.0F, y + Ui.ROW * 0.5F + 8.0F);
      this.hits.add(Ui.INSET, y, PhoneOS.W - Ui.INSET * 2.0F, Ui.ROW, () -> {
         if (this.sure.equals(what) && System.currentTimeMillis() < this.sureUntil) {
            this.sure = "";
            run.run();
         } else {
            this.sure = what;
            this.sureUntil = System.currentTimeMillis() + 5000L;
         }
      });
      y += Ui.ROW + 32.0F;
      for (String line : new String[]{line1, line2, said}) {
         String l = Lang.t(line);
         if (!l.isEmpty()) {
            Ui.text(g, Ui.smaller(g, os.fonts.regular(17.0F), l, PhoneOS.W - Ui.INSET * 2.0F - 24.0F), line == said ? Ui.BLUE : Ui.SECONDARY, l, Ui.INSET + 18.0F, y);
         }

         y += 24.0F;
      }

      return y + 24.0F;
   }

   private void aboutPage(Graphics2D g, PhoneOS os) {
      this.header(g, os, "About");
      String[][] rows = {
         {"Name", "OSS Phone"}, {"Software Version", dev.ossphone.Updates.version()}, {"Model", "OSS Phone 6.1\""}, {"Owner", Device.get().world().player()},
         {"Apps", String.valueOf(os.appCount())}
      };
      float y = 160.0F;
      Ui.card(g, y, Ui.ROW * rows.length, Ui.CARD);

      for (int i = 0; i < rows.length; i++) {
         Ui.row(g, os, y + i * Ui.ROW, null, null, rows[i][0], rows[i][1], false, i < rows.length - 1, false);
      }

      y += Ui.ROW * rows.length;
      Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, "TokTok plays in Chrome or Edge on this PC.", Ui.INSET + 18.0F, y + 32.0F);
      y += 60.0F;
      String newer = dev.ossphone.Updates.newer();
      Ui.card(g, y, Ui.ROW * 2.0F, Ui.CARD);
      Ui.row(g, os, y, null, null, "Look for Updates", null, false, true, false);
      Ui.toggle(g, PhoneOS.W - Ui.INSET - 84.0F, y + (Ui.ROW - 40.0F) * 0.5F, cfg().updateCheck());
      this.hits.add(Ui.INSET, y, PhoneOS.W - Ui.INSET * 2.0F, Ui.ROW, () -> cfg().setUpdateCheck(!cfg().updateCheck()));
      y += Ui.ROW;
      String says = switch (dev.ossphone.Updates.state()) {
         case ASKING -> "Checking\u2026";
         case NEWEST -> "Up to date";
         case NEWER -> newer;
         case FAILED -> "No answer";
         default -> null;
      };
      Ui.row(g, os, y, null, null, newer == null ? "Check Now" : "Get the New Version", says, newer != null, false, false);
      this.hits.add(Ui.INSET, y, PhoneOS.W - Ui.INSET * 2.0F, Ui.ROW, () -> {
         if (newer == null) {
            dev.ossphone.Updates.ask();
         } else {
            Device.get().openLink(dev.ossphone.Updates.PAGE);
         }
      });
      Ui.lines(g, os.fonts.regular(17.0F), Ui.SECONDARY, "Looks at the list of releases on GitHub now and then. Nothing is downloaded by itself.", Ui.INSET + 18.0F, y + Ui.ROW + 32.0F, PhoneOS.W - Ui.INSET * 2.0F - 36.0F, 23.0F);
   }

   private long lookedAt;
   private long faultAfter;

   /** While the phone is on: what the player should hear of, wherever they are on it. */
   @Override
   public void background(PhoneOS os) {
      long now = System.currentTimeMillis();
      if (now - this.lookedAt < 1000L) {
         return;
      }

      this.lookedAt = now;
      String restored = dev.ossphone.Backup.restored();
      if (restored != null) {
         os.notify("settings", "Backup", restored);
      }

      dev.ossphone.Troubles.Trouble fault = now < this.faultAfter ? null : dev.ossphone.Troubles.get().fresh();
      if (fault != null && cfg().tellsFaults()) {
         // One note for all of a while: faults seldom come alone.
         this.faultAfter = now + 600_000L;
         os.notify("settings", fault.kind == dev.ossphone.Troubles.Kind.CRASH ? "The game crashed in the phone" : "The phone noted a problem", "Settings \u25b8 Phone Check \u25b8 Problems has a report to copy.");
      }

      dev.ossphone.Updates.tick();
      String newer = dev.ossphone.Updates.newer();
      if (newer != null && dev.ossphone.Updates.state() == dev.ossphone.Updates.State.NEWER && cfg().updateCheck() && cfg().tellOf(newer)) {
         os.notify("settings", Lang.f("OSS Phone {} is out", newer), "Settings \u25b8 About has the page to get it from.");
      }
   }

   @Override
   public boolean press(float x, float y, PhoneOS os) {
      WallpaperCrop crop = this.crop;
      if (crop != null) {
         return crop.press(x, y);
      }

      if (this.mirrors()) {
         return !(!this.mirror.shown() && this.hits.press(x, y)) && this.mirror.press(x, y, os);
      }

      if (this.page.equals("position") && this.holdPage.press(x, y)) {
         return true;
      }

      if (this.page.equals("angle") && this.anglePage.press(x, y)) {
         return true;
      }

      if (this.page.equals("sounds") && this.soundsPage.press(x, y)) {
         return true;
      }

      if (this.page.equals("main") && !this.searching) {
         // It may be the start of a pull: rows open when the finger is lifted.
         this.pressed = true;
         this.moved = false;
         this.pressX = x;
         this.pressY = y;
         this.lastY = y;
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
      } else if (this.mirrors()) {
         this.mirror.drag(x, y, os);
      } else if (this.pressed) {
         this.moved |= Math.hypot(x - this.pressX, y - this.pressY) > 9.0;
         if (this.moved) {
            this.mainScroll += this.lastY - y;
            this.hits.bump();
         }

         this.lastY = y;
      } else if (this.page.equals("sounds")) {
         this.soundsPage.drag(x);
      } else if (this.page.equals("angle")) {
         this.anglePage.drag(x, y);
      } else {
         this.holdPage.drag(x, y);
      }
   }

   @Override
   public void scroll(float x, float y, double amount, PhoneOS os) {
      WallpaperCrop crop = this.crop;
      if (crop != null) {
         crop.scroll(x, y, amount);
      } else if (this.mirrors()) {
         this.mirror.scroll(x, y, amount, os);
      } else if (this.page.equals("sounds")) {
         this.soundsPage.scroll(amount);
      } else if (this.page.equals("faults")) {
         this.faultsPage.scroll(amount);
      } else if (this.page.equals("main") && !this.searching) {
         this.mainScroll -= (float)amount * 60.0F;
         this.hits.bump();
      } else if (this.page.equals("quiet")) {
         this.firstCaller = Math.max(0, this.firstCaller - (int)Math.signum(amount));
         this.hits.bump();
      }
   }

   @Override
   public void release(float x, float y, PhoneOS os) {
      WallpaperCrop crop = this.crop;
      if (crop != null) {
         crop.release();
      }

      if (this.mirrors()) {
         this.mirror.release(x, y, os);
      }

      if (this.pressed) {
         this.pressed = false;
         if (!this.moved) {
            this.hits.press(this.pressX, this.pressY);
         }

         return;
      }

      this.holdPage.release();
      this.anglePage.release();
      this.soundsPage.release();
   }

   @Override
   public void rest() {
      java.util.Arrays.fill(this.thumbs, null);
      java.util.Arrays.fill(this.small, null);
      java.util.Arrays.fill(this.smallKey, Long.MIN_VALUE);
   }

   @Override
   public void closed() {
      this.mirror.hidden();
      this.mirror.closed();
      this.crop = null;
      this.pressed = false;
      this.holdPage.release();
      this.anglePage.release();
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

      if (this.mirrors()) {
         this.unmirror();
         return true;
      }

      if (this.page.equals("faults") && !this.searching) {
         this.page = "health";
         this.hits.bump();
         return true;
      }

      if (!this.page.equals("main")) {
         this.page = "main";
         this.hits.bump();
         return true;
      } else if (this.searching) {
         this.stopSearch();
         this.hits.bump();
         return true;
      } else {
         return false;
      }
   }

   /** From the real phone's screen back to the page it was opened from. */
   private void unmirror() {
      this.mirror.hidden();
      this.mirror.closed();
      this.page = "remote";
      this.hits.bump();
   }

   private boolean mirrors() {
      return this.page.equals("mirror");
   }

   @Override
   public void hidden() {
      this.mirror.hidden();
   }

   @Override
   public boolean moving() {
      return this.mirrors() && this.mirror.moving();
   }

   @Override
   public boolean landscape() {
      return this.mirrors() && this.mirror.landscape();
   }

   @Override
   public boolean drawsOwnStatusBar() {
      return this.mirrors() && this.mirror.drawsOwnStatusBar();
   }

   @Override
   public boolean pasted(String text, PhoneOS os) {
      return this.mirrors() ? this.mirror.pasted(text, os) : PhoneApp.super.pasted(text, os);
   }

   @Override
   public void opened(PhoneOS os) {
      this.page = "main";
      this.mainScroll = 0.0F;
      this.stopSearch();
   }

   @Override
   public boolean darkStatusBar() {
      return this.crop != null || this.mirrors() && this.mirror.darkStatusBar();
   }

   @Override
   public int stateHash() {
      WallpaperCrop crop = this.crop;
      return (this.mirrors() ? this.mirror.stateHash() * 127 : 0) + (crop == null ? 0 : crop.revision() * 509 + 1) + (this.hits.revision() * 31 + this.page.hashCode() + this.smallMade * 131) * 31 + (this.page.equals("icons") ? AppIcons.looks() : 0) + (this.page.equals("lock") ? java.util.Objects.hash(Device.get().callKey("lock"), Device.get().askedCallKey()) : 0) + (this.page.equals("alerts") ? java.util.Objects.hash(Device.get().callKey("answer"), Device.get().callKey("hangup"), Device.get().askedCallKey()) : 0) + (this.page.equals("sounds") ? this.soundsPage.stateHash() : 0) + (this.page.equals("position") ? this.holdPage.stateHash() : 0) + (this.page.equals("angle") ? this.anglePage.stateHash() : 0) + (this.typing() ? (int)(System.currentTimeMillis() / 530L) : 0) + (this.page.equals("quiet") ? contacts().size() * 17 : 0)
         + (this.page.equals("health") ? this.healthPage.stateHash() : this.page.equals("faults") ? this.faultsPage.stateHash() : this.page.equals("backup") ? this.backupPage.stateHash() : 0) + dev.ossphone.Updates.state().hashCode()
         + (this.page.equals("reset") ? java.util.Objects.hash(dev.ossphone.web.Repair.state(), this.settingsReset, System.currentTimeMillis() < this.sureUntil ? this.sure : "") : 0);
   }
}
