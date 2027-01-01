package dev.ossphone.os.apps;

import dev.ossphone.comms.Comms;
import dev.ossphone.comms.CommsStore;
import dev.ossphone.comms.Groups;
import dev.ossphone.os.Hits;
import dev.ossphone.os.Icons;
import dev.ossphone.os.Lang;
import dev.ossphone.os.Menu;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Phone ▸ Groups: make one, ask friends in, and call them all together. */
final class GroupsPage {
   private static final Color ACCENT = Ui.BLUE;
   private static final float TOP = 230.0F;
   private static final float ROW = 76.0F;
   /** In a group: where the list of its people is cut off, and how high each of them is. */
   private static final float PEOPLE = 492.0F;
   private static final float PERSON = 66.0F;
   private static final long SURE_MS = 4000L;

   private final Hits hits;
   /** The group that is open, or null. */
   private String open;
   private boolean picking;
   private final Set<UUID> picked = new LinkedHashSet<>();
   private float scroll;
   private long sureAt;

   GroupsPage(Hits hits) {
      this.hits = hits;
   }

   /** {@code id} null: the list of all groups, or ({@code pick}) the first page of a new one. */
   void show(String id, boolean pick) {
      this.reset();
      this.open = id;
      this.picking = pick;
   }

   private static Comms comms() {
      return Comms.get();
   }

   /** Something is open that covers the tabs. */
   boolean deep() {
      return this.open != null || this.picking;
   }

   void reset() {
      this.open = null;
      this.picking = false;
      this.picked.clear();
      this.scroll = 0.0F;
      this.sureAt = 0L;
      this.hits.bump();
   }

   boolean back() {
      if (this.picking) {
         this.picking = false;
         this.picked.clear();
      } else if (this.open != null) {
         this.open = null;
      } else {
         return false;
      }

      this.scroll = 0.0F;
      this.sureAt = 0L;
      this.hits.bump();
      return true;
   }

   void scroll(double amount) {
      this.scroll = Math.max(0.0F, Math.min(3000.0F, this.scroll - (float)amount * ROW));
      this.hits.bump();
   }

   void render(Graphics2D g, PhoneOS os, CommsStore store) {
      Groups groups = comms().groups();
      Groups.Group one = this.open == null ? null : groups.get(this.open);
      if (this.open != null && (one == null || !one.joined)) {
         // Deleted meanwhile, or we were taken out.
         this.open = null;
         this.picking = false;
         this.picked.clear();
         one = null;
      }

      if (this.picking) {
         this.pick(g, os, store, one);
      } else if (one != null) {
         this.group(g, os, store, one);
      } else {
         this.list(g, os, groups);
      }
   }

   // ------------------------------------------------------------ all of them

   private void list(Graphics2D g, PhoneOS os, Groups groups) {
      List<Groups.Group> all = groups.all();
      float y = TOP - this.scroll;
      for (Groups.Group one : all) {
         float h = one.joined ? ROW : ROW + 52.0F;
         if (y + h > TOP && y < 950.0F) {
            this.row(g, os, groups, one, y, h);
         }

         y += h;
      }

      if (all.isEmpty()) {
         Ui.center(g, os.fonts.semibold(24.0F), Ui.LABEL, "No Groups", PhoneOS.W * 0.5F, 470.0F);
         Ui.center(g, os.fonts.regular(18.0F), Ui.SECONDARY, "Click + to make one and ask friends in.", PhoneOS.W * 0.5F, 502.0F);
      }

      g.setColor(Ui.PAGE);
      g.fillRect(0, 0, PhoneOS.W, (int)TOP - 10);
      Ui.largeTitle(g, os, "Groups", 162.0F, Ui.LABEL);
      PhoneCallApp.netLine(g, os, Ui.MARGIN + 2, 202.0F);
      PhoneCallApp.notice(g, os);
      Icons.PLUS.draw(g, PhoneOS.W - 40, 100, 28.0F, ACCENT);
      this.hits.add(PhoneOS.W - 90, 66, 90, 64, () -> {
         this.picking = true;
         this.scroll = 0.0F;
      });
   }

