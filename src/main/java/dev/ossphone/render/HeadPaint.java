package dev.ossphone.render;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ossphone.headphones.HeadShapes;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Collects the pieces of one picture, with their shine worked out, and hands them to the game in one go. */
final class HeadPaint {
   static final int PLAIN = 0;
   static final int METAL = 1;
   static final int BRUSHED = 2;
   static final int LIGHT = 3;
   private static final int FULL_BRIGHT = 15728880;
   /** The game draws them a little later: until then they must stay as they are. */
   private static final HeadPaint[] POOL = new HeadPaint[8];
   private static int next;
   private static final float[] LINEAR = new float[256];
   private static final int[] SCREEN = new int[1025];

   static {
      for (int i = 0; i < 256; i++) {
         LINEAR[i] = (float)Math.pow(i / 255.0, 2.2);
      }

      for (int i = 0; i <= 1024; i++) {
         SCREEN[i] = (int)Math.round(Math.pow(i / 1024.0, 1.0 / 2.2) * 255.0);
      }
   }

   private float[] v = new float[6 * 4096];
   private int[] c = new int[2 * 4096];
   private int n;
   private final Matrix4f base = new Matrix4f();
   private final Vector3f up = new Vector3f();
   private final Vector3f sun = new Vector3f();
   /** Where everything is looked at from the same side, or null: the eye is at 0. */
   private Vector3f from;
   private int light;

   /** Corners that are shared by several faces, each once, and which of them the faces use, four for each. */
   private record Mesh(float[] corner, int[] at) {
      private record Key(int a, int b, int c, int d, int e, int f) {
      }

      static Mesh of(float[] shape) {
         java.util.HashMap<Key, Integer> seen = new java.util.HashMap<>();
         int all = shape.length / HeadShapes.STEP / 4 * 4;
         float[] corner = new float[all * 6];
         int[] at = new int[all];
         for (int i = 0; i < all; i++) {
            int o = i * HeadShapes.STEP;
            Key k = new Key(Float.floatToIntBits(shape[o]), Float.floatToIntBits(shape[o + 1]), Float.floatToIntBits(shape[o + 2]), Float.floatToIntBits(shape[o + 3]), Float.floatToIntBits(shape[o + 4]), Float.floatToIntBits(shape[o + 5]));
            Integer was = seen.putIfAbsent(k, seen.size());
            at[i] = was == null ? seen.size() - 1 : was;
            if (was == null) {
               System.arraycopy(shape, o, corner, at[i] * 6, 6);
            }
         }

         return new Mesh(java.util.Arrays.copyOf(corner, seen.size() * 6), at);
      }
   }

   /** Gone together with the shapes they were made of. */
   private static final java.util.Map<float[], Mesh> MESHES = new java.util.WeakHashMap<>();
   /** The corners of the shape that is being painted, finished: like v, and their colors. */
   private static float[] done = new float[6 * 1024];
   private static int[] tint = new int[1024];

   private HeadPaint() {
   }

   /**
    * @param base from the pieces' space to the picture's
    * @param flat the picture of the player in the inventory
    */
   static HeadPaint begin(Matrix4f base, boolean flat, int light) {
      int i = next++ % POOL.length;
      HeadPaint p = POOL[i];
      if (p == null) {
         p = POOL[i] = new HeadPaint();
      }

      p.n = 0;
      p.base.set(base);
      p.light = light;
      p.up.set(0.0F, 1.0F, 0.0F);
      p.sun.set(-0.387F, 0.72F, 0.572F);
      p.from = null;
      if (flat) {
         p.from = base.transformDirection(new Vector3f(0.0F, 0.1F, 1.0F)).normalize();
         base.transformDirection(p.up).normalize();
         base.transformDirection(p.sun).normalize();
      }

      return p;
   }

   private static void corner(int i, float x, float y, float z, float nx, float ny, float nz, int color) {
      int o = i * 6;
      done[o] = x;
      done[o + 1] = y;
      done[o + 2] = z;
      done[o + 3] = nx;
      done[o + 4] = ny;
      done[o + 5] = nz;
      tint[i] = color;
   }

   private static float to(float v, float least, float most) {
      float t = Math.max(0.0F, Math.min(1.0F, (v - least) / (most - least)));
      return t * t * (3.0F - 2.0F * t);
   }

   private static int out(float v) {
      return SCREEN[Math.round(Math.max(0.0F, Math.min(1.0F, v)) * 1024.0F)];
   }

