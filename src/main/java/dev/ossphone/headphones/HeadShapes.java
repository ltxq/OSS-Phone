package dev.ossphone.headphones;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The pieces headphones are made of, four corners at a time. Turned pieces lie along the x axis, which points away from
 * the head. Each comes in several finenesses: close up, on the player's body, and from further away.
 */
public final class HeadShapes {
   /** For each corner x y z, the way the surface looks, and where it is on its picture. */
   public static final int STEP = 8;
   private static final double TAU = Math.PI * 2.0;
   public static final float RY = 2.45F;
   public static final float RZ = 2.15F;
   /** How square the cups of the wireless ones are: 2 is an ellipse. */
   public static final double SQUARE = 2.2;
   /** Where the band goes into them, out from the head. */
   public static final float ARM = 1.0F;
   /** How far out their plates are in the middle. */
   public static final float DEEP = 1.69F;
   public static final float FACE = 0.86F;
   static final double[] SCREWS = {20, 145, 270};
   private static final double DISC = 1.5;
   private static final HeadShapes[] ALL = new HeadShapes[3];

   public final float[] tip;
   public final float[] shell;
   public final float[] cap;
   public final float[] stem;
   public final float[] end;
   public final float[] pill;
   public final float[] cushion;
   public final float[] cup;
   public final float[] groove;
   public final float[] lid;
   public final float[] foam;
   public final float[] milled;
   public final float[] face;
   public final float[] edge;
   public final float[] sink;
   public final float[] screw;
   public final float[] dot;
   public final float[] barrel;
   public final float[] boss;
   public final float[] bracket;
   public final float[] arm;
   public final float[] wire;
   public final float[] paddle;
   public final float[] key;
   public final float[] bead;
   public final float[] tongue;
   public final float[] plug;
   public final float[] port;
   private final int level;

   /** @param level 0 close up, 1 on the player's body, 2 far away */
   public static HeadShapes get(int level) {
      HeadShapes s = ALL[level];
      if (s == null) {
         s = ALL[level] = new HeadShapes(level);
      }

      return s;
   }

   private int seg(int most) {
      return this.level == 0 ? most : Math.max(5, Math.round(most * (this.level == 1 ? 0.45F : 0.22F)));
   }

