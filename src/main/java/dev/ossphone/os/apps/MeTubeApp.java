package dev.ossphone.os.apps;

import dev.ossphone.os.Lang;
import dev.ossphone.os.Hits;
import dev.ossphone.os.Icons;
import dev.ossphone.os.Keys;
import dev.ossphone.os.Menu;
import dev.ossphone.os.PhoneApp;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import dev.ossphone.web.PhonePage;
import dev.ossphone.youtube.LongPlayer;
import dev.ossphone.youtube.MeTube;
import dev.ossphone.youtube.WatchLater;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;

/** YouTube: search and watch full videos; a video fills the screen when the phone is sideways. */
public final class MeTubeApp implements PhoneApp {
   private static final Color BACK = new Color(15, 15, 15);
   private static final Color RED = new Color(240, 40, 50);
   private static final float BAR_Y = 80.0F;
   /** Where the web page starts. */
   private static final float PAGE_Y = 138.0F;
   private static final float BUTTON_Y = 610.0F;
   /** Upright, the player is the top of the page: a press there may be a drag on its time line. */
   private static final float PLAYER_H = 325.0F;
   private static final float TAP_SLOP = 8.0F;
   /** The video upright (16:9 under the bar), and the strip at its bottom with the time line. */
   private static final float VIDEO_H = 288.0F;
   private static final float LINE_ZONE = 52.0F;
   /** A short fills the page. */
   private static final float SHORT_H = 904.0F;
   /** From the first button of the download question to the second. */
   private static final float OFFER_STEP = 60.0F;
   private static final long CONTROLS_NANOS = 3_000_000_000L;
   private final Hits hits = new Hits();
   private long controlsSince = System.nanoTime() - CONTROLS_NANOS;
   private boolean onVideo;
   /** Where the time line is being dragged to (0..1), or -1. */
   private float seeking = -1.0F;
   private boolean typing;
   private String query = "";
   /** The list of videos put aside is up. */
   private boolean later;
   private float laterScroll;
   private boolean land;
   /** This app turned the phone sideways, so it turns it back when it closes. */
   private PhoneOS turned;
   private boolean direct;
   private boolean scrolling;
   private static final float VOLUME_W = 300.0F;
   private static final float VOLUME_H = 54.0F;
   private static final int USUAL_VOLUME = 50;
   /** The volume shows for a moment after it was asked for or changed. */
   private long volumeSince = System.nanoTime() - CONTROLS_NANOS;
   private boolean volumeDrag;
   private boolean volumePress;
   /** What it was before the sound was switched off. */
   private int volumeBefore = USUAL_VOLUME;
   private float pressX;
   private float pressY;
   private float lastX;
   private float lastY;

   @Override
   public void render(Graphics2D g, float mx, float my, PhoneOS os) {
      MeTube tube = MeTube.get();
      this.land = os.landscapeLayout();
      if (this.later && !this.land) {
         this.later(g, os, tube);
         os.drawStatusBar(g, true);
         return;
      }

      if (os.inFront(this)) {
         tube.shown(this.land);
      }

      if (tube.takeFullscreenAsked()) {
         this.turn(os, !os.landscapeActive());
      }

      if (tube.takeTypingAsked()) {
         this.typing = true;
      }

      this.hits.clear();
      g.setColor(this.land ? Color.BLACK : BACK);
      g.fillRect(0, 0, (int)(this.land ? PhoneOS.LW : PhoneOS.W) + 1, (int)(this.land ? PhoneOS.LH : PhoneOS.H) + 1);
      BufferedImage frame = tube.unreachable() ? null : tube.frame();
      // Right after turning, the newest picture still has the old shape.
      boolean fits = frame != null && frame.getWidth() > frame.getHeight() == this.land;
      LongPlayer player = tube.longPlayer();
      if (this.land) {
         if (player != null) {
            this.video(g, os, player, 0.0F, 0.0F, PhoneOS.LW, PhoneOS.LH);
         } else if (fits) {
            draw(g, frame, 0, 0, (int)PhoneOS.LW, (int)PhoneOS.LH);
         } else {
            spinner(g, PhoneOS.LW * 0.5F, PhoneOS.LH * 0.5F);
         }

         this.volume(g, os);
         return;
      }

      if (fits) {
         draw(g, frame, 0, (int)PAGE_Y, (int)PhoneOS.W, Math.round(frame.getHeight() * (float)PhoneOS.W / frame.getWidth()));
      } else if (frame != null) {
         spinner(g, PhoneOS.W * 0.5F, 560.0F);
      } else {
         this.status(g, os, tube);
      }

      if (player != null && frame != null && !tube.unreachable()) {
         this.video(g, os, player, 0.0F, PAGE_Y, PhoneOS.W, this.videoH());
      }

      this.bar(g, os, tube);
      this.volume(g, os);
      os.drawStatusBar(g, true);
   }

