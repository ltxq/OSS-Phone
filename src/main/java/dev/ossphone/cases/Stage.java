package dev.ossphone.cases;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The dressed phone before the eye: in the hand, or in the middle of the window to be decorated. Works out where
 * everything is, lets the strap swing, and shades it. All in millimetres as the eye sees them (x right, y up, the eye at
 * the origin looking along -z); no game classes here. While nothing moves the last picture is simply used again.
 */
public final class Stage {
   /** Tangent of half the angle of view when decorating: narrow, like a photo of a thing. */
   public static final double VIEW = 0.2493;
   private static final int CASE = 8;
   private static final double UNDER_Z = -3.99;
   private static Shapes.Solid body;
   private static final Map<String, Shapes.Solid> BEADS = new HashMap<>();
   private static final Map<Shapes.Solid, int[]> PIECES = new java.util.IdentityHashMap<>();
   private static final Map<Shapes.Solid, float[]> PLANES = new java.util.IdentityHashMap<>();

   // Where the phone is: its axes as columns, and its middle.
   final double[] r = {1, 0, 0, 0, 1, 0, 0, 0, 1};
   final double[] pos = {0, 0, -470};
   private boolean decorating;

   // ------------------------------------------------------------ what is drawn

   /** The phone's body (when it is drawn here), beads and a solid case; then the letters on the beads. */
   private final Batch ground = new Batch(Batch.With.NOTHING);
   private final Batch solid = new Batch(Batch.With.NOTHING);
   /** The strap by itself: it moves more often than the rest. */
   private final Batch chain = new Batch(Batch.With.NOTHING);
   private final Batch marks = new Batch(Batch.With.MARKS);
   private final Batch under = new Batch(Batch.With.UNDER);
   private final Batch clear = new Batch(Batch.With.NOTHING);
   private final Batch on = new Batch(Batch.With.ON);
   private final Batch frame = new Batch(Batch.With.NOTHING);
   private final Batch handles = new Batch(Batch.With.MARKS);
   private final List<Batch> all = List.of(this.ground, this.solid, this.chain, this.marks, this.under, this.clear, this.on, this.frame, this.handles);

   /** In the order in which they have to be drawn. */
   public List<Batch> batches() {
      return this.all;
   }

   // ------------------------------------------------------------ decorating: how it is turned

   private double shown;
   private double yaw;
   private double pitch;
   private double zoom = 1.0;
   private double near;
   private double strung = 66.0;
   public double aimYaw = Math.PI - 0.28;
   public double aimPitch = -0.08;
   public double aimZoom = 1.0;
   private double spin;
   public boolean held;

   /** The window and the room between the tools, in the same units; mid: how far its middle is from the window's. */
   public record Room(double w, double h, double midX, double midY, double high) {
   }

   private Room room = new Room(1280, 760, 0, 0, 600);

   private static double ease(double from, double to, double rate, double dt) {
      double d = to - from;
      return Math.abs(d) < 1.0E-4 ? to : from + d * (1.0 - Math.exp(-dt * rate));
   }

   public void enter() {
      this.shown = 0.0;
      this.yaw = Math.PI * 2.0 + 0.5;
      this.pitch = 0.1;
      this.zoom = 0.9;
      this.near = 0.0;
      this.aimYaw = Math.PI - 0.28;
      this.aimPitch = -0.08;
      this.aimZoom = 1.0;
      this.spin = 0.0;
   }

   public void turn(double dx, double dy, double seconds) {
      this.aimYaw += dx * 0.009;
      this.aimPitch = Math.max(-1.25, Math.min(1.25, this.aimPitch + dy * 0.007));
      this.spin = dx * 0.009 / Math.max(0.008, seconds) * 0.6;
   }

   public void letGo(boolean stopped) {
      if (stopped) {
         this.spin = 0.0;
      }
   }

   public void zoom(double by) {
      this.aimZoom = Math.max(0.7, Math.min(2.6, this.aimZoom * by));
   }

   /** Turns the short way until it is seen like that. */
   public void face(double to) {
      this.aimYaw = Math.round((this.aimYaw - to) / (Math.PI * 2.0)) * Math.PI * 2.0 + to;
      this.aimPitch = -0.06;
      this.spin = 0.0;
   }

   public boolean showsBack() {
      if (this.outside) {
         return (this.r[2] * this.pos[0] + this.r[5] * this.pos[1] + this.r[8] * this.pos[2]) / len(this.pos) > 0.0;
      }

      return -this.r[8] > 0.12;
   }

   private void rotation(double pitch, double yaw) {
      double cx = Math.cos(pitch), sx = Math.sin(pitch), cy = Math.cos(yaw), sy = Math.sin(yaw);
      double[] m = {cy, 0, sy, sx * sy, cx, -sx * cy, -cx * sy, sx, cx * cy};
      System.arraycopy(m, 0, this.r, 0, 9);
   }

   /** One picture further while decorating. stringing: closer, with the whole strap in view. */
   public void decorate(Dress dress, Room room, boolean stringing, int sticker, int bead, double dt) {
      if (!this.decorating) {
         this.decorating = true;
         this.tied = "";
      }

      this.room = room;
      this.arm = null;
      this.flipped = false;
      Look look = dress.look;
      if (Math.abs(this.spin) > 0.01 && !this.held) {
         this.aimYaw += this.spin * dt;
         this.spin *= Math.exp(-dt * 4.0);
      }

      this.shown = ease(this.shown, 1.0, 7.0, dt);
      this.yaw = ease(this.yaw, this.aimYaw, this.shown < 0.95 ? 6.0 : 14.0, dt);
      this.pitch = ease(this.pitch, this.aimPitch, 14.0, dt);
      this.zoom = ease(this.zoom, this.aimZoom, 12.0, dt);
      this.near = ease(this.near, stringing ? 1.0 : 0.0, 7.0, dt);
      this.rotation(this.pitch, this.yaw);
      double e = this.shown * this.shown * (3.0 - 2.0 * this.shown);
      boolean hung = look.strapped();
      double high = Shapes.PH * 2.0;
      double tall = room.high * (hung ? Math.max(0.5, Math.min(0.8, high / (high + look.length + 22.0))) : 0.84);
      double dist = Shapes.PH * 2.0 * room.h / (tall * 2.0 * VIEW) / this.zoom;
      double lift = hung ? (room.high - tall) / 2.0 - 10.0 : 0.0;
      double mm = 2.0 * dist * VIEW / room.h;
      this.pos[0] = room.midX * mm;
      this.pos[1] = (lift - room.midY) * mm - (1.0 - e) * 90.0;
      this.pos[2] = -dist;
      if (this.near > 0.0 && look.cased()) {
         double k = this.near * this.near * (3.0 - 2.0 * this.near);
         double long2 = 0.0;
         for (Strap.Hung b : this.strap.beads) {
            long2 += b.half();
         }

         this.strung = ease(this.strung, Math.max(50.0, long2), 7.0, dt);
         double d = (this.strung + 44.0) * room.h / (room.high * 2.0 * VIEW) / this.zoom;
         double m = 2.0 * d * VIEW / room.h;
         double[] c = this.turned(Shapes.eyeAt(look.style == 'b', look.loop).at());
         double[] to = {room.midX * m - c[0], (room.high / 2.0 - room.midY) * m - 30.0 - c[1], -d - c[2]};
         for (int i = 0; i < 3; i++) {
            this.pos[i] += (to[i] - this.pos[i]) * k;
         }
      }

      this.strapFor(look, null, stringing ? bead : -1);
      this.swing(look, dt, 0.0, 0.0);
      this.build(dress, true, sticker, stringing ? bead : -1);
   }

   // ------------------------------------------------------------ in the hand

   /** The arm that holds the phone: its end, its axes (y runs to the elbow) half its width and half its thickness. */
   private static final class Arm {
      final double[] h = new double[3];
      final double[] x = new double[3];
      final double[] y = new double[3];
      final double[] z = new double[3];
      double wide;
      double half;
      double wrist;

      /** Part of the way from one place to another: it moves on along with the strap. */
      void between(Arm a, Arm b, double t) {
         for (int i = 0; i < 3; i++) {
            this.h[i] = a.h[i] + (b.h[i] - a.h[i]) * t;
            this.x[i] = a.x[i] + (b.x[i] - a.x[i]) * t;
            this.y[i] = a.y[i] + (b.y[i] - a.y[i]) * t;
            this.z[i] = a.z[i] + (b.z[i] - a.z[i]) * t;
         }

         this.wide = b.wide;
         this.half = b.half;
         this.wrist = b.wrist;
      }
   }

