package dev.ossphone.os.apps;

import dev.ossphone.os.Lang;
import dev.ossphone.os.Keys;

import dev.ossphone.comms.AccountProof;
import dev.ossphone.comms.Comms;
import dev.ossphone.comms.CommsStore;
import dev.ossphone.comms.Presence;
import dev.ossphone.os.Hits;
import dev.ossphone.os.Icons;
import dev.ossphone.os.Menu;
import dev.ossphone.os.PhoneApp;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.multiplayer.PlayerInfo;

/**
 * Phone: recent calls, contacts (added by Minecraft name or from the players on this server), each contact's safety
 * code, and the network settings (connection status and an optional TURN server).
 */
public final class PhoneCallApp implements PhoneApp {
   private static final Color ACCENT = Ui.BLUE;
   private static final float LIST_TOP = 230.0F;
   private static final float LIST_BOTTOM = 950.0F;
   private static final float CALL_ROW = 76.0F;

   private enum Field { NONE, ADD, TURN_URL, TURN_USER, TURN_PASS }

   private final Hits hits = new Hits();
   private final GroupsPage groups = new GroupsPage(this.hits);
   private int tab;
   private UUID detail;
   private boolean adding;
   /** The page with those who want to be friends. */
   private boolean asking;
   private Field field = Field.NONE;
   private String buffer = "";
   private String turnUrl;
   private String turnUser;
   private String turnPass;
   private volatile String addStatus;
   private float scrollY;
   /** The Contacts app: the same contact list on its own, without the Recents/Network tabs. */
   private final boolean contactsOnly;

   public PhoneCallApp() {
      this(false);
   }

   public PhoneCallApp(boolean contactsOnly) {
      this.contactsOnly = contactsOnly;
      if (contactsOnly) {
         this.tab = 1;
      }
   }

   private static Comms comms() {
      return Comms.get();
   }

   @Override
   public void render(Graphics2D g, float mx, float my, PhoneOS os) {
      this.hits.clear();
      g.setColor(Ui.PAGE);
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      CommsStore store = comms().store();
      if (store == null) {
         Ui.largeTitle(g, os, "Phone", 162.0F, Ui.LABEL);
         Ui.center(g, os.fonts.regular(20.0F), Ui.SECONDARY, "Join a world once to turn calls on.", PhoneOS.W * 0.5F, 480.0F);
         return;
      }

      if (this.detail != null) {
         this.detail(g, os, store);
         return;
      }

      if (this.asking) {
         this.requests(g, os, store);
         return;
      }

      if (this.contactsOnly) {
         this.contacts(g, os, store);
         return;
      }

      switch (this.tab) {
         case 0 -> this.recents(g, os, store);
         case 1 -> this.contacts(g, os, store);
         case 2 -> {
            this.groups.render(g, os, store);
            if (this.groups.deep()) {
               return;
            }
         }
         default -> this.network(g, os);
      }

      Ui.tabBar(g, os, new String[]{"Recents", "Contacts", "Groups", "Network"}, new Icons.Glyph[]{Icons.CLOCK_SMALL, Icons.PERSON, Icons.BUBBLE, Icons.GLOBE}, this.tab, ACCENT, false);
      int n = store.requests().size();
      if (n > 0) {
         count(g, os, PhoneOS.W * 0.375F + 20.0F, 976.0F, n);
      }

      int asked = comms().groupInvitations();
      if (asked > 0) {
         count(g, os, PhoneOS.W * 0.625F + 20.0F, 976.0F, asked);
      }
   }

   /** A red number. */
   private static void count(Graphics2D g, PhoneOS os, float cx, float cy, int n) {
      Font f = os.fonts.semibold(15.0F);
      String s = String.valueOf(n);
      float w = Math.max(24.0F, Ui.width(g, f, s) + 14.0F);
      g.setColor(Ui.RED);
      g.fill(Ui.round(cx - w * 0.5F, cy - 12.0F, w, 24.0F, 12.0F));
      Ui.center(g, f, Color.WHITE, s, cx, cy + 5.5F);
   }

   private void requests(Graphics2D g, PhoneOS os, CommsStore store) {
      List<CommsStore.Request> all = store.requests();
      float row = 122.0F;
      float y = LIST_TOP - this.scrollY;
      for (CommsStore.Request r : all) {
         if (y > PhoneOS.H) {
            break;
         }

         if (y + row > LIST_TOP) {
            UUID id = UUID.fromString(r.uuid);
            avatar(g, os, r.name, Ui.MARGIN + 26, y + 36, 24);
            Font nf = os.fonts.thaiBold(22.0F);
            String name = Ui.fit(g, nf, r.name, PhoneOS.W - 200);
            Ui.text(g, nf, Ui.LABEL, name, Ui.MARGIN + 64, y + 34);
            if (r.account) {
               badge(g, Ui.MARGIN + 78 + Ui.width(g, nf, name), y + 28, 18.0F);
            }

            Trust trust = r.account ? Trust.ACCOUNT : store.nameTaken(id, r.name) ? Trust.SAME_NAME : AccountProof.offline(id) ? Trust.OFFLINE : Trust.UNPROVEN;
            Font sf = os.fonts.regular(17.0F);
            Ui.text(g, sf, trust.color, Ui.fit(g, sf, trust.label, PhoneOS.W - Ui.MARGIN * 2 - 64), Ui.MARGIN + 64, y + 58);
            Ui.right(g, sf, Ui.SECONDARY, MessagesApp.when(r.at), PhoneOS.W - Ui.MARGIN, y + 34);
            float w = (PhoneOS.W - Ui.MARGIN * 2 - 64 - 16) / 3.0F;
            float x = Ui.MARGIN + 64;
            this.choice(g, os, x, y + 70, w, "Accept", ACCENT, Color.WHITE, () -> comms().acceptFriend(id));
            this.choice(g, os, x + w + 8, y + 70, w, "Decline", Ui.FILL, Ui.LABEL, () -> comms().declineFriend(id));
            this.choice(g, os, x + (w + 8) * 2, y + 70, w, "Block", Ui.FILL, Ui.RED, () -> block(os, store, id));
            g.setColor(Ui.SEPARATOR);
            g.fillRect((int)Ui.MARGIN + 64, (int)(y + row - 1), PhoneOS.W - (int)Ui.MARGIN - 64, 1);
         }

         y += row;
      }

      if (all.isEmpty()) {
         Ui.center(g, os.fonts.semibold(24.0F), Ui.LABEL, "No Requests", PhoneOS.W * 0.5F, 470.0F);
      }

      g.setColor(Ui.PAGE);
      g.fillRect(0, 0, PhoneOS.W, (int)LIST_TOP - 10);
      Ui.back(g, os, "Contacts", ACCENT);
      this.hits.add(0, 66, 220, 58, this::leaveRequests);
      Ui.largeTitle(g, os, "Friend Requests", 170.0F, Ui.LABEL);
      Ui.text(g, os.fonts.regular(16.0F), Ui.SECONDARY, "Only friends can call and message you.", Ui.MARGIN + 2, 202.0F);
   }

