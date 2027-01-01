package dev.ossphone.mc;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
//? if >=26.2 {
import com.mojang.renderpearl.api.commands.CommandEncoder;
//?}
//? if >=1.21.5 {
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
//?}
import dev.ossphone.OssPhone;
import java.nio.file.Path;
import java.util.function.Consumer;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Quaternionfc;
//? if >=26 {
import dev.ossphone.mixin.GameRendererAccessor;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
//?}
//? if >=26.2 {
import com.mojang.renderpearl.api.GpuFormat;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.rendertype.PreparedRenderType;
//?}
//? if >=26.3 {
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
//?}
//? if >=26.2 <26.3 {
/*import com.mojang.renderpearl.api.textures.GpuTextureView;
*///?}
//? if <26 {
/*import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
*///?}

/**
 * The few game calls that differ between Minecraft versions: shared code calls only these. Add a version's own way with a
 * Stonecutter condition (see docs/DEVELOPING.md, "More Minecraft versions").
 */
public final class Mc {
   /** The picture a flat item is made of, or null. */
   public static net.minecraft.client.renderer.texture.SpriteContents picture(net.minecraft.client.renderer.item.ItemStackRenderState model) {
      //? if >=26 {
      var m = model.pickParticleMaterial(net.minecraft.util.RandomSource.create());
      return m == null ? null : m.sprite().contents();
      //?} elif >=1.21.4 {
      /*var s = model.pickParticleIcon(net.minecraft.util.RandomSource.create());
      return s == null ? null : s.contents();
      *///?} else {
      /*var s = model.picture();
      return s == null ? null : s.contents();
      *///?}
   }

   /** What an item in a player's hand looks like. */
   public static void look(net.minecraft.client.renderer.item.ItemStackRenderState to, net.minecraft.world.item.ItemStack stack, net.minecraft.world.item.ItemDisplayContext as, net.minecraft.client.player.LocalPlayer player) {
      //? if >=1.21.5 {
      Minecraft.getInstance().getItemModelResolver().updateForLiving(to, stack, as, player);
      //?} elif >=1.21.4 {
      /*Minecraft.getInstance().getItemModelResolver().updateForLiving(to, stack, as, false, player);
      *///?} else {
      /*to.update(stack, as, player);
      *///?}
   }

   /** How large it is. */
   public static net.minecraft.world.phys.AABB box(net.minecraft.client.renderer.item.ItemStackRenderState model) {
      //? if >=1.21.6 {
      return model.getModelBoundingBox();
      //?} else {
      /*Measure to = new Measure();
      model.render(new PoseStack(), to, 0, 0);
      return to.box();
      *///?}
   }

   /** Held up against blows, as a shield is. */
   public static boolean shield(net.minecraft.world.item.ItemStack stack) {
      //? if >=1.21.5 {
      return stack.has(net.minecraft.core.component.DataComponents.BLOCKS_ATTACKS);
      //?} else {
      /*return stack.getItem() instanceof net.minecraft.world.item.ShieldItem;
      *///?}
   }

   /** Pictures a second that the monitor shows, or 0. */
   public static int hertz() {
      //? if >=26.3 {
      var monitor = net.minecraft.client.Minecraft.getInstance().getWindow().findBestMonitor();
      return monitor == null ? 0 : Math.round(monitor.currentMode().getRefreshRate());
      //?} else {
      /*return net.minecraft.client.Minecraft.getInstance().getWindow().getRefreshRate();
      *///?}
   }

   /** Where a picture is in memory. */
   public static long address(com.mojang.blaze3d.platform.NativeImage image) {
      //? if >=1.21.5 {
      return image.getPointer();
      //?} else {
      /*return ((dev.ossphone.mixin.NativeImageAccessor)(Object)image).ossphone$pixels();
      *///?}
   }

   /** From a player's body to the hand. */
   public static void toHand(net.minecraft.client.model.player.PlayerModel model, net.minecraft.client.renderer.entity.state.AvatarRenderState state, net.minecraft.world.entity.HumanoidArm arm, PoseStack pose) {
      //? if >=1.21.9 {
      model.translateToHand(state, arm, pose);
      //?} else {
      /*model.translateToHand(arm, pose);
      *///?}
   }

