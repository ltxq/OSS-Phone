package dev.ossphone.pool;

import dev.ossphone.os.Lang;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** A game with the cue between two, or alone against the clock: whose turn it is, who plays what, and what a shot led to. */
public final class Game {
   public enum Kind { SOLID, STRIPE, EIGHT }

   /** WAIT: the balls lie still and the friend's phone has yet to say how it goes on. */
   public enum Phase { AIM, ROLL, WAIT, OVER }

   private static final String[] FOULS = {null, "Cue ball in the pocket", "No ball hit", "Wrong ball first", "No cushion hit", "Out of time", "Hit the other cue ball", "Wrong ball potted"};
   private static final int LATE = 5;
   /** How long a turn may take, in seconds. */
   public static final double LIMIT = 30.0;
   private static final double BREAK = 1.4;

   /** Which of the two is the player of this phone. */
   public final int me;
   /** Null: against the bot. */
   public final String friend;
   public final int level;
   public final Mode mode;
   /** Points in this game. */
   public final int[] score = new int[2];
   /** Snooker: a red was potted, now any colour. */
   public boolean colour;
   /** Speed run: seconds since the first shot, and what fouls cost. */
   public double elapsed;
   /** The coach's lesson that is played here, or null. */
   public final Lesson lesson;
   /** Balls by number. */
   final List<Ball> balls = new ArrayList<>();
   public Phase phase = Phase.AIM;
   public int turn;
   final Kind[] group = new Kind[2];
   /** The white ball may be put anywhere (at the break: behind the line). */
   public boolean hand;
   public boolean broken;
   public int winner = -1;
   public final int[] wins = new int[2];
   /** Counts everything that was settled, and the games. */
   int moves;
   int round;
   final boolean[] again = new boolean[2];
   // The shot being prepared.
   public double aim = -Math.PI / 2;
   public double power;
   public double spinX;
   public double spinY;
   // Seconds since the game began, for what moves on the screen.
   public double clock;
   public double hitAt = -9.0;
   public String said = "";
   public String saidMore = "";
   public double saidAt = -9.0;
   /** What is left of this turn, in seconds. */
   public double left = LIMIT;
   /** The friend's phone keeps to the time too (older ones do not know of it). */
   boolean friendTimed;
   private double rest;
   private Table.Shot shot;
   private JsonObject later;
   /** Thinks about the bot's next shot; and that shot, once it is being played. */
   private Bot bot;
   private Bot.Plan playing;
   private double thinkAt;
   private double planAt;
   private double aimFrom;
   private double aimBy;
   /** Called when a shot of this phone's player has been settled. */
   Runnable settled = () -> {
   };
   Table.Ears ears = (s, f) -> {
   };

   Game(int me, String friend, int level) {
      this(me, friend, level, Mode.EIGHT, null);
   }

   Game(int me, String friend, int level, Mode mode, Lesson lesson) {
      this.mode = mode;
      this.lesson = lesson;
      this.me = me;
      this.friend = friend;
      this.level = level;
      for (int n = 0; n < 16; n++) {
         this.balls.add(new Ball(n));
      }

      this.rack();
   }

   // ------------------------------------------------------------ what is so

   public static Kind kind(int n) {
      return n == 8 ? Kind.EIGHT : n < 8 ? Kind.SOLID : Kind.STRIPE;
   }

   public boolean bot() {
      return this.friend == null;
   }

   /** It is on this phone's player to aim and shoot. */
   public boolean mine() {
      return this.phase == Phase.AIM && this.turn == this.me;
   }

   /** The time runs for the one whose turn it is. The bot is quick by itself. */
   public boolean timed() {
      return this.phase == Phase.AIM && !this.mode.solo() && this.lesson == null && (this.turn == this.me || this.friendTimed);
   }

   public String name(int player) {
      return player == this.me ? "You" : this.friend == null ? "Bot" : this.friend;
   }

