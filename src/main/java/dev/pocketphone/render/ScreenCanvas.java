package dev.pocketphone.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import dev.pocketphone.PocketPhone;
import dev.pocketphone.os.PhoneOS;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.nio.IntBuffer;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.lwjgl.system.MemoryUtil;

/**
 * The phone's display. The OS draws with Java2D on its own thread (so the game never waits for it) at
 * about the size the screen has in the window, which keeps text sharp; the render thread only uploads
 * finished frames, with mipmaps and linear filtering so the small in-hand view is smooth too.
 */
public final class ScreenCanvas {
   public static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(PocketPhone.ID, "phone_screen");
   public static final Identifier WHITE = Identifier.fromNamespaceAndPath(PocketPhone.ID, "white");
   /** Drawing scales (texture pixels per logical pixel); the nearest to the on-screen size is used. */
   private static final float[] SCALES = new float[]{0.75F, 1.0F, 1.25F, 1.5F, 1.75F, 2.0F};
   private static final int MIP_LEVELS = 4;
   private static final long FRAME_NANOS = 16_000_000L;

   private ScreenTexture texture;
   private boolean registered;
   private final Object lock = new Object();
   private PhoneOS os;
   private volatile float mouseX = -1000.0F;
   private volatile float mouseY = -1000.0F;
   private volatile float wantedScale = 1.25F;
   private volatile boolean forced = true;
   private volatile long lastWanted;
   private final AtomicReference<Frame> ready = new AtomicReference<>();
   private final AtomicReference<Frame> spare = new AtomicReference<>();
   private Thread worker;

   /** A finished picture: RGBA mip levels. */
   private static final class Frame {
      final float scale;
      final int w;
      final int h;
      final NativeImage[] levels;

      Frame(float scale) {
         this.scale = scale;
         this.w = Math.round(PhoneOS.W * scale);
         this.h = Math.round(PhoneOS.H * scale);
         this.levels = new NativeImage[MIP_LEVELS];

         for (int i = 0; i < MIP_LEVELS; i++) {
            this.levels[i] = new NativeImage(Math.max(1, this.w >> i), Math.max(1, this.h >> i), false);
         }
      }

      void close() {
         for (NativeImage level : this.levels) {
            level.close();
         }
      }
   }

   /** Render thread, each frame the phone is visible. {@code screenPixels} is the screen's height in the window. */
   void update(PhoneOS os, float mx, float my, float screenPixels) {
      Minecraft mc = Minecraft.getInstance();
      if (!this.registered) {
         this.register(mc);
      }

      this.os = os;
      this.mouseX = mx;
      this.mouseY = my;
      this.lastWanted = System.nanoTime();
      if (screenPixels > 0.0F) {
         this.wantedScale = pickScale(screenPixels / PhoneOS.H);
      }

      this.startWorker();
      Frame frame = this.ready.getAndSet(null);
      if (frame != null) {
         this.texture.upload(frame);
         Frame old = this.spare.getAndSet(frame);
         if (old != null && old != frame) {
            old.close();
         }
      }
   }

   private static float pickScale(float want) {
      float best = SCALES[0];

      for (float s : SCALES) {
         if (Math.abs(s - want) < Math.abs(best - want)) {
            best = s;
         }
      }

      return best;
   }

   void invalidate() {
      this.forced = true;
   }

   private void startWorker() {
      if (this.worker == null) {
         this.worker = new Thread(this::loop, "Pocket Phone screen");
         this.worker.setDaemon(true);
         this.worker.setPriority(Thread.NORM_PRIORITY - 1);
         this.worker.start();
      }
   }

   private void loop() {
      BufferedImage image = null;
      int lastHash = 0;
      float lastScale = 0.0F;

      while (true) {
         long start = System.nanoTime();

         try {
            PhoneOS os = this.os;
            // Sleep while the phone is away (no frames wanted for a while).
            if (os == null || start - this.lastWanted > 250_000_000L) {
               Thread.sleep(50L);
               continue;
            }

            float scale = this.wantedScale;
            float mx = this.mouseX;
            float my = this.mouseY;
            int hash = os.stateHash() * 31 + Math.round(mx) * 7 + Math.round(my);
            if (this.forced || hash != lastHash || scale != lastScale) {
               this.forced = false;
               lastHash = hash;
               lastScale = scale;
               int w = Math.round(PhoneOS.W * scale);
               int h = Math.round(PhoneOS.H * scale);
               if (image == null || image.getWidth() != w || image.getHeight() != h) {
                  image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
               }

               Graphics2D g = image.createGraphics();

               try {
                  g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                  g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                  g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
                  g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
                  g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                  g.scale(scale, scale);
                  os.render(g, mx, my);
               } finally {
                  g.dispose();
               }

               Frame frame = this.spare.getAndSet(null);
               if (frame == null || frame.scale != scale) {
                  if (frame != null) {
                     frame.close();
                  }

                  frame = new Frame(scale);
               }

               fill(frame, ((DataBufferInt)image.getRaster().getDataBuffer()).getData());
               Frame old = this.ready.getAndSet(frame);
               if (old != null) {
                  Frame keep = this.spare.getAndSet(old);
                  if (keep != null) {
                     keep.close();
                  }
               }
            }
         } catch (InterruptedException var14) {
            return;
         } catch (RuntimeException | LinkageError var15) {
            PocketPhone.LOGGER.error("Phone screen failed to draw", var15);
            this.sleepQuietly(200L);
         }

         long left = FRAME_NANOS - (System.nanoTime() - start);
         if (left > 1_000_000L) {
            this.sleepQuietly(left / 1_000_000L);
         }
      }
   }

