package dev.ossphone.kart;

/** Paints the kart races. */
public final class Paddock extends Workshop {
   private static final String[][] SPARK = {{"#FFFFFF", "#D8D8D8"}, {"#5FD0FF", "#B8ECFF"}, {"#FF9A2E", "#FFD98A"}, {"#D65CFF", "#F2BCFF"}};
   private static final String[] CROWD = {"#E4574C", "#F2B33D", "#4C8DE4", "#F4F2EC", "#5DBB63", "#8E5BD0", "#E77FB3", "#39404E"};
   private static final String[] FACES = {"#E8B98F", "#C98E62", "#8A5A3B", "#F0CBA8"};
   private static final String[] COATS = {"#FF5A4E", "#35B56A", "#FFD23F", "#3E8BFF", "#B06CFF", "#FF8A3D"};
   private final boolean wide;
   private double now;
   private double camYaw;
   private double camFar = 6.0;
   private double camY;
   private double camLook;
   private double lensNow = 290.0;
   private boolean cut = true;
   private double puff;

   public Paddock(int w, int h, double fine) {
      super(w, h, fine);
      this.wide = w > h;
      this.lens = this.wide ? 0.95 : 1.0;
      // Steep hills right behind the barriers: they need smaller squares than a lawn does.
      this.keen = 13.0;
   }

   @Override
   protected int plain(String name) {
      return name.contains("water") ? 0x3F76E4 : name.contains("sand") ? 0xE0D3A0 : name.contains("log") ? 0x6B5232 : 0x888888;
   }

   public void cut() {
      this.cut = true;
   }

   // ------------------------------------------------------------ the karts

   private void kart(Track t, Kart k, double dt) {
      double h = k.facing();
      Road road = k.cut ? t.cut : t.road;
      int i = k.cut ? t.cut.near(t.cut.n / 2, t.cut.n / 2 + 1, k.x, k.z, false) : k.at;
      double climb = (road.h[road.i(i + 1)] - road.h[road.i(i - 1)]) / (2.0 * road.step);
      double turn = h - road.way[i];
      double pitch = Math.atan(climb * Math.cos(turn) - road.bank[i] * Math.sin(turn));
      double roll = Math.atan(road.bank[i] * Math.cos(turn) + climb * Math.sin(turn));
      if (road.kind[i] == Road.GAP) {
         pitch = -0.12;
         roll = 0.0;
      } else {
         // Lies on the road, however that leans.
         double y = k.ground + 0.04;
         this.stand(k.x, y, k.z, h, pitch, roll);
         double low = Math.min(1.0, (k.y - k.ground) * 0.12);
         this.face(null, 0.6 + low * 0.3, true, this.at(-0.78, 0.0, 1.12), this.at(0.78, 0.0, 1.12), this.at(0.78, 0.0, -1.02), this.at(-0.78, 0.0, -1.02));
      }

      this.kart(k.model, COATS[k.who], k.who == 0 ? 0 : k.remote && k.who == 1 ? 2 : k.who + 2, k.x, k.y, k.z, h, pitch, roll + (k.drift != 0 ? -k.drift * 0.05 : k.wheel * 0.03 * Math.min(1.0, k.speed / 15.0)), k.drift != 0 ? k.wheel * 0.5 - k.drift * 0.5 : k.wheel, k.spin, k.shake, k.boost > 0.0);
      if (dt <= 0.0 || Math.hypot(k.x - this.eyeX, k.z - this.eyeZ) > 45.0) {
         return;
      }

      if (!k.air && (k.drift != 0 || k.rough && k.speed > 4.0) && this.random.nextDouble() < dt * 60.0) {
         for (int s = -1; s <= 1; s += 2) {
            double[] p = this.at(s * 0.62, 0.08, -0.8);
            if (k.rough) {
               this.burst(t.place == Track.Place.BAY ? "#7DB850" : t.place == Track.Place.CANYON ? "#E0A468" : "#FFFFFF", 1, p[0], p[1], p[2], 1.4, 2.2, 0.1, 0.5, 7.0);
            } else {
               String[] c = SPARK[k.sparks()];
               this.burst(c[this.random.nextInt(2)], k.sparks() == 0 ? 1 : 2, p[0], p[1], p[2], k.sparks() == 0 ? 0.8 : 2.4, k.sparks() == 0 ? 0.7 : 2.6, k.sparks() == 0 ? 0.13 : 0.07 + 0.012 * k.sparks(), k.sparks() == 0 ? 0.45 : 0.3, k.sparks() == 0 ? -0.6 : 8.0);
            }
         }
      }
   }

