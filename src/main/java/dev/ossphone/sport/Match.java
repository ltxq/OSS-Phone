package dev.ossphone.sport;

import com.google.gson.JsonObject;
import java.util.ArrayDeque;
import java.util.Queue;
import java.util.Random;
import java.util.function.Consumer;

/**
 * A game of the Sports Hub that is on: alone, against the bot or a friend. The player is 0, the other side 1. What
 * somebody does is worked out on their own phone and sent with how it ended, so both phones always agree.
 */
public abstract class Match {
   public enum Rival { NONE, BOT, FRIEND }

   public final Sport sport;
   public final Rival rival;
   /** Of the bot: 0 to 2. */
   public final int level;
   /** The friend's name, or null. */
   public final String friend;
   /** The player begins. */
   public final boolean first;
   protected final long seed;
   protected final Random random;
   /** A lesson: nothing is counted, and nobody wins. */
   public boolean practice;
   public boolean over;
   /** 0 or 1, -1 for a draw; only when it is over. */
   public int winner = -1;
   /** Things that happened, for the picture and the ears. */
   public final Queue<Event> events = new ArrayDeque<>();
   Consumer<JsonObject> out = o -> {
   };
   Consumer<JsonObject> live = o -> {
   };

   public record Event(String what, double x, double y, double z, double force) {
   }

   /** Seconds that something takes to the friend's phone, 0 if nobody knows. */
   double lag;

   protected Match(Sport sport, Rival rival, int level, String friend, boolean first, long seed) {
      this.sport = sport;
      this.rival = rival;
      this.level = level;
      this.friend = friend;
      this.first = first;
      this.seed = seed;
      this.random = new Random(seed);
   }

   public static Match of(Sport sport, Rival rival, int level, String friend, boolean first, long seed) {
      return switch (sport) {
         case BOWLING -> new Bowling(rival, level, friend, first, seed);
         case ARCHERY -> new Archery(rival, level, friend, first, seed);
         case GOLF -> new Golf(rival, level, friend, first, seed);
         case TENNIS -> new Tennis(rival, level, friend, first, seed);
         case KARTS -> new Karts(rival, level, friend, first, seed);
      };
   }

   /** Goes on for so many seconds. */
   public abstract void tick(double dt);

   /** Something the friend did, in the order in which it was done. */
   public abstract void receive(JsonObject act);

   /** Where the friend is now; may get lost. */
   public void hear(JsonObject d) {
   }

   public abstract int score(int who);

   /** Whose turn it is. */
   public abstract int turn();

   public int players() {
      return this.rival == Rival.NONE ? 1 : 2;
   }

   protected void happen(String what, double x, double y, double z, double force) {
      if (this.events.size() >= 200) {
         // Nobody looks: the newest are the ones that count.
         this.events.poll();
      }

      this.events.add(new Event(what, x, y, z, force));
   }

   protected void end() {
      if (!this.over) {
         this.over = true;
         this.winner = this.players() == 1 ? 0 : this.better();
         this.happen("over", 0.0, 0.0, 0.0, 1.0);
      }
   }

   /** Who has more. */
   protected int better() {
      int d = Integer.compare(this.score(0), this.score(1));
      return d > 0 ? 0 : d < 0 ? 1 : -1;
   }

   protected static double clamp(double v, double lo, double hi) {
      return Math.max(lo, Math.min(hi, v));
   }
}
