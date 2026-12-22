package dev.ossphone.rush;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.Arrays;

/**
 * A small 3D painter in plain Java: flat four-cornered faces with a picture on them, a depth buffer and fog, on a small
 * image that is then shown bigger. x is right, y up, z ahead.
 */
final class Raster {
   private static final float NEAR = 0.15F;
   final int w;
   final int h;
   final BufferedImage image;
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
      float[] ddx = new float[3];
      float[] ddy = new float[3];
      for (int k = 0; k < 3; k++) {
         float d1 = p[b * 5 + 2 + k] - p[2 + k];
         float d2 = p[(b + 1) * 5 + 2 + k] - p[2 + k];
         ddx[k] = (d1 * y2 - d2 * y1) * inv;
         ddy[k] = (d2 * x1 - d1 * x2) * inv;
      }

      int from = Math.max(0, (int)Math.ceil(minY - 0.5F));
      int to = Math.min(this.h - 1, (int)Math.ceil(maxY - 0.5F) - 1);
      for (int y = from; y <= to; y++) {
         float yc = y + 0.5F;
         float left = Float.MAX_VALUE;
         float right = -Float.MAX_VALUE;
         for (int i = 0, j = n - 1; i < n; j = i++) {
            if (this.sy[i] <= yc != this.sy[j] <= yc) {
               float x = this.sx[i] + (yc - this.sy[i]) / (this.sy[j] - this.sy[i]) * (this.sx[j] - this.sx[i]);
               left = Math.min(left, x);
               right = Math.max(right, x);
            }
         }

         int xs = Math.max(0, (int)Math.ceil(left - 0.5F));
         int xe = Math.min(this.w - 1, (int)Math.ceil(right - 0.5F) - 1);
         if (xs <= xe) {
            float ox = xs + 0.5F - this.sx[0];
            float oy = yc - this.sy[0];
            this.row(tex, (int)(shade * 256.0F), smaller, y * this.w + xs, xe - xs + 1, p[2] + ddx[0] * ox + ddy[0] * oy,
               p[3] + ddx[1] * ox + ddy[1] * oy, p[4] + ddx[2] * ox + ddy[2] * oy, ddx[0], ddx[1], ddx[2]);
         }
      }
   }

   private void row(Tex tex, int shade, boolean smaller, int at, int count, float q, float u, float v, float dq, float du, float dv) {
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

      int last = smaller ? tex.levels.length - 1 : 0;
      // How far away one dot of the picture is one dot of the image.
      float even = this.focal / tex.w;
      int fr = this.fog >> 16 & 255;
      int fg = this.fog >> 8 & 255;
      int fb = this.fog & 255;
      float perFog = 256.0F / (this.fogTo - this.fogFrom);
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
         if (z > this.fogFrom) {
            int f = Math.min(256, (int)((z - this.fogFrom) * perFog));
            r += (fr - r) * f >> 8;
            g += (fg - g) * f >> 8;
            b += (fb - b) * f >> 8;
         }

         if (this.sheer > 0) {
            int under = px[at];
            int through = this.sheer;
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
