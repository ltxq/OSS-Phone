package dev.ossphone.render;

import dev.ossphone.mc.Mc;
import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import dev.ossphone.OssPhone;
import java.awt.image.BufferedImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.Projection;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Matrix4fStack;
import org.joml.Quaternionf;

/**
 * The front camera of a video call: draws the player's own character, facing the lens, into a small picture of its
 * own (the same way the game draws the player in the inventory). The game view is never turned around, so the player
 * keeps playing while on a call.
 */
public final class SelfieCam {
   /** The size of the picture being drawn: follows the quality of video calls. */
   private static int w;
   private static int h;
   /** Cleared to this colour, then keyed out: the copy back from the GPU comes without transparency. */
   private static final org.joml.Vector4fc KEY = new org.joml.Vector4f(1.0F, 0.0F, 1.0F, 1.0F);
   private static final int KEY_RGB = 0xFF00FF;
   private static TextureTarget target;
   private static ProjectionMatrixBuffer projectionBuffer;
   private static final Projection PROJECTION = new Projection();
   private static final SubmitNodeStorage STORAGE = new SubmitNodeStorage();
   /** Where the lens is for the picture being drawn. */
   private static SelfieAngle angle = SelfieAngle.USUAL;
   private static boolean drawing;
   private static volatile boolean wanted;
   private static volatile boolean pending;
   private static volatile long pendingSince;
   private static long lastAt;
   private static boolean errorLogged;
   private static volatile BufferedImage image;

   private SelfieCam() {
   }

   /** Any thread: asks for a new picture (ask again for each one). */
   public static void request() {
      wanted = true;
   }

   /** The newest picture: the character on a transparent background, or null. */
   public static BufferedImage latest() {
      return image;
   }

   /** Render thread, once per frame after the GUI. */
   public static void renderFrame(Minecraft mc) {
      long now = System.currentTimeMillis();
      if (pending && now - pendingSince > 1500L) {
         pending = false;
      }

      long gap = dev.ossphone.comms.VideoQuality.now().gap();
      if (!wanted || pending || mc.player == null || mc.level == null || now - lastAt < gap - 8L) {
         return;
      }

      wanted = false;
      lastAt = Math.max(lastAt + gap, now - 8L);
      try {
         draw(mc, mc.player);
         pending = true;
         pendingSince = now;
         Screenshot.takeScreenshot(target, SelfieCam::receive);
      } catch (RuntimeException | LinkageError e) {
         pending = false;
         if (!errorLogged) {
            errorLogged = true;
            OssPhone.LOGGER.warn("OSS Phone front camera failed", e);
         }
      }
   }

   private static void receive(NativeImage native_) {
      int iw = native_.getWidth();
      int ih = native_.getHeight();
      int[] px;
      try (native_) {
         px = native_.getPixels();
      }

      // The rest does not need the game's thread.
      Thread.ofVirtual().start(() -> {
         try {
            for (int i = 0; i < px.length; i++) {
               if ((px[i] & 0xFFFFFF) == KEY_RGB) {
                  px[i] = 0;
               } else {
                  px[i] |= 0xFF000000;
               }
            }

            // The pixels themselves, not a copy.
            var model = (java.awt.image.DirectColorModel)java.awt.image.ColorModel.getRGBdefault();
            var raster = java.awt.image.Raster.createPackedRaster(new java.awt.image.DataBufferInt(px, iw * ih), iw, ih, iw, model.getMasks(), null);
            image = new BufferedImage(model, raster, false, null);
         } finally {
            pending = false;
         }
      });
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
         target = Mc.colorDepthTarget("ossphone selfie", w, h);
         projectionBuffer = new ProjectionMatrixBuffer("ossphone selfie");
      }

      EntityRenderState state = extract(mc, p);
      CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
      encoder.clearColorAndDepthTextures(target.getColorTexture(), KEY, target.getDepthTexture(), 0.0);
      PROJECTION.setupPerspective(0.05F, 20.0F, angle.view(), w, h);
      RenderSystem.backupProjectionMatrix();
      RenderSystem.setProjectionMatrix(projectionBuffer.getBuffer(PROJECTION), ProjectionType.PERSPECTIVE);
      Matrix4fStack modelView = RenderSystem.getModelViewStack();
      modelView.pushMatrix();
      modelView.identity();
      modelView.scale(1.0F, -1.0F, 1.0F);
      try {
         mc.gameRenderer.lighting().setupFor(Lighting.Entry.ENTITY_IN_UI);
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
         mc.getEntityRenderDispatcher().submit(state, camera, 0.0, 0.0, 0.0, pose, STORAGE);
         Mc.renderFeaturesInto(mc, STORAGE, target, encoder);
      } finally {
         modelView.popMatrix();
         RenderSystem.restoreProjectionMatrix();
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
      try {
         float face = 180.0F;
         // A little of the real head turn (relative to the body) so the picture feels alive.
         float turn = Math.max(-30.0F, Math.min(30.0F, net.minecraft.util.Mth.wrapDegrees(head - body))) * 0.5F + angle.side();
         p.yBodyRot = face;
         p.yBodyRotO = face;
         p.setYRot(face + turn);
         p.yRotO = face + turn;
         p.yHeadRot = face + turn;
         p.yHeadRotO = face + turn;
         // Looking straight ahead is looking into the lens, wherever it is held.
         float pitch = Math.max(-35.0F, Math.min(35.0F, xRot)) * 0.7F - angle.up() * 0.8F;
         p.setXRot(pitch);
         p.xRotO = pitch;
         EntityRenderState state = mc.getEntityRenderDispatcher().getRenderer(p).createRenderState(p, 1.0F);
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
