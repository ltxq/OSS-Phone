package dev.ossphone.kart;

import dev.ossphone.rush.Pose;
import dev.ossphone.rush.Scene;

/** Builds karts and who drives them, for the races and for the island. */
public abstract class Workshop extends Scene {
   /** Seconds, for what shakes and burns. */
   protected double motor;
   // The body that is drawn: where it stands, and its three ways.
   private double ox;
   private double oy;
   private double oz;
   private final double[] right = new double[3];
   private final double[] up = new double[3];
   private final double[] ahead = new double[3];
   private final double[][] q = new double[8][3];

   protected Workshop(int w, int h, double fine) {
      super(w, h, fine);
   }

   // ------------------------------------------------------------ a body that can stand any way

   protected void stand(double x, double y, double z, double turn, double pitch, double roll) {
      this.ox = x;
      this.oy = y;
      this.oz = z;
      double s = Math.sin(turn);
      double c = Math.cos(turn);
      double sp = Math.sin(pitch);
      double cp = Math.cos(pitch);
      double sr = Math.sin(roll);
      double cr = Math.cos(roll);
      this.ahead[0] = s * cp;
      this.ahead[1] = sp;
      this.ahead[2] = c * cp;
      // To the right and up before it rolls.
      double ux = -s * sp;
      double uz = -c * sp;
      this.right[0] = c * cr - ux * sr;
      this.right[1] = -cp * sr;
      this.right[2] = -s * cr - uz * sr;
      this.up[0] = c * sr + ux * cr;
      this.up[1] = cp * cr;
      this.up[2] = -s * sr + uz * cr;
   }

   protected double[] at(double x, double y, double z) {
      return new double[]{this.ox + this.right[0] * x + this.up[0] * y + this.ahead[0] * z, this.oy + this.right[1] * x + this.up[1] * y + this.ahead[1] * z,
         this.oz + this.right[2] * x + this.up[2] * y + this.ahead[2] * z};
   }

   protected void face(String t, double shade, boolean both, double[] a, double[] b, double[] c, double[] d) {
      this.face(t, shade, both, a[0], a[1], a[2], b[0], b[1], b[2], c[0], c[1], c[2], d[0], d[1], d[2], 1.0, 1.0);
   }

   protected void quad(String t, double shade, double[] a, double[] b, double[] c, double[] d) {
      this.face(t, shade, true, a[0], a[1], a[2], b[0], b[1], b[2], c[0], c[1], c[2], d[0], d[1], d[2], 1.0, 1.0);
   }

   /** Lit from above and the left. */
   protected double light(double[] n, double k) {
      return 0.78 + 0.22 * k * (n[1] * 0.85 - n[0] * 0.4 - n[2] * 0.3);
   }

   /** A box on the body; its front end can be smaller ({@code nose}) and lower. */
   protected void part(String t, double x0, double y0, double z0, double x1, double y1, double z1, double nose, double drop) {
      double mx = (x0 + x1) * 0.5;
      double hx = (x1 - x0) * 0.5;
      for (int i = 0; i < 8; i++) {
         boolean front = (i & 4) != 0;
         double h = hx * (front ? nose : 1.0);
         this.q[i] = this.at(mx + ((i & 1) == 0 ? -h : h), (i & 2) == 0 ? y0 : y1 - (front ? drop : 0.0), front ? z1 : z0);
      }

      this.quad(t, this.light(this.up, 1.0), this.q[6], this.q[7], this.q[3], this.q[2]);
      this.quad(t, this.light(this.ahead, -1.0), this.q[2], this.q[3], this.q[1], this.q[0]);
      this.quad(t, this.light(this.ahead, 1.0), this.q[7], this.q[6], this.q[4], this.q[5]);
      this.quad(t, this.light(this.right, 1.0), this.q[3], this.q[7], this.q[5], this.q[1]);
      this.quad(t, this.light(this.right, -1.0), this.q[6], this.q[2], this.q[0], this.q[4]);
   }

   protected void part(String t, double x0, double y0, double z0, double x1, double y1, double z1) {
      this.part(t, x0, y0, z0, x1, y1, z1, 1.0, 0.0);
   }

   protected void wheel(double x, double y, double z, double r, double w, double turn, double spin, int sides) {
      double[] c = this.at(x - w * 0.5, y, z);
      double[] m = this.at(x, y, z);
      double s = Math.sin(turn);
      double k = Math.cos(turn);
      double ax = this.right[0] * k - this.ahead[0] * s;
      double ay = this.right[1] * k - this.ahead[1] * s;
      double az = this.right[2] * k - this.ahead[2] * s;
      String[] bands = {"#E9E4D6", "#3A3C44", "#24262C", "#3A3C44", "#E9E4D6"};
      this.lathe(bands, new double[]{-0.02, 0.0, w * 0.12, w * 0.88, w, w + 0.02}, new double[]{r * 0.2, r * 0.6, r, r, r * 0.6, r * 0.2}, sides, m[0] - ax * w * 0.5, m[1] - ay * w * 0.5, m[2] - az * w * 0.5, ax, ay, az, spin, 1.0);
   }

   protected static String hex(int c) {
      return String.format("#%06X", c & 0xFFFFFF);
   }

