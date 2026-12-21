package dev.pocketphone.tiktok;

import dev.pocketphone.tiktok.web.WebEngine;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;

/**
 * Draws the TikTok app on the 512x1092 phone screen and turns mouse input into touch-like gestures:
 * drag up/down to move between videos (the picture follows the cursor and snaps like the real app),
 * drag left/right in photo posts, tap to pause, double tap to like. Also the comments sheet,
 * copy-link sharing and the in-phone QR login.
 */
public final class TikTokRenderer {
   private static final int W = 512;
   private static final int H = 1092;
   // Right-hand button column.
   static final float BTN_X = 466.0F;
   static final float BTN_R = 30.0F;
   static final float LIKE_Y = 560.0F;
   static final float COMMENT_Y = 652.0F;
   static final float SHARE_Y = 744.0F;
   static final float MUTE_Y = 836.0F;
   // Top bar.
   static final float TOP_Y0 = 78.0F;
   static final float TOP_Y1 = 126.0F;
   static final float SIGNIN_X0 = 376.0F;
   static final float SIGNIN_X1 = 500.0F;
   static final float QUALITY_X0 = 284.0F;
   static final float QUALITY_X1 = 366.0F;
   // Center button for non-ready screens.
   static final float CENTER_BTN_Y0 = 620.0F;
   static final float CENTER_BTN_Y1 = 680.0F;
   static final float CENTER_BTN_X0 = 116.0F;
   static final float CENTER_BTN_X1 = 396.0F;
   // Login card.
   static final float LOGIN_BTN_Y0 = 968.0F;
   static final float LOGIN_BTN_Y1 = 1016.0F;
   // Comments sheet.
   private static final float SHEET_TOP = H - TikTokApp.SHEET_H;
   // Gestures.
   private static final float SLOP = 9.0F;
   private static final float COMMIT_DISTANCE = 0.16F;
   private static final float FLING_SPEED = 0.55F;
   private static final long DOUBLE_TAP_NANOS = 320_000_000L;

   private static final Color PILL = new Color(0, 0, 0, 120);
   private static final Color PILL_HOVER = new Color(0, 0, 0, 175);
   private static final Color PINK = new Color(254, 44, 85);
   private static final Color CYAN = new Color(37, 244, 238);
   private static final Color GREY = new Color(170, 175, 185);
   private static final Color PLACEHOLDER = new Color(14, 14, 16);
   private static final Color SHEET_BG = new Color(28, 28, 30);
   private final Font fontReg18;
   private final Font fontReg20;
   private final Font fontBold16;
   private final Font fontBold18;
   private final Font fontBold22;
   private final BufferedImage topShade;

   // Drag state (canvas coordinates).
   private boolean pressed;
   private int pressTarget; // 0 feed, 1 comments sheet
   private float pressX;
   private float pressY;
   private float lastX;
   private float lastY;
   private long lastMoveNanos;
   private float velocity;
   private int axis; // 0 undecided, 1 vertical, 2 horizontal
   private float dragOffset;
   private long lastTapNanos;
   private boolean pendingTap;

   // Slide animation.
   private boolean animating;
   private int animAxis;
   private float animFrom;
   private float animTo;
   private long animStart;
   private long animDuration;
   private boolean animCommit;
   private long commitNanos;
   private boolean holdForSwitch;
   private final BufferedImage snapshot = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
   private final int[] snapshotPixels = ((DataBufferInt)this.snapshot.getRaster().getDataBuffer()).getData();

   private String toast = "";
   private long toastNanos;

   public TikTokRenderer(Font regularBase, Font boldBase) {
      this.fontReg18 = regularBase.deriveFont(18.0F);
      this.fontReg20 = regularBase.deriveFont(20.0F);
      this.fontBold16 = boldBase.deriveFont(16.0F);
      this.fontBold18 = boldBase.deriveFont(18.0F);
      this.fontBold22 = boldBase.deriveFont(22.0F);
      this.topShade = new BufferedImage(W, 130, BufferedImage.TYPE_INT_ARGB);
      Graphics2D sg = this.topShade.createGraphics();
      sg.setPaint(new GradientPaint(0.0F, 0.0F, new Color(0, 0, 0, 150), 0.0F, 130.0F, new Color(0, 0, 0, 0)));
      sg.fillRect(0, 0, W, 130);
      sg.dispose();
   }

   // ------------------------------------------------------------------ drawing

