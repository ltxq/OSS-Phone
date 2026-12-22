package dev.ossphone.rush;

/** Moves the body: a pose for everything the player does, one flowing into the next instead of jumping. */
final class Mover {
   private static final int IDLE = 0;
   private static final int RUN = 1;
   private static final int AIR = 2;
   private static final int SLIDE = 3;
   private static final int FLY = 4;
   private static final int FALL = 5;
   private static final int FRIGHT = 6;
   private final float[] share = new float[7];
   /** The elytra: 0 folded, 1 wide open. */
   float spread;
   private Run run;
   private boolean wasGrounded;
   private float landed;
   private float bank;
   private float turn;

   /** @param fall seconds since the crash, fright: since something frightened them; or less than 0 */
   Pose move(Run run, float fall, double fright, double now, double dt) {
      int doing = fall >= 0.0F ? FALL : (fright >= 0.0 ? FRIGHT : run.time == 0.0 ? IDLE : (run.flying() ? FLY : (run.sliding > 0.0 ? SLIDE : (run.grounded() ? RUN : AIR))));
      if (run != this.run) {
         this.run = run;
         this.landed = 0.0F;
         this.spread = 0.0F;
         this.bank = 0.0F;
         this.turn = 0.0F;
         // From standing at the start into the first steps: that flows too.
         if (doing != RUN && doing != FRIGHT || this.share[IDLE] + this.share[FRIGHT] < 0.5F) {
            java.util.Arrays.fill(this.share, 0.0F);
            this.share[doing] = 1.0F;
         }
      }

      if (run.grounded() && !this.wasGrounded && doing == RUN) {
         this.landed = 1.0F;
      }

      this.wasGrounded = run.grounded();
      this.spread += ((run.flying() && run.left(Power.ELYTRA) > 0.04F ? 1.0F : 0.0F) - this.spread) * (float)(1.0 - Math.exp(-dt * 9.0));
      this.landed *= (float)Math.exp(-dt * 11.0);
      // Quick into a jump or a slide, softer out of them.
      float k = (float)(1.0 - Math.exp(-dt * (doing == SLIDE ? 24.0 : (doing == AIR || doing == FALL || doing == FRIGHT ? 20.0 : (doing == FLY ? 7.0 : 13.0)))));
      for (int i = 0; i < this.share.length; i++) {
         this.share[i] += ((i == doing ? 1.0F : 0.0F) - this.share[i]) * k;
      }

      float aside = fall >= 0.0F ? 0.0F : (float)Math.max(-1.0, Math.min(1.0, (run.lane * Run.LANE - run.x) / 1.2));
      float s = (float)(1.0 - Math.exp(-dt * 17.0));
      this.bank += (-aside * (doing == FLY ? 0.6F : 0.24F) - this.bank) * s;
      this.turn += (aside * 0.38F - this.turn) * s;

      Pose out = new Pose();
      out.v[Pose.HIPS] = 0.0F;
      for (int i = 0; i < this.share.length; i++) {
         if (this.share[i] > 0.002F) {
            Pose p = switch (i) {
               case IDLE -> idle(now);
               case RUN -> this.running();
               case AIR -> this.air();
               case SLIDE -> sliding(now);
               case FLY -> flying(now);
               case FRIGHT -> frightened(Math.max(0.0, fright));
               default -> falling(Math.max(0.0F, fall));
            };
            for (int n = 0; n < Pose.COUNT; n++) {
               out.v[n] += p.v[n] * this.share[i];
            }
         }
      }

      out.v[Pose.BANK] += this.bank;
      out.v[Pose.TURN] += this.turn;
      return out;
   }

   /** Stands and breathes, looks around, and waves now and then. */
   private static Pose idle(double now) {
      double breath = Math.sin(now * 2.0);
      double t = now % 6.0;
      double wave = t < 2.2 ? Math.min(1.0, Math.min(t, 2.2 - t) * 4.0) : 0.0;
      wave = wave * wave * (3.0 - 2.0 * wave);
      return new Pose().set(Pose.OUT_R, 0.07 + breath * 0.025 + wave * (2.2 + Math.sin(now * 13.0) * 0.28)).set(Pose.OUT_L, 0.07 + breath * 0.025).set(Pose.ARM_R, breath * 0.03)
         .set(Pose.ARM_L, -breath * 0.03).set(Pose.LOOK, Math.sin(now * 0.8) * 0.22).set(Pose.HEAD, breath * 0.02).set(Pose.BANK, -wave * 0.03).set(Pose.ELBOW_R, -0.14 * (1.0 - wave)).set(Pose.ELBOW_L, -0.14);
   }