   private HeadShapes(int level) {
      this.level = level;
      int soft = level == 0 ? 4 : level == 1 ? 2 : 1;
      this.tip = lathe(new double[][]{{-0.5, 0}, {-0.5, 0.16}, {-0.42, 0.25}, {-0.1, 0.35}, {-0.02, 0.33}, {0, 0.2}, {0.1, 0.2}}, this.seg(22));
      this.shell = lathe(new double[][]{{0.02, 0.2}, {0.03, 0.29}, {0.1, 0.38}, {0.22, 0.43}, {0.36, 0.43}, {0.48, 0.39}, {0.56, 0.31}}, this.seg(24));
      this.cap = lathe(new double[][]{{0.55, 0.31}, {0.6, 0.3}, {0.62, 0.26}, {0.6, 0.23}, {0.63, 0.12}, {0.64, 0}}, this.seg(22));
      this.stem = lathe(round(0, 0.8, 0.13, 0.09, soft), this.seg(14));
      this.end = lathe(new double[][]{{0, 0.095}, {0.32, 0.068}, {0.32, 0}}, this.seg(12));
      this.pill = lathe(round(-0.5, 0.5, 0.5, 0.5, soft + 1), this.seg(18));
      this.bead = lathe(round(-0.5, 0.5, 0.5, 0.3, soft + 1), this.seg(24));
      this.key = this.pill;
      // The wireless ones: a thick cushion, the housing, a fine groove, and one smooth plate with a soft edge.
      this.cushion = this.pillow(new double[][]{{0, 0.55}, {0.03, 0.7}, {0.13, 0.85}, {0.32, 0.945}, {0.52, 0.965}, {0.66, 0.92}, {0.72, 0.84}});
      this.cup = this.pillow(new double[][]{{0.7, 0.85}, {0.73, 0.94}, {0.82, 0.985}, {0.98, 0.995}, {1.14, 0.985}, {1.24, 0.955}, {1.28, 0.92}});
      this.groove = this.pillow(new double[][]{{1.28, 0.925}, {1.255, 0.91}, {1.25, 0.885}, {1.28, 0.865}});
      this.lid = this.pillow(new double[][]{{1.27, 0.875}, {1.36, 0.872}, {1.47, 0.84}, {1.56, 0.765}, {1.62, 0.64}, {1.665, 0.42}, {1.685, 0.2}, {DEEP, 0}});
      this.foam = lathe(new double[][]{{0.02, 1.12}, {0.07, 1.24}, {0.18, 1.3}, {0.3, 1.3}, {0.38, 1.22}}, this.seg(48));
      this.milled = milled(level == 0 ? 96 : level == 1 ? 36 : 14);
      List<float[]> f = new ArrayList<>();
      List<float[]> e = new ArrayList<>();
      disc(f, e, level == 0 ? 4 : level == 1 ? 10 : 24);
      this.face = join(f);
      this.edge = join(e);
      this.sink = lathe(new double[][]{{0.003, 0.185}, {0.003, 0}}, this.seg(24));
      this.screw = lathe(new double[][]{{0, 0.13}, {0.03, 0.125}, {0.06, 0.09}, {0.066, 0}}, this.seg(20));
      this.dot = lathe(new double[][]{{0.068, 0.052}, {0.068, 0}}, 6);
      this.barrel = lathe(new double[][]{{-0.94, 0}, {-0.92, 0.07}, {-0.86, 0.105}, {-0.8, 0.105}, {-0.8, 0.17}, {-0.74, 0.225}, {-0.66, 0.24}, {0.26, 0.24}, {0.28, 0.2}, {0.33, 0.2}, {0.35, 0.24}, {0.72, 0.24}, {0.8, 0.2}, {0.8, 0}}, this.seg(24));
      this.boss = lathe(new double[][]{{0, 0.17}, {0.05, 0.17}, {0.08, 0.14}, {0.08, 0}}, this.seg(20));
      this.bracket = box(-0.11, -0.17, 0, 0.11, 0.17, 0.62);
      this.tongue = flat(level == 0 ? 24 : level == 1 ? 12 : 8, 1, 0.142, 0.045, 0.012, 0.2, -0.1);
      this.plug = flat(level == 0 ? 32 : level == 1 ? 16 : 8, soft + 1, 0.2, 0.085, 0.04, -0.04, -0.68);
      this.port = box(-0.155, -0.056, -2.504, 0.155, 0.056, -2.49);
      int n = level == 0 ? 40 : level == 1 ? 18 : 8;
      int around = level == 0 ? 10 : level == 1 ? 6 : 4;
      this.arm = strip(new double[][]{{50, 2.16, 0.6}, {64, 2.02, 0.52}, {90, 1.82, 0.42}, {118, 1.73, 0.34}, {142, 1.68, 0.3}, {156, 1.66, 0.3}}, v -> mix(0.16, 0.11, v) * ends(v, 0.03), v -> mix(0.17, 0.1, smooth(0, 0.6, v)) * ends(v, 0.03), n, around);
      this.wire = strip(new double[][]{{50, 2.2, 0.62}, {76, 2.2, 0.5}, {106, 2.1, 0.36}, {142, 2, 0.3}, {180, 1.94, 0.28}, {214, 1.9, 0.28}, {240, 1.83, 0.28}}, v -> 0.05, v -> 0.05, n, Math.max(4, around - 2));
      this.paddle = strip(new double[][]{{224, 1.88, 0.28}, {238, 1.86, 0.28}, {252, 1.86, 0.28}}, v -> 0.085 * ends(v, 0.3), v -> 0.24 * ends(v, 0.5) * mix(0.7, 1, v), Math.max(6, n / 2), around);
   }

