package dev.ossphone.maths;

import dev.ossphone.maths.Formula.Part;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import java.util.function.DoubleUnaryOperator;

/** Areas, limits and roots, found with numbers. Angles are always radians here. */
public final class Calculus {
   private static final double[] NODES = {
      0.991455371120812639206854697526329, 0.949107912342758524526189684047851, 0.864864423359769072789712788640926, 0.741531185599394439863864773280788,
      0.586087235467691130294144691693013, 0.405845151377397166906606412076961, 0.207784955007898467600689403773245, 0.0
   };
   private static final double[] KRONROD = {
      0.022935322010529224963732008058970, 0.063092092629978553290700663189204, 0.104790010322250183839876322541518, 0.140653259715525918745189590510238,
      0.169004726639267902826583426598550, 0.190350578064785409913256402421014, 0.204432940075298892414161999234649, 0.209482141084727828012999174891714
   };
   private static final double[] GAUSS = {0.129484966168869693270611432679082, 0.279705391489276667901467771423780, 0.381830050505118944950369775488975, 0.417959183673469387755102040816327};

   private Calculus() {
   }

   private static DoubleUnaryOperator of(Part f) {
      return x -> Formula.at(f, x, false);
   }

   // ------------------------------------------------------------------ ∫ from a to b

   private record Piece(double a, double b, double value, double error) {
   }

   /** The area between a and b, which may be endless; NaN if none was found: it may have no end, or there is no f(x) somewhere. */
   public static double area(Part f, double a, double b) {
      if (Double.isNaN(a) || Double.isNaN(b)) {
         return Double.NaN;
      } else if (a == b) {
         return 0.0;
      } else if (a > b) {
         return -area(f, b, a);
      }

      DoubleUnaryOperator g = of(f);
      if (!Double.isInfinite(a) && !Double.isInfinite(b)) {
         return add(g, a, b);
      }

      // x = t / (1 − t²) makes the endless line as long as 2.
      DoubleUnaryOperator h = t -> {
         double u = 1.0 - t * t;
         return g.applyAsDouble(t / u) * (1.0 + t * t) / (u * u);
      };
      return add(h, small(a), small(b));
   }

   private static double small(double x) {
      return Double.isInfinite(x) ? Math.signum(x) : x == 0.0 ? 0.0 : (Math.sqrt(1.0 + 4.0 * x * x) - 1.0) / (2.0 * x);
   }

   private static double add(DoubleUnaryOperator f, double a, double b) {
      PriorityQueue<Piece> pieces = new PriorityQueue<>(Comparator.comparingDouble((Piece p) -> -p.error));
      List<Piece> done = new ArrayList<>();
      // Cut unevenly: what is endless on both sides of a pole must not cancel out by luck.
      double[] cuts = {0.0, 0.083, 0.171, 0.268, 0.359, 0.4637, 0.571, 0.672, 0.787, 0.891, 1.0};
      for (int i = 0; i + 1 < cuts.length; i++) {
         pieces.add(piece(f, a + (b - a) * cuts[i], a + (b - a) * cuts[i + 1]));
      }

      for (int i = 0; i < 1500; i++) {
         double sum = 0.0;
         double error = 0.0;
         if (i % 8 == 0) {
            for (Piece p : pieces) {
               sum += p.value;
               error += p.error;
            }

            for (Piece p : done) {
               sum += p.value;
               error += p.error;
            }

            if (Double.isNaN(sum)) {
               return Double.NaN;
            } else if (error <= 1.0E-12 * Math.abs(sum) + 1.0E-15 || pieces.isEmpty()) {
               break;
            }
         }

         Piece p = pieces.poll();
         if (p == null) {
            break;
         }

         double m = (p.a + p.b) * 0.5;
         if (p.error < 1.0E-17 || p.b - p.a <= 8.0 * Math.ulp(Math.max(Math.abs(p.a), Math.abs(p.b)))) {
            done.add(p);
         } else {
            pieces.add(piece(f, p.a, m));
            pieces.add(piece(f, m, p.b));
         }
      }

      done.addAll(pieces);
      done.sort(Comparator.comparingDouble(p -> Math.abs(p.value)));
      double sum = 0.0;
      double size = 0.0;
      double error = 0.0;
      for (Piece p : done) {
         sum += p.value;
         size += Math.abs(p.value);
         error += p.error;
      }

      return Double.isFinite(sum) && error <= 1.0E-7 * size + 1.0E-13 ? (Math.abs(sum) < 1.0E-14 * size ? 0.0 : sum) : Double.NaN;
   }

