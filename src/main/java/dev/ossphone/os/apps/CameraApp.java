package dev.ossphone.os.apps;

import dev.ossphone.camera.Clips;
import dev.ossphone.camera.Looks;
import dev.ossphone.camera.Scaler;
import dev.ossphone.comms.Pictures;
import dev.ossphone.os.Device;
import dev.ossphone.os.Hits;
import dev.ossphone.os.Icons;
import dev.ossphone.os.Keys;
import dev.ossphone.os.PhoneApp;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.PhotoRoll;
import dev.ossphone.os.Ui;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.UnaryOperator;
import javax.imageio.ImageIO;

/**
 * Viewfinder of the game view. Photos (one, or many while the shutter is held), portraits with a blurred background,
 * panoramas, videos and time-lapses, all without the phone and the HUD, saved to the screenshots folder.
 */
public final class CameraApp implements PhoneApp {
   private enum Mode {
      LAPSE("TIME-LAPSE", 5.0F), VIDEO("VIDEO", 5.0F), PHOTO("PHOTO", 10.0F), PORTRAIT("PORTRAIT", 3.0F), PANO("PANO", 1.0F);

      final String title;
      final float most;

      Mode(String title, float most) {
         this.title = title;
         this.most = most;
      }

      boolean film() {
         return this == LAPSE || this == VIDEO;
      }
   }

   private static final float VIEW_Y = 150.0F;
   private static final float VIEW_H = 682.0F;
   private static final float SHUTTER_Y = 960.0F;
   private static final float FRONT_MOST = 3.0F;
   private static final int[] TIMES = {0, 3, 10};
   /** Holding the shutter this long begins taking many. */
   private static final long HOLD_MS = 350L;
   private static final long BURST_GAP_MS = 120L;
   private static final int BURST_MOST = 30;
   /** Pictures taken but not saved yet. */
   private static final int BURST_WAITING = 5;
   private static final Color RED = new Color(255, 59, 48);
   private static final ExecutorService SAVER = Executors.newSingleThreadExecutor(r -> {
      Thread t = new Thread(r, "ossphone-burst");
      t.setDaemon(true);
      return t;
   });
   /**
    * Sideways (top of the phone to the right): the controls stay at the phone's bottom end like a real camera, a
    * column on the left next to the home bar; the picture fills the rest.
    */
   private static final float LAND_VIEW_W = PhoneOS.LW - 150.0F;
   /** Where the picture starts (the controls column is left of it). */
   private static final float LAND_VIEW_X = PhoneOS.LW - LAND_VIEW_W;
   private final Hits hits = new Hits();
   private Mode mode = Mode.PHOTO;
   private float modeShift = Float.NaN;
   private volatile float zoom = 1.0F;
   private float zoomTo = 1.0F;
   private int flash = Device.FLASH_OFF;
   private int timer;
   private boolean hdr;
   private boolean stamp;
   /** Videos get the player's voice too. Off each time the game starts. */
   private boolean mic;
   private int filter;
   private boolean choosing;
   /** When the countdown ends, or 0. */
   private long shootAt;
   private int counted;
   private long holdSince;
   private boolean burst;
   private int burstTaken;
   private volatile long burstLast;
   private final AtomicInteger burstWaiting = new AtomicInteger();
   private volatile long flashAt;
   private boolean busy;
   private volatile BufferedImage lastPhoto;
   private volatile String message;
   private volatile long messageAt;
   /** Front camera (selfie): the game switches to the front view while it is on. */
   private boolean front;
   private volatile boolean land;
   private long openedAt;
   // The picture on the screen, worked out once for each frame that comes.
   private BufferedImage shownOf;
   private int shownHow;
   private BufferedImage shown;
   private BufferedImage[] samples;
   private long samplesAt;

   @Override
   public boolean landscape() {
      return true;
   }

   private boolean recording() {
      return Clips.get().state() == Clips.State.RECORDING;
   }

   private boolean saving() {
      return Clips.get().state() == Clips.State.SAVING;
   }

   private float most() {
      return this.front ? Math.min(FRONT_MOST, this.mode.most) : this.mode.most;
   }

   // ------------------------------------------------------------ the picture

   /** What the settings make of a picture, fixed as they are now. */
   private UnaryOperator<BufferedImage> look(boolean video) {
      boolean light = this.hdr && !video;
      int f = this.filter;
      boolean write = this.stamp;
      Device.World at = Device.get().world();
      return img -> {
         BufferedImage out = light ? Looks.hdr(img) : img;
         out = Looks.filter(out, f, Looks.Light.NONE);
         if (write) {
            if (out == img) {
               out = Looks.cut(img, new int[]{0, 0, img.getWidth(), img.getHeight()});
            }

            // A video goes from place to place.
            Looks.stamp(out, video ? Device.get().world() : at);
         }

         return out;
      };
   }

