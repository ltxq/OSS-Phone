package dev.ossphone.chess;

import java.util.Random;
import java.util.Set;

/** Looks some moves ahead and takes what is best for it then. Easy sees little and is careless, Hard thinks for a while. */
final class Bot {
   private static final int MATE = 100_000;
   private static final int[] WORTH = {0, 100, 320, 330, 500, 900, 0};
   /** How good a square is for a piece, from white's side, the eighth rank first. */
   private static final int[][] PLACE = {
      {},
      {0, 0, 0, 0, 0, 0, 0, 0, 50, 50, 50, 50, 50, 50, 50, 50, 10, 10, 20, 30, 30, 20, 10, 10, 5, 5, 10, 25, 25, 10, 5, 5, 0, 0, 0, 20, 20, 0, 0, 0, 5, -5, -10, 0, 0, -10, -5, 5, 5, 10, 10, -20, -20, 10, 10, 5, 0, 0, 0, 0, 0, 0, 0, 0},
      {-50, -40, -30, -30, -30, -30, -40, -50, -40, -20, 0, 0, 0, 0, -20, -40, -30, 0, 10, 15, 15, 10, 0, -30, -30, 5, 15, 20, 20, 15, 5, -30, -30, 0, 15, 20, 20, 15, 0, -30, -30, 5, 10, 15, 15, 10, 5, -30, -40, -20, 0, 5, 5, 0, -20, -40, -50, -40, -30, -30, -30, -30, -40, -50},
      {-20, -10, -10, -10, -10, -10, -10, -20, -10, 0, 0, 0, 0, 0, 0, -10, -10, 0, 5, 10, 10, 5, 0, -10, -10, 5, 5, 10, 10, 5, 5, -10, -10, 0, 10, 10, 10, 10, 0, -10, -10, 10, 10, 10, 10, 10, 10, -10, -10, 5, 0, 0, 0, 0, 5, -10, -20, -10, -10, -10, -10, -10, -10, -20},
      {0, 0, 0, 0, 0, 0, 0, 0, 5, 10, 10, 10, 10, 10, 10, 5, -5, 0, 0, 0, 0, 0, 0, -5, -5, 0, 0, 0, 0, 0, 0, -5, -5, 0, 0, 0, 0, 0, 0, -5, -5, 0, 0, 0, 0, 0, 0, -5, -5, 0, 0, 0, 0, 0, 0, -5, 0, 0, 0, 5, 5, 0, 0, 0},
      {-20, -10, -10, -5, -5, -10, -10, -20, -10, 0, 0, 0, 0, 0, 0, -10, -10, 0, 5, 5, 5, 5, 0, -10, -5, 0, 5, 5, 5, 5, 0, -5, 0, 0, 5, 5, 5, 5, 0, -5, -10, 5, 5, 5, 5, 5, 0, -10, -10, 0, 5, 0, 0, 0, 0, -10, -20, -10, -10, -5, -5, -10, -10, -20},
      {-30, -40, -40, -50, -50, -40, -40, -30, -30, -40, -40, -50, -50, -40, -40, -30, -30, -40, -40, -50, -50, -40, -40, -30, -30, -40, -40, -50, -50, -40, -40, -30, -20, -30, -30, -40, -40, -30, -30, -20, -10, -20, -20, -20, -20, -20, -20, -10, 20, 20, 0, 0, 0, 0, 20, 20, 20, 30, 10, 0, 0, 10, 30, 20}
   };

   private static final class Late extends RuntimeException {
      private Late() {
         super(null, null, false, false);
      }
   }

   private final Board board;
   private final Set<Long> seen;
   private final Random random;
   private final int[][] lists = new int[64][256];
   private final int[][] order = new int[64][256];
   private long until;
   private int looked;

   private Bot(Board board, Set<Long> seen, Random random) {
      this.board = new Board(board);
      this.seen = seen;
      this.random = random;
   }

   /** The move it would play (0 = easy, 1 = normal, 2 = hard); there has to be one. Takes up to two seconds. */
   static int think(Board board, Set<Long> seen, int level, Random random) {
      return new Bot(board, seen, random).choose(level);
   }

   private int choose(int level) {
      int[] moves = this.board.moves();
      int[] score = new int[moves.length];
      int noise = level == 0 ? 130 : level == 1 ? 20 : 4;
      int[] luck = new int[moves.length];
      for (int i = 0; i < moves.length; i++) {
         luck[i] = this.random.nextInt(noise);
      }

      this.until = System.nanoTime() + 1_600_000_000L;
      int deepest = level == 0 ? 1 : level == 1 ? 3 : 12;
      for (int depth = 1; depth <= deepest; depth++) {
         int[] now = new int[moves.length];
         int best = -MATE * 2;
         try {
            for (int i = 0; i < moves.length; i++) {
               int undo = this.board.make(moves[i]);
               try {
                  // A little below the best so far, so that luck may choose among moves that are nearly as good.
                  now[i] = this.board.still >= 100 || this.seen.contains(this.board.key()) ? 0 : -this.look(depth - 1, 1, -MATE * 2, -(best - noise));
               } finally {
                  this.board.unmake(moves[i], undo);
               }

               best = Math.max(best, now[i]);
            }
         } catch (Late e) {
            break;
         }

         // The best first: the next look goes faster then.
         for (int i = 1; i < moves.length; i++) {
            for (int k = i; k > 0 && now[k] > now[k - 1]; k--) {
               int t = now[k];
               now[k] = now[k - 1];
               now[k - 1] = t;
               t = moves[k];
               moves[k] = moves[k - 1];
               moves[k - 1] = t;
               t = luck[k];
               luck[k] = luck[k - 1];
               luck[k - 1] = t;
            }
         }

         score = now;
         if (Math.abs(best) > MATE - 100) {
            break;
         }
      }

      int at = 0;
      for (int i = 1; i < moves.length; i++) {
         if (score[i] > score[0] - noise && score[i] + luck[i] > score[at] + luck[at]) {
            at = i;
         }
      }

      // Never past a win that is there.
      return moves[score[0] > MATE - 100 ? 0 : at];
   }

