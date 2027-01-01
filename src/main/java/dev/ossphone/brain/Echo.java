package dev.ossphone.brain;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Remember the order: the pads light up one after the other, and each time there is one more. */
public final class Echo {
   public enum Heard { RIGHT, ROUND, WRONG }

   public final List<Integer> order = new ArrayList<>();
   public int at;
   public int lives = 2;
   public int best;
   private final Random random;

   public Echo(Random random) {
      this.random = random;
      this.more();
   }

   /** Four pads at first, then six, then nine. */
   public int pads() {
      return this.order.size() < 6 ? 4 : this.order.size() < 11 ? 6 : 9;
   }

   public void more() {
      int n = this.pads();
      int next = this.random.nextInt(n);
      int k = this.order.size();
      if (k >= 2 && this.order.get(k - 1) == next && this.order.get(k - 2) == next) {
         // Three times the same is no fun.
         next = (next + 1 + this.random.nextInt(n - 1)) % n;
      }

      this.order.add(next);
      this.at = 0;
   }

   public Heard tap(int pad) {
      if (this.order.get(this.at) != pad) {
         this.at = 0;
         this.lives--;
         return Heard.WRONG;
      }

      if (++this.at < this.order.size()) {
         return Heard.RIGHT;
      }

      this.best = this.order.size();
      return Heard.ROUND;
   }

   /** Seconds for one pad when it is shown: quicker as it gets longer. */
   public double pace() {
      return Math.max(0.24, 0.62 - this.order.size() * 0.022);
   }
}