   //$ mc_version
   public static final String VERSION = "26.3";

   private Mc() {
   }

   /** A name of the game ("textures/..."), or one with its owner before a colon. */
   public static Identifier id(String name) {
      //? if >=1.21 {
      return Identifier.parse(name);
      //?} else {
      /*return new Identifier(name);
      *///?}
   }

   public static Identifier id(String of, String name) {
      //? if >=1.21 {
      return Identifier.fromNamespaceAndPath(of, name);
      //?} else {
      /*return new Identifier(of, name);
      *///?}
   }

   //? if <1.21 {
   /*public static String name(net.minecraft.core.Holder<?> what) {
      return what.unwrapKey().map(k -> k.location().toString()).orElse("[unregistered]");
   }

   public static void mul(PoseStack to, org.joml.Quaternionf q) {
      to.mulPose(q);
   }

   /^* Here the game would leave the directions of the surfaces as they are. ^/
   public static void mul(PoseStack to, Matrix4f m) {
      to.mulPoseMatrix(m);
      org.joml.Matrix3f n = new org.joml.Matrix3f(m);
      float size = (float)Math.cbrt(Math.abs(n.determinant()));
      to.last().normal().mul(n.normal().scale(size));
   }

   /^*
    * While the world is drawn: how the camera is turned. Later versions draw it along the world's own axes and leave the
    * turning to the graphics card; the phone is made for that, see {@link SubmitNodeCollector}.
    ^/
   public static Matrix4f turned;
   *///?}

   //? if >=1.21 {
   public static net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry<net.minecraft.network.RegistryFriendlyByteBuf> packetsToServer() {
      //? if >=26 {
      return net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.serverboundPlay();
      //?} else {
      /*return net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.playC2S();
      *///?}
   }

   public static net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry<net.minecraft.network.RegistryFriendlyByteBuf> packetsToClient() {
      //? if >=26 {
      return net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundPlay();
      //?} else {
      /*return net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.playS2C();
      *///?}
   }
   //?}

   public static InputConstants.Type keyboard() {
      //? if >=26.3 {
      return InputConstants.Type.KEYBOARD;
      //?} else {
      /*return InputConstants.Type.KEYBOARD;
      *///?}
   }

   public static void rotate(PoseStack pose, Quaternionfc q) {
      //? if >=26.3 {
      pose.rotate(q);
      //?} elif <1.21.5 {
      /*pose.mulPose(q instanceof org.joml.Quaternionf own ? own : new org.joml.Quaternionf(q));
      *///?} else {
      /*pose.mulPose(q);
      *///?}
   }

   public static void rotateDegrees(PoseStack pose, Axis axis, float degrees) {
      //? if >=26.3 {
      pose.rotateDegrees(axis, degrees);
      //?} else {
      /*pose.mulPose(axis.rotationDegrees(degrees));
      *///?}
   }

   //? if >=26.3 {
   public static void startTextInput(Object owner) {
      Minecraft.getInstance().textInputManager().startTextInput(owner);
   }
   //?} elif >=26 {
   /*public static void startTextInput(Object owner) {
      Minecraft.getInstance().textInputManager().startTextInput();
   }
   *///?} else {
   /*/^* Up to 1.21.11 the game sends typed characters to screens all the time. ^/
   public static void startTextInput(Object owner) {
   }
   *///?}

   public static void stopTextInput(Object owner) {
      //? if >=26.3 {
      Minecraft.getInstance().textInputManager().stopTextInput(owner);
      //?} elif >=26 {
      /*Minecraft.getInstance().textInputManager().stopTextInput();
      *///?}
   }

   //? if >=26.3 {
   /** Hides the cursor and keeps it where it is (relative motion, like playing). */
   public static void grabMouse(Window window, double x, double y) {
      InputConstants.grabMouse(window, x, y);
   }
   //?} else {
   /*public static void grabMouse(Window window, double x, double y) {
      //? if >=1.21.9 {
      InputConstants.grabOrReleaseMouse(window, InputConstants.CURSOR_DISABLED, x, y);
      //?} else {
      /^InputConstants.grabOrReleaseMouse(window.getWindow(), InputConstants.CURSOR_DISABLED, x, y);
      ^///?}
   }
   *///?}

