package dev.ossphone.sport;

import dev.ossphone.kart.Workshop;
import dev.ossphone.rush.Pose;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.Random;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * What lives on a golf course: a few people near the green who clap, animals that graze and run from it, ducks,
 * birds, fish and butterflies. Only to look at: nothing here changes how a ball flies, and each phone has its own.
 */
abstract class Wildlife extends Workshop {
   private static final String[] COATS = {"#E4574C", "#F2B33D", "#4C8DE4", "#F4F2EC", "#5DBB63", "#8E5BD0", "#E77FB3", "#39404E"};
   private static final String[] SKINS = {"#E8B98F", "#C98E62", "#8A5A3B", "#F0CBA8"};
   private static final String[] WINGS = {"#FFB02E", "#FFFFFF", "#6FB7FF", "#FF7FA8"};
   private static final double SCARE = 13.0;

   private enum Kind { SHEEP, COW, RABBIT, DEER, FOX, FLAMINGO, TURTLE }

   private static final class Beast {
      final Kind kind;
      double x;
      double z;
      double way;
      double t;
      double fright;
      boolean walks;
      final double homeX;
      final double homeZ;

      Beast(Kind kind, double x, double z, double way, double t) {
         this.kind = kind;
         this.x = this.homeX = x;
         this.z = this.homeZ = z;
         this.way = way;
         this.t = t;
      }
   }

   /** Somebody near the green: x, y, z and which way the others of the group stand. */
   private record Guest(double x, double y, double z, double way, int who) {
   }

   private record Pond(double x, double z, double rx, double rz, double y) {
   }

   /** Things to hear, for the app: the name, how loud, how high. */
   public final Queue<Object[]> noises = new ConcurrentLinkedQueue<>();
   private final Random luck = new Random();
   private Hole on;
   private final List<Beast> beasts = new ArrayList<>();
   private final List<Guest> guests = new ArrayList<>();
   private final List<Pond> ponds = new ArrayList<>();
   /** Places in the sea where a dolphin may jump. */
   private final List<double[]> deep = new ArrayList<>();
   /** Birds that were startled out of a tree: x, y, z, vx, vy, vz, seconds. */
   private final List<double[]> startled = new ArrayList<>();
   private final double[] flock = new double[6];
   private double flockIn = 2.0;
   private double chirpIn = 3.0;
   private double jumpIn = 4.0;
   private double[] jump;
   private double clap;
   private double sigh;
   private double time;
   private double step;

   protected Wildlife(int w, int h, double fine) {
      super(w, h, fine);
   }

   private static double soft(double t) {
      double k = Math.max(0.0, Math.min(1.0, t));
      return k * k * (3.0 - 2.0 * k);
   }

   private void noise(String name, double volume, double pitch) {
      if (this.noises.size() < 12) {
         this.noises.add(new Object[]{name, volume, pitch});
      }
   }

   // ------------------------------------------------------------ who is where

