package dev.ossphone.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ossphone.OssPhone;
import dev.ossphone.headphones.Band;
import dev.ossphone.headphones.Cord;
import dev.ossphone.headphones.HeadLook;
import dev.ossphone.headphones.HeadShapes;
import dev.ossphone.headphones.Headphones;
import dev.ossphone.mc.Mc;
import dev.ossphone.headphones.Strand;
import dev.ossphone.headphones.Wearer;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Items;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Headphones: on the head, their cord down to the phone, and the phone put away on the clothes. Counted in
 * pixels of the skin from the neck: x to the player's left, y up, z ahead.
 */
public final class HeadRender {
   private static final Identifier MARK = Mc.id(OssPhone.ID, "headphone_mark.png");
   private static final float PI = (float)Math.PI;
   /** Millimetres of the phone in one unit of it: put away it is 5.1 pixels long. */
   private static final float UNIT = PhoneModel.HEIGHT / 5.1F;
   /** How many times that it is in the hand. */
   private static final float HELD = HandPhone.SCALE * 16.0F * UNIT;
   /** The model's own axes point down and back. */
   private static final Matrix4f TURN = new Matrix4f().scaling(1.0F, -1.0F, -1.0F);
   /** From the phone's units (y out of the screen, z up) to its millimetres' axes and back. */
   private static final Matrix4f LIES = new Matrix4f(-1, 0, 0, 0, 0, 0, 1, 0, 0, 1, 0, 0, 0, 0, 0, 1);
   private static final int WORLD = 0;
   private static final int PICTURE = 1;
   private static final int CALL = 2;

   /** One view of the player: each has a cord of its own. */
   private static final class View {
      final Cord cord = new Cord();
      final Cord.Room room = new Cord.Room();
      long last;
      Matrix3f was;
      /** This player's own. */
      boolean mine;
      boolean call;
      double x;
      double y;
      double z;
   }

   private static final java.util.Map<Wearer, View[]> VIEWS = new java.util.WeakHashMap<>();
   /** Farther away nobody sees a cord, and no more than so many of other players swing at once. */
   private static final double CORDS = 20.0;
   private static final int MOST = 8;

   private HeadRender() {
   }

   // ------------------------------------------------------------ where everything is

   /** Where the parts of a player's body are. */
   static Matrix4f[] parts(HumanoidModel<?> model) {
      Matrix4f[] parts = new Matrix4f[7];
      parts[Cord.HEAD] = part(model.head);
      parts[Cord.BODY] = part(model.body);
      parts[Cord.ARM_R] = part(model.rightArm);
      parts[Cord.ARM_L] = part(model.leftArm);
      parts[Cord.LEG_R] = part(model.rightLeg);
      parts[Cord.LEG_L] = part(model.leftLeg);
      return parts;
   }

   /** The end of an arm, as the game counts from there what is in the hand. */
   static Matrix4f hand(ModelPart arm, boolean left, boolean slim) {
      return new Matrix4f().translation(arm.x + (slim ? left ? -0.5F : 0.5F : 0.0F), -arm.y, -arm.z).rotateZ(-arm.zRot).rotateY(-arm.yRot).rotateX(arm.xRot);
   }

   /** The phone counted from that. */
   static Matrix4f held(boolean left, boolean sideways) {
      return held(HandPhone.inHand(new Matrix4f(), left, sideways));
   }

   static Matrix4f held(Matrix4f in) {
      in.setTranslation(in.m30() * 16.0F, in.m31() * 16.0F, in.m32() * 16.0F);
      return new Matrix4f(TURN).mul(in).mul(LIES);
   }

   private static Matrix4f part(ModelPart p) {
      return new Matrix4f().translation(p.x, -p.y, -p.z).rotateZ(-p.zRot).rotateY(-p.yRot).rotateX(p.xRot);
   }

   static Vector3f at(Matrix4f m, float x, float y, float z) {
      return m.transformPosition(new Vector3f(x, y, z));
   }

   static Matrix4f between(Matrix4f a, Matrix4f b, float t) {
      if (t <= 0.0F) {
         return new Matrix4f(a);
      }

      if (t >= 1.0F) {
         return new Matrix4f(b);
      }

      Quaternionf q = a.getUnnormalizedRotation(new Quaternionf()).slerp(b.getUnnormalizedRotation(new Quaternionf()), t);
      Vector3f p = a.getTranslation(new Vector3f()).lerp(b.getTranslation(new Vector3f()), t);
      return new Matrix4f().translation(p).rotate(q);
   }

   /** The same, but turned further than it went. */
   private static Matrix4f between(Matrix4f a, Matrix4f b, float t, float turn) {
      Vector3f p = a.getTranslation(new Vector3f()).lerp(b.getTranslation(new Vector3f()), t);
      return between(a, b, turn).setTranslation(p);
   }

   private static float mix(float a, float b, float t) {
      return a + (b - a) * t;
   }

   /** Thicker clothes on the body, or on the legs. */
   private static float dressed(AvatarRenderState state, boolean legs) {
      if (legs) {
         return !state.feetEquipment.isEmpty() ? 0.9F : !state.legsEquipment.isEmpty() ? 0.45F : 0.0F;
      }

      return state.chestEquipment.isEmpty() || state.chestEquipment.is(Items.ELYTRA) ? 0.0F : 0.85F;
   }

   /** Which way the clothes face there. */
   private static Vector3f faces(HeadLook.Place p) {
      return switch (p.spot) {
         case "right", "armR" -> new Vector3f(-1.0F, 0.0F, 0.0F);
         case "left", "armL" -> new Vector3f(1.0F, 0.0F, 0.0F);
         case "back" -> new Vector3f(0.0F, 0.0F, -1.0F);
         default -> new Vector3f(0.0F, 0.0F, 1.0F);
      };
   }

