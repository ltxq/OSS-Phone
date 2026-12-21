package dev.ossphone.os.apps;

import dev.ossphone.os.Keys;

import dev.ossphone.os.Device;
import dev.ossphone.os.Hits;
import dev.ossphone.os.Icons;
import dev.ossphone.os.PhoneApp;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** Viewfinder of the game view; the shutter saves a clean photo (no phone, no HUD) to the screenshots folder. */
public final class CameraApp implements PhoneApp {
   private static final float VIEW_Y = 150.0F;
   private static final float VIEW_H = 682.0F;
   private static final float[] ZOOMS = {1.0F, 2.0F, 3.0F};
   private static final String[] ZOOM_LABELS = {"1×", "2", "3"};
   private static final float SHUTTER_Y = 960.0F;
   private final Hits hits = new Hits();
   private int zoom;
   private long flashAt;
   private boolean busy;
   private volatile BufferedImage lastPhoto;
   private volatile String message;
   private long messageAt;
   /** Front camera (selfie): the game switches to the front view while it is on. */
   private boolean front;

   /**
    * Sideways (top of the phone to the right): the controls stay at the phone's bottom end like a real camera, a
    * column on the left next to the home bar; the picture fills the rest.
    */
   private static final float LAND_VIEW_W = PhoneOS.LW - 150.0F;
   /** Where the picture starts (the controls column is left of it). */
   private static final float LAND_VIEW_X = PhoneOS.LW - LAND_VIEW_W;
   private volatile boolean land;

   @Override
   public boolean landscape() {
      return true;
   }

   private void renderLandscape(Graphics2D g, float mx, float my, PhoneOS os) {
      this.hits.clear();
      Device.get().photoAspect(LAND_VIEW_W / PhoneOS.LH);
      g.setColor(Color.BLACK);
      g.fillRect(0, 0, (int)PhoneOS.LW, (int)PhoneOS.LH);
      if (this.front) {
         Device.get().requestSelfie();
      }

      BufferedImage view = Device.get().viewfinder();
      boolean mirror = this.front && Device.get().selfieActive();
      int vx = (int)LAND_VIEW_X;
      int vw = (int)LAND_VIEW_W;
      int vh = (int)PhoneOS.LH;
      if (view != null) {
         float z = ZOOMS[this.zoom];
         float sw = view.getWidth() / z;
         float sh = view.getHeight() / z;
         if (sw / sh > LAND_VIEW_W / PhoneOS.LH) {
            sw = sh * (LAND_VIEW_W / PhoneOS.LH);
         } else {
            sh = sw / (LAND_VIEW_W / PhoneOS.LH);
         }

         float sx = (view.getWidth() - sw) * 0.5F;
         float sy = (view.getHeight() - sh) * 0.5F;
         g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
         if (mirror) {
            g.drawImage(view, vx + vw, 0, vx, vh, (int)sx, (int)sy, (int)(sx + sw), (int)(sy + sh), null);
         } else {
            g.drawImage(view, vx, 0, vx + vw, vh, (int)sx, (int)sy, (int)(sx + sw), (int)(sy + sh), null);
         }
      }

      g.setColor(new Color(255, 255, 255, 50));

      for (int i = 1; i < 3; i++) {
         g.fillRect(vx + vw * i / 3, 0, 1, vh);
         g.fillRect(vx, vh * i / 3, vw, 1);
      }

      // Zoom pills along the bottom of the picture.
      float pillW = 150.0F;
      float px = LAND_VIEW_X + (LAND_VIEW_W - pillW) * 0.5F;
      float py = PhoneOS.LH - 70.0F;
      g.setColor(new Color(0, 0, 0, 90));
      g.fill(Ui.round(px, py, pillW, 48.0F, 24.0F));

      for (int i = 0; i < ZOOMS.length; i++) {
         float cx = px + 25.0F + i * 50.0F;
         boolean on = i == this.zoom;
         g.setColor(new Color(0, 0, 0, on ? 150 : 70));
         g.fill(new Ellipse2D.Float(cx - (on ? 20.0F : 15.0F), py + 24.0F - (on ? 20.0F : 15.0F), on ? 40.0F : 30.0F, on ? 40.0F : 30.0F));
         Ui.center(g, os.fonts.semibold(on ? 16.0F : 14.0F), on ? Ui.YELLOW : Color.WHITE, ZOOM_LABELS[i], cx, py + 30.0F);
         int index = i;
         this.hits.add(cx - 25.0F, py, 50.0F, 48.0F, () -> this.zoom = index);
      }

      // Controls column on the left: last photo (top), shutter (middle), flip (bottom), as the portrait row
      // turned with the phone. Kept right of the home bar at the left edge.
      float cx = 100.0F;
      float cy = PhoneOS.LH * 0.5F;
      boolean down = this.busy || mx > cx - 46.0F && mx < cx + 46.0F && my > cy - 46.0F && my < cy + 46.0F;
      g.setColor(Color.WHITE);
      g.setStroke(new BasicStroke(5.0F));
      g.draw(new Ellipse2D.Float(cx - 42.0F, cy - 42.0F, 84.0F, 84.0F));
      float r = down ? 31.0F : 35.0F;
      g.setColor(down ? new Color(225, 225, 225) : Color.WHITE);
      g.fill(new Ellipse2D.Float(cx - r, cy - r, r * 2.0F, r * 2.0F));
      this.hits.add(cx - 46.0F, cy - 46.0F, 92.0F, 92.0F, () -> this.shoot());
      g.setColor(this.front ? new Color(70, 70, 74) : new Color(40, 40, 42));
      float flipY = PhoneOS.LH - 110.0F;
      g.fill(new Ellipse2D.Float(cx - 30.0F, flipY, 60.0F, 60.0F));
      Icons.FLIP.draw(g, cx, flipY + 30.0F, 32.0F, Color.WHITE);
      this.hits.add(cx - 30.0F, flipY, 60.0F, 60.0F, () -> {
         this.front = !this.front;
         this.zoom = 0;
      });
      float thumbY = 50.0F;
      Shape thumb = Ui.round(cx - 30.0F, thumbY, 60.0F, 60.0F, 10.0F);
      g.setColor(new Color(40, 40, 42));
      g.fill(thumb);
      BufferedImage last = this.lastPhoto;
      if (last != null) {
         Shape old = g.getClip();
         g.clip(thumb);
         g.drawImage(last, (int)(cx - 30.0F), (int)thumbY, 60, 60, null);
         g.setClip(old);
      }

      this.hits.add(cx - 30.0F, thumbY, 60.0F, 60.0F, () -> os.openApp("photos"));
      long since = System.currentTimeMillis() - this.flashAt;
      if (since < 220L) {
         g.setColor(new Color(0, 0, 0, (int)(255 * (1.0F - since / 220.0F))));
         g.fillRect(vx, 0, vw, vh);
      }

      String msg = this.message;
      if (msg != null && System.currentTimeMillis() - this.messageAt < 2500L) {
         float tw = Ui.width(g, os.fonts.semibold(17.0F), msg) + 36.0F;
         g.setColor(new Color(0, 0, 0, 160));
         g.fill(Ui.round(LAND_VIEW_X + (LAND_VIEW_W - tw) * 0.5F, 24.0F, tw, 40.0F, 20.0F));
         Ui.center(g, os.fonts.semibold(17.0F), Color.WHITE, msg, LAND_VIEW_X + LAND_VIEW_W * 0.5F, 50.0F);
      }
   }

