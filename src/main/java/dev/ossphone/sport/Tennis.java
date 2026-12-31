package dev.ossphone.sport;

import com.google.gson.JsonObject;

/**
 * Tennis: one walks wherever one likes on one's own side, dashes, and hits the ball. The player's half is z below 0.
 * With a friend each phone moves its own player; whoever the ball flies to says how the point ended. Metres and seconds.
 */
public final class Tennis extends Match {
   public static final double LONG = 11.885;
   public static final double WIDE = 4.115;
   public static final double SERVICE = 6.4;
   public static final double NET = 0.95;
   public static final int GAMES = 3;
   private static final double G = 9.81;
   private static final double STEP = 1.0 / 240.0;
   private static final double SPEED = 6.4;
   private static final double DASH = 15.0;
   public static final double DASHING = 0.2;
   private static final double REACH = 1.55;
   private static final double SWING = 0.26;
   /** Tells where the player is so often while they move, and while they stand. */
   private static final double SEND = 0.045;
   private static final double SEND_STILL = 0.15;

   public enum Phase { SERVE, TOSS, RALLY, POINT }

   public static final class Man {
      public double x;
      public double z;
      public double vx;
      public double vz;
      /** Where they want to go, up to 1 long. */
      double goX;
      double goZ;
      public double dash;
      double dashX;
      double dashZ;
      /** What is left for dashes, 0 to 1. */
      public double breath = 1.0;
      /** Seconds since the last swing began. */
      public double swing = 9.0;
      boolean hit = true;
      public boolean backhand;
      public double stride;
      /** Seconds that a jump still lasts. */
      public double jump;
      // Which way the ball should go: to the right and deep are more.
      double aimX;
      double aimZ;
      // The friend: where their phone said they are, going on from there.
      double saidX;
      double saidZ;
      double saidVx;
      double saidVz;
      double saidFor = 9.0;
   }

   public final Man[] men = {new Man(), new Man()};
   public Phase phase = Phase.SERVE;
   /** Who made the last point, or -1 after a fault. */
   public int winner = -1;
   public double t;
   public double x;
   public double y = 1.0;
   public double z;
   public double vx;
   public double vy;
   public double vz;
   /** Topspin pulls it down, slice holds it up. */
   private double spin;
   public int bounces;
   private int server;
   private int last;
   private boolean serving;
   private int faults;
   private final int[] points = new int[2];
   private final int[] games = new int[2];
   public String said = "";
   private double left;
   private double sent;
   public int rally;
   // Smooths the ball when the friend's phone says where it is.
   private double offX;
   private double offY;
   private double offZ;
   /** How long the ball has hung about where the friend must be hitting it, until their phone tells. */
   private double waited;
   private double slow;
   private boolean moved;
   // The bot.
   private double react;
   private double wantX;
   private double wantZ;
   private double serveIn;

   Tennis(Rival rival, int level, String friend, boolean first, long seed) {
      super(Sport.TENNIS, rival == Rival.NONE ? Rival.BOT : rival, level, friend, first, seed);
      this.server = rival == Rival.FRIEND && !first ? 1 : 0;
      this.ready();
   }

   @Override
   public int turn() {
      return this.server;
   }

   public int server() {
      return this.server;
   }

   /** The even points are served from the right. */
   private double side(int who) {
      double right = (this.points[0] + this.points[1]) % 2 == 0 ? 1.0 : -1.0;
      return who == 0 ? right : -right;
   }

   private void ready() {
      this.phase = Phase.SERVE;
      this.t = 0.0;
      this.bounces = 0;
      this.rally = 0;
      this.serveIn = 1.3;
      for (int i = 0; i < 2; i++) {
         Man m = this.men[i];
         double s = i == 0 ? -1.0 : 1.0;
         m.x = this.side(i) * (i == this.server ? 1.2 : 2.6);
         m.z = s * (LONG + (i == this.server ? 0.35 : 0.9));
         m.vx = m.vz = 0.0;
         m.dash = 0.0;
         m.swing = 9.0;
         m.hit = true;
         m.saidFor = 9.0;
      }

      this.held();
   }

