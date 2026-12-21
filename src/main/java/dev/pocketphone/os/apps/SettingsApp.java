package dev.pocketphone.os.apps;

import dev.pocketphone.PocketConfig;
import dev.pocketphone.os.Device;
import dev.pocketphone.os.Hits;
import dev.pocketphone.os.Icons;
import dev.pocketphone.os.PhoneApp;
import dev.pocketphone.os.PhoneOS;
import dev.pocketphone.os.Ui;
import dev.pocketphone.os.Wallpapers;
import dev.pocketphone.tiktok.TikTokApp;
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
   private String page = "main";

   private static PocketConfig cfg() {
      return PocketConfig.get();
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
      g.setColor(PAGE_BG);
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      switch (this.page) {
         case "color" -> this.colorPage(g, os);
         case "hand" -> this.choicePage(g, os, "Hold Phone In", new String[]{"Off Hand (Automatic)", "Right Hand", "Left Hand"}, safe(() -> cfg().hand(), 0), i -> cfg().setHand(i));
         case "wallpaper" -> this.wallpaperPage(g, os);
         case "quality" -> this.choicePage(g, os, "Video Quality", QUALITY, safe(() -> cfg().tiktokQuality(), 2), i -> TikTokApp.get().setQuality(i));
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
      Ui.card(g, y, Ui.ROW * 3.0F, Color.WHITE);
      String color = PocketConfig.COLOR_NAMES[safe(() -> cfg().color(), 0)];
      String hand = new String[]{"Off Hand", "Right", "Left"}[safe(() -> cfg().hand(), 0)];
      String wall = Wallpapers.NAMES[safe(() -> cfg().wallpaper(), 0)];
      this.navRow(g, os, y, Ui.ORANGE, Icons.PALETTE, "Phone Color", color, "color", true);
      this.navRow(g, os, y + Ui.ROW, Ui.BLUE, Icons.HAND, "Hold Phone In", hand, "hand", true);
      this.navRow(g, os, y + Ui.ROW * 2.0F, Ui.TEAL, Icons.WALLPAPER, "Wallpaper", wall, "wallpaper", false);
      y += Ui.ROW * 3.0F + 36.0F;
      Ui.card(g, y, Ui.ROW, Color.WHITE);
      this.navRow(g, os, y, Ui.PINK, Icons.VIDEO, "TikTok Quality", QUALITY[safe(() -> cfg().tiktokQuality(), 2)], "quality", false);
      y += Ui.ROW + 36.0F;
      Ui.card(g, y, Ui.ROW, Color.WHITE);
      this.navRow(g, os, y, Ui.GRAY, Icons.INFO, "About", null, "about", false);
   }

   private void navRow(Graphics2D g, PhoneOS os, float y, Color icon, Icons.Glyph glyph, String title, String value, String target, boolean separator) {
      Ui.row(g, os, y, icon, glyph, title, value, true, separator, false);
      this.hits.add(Ui.INSET, y, PhoneOS.W - Ui.INSET * 2.0F, Ui.ROW, () -> this.page = target);
   }

   private void header(Graphics2D g, PhoneOS os, String title) {
      Ui.back(g, os, "Settings", Ui.BLUE);
      Ui.center(g, os.fonts.semibold(22.0F), Ui.LABEL, title, PhoneOS.W * 0.5F, 102.0F);
      this.hits.add(0.0F, 66.0F, 200.0F, 58.0F, () -> this.page = "main");
   }

   private void colorPage(Graphics2D g, PhoneOS os) {
      this.header(g, os, "Phone Color");
      int selected = safe(() -> cfg().color(), 0);
      // Back of the phone, as a preview.
      float pw = 170.0F;
      float ph = 350.0F;
      float px = (PhoneOS.W - pw) * 0.5F;
      float py = 160.0F;
      Color back = new Color(PocketConfig.swatch(selected));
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
      Ui.center(g, os.fonts.semibold(24.0F), Ui.LABEL, PocketConfig.COLOR_NAMES[selected], PhoneOS.W * 0.5F, 560.0F);
      Ui.card(g, 600.0F, 110.0F, Color.WHITE);
      int n = PocketConfig.COLOR_NAMES.length;
      float step = (PhoneOS.W - Ui.INSET * 2.0F) / n;

      for (int i = 0; i < n; i++) {
         float cx = Ui.INSET + step * (i + 0.5F);
         float cy = 655.0F;
         g.setColor(new Color(PocketConfig.swatch(i)));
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

   private void choicePage(Graphics2D g, PhoneOS os, String title, String[] options, int selected, java.util.function.IntConsumer pick) {
      this.header(g, os, title);
      float y = 160.0F;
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

      if (title.equals("Video Quality")) {
         Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, "Lower quality uses less CPU and network.", Ui.INSET + 18.0F, y + Ui.ROW * options.length + 32.0F);
      }
   }

   private static void check(Graphics2D g, float cx, float cy) {
      g.setColor(Ui.BLUE);
      g.setStroke(new BasicStroke(3.5F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      Path2D.Float p = new Path2D.Float();
      p.moveTo(cx - 10.0F, cy);
      p.lineTo(cx - 3.0F, cy + 8.0F);
      p.lineTo(cx + 11.0F, cy - 9.0F);
      g.draw(p);
   }

   private BufferedImage customThumb;
   private long customThumbStamp = -1L;

   private void wallpaperPage(Graphics2D g, PhoneOS os) {
      this.header(g, os, "Wallpaper");
      boolean custom = safe(() -> cfg().customWallpaper() ? 1 : 0, 0) == 1;
      int selected = custom ? 3 : safe(() -> cfg().wallpaper(), 0);
      float gap = 16.0F;
      float tw = (PhoneOS.W - gap * 5.0F) / 4.0F;
      float th = tw * PhoneOS.H / PhoneOS.W;
      long stamp = safe(() -> (int)(cfg().wallpaperStamp() % 1000000000L), 0);
      if (custom && stamp != this.customThumbStamp) {
         this.customThumbStamp = stamp;
         try {
            this.customThumb = Wallpapers.fit(javax.imageio.ImageIO.read(dev.pocketphone.PocketConfig.customWallpaperFile().toFile()), (int)tw, (int)th);
         } catch (Exception var14) {
            this.customThumb = null;
         }
      }

      float y = 170.0F;

      for (int i = 0; i < 4; i++) {
         float x = gap + i * (tw + gap);
         Shape box = Ui.round(x, y, tw, th, 18.0F);
         Shape old = g.getClip();
         g.clip(box);
         if (i < 3) {
            if (this.thumbs[i] == null) {
               this.thumbs[i] = Wallpapers.make(i, (int)tw, (int)th);
            }

            g.drawImage(this.thumbs[i], (int)x, (int)y, (int)tw, (int)th, null);
         } else if (custom && this.customThumb != null) {
            g.drawImage(this.customThumb, (int)x, (int)y, (int)tw, (int)th, null);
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

         Ui.center(g, os.fonts.regular(16.0F), Ui.LABEL, i < 3 ? Wallpapers.NAMES[i] : "Photo", x + tw * 0.5F, y + th + 32.0F);
         int index = i;
         this.hits.add(x, y, tw, th + 40.0F, () -> {
            if (index < 3) {
               cfg().setWallpaper(index);
            } else {
               this.pickFromComputer(os);
            }
         });
      }

      float ry = y + th + 70.0F;
      Ui.card(g, ry, Ui.ROW * 2.0F, Color.WHITE);
      Ui.row(g, os, ry, Ui.BLUE, Icons.PHOTO, "Choose from Photos", "", true, true, false);
      Ui.row(g, os, ry + Ui.ROW, Ui.TEAL, Icons.WALLPAPER, "Choose from Computer", "", true, false, false);
      this.hits.add(0.0F, ry, PhoneOS.W, Ui.ROW, () -> os.openApp("photos"));
      this.hits.add(0.0F, ry + Ui.ROW, PhoneOS.W, Ui.ROW, () -> this.pickFromComputer(os));
      Ui.text(g, os.fonts.regular(15.0F), Ui.SECONDARY, "In Photos, open a picture and tap Use as Wallpaper.", 34.0F, ry + Ui.ROW * 2.0F + 34.0F);
   }

   private void pickFromComputer(PhoneOS os) {
      Device.get().pickImage(path -> {
         try {
            BufferedImage img = javax.imageio.ImageIO.read(path.toFile());
            if (img == null) {
               os.notify("settings", "Wallpaper", "That file is not a picture.");
            } else {
               cfg().setCustomWallpaper(img);
               os.notify("settings", "Wallpaper", "Wallpaper set.");
            }
         } catch (Exception var3) {
            os.notify("settings", "Wallpaper", "Could not open that picture.");
         }
      });
   }

   private void aboutPage(Graphics2D g, PhoneOS os) {
      this.header(g, os, "About");
      String[][] rows = {
         {"Name", "Pocket Phone"}, {"Software Version", "0.2.0"}, {"Model", "Pocket Phone 6.1\""}, {"Owner", Device.get().world().player()},
         {"Apps", String.valueOf(os.optionalApps().stream().filter(e -> os.installed(e.id)).count() + 7)}
      };
      float y = 160.0F;
      Ui.card(g, y, Ui.ROW * rows.length, Color.WHITE);

      for (int i = 0; i < rows.length; i++) {
         Ui.row(g, os, y + i * Ui.ROW, null, null, rows[i][0], rows[i][1], false, i < rows.length - 1, false);
      }

      Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, "TikTok plays in Chrome or Edge on this PC.", Ui.INSET + 18.0F, y + Ui.ROW * rows.length + 32.0F);
   }

   @Override
   public boolean press(float x, float y, PhoneOS os) {
      this.hits.press(x, y);
      return false;
   }

   @Override
   public boolean back(PhoneOS os) {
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
   public int stateHash() {
      return this.hits.revision() * 31 + this.page.hashCode();
   }
}