   public static void releaseMouse(Window window, double x, double y) {
      //? if >=26.3 {
      InputConstants.releaseMouse(window, x, y);
      //?} elif >=1.21.9 {
      /*InputConstants.grabOrReleaseMouse(window, InputConstants.CURSOR_NORMAL, x, y);
      *///?} else {
      /*InputConstants.grabOrReleaseMouse(window.getWindow(), InputConstants.CURSOR_NORMAL, x, y);
      *///?}
   }

   //? if >=26.3 {
   /** An offscreen picture with a depth buffer. */
   public static TextureTarget colorDepthTarget(String name, int w, int h) {
      return new TextureTarget(name, w, h, GpuFormat.RGBA8_UNORM, GpuFormat.D32_FLOAT);
   }
   //?} elif >=26.2 {
   /*public static TextureTarget colorDepthTarget(String name, int w, int h) {
      return new TextureTarget(name, w, h, true, GpuFormat.RGBA8_UNORM);
   }
   *///?}

   //? if >=26.3 {
   /** Draws everything submitted to {@code storage} into {@code target}. */
   public static void renderFeaturesInto(Minecraft mc, SubmitNodeStorage storage, TextureTarget target, CommandEncoder encoder) {
      FeatureRenderDispatcher.PreparedFrame frame = mc.gameRenderer.featureRenderDispatcher().prepareFrame(storage);
      try (frame;
           //? if >=26.4 {
           /*RenderPass pass = encoder.createRenderPass(() -> "ossphone selfie", net.minecraft.client.renderer.RenderPassLayouts.COLOR_DEPTH, target.getColorTextureView(), Optional.empty(), target.getDepthTextureView(), OptionalDouble.empty())) {
           *///?} else {
           RenderPass pass = encoder.createRenderPass(() -> "ossphone selfie", target.getColorTextureView(), Optional.empty(), target.getDepthTextureView(), OptionalDouble.empty())) {
           //?}
         RenderSystem.bindDefaultUniforms(pass);
         FeatureRenderDispatcher.renderAllFeatures(pass, frame);
      }
   }
   //?} elif >=26.2 {
   /*/^* 26.2 draws features into whatever the output override points at (as its picture-in-picture renderer does). ^/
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
   *///?}

   //? if >=26.2 <26.3 {
   /*/^* 26.2 gives no pass to draw in after the hands, so the phone body opens its own on the same picture. ^/
   public static RenderPass openOutputPass(String label) {
      RenderTarget main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
      GpuTextureView color = RenderSystem.outputColorTextureOverride != null ? RenderSystem.outputColorTextureOverride : main.getColorTextureView();
      GpuTextureView depth = RenderSystem.outputDepthTextureOverride != null ? RenderSystem.outputDepthTextureOverride : main.getDepthTextureView();
      return RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> label, color, Optional.empty(), depth, OptionalDouble.empty());
   }
   *///?}

   //? if >=26.3 {
   public static void setPipeline(RenderPass pass, RenderPipeline pipeline) {
      //? if >=26.4 {
      /*pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline, pass.activeSubpass()));
      *///?} else {
      pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
      //?}
   }
   //?} elif >=26.2 {
   /*public static void setPipeline(RenderPass pass, RenderPipeline pipeline) {
      pass.setPipeline(pipeline);
   }
   *///?}

   //? if >=26.3 {
   public static void bindTextures(RenderPass pass, PreparedRenderType prepared) {
      for (PreparedRenderType.Texture t : prepared.textures()) {
         pass.setUniform(t.name(), t.textureView(), t.sampler());
      }
   }
   //?} elif >=26.2 {
   /*public static void bindTextures(RenderPass pass, PreparedRenderType prepared) {
      for (PreparedRenderType.Texture t : prepared.textures()) {
         pass.bindTexture(t.name(), t.textureView(), t.sampler());
      }
   }
   *///?}

