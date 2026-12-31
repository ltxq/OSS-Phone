package dev.ossphone.sport;

import dev.ossphone.rush.Pose;

/**
 * How the people of the Sports Hub move. Feet that carry stay where they are, hips lead and shoulders and arms come after
 * them, and before anything quick the body goes the other way first. All from the time alone, so that nothing jumps.
 */
final class Poses {
   /** Dots from the hip to the sole, and metres of a dot. */
   private static final double LEG = 12.0;
   private static final double DOT = 0.9375 / 16.0;
   private static final double BENT = 0.14;

   private Poses() {
   }

   static double smooth(double t) {
      double k = Math.max(0.0, Math.min(1.0, t));
      return k * k * (3.0 - 2.0 * k);
   }

   private static double lerp(double a, double b, double t) {
      return a + (b - a) * t;
   }

   /** Quick at first, slower and slower. */
   static double out(double t) {
      double k = 1.0 - Math.max(0.0, Math.min(1.0, t));
      return 1.0 - k * k;
   }

   /** From 0 to 1, a little too far and back again. */
   static double settle(double t) {
      return t <= 0.0 ? 0.0 : 1.0 - Math.exp(-7.0 * t) * (Math.cos(9.0 * t) + 0.78 * Math.sin(9.0 * t));
   }

   /** Always the same number from 0 to 1 for the same two. */
   private static double dice(int a, int b) {
      int n = a * 374761393 + b * 668265263;
      n = (n ^ n >>> 13) * 1274126177;
      return ((n ^ n >>> 16) & 0xFFFF) / 65536.0;
   }

   static Pose add(Pose p, int what, double by) {
      p.v[what] += (float)by;
      return p;
   }

   /** Down on both knees by an angle, the feet staying under the body. */
   private static Pose bend(Pose p, double knee) {
      return p.set(Pose.LEG_R, -knee / 2.0).set(Pose.LEG_L, -knee / 2.0).set(Pose.KNEE_R, knee).set(Pose.KNEE_L, knee).set(Pose.HIPS, LEG * Math.cos(knee / 2.0));
   }

   // ------------------------------------------------------------ walking and running

   private static double reach(double how) {
      return LEG * Math.sin(0.24 + 0.52 * how);
   }

   /** For how much of a round a foot is on the ground: half of it walking, less running. */
   private static double down(double how) {
      return 0.5 - 0.16 * smooth((how - 0.6) / 0.4);
   }

   /** Metres for one round (two steps), so that the feet do not slide. */
   static double cycle(double how) {
      return 2.0 * reach(how) * DOT / down(how);
   }

   /** Walking (0.5) to running (1). {@code t}: a round is 2 pi and takes the way of {@link #cycle}. */
   static Pose stride(double t, double how) {
      double u = t / (Math.PI * 2.0);
      double run = smooth((how - 0.6) / 0.4);
      Pose p = new Pose();
      double a = leg(p, u, how, run, Pose.LEG_R, Pose.KNEE_R);
      double b = leg(p, u + 0.5, how, run, Pose.LEG_L, Pose.KNEE_L);
      double high = Math.max(a, b);
      if (high <= 0.0) {
         // Both feet are off the ground.
         double d = down(how);
         double k = (u - Math.floor(u)) % 0.5;
         k = (k - d) / (0.5 - d);
         double s = reach(how);
         double c = 2.0 * LEG * 0.5 * Math.cos(BENT / 2.0);
         high = Math.sqrt(c * c - s * s) + 3.4 * run * k * (1.0 - k);
      }

      // The right leg is ahead at 0; the hips go with it, the shoulders against it, the arms a little late.
      double w = Math.cos(t);
      double late = Math.cos(t - 0.35);
      double turn = -0.13 * how * w;
      double twist = 0.34 * how * Math.cos(t - 0.15);
      double lean = 0.05 + 0.17 * run + 0.025 * Math.cos(2.0 * t - 0.6);
      double arm = 0.28 + 0.62 * how * how;
      double elbow = lerp(0.3, 1.45, run);
      return p.set(Pose.HIPS, high).set(Pose.TURN, turn).set(Pose.TWIST, twist).set(Pose.LOOK, -(turn + twist) * 0.9).set(Pose.LEAN, lean).set(Pose.HEAD, -lean * 0.7 + 0.03 * Math.cos(2.0 * t - 1.2))
         .set(Pose.ARM_R, late * arm - 0.08).set(Pose.ARM_L, -late * arm - 0.08).set(Pose.ELBOW_R, -elbow - 0.3 * how * Math.max(0.0, -Math.cos(t - 0.75))).set(Pose.ELBOW_L, -elbow - 0.3 * how * Math.max(0.0, Math.cos(t - 0.75)))
         .set(Pose.OUT_R, 0.08).set(Pose.OUT_L, 0.08);
   }

