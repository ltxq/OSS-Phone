package dev.ossphone.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ossphone.air.Air;
import dev.ossphone.comms.Comms;
import dev.ossphone.headphones.HeadLook;
import dev.ossphone.headphones.Headphones;
import dev.ossphone.headphones.Wearer;
import dev.ossphone.mc.Mc;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Pose;

/**
 * The phone in the hand of a player's body: other players whose phone told ours (see {@link Air}), and this player in
 * the views from outside. A simple body of its own, since the one in the first person has 50,000 corners. What is on
 * the screen stays private: others see it lit, no more, unless it is held out to them ({@link Showing}).
 */
//? if >=1.21.2 {
public final class HandPhone extends RenderLayer<AvatarRenderState, PlayerModel> {
//?} else {
/*public final class HandPhone extends RenderLayer<net.minecraft.client.player.AbstractClientPlayer, PlayerModel<net.minecraft.client.player.AbstractClientPlayer>> {
   /^* The game draws the player's own bare arm with the same model: it is left as it is. ^/
   public static boolean bare;

*///?}
   private static final float PITCH = -1.05F;
   private static final float YAW = -0.34F;
   /** How far the top leans away from the player. */
   private static final float LEAN = 0.38F;
   /** Blocks per millimetre: about 7 of the skin's pixels tall, so that it is seen from some way off. */
   static final float SCALE = 0.0031F;
   private static final int FULL_BRIGHT = 15728880;
   private static final double DETAIL = 16.0 * 16.0;

   /** Held out: the arm nearly level, in front of the shoulder. */
   private static final float OUT_PITCH = -1.4F;
   private static final float OUT_YAW = -0.12F;
   /** The whole phone is a little larger then, so that others can read it. */
   private static final float OUT_SIZE = 1.3F;

   /** One player's phone on its way up or down. */
   private static final class Hand {
      final Showing.Swing show = new Showing.Swing();
      long shownAt;
      /** How the arm is turned while it is held out, and how far the player looks up or down. */
      float pitch;
      float yaw;
      float aim;

      void show(boolean on) {
         long now = Moves.now();
         this.show.step(on, this.shownAt == 0L ? 0.0F : Math.min(0.1F, (now - this.shownAt) / 1.0E9F));
         this.shownAt = now;
      }

      Air.Held phone;
      /** 0 put away, 1 up; evenly. */
      float up;
      long nanos;
      /** The phone counted from the hand, while it is on its way. */
      org.joml.Matrix4f rel;
      HeadLook.Place place;
      /** Their headphones, or null: with them the phone is always there, in the hand or on the clothes. */
      Wearer wearer;
      private String at;

      void at(Air.Held phone) {
         this.phone = phone;
         String at = phone.at().isEmpty() ? phone.left() ? "left" : "right" : phone.at();
         if (!at.equals(this.at)) {
            this.at = at;
            HeadLook.Place p = phone.at().isEmpty() ? null : HeadLook.Place.read(at);
            if (p == null) {
               p = new HeadLook.Place();
               p.spot = phone.left() ? "left" : "right";
            }

            this.place = p;
         }
      }
   }

   /** How far in the clothes the phone of somebody is who does not wear it on them. */
   private static final float POCKET = 1.6F;

   private static final Map<UUID, Hand> HANDS = new HashMap<>();
   /** This player's, who keeps it on their clothes while they wear headphones. */
   private static final Hand MINE = new Hand();

   //? if >=1.21.2 {
   public HandPhone(RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
   //?} else {
   /*public HandPhone(RenderLayerParent<net.minecraft.client.player.AbstractClientPlayer, PlayerModel<net.minecraft.client.player.AbstractClientPlayer>> parent) {
   *///?}
      super(parent);
   }

   /** How long this player takes to get the phone out or put it back. */
   public static float seconds() {
      return Reach.seconds(Headphones.look().phone, dev.ossphone.OssConfig.get().leftHand());
   }

   private static boolean slim(AvatarRenderState state) {
      return state.skin.model() == net.minecraft.world.entity.player.PlayerModelType.SLIM;
   }