   private void held() {
      Man m = this.men[this.server];
      double s = this.server == 0 ? 1.0 : -1.0;
      this.x = m.x - s * 0.35;
      this.z = m.z + s * 0.3;
      this.y = 1.05;
      this.vx = this.vy = this.vz = 0.0;
      this.offX = this.offY = this.offZ = 0.0;
   }

   // ------------------------------------------------------------ what the player does

   /** Walks this way (x to the right, z ahead); 0, 0 stands still. */
   public void walk(double gx, double gz) {
      double d = Math.hypot(gx, gz);
      double k = d > 1.0 ? 1.0 / d : 1.0;
      this.men[0].goX = gx * k;
      this.men[0].goZ = gz * k;
   }

   /** A quick dash the way the player walks, or ahead to the ball. */
   public void dash() {
      this.dash(0);
   }

   private boolean dash(int who) {
      Man m = this.men[who];
      if (m.dash > 0.0 || m.breath < 0.34 || this.phase != Phase.RALLY) {
         return false;
      }

      double dx = m.goX;
      double dz = m.goZ;
      if (Math.hypot(dx, dz) < 0.2) {
         dx = this.x - m.x;
         dz = (this.z - m.z) * 0.3;
      }

      double d = Math.hypot(dx, dz);
      if (d < 0.05) {
         return false;
      }

      m.dashX = dx / d;
      m.dashZ = dz / d;
      m.dash = DASHING;
      m.breath -= 0.34;
      this.happen("dash", m.x, 0.1, m.z, 1.0);
      return true;
   }

   /** Swings; {@code ax} and {@code az} say where to: to the right and deep are more, 0 leaves it to the feet. */
   /** Up to a high ball, which is then smashed. */
   public void jump() {
      Man m = this.men[0];
      if (this.phase == Phase.RALLY && m.jump <= 0.0) {
         m.jump = JUMP;
         this.happen("jump", m.x, 0.1, m.z, 0.4);
      }
   }

   public static final double JUMP = 0.62;

   public void swing(double ax, double az) {
      Man m = this.men[0];
      if (this.over) {
         return;
      }

      if (this.phase == Phase.SERVE && this.server == 0) {
         this.toss();
      } else if (this.phase == Phase.TOSS && this.server == 0) {
         this.serve(0, ax != 0.0 ? ax : m.goX, false);
      } else if (this.phase == Phase.RALLY && m.swing > 0.42) {
         this.swing(0, ax, az);
      }
   }

   private void swing(int who, double ax, double az) {
      Man m = this.men[who];
      m.swing = 0.0;
      m.hit = false;
      m.aimX = ax;
      m.aimZ = az;
      double s = who == 0 ? 1.0 : -1.0;
      m.backhand = (this.x - m.x) * s < -0.1;
      this.happen("swing", m.x, 1.0, m.z, 0.5);
      this.sent = 1.0;
   }

   private void toss() {
      this.phase = Phase.TOSS;
      this.t = 0.0;
      this.held();
      this.y = 1.7;
      this.vy = 5.4;
      this.men[this.server].swing = 9.0;
      if (this.server == 0) {
         JsonObject o = new JsonObject();
         o.addProperty("a", "toss");
         this.out.accept(o);
      }
   }

   // ------------------------------------------------------------ hitting

