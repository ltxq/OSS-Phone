package dev.ossphone.headphones;

/** The headband: one curve over a square head, always clear of its corners and of the skin's outer layer. */
public final class Band {
   /** Between the pad and the skin's outer layer. */
   private static final double LIES = 0.12;
   /** How much of its height it takes to get over the head. */
   private static final double ARCH = 2.7;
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
         int rows = level == 0 ? 72 : level == 1 ? 40 : 18;
         int ring = level == 0 ? 16 : level == 1 ? 8 : 6;
         double more = s.rise;
         for (int k = 0; k < 16; k++) {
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

   /** The same line in so many pieces of one length. */
   private static double[][] even(double[][] raw, int rows) {
      double[] gone = new double[raw.length];
      for (int i = 1; i < raw.length; i++) {
         double[] d = HeadShapes.sub(raw[i], raw[i - 1]);
         gone[i] = gone[i - 1] + Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
      }

      double[][] line = new double[rows + 1][3];
      int at = 1;
      for (int i = 0; i <= rows; i++) {
         double want = gone[raw.length - 1] * i / rows;
         while (at < raw.length - 1 && gone[at] < want) {
            at++;
         }

         double t = Math.max(0.0, Math.min(1.0, (want - gone[at - 1]) / Math.max(1.0E-9, gone[at] - gone[at - 1])));
         for (int k = 0; k < 3; k++) {
            line[i][k] = HeadShapes.mix(raw[at - 1][k], raw[at][k], t);
         }
      }

      return line;
   }

   private static double pow(double v, double p) {
      return Math.signum(v) * Math.pow(Math.abs(v), p);
   }

   /**
    * Straight up from both cups, over the head in one arch, and straight down again. {@code more}: how much higher than
    * lying on the head.
    */
   private static double bend(HeadLook.Set s, double left, double right, double more, int rows, int ring, float[][] out) {
      // It goes into the cups from above: nothing lies across their plates.
      double al = left + s.left.out + HeadShapes.ARM * s.size;
      double ar = right + s.right.out + HeadShapes.ARM * s.size;
      double top = 8.5 + LIES + PAD + HALF * 0.6 + more;
      double tall = 0.0;
      for (HeadLook.Ear e : new HeadLook.Ear[]{s.left, s.right}) {
         tall = Math.max(tall, (top - e.up) / Math.cos(Math.toRadians(e.tilt)));
      }

      double arch = Math.min(ARCH, tall * 0.7);
      double p = s.band * 1.6;
      int fine = 240;
      int leg = 20;
      double[][] raw = new double[fine + 2 * leg + 1][];
      for (int i = 0; i < raw.length; i++) {
         double t = Math.max(0.0, Math.min(1.0, (double)(i - leg) / fine)) * Math.PI;
         double c = Math.cos(t);
         double d = Math.sin(t);
         double far = Math.pow(Math.pow(Math.abs(c), p) + Math.pow(d, p), -1.0 / p);
         double over = Math.min(1.0, Math.min(i, raw.length - 1 - i) / (double)leg);
         double h = (tall - arch) * over + d * far * arch;
         double q = (1.0 - c * far) / 2.0;
         double lean = Math.toRadians(HeadShapes.mix(s.left.tilt, s.right.tilt, q));
         raw[i] = new double[]{HeadShapes.mix(al, -ar, q), HeadShapes.mix(s.left.up, s.right.up, q) + h * Math.cos(lean), HeadShapes.mix(s.left.front, s.right.front, q) + h * Math.sin(lean)};
      }

      double[][] line = even(raw, rows);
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
