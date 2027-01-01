package dev.ossphone.render;

//? if >=1.21.2 {
import com.mojang.blaze3d.ProjectionType;
//?}
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
//? if >=1.21.5 {
import com.mojang.renderpearl.api.commands.CommandEncoder;
//?}
import dev.ossphone.OssPhone;
import dev.ossphone.camera.Shot;
import dev.ossphone.mc.Mc;
import java.awt.image.BufferedImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
//? if >=1.21.2 {
import net.minecraft.client.renderer.entity.state.EntityRenderState;
//?}
import org.joml.Matrix4fStack;
import org.joml.Quaternionf;
//? if >=1.21.9 {
import net.minecraft.client.renderer.state.level.CameraRenderState;
//?}
//? if >=26 {
import net.minecraft.client.renderer.Projection;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
//?}
//? if >=26.2 {
import net.minecraft.client.renderer.SubmitNodeStorage;
//?}
//? if >=1.21.6 <26.2 {
/*import com.mojang.renderpearl.api.textures.GpuTextureView;
*///?}
//? if >=1.21.9 <26.2 {
/*import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
*///?}
//? if >=1.21.6 <26 {
/*import net.minecraft.client.renderer.CachedPerspectiveProjectionMatrixBuffer;
*///?}

/**
 * The front camera of a video call: draws the player's own character, facing the lens, into a small picture of its
 * own (the same way the game draws the player in the inventory). The game view is never turned around, so the player
 * keeps playing while on a call. Before 26.2 depth runs the other way.
 */
public final class SelfieCam {
   /** The size of the picture being drawn: follows the quality of video calls. */
   private static int w;
   private static int h;
   /** Cleared to this colour, then keyed out: the copy back from the GPU comes without transparency. */
   //? if >=26.2 {
   private static final org.joml.Vector4fc KEY = new org.joml.Vector4f(1.0F, 0.0F, 1.0F, 1.0F);
   //?}
   private static final int KEY_RGB = SelfieShots.KEY_RGB;
   private static TextureTarget target;
   //? if >=26 {
   private static ProjectionMatrixBuffer projectionBuffer;
   private static final Projection PROJECTION = new Projection();
   //?} elif >=1.21.6 {
   /*private static CachedPerspectiveProjectionMatrixBuffer projection;
   *///?}
   //? if >=26.2 {
   private static final SubmitNodeStorage STORAGE = new SubmitNodeStorage();
   //?}
   /** Where the lens is for the picture being drawn. */
   private static SelfieAngle angle = SelfieAngle.USUAL;
   private static boolean drawing;
   /** Where the player's body really faces; in the picture it faces the lens. */
   private static float yaw;
   private static boolean errorLogged;

   private SelfieCam() {
   }

   /** Any thread: asks for a new picture (ask again for each one). */
   public static void request() {
      SelfieShots.want();
   }

   /** The newest picture: the character on a transparent background, or null. */
   public static BufferedImage latest() {
      Shot s = SelfieShots.newest();
      return s == null ? null : s.image();
   }

   /** The same, with the time it shows. */
   public static Shot shot() {
      return SelfieShots.newest();
   }

   /** Render thread, once per frame after the GUI. */
   public static void renderFrame(Minecraft mc) {
      long at = SelfieShots.due(mc);
      if (at < 0L) {
         return;
      }

      try {
         draw(mc, mc.player);
         SelfieShots.take(target, at);
      } catch (RuntimeException | LinkageError e) {
         if (!errorLogged) {
            errorLogged = true;
            OssPhone.LOGGER.warn("OSS Phone front camera failed", e);
         }
      }
   }

   /** Where the lens is for that picture. */
   public static SelfieAngle angle() {
      return angle;
   }

   static float yaw() {
      return yaw;
   }

   /** The picture for a call is being drawn now: the arm holds the lens, and no phone is to be seen. Render thread. */
   public static boolean drawing() {
      return drawing;
   }

