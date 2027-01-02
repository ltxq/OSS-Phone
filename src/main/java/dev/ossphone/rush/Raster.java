package dev.ossphone.rush;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.Arrays;

/**
 * A small 3D painter in plain Java: flat four-cornered faces with a picture on them, a depth buffer and fog. x is right, y
 * up, z ahead. Faces are only noted down; {@link #image()} paints them, in strips that several threads share.
 */
final class Raster {
   private static final float NEAR = 0.15F;
   final int w;
   final int h;
   private final BufferedImage image;
   private final int[] px;
   private final float[] depth;
   private float camX;
   private float camY;
   private float camZ;
   private float sinYaw;
   private float cosYaw;
   private float sinPitch;
   private float cosPitch;
   private float focal;
   private int fog;
   private float fogFrom;
   private float fogTo;
   /** How much of what is behind still shows, 0 to 8: for coloured glass and for things that fade away. */
   int sheer;
   // A face being drawn: x, y, z in the camera's view, u, v; clipped, then on the image.
   private final float[] in = new float[20];
   private final float[] poly = new float[40];
   private final float[] sx = new float[8];
   private final float[] sy = new float[8];

   Raster(int w, int h) {
      this.w = w;
      this.h = h;
      this.image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
      this.px = ((DataBufferInt)this.image.getRaster().getDataBuffer()).getData();
      this.depth = new float[w * h];
   }

   /** A face that waits to be painted: its corners on the image, what changes over it, and how things were when it came. */
   private static final class Face {
      private final float[] sx = new float[8];
      private final float[] sy = new float[8];
      private int n;
      private int from;
      private int to;
      private Tex tex;
      private int shade;
      private boolean smaller;
      private int sheer;
      private Land land;
      private float focal;
      private int fog;
      private float fogFrom;
      private float fogTo;
      private float q;
      private float u;
      private float v;
      private float qx;
      private float ux;
      private float vx;
      private float qy;
      private float uy;
      private float vy;
   }

