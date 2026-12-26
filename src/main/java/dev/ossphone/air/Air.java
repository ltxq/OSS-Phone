package dev.ossphone.air;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.ossphone.comms.AccountProof;
import dev.ossphone.comms.Comms;
import dev.ossphone.comms.CommsStore;
import dev.ossphone.comms.Identity;
import dev.ossphone.comms.LocalHttp;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Finds players close by who have OSS Phone too, to add them as friends and share things. All of it runs on the players'
 * own computers: the Minecraft server is not asked for anything and needs nothing installed.
 *
 * <p>Who is near is what this game itself sees (players within 100 blocks, same world). Each phone has a name on the
 * call network made from the world and the player's id on this server, so only somebody who is on the same server and
 * sees the player can greet them, and a greeting counts only if its sender is near by our own eyes too. Greetings are
 * small signed notes that carry no network address; the two computers connect directly only for a file, after both
 * players agreed to it.
 */
public final class Air {
   public static final int RANGE = 100;
   private static final String PREFIX = "ossair-";
   private static final long GREET_MS = 15_000L;
   private static final long SEEN_MS = 40_000L;
   private static final long GONE_MS = 6_000L;
   private static final long OFFER_MS = 120_000L;
   private static final int GREETINGS_AT_ONCE = 5;
   /** Between two words to the same player about the phone in the hand. */
   private static final long HOLD_GAP_MS = 1_000L;
   /** Pictures of one's own on a case: asked for, and given to one player, at most this often. */
   private static final long WANT_GAP_MS = 12_000L;
   private static final long GIVE_GAP_MS = 1_500L;
   /**
    * Who has no phone is not told about ours for this long. At first much shorter: two who meet or join at the same time are
    * not both on the network at once, and would not see each other's phone for half a minute.
    */
   private static final long NOBODY_MS = 30_000L;
   private static final long NOBODY_FIRST_MS = 2_000L;
   private static final int MAX_OFFERS = 5;

   /** Who may see this phone. */
   public enum Mode { OFF, OPEN, EVERYONE }

   /** Who sees the phone in this player's hand. */
   public enum Shown { FRIENDS, EVERYONE, NOBODY }

   /** A phone in a player's hand, as others see it: which hand, how it is turned and its colours. Not what is on it. */
   public record Held(boolean left, boolean sideways, int frame, int back, String look) {
      public Held(boolean left, boolean sideways, int frame, int back) {
         this(left, sideways, frame, back, "");
      }

   }

   private record HeldNow(Held phone, long count, long at) {
   }

   /** A player as the server shows them. */
   public record Near(UUID id, String name) {
   }

   /** What is around the player; {@code room} tells worlds apart. */
   public record Scene(String room, UUID me, boolean phoneOut, Held phone, List<Near> near) {
      public Scene(String room, UUID me, boolean phoneOut, List<Near> near) {
         this(room, me, phoneOut, null, near);
      }
   }

   public enum Trust {
      /** Mojang's certificate matches the player standing there. */
      ACCOUNT,
      /** A name without an account behind it, the same as the server shows. */
      OFFLINE,
      UNPROVEN
   }

   public enum Asked { NO, WAITING, DECLINED }

   public enum Stage { OFFERED, MOVING, DONE, DECLINED, FAILED }

   /** For the screen. {@code otherPhone}: a contact of that name exists, but with a different phone. */
   public record Seen(String air, UUID id, String name, Trust trust, boolean friend, boolean otherPhone, Asked asked, String code) {
   }

   public record Ask(String air, UUID id, String name, String key, Trust trust, String nonce, long at, String code) {
   }

   public static final class Move {
      final String id;
      final String air;
      final String key;
      public final boolean out;
      public final AirItem.Kind kind;
      public final String title;
      public final String name;
      public final boolean friend;
      public final int size;
      final String sha;
      final long at = System.currentTimeMillis();
      byte[] data;
      String url;
      String slot;
      String secret;
      public volatile Stage stage = Stage.OFFERED;
      public volatile float part;
      public volatile String why = "";