   private void settle(Hole h) {
      this.on = h;
      this.beasts.clear();
      this.guests.clear();
      this.ponds.clear();
      this.deep.clear();
      this.startled.clear();
      this.jump = null;
      this.clap = this.sigh = 0.0;
      Random r = new Random(h.name.hashCode());
      Kind[] kinds = switch (h.course) {
         case PLAINS -> new Kind[]{Kind.SHEEP, Kind.SHEEP, Kind.COW, Kind.RABBIT};
         case FOREST -> new Kind[]{Kind.DEER, Kind.RABBIT, Kind.FOX, Kind.DEER};
         case ISLES -> new Kind[]{Kind.FLAMINGO, Kind.FLAMINGO, Kind.TURTLE};
      };
      double long_ = h.length();
      for (int i = 0; i < 12; i++) {
         // One herd is seen from the tee, the others all along the way, just where the long grass begins.
         double far = i < 2 ? 24.0 + i * 10.0 : i == 11 ? long_ - 30.0 : 21.0 + (long_ - 60.0) * (i - 1 + r.nextDouble() * 0.6) / 11.0;
         double side = i % 2 == 0 ? -1.0 : 1.0;
         double off = i < 2 ? 7.0 + i * 3.0 : 9.0;
         double[] p = h.along(far, side * off);
         while (off < 42.0 && (h.ground(p[0], p[1]) != Hole.Ground.ROUGH && h.ground(p[0], p[1]) != Hole.Ground.OUT)) {
            off += 1.5;
            p = h.along(far, side * off);
         }

         p = h.along(far, side * (off + 2.5));
         if (i < 2) {
            // Beside where the player looks from the tee, however the fairway bends.
            double look = Math.atan2(h.cupX, h.cupZ);
            for (double turn = 0.3; turn < 0.75; turn += 0.05) {
               p = new double[]{Math.sin(look + side * turn) * (far + 2.0), Math.cos(look + side * turn) * (far + 2.0)};
               Hole.Ground on = h.ground(p[0], p[1]);
               if (on == Hole.Ground.ROUGH || on == Hole.Ground.OUT) {
                  break;
               }
            }
         }

         Kind kind = kinds[r.nextInt(kinds.length)];
         // Some of the same kind stand together.
         int herd = kind == Kind.FOX || kind == Kind.TURTLE ? 1 : 2 + r.nextInt(2);
         for (int k = 0; k < herd; k++) {
            double x = p[0] + r.nextGaussian() * 2.4;
            double z = p[1] + r.nextGaussian() * 2.4;
            // Not one inside another.
            if (this.free(h, x, z) && this.beasts.stream().allMatch(b -> Math.hypot(b.x - x, b.z - z) > 1.9)) {
               this.beasts.add(new Beast(kind, x, z, r.nextDouble() * 6.28, r.nextDouble() * 20.0));
            }
         }
      }

      for (Hole.Blob b : h.blobs) {
         if (b.ground() == Hole.Ground.WATER && this.ponds.size() < 7) {
            this.ponds.add(new Pond(b.x(), b.z(), b.rx(), b.rz(), h.height(b.x(), b.z())));
         }
      }

      if (h.course == Hole.Course.ISLES) {
         for (double s = 30.0; s < long_; s += 26.0) {
            for (int side = -1; side <= 1; side += 2) {
               for (double off = 34.0; off < 75.0; off += 12.0) {
                  double[] p = h.along(s, side * off);
                  if (h.ground(p[0], p[1]) == Hole.Ground.WATER && h.ground(p[0] + 5.0, p[1]) == Hole.Ground.WATER && h.ground(p[0] - 5.0, p[1]) == Hole.Ground.WATER) {
                     this.deep.add(p);
                     break;
                  }
               }
            }
         }
      }

      if (h.par == 3) {
         // The school has no visitors.
         return;
      }

      double[] g = h.along(long_, 0.0);
      double[] f = h.along(long_ - 20.0, 0.0);
      double way = Math.atan2(g[0] - f[0], g[1] - f[1]);
      // A few small groups, far from each other, who talk among themselves.
      double[][] groups = {{-1.45, 21.0, 2}, {0.5, 25.0, 3}, {1.75, 20.0, 2}};
      int who = r.nextInt(40);
      for (double[] o : groups) {
         double a = way + o[0] + r.nextGaussian() * 0.12;
         double x = g[0] + Math.sin(a) * o[1];
         double z = g[1] + Math.cos(a) * o[1];
         double first = r.nextDouble() * 6.28;
         for (int i = 0; i < o[2]; i++) {
            double b = first + i * 6.28 / o[2] + r.nextGaussian() * 0.15;
            double px = x + Math.sin(b) * 0.85;
            double pz = z + Math.cos(b) * 0.85;
            who += 5;
            if (this.free(h, px, pz)) {
               this.guests.add(new Guest(px, h.height(px, pz), pz, b + Math.PI, who));
            }
         }
      }
   }

   private boolean free(Hole h, double x, double z) {
      Hole.Ground g = h.ground(x, z);
      if (g == Hole.Ground.WATER || g == Hole.Ground.SAND && h.course != Hole.Course.ISLES || g == Hole.Ground.GREEN) {
         return false;
      }

      for (Hole.Tree t : h.trees) {
         if (Math.abs(t.x() - x) < 1.4 && Math.abs(t.z() - z) < 1.4) {
            return false;
         }
      }

      return true;
   }

   // ------------------------------------------------------------ what they notice

