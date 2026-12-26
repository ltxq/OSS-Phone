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
   /** The picture a flat item is made of, or null. */
   public static net.minecraft.client.renderer.texture.SpriteContents picture(net.minecraft.client.renderer.item.ItemStackRenderState model) {
      var m = model.pickParticleMaterial(net.minecraft.util.RandomSource.create());
      return m == null ? null : m.sprite().contents();
   }

   public static final String VERSION = "26.3";

   private Mc() {
   }

   public static net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry<net.minecraft.network.RegistryFriendlyByteBuf> packetsToServer() {
      return net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.serverboundPlay();
   }

   public static net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry<net.minecraft.network.RegistryFriendlyByteBuf> packetsToClient() {
      return net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundPlay();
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

   /** Draws the world once more into the main target, as the player looks now, without hands: as for the game's panorama. */
   public static void drawWorld(Minecraft mc) {
      var renderer = mc.gameRenderer;
      renderer.setRenderBlockOutline(false);
      renderer.mainCamera().enablePanoramicMode();
      try {
         renderer.update(mc.getDeltaTracker());
         renderer.extract(mc.getDeltaTracker(), true);
         renderer.renderLevel();
      } finally {
         renderer.mainCamera().disablePanoramicMode();
         renderer.setRenderBlockOutline(true);
      }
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
   public static void pickFiles(String label, String[] kinds, boolean many, Consumer<java.util.List<Path>> done) {
      Minecraft mc = Minecraft.getInstance();
      // SDL's own file dialog (the game's window library); asked from the main thread, answered on any thread.
      mc.execute(() -> {
         try {
            java.nio.ByteBuffer name = org.lwjgl.system.MemoryUtil.memUTF8(label);
            java.nio.ByteBuffer pattern = org.lwjgl.system.MemoryUtil.memUTF8(String.join(";", kinds));
            org.lwjgl.sdl.SDL_DialogFileFilter.Buffer filters = org.lwjgl.sdl.SDL_DialogFileFilter.calloc(1);
            filters.get(0).name(name).pattern(pattern);
            org.lwjgl.sdl.SDL_DialogFileCallback[] callback = new org.lwjgl.sdl.SDL_DialogFileCallback[1];
            callback[0] = org.lwjgl.sdl.SDL_DialogFileCallback.create((userdata, list, filter) -> {
               java.util.List<Path> chosen = new java.util.ArrayList<>();
               if (list != 0L) {
                  // The list ends with a null.
                  long file;
                  for (long at = list; (file = org.lwjgl.system.MemoryUtil.memGetAddress(at)) != 0L; at += org.lwjgl.system.Pointer.POINTER_SIZE) {
                     chosen.add(Path.of(org.lwjgl.system.MemoryUtil.memUTF8(file)));
                  }
               }

               mc.execute(() -> {
                  callback[0].free();
                  filters.free();
                  org.lwjgl.system.MemoryUtil.memFree(name);
                  org.lwjgl.system.MemoryUtil.memFree(pattern);
               });
               if (!chosen.isEmpty()) {
                  Thread.ofVirtual().start(() -> done.accept(chosen));
               }
            });
            org.lwjgl.sdl.SDLDialog.SDL_ShowOpenFileDialog(callback[0], 0L, mc.getWindow().handle(), filters, (CharSequence)null, many);
         } catch (Throwable t) {
            OssPhone.LOGGER.warn("OSS Phone: could not open the file picker", t);
         }
      });
   }

   // ------------------------------------------------------------ the camera's copies of the frame

   private static RenderPipeline depthPipeline;

   /** An offscreen picture without a depth buffer. */
   public static TextureTarget colorTarget(String name, int w, int h) {
      return new TextureTarget(name, w, h, GpuFormat.RGBA8_UNORM, null);
   }

   /** Draws a target, larger or smaller, into another one. */
   /** Used again and again: a new one for every picture is work for the graphics card. Render thread. */
   private static final java.util.ArrayDeque<com.mojang.renderpearl.api.buffers.GpuBuffer> PIXELS = new java.util.ArrayDeque<>();

   /**
    * Render thread: brings the pixels of a target back, as the graphics card has them (red in the lowest byte, rows from
    * the bottom). {@code done} is called on the render thread some frames later. The game's own way does it pixel by
    * pixel, which costs a frame every time.
    */
   public static void pixels(RenderTarget from, Consumer<int[]> done) {
      com.mojang.renderpearl.api.textures.GpuTexture texture = from.getColorTexture();
      int n = from.width * from.height;
      long need = (long)n * texture.getFormat().blockSize();
      com.mojang.renderpearl.api.buffers.GpuBuffer had = PIXELS.poll();
      while (had != null && had.size() != need) {
         had.close();
         had = PIXELS.poll();
      }

      com.mojang.renderpearl.api.buffers.GpuBuffer buffer = had != null ? had : RenderSystem.getDevice().createBuffer(() -> "ossphone pixels", 9, need);
      RenderSystem.getDevice().createCommandEncoder().copyTextureToBuffer(texture, buffer, 0L, () -> {
         int[] all = dev.ossphone.camera.Spare.ints(n);
         try (var view = buffer.map(true, false)) {
            view.data().order(java.nio.ByteOrder.nativeOrder()).asIntBuffer().get(0, all);
         }

         if (PIXELS.size() < 4) {
            PIXELS.add(buffer);
         } else {
            buffer.close();
         }

         done.accept(all);
      }, 0);
   }

   public static void copyColor(RenderTarget from, TextureTarget to) {
      copy(from.getColorTextureView(), to, net.minecraft.client.renderer.RenderPipelines.TRACY_BLIT, com.mojang.renderpearl.api.textures.FilterMode.LINEAR);
   }

   private static RenderPipeline middlePipeline;

   /**
    * Draws the middle of a target into one that is less wide for its height. (The game's own copy of a part of a texture
    * takes the wrong part: it reads up to the width instead of so much further.)
    */
   public static void copyMiddle(RenderTarget from, TextureTarget to) {
      if (middlePipeline == null) {
         middlePipeline = RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("ossphone", "pipeline/middle"))
            .withVertexShader("core/screenquad")
            .withFragmentShader(Identifier.fromNamespaceAndPath("ossphone", "core/middle_263"))
            .withBindGroupLayout(net.minecraft.client.renderer.BindGroupLayouts.IN_SAMPLER)
            .withPrimitiveTopology(com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withColorTargetState(com.mojang.renderpearl.api.pipeline.ColorTargetState.DEFAULT)
            .build();
      }

      copy(from.getColorTextureView(), to, middlePipeline, com.mojang.renderpearl.api.textures.FilterMode.LINEAR);
   }

   /** How near everything is: 0.05 / blocks in 24 bits (red is the highest byte). */
   public static void copyDepth(RenderTarget from, TextureTarget to) {
      if (depthPipeline == null) {
         depthPipeline = RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("ossphone", "pipeline/depth"))
            .withVertexShader("core/screenquad")
            .withFragmentShader(Identifier.fromNamespaceAndPath("ossphone", "core/depth_263"))
            .withBindGroupLayout(net.minecraft.client.renderer.BindGroupLayouts.IN_SAMPLER)
            .withPrimitiveTopology(com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withColorTargetState(com.mojang.renderpearl.api.pipeline.ColorTargetState.DEFAULT)
            .build();
      }

      copy(from.getDepthTextureView(), to, depthPipeline, com.mojang.renderpearl.api.textures.FilterMode.NEAREST);
   }

   private static void copy(com.mojang.renderpearl.api.textures.GpuTextureView from, TextureTarget to, RenderPipeline pipeline, com.mojang.renderpearl.api.textures.FilterMode filter) {
      try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "ossphone camera", to.getColorTextureView(), Optional.empty())) {
         RenderSystem.bindDefaultUniforms(pass);
         setPipeline(pass, pipeline);
         pass.setUniform("InSampler", from, RenderSystem.getSamplerCache().getClampToEdge(filter));
         pass.draw(3, 1, 0, 0);
      }
   }

   /** A page in the computer's own browser. */
   public static void openLink(String url) {
      com.mojang.blaze3d.Blaze3D.openUri(java.net.URI.create(url));
   }
}