      Move(String id, String air, String key, boolean out, AirItem.Kind kind, String title, String name, boolean friend, int size, String sha) {
         this.id = id;
         this.air = air;
         this.key = key;
         this.out = out;
         this.kind = kind;
         this.title = title;
         this.name = name;
         this.friend = friend;
         this.size = size;
         this.sha = sha;
      }
   }

   /** What Air needs from the rest of the phone. */
   public interface Host {
      void page(String function, Object... args);

      LocalHttp files();

      Identity identity();

      UUID account();

      /** Proof of our own account, or null. */
      JsonObject proof();

      AccountProof accounts();

      void accountName(UUID id, Consumer<String> done);

      CommsStore store();

      Mode mode();

      void saveMode(Mode mode);

      Shown shown();

      void notify(String title, String body);

      /** Puts something received where it belongs; false if it is not what it says it is. */
      boolean keep(AirItem.Kind kind, byte[] data, String from);

      void changed();
   }

   private static final class Person {
      final String air;
      Near near;
      long nearAt;
      long greetedAt;
      String greeting;
      long seenAt;
      UUID id;
      String key;
      Trust trust;
      String asking;
      String askingKey;
      Asked asked = Asked.NO;
      long minute;
      int notes;
      /** What they were last told about our hand; null: nothing, or that it is empty. */
      Held told;
      /** The picture last asked for, and when; and when they last got one of ours. */
      String wanted = "";
      long wantedAt;
      long gaveAt;
      long toldAt;
      long nobodyAt;
      int nobodies;

      Person(String air) {
         this.air = air;
      }

      /** Not there a moment ago: not asked again yet. */
      boolean silent(long now) {
         return this.nobodies > 0 && now - this.nobodyAt <= Math.min(NOBODY_MS, NOBODY_FIRST_MS << Math.min(4, this.nobodies - 1));
      }
   }

   private final Host host;
   /** Phones in the hands of players near, by their id on this server. Read for every picture, so without the lock. */
   private final Map<UUID, HeldNow> held = new ConcurrentHashMap<>();
   private final Map<String, Person> people = new LinkedHashMap<>();
   private final List<Ask> asks = new ArrayList<>();
   private final List<Move> moves = new ArrayList<>();
   private String room;
   private String myAir;
   private boolean ready;
   private boolean online;
   private boolean open;
   private boolean phoneOut;

   public Air(Host host) {
      this.host = host;
   }

   /** On a thread of its own: the phone may be drawing right now and waiting for us. */
   private void tell(String title, String text) {
      Thread.ofVirtual().start(() -> this.host.notify(title, text));
   }

   private static String sha256(byte[] data) {
      try {
         return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
      } catch (java.security.NoSuchAlgorithmException e) {
         throw new IllegalStateException(e);
      }
   }

   static String airId(String room, UUID player) {
      return PREFIX + sha256(("ossphone-air|" + room + "|" + player).getBytes(StandardCharsets.UTF_8)).substring(0, 32);
   }

   // ------------------------------------------------------------ around the player

   /** The peer page has (re)started and knows nothing. */
   public synchronized void pageReady() {
      this.ready = true;
      this.online = false;
      this.myAir = null;
   }

   /** A few times a second, from the game's thread; null when there is no world, or this player can't be seen. */
   public synchronized void tick(Scene scene) {
      if (!this.ready) {
         return;
      }

      long now = System.currentTimeMillis();
      this.expire(now);
      if (scene == null || this.host.mode() == Mode.OFF) {
         this.stop();
         return;
      }

      this.phoneOut = scene.phoneOut();
      if (!scene.room().equals(this.room)) {
         this.stop();
         this.room = scene.room();
      }

      boolean before = !this.people.isEmpty();
      for (Near n : scene.near()) {
         String air = airId(this.room, n.id());
         Person p = this.people.computeIfAbsent(air, Person::new);
         p.near = n;
         p.nearAt = now;
      }

      if (this.people.values().removeIf(p -> now - p.nearAt > GONE_MS)) {
         this.held.keySet().removeIf(id -> this.people.values().stream().noneMatch(p -> p.near.id().equals(id)));
         this.host.changed();
      }

      // Nobody around: no reason to be on the network yet.
      if (this.myAir == null && (before || !this.people.isEmpty())) {
         this.myAir = airId(this.room, scene.me());
         this.host.page("pp.airStart", this.myAir);
      }

      if (this.online && this.showing()) {
         int greeted = 0;
         for (Person p : this.people.values()) {
            if (now - p.greetedAt > GREET_MS && greeted++ < GREETINGS_AT_ONCE) {
               this.greet(p, now);
            }
         }
      }

      if (this.online && scene.phoneOut() && this.host.shown() == Shown.FRIENDS) {
         this.greetFriends(now);
      }

      if (this.online) {
         this.showHand(scene.phoneOut() ? scene.phone() : null, now);
      }
   }

