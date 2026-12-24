package dev.ossphone.cases;

import java.util.ArrayList;
import java.util.List;

/**
 * The shapes of the case and the beads, made in code. Millimetres, centred on the phone: x right, y up, z out of the
 * screen, the same as render/PhoneModel.
 */
public final class Shapes {
   // The phone's outline: half its width and height, the corners' radius and how square they are.
   static final double PW = 35.55;
   static final double PH = 73.3;
   private static final double PR = 13.0;
   private static final double PP = 2.6;
   static final double GAP = 0.2;
   static final double THICK = 0.95;
   static final double BACK = 4.75;
   private static final double FRONT = 4.25;
   private static final double ROUND = 1.15;
   static final double BUMP = 0.75;
   // The opening for the camera and the rim round it.
   private static final double HX0 = 3.7;
   private static final double HX1 = 32.7;
   private static final double HY0 = 41.7;
   private static final double HY1 = 70.5;
   private static final double HR = 7.8;
   private static final double RIM = 1.05;
   // The eye for the strap.
   static final double EYE_HOLE = 1.3;
   static final double EYE_RIM = 2.45;
   private static final double EYE_OUT = 2.15;
   private static final double EYE_ROOT = 4.6;

   /** Corners with normals, what each is made of (0 to 7: PhoneModel.Part; 8: the case), and how much of it is a bumper's corner. */
   public record Solid(float[] p, float[] n, byte[] m, float[] w, int[] i) {
      public int corners() {
         return this.m.length;
      }
   }

   private Shapes() {
   }

   static double[] norm(double x, double y, double z) {
      double l = Math.sqrt(x * x + y * y + z * z);
      return l < 1.0E-12 ? new double[]{0, 0, 1} : new double[]{x / l, y / l, z / l};
   }

   private static double smooth(double a, double b, double x) {
      double t = Math.max(0.0, Math.min(1.0, (x - a) / (b - a)));
      return t * t * (3.0 - 2.0 * t);
   }

   private static double pow(double c, double p) {
      return Math.signum(c) * Math.pow(Math.abs(c), p);
   }

   /** Going round to the left as seen from the front: x, y, the way out, and 1 at the corners to 0 along the edges. */
   static List<double[]> outline(double hw, double hh, double r, double p, int tall, int wide, int seg) {
      List<double[]> o = new ArrayList<>();
      double cx = hw - r;
      double cy = hh - r;
      double[][] c = {{cx, cy}, {-cx, cy}, {-cx, -cy}, {cx, -cy}};
      for (int k = 0; k < 4; k++) {
         for (int i = 0; i <= seg; i++) {
            double t = (k + (double)i / seg) * Math.PI / 2.0;
            double ux = pow(clean(Math.cos(t)), 2.0 / p);
            double uy = pow(clean(Math.sin(t)), 2.0 / p);
            double[] n = norm(pow(ux, p - 1.0), pow(uy, p - 1.0), 0.0);
            o.add(new double[]{c[k][0] + r * ux, c[k][1] + r * uy, n[0], n[1], 1.0});
         }

         double[] a = o.get(o.size() - 1);
         boolean up = k == 1 || k == 3;
         int steps = up ? tall : wide;
         double ex = up ? a[0] : -a[0];
         double ey = up ? -a[1] : a[1];
         for (int i = 1; i < steps; i++) {
            double t = (double)i / steps;
            double d = Math.min(t, 1.0 - t) * (up ? 2.0 * cy : 2.0 * cx);
            o.add(new double[]{a[0] + (ex - a[0]) * t, a[1] + (ey - a[1]) * t, a[2], a[3], 1.0 - smooth(5.0, 9.0, d)});
         }
      }

      return o;
   }

   private static double clean(double v) {
      return Math.abs(v) < 1.0E-12 ? 0.0 : v;
   }

   static List<double[]> phoneOutline(double out) {
      return outline(PW + out, PH + out, PR, PP, 2, 2, 12);
   }

   static List<double[]> rounded(double x0, double x1, double y0, double y1, double r) {
      List<double[]> o = new ArrayList<>();
      double[][] c = {{x1 - r, y1 - r}, {x0 + r, y1 - r}, {x0 + r, y0 + r}, {x1 - r, y0 + r}};
      int seg = 6;
      for (int k = 0; k < 4; k++) {
         for (int i = 0; i <= seg; i++) {
            double t = (k + (double)i / seg) * Math.PI / 2.0;
            o.add(new double[]{c[k][0] + r * Math.cos(t), c[k][1] + r * Math.sin(t)});
         }
      }

      return o;
   }