   /** The ball was hit hard here, or came down here: whoever is near runs, and birds fly up. */
   protected void startle(double x, double y, double z, boolean tree) {
      if (this.on == null) {
         return;
      }

      boolean any = false;
      for (Beast b : this.beasts) {
         double d = Math.hypot(b.x - x, b.z - z);
         if (d < SCARE && b.kind != Kind.TURTLE) {
            b.fright = 1.6 + this.luck.nextDouble();
            b.way = Math.atan2(b.x - x, b.z - z) + this.luck.nextGaussian() * 0.35;
            any |= b.kind == Kind.SHEEP;
         }
      }

      if (any) {
         this.noise("entity.sheep.ambient", 0.35, 1.1);
      }

      if (tree && this.startled.size() < 14) {
         for (int i = 0; i < 6; i++) {
            double a = this.luck.nextDouble() * 6.28;
            this.startled.add(new double[]{x, y + 0.5, z, Math.sin(a) * (3.0 + this.luck.nextDouble() * 2.0), 3.2 + this.luck.nextDouble() * 1.8, Math.cos(a) * (3.0 + this.luck.nextDouble() * 2.0), 0.0});
         }

         this.noise("entity.parrot.fly", 0.6, 1.2);
      }
   }

   /** The ball lies still, {@code left} metres from the hole; or it is in it. */
   protected void judged(double left, boolean putt, boolean in) {
      if (this.guests.isEmpty()) {
         return;
      }

      if (in) {
         this.clap = 4.0;
         this.noise("entity.villager.celebrate", 0.5, 1.1);
         this.noise("entity.villager.yes", 0.4, 0.9);
      } else if (putt && left < 0.9) {
         this.sigh = 2.0;
         this.noise("entity.villager.no", 0.45, 0.8);
      } else if (!putt && left < 9.0) {
         this.clap = 2.4;
         this.noise("entity.villager.yes", 0.45, 1.1);
      }
   }

   // ------------------------------------------------------------ the picture

   /**
    * Everything that lives on this hole.
    *
    * @param ball where the ball is, or null if nobody plays
    */
   protected void life(Hole h, double[] ball, double now, double dt) {
      if (this.on != h) {
         this.settle(h);
      }

      this.time = now;
      this.step = Math.min(0.1, Math.max(0.0, dt));
      this.clap = Math.max(0.0, this.clap - this.step);
      this.sigh = Math.max(0.0, this.sigh - this.step);
      this.gallery();
      for (Beast b : this.beasts) {
         this.beast(h, b);
      }

      this.ducks(ball);
      this.birds(h);
      this.butterflies(h);
      if (!this.deep.isEmpty()) {
         this.dolphin(h);
      }

      this.chirpIn -= this.step;
      if (this.chirpIn < 0.0 && ball != null) {
         this.chirpIn = 5.0 + this.luck.nextDouble() * 9.0;
         this.noise(h.course == Hole.Course.ISLES && this.luck.nextBoolean() ? "entity.dolphin.ambient_water" : "entity.parrot.ambient", 0.13, 1.1 + this.luck.nextDouble() * 0.5);
      }
   }

   private double away(double x, double z) {
      return Math.hypot(x - this.eyeX, z - this.eyeZ);
   }