   private void sleepQuietly(long ms) {
      try {
         Thread.sleep(ms);
      } catch (InterruptedException var4) {
         Thread.currentThread().interrupt();
      }
   }

   /** Copies ARGB pixels into the RGBA level 0 and box-filters the smaller levels. */
   private static void fill(Frame frame, int[] src) {
      NativeImage top = frame.levels[0];
      int w = frame.w;
      int h = frame.h;
      IntBuffer out = MemoryUtil.memIntBuffer(top.getPointer(), w * h);

      for (int i = 0; i < w * h; i++) {
         int v = src[i];
         // NativeImage is RGBA in memory: as a little-endian int that is ABGR, so swap red and blue.
         out.put(i, v & 0xFF00FF00 | (v & 0xFF) << 16 | v >>> 16 & 0xFF);
      }

      for (int l = 1; l < MIP_LEVELS; l++) {
         NativeImage a = frame.levels[l - 1];
         NativeImage b = frame.levels[l];
         int aw = a.getWidth();
         int ah = a.getHeight();
         int bw = b.getWidth();
         int bh = b.getHeight();
         IntBuffer ia = MemoryUtil.memIntBuffer(a.getPointer(), aw * ah);
         IntBuffer ib = MemoryUtil.memIntBuffer(b.getPointer(), bw * bh);

         for (int y = 0; y < bh; y++) {
            int y0 = Math.min(ah - 1, y * 2) * aw;
            int y1 = Math.min(ah - 1, y * 2 + 1) * aw;

            for (int x = 0; x < bw; x++) {
               int x0 = Math.min(aw - 1, x * 2);
               int x1 = Math.min(aw - 1, x * 2 + 1);
               ib.put(y * bw + x, avg(ia.get(y0 + x0), ia.get(y0 + x1), ia.get(y1 + x0), ia.get(y1 + x1)));
            }
         }
      }
   }

   private static int avg(int a, int b, int c, int d) {
      int lo = ((a & 0x00FF00FF) + (b & 0x00FF00FF) + (c & 0x00FF00FF) + (d & 0x00FF00FF) + 0x00020002) >>> 2 & 0x00FF00FF;
      int hi = ((a >>> 8 & 0x00FF00FF) + (b >>> 8 & 0x00FF00FF) + (c >>> 8 & 0x00FF00FF) + (d >>> 8 & 0x00FF00FF) + 0x00020002) >>> 2 & 0x00FF00FF;
      return lo | hi << 8;
   }

   private void register(Minecraft mc) {
      this.texture = new ScreenTexture();
      mc.getTextureManager().register(TEXTURE, this.texture);
      DynamicTexture white = new DynamicTexture(() -> "pocketphone white", 4, 4, false);
      NativeImage px = white.getPixels();

      for (int y = 0; y < 4; y++) {
         for (int x = 0; x < 4; x++) {
            px.setPixelABGR(x, y, -1);
         }
      }

      white.upload();
      mc.getTextureManager().register(WHITE, white);
      // Give the screen texture a black picture right away: until the OS thread finishes its first frame the
      // texture would otherwise be missing and the game draws its purple-black placeholder for a moment.
      Frame blank = new Frame(0.75F);
      int[] black = new int[blank.w * blank.h];
      java.util.Arrays.fill(black, 0xFF000000);
      fill(blank, black);
      this.texture.upload(blank);
      blank.close();
      this.registered = true;
   }

   /** GPU side: recreated when the drawing size changes; trilinear filtering. */
   private static final class ScreenTexture extends AbstractTexture {
      private int w;
      private int h;

      void upload(Frame frame) {
         GpuDevice device = RenderSystem.getDevice();
         if (this.texture == null || this.w != frame.w || this.h != frame.h) {
            this.releaseTextures();
            this.w = frame.w;
            this.h = frame.h;
            this.texture = device.createTexture(
               () -> "pocketphone screen", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, GpuFormat.RGBA8_UNORM, frame.w, frame.h, 1, MIP_LEVELS
            );
            this.textureView = device.createTextureView(this.texture);
            this.sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR, true);
         }

         for (int i = 0; i < MIP_LEVELS; i++) {
            device.createCommandEncoder().writeToTexture(this.texture, frame.levels[i], i, 0, 0, 0);
         }
      }
   }

   /** For tests: not available any more (drawing happens on the worker). */
   public BufferedImage image() {
      return null;
   }
}
