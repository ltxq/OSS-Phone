package dev.ossphone.pool;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Plays against the player: looks for balls that can be potted and plays the good shots through in its head. */
final class Bot implements Runnable {
   /** The white ball lies at x, y (where the bot put it, if it may). */
   record Plan(double x, double y, double aim, double power, double spinY) {
   }

   /** A ball that could go into a pocket. */
   record Chance(double aim, double value, double far, double cut) {
   }

   /** How far off it aims at most, by level. */
   private static final double[] MISS = {0.034, 0.011, 0.0022};
   private final Random random = new Random();
   private final List<Ball> balls;
   private final Game.Kind own;
   private final Rules.Want want;
   private final Mode mode;
   private final boolean hand;
   private final boolean broken;
   private final int level;
   private final double aim;
   /** What it came up with; null while it thinks. */
   volatile Plan plan;

   /** Looks at the table as it is now; {@link #run} may then go on elsewhere. */
   Bot(Game g) {
      this.balls = copy(g.balls);
      this.own = g.group[g.turn];
      this.want = g.want(g.turn);
      this.mode = g.mode;
      this.hand = g.hand;
      this.broken = g.broken;
      this.level = g.level;
      this.aim = g.aim;
   }

   private static List<Ball> copy(List<Ball> balls) {
      List<Ball> l = new ArrayList<>();
      for (Ball b : balls) {
         l.add(new Ball(b));
      }

      return l;
   }

   @Override
   public void run() {
      this.plan = this.think();
   }

   Plan think() {
      Ball c = this.balls.get(0);
      if (!this.mode.pockets) {
         return this.carom(c);
      }

      if (!this.broken && this.mode.smash()) {
         return new Plan(c.x, c.y, -Math.PI / 2 + (this.random.nextDouble() - 0.5) * 0.02, 1.0, 0.0);
      }

      if (this.hand) {
         this.put(c);
      }

      double best = -1.0E9;
      double aim = this.aim;
      double power = 0.4;
      double spin = 0.0;
      boolean hard = this.level == 2;
      List<Chance> chances = chances(this.balls, c.x, c.y, this.want);
      for (Chance p : chances.subList(0, Math.min(chances.size(), hard ? 7 : 4))) {
         for (double f : hard ? new double[]{0.8, 1.1, 1.5} : new double[]{1.0}) {
            for (double sy : hard ? new double[]{-0.5, 0.0, 0.4} : new double[]{0.0}) {
               double pw = Math.min(0.95, (0.17 + p.far / 2900.0) * f / Math.sqrt(p.cut));
               double v = this.imagine(p.aim, pw, sy);
               if (v > best) {
                  best = v;
                  aim = p.aim;
                  power = pw;
                  spin = sy;
               }
            }
         }
      }

      if (best < 0.0) {
         // Nothing to pot: at least no foul.
         for (int i = 0; i < 60; i++) {
            double a = i / 60.0 * Math.PI * 2 + this.random.nextDouble() * 0.1;
            double v = this.imagine(a, 0.35, 0.0) - 1.0;
            if (v > best) {
               best = v;
               aim = a;
               power = 0.35;
               spin = 0.0;
            }
         }
      }

      double miss = MISS[this.level];
      double n = (this.random.nextDouble() + this.random.nextDouble() + this.random.nextDouble() - 1.5) / 0.75;
      return new Plan(c.x, c.y, aim + n * miss, Math.min(1.0, power * (1.0 + (this.random.nextDouble() - 0.5) * miss * 4)), spin);
   }

   /** Without pockets: tries many ways around the table, and takes one that also works when it is a little off. */
   private Plan carom(Ball c) {
      int tries = new int[]{110, 260, 700}[this.level];
      long until = System.nanoTime() + 1_600_000_000L;
      double best = -1.0E9;
      double aim = this.aim;
      double power = 0.4;
      double spin = 0.0;
      for (int i = 0; i < tries && System.nanoTime() < until; i++) {
         double a = this.random.nextDouble() * Math.PI * 2;
         double pw = 0.25 + this.random.nextDouble() * (this.mode == Mode.THREE ? 0.65 : 0.4);
         double sy = this.level == 0 ? 0.0 : this.random.nextDouble() - 0.5;
         double v = this.imagine(a, pw, sy);
         if (v > 1.0) {
            v += this.imagine(a + 0.004, pw, sy) + this.imagine(a - 0.004, pw, sy);
         }

         if (v > best) {
            best = v;
            aim = a;
            power = pw;
            spin = sy;
         }
      }

      double n = (this.random.nextDouble() + this.random.nextDouble() + this.random.nextDouble() - 1.5) / 0.75;
      return new Plan(c.x, c.y, aim + n * MISS[this.level] * 1.3, power, spin);
   }