   /** Sends the ball to a place on the other side in so many seconds. */
   private void send(int who, double tx, double tz, double time, double top) {
      if (this.rival == Rival.FRIEND) {
         // Their phone has it a moment later: it flies as much longer, so that they have the same time for it.
         time += Math.min(0.16, this.lag * 0.8);
      }

      this.spin = top;
      this.waited = 0.0;
      double g = G * (1.0 + top);
      this.vx = (tx - this.x) / time;
      this.vz = (tz - this.z) / time;
      this.vy = (0.04 - this.y + 0.5 * g * time * time) / time;
      this.last = who;
      this.bounces = 0;
      this.offX = this.offY = this.offZ = 0.0;
      if (who == 0) {
         JsonObject o = new JsonObject();
         o.addProperty("a", "hit");
         o.addProperty("x", this.x);
         o.addProperty("y", this.y);
         o.addProperty("z", this.z);
         o.addProperty("vx", this.vx);
         o.addProperty("vy", this.vy);
         o.addProperty("vz", this.vz);
         o.addProperty("s", this.spin);
         o.addProperty("sv", this.serving);
         this.out.accept(o);
      }
   }

   /** The best moment is when the ball hangs still above the head. */
   private void serve(int who, double ax, boolean late) {
      double s = who == 0 ? 1.0 : -1.0;
      double good = late ? 0.35 : 1.0 - clamp(Math.abs(this.vy) / 4.5, 0.0, 1.0);
      if (who == 1 && this.rival == Rival.BOT) {
         good = new double[]{0.45, 0.7, 0.92}[this.level] - this.random.nextDouble() * 0.2;
      }

      Man m = this.men[who];
      m.swing = 0.05;
      m.hit = true;
      m.backhand = false;
      this.serving = true;
      double wide = this.side(who) * -1.0;
      double off = (1.0 - good) * 0.62;
      double tx = wide * clamp(WIDE * 0.5 + ax * s * wide * 1.45 * s, 0.5, WIDE - 0.35) + this.random.nextGaussian() * off;
      double tz = s * (SERVICE - 0.9 + this.random.nextGaussian() * off * 1.25);
      this.phase = Phase.RALLY;
      this.t = 0.0;
      this.rally = 1;
      this.y = Math.max(this.y, 2.2);
      this.send(who, tx, tz, 0.98 - good * 0.3, 0.25);
      this.happen("serve", this.x, this.y, this.z, 0.5 + good * 0.5);
      this.plan();
   }

   /** With a friend far away the swing may be so much less exact; both phones measure the same way. */
   private double far() {
      return this.rival == Rival.FRIEND ? Math.min(0.15, this.lag) : 0.0;
   }

   /** The ball is within reach of a swing. */
   private boolean within(Man m) {
      double r = (m.dash > 0.0 ? REACH + 0.5 : REACH) + this.far() * 1.4;
      return Math.hypot(this.x - m.x, (this.z - m.z) * 0.9) < r && this.y < (m.jump > 0.0 ? 3.7 : 2.75);
   }

   private void hit(int who, boolean timed) {
      Man m = this.men[who];
      Man o = this.men[1 - who];
      double s = who == 0 ? 1.0 : -1.0;
      // Best a little in front, an arm's length away.
      double good = timed ? clamp(1.25 - Math.abs((this.z - m.z) * s - 0.45) * 0.75 - Math.max(0.0, Math.hypot(this.x - m.x, this.z - m.z) - 1.2) * 0.8, 0.15, 1.0) : 0.4;
      boolean bot = who == 1 && this.rival == Rival.BOT;
      double ax = m.aimX != 0.0 ? m.aimX : m.goX;
      double az = m.aimZ != 0.0 ? m.aimZ : m.goZ;
      boolean smash = this.y > 1.9 && timed;
      double off = bot ? new double[]{1.15, 0.7, 0.36}[this.level] * (this.within(m) ? 0.8 : 1.3) : 0.2 + (1.0 - good) * (timed ? 0.85 : 0.4);
      double tx = clamp(ax * s * 3.35, -3.35, 3.35);
      double deep = 8.3;
      double time = 1.2 - good * 0.36;
      double top = 0.35 + good * 0.35;
      if (bot) {
         time = new double[]{1.35, 1.12, 0.94}[this.level] + this.random.nextDouble() * 0.12;
      }

      if (smash) {
         time = 0.55 - good * 0.1;
         top = 0.0;
         deep = 7.4;
      } else if (az < -0.45) {
         if (Math.abs(o.z) < 6.0) {
            // Over somebody who stands at the net.
            time = 1.95;
            deep = 9.9;
            top = 0.1;
         } else {
            time = 1.05;
            deep = 2.9;
            top = -0.12;
         }
      } else if (az > 0.45) {
         deep = 9.9;
         time -= 0.06;
      }

      // Low balls close to the net have to go up first.
      double tz = s * deep + this.random.nextGaussian() * off * 1.1;
      tx += this.random.nextGaussian() * off;
      this.y = Math.max(this.y, 0.25);
      double cross = -this.z / (tz - this.z);
      for (int i = 0; i < 14; i++) {
         double g = G * (1.0 + top);
         double at = cross * time;
         double h = this.y + (0.04 - this.y + 0.5 * g * time * time) / time * at - 0.5 * g * at * at;
         if (h > NET + 0.16 - off * 0.1) {
            break;
         }

         time += 0.05;
      }

      m.hit = true;
      if (m.swing > SWING) {
         m.backhand = (this.x - m.x) * s < -0.1;
         m.swing = 0.1;
      }

      this.serving = false;
      this.rally++;
      this.send(who, tx, tz, time, top);
      this.happen(smash ? "smash" : "hit", this.x, this.y, this.z, bot ? 0.7 : good);
      this.plan();
   }

