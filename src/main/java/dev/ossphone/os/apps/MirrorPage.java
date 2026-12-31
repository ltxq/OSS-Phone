package dev.ossphone.os.apps;

import dev.ossphone.comms.Comms;
import dev.ossphone.comms.Remote;
import dev.ossphone.os.Hits;
import dev.ossphone.os.Icons;
import dev.ossphone.os.Keys;
import dev.ossphone.os.PhoneApp;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;

/** Settings, Real Phone, Its Screen: the player's own real phone on this one. Its screen as it is now, to be touched and written on. The OSS Link app shares it. */
final class MirrorPage implements PhoneApp {
   /** Where the picture may be, upright: below the status bar, above the three buttons. */
   private static final float TOP = 58.0F;
   private static final float BAR = 966.0F;
   /** The end of the buttons: what follows belongs to this phone's own home bar. */
   private static final float END = 1036.0F;
   private static final Color DIM = new Color(255, 255, 255, 70);
   private final Hits hits = new Hits();
   private final PhoneApp settings;
   private final Runnable leave;
   private boolean land;
   /** How the real phone was held in the picture before: this one turns when that one does. */
   private Boolean wide;
   private PhoneOS turned;
   /** Where the picture is now. */
   private float px;
   private float py;
   private float pw;
   private float ph;
   private boolean finger;

   /** {@code settings}: the app this page is in. {@code leave}: back to where it was opened. */
   MirrorPage(PhoneApp settings, Runnable leave) {
      this.settings = settings;
      this.leave = leave;
   }

   /** The real screen is to be seen: this page has all of the phone for itself. */
   boolean shown() {
      return this.pw > 0.0F;
   }

   private static Remote remote() {
      return Comms.get().remote();
   }

   private static boolean live() {
      Remote r = remote();
      return r != null && r.shares();
   }

   @Override
   public void render(Graphics2D g, float mx, float my, PhoneOS os) {
      this.hits.clear();
      this.land = os.landscapeLayout();
      Remote r = remote();
      boolean front = os.inFront(this.settings);
      if (r != null && front) {
         r.watchMine(true);
      }

      float w = this.land ? PhoneOS.LW : PhoneOS.W;
      float h = this.land ? PhoneOS.LH : PhoneOS.H;
      BufferedImage now = r != null && r.shares() ? r.mine() : null;
      if (now == null) {
         this.pw = 0.0F;
         if (this.land || front && this.turned != null) {
            this.straighten();
         }

         g.setColor(this.land ? Color.BLACK : Ui.GROUPED_BG);
         g.fillRect(0, 0, (int)w + 1, (int)h + 1);
         if (!this.land) {
            this.how(g, os, r);
         }

         return;
      }

      g.setColor(Color.BLACK);
      g.fillRect(0, 0, (int)w + 1, (int)h + 1);
      boolean wide = now.getWidth() > now.getHeight();
      if (front && (this.wide == null || this.wide != wide)) {
         this.wide = wide;
         this.turned = wide ? os : null;
         os.setLandscape(wide);
      }

      this.place(now.getWidth(), now.getHeight());
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      g.drawImage(now, Math.round(this.px), Math.round(this.py), Math.round(this.pw), Math.round(this.ph), null);
      this.buttons(g, r);
      if (!this.land) {
         os.drawStatusBar(g, true);
      }
   }

   /** As large as it goes without cutting anything off. */
   void place(int w, int h) {
      float areaX = 0.0F;
      float areaY = this.land ? 0.0F : TOP;
      float areaW = this.land ? BAR : PhoneOS.W;
      float areaH = this.land ? PhoneOS.LH : BAR - TOP;
      float k = Math.min(areaW / w, areaH / h);
      this.pw = w * k;
      this.ph = h * k;
      this.px = areaX + (areaW - this.pw) * 0.5F;
      this.py = areaY + (areaH - this.ph) * 0.5F;
   }

