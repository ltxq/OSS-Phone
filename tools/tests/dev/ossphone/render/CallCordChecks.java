package dev.ossphone.render;

import dev.ossphone.headphones.Cord;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** The headphones' cord in the picture of a video call hangs down, however the lens is held and wherever the player faces. */
public final class CallCordChecks {
   private static boolean bad;

   private static void check(String what, boolean ok) {
      System.out.println((ok ? "PASS " : "FAIL ") + what);
      bad |= !ok;
   }

   /** The steps of SelfieCam, then those of the game for a standing player that faces {@code yaw}, then HeadRender's root. */
   private static Matrix3f root(SelfieAngle a, float yaw, boolean call) {
      Matrix4f m = new Matrix4f();
      if (call) {
         m.translate(0.0F, 0.0F, -a.distance()).rotateX(-(float)Math.toRadians(a.up())).rotateY((float)Math.toRadians(a.side())).scale(1.0F, 1.0F, -1.0F).translate(0.0F, SelfieAngle.NECK, 0.0F).rotateZ((float)Math.PI);
      }

      m.rotateY((float)Math.toRadians(180.0F - yaw)).scale(-1.0F, -1.0F, 1.0F).scale(0.9375F).translate(0.0F, -1.501F, 0.0F).scale(1.0F / 16.0F).scale(1.0F, -1.0F, -1.0F);
      Matrix3f r = m.get3x3(new Matrix3f());
      return r.scale(1.0F / (float)Math.cbrt(Math.abs(r.determinant())));
   }

   private static double joint(Vector3f down) {
      Cord.Room r = new Cord.Room();
      r.part[Cord.HEAD].translation(0, 0, 0);
      r.part[Cord.ARM_R].translation(-5, -2, 0);
      r.part[Cord.ARM_L].translation(5, -2, 0);
      r.part[Cord.LEG_R].translation(-2, -12, 0);
      r.part[Cord.LEG_L].translation(2, -12, 0);
      double[] ends = {4.3, 2, 0, -4.3, 2, 0, -3, -4, 11};
      System.arraycopy(ends, 0, r.ends, 0, 9);
      r.down.set(down);
      Cord c = new Cord();
      for (int i = 0; i < 240; i++) {
         c.swing(r, 1.0 / 60.0);
      }

      return c.pt[Cord.CHAIN[2][0] * 3 + 1];
   }

   public static void main(String[] args) {
      boolean same = true;
      for (float up : new float[]{-15, 0, 15, 40}) {
         for (float side : new float[]{-35, 0, 20}) {
            for (float yaw : new float[]{0, 77, 180, -130}) {
               SelfieAngle a = new SelfieAngle(up, side, 1.65F, 62.0F);
               same &= a.world(root(a, 180.0F, true), yaw).equals(root(a, yaw, false), 1.0E-4F);
            }
         }
      }

      check("before the lens the player is turned as in the world", same);
      SelfieAngle a = SelfieAngle.USUAL;
      Vector3f was = root(a, 180.0F, true).transpose().transform(new Vector3f(0, -1, 0));
      Vector3f now = a.world(root(a, 180.0F, true), 33.0F).transpose().transform(new Vector3f(0, -1, 0));
      System.out.printf("down was %.2f and is %.2f; the joint is at %.1f, it was at %.1f%n", was.y, now.y, joint(now), joint(was));
      check("down is down", now.y < -0.999F && was.y > 0.9F);
      check("the joint hangs below the chin, not beside the face", joint(now) < -3.0 && joint(was) > joint(now) + 3.0);
      System.exit(bad ? 1 : 0);
   }
}
