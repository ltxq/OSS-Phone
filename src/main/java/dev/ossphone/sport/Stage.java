package dev.ossphone.sport;

import dev.ossphone.kart.Kart;
import dev.ossphone.OssConfig;
import dev.ossphone.rush.Pose;
import java.util.Map;

/** Paints the places of the Sports Hub in 3D: the bowling hall, the archery field, the golf course and the tennis court. */
public final class Stage extends Wildlife {
   private static final Map<String, Integer> PLAIN = Map.ofEntries(Map.entry("block/birch_planks", 0xC0AF79), Map.entry("block/oak_planks", 0xA2834F), Map.entry("block/dark_oak_planks", 0x432B14), Map.entry("block/spruce_planks", 0x735531),
      Map.entry("block/oak_log", 0x6D5532), Map.entry("block/birch_log", 0xD8D7D2), Map.entry("block/spruce_log", 0x3B2611), Map.entry("block/hay_block_side", 0xA68A1E), Map.entry("block/sand", 0xDBCFA3), Map.entry("block/stone", 0x7D7D7D),
      Map.entry("block/smooth_stone", 0x9E9E9E), Map.entry("block/quartz_block_side", 0xEBE5DE), Map.entry("block/iron_block", 0xDCDCDC), Map.entry("environment/clouds", 0xFFFFFF));
   private static final String GRASS = "block/grass_block_top#";
   private static final String LEAVES = "block/oak_leaves#5FA03A";
   private static final String BIRCH = "block/birch_leaves#80A755";
   private static final String SPRUCE = "block/spruce_leaves#4C7A4C";
   private static final int SKY = 0x5FA8F2;
   private static final int HAZE = 0xC9E4F7;
   private static final String[] PIN = {"#F4F2EC", "#F4F2EC", "#FFFFFF", "#F4F2EC", "#D8322C", "#FFFFFF", "#FFFFFF"};
   private static final double[] PIN_AT = {0.0, 0.03, 0.11, 0.2, 0.255, 0.295, 0.345, 0.38};
   private static final double[] PIN_R = {0.027, 0.037, 0.0605, 0.041, 0.025, 0.024, 0.032, 0.012};
   private static final String[][] BALLS = {{"#C9471C", "#FF7A3D", "#FF7A3D", "#FFB27A", "#FF7A3D", "#C9471C"}, {"#1E4C9A", "#3E8BFF", "#3E8BFF", "#8FC0FF", "#3E8BFF", "#1E4C9A"}};
   private static final String[] CROWD = {"#E4574C", "#F2B33D", "#4C8DE4", "#F4F2EC", "#5DBB63", "#8E5BD0", "#E77FB3", "#39404E"};
   private static final String[] FACES = {"#E8B98F", "#C98E62", "#8A5A3B", "#F0CBA8"};

   /** What the app adds to what the match knows. */
   public double aimX;
   public double windup;
   private double now;
   private double dt;
   private double beat;
   private double cheer;
   // The camera moves softly: eye, what it looks at, focal length.
   private final double[] cam = new double[7];
   private boolean cut = true;
   private Match was;
   private Object wasPart;

   private final boolean wide;

   public Stage(int w, int h, double fine) {
      super(w, h, fine);
      this.wide = w > h;
      this.lens = this.wide ? 0.85 : 1.0;
   }

   @Override
   protected int plain(String name) {
      return PLAIN.getOrDefault(name, 0x888888);
   }

   private static double smooth(double t) {
      double k = Math.max(0.0, Math.min(1.0, t));
      return k * k * (3.0 - 2.0 * k);
   }

   private static double lerp(double a, double b, double t) {
      return a + (b - a) * t;
   }

   /** The next picture shows its place at once. */
   public void cut() {
      this.cut = true;
   }

   private void glide(double speed, double... to) {
      double k = this.cut ? 1.0 : 1.0 - Math.exp(-this.dt * speed);
      for (int i = 0; i < 7; i++) {
         this.cam[i] += (to[i] - this.cam[i]) * k;
      }

      this.cut = false;
      this.lookAt(this.cam[0], this.cam[1], this.cam[2], this.cam[3], this.cam[4], this.cam[5], this.cam[6]);
   }

   // ------------------------------------------------------------ the island

   private double manAtX;
   private double manAtZ = -8.0;
   private double manRun;
   private double manSpeed;
   private double manFace = Math.PI;
   private boolean landed;

   /** The island can be shown. */
   public static boolean ready() {
      if (!Island.HERE.ready()) {
         return false;
      }

      synchronized (Stage.class) {
         if (rehearsal == null) {
            rehearsal = dev.ossphone.os.Aside.later(() -> {
               rehearse();
               return true;
            });
            // The first of them would hold up the picture in which golf is chosen.
            dev.ossphone.os.Aside.later(() -> {
               for (Hole.Course c : Hole.Course.values()) {
                  for (int i = 0; i < 3; i++) {
                     Hole.of(c, i);
                  }
               }

               return true;
            });
         }

         return rehearsal.isDone();
      }
   }

   private static java.util.concurrent.CompletableFuture<Boolean> rehearsal;

   /**
    * Java is slow at whatever it does for the first time: the first pictures took a quarter of a second each. So they are
    * painted small and unseen, while the loading page shows.
    */
   private static void rehearse() {
      try {
         Stage s = new Stage(128, 273, 1.0);
         long end = System.nanoTime() + 600_000_000L;
         for (int i = 0; i < 40 && System.nanoTime() < end; i++) {
            s.island(null, i * 0.1, 0.1);
            s.image();
         }

         for (Sport sport : new Sport[]{Sport.BOWLING, Sport.ARCHERY, Sport.TENNIS}) {
            Match m = Match.of(sport, Match.Rival.BOT, 1, "", true, 5L);
            end = System.nanoTime() + 250_000_000L;
            for (int i = 0; i < 20 && System.nanoTime() < end; i++) {
               m.tick(0.03);
               m.events.clear();
               s.play(m, i * 0.03, 0.03);
               s.image();
            }
         }
      } catch (RuntimeException e) {
         // Then the first pictures take longer.
      }
   }

   /** What a place's sign points at. */
   public double[] sign(Sport s) {
      double[] p = Island.PLACE[s.ordinal()];
      double y = switch (s) {
         case BOWLING -> 25.0;
         case ARCHERY -> 13.0;
         case GOLF -> 19.0;
         case TENNIS -> 17.0;
         case KARTS -> 13.0;
      };
      return this.project(p[0], y, p[1]);
   }

   /** After the phone was turned: goes on where the other picture was. */
   public void settle(Stage from) {
      this.landed = from.landed;
      this.manAtX = from.manAtX;
      this.manAtZ = from.manAtZ;
      this.aimX = from.aimX;
      this.tour = from.tour;
      this.wasPart = from.wasPart;
      this.cut = true;
   }

   /** Far out over the sea, behind the name of the game. */
   public boolean title;

   /** Comes down from the sky again. */
   public void arrive() {
      this.landed = false;
   }

   /** The whole island, or ({@code at}) one place of it with the player before it. */
   public void island(Sport at, double now, double dt) {
      this.lens = this.wide ? 0.85 : 1.0;
      this.now = this.motor = now;
      this.dt = dt;
      this.beat += dt;
      this.blowX = 2.2;
      this.blowZ = 0.8;
      this.was = null;
      Island land = Island.HERE;
      if (!this.landed) {
         this.landed = true;
         this.cut = true;
         this.glide(1.0, 40.0, 330.0, -300.0, 0.0, 0.0, 10.0, 290.0);
      }

      double a = Math.sin(now * 0.16) * 0.16;
      if (this.title) {
         double q = now * 0.09;
         double far = this.wide ? 120.0 : 185.0;
         this.glide(1.4, Math.sin(q) * far, this.wide ? 30.0 : 44.0, -Math.cos(q) * far, 0.0, this.wide ? 14.0 : 26.0, 0.0, 290.0);
      } else if (at == null) {
         double far = this.wide ? 118.0 : 146.0;
         double up = this.wide ? 74.0 : 104.0;
         this.glide(2.1, Math.sin(a) * far, up, -Math.cos(a) * far, 0.0, this.wide ? 4.0 : 0.0, this.wide ? -2.0 : -4.0, 290.0);
      } else {
         double[] st = Island.STAND[at.ordinal()];
         double y = land.height(st[0], st[1]);
         // Room for the menu: below, or beside on the right.
         double ex = st[0] + 0.6 + Math.sin(a) * 4.0;
         double ez = st[1] - 8.6;
         this.glide(2.6, ex, y + 3.1, ez, st[0] + (this.wide ? 4.2 : 0.0), y + (this.wide ? 1.7 : -0.6), st[1] + 1.0, 300.0);
      }

      double toX = at == null ? 0.0 : Island.STAND[at.ordinal()][0];
      double toZ = at == null ? -9.0 : Island.STAND[at.ordinal()][1];
      double dx = toX - this.manAtX;
      double dz = toZ - this.manAtZ;
      double d = Math.hypot(dx, dz);
      if (d > 16.0) {
         this.manAtX = toX - dx / d * 13.0;
         this.manAtZ = toZ - dz / d * 13.0;
         d = 13.0;
      }

      // Gets going, runs, and slows down before being there.
      double fast = d > 0.02 ? Math.min(9.0, 0.7 + 3.4 * d) : 0.0;
      this.manSpeed += Math.max(-60.0 * dt, Math.min(20.0 * dt, fast - this.manSpeed));
      double how = 0.5 + 0.5 * smooth((this.manSpeed - 1.6) / 4.0);
      if (d > 0.02) {
         double go = Math.min(d, this.manSpeed * dt);
         this.manAtX += dx / d * go;
         this.manAtZ += dz / d * go;
         this.manRun += go / Poses.cycle(how) * Math.PI * 2.0;
      }

      double runs = smooth(this.manSpeed / 1.5);
      double want = d > 0.35 ? Math.atan2(dx, dz) : Math.PI + (at == null ? 0.0 : 0.12);
      double bend = Math.IEEEremainder(want - this.manFace, Math.PI * 2.0) * (1.0 - Math.exp(-dt * 9.0));
      this.manFace += bend;

      this.sky(0x4BA3F5, 0xBFE6FA, 230.0, 640.0);
      this.land(land.land(), 640.0, 1.0, now);
      for (double[] t : land.trees) {
         this.tree(t[0], land.height(t[0], t[1]), t[1], t[2], (int)t[3]);
      }

      for (double[] t : land.small) {
         this.small(t[0], land.height(t[0], t[1]), t[1], t[2], (int)t[3]);
      }

      this.square();
      this.dome(-34.0, 14.0);
      this.stadium(2.0, 56.0);
      this.range(34.0, 8.0);
      this.links();
      this.circuit();
      this.around();
      double y = land.height(this.manAtX, this.manAtZ);
      this.shadow(this.manAtX, y + 0.03, this.manAtZ, 0.42, 0.42, 0.62);
      Pose p = Poses.rest(now, 0);
      if (at != null) {
         // Ready for it.
         p.set(Pose.ARM_L, 0.0).set(Pose.ELBOW_L, -0.2).set(Pose.OUT_L, 0.12);
      }

      p = p.towards(Poses.stride(this.manRun, how), runs);
      Poses.add(p, Pose.BANK, -runs * Math.max(-0.2, Math.min(0.2, bend / Math.max(dt, 0.004) * 0.05)));
      Poses.add(p, Pose.TURN, this.manFace);

      this.man(0, this.manAtX, y, this.manAtZ, p);
      if (at != null) {
         switch (at) {
            case BOWLING -> {
               double[] h = this.hand(1, 0.0, -2.2, 0.0);
               this.bowl(0, h[0], h[1], h[2], 0.0);
            }
            case ARCHERY -> this.bow(this.hand(1, 0.0, -0.5, 0.0), 0.35, 0.94, 0.0, null);
            case GOLF -> {
               double[] h = this.hand(1, 0.0, 0.0, 0.0);
               this.club(Club.DRIVER, h, new double[]{h[0] + 0.18, y + 0.02, h[2] - 0.12}, 0.0);
            }
            case TENNIS -> this.racket(this.hand(1, 0.0, 0.0, 0.0), this.hand(1, 0.0, -11.0, 5.0), 1.0);
            case KARTS -> {
               // Their kart is ready beside them.
               Kart.Model m = Kart.Model.values()[OssConfig.get().kartModel()];
               double kx = this.manAtX + 1.5;
               double kz = this.manAtZ + 0.7;
               double ky = land.height(kx, kz);
               this.shadow(kx, ky + 0.04, kz, 0.95, 0.95, 0.6);
               this.kart(m, hex(m.color), -1, kx, ky, kz, Math.PI + 0.75, 0.0, 0.0, 0.3, 0.0, 0.0, false);
            }
         }
      }

      // From above they lay over the island: there one looks through them.
      this.clouds(at == null ? 58.0 : 70.0, now, at == null ? 6 : 0);
      this.breeze(this.eyeX + Math.sin(this.yaw) * 14.0, this.eyeZ + Math.cos(this.yaw) * 14.0, land::height, 2.6, 0.9);
      this.sparks(dt);
   }

   private static double[] times(double[] a, double k) {
      double[] b = new double[a.length];
      for (int i = 0; i < a.length; i++) {
         b[i] = a[i] * k;
      }

      return b;
   }

   /** The square: a fountain, flags of every sport, benches. */
   private void square() {
      double y = Island.HERE.height(0.0, 0.0);
      this.lathe(new String[]{"#D9C7A0", "#FFF6E2", "#5FC4F0"}, new double[]{0.0, 0.7, 0.9, 0.72}, new double[]{3.0, 3.1, 2.75, 0.0}, 16, 0.0, y, 0.0, 0.0, 1.0, 0.0, 0.0, 1.0);
      this.lathe(new String[]{"#FFF6E2", "#D9C7A0", "#FFF6E2", "#7FD6F5"}, new double[]{0.7, 1.0, 2.3, 2.6, 2.5}, new double[]{0.7, 0.32, 0.3, 1.2, 0.0}, 10, 0.0, y, 0.0, 0.0, 1.0, 0.0, 0.0, 1.0);
      if (this.random.nextDouble() < this.dt * 40.0) {
         this.burst("#D8F4FF", 2, 0.0, y + 2.6, 0.0, 1.0, 5.2, 0.11, 1.1, 9.0);
      }

      String[] c = {"#FF7A3D", "#F0B32E", "#38B86B", "#3E8BFF", "#9A5BE8"};
      for (int i = 0; i < 10; i++) {
         double a = i * Math.PI / 5.0 + 0.31;
         double x = Math.sin(a) * 10.4;
         double z = Math.cos(a) * 10.4;
         this.flag(x, Island.HERE.height(x, z), z, 5.0, 2.6, 0.9, c[i % 5], 1.7);
      }
   }

   /** The bowling dome with its pin. */
   private void dome(double x, double z) {
      double y = Island.HERE.height(x, z);
      if (this.hidden(x, y + 8.0, z, 20.0)) {
         return;
      }

      this.shadow(x + 3.0, y + 0.04, z, 17.0, 16.0, 0.72);
      double r = 15.0;
      this.lathe(new String[]{"#4B2C9E", "#F7F3FF", "#7A4BE0", "#F7F3FF"}, new double[]{-0.5, 0.7, 2.6, 3.4, 4.0}, new double[]{r, r, r, r + 0.7, r + 0.7}, 24, x, y, z, 0.0, 1.0, 0.0, 0.0, 1.0);
      String[] skin = {"#8E5BF0", "#8E5BF0", "#FF6FA3", "#8E5BF0", "#9C6CF6", "#FFD257"};
      double[] at = new double[7];
      double[] ra = new double[7];
      for (int i = 0; i < 7; i++) {
         double a = i / 6.0 * 1.42;
         at[i] = 4.0 + Math.sin(a) * 9.0;
         ra[i] = Math.cos(a) * r;
      }

      this.lathe(skin, at, ra, 24, x, y, z, 0.0, 1.0, 0.0, 0.0, 1.05);
      // Ribs of white over it.
      for (int k = 0; k < 8; k++) {
         double a = k * Math.PI / 4.0 + 0.39;
         for (int i = 1; i < 7; i++) {
            this.beam("#F7F3FF", 1.0, x + Math.sin(a) * ra[i - 1] * 1.005, y + at[i - 1], z + Math.cos(a) * ra[i - 1] * 1.005, x + Math.sin(a) * ra[i] * 1.005, y + at[i], z + Math.cos(a) * ra[i] * 1.005, 0.22, 0.22);
         }
      }

      this.lathe(PIN, times(PIN_AT, 25.0), times(PIN_R, 25.0), 12, x, y + 12.6, z, 0.0, 1.0, 0.0, 0.4, 1.05);
      // The door, with a ball on either side.
      double f = z - r;
      this.block("#F7F3FF", "#FFFFFF", 1.0, x - 4.6, y, f - 2.6, x + 4.6, y + 5.0, f + 2.0);
      this.block("#FF5D8F", x - 4.9, y + 4.1, f - 2.9, x + 4.9, y + 5.3, f - 2.5);
      this.face("#2A1B5C", 1.0, true, x - 2.6, y + 3.5, f - 2.63, x + 2.6, y + 3.5, f - 2.63, x + 2.6, y, f - 2.63, x - 2.6, y, f - 2.63, 1.0, 1.0);
      this.face("#FFC76B", 1.0, true, x - 2.2, y + 3.1, f - 2.66, x - 0.1, y + 3.1, f - 2.66, x - 0.1, y, f - 2.66, x - 2.2, y, f - 2.66, 1.0, 1.0);
      this.face("#FFC76B", 1.0, true, x + 0.1, y + 3.1, f - 2.66, x + 2.2, y + 3.1, f - 2.66, x + 2.2, y, f - 2.66, x + 0.1, y, f - 2.66, 1.0, 1.0);
      for (int s = -1; s <= 1; s += 2) {
         this.ball(BALLS[s < 0 ? 0 : 1], x + s * 6.0, y + 1.3, f - 2.2, 1.3, 14, 1.0, 0.2, 0.0, 0.6);
      }

      for (int i = 0; i < 9; i++) {
         boolean on = (int)(this.now * 4.0 + i) % 3 == 0;
         this.dot(on ? "#FFF3B0" : "#FFB347", on ? 1.2 : 0.9, x - 4.4 + i * 1.1, y + 4.7, f - 3.0, 0.2);
      }
   }

