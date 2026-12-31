package dev.ossphone.render;

import java.util.ArrayList;
import java.util.List;

/**
 * A phone body built in code: squircle outline (continuous rounded corners), rounded edge profile,
 * glass front with an inset screen, raised camera bump with lenses on the back, and side buttons.
 *
 * Units are millimetres, centred on the phone, x right, y up, z out of the screen. The renderer scales it.
 * Proportions follow a 6.1" phone: 71.6 x 147.6 x 7.8 mm.
 */
public final class PhoneModel {
   public static final float WIDTH = 71.5F;
   public static final float HEIGHT = 146.7F;
   /** The button on the right: how far above the middle, and how long. */
   public static final float SIDE_AT = 27.0F;
   public static final float SIDE_LONG = 15.0F;
   public static final float THICK = 7.8F;
   static final float CORNER = 11.5F;
   static final float CORNER_POWER = 4.2F; // superellipse exponent: 2 = circle, higher = squarer, ~4 looks like iOS
   static final float EDGE_RADIUS = 2.4F;
   /** Black border between the glass edge and the lit screen. */
   public static final float BEZEL = 2.45F;
   /** The lit screen: size, centre and depth. Taken from the bundled model's screen when it loads. */
   public static float SCREEN_W = WIDTH - 2.0F * BEZEL;
   public static float SCREEN_H = HEIGHT - 2.0F * BEZEL;
   public static float SCREEN_CX = 0.0F;
   public static float SCREEN_CY = 0.0F;
   static float SCREEN_Z = THICK * 0.5F + 0.06F;
   private static final int CORNER_SEGMENTS = 14;

   public enum Part {
      FRAME,
      BACK,
      GLASS,
      BUMP,
      LENS_RING,
      LENS,
      FLASH,
      BUTTON
   }

   /** A quad (a triangle repeats its last vertex). Each vertex: x y z nx ny nz. */
   public record Face(Part part, float[] v) {
   }

   /** Screen fan: vertex x y z and texture u v. */
   public record ScreenVertex(float x, float y, float z, float u, float v) {
   }

   private final List<Face> faces = new ArrayList<>();
   private final List<ScreenVertex[]> screen = new ArrayList<>();

   /** Body triangles per part from the bundled model (x y z nx ny nz per vertex, 3 vertices each), or null. */
   private final float[][] meshes = new float[Part.values().length][];

   public PhoneModel() {
      boolean loaded = this.load();
      if (this.screen.isEmpty()) {
         this.buildScreen();
      }

      if (!loaded) {
         this.buildBody();
         this.buildCamera();
         this.buildButtons();
      }
   }

   /** Loads assets/ossphone/models/phone.bin (made by tools/glb2phone.py, tools/clean_back.py and tools/pack_phone.py). */
   private boolean load() {
      try (java.io.InputStream raw = PhoneModel.class.getResourceAsStream("/assets/ossphone/models/phone.bin")) {
         if (raw == null) {
            return false;
         }

         java.nio.ByteBuffer in = java.nio.ByteBuffer.wrap(raw.readAllBytes());
         if (in.getInt() != PACKED) {
            return false;
         }

         int parts = in.getInt();
         float unit = 1.0F / in.getFloat();
         for (int p = 0; p < parts; p++) {
            int id = in.getInt();
            int tris = in.getInt();
            int points = in.getInt();
            int against = in.getInt();
            float[][] at = new float[3][points];
            for (float[] axis : at) {
               int[] steps = halves(in, points);
               short now = 0;
               for (int i = 0; i < points; i++) {
                  now += (short)(steps[i] >>> 1 ^ -(steps[i] & 1));
                  axis[i] = now * unit;
               }
            }

            int[] corners = halves(in, tris * 3);
            float[] v = new float[tris * 18];
            for (int i = 0, seen = 0; i < corners.length; i++) {
               int q = corners[i] == 0 ? seen++ : seen - corners[i];
               for (int a = 0; a < 3; a++) {
                  v[i * 6 + a] = at[a][q];
               }
            }

            for (int t = 0; t < v.length; t += 18) {
               outward(v, t, 1.0F);
            }

            for (int i = 0; i < against; i++) {
               outward(v, in.getInt() * 18, -1.0F);
            }

            if (id == SCREEN_PART) {
               this.screenFromMesh(v);
            } else if (id >= 0 && id < this.meshes.length) {
               this.meshes[id] = v;
            }
         }

         this.smoothNormals();
         return true;
      } catch (java.io.IOException | RuntimeException var8) {
         return false;
      }
   }

