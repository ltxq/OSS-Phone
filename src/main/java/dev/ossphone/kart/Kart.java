package dev.ossphone.kart;

/** One kart: how it drives. Everybody's follows the same rules, the bots' too. */
public final class Kart {
   /** What it is good at. */
   public enum Model {
      FEATHER("Feather", "Quick away, tight in bends", 0xFFD23F, 0.962, 1.28, 1.13, 0.8),
      ACE("Ace", "Good at everything", 0xFF5A4E, 1.0, 1.0, 1.0, 1.0),
      TITAN("Titan", "Fastest, heavy, slow away", 0x3E6BE8, 1.035, 0.8, 0.9, 1.35);

      public final String label;
      public final String line;
      public final int color;
      /** Shares of the usual top speed, pull, grip and weight. */
      public final double top;
      public final double pull;
      public final double grip;
      public final double mass;

      Model(String label, String line, int color, double top, double pull, double grip, double mass) {
         this.label = label;
         this.line = line;
         this.color = color;
         this.top = top;
         this.pull = pull;
         this.grip = grip;
         this.mass = mass;
      }
   }

   static final double TOP = 25.0;
   /** Sideways, m/s2: what steering can do, and a drift in the middle and to each side of it. */
   static final double GRIP = 15.5;
   /** So much more with help. */
   static final double EASY = 1.25;
   static final double DRIFT = 17.5;
   static final double DRIFT_MORE = 10.5;
   /** Seconds of drifting for the three sparks, and how long each one pushes. */
   public static final double[] CHARGE = {0.75, 1.65, 2.8};
   static final double[] PUSH = {0.55, 1.05, 1.75};

   public final Model model;
   public final int who;
   private final Track track;
   // What the driver does.
   public boolean gas;
   public boolean brake;
   public boolean hop;
   /** -1 left to 1 right. */
   public double steer;
   /** Easy driving: the kart finds its way through a bend with the player, slows down for it and forgives more. */
   public boolean help;
   // How it goes.
   public double x;
   public double z;
   /** How high it is, and how high the road is there. */
   public double y;
   public double ground;
   public boolean air;
   private double airFor;
   private boolean trick;
   private double vy;
   /** Where it goes to, and how fast. */
   public double way;
   public double speed;
   /** Shoved to the side by somebody. */
   private double sx;
   private double sz;
   /** -1 or 1 while it drifts; turned in this far; for how long. */
   public int drift;
   public double slip;
   public double charge;
   private boolean hopped;
   public double wheel;
   public double boost;
   private double strong;
   /** In the wind shadow of somebody, 0 to 1: full gives a push. */
   public double tow;
   boolean towed;
   public int at;
   /** On the short cut. */
   public boolean cut;
   private int cutAt;
   /** Metres driven round, from the start line; and how far right of the middle. */
   public double gone;
   private double was;
   public double right;
   public boolean rough;
   public double spin;
   public double shake;
   /** The race was over for it after so many seconds; 0: it still goes. */
   public double done;
   /** Handicap of the bots. */
   double ease = 1.0;
   /** A bot far ahead of the players takes it easy by this share. */
   double wait;
   /** Things to hear and see: 1 to 3 a push of that size, 4 a wall, 5 a bump, 6 a pad, 7 wind shadow, 8 hop,
    * 9 fell, 16 landed after a trick. */
   public int event;
   private double quiet;
   /** Driven on a friend's phone; here it only goes on from what was heard last. */
   public boolean remote;
   private double heard = -1.0;
   private double[] last = new double[8];
   private double bend;
   private double rise;
   /** With help: how hard the road ahead bends for this speed, m/s2 to the right. */
   private double need;

   Kart(Track track, Model model, int who, int back, double right) {
      this.track = track;
      this.model = model;
      this.who = who;
      this.at = track.i(-back);
      double[] p = track.road.on(this.at, right);
      this.x = p[0];
      this.z = p[2];
      this.way = track.road.way[this.at];
      double[] w = track.road.where(this.at, this.x, this.z);
      this.was = this.at * track.step + w[0];
      this.right = w[1];
      this.gone = this.was - track.length;
      this.ground = track.road.surface(this.at, w[0], w[1]);
      this.y = this.ground;
   }