   private void leaveRequests() {
      this.asking = false;
      this.scrollY = 0;
   }

   private void choice(Graphics2D g, PhoneOS os, float x, float y, float w, String label, Color fill, Color text, Runnable run) {
      g.setColor(fill);
      g.fill(Ui.round(x, y, w, 40, 12));
      Font f = os.fonts.semibold(17.0F);
      Ui.center(g, f, text, Ui.fit(g, f, label, w - 10), x + w / 2, y + 26);
      if (y > LIST_TOP - 12) {
         this.hits.add(x, y, w, 40, run);
      }
   }

   // ------------------------------------------------------------ what can be done with somebody

   private static volatile boolean groupAsked;
   private static String groupTo;
   private static boolean groupNew;

   /** Opens Phone ▸ Groups: one of them, all ({@code id} null), or a new one. */
   static void openGroup(PhoneOS os, String id, boolean fresh) {
      groupTo = id;
      groupNew = fresh;
      groupAsked = true;
      os.openApp("phone");
   }

   private void goToGroup() {
      if (groupAsked && !this.contactsOnly) {
         groupAsked = false;
         this.detail = null;
         this.asking = false;
         this.tab = 2;
         this.groups.show(groupTo, groupNew);
      }
   }

   static void rename(PhoneOS os, CommsStore store, UUID id) {
      CommsStore.Contact c = store.contact(id);
      if (c != null) {
         os.ask("Name on This Phone", c.name, c.shown(), to -> store.nick(id, to));
      }
   }

   static void block(PhoneOS os, CommsStore store, UUID id) {
      boolean on = !store.blocked(id);
      String name = store.name(id);
      comms().block(id, on);
      os.undo(name + (on ? " can't call or message you now" : " unblocked"), () -> comms().block(id, !on));
   }

   private Menu contactMenu(PhoneOS os, CommsStore store, UUID id) {
      Menu m = new Menu();
      boolean known = store.contact(id) != null;
      boolean friend = store.friend(id);
      m.add(friend, "Call", Icons.HANDSET, () -> comms().call(id, false)).add(friend, "Video", Icons.VIDEO, () -> comms().call(id, true));
      m.add(friend, "Message", Icons.BUBBLE, () -> {
         MessagesApp.openThread(id);
         os.openApp("messages");
      });
      m.add(known, "Change Name", Icons.LETTERS, () -> rename(os, store, id));
      m.add(store.blocked(id) ? "Unblock" : "Block", Icons.BLOCK, () -> block(os, store, id));
      return m;
   }

   private void remove(PhoneOS os, CommsStore store, UUID id) {
      String name = store.name(id);
      this.detail = null;
      os.undo(Lang.f("{} removed", name), comms().remove(id));
   }

   @Override
   public Menu menu(float x, float y, PhoneOS os) {
      return this.detail == null && !this.contactsOnly && !this.inGroup() && y > 958.0F ? null : this.hits.menu(x, y);
   }

   // ------------------------------------------------------------ pieces

   static void avatar(Graphics2D g, PhoneOS os, String name, float cx, float cy, float r) {
      int hue = Math.abs(name.hashCode()) % 360;
      g.setColor(Color.getHSBColor(hue / 360.0F, 0.35F, 0.78F));
      g.fill(new Ellipse2D.Float(cx - r, cy - r, r * 2, r * 2));
      String initial = name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase();
      Ui.center(g, os.fonts.semibold(r * 0.95F), Color.WHITE, initial, cx, cy + r * 0.34F);
   }

   /** The same with a dot at its edge: green if they are online, gray if not, none while that is not known. */
   static void avatar(Graphics2D g, PhoneOS os, String name, float cx, float cy, float r, UUID id) {
      avatar(g, os, name, cx, cy, r);
      Presence.State s = comms().presence(id);
      if (s != Presence.State.UNKNOWN) {
         float d = r * 0.56F;
         float x = cx + r * 0.7F - d * 0.5F;
         float y = cy + r * 0.7F - d * 0.5F;
         g.setColor(Ui.PAGE);
         g.fill(new Ellipse2D.Float(x - 2.5F, y - 2.5F, d + 5.0F, d + 5.0F));
         g.setColor(s == Presence.State.ONLINE ? Ui.GREEN : Ui.GRAY);
         g.fill(new Ellipse2D.Float(x, y, d, d));
      }
   }

