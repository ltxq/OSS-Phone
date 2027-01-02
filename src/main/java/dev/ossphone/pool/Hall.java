package dev.ossphone.pool;

import dev.ossphone.os.Aside;
import dev.ossphone.os.Fx;
import dev.ossphone.os.Ui;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * The first page: a dark hall with one table for each game, seen by a camera that flies from table to table. The room is
 * worked out ray by ray, the balls are real spheres. A ball's radius is 1; x goes across a table, y along it, z up.
 */
public final class Hall {
   /** Seconds until everything at a table lies still. */
   public static final double LENGTH = 3.3;
   private static final double GAP = 66.0;
   private static final double W = Table.W / Table.R / 2;
   private static final double H = Table.H / Table.R / 2;
   private static final double TOP = 1.3;
   private static final double CUSHION = 1.7;
   private static final double RAIL = 5.0;
   private static final double FLOOR = -13.0;
   /** Where on the screen the camera looks, and how much it magnifies. */
   private static final double CX = 790.0;
   private static final double CY = 240.0;
   private static final double F = 640.0;
   private static final Color GOLD = new Color(0xF2CF8D);

   /** Asked for with every point of the picture: values() makes a new list each time. */
   private static final Mode[] MODES = Mode.values();

   /** Around which point the camera is, from which side (degrees), how high, how far, and how tilted. */
   private record View(double x, double y, double z, double yaw, double up, double far, double tilt) {
      View to(View o, double p) {
         return new View(x + (o.x - x) * p, y + (o.y - y) * p, z + (o.z - z) * p, yaw + (o.yaw - yaw) * p, up + (o.up - up) * p, far + (o.far - far) * p, tilt + (o.tilt - tilt) * p);
      }
   }

   private record Key(double t, View view) {
   }

   private static Key key(double t, double x, double y, double z, double yaw, double up, double far, double tilt) {
      return new Key(t, new View(x, y, z, yaw, up, far, tilt));
   }

   /** The camera's way at each table; the last one is where it stays. */
   private static final Key[][] SHOTS = {
      {key(0, 0, -17, 1.2, 16, 9, 9, -5), key(0.72, 0, 3, 1.2, 24, 11, 9.5, -7), key(1.15, 0, 5, 2.6, 8, 20, 12.5, 4), key(2.7, 0.2, 0.4, 1.1, -7, 24, 7.4, 0)},
      {key(0, 0, 0, 5, -120, 7, 19, 8), key(1.25, 0, 0, 2.4, -34, 24, 15, 3), key(1.62, 0, 0, 1, -16, 36, 13, 0), key(3.0, -0.3, -1.1, 0.6, 16, 43, 13.2, 0)},
      {key(0, 2, 12, 1, 70, 12, 12, 9), key(1.2, 10, 26, 1, 122, 17, 12, 4), key(1.9, 13.4, 30.4, 1, 148, 24, 10.5, 0), key(3.0, 15.3, 32.6, 0.4, 142, 39, 12.2, 0)},
      {key(0, 0, 0, 0, 62, 64, 52, -10), key(1.3, 0, 14, 0, 132, 38, 27, -4), key(3.0, 0.6, 24.4, 0.6, 192, 23, 13.2, 0)},
      {key(0, -7, -11, 1, -28, 12, 9, 6), key(0.75, -1, 0, 1, -20, 17, 11, 3), key(1.35, 11, 5, 1, -44, 28, 15, -4), key(2.9, 2.6, 5.6, 0, -13, 43, 24, 0)},
      {key(0, 0, 14, 0, -70, 80, 48, 0), key(0.9, 0, 22, 0, -22, 42, 30, -5), key(1.7, 2, 15, 0.5, 14, 25, 21, 5), key(3.1, -4.4, 11, 0, 17, 38, 26, 0)}
   };

   /** One ball for one picture. {@code far}: it still has to roll that much towards dx, dy until its number is up. */
   private record Lying(int face, double x, double y, double z, double dx, double dy, double far) {
   }

   private record Ring(double x, double y, double r, double wide, Color color, double alpha) {
   }

   /** What there is at one table now. */
   private static final class Scene {
      final List<Lying> balls = new ArrayList<>();
      final List<Ring> rings = new ArrayList<>();
      double[][] way;
      double wayTo;
      double shake;
   }

   /** Where the camera is: its place, and its right, down and backward direction. */
   private static final class Eye {
      final double[] at;
      final double[] c = new double[9];

      Eye(View v) {
         double yaw = Math.toRadians(v.yaw);
         double up = Math.toRadians(v.up);
         double bx = Math.sin(yaw) * Math.cos(up);
         double by = -Math.cos(yaw) * Math.cos(up);
         double bz = Math.sin(up);
         this.at = new double[]{v.x + bx * v.far, v.y + by * v.far, Math.max(TOP + 0.7, v.z + bz * v.far)};
         double rx = Math.cos(yaw);
         double ry = Math.sin(yaw);
         // Down: backward x right.
         double dx = -(by * 0 - bz * ry);
         double dy = -(bz * rx - bx * 0);
         double dz = -(bx * ry - by * rx);
         double co = Math.cos(Math.toRadians(v.tilt));
         double si = Math.sin(Math.toRadians(v.tilt));
         this.c[0] = rx * co + dx * si;
         this.c[1] = ry * co + dy * si;
         this.c[2] = dz * si;
         this.c[3] = dx * co - rx * si;
         this.c[4] = dy * co - ry * si;
         this.c[5] = dz * co;
         this.c[6] = bx;
         this.c[7] = by;
         this.c[8] = bz;
      }