   double top() {
      double t = TOP * this.model.top * this.ease * (1.0 - this.wait);
      if (this.tow > 0.0) {
         t += 1.2;
      }

      if (this.boost > 0.0) {
         t += this.strong;
      }

      return this.rough && this.boost <= 0.0 ? t * (this.help ? 0.72 : 0.52) : this.cut && this.boost <= 0.0 ? t * 0.62 : t;
   }

   void push(double seconds, double more) {
      this.boost = Math.max(this.boost, seconds);
      this.strong = more;
   }

   private void letGo(boolean pays) {
      if (pays) {
         for (int i = 2; i >= 0; i--) {
            if (this.charge >= CHARGE[i]) {
               this.push(PUSH[i], 6.5);
               this.event = i + 1;
               break;
            }
         }
      }

      this.drift = 0;
      this.charge = 0.0;
   }

   /**
    * What the wheel does with somebody's help, -1 to 1: alone it follows the road, and it takes some of the edge off what
    * the player does. Where the short cut leaves the road the player decides.
    */
   private double guided() {
      this.need = this.steer * 12.0;
      Road r = this.cut ? this.track.cut : this.track.road;
      int i = this.cut ? this.cutAt : this.at;
      double side = Math.signum(this.steer);
      if (Math.cos(this.way - r.way[i]) < 0.3 || side != 0.0 && !this.cut && this.track.open[side > 0.0 ? 1 : 0][this.track.i(i + 6)]) {
         return this.steer;
      }

      double v = Math.max(5.0, this.speed);
      int j = r.i(i + (int)Math.round((3.5 + v * 0.36) / r.step));
      double most = Math.max(0.3, r.half[j] - 1.3);
      double[] p = r.on(j, Math.max(-most, Math.min(most, this.right * 0.85)));
      double dx = p[0] - this.x;
      double dz = p[2] - this.z;
      double off = Math.max(-1.3, Math.min(1.3, Track.turn(Math.atan2(dx, dz) - this.way)));
      this.need = 2.0 * Math.sin(off) / Math.max(2.0, Math.hypot(dx, dz)) * v * v / this.model.grip;
      if (this.drift != 0) {
         double in = Math.max(-1.0, Math.min(1.0, (this.need * this.drift - DRIFT) / DRIFT_MORE));
         return this.drift * Math.max(-1.0, Math.min(1.0, in * 0.7 + this.steer * this.drift * 0.35));
      }

      double wish = Math.max(-1.0, Math.min(1.0, this.need / (GRIP * EASY)));
      // Towards the barrier the wheel gets heavy.
      double edge = Math.max(0.0, Math.min(1.0, (this.right * side - r.half[i] + 1.8) / 1.8));
      return Math.max(-1.0, Math.min(1.0, wish * 0.8 + this.steer * 0.55 * (1.0 - edge * 0.8)));
   }

   /** Too fast for what comes next, as far as it helps. */
   private boolean hasty() {
      if (this.cut || this.air || this.boost > 0.6) {
         return false;
      }

      Road r = this.track.road;
      double holds = (this.drift != 0 ? 26.0 : GRIP * EASY * 1.12) * this.model.grip;
      for (int k = 0; k < 30 && r.kind[r.i(this.at + k)] != Road.GAP; k += 2) {
         double b = Math.abs(r.bend[r.i(this.at + k)]);
         if (b > 0.012 && this.speed * this.speed > holds / b + 2.0 * 13.0 * k * r.step) {
            return true;
         }
      }

      return false;
   }