   private static void draw(Minecraft mc, LocalPlayer p) {
      angle = dev.ossphone.OssConfig.get().selfieAngle();
      drawing = true;
      try {
         drawPlayer(mc, p);
      } finally {
         drawing = false;
      }
   }

   private static void drawPlayer(Minecraft mc, LocalPlayer p) {
      dev.ossphone.comms.VideoQuality q = dev.ossphone.comms.VideoQuality.now();
      if (target != null && (w != q.w || h != q.h)) {
         target.destroyBuffers();
         target = null;
      }

      w = q.w;
      h = q.h;
      if (target == null) {
         //? if >=26.2 {
         target = Mc.colorDepthTarget("ossphone selfie", w, h);
         //?} elif >=1.21.5 {
         /*target = new TextureTarget("ossphone selfie", w, h, true);
         *///?} else {
         /*target = Mc.depthTarget(w, h);
         *///?}
         //? if >=26 {
         projectionBuffer = new ProjectionMatrixBuffer("ossphone selfie");
         //?} elif >=1.21.6 {
         /*projection = new CachedPerspectiveProjectionMatrixBuffer("ossphone selfie", 0.05F, 20.0F);
         *///?}
      }

      //? if >=1.21.2 {
      EntityRenderState state = extract(mc, p);
      //?}
      //? if >=1.21.5 {
      CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
      //?}
      //? if >=26.2 {
      encoder.clearColorAndDepthTextures(target.getColorTexture(), KEY, target.getDepthTexture(), 0.0);
      //?} elif <1.21.6 {
      /*//? if >=1.21.5 {
      encoder.clearColorAndDepthTextures(target.getColorTexture(), 0xFF000000 | KEY_RGB, target.getDepthTexture(), 1.0);
      //?} else {
      /^target.setClearColor(1.0F, 0.0F, 1.0F, 1.0F);
      //? if >=1.21.2 {
      target.clear();
      //?} else {
      /^target.clear(Minecraft.ON_OSX);
      ^///?}
      ^///?}
      // The game draws players into its own picture: for the moment it is this one.
      var main = mc.getMainRenderTarget();
      ((dev.ossphone.mixin.MainTargetAccessor)mc).ossphone$mainRenderTarget(target);
      //? if <1.21.5 {
      /^target.bindWrite(true);
      ^///?}
      *///?} else {
      /*encoder.clearColorAndDepthTextures(target.getColorTexture(), 0xFF000000 | KEY_RGB, target.getDepthTexture(), 1.0);
      GpuTextureView oldColor = RenderSystem.outputColorTextureOverride;
      GpuTextureView oldDepth = RenderSystem.outputDepthTextureOverride;
      RenderSystem.outputColorTextureOverride = target.getColorTextureView();
      RenderSystem.outputDepthTextureOverride = target.getDepthTextureView();
      *///?}
      RenderSystem.backupProjectionMatrix();
      //? if >=26 {
      PROJECTION.setupPerspective(0.05F, 20.0F, angle.view(), w, h);
      RenderSystem.setProjectionMatrix(projectionBuffer.getBuffer(PROJECTION), ProjectionType.PERSPECTIVE);
      //?} elif >=1.21.6 {
      /*RenderSystem.setProjectionMatrix(projection.getBuffer(w, h, angle.view()), ProjectionType.PERSPECTIVE);
      *///?} else {
      /*var view = new org.joml.Matrix4f().perspective((float)Math.toRadians(angle.view()), (float)w / h, 0.05F, 20.0F);
      //? if >=1.21.2 {
      RenderSystem.setProjectionMatrix(view, ProjectionType.PERSPECTIVE);
      //?} else {
      /^RenderSystem.setProjectionMatrix(view, com.mojang.blaze3d.vertex.VertexSorting.DISTANCE_TO_ORIGIN);
      ^///?}
      *///?}
      //? if >=1.21 {
      Matrix4fStack modelView = RenderSystem.getModelViewStack();
      //?} else {
      /*PoseStack modelView = RenderSystem.getModelViewStack();
      *///?}
      //? if >=1.21 {
      modelView.pushMatrix();
      modelView.identity();
      //?} else {
      /*modelView.pushPose();
      modelView.setIdentity();
      *///?}
      modelView.scale(1.0F, -1.0F, 1.0F);
      //? if <1.21.2 {
      /*RenderSystem.applyModelViewMatrix();
      *///?}
      try {
         //? if >=26.2 {
         mc.gameRenderer.lighting().setupFor(Lighting.Entry.ENTITY_IN_UI);
         //?} elif >=1.21.6 {
         /*mc.gameRenderer.getLighting().setupFor(Lighting.Entry.ENTITY_IN_UI);
         *///?} else {
         /*Lighting.setupForEntityInInventory();
         *///?}
         PoseStack pose = new PoseStack();
         // Head and shoulders fill the picture, as if the lens were at the end of the player's arm. Up is down here, as
         // in the inventory, whose light is used; the view above turns it over.
         pose.translate(0.0F, 0.0F, -angle.distance());
         // Held up, the lens looks down; held to a side, it looks back.
         Mc.rotate(pose, new Quaternionf().rotateX(-(float)Math.toRadians(angle.up())).rotateY((float)Math.toRadians(angle.side())));
         pose.scale(1.0F, 1.0F, -1.0F);
         pose.translate(0.0F, SelfieAngle.NECK, 0.0F);
         Mc.rotate(pose, new Quaternionf().rotateZ((float)Math.PI));
         //? if >=1.21.9 {
         CameraRenderState camera = new CameraRenderState();
         camera.orientation = new Quaternionf().rotateY((float)Math.PI);
         //?}
         //? if >=26.2 {
         mc.getEntityRenderDispatcher().submit(state, camera, 0.0, 0.0, 0.0, pose, STORAGE);
         Mc.renderFeaturesInto(mc, STORAGE, target, encoder);
         //?} elif <1.21.9 {
         /*var players = mc.getEntityRenderDispatcher();
         Quaternionf orientation = players.cameraOrientation();
         players.overrideCameraOrientation(new Quaternionf().rotateY((float)Math.PI));
         players.setRenderShadow(false);
         var buffers = mc.renderBuffers().bufferSource();
         //? if >=1.21.5 {
         players.render(state, 0.0, 0.0, 0.0, pose, buffers, 0xF000F0);
         //?} elif >=1.21.2 {
         /^// Not by the dispatcher, which would ask the player anew: that hand would have its things again.
         @SuppressWarnings("unchecked")
         var renderer = (net.minecraft.client.renderer.entity.EntityRenderer<LocalPlayer, EntityRenderState>)(Object)players.getRenderer(p);
         var offset = renderer.getRenderOffset(state);
         pose.translate(offset.x(), offset.y(), offset.z());
         renderer.render(state, pose, buffers, 0xF000F0);
         ^///?} else {
         /^faced(mc, p, part -> players.render(p, 0.0, 0.0, 0.0, 0.0F, part, pose, buffers, 0xF000F0));
         ^///?}
         buffers.endBatch();
         players.setRenderShadow(true);
         players.overrideCameraOrientation(orientation);
         *///?} else {
         /*FeatureRenderDispatcher features = mc.gameRenderer.getFeatureRenderDispatcher();
         mc.getEntityRenderDispatcher().submit(state, camera, 0.0, 0.0, 0.0, pose, features.getSubmitNodeStorage());
         features.renderAllFeatures();
         mc.renderBuffers().bufferSource().endBatch();
         *///?}
      } finally {
         //? if >=1.21 {
         modelView.popMatrix();
         //?} else {
         /*modelView.popPose();
         *///?}
         //? if <1.21.2 {
         /*RenderSystem.applyModelViewMatrix();
         *///?}
         RenderSystem.restoreProjectionMatrix();
         //? if <1.21.6 {
         /*Lighting.setupFor3DItems();
         ((dev.ossphone.mixin.MainTargetAccessor)mc).ossphone$mainRenderTarget(main);
         *///?}
         //? if <1.21.5 {
         /*main.bindWrite(true);
         *///?}
         //? if >=1.21.6 <26.2 {
         /*RenderSystem.outputColorTextureOverride = oldColor;
         RenderSystem.outputDepthTextureOverride = oldDepth;
         *///?}
      }
   }