   /** What somebody still has to pot: 7 places, 0 where a ball is gone; {8} at the end; null while it is open. */
   public int[] left(int player) {
      if (this.mode != Mode.EIGHT) {
         // Only for the one who plays: what comes next.
         boolean any = this.mode == Mode.SNOOKER && this.colour;
         return player != this.turn || !this.mode.pockets ? new int[0] : this.balls.stream().filter(b -> b.n > (any ? 6 : 0) && !b.out).limit(7).mapToInt(b -> this.mode.face(b.n, this.turn)).toArray();
      }

      Kind k = this.group[player];
      if (k == null) {
         return null;
      }

      int[] l = new int[7];
      boolean any = false;
      for (int i = 0; i < 7; i++) {
         Ball b = this.balls.get((k == Kind.SOLID ? 1 : 9) + i);
         l[i] = b.out ? 0 : b.n;
         any |= !b.out;
      }

      return any ? l : new int[]{8};
   }

   public List<Ball> balls() {
      return this.balls;
   }

   /** The one whose turn it is may hit this ball first. */
   public boolean allowed(Ball b) {
      return this.legal(this.turn).contains(b);
   }

   /** The balls that may be hit first. */
   List<Ball> legal(int player) {
      return Rules.legal(this.want(player), this.balls, List.of());
   }

   Rules.Want want(int player) {
      return new Rules.Want(this.mode, this.group[player], this.colour);
   }

   static List<Ball> legal(List<Ball> balls, Kind own) {
      List<Ball> l = new ArrayList<>();
      for (Ball b : balls) {
         if (!b.out && b.n != 0 && b.n != 8 && (own == null || kind(b.n) == own)) {
            l.add(b);
         }
      }

      if (l.isEmpty() && !balls.get(8).out) {
         l.add(balls.get(8));
      }

      return l;
   }

   boolean moving() {
      return this.phase == Phase.ROLL || this.phase == Phase.AIM && this.bot() && !this.mine() || this.clock - this.saidAt < 2.2
         || this.balls.stream().anyMatch(b -> b.out && b.gone < 1.0);
   }

   // ------------------------------------------------------------ playing

   /** The turn's time goes on. Each phone keeps the time of its own player; that of the friend is only shown. */
   void pass(double dt) {
      if (this.mode.solo() && this.broken && (this.phase == Phase.AIM || this.phase == Phase.ROLL)) {
         this.elapsed += dt;
      }

      if (!this.timed()) {
         return;
      }

      double was = this.left;
      this.left = Math.max(0.0, was - dt);
      if (this.mine()) {
         if (this.left <= 0.0) {
            this.late();
         } else if (this.left < 5.0 && Math.ceil(this.left) < Math.ceil(was)) {
            this.ears.hear(Table.Sound.TICK, 1.0);
         }
      }
   }

   /** Out of time: the other one goes on, with the white ball in hand. */
   private void late() {
      int p = this.turn;
      this.hand = this.mode.smash();
      this.colour = false;
      this.turn = 1 - p;
      this.changeCue(p);
      this.prepare();
      this.tell(p, this.group[p], LATE);
      this.done(p);
   }

   /** The next game: the one who did not break the last one breaks. */
   void next() {
      this.turn = this.mode.solo() || this.lesson != null ? 0 : this.round % 2;
      this.round++;
      this.moves++;
      this.rack();
      this.begin();
   }

   private void begin() {
      this.phase = Phase.AIM;
      this.winner = -1;
      this.broken = false;
      this.hand = this.mode.pockets && !this.mode.solo();
      this.score[0] = this.score[1] = 0;
      this.colour = false;
      this.elapsed = 0.0;
      this.group[0] = this.group[1] = null;
      this.again[0] = this.again[1] = false;
      this.aim = -Math.PI / 2;
      this.power = this.spinX = this.spinY = 0.0;
      this.bot = null;
      this.playing = null;
      this.left = LIMIT;
      this.thinkAt = this.clock;
      if (this.lesson != null) {
         this.lesson.set(this);
      } else if (this.mode.solo()) {
         this.aimAtNearest();
         this.say("Clear the table", "The clock starts with your first shot");
      } else if (this.mode.smash()) {
         this.say(this.turn == this.me ? "You break" : this.name(this.turn) + " breaks", "");
      } else {
         this.aimAtNearest();
         this.say(this.turn == this.me ? "You begin" : this.name(this.turn) + " begins", this.mode.target > 0 ? "First to " + this.mode.target : "");
      }
   }