   /** The tennis stadium, open towards the square. */
   private void stadium(double x, double z) {
      double y = Island.HERE.height(x, z);
      if (this.hidden(x, y + 5.0, z, 30.0)) {
         return;
      }

      String[] seat = {"#2F6FD6", "#FFFFFF", "#2F6FD6", "#FFFFFF"};
      for (int k = 3; k >= 0; k--) {
         double h = 1.3 + k * 1.35;
         double o = 12.2 + k * 1.9;
         double l = 19.0 + k * 1.9;
         this.block("#E8EEF6", seat[k], 1.0, x - o - 1.9, y, z - 15.0, x - o, y + h, z + l + 1.9);
         this.block("#E8EEF6", seat[k], 1.0, x + o, y, z - 15.0, x + o + 1.9, y + h, z + l + 1.9);
         this.block("#E8EEF6", seat[k], 1.0, x - o, y, z + l, x + o, y + h, z + l + 1.9);
         for (int i = 0; i < 15; i++) {
            this.big(x - o - 0.95, y + h, z - 13.5 + i * 2.2, i * 31 + k * 7);
            this.big(x + o + 0.95, y + h, z - 13.5 + i * 2.2, i * 23 + k * 11);
            if (i < 12) {
               this.big(x - 11.0 + i * 2.0, y + h, z + l + 0.95, i * 13 + k * 5);
            }
         }
      }

      this.block("#1F4FA8", x - 20.4, y, z - 15.6, x - 11.8, y + 7.2, z - 15.0);
      this.block("#1F4FA8", x + 11.8, y, z - 15.6, x + 20.4, y + 7.2, z - 15.0);
      for (int s = -1; s <= 1; s += 2) {
         for (int e = -1; e <= 1; e += 2) {
            double lx = x + s * 21.0;
            double lz = z + (e < 0 ? -14.0 : 27.5);
            this.beam("#DDE6F2", 1.0, lx, y, lz, lx, y + 13.0, lz, 0.28, 0.2);
            this.block("#FFFBE0", "#FFFFFF", 1.15, lx - 1.8, y + 12.4, lz - 0.4, lx + 1.8, y + 14.2, lz + 0.4);
         }

         // A tennis ball at the gate.
         double g = x + s * 9.4;
         this.ball(TENNIS, g, y + 1.7, z - 16.6, 1.6, 14, 0.5, 1.0, 0.2, 0.4);
      }

      // The net, and two who play.
      this.sheer(3);
      this.face("#FFFFFF", 0.9, true, x - 7.2, y + 1.3, z, x + 7.2, y + 1.3, z, x + 7.2, y, z, x - 7.2, y, z, 1.0, 1.0);
      this.sheer(0);
      this.face("#FFFFFF", 1.0, true, x - 7.2, y + 1.45, z - 0.02, x + 7.2, y + 1.45, z - 0.02, x + 7.2, y + 1.2, z - 0.02, x - 7.2, y + 1.2, z - 0.02, 1.0, 1.0);
      double u = this.now * 0.55 % 1.0;
      boolean there = (int)(this.now * 0.55) % 2 == 0;
      double bz = there ? lerp(-12.0, 12.0, u) : lerp(12.0, -12.0, u);
      this.dot("#E9FF4A", 1.0, x + Math.sin(this.now * 0.4) * 3.0, y + 1.0 + 3.6 * u * (1.0 - u) * 2.0, z + bz, 0.34);
      for (int s = -1; s <= 1; s += 2) {
         double px = x + Math.sin(this.now * 0.4 + s * 0.25) * 3.0 + 0.7;
         this.shadow(px, y + 0.05, z + s * 12.6, 0.5, 0.45, 0.6);
         this.man(s < 0 ? 4 : 7, px, y, z + s * 12.6, Poses.add(Poses.stride(this.now * 7.0, 0.5), Pose.TURN, s < 0 ? 0.0 : Math.PI));
         this.racket(this.hand(0, 0.0, 0.0, 0.0), this.hand(0, 0.0, -10.0, 3.5), 1.0);
      }
   }

   private static final String[] TENNIS = {"#B7D62E", "#D9F23E", "#D9F23E", "#FFFFFF", "#D9F23E", "#C6E434"};

   /** Someone in the stands, seen from far. */
   private void big(double x, double y, double z, int which) {
      int n = Math.floorMod(which * 7919, 97);
      if (n % 5 == 0 || this.hidden(x, y + 0.6, z, 1.0)) {
         return;
      }

      y += Math.max(0.0, Math.sin(this.beat * 3.0 + n + x * 0.2)) * 0.25;
      this.block(CROWD[n % CROWD.length], x - 0.42, y, z - 0.3, x + 0.42, y + 0.95, z + 0.3);
      this.block(FACES[n % FACES.length], n % 2 == 0 ? "#3A2A1E" : "#8A5A2B", 1.05, x - 0.3, y + 0.95, z - 0.3, x + 0.3, y + 1.5, z + 0.3);
   }

   /** Archery: three big targets, tents and flags. */
   private void range(double x, double z) {
      double y = Island.HERE.height(x, z);
      if (this.hidden(x, y + 3.0, z, 22.0)) {
         return;
      }

      String[] c = {"#F4F2EC", "#22252C", "#3F8FE0", "#E0382E", "#FFD23A"};
      for (int i = -1; i <= 1; i++) {
         double tx = x + i * 6.6;
         double tz = z + 14.0 - Math.abs(i) * 1.5;
         double ty = y + (i == 0 ? 4.4 : 3.6);
         double big = i == 0 ? 3.4 : 2.7;
         for (int s = -1; s <= 1; s += 2) {
            this.beam("block/spruce_log", 1.0, tx + s * big * 0.75, y - 0.3, tz - 0.4, tx + s * 0.4, ty + big, tz + 0.9, 0.16, 0.16);
         }

         this.beam("block/spruce_log", 1.0, tx, y - 0.3, tz + 3.4, tx, ty + big * 0.8, tz + 0.9, 0.16, 0.16);
         this.lathe(new String[]{"block/hay_block_side", "#C9A53A"}, new double[]{0.0, 0.7, 0.71}, new double[]{big * 1.08, big * 1.08, 0.0}, 20, tx, ty, tz, 0.0, 0.0, 1.0, 0.0, 1.0);
         for (int k = 0; k < 5; k++) {
            this.disc(c[k], tx, ty, tz - 0.05 - k * 0.06, big * (1.0 - k * 0.2), 20, true);
         }

         if (i != 0) {
            this.beam("#E9DDBF", 1.0, tx + 0.3, ty + 0.4, tz - 1.9, tx + 0.2, ty + 0.3, tz, 0.07, 0.07);
         }
      }

      for (int i = 0; i < 4; i++) {
         double u = (this.now + i * 1.3) % 5.0;
         double ax = x - 7.2 + i * 4.8;
         this.archer(3 + i, ax, z - 14.5, y, u > 4.0 ? 0.0 : u < 1.2 ? smooth(u / 1.2) : u < 2.6 ? 1.0 : 0.0, u < 2.6, u - 2.6);
      }

      for (int s = -1; s <= 1; s += 2) {
         double tx = x + s * 12.6;
         this.lathe(new String[]{"#FFFFFF", "#F0B32E", "#FFFFFF", "#F0B32E", "#E4574C"}, new double[]{0.0, 2.3, 2.6, 3.4, 4.3, 5.4}, new double[]{2.3, 2.3, 2.9, 2.0, 1.0, 0.05}, 12, tx, y, z - 9.0, 0.0, 1.0, 0.0, 0.0, 1.0);
         for (int i = 0; i < 3; i++) {
            double fz = z - 4.0 + i * 9.0;
            this.flag(x + s * 11.2, Island.HERE.height(x + s * 11.2, fz), fz, 6.0, 2.6, 0.9, i % 2 == 0 ? "#F0B32E" : "#E4574C", 2.0);
         }
      }
   }

   private void archer(int skin, double x, double z, double y, double d, boolean nocked, double gone) {
      if (this.hidden(x, y + 1.0, z, 2.0)) {
         return;
      }

      Pose p = Poses.archer(this.now, x, d, 1.0, gone);
      this.shadow(x, y + 0.03, z, 0.45, 0.45, 0.62);
      this.man(skin, x, y, z, p);
      double[] grip = this.hand(1, 0.0, -0.5, 0.0);
      this.bow(grip, 0.0, 0.0, 1.0, nocked && d > 0.02 ? this.hand(0, 0.0, -0.5, 0.0) : null);
   }

   /** Golf: a flag on the hill, a ball on its tee, and a windmill. */
   private void links() {
      Island land = Island.HERE;
      double y = land.height(7.0, -40.0);
      this.disc("#1C2B18", 7.0, y + 0.03, -40.0, 0.5, 12, false);
      this.flag(7.0, y, -40.0, 9.5, 2.6, 0.9, "#F2402E", 3.4);
      double by = land.height(16.0, -58.0);
      this.lathe(new String[]{"#E4574C", "#FF8A6B"}, new double[]{0.0, 1.3, 1.7}, new double[]{0.18, 0.3, 0.9}, 10, 16.0, by, -58.0, 0.0, 1.0, 0.0, 0.0, 1.0);
      this.ball(GOLFBALL, 16.0, by + 3.2, -58.0, 1.7, 16, 0.3, 1.0, 0.1, 0.0);
      double mx = -14.0;
      double mz = -42.0;
      double my = land.height(mx, mz);
      this.shadow(mx, my + 0.05, mz, 3.0, 2.6, 0.7);
      this.lathe(new String[]{"#F4EFE2", "#FFFFFF", "#E4574C", "#FFFFFF", "#C2402F"}, new double[]{-0.4, 2.6, 5.0, 5.6, 7.4, 9.2}, new double[]{2.5, 2.1, 1.85, 1.8, 1.65, 0.05}, 12, mx, my, mz, 0.0, 1.0, 0.0, 0.0, 1.0);
      this.beam("#6B4A2A", 1.0, mx, my + 7.0, mz - 1.4, mx, my + 7.0, mz - 2.3, 0.25, 0.25);
      for (int i = 0; i < 4; i++) {
         double a = this.now * 0.9 + i * Math.PI / 2.0;
         double sx = Math.sin(a);
         double sy = Math.cos(a);
         this.beam("#6B4A2A", 1.0, mx, my + 7.0, mz - 2.3, mx + sx * 4.8, my + 7.0 + sy * 4.8, mz - 2.3, 0.1, 0.07);
         this.face("#FFF6E2", 1.0, true, mx + sx * 1.2, my + 7.0 + sy * 1.2, mz - 2.32, mx + sx * 4.7, my + 7.0 + sy * 4.7, mz - 2.32, mx + sx * 4.7 + sy * 1.1, my + 7.0 + sy * 4.7 - sx * 1.1, mz - 2.32, mx + sx * 1.2 + sy * 1.1, my + 7.0 + sy * 1.2 - sx * 1.1, mz - 2.32, 1.0, 1.0);
      }
   }

   private static final String[] GOLFBALL = {"#D9DEE6", "#F4F6FA", "#FFFFFF", "#FFFFFF", "#F4F6FA", "#E6EAF0"};

   /** People on the ways, boats on the sea, balloons in the air. */
   private static final String[] COATS = {"#FF5A4E", "#FFD23F", "#3E8BFF", "#35B56A"};

   /** Karts: a small circuit with four on it, a gate over the start and a tyre as tall as a house. */
   private void circuit() {
      Island land = Island.HERE;
      if (this.hidden(-39.0, 4.0, -36.0, 17.0)) {
         return;
      }

      double ty = land.height(-39.0, -34.0);
      this.shadow(-38.0, ty + 0.04, -34.0, 4.2, 2.2, 0.7);
      this.block("#E8EEF6", "#FFFFFF", 1.0, -41.6, ty, -35.4, -36.4, ty + 0.9, -32.6);
      double r = 4.1;
      this.lathe(new String[]{"#FFD23F", "#E9E4D6", "#3A3C44", "#30323A", "#24262C", "#30323A", "#3A3C44", "#E9E4D6", "#FFD23F"}, new double[]{0.35, 0.3, 0.15, 0.0, 0.4, 2.2, 2.6, 2.45, 2.3, 2.25}, new double[]{0.0, r * 0.28, r * 0.56, r * 0.86, r, r, r * 0.86, r * 0.56, r * 0.28, 0.0}, 24, -39.0, ty + 0.7 + r, -35.3, 0.0, 0.0, 1.0, this.now * 0.35, 1.0);
      // The gate, chequered.
      double[] s = Island.LOOP[Island.START];
      double cx = Math.cos(s[2]);
      double cz = -Math.sin(s[2]);
      double gy = land.height(s[0], s[1]);
      for (int i = -1; i <= 1; i += 2) {
         this.beam("#FF4F5E", 1.0, s[0] + cx * 3.1 * i, gy - 0.2, s[1] + cz * 3.1 * i, s[0] + cx * 3.1 * i, gy + 6.0, s[1] + cz * 3.1 * i, 0.5, 0.5);
         this.flag(s[0] + cx * 3.1 * i, gy + 5.6, s[1] + cz * 3.1 * i, 3.0, 2.0, 0.9, "#FFD23F", 1.4);
      }

      for (int i = 0; i < 8; i++) {
         for (int j = 0; j < 2; j++) {
            double a = -3.1 + i * 0.775;
            double b = a + 0.775;
            double y0 = gy + 4.2 + j * 0.8;
            String c = (i + j) % 2 == 0 ? "#FFFFFF" : "#22252C";
            this.face(c, 1.0, true, s[0] + cx * a, y0 + 0.8, s[1] + cz * a, s[0] + cx * b, y0 + 0.8, s[1] + cz * b, s[0] + cx * b, y0, s[1] + cz * b, s[0] + cx * a, y0, s[1] + cz * a, 1.0, 1.0);
         }
      }

      // Tyres in heaps where it bends.
      int n = Island.LOOP.length;
      for (int i = 0; i < 9; i++) {
         double[] p = Island.LOOP[(Island.START + 6 + i * 7) % n];
         double x = p[0] - Math.cos(p[2]) * 3.2;
         double z = p[1] + Math.sin(p[2]) * 3.2;
         double y = land.height(x, z);
         this.lathe(i % 2 == 0 ? new String[]{"#E8453C", "#E8453C", "#22252C"} : new String[]{"#F4F2EC", "#F4F2EC", "#22252C"}, new double[]{0.0, 0.5, 1.0, 0.98}, new double[]{0.55, 0.6, 0.55, 0.25}, 9, x, y, z, 0.0, 1.0, 0.0, 0.0, 1.0);
      }

      for (int i = 0; i < 4; i++) {
         double t = (this.now * 7.5 + i * 17.0 + Math.sin(this.now * 0.4 + i * 1.9) * 2.4) % n;
         int a = (int)t;
         double[] p = Island.LOOP[a];
         double[] q = Island.LOOP[(a + 1) % n];
         double bend = Math.IEEEremainder(q[2] - p[2], Math.PI * 2.0);
         double way = p[2] + bend * (t - a);
         double side = i % 2 == 0 ? 0.6 : -0.6;
         double x = p[0] + (q[0] - p[0]) * (t - a) + Math.cos(way) * side;
         double z = p[1] + (q[1] - p[1]) * (t - a) - Math.sin(way) * side;
         double y = land.height(x, z);
         this.shadow(x, y + 0.04, z, 0.85, 0.85, 0.6);
         this.kart(Kart.Model.values()[i % 3], COATS[i], 3 + i, x, y, z, way + bend * 1.6, 0.0, 0.0, bend * 4.0, this.now * 30.0, 0.0, false);
      }
   }

   private static final double[][] TALKS = {{7.3, 4.6, 0.7}, {-6.9, 5.2, 2.2}, {-3.2, -8.6, 1.2}};

