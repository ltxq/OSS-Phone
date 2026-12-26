package dev.ossphone.mc;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.ossphone.OssPhone;
import java.nio.file.Path;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Quaternionfc;

/**
 * Minecraft 1.21.11 versions of the calls in the 26.3 Mc (see src/mc26.3). The phone body is drawn the
 * per-frame way (no GPU mesh, see this folder's PhoneMesh).
 */
public final class Mc {
   /** The picture a flat item is made of, or null. */
   public static net.minecraft.client.renderer.texture.SpriteContents picture(net.minecraft.client.renderer.item.ItemStackRenderState model) {
      var s = model.pickParticleIcon(net.minecraft.util.RandomSource.create());
      return s == null ? null : s.contents();
   }

   public static final String VERSION = "1.21.11";

   private Mc() {
   }

   public static net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry<net.minecraft.network.RegistryFriendlyByteBuf> packetsToServer() {
      return net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.playC2S();
   }

   public static net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry<net.minecraft.network.RegistryFriendlyByteBuf> packetsToClient() {
      return net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.playS2C();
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

   /** 1.21.11 sends typed characters to screens all the time. */
   public static void startTextInput(Object owner) {
   }

   public static void stopTextInput(Object owner) {
   }

   public static void grabMouse(Window window, double x, double y) {
      InputConstants.grabOrReleaseMouse(window, InputConstants.CURSOR_DISABLED, x, y);
   }

   public static void releaseMouse(Window window, double x, double y) {
      InputConstants.grabOrReleaseMouse(window, InputConstants.CURSOR_NORMAL, x, y);
   }

   public static Screen screen() {
      return Minecraft.getInstance().screen;
   }

   public static void setScreen(Screen screen) {
      Minecraft.getInstance().setScreen(screen);
   }

   public static boolean hudHidden() {
      return Minecraft.getInstance().options.hideGui;
   }

   public static void toggleHud() {
      Minecraft.getInstance().options.hideGui = !Minecraft.getInstance().options.hideGui;
   }

   /** Draws the world once more into the main target, as the player looks now, without hands: as for the game's panorama. */
   public static void drawWorld(Minecraft mc) {
      var renderer = mc.gameRenderer;
      renderer.setRenderBlockOutline(false);
      renderer.setPanoramicScreenshotParameters(new net.minecraft.client.renderer.PanoramicScreenshotParameters(new org.joml.Vector3f(renderer.getMainCamera().forwardVector())));
      try {
         renderer.updateCamera(mc.getDeltaTracker());
         renderer.renderLevel(mc.getDeltaTracker());
      } finally {
         renderer.setPanoramicScreenshotParameters(null);
         renderer.setRenderBlockOutline(true);
      }
   }

   public static RenderTarget mainTarget() {
      return Minecraft.getInstance().getMainRenderTarget();
   }

   public static long dayTime(ClientLevel level) {
      return level.getDayTime();
   }

   private static KeyMapping.Category category;

   public static KeyMapping key(String name, int code) {
      if (category == null) {
         category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("ossphone", "main"));
      }

      return KeyBindingHelper.registerKeyBinding(new KeyMapping(name, keyboard(), code, category));
   }

   public static Matrix4f modelView() {
      return new Matrix4f(RenderSystem.getModelViewMatrix());
   }

   /**
    * The projection the hands are drawn with: the hand field of view (70, narrowed underwater and while dying),
    * near 0.05 and far 100, as GameRenderer.renderLevel sets it.
    */
   public static Matrix4f handProjection(Minecraft mc) {
      float partialTick = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
      float fov = ((dev.ossphone.mixin.GameRendererAccessor)mc.gameRenderer).ossphone$fov(mc.gameRenderer.getMainCamera(), partialTick, false);
      Window window = mc.getWindow();
      return new Matrix4f().perspective(fov * net.minecraft.util.Mth.DEG_TO_RAD, (float)window.getWidth() / window.getHeight(), 0.05F, 100.0F);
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
      return new TextureTarget(name, w, h, false);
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
      long need = (long)n * texture.getFormat().pixelSize();
      com.mojang.blaze3d.buffers.GpuBuffer had = PIXELS.poll();
      while (had != null && had.size() != need) {
         had.close();
         had = PIXELS.poll();
      }

      com.mojang.blaze3d.buffers.GpuBuffer buffer = had != null ? had : RenderSystem.getDevice().createBuffer(() -> "ossphone pixels", 9, need);
      RenderSystem.getDevice().createCommandEncoder().copyTextureToBuffer(texture, buffer, 0L, () -> {
         int[] all = dev.ossphone.camera.Spare.ints(n);
         try (var view = RenderSystem.getDevice().createCommandEncoder().mapBuffer(buffer, true, false)) {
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
            .withSampler("InSampler")
            .withDepthWrite(false)
            .withDepthTestFunction(com.mojang.blaze3d.platform.DepthTestFunction.NO_DEPTH_TEST)
            .withVertexFormat(com.mojang.blaze3d.vertex.DefaultVertexFormat.EMPTY, com.mojang.blaze3d.vertex.VertexFormat.Mode.TRIANGLES)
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
            .withFragmentShader(Identifier.fromNamespaceAndPath("ossphone", "core/depth"))
            .withSampler("InSampler")
            .withDepthWrite(false)
            .withDepthTestFunction(com.mojang.blaze3d.platform.DepthTestFunction.NO_DEPTH_TEST)
            .withVertexFormat(com.mojang.blaze3d.vertex.DefaultVertexFormat.EMPTY, com.mojang.blaze3d.vertex.VertexFormat.Mode.TRIANGLES)
            .build();
      }

      copy(from.getDepthTextureView(), to, depthPipeline, com.mojang.blaze3d.textures.FilterMode.NEAREST);
   }

   private static void copy(com.mojang.blaze3d.textures.GpuTextureView from, TextureTarget to, RenderPipeline pipeline, com.mojang.blaze3d.textures.FilterMode filter) {
      try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "ossphone camera", to.getColorTextureView(), java.util.OptionalInt.empty())) {
         pass.setPipeline(pipeline);
         pass.bindTexture("InSampler", from, RenderSystem.getSamplerCache().getClampToEdge(filter));
         pass.draw(0, 3);
      }
   }

   /** A page in the computer's own browser. */
   public static void openLink(String url) {
      net.minecraft.util.Util.getPlatform().openUri(url);
   }
}
