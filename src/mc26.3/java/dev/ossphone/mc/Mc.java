package dev.ossphone.mc;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.rendertype.PreparedRenderType;
import org.joml.Quaternionfc;

/**
 * The few game calls that differ between Minecraft versions. Each version has its own copy of this class
 * (src/mc&lt;version&gt;/java); shared code calls only these.
 */
public final class Mc {
   public static final String VERSION = "26.3";

   private Mc() {
   }

   public static InputConstants.Type keyboard() {
      return InputConstants.Type.KEYBOARD;
   }

   public static void rotate(PoseStack pose, Quaternionfc q) {
      pose.rotate(q);
   }

   public static void rotateDegrees(PoseStack pose, Axis axis, float degrees) {
      pose.rotateDegrees(axis, degrees);
   }

   public static void startTextInput(Object owner) {
      Minecraft.getInstance().textInputManager().startTextInput(owner);
   }

   public static void stopTextInput(Object owner) {
      Minecraft.getInstance().textInputManager().stopTextInput(owner);
   }

   /** Hides the cursor and keeps it where it is (relative motion, like playing). */
   public static void grabMouse(Window window, double x, double y) {
      InputConstants.grabMouse(window, x, y);
   }

   public static void releaseMouse(Window window, double x, double y) {
      InputConstants.releaseMouse(window, x, y);
   }

   /** An offscreen picture with a depth buffer. */
   public static TextureTarget colorDepthTarget(String name, int w, int h) {
      return new TextureTarget(name, w, h, GpuFormat.RGBA8_UNORM, GpuFormat.D32_FLOAT);
   }

   /** Draws everything submitted to {@code storage} into {@code target}. */
   public static void renderFeaturesInto(Minecraft mc, SubmitNodeStorage storage, TextureTarget target, CommandEncoder encoder) {
      FeatureRenderDispatcher.PreparedFrame frame = mc.gameRenderer.featureRenderDispatcher().prepareFrame(storage);
      try (frame;
           RenderPass pass = encoder.createRenderPass(() -> "ossphone selfie", target.getColorTextureView(), Optional.empty(), target.getDepthTextureView(), OptionalDouble.empty())) {
         RenderSystem.bindDefaultUniforms(pass);
         FeatureRenderDispatcher.renderAllFeatures(pass, frame);
      }
   }

   public static void setPipeline(RenderPass pass, RenderPipeline pipeline) {
      pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
   }

   public static void bindTextures(RenderPass pass, PreparedRenderType prepared) {
      for (PreparedRenderType.Texture t : prepared.textures()) {
         pass.setUniform(t.name(), t.textureView(), t.sampler());
      }
   }
}
