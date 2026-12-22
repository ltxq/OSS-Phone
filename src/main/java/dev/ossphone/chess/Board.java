package dev.ossphone.chess;

import java.util.Arrays;

/** The pieces and the rules. Squares count from a1 = 0 along the ranks to h8 = 63; black pieces are negative. */
public final class Board {
   public static final int PAWN = 1;
   public static final int KNIGHT = 2;
   public static final int BISHOP = 3;
   public static final int ROOK = 4;
   public static final int QUEEN = 5;
   public static final int KING = 6;
   private static final int[] ALL = {1, 0, -1, 0, 0, 1, 0, -1, 1, 1, 1, -1, -1, 1, -1, -1};
   private static final int[] JUMPS = {1, 2, 2, 1, 2, -1, 1, -2, -1, -2, -2, -1, -2, 1, -1, 2};
   /** What of the right to castle is lost when something leaves or reaches a square: 1 = white short, 2 long, 4 and 8 black. */
   private static final int[] LOSES = new int[64];
   private static final long[] KEYS = new long[64 * 13 + 16 + 8 + 1];

   static {
      LOSES[4] = 3;
      LOSES[7] = 1;
      LOSES[0] = 2;
      LOSES[60] = 12;
      LOSES[63] = 4;
      LOSES[56] = 8;
      java.util.Random random = new java.util.Random(64L);
      for (int i = 0; i < KEYS.length; i++) {
         KEYS[i] = random.nextLong();
      }
   }

   final int[] at = new int[64];
   boolean white = true;
   int castle = 15;
   /** The square a pawn has just jumped over, or -1. */
   int passed = -1;
   /** Half moves since something was taken or a pawn moved. */
   int still;

   public Board() {
      int[] back = {ROOK, KNIGHT, BISHOP, QUEEN, KING, BISHOP, KNIGHT, ROOK};
      for (int i = 0; i < 8; i++) {
         this.at[i] = back[i];
         this.at[8 + i] = PAWN;
         this.at[48 + i] = -PAWN;
         this.at[56 + i] = -back[i];
      }
   }

   public Board(Board b) {
      System.arraycopy(b.at, 0, this.at, 0, 64);
      this.white = b.white;
      this.castle = b.castle;
      this.passed = b.passed;
      this.still = b.still;
   }

   /** A position written down the usual way (FEN), for tests. */
   static Board of(String fen) {
      Board b = new Board();
      Arrays.fill(b.at, 0);
      String[] part = fen.split(" ");
      int sq = 56;
      for (char c : part[0].toCharArray()) {
         if (c == '/') {
            sq -= 16;
         } else if (Character.isDigit(c)) {
            sq += c - '0';
         } else {
            int p = " pnbrqk".indexOf(Character.toLowerCase(c));
            b.at[sq++] = Character.isUpperCase(c) ? p : -p;
         }
      }

      b.white = part[1].equals("w");
      b.castle = (part[2].contains("K") ? 1 : 0) | (part[2].contains("Q") ? 2 : 0) | (part[2].contains("k") ? 4 : 0) | (part[2].contains("q") ? 8 : 0);
      b.passed = part[3].equals("-") ? -1 : square(part[3]);
      return b;
   }

   public int piece(int sq) {
      return this.at[sq];
   }

   public boolean whiteToMove() {
      return this.white;
   }

   // ------------------------------------------------------------ moves: from + to * 64 + what a pawn becomes * 4096

   public static int from(int move) {
      return move & 63;
   }

   public static int to(int move) {
      return move >> 6 & 63;
   }

   public static int becomes(int move) {
      return move >> 12;
   }

   static int square(String s) {
      return s.charAt(0) - 'a' + (s.charAt(1) - '1') * 8;
   }

   /** "e2e4", "a7a8q". */
   public static String write(int move) {
      String s = "" + (char)('a' + from(move) % 8) + (char)('1' + from(move) / 8) + (char)('a' + to(move) % 8) + (char)('1' + to(move) / 8);
      return becomes(move) == 0 ? s : s + " pnbrqk".charAt(becomes(move));
   }

   /** The move of that name if it is allowed now, or -1. */
   public int read(String s) {
      for (int m : this.moves()) {
         if (write(m).equals(s)) {
            return m;
         }
      }

      return -1;
   }

