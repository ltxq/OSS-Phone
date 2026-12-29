package dev.ossphone.os;

import dev.ossphone.comms.Comms;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.image.BufferedImage;
import java.util.UUID;

/**
 * The full-screen incoming / in-call page, drawn over everything (also over the lock screen). Back or the home bar
 * shrinks it to a green pill at the top; tapping the pill brings it back.
 *
 * <p>Video calls: the other player's picture fills the screen and ours sits small in the top right corner. Tapping
 * the picture hides or shows the buttons.
 */
final class CallScreen {
   private static final float PIP_W = 132.0F;
   private static final float PIP_H = 234.0F;
   private final Hits hits = new Hits();
   private boolean minimized;
   private boolean controlsHidden;
   private Comms.CallState last = Comms.CallState.IDLE;

   private static Comms comms() {
      return Comms.get();
   }

   /** Watches for a new call (shows the page again) once per frame. */
   void update() {
      Comms.CallState now = comms().callState();
      if (now != this.last) {
         if (this.last == Comms.CallState.IDLE || now == Comms.CallState.RINGING) {
            this.minimized = false;
            this.controlsHidden = false;
         }

         this.last = now;
      }
   }

   boolean inCall() {
      return comms().callState() != Comms.CallState.IDLE;
   }

   /** The full page covers the screen. */
   boolean covering() {
      return this.inCall() && !this.minimized;
   }

   /** Only the pill shows. */
   boolean pill() {
      return this.inCall() && this.minimized;
   }

   void minimize() {
      this.minimized = true;
      this.hits.bump();
   }

   /** Pictures are on screen: our camera, or theirs in an answered call. */
   private static boolean videoLayout(Comms c) {
      return c.callState() != Comms.CallState.RINGING && (c.cameraOn() || c.remoteCamera() && c.callState() == Comms.CallState.ACTIVE);
   }

   /** The other side's picture is on the screen. */
   boolean showsFriend() {
      Comms c = comms();
      return !this.minimized && c.remoteCamera() && c.callState() == Comms.CallState.ACTIVE && c.remoteFrames() > 0L;
   }

   int stateHash() {
      Comms c = comms();
      int h = this.hits.revision() * 31 + c.callState().ordinal() * 7 + (this.minimized ? 3 : 0) + (c.muted() ? 5 : 0)
         + (c.cameraOn() ? 11 : 0) + (c.remoteCamera() ? 13 : 0) + (c.frontCamera() ? 17 : 0) + (this.controlsHidden ? 19 : 0);
      if (!this.inCall()) {
         return h;
      }

      // Their picture is drawn when it comes: by a clock of the phone's own some would stay twice as long as others.
      if (videoLayout(c) && !this.minimized) {
         boolean theirs = this.showsFriend();
         return h * 31 + (theirs ? Long.hashCode(c.remoteFrames()) * 31 + (int)(System.nanoTime() / 100_000_000L) : (int)(System.nanoTime() / 33_000_000L));
      }

      // Otherwise the timer only needs half a second.
      return h * 31 + (int)(System.currentTimeMillis() / 500L);
   }

   private static String clock(int s) {
      return String.format("%d:%02d", s / 60, s % 60);
   }

   private static String status(Comms c) {
      if (c.callGroup() != null) {
         return switch (c.callState()) {
            case OUTGOING -> c.callOut() ? "calling…" : "joining…";
            case RINGING -> "OSS Phone group call";
            case ACTIVE -> clock(c.callSeconds());
            case IDLE -> "";
         };
      }

      return switch (c.callState()) {
         case OUTGOING -> c.cameraOn() ? "video calling…" : "calling…";
         case RINGING -> c.incomingVideo() ? "OSS Phone video call" : "OSS Phone call";
         case ACTIVE -> clock(c.callSeconds());
         case IDLE -> "";
      };
   }

   void render(Graphics2D g, PhoneOS os) {
      this.hits.clear();
      Comms c = comms();
      UUID peer = c.callPeer();
      String name = c.callName();
      String group = c.callGroup();
      if (group != null) {
         this.renderGroup(g, os, c, group, name);
      } else if (videoLayout(c)) {
         this.renderVideo(g, os, c, peer, name);
      } else {
         this.renderVoice(g, os, c, peer, name);
      }
   }

