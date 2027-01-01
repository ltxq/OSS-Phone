package dev.ossphone.headphones;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Takes photos of the very pieces that are worn in the world, without the game: a big soft lamp above on the left, a
 * smaller one behind, and nothing in the background. x is to the right, y up, z to the camera.
 */
final class Studio {
   static final int SOFT = 0;
   static final int GLOSS = 1;
   static final int METAL = 2;
   static final int BRUSHED = 3;
   private static final float FAR = 34.0F;
   private static final Vector3f LAMP = new Vector3f(-0.42F, 0.68F, 0.6F).normalize();
   private static final Vector3f BACK = new Vector3f(0.75F, 0.35F, -0.55F).normalize();
   private static final float[] LINEAR = new float[256];

   static {
      for (int i = 0; i < 256; i++) {
         LINEAR[i] = (float)Math.pow(i / 255.0, 2.2);
      }
   }

   private static final int DECAL = 9;

   /** The mark alone, on whatever is right behind it: in the middle of the cup at {@code at}, so far out. */
   void decal(Matrix4f at, float out, float half) {
      List<float[]> f = new ArrayList<>();
      HeadShapes.quad(f, new double[]{out, half, half, 1, 0, 0, 0, 0}, new double[]{out, -half, half, 1, 0, 0, 0, 1}, new double[]{out, -half, -half, 1, 0, 0, 1, 1}, new double[]{out, half, -half, 1, 0, 0, 1, 0});
      this.put(f.get(0), at, 0, DECAL);
   }

   private record Piece(float[] shape, Matrix4f at, int color, int kind, int side) {
   }

   private final List<Piece> pieces = new ArrayList<>();
   private final Matrix4f camera;
   private int wide;
   private float scale;
   private int[] rgb;
   private float[] deep;
   /** For a file without colors: how light each point is, how much it shines, and which color it has. */
   private float[] light;
   private float[] glow;
   private float[] ink;
   private final int[] mark;

   /** @param mark 128 by 128, what stands on the metal lids; or null */
   Studio(Matrix4f camera, int[] mark) {
      this.camera = camera;
      this.mark = mark;
   }

   void put(float[] shape, Matrix4f at, int color, int kind) {
      this.pieces.add(new Piece(shape, this.camera.mul(at, new Matrix4f()), color, kind, 0));
   }

   /** The brushed lid with the mark on it, which reads the same way on both sides. */
   void lid(float[] shape, Matrix4f at, int color, int side) {
      this.pieces.add(new Piece(shape, this.camera.mul(at, new Matrix4f()), color, BRUSHED, side));
   }

   /** A cord through these points, as thick as said at its start and at its end. */
   void cord(float[][] points, float from, float to, int color, int kind) {
      int fine = 10;
      int rows = (points.length - 1) * fine;
      double[][] line = new double[rows + 1][3];
      for (int i = 0; i <= rows; i++) {
         int s = Math.min(points.length - 2, i / fine);
         double t = (double)(i - s * fine) / fine;
         for (int k = 0; k < 3; k++) {
            double a = points[Math.max(0, s - 1)][k];
            double b = points[s][k];
            double c = points[s + 1][k];
            double d = points[Math.min(points.length - 1, s + 2)][k];
            line[i][k] = 0.5 * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t * t * t);
         }
      }

      double[] w = new double[rows + 1];
      for (int i = 0; i <= rows; i++) {
         w[i] = HeadShapes.mix(from, to, (double)i / rows);
      }