   private Arm arm;
   private boolean flipped;
   /** Seen from outside: the eye may be anywhere, only up is still up. */
   private boolean outside;
   /** Where the cord comes out of the fist that hides the ring, or null. */
   private double[] exit;
   /** No bead of a worn strap slips off over the hand: how far from the arm's end they stay, and where the cord comes out. */
   private double stop;
   private double exitAt;

   /** For phones in hands seen from outside; beads round a wrist are {@code grown}, or nobody would see them. */
   public static Stage outside(float grown) {
      Stage s = new Stage();
      s.outside = true;
      s.strap.grown = grown;
      s.strap.calm = true;
      return s;
   }

   static void carried(double[] m, float[] p, int i) {
      double x = p[i], y = p[i + 1], z = p[i + 2];
      p[i] = (float)(m[0] * x + m[4] * y + m[8] * z + m[12]);
      p[i + 1] = (float)(m[1] * x + m[5] * y + m[9] * z + m[13]);
      p[i + 2] = (float)(m[2] * x + m[6] * y + m[10] * z + m[14]);
   }

   private static void carried(double[] m, double[] p, boolean way) {
      double x = p[0], y = p[1], z = p[2];
      for (int i = 0; i < 3; i++) {
         p[i] = m[i] * x + m[4 + i] * y + m[8 + i] * z + (way ? 0.0 : m[12 + i]);
      }
   }

   /** The player or the eye has moved: the strap goes along (millimetres), and what it should feel of it comes with {@link #seen}. */
   public void carry(double[] m) {
      this.strap.carry(m);
      if (this.anchor != null) {
         carried(m, this.anchor, false);
      }

      if (this.before != null) {
         Arm b = new Arm();
         b.between(this.before, this.before, 0.0);
         carried(m, b.h, false);
         carried(m, b.x, true);
         carried(m, b.y, true);
         carried(m, b.z, true);
         this.before = b;
      }
   }

   /**
    * One picture further in a hand seen from outside. All as in {@link #hold}, but the view only has to have the eye at its
    * origin and up as y.
    *
    * @param exit where the cord comes out of the fist, or null if the ring is free; stop: see above, exitAt: exit's way along the arm
    * @param sway how far the strap stays behind, three numbers, in millimetres
    */
   public void seen(Dress dress, float[] m, double[] end, double[] along, double[] across, double wide, double thick, double wrist, double[] exit, double exitAt, double stop, double[] sway, double dt) {
      double s = Math.sqrt(m[0] * m[0] + m[1] * m[1] + m[2] * m[2]);
      this.exit = exit == null ? null : new double[]{exit[0] / s, exit[1] / s, exit[2] / s};
      this.exitAt = exitAt / s;
      this.stop = stop / s;
      if (this.strap.n > 0 && Math.abs(sway[0]) + Math.abs(sway[1]) + Math.abs(sway[2]) > 0.02) {
         this.strap.sway((float)sway[0], (float)sway[1], (float)sway[2], this.worn ? 4.0F : 24.0F);
      }

      this.hold(dress, m, end, along, across, wide, thick, wrist, true, 0.0, 0.0, dt);
   }

   /**
    * One picture further in the hand.
    *
    * @param m from the phone's millimetres to the eye's view, 16 numbers, column by column
    * @param hand the same for the arm: its end and the way to the elbow in blocks; {@code wide}, {@code thick}: half its width and thickness
    * @param swayX how far the view has just moved to the right, swayY: up; in millimetres
    */
   public void hold(Dress dress, float[] m, double[] end, double[] along, double[] across, double wide, double thick, double wrist, boolean flipped, double swayX, double swayY, double dt) {
      if (this.decorating) {
         this.decorating = false;
         this.tied = "";
      }

      double s = Math.sqrt(m[0] * m[0] + m[1] * m[1] + m[2] * m[2]);
      for (int c = 0; c < 3; c++) {
         for (int k = 0; k < 3; k++) {
            this.r[k * 3 + c] = m[c * 4 + k] / s;
         }

         this.pos[c] = m[12 + c] / s;
      }

      this.flipped = flipped;
      Look look = dress.look;
      if (end != null) {
         Arm a = new Arm();
         double l = len(along);
         for (int i = 0; i < 3; i++) {
            a.h[i] = end[i] / s;
            a.y[i] = along[i] / l;
         }

         double d = across[0] * a.y[0] + across[1] * a.y[1] + across[2] * a.y[2];
         double[] x = Shapes.norm(across[0] - a.y[0] * d, across[1] - a.y[1] * d, across[2] - a.y[2] * d);
         System.arraycopy(x, 0, a.x, 0, 3);
         a.z[0] = x[1] * a.y[2] - x[2] * a.y[1];
         a.z[1] = x[2] * a.y[0] - x[0] * a.y[2];
         a.z[2] = x[0] * a.y[1] - x[1] * a.y[0];
         a.wide = wide / s;
         a.half = thick / s;
         a.wrist = wrist / s;
         this.arm = a;
      } else {
         this.arm = null;
      }

      this.strapFor(look, this.arm, -1);
      this.swing(look, dt, swayX, swayY);
      this.build(dress, false, -1, -1);
   }

   private static double len(double[] a) {
      return Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
   }

   private double[] turned(double[] v) {
      double[] m = this.r;
      return new double[]{m[0] * v[0] + m[1] * v[1] + m[2] * v[2], m[3] * v[0] + m[4] * v[1] + m[5] * v[2], m[6] * v[0] + m[7] * v[1] + m[8] * v[2]};
   }

   private double[] at(double x, double y, double z) {
      double[] m = this.r;
      return new double[]{m[0] * x + m[1] * y + m[2] * z + this.pos[0], m[3] * x + m[4] * y + m[5] * z + this.pos[1], m[6] * x + m[7] * y + m[8] * z + this.pos[2]};
   }

   // ------------------------------------------------------------ the strap

   final Strap strap = new Strap();
   private double[] anchor;
   private boolean worn;
   private Ring ring;
   /** Where the arm was in the last picture, and where it is while the strap swings on. */
   private Arm before;
   private final Arm moving = new Arm();
   private int off;
   private String tied = "";
   private Look tiedLook;
   private int tiedWay;

   /** The way round the arm, at the wrist. */
   private static final class Ring {
      final double[][] o = new double[24][];
      final double[] sum = new double[25];
      final double long2;
      double from;
      double reach;

      Ring(double wide, double half) {
         double r = 5.0;
         double q = wide - r;
         double u = half - r;
         double[][] c = {{q, u}, {-q, u}, {-q, -u}, {q, -u}};
         for (int i = 0; i < 24; i++) {
            double a = (i / 6 + i % 6 / 5.0) * Math.PI / 2.0;
            this.o[i] = new double[]{c[i / 6][0] + r * Math.cos(a), c[i / 6][1] + r * Math.sin(a)};
         }

         for (int i = 0; i < 24; i++) {
            double[] a = this.o[i];
            double[] b = this.o[(i + 1) % 24];
            this.sum[i + 1] = this.sum[i] + Math.hypot(b[0] - a[0], b[1] - a[1]);
         }

         this.long2 = this.sum[24];
      }

      double[] at(double s) {
         s = (s % this.long2 + this.long2) % this.long2;
         int i = 0;
         while (i < 23 && this.sum[i + 1] < s) {
            i++;
         }

         double[] a = this.o[i];
         double[] b = this.o[(i + 1) % 24];
         double t = (s - this.sum[i]) / Math.max(1.0E-9, this.sum[i + 1] - this.sum[i]);
         return new double[]{a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t};
      }
   }

   private double[] hole(Look look) {
      if (this.exit != null) {
         return this.exit.clone();
      }

      Shapes.Eye e = Shapes.eyeAt(look.style == 'b', look.loop);
      double o = Shapes.EYE_RIM + 0.7;
      return this.at(e.at()[0] + e.pull()[0] * o, e.at()[1] + e.pull()[1] * o, e.at()[2]);
   }

