package dev.ossphone.mc;

import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.rendertype.PreparedRenderType;
import org.joml.Quaternionfc;

/** Minecraft 26.2 versions of the calls in the 26.3 Mc (see src/mc26.3). */
public final class Mc {
   public static final String VERSION = "26.2";

   private Mc() {
   }

   public static InputConstants.Type keyboard() {
      return InputConstants.Type.KEYSYM;
   }

   public static void rotate(PoseStack pose, Quaternionfc q) {
      pose.mulPose(q);
   }

   public static void rotateDegrees(PoseStack pose, Axis axis, float degrees) {
      pose.mulPose(axis.rotationDegrees(degrees));
   }

   public static void startTextInput(Object owner) {
      Minecraft.getInstance().textInputManager().startTextInput();
   }

   public static void stopTextInput(Object owner) {
      Minecraft.getInstance().textInputManager().stopTextInput();
   }

   public static void grabMouse(Window window, double x, double y) {
      InputConstants.grabOrReleaseMouse(window, InputConstants.CURSOR_DISABLED, x, y);
   }

   public static void releaseMouse(Window window, double x, double y) {
      InputConstants.grabOrReleaseMouse(window, InputConstants.CURSOR_NORMAL, x, y);
   }

   public static TextureTarget colorDepthTarget(String name, int w, int h) {
      return new TextureTarget(name, w, h, true, GpuFormat.RGBA8_UNORM);
   }

   /** 26.2 draws features into whatever the output override points at (as its picture-in-picture renderer does). */
   public static void renderFeaturesInto(Minecraft mc, SubmitNodeStorage storage, TextureTarget target, CommandEncoder encoder) {
      GpuTextureView oldColor = RenderSystem.outputColorTextureOverride;
      GpuTextureView oldDepth = RenderSystem.outputDepthTextureOverride;
      RenderSystem.outputColorTextureOverride = target.getColorTextureView();
      RenderSystem.outputDepthTextureOverride = target.getDepthTextureView();
      try {
         mc.gameRenderer.featureRenderDispatcher().renderAllFeatures(storage);
      } finally {
         RenderSystem.outputColorTextureOverride = oldColor;
         RenderSystem.outputDepthTextureOverride = oldDepth;
      }
   }

   /** 26.2 gives no pass to draw in after the hands, so the phone body opens its own on the same picture. */
   public static RenderPass openOutputPass(String label) {
      RenderTarget main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
      GpuTextureView color = RenderSystem.outputColorTextureOverride != null ? RenderSystem.outputColorTextureOverride : main.getColorTextureView();
      GpuTextureView depth = RenderSystem.outputDepthTextureOverride != null ? RenderSystem.outputDepthTextureOverride : main.getDepthTextureView();
      return RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> label, color, Optional.empty(), depth, OptionalDouble.empty());
   }

   public static void setPipeline(RenderPass pass, RenderPipeline pipeline) {
      pass.setPipeline(pipeline);
   }

   public static void bindTextures(RenderPass pass, PreparedRenderType prepared) {
      for (PreparedRenderType.Texture t : prepared.textures()) {
         pass.bindTexture(t.name(), t.textureView(), t.sampler());
      }
   }
}