   /** Everybody in the call of a group: bright once their voice is there. */
   private void renderGroup(Graphics2D g, PhoneOS os, Comms c, String group, String name) {
      float w = PhoneOS.W;
      g.setPaint(new GradientPaint(0.0F, 0.0F, new Color(40, 56, 70), 0.0F, PhoneOS.H, new Color(14, 18, 24)));
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      java.awt.Font nf = os.fonts.regular(40.0F);
      Ui.center(g, nf, Color.WHITE, Ui.fit(g, nf, name, w - 60), w / 2, 150.0F);
      Ui.center(g, os.fonts.regular(22.0F), new Color(235, 235, 245, 170), status(c), w / 2, 188.0F);
      this.notice(g, os, c, 222.0F);
      java.util.List<dev.ossphone.comms.GroupCalls.Person> all = c.groupCalls().people();
      boolean ringing = c.callState() == Comms.CallState.RINGING;
      java.awt.Composite usual = g.getComposite();
      int across = all.size() <= 4 ? 2 : 3;
      float cell = (w - 40.0F) / across;
      float r = across == 2 ? 48.0F : 38.0F;
      for (int i = 0; i < all.size(); i++) {
         int left = Math.min(across, all.size() - i / across * across);
         float cx = w / 2 + (i % across - (left - 1) * 0.5F) * cell;
         float cy = 320.0F + i / across * (r * 2.0F + 56.0F);
         boolean there = ringing || all.get(i).voice();
         String who = c.groups().name(all.get(i).id());
         g.setComposite(there ? usual : java.awt.AlphaComposite.getInstance(java.awt.AlphaComposite.SRC_OVER, 0.45F));
         this.avatar(g, os, who, cx, cy, r);
         java.awt.Font f = os.fonts.thai(18.0F);
         Ui.center(g, f, Color.WHITE, Ui.fit(g, f, who, cell - 12.0F), cx, cy + r + 24.0F);
         g.setComposite(usual);
         if (!there) {
            Ui.center(g, os.fonts.regular(14.0F), new Color(235, 235, 245, 150), "Connecting…", cx, cy + r + 43.0F);
         }
      }

      if (all.isEmpty()) {
         Ui.center(g, os.fonts.regular(20.0F), new Color(235, 235, 245, 170), "Waiting for the others to join", w / 2, 400.0F);
      }

      if (ringing) {
         this.round(g, os, w * 0.27F, 860.0F, Ui.RED, Icons.HANDSET_DOWN, "Decline", c::hangUp);
         this.round(g, os, w * 0.73F, 860.0F, Ui.GREEN, Icons.HANDSET, "Accept", c::answer);
      } else {
         if (c.callState() == Comms.CallState.ACTIVE) {
            this.playHint(g, os, 988.0F);
         }

         boolean muted = c.muted();
         this.toggle(g, os, w * 0.32F, 866.0F, 40.0F, muted, Icons.MIC, muted ? "Unmute" : "Mute", () -> c.setMuted(!c.muted()), false);
         this.round(g, os, w * 0.68F, 860.0F, Ui.RED, Icons.HANDSET_DOWN, "Leave", c::hangUp);
      }
   }

   private void renderVoice(Graphics2D g, PhoneOS os, Comms c, UUID peer, String name) {
      float w = PhoneOS.W;
      g.setPaint(new GradientPaint(0.0F, 0.0F, new Color(40, 56, 70), 0.0F, PhoneOS.H, new Color(14, 18, 24)));
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      this.avatar(g, os, name, w / 2, 300.0F, 80.0F);
      Ui.center(g, os.fonts.regular(44.0F), Color.WHITE, Ui.fit(g, os.fonts.regular(44.0F), name, w - 60), w / 2, 470.0F);
      Ui.center(g, os.fonts.regular(24.0F), new Color(235, 235, 245, 170), status(c), w / 2, 512.0F);
      this.notice(g, os, c, 556.0F);
      if (c.callState() == Comms.CallState.ACTIVE) {
         this.playHint(g, os, 988.0F);
      }
      float by = 860.0F;
      if (c.callState() == Comms.CallState.RINGING) {
         this.round(g, os, w * 0.27F, by, Ui.RED, Icons.HANDSET_DOWN, "Decline", c::hangUp);
         this.round(g, os, w * 0.73F, by, Ui.GREEN, c.incomingVideo() ? Icons.VIDEO : Icons.HANDSET, "Accept", c::answer);
      } else {
         boolean muted = c.muted();
         this.toggle(g, os, w * 0.32F, 690.0F, 40.0F, muted, Icons.MIC, muted ? "Unmute" : "Mute", () -> c.setMuted(!c.muted()), false);
         this.toggle(g, os, w * 0.68F, 690.0F, 40.0F, false, Icons.VIDEO, "Camera", () -> c.setCamera(true), false);
         this.round(g, os, w / 2, by, Ui.RED, Icons.HANDSET_DOWN, "End", c::hangUp);
      }
   }