   private double[] onArm(double[] q) {
      Arm a = this.arm;
      return new double[]{a.h[0] + a.x[0] * q[0] + a.y[0] * a.wrist + a.z[0] * q[1], a.h[1] + a.x[1] * q[0] + a.y[1] * a.wrist + a.z[1] * q[1], a.h[2] + a.x[2] * q[0] + a.y[2] * a.wrist + a.z[2] * q[1]};
   }

   /** Strings it anew when something about it changed. */
   private void strapFor(Look look, Arm arm, int bead) {
      if (!look.strapped()) {
         this.strap.clear();
         this.tied = "";
         this.anchor = null;
         return;
      }

      if (this.strap.stiff != look.stiff) {
         this.strap.stiff = look.stiff;
         this.strap.wake();
      }

      boolean wear = look.worn && arm != null;
      // The look of a dress never changes: while nothing else did either, there is no need to write it all down.
      int way = !wear ? 0 : 1 | (this.flipped ? 2 : 0) | (this.r[4] > 0.7 ? 4 : 0) | (arm.y[0] > 0.0 ? 8 : 0) | (arm.wide < arm.half * 0.9 ? 16 : 0);
      if (!this.decorating && look == this.tiedLook && way == this.tiedWay && !this.tied.isEmpty()) {
         return;
      }

      this.tiedLook = look;
      this.tiedWay = way;
      String place = this.decorating + "|" + look.loop + look.style + wear + (wear && this.outside ? "|" + (arm.wide < arm.half * 0.9) : wear ? this.flipped + "|" + (this.r[4] > 0.7) + (arm.y[0] > 0.0) + (arm.wide < arm.half * 0.9) : "");
      StringBuilder key = new StringBuilder(place).append('#').append(look.strap).append(Math.round(look.length)).append('|').append(look.beadSize).append(look.repeat);
      if (look.strap.equals("own")) {
         for (Look.Bead b : look.own) {
            key.append(b.shape).append(b.color).append(b.size).append(b.mark).append(',');
         }
      } else {
         key.append(look.name).append(look.cols[0]).append(look.cols[1]).append(look.cols[2]);
      }

      String now = key.append(look.cord).toString();
      if (now.equals(this.tied)) {
         return;
      }

      boolean same = this.tied.startsWith(place + "#");
      this.tied = now;
      if (!wear) {
         this.worn = false;
         this.ring = null;
         this.strap.make(look, null, same && this.anchor != null);
         if (!same) {
            this.anchor = null;
         }

         return;
      }

      this.worn = true;
      this.ring = new Ring(arm.wide + 5.0 * this.strap.grown, arm.half + 5.0 * this.strap.grown);
      double[] a = this.hole(look);
      double best = 1.0E9;
      for (double s = 0.0; s < this.ring.long2; s += 3.0) {
         double[] w = this.onArm(this.ring.at(s));
         double d = Math.hypot(Math.hypot(w[0] - a[0], w[1] - a[1]), w[2] - a[2]);
         if (d < best) {
            best = d;
            this.ring.from = s;
         }
      }

      this.ring.reach = best * 1.05 + 3.0;
      double start = 0.0;
      if (look.strap.equals("own")) {
         double own = 0.0;
         for (Look.Bead b : look.own) {
            Beads.Shape q = Beads.SHAPES.get(b.shape);
            own += q.half() * q.r() * b.size * 2.0 * look.beadSize * this.strap.grown;
         }

         // Where round the wrist they face the player.
         double most = -1.0E9;
         for (double s = 0.0; s <= Math.max(0.0, this.ring.long2 - own); s += 4.0) {
            double f = 0.0;
            for (int u = 0; u <= 6; u++) {
               double[] q = this.ring.at(this.ring.from + s + own * u / 6.0);
               f += arm.x[2] * q[0] + arm.z[2] * q[1];
            }

            if (f > most + 0.5) {
               most = f;
               start = s;
            }
         }
      }

      this.strap.make(look, new Strap.Wear(this.outside ? this.ring.long2 * (1.03 + 0.25 * (look.length - 60.0) / 110.0) + 1.3 * this.ring.reach : this.ring.long2 * (1.08 + 0.3 * (look.length - 60.0) / 110.0) + 2.0 * this.ring.reach, this.ring.reach, start), false);
      // It begins round the arm; from there on it falls, slides and swings as it likes.
      this.strap.fresh = false;
      int n = this.strap.n;
      double all = 0.0;
      for (Strap.Hung b : this.strap.beads) {
         all += b.half() * 2.0;
      }

      double lead = Math.max(1.0, this.ring.reach);
      double loop = Math.max(1.0, all - lead * 2.0);
      double s = 0.0;
      for (int k = 0; k < n; k++) {
         double h = this.strap.beads.get(k).half();
         double m = s + h;
         s += h * 2.0;
         boolean round = m > lead && m < all - lead;
         double[] q = this.ring.at(this.ring.from + (round ? (m - lead) / loop * this.ring.long2 : 0.0));
         double[] w = this.onArm(q);
         double t = round ? 1.0 : Math.min(1.0, Math.min(m, all - m) / lead);
         this.strap.put(k, a[0] + (w[0] - a[0]) * t, a[1] + (w[1] - a[1]) * t, a[2] + (w[2] - a[2]) * t);
      }

      this.anchor = null;
   }

   private final Strap.Room around = new Strap.Room() {
      @Override
      public boolean flat() {
         return Stage.this.decorating;
      }

      @Override
      public void time(float t) {
         if (Stage.this.arm != null) {
            Stage.this.moving.between(Stage.this.before == null ? Stage.this.arm : Stage.this.before, Stage.this.arm, t);
         }
      }

      @Override
      public boolean keepOut(float[] p, int i, float r) {
         return Stage.this.keepOut(p, i, r);
      }
   };

   /** True if it lies on the arm. */
   private boolean keepOut(float[] p, int i, float rad) {
      double[] m = this.r;
      double x = p[i] - this.pos[0];
      double y = p[i + 1] - this.pos[1];
      double z = p[i + 2] - this.pos[2];
      double a = m[0] * x + m[3] * y + m[6] * z;
      double b = m[1] * x + m[4] * y + m[7] * z;
      double c = m[2] * x + m[5] * y + m[8] * z;
      double hx = Shapes.PW + 1.4 + rad;
      double hy = Shapes.PH + 1.4 + rad;
      double zf = 4.5 + rad;
      double zb = -4.9 - rad;
      if (Math.abs(a) < hx && Math.abs(b) < hy && c > zb) {
         // In the hand nothing may hang in front of the screen.
         boolean guard = !this.decorating && !this.flipped;
         if (c < zf || guard) {
            double dx = hx - Math.abs(a);
            double dy = hy - Math.abs(b);
            double df = guard ? 1.0E9 : zf - c;
            double db = c > zf ? 1.0E9 : c - zb;
            double least = Math.min(Math.min(dx, dy), Math.min(df, db));
            if (least == dx) {
               a = Math.signum(a) * hx;
            } else if (least == dy) {
               b = Math.signum(b) * hy;
            } else if (least == df) {
               c = zf;
            } else {
               c = zb;
            }

            double[] w = this.at(a, b, c);
            p[i] = (float)w[0];
            p[i + 1] = (float)w[1];
            p[i + 2] = (float)w[2];
         }
      }

      if (this.arm != null) {
         Arm q = this.moving;
         x = p[i] - q.h[0];
         y = p[i + 1] - q.h[1];
         z = p[i + 2] - q.h[2];
         a = q.x[0] * x + q.x[1] * y + q.x[2] * z;
         b = q.y[0] * x + q.y[1] * y + q.y[2] * z;
         c = q.z[0] * x + q.z[1] * y + q.z[2] * z;
         double w = Math.abs(a) - q.wide;
         double h = Math.abs(c) - q.half;
         if (this.outside && this.worn) {
            int k = Math.min(i / 3, this.strap.n - 1 - i / 3);
            // Less and less the farther down it hangs: there is no hand.
            double least = Math.min(this.stop, this.exitAt + k * rad * 1.6) - Math.max(0.0, Math.max(w, h) - 25.0);
            if (b < least) {
               b = least;
               for (int j = 0; j < 3; j++) {
                  p[i + j] = (float)(q.h[j] + q.x[j] * a + q.y[j] * b + q.z[j] * c);
               }
            }
         }

         if (b > -rad && w < rad && h < rad) {
            if (w > 0.0 && h > 0.0) {
               // Round the arm's edge.
               double far = Math.hypot(w, h);
               if (far >= rad) {
                  return false;
               }

               a = Math.signum(a) * (q.wide + w * rad / far);
               c = Math.signum(c) * (q.half + h * rad / far);
            } else if (w > h) {
               a = a < 0.0 ? -q.wide - rad : q.wide + rad;
            } else {
               c = c < 0.0 ? -q.half - rad : q.half + rad;
            }

            for (int k = 0; k < 3; k++) {
               p[i + k] = (float)(q.h[k] + q.x[k] * a + q.y[k] * b + q.z[k] * c);
            }

            return true;
         }
      }

      return false;
   }