   /** All moves that are allowed. */
   public int[] moves() {
      int[] list = new int[256];
      int n = this.moves(list, false);
      int k = 0;
      for (int i = 0; i < n; i++) {
         int undo = this.make(list[i]);
         if (!this.attacked(this.king(!this.white), this.white)) {
            list[k++] = list[i];
         }

         this.unmake(list[i], undo);
      }

      return Arrays.copyOf(list, k);
   }

   public boolean check() {
      return this.attacked(this.king(this.white), !this.white);
   }

   int king(boolean white) {
      int k = white ? KING : -KING;
      for (int i = 0; i < 64; i++) {
         if (this.at[i] == k) {
            return i;
         }
      }

      return -1;
   }

   public int kingSquare(boolean white) {
      return this.king(white);
   }

   /** Moves that may still leave the own king in check. */
   int moves(int[] out, boolean takes) {
      int n = 0;
      int side = this.white ? 1 : -1;
      for (int sq = 0; sq < 64; sq++) {
         int p = this.at[sq] * side;
         if (p <= 0) {
            continue;
         }

         int x = sq % 8;
         int y = sq / 8;
         if (p == PAWN) {
            int one = sq + 8 * side;
            boolean last = y == (this.white ? 6 : 1);
            if (this.at[one] == 0 && (!takes || last)) {
               n = pawn(out, n, sq, one, last);
               if (y == (this.white ? 1 : 6) && this.at[one + 8 * side] == 0) {
                  out[n++] = sq | one + 8 * side << 6;
               }
            }

            for (int dx = -1; dx <= 1; dx += 2) {
               if (x + dx >= 0 && x + dx < 8 && (this.at[one + dx] * side < 0 || one + dx == this.passed)) {
                  n = pawn(out, n, sq, one + dx, last);
               }
            }
         } else if (p == KNIGHT || p == KING) {
            int[] way = p == KNIGHT ? JUMPS : ALL;
            for (int d = 0; d < 16; d += 2) {
               int tx = x + way[d];
               int ty = y + way[d + 1];
               if (tx >= 0 && tx < 8 && ty >= 0 && ty < 8) {
                  int hit = this.at[ty * 8 + tx] * side;
                  if (hit < 0 || hit == 0 && !takes) {
                     out[n++] = sq | ty * 8 + tx << 6;
                  }
               }
            }

            if (p == KING && !takes) {
               n = this.castles(out, n, sq);
            }
         } else {
            for (int d = p == BISHOP ? 8 : 0; d < (p == ROOK ? 8 : 16); d += 2) {
               for (int tx = x + ALL[d], ty = y + ALL[d + 1]; tx >= 0 && tx < 8 && ty >= 0 && ty < 8; tx += ALL[d], ty += ALL[d + 1]) {
                  int hit = this.at[ty * 8 + tx] * side;
                  if (hit < 0 || hit == 0 && !takes) {
                     out[n++] = sq | ty * 8 + tx << 6;
                  }

                  if (hit != 0) {
                     break;
                  }
               }
            }
         }
      }

      return n;
   }

   private static int pawn(int[] out, int n, int from, int to, boolean last) {
      if (!last) {
         out[n++] = from | to << 6;
      } else {
         for (int p = QUEEN; p >= KNIGHT; p--) {
            out[n++] = from | to << 6 | p << 12;
         }
      }

      return n;
   }

   private int castles(int[] out, int n, int sq) {
      int rights = this.white ? this.castle & 3 : this.castle >> 2;
      if (rights == 0 || this.attacked(sq, !this.white)) {
         return n;
      }

      if ((rights & 1) != 0 && this.at[sq + 1] == 0 && this.at[sq + 2] == 0 && !this.attacked(sq + 1, !this.white)) {
         out[n++] = sq | sq + 2 << 6;
      }

      if ((rights & 2) != 0 && this.at[sq - 1] == 0 && this.at[sq - 2] == 0 && this.at[sq - 3] == 0 && !this.attacked(sq - 1, !this.white)) {
         out[n++] = sq | sq - 2 << 6;
      }

      return n;
   }