   /** What grows and lies about on the island: 0 to 2 bushes, 3 rocks. */
   private void small(double x, double y, double z, double s, int kind) {
      if (this.hidden(x, y + 0.5 * s, z, 1.4 * s)) {
         return;
      }

      double away = Math.hypot(x - this.eyeX, z - this.eyeZ) * 290.0 / this.focal;
      double turn = x * 1.7 + z * 2.3;
      int sides = away < 40.0 ? 8 : 5;
      if (away < 60.0) {
         this.shadow(x + 0.15 * s, y + 0.03, z, 1.05 * s, 0.95 * s, 0.76);
      }

      if (kind == 3) {
         double tx = Math.sin(turn) * 0.22;
         double tz = Math.cos(turn) * 0.22;
         this.lathe(ROCK, new double[]{-0.25 * s, 0.22 * s, 0.56 * s, 0.7 * s}, new double[]{0.8 * s, 0.86 * s, 0.5 * s, 0.05 * s}, sides < 8 ? 5 : 6, x, y, z, tx, 1.0, tz, turn, 1.0);
         if (away < 60.0) {
            this.lathe(ROCK, new double[]{-0.1 * s, 0.14 * s, 0.32 * s, 0.38 * s}, new double[]{0.4 * s, 0.42 * s, 0.24 * s, 0.03 * s}, 5, x + Math.cos(turn) * 0.95 * s, y, z + Math.sin(turn) * 0.95 * s, -tz, 1.0, tx, turn * 2.0, 0.97);
         }

         return;
      }

      double sway = 0.05 * Math.sin(this.now * 1.7 + turn) * s;
      this.lathe(BUSH[kind], new double[]{-0.1 * s, 0.3 * s, 0.75 * s, 1.0 * s}, new double[]{0.75 * s, 1.0 * s, 0.72 * s, 0.06 * s}, sides, x, y, z, sway, 1.0, 0.0, turn, 1.0);
      if (away < 70.0) {
         double q = 0.68 * s;
         this.lathe(BUSH[kind], new double[]{-0.1 * q, 0.3 * q, 0.75 * q, 1.0 * q}, new double[]{0.75 * q, 1.0 * q, 0.72 * q, 0.06 * q}, sides, x + Math.cos(turn) * 0.85 * s, y, z + Math.sin(turn) * 0.85 * s, sway, 1.0, 0.0, turn, 0.96);
      }

      if (kind > 0 && away < 45.0) {
         for (int i = 0; i < 9; i++) {
            double a = turn + i * 2.4;
            double h = 0.32 + i * 0.07;
            double r = Math.sqrt(Math.max(0.0, 1.02 - h * h)) * s;
            this.dot(kind == 1 ? "#FF86B0" : "#FFE27A", 1.05, x + Math.sin(a) * r, y + h * s, z + Math.cos(a) * r, 0.085 * s);
         }
      }
   }

   private static final String[] ROCK = {"#8D929A", "#A9AEB5", "#C2C6CB"};
   private static final String[][] BUSH = {{"#3F8F36", "#4FA641", "#63BC4E"}, {"#3B8740", "#4A9C4B", "#5CB058"}, {"#5A9A34", "#6DB03F", "#83C450"}};

   private void around() {
      Island land = Island.HERE;
      for (int i = 0; i < 13; i++) {
         // There, a while at the end, turning round, and back. Two of them run.
         boolean quick = i % 6 == 5;
         double how = quick ? 0.86 : 0.5 + i * 7 % 5 * 0.03;
         double v = quick ? 3.3 : 1.15 + i * 5 % 4 * 0.13;
         double first = 5.2 + i % 3 * 0.8;
         double way = Island.length(i % 5) - first - i % 4 * 1.7;
         double stop = 3.0 + i * 3 % 4;
         double half = way / v + stop;
         double t = (this.now + i * 17.3) % (half * 2.0);
         boolean back = t > half;
         double u = back ? t - half : t;
         double gone = Math.min(way, u * v);
         // Slower at both ends.
         double soft = Math.min(way * 0.5, 0.9);
         double e = Math.min(gone, way - gone);
         double at = e < soft ? (gone < way * 0.5 ? smooth(e / soft * 0.5) * 2.0 * soft : way - smooth(e / soft * 0.5) * 2.0 * soft) : gone;
         double turn = smooth((u - way / v - stop + 1.5) / 1.3);
         double along = first + (back ? way - at : at);
         double[] p = Island.on(i % 5, along);
         double[] next = Island.on(i % 5, along + (back ? -1.4 : 1.4));
         double side = lerp(-0.75, 0.75, back ? 1.0 - turn : turn) + 0.22 * Math.sin(along * 0.4 + i * 2.0);
         double x = p[0] + Math.cos(p[2]) * side;
         double z = p[1] - Math.sin(p[2]) * side;
         double y = land.height(x, z);
         if (this.hidden(x, y + 1.0, z, 2.0)) {
            continue;
         }

         this.shadow(x, y + 0.03, z, 0.42, 0.42, 0.62);
         double walks = smooth(e / 0.5);
         double bend = Math.IEEEremainder(next[2] - p[2], Math.PI * 2.0) * (back ? -1.0 : 1.0);
         Pose q = Poses.rest(this.now, i + 1).towards(Poses.stride((at / Poses.cycle(how) + i * 0.31) * Math.PI * 2.0, how), walks);
         Poses.add(q, Pose.TURN, p[2] + (back ? Math.PI : 0.0) + turn * Math.PI);
         Poses.add(q, Pose.BANK, bend * (quick ? -0.35 : -0.12) * walks);
         Poses.add(q, Pose.LOOK, bend * 0.6 * walks);
         this.man(1 + i % 9, x, y, z, q);
      }

      for (int i = 0; i < 3; i++) {
         // Some just stand and talk.
         double a = TALKS[i][2];
         for (int s = -1; s <= 1; s += 2) {
            double x = TALKS[i][0] + Math.sin(a) * 0.62 * s;
            double z = TALKS[i][1] + Math.cos(a) * 0.62 * s;
            double y = land.height(x, z);
            if (!this.hidden(x, y + 1.0, z, 2.0)) {
               this.shadow(x, y + 0.03, z, 0.42, 0.42, 0.62);
               this.man(1 + (i * 2 + (s < 0 ? 0 : 1) + 3) % 9, x, y, z, Poses.add(Poses.talk(this.now, i, s < 0), Pose.TURN, a + (s < 0 ? 0.12 : Math.PI - 0.1)));
            }
         }
      }

      for (int i = 0; i < 6; i++) {
         double a = i * 1.05 + this.now * 0.012 * (i % 2 == 0 ? 1.0 : -1.0);
         double x = Math.sin(a) * (92.0 + i * 9.0);
         double z = Math.cos(a) * (118.0 + i * 10.0);
         double tilt = Math.sin(this.now * 1.1 + i) * 0.5;
         this.block("#FFFFFF", "#C98B4E", 1.0, x - 3.2, -0.3, z - 1.2, x + 3.2, 1.2, z + 1.2);
         this.beam("#C98B4E", 1.0, x, 1.0, z, x + tilt, 10.0, z, 0.15, 0.1);
         String c = CROWD[i % CROWD.length];
         this.face(c, 1.0, true, x + tilt, 9.8, z, x + tilt, 9.8, z, x + 3.6, 2.0, z + 0.3, x + 0.2, 2.0, z, 1.0, 1.0);
         this.face("#FFFFFF", 1.0, true, x + tilt, 9.4, z, x + tilt, 9.4, z, x - 0.2, 2.0, z, x - 2.8, 2.0, z - 0.3, 1.0, 1.0);
      }

      for (int i = 0; i < 3; i++) {
         double a = this.now * 0.03 + i * 2.2;
         double x = Math.sin(a) * (44.0 + i * 12.0);
         double z = 26.0 + Math.cos(a) * 50.0;
         double y = 34.0 + i * 5.0 + Math.sin(this.now * 0.5 + i) * 1.5;
         String[] c = BALLOONS[i];
         this.lathe(c, new double[]{-5.5, -3.6, -1.0, 2.0, 4.2, 5.2}, new double[]{0.9, 3.0, 4.6, 4.5, 2.6, 0.1}, 14, x, y, z, 0.0, 1.0, 0.0, 0.0, 1.05);
         this.block("#8A5A2B", x - 0.8, y - 8.0, z - 0.8, x + 0.8, y - 6.9, z + 0.8);
         for (int s = -1; s <= 1; s += 2) {
            this.beam("#6B4A2A", 1.0, x + s * 0.7, y - 7.0, z, x + s * 0.9, y - 5.4, z, 0.06, 0.06);
         }
      }
   }

   private static final String[][] BALLOONS = {{"#E4574C", "#FFFFFF", "#E4574C", "#FFFFFF", "#E4574C"}, {"#3E8BFF", "#FFD257", "#3E8BFF", "#FFD257", "#3E8BFF"}, {"#8E5BF0", "#FF6FA3", "#FFFFFF", "#FF6FA3", "#8E5BF0"}};

   // ------------------------------------------------------------ the golf bag

   private double shelf;
   private double close;

   /** The clubs side by side, the chosen one in the middle; {@code head}: close to its head instead of all of it. */
   public void bag(Club c, boolean head, boolean fresh, double now, double dt) {
      this.now = now;
      this.dt = dt;
      this.cut = true;
      double k = fresh ? 1.0 : 1.0 - Math.exp(-dt * 9.0);
      this.shelf += (c.ordinal() * 0.62 - this.shelf) * k;
      this.close += ((head ? 1.0 : 0.0) - this.close) * k;
      double q = smooth(this.close);
      double x = this.shelf;
      this.lens = this.wide ? 0.6 : 1.0;
      if (this.wide) {
         // The words stand on the right.
         double off = lerp(0.95, 0.3, q);
         this.lookAt(x + off, lerp(1.15, 0.34, q), lerp(-3.3, -1.0, q), x + off - 0.05, lerp(0.85, 0.05, q), 0.0, 430.0);
      } else {
         this.lookAt(x + lerp(0.1, 0.16, q), lerp(1.05, 0.34, q), lerp(-3.3, -1.0, q), x + lerp(0.0, 0.045, q), lerp(0.38, -0.03, q), 0.0, 430.0);
      }

      this.sky(0x10261C, 0x1C4632, 4.0, 9.0);
      this.floor(GRASS + "9BD866", 1.15, -8.0, 14.0, 0.0, -4.0, 5.0, 1.0);
      this.face("block/dark_oak_planks", 0.9, true, -8.0, 3.2, 1.1, 14.0, 3.2, 1.1, 14.0, 0.0, 1.1, -8.0, 0.0, 1.1, 22.0, 3.2);
      this.block("block/oak_planks", -8.0, 0.98, 0.95, 14.0, 1.04, 1.1);
      for (Club o : Club.values()) {
         double at = o.ordinal() * 0.62;
         if (Math.abs(at - x) > 2.4) {
            continue;
         }

         boolean on = o == c;
         this.model(o, at, 0.0, on ? 0.35 + Math.sin(now * 0.9) * 0.75 : 0.35, on ? 1.0 : 0.62);
      }

      // Somebody to see how long they are.
      this.shadow(x - 0.62, 0.012, 0.35, 0.4, 0.4, 0.62);
      this.man(0, x - 0.62, 0.0, 0.35, Poses.add(Poses.idle(now, 0), Pose.TURN, Math.PI - 0.35));
   }

   /** A club standing on its head: the shaft, and a head with its true loft. The face looks to where {@code turn} says. */
   private void model(Club c, double x, double z, double turn, double light) {
      double fx = -Math.sin(turn);
      double fz = -Math.cos(turn);
      // The toe is to the side of the shaft.
      double tx = Math.cos(turn);
      double tz = -Math.sin(turn);
      double lean = -0.16 * c.length;
      double top = c.length * 0.98;
      double hx = x + tx * lean;
      double hz = z + tz * lean;
      this.shadow(x + tx * 0.05, 0.012, z + tz * 0.05, 0.14, 0.1, 0.6);
      this.beam("#D5DAE2", light, hx, top, hz, x, 0.05, z, 0.0075, 0.0055);
      this.beam("#1D222B", light, hx, top + 0.01, hz, x + tx * lean * 0.74, top * 0.75, z + tz * lean * 0.74, 0.015, 0.012);
      for (int i = 1; i < 6; i++) {
         double t = i * 0.045;
         this.beam("#F2402E", light, x + tx * lean * (1.0 - t), top * (1.0 - t), z + tz * lean * (1.0 - t), x + tx * lean * (0.993 - t), top * (0.993 - t), z + tz * lean * (0.993 - t), 0.0158, 0.0158);
      }

      this.beam("#20242C", light, x + tx * lean * 0.09, top * 0.12, z + tz * lean * 0.09, x, 0.035, z, 0.0085, 0.0095);
      double tan = Math.tan(Math.toRadians(c.loft));
      if (c.wood()) {
         double s = c == Club.DRIVER ? 1.0 : c == Club.WOOD ? 0.82 : 0.68;
         double w = 0.074 * s;
         double high = 0.062 * s;
         double cx = x + tx * w * 0.75 - fx * w * 0.64;
         double cz = z + tz * w * 0.75 - fz * w * 0.64;
         this.lathe(new String[]{"#14171D", "#1C212B", "#2B3342", "#39455C", "#46546E"}, new double[]{0.004, 0.012 * s, high * 0.45, high * 0.8, high * 0.97, high}, new double[]{w * 0.7, w * 0.95, w * 1.05, w * 0.86, w * 0.42, 0.001}, 16, cx, 0.0, cz, 0.0, 1.0, 0.0, 0.0, light * 1.1);
         this.plate(x + tx * w * 0.75 + fx * w * 0.5, z + tz * w * 0.75 + fz * w * 0.5, tx, tz, fx, fz, w * 0.68, w * 0.74, 0.006, high * 0.7, high * 0.78, tan, "#C9D1DD", 4, light);
      } else if (c == Club.PUTTER) {
         double bx = x + tx * 0.035;
         double bz = z + tz * 0.035;
         this.plate(bx + fx * 0.012, bz + fz * 0.012, tx, tz, fx, fz, 0.062, 0.062, 0.004, 0.03, 0.03, tan, "#E3E8EF", 0, light);
         this.beam("#AEB7C4", light * 0.95, bx - tx * 0.06 - fx * 0.01, 0.017, bz - tz * 0.06 - fz * 0.01, bx + tx * 0.06 - fx * 0.01, 0.017, bz + tz * 0.06 - fz * 0.01, 0.0125, 0.0125);
         this.beam("#F2402E", light, bx - fx * 0.012, 0.0315, bz - fz * 0.012, bx - fx * 0.035, 0.0315, bz - fz * 0.035, 0.0025, 0.0025);
      } else {
         double n = (c.ordinal() - Club.IRON5.ordinal()) / 4.0;
         double w = 0.046;
         double cx = x + tx * (w + 0.004);
         double cz = z + tz * (w + 0.004);
         // The blade: low at the heel, high at the toe; short irons have more of it.
         this.plate(cx - fx * 0.012, cz - fz * 0.012, tx, tz, fx, fz, w, w, 0.004, 0.034 + n * 0.006, 0.06 + n * 0.012, tan, "#8E98A8", 0, light * 0.9);
         this.beam("#7F8998", light, cx - tx * w - fx * 0.007, 0.006, cz - tz * w - fz * 0.007, cx + tx * w - fx * 0.007, 0.006, cz + tz * w - fz * 0.007, 0.007 + n * 0.003, 0.008 + n * 0.004);
         this.plate(cx, cz, tx, tz, fx, fz, w, w, 0.004, 0.034 + n * 0.006, 0.06 + n * 0.012, tan, "#DCE2EA", 7, light);
      }
   }

   /** The face of a club, leaning back by its loft, with grooves. {@code h0} and {@code h1}: how high at the heel and at the toe. */
   private void plate(double x, double z, double tx, double tz, double fx, double fz, double heel, double toe, double y, double h0, double h1, double tan, String color, int grooves, double light) {
      double hx = x - tx * heel;
      double hz = z - tz * heel;
      double ex = x + tx * toe;
      double ez = z + tz * toe;
      double shade = light * (0.88 + 0.22 * Math.min(1.0, tan * 0.6));
      this.face(color, shade, true, hx - fx * h0 * tan, y + h0, hz - fz * h0 * tan, ex - fx * h1 * tan, y + h1, ez - fz * h1 * tan, ex, y, ez, hx, y, hz, 1.0, 1.0);
      for (int i = 1; i <= grooves; i++) {
         double a = i / (grooves + 1.0) * h0 * 0.96;
         double b = a + 0.0013;
         double o = 0.0012;
         double gx = x - tx * heel * 0.62;
         double gz = z - tz * heel * 0.62;
         double kx = x + tx * toe * 0.7;
         double kz = z + tz * toe * 0.7;
         this.face("#4A5361", light, true, gx + fx * (o - b * tan), y + b, gz + fz * (o - b * tan), kx + fx * (o - b * tan), y + b, kz + fz * (o - b * tan), kx + fx * (o - a * tan), y + a, kz + fz * (o - a * tan), gx + fx * (o - a * tan), y + a, gz + fz * (o - a * tan), 1.0, 1.0);
      }
   }

   // ------------------------------------------------------------ a game