   /** The camera's opening, so much wider. */
   static List<double[]> opening(double by) {
      return rounded(HX0 - by, HX1 + by, HY0 - by, HY1 + by, HR + by);
   }

   static double caseEdge() {
      return GAP + THICK;
   }

   private static final class Builder {
      private final List<double[]> v = new ArrayList<>();
      private final List<int[]> t = new ArrayList<>();

      int add(double x, double y, double z, double[] n, double w) {
         this.v.add(new double[]{x, y, z, n[0], n[1], n[2], w});
         return this.v.size() - 1;
      }

      void tri(int a, int b, int c) {
         this.t.add(new int[]{a, b, c});
      }

      /** Rows of points round a closed ring; the normals come from the neighbours. */
      void grid(List<double[][]> rows, double[] weight, boolean flip) {
         int r = rows.size();
         int n = rows.get(0).length;
         int base = this.v.size();
         for (int i = 0; i < r; i++) {
            for (int k = 0; k < n; k++) {
               double[] a = rows.get(i)[(k + 1) % n];
               double[] b = rows.get(i)[(k + n - 1) % n];
               double[] c = rows.get(Math.min(r - 1, i + 1))[k];
               double[] d = rows.get(Math.max(0, i - 1))[k];
               double ux = a[0] - b[0], uy = a[1] - b[1], uz = a[2] - b[2];
               double wx = c[0] - d[0], wy = c[1] - d[1], wz = c[2] - d[2];
               double s = flip ? -1.0 : 1.0;
               double[] q = rows.get(i)[k];
               this.add(q[0], q[1], q[2], norm(s * (uy * wz - uz * wy), s * (uz * wx - ux * wz), s * (ux * wy - uy * wx)), weight == null ? 0.0 : weight[k]);
            }
         }

         for (int i = 0; i + 1 < r; i++) {
            for (int k = 0; k < n; k++) {
               int k2 = (k + 1) % n;
               int a = base + i * n + k;
               int b = base + i * n + k2;
               int c = base + (i + 1) * n + k2;
               int d = base + (i + 1) * n + k;
               if (flip) {
                  this.tri(a, c, b);
                  this.tri(a, d, c);
               } else {
                  this.tri(a, b, c);
                  this.tri(a, c, d);
               }
            }
         }
      }

      Solid done(int material) {
         int n = this.v.size();
         float[] p = new float[n * 3];
         float[] q = new float[n * 3];
         float[] w = new float[n];
         byte[] m = new byte[n];
         java.util.Arrays.fill(m, (byte)material);
         for (int i = 0; i < n; i++) {
            double[] a = this.v.get(i);
            for (int k = 0; k < 3; k++) {
               p[i * 3 + k] = (float)a[k];
               q[i * 3 + k] = (float)a[k + 3];
            }

            w[i] = (float)a[6];
         }

         int[] ix = new int[this.t.size() * 3];
         for (int i = 0; i < this.t.size(); i++) {
            System.arraycopy(this.t.get(i), 0, ix, i * 3, 3);
         }

         return new Solid(p, q, m, w, ix);
      }
   }

   private interface Row {
      double at(double out, double corner);
   }

   private static double[][] row(List<double[]> ring, boolean bumper, Row out, Row z) {
      double[][] o = new double[ring.size()][];
      for (int k = 0; k < o.length; k++) {
         double[] p = ring.get(k);
         double w = bumper ? p[4] : 0.0;
         double d = out.at(THICK + BUMP * w, w);
         o[k] = new double[]{p[0] + p[2] * d, p[1] + p[3] * d, z.at(0.0, w)};
      }

      return o;
   }

