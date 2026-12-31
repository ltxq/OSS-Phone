package dev.ossphone.rush;

import dev.ossphone.os.Device;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/** What a game needs to paint a place in 3D: a camera, blocks, round things, people in their skins, clouds and small sparks. */
public abstract class Scene {
   private static final float CLOUD = 12.0F;
   protected final int w;
   protected final int h;
   private final Raster r;
   private final double fine;
   private final Runner runner;
   private final Map<String, Tex> textures = new HashMap<>();
   private final Map<String, Long> asked = new HashMap<>();
   private final float[] v = new float[20];
   private BufferedImage skinImage;
   private Tex skin;
   private boolean slim;
   private static final String[] LOOKS = {"wide/steve", "slim/alex", "wide/kai", "slim/noor", "wide/efe", "slim/makena", "wide/zuri", "slim/sunny", "wide/ari"};
   private final Tex[] others = new Tex[9];
   private float manX;
   private float manY;
   private float manZ;
   // The camera.
   protected double eyeX;
   protected double eyeY;
   protected double eyeZ;
   protected double yaw;
   protected double pitch;
   protected double focal;
   /** Wider or longer views, for a screen that lies on its side. */
   protected double lens = 1.0;
   private int haze;
   private float hazeFrom;
   private float hazeTo;

   /** The image has {@code fine} times as many dots each way; every place on it still counts in w and h. */
   protected Scene(int w, int h, double fine) {
      this.w = w;
      this.h = h;
      this.fine = fine;
      this.r = new Raster((int)Math.round(w * fine), (int)Math.round(h * fine));
      this.runner = new Runner(this.r);
   }

   public BufferedImage image() {
      return this.r.image();
   }

   /** Forgets the pictures, so that another resource pack shows. */
   public void refresh() {
      this.textures.clear();
      this.asked.clear();
   }

   // ------------------------------------------------------------ camera

   protected void look(double x, double y, double z, double yaw, double pitch, double focal) {
      this.eyeX = x;
      this.eyeY = y;
      this.eyeZ = z;
      this.yaw = yaw;
      this.pitch = pitch;
      this.focal = focal * this.lens;
      this.r.camera((float)x, (float)y, (float)z, (float)yaw, (float)pitch, (float)(this.focal * this.fine));
   }

   protected void lookAt(double x, double y, double z, double tx, double ty, double tz, double focal) {
      double dx = tx - x;
      double dz = tz - z;
      this.look(x, y, z, Math.atan2(dx, dz), Math.atan2(y - ty, Math.hypot(dx, dz)), focal);
   }

   /** The sky, and how things fade into the distance. */
   protected void sky(int top, int horizon, double fogFrom, double fogTo) {
      this.haze = horizon;
      this.hazeFrom = (float)fogFrom;
      this.hazeTo = (float)fogTo;
      this.r.begin(top, horizon, (float)fogFrom, (float)fogTo);
   }

   protected void darken(double how) {
      this.r.darken((float)how);
   }

   /** Where a place is on the image: x, y and how big a metre is there; null behind the camera. */
   public double[] project(double x, double y, double z) {
      double dx = x - this.eyeX;
      double dy = y - this.eyeY;
      double dz = z - this.eyeZ;
      double ahead = dx * Math.sin(this.yaw) + dz * Math.cos(this.yaw);
      double side = dx * Math.cos(this.yaw) - dz * Math.sin(this.yaw);
      double up = dy * Math.cos(this.pitch) + ahead * Math.sin(this.pitch);
      double deep = ahead * Math.cos(this.pitch) - dy * Math.sin(this.pitch);
      return deep < 0.2 ? null : new double[]{this.w * 0.5 + side * this.focal / deep, this.h * 0.5 - up * this.focal / deep, this.focal / deep};
   }