   void step(double dt) {
      if (!this.help) {
         this.go(dt);
         return;
      }

      double steer = this.steer;
      boolean gas = this.gas;
      if (this.hasty()) {
         this.gas = false;
         this.speed -= (this.drift != 0 ? 4.0 : 10.0) * dt;
      }

      double wheel = this.guided();
      boolean hop = this.hop;
      if (this.drift != 0) {
         // Out of the bend: a drift that went on would end in the barrier.
         this.hop &= this.need * this.drift > 3.0 || this.steer * this.drift > 0.0 && this.need * this.drift > 0.0 && Math.abs(this.right) < this.track.road.half[this.at] - 1.0;
         this.steer = wheel;
      } else {
         // It begins only for who steers into a bend.
         this.steer = !hop ? wheel : steer * this.need > 0.0 && Math.abs(steer) > 0.25 && Math.abs(this.need) > 7.0 ? steer : Math.max(-0.24, Math.min(0.24, wheel));
      }

      this.go(dt);
      this.steer = steer;
      if (hop && !this.hop) {
         this.hopped = true;
         this.hop = true;
      }

      this.gas = gas;
   }

   private void go(double dt) {
      double top = this.top();
      this.quiet -= dt;
      this.boost = Math.max(0.0, this.boost - dt);
      this.wheel += Math.max(-dt * 6.5, Math.min(dt * 6.5, this.steer - this.wheel));
      // Ahead.
      if (this.boost > 0.0 && this.speed < top) {
         this.speed = Math.min(top, this.speed + 24.0 * dt);
      } else if (this.brake) {
         this.speed = this.speed > 0.0 ? Math.max(0.0, this.speed - 25.0 * dt) : Math.max(-5.0, this.speed - 6.0 * dt);
      } else if (this.gas) {
         this.speed += (this.speed < top ? 13.0 * this.model.pull * (1.03 - Math.max(0.0, this.speed) / top) : -9.0) * dt;
      } else {
         this.speed -= Math.signum(this.speed) * Math.min(Math.abs(this.speed), 5.0 * dt);
      }

      if (this.speed > top + 0.5) {
         this.speed -= (this.rough ? 20.0 : 5.0) * dt;
      }

      // To the side.
      if (this.hop && !this.hopped && this.speed > 5.0) {
         if (!this.air) {
            this.vy += 2.4;
            this.event = 8;
         } else if (this.airFor > 0.1) {
            // A trick in the air pays when it lands.
            this.trick = true;
         }
      }

      this.hopped = this.hop;
      if (this.drift == 0 && this.hop && this.speed > 11.0 && Math.abs(this.steer) > 0.25 && !this.rough && this.airFor < 0.35) {
         this.drift = this.steer > 0.0 ? 1 : -1;
         this.charge = 0.0;
      }

      if (this.drift != 0 && (!this.hop || this.speed < 8.5 || this.brake)) {
         this.letGo(!this.hop && this.speed > 8.5);
      }

      Road r = this.cut ? this.track.cut : this.track.road;
      int i = this.cut ? this.cutAt : this.at;
      // A road that leans into the bend holds more.
      double lean = this.air ? 1.0 : 1.0 + Math.max(-0.12, Math.min(0.3, r.bank[i] * Math.signum(this.wheel) * 1.5));
      double turn;
      double v = Math.max(Math.abs(this.speed), 1.0);
      if (this.drift != 0) {
         double in = this.wheel * this.drift;
         turn = this.drift * Math.min(1.9, (DRIFT + DRIFT_MORE * in) * this.model.grip * lean / v);
         this.charge += (this.air && this.airFor > 0.35 ? 0.0 : dt) * (in > 0.4 ? 1.25 : in < -0.4 ? 0.7 : 1.0);
         if (this.boost <= 0.0) {
            this.speed -= this.speed * 0.035 * dt * (1.0 + in);
         }
      } else {
         double most = Math.min(2.1, GRIP * (this.help ? EASY : 1.0) * this.model.grip * lean * (this.rough ? 0.8 : 1.0) / v) * Math.min(1.0, v / 5.0);
         turn = this.wheel * most * (this.speed < 0.0 ? -1.0 : 1.0);
         // Front wheels that push cost speed.
         this.speed -= Math.signum(this.speed) * Math.abs(this.wheel * this.wheel) * v * 0.075 * dt;
      }

      if (this.air && this.airFor > 0.3) {
         turn *= 0.35;
      }

      this.way = Track.turn(this.way + turn * dt);
      double slip = this.drift != 0 ? this.drift * (0.42 + 0.2 * this.wheel * this.drift) : this.wheel * 0.05 * Math.min(1.0, v / 12.0);
      this.slip += (slip - this.slip) * (1.0 - Math.exp(-dt * 8.0));
      this.x += (Math.sin(this.way) * this.speed + this.sx) * dt;
      this.z += (Math.cos(this.way) * this.speed + this.sz) * dt;
      double calm = Math.exp(-dt * 5.0);
      this.sx *= calm;
      this.sz *= calm;
      this.spin += this.speed * dt / 0.19;
      this.shake = Math.max(0.0, this.shake - dt * 3.0);
      double[] w = this.find();
      r = this.cut ? this.track.cut : this.track.road;
      i = this.cut ? this.cutAt : this.at;
      this.rough = !this.cut && Math.abs(this.right) > r.half[i] + 0.9;
      double most = r.half[i] + (this.cut ? Track.CUT_VERGE : Track.VERGE) - 0.75;
      if (Math.abs(this.right) > most) {
         this.wall(r, i, most);
      }

      this.up(r, i, w[0], dt);
      for (double[] p : this.track.pads) {
         if (!this.cut && !this.air && Math.abs(this.was - p[0] * this.track.step) < 2.2 && Math.abs(this.right - p[1]) < p[2] + 0.2 && this.boost < 0.75) {
            this.push(0.95, 7.0);
            this.event = 6;
         }
      }
   }

