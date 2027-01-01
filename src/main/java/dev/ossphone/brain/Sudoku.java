package dev.ossphone.brain;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Random;

/** The rules of Sudoku: makes puzzles that have one answer, and knows how far the player is. Cells count from 0, row by row. */
public final class Sudoku {
   /** How many numbers are there at the start, by level. */
   private static final int[] GIVEN = {42, 34, 28};
   private static final int ALL = 0x1FF;
   private static final int MOST_UNDO = 200;

   private record Step(int cell, int value, int notes) {
   }

   public final int level;
   public final int[] answer;
   public final boolean[] given = new boolean[81];
   public final int[] value = new int[81];
   /** One bit for each number that was noted, 1 in the lowest. */
   public final int[] notes = new int[81];
   public int mistakes;
   public int hints;
   public double seconds;
   private final ArrayDeque<Step[]> undo = new ArrayDeque<>();

   Sudoku(int level, int[] answer, int[] puzzle) {
      this.level = level;
      this.answer = answer;
      for (int i = 0; i < 81; i++) {
         this.value[i] = puzzle[i];
         this.given[i] = puzzle[i] != 0;
      }
   }

   public static Sudoku make(int level, Random random) {
      int[] full = new int[81];
      fill(full, random);
      int[] puzzle = full.clone();
      int[] order = new int[81];
      Arrays.setAll(order, i -> i);
      shuffle(order, random);
      int left = 81;
      for (int i : order) {
         // Two that lie opposite go together, as in the papers.
         int j = 80 - i;
         int need = i == j ? 1 : 2;
         if (puzzle[i] == 0 || left - need < GIVEN[level]) {
            continue;
         }

         int a = puzzle[i];
         int b = puzzle[j];
         puzzle[i] = 0;
         puzzle[j] = 0;
         if (answers(puzzle, 2) == 1) {
            left -= need;
         } else {
            puzzle[i] = a;
            puzzle[j] = b;
         }
      }

      return new Sudoku(level, full, puzzle);
   }

   static void shuffle(int[] a, Random random) {
      for (int i = a.length - 1; i > 0; i--) {
         int j = random.nextInt(i + 1);
         int t = a[i];
         a[i] = a[j];
         a[j] = t;
      }
   }

   private static int box(int cell) {
      return cell / 27 * 3 + cell % 9 / 3;
   }

   private static boolean fill(int[] cells, Random random) {
      int cell = tightest(cells);
      if (cell < 0) {
         return true;
      }

      int[] order = {1, 2, 3, 4, 5, 6, 7, 8, 9};
      shuffle(order, random);
      int may = may(cells, cell);
      for (int n : order) {
         if ((may & 1 << n - 1) != 0) {
            cells[cell] = n;
            if (fill(cells, random)) {
               return true;
            }

            cells[cell] = 0;
         }
      }

      return false;
   }

   /** How many answers there are, counting no further than {@code most}. */
   static int answers(int[] puzzle, int most) {
      return count(puzzle.clone(), most);
   }

   private static int count(int[] cells, int most) {
      int cell = tightest(cells);
      if (cell < 0) {
         return 1;
      }

      int found = 0;
      for (int may = may(cells, cell); may != 0 && found < most; may &= may - 1) {
         cells[cell] = Integer.numberOfTrailingZeros(may) + 1;
         found += count(cells, most - found);
      }

      cells[cell] = 0;
      return found;
   }

   /** The empty cell with the fewest numbers that fit, or -1 if none is empty. */
   private static int tightest(int[] cells) {
      int best = -1;
      int least = 10;
      for (int i = 0; i < 81 && least > 1; i++) {
         if (cells[i] == 0) {
            int n = Integer.bitCount(may(cells, i));
            if (n < least) {
               least = n;
               best = i;
            }
         }
      }

      return best;
   }

   private static int may(int[] cells, int cell) {
      int used = 0;
      int r = cell / 9;
      int c = cell % 9;
      int br = r / 3 * 3;
      int bc = c / 3 * 3;
      for (int k = 0; k < 9; k++) {
         used |= bit(cells[r * 9 + k]) | bit(cells[k * 9 + c]) | bit(cells[(br + k / 3) * 9 + bc + k % 3]);
      }

      return ALL & ~used;
   }

   private static int bit(int n) {
      return n == 0 ? 0 : 1 << n - 1;
   }

   public static boolean sees(int a, int b) {
      return a / 9 == b / 9 || a % 9 == b % 9 || box(a) == box(b);
   }

   // ------------------------------------------------------------ playing

   /** Writes a number (again: takes it away), or notes it. False if the cell can't be changed. */
   public boolean put(int cell, int n, boolean note) {
      if (this.given[cell] || this.right(cell) || this.done()) {
         return false;
      }

      if (note) {
         if (this.value[cell] != 0) {
            return false;
         }

         this.keep(cell);
         this.notes[cell] ^= bit(n);
         return true;
      }

      if (this.value[cell] == n) {
         return this.erase(cell);
      }

      this.keepAround(cell);
      this.value[cell] = n;
      this.notes[cell] = 0;
      if (n != this.answer[cell]) {
         this.mistakes++;
      } else {
         this.cross(cell, n);
      }

      return true;
   }