   private void gallery() {
      for (Guest g : this.guests) {
         double d = this.away(g.x, g.z);
         if (d > 230.0 || this.hidden(g.x, g.y + 1.0, g.z, 1.6)) {
            continue;
         }

         int n = Math.floorMod(g.who * 7919 + 13, 97);
         double beat = this.time * 7.0 + n;
         double hop = this.clap > 0.0 && n % 3 != 0 ? Math.abs(Math.sin(beat)) * 0.2 * Math.min(1.0, this.clap) : 0.0;
         if (d > 42.0) {
            // From afar two blocks are a person.
            double s = Math.max(1.0, d / 130.0);
            this.block(COATS[n % COATS.length], g.x - 0.24 * s, g.y + hop, g.z - 0.16 * s, g.x + 0.24 * s, g.y + hop + 1.35 * s, g.z + 0.16 * s);
            this.block(SKINS[n % SKINS.length], n % 2 == 0 ? "#3A2A1E" : "#8A5A2B", 1.05, g.x - 0.2 * s, g.y + hop + 1.35 * s, g.z - 0.2 * s, g.x + 0.2 * s, g.y + hop + 1.78 * s, g.z + 0.2 * s);
            continue;
         }

         // They look at one another, and now and then somewhere else; never at who plays.
         double look = Math.sin(this.time * 0.35 + n) * 0.35;
         Pose p = idle(this.time + n);
         // One of them talks with a hand.
         double talk = soft(Math.sin(this.time * 0.6 + n * 1.7) * 3.0 - 1.2);
         p = p.towards(new Pose().set(Pose.ARM_R, -0.75 + Math.sin(this.time * 5.0) * 0.18).set(Pose.ELBOW_R, -0.7), talk);
         if (this.clap > 0.0) {
            double k = Math.abs(Math.sin(beat * 1.6));
            p = n % 3 == 0 ? new Pose().set(Pose.ARM_R, -2.8 + k * 0.4).set(Pose.ARM_L, -2.8 + k * 0.4).set(Pose.OUT_R, 0.3).set(Pose.OUT_L, 0.3)
               : new Pose().set(Pose.ARM_R, -1.25).set(Pose.ARM_L, -1.25).set(Pose.OUT_R, -0.15 - 0.35 * k).set(Pose.OUT_L, -0.15 - 0.35 * k).set(Pose.ELBOW_R, -0.5).set(Pose.ELBOW_L, -0.5);
         } else if (this.sigh > 0.0) {
            // Hands to the head.
            double k = soft(Math.min(this.sigh, 2.0 - this.sigh) * 4.0);
            p = p.towards(new Pose().set(Pose.ARM_R, -2.5).set(Pose.ARM_L, -2.5).set(Pose.OUT_R, -0.35).set(Pose.OUT_L, -0.35).set(Pose.ELBOW_R, -1.5).set(Pose.ELBOW_L, -1.5).set(Pose.HEAD, 0.35), k);
         }

         this.shadow(g.x, g.y + 0.03, g.z, 0.4, 0.4, 0.66);
         this.man(1 + n % 9, g.x, g.y + hop, g.z, p.set(Pose.TURN, g.way).set(Pose.LOOK, look));
      }
   }

   // ------------------------------------------------------------ animals

