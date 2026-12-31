package dev.ossphone.camera;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import dev.ossphone.OssPhone;
import dev.ossphone.mc.Mc;
import java.awt.image.BufferedImage;
import java.util.function.Consumer;
//? if >=1.21.5 {
import net.minecraft.client.Screenshot;
//?}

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

   private static float behind;

   /** Only for the look back in a call: so many degrees from top to bottom, whatever else is set; 0: no more. */
   public static void behind(float degrees) {
      behind = degrees;
   }

   public static boolean zoomed() {
      return behind > 0.0F || zoom != 1.0F || fixedFov > 0.0F;
   }

   /** The view really was changed: not so if another mod took the zoom over. */
   public static boolean used() {
      return used;
   }

   public static float fov(float usual) {
      if (behind > 0.0F) {
         return behind;
      }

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
      if (dev.ossphone.render.BehindCam.drawing()) {
         return;
      }

      dev.ossphone.render.PhoneRenderer.worldDrawn();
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
         //? if >=1.21.5 {
         Screenshot.takeScreenshot(depthTarget, image -> {
            int iw = image.getWidth();
            int ih = image.getHeight();
            int[] px;
            try (image) {
               px = image.getPixels();
            }

            Thread.ofVirtual().start(() -> {
         //?} else {
         /*{
            pixels(depthTarget, () -> {
            }, (px, iw, ih) -> {
         *///?}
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
         //? if >=1.21.5 {
         });
         //?} else {
         /*}
         *///?}
      } catch (RuntimeException | LinkageError e) {
         depthBroken = true;
         depthPending = false;
         OssPhone.LOGGER.warn("OSS Phone: no depth for portraits here", e);
      }
   }

   // ------------------------------------------------------------ the frame

   private static TextureTarget middle;

   /**
    * Render thread: the middle of the frame, 9:16 and so high, for a call. Scaled and cut on the graphics card, which
    * leaves a third of the usual picture to bring back.
    */
   public static void upright(int h, Consumer<BufferedImage> done) {
      upright(h, 1, done);
   }

   /** The same, so many times as wide if the frame is. */
   public static void upright(int h, int times, Consumer<BufferedImage> done) {
      RenderTarget main = Mc.mainTarget();
      int all = Math.max(1, Math.round((float)main.width * h / main.height));
      int w = Math.min(all, Math.round(h * 9.0F / 16.0F) * times);
      middle = sized(middle, "ossphone call picture", w, h);
      Mc.copyMiddle(main, middle);
      take(middle, done);
   }

   private static TextureTarget sized(TextureTarget t, String name, int w, int h) {
      if (t == null) {
         return Mc.colorTarget(name, w, h);
      }

      if (t.width != w || t.height != h) {
         t.resize(w, h);
      }

      return t;
   }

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

      take(from, done);
   }

   private static TextureTarget part;

   /** Render thread: the middle of the frame, cut and scaled to exactly this size on the graphics card. */
   public static void middle(int w, int h, Consumer<BufferedImage> done) {
      part = sized(part, "ossphone video", w, h);
      Mc.copyMiddle(Mc.mainTarget(), part);
      take(part, done);
   }

   /** At most as high as the frame is. */
   public static int high(int wanted) {
      return Math.max(1, Math.min(wanted, Mc.mainTarget().height));
   }

   /** The frame is wide enough for {@link #middle} to cut a picture of this shape out of it. */
   public static boolean wideEnough(float aspect) {
      RenderTarget main = Mc.mainTarget();
      return (float)main.width / main.height >= aspect;
   }

   private static void take(RenderTarget from, Consumer<BufferedImage> done) {
      pixels(from, () -> {
      }, (rgb, w, h) -> {
         // The pixels themselves, not a copy.
         var model = new java.awt.image.DirectColorModel(24, 0xFF0000, 0xFF00, 0xFF);
         var raster = java.awt.image.Raster.createPackedRaster(new java.awt.image.DataBufferInt(rgb, rgb.length), w, h, w, model.getMasks(), null);
         done.accept(new BufferedImage(model, raster, false, null));
      });
   }

   private static final class Rows {
      /** VulkanMod draws with Vulkan, whose pictures already begin at the top. */
      static final boolean BOTTOM_FIRST = !net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("vulkanmod");
   }

   /** From what the graphics card gives to rows from the top, red and blue exchanged. */
   public static void order(int[] all, int w, int h, boolean bottomFirst) {
      // Two rows at a time; the middle one of an odd number is its own partner.
      for (int y = 0; y < (h + 1) / 2; y++) {
         int a = y * w;
         int b = (h - 1 - y) * w;
         for (int x = 0; x < w; x++, a++, b++) {
            int up = all[a];
            int down = all[b];
            all[bottomFirst ? a : b] = swapped(down);
            all[bottomFirst ? b : a] = swapped(up);
         }
      }
   }

   private static int swapped(int c) {
      return (c & 0xFF) << 16 | c & 0xFF00 | c >>> 16 & 0xFF;
   }

   /** The colours without transparency, rows from the top. */
   public interface Pixels {
      void accept(int[] rgb, int w, int h);
   }

   /** Render thread: {@code back} is called there when they are here, {@code done} on a thread of its own. */
   public static void pixels(RenderTarget from, Runnable back, Pixels done) {
      int w = from.width;
      int h = from.height;
      Mc.pixels(from, all -> {
         back.run();
         boolean bottomFirst = Rows.BOTTOM_FIRST;
         Thread.ofVirtual().start(() -> {
            order(all, w, h, bottomFirst);
            done.accept(all, w, h);
         });
      });
   }
}