   public void play(Match m, double now, double dt) {
      this.lens = !this.wide ? 1.0 : m.sport == Sport.BOWLING ? 0.66 : m.sport == Sport.TENNIS ? 0.78 : 0.85;
      this.now = now;
      this.dt = dt;
      this.cheer = Math.max(0.0, this.cheer - dt);
      if (this.was != m) {
         this.was = m;
         this.wasPart = null;
         this.cut = true;
         this.calm();
      }

      switch (m) {
         case Bowling b -> this.bowling(b);
         case Archery a -> this.archery(a);
         case Golf g -> this.golf(g);
         case Tennis t -> this.tennis(t);
         default -> {
         }
      }

      this.sparks(dt);
   }

   /** Something happened: small pieces fly. */
   public void happened(Match.Event e) {
      switch (e.what()) {
         case "pin" -> this.burst("#FFFFFF", 3, e.x(), e.y() + 0.2, e.z(), 1.2, 1.4, 0.014, 0.4, 6.0);
         case "strike" -> this.party(0.0, 1.2, Bowling.PINS - 0.8, 0.045);
         case "hit" -> {
            if (this.was instanceof Archery) {
               this.burst("block/hay_block_side", 9, e.x(), e.y(), e.z() - 0.1, 1.1, 1.0, 0.02, 0.6, 5.0);
               if (e.force() >= 9.0) {
                  this.party(0.0, 2.2, e.z() - 0.4, 0.03);
               }
            } else {
               this.burst("#F4FF6A", 5, e.x(), e.y(), e.z(), 1.6, 1.0, 0.03, 0.25, 3.0);
            }
         }
         case "smash" -> this.burst("#FFB02E", 14, e.x(), e.y(), e.z(), 3.0, 1.6, 0.05, 0.4, 3.0);
         case "dash" -> this.burst("#FFFFFF", 9, e.x(), e.y(), e.z(), 1.5, 0.9, 0.07, 0.4, 1.0);
         case "bounce" -> {
            if (this.was instanceof Golf) {
               this.burst(GRASS + "79B24A", 4 + (int)(8 * e.force()), e.x(), e.y() + 0.05, e.z(), 1.2, 2.2 * e.force() + 0.6, 0.05, 0.6, 7.0);
               this.startle(e.x(), e.y(), e.z(), false);
            }
         }
         case "miss" -> this.burst(GRASS + "79B24A", 8, e.x(), 0.05, e.z(), 1.0, 1.4, 0.05, 0.5, 7.0);
         case "splash" -> this.burst("#9CCBFF", 34, e.x(), e.y() + 0.1, e.z(), 2.2, 6.0, 0.12, 1.0, 9.0);
         case "sand" -> this.burst("#E8DCB0", 26, e.x(), e.y() + 0.1, e.z(), 1.8, 3.4, 0.07, 0.8, 8.0);
         case "leaves" -> {
            this.burst(LEAVES, 16, e.x(), e.y(), e.z(), 1.8, 0.8, 0.1, 1.0, 3.0);
            this.startle(e.x(), e.y(), e.z(), true);
         }
         case "drive", "iron" -> {
            this.burst(GRASS + "79B24A", 9, e.x(), e.y() + 0.04, e.z(), 1.6, 2.2, 0.035, 0.6, 8.0);
            this.startle(e.x(), e.y(), e.z(), false);
         }
         case "cup" -> {
            this.party(e.x(), e.y() + 0.4, e.z(), 0.035);
            this.cheer = 2.5;
         }
         case "point", "game" -> this.cheer = e.what().equals("game") ? 4.0 : 1.8;
         default -> {
         }
      }
   }

   private void party(double x, double y, double z, double size) {
      for (String c : new String[]{"#FFD257", "#FF6B5E", "#5EC8FF", "#7FE0A0", "#C79BFF"}) {
         this.burst(c, 14, x, y, z, 1.7, 2.6, size, 1.6, 3.4);
      }
   }

   // ------------------------------------------------------------ bowling

   private void bowling(Bowling b) {
      Bowling.Lane l = b.lane;
      boolean roll = b.phase == Bowling.Phase.ROLL || b.phase == Bowling.Phase.SWEEP;
      int who = b.turn();
      double x = who == 0 ? this.aimX : b.next != null ? b.next.x() : 0.0;
      if (roll) {
         double z = Math.min(l.z, Bowling.PINS - 0.4);
         double k = smooth((z - 1.0) / 6.0);
         this.glide(9.0, l.gutter != 0 ? l.x * 0.5 : l.x * (0.7 - 0.5 * smooth((z - 11.0) / 5.0)), lerp(1.7, 1.15, k), z - lerp(3.6, 3.1, k), l.x * 0.25, 0.22, z + lerp(9.0, 1.6, smooth((z - 9.0) / 6.0)), 400.0);
      } else {
         this.glide(b.t < 0.05 ? 1000.0 : 7.0, x * 0.75 + 0.5, 2.25, -5.0, x * 0.35 + 0.1, 0.35, 7.5, 430.0);
      }

      this.neighbours();
      this.sky(0x0C0F1E, 0x141A33, 14.0, 46.0);
      double sweep = b.phase == Bowling.Phase.SWEEP ? smooth((b.t - 0.75) / 0.85) : 0.0;
      this.hall(l, b.phase == Bowling.Phase.SWEEP && b.t > 0.35, sweep, b.phase == Bowling.Phase.AIM && b.fresh() ? b.t : 9.0);
      if (l.rolling || roll && l.y > -0.5) {
         this.shadow(l.x, 0.006, l.z, 0.12, 0.12, 0.6);
         this.bowl(who, l.x, l.y, l.z, l.rolled);
      }

      this.bowler(b, this.skin(b, who), roll, who == 0 ? this.windup : b.rival == Match.Rival.NONE ? 0.0 : smooth((b.t - 1.1) / 0.6), x, 0.0, 2);
      if (b.players() == 2) {
         this.waits(this.skin(b, 1 - who), 1.12, 0.0, -0.45, -2.3, 1 - who);
      }
   }

   private static final int[] SKINS = {9, 6, 0, 3, 8};
   private final double[] threw = new double[5];
   private final Bowling[] side = new Bowling[5];

   /** The other lanes are played on as well. */
   private void neighbours() {
      for (int i = 0; i < 5; i++) {
         if (i == 2) {
            continue;
         }

         Bowling b = this.side[i];
         if (b == null || b.over) {
            b = this.side[i] = (Bowling)Match.of(Sport.BOWLING, Match.Rival.NONE, 0, "", true, this.random.nextLong());
            b.t = this.random.nextDouble() * 3.0;
         }

         b.tick(this.dt);
         b.events.clear();
         if (b.phase == Bowling.Phase.AIM && b.t > 3.2 + i * 0.5) {
            b.play(new Bowling.Throw(this.random.nextGaussian() * 0.06, 0.003 + this.random.nextGaussian() * 0.011, 6.5 + this.random.nextDouble() * 2.0, this.random.nextGaussian() * 0.25));
         }
      }
   }


   private void bowler(Bowling b, int skin, boolean roll, double wind, double x, double c, int slot) {
      double z = -1.5;
      Pose p;
      if (roll) {
         double f = b.phase == Bowling.Phase.ROLL ? b.t : 9.0;
         double k = Poses.out(f / 0.2);
         x = this.threw[slot];
         // The foot slides on while the arm is already up.
         z = lerp(-1.3, -0.62, Poses.out(f / 0.5));
         double over = Math.sin(Math.PI * Math.min(1.0, Math.max(0.0, (f - 0.14) / 0.5)));
         double back = smooth((f - 0.9) / 0.5);
         Pose end = new Pose().set(Pose.HIPS, 9.2).set(Pose.LEAN, 0.62).set(Pose.HEAD, -0.5).set(Pose.ARM_R, lerp(1.1, -2.2, k) - 0.4 * over).set(Pose.ELBOW_R, -0.25 * k - 0.5 * over).set(Pose.TWIST, lerp(0.3, -0.28, Poses.out(f / 0.15))).set(Pose.LOOK, lerp(-0.3, 0.25, Poses.out(f / 0.25))).set(Pose.OUT_R, 0.05).set(Pose.ARM_L, 0.5).set(Pose.OUT_L, 1.0)
            .set(Pose.LEG_L, -0.95).set(Pose.KNEE_L, 1.05).set(Pose.LEG_R, 0.75).set(Pose.KNEE_R, 0.45);
         p = end.towards(b.phase != Bowling.Phase.SWEEP ? Poses.idle(this.now, slot) : b.fell() >= 8 ? Poses.joy(b.t - 0.1, slot + b.fell()) : b.fell() <= 3 ? Poses.sad(b.t, slot + b.fell()) : Poses.idle(this.now, slot), b.phase == Bowling.Phase.SWEEP ? smooth(b.t / 0.35) * Math.max(back, 0.0) : back);
         if (this.eyeZ > z - 1.0) {
            return;
         }
      } else {
         this.threw[slot] = x - 0.34;
         x = this.threw[slot];
         double k = wind;
         // Up to the line first.
         double come = smooth(b.t / 1.1);
         z = lerp(lerp(-3.4, -1.5, come), -1.3, k);
         double breath = Math.sin(this.now * 2.0) * 0.03;
         Pose hold = new Pose().set(Pose.ARM_R, -0.75 + breath).set(Pose.ELBOW_R, -1.05).set(Pose.OUT_R, -0.12).set(Pose.ARM_L, -0.8 + breath).set(Pose.ELBOW_L, -1.1).set(Pose.OUT_L, -0.35).set(Pose.LEAN, 0.06);
         Pose back = new Pose().set(Pose.HIPS, 10.8).set(Pose.LEAN, 0.42).set(Pose.HEAD, -0.35).set(Pose.ARM_R, 1.15).set(Pose.OUT_R, 0.08).set(Pose.ARM_L, -0.5).set(Pose.OUT_L, 0.7).set(Pose.LEG_L, -0.6).set(Pose.KNEE_L, 0.8).set(Pose.LEG_R, 0.35).set(Pose.KNEE_R, 0.35);
         back.set(Pose.TWIST, 0.3).set(Pose.LOOK, -0.3);
         p = hold.towards(back, k);
         if (come < 1.0) {
            // Three steps, and the ball rocks with them.
            Pose walk = Poses.stride((come * 1.9 / Poses.cycle(0.5) + 0.25) * Math.PI * 2.0, 0.5);
            double w = smooth(b.t / 0.15) * smooth((1.0 - come) * 6.0);
            for (int i : new int[]{Pose.HIPS, Pose.LEG_R, Pose.LEG_L, Pose.KNEE_R, Pose.KNEE_L, Pose.TURN, Pose.TWIST, Pose.LOOK}) {
               p.v[i] += (float)((walk.v[i] * (i == Pose.TWIST ? 0.4 : 1.0) - p.v[i]) * w);
            }
         }
      }

      x += c;
      this.shadow(x, 0.012, z, 0.42, 0.42, 0.62);
      this.man(skin, x, 0.0, z, p);
      if (!roll) {
         double[] h = this.hand(0, 0.0, -2.2, 0.0);
         this.bowl(slot == 2 ? skin == 0 ? 0 : 1 : slot & 1, h[0], h[1], h[2], 0.0);
      }
   }

   private void bowl(int who, double x, double y, double z, double turn) {
      double r = Bowling.R;
      this.ball(BALLS[who], x, y, z, r, 10, 0.94, 0.34, 0.0, turn);
      // The finger holes show how it rolls.
      for (int i = 0; i < 3; i++) {
         double a = turn + 0.9 + (i == 2 ? 0.42 : 0.0);
         double side = i == 0 ? -0.2 : i == 1 ? 0.14 : 0.0;
         double c = Math.sqrt(1.0 - side * side);
         double hy = Math.cos(a) * c;
         double hz = Math.sin(a) * c;
         double dx = this.eyeX - x;
         double dy = this.eyeY - y;
         double dz = this.eyeZ - z;
         if (side * dx + hy * dy + hz * dz > 0.25 * Math.sqrt(dx * dx + dy * dy + dz * dz)) {
            this.dot("#1B1410", 1.0, x + side * r * 1.04, y + hy * r * 1.04, z + hz * r * 1.04, 0.017);
         }
      }
   }

   private int skin(Match m, int who) {
      return who == 0 ? 0 : m.rival == Match.Rival.FRIEND ? 2 : 5;
   }

   /** Someone whose turn it is not. */
   private void waits(int skin, double x, double y, double z, double turn, int seed) {
      this.shadow(x, y + 0.02, z, 0.42, 0.42, 0.62);
      this.man(skin, x, y, z, Poses.add(Poses.rest(this.now, seed), Pose.TURN, turn));
   }

   private void pin(double x, double y, double z, double ax, double ay, double az, int sides, double light) {
      this.lathe(PIN, PIN_AT, PIN_R, sides, x, y, z, ax, ay, az, 0.4, light);
   }

   private void hall(Bowling.Lane l, boolean bar, double sweep, double fresh) {
      double end = Bowling.PINS + 1.05;
      double gap = 1.92;
      double barZ = lerp(Bowling.PINS - 0.45, Bowling.PINS + 1.2, sweep);
      double drop = fresh < 0.8 ? (1.0 - smooth(fresh / 0.8)) * 0.9 : 0.0;
      // The pins and lights, upside down in the varnish.
      if (this.eyeY < 4.0) {
         for (Bowling.Pin p : l.pins) {
            if (!p.gone && p.y > -0.05 && Bowling.PINS - this.eyeZ < 14.0) {
               this.pin(p.x, -p.y - drop - 0.05 * Math.sin(p.tilt), p.z, p.dx * Math.sin(p.tilt), -Math.cos(p.tilt), p.dz * Math.sin(p.tilt), 6, 0.8);
            }
         }

         this.face("#FF5D8F", 1.0, true, -5.6, -1.25, end - 0.55, 5.6, -1.25, end - 0.55, 5.6, -1.4, end - 0.55, -5.6, -1.4, end - 0.55, 1.0, 1.0);
         this.sheer(3);
      }

      for (int i = -2; i <= 2; i++) {
         double c = i * gap;
         this.floor("block/birch_planks#FFDFA0", i == 0 ? 1.32 : 0.86, c - Bowling.HALF, c + Bowling.HALF, 0.0, 0.0, end, 0.62);
      }

      this.sheer(0);
      this.floor("block/oak_planks", 0.92, -6.0, 6.0, -0.004, -9.0, -0.02, 1.1);
      this.floor("#1A1310", 1.0, -6.0, 6.0, 0.001, -0.05, 0.03, 1.0);
      for (int i = -2; i <= 2; i++) {
         double c = i * gap;
         for (int s = -1; s <= 1; s += 2) {
            double a = c + s * Bowling.HALF;
            double b = c + s * (Bowling.HALF + 0.24);
            this.floor("#2A2E3A", 1.0, Math.min(a, b), Math.max(a, b), -0.09, 0.0, end, 1.0);
         }

         // The capping between two lanes.
         if (i < 2) {
            this.block("block/dark_oak_planks", c + Bowling.HALF + 0.24, -0.09, 0.0, c + gap - Bowling.HALF - 0.24, 0.05, end - 0.2);
         }

         // Arrows and dots to aim by.
         for (int k = -3; k <= 3; k++) {
            double z = 4.7 - Math.abs(k) * 0.22;
            double x = c + k * 0.13;
            this.face("#6B4A22", 1.0, true, x, 0.004, z + 0.2, x, 0.004, z + 0.2, x + 0.028, 0.004, z, x - 0.028, 0.004, z, 1.0, 1.0);
            if (k != 0) {
               this.floor("#6B4A22", 1.0, x - 0.014, x + 0.014, 0.004, 2.1, 2.16, 1.0);
            }
         }

         // Dark where the pins go.
         this.face("#07080D", 1.0, true, c - gap / 2.0, 1.1, end + 0.4, c + gap / 2.0, 1.1, end + 0.4, c + gap / 2.0, -0.5, end + 0.4, c - gap / 2.0, -0.5, end + 0.4, 1.0, 1.0);
         this.block("block/dark_oak_planks", c + gap / 2.0 - 0.13, 0.05, Bowling.PINS - 0.5, c + gap / 2.0 + 0.13, 1.0, end + 0.4);
         if (i != 0) {
            Bowling o = this.side[i + 2];
            for (Bowling.Pin p : o.lane.pins) {
               if (!p.gone && p.z < end + 0.3) {
                  double lying = Math.sin(p.tilt);
                  this.pin(p.x + c, p.y + 0.055 * lying, p.z, p.dx * lying, Math.cos(p.tilt), p.dz * lying, 5, 0.85);
               }
            }

            boolean roll = o.phase != Bowling.Phase.AIM;
            if (o.lane.rolling || roll && o.lane.y > -0.5) {
               this.shadow(o.lane.x + c, 0.006, o.lane.z, 0.12, 0.12, 0.6);
               this.bowl(i & 1, o.lane.x + c, o.lane.y, o.lane.z, o.lane.rolled);
            }

            // Where the other player waits there is no room for one more.
            if (i != 1 || this.was == null || this.was.players() == 1) {
               this.bowler(o, SKINS[i + 2], roll, smooth((o.t - 2.4) / 0.7), 0.1, c, i + 2);
            }
         }
      }

      for (Bowling.Pin p : l.pins) {
         if (p.gone) {
            continue;
         }

         double z = bar && p.falling ? Math.max(p.z, barZ + 0.05) : p.z;
         double lying = Math.sin(p.tilt);
         if (z < end + 0.3) {
            this.pin(p.x, p.y + drop + 0.055 * lying, z, p.dx * lying, Math.cos(p.tilt), p.dz * lying, 8, 1.06);
            if (drop == 0.0 && p.y > -0.05) {
               this.shadow(p.x, 0.005, z, 0.06, 0.05, 0.72);
            }
         }
      }

      if (bar) {
         this.block("#3B4252", -0.75, 0.04, barZ, 0.75, 0.32, barZ + 0.05);
      }

      // The front above the pins: a sunset in stripes.
      double front = Bowling.PINS - 0.55;
      String[] bands = {"#2B1B5A", "#5A2A86", "#A8388F", "#E8567C", "#FF8A5C", "#FFC25C"};
      for (int i = 0; i < bands.length; i++) {
         double y1 = 2.35 - i * 0.225;
         this.face(bands[i], 1.0, true, -5.6, y1, front, 5.6, y1, front, 5.6, y1 - 0.225, front, -5.6, y1 - 0.225, front, 1.0, 1.0);
      }

      this.disc("#FFE9A8", 0.0, 1.42, front - 0.01, 0.42, 18, true);
      for (int i = -2; i <= 2; i++) {
         this.face("#1C1238", 1.0, true, i * 2.6 - 1.7, 1.0, front - 0.02, i * 2.6, 1.0 + 0.62 + (i & 1) * 0.16, front - 0.02, i * 2.6 + 1.7, 1.0, front - 0.02, i * 2.6, 1.0, front - 0.02, 1.0, 1.0);
      }

      this.face("#FF5D8F", 1.25, true, -5.6, 1.03, front - 0.03, 5.6, 1.03, front - 0.03, 5.6, 0.97, front - 0.03, -5.6, 0.97, front - 0.03, 1.0, 1.0);
      this.face("#1A2036", 1.0, true, -5.6, 3.6, front, 5.6, 3.6, front, 5.6, 2.35, front, -5.6, 2.35, front, 1.0, 1.0);
      // Walls with rows of light, and the ceiling, which is only there from below.
      for (int s = -1; s <= 1; s += 2) {
         double x = s * 5.6;
         this.face("#252C4A", 1.0, true, x, 3.6, -9.0, x, 3.6, front, x, 0.0, front, x, 0.0, -9.0, 1.0, 1.0);
         for (int k = 0; k < 3; k++) {
            String c = k == 0 ? "#53E0FF" : k == 1 ? "#FF5D8F" : "#FFC25C";
            double y = 2.7 - k * 0.32;
            this.face(c, 1.2, true, x - s * 0.02, y + 0.05, -9.0, x - s * 0.02, y + 0.05, front, x - s * 0.02, y, front, x - s * 0.02, y, -9.0, 1.0, 1.0);
         }
      }

      if (this.eyeY < 3.6) {
         this.face("#171C30", 1.0, true, -5.6, 3.6, -9.0, 5.6, 3.6, -9.0, 5.6, 3.6, front, -5.6, 3.6, front, 1.0, 1.0);
         for (int k = 0; k < 6; k++) {
            double z = -5.0 + k * 3.9;
            for (int s = -1; s <= 1; s++) {
               this.face("#FFF1D0", 1.1, true, s * 2.9 - 0.5, 3.58, z, s * 2.9 + 0.5, 3.58, z, s * 2.9 + 0.5, 3.58, z + 0.35, s * 2.9 - 0.5, 3.58, z + 0.35, 1.0, 1.0);
            }
         }
      }

      if (this.eyeZ > -9.0) {
         this.face("#1E2440", 1.0, true, -5.6, 3.6, -9.0, 5.6, 3.6, -9.0, 5.6, 0.0, -9.0, -5.6, 0.0, -9.0, 1.0, 1.0);
      }
   }

