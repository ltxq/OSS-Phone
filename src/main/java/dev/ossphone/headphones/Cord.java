package dev.ossphone.headphones;

import java.util.ArrayList;
import java.util.List;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The cord: points on a string, at least 120 times a second and always a whole number of times a picture, or it would tremble. Two branches from the ears meet at a joint, and one goes on to the
 * plug. Counted next to the player's body, in pixels of a skin; the body, the arms and the phone keep it out.
 */
public final class Cord {
   public static final int HEAD = 0;
   public static final int BODY = 1;
   public static final int ARM_R = 2;
   public static final int ARM_L = 3;
   public static final int LEG_R = 4;
   public static final int LEG_L = 5;
   public static final int PHONE = 6;
   private static final int NB = 13;
   private static final int NS = 17;
   private static final int J = NB - 1;
   public static final int N = NB * 2 + NS - 2;
   /** From the left ear, from the right ear, and from the joint to the plug. */
   public static final int[][] CHAIN = new int[3][];
   private static final int[] PINS = {0, NB, N - 1};
   private static final double STEP = 1.0 / 120.0;
   /** Pictures come no quicker than this for the cord. */
   private static final double LEAST = 1.0 / 260.0;
   private static final double NEAR = 0.4;

   static {
      int[] a = new int[NB];
      int[] b = new int[NB];
      int[] c = new int[NS];
      for (int i = 0; i < NB; i++) {
         a[i] = i;
         b[i] = i < NB - 1 ? NB + i : J;
      }

      c[0] = J;
      for (int i = 1; i < NS; i++) {
         c[i] = NB * 2 - 2 + i;
      }

      CHAIN[0] = a;
      CHAIN[1] = b;
      CHAIN[2] = c;
   }

   /** What the cord hangs on and lies against now. */
   public static final class Room {
      /** Head, body, right and left arm, right and left leg, phone: each from its own pixels to the player's. */
      public final Matrix4f[] part = new Matrix4f[7];
      /** Left ear, right ear, plug. */
      public final double[] ends = new double[9];
      /** Which way the cord leaves the plug, or nothing while it is in the pocket. */
      public final Vector3f out = new Vector3f();
      public final Vector3f down = new Vector3f(0.0F, -1.0F, 0.0F);
      public boolean clip;
      public boolean solid = true;
      /** The phone lies on the clothes and is in the way too. */
      public boolean put;
      public boolean faceOut;
      /** The phone is on the player's back, and so is the cord. */
      public boolean behind;
      /** Nothing holds the cord: it is carried round the body. */
      public boolean free;
      public double length = 1.0;
      /** 0: it swings as it likes, 1: it goes along with the player and hardly swings. */
      public float stiff;
      /** How much of the lower end is out of the pocket. */
      public double lower = 1.0;
      /** Thicker clothes. */
      public double body;
      public double legs;
      /** How far the player went since the last picture, and how much of a turn they made. */
      public final Vector3f went = new Vector3f();
      public Matrix4f turned;

      public Room() {
         for (int i = 0; i < this.part.length; i++) {
            this.part[i] = new Matrix4f();
         }
      }
   }

   private record Wall(int part, double[] lo, double[] hi) {
   }

   public final double[] pt = new double[N * 3];
   private final double[] old = new double[N * 3];
   private final double[] inv = new double[N];
   private final double[] ends = new double[9];
   private final List<Wall> walls = new ArrayList<>();
   private Room room;
   private boolean ready;
   private boolean wasBehind;
   private boolean wasClip;
   private double left;
   /** How long the last step was. */
   private double was = STEP;
   private final Vector3f gone = new Vector3f();
   /** How far the plug goes in this step. */
   private final double[] pulls = new double[3];
   private double tight;
   private double pass;

   private double chain(int b) {
      return b == 2 ? 15.0 * this.room.length * this.room.lower : (this.room.clip ? 10.6 : 10.9) * this.room.length;
   }