   /** Something that happened to a kart, as splinters. */
   public void happened(Kart k, int what, Track t) {
      double y = k.y + 0.4;
      if (what >= 1 && what <= 3 || what == 6 || what == 7 || what == 16) {
         String[] c = SPARK[what > 3 ? 2 : what];
         this.burst(c[0], 10, k.x - Math.sin(k.way), y, k.z - Math.cos(k.way), 3.0, 2.5, 0.11, 0.45, 5.0);
         this.burst(c[1], 6, k.x - Math.sin(k.way), y, k.z - Math.cos(k.way), 2.0, 2.0, 0.09, 0.4, 5.0);
      } else if (what == 4 || what == 5) {
         this.burst("#FFE9A8", what == 4 ? 14 : 7, k.x + Math.cos(k.way) * Math.signum(k.right) * 0.7, y, k.z - Math.sin(k.way) * Math.signum(k.right) * 0.7, 3.5, 3.0, 0.07, 0.4, 10.0);
      }
   }

   // ------------------------------------------------------------ the place

   private void world(Track t) {
      switch (t.place) {
         case BAY -> this.sky(0x4BA3F5, 0xBFE6FA, 130.0, 420.0);
         case CANYON -> this.sky(0x4E9BE0, 0xF6D9B4, 90.0, 330.0);
         case RIDGE -> this.sky(0x7FB4EA, 0xE6F0FB, 80.0, 300.0);
      }

      this.land(t.land(), t.place == Track.Place.BAY ? 420.0 : 330.0, 1.0, this.now);
      this.decks(t);
      this.barriers(t);
      this.around(t);
      this.start(t);
      this.signs(t);
      for (double[] p : t.trees) {
         this.tree(t, p);
      }

      this.clouds(68.0, this.now);
   }

   private void barriers(Track t) {
      String[] c = t.place == Track.Place.BAY ? new String[]{"#F7F5EF", "#FF5A4E"} : t.place == Track.Place.CANYON ? new String[]{"#F4E3C4", "#D9542F"} : new String[]{"#F7F9FF", "#4C7DE8"};
      this.barriers(t.road, t.open, Track.VERGE, c, 0.62);
      this.barriers(t.cut, t.cutOpen, Track.CUT_VERGE, new String[]{"#8A5A36", "#A87145"}, 0.5);
   }

   private void barriers(Road r, boolean[][] open, double verge, String[] c, double high) {
      int last = r.round ? r.n : r.n - 1;
      for (int side = 0; side < 2; side++) {
         double to = side * 2.0 - 1.0;
         for (int i = 0; i < last; i += 3) {
            int e = Math.min(last, i + 3);
            if (open[side][i] || open[side][r.i(e)] || Math.hypot(r.x[i] - this.eyeX, r.z[i] - this.eyeZ) > 170.0 || this.hidden(r.x[i], r.h[i], r.z[i], 9.0)) {
               continue;
            }

            double[] a = r.on(i, to * (r.half[i] + verge));
            double[] b = r.on(e, to * (r.half[r.i(e)] + verge));
            String s = c[i / 3 % 2];
            double shade = 0.86 + 0.12 * Math.sin(r.way[i]) * to;
            this.face(s, shade, true, a[0], a[1] + high, a[2], b[0], b[1] + high, b[2], b[0], b[1] - 0.15, b[2], a[0], a[1] - 0.15, a[2], 1.0, 1.0);
            double rx = Math.cos(r.way[i]) * to * 0.22;
            double rz = -Math.sin(r.way[i]) * to * 0.22;
            this.face(s, 1.04, true, a[0], a[1] + high, a[2], b[0], b[1] + high, b[2], b[0] + rx, b[1] + high, b[2] + rz, a[0] + rx, a[1] + high, a[2] + rz, 1.0, 1.0);
         }
      }
   }

