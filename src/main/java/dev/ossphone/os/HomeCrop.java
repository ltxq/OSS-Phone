package dev.ossphone.os;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.function.Consumer;

/** Which part of a picture is seen on a widget or an icon: drag moves it, the wheel or the slider scales it. */
final class HomeCrop {
   static final double MOST = 6.0;
   private static final float BAR_X = 96.0F;
   private static final float BAR_W = PhoneOS.W - 2.0F * BAR_X;
   private static final float BAR_Y = 942.0F;
   private static final float MID_Y = 510.0F;
   private final HomeLayout.Pic pic;
   private final Consumer<HomeLayout.Pic> done;
   private final float w;
   private final float h;
   private final float r;
   private boolean sliding;
   private boolean moving;
   private float lastX;
   private float lastY;
   private int revision;

   /** For a place of w x h with corners r. {@code done} gets the chosen part, or null if it was cancelled. */
   HomeCrop(HomeLayout.Pic from, float w, float h, float r, Consumer<HomeLayout.Pic> done) {
      this.pic = new HomeLayout.Pic(from.img, from.cx, from.cy, from.z);
      this.done = done;
      float k = Math.min(420.0F / w, 560.0F / h);
      this.w = w * k;
      this.h = h * k;
      this.r = Math.min(r * k, this.h * 0.5F);
   }

   private float left() {
      return (PhoneOS.W - this.w) * 0.5F;
   }

   private float top() {
      return MID_Y - this.h * 0.5F;
   }

   /** The middle is where the picture really lies: it never leaves a gap. */
   private void keepInside() {
      this.pic.z = Math.max(1.0, Math.min(MOST, this.pic.z));
      BufferedImage p = HomePictures.get(this.pic.img);
      if (p != null) {
         double[] at = HomePictures.lay(p, this.pic, this.w, this.h);
         this.pic.cx = (this.w * 0.5 - at[0]) / at[2];
         this.pic.cy = (this.h * 0.5 - at[1]) / at[3];
      }

      this.revision++;
   }

   /** What is at this place of the screen stays there. */
   private void zoom(double z, float x, float y) {
      BufferedImage p = HomePictures.get(this.pic.img);
      if (p == null) {
         return;
      }

      double[] at = HomePictures.lay(p, this.pic, this.w, this.h);
      double ox = x - this.left() - this.w * 0.5;
      double oy = y - this.top() - this.h * 0.5;
      double px = this.pic.cx + ox / at[2];
      double py = this.pic.cy + oy / at[3];
      double was = this.pic.z;
      this.pic.z = Math.max(1.0, Math.min(MOST, z));
      this.pic.cx = px - ox / (at[2] * this.pic.z / was);
      this.pic.cy = py - oy / (at[3] * this.pic.z / was);
      this.keepInside();
   }

   void draw(Graphics2D g, PhoneOS os) {
      g.setColor(new Color(12, 13, 16));
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      BufferedImage p = HomePictures.get(this.pic.img);
      Shape window = Ui.round(this.left(), this.top(), this.w, this.h, this.r);
      if (p != null) {
         double[] at = HomePictures.lay(p, this.pic, this.w, this.h);
         AffineTransform t = AffineTransform.getTranslateInstance(this.left() + at[0], this.top() + at[1]);
         t.scale(at[2] / p.getWidth(), at[3] / p.getHeight());
         g.drawImage(p, t, null);
         Area rest = new Area(new Rectangle2D.Float(0.0F, 0.0F, PhoneOS.W, PhoneOS.H));
         rest.subtract(new Area(window));
         g.setColor(new Color(12, 13, 16, 178));
         g.fill(rest);
      } else {
         Ui.center(g, os.fonts.regular(18.0F), HomeSheet.DIM, HomePictures.missing(this.pic.img) ? "This picture is gone" : "Getting it ready\u2026", PhoneOS.W * 0.5F, MID_Y);
      }

      g.setColor(Color.WHITE);
      g.setStroke(new java.awt.BasicStroke(2.0F));
      g.draw(window);
      HomeSheet.button(g, os, 28.0F, 76.0F, 104.0F, "Cancel", HomeSheet.WELL, Color.WHITE);
      HomeSheet.button(g, os, PhoneOS.W - 128.0F, 76.0F, 100.0F, "Use it", HomeSheet.BLUE, Color.WHITE);
      Ui.center(g, os.fonts.regular(17.0F), Color.WHITE, "Drag to move, scroll to zoom", PhoneOS.W * 0.5F, BAR_Y - 34.0F);
      float at = BAR_X + BAR_W * (float)(Math.log(this.pic.z) / Math.log(MOST));
      Ui.center(g, os.fonts.regular(26.0F), Color.WHITE, "\u2212", BAR_X - 36.0F, BAR_Y + 9.0F);
      Ui.center(g, os.fonts.regular(26.0F), Color.WHITE, "+", BAR_X + BAR_W + 36.0F, BAR_Y + 9.0F);
      g.setColor(new Color(255, 255, 255, 90));
      g.fill(Ui.round(BAR_X, BAR_Y - 2.5F, BAR_W, 5.0F, 2.5F));
      g.setColor(Color.WHITE);
      g.fill(Ui.round(BAR_X, BAR_Y - 2.5F, at - BAR_X, 5.0F, 2.5F));
      g.fill(new Ellipse2D.Float(at - 13.0F, BAR_Y - 13.0F, 26.0F, 26.0F));
   }

   void press(float x, float y) {
      this.lastX = x;
      this.lastY = y;
      if (y > 60.0F && y < 142.0F && x < 150.0F) {
         this.done.accept(null);
      } else if (y > 60.0F && y < 142.0F && x > PhoneOS.W - 146.0F) {
         if (HomePictures.get(this.pic.img) != null) {
            this.keepInside();
            this.done.accept(this.pic);
         }
      } else if (Math.abs(y - BAR_Y) < 26.0F) {
         if (x < BAR_X - 14.0F) {
            this.zoom(this.pic.z / 1.25, PhoneOS.W * 0.5F, MID_Y);
         } else if (x > BAR_X + BAR_W + 14.0F) {
            this.zoom(this.pic.z * 1.25, PhoneOS.W * 0.5F, MID_Y);
         } else {
            this.sliding = true;
            this.drag(x, y);
         }
      } else {
         this.moving = true;
      }
   }

   void drag(float x, float y) {
      if (this.sliding) {
         this.zoom(Math.pow(MOST, Math.max(0.0F, Math.min(1.0F, (x - BAR_X) / BAR_W))), PhoneOS.W * 0.5F, MID_Y);
      } else if (this.moving) {
         BufferedImage p = HomePictures.get(this.pic.img);
         if (p != null) {
            double[] at = HomePictures.lay(p, this.pic, this.w, this.h);
            this.pic.cx -= (x - this.lastX) / at[2];
            this.pic.cy -= (y - this.lastY) / at[3];
            this.keepInside();
         }
      }

      this.lastX = x;
      this.lastY = y;
   }

   void release() {
      this.sliding = false;
      this.moving = false;
   }

   void scroll(float x, float y, double amount) {
      this.zoom(this.pic.z * Math.pow(1.12, Math.max(-5.0, Math.min(5.0, amount))), x, y);
   }

   void cancel() {
      this.done.accept(null);
   }

   int hash() {
      return this.revision;
   }
}
