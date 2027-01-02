package dev.ossphone.render;

import com.mojang.blaze3d.platform.NativeImage;
import dev.ossphone.OssPhone;
import dev.ossphone.mc.Mc;
import dev.ossphone.mc.ScreenTexture;
import dev.ossphone.os.PhoneOS;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import net.minecraft.resources.Identifier;
import org.lwjgl.system.MemoryUtil;

/**
 * An app that fills the window of the game in place of the phone. It is painted by the phone's own thread in the window's own
 * pixels; the game only sends the rows that changed on to the graphics card. In between lies a plain veil that gets denser
 * and lighter again.
 */
public final class FullView {
   private static final FullView ONLY = new FullView();
   private static final Identifier PICTURE = Mc.id(OssPhone.ID, "full_view");
   private static final float SECONDS = 0.34F;
   private static final int VEILS = 20;

   /** Between the painter and the game: the picture, and the rows of it that the graphics card has not got. */
   private final java.util.concurrent.locks.ReentrantLock lock = new java.util.concurrent.locks.ReentrantLock();
   private NativeImage pixels;
   private int w;
   private int h;
   /** The window it was painted for. */
   private int forW;
   private int forH;
   /** Bands of {@link ScreenCanvas#BAND} rows. */
   private final java.util.BitSet news = new java.util.BitSet();
   private boolean ready;

   // The game's side.
   private ScreenTexture texture;
   private int shownW;
   private int shownH;
   private ScreenTexture[] veils;
   private int veilColor;
   private float at;
   private long last;
   private volatile int wantW;
   private volatile int wantH;
   private volatile float mouseX = -1000.0F;
   private volatile float mouseY = -1000.0F;
   private volatile float scale = 1.0F;
   private volatile long wantedAt;
   private volatile int color = 0xFFF6F6F9;

   // The painter's side.
   private BufferedImage image;
   private Levels made;
   /** The last picture, to find what is new in this one. */
   private int[] before;
   private int lastHash;
   private boolean all = true;
   /** How much finer or coarser than the window it is painted: less where the computer can't keep up. */
   private float ease = 1.0F;
   private double slow;
   private int steady;
   private long paintedAt;
   /** What a picture takes lately, in nanoseconds. */
   private volatile double cost;

   private FullView() {
   }

   public static FullView get() {
      return ONLY;
   }

   /** Touches are for the app in the window, not for the phone. */
   public boolean takes() {
      return this.at > 0.5F && PhoneRenderer.os().fills();
   }

   /** From pixels of the window to the app's measure. */
   public float measure(double pixel) {
      return (float)pixel / this.scale;
   }

   /** Once a frame while the phone is used. @param x the mouse, in pixels of the window */
   public void frame(CaseRender.Blitter to, int w, int h, double x, double y) {
      boolean on = PhoneRenderer.os().fills();
      long now = System.nanoTime();
      float dt = Math.min(0.05F, (now - this.last) / 1.0E9F);
      this.last = now;
      if (!on && this.at <= 0.0F) {
         if (this.texture != null && now - this.wantedAt > 20_000_000_000L) {
            this.drop();
         }

         return;
      }

      if (on) {
         this.wantW = w;
         this.wantH = h;
         this.mouseX = (float)x;
         this.mouseY = (float)y;
         this.wantedAt = now;
      }

      this.take();
      boolean there = this.texture != null && this.shownW > 0 && (!on || this.shownW == w && this.shownH == h);
      float next = on ? this.at + dt / SECONDS : this.at - dt / SECONDS;
      // Behind the thickest veil it waits for the picture.
      this.at = on && !there ? Math.min(0.5F, next) : Math.max(0.0F, Math.min(1.0F, next));
      if (this.texture != null && this.shownW > 0 && this.at > 0.5F) {
         to.picture(PICTURE, 0, 0, w, h);
      }

      float veil = 1.0F - Math.abs(this.at * 2.0F - 1.0F);
      int i = Math.round(veil * veil * (3.0F - 2.0F * veil) * VEILS);
      if (i > 0) {
         this.veil(to, i, w, h);
      }
   }