   /** The hand of the player being drawn, or null if there is no phone in it. Render thread. */
   private static Hand hand(AvatarRenderState state) {
      Minecraft mc = Minecraft.getInstance();
      if (mc.level == null || mc.player == null || state.hasPose(Pose.SLEEPING)) {
         return null;
      }

      UUID who;
      Air.Held now;
      Air.Worn worn = null;
      if (state.id == mc.player.getId()) {
         if (Headphones.worn()) {
            Headphones.step();
            MINE.wearer = Headphones.me();
            MINE.phone = PhoneRenderer.inHand();
            MINE.place = Headphones.look().phone;
            MINE.up = Headphones.carry();
            MINE.show(MINE.phone.shown());
            return MINE;
         }

         who = mc.player.getUUID();
         now = PhoneRenderer.holdingPose() ? PhoneRenderer.inHand() : null;
      } else {
         Entity e = mc.level.getEntity(state.id);
         Air air = Comms.get().air();
         if (e == null || air == null) {
            return null;
         }

         who = e.getUUID();
         now = air.heldBy(who);
         worn = dev.ossphone.OssConfig.get().othersHeadphones() ? air.wornBy(who) : null;
      }

      Hand h = HANDS.get(who);
      if (h == null) {
         if (now == null && worn == null) {
            return null;
         }

         h = new Hand();
         h.nanos = Moves.now();
         h.up = worn != null && now != null ? 1.0F : 0.0F;
         HANDS.put(who, h);
      }

      h.show(now != null && now.shown() && h.up >= 1.0F);
      // It comes back before it is put away.
      boolean out = now != null || h.phone != null && h.up >= 1.0F && h.show.out.at > 0.25F;
      long nanos = Moves.now();
      float dt = (nanos - h.nanos) / 1.0E9F;
      h.nanos = nanos;
      if (now != null) {
         h.at(now);
      } else if (worn != null) {
         h.at(worn.phone());
      }

      if (worn != null) {
         Wearer w = h.wearer == null ? new Wearer() : h.wearer;
         if (w != h.wearer) {
            w.carried(h.up);
         }

         h.wearer = w.hear(worn.head(), h.place) ? w : null;
         if (h.wearer != null) {
            w.slim = slim(state);
            w.step(out, Reach.seconds(h.place, h.phone.left()), 0.88F);
            h.up = w.carry();
            return h;
         }
      } else {
         h.wearer = null;
      }

      h.up = Math.max(0.0F, Math.min(1.0F, h.up + (out ? dt : -dt) / Reach.seconds(h.place, h.phone.left())));
      if (!out && h.up <= 0.0F) {
         HANDS.remove(who);
         return null;
      }

      return h;
   }

   static float lerp(float t, float a, float b) {
      return a + (b - a) * t;
   }

   /** Raises the arm that holds the phone in front of the chest. Also for what is worn over the player. */
   public static void pose(HumanoidModel<?> model, AvatarRenderState state) {
      Hand h = hand(state);
      if (h == MINE && Headphones.fitting()) {
         // Looking straight ahead, so that both ears are easy to see.
         model.head.xRot = 0.0F;
         model.head.yRot = 0.0F;
      }

      if (h != null) {
         boolean left = h.phone.left();
         ModelPart arm = left ? model.leftArm : model.rightArm;
         if (h.up >= 1.0F) {
            arm.xRot = PITCH;
            arm.yRot = left ? -YAW : YAW;
            arm.zRot = 0.0F;
            h.rel = h.show.rests() ? HeadRender.held(left, h.phone.sideways()) : out(h, arm, model, state, left);
         } else if (h.up > 0.0F) {
            h.rel = Reach.pose(model, state, h.place, left, h.phone.sideways(), slim(state), h.up, new org.joml.Quaternionf().rotationZYX(0.0F, left ? -YAW : YAW, PITCH), h.wearer != null ? 0.0F : POCKET);
         }

         if (h.wearer != null) {
            HeadRender.pose(h.wearer, h.rel, model, state, left);
         }
      }
   }