   /** @param loop the corner with the eye: 1 right as seen from the back, 0 without one */
   static Solid shell(boolean bumper, int loop) {
      Builder m = new Builder();
      List<double[]> ring = outline(PW + GAP, PH + GAP, PR, PP, 18, 10, 11);
      int n = ring.size();
      double r = ROUND;
      double zb = -BACK;
      double q = 0.6;
      List<double[][]> rows = new ArrayList<>();
      rows.add(row(ring, bumper, (o, w) -> -0.7, (o, w) -> 3.95));
      rows.add(row(ring, bumper, (o, w) -> -0.62, (o, w) -> FRONT + w * 0.25 - 0.08));
      rows.add(row(ring, bumper, (o, w) -> -0.45, (o, w) -> FRONT + w * 0.25));
      for (int a : new int[]{90, 45, 0}) {
         double c = Math.cos(Math.toRadians(a));
         double s = Math.sin(Math.toRadians(a));
         rows.add(row(ring, bumper, (o, w) -> o - q + q * c, (o, w) -> FRONT + w * 0.25 - q + q * s));
      }

      if (bumper) {
         for (double[] g : new double[][]{{2.1, 0}, {1.6, 1}, {-1.1, 1}, {-1.6, 0}}) {
            rows.add(row(ring, true, (o, w) -> o - w * g[1] * 0.25, (o, w) -> g[0]));
         }
      }

      for (int a : new int[]{0, 30, 60, 90}) {
         double c = Math.cos(Math.toRadians(a));
         double s = Math.sin(Math.toRadians(a));
         rows.add(row(ring, bumper, (o, w) -> o - r + r * c, (o, w) -> zb + r - r * s));
      }

      // The corners of a bumper come back in to the plain outline, so that the flat back is the same for both.
      double[][] flat = row(ring, bumper, (o, w) -> THICK - r, (o, w) -> zb);
      if (bumper) {
         rows.add(flat);
      }

      double[] weight = new double[n];
      for (int k = 0; k < n; k++) {
         weight[k] = bumper ? smooth(0.25, 0.6, ring.get(k)[4]) : 0.0;
      }

      m.grid(rows, weight, true);
      back(m, flat, opening(RIM), zb);
      // Round the camera it stands a hair above the lenses.
      List<double[][]> hole = new ArrayList<>();
      for (double[] h : new double[][]{{0, -4}, {0, zb - 0.55}, {0.18, zb - 0.8}, {0.6, zb - 0.8}, {0.85, zb - 0.6}, {RIM, zb}}) {
         hole.add(opening(h[0]).stream().map(p -> new double[]{p[0], p[1], h[1]}).toArray(double[][]::new));
      }

      m.grid(hole, null, false);
      double px = PW + GAP + THICK;
      button(m, px, 24.2, 10.6);
      button(m, -px, 34.6, 8.2);
      if (loop != 0) {
         eye(m, bumper, loop);
      }

      return m.done(8);
   }

   /** The flat back: round the camera a ring of triangles, below it a ladder, so that none is long and thin. */
   private static void back(Builder m, double[][] flat, List<double[]> hole, double z) {
      int n = flat.length;
      double low = hole.stream().mapToDouble(p -> p[1]).min().orElse(0.0) - 1.0;
      double cut = -1.0E9;
      for (double[] p : flat) {
         if (p[1] < low) {
            cut = Math.max(cut, p[1]);
         }
      }

      cut += 1.0E-4;
      int st = 0;
      while (!(flat[st][1] <= cut && flat[(st + n - 1) % n][1] > cut)) {
         st++;
      }

      List<double[]> below = new ArrayList<>();
      for (int k = 0; flat[(st + k) % n][1] <= cut; k++) {
         below.add(flat[(st + k) % n]);
      }

      double[] a0 = below.get(0);
      double[] a1 = below.get(below.size() - 1);
      List<double[]> top = new ArrayList<>();
      for (int k = 0; k <= 12; k++) {
         top.add(new double[]{a0[0] + (a1[0] - a0[0]) * k / 12.0, a0[1], z});
      }

      List<double[]> up = new ArrayList<>();
      for (int k = below.size(); k < n; k++) {
         up.add(flat[(st + k) % n]);
      }

      up.addAll(top);
      between(m, up, hole, z);
      double[] out = {0, 0, -1};
      int[] ix = below.stream().mapToInt(p -> m.add(p[0], p[1], z, out, 0)).toArray();
      int[] it = top.stream().mapToInt(p -> m.add(p[0], p[1], z, out, 0)).toArray();
      int e0 = ix[1];
      int e1 = ix[ix.length - 2];
      for (int k = 0; k < 12; k++) {
         m.tri(it[k], it[k + 1], k < 6 ? e0 : e1);
      }

      m.tri(it[6], e1, e0);
      for (int a = 1, b = ix.length - 2; a + 1 < b; a++, b--) {
         m.tri(ix[a], ix[b], ix[a + 1]);
         if (a + 1 < b - 1) {
            m.tri(ix[a + 1], ix[b], ix[b - 1]);
         }
      }
   }