   // ------------------------------------------------------------ time

   @Override
   public void tick(double dt) {
      this.t += dt;
      if (this.over) {
         return;
      }

      if (this.rival == Rival.BOT) {
         this.bot(dt);
      }

      this.left += dt;
      while (this.left >= STEP) {
         this.left -= STEP;
         this.step();
         if (this.over) {
            return;
         }
      }

      double k = Math.exp(-dt * 9.0);
      this.offX *= k;
      this.offY *= k;
      this.offZ *= k;
      this.sent += dt;
      Man m = this.men[0];
      boolean moves = Math.hypot(m.vx, m.vz) > 0.25 || m.dash > 0.0 || m.swing < 0.4;
      if (this.rival == Rival.FRIEND && this.sent > (moves || this.moved ? SEND : SEND_STILL)) {
         this.sent = 0.0;
         this.moved = moves;
         JsonObject o = new JsonObject();
         o.addProperty("x", round(m.x));
         o.addProperty("z", round(m.z));
         o.addProperty("vx", round(m.vx));
         o.addProperty("vz", round(m.vz));
         o.addProperty("sw", round(Math.min(9.0, m.swing)));
         o.addProperty("bh", m.backhand);
         o.addProperty("d", m.dash > 0.0);
         this.live.accept(o);
      }
   }

   private static double round(double v) {
      return Math.round(v * 100.0) / 100.0;
   }

   private void step() {
      for (int i = 0; i < 2; i++) {
         this.move(i);
      }

      switch (this.phase) {
         case SERVE -> {
            this.held();
            if (this.server == 0 && this.t > 12.0) {
               this.toss();
            }
         }
         case TOSS -> {
            this.vy -= G * STEP;
            this.y += this.vy * STEP;
            if (this.server == 0 && this.vy < 0.0 && this.y < 1.95) {
               this.serve(0, this.men[0].goX, true);
            } else if (this.y < 1.2) {
               // The friend's phone has not said yet how it went.
               this.y = 1.2;
               this.vy = 0.0;
            }
         }
         case RALLY -> {
            if (!this.waits()) {
               this.fly();
            }
         }
         case POINT -> {
            this.air();
            if (this.t > 1.9) {
               this.ready();
            }
         }
      }
   }