   /** A flat round face: towards the player (up = true: standing), or lying on the ground. */
   private void disc(String t, double x, double y, double z, double r, int sides, boolean up) {
      for (int i = 0; i < sides; i += 2) {
         double a = i * Math.PI * 2.0 / sides;
         double b = (i + 1) * Math.PI * 2.0 / sides;
         double c = (i + 2) * Math.PI * 2.0 / sides;
         if (up) {
            this.face(t, 1.0, true, x, y, z, x + Math.sin(a) * r, y + Math.cos(a) * r, z, x + Math.sin(b) * r, y + Math.cos(b) * r, z, x + Math.sin(c) * r, y + Math.cos(c) * r, z, 1.0, 1.0);
         } else {
            this.face(t, 1.0, true, x, y, z, x + Math.sin(a) * r, y, z + Math.cos(a) * r, x + Math.sin(b) * r, y, z + Math.cos(b) * r, x + Math.sin(c) * r, y, z + Math.cos(c) * r, 1.0, 1.0);
         }
      }
   }

   // ------------------------------------------------------------ archery

   private void archery(Archery a) {
      double far = a.far();
      double k = a.turn() == 0 && a.phase == Archery.Phase.AIM && a.drawing ? smooth(a.drawn * 1.6) : 0.0;
      double[] s = a.drawing ? a.sway() : new double[2];
      double tx = a.aimX + s[0];
      double ty = Archery.MIDDLE + a.aimY + s[1];
      if (this.wasPart != a.phase && a.phase == Archery.Phase.AIM) {
         this.cut = true;
      }

      this.wasPart = a.phase;
      if (a.phase == Archery.Phase.FLY) {
         double z = Math.min(a.z, far - 0.2);
         double[] at = a.target(a.clock);
         this.glide(16.0, a.x * 0.85 + 0.12, Math.max(0.5, a.y + 0.3), z - 2.3, lerp(a.x * 0.4, at[0], smooth(z / far)), lerp(a.y, Archery.MIDDLE + at[1], 0.5), z + 9.0, 330.0);
      } else if (a.phase == Archery.Phase.SHOW) {
         double[] at = a.last().points() == Archery.GOLD ? new double[]{Archery.APPLE_X + 0.3, 0.2} : a.target(a.clock);
         this.glide(7.0, at[0] + 0.45, 1.62 + at[1] * 0.6, far - 2.7, at[0], Archery.MIDDLE - 0.05 + at[1], far, 400.0);
      } else {
         // From over the shoulder to along the arrow.
         double zoom = 88.0 / Archery.FACE * far;
         double f = Math.exp(lerp(Math.log(330.0), Math.log(zoom), k));
         double q = smooth(k * 1.4);
         double ex = lerp(1.75, 0.0, q);
         double ez = lerp(-3.9, 0.4, q);
         double ey = lerp(1.95, Archery.EYE, q);
         this.glide(this.cut ? 1000.0 : k > 0.0 ? 60.0 : 8.0, ex, ey, ez, lerp(0.2, tx, q), lerp(1.15, ty, q), lerp(6.0, far, q), f);
      }

      this.sky(SKY, HAZE, 90.0, 330.0);
      this.trick = a;
      this.field(far, a.wind);
      this.trick = null;
      double[] at = a.target(a.clock);
      for (Archery.Hit h : a.hits) {
         if (h.points() == Archery.GOLD) {
            if (a.phase == Archery.Phase.SHOW && h == a.last()) {
               this.arrow(h.who(), h.x(), h.y(), far + 0.3, 0.0, 0.03, 1.0);
            }
         } else if (h.stuck()) {
            this.arrow(h.who(), at[0] + h.x(), Archery.MIDDLE + at[1] + h.y(), far + 0.16, h.x() * 0.05, 0.03, 1.0);
         } else {
            this.arrow(h.who(), h.x(), 0.12, h.y() < -0.5 ? far - Archery.MILL_NEAR - 0.6 : far + 5.0, 0.0, 0.5, 1.0);
         }
      }

      if (a.phase == Archery.Phase.FLY) {
         double v = Math.sqrt(a.vx * a.vx + a.vy * a.vy + a.vz * a.vz);
         this.arrow(a.turn(), a.x, a.y, a.z, a.vx / v, -a.vy / v, a.vz / v);
      }

      if (this.eyeZ < -0.8) {
         double d = a.phase == Archery.Phase.AIM ? smooth(a.drawn) : 0.0;
         double up = Math.max(d, a.phase == Archery.Phase.AIM ? 0.0 : 1.0);
         this.archer(this.skin(a, a.turn()), 0.0, d, up, a.phase == Archery.Phase.AIM, a.phase == Archery.Phase.FLY ? a.t : a.phase == Archery.Phase.AIM ? -1.0 : 9.0);
         if (a.players() == 2) {
            this.waits(this.skin(a, 1 - a.turn()), 2.3, 0.0, 0.5, -2.5, 1 - a.turn());
         }
      }

      for (int i = -1; i <= 1; i += 2) {
         // On both sides others shoot at their own targets.
         double u = (this.now + 2.4 + i * 1.7) % 7.0;
         int shot = (int)((this.now + 2.4 + i * 1.7) / 7.0);
         double x = i * 3.9;
         if (this.eyeZ < 0.5) {
            this.archer(i < 0 ? 4 : 7, x, u < 1.2 ? smooth(u / 1.2) : u < 2.6 ? 1.0 : 0.0, 1.0, u < 2.6 || u > 5.0, u > 5.0 ? 9.0 : u - 2.6);
         }

         for (int n = 0; n <= shot % 6; n++) {
            double hx = x + Math.sin(n * 5.1 + i) * 0.34;
            double hy = Archery.MIDDLE + Math.cos(n * 3.7 + i) * 0.3;
            double f = n == shot % 6 ? (u - 2.6) / 0.75 : 1.0;
            if (f >= 1.0) {
               this.arrow(n & 1, hx, hy, far + 0.16, 0.02, 0.03, 1.0);
            } else if (f > 0.0) {
               this.arrow(n & 1, lerp(x, hx, f), lerp(1.5, hy, f) + 1.2 * f * (1.0 - f), lerp(0.7, far, f), 0.0, (f - 0.5) * 0.12, 1.0);
            }
         }
      }

      this.clouds(46.0, this.now);
   }

   private void archer(int skin, double x, double d, double up, boolean nocked, double gone) {
      Pose p = Poses.archer(this.now, x, d, up, gone);
      this.shadow(x, 0.012, 0.0, 0.45, 0.45, 0.62);
      this.man(skin, x, 0.0, 0.0, p);
      double[] grip = this.hand(1, 0.0, -0.5, 0.0);
      this.bow(grip, 0.0, 0.0, 1.0, nocked ? d > 0.02 ? this.hand(0, 0.0, -0.5, 0.0) : new double[]{grip[0], grip[1], grip[2] - 0.2} : null);
   }

   /** The bow in a hand; the arrow points along x, z. {@code nock}: where the string is held, or null. */
   private void bow(double[] g, double dx, double dy, double dz, double[] nock) {
      double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
      dx /= d;
      dy /= d;
      dz /= d;
      // Which way its limbs go: straight across the arrow.
      double ux = 0.0;
      double uy = 1.0;
      double uz = 0.0;
      if (Math.abs(dy) > 0.5) {
         ux = 1.0;
         uy = 0.0;
      }

      double k = ux * dx + uy * dy + uz * dz;
      ux -= dx * k;
      uy -= dy * k;
      uz -= dz * k;
      double u = Math.sqrt(ux * ux + uy * uy + uz * uz);
      ux /= u;
      uy /= u;
      uz /= u;
      double pull = nock == null ? 0.0 : Math.max(0.0, Math.min(1.0, (Math.sqrt(Math.pow(nock[0] - g[0], 2) + Math.pow(nock[1] - g[1], 2) + Math.pow(nock[2] - g[2], 2)) - 0.2) / 0.5));
      double[][] tips = new double[2][];
      for (int s = -1; s <= 1; s += 2) {
         double[] a = {g[0], g[1], g[2]};
         double[][] way = {{0.16, 0.03}, {0.46, -0.02 - pull * 0.05}, {0.7 - pull * 0.06, -0.15 - pull * 0.12}};
         for (int i = 0; i < 3; i++) {
            double[] b = {g[0] + ux * s * way[i][0] + dx * way[i][1], g[1] + uy * s * way[i][0] + dy * way[i][1], g[2] + uz * s * way[i][0] + dz * way[i][1]};
            this.beam(i == 0 ? "#2B2F38" : "#B4472B", 1.0, a[0], a[1], a[2], b[0], b[1], b[2], 0.026 - i * 0.005, 0.022 - i * 0.006);
            a = b;
         }

         tips[s < 0 ? 0 : 1] = a;
      }

      double[] m = nock != null ? nock : new double[]{(tips[0][0] + tips[1][0]) / 2.0, (tips[0][1] + tips[1][1]) / 2.0, (tips[0][2] + tips[1][2]) / 2.0};
      this.beam("#F2EEE2", 1.0, tips[0][0], tips[0][1], tips[0][2], m[0], m[1], m[2], 0.005, 0.005);
      this.beam("#F2EEE2", 1.0, tips[1][0], tips[1][1], tips[1][2], m[0], m[1], m[2], 0.005, 0.005);
      if (nock != null) {
         this.beam("#E9DDBF", 1.0, m[0], m[1], m[2], g[0] + dx * 0.1, g[1] + dy * 0.1, g[2] + dz * 0.1, 0.008, 0.008);
      }
   }

   private void arrow(int who, double x, double y, double z, double dx, double down, double dz) {
      double len = 0.72;
      double bx = x - dx * len;
      double by = y + down * len;
      double bz = z - dz * len;
      this.beam("#E9DDBF", 1.0, bx, by, bz, x, y, z, 0.009, 0.009);
      String c = who == 0 ? "#FF7A3D" : "#3E8BFF";
      for (int i = 0; i < 3; i++) {
         double a = i * 2.1 + 0.3;
         double ox = Math.sin(a) * 0.04;
         double oy = Math.cos(a) * 0.04;
         this.face(c, 1.0, true, bx + ox, by + oy, bz, bx + ox, by + oy, bz + 0.13, bx, by, bz + 0.17, bx, by, bz, 1.0, 1.0);
      }
   }

   private void field(double far, double wind) {
      this.floor(GRASS + "79B24A", 1.0, -140.0, 140.0, -0.02, -40.0, 200.0, 2.0);
      for (int i = -4; i < 24; i++) {
         this.floor(GRASS + (i % 2 == 0 ? "86C255" : "7AB54B"), 1.0, -6.0, 6.0, 0.0, i * 4.0, i * 4.0 + 4.0, 1.0);
      }

      this.floor("#F4F2EC", 1.0, -6.0, 6.0, 0.008, 0.5, 0.58, 1.0);
      for (double d : Archery.FAR) {
         this.floor("#F4F2EC", 0.9, -6.0, 6.0, 0.008, d, d + 0.08, 1.0);
      }

      for (int i = -1; i <= 1; i++) {
         if (i != 0 || this.trick == null || this.trick.trick() == Archery.Trick.STILL || this.trick.trick() == Archery.Trick.MILL) {
            this.butt(i * 3.9, far, i == 0);
         }
      }

      if (this.trick != null) {
         this.tricks(this.trick, far);
      }

      // Fence, flags in the wind, and trees.
      for (int s = -1; s <= 1; s += 2) {
         for (int i = 0; i < 12; i++) {
            double z = -4.0 + i * 7.0;
            this.block("block/oak_log", s * 6.6 - 0.09, 0.0, z - 0.09, s * 6.6 + 0.09, 1.0, z + 0.09);
            if (i < 11) {
               this.beam("block/oak_planks", 1.0, s * 6.6, 0.8, z, s * 6.6, 0.8, z + 7.0, 0.05, 0.05);
               this.beam("block/oak_planks", 1.0, s * 6.6, 0.42, z, s * 6.6, 0.42, z + 7.0, 0.05, 0.05);
            }
         }

         for (int i = 0; i < 4; i++) {
            this.flag(s * 6.6, 0.0, 6.0 + i * 16.0, 3.4, wind, 0.4, CROWD[i], 1.0);
         }

         for (int i = 0; i < 17; i++) {
            double x = s * (10.5 + (i * 7 % 5) * 1.9);
            this.tree(x, 0.0, -6.0 + i * 6.3, 0.95 + (i * 13 % 7) * 0.08, i * 5 % 3);
         }
      }

      for (int i = 0; i < 13; i++) {
         this.tree(-27.0 + i * 4.6, 0.0, 88.0 + (i * 11 % 5) * 2.0, 1.25, i % 3);
      }
   }

   private void butt(double x, double far, boolean near) {
      double y = Archery.MIDDLE;
      this.beam("block/spruce_log", 1.0, x - 0.5, 0.0, far + 0.1, x - 0.12, 2.15, far + 0.5, 0.05, 0.05);
      this.beam("block/spruce_log", 1.0, x + 0.5, 0.0, far + 0.1, x + 0.12, 2.15, far + 0.5, 0.05, 0.05);
      this.beam("block/spruce_log", 1.0, x, 0.0, far + 1.4, x, 2.1, far + 0.55, 0.05, 0.05);
      this.block("block/hay_block_side", x - 0.78, y - 0.78, far + 0.08, x + 0.78, y + 0.78, far + 0.4);
      this.shadow(x, 0.01, far + 0.4, 0.9, 0.5, 0.65);
      this.rings(x, y, far, near);
   }

