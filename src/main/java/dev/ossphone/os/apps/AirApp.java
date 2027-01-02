package dev.ossphone.os.apps;

import dev.ossphone.os.Lang;
import dev.ossphone.air.Air;
import dev.ossphone.air.AirItem;
import dev.ossphone.comms.Comms;
import dev.ossphone.comms.CommsStore;
import dev.ossphone.maps.Places;
import dev.ossphone.os.Device;
import dev.ossphone.os.Hits;
import dev.ossphone.os.Icons;
import dev.ossphone.os.PhoneApp;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.PhotoRoll;
import dev.ossphone.os.Ui;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.awt.geom.Ellipse2D;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/** Air: players with this phone within 100 blocks. Add them as friends, and share photos, notes, places and contacts. */
public final class AirApp implements PhoneApp {
   /** Where the players come from (tests put their own here). */
   public static Supplier<Air> source = () -> Comms.get().air();
   private static final float TOP = 262.0F;
   private static final float BOTTOM = 930.0F;
   private static final float PITCH = 176.0F;
   private static volatile AirItem sharing;
   private final Hits hits = new Hits();
   private boolean choosingMode;
   private String person;
   private Seenish kept;
   private AirItem.Kind picking;
   private List<Row> rows = List.of();
   private float scroll;
   private float rowScroll;
   private long opened;
   private final Map<Path, BufferedImage> thumbs = new ConcurrentHashMap<>();

   /** The player whose sheet is open, kept in case they walk away while it is up. */
   private record Seenish(Air.Seen seen, long at) {
   }

   private record Row(String title, String sub, Path photo, AirItem item) {
   }

   /** Opens Air to choose who gets something. */
   public static void share(PhoneOS os, AirItem item) {
      if (!os.installed("air")) {
         os.setInstalled("air", true);
      }

      os.openApp("air");
      // After opening: an app that closes on the way forgets what it was sharing.
      sharing = item;
   }

   private static Air air() {
      return source.get();
   }

   @Override
   public void opened(PhoneOS os) {
      this.opened = System.currentTimeMillis();
      this.person = null;
      this.picking = null;
      this.choosingMode = false;
      this.scroll = 0.0F;
      air().setOpen(true);
   }

   @Override
   public void rest() {
      this.thumbs.clear();
   }

   @Override
   public void closed() {
      sharing = null;
      air().setOpen(false);
   }

   // ------------------------------------------------------------ main page

   @Override
   public void render(Graphics2D g, float mx, float my, PhoneOS os) {
      this.hits.clear();
      g.setColor(Ui.PAGE);
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      Air air = air();
      this.rings(g);
      if (air.store() == null) {
         Ui.largeTitle(g, os, "Air", 162.0F, Ui.LABEL);
         Ui.center(g, os.fonts.regular(20.0F), Ui.SECONDARY, "Join a world once to turn Air on.", PhoneOS.W * 0.5F, 480.0F);
         return;
      }

      Air.Mode mode = air.mode();
      List<Air.Seen> seen = air.seen();
      this.people(g, os, seen);
      this.header(g, os, air, mode);
      if (mode == Air.Mode.OFF) {
         this.empty(g, os, "Air is off", "Nobody can find you, and you can't find them.", "Turn on", () -> air.setMode(Air.Mode.OPEN));
      } else if (dev.ossphone.comms.Comms.get().lacksBrowser()) {
         dev.ossphone.comms.Comms c = dev.ossphone.comms.Comms.get();
         float comes = c.browserComes();
         if (comes >= 0.0F) {
            this.empty(g, os, "Downloading Chrome", Math.round(comes * 100.0F) + "%", null, null);
         } else {
            this.empty(g, os, "No browser found", "Seeing each other's phones needs Chrome or Edge.", "Download Chrome", c::getBrowser);
         }
      } else if (seen.isEmpty()) {
         if (!air.online() && air.around() > 0) {
            this.empty(g, os, "Connecting…", "Air needs the internet to say hello.", null, null);
         } else if (air.around() == 0) {
            this.empty(g, os, "Nobody within " + Air.RANGE + " blocks", "Walk up to a friend on this server.", null, null);
         } else if (System.currentTimeMillis() - this.opened < 5000L) {
            this.empty(g, os, "Looking around…", "", null, null);
         } else {
            this.empty(g, os, "No phones found nearby", "They need OSS Phone, with Air open.", null, null);
         }
      }

      this.me(g, os, mode);
      this.moves(g, os, air);
      if (this.picking != null) {
         this.picker(g, os, air);
      } else if (this.person != null) {
         this.sheet(g, os, air, seen);
      } else if (this.choosingMode) {
         this.modes(g, os, air, mode);
      }

      this.questions(g, os, air);
   }