   void put(float[] shape, Matrix4f at, int color, float gloss, int kind) {
      Mesh mesh = MESHES.get(shape);
      if (mesh == null) {
         mesh = Mesh.of(shape);
         MESHES.put(shape, mesh);
      }

      this.put(mesh.corner, mesh.at, mesh.at.length, at, color, gloss, kind);
   }

   private void put(float[] corner, int[] use, int uses, Matrix4f at, int color, float gloss, int kind) {
      int corners = corner.length / 6;
      if (tint.length < corners) {
         tint = new int[corners];
         done = new float[corners * 6];
      }

      Matrix4f m = this.base.mul(at, new Matrix4f());
      Matrix3f nm = m.normal(new Matrix3f());
      boolean turned = m.determinant3x3() < 0.0F;
      float r = LINEAR[color >> 16 & 255];
      float g = LINEAR[color >> 8 & 255];
      float b = LINEAR[color & 255];
      Vector3f p = new Vector3f();
      Vector3f q = new Vector3f();
      Vector3f brush = kind == BRUSHED ? m.transformDirection(new Vector3f(0.0F, 1.0F, 0.0F)).normalize() : null;
      for (int i = 0; i < corners; i++) {
         int o = i * 6;
         m.transformPosition(p.set(corner[o], corner[o + 1], corner[o + 2]));
         nm.transform(q.set(corner[o + 3], corner[o + 4], corner[o + 5])).normalize();
         if (kind == LIGHT) {
            corner(i, p.x, p.y, p.z, this.up.x, this.up.y, this.up.z, 0xFF000000 | color);
            continue;
         }

         // To the eye, and halfway to the sun.
         float ex;
         float ey;
         float ez;
         if (this.from != null) {
            ex = this.from.x;
            ey = this.from.y;
            ez = this.from.z;
         } else {
            float l = 1.0F / (float)Math.sqrt(p.x * p.x + p.y * p.y + p.z * p.z + 1.0E-9F);
            ex = -p.x * l;
            ey = -p.y * l;
            ez = -p.z * l;
         }

         float hx = ex + this.sun.x;
         float hy = ey + this.sun.y;
         float hz = ez + this.sun.z;
         float hl = 1.0F / (float)Math.sqrt(hx * hx + hy * hy + hz * hz + 1.0E-9F);
         hx *= hl;
         hy *= hl;
         hz *= hl;
         float ne = q.x * ex + q.y * ey + q.z * ez;
         float nh = Math.max(0.0F, q.x * hx + q.y * hy + q.z * hz);
         float s = nh * nh;
         s *= s;
         s *= s;
         s *= s;
         s *= s;
         float cr;
         float cg;
         float cb;
         if (kind == PLAIN) {
            // The game adds light and shade by itself.
            float edge = 1.0F - Math.max(0.0F, ne);
            edge *= edge;
            float shine = gloss * (s * s * 0.45F + edge * edge * 0.1F);
            cr = r + shine;
            cg = g + shine;
            cb = b + shine;
            corner(i, p.x, p.y, p.z, q.x, q.y, q.z, 0xFF000000 | out(cr) << 16 | out(cg) << 8 | out(cb));
            continue;
         }

         float d = Math.max(0.0F, q.x * this.sun.x + q.y * this.sun.y + q.z * this.sun.z) * 0.85F;
         float uy = q.x * this.up.x + q.y * this.up.y + q.z * this.up.z;
         float y = 2.0F * ne * uy - (ex * this.up.x + ey * this.up.y + ez * this.up.z);
         float w = to(y, -0.3F, 0.25F);
         float more = 0.45F * to(y, 0.5F, 0.95F);
         float dark = 1.0F - 0.5F / (1.0F + y * y * 110.0F);
         float vr = (0.13F + 0.47F * w + more) * dark;
         float vg = (0.14F + 0.55F * w + more) * dark;
         float vb = (0.13F + 0.69F * w + more) * dark;
         float sp = s * s * s * 1.1F;
         if (kind == BRUSHED) {
            float x = brush.x * hx + brush.y * hy + brush.z * hz;
            x = 1.0F - x * x;
            x *= x;
            x *= x;
            x *= x;
            sp = x * x * x * 0.6F;
            vr += (0.60F - vr) * 0.7F;
            vg += (0.62F - vg) * 0.7F;
            vb += (0.65F - vb) * 0.7F;
         }

         float k1 = 0.8F + 0.4F * d;
         cr = r * vr * k1 + (r + (1.0F - r) * 0.35F) * sp;
         cg = g * vg * k1 + (g + (1.0F - g) * 0.35F) * sp;
         cb = b * vb * k1 + (b + (1.0F - b) * 0.35F) * sp;
         corner(i, p.x, p.y, p.z, this.up.x, this.up.y, this.up.z, 0xFF000000 | out(cr) << 16 | out(cg) << 8 | out(cb));
      }

      while ((this.n + uses) * 6 > this.v.length) {
         this.v = java.util.Arrays.copyOf(this.v, this.v.length * 2);
         this.c = java.util.Arrays.copyOf(this.c, this.c.length * 2);
      }

      int bright = kind == LIGHT ? FULL_BRIGHT : this.light;
      for (int f = 0; f < uses; f++) {
         // Mirrored, the faces go round the other way.
         int from = use[turned ? f ^ 3 : f];
         System.arraycopy(done, from * 6, this.v, this.n * 6, 6);
         this.c[this.n * 2] = tint[from];
         this.c[this.n * 2 + 1] = bright;
         this.n++;
      }
   }

