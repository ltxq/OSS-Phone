package dev.ossphone.draw;

import dev.ossphone.os.Aside;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Changes a whole layer at once. Each gives new pixels and leaves the old ones alone, so it can be tried out. */
final class Filter {
   enum Group {
      COLOR("Color"), BLUR("Blur"), STYLE("Style"), ART("Art"), WARP("Warp"), MAKE("Make");

      final String title;

      Group(String title) {
         this.title = title;
      }
   }

   record Knob(String name, float least, float most, float first) {
   }

   interface Work {
      /** @param color 0xRRGGBB, the color that is chosen */
      int[] on(int[] px, int w, int h, float[] k, int color);
   }

   /** One color into another, whatever lies around it: such a change can also be a layer, see {@link Adjust}. */
   interface One {
      int of(int rgb);
   }

   interface Tint {
      One of(float[] k, int color);
   }

   final String name;
   final Group group;
   final List<Knob> knobs;
   private final Work work;
   /** How each color changes, or null: it takes more than the color itself. */
   final Tint tone;
   static final List<Filter> ALL = new ArrayList<>();

   private Filter(String name, Group group, Tint tone, Work work, Knob... knobs) {
      this.name = name;
      this.group = group;
      this.tone = tone;
      this.work = work;
      this.knobs = List.of(knobs);
   }

   int[] on(int[] px, int w, int h, float[] k, int color, byte[] chosen) {
      int[] out = this.work.on(px, w, h, k, color);
      if (chosen != null) {
         for (int i = 0; i < out.length; i++) {
            out[i] = Blend.lerp(px[i], out[i], chosen[i] & 255);
         }
      }

      return out;
   }

   /** What is set are four tables for 0 to 255, for all colors and then for each: see {@link Curve}. */
   boolean curves() {
      return this.name.equals("Curves");
   }

   float[] first() {
      if (this.curves()) {
         float[] k = new float[1024];
         for (int i = 0; i < k.length; i++) {
            k[i] = i & 255;
         }

         return k;
      }

      float[] k = new float[this.knobs.size()];
      for (int i = 0; i < k.length; i++) {
         k[i] = this.knobs.get(i).first;
      }

      return k;
   }

   private interface From {
      void at(float x, float y, float[] to);
   }

   private static int rgb(float r, float g, float b) {
      return Blend.clamp(r) << 16 | Blend.clamp(g) << 8 | Blend.clamp(b);
   }

   /** Every color by itself, how clear it is stays. */
   private static int[] each(int[] px, int w, int h, One f) {
      int[] out = new int[px.length];
      Aside.rows(h, y -> {
         int last = 0;
         int made = 0;
         for (int i = y * w; i < y * w + w; i++) {
            int c = px[i];
            if (c >>> 24 != 0) {
               if (c != last) {
                  last = c;
                  made = Blend.pre(c & 0xFF000000 | f.of(Blend.plain(c) & 0xFFFFFF) & 0xFFFFFF);
               }

               out[i] = made;
            }
         }
      });
      return out;
   }

   private static int get(int[] px, int w, int h, int x, int y) {
      return px[Math.max(0, Math.min(h - 1, y)) * w + Math.max(0, Math.min(w - 1, x))];
   }

   private static int soft(int[] px, int w, int h, float x, float y) {
      int ix = (int)Math.floor(x);
      int iy = (int)Math.floor(y);
      int kx = (int)((x - ix) * 255.0F);
      int ky = (int)((y - iy) * 255.0F);
      return Blend.lerp(Blend.lerp(get(px, w, h, ix, iy), get(px, w, h, ix + 1, iy), kx), Blend.lerp(get(px, w, h, ix, iy + 1), get(px, w, h, ix + 1, iy + 1), kx), ky);
   }

   /** Each pixel from another place. */
   private static int[] warp(int[] px, int w, int h, From f) {
      int[] out = new int[px.length];
      Aside.rows(h, y -> {
         float[] at = new float[2];
         for (int x = 0; x < w; x++) {
            f.at(x, y, at);
            out[y * w + x] = soft(px, w, h, at[0], at[1]);
         }
      });
      return out;
   }

   private static int[] box(int[] px, int w, int h, int r, boolean down) {
      int[] out = new int[px.length];
      int n = down ? h : w;
      int step = down ? w : 1;
      int next = down ? 1 : w;
      int all = 2 * r + 1;
      Aside.rows(down ? w : h, l -> {
         int base = l * next;
         int a = 0;
         int rr = 0;
         int g = 0;
         int b = 0;
         for (int i = -r; i <= r; i++) {
            int c = px[base + Math.max(0, Math.min(n - 1, i)) * step];
            a += c >>> 24;
            rr += c >> 16 & 255;
            g += c >> 8 & 255;
            b += c & 255;
         }

         for (int i = 0; i < n; i++) {
            out[base + i * step] = (a + r) / all << 24 | (rr + r) / all << 16 | (g + r) / all << 8 | (b + r) / all;
            int in = px[base + Math.min(n - 1, i + r + 1) * step];
            int go = px[base + Math.max(0, i - r) * step];
            a += (in >>> 24) - (go >>> 24);
            rr += (in >> 16 & 255) - (go >> 16 & 255);
            g += (in >> 8 & 255) - (go >> 8 & 255);
            b += (in & 255) - (go & 255);
         }
      });
      return out;
   }

