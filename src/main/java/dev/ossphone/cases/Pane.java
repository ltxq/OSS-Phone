package dev.ossphone.cases;

import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * A piece of the decorating window. What is on it is laid out at once, where the mouse is handled; it is painted on a
 * thread of its own, so that neither the game nor the phone ever waits for letters to be drawn.
 */
public final class Pane {
   /** A finished picture, red in the lowest byte. */
   public static final class Frame {
      public final int w;
      public final int h;
      public final int[] px;

      Frame(int w, int h) {
         this.w = w;
         this.h = h;
         this.px = new int[w * h];
      }
   }

   record Job(List<Consumer<Graphics2D>> ops, int w, int h, float scale) {
   }

   /** Where it is in the window, in the window's own units. */
   public float x;
   public float y;
   public float w;
   public float h;
   public boolean dirty = true;
   private final AtomicReference<Job> job = new AtomicReference<>();
   private final AtomicReference<Frame> ready = new AtomicReference<>();
   private final AtomicReference<Frame> spare = new AtomicReference<>();
   private BufferedImage image;

   public void put(List<Consumer<Graphics2D>> ops, float scale) {
      this.job.set(new Job(ops, Math.max(1, Math.round(this.w * scale)), Math.max(1, Math.round(this.h * scale)), scale));
   }

   /** Painting thread. */
   public boolean paint() {
      Job j = this.job.getAndSet(null);
      if (j == null) {
         return false;
      }

      if (this.image == null || this.image.getWidth() != j.w || this.image.getHeight() != j.h) {
         this.image = new BufferedImage(j.w, j.h, BufferedImage.TYPE_INT_ARGB);
      }

      Graphics2D g = Art.graphics(this.image);
      g.setComposite(AlphaComposite.Clear);
      g.fillRect(0, 0, j.w, j.h);
      g.setComposite(AlphaComposite.SrcOver);
      g.scale(j.scale, j.scale);
      for (Consumer<Graphics2D> op : j.ops) {
         op.accept(g);
      }

      g.dispose();
      Frame f = this.spare.getAndSet(null);
      if (f == null || f.w != j.w || f.h != j.h) {
         f = new Frame(j.w, j.h);
      }

      int[] src = ((DataBufferInt)this.image.getRaster().getDataBuffer()).getData();
      for (int i = 0; i < src.length; i++) {
         int v = src[i];
         f.px[i] = v & 0xFF00FF00 | (v & 0xFF) << 16 | v >>> 16 & 0xFF;
      }

      Frame old = this.ready.getAndSet(f);
      if (old != null) {
         this.spare.set(old);
      }

      return true;
   }

   /** The newest picture, once, or null; give it back with {@link #back} when it is copied. */
   public Frame take() {
      return this.ready.getAndSet(null);
   }

   public void back(Frame f) {
      this.spare.set(f);
   }
}
