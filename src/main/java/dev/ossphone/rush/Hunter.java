package dev.ossphone.rush;

/**
 * What the player runs from: a Warden. It breaks out of the ground behind them, chases them for a moment and falls
 * back; bumping into something lets it come close again, and it is there at the end.
 */
public final class Hunter {
   /** Seconds of the first meeting, and of the short one when the run starts again at once. */
   public static final double MEETING = 2.7;
   public static final double AGAIN = 1.0;
   private static final double LOST = 15.0;
   private static final double START = 4.4;
   private static final double CLOSE = 2.6;
   private static final double RISEN = 1.15;

   public enum Event { DIG, ROAR, STEP, BEAT, HIT }

   public final java.util.Queue<Event> events = new java.util.ArrayDeque<>();
   /** Seconds of the meeting left; the run waits for it. */
   public double meeting;
   private double all = MEETING;
   /** Blocks behind the player. */
   private double behind = LOST;
   private double x;
   private double y;
   private double chasing;
   private double stride;
   private double beat;
   private double time;
   private boolean roared;
   private boolean hit;
   private double wasBump = 99.0;
   private double side = 1.0;
   // How it is held, for drawing; angles like those of a Pose.
   float bob;
   float turn;
   float sway;
   float lean;
   float head;
   float look;
   float shake;
   float tendrils;
   float out;
   float armR;
   float armL;
   float legR;
   float legL;

   /** @param again it is there already: only a roar, and off they go */
   public void meet(boolean again) {
      this.all = again ? AGAIN : MEETING;
      this.meeting = this.all;
      this.behind = again ? 3.0 : START;
      this.side = 1.0;
      this.x = 0.0;
      this.y = 0.0;
      this.chasing = 2.6;
      this.stride = 0.0;
      this.time = 0.0;
      this.roared = false;
      this.hit = false;
      this.wasBump = 99.0;
      this.events.clear();
      if (!again) {
         this.events.add(Event.DIG);
      }
   }

   public void leave() {
      this.meeting = 0.0;
      this.behind = LOST;
      this.chasing = 0.0;
      this.events.clear();
   }

   /** The player does not wait to be frightened. */
   public void skip() {
      this.meeting = 0.0;
   }

   /** Something threw it back. */
   public void shake() {
      this.chasing = 0.0;
      this.behind = Math.max(this.behind, 8.0);
   }

   /** Seconds since the meeting began, or less than 0. */
   double met() {
      return this.meeting > 0.0 ? this.all - this.meeting : -1.0;
   }

   /** Seconds since the player got the fright, or less than 0. */
   public double fright() {
      return this.meeting > 0.0 ? this.all - this.meeting - (this.all == MEETING ? RISEN : 0.05) : -1.0;
   }

   boolean there() {
      return this.behind < LOST - 0.5;
   }

   double behind() {
      return this.behind;
   }

   double x() {
      return this.x;
   }

   double y() {
      return this.y;
   }

   /** 1 when it is right behind the player, 0 when it is far. */
   public float near() {
      return this.there() ? (float)Math.max(0.0, Math.min(1.0, (8.0 - this.behind) / 4.5)) : 0.0F;
   }

   /** 1 at a heartbeat, soon less. */
   float beat() {
      return (float)Math.exp(-this.beat * 5.0);
   }

   /** @param fall seconds since the crash, or less than 0 */
   public void advance(Run run, double fall, double dt) {
      this.time += dt;
      if (this.meeting > 0.0) {
         this.meeting = Math.max(0.0, this.meeting - dt);
         double t = this.all - this.meeting;
         if (!this.roared && this.fright() >= 0.0) {
            this.roared = true;
            this.events.add(Event.ROAR);
         }

         this.x = run.x + (this.all == MEETING ? 0.35 : 1.0);
         this.meet(this.all == MEETING ? t : t + RISEN);
         this.pulse(dt);
         return;
      }

      if (fall >= 0.0) {
         this.caught(run, fall, dt);
         return;
      }

      if (run.sinceBump < this.wasBump && run.sinceBump < 1.0) {
         this.chasing = 3.6;
         this.behind = Math.min(this.behind, 7.5);
      }

      this.wasBump = run.sinceBump;
      this.chasing -= dt;
      if (run.flying()) {
         this.chasing = 0.0;
      }

      if (this.chasing > 0.0) {
         this.behind += (CLOSE - this.behind) * Math.min(1.0, dt * 3.2);
      } else {
         this.behind = Math.min(LOST, this.behind + dt * (run.flying() ? 9.0 : 3.4));
      }

      if (this.there()) {
         this.follow(run, dt);
         this.run(run, dt);
         this.pulse(dt);
      }
   }

   private void follow(Run run, double dt) {
      // A little to one side, or it would hide the player.
      if (Math.abs(run.x) > 1.0) {
         this.side = run.x > 0.0 ? -1.0 : 1.0;
      }

      this.x += (run.x + this.side * 1.0 - this.x) * Math.min(1.0, dt * 6.0);
      double ground = run.ground(this.x, run.z - this.behind);
      this.y += (ground - this.y) * Math.min(1.0, dt * 14.0);
   }