   private void renderVideo(Graphics2D g, PhoneOS os, Comms c, UUID peer, String name) {
      float w = PhoneOS.W;
      float h = PhoneOS.H;
      BufferedImage mine = c.localPreview();
      BufferedImage theirs = c.callState() == Comms.CallState.ACTIVE ? c.remoteFrame() : null;
      boolean active = c.callState() == Comms.CallState.ACTIVE;
      // Full screen: their picture; while calling out, our own.
      BufferedImage full = active ? theirs : mine;
      if (full != null) {
         if (active) {
            cover(g, full, 0, 0, w, h);
         } else {
            this.own(g, c, full, 0, 0, w, h);
         }
      } else {
         g.setPaint(new GradientPaint(0.0F, 0.0F, new Color(40, 56, 70), 0.0F, h, new Color(14, 18, 24)));
         g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
         if (active) {
            this.avatar(g, os, name, w / 2, 420.0F, 80.0F);
            Ui.center(g, os.fonts.regular(19.0F), new Color(235, 235, 245, 170), c.remoteCamera() ? "Connecting video…" : "Camera off", w / 2, 540.0F);
         }
      }

      // Our picture, small in the corner.
      if (active && mine != null) {
         float px = w - PIP_W - 22.0F;
         float py = 70.0F;
         Shape clip = g.getClip();
         Shape box = Ui.round(px, py, PIP_W, PIP_H, 18.0F);
         g.clip(box);
         this.own(g, c, mine, px, py, PIP_W, PIP_H);
         g.setClip(clip);
         g.setColor(new Color(255, 255, 255, 90));
         g.setStroke(new BasicStroke(2.0F));
         g.draw(box);
      }

      this.hits.add(0, 0, w, PhoneOS.HOME_BAR_ZONE, () -> this.controlsHidden = !this.controlsHidden);
      if (this.controlsHidden) {
         return;
      }

      // Shade top and bottom so text stays readable on any picture.
      g.setPaint(new GradientPaint(0.0F, 0.0F, new Color(0, 0, 0, 150), 0.0F, 230.0F, new Color(0, 0, 0, 0)));
      g.fillRect(0, 0, PhoneOS.W, 230);
      g.setPaint(new GradientPaint(0.0F, h - 330.0F, new Color(0, 0, 0, 0), 0.0F, h, new Color(0, 0, 0, 170)));
      g.fillRect(0, (int)(h - 330.0F), PhoneOS.W, 330);
      float textW = active && mine != null ? w - PIP_W - 60.0F : w - 40.0F;
      float tx = active && mine != null ? 28.0F + textW / 2 : w / 2;
      Ui.center(g, os.fonts.semibold(34.0F), Color.WHITE, Ui.fit(g, os.fonts.semibold(34.0F), name, textW), tx, 118.0F);
      Ui.center(g, os.fonts.regular(19.0F), new Color(235, 235, 245, 200), status(c), tx, 148.0F);
      this.notice(g, os, c, 190.0F);
      this.playHint(g, os, 786.0F);
      if (active && c.cameraOn()) {
         this.quality(g, os, w - PIP_W - 22.0F, 70.0F + PIP_H + 10.0F);
      }

      // Row: Mute, Camera, Flip, Message.
      float rowY = 842.0F;
      float r = 31.0F;
      float step = w / 4.0F;
      boolean muted = c.muted();
      this.toggle(g, os, step * 0.5F, rowY, r, muted, Icons.MIC, "mute", () -> c.setMuted(!c.muted()), false);
      this.toggle(g, os, step * 1.5F, rowY, r, false, Icons.VIDEO, "camera", () -> c.setCamera(!c.cameraOn()), !c.cameraOn());
      this.toggle(g, os, step * 2.5F, rowY, r, !c.frontCamera(), Icons.FLIP, "flip", c::flipCamera, false);
      this.toggle(g, os, step * 3.5F, rowY, r, false, Icons.BUBBLE, "message", () -> {
         if (peer != null) {
            dev.ossphone.os.apps.MessagesApp.openThread(peer);
            this.minimize();
            os.openApp("messages");
         }
      }, false);
      this.round(g, os, w / 2, 962.0F, Ui.RED, Icons.HANDSET_DOWN, null, c::hangUp);
   }

