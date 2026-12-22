package dev.ossphone.os.apps;

import dev.ossphone.os.PhoneApp;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.tiktok.TikTokApp;
import dev.ossphone.tiktok.TikTokRenderer;
import java.awt.Graphics2D;

/** The short-video app: TikTok's For You feed played by a hidden browser. */
public final class TikTokPhoneApp implements PhoneApp {
   private TikTokRenderer renderer;

   private TikTokRenderer renderer(PhoneOS os) {
      if (this.renderer == null) {
         this.renderer = new TikTokRenderer(os.fonts.system().thai(12.0F), os.fonts.system().thaiBold(12.0F));
      }

      return this.renderer;
   }

   private boolean land;
   private float landPressY;

   @Override
   public boolean landscape() {
      return !TikTokApp.get().commentsOpen();
   }

   @Override
   public void render(Graphics2D g, float mx, float my, PhoneOS os) {
      this.land = os.landscapeLayout();
      if (this.land) {
         this.renderer(os).renderLandscape(g, PhoneOS.LW, PhoneOS.LH);
      } else {
         this.renderer(os).render(g, mx, my, gg -> os.drawStatusBar(gg, true));
      }
   }

   @Override
   public boolean press(float x, float y, PhoneOS os) {
      if (this.land) {
         // Sideways: tap to pause, swipe up or down (or scroll) for the next or previous clip.
         this.landPressY = y;
         return true;
      }

      if (x >= 12.0F && x <= 130.0F && y >= 78.0F && y <= 126.0F) {
         os.goHome();
         return false;
      } else {
         return this.renderer(os).press(x, y);
      }
   }

   @Override
   public void drag(float x, float y, PhoneOS os) {
      if (this.land) {
         return;
      }

      if (this.renderer(os).isPressed()) {
         this.renderer(os).drag(x, y);
      }
   }

   @Override
   public void release(float x, float y, PhoneOS os) {
      if (this.land) {
         float dy = y - this.landPressY;
         if (dy < -60.0F) {
            TikTokApp.get().next();
         } else if (dy > 60.0F) {
            TikTokApp.get().prev();
         } else {
            TikTokApp.get().togglePause();
         }

         return;
      }

      if (this.renderer(os).isPressed()) {
         this.renderer(os).release(x, y);
      }
   }

   @Override
   public void scroll(float x, float y, double amount, PhoneOS os) {
      if (this.land) {
         if (amount < 0.0) {
            TikTokApp.get().next();
         } else {
            TikTokApp.get().prev();
         }

         return;
      }

      this.renderer(os).scroll(amount);
   }

   @Override
   public boolean back(PhoneOS os) {
      TikTokApp app = TikTokApp.get();
      if (app.commentsOpen()) {
         app.closeComments();
         return true;
      } else {
         return false;
      }
   }

   @Override
   public int stateHash() {
      return TikTokApp.get().stateHash() * 31 + (this.renderer == null ? 0 : this.renderer.stateHash());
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