   /** Only these balls, in rows from the front. */
   private void rows(int... order) {
      int k = 0;
      double y = Table.H * 0.27;
      int[] wide = {1, 2, 3, 2, 1};
      for (int row = 0; row < 5; row++) {
         for (int c = 0; c < wide[row]; c++) {
            this.balls.get(order[k++]).put(Table.W / 2 + (c - (wide[row] - 1) / 2.0) * (2 * Table.R + 0.3) + Math.random() * 0.1, y - row * (Table.R * 1.735 + 0.2));
         }
      }
   }

   /** Off the table, and never seen going. */
   void clear() {
      for (Ball b : this.balls) {
         b.stop();
         b.out = true;
         b.gone = 1.0;
         b.hole = null;
      }
   }

   private void rackOther() {
      this.clear();
      Ball white = this.balls.get(0);
      switch (this.mode) {
         case NINE -> {
            List<Integer> mix = new ArrayList<>(List.of(2, 3, 4, 5, 6, 7, 8));
            Collections.shuffle(mix);
            white.put(Table.W / 2, Table.H * 0.76);
            this.rows(1, mix.get(0), mix.get(1), mix.get(2), 9, mix.get(3), mix.get(4), mix.get(5), mix.get(6));
         }
         case SPEED -> {
            white.put(Table.W / 2, Table.H * 0.76);
            int count = new int[]{5, 9, 15}[Math.max(0, Math.min(2, this.level))];
            for (int n = 1; n <= count; n++) {
               for (int i = 0; i < 400; i++) {
                  double x = 30.0 + Math.random() * (Table.W - 60.0);
                  double y = 34.0 + Math.random() * (Table.H - 68.0);
                  int own = n;
                  // Not too close to each other, nor to the white one.
                  if (this.balls.stream().allMatch(b -> b.out || Math.hypot(b.x - x, b.y - y) > (own > 9 ? 30.0 : 44.0)) || i == 399) {
                     this.balls.get(n).put(x, y);
                     Table.free(this.balls, this.balls.get(n));
                     break;
                  }
               }
            }
         }
         case SNOOKER -> {
            white.put(Table.W / 2 + 28.0, Table.LINE + 26.0);
            for (int n = 7; n <= 12; n++) {
               double[] s = Rules.spot(n);
               this.balls.get(n).put(s[0], s[1]);
            }

            int n = 1;
            for (int row = 0; row < 3; row++) {
               for (int c = 0; c <= row; c++) {
                  this.balls.get(n++).put(Table.W / 2 + (c - row / 2.0) * (2 * Table.R + 0.3), Table.H * 0.25 - 2 * Table.R - 2.0 - row * (Table.R * 1.735 + 0.2));
               }
            }
         }
         case FOUR -> {
            white.put(Table.W / 2 - 62.0, Table.H * 0.8);
            this.balls.get(1).put(Table.W / 2 + 62.0, Table.H * 0.2);
            this.balls.get(2).put(Table.W / 2, Table.H * 0.3);
            this.balls.get(3).put(Table.W / 2, Table.H * 0.66);
         }
         default -> {
            white.put(Table.W / 2 - 62.0, Table.H * 0.76);
            this.balls.get(1).put(Table.W / 2, Table.H * 0.76);
            this.balls.get(2).put(Table.W / 2, Table.H * 0.24);
         }
      }
   }

   /** The turn has gone from {@code p} to the other one, who plays with the other cue ball: that is number 0 now. */
   private void changeCue(int p) {
      if (!this.mode.ownCue() || this.turn == p) {
         return;
      }

      Ball a = this.balls.get(0);
      Ball b = this.balls.get(1);
      double x = a.x;
      double y = a.y;
      double[] lie = a.lie;
      a.put(b.x, b.y);
      a.lie = b.lie;
      b.put(x, y);
      b.lie = lie;
      a.turned++;
      b.turned++;
   }