   static Vector3f outward(Matrix4f[] parts, HeadLook.Place p) {
      return parts[p.spot.equals("armR") ? Cord.ARM_R : p.spot.equals("armL") ? Cord.ARM_L : Cord.BODY].transformDirection(faces(p));
   }

   /** The phone put away on the clothes. */
   static Matrix4f stowed(Matrix4f[] parts, AvatarRenderState state, HeadLook.Place p, boolean slim) {
      boolean arm = p.spot.startsWith("arm");
      float nx = faces(p).x;
      float nz = faces(p).z;
      Matrix4f turn = new Matrix4f().rotateY((float)Math.toRadians(p.turn)).rotateX((float)Math.toRadians(p.tip)).rotateZ((float)Math.toRadians(p.roll));
      if (!p.face) {
         turn.rotateZ(PI);
      }

      // However it is turned, it lies on the clothes and not in them.
      boolean low = !arm && p.y < -12.0F;
      float deep = 0.3F + p.out + dressed(state, low) + 1.25F * Math.abs(turn.m01()) + 0.17F * Math.abs(turn.m11()) + 2.55F * Math.abs(turn.m21());
      int on = Cord.BODY;
      Vector3f o = nz != 0.0F ? new Vector3f(p.x, p.y, nz * (2.0F + deep)) : new Vector3f(nx * (4.0F + deep), p.y, p.x);
      if (arm) {
         on = nx < 0.0F ? Cord.ARM_R : Cord.ARM_L;
         o.set(nx * ((slim ? 2.0F : 3.0F) + deep), p.y + 1.0F, p.x);
      } else if (low && p.leg) {
         boolean right = nz != 0.0F ? p.x < 0.0F : nx < 0.0F;
         on = right ? Cord.LEG_R : Cord.LEG_L;
         o.x += right ? 1.95F : -1.95F;
         o.y += 12.0F;
      }

      // Its axes there: across, out, up.
      Matrix4f lies = new Matrix4f(-nz, 0.0F, nx, 0.0F, nx, 0.0F, nz, 0.0F, 0.0F, 1.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 1.0F);
      return new Matrix4f(parts[on]).translate(o).mul(lies).mul(turn);
   }

   private static Matrix4f plug(Wearer who, Matrix4f phone, float size, Matrix4f pocket, Vector3f out, float small) {
      float u = who.plugged();
      if (u <= Headphones.GRAB) {
         return pocket;
      }

      if (u >= Headphones.THERE) {
         // It looks for the hole, draws back a little, and is pushed in.
         float x = Math.min(1.0F, (u - Headphones.THERE) / (Headphones.IN - Headphones.THERE));
         float t = 2.9F * x * x * x - 1.9F * x * x;
         return before(phone, size, small, 1.0F - t, 1.0F - Moves.ease(0.0F, 0.55F, x));
      }

      // Off quickly, and slower and slower towards the hole; it points there before it arrives.
      float x = (float)Math.pow((u - Headphones.GRAB) / (Headphones.THERE - Headphones.GRAB), 0.8);
      float t = Moves.ease(0.0F, 1.0F, x);
      Matrix4f m = between(pocket, before(phone, size, small, 1.0F, 1.0F), t, Moves.ease(0.0F, 0.85F, x));
      float b = (float)Math.sin(t * Math.PI);
      m.m30(m.m30() + out.x * b);
      m.m31(m.m31() + out.y * b);
      m.m32(m.m32() + out.z * b);
      return m;
   }

   /** The plug at the hole. far: 1 just before it, 0 in it; askew: 1 not yet straight. */
   private static Matrix4f before(Matrix4f phone, float size, float small, float far, float askew) {
      return new Matrix4f(phone).translate(0.3F * small * askew, 0.0F, -2.505F * size + 0.04F * small - 1.4F * small * far).rotateY(0.14F * askew).rotateX(0.1F * askew);
   }

   /** Fills in where the parts of the body, the phone and the plug are. Returns the plug, or null. */
   private static Matrix4f find(Wearer who, Matrix4f rel, HumanoidModel<?> model, AvatarRenderState state, boolean left, Matrix4f[] parts, float[] size) {
      System.arraycopy(parts(model), 0, parts, 0, 7);
      float side = left ? -1.0F : 1.0F;
      Matrix4f put;
      if (who.carry() > 0.0F && rel != null) {
         put = hand(left ? model.leftArm : model.rightArm, left, who.slim).mul(rel).translate(0.0F, 0.0F, 0.22F * who.nudge());
      } else {
         // Put away, its end with the hole is up.
         put = stowed(parts, state, who.look.phone, who.slim).rotateY(PI);
      }

      parts[Cord.PHONE] = put;
      size[0] = mix(1.0F, HELD, Reach.grown(who.look.phone, left, who.carry()));
      if (!who.look.wired()) {
         return null;
      }

      Matrix4f pocket = new Matrix4f(parts[Cord.BODY]).translate(2.9F * side, -11.7F, 1.8F).rotateX(PI / 2.0F);
      return plug(who, put, size[0], pocket, parts[Cord.BODY].transformDirection(new Vector3f(1.5F * side, 0.0F, 3.0F)), 1.0F);
   }

