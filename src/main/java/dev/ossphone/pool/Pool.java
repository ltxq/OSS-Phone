package dev.ossphone.pool;

import com.google.gson.JsonObject;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.LongSupplier;

/**
 * The game that is on, and asking a friend for one. Between two phones goes who shoots how; both work the shot out,
 * and the one who played it says how the table looks afterwards. Used by the phone's drawing thread and the game's.
 */
public final class Pool {
   /** The way to friends' phones. */
   public interface Line {
      void send(UUID to, JsonObject d);

      /** The same for what is old a moment later: it may get lost or overtaken, but nothing waits for it. */
      default void quick(UUID to, JsonObject d) {
         this.send(to, d);
      }

      /** Their phone is there and has shown that it is theirs. */
      boolean linked(UUID id);

      void reach(UUID id);

      /** The id a contact has now. */
      UUID now(UUID id);

      String name(UUID id);

      /** Says something outside the app; not called while the pool is locked. */
      void notify(String title, String body);

      /** The player is looking at the app. Not called while the pool is locked. */
      boolean watching();
   }

   private static final long HERE_MS = 3000L;
   private static final long REACH_MS = 4000L;
   private static final long AIM_MS = 90L;
   private static final long AWAY_MS = 12_000L;
   private static final long GIVE_UP_MS = 90_000L;

   private record Mail(UUID from, JsonObject d) {
   }

   private final Line line;
   private final LongSupplier clock;
   private final Queue<Mail> mail = new ConcurrentLinkedQueue<>();
   private final Queue<String[]> notes = new ArrayDeque<>();
   private Game game;
   private Table.Ears ears = (s, f) -> {
   };
   // The friend who plays.
   private UUID friend;
   private String id;
   private boolean host;
   private boolean gone;
   private long heardAt;
   private long hereAt;
   private long reachAt;
   private long aimAt;
   private String aimed = "";
   // Asking somebody.
   private UUID asking;
   private String askId;
   private Mode askMode = Mode.EIGHT;
   private long askAt;
   private long linkedAt;
   private boolean ringing;
   private String refused;
   // Being asked.
   private UUID asker;
   private String askerId;
   private Mode askerMode = Mode.EIGHT;
   private long askedAt;
   private String declined = "";
   private long notedAt;
   private long now;
   private long drawnAt;
   private long seenAt;
   private long timeAt;
   private long lastNanos;
   private int revision;

   public Pool(Line line) {
      this(line, System::currentTimeMillis);
   }

   Pool(Line line, LongSupplier clock) {
      this.line = line;
      this.clock = clock;
   }

   public synchronized void listen(Table.Ears ears) {
      this.ears = ears;
      if (this.game != null) {
         this.game.ears = ears;
      }
   }

   // ------------------------------------------------------------ for the app

   public synchronized Game game() {
      return this.game;
   }

   /** Against the bot, or alone where the game is for one. */
   public synchronized void play(Mode mode, int level) {
      this.begin(mode, level, null);
   }

   /** The coach shows how it is done. */
   public synchronized void learn(Lesson lesson) {
      this.begin(lesson.mode, 1, lesson);
   }

   public synchronized void playBot(int level) {
      this.begin(Mode.EIGHT, level, null);
   }

   private void begin(Mode mode, int level, Lesson lesson) {
      this.leave();
      this.game = new Game(0, null, level, mode, lesson);
      this.game.ears = this.ears;
      this.game.next();
      this.revision++;
   }

   /** Ends the game that is on. */
   public synchronized void leave() {
      if (this.friend != null && !this.gone) {
         this.send(this.friend, "bye", this.id);
      }

      this.friend = null;
      this.game = null;
      this.gone = false;
      this.revision++;
   }

   public synchronized void ask(UUID who) {
      this.ask(who, Mode.EIGHT);
   }

   public synchronized void ask(UUID who, Mode mode) {
      this.stopAsking();
      this.askMode = mode;
      this.asking = this.line.now(who);
      this.askId = UUID.randomUUID().toString();
      this.now = this.askAt = this.clock.getAsLong();
      this.linkedAt = 0L;
      this.reachAt = 0L;
      this.hereAt = 0L;
      this.ringing = false;
      this.refused = null;
      this.revision++;
   }