   private static Piece piece(DoubleUnaryOperator f, double a, double b) {
      double half = (b - a) * 0.5;
      double mid = (a + b) * 0.5;
      double fine = 0.0;
      double rough = 0.0;
      double size = 0.0;
      for (int i = 0; i < 8; i++) {
         for (int side = i == 7 ? 1 : -1; side <= 1; side += 2) {
            double x = mid + side * half * NODES[i];
            double y = f.applyAsDouble(x);
            if (!Double.isFinite(y)) {
               // A hole such as 0 in sin(x) ÷ x: right beside it will do.
               y = f.applyAsDouble(x + half * 1.0E-7);
               if (!Double.isFinite(y)) {
                  y = f.applyAsDouble(x - half * 1.0E-7);
               }
            }

            fine += y * KRONROD[i];
            size += Math.abs(y) * KRONROD[i];
            if (i % 2 == 1) {
               rough += y * GAUSS[i / 2];
            }
         }
      }

      double error = Math.abs(fine - rough) * half;
      // What is only the last digits' noise does not count.
      return new Piece(a, b, fine * half, error < 1.0E-14 * size * half ? 0.0 : error);
   }

   // ------------------------------------------------------------------ limits

   /** The limit from both sides; they are the same where there is one. NaN: none, an infinity: it grows without end. */
   public record Limit(double left, double right) {
      public boolean one() {
         return this.left == this.right || Math.abs(this.left - this.right) <= 1.0E-7 * (1.0 + Math.abs(this.left)) || Double.isNaN(this.left) != Double.isNaN(this.right);
      }

      public double value() {
         return Double.isNaN(this.left) ? this.right : Double.isNaN(this.right) || Math.abs(this.left) < Math.abs(this.right) ? this.left : this.right;
      }
   }

   public static Limit limit(Part f, double a) {
      DoubleUnaryOperator g = of(f);
      if (Double.isInfinite(a)) {
         double one = towards(h -> g.applyAsDouble(Math.signum(a) / h));
         return new Limit(one, one);
      }

      double left = towards(h -> g.applyAsDouble(a - h));
      double right = towards(h -> g.applyAsDouble(a + h));
      return new Limit(left, right);
   }

   /** Where g(h) goes as h gets to 0 from above. */
   private static double towards(DoubleUnaryOperator g) {
      // Ever smaller steps, and from them what a smooth curve would do at 0.
      int n = 14;
      double[][] t = new double[n][n];
      double best = Double.NaN;
      double off = Double.POSITIVE_INFINITY;
      for (int i = 0; i < n; i++) {
         t[i][0] = g.applyAsDouble(0.25 / (1 << i));
         double four = 1.0;
         for (int j = 1; j <= i; j++) {
            four *= 2.0;
            t[i][j] = t[i][j - 1] + (t[i][j - 1] - t[i - 1][j - 1]) / (four - 1.0);
            double e = Math.max(Math.abs(t[i][j] - t[i][j - 1]), Math.abs(t[i][j] - t[i - 1][j - 1]));
            if (j > 1 && e < off) {
               off = e;
               best = t[i][j];
            }
         }
      }

      double near = g.applyAsDouble(1.0E-4);
      if (off <= 1.0E-7 * (1.0 + Math.abs(best)) && Math.abs(near - best) <= 0.02 * (1.0 + Math.abs(best))) {
         double round = Math.rint(best);
         return Math.abs(best - round) < 1.0E-9 ? round : best;
      }

      // Not smooth there: it grows without end, or creeps up to something as √x and x ln(x) do.
      double[] v = new double[7];
      for (int i = 0; i < 7; i++) {
         v[i] = g.applyAsDouble(Math.pow(10.0, -2 - i));
      }

      boolean grows = true;
      for (int i = 1; i < 7; i++) {
         if (Double.isNaN(v[i])) {
            return Double.NaN;
         } else if (Double.isInfinite(v[i])) {
            break;
         }

         double step = Math.abs(v[i]) - Math.abs(v[i - 1]);
         double before = i > 1 ? Math.abs(v[i - 1]) - Math.abs(v[i - 2]) : 0.0;
         grows &= step > 0.0 && step >= before * 0.8 && (v[i] > 0.0) == (v[i - 1] > 0.0);
      }

      if (grows) {
         return Double.isInfinite(v[6]) ? v[6] : Math.copySign(Double.POSITIVE_INFINITY, v[6]);
      }

      double far = g.applyAsDouble(1.0E-13);
      double farther = g.applyAsDouble(1.0E-15);
      double middle = g.applyAsDouble(1.0E-9);
      if (Math.abs(farther - far) <= 1.0E-4 && Math.abs(far - middle) <= 1.0E-2 && Math.abs(middle - v[3]) <= 0.1) {
         double round = Math.rint(farther);
         return Math.abs(farther - round) < 1.0E-4 ? round : farther;
      }

      return Double.NaN;
   }

   // ------------------------------------------------------------------ f(x) = 0

   /** How far away roots are looked for. */
   public static final double FAR = 1.0E6;