   private void rack() {
      if (this.mode != Mode.EIGHT) {
         this.rackOther();
         return;
      }

      List<Integer> mix = new ArrayList<>(List.of(1, 9, 2, 10, 3, 11, 4, 12, 5, 13, 6, 14, 7, 15));
      Collections.shuffle(mix);
      mix.add(4, 8);
      // One of each kind in the two back corners.
      if (kind(mix.get(10)) == kind(mix.get(14))) {
         for (int i = 0; i < 14; i++) {
            if (i != 4 && i != 10 && kind(mix.get(i)) != kind(mix.get(10))) {
               Collections.swap(mix, i, 14);
               break;
            }
         }
      }

      this.balls.get(0).put(Table.W / 2, Table.H * 0.76);
      int k = 0;
      for (int row = 0; row < 5; row++) {
         for (int c = 0; c <= row; c++) {
            this.balls.get(mix.get(k++)).put(Table.W / 2 + (c - row / 2.0) * (2 * Table.R + 0.3) + Math.random() * 0.1, Table.H * 0.27 - row * (Table.R * 1.735 + 0.2));
         }
      }
   }

   private void say(String text, String more) {
      this.said = text;
      this.saidMore = more;
      this.saidAt = this.clock;
   }

   /** Puts the white ball down, if it may be there. */
   public void place(double x, double y) {
      Ball c = this.balls.get(0);
      x = Math.max(Table.R, Math.min(Table.W - Table.R, x));
      y = Math.max(this.broken && this.mode != Mode.SNOOKER || this.lesson != null ? Table.R : Table.LINE, Math.min(Table.H - Table.R, y));
      if (this.hand && this.mine() && Table.fits(this.balls, x, y, c)) {
         c.x = x;
         c.y = y;
      }
   }

   /** Plays the shot that was prepared. */
   public void shoot() {
      this.shot = new Table.Shot(!this.mode.pockets);
      this.shot.ears = this.ears;
      this.power = Math.max(0.04, Math.min(1.0, this.power));
      Table.strike(this.balls.get(0), this.aim, this.power * (this.broken || !this.mode.smash() || this.lesson != null ? 1.0 : BREAK), this.spinX, this.spinY);
      this.ears.hear(Table.Sound.CUE, this.power);
      this.phase = Phase.ROLL;
      this.hitAt = this.clock;
      this.rest = 0.0;
      this.hand = false;
   }

   /** How a shot is judged: the number of the foul (0: none), and whether only the black ball was left to play. */
   record Verdict(int foul, boolean onEight) {
      static Verdict of(List<Ball> balls, Table.Shot e, Kind own, boolean isBreak) {
         boolean done = own != null;
         for (Ball b : balls) {
            done &= b.n == 0 || kind(b.n) != own || b.out && !e.potted.contains(b.n);
         }

         int foul = 0;
         if (e.potted.contains(0)) {
            foul = 1;
         } else if (e.first < 0) {
            foul = 2;
         } else if (own != null ? kind(e.first) != (done ? Kind.EIGHT : own) : !isBreak && e.first == 8) {
            foul = 3;
         } else if (!e.rail && e.potted.isEmpty()) {
            foul = 4;
         }

         return new Verdict(foul, done);
      }
   }