   /** What stands on posts, and the roof of ice. */
   private void decks(Track t) {
      Road r = t.road;
      for (int i = 0; i < t.n; i++) {
         int kind = r.kind[i];
         boolean edge = false;
         for (int k = -5; k <= 7 && kind == Road.OPEN && t.place == Track.Place.CANYON; k++) {
            edge |= r.kind[r.i(i + k)] == Road.GAP;
         }

         if ((kind == Road.BRIDGE || edge) && Math.hypot(r.x[i] - this.eyeX, r.z[i] - this.eyeZ) < 190.0) {
            // Planks, over the edges of a gap too.
            int e = r.kind[r.i(i + 1)] == Road.GAP ? i : r.i(i + 1);
            double w = r.half[i] + Track.VERGE;
            double[] a = r.on(i, -w);
            double[] b = r.on(i, w);
            double[] c = r.on(e, w);
            double[] d = r.on(e, -w);
            if (edge) {
               for (double[] q : new double[][]{a, b, c, d}) {
                  q[1] += 0.05;
               }
            }

            this.quad(edge && r.kind[r.i(i + 6)] == Road.GAP && i / 2 % 2 == 0 ? "#FFD23F" : i % 2 == 0 ? "#B98A58" : "#A97A4B", 1.0, d, c, b, a);
            for (double[] q : new double[][]{a, b, c, d}) {
               q[1] -= 0.5;
            }

            this.quad("#6E4B2C", 0.7, d, c, b, a);
            double[] a1 = {a[0], a[1] + 0.5, a[2]};
            double[] b1 = {b[0], b[1] + 0.5, b[2]};
            double[] c1 = {c[0], c[1] + 0.5, c[2]};
            double[] d1 = {d[0], d[1] + 0.5, d[2]};
            this.quad("#8A6038", 0.9, a1, d1, d, a);
            this.quad("#8A6038", 0.9, b1, c1, c, b);
            // The middle and the edges, painted.
            double[] m0 = r.on(i, r.half[i] - 0.3);
            double[] m1 = r.on(i, r.half[i] - 0.1);
            double[] m2 = r.on(e, r.half[e] - 0.1);
            double[] m3 = r.on(e, r.half[e] - 0.3);
            double[] l0 = r.on(i, 0.1 - r.half[i]);
            double[] l1 = r.on(i, 0.3 - r.half[i]);
            double[] l2 = r.on(e, 0.3 - r.half[e]);
            double[] l3 = r.on(e, 0.1 - r.half[e]);
            for (double[] q : new double[][]{m0, m1, m2, m3, l0, l1, l2, l3}) {
               q[1] += edge ? 0.08 : 0.03;
            }

            this.quad("#F4F0E4", 1.0, m3, m2, m1, m0);
            this.quad("#F4F0E4", 1.0, l3, l2, l1, l0);
            if (i % 9 == 0 && !edge) {
               for (double[] q : new double[][]{a, b}) {
                  double y = t.height(q[0], q[2]);
                  if (t.road.off(t.road.near(0, t.n / 2, q[0], q[2], true), t.road.where(t.road.near(0, t.n / 2, q[0], q[2], true), q[0], q[2])) > Track.VERGE - 0.3) {
                     this.beam("#7B5432", 1.0, q[0], y - 0.6, q[2], q[0], q[1] + 0.1, q[2], 0.28, 0.28);
                  }

                  this.beam("#7B5432", 1.0, q[0], q[1], q[2], q[0], q[1] + 3.4, q[2], 0.14, 0.12);
               }
            }
         } else if (kind == Road.CAVE && i % 3 == 0 && r.kind[r.i(i + 3)] == Road.CAVE && Math.hypot(r.x[i] - this.eyeX, r.z[i] - this.eyeZ) < 150.0) {
            boolean first = r.kind[r.i(i - 3)] != Road.CAVE || r.kind[r.i(i + 6)] != Road.CAVE;
            double[] p = null;
            double[] q = null;
            int parts = 8;
            for (int k = 0; k <= parts; k++) {
               double g = Math.PI * k / parts;
               double jag = first ? 0.0 : 0.35 * Math.sin(i * 1.7 + k * 2.3);
               double jag2 = 0.35 * Math.sin((i + 3) * 1.7 + k * 2.3);
               double[] a = r.on(i, Math.cos(g) * (r.half[i] + Track.VERGE + 0.5 + jag));
               double[] b = r.on(i + 3, Math.cos(g) * (r.half[r.i(i + 3)] + Track.VERGE + 0.5 + jag2));
               a[1] += Math.sin(g) * (6.4 + jag) - 0.3;
               b[1] += Math.sin(g) * (6.4 + jag2) - 0.3;
               if (p != null) {
                  int n = (i / 3 * 5 + k * 3) % 4;
                  this.quad(first ? "#F4FAFF" : n == 0 ? "#8FC6F2" : n == 1 ? "#A9D6F7" : n == 2 ? "#79B4E6" : "#9CCDF3", 0.82 + 0.16 * Math.sin(g), p, q, b, a);
               }

               p = a;
               q = b;
            }
         }
      }
   }