   static double mix(double a, double b, double t) {
      return a + (b - a) * t;
   }

   static double smooth(double a, double b, double x) {
      double t = Math.max(0.0, Math.min(1.0, (x - a) / (b - a)));
      return t * t * (3.0 - 2.0 * t);
   }

   private static double ends(double v, double k) {
      double d = 1.0 - Math.min(1.0, Math.min(v, 1.0 - v) / k);
      return Math.sqrt(Math.max(0.0, 1.0 - d * d));
   }

   private static float[] join(List<float[]> of) {
      float[] out = new float[of.stream().mapToInt(a -> a.length).sum()];
      int at = 0;
      for (float[] a : of) {
         System.arraycopy(a, 0, out, at, a.length);
         at += a.length;
      }

      return out;
   }

   /** Four corners of 8 numbers; put the other way round if they would be seen from inside. */
   static void quad(List<float[]> to, double[] a, double[] b, double[] c, double[] d) {
      double[] n = cross(sub(c, a), sub(d, b));
      double[] mean = {a[3] + b[3] + c[3] + d[3], a[4] + b[4] + c[4] + d[4], a[5] + b[5] + c[5] + d[5]};
      if (n[0] * n[0] + n[1] * n[1] + n[2] * n[2] < 1.0E-14) {
         return;
      }

      boolean out = n[0] * mean[0] + n[1] * mean[1] + n[2] * mean[2] >= 0.0;
      double[][] all = out ? new double[][]{a, b, c, d} : new double[][]{d, c, b, a};
      float[] v = new float[STEP * 4];
      for (int i = 0; i < 4; i++) {
         for (int k = 0; k < STEP; k++) {
            v[i * STEP + k] = (float)all[i][k];
         }
      }

      to.add(v);
   }