   /** Three boxes are as good as a bell. */
   static int[] blur(int[] px, int w, int h, float size) {
      int r = Math.round(size * 0.6F);
      if (r < 1) {
         return size <= 0.2F ? px.clone() : box(box(px, w, h, 1, false), w, h, 1, true);
      }

      int[] out = px;
      for (int i = 0; i < 3; i++) {
         out = box(box(out, w, h, r, false), w, h, r, true);
      }

      return out;
   }

   /** How solid each place is, as one color. */
   private static int[] tinted(int[] px, int color) {
      int[] out = new int[px.length];
      for (int i = 0; i < px.length; i++) {
         out[i] = Blend.pre(px[i] & 0xFF000000 | color);
      }

      return out;
   }

   private static int[] over(int[] low, int[] top) {
      int[] out = low.clone();
      Blend.row(out, 0, top, 0, out.length, 255, Blend.Mode.NORMAL, false);
      return out;
   }

   private static int[] moved(int[] px, int w, int h, int dx, int dy) {
      int[] out = new int[px.length];
      for (int y = Math.max(0, dy); y < Math.min(h, h + dy); y++) {
         int x0 = Math.max(0, dx);
         int n = w - Math.abs(dx);
         if (n > 0) {
            System.arraycopy(px, (y - dy) * w + x0 - dx, out, y * w + x0, n);
         }
      }

      return out;
   }

   private static byte[] solid(int[] px) {
      byte[] out = new byte[px.length];
      for (int i = 0; i < px.length; i++) {
         out[i] = (byte)(px[i] >>> 24);
      }

      return out;
   }

   private static int[] stroke(int[] px, int w, int h, int size, int color, boolean inside) {
      byte[] has = solid(px);
      byte[] line = Flood.grow(has, w, h, inside ? -size : size);
      line = Flood.soft(line, w, h, 1);
      int[] out = new int[px.length];
      for (int i = 0; i < px.length; i++) {
         if (inside) {
            int k = Math.min(has[i] & 255, 255 - (line[i] & 255));
            out[i] = Blend.one(px[i], Blend.pre(k << 24 | color), Blend.Mode.NORMAL, true);
         } else {
            out[i] = Blend.one(Blend.pre((line[i] & 255) << 24 | color), px[i], Blend.Mode.NORMAL, false);
         }
      }

      return out;
   }

   private static int grey(int c) {
      return Blend.clamp(Blend.light(c >> 16 & 255, c >> 8 & 255, c & 255));
   }

   /** The smoothest of the four squares around each place: edges stay, the rest becomes dabs of paint. */
   private static int[] paint(int[] px, int w, int h, int r) {
      int[] out = new int[px.length];
      Aside.rows(h, y -> {
         for (int x = 0; x < w; x++) {
            float best = Float.MAX_VALUE;
            int c = 0;
            for (int q = 0; q < 4; q++) {
               int ox = q % 2 == 0 ? -r : 0;
               int oy = q < 2 ? -r : 0;
               long a = 0L;
               long rr = 0L;
               long g = 0L;
               long b = 0L;
               long l2 = 0L;
               long l = 0L;
               int n = 0;
               int step = r > 5 ? 2 : 1;
               for (int j = 0; j <= r; j += step) {
                  for (int i = 0; i <= r; i += step) {
                     int p = get(px, w, h, x + ox + i, y + oy + j);
                     a += p >>> 24;
                     rr += p >> 16 & 255;
                     g += p >> 8 & 255;
                     b += p & 255;
                     int v = (p >> 16 & 255) + (p >> 8 & 255) * 2 + (p & 255) + (p >>> 24);
                     l += v;
                     l2 += (long)v * v;
                     n++;
                  }
               }

               float spread = (float)l2 / n - (float)l / n * ((float)l / n);
               if (spread < best) {
                  best = spread;
                  c = (int)(a / n) << 24 | (int)(rr / n) << 16 | (int)(g / n) << 8 | (int)(b / n);
               }
            }

            out[y * w + x] = c;
         }
      });
      return out;
   }