   /** A cord through these points (x y z after one another). woven: threads instead of rubber. */
   void cord(double[] points, int[] chain, float thick, int color, boolean woven, int sub, int sides) {
      this.cord(points, chain, thick, thick, 0.0F, null, color, woven, sub, sides);
   }

   /**
    * @param end how thick it is at its last point, where it goes into something; it gets there over this last piece
    * @param out which way it comes out of that
    */
   void cord(double[] points, int[] chain, float thick, float end, float over, Vector3f out, int color, boolean woven, int sub, int sides) {
      int rows = (chain.length - 1) * sub + 1;
      double[][] line = new double[rows][];
      for (int i = 0; i < rows; i++) {
         int s = Math.min(chain.length - 2, i / sub);
         double t = (double)(i - s * sub) / sub;
         double[] o = new double[3];
         for (int k = 0; k < 3; k++) {
            double a = points[chain[Math.max(0, s - 1)] * 3 + k];
            double b = points[chain[s] * 3 + k];
            double c = points[chain[s + 1] * 3 + k];
            double d = points[chain[Math.min(chain.length - 1, s + 2)] * 3 + k];
            o[k] = curve(a, b, c, d, t);
         }

         line[i] = o;
      }

      float[] wide = new float[rows];
      double far = 0.0;
      for (int i = rows - 1; i >= 0; i--) {
         double next = i > 0 ? far(line[i], line[i - 1]) : 0.0;
         if (far < over) {
            wide[i] = end + (thick - end) * to((float)far, 0.0F, over);
            straight(line[i], points, chain, out, far, over);
         } else {
            wide[i] = thick;
         }

         far += next;
      }

      this.skin(line, wide, color, woven, sides, woven ? 0.15F : 0.45F, PLAIN);
   }

   /** A cord leaves a plug the way that points, and only then hangs as it likes. */
   private static void straight(double[] p, double[] points, int[] chain, Vector3f out, double far, double over) {
      double k = 1.0 - to((float)far, 0.15F * (float)over, (float)over);
      int o = chain[chain.length - 1] * 3;
      for (int q = 0; q < 3; q++) {
         p[q] += (points[o + q] + out.get(q) * far - p[q]) * k;
      }
   }

