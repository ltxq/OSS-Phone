package dev.ossphone.rush;

/**
 * How the body is held. Angles are radians; turning forward (the top goes ahead) is positive, so a leg or an arm that
 * swings ahead has a negative angle. Sizes are dots of the skin, 16 to a block before the body is scaled.
 */
final class Pose {
   /** Height of the hips over the ground, and the whole body turned about them: over forward, to the side, around. */
   static final int HIPS = 0;
   static final int PITCH = 1;
   static final int BANK = 2;
   static final int TURN = 3;
   /** The upper body on the hips. */
   static final int LEAN = 4;
   static final int TWIST = 5;
   static final int HEAD = 6;
   static final int LOOK = 7;
   static final int ARM_R = 8;
   static final int ARM_L = 9;
   /** Arms away from the body. */
   static final int OUT_R = 10;
   static final int OUT_L = 11;
   static final int LEG_R = 12;
   static final int LEG_L = 13;
   /** Shifted ahead. */
   static final int AHEAD = 14;
   /** Bent joints: a knee bends back (positive), an elbow ahead (negative). */
   static final int KNEE_R = 15;
   static final int KNEE_L = 16;
   static final int ELBOW_R = 17;
   static final int ELBOW_L = 18;
   static final int COUNT = 19;
   final float[] v = new float[COUNT];

   Pose() {
      this.v[HIPS] = 12.0F;
   }

   Pose set(int what, double value) {
      this.v[what] = (float)value;
      return this;
   }
}