   private void beast(Hole h, Beast b) {
      b.t += this.step;
      double speed = 0.0;
      if (b.fright > 0.0) {
         b.fright -= this.step;
         speed = (b.kind == Kind.DEER ? 8.5 : b.kind == Kind.RABBIT || b.kind == Kind.FOX ? 7.0 : 4.6) * Math.min(1.0, b.fright * 2.0);
      } else {
         // A few steps, then it grazes again.
         boolean walks = b.t % 11.0 < 2.6;
         if (walks && !b.walks) {
            double back = Math.hypot(b.homeX - b.x, b.homeZ - b.z);
            b.way = back > 6.0 ? Math.atan2(b.homeX - b.x, b.homeZ - b.z) : b.way + this.luck.nextGaussian() * 1.2;
         }

         b.walks = walks;
         speed = walks ? b.kind == Kind.TURTLE ? 0.16 : 0.75 : 0.0;
      }

      if (speed > 0.0) {
         double nx = b.x + Math.sin(b.way) * speed * this.step;
         double nz = b.z + Math.cos(b.way) * speed * this.step;
         if (this.free(h, nx, nz)) {
            b.x = nx;
            b.z = nz;
         } else {
            b.way += 1.3;
         }
      }

      double d = this.away(b.x, b.z);
      double y = h.height(b.x, b.z);
      if (d > 120.0 || this.hidden(b.x, y + 0.6, b.z, 1.4)) {
         return;
      }

      double run = b.fright > 0.0 ? 1.0 : 0.0;
      double gait = b.t * (run > 0.0 ? 15.0 : 7.0);
      double hop = run > 0.0 || b.kind == Kind.RABBIT && speed > 0.0 ? Math.abs(Math.sin(gait * 0.5)) * (b.kind == Kind.RABBIT ? 0.22 : 0.16) : 0.0;
      double swing = speed > 0.0 ? Math.sin(gait) : 0.0;
      // 1: the head is down in the grass.
      double graze = speed > 0.0 ? 0.0 : soft(Math.sin(b.t * 0.7) * 2.0 + 0.6);
      this.shadow(b.x, y + 0.03, b.z, b.kind == Kind.RABBIT ? 0.22 : 0.5, b.kind == Kind.RABBIT ? 0.22 : 0.5, 0.68);
      this.stand(b.x, y + hop, b.z, b.way, 0.0, 0.0);
      switch (b.kind) {
         case SHEEP -> {
            this.legs("#C9B79C", 0.2, 0.32, 0.34, 0.09, swing);
            this.part("#F4F1E9", -0.33, 0.3, -0.52, 0.33, 0.92, 0.5);
            this.head("#D8C2A2", "#F4F1E9", 0.17, 0.3, 0.62, 0.86, 0.3, graze);
         }
         case COW -> {
            this.legs("#5A4030", 0.24, 0.45, 0.48, 0.11, swing);
            this.part("#6B4A35", -0.36, 0.55, -0.72, 0.36, 1.2, 0.68);
            this.part("#EFEAE0", -0.37, 0.7, -0.25, 0.37, 1.21, 0.18);
            this.head("#6B4A35", "#EFEAE0", 0.2, 0.36, 0.8, 1.2, 0.5, graze);
         }
         case RABBIT -> {
            this.part("#B08D63", -0.11, 0.05, -0.18, 0.11, 0.27, 0.14);
            this.part("#BD9A6E", -0.08, 0.2, 0.1, 0.08, 0.36, 0.27);
            this.part("#B08D63", -0.07, 0.36, 0.12, -0.02, 0.53, 0.16);
            this.part("#B08D63", 0.02, 0.36, 0.12, 0.07, 0.53, 0.16);
            this.part("#F4F1E9", -0.05, 0.1, -0.24, 0.05, 0.2, -0.17);
         }
         case DEER -> {
            this.legs("#8A5F3A", 0.15, 0.62, 0.36, 0.07, swing);
            this.part("#A9743F", -0.2, 0.7, -0.55, 0.2, 1.14, 0.48);
            this.part("#F4F1E9", -0.1, 0.9, -0.62, 0.1, 1.1, -0.54);
            double up = 1.62 - graze * 1.2;
            double out = 0.66 + graze * 0.22;
            double[] neck = this.at(0.0, 1.05, 0.42);
            double[] top = this.at(0.0, up, out);
            this.beam("#A9743F", 1.0, neck[0], neck[1], neck[2], top[0], top[1], top[2], 0.12, 0.09);
            this.part("#B5814B", -0.1, up - 0.06, out - 0.1, 0.1, up + 0.17, out + 0.28, 0.65, 0.05);
            if (d < 60.0) {
               for (int s = -1; s <= 1; s += 2) {
                  double[] a = this.at(s * 0.06, up + 0.15, out);
                  double[] m = this.at(s * 0.24, up + 0.42, out - 0.06);
                  double[] e = this.at(s * 0.2, up + 0.7, out + 0.05);
                  this.beam("#E6D6B5", 1.0, a[0], a[1], a[2], m[0], m[1], m[2], 0.025, 0.02);
                  this.beam("#E6D6B5", 1.0, m[0], m[1], m[2], e[0], e[1], e[2], 0.02, 0.012);
               }
            }
         }
         case FOX -> {
            this.legs("#3A2A24", 0.1, 0.24, 0.24, 0.05, swing);
            this.part("#E27B2C", -0.14, 0.24, -0.36, 0.14, 0.5, 0.3);
            this.part("#E27B2C", -0.08, 0.3, -0.78, 0.08, 0.46, -0.36);
            this.part("#F7F2EA", -0.081, 0.299, -0.9, 0.081, 0.461, -0.76);
            this.head("#E27B2C", "#F7F2EA", 0.13, 0.24, 0.36, 0.52, 0.22, graze * 0.7);
         }
         case FLAMINGO -> {
            double sway = Math.sin(b.t * 0.9) * 0.04;
            for (int s = -1; s <= 1; s += 2) {
               double[] a = this.at(s * 0.07, 0.0, s * swing * 0.12);
               double[] e = this.at(s * 0.07, 0.74, 0.0);
               this.beam("#F08A8A", 1.0, a[0], a[1], a[2], e[0], e[1], e[2], 0.018, 0.02);
            }

            this.part("#FF9DB0", -0.15, 0.72, -0.34, 0.15, 1.02, 0.2, 0.7, 0.03);
            double up = 1.52 - graze * 1.25;
            double[] a = this.at(0.0, 0.94, 0.16);
            double[] m = this.at(sway, 1.18 - graze * 0.3, 0.36 + graze * 0.1);
            double[] e = this.at(sway, up, 0.27 + graze * 0.24);
            this.beam("#FF9DB0", 1.0, a[0], a[1], a[2], m[0], m[1], m[2], 0.055, 0.045);
            this.beam("#FF9DB0", 1.0, m[0], m[1], m[2], e[0], e[1], e[2], 0.045, 0.04);
            this.part("#FFB1C0", sway - 0.06, up - 0.05, 0.22 + graze * 0.24, sway + 0.06, up + 0.08, 0.38 + graze * 0.24);
            this.part("#2B2B33", sway - 0.03, up - 0.07, 0.38 + graze * 0.24, sway + 0.03, up + 0.02, 0.5 + graze * 0.24);
         }
         case TURTLE -> {
            this.part("#6FA04C", -0.28, 0.02, -0.26 + swing * 0.03, 0.28, 0.08, 0.26 + swing * 0.03);
            this.part("#4D7A3A", -0.22, 0.07, -0.28, 0.22, 0.26, 0.24, 0.8, 0.06);
            this.part("#7DB057", -0.07, 0.08, 0.22, 0.07, 0.2, 0.4);
         }
      }
   }