   /** Sideways: the video as big as it fits, black around it (most clips are upright). */
   public void renderLandscape(Graphics2D g, float lw, float lh) {
      TikTokApp app = TikTokApp.get();
      app.shown();
      g.setColor(Color.BLACK);
      g.fillRect(0, 0, (int)lw + 1, (int)lh + 1);
      BufferedImage frame = app.status() == WebEngine.Status.READY ? app.latestFrame() : null;
      if (frame != null) {
         // The frame is the whole portrait page; a wide video is only a band across its middle. Show just that
         // band so the video fills the sideways screen.
         int[] band = this.videoBand(frame);
         int fw = frame.getWidth();
         int bh = band[1] - band[0];
         float scale = Math.min(lw / fw, lh / bh);
         float w = fw * scale;
         float h = bh * scale;
         int dx = (int)((lw - w) * 0.5F);
         int dy = (int)((lh - h) * 0.5F);
         g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
         g.drawImage(frame, dx, dy, dx + (int)w, dy + (int)h, 0, band[0], fw, band[1], null);
      }
   }

   private BufferedImage bandFrame;
   private int[] band;

   /**
    * Rows [y0, y1) of the frame that hold the video: the longest run of rows that are mostly not black (sampled
    * left of the like/comment buttons). A tall run means a portrait video, which is shown whole.
    */
   private int[] videoBand(BufferedImage frame) {
      if (frame == this.bandFrame && this.band != null) {
         return this.band;
      }

      int fw = frame.getWidth();
      int fh = frame.getHeight();
      int x0 = fw / 20;
      int x1 = fw * 3 / 4;
      int best0 = 0;
      int best1 = 0;
      int run0 = -1;
      int gap = 0;

      for (int y = 0; y <= fh; y++) {
         boolean lit = false;
         if (y < fh) {
            int on = 0;
            int n = 0;

            for (int x = x0; x < x1; x += 3) {
               int c = frame.getRGB(x, y);
               int luma = ((c >> 16 & 0xFF) * 3 + (c >> 8 & 0xFF) * 6 + (c & 0xFF)) / 10;
               if (luma > 14) {
                  on++;
               }

               n++;
            }

            lit = on * 10 >= n * 6;
         }

         if (lit) {
            if (run0 < 0) {
               run0 = y;
            }

            gap = 0;
         } else if (run0 >= 0 && (++gap > 8 || y == fh)) {
            int end = y - gap + 1;
            if (end - run0 > best1 - best0) {
               best0 = run0;
               best1 = end;
            }

            run0 = -1;
            gap = 0;
         }
      }

      int[] found;
      if (best1 - best0 < fh / 6) {
         // Nothing clear (a dark scene): keep the last band, else show the whole page.
         found = this.band != null ? this.band : new int[]{0, fh};
      } else if (best1 - best0 > fh * 3 / 4) {
         found = new int[]{0, fh};
      } else {
         found = new int[]{best0, best1};
      }

      this.bandFrame = frame;
      this.band = found;
      return found;
   }

   public void render(Graphics2D g, float mx, float my, StatusBar statusBar) {
      TikTokApp app = TikTokApp.get();
      app.shown();
      WebEngine.Status status = app.status();
      BufferedImage frame = status == WebEngine.Status.READY ? app.latestFrame() : null;
      if (frame != null && app.loginMode) {
         this.drawAt(g, frame, 1, 0.0F);
         this.drawLoginCard(g, mx, my);
      } else if (frame != null) {
         this.drawFeed(g, app, frame);
         g.drawImage(this.topShade, 0, 0, null);
         if (!this.pressed && !this.animating && !app.commentsOpen) {
            this.drawVideoControls(g, mx, my, app);
         }

         if (app.commentsOpen) {
            this.drawComments(g, app);
         }
      } else {
         g.setColor(Color.BLACK);
         g.fillRect(0, 0, W, H);
         this.drawStatusScreen(g, mx, my, app, status);
      }

      statusBar.draw(g);
      this.drawPill(g, "‹ Back", 12.0F, TOP_Y0, 130.0F, TOP_Y1, mx, my);
      if (app.loginMode) {
         this.drawPill(g, "Cancel", SIGNIN_X0, TOP_Y0, SIGNIN_X1, TOP_Y1, mx, my);
      } else if (status == WebEngine.Status.READY) {
         this.drawPill(g, TikTokApp.QUALITY_LABELS[TikTokApp.quality()], QUALITY_X0, TOP_Y0, QUALITY_X1, TOP_Y1, mx, my);
         if (this.showSignIn(app, status)) {
            this.drawPill(g, app.signedIn ? "Verify" : "Sign in", SIGNIN_X0, TOP_Y0, SIGNIN_X1, TOP_Y1, mx, my);
         }
      }

      String notice = app.takeNotice();
      if (notice != null) {
         this.showToast(notice);
      }

      if (!this.toast.isEmpty() && System.nanoTime() - this.toastNanos < 2_200_000_000L) {
         g.setFont(this.fontBold18);
         int tw = g.getFontMetrics().stringWidth(this.toast) + 40;
         g.setColor(new Color(0, 0, 0, 190));
         g.fill(new RoundRectangle2D.Float((W - tw) / 2.0F, 146.0F, tw, 44.0F, 44.0F, 44.0F));
         drawCentered(g, this.toast, this.fontBold18, 256.0F, 175.0F, Color.WHITE);
      }

   }