   /** The player's render state turned to face the lens; the head keeps the player's real up/down look. */
   //? if >=1.21.2 {
   private static EntityRenderState extract(Minecraft mc, LocalPlayer p) {
   //?} else {
   /*private static void faced(Minecraft mc, LocalPlayer p, it.unimi.dsi.fastutil.floats.FloatConsumer draw) {
   *///?}
      float body = p.yBodyRot;
      float bodyO = p.yBodyRotO;
      float yRot = p.getYRot();
      float yRotO = p.yRotO;
      float head = p.yHeadRot;
      float headO = p.yHeadRotO;
      float xRot = p.getXRot();
      float xRotO = p.xRotO;
      // Between two ticks, as the game draws everybody else: with the ticks alone every fifth picture would stand still.
      float part = dev.ossphone.mc.Mc.part(mc, false);
      try {
         float face = 180.0F;
         yaw = net.minecraft.util.Mth.rotLerp(part, bodyO, body);
         // A little of the real head turn (relative to the body) so the picture feels alive.
         float turn = Math.max(-30.0F, Math.min(30.0F, net.minecraft.util.Mth.wrapDegrees(net.minecraft.util.Mth.rotLerp(part, headO, head) - net.minecraft.util.Mth.rotLerp(part, bodyO, body)))) * 0.5F + angle.side();
         p.yBodyRot = face;
         p.yBodyRotO = face;
         p.setYRot(face + turn);
         p.yRotO = face + turn;
         p.yHeadRot = face + turn;
         p.yHeadRotO = face + turn;
         // Looking straight ahead is looking into the lens, wherever it is held.
         float pitch = Math.max(-35.0F, Math.min(35.0F, net.minecraft.util.Mth.lerp(part, xRotO, xRot))) * 0.7F - angle.up() * 0.8F;
         p.setXRot(pitch);
         p.xRotO = pitch;
         //? if <1.21.2 {
         /*draw.accept(part);
         *///?} else {
         EntityRenderState state = mc.getEntityRenderDispatcher().getRenderer(p).createRenderState(p, part);
         // Lit like a phone camera's own exposure: the face stays clear at night and in caves.
         //? if >=1.21.9 {
         state.shadowPieces.clear();
         state.outlineColor = 0;
         state.lightCoords = 0xF000F0;
         //?} else {
         /*((net.minecraft.client.renderer.entity.state.LivingEntityRenderState)state).appearsGlowing = false;
         *///?}
         //? if >=1.21.4 {
         if (state instanceof net.minecraft.client.renderer.entity.state.ArmedEntityRenderState armed) {
            // That hand is at the lens, holding the phone: nothing else is in it.
            (dev.ossphone.OssConfig.get().leftHand() ? armed.leftHandItemState : armed.rightHandItemState).clear();
         }
         //?} else {
         /*if (state instanceof net.minecraft.client.renderer.entity.state.LivingEntityRenderState armed) {
            // That hand is at the lens, holding the phone: nothing else is in it.
            if (dev.ossphone.OssConfig.get().leftHand()) {
               armed.leftHandItem = net.minecraft.world.item.ItemStack.EMPTY;
               armed.leftHandItemModel = null;
            } else {
               armed.rightHandItem = net.minecraft.world.item.ItemStack.EMPTY;
               armed.rightHandItemModel = null;
            }
         }
         *///?}

         return state;
         //?}
      } finally {
         p.yBodyRot = body;
         p.yBodyRotO = bodyO;
         p.setYRot(yRot);
         p.yRotO = yRotO;
         p.yHeadRot = head;
         p.yHeadRotO = headO;
         p.setXRot(xRot);
         p.xRotO = xRotO;
      }
   }
}
