package dev.ossphone.brain;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** Cards face down: two that are alike belong together. */
public final class Pairs {
   private static final int[][] SIZE = {{4, 4}, {4, 5}, {5, 6}};
   public enum Turned { NOTHING, FIRST, PAIR, WRONG }

   public final int level;
   public final int w;
   public final int h;
   public final int[] face;
   public final boolean[] up;
   public final boolean[] found;
   public int tries;
   /** One pair after the other without a mistake. */
   public int row;
   public int first = -1;
   /** Two that don't belong together and still lie open. */
   public int[] wrong;

   public Pairs(int level, Random random) {
      this.level = level;
      this.w = SIZE[level][0];
      this.h = SIZE[level][1];
      int n = this.w * this.h;
      List<Integer> all = new ArrayList<>();
      for (int i = 0; i < n; i++) {
         all.add(i / 2);
      }

      Collections.shuffle(all, random);
      this.face = all.stream().mapToInt(i -> i).toArray();
      this.up = new boolean[n];
      this.found = new boolean[n];
   }

   public Turned turn(int i) {
      if (this.wrong != null) {
         // Who is quick need not wait for them.
         this.cover();
      }

      if (this.up[i] || this.found[i]) {
         return Turned.NOTHING;
      }

      this.up[i] = true;
      if (this.first < 0) {
         this.first = i;
         return Turned.FIRST;
      }

      int a = this.first;
      this.first = -1;
      this.tries++;
      if (this.face[a] == this.face[i]) {
         this.found[a] = true;
         this.found[i] = true;
         this.row++;
         return Turned.PAIR;
      }

      this.row = 0;
      this.wrong = new int[]{a, i};
      return Turned.WRONG;
   }

   /** Turns the wrong two over again. */
   public void cover() {
      if (this.wrong != null) {
         this.up[this.wrong[0]] = false;
         this.up[this.wrong[1]] = false;
         this.wrong = null;
      }
   }

   public boolean done() {
      for (boolean f : this.found) {
         if (!f) {
            return false;
         }
      }

      return true;
   }
}
