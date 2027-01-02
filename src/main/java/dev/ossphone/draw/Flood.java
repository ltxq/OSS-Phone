package dev.ossphone.draw;

import java.util.Arrays;

/** Areas that belong together: for the bucket and the magic wand; what is chosen, larger, smaller and softer; and gradients. */
final class Flood {
   private Flood() {
   }

   private static boolean near(int a, int b, int most) {
      return Math.abs((a >>> 24) - (b >>> 24)) <= most && Math.abs((a >> 16 & 255) - (b >> 16 & 255)) <= most && Math.abs((a >> 8 & 255) - (b >> 8 & 255)) <= most && Math.abs((a & 255) - (b & 255)) <= most;
   }

   /**
    * @param px the colors that decide
    * @param like 0 to 100: how different a color may be
    * @param gap holes in a line up to about twice as wide do not let it out
    */
   static byte[] area(int[] px, int w, int h, int x, int y, int like, int gap) {
      int most = like * 255 / 100;
      int c = px[y * w + x];
      byte[] open = new byte[w * h];
      for (int i = 0; i < open.length; i++) {
         open[i] = near(px[i], c, most) ? (byte)-1 : 0;
      }

      byte[] way = gap <= 0 ? open : grow(open, w, h, -gap);
      if (way[y * w + x] == 0) {
         // Too narrow right there: without looking for gaps, then.
         way = open;
         gap = 0;
      }

      byte[] out = new byte[w * h];
      int[] todo = new int[1024];
      int n = 0;
      todo[n++] = y * w + x;
      while (n > 0) {
         int i = todo[--n];
         int row = i / w * w;
         if (out[i] != 0) {
            continue;
         }

         int a = i;
         while (a > row && way[a - 1] != 0 && out[a - 1] == 0) {
            a--;
         }

         int b = i;
         while (b < row + w - 1 && way[b + 1] != 0 && out[b + 1] == 0) {
            b++;
         }

         Arrays.fill(out, a, b + 1, (byte)-1);
         for (int d = -w; d <= w; d += 2 * w) {
            if (row + d < 0 || row + d >= out.length) {
               continue;
            }

            boolean in = false;
            for (int k = a + d; k <= b + d; k++) {
               boolean go = way[k] != 0 && out[k] == 0;
               if (go && !in) {
                  if (n == todo.length) {
                     todo = Arrays.copyOf(todo, n * 2);
                  }

                  todo[n++] = k;
               }

               in = go;
            }
         }
      }

      if (gap > 0) {
         byte[] wide = grow(out, w, h, gap);
         for (int i = 0; i < out.length; i++) {
            out[i] = open[i] != 0 ? wide[i] : 0;
         }
      }

      return out;
   }

   /** All that is like this color, wherever it is. */
   static byte[] same(int[] px, int c, int like) {
      byte[] out = new byte[px.length];
      for (int i = 0; i < out.length; i++) {
         out[i] = near(px[i], c, like * 255 / 100) ? (byte)-1 : 0;
      }

      return out;
   }

   /** Larger by so many pixels, or smaller if it is below 0. */
   static byte[] grow(byte[] m, int w, int h, int by) {
      boolean less = by < 0;
      int r = Math.abs(by);
      if (r == 0) {
         return m;
      }

      byte[] mid = new byte[m.length];
      byte[] out = new byte[m.length];
      slide(m, mid, w, h, 1, w, r, less);
      slide(mid, out, h, w, w, 1, r, less);
      return out;
   }

   /** The most (or least) within r of each, in lines of n with {@code step} between. */
   private static void slide(byte[] from, byte[] to, int n, int lines, int step, int next, int r, boolean least) {
      int[] q = new int[n];
      for (int l = 0; l < lines; l++) {
         int base = l * next;
         int a = 0;
         int b = 0;
         for (int i = 0; i < n + r; i++) {
            if (i < n) {
               int v = from[base + i * step] & 255;
               while (b > a && (least ? (from[base + q[b - 1] * step] & 255) >= v : (from[base + q[b - 1] * step] & 255) <= v)) {
                  b--;
               }

               q[b++] = i;
            }

            int at = i - r;
            if (at >= 0) {
               while (q[a] < at - r) {
                  a++;
               }

               to[base + at * step] = from[base + q[a] * step];
            }
         }
      }
   }