   /** Whether the strap still goes round the arm: a very quick move might have thrown it off. */
   private boolean round() {
      Arm q = this.arm;
      double turned = 0.0;
      double along = 0.0;
      double last = 0.0;
      double first = 0.0;
      for (int k = 0; k < this.strap.n; k++) {
         double x = this.strap.p[k * 3] - q.h[0];
         double y = this.strap.p[k * 3 + 1] - q.h[1];
         double z = this.strap.p[k * 3 + 2] - q.h[2];
         double at = Math.atan2((q.z[0] * x + q.z[1] * y + q.z[2] * z) / q.half, (q.x[0] * x + q.x[1] * y + q.x[2] * z) / q.wide);
         along = Math.max(along, q.y[0] * x + q.y[1] * y + q.y[2] * z);
         if (k == 0) {
            first = at;
         } else {
            turned += Math.IEEEremainder(at - last, Math.PI * 2.0);
         }

         last = at;
      }

      turned += Math.IEEEremainder(first - last, Math.PI * 2.0);
      return Math.abs(turned) > Math.PI && along > 0.0;
   }

   private void swing(Look look, double dt, double swayX, double swayY) {
      if (this.strap.n == 0) {
         return;
      }

      double[] a = this.hole(look);
      double[] was = this.anchor == null ? a : this.anchor;
      if (Math.abs(swayX) + Math.abs(swayY) > 0.02) {
         this.strap.sway((float)-swayX, (float)-swayY, 0.0F, this.worn ? 9.0F : 30.0F);
      }

      if (Math.abs(a[0] - was[0]) + Math.abs(a[1] - was[1]) + Math.abs(a[2] - was[2]) > 150.0) {
         if (this.worn) {
            this.strap.shift((float)(a[0] - was[0]), (float)(a[1] - was[1]), (float)(a[2] - was[2]));
         } else {
            this.strap.fresh = true;
         }

         was = a;
      }

      if (this.worn && this.arm != null) {
         // The arm may move while the ring stands still.
         double d = 0.0;
         for (int i = 0; this.before != null && i < 3; i++) {
            d += Math.abs(this.arm.h[i] - this.before.h[i]) + Math.abs(this.arm.y[i] - this.before.y[i]) * 60.0 + Math.abs(this.arm.x[i] - this.before.x[i]) * 30.0;
         }

         if (d > 150.0) {
            // Another place altogether, not a movement.
            this.before = null;
         } else if (d > 0.05) {
            this.strap.wake();
         }
      }

      boolean moves = this.strap.step((float)dt, was, a, this.around);
      if (dt > 0.0 || this.before == null) {
         this.before = this.arm;
      }

      if (this.worn && this.arm != null && moves) {
         this.off = this.round() ? 0 : this.off + 1;
         if (this.off > 3) {
            this.off = 0;
            this.tied = "";
         }
      }

      this.anchor = a;
   }

   // ------------------------------------------------------------ light

   /** What is mirrored: a grey sky with a window in it. */
   private static void sky(double x, double y, double z, double[] to) {
      double u = Math.max(0.0, Math.min(1.0, (y * 0.5 + 0.5 - 0.2) / 0.75));
      u = u * u * (3.0 - 2.0 * u);
      double a = x * -0.5426 + y * 0.6117 + z * 0.5525;
      a = Math.max(0.0, Math.min(1.0, (a - 0.86) / 0.09));
      a = a * a * (3.0 - 2.0 * a) * 2.6;
      if (z > 0.0) {
         double b = Math.max(0.0, Math.min(1.0, (0.1 - Math.abs(x - 0.62)) / 0.06));
         double t = Math.max(0.0, Math.min(1.0, (y + 0.5) / 0.8));
         a += b * b * (3.0 - 2.0 * b) * t * t * (3.0 - 2.0 * t) * 0.9;
      }

      to[0] = 0.10 + 0.52 * u + a;
      to[1] = 0.11 + 0.59 * u + a;
      to[2] = 0.10 + 0.70 * u + a;
   }

   private final double[] mirror = new double[3];

   /** The color as ARGB; base: the color it has, squared; clear: 1 for a solid thing, else how solid the case is. */
   private int shade(double br, double bg, double bb, double gloss, double nx, double ny, double nz, double px, double py, double pz, double solid) {
      double l = Math.sqrt(px * px + py * py + pz * pz);
      double vx = -px / l, vy = -py / l, vz = -pz / l;
      double nv = nx * vx + ny * vy + nz * vz;
      double up = ny * 0.5 + 0.5;
      double k = Math.max(0.0, nx * -0.4506 + ny * 0.6008 + nz * 0.6609) * 0.62;
      double lr = br * (0.34 + 0.28 * up + k);
      double lg = bg * (0.33 + 0.33 * up + k);
      double lb = bb * (0.31 + 0.41 * up + k);
      sky(2.0 * nv * nx - vx, 2.0 * nv * ny - vy, 2.0 * nv * nz - vz, this.mirror);
      double f = 1.0 - Math.max(0.0, nv);
      double g = gloss * (0.055 + 0.75 * f * f * f * f * f);
      double dr = this.mirror[0] * g;
      double dg = this.mirror[1] * g;
      double db = this.mirror[2] * g;
      if (solid >= 1.0) {
         return 0xFF000000 | out(lr + dr) << 16 | out(lg + dg) << 8 | out(lb + db);
      }

      double e = 1.0 - Math.abs(nv);
      double a = solid + (1.0 - solid) * (1.0 - solid) * 0.62 * edge(e);
      double s = 0.55 + 0.45 * a;
      double all = Math.min(1.0, a + (dr + dg + db) * 0.2);
      double by = 1.0 / Math.max(all, 0.02);
      return (int)Math.round(all * 255.0) << 24 | out((lr * a + dr * s) * by) << 16 | out((lg * a + dg * s) * by) << 8 | out((lb * a + db * s) * by);
   }

   private static final float[] EDGE = new float[1026];

   static {
      for (int i = 0; i < EDGE.length; i++) {
         EDGE[i] = (float)Math.pow(i / 1024.0, 2.2);
      }
   }

   /** The power of 2.2, for 0 to 1. */
   private static double edge(double e) {
      double at = Math.max(0.0, Math.min(1.0, e)) * 1024.0;
      int i = (int)at;
      return EDGE[i] + (EDGE[i + 1] - EDGE[i]) * (at - i);
   }

   private static int out(double v) {
      return Math.min(255, (int)(Math.sqrt(Math.max(0.0, v)) * 255.0 + 0.5));
   }

   private static double square(int rgb, int shift) {
      double v = (rgb >> shift & 255) / 255.0;
      return v * v;
   }

   // ------------------------------------------------------------ building the picture

   private Shapes.Solid shell;
   private String shellKey = "";
   private Dress builtFrom;
   private int builtMoved = -1;
   private int builtColor;
   private int builtSticker;
   private int builtBead;
   private boolean builtBody;
   private double[] builtAt;

   /** Two triangles with a side in common become one piece of four corners; a triangle repeats its last. */
   private static int[] pieces(Shapes.Solid s) {
      return PIECES.computeIfAbsent(s, q -> {
         int[] i = q.i();
         int[] out = new int[i.length / 3 * 4];
         int n = 0;
         for (int t = 0; t < i.length; t += 3) {
            out[n] = i[t];
            out[n + 1] = i[t + 1];
            out[n + 2] = i[t + 2];
            out[n + 3] = i[t + 2];
            if (t + 5 < i.length && i[t + 3] == i[t] && i[t + 4] == i[t + 2]) {
               out[n + 3] = i[t + 5];
               t += 3;
            } else if (t + 5 < i.length && i[t + 3] == i[t + 2] && i[t + 4] == i[t + 1]) {
               out[n + 2] = i[t + 5];
               t += 3;
            }

            n += 4;
         }

         return java.util.Arrays.copyOf(out, n);
      });
   }