   /** The arms while the plug goes in or out; after the one with the phone was raised. */
   static void pose(Wearer who, Matrix4f rel, HumanoidModel<?> model, AvatarRenderState state, boolean left) {
      float over = who.busy();
      float h = who.reach();
      if (over == 0.0F && h <= 0.0F || !who.look.wired()) {
         return;
      }

      float side = left ? -1.0F : 1.0F;
      ModelPart holds = left ? model.leftArm : model.rightArm;
      holds.yRot -= 0.3F * over * who.carry() * side;
      model.head.xRot += 0.2F * over;
      if (h <= 0.0F) {
         return;
      }

      Matrix4f[] parts = new Matrix4f[7];
      Matrix4f plug = find(who, rel, model, state, left, parts, new float[1]);
      Vector3f g = at(plug, 0.0F, 0.0F, -0.45F);
      ModelPart arm = left ? model.rightArm : model.leftArm;
      Vector3f from = new Vector3f(arm.x, -arm.y, -arm.z);
      Vector3f d = new Vector3f(g).sub(from).normalize();
      float turn = (float)Math.atan2(d.x, d.z);
      float up = (float)Math.acos(Math.max(-1.0F, Math.min(1.0F, -d.y)));
      Vector3f hand = new Matrix4f().rotateY(turn).rotateX(-up).transformPosition(new Vector3f((who.slim ? 0.5F : 1.0F) * side, -10.3F, 0.0F));
      Vector3f o = g.sub(hand).sub(from);
      arm.xRot = mix(arm.xRot, -up, h);
      arm.yRot = mix(arm.yRot, -turn, h);
      arm.zRot = mix(arm.zRot, 0.0F, h);
      arm.x += o.x * h;
      arm.y -= o.y * h;
      arm.z -= o.z * h;
   }

   private static Matrix4f ear(Wearer who, Matrix4f head, boolean left) {
      HeadLook.Set s = who.look.set();
      HeadLook.Ear e = s.ear(left);
      float q = left ? 1.0F : -1.0F;
      Matrix4f m = new Matrix4f(head).translate(q * (4.0F + who.lift(left) + e.out), e.up, e.front);
      if (!left) {
         m.rotateY(PI);
      }

      return m.rotateX(q * (float)Math.toRadians(e.tilt)).scale(s.size);
   }

   // ------------------------------------------------------------ on the body

   /**
    * @param pose the player's root, in blocks
    * @param rel the phone counted from the hand, or null
    * @param left the phone is held in the left hand
    */
   static void submit(Wearer who, Matrix4f rel, boolean me, PoseStack pose, SubmitNodeCollector queue, PlayerModel model, AvatarRenderState state, boolean left, int light) {
      HeadLook look = who.look;
      Matrix4f root = new Matrix4f(pose.last().pose()).scale(1.0F / 16.0F).mul(TURN);
      float big = pose.last().pose().getScale(new Vector3f()).x;
      boolean picture = big > 10.0F;
      int which = SelfieCam.drawing() ? CALL : picture ? PICTURE : WORLD;
      double far = picture ? 0.0 : root.getTranslation(new Vector3f()).length();
      if (far > 48.0) {
         return;
      }

      int level = me && Headphones.fitting() && !picture ? 0 : far < 10.0 ? 1 : 2;
      View view = VIEWS.computeIfAbsent(who, w -> new View[]{new View(), new View(), new View()})[which];
      view.mine = me;
      view.call = which == CALL;
      Cord.Room r = view.room;
      Matrix4f[] parts = new Matrix4f[7];
      float[] size = new float[1];
      Matrix4f plug = find(who, rel, model, state, left, parts, size);
      if (me && which == WORLD) {
         seenRoot = root;
         seenParts = parts;
      }

      HeadPaint to = HeadPaint.begin(root, picture, light);
      if (!state.isSpectator) {
         pieces(to, who, parts[Cord.HEAD], level);
      }

      if (plug != null && (me || far < CORDS && room(view))) {
         System.arraycopy(parts, 0, r.part, 0, 7);
         move(view, who, root, state, left, plug, picture);
         cord(to, view.cord, plug, look, level);
         plug(to, look, plug, 1.0F, level);
      } else {
         view.cord.forget();
      }

      to.send(queue);
      if (look.marked() && level < 2) {
         mark(queue, root, who, parts[Cord.HEAD], light);
      }
   }

   /** Whether this cord may swing: it did just now, or not too many others do. */
   private static boolean room(View view) {
      long now = Moves.now();
      return now - view.last < 200_000_000L || VIEWS.values().stream().flatMap(java.util.Arrays::stream).filter(v -> !v.mine && now - v.last < 200_000_000L).count() < MOST;
   }

