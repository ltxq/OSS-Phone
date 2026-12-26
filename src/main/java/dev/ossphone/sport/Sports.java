package dev.ossphone.sport;

import com.google.gson.JsonObject;
import dev.ossphone.OssConfig;
import dev.ossphone.kart.Kart;
import dev.ossphone.kart.Track;
import dev.ossphone.pool.Pool;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.LongSupplier;

/**
 * The game of the Sports Hub that is on, and asking a friend for one. What each side does goes to the other phone in a
 * numbered row, so that nothing is lost or done twice. While the app shows, its drawing thread keeps all of this going;
 * otherwise the game's thread does.
 */
public final class Sports {
   private static final long HERE_MS = 2500L;
   private static final long REACH_MS = 4000L;
   private static final long AWAY_MS = 12_000L;
   private static final long GIVE_UP_MS = 90_000L;

   private record Mail(UUID from, JsonObject d) {
   }

   private final Pool.Line line;
   private final LongSupplier clock;
   private final Queue<Mail> mail = new ConcurrentLinkedQueue<>();
   private final Queue<String[]> notes = new ConcurrentLinkedQueue<>();
   private volatile long drawnAt;
   private Match match;
   private int wasTurn = -1;
   // The friend who plays.
   private UUID friend;
   private String id;
   private long seed;
   private boolean began;
   private int round;
   private final boolean[] again = new boolean[2];
   private final List<JsonObject> sent = new ArrayList<>();
   private int got;
   private boolean gone;
   private long heardAt;
   private long hereAt;
   private long reachAt;
   // Asking somebody.
   private UUID asking;
   private Sport askSport;
   private String askId;
   private long askSeed;
   private long askAt;
   private long linkedAt;
   private boolean ringing;
   private String refused;
   // Being asked.
   private UUID asker;
   private Sport askerSport;
   private String askerId;
   private long askerSeed;
   private long askedAt;
   private String declined = "";
   private long notedAt;
   private long now;
   private long last;
   private int revision;

   public Sports(Pool.Line line) {
      this(line, System::currentTimeMillis);
   }

   Sports(Pool.Line line, LongSupplier clock) {
      this.line = line;
      this.clock = clock;
   }

   // ------------------------------------------------------------ for the app

   public synchronized Match match() {
      return this.match;
   }

   /** Alone or against the bot. */
   public synchronized Match play(Sport sport, Match.Rival rival, int level, boolean practice) {
      this.leave();
      this.match = Match.of(sport, rival, level, null, true, this.clock.getAsLong());
      this.match.practice = practice;
      this.revision++;
      return this.match;
   }

   /** Ends the game that is on. */
   public synchronized void leave() {
      if (this.friend != null && !this.gone) {
         this.send(this.friend, "bye", this.id);
      }

      this.friend = null;
      this.match = null;
      this.gone = false;
      this.revision++;
   }

   public synchronized void playAgain() {
      if (this.match == null || !this.match.over) {
         return;
      }

      if (this.friend == null) {
         Match m = this.match;
         this.match = Match.of(m.sport, m.rival, m.level, null, true, this.clock.getAsLong());
         if (m instanceof Golf g && this.match instanceof Golf next) {
            next.on(g.course, g.holes);
         } else if (m instanceof Karts k && this.match instanceof Karts next) {
            next.on(k.place, k.model);
         }

         this.revision++;
      } else if (!this.gone) {
         this.again[0] = true;
         this.here();
         this.maybeNext();
         this.revision++;
      }
   }

   /** Who wants another game: 1 the player, 2 the friend, 3 both. */
   public synchronized int again() {
      return (this.again[0] ? 1 : 0) + (this.again[1] ? 2 : 0);
   }

   public synchronized void ask(UUID who, Sport sport) {
      this.ask(who, sport, 0);
   }

   /**
    * Which one of up to six, both phones read that from the seed: for golf the course, and 3 more for six holes; for karts
    * the circuit.
    */
   public synchronized void ask(UUID who, Sport sport, int which) {
      this.stopAsking();
      this.asking = this.line.now(who);
      this.askSport = sport;
      this.askId = UUID.randomUUID().toString();
      synchronized (this.trips) {
         this.trips.clear();
      }

      this.measured = this.unsure = false;
      this.ping = -1;
      this.pingAt = 0L;
      this.askSeed = (UUID.randomUUID().getMostSignificantBits() >>> 20) * 6L + which;
      this.now = this.askAt = this.clock.getAsLong();
      this.linkedAt = 0L;
      this.reachAt = 0L;
      this.hereAt = 0L;
      this.ringing = false;
      this.refused = null;
      this.revision++;
   }