   /** The arm goes out to the others, its shoulder ahead, and points where the player looks. */
   private static org.joml.Matrix4f out(Hand h, ModelPart arm, HumanoidModel<?> model, AvatarRenderState state, boolean left) {
      float side = left ? -1.0F : 1.0F;
      float o = h.show.out.at;
      float bow = h.show.bow();
      h.aim = Math.max(-0.7F, Math.min(0.6F, model.head.xRot)) * 0.75F * Math.max(0.0F, Math.min(1.0F, o));
      if (state.hasPose(Pose.STANDING) || state.hasPose(Pose.CROUCHING)) {
         org.joml.Quaternionf by = new org.joml.Quaternionf().rotationZYX(0.0F, 0.2F * side * o, 0.07F * o);
         Reach.bend(model.head, by, false);
         Reach.bend(model.body, by, true);
         Reach.bend(model.leftArm, by, true);
         Reach.bend(model.rightArm, by, true);
      }

      // The head goes along a moment later: a small nod to whoever looks.
      model.head.xRot += 0.07F * h.show.face.at;
      float still = 0.012F * o * (float)Math.sin(Moves.now() / 1.0E9 * 1.7);
      h.pitch = lerp(o, PITCH, OUT_PITCH) + 0.2F * bow + h.aim + still;
      h.yaw = lerp(o, YAW, OUT_YAW + Math.max(-0.5F, Math.min(0.5F, model.head.yRot * side)) * 0.6F) + 0.12F * bow;
      arm.xRot = h.pitch;
      arm.yRot = h.yaw * side;
      arm.zRot = 0.0F;
      arm.z -= 1.4F * o;
      return HeadRender.held(shown(h, left, h.phone.sideways()));
   }

   private static float size(Hand h) {
      return h.show.rests() ? 1.0F : lerp(Math.max(0.0F, Math.min(1.1F, h.show.out.at)), 1.0F, OUT_SIZE);
   }

   /** The same as {@link #inHand} while it is held out: upright, and turned round to the others. */
   private static org.joml.Matrix4f shown(Hand h, boolean left, boolean sideways) {
      float side = left ? -1.0F : 1.0F;
      float o = h.show.out.at;
      float f = h.show.face.at;
      float half = (sideways ? PhoneModel.WIDTH : PhoneModel.HEIGHT) * 0.5F * SCALE * size(h);
      org.joml.Matrix4f m = new org.joml.Matrix4f().translation(-0.0625F * side, 0.6F, 0.0F)
         .rotateX(-h.pitch + lerp(o, LEAN, 0.0F) + h.aim + 0.25F * h.show.bow())
         .rotateY(lerp(o, -YAW * 0.5F, -h.yaw * 0.4F) * side)
         .rotateZ((float)Math.PI + 0.12F * side * (o - f))
         .rotateY((float)Math.PI * f * side);
      m.translate(0.0F, half + Tune.get("hpy", 0.045F), Tune.get("hpz", 0.0F));
      return sideways ? m.rotateZ(-(float)Math.PI / 2.0F) : m;
   }

   /** Where the phone lies in a hand, not yet made smaller. */
   static org.joml.Matrix4f inHand(org.joml.Matrix4f arm, boolean left, boolean sideways) {
      // Nearly flat against the end of the arm: the arm comes from beside the eyes, so there the screen looks up at the face
      // and the top leans away. Half of the arm's turn is taken back, or the screen would look past the shoulder.
      float side = left ? -1.0F : 1.0F;
      // It stands out above the fist, which holds the lowest part.
      float half = (sideways ? PhoneModel.WIDTH : PhoneModel.HEIGHT) * 0.5F * SCALE;
      org.joml.Matrix4f m = new org.joml.Matrix4f(arm).translate(-0.0625F * side, 0.6F, 0.0F).rotateX(-PITCH + LEAN).rotateY(-YAW * 0.5F * side).rotateZ((float)Math.PI);
      m.translate(0.0F, half + Tune.get("hpy", 0.045F), Tune.get("hpz", 0.0F));
      return sideways ? m.rotateZ(-(float)Math.PI / 2.0F) : m;
   }