   /** The three buttons of the real phone and the keyboard: below the picture, or beside it. */
   private void buttons(Graphics2D g, Remote r) {
      boolean hand = r.hand();
      String[] all = {"recents", "home", "back", "keys"};
      float mid = (BAR + END) * 0.5F;
      for (int i = 0; i < all.length; i++) {
         String what = all[i];
         float along = (i + 0.5F) / all.length;
         float cx = this.land ? mid : PhoneOS.W * along;
         float cy = this.land ? PhoneOS.LH * along : mid;
         boolean on = what.equals("keys") && r.writes();
         glyph(g, what, cx, cy, !hand ? DIM : on ? Ui.GREEN : Color.WHITE);
         if (hand) {
            float half = 35.0F;
            this.hits.add(cx - (this.land ? half : 60.0F), cy - (this.land ? 60.0F : half), this.land ? half * 2.0F : 120.0F, this.land ? 120.0F : half * 2.0F, what.equals("keys") ? () -> r.setWrites(!r.writes()) : () -> r.pressKey(what));
         }
      }
   }

   private static void glyph(Graphics2D g, String what, float cx, float cy, Color c) {
      g.setColor(c);
      g.setStroke(new BasicStroke(3.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      switch (what) {
         case "recents" -> g.draw(new RoundRectangle2D.Float(cx - 10.0F, cy - 10.0F, 20.0F, 20.0F, 6.0F, 6.0F));
         case "home" -> g.draw(new Ellipse2D.Float(cx - 11.0F, cy - 11.0F, 22.0F, 22.0F));
         case "back" -> {
            Path2D.Float p = new Path2D.Float();
            p.moveTo(cx + 8.0F, cy - 11.0F);
            p.lineTo(cx - 10.0F, cy);
            p.lineTo(cx + 8.0F, cy + 11.0F);
            p.closePath();
            g.draw(p);
         }
         default -> {
            g.draw(new RoundRectangle2D.Float(cx - 17.0F, cy - 11.0F, 34.0F, 22.0F, 7.0F, 7.0F));
            for (int i = 0; i < 4; i++) {
               g.fill(new Ellipse2D.Float(cx - 11.5F + i * 7.0F, cy - 5.5F, 3.0F, 3.0F));
            }

            g.fill(new RoundRectangle2D.Float(cx - 8.0F, cy + 3.0F, 16.0F, 3.0F, 3.0F, 3.0F));
         }
      }
   }

   /** Nothing to see yet: what is still to be done, one thing at a time. */
   private void how(Graphics2D g, PhoneOS os, Remote r) {
      float mid = PhoneOS.W * 0.5F;
      RemotePage.PHONE.draw(g, mid, 330.0F, 120.0F, Ui.BLUE);
      Ui.center(g, os.fonts.semibold(30.0F), Ui.LABEL, "Real Phone", mid, 450.0F);
      boolean set = r != null && r.on() && !r.devices().isEmpty();
      String text = !set ? "See your own Android phone here and control it. First pair it with the OSS Link app."
         : !r.anyConnected() ? "Open the OSS Link app on your phone and choose this game."
         : r.shares() ? "Connecting\u2026"
         : r.canShare() ? "In the OSS Link app, tap \"Show my screen in the game\" and allow it."
         : "The app on your phone can't show its screen. This needs OSS Link 0.3.0 or newer on Android.";
      float y = 500.0F;
      for (String s : Ui.lines(g, os.fonts.regular(20.0F), text, PhoneOS.W - 90.0F)) {
         Ui.center(g, os.fonts.regular(20.0F), Ui.SECONDARY, s, mid, y);
         y += 28.0F;
      }

      if (!set) {
         y += 24.0F;
         g.setColor(Ui.BLUE);
         g.fill(Ui.round(mid - 120.0F, y, 240.0F, 58.0F, 29.0F));
         Ui.center(g, os.fonts.semibold(21.0F), Color.WHITE, "Set Up", mid, y + 37.0F);
         this.hits.add(mid - 120.0F, y, 240.0F, 58.0F, this.leave);
      } else if (r.anyConnected() && r.canShare() && !r.shares()) {
         y += 20.0F;
         for (String s : Ui.lines(g, os.fonts.regular(16.0F), "Everything on that screen is shown here, also messages and codes: think of it when you stream or show this phone to others.", PhoneOS.W - 90.0F)) {
            Ui.center(g, os.fonts.regular(16.0F), Ui.SECONDARY, s, mid, y);
            y += 23.0F;
         }
      }
   }

   // ------------------------------------------------------------ the finger

   /** 0 to 1 over the real screen; {@code out}: also from beside it. */
   private float[] at(float x, float y, boolean out) {
      if (this.pw <= 0.0F) {
         return null;
      }

      float fx = (x - this.px) / this.pw;
      float fy = (y - this.py) / this.ph;
      return !out && (fx < 0.0F || fx > 1.0F || fy < 0.0F || fy > 1.0F) ? null : new float[]{Math.max(0.0F, Math.min(1.0F, fx)), Math.max(0.0F, Math.min(1.0F, fy))};
   }

   @Override
   public boolean press(float x, float y, PhoneOS os) {
      if (this.hits.press(x, y)) {
         return false;
      }

      float[] at = this.at(x, y, false);
      this.finger = at != null && live() && remote().hand();
      if (this.finger) {
         remote().touch("d", at[0], at[1]);
      }

      return this.finger;
   }

   @Override
   public void drag(float x, float y, PhoneOS os) {
      float[] at = this.finger ? this.at(x, y, true) : null;
      if (at != null) {
         remote().touch("m", at[0], at[1]);
      }
   }

   @Override
   public void release(float x, float y, PhoneOS os) {
      this.drag(x, y, os);
      this.lift(x, y);
   }

   private void lift(float x, float y) {
      if (this.finger) {
         this.finger = false;
         float[] at = this.at(x, y, true);
         remote().touch("u", at == null ? 0.0F : at[0], at == null ? 0.0F : at[1]);
      }
   }

   @Override
   public void scroll(float x, float y, double amount, PhoneOS os) {
      float[] at = this.at(x, y, false);
      if (at != null && live() && !this.finger) {
         remote().wheel(at[0], at[1], (float)Math.max(-3.0, Math.min(3.0, amount)));
      }
   }

   // ------------------------------------------------------------ writing

   @Override
   public boolean wantsText() {
      Remote r = remote();
      return r != null && r.writes();
   }

   @Override
   public boolean typed(String text, PhoneOS os) {
      if (!this.wantsText()) {
         return false;
      }

      remote().write(text);
      return true;
   }

   @Override
   public boolean pasted(String text, PhoneOS os) {
      return this.typed(text, os);
   }

   @Override
   public boolean key(int key, PhoneOS os) {
      if (!this.wantsText()) {
         return false;
      }

      String what = key == Keys.BACKSPACE ? "backspace" : key == Keys.ENTER ? "enter" : key == Keys.LEFT ? "left" : key == Keys.RIGHT ? "right" : null;
      if (what != null) {
         remote().pressKey(what);
      }

      return what != null;
   }

   // ------------------------------------------------------------ coming and going

   private void straighten() {
      if (this.turned != null) {
         this.turned.setLandscape(false);
         this.turned = null;
      }

      this.wide = null;
   }

   @Override
   public void hidden() {
      this.lift(0.0F, 0.0F);
      Remote r = remote();
      if (r != null) {
         r.watchMine(false);
      }
   }

   @Override
   public void closed() {
      this.straighten();
   }

   @Override
   public boolean moving() {
      return live();
   }

   @Override
   public boolean landscape() {
      return true;
   }

   @Override
   public boolean darkStatusBar() {
      return this.pw > 0.0F;
   }

   @Override
   public boolean drawsOwnStatusBar() {
      return this.pw > 0.0F;
   }

   @Override
   public int stateHash() {
      Remote r = remote();
      return r == null ? 0 : java.util.Objects.hash(this.hits.revision(), r.on(), r.anyConnected(), r.canShare(), r.shares(), r.hand(), r.writes(), r.shares() ? r.mineCount() : 0L);
   }
}
