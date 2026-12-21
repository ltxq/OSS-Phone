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

import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.ossphone.OssPhone;
import dev.ossphone.mixin.GameRendererAccessor;
import java.nio.file.Path;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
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

   public static Screen screen() {
      return Minecraft.getInstance().gui.screen();
   }

   public static void setScreen(Screen screen) {
      Minecraft.getInstance().gui.setScreen(screen);
   }

   public static boolean hudHidden() {
      return Minecraft.getInstance().gui.hud.isHidden();
   }

   public static void toggleHud() {
      Minecraft.getInstance().gui.hud.toggle();
   }

   public static RenderTarget mainTarget() {
      return Minecraft.getInstance().gameRenderer.mainRenderTarget();
   }

   public static long dayTime(ClientLevel level) {
      return level.getOverworldClockTime();
   }

   private static KeyMapping.Category category;

   public static KeyMapping key(String name, int code) {
      if (category == null) {
         category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("ossphone", "main"));
      }

      return KeyMappingHelper.registerKeyMapping(new KeyMapping(name, keyboard(), code, category));
   }

   public static Matrix4f modelView() {
      return new Matrix4f(RenderSystem.getModelViewMatrixCopy());
   }

   /** The projection the hands are drawn with. */
   public static Matrix4f handProjection(Minecraft mc) {
      return ((GameRendererAccessor)mc.gameRenderer).ossphone$hudProjection().getMatrix(new Matrix4f());
   }

   /** Lets the player pick a picture file (wallpaper). */
   public static void pickImage(Consumer<Path> done) {
      Minecraft mc = Minecraft.getInstance();
      // SDL's own file dialog (the game's window library); asked from the main thread, answered on any thread.
      mc.execute(() -> {
         try {
            java.nio.ByteBuffer name = org.lwjgl.system.MemoryUtil.memUTF8("Images");
            java.nio.ByteBuffer pattern = org.lwjgl.system.MemoryUtil.memUTF8("png;jpg;jpeg;bmp;gif");
            org.lwjgl.sdl.SDL_DialogFileFilter.Buffer filters = org.lwjgl.sdl.SDL_DialogFileFilter.calloc(1);
            filters.get(0).name(name).pattern(pattern);
            org.lwjgl.sdl.SDL_DialogFileCallback[] callback = new org.lwjgl.sdl.SDL_DialogFileCallback[1];
            callback[0] = org.lwjgl.sdl.SDL_DialogFileCallback.create((userdata, list, filter) -> {
               Path chosen = null;
               if (list != 0L) {
                  long first = org.lwjgl.system.MemoryUtil.memGetAddress(list);
                  if (first != 0L) {
                     chosen = Path.of(org.lwjgl.system.MemoryUtil.memUTF8(first));
                  }
               }

               mc.execute(() -> {
                  callback[0].free();
                  filters.free();
                  org.lwjgl.system.MemoryUtil.memFree(name);
                  org.lwjgl.system.MemoryUtil.memFree(pattern);
               });
               if (chosen != null) {
                  Path file = chosen;
                  Thread.ofVirtual().start(() -> done.accept(file));
               }
            });
            org.lwjgl.sdl.SDLDialog.SDL_ShowOpenFileDialog(callback[0], 0L, mc.getWindow().handle(), filters, (CharSequence)null, false);
         } catch (Throwable t) {
            OssPhone.LOGGER.warn("OSS Phone: could not open the file picker", t);
         }
      });
   }

}
