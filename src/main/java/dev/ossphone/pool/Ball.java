package dev.ossphone.pool;

/** One ball: 0 is the white one, 1 to 7 are solid, 8 is black, 9 to 15 have a stripe. */
public final class Ball {
   public final int n;
   public double x;
   public double y;
   double vx;
   double vy;
   /** How it turns, around the table's three directions. */
   double wx;
   double wy;
   double wz;
   boolean on;
   public boolean out;
   /** The pocket it fell into, and how far it has sunk (0 to 1). */
   double[] hole;
   /** The pocket whose mouth it is in without having dropped. */
   double[] jaws;
   public double gone;
   /** Which way up it lies (a quaternion), only for its picture. */
   double[] lie;
   /** Changes when {@link #lie} does. */
   int turned;

   Ball(int n) {
      this.n = n;
      double a = Math.random() * 6.3;
      double t = Math.random() * 0.9 - 0.45;
      this.lie = unit(Math.cos(a / 2) * Math.cos(t), Math.sin(t), Math.sin(t) * 0.6, Math.sin(a / 2) * 0.25);
   }

   /** The same ball for trying something out. */
   Ball(Ball b) {
      this.n = b.n;
      this.x = b.x;
      this.y = b.y;
      this.out = b.out;
   }

   void put(double x, double y) {
      this.x = x;
      this.y = y;
      this.out = false;
      this.gone = 0.0;
      this.stop();
   }

   void stop() {
      this.jaws = null;
      this.vx = this.vy = this.wx = this.wy = this.wz = 0.0;
      this.on = false;
   }

   static double[] unit(double... q) {
      double l = Math.sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3]);
      return new double[]{q[0] / l, q[1] / l, q[2] / l, q[3] / l};
   }

   /** Rolls the picture on by dt seconds. */
   void roll(double dt) {
      double w = Math.sqrt(this.wx * this.wx + this.wy * this.wy + this.wz * this.wz);
      if (w < 0.05) {
         return;
      }

      double s = Math.sin(w * dt / 2) / w;
      double a = Math.cos(w * dt / 2);
      double bx = this.wx * s;
      double by = this.wy * s;
      double bz = this.wz * s;
      double[] q = this.lie;
      this.lie = unit(
         a * q[0] - bx * q[1] - by * q[2] - bz * q[3],
         a * q[1] + bx * q[0] + by * q[3] - bz * q[2],
         a * q[2] - bx * q[3] + by * q[0] + bz * q[1],
         a * q[3] + bx * q[2] - by * q[1] + bz * q[0]
      );
      this.turned++;
   }
}