   private void rings(Graphics2D g) {
      float beat = System.currentTimeMillis() % 3000L / 3000.0F;
      g.setStroke(new BasicStroke(2.0F));
      for (int i = 0; i < 6; i++) {
         float r = (i + beat) * 150.0F + 30.0F;
         float fade = Math.max(0.0F, 1.0F - r / 900.0F);
         g.setColor(new Color(28, 126, 246, (int)(70.0F * fade * Math.min(1.0F, (r - 30.0F) / 90.0F))));
         g.draw(new Ellipse2D.Float(PhoneOS.W * 0.5F - r, 985.0F - r, r * 2.0F, r * 2.0F));
      }
   }

   private void header(Graphics2D g, PhoneOS os, Air air, Air.Mode mode) {
      g.setColor(Ui.PAGE);
      g.fillRect(0, 0, PhoneOS.W, 176);
      Ui.largeTitle(g, os, "Air", 162.0F, Ui.LABEL);
      Font f = os.fonts.semibold(17.0F);
      String label = switch (mode) {
         case OFF -> "Off";
         case OPEN -> "While Open";
         case EVERYONE -> "Everyone";
      };
      float w = Ui.width(g, f, label) + 56.0F;
      float x = PhoneOS.W - Ui.MARGIN - w;
      g.setColor(Ui.FILL);
      g.fill(Ui.round(x, 126.0F, w, 42.0F, 21.0F));
      g.setColor(mode == Air.Mode.OFF ? Ui.GRAY : (air.online() ? Ui.GREEN : Ui.ORANGE));
      g.fill(new Ellipse2D.Float(x + 16.0F, 142.0F, 11.0F, 11.0F));
      Ui.text(g, f, Ui.LABEL, label, x + 36.0F, 153.0F);
      this.hits.add(x - 6.0F, 116.0F, w + 12.0F, 62.0F, () -> this.choosingMode = true);
      AirItem item = sharing;
      if (item != null) {
         g.setColor(new Color(28, 126, 246, 28));
         g.fill(Ui.round(Ui.INSET, 182.0F, PhoneOS.W - Ui.INSET * 2.0F, 68.0F, 16.0F));
         this.symbol(g, item, Ui.INSET + 38.0F, 216.0F, 46.0F);
         Font tf = os.fonts.thaiBold(19.0F);
         Ui.text(g, tf, Ui.LABEL, Ui.fit(g, tf, item.title, 300.0F), Ui.INSET + 74.0F, 211.0F);
         Ui.text(g, os.fonts.regular(16.0F), Ui.SECONDARY, "Click who should get it", Ui.INSET + 74.0F, 235.0F);
         Ui.right(g, os.fonts.semibold(18.0F), Ui.BLUE, "Cancel", PhoneOS.W - Ui.INSET - 18.0F, 222.0F);
         this.hits.add(PhoneOS.W - 120.0F, 182.0F, 120.0F, 68.0F, () -> sharing = null);
      }
   }

   private void symbol(Graphics2D g, AirItem item, float cx, float cy, float size) {
      BufferedImage t = item.file == null ? null : this.thumb(item.file);
      if (t != null) {
         g.drawImage(t, (int)(cx - size * 0.5F), (int)(cy - size * 0.5F), (int)size, (int)size, null);
      } else {
         this.symbol(g, item.kind, cx, cy, size);
      }
   }

   private void symbol(Graphics2D g, AirItem.Kind kind, float cx, float cy, float size) {
      g.setColor(switch (kind) {
         case PHOTO -> Ui.PINK;
         case NOTE -> Ui.YELLOW;
         case PLACE -> Ui.GREEN;
         case CONTACT -> Ui.GRAY;
      });
      g.fill(Ui.round(cx - size * 0.5F, cy - size * 0.5F, size, size, size * 0.24F));
      glyph(kind).draw(g, cx, cy - (kind == AirItem.Kind.CONTACT ? size * 0.1F : 0.0F), size * (kind == AirItem.Kind.CONTACT ? 0.5F : 0.6F), Color.WHITE);
   }