   /** Larger by r on all sides, with round corners and a smooth rim. */
   static byte[] round(byte[] m, int w, int h, float r) {
      // How far each place is from the next one that has something: first in its column, then across.
      int far = (int)Math.ceil(r) + 2;
      int[] up = new int[m.length];
      for (int x = 0; x < w; x++) {
         int d = far;
         for (int y = 0; y < h; y++) {
            d = (m[y * w + x] & 255) > 127 ? 0 : Math.min(far, d + 1);
            up[y * w + x] = d;
         }

         d = far;
         for (int y = h - 1; y >= 0; y--) {
            d = (m[y * w + x] & 255) > 127 ? 0 : Math.min(far, d + 1);
            up[y * w + x] = Math.min(up[y * w + x], d);
         }
      }

      byte[] out = new byte[m.length];
      dev.ossphone.os.Aside.rows(h, y -> {
         int row = y * w;
         for (int x = 0; x < w; x++) {
            int best = up[row + x] >= far ? Integer.MAX_VALUE : up[row + x] * up[row + x];
            for (int k = 1; k < far && k * k < best; k++) {
               int a = x - k >= 0 ? up[row + x - k] : far;
               int b = x + k < w ? up[row + x + k] : far;
               int v = Math.min(a, b);
               if (v < far) {
                  best = Math.min(best, v * v + k * k);
               }
            }

            int v = best == Integer.MAX_VALUE ? 0 : Blend.clamp((r + 0.5F - (float)Math.sqrt(best)) * 255.0F);
            out[row + x] = (byte)Math.max(m[row + x] & 255, v);
         }
      });
      return out;
   }

   static byte[] soft(byte[] m, int w, int h, int r) {
      byte[] out = m;
      for (int i = 0; i < 2 && r > 0; i++) {
         out = blur(blur(out, w, h, 1, w, r), h, w, w, 1, r);
      }

      return out;
   }

   private static byte[] blur(byte[] m, int n, int lines, int step, int next, int r) {
      byte[] out = new byte[m.length];
      for (int l = 0; l < lines; l++) {
         int base = l * next;
         int sum = 0;
         for (int i = -r; i <= r; i++) {
            sum += m[base + Math.max(0, Math.min(n - 1, i)) * step] & 255;
         }

         for (int i = 0; i < n; i++) {
            out[base + i * step] = (byte)(sum / (2 * r + 1));
            sum += (m[base + Math.min(n - 1, i + r + 1) * step] & 255) - (m[base + Math.max(0, i - r) * step] & 255);
         }
      }

      return out;
   }

   /** @param how 0 instead, 1 as well, 2 without, 3 only both */
   static byte[] join(byte[] has, byte[] more, int how) {
      if (how == 0 || has == null && how != 2) {
         return more;
      }

      byte[] out = new byte[more.length];
      for (int i = 0; i < out.length; i++) {
         int a = has == null ? 255 : has[i] & 255;
         int b = more[i] & 255;
         out[i] = (byte)(how == 1 ? Math.max(a, b) : how == 2 ? Math.min(a, 255 - b) : Math.min(a, b));
      }

      return out;
   }

   static byte[] other(byte[] has, int n) {
      byte[] out = new byte[n];
      for (int i = 0; i < n; i++) {
         out[i] = (byte)(has == null ? 0 : 255 - (has[i] & 255));
      }

      return out;
   }

   static boolean nothing(byte[] m) {
      for (byte b : m) {
         if (b != 0) {
            return false;
         }
      }

      return true;
   }

   /** From one color at the first point to another at the second. @param kind 0 straight, 1 round, 2 to both sides, 3 around */
   static void gradient(Wet to, float x0, float y0, float x1, float y1, int from, int until, boolean clear, int kind) {
      int[] rgb = to.rgb();
      float dx = x1 - x0;
      float dy = y1 - y0;
      float l = Math.max(1.0F, dx * dx + dy * dy);
      float r = (float)Math.sqrt(l);
      double turn = Math.atan2(dy, dx);
      dev.ossphone.os.Aside.rows(to.h, y -> {
         for (int x = 0; x < to.w; x++) {
            float px = x + 0.5F - x0;
            float py = y + 0.5F - y0;
            float t = kind == 1 ? (float)Math.sqrt(px * px + py * py) / r : kind == 3 ? (float)((Math.atan2(py, px) - turn) / (Math.PI * 2.0) % 1.0 + 1.0) % 1.0F : (px * dx + py * dy) / l;
            t = Math.max(0.0F, Math.min(1.0F, kind == 2 ? Math.abs(t) : t));
            int i = y * to.w + x;
            to.a[i] = clear ? 1.0F - t : 1.0F;
            int c = 0;
            for (int s = 16; s >= 0; s -= 8) {
               int a = from >> s & 255;
               c |= (clear ? a : Blend.clamp(a + ((until >> s & 255) - a) * t)) << s;
            }

            rgb[i] = c;
         }
      });
      to.touch(0, 0, to.w, to.h);
   }
}