   /** One leg at a place of the round; how high the hips are over its foot, or 0 while it is in the air. */
   private static double leg(Pose p, double u, double how, double run, int hip, int knee) {
      double k = u - Math.floor(u);
      double s = reach(how);
      double d = down(how);
      boolean on = k < d;
      double x;
      double bent;
      if (on) {
         double q = k / d;
         x = s * (1.0 - 2.0 * q);
         bent = BENT + (0.3 + 0.35 * run) * Math.sin(Math.PI * q);
      } else {
         double q = (k - d) / (1.0 - d);
         x = -s + 2.0 * s * smooth(q);
         bent = BENT + (0.85 + 0.95 * run) * Math.sin(Math.PI * Math.pow(q, 0.75));
      }

      double c = LEG * Math.cos(bent / 2.0);
      p.set(hip, -Math.asin(Math.max(-1.0, Math.min(1.0, x / c))) - bent / 2.0).set(knee, bent);
      return on ? Math.sqrt(Math.max(0.0, c * c - x * x)) : 0.0;
   }

   // ------------------------------------------------------------ standing

   /** Stands: breathes, puts the weight on the other leg now and then, looks at this and that. */
   static Pose idle(double now, int seed) {
      double t = now + dice(seed, 3) * 40.0;
      double pace = 0.9 + dice(seed, 5) * 0.25;
      double w = Math.tanh(2.6 * Math.sin(t * 0.62 * pace)) * 0.9;
      double b = Math.sin(t * 1.75 * pace);
      double late = Math.sin(t * 1.75 * pace - 0.7);
      double right = 0.5 - 0.5 * w;
      double left = 0.5 + 0.5 * w;
      // A look somewhere else every few seconds: quick there, then still.
      double g = t * pace / 2.9;
      int n = (int)Math.floor(g);
      double turned = lerp(look(n - 1, seed), look(n, seed), smooth((g - n) * 7.0));
      double follow = lerp(look(n - 1, seed), look(n, seed), smooth((g - n - 0.05) * 3.4));
      return new Pose().set(Pose.HIPS, 11.9).set(Pose.BANK, 0.028 * w).set(Pose.TURN, -0.07 * w).set(Pose.TWIST, 0.09 * w + follow * 0.18).set(Pose.LEAN, 0.03 + 0.014 * b).set(Pose.HEAD, -0.02 - 0.018 * late).set(Pose.LOOK, turned - 0.02 * w)
         .set(Pose.LEG_R, -0.05 - 0.17 * right).set(Pose.KNEE_R, 0.1 + 0.34 * right).set(Pose.LEG_L, -0.05 - 0.17 * left).set(Pose.KNEE_L, 0.1 + 0.34 * left)
         .set(Pose.OUT_R, 0.09 + 0.022 * late).set(Pose.OUT_L, 0.09 + 0.022 * late).set(Pose.ARM_R, 0.03 + 0.04 * late + 0.03 * w).set(Pose.ARM_L, 0.03 + 0.04 * late - 0.03 * w).set(Pose.ELBOW_R, -0.2 - 0.03 * b).set(Pose.ELBOW_L, -0.24 - 0.03 * b);
   }