   private static Icons.Glyph glyph(AirItem.Kind kind) {
      return switch (kind) {
         case PHOTO -> Icons.PHOTO;
         case NOTE -> Icons.COMPOSE;
         case PLACE -> Icons.LOCATION;
         case CONTACT -> Icons.PERSON;
      };
   }

   private BufferedImage thumb(Path p) {
      BufferedImage t = this.thumbs.get(p);
      if (t == null) {
         BufferedImage blank = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
         blank.setRGB(0, 0, 0xE4E4E8);
         this.thumbs.put(p, blank);
         Thread.ofVirtual().start(() -> {
            BufferedImage made = CameraApp.thumbnail(p);
            if (made != null) {
               this.thumbs.put(p, made);
               this.hits.bump();
            }
         });
         return blank;
      }

      return t;
   }

   private void people(Graphics2D g, PhoneOS os, List<Air.Seen> seen) {
      int lines = (seen.size() + 2) / 3;
      this.scroll = Math.max(0.0F, Math.min(this.scroll, lines * PITCH - (BOTTOM - TOP)));
      for (int i = 0; i < seen.size(); i++) {
         Air.Seen s = seen.get(i);
         int inRow = i / 3 == lines - 1 ? seen.size() - i / 3 * 3 : 3;
         float cx = PhoneOS.W * 0.5F + (i % 3 - (inRow - 1) * 0.5F) * 152.0F;
         float y = TOP + i / 3 * PITCH - this.scroll;
         if (y < 120.0F || y > BOTTOM) {
            continue;
         }

         PhoneCallApp.avatar(g, os, s.name(), cx, y + 52.0F, 46.0F);
         if (s.trust() == Air.Trust.ACCOUNT) {
            PhoneCallApp.badge(g, cx + 34.0F, y + 86.0F, 28.0F);
         }

         Font nf = os.fonts.semibold(18.0F);
         Ui.center(g, nf, Ui.LABEL, Ui.fit(g, nf, s.name(), 146.0F), cx, y + 122.0F);
         String sub = s.friend() ? "Friend" : (s.asked() == Air.Asked.WAITING ? "Asked…" : (s.asked() == Air.Asked.DECLINED ? "Declined" : (s.trust() == Air.Trust.ACCOUNT ? "" : "Not verified")));
         Ui.center(g, os.fonts.regular(15.0F), s.friend() ? Ui.GREEN : (sub.equals("Not verified") ? Ui.ORANGE : Ui.SECONDARY), sub, cx, y + 143.0F);
         this.hits.add(cx - 74.0F, y, 148.0F, 152.0F, () -> this.choose(s));
      }
   }

   private void choose(Air.Seen s) {
      AirItem item = sharing;
      if (item != null) {
         sharing = null;
         air().send(s.air(), item);
      } else {
         this.person = s.air();
         this.kept = null;
      }
   }

   private void empty(Graphics2D g, PhoneOS os, String title, String more, String button, Runnable run) {
      Ui.center(g, os.fonts.semibold(24.0F), Ui.LABEL, title, PhoneOS.W * 0.5F, 470.0F);
      Ui.center(g, os.fonts.regular(18.0F), Ui.SECONDARY, more, PhoneOS.W * 0.5F, 502.0F);
      if (button != null) {
         this.button(g, os, PhoneOS.W * 0.5F - 80.0F, 530.0F, 160.0F, button, Ui.BLUE, Color.WHITE, run);
      }
   }

   private void button(Graphics2D g, PhoneOS os, float x, float y, float w, String label, Color fill, Color text, Runnable run) {
      g.setColor(fill);
      g.fill(Ui.round(x, y, w, 50.0F, 14.0F));
      Ui.center(g, os.fonts.semibold(20.0F), text, label, x + w * 0.5F, y + 33.0F);
      this.hits.add(x, y, w, 50.0F, run);
   }