   // ------------------------------------------------------------ the phone in the hand

   /** Tells those who may see it what is in our hand: when it changes, and again now and then while the phone is out. */
   private void showHand(Held phone, long now) {
      Shown to = this.host.shown();
      int told = 0;
      for (Person p : this.people.values()) {
         Held theirs = to == Shown.EVERYONE || to == Shown.FRIENDS && this.known(p) ? phone : null;
         boolean news = !java.util.Objects.equals(theirs, p.told);
         if ((news ? now - p.toldAt > HOLD_GAP_MS : theirs != null && now - p.toldAt > GREET_MS) && !p.silent(now)) {
            JsonObject o = body("hold");
            o.addProperty("n", now);
            if (theirs != null) {
               o.addProperty("left", theirs.left());
               o.addProperty("side", theirs.sideways());
               o.addProperty("frame", theirs.frame());
               o.addProperty("back", theirs.back());
               if (!theirs.look().isEmpty()) {
                  o.addProperty("look", theirs.look());
               }
            }

            o.addProperty("out", theirs != null);
            p.told = theirs;
            p.toldAt = now;
            this.say(p.air, o);
            if (++told >= GREETINGS_AT_ONCE) {
               return;
            }
         }
      }
   }

   /**
    * On a server that does not check accounts its ids say nothing about who is a friend, and two who only show their phone to
    * friends would wait for each other's first word for ever. So whoever goes by a friend's name is greeted: the answer has to
    * be signed with the key we know before they are told anything about the phone.
    */
   private void greetFriends(long now) {
      int greeted = 0;
      for (Person p : this.people.values()) {
         if (p.key == null && p.near.id().version() != 4 && now - p.greetedAt > (p.nobodies > 0 ? NOBODY_FIRST_MS : GREET_MS) && !p.silent(now)
            && greeted < GREETINGS_AT_ONCE && this.host.store().contacts().stream().anyMatch(c -> c.key != null && c.name != null && c.name.equalsIgnoreCase(p.near.name()))) {
            greeted++;
            this.greet(p, now);
         }
      }
   }

   /** A friend, by what they said or by the player the server shows. */
   private boolean known(Person p) {
      if (this.friend(p)) {
         return true;
      }

      CommsStore.Contact c = this.host.store().contact(p.near.id());
      return c != null && c.key != null;
   }

   private void onHold(Person p, JsonObject b, long now) {
      long count = b.get("n").getAsLong();
      HeldNow before = this.held.get(p.near.id());
      // Notes may overtake each other on the way.
      if (before != null && count <= before.count()) {
         return;
      }

      Held phone = b.get("out").getAsBoolean()
         ? new Held(b.get("left").getAsBoolean(), b.get("side").getAsBoolean(), b.get("frame").getAsInt() | 0xFF000000, b.get("back").getAsInt() | 0xFF000000, this.look(p, text(b, "look"), now)) : null;
      this.held.put(p.near.id(), new HeldNow(phone, count, now));
   }

   /** Their case, if it is one at all. Asks for the pictures of their own on it, one at a time and only from friends. */
   private String look(Person p, String text, long now) {
      dev.ossphone.cases.Look look = text.isEmpty() ? null : dev.ossphone.cases.Look.read(text);
      if (look == null) {
         return "";
      }

      if (this.known(p) && now - p.wantedAt > WANT_GAP_MS) {
         for (String id : look.pictures()) {
            if (!dev.ossphone.cases.MyPictures.has(id)) {
               this.want(p, id, now);
               break;
            }
         }
      }

      return text;
   }