   // ------------------------------------------------------------------ watch later

   private void later(Graphics2D g, PhoneOS os, MeTube tube) {
      this.hits.clear();
      g.setColor(BACK);
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      java.util.List<WatchLater.Video> all = WatchLater.all();
      float rowH = 112.0F;
      this.laterScroll = Math.max(0.0F, Math.min(this.laterScroll, 184.0F + all.size() * rowH - 1030.0F));
      float y = 184.0F - this.laterScroll;
      Font f = os.fonts.thai(19.0F);
      for (WatchLater.Video v : all) {
         if (y > 60.0F && y < PhoneOS.H) {
            java.awt.Shape shape = Ui.round(Ui.MARGIN, y + 6.0F, 160.0F, 90.0F, 12.0F);
            g.setColor(new Color(44, 44, 46));
            g.fill(shape);
            BufferedImage p = WatchLater.pictureOf(v);
            if (p != null) {
               java.awt.Shape clip = g.getClip();
               g.clip(shape);
               g.drawImage(p, (int)Ui.MARGIN, (int)y + 6, 160, 90, null);
               g.setClip(clip);
            } else {
               Icons.PLAY.draw(g, Ui.MARGIN + 80.0F, y + 51.0F, 30.0F, Ui.DARK_SECONDARY);
            }

            float x = Ui.MARGIN + 174.0F;
            float room = PhoneOS.W - x - Ui.MARGIN;
            // Two lines of the title; it may have no spaces to break at.
            String first = v.title();
            while (Ui.width(g, f, first) > room) {
               first = first.substring(0, first.offsetByCodePoints(first.length(), -1));
            }

            int space = first.length() < v.title().length() ? first.lastIndexOf(' ') : -1;
            first = space > first.length() / 2 ? first.substring(0, space) : first;
            Ui.text(g, f, Color.WHITE, first, x, y + 34.0F);
            Ui.text(g, f, Color.WHITE, Ui.fit(g, f, v.title().substring(first.length()).strip(), room), x, y + 60.0F);
            Ui.text(g, os.fonts.regular(15.0F), Ui.DARK_SECONDARY, v.small() ? "Short" : "Video", x, y + 86.0F);
            this.hits.add(0.0F, y, PhoneOS.W, rowH, () -> {
               this.later = false;
               tube.open(v);
            });
            this.hits.hold(0.0F, y, PhoneOS.W, rowH, () -> new Menu().add("Copy Link", Icons.COPY, () -> {
               dev.ossphone.os.Device.get().copy(v.link());
               os.undo("Link copied", null);
            }).red("Remove", Icons.TRASH, () -> this.unkeep(os, v)));
         }

         y += rowH;
      }

      if (all.isEmpty()) {
         Ui.center(g, os.fonts.semibold(23.0F), Color.WHITE, "Nothing to watch later", PhoneOS.W * 0.5F, 470.0F);
         Ui.center(g, os.fonts.regular(18.0F), Ui.DARK_SECONDARY, "Tap the clock while a video is open.", PhoneOS.W * 0.5F, 502.0F);
      }

      g.setColor(BACK);
      g.fillRect(0, 0, PhoneOS.W, 178);
      this.hits.add(0.0F, 0.0F, PhoneOS.W, 178.0F, () -> {
      });
      Ui.largeTitle(g, os, "Watch Later", 160.0F, Color.WHITE);
      Ui.right(g, os.fonts.semibold(21.0F), RED, "Done", PhoneOS.W - Ui.MARGIN, 104.0F);
      this.hits.add(PhoneOS.W - 110.0F, 68.0F, 110.0F, 54.0F, () -> this.later = false);
   }

   private void unkeep(PhoneOS os, WatchLater.Video v) {
      Runnable back = WatchLater.remove(v);
      this.hits.bump();
      os.undo("Removed from Watch Later", () -> {
         back.run();
         this.hits.bump();
      });
   }

   private void showLater() {
      this.later = true;
      this.laterScroll = 0.0F;
      this.typing = false;
   }