   private static float noise(float x, float y, long seed) {
      int ix = (int)Math.floor(x);
      int iy = (int)Math.floor(y);
      float fx = x - ix;
      float fy = y - iy;
      fx = fx * fx * (3.0F - 2.0F * fx);
      fy = fy * fy * (3.0F - 2.0F * fy);
      float a = spot(ix, iy, seed) + (spot(ix + 1, iy, seed) - spot(ix, iy, seed)) * fx;
      float b = spot(ix, iy + 1, seed) + (spot(ix + 1, iy + 1, seed) - spot(ix, iy + 1, seed)) * fx;
      return a + (b - a) * fy;
   }

   private static float spot(int x, int y, long seed) {
      long n = x * 374761393L + y * 668265263L + seed * 1442695040888963407L;
      n = (n ^ n >>> 13) * 1274126177L;
      return ((n ^ n >>> 16) & 0xFFFF) / 65535.0F;
   }

   private static float clouds(float x, float y, long seed) {
      float v = 0.0F;
      float much = 0.5F;
      for (int i = 0; i < 6; i++) {
         v += noise(x, y, seed + i) * much;
         x *= 2.0F;
         y *= 2.0F;
         much *= 0.5F;
      }

      return v;
   }

   private static void add(String name, Group g, Work w, Knob... k) {
      ALL.add(new Filter(name, g, null, w, k));
   }

   private static void tint(String name, Tint t, Knob... k) {
      ALL.add(new Filter(name, Group.COLOR, t, (px, w, h, v, c) -> each(px, w, h, t.of(v, c)), k));
   }

   private static Knob k(String name, float least, float most, float first) {
      return new Knob(name, least, most, first);
   }