   private long drawnAt;

   private void picture(Graphics2D g, int x, int y, int w, int h) {
      this.zoomTo = Math.max(1.0F, Math.min(this.most(), this.zoomTo));
      long drawn = System.nanoTime();
      // As fast however often it is drawn.
      this.zoom += (this.zoomTo - this.zoom) * (1.0F - (float)Math.pow(0.65, Math.min(0.2, (drawn - this.drawnAt) / 1.0E9) * 20.0));
      this.drawnAt = drawn;
      if (Math.abs(this.zoomTo - this.zoom) < 0.01F) {
         this.zoom = this.zoomTo;
      }

      if (this.front) {
         Device.get().requestSelfie();
      }

      float z = this.zoom;
      BufferedImage view = Device.get().viewfinder(z);
      if (view == null) {
         return;
      }

      boolean mirror = this.front && Device.get().selfieActive();
      dev.ossphone.camera.Lens.Depth depth = this.mode == Mode.PORTRAIT ? Device.get().depth() : null;
      // As many pixels as it has on the screen: then it is made smaller only once.
      java.awt.geom.AffineTransform t = g.getTransform();
      double k = t.getShearX() == 0.0 ? Math.max(0.5, Math.min(4.0, Math.abs(t.getScaleX()))) : 1.0;
      int pw = (int)Math.round(w * k);
      int ph = (int)Math.round(h * k);
      int how = Arrays.hashCode(new Object[]{z, this.filter, this.hdr && !this.mode.film(), this.mode == Mode.PORTRAIT, pw, ph});
      if (view != this.shownOf || how != this.shownHow) {
         int[] part = Looks.middle(view.getWidth(), view.getHeight(), (float)w / h, z);
         BufferedImage img = Looks.cut(view, part, pw, ph);
         if (this.mode == Mode.PORTRAIT) {
            img = Looks.portrait(img, depth, Looks.share(part, view.getWidth(), view.getHeight()));
         }

         if (this.choosing && System.currentTimeMillis() - this.samplesAt > 400L) {
            this.samplesAt = System.currentTimeMillis();
            BufferedImage few = Looks.scaled(Looks.cut(img, Looks.middle(pw, ph, 50.0F / 66.0F, 1.0F)), 50, 66);
            BufferedImage[] all = new BufferedImage[Looks.FILTERS.length];
            for (int i = 0; i < all.length; i++) {
               all[i] = Looks.filter(few, i, Looks.Light.NONE);
            }

            this.samples = all;
         }

         if (this.hdr && !this.mode.film()) {
            img = Looks.hdr(img);
         }

         this.shown = Looks.filter(img, this.filter, Looks.Light.NONE);
         this.shownOf = view;
         this.shownHow = how;
      }

      if (mirror) {
         // Front cameras show a mirror image, like looking in a mirror.
         Scaler.draw(g, this.shown, x + w, y, x, y + h, 0, 0, this.shown.getWidth(), this.shown.getHeight());
      } else {
         Scaler.draw(g, this.shown, x, y, x + w, y + h, 0, 0, this.shown.getWidth(), this.shown.getHeight());
      }

      if (this.stamp) {
         Graphics2D on = (Graphics2D)g.create();
         on.translate(x, y);
         Looks.stamp(on, h, Math.min(w, h) / 512.0F, Device.get().world());
         on.dispose();
      }
   }