   private boolean showSignIn(TikTokApp app, WebEngine.Status status) {
      return status == WebEngine.Status.READY && !app.loginMode && app.stateSeen && (!app.signedIn || app.gate);
   }

   /** The video picture, moved by the current drag or slide animation. */
   private void drawFeed(Graphics2D g, TikTokApp app, BufferedImage frame) {
      long now = System.nanoTime();
      if (this.animating) {
         float t = Math.min(1.0F, (float)(now - this.animStart) / (float)this.animDuration);
         float e = 1.0F - (1.0F - t) * (1.0F - t) * (1.0F - t);
         float off = this.animFrom + (this.animTo - this.animFrom) * e;
         if (this.animCommit) {
            // The old picture leaves, the new one comes in right behind it.
            int span = this.animAxis == 1 ? H : W;
            float incoming = off - Math.signum(this.animTo) * span;
            boolean waiting = this.animAxis == 1 && app.waitingForSwitch(this.commitNanos);
            this.drawAt(g, this.snapshot, this.animAxis, off);
            if (waiting) {
               this.drawPlaceholder(g, this.animAxis, incoming, now);
            } else {
               this.drawAt(g, frame, this.animAxis, incoming);
            }
         } else {
            this.drawAt(g, frame, this.animAxis, off);
            this.drawNeighbor(g, off, now);
         }

         if (t >= 1.0F) {
            this.animating = false;
            this.holdForSwitch = this.animCommit && this.animAxis == 1;
         }
      } else if (this.pressed && this.pressTarget == 0 && this.axis != 0) {
         this.drawAt(g, frame, this.axis, this.dragOffset);
         this.drawNeighbor(g, this.dragOffset, now);
      } else if (this.holdForSwitch && app.waitingForSwitch(this.commitNanos)) {
         this.drawPlaceholder(g, 1, 0.0F, now);
      } else {
         this.holdForSwitch = false;
         this.drawAt(g, frame, 1, 0.0F);
      }
   }

   private void drawNeighbor(Graphics2D g, float off, long now) {
      if (Math.abs(off) >= 1.0F) {
         int span = this.currentAxis() == 1 ? H : W;
         this.drawPlaceholder(g, this.currentAxis(), off - Math.signum(off) * span, now);
      }
   }

   private int currentAxis() {
      return this.animating ? this.animAxis : (this.axis == 0 ? 1 : this.axis);
   }