   private void pulse(double dt) {
      this.beat += dt;
      if (this.beat > 0.62 + (1.0 - this.near()) * 0.5) {
         this.beat = 0.0;
         if (this.near() > 0.2F) {
            this.events.add(Event.BEAT);
         }
      }
   }

   // ------------------------------------------------------------ how it moves

   private static double smooth(double t) {
      double k = Math.max(0.0, Math.min(1.0, t));
      return k * k * (3.0 - 2.0 * k);
   }

   /** Out of the ground, hands first, and then the roar. */
   private void meet(double t) {
      double up = smooth((t - 0.12) / 0.95);
      double pull = Math.sin(Math.min(1.0, Math.max(0.0, t / 1.05)) * Math.PI);
      double roar = smooth((t - RISEN) / 0.22) * (1.0 - smooth((t - RISEN - 0.95) / 0.3));
      double shiver = Math.sin(this.time * 55.0);
      this.bob = (float)(-58.0 * (1.0 - up) + shiver * 0.5 * pull);
      this.turn = 0.0F;
      this.sway = (float)(Math.sin(t * 9.0) * 0.09 * pull);
      this.lean = (float)(0.28 * pull - 0.3 * roar + 0.12);
      this.head = (float)(0.25 * (1.0 - up) - 0.42 * roar);
      this.look = (float)(shiver * 0.05 * roar);
      this.shake = (float)(shiver * 0.9 * roar);
      this.tendrils = (float)(0.25 * Math.sin(this.time * 24.0) * (0.3 + roar));
      this.out = (float)(0.12 + 0.75 * roar + 0.25 * pull);
      double reach = -2.7 * (1.0 - smooth((t - 0.45) / 0.6)) - 0.35 * roar;
      this.armR = (float)(reach + shiver * 0.03 * roar);
      this.armL = (float)(reach * 0.92 - shiver * 0.03 * roar);
      this.legR = 0.0F;
      this.legL = 0.0F;
   }

   private void run(Run run, double dt) {
      double was = Math.floor(this.stride / Math.PI);
      this.stride += dt * (8.0 + Run.speed(run.z) * 0.22);
      if (Math.floor(this.stride / Math.PI) != was && this.near() > 0.05F) {
         this.events.add(Event.STEP);
      }

      double s = Math.sin(this.stride);
      this.stand(dt, Math.abs(s) * 2.2, Math.cos(this.stride) * 0.12, 0.42 + Math.abs(s) * 0.05, -0.36, 0.2, s * 0.95 - 0.25, -s * 0.95 - 0.25, -s * 1.05, s * 1.05);
   }

   /** From how it stands now to how it should, quickly but not at once. */
   private void stand(double dt, double bob, double sway, double lean, double head, double out, double armR, double armL, double legR, double legL) {
      float k = (float)(1.0 - Math.exp(-dt * 16.0));
      this.bob += ((float)bob - this.bob) * k;
      this.sway += ((float)sway - this.sway) * k;
      this.lean += ((float)lean - this.lean) * k;
      this.head += ((float)head - this.head) * k;
      this.out += ((float)out - this.out) * k;
      this.armR += ((float)armR - this.armR) * k;
      this.armL += ((float)armL - this.armL) * k;
      this.legR += ((float)legR - this.legR) * k;
      this.legL += ((float)legL - this.legL) * k;
      this.look *= 1.0F - k;
      this.shake *= 1.0F - k;
      this.tendrils = (float)(0.16 * Math.sin(this.time * 11.0));
   }

   /** Runs up to the player on the ground, strikes, and stands over them. */
   private void caught(Run run, double fall, double dt) {
      if (fall < 0.05) {
         this.behind = Math.min(this.behind, 7.0);
      }

      this.x += (run.x + (run.x > 1.0 ? -1.15 : 1.15) - this.x) * Math.min(1.0, dt * 7.0);
      this.y += (run.ground(this.x, run.z - 1.4) - this.y) * Math.min(1.0, dt * 14.0);
      double was = this.behind;
      this.behind += (1.75 - this.behind) * Math.min(1.0, dt * 6.5);
      if (was - this.behind > dt * 1.5) {
         this.run(run, dt);
      } else if (fall < 1.0) {
         double k = Math.min(1.0, (fall - 0.5) / 0.22);
         if (!this.hit && k > 0.8) {
            this.hit = true;
            this.events.add(Event.HIT);
         }

         double arm = k < 0.55 ? -2.7 : -0.55;
         this.stand(dt * 1.6, 0.0, 0.0, k < 0.55 ? -0.1 : 0.62, -0.2, 0.1, arm, arm, -0.2, 0.25);
      } else {
         double breath = Math.sin(this.time * 2.4);
         this.stand(dt * 0.5, 0.0, 0.0, 0.3 + breath * 0.05, 0.12 - breath * 0.04, 0.16, -0.12 + breath * 0.05, -0.12 - breath * 0.05, 0.0, 0.0);
      }

      this.pulse(dt);
   }
}