   private static void move(View view, Wearer who, Matrix4f root, AvatarRenderState state, boolean left, Matrix4f plug, boolean picture) {
      HeadLook look = who.look;
      long now = Moves.now();
      double dt = (now - view.last) / 1.0E9;
      view.last = now;
      Cord.Room r = view.room;
      Matrix3f turn = root.get3x3(new Matrix3f());
      float k = 1.0F / (float)Math.cbrt(Math.abs(turn.determinant()));
      turn.scale(k);
      if (view.call) {
         // There up is down and the player always faces the lens: the cord would hang upwards.
         turn = SelfieCam.angle().world(turn, SelfieCam.yaw());
      }

      Matrix3f back = turn.transpose(new Matrix3f());
      r.down.set(0.0F, -1.0F, 0.0F);
      if (!picture) {
         back.transform(r.down);
      }

      r.went.zero();
      r.turned = null;
      if (dt > 0.5) {
         view.cord.forget();
      } else if (!picture && view.was != null) {
         Vector3f by = new Vector3f((float)(state.x - view.x), (float)(state.y - view.y), (float)(state.z - view.z));
         if (by.length() > 3.0F) {
            view.cord.forget();
         } else {
            back.transform(by.mul(k), r.went);
            r.turned = new Matrix4f().set(back.mul(view.was, new Matrix3f()));
         }
      }

      view.was = turn;
      view.x = state.x;
      view.y = state.y;
      view.z = state.z;
      float carry = who.carry();
      HeadLook.Place p = look.phone;
      r.clip = look.clip();
      r.solid = look.solid;
      r.put = Reach.lies(p, left, carry);
      r.faceOut = p.face;
      r.behind = r.put && who.plugged() >= Headphones.DONE && p.spot.equals("back");
      r.free = !r.put && carry < 1.0F && who.plugged() > 0.0F && p.spot.equals("back");
      r.length = look.set().length;
      r.stiff = look.stiff;
      r.lower = mix(0.62F, 1.0F, Wearer.smooth(Headphones.GRAB, Headphones.THERE, who.plugged()));
      r.body = dressed(state, false);
      r.legs = dressed(state, true);
      for (int i = 0; i < 2; i++) {
         Vector3f e = i == 0 && look.clip() ? new Vector3f(0.5F, -2.12F, 0.78F) : new Vector3f(0.5F, -2.12F, -0.78F);
         if (!look.clip()) {
            e.set(0.32F, -1.42F, 0.0F);
         }

         ear(who, r.part[Cord.HEAD], i == 0).transformPosition(e);
         r.ends[i * 3] = e.x;
         r.ends[i * 3 + 1] = e.y;
         r.ends[i * 3 + 2] = e.z;
      }

      Vector3f e = at(plug, 0.0F, 0.0F, -0.6F);
      r.ends[6] = e.x;
      r.ends[7] = e.y;
      r.ends[8] = e.z;
      if (who.plugged() > Headphones.GRAB) {
         r.out.set(out(plug));
      } else {
         r.out.zero();
      }
      view.cord.swing(r, Math.min(0.1, dt));
   }

   private static Vector3f point(double[] p, int i) {
      return new Vector3f((float)p[i * 3], (float)p[i * 3 + 1], (float)p[i * 3 + 2]);
   }

   /** A thing threaded on the cord: its x axis runs along it. */
   private static Matrix4f along(Vector3f a, Vector3f b) {
      Vector3f x = new Vector3f(b).sub(a);
      if (x.lengthSquared() < 1.0E-8F) {
         x.set(0.0F, -1.0F, 0.0F);
      }

      x.normalize();
      Vector3f z = x.cross(Math.abs(x.y) > 0.95F ? new Vector3f(0.0F, 0.0F, 1.0F) : new Vector3f(0.0F, 1.0F, 0.0F), new Vector3f()).normalize();
      Vector3f y = z.cross(x, new Vector3f());
      return new Matrix4f(x.x, x.y, x.z, 0.0F, y.x, y.y, y.z, 0.0F, z.x, z.y, z.z, 0.0F, (a.x + b.x) * 0.5F, (a.y + b.y) * 0.5F, (a.z + b.z) * 0.5F, 1.0F);
   }

   private static void cord(HeadPaint to, Cord cord, Matrix4f plug, HeadLook look, int level) {
      HeadLook.Set s = look.set();
      boolean clip = look.clip();
      int sub = 3 - level;
      int sides = 6 - level;
      to.cord(cord.pt, Cord.CHAIN[0], clip ? 0.1F : 0.07F, s.cord, clip, sub, sides);
      to.cord(cord.pt, Cord.CHAIN[1], clip ? 0.1F : 0.07F, s.cord, clip, sub, sides);
      to.cord(cord.pt, Cord.CHAIN[2], clip ? 0.12F : 0.088F, 0.055F, 1.1F, out(plug), s.cord, clip, sub, sides);
      HeadShapes g = HeadShapes.get(level);
      // Where both become one: three sleeves grow out of one body, each bends with its own cord.
      Vector3f j = point(cord.pt, Cord.CHAIN[2][0]);
      int kind = clip ? HeadPaint.METAL : HeadPaint.PLAIN;
      int rows = level == 0 ? 14 : level == 1 ? 8 : 4;
      int round = level == 0 ? 16 : level == 1 ? 10 : 6;
      float body = clip ? 0.23F : 0.2F;
      to.put(g.pill, new Matrix4f().translation(j).scale(body * 2.0F), s.part, 0.8F, kind);
      to.sleeve(cord.pt, Cord.CHAIN[0], null, 0.0F, true, 0.95F, body * 0.98F, clip ? 0.115F : 0.082F, 0, s.part, 0.8F, kind, rows, round);
      to.sleeve(cord.pt, Cord.CHAIN[1], null, 0.0F, true, 0.95F, body * 0.98F, clip ? 0.115F : 0.082F, 0, s.part, 0.8F, kind, rows, round);
      to.sleeve(cord.pt, Cord.CHAIN[2], null, 0.0F, false, 1.35F, body, clip ? 0.135F : 0.1F, 0, s.part, 0.8F, kind, rows, round);
      boot(to, cord.pt, Cord.CHAIN[2], plug, 1.1F, look, 1.0F, level);
      if (!clip) {
         Matrix4f remote = along(point(cord.pt, Cord.CHAIN[1][4]), point(cord.pt, Cord.CHAIN[1][6]));
         to.put(g.pill, new Matrix4f(remote).scale(1.9F, 0.44F, 0.44F), s.part, 0.8F, HeadPaint.PLAIN);
         if (level < 2) {
            for (int i = -1; i <= 1; i++) {
               to.put(g.pill, new Matrix4f(remote).translate(i * 0.532F, 0.0F, 0.17F).scale(0.27F, 0.17F, 0.15F), i == 0 ? 0xE0564E : s.right.tip, 0.4F, HeadPaint.PLAIN);
            }
         }
      }
   }

   /** Which way the cord comes out of the plug. */
   private static Vector3f out(Matrix4f plug) {
      return plug.transformDirection(new Vector3f(0.0F, 0.0F, -1.0F)).normalize();
   }