   /** The game that is on, while its field is drawn. */
   private Archery trick;

   private void tricks(Archery a, double far) {
      double[] at = a.target(a.clock);
      double y = Archery.MIDDLE + at[1];
      switch (a.trick()) {
         case RAIL -> {
            // On wheels, along a rail.
            for (int s = 0; s < 2; s++) {
               this.beam("#7D8694", 1.0, -2.1, 0.07, far + 0.1 + s * 0.42, 2.1, 0.07, far + 0.1 + s * 0.42, 0.035, 0.035);
            }

            this.block("block/spruce_planks", at[0] - 0.62, 0.2, far + 0.06, at[0] + 0.62, 0.34, far + 0.56);
            for (int s = -1; s <= 1; s += 2) {
               this.lathe(new String[]{"#2B2F38", "#C9CED6"}, new double[]{0.0, 0.07, 0.071}, new double[]{0.14, 0.14, 0.0}, 10, at[0] + s * 0.42, 0.18, far + 0.06, 0.0, 0.0, -1.0, 0.0, 1.0);
               this.beam("block/spruce_log", 1.0, at[0] + s * 0.4, 0.3, far + 0.42, at[0] + s * 0.4, 1.3, far + 0.42, 0.05, 0.05);
               this.block("#E4574C", s * 2.15 - 0.08, 0.0, far, s * 2.15 + 0.08, 0.4, far + 0.6);
            }
         }
         case SWING -> {
            // On two ropes from a beam.
            double top = Archery.MIDDLE + Archery.ROPE;
            for (int s = -1; s <= 1; s += 2) {
               this.beam("block/spruce_log", 1.0, s * 2.3, 0.0, far + 0.24, s * 2.1, top, far + 0.24, 0.1, 0.09);
               this.beam("#D9C08A", 1.0, s * 0.35, top, far + 0.24, at[0] + s * 0.55, y + 0.75, far + 0.24, 0.022, 0.022);
            }

            this.beam("block/spruce_log", 1.0, -2.5, top, far + 0.24, 2.5, top, far + 0.24, 0.1, 0.1);
         }
         case MILL -> {
            double z = far - Archery.MILL_NEAR;
            this.beam("block/spruce_log", 1.0, Archery.MILL_X, 0.0, z + 0.3, Archery.MILL_X, Archery.MILL_Y, z + 0.3, 0.13, 0.1);
            for (int i = 0; i < 4; i++) {
               double q = a.mill(a.clock) + i * Math.PI / 2.0;
               double ux = Math.cos(q);
               double uy = Math.sin(q);
               double wx = -uy * Archery.BLADE_WIDE;
               double wy = ux * Archery.BLADE_WIDE;
               double ex = Archery.MILL_X + ux * Archery.BLADE;
               double ey = Archery.MILL_Y + uy * Archery.BLADE;
               double sx = Archery.MILL_X + ux * 0.3;
               double sy = Archery.MILL_Y + uy * 0.3;
               this.face(i % 2 == 0 ? "#E4574C" : "#FFF6E2", 1.0, true, sx + wx, sy + wy, z, ex + wx, ey + wy, z, ex - wx, ey - wy, z, sx - wx, sy - wy, z, 1.0, 1.0);
               this.beam("block/spruce_log", 1.0, Archery.MILL_X, Archery.MILL_Y, z + 0.05, ex, ey, z + 0.05, 0.05, 0.035);
            }

            this.dot("#F0B32E", 1.0, Archery.MILL_X, Archery.MILL_Y, z - 0.03, 0.17);
         }
         default -> {
         }
      }

      if (a.trick() == Archery.Trick.RAIL || a.trick() == Archery.Trick.SWING) {
         this.shadow(at[0], 0.01, far + 0.4, 0.9, 0.5, 0.65);
         this.block("block/hay_block_side", at[0] - 0.78, y - 0.78, far + 0.08, at[0] + 0.78, y + 0.78, far + 0.4);
         this.rings(at[0], y, far, true);
      }

      if (a.golden() && !(a.phase == Archery.Phase.SHOW && a.last().points() == Archery.GOLD)) {
         double ay = a.apple(a.clock);
         double x = Archery.APPLE_X;
         this.beam("block/spruce_log", 1.0, x - 0.35, 0.0, far + 0.05, x - 0.35, 2.5, far + 0.05, 0.035, 0.03);
         this.beam("block/spruce_log", 1.0, x - 0.35, 2.48, far + 0.05, x + 0.08, 2.48, far + 0.05, 0.025, 0.025);
         this.beam("#D9C08A", 1.0, x, 2.48, far + 0.05, x, ay, far + 0.05, 0.007, 0.007);
         this.dot("#FFC928", 1.0, x, ay, far + 0.02, Archery.APPLE);
         this.dot("#FFF1A8", 1.0, x - 0.025, ay + 0.028, far - 0.05, 0.018);
         this.block("#4FAE46", x + 0.005, ay + 0.07, far, x + 0.05, ay + 0.095, far + 0.03);
      }
   }

   private void rings(double x, double y, double far, boolean near) {
      String[] c = {"#F4F2EC", "#22252C", "#3F8FE0", "#E0382E", "#FFD23A"};
      for (int i = 0; i < 5; i++) {
         double r = Archery.FACE * (1.0 - i * 0.2);
         this.disc(c[i], x, y, far + 0.06 - i * 0.008, r, near ? 24 : 12, true);
         if (near && far - this.eyeZ < 7.0 * this.focal / 330.0) {
            // The line between two rings of one colour.
            this.disc(i == 1 ? "#8A8D94" : "#5A5650", x, y, far + 0.057 - i * 0.008, r - Archery.FACE * 0.1 + 0.004, 24, true);
            this.disc(c[i], x, y, far + 0.054 - i * 0.008, r - Archery.FACE * 0.1 - 0.002, 24, true);
         }
      }
   }

   /** A flag on a pole; it hangs in still air and stands out in a strong wind. */
   private void flag(double x, double y, double z, double high, double windX, double windZ, String color, double size) {
      this.beam("#E9EDF2", 1.0, x, y, z, x, y + high, z, 0.03 * size, 0.022 * size);
      double w = Math.hypot(windX, windZ);
      double out = 0.25 + 0.75 * smooth(w / 6.0);
      double dx = w < 0.01 ? 1.0 : windX / w;
      double dz = w < 0.01 ? 0.0 : windZ / w;
      double lx = x;
      double ly = 0.0;
      double lz = z;
      double len = 0.32 * size;
      for (int i = 0; i < 4; i++) {
         double a = Math.sin(this.now * (3.0 + w) - i * 1.1) * 0.35 * (i + 1) * 0.4;
         double nx = lx + (dx * out - dz * a) * len;
         double nz = lz + (dz * out + dx * a) * len;
         double ny = ly - (1.0 - out) * len;
         double t = y + high - 0.04 * size;
         this.face(color, i % 2 == 0 ? 1.0 : 0.9, true, lx, t + ly, lz, nx, t + ny, nz, nx, t + ny - 0.72 * size, nz, lx, t + ly - 0.72 * size, lz, 1.0, 1.0);
         lx = nx;
         ly = ny;
         lz = nz;
      }
   }

   private void tree(double x, double y, double z, double s, int kind) {
      if (this.hidden(x, y + 3.5 * s, z, 4.5 * s)) {
         return;
      }

      double away = Math.hypot(x - this.eyeX, z - this.eyeZ) * 290.0 / this.focal;
      double t = 0.2 * s;
      if (away < 70.0) {
         this.shadow(x + 0.4 * s, y + 0.03, z, 1.7 * s, 1.5 * s, 0.74);
      }

      double gust = Math.min(1.0, Math.hypot(this.blowX, this.blowZ) / 7.0);
      double sway = (0.03 + gust * 0.3) * s * (0.6 + 0.6 * Math.sin(this.now * (1.4 + gust * 2.4) + x * 0.7 + z * 0.31));
      double sx = sway * (this.blowX / 7.0);
      double sz = sway * (this.blowZ / 7.0);
      if (kind != 3) this.beam(kind == 0 ? "block/oak_log" : kind == 1 ? "block/birch_log" : "block/spruce_log", 1.0, x, y - 0.4, z, x + sx * 0.4, y + 3.3 * s, z + sz * 0.4, t * 1.25, t * 0.8);
      int sides = away < 45.0 ? 10 : away < 120.0 ? 7 : 5;
      if (kind == 3) {
         this.palm(x, y, z, s, sx, sz, away);
         return;
      }

      String[] c = CROWNS[kind];
      if (kind == 2) {
         for (int i = 0; i < 3; i++) {
            double r = (1.95 - i * 0.5) * s;
            double b = y + (1.5 + i * 1.55) * s;
            double u = (i + 1) * 0.4;
            this.lathe(new String[]{c[0], c[1 + i % 2]}, new double[]{0.0, 0.16 * s, 2.3 * s}, new double[]{r * 0.8, r, 0.04}, sides, x + sx * u, b, z + sz * u, sx * 0.1, 1.0, sz * 0.1, i, 1.0);
         }
      } else {
         this.crown(c, x + sx, y + 4.4 * s, z + sz, 1.95 * s, sides);
         if (away < 120.0) {
            this.crown(c, x + sx * 1.1 + 1.15 * s, y + 3.9 * s, z + sz + 0.3 * s, 1.2 * s, sides);
            this.crown(c, x + sx * 1.1 - 1.1 * s, y + 4.0 * s, z + sz - 0.4 * s, 1.15 * s, sides);
         }
      }
   }

   /** A bent trunk and leaves that hang over. */
   private void palm(double x, double y, double z, double s, double sx, double sz, double away) {
      double way = x * 1.7 + z * 0.9;
      double lx = Math.cos(way) * 1.1 * s;
      double lz = Math.sin(way) * 1.1 * s;
      double tx = x + lx + sx * 1.6;
      double ty = y + 5.0 * s;
      double tz = z + lz + sz * 1.6;
      this.beam("#9A7650", 1.0, x, y - 0.4, z, x + lx * 0.4 + sx * 0.4, y + 2.6 * s, z + lz * 0.4 + sz * 0.4, 0.2 * s, 0.15 * s);
      this.beam("#A88560", 1.0, x + lx * 0.4 + sx * 0.4, y + 2.6 * s, z + lz * 0.4 + sz * 0.4, tx, ty, tz, 0.15 * s, 0.12 * s);
      int n = away < 110.0 ? 8 : 5;
      for (int i = 0; i < n; i++) {
         double a = way + i * Math.PI * 2.0 / n;
         double u = Math.cos(a);
         double w = Math.sin(a);
         double up = (i % 2 == 0 ? 0.55 : 0.25) * s;
         double mx = tx + u * 1.35 * s + sx * 0.5;
         double mz = tz + w * 1.35 * s + sz * 0.5;
         double ex = tx + u * 2.5 * s + sx;
         double ez = tz + w * 2.5 * s + sz;
         String t = i % 2 == 0 ? "#4FAE46" : "#3F9A3E";
         // Flat leaves, seen from both sides.
         double px = -w * 0.42 * s;
         double pz = u * 0.42 * s;
         this.leaf(t, 1.0, tx, ty, tz, mx, ty + up, mz, px, pz, 0.35, 1.0);
         this.leaf(t, 0.86, mx, ty + up, mz, ex, ty - 0.75 * s, ez, px, pz, 1.0, 0.12);
      }

      if (away < 60.0) {
         this.dot("#6B4A2C", 1.0, tx + 0.18 * s, ty - 0.14 * s, tz, 0.15 * s);
         this.dot("#7A5634", 1.0, tx - 0.14 * s, ty - 0.16 * s, tz + 0.12 * s, 0.14 * s);
      }
   }

   private void leaf(String t, double light, double ax, double ay, double az, double bx, double by, double bz, double px, double pz, double w0, double w1) {
      this.face(t, light, true, ax - px * w0, ay, az - pz * w0, ax + px * w0, ay, az + pz * w0, bx + px * w1, by, bz + pz * w1, bx - px * w1, by, bz - pz * w1, 1.0, 1.0);
   }

   private static final String[][] CROWNS = {{"#3E7F2E", "#4C9636", "#5BAA3F", "#6FBF4B", "#86D25A"}, {"#5B8C36", "#6CA340", "#80B94C", "#96CC5C", "#AADB6E"}, {"#2C5F3C", "#37754A", "#438856"}};
   private static final double[] CROWN_AT = {-0.8, -0.45, 0.0, 0.4, 0.75, 0.93};
   private static final double[] CROWN_R = {0.45, 0.9, 1.0, 0.9, 0.58, 0.05};
   private double blowX = 1.5;
   private double blowZ = 0.5;

   private void crown(String[] c, double x, double y, double z, double r, int sides) {
      double[] at = new double[6];
      double[] ra = new double[6];
      for (int i = 0; i < 6; i++) {
         at[i] = CROWN_AT[i] * r * 0.92;
         ra[i] = CROWN_R[i] * r;
      }

      this.lathe(c, at, ra, sides, x, y, z, 0.0, 1.0, 0.0, 0.3, 1.0);
   }

   private final double[][] airs = new double[34][];

   /** The wind to look at: white strokes that fly by, and leaves among them. */
   private void breeze(double cx, double cz, java.util.function.DoubleBinaryOperator ground, double windX, double windZ) {
      double w = Math.hypot(windX, windZ);
      this.blowX = w < 0.1 ? 0.6 : windX;
      this.blowZ = w < 0.1 ? 0.2 : windZ;
      if (w < 0.4) {
         return;
      }

      double dx = windX / w;
      double dz = windZ / w;
      int count = (int)Math.min(this.airs.length, 9 + w * 3.4);
      for (int i = 0; i < count; i++) {
         double[] a = this.airs[i];
         if (a == null || a[3] <= 0.0 || Math.hypot(a[0] - cx, a[2] - cz) > 34.0) {
            double q = this.random.nextDouble() * Math.PI * 2.0;
            double r = 3.0 + Math.sqrt(this.random.nextDouble()) * 24.0;
            double x = cx + Math.sin(q) * r - dx * 6.0;
            double z = cz + Math.cos(q) * r - dz * 6.0;
            double life = 1.1 + this.random.nextDouble() * 1.4;
            a = this.airs[i] = new double[]{x, 0.7 + this.random.nextDouble() * 5.0, z, life, life, this.random.nextDouble() * 9.0};
         }

         double v = 3.0 + w * 1.7;
         a[0] += dx * v * this.dt;
         a[2] += dz * v * this.dt;
         a[3] -= this.dt;
         double y = ground.applyAsDouble(a[0], a[2]) + a[1];
         if (i % 4 == 3) {
            double f = this.now * 5.0 + a[5];
            this.face(i % 8 == 3 ? "#9CCB4E" : "#E3B74A", 1.0, true, a[0], y + Math.sin(f) * 0.3, a[2], a[0] + 0.13 * Math.cos(f), y + Math.sin(f) * 0.3 + 0.05, a[2] + 0.06, a[0] + 0.1, y + Math.sin(f) * 0.3 - 0.07, a[2] + 0.1 * Math.sin(f), a[0], y + Math.sin(f) * 0.3 - 0.06, a[2], 1.0, 1.0);
            continue;
         }

         double k = Math.sin(Math.PI * a[3] / a[4]);
         this.sheer(k > 0.66 ? 3 : k > 0.33 ? 5 : 6);
         double len = 0.24 + w * 0.075;
         double px = a[0];
         double py = y + Math.sin(a[5]) * 0.12;
         double pz = a[2];
         for (int n = 1; n < 8; n++) {
            double qx = a[0] - dx * len * n;
            double qz = a[2] - dz * len * n;
            double qy = y + Math.sin(a[5] + n * 0.75) * 0.12;
            double t = Math.max(0.03, 1.1 * Math.hypot(qx - this.eyeX, qz - this.eyeZ) / this.focal) * Math.sin(Math.PI * n / 8.0);
            this.face("#FFFFFF", 1.0, true, px, py + t, pz, qx, qy + t, qz, qx, qy - t, qz, px, py - t, pz, 1.0, 1.0);
            px = qx;
            py = qy;
            pz = qz;
         }

         this.sheer(0);
      }
   }

   // ------------------------------------------------------------ golf

   /** 0 to 1: a flight over the hole; less than 0: none. */
   public double tour = -1.0;
   private boolean rested;