   // ------------------------------------------------------------ how far apart the two phones are

   /** Asked and answered so many times before the friend hears of it; the middle one counts. */
   private static final int PINGS = 5;
   private static final long PING_MS = 160L;
   /** A phone with an older version does not answer. */
   private static final long PINGS_MOST_MS = 2000L;
   private final java.util.List<Long> trips = new java.util.ArrayList<>();
   private volatile String pinging = "";
   private boolean measured;
   private boolean unsure;
   private int ping = -1;
   private int askerPing = -1;
   private long pingAt;

   /** So many milliseconds there and back are too many for this game: where both move at once, fewer are. */
   public static boolean far(Sport s, int ms) {
      return ms > (s == Sport.TENNIS ? 160 : s == Sport.KARTS ? 200 : 450);
   }

   /** The friend is so far away that the player should think twice; nothing was asked yet. */
   public synchronized boolean askingUnsure() {
      return this.asking != null && this.refused == null && this.unsure;
   }

   /** Milliseconds there and back to who is asked, or -1. */
   public synchronized int ping() {
      return this.ping;
   }

   /** While both play at once the way is measured on: it changes. Milliseconds there and back, the last few. */
   private static final int BEATS = 7;
   private static final long BEAT_MS = 700L;
   private final java.util.ArrayDeque<Long> beats = new java.util.ArrayDeque<>();
   private volatile String beating = "";
   private long beatAt;
   private int trip = -1;
   private int liveSent;
   private int liveGot;

   /** Milliseconds there and back to the friend who plays, or -1. */
   public synchronized int trip() {
      return this.friend == null ? -1 : this.trip;
   }

   private void beat() {
      if (this.match.over || this.match.sport != Sport.TENNIS && this.match.sport != Sport.KARTS) {
         return;
      }

      if (this.now - this.beatAt >= BEAT_MS) {
         this.beatAt = this.now;
         JsonObject d = this.letter("ping", this.id);
         d.addProperty("t", this.now);
         this.line.quick(this.friend, d);
      }

      synchronized (this.trips) {
         if (this.beats.size() >= 3) {
            Long[] all = this.beats.toArray(new Long[0]);
            java.util.Arrays.sort(all);
            this.trip = (int)Math.min(9999L, all[all.length / 2]);
         }
      }

      this.match.lag = this.trip < 0 ? 0.0 : Math.min(0.25, this.trip / 2000.0);
   }

   public synchronized Sport askingSport() {
      return this.askSport;
   }

   /** The same to who wants to play. */
   public synchronized int askerPing() {
      return this.askerPing;
   }

   /** The player wants to, slow or not. */
   public synchronized void askAnyway() {
      if (this.askingUnsure()) {
         this.unsure = false;
         this.askAt = this.linkedAt = this.clock.getAsLong();
         this.revision++;
      }
   }

   /** True once it is known, or never will be. */
   private boolean measure() {
      if (this.measured) {
         return !this.unsure;
      }

      synchronized (this.trips) {
         int n = this.trips.size();
         if (n >= PINGS || this.now - this.linkedAt > PINGS_MOST_MS) {
            this.pinging = "";
            this.measured = true;
            if (n >= 3) {
               java.util.Collections.sort(this.trips);
               this.ping = (int)Math.min(9999L, this.trips.get(n / 2));
               this.unsure = far(this.askSport, this.ping);
            }

            this.linkedAt = this.now;
            this.revision++;
            return !this.unsure;
         }
      }

      if (this.now - this.pingAt >= PING_MS) {
         this.pingAt = this.now;
         this.pinging = this.askId;
         JsonObject d = this.letter("ping", this.askId);
         d.addProperty("t", this.now);
         this.line.send(this.asking, d);
      }

      return false;
   }