      /** x and y on the screen, and how far in front of the camera. */
      double[] see(double x, double y, double z) {
         double a = x - this.at[0];
         double b = y - this.at[1];
         double e = z - this.at[2];
         double deep = -(a * this.c[6] + b * this.c[7] + e * this.c[8]);
         double k = F / Math.max(0.05, deep);
         return new double[]{CX + k * (a * this.c[0] + b * this.c[1] + e * this.c[2]), CY + k * (a * this.c[3] + b * this.c[4] + e * this.c[5]), deep};
      }
   }

   private final Look look;
   private final Function<Float, Font> bold;
   private View now;
   private long nowAt;
   private BufferedImage picture;

   public Hall(Look look, Function<Float, Font> bold) {
      this.look = look;
      this.bold = bold;
   }

   private static double part(double t, double from, double length) {
      return Math.max(0.0, Math.min(1.0, (t - from) / length));
   }

   private static double soft(double p) {
      return p * p * (3 - 2 * p);
   }

   // ------------------------------------------------------------ the camera

   private static View shot(int table, double t) {
      Key[] k = SHOTS[table];
      View v = k[k.length - 1].view;
      if (t <= 0) {
         v = k[0].view;
      } else {
         for (int i = 1; i < k.length; i++) {
            if (t < k[i].t) {
               double p = (t - k[i - 1].t) / (k[i].t - k[i - 1].t);
               v = k[i - 1].view.to(k[i].view, i == k.length - 1 ? Fx.out(p) : soft(p));
               break;
            }
         }
      }

      return new View(v.x + table * GAP, v.y, v.z, v.yaw, v.up, v.far, v.tilt);
   }

   /** The camera has come to rest. */
   public boolean still() {
      return this.still;
   }

   private boolean still;

   /**
    * @param g the screen turned sideways; up: the upright screen
    * @param at the table it goes to, left: the one it comes from; place: how far it is (0 is the first table)
    * @param t seconds since it came to the table (below 0: it is on its way)
    */
   public void draw(Graphics2D g, AffineTransform up, int at, int left, float place, double t) {
      int n = SHOTS.length;
      int a = (int)Math.max(0, Math.min(n - 2, Math.floor(place)));
      double p = Math.max(-0.12, Math.min(1.12, place - a));
      View one = shot(a, a == at ? t : a == left ? 60 : 0);
      View two = shot(a + 1, a + 1 == at ? t : a + 1 == left ? 60 : 0);
      double e = soft(Math.max(0, Math.min(1, p)));
      double turn = Math.IEEEremainder(two.yaw - one.yaw, 360);
      View v = one.to(new View(two.x, two.y, two.z, one.yaw + turn, two.up, two.far, two.tilt), e);
      // Up from one table, over to the next one, and down to it, leaning into the curve.
      double hump = Math.sin(Math.PI * Math.max(0, Math.min(1, p)));
      v = new View(v.x, v.y, v.z, v.yaw, v.up + (38 - v.up) * hump * 0.75, v.far + 27 * hump, v.tilt + (at >= left ? 9 : -9) * hump);
      long nanos = System.nanoTime();
      double dt = (nanos - this.nowAt) / 1.0E9;
      this.nowAt = nanos;
      if (this.now == null || dt > 0.5) {
         this.now = v;
      } else {
         View was = this.now;
         double around = Math.IEEEremainder(v.yaw - was.yaw, 360);
         this.now = was.to(new View(v.x, v.y, v.z, was.yaw + around, v.up, v.far, v.tilt), 1 - Math.exp(-dt * 15));
      }

      this.still = (t > LENGTH || t < 0) && p == Math.floor(p) && Math.abs(this.now.far - v.far) + Math.abs(this.now.x - v.x) + Math.abs(this.now.y - v.y) + Math.abs(this.now.up - v.up) < 0.02;
      if (this.still) {
         // Exactly there: the last hair's breadth would else go on for ever.
         this.now = v;
      }

      Scene[] scenes = new Scene[n];
      double shake = 0;
      for (int i = 0; i < n; i++) {
         if (Math.abs(i - place) < 1.4) {
            scenes[i] = scene(i, i == at ? t : i == left ? 60 : 0);
            shake += scenes[i].shake;
         }
      }

      View w = this.now;
      if (shake > 0) {
         double q = nanos / 1.0E9;
         w = new View(w.x, w.y, w.z, w.yaw + Math.sin(q * 71) * shake, w.up + Math.sin(q * 93) * shake, w.far, w.tilt + Math.sin(q * 57) * shake);
      }

      Eye eye = new Eye(w);
      int stands = this.still ? at * 2 + (t < 0 ? 1 : 0) : -1;
      double s = Math.sqrt(Math.abs(up.getDeterminant()));
      // Once it stands nothing moves any more: then the picture with all that is in it is kept.
      if (stands < 0 || stands != this.stood || this.picture == null || this.picture.getWidth() != (int)Math.round(512 * s)) {
         this.room(s, eye, scenes, hump);
         this.stood = stands;
         if (stands >= 0) {
            Graphics2D in = this.picture.createGraphics();
            in.setRenderingHints(g.getRenderingHints());
            in.translate(-Math.round(up.getTranslateX()), -Math.round(up.getTranslateY()));
            in.transform(g.getTransform());
            this.furnish(in, eye, scenes);
            in.dispose();
         }
      }

      this.put(g, up);
      if (stands < 0) {
         this.furnish(g, eye, scenes);
      }

      if (hump < 0.3) {
         this.signs(g, eye, at, t);
      }
   }

   // ------------------------------------------------------------ the room

   private static double[] rgb(Color c, double k) {
      return new double[]{c.getRed() * k, c.getGreen() * k, c.getBlue() * k};
   }