   /** How sure the phone is that a contact is who the name says. */
   enum Trust {
      CHANGED("Identity key changed", Ui.RED, null),
      SAME_NAME("Not verified · name already used", Ui.RED, "Two contacts have this name and this one could not show a Minecraft account. Ask them in game."),
      ACCOUNT("Verified account", Ui.SECONDARY, "Mojang confirms this phone belongs to the owner of this Minecraft account."),
      NEW("Not checked yet", Ui.SECONDARY, "Checked the first time your phones connect."),
      OFFLINE("Offline account · name not protected", Ui.ORANGE, "No Minecraft account behind it: anyone can use this name. Your phone still notices if a different phone answers."),
      UNPROVEN("Not verified", Ui.ORANGE, "They did not show a Minecraft account. Compare the safety code before you trust them.");

      final String label;
      final Color color;
      final String more;

      Trust(String label, Color color, String more) {
         this.label = label;
         this.color = color;
         this.more = more;
      }

      static Trust of(CommsStore store, CommsStore.Contact c) {
         UUID id = UUID.fromString(c.uuid);
         if (c.newKey != null) {
            return CHANGED;
         } else if (c.account) {
            return ACCOUNT;
         } else if (store.nameTaken(id, c.name)) {
            return SAME_NAME;
         } else if (AccountProof.offline(id)) {
            return OFFLINE;
         } else {
            return c.key == null ? NEW : UNPROVEN;
         }
      }
   }