   /** 16-bit numbers: all the high bytes, then all the low ones. */
   private static int[] halves(java.nio.ByteBuffer in, int n) {
      int[] out = new int[n];
      for (int i = 0; i < n; i++) {
         out[i] = (in.get() & 0xFF) << 8;
      }

      for (int i = 0; i < n; i++) {
         out[i] |= in.get() & 0xFF;
      }

      return out;
   }

   /** The normal of a triangle by its winding, or against it, for {@link #smoothNormals}. */
   private static void outward(float[] m, int t, float sign) {
      float ax = m[t + 6] - m[t], ay = m[t + 7] - m[t + 1], az = m[t + 8] - m[t + 2];
      float bx = m[t + 12] - m[t], by = m[t + 13] - m[t + 1], bz = m[t + 14] - m[t + 2];
      float nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
      float len = Math.max(1.0E-9F, (float)Math.sqrt(nx * nx + ny * ny + nz * nz)) * sign;
      for (int o = t; o < t + 18; o += 6) {
         m[o + 3] = nx / len;
         m[o + 4] = ny / len;
         m[o + 5] = nz / len;
      }
   }

   /** "OPH2" */
   private static final int PACKED = 0x4F504832;
   private static final int SCREEN_PART = 8;
   /** Faces meeting at less than this angle share a smooth normal; sharper edges stay crisp. */
   private static final float SMOOTH_COS = (float)Math.cos(Math.toRadians(48.0));

   /**
    * Recomputes vertex normals from the triangles around each point (across all parts), so the simplified
    * mesh's rounded corners shade smoothly instead of showing folds; a crease is kept where faces meet sharply.
    */
   private void smoothNormals() {
      java.util.Map<Long, java.util.List<float[]>> around = new java.util.HashMap<>();
      java.util.List<float[]> faceN = new java.util.ArrayList<>();

      for (float[] m : this.meshes) {
         if (m == null) {
            continue;
         }

         for (int t = 0; t < m.length; t += 18) {
            float ax = m[t + 6] - m[t], ay = m[t + 7] - m[t + 1], az = m[t + 8] - m[t + 2];
            float bx = m[t + 12] - m[t], by = m[t + 13] - m[t + 1], bz = m[t + 14] - m[t + 2];
            // Cross product: its length is twice the area, so big faces weigh more.
            float nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
            float len = (float)Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (len < 1.0E-9F) {
               faceN.add(null);
               continue;
            }

            // Keep the winding the file's own normals agree with.
            float gx = m[t + 3] + m[t + 9] + m[t + 15];
            float gy = m[t + 4] + m[t + 10] + m[t + 16];
            float gz = m[t + 5] + m[t + 11] + m[t + 17];
            if (nx * gx + ny * gy + nz * gz < 0.0F) {
               nx = -nx;
               ny = -ny;
               nz = -nz;
            }

            float[] f = new float[]{nx, ny, nz, nx / len, ny / len, nz / len};
            faceN.add(f);

            for (int k = 0; k < 3; k++) {
               around.computeIfAbsent(key(m, t + k * 6), q -> new java.util.ArrayList<>()).add(f);
            }
         }
      }

      int fi = 0;

      for (float[] m : this.meshes) {
         if (m == null) {
            continue;
         }

         for (int t = 0; t < m.length; t += 18) {
            float[] self = faceN.get(fi++);
            if (self == null) {
               continue;
            }

            for (int k = 0; k < 3; k++) {
               int o = t + k * 6;
               float sx = 0.0F, sy = 0.0F, sz = 0.0F;

               for (float[] f : around.get(key(m, o))) {
                  if (f[3] * self[3] + f[4] * self[4] + f[5] * self[5] >= SMOOTH_COS) {
                     sx += f[0];
                     sy += f[1];
                     sz += f[2];
                  }
               }

               float len = (float)Math.sqrt(sx * sx + sy * sy + sz * sz);
               if (len > 1.0E-9F) {
                  m[o + 3] = sx / len;
                  m[o + 4] = sy / len;
                  m[o + 5] = sz / len;
               }
            }
         }
      }
   }

   /** A vertex position rounded to 1/100 mm, as a map key. */
   private static long key(float[] m, int o) {
      long x = Math.round(m[o] * 100.0F) & 0x1FFFFF;
      long y = Math.round(m[o + 1] * 100.0F) & 0x1FFFFF;
      long z = Math.round(m[o + 2] * 100.0F) & 0x1FFFFF;
      return x << 42 | y << 21 | z;
   }

