package dev.ossphone.brain;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Minesweeper. The mines are laid at the first tap, so that it never hits one and always opens a field. */
public final class Mines {
   private static final int[][] SIZE = {{8, 10, 10}, {9, 13, 20}, {11, 16, 36}};
   public final int level;
   public final int w;
   public final int h;
   public final int count;
   public final boolean[] mine;
   public final boolean[] open;
   public final boolean[] flag;
   public boolean laid;
   public boolean lost;
   public double seconds;
   private final Random random;

   public Mines(int level, Random random) {
      this.level = level;
      this.w = SIZE[level][0];
      this.h = SIZE[level][1];
      this.count = SIZE[level][2];
      this.mine = new boolean[this.w * this.h];
      this.open = new boolean[this.w * this.h];
      this.flag = new boolean[this.w * this.h];
      this.random = random;
   }

   List<Integer> around(int cell) {
      List<Integer> out = new ArrayList<>();
      for (int dy = -1; dy <= 1; dy++) {
         for (int dx = -1; dx <= 1; dx++) {
            int x = cell % this.w + dx;
            int y = cell / this.w + dy;
            if ((dx != 0 || dy != 0) && x >= 0 && y >= 0 && x < this.w && y < this.h) {
               out.add(y * this.w + x);
            }
         }
      }

      return out;
   }

   public int near(int cell) {
      return (int)this.around(cell).stream().filter(i -> this.mine[i]).count();
   }

   public int flags() {
      int n = 0;
      for (boolean f : this.flag) {
         n += f ? 1 : 0;
      }

      return n;
   }

   private void lay(int first) {
      List<Integer> free = new ArrayList<>();
      List<Integer> round = this.around(first);
      for (int i = 0; i < this.mine.length; i++) {
         if (i != first && !round.contains(i)) {
            free.add(i);
         }
      }

      java.util.Collections.shuffle(free, this.random);
      free.subList(0, this.count).forEach(i -> this.mine[i] = true);
      this.laid = true;
   }

   /** Opens a cell, or around a number whose mines are all marked. What was opened, in the order in which it spreads. */
   public List<Integer> tap(int cell) {
      if (this.lost || this.won() || this.flag[cell]) {
         return List.of();
      }

      if (!this.laid) {
         this.lay(cell);
      }

      List<Integer> out = new ArrayList<>();
      if (this.open[cell]) {
         List<Integer> round = this.around(cell);
         if (round.stream().filter(i -> this.flag[i]).count() == this.near(cell)) {
            round.forEach(i -> this.spread(i, out));
         }
      } else {
         this.spread(cell, out);
      }

      return out;
   }

   private void spread(int first, List<Integer> out) {
      if (this.open[first] || this.flag[first]) {
         return;
      }

      int at = out.size();
      this.open[first] = true;
      out.add(first);
      for (; at < out.size(); at++) {
         int c = out.get(at);
         if (this.mine[c]) {
            this.lost = true;
         } else if (this.near(c) == 0) {
            for (int n : this.around(c)) {
               if (!this.open[n] && !this.flag[n]) {
                  this.open[n] = true;
                  out.add(n);
               }
            }
         }
      }
   }

   public boolean mark(int cell) {
      if (this.lost || this.won() || this.open[cell]) {
         return false;
      }

      this.flag[cell] = !this.flag[cell];
      return true;
   }

   public boolean won() {
      if (!this.laid || this.lost) {
         return false;
      }

      for (int i = 0; i < this.mine.length; i++) {
         if (!this.mine[i] && !this.open[i]) {
            return false;
         }
      }

      return true;
   }

   String write() {
      StringBuilder s = new StringBuilder().append(this.level).append(';').append((int)this.seconds).append(';').append(this.laid ? 1 : 0).append(';');
      for (int i = 0; i < this.mine.length; i++) {
         s.append((char)('0' + (this.mine[i] ? 1 : 0) + (this.open[i] ? 2 : 0) + (this.flag[i] ? 4 : 0)));
      }

      return s.toString();
   }

   static Mines read(String s, Random random) {
      try {
         String[] p = s.split(";");
         Mines m = new Mines(Integer.parseInt(p[0]), random);
         m.seconds = Integer.parseInt(p[1]);
         m.laid = p[2].equals("1");
         if (p[3].length() != m.mine.length) {
            return null;
         }

         int n = 0;
         for (int i = 0; i < m.mine.length; i++) {
            int k = p[3].charAt(i) - '0';
            m.mine[i] = (k & 1) != 0;
            m.open[i] = (k & 2) != 0;
            m.flag[i] = (k & 4) != 0;
            n += m.mine[i] ? 1 : 0;
            if (m.mine[i] && m.open[i]) {
               return null;
            }
         }

         return m.laid && n != m.count ? null : m;
      } catch (RuntimeException e) {
         return null;
      }
   }
}
