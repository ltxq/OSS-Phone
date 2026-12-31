package dev.ossphone.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.ossphone.OssPhone;
import dev.ossphone.os.PhoneOS;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.nio.IntBuffer;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.lwjgl.system.MemoryUtil;

/**
 * The phone's display. The OS draws with Java2D on its own thread (so the game never waits for it) at
 * about the size the screen has in the window, which keeps text sharp; the render thread only uploads
 * finished frames, with mipmaps and linear filtering so the small in-hand view is smooth too.
 */
public final class ScreenCanvas {
   public static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(OssPhone.ID, "phone_screen");
   public static final Identifier WHITE = Identifier.fromNamespaceAndPath(OssPhone.ID, "white");
   /** Drawing scales (texture pixels per logical pixel); the nearest to the on-screen size is used. */
   private static final float[] SCALES = new float[]{0.75F, 1.0F, 1.25F, 1.5F, 1.75F, 2.0F};
   private static final int MIP_LEVELS = 4;
   private static final long FRAME_NANOS = 16_000_000L;
   /** A friend's picture, a video or the camera's view is looked for more often, so that each is up as long as the others. */
   private static final long VIDEO_NANOS = 5_000_000L;

   private dev.ossphone.mc.ScreenTexture texture;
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
   /** Whoever else sees the screen: the app on a real phone. It is painted for them while the phone is away, too. */
   interface Watcher {
      float SCALE = 1.25F;

      boolean on();

      /** The worker's thread, before each picture: what is done there moves on now. */
      default void before(PhoneOS os) {
      }

      /** Pictures a second it can show. */
      default int rate() {
         return 60;
      }

      /** The worker's thread; the pixels are only good until it returns. */
      void picture(int[] argb, int w, int h);
   }

   private volatile Watcher watcher;
   /** Others look at the screen that is held out to them; it gets a picture now and then after something changed. */
   private volatile java.util.function.Supplier<dev.ossphone.air.Glimpse.Mine> glimpse = () -> null;
   private boolean glimpseOwed;

   void glimpse(java.util.function.Supplier<dev.ossphone.air.Glimpse.Mine> to) {
      this.glimpse = to;
   }

   /** Nanoseconds between two pictures of a fast monitor, or 0: slower ones get more than they show, so that each is up as long as the others. */
   private volatile long monitor;
   private long monitorAt;
   /** Nanoseconds that drawing takes, about. */
   private double cost;

   void watch(PhoneOS os, Watcher w) {
      this.watcher = w;
      if (this.os == null) {
         this.os = os;
      }

      this.forced = true;
      this.startWorker();
   }

   /** Rows that are sent to the graphics card together. Every smaller level has whole rows for them. */
   static final int BAND = 16;
   /** The worker's: the last picture, to find what changed, and the frames there are. */
   private int[] before;
   private int beforeW;
   private final java.util.List<Frame> frames = new java.util.ArrayList<>();
   private final java.util.BitSet changed = new java.util.BitSet();
   /** Rows that got lost on their way would stay wrong until they change again, so all of them are sent once more after a while. */
   private static final long AGAIN_NANOS = 1_000_000_000L;
   private boolean owed;
   private long allAt;

   /** A finished picture: RGBA mip levels. */
   private static final class Frame {
      /** Bands in which this one is older than {@link ScreenCanvas#before} (only the worker's). */
      final java.util.BitSet stale = new java.util.BitSet();
      /** Bands that differ from what the graphics card has. */
      final java.util.BitSet news = new java.util.BitSet();
      volatile boolean closed;
      final float scale;
      final int w;
      final int h;
      final NativeImage[] levels;

      Frame(float scale) {
         this.scale = scale;
         this.w = Math.round(PhoneOS.W * scale);
         this.h = Math.round(PhoneOS.H * scale);
         this.levels = new NativeImage[MIP_LEVELS];
         this.stale.set(0, bands(this.h));

         for (int i = 0; i < MIP_LEVELS; i++) {
            this.levels[i] = new NativeImage(Math.max(1, this.w >> i), Math.max(1, this.h >> i), false);
         }
      }