   /** As {@link #settle}, for everything but eight-ball. */
   private void settleOther() {
      int p = this.turn;
      Rules.Call v = Rules.judge(this.want(p), this.balls, this.shot);
      Ball white = this.balls.get(0);
      List<Integer> potted = this.shot.potted;
      this.score[p] = Math.max(0, this.score[p] + v.points());
      this.score[1 - p] += v.given();
      boolean wins = v.wins() || this.mode.target > 0 && this.score[p] >= this.mode.target;
      int winner = wins ? p : -1;
      boolean tie = false;
      if (this.mode == Mode.NINE && potted.contains(9) && !wins) {
         this.back(9, Table.W / 2, Table.H * 0.27);
      } else if (this.mode == Mode.SNOOKER) {
         boolean black = this.balls.stream().noneMatch(b -> b.n > 0 && b.n < 12 && !(b.out && !potted.contains(b.n)));
         if (this.colour || v.foul() != 0) {
            for (int n = 12; n > 6; n--) {
               if (potted.contains(n)) {
                  this.back(n, Rules.spot(n)[0], Rules.spot(n)[1]);
               }
            }
         }

         if (black && !this.colour && (v.foul() != 0 || v.points() > 0)) {
            tie = this.score[0] == this.score[1];
            winner = tie ? -1 : this.score[0] > this.score[1] ? 0 : 1;
            if (tie) {
               this.back(12, Rules.spot(12)[0], Rules.spot(12)[1]);
            }
         }
      }

      boolean again = v.again() && !tie;
      this.colour = this.mode == Mode.SNOOKER && again && potted.stream().allMatch(n -> n <= 6);
      this.hand = !this.mode.pockets ? false : this.mode == Mode.SNOOKER ? white.out || tie : v.foul() != 0;
      this.lastFoul = v.foul();
      this.lastGiven = v.given();
      if (this.mode.solo() && v.foul() != 0) {
         this.elapsed += PENALTY;
      }

      if (white.out) {
         white.put(Table.W / 2, Table.H * 0.78);
         Table.free(this.balls, white);
      }

      this.balls.forEach(Ball::stop);
      this.broken = true;
      if (winner >= 0) {
         this.over(winner);
         this.done(p);
         return;
      }

      this.turn = again || this.mode.solo() ? p : 1 - p;
      this.changeCue(p);
      this.phase = Phase.AIM;
      this.prepare();
      this.tell(p, null, v.foul());
      if (tie) {
         this.say("Level on points", "The black decides");
      }

      this.done(p);
   }

   private void back(int n, double x, double y) {
      Ball b = this.balls.get(n);
      b.put(x, y);
      Table.free(this.balls, b);
   }

   public static final double PENALTY = 10.0;
   private int lastGiven;

   private void settle() {
      if (this.lesson != null) {
         this.phase = Phase.AIM;
         this.broken = true;
         this.lesson.judge(this, this.shot);
         return;
      }

      if (this.mode != Mode.EIGHT) {
         this.settleOther();
         return;
      }

      int p = this.turn;
      Kind before = this.group[p];
      Verdict v = Verdict.of(this.balls, this.shot, this.group[p], !this.broken);
      List<Integer> potted = new ArrayList<>(this.shot.potted);
      boolean eight = potted.contains(8);
      potted.removeIf(n -> n == 0 || n == 8);
      if (eight && this.broken) {
         this.over(v.onEight && v.foul == 0 ? p : 1 - p);
         this.done(p);
         return;
      }

      if (eight) {
         // Gone with the break: it comes back.
         Ball b = this.balls.get(8);
         b.put(Table.W / 2, Table.H * 0.27);
         Table.free(this.balls, b);
      }

      boolean again = false;
      if (v.foul == 0 && !potted.isEmpty()) {
         if (this.group[p] == null && this.broken) {
            this.group[p] = kind(potted.get(0));
            this.group[1 - p] = this.group[p] == Kind.SOLID ? Kind.STRIPE : Kind.SOLID;
            again = true;
         } else {
            again = this.group[p] == null || potted.stream().anyMatch(n -> kind(n) == this.group[p]);
         }
      }

      if (this.balls.get(0).out) {
         Ball c = this.balls.get(0);
         c.put(Table.W / 2, Table.H * 0.76);
         Table.free(this.balls, c);
      }

      for (Ball b : this.balls) {
         b.stop();
      }

      this.hand = v.foul != 0;
      this.broken = true;
      this.turn = again ? p : 1 - p;
      this.phase = Phase.AIM;
      this.prepare();
      this.tell(p, before, v.foul);
      this.done(p);
   }

   /** After a shot: the one who played it says how it goes on, the other phone waits to hear it. */
   private void done(int shooter) {
      if (this.bot()) {
         return;
      }

      if (shooter == this.me) {
         this.moves++;
         this.settled.run();
      } else if (this.later != null) {
         JsonObject l = this.later;
         this.later = null;
         this.take(l);
      } else if (this.phase == Phase.AIM) {
         this.phase = Phase.WAIT;
      }
   }