   /** Flags along the road, balloons, and what belongs to the place. */
   private void around(Track t) {
      Road r = t.road;
      for (int i = 14; i < t.n - 6; i += 24) {
         int side = i / 24 % 2;
         if (t.open[side][i] || !r.ground(i) || r.kind[i] == Road.CAVE || Math.hypot(r.x[i] - this.eyeX, r.z[i] - this.eyeZ) > 140.0) {
            continue;
         }

         double[] p = r.on(i, (side * 2.0 - 1.0) * (r.half[i] + Track.VERGE + 0.5));
         if (this.hidden(p[0], p[1] + 2.5, p[2], 3.0)) {
            continue;
         }

         this.beam("#F4F2EC", 1.0, p[0], p[1] - 0.5, p[2], p[0], p[1] + 4.6, p[2], 0.07, 0.05);
         double[] a = {p[0], p[1] + 4.5, p[2]};
         double[] b = {p[0], p[1] + 2.4, p[2]};
         String c = COATS[i / 24 % 6];
         for (int k = 1; k <= 3; k++) {
            double w = Math.sin(this.now * 5.0 + i - k * 1.2) * 0.14 * k;
            double[] d = {p[0] + k * 0.42, p[1] + 4.5 - k * 0.12, p[2] + w};
            double[] e = {p[0] + k * 0.42, p[1] + 2.4 + k * 0.12, p[2] + w};
            this.quad(c, 0.95 + w * 0.3, a, d, e, b);
            a = d;
            b = e;
         }
      }

      for (int i = 0; i < 5; i++) {
         double a = i * 1.3 + this.now * 0.006;
         double x = Math.cos(a) * (60.0 + i * 14.0);
         double z = Math.sin(a) * (75.0 + i * 9.0);
         double y = 44.0 + i * 5.0 + Math.sin(this.now * 0.3 + i) * 1.5;
         if (!this.hidden(x, y, z, 7.0)) {
            this.ball(new String[]{COATS[i], "#F7F5EF", COATS[i], COATS[i], "#F7F5EF", COATS[i]}, x, y, z, 5.5, 12, 0.0, 1.0, 0.0, this.now * 0.05);
            this.block("#9A6B40", x - 0.9, y - 8.4, z - 0.9, x + 0.9, y - 7.0, z + 0.9);
            for (int k = 0; k < 4; k++) {
               double sx = k % 2 == 0 ? -0.8 : 0.8;
               double sz = k < 2 ? -0.8 : 0.8;
               this.beam("#6B4A2C", 1.0, x + sx, y - 7.0, z + sz, x + sx * 3.0, y - 4.2, z + sz * 3.0, 0.05, 0.05);
            }
         }
      }

      for (double[] d : t.decor) {
         double y = t.height(d[0], d[1]);
         double s = d[2];
         if (this.hidden(d[0], y + 5.0, d[1], 12.0)) {
            continue;
         }

         if (t.place == Track.Place.CANYON) {
            String[] c = {"#A94E2D", "#CB6B3E", "#B65732", "#DE8850", "#C2623A", "#E29A63"};
            double v = 4.0 * s;
            this.lathe(c, new double[]{-3.0, 3.0 * s, 5.0 * s, 9.0 * s, 11.0 * s, 15.0 * s, 15.6 * s}, new double[]{v * 1.25, v, v * 1.06, v * 0.84, v * 0.94, v * 0.8, 0.1}, 9, d[0], y, d[1], 0.0, 1.0, 0.0, d[3], 1.0);
         } else {
            // A cabin in the snow, or a hut at the sea.
            boolean snow = t.place == Track.Place.RIDGE;
            this.stand(d[0], y - 0.3, d[1], d[3], 0.0, 0.0);
            double w = 2.5 * s;
            this.part(snow ? "#7A4F30" : "#F3E3C2", -w, -1.5, -w * 0.8, w, 2.7, w * 0.8);
            this.part(snow ? "#5A3820" : "#2FA7B8", -0.55, 0.0, w * 0.8, 0.55, 2.0, w * 0.8 + 0.06);
            this.part(snow ? "#FFD98A" : "#8FD8EA", 1.0, 1.0, w * 0.8, 1.9, 1.8, w * 0.8 + 0.06);
            this.part(snow ? "#FFD98A" : "#8FD8EA", -1.9, 1.0, w * 0.8, -1.0, 1.8, w * 0.8 + 0.06);
            String roof = snow ? "#F6FAFF" : "#E8704A";
            double e = w * 0.8 + 0.5;
            this.quad(roof, 1.02, this.at(0.0, 4.5, e), this.at(0.0, 4.5, -e), this.at(-w - 0.5, 2.4, -e), this.at(-w - 0.5, 2.4, e));
            this.quad(roof, 0.86, this.at(0.0, 4.5, -e), this.at(0.0, 4.5, e), this.at(w + 0.5, 2.4, e), this.at(w + 0.5, 2.4, -e));
            this.quad(snow ? "#6B4428" : "#EAD6AE", 0.92, this.at(0.0, 4.4, w * 0.8), this.at(w, 2.6, w * 0.8), this.at(0.0, 2.6, w * 0.8), this.at(-w, 2.6, w * 0.8));
            this.quad(snow ? "#6B4428" : "#EAD6AE", 0.8, this.at(0.0, 4.4, -w * 0.8), this.at(w, 2.6, -w * 0.8), this.at(0.0, 2.6, -w * 0.8), this.at(-w, 2.6, -w * 0.8));
         }
      }

      if (t.place == Track.Place.BAY) {
         for (int i = 0; i < 7; i++) {
            double a = i * 0.9 + 0.4;
            double x = Math.cos(a) * 168.0;
            double z = Math.sin(a) * 158.0;
            this.stand(x, Math.sin(this.now + i) * 0.15, z, a + this.now * 0.01, 0.0, Math.sin(this.now * 0.8 + i) * 0.06);
            this.part("#F7F5EF", -1.3, -0.4, -3.4, 1.3, 1.1, 3.6, 0.2, 0.0);
            double[] top = this.at(0.0, 9.0, 0.3);
            this.beam("#8A6038", 1.0, this.at(0.0, 1.0, 0.3)[0], 1.0, this.at(0.0, 1.0, 0.3)[2], top[0], top[1], top[2], 0.1, 0.06);
            this.quad(COATS[i % 6], 1.0, this.at(0.0, 8.8, 0.1), this.at(0.0, 8.8, 0.1), this.at(0.4, 1.9, -3.4), this.at(0.0, 1.9, 0.1));
            this.quad("#FFFFFF", 1.0, this.at(0.0, 8.0, 0.5), this.at(0.0, 8.0, 0.5), this.at(0.2, 1.7, 3.2), this.at(0.0, 1.7, 0.5));
         }
      }
   }

