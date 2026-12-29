package dev.ossphone.headphones;

/** The headband: one curve over a square head, always clear of its corners and of the skin's outer layer. */
public final class Band {
   private static final double FREE = 0.3;
   private static final double HALF = 0.17;
   private static final double PAD = 0.42;
   /** Those of the players around, the last ones used. */
   private static final java.util.Map<String, float[][]> MADE = new java.util.LinkedHashMap<>(16, 0.75F, true) {
      @Override
      protected boolean removeEldestEntry(java.util.Map.Entry<String, float[][]> eldest) {
         return this.size() > 24;
      }
   };

   private Band() {
   }

   /** The band and the pad under it, in the head's own space. */
   public static float[][] get(Wearer who, int level) {
      HeadLook look = who.look;
      HeadLook.Set s = look.over;
      float ll = who.lift(true);
      float lr = who.lift(false);
      String key = level + " " + s.left.up + " " + s.left.front + " " + s.left.out + " " + s.left.tilt + " " + s.right.up + " " + s.right.front + " " + s.right.out + " " + s.right.tilt + " " + s.size + " " + s.band + " " + s.rise + " "
         + look.solid + ll + lr;
      float[][] made = MADE.get(key);
      if (made == null) {
         int rows = level == 0 ? 56 : level == 1 ? 28 : 14;
         int ring = level == 0 ? 16 : level == 1 ? 8 : 6;
         double more = s.rise;
         for (int k = 0; k < 8; k++) {
            made = new float[2][];
            double gap = bend(s, 4.0 + ll, 4.0 + lr, more, rows, ring, made);
            if (gap >= 0.1 || !look.solid) {
               break;
            }

            more += 0.13 - gap;
         }

         MADE.put(key, made);
      }

      return made;
   }

   private static double pow(double v, double p) {
      return Math.signum(v) * Math.pow(Math.abs(v), p);
   }

   private static double bend(HeadLook.Set s, double left, double right, double more, int rows, int ring, float[][] out) {
      double p = s.band;
      double al = left + s.left.out + (HeadShapes.DEEP + 0.02) * s.size;
      double ar = right + s.right.out + (HeadShapes.DEEP + 0.02) * s.size;
      double c = 4.5 + FREE + HALF + more;
      double wide = Math.max(Math.max(al, ar), c * Math.pow(2.0, 1.0 / p));
      double b = 0.0;
      for (HeadLook.Ear e : new HeadLook.Ear[]{s.left, s.right}) {
         b = Math.max(b, (8.5 + FREE + HALF + more - e.up) / Math.cos(Math.toRadians(e.tilt)) / Math.pow(1.0 - Math.pow(c / wide, p), 1.0 / p));
      }

      double[][] line = new double[rows + 1][];
      for (int i = 0; i <= rows; i++) {
         double u = (double)i / rows;
         double t = u * Math.PI;
         double cs = Math.cos(t);
         double q = HeadShapes.smooth(0, 1, u);
         double h = b * Math.pow(Math.max(0.0, Math.sin(t)), 2.0 / p);
         // The arms come from the cups and only then swing out as far as the corners need.
         double w = HeadShapes.mix(cs >= 0.0 ? al : ar, wide, HeadShapes.smooth(0, 0.5, h / b));
         double lean = Math.toRadians(HeadShapes.mix(s.left.tilt, s.right.tilt, q));
         line[i] = new double[]{pow(cs, 2.0 / p) * w, HeadShapes.mix(s.left.up, s.right.up, q) + h * Math.cos(lean), HeadShapes.mix(s.left.front, s.right.front, q) + h * Math.sin(lean)};
      }

      double gap = 99.0;
      for (int which = 0; which < 2; which++) {
         double[][][] all = new double[rows + 1][ring + 1][];
         for (int i = 0; i <= rows; i++) {
            double v = (double)i / rows;
            double end = Math.min(v, 1.0 - v);
            double mid = HeadShapes.smooth(0.1, 0.36, end);
            double soft = HeadShapes.smooth(0.27, 0.36, end);
            double high = which == 0 ? HALF : 0.02 + soft * PAD / 2.0;
            double across = which == 0 ? HeadShapes.mix(0.42, 0.95, mid) : 0.05 + soft * 0.8;
            double push = which == 0 ? 0.0 : -(HALF * 0.6 + soft * PAD / 2.0);
            double[] t = HeadShapes.norm(HeadShapes.sub(line[Math.min(rows, i + 1)], line[Math.max(0, i - 1)]));
            double l = Math.toRadians(HeadShapes.mix(s.left.tilt, s.right.tilt, v));
            double[] z = {0.0, -Math.sin(l), Math.cos(l)};
            double[] n = HeadShapes.norm(HeadShapes.cross(t, z));
            for (int k = 0; k <= ring; k++) {
               double g = (double)k / ring * Math.PI * 2.0;
               double cg = Math.cos(g);
               double sg = Math.sin(g);
               double x = pow(cg, 0.62) * high + push;
               double y = pow(sg, 0.62) * across;
               double[] m = HeadShapes.norm(new double[]{n[0] * cg / high + z[0] * sg / across, n[1] * cg / high + z[1] * sg / across, n[2] * cg / high + z[2] * sg / across});
               double[] o = {line[i][0] + n[0] * x + z[0] * y, line[i][1] + n[1] * x + z[1] * y, line[i][2] + n[2] * x + z[2] * y, m[0], m[1], m[2], 0.5, 0.5};
               all[i][k] = o;
               gap = Math.min(gap, Math.max(Math.max(Math.abs(o[0]) - 4.5, o[1] - 8.5), Math.max(-o[1], Math.abs(o[2]) - 4.5)));
            }
         }

         out[which] = HeadShapes.tube(all);
      }

      return gap;
   }
}
