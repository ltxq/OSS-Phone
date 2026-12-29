package dev.ossphone.render;

import dev.ossphone.headphones.HeadLook;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Pose;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * How a player takes the phone from where they wear it and puts it back, as seen from outside: they lean over to it, a hand
 * goes there, and it comes up in front of the chest. A hand cannot reach what is on its own arm or at the other hip: there
 * the other hand takes the phone and passes it on. The player's own view knows nothing of this.
 */
final class Reach {
   /** Where the game's model bends. */
   private static final Vector3f HIP = new Vector3f(0.0F, 12.0F, 0.0F);
   private static final float ARM = 10.0F;
   /** The shoulder gives no more than this. */
   private static final float GIVES = 2.2F;

   /**
    * One way to take it. Angles in radians, all of them for a phone on the player's left.
    *
    * @param roll to the side where it is
    * @param bend forward
    * @param twist the shoulder of the hand that takes it goes ahead, or back if less than 0
    * @param yaw the head to that side
    * @param pitch the head down
    * @param wide how far the arm goes round on the outside
    * @param round how far it goes round in front
    * @param leg how far that leg comes up to meet the hand
    */
   private record Way(float roll, float bend, float twist, float yaw, float pitch, float wide, float round, float leg) {
   }

   private static final Way SHOULDER = new Way(0.13F, 0.06F, 0.34F, 0.75F, 0.42F, 0.0F, 0.55F, 0.0F);
   private static final Way CHEST = new Way(0.0F, 0.1F, 0.16F, 0.1F, 0.6F, 0.1F, 0.4F, 0.0F);
   private static final Way BELT = new Way(0.05F, 0.2F, 0.12F, 0.15F, 0.72F, 0.15F, 0.3F, 0.0F);
   private static final Way SIDE = new Way(0.24F, 0.1F, -0.12F, 0.6F, 0.55F, 0.4F, 0.0F, 0.0F);
   private static final Way LEG = new Way(0.33F, 0.34F, 0.1F, 0.5F, 0.7F, 0.35F, 0.15F, 0.5F);
   private static final Way BACK = new Way(0.1F, 0.24F, -0.42F, 0.7F, 0.15F, 0.85F, 0.0F, 0.0F);
   private static final Way SEAT = new Way(0.2F, 0.3F, -0.34F, 0.75F, 0.4F, 0.7F, 0.0F, 0.0F);

   /** When what happens, from 0 to 1. */
   private record Beat(float seconds, float lean, float there, float grab, float up, float inHand) {
   }

   private static final Beat ONE = new Beat(0.95F, 0.36F, 0.4F, 0.46F, 0.97F, 0.8F);
   private static final Beat TWO = new Beat(1.25F, 0.28F, 0.31F, 0.36F, 0.62F, 0.78F);

   private Reach() {
   }

   private static Way way(HeadLook.Place p) {
      if (p.spot.startsWith("arm")) {
         return SHOULDER;
      }

      boolean leg = p.y < -14.5F && !(p.spot.equals("right") || p.spot.equals("left")) || p.y < -16.0F;
      return switch (p.spot) {
         case "front" -> leg ? LEG : p.y < -9.5F ? BELT : p.y > -5.0F ? SHOULDER : CHEST;
         case "back" -> p.y < -11.0F ? SEAT : BACK;
         default -> leg ? LEG : SIDE;
      };
   }

   /** Which side it is on: 1 the player's left, -1 their right, 0 in the middle. */
   private static float where(HeadLook.Place p) {
      return switch (p.spot) {
         case "left", "armL" -> 1.0F;
         case "right", "armR" -> -1.0F;
         default -> Math.abs(p.x) < 0.8F ? 0.0F : Math.signum(p.x);
      };
   }

   /** The hand that takes it, 1 the left one. */
   private static float taker(HeadLook.Place p, boolean left) {
      float w = where(p);
      if (p.spot.startsWith("arm")) {
         return -w;
      }

      boolean front = p.spot.equals("front") && p.y > -9.5F;
      return w == 0.0F || front ? left ? 1.0F : -1.0F : w;
   }

   private static Beat beat(HeadLook.Place p, boolean left) {
      return taker(p, left) == (left ? 1.0F : -1.0F) ? ONE : TWO;
   }

   static float seconds(HeadLook.Place p, boolean left) {
      return beat(p, left).seconds;
   }

   /** It still lies on the clothes. */
   static boolean lies(HeadLook.Place p, boolean left, float t) {
      return t <= beat(p, left).grab;
   }

   /** It is in the hand that holds it, as when that hand is all the way up. */
   static boolean inHand(HeadLook.Place p, boolean left, float t) {
      return t >= beat(p, left).inHand;
   }

   /** How far it was turned and grew from as it lay to as it is held. */
   static float grown(HeadLook.Place p, boolean left, float t) {
      Beat b = beat(p, left);
      return Moves.ease(b.grab, b.inHand, t);
   }