   private void row(Graphics2D g, PhoneOS os, Groups groups, Groups.Group one, float y, float h) {
      float x = Ui.MARGIN + 64.0F;
      face(g, Ui.MARGIN + 26.0F, y + ROW / 2.0F, 24.0F, one.id);
      Font nf = os.fonts.thaiBold(22.0F);
      Font sf = os.fonts.regular(17.0F);
      float most = PhoneOS.W - x - 90.0F;
      Ui.text(g, nf, Ui.LABEL, Ui.fit(g, nf, one.name, most), x, y + 34.0F);
      if (one.joined) {
         Set<UUID> there = comms().groupCalls().there(one.id);
         Ui.text(g, sf, there.isEmpty() ? Ui.SECONDARY : Ui.GREEN, Ui.fit(g, sf, about(groups, one, there), most), x, y + 60.0F);
         Icons.HANDSET.draw(g, PhoneOS.W - Ui.MARGIN - 20.0F, y + ROW / 2.0F, 26.0F, there.isEmpty() ? ACCENT : Ui.GREEN);
         float top = Math.max(y, TOP);
         this.hits.add(0.0F, top, PhoneOS.W - 90.0F, y + ROW - top, () -> {
            this.open = one.id;
            this.scroll = 0.0F;
            comms().groupCalls().look(one.id, System.currentTimeMillis());
         });
         this.hits.add(PhoneOS.W - 90.0F, top, 90.0F, y + ROW - top, () -> comms().callGroup(one.id));
      } else {
         String asks = Lang.f("{} invites you to this group", groups.name(UUID.fromString(one.owner)));
         Ui.text(g, sf, Ui.SECONDARY, Ui.fit(g, sf, asks, PhoneOS.W - x - Ui.MARGIN), x, y + 60.0F);
         float w = (PhoneOS.W - x - Ui.MARGIN - 8.0F) / 2.0F;
         this.button(g, os, x, y + 72.0F, w, 40.0F, "Join", ACCENT, Color.WHITE, () -> groups.join(one.id));
         this.button(g, os, x + w + 8.0F, y + 72.0F, w, 40.0F, "Decline", Ui.FILL, Ui.LABEL, () -> groups.leave(one.id));
      }

      g.setColor(Ui.SEPARATOR);
      g.fillRect((int)x, (int)(y + h - 1.0F), PhoneOS.W - (int)x, 1);
   }

   /** Who is in the call, or how many people there are. */
   private static String about(Groups groups, Groups.Group one, Set<UUID> there) {
      return there.isEmpty() ? Lang.f("{} people", one.members.size())
         : Lang.f("In a call: {}", String.join(", ", there.stream().map(groups::name).toList()));
   }

   /** A group has two heads for a face. */
   static void face(Graphics2D g, float cx, float cy, float r, String id) {
      g.setColor(Color.getHSBColor(Math.floorMod(id.hashCode(), 360) / 360.0F, 0.42F, 0.72F));
      g.fill(new Ellipse2D.Float(cx - r, cy - r, r * 2.0F, r * 2.0F));
      Icons.PERSON.draw(g, cx + r * 0.32F, cy - r * 0.05F, r * 0.85F, new Color(255, 255, 255, 150));
      Icons.PERSON.draw(g, cx - r * 0.22F, cy + r * 0.05F, r, Color.WHITE);
   }

   private void button(Graphics2D g, PhoneOS os, float x, float y, float w, float h, String label, Color fill, Color ink, Runnable run) {
      g.setColor(fill);
      g.fill(Ui.round(x, y, w, h, 12.0F));
      Font f = os.fonts.semibold(h > 45.0F ? 21.0F : 17.0F);
      Ui.center(g, f, ink, Ui.fit(g, f, label, w - 10.0F), x + w / 2.0F, y + h / 2.0F + 6.5F);
      if (y > TOP - 12.0F) {
         this.hits.add(x, y, w, h, run);
      }
   }

   // ------------------------------------------------------------ one of them