   /** Every x found with f(x) = 0, from small to large; at most this many, those closest to 0. */
   public static List<Double> roots(Part f, int most) {
      DoubleUnaryOperator g = of(f);
      List<Double> xs = new ArrayList<>();
      for (int i = -2000; i <= 2000; i++) {
         xs.add(i / 20.0);
      }

      for (double x = 100.0; x < FAR; ) {
         x = Math.min(FAR, x * 1.01);
         xs.add(x);
         xs.add(0, -x);
      }

      // Very close to 0 there may be some, too.
      for (double x = 0.04; x > 1.0E-7; x *= 0.7) {
         xs.add(x);
         xs.add(-x);
      }

      xs.sort(null);
      List<Double> out = new ArrayList<>();
      double[] y = new double[xs.size()];
      for (int i = 0; i < y.length; i++) {
         y[i] = g.applyAsDouble(xs.get(i));
      }

      for (int i = 0; i < y.length; i++) {
         if (!Double.isFinite(y[i]) || i > 0 && !Double.isFinite(y[i - 1])) {
            // Next to a pole or outside of what f is made for; a root right there is seen as y = 0.
            if (y[i] == 0.0) {
               found(out, xs.get(i));
            }
         } else if (y[i] == 0.0) {
            // All of it is 0 here (0 × x), or it is too small to tell (e^x far to the left).
            if (i > 0 && y[i - 1] == 0.0 || i + 1 < y.length && y[i + 1] == 0.0) {
               continue;
            }

            found(out, xs.get(i));
         } else if (i > 0 && y[i] * y[i - 1] < 0.0) {
            double a = xs.get(i - 1);
            double b = xs.get(i);
            double ya = y[i - 1];
            for (int k = 0; k < 200 && b - a > Math.ulp(a); k++) {
               double m = (a + b) * 0.5;
               double ym = g.applyAsDouble(m);
               if (ym == 0.0) {
                  a = b = m;
               } else if (ym * ya > 0.0) {
                  a = m;
               } else {
                  b = m;
               }
            }

            // At a pole the sign changes as well, but there it is large.
            double at = Math.abs(g.applyAsDouble(a));
            if (at <= 1.0E-3 * Math.max(Math.abs(y[i]), Math.abs(y[i - 1]))) {
               found(out, neat(g, (a + b) * 0.5));
            }
         } else if (i > 0 && i + 1 < y.length && Double.isFinite(y[i + 1]) && y[i - 1] * y[i + 1] > 0.0 && (y[i] != y[i - 1] || y[i] != y[i + 1]) && Math.abs(y[i]) <= Math.abs(y[i - 1]) && Math.abs(y[i]) <= Math.abs(y[i + 1])) {
            // It may touch 0 without going through, or go through twice.
            double a = xs.get(i - 1);
            double b = xs.get(i + 1);
            double r = (Math.sqrt(5.0) - 1.0) * 0.5;
            double sign = Math.signum(y[i]);
            for (int k = 0; k < 120; k++) {
               double c = b - (b - a) * r;
               double d = a + (b - a) * r;
               if (g.applyAsDouble(c) * sign < g.applyAsDouble(d) * sign) {
                  b = d;
               } else {
                  a = c;
               }
            }

            double m = neat(g, (a + b) * 0.5);
            double low = g.applyAsDouble(m) * sign;
            double tall = Math.max(Math.abs(y[i - 1]), Math.abs(y[i + 1]));
            if (Math.abs(low) <= 1.0E-13 * tall) {
               found(out, m);
            } else if (low < 0.0) {
               found(out, neat(g, half(g, xs.get(i - 1), m)));
               found(out, neat(g, half(g, m, xs.get(i + 1))));
            }
         }
      }

      out.sort(Comparator.comparingDouble(Math::abs));
      List<Double> near = new ArrayList<>(out.subList(0, Math.min(most, out.size())));
      near.sort(null);
      return near;
   }

   private static double half(DoubleUnaryOperator g, double a, double b) {
      double ya = g.applyAsDouble(a);
      for (int k = 0; k < 100; k++) {
         double m = (a + b) * 0.5;
         if (g.applyAsDouble(m) * ya > 0.0) {
            a = m;
         } else {
            b = m;
         }
      }

      return (a + b) * 0.5;
   }

   /** 1.9999999999 is 2 if 2 is no worse. */
   private static double neat(DoubleUnaryOperator g, double x) {
      for (double k = 1.0; k <= 1.0E6; k *= 10.0) {
         double r = Math.rint(x * k) / k;
         if (Math.abs(r - x) < 1.0E-6 && Math.abs(g.applyAsDouble(r)) <= Math.abs(g.applyAsDouble(x))) {
            return r + 0.0;
         }
      }

      return x;
   }

   private static void found(List<Double> out, double x) {
      for (double o : out) {
         if (Math.abs(o - x) <= 1.0E-7 * Math.max(1.0, Math.abs(x))) {
            return;
         }
      }

      out.add(x + 0.0);
   }
}