   private void me(Graphics2D g, PhoneOS os, Air.Mode mode) {
      String name = Device.get().world().player();
      PhoneCallApp.avatar(g, os, name, PhoneOS.W * 0.5F, 972.0F, 26.0F);
      Ui.center(g, os.fonts.regular(15.0F), Ui.SECONDARY, mode == Air.Mode.OFF ? "Hidden" : Lang.f("You are seen as {}", name), PhoneOS.W * 0.5F, 1022.0F);
   }

   /** The last thing sent or received, above the bottom. */
   private void moves(Graphics2D g, PhoneOS os, Air air) {
      Air.Move m = air.moves().stream().filter(o -> o.out || o.stage != Air.Stage.OFFERED && o.stage != Air.Stage.DECLINED).findFirst().orElse(null);
      if (m == null) {
         return;
      }

      float y = 850.0F;
      g.setColor(Ui.SHEET);
      g.fill(Ui.round(Ui.INSET, y, PhoneOS.W - Ui.INSET * 2.0F, 78.0F, 18.0F));
      this.symbol(g, m.kind, Ui.INSET + 40.0F, y + 39.0F, 44.0F);
      Font tf = os.fonts.semibold(18.0F);
      String what = m.kind.words.substring(2);
      Ui.text(g, tf, Ui.LABEL, Ui.fit(g, tf, Character.toUpperCase(what.charAt(0)) + what.substring(1) + (m.out ? " to " : " from ") + m.name, 280.0F), Ui.INSET + 74.0F, y + 34.0F);
      String state = switch (m.stage) {
         case OFFERED -> "Waiting for them to accept";
         case MOVING -> m.part <= 0.0F ? "Connecting…" : (m.out ? "Sending " : "Receiving ") + Math.round(m.part * 100.0F) + "%";
         case DONE -> m.out ? "Sent" : Lang.f("Saved in {}", Lang.t(appName(m.kind)));
         case DECLINED -> "Declined";
         case FAILED -> m.why;
      };
      Font sf = os.fonts.regular(16.0F);
      Ui.text(g, sf, m.stage == Air.Stage.FAILED ? Ui.RED : (m.stage == Air.Stage.DONE ? Ui.GREEN : Ui.SECONDARY), Ui.fit(g, sf, state, 290.0F), Ui.INSET + 74.0F, y + 58.0F);
      boolean busy = m.stage == Air.Stage.OFFERED || m.stage == Air.Stage.MOVING;
      if (busy || m.stage == Air.Stage.DONE && !m.out) {
         Ui.right(g, os.fonts.semibold(18.0F), Ui.BLUE, busy ? "Stop" : "Open", PhoneOS.W - Ui.INSET - 18.0F, y + 46.0F);
         this.hits.add(PhoneOS.W - 120.0F, y, 120.0F, 78.0F, busy ? () -> air.refuse(m) : () -> os.openApp(appId(m.kind)));
      }
   }

   private static String appId(AirItem.Kind kind) {
      return switch (kind) {
         case PHOTO -> "photos";
         case NOTE -> "notes";
         case PLACE -> "maps";
         case CONTACT -> "contacts";
      };
   }

   private static String appName(AirItem.Kind kind) {
      return switch (kind) {
         case PHOTO -> "Photos";
         case NOTE -> "Notes";
         case PLACE -> "Maps";
         case CONTACT -> "Contacts";
      };
   }

   // ------------------------------------------------------------ sheets

   private void panel(Graphics2D g, float top, Runnable outside) {
      g.setColor(new Color(0, 0, 0, 90));
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      g.setColor(Ui.SHEET);
      g.fill(Ui.round(0.0F, top, PhoneOS.W, PhoneOS.H - top + 40.0F, 26.0F));
      g.setColor(Ui.HANDLE);
      g.fill(Ui.round(PhoneOS.W * 0.5F - 24.0F, top + 9.0F, 48.0F, 6.0F, 3.0F));
      this.hits.add(0.0F, 0.0F, PhoneOS.W, top, outside);
      this.hits.add(0.0F, top, PhoneOS.W, PhoneOS.HOME_BAR_ZONE - top, () -> {
      });
   }