      void close() {
         this.closed = true;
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

      if (this.lastWanted - this.monitorAt > 2_000_000_000L) {
         this.monitorAt = this.lastWanted;
         int hertz = dev.ossphone.mc.Mc.hertz();
         this.monitor = hertz >= 100 ? 1_000_000_000L / hertz : 0L;
      }

      this.startWorker();
      Frame frame = this.ready.getAndSet(null);
      if (frame != null) {
         this.texture.upload(frame.w, frame.h, frame.levels, runs(frame.news, frame.h));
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
         this.worker = new Thread(this::loop, "OSS Phone screen");
         this.worker.setDaemon(true);
         this.worker.setPriority(Thread.NORM_PRIORITY - 1);
         this.worker.start();
      }
   }

   private void loop() {
      BufferedImage image = null;
      int lastHash = 0;
      float lastScale = 0.0F;
      // The game has not got the last picture: the phone was away.
      boolean missed = false;
      long due = System.nanoTime();

      while (true) {
         long start = System.nanoTime();

         try {
            PhoneOS os = this.os;
            if (os != null) {
               // Also while the phone is away: a finger is let go, a photo was saved.
               os.takeInput();
            }

            // Sleep while the phone is away (no frames wanted for a while).
            long away = start - this.lastWanted;
            if (os != null) {
               os.tidy(away);
            }

            Watcher eye = this.watcher;
            boolean watched = eye != null && eye.on();
            boolean seen = away <= 250_000_000L;
            if (seen && missed) {
               missed = false;
               this.forced = true;
            }

            if (os == null || !seen && !watched) {
               if (image != null && away > 60_000_000_000L) {
                  image = null;
                  this.letGo();
               }

               Thread.sleep(50L);
               continue;
            }

            if (watched) {
               eye.before(os);
            }

            // Somebody has it in their hand: it must not wait for what the computer does besides.
            int first = watched ? Thread.NORM_PRIORITY + 1 : Thread.NORM_PRIORITY - 1;
            if (Thread.currentThread().getPriority() != first) {
               Thread.currentThread().setPriority(first);
            }

            float scale = !seen ? Watcher.SCALE : watched ? Math.max(Watcher.SCALE, this.wantedScale) : this.wantedScale;
            float mx = seen ? this.mouseX : -1000.0F;
            float my = seen ? this.mouseY : -1000.0F;
            int hash = os.point(mx, my) * 1000003 + os.stateHash();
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

               this.cost += (System.nanoTime() - start - this.cost) * 0.05;
               this.glimpseOwed = true;
               int[] pixels = ((DataBufferInt)image.getRaster().getDataBuffer()).getData();
               if (watched) {
                  eye.picture(pixels, w, h);
               }

               if (seen) {
                  this.finish(pixels, w, h, scale);
               } else {
                  missed = true;
               }
            } else if (seen && this.owed && image != null && start - this.allAt >= AGAIN_NANOS) {
               this.finish(((DataBufferInt)image.getRaster().getDataBuffer()).getData(), image.getWidth(), image.getHeight(), scale);
            }

            dev.ossphone.air.Glimpse.Mine others = image != null ? this.glimpse.get() : null;
            if (others != null && (this.glimpseOwed || others.fresh()) && others.wants()) {
               this.glimpseOwed = false;
               others.picture(((DataBufferInt)image.getRaster().getDataBuffer()).getData(), image.getWidth(), image.getHeight());
            }
         } catch (InterruptedException var14) {
            return;
         } catch (Throwable var15) {
            // Whatever it was: without this thread the phone could not even be put away.
            OssPhone.LOGGER.error("Phone screen failed to draw", var15);
            // Not known what of it was handed over: all of it next time.
            this.before = null;
            this.sleepQuietly(200L);
         }

         Watcher eye = this.watcher;
         long every = FRAME_NANOS;
         if (this.os != null && this.os.moving()) {
            // Never more than the monitor shows, and with time left between them: each one costs the game something, too.
            every = Math.min(FRAME_NANOS, Math.max(Math.max(VIDEO_NANOS, this.monitor), (long)(this.cost * 1.6)));
         }

         if (eye != null && eye.on()) {
            // As often as the real phone shows a picture, if drawing leaves room for that.
            long theirs = 1_000_000_000L / Math.max(30, eye.rate());
            every = Math.min(every, theirs < FRAME_NANOS && this.cost > theirs * 0.6 ? theirs * 2L : theirs);
         }

         // By the clock and not from the end of the last one: what one took longer the next one waits shorter.
         long now = System.nanoTime();
         due = Math.max(due + every, now - every);
         long left = due - now;
         if (left > 500_000L) {
            this.sleepQuietly(Math.max(1L, Math.round(Math.min(left, every) / 1.0E6)));
         }
      }
   }