   private void veil(CaseRender.Blitter to, int i, int w, int h) {
      int c = this.color;
      if (this.veils == null || this.veilColor != c) {
         boolean fresh = this.veils == null;
         this.veils = fresh ? new ScreenTexture[VEILS] : this.veils;
         this.veilColor = c;
         try (NativeImage px = new NativeImage(4, 4, false)) {
            for (int k = 0; k < VEILS; k++) {
               int a = 255 * (k + 1) / VEILS;
               fill(px, a << 24 | (c & 0xFF) << 16 | c & 0xFF00 | c >> 16 & 0xFF);
               this.veils[k] = fresh ? new ScreenTexture(1) : this.veils[k];
               this.veils[k].upload(4, 4, new NativeImage[]{px}, new int[]{0, 4});
               if (fresh) {
                  this.veils[k].register(Mc.id(OssPhone.ID, "full_veil_" + k));
               }
            }
         }
      }

      to.picture(Mc.id(OssPhone.ID, "full_veil_" + (i - 1)), 0, 0, w, h);
   }

   private static void fill(NativeImage px, int abgr) {
      int[] all = new int[16];
      java.util.Arrays.fill(all, abgr);
      MemoryUtil.memIntBuffer(Mc.address(px), 16).put(0, all);
   }

   /** What was painted goes to the graphics card. */
   private void take() {
      // The game never waits while the painter hands a picture over: it gets that one in its next frame.
      if (!this.lock.tryLock()) {
         return;
      }

      try {
         if (!this.ready || this.news.isEmpty()) {
            return;
         }

         boolean fresh = this.texture == null;
         if (fresh) {
            this.texture = new ScreenTexture(1);
         }

         this.texture.upload(this.w, this.h, new NativeImage[]{this.pixels}, ScreenCanvas.runs(this.news, this.h));
         if (fresh) {
            this.texture.register(PICTURE);
         }

         this.shownW = this.forW;
         this.shownH = this.forH;
         this.news.clear();
      } finally {
         this.lock.unlock();
      }
   }

   private void drop() {
      this.texture.drop(PICTURE);
      this.texture = null;
      this.shownW = 0;
      this.lock.lock();
      try {
         if (this.pixels != null) {
            this.pixels.close();
            this.pixels = null;
         }

         this.ready = false;
      } finally {
         this.lock.unlock();
      }
   }

