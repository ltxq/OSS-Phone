package dev.ossphone.chess;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** One game after another against the same opponent: what was played, whose turn it is, and how it ended. */
public final class Match {
   public enum End { NONE, WON, LOST, DRAW }

   /** The friend's name, or null for the bot. */
   public final String friend;
   public final int level;
   public boolean white;
   public int round = 1;
   Board board = new Board();
   private final List<Integer> moves = new ArrayList<>();
   private final List<Integer> taken = new ArrayList<>();
   private final Map<Long, Integer> seen = new HashMap<>();
   End end = End.NONE;
   String why = "";
   final boolean[] again = new boolean[2];
   /** For the picture: when the last move was made, and what it took. */
   long movedAt;
   private boolean passing;

   Match(String friend, int level, boolean white) {
      this.friend = friend;
      this.level = level;
      this.white = white;
      this.seen.put(this.board.key(), 1);
   }

   public boolean bot() {
      return this.friend == null;
   }

   public Board board() {
      return this.board;
   }

   public End end() {
      return this.end;
   }

   public String why() {
      return this.why;
   }

   public boolean mine() {
      return this.end == End.NONE && this.board.white == this.white;
   }

   public int count() {
      return this.moves.size();
   }

   /** The last move, or -1. */
   public int last() {
      return this.moves.isEmpty() ? -1 : this.moves.get(this.moves.size() - 1);
   }

   /** What the last move took: a piece (black is negative), or 0. */
   public int lastTaken() {
      return this.taken.isEmpty() ? 0 : this.taken.get(this.taken.size() - 1);
   }

   /** The last move took a pawn in passing. */
   public boolean wasPassing() {
      return this.passing;
   }

   /** The player has put the piece there by hand: it does not slide. */
   public void still() {
      this.movedAt = 0L;
   }

   public long movedAt() {
      return this.movedAt;
   }

   /** All that was taken from one side, the most valuable first. */
   public List<Integer> taken(boolean fromWhite) {
      return this.taken.stream().filter(p -> p != 0 && p > 0 == fromWhite).map(Math::abs).sorted(java.util.Comparator.reverseOrder()).toList();
   }

   java.util.Set<Long> seen() {
      return new java.util.HashSet<>(this.seen.keySet());
   }

   void play(int move) {
      int hit = this.board.takes(move);
      this.passing = hit != 0 && this.board.at[Board.to(move)] == 0;
      this.taken.add(this.board.white ? -hit : hit);
      this.board.make(move);
      this.moves.add(move);
      this.movedAt = System.nanoTime();
      int times = this.seen.merge(this.board.key(), 1, Integer::sum);
      if (this.board.moves().length == 0) {
         if (this.board.check()) {
            this.over(this.board.white != this.white, "Checkmate");
         } else {
            this.draw("Stalemate");
         }
      } else if (this.board.bare()) {
         this.draw("Too few pieces to win");
      } else if (times >= 3) {
         this.draw("The same position three times");
      } else if (this.board.still >= 100) {
         this.draw("Fifty moves without a capture");
      }
   }

   void over(boolean won, String why) {
      this.end = won ? End.WON : End.LOST;
      this.why = why;
   }

   private void draw(String why) {
      this.end = End.DRAW;
      this.why = why;
   }

   /** Back to before the player's last move. */
   boolean takeBack() {
      int keep = this.moves.size() - (this.board.white == this.white ? 2 : 1);
      if (keep < 0) {
         return false;
      }

      List<Integer> old = List.copyOf(this.moves.subList(0, keep));
      this.clear();
      old.forEach(this::play);
      this.movedAt = 0L;
      return true;
   }

   private void clear() {
      this.board = new Board();
      this.moves.clear();
      this.taken.clear();
      this.seen.clear();
      this.seen.put(this.board.key(), 1);
      this.end = End.NONE;
      this.why = "";
      this.movedAt = 0L;
   }

   /** Another game, with the colors changed. */
   void next() {
      this.clear();
      this.round++;
      this.white = !this.white;
      this.again[0] = this.again[1] = false;
   }
}