   /** Laid anew the next time. */
   public void forget() {
      this.ready = false;
   }

   public boolean ready() {
      return this.ready;
   }

   private void wall(int part, double x0, double y0, double z0, double x1, double y1, double z1, double g) {
      this.walls.add(new Wall(part, new double[]{x0 - g, y0 - g, z0 - g}, new double[]{x1 + g, y1 + g, z1 + g}));
   }

   private void walls() {
      this.walls.clear();
      Room r = this.room;
      if (r.free) {
         return;
      }

      if (r.solid) {
         this.wall(HEAD, -4, 0, -4, 4, 8, 4, 0.12);
      }

      this.wall(BODY, -4, -12, -2, 4, 0, 2, 0.2 + r.body);
      this.wall(ARM_R, -3, -10, -2, 1, 2, 2, 0.2 + r.body);
      this.wall(ARM_L, -1, -10, -2, 3, 2, 2, 0.2 + r.body);
      this.wall(LEG_R, -2, -12, -2, 2, 0, 2, 0.2 + r.legs);
      this.wall(LEG_L, -2, -12, -2, 2, 0, 2, 0.2 + r.legs);
      if (r.put) {
         this.wall(PHONE, -1.25, -0.17, -2.55, 1.25, 0.17, 2.55, 0.13);
      }
   }

   private void lay() {
      Room r = this.room;
      this.tight = 0.0;
      this.pass = 0.0;
      this.left = 0.0;
      this.was = STEP;
      this.gone.zero();
      java.util.Arrays.fill(this.pulls, 0.0);
      this.wasBehind = r.behind;
      this.wasClip = r.clip;
      System.arraycopy(r.ends, 0, this.ends, 0, 9);
      this.walls();
      double z = r.behind ? -1.0 : 1.0;
      Vector3f c = r.part[BODY].transformPosition(new Vector3f(0.0F, -7.0F, (float)(2.7 * z)));
      double[] mid = {c.x, c.y, c.z};
      this.way(CHAIN[0], r.ends, 0, mid, 0, 0.6, 0.6, 2.4 * z);
      this.way(CHAIN[1], r.ends, 3, mid, 0, -0.6, 0.6, 2.4 * z);
      this.way(CHAIN[2], mid, 0, r.ends, 6, 0.0, -3.0, 2.4 * z);
      System.arraycopy(this.pt, 0, this.old, 0, this.pt.length);
      java.util.Arrays.fill(this.inv, 1.0);
      for (int i : PINS) {
         this.inv[i] = 0.0;
      }

      this.inv[J] = 0.5;
      if (!r.clip) {
         this.inv[CHAIN[1][5]] = 0.6;
      }

      this.leave();
      for (int k = 0; k < 240; k++) {
         this.step(STEP);
      }

      this.ready = true;
   }

   /** The first piece behind the plug points the way the plug does: from there the cord turns in a bow and has no kink. */
   private void leave() {
      Vector3f out = this.room.out;
      boolean held = out.lengthSquared() > 0.5F;
      this.inv[N - 2] = held ? 0.0 : 1.0;
      if (held) {
         double l = this.chain(2) / (NS - 1);
         for (int q = 0; q < 3; q++) {
            int o = (N - 2) * 3 + q;
            this.old[o] = this.pt[o];
            this.pt[o] = this.pt[(N - 1) * 3 + q] + out.get(q) * l;
         }
      }
   }

   private void way(int[] c, double[] a, int ao, double[] b, int bo, double x, double y, double z) {
      for (int i = 0; i < c.length; i++) {
         double t = (double)i / (c.length - 1);
         double k = Math.sin(t * Math.PI);
         int o = c[i] * 3;
         this.pt[o] = a[ao] + (b[bo] - a[ao]) * t + x * k;
         this.pt[o + 1] = a[ao + 1] + (b[bo + 1] - a[ao + 1]) * t + y * k;
         this.pt[o + 2] = a[ao + 2] + (b[bo + 2] - a[ao + 2]) * t + z * k;
      }
   }