   private void over(int winner) {
      this.winner = winner;
      this.wins[winner]++;
      this.phase = Phase.OVER;
      this.ears.hear(winner == this.me ? Table.Sound.WIN : Table.Sound.LOSE, 1.0);
   }

   void prepare() {
      this.power = this.spinX = this.spinY = 0.0;
      this.bot = null;
      this.playing = null;
      this.left = LIMIT;
      this.thinkAt = this.clock;
      this.aimAtNearest();
   }

   private void tell(int shooter, Kind before, int foul) {
      if (this.mode != Mode.EIGHT) {
         if (this.mode.solo()) {
            if (foul != 0) {
               this.say("+" + (int)PENALTY + " seconds", FOULS[foul]);
            }
         } else if (this.turn != shooter) {
            String why = foul == 0 ? "" : Lang.t(FOULS[foul]) + (this.hand ? " · " + Lang.t("ball in hand") : "") + (this.lastGiven > 0 ? " · " + Lang.t(this.lastGiven + " points") : "");
            this.say(this.turn == this.me ? "Your turn" : this.name(this.turn) + "'s turn", why);
         }

         this.lastFoul = foul;
         return;
      }

      if (before == null && this.group[shooter] != null) {
         boolean solid = this.group[shooter] == Kind.SOLID;
         this.say(shooter == this.me ? solid ? "You play solids" : "You play stripes" : this.name(shooter) + " plays " + (solid ? "solids" : "stripes"), "");
      } else if (this.turn != shooter) {
         this.say(this.turn == this.me ? "Your turn" : this.name(this.turn) + "'s turn", foul == 0 ? "" : Lang.t(FOULS[foul]) + " · " + Lang.t("ball in hand"));
      }

      this.lastFoul = foul;
   }

   private int lastFoul;

   public void aimAtNearest() {
      Ball c = this.balls.get(0);
      double best = 1.0E9;
      for (Ball b : this.legal(this.turn)) {
         double d = Math.hypot(b.x - c.x, b.y - c.y) + (Table.clear(this.balls, c.x, c.y, b.x, b.y, b.n) ? 0.0 : 900.0);
         if (d < best) {
            best = d;
            this.aim = Math.atan2(b.y - c.y, b.x - c.x);
         }
      }
   }

   // ------------------------------------------------------------ time

   void advance(double dt) {
      this.clock += dt;
      for (Ball b : this.balls) {
         if (b.out && b.gone < 1.0) {
            b.gone = Math.min(1.0, b.gone + dt * 4.2);
            if (b.hole != null) {
               double k = 1.0 - Math.exp(-dt * 20.0);
               b.x += (b.hole[0] - b.x) * k;
               b.y += (b.hole[1] - b.y) * k;
            }
         }
      }

      if (this.phase == Phase.ROLL) {
         this.rest += dt;
         boolean on = true;
         while (this.rest >= Table.DT && on) {
            on = Table.step(this.balls, this.shot);
            this.rest -= Table.DT;
         }

         for (Ball b : this.balls) {
            if (!b.out) {
               b.roll(dt);
            }
         }

         if (!on && this.clock - this.hitAt > 0.35) {
            this.settle();
         }
      } else if (this.phase == Phase.AIM && this.bot() && !this.mine()) {
         this.playBot();
      }
   }

   /** Nobody is looking: what rolls comes to rest at once. */
   void finish() {
      if (this.phase == Phase.ROLL) {
         this.shot.ears = null;
         for (int i = 0; i < 60000 && Table.step(this.balls, this.shot); i++) {
         }

         this.settle();
      }
   }

