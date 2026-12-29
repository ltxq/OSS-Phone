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
   /** From how far a screen that is held out is looked at, and how often that is said again. */
   private static final double LOOK_RANGE = 16.0;
   private static final long LOOK_MS = 8_000L;
   private static final long LOOKS_MS = 20_000L;
   private static final int MOST_LOOK = 8;
   /** Notes with pictures of the screen: so many a second, and so many at once. */
   private static final double SHOTS_A_SECOND = 2.0;
   private static final double SHOTS_AT_ONCE = 8.0;

   /** Who may see this phone. */
   public enum Mode { OFF, OPEN, EVERYONE }

   /** Who sees the phone in this player's hand. */
   public enum Shown { FRIENDS, EVERYONE, NOBODY }

   /**
    * A phone in a player's hand, as others see it: which hand, how it is turned, its colours and where on the clothes it was.
    * What is on it only if it is {@code shown}: held out to them on purpose (see {@link Glimpse}).
    */
   public record Held(boolean left, boolean sideways, int frame, int back, String look, String at, boolean shown) {
      public Held(boolean left, boolean sideways, int frame, int back, String look, String at) {
         this(left, sideways, frame, back, look, at, false);
      }

      public Held(boolean left, boolean sideways, int frame, int back, String look) {
         this(left, sideways, frame, back, look, "");
      }

      public Held(boolean left, boolean sideways, int frame, int back) {
         this(left, sideways, frame, back, "");
      }

   }

   /** Headphones on somebody's head ({@code head}: see Wearer), and the phone that belongs to them, wherever it is. */
   public record Worn(Held phone, String head) {
   }

   private record HeldNow(Held phone, Worn worn, long count, long at) {
   }

   /** What a player near was told. */
   private record Told(Held phone, boolean out, String head) {
   }

   /** A player as the server shows them. */
   public record Near(UUID id, String name, double away) {
      public Near(UUID id, String name) {
         this(id, name, 0.0);
      }
   }

   /** What is around the player; {@code room} tells worlds apart, {@code head}: the headphones they wear, or empty. */
   /**
    * @param room the world, as this version of the game knows it
    * @param server the server's addresses, best first; none if others don't come by one. What a world is called has changed
    *    between versions of the game before and may again, these don't: phones look for each other by all of them.
    */
   public record Scene(String room, UUID me, boolean phoneOut, Held phone, List<Near> near, String head, List<String> server) {
      public Scene(String room, UUID me, boolean phoneOut, Held phone, List<Near> near, String head) {
         this(room, me, phoneOut, phone, near, head, List.of());
      }

      public Scene(String room, UUID me, boolean phoneOut, Held phone, List<Near> near) {
         this(room, me, phoneOut, phone, near, "");
      }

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

      /** Whose screens this player looks at, if they hold them out. */
      default Shown looksAt() {
         return Shown.EVERYONE;
      }

      void notify(String title, String body);

      /** Puts something received where it belongs; false if it is not what it says it is. */
      boolean keep(AirItem.Kind kind, byte[] data, String from);

      void changed();
   }

   private static final class Person {
      final String air;
      /** All their names, {@link #air} first; the one they answer to; and how many were tried in vain. */
      List<String> names = List.of();
      int way;
      int tried;
      boolean missed;
      boolean met;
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
      /** What they were last told about our hand and head; null: nothing, or that there is nothing. */
      Told told;
      /** The picture last asked for, and when; and when they last got one of ours. */
      String wanted = "";
      long wantedAt;
      long gaveAt;
      long toldAt;
      long nobodyAt;
      /** Their screen: when we last asked for it, and what came of it so far. */
      long lookAt;
      Glimpse.Coming coming;
      String theirHalf = "";
      javax.crypto.spec.SecretKeySpec seal;
      /** Ours: until when they look at it, and the picture they got last. */
      long looksUntil;
      long sentShot;
      long sentAt;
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
   private final Map<UUID, Glimpse.Seen> screens = new ConcurrentHashMap<>();
   private final Glimpse.Mine mine = new Glimpse.Mine();
   private final Glimpse.Seal seal = new Glimpse.Seal();
   private double shots = SHOTS_AT_ONCE;
   private long shotsAt;
   private final Map<String, Person> people = new LinkedHashMap<>();
   private final List<Ask> asks = new ArrayList<>();
   private final List<Move> moves = new ArrayList<>();
   private String room;
   private String myAir;
   /** This player's names, one for each way to be found: by the server's addresses, and by the world for older versions. */
   private List<String> myNames = List.of();
   private List<String> server;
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
      if (!scene.room().equals(this.room) || !scene.server().equals(this.server)) {
         this.stop();
         this.room = scene.room();
         this.server = scene.server();
      }

      List<String> ways = new ArrayList<>();
      this.server.forEach(s -> ways.add("server " + s));
      ways.add(this.room);

      boolean before = !this.people.isEmpty();
      for (Near n : scene.near()) {
         String air = airId(ways.get(0), n.id());
         Person p = this.people.computeIfAbsent(air, Person::new);
         if (p.names.isEmpty()) {
            p.names = ways.stream().map(w -> airId(w, n.id())).toList();
         }

         p.near = n;
         p.nearAt = now;
      }

      if (this.people.values().removeIf(p -> now - p.nearAt > GONE_MS)) {
         this.held.keySet().removeIf(id -> this.people.values().stream().noneMatch(p -> p.near.id().equals(id)));
         this.screens.keySet().removeIf(id -> !this.held.containsKey(id));
         this.host.changed();
      }

      // Nobody around: no reason to be on the network yet.
      if (this.myAir == null && (before || !this.people.isEmpty())) {
         this.myNames = ways.stream().map(w -> airId(w, scene.me())).toList();
         this.myAir = this.myNames.get(0);
         this.host.page("pp.airStart", this.myNames.toArray());
         // For whoever has to find out why two don't see each other. No address in it.
         Comms.LOGGER.info("OSS Phone Air: looking for players by {} ways ({} by address), first name {}", ways.size(), this.server.size(), this.myAir.substring(0, PREFIX.length() + 6));
      }

      if (this.online && this.showing()) {
         int greeted = 0;
         for (Person p : this.people.values()) {
            if (now - p.greetedAt > GREET_MS && greeted++ < GREETINGS_AT_ONCE) {
               this.greet(p, now);
            }
         }
      }

      if (this.online && (scene.phoneOut() || !scene.head().isEmpty()) && this.host.shown() == Shown.FRIENDS) {
         this.greetFriends(now);
      }

      if (this.online) {
         this.showHand(scene.phone() == null || !scene.phoneOut() && scene.head().isEmpty() ? null : new Told(scene.phone(), scene.phoneOut(), scene.head()), now);
         this.look(now);
         this.showScreen(now);
      }
   }

   // ------------------------------------------------------------ the screen, held out to others

   /** Asks those close by who hold out their phone for what is on it. */
   private void look(long now) {
      Shown at = this.host.looksAt();
      for (Person p : this.people.values()) {
         HeldNow h = this.held.get(p.near.id());
         boolean may = h != null && h.phone() != null && h.phone().shown() && p.near.away() <= LOOK_RANGE && now - h.at() < SEEN_MS
            && (at == Shown.EVERYONE || at == Shown.FRIENDS && this.known(p)) && (p.id == null || !this.host.store().blocked(p.id));
         if (!may) {
            this.screens.remove(p.near.id());
            p.coming = null;
            p.lookAt = 0L;
         } else if (now - p.lookAt > LOOK_MS) {
            p.lookAt = now;
            JsonObject o = body("look");
            o.addProperty("half", this.seal.half());
            this.say(p.air, o);
         }
      }
   }

   private void onLook(Person p, String half, long now) {
      boolean sees = p.told != null && p.told.out() && p.told.phone().shown() && p.near.away() <= LOOK_RANGE + 4.0 && !this.host.store().blocked(p.id);
      if (sees && (p.looksUntil > now || this.people.values().stream().filter(o -> o.looksUntil > now).count() < MOST_LOOK) && this.agree(p, half)) {
         if (p.looksUntil < now) {
            p.sentShot = 0L;
         }

         p.looksUntil = now + LOOKS_MS;
         this.mine.on(true);
      }
   }

   private boolean agree(Person p, String half) {
      if (!half.equals(p.theirHalf) || p.seal == null) {
         p.theirHalf = half;
         p.seal = this.seal.with(half);
         p.sentShot = 0L;
      }

      return p.seal != null;
   }

   /** Gives those who look what they have not seen yet, the one who has waited longest first. */
   private void showScreen(long now) {
      this.shots = Math.min(SHOTS_AT_ONCE, this.shots + (now - this.shotsAt) / 1000.0 * SHOTS_A_SECOND);
      this.shotsAt = now;
      List<Person> look = this.people.values().stream().filter(p -> p.looksUntil > now && p.told != null && p.told.out() && p.told.phone().shown())
         .sorted(java.util.Comparator.comparingLong(p -> p.sentAt)).toList();
      this.mine.on(!look.isEmpty());
      Glimpse.Shot shot = look.isEmpty() ? null : this.mine.shot();
      if (shot == null) {
         return;
      }

      for (Person p : look) {
         if (p.sentShot >= shot.number()) {
            continue;
         }

         if (this.shots < shot.parts()) {
            return;
         }

         this.shots -= shot.parts();
         p.sentShot = shot.number();
         p.sentAt = now;
         try {
            for (int i = 0; i < shot.parts(); i++) {
               JsonObject o = body("scr");
               o.addProperty("n", shot.number());
               o.addProperty("i", i);
               o.addProperty("of", shot.parts());
               o.addProperty("half", this.seal.half());
               o.addProperty("d", Glimpse.close(p.seal, shot.number() + "|" + i + "|" + shot.parts(), shot.part(i)));
               this.say(p.air, o);
            }
         } catch (java.security.GeneralSecurityException e) {
            Comms.LOGGER.warn("OSS Phone: could not seal a picture", e);
         }
      }
   }

   private void onScreen(Person p, JsonObject b) {
      HeldNow h = this.held.get(p.near.id());
      if (p.lookAt == 0L || h == null || h.phone() == null || !this.agree(p, text(b, "half"))) {
         return;
      }

      long number = b.get("n").getAsLong();
      int part = b.get("i").getAsInt();
      int of = b.get("of").getAsInt();
      if (p.coming == null) {
         p.coming = new Glimpse.Coming();
      }

      byte[] all;
      try {
         all = p.coming.take(number, part, of, Glimpse.open(p.seal, number + "|" + part + "|" + of, text(b, "d")));
      } catch (java.security.GeneralSecurityException e) {
         return;
      }

      if (all != null) {
         UUID who = p.near.id();
         Thread.ofVirtual().start(() -> {
            Glimpse.Seen seen = Glimpse.read(number, all);
            synchronized (this) {
               if (seen != null && p.lookAt != 0L) {
                  this.screens.merge(who, seen, (a, c) -> a.number() > c.number() ? a : c);
               }
            }
         });
      }
   }

   /** What that player holds out to us, or null as long as nothing came. Any thread. */
   public Glimpse.Seen screenOf(UUID player) {
      return this.screens.get(player);
   }

   /** This player's screen, for the thread that paints it. */
   public Glimpse.Mine mine() {
      return this.mine;
   }

   // ------------------------------------------------------------ the phone in the hand

   /** Tells those who may see it what is in our hand: when it changes, and again now and then while there is something to see. */
   private void showHand(Told all, long now) {
      Shown to = this.host.shown();
      int told = 0;
      for (Person p : this.people.values()) {
         Told theirs = to == Shown.EVERYONE || to == Shown.FRIENDS && this.known(p) ? all : null;
         boolean news = !java.util.Objects.equals(theirs, p.told);
         // Held out, or no longer: they should see that at once.
         boolean turned = news && theirs != null && p.told != null && theirs.phone().shown() != p.told.phone().shown();
         if ((news ? now - p.toldAt > (turned ? HOLD_GAP_MS / 5L : HOLD_GAP_MS) : theirs != null && now - p.toldAt > GREET_MS) && !p.silent(now)) {
            JsonObject o = body("hold");
            o.addProperty("n", now);
            if (theirs != null) {
               o.addProperty("left", theirs.phone().left());
               o.addProperty("side", theirs.phone().sideways());
               o.addProperty("frame", theirs.phone().frame());
               o.addProperty("back", theirs.phone().back());
               if (theirs.phone().shown()) {
                  o.addProperty("shown", true);
               }

               if (!theirs.phone().look().isEmpty()) {
                  o.addProperty("look", theirs.phone().look());
               }

               if (!theirs.phone().at().isEmpty()) {
                  o.addProperty("at", theirs.phone().at());
               }

               if (!theirs.head().isEmpty()) {
                  o.addProperty("head", theirs.head());
               }
            }

            // Older phones only know what is in the hand.
            o.addProperty("out", theirs != null && theirs.out());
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

      boolean out = b.get("out").getAsBoolean();
      String head = text(b, "head");
      Held phone = out || !head.isEmpty()
         ? new Held(b.get("left").getAsBoolean(), b.get("side").getAsBoolean(), b.get("frame").getAsInt() | 0xFF000000, b.get("back").getAsInt() | 0xFF000000, this.look(p, text(b, "look"), now), where(text(b, "at")), out && b.has("shown") && b.get("shown").getAsBoolean()) : null;
      this.held.put(p.near.id(), new HeldNow(out ? phone : null, head.isEmpty() ? null : new Worn(phone, head), count, now));
   }

   private static String where(String text) {
      dev.ossphone.headphones.HeadLook.Place at = text.isEmpty() ? null : dev.ossphone.headphones.HeadLook.Place.read(text);
      return at == null ? "" : at.told();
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
      Told told = p.told;
      if (told == null || now - p.gaveAt < GIVE_GAP_MS) {
         return;
      }

      dev.ossphone.cases.Look look = dev.ossphone.cases.Look.read(told.phone().look());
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
         Held phone = h == null ? null : h.phone() != null ? h.phone() : h.worn() != null ? h.worn().phone() : null;
         if (phone != null) {
            p.wantedAt = 0L;
            this.look(p, phone.look(), now);
         }
      }
   }

   /** The phone in that player's hand (their id on this server), or null. Any thread. */
   public Held heldBy(UUID player) {
      HeldNow h = this.held.get(player);
      return h != null && System.currentTimeMillis() - h.at() < SEEN_MS ? h.phone() : null;
   }

   /** The headphones on that player's head, or null. Any thread. */
   public Worn wornBy(UUID player) {
      HeldNow h = this.held.get(player);
      return h != null && System.currentTimeMillis() - h.at() < SEEN_MS ? h.worn() : null;
   }

   private void stop() {
      if (this.myAir != null) {
         this.host.page("pp.airStop");
      }

      this.myAir = null;
      this.myNames = List.of();
      this.online = false;
      this.room = null;
      this.held.clear();
      this.screens.clear();
      this.mine.on(false);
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

      Person p = this.people.get(air);
      int way = p != null && p.way < p.names.size() && p.way < this.myNames.size() ? p.way : 0;
      String from = way == 0 ? this.myAir : this.myNames.get(way);
      String to = way == 0 ? air : p.names.get(way);
      body.addProperty("id", this.host.account().toString());
      body.addProperty("key", this.host.identity().publicKey());
      String text = body.toString();
      try {
         JsonObject note = new JsonObject();
         note.addProperty("b", text);
         note.addProperty("s", this.host.identity().signText(signed(from, to, text)));
         this.host.page("pp.airSay", to, note.toString(), way == 0 ? "" : from);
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
               String who = o.has("from") ? o.get("from").getAsString() : "";
               Person p = this.person(who);
               if (p == null || !who.equals(p.names.get(p.way))) {
                  return;
               }

               p.way = (p.way + 1) % p.names.size();
               if (++p.tried < p.names.size()) {
                  // Perhaps by another of their names.
                  p.told = null;
                  p.greetedAt = 0L;
                  p.lookAt = Math.min(p.lookAt, 1L);
               } else {
                  p.tried = 0;
                  if (!p.missed) {
                     p.missed = true;
                     Comms.LOGGER.info("OSS Phone Air: {} can't be found by any of {} ways (no OSS Phone, Air off, or an older version)", p.near.name(), p.names.size());
                  }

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

   private Person person(String name) {
      Person p = this.people.get(name);
      return p != null ? p : this.people.values().stream().filter(o -> o.names.contains(name)).findFirst().orElse(null);
   }

   private synchronized void onNote(String from, String note) {
      Person p = this.person(from);
      int way = p == null ? 0 : p.names.indexOf(from);
      long now = System.currentTimeMillis();
      if (p == null || this.myAir == null || way < 0 || way >= this.myNames.size()) {
         // Not somebody we can see within range.
         return;
      }

      if (now - p.minute > 60_000L) {
         p.minute = now;
         p.notes = 0;
      }

      // Of somebody whose screen we asked for there are more.
      if (++p.notes > (p.lookAt != 0L ? 300 : 60)) {
         return;
      }

      JsonObject b;
      try {
         JsonObject outer = JsonParser.parseString(note).getAsJsonObject();
         String text = outer.get("b").getAsString();
         b = JsonParser.parseString(text).getAsJsonObject();
         if (!Identity.verifyText(b.get("key").getAsString(), outer.get("s").getAsString(), signed(from, this.myNames.get(way), text))) {
            return;
         }

         p.nobodies = 0;
         p.tried = 0;
         p.way = way;
         if (!p.met) {
            p.met = true;
            Comms.LOGGER.info("OSS Phone Air: found {} by way {} of {}", p.near.name(), way + 1, p.names.size());
         }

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
         case "look" -> {
            if (this.meet(p, b, now)) {
               this.onLook(p, text(b, "half"), now);
            }

            return;
         }
         case "scr" -> {
            if (key.equals(p.key)) {
               this.onScreen(p, b);
            }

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
      return c != null && c.isFriend() && p.key.equals(c.key);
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