   private void drawAt(Graphics2D g, BufferedImage img, int axis, float off) {
      int x = axis == 2 ? Math.round(off) : 0;
      int y = axis == 1 ? Math.round(off) : 0;
      if (x > -W && x < W && y > -H && y < H) {
         if (img.getWidth() == W && img.getHeight() == H) {
            g.drawImage(img, x, y, null);
         } else {
            Object old = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            g.drawImage(img, x, y, W, H, null);
            if (old != null) {
               g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, old);
            }
         }
      }
   }

   private void drawPlaceholder(Graphics2D g, int axis, float off, long now) {
      int x = axis == 2 ? Math.round(off) : 0;
      int y = axis == 1 ? Math.round(off) : 0;
      if (x > -W && x < W && y > -H && y < H) {
         g.setColor(PLACEHOLDER);
         g.fillRect(x, y, W, H);
         drawSpinner(g, x + W / 2.0F, y + H / 2.0F, now);
      }
   }

   private static void drawSpinner(Graphics2D g, float cx, float cy, long now) {
      float a = (float)(now / 1_000_000L % 1000L) / 1000.0F * 360.0F;
      g.setStroke(new BasicStroke(5.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.setColor(new Color(255, 255, 255, 170));
      g.draw(new Arc2D.Float(cx - 22.0F, cy - 22.0F, 44.0F, 44.0F, -a, 260.0F, Arc2D.OPEN));
   }

   private void drawVideoControls(Graphics2D g, float mx, float my, TikTokApp app) {
      this.drawRoundButton(g, BTN_X, LIKE_Y, mx, my);
      drawHeart(g, BTN_X, LIKE_Y, 22.0F, app.liked ? PINK : Color.WHITE, !app.liked);
      this.drawCount(g, app.likes, LIKE_Y);
      this.drawRoundButton(g, BTN_X, COMMENT_Y, mx, my);
      drawBubble(g, BTN_X, COMMENT_Y);
      this.drawCount(g, app.commentsCount, COMMENT_Y);
      this.drawRoundButton(g, BTN_X, SHARE_Y, mx, my);
      drawShareArrow(g, BTN_X, SHARE_Y);
      drawCentered(g, "Share", this.fontBold16, BTN_X, SHARE_Y + BTN_R + 18.0F, Color.WHITE);
      this.drawRoundButton(g, BTN_X, MUTE_Y, mx, my);
      drawSpeaker(g, BTN_X, MUTE_Y, app.muted);
      if (app.paused && app.userPaused) {
         g.setColor(new Color(0, 0, 0, 110));
         g.fill(new Ellipse2D.Float(206.0F, 496.0F, 100.0F, 100.0F));
         Path2D.Float tri = new Path2D.Float();
         tri.moveTo(242.0F, 520.0F);
         tri.lineTo(242.0F, 572.0F);
         tri.lineTo(284.0F, 546.0F);
         tri.closePath();
         g.setColor(new Color(255, 255, 255, 230));
         g.fill(tri);
      }

      if (app.likeFlashing()) {
         drawHeart(g, 256.0F, 546.0F, 70.0F, PINK, false);
      }

      if (app.photoCount > 1) {
         String label = Math.min(app.photoCount, app.photoIndex + 1) + "/" + app.photoCount;
         g.setColor(PILL);
         g.fill(new RoundRectangle2D.Float(214.0F, 140.0F, 84.0F, 34.0F, 34.0F, 34.0F));
         drawCentered(g, label, this.fontBold18, 256.0F, 163.0F, Color.WHITE);
      }

      if (app.gate) {
         g.setColor(new Color(0, 0, 0, 170));
         g.fill(new RoundRectangle2D.Float(24.0F, 186.0F, 464.0F, 64.0F, 22.0F, 22.0F));
         drawCentered(g, app.signedIn ? "TikTok wants a check. Tap Verify." : "Sign in to keep watching.", this.fontReg18, 256.0F, 225.0F, Color.WHITE);
      }
   }

   private void drawCount(Graphics2D g, String count, float y) {
      if (count != null && !count.isEmpty()) {
         drawCentered(g, count, this.fontBold16, BTN_X, y + BTN_R + 18.0F, Color.WHITE);
      }
   }

   private void drawComments(Graphics2D g, TikTokApp app) {
      float p = app.commentsProgress();
      float top = SHEET_TOP + (1.0F - p) * TikTokApp.SHEET_H;
      g.setColor(new Color(0, 0, 0, Math.round(90.0F * p)));
      g.fillRect(0, 0, W, Math.round(top));
      Shape oldClip = g.getClip();
      g.clip(new RoundRectangle2D.Float(0.0F, top, W, TikTokApp.SHEET_H + 30.0F, 30.0F, 30.0F));
      BufferedImage sheet = app.latestCommentsFrame();
      if (sheet != null) {
         if (sheet.getWidth() == W && sheet.getHeight() == TikTokApp.SHEET_H) {
            g.drawImage(sheet, 0, Math.round(top), null);
         } else {
            g.drawImage(sheet, 0, Math.round(top), W, TikTokApp.SHEET_H, null);
         }
      } else {
         g.setColor(SHEET_BG);
         g.fillRect(0, Math.round(top), W, TikTokApp.SHEET_H);
         drawSpinner(g, 256.0F, top + 160.0F, System.nanoTime());
      }

      g.setClip(oldClip);
   }

   private void drawLoginCard(Graphics2D g, float mx, float my) {
      g.setColor(new Color(0, 0, 0, 200));
      g.fill(new RoundRectangle2D.Float(16.0F, 892.0F, 480.0F, 140.0F, 26.0F, 26.0F));
      drawCentered(g, "Scan the code with TikTok on your phone", this.fontBold18, 256.0F, 924.0F, Color.WHITE);
      drawCentered(g, "Profile > menu > QR code scanner", this.fontReg18, 256.0F, 952.0F, GREY);
      boolean hover = inRect(mx, my, CENTER_BTN_X0, LOGIN_BTN_Y0, CENTER_BTN_X1, LOGIN_BTN_Y1);
      g.setColor(hover ? new Color(255, 255, 255, 60) : new Color(255, 255, 255, 34));
      g.fill(new RoundRectangle2D.Float(CENTER_BTN_X0, LOGIN_BTN_Y0, CENTER_BTN_X1 - CENTER_BTN_X0, LOGIN_BTN_Y1 - LOGIN_BTN_Y0, 48.0F, 48.0F));
      drawCentered(g, "Use a browser window", this.fontBold16, 256.0F, LOGIN_BTN_Y0 + 30.0F, Color.WHITE);
   }

   private void drawStatusScreen(Graphics2D g, float mx, float my, TikTokApp app, WebEngine.Status status) {
      drawLogo(g, 256.0F, 400.0F);
      String headline;
      String detail = "";
      String button = null;
      switch (status) {
         case NO_BROWSER:
            headline = "No Chrome or Edge found";
            detail = "TokTok plays in a hidden browser.";
            button = "Download Chrome";
            break;
         case INSTALLING:
            headline = "Downloading Chrome";
            detail = Math.round(app.installProgress() * 100.0F) + "%";
            break;
         case SIGN_IN:
            headline = app.verifying ? "Pass TikTok's check in the window" : "Sign in in the browser window";
            detail = app.verifying ? "Open a video's comments if no check shows. Tap Done after." : "Close it or tap Done when finished.";
            button = "Done";
            break;
         case FAILED:
            headline = "Couldn't start TokTok";
            detail = app.statusDetail();
            button = "Try again";
            break;
         case READY:
            headline = "Loading For You…";
            break;
         default:
            headline = "Starting the browser…";
      }

      drawCentered(g, headline, this.fontBold22, 256.0F, 540.0F, Color.WHITE);
      if (detail != null && !detail.isEmpty()) {
         drawCentered(g, ellipsize(g, detail, this.fontReg18, 440), this.fontReg18, 256.0F, 576.0F, GREY);
      }

      if (status == WebEngine.Status.INSTALLING) {
         g.setColor(new Color(255, 255, 255, 40));
         g.fill(new RoundRectangle2D.Float(126.0F, 600.0F, 260.0F, 10.0F, 10.0F, 10.0F));
         g.setColor(CYAN);
         g.fill(new RoundRectangle2D.Float(126.0F, 600.0F, 260.0F * Math.max(0.02F, app.installProgress()), 10.0F, 10.0F, 10.0F));
      }

      if (button != null) {
         boolean hover = mx >= CENTER_BTN_X0 && mx <= CENTER_BTN_X1 && my >= CENTER_BTN_Y0 && my <= CENTER_BTN_Y1;
         g.setColor(hover ? PINK.brighter() : PINK);
         g.fill(new RoundRectangle2D.Float(CENTER_BTN_X0, CENTER_BTN_Y0, CENTER_BTN_X1 - CENTER_BTN_X0, CENTER_BTN_Y1 - CENTER_BTN_Y0, 30.0F, 30.0F));
         drawCentered(g, button, this.fontBold22, 256.0F, CENTER_BTN_Y0 + 38.0F, Color.WHITE);
      }

      drawCentered(g, "Plays with Chrome or Edge on this PC", this.fontReg18, 256.0F, 990.0F, new Color(110, 115, 125));
   }

   // ------------------------------------------------------------------ input

   public boolean isPressed() {
      return this.pressed;
   }

   /** Mouse button went down on the app. Returns true when used; taps on the Back pill are left to the phone. */
   public boolean press(float mx, float my) {
      TikTokApp app = TikTokApp.get();
      WebEngine.Status status = app.status();
      if (my >= 1040.0F) {
         return false;
      } else if (status != WebEngine.Status.READY || app.latestFrame() == null) {
         if (mx >= CENTER_BTN_X0 && mx <= CENTER_BTN_X1 && my >= CENTER_BTN_Y0 && my <= CENTER_BTN_Y1) {
            switch (status) {
               case NO_BROWSER:
                  app.downloadBrowser();
                  break;
               case SIGN_IN:
                  app.finishSignIn();
                  break;
               case FAILED:
                  app.retry();
            }
         }

         return true;
      } else if (app.loginMode) {
         if (inRect(mx, my, SIGNIN_X0, TOP_Y0, SIGNIN_X1, TOP_Y1)) {
            app.cancelLogin();
         } else if (inRect(mx, my, CENTER_BTN_X0, LOGIN_BTN_Y0, CENTER_BTN_X1, LOGIN_BTN_Y1)) {
            app.signInWithWindow();
         } else if (my > TOP_Y1 && my < 892.0F) {
            app.pageTap(mx, my);
         }

         return true;
      } else if (app.commentsOpen) {
         if (my < SHEET_TOP) {
            app.closeComments();
         } else {
            this.beginPress(1, mx, my);
         }

         return true;
      } else if (inRect(mx, my, QUALITY_X0, TOP_Y0, QUALITY_X1, TOP_Y1)) {
         app.cycleQuality();
         this.showToast("Quality: " + TikTokApp.QUALITY_LABELS[TikTokApp.quality()]);
         return true;
      } else if (this.showSignIn(app, status) && inRect(mx, my, SIGNIN_X0, TOP_Y0, SIGNIN_X1, TOP_Y1)) {
         if (app.signedIn) {
            app.verifyWithWindow();
         } else {
            app.startQrLogin();
         }

         return true;
      } else if (inCircle(mx, my, BTN_X, LIKE_Y)) {
         app.toggleLike();
         return true;
      } else if (inCircle(mx, my, BTN_X, COMMENT_Y)) {
         app.openComments();
         return true;
      } else if (inCircle(mx, my, BTN_X, SHARE_Y)) {
         this.showToast(app.copyLink() ? "Link copied" : "This one can't be shared yet");
         return true;
      } else if (inCircle(mx, my, BTN_X, MUTE_Y)) {
         app.toggleMute();
         return true;
      } else if (my <= TOP_Y1) {
         return true;
      } else {
         this.beginPress(0, mx, my);
         return true;
      }
   }

   private void beginPress(int target, float mx, float my) {
      this.pressed = true;
      this.pressTarget = target;
      this.pressX = this.lastX = mx;
      this.pressY = this.lastY = my;
      this.lastMoveNanos = System.nanoTime();
      this.velocity = 0.0F;
      this.axis = 0;
      this.dragOffset = 0.0F;
   }

   public void drag(float mx, float my) {
      if (this.pressed) {
         TikTokApp app = TikTokApp.get();
         float dx = mx - this.pressX;
         float dy = my - this.pressY;
         if (this.axis == 0 && Math.max(Math.abs(dx), Math.abs(dy)) > SLOP) {
            this.axis = this.pressTarget == 0 && Math.abs(dx) > Math.abs(dy) && app.photoCount > 1 ? 2 : 1;
            this.animating = false;
         }

         long now = System.nanoTime();
         float stepY = my - this.lastY;
         float step = this.axis == 2 ? mx - this.lastX : stepY;
         float dt = Math.max(1.0F, (float)(now - this.lastMoveNanos) / 1_000_000.0F);
         this.velocity = this.velocity * 0.4F + step / dt * 0.6F;
         this.lastMoveNanos = now;
         this.lastX = mx;
         this.lastY = my;
         if (this.pressTarget == 1) {
            // Comments: dragging scrolls the list like a finger would.
            if (this.axis == 1 && stepY != 0.0F) {
               app.commentsWheel(mx, my - SHEET_TOP, -stepY * TikTokApp.VIEW_W / 512.0);
            }
         } else if (this.axis == 1) {
            this.dragOffset = dy;
         } else if (this.axis == 2) {
            // Resist past the first and last picture.
            boolean edge = dx > 0.0F && app.photoIndex <= 0 || dx < 0.0F && app.photoIndex >= app.photoCount - 1;
            this.dragOffset = edge ? dx * 0.3F : dx;
         }
      }
   }

   public void release(float mx, float my) {
      if (this.pressed) {
         this.drag(mx, my);
         this.pressed = false;
         TikTokApp app = TikTokApp.get();
         if (this.pressTarget == 1) {
            if (this.axis == 0) {
               app.commentsTap(mx, my - SHEET_TOP);
            }
         } else if (this.axis == 0) {
            this.tap();
         } else {
            int span = this.axis == 1 ? H : W;
            boolean stale = System.nanoTime() - this.lastMoveNanos > 120_000_000L;
            float speed = stale ? 0.0F : this.velocity;
            int dir = 0;
            if (Math.abs(this.dragOffset) > span * COMMIT_DISTANCE || Math.abs(speed) > FLING_SPEED && Math.abs(this.dragOffset) > 20.0F) {
               dir = (Math.abs(speed) > FLING_SPEED ? speed : this.dragOffset) < 0.0F ? 1 : -1;
            }

            if (this.axis == 2 && dir != 0) {
               int target = app.photoIndex + dir;
               if (target < 0 || target >= app.photoCount) {
                  dir = 0;
               }
            }

            if (dir == 0) {
               this.startAnim(this.axis, this.dragOffset, 0.0F, false, 200L);
            } else {
               this.commit(this.axis, dir, this.dragOffset, Math.abs(speed));
            }
         }

         this.axis = 0;
         this.dragOffset = 0.0F;
      }
   }

   /** Mouse wheel: one notch moves one video, or scrolls the open sheet. */
   public void scroll(double amount) {
      TikTokApp app = TikTokApp.get();
      if (amount != 0.0 && !this.pressed) {
         if (app.loginMode) {
            app.pageWheel(256.0F, 400.0F, -amount * 80.0);
         } else if (app.commentsOpen) {
            app.commentsWheel(256.0F, 200.0F, -amount * 100.0);
         } else {
            this.slide(1, amount < 0.0 ? 1 : -1);
         }
      }
   }

   private void tap() {
      long now = System.nanoTime();
      TikTokApp app = TikTokApp.get();
      if (this.pendingTap && now - this.lastTapNanos < DOUBLE_TAP_NANOS) {
         // Double tap: like (and undo the pause the first tap made).
         this.pendingTap = false;
         app.togglePause();
         if (!app.liked) {
            app.toggleLike();
         } else {
            app.flashLike();
         }
      } else {
         this.pendingTap = true;
         this.lastTapNanos = now;
         app.togglePause();
      }
   }

   private void slide(int axis, int dir) {
      if (!this.animating || !this.animCommit || System.nanoTime() - this.animStart >= this.animDuration * 6L / 10L) {
         this.commit(axis, dir, 0.0F, 0.0F);
      }
   }

   private void commit(int axis, int dir, float from, float speed) {
      TikTokApp app = TikTokApp.get();
      BufferedImage frame = app.latestFrame();
      if (frame != null && frame.getWidth() == W && frame.getHeight() == H) {
         int[] src = ((DataBufferInt)frame.getRaster().getDataBuffer()).getData();
         System.arraycopy(src, 0, this.snapshotPixels, 0, this.snapshotPixels.length);
      } else if (frame != null) {
         Graphics2D sg = this.snapshot.createGraphics();
         sg.drawImage(frame, 0, 0, W, H, null);
         sg.dispose();
      }

      int span = axis == 1 ? H : W;
      float to = dir > 0 ? -span : span;
      float remaining = Math.abs(to - from) / span;
      long duration = (long)(Math.max(0.45F, remaining) * 300.0F);
      if (speed > 1.2F) {
         duration = Math.max(140L, duration * 2L / 3L);
      }

      this.commitNanos = System.nanoTime();
      this.startAnim(axis, from, to, true, duration);
      if (axis == 1) {
         if (dir > 0) {
            app.next();
         } else {
            app.prev();
         }
      } else {
         app.photoStep(dir);
      }
   }

   private void startAnim(int axis, float from, float to, boolean commit, long durationMs) {
      this.animating = true;
      this.animAxis = axis;
      this.animFrom = from;
      this.animTo = to;
      this.animCommit = commit;
      this.animStart = System.nanoTime();
      this.animDuration = Math.max(1L, durationMs) * 1_000_000L;
      this.holdForSwitch = false;
   }

   private void showToast(String text) {
      this.toast = text;
      this.toastNanos = System.nanoTime();
   }

   /** Changes while something on screen moves. */
   public int stateHash() {
      int h = this.pressed ? 1 : 0;
      h = 31 * h + Math.round(this.dragOffset);
      h = 31 * h + (System.nanoTime() - this.toastNanos < 2_300_000_000L ? this.toast.hashCode() : 0);
      if (this.animating || this.holdForSwitch) {
         h = 31 * h + (int)(System.nanoTime() / 8_000_000L);
      }

      return h;
   }

   /** Draws the phone's status bar on top of the app. */
   public interface StatusBar {
      void draw(Graphics2D g);
   }

   // ------------------------------------------------------------------ drawing helpers

   private void drawPill(Graphics2D g, String label, float x0, float y0, float x1, float y1, float mx, float my) {
      boolean hover = inRect(mx, my, x0, y0, x1, y1);
      g.setColor(hover ? PILL_HOVER : PILL);
      g.fill(new RoundRectangle2D.Float(x0, y0, x1 - x0, y1 - y0, y1 - y0, y1 - y0));
      drawCentered(g, label, this.fontBold18, (x0 + x1) * 0.5F, (y0 + y1) * 0.5F + 7.0F, Color.WHITE);
   }

   private void drawRoundButton(Graphics2D g, float cx, float cy, float mx, float my) {
      g.setColor(inCircle(mx, my, cx, cy) ? PILL_HOVER : PILL);
      g.fill(new Ellipse2D.Float(cx - BTN_R, cy - BTN_R, BTN_R * 2.0F, BTN_R * 2.0F));
   }

   private static void drawHeart(Graphics2D g, float cx, float cy, float size, Color color, boolean outline) {
      float s = size / 22.0F;
      Path2D.Float p = new Path2D.Float();
      p.moveTo(cx, cy + 18.0F * s);
      p.curveTo(cx - 26.0F * s, cy + 2.0F * s, cx - 20.0F * s, cy - 20.0F * s, cx, cy - 9.0F * s);
      p.curveTo(cx + 20.0F * s, cy - 20.0F * s, cx + 26.0F * s, cy + 2.0F * s, cx, cy + 18.0F * s);
      p.closePath();
      g.setColor(color);
      if (outline) {
         g.setStroke(new BasicStroke(3.2F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
         g.draw(p);
      } else {
         g.fill(p);
      }
   }

   private static void drawBubble(Graphics2D g, float cx, float cy) {
      Path2D.Float p = new Path2D.Float();
      p.append(new RoundRectangle2D.Float(cx - 16.0F, cy - 13.0F, 32.0F, 23.0F, 14.0F, 14.0F), false);
      p.moveTo(cx - 6.0F, cy + 9.0F);
      p.lineTo(cx - 10.0F, cy + 17.0F);
      p.lineTo(cx + 2.0F, cy + 9.0F);
      g.setColor(Color.WHITE);
      g.fill(p);
      g.setColor(new Color(40, 40, 44));
      for (int i = -1; i <= 1; i++) {
         g.fill(new Ellipse2D.Float(cx + i * 8.0F - 2.5F, cy - 4.0F, 5.0F, 5.0F));
      }
   }

   private static void drawShareArrow(Graphics2D g, float cx, float cy) {
      Path2D.Float p = new Path2D.Float();
      p.moveTo(cx + 15.0F, cy - 2.0F);
      p.lineTo(cx + 2.0F, cy - 15.0F);
      p.lineTo(cx + 2.0F, cy - 8.0F);
      p.curveTo(cx - 12.0F, cy - 7.0F, cx - 16.0F, cy + 4.0F, cx - 16.0F, cy + 14.0F);
      p.curveTo(cx - 11.0F, cy + 5.0F, cx - 5.0F, cy + 3.0F, cx + 2.0F, cy + 3.0F);
      p.lineTo(cx + 2.0F, cy + 11.0F);
      p.closePath();
      g.setColor(Color.WHITE);
      g.fill(p);
   }

   private static void drawSpeaker(Graphics2D g, float cx, float cy, boolean muted) {
      Path2D.Float body = new Path2D.Float();
      body.moveTo(cx - 14.0F, cy - 6.0F);
      body.lineTo(cx - 7.0F, cy - 6.0F);
      body.lineTo(cx + 2.0F, cy - 14.0F);
      body.lineTo(cx + 2.0F, cy + 14.0F);
      body.lineTo(cx - 7.0F, cy + 6.0F);
      body.lineTo(cx - 14.0F, cy + 6.0F);
      body.closePath();
      g.setColor(Color.WHITE);
      g.fill(body);
      g.setStroke(new BasicStroke(3.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      if (muted) {
         g.draw(new Line2D.Float(cx + 7.0F, cy - 7.0F, cx + 17.0F, cy + 7.0F));
         g.draw(new Line2D.Float(cx + 17.0F, cy - 7.0F, cx + 7.0F, cy + 7.0F));
      } else {
         g.draw(new Arc2D.Float(cx - 2.0F, cy - 8.0F, 14.0F, 16.0F, -60.0F, 120.0F, Arc2D.OPEN));
         g.draw(new Arc2D.Float(cx - 4.0F, cy - 14.0F, 24.0F, 28.0F, -60.0F, 120.0F, Arc2D.OPEN));
      }
   }

   /** A plain note mark in the two app colors (not the TikTok logo). */
   private static void drawLogo(Graphics2D g, float cx, float cy) {
      g.setColor(new Color(30, 30, 34));
      g.fill(new RoundRectangle2D.Float(cx - 60.0F, cy - 60.0F, 120.0F, 120.0F, 34.0F, 34.0F));
      drawNote(g, cx - 3.0F, cy - 3.0F, CYAN);
      drawNote(g, cx + 3.0F, cy + 3.0F, PINK);
      drawNote(g, cx, cy, Color.WHITE);
   }

   private static void drawNote(Graphics2D g, float cx, float cy, Color c) {
      g.setColor(c);
      g.fill(new Ellipse2D.Float(cx - 28.0F, cy + 6.0F, 26.0F, 24.0F));
      g.fill(new Rectangle2D.Float(cx - 6.0F, cy - 34.0F, 8.0F, 56.0F));
      Path2D.Float flag = new Path2D.Float();
      flag.moveTo(cx + 2.0F, cy - 34.0F);
      flag.curveTo(cx + 10.0F, cy - 20.0F, cx + 26.0F, cy - 22.0F, cx + 28.0F, cy - 14.0F);
      flag.lineTo(cx + 28.0F, cy - 6.0F);
      flag.curveTo(cx + 20.0F, cy - 12.0F, cx + 10.0F, cy - 12.0F, cx + 2.0F, cy - 18.0F);
      flag.closePath();
      g.fill(flag);
   }

   private static String ellipsize(Graphics2D g, String text, Font font, int maxW) {
      FontMetrics fm = g.getFontMetrics(font);
      if (fm.stringWidth(text) <= maxW) {
         return text;
      } else {
         String t = text;

         while (t.length() > 1 && fm.stringWidth(t + "…") > maxW) {
            t = t.substring(0, t.length() - 1);
         }

         return t + "…";
      }
   }

   private static void drawCentered(Graphics2D g, String text, Font font, float cx, float baseline, Color color) {
      g.setFont(font);
      g.setColor(color);
      int w = g.getFontMetrics().stringWidth(text);
      g.drawString(text, cx - w * 0.5F, baseline);
   }

   static boolean inRect(float x, float y, float x0, float y0, float x1, float y1) {
      return x >= x0 && x <= x1 && y >= y0 && y <= y1;
   }

   static boolean inCircle(float x, float y, float cx, float cy) {
      float dx = x - cx;
      float dy = y - cy;
      return dx * dx + dy * dy <= (BTN_R + 6.0F) * (BTN_R + 6.0F);
   }
}