   private void group(Graphics2D g, PhoneOS os, CommsStore store, Groups.Group one) {
      Groups groups = comms().groups();
      UUID me = comms().me();
      boolean mine = one.mine(me);
      Set<UUID> there = comms().groupCalls().there(one.id);
      boolean ours = one.id.equals(comms().callGroup());
      comms().showing(one.members.stream().map(Groups.Member::id).toList());
      float y = PEOPLE + 6.0F - this.scroll;
      for (Groups.Member m : one.members) {
         if (y + PERSON > PEOPLE && y < PhoneOS.H) {
            boolean talks = m.id().equals(me) ? ours : there.contains(m.id());
            this.person(g, os, store, one, m, y, talks);
         }

         y += PERSON;
      }

      if (mine && one.members.size() < Groups.MOST) {
         Icons.PLUS.draw(g, Ui.MARGIN + 24.0F, y + 33.0F, 24.0F, ACCENT);
         Ui.text(g, os.fonts.regular(20.0F), ACCENT, "Add People", Ui.MARGIN + 60.0F, y + 40.0F);
         this.under(0.0F, y, PhoneOS.W, PERSON, () -> {
            this.picking = true;
            this.scroll = 0.0F;
         });
         y += PERSON;
      }

      boolean sure = System.currentTimeMillis() - this.sureAt < SURE_MS;
      String end = mine ? sure ? "Tap again to delete it for everybody" : "Delete Group" : sure ? "Tap again to leave" : "Leave Group";
      Ui.text(g, os.fonts.regular(20.0F), Ui.RED, end, Ui.MARGIN + 6.0F, y + 44.0F);
      this.under(0.0F, y + 6.0F, PhoneOS.W, 60.0F, () -> {
         if (System.currentTimeMillis() - this.sureAt < SURE_MS) {
            this.back();
            groups.leave(one.id);
         } else {
            this.sureAt = System.currentTimeMillis();
         }
      });

      g.setColor(Ui.PAGE);
      g.fillRect(0, 0, PhoneOS.W, (int)PEOPLE);
      Ui.back(g, os, "Groups", ACCENT);
      this.hits.add(0.0F, 66.0F, 220.0F, 58.0F, this::back);
      if (mine) {
         Ui.right(g, os.fonts.regular(22.0F), ACCENT, "Edit", PhoneOS.W - Ui.MARGIN, 104.0F);
         this.hits.add(PhoneOS.W - 110.0F, 66.0F, 110.0F, 58.0F, () -> os.ask("Group Name", one.name, one.name, to -> groups.rename(one.id, to)));
      }

      face(g, PhoneOS.W / 2.0F, 206.0F, 58.0F, one.id);
      Font big = os.fonts.thaiBold(34.0F);
      Ui.center(g, big, Ui.LABEL, Ui.fit(g, big, one.name, PhoneOS.W - 40.0F), PhoneOS.W / 2.0F, 316.0F);
      Font line = os.fonts.regular(18.0F);
      Ui.center(g, line, there.isEmpty() ? Ui.SECONDARY : Ui.GREEN, Ui.fit(g, line, about(groups, one, there), PhoneOS.W - 40.0F), PhoneOS.W / 2.0F, 348.0F);
      float half = (PhoneOS.W - Ui.MARGIN * 2.0F - 10.0F) / 2.0F;
      g.setColor(Ui.GREEN);
      g.fill(Ui.round(Ui.MARGIN, 376.0F, half, 58.0F, 16.0F));
      Font bf = os.fonts.semibold(22.0F);
      String label = there.isEmpty() || ours ? "Call Group" : "Join Call";
      wide(g, bf, Icons.HANDSET, label, Ui.MARGIN, half);
      this.hits.add(Ui.MARGIN, 376.0F, half, 58.0F, () -> comms().callGroup(one.id));
      g.setColor(ACCENT);
      g.fill(Ui.round(Ui.MARGIN + half + 10.0F, 376.0F, half, 58.0F, 16.0F));
      wide(g, bf, Icons.BUBBLE, "Message", Ui.MARGIN + half + 10.0F, half);
      this.hits.add(Ui.MARGIN + half + 10.0F, 376.0F, half, 58.0F, () -> {
         MessagesApp.openThread(comms().groupRoom(one));
         os.openApp("messages");
      });
      Ui.caption(g, os, "People", 476.0F, false);
      PhoneCallApp.notice(g, os);
   }