   private void move(int who) {
      Man m = this.men[who];
      double s = who == 0 ? 1.0 : -1.0;
      m.swing += STEP;
      if (m.jump > 0.0) {
         m.jump -= STEP;
         if (who == 0 && this.phase == Phase.RALLY && this.last == 1 && m.swing > 0.42 && this.y > 1.7 && m.jump < JUMP - 0.08 && this.within(m)) {
            this.swing(0, m.goX, 1.0);
         }
      }

      m.breath = Math.min(1.0, m.breath + STEP * 0.26);
      boolean still = this.phase != Phase.RALLY;
      double wx = still ? 0.0 : m.goX * SPEED * s;
      double wz = still ? 0.0 : m.goZ * SPEED * s;
      if (who == 1 && this.rival == Rival.BOT) {
         double k = new double[]{0.72, 0.95, 1.18}[this.level];
         wx *= k;
         wz *= k;
      } else if (who == 1) {
         // The friend: on from what their phone said last.
         wx = wz = 0.0;
         if (m.saidFor < 0.6) {
            m.saidFor += STEP;
            // Nothing new for a while: they may have stopped.
            double go = m.saidFor < 0.25 ? 1.0 : 0.0;
            m.saidX = clamp(m.saidX + m.saidVx * go * STEP, -7.5, 7.5);
            m.saidZ = clamp(m.saidZ + m.saidVz * go * STEP, 0.7, 17.5);
            wx = clamp(m.saidVx * go + (m.saidX - m.x) * 12.0, -20.0, 20.0);
            wz = clamp(m.saidVz * go + (m.saidZ - m.z) * 12.0, -20.0, 20.0);
         }
      }

      if (m.dash > 0.0) {
         m.dash -= STEP;
         m.vx = m.dashX * DASH * s;
         m.vz = m.dashZ * DASH * s;
      } else {
         // What their phone says is smooth already.
         double k = (who == 1 && this.rival == Rival.FRIEND ? 60.0 : 14.0) * STEP;
         m.vx += (wx - m.vx) * k;
         m.vz += (wz - m.vz) * k;
      }

      if (this.phase == Phase.SERVE || this.phase == Phase.TOSS) {
         m.vx = m.vz = 0.0;
      }

      m.x = clamp(m.x + m.vx * STEP, -7.5, 7.5);
      m.z = s * clamp((m.z + m.vz * STEP) * s, -17.5, -0.7);
      // As far as the feet take them; backwards when they step back.
      double fast = Math.hypot(m.vx, m.vz);
      m.stride += fast * STEP * Math.PI * 2.0 / Poses.cycle(0.5 + 0.5 * Math.min(1.0, fast / 5.5)) * (m.vz * s < -Math.abs(m.vx) ? -1.0 : 1.0);
   }

   private void air() {
      double wasY = this.y;
      double wasZ = this.z;
      double v = Math.sqrt(this.vx * this.vx + this.vy * this.vy + this.vz * this.vz);
      // The drag is left out of the shot's aim on purpose only where it is too small to matter.
      double k = this.phase == Phase.POINT ? 1.0 - 0.012 * v * STEP : 1.0;
      this.vx *= k;
      this.vz *= k;
      this.vy -= G * (1.0 + this.spin) * STEP;
      this.x += this.vx * STEP;
      this.y += this.vy * STEP;
      this.z += this.vz * STEP;
      if (wasZ < 0.0 != this.z < 0.0 && Math.abs(this.x) < WIDE + 0.9) {
         double at = wasY + (this.y - wasY) * (wasZ / (wasZ - this.z));
         if (at < NET) {
            this.z = wasZ;
            this.vz *= -0.12;
            this.vx *= 0.2;
            this.spin = 0.0;
            this.happen("net", this.x, at, 0.0, 0.7);
         }
      }

      if (this.y < 0.035 && this.vy < 0.0) {
         this.y = 0.035;
         double force = -this.vy;
         this.vy *= -0.76;
         double keep = this.spin < 0.0 ? 0.52 : 0.74 + this.spin * 0.1;
         this.vx *= keep;
         this.vz *= keep;
         this.spin = 0.0;
         this.bounces++;
         if (force > 0.8) {
            this.happen("bounce", this.x, 0.0, this.z, Math.min(1.0, force / 9.0));
         }

         if (force < 0.5) {
            this.vy = 0.0;
         }
      }
   }