   private void modes(Graphics2D g, PhoneOS os, Air air, Air.Mode now) {
      float top = 660.0F;
      this.panel(g, top, () -> this.choosingMode = false);
      Ui.text(g, os.fonts.bold(26.0F), Ui.LABEL, "Who can find me", Ui.MARGIN, top + 56.0F);
      String[][] all = {{"Off", "Nobody. Air rests."}, {"While Open", "Everyone nearby while Air is open; friends any time."}, {"Everyone", "Anyone within " + Air.RANGE + " blocks who has this phone."}};
      for (Air.Mode m : Air.Mode.values()) {
         float y = top + 80.0F + m.ordinal() * 84.0F;
         g.setColor(Ui.RAISED);
         g.fill(Ui.round(Ui.INSET, y, PhoneOS.W - Ui.INSET * 2.0F, 74.0F, 14.0F));
         Ui.text(g, os.fonts.semibold(20.0F), Ui.LABEL, all[m.ordinal()][0], Ui.INSET + 18.0F, y + 32.0F);
         Ui.text(g, os.fonts.regular(15.0F), Ui.SECONDARY, all[m.ordinal()][1], Ui.INSET + 18.0F, y + 56.0F);
         if (m == now) {
            g.setColor(Ui.BLUE);
            g.fill(new Ellipse2D.Float(PhoneOS.W - Ui.INSET - 42.0F, y + 25.0F, 24.0F, 24.0F));
         }

         this.hits.add(Ui.INSET, y, PhoneOS.W - Ui.INSET * 2.0F, 74.0F, () -> {
            air.setMode(m);
            this.choosingMode = false;
         });
      }
   }

   private void sheet(Graphics2D g, PhoneOS os, Air air, List<Air.Seen> seen) {
      Air.Seen s = seen.stream().filter(o -> o.air().equals(this.person)).findFirst().orElse(null);
      if (s != null) {
         this.kept = new Seenish(s, System.currentTimeMillis());
      } else if (this.kept != null && this.kept.seen.air().equals(this.person) && System.currentTimeMillis() - this.kept.at < 15_000L) {
         s = this.kept.seen;
      } else {
         this.person = null;
         return;
      }

      Air.Seen who = s;
      float top = 480.0F;
      this.panel(g, top, () -> this.person = null);
      PhoneCallApp.avatar(g, os, s.name(), Ui.MARGIN + 38.0F, top + 72.0F, 38.0F);
      Font nf = os.fonts.semibold(28.0F);
      Ui.text(g, nf, Ui.LABEL, Ui.fit(g, nf, s.name(), 330.0F), Ui.MARGIN + 92.0F, top + 66.0F);
      this.trust(g, os, s.trust(), Ui.MARGIN + 92.0F, top + 94.0F);
      float y = top + 128.0F;
      Font f = os.fonts.regular(16.0F);
      if (s.otherPhone()) {
         Ui.text(g, f, Ui.RED, "Not the phone this contact used before.", Ui.MARGIN, y + 12.0F);
      } else if (!s.friend()) {
         Ui.text(g, f, Ui.SECONDARY, "This code shows on both phones:", Ui.MARGIN, y + 12.0F);
      }

      if (!s.friend()) {
         Ui.right(g, os.fonts.semibold(22.0F), Ui.LABEL, s.code(), PhoneOS.W - Ui.MARGIN, y + 14.0F);
      }

      y += 32.0F;
      float w = PhoneOS.W - Ui.MARGIN * 2.0F;
      if (s.friend()) {
         UUID id = s.id();
         this.button(g, os, Ui.MARGIN, y, w * 0.5F - 6.0F, "Message", Ui.SOFT_BLUE, Ui.BLUE, () -> {
            MessagesApp.openThread(id);
            os.openApp("messages");
         });
         this.button(g, os, Ui.MARGIN + w * 0.5F + 6.0F, y, w * 0.5F - 6.0F, "Call", Ui.SOFT_BLUE, Ui.BLUE, () -> Comms.get().call(id));
      } else if (s.asked() == Air.Asked.WAITING) {
         this.button(g, os, Ui.MARGIN, y, w, "Asked — waiting for them", Ui.BUTTON, Ui.GRAY, () -> {
         });
      } else {
         this.button(g, os, Ui.MARGIN, y, w, s.asked() == Air.Asked.DECLINED ? "Declined — Ask Again" : "Add Friend", Ui.BLUE, Color.WHITE, () -> air.addFriend(who.air()));
      }

      y += 84.0F;
      Ui.caption(g, os, "Share", y, false);
      y += 14.0F;
      for (AirItem.Kind k : AirItem.Kind.values()) {
         float x = Ui.MARGIN + k.ordinal() * (w + 12.0F) / 4.0F;
         float bw = (w + 12.0F) / 4.0F - 12.0F;
         g.setColor(Ui.RAISED);
         g.fill(Ui.round(x, y, bw, 112.0F, 16.0F));
         this.symbol(g, k, x + bw * 0.5F, y + 44.0F, 48.0F);
         Ui.center(g, os.fonts.regular(16.0F), Ui.LABEL, k.name().charAt(0) + k.name().substring(1).toLowerCase(Locale.ROOT), x + bw * 0.5F, y + 96.0F);
         this.hits.add(x, y, bw, 112.0F, () -> this.pick(k));
      }

      Ui.text(g, os.fonts.regular(15.0F), Ui.SECONDARY, "Goes straight to their computer, once they accept.", Ui.MARGIN + 2.0F, y + 142.0F);
   }