   /** For the friend's phone: x, z, way, speed, slip, height over the road, steering, metres driven, what it does, when it was in. */
   double[] tell() {
      int does = this.drift + 1 | this.sparks() << 2 | (this.boost > 0.0 ? 16 : 0) | (this.air ? 32 : 0);
      return new double[]{this.x, this.z, this.way, this.speed, this.slip, this.y - this.ground, this.wheel, this.gone, does, this.done};
   }

   /** What {@link #tell} said on the other phone when the race was {@code time} old. */
   void hear(double time, double[] v) {
      if (time <= this.heard) {
         return;
      }

      double since = time - this.heard;
      this.bend = this.heard >= 0.0 && since < 0.5 ? Math.max(-2.2, Math.min(2.2, Track.turn(v[2] - this.last[2]) / since)) : 0.0;
      this.heard = time;
      System.arraycopy(v, 0, this.last, 0, 8);
      this.last[3] = Math.max(-6.0, Math.min(45.0, v[3]));
      int does = (int)v[8];
      this.drift = (does & 3) - 1 > 1 ? 0 : (does & 3) - 1;
      int s = does >> 2 & 3;
      this.charge = s == 0 ? 0.0 : CHARGE[s - 1];
      if ((does & 16) != 0) {
         if (this.boost <= 0.0) {
            this.event = 1;
         }

         this.boost = 0.4;
      } else {
         this.boost = 0.0;
      }

      this.air = (does & 32) != 0;
      if (v[9] > 0.0 && this.done <= 0.0) {
         this.done = v[9];
      }
   }