   /** Something this big can't be seen from here. */
   protected boolean hidden(double x, double y, double z, double size) {
      double dx = x - this.eyeX;
      double dy = y - this.eyeY;
      double dz = z - this.eyeZ;
      double ahead = dx * Math.sin(this.yaw) + dz * Math.cos(this.yaw);
      double side = dx * Math.cos(this.yaw) - dz * Math.sin(this.yaw);
      double up = dy * Math.cos(this.pitch) + ahead * Math.sin(this.pitch);
      double deep = ahead * Math.cos(this.pitch) - dy * Math.sin(this.pitch);
      double wide = deep * this.w * 0.5 / this.focal + size * 1.5;
      double high = deep * this.h * 0.5 / this.focal + size * 1.5;
      return deep < -size || Math.abs(side) > wide || Math.abs(up) > high;
   }

   // ------------------------------------------------------------ pictures

   /** "block/stone"; "block/water_still#3F76E4" in that colour; "#FF0000" just the colour. */
   private Tex tex(String name) {
      if (name == null) {
         return null;
      }

      Tex t = this.textures.get(name);
      Long wait = this.asked.get(name);
      if (t != null && (wait == null || System.currentTimeMillis() < wait)) {
         return t;
      }

      int hash = name.indexOf('#');
      int color = hash >= 0 ? Integer.parseInt(name.substring(hash + 1), 16) : 0xFFFFFF;
      if (hash == 0) {
         t = Tex.flat(color);
      } else {
         BufferedImage image = Device.get().texture(hash > 0 ? name.substring(0, hash) : name);
         if (image != null) {
            t = Tex.of(image, color);
            this.asked.remove(name);
         } else {
            // The game gives pictures a moment later.
            t = t != null ? t : Tex.plain(hash > 0 ? darker(color) : this.plain(name));
            this.asked.put(name, System.currentTimeMillis() + 500L);
         }
      }

      this.textures.put(name, t);
      return t;
   }

   private static int darker(int c) {
      return (c >> 16 & 255) * 3 / 4 << 16 | (c >> 8 & 255) * 3 / 4 << 8 | (c & 255) * 3 / 4;
   }

   /** The colour of a picture as long as it is not there. */
   protected abstract int plain(String name);

   /** The picture is there, not just its colour. */
   protected boolean has(String name) {
      this.tex(name);
      return !this.asked.containsKey(name);
   }

   // ------------------------------------------------------------ flat things

   protected void sheer(int how) {
      this.r.sheer = how;
   }

   private void put(int i, double x, double y, double z, double u, double vv) {
      this.v[i * 5] = (float)x;
      this.v[i * 5 + 1] = (float)y;
      this.v[i * 5 + 2] = (float)z;
      this.v[i * 5 + 3] = (float)u;
      this.v[i * 5 + 4] = (float)vv;
   }

   /** Four corners, clockwise from the top left as seen; the picture {@code u} by {@code vv} times on it. */
   protected void face(String t, double shade, boolean both, double x0, double y0, double z0, double x1, double y1, double z1, double x2, double y2, double z2, double x3, double y3, double z3, double u, double vv) {
      this.put(0, x0, y0, z0, 0.0, 0.0);
      this.put(1, x1, y1, z1, u, 0.0);
      this.put(2, x2, y2, z2, u, vv);
      this.put(3, x3, y3, z3, 0.0, vv);
      this.r.face(this.tex(t), (float)shade, both, true, this.v);
   }

   /** Ground with a height at each corner (left far, right far, right near, left near), the picture lying still in the world. */
   protected void ground(String t, double shade, double x0, double x1, double z0, double z1, double lf, double rf, double rn, double ln, double size) {
      this.put(0, x0, lf, z1, x0 / size, -z1 / size);
      this.put(1, x1, rf, z1, x1 / size, -z1 / size);
      this.put(2, x1, rn, z0, x1 / size, -z0 / size);
      this.put(3, x0, ln, z0, x0 / size, -z0 / size);
      this.r.face(this.tex(t), (float)shade, true, true, this.v);
   }

