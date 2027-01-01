package dev.ossphone.os;

import dev.ossphone.comms.Comms;
import dev.ossphone.os.apps.MessagesApp;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;

/** Answering a message right in its banner: a button, and a field that opens below the message. */
final class QuickReply {
   static final float PILL_W = 84.0F;
   private static final float FIELD = 64.0F;
   private static final long OPENING = 200_000_000L;
   private static final long SENT_STAYS = 900_000_000L;
   private static final int LONGEST = 2000;
   private String draft = "";
   private boolean writing;
   private long since;
   private long sentAt;

   boolean writing() {
      return this.writing;
   }

   boolean sent() {
      return this.sentAt != 0L;
   }

   /** Long enough to be read. */
   boolean over() {
      return System.nanoTime() - this.sentAt > SENT_STAYS;
   }

   String draft() {
      return this.draft;
   }

   void start() {
      this.end();
      this.writing = true;
      this.since = System.nanoTime();
   }

   void cancel() {
      this.writing = false;
   }

   /** Ready for the next banner. */
   void end() {
      this.writing = false;
      this.draft = "";
      this.since = 0L;
      this.sentAt = 0L;
   }

   /** By how much the banner is taller now. */
   float taller() {
      if (this.since == 0L) {
         return 0.0F;
      }

      float t = 1.0F - Math.min(1.0F, (float)(System.nanoTime() - this.since) / OPENING);
      return FIELD * (1.0F - t * t * t);
   }

   /** Nothing moves but the line where one writes. */
   boolean still() {
      return this.writing && System.nanoTime() - this.since > OPENING + 60_000_000L;
   }

   int stateHash() {
      return this.draft.hashCode() * 31 + (int)(System.currentTimeMillis() / 530L % 2L);
   }

   void typed(String text) {
      if (this.draft.length() < LONGEST) {
         this.draft += text;
      }
   }

   void key(int key, PhoneOS.Note note) {
      if (key == Keys.BACKSPACE) {
         this.draft = MessagesApp.shorter(this.draft);
      } else if (Keys.enter(key)) {
         this.send(note);
      }
   }

   void send(PhoneOS.Note note) {
      if (note != null && !this.draft.isBlank()) {
         Comms.get().reach(note.with());
         Comms.get().send(note.with(), this.draft);
         this.writing = false;
         this.sentAt = System.nanoTime();
      }
   }

   /** On the banner at x, y; {@code byKey}: there is no mouse now, so the button names its key. */
   void draw(Graphics2D g, PhoneOS os, PhoneOS.Note note, float x, float y, float w, boolean byKey) {
      float grown = this.taller();
      if (grown < 1.0F) {
         String key = byKey ? Device.get().callKey("reply") : null;
         float px = x + w - 16.0F - PILL_W;
         g.setColor(Ui.alpha(Ui.BLUE, 38));
         g.fill(Ui.round(px, y + 48.0F, PILL_W, 34.0F, 17.0F));
         Font f = os.fonts.semibold(17.0F);
         Ui.center(g, f, Ui.BLUE, Ui.fit(g, f, key == null ? "Reply" : "[" + key + "]", PILL_W - 12.0F), px + PILL_W * 0.5F, y + 71.0F);
         return;
      }

      java.awt.Shape clip = g.getClip();
      g.clip(Ui.round(x, y, w, 96.0F + grown, 28.0F));
      float top = y + 96.0F - 4.0F;
      float left = x + 16.0F;
      float fw = w - 32.0F - 56.0F;
      Font f = os.fonts.thai(20.0F);
      if (this.sentAt != 0L) {
         Ui.center(g, os.fonts.semibold(20.0F), Ui.SECONDARY, Comms.get().goesOutNow(note.with()) ? "Sent" : "Goes out when they are online", x + w * 0.5F, top + 32.0F);
      } else {
         g.setColor(Ui.RAISED);
         g.fill(Ui.round(left, top, fw, 48.0F, 24.0F));
         g.setColor(Ui.SEPARATOR);
         g.setStroke(new BasicStroke(1.5F));
         g.draw(Ui.round(left, top, fw, 48.0F, 24.0F));
         String shown = MessagesApp.tail(g, f, this.draft.replace('\n', ' '), fw - 44.0F);
         if (this.draft.isEmpty()) {
            Ui.text(g, f, Ui.TERTIARY, Lang.f("Reply to {}", Ui.fit(g, f, note.title(), fw - 140.0F)), left + 20.0F, top + 31.0F);
         } else {
            Ui.text(g, f, Ui.LABEL, shown, left + 20.0F, top + 31.0F);
         }

         if (System.currentTimeMillis() / 530L % 2L == 0L) {
            g.setColor(Ui.BLUE);
            g.fillRect((int)(left + 21.0F + (this.draft.isEmpty() ? 0.0F : Ui.width(g, f, shown))), (int)top + 11, 2, 26);
         }

         float sx = x + w - 16.0F - 24.0F;
         float sy = top + 24.0F;
         g.setColor(this.draft.isBlank() ? Ui.GRAY : Ui.BLUE);
         g.fill(new Ellipse2D.Float(sx - 21.0F, sy - 21.0F, 42.0F, 42.0F));
         g.setColor(Color.WHITE);
         g.setStroke(new BasicStroke(4.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
         g.draw(new Line2D.Float(sx, sy + 10.0F, sx, sy - 10.0F));
         g.draw(new Line2D.Float(sx - 9.0F, sy - 1.0F, sx, sy - 10.0F));
         g.draw(new Line2D.Float(sx + 9.0F, sy - 1.0F, sx, sy - 10.0F));
      }

      g.setClip(clip);
   }
}