   /** Uses the model's own screen outline, so the picture fills the glass exactly up to the bezel. */
   private void screenFromMesh(float[] v) {
      float minX = Float.MAX_VALUE;
      float minY = Float.MAX_VALUE;
      float maxX = -Float.MAX_VALUE;
      float maxY = -Float.MAX_VALUE;
      float maxZ = -Float.MAX_VALUE;

      for (int i = 0; i < v.length; i += 6) {
         minX = Math.min(minX, v[i]);
         maxX = Math.max(maxX, v[i]);
         minY = Math.min(minY, v[i + 1]);
         maxY = Math.max(maxY, v[i + 1]);
         maxZ = Math.max(maxZ, v[i + 2]);
      }

      SCREEN_W = maxX - minX;
      SCREEN_H = maxY - minY;
      SCREEN_CX = (minX + maxX) * 0.5F;
      SCREEN_CY = (minY + maxY) * 0.5F;
      SCREEN_Z = maxZ + 0.05F;

      // The model's screen has a hole for its camera; the outline is convex (a rounded rectangle), so a
      // fan over its convex hull gives the full glass and the phone OS draws its own Dynamic Island.
      int n = v.length / 6;
      float[][] pts = new float[n][];

      for (int i = 0; i < n; i++) {
         pts[i] = new float[]{v[i * 6], v[i * 6 + 1]};
      }

      java.util.Arrays.sort(pts, (p, q) -> p[0] != q[0] ? Float.compare(p[0], q[0]) : Float.compare(p[1], q[1]));
      float[][] hull = new float[2 * n][];
      int k = 0;

      for (int i = 0; i < n; i++) {
         while (k >= 2 && cross(hull[k - 2], hull[k - 1], pts[i]) <= 0.0F) {
            k--;
         }

         hull[k++] = pts[i];
      }

      for (int i = n - 2, lower = k + 1; i >= 0; i--) {
         while (k >= lower && cross(hull[k - 2], hull[k - 1], pts[i]) <= 0.0F) {
            k--;
         }

         hull[k++] = pts[i];
      }

      float cx = SCREEN_CX;
      float cy = SCREEN_CY;
      final float x0 = minX;
      final float y1 = maxY;
      java.util.function.BiFunction<Float, Float, ScreenVertex> vert = (x, y) -> new ScreenVertex(x, y, SCREEN_Z, (x - x0) / SCREEN_W, (y1 - y) / SCREEN_H);

      for (int i = 0; i + 1 < k; i++) {
         this.screen.add(new ScreenVertex[]{vert.apply(cx, cy), vert.apply(hull[i][0], hull[i][1]), vert.apply(hull[i + 1][0], hull[i + 1][1])});
      }
   }

   private static float cross(float[] o, float[] a, float[] b) {
      return (a[0] - o[0]) * (b[1] - o[1]) - (a[1] - o[1]) * (b[0] - o[0]);
   }

   /** Triangles of the loaded body for a part, or null (then {@link #faces()} has the built body). */
   public float[] mesh(Part part) {
      return this.meshes[part.ordinal()];
   }

   public List<Face> faces() {
      return this.faces;
   }

   /** Triangles of the screen surface, each with 3 vertices. */
   public List<ScreenVertex[]> screenTriangles() {
      return this.screen;
   }

   // ------------------------------------------------------------------ outline

   /** Points around a squircle-cornered rectangle, counter-clockwise, with outward normals: x y nx ny. */
   static float[][] outline(float w, float h, float r, float power) {
      List<float[]> pts = new ArrayList<>();
      float hx = w * 0.5F - r;
      float hy = h * 0.5F - r;
      float[][] centers = new float[][]{{hx, hy}, {-hx, hy}, {-hx, -hy}, {hx, -hy}};

      for (int c = 0; c < 4; c++) {
         for (int i = 0; i <= CORNER_SEGMENTS; i++) {
            double t = (c + (double)i / CORNER_SEGMENTS) * Math.PI * 0.5;
            double ct = Math.cos(t);
            double st = Math.sin(t);
            double ex = 2.0 / power;
            double ux = Math.signum(ct) * Math.pow(Math.abs(ct), ex);
            double uy = Math.signum(st) * Math.pow(Math.abs(st), ex);
            // Normal of |x|^p + |y|^p = 1 is (sign x |x|^(p-1), sign y |y|^(p-1)).
            double nx = Math.signum(ux) * Math.pow(Math.abs(ux), power - 1.0);
            double ny = Math.signum(uy) * Math.pow(Math.abs(uy), power - 1.0);
            double nl = Math.hypot(nx, ny);
            if (nl < 1.0E-9) {
               nx = Math.cos(t);
               ny = Math.sin(t);
               nl = 1.0;
            }

            pts.add(new float[]{(float)(centers[c][0] + r * ux), (float)(centers[c][1] + r * uy), (float)(nx / nl), (float)(ny / nl)});
         }
      }

      return pts.toArray(new float[0][]);
   }

