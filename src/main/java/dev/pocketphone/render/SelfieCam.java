package dev.pocketphone.render;

import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import dev.pocketphone.PocketPhone;
import java.awt.image.BufferedImage;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.Projection;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Matrix4fStack;
import org.joml.Quaternionf;

/**
 * The front camera of a video call: draws the player's own character, facing the lens, into a small picture of its
 * own (the same way the game draws the player in the inventory). The game view is never turned around, so the player
 * keeps playing while on a call.
 */
public final class SelfieCam {
   public static final int W = 270;
   public static final int H = 480;
   private static final long MIN_GAP_MS = 60L;
   /** Cleared to this colour, then keyed out: the copy back from the GPU comes without transparency. */
   private static final org.joml.Vector4fc KEY = new org.joml.Vector4f(1.0F, 0.0F, 1.0F, 1.0F);
   private static final int KEY_RGB = 0xFF00FF;
   private static TextureTarget target;
   private static ProjectionMatrixBuffer projectionBuffer;
   private static final Projection PROJECTION = new Projection();
   private static final SubmitNodeStorage STORAGE = new SubmitNodeStorage();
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

      if (!wanted || pending || mc.player == null || mc.level == null || now - lastAt < MIN_GAP_MS) {
         return;
      }

      wanted = false;
      lastAt = now;
      try {
         draw(mc, mc.player);
         pending = true;
         pendingSince = now;
         Screenshot.takeScreenshot(target, SelfieCam::receive);
      } catch (RuntimeException | LinkageError e) {
         pending = false;
         if (!errorLogged) {
            errorLogged = true;
            PocketPhone.LOGGER.warn("Pocket Phone front camera failed", e);
         }
      }
   }

   private static void receive(NativeImage native_) {
      try (native_) {
         int w = native_.getWidth();
         int h = native_.getHeight();
         int[] px = native_.getPixels();
         for (int i = 0; i < px.length; i++) {
            if ((px[i] & 0xFFFFFF) == KEY_RGB) {
               px[i] = 0;
            } else {
               px[i] |= 0xFF000000;
            }
         }

         BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
         img.setRGB(0, 0, w, h, px, 0, w);
         image = img;
      } finally {
         pending = false;
      }
   }

   private static void draw(Minecraft mc, LocalPlayer p) {
      if (target == null) {
         target = new TextureTarget("pocketphone selfie", W, H, GpuFormat.RGBA8_UNORM, GpuFormat.D32_FLOAT);
         projectionBuffer = new ProjectionMatrixBuffer("pocketphone selfie");
      }

      EntityRenderState state = extract(mc, p);
      CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
      encoder.clearColorAndDepthTextures(target.getColorTexture(), KEY, target.getDepthTexture(), 0.0);
      PROJECTION.setupOrtho(-1000.0F, 1000.0F, W, H, true);
      RenderSystem.backupProjectionMatrix();
      RenderSystem.setProjectionMatrix(projectionBuffer.getBuffer(PROJECTION), ProjectionType.ORTHOGRAPHIC);
      Matrix4fStack modelView = RenderSystem.getModelViewStack();
      modelView.pushMatrix();
      modelView.identity();
      try {
         mc.gameRenderer.lighting().setupFor(Lighting.Entry.ENTITY_IN_UI);
         PoseStack pose = new PoseStack();
         // Head and shoulders fill the picture, like a phone held at arm's length.
         float scale = Tune.get("vsc", 330.0F);
         pose.translate(W / 2.0F, H / 2.0F, 0.0F);
         pose.scale(scale, scale, -scale);
         pose.translate(Tune.get("vtx", 0.0F), Tune.get("vty", 1.42F), 0.0F);
         pose.rotate(new Quaternionf().rotateZ((float)Math.PI));
         CameraRenderState camera = new CameraRenderState();
         camera.orientation = new Quaternionf().rotateY((float)Math.PI);
         mc.getEntityRenderDispatcher().submit(state, camera, 0.0, 0.0, 0.0, pose, STORAGE);
         FeatureRenderDispatcher.PreparedFrame frame = mc.gameRenderer.featureRenderDispatcher().prepareFrame(STORAGE);
         try (frame;
              RenderPass pass = encoder.createRenderPass(() -> "pocketphone selfie", target.getColorTextureView(), Optional.empty(), target.getDepthTextureView(), OptionalDouble.empty())) {
            RenderSystem.bindDefaultUniforms(pass);
            FeatureRenderDispatcher.renderAllFeatures(pass, frame);
         }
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
         float turn = Math.max(-30.0F, Math.min(30.0F, net.minecraft.util.Mth.wrapDegrees(head - body))) * 0.5F;
         p.yBodyRot = face;
         p.yBodyRotO = face;
         p.setYRot(face + turn);
         p.yRotO = face + turn;
         p.yHeadRot = face + turn;
         p.yHeadRotO = face + turn;
         float pitch = Math.max(-35.0F, Math.min(35.0F, xRot));
         p.setXRot(pitch);
         p.xRotO = pitch;
         EntityRenderState state = mc.getEntityRenderDispatcher().getRenderer(p).createRenderState(p, 1.0F);
         state.shadowPieces.clear();
         state.outlineColor = 0;
         // Lit like a phone camera's own exposure: the face stays clear at night and in caves.
         state.lightCoords = 0xF000F0;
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