   /** The soft piece on the cord right behind the plug. */
   private static void boot(HeadPaint to, double[] points, int[] chain, Matrix4f plug, float over, HeadLook look, float size, int level) {
      to.sleeve(points, chain, out(plug), over, true, 0.62F * size, 0.08F * size, (look.clip() ? 0.108F : 0.084F) * size, level == 0 ? 4 : 0, look.clip() ? look.set().cord : look.set().part, 0.35F, HeadPaint.PLAIN,
         level == 0 ? 40 : level == 1 ? 6 : 3, level == 0 ? 14 : level == 1 ? 8 : 5);
   }

   private static void plug(HeadPaint to, HeadLook look, Matrix4f plug, float size, int level) {
      HeadShapes g = HeadShapes.get(level);
      Matrix4f m = new Matrix4f(plug).scale(size);
      boolean clip = look.clip();
      to.put(g.tongue, m, 0xCFD5DC, 0.9F, HeadPaint.METAL);
      to.put(g.plug, m, look.set().part, 0.8F, clip ? HeadPaint.METAL : HeadPaint.PLAIN);
   }

   /** A place on the rim of a cup, x pointing out. */
   private static Matrix4f rim(Matrix4f ear, boolean left, float degrees) {
      double a = Math.toRadians(degrees);
      return new Matrix4f(ear).scale(1.0F, 1.0F, left ? 1.0F : -1.0F)
         .translate(1.02F, HeadShapes.RY * 0.98F * (float)Math.sin(a), HeadShapes.RZ * 0.98F * (float)Math.cos(a))
         .rotateX(-(float)Math.atan2(Math.sin(a) / HeadShapes.RY, Math.cos(a) / HeadShapes.RZ))
         .rotateZ(PI / 2.0F);
   }

   private static void pieces(HeadPaint to, Wearer who, Matrix4f head, int level) {
      HeadLook look = who.look;
      HeadShapes g = HeadShapes.get(level);
      HeadLook.Set s = look.set();
      boolean lit = who.lit();
      int plain = HeadPaint.PLAIN;
      int metal = HeadPaint.METAL;
      int lamp = lit ? HeadPaint.LIGHT : plain;
      if (look.over()) {
         float[][] band = Band.get(who, level);
         to.put(band[0], head, s.part, 0.8F, plain);
         to.put(band[1], head, s.left.tip, 0.2F, plain);
      }

      for (int i = 0; i < 2; i++) {
         boolean left = i == 0;
         HeadLook.Ear e = s.ear(left);
         Matrix4f m = ear(who, head, left);
         if (look.over()) {
            Matrix4f o = new Matrix4f(m).scale(1.0F, HeadShapes.RY, HeadShapes.RZ);
            to.put(g.cushion, o, e.tip, 0.2F, plain);
            to.put(g.cup, o, e.bud, 0.9F, plain);
            to.put(g.groove, o, HeadPaint.mix(e.bud, 0x000000, 0.55F), 0.0F, plain);
            to.put(g.lid, o, e.bud, 0.9F, plain);
            if (level == 0) {
               // The holes of the microphone, low on the plate.
               for (int k = 0; k < 14; k++) {
                  float z = (k % 7 - 3) * 0.11F;
                  to.put(g.dot, new Matrix4f(m).translate(1.505F - 0.3F * z * z, -1.68F - k / 7 * 0.11F + 0.12F * z * z, z).rotateZ(-0.5F).scale(1.0F, 0.6F, 0.6F), 0x0C0D10, 0.0F, plain);
               }
            }

            if (level < 2) {
               // Three buttons and a light in front on the right, the charging port under the left.
               if (left) {
                  to.put(g.key, rim(m, true, 270.0F).scale(0.72F, 0.34F, 0.1F), s.part, 1.0F, plain);
                  to.put(g.key, rim(m, true, 270.0F).scale(0.52F, 0.17F, 0.13F), 0x0C0D10, 0.0F, plain);
               } else {
                  to.put(g.key, rim(m, false, 350.0F).scale(0.5F, 0.3F, 0.16F), e.tip, 0.7F, plain);
                  to.put(g.key, rim(m, false, 329.0F).scale(0.62F, 0.3F, 0.16F), e.tip, 0.7F, plain);
                  to.put(g.key, rim(m, false, 308.0F).scale(0.5F, 0.3F, 0.16F), e.tip, 0.7F, plain);
                  to.put(g.key, rim(m, false, 8.0F).scale(0.22F, 0.22F, 0.14F), lit ? 0x59C2FF : 0x24455E, 0.4F, lamp);
               }
            }
         } else if (look.clip()) {
            Matrix4f h = new Matrix4f(m).scale(1.0F, 1.0F, left ? 1.0F : -1.0F);
            to.put(g.foam, m, 0x17181B, 0.05F, plain);
            to.put(g.milled, m, e.tip, 0.7F, plain);
            to.put(g.face, h, e.bud, 0.0F, HeadPaint.BRUSHED);
            to.put(g.edge, h, e.bud, 0.0F, metal);
            if (level < 2) {
               for (int k = 0; k < 3; k++) {
                  double a = Math.toRadians(k == 0 ? 20 : k == 1 ? 145 : 270);
                  Matrix4f w = new Matrix4f(h).translate(HeadShapes.FACE, 1.27F * (float)Math.sin(a), 1.27F * (float)Math.cos(a));
                  if (level == 0) {
                     to.put(g.sink, w, 0x5D6169, 0.0F, metal);
                     to.put(g.dot, w, 0x17181B, 0.0F, plain);
                  }

                  to.put(g.screw, w, s.part, 0.0F, metal);
               }
            }

            to.put(g.bracket, new Matrix4f(h).rotateX((float)Math.toRadians(-20.0)).translate(0.66F, 0.0F, 1.3F), s.part, 0.0F, metal);
            Matrix4f b = new Matrix4f(h).translate(0.62F, 0.83F, 1.78F).rotateX((float)Math.toRadians(-18.0)).rotateZ(PI / 2.0F);
            to.put(g.barrel, b, s.part, 0.0F, metal);
            to.put(g.boss, new Matrix4f(h).translate(0.82F, 0.6F, 1.86F), s.part, 0.0F, metal);
            float[][] rings = {{0.86F, 0.25F, 0.2F}, {1.0F, 0.31F, 0.24F}, {1.14F, 0.27F, 0.2F}};
            for (float[] q : rings) {
               to.put(g.pill, new Matrix4f(b).translate(q[0], 0.0F, 0.0F).scale(q[2], q[1], q[1]), e.tip, 0.5F, plain);
            }

            to.put(g.arm, h, e.tip, 0.6F, plain);
            to.put(g.wire, h, e.tip, 0.8F, plain);
            to.put(g.paddle, h, e.tip, 0.4F, plain);
            if (look.plug) {
               Matrix4f d = new Matrix4f(h).translate(0.5F, -1.2F, 0.72F).rotateX(-0.07F).rotateZ(-PI / 2.0F);
               to.put(g.stem, new Matrix4f(d).scale(0.75F, 1.5F, 1.5F), e.tip, 0.4F, plain);
               to.put(g.end, new Matrix4f(d).translate(0.56F, 0.0F, 0.0F).scale(1.1F, 1.7F, 1.7F), e.tip, 0.4F, plain);
            } else {
               to.put(g.key, new Matrix4f(h).translate(0.5F, -1.42F, 0.35F).scale(0.14F), lit ? 0x59C2FF : 0x24455E, 0.4F, lamp);
            }
         } else {
            Matrix4f o = new Matrix4f(m).scale(1.0F, 1.0F, 1.08F);
            to.put(g.tip, m, 0xECEEF1, 0.25F, plain);
            to.put(g.shell, o, e.bud, 1.0F, plain);
            to.put(g.cap, o, e.tip, 0.9F, plain);
            Matrix4f d = new Matrix4f(m).translate(0.32F, -0.32F, 0.0F).rotateZ(-PI / 2.0F);
            to.put(g.stem, d, e.bud, 1.0F, plain);
            if (look.plug) {
               to.put(g.end, new Matrix4f(d).translate(0.78F, 0.0F, 0.0F), s.cord, 0.4F, plain);
            } else {
               to.put(g.key, new Matrix4f(d).translate(0.78F, 0.0F, 0.0F).scale(0.08F, 0.2F, 0.2F), e.tip, 0.9F, plain);
               to.put(g.key, new Matrix4f(m).translate(0.5F, -0.52F, 0.0F).scale(0.07F), lit ? 0x59C2FF : 0x9FB4C4, 0.4F, lamp);
            }
         }
      }
   }