   private static Quaternionf turn(ModelPart p) {
      return new Quaternionf().rotationZYX(p.zRot, p.yRot, p.xRot);
   }

   private static void turn(ModelPart p, Quaternionf q) {
      Vector3f e = q.normalize().getEulerAnglesZYX(new Vector3f());
      p.xRot = e.x;
      p.yRot = e.y;
      p.zRot = e.z;
   }

   static void bend(ModelPart p, Quaternionf by, boolean turned) {
      Vector3f o = by.transform(new Vector3f(p.x, p.y, p.z).sub(HIP)).add(HIP);
      p.x = o.x;
      p.y = o.y;
      p.z = o.z;
      if (turned) {
         turn(p, new Quaternionf(by).mul(turn(p)));
      }
   }

   private static float mix(float a, float b, float t) {
      return a + (b - a) * t;
   }

   /** An arm on its way: how it is turned, and how far the shoulder gives. */
   private record Aim(Quaternionf turn, Vector3f gives) {
   }

   /** Turns an arm so that its hand is at a place of the model. */
   private static Aim aim(ModelPart arm, float side, boolean slim, Vector3f to) {
      Vector3f off = new Vector3f((slim ? 0.5F : 1.0F) * side, 0.0F, 0.0F);
      Vector3f from = new Vector3f(to).sub(arm.x, arm.y, arm.z);
      Quaternionf q = new Quaternionf();
      for (int i = 0; i < 4; i++) {
         Vector3f d = new Vector3f(from).sub(q.transform(new Vector3f(off)));
         q.rotationTo(new Vector3f(0.0F, 1.0F, 0.0F), d.normalize());
      }

      Vector3f rest = new Vector3f(from).sub(q.transform(new Vector3f(off).add(0.0F, ARM, 0.0F)));
      if (rest.length() > GIVES) {
         rest.normalize(GIVES);
      }

      return new Aim(q, rest);
   }

   /** From one way an arm is turned to another, not through the body: round on the outside and in front. */
   private static Quaternionf swing(Quaternionf a, Quaternionf b, float t, float side, float wide, float round) {
      float s = (float)Math.sin(Math.PI * Math.max(0.0F, Math.min(1.0F, t)));
      return new Quaternionf().rotateX(-round * s).rotateZ(-wide * side * s).mul(new Quaternionf(a).slerp(b, t));
   }

   private static void put(ModelPart arm, Vector3f shoulder, Quaternionf q, Vector3f gives, float t) {
      turn(arm, new Quaternionf(q));
      arm.x = shoulder.x + gives.x * t;
      arm.y = shoulder.y + gives.y * t;
      arm.z = shoulder.z + gives.z * t;
   }

