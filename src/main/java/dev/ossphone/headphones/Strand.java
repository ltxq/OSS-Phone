package dev.ossphone.headphones;

import org.joml.Matrix4f;
import org.joml.Vector3f;

/** The piece of cord the player sees with their own eyes: from the plug down, out of the picture. Pixels, eye at 0. */
public final class Strand {
   public static final int N = 18;
   private static final double STEP = 1.0 / 120.0;
   public final double[] pt = new double[N * 3];
   private final double[] old = new double[N * 3];
   private boolean ready;
   private double left;
   private double was = STEP;

   public void forget() {
      this.ready = false;
   }

   /** @param phone the phone's place, so big: its box is kept free; side 1: it is in the right hand */
   public void swing(Vector3f from, Vector3f to, Matrix4f phone, double length, double stiff, double dt) {
      double[] a = {from.x, from.y, from.z};
      double[] b = {to.x, to.y, to.z};
      if (!this.ready || !Double.isFinite(this.pt[3]) || Math.abs(this.pt[N * 3 - 2] - b[1]) > 40.0) {
         for (int i = 0; i < N; i++) {
            double t = (double)i / (N - 1);
            double k = Math.sin(t * Math.PI);
            for (int q = 0; q < 3; q++) {
               this.pt[i * 3 + q] = this.old[i * 3 + q] = a[q] + (b[q] - a[q]) * t + (q == 1 ? -4.0 * k : q == 2 ? k : 0.0);
            }
         }

         this.ready = true;
         this.was = STEP;
      }

      this.left = Math.min(0.1, this.left + dt);
      if (this.left < 1.0 / 260.0) {
         return;
      }

      // A whole number of steps a picture, or it would tremble.
      int n = (int)Math.ceil(this.left / STEP - 0.01);
      double h = this.left / n;
      this.left = 0.0;
      double slows = 1.8 + 34.0 * stiff * stiff;
      double most = 1.2 * h / STEP;
      double[] pull = new double[3];
      for (int q = 0; q < 3; q++) {
         pull[q] = (b[q] - this.pt[(N - 1) * 3 + q]) / n * (1.0 - Math.exp(-34.0 * stiff * stiff * h));
      }

      double l = 20.0 * length / (N - 1);
      Matrix4f in = new Matrix4f(phone).invert();
      Vector3f p = new Vector3f();
      int last = (N - 1) * 3;
      for (int s = 0; s < n; s++) {
         double drag = Math.exp(-slows * h) * h / this.was;
         this.was = h;
         for (int i = 3; i < last; i++) {
            double v = (this.pt[i] - this.old[i]) * drag;
            this.old[i] = this.pt[i];
            this.pt[i] += Math.max(-most, Math.min(most, v)) + pull[i % 3] * i / last - (i % 3 == 1 ? 175.0 * h * h : 0.0);
         }

         for (int q = 0; q < 3; q++) {
            this.pt[last + q] += (b[q] - this.pt[last + q]) / (n - s);
         }

         for (int it = 0; it < 16; it++) {
            for (int i = 0; i + 1 < N; i++) {
               int o = i * 3;
               double x = this.pt[o + 3] - this.pt[o];
               double y = this.pt[o + 4] - this.pt[o + 1];
               double z = this.pt[o + 5] - this.pt[o + 2];
               double d = Math.max(1.0E-6, Math.sqrt(x * x + y * y + z * z));
               double f = (d - l) / d;
               double u = i == 0 ? 0.0 : i == N - 2 ? 1.0 : 0.5;
               double[] w = {x * f, y * f, z * f};
               for (int q = 0; q < 3; q++) {
                  this.pt[o + q] += w[q] * u;
                  this.pt[o + 3 + q] -= w[q] * (1.0 - u);
               }
            }

            for (int i = 1; i < N - 1; i++) {
               in.transformPosition(p.set((float)this.pt[i * 3], (float)this.pt[i * 3 + 1], (float)this.pt[i * 3 + 2]));
               if (Math.abs(p.x) < 1.35F && Math.abs(p.z) < 2.6F && Math.abs(p.y) < 0.26F) {
                  p.y = p.y < 0.0F ? -0.26F : 0.26F;
                  phone.transformPosition(p);
                  this.pt[i * 3] = p.x;
                  this.pt[i * 3 + 1] = p.y;
                  this.pt[i * 3 + 2] = p.z;
               }
            }

            System.arraycopy(a, 0, this.pt, 0, 3);
         }
      }
   }
}