   /** A start and a hop with the arms thrown up, a look over the shoulder, and down for the first step. */
   private static Pose frightened(double t) {
      double hop = t < 0.42 ? Math.sin(t / 0.42 * Math.PI) : 0.0;
      double up = Math.min(1.0, t / 0.09) * (1.0 - step((t - 0.5) / 0.35));
      double back = step((t - 0.22) / 0.16) * (1.0 - step((t - 0.85) / 0.25));
      double go = step((t - 0.95) / 0.3);
      double shiver = Math.sin(t * 60.0) * 0.06 * (1.0 - go);
      return new Pose().set(Pose.HIPS, 12.0 + hop * 6.5 - go * 1.6).set(Pose.LEAN, -0.16 * up + 0.42 * go).set(Pose.HEAD, -0.14 * up - 0.3 * go).set(Pose.LOOK, back * 1.15 + shiver)
         .set(Pose.TWIST, back * 0.55).set(Pose.ARM_R, -0.5 * up + shiver * 2.0 - go * 0.9).set(Pose.ARM_L, -0.5 * up - shiver * 2.0 + go * 0.8).set(Pose.OUT_R, 0.15 + up * 1.5).set(Pose.OUT_L, 0.15 + up * 1.5)
         .set(Pose.ELBOW_R, -0.5 - up * 0.7 - go * 0.8).set(Pose.ELBOW_L, -0.5 - up * 0.7 - go * 0.8).set(Pose.LEG_R, -hop * 0.35 + go * 0.55).set(Pose.LEG_L, hop * 0.3 - go * 0.7).set(Pose.KNEE_R, 0.15 + hop * 0.6 + go * 0.35).set(Pose.KNEE_L, 0.15 + hop * 0.5 + go * 0.75);
   }

   private static double step(double t) {
      double k = Math.max(0.0, Math.min(1.0, t));
      return k * k * (3.0 - 2.0 * k);
   }

   private Pose running() {
      double s = Math.sin(this.run.stride);
      double fast = (Run.speed(this.run.z) - 10.0) / 11.0;
      double wide = 0.88 + fast * 0.18;
      // The leg that comes forward is folded, and stretches before it lands.
      double kneeR = Math.max(0.0, Math.cos(this.run.stride + 0.45));
      double kneeL = Math.max(0.0, -Math.cos(this.run.stride + 0.45));
      double soft = 0.16 + this.landed * 0.5;
      double lean = 0.17 + fast * 0.08 + this.landed * 0.16;
      // Highest when the legs are apart: between two steps nobody touches the ground.
      return new Pose().set(Pose.HIPS, 11.6 + Math.abs(s) * 1.5 - this.landed * 1.8).set(Pose.LEAN, lean).set(Pose.HEAD, -lean * 0.75).set(Pose.TWIST, s * 0.16).set(Pose.LOOK, -s * 0.16)
         .set(Pose.LEG_R, -s * wide - this.landed * 0.3 - kneeR * 0.25).set(Pose.LEG_L, s * wide - this.landed * 0.3 - kneeL * 0.25)
         .set(Pose.KNEE_R, soft + kneeR * 1.5).set(Pose.KNEE_L, soft + kneeL * 1.5).set(Pose.ELBOW_R, -1.35 + s * 0.3).set(Pose.ELBOW_L, -1.35 - s * 0.3).set(Pose.ARM_R, s * wide * 0.95 - 0.12).set(Pose.ARM_L, -s * wide * 0.95 - 0.12).set(Pose.OUT_R, 0.17).set(Pose.OUT_L, 0.17)
         .set(Pose.BANK, Math.cos(this.run.stride) * 0.025);
   }