   private void golf(Golf g) {
      Hole h = g.hole();
      int who = g.turn();
      double bx = g.ballX();
      double by = g.ballY();
      double bz = g.ballZ();
      double sin = Math.sin(g.aim);
      double cos = Math.cos(g.aim);
      boolean putt = g.club == Club.PUTTER;
      boolean fly = g.phase == Golf.Phase.FLY;
      String part = g.at + "/" + who + "/" + (g.phase == Golf.Phase.AIM || g.phase == Golf.Phase.SWING);
      if (!part.equals(this.wasPart)) {
         this.cut |= g.phase == Golf.Phase.AIM;
         this.wasPart = part;
      }

      double lx = g.lie[who][0];
      double lz = g.lie[who][1];
      if (this.tour >= 0.0) {
         // Over the whole hole, from the green back to the tee.
         double k = smooth(this.tour);
         double s = lerp(h.length() - 34.0, -4.4, k);
         double[] e = h.along(s, 0.0);
         double x = lerp(e[0], 0.35, smooth((k - 0.8) / 0.2));
         double z = lerp(e[1], -4.4, smooth((k - 0.8) / 0.2));
         double[] to = h.along(Math.min(h.length(), s + lerp(34.0, 60.0, k)), 0.0);
         double ty = h.height(to[0], to[1]);
         this.cut = true;
         this.glide(1.0, x, h.height(x, z) + lerp(17.0, 2.6, smooth((k - 0.55) / 0.45)), z, to[0], lerp(ty, h.height(0.0, 0.0) + 0.3, smooth((k - 0.75) / 0.25)), to[1], 290.0);
      } else if (g.phase == Golf.Phase.AIM || g.phase == Golf.Phase.SWING || fly && g.t < (putt ? 0.25 : 0.5)) {
         double back = putt ? 3.0 : 4.4;
         double ex = lx - sin * back + cos * 0.35;
         double ez = lz - cos * back - sin * 0.35;
         double ey = Math.max(h.height(lx, lz), h.height(ex, ez)) + (putt ? 1.75 : 2.05);
         double look = putt ? 4.0 : 22.0;
         this.glide(12.0, ex, ey, ez, lx + sin * look, h.height(lx, lz) + (putt ? -0.35 : -0.6), lz + cos * look, putt ? 330.0 : 290.0);
      } else if (fly) {
         double vx = g.ball.vx;
         double vz = g.ball.vz;
         double v = Math.hypot(vx, vz);
         double dx = v < 1.0 ? sin : vx / v;
         double dz = v < 1.0 ? cos : vz / v;
         double back = putt ? 2.6 : g.ball.rolls ? 4.5 : 9.0;
         double ex = bx - dx * back;
         double ez = bz - dz * back;
         double ey = Math.max(by, h.height(ex, ez)) + (putt ? 1.5 : g.ball.rolls ? 2.0 : 3.0);
         this.glide(putt ? 4.0 : 5.0, ex, ey, ez, bx + dx * 2.0, by, bz + dz * 2.0, putt ? 330.0 : 300.0);
      } else {
         double dx = h.cupX - g.lie[who][0];
         double dz = h.cupZ - g.lie[who][1];
         double d = Math.max(0.01, Math.hypot(dx, dz));
         if (d < 0.05) {
            dx = sin;
            dz = cos;
            d = 1.0;
         }

         double ex = lx - dx / d * 4.2;
         double ez = lz - dz / d * 4.2;
         this.glide(2.5, ex, Math.max(h.height(lx, lz), h.height(ex, ez)) + 1.8, ez, lx + dx / d, h.height(lx, lz) + 0.1, lz + dz / d, 320.0);
      }

      this.weather(h);
      this.course(h, g.windX, g.windZ);
      boolean rests = g.phase == Golf.Phase.REST;
      if (rests && !this.rested) {
         double left = Math.hypot(h.cupX - lx, h.cupZ - lz);
         this.judged(left, putt, g.in(who) && left < 0.3);
      }

      this.rested = rests;
      this.life(h, new double[]{bx, by, bz}, this.now, this.dt);
      boolean there = this.tour < 0.0 || this.tour > 0.7;
      if (there && g.players() == 2 && (g.phase == Golf.Phase.AIM || g.phase == Golf.Phase.SWING || fly && g.t < 1.4)) {
         // The other one waits beside, with a club to lean on.
         double wx = lx + cos * (putt ? 1.5 : 1.75) + sin * 2.1;
         double wz = lz - sin * (putt ? 1.5 : 1.75) + cos * 2.1;
         double wy = h.height(wx, wz);
         if (h.ground(wx, wz) != Hole.Ground.WATER) {
            this.waits(this.skin(g, 1 - who), wx, wy, wz, g.aim - 2.2, 1 - who);
         }
      }

      for (int i = 0; i < g.players(); i++) {
         if (i != who && !g.in(i)) {
            this.golfBall(i, g.lie[i][0], h.height(g.lie[i][0], g.lie[i][1]), g.lie[i][1]);
         }
      }

      if (g.phase != Golf.Phase.REST || !g.in(who)) {
         this.golfBall(who, bx, by, bz);
         if (fly && !g.ball.rolls) {
            this.shadow(bx, h.height(bx, bz) + 0.05, bz, 0.12, 0.12, 0.55);
         }
      }

      if (there && (g.phase == Golf.Phase.AIM || g.phase == Golf.Phase.SWING || fly && g.t < 1.4)) {
         this.golfer(g, who, lx, h.height(lx, lz), lz);
      }

      this.clouds(62.0, this.now);
      this.breeze(this.eyeX + Math.sin(this.yaw) * 16.0, this.eyeZ + Math.cos(this.yaw) * 16.0, h::height, g.windX, g.windZ);
   }

   public static final double WALK = 1.7;

   private double clubLong = 1.0;

   private void golfer(Golf g, int who, double lx, double ly, double lz) {
      boolean putt = g.club == Club.PUTTER;
      double k = g.pull;
      double f = 0.0;
      double most = putt ? 0.35 : 1.0;
      // Down again the hips begin, then come the shoulders, the arms, and last the wrists with the club; so also after the ball.
      double hip = k;
      double chest = k;
      double wrist = k;
      double hipOn = 0.0;
      double chestOn = 0.0;
      double free = 0.0;
      double squat = 0.0;
      if (g.phase == Golf.Phase.SWING) {
         double u = Math.min(1.0, g.t / (Golf.SWING * 0.55));
         hip = g.pull * (1.0 - smooth(u * 1.7));
         chest = g.pull * (1.0 - smooth(u * 1.25));
         k = g.pull * (1.0 - u * u);
         wrist = g.pull * (1.0 - u * u * u * u);
         hipOn = g.pull * 0.4 * smooth((u - 0.35) / 0.65);
         squat = Math.sin(Math.PI * u) * g.pull;
      } else if (g.phase == Golf.Phase.FLY) {
         hip = chest = k = wrist = 0.0;
         double far = 0.25 + 0.75 * g.pull;
         // At the end a little too far, and the club sinks again.
         double ease = 1.0 - 0.22 * smooth((g.t - 0.6) / 0.8);
         hipOn = lerp(0.4 * g.pull, far, Poses.out(g.t / 0.3));
         chestOn = far * Poses.out(g.t / 0.38) * (0.5 + 0.5 * ease);
         f = far * Poses.out(g.t / 0.5) * ease * most;
         free = smooth((g.t - 0.12) / 0.35);
      }

      k *= most;
      wrist *= most;
      double sin = Math.sin(g.aim);
      double cos = Math.cos(g.aim);
      double stand = 0.5 + g.club.length * 0.3;
      double x = lx - cos * stand;
      double z = lz + sin * stand;
      double legs = putt ? 0.0 : 1.0;
      double turned = legs * (0.3 * hip - 0.5 * hipOn);
      double twist = most * (1.35 * chest - 1.55 * chestOn);
      double calm = g.phase == Golf.Phase.AIM ? Math.sin(this.now * 1.8) * (1.0 - Math.min(1.0, g.pull * 3.0)) : 0.0;
      Pose p = new Pose().set(Pose.HIPS, 11.4 + 0.08 * calm - 0.7 * squat * legs + 0.3 * chestOn * legs).set(Pose.TURN, g.aim + Math.PI / 2.0 + turned).set(Pose.LEAN, 0.42 + 0.01 * calm - 0.3 * chestOn * most).set(Pose.TWIST, twist - turned).set(Pose.HEAD, lerp(0.3, -0.1 * legs, free)).set(Pose.LOOK, -twist * 0.88 * (1.0 - free * 0.9))
         .set(Pose.KNEE_R, 0.2 + legs * (0.35 * squat + 0.75 * hipOn)).set(Pose.KNEE_L, 0.2 + legs * (0.22 * hip + 0.35 * squat)).set(Pose.LEG_R, -0.12 + legs * (0.12 * hipOn - 0.17 * squat)).set(Pose.LEG_L, -0.12 - legs * (0.1 * hip + 0.17 * squat));
      // Both hands stay on the club: up beside the right shoulder, and at the end beside the left one.
      double gx = lerp(lerp(0.0, 3.2, k), -3.8, f);
      double gy = lerp(lerp(-5.6, 1.8, k), 2.6, f);
      double gz = lerp(4.9, 5.6, Math.max(k, f)) + 1.2 * Math.sin(Math.PI * Math.max(k, f));
      Poses.reach(p, true, gx, gy, gz);
      Poses.reach(p, false, gx, gy, gz);
      if (g.phase == Golf.Phase.AIM && g.t < WALK && g.pull <= 0.0) {
         // Comes to the ball.
         double u = g.t / WALK;
         double go = smooth(u / 0.8);
         double wx = x - cos * 1.1 * (1.0 - go) - sin * 2.6 * (1.0 - go);
         double wz = z + sin * 1.1 * (1.0 - go) - cos * 2.6 * (1.0 - go);
         Pose walk = Poses.add(Poses.stride(go * 2.82 / Poses.cycle(0.6) * Math.PI * 2.0, 0.6), Pose.TURN, g.aim + 0.2);
         walk = walk.towards(p, smooth((u - 0.68) / 0.32));
         double wy = g.hole().height(wx, wz);
         this.shadow(wx, wy + 0.03, wz, 0.45, 0.45, 0.62);
         this.man(this.skin(g, who), wx, wy, wz, walk);
         double[] a = this.hand(0, 0.0, 0.0, 0.0);
         double down = smooth((u - 0.6) / 0.4);
         double long_ = g.club.length * 0.85;
         this.club(g.club, a, new double[]{lerp(a[0] + sin * long_ * 0.6, lx, down), lerp(a[1] - long_ * 0.62, ly + 0.03, down), lerp(a[2] + cos * long_ * 0.6, lz, down)}, g.aim);
         return;
      }

      this.shadow(x, ly + 0.03, z, 0.45, 0.45, 0.62);
      this.man(this.skin(g, who), x, ly, z, p);
      double[] a = this.hand(0, 0.0, 0.0, 0.0);
      double[] b = this.hand(1, 0.0, 0.0, 0.0);
      double[] grip = {(a[0] + b[0]) / 2.0, (a[1] + b[1]) / 2.0, (a[2] + b[2]) / 2.0};
      double dx = lx - grip[0];
      double dy = ly + 0.03 - grip[1];
      double dz = lz - grip[2];
      double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
      if (k <= 0.0 && f <= 0.0) {
         this.clubLong = d;
      }

      // The club goes round in one plane: down to the ball, and along where it is to go. The arms bring it, the wrists give the rest.
      double round = f > 0.0 ? 3.9 * f : -1.7 * k - 1.75 * wrist;
      double flat = Math.cos(0.95);
      double[] ball = {lx, ly + 0.03, lz};
      double[] way = {cos * flat * Math.cos(round) + sin * Math.sin(round), -Math.sin(0.95) * Math.cos(round), -sin * flat * Math.cos(round) + cos * Math.sin(round)};
      double q = smooth(Math.abs(round) * 2.5);
      double[] head = new double[3];
      for (int i = 0; i < 3; i++) {
         head[i] = lerp(ball[i], grip[i] + way[i] * this.clubLong, q);
      }

      this.club(g.club, grip, head, g.aim);
   }

   /** A club from the hands to its head. */
   private void club(Club c, double[] grip, double[] head, double aim) {
      double dx = head[0] - grip[0];
      double dy = head[1] - grip[1];
      double dz = head[2] - grip[2];
      this.beam("#20242C", 1.0, grip[0] - dx * 0.08, grip[1] - dy * 0.08, grip[2] - dz * 0.08, grip[0] + dx * 0.2, grip[1] + dy * 0.2, grip[2] + dz * 0.2, 0.017, 0.015);
      this.beam("#D5DAE2", 1.0, grip[0] + dx * 0.2, grip[1] + dy * 0.2, grip[2] + dz * 0.2, head[0], head[1], head[2], 0.011, 0.009);
      double fx = Math.cos(aim);
      double fz = -Math.sin(aim);
      double r = c == Club.DRIVER ? 0.065 : c.wood() ? 0.052 : 0.035;
      this.beam(c.wood() ? "#2A2F3A" : "#C3CAD6", 1.0, head[0] - fx * 0.05, head[1] + 0.01, head[2] - fz * 0.05, head[0] + fx * 0.06, head[1] + 0.01, head[2] + fz * 0.06, r * 0.8, r);
   }

   private void golfBall(int who, double x, double y, double z) {
      double d = Math.sqrt(Math.pow(x - this.eyeX, 2) + Math.pow(y - this.eyeY, 2) + Math.pow(z - this.eyeZ, 2));
      // Never smaller than one can see.
      double r = Math.max(0.034, d * 1.5 / this.focal);
      this.shadow(x, y + 0.012, z, r * 1.2, r * 0.9, 0.65);
      this.dot(who == 0 ? "#FFFFFF" : "#9CC8FF", 1.0, x, y + r, z, r);
   }

   private void weather(Hole h) {
      switch (h.course) {
         case PLAINS -> this.sky(0x64AEF4, 0xE9EBD2, 170.0, 520.0);
         case FOREST -> this.sky(0x6FA9D6, 0xB4D0BE, 90.0, 360.0);
         case ISLES -> this.sky(0x3C9BF2, 0xCBEEF8, 190.0, 560.0);
      }
   }

   /** Slowly over a hole, to see what the course is like. False while its ground is not painted yet. */
   public boolean view(Hole.Course c, double since, double now, double dt) {
      Hole h = Hole.of(c, 0);
      if (!h.ready()) {
         return false;
      }

      this.now = now;
      this.dt = dt;
      this.was = null;
      this.lens = this.wide ? 0.85 : 1.0;
      double s = 6.0 + (since * 7.0) % 130.0;
      double[] e = h.along(s, Math.sin(since * 0.16) * 9.0);
      double[] to = h.along(s + 62.0, 0.0);
      this.cut = true;
      this.glide(1.0, e[0], h.height(e[0], e[1]) + 13.0, e[1], to[0], h.height(to[0], to[1]) + (this.wide ? 6.0 : 0.0), to[1], 290.0);
      this.weather(h);
      this.course(h, 2.5, 1.0);
      this.life(h, null, now, dt);
      return true;
   }

   private void course(Hole h, double windX, double windZ) {
      this.land(h.land(), 480.0, 0.5, this.now);
      for (Hole.Tree t : h.trees) {
         this.tree(t.x(), t.y(), t.z(), t.size(), t.kind());
      }

      double y = h.height(h.cupX, h.cupZ);
      double far = Math.hypot(h.cupX - this.eyeX, h.cupZ - this.eyeZ);
      if (far < 40.0) {
         this.disc("#1C2B18", h.cupX, y + 0.012, h.cupZ, Golf.CUP, 12, false);
      }

      // The flag is seen from the tee.
      double big = Math.max(1.0, Math.min(3.2, far / 45.0));
      this.flag(h.cupX, y, h.cupZ, 2.3 * Math.max(1.0, big * 0.8), windX, windZ, "#F2402E", big);
      if (Math.hypot(this.eyeX, this.eyeZ) < 40.0) {
         double t = h.height(0.0, 0.0);
         for (int s = -1; s <= 1; s += 2) {
            this.block("#F2402E", s * 2.4 - 0.1, t, 0.4, s * 2.4 + 0.1, t + 0.2, 0.6);
         }
      }
   }

   // ------------------------------------------------------------ tennis

   /** Where the next ball is aimed at on the court; null: not shown. */
   public double[] target;

   private void tennis(Tennis m) {
      Tennis.Man me = m.men[0];
      this.glide(m.phase == Tennis.Phase.SERVE && m.t < 0.05 ? 1000.0 : 6.0, me.x * 0.84, this.wide ? 5.4 : 5.2, Math.min(-Tennis.LONG - 4.6, me.z - 5.8), me.x * 0.6 + m.showX() * 0.1, this.wide ? 0.0 : 1.5, Math.min(-3.6, me.z + 8.0), 300.0);
      this.sky(SKY, HAZE, 60.0, 260.0);
      this.court();
      if (this.target != null) {
         this.sheer(1);
         this.disc("#FFFFFF", this.target[0], 0.014, this.target[1], 1.0, 20, false);
         this.disc("#3E8BFF", this.target[0], 0.016, this.target[1], 0.72, 20, false);
         this.sheer(0);
      }

      if (this.target != null) {
         this.sheer(3);
         this.disc("#FFFFFF", this.target[0], 0.014, this.target[1], 0.62, 20, false);
         this.disc("#3E8BFF", this.target[0], 0.016, this.target[1], 0.46, 20, false);
         this.sheer(0);
      }

      double[] l = m.lands();
      if (l != null) {
         double r = 0.3 + 0.35 * Math.min(1.0, m.y / 3.0);
         for (int i = 0; i < 12; i++) {
            double a = i * Math.PI / 6.0;
            double b = a + 0.4;
            this.face("#FFE24A", 1.0, true, l[0] + Math.sin(a) * r, 0.02, l[1] + Math.cos(a) * r, l[0] + Math.sin(b) * r, 0.02, l[1] + Math.cos(b) * r, l[0] + Math.sin(b) * r * 0.78, 0.02, l[1] + Math.cos(b) * r * 0.78, l[0] + Math.sin(a) * r * 0.78,
               0.02, l[1] + Math.cos(a) * r * 0.78, 1.0, 1.0);
         }
      }

      this.player(m, 1);
      this.player(m, 0);
      double x = m.showX();
      double y = m.showY();
      double z = m.showZ();
      this.shadow(x, 0.018, z, 0.09, 0.09, 0.5);
      if (m.phase != Tennis.Phase.SERVE) {
         double v = Math.sqrt(m.vx * m.vx + m.vy * m.vy + m.vz * m.vz);
         this.sheer(4);
         for (int i = 1; i < 6 && v > 6.0; i++) {
            double t = i * 0.012;
            this.dot("#F4FF9A", 1.0, x - m.vx * t, Math.max(0.05, y - m.vy * t), z - m.vz * t, 0.075 - i * 0.009);
         }

         this.sheer(0);
      }

      this.dot("#E9FF4A", 1.0, x, y + 0.05, z, 0.085);
      this.clouds(46.0, this.now);
   }