   /**
    * The ball is where the friend has just hit it, or not; their phone's word is still on its way. It slows down a little
    * for so long instead of flying past them and being pulled back.
    */
   private boolean waits() {
      if (this.rival != Rival.FRIEND || this.last != 0 || this.lag < 0.015 || this.waited > this.lag * 1.5 + 0.08) {
         return false;
      }

      Man m = this.men[1];
      if (this.z < m.z - 1.25 || Math.abs(this.x - m.x) > REACH + 0.3 || this.y > 2.9) {
         return false;
      }

      this.waited += STEP;
      this.slow += 0.3;
      if (this.slow < 1.0) {
         return true;
      }

      this.slow -= 1.0;
      return false;
   }

   private void fly() {
      int before = this.bounces;
      this.air();
      int to = 1 - this.last;
      boolean mine = this.rival != Rival.FRIEND || to == 0;
      if (this.bounces > before && mine) {
         double s = to == 0 ? -1.0 : 1.0;
         if (this.bounces == 1) {
            boolean over = this.z * s > 0.0;
            boolean in = over && Math.abs(this.x) <= WIDE + 0.05 && Math.abs(this.z) <= (this.serving ? SERVICE : LONG) + 0.05;
            if (in && this.serving) {
               in = this.x * -this.side(this.last) >= -0.05;
            }

            if (!in) {
               if (this.serving && this.faults == 0) {
                  this.fault(true);
               } else {
                  this.point(to, this.serving ? "Double fault" : over ? "Out" : "Net", true);
               }

               return;
            }
         } else if (this.bounces == 2) {
            this.point(this.last, this.rally == 1 ? "Ace!" : "", true);
            return;
         }
      }

      for (int who = 0; who < 2; who++) {
         Man m = this.men[who];
         if (who != to || who == 1 && this.rival == Rival.FRIEND || this.serving && this.bounces == 0 || !this.within(m)) {
            continue;
         }

         double s = who == 0 ? 1.0 : -1.0;
         double ahead = (this.z - m.z) * s;
         if (ahead > 1.3) {
            continue;
         }

         if (!m.hit && m.swing > 0.05 && m.swing < SWING + this.far() * 0.6) {
            this.hit(who, true);
         } else if (ahead < -0.25 && m.swing > 0.42) {
            // Without a swing of one's own the racket at least gets there.
            m.aimX = m.aimZ = 0.0;
            this.hit(who, false);
         }
      }
   }

   private void fault(boolean tell) {
      this.faults = 1;
      this.said = "Fault";
      this.winner = -1;
      this.happen("fault", this.x, 0.5, this.z, 0.5);
      this.phase = Phase.POINT;
      this.t = 0.6;
      if (tell && this.rival == Rival.FRIEND) {
         JsonObject o = new JsonObject();
         o.addProperty("a", "fault");
         this.out.accept(o);
      }
   }

   private void point(int who, String why, boolean tell) {
      if (tell && this.rival == Rival.FRIEND) {
         JsonObject o = new JsonObject();
         o.addProperty("a", "point");
         o.addProperty("w", 1 - who);
         o.addProperty("why", why);
         this.out.accept(o);
      }

      this.faults = 0;
      this.phase = Phase.POINT;
      this.t = 0.0;
      this.winner = who;
      this.said = why;
      if (this.practice) {
         this.happen("point", who, 0.0, 0.0, 0.5);
         return;
      }

      this.points[who]++;
      if (this.points[who] >= 4) {
         // At 40 all the next point decides.
         this.games[who]++;
         this.points[0] = this.points[1] = 0;
         this.server = 1 - this.server;
         this.said = "Game";
         this.happen("game", who, 0.0, 0.0, 1.0);
         if (this.games[who] >= GAMES) {
            this.end();
         }
      } else {
         this.happen("point", who, 0.0, 0.0, 0.7);
      }
   }

   /** "15", "30", "40". */
   public String points(int who) {
      return new String[]{"0", "15", "30", "40"}[Math.min(3, this.points[who])];
   }