   //? if <1.21.2 {
   /*@Override
   public void render(PoseStack pose, net.minecraft.client.renderer.MultiBufferSource buffers, int light, net.minecraft.client.player.AbstractClientPlayer who, float walked, float walks, float partial, float age, float yRot, float xRot) {
      //? if >=1.21 {
      this.submit(pose, new SubmitNodeCollector(buffers), light, new AvatarRenderState(who, partial, yRot, xRot, walks), yRot, xRot);
      //?} else {
      /^pose.pushPose();
      this.submit(pose, SubmitNodeCollector.inWorld(buffers, pose), light, new AvatarRenderState(who, partial, yRot, xRot, walks), yRot, xRot);
      pose.popPose();
      ^///?}
   }
   *///?}

   //? if >=1.21.2 <1.21.9 {
   /*@Override
   public void render(PoseStack pose, net.minecraft.client.renderer.MultiBufferSource buffers, int light, AvatarRenderState state, float yRot, float xRot) {
      this.submit(pose, new SubmitNodeCollector(buffers), light, state, yRot, xRot);
   }
   *///?}

   //? if >=1.21.9 {
   @Override
   //?}
   public void submit(PoseStack pose, SubmitNodeCollector queue, int light, AvatarRenderState state, float yRot, float xRot) {
      if (state.isInvisible || state.isSpectator) {
         return;
      }

      Hand h = hand(state);
      if (h != null && h.wearer != null) {
         HeadRender.submit(h.wearer, h.rel, h == MINE, pose, queue, this.getParentModel(), state, h.phone.left(), light);
      }

      // A call shows what the phone sees, so never the phone.
      if (SelfieCam.drawing()) {
         return;
      }

      boolean me = Minecraft.getInstance().player != null && state.id == Minecraft.getInstance().player.getId();
      // In a selfie the phone is what takes the picture.
      if (h == null || me && (PhoneRenderer.selfieView() || BehindCam.drawing())) {
         return;
      }

      ScreenCanvas.white(Minecraft.getInstance());
      Air.Held phone = h.phone;
      float side = phone.left() ? -1.0F : 1.0F;
      if (!Reach.inHand(h.place, phone.left(), h.up)) {
         if (h.wearer != null || h.rel != null && !Reach.lies(h.place, phone.left(), h.up)) {
            this.put(pose, queue, state, h, light);
         }

         return;
      }

      org.joml.Matrix4f root = new org.joml.Matrix4f(pose.last().pose());
      pose.pushPose();
      Mc.toHand(this.getParentModel(), state, phone.left() ? HumanoidArm.LEFT : HumanoidArm.RIGHT, pose);
      org.joml.Matrix4f arm = new org.joml.Matrix4f(pose.last().pose());
      pose.pushPose();
      pose.mulPose(h.show.rests() || h.up < 1.0F ? inHand(new org.joml.Matrix4f(), phone.left(), phone.sideways()) : shown(h, phone.left(), phone.sideways()));
      if (h.wearer != null) {
         pose.translate(0.0F, 0.22F / 16.0F * h.wearer.nudge(), 0.0F);
      }

      float size = SCALE * size(h);
      pose.scale(size, size, size);
      this.body(pose, queue, state, phone, light, 1.0F, h.show.face.at > 0.02F ? screen(state, me) : null);
      boolean slim = slim(state);
      boolean close = !phone.look().isEmpty() && Wardrobe.close(queue, phone.look(), state, me, root, arm, new org.joml.Matrix4f(pose.last().pose()), side, slim, light);
      if (!close && !phone.look().isEmpty()) {
         Wardrobe.submit(pose, queue, phone.look(), phone.back(), light);
      }

      org.joml.Matrix4f lies = arm.invert().mul(pose.last().pose());
      pose.popPose();
      if (!close && !phone.look().isEmpty()) {
         Wardrobe.strap(pose, queue, phone.look(), lies, side, slim, light, state.distanceToCameraSq, state.walkAnimationSpeed);
      }

      pose.popPose();
   }

   /** What is on a phone that is held out, or null if that is not known. */
   private static net.minecraft.resources.Identifier screen(AvatarRenderState state, boolean me) {
      if (me) {
         return Showing.on() || Showing.turned() ? ScreenCanvas.TEXTURE : null;
      }

      Entity e = Minecraft.getInstance().level.getEntity(state.id);
      Air air = Comms.get().air();
      return e == null || air == null ? null : OtherScreens.of(e.getUUID(), air.screenOf(e.getUUID()));
   }