   /** Where the mouse is, in the window's own measure. */
   public static double mouseX() {
      Minecraft mc = Minecraft.getInstance();
      //? if >=26.4 {
      /*Window w = mc.getWindow();
      return mc.mouseHandler.getScaledXPos(w) * w.getScreenWidth() / Math.max(1, w.getGuiScaledWidth());
      *///?} else {
      return mc.mouseHandler.xpos();
      //?}
   }

   public static double mouseY() {
      Minecraft mc = Minecraft.getInstance();
      //? if >=26.4 {
      /*Window w = mc.getWindow();
      return mc.mouseHandler.getScaledYPos(w) * w.getScreenHeight() / Math.max(1, w.getGuiScaledHeight());
      *///?} else {
      return mc.mouseHandler.ypos();
      //?}
   }

   /** F3, or what the player chose for it. */
   public static boolean debugKeyDown() {
      //? if >=1.21.11 {
      return Minecraft.getInstance().options.keyDebugModifier.isDown();
      //?} elif >=1.21.9 {
      /*return InputConstants.isKeyDown(Minecraft.getInstance().getWindow(), InputConstants.KEY_F3);
      *///?} else {
      /*return InputConstants.isKeyDown(Minecraft.getInstance().getWindow().getWindow(), InputConstants.KEY_F3);
      *///?}
   }

   public static Screen screen() {
      //? if >=26.2 {
      return Minecraft.getInstance().gui.screen();
      //?} else {
      /*return Minecraft.getInstance().screen;
      *///?}
   }

   public static void setScreen(Screen screen) {
      //? if >=26.2 {
      Minecraft.getInstance().gui.setScreen(screen);
      //?} else {
      /*Minecraft.getInstance().setScreen(screen);
      *///?}
   }

   public static boolean hudHidden() {
      //? if >=26.2 {
      return Minecraft.getInstance().gui.hud.isHidden();
      //?} else {
      /*return Minecraft.getInstance().options.hideGui;
      *///?}
   }

   public static void toggleHud() {
      //? if >=26.2 {
      Minecraft.getInstance().gui.hud.toggle();
      //?} else {
      /*Minecraft.getInstance().options.hideGui = !Minecraft.getInstance().options.hideGui;
      *///?}
   }

   /** Draws the world once more into the main target, as the player looks now, without hands: as for the game's panorama. */
   public static void drawWorld(Minecraft mc) {
      var renderer = mc.gameRenderer;
      renderer.setRenderBlockOutline(false);
      //? if >=26.3 {
      renderer.mainCamera().enablePanoramicMode();
      try {
         renderer.update(mc.getDeltaTracker());
         renderer.extract(mc.getDeltaTracker(), true);
         renderer.renderLevel();
      } finally {
         renderer.mainCamera().disablePanoramicMode();
         renderer.setRenderBlockOutline(true);
      }
      //?} elif >=26.2 {
      /*renderer.mainCamera().enablePanoramicMode();
      try {
         renderer.update(mc.getDeltaTracker());
         renderer.extract(mc.getDeltaTracker(), true);
         renderer.renderLevel(mc.getDeltaTracker());
      } finally {
         renderer.mainCamera().disablePanoramicMode();
         renderer.setRenderBlockOutline(true);
      }
      *///?} elif >=26 {
      /*renderer.getMainCamera().enablePanoramicMode();
      try {
         renderer.update(mc.getDeltaTracker(), true);
         renderer.extract(mc.getDeltaTracker(), true);
         renderer.renderLevel(mc.getDeltaTracker());
      } finally {
         renderer.getMainCamera().disablePanoramicMode();
         renderer.setRenderBlockOutline(true);
      }
      *///?} elif >=1.21.11 {
      /*renderer.setPanoramicScreenshotParameters(new net.minecraft.client.renderer.PanoramicScreenshotParameters(new org.joml.Vector3f(renderer.getMainCamera().forwardVector())));
      try {
         renderer.updateCamera(mc.getDeltaTracker());
         renderer.renderLevel(mc.getDeltaTracker());
      } finally {
         renderer.setPanoramicScreenshotParameters(null);
         renderer.setRenderBlockOutline(true);
      }
      *///?} else {
      /*renderer.setPanoramicMode(true);
      try {
         //? if >=1.21 {
         renderer.renderLevel(mc.getDeltaTracker());
         //?} else {
         /^renderer.renderLevel(mc.getFrameTime(), net.minecraft.util.Util.getNanos(), new PoseStack());
         ^///?}
      } finally {
         renderer.setPanoramicMode(false);
         renderer.setRenderBlockOutline(true);
      }
      *///?}
   }