   /** Thin lines, the countdown, the flash of the shutter and what there is to say. */
   private void over(Graphics2D g, PhoneOS os, int x, int y, int w, int h) {
      g.setColor(new Color(255, 255, 255, 50));
      if (this.mode == Mode.PANO) {
         // What of the view gets into a panorama.
         g.setColor(new Color(0, 0, 0, 120));
         g.fillRect(x, y, w, h / 5);
         g.fillRect(x, y + h - h / 5, w, h / 5);
         g.setColor(new Color(255, 255, 255, 120));
         g.fillRect(x + 20, y + h / 2, w - 40, 1);
      } else {
         for (int i = 1; i < 3; i++) {
            g.fillRect(x + w * i / 3, y, 1, h);
            g.fillRect(x, y + h * i / 3, w, 1);
         }
      }

      long now = System.currentTimeMillis();
      if (this.shootAt > 0L) {
         int left = (int)Math.ceil((this.shootAt - now) / 1000.0);
         Ui.center(g, os.fonts.bold(170.0F), new Color(0, 0, 0, 90), "" + Math.max(1, left), x + w * 0.5F + 3.0F, y + h * 0.5F + 63.0F);
         Ui.center(g, os.fonts.bold(170.0F), Color.WHITE, "" + Math.max(1, left), x + w * 0.5F, y + h * 0.5F + 60.0F);
      }

      long since = now - this.flashAt;
      if (since < 220L) {
         g.setColor(new Color(0, 0, 0, (int)(255 * (1.0F - since / 220.0F))));
         g.fillRect(x, y, w, h);
      }

      String msg = null;
      if (this.burst) {
         msg = this.burstTaken + "";
      } else if (this.saving()) {
         msg = "Saving\u2026";
      } else if (Clips.get().message() != null) {
         msg = Clips.get().message();
      } else if (this.message != null && now - this.messageAt < 2500L) {
         msg = this.message;
      } else if (now - this.openedAt < 3500L) {
         // How to aim, shown briefly when the camera opens.
         msg = "Hold left click to aim  \u2022  Right click to shoot";
      }

      if (msg != null) {
         Font f = os.fonts.semibold(this.burst ? 24.0F : 16.0F);
         float tw = Ui.width(g, f, msg) + 36.0F;
         float ty = this.land ? y + 76.0F : y + 20.0F;
         g.setColor(new Color(0, 0, 0, 160));
         g.fill(Ui.round(x + (w - tw) * 0.5F, ty, tw, 40.0F, 20.0F));
         Ui.center(g, f, Color.WHITE, msg, x + w * 0.5F, ty + (this.burst ? 29.0F : 26.0F));
      }
   }

   // ------------------------------------------------------------ controls

   private void tools(Graphics2D g, PhoneOS os, float x, float y, float step) {
      boolean film = this.mode.film();
      if (this.mode == Mode.PHOTO || this.mode == Mode.PORTRAIT) {
         Color c = this.flash == Device.FLASH_OFF ? Color.WHITE : Ui.YELLOW;
         bolt(g, os, x, y, c, this.flash);
         this.tool(x, y, () -> {
            this.flash = (this.flash + 1) % 3;
            this.say(this.flash == Device.FLASH_OFF ? "Flash Off" : this.flash == Device.FLASH_AUTO ? "Flash Auto" : "Flash On");
         });
      }

      if (this.mode == Mode.VIDEO) {
         this.micButton(g, x, y);
      }

      x += step;
      this.clock(g, os, x, y);
      this.tool(x, y, () -> {
         this.timer = (this.timer + 1) % TIMES.length;
         this.shootAt = 0L;
         this.say(this.timer == 0 ? "Timer Off" : "Timer " + TIMES[this.timer] + "s");
      });
      x += step;
      if (!film) {
         Ui.center(g, os.fonts.semibold(16.0F), this.hdr ? Ui.YELLOW : Color.WHITE, "HDR", x, y + 6.0F);
         this.tool(x, y, () -> {
            this.hdr = !this.hdr;
            this.say(this.hdr ? "HDR On" : "HDR Off");
         });
      }

      x += step;
      pin(g, x, y, this.stamp ? Ui.YELLOW : Color.WHITE);
      this.tool(x, y, () -> {
         this.stamp = !this.stamp;
         this.say(this.stamp ? "Place and time on the picture" : "No place and time");
      });
      x += step;
      Color c = this.filter != 0 || this.choosing ? Ui.YELLOW : Color.WHITE;
      g.setColor(c);
      g.setStroke(new BasicStroke(2.2F));
      for (int k = 0; k < 3; k++) {
         double a = Math.toRadians(-90 + 120 * k);
         g.draw(new Ellipse2D.Float((float)(x + Math.cos(a) * 6.5) - 8.5F, (float)(y + Math.sin(a) * 6.5) - 8.5F, 17.0F, 17.0F));
      }

      this.tool(x, y, () -> this.choosing = !this.choosing);
   }