   /** A symbol and a word in the middle of a wide button. */
   private static void wide(Graphics2D g, Font f, Icons.Glyph glyph, String label, float x, float w) {
      Font fits = Ui.smaller(g, f, label, w - 56.0F);
      float cx = x + w / 2.0F;
      glyph.draw(g, cx - Ui.width(g, fits, Lang.t(label)) / 2.0F - 12.0F, 405.0F, 24.0F, Color.WHITE);
      Ui.center(g, fits, Color.WHITE, label, cx + 12.0F, 413.0F);
   }

   private void person(Graphics2D g, PhoneOS os, CommsStore store, Groups.Group one, Groups.Member m, float y, boolean talks) {
      UUID id = m.id();
      boolean self = id.equals(comms().me());
      boolean mine = one.mine(comms().me());
      String name = self ? Lang.t("You") : comms().groups().name(id);
      if (self) {
         PhoneCallApp.avatar(g, os, name, Ui.MARGIN + 24.0F, y + 33.0F, 22.0F);
      } else {
         PhoneCallApp.avatar(g, os, name, Ui.MARGIN + 24.0F, y + 33.0F, 22.0F, id);
      }

      float x = Ui.MARGIN + 60.0F;
      Font nf = os.fonts.thaiBold(21.0F);
      Ui.text(g, nf, Ui.LABEL, Ui.fit(g, nf, name, PhoneOS.W - x - 110.0F), x, y + 30.0F);
      String sub = talks ? "In the call" : m.uuid.equals(one.owner) ? "Group owner" : m.in ? "Member" : "Has not joined yet";
      Ui.text(g, os.fonts.regular(16.0F), talks ? Ui.GREEN : Ui.SECONDARY, sub, x, y + 54.0F);
      if (mine && !self) {
         Ui.right(g, os.fonts.regular(17.0F), Ui.RED, "Remove", PhoneOS.W - Ui.MARGIN, y + 40.0F);
         this.under(PhoneOS.W - 110.0F, y, 110.0F, PERSON, () -> {
            comms().groups().remove(one.id, id);
            os.undo(Lang.f("{} removed", name), () -> comms().addToGroup(one.id, List.of(id)));
         });
      } else if (!self && store.contact(id) == null && !store.blocked(id)) {
         // Known by the group only: they can be asked to be a friend.
         Icons.PLUS.draw(g, PhoneOS.W - Ui.MARGIN - 14.0F, y + 33.0F, 22.0F, ACCENT);
         this.under(PhoneOS.W - 80.0F, y, 80.0F, PERSON, () -> comms().addByName(m.name, who -> {
            if (who != null) {
               os.undo(Lang.f("Request sent to {}", who.name()), null);
            }
         }));
      }

      g.setColor(Ui.SEPARATOR);
      g.fillRect((int)x, (int)(y + PERSON - 1.0F), PhoneOS.W - (int)x, 1);
   }

   /** Only what is not under the upper part can be tapped. */
   private void under(float x, float y, float w, float h, Runnable run) {
      float top = Math.max(y, PEOPLE);
      if (y + h > top) {
         this.hits.add(x, top, w, y + h - top, run);
      }
   }

   // ------------------------------------------------------------ who comes in