   /** Arrows behind the barrier outside of every tight bend. */
   private void signs(Track t) {
      for (int i = 0; i < t.n; i += 7) {
         double b = t.road.bend[i];
         if (Math.abs(b) < 0.04 || t.open[b > 0.0 ? 0 : 1][i] || t.road.kind[i] != Road.OPEN) {
            continue;
         }

         double side = -Math.signum(b);
         double[] p = t.road.on(i, side * (t.road.half[i] + Track.VERGE + 0.7));
         double y = p[1];
         double far = Math.hypot(p[0] - this.eyeX, p[2] - this.eyeZ);
         // Not right before the camera, where one would cover half the road.
         if (far > 130.0 || far < 5.5 || this.hidden(p[0], y + 1.0, p[2], 2.0)) {
            continue;
         }

         // Looks at who comes: along the road a little, and across it.
         this.stand(p[0], y, p[2], t.road.way[i] + side * 0.55, 0.0, 0.0);
         this.part("#23252D", -0.95, 0.6, 0.0, 0.95, 1.85, 0.08);
         double d = -side;
         for (int k = 0; k < 2; k++) {
            double x = (k * 0.8 - 0.62) * d;
            this.quad("#FFD23F", 1.1, this.at(x, 1.72, -0.03), this.at(x + 0.34 * d, 1.72, -0.03), this.at(x + 0.72 * d, 1.22, -0.03), this.at(x + 0.38 * d, 1.22, -0.03));
            this.quad("#FFD23F", 1.1, this.at(x + 0.38 * d, 1.22, -0.03), this.at(x + 0.72 * d, 1.22, -0.03), this.at(x + 0.34 * d, 0.72, -0.03), this.at(x, 0.72, -0.03));
         }
      }
   }

