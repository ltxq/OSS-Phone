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
 * Minecraft 1.21.11 versions of the calls in the 26.3 Mc (see src/mc26.3). First version: the phone body is drawn
 * the per-frame way (no GPU mesh) and the video call's front camera is off (see this folder's PhoneMesh, SelfieCam).
 */
public final class Mc {
   public static final String VERSION = "1.21.11";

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

   /** Lets the player pick a picture file (wallpaper): the system's own dialog, off the game thread. */
   public static void pickImage(Consumer<Path> done) {
      Thread.ofVirtual().start(() -> {
         try (org.lwjgl.system.MemoryStack stack = org.lwjgl.system.MemoryStack.stackPush()) {
            org.lwjgl.PointerBuffer patterns = stack.mallocPointer(5);
            for (String p : new String[]{"*.png", "*.jpg", "*.jpeg", "*.bmp", "*.gif"}) {
               patterns.put(stack.UTF8(p));
            }

            patterns.flip();
            String chosen = org.lwjgl.util.tinyfd.TinyFileDialogs.tinyfd_openFileDialog("Choose a picture", null, patterns, "Images", false);
            if (chosen != null) {
               done.accept(Path.of(chosen));
            }
         } catch (Throwable t) {
            OssPhone.LOGGER.warn("OSS Phone: could not open the file picker", t);
         }
      });
   }
}
