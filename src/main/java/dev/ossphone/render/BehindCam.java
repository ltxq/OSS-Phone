package dev.ossphone.render;

import dev.ossphone.OssConfig;
import dev.ossphone.OssPhone;
import dev.ossphone.camera.Lens;
import dev.ossphone.comms.VideoQuality;
import dev.ossphone.mc.Mc;
import java.awt.image.BufferedImage;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/**
 * What is behind the player in a video call. The front camera looks back at the player, so the game's own view, which
 * looks ahead, is the wrong side of the world. A few times a second the world is drawn once more from where the lens is,
 * before the game draws its own frame over it, the way the game takes its panorama.
 */
public final class BehindCam {
   /** One look back: twice as wide as the call's picture, so that it can follow a turn until the next one. */
   public record Look(BufferedImage image, float yaw, float view) {
   }

   private static volatile Look latest;
   private static volatile long wantedAt;
   private static volatile boolean pending;
   private static volatile boolean broken;
   private static boolean drawing;
   private static float back;
   private static long asked;
   private static long next;
   private static double x;
   private static double y;
   private static double z;

   private BehindCam() {
   }

   /** Called again and again while it is wanted. */
   public static Look look() {
      wantedAt = System.currentTimeMillis();
      return latest;
   }

   /** False where the world cannot be drawn twice: with shaders both views would run into each other. */
   public static boolean works() {
      return !broken && !Shaders.on();
   }

   /** The world is being drawn for a call now, not for the player. Render thread. */
   public static boolean drawing() {
      return drawing;
   }

   /** How far the lens is from the head. */
   public static float back() {
      return back;
   }

   /** Where the lens looks, in the game's degrees. */
   public static float yaw(LocalPlayer p) {
      return p.getYRot() + 180.0F + OssConfig.get().selfieAngle().side();
   }

   /** Render thread, before the game begins with its own frame. */
   public static void beforeFrame(Minecraft mc) {
      long now = System.currentTimeMillis();
      if (drawing || now - wantedAt > 400L) {
         if (now - wantedAt > 5000L) {
            latest = null;
         }

         return;
      }

      LocalPlayer p = mc.player;
      if (p == null || mc.level == null || now < next || pending && now - asked < 1500L || !works() || PhoneRenderer.photoMode()) {
         return;
      }

      Look was = latest;
      boolean still = was != null && Math.abs(yaw(p) - was.yaw) < 0.5F && p.distanceToSqr(x, y, z) < 0.003;
      long began = System.nanoTime();
      try {
         draw(mc, p);
      } catch (RuntimeException | LinkageError e) {
         broken = true;
         pending = false;
         OssPhone.LOGGER.warn("OSS Phone: the view behind the player can't be drawn here", e);
      }

      // Never more than a small part of the game's time, however slow the computer.
      long cost = (System.nanoTime() - began) / 1_000_000L;
      next = now + Math.max(still ? 400L : mc.getFps() < 45 ? 250L : mc.getFps() < 90 ? 120L : 60L, cost * 14L);
   }

   private static void draw(Minecraft mc, LocalPlayer p) {
      SelfieAngle angle = OssConfig.get().selfieAngle();
      VideoQuality q = VideoQuality.now();
      float yaw = yaw(p);
      float yRot = p.getYRot();
      float yRotO = p.yRotO;
      float xRot = p.getXRot();
      float xRotO = p.xRotO;
      CameraType type = mc.options.getCameraType();
      drawing = true;
      back = angle.distance();
      Lens.behind(angle.view());
      try {
         mc.options.setCameraType(CameraType.FIRST_PERSON);
         p.setYRot(yaw);
         p.yRotO = yaw;
         // The lens is held above the face and looks down at it.
         p.setXRot(angle.up());
         p.xRotO = angle.up();
         Mc.drawWorld(mc);
      } finally {
         p.setYRot(yRot);
         p.yRotO = yRotO;
         p.setXRot(xRot);
         p.xRotO = xRotO;
         mc.options.setCameraType(type);
         Lens.behind(0.0F);
         drawing = false;
      }

      x = p.getX();
      y = p.getY();
      z = p.getZ();
      asked = System.currentTimeMillis();
      pending = true;
      Lens.upright(OssConfig.get().blurBackground() ? VideoQuality.LOW.h : q.h, 2, image -> {
         latest = new Look(image, yaw, angle.view());
         pending = false;
      });
   }

   /** Asks Iris, if it is there. */
   private static final class Shaders {
      private static java.lang.reflect.Method inUse;
      private static Object api;

      static {
         try {
            if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("iris")) {
               Class<?> c = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
               api = c.getMethod("getInstance").invoke(null);
               inUse = c.getMethod("isShaderPackInUse");
            }
         } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            api = null;
         }
      }

      static boolean on() {
         try {
            return api != null && inUse != null && (Boolean)inUse.invoke(api);
         } catch (ReflectiveOperationException | RuntimeException e) {
            return true;
         }
      }
   }
}