   static {
      tint("Light and Contrast", (k, c) -> {
         float con = k[1] >= 0.0F ? 1.0F + k[1] * 0.025F : 1.0F + k[1] * 0.01F;
         float up = k[0] * 1.5F;
         return p -> rgb(((p >> 16 & 255) - 128) * con + 128 + up, ((p >> 8 & 255) - 128) * con + 128 + up, ((p & 255) - 128) * con + 128 + up);
      }, k("Brightness", -100, 100, 20), k("Contrast", -100, 100, 15));
      tint("Hue and Saturation", (k, c) -> p -> {
         float[] q = java.awt.Color.RGBtoHSB(p >> 16 & 255, p >> 8 & 255, p & 255, null);
         float s = Math.max(0.0F, Math.min(1.0F, q[1] * (1.0F + k[1] * 0.01F)));
         return java.awt.Color.HSBtoRGB(q[0] + k[0] / 360.0F, s, Math.max(0.0F, Math.min(1.0F, q[2] * (1.0F + k[2] * 0.01F))));
      }, k("Hue", -180, 180, 40), k("Saturation", -100, 100, 0), k("Brightness", -100, 100, 0));
      tint("Color Balance", (k, c) -> p -> rgb((p >> 16 & 255) + k[0], (p >> 8 & 255) + k[1], (p & 255) + k[2]), k("Red", -100, 100, 20), k("Green", -100, 100, 0), k("Blue", -100, 100, -20));
      tint("Levels", (k, c) -> {
         int[] to = new int[256];
         float low = k[0] * 2.55F;
         float high = Math.max(low + 1.0F, k[1] * 2.55F);
         for (int i = 0; i < 256; i++) {
            to[i] = Blend.clamp((float)Math.pow(Math.max(0.0F, Math.min(1.0F, (i - low) / (high - low))), 1.0F / k[2]) * 255.0F);
         }

         return p -> to[p >> 16 & 255] << 16 | to[p >> 8 & 255] << 8 | to[p & 255];
      }, k("Black", 0, 95, 8), k("White", 5, 100, 92), k("Middle", 0.2F, 3.0F, 1.0F));
      tint("Curves", (k, c) -> {
         // First each color by its own line, then all of them by the common one.
         int[] to = new int[768];
         for (int i = 0; i < to.length; i++) {
            float v = k[256 + i];
            int a = Math.min(254, (int)v);
            to[i] = Blend.clamp(k[a] + (k[a + 1] - k[a]) * (v - a));
         }

         return p -> to[p >> 16 & 255] << 16 | to[256 + (p >> 8 & 255)] << 8 | to[512 + (p & 255)];
      });
      tint("Invert", (k, c) -> p -> ~p);
      tint("Black and White", (k, c) -> p -> grey(p) * 0x10101);
      tint("Old Photo", (k, c) -> p -> {
         int g = grey(p);
         return Blend.lerp(0xFF000000 | p, 0xFF000000 | rgb(g * 1.07F + 18.0F, g * 0.92F + 8.0F, g * 0.7F), Math.round(k[0] * 2.55F));
      }, k("Strength", 0, 100, 90));
      tint("Posterize", (k, c) -> {
         float n = Math.round(k[0]) - 1;
         return p -> rgb(Math.round((p >> 16 & 255) / 255.0F * n) * 255.0F / n, Math.round((p >> 8 & 255) / 255.0F * n) * 255.0F / n, Math.round((p & 255) / 255.0F * n) * 255.0F / n);
      }, k("Steps", 2, 16, 5));
      tint("Two Tones", (k, c) -> p -> grey(p) > k[0] * 2.55F ? 0xFFFFFF : c, k("Level", 0, 100, 50));
      tint("Color Over It", (k, c) -> p -> {
         int g = grey(p);
         int to = g < 128 ? Blend.lerp(0xFF000000, 0xFF000000 | c, g * 2) : Blend.lerp(0xFF000000 | c, 0xFFFFFFFF, Math.min(255, (g - 128) * 2));
         return Blend.lerp(0xFF000000 | p, to, Math.round(k[0] * 2.55F));
      }, k("Strength", 0, 100, 100));
      add("Dark to See-through", Group.COLOR, (px, w, h, k, c) -> {
         // White paper goes, the line on it stays.
         int[] out = new int[px.length];
         for (int i = 0; i < px.length; i++) {
            int a = Blend.mul(px[i] >>> 24, Math.min(255, Math.round((255 - grey(Blend.plain(px[i]))) * (0.5F + k[0] * 0.02F))));
            out[i] = Blend.pre(a << 24 | (k[1] > 50.0F ? c : 0));
         }

         return out;
      }, k("Strength", 0, 100, 40), k("In My Color", 0, 100, 0));

      add("Soft Blur", Group.BLUR, (px, w, h, k, c) -> blur(px, w, h, k[0]), k("Size", 0, 80, 10));
      add("Motion Blur", Group.BLUR, (px, w, h, k, c) -> {
         int n = Math.max(1, Math.round(k[0]));
         float dx = (float)Math.cos(Math.toRadians(k[1]));
         float dy = (float)Math.sin(Math.toRadians(k[1]));
         int count = Math.min(33, n + 1);
         return gather(px, w, h, count, (x, y, i, at) -> {
            float t = ((float)i / (count - 1) - 0.5F) * n;
            at[0] = x + dx * t;
            at[1] = y + dy * t;
         });
      }, k("Size", 1, 150, 30), k("Angle", -90, 90, 0));
      add("Zoom Blur", Group.BLUR, (px, w, h, k, c) -> gather(px, w, h, 24, (x, y, i, at) -> {
         float t = 1.0F - k[0] * 0.004F * i / 23.0F;
         at[0] = w * 0.5F + (x - w * 0.5F) * t;
         at[1] = h * 0.5F + (y - h * 0.5F) * t;
      }), k("Strength", 0, 100, 30));
      add("Spin Blur", Group.BLUR, (px, w, h, k, c) -> gather(px, w, h, 24, (x, y, i, at) -> {
         double a = (i / 23.0 - 0.5) * k[0] * 0.01;
         float dx = x - w * 0.5F;
         float dy = y - h * 0.5F;
         at[0] = (float)(w * 0.5F + dx * Math.cos(a) - dy * Math.sin(a));
         at[1] = (float)(h * 0.5F + dx * Math.sin(a) + dy * Math.cos(a));
      }), k("Strength", 0, 100, 30));
      add("Sharper", Group.BLUR, (px, w, h, k, c) -> {
         int[] soft = blur(px, w, h, k[1]);
         int[] out = new int[px.length];
         float m = k[0] * 0.03F;
         for (int i = 0; i < px.length; i++) {
            int a = px[i] >>> 24;
            int o = a << 24;
            for (int s = 16; s >= 0; s -= 8) {
               int v = px[i] >> s & 255;
               o |= Math.min(a, Blend.clamp(v + (v - (soft[i] >> s & 255)) * m)) << s;
            }

            out[i] = o;
         }

         return out;
      }, k("Strength", 0, 100, 40), k("Size", 1, 20, 3));

      add("Outline", Group.STYLE, (px, w, h, k, c) -> stroke(px, w, h, Math.round(k[0]), c, k[1] > 50.0F), k("Size", 1, 40, 6), k("Inside", 0, 100, 0));
      add("Drop Shadow", Group.STYLE, (px, w, h, k, c) -> {
         int d = Math.round(k[0] * 0.707F);
         int[] s = blur(moved(tinted(px, c), w, h, d, d), w, h, k[1]);
         for (int i = 0; i < s.length; i++) {
            s[i] = Blend.scale(s[i], Math.round(k[2] * 2.55F));
         }

         return over(s, px);
      }, k("Distance", 0, 80, 12), k("Softness", 0, 50, 8), k("Strength", 0, 100, 60));
      add("Outer Glow", Group.STYLE, (px, w, h, k, c) -> {
         int[] s = blur(stroke(tinted(px, c), w, h, Math.max(1, Math.round(k[0] * 0.4F)), c, false), w, h, k[0]);
         for (int i = 0; i < s.length; i++) {
            s[i] = over1(s[i], k[1] * 0.02F);
         }

         return over(s, px);
      }, k("Size", 1, 60, 18), k("Strength", 0, 100, 70));
      add("Bloom", Group.STYLE, (px, w, h, k, c) -> {
         int[] bright = each(px, w, h, p -> {
            float v = Math.max(0.0F, (grey(p) - 110) / 145.0F);
            return rgb((p >> 16 & 255) * v, (p >> 8 & 255) * v, (p & 255) * v);
         });
         bright = blur(bright, w, h, k[0]);
         int[] out = px.clone();
         Blend.row(out, 0, bright, 0, out.length, Math.round(k[1] * 2.55F), Blend.Mode.SCREEN, true);
         return out;
      }, k("Size", 2, 60, 20), k("Strength", 0, 100, 80));
      add("Raised", Group.STYLE, (px, w, h, k, c) -> {
         // Lit from the top left, as if it were cut out of something thick.
         int r = Math.max(1, Math.round(k[0]));
         int[] soft = blur(px, w, h, r);
         int[] out = new int[px.length];
         Aside.rows(h, y -> {
            for (int x = 0; x < w; x++) {
               float d = (get(soft, w, h, x + r, y + r) >>> 24) - (get(soft, w, h, x - r, y - r) >>> 24);
               int p = px[y * w + x];
               int a = p >>> 24;
               out[y * w + x] = d >= 0.0F ? Blend.lerp(p, a * 0x1010101, Math.min(255, Math.round(d * k[1] * 0.012F))) : Blend.lerp(p, a << 24, Math.min(255, Math.round(-d * k[1] * 0.01F)));
            }
         });
         return out;
      }, k("Size", 1, 24, 6), k("Strength", 0, 100, 60));
      add("Emboss", Group.STYLE, (px, w, h, k, c) -> {
         int[] out = new int[px.length];
         int r = Math.max(1, Math.round(k[0]));
         for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
               int d = grey(get(px, w, h, x - r, y - r)) - grey(get(px, w, h, x + r, y + r));
               out[y * w + x] = Blend.pre(px[y * w + x] & 0xFF000000 | Blend.clamp(128.0F + d * 1.5F) * 0x10101);
            }
         }

         return out;
      }, k("Size", 1, 10, 2));
      add("Vignette", Group.STYLE, (px, w, h, k, c) -> {
         int[] out = new int[px.length];
         Aside.rows(h, y -> {
            for (int x = 0; x < w; x++) {
               float dx = (x - w * 0.5F) / (w * 0.5F);
               float dy = (y - h * 0.5F) / (h * 0.5F);
               float d = Math.max(0.0F, (float)Math.sqrt(dx * dx + dy * dy) / 1.414F - 0.35F) / 0.65F;
               out[y * w + x] = Blend.lerp(px[y * w + x], px[y * w + x] & 0xFF000000, Math.round(Math.min(1.0F, d * d * k[0] * 0.018F) * 255.0F));
            }
         });
         return out;
      }, k("Strength", 0, 100, 50));
      add("Film Grain", Group.STYLE, (px, w, h, k, c) -> {
         int[] out = new int[px.length];
         Random r = new Random(5L);
         for (int i = 0; i < px.length; i++) {
            float n = (float)r.nextGaussian() * k[0] * 0.7F;
            int a = px[i] >>> 24;
            int p = Blend.plain(px[i]);
            out[i] = a == 0 ? 0 : Blend.pre(a << 24 | rgb((p >> 16 & 255) + n, (p >> 8 & 255) + n, (p & 255) + n));
         }

         return out;
      }, k("Strength", 0, 100, 25));
      add("Split Colors", Group.STYLE, (px, w, h, k, c) -> {
         int d = Math.round(k[0]);
         int[] out = new int[px.length];
         for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
               int l = get(px, w, h, x - d, y);
               int m = px[y * w + x];
               int r = get(px, w, h, x + d, y);
               int a = Math.max(l >>> 24, Math.max(m >>> 24, r >>> 24));
               out[y * w + x] = a << 24 | l & 0xFF0000 | m & 0xFF00 | r & 0xFF;
            }
         }

         return out;
      }, k("Distance", 1, 40, 6));
      add("Glitch", Group.STYLE, (px, w, h, k, c) -> {
         int[] out = new int[px.length];
         Random r = new Random(9L);
         int until = 0;
         int d = 0;
         int q = 0;
         for (int y = 0; y < h; y++) {
            if (y >= until) {
               until = y + 2 + r.nextInt(Math.max(3, h / 18));
               d = r.nextFloat() < 0.45F ? 0 : Math.round((r.nextFloat() - 0.5F) * k[0] * w * 0.004F);
               q = Math.round(r.nextFloat() * k[0] * w * 0.0004F);
            }

            for (int x = 0; x < w; x++) {
               int l = get(px, w, h, x - d - q, y);
               int m = get(px, w, h, x - d, y);
               int n = get(px, w, h, x - d + q, y);
               int a = Math.max(l >>> 24, Math.max(m >>> 24, n >>> 24));
               out[y * w + x] = a << 24 | l & 0xFF0000 | m & 0xFF00 | n & 0xFF;
            }
         }

         return out;
      }, k("Strength", 0, 100, 40));

      add("Line Drawing", Group.ART, (px, w, h, k, c) -> {
         // What is darker than what is around it.
         int[] soft = blur(px, w, h, k[0]);
         int[] out = new int[px.length];
         for (int i = 0; i < px.length; i++) {
            float d = grey(soft[i]) - grey(px[i]);
            out[i] = Blend.pre(Blend.clamp((d * (1.0F + k[1] * 0.12F) - 10.0F) * (px[i] >>> 24) / 255.0F) << 24 | c);
         }

         return out;
      }, k("Size", 1, 20, 4), k("Strength", 0, 100, 60));
      add("Painting", Group.ART, (px, w, h, k, c) -> paint(px, w, h, Math.round(k[0])), k("Size", 2, 12, 5));
      add("Comic", Group.ART, (px, w, h, k, c) -> {
         int[] flat = each(paint(px, w, h, 3), w, h, p -> rgb(Math.round((p >> 16 & 255) / 51.0F) * 51.0F, Math.round((p >> 8 & 255) / 51.0F) * 51.0F, Math.round((p & 255) / 51.0F) * 51.0F));
         int[] soft = blur(px, w, h, 3.0F);
         for (int i = 0; i < px.length; i++) {
            float d = (grey(soft[i]) - grey(px[i])) * k[0] * 0.12F - 14.0F;
            flat[i] = Blend.one(flat[i], Blend.pre(Blend.clamp(d) << 24), Blend.Mode.NORMAL, true);
         }

         return flat;
      }, k("Strength", 0, 100, 60));
      add("Halftone", Group.ART, (px, w, h, k, c) -> {
         float s = k[0];
         int[] out = new int[px.length];
         Aside.rows(h, y -> {
            for (int x = 0; x < w; x++) {
               float u = (x + y) * 0.70711F;
               float v = (x - y) * 0.70711F;
               float cu = (float)Math.floor(u / s) * s + s * 0.5F;
               float cv = (float)Math.floor(v / s) * s + s * 0.5F;
               int p = get(px, w, h, Math.round((cu + cv) * 0.70711F), Math.round((cu - cv) * 0.70711F));
               float dark = 1.0F - grey(Blend.plain(p)) / 255.0F;
               float r = (float)Math.sqrt(dark) * s * 0.72F;
               float a = Math.max(0.0F, Math.min(1.0F, r - (float)Math.hypot(u - cu, v - cv) + 0.5F));
               out[y * w + x] = Blend.pre(Math.round(a * (p >>> 24)) << 24 | (k[1] > 50.0F ? Blend.plain(p) & 0xFFFFFF : c));
            }
         });
         return out;
      }, k("Size", 4, 40, 10), k("Keep Colors", 0, 100, 0));
      add("Pixelate", Group.ART, (px, w, h, k, c) -> {
         int s = Math.max(2, Math.round(k[0]));
         int[] out = new int[px.length];
         for (int y = 0; y < h; y += s) {
            for (int x = 0; x < w; x += s) {
               long a = 0L;
               long r = 0L;
               long g = 0L;
               long b = 0L;
               int n = 0;
               for (int j = y; j < Math.min(h, y + s); j++) {
                  for (int i = x; i < Math.min(w, x + s); i++) {
                     int p = px[j * w + i];
                     a += p >>> 24;
                     r += p >> 16 & 255;
                     g += p >> 8 & 255;
                     b += p & 255;
                     n++;
                  }
               }

               int p = (int)(a / n) << 24 | (int)(r / n) << 16 | (int)(g / n) << 8 | (int)(b / n);
               for (int j = y; j < Math.min(h, y + s); j++) {
                  java.util.Arrays.fill(out, j * w + x, j * w + Math.min(w, x + s), p);
               }
            }
         }

         return out;
      }, k("Size", 2, 80, 16));
      add("Crystals", Group.ART, (px, w, h, k, c) -> {
         float s = k[0];
         int[] out = new int[px.length];
         Aside.rows(h, y -> {
            for (int x = 0; x < w; x++) {
               int gx = (int)Math.floor(x / s);
               int gy = (int)Math.floor(y / s);
               float best = Float.MAX_VALUE;
               float bx = 0.0F;
               float by = 0.0F;
               for (int j = -1; j <= 1; j++) {
                  for (int i = -1; i <= 1; i++) {
                     float qx = (gx + i + spot(gx + i, gy + j, 1L)) * s;
                     float qy = (gy + j + spot(gx + i, gy + j, 2L)) * s;
                     float d = (qx - x) * (qx - x) + (qy - y) * (qy - y);
                     if (d < best) {
                        best = d;
                        bx = qx;
                        by = qy;
                     }
                  }
               }

               out[y * w + x] = get(px, w, h, Math.round(bx), Math.round(by));
            }
         });
         return out;
      }, k("Size", 6, 100, 24));
      add("Brushed", Group.ART, (px, w, h, k, c) -> {
         // Each place takes the color of a short way along a field that turns slowly.
         int n = Math.max(2, Math.round(k[0]));
         return gather(px, w, h, Math.min(20, n), (x, y, i, at) -> {
            double a = noise(x * 0.012F, y * 0.012F, 4L) * Math.PI * 4.0;
            float t = i - Math.min(20, n) * 0.5F;
            at[0] = (float)(x + Math.cos(a) * t);
            at[1] = (float)(y + Math.sin(a) * t);
         });
      }, k("Size", 2, 20, 12));

      add("Wave", Group.WARP, (px, w, h, k, c) -> warp(px, w, h, (x, y, to) -> {
         to[0] = x + (float)Math.sin(y * 6.2832F / k[1]) * k[0];
         to[1] = y + (float)Math.sin(x * 6.2832F / k[1]) * k[0];
      }), k("Strength", 0, 60, 10), k("Size", 20, 400, 120));
      add("Twist", Group.WARP, (px, w, h, k, c) -> warp(px, w, h, (x, y, to) -> {
         float dx = x - w * 0.5F;
         float dy = y - h * 0.5F;
         float d = (float)Math.sqrt(dx * dx + dy * dy) / (Math.min(w, h) * 0.5F);
         double a = d >= 1.0F ? 0.0 : Math.toRadians(k[0]) * (1.0F - d) * (1.0F - d);
         to[0] = (float)(w * 0.5F + dx * Math.cos(a) - dy * Math.sin(a));
         to[1] = (float)(h * 0.5F + dx * Math.sin(a) + dy * Math.cos(a));
      }), k("Angle", -720, 720, 180));
      add("Lens", Group.WARP, (px, w, h, k, c) -> warp(px, w, h, (x, y, to) -> {
         float dx = x - w * 0.5F;
         float dy = y - h * 0.5F;
         float d = (float)Math.sqrt(dx * dx + dy * dy) / (Math.min(w, h) * 0.5F);
         float f = d >= 1.0F || d <= 0.0F ? 1.0F : (float)Math.pow(d, k[0] * 0.01F);
         to[0] = w * 0.5F + dx * f;
         to[1] = h * 0.5F + dy * f;
      }), k("Strength", -70, 100, 60));
      add("Ripples", Group.WARP, (px, w, h, k, c) -> warp(px, w, h, (x, y, to) -> {
         float dx = x - w * 0.5F;
         float dy = y - h * 0.5F;
         float d = Math.max(0.001F, (float)Math.sqrt(dx * dx + dy * dy));
         float m = (float)Math.sin(d * 6.2832F / k[1]) * k[0] / d;
         to[0] = x + dx * m;
         to[1] = y + dy * m;
      }), k("Strength", 0, 40, 8), k("Size", 10, 200, 50));
      add("Frosted Glass", Group.WARP, (px, w, h, k, c) -> warp(px, w, h, (x, y, to) -> {
         to[0] = x + (spot((int)x, (int)y, 3L) - 0.5F) * 2.0F * k[0];
         to[1] = y + (spot((int)x, (int)y, 8L) - 0.5F) * 2.0F * k[0];
      }), k("Strength", 0, 40, 8));
      add("Around the Middle", Group.WARP, (px, w, h, k, c) -> warp(px, w, h, (x, y, to) -> {
         float dx = x - w * 0.5F;
         float dy = y - h * 0.5F;
         to[0] = (float)((Math.atan2(dy, dx) / (Math.PI * 2.0) + 0.5) * (w - 1));
         to[1] = (1.0F - Math.min(1.0F, (float)Math.sqrt(dx * dx + dy * dy) / (Math.min(w, h) * 0.5F))) * (h - 1);
      }));
      add("Mirror Wheel", Group.WARP, (px, w, h, k, c) -> {
         int n = Math.round(k[0]);
         return warp(px, w, h, (x, y, to) -> {
            float dx = x - w * 0.5F;
            float dy = y - h * 0.5F;
            double part = Math.PI * 2.0 / n;
            double a = (Math.atan2(dy, dx) % part + part) % part;
            a = a > part * 0.5 ? part - a : a;
            double d = Math.sqrt(dx * dx + dy * dy);
            to[0] = (float)(w * 0.5F + Math.cos(a) * d);
            to[1] = (float)(h * 0.5F + Math.sin(a) * d);
         });
      }, k("Parts", 3, 16, 8));

      add("Clouds", Group.MAKE, (px, w, h, k, c) -> make(w, h, (x, y) -> {
         float v = clouds(x / k[0], y / k[0], Math.round(k[1]));
         return Blend.pre(Blend.clamp((v - 0.35F) * 900.0F) << 24 | c);
      }), k("Size", 30, 600, 220), k("Another", 1, 50, 1));
      add("Marble", Group.MAKE, (px, w, h, k, c) -> make(w, h, (x, y) -> {
         float v = (float)Math.abs(Math.sin((x + y * 0.6F) / k[0] * 3.0F + clouds(x / k[0], y / k[0], Math.round(k[1])) * 11.0F));
         return Blend.lerp(0xFF000000 | c, 0xFFF6F4F0, Blend.clamp((float)Math.pow(v, 0.45) * 255.0F));
      }), k("Size", 40, 600, 220), k("Another", 1, 50, 1));
      add("Wood", Group.MAKE, (px, w, h, k, c) -> make(w, h, (x, y) -> {
         float v = noise(x / k[0] * 2.5F, y / k[0] * 0.22F, Math.round(k[1])) * 9.0F;
         float f = v - (float)Math.floor(v);
         float fine = noise(x * 0.35F, y * 0.02F, 6L) * 0.25F;
         return 0xFF000000 | Stamps.light(c, -0.45F * f - fine + 0.1F);
      }), k("Size", 40, 600, 200), k("Another", 1, 50, 1));
      add("Starry Sky", Group.MAKE, (px, w, h, k, c) -> make(w, h, (x, y) -> {
         float n = clouds(x / 260.0F, y / 260.0F, Math.round(k[1]));
         int sky = Blend.lerp(0xFF070916, 0xFF000000 | c, Blend.clamp((n - 0.5F) * 560.0F));
         float s = spot(x, y, Math.round(k[1]) + 3L);
         return s > 1.0F - k[0] * 0.00006F ? 0xFFFFFFFF : s > 1.0F - k[0] * 0.0002F ? Blend.lerp(sky, 0xFFFFFFFF, 110) : sky;
      }), k("Stars", 0, 100, 40), k("Another", 1, 50, 1));
      add("Minecraft Ground", Group.MAKE, (px, w, h, k, c) -> {
         float s = Math.max(1.0F, k[0]);
         return make(w, h, (x, y) -> {
            int bx = (int)(x / s);
            int by = (int)(y / s);
            float edge = 3.0F + spot(bx, 0, Math.round(k[1])) * 3.0F;
            int base = by < edge ? 0x6AA84F : by < 48 ? 0x8A6242 : 0x7D7D7D;
            return 0xFF000000 | Stamps.light(base, (spot(bx, by, Math.round(k[1])) - 0.5F) * 0.34F);
         });
      }, k("Size", 1, 60, 16), k("Another", 1, 50, 1));
   }

   private interface Spot {
      int at(int x, int y);
   }

   private static int[] make(int w, int h, Spot f) {
      int[] out = new int[w * h];
      Aside.rows(h, y -> {
         for (int x = 0; x < w; x++) {
            out[y * w + x] = f.at(x, y);
         }
      });
      return out;
   }

   private static int over1(int c, float k) {
      int a = Blend.clamp((c >>> 24) * k);
      int had = c >>> 24;
      return had == 0 ? 0 : a << 24 | Math.min(a, (c >> 16 & 255) * a / had) << 16 | Math.min(a, (c >> 8 & 255) * a / had) << 8 | Math.min(a, (c & 255) * a / had);
   }

   private interface Along {
      void at(int x, int y, int i, float[] to);
   }

   /** The middle of several places for each pixel. */
   private static int[] gather(int[] px, int w, int h, int n, Along f) {
      int[] out = new int[px.length];
      Aside.rows(h, y -> {
         float[] at = new float[2];
         for (int x = 0; x < w; x++) {
            int a = 0;
            int r = 0;
            int g = 0;
            int b = 0;
            for (int i = 0; i < n; i++) {
               f.at(x, y, i, at);
               int p = get(px, w, h, Math.round(at[0]), Math.round(at[1]));
               a += p >>> 24;
               r += p >> 16 & 255;
               g += p >> 8 & 255;
               b += p & 255;
            }

            out[y * w + x] = a / n << 24 | r / n << 16 | g / n << 8 | b / n;
         }
      });
      return out;
   }
}
