package dev.ossphone.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ossphone.air.Air;
import dev.ossphone.comms.Comms;
import dev.ossphone.headphones.Headphones;
import dev.ossphone.mc.Mc;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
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
 * the screen stays private: others see it lit, no more.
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

   /** One player's phone on its way up or down. */
   private static final class Hand {
      Air.Held phone;
      float up;
      long nanos;
   }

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

   /** The hand of the player being drawn, or null if there is no phone in it. Render thread. */
   private static Hand hand(AvatarRenderState state) {
      Minecraft mc = Minecraft.getInstance();
      if (mc.level == null || mc.player == null || state.hasPose(Pose.SLEEPING)) {
         return null;
      }

      UUID who;
      Air.Held now;
      if (state.id == mc.player.getId()) {
         if (Headphones.worn()) {
            Headphones.step();
            MINE.phone = PhoneRenderer.inHand();
            MINE.up = Headphones.hold();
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
      }

      Hand h = HANDS.get(who);
      if (h == null) {
         if (now == null) {
            return null;
         }

         h = new Hand();
         h.nanos = System.nanoTime();
         HANDS.put(who, h);
      }

      long nanos = System.nanoTime();
      float dt = (nanos - h.nanos) / 1.0E9F;
      h.nanos = nanos;
      if (now != null) {
         h.phone = now;
      }

      h.up = Math.max(0.0F, Math.min(1.0F, h.up + (now != null ? dt : -dt) / 0.25F));
      if (now == null && h.up <= 0.0F) {
         HANDS.remove(who);
         return null;
      }

      return h;
   }

   private static float lerp(float t, float a, float b) {
      return a + (b - a) * t;
   }

   /** Raises the arm that holds the phone in front of the chest. */
   public static void pose(PlayerModel model, AvatarRenderState state) {
      Hand h = hand(state);
      if (h == MINE && Headphones.fitting()) {
         // Looking straight ahead, so that both ears are easy to see.
         model.head.xRot = 0.0F;
         model.head.yRot = 0.0F;
      }

      if (h != null) {
         boolean left = h.phone.left();
         ModelPart arm = left ? model.leftArm : model.rightArm;
         float t = h == MINE ? h.up : h.up * h.up * (3.0F - 2.0F * h.up);
         arm.xRot = lerp(t, arm.xRot, PITCH);
         arm.yRot = lerp(t, arm.yRot, left ? -YAW : YAW);
         arm.zRot = lerp(t, arm.zRot, 0.0F);
         if (h == MINE) {
            HeadRender.pose(model, state, left);
         }
      }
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
      this.submit(pose, new SubmitNodeCollector(buffers), light, new AvatarRenderState(who, partial, yRot, xRot, walks), yRot, xRot);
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
      if (h == MINE) {
         HeadRender.submit(pose, queue, this.getParentModel(), state, h.phone.left(), light);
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
      if (h == MINE && h.up < 1.0F) {
         this.put(pose, queue, state, phone, light);
         return;
      }

      org.joml.Matrix4f root = new org.joml.Matrix4f(pose.last().pose());
      pose.pushPose();
      Mc.toHand(this.getParentModel(), state, phone.left() ? HumanoidArm.LEFT : HumanoidArm.RIGHT, pose);
      org.joml.Matrix4f arm = new org.joml.Matrix4f(pose.last().pose());
      pose.pushPose();
      pose.mulPose(inHand(new org.joml.Matrix4f(), phone.left(), phone.sideways()));
      if (h == MINE) {
         pose.translate(0.0F, 0.22F / 16.0F * Headphones.nudge(), 0.0F);
      }

      pose.scale(SCALE, SCALE, SCALE);
      this.body(pose, queue, state, phone, light, 1.0F);
      boolean slim = state.skin.model() == net.minecraft.world.entity.player.PlayerModelType.SLIM;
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

   /** @param lit how bright the screen is */
   private void body(PoseStack pose, SubmitNodeCollector queue, AvatarRenderState state, Air.Held phone, int light, float lit) {
      boolean near = state.distanceToCameraSq < DETAIL;
      queue.submitCustomGeometry(pose, RenderTypes.entityCutout(ScreenCanvas.WHITE), (entry, vc) -> {
         for (Quad q : BODY) {
            if (near || !q.fine) {
               q.draw(vc, entry, PhoneRenderer.colorOf(q.part, phone.frame(), phone.back()), light);
            }
         }
      });
      int shade = Math.round(255.0F * lit);
      queue.submitCustomGeometry(pose, RenderTypes.text(ScreenCanvas.WHITE), (entry, vc) -> {
         for (Quad q : SCREEN) {
            q.draw(vc, entry, shade, FULL_BRIGHT);
         }
      });
   }

   /** On the clothes, or on its way to or from there. A strap would only be in the way of the cord. */
   private void put(PoseStack pose, SubmitNodeCollector queue, AvatarRenderState state, Air.Held phone, int light) {
      pose.pushPose();
      pose.mulPose(HeadRender.phone(this.getParentModel(), state, phone.left()));
      this.body(pose, queue, state, phone, light, Math.max(MINE.up, Headphones.playing() ? 0.8F : 0.06F));
      if (!phone.look().isEmpty()) {
         Wardrobe.submit(pose, queue, phone.look(), phone.back(), light);
      }

      pose.popPose();
   }

   // ------------------------------------------------------------ the body

   /** Four corners (millimetres, x right, y up, z out of the screen), going round to the left as seen from outside. */
   private record Quad(PhoneModel.Part part, boolean fine, float[] p, float nx, float ny, float nz) {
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