   @Override
   public void render(Graphics2D g, float mx, float my, PhoneOS os) {
      this.land = os.landscapeLayout();
      if (this.land) {
         this.renderLandscape(g, mx, my, os);
         return;
      }

      Device.get().photoAspect(0.75F);
      this.hits.clear();
      g.setColor(Color.BLACK);
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      // Viewfinder: a 3:4 portrait slice from the middle of the game view.
      if (this.front) {
         Device.get().requestSelfie();
      }

      BufferedImage view = Device.get().viewfinder();
      boolean mirror = this.front && Device.get().selfieActive();
      if (view != null) {
         float z = ZOOMS[this.zoom];
         float sh = view.getHeight() / z;
         float sw = sh * (PhoneOS.W / VIEW_H);
         float sx = (view.getWidth() - sw) * 0.5F;
         float sy = (view.getHeight() - sh) * 0.5F;
         g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
         if (mirror) {
            // Front cameras show a mirror image, like looking in a mirror.
            g.drawImage(view, PhoneOS.W, (int)VIEW_Y, 0, (int)(VIEW_Y + VIEW_H), (int)sx, (int)sy, (int)(sx + sw), (int)(sy + sh), null);
         } else {
            g.drawImage(view, 0, (int)VIEW_Y, PhoneOS.W, (int)(VIEW_Y + VIEW_H), (int)sx, (int)sy, (int)(sx + sw), (int)(sy + sh), null);
         }
      }

      // Rule-of-thirds grid.
      g.setColor(new Color(255, 255, 255, 50));

      for (int i = 1; i < 3; i++) {
         g.fillRect(PhoneOS.W * i / 3, (int)VIEW_Y, 1, (int)VIEW_H);
         g.fillRect(0, (int)(VIEW_Y + VIEW_H * i / 3.0F), PhoneOS.W, 1);
      }

      // Top controls.
      g.setColor(new Color(255, 255, 255, 220));
      g.setStroke(new BasicStroke(2.6F));
      g.draw(new Ellipse2D.Float(28.0F, 82.0F, 40.0F, 40.0F));
      java.awt.geom.Path2D.Float bolt = new java.awt.geom.Path2D.Float();
      bolt.moveTo(51.0F, 89.0F);
      bolt.lineTo(41.0F, 104.0F);
      bolt.lineTo(48.0F, 104.0F);
      bolt.lineTo(45.0F, 115.0F);
      bolt.lineTo(56.0F, 99.0F);
      bolt.lineTo(49.0F, 99.0F);
      bolt.closePath();
      g.fill(bolt);
      g.draw(new Line2D.Float(36.0F, 90.0F, 60.0F, 114.0F));
      g.setColor(new Color(255, 255, 255, 60));
      g.fill(new Ellipse2D.Float(PhoneOS.W * 0.5F - 18.0F, 84.0F, 36.0F, 36.0F));
      java.awt.geom.Path2D.Float up = new java.awt.geom.Path2D.Float();
      up.moveTo(PhoneOS.W * 0.5F - 8.0F, 106.0F);
      up.lineTo(PhoneOS.W * 0.5F, 98.0F);
      up.lineTo(PhoneOS.W * 0.5F + 8.0F, 106.0F);
      g.setColor(Color.WHITE);
      g.draw(up);
      Ui.center(g, os.fonts.semibold(15.0F), Color.WHITE, "HDR", PhoneOS.W - 50.0F, 108.0F);
      // Zoom pills.
      float pillW = 150.0F;
      float px = (PhoneOS.W - pillW) * 0.5F;
      float py = VIEW_Y + VIEW_H - 66.0F;
      g.setColor(new Color(0, 0, 0, 90));
      g.fill(Ui.round(px, py, pillW, 48.0F, 24.0F));

      for (int i = 0; i < ZOOMS.length; i++) {
         float cx = px + 25.0F + i * 50.0F;
         boolean on = i == this.zoom;
         g.setColor(new Color(0, 0, 0, on ? 150 : 70));
         g.fill(new Ellipse2D.Float(cx - (on ? 20.0F : 15.0F), py + 24.0F - (on ? 20.0F : 15.0F), on ? 40.0F : 30.0F, on ? 40.0F : 30.0F));
         Ui.center(g, os.fonts.semibold(on ? 16.0F : 14.0F), on ? Ui.YELLOW : Color.WHITE, ZOOM_LABELS[i], cx, py + 30.0F);
         int index = i;
         this.hits.add(cx - 25.0F, py, 50.0F, 48.0F, () -> this.zoom = index);
      }

      // Modes.
      String[] modes = {"VIDEO", "PHOTO", "PORTRAIT"};
      float[] mxs = {PhoneOS.W * 0.5F - 104.0F, PhoneOS.W * 0.5F, PhoneOS.W * 0.5F + 116.0F};

      for (int i = 0; i < modes.length; i++) {
         Ui.center(g, os.fonts.semibold(17.0F), i == 1 ? Ui.YELLOW : Color.WHITE, modes[i], mxs[i], 870.0F);
      }

      // Shutter.
      float cx = PhoneOS.W * 0.5F;
      boolean down = this.busy || mx > cx - 46.0F && mx < cx + 46.0F && my > SHUTTER_Y - 46.0F && my < SHUTTER_Y + 46.0F;
      g.setColor(Color.WHITE);
      g.setStroke(new BasicStroke(5.0F));
      g.draw(new Ellipse2D.Float(cx - 42.0F, SHUTTER_Y - 42.0F, 84.0F, 84.0F));
      float r = down ? 31.0F : 35.0F;
      g.setColor(down ? new Color(225, 225, 225) : Color.WHITE);
      g.fill(new Ellipse2D.Float(cx - r, SHUTTER_Y - r, r * 2.0F, r * 2.0F));
      this.hits.add(cx - 46.0F, SHUTTER_Y - 46.0F, 92.0F, 92.0F, () -> this.shoot());
      // Last photo.
      Shape thumb = Ui.round(48.0F, SHUTTER_Y - 30.0F, 60.0F, 60.0F, 10.0F);
      g.setColor(new Color(40, 40, 42));
      g.fill(thumb);
      BufferedImage last = this.lastPhoto;
      if (last != null) {
         Shape old = g.getClip();
         g.clip(thumb);
         g.drawImage(last, 48, (int)SHUTTER_Y - 30, 60, 60, null);
         g.setClip(old);
      }

      this.hits.add(48.0F, SHUTTER_Y - 30.0F, 60.0F, 60.0F, () -> os.openApp("photos"));
      // Flip between the back camera and the front (selfie) camera.
      g.setColor(this.front ? new Color(70, 70, 74) : new Color(40, 40, 42));
      g.fill(new Ellipse2D.Float(PhoneOS.W - 108.0F, SHUTTER_Y - 30.0F, 60.0F, 60.0F));
      Icons.FLIP.draw(g, PhoneOS.W - 78.0F, SHUTTER_Y, 32.0F, Color.WHITE);
      this.hits.add(PhoneOS.W - 108.0F, SHUTTER_Y - 30.0F, 60.0F, 60.0F, () -> {
         this.front = !this.front;
         this.zoom = 0;
      });
      // How to aim, shown briefly when the camera opens.
      if (System.currentTimeMillis() - this.openedAt < 3500L) {
         String tip = "Hold left click to aim  \u2022  Right click to shoot";
         float tw = Ui.width(g, os.fonts.semibold(15.0F), tip) + 30.0F;
         g.setColor(new Color(0, 0, 0, 150));
         g.fill(Ui.round((PhoneOS.W - tw) * 0.5F, VIEW_Y + VIEW_H - 120.0F, tw, 36.0F, 18.0F));
         Ui.center(g, os.fonts.semibold(15.0F), Color.WHITE, tip, PhoneOS.W * 0.5F, VIEW_Y + VIEW_H - 96.0F);
      }
      // Shutter flash.
      long since = System.currentTimeMillis() - this.flashAt;
      if (since < 220L) {
         g.setColor(new Color(0, 0, 0, (int)(255 * (1.0F - since / 220.0F))));
         g.fillRect(0, (int)VIEW_Y, PhoneOS.W, (int)VIEW_H);
      }

      String msg = this.message;
      if (msg != null && System.currentTimeMillis() - this.messageAt < 2500L) {
         float tw = Ui.width(g, os.fonts.semibold(17.0F), msg) + 36.0F;
         g.setColor(new Color(0, 0, 0, 160));
         g.fill(Ui.round((PhoneOS.W - tw) * 0.5F, VIEW_Y + 20.0F, tw, 40.0F, 20.0F));
         Ui.center(g, os.fonts.semibold(17.0F), Color.WHITE, msg, PhoneOS.W * 0.5F, VIEW_Y + 46.0F);
      }
   }