   private static List<double[]> byAngle(List<double[]> ring, double cx, double cy) {
      List<double[]> q = new ArrayList<>();
      int s = 0;
      for (int i = 0; i < ring.size(); i++) {
         double[] p = ring.get(i);
         q.add(new double[]{p[0], p[1], Math.atan2(p[1] - cy, p[0] - cx)});
         if (q.get(i)[2] < q.get(s)[2]) {
            s = i;
         }
      }

      java.util.Collections.rotate(q, -s);
      return q;
   }

   private static double angle(List<double[]> l, int k) {
      return l.get(k % l.size())[2] + (k >= l.size() ? 2.0 * Math.PI : 0.0);
   }

   private static void between(Builder m, List<double[]> outer, List<double[]> hole, double z) {
      double cx = hole.stream().mapToDouble(p -> p[0]).average().orElse(0.0);
      double cy = hole.stream().mapToDouble(p -> p[1]).average().orElse(0.0);
      List<double[]> a = byAngle(outer, cx, cy);
      List<double[]> b = byAngle(hole, cx, cy);
      double[] out = {0, 0, -1};
      int[] ia = a.stream().mapToInt(p -> m.add(p[0], p[1], z, out, 0)).toArray();
      int[] ib = b.stream().mapToInt(p -> m.add(p[0], p[1], z, out, 0)).toArray();
      int la = ia.length;
      int lb = ib.length;
      int i = 0;
      int j = 0;
      while (i < la || j < lb) {
         if (j >= lb || i < la && angle(a, i + 1) <= angle(b, j + 1)) {
            m.tri(ia[i % la], ib[j % lb], ia[(i + 1) % la]);
            i++;
         } else {
            m.tri(ia[i % la], ib[j % lb], ib[(j + 1) % lb]);
            j++;
         }
      }
   }

   /** A soft cover over a side button. */
   private static void button(Builder m, double x, double y, double high) {
      Solid b = ball(5.0, 10, 6);
      int base = m.v.size();
      for (int k = 0; k < b.corners(); k++) {
         float[] p = b.p();
         float[] n = b.n();
         m.add(x + p[k * 3] * 0.5, y + p[k * 3 + 1] * high, p[k * 3 + 2] * 1.5, norm(n[k * 3] / 0.5, n[k * 3 + 1] / high * 3.0, n[k * 3 + 2] / 1.5), 0);
      }

      for (int k = 0; k < b.i().length; k += 3) {
         m.tri(base + b.i()[k], base + b.i()[k + 1], base + b.i()[k + 2]);
      }
   }

   /** The middle of the eye, and the way the strap pulls it. */
   record Eye(double[] at, double[] pull) {
   }

   static Eye eyeAt(boolean bumper, int loop) {
      double e = GAP + THICK + (bumper ? BUMP : 0.0);
      double k = Math.pow(0.5, 1.0 / PP);
      double half = Math.sqrt(0.5);
      double o = (e + EYE_OUT) * half;
      return new Eye(new double[]{-loop * (PW - PR + PR * k + o), -(PH - PR + PR * k + o), -0.5}, new double[]{-loop * half, -half, 0.0});
   }