   // ------------------------------------------------------------------ body

   private void buildBody() {
      float[][] ring = outline(WIDTH, HEIGHT, CORNER, CORNER_POWER);
      int n = ring.length;
      float re = EDGE_RADIUS;
      float zc = THICK * 0.5F - re;
      // Edge profile, front rim to back rim: inset from the outline, z, normal xy weight, normal z.
      List<float[]> profile = new ArrayList<>();
      int arc = 6;

      for (int i = 0; i <= arc; i++) {
         double phi = Math.PI * 0.5 * (1.0 - (double)i / arc);
         profile.add(new float[]{(float)(re - re * Math.cos(phi)), (float)(zc + re * Math.sin(phi)), (float)Math.cos(phi), (float)Math.sin(phi)});
      }

      for (int i = 0; i <= arc; i++) {
         double phi = -Math.PI * 0.5 * i / arc;
         profile.add(new float[]{(float)(re - re * Math.cos(phi)), (float)(-zc + re * Math.sin(phi)), (float)Math.cos(phi), (float)Math.sin(phi)});
      }

      for (int k = 0; k + 1 < profile.size(); k++) {
         float[] a = profile.get(k);
         float[] b = profile.get(k + 1);
         // The front lip of the rim is glass, the rest is the metal frame.
         Part part = k < 2 ? Part.GLASS : Part.FRAME;

         for (int i = 0; i < n; i++) {
            float[] p = ring[i];
            float[] q = ring[(i + 1) % n];
            this.faces
               .add(new Face(part, new float[]{
                  p[0] - p[2] * a[0], p[1] - p[3] * a[0], a[1], p[2] * a[2], p[3] * a[2], a[3],
                  p[0] - p[2] * b[0], p[1] - p[3] * b[0], b[1], p[2] * b[2], p[3] * b[2], b[3],
                  q[0] - q[2] * b[0], q[1] - q[3] * b[0], b[1], q[2] * b[2], q[3] * b[2], b[3],
                  q[0] - q[2] * a[0], q[1] - q[3] * a[0], a[1], q[2] * a[2], q[3] * a[2], a[3]
               }));
         }
      }

      // Flat front (black glass) and back (frosted glass) inside the rounded rim.
      this.fan(ring, re, THICK * 0.5F, 1.0F, Part.GLASS);
      this.fan(ring, re, -THICK * 0.5F, -1.0F, Part.BACK);
   }

   /** Fills the outline inset by `inset` at height z, facing +z or -z. */
   private void fan(float[][] ring, float inset, float z, float facing, Part part) {
      int n = ring.length;

      for (int i = 0; i < n; i++) {
         float[] p = ring[i];
         float[] q = ring[(i + 1) % n];
         float px = p[0] - p[2] * inset;
         float py = p[1] - p[3] * inset;
         float qx = q[0] - q[2] * inset;
         float qy = q[1] - q[3] * inset;
         if (facing > 0.0F) {
            this.faces.add(new Face(part, new float[]{0, 0, z, 0, 0, 1, px, py, z, 0, 0, 1, qx, qy, z, 0, 0, 1, qx, qy, z, 0, 0, 1}));
         } else {
            this.faces.add(new Face(part, new float[]{0, 0, z, 0, 0, -1, qx, qy, z, 0, 0, -1, px, py, z, 0, 0, -1, px, py, z, 0, 0, -1}));
         }
      }
   }

   // ------------------------------------------------------------------ screen

   private void buildScreen() {
      float[][] ring = outline(SCREEN_W, SCREEN_H, CORNER - BEZEL, CORNER_POWER);
      int n = ring.length;
      ScreenVertex center = vertex(0.0F, 0.0F);

      for (int i = 0; i < n; i++) {
         float[] p = ring[i];
         float[] q = ring[(i + 1) % n];
         this.screen.add(new ScreenVertex[]{center, vertex(p[0], p[1]), vertex(q[0], q[1])});
      }
   }

   private static ScreenVertex vertex(float x, float y) {
      return new ScreenVertex(x, y, SCREEN_Z, x / SCREEN_W + 0.5F, 0.5F - y / SCREEN_H);
   }

   // ------------------------------------------------------------------ back camera