   private void shoot() {
      if (!this.busy) {
         this.busy = true;
         this.flashAt = System.currentTimeMillis();
         Device.get().takePhoto(ZOOMS[this.zoom], path -> {
            this.busy = false;
            this.messageAt = System.currentTimeMillis();
            if (path == null) {
               this.message = "Couldn't take the photo";
            } else {
               this.message = "Saved to Photos";
               this.lastPhoto = thumbnail(path);
            }
         });
      }
   }

   static BufferedImage thumbnail(Path path) {
      try {
         BufferedImage img = ImageIO.read(path.toFile());
         if (img == null) {
            return null;
         } else {
            int side = Math.min(img.getWidth(), img.getHeight());
            BufferedImage out = new BufferedImage(120, 120, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = out.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            int sx = (img.getWidth() - side) / 2;
            int sy = (img.getHeight() - side) / 2;
            g.drawImage(img, 0, 0, 120, 120, sx, sy, sx + side, sy + side, null);
            g.dispose();
            return out;
         }
      } catch (Exception var7) {
         return null;
      }
   }

   private long openedAt;

   @Override
   public void opened(PhoneOS os) {
      this.openedAt = System.currentTimeMillis();
   }

   @Override
   public void closed() {
      this.front = false;
   }

   @Override
   public boolean secondaryClick(PhoneOS os) {
      this.shoot();
      return true;
   }

   @Override
   public boolean grabsLook(float x, float y) {
      if (this.land) {
         boolean onPills = y >= PhoneOS.LH - 74.0F && Math.abs(x - (LAND_VIEW_X + LAND_VIEW_W * 0.5F)) < 80.0F;
         return x >= LAND_VIEW_X && !onPills;
      }

      // The live picture, except the zoom pills at its bottom.
      boolean onView = y >= VIEW_Y && y <= VIEW_Y + VIEW_H;
      boolean onPills = y >= VIEW_Y + VIEW_H - 70.0F && Math.abs(x - PhoneOS.W * 0.5F) < 80.0F;
      return onView && !onPills;
   }

   @Override
   public boolean press(float x, float y, PhoneOS os) {
      this.hits.press(x, y);
      return false;
   }

   @Override
   public void scroll(float x, float y, double amount, PhoneOS os) {
      this.zoom = Math.max(0, Math.min(ZOOMS.length - 1, this.zoom + (amount > 0.0 ? 1 : -1)));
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
      // Live view: redraw about 20 times a second.
      return this.hits.revision() * 31 + (int)(System.currentTimeMillis() / 50L);
   }

   @Override
   public boolean darkStatusBar() {
      return true;
   }
}