   @Override
   public int score(int who) {
      return this.games[who];
   }

   public int spent() {
      return this.points[0] + this.points[1] + this.games[0] + this.games[1];
   }

   /** Where the ball comes down next on the player's side (x, z), or null. */
   public double[] lands() {
      if (this.phase != Phase.RALLY || this.last != 1 || this.bounces > 0) {
         return null;
      }

      double g = G * (1.0 + this.spin);
      double time = (this.vy + Math.sqrt(this.vy * this.vy + 2.0 * g * Math.max(0.0, this.y))) / g;
      return new double[]{this.x + this.vx * time, this.z + this.vz * time};
   }

   public double showX() {
      return this.x + this.offX;
   }

   public double showY() {
      return Math.max(0.035, this.y + this.offY);
   }

   public double showZ() {
      return this.z + this.offZ;
   }

   // ------------------------------------------------------------ the bot

   /** Where the bot has to be for the ball that is coming, or back to the middle. */
   private void plan() {
      this.react = new double[]{0.32, 0.18, 0.05}[this.level];
      if (this.last == 0) {
         double g = G * (1.0 + this.spin);
         double time = (this.vy + Math.sqrt(this.vy * this.vy + 2.0 * g * this.y)) / g;
         double lx = this.x + this.vx * time;
         double lz = this.z + this.vz * time;
         // Behind where it bounces, when it is at the height of the hip again.
         double keep = this.spin < 0.0 ? 0.52 : 0.74 + this.spin * 0.1;
         double up = (g * time - this.vy) * 0.76;
         double more = Math.min(0.9, up / G * 1.25);
         this.wantX = lx + this.vx * keep * more - 0.55 * Math.signum(this.random.nextDouble() - 0.35);
         this.wantZ = clamp(lz + this.vz * keep * more, 1.5, 16.5);
      } else {
         this.wantX = this.random.nextGaussian() * 0.4;
         this.wantZ = LONG + 0.4;
      }
   }

   private void bot(double dt) {
      Man m = this.men[1];
      if (this.phase == Phase.SERVE && this.server == 1) {
         this.serveIn -= dt;
         if (this.serveIn <= 0.0) {
            this.toss();
         }
      } else if (this.phase == Phase.TOSS && this.server == 1 && this.vy < 0.1) {
         this.serve(1, this.random.nextDouble() * 2.0 - 1.0, false);
      }

      if (this.phase != Phase.RALLY) {
         m.goX = m.goZ = 0.0;
         return;
      }

      this.react -= dt;
      if (this.react > 0.0) {
         m.goX = m.goZ = 0.0;
         return;
      }

      double dx = this.wantX - m.x;
      double dz = this.wantZ - m.z;
      double d = Math.hypot(dx, dz);
      double k = d < 0.12 ? 0.0 : Math.min(1.0, d / 0.5) / d;
      // The bot looks the other way.
      m.goX = -dx * k;
      m.goZ = -dz * k;
      if (this.last == 0) {
         double near = Math.abs(this.z - m.z);
         if (this.level > 0 && d > 2.2 && near < 7.0 && this.random.nextDouble() < dt * 4.0 * this.level) {
            this.dash(1);
         }

         boolean out = this.bounces == 0 && this.level > 0 && this.leaves();
         if (!out && m.swing > 0.42 && this.within(m) && (this.bounces > 0 || !this.serving && m.z < 6.0) && (m.z - this.z) < 0.85) {
            double away = this.level == 0 ? this.random.nextDouble() * 1.6 - 0.8 : (this.men[0].x > 0.0 ? 1.0 : -1.0) * (0.35 + this.random.nextDouble() * 0.6);
            double how = this.random.nextDouble();
            this.swing(1, away, how < 0.1 * this.level ? -1.0 : how > 0.5 ? 1.0 : 0.1);
            m.swing = 0.055;
         }
      }
   }