   /** The picture while the camera moves, before it is made bigger. */
   private int[] rough;

   /** What stands and lies in the room. */
   private void furnish(Graphics2D g, Eye eye, Scene[] scenes) {
      this.lamps(g, eye);
      for (int i = 0; i < scenes.length; i++) {
         if (scenes[i] != null) {
            this.things(g, eye, scenes[i], i);
         }
      }
   }

   private void room(double s, Eye eye, Scene[] scenes, double flight) {
      // While it moves half as fine is enough; it gets sharp when the camera stands.
      double q = this.still ? s : Math.min(0.5, s);
      int w = (int)Math.round(512 * q);
      int h = (int)Math.round(1092 * q);
      int fw = (int)Math.round(512 * s);
      int fh = (int)Math.round(1092 * s);
      if (this.picture == null || this.picture.getWidth() != fw || this.picture.getHeight() != fh) {
         this.picture = new BufferedImage(fw, fh, BufferedImage.TYPE_INT_RGB);
      }

      int tables = SHOTS.length;
      double[][][] cloth = new double[tables][][];
      for (int i = 0; i < tables; i++) {
         Mode m = MODES[i];
         cloth[i] = new double[][]{rgb(m.light, 1), rgb(m.cloth, 1), rgb(m.dark, 0.8)};
      }

      int[] all = ((DataBufferInt)this.picture.getRaster().getDataBuffer()).getData();
      if (w != fw && (this.rough == null || this.rough.length != w * h)) {
         this.rough = new int[w * h];
      }

      int[] px = w == fw ? all : this.rough;
      Shadows[] shadows = new Shadows[tables];
      for (int i = 0; i < tables; i++) {
         shadows[i] = new Shadows(scenes[i] == null ? List.of() : scenes[i].balls);
      }

      double[] c = eye.c;
      double[] o = eye.at;
      Aside.rows(h, j -> {
         double[] out = new double[3];
         double a = (1092.0 - (j + 0.5) / q - CX) / F;
         for (int i = 0; i < w; i++) {
            double b = ((i + 0.5) / q - CY) / F;
            double dx = a * c[0] + b * c[3] - c[6];
            double dy = a * c[1] + b * c[4] - c[7];
            double dz = a * c[2] + b * c[5] - c[8];
            shine(o, dx, dy, dz, cloth, scenes, shadows, out);
            // Darker towards the edges, and under the words at the left.
            double sx = a * F + CX;
            double sy = b * F + CY;
            double edge = 1 - 0.34 * Math.min(1, ((sx - 760) * (sx - 760) / 400000 + (sy - 250) * (sy - 250) / 120000));
            double words = 0.17 + 0.83 * flight + 0.83 * (1 - flight) * soft(Math.max(0, Math.min(1, (sx - 250) / 400)));
            double k = edge * words;
            px[j * w + i] = clip(out[0] * k) << 16 | clip(out[1] * k) << 8 | clip(out[2] * k);
         }
      });
      if (px != all) {
         wider(px, w, h, all, fw, fh);
      }
   }

   private void put(Graphics2D g, AffineTransform up) {
      AffineTransform was = g.getTransform();
      g.setTransform(AffineTransform.getTranslateInstance(Math.round(up.getTranslateX()), Math.round(up.getTranslateY())));
      g.drawImage(this.picture, 0, 0, null);
      g.setTransform(was);
   }

   /** What {@link #picture} shows at rest: twice the table, and one more before its balls begin to roll; or -1. */
   private int stood = -1;

   /** Makes a picture bigger, smoothly; Java's own way takes several times as long. */
   private static void wider(int[] px, int w, int h, int[] to, int fw, int fh) {
      int[] left = new int[fw];
      int[] part = new int[fw];
      for (int i = 0; i < fw; i++) {
         double x = Math.max(0.0, Math.min(w - 1.001, (i + 0.5) * w / fw - 0.5));
         left[i] = (int)x;
         part[i] = (int)((x - left[i]) * 16);
      }

      // In strips: each row of the small picture is stretched once, and then mixed with the next one.
      int strips = Math.min(32, fh);
      Aside.rows(strips, s -> {
         int[] up = new int[fw];
         int[] low = new int[fw];
         int had = -2;
         for (int j = fh * s / strips, end = fh * (s + 1) / strips; j < end; j++) {
            double y = Math.max(0.0, Math.min(h - 1.001, (j + 0.5) * h / fh - 0.5));
            int row = (int)y;
            int v = (int)((y - row) * 16);
            if (row != had) {
               if (row == had + 1) {
                  int[] keep = up;
                  up = low;
                  low = keep;
               } else {
                  stretch(px, row * w, left, part, up);
               }

               stretch(px, (row + 1) * w, left, part, low);
               had = row;
            }

            int o = j * fw;
            for (int i = 0; i < fw; i++) {
               to[o + i] = mix(up[i], low[i], v);
            }
         }
      });
   }

   private static void stretch(int[] px, int from, int[] left, int[] part, int[] to) {
      for (int i = 0; i < to.length; i++) {
         int k = from + left[i];
         to[i] = mix(px[k], px[k + 1], part[i]);
      }
   }

   /** {@code v} sixteenths of the way from one color to the other. */
   private static int mix(int a, int b, int v) {
      // Red and blue at once: they do not get in each other's way.
      int rb = (a & 0xFF00FF) * (16 - v) + (b & 0xFF00FF) * v >>> 4 & 0xFF00FF;
      int g = (a & 0xFF00) * (16 - v) + (b & 0xFF00) * v >>> 4 & 0xFF00;
      return rb | g;
   }