   /**
    * @param lit how bright the screen is
    * @param shows the picture on it, or null
    */
   private void body(PoseStack pose, SubmitNodeCollector queue, AvatarRenderState state, Air.Held phone, int light, float lit, net.minecraft.resources.Identifier shows) {
      boolean near = state.distanceToCameraSq < DETAIL;
      queue.submitCustomGeometry(pose, RenderTypes.entityCutout(ScreenCanvas.WHITE), (entry, vc) -> {
         for (Quad q : BODY) {
            if (near || !q.fine) {
               q.draw(vc, entry, PhoneRenderer.colorOf(q.part, phone.frame(), phone.back()), light);
            }
         }
      });
      if (shows != null) {
         queue.submitCustomGeometry(pose, RenderTypes.text(shows), (entry, vc) -> {
            for (Quad q : SCREEN) {
               q.picture(vc, entry);
            }
         });
         return;
      }

      int shade = Math.round(255.0F * lit);
      queue.submitCustomGeometry(pose, RenderTypes.text(ScreenCanvas.WHITE), (entry, vc) -> {
         for (Quad q : SCREEN) {
            q.draw(vc, entry, shade, FULL_BRIGHT);
         }
      });
   }

   /** On the clothes, or on its way to or from there. A strap would only be in the way of the cord. */
   private void put(PoseStack pose, SubmitNodeCollector queue, AvatarRenderState state, Hand h, int light) {
      Air.Held phone = h.phone;
      float grown = Reach.grown(h.place, phone.left(), h.up);
      pose.pushPose();
      pose.mulPose(h.wearer != null ? HeadRender.phone(h.wearer, h.rel, this.getParentModel(), state, phone.left()) : HeadRender.phone(this.getParentModel(), phone.left(), slim(state), h.rel, grown));
      this.body(pose, queue, state, phone, light, Math.max(grown, h.wearer != null && h.wearer.playing() ? 0.8F : 0.06F), null);
      if (!phone.look().isEmpty()) {
         Wardrobe.submit(pose, queue, phone.look(), phone.back(), light);
      }

      pose.popPose();
   }

   // ------------------------------------------------------------ the body

   /** Four corners (millimetres, x right, y up, z out of the screen), going round to the left as seen from outside. */
   private record Quad(PhoneModel.Part part, boolean fine, float[] p, float nx, float ny, float nz) {
      void picture(VertexConsumer vc, PoseStack.Pose entry) {
         for (int i = 0; i < 12; i += 3) {
            vc.addVertex(entry, this.p[i], this.p[i + 1], this.p[i + 2])
               .setColor(-1)
               .setUv(0.5F + this.p[i] / LIT_W, 0.5F - this.p[i + 1] / LIT_H)
               .setOverlay(OverlayTexture.NO_OVERLAY)
               .setLight(FULL_BRIGHT)
               .setNormal(entry, this.nx, this.ny, this.nz);
         }
      }

      void draw(VertexConsumer vc, PoseStack.Pose entry, int color, int light) {
         for (int i = 0; i < 12; i += 3) {
            vc.addVertex(entry, this.p[i], this.p[i + 1], this.p[i + 2])
               .setColor(this.part == null ? glow(this.p[i + 1], color) : color)
               .setUv(0.5F, 0.5F)
               .setOverlay(OverlayTexture.NO_OVERLAY)
               .setLight(light)
               .setNormal(entry, this.nx, this.ny, this.nz);
         }
      }
   }

   /** The lit part of the screen, in millimetres. */
   private static final float LIT_W = PhoneModel.WIDTH - 8.0F;
   private static final float LIT_H = PhoneModel.HEIGHT - 8.0F;

   /** A lit screen, from light blue at the top to rose. */
   private static int glow(float y, int bright) {
      float t = Math.max(0.0F, Math.min(1.0F, y / PhoneModel.HEIGHT + 0.5F));
      float k = bright / 255.0F;
      return 0xFF000000 | Math.round(lerp(t, 236.0F, 128.0F) * k) << 16 | Math.round(lerp(t, 172.0F, 188.0F) * k) << 8 | Math.round(lerp(t, 204.0F, 255.0F) * k);
   }

