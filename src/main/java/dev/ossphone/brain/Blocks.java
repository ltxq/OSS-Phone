package dev.ossphone.brain;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/** Falling blocks: the field, the piece that falls, and what comes next. Time goes on with {@link #tick}. */
public final class Blocks {
   public static final int W = 10;
   public static final int H = 18;
   private static final int KINDS = 7;
   /** How long a piece may lie before it stays, and how often moving it gives it more time. */
   private static final double LIES = 0.5;
   private static final int MOVES = 12;
   private static final int[] POINTS = {0, 100, 300, 500, 800};
   /** Each in its own square: of 4 for the long one, 2 for the square one, 3 for the others. */
   private static final int[][] SHAPES = {{4, 4, 5, 6, 7}, {2, 0, 1, 2, 3}, {3, 1, 3, 4, 5}, {3, 1, 2, 3, 4}, {3, 0, 1, 4, 5}, {3, 0, 3, 4, 5}, {3, 2, 3, 4, 5}};
   private static final int[][] KICKS = {{0, 0}, {-1, 0}, {1, 0}, {0, -1}, {-1, -1}, {1, -1}, {-2, 0}, {2, 0}, {0, -2}};

   /** What became of it: the rows that were full, where the piece came to lie, and how far it was dropped. */
   public record Landed(List<Integer> rows, int[] cells, int kind, int fell) {
   }

   /** 0: empty; else the kind of block plus 1. Row 0 is the top one. */
   public final int[] field = new int[W * H];
   public int kind;
   public int x;
   public int y;
   private boolean[] shape;
   private int side;
   public int held = -1;
   private boolean swapped;
   public long score;
   public int rows;
   public boolean over;
   /** One clear after the other. */
   public int chain;
   private double falls;
   private double lies;
   private int moved;
   private int dropped;
   private final ArrayDeque<Integer> next = new ArrayDeque<>();
   private final Random random;

   public Blocks(Random random) {
      this.random = random;
      this.come();
   }

   public int level() {
      return 1 + this.rows / 8;
   }

   /** Seconds for one row. */
   public double pace() {
      return Math.max(0.05, 0.85 * Math.pow(0.82, this.level() - 1));
   }

   private void fillUp() {
      while (this.next.size() < 4) {
         // All seven before one comes again.
         int[] bag = new int[KINDS];
         Arrays.setAll(bag, i -> i);
         Sudoku.shuffle(bag, this.random);
         for (int k : bag) {
            this.next.add(k);
         }
      }
   }

   public int[] next(int n) {
      this.fillUp();
      return this.next.stream().limit(n).mapToInt(k -> k).toArray();
   }

   private void come() {
      this.fillUp();
      this.take(this.next.poll());
      this.swapped = false;
   }

   private void take(int kind) {
      this.kind = kind;
      this.side = SHAPES[kind][0];
      this.shape = square(kind);
      this.x = (W - this.side) / 2;
      this.y = kind == 0 ? -1 : 0;
      this.falls = 0.0;
      this.lies = 0.0;
      this.moved = 0;
      this.dropped = 0;
      if (!this.fits(this.shape, this.x, this.y)) {
         this.over = true;
      }
   }

   private static boolean[] square(int kind) {
      boolean[] s = new boolean[SHAPES[kind][0] * SHAPES[kind][0]];
      for (int i = 1; i <= 4; i++) {
         s[SHAPES[kind][i]] = true;
      }

      return s;
   }

   /** The cells of a kind as it comes, as pairs of x and y; and the side of its square in front. */
   public static int[] look(int kind) {
      int n = SHAPES[kind][0];
      int[] out = new int[9];
      out[0] = n;
      for (int i = 1; i <= 4; i++) {
         out[i * 2 - 1] = SHAPES[kind][i] % n;
         out[i * 2] = SHAPES[kind][i] / n;
      }

      return out;
   }