   private static int clip(double v) {
      return v <= 0 ? 0 : v >= 255 ? 255 : (int)v;
   }

   private static void set(double[] out, double r, double g, double b) {
      out[0] = r;
      out[1] = g;
      out[2] = b;
   }

   /** The balls' shadows on one table. For every dot of the cloth only the balls close to it are asked. */
   private static final class Shadows {
      private static final int CELLS = 24;
      /** Of each: middle, one over the width squared, how dark. */
      private final double[] of;
      /** One bit for each ball whose shadow reaches into this part of the table. */
      private final long[] near = new long[CELLS * CELLS];

      Shadows(List<Lying> balls) {
         int n = Math.min(64, balls.size());
         this.of = new double[n * 4];
         for (int i = 0; i < n; i++) {
            Lying l = balls.get(i);
            double high = Math.max(0, l.z - 1);
            double wide = 1.45 + high * 0.25;
            double x = l.x + 0.35 + high * 0.3;
            double y = l.y - 0.2 - high * 0.1;
            this.of[i * 4] = x;
            this.of[i * 4 + 1] = y;
            this.of[i * 4 + 2] = 1 / (wide * wide);
            this.of[i * 4 + 3] = 0.78 / (1 + high * 0.5);
            for (int b = cell(y - wide, H); b <= cell(y + wide, H); b++) {
               for (int a = cell(x - wide, W); a <= cell(x + wide, W); a++) {
                  this.near[b * CELLS + a] |= 1L << i;
               }
            }
         }
      }

      private static int cell(double at, double half) {
         return (int)Math.max(0, Math.min(CELLS - 1, (at + half) / (2 * half) * CELLS));
      }

      /** How much of the light is left there. */
      double left(double x, double y) {
         double dark = 1;
         for (long m = this.near[cell(y, H) * CELLS + cell(x, W)]; m != 0; m &= m - 1) {
            int e = Long.numberOfTrailingZeros(m) * 4;
            double ex = x - this.of[e];
            double ey = y - this.of[e + 1];
            double d = (ex * ex + ey * ey) * this.of[e + 2];
            if (d < 1) {
               dark *= 1 - this.of[e + 3] * (1 - d) * (1 - d * 0.4);
            }
         }

         return dark;
      }
   }

   /** What a ray meets, and how bright that is. */
   private static void shine(double[] o, double dx, double dy, double dz, double[][][] cloth, Scene[] scenes, Shadows[] shadows, double[] out) {
      if (dz > -0.004) {
         set(out, 9, 8, 11);
         return;
      }

      int n = cloth.length;
      double t = (TOP - o[2]) / dz;
      double x = o[0] + dx * t;
      double y = o[1] + dy * t;
      int i = (int)Math.max(0, Math.min(n - 1, Math.rint(x / GAP)));
      double lx = x - i * GAP;
      double ax = Math.abs(lx);
      double ay = Math.abs(y);
      if (ax < W + RAIL && ay < H + RAIL) {
         boolean pockets = MODES[i].pockets;
         double light = 1.15 / (1 + (lx * lx + y * y * 0.6) / 700);
         if (pockets) {
            double r = pocket(ax, ay);
            if (r < 1 && (ax > W || ay > H)) {
               set(out, 5, 4, 4);
               return;
            }

            if (r < 1.32 && (ax > W + 0.2 || ay > H + 0.2)) {
               set(out, 190 * light, 146 * light, 78 * light);
               return;
            }
         }

         double over = Math.max(ax - W, ay - H);
         if (over > 0) {
            if (over < CUSHION) {
               double k = light * (over < 0.35 ? 1.25 : 0.86);
               double[] m = cloth[i][1];
               set(out, m[0] * k, m[1] * k, m[2] * k);
               return;
            }

            // Wood with a polished edge and inlays.
            boolean side = ax - W > ay - H;
            double along = side ? y : lx;
            double across = side ? lx : y;
            double grain = 0.86 + 0.1 * Math.sin(across * 7 + Math.sin(along * 0.31) * 2.4) + 0.06 * Math.sin(across * 23 + along * 0.7);
            double k = light * grain * (over > RAIL - 0.4 ? 1.5 : over < CUSHION + 0.25 ? 0.4 : 1);
            double step = side ? H / 4 : W / 2;
            double near = Math.abs(along - Math.rint(along / step) * step);
            if (near + Math.abs(over - 3.4) * 0.65 < 0.3) {
               set(out, 226 * light, 220 * light, 204 * light);
            } else {
               set(out, 128 * k, 60 * k, 36 * k);
            }

            return;
         }

         t = -o[2] / dz;
         x = o[0] + dx * t - i * GAP;
         y = o[1] + dy * t;
         ax = Math.abs(x);
         ay = Math.abs(y);
         if (pockets && pocket(ax, ay) < 1) {
            set(out, 5, 4, 4);
            return;
         }

         double[][] m = cloth[i];
         if (ax > W || ay > H) {
            // Under the cushion's nose.
            set(out, m[2][0] * 0.55, m[2][1] * 0.55, m[2][2] * 0.55);
            return;
         }

         double far = Math.min(1, Math.sqrt(x * x + y * y * 0.62) / 31);
         double p = far < 0.45 ? far / 0.45 : (far - 0.45) / 0.55;
         double[] from = far < 0.45 ? m[0] : m[1];
         double[] to = far < 0.45 ? m[1] : m[2];
         double k = 1 - 0.45 * Math.max(0, 1 - Math.min(W - ax, H - ay) / 1.6);
         double r = (from[0] + (to[0] - from[0]) * p) * k;
         double gr = (from[1] + (to[1] - from[1]) * p) * k;
         double b = (from[2] + (to[2] - from[2]) * p) * k;
         Scene s = scenes[i];
         if (s != null) {
            double dark = shadows[i].left(x, y);
            r *= dark;
            gr *= dark;
            b *= dark;
            for (int e = 0; e < s.rings.size(); e++) {
               Ring f = s.rings.get(e);
               double d = Math.abs(Math.sqrt((x - f.x) * (x - f.x) + (y - f.y) * (y - f.y)) - f.r) / f.wide;
               if (d < 1) {
                  double v = (1 - d) * (1 - d) * f.alpha;
                  r += (f.color.getRed() - r) * v;
                  gr += (f.color.getGreen() - gr) * v;
                  b += (f.color.getBlue() - b) * v;
               }
            }
         }

         set(out, r, gr, b);
         return;
      }

      // The table's side.
      t = (-4.0 - o[2]) / dz;
      x = o[0] + dx * t;
      y = o[1] + dy * t;
      i = (int)Math.max(0, Math.min(n - 1, Math.rint(x / GAP)));
      if (Math.abs(x - i * GAP) < W + RAIL && Math.abs(y) < H + RAIL) {
         set(out, 40, 19, 13);
         return;
      }

      t = (FLOOR - o[2]) / dz;
      x = o[0] + dx * t;
      y = o[1] + dy * t;
      i = (int)Math.max(0, Math.min(n - 1, Math.rint(x / GAP)));
      lx = x - i * GAP;
      double under = Math.max(0, Math.max(Math.abs(lx) - W - 2, Math.abs(y) - H - 2));
      double k = (0.35 + 0.65 * Math.min(1, under / 9)) / (1 + (lx * lx + y * y * 0.5) / 900) * 1.9;
      double board = Math.abs(x / 5 - Math.rint(x / 5)) < 0.02 ? 0.5 : 0.88 + 0.12 * Math.sin(Math.rint(x / 5 + 0.5) * 12.9);
      double haze = Math.exp(-t / 150);
      set(out, 9 + 48 * k * board * haze, 8 + 32 * k * board * haze, 11 + 21 * k * board * haze);
   }