   private void want(Person p, String id, long now) {
      p.wantedAt = now;
      p.wanted = id;
      JsonObject o = body("want");
      o.addProperty("pic", id);
      this.say(p.air, o);
   }

   /** Only what is on the phone right now, and only to those who may see it. */
   private void onWant(Person p, String id, long now) {
      Held told = p.told;
      if (told == null || now - p.gaveAt < GIVE_GAP_MS) {
         return;
      }

      dev.ossphone.cases.Look look = dev.ossphone.cases.Look.read(told.look());
      byte[] data = look != null && look.pictures().contains(id) ? dev.ossphone.cases.MyPictures.bytes(id) : null;
      if (data != null) {
         p.gaveAt = now;
         JsonObject o = body("pic");
         o.addProperty("pic", id);
         o.addProperty("data", java.util.Base64.getEncoder().encodeToString(data));
         this.say(p.air, o);
      }
   }

   private void onPicture(Person p, String id, String data, long now) {
      if (!id.isEmpty() && id.equals(p.wanted) && this.known(p) && data.length() <= dev.ossphone.cases.MyPictures.MOST_BYTES * 4 / 3 + 8) {
         p.wanted = "";
         try {
            dev.ossphone.cases.MyPictures.take(id, java.util.Base64.getDecoder().decode(data));
         } catch (IllegalArgumentException e) {
            return;
         }

         // The next one at once.
         HeldNow h = this.held.get(p.near.id());
         if (h != null && h.phone() != null) {
            p.wantedAt = 0L;
            this.look(p, h.phone().look(), now);
         }
      }
   }

   /** The phone in that player's hand (their id on this server), or null. Any thread. */
   public Held heldBy(UUID player) {
      HeldNow h = this.held.get(player);
      return h != null && System.currentTimeMillis() - h.at() < SEEN_MS ? h.phone() : null;
   }

   private void stop() {
      if (this.myAir != null) {
         this.host.page("pp.airStop");
      }

      this.myAir = null;
      this.online = false;
      this.room = null;
      this.held.clear();
      if (!this.people.isEmpty() || !this.asks.isEmpty()) {
         this.people.clear();
         this.asks.clear();
         this.host.changed();
      }
   }

   private void expire(long now) {
      boolean gone = this.asks.removeIf(a -> now - a.at() > OFFER_MS);
      for (Move m : this.moves) {
         if (m.stage == Stage.OFFERED && now - m.at > OFFER_MS) {
            this.finish(m, Stage.FAILED, "No answer");
            gone = true;
         }
      }

      if (gone) {
         this.host.changed();
      }
   }

   private boolean showing() {
      return this.open && this.phoneOut;
   }

   /** The Air app was opened or left. */
   public synchronized void setOpen(boolean open) {
      this.open = open;
      if (open) {
         // Look again right away.
         this.people.values().forEach(p -> p.greetedAt = 0L);
      }
   }

   // ------------------------------------------------------------ notes

   private static String signed(String from, String to, String body) {
      return "ossphone-air|" + from + "|" + to + "|" + body;
   }

   private void say(String air, JsonObject body) {
      if (this.myAir == null) {
         return;
      }

      body.addProperty("id", this.host.account().toString());
      body.addProperty("key", this.host.identity().publicKey());
      String text = body.toString();
      try {
         JsonObject note = new JsonObject();
         note.addProperty("b", text);
         note.addProperty("s", this.host.identity().signText(signed(this.myAir, air, text)));
         this.host.page("pp.airSay", air, note.toString());
      } catch (Exception e) {
         Comms.LOGGER.warn("OSS Phone: could not sign a note", e);
      }
   }

   private static JsonObject body(String kind) {
      JsonObject o = new JsonObject();
      o.addProperty("k", kind);
      return o;
   }

   private JsonObject hello(String kind) {
      JsonObject o = body(kind);
      if (this.host.identity().before() != null) {
         o.add("was", this.host.identity().before());
      }

      JsonObject proof = this.host.proof();
      if (proof != null) {
         o.add("account", proof);
      }

      return o;
   }

   private void greet(Person p, long now) {
      p.greetedAt = now;
      p.greeting = Identity.nonce();
      JsonObject o = this.hello("hi");
      o.addProperty("n", p.greeting);
      this.say(p.air, o);
   }