   /** The blue tick of a verified account. */
   static void badge(Graphics2D g, float cx, float cy, float size) {
      Icons.SHIELD.draw(g, cx, cy, size, ACCENT);
      g.setColor(Color.WHITE);
      g.setStroke(new java.awt.BasicStroke(size * 0.13F, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
      java.awt.geom.Path2D.Float p = new java.awt.geom.Path2D.Float();
      p.moveTo(cx - size * 0.18F, cy);
      p.lineTo(cx - size * 0.04F, cy + size * 0.14F);
      p.lineTo(cx + size * 0.19F, cy - size * 0.15F);
      g.draw(p);
   }

   /** One-line status of the connection to the PeerJS server, with a colored dot. */
   static void netLine(Graphics2D g, PhoneOS os, float x, float y) {
      Comms.Net n = comms().net();
      Color dot = switch (n) {
         case ONLINE -> Ui.GREEN;
         case CONNECTING, STARTING -> Ui.ORANGE;
         default -> Ui.RED;
      };
      String text = switch (n) {
         case OFF -> "Off";
         case STARTING -> "Starting…";
         case CONNECTING -> "Connecting…";
         case ONLINE -> "Online";
         case OFFLINE -> "Offline — call server unavailable, retrying";
         case ID_TAKEN -> "Your number is in use elsewhere";
         case NO_BROWSER -> "Chrome is needed for calls";
      };
      g.setColor(dot);
      g.fill(new Ellipse2D.Float(x, y - 11, 11, 11));
      Font f = os.fonts.regular(17.0F);
      Ui.text(g, f, Ui.SECONDARY, Ui.fit(g, f, text, PhoneOS.W - x - 40), x + 18, y);
   }

   private void header(Graphics2D g, PhoneOS os, String title) {
      g.setColor(Ui.PAGE);
      g.fillRect(0, 0, PhoneOS.W, (int)LIST_TOP - 10);
      Ui.largeTitle(g, os, title, 162.0F, Ui.LABEL);
      netLine(g, os, Ui.MARGIN + 2, 202.0F);
      notice(g, os);
   }

   /** What there is to say about the last call, over the list. */
   static void notice(Graphics2D g, PhoneOS os) {
      String notice = comms().notice();
      if (notice != null) {
         Font f = os.fonts.regular(17.0F);
         g.setColor(new Color(30, 30, 30, 220));
         float w = Math.min(PhoneOS.W - 40, Ui.width(g, f, notice) + 36);
         g.fill(Ui.round((PhoneOS.W - w) / 2, 880, w, 46, 23));
         Ui.center(g, f, Color.WHITE, Ui.fit(g, f, notice, w - 30), PhoneOS.W / 2.0F, 909);
      }
   }

   private void recents(Graphics2D g, PhoneOS os, CommsStore store) {
      List<CommsStore.Call> calls = store.calls();
      float y = LIST_TOP - this.scrollY;
      for (CommsStore.Call c : calls) {
         if (y > LIST_BOTTOM) {
            break;
         }

         if (y + CALL_ROW > LIST_TOP) {
            UUID id = UUID.fromString(c.uuid);
            String name = c.group != null && c.groupName != null ? c.groupName : store.name(id);
            Font nf = os.fonts.thaiBold(22.0F);
            Ui.text(g, nf, c.missed ? Ui.RED : Ui.LABEL, Ui.fit(g, nf, name, PhoneOS.W - 200), Ui.MARGIN + 30, y + 34);
            String sub = (c.group != null ? Lang.t("Group") + " · " : c.video ? Lang.t("Video") + " · " : "") + Lang.t(c.out ? "Outgoing" : (c.missed ? "Missed" : "Incoming")) + (c.seconds > 0 ? String.format(" · %d:%02d", c.seconds / 60, c.seconds % 60) : "");
            Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, sub, Ui.MARGIN + 30, y + 60);
            if (c.out || c.video) {
               (c.video ? Icons.VIDEO : Icons.HANDSET).draw(g, Ui.MARGIN + 10, y + 30, 16.0F, Ui.SECONDARY);
            }

            Ui.right(g, os.fonts.regular(18.0F), Ui.SECONDARY, MessagesApp.when(c.at), PhoneOS.W - Ui.MARGIN, y + 44);
            g.setColor(Ui.SEPARATOR);
            g.fillRect((int)Ui.MARGIN + 30, (int)(y + CALL_ROW - 1), PhoneOS.W - (int)Ui.MARGIN - 30, 1);
            boolean video = c.video;
            this.hits.add(0, Math.max(y, LIST_TOP), PhoneOS.W, CALL_ROW, () -> {
               if (c.group == null) {
                  comms().call(id, video);
               } else {
                  comms().callGroup(c.group);
               }
            });
            this.hits.hold(0, Math.max(y, LIST_TOP), PhoneOS.W, CALL_ROW, () -> (c.group == null ? this.contactMenu(os, store, id) : GroupsPage.menu(c.group)).red("Delete Call", Icons.TRASH, () -> os.undo("Call deleted", store.forget(List.of(c)))));
         }

         y += CALL_ROW;
      }

      if (calls.isEmpty()) {
         Ui.center(g, os.fonts.semibold(24.0F), Ui.LABEL, "No Recents", PhoneOS.W * 0.5F, 470.0F);
         Ui.center(g, os.fonts.regular(18.0F), Ui.SECONDARY, "Add a friend in Contacts and call them.", PhoneOS.W * 0.5F, 502.0F);
      }

      this.header(g, os, "Recents");
      if (!calls.isEmpty()) {
         Ui.right(g, os.fonts.regular(22.0F), ACCENT, Lang.of("Clear", "Clear (list)"), PhoneOS.W - Ui.MARGIN, 104.0F);
         this.hits.add(PhoneOS.W - 110.0F, 66.0F, 110.0F, 58.0F, () -> os.undo("Recents cleared", store.forget(calls)));
      }
   }

   private void contacts(Graphics2D g, PhoneOS os, CommsStore store) {
      float y = LIST_TOP - this.scrollY;
      if (this.adding) {
         y = this.addPanel(g, os, store, y);
      }

      int waiting = store.requests().size();
      if (waiting > 0) {
         if (y + CALL_ROW > LIST_TOP) {
            g.setColor(ACCENT);
            g.fill(new Ellipse2D.Float(Ui.MARGIN + 2, y + CALL_ROW / 2 - 24, 48, 48));
            Icons.PERSON.draw(g, Ui.MARGIN + 26, y + CALL_ROW / 2, 26.0F, Color.WHITE);
            Ui.text(g, os.fonts.semibold(22.0F), Ui.LABEL, "Friend Requests", Ui.MARGIN + 64, y + 46);
            count(g, os, PhoneOS.W - Ui.MARGIN - 20, y + CALL_ROW / 2, waiting);
            this.hits.add(0, Math.max(y, LIST_TOP), PhoneOS.W, CALL_ROW, () -> {
               this.asking = true;
               this.adding = false;
               this.field = Field.NONE;
               this.scrollY = 0;
            });
            g.setColor(Ui.SEPARATOR);
            g.fillRect((int)Ui.MARGIN + 64, (int)(y + CALL_ROW - 1), PhoneOS.W - (int)Ui.MARGIN - 64, 1);
         }

         y += CALL_ROW;
      }

      List<CommsStore.Contact> all = store.contacts();
      comms().showing(all.stream().map(c -> UUID.fromString(c.uuid)).toList());
      for (CommsStore.Contact c : all) {
         if (y > LIST_BOTTOM) {
            break;
         }

         if (y + CALL_ROW > LIST_TOP) {
            UUID id = UUID.fromString(c.uuid);
            avatar(g, os, c.shown(), Ui.MARGIN + 26, y + CALL_ROW / 2, 24, id);
            boolean blocked = store.blocked(id);
            Font nf = os.fonts.thaiBold(22.0F);
            Ui.text(g, nf, blocked ? Ui.SECONDARY : Ui.LABEL, Ui.fit(g, nf, c.shown(), PhoneOS.W - 160), Ui.MARGIN + 64, y + 34);
            Trust trust = Trust.of(store, c);
            if (trust == Trust.ACCOUNT) {
               badge(g, Math.min(PhoneOS.W - 84, Ui.MARGIN + 78 + Ui.width(g, nf, Ui.fit(g, nf, c.shown(), PhoneOS.W - 160))), y + 28, 18.0F);
            }

            boolean live = trust == Trust.ACCOUNT && comms().verified(id);
            Font sf = os.fonts.regular(17.0F);
            boolean friend = c.isFriend();
            Ui.text(g, sf, blocked ? Ui.RED : live ? Ui.GREEN : friend ? trust.color : Ui.SECONDARY, Ui.fit(g, sf, blocked ? "Blocked" : !friend ? "Request sent" : (c.nick != null ? c.name + " \u00b7 " : "") + Lang.t(live ? "Connected" : trust.label), PhoneOS.W - 180), Ui.MARGIN + 64, y + 60);
            if (friend) {
               Icons.HANDSET.draw(g, PhoneOS.W - Ui.MARGIN - 20, y + CALL_ROW / 2, 26.0F, ACCENT);
            } else {
               Icons.CLOCK_SMALL.draw(g, PhoneOS.W - Ui.MARGIN - 20, y + CALL_ROW / 2, 22.0F, Ui.SECONDARY);
            }

            this.hits.add(0, Math.max(y, LIST_TOP), PhoneOS.W - 90, CALL_ROW, () -> {
               this.detail = id;
               comms().reach(id);
            });
            this.hits.hold(0, Math.max(y, LIST_TOP), PhoneOS.W - 90, CALL_ROW, () -> this.contactMenu(os, store, id).red("Remove Contact", Icons.TRASH, () -> this.remove(os, store, id)));
            this.hits.add(PhoneOS.W - 90, Math.max(y, LIST_TOP), 90, CALL_ROW, () -> comms().call(id));
            g.setColor(Ui.SEPARATOR);
            g.fillRect((int)Ui.MARGIN + 64, (int)(y + CALL_ROW - 1), PhoneOS.W - (int)Ui.MARGIN - 64, 1);
         }

         y += CALL_ROW;
      }

      // Blocked, and not among the contacts any more.
      for (var b : store.blocked().entrySet()) {
         if (store.contact(b.getKey()) == null && y <= LIST_BOTTOM) {
            Ui.text(g, os.fonts.thai(22.0F), Ui.SECONDARY, Ui.fit(g, os.fonts.thai(22.0F), b.getValue(), PhoneOS.W - 200), Ui.MARGIN + 64, y + 34);
            Ui.text(g, os.fonts.regular(17.0F), Ui.RED, "Blocked", Ui.MARGIN + 64, y + 60);
            Ui.right(g, os.fonts.regular(20.0F), ACCENT, "Unblock", PhoneOS.W - Ui.MARGIN, y + 44);
            this.hits.add(PhoneOS.W - 130, Math.max(y, LIST_TOP), 130, CALL_ROW, () -> comms().block(b.getKey(), false));
            y += CALL_ROW;
         }
      }

      if (all.isEmpty() && !this.adding && waiting == 0 && store.blocked().isEmpty()) {
         Ui.center(g, os.fonts.semibold(24.0F), Ui.LABEL, "No Contacts", PhoneOS.W * 0.5F, 470.0F);
         Ui.center(g, os.fonts.regular(18.0F), Ui.SECONDARY, "Click + to add a player by name.", PhoneOS.W * 0.5F, 502.0F);
      }

      this.header(g, os, "Contacts");
      Icons.PLUS.draw(g, PhoneOS.W - 40, 100, 28.0F, ACCENT);
      this.hits.add(PhoneOS.W - 90, 66, 90, 64, () -> {
         this.adding = !this.adding;
         this.field = this.adding ? Field.ADD : Field.NONE;
         this.buffer = "";
         this.addStatus = null;
      });
   }

   /** Name field plus the players on this server; returns the y below it. */
   private float addPanel(Graphics2D g, PhoneOS os, CommsStore store, float y) {
      Ui.caption(g, os, "Add by Minecraft name", y + 24, false);
      float fy = y + 38;
      this.textField(g, os, Ui.MARGIN, fy, PhoneOS.W - Ui.MARGIN * 2 - 96, this.field == Field.ADD ? this.buffer : "", "Name", this.field == Field.ADD, false);
      this.hits.add(Ui.MARGIN, fy, PhoneOS.W - Ui.MARGIN * 2 - 96, 50, () -> this.field = Field.ADD);
      g.setColor(ACCENT);
      g.fill(Ui.round(PhoneOS.W - Ui.MARGIN - 86, fy, 86, 50, 12));
      Ui.center(g, os.fonts.semibold(20.0F), Color.WHITE, "Add", PhoneOS.W - Ui.MARGIN - 43, fy + 33);
      this.hits.add(PhoneOS.W - Ui.MARGIN - 86, fy, 86, 50, this::submitAdd);
      y = fy + 60;
      if (this.addStatus != null) {
         Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, this.addStatus, Ui.MARGIN + 4, y + 18);
         y += 30;
      }

      List<PlayerInfo> players = comms().serverPlayers();
      if (!players.isEmpty()) {
         Ui.caption(g, os, "On this server", y + 26, false);
         y += 38;
         if (players.stream().anyMatch(p -> AccountProof.offline(p.getProfile().id()))) {
            Ui.text(g, os.fonts.regular(15.0F), Ui.SECONDARY, "This server lets anyone use any name. Adding with Air is safer.", Ui.MARGIN + 6, y + 14);
            y += 24;
         }

         for (PlayerInfo p : players) {
            String name = p.getProfile().name();
            UUID id = p.getProfile().id();
            boolean known = store.contact(id) != null;
            Ui.text(g, os.fonts.regular(21.0F), Ui.LABEL, name, Ui.MARGIN + 6, y + 34);
            if (AccountProof.offline(id)) {
               Ui.text(g, os.fonts.regular(14.0F), Ui.ORANGE, "name not checked by this server", Ui.MARGIN + 18 + Ui.width(g, os.fonts.regular(21.0F), name), y + 33);
            }

            if (known) {
               Ui.right(g, os.fonts.regular(17.0F), Ui.SECONDARY, store.friend(id) ? "Friend" : "Request sent", PhoneOS.W - Ui.MARGIN, y + 34);
            } else {
               Icons.PLUS.draw(g, PhoneOS.W - Ui.MARGIN - 14, y + 28, 22.0F, ACCENT);
               this.hits.add(0, y, PhoneOS.W, 52, () -> {
                  comms().addByName(name, this::added);
               });
            }

            y += 52;
         }
      }

      g.setColor(Ui.SEPARATOR);
      g.fillRect(0, (int)y + 8, PhoneOS.W, 1);
      return y + 16;
   }

