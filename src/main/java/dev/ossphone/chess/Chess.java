package dev.ossphone.chess;

import com.google.gson.JsonObject;
import dev.ossphone.pool.Pool;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.LongSupplier;

/**
 * The game that is on, and asking a friend for one. The two phones tell each other how far the game is and the last move,
 * again and again; each checks the other's moves by the rules. Used by the phone's drawing thread and the game's.
 */
public final class Chess {
   public enum Sound { MOVE, TAKE, CHECK, WIN, LOSE, DRAW }

   private static final long HERE_MS = 3000L;
   private static final long REACH_MS = 4000L;
   private static final long AWAY_MS = 12_000L;
   private static final long GIVE_UP_MS = 90_000L;
   /** The bot answers no sooner than this, so that the player sees both moves. */
   private static final long PAUSE_MS = 650L;

   private record Mail(UUID from, JsonObject d) {
   }

   private final Pool.Line line;
   private final LongSupplier clock;
   private final Random random = new Random();
   private final Queue<Mail> mail = new ConcurrentLinkedQueue<>();
   private final Queue<String[]> notes = new ArrayDeque<>();
   private java.util.function.Consumer<Sound> ears = s -> {
   };
   private final List<Sound> heard = new ArrayList<>();
   private boolean ticking;
   private Match match;
   // The bot.
   private boolean thinking;
   private int thought = -1;
   private int thoughtFor;
   private long playedAt;
   // The friend who plays.
   private UUID friend;
   private String id;
   private boolean gone;
   private long heardAt;
   private long hereAt;
   private long reachAt;
   // Asking somebody.
   private UUID asking;
   private String askId;
   private long askAt;
   private long linkedAt;
   private boolean ringing;
   private String refused;
   // Being asked.
   private UUID asker;
   private String askerId;
   private long askedAt;
   private String declined = "";
   private long notedAt;
   private long now;
   private int revision;

   public Chess(Pool.Line line) {
      this(line, System::currentTimeMillis);
   }

   Chess(Pool.Line line, LongSupplier clock) {
      this.line = line;
      this.clock = clock;
   }

   public synchronized void listen(java.util.function.Consumer<Sound> ears) {
      this.ears = ears;
   }

   // ------------------------------------------------------------ for the app

   public synchronized Match match() {
      return this.match;
   }

   public synchronized void playBot(int level, boolean white) {
      this.leave();
      this.match = new Match(null, level, white);
      this.playedAt = this.clock.getAsLong();
      this.revision++;
   }

   /** Ends the game that is on. */
   public synchronized void leave() {
      if (this.friend != null && !this.gone) {
         this.send(this.friend, "bye", this.id);
      }

      this.friend = null;
      this.match = null;
      this.gone = false;
      this.thinking = false;
      this.thought = -1;
      this.revision++;
   }

   /** The player moves; false if that is not allowed now. */
   public synchronized boolean play(int move) {
      if (this.match == null || !this.match.mine() || this.gone || java.util.Arrays.stream(this.match.board.moves()).noneMatch(m -> m == move)) {
         return false;
      }

      this.move(move);
      if (this.friend != null) {
         this.here();
      }

      return true;
   }

   /** What the other side does is only heard while the player looks at the board. */
   private void hear(Sound s) {
      if (this.ticking) {
         this.heard.add(s);
      } else {
         this.ears.accept(s);
      }
   }

   private void move(int move) {
      boolean take = this.match.board.takes(move) != 0;
      this.match.play(move);
      this.playedAt = this.clock.getAsLong();
      this.revision++;
      this.hear(switch (this.match.end) {
         case WON -> Sound.WIN;
         case LOST -> Sound.LOSE;
         case DRAW -> Sound.DRAW;
         default -> this.match.board.check() ? Sound.CHECK : take ? Sound.TAKE : Sound.MOVE;
      });
   }

