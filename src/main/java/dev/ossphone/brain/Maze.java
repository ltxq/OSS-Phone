package dev.ossphone.brain;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/** A maze with one way between any two places. Each is larger than the one before. */
public final class Maze {
   /** Left, right, up, down. */
   public static final int[] DX = {-1, 1, 0, 0};
   public static final int[] DY = {0, 0, -1, 1};
   public final int number;
   public final int w;
   public final int h;
   /** One bit for each way that is open. */
   public final int[] ways;
   public final int exit;
   public final boolean[] star;
   public final boolean[] been;
   public int at;
   public int steps;
   public int stars;

   public Maze(int number, Random random) {
      this.number = number;
      this.w = Math.min(19, 6 + number);
      this.h = Math.min(28, 8 + number * 3 / 2);
      int n = this.w * this.h;
      this.ways = new int[n];
      this.star = new boolean[n];
      this.been = new boolean[n];
      boolean[] seen = new boolean[n];
      ArrayDeque<Integer> path = new ArrayDeque<>();
      path.push(0);
      seen[0] = true;
      while (!path.isEmpty()) {
         int c = path.peek();
         List<Integer> free = new ArrayList<>();
         for (int d = 0; d < 4; d++) {
            int to = this.to(c, d);
            if (to >= 0 && !seen[to]) {
               free.add(d);
            }
         }

         if (free.isEmpty()) {
            path.pop();
            continue;
         }

         int d = free.get(random.nextInt(free.size()));
         int to = this.to(c, d);
         this.ways[c] |= 1 << d;
         this.ways[to] |= 1 << (d ^ 1);
         seen[to] = true;
         path.push(to);
      }

      int[] far = this.far(0);
      int best = 0;
      for (int i = 0; i < n; i++) {
         best = far[i] > far[best] ? i : best;
      }

      this.exit = best;
      this.been[0] = true;
      // The stars lie in dead ends, off the way.
      List<Integer> ends = new ArrayList<>();
      for (int i = 1; i < n; i++) {
         if (Integer.bitCount(this.ways[i]) == 1 && i != best) {
            ends.add(i);
         }
      }

      java.util.Collections.shuffle(ends, random);
      ends.stream().limit(3).forEach(i -> this.star[i] = true);
   }

   /** The place beside, or -1 outside. */
   int to(int c, int d) {
      int x = c % this.w + DX[d];
      int y = c / this.w + DY[d];
      return x < 0 || y < 0 || x >= this.w || y >= this.h ? -1 : y * this.w + x;
   }

   public boolean open(int c, int d) {
      return (this.ways[c] & 1 << d) != 0;
   }

   /** How many steps it is from a place to each other one. */
   int[] far(int from) {
      int[] far = new int[this.w * this.h];
      Arrays.fill(far, -1);
      far[from] = 0;
      ArrayDeque<Integer> q = new ArrayDeque<>(List.of(from));
      while (!q.isEmpty()) {
         int c = q.poll();
         for (int d = 0; d < 4; d++) {
            if (this.open(c, d) && far[this.to(c, d)] < 0) {
               far[this.to(c, d)] = far[c] + 1;
               q.add(this.to(c, d));
            }
         }
      }

      return far;
   }

   public int shortest() {
      return this.far(0)[this.exit];
   }

   /** One step; false at a wall. */
   public boolean step(int d) {
      if (!this.open(this.at, d) || this.done()) {
         return false;
      }

      this.at = this.to(this.at, d);
      this.steps++;
      this.been[this.at] = true;
      if (this.star[this.at]) {
         this.star[this.at] = false;
         this.stars++;
      }

      return true;
   }

   /** Where a swipe ends: at a wall, where a way turns off, at a star or the exit. All places on the way. */
   public List<Integer> run(int d) {
      List<Integer> out = new ArrayList<>();
      while (true) {
         boolean star = this.open(this.at, d) && this.star[this.to(this.at, d)];
         if (!this.step(d)) {
            return out;
         }

         out.add(this.at);
         int turns = this.ways[this.at] & ~(1 << d) & ~(1 << (d ^ 1));
         if (turns != 0 || star || this.done()) {
            return out;
         }
      }
   }

   public boolean done() {
      return this.at == this.exit;
   }

   /** The way from here to the exit, for a hint: the first {@code n} ways to go. */
   public List<Integer> lead(int n) {
      int[] far = this.far(this.exit);
      List<Integer> out = new ArrayList<>();
      int c = this.at;
      while (c != this.exit && out.size() < n) {
         for (int d = 0; d < 4; d++) {
            if (this.open(c, d) && far[this.to(c, d)] == far[c] - 1) {
               c = this.to(c, d);
               out.add(c);
               break;
            }
         }
      }

      return out;
   }
}
