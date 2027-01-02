package dev.ossphone.os.apps;

import dev.ossphone.OssConfig;
import dev.ossphone.comms.Comms;
import dev.ossphone.comms.CommsStore;
import dev.ossphone.os.PhoneApp;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.tiktok.TikTokApp;
import dev.ossphone.tiktok.TikTokRenderer;
import java.awt.Graphics2D;

/** The short-video app: TikTok's For You feed played by a hidden browser. */
public final class TikTokPhoneApp implements PhoneApp {
   private static volatile boolean inboxOpen;
   /** A clip was chosen in a chat: it is to be seen, not the inbox. */
   private static volatile boolean toClips;

   private TikTokRenderer renderer;
   private final MessagesApp inbox = new MessagesApp(this::leaveInbox);
   private final SendSheet sheet = new SendSheet(this::copy);

   /** The inbox is what TokTok shows now. */
   static boolean inboxOpen() {
      return inboxOpen;
   }

   /** Plays the clip of this link. False if TokTok is not on the phone. */
   static boolean watch(PhoneOS os, String link) {
      if (!os.installed("tiktok")) {
         return false;
      }

      TikTokApp.get().openUrl(link);
      toClips = true;
      if (!os.showing("tiktok")) {
         os.openApp("tiktok");
      }

      return true;
   }

   private void openInbox() {
      inboxOpen = true;
      this.sheet.close();
      OssConfig.get().setInboxSeen(System.currentTimeMillis());
      // Nothing plays behind the chats.
      TikTokApp.get().hidden();
   }

   private void leaveInbox() {
      if (inboxOpen) {
         inboxOpen = false;
         this.inbox.closed();
         OssConfig.get().setInboxSeen(System.currentTimeMillis());
      }
   }

   private void copy(String link) {
      TikTokApp.copy(link);
      this.renderer.showToast("Link copied");
   }

   private TikTokRenderer renderer(PhoneOS os) {
      if (this.renderer == null) {
         this.renderer = new TikTokRenderer(os.fonts.system().thai(12.0F), os.fonts.system().thaiBold(12.0F), this.sheet::open, this::openInbox);
      }

      return this.renderer;
   }

   private boolean land;
   private float landPressY;

   @Override
   public boolean landscape() {
      return !inboxOpen && !this.sheet.open();
   }

   @Override
   public void render(Graphics2D g, float mx, float my, PhoneOS os) {
      if (toClips) {
         toClips = false;
         this.sheet.close();
         this.leaveInbox();
      }

      if (inboxOpen) {
         this.land = false;
         this.inbox.render(g, mx, my, os);
         return;
      }

      if (os.inFront(this)) {
         TikTokApp.get().shown();
      }

      CommsStore store = Comms.get().store();
      this.renderer(os).fresh = store == null ? 0 : store.since(OssConfig.get().inboxSeen());

      this.land = os.landscapeLayout();
      if (this.land) {
         this.renderer(os).renderLandscape(g, PhoneOS.LW, PhoneOS.LH);
      } else {
         this.renderer(os).render(g, mx, my, gg -> os.drawStatusBar(gg, true));
         if (this.sheet.open()) {
            this.sheet.render(g, os);
         }
      }
   }

   @Override
   public boolean press(float x, float y, PhoneOS os) {
      if (inboxOpen) {
         return this.inbox.press(x, y, os);
      }

      if (this.sheet.open()) {
         this.sheet.hits.press(x, y);
         return false;
      }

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
      if (inboxOpen) {
         this.inbox.scroll(x, y, amount, os);
         return;
      }

      if (this.sheet.open()) {
         this.sheet.scroll(amount);
         return;
      }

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
      if (inboxOpen) {
         if (!this.inbox.back(os)) {
            this.leaveInbox();
         }

         return true;
      }

      if (this.sheet.open()) {
         this.sheet.close();
         return true;
      }

      return false;
   }

   @Override
   public boolean secondaryClick(PhoneOS os) {
      return inboxOpen && this.inbox.secondaryClick(os);
   }

   @Override
   public boolean wantsText() {
      return inboxOpen && this.inbox.wantsText();
   }

   @Override
   public boolean typed(String text, PhoneOS os) {
      return inboxOpen && this.inbox.typed(text, os);
   }

   @Override
   public boolean key(int key, PhoneOS os) {
      return inboxOpen && this.inbox.key(key, os);
   }

   @Override
   public boolean quit(PhoneOS os) {
      inboxOpen = false;
      TikTokApp.get().quit();
      return true;
   }

   @Override
   public void closed() {
      this.sheet.close();
      if (inboxOpen) {
         this.inbox.closed();
         OssConfig.get().setInboxSeen(System.currentTimeMillis());
      }
   }

   @Override
   public void hidden() {
      TikTokApp.get().hidden();
   }

   @Override
   public int hover(float mx, float my) {
      return inboxOpen ? this.inbox.hover(mx, my) : this.land || this.renderer == null ? 0 : this.renderer.hover(mx, my);
   }

   @Override
   public int stateHash() {
      if (inboxOpen) {
         return this.inbox.stateHash() + (toClips ? 1 : 0);
      }

      return (TikTokApp.get().stateHash() * 31 + (this.renderer == null ? 0 : this.renderer.stateHash())) * 31 + this.sheet.hits.revision() + Comms.get().revision() * 17;
   }

   @Override
   public boolean darkStatusBar() {
      return !inboxOpen || this.inbox.darkStatusBar();
   }

   @Override
   public boolean drawsOwnStatusBar() {
      return !inboxOpen;
   }
}