   /** The kart and who drives it. */
   protected void kart(Kart.Model model, String coat, int who, double x, double y, double z, double facing, double pitch, double roll, double wheel, double spin, double shake, boolean flame) {
      double far = Math.hypot(x - this.eyeX, z - this.eyeZ);
      if (this.hidden(x, y + 0.7, z, 1.6)) {
         return;
      }

      double jolt = Math.sin(this.motor * 60.0) * shake * 0.1;
      this.stand(x, y + 0.02 + Math.abs(jolt), z, facing, pitch, roll + jolt);
      int sides = far < 12.0 ? 12 : far < 35.0 ? 8 : 5;
      double fat = model == Kart.Model.TITAN ? 1.12 : model == Kart.Model.FEATHER ? 0.9 : 1.0;
      this.wheel(-0.6 * fat, 0.17, 0.72, 0.17, 0.2, wheel * 0.42, spin, sides);
      this.wheel(0.6 * fat, 0.17, 0.72, 0.17, 0.2, wheel * 0.42, spin, sides);
      this.wheel(-0.62 * fat, 0.21, -0.62, 0.21, 0.28, 0.0, spin, sides);
      this.wheel(0.62 * fat, 0.21, -0.62, 0.21, 0.28, 0.0, spin, sides);
      // Frame and floor.
      this.part("#30333D", -0.36, 0.09, -0.85, 0.36, 0.15, 0.85);
      this.part("#4A4E5B", -0.6 * fat, 0.18, -0.66, 0.6 * fat, 0.23, -0.58);
      this.part("#4A4E5B", -0.6 * fat, 0.14, 0.69, 0.6 * fat, 0.19, 0.75);
      // Pods at the sides, the nose with its number, bumpers.
      this.part(coat, -0.62 * fat, 0.1, -0.34, -0.36, 0.33, 0.44, 0.8, 0.08);
      this.part(coat, 0.36, 0.1, -0.34, 0.62 * fat, 0.33, 0.44, 0.8, 0.08);
      this.part("#F6F3EA", -0.625 * fat, 0.16, -0.24, -0.6 * fat, 0.27, 0.2);
      this.part("#F6F3EA", 0.6 * fat, 0.16, -0.24, 0.625 * fat, 0.27, 0.2);
      this.part(coat, -0.27, 0.13, 0.42, 0.27, 0.47, 1.0, 0.66, 0.22);
      this.part("#F6F3EA", -0.14, 0.36, 0.6, 0.14, 0.42, 0.84, 0.8, 0.09);
      this.part(coat, -0.52 * fat, 0.09, 0.98, 0.52 * fat, 0.2, 1.14, 0.75, 0.03);
      this.part("#30333D", -0.55 * fat, 0.14, -1.0, 0.55 * fat, 0.27, -0.9);
      // Seat, motor, pipe.
      this.part("#23252D", -0.27, 0.14, -0.42, 0.27, 0.22, 0.05);
      this.part("#23252D", -0.27, 0.14, -0.5, 0.27, 0.74, -0.41);
      this.part("#8C919E", 0.3, 0.2, -0.84, 0.56, 0.46, -0.52);
      this.part("#5B606D", 0.33, 0.46, -0.8, 0.53, 0.52, -0.56);
      this.part("#5B606D", -0.5, 0.24, -0.98, -0.38, 0.35, -0.5);
      if (model == Kart.Model.TITAN) {
         this.part(coat, -0.6, 0.76, -1.02, 0.6, 0.81, -0.78);
         this.part("#30333D", -0.5, 0.24, -0.93, -0.45, 0.77, -0.87);
         this.part("#30333D", 0.45, 0.24, -0.93, 0.5, 0.77, -0.87);
      }

      // The steering wheel, turned.
      double[] a = this.at(0.0, 0.3, 0.52);
      double[] b = this.at(0.0, 0.62, 0.3);
      this.beam("#4A4E5B", 1.0, a[0], a[1], a[2], b[0], b[1], b[2], 0.025, 0.025);
      double t = wheel * 1.3;
      double[] l = this.at(-0.17 * Math.cos(t), 0.63 + 0.14 * Math.sin(t), 0.3 + 0.08 * Math.sin(t));
      double[] r = this.at(0.17 * Math.cos(t), 0.63 - 0.14 * Math.sin(t), 0.3 - 0.08 * Math.sin(t));
      this.beam("#17181D", 1.0, l[0], l[1], l[2], r[0], r[1], r[2], 0.035, 0.035);
      if (flame) {
         double[] p = this.at(-0.44, 0.3, -0.98);
         double[] e = this.at(-0.44, 0.32, -1.5 - 0.35 * Math.abs(Math.sin(this.motor * 47.0)));
         this.beam("#FF8A2E", 1.25, p[0], p[1], p[2], e[0], e[1], e[2], 0.12, 0.02);
         e = this.at(-0.44, 0.31, -1.28);
         this.beam("#FFF3B0", 1.3, p[0], p[1], p[2], e[0], e[1], e[2], 0.07, 0.02);
      }

      if (who < 0) {
         return;
      }

      double[] s = this.at(0.0, 0.0, -0.2);
      Pose p = new Pose().set(Pose.HIPS, 5.6).set(Pose.TURN, facing).set(Pose.PITCH, -pitch).set(Pose.BANK, roll * 0.5).set(Pose.LEAN, -0.1 + shake * 0.3).set(Pose.HEAD, 0.08).set(Pose.LOOK, wheel * 0.4)
         .set(Pose.LEG_R, -1.42).set(Pose.LEG_L, -1.42).set(Pose.KNEE_R, 0.12).set(Pose.KNEE_L, 0.12)
         .set(Pose.ARM_R, -1.0 + wheel * 0.24).set(Pose.ARM_L, -1.0 - wheel * 0.24).set(Pose.ELBOW_R, -0.42).set(Pose.ELBOW_L, -0.42).set(Pose.OUT_R, -0.16).set(Pose.OUT_L, -0.16);
      this.man(who, s[0], s[1], s[2], p);
   }
}