   /** For each piece the way it faces and how far along that way it lies: whether the eye sees it takes no more than that. */
   private static float[] planes(Shapes.Solid s) {
      return PLANES.computeIfAbsent(s, q -> {
         int[] ix = pieces(q);
         float[] p = q.p();
         float[] out = new float[ix.length];
         for (int i = 0; i < ix.length; i += 4) {
            int a = ix[i] * 3, b = ix[i + 1] * 3, c = ix[i + 2] * 3, d = ix[i + 3] * 3;
            double ux = p[c] - p[a], uy = p[c + 1] - p[a + 1], uz = p[c + 2] - p[a + 2];
            double wx = p[d] - p[b], wy = p[d + 1] - p[b + 1], wz = p[d + 2] - p[b + 2];
            double x = uy * wz - uz * wy, y = uz * wx - ux * wz, z = ux * wy - uy * wx;
            double l = Math.max(1.0E-12, Math.sqrt(x * x + y * y + z * z));
            out[i] = (float)(x / l);
            out[i + 1] = (float)(y / l);
            out[i + 2] = (float)(z / l);
            out[i + 3] = (float)((x * p[a] + y * p[a + 1] + z * p[a + 2]) / l);
         }

         return out;
      });
   }

   private float[] eyeP = new float[0];
   private float[] eyeN = new float[0];
   private int[] eyeC = new int[0];

   private void room(int corners) {
      if (this.eyeC.length < corners) {
         this.eyeP = new float[corners * 3];
         this.eyeN = new float[corners * 3];
         this.eyeC = new int[corners];
      }
   }

   private void build(Dress dress, boolean withBody, int sticker, int bead) {
      Look look = dress.look;
      double[] p = {this.pos[0], this.pos[1], this.pos[2], this.r[0], this.r[1], this.r[2], this.r[6], this.r[7], this.r[8]};
      int color = dev.ossphone.OssConfig.get().color();
      boolean same = !(this.decorating && this.shown < 1.0) && dress == this.builtFrom && withBody == this.builtBody && sticker == this.builtSticker && bead == this.builtBead && color == this.builtColor && this.builtAt != null;
      for (int i = 0; same && i < 9; i++) {
         same = Math.abs(p[i] - this.builtAt[i]) < (i < 3 ? 0.004 : 1.0E-5);
      }

      if (same) {
         if (this.strap.moved != this.builtMoved) {
            // The case stands still and only the strap swings.
            this.builtMoved = this.strap.moved;
            this.chain.clear();
            this.marks.clear();
            if (this.strap.n > 0) {
               this.beads(look, dress, bead);
            }
         }

         return;
      }

      this.builtFrom = dress;
      this.builtBody = withBody;
      this.builtMoved = this.strap.moved;
      this.builtSticker = sticker;
      this.builtBead = bead;
      this.builtColor = color;
      this.builtAt = p;
      this.all.forEach(Batch::clear);
      if (this.decorating) {
         this.ground();
      }

      if (withBody) {
         this.body();
      }

      if (this.strap.n > 0) {
         this.beads(look, dress, bead);
      }

      boolean back = this.showsBack() || !this.outside && -this.r[8] > -0.2;
      if (look.cased()) {
         String key = look.style + "" + (look.strapped() ? look.loop : 0);
         if (!key.equals(this.shellKey)) {
            this.shellKey = key;
            if (this.shell != null) {
               PIECES.remove(this.shell);
               PLANES.remove(this.shell);
            }

            this.shell = Shapes.shell(look.style == 'b', look.strapped() ? look.loop : 0);
         }

         this.shell(look);
      }

      if (back) {
         if (dress.under != null && !(look.cased() && look.opaque())) {
            this.sheet(this.under, UNDER_Z, look.cased() ? 0.25 : 0.55);
         }

         if (dress.on != null) {
            this.sheet(this.on, -(Shapes.BACK + 0.07), look.matte ? 0.12 : 0.55);
         }
      }

      if (sticker >= 0 && sticker < look.stickers.size() && this.showsBack()) {
         this.frame(look, look.stickers.get(sticker));
      }
   }

   /** A dark room with a light on the phone, in place of the world. */
   private void ground() {
      double z = this.pos[2] * 3.0;
      double high = -z * VIEW * 1.02;
      double wide = high * this.room.w / this.room.h;
      double cx = this.room.midX / this.room.w * 2.0;
      int alpha = (int)Math.round(250.0 * Math.min(1.0, this.shown * 1.4));
      int nx = 16;
      int ny = 10;
      for (int y = 0; y < ny; y++) {
         for (int x = 0; x < nx; x++) {
            for (int k = 0; k < 4; k++) {
               double u = (x + (k == 1 || k == 2 ? 1 : 0)) * 2.0 / nx - 1.0;
               double v = (y + (k >= 2 ? 1 : 0)) * 2.0 / ny - 1.0;
               double d = Math.min(1.0, Math.hypot((u - cx) * 0.8, (v - 0.12) * 0.8));
               d = d * d * (3.0 - 2.0 * d);
               int c = alpha << 24 | (int)(66 - 51 * d) << 16 | (int)(71 - 55 * d) << 8 | (int)(92 - 70 * d);
               this.ground.add(u * wide, v * high, z, 0.5, 0.5, c);
            }
         }
      }
   }

   private static synchronized Shapes.Solid phoneBody() {
      if (body == null) {
         dev.ossphone.render.PhoneModel model = new dev.ossphone.render.PhoneModel();
         Map<String, Integer> seen = new HashMap<>();
         java.util.ArrayList<float[]> v = new java.util.ArrayList<>();
         java.util.ArrayList<Integer> ix = new java.util.ArrayList<>();
         for (dev.ossphone.render.PhoneModel.Part part : dev.ossphone.render.PhoneModel.Part.values()) {
            float[] m = model.mesh(part);
            for (int o = 0; m != null && o < m.length; o += 6) {
               String key = part.ordinal() + "," + Math.round(m[o] * 200) + "," + Math.round(m[o + 1] * 200) + "," + Math.round(m[o + 2] * 200) + "," + Math.round(m[o + 3] * 50) + "," + Math.round(m[o + 4] * 50) + "," + Math.round(m[o + 5] * 50);
               Integer at = seen.get(key);
               if (at == null) {
                  at = v.size();
                  seen.put(key, at);
                  v.add(new float[]{m[o], m[o + 1], m[o + 2], m[o + 3], m[o + 4], m[o + 5], part.ordinal()});
               }

               ix.add(at);
            }
         }

         float[] p = new float[v.size() * 3];
         float[] n = new float[v.size() * 3];
         byte[] mat = new byte[v.size()];
         for (int i = 0; i < mat.length; i++) {
            System.arraycopy(v.get(i), 0, p, i * 3, 3);
            System.arraycopy(v.get(i), 3, n, i * 3, 3);
            mat[i] = (byte)v.get(i)[6];
         }

         body = new Shapes.Solid(p, n, mat, new float[mat.length], ix.stream().mapToInt(Integer::intValue).toArray());
      }

      return body;
   }

   /** Reads the body's shape ahead, on a thread of its own: it takes a moment. */
   public static void warm() {
      Thread.ofVirtual().start(() -> {
         try {
            phoneBody();
         } catch (RuntimeException | LinkageError e) {
            // Then it is read when it is needed.
         }
      });
   }

   private void place(Shapes.Solid s) {
      int n = s.corners();
      this.room(n);
      for (int i = 0; i < n; i++) {
         this.place(s, i);
      }
   }

   private void place(Shapes.Solid s, int corner) {
      int i = corner * 3;
      double[] m = this.r;
      float[] p = s.p();
      float[] q = s.n();
      double x = p[i], y = p[i + 1], z = p[i + 2];
      this.eyeP[i] = (float)(m[0] * x + m[1] * y + m[2] * z + this.pos[0]);
      this.eyeP[i + 1] = (float)(m[3] * x + m[4] * y + m[5] * z + this.pos[1]);
      this.eyeP[i + 2] = (float)(m[6] * x + m[7] * y + m[8] * z + this.pos[2]);
      x = q[i];
      y = q[i + 1];
      z = q[i + 2];
      this.eyeN[i] = (float)(m[0] * x + m[1] * y + m[2] * z);
      this.eyeN[i + 1] = (float)(m[3] * x + m[4] * y + m[5] * z);
      this.eyeN[i + 2] = (float)(m[6] * x + m[7] * y + m[8] * z);
   }