   private void submitAdd() {
      String name = this.buffer.strip();
      if (name.isEmpty()) {
         return;
      }

      this.addStatus = Lang.f("Looking up {}…", name);
      comms().addByName(name, found -> {
         if (found == null) {
            this.addStatus = Lang.f("No Minecraft player called {}", name);
            this.hits.bump();
         } else {
            this.added(found);
         }
      });
      this.buffer = "";
   }

   private void added(Comms.Added who) {
      this.addStatus = who == null ? null : who.friend() ? Lang.f("{} is your friend", who.name()) : Lang.f("Request sent to {}", who.name());
      this.hits.bump();
   }

   private void textField(Graphics2D g, PhoneOS os, float x, float y, float w, String value, String placeholder, boolean focused, boolean secret) {
      g.setColor(Ui.FILL);
      g.fill(Ui.round(x, y, w, 50, 12));
      if (focused) {
         g.setColor(ACCENT);
         g.setStroke(new java.awt.BasicStroke(2.0F));
         g.draw(Ui.round(x, y, w, 50, 12));
      }

      Font f = os.fonts.thai(20.0F);
      String shown = secret ? "•".repeat(value.length()) : value;
      if (shown.isEmpty() && !focused) {
         Ui.text(g, f, Ui.TERTIARY, placeholder, x + 14, y + 33);
      } else {
         String fitted = shown;
         while (fitted.length() > 1 && Ui.width(g, f, fitted) > w - 34) {
            fitted = fitted.substring(1);
         }

         Ui.text(g, f, Ui.LABEL, fitted, x + 14, y + 33);
         if (focused && System.currentTimeMillis() / 530L % 2L == 0L) {
            g.setColor(ACCENT);
            g.fillRect((int)(x + 16 + Ui.width(g, f, fitted)), (int)y + 12, 2, 26);
         }
      }
   }