   private void playBot() {
      if (this.playing == null) {
         if (this.bot == null) {
            this.bot = new Bot(this);
            Thread t = new Thread(this.bot, "OSS Phone pool bot");
            t.setDaemon(true);
            t.start();
         }

         Bot.Plan p = this.bot.plan;
         if (p == null || this.clock - this.thinkAt < 0.8) {
            return;
         }

         this.playing = p;
         this.planAt = this.clock;
         this.balls.get(0).x = p.x();
         this.balls.get(0).y = p.y();
         this.aimFrom = this.aim;
         this.aimBy = Math.IEEEremainder(p.aim() - this.aim, Math.PI * 2);
      }

      double t = this.clock - this.planAt;
      double e = Math.min(1.0, t / 0.9);
      this.aim = this.aimFrom + this.aimBy * (e * e * (3 - 2 * e));
      this.power = Math.max(0.0, Math.min(1.0, (t - 1.0) / 0.55)) * this.playing.power();
      if (t > 1.75) {
         this.aim = this.playing.aim();
         this.power = this.playing.power();
         this.spinY = this.playing.spinY();
         this.shoot();
      }
   }

   /** The bot is about to shoot (it no longer thinks). */
   public boolean botAims() {
      return this.playing != null;
   }

   // ------------------------------------------------------------ to and from the friend's phone

   private JsonArray lying() {
      JsonArray all = new JsonArray();
      for (Ball b : this.balls) {
         JsonArray one = new JsonArray();
         one.add(b.x);
         one.add(b.y);
         one.add(b.out);
         all.add(one);
      }

      return all;
   }

   /** Checked first as a whole: what a phone sends may be anything. */
   private static double[][] lying(JsonObject d) {
      JsonArray all = d.getAsJsonArray("b");
      if (all.size() != 16) {
         throw new IllegalArgumentException("balls");
      }

      double[][] to = new double[16][];
      for (int n = 0; n < 16; n++) {
         JsonArray one = all.get(n).getAsJsonArray();
         boolean out = one.get(2).getAsBoolean();
         to[n] = new double[]{number(one.get(0).getAsDouble(), -40.0, Table.W + 40.0), number(one.get(1).getAsDouble(), -40.0, Table.H + 40.0), out ? 1.0 : 0.0};
      }

      return to;
   }

   private void lay(double[][] to) {
      for (Ball b : this.balls) {
         double[] p = to[b.n];
         boolean out = p[2] > 0.0;
         if (!out) {
            b.put(p[0], p[1]);
         } else if (!b.out) {
            b.stop();
            b.out = true;
            b.gone = 1.0;
         }
      }
   }

   static double number(double v, double min, double max) {
      if (!(v >= min && v <= max)) {
         throw new IllegalArgumentException("number " + v);
      }

      return v;
   }

   private static int whole(JsonObject d, String key, int min, int max) {
      return (int)number(d.get(key).getAsInt(), min, max);
   }

   /** Everything the other phone must know to go on from here. */
   JsonObject state() {
      JsonObject d = new JsonObject();
      d.addProperty("n", this.moves);
      d.addProperty("round", this.round);
      d.addProperty("turn", this.turn);
      d.addProperty("group", this.group[0] == null ? 0 : this.group[0] == Kind.SOLID ? 1 : 2);
      d.addProperty("hand", this.hand);
      d.addProperty("broken", this.broken);
      d.addProperty("winner", this.winner);
      d.addProperty("w0", this.wins[0]);
      d.addProperty("w1", this.wins[1]);
      // Older phones take a number they do not know for an error.
      d.addProperty("foul", this.lastFoul == LATE ? 2 : this.lastFoul);
      d.addProperty("late", this.lastFoul == LATE);
      d.add("b", this.lying());
      d.addProperty("s0", this.score[0]);
      d.addProperty("s1", this.score[1]);
      d.addProperty("colour", this.colour);
      return d;
   }

