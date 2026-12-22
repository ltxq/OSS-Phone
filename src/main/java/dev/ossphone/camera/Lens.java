package dev.ossphone.camera;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import dev.ossphone.OssPhone;
import dev.ossphone.mc.Mc;
import java.awt.image.BufferedImage;
import java.util.function.Consumer;
import net.minecraft.client.Screenshot;

/** What the camera needs of the game's drawing: the frame in any size, how far away things are, and a real zoom. */
public final class Lens {
   private static TextureTarget small;
   private static TextureTarget depthTarget;
   private static volatile float zoom = 1.0F;
   private static volatile float fixedFov;
   private static volatile boolean used;
   private static volatile long depthWanted;
   private static volatile boolean depthPending;
   private static volatile long depthAsked;
   private static volatile Depth depth;
   private static boolean depthBroken;

   /** How near everything in the frame is: 1 / blocks, 0 for the sky; rows from the top. */
   public record Depth(int w, int h, float[] near, long at) {
   }

   private Lens() {
   }

   // ------------------------------------------------------------ zoom (game thread)

   /** Narrows the view of the world by this much until it is set back to 1. */
   public static void zoom(float by) {
      zoom = by;
      used = false;
   }

   /** The view gets exactly this many degrees from top to bottom; 0: as the game has it. */
   public static void fixed(float degrees) {
      fixedFov = degrees;
      used = false;
   }

   public static boolean zoomed() {
      return zoom != 1.0F || fixedFov > 0.0F;
   }

   /** The view really was changed: not so if another mod took the zoom over. */
   public static boolean used() {
      return used;
   }

   public static float fov(float usual) {
      used = true;
      if (fixedFov > 0.0F) {
         return fixedFov;
      }

      return (float)Math.toDegrees(2.0 * Math.atan(Math.tan(Math.toRadians(usual) * 0.5) / zoom));
   }

   // ------------------------------------------------------------ depth

   /** Called again and again while it is wanted; the first comes a moment later. */
   public static Depth depth() {
      depthWanted = System.currentTimeMillis();
      return depth;
   }

   /** Render thread: the world is drawn, the hands are not. */
   public static void worldDrawn() {
      long now = System.currentTimeMillis();
      if (depthBroken || now - depthWanted > 500L || depthPending && now - depthAsked < 1500L || now - depthAsked < 45L) {
         return;
      }

      depthAsked = now;
      try {
         RenderTarget main = Mc.mainTarget();
         int h = Math.min(main.height, 480);
         int w = Math.max(1, Math.round((float)main.width * h / main.height));
         if (depthTarget == null) {
            depthTarget = Mc.colorTarget("ossphone depth", w, h);
         } else if (depthTarget.width != w || depthTarget.height != h) {
            depthTarget.resize(w, h);
         }

         Mc.copyDepth(main, depthTarget);
         depthPending = true;
         Screenshot.takeScreenshot(depthTarget, image -> {
            int iw = image.getWidth();
            int ih = image.getHeight();
            int[] px;
            try (image) {
               px = image.getPixels();
            }

            Thread.ofVirtual().start(() -> {
               try {
                  float[] near = new float[px.length];
                  for (int i = 0; i < px.length; i++) {
                     near[i] = (px[i] & 0xFFFFFF) / 16777215.0F * 20.0F;
                  }

                  depth = new Depth(iw, ih, near, now);
               } finally {
                  depthPending = false;
               }
            });
         });
      } catch (RuntimeException | LinkageError e) {
         depthBroken = true;
         depthPending = false;
         OssPhone.LOGGER.warn("OSS Phone: no depth for portraits here", e);
      }
   }

   // ------------------------------------------------------------ the frame

   /** Render thread: the frame as it is now, at most so high. {@code done} runs on a thread of its own. */
   public static void grab(int most, Consumer<BufferedImage> done) {
      RenderTarget main = Mc.mainTarget();
      RenderTarget from = main;
      if (most < main.height) {
         // Made smaller on the graphics card: far less to copy back.
         int w = Math.max(1, Math.round((float)main.width * most / main.height));
         if (small == null) {
            small = Mc.colorTarget("ossphone camera", w, most);
         } else if (small.width != w || small.height != most) {
            small.resize(w, most);
         }

         Mc.copyColor(main, small);
         from = small;
      }

      Screenshot.takeScreenshot(from, image -> {
         int w = image.getWidth();
         int h = image.getHeight();
         int[] px;
         try (image) {
            px = image.getPixels();
         }

         Thread.ofVirtual().start(() -> {
            BufferedImage all = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            all.setRGB(0, 0, w, h, px, 0, w);
            done.accept(all);
         });
      });
   }
}