   /** How much the corner looks towards the eye. */
   private double seen(int i) {
      float[] p = this.eyeP;
      float[] n = this.eyeN;
      return -(p[i * 3] * n[i * 3] + p[i * 3 + 1] * n[i * 3 + 1] + p[i * 3 + 2] * n[i * 3 + 2]);
   }

   private void corner(Batch to, int i) {
      to.add(this.eyeP[i * 3], this.eyeP[i * 3 + 1], this.eyeP[i * 3 + 2], 0.5, 0.5, this.eyeC[i]);
   }

   private static final double[] GLOSS = {1.1, 0.5, 1.2, 0.6, 1.2, 1.6, 0.3, 1.0};

   private void body() {
      Shapes.Solid s = phoneBody();
      this.place(s);
      dev.ossphone.OssConfig cfg = dev.ossphone.OssConfig.get();
      int[] colors = {cfg.frameColor(), cfg.backColor(), 0x0C0C0E, cfg.backColor(), 0x2B2B30, 0x0A0C16, 0xF2ECD8, cfg.frameColor()};
      int n = s.corners();
      for (int i = 0; i < n; i++) {
         if (this.seen(i) > -12.0) {
            int c = colors[s.m()[i]];
            int o = i * 3;
            this.eyeC[i] = this.shade(square(c, 16), square(c, 8), square(c, 0), GLOSS[s.m()[i]], this.eyeN[o], this.eyeN[o + 1], this.eyeN[o + 2], this.eyeP[o], this.eyeP[o + 1], this.eyeP[o + 2], 1.0);
         }
      }

      int[] ix = pieces(s);
      for (int i = 0; i < ix.length; i += 4) {
         if (this.seen(ix[i]) > 0.0 || this.seen(ix[i + 1]) > 0.0 || this.seen(ix[i + 2]) > 0.0 || this.seen(ix[i + 3]) > 0.0) {
            for (int k = 0; k < 4; k++) {
               // What just turns away has no color yet.
               if (this.seen(ix[i + k]) <= -12.0) {
                  this.eyeC[ix[i + k]] = this.eyeC[ix[i + (this.seen(ix[i]) > -12.0 ? 0 : this.seen(ix[i + 1]) > -12.0 ? 1 : 2)]];
               }

               this.corner(this.solid, ix[i + k]);
            }
         }
      }
   }

   private void shell(Look look) {
      Shapes.Solid s = this.shell;
      double solid = look.opaque() ? 1.0 : look.solid;
      double gloss = look.matte ? 0.12 : 1.0;
      int n = s.corners();
      this.room(n);
      int[] ix = pieces(s);
      float[] planes = planes(s);
      double[] m = this.r;
      // Where the eye is, seen from the phone.
      double ex = -(m[0] * this.pos[0] + m[3] * this.pos[1] + m[6] * this.pos[2]);
      double ey = -(m[1] * this.pos[0] + m[4] * this.pos[1] + m[7] * this.pos[2]);
      double ez = -(m[2] * this.pos[0] + m[5] * this.pos[1] + m[8] * this.pos[2]);
      Batch to = solid < 1.0 ? this.clear : this.solid;
      float[] q = s.p();
      boolean fromFront = this.outside ? !this.showsBack() : this.r[8] > 0.3;
      if (this.sides.length < ix.length / 4) {
         this.sides = new byte[ix.length / 4];
      }

      if (this.wanted.length < n) {
         this.wanted = new byte[n];
      }

      // Which pieces are seen, and from which side: only their corners need a color.
      java.util.Arrays.fill(this.wanted, 0, n, (byte)0);
      for (int i = 0; i < ix.length; i += 4) {
         double f = planes[i] * ex + planes[i + 1] * ey + planes[i + 2] * ez - planes[i + 3];
         // From the front the phone itself hides the inside of the back.
         byte side = (byte)(f > 0.0 ? 1 : f < 0.0 && solid < 1.0 && !(fromFront && q[ix[i] * 3 + 2] < 0.0F) ? 2 : 0);
         this.sides[i / 4] = side;
         for (int k = 0; k < 4; k++) {
            this.wanted[ix[i + k]] |= side;
         }
      }

      int[] front = this.eyeC;
      int[] inner = solid < 1.0 ? new int[n] : null;
      double[] main = {square(look.color, 16), square(look.color, 8), square(look.color, 0)};
      double[] edge = {square(look.corner, 16), square(look.corner, 8), square(look.corner, 0)};
      for (int i = 0; i < n; i++) {
         if (this.wanted[i] == 0) {
            continue;
         }

         this.place(s, i);
         float w = s.w()[i];
         double br = main[0] * (1 - w) + edge[0] * w;
         double bg = main[1] * (1 - w) + edge[1] * w;
         double bb = main[2] * (1 - w) + edge[2] * w;
         int o = i * 3;
         if ((this.wanted[i] & 1) != 0) {
            front[i] = this.shade(br, bg, bb, gloss, this.eyeN[o], this.eyeN[o + 1], this.eyeN[o + 2], this.eyeP[o], this.eyeP[o + 1], this.eyeP[o + 2], solid);
         }

         if ((this.wanted[i] & 2) != 0) {
            inner[i] = this.shade(br, bg, bb, gloss, -this.eyeN[o], -this.eyeN[o + 1], -this.eyeN[o + 2], this.eyeP[o], this.eyeP[o + 1], this.eyeP[o + 2], solid);
         }
      }

      for (int i = 0; inner != null && i < ix.length; i += 4) {
         if (this.sides[i / 4] == 2) {
            for (int k = 3; k >= 0; k--) {
               int c = ix[i + k];
               to.add(this.eyeP[c * 3], this.eyeP[c * 3 + 1], this.eyeP[c * 3 + 2], 0.5, 0.5, inner[c]);
            }
         }
      }

      for (int i = 0; i < ix.length; i += 4) {
         if (this.sides[i / 4] == 1) {
            for (int k = 0; k < 4; k++) {
               this.corner(to, ix[i + k]);
            }
         }
      }
   }

   private byte[] sides = new byte[0];
   private byte[] wanted = new byte[0];

   private int white(double nx, double ny, double nz, double[] at, double gloss) {
      return this.shade(1, 1, 1, gloss, nx, ny, nz, at[0], at[1], at[2], 1.0);
   }

   private void sheet(Batch to, double z, double gloss) {
      double w = Art.WIDE / 2.0;
      double h = Art.HIGH / 2.0;
      double nx = -this.r[2], ny = -this.r[5], nz = -this.r[8];
      int steps = 6;
      for (int y = 0; y < steps; y++) {
         for (int x = 0; x < 3; x++) {
            for (int k = 0; k < 4; k++) {
               double u = (x + (k == 1 || k == 2 ? 1 : 0)) / 3.0;
               double v = (y + (k >= 2 ? 1 : 0)) / (double)steps;
               // Seen from the back, so its left is the phone's right. Going round as the eye sees it.
               double[] at = this.at(w - u * 2.0 * w, h - v * 2.0 * h, z);
               to.add(at[0], at[1], at[2], u, v, this.white(nx, ny, nz, at, gloss));
            }
         }
      }

      // Counter-clockwise from the back.
      for (int i = 0; i < to.n; i += 4) {
         swap(to, i + 1, i + 3);
      }
   }

   private static void swap(Batch b, int i, int j) {
      for (int k = 0; k < 5; k++) {
         float t = b.v[i * 5 + k];
         b.v[i * 5 + k] = b.v[j * 5 + k];
         b.v[j * 5 + k] = t;
      }

      int t = b.c[i];
      b.c[i] = b.c[j];
      b.c[j] = t;
   }

   // ------------------------------------------------------------ beads

   private static Shapes.Solid shape(String id) {
      synchronized (BEADS) {
         return BEADS.computeIfAbsent(id, Shapes::bead);
      }
   }

