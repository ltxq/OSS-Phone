package dev.ossphone.os.apps;

import dev.ossphone.comms.Comms;
import dev.ossphone.comms.QrCode;
import dev.ossphone.comms.Remote;
import dev.ossphone.os.Device;
import dev.ossphone.os.Hits;
import dev.ossphone.os.Icons;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.List;

/** Settings, Real Phone: lets the OSS Link app on a real phone show this one and use it. */
final class RemotePage {
   static final Icons.Glyph PHONE = (g, cx, cy, size, c) -> {
      g.setColor(c);
      g.setStroke(new BasicStroke(size * 0.09F));
      g.draw(new RoundRectangle2D.Float(cx - size * 0.27F, cy - size * 0.46F, size * 0.54F, size * 0.92F, size * 0.2F, size * 0.2F));
      g.fill(new RoundRectangle2D.Float(cx - size * 0.1F, cy + size * 0.28F, size * 0.2F, size * 0.07F, size * 0.06F, size * 0.06F));
   };
   private static final int MOST = Remote.MOST;
   private static final String GET = "https://github.com/ltxq/OSS-Link/releases";
   private java.util.function.Consumer<String> browser = url -> Device.get().openLink(url);
   private final Hits hits;
   private final Runnable mirror;
   private String made;
   private QrCode qr;

   /** {@code mirror} opens the page with the real phone's own screen. */
   RemotePage(Hits hits, Runnable mirror) {
      this.hits = hits;
      this.mirror = mirror;
   }

   private static Remote remote() {
      return Comms.get().remote();
   }

   static String summary() {
      Remote r = remote();
      return r == null || !r.on() ? "Off" : r.anyConnected() ? "Connected" : "On";
   }

   void render(Graphics2D g, PhoneOS os) {
      Remote r = remote();
      if (r == null) {
         Ui.center(g, os.fonts.regular(20.0F), Ui.SECONDARY, "Not available right now", PhoneOS.W * 0.5F, 300.0F);
         return;
      }

      float y = 140.0F;
      Ui.card(g, y, Ui.ROW, Ui.CARD);
      Ui.row(g, os, y, Ui.BLUE, PHONE, "Allow a Real Phone", null, false, false, false);
      Ui.toggle(g, PhoneOS.W - Ui.INSET - 84.0F, y + (Ui.ROW - 40.0F) * 0.5F, r.on());
      this.hits.add(Ui.INSET, y, PhoneOS.W - Ui.INSET * 2.0F, Ui.ROW, () -> r.setOn(!r.on()));
      y += Ui.ROW + 28.0F;
      if (!r.on()) {
         this.says(g, os, y, "With the OSS Link app your own Android phone shows this phone and controls it, at home or outside. In calls you can talk on it and use its real camera.");
         this.get(g, os);
         return;
      }

      String code = r.code();
      if (code != null) {
         this.code(g, os, r, code, y);
         return;
      }

      List<Remote.Device> all = r.devices();
      if (!all.isEmpty()) {
         int n = Math.min(MOST, all.size());
         Ui.caption(g, os, "Paired phones, for 24 hours", y + 4.0F, false);
         y += 16.0F;
         Ui.card(g, y, Ui.ROW * n, Ui.CARD);
         for (int i = 0; i < n; i++) {
            Remote.Device d = all.get(all.size() - 1 - i);
            boolean here = r.connected(d);
            Ui.row(g, os, y, here ? Ui.GREEN : Ui.GRAY, PHONE, Ui.fit(g, os.fonts.regular(21.0F), d.name, 200.0F), null, false, i < n - 1, false);
            Ui.right(g, os.fonts.regular(19.0F), Ui.RED, "Remove", PhoneOS.W - Ui.INSET - 18.0F, y + Ui.ROW * 0.5F + 7.0F);
            this.hits.add(PhoneOS.W - Ui.INSET - 110.0F, y, 110.0F, Ui.ROW, () -> r.forget(d));
            y += Ui.ROW;
         }

         y += 28.0F;
      }

      if (!all.isEmpty()) {
         Ui.card(g, y - 8.0F, Ui.ROW, Ui.CARD);
         Ui.row(g, os, y - 8.0F, Ui.BLUE, PHONE, "Its Screen, in Here", null, true, false, false);
         this.hits.add(Ui.INSET, y - 8.0F, PhoneOS.W - Ui.INSET * 2.0F, Ui.ROW, this.mirror);
         y += Ui.ROW + 12.0F;
      }

      Ui.card(g, y, Ui.ROW, Ui.CARD);
      boolean full = all.size() >= MOST;
      Ui.center(g, os.fonts.regular(21.0F), full ? Ui.SECONDARY : Ui.BLUE, "Pair a Phone", PhoneOS.W * 0.5F, y + Ui.ROW * 0.5F + 7.0F);
      if (!full) {
         this.hits.add(Ui.INSET, y, PhoneOS.W - Ui.INSET * 2.0F, Ui.ROW, r::pair);
      }

      y += Ui.ROW + 28.0F;
      if (!all.isEmpty()) {
         Ui.card(g, y - 8.0F, Ui.ROW, Ui.CARD);
         Ui.row(g, os, y - 8.0F, Ui.GREEN, Icons.HANDSET, "Calls from the App", null, false, false, false);
         Ui.toggle(g, PhoneOS.W - Ui.INSET - 84.0F, y - 8.0F + (Ui.ROW - 40.0F) * 0.5F, r.calls());
         this.hits.add(Ui.INSET, y - 8.0F, PhoneOS.W - Ui.INSET * 2.0F, Ui.ROW, () -> r.setCalls(!r.calls()));
         y += Ui.ROW + 20.0F;
         y = this.says(g, os, y, "Paired phones call your contacts as you, also while the game is closed. They keep a copy of this phone's key and contacts; Remove, or switching this off, makes a new key.") + 12.0F;
      }

      this.says(g, os, y, !r.reachable() ? "Connecting to the network\u2026" : Comms.get().callsThroughServer()
         ? "This server helps where the two can't reach each other directly."
         : "A paired phone finds this one at home and, on most networks, outside too.");
      this.get(g, os);
   }