   /** The corner itself drawn out into a small tab with a hole, as if moulded in one piece. */
   private static void eye(Builder m, boolean bumper, int loop) {
      Eye at = eyeAt(bumper, loop);
      double[] n = at.pull();
      double[] t = {-n[1], n[0]};
      double s = EYE_OUT + 0.35;
      List<double[]> p = new ArrayList<>();
      int arc = 12;
      int side = 6;
      for (int i = 0; i <= arc; i++) {
         double a = -Math.PI / 2.0 + Math.PI * i / arc;
         p.add(new double[]{Math.cos(a) * EYE_RIM, Math.sin(a) * EYE_RIM});
      }

      for (int i = 1; i <= side; i++) {
         double u = (double)i / side;
         p.add(new double[]{-deep(u, wide(u), s), wide(u)});
      }

      for (int i = 1; i < 6; i++) {
         double x = EYE_ROOT * (1.0 - i / 3.0);
         p.add(new double[]{-deep(1.0, x, s), x});
      }

      for (int i = side; i >= 1; i--) {
         double u = (double)i / side;
         p.add(new double[]{-deep(u, wide(u), s), -wide(u)});
      }

      double r = 0.5;
      List<double[]> sect = new ArrayList<>();
      for (int half = 0; half < 4; half++) {
         double end = half == 1 || half == 2 ? 1 : 0;
         double up = half < 2 ? 1 : -1;
         for (int i = 0; i < 3; i++) {
            double a = Math.toRadians(half % 2 == 0 ? i * 45 : 90 - i * 45);
            sect.add(new double[]{end, r - r * Math.cos(a), up, r - r * Math.sin(a)});
         }
      }

      sect.add(sect.get(0));
      List<double[][]> rows = new ArrayList<>();
      double[] weight = new double[p.size()];
      java.util.Arrays.fill(weight, bumper ? 1.0 : 0.0);
      for (double[] c : sect) {
         rows.add(p.stream().map(q -> {
            double l = Math.hypot(q[0], q[1]);
            double d = c[0] > 0 ? l - c[1] : EYE_HOLE + c[1];
            double z = Math.min(1.0, Math.max(0.0, -q[0]) / s);
            double h = 1.05 + 0.45 * z * z;
            double a = q[0] / l * d;
            double b = q[1] / l * d;
            return new double[]{at.at()[0] + n[0] * a + t[0] * b, at.at()[1] + n[1] * a + t[1] * b, at.at()[2] + c[2] * (h - c[3])};
         }).toArray(double[][]::new));
      }

      m.grid(rows, weight, true);
   }

   private static double wide(double u) {
      return EYE_RIM + (EYE_ROOT - EYE_RIM) * u * u * (1.6 - 0.6 * u);
   }

   private static double deep(double u, double x, double s) {
      return u * (s + Math.max(0.0, x * x - 6.0) / 26.0);
   }

   // ------------------------------------------------------------ beads, one across

   /** From an egg (2) to nearly a cube (7). */
   static Solid ball(double p, int seg, int rings) {
      Builder m = new Builder();
      for (int r = 0; r <= rings; r++) {
         double a = -Math.PI / 2.0 + Math.PI * r / rings;
         for (int s = 0; s <= seg; s++) {
            double b = 2.0 * Math.PI * s / seg;
            double c = pow(clean(Math.cos(a)), 2.0 / p);
            double x = c * pow(clean(Math.cos(b)), 2.0 / p);
            double z = c * pow(clean(Math.sin(b)), 2.0 / p);
            double y = pow(clean(Math.sin(a)), 2.0 / p);
            m.add(x, y, z, norm(pow(x, p - 1.0), pow(y, p - 1.0), pow(z, p - 1.0)), 0);
         }
      }

      for (int r = 0; r < rings; r++) {
         for (int s = 0; s < seg; s++) {
            int a = r * (seg + 1) + s;
            int c = a + seg + 1;
            m.tri(a, c, a + 1);
            m.tri(a + 1, c, c + 1);
         }
      }

      return m.done(0);
   }

   static Solid cord() {
      Builder m = new Builder();
      int seg = 6;
      for (int s = 0; s <= seg; s++) {
         double a = 2.0 * Math.PI * s / seg;
         double[] n = {Math.cos(a), 0, Math.sin(a)};
         m.add(n[0], -1, n[2], n, 0);
         m.add(n[0], 1, n[2], n, 0);
      }

      for (int s = 0; s < seg; s++) {
         int a = s * 2;
         m.tri(a, a + 1, a + 2);
         m.tri(a + 2, a + 1, a + 3);
      }

      return m.done(0);
   }