   private void one(Shapes.Solid s, double[] at, double[] y, double[] z, double fx, double fy, double fz, int color, double gloss) {
      double[] x = {y[1] * z[2] - y[2] * z[1], y[2] * z[0] - y[0] * z[2], y[0] * z[1] - y[1] * z[0]};
      int n = s.corners();
      this.room(n);
      float[] p = s.p();
      float[] q = s.n();
      double br = square(color, 16), bg = square(color, 8), bb = square(color, 0);
      double away = len(at);
      int[] ix = pieces(s);
      if (this.wanted.length < n) {
         this.wanted = new byte[n];
      }

      java.util.Arrays.fill(this.wanted, 0, n, (byte)0);
      float[] planes = planes(s);
      // Where the eye is, seen from the bead.
      double ex = -(x[0] * at[0] + x[1] * at[1] + x[2] * at[2]) / fx;
      double ey = -(y[0] * at[0] + y[1] * at[1] + y[2] * at[2]) / fy;
      double ez = -(z[0] * at[0] + z[1] * at[1] + z[2] * at[2]) / fz;
      for (int i = 0; i < ix.length; i += 4) {
         if (planes[i] * ex + planes[i + 1] * ey + planes[i + 2] * ez > planes[i + 3]) {
            for (int k = 0; k < 4; k++) {
               int j = ix[i + k];
               if (this.wanted[j] == 0) {
                  // Only what is seen needs a color.
                  this.wanted[j] = 1;
                  int o = j * 3;
                  double a = p[o] * fx, b = p[o + 1] * fy, c = p[o + 2] * fz;
                  double na = q[o] / fx, nb = q[o + 1] / fy, nc = q[o + 2] / fz;
                  double nx = x[0] * na + y[0] * nb + z[0] * nc, ny = x[1] * na + y[1] * nb + z[1] * nc, nz = x[2] * na + y[2] * nb + z[2] * nc;
                  double l = Math.sqrt(nx * nx + ny * ny + nz * nz);
                  double px = at[0] + x[0] * a + y[0] * b + z[0] * c, py = at[1] + x[1] * a + y[1] * b + z[1] * c, pz = at[2] + x[2] * a + y[2] * b + z[2] * c;
                  this.eyeP[o] = (float)px;
                  this.eyeP[o + 1] = (float)py;
                  this.eyeP[o + 2] = (float)pz;
                  if (this.outside ? nx * px + ny * py + nz * pz < 0.6 * l * away : nz > -0.6 * l) {
                     this.eyeC[j] = this.shade(br, bg, bb, gloss, nx / l, ny / l, nz / l, px, py, pz, 1.0);
                  } else {
                     this.eyeC[j] = 0xFF000000;
                  }
               }

               this.corner(this.chain, j);
            }
         }
      }
   }

   private void cord(double[] a, double[] b, double wide, int color) {
      double[] d = {b[0] - a[0], b[1] - a[1], b[2] - a[2]};
      double l = len(d);
      if (l < 0.01) {
         return;
      }

      double[] y = {d[0] / l, d[1] / l, d[2] / l};
      double[] mid = {(a[0] + b[0]) / 2, (a[1] + b[1]) / 2, (a[2] + b[2]) / 2};
      this.one(shape("cord"), mid, y, this.towards(y, mid), wide, l / 2 + wide * 0.35, wide, color, 0.35);
   }

   /** As much towards the eye as the cord allows. */
   private static double[] forward(double[] y) {
      return Math.abs(y[2]) > 0.995 ? Shapes.norm(-y[1] * y[0], 1 - y[1] * y[1], -y[1] * y[2]) : Shapes.norm(-y[2] * y[0], -y[2] * y[1], 1 - y[2] * y[2]);
   }

   private double[] towards(double[] y, double[] at) {
      if (!this.outside) {
         return forward(y);
      }

      double l = len(at);
      double d = -(y[0] * at[0] + y[1] * at[1] + y[2] * at[2]) / l;
      return Math.abs(d) > 0.995 ? Shapes.norm(1 - y[0] * y[0], -y[0] * y[1], -y[0] * y[2]) : Shapes.norm(-at[0] / l - y[0] * d, -at[1] / l - y[1] * d, -at[2] / l - y[2] * d);
   }

   private double[] bead(int k) {
      return new double[]{this.strap.p[k * 3], this.strap.p[k * 3 + 1], this.strap.p[k * 3 + 2]};
   }

   private void beads(Look look, Dress dress, int chosen) {
      int n = this.strap.n;
      double[] a = this.anchor == null ? this.hole(look) : this.anchor;
      boolean rope = look.strap.equals("rope");
      double wide = (rope ? 2.35 * look.beadSize : 0.62) * this.strap.grown;
      // The cord goes through the eye: one strand in front of its rim, one behind.
      Shapes.Eye e = Shapes.eyeAt(look.style == 'b', look.loop);
      double q = (rope ? 0.9 : 0.62) * (this.strap.grown + 1.0) * 0.5;
      double h = 1.05 + q * 0.8;
      for (int f = -1; f <= 1; f += 2) {
         double[][] w = new double[3][];
         double[] out = {0.45, 0.6, Shapes.EYE_RIM - 0.1};
         for (int i = 0; i < 3; i++) {
            w[i] = this.at(e.at()[0] + e.pull()[0] * out[i], e.at()[1] + e.pull()[1] * out[i], e.at()[2] + (i == 0 ? 0 : f * h));
         }

         this.cord(w[0], w[1], q, look.cord);
         this.cord(w[1], w[2], q, look.cord);
         this.cord(w[2], a, q, look.cord);
      }

      for (int k = 0; k < n; k++) {
         Strap.Hung b = this.strap.beads.get(k);
         double[] c = this.bead(k);
         double[] from = k > 0 ? this.bead(k - 1) : a;
         double[] to = k < n - 1 ? this.bead(k + 1) : a;
         double[] y = Shapes.norm(to[0] - from[0], to[1] - from[1], to[2] - from[2]);
         if (y[1] < 0) {
            y = new double[]{-y[0], -y[1], -y[2]};
         }

         double[] z = this.towards(y, c);
         if (b.shape() != null) {
            Beads.Shape s = Beads.SHAPES.get(b.shape());
            boolean on = chosen >= 0 && b.of() == chosen;
            double r = b.r() * (on ? 1.14 : 1.0);
            int color = b.color();
            if (on) {
               color = 0;
               for (int i = 0; i <= 16; i += 8) {
                  color |= (int)((b.color() >> i & 255) * 0.75 + 64) << i;
               }
            }

            this.one(shape(b.shape()), c, y, z, r * s.fx(), r * s.fy(), r * s.fz(), color, 0.85);
            if (!b.mark().isEmpty() && s.face() > 0.0F) {
               this.mark(b, s, dress.marked.indexOf(b.mark()), c, y, z, r);
            }
         }

         if (!rope) {
            if (k == 0) {
               this.cord(a, c, wide, look.cord);
            }

            this.cord(c, to, wide, look.cord);
         } else if (k == 0 || k == n - 1) {
            this.cord(a, c, wide, look.cord);
         }
      }
   }