   private static double curve(double a, double b, double c, double d, double t) {
      return 0.5 * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t * t * t);
   }

   private static double far(double[] a, double[] b) {
      return Math.sqrt((a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]) + (a[2] - b[2]) * (a[2] - b[2]));
   }

   /**
    * What keeps a cord from breaking where it goes into something: it lies round the cord's end and bends with it.
    *
    * @param out which way the cord comes out, at the last of its points; null: this is at the first, or it does not matter
    * @param over the piece that is straightened by it
    * @param last at the last of the cord's points, and not at the first
    * @param big how thick it is there, small: where only the cord goes on
    * @param grooves rings that are cut into it
    */
   void sleeve(double[] points, int[] chain, Vector3f out, float over, boolean last, float length, float big, float small, int grooves, int color, float gloss, int kind, int rows, int sides) {
      double[][] line = new double[rows + 1][];
      float[] wide = new float[rows + 1];
      int fine = 8;
      double gone = 0.0;
      double[] was = null;
      int at = 0;
      for (int i = 0; i < (chain.length - 1) * fine && at <= rows; i++) {
         double[] o = new double[3];
         for (int k = 0; k < 3; k++) {
            double[] q = new double[4];
            for (int e = 0; e < 4; e++) {
               int c = Math.max(0, Math.min(chain.length - 1, i / fine - 1 + e));
               q[e] = points[chain[last ? chain.length - 1 - c : c] * 3 + k];
            }

            o[k] = curve(q[0], q[1], q[2], q[3], (double)(i % fine) / fine);
         }

         double step = was == null ? 0.0 : far(was, o);
         while (at <= rows && length * at / rows <= gone + step) {
            double t = step < 1.0E-9 ? 1.0 : (length * at / rows - gone) / step;
            line[at++] = was == null ? o : new double[]{was[0] + (o[0] - was[0]) * t, was[1] + (o[1] - was[1]) * t, was[2] + (o[2] - was[2]) * t};
         }

         gone += step;
         was = o;
      }

      if (at < 3) {
         return;
      }

      line = java.util.Arrays.copyOf(line, at);
      wide = java.util.Arrays.copyOf(wide, at);
      for (int i = 0; i < at; i++) {
         float t = (float)i / rows;
         if (out != null) {
            straight(line[i], points, chain, out, length * t, over);
         }

         wide[i] = big + (small - big) * to(t, 0.0F, 1.0F);
         if (grooves > 0 && t > 0.2F && t < 0.9F && (int)((t - 0.2F) / 0.7F * grooves * 2.0F) % 2 == 1) {
            wide[i] *= 0.86F;
         }
      }

      this.skin(line, wide, color, false, sides, gloss, kind);
   }

   private void skin(double[][] line, float[] wide, int color, boolean woven, int sides, float gloss, int kind) {
      int rows = line.length;
      float[] ring = new float[rows * (sides + 1) * 6];
      Vector3f u = new Vector3f(1.0F, 0.0F, 0.0F);
      Vector3f t = new Vector3f();
      Vector3f w = new Vector3f();
      for (int i = 0; i < rows; i++) {
         double[] a = line[Math.max(0, i - 1)];
         double[] b = line[Math.min(rows - 1, i + 1)];
         t.set((float)(b[0] - a[0]), (float)(b[1] - a[1]), (float)(b[2] - a[2]));
         if (t.lengthSquared() < 1.0E-10F) {
            t.set(0.0F, -1.0F, 0.0F);
         }

         t.normalize();
         u.fma(-u.dot(t), t);
         if (u.lengthSquared() < 1.0E-6F) {
            t.cross(0.0F, 0.0F, 1.0F, u);
            if (u.lengthSquared() < 1.0E-6F) {
               u.set(1.0F, 0.0F, 0.0F);
            }
         }

         u.normalize();
         t.cross(u, w);
         for (int k = 0; k <= sides; k++) {
            double g = Math.PI * 2.0 * k / sides;
            float cg = (float)Math.cos(g);
            float sg = (float)Math.sin(g);
            int o = (i * (sides + 1) + k) * 6;
            for (int q = 0; q < 3; q++) {
               float nq = u.get(q) * cg + w.get(q) * sg;
               ring[o + q] = (float)line[i][q] + nq * wide[i];
               ring[o + 3 + q] = nq;
            }
         }
      }

      // Two shades take turns in a woven one.
      int other = woven ? mix(color, (color >> 8 & 255) > 60 ? 0x000000 : 0xFFFFFF, 0.13F) : color;
      Matrix4f same = new Matrix4f();
      int[] use = new int[4 * (rows - 1) * sides];
      for (int turn = 0; turn < (woven ? 2 : 1); turn++) {
         int n = 0;
         for (int i = 0; i + 1 < rows; i++) {
            for (int k = 0; k < sides; k++) {
               if (!woven || (i + k) % 2 == turn) {
                  for (int e = 0; e < 4; e++) {
                     use[n++] = (i + (e == 1 || e == 2 ? 1 : 0)) * (sides + 1) + k + (e == 0 || e == 1 ? 1 : 0);
                  }
               }
            }
         }

         this.put(ring, use, n, same, turn == 0 ? color : other, gloss, kind);
      }
   }

   static int mix(int a, int b, float t) {
      int out = 0;
      for (int s = 0; s <= 16; s += 8) {
         out |= Math.round((a >> s & 255) + ((b >> s & 255) - (a >> s & 255)) * t) << s;
      }

      return out;
   }

   void send(SubmitNodeCollector queue) {
      if (this.n == 0) {
         return;
      }

      int count = this.n;
      queue.submitCustomGeometry(new PoseStack(), RenderTypes.entityCutout(ScreenCanvas.WHITE), (entry, vc) -> {
         for (int i = 0; i < count; i++) {
            int o = i * 6;
            vc.addVertex(entry, this.v[o], this.v[o + 1], this.v[o + 2])
               .setColor(this.c[i * 2])
               .setUv(0.5F, 0.5F)
               .setOverlay(OverlayTexture.NO_OVERLAY)
               .setLight(this.c[i * 2 + 1])
               .setNormal(entry, this.v[o + 3], this.v[o + 4], this.v[o + 5]);
         }
      });
   }
}