   /** Ground that was painted before, over hills: finer where it is near. */
   protected void land(Land m, double reach, double finest, double now) {
      this.r.detail[0] = this.tex("block/grass_block_top#FFFFFF");
      this.r.detail[1] = this.tex("block/sand");
      this.r.detail[2] = this.tex("block/water_still#FFFFFF");
      this.r.time = (float)(now % 1000.0);
      this.r.land = m;
      double near = Math.max(finest, (this.eyeY - m.shape.height(this.eyeX, this.eyeZ)) * 0.12);
      double size = 32.0;
      int cx = (int)Math.floor(this.eyeX / size);
      int cz = (int)Math.floor(this.eyeZ / size);
      int n = (int)Math.ceil(reach / size);
      for (int i = -n; i <= n; i++) {
         for (int k = -n; k <= n; k++) {
            this.square(m, (cx + i) * size, (cz + k) * size, size, near, finest);
         }
      }

      this.r.land = null;
   }

   /** How many times its own size a square of ground is away before it is not cut into four any more. */
   protected double keen = 6.5;

   private void square(Land m, double x, double z, double size, double near, double finest) {
      double c = size * 0.5;
      double y = m.shape.height(x + c, z + c);
      if (this.hidden(x + c, y, z + c, size)) {
         return;
      }

      double d = Math.max(Math.abs(x + c - this.eyeX), Math.abs(z + c - this.eyeZ));
      if (size > near && d < size * this.keen + 2.0 && size > finest) {
         this.square(m, x, z, c, near, finest);
         this.square(m, x + c, z, c, near, finest);
         this.square(m, x, z + c, c, near, finest);
         this.square(m, x + c, z + c, c, near, finest);
         return;
      }

      double x1 = x + size;
      double z1 = z + size;
      double lf = this.lies(m, x, z1, size);
      double rf = this.lies(m, x1, z1, size);
      double rn = this.lies(m, x1, z, size);
      double ln = this.lies(m, x, z, size);
      this.put(0, x, lf, z1, x, z1);
      this.put(1, x1, rf, z1, x1, z1);
      this.put(2, x1, rn, z, x1, z);
      this.put(3, x, ln, z, x, z);
      if (Math.abs(lf + rn - rf - ln) < 0.004 * size) {
         this.r.face(null, 1.0F, true, true, this.v);
         return;
      }

      // Four corners that are not level with each other are two triangles, or the hill would show teeth.
      this.put(2, x, ln, z, x, z);
      this.r.face(null, 1.0F, true, true, this.v);
      this.put(0, x1, rf, z1, x1, z1);
      this.put(1, x1, rn, z, x1, z);
      this.r.face(null, 1.0F, true, true, this.v);
   }

   /**
    * How high a corner of a square of this size lies. The further away, the more it lies like the square of twice the size
    * would: where the bigger ones begin both are the same, so nothing jumps while driving and no gap shows between them.
    */
   private double lies(Land m, double x, double z, double size) {
      double y = m.shape.height(x, z);
      double d = Math.max(Math.abs(x - this.eyeX), Math.abs(z - this.eyeZ));
      double from = (this.keen + 0.5) * size + 2.0;
      double t = (d - from) / ((this.keen * 2.0 - 1.0) * size + 2.0 - from);
      double ox = (Math.round(x / size) & 1L) * size;
      double oz = (Math.round(z / size) & 1L) * size;
      if (size >= 32.0 || t <= 0.0 || ox == 0.0 && oz == 0.0) {
         return y;
      }

      double wide = (m.shape.height(x - ox, z - oz) + m.shape.height(x + ox, z + oz)) * 0.5;
      return y + (wide - y) * Math.min(1.0, t);
   }

   protected void floor(String t, double shade, double x0, double x1, double y, double z0, double z1, double size) {
      this.ground(t, shade, x0, x1, z0, z1, y, y, y, y, size);
   }

   /** Darker ground. */
   protected void shadow(double x, double y, double z, double rx, double rz, double shade) {
      this.face(null, shade, true, x - rx, y, z + rz, x + rx, y, z + rz, x + rx, y, z - rz, x - rx, y, z - rz, 1.0, 1.0);
   }

   protected void block(String t, double x0, double y0, double z0, double x1, double y1, double z1) {
      this.block(t, t, 1.0, x0, y0, z0, x1, y1, z1);
   }