   /** The microphone: crossed out while a video gets only the game's sound, red while it hears the player. */
   private void micButton(Graphics2D g, float x, float y) {
      boolean on = this.recording() ? Clips.get().mic() : this.mic;
      Color c = !on ? Color.WHITE : this.recording() ? RED : Ui.YELLOW;
      Icons.MIC.draw(g, x, y, 28.0F, c);
      if (!on) {
         g.setStroke(new BasicStroke(6.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
         g.setColor(new Color(0, 0, 0, 200));
         g.draw(new Line2D.Float(x - 11.0F, y - 12.0F, x + 11.0F, y + 12.0F));
         g.setStroke(new BasicStroke(2.6F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
         g.setColor(c);
         g.draw(new Line2D.Float(x - 11.0F, y - 12.0F, x + 11.0F, y + 12.0F));
      }

      this.tool(x, y, () -> {
         this.mic = !on;
         Clips.get().mic(this.mic);
         this.say(this.mic ? "Microphone On" : "Microphone Off");
      });
   }

   private void tool(float x, float y, Runnable action) {
      this.hits.add(x - 24.0F, y - 24.0F, 48.0F, 48.0F, action);
   }

   private static void bolt(Graphics2D g, PhoneOS os, float x, float y, Color c, int state) {
      g.setColor(c);
      g.setStroke(new BasicStroke(2.4F));
      g.draw(new Ellipse2D.Float(x - 19.0F, y - 19.0F, 38.0F, 38.0F));
      Path2D.Float b = new Path2D.Float();
      b.moveTo(x + 3.0F, y - 13.0F);
      b.lineTo(x - 7.0F, y + 2.0F);
      b.lineTo(x, y + 2.0F);
      b.lineTo(x - 3.0F, y + 13.0F);
      b.lineTo(x + 8.0F, y - 3.0F);
      b.lineTo(x + 1.0F, y - 3.0F);
      b.closePath();
      g.fill(b);
      if (state == Device.FLASH_OFF) {
         g.draw(new Line2D.Float(x - 12.0F, y - 12.0F, x + 12.0F, y + 12.0F));
      } else if (state == Device.FLASH_AUTO) {
         g.setColor(Color.BLACK);
         g.fill(new Ellipse2D.Float(x + 7.0F, y + 5.0F, 18.0F, 18.0F));
         Ui.center(g, os.fonts.bold(14.0F), c, "A", x + 16.0F, y + 19.0F);
      }
   }

   private void clock(Graphics2D g, PhoneOS os, float x, float y) {
      Color c = this.timer == 0 ? Color.WHITE : Ui.YELLOW;
      g.setColor(c);
      g.setStroke(new BasicStroke(2.4F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.draw(new Ellipse2D.Float(x - 14.0F, y - 12.0F, 28.0F, 28.0F));
      g.draw(new Line2D.Float(x - 4.0F, y - 17.0F, x + 4.0F, y - 17.0F));
      if (this.timer == 0) {
         g.draw(new Line2D.Float(x, y + 2.0F, x, y - 5.0F));
         g.draw(new Line2D.Float(x, y + 2.0F, x + 5.0F, y + 2.0F));
      } else {
         Ui.center(g, os.fonts.bold(15.0F), c, "" + TIMES[this.timer], x, y + 7.5F);
      }
   }

   private static void pin(Graphics2D g, float x, float y, Color c) {
      g.setColor(c);
      g.setStroke(new BasicStroke(2.4F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      Path2D.Float p = new Path2D.Float();
      p.moveTo(x, y + 17.0F);
      p.curveTo(x - 6.0F, y + 8.0F, x - 12.0F, y + 3.0F, x - 12.0F, y - 4.0F);
      p.curveTo(x - 12.0F, y - 20.0F, x + 12.0F, y - 20.0F, x + 12.0F, y - 4.0F);
      p.curveTo(x + 12.0F, y + 3.0F, x + 6.0F, y + 8.0F, x, y + 17.0F);
      g.draw(p);
      g.fill(new Ellipse2D.Float(x - 4.0F, y - 9.0F, 8.0F, 8.0F));
   }

   private void zoomPills(Graphics2D g, PhoneOS os, float cx, float y) {
      if (this.mode == Mode.PANO) {
         return;
      }

      float most = this.most();
      float[] stops = most >= 10.0F ? new float[]{1.0F, 2.0F, 5.0F, 10.0F} : most >= 5.0F ? new float[]{1.0F, 2.0F, 5.0F} : new float[]{1.0F, 2.0F, 3.0F};
      float w = stops.length * 50.0F;
      // Beside what is written on the picture.
      float x = this.stamp ? (this.land ? cx : PhoneOS.W - 14.0F - w) : cx - w * 0.5F;
      g.setColor(new Color(0, 0, 0, 90));
      g.fill(Ui.round(x, y, w, 48.0F, 24.0F));
      int on = 0;
      for (int i = 0; i < stops.length; i++) {
         if (this.zoomTo >= stops[i] - 0.01F) {
            on = i;
         }
      }

      for (int i = 0; i < stops.length; i++) {
         float px = x + 25.0F + i * 50.0F;
         boolean now = i == on;
         float r = now ? 20.0F : 15.0F;
         g.setColor(new Color(0, 0, 0, now ? 150 : 70));
         g.fill(new Ellipse2D.Float(px - r, y + 24.0F - r, r * 2.0F, r * 2.0F));
         String text = now ? brief(this.zoomTo) + "\u00d7" : brief(stops[i]);
         Ui.center(g, os.fonts.semibold(14.0F), now ? Ui.YELLOW : Color.WHITE, text, px, y + 29.0F);
         float to = stops[i];
         this.hits.add(px - 25.0F, y, 50.0F, 48.0F, () -> this.zoomTo = to);
      }
   }

   private static String brief(float v) {
      return Math.abs(v - Math.round(v)) < 0.05F ? "" + Math.round(v) : String.format(java.util.Locale.ROOT, "%.1f", v);
   }

   private void filters(Graphics2D g, PhoneOS os, float cx, float y) {
      if (!this.choosing) {
         return;
      }

      int n = Looks.FILTERS.length;
      float w = n * 55.0F + 5.0F;
      float x = cx - w * 0.5F;
      g.setColor(new Color(0, 0, 0, 130));
      g.fill(Ui.round(x, y, w, 96.0F, 14.0F));
      this.hits.add(x, y, w, 96.0F, () -> {
      });
      for (int i = 0; i < n; i++) {
         float px = x + 5.0F + i * 55.0F;
         if (i == this.filter) {
            g.setColor(Ui.YELLOW);
            g.fill(Ui.round(px - 2.5F, y + 4.5F, 55.0F, 71.0F, 9.0F));
         }

         BufferedImage[] s = this.samples;
         if (s != null) {
            Shape old = g.getClip();
            g.clip(Ui.round(px, y + 7.0F, 50.0F, 66.0F, 7.0F));
            g.drawImage(s[i], (int)px, (int)y + 7, 50, 66, null);
            g.setClip(old);
         }

         Ui.center(g, os.fonts.semibold(11.0F), i == this.filter ? Ui.YELLOW : Color.WHITE, Looks.FILTERS[i], px + 25.0F, y + 89.0F);
         int index = i;
         this.hits.add(px - 2.0F, y, 55.0F, 96.0F, () -> this.filter = index);
      }
   }

   @Override
   public int hover(float mx, float my) {
      return overShutter(mx, my, PhoneOS.W * 0.5F, SHUTTER_Y) || overShutter(mx, my, 100.0F, PhoneOS.LH * 0.5F) ? 1 : 0;
   }

   private static boolean overShutter(float mx, float my, float cx, float cy) {
      return mx > cx - 46.0F && mx < cx + 46.0F && my > cy - 46.0F && my < cy + 46.0F;
   }

   private void shutter(Graphics2D g, float cx, float cy, float mx, float my) {
      boolean over = overShutter(mx, my, cx, cy);
      boolean down = this.busy || this.holdSince > 0L || over;
      g.setColor(this.saving() ? Ui.GRAY : Color.WHITE);
      g.setStroke(new BasicStroke(5.0F));
      g.draw(new Ellipse2D.Float(cx - 42.0F, cy - 42.0F, 84.0F, 84.0F));
      float r = down ? 31.0F : 35.0F;
      if (this.mode.film()) {
         g.setColor(this.saving() ? new Color(120, 50, 46) : RED);
         if (this.recording()) {
            g.fill(Ui.round(cx - 17.0F, cy - 17.0F, 34.0F, 34.0F, 9.0F));
         } else {
            g.fill(new Ellipse2D.Float(cx - r, cy - r, r * 2.0F, r * 2.0F));
         }
      } else {
         g.setColor(down ? new Color(225, 225, 225) : Color.WHITE);
         g.fill(new Ellipse2D.Float(cx - r, cy - r, r * 2.0F, r * 2.0F));
         if (this.mode == Mode.PANO) {
            g.setColor(new Color(40, 40, 42));
            g.setStroke(new BasicStroke(4.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(new Line2D.Float(cx - 14.0F, cy, cx + 14.0F, cy));
            g.draw(new Line2D.Float(cx + 6.0F, cy - 8.0F, cx + 14.0F, cy));
            g.draw(new Line2D.Float(cx + 6.0F, cy + 8.0F, cx + 14.0F, cy));
         }
      }
   }

   private void lastPhoto(Graphics2D g, PhoneOS os, float x, float y) {
      BufferedImage t = Clips.get().takeThumb();
      if (t != null) {
         this.lastPhoto = square(t);
      }

      Shape thumb = Ui.round(x, y, 60.0F, 60.0F, 10.0F);
      g.setColor(new Color(40, 40, 42));
      g.fill(thumb);
      BufferedImage last = this.lastPhoto;
      if (last != null) {
         Shape old = g.getClip();
         g.clip(thumb);
         g.drawImage(last, (int)x, (int)y, 60, 60, null);
         g.setClip(old);
      }

      if (!this.recording()) {
         this.hits.add(x, y, 60.0F, 60.0F, () -> os.openApp("photos"));
      }
   }

   private void flip(Graphics2D g, float x, float y) {
      if (this.mode == Mode.PANO || this.recording()) {
         return;
      }

      g.setColor(this.front ? new Color(70, 70, 74) : new Color(40, 40, 42));
      g.fill(new Ellipse2D.Float(x, y, 60.0F, 60.0F));
      Icons.FLIP.draw(g, x + 30.0F, y + 30.0F, 32.0F, Color.WHITE);
      this.hits.add(x, y, 60.0F, 60.0F, () -> {
         this.front = !this.front;
         this.zoomTo = 1.0F;
         this.zoom = 1.0F;
      });
   }

   private void recordingTime(Graphics2D g, PhoneOS os, float cx, float y) {
      Clips c = Clips.get();
      int s = (int)(c.recordingFor() / 1000L);
      String text = s / 60 + ":" + String.format("%02d", s % 60);
      if (c.lapse()) {
         text += "  \u2192  " + String.format(java.util.Locale.ROOT, "%.1f s", c.secs());
      }

      Font f = os.fonts.semibold(18.0F);
      float w = Ui.width(g, f, text) + 28.0F;
      g.setColor(RED);
      g.fill(Ui.round(cx - w * 0.5F, y - 17.0F, w, 34.0F, 9.0F));
      Ui.center(g, f, Color.WHITE, text, cx, y + 6.0F);
   }

   private void pick(Mode m) {
      if (this.recording() || this.saving()) {
         return;
      }

      this.mode = m;
      this.shootAt = 0L;
      if (m == Mode.PANO) {
         this.front = false;
      }

      if (m == Mode.VIDEO) {
         this.say("Records the sounds of the game too");
      } else if (m == Mode.LAPSE) {
         this.say("Everything 12 times as fast");
      } else if (m == Mode.PANO) {
         this.say("The phone turns by itself");
      } else {
         this.message = null;
      }
   }

   // ------------------------------------------------------------ drawing

   @Override
   public void render(Graphics2D g, float mx, float my, PhoneOS os) {
      this.land = os.landscapeLayout();
      this.hits.clear();
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      this.step();
      if (this.land) {
         this.renderLandscape(g, mx, my, os);
      } else {
         this.renderPortrait(g, mx, my, os);
      }
   }

   private void renderPortrait(Graphics2D g, float mx, float my, PhoneOS os) {
      Device.get().photoAspect(0.75F);
      g.setColor(Color.BLACK);
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      this.picture(g, 0, (int)VIEW_Y, PhoneOS.W, (int)VIEW_H);
      this.over(g, os, 0, (int)VIEW_Y, PhoneOS.W, (int)VIEW_H);
      if (this.recording()) {
         this.recordingTime(g, os, PhoneOS.W * 0.5F, 104.0F);
         if (!Clips.get().lapse()) {
            this.micButton(g, 48.0F, 104.0F);
         }
      } else {
         this.tools(g, os, 48.0F, 104.0F, 104.0F);
         this.modes(g, os);
      }

      this.zoomPills(g, os, PhoneOS.W * 0.5F, VIEW_Y + VIEW_H - 66.0F);
      this.filters(g, os, PhoneOS.W * 0.5F, VIEW_Y + VIEW_H - (this.stamp ? 192.0F : 174.0F));
      this.shutter(g, PhoneOS.W * 0.5F, SHUTTER_Y, mx, my);
      this.lastPhoto(g, os, 48.0F, SHUTTER_Y - 30.0F);
      this.flip(g, PhoneOS.W - 108.0F, SHUTTER_Y - 30.0F);
   }

   /** The chosen one is in the middle; the others move along with it. */
   private void modes(Graphics2D g, PhoneOS os) {
      Font f = os.fonts.semibold(16.0F);
      Mode[] all = Mode.values();
      float[] at = new float[all.length];
      float x = 0.0F;
      float to = 0.0F;
      for (int i = 0; i < all.length; i++) {
         float w = Ui.width(g, f, all[i].title);
         at[i] = x + w * 0.5F;
         if (all[i] == this.mode) {
            to = at[i];
         }

         x += w + 28.0F;
      }

      this.modeShift = Float.isNaN(this.modeShift) ? to : this.modeShift + (to - this.modeShift) * 0.4F;
      for (int i = 0; i < all.length; i++) {
         float cx = PhoneOS.W * 0.5F + at[i] - this.modeShift;
         Ui.center(g, f, all[i] == this.mode ? Ui.YELLOW : Color.WHITE, all[i].title, cx, 872.0F);
         float w = Ui.width(g, f, all[i].title) + 26.0F;
         Mode m = all[i];
         this.hits.add(cx - w * 0.5F, 844.0F, w, 46.0F, () -> this.pick(m));
      }
   }

   private void renderLandscape(Graphics2D g, float mx, float my, PhoneOS os) {
      Device.get().photoAspect(LAND_VIEW_W / PhoneOS.LH);
      g.setColor(Color.BLACK);
      g.fillRect(0, 0, (int)PhoneOS.LW, (int)PhoneOS.LH);
      int vx = (int)LAND_VIEW_X;
      int vw = (int)LAND_VIEW_W;
      int vh = (int)PhoneOS.LH;
      this.picture(g, vx, 0, vw, vh);
      this.over(g, os, vx, 0, vw, vh);
      float mid = LAND_VIEW_X + LAND_VIEW_W * 0.5F;
      if (this.recording()) {
         this.recordingTime(g, os, mid, 38.0F);
         if (!Clips.get().lapse()) {
            this.micButton(g, PhoneOS.LW - 316.0F, 39.0F);
         }
      } else {
         g.setColor(new Color(0, 0, 0, 90));
         g.fill(Ui.round(LAND_VIEW_X + 14.0F, 14.0F, LAND_VIEW_W - 60.0F, 50.0F, 25.0F));
         Font f = os.fonts.semibold(15.0F);
         float x = LAND_VIEW_X + 36.0F;
         for (Mode m : Mode.values()) {
            float w = Ui.width(g, f, m.title);
            Ui.text(g, f, m == this.mode ? Ui.YELLOW : Color.WHITE, m.title, x, 45.0F);
            this.hits.add(x - 11.0F, 12.0F, w + 22.0F, 54.0F, () -> this.pick(m));
            x += w + 22.0F;
         }

         this.tools(g, os, PhoneOS.LW - 316.0F, 39.0F, 62.0F);
      }

      this.zoomPills(g, os, mid, PhoneOS.LH - 70.0F);
      this.filters(g, os, mid, PhoneOS.LH - 176.0F);
      // Controls column on the left: last photo (top), shutter (middle), flip (bottom), as the portrait row
      // turned with the phone. Kept right of the home bar at the left edge.
      this.shutter(g, 100.0F, PhoneOS.LH * 0.5F, mx, my);
      this.flip(g, 70.0F, PhoneOS.LH - 110.0F);
      this.lastPhoto(g, os, 70.0F, 50.0F);
   }

   // ------------------------------------------------------------ taking pictures

   private void say(String text) {
      this.message = text;
      this.messageAt = System.currentTimeMillis();
   }

   /** Every frame: the countdown and many photos in a row. */
   private void step() {
      long now = System.currentTimeMillis();
      if (this.shootAt > 0L) {
         int left = (int)Math.ceil((this.shootAt - now) / 1000.0);
         if (left <= 0) {
            this.shootAt = 0L;
            this.take();
         } else if (left != this.counted) {
            this.counted = left;
            Device.get().sound("block.note_block.hat", 0.7F, left == 1 ? 1.6F : 1.1F);
         }
      }

      if (this.holdSince > 0L && this.mode == Mode.PHOTO && now - this.holdSince > HOLD_MS && !this.busy && this.shootAt == 0L) {
         if (!this.burst) {
            this.burst = true;
            this.burstTaken = 0;
            this.burstLast = 0L;
         }

         if (this.burstTaken < BURST_MOST && now - this.burstLast >= BURST_GAP_MS && this.burstWaiting.get() < BURST_WAITING) {
            this.burstLast = now;
            this.burstTaken++;
            this.oneOfMany();
         }
      }
   }

   private void oneOfMany() {
      float z = this.zoom;
      float aspect = this.land ? LAND_VIEW_W / PhoneOS.LH : 0.75F;
      UnaryOperator<BufferedImage> look = this.look(false);
      this.burstWaiting.incrementAndGet();
      Device.get().sound("block.stone_button.click_on", 0.4F, 1.8F);
      Device.get().snap(all -> {
         BufferedImage img = Looks.cut(all, Looks.middle(all.getWidth(), all.getHeight(), aspect, z));
         SAVER.execute(() -> {
            try {
               BufferedImage done = look.apply(img);
               Path p = PhotoRoll.fresh("ossphone_", ".jpg");
               Files.write(p, Pictures.jpeg(done, 0.95F));
               this.lastPhoto = square(done);
            } catch (Exception | OutOfMemoryError e) {
               this.say("Couldn't save a photo");
            } finally {
               this.burstWaiting.decrementAndGet();
            }
         });
      });
   }

   /** The shutter was used: at once, or after the countdown. */
   private void shoot() {
      if (this.recording()) {
         Clips.get().stop();
         Device.get().sound("block.note_block.pling", 0.4F, 0.9F);
      } else if (this.shootAt > 0L) {
         this.shootAt = 0L;
      } else if (this.timer > 0) {
         this.counted = 0;
         this.shootAt = System.currentTimeMillis() + TIMES[this.timer] * 1000L;
      } else {
         this.take();
      }
   }

   private void take() {
      if (this.busy || this.saving()) {
         return;
      }

      if (this.mode.film()) {
         float aspect = this.land ? LAND_VIEW_W / PhoneOS.LH : 0.75F;
         if (Clips.get().start(aspect, this.mode == Mode.LAPSE, this.mic, () -> this.zoom, this.look(true))) {
            this.message = null;
            this.choosing = false;
            Device.get().sound("block.note_block.pling", 0.4F, 1.3F);
         }

         return;
      }

      this.busy = true;
      if (this.mode == Mode.PANO) {
         Device.get().takePanorama(this.look(false), this::taken);
      } else {
         this.flashAt = System.currentTimeMillis();
         Device.get().takePhoto(new Device.Shot(this.zoomTo, this.flash, this.mode == Mode.PORTRAIT, this.look(false)), this::taken);
      }
   }

   private void taken(Path path) {
      this.busy = false;
      this.say(path == null ? "Couldn't take the photo" : "Saved to Photos");
      if (path != null) {
         SAVER.execute(() -> {
            BufferedImage t = thumbnail(path);
            if (t != null) {
               this.lastPhoto = t;
            }
         });
      }
   }

   private static BufferedImage square(BufferedImage img) {
      return Looks.cut(img, Looks.middle(img.getWidth(), img.getHeight(), 1.0F, 1.0F), 120, 120);
   }

   static BufferedImage thumbnail(Path path) {
      try {
         BufferedImage img = PhotoRoll.video(path) ? PhotoRoll.firstPicture(path) : ImageIO.read(path.toFile());
         return img == null ? null : square(img);
      } catch (Exception e) {
         return null;
      }
   }

   // ------------------------------------------------------------ input

   @Override
   public void opened(PhoneOS os) {
      this.openedAt = System.currentTimeMillis();
   }

   @Override
   public void closed() {
      this.front = false;
      this.shootAt = 0L;
      this.holdSince = 0L;
      this.burst = false;
      this.choosing = false;
      Clips.get().stop();
   }

   @Override
   public boolean secondaryClick(PhoneOS os) {
      this.shoot();
      return true;
   }

   @Override
   public boolean grabsLook(float x, float y) {
      boolean onView = this.land ? x >= LAND_VIEW_X : y >= VIEW_Y && y <= VIEW_Y + VIEW_H;
      // The live picture, except what can be pressed on it.
      return onView && !this.hits.at(x, y);
   }

   private boolean onShutter(float x, float y) {
      float cx = this.land ? 100.0F : PhoneOS.W * 0.5F;
      float cy = this.land ? PhoneOS.LH * 0.5F : SHUTTER_Y;
      return Math.abs(x - cx) <= 46.0F && Math.abs(y - cy) <= 46.0F;
   }

   @Override
   public boolean press(float x, float y, PhoneOS os) {
      if (this.onShutter(x, y)) {
         this.holdSince = System.currentTimeMillis();
         return true;
      }

      this.hits.press(x, y);
      return false;
   }

   @Override
   public void release(float x, float y, PhoneOS os) {
      if (this.holdSince == 0L) {
         return;
      }

      this.holdSince = 0L;
      if (this.burst) {
         this.burst = false;
         this.say(this.burstTaken == 1 ? "1 photo saved" : this.burstTaken + " photos saved");
      } else {
         this.shoot();
      }
   }

   @Override
   public void scroll(float x, float y, double amount, PhoneOS os) {
      this.zoomTo = Math.max(1.0F, Math.min(this.most(), this.zoomTo * (float)Math.pow(1.13, amount)));
      this.hits.bump();
   }

   @Override
   public boolean key(int key, PhoneOS os) {
      if (key == Keys.SPACE || key == Keys.ENTER) {
         this.shoot();
         return true;
      } else {
         return false;
      }
   }

   @Override
   public int stateHash() {
      // Drawn whenever the game has a new picture of its view, and now and then for the rest.
      dev.ossphone.camera.Shot view = Device.get().viewShot();
      return (this.hits.revision() * 31 + (int)(System.currentTimeMillis() / 50L)) * 31 + (view == null ? 0 : Long.hashCode(view.at()));
   }

   @Override
   public boolean moving() {
      return true;
   }

   @Override
   public boolean darkStatusBar() {
      return true;
   }
}