   private void trust(Graphics2D g, PhoneOS os, Air.Trust t, float x, float y) {
      Font f = os.fonts.regular(17.0F);
      if (t == Air.Trust.ACCOUNT) {
         PhoneCallApp.badge(g, x + 9.0F, y - 6.0F, 20.0F);
         Ui.text(g, f, Ui.SECONDARY, "Verified Minecraft account", x + 26.0F, y);
      } else {
         Ui.text(g, f, Ui.ORANGE, t == Air.Trust.OFFLINE ? "Offline account · name not protected" : "Not verified · could be someone else", x, y);
      }
   }

   // ------------------------------------------------------------ choosing what to share

   private void pick(AirItem.Kind kind) {
      this.picking = kind;
      this.rowScroll = 0.0F;
      List<Row> out = new ArrayList<>();
      switch (kind) {
         case PHOTO -> {
            // First a tile that picks from the computer.
            out.add(new Row("", "", null, null));
            PhotoRoll.all().stream().limit(60).forEach(f -> out.add(new Row("", "", f, AirItem.photo(f))));
         }
         case NOTE -> NotesApp.texts().forEach(t -> {
            String[] lines = t.strip().split("\n", 2);
            out.add(new Row(lines[0], lines.length > 1 ? lines[1].strip().replace('\n', ' ') : "", null, AirItem.note(t)));
         });
         case PLACE -> {
            Device.World w = Device.get().world();
            out.add(new Row("Where I am now", w.biome() + "  ·  X " + w.x() + "  Z " + w.z(), null, AirItem.place(new Places.Place(w.player() + " · " + w.biome(), w.x(), w.y(), w.z(), w.dimension(), null))));
            Places.all().forEach(p -> out.add(new Row(p.name, p.dimension + "  ·  X " + p.x + "  Z " + p.z, null, AirItem.place(p))));
         }
         case CONTACT -> {
            CommsStore store = air().store();
            store.contacts().stream().filter(c -> c.newKey == null).forEach(c -> out.add(new Row(c.name, PhoneCallApp.Trust.of(store, c).label, null, AirItem.contact(c))));
         }
      }

      this.rows = out;
   }