   /** The gate over the line with its lights, and people who watch. */
   private void start(Track t) {
      double y = t.road.h[0];
      if (Math.hypot(t.road.x[0] - this.eyeX, t.road.z[0] - this.eyeZ) > 230.0) {
         return;
      }

      double w = t.road.half[0] + 1.6;
      this.stand(t.road.x[0], y, t.road.z[0], t.road.way[0], 0.0, 0.0);
      this.part("#F4F2EC", -w - 0.3, -1.0, -0.3, -w + 0.3, 6.2, 0.3);
      this.part("#F4F2EC", w - 0.3, -1.0, -0.3, w + 0.3, 6.2, 0.3);
      this.part(hex(t.place.color), -w - 0.5, 5.0, -0.35, w + 0.5, 6.7, 0.35);
      int m = 18;
      for (int i = 0; i < m; i++) {
         for (int k = 0; k < 2; k++) {
            double x0 = -w - 0.5 + (2.0 * w + 1.0) * i / m;
            double x1 = -w - 0.5 + (2.0 * w + 1.0) * (i + 1) / m;
            String c = (i + k) % 2 == 0 ? "#FAF8F2" : "#23252D";
            this.quad(c, 1.0, this.at(x0, 5.5 - k * 0.25, -0.37), this.at(x1, 5.5 - k * 0.25, -0.37), this.at(x1, 5.25 - k * 0.25, -0.37), this.at(x0, 5.25 - k * 0.25, -0.37));
            this.quad(c, 1.0, this.at(x0, 6.7 - k * 0.25, -0.37), this.at(x1, 6.7 - k * 0.25, -0.37), this.at(x1, 6.45 - k * 0.25, -0.37), this.at(x0, 6.45 - k * 0.25, -0.37));
         }
      }

      // The stand, to the left.
      double[] s = t.road.on(0, -t.road.half[0] - Track.VERGE - 1.6);
      this.stand(s[0], y - 0.2, s[2], t.road.way[0], 0.0, 0.0);
      for (int row = 0; row < 4; row++) {
         double x = -row * 1.25;
         this.part(row % 2 == 0 ? "#D9DCE6" : "#C3C8D6", x - 1.25, -3.0, -10.0, x, 0.9 + row * 0.75, 10.0);
         for (int i = 0; i < 13; i++) {
            int r = (i * 7 + row * 5 + i * row) % 32;
            if (r % 9 == 4) {
               continue;
            }

            double z = -9.2 + i * 1.53;
            double b = 0.9 + row * 0.75 + Math.max(0.0, Math.sin(this.now * 7.0 + r)) * 0.16;
            this.part(CROWD[r % 8], x - 0.85, b, z - 0.25, x - 0.45, b + 0.72, z + 0.25);
            this.part(FACES[r % 4], x - 0.82, b + 0.72, z - 0.18, x - 0.46, b + 1.08, z + 0.18);
         }
      }
   }