   /** How sharp the picture we send is, under our own small picture; a tap takes the next one. */
   private void quality(Graphics2D g, PhoneOS os, float x, float y) {
      dev.ossphone.comms.VideoQuality q = dev.ossphone.comms.VideoQuality.now();
      g.setColor(new Color(0, 0, 0, 130));
      g.fill(Ui.round(x, y, PIP_W, 54.0F, 18.0F));
      Ui.center(g, os.fonts.regular(14.0F), new Color(235, 235, 245, 200), "You send", x + PIP_W / 2.0F, y + 20.0F);
      Ui.center(g, os.fonts.semibold(18.0F), Color.WHITE, q.label, x + PIP_W / 2.0F, y + 43.0F);
      this.hits.add(x, y - 4.0F, PIP_W, 64.0F, () -> dev.ossphone.OssConfig.get().setCallQuality(q.next().ordinal()));
   }

   /** Draws an image to fill the box, cutting off what sticks out (like object-fit: cover). */
   /** One's own face as in a mirror, as every phone shows it; the friend gets it the right way round. */
   private void own(Graphics2D g, Comms c, BufferedImage img, float x, float y, float w, float h) {
      java.awt.geom.AffineTransform was = g.getTransform();
      if (c.frontCamera()) {
         g.translate(x * 2.0F + w, 0.0);
         g.scale(-1.0, 1.0);
      }

      cover(g, img, x, y, w, h);
      g.setTransform(was);
   }

   private static void cover(Graphics2D g, BufferedImage img, float x, float y, float w, float h) {
      float iw = img.getWidth();
      float ih = img.getHeight();
      float scale = Math.max(w / iw, h / ih);
      float sw = w / scale;
      float sh = h / scale;
      int sx = Math.round((iw - sw) / 2);
      int sy = Math.round((ih - sh) / 2);
      dev.ossphone.camera.Scaler.draw(g, img, Math.round(x), Math.round(y), Math.round(x + w), Math.round(y + h), sx, sy, Math.min(img.getWidth(), Math.round(sx + sw)), Math.min(img.getHeight(), Math.round(sy + sh)));
   }

   /**
    * While playing (phone up, screen not taken) the buttons can be seen but not clicked: which key hangs up, and which one
    * brings the mouse back to the phone. Large, for the phone is small in the hand.
    */
   private void playHint(Graphics2D g, PhoneOS os, float y) {
      if (dev.ossphone.ui.PhoneUiScreen.isOpen()) {
         return;
      }

      net.minecraft.client.KeyMapping end = dev.ossphone.OssPhone.hangUpKey;
      net.minecraft.client.KeyMapping use = dev.ossphone.OssPhone.holdKey;
      String one = end.isUnbound() ? "" : dev.ossphone.game.ScreenAlerts.keyName(end);
      String two = use.isUnbound() ? "" : dev.ossphone.game.ScreenAlerts.keyName(use);
      java.awt.Font f = os.fonts.semibold(23.0F);
      float half = PhoneOS.W / 2.0F;
      if (!one.isEmpty() && !two.isEmpty()) {
         this.key(g, f, one, "Hang up", Ui.RED, half * 0.5F, y);
         this.key(g, f, two, "Buttons", new Color(255, 255, 255, 60), half * 1.5F, y);
      } else if (!one.isEmpty() || !two.isEmpty()) {
         this.key(g, f, one.isEmpty() ? two : one, one.isEmpty() ? "Buttons" : "Hang up", one.isEmpty() ? new Color(255, 255, 255, 60) : Ui.RED, half, y);
      }
   }