   private void detail(Graphics2D g, PhoneOS os, CommsStore store) {
      UUID id = this.detail;
      CommsStore.Contact c = store.contact(id);
      if (c == null) {
         this.detail = null;
         return;
      }

      Ui.back(g, os, "Contacts", ACCENT);
      this.hits.add(0, 66, 220, 58, () -> this.detail = null);
      Ui.right(g, os.fonts.regular(22.0F), ACCENT, "Edit", PhoneOS.W - Ui.MARGIN, 104.0F);
      this.hits.add(PhoneOS.W - 110.0F, 66.0F, 110.0F, 58.0F, () -> rename(os, store, id));
      avatar(g, os, c.shown(), PhoneOS.W / 2.0F, 230, 70);
      Font big = os.fonts.thaiBold(36.0F);
      Ui.center(g, big, Ui.LABEL, Ui.fit(g, big, c.shown(), PhoneOS.W - 40), PhoneOS.W / 2.0F, 356);
      boolean blocked = store.blocked(id);
      boolean live = comms().verified(id);
      Ui.center(g, os.fonts.regular(18.0F), blocked ? Ui.RED : live ? Ui.GREEN : Ui.SECONDARY, (c.nick != null ? c.name + " \u00b7 " : "") + Lang.t(blocked ? "Blocked" : !c.isFriend() ? "Request sent" : live ? "Connected" : "Not connected right now"), PhoneOS.W / 2.0F, 388);
      if (c.isFriend()) {
         // Call and Message.
         float bw = (PhoneOS.W - Ui.MARGIN * 4) / 3;
         this.action(g, os, Ui.MARGIN, 420, bw, Icons.HANDSET, "Call", () -> comms().call(id, false));
         this.action(g, os, Ui.MARGIN * 2 + bw, 420, bw, Icons.VIDEO, "Video", () -> comms().call(id, true));
         this.action(g, os, Ui.MARGIN * 3 + bw * 2, 420, bw, Icons.BUBBLE, "Message", () -> {
            MessagesApp.openThread(id);
            os.openApp("messages");
         });
      } else {
         Ui.card(g, 420, 96, Ui.GROUPED_BG);
         Font wf = os.fonts.regular(17.0F);
         Ui.center(g, wf, Ui.LABEL, Ui.fit(g, wf, Lang.f("Waiting for {} to accept your request", c.shown()), PhoneOS.W - Ui.INSET * 2 - 24), PhoneOS.W / 2.0F, 462);
         Ui.center(g, os.fonts.regular(15.0F), Ui.SECONDARY, "You can call and message after that.", PhoneOS.W / 2.0F, 490);
      }

      float y = 560;
      if (c.newKey != null) {
         Ui.card(g, y, 150, new Color(255, 59, 48, 30));
         Icons.SHIELD.draw(g, Ui.INSET + 34, y + 36, 26, Ui.RED);
         Ui.text(g, os.fonts.semibold(20.0F), Ui.RED, "Identity key changed", Ui.INSET + 56, y + 44);
         Font sf = os.fonts.regular(16.0F);
         Ui.text(g, sf, Ui.LABEL, c.account ? "This phone could not show the Minecraft account" : "This may be a new install, or someone else using", Ui.INSET + 18, y + 76);
         Ui.text(g, sf, Ui.LABEL, c.account ? Lang.f("of {}. It is probably someone else.", Ui.fit(g, sf, c.name, 140)) : Lang.f("their number. Ask {} in game before trusting.", Ui.fit(g, sf, c.name, 140)), Ui.INSET + 18, y + 98);
         g.setColor(Ui.RED);
         g.fill(Ui.round(Ui.INSET + 18, y + 108, 190, 34, 10));
         Ui.center(g, os.fonts.semibold(17.0F), Color.WHITE, "Trust new key", Ui.INSET + 113, y + 131);
         this.hits.add(Ui.INSET + 18, y + 108, 190, 34, () -> comms().acceptNewKey(id));
         y += 170;
      } else {
         Trust trust = Trust.of(store, c);
         Font tf = os.fonts.regular(16.0F);
         List<String> lines = trust.more == null ? List.of() : Ui.lines(g, tf, trust.more, PhoneOS.W - Ui.INSET * 2 - 74);
         float h = 50 + lines.size() * 22;
         Ui.card(g, y, h, Ui.GROUPED_BG);
         if (trust == Trust.ACCOUNT) {
            badge(g, Ui.INSET + 30, y + 30, 28);
         } else {
            Icons.SHIELD.draw(g, Ui.INSET + 30, y + 30, 26, trust.color);
         }

         Ui.text(g, os.fonts.semibold(19.0F), trust == Trust.ACCOUNT ? Ui.LABEL : trust.color, trust.label, Ui.INSET + 56, y + 34);
         for (int i = 0; i < lines.size(); i++) {
            Ui.text(g, tf, Ui.SECONDARY, lines.get(i), Ui.INSET + 56, y + 58 + i * 22);
         }

         y += h + 14;
      }

      String code = comms().safetyCode(id);
      Ui.caption(g, os, "Safety code", y + 20, false);
      Ui.card(g, y + 32, 150, Ui.GROUPED_BG);
      if (code == null) {
         Ui.text(g, os.fonts.regular(18.0F), Ui.SECONDARY, "Shows after the first connection.", Ui.INSET + 18, y + 80);
      } else {
         String[] lines = code.split("\n");
         Font cf = os.fonts.semibold(26.0F);
         for (int i = 0; i < lines.length; i++) {
            Ui.center(g, cf, Ui.LABEL, lines[i], PhoneOS.W / 2.0F, y + 78 + i * 36);
         }

         Font sf = os.fonts.regular(15.0F);
         Ui.center(g, sf, Ui.SECONDARY, "Same code on both phones = nobody in between.", PhoneOS.W / 2.0F, y + 166);
      }

      y += 190;
      Ui.text(g, os.fonts.regular(20.0F), Ui.RED, "Remove Contact", Ui.MARGIN + 6, y + 30);
      this.hits.add(0, y, PhoneOS.W / 2.0F, 50, () -> this.remove(os, store, id));
      Ui.right(g, os.fonts.regular(20.0F), blocked ? ACCENT : Ui.RED, blocked ? "Unblock" : "Block", PhoneOS.W - Ui.MARGIN - 6, y + 30);
      this.hits.add(PhoneOS.W / 2.0F, y, PhoneOS.W / 2.0F, 50, () -> block(os, store, id));
   }

