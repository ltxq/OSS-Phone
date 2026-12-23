package dev.ossphone.rush;

/**
 * How the body is held. Angles are radians; turning forward (the top goes ahead) is positive, so a leg or an arm that
 * swings ahead has a negative angle. Sizes are dots of the skin, 16 to a block before the body is scaled.
 */
public final class Pose {
   /** Height of the hips over the ground, and the whole body turned about them: over forward, to the side, around. */
   public static final int HIPS = 0;
   public static final int PITCH = 1;
   public static final int BANK = 2;
   public static final int TURN = 3;
   /** The upper body on the hips. */
   public static final int LEAN = 4;
   public static final int TWIST = 5;
   public static final int HEAD = 6;
   public static final int LOOK = 7;
   public static final int ARM_R = 8;
   public static final int ARM_L = 9;
   /** Arms away from the body. */
   public static final int OUT_R = 10;
   public static final int OUT_L = 11;
   public static final int LEG_R = 12;
   public static final int LEG_L = 13;
   /** Shifted ahead. */
   public static final int AHEAD = 14;
   /** Bent joints: a knee bends back (positive), an elbow ahead (negative). */
   public static final int KNEE_R = 15;
   public static final int KNEE_L = 16;
   public static final int ELBOW_R = 17;
   public static final int ELBOW_L = 18;
   public static final int COUNT = 19;
   public final float[] v = new float[COUNT];

   public Pose() {
      this.v[HIPS] = 12.0F;
   }

   public Pose set(int what, double value) {
      this.v[what] = (float)value;
      return this;
   }

   /** Goes over into another pose, 0 to 1. */
   public Pose towards(Pose other, double t) {
      float k = (float)Math.max(0.0, Math.min(1.0, t));
      Pose p = new Pose();
      for (int i = 0; i < COUNT; i++) {
         p.v[i] = this.v[i] + (other.v[i] - this.v[i]) * k;
      }

      return p;
   }
}