   /** Everything the page reports about Air. */
   public void onPage(JsonObject o) {
      String s = o.get("s").getAsString();
      switch (s) {
         case "on" -> {
            synchronized (this) {
               this.online = o.get("id").getAsString().equals(this.myAir);
            }

            this.host.changed();
         }
         case "off" -> {
            synchronized (this) {
               this.online = false;
            }

            this.host.changed();
         }
         case "note" -> this.onNote(o.get("from").getAsString(), o.get("note").getAsString());
         case "waiting" -> this.onWaiting(o.get("xid").getAsString());
         case "progress" -> {
            Move m = this.move(o.get("xid").getAsString());
            if (m != null) {
               m.part = o.get("part").getAsFloat();
               this.host.changed();
            }
         }
         case "moved" -> this.onMoved(o.get("xid").getAsString(), o.get("ok").getAsBoolean(), o.get("why").getAsString());
         case "nobody" -> {
            // They don't have the phone, or keep it hidden. The next greeting asks again.
            synchronized (this) {
               Person p = o.has("from") ? this.people.get(o.get("from").getAsString()) : null;
               if (p != null) {
                  p.nobodyAt = System.currentTimeMillis();
                  p.nobodies++;
                  p.told = null;
               }
            }
         }
         default -> {
         }
      }
   }

   private synchronized void onNote(String from, String note) {
      Person p = this.people.get(from);
      long now = System.currentTimeMillis();
      if (p == null || this.myAir == null) {
         // Not somebody we can see within range.
         return;
      }

      if (now - p.minute > 60_000L) {
         p.minute = now;
         p.notes = 0;
      }

      if (++p.notes > 60) {
         return;
      }

      JsonObject b;
      try {
         JsonObject outer = JsonParser.parseString(note).getAsJsonObject();
         String text = outer.get("b").getAsString();
         b = JsonParser.parseString(text).getAsJsonObject();
         if (!Identity.verifyText(b.get("key").getAsString(), outer.get("s").getAsString(), signed(from, this.myAir, text))) {
            return;
         }

         p.nobodies = 0;
         this.handle(p, b, b.get("k").getAsString(), now);
      } catch (RuntimeException e) {
         Comms.LOGGER.debug("OSS Phone: bad note from {}", from, e);
      }
   }

   private static String text(JsonObject b, String name) {
      return b.has(name) && b.get(name).isJsonPrimitive() ? b.get(name).getAsString() : "";
   }

   private void handle(Person p, JsonObject b, String kind, long now) {
      String key = text(b, "key");
      switch (kind) {
         case "hi" -> {
            if (!this.meet(p, b, now) || !this.visibleTo(p)) {
               return;
            }

            JsonObject re = this.hello("re");
            re.addProperty("re", text(b, "n"));
            this.say(p.air, re);
            // They looked first: no need to greet them too.
            p.greetedAt = now;
            p.seenAt = now;
         }
         case "re" -> {
            if (p.greeting != null && p.greeting.equals(text(b, "re")) && this.meet(p, b, now)) {
               p.seenAt = now;
            }
         }
         case "hold" -> {
            if (this.meet(p, b, now)) {
               this.onHold(p, b, now);
            }

            // Nothing on the phone's own screen shows this.
            return;
         }
         case "want", "pic" -> {
            // Who asks may never have shown us anything: their own phone need not be out.
            if (kind.equals("want")) {
               if (this.meet(p, b, now)) {
                  this.onWant(p, text(b, "pic"), now);
               }
            } else if (key.equals(p.key)) {
               this.onPicture(p, text(b, "pic"), text(b, "data"), now);
            }

            return;
         }
         case "ask" -> {
            if (key.equals(p.key) && this.visibleTo(p)) {
               p.seenAt = now;
               this.onAsk(p, text(b, "n"), now);
            }
         }
         case "yes" -> {
            if (p.asking != null && p.asking.equals(text(b, "re")) && key.equals(p.askingKey) && key.equals(p.key)) {
               p.asking = null;
               p.asked = Asked.NO;
               this.host.store().met(p.id, p.near.name(), p.key, p.trust == Trust.ACCOUNT);
               this.tell(p.near.name(), "You are now friends");
            }
         }
         case "no" -> {
            if (p.asking != null && p.asking.equals(text(b, "re")) && key.equals(p.askingKey)) {
               p.asking = null;
               p.asked = Asked.DECLINED;
            }
         }
         case "offer" -> {
            if (key.equals(p.key) && this.visibleTo(p)) {
               this.onOffer(p, b);
            }
         }
         case "take", "nah", "stop" -> {
            Move m = this.move(text(b, "re"));
            if (m == null || !m.key.equals(key) || !m.air.equals(p.air)) {
               return;
            }

            if (kind.equals("take") && m.out && m.stage == Stage.OFFERED) {
               m.stage = Stage.MOVING;
               m.url = this.host.files().offer(m.data);
               this.host.page("pp.airGive", m.id, text(b, "slot"), text(b, "secret"), m.url);
            } else if (kind.equals("nah") && m.out && m.stage == Stage.OFFERED) {
               this.finish(m, Stage.DECLINED, "");
            } else if (kind.equals("stop") && !m.out && (m.stage == Stage.OFFERED || m.stage == Stage.MOVING)) {
               this.finish(m, Stage.FAILED, "Cancelled");
               this.host.page("pp.airCancel", m.id);
            }
         }
         default -> {
         }
      }

      this.host.changed();
   }