   protected void block(String t, String top, double light, double x0, double y0, double z0, double x1, double y1, double z1) {
      double a = x1 - x0;
      double b = y1 - y0;
      double c = z1 - z0;
      if (this.eyeZ < z0) {
         this.face(t, 0.82 * light, false, x0, y1, z0, x1, y1, z0, x1, y0, z0, x0, y0, z0, a, b);
      } else if (this.eyeZ > z1) {
         this.face(t, 0.82 * light, false, x1, y1, z1, x0, y1, z1, x0, y0, z1, x1, y0, z1, a, b);
      }

      if (this.eyeX > x1) {
         this.face(t, 0.66 * light, false, x1, y1, z0, x1, y1, z1, x1, y0, z1, x1, y0, z0, c, b);
      } else if (this.eyeX < x0) {
         this.face(t, 0.66 * light, false, x0, y1, z1, x0, y1, z0, x0, y0, z0, x0, y0, z1, c, b);
      }

      if (this.eyeY > y1) {
         this.face(top, light, false, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0, a, c);
      } else if (this.eyeY < y0) {
         this.face(t, 0.5 * light, false, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, a, c);
      }
   }

   /** A straight stick from one place to another. */
   protected void beam(String t, double light, double x0, double y0, double z0, double x1, double y1, double z1, double r0, double r1) {
      double dx = x1 - x0;
      double dy = y1 - y0;
      double dz = z1 - z0;
      double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
      if (d < 1.0E-6) {
         return;
      }

      dx /= d;
      dy /= d;
      dz /= d;
      // Two ways across it.
      double ax = Math.abs(dy) > 0.9 ? 1.0 : 0.0;
      double ay = Math.abs(dy) > 0.9 ? 0.0 : 1.0;
      double px = ay * dz;
      double py = -ax * dz;
      double pz = ax * dy - ay * dx;
      double p = Math.sqrt(px * px + py * py + pz * pz);
      px /= p;
      py /= p;
      pz /= p;
      double qx = dy * pz - dz * py;
      double qy = dz * px - dx * pz;
      double qz = dx * py - dy * px;
      for (int i = 0; i < 4; i++) {
         // The corners of a square, one after the other.
         double a = i == 0 || i == 3 ? 1.0 : -1.0;
         double b = i < 2 ? 1.0 : -1.0;
         double c = i > 1 ? 1.0 : -1.0;
         double e = i == 0 || i == 3 ? 1.0 : -1.0;
         double ux = px * a + qx * b;
         double uy = py * a + qy * b;
         double uz = pz * a + qz * b;
         double wx = px * c + qx * e;
         double wy = py * c + qy * e;
         double wz = pz * c + qz * e;
         double shade = (0.8 + 0.2 * (uy + wy) * 0.5) * light;
         this.face(t, shade, true, x1 + ux * r1, y1 + uy * r1, z1 + uz * r1, x1 + wx * r1, y1 + wy * r1, z1 + wz * r1, x0 + wx * r0, y0 + wy * r0, z0 + wz * r0, x0 + ux * r0, y0 + uy * r0, z0 + uz * r0, 1.0, 1.0);
      }
   }

   // ------------------------------------------------------------ round things

