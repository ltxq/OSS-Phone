package dev.ossphone.rush;

/** The player's own body, made from their skin: head, body, arms and legs with the outer layer. */
final class Runner extends Joints {
   /** From the hips to the neck. */
   private static final float NECK = 12.0F;
   private static final float FOLDED = 0.26F;
   private float[] lower;

   /** The hands of who was drawn last: from the lower arm to the world, in dots. */
   final float[][] hands = new float[2][];

   Runner(Raster r) {
      super(r);
   }

   // ------------------------------------------------------------ the body

   /** @param wings the picture of the elytra, or null; spread: 0 folded on the back, 1 wide open; flap: radians */
   void draw(Tex skin, boolean slim, float x, float y, float z, Pose pose, Tex wings, float spread, float flap) {
      this.x = x;
      this.y = y;
      this.z = z;
      float[] p = pose.v;
      float[] hips = then(shift(0.0F, p[Pose.HIPS], p[Pose.AHEAD]), then(yaw(p[Pose.TURN]), then(roll(p[Pose.BANK]), pitch(p[Pose.PITCH]))));
      float[] chest = then(hips, then(pitch(p[Pose.LEAN]), yaw(p[Pose.TWIST])));
      int arm = slim ? 3 : 4;
      this.at = then(chest, then(shift(0.0F, NECK, 0.0F), then(yaw(p[Pose.LOOK]), pitch(p[Pose.HEAD]))));
      this.box(skin, 0, 0, 8, 8, 8, -4.0F, 0.0F, 0.0F, 0.0F);
      this.box(skin, 32, 0, 8, 8, 8, -4.0F, 0.0F, 0.5F, 0.0F);
      this.at = chest;
      this.box(skin, 16, 16, 8, 12, 4, -4.0F, 0.0F, 0.0F, 0.0F);
      this.box(skin, 16, 32, 8, 12, 4, -4.0F, 0.0F, 0.25F, 0.0F);
      // The player's right is to the right of somebody behind them. Arms hang from just inside the shoulder.
      this.at = then(chest, then(shift(5.0F, NECK - 2.0F, 0.0F), then(roll(p[Pose.OUT_R]), pitch(p[Pose.ARM_R]))));
      this.limb(skin, 40, 16, 40, 32, arm, -1.0F, 2.0F, 0.25F, p[Pose.ELBOW_R]);
      this.hands[0] = this.lower;
      this.at = then(chest, then(shift(-5.0F, NECK - 2.0F, 0.0F), then(roll(-p[Pose.OUT_L]), pitch(p[Pose.ARM_L]))));
      this.limb(skin, 32, 48, 48, 48, arm, 1.0F - arm, 2.0F, 0.25F, p[Pose.ELBOW_L]);
      this.hands[1] = this.lower;
      this.at = then(hips, then(shift(2.0F, 0.0F, 0.0F), pitch(p[Pose.LEG_R])));
      this.limb(skin, 0, 16, 0, 32, 4, -2.0F, 0.0F, 0.24F, p[Pose.KNEE_R]);
      this.at = then(hips, then(shift(-2.0F, 0.0F, 0.0F), pitch(p[Pose.LEG_L])));
      this.limb(skin, 16, 48, 0, 48, 4, -2.0F, 0.0F, 0.24F, p[Pose.KNEE_L]);
      if (wings != null) {
         this.pictureH = 32.0F;
         // Like the game's own: each wing hangs from a shoulder, sunk a little into the back, and turns outwards there.
         float out = FOLDED + (1.38F - FOLDED) * spread + flap * spread;
         for (int side = -1; side <= 1; side += 2) {
            this.at = then(chest, then(shift(side * 5.0F, NECK, -1.6F), then(roll(side * out), pitch(FOLDED + 0.09F * spread))));
            this.mirror = side > 0;
            this.box(wings, 22, 0, 10, 20, 2, side < 0 ? 0.0F : -10.0F, -20.0F, 1.0F, -1.0F);
         }

         this.mirror = false;
         this.pictureH = 64.0F;
      }
   }

   /** An arm or a leg with its outer layer, bent in the middle. The lower half reaches up into the joint, so it never gapes. */
   private void limb(Tex skin, int tu, int tv, int overU, int overV, int w, float x0, float top, float grow, float bend) {
      float[] upper = this.at;
      float joint = top - 6.0F;
      this.part(skin, tu, tv, w, 6, 4, x0, joint, 0.0F, 0.0F, 0, 12);
      this.part(skin, overU, overV, w, 6, 4, x0, joint, grow, 0.0F, 0, 12);
      this.at = then(upper, then(shift(0.0F, joint, 0.0F), then(pitch(bend), shift(0.0F, -joint, 0.0F))));
      this.part(skin, tu, tv, w, 8, 4, x0, top - 12.0F, 0.0F, 0.0F, 4, 12);
      this.part(skin, overU, overV, w, 8, 4, x0, top - 12.0F, grow, 0.0F, 4, 12);
      this.lower = this.at;
      this.at = upper;
   }

}