   /** Learns who is behind a greeting; false if what they claim does not fit the player standing there. */
   private boolean meet(Person p, JsonObject b, long now) {
      UUID id = UUID.fromString(text(b, "id"));
      String key = text(b, "key");
      if (key.equals(p.key) && id.equals(p.id) && p.trust == Trust.ACCOUNT) {
         return true;
      }

      CommsStore.Contact friend = this.host.store().contact(id);
      if (friend != null && !key.equals(friend.key) && Identity.handedOver(b, friend.key, key)) {
         this.host.store().renewed(id, key);
      }

      UUID shown = p.near.id();
      boolean checkedServer = shown.version() == 4;
      boolean proven = b.has("account") && b.get("account").isJsonObject() && this.host.accounts().check(b.getAsJsonObject("account"), id, key);
      Trust trust = Trust.UNPROVEN;
      if (checkedServer) {
         // The server checked this account: nobody else can be behind that player.
         if (!id.equals(shown)) {
            return false;
         }

         trust = proven ? Trust.ACCOUNT : Trust.UNPROVEN;
      } else if (id.equals(shown)) {
         trust = Trust.OFFLINE;
      } else if (!proven && id.version() == 4) {
         CommsStore.Contact known = this.host.store().contact(id);
         if (known != null && !key.equals(known.key)) {
            // Says it is an account we know, without showing it, and it is not the phone we know either.
            return false;
         }
      }

      if (p.key != null && !p.key.equals(key) && p.trust == Trust.ACCOUNT && trust != Trust.ACCOUNT) {
         // The real owner was here a moment ago.
         return false;
      }

      if (!key.equals(p.key)) {
         p.asking = null;
         p.asked = Asked.NO;
      }

      p.id = id;
      p.key = key;
      p.trust = trust;
      if (proven && !checkedServer) {
         // A real account on a server that does not check: it must be the one that owns the name shown.
         this.host.accountName(id, name -> {
            synchronized (this) {
               if (key.equals(p.key) && id.equals(p.id) && name.equalsIgnoreCase(p.near.name())) {
                  p.trust = Trust.ACCOUNT;
                  this.host.changed();
               }
            }
         });
      }

      return true;
   }

   private boolean friend(Person p) {
      CommsStore.Contact c = p.id == null ? null : this.host.store().contact(p.id);
      return c != null && p.key.equals(c.key);
   }

   private boolean visibleTo(Person p) {
      return (this.host.mode() == Mode.EVERYONE || this.showing() || this.friend(p)) && (p.id == null || !this.host.store().blocked(p.id));
   }

   // ------------------------------------------------------------ friends

   private String code(String theirKey) {
      // The first two groups of the contact's safety code.
      return Identity.safetyCode(this.host.identity().publicKey(), theirKey).substring(0, 9);
   }