   /**
    * Something turned on a lathe: rings of a radius at a height along an axis (which way is up for it), each band in its own
    * picture. Lit from above and the left.
    */
   protected void lathe(String[] bands, double[] at, double[] radius, int sides, double x, double y, double z, double ax, double ay, double az, double turn, double light) {
      double px;
      double py;
      double pz;
      if (Math.abs(ay) > 0.95) {
         px = 1.0;
         py = 0.0;
         pz = 0.0;
      } else {
         double p = Math.hypot(ax, az);
         px = az / p;
         py = 0.0;
         pz = -ax / p;
      }

      // Straight to the axis.
      double k = px * ax + py * ay + pz * az;
      px -= ax * k;
      py -= ay * k;
      pz -= az * k;
      double p = Math.sqrt(px * px + py * py + pz * pz);
      px /= p;
      py /= p;
      pz /= p;
      double qx = ay * pz - az * py;
      double qy = az * px - ax * pz;
      double qz = ax * py - ay * px;
      for (int s = 0; s < sides; s++) {
         double a0 = turn + s * Math.PI * 2.0 / sides;
         double a1 = turn + (s + 1) * Math.PI * 2.0 / sides;
         double c0 = Math.cos(a0);
         double s0 = Math.sin(a0);
         double c1 = Math.cos(a1);
         double s1 = Math.sin(a1);
         double nx = px * (c0 + c1) + qx * (s0 + s1);
         double ny = py * (c0 + c1) + qy * (s0 + s1);
         double nz = pz * (c0 + c1) + qz * (s0 + s1);
         // Sides that look away are not drawn.
         if (sides > 4 && nx * (this.eyeX - x) + ny * (this.eyeY - y - ay * at[at.length - 1] * 0.5) + nz * (this.eyeZ - z) < -0.4 * radius[radius.length / 2] && Math.abs(ay) > 0.95) {
            continue;
         }

         for (int b = 0; b < at.length - 1; b++) {
            double r0 = radius[b];
            double r1 = radius[b + 1];
            double slope = (r0 - r1) / Math.max(1.0E-4, at[b + 1] - at[b]);
            double lx = nx * 0.5 + ax * slope;
            double ly = ny * 0.5 + ay * slope;
            double lz = nz * 0.5 + az * slope;
            double l = Math.sqrt(lx * lx + ly * ly + lz * lz) + 1.0E-9;
            double shade = light * (0.74 + 0.26 * (ly * 0.75 - lx * 0.4 - lz * 0.52) / l);
            this.face(bands[b % bands.length], shade, true,
               x + ax * at[b + 1] + (px * c0 + qx * s0) * r1, y + ay * at[b + 1] + (py * c0 + qy * s0) * r1, z + az * at[b + 1] + (pz * c0 + qz * s0) * r1,
               x + ax * at[b + 1] + (px * c1 + qx * s1) * r1, y + ay * at[b + 1] + (py * c1 + qy * s1) * r1, z + az * at[b + 1] + (pz * c1 + qz * s1) * r1,
               x + ax * at[b] + (px * c1 + qx * s1) * r0, y + ay * at[b] + (py * c1 + qy * s1) * r0, z + az * at[b] + (pz * c1 + qz * s1) * r0,
               x + ax * at[b] + (px * c0 + qx * s0) * r0, y + ay * at[b] + (py * c0 + qy * s0) * r0, z + az * at[b] + (pz * c0 + qz * s0) * r0, 1.0, 1.0);
         }
      }
   }

   private static final double[] BALL_AT = new double[7];
   private static final double[] BALL_R = new double[7];

   static {
      for (int i = 0; i < 7; i++) {
         double a = Math.PI * i / 6.0;
         BALL_AT[i] = -Math.cos(a);
         BALL_R[i] = Math.sin(a);
      }
   }

   /** A ball; {@code bands} from one end of its axis to the other. */
   protected void ball(String[] bands, double x, double y, double z, double r, int sides, double ax, double ay, double az, double turn) {
      double[] at = new double[7];
      double[] radius = new double[7];
      for (int i = 0; i < 7; i++) {
         at[i] = BALL_AT[i] * r;
         radius[i] = BALL_R[i] * r;
      }

      this.lathe(bands, at, radius, sides, x, y, z, ax, ay, az, turn, 1.0);
   }

   /** A small round spot that looks at the camera: a ball that is too small to have a shape. */
   protected void dot(String t, double light, double x, double y, double z, double r) {
      double rx = Math.cos(this.yaw) * r;
      double rz = -Math.sin(this.yaw) * r;
      double ux = Math.sin(this.yaw) * Math.sin(this.pitch) * r;
      double uy = Math.cos(this.pitch) * r;
      double uz = Math.cos(this.yaw) * Math.sin(this.pitch) * r;
      double a = 0.42;
      this.face(t, light, true, x - rx * a + ux, y + uy, z - rz * a + uz, x + rx * a + ux, y + uy, z + rz * a + uz, x + rx * a - ux, y - uy, z + rz * a - uz, x - rx * a - ux, y - uy, z - rz * a - uz, 1.0, 1.0);
      this.face(t, light, true, x - rx + ux * a, y + uy * a, z - rz + uz * a, x + rx + ux * a, y + uy * a, z + rz + uz * a, x + rx - ux * a, y - uy * a, z + rz - uz * a, x - rx - ux * a, y - uy * a, z - rz - uz * a, 1.0, 1.0);
      a = 0.76;
      this.face(t, light, true, x - rx * a + ux * a, y + uy * a, z - rz * a + uz * a, x + rx * a + ux * a, y + uy * a, z + rz * a + uz * a, x + rx * a - ux * a, y - uy * a, z + rz * a - uz * a, x - rx * a - ux * a, y - uy * a, z - rz * a - uz * a, 1.0, 1.0);
   }