   private static double look(int n, int seed) {
      double d = dice(n, seed + 11);
      return d < 0.35 ? 0.0 : (d - 0.675) * 1.9;
   }

   /** Whose turn it is not: stands, and in between looks around, stretches, warms up. */
   static Pose rest(double now, int seed) {
      double t = now + seed * 7.3 + 2.6;
      Pose still = idle(now, seed);
      int part = (int)Math.floor(t / 5.2);
      double s = t - part * 5.2;
      if (Math.floorMod(part + seed, 3) == 0) {
         return still;
      }

      double w = Math.sin(s * 2.6);
      double late = Math.sin(s * 2.6 - 0.5);
      Pose p = new Pose();
      switch ((int)(dice(part, seed) * 7.0)) {
         // Arms up, and over to the side; the head comes after.
         case 0 -> p.set(Pose.ARM_R, -2.95).set(Pose.ARM_L, -2.95).set(Pose.OUT_R, -0.2).set(Pose.OUT_L, -0.2).set(Pose.BANK, w * 0.15).set(Pose.HEAD, -0.25).set(Pose.LOOK, late * 0.15).set(Pose.ELBOW_R, -0.15 - 0.15 * late).set(Pose.ELBOW_L, -0.15 + 0.15 * late);
         // Hands on the hips, turning.
         case 1 -> p.set(Pose.ARM_R, 0.35).set(Pose.ARM_L, 0.35).set(Pose.OUT_R, 0.75).set(Pose.OUT_L, 0.75).set(Pose.ELBOW_R, -1.7).set(Pose.ELBOW_L, -1.7).set(Pose.TURN, w * 0.12).set(Pose.TWIST, late * 0.55).set(Pose.LOOK, -late * 0.25);
         // Down to the toes, bouncing.
         case 2 -> bend(p, 0.35).set(Pose.LEAN, 1.2 + w * 0.14).set(Pose.ARM_R, -1.5 - late * 0.1).set(Pose.ARM_L, -1.5 - late * 0.1).set(Pose.HEAD, 0.3 + late * 0.08);
         // Shades the eyes and looks far away.
         case 3 -> p.set(Pose.ARM_R, -2.05).set(Pose.ELBOW_R, -1.75).set(Pose.OUT_R, 0.35).set(Pose.LOOK, Math.sin(s * 1.3) * 0.6).set(Pose.TWIST, Math.sin(s * 1.3 - 0.4) * 0.25).set(Pose.HEAD, -0.08).set(Pose.LEAN, 0.1).set(Pose.LEG_L, -0.22).set(Pose.KNEE_L, 0.4);
         // An arm across the chest.
         case 4 -> p.set(Pose.ARM_R, -1.5).set(Pose.OUT_R, -0.85).set(Pose.ARM_L, -1.3).set(Pose.ELBOW_L, -1.6).set(Pose.OUT_L, -0.2).set(Pose.TWIST, 0.2 + w * 0.08).set(Pose.LOOK, -0.2);
         // Light on the feet, from one to the other.
         case 5 -> {
            double a = Math.sin(s * 9.0);
            double up = Math.abs(Math.cos(s * 9.0));
            bend(p, 0.55 - 0.35 * up);
            add(p, Pose.HIPS, up * 0.5);
            add(add(p, Pose.KNEE_R, Math.max(0.0, a) * 0.9), Pose.LEG_R, -Math.max(0.0, a) * 0.35);
            add(add(p, Pose.KNEE_L, Math.max(0.0, -a) * 0.9), Pose.LEG_L, -Math.max(0.0, -a) * 0.35);
            p.set(Pose.ARM_R, 0.4 * a - 0.2).set(Pose.ARM_L, -0.4 * a - 0.2).set(Pose.ELBOW_R, -1.5).set(Pose.ELBOW_L, -1.5).set(Pose.LEAN, 0.1).set(Pose.TWIST, 0.12 * a);
         }
         // Shoulders up and round.
         default -> p.set(Pose.ARM_R, -0.3 + 0.35 * w).set(Pose.ARM_L, -0.3 + 0.35 * late).set(Pose.OUT_R, 0.75 + 0.3 * late).set(Pose.OUT_L, 0.75 + 0.3 * w).set(Pose.ELBOW_R, -2.2).set(Pose.ELBOW_L, -2.2).set(Pose.LEAN, 0.04 + 0.05 * w);
      }

      // A little the other way first, then there; at the end back into standing.
      double in = settle((s - 0.18) / 0.8) * (1.0 - smooth((s - 4.3) / 0.7));
      double before = Math.sin(Math.PI * Math.min(1.0, s / 0.36)) * 0.07;
      return blend(still, p, in - before);
   }