   private void legs(String t, double x, double high, double z, double r, double swing) {
      for (int i = 0; i < 4; i++) {
         double sx = (i & 1) == 0 ? -x : x;
         double sz = i < 2 ? -z : z;
         double go = ((i & 1) == 0 == i < 2 ? swing : -swing) * high * 0.4;
         double[] a = this.at(sx, 0.0, sz + go);
         double[] b = this.at(sx, high + 0.1, sz);
         this.beam(t, 0.92, a[0], a[1], a[2], b[0], b[1], b[2], r * 0.8, r);
      }
   }

   private void head(String t, String nose, double r, double long_, double z, double y, double low, double graze) {
      double h = y - graze * (y - low);
      double f = z + graze * 0.08;
      this.part(t, -r, h - r, f - long_ * 0.5, r, h + r, f + long_ * 0.5);
      this.part(nose, -r * 0.6, h - r * 0.9, f + long_ * 0.5, r * 0.6, h, f + long_ * 0.5 + 0.06);
   }

   private void ducks(double[] ball) {
      for (int p = 0; p < this.ponds.size(); p++) {
         Pond o = this.ponds.get(p);
         if (this.away(o.x, o.z) > 110.0) {
            continue;
         }

         for (int i = 0; i < 4; i++) {
            // A mother, and the little ones behind her.
            double a = this.time * 0.1 * (p % 2 == 0 ? 1.0 : -1.0) + p * 1.9 - i * (p % 2 == 0 ? 1.0 : -1.0) * 3.4 / Math.max(6.0, o.rx + o.rz);
            double x = o.x + Math.sin(a) * o.rx * 0.5;
            double z = o.z + Math.cos(a) * o.rz * 0.5;
            if (this.hidden(x, o.y + 0.3, z, 0.7) || this.on.ground(x, z) != Hole.Ground.WATER) {
               continue;
            }

            double s = i == 0 ? 1.0 : 0.55;
            double bob = Math.sin(this.time * 2.2 + i) * 0.02;
            double way = Math.atan2(Math.cos(a) * o.rx, -Math.sin(a) * o.rz) + (p % 2 == 0 ? 0.0 : Math.PI);
            this.stand(x, o.y + 0.02 + bob, z, way, 0.0, 0.0);
            String c = i > 0 ? "#F6D85A" : "#F7F4EC";
            this.part(c, -0.2 * s, 0.0, -0.32 * s, 0.2 * s, 0.26 * s, 0.24 * s, 0.75, 0.0);
            this.part(i > 0 ? c : "#2F8F5B", -0.1 * s, 0.24 * s, 0.12 * s, 0.1 * s, 0.56 * s, 0.32 * s);
            this.part("#F29A2E", -0.07 * s, 0.34 * s, 0.32 * s, 0.07 * s, 0.41 * s, 0.46 * s);
         }
      }
   }