   /** At once and on the thread it came on: waiting for the next picture would count as distance. */
   private boolean pinged(UUID from, JsonObject d) {
      try {
         String what = d.get("a").getAsString();
         if (what.equals("ping")) {
            String g = d.get("g").getAsString();
            if (g.length() <= 64) {
               JsonObject back = this.letter("pong", g);
               back.addProperty("t", d.get("t").getAsLong());
               this.line.quick(from, back);
            }

            return true;
         }

         if (what.equals("pong")) {
            long took = this.clock.getAsLong() - d.get("t").getAsLong();
            synchronized (this.trips) {
               String g = d.get("g").getAsString();
               if (took >= 0L && g.equals(this.pinging) && this.trips.size() < PINGS) {
                  this.trips.add(took);
               } else if (took >= 0L && g.equals(this.beating)) {
                  this.beats.add(took);
                  if (this.beats.size() > BEATS) {
                     this.beats.poll();
                  }
               }
            }

            return true;
         }
      } catch (RuntimeException e) {
         return true;
      }

      return false;
   }

   public synchronized void stopAsking() {
      if (this.asking != null) {
         this.send(this.asking, "bye", this.askId);
      }

      this.asking = null;
      this.refused = null;
      this.revision++;
   }

   /** Who is being asked, or null. */
   public synchronized String askingName() {
      return this.asking == null ? null : this.line.name(this.asking);
   }

   public synchronized String askingNote() {
      return this.refused != null ? this.refused : this.ringing ? "Waiting for an answer" : this.linkedAt == 0L ? "Looking for their phone" : this.measured ? "Asking" : "Checking the connection";
   }

   public synchronized boolean askingOver() {
      return this.refused != null;
   }

   /** Who wants to play, or null. */
   public synchronized String askerName() {
      return this.asker == null ? null : this.line.name(this.asker);
   }

   public synchronized Sport askerSport() {
      return this.askerSport;
   }

   public synchronized void answer(boolean yes) {
      UUID from = this.asker;
      if (from == null) {
         return;
      }

      this.asker = null;
      if (yes) {
         this.stopAsking();
         this.leave();
         this.start(from, this.askerId, this.askerSport, this.askerSeed, false);
         this.send(from, "yes", this.id);
      } else {
         this.declined = this.askerId;
         this.send(from, "no", this.askerId);
      }

      this.revision++;
   }

   /** The friend ended the game. */
   public synchronized boolean friendLeft() {
      return this.gone;
   }

   /** Nothing was heard from the friend's phone for a while. */
   public synchronized boolean friendAway() {
      return this.friend != null && !this.gone && this.now - this.heardAt > AWAY_MS;
   }

   public synchronized int stateHash() {
      return this.revision * 2 + (this.friendAway() ? 1 : 0);
   }

   /** From the app while it shows: goes on by {@code dt} seconds. */
   public synchronized void advance(double dt) {
      this.drawnAt = this.clock.getAsLong();
      this.last = this.drawnAt;
      this.work();
      if (this.match != null && !this.gone) {
         this.match.tick(dt);
      }

      this.wasTurn = this.match == null ? -1 : this.match.turn();
   }

   // ------------------------------------------------------------ every tick

   /** Something came from a friend's phone (any thread). */
   public void onData(UUID from, JsonObject d) {
      if (!this.pinged(from, d) && this.mail.size() < 400) {
         this.mail.add(new Mail(from, d));
      }
   }

   /** Many times a second, also while the phone is away. */
   public void tick() {
      long t = this.clock.getAsLong();
      if (t - this.drawnAt > 400L) {
         synchronized (this) {
            this.work();
            if (this.friend != null && this.match != null && !this.gone) {
               // The game with the friend goes on without a look at it.
               this.match.tick(Math.min(0.25, Math.max(0L, t - this.last) / 1000.0));
               this.match.events.clear();
               if (!this.match.over && this.match.turn() == 0 && this.wasTurn == 1 && this.match.sport != Sport.TENNIS) {
                  this.note(this.friend, "Your turn in " + this.match.sport.label);
               }

               this.wasTurn = this.match.turn();
            }

            this.last = t;
         }
      }

      if (!this.notes.isEmpty()) {
         boolean seen = this.line.watching();
         for (String[] n = this.notes.poll(); n != null; n = this.notes.poll()) {
            if (!seen) {
               this.line.notify(n[0], n[1]);
            }
         }
      }
   }