   public synchronized void stopAsking() {
      if (this.asking != null && this.refused == null) {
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

   /** How that goes. */
   public synchronized String askingNote() {
      if (this.refused != null) {
         return this.refused;
      }

      return this.ringing ? "Waiting for an answer" : this.linkedAt == 0L ? "Looking for their phone" : "Asking";
   }

   public synchronized boolean askingOver() {
      return this.refused != null;
   }

   /** Who wants to play, or null. */
   public synchronized String askerName() {
      return this.asker == null ? null : this.line.name(this.asker);
   }

   /** Which game they want to play. */
   public synchronized Mode askerMode() {
      return this.askerMode;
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
         this.start(from, this.askerId, false, this.askerMode);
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

   /** The game has not begun yet: the friend's phone puts the balls up. */
   public synchronized boolean starting() {
      return this.friend != null && this.game.round == 0;
   }

   public synchronized void playAgain() {
      if (this.game == null) {
         return;
      }

      if (this.friend == null) {
         this.game.next();
      } else {
         this.game.again[this.game.me] = true;
         this.here();
         this.maybeNext();
      }

      this.revision++;
   }

   /** Who wants another game: 1 the player, 2 the friend, 3 both. */
   public synchronized int again() {
      Game g = this.game;
      return g == null ? 0 : (g.again[g.me] ? 1 : 0) + (g.again[1 - g.me] ? 2 : 0);
   }

   public synchronized void shoot() {
      if (this.game != null && this.game.mine() && !this.gone) {
         if (this.friend != null) {
            this.send("shot", this.game.shot());
         }

         this.game.shoot();
      }
   }

   /** Called for every picture: goes on by the time that has passed. */
   public synchronized void draw() {
      long nanos = System.nanoTime();
      double dt = this.lastNanos == 0L ? 0.0 : Math.min(0.05, (nanos - this.lastNanos) / 1.0E9);
      this.lastNanos = nanos;
      this.now = this.drawnAt = this.clock.getAsLong();
      if (this.game != null) {
         this.game.advance(dt);
      }
   }

   public synchronized int stateHash() {
      this.seenAt = this.clock.getAsLong();
      int h = this.revision;
      Game g = this.game;
      if (g != null) {
         h = 31 * h + (g.timed() ? (int)(g.left * 5.0) : 0) + (g.mode.solo() ? (int)(g.elapsed * 10.0) : 0) + (g.lesson == null ? 0 : g.lesson.hash());
         h = 31 * h + (g.moving() ? (int)(System.nanoTime() / 8_000_000L) : 0);
         h = 31 * h + Double.hashCode(g.aim) + Double.hashCode(g.power) * 7 + Double.hashCode(g.spinX) * 11 + Double.hashCode(g.spinY) * 13;
         h = 31 * h + Double.hashCode(g.balls.get(0).x) + Double.hashCode(g.balls.get(0).y) * 3 + g.phase.ordinal() + g.moves * 17;
      }

      return h * 2 + (this.friendAway() ? 1 : 0);
   }

   // ------------------------------------------------------------ between the phones

   /** Something came from a friend's phone (any thread). */
   public void onData(UUID from, JsonObject d) {
      if (this.mail.size() < 200) {
         this.mail.add(new Mail(from, d));
      }
   }

   /** Many times a second, also while the phone is away. */
   public void tick() {
      List<String[]> say = new ArrayList<>();
      synchronized (this) {
         this.now = this.clock.getAsLong();
         for (Mail m = this.mail.poll(); m != null; m = this.mail.poll()) {
            try {
               this.read(m.from, m.d);
            } catch (RuntimeException e) {
               // Not from this app, or a version that is not known here.
            }
         }

         if (this.game != null && this.now - this.drawnAt > 600L) {
            this.game.finish();
         }

         this.timeOn();
         this.askOn();
         if (this.asker != null && this.now - this.askedAt > 10_000L) {
            this.asker = null;
            this.revision++;
         }

         this.playOn();
         say.addAll(this.notes);
         this.notes.clear();
      }

      if (!say.isEmpty() && !this.line.watching()) {
         say.forEach(n -> this.line.notify(n[0], n[1]));
      }
   }

   /** Against the bot the time stands still while nobody looks, and with a friend while their phone is not there. */
   private void timeOn() {
      double dt = Math.max(0.0, Math.min(1.0, (this.now - this.timeAt) / 1000.0));
      this.timeAt = this.now;
      if (this.game == null || this.gone) {
         return;
      }

      if (this.friend == null ? this.now - this.seenAt < 600L : !this.friendAway() && this.line.linked(this.friend)) {
         int turn = this.game.turn;
         this.game.pass(dt);
         if (this.game.turn != turn) {
            this.revision++;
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

      if (this.now - this.hereAt > HERE_MS) {
         this.hereAt = this.now;
         JsonObject d = new JsonObject();
         d.addProperty("k", "pool");
         d.addProperty("a", "invite");
         d.addProperty("g", this.askId);
         d.addProperty("mode", this.askMode.name());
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

   private void playOn() {
      if (this.friend == null || this.gone) {
         return;
      }

      if (!this.line.linked(this.friend)) {
         if (this.now - this.reachAt > REACH_MS) {
            this.reachAt = this.now;
            this.line.reach(this.friend);
         }

         return;
      }

      if (this.now - this.hereAt > HERE_MS) {
         this.here();
      }

      if (this.game.mine() && this.now - this.aimAt > AIM_MS) {
         JsonObject d = this.game.aiming();
         String s = d.toString();
         if (!s.equals(this.aimed)) {
            this.aimAt = this.now;
            this.aimed = s;
            this.send("aim", d);
         }
      }
   }

   private void here() {
      this.hereAt = this.now;
      JsonObject d = new JsonObject();
      d.addProperty("n", this.game.moves);
      d.addProperty("again", this.game.again[this.game.me]);
      d.addProperty("timed", true);
      this.send("here", d);
   }

   private void start(UUID with, String id, boolean host, Mode mode) {
      this.friend = with;
      this.id = id;
      this.host = host;
      this.gone = false;
      this.heardAt = this.now;
      this.hereAt = 0L;
      this.game = new Game(host ? 0 : 1, this.line.name(with), 0, mode, null);
      this.game.ears = this.ears;
      this.game.settled = () -> this.send("state", this.game.state());
      if (host) {
         this.game.next();
         this.game.settled.run();
      } else {
         this.game.phase = Game.Phase.WAIT;
      }

      this.revision++;
   }

   /** Both want another game. */
   private void maybeNext() {
      Game g = this.game;
      if (this.host && g.phase == Game.Phase.OVER && g.again[0] && g.again[1]) {
         g.next();
         g.settled.run();
      }
   }

   private void send(String what, JsonObject d) {
      d.addProperty("k", "pool");
      d.addProperty("a", what);
      d.addProperty("g", this.id);
      this.line.send(this.friend, d);
   }

   private void send(UUID to, String what, String id) {
      JsonObject d = new JsonObject();
      d.addProperty("k", "pool");
      d.addProperty("a", what);
      d.addProperty("g", id);
      // This phone knows all the games, older ones only eight-ball.
      d.addProperty("modes", true);
      this.line.send(to, d);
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
         this.invited(from, g, d.has("mode") ? Mode.of(d.get("mode").getAsString()) : Mode.EIGHT);
         return;
      }

      if (from.equals(this.asking) && g.equals(this.askId)) {
         switch (what) {
            case "ring" -> {
               this.ringing = true;
               if (this.askMode != Mode.EIGHT && !d.has("modes")) {
                  // An older phone would put up a table for eight-ball.
                  this.send(from, "bye", this.askId);
                  this.refuse(this.line.name(from) + " needs a newer OSS Phone for " + this.askMode.label);
               }
            }
            case "yes" -> {
               UUID with = this.asking;
               this.asking = null;
               this.leave();
               this.start(with, g, true, d.has("modes") ? this.askMode : Mode.EIGHT);
               this.note(from, "Let's play " + this.game.mode.label);
            }
            case "no" -> this.refuse(dev.ossphone.os.Lang.f("{} can't play now", this.line.name(from)));
            case "busy" -> this.refuse(dev.ossphone.os.Lang.f("{} is in a game", this.line.name(from)));
         }

         this.revision++;
         return;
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
      Game game = this.game;
      switch (what) {
         case "bye" -> this.gone = true;
         case "aim" -> game.takeAim(d);
         case "shot" -> game.takeShot(d);
         case "state" -> {
            int round = game.round;
            if (game.take(d) && (game.mine() || game.phase == Game.Phase.OVER && game.round == round)) {
               this.note(from, game.mine() ? "Your turn in " + game.mode.label : game.winner == game.me ? "You win" : "Won the game of " + game.mode.label);
            }
         }
         case "here" -> {
            game.friendTimed = d.has("timed") && d.get("timed").getAsBoolean();
            boolean again = d.get("again").getAsBoolean();
            if (game.phase == Game.Phase.OVER && again != game.again[1 - game.me] && d.get("n").getAsInt() == game.moves) {
               game.again[1 - game.me] = again;
               this.maybeNext();
            }

            // They missed something: a phone that was off, or a link that broke.
            if (d.get("n").getAsInt() < game.moves) {
               this.send("state", game.state());
            }
         }
      }

      this.revision++;
   }

   private void invited(UUID from, String g, Mode mode) {
      if (from.equals(this.friend) && g.equals(this.id)) {
         // The answer got lost.
         this.send(from, "yes", g);
      } else if (g.equals(this.declined)) {
         this.send(from, "no", g);
      } else if (this.friend != null && !this.gone && !this.friendAway() && !from.equals(this.friend) || this.asker != null && !from.equals(this.asker)) {
         this.send(from, "busy", g);
      } else if (from.equals(this.asking) && this.refused == null) {
         // Both asked at once: one of the two games is played, the same one on both phones.
         if (g.compareTo(this.askId) < 0) {
            this.asking = null;
            this.leave();
            this.start(from, g, false, mode);
            this.send(from, "yes", g);
         }
      } else {
         if (this.asker == null || !g.equals(this.askerId)) {
            this.asker = from;
            this.askerId = g;
            this.askerMode = mode;
            this.revision++;
            if (this.now - this.notedAt > 8000L) {
               this.notedAt = this.now;
               this.note(from, "Wants to play " + mode.label + " with you");
            }
         }

         this.askedAt = this.now;
         this.send(from, "ring", g);
      }
   }
}
