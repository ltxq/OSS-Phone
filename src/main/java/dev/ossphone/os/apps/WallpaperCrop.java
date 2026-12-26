package dev.ossphone.os.apps;

import dev.ossphone.os.Lang;
import dev.ossphone.OssConfig;
import dev.ossphone.OssPhone;
import dev.ossphone.camera.Looks;
import dev.ossphone.os.Hits;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.function.Consumer;

/** Which part of a picture becomes the wallpaper: it fills the screen as it will later; drag moves it, the wheel or the slider scales it. */
public final class WallpaperCrop {
   private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("H:mm", Locale.ENGLISH);
   private static final Lang.Dates DAY = new Lang.Dates("EEEE d MMMM");
   private static final String[] NAMES = {"Lock Screen", "Home Screen", "Both"};
   private static final double MOST = 6.0;
   private static final float BAR_X = 96.0F;
   private static final float BAR_W = PhoneOS.W - 2.0F * BAR_X;
   private static final float BAR_Y = 926.0F;
   private final Hits hits = new Hits();
   private final BufferedImage full;
   private final BufferedImage seen;
   /** 0 = the lock screen, 1 = the home screen, 2 = both, -1 = to be chosen here. */
   private final int where;
   private final Consumer<String> done;
   /** How much larger than just filling the screen, and which place of the picture (0 to 1) is in the middle. */
   private double zoom = 1.0;
   private double midX = 0.5;
   private double midY = 0.5;
   private boolean sliding;
   private boolean moving;
   private float lastX;
   private float lastY;
   private volatile boolean setting;

   /** Not on the render thread: a large picture takes a moment. {@code done} gets what happened, or null if nothing was set. */
   public WallpaperCrop(BufferedImage picture, int where, Consumer<String> done) {
      this.full = picture;
      this.where = where;
      this.done = done;
      float k = Math.min(1.0F, 1800.0F / Math.max(picture.getWidth(), picture.getHeight()));
      this.seen = Looks.scaled(picture, Math.max(1, Math.round(picture.getWidth() * k)), Math.max(1, Math.round(picture.getHeight() * k)));
   }

   /** Screen pixels for the whole width of the picture. */
   private double wide() {
      return this.full.getWidth() * this.scale();
   }

   private double high() {
      return this.full.getHeight() * this.scale();
   }

   private double scale() {
      return Math.max((double)PhoneOS.W / this.full.getWidth(), (double)PhoneOS.H / this.full.getHeight()) * this.zoom;
   }

   private void keepInside() {
      this.zoom = Math.max(1.0, Math.min(MOST, this.zoom));
      double x = Math.min(0.5, PhoneOS.W * 0.5 / this.wide());
      double y = Math.min(0.5, PhoneOS.H * 0.5 / this.high());
      this.midX = Math.max(x, Math.min(1.0 - x, this.midX));
      this.midY = Math.max(y, Math.min(1.0 - y, this.midY));
   }

   /** Scales so that what is at this place of the screen stays there. */
   private void zoomTo(double z, float x, float y) {
      double px = this.midX + (x - PhoneOS.W * 0.5) / this.wide();
      double py = this.midY + (y - PhoneOS.H * 0.5) / this.high();
      this.zoom = Math.max(1.0, Math.min(MOST, z));
      this.midX = px - (x - PhoneOS.W * 0.5) / this.wide();
      this.midY = py - (y - PhoneOS.H * 0.5) / this.high();
      this.keepInside();
      this.hits.bump();
   }

   /** The part of the picture that is on the screen: x, y, width, height in its pixels. */
   int[] part() {
      int w = Math.max(1, Math.min(this.full.getWidth(), (int)Math.round(PhoneOS.W / this.scale())));
      int h = Math.max(1, Math.min(this.full.getHeight(), (int)Math.round(PhoneOS.H / this.scale())));
      int x = (int)Math.round(this.midX * this.full.getWidth() - w * 0.5);
      int y = (int)Math.round(this.midY * this.full.getHeight() - h * 0.5);
      return new int[]{Math.max(0, Math.min(this.full.getWidth() - w, x)), Math.max(0, Math.min(this.full.getHeight() - h, y)), w, h};
   }