   private boolean fits(boolean[] s, int x, int y) {
      for (int i = 0; i < s.length; i++) {
         if (s[i]) {
            int cx = x + i % this.side;
            int cy = y + i / this.side;
            if (cx < 0 || cx >= W || cy >= H || cy >= 0 && this.field[cy * W + cx] != 0) {
               return false;
            }
         }
      }

      return true;
   }

   /** The four cells of the piece if it were {@code down} rows lower: x and y by turns. */
   public int[] cells(int down) {
      int[] out = new int[8];
      int n = 0;
      for (int i = 0; i < this.shape.length; i++) {
         if (this.shape[i]) {
            out[n++] = this.x + i % this.side;
            out[n++] = this.y + i / this.side + down;
         }
      }

      return out;
   }

   /** How far it can still fall. */
   public int room() {
      int d = 0;
      while (this.fits(this.shape, this.x, this.y + d + 1)) {
         d++;
      }

      return d;
   }

   public boolean move(int dx) {
      if (this.over || !this.fits(this.shape, this.x + dx, this.y)) {
         return false;
      }

      this.x += dx;
      this.more();
      return true;
   }

   private void more() {
      if (this.moved++ < MOVES) {
         this.lies = 0.0;
      }
   }

   public boolean turn(boolean left) {
      if (this.over) {
         return false;
      }

      int n = this.side;
      boolean[] t = new boolean[n * n];
      for (int i = 0; i < n * n; i++) {
         int cx = i % n;
         int cy = i / n;
         t[left ? (n - 1 - cx) * n + cy : cx * n + n - 1 - cy] = this.shape[i];
      }

      for (int[] k : KICKS) {
         if (this.fits(t, this.x + k[0], this.y + k[1])) {
            this.shape = t;
            this.x += k[0];
            this.y += k[1];
            this.more();
            return true;
         }
      }

      return false;
   }

   /** Puts the piece aside for later, and takes the one that was; once for each piece. */
   public boolean hold() {
      if (this.over || this.swapped) {
         return false;
      }

      int was = this.held;
      this.held = this.kind;
      if (was < 0) {
         this.come();
      } else {
         this.take(was);
      }

      this.swapped = true;
      return true;
   }

   public Landed drop() {
      if (this.over) {
         return null;
      }

      int d = this.room();
      this.y += d;
      this.dropped += d;
      this.score += d * 2L;
      return this.stay();
   }

   /** Time goes on; what landed meanwhile, or null. */
   public Landed tick(double dt, boolean fast) {
      if (this.over) {
         return null;
      }

      if (this.fits(this.shape, this.x, this.y + 1)) {
         double pace = fast ? Math.min(0.045, this.pace()) : this.pace();
         // No more than a few rows at once, however long the picture took.
         this.falls += Math.min(dt, 0.25);
         while (this.falls >= pace && this.fits(this.shape, this.x, this.y + 1)) {
            this.falls -= pace;
            this.y++;
            this.score += fast ? 1L : 0L;
            this.lies = 0.0;
         }

         return null;
      }

      this.falls = 0.0;
      this.lies += Math.min(dt, 0.25);
      return this.lies >= LIES ? this.stay() : null;
   }

   private Landed stay() {
      int[] at = this.cells(0);
      int kind = this.kind;
      int fell = this.dropped;
      for (int i = 0; i < 8; i += 2) {
         if (at[i + 1] < 0) {
            this.over = true;
         } else {
            this.field[at[i + 1] * W + at[i]] = kind + 1;
         }
      }

      List<Integer> full = new ArrayList<>();
      for (int r = 0; r < H; r++) {
         boolean all = true;
         for (int c = 0; c < W; c++) {
            all &= this.field[r * W + c] != 0;
         }

         if (all) {
            full.add(r);
            System.arraycopy(this.field, 0, this.field, W, r * W);
            Arrays.fill(this.field, 0, W, 0);
         }
      }

      if (full.isEmpty()) {
         this.chain = 0;
      } else {
         this.chain++;
         this.score += (long)(POINTS[full.size()] + 50 * (this.chain - 1)) * this.level();
         this.rows += full.size();
      }

      if (!this.over) {
         this.come();
      }

      return new Landed(full, at, kind, fell);
   }
}