   /** Goes on along the bend it was in, softly towards where it must be by now. */
   void follow(double time, double dt) {
      if (this.heard < 0.0) {
         return;
      }

      double ago = Math.max(0.0, Math.min(1.0, time - this.heard));
      double v = this.last[3];
      double turned = this.bend * Math.min(ago, 0.5);
      double half = this.last[2] + turned * 0.5;
      double px = this.last[0] + Math.sin(half) * v * ago;
      double pz = this.last[1] + Math.cos(half) * v * ago;
      double way = this.last[2] + turned;
      double c = 1.0 - Math.exp(-dt * 9.0);
      this.speed = ago < 1.0 ? v : 0.0;
      if (Math.hypot(px - this.x, pz - this.z) > 14.0) {
         this.x = px;
         this.z = pz;
         this.way = way;
         this.at = this.track.i((int)Math.floor(Math.floorMod((long)Math.floor(this.last[7]), (long)Math.ceil(this.track.length)) / this.track.step));
      } else {
         this.x += Math.sin(way) * this.speed * dt;
         this.z += Math.cos(way) * this.speed * dt;
         this.x += (px - this.x) * c;
         this.z += (pz - this.z) * c;
         this.way = Track.turn(this.way + Track.turn(way - this.way) * c);
      }

      this.slip += (this.last[4] - this.slip) * c;
      this.wheel += (this.last[6] - this.wheel) * c;
      this.spin += this.speed * dt / 0.19;
      this.shake = Math.max(0.0, this.shake - dt * 3.0);
      double[] w = this.find();
      Road r = this.cut ? this.track.cut : this.track.road;
      int i = this.cut ? this.cutAt : this.at;
      this.gone = this.last[7] + v * ago;
      this.rough = !this.cut && Math.abs(this.right) > r.half[i] + 0.9;
      this.ground = r.surface(i, w[0], this.right);
      this.rise += (this.last[5] - this.rise) * c;
      this.y = this.ground + this.rise;
   }

   /** Where it is on the road, or on the short cut where that is not on the road. */
   private double[] find() {
      Track t = this.track;
      int i = t.road.near(this.at, 14, this.x, this.z, false);
      double[] w = t.road.where(i, this.x, this.z);
      double s = i * t.step + w[0];
      boolean on = Math.abs(w[0]) < 2.0 && Math.abs(w[1]) <= t.road.half[i] + Track.VERGE - 0.95;
      boolean to = false;
      if (!on) {
         int c = t.cut.near(t.cut.n / 2, t.cut.n / 2 + 1, this.x, this.z, false);
         double[] v = t.cut.where(c, this.x, this.z);
         to = t.cut.off(c, v) < (this.cut ? 4.0 : Track.CUT_VERGE) && Math.abs(this.y - t.cut.h[c]) < 4.0;
         if (to) {
            double part = Math.max(0.0, Math.min(1.0, (c * t.cut.step + v[0]) / t.cut.length));
            double from = t.cutFrom + part * (t.cutTo - t.cutFrom);
            this.cutAt = c;
            i = t.i((int)Math.round(from));
            s = from * t.step;
            w = v;
         }
      }

      this.cut = to;
      this.at = i;
      double d = s - this.was;
      this.gone += d > t.length * 0.5 ? d - t.length : d < -t.length * 0.5 ? d + t.length : d;
      this.was = s;
      this.right = w[1];
      return w;
   }

   /** Up and down: it stays on the road as long as that does not fall away faster than the kart does. */
   private void up(Road r, int i, double ahead, double dt) {
      boolean gap = r.kind[i] == Road.GAP;
      double before = this.ground;
      this.ground = r.surface(i, ahead, this.right);
      this.vy -= 17.0 * dt;
      double next = this.y + this.vy * dt;
      if (!gap && next <= this.ground) {
         if (this.y < this.ground - 1.1) {
            this.fell();
            return;
         }

         if (this.air && this.airFor > 0.3) {
            this.shake = Math.max(this.shake, Math.min(0.6, this.airFor * 0.5));
            if (this.trick) {
               this.push(0.8, 6.0);
               this.event = 16;
            }
         }

         this.y = this.ground;
         double climb = Math.max(-9.0, Math.min(9.0, (this.ground - before) / dt));
         this.vy = this.air ? Math.min(0.0, climb) : this.vy + (climb - this.vy) * 0.35;
         this.speed -= climb * 0.28 * dt * Math.signum(this.speed);
         this.air = false;
         this.airFor = 0.0;
         this.trick = false;
      } else {
         this.y = next;
         this.air = this.y > this.ground + 0.04 || gap;
         this.airFor += dt;
         if (gap && this.y < this.ground - 7.0) {
            this.fell();
         }
      }
   }