   private void onAsk(Person p, String nonce, long now) {
      if (this.friend(p)) {
         // They lost us (a new install on their side keeps our contact here): still the same phone, so say yes again.
         this.answer(p.air, nonce, true);
      } else if (p.asking != null) {
         // Both asked each other: that is a yes.
         this.host.store().met(p.id, p.near.name(), p.key, p.trust == Trust.ACCOUNT);
         p.asking = null;
         p.asked = Asked.NO;
         this.answer(p.air, nonce, true);
         this.tell(p.near.name(), "You are now friends");
      } else {
         boolean again = this.asks.removeIf(a -> a.air().equals(p.air));
         this.asks.add(new Ask(p.air, p.id, p.near.name(), p.key, p.trust, nonce, now, this.code(p.key)));
         if (!again) {
            this.tell(p.near.name(), "Wants to add you as a friend");
         }
      }
   }

   private void answer(String air, String nonce, boolean yes) {
      JsonObject o = body(yes ? "yes" : "no");
      o.addProperty("re", nonce);
      this.say(air, o);
   }

   public synchronized void addFriend(String air) {
      Ask theirs = this.asks.stream().filter(a -> a.air().equals(air)).findFirst().orElse(null);
      if (theirs != null) {
         this.answer(theirs, true);
         return;
      }

      Person p = this.people.get(air);
      if (p != null && p.key != null) {
         p.asking = Identity.nonce();
         p.askingKey = p.key;
         p.asked = Asked.WAITING;
         JsonObject o = body("ask");
         o.addProperty("n", p.asking);
         this.say(air, o);
         this.host.changed();
      }
   }

   public synchronized void answer(Ask ask, boolean yes) {
      if (!this.asks.remove(ask)) {
         return;
      }

      if (yes) {
         this.host.store().met(ask.id(), ask.name(), ask.key(), ask.trust() == Trust.ACCOUNT);
      }

      this.answer(ask.air(), ask.nonce(), yes);
      this.host.changed();
   }

   // ------------------------------------------------------------ sharing

   private synchronized Move move(String id) {
      return this.moves.stream().filter(m -> m.id.equals(id)).findFirst().orElse(null);
   }

   private void add(Move m) {
      this.moves.add(m);
      while (this.moves.size() > 20) {
         Move old = this.moves.stream().filter(o -> o.stage.ordinal() >= Stage.DONE.ordinal()).findFirst().orElse(null);
         if (old == null) {
            break;
         }

         this.moves.remove(old);
      }
   }

   private void finish(Move m, Stage stage, String why) {
      m.stage = stage;
      m.why = why;
      m.data = null;
      this.host.files().forget(m.url);
   }

   public void send(String air, AirItem item) {
      Thread.ofVirtual().start(() -> {
         byte[] data;
         try {
            data = item.bytes();
         } catch (Exception | OutOfMemoryError e) {
            Comms.LOGGER.warn("OSS Phone: could not read what to share", e);
            data = null;
         }

         synchronized (this) {
            Person p = this.people.get(air);
            if (p == null || p.key == null) {
               return;
            }

            boolean fits = data != null && data.length > 0 && data.length <= AirItem.MAX_BYTES;
            Move m = new Move(Identity.nonce(), air, p.key, true, item.kind, item.title, p.near.name(), this.friend(p), fits ? data.length : 0, fits ? sha256(data) : "");
            this.add(m);
            if (!fits) {
               this.finish(m, Stage.FAILED, data == null ? "Could not read it" : "Too large");
            } else {
               m.data = data;
               JsonObject o = body("offer");
               o.addProperty("n", m.id);
               o.addProperty("kind", item.kind.id());
               o.addProperty("title", item.title.length() > 60 ? item.title.substring(0, 60) : item.title);
               o.addProperty("size", m.size);
               o.addProperty("sha", m.sha);
               this.say(air, o);
            }
         }

         this.host.changed();
      });
   }