   /** Like {@link Pose#towards}, but may go a little too far. */
   private static Pose blend(Pose a, Pose b, double t) {
      Pose p = new Pose();
      for (int i = 0; i < Pose.COUNT; i++) {
         p.v[i] = (float)(a.v[i] + (b.v[i] - a.v[i]) * t);
      }

      return p;
   }

   /** Two who talk: one tells with the hands, the other nods; then the other way round. */
   static Pose talk(double now, int pair, boolean first) {
      Pose p = idle(now, pair * 2 + (first ? 0 : 1));
      double t = now + pair * 3.7;
      double turn = Math.sin(t * 0.55);
      double tells = smooth((first ? turn : -turn) * 2.0 + 0.3);
      double a = Math.sin(t * 3.1) * 0.6 + Math.sin(t * 4.7 + 1.0) * 0.4;
      double b = Math.sin(t * 3.1 - 0.9) * 0.5 + Math.sin(t * 5.3) * 0.5;
      add(add(p, Pose.ARM_R, tells * (-0.55 + 0.3 * a)), Pose.ELBOW_R, tells * (-1.0 + 0.35 * b));
      add(add(p, Pose.ARM_L, tells * (-0.35 + 0.22 * b)), Pose.ELBOW_L, tells * (-0.8 + 0.3 * a));
      add(p, Pose.OUT_R, tells * 0.15);
      add(p, Pose.HEAD, (1.0 - tells) * 0.12 * Math.max(0.0, Math.sin(t * 5.0)) * smooth(Math.sin(t * 0.9) * 2.0) + tells * 0.05 * b);
      p.v[Pose.LOOK] *= 0.35F;
      return p;
   }

   // ------------------------------------------------------------ how it went

   private static final double JUMP = 1.15;