   /** The clock in the bar: puts the video aside, or opens the list when there is none. */
   private void clock(Graphics2D g, PhoneOS os, MeTube tube, float cx) {
      WatchLater.Video v = tube.video();
      boolean kept = v != null && WatchLater.has(v.id());
      Icons.CLOCK_SMALL.draw(g, cx, BAR_Y + 24.0F, 26.0F, kept ? RED : Color.WHITE);
      this.hits.add(cx - 23.0F, BAR_Y, 46.0F, 50.0F, () -> {
         WatchLater.Video now = tube.video();
         if (now == null) {
            this.showLater();
            return;
         }

         WatchLater.Video old = WatchLater.all().stream().filter(o -> o.id().equals(now.id())).findFirst().orElse(null);
         if (old != null) {
            this.unkeep(os, old);
         } else {
            LongPlayer player = tube.longPlayer();
            WatchLater.add(now, player != null && player.frame() != null ? player.frame() : null);
            os.undo("Saved to Watch Later", null);
         }
      });
      this.hits.hold(cx - 23.0F, BAR_Y, 46.0F, 50.0F, () -> new Menu().add("Watch Later", Icons.LIST, this::showLater));
   }

   @Override
   public Menu menu(float x, float y, PhoneOS os) {
      return this.land || !this.later && y > PAGE_Y ? null : this.hits.menu(x, y);
   }

   // ------------------------------------------------------------------ volume

   private static int loud() {
      return dev.ossphone.OssConfig.get().videoLoud();
   }

   private boolean volumeShown() {
      LongPlayer player = MeTube.get().longPlayer();
      return this.volumeDrag || System.nanoTime() - this.volumeSince < CONTROLS_NANOS
         || this.land && player != null && player.phase() == LongPlayer.Phase.SHOWING && this.controls(player);
   }

   private float volumeX() {
      return this.land ? (PhoneOS.LW - VOLUME_W) * 0.5F : PhoneOS.W - VOLUME_W - 14.0F;
   }

   private float volumeY() {
      return this.land ? 18.0F : PAGE_Y + 8.0F;
   }

   private void volume(Graphics2D g, PhoneOS os) {
      if (!this.volumeShown()) {
         return;
      }

      float x = this.volumeX();
      float y = this.volumeY();
      float cy = y + VOLUME_H * 0.5F;
      int loud = loud();
      g.setColor(new Color(20, 20, 22, 225));
      g.fill(Ui.round(x, y, VOLUME_W, VOLUME_H, 27.0F));
      speaker(g, x + 30.0F, cy, loud == 0);
      float x0 = x + 62.0F;
      float w = VOLUME_W - 62.0F - 66.0F;
      float at = x0 + w * loud / 100.0F;
      g.setColor(new Color(255, 255, 255, 70));
      g.fill(Ui.round(x0, cy - 3.0F, w, 6.0F, 6.0F));
      g.setColor(Color.WHITE);
      g.fill(Ui.round(x0, cy - 3.0F, at - x0, 6.0F, 6.0F));
      g.fill(new java.awt.geom.Ellipse2D.Float(at - 10.0F, cy - 10.0F, 20.0F, 20.0F));
      Ui.right(g, os.fonts.semibold(16.0F), Color.WHITE, loud + "%", x + VOLUME_W - 14.0F, cy + 6.0F);
   }