   static double[] sub(double[] a, double[] b) {
      return new double[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]};
   }

   static double[] cross(double[] a, double[] b) {
      return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
   }

   static double[] norm(double[] a) {
      double l = Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
      l = l < 1.0E-12 ? 1.0 : l;
      return new double[]{a[0] / l, a[1] / l, a[2] / l};
   }

   private static double[] corner(double x, double y, double z, double[] n, double u, double v) {
      return new double[]{x, y, z, n[0], n[1], n[2], u, v};
   }

   private static double[][] round(double x0, double x1, double r, double c, int n) {
      List<double[]> o = new ArrayList<>();
      o.add(new double[]{x0, 0});
      for (int i = 0; i <= n; i++) {
         double a = (double)i / n * Math.PI / 2;
         o.add(new double[]{x0 + c - c * Math.cos(a), r - c + c * Math.sin(a)});
      }

      for (int i = 0; i <= n; i++) {
         double a = (double)i / n * Math.PI / 2;
         o.add(new double[]{x1 - c + c * Math.sin(a), r - c + c * Math.cos(a)});
      }

      o.add(new double[]{x1, 0});
      return o.toArray(new double[0][]);
   }

   /** The way the outline looks at one of its points: between both sides, unless there is an edge. */
   private static double[] soft(double[][] p, int j, int s, double nx, double nr) {
      int k = j + s;
      if (k < 0 || k >= p.length || Math.hypot(p[k][0] - p[j][0], p[k][1] - p[j][1]) < 1.0E-6) {
         return new double[]{nx, nr};
      }

      double[] a = s > 0 ? p[j] : p[k];
      double[] b = s > 0 ? p[k] : p[j];
      double m = Math.hypot(b[0] - a[0], b[1] - a[1]);
      double x = (a[1] - b[1]) / m;
      double y = (b[0] - a[0]) / m;
      return x * nx + y * nr > 0.55 ? new double[]{(x + nx) / 2, (y + nr) / 2} : new double[]{nx, nr};
   }

   /** Turned on a lathe: points of how far along the x axis, and how far from it. */
   private static float[] lathe(double[][] p, int seg) {
      List<float[]> out = new ArrayList<>();
      for (int i = 0; i + 1 < p.length; i++) {
         double l = Math.hypot(p[i + 1][0] - p[i][0], p[i + 1][1] - p[i][1]);
         if (l < 1.0E-9) {
            continue;
         }

         double nx = (p[i][1] - p[i + 1][1]) / l;
         double nr = (p[i + 1][0] - p[i][0]) / l;
         double[] n0 = soft(p, i, -1, nx, nr);
         double[] n1 = soft(p, i + 1, 1, nx, nr);
         for (int s = 0; s < seg; s++) {
            double a = s * TAU / seg;
            double b = (s + 1) * TAU / seg;
            quad(out, turned(p[i], n0, a), turned(p[i + 1], n1, a), turned(p[i + 1], n1, b), turned(p[i], n0, b));
         }
      }

      return join(out);
   }

   /** Like a lathe, but between round and square, as a cushion is; the outline runs smoothly through its points. */
   private float[] pillow(double[][] p) {
      int seg = this.seg(64);
      int fine = this.level == 0 ? 4 : this.level == 1 ? 2 : 1;
      int n = (p.length - 1) * fine;
      double[][][] rows = new double[n + 1][seg + 1][];
      for (int i = 0; i <= n; i++) {
         double[] o = outline(p, (double)i / fine);
         double[] a = outline(p, Math.max(0.0, (double)i / fine - 0.05));
         double[] b = outline(p, Math.min(p.length - 1.0, (double)i / fine + 0.05));
         double dx = b[0] - a[0];
         double dr = b[1] - a[1];
         for (int s = 0; s <= seg; s++) {
            double t = s * TAU / seg;
            double c = Math.cos(t);
            double d = Math.sin(t);
            double far = Math.pow(Math.pow(Math.abs(c), SQUARE) + Math.pow(Math.abs(d), SQUARE), -1.0 / SQUARE);
            double gc = Math.signum(c) * Math.pow(Math.abs(c) * far, SQUARE - 1.0);
            double gd = Math.signum(d) * Math.pow(Math.abs(d) * far, SQUARE - 1.0);
            rows[i][s] = corner(o[0], o[1] * far * c, o[1] * far * d, norm(new double[]{-dr, dx * gc, dx * gd}), 0.5, 0.5);
         }
      }

      return tube(rows);
   }

   private static double[] outline(double[][] p, double at) {
      int i = Math.min(p.length - 2, (int)at);
      double t = at - i;
      double[] o = new double[2];
      for (int q = 0; q < 2; q++) {
         double a = p[Math.max(0, i - 1)][q];
         double b = p[i][q];
         double c = p[i + 1][q];
         double d = p[Math.min(p.length - 1, i + 2)][q];
         o[q] = 0.5 * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t * t * t);
      }

      return o;
   }

   private static double[] turned(double[] p, double[] n, double a) {
      double c = Math.cos(a);
      double d = Math.sin(a);
      return corner(p[0], p[1] * c, p[1] * d, new double[]{n[0], n[1] * c, n[1] * d}, 0.5, 0.5);
   }

   private static float[] box(double x0, double y0, double z0, double x1, double y1, double z1) {
      List<float[]> out = new ArrayList<>();
      double[] lo = {x0, y0, z0};
      double[] hi = {x1, y1, z1};
      for (int a = 0; a < 3; a++) {
         int b = (a + 1) % 3;
         int c = (a + 2) % 3;
         for (int s = -1; s <= 1; s += 2) {
            double[] n = new double[3];
            n[a] = s;
            double[][] q = new double[4][];
            for (int i = 0; i < 4; i++) {
               double[] p = new double[3];
               p[a] = s < 0 ? lo[a] : hi[a];
               p[b] = i == 1 || i == 2 ? hi[b] : lo[b];
               p[c] = i >= 2 ? hi[c] : lo[c];
               q[i] = corner(p[0], p[1], p[2], n, 0.5, 0.5);
            }

            quad(out, q[0], q[1], q[2], q[3]);
         }
      }

      return join(out);
   }

   /** The plug's grip and its metal end: flat and round at the corners. Real ones: 12 mm wide, and 8 mm in the phone. */
   private static float[] flat(int around, int soft, double wide, double high, double bend, double top, double bottom) {
      double[][][] rows = new double[2 * soft + 4][around + 1][];
      for (int i = 0; i < rows.length; i++) {
         boolean low = i < rows.length / 2;
         int k = low ? i : rows.length - 1 - i;
         // The end's middle, then round the edge.
         double a = Math.max(0, k - 1) * Math.PI / 2 / soft;
         double in = k == 0 ? high : bend - bend * Math.sin(a);
         double z = low ? bottom + bend - bend * Math.cos(a) : top - bend + bend * Math.cos(a);
         double end = (low ? -1 : 1) * Math.cos(a);
         for (int j = 0; j <= around; j++) {
            double c = Math.cos(j * TAU / around);
            double s = Math.sin(j * TAU / around);
            double w = wide - in;
            double h = high - in;
            double x = Math.signum(c) * Math.pow(Math.abs(c), 0.5);
            double y = Math.signum(s) * Math.pow(Math.abs(s), 0.5);
            double[] n = norm(new double[]{x * x * x / wide, y * y * y / high, 0});
            double side = Math.sin(a);
            rows[i][j] = corner(x * w, y * h, z, new double[]{n[0] * side, n[1] * side, end}, 0.5, 0.5);
         }
      }

      return tube(rows);
   }

   private static double[] at(double x, double r, double degrees, double[] n) {
      double a = Math.toRadians(degrees);
      double y = r * Math.sin(a);
      double z = r * Math.cos(a);
      // The picture lies over the whole lid.
      return corner(x, y, z, n, 0.5 + z / DISC * 0.5, 0.5 - y / DISC * 0.5);
   }

   private static double[] around(double degrees) {
      return new double[]{0, Math.sin(Math.toRadians(degrees)), Math.cos(Math.toRadians(degrees))};
   }

   private static double rim(double a) {
      for (double s : SCREWS) {
         if (Math.abs((a - s + 540) % 360 - 180) <= 17) {
            return DISC - 0.02;
         }
      }

      return DISC * 0.87;
   }

   /** The lid: flat, its edge cut away in three arcs between the screws. */
   private static void disc(List<float[]> face, List<float[]> edge, int step) {
      double mid = 0.72;
      double low = 0.62;
      List<Double> list = new ArrayList<>();
      for (int a = 0; a < 360; a += step) {
         list.add((double)a);
      }

      for (double s : SCREWS) {
         for (double d : new double[]{-17.5, -17, 17, 17.5}) {
            list.add((s + d + 360) % 360);
         }
      }

      double[] all = list.stream().mapToDouble(d -> d).sorted().toArray();
      double[] a = Arrays.copyOf(all, all.length + 1);
      a[all.length] = all[0] + 360;
      double[] x = {1, 0, 0};
      for (int i = 0; i < all.length; i++) {
         if (a[i + 1] - a[i] < 1.0E-6) {
            continue;
         }

         double p = rim(a[i] % 360);
         double q = rim(a[i + 1] % 360);
         double[] c = at(FACE, 0, 0, x);
         quad(face, c, at(FACE, p, a[i], x), at(FACE, q, a[i + 1], x), at(FACE, q, a[i + 1], x));
         double[] u = around(a[i]);
         double[] v = around(a[i + 1]);
         double[] n0 = p != q ? new double[]{1, u[1], u[2]} : norm(new double[]{DISC - p, u[1] * (FACE - mid), u[2] * (FACE - mid)});
         double[] n1 = p != q ? new double[]{1, v[1], v[2]} : norm(new double[]{DISC - q, v[1] * (FACE - mid), v[2] * (FACE - mid)});
         quad(edge, at(FACE, p, a[i], norm(n0)), at(FACE, q, a[i + 1], norm(n1)), at(mid, DISC, a[i + 1], norm(n1)), at(mid, DISC, a[i], norm(n0)));
         quad(edge, at(mid, DISC, a[i], u), at(mid, DISC, a[i + 1], v), at(low, DISC, a[i + 1], v), at(low, DISC, a[i], u));
      }
   }

   /** The milled ring behind it. */
   private static float[] milled(int n) {
      List<float[]> out = new ArrayList<>();
      for (int i = 0; i < n * 2; i++) {
         double a = i % 2 == 1 ? 1.42 : 1.455;
         double b = i % 2 == 1 ? 1.455 : 1.42;
         double s = i * 180.0 / n;
         double t = (i + 1) * 180.0 / n;
         double lean = i % 2 == 1 ? -30 : 30;
         double[] m = around((s + t) / 2 + lean);
         quad(out, at(0.34, a, s, m), at(0.34, b, t, m), at(0.66, b, t, m), at(0.66, a, s, m));
         double[] in = {-1, 0, 0};
         quad(out, at(0.34, 1.1, s, in), at(0.34, 1.1, t, in), at(0.34, b, t, in), at(0.34, a, s, in));
      }

      return join(out);
   }

   private interface Wide {
      double at(double v);
   }

   private static double[] along(double[][] k, double v) {
      double f = Math.max(0.0, Math.min(1.0, v)) * (k.length - 1);
      int i = Math.min(k.length - 2, (int)Math.floor(f));
      double t = f - i;
      double[] o = new double[3];
      for (int q = 0; q < 3; q++) {
         double a = k[Math.max(0, i - 1)][q];
         double b = k[i][q];
         double c = k[i + 1][q];
         double d = k[Math.min(k.length - 1, i + 2)][q];
         o[q] = 0.5 * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t * t * t);
      }

      double h = Math.toRadians(o[0]);
      return new double[]{o[2], o[1] * Math.sin(h), o[1] * Math.cos(h)};
   }

   /** A strip along keys of [angle from the front over the top, how far from the middle, how far out from the head]. */
   private static float[] strip(double[][] keys, Wide wide, Wide high, int n, int ring) {
      double[][][] rows = new double[n + 1][ring + 1][];
      for (int i = 0; i <= n; i++) {
         double v = (1 - Math.cos((double)i / n * Math.PI)) / 2;
         double[] p = along(keys, v);
         double[] t = norm(sub(along(keys, v + 0.01), along(keys, v - 0.01)));
         double[] x = norm(new double[]{1 - t[0] * t[0], -t[0] * t[1], -t[0] * t[2]});
         double[] u = cross(t, x);
         double w = wide.at(v) + 1.0E-4;
         double d = high.at(v) + 1.0E-4;
         for (int k = 0; k <= ring; k++) {
            double a = (double)k / ring * TAU;
            double c = Math.cos(a);
            double s = Math.sin(a);
            double[] m = norm(new double[]{x[0] * c / w + u[0] * s / d, x[1] * c / w + u[1] * s / d, x[2] * c / w + u[2] * s / d});
            rows[i][k] = corner(p[0] + x[0] * c * w + u[0] * s * d, p[1] + x[1] * c * w + u[1] * s * d, p[2] + x[2] * c * w + u[2] * s * d, m, 0.5, 0.5);
         }
      }

      return tube(rows);
   }

   /** Rows of corners, joined to a skin. */
   static float[] tube(double[][][] rows) {
      List<float[]> out = new ArrayList<>();
      for (int i = 0; i + 1 < rows.length; i++) {
         for (int k = 0; k + 1 < rows[i].length; k++) {
            quad(out, rows[i][k], rows[i + 1][k], rows[i + 1][k + 1], rows[i][k + 1]);
         }
      }

      return join(out);
   }
}