   /** Our mark in the middle of the discs or the cups: dark on light metal, light on dark. */
   private static void mark(SubmitNodeCollector queue, Matrix4f root, Wearer who, Matrix4f head, int light) {
      boolean over = who.look.over();
      float out = (over ? HeadShapes.DEEP : HeadShapes.FACE) + 0.02F;
      float half = over ? 0.85F : 0.76F;
      for (int i = 0; i < 2; i++) {
         boolean left = i == 0;
         int c = who.look.set().ear(left).bud;
         double lin = 0.21 * Math.pow((c >> 16 & 255) / 255.0, 2.2) + 0.72 * Math.pow((c >> 8 & 255) / 255.0, 2.2) + 0.07 * Math.pow((c & 255) / 255.0, 2.2);
         int ink = lin < 0.17 ? 0xEEC9CDD3 : 0xEE4E4E50;
         Matrix4f m = new Matrix4f(root).mul(ear(who, head, left)).translate(out, 0.0F, 0.0F).scale(1.0F, half, half);
         PoseStack at = new PoseStack();
         at.mulPose(m);
         queue.order(1).submitCustomGeometry(at, RenderTypes.text(MARK), (entry, vc) -> {
            corner(vc, entry, 1.0F, 1.0F, 0.0F, 0.0F, ink, light);
            corner(vc, entry, -1.0F, 1.0F, 0.0F, 1.0F, ink, light);
            corner(vc, entry, -1.0F, -1.0F, 1.0F, 1.0F, ink, light);
            corner(vc, entry, 1.0F, -1.0F, 1.0F, 0.0F, ink, light);
         });
      }
   }