   private void onOffer(Person p, JsonObject b) {
      AirItem.Kind kind = AirItem.Kind.of(text(b, "kind"));
      int size = b.get("size").getAsInt();
      String id = text(b, "n");
      String title = text(b, "title").replaceAll("\\p{Cntrl}", " ");
      if (kind == null || size <= 0 || size > AirItem.MAX_BYTES || !id.matches("[0-9a-f]{48}") || this.move(id) != null) {
         return;
      }

      if (this.moves.stream().filter(m -> !m.out && m.air.equals(p.air) && m.stage == Stage.OFFERED).count() >= MAX_OFFERS) {
         return;
      }

      this.add(new Move(id, p.air, p.key, false, kind, title.length() > 60 ? title.substring(0, 60) : title, p.near.name(), this.friend(p), size, text(b, "sha")));
      this.tell(p.near.name(), "Would like to share " + kind.words);
   }

   public synchronized void take(Move m) {
      if (m.out || m.stage != Stage.OFFERED) {
         return;
      }

      m.stage = Stage.MOVING;
      m.slot = PREFIX + "x" + Identity.nonce().substring(0, 32);
      m.secret = Identity.nonce();
      m.url = this.host.files().expect(m.size, data -> sha256(data).equals(m.sha) && this.host.keep(m.kind, data, m.name));
      this.host.page("pp.airTake", m.id, m.slot, m.secret, m.size, m.url);
      this.host.changed();
   }

   private synchronized void onWaiting(String xid) {
      Move m = this.move(xid);
      if (m != null && !m.out && m.stage == Stage.MOVING) {
         JsonObject o = body("take");
         o.addProperty("re", m.id);
         o.addProperty("slot", m.slot);
         o.addProperty("secret", m.secret);
         this.say(m.air, o);
      }
   }

   private void onMoved(String xid, boolean ok, String why) {
      Move m;
      synchronized (this) {
         m = this.move(xid);
         if (m == null || m.stage != Stage.MOVING) {
            return;
         }

         this.finish(m, ok ? Stage.DONE : Stage.FAILED, ok ? "" : switch (why) {
            case "ice" -> "Your networks can't connect directly";
            case "refused" -> "It did not arrive intact";
            case "cancelled" -> "Cancelled";
            default -> "The connection was lost";
         });
      }

      if (ok && !m.out) {
         this.tell(m.name, "Shared " + m.kind.words + " with you");
      }

      this.host.changed();
   }

   /** Says no to an offer, or stops one of ours. */
   public synchronized void refuse(Move m) {
      if (m.stage != Stage.OFFERED && m.stage != Stage.MOVING) {
         return;
      }

      boolean moving = m.stage == Stage.MOVING;
      this.finish(m, m.out ? Stage.FAILED : Stage.DECLINED, m.out ? "Cancelled" : "");
      if (moving) {
         this.host.page("pp.airCancel", m.id);
      }

      JsonObject o = body(m.out ? "stop" : "nah");
      o.addProperty("re", m.id);
      this.say(m.air, o);
      this.host.changed();
   }

   // ------------------------------------------------------------ for the screen

   /** Phones near now: friends first, then by name (not by distance: that would be a radar). */
   public synchronized List<Seen> seen() {
      long now = System.currentTimeMillis();
      List<Seen> out = new ArrayList<>();
      for (Person p : this.people.values()) {
         if (p.key != null && now - p.seenAt < SEEN_MS) {
            CommsStore.Contact c = this.host.store().contact(p.id);
            boolean friend = this.friend(p);
            out.add(new Seen(p.air, p.id, p.near.name(), p.trust, friend, !friend && c != null && c.key != null, p.asked, this.code(p.key)));
         }
      }

      out.sort(java.util.Comparator.comparing((Seen s) -> !s.friend()).thenComparing(Seen::name, String.CASE_INSENSITIVE_ORDER));
      return out;
   }

   public synchronized List<Ask> asks() {
      return List.copyOf(this.asks);
   }

   /** Newest first. */
   public synchronized List<Move> moves() {
      return new ArrayList<>(this.moves).reversed();
   }

   public synchronized boolean online() {
      return this.online;
   }

   /** Players in range, with or without the phone. */
   public synchronized int around() {
      return this.people.size();
   }

   /** The contacts, or null before the first world. */
   public CommsStore store() {
      return this.host.store();
   }

   public Mode mode() {
      return this.host.mode();
   }

   public synchronized void setMode(Mode mode) {
      this.host.saveMode(mode);
      this.host.changed();
   }
}
