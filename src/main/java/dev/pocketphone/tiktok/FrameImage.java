package dev.pocketphone.tiktok;

import dev.pocketphone.tiktok.web.FrameSource;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Turns the newest RGBA frame of a page into a BufferedImage, reusing its pixels. Render thread only. */
public final class FrameImage {
   private BufferedImage image;
   private int[] pixels;
   private long sequence = -1L;

   public BufferedImage latest(FrameSource frames) {
      if (frames == null) {
         return null;
      } else {
         if (frames.sequence() != this.sequence) {
            frames.copyLatest(this::copy);
         }

         return this.image;
      }
   }

   public void reset() {
      this.sequence = -1L;
      this.image = null;
      this.pixels = null;
   }

   private void copy(ByteBuffer rgba, int w, int h, long seq) {
      if (this.image == null || this.image.getWidth() != w || this.image.getHeight() != h) {
         this.image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
         this.pixels = ((DataBufferInt)this.image.getRaster().getDataBuffer()).getData();
      }

      // Read the RGBA bytes as little-endian ints in one bulk copy, then swap R and B in place.
      int n = w * h;
      int[] dst = this.pixels;
      rgba.duplicate().order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().get(0, dst, 0, n);

      for (int i = 0; i < n; i++) {
         int v = dst[i];
         dst[i] = (v & 0xFF) << 16 | v & 0xFF00 | v >>> 16 & 0xFF;
      }

      this.sequence = seq;
   }
}
