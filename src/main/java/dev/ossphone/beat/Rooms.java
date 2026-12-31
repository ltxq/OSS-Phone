package dev.ossphone.beat;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.function.LongSupplier;
import javax.crypto.Mac;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Rooms where anybody can play the same song at the same time. Whoever opens one runs it: all the others are linked to
 * that phone only (rooms.js). What comes from there is from strangers, so everything is checked and cut to size. Songs
 * are never sent, only what they are called and where to find them.
 */
public final class Rooms {
   /** The way to the page. */
   public interface Line {
      /** The page is there; false: it is asked for. */
      boolean ready();

      void page(String function, Object... args);

      JsonObject setup();

      String name();
   }

   public enum State { OUT, ENTERING, ASKS, IN }

   public static final int MOST_PEOPLE = 16;
   public static final int MOST_SONGS = 30;
   private static final int MOST_NAME = 24;
   /** What phones in a room say to each other. One more whenever that changes: only phones with the same number play together. */
   static final int RULES = 1;
   private static final String HALL = "ossnia1-hall";
   private static final long LOAD_MS = 15_000L;
   private static final long LIVE_MS = 250L;
   /** So long after the last note a player who says nothing more is not waited for. */
   private static final long LATE_MS = 12_000L;

   /** A room in the list. */
   public record Card(String id, String name, String host, int people, boolean locked, boolean plays, String song) {
   }

   public record Song(String key, String title, String artist, String version, int lanes, int set, int secs, String by) {
      /** Where it can be got. Made here: a link from a stranger is never opened. */
      public String link() {
         if (this.set > 0) {
            return "https://osu.ppy.sh/beatmapsets/" + this.set;
         }

         String words = (this.artist + " " + this.title).strip();
         return "https://osu.ppy.sh/beatmapsets?m=3&s=any&q=" + java.net.URLEncoder.encode(words, StandardCharsets.UTF_8).replace("+", "%20");
      }

      private JsonObject write() {
         JsonObject o = new JsonObject();
         o.addProperty("key", this.key);
         o.addProperty("title", this.title);
         o.addProperty("artist", this.artist);
         o.addProperty("version", this.version);
         o.addProperty("lanes", this.lanes);
         o.addProperty("set", this.set);
         o.addProperty("secs", this.secs);
         o.addProperty("by", this.by);
         return o;
      }

      private static Song read(JsonObject o) {
         String key = text(o, "key", 32);
         return key.matches("[0-9a-f]{32}") ? new Song(key, text(o, "title", 80), text(o, "artist", 60), text(o, "version", 60), number(o, "lanes", 1, 9), number(o, "set", 0, 1_000_000_000), number(o, "secs", 0, 7200), text(o, "by", 16)) : null;
      }
   }

   /** Somebody in the room; {@code id} is only a number in it. */
   public static final class Person {
      public final int id;
      public final String name;
      /** They have the song that is next. */
      public boolean has;
      public boolean plays;
      public boolean over;
      public int score;
      public double exact = 1.0;
      public int combo;
      private boolean set;
      private long heard;

      private Person(int id, String name) {
         this.id = id;
         this.name = name;
      }

      private Person copy() {
         Person p = new Person(this.id, this.name);
         p.has = this.has;
         p.plays = this.plays;
         p.over = this.over;
         p.score = this.score;
         p.exact = this.exact;
         p.combo = this.combo;
         return p;
      }
   }

   private final Line line;
   private final LongSupplier clock;
   private final Executor slow;
   private final SecureRandom random = new SecureRandom();
   private volatile int revision;
   private boolean looking;
   private boolean told;
   private boolean net;
   private long lookedAt;
   private List<Card> cards = List.of();
   private boolean listed;
   private State state = State.OUT;
   private boolean own;
   private String name = "";
   private String locked = "";
   private String joined = "";
   private String password = "";
   private String problem = "";
   private int me;
   private int nextId = 1;
   private String host = "";
   /** In order; the first is the one that runs the room. */
   private final Map<Integer, Person> people = new LinkedHashMap<>();
   /** For the one that runs it: link to person, and what each new link was asked. */
   private final Map<String, Integer> links = new HashMap<>();
   private final Map<String, String> asked = new HashMap<>();
   private final Map<String, Long> askedAt = new HashMap<>();
   private final List<Song> songs = new ArrayList<>();
   /** The one that is loaded or played now. */
   private Song now;
   private boolean goes;
   private long loadAt;
   private long goAt;
   private long toldAt;
   private long liveAt;
   private boolean dirty;
   private String cardWas = "";
   /** For the app: counts the songs that were begun. */
   private int round;