   private void action(Graphics2D g, PhoneOS os, float x, float y, float w, Icons.Glyph glyph, String label, Runnable run) {
      g.setColor(Ui.GROUPED_BG);
      g.fill(Ui.round(x, y, w, 96, 16));
      glyph.draw(g, x + w / 2, y + 36, 30, ACCENT);
      Ui.center(g, os.fonts.regular(18.0F), ACCENT, label, x + w / 2, y + 80);
      this.hits.add(x, y, w, 96, run);
   }

   private void network(Graphics2D g, PhoneOS os) {
      Comms c = comms();
      Comms.Config cfg = c.config();
      if (this.turnUrl == null && cfg != null) {
         this.turnUrl = cfg.turnUrl;
         this.turnUser = cfg.turnUser;
         this.turnPass = cfg.turnPass;
      }

      Ui.largeTitle(g, os, "Network", 162.0F, Ui.LABEL);
      netLine(g, os, Ui.MARGIN + 2, 202.0F);
      float y = 236;
      Font sf = os.fonts.regular(16.0F);
      String host = c.netHost();
      Ui.text(g, sf, Ui.SECONDARY, c.throughServer() ? "This server carries chat and games  ·  voice goes straight to them"
         : Lang.f("Call server: {}  ·  voice goes straight between players", host.isEmpty() ? "-" : host), Ui.MARGIN + 2, y);
      y += 44;
      Ui.caption(g, os, "TURN server (optional)", y, false);
      Font hf = os.fonts.regular(15.0F);
      Ui.text(g, hf, Ui.SECONDARY, "Only needed if calls fail with \"can't connect directly\".", Ui.MARGIN + 2, y + 24);
      y += 40;
      y = this.labeled(g, os, y, "URL", Field.TURN_URL, this.turnUrl, "turn:example.com:3478", false);
      y = this.labeled(g, os, y, "Username", Field.TURN_USER, this.turnUser, "", false);
      y = this.labeled(g, os, y, "Password", Field.TURN_PASS, this.turnPass, "", true);
      g.setColor(ACCENT);
      g.fill(Ui.round(Ui.MARGIN, y + 10, PhoneOS.W - Ui.MARGIN * 2, 52, 14));
      Ui.center(g, os.fonts.semibold(21.0F), Color.WHITE, "Save and Reconnect", PhoneOS.W / 2.0F, y + 44);
      this.hits.add(Ui.MARGIN, y + 10, PhoneOS.W - Ui.MARGIN * 2, 52, this::saveTurn);
      y += 90;
      String notice = c.notice();
      if (notice != null) {
         Ui.center(g, sf, Ui.GREEN, Ui.fit(g, sf, notice, PhoneOS.W - 40), PhoneOS.W / 2.0F, y);
      }

      if (cfg != null) {
         Ui.card(g, 716, 104, Ui.GROUPED_BG);
         Ui.text(g, os.fonts.regular(20.0F), Ui.LABEL, "Verified Accounts Only", Ui.INSET + 18, 750);
         Ui.text(g, hf, Ui.SECONDARY, "Strangers without a real Minecraft account can't", Ui.INSET + 18, 778);
         Ui.text(g, hf, Ui.SECONDARY, "ask to be your friend.", Ui.INSET + 18, 798);
         Ui.toggle(g, PhoneOS.W - Ui.INSET - 84, 726, cfg.onlyAccounts);
         this.hits.add(Ui.INSET, 716, PhoneOS.W - Ui.INSET * 2, 104, () -> c.setOnlyAccounts(!cfg.onlyAccounts));
      }

      Ui.text(g, hf, Ui.SECONDARY, "Free: you can run your own TURN (coturn) or use a", Ui.MARGIN + 2, 880);
      Ui.text(g, hf, Ui.SECONDARY, "provider's free tier. Settings are saved in comms.json.", Ui.MARGIN + 2, 902);
   }