   public synchronized void giveUp() {
      if (this.match != null && this.match.end == Match.End.NONE && !this.gone) {
         this.match.over(false, "You gave up");
         this.revision++;
         this.hear(Sound.LOSE);
         if (this.friend != null) {
            this.here();
         }
      }
   }

   /** Only against the bot. */
   public synchronized boolean canTakeBack() {
      return this.match != null && this.friend == null && this.match.count() >= (this.match.white ? 1 : 2);
   }

   public synchronized void takeBack() {
      if (this.canTakeBack() && this.match.takeBack()) {
         this.thinking = false;
         this.thought = -1;
         this.revision++;
      }
   }

   public synchronized void playAgain() {
      if (this.match == null || this.match.end == Match.End.NONE) {
         return;
      }

      if (this.friend == null) {
         this.match.next();
         this.playedAt = this.clock.getAsLong();
      } else {
         this.match.again[0] = true;
         this.here();
         this.maybeNext();
      }

      this.revision++;
   }

   /** Who wants another game: 1 the player, 2 the friend, 3 both. */
   public synchronized int again() {
      return this.match == null ? 0 : (this.match.again[0] ? 1 : 0) + (this.match.again[1] ? 2 : 0);
   }

   public synchronized void ask(UUID who) {
      this.stopAsking();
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

   /** How that goes. */
   public synchronized String askingNote() {
      return this.refused != null ? this.refused : this.ringing ? "Waiting for an answer" : this.linkedAt == 0L ? "Looking for their phone" : "Asking";
   }

   public synchronized boolean askingOver() {
      return this.refused != null;
   }

   /** Who wants to play, or null. */
   public synchronized String askerName() {
      return this.asker == null ? null : this.line.name(this.asker);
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
         this.start(from, this.askerId, false);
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

   // ------------------------------------------------------------ every tick

   /** Something came from a friend's phone (any thread). */
   public void onData(UUID from, JsonObject d) {
      if (this.mail.size() < 200) {
         this.mail.add(new Mail(from, d));
      }
   }

   /** Many times a second, also while the phone is away. */
   public void tick() {
      List<String[]> say = new ArrayList<>();
      List<Sound> sounds;
      java.util.function.Consumer<Sound> to;
      synchronized (this) {
         this.ticking = true;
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

         this.playOn();
         this.botOn();
         say.addAll(this.notes);
         this.notes.clear();
         sounds = List.copyOf(this.heard);
         this.heard.clear();
         to = this.ears;
         this.ticking = false;
      }

      if (say.isEmpty() && sounds.isEmpty()) {
         return;
      }

      if (this.line.watching()) {
         sounds.forEach(to);
      } else {
         say.forEach(n -> this.line.notify(n[0], n[1]));
      }
   }

   private void botOn() {
      Match m = this.match;
      if (m == null || !m.bot() || m.end != Match.End.NONE || m.mine()) {
         return;
      }

      if (this.thought >= 0 && this.thoughtFor == m.count()) {
         if (this.now - this.playedAt >= PAUSE_MS) {
            int move = this.thought;
            this.thought = -1;
            this.thinking = false;
            this.move(move);
         }
      } else if (!this.thinking) {
         this.thinking = true;
         int count = m.count();
         Board board = new Board(m.board);
         java.util.Set<Long> seen = m.seen();
         Thread t = new Thread(() -> {
            int move = Bot.think(board, seen, m.level, this.random);
            synchronized (this) {
               // Unless the game went another way meanwhile.
               if (this.match == m && this.thinking && m.count() == count && m.board.key() == board.key()) {
                  this.thought = move;
                  this.thoughtFor = count;
               }
            }
         }, "ossphone-chess");
         t.setDaemon(true);
         t.setPriority(Thread.MIN_PRIORITY);
         t.start();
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
         this.send(this.asking, "invite", this.askId);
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
      } else if (this.now - this.hereAt > HERE_MS) {
         this.here();
      }
   }

   // ------------------------------------------------------------ between the phones

   /** Everything the other phone needs to go on, even if something got lost before. */
   private void here() {
      Match m = this.match;
      this.hereAt = this.now;
      JsonObject d = new JsonObject();
      d.addProperty("k", "chess");
      d.addProperty("a", "here");
      d.addProperty("g", this.id);
      d.addProperty("r", m.round);
      d.addProperty("n", m.count());
      d.addProperty("m", m.last() < 0 ? "" : Board.write(m.last()));
      d.addProperty("up", m.end == Match.End.LOST && m.why.equals("You gave up"));
      d.addProperty("again", m.again[0]);
      this.line.send(this.friend, d);
   }

   private void start(UUID with, String id, boolean white) {
      this.friend = with;
      this.id = id;
      this.gone = false;
      this.heardAt = this.now = this.clock.getAsLong();
      this.hereAt = 0L;
      this.match = new Match(this.line.name(with), 0, white);
      this.revision++;
   }

   /** Both want another game. */
   private void maybeNext() {
      Match m = this.match;
      if (m.end != Match.End.NONE && m.again[0] && m.again[1]) {
         m.next();
         this.here();
      }
   }

   private void send(UUID to, String what, String id) {
      JsonObject d = new JsonObject();
      d.addProperty("k", "chess");
      d.addProperty("a", what);
      d.addProperty("g", id);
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
         this.invited(from, g);
         return;
      }

      if (from.equals(this.asking) && g.equals(this.askId)) {
         switch (what) {
            case "ring" -> this.ringing = true;
            // A phone that is in the game already has said yes, even if that got lost.
            case "yes", "here" -> {
               UUID with = this.asking;
               this.asking = null;
               this.leave();
               this.start(with, g, true);
               this.note(from, "Let's play Chess");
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
      if (what.equals("bye")) {
         this.gone = true;
      } else if (what.equals("here")) {
         this.hear(from, d);
      }

      this.revision++;
   }

   private void hear(UUID from, JsonObject d) {
      Match m = this.match;
      int round = d.get("r").getAsInt();
      int n = d.get("n").getAsInt();
      if (round == m.round + 1 && m.again[0]) {
         // They heard of it first that both want another game.
         m.next();
      }

      if (round == m.round && d.get("up").getAsBoolean() && m.end == Match.End.NONE && n <= m.count()) {
         // Also if a move of ours was still on its way when they gave up.
         m.over(true, dev.ossphone.os.Lang.f("{} gave up", m.friend));
         this.hear(Sound.WIN);
         this.note(from, "Gave up: you win at Chess");
      }

      if (round == m.round && d.get("again").getAsBoolean() && m.end != Match.End.NONE) {
         m.again[1] = true;
         this.maybeNext();
         return;
      }

      if (round < m.round || round == m.round && n < m.count()) {
         // They missed something.
         if (this.now - this.hereAt > 300L) {
            this.here();
         }

         return;
      }

      if (round != m.round) {
         return;
      }

      if (n == m.count() + 1 && m.end == Match.End.NONE && !m.mine()) {
         int move = m.board.read(d.get("m").getAsString());
         if (move >= 0) {
            this.move(move);
            this.note(from, m.end == Match.End.NONE ? m.board.check() ? "Check! Your turn in Chess" : "Your turn in Chess" : m.end == Match.End.LOST ? "Won the game of Chess" : "Your game of Chess is a draw");
            this.here();
         }
      }

   }

   private void invited(UUID from, String g) {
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
            this.start(from, g, false);
            this.send(from, "yes", g);
         }
      } else {
         if (this.asker == null || !g.equals(this.askerId)) {
            this.asker = from;
            this.askerId = g;
            this.revision++;
            if (this.now - this.notedAt > 8000L) {
               this.notedAt = this.now;
               this.note(from, "Wants to play Chess with you");
            }
         }

         this.askedAt = this.now;
         this.send(from, "ring", g);
      }
   }
}