   /** Glad (an arm that is up goes outwards with an OUT below 0), {@code t} seconds after it: down, up, and soft in the knees again. Four kinds. */
   static Pose joy(double t, int seed) {
      t = Math.max(0.0, t);
      int kind = Math.floorMod(seed, 4);
      double u = t % JUMP;
      double before = smooth(u / 0.26) * (1.0 - smooth((u - 0.27) / 0.09));
      double r = Math.max(0.0, Math.min(1.0, (u - 0.35) / 0.42));
      double land = smooth((u - 0.75) / 0.07) * (1.0 - smooth((u - 0.84) / 0.3));
      double up = smooth((u - 0.24) / 0.16) * (1.0 - smooth((u - 0.72) / 0.36));
      Pose p = new Pose();
      if (kind == 2) {
         // From one foot to the other, the arms waving after the hips.
         double w = Math.sin(t * 5.6);
         double late = Math.sin(t * 5.6 - 0.6);
         double later = Math.sin(t * 5.6 - 1.1);
         bend(p, 0.35 + 0.25 * Math.cos(t * 11.2));
         return p.set(Pose.TURN, 0.14 * w).set(Pose.BANK, 0.07 * w).set(Pose.TWIST, -0.2 * late).set(Pose.LOOK, 0.1 * later).set(Pose.HEAD, -0.12).set(Pose.ARM_R, -2.7).set(Pose.ARM_L, -2.7).set(Pose.OUT_R, -0.3 + 0.3 * late)
            .set(Pose.OUT_L, -0.3 - 0.3 * late).set(Pose.ELBOW_R, -0.35 - 0.25 * later).set(Pose.ELBOW_L, -0.35 + 0.25 * later);
      }

      double knee = 0.16 + 1.15 * before + 0.95 * land;
      bend(p, knee);
      if (kind == 1) {
         // The fist: up behind the ear, pulled down hard with the knee coming to meet it.
         double pull = smooth((u - 0.3) / 0.12) * (1.0 - smooth((u - 0.7) / 0.4));
         double back = smooth(u / 0.28) * (1.0 - smooth((u - 0.3) / 0.1));
         bend(p, 0.2 + 0.3 * back + 0.25 * pull);
         add(add(p, Pose.LEG_L, -0.95 * pull), Pose.KNEE_L, 1.1 * pull);
         return p.set(Pose.TWIST, 0.3 * back - 0.25 * pull).set(Pose.LOOK, -0.2 * back + 0.15 * pull).set(Pose.LEAN, -0.08 * back + 0.24 * pull).set(Pose.HEAD, -0.2 * back + 0.05 * pull)
            .set(Pose.ARM_R, lerp(lerp(-0.3, -2.4, back), -0.45, pull)).set(Pose.ELBOW_R, lerp(-1.3, -2.1, pull)).set(Pose.OUT_R, 0.12 - 0.35 * back).set(Pose.ARM_L, lerp(-0.2, 0.5, pull)).set(Pose.ELBOW_L, -1.2).set(Pose.OUT_L, 0.25);
      }

      double air = 14.4 * r * (1.0 - r);
      add(p, Pose.HIPS, air);
      double tuck = Math.sin(Math.PI * r);
      add(add(p, Pose.LEG_R, 0.18 * tuck), Pose.KNEE_R, 0.75 * tuck);
      add(add(p, Pose.LEG_L, -0.1 * tuck), Pose.KNEE_L, 0.4 * tuck);
      p.set(Pose.LEAN, 0.34 * before - 0.1 * tuck + 0.2 * land).set(Pose.HEAD, 0.12 * before - 0.3 * up).set(Pose.ARM_R, lerp(0.15 + 0.85 * before, -2.85, up)).set(Pose.ARM_L, lerp(0.15 + 0.75 * before, -2.75, up)).set(Pose.OUT_R, 0.12 - 0.42 * up).set(Pose.OUT_L, 0.12 - 0.42 * up)
         .set(Pose.ELBOW_R, -0.35 - 0.5 * land).set(Pose.ELBOW_L, -0.35 - 0.5 * land);
      if (kind == 3 && (int)(t / JUMP) % 2 == 0) {
         // All the way round.
         p.set(Pose.TWIST, 0.35 * before).set(Pose.TURN, -Math.PI * 2.0 * smooth(r));
      }

      return p;
   }

   /** Not glad. Three kinds. */
   static Pose sad(double t, int seed) {
      t = Math.max(0.0, t);
      double in = settle(t / 1.1);
      double b = Math.sin(t * 1.5);
      Pose p = new Pose();
      switch (Math.floorMod(seed, 3)) {
         // Hangs the head, and shakes it.
         case 0 -> bend(p, 0.3 * in).set(Pose.LEAN, 0.24 * in + 0.015 * b).set(Pose.HEAD, 0.5 * settle((t - 0.12) / 1.1)).set(Pose.LOOK, 0.28 * Math.sin(t * 4.2) * smooth((t - 0.8) / 0.4) * (1.0 - smooth((t - 2.6) / 0.6)))
            .set(Pose.ARM_R, -0.28 * in).set(Pose.ARM_L, -0.26 * in).set(Pose.ELBOW_R, -0.12).set(Pose.ELBOW_L, -0.12);
         // Both hands to the head.
         case 1 -> bend(p, 0.2 + 0.12 * b).set(Pose.LEAN, -0.1 * in).set(Pose.HEAD, 0.2 - 0.42 * in).set(Pose.ARM_R, -2.45 * in).set(Pose.ARM_L, -2.45 * settle((t - 0.05) / 1.1)).set(Pose.ELBOW_R, -2.15 * in).set(Pose.ELBOW_L, -2.15 * in).set(Pose.OUT_R, 0.1 - 0.35 * in).set(Pose.OUT_L, 0.1 - 0.35 * in)
            .set(Pose.TWIST, 0.12 * b);
         // Hands on the hips, looks away.
         default -> bend(p, 0.18).set(Pose.ARM_R, 0.35 * in).set(Pose.ARM_L, 0.35 * in).set(Pose.OUT_R, 0.08 + 0.67 * in).set(Pose.OUT_L, 0.08 + 0.67 * in).set(Pose.ELBOW_R, -1.7 * in).set(Pose.ELBOW_L, -1.7 * in).set(Pose.LEAN, 0.1 * in + 0.02 * b)
            .set(Pose.HEAD, 0.28 * settle((t - 0.2) / 1.1)).set(Pose.LOOK, 0.55 * smooth((t - 0.6) / 0.5)).set(Pose.TWIST, 0.15 * smooth((t - 0.7) / 0.6));
      }

      return p;
   }