   private static final List<Quad> BODY = new ArrayList<>();
   private static final List<Quad> SCREEN = new ArrayList<>();

   private static float[][] outline(float cx, float cy, float w, float h, float r) {
      int steps = 4;
      float[][] out = new float[4 * (steps + 1)][];
      for (int c = 0; c < 4; c++) {
         float sx = c == 0 || c == 3 ? 1.0F : -1.0F;
         float sy = c < 2 ? 1.0F : -1.0F;
         for (int i = 0; i <= steps; i++) {
            double a = Math.PI / 2.0 * (c + (double)i / steps);
            out[c * (steps + 1) + i] = new float[]{cx + sx * (w * 0.5F - r) + r * (float)Math.cos(a), cy + sy * (h * 0.5F - r) + r * (float)Math.sin(a)};
         }
      }

      return out;
   }

   private static void cap(List<Quad> to, PhoneModel.Part part, boolean fine, float[][] o, float cx, float cy, float z, boolean front) {
      for (int i = 0; i < o.length; i++) {
         float[] a = o[front ? i : (i + 1) % o.length];
         float[] b = o[front ? (i + 1) % o.length : i];
         to.add(new Quad(part, fine, new float[]{cx, cy, z, a[0], a[1], z, b[0], b[1], z, b[0], b[1], z}, 0.0F, 0.0F, front ? 1.0F : -1.0F));
      }
   }

   private static void wall(PhoneModel.Part part, boolean fine, float[][] o, float back, float front) {
      for (int i = 0; i < o.length; i++) {
         float[] a = o[i];
         float[] b = o[(i + 1) % o.length];
         float nx = b[1] - a[1];
         float ny = a[0] - b[0];
         float l = (float)Math.sqrt(nx * nx + ny * ny);
         if (l > 1.0E-4F) {
            BODY.add(new Quad(part, fine, new float[]{a[0], a[1], front, a[0], a[1], back, b[0], b[1], back, b[0], b[1], front}, nx / l, ny / l, 0.0F));
         }
      }
   }

   static {
      float z = PhoneModel.THICK * 0.5F;
      float edge = 4.0F;
      float[][] body = outline(0.0F, 0.0F, PhoneModel.WIDTH, PhoneModel.HEIGHT, 11.5F);
      float[][] lit = outline(0.0F, 0.0F, PhoneModel.WIDTH - edge * 2.0F, PhoneModel.HEIGHT - edge * 2.0F, 8.0F);
      wall(PhoneModel.Part.FRAME, false, body, -z, z);
      cap(BODY, PhoneModel.Part.BACK, false, body, 0.0F, 0.0F, -z, false);
      // The black border lies around the screen, not under it: two faces so close would flicker from afar.
      for (int i = 0; i < body.length; i++) {
         int j = (i + 1) % body.length;
         BODY.add(new Quad(PhoneModel.Part.GLASS, false, new float[]{lit[i][0], lit[i][1], z, body[i][0], body[i][1], z, body[j][0], body[j][1], z, lit[j][0], lit[j][1], z}, 0.0F, 0.0F, 1.0F));
      }

      cap(SCREEN, null, false, lit, 0.0F, 0.0F, z, true);
      // Seen from the back the cameras are at the upper left.
      float bx = 18.2F;
      float by = 56.1F;
      float[][] bump = outline(bx, by, 28.0F, 28.0F, 7.4F);
      wall(PhoneModel.Part.BUMP, false, bump, -z - 3.0F, -z);
      cap(BODY, PhoneModel.Part.BUMP, false, bump, bx, by, -z - 3.0F, false);
      float[][] at = {{6.6F, 6.6F}, {6.6F, -6.6F}, {-6.6F, 0.0F}};
      for (float[] l : at) {
         float[][] lens = outline(bx + l[0], by + l[1], 11.0F, 11.0F, 5.5F);
         wall(PhoneModel.Part.LENS_RING, true, lens, -z - 5.0F, -z - 3.0F);
         cap(BODY, PhoneModel.Part.LENS, true, lens, bx + l[0], by + l[1], -z - 5.0F, false);
      }
   }
}