   /** So much time went by. */
   public void swing(Room r, double dt) {
      this.room = r;
      if (!this.ready || r.behind != this.wasBehind || r.clip != this.wasClip) {
         this.lay();
         return;
      }

      this.walls();
      // The player turned: what hangs freely stays where it was in the world for the moment.
      if (r.turned != null) {
         // A stiff one goes along.
         Matrix4f turned = r.stiff > 0.0F ? new Matrix4f().rotation(new Quaternionf().slerp(r.turned.getNormalizedRotation(new Quaternionf()), 1.0F - 0.95F * r.stiff)) : r.turned;
         Vector3f p = new Vector3f();
         for (double[] a : new double[][]{this.pt, this.old, this.ends}) {
            for (int i = 0; i < a.length; i += 3) {
               turned.transformPosition(p.set((float)a[i], (float)a[i + 1], (float)a[i + 2]));
               a[i] = p.x;
               a[i + 1] = p.y;
               a[i + 2] = p.z;
            }
         }
      }

      this.gone.add(r.went);
      this.left = Math.min(0.1, this.left + dt);
      if (this.left < LEAST) {
         return;
      }

      int n = (int)Math.ceil(this.left / STEP - 0.01);
      double h = this.left / n;
      this.left = 0.0;
      // A third of the way the player goes is felt by the cord.
      double feels = 0.35 * (1.0 - 0.9 * r.stiff) / n;
      for (int q = 0; q < 3; q++) {
         this.pulls[q] = (r.ends[6 + q] - this.ends[6 + q]) / n;
      }

      for (int k = 1; k <= n; k++) {
         for (int i = 0; i < N; i++) {
            if (this.inv[i] > 0.0) {
               for (int q = 0; q < 3; q++) {
                  this.pt[i * 3 + q] -= this.gone.get(q) * feels;
                  this.old[i * 3 + q] -= this.gone.get(q) * feels;
               }
            }
         }

         for (int e = 0; e < 3; e++) {
            int o = PINS[e] * 3;
            for (int q = 0; q < 3; q++) {
               this.old[o + q] = this.pt[o + q];
               this.pt[o + q] = this.ends[e * 3 + q] + (r.ends[e * 3 + q] - this.ends[e * 3 + q]) * k / n;
            }
         }

         this.leave();

         this.step(h);
      }

      this.gone.zero();
      System.arraycopy(r.ends, 0, this.ends, 0, 9);

      for (int i = 0; i < this.pt.length; i += 3) {
         double d = Math.hypot(Math.hypot(this.pt[i] - r.ends[0], this.pt[i + 1] - r.ends[1]), this.pt[i + 2] - r.ends[2]);
         if (!(d < 70.0)) {
            this.lay();
            return;
         }
      }
   }