   private void buildCamera() {
      float back = -THICK * 0.5F;
      float size = 33.0F;
      float cx = -WIDTH * 0.5F + 5.0F + size * 0.5F;
      float cy = HEIGHT * 0.5F - 5.0F - size * 0.5F;
      float rise = 1.1F;
      this.extrudeOutline(outline(size, size, 9.0F, 4.0F), cx, cy, back, back - rise, Part.BUMP);
      float lensZ = back - rise;
      // Two lenses on a diagonal and a flash.
      this.lens(cx - 7.4F, cy + 7.4F, lensZ, 6.4F, 1.4F);
      this.lens(cx + 7.4F, cy - 7.4F, lensZ, 6.4F, 1.4F);
      this.disc(cx + 8.6F, cy + 8.6F, lensZ - 0.05F, 2.2F, -1.0F, Part.FLASH);
      this.disc(cx - 8.6F, cy - 8.6F, lensZ - 0.05F, 1.0F, -1.0F, Part.LENS);
   }

   /** Side walls and cap of a shape pushed out of the back between z0 and z1 (z1 further back). */
   private void extrudeOutline(float[][] ring, float cx, float cy, float z0, float z1, Part part) {
      int n = ring.length;

      for (int i = 0; i < n; i++) {
         float[] p = ring[i];
         float[] q = ring[(i + 1) % n];
         this.faces.add(new Face(part, new float[]{
            cx + p[0], cy + p[1], z0, p[2], p[3], 0,
            cx + q[0], cy + q[1], z0, q[2], q[3], 0,
            cx + q[0], cy + q[1], z1, q[2], q[3], 0,
            cx + p[0], cy + p[1], z1, p[2], p[3], 0
         }));
         this.faces.add(new Face(part, new float[]{
            cx, cy, z1, 0, 0, -1, cx + q[0], cy + q[1], z1, 0, 0, -1, cx + p[0], cy + p[1], z1, 0, 0, -1, cx + p[0], cy + p[1], z1, 0, 0, -1
         }));
      }
   }

   private void lens(float cx, float cy, float z, float r, float height) {
      float[][] ring = outline(r * 2.0F, r * 2.0F, r, 2.0F);
      this.extrudeOutline(ring, cx, cy, z, z - height, Part.LENS_RING);
      this.disc(cx, cy, z - height - 0.02F, r * 0.72F, -1.0F, Part.LENS);
   }

   private void disc(float cx, float cy, float z, float r, float facing, Part part) {
      float[][] ring = outline(r * 2.0F, r * 2.0F, r, 2.0F);
      int n = ring.length;

      for (int i = 0; i < n; i++) {
         float[] p = ring[i];
         float[] q = ring[(i + 1) % n];
         float[] a = facing > 0.0F ? p : q;
         float[] b = facing > 0.0F ? q : p;
         this.faces.add(new Face(part, new float[]{
            cx, cy, z, 0, 0, facing, cx + a[0], cy + a[1], z, 0, 0, facing, cx + b[0], cy + b[1], z, 0, 0, facing, cx + b[0], cy + b[1], z, 0, 0, facing
         }));
      }
   }

   // ------------------------------------------------------------------ buttons

   private void buildButtons() {
      float side = WIDTH * 0.5F;
      // Right: side button. Left: action button and volume up / down. Centres measured from the middle.
      this.button(side, SIDE_AT, SIDE_LONG, 1.0F);
      this.button(-side, 44.0F, 6.5F, -1.0F);
      this.button(-side, 31.0F, 10.5F, -1.0F);
      this.button(-side, 18.0F, 10.5F, -1.0F);
   }

   private void button(float x, float y, float length, float dir) {
      float out = 0.75F;
      float depth = 2.6F;
      float x0 = x - dir * 0.6F;
      float x1 = x + dir * out;
      float y0 = y - length * 0.5F;
      float y1 = y + length * 0.5F;
      this.box(Math.min(x0, x1), y0, -depth * 0.5F, Math.max(x0, x1), y1, depth * 0.5F, Part.BUTTON);
   }

   private void box(float x0, float y0, float z0, float x1, float y1, float z1, Part part) {
      this.quad(part, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1, 1, 0, 0);
      this.quad(part, x0, y0, z1, x0, y1, z1, x0, y1, z0, x0, y0, z0, -1, 0, 0);
      this.quad(part, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, 0, 1, 0);
      this.quad(part, x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1, 0, -1, 0);
      this.quad(part, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, 0, 0, 1);
      this.quad(part, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, 0, 0, -1);
   }

   private void quad(Part part, float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz, float dx, float dy, float dz, float nx, float ny, float nz) {
      this.faces.add(new Face(part, new float[]{ax, ay, az, nx, ny, nz, bx, by, bz, nx, ny, nz, cx, cy, cz, nx, ny, nz, dx, dy, dz, nx, ny, nz}));
   }
}