   /** A letter or picture on the side that looks to the eye, laid on the bead's own shape. */
   private void mark(Strap.Hung b, Beads.Shape s, int cell, double[] at, double[] y, double[] z, double r) {
      if (cell < 0) {
         return;
      }

      double[] x = {y[1] * z[2] - y[2] * z[1], y[2] * z[0] - y[0] * z[2], y[0] * z[1] - y[1] * z[0]};
      boolean picture = Look.picture(b.mark());
      int ink = picture ? 0xFFFFFF : Art.dark(b.color()) ? 0xEBEBEB : 0x282B36;
      double k = s.face();
      double half = Math.min(k, b.shape().equals("cube") ? 0.86 : k);
      int steps = Shapes.ring(b.shape()) == null ? 4 : 1;
      double cx = (cell + 2) % Dress.CELLS;
      double cy = (cell + 2) / Dress.CELLS;
      for (int i = 0; i < steps * steps; i++) {
         for (int c = 0; c < 4; c++) {
            double u = (i % steps + (c == 1 || c == 2 ? 1 : 0)) * 2.0 / steps - 1.0;
            double v = (i / steps + (c >= 2 ? 1 : 0)) * 2.0 / steps - 1.0;
            double px = u * half * s.fx();
            double py = v * half * s.fx();
            double qx = u * half;
            double qy = py / s.fy();
            double qz = switch (b.shape()) {
               case "cube" -> Math.pow(Math.max(0.0, 1.0 - Math.pow(Math.abs(qx), 7) - Math.pow(Math.abs(qy), 7)), 1.0 / 7.0);
               case "ball", "oval" -> Math.sqrt(Math.max(0.0, 1.0 - qx * qx - qy * qy));
               default -> Shapes.deep(b.shape()) * 1.15;
            };
            double pz = qz * s.fz() + 0.03;
            double[] w = new double[3];
            for (int d = 0; d < 3; d++) {
               w[d] = at[d] + (x[d] * px + y[d] * py + z[d] * pz) * r;
            }

            double[] nn = steps == 1 ? z : Shapes.norm(x[0] * qx * 0.6 + y[0] * qy * 0.6 + z[0], x[1] * qx * 0.6 + y[1] * qy * 0.6 + z[1], x[2] * qx * 0.6 + y[2] * qy * 0.6 + z[2]);
            int color = this.shade(square(ink, 16), square(ink, 8), square(ink, 0), picture ? 0.4 : 0.5, nn[0], nn[1], nn[2], w[0], w[1], w[2], 1.0);
            double tu = (cx + 0.5 + u * half / k * 0.5) / Dress.CELLS;
            double tv = (cy + 0.5 - v * half / k * 0.5) / Dress.CELLS;
            this.marks.add(w[0], w[1], w[2], tu, tv, color);
         }
      }
   }

   // ------------------------------------------------------------ the chosen sticker, and what the mouse points at

   private double backZ(Look look) {
      return look.cased() ? -Shapes.BACK : UNDER_Z;
   }

   /** Millimetres that one unit of the window covers where the phone is. */
   private double unit() {
      return -this.pos[2] * 2.0 * VIEW / this.room.h;
   }

   private static double[][] corners(Look.Sticker s, double half) {
      double c = Math.cos(s.turn), n = Math.sin(s.turn);
      double[][] o = {{-half, half}, {half, half}, {half, -half}, {-half, -half}};
      for (double[] p : o) {
         double a = p[0], b = p[1];
         p[0] = s.u + a * c + b * n;
         p[1] = s.v - a * n + b * c;
      }

      return o;
   }

   private void frame(Look look, Look.Sticker s) {
      double z = this.backZ(look) - 0.4;
      double[][] p = corners(s, s.size * 0.56);
      double px = this.unit();
      double wide = px * 0.9;
      for (int i = 0; i < 4; i++) {
         double[] a = p[i];
         double[] b = p[(i + 1) % 4];
         double l = Math.hypot(b[0] - a[0], b[1] - a[1]);
         double dx = (b[0] - a[0]) / l, dy = (b[1] - a[1]) / l;
         int n = Math.max(1, (int)Math.round(l / (px * 9.0)));
         for (int k = 0; k < n; k++) {
            double from = l * k / n, to = from + l / n * 0.58;
            this.flat(this.frame, a[0] + dx * from, a[1] + dy * from, a[0] + dx * to, a[1] + dy * to, wide * 2.1, z, 0x70000000);
            this.flat(this.frame, a[0] + dx * from, a[1] + dy * from, a[0] + dx * to, a[1] + dy * to, wide, z - 0.05, 0xFFFFFFFF);
         }
      }

      for (int i = 0; i < 2; i++) {
         double[] a = p[i * 2];
         double h = px * 15.0;
         for (int k = 0; k < 4; k++) {
            double u = k == 1 || k == 2 ? 1 : 0;
            double v = k >= 2 ? 1 : 0;
            double[] w = this.at(-(a[0] + (u * 2 - 1) * h), a[1] - (v * 2 - 1) * h, z - 0.3);
            this.handles.add(w[0], w[1], w[2], (i + 0.02 + u * 0.96) / Dress.CELLS, (0.02 + v * 0.96) / Dress.CELLS, 0xFFFFFFFF);
         }

         swap(this.handles, this.handles.n - 3, this.handles.n - 1);
      }
   }

   private void flat(Batch to, double u0, double v0, double u1, double v1, double wide, double z, int color) {
      double l = Math.hypot(u1 - u0, v1 - v0);
      double ox = -(v1 - v0) / l * wide / 2, oy = (u1 - u0) / l * wide / 2;
      double[][] c = {{u0 + ox, v0 + oy}, {u0 - ox, v0 - oy}, {u1 - ox, v1 - oy}, {u1 + ox, v1 + oy}};
      for (double[] q : c) {
         double[] w = this.at(-q[0], q[1], z);
         to.add(w[0], w[1], w[2], 0.5, 0.5, color);
      }
   }

   /** Where a point of the window lies on the back: right and up from its middle, or null. */
   public double[] onBack(Look look, double x, double y) {
      double w = this.room.w, h = this.room.h;
      double dx = (x / w * 2 - 1) * VIEW * w / h, dy = (1 - y / h * 2) * VIEW, dz = -1;
      double[] m = this.r;
      double lz = m[2] * dx + m[5] * dy + m[8] * dz;
      if (lz < 0.08) {
         return null;
      }

      double oz = -(m[2] * this.pos[0] + m[5] * this.pos[1] + m[8] * this.pos[2]);
      double t = (this.backZ(look) - oz) / lz;
      if (t <= 0) {
         return null;
      }

      double px = dx * t - this.pos[0], py = dy * t - this.pos[1], pz = dz * t - this.pos[2];
      return new double[]{-(m[0] * px + m[3] * py + m[6] * pz), m[1] * px + m[4] * py + m[7] * pz};
   }

   /** Which sticker is there, the uppermost first, or -1. */
   public static int sticker(Look look, double[] at) {
      if (at == null) {
         return -1;
      }

      for (int pass = 0; pass < 2; pass++) {
         for (int i = look.stickers.size() - 1; i >= 0; i--) {
            Look.Sticker s = look.stickers.get(i);
            boolean deep = look.cased() && s.under;
            if (deep == (pass == 1) && !(deep && look.opaque())) {
               double x = at[0] - s.u, y = at[1] - s.v, c = Math.cos(s.turn), n = Math.sin(s.turn);
               if (Math.max(Math.abs(x * c - y * n), Math.abs(x * n + y * c)) < s.size * 0.55) {
                  return i;
               }
            }
         }
      }

      return -1;
   }

   /** 0: the handle that removes the chosen sticker, 1: the one that turns it, else -1. */
   public int handle(Look look, int sticker, double x, double y) {
      double[] at = sticker >= 0 && sticker < look.stickers.size() && this.showsBack() ? this.onBack(look, x, y) : null;
      if (at != null) {
         double[][] p = corners(look.stickers.get(sticker), look.stickers.get(sticker).size * 0.56);
         for (int i = 1; i >= 0; i--) {
            if (Math.hypot(p[i * 2][0] - at[0], p[i * 2][1] - at[1]) < this.unit() * 17.0) {
               return i;
            }
         }
      }

      return -1;
   }

   /** Which bead of the player's own string is there, or -1. */
   public int beadAt(double x, double y) {
      int best = -1;
      double least = 1.0E9;
      double h = this.room.h;
      for (int i = 0; i < this.strap.n; i++) {
         Strap.Hung b = this.strap.beads.get(i);
         if (b.of() >= 0) {
            double[] p = this.bead(i);
            double w = h / 2 / (-p[2] * VIEW);
            double d = Math.hypot(this.room.w / 2 + p[0] * w - x, h / 2 - p[1] * w - y);
            if (d < Math.max(11.0, b.r() * w * 1.15) && d - p[2] * 0.001 < least) {
               least = d - p[2] * 0.001;
               best = b.of();
            }
         }
      }

      return best;
   }

   /** The phone's place for the screen: from its millimetres to the eye's, 16 numbers, column by column. */
   public float[] matrix() {
      double[] m = this.r;
      return new float[]{(float)m[0], (float)m[3], (float)m[6], 0, (float)m[1], (float)m[4], (float)m[7], 0, (float)m[2], (float)m[5], (float)m[8], 0, (float)this.pos[0], (float)this.pos[1], (float)this.pos[2], 1};
   }

   /** Nothing has to be drawn anew. */
   public boolean resting() {
      return !this.strap.awake || this.strap.n == 0;
   }
}