   private void picker(Graphics2D g, PhoneOS os, Air air) {
      float top = 150.0F;
      this.panel(g, top, () -> this.picking = null);
      Ui.text(g, os.fonts.bold(26.0F), Ui.LABEL, Lang.f("Share {}", Lang.t(this.picking.words)), Ui.MARGIN, top + 58.0F);
      Ui.right(g, os.fonts.semibold(20.0F), Ui.BLUE, "Cancel", PhoneOS.W - Ui.MARGIN, top + 56.0F);
      this.hits.add(PhoneOS.W - 120.0F, top + 14.0F, 120.0F, 66.0F, () -> this.picking = null);
      float listTop = top + 84.0F;
      float listEnd = PhoneOS.HOME_BAR_ZONE - 10.0F;
      boolean photos = this.picking == AirItem.Kind.PHOTO;
      float cell = (PhoneOS.W - 6.0F) / 3.0F;
      float rowH = 76.0F;
      float all = photos ? (this.rows.size() + 2) / 3 * (cell + 3.0F) : this.rows.size() * rowH;
      this.rowScroll = Math.max(0.0F, Math.min(this.rowScroll, all - (listEnd - listTop)));
      java.awt.Shape clip = g.getClip();
      g.clip(new java.awt.geom.Rectangle2D.Float(0.0F, listTop, PhoneOS.W, listEnd - listTop));
      for (int i = 0; i < this.rows.size(); i++) {
         Row r = this.rows.get(i);
         float h = photos ? cell : rowH;
         float x = photos ? i % 3 * (cell + 3.0F) : 0.0F;
         float y = listTop - this.rowScroll + (photos ? i / 3 * (cell + 3.0F) : i * rowH);
         if (y > listEnd || y + h < listTop) {
            continue;
         }

         if (photos && r.photo == null) {
            fromComputer(g, os, x, y, cell);
         } else if (photos) {
            g.drawImage(this.thumb(r.photo), (int)x, (int)y, (int)Math.ceil(cell), (int)Math.ceil(cell), null);
         } else {
            this.symbol(g, this.picking, Ui.MARGIN + 24.0F, y + 38.0F, 42.0F);
            Font tf = os.fonts.thaiBold(20.0F);
            Font sf = os.fonts.thai(16.0F);
            Ui.text(g, tf, Ui.LABEL, Ui.fit(g, tf, r.title, PhoneOS.W - 120.0F), Ui.MARGIN + 60.0F, y + 34.0F);
            Ui.text(g, sf, Ui.SECONDARY, Ui.fit(g, sf, r.sub, PhoneOS.W - 120.0F), Ui.MARGIN + 60.0F, y + 58.0F);
            g.setColor(Ui.SEPARATOR);
            g.fillRect((int)Ui.MARGIN + 60, (int)(y + rowH - 1.0F), PhoneOS.W, 1);
         }

         float hitY = Math.max(y, listTop);
         this.hits.add(x, hitY, photos ? cell : PhoneOS.W, Math.min(y + h, listEnd) - hitY, () -> {
            if (r.item == null) {
               String to = this.person;
               PhotoRoll.bring(added -> added.forEach(f -> air.send(to, AirItem.photo(f))));
               this.picking = null;
               return;
            }

            air.send(this.person, r.item);
            this.picking = null;
            this.person = null;
         });
      }

      g.setClip(clip);
      if (this.rows.isEmpty()) {
         Ui.center(g, os.fonts.semibold(22.0F), Ui.LABEL, "Nothing here yet", PhoneOS.W * 0.5F, 520.0F);
      }
   }

   /** The tile that opens the computer's file picker. */
   static void fromComputer(Graphics2D g, PhoneOS os, float x, float y, float cell) {
      g.setColor(Ui.GROUPED_BG);
      g.fillRect((int)x, (int)y, (int)Math.ceil(cell), (int)Math.ceil(cell));
      Icons.PLUS.draw(g, x + cell * 0.5F, y + cell * 0.4F, 40.0F, Ui.BLUE);
      Ui.center(g, os.fonts.semibold(16.0F), Ui.BLUE, "From computer", x + cell * 0.5F, y + cell * 0.76F);
   }

   // ------------------------------------------------------------ what others ask