   /** Something of that side could take what stands there. */
   boolean attacked(int sq, boolean byWhite) {
      int side = byWhite ? 1 : -1;
      int x = sq % 8;
      int y = sq / 8;
      int py = y - side;
      if (py >= 0 && py < 8 && (x > 0 && this.at[py * 8 + x - 1] == side || x < 7 && this.at[py * 8 + x + 1] == side)) {
         return true;
      }

      for (int d = 0; d < 16; d += 2) {
         int tx = x + JUMPS[d];
         int ty = y + JUMPS[d + 1];
         if (tx >= 0 && tx < 8 && ty >= 0 && ty < 8 && this.at[ty * 8 + tx] == KNIGHT * side) {
            return true;
         }

         tx = x + ALL[d];
         ty = y + ALL[d + 1];
         for (int far = 1; tx >= 0 && tx < 8 && ty >= 0 && ty < 8; far++, tx += ALL[d], ty += ALL[d + 1]) {
            int p = this.at[ty * 8 + tx] * side;
            if (p == QUEEN || p == (d < 8 ? ROOK : BISHOP) || p == KING && far == 1) {
               return true;
            }

            if (this.at[ty * 8 + tx] != 0) {
               break;
            }
         }
      }

      return false;
   }

   /** Plays it; the answer is for {@link #unmake}. */
   int make(int move) {
      int from = from(move);
      int to = to(move);
      int p = this.at[from];
      int kind = Math.abs(p);
      int hit = this.at[to];
      int undo = hit + 6 | this.castle << 4 | this.passed + 1 << 8 | this.still << 15;
      this.at[from] = 0;
      this.at[to] = becomes(move) == 0 ? p : becomes(move) * Integer.signum(p);
      if (kind == PAWN && to == this.passed) {
         this.at[to + (this.white ? -8 : 8)] = 0;
      } else if (kind == KING && Math.abs(to - from) == 2) {
         int rook = to > from ? to + 1 : to - 2;
         this.at[(from + to) / 2] = this.at[rook];
         this.at[rook] = 0;
      }

      this.passed = kind == PAWN && Math.abs(to - from) == 16 ? (from + to) / 2 : -1;
      this.castle &= ~(LOSES[from] | LOSES[to]);
      this.still = kind == PAWN || hit != 0 ? 0 : this.still + 1;
      this.white = !this.white;
      return undo;
   }

   void unmake(int move, int undo) {
      int from = from(move);
      int to = to(move);
      this.white = !this.white;
      int p = becomes(move) == 0 ? this.at[to] : this.white ? PAWN : -PAWN;
      this.at[from] = p;
      this.at[to] = (undo & 15) - 6;
      this.castle = undo >> 4 & 15;
      this.passed = (undo >> 8 & 127) - 1;
      this.still = undo >> 15;
      if (Math.abs(p) == PAWN && to == this.passed) {
         this.at[to + (this.white ? -8 : 8)] = this.white ? -PAWN : PAWN;
      } else if (Math.abs(p) == KING && Math.abs(to - from) == 2) {
         int rook = to > from ? to + 1 : to - 2;
         this.at[rook] = this.at[(from + to) / 2];
         this.at[(from + to) / 2] = 0;
      }
   }

   /** What a move takes: a kind of piece, or 0. */
   public int takes(int move) {
      return Math.abs(this.at[from(move)]) == PAWN && to(move) == this.passed ? PAWN : Math.abs(this.at[to(move)]);
   }

   /** The same for the same position, to find one that comes again. */
   long key() {
      long k = KEYS[832 + this.castle] ^ (this.white ? KEYS[856] : 0L);
      for (int i = 0; i < 64; i++) {
         if (this.at[i] != 0) {
            k ^= KEYS[i * 13 + this.at[i] + 6];
         }
      }

      if (this.passed >= 0) {
         // Only if a pawn stands there that could take it.
         int y = this.passed / 8 + (this.white ? -1 : 1);
         int x = this.passed % 8;
         int pawn = this.white ? PAWN : -PAWN;
         if (x > 0 && this.at[y * 8 + x - 1] == pawn || x < 7 && this.at[y * 8 + x + 1] == pawn) {
            k ^= KEYS[848 + x];
         }
      }

      return k;
   }

   /** Nobody can win any more: too few pieces. */
   boolean bare() {
      int knights = 0;
      int[] bishops = new int[2];
      for (int i = 0; i < 64; i++) {
         switch (Math.abs(this.at[i])) {
            case PAWN, ROOK, QUEEN -> {
               return false;
            }
            case KNIGHT -> knights++;
            case BISHOP -> bishops[(i / 8 + i) % 2]++;
            default -> {
            }
         }
      }

      return knights == 0 ? bishops[0] == 0 || bishops[1] == 0 : knights == 1 && bishops[0] + bishops[1] == 0;
   }
}
