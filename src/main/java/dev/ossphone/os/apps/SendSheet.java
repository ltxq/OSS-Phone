package dev.ossphone.os.apps;

import dev.ossphone.comms.Comms;
import dev.ossphone.comms.CommsStore;
import dev.ossphone.os.Hits;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/** The sheet over a clip or a picture: which friends it goes to. */
public final class SendSheet {
   private static final float TOP = 590.0F;
   private static final float LIST = TOP + 78.0F;
   private static final float END = 936.0F;
   private static final float CELL_W = (PhoneOS.W - 24.0F) / 4.0F;
   private static final float CELL_H = 124.0F;

   public final Hits hits = new Hits();
   private final Consumer<String> copy;
   private String link;
   private BufferedImage cover;
   /** In place of a clip: something that has no link. */
   private Consumer<UUID> other;
   private final Set<UUID> sent = new HashSet<>();
   private float scroll;

   /** @param copy gets the link to be copied; null if only things without one are sent */
   public SendSheet(Consumer<String> copy) {
      this.copy = copy;
   }

   public boolean open() {
      return this.link != null || this.other != null;
   }

   /** The clip as it is now: another one may be playing by the time a friend is chosen. */
   void open(String link, BufferedImage cover) {
      this.link = link;
      this.other = null;
      this.cover = cover;
      this.sent.clear();
      this.scroll = 0.0F;
      this.hits.bump();
   }

   /** Something else than a clip: {@code send} gets everybody who is chosen. */
   public void open(Consumer<UUID> send) {
      this.open((String)null, null);
      this.other = send;
   }

   public void close() {
      this.link = null;
      this.other = null;
      this.cover = null;
      this.hits.bump();
   }

   public void scroll(double amount) {
      this.scroll -= (float)amount * 60.0F;
      this.hits.bump();
   }

   /** Those with a chat first, the newest at the top, then everybody else. */
   private static List<UUID> friends(CommsStore store) {
      List<UUID> all = new ArrayList<>(store.threads());
      all.removeIf(id -> !store.friend(id));
      for (CommsStore.Contact c : store.friends()) {
         UUID id = UUID.fromString(c.uuid);
         if (!all.contains(id)) {
            all.add(id);
         }
      }

      return all;
   }

   public void render(Graphics2D g, PhoneOS os) {
      this.hits.clear();
      this.hits.add(0, 0, PhoneOS.W, PhoneOS.H, this::close);
      this.hits.add(0, TOP, PhoneOS.W, PhoneOS.H - TOP, () -> {
      });
      g.setColor(new Color(0, 0, 0, 110));
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      g.setColor(Ui.SHEET);
      g.fill(Ui.round(0, TOP, PhoneOS.W, PhoneOS.H - TOP + 40, 30));
      Ui.text(g, os.fonts.bold(26.0F), Ui.LABEL, "Send to", Ui.MARGIN, TOP + 50);
      Ui.right(g, os.fonts.semibold(20.0F), Ui.PINK, "Done", PhoneOS.W - Ui.MARGIN, TOP + 48);
      this.hits.add(PhoneOS.W - 120, TOP, 120, 74, this::close);
      CommsStore store = Comms.get().store();
      List<UUID> friends = store == null ? List.of() : friends(store);
      if (store == null) {
         Ui.center(g, os.fonts.regular(19.0F), Ui.SECONDARY, "Join a world once to turn messages on.", PhoneOS.W * 0.5F, 790.0F);
      } else {
         this.friends(g, os, store, friends);
      }

      if (this.link == null) {
         return;
      }

      g.setColor(Ui.BUTTON);
      g.fill(Ui.round(Ui.MARGIN, 952.0F, PhoneOS.W - Ui.MARGIN * 2, 56.0F, 16.0F));
      Ui.center(g, os.fonts.semibold(20.0F), Ui.LABEL, "Copy link", PhoneOS.W * 0.5F, 987.0F);
      this.hits.add(Ui.MARGIN, 952.0F, PhoneOS.W - Ui.MARGIN * 2, 56.0F, () -> {
         String url = this.link;
         this.close();
         this.copy.accept(url);
      });
   }

   private void friends(Graphics2D g, PhoneOS os, CommsStore store, List<UUID> friends) {
      // The last cell adds somebody.
      int rows = friends.size() / 4 + 1;
      this.scroll = Math.max(0.0F, Math.min(this.scroll, rows * CELL_H - (END - LIST)));
      Shape clip = g.getClip();
      g.clip(new Rectangle2D.Float(0, LIST, PhoneOS.W, END - LIST));
      for (int i = 0; i <= friends.size(); i++) {
         float cx = 12.0F + (i % 4 + 0.5F) * CELL_W;
         float y = LIST + i / 4 * CELL_H - this.scroll;
         float from = Math.max(y, LIST);
         float to = Math.min(y + CELL_H, END);
         if (to <= from) {
            continue;
         }

         Font f = os.fonts.regular(16.0F);
         if (i == friends.size()) {
            g.setColor(Ui.BUTTON);
            g.fill(new Ellipse2D.Float(cx - 34, y + 6, 68, 68));
            dev.ossphone.os.Icons.PLUS.draw(g, cx, y + 40, 26.0F, Ui.LABEL);
            Ui.center(g, f, Ui.LABEL, "Add friend", cx, y + 98);
            this.hits.add(cx - CELL_W / 2, from, CELL_W, to - from, () -> {
               this.close();
               os.openApp("contacts");
            });
            continue;
         }

         UUID id = friends.get(i);
         String name = store.name(id);
         PhoneCallApp.avatar(g, os, name, cx, y + 40, 34);
         boolean gone = this.sent.contains(id);
         if (gone) {
            g.setColor(Ui.PINK);
            g.fill(new Ellipse2D.Float(cx + 12, y + 50, 28, 28));
            g.setColor(Color.WHITE);
            g.setStroke(new BasicStroke(3.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            Path2D.Float tick = new Path2D.Float();
            tick.moveTo(cx + 20, y + 64);
            tick.lineTo(cx + 25, y + 69);
            tick.lineTo(cx + 33, y + 59);
            g.draw(tick);
         }

         Ui.center(g, f, gone ? Ui.PINK : Ui.LABEL, gone ? "Sent" : Ui.fit(g, f, name, CELL_W - 10), cx, y + 98);
         if (!gone) {
            this.hits.add(cx - CELL_W / 2, from, CELL_W, to - from, () -> {
               this.sent.add(id);
               if (this.other != null) {
                  this.other.accept(id);
               } else {
                  Comms.get().sendClip(id, this.link, this.cover);
               }
            });
         }
      }

      g.setClip(clip);
   }
}