   /** A number that is right needs no note any more where it is seen. */
   private void cross(int cell, int n) {
      for (int i = 0; i < 81; i++) {
         if (sees(cell, i)) {
            this.notes[i] &= ~bit(n);
         }
      }
   }

   public boolean erase(int cell) {
      if (this.given[cell] || this.right(cell) || this.value[cell] == 0 && this.notes[cell] == 0) {
         return false;
      }

      this.keep(cell);
      this.value[cell] = 0;
      this.notes[cell] = 0;
      return true;
   }

   /** Fills in one that is missing: the one that is looked at, or else any. The cell, or -1. */
   public int hint(int looked, Random random) {
      int cell = looked >= 0 && !this.right(looked) ? looked : -1;
      if (cell < 0) {
         int[] open = java.util.stream.IntStream.range(0, 81).filter(i -> !this.right(i)).toArray();
         if (open.length == 0) {
            return -1;
         }

         cell = open[random.nextInt(open.length)];
      }

      this.value[cell] = this.answer[cell];
      this.notes[cell] = 0;
      this.cross(cell, this.answer[cell]);
      this.hints++;
      // What was before can't be had back: it would take the hint along.
      this.undo.clear();
      return cell;
   }

   private void keep(int cell) {
      this.push(new Step[]{new Step(cell, this.value[cell], this.notes[cell])});
   }

   private void keepAround(int cell) {
      this.push(java.util.stream.IntStream.range(0, 81).filter(i -> i == cell || sees(cell, i) && this.notes[i] != 0).mapToObj(i -> new Step(i, this.value[i], this.notes[i])).toArray(Step[]::new));
   }

   private void push(Step[] s) {
      this.undo.push(s);
      if (this.undo.size() > MOST_UNDO) {
         this.undo.removeLast();
      }
   }

   public boolean undo() {
      Step[] s = this.undo.poll();
      if (s == null) {
         return false;
      }

      for (Step one : s) {
         this.value[one.cell] = one.value;
         this.notes[one.cell] = one.notes;
      }

      return true;
   }

   public boolean right(int cell) {
      return this.value[cell] == this.answer[cell];
   }

   public boolean wrong(int cell) {
      return this.value[cell] != 0 && !this.right(cell);
   }

   /** How many of this number are still to be found. */
   public int left(int n) {
      int k = 9;
      for (int i = 0; i < 81; i++) {
         k -= this.value[i] == n && this.right(i) ? 1 : 0;
      }

      return k;
   }

   public boolean done() {
      return Arrays.equals(this.value, this.answer);
   }

   // ------------------------------------------------------------ kept

   String write() {
      StringBuilder s = new StringBuilder().append(this.level).append(';').append(this.mistakes).append(';').append(this.hints).append(';').append((int)this.seconds).append(';');
      for (int i = 0; i < 81; i++) {
         s.append(this.answer[i]);
      }

      s.append(';');
      for (int i = 0; i < 81; i++) {
         s.append(this.given[i] ? 'g' : (char)('0' + this.value[i]));
      }

      s.append(';');
      for (int i = 0; i < 81; i++) {
         s.append(i == 0 ? "" : ",").append(this.notes[i]);
      }

      return s.toString();
   }

   /** Null if that is none. */
   static Sudoku read(String s) {
      try {
         String[] p = s.split(";");
         int[] answer = p[4].chars().map(c -> c - '0').toArray();
         int level = Integer.parseInt(p[0]);
         if (answer.length != 81 || p[5].length() != 81 || level < 0 || level > 2 || !sound(answer)) {
            return null;
         }

         int[] puzzle = new int[81];
         for (int i = 0; i < 81; i++) {
            puzzle[i] = p[5].charAt(i) == 'g' ? answer[i] : 0;
         }

         Sudoku one = new Sudoku(level, answer, puzzle);
         String[] notes = p[6].split(",");
         for (int i = 0; i < 81; i++) {
            if (!one.given[i]) {
               one.value[i] = Math.floorMod(p[5].charAt(i) - '0', 10);
               one.notes[i] = Integer.parseInt(notes[i]) & ALL;
            }
         }

         one.mistakes = Integer.parseInt(p[1]);
         one.hints = Integer.parseInt(p[2]);
         one.seconds = Integer.parseInt(p[3]);
         return one;
      } catch (RuntimeException e) {
         return null;
      }
   }

   static boolean sound(int[] full) {
      for (int i = 0; i < 81; i++) {
         for (int j = i + 1; j < 81; j++) {
            if (full[i] < 1 || full[i] > 9 || full[i] == full[j] && sees(i, j)) {
               return false;
            }
         }
      }

      return true;
   }
}