   /** Back on the road, some way before the gap. */
   private void fell() {
      Road r = this.track.road;
      int i = this.at;
      for (int k = 0; k < 60 && r.kind[r.i(i)] != Road.GAP; k++) {
         i--;
      }

      while (r.kind[r.i(i)] == Road.GAP) {
         i--;
      }

      this.at = r.i(i - 28);
      double[] p = r.on(this.at, 0.0);
      this.x = p[0];
      this.y = p[1];
      this.z = p[2];
      this.ground = this.y;
      this.way = r.way[this.at];
      this.speed = 7.0;
      this.vy = 0.0;
      this.boost = 0.0;
      this.air = false;
      this.airFor = 0.0;
      this.trick = false;
      this.letGo(false);
      this.find();
      this.event = 9;
   }

   private void wall(Road r, int i, double most) {
      double side = Math.signum(this.right);
      double over = Math.abs(this.right) - most;
      double to = r.way[i];
      this.x -= Math.cos(to) * side * over;
      this.z += Math.sin(to) * side * over;
      this.right = side * most;
      double off = Track.turn(this.way - to);
      // How straight it runs into it.
      double hard = Math.sin(off) * side * Math.signum(this.speed);
      if (hard > 0.0) {
         double force = hard * Math.abs(this.speed);
         boolean back = Math.cos(off) < 0.0;
         this.way = Track.turn(to + (back ? Math.PI : 0.0) - side * (back ? -1.0 : 1.0) * 0.06);
         this.speed *= 1.0 - Math.min(0.72, 0.1 + hard * 0.75) * (this.help ? 0.5 : 1.0);
         this.sx -= Math.cos(to) * side * Math.min(5.0, force * 0.35);
         this.sz += Math.sin(to) * side * Math.min(5.0, force * 0.35);
         if (force > 2.0) {
            this.letGo(false);
            this.boost = 0.0;
            this.shake = Math.min(1.0, force * 0.12);
            this.event = 4;
         }
      }
   }

   /** Two karts that touch push each other away, the heavy one less. */
   static void bump(Kart a, Kart b) {
      double dx = b.x - a.x;
      double dz = b.z - a.z;
      double d = Math.hypot(dx, dz);
      if (a.remote && b.remote || d > 1.45 || d < 1.0E-6 || Math.abs(a.y - b.y) > 0.9) {
         return;
      }

      dx /= d;
      dz /= d;
      double ka = b.model.mass / (a.model.mass + b.model.mass);
      double over = 1.45 - d;
      if (!a.remote) {
         a.x -= dx * over * ka;
         a.z -= dz * over * ka;
      }

      if (!b.remote) {
         b.x += dx * over * (1.0 - ka);
         b.z += dz * over * (1.0 - ka);
      }

      double into = (Math.sin(a.way) * a.speed + a.sx - Math.sin(b.way) * b.speed - b.sx) * dx + (Math.cos(a.way) * a.speed + a.sz - Math.cos(b.way) * b.speed - b.sz) * dz;
      if (into <= 0.0) {
         return;
      }

      double k = Math.min(into * 1.25 + 0.8, 7.0);
      // What goes along the way changes the speed, the rest shoves.
      a.shove(-dx * k * ka, -dz * k * ka);
      b.shove(dx * k * (1.0 - ka), dz * k * (1.0 - ka));
      if (into > 1.2) {
         if (a.quiet <= 0.0 || b.quiet <= 0.0) {
            a.event = 5;
            b.event = 5;
         }

         a.quiet = 0.5;
         b.quiet = 0.5;
         a.shake = Math.max(a.shake, 0.3);
         b.shake = Math.max(b.shake, 0.3);
      }
   }

   private void shove(double px, double pz) {
      if (this.remote) {
         return;
      }

      double ahead = px * Math.sin(this.way) + pz * Math.cos(this.way);
      this.speed += ahead * 0.6;
      this.sx += px - ahead * Math.sin(this.way);
      this.sz += pz - ahead * Math.cos(this.way);
   }

   /** Which way it points. */
   public double facing() {
      return this.way + this.slip;
   }

   /** 0 to 3: which sparks fly. */
   public int sparks() {
      return this.charge >= CHARGE[2] ? 3 : this.charge >= CHARGE[1] ? 2 : this.charge >= CHARGE[0] ? 1 : 0;
   }
}