   private void bird(double x, double y, double z, double way, double size, double flap, String c) {
      double s = Math.sin(way);
      double k = Math.cos(way);
      double up = Math.sin(flap) * 0.42 * size;
      double b = 0.17 * size;
      this.beam(c, 0.95, x - s * 0.34 * size, y, z - k * 0.34 * size, x + s * 0.36 * size, y, z + k * 0.36 * size, 0.07 * size, 0.05 * size);
      for (int i = -1; i <= 1; i += 2) {
         double rx = k * i;
         double rz = -s * i;
         double mx = x + rx * 0.45 * size;
         double mz = z + rz * 0.45 * size;
         double ex = x + rx * 0.95 * size - s * 0.12 * size;
         double ez = z + rz * 0.95 * size - k * 0.12 * size;
         this.face(c, 1.0, true, x + s * b, y, z + k * b, mx + s * b, y + up * 0.7, mz + k * b, mx - s * b, y + up * 0.7, mz - k * b, x - s * b, y, z - k * b, 1.0, 1.0);
         this.face(c, 0.88, true, mx + s * b, y + up * 0.7, mz + k * b, ex, y + up * 0.55, ez, ex, y + up * 0.55, ez, mx - s * b, y + up * 0.7, mz - k * b, 1.0, 1.0);
      }
   }

   private void birds(Hole h) {
      String c = h.course == Hole.Course.ISLES ? "#FFFFFF" : h.course == Hole.Course.FOREST ? "#2E3440" : "#4A4E5C";
      this.flockIn -= this.step;
      if (this.flockIn < 0.0) {
         // They cross the sky the player looks at.
         double side = this.luck.nextBoolean() ? 1.0 : -1.0;
         double far = 30.0 + this.luck.nextDouble() * 16.0;
         double way = this.yaw + side * (1.35 + this.luck.nextDouble() * 0.4);
         this.flock[0] = this.eyeX + Math.sin(this.yaw) * far - Math.sin(way) * 52.0;
         this.flock[1] = this.eyeY + 9.0 + this.luck.nextDouble() * 6.0;
         this.flock[2] = this.eyeZ + Math.cos(this.yaw) * far - Math.cos(way) * 52.0;
         this.flock[3] = way;
         this.flock[4] = 14.0;
         this.flock[5] = 5 + this.luck.nextInt(5);
         this.flockIn = 21.0 + this.luck.nextDouble() * 12.0;
      }

      if (this.flock[4] > 0.0) {
         this.flock[4] -= this.step;
         double way = this.flock[3];
         this.flock[0] += Math.sin(way) * 7.5 * this.step;
         this.flock[2] += Math.cos(way) * 7.5 * this.step;
         for (int i = 0; i < (int)this.flock[5]; i++) {
            int row = (i + 1) / 2;
            double off = (i % 2 == 0 ? 1.0 : -1.0) * row * 1.7;
            double x = this.flock[0] - Math.sin(way) * row * 1.5 + Math.cos(way) * off;
            double z = this.flock[2] - Math.cos(way) * row * 1.5 - Math.sin(way) * off;
            double y = this.flock[1] + Math.sin(this.time * 1.3 + i) * 0.3;
            if (!this.hidden(x, y, z, 1.5)) {
               this.bird(x, y, z, way, 1.15, this.time * 8.0 + i * 0.8, c);
            }
         }
      }

      for (int i = this.startled.size() - 1; i >= 0; i--) {
         double[] b = this.startled.get(i);
         b[6] += this.step;
         if (b[6] > 5.0) {
            this.startled.remove(i);
            continue;
         }

         for (int k = 0; k < 3; k++) {
            b[k] += b[k + 3] * (1.0 + b[6] * 0.5) * this.step;
         }

         if (!this.hidden(b[0], b[1], b[2], 1.0)) {
            this.bird(b[0], b[1], b[2], Math.atan2(b[3], b[5]), 0.62, this.time * 24.0 + i, c);
         }
      }
   }