   /** Up with a stretched step and the arms thrown up; down with the arms out and the legs coming together. */
   private Pose air() {
      double up = Math.max(-1.0, Math.min(1.0, this.run.rising() / 9.0));
      double open = 0.65 + up * 0.35;
      boolean right = ((int)Math.floor(this.run.stride / Math.PI) & 1) == 0;
      return new Pose().set(right ? Pose.LEG_R : Pose.LEG_L, -1.15 * open).set(right ? Pose.LEG_L : Pose.LEG_R, 0.6 * open).set(right ? Pose.ARM_L : Pose.ARM_R, -1.1 - up * 0.5)
         .set(right ? Pose.ARM_R : Pose.ARM_L, 0.35 + up * 0.25).set(Pose.OUT_R, 0.55 - up * 0.3).set(Pose.OUT_L, 0.55 - up * 0.3).set(Pose.LEAN, 0.14 - up * 0.1).set(Pose.HEAD, -up * 0.12)
         .set(right ? Pose.KNEE_R : Pose.KNEE_L, 1.25 * open).set(right ? Pose.KNEE_L : Pose.KNEE_R, 0.75 * open).set(Pose.ELBOW_R, -0.55).set(Pose.ELBOW_L, -0.55);
   }

   /** On the seat of the trousers, feet first. */
   private static Pose sliding(double now) {
      double shake = Math.sin(now * 40.0) * 0.02;
      return new Pose().set(Pose.HIPS, 2.3).set(Pose.LEAN, -0.72 + shake).set(Pose.HEAD, 0.5).set(Pose.LEG_R, -1.5).set(Pose.LEG_L, -1.32).set(Pose.ARM_R, 0.55).set(Pose.ARM_L, -0.75 + shake)
         .set(Pose.OUT_R, 0.45).set(Pose.OUT_L, 0.3).set(Pose.TWIST, 0.12)
         .set(Pose.KNEE_R, 0.08).set(Pose.KNEE_L, 0.4).set(Pose.ELBOW_R, -0.3).set(Pose.ELBOW_L, -0.7);
   }

   private static Pose flying(double now) {
      double sway = Math.sin(now * 3.0);
      return new Pose().set(Pose.HIPS, 13.0 + sway * 0.8).set(Pose.PITCH, 1.3 + sway * 0.03).set(Pose.HEAD, -0.95).set(Pose.ARM_R, 0.1).set(Pose.ARM_L, 0.1).set(Pose.OUT_R, 0.3).set(Pose.OUT_L, 0.3)
         .set(Pose.LEG_R, 0.08 + Math.sin(now * 7.0) * 0.07).set(Pose.LEG_L, 0.08 - Math.sin(now * 7.0) * 0.07)
         .set(Pose.KNEE_R, 0.14 - Math.sin(now * 7.0) * 0.1).set(Pose.KNEE_L, 0.14 + Math.sin(now * 7.0) * 0.1).set(Pose.ELBOW_R, -0.12).set(Pose.ELBOW_L, -0.12);
   }

   /** Thrown back, onto the back, with a small bounce. */
   private static Pose falling(float t) {
      double p = Math.min(1.0, t / 0.42);
      double down = p * p;
      double bounce = t > 0.42 && t < 0.72 ? Math.sin((t - 0.42) / 0.3 * Math.PI) : 0.0;
      return new Pose().set(Pose.HIPS, 12.0 + Math.sin(p * Math.PI) * 5.0 - 9.8 * down + bounce * 1.6).set(Pose.PITCH, -1.52 * p).set(Pose.AHEAD, -16.0 * (1.0 - (1.0 - p) * (1.0 - p)))
         .set(Pose.ARM_R, -1.3 * (1.0 - down)).set(Pose.ARM_L, -1.3 * (1.0 - down)).set(Pose.OUT_R, 0.3 + down * 0.95).set(Pose.OUT_L, 0.3 + down * 0.8)
         .set(Pose.LEG_R, -0.75 * (1.0 - down) - bounce * 0.25).set(Pose.LEG_L, -0.5 * (1.0 - down) - bounce * 0.15).set(Pose.HEAD, 0.35 * (1.0 - down)).set(Pose.LOOK, down * 0.3)
         .set(Pose.KNEE_R, 0.5 * (1.0 - down) + down * 0.12).set(Pose.KNEE_L, 0.7 * (1.0 - down) + bounce * 0.2).set(Pose.ELBOW_R, -0.5 * (1.0 - down)).set(Pose.ELBOW_L, -0.5 * (1.0 - down) - down * 0.25);
   }
}