   public static RenderTarget mainTarget() {
      //? if >=26.2 {
      return Minecraft.getInstance().gameRenderer.mainRenderTarget();
      //?} else {
      /*return Minecraft.getInstance().getMainRenderTarget();
      *///?}
   }

   public static long dayTime(ClientLevel level) {
      //? if >=26 {
      return level.getOverworldClockTime();
      //?} else {
      /*return level.getDayTime();
      *///?}
   }

   //? if >=1.21.9 {
   private static KeyMapping.Category category;
   //?} else {
   /*private static final String category = "key.category.ossphone.main";
   *///?}

   public static KeyMapping key(String name, int code) {
      //? if >=1.21.9 {
      if (category == null) {
         category = KeyMapping.Category.register(id("ossphone", "main"));
      }
      //?}

      //? if >=26 {
      return KeyMappingHelper.registerKeyMapping(new KeyMapping(name, keyboard(), code, category));
      //?} else {
      /*return KeyBindingHelper.registerKeyBinding(new KeyMapping(name, keyboard(), code, category));
      *///?}
   }

   /** How far the game is between two of its steps. */
   public static float part(Minecraft mc, boolean still) {
      //? if >=1.21 {
      return mc.getDeltaTracker().getGameTimeDeltaPartialTick(still);
      //?} else {
      /*return mc.getFrameTime();
      *///?}
   }

   public static Matrix4f modelView() {
      //? if >=26.2 {
      return new Matrix4f(RenderSystem.getModelViewMatrixCopy());
      //?} else {
      /*return new Matrix4f(RenderSystem.getModelViewMatrix());
      *///?}
   }

   //? if >=26 {
   /** The projection the hands are drawn with. */
   public static Matrix4f handProjection(Minecraft mc) {
      return ((GameRendererAccessor)mc.gameRenderer).ossphone$hudProjection().getMatrix(new Matrix4f());
   }
   //?} elif >=1.21.6 {
   /*/^*
    * The projection the hands are drawn with: the hand field of view (70, narrowed underwater and while dying),
    * near 0.05 and far 100, as GameRenderer.renderLevel sets it.
    ^/
   public static Matrix4f handProjection(Minecraft mc) {
      float partialTick = part(mc, true);
      float fov = ((dev.ossphone.mixin.GameRendererAccessor)mc.gameRenderer).ossphone$fov(mc.gameRenderer.getMainCamera(), partialTick, false);
      Window window = mc.getWindow();
      return new Matrix4f().perspective(fov * net.minecraft.util.Mth.DEG_TO_RAD, (float)window.getWidth() / window.getHeight(), 0.05F, 100.0F);
   }
   *///?} else {
   /*/^* The projection the hands are drawn with: the hand field of view (70, narrowed underwater and while dying). ^/
   public static Matrix4f handProjection(Minecraft mc) {
      float partialTick = part(mc, true);
      return mc.gameRenderer.getProjectionMatrix(((dev.ossphone.mixin.GameRendererAccessor)mc.gameRenderer).ossphone$fov(mc.gameRenderer.getMainCamera(), partialTick, false));
   }
   *///?}

   //? if >=26.3 {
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
   //?} else {
   /*/^* Lets the player pick files of some kinds: the system's own dialog, off the game thread. ^/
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
   *///?}

   // ------------------------------------------------------------ the camera's copies of the frame

   //? if >=1.21.5 {
   private static RenderPipeline depthPipeline;
   //?}

   /** An offscreen picture without a depth buffer. */
   public static TextureTarget colorTarget(String name, int w, int h) {
      //? if >=26.3 {
      return new TextureTarget(name, w, h, GpuFormat.RGBA8_UNORM, null);
      //?} elif >=26.2 {
      /*return new TextureTarget(name, w, h, false, GpuFormat.RGBA8_UNORM);
      *///?} elif >=1.21.5 {
      /*return new TextureTarget(name, w, h, false);
      *///?} else {
      /*return Gl.target(w, h, false);
      *///?}
   }