   /** Puts a hand at a place before the chest, in dots from the middle between the shoulders: right, up, ahead. */
   static Pose reach(Pose p, boolean right, double x, double y, double z) {
      double side = right ? 1.0 : -1.0;
      double dx = x - 5.0 * side;
      double d = Math.sqrt(dx * dx + y * y + z * z);
      // Four dots down to the elbow and five more to the hand.
      double far = Math.max(3.0, Math.min(8.98, d));
      double elbow = -Math.acos(Math.max(-1.0, Math.min(1.0, (far * far - 41.0) / 40.0)));
      double lift = -Math.asin(Math.max(-1.0, Math.min(1.0, z / d)));
      double roll = Math.atan2(dx, -y);
      return p.set(right ? Pose.ELBOW_R : Pose.ELBOW_L, elbow).set(right ? Pose.ARM_R : Pose.ARM_L, lift - Math.atan2(5.0 * Math.sin(elbow), 4.0 + 5.0 * Math.cos(elbow))).set(right ? Pose.OUT_R : Pose.OUT_L, roll * side);
   }

   // ------------------------------------------------------------ archery

   /** Side on to the target. {@code d}: drawn, {@code up}: the bow is up, {@code gone}: seconds since the arrow left, or less than 0. */
   static Pose archer(double now, double seed, double d, double up, double gone) {
      double breath = Math.sin(now * 1.9 + seed) * (1.0 - 0.85 * d);
      // The hand flies back past the ear when the string is gone, the bow tips over, and only then both come down.
      double loose = gone < 0.0 ? 0.0 : 1.0 - smooth((gone - 0.55) / 0.7);
      double open = gone < 0.0 ? 0.0 : out(gone / 0.12) * loose;
      double tip = gone < 0.0 ? 0.0 : Math.sin(Math.PI * Math.min(1.0, gone / 0.7)) * 0.16;
      double hold = Math.max(d, loose);
      double shake = d > 0.95 ? Math.sin(now * 23.0) * 0.004 : 0.0;
      return new Pose().set(Pose.HIPS, 11.85).set(Pose.TURN, Math.PI / 2.0).set(Pose.TWIST, 0.1 * hold).set(Pose.LOOK, -1.35 - 0.1 * hold).set(Pose.HEAD, 0.05 * hold).set(Pose.LEAN, -0.05 * hold + 0.01 * breath)
         .set(Pose.OUT_L, lerp(0.55, 1.56, up) + breath * 0.02 + shake - tip).set(Pose.ELBOW_L, -0.06 - 0.1 * (1.0 - up)).set(Pose.OUT_R, lerp(0.3, 1.5, up) + 0.12 * open).set(Pose.ELBOW_R, lerp(-0.7, -2.45, hold) + 0.85 * open)
         .set(Pose.ARM_R, -0.2 * open).set(Pose.LEG_L, -0.18).set(Pose.LEG_R, 0.14).set(Pose.KNEE_L, 0.08).set(Pose.KNEE_R, 0.04).set(Pose.BANK, -0.02 * hold);
   }
}