   private void work() {
      this.now = this.clock.getAsLong();
      for (Mail m = this.mail.poll(); m != null; m = this.mail.poll()) {
         try {
            this.read(m.from, m.d);
         } catch (RuntimeException e) {
            // Not from this app, or a version that is not known here.
         }
      }

      this.askOn();
      if (this.asker != null && this.now - this.askedAt > 10_000L) {
         this.asker = null;
         this.revision++;
      }

      if (this.friend != null && !this.gone) {
         if (!this.line.linked(this.friend)) {
            if (this.now - this.reachAt > REACH_MS) {
               this.reachAt = this.now;
               this.line.reach(this.friend);
            }
         } else {
            this.showSkin();
            this.beat();
            if (this.now - this.hereAt > HERE_MS) {
               this.here();
            }
         }
      }
   }

   private void askOn() {
      if (this.asking == null || this.refused != null) {
         return;
      }

      String name = this.line.name(this.asking);
      if (!this.line.linked(this.asking)) {
         if (this.now - this.reachAt > REACH_MS) {
            this.reachAt = this.now;
            this.line.reach(this.asking);
         }

         if (this.now - this.askAt > 25_000L) {
            this.refuse(this.ringing ? dev.ossphone.os.Lang.f("{} is gone", name) : dev.ossphone.os.Lang.f("{} is not online", name));
         }

         return;
      }

      if (this.linkedAt == 0L) {
         this.linkedAt = this.now;
         this.revision++;
      }

      if (!this.measure()) {
         this.askAt = this.now;
         return;
      }

      if (this.now - this.hereAt > HERE_MS) {
         this.hereAt = this.now;
         JsonObject d = this.letter("invite", this.askId);
         d.addProperty("s", this.askSport.name());
         d.addProperty("seed", this.askSeed);
         if (this.ping >= 0) {
            d.addProperty("ms", this.ping);
         }

         this.line.send(this.asking, d);
      }

      if (!this.ringing && this.now - this.linkedAt > 12_000L) {
         this.refuse(dev.ossphone.os.Lang.f("{} needs the newest OSS Phone", name));
      } else if (this.now - this.askAt > GIVE_UP_MS) {
         this.send(this.asking, "bye", this.askId);
         this.refuse("No answer");
      }
   }

   private void refuse(String why) {
      this.refused = why;
      this.revision++;
   }

   // ------------------------------------------------------------ between the phones

   private JsonObject letter(String what, String id) {
      JsonObject d = new JsonObject();
      d.addProperty("k", "sports");
      d.addProperty("a", what);
      d.addProperty("g", id);
      return d;
   }

   private void send(UUID to, String what, String id) {
      this.line.send(to, this.letter(what, id));
   }

   /** How far this phone is: the other one sends again what is missing here. */
   private void here() {
      this.hereAt = this.now;
      JsonObject d = this.letter("here", this.id);
      d.addProperty("r", this.round);
      d.addProperty("n", this.got);
      d.addProperty("again", this.again[0]);
      d.addProperty("skin", this.theirs != null);
      this.line.send(this.friend, d);
   }

   // ------------------------------------------------------------ what they look like

   private dev.ossphone.os.Device.Skin theirs;
   private long skinAt;
   private boolean seen;
   private static final int SKIN_MOST = 24_000;

   /** The skin of the friend who plays, or null while it has not come. */
   public synchronized dev.ossphone.os.Device.Skin friendSkin() {
      return this.friend == null ? null : this.theirs;
   }

   /** Sends the player's own skin, until the friend has it. So it is right on every server, and between versions of the game. */
   private void showSkin() {
      if (this.seen || this.skinAt != 0L && this.now - this.skinAt < 5000L) {
         return;
      }

      dev.ossphone.os.Device.Skin s = dev.ossphone.os.Device.get().skin();
      if (s == null) {
         return;
      }

      this.skinAt = this.now;
      try {
         java.awt.image.BufferedImage small = new java.awt.image.BufferedImage(64, 64, java.awt.image.BufferedImage.TYPE_INT_ARGB);
         java.awt.Graphics2D g = small.createGraphics();
         g.drawImage(s.image(), 0, 0, 64, 64, null);
         g.dispose();
         java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
         javax.imageio.ImageIO.write(small, "png", out);
         String png = java.util.Base64.getEncoder().encodeToString(out.toByteArray());
         if (png.length() <= SKIN_MOST) {
            JsonObject d = this.letter("skin", this.id);
            d.addProperty("png", png);
            d.addProperty("slim", s.slim());
            this.line.send(this.friend, d);
         }
      } catch (java.io.IOException e) {
         this.seen = true;
      }
   }