   private void tree(Track t, double[] p) {
      double s = p[2];
      double y = t.height(p[0], p[1]);
      if (this.hidden(p[0], y + 3.0 * s, p[1], 4.0 * s)) {
         return;
      }

      double far = Math.hypot(p[0] - this.eyeX, p[1] - this.eyeZ);
      if (far < 2.5 || far > 210.0) {
         return;
      }

      int sides = far < 40.0 ? 9 : far < 90.0 ? 6 : 4;
      if (far < 60.0) {
         this.shadow(p[0], y + 0.05, p[1], 1.5 * s, 1.5 * s, 0.72);
      }

      switch (t.place) {
         case BAY -> {
            if (p[3] > 0.0) {
               // A palm.
               double a = p[0] * 1.7;
               double tx = p[0] + Math.cos(a) * 0.9;
               double tz = p[1] + Math.sin(a) * 0.9;
               this.beam("#A88560", 1.0, p[0], y - 0.4, p[1], tx, y + 5.2 * s, tz, 0.2 * s, 0.13 * s);
               for (int i = 0; i < 7; i++) {
                  double u = Math.cos(a + i * 0.9);
                  double v = Math.sin(a + i * 0.9);
                  double[] m = {tx + u * 1.4 * s, y + 5.7 * s, tz + v * 1.4 * s};
                  double[] e = {tx + u * 2.7 * s, y + 4.5 * s, tz + v * 2.7 * s};
                  double k = 0.45 * s;
                  String c = i % 2 == 0 ? "#4FAE46" : "#3F9A3E";
                  this.face(c, 1.0, true, tx - v * 0.12, y + 5.2 * s, tz + u * 0.12, m[0] - v * k, m[1], m[2] + u * k, m[0] + v * k, m[1], m[2] - u * k, tx + v * 0.12, y + 5.2 * s, tz - u * 0.12, 1.0, 1.0);
                  this.face(c, 0.86, true, m[0] - v * k, m[1], m[2] + u * k, e[0], e[1], e[2], e[0], e[1], e[2], m[0] + v * k, m[1], m[2] - u * k, 1.0, 1.0);
               }
            } else {
               this.beam("block/oak_log", 1.0, p[0], y - 0.4, p[1], p[0], y + 2.8 * s, p[1], 0.24 * s, 0.17 * s);
               this.ball(new String[]{"#3E8F3A", "#4BA545", "#57B34E", "#66C25A", "#74CE66", "#7FD870"}, p[0], y + 4.0 * s, p[1], 1.9 * s, sides, 0.0, 1.0, 0.0, 0.0);
            }
         }
         case CANYON -> {
            if (p[3] > 0.0) {
               // A cactus.
               String[] c = {"#4E8F45", "#5BA04F"};
               this.lathe(c, new double[]{-0.3, 2.6 * s, 2.9 * s}, new double[]{0.32 * s, 0.32 * s, 0.05}, sides, p[0], y, p[1], 0.0, 1.0, 0.0, 0.0, 1.0);
               this.beam("#549A4A", 1.0, p[0], y + 1.2 * s, p[1], p[0] + 0.85 * s, y + 1.35 * s, p[1], 0.18 * s, 0.18 * s);
               this.beam("#549A4A", 1.0, p[0] + 0.85 * s, y + 1.2 * s, p[1], p[0] + 0.85 * s, y + 2.1 * s, p[1], 0.18 * s, 0.16 * s);
            } else {
               this.ball(new String[]{"#8E4327", "#A85432", "#BF6A40", "#CC7A4C", "#D98B5A", "#E09A68"}, p[0], y + 0.4 * s, p[1], 1.25 * s, 6, 0.12, 0.98, 0.1, p[0]);
            }
         }
         case RIDGE -> {
            this.beam("block/spruce_log", 1.0, p[0], y - 0.4, p[1], p[0], y + 1.8 * s, p[1], 0.2 * s, 0.16 * s);
            for (int i = 0; i < 3; i++) {
               double r = (1.9 - i * 0.5) * s;
               this.lathe(new String[]{"#2F6B52", i == 2 ? "#FAFCFF" : "#3B7F62", "#F4F8FF"}, new double[]{0.0, 0.15 * s, 1.15 * s, 2.2 * s}, new double[]{r * 0.85, r, r * 0.5, 0.03}, sides, p[0], y + (1.3 + i * 1.45) * s, p[1], 0.0, 1.0, 0.0, i, 1.0);
            }
         }
      }
   }

   // ------------------------------------------------------------ pictures

   /** The kart that is chosen, on the grid of its track. */
   public void garage(Track t, Kart.Model model, double now, double dt) {
      this.now = this.motor = now;
      double[] p = t.road.on(-3, 0.6);
      double y = p[1];
      double a = t.road.way[0] + Math.PI + 0.55 + Math.sin(now * 0.25) * 0.35;
      double far = this.wide ? 5.4 : 5.2;
      // Room for the menu: below, or beside on the right.
      double side = this.wide ? 1.5 : 0.0;
      double fx = -Math.sin(a);
      double fz = -Math.cos(a);
      this.lookAt(p[0] + Math.sin(a) * far, y + 1.75, p[2] + Math.cos(a) * far, p[0] + fz * side, y + (this.wide ? 0.55 : -0.1), p[2] - fx * side, this.wide ? 330.0 : 330.0);
      this.world(t);
      this.shadow(p[0], y + 0.05, p[2], 0.95, 0.95, 0.6);
      this.kart(model, hex(model.color), 0, p[0], y, p[2], t.road.way[0] + Math.PI - 0.5 + now * 0.35, 0.0, 0.0, Math.sin(now * 1.1) * 0.7, 0.0, 0.0, false);
      this.sparks(dt);
      this.cut = true;
   }