   /** A flat shape with soft rims that looks along z. */
   static Solid flat(double[][] ring, double deep) {
      Builder m = new Builder();
      int n = ring.length;
      int a = layer(m, ring, 1, deep * 0.55, 0);
      int b = layer(m, ring, 1, -deep * 0.55, 0);
      int f = layer(m, ring, 0.8, deep, 1);
      int g = layer(m, ring, 0.8, -deep, -1);
      int f2 = layer(m, ring, 0.8, deep, 0);
      int g2 = layer(m, ring, 0.8, -deep, 0);
      int cf = m.add(0, 0, deep * 1.15, new double[]{0, 0, 1}, 0);
      int cg = m.add(0, 0, -deep * 1.15, new double[]{0, 0, -1}, 0);
      for (int k = 0; k < n; k++) {
         int j = (k + 1) % n;
         m.tri(f2 + k, a + k, a + j);
         m.tri(f2 + k, a + j, f2 + j);
         m.tri(a + k, b + k, b + j);
         m.tri(a + k, b + j, a + j);
         m.tri(b + k, g2 + k, g2 + j);
         m.tri(b + k, g2 + j, b + j);
         m.tri(cf, f + k, f + j);
         m.tri(cg, g + j, g + k);
      }

      return m.done(0);
   }

   private static int layer(Builder m, double[][] ring, double s, double z, int way) {
      int base = m.v.size();
      int n = ring.length;
      for (int k = 0; k < n; k++) {
         double[] a = ring[(k + n - 1) % n];
         double[] c = ring[(k + 1) % n];
         m.add(ring[k][0] * s, ring[k][1] * s, z, way != 0 ? new double[]{0, 0, way} : norm(c[1] - a[1], a[0] - c[0], z * 1.2), 0);
      }

      return base;
   }

   private interface Polar {
      double at(double angle);
   }

   private static double[][] polar(int n, Polar f) {
      double[][] o = new double[n][];
      for (int k = 0; k < n; k++) {
         double a = 2.0 * Math.PI * k / n;
         o[k] = new double[]{Math.cos(a) * f.at(a), Math.sin(a) * f.at(a)};
      }

      return o;
   }

   /** The outline of a flat bead, or null for one that is round all over. */
   static double[][] ring(String shape) {
      return switch (shape) {
         case "coin" -> polar(20, a -> 1.0);
         case "flower" -> polar(30, a -> 0.8 + 0.22 * Math.cos(5.0 * (a - Math.PI / 2.0)));
         case "clover" -> polar(32, a -> 0.5 + 0.54 * Math.pow(Math.abs(Math.cos(2.0 * (a - Math.PI / 4.0))), 0.55));
         case "cat" -> polar(36, a -> {
            double t = Math.toDegrees(Math.abs(a - Math.PI / 2.0));
            return 0.88 + 0.42 * Math.max(0.0, 1.0 - Math.abs(t - 39.0) / 17.0);
         });
         case "bow" -> new double[][]{{.2, -.24}, {.95, -.7}, {1.12, -.52}, {1.16, 0}, {1.12, .52}, {.95, .7}, {.2, .24}, {-.2, .24}, {-.95, .7}, {-1.12, .52}, {-1.16, 0}, {-1.12, -.52}, {-.95, -.7}, {-.2, -.24}};
         case "star" -> {
            double[][] o = new double[10][];
            for (int k = 0; k < 10; k++) {
               double a = Math.PI / 2.0 + k * Math.PI / 5.0;
               double r = k % 2 == 1 ? 0.56 : 1.12;
               o[k] = new double[]{Math.cos(a) * r, Math.sin(a) * r};
            }

            yield o;
         }
         case "heart" -> {
            double[][] o = new double[24][];
            for (int k = 0; k < 24; k++) {
               double t = -k / 24.0 * 2.0 * Math.PI;
               o[k] = new double[]{Math.pow(Math.sin(t), 3) * 1.05, (13 * Math.cos(t) - 5 * Math.cos(2 * t) - 2 * Math.cos(3 * t) - Math.cos(4 * t)) / 15.5 + 0.1};
            }

            yield o;
         }
         default -> null;
      };
   }

   /** How thick a flat bead is, half. */
   static double deep(String shape) {
      return switch (shape) {
         case "coin", "star", "bow" -> 0.42;
         default -> 0.45;
      };
   }

   static Solid bead(String shape) {
      double[][] ring = ring(shape);
      if (ring != null) {
         return flat(ring, deep(shape));
      }

      return switch (shape) {
         case "cube" -> ball(7.0, 16, 8);
         case "disc" -> ball(3.2, 12, 4);
         case "gem" -> ball(1.25, 8, 6);
         case "cord" -> cord();
         default -> ball(2.0, 12, 8);
      };
   }
}