   private int look(int depth, int ply, int alpha, int beta) {
      if ((++this.looked & 1023) == 0 && System.nanoTime() > this.until) {
         throw new Late();
      }

      Board b = this.board;
      boolean check = b.check();
      if (check && ply < 30) {
         depth++;
      }

      if (depth <= 0) {
         return this.settle(ply, alpha, beta);
      }

      int[] list = this.lists[ply];
      int n = b.moves(list, false);
      this.rate(list, n, ply);
      boolean any = false;
      for (int i = 0; i < n; i++) {
         int m = this.next(list, i, n, ply);
         int undo = b.make(m);
         if (b.attacked(b.king(!b.white), b.white)) {
            b.unmake(m, undo);
            continue;
         }

         any = true;
         int s;
         try {
            s = b.still >= 100 ? 0 : -this.look(depth - 1, ply + 1, -beta, -alpha);
         } finally {
            b.unmake(m, undo);
         }

         if (s >= beta) {
            return s;
         }

         alpha = Math.max(alpha, s);
      }

      return any ? alpha : check ? ply - MATE : 0;
   }

   /** Only takes on, so that nothing is judged in the middle of an exchange. */
   private int settle(int ply, int alpha, int beta) {
      int now = this.judge();
      if (now >= beta || ply >= 60) {
         return now;
      }

      alpha = Math.max(alpha, now);
      Board b = this.board;
      int[] list = this.lists[ply];
      int n = b.moves(list, true);
      this.rate(list, n, ply);
      for (int i = 0; i < n; i++) {
         int m = this.next(list, i, n, ply);
         int undo = b.make(m);
         if (b.attacked(b.king(!b.white), b.white)) {
            b.unmake(m, undo);
            continue;
         }

         int s = -this.settle(ply + 1, -beta, -alpha);
         b.unmake(m, undo);
         if (s >= beta) {
            return s;
         }

         alpha = Math.max(alpha, s);
      }

      return alpha;
   }

   private void rate(int[] list, int n, int ply) {
      for (int i = 0; i < n; i++) {
         int hit = this.board.takes(list[i]);
         int kind = Math.abs(this.board.at[Board.from(list[i])]);
         int gain = place(kind, Board.to(list[i]), this.board.white) - place(kind, Board.from(list[i]), this.board.white);
         this.order[ply][i] = (hit == 0 ? 0 : 1000 + WORTH[hit] * 10 - WORTH[kind] / 10) + WORTH[Board.becomes(list[i])] * 10 + gain;
      }
   }

   private int next(int[] list, int i, int n, int ply) {
      int[] order = this.order[ply];
      int best = i;
      for (int k = i + 1; k < n; k++) {
         if (order[k] > order[best]) {
            best = k;
         }
      }

      int m = list[best];
      list[best] = list[i];
      list[i] = m;
      int o = order[best];
      order[best] = order[i];
      order[i] = o;
      return m;
   }

   private static int place(int kind, int sq, boolean white) {
      return PLACE[kind][white ? sq ^ 56 : sq];
   }

   /** How things stand for the side that moves. */
   private int judge() {
      int sum = 0;
      int force = 0;
      int[] kings = new int[2];
      for (int sq = 0; sq < 64; sq++) {
         int p = this.board.at[sq];
         if (p == 0) {
            continue;
         }

         int kind = Math.abs(p);
         if (kind == Board.KING) {
            kings[p > 0 ? 0 : 1] = sq;
            continue;
         }

         force += kind == Board.PAWN ? 0 : WORTH[kind];
         sum += Integer.signum(p) * (WORTH[kind] + place(kind, sq, p > 0));
      }

      if (force > 2600) {
         sum += place(Board.KING, kings[0], true) - place(Board.KING, kings[1], false);
      } else {
         // Few pieces left: the kings come out, and the stronger one drives the other to the edge.
         int lead = Integer.signum(sum);
         sum += (edge(kings[1]) - edge(kings[0])) * 8;
         int near = Math.abs(kings[0] % 8 - kings[1] % 8) + Math.abs(kings[0] / 8 - kings[1] / 8);
         sum += Math.abs(sum) > 250 ? lead * (14 - near) * 5 : 0;
      }

      return this.board.white ? sum : -sum;
   }

   private static int edge(int sq) {
      return (Math.abs(sq % 8 * 2 - 7) + Math.abs(sq / 8 * 2 - 7)) / 2;
   }
}