   private static int bands(int h) {
      return (h + BAND - 1) / BAND;
   }

   /** Hands the picture over: only what differs from the last one is copied and sent on, often a few rows. */
   private void finish(int[] src, int w, int h, float scale) {
      this.changed.clear();
      if (this.before == null || this.before.length != src.length || this.beforeW != w) {
         this.before = src.clone();
         this.beforeW = w;
         this.changed.set(0, bands(h));
      } else {
         for (int b = 0; b < bands(h); b++) {
            int from = b * BAND * w;
            int to = Math.min(h, (b + 1) * BAND) * w;
            int at = java.util.Arrays.mismatch(this.before, from, to, src, from, to);
            if (at >= 0) {
               System.arraycopy(src, from + at, this.before, from + at, to - from - at);
               this.changed.set(b);
            }
         }
      }

      boolean same = this.changed.isEmpty();
      this.owed |= !same;
      long now = System.nanoTime();
      if (this.owed && now - this.allAt >= AGAIN_NANOS) {
         this.changed.set(0, bands(h));
         this.allAt = now;
         this.owed = !same;
      }

      if (this.changed.isEmpty()) {
         return;
      }

      this.frames.removeIf(f -> f.closed);
      this.frames.forEach(f -> f.stale.or(this.changed));
      Frame frame = this.spare.getAndSet(null);
      if (frame == null || frame.w != w || frame.h != h) {
         if (frame != null) {
            frame.close();
         }

         frame = new Frame(scale);
         this.frames.add(frame);
      }

      fill(frame, src, runs(frame.stale, h));
      frame.stale.clear();
      frame.news.clear();
      frame.news.or(this.changed);
      // One that the game never fetched: what was new in it still is.
      Frame old = this.ready.getAndSet(null);
      if (old != null) {
         frame.news.or(old.news);
      }

      this.ready.set(frame);
      if (old != null) {
         Frame keep = this.spare.getAndSet(old);
         if (keep != null) {
            keep.close();
         }
      }
   }

   /** Bands that lie together: first row, row after the last one, and so on. */
   private static int[] runs(java.util.BitSet bands, int h) {
      int[] out = new int[bands.cardinality() * 2];
      int n = 0;
      for (int b = bands.nextSetBit(0); b >= 0 && b * BAND < h; ) {
         int end = bands.nextClearBit(b);
         out[n++] = b * BAND;
         out[n++] = Math.min(h, end * BAND);
         b = bands.nextSetBit(end);
      }

      return java.util.Arrays.copyOf(out, n);
   }