   public void render(Graphics2D g, PhoneOS os) {
      this.hits.clear();
      g.setColor(Color.BLACK);
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      int[] p = this.part();
      double k = (double)this.seen.getWidth() / this.full.getWidth();
      double kh = (double)this.seen.getHeight() / this.full.getHeight();
      g.drawImage(this.seen, 0, 0, PhoneOS.W, PhoneOS.H, (int)Math.round(p[0] * k), (int)Math.round(p[1] * kh), (int)Math.round((p[0] + p[2]) * k), (int)Math.round((p[1] + p[3]) * kh), null);
      g.setPaint(new GradientPaint(0.0F, 0.0F, new Color(0, 0, 0, 110), 0.0F, 200.0F, new Color(0, 0, 0, 0)));
      g.fillRect(0, 0, PhoneOS.W, 200);
      g.setPaint(new GradientPaint(0.0F, 820.0F, new Color(0, 0, 0, 0), 0.0F, 960.0F, new Color(0, 0, 0, 170)));
      g.fillRect(0, 820, PhoneOS.W, PhoneOS.H - 820);
      if (this.where != 1) {
         // Where the lock screen has its clock, to place the picture around it.
         LocalDateTime now = LocalDateTime.now();
         Color faint = new Color(255, 255, 255, 170);
         Ui.center(g, os.fonts.semibold(24.0F), faint, DAY.format(now), PhoneOS.W * 0.5F, 168.0F);
         Ui.center(g, os.fonts.bold(118.0F), faint, CLOCK.format(now), PhoneOS.W * 0.5F, 290.0F);
      }

      Ui.text(g, os.fonts.semibold(19.0F), Color.WHITE, "Cancel", 24.0F, 108.0F);
      Ui.center(g, os.fonts.semibold(19.0F), Color.WHITE, this.setting ? "Setting\u2026" : "Move and Scale", PhoneOS.W * 0.5F, 108.0F);
      this.hits.add(0.0F, 66.0F, 120.0F, 68.0F, () -> this.end(null));

      float at = BAR_X + BAR_W * (float)(Math.log(this.zoom) / Math.log(MOST));
      Ui.center(g, os.fonts.regular(26.0F), Color.WHITE, "\u2212", BAR_X - 36.0F, BAR_Y + 9.0F);
      Ui.center(g, os.fonts.regular(26.0F), Color.WHITE, "+", BAR_X + BAR_W + 36.0F, BAR_Y + 9.0F);
      this.hits.add(BAR_X - 62.0F, BAR_Y - 24.0F, 46.0F, 48.0F, () -> this.zoomTo(this.zoom / 1.25, PhoneOS.W * 0.5F, PhoneOS.H * 0.5F));
      this.hits.add(BAR_X + BAR_W + 16.0F, BAR_Y - 24.0F, 46.0F, 48.0F, () -> this.zoomTo(this.zoom * 1.25, PhoneOS.W * 0.5F, PhoneOS.H * 0.5F));
      g.setColor(new Color(255, 255, 255, 90));
      g.fill(Ui.round(BAR_X, BAR_Y - 2.5F, BAR_W, 5.0F, 2.5F));
      g.setColor(Color.WHITE);
      g.fill(Ui.round(BAR_X, BAR_Y - 2.5F, at - BAR_X, 5.0F, 2.5F));
      g.fill(new Ellipse2D.Float(at - 12.0F, BAR_Y - 12.0F, 24.0F, 24.0F));

      int n = this.where < 0 ? 3 : 1;
      float w = (PhoneOS.W - 56.0F - 12.0F * (n - 1)) / n;
      for (int i = 0; i < n; i++) {
         int target = n == 1 ? this.where : i;
         float x = 28.0F + i * (w + 12.0F);
         g.setColor(i == n - 1 ? Ui.BLUE_DARK : new Color(72, 72, 78, 235));
         g.fill(Ui.round(x, 964.0F, w, 50.0F, 25.0F));
         Ui.center(g, os.fonts.semibold(17.0F), Color.WHITE, n == 1 ? Lang.f("Set on {}", Lang.t(target == 2 ? "Both Screens" : NAMES[target])) : NAMES[target], x + w * 0.5F, 995.0F);
         this.hits.add(x, 960.0F, w, 58.0F, () -> this.set(target != 1, target != 0));
      }
   }

   private void end(String what) {
      if (!this.setting) {
         this.done.accept(what);
      }
   }

   private void set(boolean lock, boolean home) {
      if (this.setting) {
         return;
      }

      this.setting = true;
      int[] part = this.part();
      Thread.ofVirtual().start(() -> {
         String what;
         try {
            OssConfig.get().setCustomWallpaper(Looks.cut(this.full, part), lock, home);
            what = "Wallpaper Set";
         } catch (Exception | OutOfMemoryError e) {
            OssPhone.LOGGER.warn("Could not set the wallpaper", e);
            what = "Could not set";
         }

         this.done.accept(what);
      });
   }

   public boolean press(float x, float y) {
      this.lastX = x;
      this.lastY = y;
      this.sliding = !this.setting && Math.abs(y - BAR_Y) < 24.0F && x > BAR_X - 14.0F && x < BAR_X + BAR_W + 14.0F;
      if (this.sliding) {
         this.slide(x);
         return true;
      } else if (this.setting || this.hits.press(x, y)) {
         return false;
      }

      this.moving = true;
      return true;
   }

   private void slide(float x) {
      double part = Math.max(0.0, Math.min(1.0, (x - BAR_X) / BAR_W));
      this.zoomTo(Math.pow(MOST, part), PhoneOS.W * 0.5F, PhoneOS.H * 0.5F);
   }

   public void drag(float x, float y) {
      if (this.sliding) {
         this.slide(x);
      } else if (this.moving && !this.setting) {
         this.midX -= (x - this.lastX) / this.wide();
         this.midY -= (y - this.lastY) / this.high();
         this.keepInside();
         this.hits.bump();
      }

      this.lastX = x;
      this.lastY = y;
   }

   public void release() {
      this.sliding = false;
      this.moving = false;
   }

   public void scroll(float x, float y, double amount) {
      if (!this.setting) {
         this.zoomTo(this.zoom * Math.pow(1.12, Math.max(-5.0, Math.min(5.0, amount))), x, y);
      }
   }

   public int revision() {
      return this.hits.revision() * 2 + (this.setting ? 1 : 0);
   }
}