      this.put(sweep(line, new double[]{0.0, 0.0, 1.0}, w, w, 1.0, 10), new Matrix4f(), color, kind);
   }

   /**
    * A skin along a line: {@code high} to its outside and {@code across} it.
    *
    * @param square 1 round, less: flatter sides
    */
   static float[] sweep(double[][] line, double[] side, double[] high, double[] across, double square, int ring) {
      double[][][] all = new double[line.length][ring + 1][];
      for (int i = 0; i < line.length; i++) {
         double[] t = HeadShapes.norm(HeadShapes.sub(line[Math.min(line.length - 1, i + 1)], line[Math.max(0, i - 1)]));
         double[] n = HeadShapes.norm(HeadShapes.cross(t, side));
         double[] b = HeadShapes.cross(n, t);
         for (int k = 0; k <= ring; k++) {
            double a = k * Math.PI * 2.0 / ring;
            double c = Math.cos(a);
            double s = Math.sin(a);
            double x = Math.signum(c) * Math.pow(Math.abs(c), square) * high[i];
            double y = Math.signum(s) * Math.pow(Math.abs(s), square) * across[i];
            double[] o = new double[HeadShapes.STEP];
            double[] m = new double[3];
            for (int q = 0; q < 3; q++) {
               o[q] = line[i][q] + n[q] * x + b[q] * y;
               m[q] = n[q] * c / Math.max(1.0E-4, high[i]) + b[q] * s / Math.max(1.0E-4, across[i]);
            }

            System.arraycopy(HeadShapes.norm(m), 0, o, 3, 3);
            all[i][k] = o;
         }
      }

      return HeadShapes.tube(all);
   }

   /** As big as it fits in a square picture, in its middle. */
   BufferedImage shoot(int size) {
      int fine = 2;
      this.wide = size * fine;
      this.rgb = new int[this.wide * this.wide];
      this.deep = new float[this.wide * this.wide];
      Arrays.fill(this.deep, Float.NEGATIVE_INFINITY);
      float x0 = Float.MAX_VALUE;
      float y0 = Float.MAX_VALUE;
      float x1 = -Float.MAX_VALUE;
      float y1 = -Float.MAX_VALUE;
      List<float[]> seen = new ArrayList<>();
      Vector3f p = new Vector3f();
      for (Piece i : this.pieces) {
         Matrix3f nm = i.at.normal(new Matrix3f());
         int n = i.shape.length / HeadShapes.STEP;
         float[] o = new float[n * HeadShapes.STEP];
         for (int k = 0; k < n; k++) {
            int f = k * HeadShapes.STEP;
            i.at.transformPosition(p.set(i.shape[f], i.shape[f + 1], i.shape[f + 2]));
            float near = FAR / (FAR - p.z);
            o[f] = p.x * near;
            o[f + 1] = p.y * near;
            o[f + 2] = p.z;
            x0 = Math.min(x0, o[f]);
            x1 = Math.max(x1, o[f]);
            y0 = Math.min(y0, o[f + 1]);
            y1 = Math.max(y1, o[f + 1]);
            nm.transform(p.set(i.shape[f + 3], i.shape[f + 4], i.shape[f + 5])).normalize();
            o[f + 3] = p.x;
            o[f + 4] = p.y;
            o[f + 5] = p.z;
            o[f + 6] = i.shape[f + 6];
            o[f + 7] = i.shape[f + 7];
         }

         seen.add(o);
      }

      this.scale = (this.wide - 8.0F) / Math.max(x1 - x0, y1 - y0);
      float cx = this.wide * 0.5F - (x0 + x1) * 0.5F * this.scale;
      float cy = this.wide * 0.5F + (y0 + y1) * 0.5F * this.scale;
      if (this.span > 0.0F) {
         this.scale = this.wide / this.span;
         cx = this.wide * 0.5F - this.middle.x * this.scale;
         cy = this.wide * 0.5F + this.middle.y * this.scale;
      }

      for (int i = 0; i < seen.size(); i++) {
         float[] o = seen.get(i);
         for (int f = 0; f < o.length; f += HeadShapes.STEP) {
            o[f] = cx + o[f] * this.scale;
            o[f + 1] = cy - o[f + 1] * this.scale;
         }

         Piece piece = this.pieces.get(i);
         Vector3f brush = piece.at.transformDirection(new Vector3f(0.0F, 1.0F, 0.0F)).normalize();
         for (int f = 0; f + HeadShapes.STEP * 4 <= o.length; f += HeadShapes.STEP * 4) {
            this.fill(o, f, f + HeadShapes.STEP, f + HeadShapes.STEP * 2, piece, brush);
            this.fill(o, f, f + HeadShapes.STEP * 2, f + HeadShapes.STEP * 3, piece, brush);
         }
      }

      BufferedImage full = new BufferedImage(this.wide, this.wide, BufferedImage.TYPE_INT_ARGB_PRE);
      full.setRGB(0, 0, this.wide, this.wide, this.rgb, 0, this.wide);
      return half(full);
   }

   /** Half as big, each point the mean of four. */
   static BufferedImage half(BufferedImage of) {
      int w = of.getWidth() / 2;
      int[] from = ((java.awt.image.DataBufferInt)of.getRaster().getDataBuffer()).getData();
      BufferedImage out = new BufferedImage(w, w, BufferedImage.TYPE_INT_ARGB_PRE);
      int[] to = ((java.awt.image.DataBufferInt)out.getRaster().getDataBuffer()).getData();
      for (int y = 0; y < w; y++) {
         for (int x = 0; x < w; x++) {
            int a = (y * 2) * w * 2 + x * 2;
            int b = a + w * 2;
            int sum = 0;
            for (int s = 0; s < 32; s += 8) {
               sum |= ((from[a] >>> s & 255) + (from[a + 1] >>> s & 255) + (from[b] >>> s & 255) + (from[b + 1] >>> s & 255) + 2 >> 2) << s;
            }

            to[y * w + x] = sum;
         }
      }

      return out;
   }

   private void fill(float[] o, int a, int b, int c, Piece piece, Vector3f brush) {
      float area = (o[b] - o[a]) * (o[c + 1] - o[a + 1]) - (o[c] - o[a]) * (o[b + 1] - o[a + 1]);
      if (Math.abs(area) < 1.0E-6F) {
         return;
      }

      int left = Math.max(0, (int)Math.ceil(Math.min(o[a], Math.min(o[b], o[c])) - 0.5F));
      int right = Math.min(this.wide - 1, (int)Math.floor(Math.max(o[a], Math.max(o[b], o[c])) - 0.5F));
      int top = Math.max(0, (int)Math.ceil(Math.min(o[a + 1], Math.min(o[b + 1], o[c + 1])) - 0.5F));
      int bottom = Math.min(this.wide - 1, (int)Math.floor(Math.max(o[a + 1], Math.max(o[b + 1], o[c + 1])) - 0.5F));
      for (int y = top; y <= bottom; y++) {
         for (int x = left; x <= right; x++) {
            float px = x + 0.5F;
            float py = y + 0.5F;
            float v = ((px - o[a]) * (o[c + 1] - o[a + 1]) - (o[c] - o[a]) * (py - o[a + 1])) / area;
            float w = ((o[b] - o[a]) * (py - o[a + 1]) - (px - o[a]) * (o[b + 1] - o[a + 1])) / area;
            float u = 1.0F - v - w;
            if (u < -1.0E-4F || v < -1.0E-4F || w < -1.0E-4F) {
               continue;
            }

            float z = u * o[a + 2] + v * o[b + 2] + w * o[c + 2];
            int at = y * this.wide + x;
            if (z <= this.deep[at]) {
               continue;
            }

            if (piece.kind == DECAL) {
               int du = Math.max(0, Math.min(127, (int)((u * o[a + 6] + v * o[b + 6] + w * o[c + 6]) * 128.0F)));
               int dv = Math.max(0, Math.min(127, (int)((u * o[a + 7] + v * o[b + 7] + w * o[c + 7]) * 128.0F)));
               if (this.ink != null && z - this.deep[at] < 0.3F) {
                  this.ink[at] = (this.mark[dv * 128 + du] >>> 24) / 255.0F;
               }

               continue;
            }

            this.deep[at] = z;
            if (this.ink != null) {
               this.ink[at] = 0.0F;
            }

            float nx = u * o[a + 3] + v * o[b + 3] + w * o[c + 3];
            float ny = u * o[a + 4] + v * o[b + 4] + w * o[c + 4];
            float nz = u * o[a + 5] + v * o[b + 5] + w * o[c + 5];
            float l = (float)Math.sqrt(nx * nx + ny * ny + nz * nz) + 1.0E-6F;
            // What is seen from inside is lit from there.
            l = nz < 0.0F ? -l : l;
            int color = piece.color;
            if (piece.side != 0 && this.mark != null) {
               color = this.marked(color, u * o[a + 6] + v * o[b + 6] + w * o[c + 6], u * o[a + 7] + v * o[b + 7] + w * o[c + 7], piece.side);
            }

            if (this.light != null) {
               this.rgb[at] = piece.color;
               this.studio(at, nx / l, ny / l, nz / l, piece.kind);
               continue;
            }

            this.rgb[at] = lit(nx / l, ny / l, nz / l, color, piece.kind, brush);
         }
      }
   }

   /** Three big soft lamps: one over us on the left, a long one on the right, and the white ceiling. */
   private void studio(int at, float x, float y, float z, int kind) {
      float lamp = Math.max(0.0F, (x * LAMP.x + y * LAMP.y + z * LAMP.z + 0.25F) / 1.25F);
      float rx = 2.0F * z * x;
      float ry = 2.0F * z * y;
      float rz = 2.0F * z * z - 1.0F;
      float edge = (float)Math.pow(1.0F - Math.abs(z), 4.0);
      float box = to(rx, -0.95F, -0.6F) * to(-rx, -0.1F, 0.22F) * to(ry, 0.12F, 0.42F) * to(-ry, -0.95F, -0.72F);
      float strip = to(rx, 0.62F, 0.8F) * to(-rx, -0.99F, -0.9F) * to(ry, -0.6F, 0.1F) * to(rz, -0.7F, -0.1F);
      float sky = to(ry, 0.45F, 1.0F);
      if (kind == METAL) {
         this.light[at] = 0.4F + 0.45F * to(ry, -0.3F, 0.5F) + 0.35F * lamp + 0.5F * box;
         this.glow[at] = 0.2F * box + 0.12F * strip;
      } else {
         float soft = kind == SOFT ? 0.0F : 1.0F;
         this.light[at] = 0.3F + 0.16F * (y * 0.5F + 0.5F) + 0.72F * (float)Math.pow(lamp, 1.25);
         this.glow[at] = soft * (0.2F * box + 0.09F * strip + 0.03F * sky) + edge * (0.03F + 0.05F * soft);
      }
   }

   /**
    * The same photo as a file for HeadPictures: red, green, blue are how much of the body, the tips and the other parts
    * there is; any other color is kept as shine. Two halves, as tools/art/headphones.py makes them.
    */
   BufferedImage bake(int size) {
      int fine = 4;
      int w = size * fine;
      this.ink = new float[w * w];
      this.light = new float[w * w];
      this.glow = new float[w * w];
      this.shoot(w / 2);
      float[] open = this.open(w);
      BufferedImage out = new BufferedImage(size * 2, size, BufferedImage.TYPE_INT_ARGB);
      for (int y = 0; y < size; y++) {
         for (int x = 0; x < size; x++) {
            float[] sum = new float[6];
            for (int k = 0; k < fine * fine; k++) {
               int at = (y * fine + k / fine) * w + x * fine + k % fine;
               if (this.deep[at] == Float.NEGATIVE_INFINITY) {
                  continue;
               }

               int c = this.rgb[at] & 0xFFFFFF;
               float all = this.light[at] * open[at];
               sum[4]++;
               sum[5] += this.ink[at];
               sum[3] += this.glow[at] * open[at];
               all *= c == 0x800000 ? 0.25F : 1.0F;
               int which = c == 0xFF0000 || c == 0x800000 ? 0 : c == 0x00FF00 ? 1 : c == 0x0000FF ? 2 : 3;
               sum[which] += which == 3 ? all * LINEAR[c & 255] : all;
            }

            if (sum[4] == 0.0F) {
               out.setRGB(size + x, y, 0xFF000000);
               continue;
            }

            int a = Math.round(sum[4] / (fine * fine) * 255.0F);
            out.setRGB(x, y, a << 24 | code(sum[0] / sum[4] / 1.15F) << 16 | code(sum[1] / sum[4] / 1.15F) << 8);
            out.setRGB(size + x, y, 0xFF000000 | code(sum[2] / sum[4] / 1.15F) << 16 | code(sum[3] / sum[4] / 0.8F) << 8 | Math.round(sum[5] / sum[4] * 255.0F));
         }
      }

      return out;
   }

   /** What fits in the picture when it is not to be filled: so much, round this point. */
   private float span;
   private final Vector3f middle = new Vector3f();

   /** The same studio in colors, with the soft shadows; nothing behind. Two of them with one span can be compared. */
   BufferedImage photo(int size, float span, Vector3f middle) {
      int w = size * 2;
      this.span = span;
      this.camera.transformPosition(middle, this.middle);
      this.ink = new float[w * w];
      this.light = new float[w * w];
      this.glow = new float[w * w];
      this.shoot(size);
      float[] open = this.open(w);
      int[] out = new int[w * w];
      for (int i = 0; i < out.length; i++) {
         if (this.deep[i] == Float.NEGATIVE_INFINITY) {
            continue;
         }

         int c = 0xFF000000;
         for (int s = 0; s < 24; s += 8) {
            float v = (LINEAR[this.rgb[i] >> s & 255] * this.light[i] + this.glow[i] + 0.008F) * open[i];
            v += (0.07F * this.light[i] - v) * this.ink[i] * 0.85F;
            c |= code(v > 0.75F ? 0.75F + 0.25F * (1.0F - (float)Math.exp(-(v - 0.75F) / 0.25F)) : v) << s;
         }

         out[i] = c;
      }

      BufferedImage full = new BufferedImage(w, w, BufferedImage.TYPE_INT_ARGB_PRE);
      full.setRGB(0, 0, w, w, out, 0, w);
      return half(full);
   }

   private static int code(float v) {
      return Math.round((float)Math.pow(Math.max(0.0F, Math.min(1.0F, v)), 1.0 / 2.2) * 255.0F);
   }

   /** How much of the room each point sees: less in the gaps between the pieces. */
   private float[] open(int w) {
      float[] out = new float[w * w];
      int reach = w / 14;
      for (int y = 0; y < w; y++) {
         for (int x = 0; x < w; x++) {
            int at = y * w + x;
            float z = this.deep[at];
            if (z == Float.NEGATIVE_INFINITY) {
               continue;
            }

            float shut = 0.0F;
            int n = 0;
            for (int d = 0; d < 16; d++) {
               double a = d * Math.PI / 8.0 + (x * 7 + y * 13) % 8 * 0.05;
               float most = 0.0F;
               for (int s = 1; s <= 6; s++) {
                  float far = reach * s * s / 36.0F;
                  int px = x + (int)Math.round(Math.cos(a) * far);
                  int py = y + (int)Math.round(Math.sin(a) * far);
                  if (px < 0 || py < 0 || px >= w || py >= w) {
                     break;
                  }

                  float up = (this.deep[py * w + px] - z) * this.scale;
                  if (up > 0.0F && up < reach * 2.5F) {
                     most = Math.max(most, up / (float)Math.sqrt(up * up + far * far) - 0.25F);
                  }
               }

               shut += most;
               n++;
            }

            out[at] = 1.0F - Math.min(0.8F, shut / n * 1.25F);
         }
      }

      return out;
   }

   private int marked(int color, float u, float v, int side) {
      float z = (u - 0.5F) * 3.0F / 0.76F * side;
      float y = (0.5F - v) * 3.0F / 0.76F;
      if (Math.abs(z) >= 1.0F || Math.abs(y) >= 1.0F) {
         return color;
      }

      int dot = this.mark[(int)((1.0F - y) * 64.0F) * 128 + (int)((1.0F - z) * 64.0F)];
      float a = (dot >>> 24) / 255.0F * 0.9F;
      float light = 0.21F * LINEAR[color >> 16 & 255] + 0.72F * LINEAR[color >> 8 & 255] + 0.07F * LINEAR[color & 255];
      int ink = light < 0.17F ? 0xC9CDD3 : 0x2E2F33;
      int out = 0;
      for (int s = 0; s < 24; s += 8) {
         out |= Math.round((color >> s & 255) * (1.0F - a) + (ink >> s & 255) * a) << s;
      }

      return out;
   }

   private static float to(float v, float least, float most) {
      float t = Math.max(0.0F, Math.min(1.0F, (v - least) / (most - least)));
      return t * t * (3.0F - 2.0F * t);
   }

   private static int lit(float x, float y, float z, int color, int kind, Vector3f brush) {
      float lamp = Math.max(0.0F, x * LAMP.x + y * LAMP.y + z * LAMP.z);
      float back = Math.max(0.0F, x * BACK.x + y * BACK.y + z * BACK.z);
      float edge = (1.0F - z) * (1.0F - z);
      // The lamp is a square of light that shows in what shines.
      float rx = 2.0F * z * x;
      float ry = 2.0F * z * y;
      float rz = 2.0F * z * z - 1.0F;
      float seen = rx * LAMP.x + ry * LAMP.y + rz * LAMP.z;
      float all;
      float shine;
      if (kind == METAL || kind == BRUSHED) {
         float sky = 0.3F + 0.5F * to(ry, -0.25F, 0.5F) + 0.35F * to(ry, 0.55F, 0.95F);
         all = sky * (1.0F - 0.45F / (1.0F + ry * ry * 90.0F)) + lamp * 0.3F;
         shine = 0.55F * to(seen, 0.82F, 0.97F);
         if (kind == BRUSHED) {
            float hx = LAMP.x;
            float hy = LAMP.y;
            float hz = LAMP.z + 1.0F;
            float h = (float)Math.sqrt(hx * hx + hy * hy + hz * hz);
            float s = (brush.x * hx + brush.y * hy + brush.z * hz) / h;
            all = 0.62F + 0.32F * lamp;
            shine = 0.2F * (float)Math.pow(1.0F - s * s, 8.0);
         }
      } else {
         all = 0.24F + 0.1F * y + 0.78F * lamp;
         shine = kind == GLOSS ? 0.42F * to(seen, 0.86F, 0.95F) + 0.05F * to(ry, 0.1F, 0.9F) : 0.0F;
      }

      // Black ones must stand out from a dark page.
      float rim = edge * (0.07F + 0.35F * back) + 0.012F;
      int out = 0xFF000000;
      for (int s = 0; s < 24; s += 8) {
         float c = LINEAR[color >> s & 255];
         float v = c * all + shine * (kind >= METAL ? 0.35F + 0.65F * c : 1.0F) + rim;
         // Bright parts run out softly.
         v = v > 0.7F ? 0.7F + 0.3F * (1.0F - (float)Math.exp(-(v - 0.7F) / 0.3F)) : v;
         out |= Math.round((float)Math.pow(Math.max(0.0F, v), 1.0 / 2.2) * 255.0F) << s;
      }

      return out;
   }
}