   private static void corner(VertexConsumer vc, PoseStack.Pose entry, float y, float z, float u, float v, int color, int light) {
      vc.addVertex(entry, 0.0F, y, z).setColor(color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(entry, 1.0F, 0.0F, 0.0F);
   }

   /** From the phone's millimetres to blocks of the player's model, wherever it is now. */
   static Matrix4f phone(Wearer who, Matrix4f rel, PlayerModel model, AvatarRenderState state, boolean left) {
      Matrix4f[] parts = new Matrix4f[7];
      float[] size = new float[1];
      find(who, rel, model, state, left, parts, size);
      return new Matrix4f().scaling(1.0F / 16.0F).mul(TURN).mul(parts[Cord.PHONE]).mul(LIES).scale(size[0] / UNIT);
   }

   /** The same for a phone on its way to or from the hand of anybody. */
   static Matrix4f phone(PlayerModel model, boolean left, boolean slim, Matrix4f rel, float grown) {
      return new Matrix4f().scaling(1.0F / 16.0F).mul(TURN).mul(hand(left ? model.leftArm : model.rightArm, left, slim)).mul(rel).mul(LIES).scale(mix(1.0F, HELD, grown) / UNIT);
   }

   // ------------------------------------------------------------ what the mouse points at while they are fitted

   private static Matrix4f seenRoot;
   private static Matrix4f[] seenParts;

   /** A place on the player's clothes: the side, how far across and how high, and how far from the eye. */
   public record Spot(String side, float x, float y, float far) {
   }

   private static Vector3f[] into(Matrix4f part, Vector3f ray) {
      Matrix4f back = new Matrix4f(seenRoot).mul(part).invert();
      return new Vector3f[]{back.transformPosition(new Vector3f()), back.transformDirection(new Vector3f(ray))};
   }

   /** Where a line goes into a box: how far along, the axis, and the way it came; or null. */
   private static float[] box(Vector3f[] line, float[] lo, float[] hi) {
      float in = 0.0F;
      float out = 1.0E9F;
      int axis = 0;
      for (int i = 0; i < 3; i++) {
         float a = (lo[i] - line[0].get(i)) / line[1].get(i);
         float b = (hi[i] - line[0].get(i)) / line[1].get(i);
         if (Math.min(a, b) > in) {
            in = Math.min(a, b);
            axis = i;
         }

         out = Math.min(out, Math.max(a, b));
      }

      return in < out ? new float[]{in, axis, -Math.signum(line[1].get(axis))} : null;
   }

   /** 1 the left ear's, -1 the right ear's, 0 neither. */
   public static int earAt(Vector3f ray) {
      HeadLook look = Headphones.look();
      if (seenRoot == null || !look.worn()) {
         return 0;
      }

      int best = 0;
      float near = 1.0E9F;
      Vector3f eye = into(seenParts[Cord.HEAD], ray)[0];
      for (int q = -1; q <= 1; q += 2) {
         Matrix4f m = ear(Headphones.me(), seenParts[Cord.HEAD], q > 0);
         Vector3f[] l = into(m, ray);
         float len = l[1].length();
         Vector3f c = look.over() ? new Vector3f(1.0F, 0.0F, 0.0F) : look.clip() ? new Vector3f(0.6F, 0.0F, 0.0F) : new Vector3f(0.3F, -0.3F, 0.0F);
         Vector3f to = c.sub(l[0]);
         float t = to.dot(l[1]) / len / len;
         float off = new Vector3f(to).fma(-t, l[1]).length();
         // Not through the head.
         if (off < (look.over() ? 2.5F : look.clip() ? 1.7F : 1.0F) && t < near && eye.x * q > 3.0F) {
            near = t;
            best = q;
         }
      }

      return best;
   }

   /** Up and front on the side of the head where this one sits, or null. */
   public static float[] onHead(Vector3f ray, boolean left) {
      if (seenRoot == null) {
         return null;
      }

      HeadLook look = Headphones.look();
      HeadLook.Set s = look.set();
      Vector3f[] l = into(seenParts[Cord.HEAD], ray);
      float x = (left ? 1.0F : -1.0F) * (4.0F + Headphones.me().lift(left) + s.ear(left).out + (look.over() ? 1.0F : look.clip() ? 0.7F : 0.4F) * s.size);
      float t = (x - l[0].x) / l[1].x;
      return t > 0.0F && Float.isFinite(t) ? new float[]{l[0].y + l[1].y * t, l[0].z + l[1].z * t} : null;
   }

   public static boolean phoneAt(Vector3f ray) {
      if (seenRoot == null || Headphones.carry() > 0.0F) {
         return false;
      }

      float[] hit = box(into(seenParts[Cord.PHONE], ray), new float[]{-1.5F, -0.4F, -2.8F}, new float[]{1.5F, 0.4F, 2.8F});
      Spot body = nearest(ray);
      // Counted alike: both spaces are only turned and moved.
      return hit != null && (body == null || hit[0] < body.far + 0.6F * SCALE);
   }

   /** One pixel, in blocks: distances along the ray are blocks. */
   private static final float SCALE = 0.9375F / 16.0F;

   private static Spot nearest(Vector3f ray) {
      Spot best = null;
      boolean slim = Headphones.me().slim;
      for (int part = Cord.BODY; part <= Cord.LEG_L; part++) {
         float[] lo = part == Cord.BODY ? new float[]{-4, -12, -2} : part == Cord.ARM_R ? new float[]{slim ? -2 : -3, -10, -2} : part == Cord.ARM_L ? new float[]{-1, -10, -2} : new float[]{-2, -12, -2};
         float[] hi = part == Cord.BODY ? new float[]{4, 0, 2} : part == Cord.ARM_R ? new float[]{1, 2, 2} : part == Cord.ARM_L ? new float[]{slim ? 2 : 3, 2, 2} : new float[]{2, 0, 2};
         Vector3f[] l = into(seenParts[part], ray);
         float[] h = box(l, lo, hi);
         if (h == null || best != null && best.far < h[0]) {
            continue;
         }

         Vector3f q = new Vector3f(l[0]).fma(h[0], l[1]);
         String side = null;
         float x = 0.0F;
         float y = 0.0F;
         if (part == Cord.ARM_R || part == Cord.ARM_L) {
            if (h[1] == 0.0F && h[2] == (part == Cord.ARM_R ? -1.0F : 1.0F)) {
               side = part == Cord.ARM_R ? "armR" : "armL";
               x = q.z;
               y = q.y - 1.0F;
            }
         } else if (h[1] != 1.0F) {
            float bx = q.x + (part == Cord.LEG_R ? -1.95F : part == Cord.LEG_L ? 1.95F : 0.0F);
            y = q.y - (part == Cord.BODY ? 0.0F : 12.0F);
            if (h[1] == 2.0F) {
               side = h[2] > 0.0F ? "front" : "back";
               x = bx;
            } else if (h[2] == (bx < 0.0F ? -1.0F : 1.0F)) {
               side = bx < 0.0F ? "right" : "left";
               x = q.z;
            }
         }

         best = new Spot(side, x, y, h[0]);
      }

      return best;
   }

   /** The side of the player there, or null. */
   public static Spot spotAt(Vector3f ray) {
      Spot s = seenRoot == null ? null : nearest(ray);
      return s == null || s.side == null ? null : s;
   }

   // ------------------------------------------------------------ with the player's own eyes

   private static final Strand STRAND = new Strand();
   private static final int[] LINE = java.util.stream.IntStream.range(0, Strand.N).toArray();
   private static long seen;

   /** Holds the phone over to the other hand while that one is at the plug. */
   static void over(Hold hold, boolean left, float zoom) {
      float n = Headphones.me().busy() * (1.0F - zoom);
      if (n == 0.0F || !Headphones.look().wired()) {
         return;
      }

      float side = left ? -1.0F : 1.0F;
      Vector3f p = hold.phone.getTranslation(new Vector3f());
      Vector3f to = new Vector3f(p).lerp(new Vector3f(0.17F * side, 0.165F, -0.9F), n);
      // Down and up again in a bow on its way over; the plug knocks it up.
      to.y += 0.03F * Headphones.me().nudge() - 0.035F * (float)Math.sin(Math.PI * Math.max(0.0F, Math.min(1.0F, n)));
      Matrix4f d = new Matrix4f().translation(to).rotateY((float)Math.toRadians(11.45) * side * n).rotateX(-0.22F * n - 0.06F * Headphones.me().nudge()).translate(-p.x, -p.y, -p.z);
      d.mul(hold.phone, hold.phone);
      d.mul(hold.hand, hold.hand);
   }

   /** The place of an arm whose hand is there; toShoulder: the way back along it. In blocks, for the game's own arm. */
   private static Matrix4f arm(Vector3f hand, Vector3f inArm, Vector3f toShoulder, int side) {
      Vector3f y = toShoulder.normalize();
      Vector3f x = y.cross(0.0F, 0.0F, 1.0F, new Vector3f()).normalize();
      Vector3f z = x.cross(y, new Vector3f());
      Matrix4f r = new Matrix4f(x.x, x.y, x.z, 0.0F, y.x, y.y, y.z, 0.0F, z.x, z.y, z.z, 0.0F, 0.0F, 0.0F, 0.0F, 1.0F);
      Vector3f o = r.transformPosition(inArm).negate().add(hand).div(16.0F);
      return new Matrix4f().translation(o).mul(r).mul(TURN).mul(Hold.joint(side).invert(new Matrix4f()));
   }

   /**
    * The plug, its cord and the hand that puts it in.
    *
    * @param pose the eye's view as the phone was drawn in it
    * @param phone from the phone's millimetres to that
    */
   static void own(PoseStack pose, SubmitNodeCollector queue, PhoneRenderer.HandPainter hand, Matrix4f phone, boolean left, int light) {
      HeadLook look = Headphones.look();
      if (!look.wired() || Headphones.plugged() <= 0.0F) {
         STRAND.forget();
         return;
      }

      float side = left ? -1.0F : 1.0F;
      float block = phone.getScale(new Vector3f()).y;
      float size = block * 16.0F * UNIT;
      Matrix4f lies = new Matrix4f().rotation(phone.getUnnormalizedRotation(new Quaternionf())).mul(LIES);
      lies.setTranslation(phone.m30() * 16.0F, phone.m31() * 16.0F, phone.m32() * 16.0F);
      Matrix4f pocket = new Matrix4f().translation(-5.0F * side, -13.0F, -7.5F).rotateX(-PI / 2.0F);
      Matrix4f plug = plug(Headphones.me(), lies, size, pocket, new Vector3f(-1.2F * side, 0.6F, -0.6F), size);
      long now = Moves.now();
      double dt = (now - seen) / 1.0E9;
      seen = now;
      if (dt > 0.5) {
         STRAND.forget();
      }

      STRAND.swing(new Vector3f(-1.0F * side, -23.0F, -4.5F), at(plug, 0.0F, 0.0F, -0.6F * size), new Matrix4f(lies).scale(size), look.set().length, look.stiff, Math.min(0.1, dt));
      HeadPaint to = HeadPaint.begin(new Matrix4f(pose.last().pose()).scale(1.0F / 16.0F), false, light);
      if (Headphones.plugged() > Headphones.THERE) {
         to.put(HeadShapes.get(0).port, new Matrix4f(lies).scale(size), 0x15171A, 0.3F, HeadPaint.PLAIN);
      }

      plug(to, look, plug, size, 0);
      to.cord(STRAND.pt, LINE, 0.13F, 0.055F * size, 1.3F * size, out(plug), look.set().cord, look.clip(), 3, 10);
      boot(to, STRAND.pt, LINE, plug, 1.3F * size, look, size, 0);
      to.send(queue);
      float w = Headphones.me().gone();
      if (w < 1.0F && hand != null) {
         // Off the plug along its cord first, then down and out of the picture, faster and faster.
         Vector3f g = at(plug, 0.0F, 0.0F, -1.1F - 1.6F * Moves.ease(0.0F, 0.6F, w)).add(-7.0F * side * (float)Math.pow(w, 1.6), -12.0F * w * w, 2.0F * w * w);
         pose.pushPose();
         pose.mulPose(arm(g, new Vector3f((Headphones.me().slim ? 0.5F : 1.0F) * side, -10.2F, 0.0F), new Vector3f(-0.6F * side, -0.75F, 0.42F), left ? 1 : -1));
         hand.paint(pose, left);
         pose.popPose();
      }
   }
}