   private void readSkin(JsonObject d) {
      String png = d.get("png").getAsString();
      if (this.theirs != null || png.length() > SKIN_MOST) {
         return;
      }

      try (var in = javax.imageio.ImageIO.createImageInputStream(new java.io.ByteArrayInputStream(java.util.Base64.getDecoder().decode(png)))) {
         var readers = javax.imageio.ImageIO.getImageReadersByFormatName("png");
         javax.imageio.ImageReader r = readers.next();
         try {
            r.setInput(in, true, true);
            // Looked at before it is unpacked: it comes from outside.
            if (r.getWidth(0) == 64 && r.getHeight(0) == 64) {
               java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(64, 64, java.awt.image.BufferedImage.TYPE_INT_ARGB);
               image.createGraphics().drawImage(r.read(0), 0, 0, null);
               this.theirs = new dev.ossphone.os.Device.Skin(image, d.get("slim").getAsBoolean());
               this.revision++;
            }
         } finally {
            r.dispose();
         }
      } catch (java.io.IOException e) {
         // Not a picture.
      }
   }

   private void act(int i) {
      JsonObject d = this.letter("act", this.id);
      d.addProperty("r", this.round);
      d.addProperty("i", i);
      d.add("o", this.sent.get(i));
      this.line.send(this.friend, d);
   }

   private void start(UUID with, String id, Sport sport, long seed, boolean first) {
      this.friend = with;
      this.id = id;
      this.seed = seed;
      this.began = first;
      this.round = 0;
      this.gone = false;
      this.heardAt = this.now = this.clock.getAsLong();
      this.theirs = null;
      this.skinAt = 0L;
      this.seen = false;
      this.hereAt = 0L;
      this.beatAt = 0L;
      this.trip = first ? this.ping : this.askerPing;
      synchronized (this.trips) {
         this.beats.clear();
      }

      this.beating = id;
      this.begin(sport);
   }

   private void begin(Sport sport) {
      this.sent.clear();
      this.got = 0;
      this.liveSent = this.liveGot = 0;
      this.again[0] = this.again[1] = false;
      Match m = Match.of(sport, Match.Rival.FRIEND, 0, this.line.name(this.friend), this.began == (this.round % 2 == 0), this.seed + this.round);
      if (m instanceof Golf g) {
         int what = (int)Math.floorMod(this.seed, 6L);
         g.on(Hole.Course.values()[what % 3], what > 2 ? 6 : 3);
      } else if (m instanceof Karts k) {
         k.on(Track.Place.values()[(int)Math.floorMod(this.seed, 6L) % 3], Kart.Model.values()[OssConfig.get().kartModel()]);
      }

      m.out = o -> {
         this.sent.add(o);
         this.act(this.sent.size() - 1);
      };
      m.live = o -> {
         JsonObject d = this.letter("live", this.id);
         d.addProperty("r", this.round);
         d.addProperty("n", ++this.liveSent);
         d.add("o", o);
         this.line.quick(this.friend, d);
      };
      this.match = m;
      this.wasTurn = m.turn();
      this.revision++;
   }

   /** Both want another game. */
   private void maybeNext() {
      if (this.match.over && this.again[0] && this.again[1]) {
         this.round++;
         this.begin(this.match.sport);
         this.here();
      }
   }

   private void note(UUID from, String text) {
      this.notes.add(new String[]{this.line.name(from), text});
   }