   /** The phone is away for a while: some ten megabytes less. */
   private void letGo() {
      this.forced = true;
      this.before = null;
      for (AtomicReference<Frame> r : java.util.List.of(this.ready, this.spare)) {
         Frame f = r.getAndSet(null);
         if (f != null) {
            f.close();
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

   /** Copies ARGB pixels of these rows into the RGBA level 0 and box-filters the smaller levels. */
   private static void fill(Frame frame, int[] src, int[] runs) {
      NativeImage top = frame.levels[0];
      int w = frame.w;
      int h = frame.h;
      IntBuffer out = MemoryUtil.memIntBuffer(dev.ossphone.mc.Mc.address(top), w * h);

      for (int r = 0; r < runs.length; r += 2) {
         for (int i = runs[r] * w, end = runs[r + 1] * w; i < end; i++) {
            int v = src[i];
            // NativeImage is RGBA in memory: as a little-endian int that is ABGR, so swap red and blue.
            out.put(i, v & 0xFF00FF00 | (v & 0xFF) << 16 | v >>> 16 & 0xFF);
         }
      }

      for (int l = 1; l < MIP_LEVELS; l++) {
         NativeImage a = frame.levels[l - 1];
         NativeImage b = frame.levels[l];
         int aw = a.getWidth();
         int ah = a.getHeight();
         int bw = b.getWidth();
         int bh = b.getHeight();
         IntBuffer ia = MemoryUtil.memIntBuffer(dev.ossphone.mc.Mc.address(a), aw * ah);
         IntBuffer ib = MemoryUtil.memIntBuffer(dev.ossphone.mc.Mc.address(b), bw * bh);

         for (int r = 0; r < runs.length; r += 2) {
            for (int y = runs[r] >> l, end = levelEnd(runs[r + 1], h, bh, l); y < end; y++) {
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
   }

   /** The row after the last one, in a smaller level. */
   public static int levelEnd(int to, int h, int levelH, int level) {
      return to >= h ? levelH : Math.min(levelH, to >> level);
   }

   private static int avg(int a, int b, int c, int d) {
      int lo = ((a & 0x00FF00FF) + (b & 0x00FF00FF) + (c & 0x00FF00FF) + (d & 0x00FF00FF) + 0x00020002) >>> 2 & 0x00FF00FF;
      int hi = ((a >>> 8 & 0x00FF00FF) + (b >>> 8 & 0x00FF00FF) + (c >>> 8 & 0x00FF00FF) + (d >>> 8 & 0x00FF00FF) + 0x00020002) >>> 2 & 0x00FF00FF;
      return lo | hi << 8;
   }

   private static boolean whiteMade;

   /** The plain white picture the phone's body is drawn with; also needed where this player never took the phone out. */
   static void white(Minecraft mc) {
      if (whiteMade) {
         return;
      }

      whiteMade = true;
      //? if >=26.4 {
      /*try (NativeImage px = new NativeImage(4, 4, false)) {
         px.fillRect(0, 0, 4, 4, -1);
         mc.getTextureManager().registerProvider(WHITE, new net.minecraft.client.renderer.texture.ExternalTextureProvider(net.minecraft.client.renderer.texture.TextureResources.from2dImage(() -> "ossphone white", px)));
      }
      *///?} elif <1.21.5 {
      /*var white = new net.minecraft.client.renderer.texture.DynamicTexture(4, 4, false);
      white.getPixels().fillRect(0, 0, 4, 4, -1);
      white.upload();
      mc.getTextureManager().register(WHITE, white);
      *///?} else {
      var white = new net.minecraft.client.renderer.texture.DynamicTexture(() -> "ossphone white", 4, 4, false);
      NativeImage px = white.getPixels();

      for (int y = 0; y < 4; y++) {
         for (int x = 0; x < 4; x++) {
            px.setPixelABGR(x, y, -1);
         }
      }

      white.upload();
      mc.getTextureManager().register(WHITE, white);
      //?}
   }

   private void register(Minecraft mc) {
      this.texture = new dev.ossphone.mc.ScreenTexture(MIP_LEVELS);
      white(mc);
      // Give the screen texture a black picture right away: until the OS thread finishes its first frame the
      // texture would otherwise be missing and the game draws its purple-black placeholder for a moment.
      Frame blank = new Frame(0.75F);
      int[] black = new int[blank.w * blank.h];
      java.util.Arrays.fill(black, 0xFF000000);
      int[] all = {0, blank.h};
      fill(blank, black, all);
      this.texture.upload(blank.w, blank.h, blank.levels, all);
      blank.close();
      this.texture.register(TEXTURE);
      this.registered = true;
   }

   /** For tests: not available any more (drawing happens on the worker). */
   public BufferedImage image() {
      return null;
   }
}
