package dev.ossphone.mc;

import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.pipeline.RenderPipeline;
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
/** Minecraft 26.2 versions of the calls in the 26.3 Mc (see src/mc26.3). */
public final class Mc {
   /** The picture a flat item is made of, or null. */
   public static net.minecraft.client.renderer.texture.SpriteContents picture(net.minecraft.client.renderer.item.ItemStackRenderState model) {
      var m = model.pickParticleMaterial(net.minecraft.util.RandomSource.create());
      return m == null ? null : m.sprite().contents();
   }

   public static final String VERSION = "26.2";

   private Mc() {
   }

   public static net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry<net.minecraft.network.RegistryFriendlyByteBuf> packetsToServer() {
      return net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.serverboundPlay();
   }

   public static net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry<net.minecraft.network.RegistryFriendlyByteBuf> packetsToClient() {
      return net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundPlay();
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
         renderer.renderLevel(mc.getDeltaTracker());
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

   /** Lets the player pick files of some kinds: the system's own dialog, off the game thread. */
   public static void pickFiles(String label, String[] kinds, boolean many, Consumer<java.util.List<Path>> done) {
      Thread.ofVirtual().start(() -> {
         try (org.lwjgl.system.MemoryStack stack = org.lwjgl.system.MemoryStack.stackPush()) {
            org.lwjgl.PointerBuffer patterns = stack.mallocPointer(kinds.length);
            for (String kind : kinds) {
               patterns.put(stack.UTF8("*." + kind));
            }

            patterns.flip();
            String chosen = org.lwjgl.util.tinyfd.TinyFileDialogs.tinyfd_openFileDialog(label, null, patterns, label, many);
            if (chosen != null && !chosen.isBlank()) {
               // Several come in one line.
               done.accept(java.util.Arrays.stream(many ? chosen.split("\\|") : new String[]{chosen}).map(Path::of).toList());
            }
         } catch (Throwable t) {
            OssPhone.LOGGER.warn("OSS Phone: could not open the file picker", t);
         }
      });
   }

   // ------------------------------------------------------------ the camera's copies of the frame

   private static RenderPipeline depthPipeline;

   /** An offscreen picture without a depth buffer. */
   public static TextureTarget colorTarget(String name, int w, int h) {
      return new TextureTarget(name, w, h, false, GpuFormat.RGBA8_UNORM);
   }

   /** Draws a target, larger or smaller, into another one. */
   /** Used again and again: a new one for every picture is work for the graphics card. Render thread. */
   private static final java.util.ArrayDeque<com.mojang.blaze3d.buffers.GpuBuffer> PIXELS = new java.util.ArrayDeque<>();

   /**
    * Render thread: brings the pixels of a target back, as the graphics card has them (red in the lowest byte, rows from
    * the bottom). {@code done} is called on the render thread some frames later. The game's own way does it pixel by
    * pixel, which costs a frame every time.
    */
   public static void pixels(RenderTarget from, Consumer<int[]> done) {
      com.mojang.blaze3d.textures.GpuTexture texture = from.getColorTexture();
      int n = from.width * from.height;
      long need = (long)n * texture.getFormat().blockSize();
      com.mojang.blaze3d.buffers.GpuBuffer had = PIXELS.poll();
      while (had != null && had.size() != need) {
         had.close();
         had = PIXELS.poll();
      }

      com.mojang.blaze3d.buffers.GpuBuffer buffer = had != null ? had : RenderSystem.getDevice().createBuffer(() -> "ossphone pixels", 9, need);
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
      copy(from.getColorTextureView(), to, net.minecraft.client.renderer.RenderPipelines.TRACY_BLIT, com.mojang.blaze3d.textures.FilterMode.LINEAR);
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
            .withFragmentShader(Identifier.fromNamespaceAndPath("ossphone", "core/middle"))
            .withBindGroupLayout(net.minecraft.client.renderer.BindGroupLayouts.IN_SAMPLER)
            .withPrimitiveTopology(com.mojang.blaze3d.PrimitiveTopology.TRIANGLES)
            .build();
      }

      copy(from.getColorTextureView(), to, middlePipeline, com.mojang.blaze3d.textures.FilterMode.LINEAR);
   }

   /** How near everything is: 0.05 / blocks in 24 bits (red is the highest byte). */
   public static void copyDepth(RenderTarget from, TextureTarget to) {
      if (depthPipeline == null) {
         depthPipeline = RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("ossphone", "pipeline/depth"))
            .withVertexShader("core/screenquad")
            .withFragmentShader(Identifier.fromNamespaceAndPath("ossphone", "core/depth_262"))
            .withBindGroupLayout(net.minecraft.client.renderer.BindGroupLayouts.IN_SAMPLER)
            .withPrimitiveTopology(com.mojang.blaze3d.PrimitiveTopology.TRIANGLES)
            .build();
      }

      copy(from.getDepthTextureView(), to, depthPipeline, com.mojang.blaze3d.textures.FilterMode.NEAREST);
   }

   private static void copy(com.mojang.blaze3d.textures.GpuTextureView from, TextureTarget to, RenderPipeline pipeline, com.mojang.blaze3d.textures.FilterMode filter) {
      try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "ossphone camera", to.getColorTextureView(), Optional.empty())) {
         RenderSystem.bindDefaultUniforms(pass);
         pass.setPipeline(pipeline);
         pass.bindTexture("InSampler", from, RenderSystem.getSamplerCache().getClampToEdge(filter));
         pass.draw(3, 1, 0, 0);
      }
   }

   /** A page in the computer's own browser. */
   public static void openLink(String url) {
      net.minecraft.util.Util.getPlatform().openUri(url);
   }
}