   private void butterflies(Hole h) {
      double cx = this.eyeX + Math.sin(this.yaw) * 7.0;
      double cz = this.eyeZ + Math.cos(this.yaw) * 7.0;
      for (int i = 0; i < 5; i++) {
         // Each has a patch of the course it stays over; the nearest patch to the player is the one that is seen.
         double px = Math.floor(cx / 9.0 + i * 0.37) * 9.0 + 4.0 + Math.sin(i * 2.4) * 3.0;
         double pz = Math.floor(cz / 9.0 + i * 0.61) * 9.0 + 4.0 + Math.cos(i * 1.7) * 3.0;
         double t = this.time * 0.6 + i * 2.1;
         double x = px + Math.sin(t) * 1.6 + Math.sin(t * 2.7) * 0.4;
         double z = pz + Math.cos(t * 0.8) * 1.6;
         Hole.Ground g = h.ground(x, z);
         if (g == Hole.Ground.WATER || g == Hole.Ground.SAND || g == Hole.Ground.GREEN || this.away(x, z) > 24.0 || this.away(x, z) < 1.6) {
            continue;
         }

         double y = h.height(x, z) + 0.75 + Math.sin(t * 3.1) * 0.3;
         if (this.hidden(x, y, z, 0.3)) {
            continue;
         }

         double f = Math.abs(Math.sin(this.time * 13.0 + i)) * 0.09;
         double w = Math.sqrt(0.0081 - f * f * 0.9);
         String c = WINGS[i % WINGS.length];
         this.face(c, 1.0, true, x, y, z - 0.06, x, y, z + 0.06, x + w, y + f, z + 0.08, x + w, y + f, z - 0.08, 1.0, 1.0);
         this.face(c, 0.92, true, x, y, z - 0.06, x, y, z + 0.06, x - w, y + f, z + 0.08, x - w, y + f, z - 0.08, 1.0, 1.0);
      }
   }

   private void dolphin(Hole h) {
      if (this.jump == null) {
         this.jumpIn -= this.step;
         if (this.jumpIn > 0.0) {
            return;
         }

         // One the player can see, if there is one.
         double[] at = null;
         for (int i = 0; i < 12; i++) {
            double[] p = this.deep.get(this.luck.nextInt(this.deep.size()));
            double d = this.away(p[0], p[1]);
            if (d > 18.0 && d < 95.0 && !this.hidden(p[0], 0.0, p[1], 2.0)) {
               at = p;
               break;
            }
         }

         this.jumpIn = at == null ? 1.0 : 5.0 + this.luck.nextDouble() * 7.0;
         if (at == null) {
            return;
         }

         this.jump = new double[]{at[0], h.height(at[0], at[1]), at[1], this.yaw + (this.luck.nextBoolean() ? 1.5 : -1.5), 0.0};
         this.burst("#DDF6FF", 9, at[0], this.jump[1] + 0.1, at[1], 1.6, 3.0, 0.1, 0.8, 8.0);
      }

      double[] j = this.jump;
      j[4] += this.step;
      double t = j[4] / 1.35;
      if (t >= 1.0) {
         this.burst("#DDF6FF", 14, j[0] + Math.sin(j[3]) * 2.6, j[1] + 0.1, j[2] + Math.cos(j[3]) * 2.6, 2.0, 3.6, 0.11, 0.9, 8.0);
         this.jump = null;
         return;
      }

      double go = -2.6 + 5.2 * t;
      double y = j[1] - 0.5 + 9.0 * t * (1.0 - t);
      this.stand(j[0] + Math.sin(j[3]) * go, y, j[2] + Math.cos(j[3]) * go, j[3], Math.atan(1.5 * (1.0 - 2.0 * t)), 0.0);
      this.part("#5E86A8", -0.26, -0.16, -0.75, 0.26, 0.26, 0.65, 0.8, 0.05);
      this.part("#E6EEF2", -0.2, -0.2, -0.5, 0.2, -0.14, 0.6);
      this.part("#5E86A8", -0.09, -0.08, 0.65, 0.09, 0.05, 0.98);
      this.part("#4B708F", -0.04, 0.24, -0.2, 0.04, 0.55, 0.08);
      this.part("#4B708F", -0.38, -0.02, -1.15, 0.38, 0.06, -0.78);
   }
}
