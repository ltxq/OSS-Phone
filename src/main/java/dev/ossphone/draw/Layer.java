package dev.ossphone.draw;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;

/**
 * One sheet of film in a picture. What is on it never changes its size: another size is another layer. While nobody
 * draws on it, it {@link #rest rests}: then it only takes memory for the part that has something on it.
 */
final class Layer {
   /** What can be set of a layer, apart from what is drawn on it. */
   static final class Look {
      String name = "";
      boolean visible = true;
      /** Only seen where the layer below has something. */
      boolean clip;
      /** Only what is there already takes color. */
      boolean keep;
      boolean locked;
      int opacity = 100;
      Blend.Mode mode = Blend.Mode.NORMAL;
      /** Where something lies on this one, the layer is not seen. */
      transient Layer mask;
      /** For the file: a mask follows. */
      boolean masked;
      /** The folder it lies in, or 0. */
      int folder;
      /** What is written on it, or null: then it is only a picture. */
      Words words;
      /** The line it was made of, or null: its points can still be moved. */
      Bezier curve;
      /** A mark to find it again, 0 for none: see {@link Panels#LABELS}. */
      int label;
      /** Its lines are what the bucket on another layer stops at. */
      boolean lines;
      /** It has no color of its own, it changes what lies below it; or null. */
      Adjust adjust;
      /** What goes around everything on it, or null. */
      Style style;

      Look copy() {
         Look l = new Look();
         l.name = this.name;
         l.visible = this.visible;
         l.clip = this.clip;
         l.keep = this.keep;
         l.locked = this.locked;
         l.opacity = this.opacity;
         l.mode = this.mode;
         l.mask = this.mask;
         l.masked = this.mask != null;
         l.folder = this.folder;
         l.words = this.words;
         l.curve = this.curve;
         l.label = this.label;
         l.lines = this.lines;
         l.adjust = this.adjust;
         l.style = this.style;
         return l;
      }

      /** What is drawn now is only a picture, neither text nor a line with points. */
      void plain() {
         this.words = null;
         this.curve = null;
      }
   }

   /** Pixels of a part of the picture; around it there is nothing. They never change. */
   record Held(int x, int y, int w, int h, int[] px) {
   }

   private static final Held NOTHING = new Held(0, 0, 0, 0, new int[0]);
   final int w;
   final int h;
   /** All of it, while it is drawn on. */
   private BufferedImage image;
   private int[] px;
   private Held held = NOTHING;
   private int restRev = -1;
   Look look = new Look();
   /** Goes up with every change of what is drawn. */
   int rev;
   /** As it was last written to the disk. */
   byte[] packed;
   int packedRev = -1;
   BufferedImage thumb;
   int thumbRev = -1;
   /** What its {@link Style} puts around it, and for what that was made. */
   Layer around;
   Style aroundOf;
   int aroundRev = -1;
   Layer aroundMask;
   int aroundMaskRev = -1;

   Layer(int w, int h, String name) {
      this.w = w;
      this.h = h;
      this.look.name = name;
   }

   Layer copy() {
      Layer l = new Layer(this.w, this.h, this.look.name);
      l.held = this.snap();
      l.look = this.look.copy();
      l.look.mask = this.look.mask == null ? null : this.look.mask.copy();
      return l;
   }

   static BufferedImage picture(int w, int h) {
      return new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE);
   }

   static int[] pixels(BufferedImage image) {
      return ((DataBufferInt)image.getRaster().getDataBuffer()).getData();
   }

   // ------------------------------------------------------------ its pixels

   /** All pixels, to read and to draw on. Do not keep them: they are other ones after a rest. */
   int[] px() {
      if (this.px == null) {
         this.image = picture(this.w, this.h);
         this.px = pixels(this.image);
         Held b = this.held;
         for (int y = 0; y < b.h; y++) {
            System.arraycopy(b.px, y * b.w, this.px, (b.y + y) * this.w + b.x, b.w);
         }

         this.held = null;
         this.restRev = -1;
      }

      return this.px;
   }

   BufferedImage image() {
      this.px();
      return this.image;
   }

   /** Nobody draws on it for now: only the part with something on it is kept. */
   void rest() {
      if (this.px == null || this.restRev == this.rev) {
         return;
      }

      this.restRev = this.rev;
      int[] b = this.bounds();
      if (b == null) {
         this.held = NOTHING;
      } else if ((long)(b[2] - b[0]) * (b[3] - b[1]) * 10L > (long)this.w * this.h * 8L) {
         return;
      } else {
         this.held = this.part(b);
      }

      this.px = null;
      this.image = null;
   }

   private Held part(int[] b) {
      int bw = b[2] - b[0];
      int bh = b[3] - b[1];
      int[] to = new int[bw * bh];
      for (int y = 0; y < bh; y++) {
         System.arraycopy(this.px, (b[1] + y) * this.w + b[0], to, y * bw, bw);
      }

      return new Held(b[0], b[1], bw, bh, to);
   }

   /** As it is now, for another thread: what is drawn later does not change it. */
   Held snap() {
      if (this.px == null) {
         return this.held;
      }

      int[] b = this.bounds();
      return b == null ? NOTHING : this.part(b);
   }

   /** What there is to read, without waking it. */
   Held read() {
      return this.px == null ? this.held : new Held(0, 0, this.w, this.h, this.px);
   }

   int at(int x, int y) {
      Held b = this.px == null ? this.held : null;
      if (b == null) {
         return this.px[y * this.w + x];
      }

      return x < b.x || y < b.y || x >= b.x + b.w || y >= b.y + b.h ? 0 : b.px[(y - b.y) * b.w + x - b.x];
   }

   long bytes() {
      return (this.px == null ? this.held.px.length : this.px.length) * 4L;
   }

   /** What is seen of it: without what its mask hides. */
   int[] seen() {
      Layer m = this.look.mask;
      if (m == null) {
         return this.px();
      }

      int[] from = this.px();
      int[] out = new int[from.length];
      for (int i = 0; i < out.length; i++) {
         out[i] = from[i] == 0 ? 0 : Blend.scale(from[i], 255 - (m.at(i % this.w, i / this.w) >>> 24));
      }

      return out;
   }

   boolean empty() {
      Held b = this.read();
      for (int c : b.px) {
         if (c != 0) {
            return false;
         }
      }

      return true;
   }

   /** x, y, x and y of the end of what is drawn, or null. */
   int[] bounds() {
      Held b = this.read();
      int top = 0;
      while (top < b.h && blank(b, top)) {
         top++;
      }

      if (top == b.h) {
         return null;
      }

      int end = b.h;
      while (blank(b, end - 1)) {
         end--;
      }

      int x0 = b.w;
      int x1 = 0;
      for (int y = top; y < end; y++) {
         int at = y * b.w;
         for (int x = 0; x < x0; x++) {
            if (b.px[at + x] >>> 24 != 0) {
               x0 = x;
            }
         }

         for (int x = b.w - 1; x >= x1; x--) {
            if (b.px[at + x] >>> 24 != 0) {
               x1 = x + 1;
            }
         }
      }

      return new int[]{b.x + x0, b.y + top, b.x + x1, b.y + end};
   }

   private static boolean blank(Held b, int y) {
      for (int i = y * b.w, end = i + b.w; i < end; i++) {
         if (b.px[i] >>> 24 != 0) {
            return false;
         }
      }

      return true;
   }
}