   /** {@code to}: the group they are for, or null for a new one. */
   private void pick(Graphics2D g, PhoneOS os, CommsStore store, Groups.Group to) {
      List<CommsStore.Contact> all = new ArrayList<>(store.friends());
      all.removeIf(c -> store.blocked(UUID.fromString(c.uuid)) || to != null && to.member(store.now(UUID.fromString(c.uuid))) != null);
      comms().showing(all.stream().map(c -> UUID.fromString(c.uuid)).toList());
      int room = Groups.MOST - (to == null ? 1 : to.members.size());
      float y = TOP - this.scroll;
      Font nf = os.fonts.thaiBold(22.0F);
      for (CommsStore.Contact c : all) {
         if (y + ROW > TOP && y < 900.0F) {
            UUID id = UUID.fromString(c.uuid);
            PhoneCallApp.avatar(g, os, c.shown(), Ui.MARGIN + 26.0F, y + ROW / 2.0F, 24.0F, id);
            Ui.text(g, nf, Ui.LABEL, Ui.fit(g, nf, c.shown(), PhoneOS.W - 180.0F), Ui.MARGIN + 64.0F, y + 46.0F);
            float cx = PhoneOS.W - Ui.MARGIN - 20.0F;
            Ellipse2D.Float ring = new Ellipse2D.Float(cx - 15.0F, y + ROW / 2.0F - 15.0F, 30.0F, 30.0F);
            if (this.picked.contains(id)) {
               g.setColor(ACCENT);
               g.fill(ring);
               Icons.CHECK.draw(g, cx, y + ROW / 2.0F, 18.0F, Color.WHITE);
            } else {
               g.setColor(Ui.TERTIARY);
               g.setStroke(new BasicStroke(2.0F));
               g.draw(ring);
            }

            float top = Math.max(y, TOP);
            this.hits.add(0.0F, top, PhoneOS.W, y + ROW - top, () -> {
               if (!this.picked.remove(id) && this.picked.size() < room) {
                  this.picked.add(id);
               }
            });
            g.setColor(Ui.SEPARATOR);
            g.fillRect((int)Ui.MARGIN + 64, (int)(y + ROW - 1.0F), PhoneOS.W - (int)Ui.MARGIN - 64, 1);
         }

         y += ROW;
      }

      if (all.isEmpty()) {
         Ui.center(g, os.fonts.semibold(24.0F), Ui.LABEL, "Nobody to Add", PhoneOS.W * 0.5F, 470.0F);
         Ui.center(g, os.fonts.regular(18.0F), Ui.SECONDARY, "Add friends in Contacts or Air", PhoneOS.W * 0.5F, 502.0F);
      }

      g.setColor(Ui.PAGE);
      g.fillRect(0, 0, PhoneOS.W, (int)TOP - 10);
      Ui.back(g, os, "Cancel", ACCENT);
      this.hits.add(0.0F, 66.0F, 220.0F, 58.0F, this::back);
      Ui.largeTitle(g, os, to == null ? "New Group" : "Add People", 170.0F, Ui.LABEL);
      Ui.text(g, os.fonts.regular(16.0F), Ui.SECONDARY, Lang.f("{} of {} chosen", this.picked.size(), room), Ui.MARGIN + 2.0F, 202.0F);
      if (!this.picked.isEmpty()) {
         g.setColor(Ui.PAGE);
         g.fillRect(0, 900, PhoneOS.W, PhoneOS.H - 900);
         this.button(g, os, Ui.MARGIN, 912.0F, PhoneOS.W - Ui.MARGIN * 2.0F, 56.0F, to == null ? "Next" : "Add", ACCENT, Color.WHITE, () -> this.chosen(os, to));
      }
   }

   private void chosen(PhoneOS os, Groups.Group to) {
      List<UUID> who = List.copyOf(this.picked);
      if (to != null) {
         comms().addToGroup(to.id, who);
         this.back();
         return;
      }

      os.ask("Group Name", "Group Name", "", name -> {
         Groups.Group made = comms().createGroup(name, who);
         this.reset();
         if (made != null) {
            comms().groupRoom(made);
            this.open = made.id;
         }
      });
   }

   /** Holding a call of a group in the list of calls. */
   static Menu menu(String id) {
      return new Menu().add("Call Group", Icons.HANDSET, () -> comms().callGroup(id));
   }

   /** Another number once {@link #sureAt} has run out. */
   int stateHash() {
      return System.currentTimeMillis() - this.sureAt < SURE_MS ? 1 : 0;
   }
}
