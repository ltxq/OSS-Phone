package dev.ossphone.camera;

import dev.ossphone.os.Device;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;

/** Everything done to a picture after it is taken: filters, light, HDR, the blurred background, the flash, the stamp. */
public final class Looks {
   public static final String[] FILTERS = {"Original", "Vivid", "Warm", "Cool", "Golden", "Retro", "Dream", "Mono", "Noir"};

   /** Changes of the light, each -1 to 1. */
   public record Light(float brightness, float contrast, float saturation, float warmth) {
      public static final Light NONE = new Light(0.0F, 0.0F, 0.0F, 0.0F);
   }

   private Looks() {
   }

   // ------------------------------------------------------------ helpers

   public static BufferedImage rgb(BufferedImage img) {
      if (img.getType() == BufferedImage.TYPE_INT_RGB && img.getRaster().getParent() == null) {
         return img;
      }

      BufferedImage out = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_RGB);
      Graphics2D g = out.createGraphics();
      g.drawImage(img, 0, 0, null);
      g.dispose();
      return out;
   }

   private static int[] pixels(BufferedImage img) {
      return ((DataBufferInt)img.getRaster().getDataBuffer()).getData();
   }

   private static BufferedImage like(BufferedImage img) {
      return new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_RGB);
   }

   private static int byteOf(float v) {
      return v <= 0.0F ? 0 : v >= 255.0F ? 255 : (int)(v + 0.5F);
   }

   public static BufferedImage scaled(BufferedImage img, int w, int h) {
      BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = out.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      g.drawImage(img, 0, 0, w, h, null);
      g.dispose();
      return out;
   }

   /** The middle of a picture: that shape (width / height), and only a part of it when zoomed. */
   public static int[] middle(int w, int h, float aspect, float zoom) {
      float sw = w / zoom;
      float sh = h / zoom;
      if (sw / sh > aspect) {
         sw = sh * aspect;
      } else {
         sh = sw / aspect;
      }

      int cw = Math.max(1, Math.round(sw));
      int ch = Math.max(1, Math.round(sh));
      return new int[]{(w - cw) / 2, (h - ch) / 2, cw, ch};
   }

   public static BufferedImage cut(BufferedImage img, int[] part) {
      return cut(img, part, part[2], part[3]);
   }

   public static BufferedImage cut(BufferedImage img, int[] part, int w, int h) {
      BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
      if (img.getType() == BufferedImage.TYPE_INT_RGB && part[0] >= 0 && part[1] >= 0 && part[0] + part[2] <= img.getWidth() && part[1] + part[3] <= img.getHeight()) {
         Scaler.scale(img, part[0], part[1], part[2], part[3], out, false);
         return out;
      }

      Graphics2D g = out.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      g.drawImage(img, 0, 0, w, h, part[0], part[1], part[0] + part[2], part[1] + part[3], null);
      g.dispose();
      return out;
   }

   /** How bright a picture is on the whole, 0 to 255. */
   public static float brightness(BufferedImage img) {
      long sum = 0L;
      int n = 0;
      for (int y = 0; y < img.getHeight(); y += 8) {
         for (int x = 0; x < img.getWidth(); x += 8) {
            int c = img.getRGB(x, y);
            sum += (c >> 16 & 255) * 3 + (c >> 8 & 255) * 6 + (c & 255);
            n++;
         }
      }

      return n == 0 ? 0.0F : sum / 10.0F / n;
   }

   // ------------------------------------------------------------ colour

   /** r, g, b = factor and offset each; saturation; contrast; the darkest and the brightest. */
   private static float[] recipe(int filter) {
      return switch (filter) {
         case 1 -> new float[]{1.03F, 1.03F, 1.03F, 1.45F, 1.12F, 0.0F, 255.0F};
         case 2 -> new float[]{1.10F, 1.01F, 0.86F, 1.10F, 1.02F, 0.0F, 255.0F};
         case 3 -> new float[]{0.90F, 1.00F, 1.13F, 1.00F, 1.04F, 0.0F, 255.0F};
         case 4 -> new float[]{1.18F, 1.02F, 0.72F, 1.12F, 1.06F, 6.0F, 252.0F};
         case 5 -> new float[]{1.08F, 0.98F, 0.82F, 0.62F, 0.90F, 24.0F, 236.0F};
         case 6 -> new float[]{1.07F, 0.98F, 1.09F, 0.85F, 0.88F, 26.0F, 255.0F};
         case 7 -> new float[]{1.0F, 1.0F, 1.0F, 0.0F, 1.02F, 0.0F, 255.0F};
         case 8 -> new float[]{0.97F, 0.97F, 0.97F, 0.0F, 1.55F, 0.0F, 255.0F};
         default -> null;
      };
   }

   public static BufferedImage filter(BufferedImage img, int filter, Light light) {
      float[] f = recipe(filter);
      if (f == null && light.equals(Light.NONE)) {
         return img;
      }

      if (f == null) {
         f = new float[]{1.0F, 1.0F, 1.0F, 1.0F, 1.0F, 0.0F, 255.0F};
      }

      float gamma = (float)Math.pow(2.0, -light.brightness * 1.1);
      float warm = light.warmth * 0.22F;
      float contrast = f[4] * (light.contrast >= 0.0F ? 1.0F + light.contrast * 0.8F : 1.0F + light.contrast * 0.6F);
      float saturation = f[3] * (light.saturation >= 0.0F ? 1.0F + light.saturation : 1.0F + light.saturation);
      float[][] table = new float[3][256];
      float[] factor = {f[0] * (1.0F + warm), f[1], f[2] * (1.0F - warm)};
      for (int c = 0; c < 3; c++) {
         for (int i = 0; i < 256; i++) {
            float v = (float)Math.pow(i / 255.0F, gamma) * 255.0F * factor[c];
            v = (v - 127.5F) * contrast + 127.5F;
            table[c][i] = f[5] + Math.max(0.0F, Math.min(255.0F, v)) / 255.0F * (f[6] - f[5]);
         }
      }

      BufferedImage src = rgb(img);
      BufferedImage out = like(src);
      int[] in = pixels(src);
      int[] px = pixels(out);
      for (int i = 0; i < in.length; i++) {
         int p = in[i];
         float r = table[0][p >> 16 & 255];
         float g = table[1][p >> 8 & 255];
         float b = table[2][p & 255];
         float l = r * 0.299F + g * 0.587F + b * 0.114F;
         px[i] = byteOf(l + (r - l) * saturation) << 16 | byteOf(l + (g - l) * saturation) << 8 | byteOf(l + (b - l) * saturation);
      }

      return out;
   }

   /** Dark places lighter and bright ones darker, each by what is around it. */
   public static BufferedImage hdr(BufferedImage img) {
      BufferedImage src = rgb(img);
      int w = src.getWidth();
      int h = src.getHeight();
      int sw = Math.max(2, w / 8);
      int sh = Math.max(2, h / 8);
      float[] around = new float[sw * sh];
      int[] few = pixels(scaled(src, sw, sh));
      for (int i = 0; i < around.length; i++) {
         around[i] = ((few[i] >> 16 & 255) * 0.299F + (few[i] >> 8 & 255) * 0.587F + (few[i] & 255) * 0.114F) / 255.0F;
      }

      blur(around, sw, sh, Math.max(1, sw / 24));
      BufferedImage out = like(src);
      int[] in = pixels(src);
      int[] px = pixels(out);
      for (int y = 0; y < h; y++) {
         for (int x = 0; x < w; x++) {
            float gain = (float)Math.pow(0.52F / (sample(around, sw, sh, (x + 0.5F) * sw / w, (y + 0.5F) * sh / h) + 0.06F), 0.42);
            gain = Math.max(0.78F, Math.min(1.9F, gain));
            int p = in[y * w + x];
            float r = shoulder((p >> 16 & 255) * gain);
            float g = shoulder((p >> 8 & 255) * gain);
            float b = shoulder((p & 255) * gain);
            float l = r * 0.299F + g * 0.587F + b * 0.114F;
            px[y * w + x] = byteOf(l + (r - l) * 1.12F) << 16 | byteOf(l + (g - l) * 1.12F) << 8 | byteOf(l + (b - l) * 1.12F);
         }
      }

      return out;
   }

   private static float shoulder(float v) {
      return v <= 200.0F ? v : 200.0F + 55.0F * (1.0F - (float)Math.exp((200.0F - v) / 55.0F));
   }

   // ------------------------------------------------------------ depth

   private static float sample(float[] a, int w, int h, float x, float y) {
      x = Math.max(0.0F, Math.min(w - 1.001F, x - 0.5F));
      y = Math.max(0.0F, Math.min(h - 1.001F, y - 0.5F));
      int ix = (int)x;
      int iy = (int)y;
      float fx = x - ix;
      float fy = y - iy;
      int i = iy * w + ix;
      return (a[i] * (1.0F - fx) + a[i + 1] * fx) * (1.0F - fy) + (a[i + w] * (1.0F - fx) + a[i + w + 1] * fx) * fy;
   }

   private static void blur(float[] a, int w, int h, int r) {
      float[] line = new float[Math.max(w, h)];
      for (int pass = 0; pass < 3; pass++) {
         for (int y = 0; y < h; y++) {
            box(a, y * w, 1, w, r, line);
         }

         for (int x = 0; x < w; x++) {
            box(a, x, w, h, r, line);
         }
      }
   }

   private static void box(float[] a, int at, int step, int n, int r, float[] line) {
      for (int i = 0; i < n; i++) {
         line[i] = a[at + i * step];
      }

      float sum = line[0] * (r + 1);
      for (int i = 1; i <= r; i++) {
         sum += line[Math.min(n - 1, i)];
      }

      float k = 1.0F / (2 * r + 1);
      for (int i = 0; i < n; i++) {
         a[at + i * step] = sum * k;
         sum += line[Math.min(n - 1, i + r + 1)] - line[Math.max(0, i - r)];
      }
   }

   /** The part of the depth picture that a cut out piece of the frame shows, as large as that. {@code part}: 0 to 1. */
   private static float[] nearOf(Lens.Depth d, float[] part, int w, int h) {
      float[] out = new float[w * h];
      for (int y = 0; y < h; y++) {
         int sy = Math.max(0, Math.min(d.h() - 1, (int)((part[1] + (y + 0.5F) / h * part[3]) * d.h())));
         for (int x = 0; x < w; x++) {
            int sx = Math.max(0, Math.min(d.w() - 1, (int)((part[0] + (x + 0.5F) / w * part[2]) * d.w())));
            out[y * w + x] = d.near()[sy * d.w() + sx];
         }
      }

      return out;
   }

   /** The place of a cut out piece in the whole frame, 0 to 1. */
   public static float[] share(int[] part, int w, int h) {
      return new float[]{(float)part[0] / w, (float)part[1] / h, (float)part[2] / w, (float)part[3] / h};
   }

   /** Blurs what is behind the subject (the nearest thing in the middle). Without a depth picture: all around the middle. */
   public static BufferedImage portrait(BufferedImage img, Lens.Depth depth, float[] part) {
      BufferedImage src = rgb(img);
      int w = src.getWidth();
      int h = src.getHeight();
      // The blur is worked out in a smaller picture: nobody sees the difference.
      int bw = Math.min(w, 360);
      int bh = Math.max(2, Math.round((float)h * bw / w));
      float[] far = new float[bw * bh];
      if (depth != null) {
         float[] near = nearOf(depth, part, bw, bh);
         float focus = focus(near, bw, bh);
         for (int i = 0; i < far.length; i++) {
            // 0 at the subject, 1 from twice as far on.
            float behind = 1.0F - near[i] / focus;
            float t = Math.max(0.0F, Math.min(1.0F, (behind - 0.22F) / 0.26F));
            far[i] = t * t * (3.0F - 2.0F * t);
         }
      } else {
         for (int y = 0; y < bh; y++) {
            for (int x = 0; x < bw; x++) {
               float dx = (x + 0.5F) / bw - 0.5F;
               float dy = (y + 0.5F) / bh - 0.56F;
               float t = Math.max(0.0F, Math.min(1.0F, ((float)Math.sqrt(dx * dx / 0.12F + dy * dy / 0.2F) - 0.75F) / 0.5F));
               far[y * bw + x] = t * t * (3.0F - 2.0F * t);
            }
         }
      }

      int[] few = pixels(scaled(src, bw, bh));
      float[][] c = new float[3][bw * bh];
      float[] weight = new float[bw * bh];
      for (int i = 0; i < few.length; i++) {
         // The subject itself does not spread into its background.
         float a = Math.max(0.004F, far[i]);
         weight[i] = a;
         for (int k = 0; k < 3; k++) {
            float v = (few[i] >> 16 - 8 * k & 255) / 255.0F;
            // Bright spots stay bright, as in a lens.
            c[k][i] = v * v * a;
         }
      }

      int r = Math.max(1, bw / 60);
      blur(weight, bw, bh, r);
      for (int k = 0; k < 3; k++) {
         blur(c[k], bw, bh, r);
         for (int i = 0; i < weight.length; i++) {
            c[k][i] = (float)Math.sqrt(Math.max(0.0F, c[k][i] / weight[i])) * 255.0F;
         }
      }

      // A little over the edge of the subject, or a rim of sharp background stays around it.
      far = grown(far, bw, bh);
      blur(far, bw, bh, 1);
      BufferedImage out = like(src);
      int[] in = pixels(src);
      int[] px = pixels(out);
      for (int y = 0; y < h; y++) {
         float sy = (y + 0.5F) * bh / h;
         for (int x = 0; x < w; x++) {
            float sx = (x + 0.5F) * bw / w;
            int p = in[y * w + x];
            float a = Math.max(0.0F, Math.min(1.0F, sample(far, bw, bh, sx, sy)));
            if (a <= 0.004F) {
               px[y * w + x] = p & 0xFFFFFF;
               continue;
            }

            int rr = byteOf((p >> 16 & 255) * (1.0F - a) + sample(c[0], bw, bh, sx, sy) * a);
            int gg = byteOf((p >> 8 & 255) * (1.0F - a) + sample(c[1], bw, bh, sx, sy) * a);
            int bb = byteOf((p & 255) * (1.0F - a) + sample(c[2], bw, bh, sx, sy) * a);
            px[y * w + x] = rr << 16 | gg << 8 | bb;
         }
      }

      return out;
   }

   /** How near the subject is: most of what is around the middle is no nearer than this. */
   private static float focus(float[] near, int w, int h) {
      float[] some = new float[21 * 21];
      int n = 0;
      for (int j = -10; j <= 10; j++) {
         for (int i = -10; i <= 10; i++) {
            some[n++] = near[Math.min(h - 1, h / 2 + j * h / 90) * w + Math.min(w - 1, w / 2 + i * w / 90)];
         }
      }

      java.util.Arrays.sort(some);
      return Math.max(0.004F, some[n * 3 / 4]);
   }

   private static float[] grown(float[] a, int w, int h) {
      float[] out = new float[a.length];
      for (int y = 0; y < h; y++) {
         for (int x = 0; x < w; x++) {
            float most = 0.0F;
            for (int v = Math.max(0, y - 1); v <= Math.min(h - 1, y + 1); v++) {
               for (int u = Math.max(0, x - 1); u <= Math.min(w - 1, x + 1); u++) {
                  most = Math.max(most, a[v * w + u]);
               }
            }

            out[y * w + x] = most;
         }
      }

      return out;
   }

   /** How much brighter the lit picture gets: what is near should be as bright as by day. */
   private static float more(int[] px, float[] near, float[] tint) {
      int[] many = new int[256];
      int n = 0;
      for (int i = 0; i < px.length; i += 3) {
         if (near == null || near[i] * 7.0F > 0.45F) {
            n++;
            float v = Math.max((px[i] >> 16 & 255) / tint[0], Math.max((px[i] >> 8 & 255) / tint[1], (px[i] & 255) / tint[2]));
            many[Math.min(255, (int)v)]++;
         }
      }

      int left = n / 12;
      int v = 255;
      while (v > 1 && (left -= many[v]) > 0) {
         v--;
      }

      return n < 50 ? 1.0F : Math.max(1.0F, Math.min(1.8F, 190.0F / v));
   }

   /**
    * The picture lit by a lamp at the camera: {@code lit} is the same view with full light, and light fades with the way.
    * {@code tint} is the color of that light (blue at night), which a flash does not have.
    */
   public static BufferedImage flash(BufferedImage dark, BufferedImage lit, Lens.Depth depth, float[] part, float[] tint) {
      BufferedImage a = rgb(dark);
      BufferedImage b = rgb(lit);
      int w = a.getWidth();
      int h = a.getHeight();
      if (b.getWidth() != w || b.getHeight() != h) {
         b = scaled(b, w, h);
      }

      float[] near = depth == null ? null : nearOf(depth, part, w, h);
      BufferedImage out = like(a);
      int[] pa = pixels(a);
      int[] pb = pixels(b);
      int[] px = pixels(out);
      float all = more(pb, near, tint);
      float[] by = {all / tint[0], all / tint[1], all / tint[2]};
      for (int y = 0; y < h; y++) {
         for (int x = 0; x < w; x++) {
            int i = y * w + x;
            float dx = (x + 0.5F) / w - 0.5F;
            float dy = (y + 0.5F) / h - 0.5F;
            float beam = 1.0F - (dx * dx + dy * dy) * 0.9F;
            float reach = near == null ? 0.7F : Math.min(1.0F, (float)Math.pow(near[i] * 7.0F, 1.6));
            float k = reach * beam;
            // Very near things are overlit a little.
            float over = near == null ? 1.0F : 1.0F + 0.25F * Math.min(1.0F, near[i] * 1.6F);
            int r = byteOf(Math.max(pa[i] >> 16 & 255, (pa[i] >> 16 & 255) * (1.0F - k) + (pb[i] >> 16 & 255) * by[0] * k * over));
            int g = byteOf(Math.max(pa[i] >> 8 & 255, (pa[i] >> 8 & 255) * (1.0F - k) + (pb[i] >> 8 & 255) * by[1] * k * over));
            int c = byteOf(Math.max(pa[i] & 255, (pa[i] & 255) * (1.0F - k) + (pb[i] & 255) * by[2] * k * over * 0.97F));
            px[i] = r << 16 | g << 8 | c;
         }
      }

      return out;
   }

   // ------------------------------------------------------------ stamp

   /** Writes where and when in the world a picture was taken into its lower corner. */
   public static void stamp(BufferedImage img, Device.World at) {
      Graphics2D g = img.createGraphics();
      Ui.quality(g);
      stamp(g, img.getHeight(), Math.min(img.getWidth(), img.getHeight()) / 512.0F, at);
      g.dispose();
   }

   /** @param s 1 for a picture 512 wide */
   public static void stamp(Graphics2D g, float height, float s, Device.World at) {
      Font big = PhoneOS.FONTS.semibold(20.0F * s);
      Font small = PhoneOS.FONTS.regular(16.0F * s);
      float x = 18.0F * s;
      float y = height - 18.0F * s;
      line(g, small, "Day " + (at.day() + 1L) + "  " + at.clock() + "  " + at.condition(), x, y, s);
      line(g, small, at.x() + ", " + at.y() + ", " + at.z(), x, y - 22.0F * s, s);
      line(g, big, at.biome() + (at.dimension().equals("Overworld") ? "" : ", " + at.dimension()), x, y - 46.0F * s, s);
   }

   private static void line(Graphics2D g, Font f, String text, float x, float y, float s) {
      Ui.text(g, f, new Color(0, 0, 0, 150), text, x + 1.4F * s, y + 1.4F * s);
      Ui.text(g, f, Color.WHITE, text, x, y);
   }
}
