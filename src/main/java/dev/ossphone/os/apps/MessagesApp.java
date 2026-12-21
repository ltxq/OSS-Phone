package dev.ossphone.os.apps;

import dev.ossphone.os.Keys;

import dev.ossphone.comms.Comms;
import dev.ossphone.comms.CommsStore;
import dev.ossphone.os.Hits;
import dev.ossphone.os.Icons;
import dev.ossphone.os.PhoneApp;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Messages: chats with contacts. A message is saved on this computer first and goes out as soon as both players are
 * online (the other side's game sends back a receipt: Waiting, Sent, Delivered).
 */
public final class MessagesApp implements PhoneApp {
   private static final Color ACCENT = Ui.BLUE;
   private static final Color THEIRS = new Color(233, 233, 235);
   private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH);
   private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH);
   private static final float ROW = 88.0F;
   private static final float BAR_TOP = 962.0F;
   private static final float BUBBLE_MAX = PhoneOS.W * 0.7F;
   private static volatile UUID pending;

   private final Hits hits = new Hits();
   private UUID thread;
   private boolean picking;
   private String draft = "";
   private float scrollY;

   private static Comms comms() {
      return Comms.get();
   }

   /** Opens this chat the next time the app shows (from Phone ▸ contact ▸ Message). */
   public static void openThread(UUID id) {
      pending = id;
   }

   @Override
   public void opened(PhoneOS os) {
      UUID p = pending;
      if (p != null) {
         pending = null;
         this.enter(p);
      }
   }

   private void enter(UUID id) {
      this.thread = id;
      this.picking = false;
      this.scrollY = 0;
      this.draft = "";
      comms().reach(id);
   }

   @Override
   public void render(Graphics2D g, float mx, float my, PhoneOS os) {
      this.hits.clear();
      UUID p = pending;
      if (p != null) {
         pending = null;
         this.enter(p);
      }

      g.setColor(Color.WHITE);
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      CommsStore store = comms().store();
      if (store == null) {
         Ui.largeTitle(g, os, "Messages", 162.0F, Ui.LABEL);
         Ui.center(g, os.fonts.regular(20.0F), Ui.SECONDARY, "Join a world once to turn messages on.", PhoneOS.W * 0.5F, 480.0F);
         return;
      }

      if (this.thread != null) {
         this.chat(g, os, store);
      } else if (this.picking) {
         this.picker(g, os, store);
      } else {
         this.list(g, os, store);
      }
   }

   private static String when(long millis) {
      var t = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault());
      return t.toLocalDate().equals(LocalDate.now()) ? t.format(TIME) : t.format(DAY);
   }

   // ------------------------------------------------------------ list

   private void list(Graphics2D g, PhoneOS os, CommsStore store) {
      List<UUID> threads = store.threads();
      float y = 220.0F - this.scrollY;
      for (UUID id : threads) {
         if (y > 960) {
            break;
         }

         if (y + ROW > 220) {
            List<CommsStore.Message> msgs = store.messages(id);
            CommsStore.Message last = msgs.getLast();
            String name = store.name(id);
            PhoneCallApp.avatar(g, os, name, Ui.MARGIN + 30, y + ROW / 2, 28);
            Font nf = os.fonts.semibold(21.0F);
            Ui.text(g, nf, Ui.LABEL, Ui.fit(g, nf, name, PhoneOS.W - 220), Ui.MARGIN + 72, y + 36);
            Ui.right(g, os.fonts.regular(17.0F), Ui.SECONDARY, when(last.at), PhoneOS.W - Ui.MARGIN, y + 36);
            Font pf = os.fonts.thai(18.0F);
            String preview = (last.mine ? "You: " : "") + last.text.replace('\n', ' ');
            Ui.text(g, pf, Ui.SECONDARY, Ui.fit(g, pf, preview, PhoneOS.W - Ui.MARGIN * 2 - 80), Ui.MARGIN + 72, y + 64);
            g.setColor(Ui.SEPARATOR);
            g.fillRect((int)Ui.MARGIN + 72, (int)(y + ROW - 1), PhoneOS.W, 1);
            this.hits.add(0, Math.max(y, 220), PhoneOS.W, ROW, () -> this.enter(id));
         }

         y += ROW;
      }

      if (threads.isEmpty()) {
         Ui.center(g, os.fonts.semibold(24.0F), Ui.LABEL, "No Messages", PhoneOS.W * 0.5F, 470.0F);
         Ui.center(g, os.fonts.regular(18.0F), Ui.SECONDARY, "Click the pencil to start a chat.", PhoneOS.W * 0.5F, 502.0F);
      }

      g.setColor(Color.WHITE);
      g.fillRect(0, 0, PhoneOS.W, 210);
      Ui.largeTitle(g, os, "Messages", 162.0F, Ui.LABEL);
      PhoneCallApp.netLine(g, os, Ui.MARGIN + 2, 200.0F);
      Icons.COMPOSE.draw(g, PhoneOS.W - 44.0F, 100.0F, 30.0F, ACCENT);
      this.hits.add(PhoneOS.W - 90.0F, 66.0F, 90.0F, 64.0F, () -> {
         this.picking = true;
         this.scrollY = 0;
      });
   }

   private void picker(Graphics2D g, PhoneOS os, CommsStore store) {
      Ui.back(g, os, "Messages", ACCENT);
      this.hits.add(0, 66, 220, 58, () -> this.picking = false);
      Ui.largeTitle(g, os, "New Message", 170.0F, Ui.LABEL);
      float y = 200;
      List<CommsStore.Contact> all = store.contacts();
      for (CommsStore.Contact c : all) {
         UUID id = UUID.fromString(c.uuid);
         PhoneCallApp.avatar(g, os, c.name, Ui.MARGIN + 24, y + 32, 22);
         Ui.text(g, os.fonts.regular(22.0F), Ui.LABEL, c.name, Ui.MARGIN + 60, y + 40);
         this.hits.add(0, y, PhoneOS.W, 64, () -> this.enter(id));
         y += 64;
         if (y > 940) {
            break;
         }
      }

      if (all.isEmpty()) {
         Ui.center(g, os.fonts.regular(18.0F), Ui.SECONDARY, "Add contacts in the Phone app first.", PhoneOS.W * 0.5F, 470.0F);
      }
   }

   // ------------------------------------------------------------ one chat

   private static List<String> wrap(Graphics2D g, Font f, String text, float max) {
      List<String> out = new ArrayList<>();
      for (String para : text.split("\n", -1)) {
         StringBuilder line = new StringBuilder();
         for (int i = 0; i < para.length(); i++) {
            line.append(para.charAt(i));
            if (Ui.width(g, f, line.toString()) > max) {
               int cut = line.lastIndexOf(" ");
               if (cut <= 0) {
                  cut = line.length() - 1;
               }

               out.add(line.substring(0, cut));
               line = new StringBuilder(line.substring(cut).stripLeading());
            }
         }

         out.add(line.toString());
      }

      return out;
   }

   private static String status(int s) {
      return switch (s) {
         case CommsStore.PENDING -> "Waiting — sends when both are online";
         case CommsStore.SENT -> "Sent";
         default -> "Delivered";
      };
   }

   private void chat(Graphics2D g, PhoneOS os, CommsStore store) {
      UUID id = this.thread;
      List<CommsStore.Message> msgs = store.messages(id);
      Font f = os.fonts.thai(20.0F);
      float lineH = 27.0F;
      // Lay out from the bottom up.
      float y = BAR_TOP - 14 + this.scrollY;
      int lastMine = -1;
      for (int i = msgs.size() - 1; i >= 0; i--) {
         if (msgs.get(i).mine) {
            lastMine = i;
            break;
         }
      }

      for (int i = msgs.size() - 1; i >= 0 && y > 120; i--) {
         CommsStore.Message m = msgs.get(i);
         if (i == lastMine) {
            Ui.right(g, os.fonts.regular(14.0F), m.status == CommsStore.PENDING ? Ui.ORANGE : Ui.SECONDARY, status(m.status), PhoneOS.W - Ui.MARGIN - 4, y);
            y -= 20;
         }

         List<String> lines = wrap(g, f, m.text, BUBBLE_MAX - 32);
         float w = 0;
         for (String l : lines) {
            w = Math.max(w, Ui.width(g, f, l));
         }

         float bw = w + 32;
         float bh = lines.size() * lineH + 20;
         float bx = m.mine ? PhoneOS.W - Ui.MARGIN - bw : Ui.MARGIN;
         float by = y - bh;
         Color fill = m.mine ? (m.status == CommsStore.PENDING ? new Color(0, 122, 255, 140) : ACCENT) : THEIRS;
         g.setColor(fill);
         g.fill(Ui.round(bx, by, bw, bh, 20));
         for (int k = 0; k < lines.size(); k++) {
            Ui.text(g, f, m.mine ? Color.WHITE : Ui.LABEL, lines.get(k), bx + 16, by + 34 + k * lineH);
         }

         y = by - 10;
         // Day/time label when there is a gap of over an hour.
         if (i > 0 && m.at - msgs.get(i - 1).at > 3_600_000L || i == 0) {
            Ui.center(g, os.fonts.regular(14.0F), Ui.SECONDARY, when(m.at), PhoneOS.W / 2.0F, y - 6);
            y -= 30;
         }
      }

      // Header.
      g.setColor(new Color(249, 249, 249));
      g.fillRect(0, 0, PhoneOS.W, 150);
      g.setColor(Ui.SEPARATOR);
      g.fillRect(0, 150, PhoneOS.W, 1);
      Ui.back(g, os, "", ACCENT);
      this.hits.add(0, 66, 120, 70, () -> this.thread = null);
      String name = store.name(id);
      PhoneCallApp.avatar(g, os, name, PhoneOS.W / 2.0F, 82, 22);
      boolean live = comms().verified(id);
      Ui.center(g, os.fonts.semibold(17.0F), Ui.LABEL, Ui.fit(g, os.fonts.semibold(17.0F), name, 260), PhoneOS.W / 2.0F, 126);
      g.setColor(live ? Ui.GREEN : Ui.GRAY);
      g.fill(new Ellipse2D.Float(PhoneOS.W / 2.0F + 16, 98, 10, 10));
      Icons.HANDSET.draw(g, PhoneOS.W - 46, 92, 28, ACCENT);
      this.hits.add(PhoneOS.W - 96, 60, 96, 70, () -> comms().call(id));
      if (msgs.isEmpty()) {
         Ui.center(g, os.fonts.regular(17.0F), Ui.SECONDARY, live ? "Connected. Say hi!" : "Messages wait here until " + name + " is online.", PhoneOS.W / 2.0F, 470);
      }

      // Input bar.
      g.setColor(new Color(249, 249, 249));
      g.fillRect(0, (int)BAR_TOP, PhoneOS.W, (int)(PhoneOS.HOME_BAR_ZONE - BAR_TOP));
      float fw = PhoneOS.W - Ui.MARGIN * 2 - 56;
      g.setColor(Color.WHITE);
      g.fill(Ui.round(Ui.MARGIN, BAR_TOP + 10, fw, 52, 26));
      g.setColor(new Color(0, 0, 0, 40));
      g.setStroke(new java.awt.BasicStroke(1.5F));
      g.draw(Ui.round(Ui.MARGIN, BAR_TOP + 10, fw, 52, 26));
      if (this.draft.isEmpty()) {
         Ui.text(g, f, Ui.TERTIARY, "Message", Ui.MARGIN + 20, BAR_TOP + 44);
      } else {
         String shown = this.draft.replace('\n', ' ');
         while (shown.length() > 1 && Ui.width(g, f, shown) > fw - 40) {
            shown = shown.substring(1);
         }

         Ui.text(g, f, Ui.LABEL, shown, Ui.MARGIN + 20, BAR_TOP + 44);
      }

      if (System.currentTimeMillis() / 530L % 2L == 0L) {
         String shown = this.draft.replace('\n', ' ');
         while (shown.length() > 1 && Ui.width(g, f, shown) > fw - 40) {
            shown = shown.substring(1);
         }

         g.setColor(ACCENT);
         g.fillRect((int)(Ui.MARGIN + 21 + Ui.width(g, f, shown)), (int)BAR_TOP + 22, 2, 28);
      }

      float sx = PhoneOS.W - Ui.MARGIN - 24;
      float sy = BAR_TOP + 36;
      g.setColor(this.draft.isBlank() ? Ui.GRAY : ACCENT);
      g.fill(new Ellipse2D.Float(sx - 22, sy - 22, 44, 44));
      g.setColor(Color.WHITE);
      g.setStroke(new java.awt.BasicStroke(4.0F, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
      g.draw(new java.awt.geom.Line2D.Float(sx, sy + 11, sx, sy - 11));
      g.draw(new java.awt.geom.Line2D.Float(sx - 9, sy - 2, sx, sy - 11));
      g.draw(new java.awt.geom.Line2D.Float(sx + 9, sy - 2, sx, sy - 11));
      this.hits.add(sx - 30, BAR_TOP, 60, 72, this::send);
   }

   private void send() {
      if (this.thread != null && !this.draft.isBlank()) {
         comms().send(this.thread, this.draft);
         this.draft = "";
         this.scrollY = 0;
      }
   }

   // ------------------------------------------------------------ input

   @Override
   public boolean press(float x, float y, PhoneOS os) {
      this.hits.press(x, y);
      return false;
   }

   @Override
   public void scroll(float x, float y, double amount, PhoneOS os) {
      if (this.thread != null) {
         this.scrollY = Math.max(0, Math.min(20000, this.scrollY + (float)amount * 60));
      } else {
         this.scrollY = Math.max(0, Math.min(5000, this.scrollY - (float)amount * ROW));
      }

      this.hits.bump();
   }

   @Override
   public boolean wantsText() {
      return this.thread != null;
   }

   @Override
   public boolean typed(String text, PhoneOS os) {
      if (this.thread == null) {
         return false;
      }

      if (this.draft.length() < 2000) {
         this.draft += text;
      }

      this.hits.bump();
      return true;
   }

   @Override
   public boolean key(int key, PhoneOS os) {
      if (this.thread == null) {
         return false;
      }

      if (key == Keys.BACKSPACE) {
         if (!this.draft.isEmpty()) {
            int cut = Character.isLowSurrogate(this.draft.charAt(this.draft.length() - 1)) && this.draft.length() >= 2 ? 2 : 1;
            this.draft = this.draft.substring(0, this.draft.length() - cut);
         }
      } else if (Keys.enter(key)) {
         this.send();
      } else {
         return false;
      }

      this.hits.bump();
      return true;
   }

   @Override
   public boolean back(PhoneOS os) {
      if (this.thread != null) {
         this.thread = null;
      } else if (this.picking) {
         this.picking = false;
      } else {
         return false;
      }

      this.scrollY = 0;
      this.hits.bump();
      return true;
   }

   @Override
   public int stateHash() {
      int h = this.hits.revision() * 31 + this.draft.hashCode() + comms().revision() * 17;
      return this.thread != null ? h * 31 + (int)(System.currentTimeMillis() / 530L) : h;
   }
}