   /** It would fly out: a better player lets it go. */
   private boolean leaves() {
      double g = G * (1.0 + this.spin);
      double time = (this.vy + Math.sqrt(this.vy * this.vy + 2.0 * g * Math.max(0.0, this.y))) / g;
      return Math.abs(this.x + this.vx * time) > WIDE + 0.25 || Math.abs(this.z + this.vz * time) > LONG + 0.25;
   }

   // ------------------------------------------------------------ the friend

   @Override
   public void receive(JsonObject o) {
      String a = o.get("a").getAsString();
      if (a.equals("toss") || a.equals("hit") && o.get("sv").getAsBoolean()) {
         for (int i = 0; i < 200 && this.phase == Phase.POINT && !this.over; i++) {
            this.tick(0.05);
         }
      }

      if (this.over) {
         return;
      }

      switch (a) {
         case "toss" -> {
            if (this.server == 1) {
               this.toss();
            }
         }
         case "hit" -> {
            double wasX = this.showX();
            double wasY = this.showY();
            double wasZ = this.showZ();
            // Their right is our left.
            this.x = -o.get("x").getAsDouble();
            this.y = o.get("y").getAsDouble();
            this.z = -o.get("z").getAsDouble();
            this.vx = -o.get("vx").getAsDouble();
            this.vy = o.get("vy").getAsDouble();
            this.vz = -o.get("vz").getAsDouble();
            this.spin = clamp(o.get("s").getAsDouble(), -0.5, 1.0);
            this.serving = o.get("sv").getAsBoolean();
            this.rally = this.serving ? 1 : this.rally + 1;
            this.last = 1;
            this.bounces = 0;
            this.phase = Phase.RALLY;
            this.t = 0.0;
            this.waited = 0.0;
            this.happen(this.serving ? "serve" : "hit", this.x, this.y, this.z, 0.8);
            // That was a moment ago: on to where it is now.
            for (int i = (int)Math.round(this.lag / STEP); i > 0 && this.phase == Phase.RALLY && this.last == 1; i--) {
               this.fly();
            }

            if (this.phase != Phase.RALLY || this.last != 1) {
               return;
            }

            this.offX = clamp(wasX - this.x, -4.0, 4.0);
            this.offY = clamp(wasY - this.y, -2.0, 2.0);
            this.offZ = clamp(wasZ - this.z, -4.0, 4.0);
            Man m = this.men[1];
            if (m.swing > SWING) {
               m.swing = 0.1;
            }
         }
         case "fault" -> this.fault(false);
         case "point" -> this.point(o.get("w").getAsInt() == 0 ? 0 : 1, clean(o.get("why").getAsString()), false);
         default -> {
         }
      }
   }

   private static String clean(String s) {
      return s.length() > 16 ? "" : s;
   }

   @Override
   public void hear(JsonObject o) {
      Man m = this.men[1];
      double px = clamp(-o.get("x").getAsDouble(), -7.5, 7.5);
      double pz = clamp(-o.get("z").getAsDouble(), 0.7, 17.5);
      m.saidVx = clamp(-o.get("vx").getAsDouble(), -16.0, 16.0);
      m.saidVz = clamp(-o.get("vz").getAsDouble(), -16.0, 16.0);
      // They were there when it was sent; a dash is over too soon to go on for long.
      double on = Math.min(this.lag, 1.0 / Math.max(1.0, Math.hypot(m.saidVx, m.saidVz)));
      m.saidX = clamp(px + m.saidVx * on, -7.5, 7.5);
      m.saidZ = clamp(pz + m.saidVz * on, 0.7, 17.5);
      m.saidFor = 0.0;
      double sw = o.get("sw").getAsDouble();
      if (sw < 0.3 && m.swing > 0.42) {
         m.swing = sw + this.lag;
         m.backhand = o.get("bh").getAsBoolean();
      }

      if (o.get("d").getAsBoolean() && m.dash <= 0.0) {
         this.happen("dash", m.x, 0.1, m.z, 0.6);
      }
   }
}