   private static void speaker(Graphics2D g, float cx, float cy, boolean off) {
      Icons.SPEAKER.draw(g, cx, cy, 24.0F, Color.WHITE);
      if (off) {
         g.setStroke(new BasicStroke(3.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
         g.setColor(RED);
         g.draw(new java.awt.geom.Line2D.Float(cx - 12.0F, cy - 12.0F, cx + 12.0F, cy + 12.0F));
      }
   }

   /** True if the press was for the volume. */
   private boolean pressVolume(float x, float y) {
      float left = x - this.volumeX();
      if (!this.volumeShown() || left < 0.0F || left > VOLUME_W || y < this.volumeY() - 4.0F || y > this.volumeY() + VOLUME_H + 4.0F) {
         return false;
      }

      if (left < 50.0F) {
         int loud = loud();
         if (loud > 0) {
            this.volumeBefore = loud;
         }

         this.setVolume(loud > 0 ? 0 : this.volumeBefore, true);
      } else {
         this.volumeDrag = true;
         this.dragVolume(x);
      }

      return true;
   }

   private void dragVolume(float x) {
      this.setVolume(Math.round((x - this.volumeX() - 62.0F) / (VOLUME_W - 128.0F) * 100.0F), false);
   }

   private void setVolume(int loud, boolean keep) {
      MeTube.get().setVolume(Math.max(0, Math.min(100, loud)), keep);
      this.volumeSince = System.nanoTime();
      this.hits.bump();
   }

   private static void draw(Graphics2D g, BufferedImage frame, int x, int y, int w, int h) {
      if (frame.getWidth() == w && frame.getHeight() == h) {
         g.drawImage(frame, x, y, null);
      } else {
         g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
         g.drawImage(frame, x, y, w, h, null);
      }
   }

   /** A full video from the player window, with the phone's own controls. */
   private void video(Graphics2D g, PhoneOS os, LongPlayer player, float x, float y, float w, float h) {
      g.setColor(Color.BLACK);
      g.fillRect((int)x, (int)y, (int)w + 1, (int)h);
      float cx = x + w * 0.5F;
      float cy = y + h * 0.5F;
      switch (player.phase()) {
         case STARTING, LOADING -> spinner(g, cx, cy);
         case OFFER -> {
            String size = Math.round(player.downloadSize() / 1000000.0) + " MB";
            if (player.downloadFailed()) {
               message(g, os, cx, cy - 58.0F, "The download stopped", "Tap Download to go on from there");
            } else {
               message(g, os, cx, cy - 58.0F, "Full videos need a player", Lang.f("Downloaded once, {}", size));
            }

            button(g, os, cx, cy, RED, Lang.f("Download ({})", size));
            button(g, os, cx, cy + OFFER_STEP, new Color(60, 60, 60), "Use a Chrome window");
         }
         case DOWNLOADING -> {
            float p = player.downloadProgress();
            message(g, os, cx, cy - 20.0F, Lang.f("Getting the player: {}", (int)(p * 100.0F) + "%"), "You can go on playing");
            g.setColor(new Color(255, 255, 255, 60));
            g.fill(Ui.round(cx - 150.0F, cy + 26.0F, 300.0F, 6.0F, 6.0F));
            g.setColor(RED);
            g.fill(Ui.round(cx - 150.0F, cy + 26.0F, Math.max(6.0F, 300.0F * p), 6.0F, 6.0F));
         }
         case UNPACKING -> {
            message(g, os, cx, cy - 50.0F, "Almost ready", "Unpacking the player");
            spinner(g, cx, cy + 30.0F);
         }
         case ASKING -> message(g, os, cx, cy, "Click the red button in the Chrome window", "then \"Share this tab\". Only once.");
         case CLOSED -> message(g, os, cx, cy, "The player was closed", "Tap to open it again");
         case NOT_ALLOWED -> message(g, os, cx, cy, "Its owner lets it play only on YouTube", "Tap to watch it in your computer's browser");
         case ERROR -> message(g, os, cx, cy, "Couldn't play this video", "Tap to try again");
         case SHOWING -> {
            BufferedImage frame = player.frame();
            if (frame != null) {
               float k = Math.min(w / frame.getWidth(), h / frame.getHeight());
               java.awt.Shape clip = g.getClip();
               if (h > w) {
                  // A short fills its place; one that comes in a wide picture has black at its sides.
                  k = Math.max(h / frame.getHeight(), w / Math.min(frame.getWidth(), frame.getHeight() * 9.0F / 16.0F));
                  g.clipRect((int)x, (int)y, (int)w, (int)h);
               }

               int fw = Math.round(frame.getWidth() * k);
               int fh = Math.round(frame.getHeight() * k);
               draw(g, frame, Math.round(cx - fw * 0.5F), Math.round(cy - fh * 0.5F), fw, fh);
               g.setClip(clip);
            }

            if (h > w) {
               shortSign(g, player, cx, cy);
            } else if (this.controls(player)) {
               this.drawControls(g, os, player, x, y, w, h);
            } else if (player.buffering()) {
               spinner(g, cx, cy);
            }
         }
      }
   }

   /** A sign while a short does not move. */
   private static void shortSign(Graphics2D g, LongPlayer player, float cx, float cy) {
      if (player.buffering()) {
         spinner(g, cx, cy);
      } else if (!player.playing()) {
         g.setColor(new Color(0, 0, 0, 120));
         g.fill(new java.awt.geom.Ellipse2D.Float(cx - 44.0F, cy - 44.0F, 88.0F, 88.0F));
         Icons.PLAY.draw(g, cx, cy, 46.0F, Color.WHITE);
      }
   }

   private static void button(Graphics2D g, PhoneOS os, float cx, float y, Color color, String label) {
      g.setColor(color);
      g.fill(Ui.round(cx - 140.0F, y, 280.0F, 48.0F, 26.0F));
      Ui.center(g, os.fonts.semibold(19.0F), Color.WHITE, label, cx, y + 31.0F);
   }

   private static void message(Graphics2D g, PhoneOS os, float cx, float cy, String line, String more) {
      Ui.center(g, os.fonts.semibold(20.0F), Color.WHITE, line, cx, cy - 6.0F);
      Ui.center(g, os.fonts.regular(18.0F), Ui.DARK_SECONDARY, more, cx, cy + 22.0F);
   }

   private boolean controls(LongPlayer player) {
      return this.seeking >= 0.0F || !player.playing() || System.nanoTime() - this.controlsSince < CONTROLS_NANOS;
   }

   private float lineX0() {
      return this.land ? 76.0F : 20.0F;
   }

   private float lineX1() {
      return this.land ? PhoneOS.LW - 90.0F : PhoneOS.W - 66.0F;
   }

   private void drawControls(Graphics2D g, PhoneOS os, LongPlayer player, float x, float y, float w, float h) {
      g.setColor(new Color(0, 0, 0, 110));
      g.fillRect((int)x, (int)y, (int)w + 1, (int)h);
      float cx = x + w * 0.5F;
      float cy = y + h * 0.5F;
      g.setColor(Color.WHITE);
      if (player.buffering()) {
         spinner(g, cx, cy);
      } else if (player.playing()) {
         g.fill(Ui.round(cx - 19.0F, cy - 23.0F, 13.0F, 46.0F, 5.0F));
         g.fill(Ui.round(cx + 6.0F, cy - 23.0F, 13.0F, 46.0F, 5.0F));
      } else {
         Icons.PLAY.draw(g, cx, cy, 54.0F, Color.WHITE);
      }

      float x0 = this.lineX0();
      float x1 = this.lineX1();
      float ly = y + h - 20.0F;
      double d = player.duration();
      float at = this.seeking >= 0.0F ? this.seeking : d > 0.0 ? (float)Math.min(1.0, player.time() / d) : 0.0F;
      Ui.text(g, os.fonts.semibold(16.0F), Color.WHITE, clock(at * d) + " / " + clock(d), x0, ly - 16.0F);
      g.setColor(new Color(255, 255, 255, 90));
      g.fill(Ui.round(x0, ly - 2.0F, x1 - x0, 4.0F, 4.0F));
      g.setColor(RED);
      g.fill(Ui.round(x0, ly - 2.0F, (x1 - x0) * at, 4.0F, 4.0F));
      g.fill(new java.awt.geom.Ellipse2D.Float(x0 + (x1 - x0) * at - 8.0F, ly - 8.0F, 16.0F, 16.0F));
      corners(g, x1 + 38.0F, ly - 6.0F, 11.0F);
   }

   private static String clock(double seconds) {
      int s = (int)Math.max(0.0, seconds);
      return s >= 3600 ? String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format("%d:%02d", s / 60, s % 60);
   }

   private float videoH() {
      return MeTube.get().shorts() ? SHORT_H : VIDEO_H;
   }

   /** True when the point is on a video that the phone's own controls handle. */
   private boolean overVideo(float y) {
      return MeTube.get().longPlayer() != null && (this.land || y >= PAGE_Y && y < PAGE_Y + this.videoH());
   }

   private void pressVideo(float x, float y, PhoneOS os) {
      LongPlayer player = MeTube.get().longPlayer();
      switch (player.phase()) {
         case OFFER -> {
            float dx = x - (this.land ? PhoneOS.LW : PhoneOS.W) * 0.5F;
            float dy = y - (this.land ? PhoneOS.LH * 0.5F : PAGE_Y + this.videoH() * 0.5F);
            if (Math.abs(dx) <= 140.0F && dy >= 0.0F && dy < 48.0F) {
               player.download();
            } else if (Math.abs(dx) <= 140.0F && dy >= OFFER_STEP && dy < OFFER_STEP + 48.0F) {
               player.useWindow();
            }
         }
         case CLOSED, ERROR -> player.reopen();
         case NOT_ALLOWED -> player.openOnYouTube();
         case SHOWING -> {
            boolean line = !MeTube.get().shorts() && this.controls(player) && y > (this.land ? PhoneOS.LH : PAGE_Y + VIDEO_H) - LINE_ZONE;
            if (line && x > this.lineX1() + 12.0F) {
               this.turn(os, !this.land);
            } else if (line) {
               this.dragLine(x);
            } else {
               player.toggle();
            }

            this.controlsSince = System.nanoTime();
         }
         default -> {
         }
      }

      this.hits.bump();
   }

   private void dragLine(float x) {
      float x0 = this.lineX0();
      this.seeking = Math.max(0.0F, Math.min(1.0F, (x - x0) / (this.lineX1() - x0)));
      this.hits.bump();
   }

   private static void spinner(Graphics2D g, float cx, float cy) {
      float a = System.nanoTime() / 1_000_000L % 1000L * 0.36F;
      g.setStroke(new BasicStroke(5.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.setColor(new Color(255, 255, 255, 170));
      g.draw(new Arc2D.Float(cx - 22.0F, cy - 22.0F, 44.0F, 44.0F, -a, 260.0F, Arc2D.OPEN));
   }

   /** Back, the search field, and "full screen" while a video is open. */
   private void bar(Graphics2D g, PhoneOS os, MeTube tube) {
      boolean video = tube.watching() && !this.typing;
      float x = 60.0F;
      boolean sound = (tube.watching() || tube.shorts()) && !this.typing;
      float w = PhoneOS.W - x - (video ? 162.0F : sound ? 118.0F : this.typing ? 16.0F : 72.0F);
      Icons.CHEVRON_LEFT.draw(g, 32.0F, BAR_Y + 24.0F, 26.0F, Color.WHITE);
      this.hits.add(0.0F, BAR_Y, x - 4.0F, 50.0F, () -> {
         if (!this.back(os)) {
            os.goHome();
         }
      });
      g.setColor(new Color(255, 255, 255, this.typing ? 48 : 28));
      g.fill(Ui.round(x, BAR_Y + 1.0F, w, 46.0F, 23.0F));
      Icons.MAGNIFIER.draw(g, x + 26.0F, BAR_Y + 24.0F, 20.0F, Ui.DARK_SECONDARY);
      Font font = os.fonts.thai(20.0F);
      float tx = x + 46.0F;
      float room = w - 46.0F - 48.0F;
      if (this.query.isEmpty() && !this.typing) {
         Ui.text(g, font, Ui.DARK_SECONDARY, "Search or paste a link", tx, BAR_Y + 31.0F);
      } else {
         // While typing the end of the text stays in view.
         String shown = this.query;
         while (this.typing && !shown.isEmpty() && Ui.width(g, font, shown) > room) {
            shown = shown.substring(shown.offsetByCodePoints(0, 1));
         }

         shown = this.typing ? shown : Ui.fit(g, font, shown, room);
         Ui.text(g, font, Color.WHITE, shown, tx, BAR_Y + 31.0F);
         if (this.typing && System.currentTimeMillis() / 530L % 2L == 0L) {
            g.setColor(RED);
            g.fillRect((int)(tx + Ui.width(g, font, shown)) + 2, (int)BAR_Y + 13, 2, 23);
         }
      }

      this.hits.add(x, BAR_Y, w, 50.0F, () -> this.typing = true);
      if (!this.query.isEmpty()) {
         float cx = x + w - 25.0F;
         float cy = BAR_Y + 24.0F;
         g.setStroke(new BasicStroke(2.5F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
         g.setColor(Ui.DARK_SECONDARY);
         g.draw(new java.awt.geom.Line2D.Float(cx - 6.0F, cy - 6.0F, cx + 6.0F, cy + 6.0F));
         g.draw(new java.awt.geom.Line2D.Float(cx - 6.0F, cy + 6.0F, cx + 6.0F, cy - 6.0F));
         this.hits.add(cx - 22.0F, BAR_Y, 46.0F, 50.0F, () -> {
            this.query = "";
            this.typing = true;
         });
      }

      if (!this.typing) {
         this.clock(g, os, tube, PhoneOS.W - (video ? 130.0F : sound ? 83.0F : 37.0F));
      }

      if (sound) {
         float sx = PhoneOS.W - (video ? 84.0F : 37.0F);
         speaker(g, sx, BAR_Y + 24.0F, loud() == 0);
         this.hits.add(sx - 24.0F, BAR_Y, 46.0F, 50.0F, () -> this.volumeSince = this.volumeShown() ? System.nanoTime() - CONTROLS_NANOS : System.nanoTime());
      }

      if (video) {
         corners(g, PhoneOS.W - 37.0F, BAR_Y + 24.0F, 12.0F);
         this.hits.add(PhoneOS.W - 60.0F, BAR_Y, 60.0F, 50.0F, () -> this.turn(os, true));
      }
   }

   /** The "full screen" sign: four corners. */
   private static void corners(Graphics2D g, float cx, float cy, float r) {
      Path2D.Float p = new Path2D.Float();

      for (int sx = -1; sx <= 1; sx += 2) {
         for (int sy = -1; sy <= 1; sy += 2) {
            p.moveTo(cx + sx * r, cy + sy * r * 0.35F);
            p.lineTo(cx + sx * r, cy + sy * r);
            p.lineTo(cx + sx * r * 0.35F, cy + sy * r);
         }
      }

      g.setStroke(new BasicStroke(3.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.setColor(Color.WHITE);
      g.draw(p);
   }

   private void status(Graphics2D g, PhoneOS os, MeTube tube) {
      String detail = "";
      String button = null;
      String headline;
      switch (tube.unreachable() ? PhonePage.Status.FAILED : tube.status()) {
         case NO_BROWSER -> {
            headline = "No Chrome or Edge found";
            detail = tube.signingIn() ? "Only needed to sign in. Go back to watch without." : "MeTube needs one on this computer.";
            button = "Download Chrome";
         }
         case INSTALLING -> {
            headline = "Downloading Chrome";
            detail = Math.round(tube.installProgress() * 100.0F) + "%";
         }
         case SIGN_IN -> {
            headline = "Sign in in the browser window";
            detail = "Close it or tap Done when finished.";
            button = "Done";
         }
         case FAILED -> {
            headline = tube.unreachable() ? "Couldn't open YouTube" : "Couldn't start MeTube";
            detail = tube.unreachable() ? "Check the internet connection." : tube.statusDetail();
            button = "Try again";
         }
         default -> {
            headline = "Loading…";
            spinner(g, PhoneOS.W * 0.5F, 420.0F);
         }
      }

      float cx = PhoneOS.W * 0.5F;
      Ui.center(g, os.fonts.bold(24.0F), Color.WHITE, headline, cx, 520.0F);
      Font small = os.fonts.regular(18.0F);
      Ui.center(g, small, Ui.DARK_SECONDARY, Ui.fit(g, small, detail, 440.0F), cx, 556.0F);
      if (button != null) {
         g.setColor(RED);
         g.fill(Ui.round(cx - 130.0F, BUTTON_Y, 260.0F, 58.0F, 30.0F));
         Ui.center(g, os.fonts.bold(21.0F), Color.WHITE, button, cx, BUTTON_Y + 37.0F);
         this.hits.add(cx - 130.0F, BUTTON_Y, 260.0F, 58.0F, tube::statusButton);
      }
   }

   private void turn(PhoneOS os, boolean sideways) {
      this.turned = sideways ? os : null;
      os.setLandscape(sideways);
   }

   // ------------------------------------------------------------------ input

   private float pageTop() {
      return this.land ? 0.0F : PAGE_Y;
   }

   @Override
   public boolean press(float x, float y, PhoneOS os) {
      if (!this.land && this.hits.press(x, y) || this.later && !this.land) {
         return false;
      }

      if (this.typing) {
         // A tap beside the field only ends typing.
         this.typing = false;
         this.hits.bump();
         return false;
      }

      MeTube tube = MeTube.get();
      if (tube.status() != PhonePage.Status.READY || tube.unreachable() || y < this.pageTop()) {
         return false;
      }

      this.volumePress = this.pressVolume(x, y);
      if (this.volumePress) {
         return true;
      }

      this.onVideo = this.overVideo(y);
      this.scrolling = false;
      this.pressX = this.lastX = x;
      this.pressY = this.lastY = y;
      if (this.onVideo) {
         // On a short it may become a swipe.
         if (!tube.shorts()) {
            this.pressVideo(x, y, os);
         }

         return true;
      }

      this.direct = this.land || tube.watching() && tube.longPlayer() == null && y < PAGE_Y + PLAYER_H;
      if (this.direct) {
         tube.mouseDown(x, y - this.pageTop());
      }

      return true;
   }

   @Override
   public void drag(float x, float y, PhoneOS os) {
      if (this.volumeDrag) {
         this.dragVolume(x);
      } else if (this.volumePress) {
         return;
      } else if (this.onVideo) {
         if (this.seeking >= 0.0F) {
            this.dragLine(x);
         }
      } else if (this.direct) {
         MeTube.get().mouseMove(x, y - this.pageTop());
      } else {
         if (!this.scrolling && Math.hypot(x - this.pressX, y - this.pressY) > TAP_SLOP) {
            this.scrolling = true;
         }

         if (this.scrolling && !MeTube.get().shorts()) {
            MeTube.get().scrollBy(this.pressX, this.pressY - PAGE_Y, this.lastX - x, this.lastY - y);
            this.lastX = x;
            this.lastY = y;
         }
      }
   }

   @Override
   public void release(float x, float y, PhoneOS os) {
      MeTube tube = MeTube.get();
      if (this.volumePress) {
         this.volumePress = false;
         if (this.volumeDrag) {
            this.volumeDrag = false;
            this.setVolume(loud(), true);
         }
      } else if (this.onVideo) {
         LongPlayer player = tube.longPlayer();
         if (tube.shorts() && Math.abs(y - this.pressY) > 60.0F) {
            tube.swipe(y < this.pressY);
         } else if (tube.shorts() && player != null) {
            this.pressVideo(x, y, os);
         }

         if (this.seeking >= 0.0F && player != null) {
            player.seek(this.seeking * player.duration());
            this.controlsSince = System.nanoTime();
         }

         this.seeking = -1.0F;
         this.hits.bump();
      } else if (this.direct) {
         tube.mouseUp(x, y - this.pageTop());
      } else if (this.scrolling) {
         if (tube.shorts() && Math.abs(y - this.pressY) > 60.0F) {
            tube.swipe(y < this.pressY);
         }
      } else {
         tube.mouseDown(this.pressX, this.pressY - PAGE_Y);
         tube.mouseUp(this.pressX, this.pressY - PAGE_Y);
      }
   }

   @Override
   public void scroll(float x, float y, double amount, PhoneOS os) {
      if (this.later && !this.land) {
         this.laterScroll -= (float)amount * 90.0F;
         this.hits.bump();
         return;
      }

      if (this.land || this.volumeShown() && x >= this.volumeX() && y < this.volumeY() + VOLUME_H) {
         this.setVolume(loud() + (int)Math.signum(amount) * 5, true);
         return;
      } else if (y < PAGE_Y) {
         return;
      }

      if (MeTube.get().shorts()) {
         MeTube.get().swipe(amount < 0.0);
      } else {
         MeTube.get().scrollBy(x, y - PAGE_Y, 0.0F, (float)(-amount * 150.0));
      }
   }

   @Override
   public boolean back(PhoneOS os) {
      if (this.later) {
         this.later = false;
         this.hits.bump();
         return true;
      } else if (this.typing) {
         this.typing = false;
         this.hits.bump();
         return true;
      } else if (os.landscapeActive()) {
         this.turn(os, false);
         return true;
      } else {
         return MeTube.get().back();
      }
   }

   @Override
   public boolean typed(String text, PhoneOS os) {
      if (!this.typing) {
         return false;
      }

      if (this.query.length() + text.length() <= 300) {
         this.query += text;
         this.hits.bump();
      }

      return true;
   }

   @Override
   public boolean key(int key, PhoneOS os) {
      if (!this.typing) {
         return false;
      }

      if (Keys.enter(key)) {
         this.typing = false;
         MeTube.get().search(this.query);
      } else if (key == Keys.BACKSPACE && !this.query.isEmpty()) {
         this.query = this.query.substring(0, this.query.offsetByCodePoints(this.query.length(), -1));
      }

      this.hits.bump();
      return true;
   }

   @Override
   public boolean wantsText() {
      return this.typing;
   }

   @Override
   public void hidden() {
      MeTube.get().hidden();
   }

   @Override
   public void closed() {
      this.volumeDrag = false;
      this.volumePress = false;
      this.typing = false;
      if (this.turned != null) {
         this.turned.setLandscape(false);
         this.turned = null;
      }
   }

   @Override
   public boolean landscape() {
      return MeTube.get().watching() && !this.typing && !this.later;
   }

   @Override
   public int stateHash() {
      int h = MeTube.get().stateHash() * 31 + this.hits.revision() * 7 + this.query.hashCode() + (this.later ? 1013 : 0) + WatchLater.all().hashCode();
      // The caret and the spinner move on their own.
      boolean moving = this.typing || System.nanoTime() - this.volumeSince < CONTROLS_NANOS * 2L || MeTube.get().longPlayer() != null && System.nanoTime() - this.controlsSince < CONTROLS_NANOS * 2L
         || MeTube.get().longPlayer() != null && MeTube.get().longPlayer().phase() != LongPlayer.Phase.SHOWING || MeTube.get().status() != PhonePage.Status.READY
         || MeTube.get().longPlayer() != null && MeTube.get().longPlayer().buffering();
      return moving ? h * 31 + (int)(System.nanoTime() / 50_000_000L) : h;
   }

   @Override
   public boolean darkStatusBar() {
      return true;
   }

   @Override
   public boolean drawsOwnStatusBar() {
      return true;
   }
}