   // ------------------------------------------------------------ people

   /** Who to draw: 0 the player in their own skin, 1 the bot, 2 a friend, 3 to 9 other people. */
   private Device.Skin friend;
   private Tex friendTex;

   /** The friend's own skin; null: not known. */
   public void friend(Device.Skin s) {
      if (s != this.friend) {
         this.friend = s;
         this.friendTex = s == null ? null : Tex.of(s.image(), 0xFFFFFF);
      }
   }

   protected void man(int who, double x, double y, double z, Pose pose) {
      Device.Skin s = Device.get().skin();
      if (s != null && s.image() != this.skinImage) {
         this.skinImage = s.image();
         this.skin = Tex.of(s.image(), 0xFFFFFF);
         this.slim = s.slim();
      }

      Tex t = this.skin;
      boolean thin = this.slim;
      if (who == 2 && this.friendTex != null) {
         t = this.friendTex;
         thin = this.friend.slim();
      } else if (who > 0) {
         String name = "entity/player/" + LOOKS[who - 1];
         BufferedImage image = this.others[who - 1] == null ? Device.get().texture(name) : null;
         if (image != null) {
            this.others[who - 1] = Tex.of(image, 0xFFFFFF);
         }

         if (this.others[who - 1] != null) {
            t = this.others[who - 1];
            thin = LOOKS[who - 1].startsWith("slim");
         }
      }

      this.manX = (float)x;
      this.manY = (float)y;
      this.manZ = (float)z;
      if (t != null) {
         this.runner.draw(t, thin, this.manX, this.manY, this.manZ, pose, null, 0.0F, 0.0F);
      }
   }

   protected static Pose idle(double now) {
      return Mover.idle(now);
   }

   /** A place in the hand of who was drawn last (0 right, 1 left), in dots: down along the arm is less than 0. */
   protected double[] hand(int which, double x, double y, double z) {
      float[] m = this.runner.hands[which];
      if (m == null) {
         return new double[]{this.manX, this.manY + 1.0, this.manZ};
      }

      double a = x + (which == 0 ? 1.0 : -1.0);
      double b = y - 9.0;
      double k = this.runner.dot;
      return new double[]{this.manX + (m[0] * a + m[1] * b + m[2] * z + m[3]) * k, this.manY + (m[4] * a + m[5] * b + m[6] * z + m[7]) * k, this.manZ + (m[8] * a + m[9] * b + m[10] * z + m[11]) * k};
   }

   // ------------------------------------------------------------ the sky

   /** The game's own clouds: square and flat, drifting to the side. */
   protected void clouds(double high, double now) {
      this.clouds(high, now, 0);
   }