   public Rooms(Line line) {
      this(line, () -> System.nanoTime() / 1_000_000L, java.util.concurrent.Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon(true).name("ossphone-rooms").factory()));
   }

   Rooms(Line line, LongSupplier clock, Executor slow) {
      this.line = line;
      this.clock = clock;
      this.slow = slow;
   }

   // ------------------------------------------------------------ what comes from strangers

   private static String clean(String s, int most) {
      StringBuilder b = new StringBuilder();
      s.codePoints().filter(c -> Character.isDefined(c) && !Character.isISOControl(c) && Character.getType(c) != Character.FORMAT && Character.getType(c) != Character.SURROGATE && Character.getType(c) != Character.PRIVATE_USE && Character.getType(c) != Character.LINE_SEPARATOR && Character.getType(c) != Character.PARAGRAPH_SEPARATOR).limit(most).forEach(b::appendCodePoint);
      return b.toString().strip();
   }

   private static String text(JsonObject o, String k, int most) {
      JsonElement e = o.get(k);
      return e != null && e.isJsonPrimitive() ? clean(e.getAsString(), most) : "";
   }

   private static double real(JsonObject o, String k, double from, double to) {
      JsonElement e = o.get(k);
      if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber()) {
         return from;
      }

      double d = e.getAsDouble();
      return d >= from ? Math.min(to, d) : from;
   }

   private static int number(JsonObject o, String k, int from, int to) {
      return (int)real(o, k, from, to);
   }

   private static boolean yes(JsonObject o, String k) {
      JsonElement e = o.get(k);
      return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isBoolean() && e.getAsBoolean();
   }

   private static List<JsonObject> all(JsonObject o, String k, int most) {
      List<JsonObject> out = new ArrayList<>();
      if (o.get(k) instanceof JsonArray a) {
         for (JsonElement e : a) {
            if (e.isJsonObject() && out.size() < most) {
               out.add(e.getAsJsonObject());
            }
         }
      }

      return out;
   }

   private static JsonObject of(String k) {
      JsonObject o = new JsonObject();
      o.addProperty("k", k);
      return o;
   }

   /** Slow on purpose: the one who runs a room could try out passwords on what they were sent. */
   static String proof(String password, String salt) {
      try {
         byte[] key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(new PBEKeySpec(password.toCharArray(), ("ossnia1|" + salt).getBytes(StandardCharsets.UTF_8), 150_000, 256)).getEncoded();
         Mac mac = Mac.getInstance("HmacSHA256");
         mac.init(new SecretKeySpec(key, "HmacSHA256"));
         return HexFormat.of().formatHex(mac.doFinal(salt.getBytes(StandardCharsets.UTF_8)));
      } catch (GeneralSecurityException e) {
         throw new IllegalStateException(e);
      }
   }

   // ------------------------------------------------------------ for the app

   public int revision() {
      return this.revision;
   }

   public synchronized State state() {
      return this.state;
   }

   public synchronized boolean own() {
      return this.own;
   }

   public synchronized String name() {
      return this.name;
   }

   public synchronized boolean locked() {
      return !this.locked.isEmpty();
   }

   /** Why the last room could not be entered, or was left; once. */
   public synchronized String problem() {
      String p = this.problem;
      this.problem = "";
      return p;
   }

   public synchronized List<Card> cards() {
      return this.cards;
   }

   /** The list came at least once. */
   public synchronized boolean listed() {
      return this.listed;
   }

   public synchronized List<Person> people() {
      return this.people.values().stream().map(Person::copy).toList();
   }

   public synchronized int me() {
      return this.me;
   }

   public synchronized List<Song> songs() {
      return List.copyOf(this.songs);
   }

   /** What is loaded or played now, or null. */
   public synchronized Song now() {
      return this.now;
   }

   public synchronized int round() {
      return this.round;
   }

   /** Everybody is ready: the song begins. */
   public synchronized boolean goes() {
      return this.now != null && this.goes;
   }

   /** The best first. */
   public synchronized List<Person> table() {
      return this.people.values().stream().filter(p -> p.plays).map(Person::copy).sorted(java.util.Comparator.comparingInt((Person p) -> -p.score)).toList();
   }

   /** Called again and again while the list is on the screen. */
   public synchronized void look() {
      this.lookedAt = this.clock.getAsLong();
      this.looking = true;
   }

   public synchronized void make(String name, String password) {
      if (!this.start()) {
         return;
      }

      this.own = true;
      this.state = State.ENTERING;
      this.name = clean(name, MOST_NAME);
      this.host = clean(this.line.name(), 16);
      this.name = this.name.isEmpty() ? this.host : this.name;
      this.locked = password;
      this.line.page("nia.make");
   }

   public synchronized void join(Card c, String password) {
      if (!this.start()) {
         return;
      }

      this.own = false;
      this.state = State.ENTERING;
      this.name = c.name;
      this.password = password;
      this.joined = c.id;
      this.line.page("nia.join", c.id);
   }

   private boolean start() {
      if (!this.line.ready()) {
         this.problem = "No connection yet. Try again in a moment.";
         this.revision++;
         return false;
      }

      this.reset();
      this.setUp();
      this.revision++;
      return true;
   }

   private void setUp() {
      JsonObject o = this.line.setup();
      if (!o.has("hall")) {
         o.addProperty("hall", HALL);
      }

      this.line.page("nia.start", o);
      this.told = true;
   }

   public synchronized void leave() {
      if (this.state != State.OUT) {
         this.line.page("nia.leave");
         this.reset();
      }
   }

   private void reset() {
      this.state = State.OUT;
      this.own = false;
      this.name = "";
      this.locked = "";
      this.password = "";
      this.joined = "";
      this.host = "";
      this.me = 0;
      this.nextId = 1;
      this.people.clear();
      this.links.clear();
      this.asked.clear();
      this.askedAt.clear();
      this.songs.clear();
      this.now = null;
      this.goes = false;
      this.cardWas = "";
      this.dirty = false;
      this.revision++;
   }

   private void shut(String why) {
      boolean was = this.state != State.OUT;
      this.leave();
      if (was) {
         this.problem = why;
      }

      this.revision++;
   }

   /** Anybody may put a song in line. */
   public synchronized void add(Song s) {
      if (this.own) {
         this.put(new Song(s.key, s.title, s.artist, s.version, s.lanes, s.set, s.secs, this.host));
      } else if (this.state == State.IN) {
         JsonObject o = of("add");
         o.add("song", s.write());
         this.up(o);
      }
   }

   private void put(Song s) {
      if (this.songs.size() < MOST_SONGS && this.songs.stream().noneMatch(o -> o.key.equals(s.key))) {
         this.songs.add(s);
         this.changedFirst();
      }
   }

   /** One's own; the one who runs the room any. */
   public synchronized void take(Song s) {
      if (this.own) {
         this.remove(s.key);
      } else {
         JsonObject o = of("take");
         o.addProperty("key", s.key);
         this.up(o);
      }
   }

   private void remove(String key) {
      if (this.songs.removeIf(s -> s.key.equals(key))) {
         this.changedFirst();
      }
   }

   /** This one is played next. Only for the one who runs the room. */
   public synchronized void first(Song s) {
      if (this.own && this.songs.removeIf(o -> o.key.equals(s.key))) {
         this.songs.add(0, s);
         this.changedFirst();
      }
   }

   private String firstWas = "";

   private void changedFirst() {
      String f = this.songs.isEmpty() ? "" : this.songs.get(0).key;
      if (!f.equals(this.firstWas)) {
         // Everybody says again whether they have it.
         this.firstWas = f;
         this.people.values().forEach(p -> p.has = false);
      }

      this.dirty = true;
      this.revision++;
   }

   /** Whether the song that is next is on this phone. */
   public synchronized void has(boolean on) {
      Person p = this.people.get(this.me);
      if (this.state != State.IN || p == null || p.has == on || this.songs.isEmpty()) {
         return;
      }

      p.has = on;
      this.revision++;
      if (this.own) {
         this.dirty = true;
      } else {
         JsonObject o = of("have");
         o.addProperty("key", this.songs.get(0).key);
         o.addProperty("on", on);
         this.up(o);
      }
   }

   public synchronized boolean canBegin() {
      return this.own && this.now == null && !this.songs.isEmpty() && this.people.values().stream().anyMatch(p -> p.has);
   }

   public synchronized void begin() {
      if (!this.canBegin()) {
         return;
      }

      this.now = this.songs.remove(0);
      this.goes = false;
      this.round++;
      this.loadAt = this.clock.getAsLong();
      for (Person p : this.people.values()) {
         p.plays = p.has;
         p.has = false;
         p.set = false;
         p.over = false;
         p.score = 0;
         p.exact = 1.0;
         p.combo = 0;
         p.heard = this.loadAt;
      }

      this.firstWas = this.songs.isEmpty() ? "" : this.songs.get(0).key;
      this.tellRoom();
   }

   /** The song is loaded here, and could begin. */
   public synchronized void set() {
      Person p = this.people.get(this.me);
      if (this.now == null || p == null || p.set) {
         return;
      }

      p.set = true;
      if (!this.own) {
         this.up(of("set"));
      }
   }

   /** How it goes here. {@code over}: that was all, or given up. */
   public synchronized void live(int score, double exact, int combo, boolean over) {
      Person p = this.people.get(this.me);
      if (this.now == null || p == null || !p.plays || p.over) {
         return;
      }

      p.score = score;
      p.exact = exact;
      p.combo = combo;
      long t = this.clock.getAsLong();
      p.heard = t;
      if (over || t - this.liveAt >= LIVE_MS) {
         this.liveAt = t;
         p.over = over;
         if (!this.own) {
            JsonObject o = of("live");
            o.addProperty("s", score);
            o.addProperty("e", exact);
            o.addProperty("c", combo);
            o.addProperty("o", over);
            this.up(o);
         }
      }
   }

   /** Sends somebody out. */
   public synchronized void out(int id) {
      if (this.own && id != this.me) {
         for (Map.Entry<String, Integer> e : List.copyOf(this.links.entrySet())) {
            if (e.getValue() == id) {
               this.refuse(e.getKey(), "out");
               this.gone(e.getKey());
            }
         }
      }
   }

   // ------------------------------------------------------------ the page

   private void up(JsonObject o) {
      if (!this.own && this.state == State.IN) {
         this.line.page("nia.say", this.joined, o);
      }
   }

   private void refuse(String link, String why) {
      JsonObject o = of("no");
      o.addProperty("why", why);
      this.line.page("nia.say", link, o);
      this.line.page("nia.drop", link);
   }

   /** The page began anew: whatever was open is gone. */
   public synchronized void pageGone() {
      this.told = false;
      this.looks = false;
      this.net = false;
      this.listed = false;
      this.cards = List.of();
      if (this.state != State.OUT) {
         this.reset();
         this.problem = "The connection was lost";
      }

      this.revision++;
   }

   public synchronized void onPage(JsonObject o) {
      switch (text(o, "s", 10)) {
         case "net" -> this.net = yes(o, "on");
         case "list" -> this.onList(o);
         case "made" -> {
            if (this.own && this.state == State.ENTERING) {
               this.state = State.IN;
               this.me = this.nextId++;
               this.people.put(this.me, new Person(this.me, this.host));
               this.dirty = true;
            }
         }
         case "shut" -> this.shut(switch (text(o, "why", 10)) {
            case "net" -> "No connection to the network";
            case "slow" -> "The way to this room is blocked";
            default -> "The room is closed";
         });
         case "in" -> {
            if (this.own) {
               this.greet(text(o, "id", 64));
            } else if (this.state == State.ENTERING) {
               this.state = State.ASKS;
            }
         }
         case "out" -> {
            if (this.own) {
               this.gone(text(o, "id", 64));
            } else {
               this.shut("The room is closed");
            }
         }
         case "said" -> {
            if (o.get("d") instanceof JsonObject d) {
               if (this.own) {
                  this.fromGuest(text(o, "id", 64), d);
               } else {
                  this.fromHost(d);
               }
            }
         }
         default -> {
         }
      }

      this.revision++;
   }

   private void onList(JsonObject o) {
      List<Card> got = new ArrayList<>();
      for (JsonObject r : all(o, "rooms", 60)) {
         String id = text(r, "id", 40);
         if (!id.matches("ossnia1-r-[0-9a-f]{20}")) {
            continue;
         }

         try {
            JsonObject c = JsonParser.parseString(r.get("card").getAsString()).getAsJsonObject();
            String n = text(c, "n", MOST_NAME);
            if (!n.isEmpty()) {
               got.add(new Card(id, n, text(c, "h", 16), number(c, "p", 1, MOST_PEOPLE), yes(c, "l"), yes(c, "g"), text(c, "s", 60)));
            }
         } catch (RuntimeException e) {
            // Not one of ours.
         }
      }

      this.cards = List.copyOf(got);
      this.listed = true;
   }

   // ------------------------------------------------------------ running a room

   private void greet(String link) {
      if (this.people.size() + this.asked.size() >= MOST_PEOPLE + 6 || this.links.containsKey(link)) {
         this.refuse(link, "full");
         return;
      }

      byte[] b = new byte[16];
      this.random.nextBytes(b);
      String salt = HexFormat.of().formatHex(b);
      this.asked.put(link, salt);
      this.askedAt.put(link, this.clock.getAsLong());
      JsonObject o = of("ask");
      o.addProperty("v", RULES);
      o.addProperty("salt", salt);
      o.addProperty("lock", !this.locked.isEmpty());
      this.line.page("nia.say", link, o);
   }

   private void fromGuest(String link, JsonObject d) {
      Integer id = this.links.get(link);
      String k = text(d, "k", 8);
      if (id == null) {
         String salt = this.asked.get(link);
         if (k.equals("in") && salt != null) {
            // Each may try once.
            this.asked.remove(link);
            this.askedAt.remove(link);
            String n = text(d, "name", 16);
            String said = text(d, "proof", 64);
            if (number(d, "v", 0, 9999) != RULES) {
               this.refuse(link, "rules");
               return;
            }

            if (this.locked.isEmpty()) {
               this.letIn(link, n);
            } else {
               String pass = this.locked;
               this.slow.execute(() -> {
                  boolean right = MessageDigest.isEqual(proof(pass, salt).getBytes(StandardCharsets.US_ASCII), said.getBytes(StandardCharsets.UTF_8));
                  synchronized (this) {
                     if (this.own && this.locked.equals(pass)) {
                        if (right) {
                           this.letIn(link, n);
                        } else {
                           this.refuse(link, "word");
                        }
                     }
                  }
               });
            }
         }

         return;
      }

      Person p = this.people.get(id);
      if (p == null) {
         return;
      }

      switch (k) {
         case "add" -> {
            Song s = d.get("song") instanceof JsonObject o ? Song.read(o) : null;
            // Room for the others, too.
            if (s != null && this.songs.stream().filter(o -> o.by.equals(p.name)).count() < 10) {
               this.put(new Song(s.key, s.title, s.artist, s.version, s.lanes, s.set, s.secs, p.name));
            }
         }
         case "take" -> {
            String key = text(d, "key", 32);
            if (this.songs.stream().anyMatch(s -> s.key.equals(key) && s.by.equals(p.name))) {
               this.remove(key);
            }
         }
         case "have" -> {
            if (!this.songs.isEmpty() && this.songs.get(0).key.equals(text(d, "key", 32)) && p.has != yes(d, "on")) {
               p.has = yes(d, "on");
               this.dirty = true;
            }
         }
         case "set" -> p.set = true;
         case "live" -> {
            if (this.now != null && p.plays && !p.over) {
               p.score = number(d, "s", 0, 1_000_000);
               p.exact = real(d, "e", 0.0, 1.0);
               p.combo = number(d, "c", 0, 100_000);
               p.over = yes(d, "o");
               p.heard = this.clock.getAsLong();
            }
         }
         default -> {
         }
      }
   }

   private void letIn(String link, String n) {
      if (this.people.size() >= MOST_PEOPLE) {
         this.refuse(link, "full");
         return;
      }

      String base = n.isEmpty() ? "Player" : n;
      String name = base;
      for (int i = 2; this.taken(name); i++) {
         name = clean(base, 13) + " " + i;
      }

      int id = this.nextId++;
      this.links.put(link, id);
      this.people.put(id, new Person(id, name));
      JsonObject o = of("yes");
      o.addProperty("you", id);
      this.line.page("nia.say", link, o);
      this.tellRoom();
   }

   private boolean taken(String name) {
      return this.people.values().stream().anyMatch(p -> p.name.equalsIgnoreCase(name));
   }

   private void gone(String link) {
      this.asked.remove(link);
      this.askedAt.remove(link);
      Integer id = this.links.remove(link);
      if (id != null) {
         this.people.remove(id);
         this.dirty = true;
         this.revision++;
      }
   }

   private void tellRoom() {
      this.dirty = false;
      this.toldAt = this.clock.getAsLong();
      JsonObject o = of("room");
      o.addProperty("name", this.name);
      o.addProperty("lock", !this.locked.isEmpty());
      JsonArray people = new JsonArray();
      for (Person p : this.people.values()) {
         JsonObject e = new JsonObject();
         e.addProperty("id", p.id);
         e.addProperty("n", p.name);
         e.addProperty("h", p.has);
         people.add(e);
      }

      o.add("people", people);
      JsonArray list = new JsonArray();
      this.songs.forEach(s -> list.add(s.write()));
      o.add("songs", list);
      o.addProperty("round", this.round);
      if (this.now != null) {
         o.add("now", this.now.write());
         o.addProperty("goes", this.goes);
      }

      this.addTable(o);
      this.line.page("nia.all", o);
      this.revision++;
   }

   private void addTable(JsonObject o) {
      JsonArray t = new JsonArray();
      for (Person p : this.people.values()) {
         if (p.plays) {
            JsonObject e = new JsonObject();
            e.addProperty("id", p.id);
            e.addProperty("s", p.score);
            e.addProperty("e", Math.round(p.exact * 10000.0) / 10000.0);
            e.addProperty("c", p.combo);
            e.addProperty("o", p.over);
            t.add(e);
         }
      }

      o.add("table", t);
   }

   /** Some twenty times a second. */
   public synchronized void tick() {
      long t = this.clock.getAsLong();
      boolean look = this.looking && t - this.lookedAt < 2000L;
      if (this.looking && !look) {
         this.looking = false;
         if (this.told) {
            this.line.page("nia.look", false);
         }

         this.looks = false;
      } else if (look && !this.looks && this.line.ready()) {
         this.setUp();
         this.looks = true;
         this.line.page("nia.look", true);
      }

      if (!this.own || this.state != State.IN) {
         return;
      }

      for (Map.Entry<String, Long> e : List.copyOf(this.askedAt.entrySet())) {
         if (t - e.getValue() > 15_000L) {
            this.refuse(e.getKey(), "slow");
            this.gone(e.getKey());
         }
      }

      if (this.now != null) {
         List<Person> all = this.people.values().stream().filter(p -> p.plays).toList();
         if (!this.goes && (all.stream().allMatch(p -> p.set) || t - this.loadAt > LOAD_MS)) {
            // Who is not ready now does not play.
            all.stream().filter(p -> !p.set).forEach(p -> p.over = true);
            this.goes = true;
            this.goAt = t;
            this.dirty = true;
         } else if (this.goes) {
            long end = this.goAt + this.now.secs * 1000L + LATE_MS;
            for (Person p : all) {
               // Put away, or stuck.
               p.over |= t > end || t - p.heard > 20_000L && t - this.goAt > 20_000L;
            }

            if (all.stream().allMatch(p -> p.over)) {
               this.now = null;
               this.goes = false;
               this.dirty = true;
            } else if (t - this.liveAll >= LIVE_MS) {
               this.liveAll = t;
               JsonObject o = of("live");
               this.addTable(o);
               this.line.page("nia.all", o);
               this.revision++;
            }
         }
      }

      if (this.dirty) {
         this.tellRoom();
      }

      JsonObject c = new JsonObject();
      c.addProperty("n", this.name);
      c.addProperty("h", this.host);
      c.addProperty("p", this.people.size());
      c.addProperty("l", !this.locked.isEmpty());
      c.addProperty("g", this.now != null);
      Song s = this.now != null ? this.now : this.songs.isEmpty() ? null : this.songs.get(0);
      c.addProperty("s", s == null ? "" : clean(s.title, 40));
      String text = c.toString();
      if (!text.equals(this.cardWas) && t - this.cardAt > 2000L) {
         this.cardWas = text;
         this.cardAt = t;
         this.line.page("nia.card", text);
      }
   }

   private boolean looks;
   private long liveAll;
   private long cardAt = -10_000L;

   // ------------------------------------------------------------ being in one

   private static final String OTHER = "This room has another version of OSS Phone";

   private void fromHost(JsonObject d) {
      switch (text(d, "k", 8)) {
         case "ask" -> {
            if (this.state != State.ASKS && this.state != State.ENTERING) {
               return;
            }

            if (number(d, "v", 0, 9999) != RULES) {
               this.shut(OTHER);
               return;
            }

            this.state = State.ASKS;
            JsonObject o = of("in");
            o.addProperty("v", RULES);
            o.addProperty("name", clean(this.line.name(), 16));
            String to = this.joined;
            if (!yes(d, "lock")) {
               this.line.page("nia.say", to, o);
               return;
            }

            String salt = text(d, "salt", 64);
            String pass = this.password;
            this.slow.execute(() -> {
               o.addProperty("proof", proof(pass, salt));
               synchronized (this) {
                  if (this.state == State.ASKS && to.equals(this.joined)) {
                     this.line.page("nia.say", to, o);
                  }
               }
            });
         }
         case "yes" -> {
            if (this.state == State.ASKS) {
               this.state = State.IN;
               this.password = "";
               this.me = number(d, "you", 1, Integer.MAX_VALUE);
            }
         }
         case "no" -> this.shut(switch (text(d, "why", 8)) {
            case "word" -> "Wrong password";
            case "full" -> "The room is full";
            case "out" -> "You were sent out of the room";
            case "rules" -> OTHER;
            default -> "The room is closed";
         });
         case "room" -> {
            if (this.state == State.IN) {
               this.onRoom(d);
            }
         }
         case "live" -> {
            if (this.state == State.IN) {
               this.onTable(d);
            }
         }
         default -> {
         }
      }
   }

   private void onRoom(JsonObject d) {
      this.name = text(d, "name", MOST_NAME);
      this.locked = yes(d, "lock") ? "yes" : "";
      Map<Integer, Person> was = new HashMap<>(this.people);
      this.people.clear();
      for (JsonObject e : all(d, "people", MOST_PEOPLE)) {
         int id = number(e, "id", 1, Integer.MAX_VALUE);
         Person p = was.get(id);
         p = p != null ? p : new Person(id, text(e, "n", 16));
         p.has = yes(e, "h");
         this.people.put(id, p);
      }

      this.songs.clear();
      for (JsonObject e : all(d, "songs", MOST_SONGS)) {
         Song s = Song.read(e);
         if (s != null) {
            this.songs.add(s);
         }
      }

      Song next = d.get("now") instanceof JsonObject o ? Song.read(o) : null;
      int r = number(d, "round", 0, Integer.MAX_VALUE);
      if (next != null && (this.now == null || r != this.round)) {
         this.people.values().forEach(p -> {
            p.plays = p.over = p.set = false;
            p.score = p.combo = 0;
            p.exact = 1.0;
         });
         this.liveAt = 0L;
      }

      this.now = next;
      this.round = r;
      this.goes = next != null && yes(d, "goes");
      this.onTable(d);
   }

   private void onTable(JsonObject d) {
      for (JsonObject e : all(d, "table", MOST_PEOPLE)) {
         Person p = this.people.get(number(e, "id", 1, Integer.MAX_VALUE));
         if (p != null) {
            p.plays = true;
            boolean over = yes(e, "o");
            if (p.id == this.me && this.now != null && !over) {
               // Known better here.
               continue;
            }

            p.over = over;
            p.score = number(e, "s", 0, 1_000_000);
            p.exact = real(e, "e", 0.0, 1.0);
            p.combo = number(e, "c", 0, 100_000);
         }
      }
   }
}