   private void player(Tennis m, int who) {
      Tennis.Man p = m.men[who];
      double s = who == 0 ? 1.0 : -1.0;
      double vx = p.vx * s;
      double vz = p.vz * s;
      double v = Math.min(1.0, Math.hypot(vx, vz) / 5.5);
      double turn = v < 0.1 ? 0.0 : Math.max(-0.95, Math.min(0.95, vx * 0.22));
      // On the balls of the feet, and a hop as the other one hits.
      double other = m.men[1 - who].swing;
      double split = m.phase == Tennis.Phase.RALLY && other < 0.36 ? Math.sin(Math.PI * other / 0.36) : 0.0;
      double knee = 0.75 + 0.12 * Math.sin(this.now * 6.0 + who) - 0.45 * split;
      double sway = Math.sin(this.now * 3.0 + who);
      double how = 0.5 + 0.5 * v;
      Pose step = Poses.stride(p.stride, how);
      double go = smooth(v * 3.0);
      Pose q = new Pose().set(Pose.HIPS, 12.0 * Math.cos(knee / 2.0) + 1.1 * split).set(Pose.TURN, turn + (who == 0 ? 0.0 : Math.PI)).set(Pose.LEAN, 0.26).set(Pose.TWIST, 0.06 * sway).set(Pose.HEAD, -0.2).set(Pose.LOOK, -turn * 0.8 - 0.05 * sway)
         .set(Pose.LEG_R, -knee / 2.0).set(Pose.LEG_L, -knee / 2.0).set(Pose.KNEE_R, knee).set(Pose.KNEE_L, knee)
         .set(Pose.ARM_R, -0.75 + 0.03 * sway).set(Pose.ELBOW_R, -0.75).set(Pose.OUT_R, 0.18).set(Pose.ARM_L, -0.75 - 0.04 * sway).set(Pose.ELBOW_L, -0.85).set(Pose.OUT_L, 0.05);
      double face = q.v[Pose.TURN];
      Poses.add(step, Pose.TURN, face).set(Pose.ELBOW_R, -0.75);
      step.v[Pose.LOOK] -= (float)(turn * 0.8);
      step.v[Pose.ARM_R] = step.v[Pose.ARM_R] * 0.55F - 0.4F;
      q = q.towards(step, go);
      // Back with the racket while the ball is on its way.
      double toward = (p.z - m.z) * Math.signum(m.vz);
      double soon = m.phase == Tennis.Phase.RALLY && Math.abs(m.vz) > 1.0 && Math.signum(m.vz) == -s && toward > -0.5 ? toward / Math.abs(m.vz) : 9.0;
      double back = p.swing > 0.5 ? smooth((0.62 - soon) / 0.42) : 0.0;
      boolean left = (m.x + m.vx * Math.max(0.0, Math.min(soon, 1.0)) - p.x) * s < -0.1;
      if (back > 0.0) {
         Pose wait = new Pose();
         System.arraycopy(q.v, 0, wait.v, 0, q.v.length);
         wait.set(Pose.TWIST, (left ? -1.0 : 1.0) * 0.95).set(Pose.LOOK, (left ? 1.0 : -1.0) * 0.7).set(Pose.ARM_R, left ? -1.15 : -0.7).set(Pose.OUT_R, left ? -0.75 : 1.1).set(Pose.ELBOW_R, left ? -0.7 : -0.25).set(Pose.ARM_L, left ? -1.1 : -1.3).set(Pose.ELBOW_L, left ? -1.0 : -0.3);
         q = q.towards(wait, back);
      }

      if (p.dash > 0.0) {
         q.set(Pose.LEAN, 0.7).set(Pose.HEAD, -0.55).set(Pose.HIPS, 8.6).set(Pose.LEG_L, -1.1).set(Pose.LEG_R, 0.9);
      }

      double t = p.swing;
      boolean serve = m.server() == who && (m.phase == Tennis.Phase.TOSS || m.rally == 1 && t < 0.5);
      if (serve) {
         double up = m.phase == Tennis.Phase.TOSS ? smooth(m.t / 0.45) : 1.0;
         double hit = m.phase == Tennis.Phase.TOSS ? 0.0 : smooth(t / 0.18);
         q.set(Pose.ARM_L, lerp(-0.75, -2.7, up * (1.0 - hit))).set(Pose.ELBOW_L, -0.15).set(Pose.ARM_R, lerp(lerp(-0.75, -2.2, up), -2.9 + 2.2 * smooth((t - 0.12) / 0.25), hit)).set(Pose.ELBOW_R, lerp(-0.75, lerp(-2.0, -0.1, hit), up)).set(Pose.LEAN, lerp(-0.2 * up, 0.35, hit))
            .set(Pose.HEAD, lerp(-0.4 * up, 0.0, hit)).set(Pose.TWIST, lerp(0.5 * up, -0.3, hit));
      } else if (t < 0.55) {
         // Back, through the ball, and over the shoulder.
         double ready = smooth(t / 0.05);
         double hit = smooth((t - 0.03) / 0.14);
         double rest = smooth((t - 0.32) / 0.22);
         double side = p.backhand ? -1.0 : 1.0;
         boolean high = m.y > 1.8 && t < 0.2;
         Pose swing = new Pose();
         System.arraycopy(q.v, 0, swing.v, 0, q.v.length);
         swing.set(Pose.TWIST, side * lerp(0.95 * ready, -0.95, smooth((t - 0.015) / 0.13))).set(Pose.LEAN, 0.25 + 0.1 * hit).set(Pose.LOOK, -side * lerp(0.7, -0.6, smooth((t - 0.09) / 0.16)));
         if (p.backhand) {
            swing.set(Pose.ARM_R, -1.15).set(Pose.OUT_R, lerp(-0.75, 0.95, hit)).set(Pose.ELBOW_R, lerp(-0.7, -0.1, hit));
         } else {
            swing.set(Pose.ARM_R, high ? -2.6 : lerp(-0.7, -1.5, hit)).set(Pose.OUT_R, lerp(1.1, -0.35, hit)).set(Pose.ELBOW_R, lerp(-0.25, -0.7, smooth((t - 0.14) / 0.12)));
         }

         q = swing.towards(q, rest);
      }

      if (m.phase == Tennis.Phase.POINT && m.winner >= 0 && m.t > 0.25 && p.jump <= 0.0) {
         Pose e = m.winner == who ? Poses.joy(m.t - 0.35, who + m.rally) : Poses.sad(m.t - 0.35, who + m.rally);
         q = q.towards(Poses.add(e, Pose.TURN, who == 0 ? 0.0 : Math.PI), smooth((m.t - 0.25) / 0.35) * (1.0 - go));
      }

      this.shadow(p.x, 0.018, p.z, 0.45, 0.4, 0.6);
      double hop = p.jump > 0.0 ? 3.2 * p.jump / Tennis.JUMP * (1.0 - p.jump / Tennis.JUMP) : 0.0;
      if (hop > 0.02) {
         q.set(Pose.LEG_L, 0.7).set(Pose.KNEE_L, 0.9).set(Pose.LEG_R, -0.2);
      }

      this.man(this.skin(m, who), p.x, hop, p.z, q);
      this.racket(this.hand(0, 0.0, 0.0, 0.0), this.hand(0, 0.0, -10.0, 3.5), 1.0);
   }

   /** From the hand to the tip of its head. */
   private void racket(double[] a, double[] b, double size) {
      double dx = b[0] - a[0];
      double dy = b[1] - a[1];
      double dz = b[2] - a[2];
      double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
      dx /= d;
      dy /= d;
      dz /= d;
      this.beam("#20242C", 1.0, a[0], a[1], a[2], a[0] + dx * 0.24, a[1] + dy * 0.24, a[2] + dz * 0.24, 0.02, 0.016);
      // The face stands across the way it is held, turned to the camera a little so that it is always seen.
      double cx = a[0] + dx * 0.44;
      double cy = a[1] + dy * 0.44;
      double cz = a[2] + dz * 0.44;
      double vx = this.eyeX - cx;
      double vy = this.eyeY - cy;
      double vz = this.eyeZ - cz;
      double px = dy * vz - dz * vy;
      double py = dz * vx - dx * vz;
      double pz = dx * vy - dy * vx;
      double p = Math.sqrt(px * px + py * py + pz * pz) + 1.0E-9;
      px /= p;
      py /= p;
      pz /= p;
      double r = 0.125 * size;
      double long_ = 0.185 * size;
      double[][] ring = new double[13][];
      for (int i = 0; i <= 12; i++) {
         double t = i * Math.PI / 6.0;
         double u = -Math.cos(t) * long_;
         double w = Math.sin(t) * r;
         ring[i] = new double[]{cx + dx * u + px * w, cy + dy * u + py * w, cz + dz * u + pz * w};
      }

      for (int i = 0; i < 12; i++) {
         this.beam("#F2402E", 1.0, ring[i][0], ring[i][1], ring[i][2], ring[i + 1][0], ring[i + 1][1], ring[i + 1][2], 0.014, 0.014);
      }

      this.sheer(4);
      for (int i = 0; i < 3; i++) {
         double[] e = ring[i];
         double[] f = ring[i + 3];
         double[] g = ring[12 - i];
         double[] h = ring[9 - i];
         if (i == 0) {
            continue;
         }

         this.face("#FFFFFF", 1.0, true, e[0], e[1], e[2], f[0], f[1], f[2], h[0], h[1], h[2], g[0], g[1], g[2], 1.0, 1.0);
      }

      this.sheer(0);
   }

   private void court() {
      this.beat += this.dt;
      this.floor(GRASS + "79B24A", 0.95, -120.0, 120.0, -0.06, -60.0, 120.0, 2.0);
      this.floor("#3E8C62", 1.0, -9.4, 9.4, 0.0, -19.0, 19.0, 1.0);
      this.floor("#3C74C4", 1.0, -Tennis.WIDE - 1.37, Tennis.WIDE + 1.37, 0.004, -Tennis.LONG, Tennis.LONG, 1.0);
      double w = 0.05;
      double wide = Tennis.WIDE + 1.37;
      for (int s = -1; s <= 1; s += 2) {
         this.floor("#FFFFFF", 1.0, s * Tennis.WIDE - w, s * Tennis.WIDE + w, 0.01, -Tennis.LONG, Tennis.LONG, 1.0);
         this.floor("#FFFFFF", 1.0, s * wide - w, s * wide + w, 0.01, -Tennis.LONG, Tennis.LONG, 1.0);
         this.floor("#FFFFFF", 1.0, -wide, wide, 0.01, s * Tennis.LONG - w * 1.6, s * Tennis.LONG + w * 1.6, 1.0);
         this.floor("#FFFFFF", 1.0, -Tennis.WIDE, Tennis.WIDE, 0.01, s * Tennis.SERVICE - w * 1.4, s * Tennis.SERVICE + w * 1.4, 1.0);
         this.floor("#FFFFFF", 1.0, -w, w, 0.01, s * Tennis.LONG - 0.12, s * Tennis.LONG + 0.12, 1.0);
      }

      this.floor("#FFFFFF", 1.0, -w, w, 0.01, -Tennis.SERVICE, Tennis.SERVICE, 1.0);
      this.shadow(0.0, 0.014, -0.12, wide + 0.5, 0.2, 0.75);
      // Far stands first, then what is in front of them.
      for (int s = -1; s <= 1; s += 2) {
         this.stand(s);
      }

      for (int k = 0; k < 4; k++) {
         double y = 0.6 + k * 0.55;
         double z = 20.6 + k * 0.9;
         this.block("#DDE3EA", "#C4CCD6", 1.0, -9.0, 0.0, z, 9.0, y, z + 0.9);
         for (int i = 0; i < 17; i++) {
            this.fan(-8.4 + i * 1.05, y, z + 0.45, i * 31 + k * 17);
         }
      }

      this.block("#1F3F74", -9.4, 0.0, 19.0, 9.4, 1.0, 19.2);
      this.face("#FFFFFF", 1.0, true, -9.4, 0.94, 18.98, 9.4, 0.94, 18.98, 9.4, 0.9, 18.98, -9.4, 0.9, 18.98, 1.0, 1.0);
      for (int s = -1; s <= 1; s += 2) {
         this.block("#1F3F74", s * 9.5 - 0.1, 0.0, -19.0, s * 9.5 + 0.1, 1.0, 19.0);
         for (int i = 0; i < 7; i++) {
            this.tree(s * (19.5 + i * 3 % 4), 0.0, -14.0 + i * 8.5, 1.35, i % 3);
         }
      }

      for (int i = 0; i < 9; i++) {
         this.tree(-22.0 + i * 5.5, 0.0, 30.0 + i * 7 % 5, 1.5, i % 3);
      }

      // The umpire's chair.
      this.beam("#E9EDF2", 1.0, 6.5, 0.0, -0.4, 6.7, 1.9, -0.1, 0.04, 0.04);
      this.beam("#E9EDF2", 1.0, 6.5, 0.0, 0.4, 6.7, 1.9, 0.1, 0.04, 0.04);
      this.block("#E9EDF2", 6.5, 1.8, -0.35, 7.1, 1.95, 0.35);
      this.fan(6.8, 1.95, 0.0, 3);
      // The net.
      for (int s = -1; s <= 1; s += 2) {
         this.block("#2E3440", s * (wide + 0.4) - 0.05, 0.0, -0.05, s * (wide + 0.4) + 0.05, 1.07, 0.05);
      }

      double x = wide + 0.4;
      this.sheer(5);
      this.face("#10151E", 1.0, true, -x, 0.93, 0.0, x, 0.93, 0.0, x, 0.03, 0.0, -x, 0.03, 0.0, 1.0, 1.0);
      this.sheer(0);
      for (int i = 0; i < 28; i++) {
         double a = -x + i * x / 14.0;
         this.face("#C9D2DE", 0.8, true, a, 0.93, -0.005, a + 0.014, 0.93, -0.005, a + 0.014, 0.03, -0.005, a, 0.03, -0.005, 1.0, 1.0);
      }

      for (int i = 0; i < 4; i++) {
         double y = 0.2 + i * 0.19;
         this.face("#C9D2DE", 0.8, true, -x, y + 0.014, -0.005, x, y + 0.014, -0.005, x, y, -0.005, -x, y, -0.005, 1.0, 1.0);
      }

      this.face("#FFFFFF", 1.0, true, -x, 0.99, -0.01, x, 0.99, -0.01, x, 0.91, -0.01, -x, 0.91, -0.01, 1.0, 1.0);
      this.face("#FFFFFF", 1.0, true, -0.03, 0.95, -0.012, 0.03, 0.95, -0.012, 0.03, 0.0, -0.012, -0.03, 0.0, -0.012, 1.0, 1.0);
   }

   private void stand(int s) {
      for (int k = 0; k < 3; k++) {
         double y = 0.6 + k * 0.55;
         double x0 = s * (10.6 + k * 0.9);
         double x1 = s * (11.5 + k * 0.9);
         this.block("#DDE3EA", "#C4CCD6", 1.0, Math.min(x0, x1), 0.0, -12.0, Math.max(x0, x1), y, 14.0);
         for (int i = 0; i < 18; i++) {
            this.fan((x0 + x1) / 2.0, y, -11.0 + i * 1.4, i * 29 + k * 13 + s);
         }
      }
   }

   private void fan(double x, double y, double z, int which) {
      int n = Math.floorMod(which * 7919, 97);
      if (n % 9 == 0 || this.hidden(x, y + 0.5, z, 0.6)) {
         return;
      }

      double jump = this.cheer > 0.0 ? Math.abs(Math.sin(this.beat * 9.0 + n)) * 0.22 : Math.max(0.0, Math.sin(this.beat * 1.3 + n)) * 0.03;
      y += jump;
      // Stretched on the way up, low when they land.
      double tall = 0.5 + (jump > 0.03 ? (jump / 0.22 - 0.35) * 0.14 : 0.0);
      this.block(CROWD[n % CROWD.length], x - 0.2, y, z - 0.14, x + 0.2, y + tall, z + 0.14);
      this.block(FACES[n % FACES.length], n % 2 == 0 ? "#3A2A1E" : "#8A5A2B", 1.05, x - 0.14, y + tall, z - 0.14, x + 0.14, y + tall + 0.28, z + 0.14);
   }
}