   /** {@code sheer}: how much of what is behind them shows, 0 to 8. */
   protected void clouds(double high, double now, int sheer) {
      this.sheer(sheer);
      Tex t = this.tex("environment/clouds");
      this.r.fog(this.haze, 150.0F, 330.0F);
      double drift = now * 0.9;
      int cx = (int)Math.floor((this.eyeX + drift) / CLOUD);
      int cz = (int)Math.floor(this.eyeZ / CLOUD);
      float y = (float)high;
      for (int i = -22; i <= 22; i++) {
         for (int k = -22; k <= 22; k++) {
            float x0 = (float)((k + cx) * CLOUD - drift);
            float z0 = (i + cz) * CLOUD;
            if (!cloud(t, k + cx, i + cz) || this.hidden(x0 + CLOUD / 2.0F, y, z0 + CLOUD / 2.0F, CLOUD)) {
               continue;
            }

            if (sheer == 0 || this.eyeY <= y + 4.0F) {
               // Seen through, only one of the two may show.
               this.face("#FFFFFF", 0.93, true, x0, y, z0, x0 + CLOUD, y, z0, x0 + CLOUD, y, z0 + CLOUD, x0, y, z0 + CLOUD, 1.0, 1.0);
            }

            if (this.eyeY > y + 4.0F) {
               this.face("#FFFFFF", 1.0, true, x0, y + 4.0F, z0, x0 + CLOUD, y + 4.0F, z0, x0 + CLOUD, y + 4.0F, z0 + CLOUD, x0, y + 4.0F, z0 + CLOUD, 1.0, 1.0);
            }

            if (!cloud(t, k + cx, i + cz - 1)) {
               this.face("#FFFFFF", 0.97, true, x0, y + 4.0F, z0, x0 + CLOUD, y + 4.0F, z0, x0 + CLOUD, y, z0, x0, y, z0, 1.0, 1.0);
            }

            int s = x0 > this.eyeX ? 0 : 1;
            if (!cloud(t, k + cx + (s == 0 ? -1 : 1), i + cz)) {
               float side = x0 + s * CLOUD;
               this.face("#FFFFFF", 0.88, true, side, y + 4.0F, z0, side, y + 4.0F, z0 + CLOUD, side, y, z0 + CLOUD, side, y, z0, 1.0, 1.0);
            }
         }
      }

      this.sheer(0);
      this.r.fog(this.haze, this.hazeFrom, this.hazeTo);
   }

   private static boolean cloud(Tex t, int x, int z) {
      if (t.w < 32) {
         // Without the game's picture: clumps here and there.
         return Math.sin(Math.floorDiv(x, 2) * 2.3) + Math.sin(Math.floorDiv(z, 2) * 1.7 + Math.floorDiv(x, 5)) > 1.05;
      }

      return t.levels[0][Math.floorMod(z, t.h) * t.w + Math.floorMod(x, t.w)] < 0;
   }

   // ------------------------------------------------------------ sparks

   private static final int MOST = 260;
   private final double[][] bits = new double[MOST][10];
   private final String[] bitTex = new String[MOST];
   private int bit;
   protected final Random random = new Random();

   /** Small pieces that fly off: how many, how fast, how big, for how long, how much they fall. */
   public void burst(String t, int count, double x, double y, double z, double speed, double up, double size, double life, double falls) {
      for (int i = 0; i < count; i++) {
         double[] b = this.bits[this.bit];
         this.bitTex[this.bit] = t;
         this.bit = (this.bit + 1) % MOST;
         double a = this.random.nextDouble() * Math.PI * 2.0;
         double s = speed * (0.35 + 0.65 * this.random.nextDouble());
         b[0] = x;
         b[1] = y;
         b[2] = z;
         b[3] = Math.cos(a) * s;
         b[4] = up * (0.3 + 0.9 * this.random.nextDouble());
         b[5] = Math.sin(a) * s;
         b[6] = life * (0.6 + 0.4 * this.random.nextDouble());
         b[7] = b[6];
         b[8] = size * (0.6 + 0.6 * this.random.nextDouble());
         b[9] = falls;
      }
   }

   public void calm() {
      for (double[] b : this.bits) {
         b[6] = 0.0;
      }
   }

   protected void sparks(double dt) {
      for (int i = 0; i < MOST; i++) {
         double[] b = this.bits[i];
         if (b[6] <= 0.0) {
            continue;
         }

         b[6] -= dt;
         b[4] -= b[9] * dt;
         b[0] += b[3] * dt;
         b[1] += b[4] * dt;
         b[2] += b[5] * dt;
         double k = Math.max(0.0, b[6] / b[7]);
         double s = b[8] * (0.4 + 0.6 * k);
         double rx = Math.cos(this.yaw) * s;
         double rz = -Math.sin(this.yaw) * s;
         this.face(this.bitTex[i], 1.0, true, b[0] - rx, b[1] + s, b[2] - rz, b[0] + rx, b[1] + s, b[2] + rz, b[0] + rx, b[1] - s, b[2] + rz, b[0] - rx, b[1] - s, b[2] - rz, 1.0, 1.0);
      }
   }
}