   /**
    * Poses the player's body.
    *
    * @param t 0 the phone is put away, 1 it is held in front of the chest
    * @param holds how the arm is turned that holds it there
    * @param deep how far in the clothes it lies until a hand is there
    * @return the phone's place counted from the hand that holds it, in pixels
    */
   static Matrix4f pose(HumanoidModel<?> model, AvatarRenderState state, HeadLook.Place p, boolean left, boolean sideways, boolean slim, float t, Quaternionf holds, float deep) {
      Way way = way(p);
      Beat b = beat(p, left);
      float where = where(p);
      float take = taker(p, left);
      float hold = left ? 1.0F : -1.0F;
      boolean both = take != hold;
      ModelPart taking = take > 0.0F ? model.leftArm : model.rightArm;
      ModelPart holding = left ? model.leftArm : model.rightArm;

      // The head first, then the body, and both back up before the phone is.
      float free = state.hasPose(Pose.SWIMMING) || state.hasPose(Pose.FALL_FLYING) || state.hasPose(Pose.SPIN_ATTACK) ? 0.0F : state.hasPose(Pose.CROUCHING) ? 0.4F : 1.0F;
      float lean = free * Moves.ease(0.0F, b.lean, t) * (1.0F - Moves.ease(b.grab + 0.02F, b.grab + 0.42F, t));
      float look = free * Moves.ease(0.0F, b.lean * 0.7F, t) * (1.0F - Moves.ease(b.grab, b.grab + 0.32F, t));
      float side = where == 0.0F ? take : where;
      model.head.yRot = mix(model.head.yRot, -way.yaw * side, look);
      model.head.xRot = mix(model.head.xRot, way.pitch, look);
      if (lean > 0.0F) {
         Quaternionf by = new Quaternionf().rotationZYX(way.roll * side * lean, way.twist * take * lean, way.bend * lean);
         bend(model.head, by, false);
         model.head.zRot += way.roll * side * lean * 0.3F;
         bend(model.body, by, true);
         bend(model.leftArm, by, true);
         bend(model.rightArm, by, true);
         ModelPart leg = side > 0.0F ? model.leftLeg : model.rightLeg;
         if (way.leg > 0.0F && leg.xRot > -1.0F) {
            leg.xRot = mix(leg.xRot, -way.leg, lean);
         }

         if (p.spot.startsWith("arm")) {
            // That arm turns what is on its outer side to the front, where the other hand can get at it.
            ModelPart worn = where > 0.0F ? model.leftArm : model.rightArm;
            turn(worn, turn(worn).rotateX(-0.3F * lean).rotateY(1.15F * where * lean));
         }
      }

      // Where a hand can take it: at the end or in the middle, whatever is an arm's length away.
      Matrix4f[] parts = HeadRender.parts(model);
      Matrix4f put = HeadRender.stowed(parts, state, p, slim).rotateY((float)Math.PI);
      Vector3f out = HeadRender.outward(parts, p);
      Vector3f shoulder = new Vector3f(taking.x, taking.y, taking.z);
      Vector3f grip = null;
      float best = Float.MAX_VALUE;
      for (int i = -2; i <= 2; i++) {
         Vector3f g = HeadRender.at(put, 0.0F, 0.0F, i).fma(1.3F, out);
         g.set(g.x, -g.y, -g.z);
         float off = Math.abs(g.distance(shoulder) - ARM) + 0.15F * Math.abs(i);
         if (off < best) {
            best = off;
            grip = g;
         }
      }

      Aim there = aim(taking, take, slim, grip);
      Quaternionf rest = turn(taking);
      Quaternionf rests = turn(holding);
      Vector3f holder = new Vector3f(holding.x, holding.y, holding.z);
      put(taking, shoulder, there.turn, there.gives, 1.0F);
      // Out of the pocket under that hand.
      out.mul(-deep * (1.0F - Moves.ease(b.grab, b.grab + 0.12F, t)));
      Matrix4f from = HeadRender.hand(taking, take > 0.0F, slim).invert().mul(new Matrix4f().translation(out).mul(put));

      float r = Moves.ease(0.03F, b.there, t);
      float k = grown(p, left, t);
      // It goes a little too far, and settles.
      float m = Moves.ease(b.grab + 0.02F, b.up, t) + 0.05F * (float)Math.sin(Math.PI * Moves.ease(b.up - 0.17F, 1.0F, t));
      Quaternionf taken = t < b.grab + 0.02F ? swing(rest, there.turn, r, take, way.wide * 0.5F, way.round * 0.6F) : null;
      Matrix4f phone;
      if (!both) {
         put(holding, holder, taken != null ? taken : swing(there.turn, holds, m, take, way.wide, way.round), there.gives, r * (1.0F - Math.min(1.0F, m)));
         Matrix4f h = HeadRender.hand(holding, left, slim);
         if (lies(p, left, t)) {
            phone = new Matrix4f(h).invert().mul(put);
         } else {
            phone = HeadRender.between(from, HeadRender.held(left, sideways), k);
         }

         return phone;
      }

      // The hand that will hold it comes up meanwhile, and takes it from the other one in front of the chest.
      float up = Moves.ease(b.grab - 0.06F, b.up + 0.04F, t);
      put(holding, holder, swing(rests, holds, up, hold, 0.12F, 0.0F), new Vector3f(), 0.0F);
      Matrix4f h = HeadRender.hand(holding, left, slim);
      Matrix4f in = HeadRender.held(left, sideways);
      put(holding, holder, holds, new Vector3f(), 0.0F);
      Matrix4f meets = HeadRender.hand(holding, left, slim).mul(in);
      put(holding, holder, swing(rests, holds, up, hold, 0.12F, 0.0F), new Vector3f(), 0.0F);
      Vector3f at = meets.getTranslation(new Vector3f());
      Aim pass = aim(at(taking, shoulder), take, slim, new Vector3f(at.x + 2.2F * take, -at.y - 0.6F, -at.z - 0.6F));
      if (taken != null) {
         put(taking, shoulder, taken, there.gives, r);
      } else {
         float gone = Moves.ease(0.7F, 1.0F, t);
         float over = Math.min(1.0F, m);
         Quaternionf q = swing(there.turn, pass.turn, over, take, way.wide, way.round);
         Vector3f gives = new Vector3f(there.gives).lerp(pass.gives, over).mul(1.0F - gone);
         put(taking, shoulder, gone > 0.0F ? swing(q, rest, gone, take, 0.15F, 0.0F) : q, gives, 1.0F);
      }

      Matrix4f back = new Matrix4f(h).invert();
      if (lies(p, left, t)) {
         return back.mul(put);
      }

      Matrix4f carried = HeadRender.hand(taking, take > 0.0F, slim).mul(from);
      return HeadRender.between(back.mul(carried), in, k);
   }

   private static ModelPart at(ModelPart arm, Vector3f shoulder) {
      arm.x = shoulder.x;
      arm.y = shoulder.y;
      arm.z = shoulder.z;
      return arm;
   }
}