   /** The phone's thread. Returns false if no app fills the window, then the phone itself is painted. */
   boolean paint(PhoneOS os) {
      if (!os.full()) {
         this.ease = 1.0F;
         this.steady = 0;
         if (this.image != null) {
            this.image = null;
            this.made = null;
            this.before = null;
            this.all = true;
         }

         return false;
      }

      int w = this.wantW;
      int h = this.wantH;
      if (w < 16 || h < 16 || System.nanoTime() - this.wantedAt > 400_000_000L) {
         // Not looked at: also right after it was asked for, as the game has not come round to it.
         return true;
      }

      float k = os.fullScale(w, h);
      float mx = this.mouseX / k;
      float my = this.mouseY / k;
      int hash = (os.pointFull(mx, my) * 1000003 + os.stateHash()) * 31 + Float.floatToIntBits(k);
      float fine = os.fullFine(h) * this.ease;
      int pw = Math.max(16, Math.round(w * fine));
      int ph = Math.max(16, Math.round(h * fine));
      // Pixels that are painted for one of the app's.
      float q = k * pw / w;
      boolean fresh = this.image == null || this.image.getWidth() != pw || this.image.getHeight() != ph || this.scale != k;
      if (!fresh && !this.all && hash == this.lastHash) {
         return true;
      }

      this.lastHash = hash;
      long began = System.nanoTime();
      if (fresh) {
         this.image = new BufferedImage(pw, ph, BufferedImage.TYPE_INT_RGB);
         this.made = new Levels(pw, ph, 1);
         this.before = null;
         this.scale = k;
      }

      if (this.all) {
         // Not known what of the last one was handed over.
         this.before = null;
      }

      Rectangle2D part = fresh || this.all ? null : os.fullPart();
      this.all = false;
      Rectangle r = new Rectangle(0, 0, pw, ph);
      if (part != null) {
         r = r.intersection(new Rectangle2D.Double(part.getX() * q, part.getY() * q, part.getWidth() * q, part.getHeight() * q).getBounds());
         if (r.isEmpty()) {
            return true;
         }
      }

      Graphics2D g = this.image.createGraphics();
      try {
         g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
         g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
         g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
         g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
         g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
         g.setClip(r);
         g.scale(q, q);
         os.renderFull(g, w / k, h / k, mx, my);
      } finally {
         g.dispose();
      }

      int[] px = ((DataBufferInt)this.image.getRaster().getDataBuffer()).getData();
      this.color = 0xFF000000 | px[0];
      java.util.BitSet changed = this.changed(px, pw, ph);
      int[] runs = ScreenCanvas.runs(changed, ph);
      this.made.update(px, runs);
      this.lock.lock();
      try {
         if (this.pixels == null || this.w != pw || this.h != ph) {
            if (this.pixels != null) {
               this.pixels.close();
            }

            this.pixels = new NativeImage(pw, ph, false);
            this.w = pw;
            this.h = ph;
            changed.set(0, ScreenCanvas.bands(ph));
            runs = new int[]{0, ph};
            this.news.clear();
         }

         this.forW = w;
         this.forH = h;
         java.nio.IntBuffer out = MemoryUtil.memIntBuffer(Mc.address(this.pixels), pw * ph);
         for (int i = 0; i < runs.length; i += 2) {
            int first = runs[i] * pw;
            out.put(first, this.made.dots(0), first, (runs[i + 1] - runs[i]) * pw);
         }

         this.news.or(changed);
         this.ready = true;
      } finally {
         this.lock.unlock();
      }

      if (os.big()) {
         this.keepUp(began);
      }

      return true;
   }

   /** The bands that look different now. Often it is a few rows, and the whole window is eight megabytes. */
   private java.util.BitSet changed(int[] px, int w, int h) {
      java.util.BitSet out = new java.util.BitSet();
      if (this.before == null) {
         this.before = px.clone();
         out.set(0, ScreenCanvas.bands(h));
         return out;
      }

      for (int b = 0; b < ScreenCanvas.bands(h); b++) {
         int from = b * ScreenCanvas.BAND * w;
         int to = Math.min(h, (b + 1) * ScreenCanvas.BAND) * w;
         int at = java.util.Arrays.mismatch(this.before, from, to, px, from, to);
         if (at >= 0) {
            System.arraycopy(px, from + at, this.before, from + at, to - from - at);
            out.set(b);
         }
      }

      return out;
   }

   /** One picture after the other, each of them slow: from now on with fewer pixels. */
   private void keepUp(long began) {
      long now = System.nanoTime();
      long took = now - began;
      this.cost += (took - this.cost) * 0.05;
      if (began - this.paintedAt > 150_000_000L) {
         this.steady = 0;
         this.slow = 0.0;
      }

      this.paintedAt = now;
      // A single hitch says nothing about the others.
      this.slow += (Math.min(took, 30_000_000L) - this.slow) * 0.08;
      if (++this.steady > 45 && this.slow > 13_000_000.0 && this.ease > 0.5F) {
         this.ease = Math.max(0.5F, this.ease * 0.82F);
         this.steady = 0;
         this.slow = 0.0;
      }
   }

   double cost() {
      return this.cost;
   }

   /** Painting went wrong: all of it next time. */
   void again() {
      this.all = true;
   }
}