   /** Below 1: in the hole. */
   private static double pocket(double ax, double ay) {
      double x = ax - W - 0.45;
      double y = ay - H - 0.45;
      double corner = Math.sqrt(x * x + y * y) / 2.0;
      x = ax - W - 0.9;
      return Math.min(corner, Math.sqrt(x * x + ay * ay) / 1.75);
   }

   /** The lamps over the other tables, out of focus. */
   private void lamps(Graphics2D g, Eye eye) {
      for (int i = 0; i < SHOTS.length; i++) {
         for (int e = -1; e <= 1; e++) {
            double[] p = eye.see(i * GAP, e * 15.0, 27.0);
            if (p[2] < 16 || p[0] < -80 || p[0] > 1170 || p[1] < -80 || p[1] > 590) {
               continue;
            }

            float r = (float)(1500 / p[2] + 10);
            int alpha = (int)Math.min(120, 5200 / p[2]);
            g.setPaint(new RadialGradientPaint((float)p[0], (float)p[1], r, new float[]{0, 0.55F, 0.8F, 1}, new Color[]{new Color(255, 226, 168, alpha), new Color(255, 206, 134, alpha * 3 / 4), new Color(255, 190, 110, alpha / 3), new Color(255, 180, 100, 0)}));
            g.fill(new Ellipse2D.Double(p[0] - r, p[1] - r, r * 2, r * 2));
         }
      }
   }

   // ------------------------------------------------------------ balls

   private void things(Graphics2D g, Eye eye, Scene s, int table) {
      if (s.way != null && s.wayTo > 0) {
         this.trail(g, eye, s, table);
      }

      double ox = table * GAP;
      double[] rest = new Eye(shot(table, 60)).c;
      List<Lying> all = new ArrayList<>(s.balls);
      all.sort((a, b) -> Double.compare(eye.see(b.x + ox, b.y, b.z)[2], eye.see(a.x + ox, a.y, a.z)[2]));
      double[] c = eye.c;
      // Light from the lamp over the table, and what the cloth throws back.
      double lx = c[0] * -0.3 + c[1] * -0.12 + c[2] * 0.95;
      double ly = c[3] * -0.3 + c[4] * -0.12 + c[5] * 0.95;
      double lz = c[6] * -0.3 + c[7] * -0.12 + c[8] * 0.95;
      double hl = Math.sqrt(lx * lx + ly * ly + (lz + 1) * (lz + 1));
      double[] light = {lx, ly, lz, lx / hl, ly / hl, (lz + 1) / hl};
      Color back = MODES[table].light;
      for (Lying b : all) {
         double[] p = eye.see(b.x + ox, b.y, b.z);
         double r = F / p[2];
         if (p[2] < 1.4 || r < 1 || p[0] < -r || p[0] > 1092 + r || p[1] < -r || p[1] > 512 + r) {
            continue;
         }

         // How it has turned: from how it lies in the end, back by what it still has to roll.
         double[] m = rest;
         if (Math.abs(b.far) > 1.0E-3) {
            double l = Math.max(1.0E-9, Math.hypot(b.dx, b.dy));
            m = times(rest, turned(-b.dy / l, b.dx / l, b.far));
         }

         // m: from the world to the ball; the camera's directions are the rows of c.
         double[] q = {
            m[0] * c[0] + m[1] * c[1] + m[2] * c[2], m[0] * c[3] + m[1] * c[4] + m[2] * c[5], m[0] * c[6] + m[1] * c[7] + m[2] * c[8],
            m[3] * c[0] + m[4] * c[1] + m[5] * c[2], m[3] * c[3] + m[4] * c[4] + m[5] * c[5], m[3] * c[6] + m[4] * c[7] + m[5] * c[8],
            m[6] * c[0] + m[7] * c[1] + m[8] * c[2], m[6] * c[3] + m[7] * c[4] + m[8] * c[5], m[6] * c[6] + m[7] * c[7] + m[8] * c[8]
         };
         this.look.solid(g, b.face, q, p[0], p[1], r, light, back, this.still ? 1.0 : Math.min(1.0, 62.0 / r));
      }
   }