   private float labeled(Graphics2D g, PhoneOS os, float y, String label, Field f, String value, String placeholder, boolean secret) {
      Ui.text(g, os.fonts.regular(17.0F), Ui.LABEL, label, Ui.MARGIN + 2, y + 20);
      boolean focused = this.field == f;
      this.textField(g, os, Ui.MARGIN, y + 28, PhoneOS.W - Ui.MARGIN * 2, focused ? this.buffer : (value == null ? "" : value), placeholder, focused, secret);
      this.hits.add(Ui.MARGIN, y + 28, PhoneOS.W - Ui.MARGIN * 2, 50, () -> this.focus(f));
      return y + 90;
   }

   private void focus(Field f) {
      this.commitField();
      this.field = f;
      this.buffer = switch (f) {
         case TURN_URL -> this.turnUrl;
         case TURN_USER -> this.turnUser;
         case TURN_PASS -> this.turnPass;
         default -> "";
      };
      if (this.buffer == null) {
         this.buffer = "";
      }
   }

   /** Keeps what was typed into a TURN field. */
   private void commitField() {
      switch (this.field) {
         case TURN_URL -> this.turnUrl = this.buffer;
         case TURN_USER -> this.turnUser = this.buffer;
         case TURN_PASS -> this.turnPass = this.buffer;
         default -> {
         }
      }
   }

   private void saveTurn() {
      this.commitField();
      this.field = Field.NONE;
      String url = this.turnUrl == null ? "" : this.turnUrl.strip();
      if (!url.isEmpty() && !url.startsWith("turn:") && !url.startsWith("turns:")) {
         url = "turn:" + url;
         this.turnUrl = url;
      }

      comms().setTurn(url, this.turnUser == null ? "" : this.turnUser, this.turnPass == null ? "" : this.turnPass);
   }

   // ------------------------------------------------------------ input

   @Override
   public boolean press(float x, float y, PhoneOS os) {
      int t = this.detail == null && !this.asking && !this.contactsOnly && !this.inGroup() && comms().store() != null ? Ui.tabAt(x, y, 4) : -1;
      if (t >= 0) {
         this.commitField();
         this.tab = t;
         this.groups.reset();
         this.field = Field.NONE;
         this.adding = false;
         this.scrollY = 0;
         this.hits.bump();
         return false;
      }

      Field before = this.field;
      boolean hit = this.hits.press(x, y);
      if (!hit && before != Field.NONE && before != Field.ADD) {
         this.commitField();
         this.field = Field.NONE;
      }

      return false;
   }

   private boolean inGroup() {
      return !this.contactsOnly && this.tab == 2 && this.groups.deep();
   }

   @Override
   public void scroll(float x, float y, double amount, PhoneOS os) {
      if (this.detail == null && this.tab == 2 && !this.contactsOnly) {
         this.groups.scroll(amount);
      } else if (this.detail == null && this.tab < 2) {
         this.scrollY = Math.max(0, Math.min(3000, this.scrollY - (float)amount * CALL_ROW));
         this.hits.bump();
      }
   }

   @Override
   public boolean wantsText() {
      return this.field != Field.NONE && this.detail == null;
   }

   @Override
   public boolean typed(String text, PhoneOS os) {
      if (!this.wantsText()) {
         return false;
      }

      if (this.buffer.length() < 200) {
         this.buffer += text;
      }

      this.hits.bump();
      return true;
   }

   @Override
   public boolean key(int key, PhoneOS os) {
      if (!this.wantsText()) {
         return false;
      }

      if (key == Keys.BACKSPACE) {
         if (!this.buffer.isEmpty()) {
            this.buffer = this.buffer.substring(0, this.buffer.length() - 1);
         }
      } else if (Keys.enter(key)) {
         if (this.field == Field.ADD) {
            this.submitAdd();
         } else {
            this.saveTurn();
         }
      } else {
         return false;
      }

      this.hits.bump();
      return true;
   }

   @Override
   public boolean back(PhoneOS os) {
      if (this.field != Field.NONE) {
         this.commitField();
         this.field = Field.NONE;
         this.adding = false;
      } else if (this.detail != null) {
         this.detail = null;
      } else if (this.asking) {
         this.leaveRequests();
      } else if (this.adding) {
         this.adding = false;
      } else if (!this.inGroup() || !this.groups.back()) {
         return false;
      }

      this.hits.bump();
      return true;
   }

   @Override
   public void opened(PhoneOS os) {
      this.turnUrl = null;
      if (!this.contactsOnly && this.detail == null && !this.asking && comms().groupInvitations() > 0) {
         // Somebody asks us into a group: that is what the phone was opened for.
         this.tab = 2;
         this.groups.reset();
      }

      this.goToGroup();
      // Contacts app with nobody in it yet: go straight to adding by Minecraft name.
      CommsStore store = comms().store();
      if (this.contactsOnly && this.detail == null && store != null && store.contacts().isEmpty() && store.requests().isEmpty()) {
         this.adding = true;
         this.field = Field.ADD;
         this.buffer = "";
         this.addStatus = null;
      }
   }

   @Override
   public int stateHash() {
      int h = this.hits.revision() * 31 + this.buffer.hashCode() + comms().revision() * 17 + (comms().notice() != null ? 1 : 0);
      h = 31 * h + comms().net().ordinal() * 2 + this.groups.stateHash();
      return this.field != Field.NONE ? h * 31 + (int)(System.currentTimeMillis() / 530L) : h;
   }
}