   public void race(Race r, double now, double dt) {
      this.now = this.motor = now;
      Track t = r.track;
      Kart k = r.me();
      double to = k.way + k.slip * 0.3;
      double far = (this.wide ? 4.3 : 4.9) + (k.boost > 0.0 ? 0.75 : 0.0) + Math.max(0.0, k.speed) * 0.018;
      double high = this.wide ? 1.75 : 2.15;
      if (r.over()) {
         // Around whoever is in.
         to = k.way + Math.PI + Math.sin(now * 0.4) * 0.7;
         far = 6.0;
      } else if (r.time < -2.4) {
         to = k.way + (-2.4 - r.time) * 1.9;
         far += (-2.4 - r.time) * 2.0;
      }

      double c = this.cut ? 1.0 : 1.0 - Math.exp(-dt * (r.over() ? 2.5 : 7.5));
      this.camYaw = Track.turn(this.camYaw + Track.turn(to - this.camYaw) * c);
      this.camFar += (far - this.camFar) * (this.cut ? 1.0 : 1.0 - Math.exp(-dt * 4.0));
      this.lensNow += ((k.boost > 0.0 ? 250.0 : 290.0) - this.lensNow) * (this.cut ? 1.0 : 1.0 - Math.exp(-dt * 5.0));
      boolean snap = this.cut;
      this.cut = false;
      this.camY += (k.y - this.camY) * (snap ? 1.0 : 1.0 - Math.exp(-dt * 9.0));
      double y = this.camY;
      double ex = k.x - Math.sin(this.camYaw) * this.camFar;
      double ez = k.z - Math.cos(this.camYaw) * this.camFar;
      Road road = t.road;
      int back = k.cut ? k.at : road.near(k.at, 14, ex, ez, false);
      int fore = road.i(k.at + 7);
      double least = k.cut || r.over() ? k.ground : road.kind[back] == Road.GAP ? k.y : road.h[back];
      double ey = Math.max(y + high, least + 1.1) + Math.sin(now * 55.0) * k.shake * 0.06;
      double lead = 6.0;
      double lx = k.x + Math.sin(this.camYaw) * lead;
      double lz = k.z + Math.cos(this.camYaw) * lead;
      // Looks up and down the hills with the road.
      double slope = k.cut || k.air || r.over() || road.kind[fore] == Road.GAP ? 0.0 : road.h[fore] - k.ground;
      this.camLook += (slope - this.camLook) * (snap ? 1.0 : 1.0 - Math.exp(-dt * 5.0));
      this.lookAt(ex, ey, ez, lx, r.over() ? y + 0.3 : y + this.camLook + (this.wide ? 0.75 : 1.15), lz, this.lensNow);
      this.world(t);
      for (Kart o : r.karts) {
         // Nobody blocks the view from behind.
         double near = Math.hypot(o.x - this.eyeX, o.z - this.eyeZ);
         if (o == k || near > 2.6 || Math.abs(o.y - this.eyeY) > 4.0) {
            this.sheer(o == k || near > 4.2 ? 0 : (int)Math.min(6, 1 + (4.2 - near) * 3.4));
            this.kart(t, o, dt);
            this.sheer(0);
         }
      }

      if (r.alone && r.ghost != null && r.time > 0.0 && !r.over()) {
         double f = (r.time - r.lapFrom) * 20.0;
         int i = (int)f;
         if (i + 1 < r.ghost.size()) {
            float[] a = r.ghost.get(i);
            float[] b = r.ghost.get(i + 1);
            double x = a[0] + (b[0] - a[0]) * (f - i);
            double z = a[1] + (b[1] - a[1]) * (f - i);
            this.sheer(1);
            this.kart(Kart.Model.ACE, "#EAF4FF", 0, x, a[3] + (b[3] - a[3]) * (f - i), z, a[2] + Track.turn(b[2] - a[2]) * (f - i), 0.0, 0.0, 0.0, f, 0.0, false);
            this.sheer(0);
         }
      }

      this.sparks(dt);
   }
}