   /** The other phone settled a shot or began a game. False if that is known already. */
   boolean take(JsonObject d) {
      int n = d.get("n").getAsInt();
      if (n <= this.moves) {
         return false;
      }

      int round = whole(d, "round", 0, 1_000_000);
      double[][] to = lying(d);
      if (this.phase == Phase.ROLL && round == this.round) {
         this.later = d;
         return true;
      }

      int turn = whole(d, "turn", 0, 1);
      int g = whole(d, "group", 0, 2);
      int winner = whole(d, "winner", -1, 1);
      boolean late = d.has("late") && d.get("late").getAsBoolean();
      int foul = late ? LATE : whole(d, "foul", 0, FOULS.length - 1);
      int w0 = whole(d, "w0", 0, 100_000);
      int w1 = whole(d, "w1", 0, 100_000);
      boolean hand = d.get("hand").getAsBoolean();
      boolean broken = d.get("broken").getAsBoolean();
      int s0 = d.has("s0") ? whole(d, "s0", 0, 1000) : 0;
      int s1 = d.has("s1") ? whole(d, "s1", 0, 1000) : 0;
      boolean colour = d.has("colour") && d.get("colour").getAsBoolean();
      int was = 1 - this.me;
      Kind before = this.group[was];
      boolean seen = this.phase == Phase.WAIT && !late || this.phase == Phase.OVER && winner >= 0;
      this.moves = n;
      this.later = null;
      this.lay(to);
      this.wins[0] = w0;
      this.wins[1] = w1;
      this.turn = turn;
      if (round != this.round) {
         this.round = round;
         this.begin();
         return true;
      }

      this.group[0] = g == 0 ? null : g == 1 ? Kind.SOLID : Kind.STRIPE;
      this.group[1] = g == 0 ? null : g == 1 ? Kind.STRIPE : Kind.SOLID;
      this.hand = hand;
      this.broken = broken;
      this.lastGiven = Math.max(0, was == 0 ? s1 - this.score[1] : s0 - this.score[0]);
      this.score[0] = s0;
      this.score[1] = s1;
      this.colour = colour;
      if (winner >= 0) {
         if (this.phase != Phase.OVER) {
            this.ears.hear(winner == this.me ? Table.Sound.WIN : Table.Sound.LOSE, 1.0);
         }

         this.winner = winner;
         this.phase = Phase.OVER;
         return true;
      }

      this.phase = Phase.AIM;
      this.prepare();
      if (!seen) {
         this.tell(was, before, foul);
      }

      return true;
   }

   /** The shot this phone's player is about to play. */
   JsonObject shot() {
      JsonObject d = this.aiming();
      d.addProperty("n", this.moves);
      d.addProperty("sx", this.spinX);
      d.addProperty("sy", this.spinY);
      d.add("b", this.lying());
      return d;
   }

   /** The friend shoots. */
   void takeShot(JsonObject d) {
      if (d.get("n").getAsInt() != this.moves || this.phase != Phase.AIM || this.turn == this.me) {
         return;
      }

      double[][] to = lying(d);
      double aim = number(d.get("aim").getAsDouble(), -1.0E4, 1.0E4);
      double power = number(d.get("power").getAsDouble(), 0.0, 1.0);
      double sx = number(d.get("sx").getAsDouble(), -1.0, 1.0);
      double sy = number(d.get("sy").getAsDouble(), -1.0, 1.0);
      this.lay(to);
      this.aim = aim;
      this.power = power;
      this.spinX = sx;
      this.spinY = sy;
      this.shoot();
   }

   /** Where the cue is now, for the other one to watch. */
   JsonObject aiming() {
      JsonObject d = new JsonObject();
      d.addProperty("aim", this.aim);
      d.addProperty("power", this.power);
      d.addProperty("x", this.balls.get(0).x);
      d.addProperty("y", this.balls.get(0).y);
      return d;
   }

   void takeAim(JsonObject d) {
      if (this.phase != Phase.AIM || this.turn == this.me) {
         return;
      }

      double aim = number(d.get("aim").getAsDouble(), -1.0E4, 1.0E4);
      double power = number(d.get("power").getAsDouble(), 0.0, 1.0);
      double x = number(d.get("x").getAsDouble(), 0.0, Table.W);
      double y = number(d.get("y").getAsDouble(), 0.0, Table.H);
      this.aim = aim;
      this.power = power;
      if (this.hand) {
         this.balls.get(0).x = x;
         this.balls.get(0).y = y;
      }
   }
}