   /** A key as a small cap, and what it does. */
   private void key(Graphics2D g, java.awt.Font f, String key, String what, Color cap, float cx, float y) {
      String shown = Ui.fit(g, f, what, 150.0F);
      float kw = Math.max(36.0F, Ui.width(g, f, key) + 20.0F);
      float x = cx - (kw + 10.0F + Ui.width(g, f, shown)) * 0.5F;
      g.setColor(cap);
      g.fill(Ui.round(x, y - 26.0F, kw, 36.0F, 10.0F));
      Ui.center(g, f, Color.WHITE, key, x + kw * 0.5F, y);
      Ui.text(g, f, Color.WHITE, shown, x + kw + 10.0F, y);
   }

   private void avatar(Graphics2D g, PhoneOS os, String name, float cx, float cy, float r) {
      g.setColor(new Color(255, 255, 255, 40));
      g.fill(new Ellipse2D.Float(cx - r, cy - r, r * 2, r * 2));
      String initial = name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase();
      Ui.center(g, os.fonts.semibold(r * 0.9F), Color.WHITE, initial, cx, cy + r * 0.33F);
   }

   private void notice(Graphics2D g, PhoneOS os, Comms c, float y) {
      String notice = c.notice();
      if (notice != null) {
         Ui.center(g, os.fonts.regular(18.0F), Ui.ORANGE, Ui.fit(g, os.fonts.regular(18.0F), notice, PhoneOS.W - 40), PhoneOS.W / 2.0F, y);
      }
   }

   private void round(Graphics2D g, PhoneOS os, float cx, float cy, Color fill, Icons.Glyph glyph, String label, Runnable action) {
      float r = 46.0F;
      g.setColor(fill);
      g.fill(new Ellipse2D.Float(cx - r, cy - r, r * 2, r * 2));
      glyph.draw(g, cx, cy, 44.0F, Color.WHITE);
      if (label != null) {
         Ui.center(g, os.fonts.regular(18.0F), Color.WHITE, label, cx, cy + r + 30.0F);
      }

      this.hits.add(cx - r - 10, cy - r - 10, r * 2 + 20, r * 2 + 20, action);
   }

   /** Round button: white when on, glassy when off; {@code slash} draws a line through the symbol. */
   private void toggle(Graphics2D g, PhoneOS os, float cx, float cy, float r, boolean on, Icons.Glyph glyph, String label, Runnable action, boolean slash) {
      g.setColor(on ? Color.WHITE : new Color(255, 255, 255, 55));
      g.fill(new Ellipse2D.Float(cx - r, cy - r, r * 2, r * 2));
      Color ink = on ? new Color(30, 30, 30) : Color.WHITE;
      glyph.draw(g, cx, cy, r * 0.85F, ink);
      if (slash) {
         g.setColor(ink);
         g.setStroke(new BasicStroke(r * 0.09F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
         g.draw(new Line2D.Float(cx - r * 0.45F, cy - r * 0.45F, cx + r * 0.45F, cy + r * 0.45F));
      }

      Ui.center(g, os.fonts.regular(r > 35.0F ? 17.0F : 14.5F), Color.WHITE, label, cx, cy + r + (r > 35.0F ? 28.0F : 22.0F));
      this.hits.add(cx - r - 8, cy - r - 8, r * 2 + 16, r * 2 + 16, action);
   }

   /** Green capsule at the top while the call page is minimized. */
   void renderPill(Graphics2D g, PhoneOS os) {
      Comms c = comms();
      String text = c.callState() == Comms.CallState.ACTIVE ? clock(c.callSeconds()) : (c.callState() == Comms.CallState.RINGING ? "Incoming" : "Calling");
      float pw = 150.0F;
      float px = 22.0F;
      g.setColor(Ui.GREEN);
      g.fill(Ui.round(px, 18.0F, pw, 40.0F, 20.0F));
      (c.cameraOn() || c.remoteCamera() ? Icons.VIDEO : Icons.HANDSET).draw(g, px + 26.0F, 38.0F, 20.0F, Color.WHITE);
      Ui.text(g, os.fonts.semibold(19.0F), Color.WHITE, text, px + 46.0F, 45.0F);
   }

   /** Tap on the pill area (portrait coordinates). */
   boolean pressPill(float x, float y) {
      if (this.pill() && y < 70.0F && x < 200.0F) {
         this.minimized = false;
         this.hits.bump();
         return true;
      }

      return false;
   }

   void press(float x, float y) {
      if (y >= PhoneOS.HOME_BAR_ZONE) {
         // The home bar shrinks the call page (the call keeps going).
         this.minimize();
         return;
      }

      this.hits.press(x, y);
   }
}
