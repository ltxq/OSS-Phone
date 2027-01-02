package dev.ossphone.draw;

import java.util.Arrays;

/** Color that is not on the layer yet: how much of it lies where, so that one stroke over itself does not get darker than it may. */
final class Wet {
   final int w;
   final int h;
   final float[] a;
   /** Each place's own color, if the brush has more than one. */
   private int[] rgb;
   /** Where there is any. */
   final Area used = new Area();
   /** Where it changed since it was last laid on. */
   final Area fresh = new Area();

   Wet(int w, int h) {
      this.w = w;
      this.h = h;
      this.a = new float[w * h];
   }

   int[] rgb() {
      if (this.rgb == null) {
         this.rgb = new int[this.w * this.h];
      }

      return this.rgb;
   }

   void touch(int x0, int y0, int x1, int y1) {
      this.used.add(x0, y0, x1, y1);
      this.fresh.add(x0, y0, x1, y1);
   }

   void clear() {
      Area u = this.used.in(this.w, this.h);
      for (int y = u.y0; y < u.y1; y++) {
         Arrays.fill(this.a, y * this.w + u.x0, y * this.w + u.x1, 0.0F);
      }

      this.fresh.add(u);
      this.used.clear();
   }

   /** @param color 0xRRGGBB */
   void put(int i, float s, boolean most, boolean many, int color) {
      float was = this.a[i];
      float now = most ? Math.max(was, s) : was + (1.0F - was) * s;
      if (many) {
         if (was <= 0.0F || s >= 0.999F) {
            this.rgb[i] = color;
         } else {
            float k = Math.min(1.0F, s / now);
            int c = this.rgb[i];
            int r = (c >> 16 & 255) + Math.round(((color >> 16 & 255) - (c >> 16 & 255)) * k);
            int g = (c >> 8 & 255) + Math.round(((color >> 8 & 255) - (c >> 8 & 255)) * k);
            int b = (c & 255) + Math.round(((color & 255) - (c & 255)) * k);
            this.rgb[i] = r << 16 | g << 8 | b;
         }
      }

      this.a[i] = now;
   }

   /** How what is wet is laid on a layer. */
   static final class Ink {
      /** 0xRRGGBB */
      int color;
      boolean many;
      float opacity = 1.0F;
      boolean erase;
      Blend.Mode mode = Blend.Mode.NORMAL;
      Grain grain = Grain.NONE;
      float depth;
      /** Darker at the rim, as water leaves it. */
      boolean rim;
      /** A pattern of dots or lines in place of a full area: see {@link Tone}. */
      Tone tone = Tone.FULL;
      float toneSize = 12.0F;
   }

   /** Lays what changed on the layer, from what was there before the stroke. */
   Area lay(Sheet s, Tiles t, Ink ink) {
      Area f = this.fresh.copy().in(this.w, this.h);
      this.fresh.clear();
      if (f.empty()) {
         return f;
      }

      t.keep(f.x0, f.y0, f.x1, f.y1);
      int[] px = t.layer.px();
      boolean atop = t.layer.look.keep;
      float[] noise = ink.grain.noise();
      for (int y = f.y0; y < f.y1; y++) {
         int row = y * this.w;
         for (int bx = f.x0; bx < f.x1; ) {
            int end = Math.min(f.x1, (bx / Tiles.SIDE + 1) * Tiles.SIDE);
            int[] tile = t.tile(bx, y);
            int off = (y & Tiles.SIDE - 1) * Tiles.SIDE;
            for (int x = bx; x < end; x++) {
               int i = row + x;
               int was = tile[off + (x & Tiles.SIDE - 1)];
               float a = this.a[i];
               if (a <= 0.0F) {
                  px[i] = was;
                  continue;
               }

               if (ink.rim) {
                  float d = (a - 0.34F) / 0.15F;
                  float in = Math.min(1.0F, a / 0.3F);
                  a = in * in * (0.42F + 0.4F * (float)Math.exp(-d * d)) * (0.8F + 0.4F * noise[(y & 255) << 8 | x & 255]);
               } else if (noise != null) {
                  a = a * (1.0F + ink.depth) - noise[(y & 255) << 8 | x & 255] * ink.depth;
               }

               if (ink.tone != Tone.FULL) {
                  a *= ink.tone.at(x, y, ink.toneSize);
               }

               a = Math.min(1.0F, a) * ink.opacity;
               if (s.chosen != null) {
                  a *= (s.chosen[i] & 255) / 255.0F;
               }

               int k = (int)(a * 255.0F + 0.5F);
               if (k <= 0) {
                  px[i] = was;
               } else if (ink.erase) {
                  px[i] = Blend.scale(was, 255 - k);
               } else {
                  px[i] = Blend.one(was, Blend.pre(k << 24 | (ink.many ? this.rgb[i] : ink.color) & 0xFFFFFF), ink.mode, atop);
               }
            }

            bx = end;
         }
      }

      t.layer.rev++;
      return f;
   }
}