   private void step(double h) {
      double stiff = this.room.stiff;
      double drag = Math.exp(-(1.7 + 34.0 * stiff * stiff) * h) * h / this.was;
      double follows = 1.0 - Math.exp(-34.0 * stiff * stiff * h);
      double most = 1.2 * h / STEP;
      double g = 175.0 * h * h;
      this.was = h;
      double[] pull = {this.room.down.x * g, this.room.down.y * g, this.room.down.z * g};
      for (int i = 0; i < N; i++) {
         if (this.inv[i] > 0.0) {
            // How much this point has to do with the hand that holds the phone.
            double hand = follows * Math.max(0, i - NB * 2 + 2) / (NS - 1.0);
            for (int k = 0; k < 3; k++) {
               int o = i * 3 + k;
               double v = (this.pt[o] - this.old[o]) * drag;
               this.old[o] = this.pt[o];
               this.pt[o] += Math.max(-most, Math.min(most, v)) + this.pulls[k] * hand + pull[k];
            }
         }
      }

      for (int it = 0; it < 14; it++) {
         for (int b = 0; b < 3; b++) {
            int[] c = CHAIN[b];
            double l = this.chain(b) / (c.length - 1);
            if (it % 4 == 0) {
               this.reach(c, l);
            }

            for (int i = 0; i + 1 < c.length; i++) {
               this.tie(c[i], c[i + 1], l, 1.0, false);
            }

            if (it % 3 == 0) {
               for (int i = 0; i + 2 < c.length; i++) {
                  this.tie(c[i], c[i + 2], l * (1.72 + 0.2 * stiff), 0.35 + 0.25 * stiff, true);
               }
            }
         }

         if (this.pass <= 0.25 && (it % 5 == 4 || it == 13)) {
            for (int i = 0; i < N; i++) {
               if (this.inv[i] > 0.0) {
                  this.push(i * 3);
               }
            }
         }
      }

      // Caught behind a shoulder and pulled tight for half a second: it may slip through, and is led out again bit by bit.
      if (this.pass > 0.0) {
         this.pass -= h;
      } else {
         this.tight = this.stretch() > 1.3 ? this.tight + h : 0.0;
         if (this.tight > 0.5) {
            this.tight = 0.0;
            this.pass = 0.45;
         }
      }
   }

   /** How many times its length the worst piece is long. */
   public double stretch() {
      double worst = 0.0;
      for (int b = 0; b < 3 && this.room != null; b++) {
         int[] c = CHAIN[b];
         double l = this.chain(b) / (c.length - 1);
         for (int i = 0; i + 1 < c.length; i++) {
            worst = Math.max(worst, this.apart(c[i] * 3, c[i + 1] * 3) / l);
         }
      }

      return worst;
   }

   private double apart(int a, int b) {
      double x = this.pt[b] - this.pt[a];
      double y = this.pt[b + 1] - this.pt[a + 1];
      double z = this.pt[b + 2] - this.pt[a + 2];
      return Math.sqrt(x * x + y * y + z * z);
   }

   /** No point can be further from where its cord is fixed than the cord is long: or it would look like rubber. */
   private void reach(int[] c, double l) {
      int m = c.length - 1;
      for (int way = 0; way < 2; way++) {
         int a = c[way == 0 ? 0 : m];
         if (this.inv[a] > 0.0) {
            continue;
         }

         for (int i = 1; i <= m; i++) {
            int j = c[way == 0 ? i : m - i];
            double d = this.inv[j] > 0.0 ? this.apart(a * 3, j * 3) : 0.0;
            if (d > i * l) {
               double f = i * l / d;
               for (int k = 0; k < 3; k++) {
                  this.pt[j * 3 + k] = this.pt[a * 3 + k] + (this.pt[j * 3 + k] - this.pt[a * 3 + k]) * f;
               }
            }
         }
      }
   }

   private void tie(int a, int b, double l, double s, boolean apart) {
      double w = this.inv[a] + this.inv[b];
      if (w == 0.0) {
         return;
      }

      double d = Math.max(1.0E-6, this.apart(a * 3, b * 3));
      if (apart && d >= l) {
         return;
      }

      double f = (d - l) / d / w * s;
      for (int k = 0; k < 3; k++) {
         double x = this.pt[b * 3 + k] - this.pt[a * 3 + k];
         this.pt[a * 3 + k] += x * this.inv[a] * f;
         this.pt[b * 3 + k] -= x * this.inv[b] * f;
      }
   }

   /** Into a part's own pixels: the parts are turned and moved, never stretched. */
   private static void back(Matrix4f m, double x, double y, double z, double[] out) {
      x -= m.m30();
      y -= m.m31();
      z -= m.m32();
      out[0] = m.m00() * x + m.m01() * y + m.m02() * z;
      out[1] = m.m10() * x + m.m11() * y + m.m12() * z;
      out[2] = m.m20() * x + m.m21() * y + m.m22() * z;
   }