   private static final int STRIPS = 24;
   /** The game needs its threads too: at most four, and only half of what the computer has. */
   private static final java.util.concurrent.ExecutorService HANDS = java.util.concurrent.Executors.newFixedThreadPool(
      Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() / 2)), job -> {
         Thread t = new Thread(job, "phone painter");
         t.setDaemon(true);
         t.setPriority(Thread.NORM_PRIORITY - 1);
         return t;
      });
   private final java.util.ArrayList<Face> faces = new java.util.ArrayList<>();
   private int waiting;

   /** The picture, with everything on it. */
   BufferedImage image() {
      this.paint();
      return this.image;
   }

   private void paint() {
      int many = this.waiting;
      if (many == 0) {
         return;
      }

      this.waiting = 0;
      together(STRIPS, s -> {
         int top = this.h * s / STRIPS;
         int low = this.h * (s + 1) / STRIPS - 1;
         for (int i = 0; i < many; i++) {
            Face f = this.faces.get(i);
            if (f.from <= low && f.to >= top) {
               this.rows(f, Math.max(top, f.from), Math.min(low, f.to));
            }
         }
      });
   }

   /** Does the parts 0 to n - 1 on a few threads, and comes back when all are done. */
   static void together(int n, java.util.function.IntConsumer part) {
      var next = new java.util.concurrent.atomic.AtomicInteger();
      Runnable work = () -> {
         for (int s = next.getAndIncrement(); s < n; s = next.getAndIncrement()) {
            part.accept(s);
         }
      };
      int as = Math.min(Thread.NORM_PRIORITY, Thread.currentThread().getPriority());
      var hands = new java.util.ArrayList<java.util.concurrent.Future<?>>();
      for (int i = 0; i < 3; i++) {
         hands.add(HANDS.submit(() -> {
            // The picture waits for them, so they may not come after everything else.
            Thread.currentThread().setPriority(as);
            work.run();
         }));
      }

      work.run();
      boolean stopped = false;
      for (var hand : hands) {
         while (true) {
            try {
               hand.get();
               break;
            } catch (InterruptedException e) {
               stopped = true;
            } catch (java.util.concurrent.ExecutionException e) {
               throw new IllegalStateException(e.getCause());
            }
         }
      }

      if (stopped) {
         Thread.currentThread().interrupt();
      }
   }

   /** Looks from a point; pitch is downwards, both in radians. */
   void camera(float x, float y, float z, float yaw, float pitch, float focal) {
      this.camX = x;
      this.camY = y;
      this.camZ = z;
      this.sinYaw = (float)Math.sin(yaw);
      this.cosYaw = (float)Math.cos(yaw);
      this.sinPitch = (float)Math.sin(pitch);
      this.cosPitch = (float)Math.cos(pitch);
      this.focal = focal;
   }

   /** Paints the sky down to the horizon and forgets the last picture. */
   void begin(int top, int horizon, float fogFrom, float fogTo) {
      this.waiting = 0;
      this.fog = horizon;
      this.fogFrom = fogFrom;
      this.fogTo = fogTo;
      Arrays.fill(this.depth, 0.0F);
      float line = this.h * 0.5F - this.focal * this.sinPitch / this.cosPitch;
      for (int y = 0; y < this.h; y++) {
         float t = Math.max(0.0F, Math.min(1.0F, line <= 1.0F ? 1.0F : y / line));
         Arrays.fill(this.px, y * this.w, (y + 1) * this.w, mix(top, horizon, (int)(t * t * 256.0F)));
      }
   }

   /** What is drawn from now on fades into this colour. */
   void fog(int color, float from, float to) {
      this.fog = color;
      this.fogFrom = from;
      this.fogTo = to;
   }

   /** Specks in the sky that turn with the camera. */
   void stars(int count, float turn) {
      java.util.Random random = new java.util.Random(5L);
      for (int i = 0; i < count; i++) {
         int x = Math.floorMod(random.nextInt(this.w * 4) + (int)(turn * this.w), this.w * 4);
         int y = random.nextInt(this.h * 6 / 10);
         int c = 60 + random.nextInt(140);
         if (x < this.w) {
            this.px[y * this.w + x] = c * 9 / 10 << 16 | c * 7 / 10 << 8 | c;
         }
      }
   }

   /** A flat picture that always faces the camera; u, v, part: which piece of it. */
   void sprite(Tex t, float shade, float x, float y, float z, float size, float u, float v, float part) {
      if ((x - this.camX) * this.sinYaw + (z - this.camZ) * this.cosYaw < 2.6F) {
         // Right before the camera it would cover half the picture.
         return;
      }

      float rx = this.cosYaw * size;
      float rz = -this.sinYaw * size;
      float ux = this.sinYaw * this.sinPitch * size;
      float uy = this.cosPitch * size;
      float uz = this.cosYaw * this.sinPitch * size;
      float[] c = this.card;
      for (int i = 0; i < 4; i++) {
         float a = i == 0 || i == 3 ? -1.0F : 1.0F;
         float b = i < 2 ? 1.0F : -1.0F;
         c[i * 5] = x + rx * a + ux * b;
         c[i * 5 + 1] = y + uy * b;
         c[i * 5 + 2] = z + rz * a + uz * b;
         c[i * 5 + 3] = u + (a > 0.0F ? part : 0.0F);
         c[i * 5 + 4] = v + (b < 0.0F ? part : 0.0F);
      }

      this.face(t, shade, true, false, c);
   }

   private final float[] card = new float[20];
   private byte[] corners;

   /** Darkness that closes in from the edges, 0 to 1. */
   void darken(float how) {
      if (how <= 0.01F) {
         return;
      }

      this.paint();
      if (this.corners == null) {
         this.corners = new byte[this.w * this.h];
         for (int y = 0; y < this.h; y++) {
            for (int x = 0; x < this.w; x++) {
               double dx = (x - this.w * 0.5) / (this.w * 0.62);
               double dy = (y - this.h * 0.5) / (this.h * 0.6);
               double d = Math.max(0.0, Math.min(1.0, (Math.sqrt(dx * dx + dy * dy) - 0.35) / 0.85));
               this.corners[y * this.w + x] = (byte)(int)(d * d * (3.0 - 2.0 * d) * 127.0);
            }
         }
      }

      int k = (int)(how * 256.0F);
      for (int i = 0; i < this.px.length; i++) {
         int left = 256 - (this.corners[i] * k >> 7);
         int c = this.px[i];
         this.px[i] = (c >> 16 & 255) * left >> 8 << 16 | (c >> 8 & 255) * left >> 8 << 8 | Math.min(255, ((c & 255) * left >> 8) + (256 - left >> 5));
      }
   }

   private static int mix(int a, int b, int t) {
      int r = (a >> 16 & 255) + (((b >> 16 & 255) - (a >> 16 & 255)) * t >> 8);
      int g = (a >> 8 & 255) + (((b >> 8 & 255) - (a >> 8 & 255)) * t >> 8);
      return r << 16 | g << 8 | (a & 255) + (((b & 255) - (a & 255)) * t >> 8);
   }

   /**
    * One flat face. {@code v} holds x, y, z, u, v of its corners, clockwise from the top left as seen from the side that
    * shows; u and v count whole pictures. A null picture darkens what is behind (a shadow).
    */
   void face(Tex tex, float shade, boolean bothSides, boolean smaller, float[] v) {
      for (int i = 0; i < 4; i++) {
         float dx = v[i * 5] - this.camX;
         float dy = v[i * 5 + 1] - this.camY;
         float dz = v[i * 5 + 2] - this.camZ;
         float ahead = dx * this.sinYaw + dz * this.cosYaw;
         this.in[i * 5] = dx * this.cosYaw - dz * this.sinYaw;
         this.in[i * 5 + 1] = dy * this.cosPitch + ahead * this.sinPitch;
         this.in[i * 5 + 2] = ahead * this.cosPitch - dy * this.sinPitch;
         this.in[i * 5 + 3] = tex == null ? v[i * 5 + 3] : v[i * 5 + 3] * tex.w;
         this.in[i * 5 + 4] = tex == null ? v[i * 5 + 4] : v[i * 5 + 4] * tex.h;
      }

      int n = this.clip();
      if (n < 3) {
         return;
      }

      float[] p = this.poly;
      float minY = Float.MAX_VALUE;
      float maxY = -Float.MAX_VALUE;
      for (int i = 0; i < n; i++) {
         float q = 1.0F / p[i * 5 + 2];
         this.sx[i] = this.w * 0.5F + p[i * 5] * this.focal * q;
         this.sy[i] = this.h * 0.5F - p[i * 5 + 1] * this.focal * q;
         p[i * 5 + 2] = q;
         p[i * 5 + 3] *= q;
         p[i * 5 + 4] *= q;
         minY = Math.min(minY, this.sy[i]);
         maxY = Math.max(maxY, this.sy[i]);
      }

      // 1/z, u/z and v/z change evenly over the image: take their steps from the largest triangle.
      float area = 0.0F;
      int b = 1;
      float total = 0.0F;
      for (int i = 1; i < n - 1; i++) {
         float a = (this.sx[i] - this.sx[0]) * (this.sy[i + 1] - this.sy[0]) - (this.sx[i + 1] - this.sx[0]) * (this.sy[i] - this.sy[0]);
         total += a;
         if (Math.abs(a) > Math.abs(area)) {
            area = a;
            b = i;
         }
      }

      if (Math.abs(area) < 1.0E-4F || total <= 0.0F && !bothSides) {
         return;
      }

      float x1 = this.sx[b] - this.sx[0];
      float y1 = this.sy[b] - this.sy[0];
      float x2 = this.sx[b + 1] - this.sx[0];
      float y2 = this.sy[b + 1] - this.sy[0];
      float inv = 1.0F / area;
      int from = Math.max(0, (int)Math.ceil(minY - 0.5F));
      int to = Math.min(this.h - 1, (int)Math.ceil(maxY - 0.5F) - 1);
      if (from > to) {
         return;
      }

      if (this.waiting == this.faces.size()) {
         this.faces.add(new Face());
      }

      Face f = this.faces.get(this.waiting++);
      System.arraycopy(this.sx, 0, f.sx, 0, n);
      System.arraycopy(this.sy, 0, f.sy, 0, n);
      f.n = n;
      f.from = from;
      f.to = to;
      f.tex = tex;
      f.shade = (int)(shade * 256.0F);
      f.smaller = smaller;
      f.sheer = this.sheer;
      f.land = this.land;
      f.focal = this.focal;
      f.fog = this.fog;
      f.fogFrom = this.fogFrom;
      f.fogTo = this.fogTo;
      f.q = p[2];
      f.u = p[3];
      f.v = p[4];
      float d1 = p[b * 5 + 2] - p[2];
      float d2 = p[(b + 1) * 5 + 2] - p[2];
      f.qx = (d1 * y2 - d2 * y1) * inv;
      f.qy = (d2 * x1 - d1 * x2) * inv;
      d1 = p[b * 5 + 3] - p[3];
      d2 = p[(b + 1) * 5 + 3] - p[3];
      f.ux = (d1 * y2 - d2 * y1) * inv;
      f.uy = (d2 * x1 - d1 * x2) * inv;
      d1 = p[b * 5 + 4] - p[4];
      d2 = p[(b + 1) * 5 + 4] - p[4];
      f.vx = (d1 * y2 - d2 * y1) * inv;
      f.vy = (d2 * x1 - d1 * x2) * inv;
   }

   private void rows(Face f, int from, int to) {
      int n = f.n;
      for (int y = from; y <= to; y++) {
         float yc = y + 0.5F;
         float left = Float.MAX_VALUE;
         float right = -Float.MAX_VALUE;
         for (int i = 0, j = n - 1; i < n; j = i++) {
            if (f.sy[i] <= yc != f.sy[j] <= yc) {
               // Always from its upper end: two faces that share an edge must agree about it to the dot.
               int a = f.sy[i] < f.sy[j] ? i : j;
               int b = a == i ? j : i;
               float x = f.sx[a] + (yc - f.sy[a]) / (f.sy[b] - f.sy[a]) * (f.sx[b] - f.sx[a]);
               left = Math.min(left, x);
               right = Math.max(right, x);
            }
         }

         if (f.land != null) {
            // Where one long edge meets two short ones, not a dot of the sky shows through.
            left -= 0.02F;
            right += 0.02F;
         }

         int xs = Math.max(0, (int)Math.ceil(left - 0.5F));
         int xe = Math.min(this.w - 1, (int)Math.ceil(right - 0.5F) - 1);
         if (xs <= xe) {
            float ox = xs + 0.5F - f.sx[0];
            float oy = yc - f.sy[0];
            this.row(f, y * this.w + xs, xe - xs + 1, f.q + f.qx * ox + f.qy * oy, f.u + f.ux * ox + f.uy * oy, f.v + f.vx * ox + f.vy * oy);
         }
      }
   }

   /** While set, faces are ground: u and v are the place in the world. */
   Land land;
   /** Pictures laid over grass, sand and water, close by. */
   final Tex[] detail = new Tex[3];
   float time;

   private void landRow(Face of, int at, int count, float q, float u, float v) {
      float dq = of.qx;
      float du = of.ux;
      float dv = of.vx;
      int[] px = this.px;
      float[] depth = this.depth;
      Land m = of.land;
      float perFog = 256.0F / (of.fogTo - of.fogFrom);
      int fr = of.fog >> 16 & 255;
      int fg = of.fog >> 8 & 255;
      int fb = of.fog & 255;
      float wide = 1.6F * m.k / of.focal;
      for (int i = 0; i < count; i++, at++, q += dq, u += du, v += dv) {
         if (q <= depth[at]) {
            continue;
         }

         float z = 1.0F / q;
         float wx = u * z;
         float wz = v * z;
         int level = 0;
         for (float d = z * wide; level < 4 && d > 1.4F; d *= 0.5F) {
            level++;
         }

         int[] from = m.levels[level];
         int mw = m.w >> level;
         int mh = m.h >> level;
         float s = m.k / (1 << level);
         float fx = Math.max(0.0F, Math.min(mw - 1.01F, (wx - m.x0) * s - 0.5F));
         float fz = Math.max(0.0F, Math.min(mh - 1.01F, (wz - m.z0) * s - 0.5F));
         int ix = (int)fx;
         int iz = (int)fz;
         int a = (int)((fx - ix) * 256.0F);
         int b = (int)((fz - iz) * 256.0F);
         int o = iz * mw + ix;
         int c0 = from[o];
         int c1 = from[o + 1];
         int c2 = from[o + mw];
         int c3 = from[o + mw + 1];
         int k3 = a * b >> 8;
         int k2 = b - k3;
         int k1 = a - k3;
         int k0 = 256 - k1 - k2 - k3;
         int r = (c0 >> 16 & 255) * k0 + (c1 >> 16 & 255) * k1 + (c2 >> 16 & 255) * k2 + (c3 >> 16 & 255) * k3 >> 8;
         int g = (c0 >> 8 & 255) * k0 + (c1 >> 8 & 255) * k1 + (c2 >> 8 & 255) * k2 + (c3 >> 8 & 255) * k3 >> 8;
         int bl = (c0 & 255) * k0 + (c1 & 255) * k1 + (c2 & 255) * k2 + (c3 & 255) * k3 >> 8;
         int kind = (b < 128 ? a < 128 ? c0 : c1 : a < 128 ? c2 : c3) >> 24;
         if (kind < 3) {
            Tex t = this.detail[kind];
            float dots = kind == 2 ? 7.0F : 16.0F;
            int l = 0;
            for (float d = z * dots / of.focal; l < t.levels.length - 1 && d > 1.0F; d *= 0.5F) {
               l++;
            }

            float mx = wx;
            float mz = wz;
            if (kind == 2) {
               mx += this.time * 0.55F;
               mz += this.time * 0.35F;
            }

            int tu = (int)(mx * dots + 1048576.0F) - 1048576 & t.w - 1;
            int tv = (int)(mz * dots + 1048576.0F) - 1048576 & t.h - 1;
            int e = t.levels[l][(tv >> l) * (t.w >> l) + (tu >> l)] >> 8 & 255;
            int[] last = t.levels[t.levels.length - 1];
            int even = Math.max(1, last[0] >> 8 & 255);
            // Fades out with the distance, so that no line shows where it ends.
            float fade = Math.max(0.0F, Math.min(1.0F, 1.5F - z * dots / of.focal * 0.35F));
            int f = 256 + (int)((e * 256 / even - 256) * fade);
            if (kind == 2) {
               // Light on the waves, long ones and small ones.
               f = 256 + (f - 256) / 2;
               int tu2 = (int)(wx * 1.1F - this.time * 1.3F + 1048576.0F) - 1048576 & t.w - 1;
               int tv2 = (int)(wz * 2.3F + this.time * 0.9F + 1048576.0F) - 1048576 & t.h - 1;
               f += (t.levels[0][tv2 * t.w + tu2] >> 8 & 255) * 60 / even - 60;
            }

            r = Math.min(255, r * f >> 8);
            g = Math.min(255, g * f >> 8);
            bl = Math.min(255, bl * f >> 8);
         }

         if (z > of.fogFrom) {
            int f = Math.min(256, (int)((z - of.fogFrom) * perFog));
            r += (fr - r) * f >> 8;
            g += (fg - g) * f >> 8;
            bl += (fb - bl) * f >> 8;
         }

         depth[at] = q;
         px[at] = r << 16 | g << 8 | bl;
      }
   }

   private void row(Face of, int at, int count, float q, float u, float v) {
      if (of.land != null) {
         this.landRow(of, at, count, q, u, v);
         return;
      }

      Tex tex = of.tex;
      int shade = of.shade;
      float dq = of.qx;
      float du = of.ux;
      float dv = of.vx;
      int[] px = this.px;
      float[] depth = this.depth;
      if (tex == null) {
         for (int i = 0; i < count; i++, at++, q += dq) {
            if (q >= depth[at] * 0.999F) {
               int c = px[at];
               px[at] = (c >> 16 & 255) * shade >> 8 << 16 | (c >> 8 & 255) * shade >> 8 << 8 | (c & 255) * shade >> 8;
            }
         }

         return;
      }

      int last = of.smaller ? tex.levels.length - 1 : 0;
      // How far away one dot of the picture is one dot of the image.
      float even = of.focal / tex.w;
      int fr = of.fog >> 16 & 255;
      int fg = of.fog >> 8 & 255;
      int fb = of.fog & 255;
      float perFog = 256.0F / (of.fogTo - of.fogFrom);
      for (int i = 0; i < count; i++, at++, q += dq, u += du, v += dv) {
         if (q <= depth[at]) {
            continue;
         }

         float z = 1.0F / q;
         int level = 0;
         for (float d = even * 1.5F; level < last && z > d; d *= 2.0F) {
            level++;
         }

         int tu = (int)(u * z + 65536.0F) - 65536 & tex.w - 1;
         int tv = (int)(v * z + 65536.0F) - 65536 & tex.h - 1;
         int c = tex.levels[level][(tv >> level) * (tex.w >> level) + (tu >> level)];
         if (c >= 0) {
            continue;
         }

         int r = (c >> 16 & 255) * shade >> 8;
         int g = (c >> 8 & 255) * shade >> 8;
         int b = (c & 255) * shade >> 8;
         if (z > of.fogFrom) {
            int f = Math.min(256, (int)((z - of.fogFrom) * perFog));
            r += (fr - r) * f >> 8;
            g += (fg - g) * f >> 8;
            b += (fb - b) * f >> 8;
         }

         if (of.sheer > 0) {
            int under = px[at];
            int through = of.sheer;
            r = Math.min(255, r) * (8 - through) + (under >> 16 & 255) * through >> 3;
            g = Math.min(255, g) * (8 - through) + (under >> 8 & 255) * through >> 3;
            b = Math.min(255, b) * (8 - through) + (under & 255) * through >> 3;
         } else {
            depth[at] = q;
         }

         px[at] = Math.min(255, r) << 16 | Math.min(255, g) << 8 | Math.min(255, b);
      }
   }

   /** Cuts off what is behind the camera. */
   private int clip() {
      int n = 0;
      for (int i = 0, j = 3; i < 4; j = i++) {
         float zi = this.in[i * 5 + 2];
         float zj = this.in[j * 5 + 2];
         if (zi >= NEAR != zj >= NEAR) {
            float t = (NEAR - zj) / (zi - zj);
            for (int k = 0; k < 5; k++) {
               this.poly[n * 5 + k] = this.in[j * 5 + k] + (this.in[i * 5 + k] - this.in[j * 5 + k]) * t;
            }

            n++;
         }

         if (zi >= NEAR) {
            System.arraycopy(this.in, i * 5, this.poly, n * 5, 5);
            n++;
         }
      }

      return n;
   }
}
