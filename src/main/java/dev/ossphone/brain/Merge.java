package dev.ossphone.brain;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** 2048: tiles slide, and two alike become one. Tiles keep their number as long as they live, so that they can be seen to move. */
public final class Merge {
   public static final int N = 4;
   /** One tile that went from a cell to another; {@code gone}: into the one that is there. */
   public record Went(int id, int value, int from, int to, boolean gone) {
   }

   public static final class Tile {
      public final int id;
      public int value;

      Tile(int id, int value) {
         this.id = id;
         this.value = value;
      }
   }

   public final Tile[] cells = new Tile[N * N];
   public long score;
   public boolean won;
   private final Random random;
   private int ids;
   private long[] before;
   private long scoreBefore;

   public Merge(Random random) {
      this.random = random;
      this.add();
      this.add();
   }

   private Merge(Random random, boolean empty) {
      this.random = random;
   }

   /** The cell of a new tile, or -1 if there is no room. */
   int add() {
      List<Integer> free = new ArrayList<>();
      for (int i = 0; i < this.cells.length; i++) {
         if (this.cells[i] == null) {
            free.add(i);
         }
      }

      if (free.isEmpty()) {
         return -1;
      }

      int at = free.get(this.random.nextInt(free.size()));
      this.cells[at] = new Tile(++this.ids, this.random.nextInt(10) == 0 ? 4 : 2);
      return at;
   }

   /** Left, right, up or down (0 to 3), without the new tile. Empty if nothing can go there. */
   public List<Went> slide(int way) {
      List<Went> out = new ArrayList<>();
      Tile[] next = new Tile[N * N];
      long gain = 0L;
      boolean any = false;
      for (int line = 0; line < N; line++) {
         int end = 0;
         Tile last = null;
         boolean joined = false;
         for (int k = 0; k < N; k++) {
            int from = cell(way, line, k);
            Tile t = this.cells[from];
            if (t == null) {
               continue;
            }

            if (last != null && !joined && last.value == t.value) {
               int to = cell(way, line, end - 1);
               out.add(new Went(t.id, t.value, from, to, true));
               last.value *= 2;
               gain += last.value;
               joined = true;
               any = true;
            } else {
               int to = cell(way, line, end++);
               // A copy: the old picture of the board stays what it was until the move is made.
               last = new Tile(t.id, t.value);
               next[to] = last;
               out.add(new Went(t.id, t.value, from, to, false));
               joined = false;
               any |= to != from;
            }
         }
      }

      if (!any) {
         return List.of();
      }

      this.before = new long[N * N];
      for (int i = 0; i < next.length; i++) {
         this.before[i] = this.cells[i] == null ? 0L : this.cells[i].value;
      }

      this.scoreBefore = this.score;
      System.arraycopy(next, 0, this.cells, 0, next.length);
      this.score += gain;
      return out;
   }

   private static int cell(int way, int line, int k) {
      return switch (way) {
         case 0 -> line * N + k;
         case 1 -> line * N + N - 1 - k;
         case 2 -> k * N + line;
         default -> (N - 1 - k) * N + line;
      };
   }

   /** One move back, once. */
   public boolean undo() {
      if (this.before == null) {
         return false;
      }

      for (int i = 0; i < this.cells.length; i++) {
         this.cells[i] = this.before[i] == 0L ? null : new Tile(++this.ids, (int)this.before[i]);
      }

      this.score = this.scoreBefore;
      this.before = null;
      return true;
   }

   public int highest() {
      int most = 0;
      for (Tile t : this.cells) {
         most = t == null ? most : Math.max(most, t.value);
      }

      return most;
   }

   public boolean stuck() {
      for (int i = 0; i < this.cells.length; i++) {
         Tile t = this.cells[i];
         if (t == null || i % N < N - 1 && this.cells[i + 1] != null && this.cells[i + 1].value == t.value || i + N < N * N && this.cells[i + N] != null && this.cells[i + N].value == t.value) {
            return false;
         }
      }

      return true;
   }

   String write() {
      StringBuilder s = new StringBuilder().append(this.score).append(';').append(this.won ? 1 : 0);
      for (Tile t : this.cells) {
         s.append(';').append(t == null ? 0 : t.value);
      }

      return s.toString();
   }

   static Merge read(String s, Random random) {
      try {
         String[] p = s.split(";");
         Merge m = new Merge(random, true);
         m.score = Long.parseLong(p[0]);
         m.won = p[1].equals("1");
         for (int i = 0; i < N * N; i++) {
            int v = Integer.parseInt(p[i + 2]);
            if (v != 0) {
               if (v < 2 || v > 1 << 17 || Integer.bitCount(v) != 1) {
                  return null;
               }

               m.cells[i] = new Tile(++m.ids, v);
            }
         }

         return m.score < 0L || m.highest() == 0 ? null : m;
      } catch (RuntimeException e) {
         return null;
      }
   }
}