   /** At the very bottom, for those who have no app yet: where it is. */
   private void get(Graphics2D g, PhoneOS os) {
      float y = PhoneOS.H - 92.0F;
      Ui.center(g, os.fonts.semibold(21.0F), Ui.BLUE, "Don't have the app? Get it here", PhoneOS.W * 0.5F, y);
      Ui.center(g, os.fonts.semibold(17.0F), Ui.BLUE, "github.com/ltxq/OSS-Link", PhoneOS.W * 0.5F, y + 26.0F);
      this.hits.add(Ui.INSET, y - 28.0F, PhoneOS.W - Ui.INSET * 2.0F, 66.0F, () -> this.browser.accept(GET));
   }

   private float says(Graphics2D g, PhoneOS os, float y, String text) {
      for (String s : Ui.lines(g, os.fonts.regular(17.0F), text, PhoneOS.W - Ui.INSET * 2.0F - 32.0F)) {
         Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, s, Ui.INSET + 16.0F, y);
         y += 24.0F;
      }

      return y;
   }

   private void code(Graphics2D g, PhoneOS os, Remote r, String code, float y) {
      if (!code.equals(this.made)) {
         this.made = code;
         this.qr = QrCode.of(code);
      }

      // Black on white with a rim, also in the dark look: that is what cameras read.
      float side = PhoneOS.W - Ui.INSET * 2.0F;
      g.setColor(Color.WHITE);
      g.fill(Ui.round(Ui.INSET, y, side, side, 22.0F));
      float one = (float)Math.floor(side / (this.qr.size + 8));
      float from = (side - one * this.qr.size) * 0.5F;
      g.setColor(Color.BLACK);
      java.awt.geom.Path2D.Float all = new java.awt.geom.Path2D.Float();
      for (int a = 0; a < this.qr.size; a++) {
         for (int b = 0; b < this.qr.size; b++) {
            if (this.qr.dark(b, a)) {
               all.append(new Rectangle2D.Float(Ui.INSET + from + b * one, y + from + a * one, one, one), false);
            }
         }
      }

      g.fill(all);
      y += side + 36.0F;
      Ui.center(g, os.fonts.semibold(21.0F), Ui.LABEL, "Scan it with the OSS Link app", PhoneOS.W * 0.5F, y);
      int s = r.codeSeconds();
      Ui.center(g, os.fonts.regular(17.0F), Ui.SECONDARY, "For one phone, for " + s / 60 + ":" + String.format("%02d", s % 60), PhoneOS.W * 0.5F, y + 28.0F);
      y += 56.0F;
      Ui.card(g, y, Ui.ROW * 2.0F, Ui.CARD);
      Ui.center(g, os.fonts.regular(21.0F), Ui.BLUE, "Copy as Text", PhoneOS.W * 0.5F, y + Ui.ROW * 0.5F + 7.0F);
      this.hits.add(Ui.INSET, y, side, Ui.ROW, () -> Device.get().copy(code));
      Ui.center(g, os.fonts.regular(21.0F), Ui.RED, "Cancel", PhoneOS.W * 0.5F, y + Ui.ROW * 1.5F + 7.0F);
      this.hits.add(Ui.INSET, y + Ui.ROW, side, Ui.ROW, r::stopPairing);
   }
}