   /** A turn by {@code a} around the level direction x, y. */
   private static double[] turned(double x, double y, double a) {
      double c = Math.cos(a);
      double s = Math.sin(a);
      double k = 1 - c;
      return new double[]{c + x * x * k, x * y * k, y * s, x * y * k, c + y * y * k, -x * s, -y * s, x * s, c};
   }

   private static double[] times(double[] a, double[] b) {
      double[] m = new double[9];
      for (int i = 0; i < 3; i++) {
         for (int j = 0; j < 3; j++) {
            m[i * 3 + j] = a[i * 3] * b[j] + a[i * 3 + 1] * b[3 + j] + a[i * 3 + 2] * b[6 + j];
         }
      }

      return m;
   }

   /** The white ball's way, glowing on the cloth. */
   private void trail(Graphics2D g, Eye eye, Scene s, int table) {
      double[] was = null;
      double left = s.wayTo;
      for (int i = 1; i < s.way.length && left > 0; i++) {
         double l = Math.hypot(s.way[i][0] - s.way[i - 1][0], s.way[i][1] - s.way[i - 1][1]);
         int parts = (int)Math.ceil(l / 1.6);
         for (int k = 0; k <= parts; k++) {
            double p = Math.min(l * k / parts, left) / l;
            double[] q = eye.see(s.way[i - 1][0] + (s.way[i][0] - s.way[i - 1][0]) * p + table * GAP, s.way[i - 1][1] + (s.way[i][1] - s.way[i - 1][1]) * p, 0.02);
            if (was != null && was[2] > 0.8 && q[2] > 0.8) {
               double wide = F / (was[2] + q[2]) * 2;
               Line2D line = new Line2D.Double(was[0], was[1], q[0], q[1]);
               g.setColor(new Color(255, 236, 190, 40));
               g.setStroke(new BasicStroke((float)(wide * 0.62), BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
               g.draw(line);
               g.setColor(new Color(255, 244, 214, 215));
               g.setStroke(new BasicStroke((float)Math.max(1.2, wide * 0.13), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
               g.draw(line);
            }

            was = q;
         }

         left -= l;
      }
   }

   // ------------------------------------------------------------ what happens at the tables

   private static Scene scene(int table, double t) {
      Scene s = new Scene();
      switch (MODES[table]) {
         case EIGHT -> eight(s, t);
         case NINE -> nine(s, t);
         case SPEED -> speed(s, t);
         case SNOOKER -> snooker(s, t);
         case FOUR -> four(s, t);
         case THREE -> three(s, t);
      }

      return s;
   }

   private static void ring(Scene s, double x, double y, double from, double to, double p, Color c) {
      if (p > 0 && p < 1) {
         s.rings.add(new Ring(x, y, from + (to - from) * Fx.out(p), 0.5 + 0.8 * p, c, (1 - p) * 0.9));
      }
   }

   private static double shaken(double t, double from, double much) {
      return t > from && t < from + 0.45 ? much * Math.pow(1 - (t - from) / 0.45, 2) : 0;
   }

   /** The camera runs with the white ball into the rack, and the black one comes flying out at it. */
   private static void eight(Scene s, double t) {
      double hit = 0.72;
      int[] n = {1, 11, 3, 14, 8, 6, 10, 2, 13, 7};
      double[][] to = {{-2.9, 2.8}, {3.5, 2.2}, {-5.6, 7.6}, {6.8, 6.4}, {0, 0}, {-1.2, 7.4}, {3.2, 9.8}, {-9.4, 13}, {9.6, 14.4}, {-3.6, 15}};
      double e = Fx.out(part(t, hit, 1.5));
      int k = 0;
      for (int row = 0; row < 4; row++) {
         for (int c = 0; c <= row; c++) {
            int i = k++;
            double x0 = (c - row / 2.0) * 2.03;
            double y0 = 6 + row * 1.76;
            double p = n[i] == 8 ? soft(part(t, hit + 0.04, 1.05)) : e;
            double dx = to[i][0] - x0;
            double dy = to[i][1] - y0;
            double z = n[i] == 8 ? 1 + 4.4 * Math.sin(Math.PI * p) * (1 - p * 0.35) : 1 + (i % 3 == 0 ? 1.6 : 0) * Math.sin(Math.PI * Math.min(1, p * 1.6));
            s.balls.add(new Lying(n[i], x0 + dx * p, y0 + dy * p, z, dx, dy, Math.hypot(dx, dy) * (1 - p) * (n[i] == 8 ? 0.75 : 1)));
         }
      }

      double w = part(t, 0.05, hit - 0.05);
      double back = Fx.out(part(t, hit, 1.2));
      double y = t < hit ? -14 + 18 * w * w : 4 + 1.0 * back;
      double x = t < hit ? 0 : 1.7 * back;
      s.balls.add(new Lying(0, x, y, 1, t < hit ? 0 : 1.7, 1, t < hit ? 4 - y : 2 * (1 - back)));
      ring(s, 0, 5.5, 1, 17, part(t, hit, 0.8), Color.WHITE);
      ring(s, 0, 5.5, 1, 11, part(t, hit + 0.08, 0.7), GOLD);
      ring(s, 0, 0, 1, 5, part(t, hit + 1.06, 0.5), GOLD);
      s.shake = shaken(t, hit, 1.5) + shaken(t, hit + 1.06, 0.5);
   }

   /** The camera goes around the diamond while the balls rain down; the nine comes last. */
   private static void nine(Scene s, double t) {
      int[] wide = {1, 2, 3, 2, 1};
      int[] n = {8, 6, 7, 4, 9, 5, 2, 3, 1};
      int k = 0;
      for (int row = 0; row < 5; row++) {
         for (int c = 0; c < wide[row]; c++) {
            int i = k++;
            double from = n[i] == 9 ? 1.2 : 0.1 + (n[i] - 1) * 0.11;
            double fall = part(t, from, 0.38);
            double up = part(t, from + 0.38, 0.3);
            double x = (c - (wide[row] - 1) / 2.0) * 2.04;
            double y = (row - 2) * 1.77;
            double high = (1 - fall * fall) * 24 + Math.sin(Math.PI * up) * (n[i] == 9 ? 0.9 : 0.5);
            if (fall > 0) {
               s.balls.add(new Lying(n[i], x, y, 1 + high, 0, 1, (1 - fall) * 7));
            }

            ring(s, x, y, 0.8, n[i] == 9 ? 14 : 3.4, part(t, from + 0.36, n[i] == 9 ? 1.0 : 0.4), n[i] == 9 ? GOLD : Color.WHITE);
         }
      }

      double glow = part(t, 1.6, 0.6);
      if (glow > 0) {
         s.rings.add(new Ring(0, 0, 5.4, 0.42, GOLD, 0.75 * glow));
         s.rings.add(new Ring(0, 0, 5.4, 3.2, GOLD, 0.22 * glow));
      }

      s.shake = shaken(t, 1.56, 1.7);
   }

   private static final double PX = W + 0.3;
   private static final double PY = H + 0.3;

   /** One ball after the other races past the camera into the corner, the last one stops at its edge. */
   private static void speed(Scene s, double t) {
      double[][] from = {{2, 8}, {-6, 14}, {9, 6}, {-2, 20}, {-10, 4}, {5, 14}, {12, 16}, {0, 0}};
      for (int i = 0; i < 8; i++) {
         double p = part(t, 0.12 + i * 0.19, 0.55);
         p = p * (0.35 + 0.65 * p);
         if (p >= 1) {
            ring(s, PX - 1.2, PY - 1.2, 1.6, 4.4, part(t, 0.67 + i * 0.19, 0.3), Look.color(i + 1));
            continue;
         }

         double dx = PX - from[i][0];
         double dy = PY - from[i][1];
         s.balls.add(new Lying(i + 1, from[i][0] + dx * p, from[i][1] + dy * p, 1 - Math.max(0, p - 0.95) * 24, dx, dy, Math.hypot(dx, dy) * (1 - p)));
      }

      double p = Fx.out(part(t, 1.55, 1.35));
      double dx = 14.1 - 3;
      double dy = 31.2 - 11;
      s.balls.add(new Lying(9, 3 + dx * p, 11 + dy * p, 1, dx, dy, Math.hypot(dx, dy) * (1 - p)));
      double w = Fx.out(part(t, 1.55, 1.2));
      s.balls.add(new Lying(0, -2 + 11.6 * w, 3 + 21 * w, 1, 11.6, 21, 24 * (1 - w)));
      ring(s, 14.1, 31.2, 1, 7, part(t, 2.65, 0.6), GOLD);
   }

   /** A crane shot down the table while the balls take their places. */
   private static void snooker(Scene s, double t) {
      double in = Fx.out(part(t, 0.1, 1.2));
      for (int row = 0, k = 0; row < 3; row++) {
         for (int c = 0; c <= row; c++, k++) {
            double x = (c - row / 2.0) * 2.03;
            double off = 26 * (1 - in);
            s.balls.add(new Lying(Look.RED, x - off * 0.55, 19.2 + row * 1.77 - off, 1, 0.55, 1, off * 1.14));
         }
      }

      for (int i = 0; i < 6; i++) {
         double[] spot = Rules.spot(7 + i);
         double x = (spot[0] - Table.W / 2) / Table.R;
         double y = (Table.H / 2 - spot[1]) / Table.R;
         double from = 0.35 + i * 0.26;
         double fall = part(t, from, 0.4);
         double up = part(t, from + 0.4, 0.3);
         if (fall > 0) {
            s.balls.add(new Lying(17 + i, x, y, 1 + (1 - fall * fall) * 22 + Math.sin(Math.PI * up) * 0.7, 0, 1, 0));
         }

         ring(s, x, y, 1, i == 5 ? 9 : 4, part(t, from + 0.38, i == 5 ? 0.9 : 0.5), i == 5 ? GOLD : Color.WHITE);
      }

      s.shake = shaken(t, 0.35 + 5 * 0.26 + 0.4, 0.8);
   }

   /** Along a line of corners: where after s of its length, and towards where. */
   private static double[] along(double[][] way, double s) {
      for (int i = 1; i < way.length; i++) {
         double dx = way[i][0] - way[i - 1][0];
         double dy = way[i][1] - way[i - 1][1];
         double l = Math.hypot(dx, dy);
         if (s <= l || i == way.length - 1) {
            double p = Math.min(1, s / l);
            return new double[]{way[i - 1][0] + dx * p, way[i - 1][1] + dy * p, dx, dy};
         }

         s -= l;
      }

      return new double[]{way[0][0], way[0][1], 1, 0};
   }

   private static double length(double[][] way, int to) {
      double l = 0;
      for (int i = 1; i <= to; i++) {
         l += Math.hypot(way[i][0] - way[i - 1][0], way[i][1] - way[i - 1][1]);
      }

      return l;
   }

   /** The white ball starts at 0.3 and gets slower; when it passes a corner of its way. */
   private static double when(double[][] way, int corner, double takes) {
      return 0.3 + takes * (1 - Math.pow(1 - length(way, corner) / length(way, way.length - 1), 1 / 1.6));
   }

   private static double run(Scene s, double[][] way, double t, double takes) {
      double all = length(way, way.length - 1);
      double gone = all * (1 - Math.pow(1 - part(t, 0.3, takes), 1.6));
      double[] w = along(way, gone);
      s.balls.add(new Lying(0, w[0], w[1], 1, w[2], w[3], all - gone));
      s.way = way;
      s.wayTo = gone;
      return gone;
   }

   private static final double[][] FOUR = {{-7, -12}, {-0.6, 0.3}, {W - 1, 5.6}, {6.4, 12.4}};
   private static final double[][] THREE = {{-9, 6}, {-6.4, 15}, {1, H - 1}, {W - 1, 21}, {-W + 1, 10.5}, {-7.2, 6.9}};

   private static void pushed(Scene s, int face, double x, double y, double dx, double dy, double p) {
      s.balls.add(new Lying(face, x + dx * p, y + dy * p, 1, dx, dy, Math.hypot(dx, dy) * (1 - p)));
   }

   /** Close behind the white ball: a red, a cushion, the other red. */
   private static void four(Scene s, double t) {
      run(s, FOUR, t, 1.75);
      double first = when(FOUR, 1, 1.75);
      double last = 2.05;
      pushed(s, Look.SPOTTED, -1.4, 2.1, -2.3, 5.4, Fx.out(part(t, first, 1.1)));
      pushed(s, Look.SPOTTED, 4.8, 13.6, -2.0, 1.5, Fx.out(part(t, last, 0.8)));
      s.balls.add(new Lying(Look.SECOND, -5.6, 13.4, 1, 1, 0, 0));
      ring(s, -1, 1.2, 1, 7, part(t, first, 0.6), Color.WHITE);
      ring(s, W - 0.4, 5.6, 0.4, 5, part(t, when(FOUR, 2, 1.75), 0.6), Color.WHITE);
      ring(s, 5.6, 13, 1, 11, part(t, last, 0.9), GOLD);
      s.shake = shaken(t, last, 0.7);
   }

   /** From high above down to the white ball on its way around the table. */
   private static void three(Scene s, double t) {
      run(s, THREE, t, 2.1);
      double first = when(THREE, 1, 2.1);
      pushed(s, Look.SPOTTED, -4.7, 16.1, 2.4, 1.4, Fx.out(part(t, first, 0.9)));
      double last = 2.4;
      pushed(s, Look.SECOND, -5.4, 6.1, 1.8, -0.8, Fx.out(part(t, last, 0.7)));
      for (int i = 2; i < 5; i++) {
         ring(s, THREE[i][0], THREE[i][1], 0.4, 6, part(t, when(THREE, i, 2.1), 0.8), GOLD);
      }

      ring(s, -6.2, 6.4, 1, 10, part(t, last, 0.9), GOLD);
      s.shake = shaken(t, last, 0.7);
   }

   // ------------------------------------------------------------ signs in the picture

   private void pop(Graphics2D g, String s, double x, double y, double p, float size, Color c) {
      if (p <= 0) {
         return;
      }

      AffineTransform at = g.getTransform();
      double k = Math.max(0.01, Fx.over(p));
      g.translate(x, y);
      g.scale(k, k);
      Font f = this.bold.apply(size);
      Ui.center(g, f, new Color(0, 0, 0, 130), s, 2, 4);
      Ui.center(g, f, c, s, 0, 0);
      g.setTransform(at);
   }

   private void signs(Graphics2D g, Eye eye, int table, double t) {
      switch (MODES[table]) {
         case SPEED -> {
            double p = part(t, 0.1, 2.5);
            this.pop(g, String.format(java.util.Locale.ROOT, "0:%04.1f", 23.7 * p), 606, 306, part(t, 0.05, 0.3), p >= 1 ? 66 : 58, p >= 1 ? GOLD : Color.WHITE);
         }
         case SNOOKER -> {
            double p = part(t, 0.4, 1.9);
            int count = (int)Math.round(75 * (1 - (1 - p) * (1 - p)));
            if (count > 0) {
               this.pop(g, "" + count, 640, 170, part(t, 0.4, 0.3), p >= 1 ? 104 : 92, p >= 1 ? GOLD : Color.WHITE);
            }
         }
         case FOUR -> {
            double[] p = eye.see(table * GAP + 5.2, 13.2, 3.4);
            this.pop(g, "+1", p[0], Math.max(140, p[1]), part(t, 2.1, 0.35), 74, GOLD);
         }
         case THREE -> {
            for (int i = 2; i < 5; i++) {
               double[] p = eye.see(table * GAP + THREE[i][0] * 0.78, THREE[i][1] - 1.5, 2.4);
               if (p[2] > 2 && (p[0] > 480 || p[1] > 200)) {
                  this.pop(g, "" + (i - 1), p[0], Math.max(118, p[1]), part(t, when(THREE, i, 2.1), 0.3), (float)Math.max(24, Math.min(64, 1500 / p[2])), GOLD);
               }
            }
         }
         default -> {
         }
      }
   }
}