   private static void there(Matrix4f m, double x, double y, double z, double[] out) {
      out[0] = m.m00() * x + m.m10() * y + m.m20() * z + m.m30();
      out[1] = m.m01() * x + m.m11() * y + m.m21() * z + m.m31();
      out[2] = m.m02() * x + m.m12() * y + m.m22() * z + m.m32();
   }

   private final double[] q = new double[3];
   private final double[] w = new double[3];
   private final double[] e = new double[3];
   private final double[] ways = new double[6];

   private boolean inside(double[] p, Wall not) {
      for (Wall b : this.walls) {
         if (b != not) {
            back(this.room.part[b.part], p[0], p[1], p[2], this.w);
            boolean in = true;
            for (int a = 0; a < 3 && in; a++) {
               in = this.w[a] > b.lo[a] + 0.02 && this.w[a] < b.hi[a] - 0.02;
            }

            if (in) {
               return true;
            }
         }
      }

      return false;
   }

   private void push(int o) {
      for (int n = 0; n < this.walls.size(); n++) {
         Wall b = this.walls.get(n);
         Matrix4f m = this.room.part[b.part];
         back(m, this.pt[o], this.pt[o + 1], this.pt[o + 2], this.q);
         if (this.q[0] <= b.lo[0] || this.q[0] >= b.hi[0] || this.q[1] <= b.lo[1] || this.q[1] >= b.hi[1] || this.q[2] <= b.lo[2] || this.q[2] >= b.hi[2]) {
            continue;
         }

         // The nearest way out that doesn't lead into the next part (shoulder and arm, chin and chest). A cord belongs in
         // front of the chest, so that counts as near; and never between the legs.
         boolean leg = b.part == LEG_R || b.part == LEG_L;
         boolean trunk = leg || b.part == BODY;
         for (int a = 0; a < 3; a++) {
            this.ways[a * 2] = this.q[a] - b.lo[a];
            this.ways[a * 2 + 1] = b.hi[a] - this.q[a];
         }

         if (trunk) {
            this.ways[this.room.behind ? 5 : 4] += 3.0;
         }

         if (b.part == LEG_L) {
            this.ways[0] += 5.0;
         } else if (b.part == LEG_R) {
            this.ways[1] += 5.0;
         } else if (b.part == PHONE) {
            this.ways[this.room.faceOut ? 2 : 3] += 3.0;
         }

         double least = Double.MAX_VALUE;
         for (double v : this.ways) {
            least = Math.min(least, v);
         }

         double tx = 0.0;
         double ty = 0.0;
         double tz = 0.0;
         boolean any = false;
         int used = 0;
         for (int k = 0; k < 6; k++) {
            int next = -1;
            for (int a = 0; a < 6; a++) {
               if ((used & 1 << a) == 0 && (next < 0 || this.ways[a] < this.ways[next])) {
                  next = a;
               }
            }

            used |= 1 << next;
            if (this.ways[next] > least + NEAR) {
               break;
            }

            int a = next / 2;
            double to = next % 2 == 0 ? b.lo[a] : b.hi[a];
            there(m, a == 0 ? to : this.q[0], a == 1 ? to : this.q[1], a == 2 ? to : this.q[2], this.e);
            boolean good = !this.inside(this.e, b);
            if (!any || good) {
               any = true;
               tx = this.e[0] - this.pt[o];
               ty = this.e[1] - this.pt[o + 1];
               tz = this.e[2] - this.pt[o + 2];
            }

            if (good) {
               break;
            }
         }

         if (this.pass > 0.0) {
            double l = Math.sqrt(tx * tx + ty * ty + tz * tz);
            double f = l > 0.06 ? 0.06 / l : 1.0;
            tx *= f;
            ty *= f;
            tz *= f;
         }

         this.shift(o, tx);
         this.shift(o + 1, ty);
         this.shift(o + 2, tz);
      }
   }

   private void shift(int o, double t) {
      this.old[o] += t * 0.6 + (this.pt[o] - this.old[o]) * 0.06;
      this.pt[o] += t;
   }
}