   private void questions(Graphics2D g, PhoneOS os, Air air) {
      Air.Ask ask = air.asks().stream().findFirst().orElse(null);
      if (ask != null) {
         String warn = air.store().nameTaken(ask.id(), ask.name()) ? "You already have another contact with this name." : null;
         float y = this.question(g, os, ask.name(), "wants to add you as a friend", 356.0F);
         this.trustCenter(g, os, ask.trust(), y);
         Ui.center(g, os.fonts.semibold(26.0F), Ui.LABEL, ask.code(), PhoneOS.W * 0.5F, y + 46.0F);
         Ui.center(g, os.fonts.regular(15.0F), warn == null ? Ui.SECONDARY : Ui.RED, warn == null ? "The same code shows on their phone." : warn, PhoneOS.W * 0.5F, y + 70.0F);
         this.answers(g, os, 356.0F, "Accept", () -> air.answer(ask, true), () -> air.answer(ask, false));
         return;
      }

      // The oldest first; new ones wait their turn.
      Air.Move m = air.moves().stream().filter(o -> !o.out && o.stage == Air.Stage.OFFERED).reduce((newer, older) -> older).orElse(null);
      if (m != null) {
         float y = this.question(g, os, m.name, Lang.f("would like to share {}", Lang.t(m.kind.words)), 330.0F);
         // What a stranger wrote stays unread until it is accepted.
         Font f = os.fonts.thaiBold(18.0F);
         String size = m.size < 1024 ? m.size + " bytes" : (m.size < 1 << 20 ? m.size / 1024 + " KB" : String.format(Locale.ENGLISH, "%.1f MB", m.size / 1048576.0));
         Ui.center(g, f, Ui.LABEL, Ui.fit(g, f, m.friend && m.kind != AirItem.Kind.PHOTO ? m.title : size, 360.0F), PhoneOS.W * 0.5F, y + 14.0F);
         Ui.center(g, os.fonts.regular(15.0F), m.friend ? Ui.SECONDARY : Ui.ORANGE, m.friend ? "Your friend" : "Not one of your friends", PhoneOS.W * 0.5F, y + 40.0F);
         this.answers(g, os, 330.0F, "Accept", () -> air.take(m), () -> air.refuse(m));
      }
   }

   private float question(Graphics2D g, PhoneOS os, String name, String text, float h) {
      g.setColor(new Color(0, 0, 0, 110));
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      this.hits.add(0.0F, 0.0F, PhoneOS.W, PhoneOS.HOME_BAR_ZONE, () -> {
      });
      float y = 340.0F;
      g.setColor(Ui.SHEET);
      g.fill(Ui.round(46.0F, y, PhoneOS.W - 92.0F, h, 28.0F));
      PhoneCallApp.avatar(g, os, name, PhoneOS.W * 0.5F, y + 62.0F, 38.0F);
      Font nf = os.fonts.semibold(25.0F);
      Ui.center(g, nf, Ui.LABEL, Ui.fit(g, nf, name, 360.0F), PhoneOS.W * 0.5F, y + 134.0F);
      Ui.center(g, os.fonts.regular(18.0F), Ui.LABEL, text, PhoneOS.W * 0.5F, y + 162.0F);
      return y + 192.0F;
   }

   private void trustCenter(Graphics2D g, PhoneOS os, Air.Trust t, float y) {
      Font f = os.fonts.regular(17.0F);
      float w = t == Air.Trust.ACCOUNT ? Ui.width(g, f, "Verified Minecraft account") + 26.0F : Ui.width(g, f, t == Air.Trust.OFFLINE ? "Offline account · name not protected" : "Not verified · could be someone else");
      this.trust(g, os, t, (PhoneOS.W - w) * 0.5F, y + 4.0F);
   }

   private void answers(Graphics2D g, PhoneOS os, float h, String yes, Runnable accept, Runnable decline) {
      float y = 340.0F + h - 68.0F;
      float w = (PhoneOS.W - 92.0F - 48.0F) * 0.5F;
      this.button(g, os, 64.0F, y, w, "Decline", Ui.BUTTON, Ui.LABEL, decline);
      this.button(g, os, 76.0F + w, y, w, yes, Ui.BLUE, Color.WHITE, accept);
   }

   // ------------------------------------------------------------ input

   @Override
   public boolean press(float x, float y, PhoneOS os) {
      this.hits.press(x, y);
      return false;
   }

   @Override
   public void scroll(float x, float y, double amount, PhoneOS os) {
      if (this.picking != null) {
         this.rowScroll -= (float)amount * 90.0F;
      } else {
         this.scroll -= (float)amount * 90.0F;
      }

      this.hits.bump();
   }

   @Override
   public boolean back(PhoneOS os) {
      this.hits.bump();
      if (this.picking != null) {
         this.picking = null;
      } else if (this.person != null) {
         this.person = null;
      } else if (this.choosingMode) {
         this.choosingMode = false;
      } else if (sharing != null) {
         sharing = null;
      } else {
         return false;
      }

      return true;
   }

   @Override
   public int stateHash() {
      // The rings move.
      return this.hits.revision() * 31 + Comms.get().revision() * 17 + (int)(System.currentTimeMillis() / 50L);
   }
}