   private void read(UUID from, JsonObject d) {
      String what = d.get("a").getAsString();
      String g = d.get("g").getAsString();
      if (g.length() > 64) {
         return;
      }

      if (what.equals("invite")) {
         Sport s = Sport.of(d.get("s").getAsString());
         if (s != null) {
            this.invited(from, g, s, d.get("seed").getAsLong(), d.has("ms") ? Math.max(0, Math.min(9999, d.get("ms").getAsInt())) : -1);
         }

         return;
      }

      if (from.equals(this.asking) && g.equals(this.askId)) {
         switch (what) {
            case "ring" -> this.ringing = true;
            // A phone that is in the game already has said yes, even if that got lost.
            case "yes", "here", "act", "live" -> {
               UUID with = this.asking;
               this.asking = null;
               this.leave();
               this.start(with, g, this.askSport, this.askSeed, true);
               this.note(from, "Let's play " + this.askSport.label);
            }
            case "no" -> this.refuse(dev.ossphone.os.Lang.f("{} can't play now", this.line.name(from)));
            case "busy" -> this.refuse(dev.ossphone.os.Lang.f("{} is in a game", this.line.name(from)));
            default -> {
            }
         }

         this.revision++;
         if (!what.equals("act")) {
            return;
         }
      }

      if (what.equals("bye") && from.equals(this.asker) && g.equals(this.askerId)) {
         this.asker = null;
         this.revision++;
         return;
      }

      if (!from.equals(this.friend) || !g.equals(this.id) || this.gone) {
         return;
      }

      this.heardAt = this.now;
      switch (what) {
         case "bye" -> {
            this.gone = true;
            this.revision++;
         }
         case "skin" -> this.readSkin(d);
         case "here" -> {
            this.seen |= d.has("skin") && d.get("skin").getAsBoolean();
            this.hear(d);
         }
         case "act" -> {
            if (this.round(d.get("r").getAsInt())) {
               int i = d.get("i").getAsInt();
               if (i == this.got) {
                  this.got++;
                  this.match.receive(d.getAsJsonObject("o"));
               } else if (i > this.got && this.now - this.hereAt > 300L) {
                  this.here();
               }
            }
         }
         case "live" -> {
            // One that was overtaken on the way says nothing new.
            int n = d.has("n") ? d.get("n").getAsInt() : this.liveGot + 1;
            if (d.get("r").getAsInt() == this.round && n > this.liveGot) {
               this.liveGot = n;
               this.match.hear(d.getAsJsonObject("o"));
            }
         }
         default -> {
         }
      }
   }

   /** False for what belongs to another game. The friend may know first that both want one more. */
   private boolean round(int r) {
      if (r == this.round + 1 && this.again[0] && this.match.over) {
         this.again[1] = true;
         this.maybeNext();
      }

      return r == this.round;
   }

   private void hear(JsonObject d) {
      if (!this.round(d.get("r").getAsInt())) {
         return;
      }

      for (int i = Math.max(0, d.get("n").getAsInt()); i < this.sent.size(); i++) {
         this.act(i);
      }

      if (d.get("again").getAsBoolean() && !this.again[1]) {
         this.again[1] = true;
         this.revision++;
         // Their phone saw the end; this one may still be showing it.
         for (int i = 0; i < 400 && !this.match.over; i++) {
            this.match.tick(0.05);
         }

         this.maybeNext();
      }
   }

   private void invited(UUID from, String g, Sport sport, long seed, int ms) {
      if (from.equals(this.friend) && g.equals(this.id)) {
         // The answer got lost.
         this.send(from, "yes", g);
      } else if (g.equals(this.declined)) {
         this.send(from, "no", g);
      } else if (this.friend != null && !this.gone && !this.friendAway() && !from.equals(this.friend) || this.asker != null && !from.equals(this.asker)) {
         this.send(from, "busy", g);
      } else if (from.equals(this.asking) && this.refused == null && !this.unsure) {
         // Both asked at once: one of the two games is played, the same one on both phones.
         if (g.compareTo(this.askId) < 0) {
            this.asking = null;
            this.leave();
            this.start(from, g, sport, seed, false);
            this.send(from, "yes", g);
         }
      } else {
         if (this.asker == null || !g.equals(this.askerId)) {
            this.asker = from;
            this.askerId = g;
            this.askerSport = sport;
            this.askerSeed = seed;
            this.askerPing = ms;
            if (from.equals(this.asking)) {
               // The player was still thinking about it: now it is the friend who asks.
               this.asking = null;
            }

            this.revision++;
            if (this.now - this.notedAt > 8000L) {
               this.notedAt = this.now;
               this.note(from, "Wants to play " + sport.label + " with you");
            }
         }

         this.askedAt = this.now;
         this.send(from, "ring", g);
      }
   }
}
