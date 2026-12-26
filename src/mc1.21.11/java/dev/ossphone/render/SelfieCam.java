package dev.ossphone.render;

import dev.ossphone.mc.Mc;
import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.ossphone.OssPhone;
import dev.ossphone.camera.Shot;
import java.awt.image.BufferedImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.CachedPerspectiveProjectionMatrixBuffer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.state.CameraRenderState;
import org.joml.Matrix4fStack;
import org.joml.Quaternionf;

/**
 * The front camera of a video call: draws the player's own character, facing the lens, into a small picture of its
 * own (the same way the game draws the player in the inventory). The game view is never turned around, so the player
 * keeps playing while on a call. Minecraft 1.21.11 version: other names, and depth runs the other way.
 */
public final class SelfieCam {
   /** The size of the picture being drawn: follows the quality of video calls. */
   private static int w;
   private static int h;
   /** Cleared to this colour, then keyed out: the copy back from the GPU comes without transparency. */
   private static final int KEY_RGB = SelfieShots.KEY_RGB;
   private static TextureTarget target;
   private static CachedPerspectiveProjectionMatrixBuffer projection;
   /** Where the lens is for the picture being drawn. */
   private static SelfieAngle angle = SelfieAngle.USUAL;
   private static boolean drawing;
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
         target = new TextureTarget("ossphone selfie", w, h, true);
         projection = new CachedPerspectiveProjectionMatrixBuffer("ossphone selfie", 0.05F, 20.0F);
      }

      EntityRenderState state = extract(mc, p);
      CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
      encoder.clearColorAndDepthTextures(target.getColorTexture(), 0xFF000000 | KEY_RGB, target.getDepthTexture(), 1.0);
      GpuTextureView oldColor = RenderSystem.outputColorTextureOverride;
      GpuTextureView oldDepth = RenderSystem.outputDepthTextureOverride;
      RenderSystem.outputColorTextureOverride = target.getColorTextureView();
      RenderSystem.outputDepthTextureOverride = target.getDepthTextureView();
      RenderSystem.backupProjectionMatrix();
      RenderSystem.setProjectionMatrix(projection.getBuffer(w, h, angle.view()), ProjectionType.PERSPECTIVE);
      Matrix4fStack modelView = RenderSystem.getModelViewStack();
      modelView.pushMatrix();
      modelView.identity();
      modelView.scale(1.0F, -1.0F, 1.0F);
      try {
         mc.gameRenderer.getLighting().setupFor(Lighting.Entry.ENTITY_IN_UI);
         PoseStack pose = new PoseStack();
         // Head and shoulders fill the picture, as if the lens were at the end of the player's arm. Up is down here, as
         // in the inventory, whose light is used; the view above turns it over.
         pose.translate(0.0F, 0.0F, -angle.distance());
         // Held up, the lens looks down; held to a side, it looks back.
         Mc.rotate(pose, new Quaternionf().rotateX(-(float)Math.toRadians(angle.up())).rotateY((float)Math.toRadians(angle.side())));
         pose.scale(1.0F, 1.0F, -1.0F);
         pose.translate(0.0F, SelfieAngle.NECK, 0.0F);
         Mc.rotate(pose, new Quaternionf().rotateZ((float)Math.PI));
         CameraRenderState camera = new CameraRenderState();
         camera.orientation = new Quaternionf().rotateY((float)Math.PI);
         FeatureRenderDispatcher features = mc.gameRenderer.getFeatureRenderDispatcher();
         mc.getEntityRenderDispatcher().submit(state, camera, 0.0, 0.0, 0.0, pose, features.getSubmitNodeStorage());
         features.renderAllFeatures();
         mc.renderBuffers().bufferSource().endBatch();
      } finally {
         modelView.popMatrix();
         RenderSystem.restoreProjectionMatrix();
         RenderSystem.outputColorTextureOverride = oldColor;
         RenderSystem.outputDepthTextureOverride = oldDepth;
      }
   }

   /** The player's render state turned to face the lens; the head keeps the player's real up/down look. */
   private static EntityRenderState extract(Minecraft mc, LocalPlayer p) {
      float body = p.yBodyRot;
      float bodyO = p.yBodyRotO;
      float yRot = p.getYRot();
      float yRotO = p.yRotO;
      float head = p.yHeadRot;
      float headO = p.yHeadRotO;
      float xRot = p.getXRot();
      float xRotO = p.xRotO;
      // Between two ticks, as the game draws everybody else: with the ticks alone every fifth picture would stand still.
      float part = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
      try {
         float face = 180.0F;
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
         EntityRenderState state = mc.getEntityRenderDispatcher().getRenderer(p).createRenderState(p, part);
         state.shadowPieces.clear();
         state.outlineColor = 0;
         // Lit like a phone camera's own exposure: the face stays clear at night and in caves.
         state.lightCoords = 0xF000F0;
         if (state instanceof net.minecraft.client.renderer.entity.state.ArmedEntityRenderState armed) {
            // That hand is at the lens, holding the phone: nothing else is in it.
            (dev.ossphone.OssConfig.get().leftHand() ? armed.leftHandItemState : armed.rightHandItemState).clear();
         }

         return state;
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