   /** A shot in one of the other games. */
   private double other(List<Ball> bs, Table.Shot e) {
      Rules.Call r = Rules.judge(this.want, bs, e);
      if (r.wins()) {
         return 100.0;
      }

      if (r.foul() != 0) {
         return -10.0 - r.given();
      }

      if (!r.again()) {
         return 0.0;
      }

      double v = 3.0 + r.points() * 0.25;
      if (this.mode.pockets) {
         Ball c = bs.get(0);
         boolean colour = this.mode == Mode.SNOOKER && e.potted.stream().allMatch(n -> n <= 6);
         List<Chance> next = chances(bs, c.x, c.y, new Rules.Want(this.mode, null, colour));
         v += next.isEmpty() ? -0.6 : next.get(0).value;
      }

      return v;
   }

   private void put(Ball c) {
      double best = -1.0E9;
      double bx = c.x;
      double by = c.y;
      for (int i = 0; i < 160; i++) {
         double x = Table.R + this.random.nextDouble() * (Table.W - 2 * Table.R);
         double from = this.mode == Mode.SNOOKER ? Table.LINE : Table.R;
         double y = from + this.random.nextDouble() * (Table.H - Table.R - from);
         if (Table.fits(this.balls, x, y, c)) {
            List<Chance> l = chances(this.balls, x, y, this.want);
            double v = l.isEmpty() ? -1.0 : l.get(0).value;
            if (v > best) {
               best = v;
               bx = x;
               by = y;
            }
         }
      }

      c.x = bx;
      c.y = by;
   }

   static List<Chance> chances(List<Ball> balls, double cx, double cy, Rules.Want want) {
      List<Chance> out = new ArrayList<>();
      for (Ball b : Rules.legal(want, balls, List.of())) {
         for (int i = 0; i < 6; i++) {
            double[] p = Table.POCKETS[i];
            boolean side = i == 2 || i == 3;
            // A little inside the pocket's mouth.
            double px = p[0] + (side ? 8 : 12) * (p[0] < 0 ? 1 : -1);
            double py = side ? p[1] : p[1] + (p[1] < 0 ? 12 : -12);
            double d = Math.hypot(px - b.x, py - b.y);
            double ux = (px - b.x) / d;
            double uy = (py - b.y) / d;
            if (side && Math.abs(ux) < 0.55) {
               continue;
            }

            double gx = b.x - ux * 2 * Table.R;
            double gy = b.y - uy * 2 * Table.R;
            double e = Math.hypot(gx - cx, gy - cy);
            double cut = ((gx - cx) * ux + (gy - cy) * uy) / Math.max(1.0E-6, e);
            boolean inside = gx > Table.R - 1 && gx < Table.W - Table.R + 1 && gy > Table.R - 1 && gy < Table.H - Table.R + 1;
            if (cut >= 0.25 && inside && Table.clear(balls, b.x, b.y, px, py, b.n) && Table.clear(balls, cx, cy, gx, gy, b.n)) {
               out.add(new Chance(Math.atan2(gy - cy, gx - cx), cut * cut * 1.2 - (d + e) / 1500.0, d + e, cut));
            }
         }
      }

      out.sort((a, b) -> Double.compare(b.value, a.value));
      return out;
   }

   /** What a shot would be worth. */
   private double imagine(double aim, double power, double spin) {
      List<Ball> bs = copy(this.balls);
      Table.Shot e = new Table.Shot(!this.mode.pockets);
      Table.strike(bs.get(0), aim, power, 0.0, spin);
      for (int i = 0; i < 9000 && Table.step(bs, e); i++) {
      }

      if (this.mode != Mode.EIGHT) {
         return this.other(bs, e);
      }

      Game.Verdict j = Game.Verdict.of(bs, e, this.own, false);
      if (e.potted.contains(8)) {
         return j.onEight() && j.foul() == 0 ? 100.0 : -100.0;
      }

      if (j.foul() != 0) {
         return -10.0;
      }

      double v = 0.0;
      for (int n : e.potted) {
         v += this.own == null || Game.kind(n) == this.own ? 3.0 : -1.5;
      }

      if (v > 0.0) {
         // And what comes after it.
         Ball c = bs.get(0);
         Game.Kind own = this.own != null ? this.own : Game.kind(e.potted.get(0));
         List<Chance> next = chances(bs, c.x, c.y, new Rules.Want(Mode.EIGHT, own, false));
         v += next.isEmpty() ? -0.6 : next.get(0).value;
      }

      return v;
   }
}