   //? if >=1.21.5 {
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
      //? if >=26.2 {
      long need = (long)n * texture.getFormat().blockSize();
      //?} elif >=1.21.11 {
      /*long need = (long)n * texture.getFormat().pixelSize();
      *///?} else {
      /*int need = n * texture.getFormat().pixelSize();
      *///?}
      com.mojang.renderpearl.api.buffers.GpuBuffer had = PIXELS.poll();
      while (had != null && had.size() != need) {
         had.close();
         had = PIXELS.poll();
      }

      //? if >=1.21.6 {
      com.mojang.renderpearl.api.buffers.GpuBuffer buffer = had != null ? had : RenderSystem.getDevice().createBuffer(() -> "ossphone pixels", 9, need);
      //?} else {
      /*com.mojang.renderpearl.api.buffers.GpuBuffer buffer = had != null ? had : RenderSystem.getDevice().createBuffer(() -> "ossphone pixels", com.mojang.blaze3d.buffers.BufferType.PIXEL_PACK, com.mojang.blaze3d.buffers.BufferUsage.STREAM_READ, need);
      *///?}
      Runnable read = () -> {
         int[] all = dev.ossphone.camera.Spare.ints(n);
         //? if >=26.2 {
         try (var view = buffer.map(true, false)) {
            view.data().order(java.nio.ByteOrder.nativeOrder()).asIntBuffer().get(0, all);
         }
         //?} elif >=1.21.6 {
         /*try (var view = RenderSystem.getDevice().createCommandEncoder().mapBuffer(buffer, true, false)) {
            view.data().order(java.nio.ByteOrder.nativeOrder()).asIntBuffer().get(0, all);
         }
         *///?} else {
         /*try (var view = RenderSystem.getDevice().createCommandEncoder().readBuffer(buffer)) {
            view.data().order(java.nio.ByteOrder.nativeOrder()).asIntBuffer().get(0, all);
         }
         *///?}

         if (PIXELS.size() < 4) {
            PIXELS.add(buffer);
         } else {
            buffer.close();
         }

         done.accept(all);
      };
      //? if >=26.4 {
      /*RenderSystem.getDevice().createCommandEncoder().copyTextureToBuffer(texture, buffer, 0L, 0);
      RenderSystem.queueFencedTask(read);
      *///?} elif >=1.21.11 {
      RenderSystem.getDevice().createCommandEncoder().copyTextureToBuffer(texture, buffer, 0L, read, 0);
      //?} else {
      /*RenderSystem.getDevice().createCommandEncoder().copyTextureToBuffer(texture, buffer, 0, read, 0);
      *///?}
   }
   //?} else {
   /*/^*
    * Render thread: brings the pixels of a target back, as the graphics card has them (red in the lowest byte, rows from
    * the bottom). {@code done} is called on the render thread some frames later.
    ^/
   public static void pixels(RenderTarget from, Consumer<int[]> done) {
      Gl.pixels(from, done);
   }

   /^* Render thread, in every frame: what {@link #pixels} asked for and has come. ^/
   public static void poll() {
      Gl.poll();
   }

   public static void copyColor(RenderTarget from, TextureTarget to) {
      Gl.copyColor(from, to);
   }

   /^* Draws the middle of a target into one that is less wide for its height. ^/
   public static void copyMiddle(RenderTarget from, TextureTarget to) {
      Gl.copyMiddle(from, to);
   }

   /^* How near everything is: 0.05 / blocks in 24 bits (red is the highest byte). ^/
   public static void copyDepth(RenderTarget from, TextureTarget to) {
      Gl.copyDepth(from, to);
   }
   *///?}

   //? if <1.21.5 {
   /*/^* An offscreen picture with a depth buffer. ^/
   public static TextureTarget depthTarget(int w, int h) {
      return Gl.target(w, h, true);
   }
   *///?}

   //? if <1.21.4 {
   /*/^* Render thread: a picture that is only on the graphics card. ^/
   public static java.awt.image.BufferedImage picture(net.minecraft.client.renderer.texture.AbstractTexture from) {
      return Gl.picture(from.getId());
   }
   *///?}

   //? if >=26.4 {
   /*/^* Render thread: a picture that is only on the graphics card. {@code done} is called on the render thread some frames later. ^/
   public static void picture(Identifier id, Consumer<java.awt.image.BufferedImage> done) {
      var view = Minecraft.getInstance().getTextureManager().getTexture(id).textureView();
      int w = view.getWidth(0);
      int h = view.getHeight(0);
      TextureTarget to = colorTarget("ossphone picture", w, h);
      // The game does not let its own be read back: a copy of it.
      copy(view, to, net.minecraft.client.renderer.RenderPipelines.TRACY_BLIT, com.mojang.renderpearl.api.textures.FilterMode.NEAREST);
      pixels(to, all -> {
         to.destroyBuffers();
         java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
         for (int i = 0; i < w * h; i++) {
            image.setRGB(i % w, i / w, net.minecraft.util.ARGB.fromABGR(all[i]));
         }

         done.accept(image);
      });
   }
   *///?}

   //? if >=1.21.5 {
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
            .withLocation(id("ossphone", "pipeline/middle"))
            //? if >=26.4 {
            /*.withVertexShader("core/screentriangle")
            *///?} elif >=1.21.6 {
            .withVertexShader("core/screenquad")
            //?} else {
            /*.withVertexShader("core/blit_screen")
            *///?}
            //? if >=26.3 {
            .withFragmentShader(id("ossphone", "core/middle_263"))
            .withBindGroupLayout(net.minecraft.client.renderer.BindGroupLayouts.IN_SAMPLER)
            .withPrimitiveTopology(com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withColorTargetState(com.mojang.renderpearl.api.pipeline.ColorTargetState.DEFAULT)
            //?} elif >=26.2 {
            /*.withFragmentShader(id("ossphone", "core/middle"))
            .withBindGroupLayout(net.minecraft.client.renderer.BindGroupLayouts.IN_SAMPLER)
            .withPrimitiveTopology(com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            *///?} elif >=1.21.6 {
            /*.withFragmentShader(id("ossphone", "core/middle"))
            .withSampler("InSampler")
            .withVertexFormat(com.mojang.blaze3d.vertex.DefaultVertexFormat.EMPTY, com.mojang.blaze3d.vertex.VertexFormat.Mode.TRIANGLES)
            *///?} else {
            /*.withFragmentShader(id("ossphone", "core/middle_150"))
            .withSampler("InSampler")
            .withVertexFormat(com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION, com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS)
            *///?}
            //? if <26 {
            /*.withDepthWrite(false)
            .withDepthTestFunction(com.mojang.blaze3d.platform.DepthTestFunction.NO_DEPTH_TEST)
            *///?}
            .build();
      }

      copy(from.getColorTextureView(), to, middlePipeline, com.mojang.renderpearl.api.textures.FilterMode.LINEAR);
   }

   /** How near everything is: 0.05 / blocks in 24 bits (red is the highest byte). */
   public static void copyDepth(RenderTarget from, TextureTarget to) {
      if (depthPipeline == null) {
         depthPipeline = RenderPipeline.builder()
            .withLocation(id("ossphone", "pipeline/depth"))
            //? if >=26.4 {
            /*.withVertexShader("core/screentriangle")
            *///?} elif >=1.21.6 {
            .withVertexShader("core/screenquad")
            //?} else {
            /*.withVertexShader("core/blit_screen")
            *///?}
            //? if >=26.3 {
            .withFragmentShader(id("ossphone", "core/depth_263"))
            .withBindGroupLayout(net.minecraft.client.renderer.BindGroupLayouts.IN_SAMPLER)
            .withPrimitiveTopology(com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withColorTargetState(com.mojang.renderpearl.api.pipeline.ColorTargetState.DEFAULT)
            //?} elif >=26.2 {
            /*.withFragmentShader(id("ossphone", "core/depth_262"))
            .withBindGroupLayout(net.minecraft.client.renderer.BindGroupLayouts.IN_SAMPLER)
            .withPrimitiveTopology(com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            *///?} elif >=1.21.6 {
            /*.withFragmentShader(id("ossphone", "core/depth"))
            .withSampler("InSampler")
            .withVertexFormat(com.mojang.blaze3d.vertex.DefaultVertexFormat.EMPTY, com.mojang.blaze3d.vertex.VertexFormat.Mode.TRIANGLES)
            *///?} else {
            /*.withFragmentShader(id("ossphone", "core/depth_150"))
            .withSampler("InSampler")
            .withVertexFormat(com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION, com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS)
            *///?}
            //? if <26 {
            /*.withDepthWrite(false)
            .withDepthTestFunction(com.mojang.blaze3d.platform.DepthTestFunction.NO_DEPTH_TEST)
            *///?}
            .build();
      }

      copy(from.getDepthTextureView(), to, depthPipeline, com.mojang.renderpearl.api.textures.FilterMode.NEAREST);
   }

   //? if >=1.21.6 {
   /** Draws a target, larger or smaller, into another one. */
   private static void copy(com.mojang.renderpearl.api.textures.GpuTextureView from, TextureTarget to, RenderPipeline pipeline, com.mojang.renderpearl.api.textures.FilterMode filter) {
      var encoder = RenderSystem.getDevice().createCommandEncoder();
      //? if >=26.4 {
      /*try (RenderPass pass = encoder.createRenderPass(() -> "ossphone camera", net.minecraft.client.renderer.RenderPassLayouts.COLOR_ONLY, to.getColorTextureView(), Optional.empty())) {
      *///?} elif >=26.2 {
      try (RenderPass pass = encoder.createRenderPass(() -> "ossphone camera", to.getColorTextureView(), Optional.empty())) {
      //?} else {
      /*try (RenderPass pass = encoder.createRenderPass(() -> "ossphone camera", to.getColorTextureView(), java.util.OptionalInt.empty())) {
      *///?}
         //? if >=26.2 {
         RenderSystem.bindDefaultUniforms(pass);
         //?}
         //? if >=26.3 {
         setPipeline(pass, pipeline);
         pass.setUniform("InSampler", from, RenderSystem.getSamplerCache().getClampToEdge(filter));
         //?} elif >=1.21.11 {
         /*pass.setPipeline(pipeline);
         pass.bindTexture("InSampler", from, RenderSystem.getSamplerCache().getClampToEdge(filter));
         *///?} else {
         /*pass.setPipeline(pipeline);
         from.texture().setTextureFilter(filter, false);
         pass.bindSampler("InSampler", from);
         *///?}
         //? if >=26.2 {
         pass.draw(3, 1, 0, 0);
         //?} else {
         /*pass.draw(0, 3);
         *///?}
      }

      //? if <1.21.11 {
      /*// As the game has it for its own pictures.
      from.texture().setTextureFilter(com.mojang.renderpearl.api.textures.FilterMode.NEAREST, false);
      *///?}
   }
   //?} else {
   /*/^* Draws a target, larger or smaller, into another one. ^/
   private static void copy(com.mojang.renderpearl.api.textures.GpuTexture from, TextureTarget to, RenderPipeline pipeline, com.mojang.renderpearl.api.textures.FilterMode filter) {
      var quads = RenderSystem.getSequentialBuffer(com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS);
      var order = quads.getBuffer(6);
      from.setTextureFilter(filter, false);
      try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(to.getColorTexture(), java.util.OptionalInt.empty())) {
         pass.setPipeline(pipeline);
         pass.bindSampler("InSampler", from);
         pass.setVertexBuffer(0, RenderSystem.getQuadVertexBuffer());
         pass.setIndexBuffer(order, quads.type());
         pass.drawIndexed(0, 6);
      }

      // As the game has it for its own pictures.
      from.setTextureFilter(com.mojang.renderpearl.api.textures.FilterMode.NEAREST, false);
   }
   *///?}
   //?}

   /** A page in the computer's own browser. */
   public static void openLink(String url) {
      //? if >=26.3 {
      com.mojang.blaze3d.Blaze3D.openUri(java.net.URI.create(url));
      //?} else {
      /*net.minecraft.util.Util.getPlatform().openUri(url);
      *///?}
   }
}
