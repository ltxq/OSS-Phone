package dev.ossphone.chess;

import dev.ossphone.os.Aside;
import java.awt.geom.Area;
import java.awt.geom.PathIterator;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/** The pieces as solid bodies, turned on a lathe and lit by a lamp, seen a little from above. A picture is 100 x 100 of their own measure. */
final class Carved {
   private static final double TILT = Math.toRadians(27.0);
   private static final double UP = Math.cos(TILT);
   private static final double DOWN = Math.sin(TILT);
   /** Where the middle of the foot is in the picture. */
   private static final double FOOT = 81.0;
   private static final double[] LAMP = unit(-0.55, 0.85, 0.62);
   private static final double[] HALF = unit(-0.55, 0.85 + DOWN, 0.62 + UP);
   private static final double[][] HORSE = horse();

   private Carved() {
   }

   private static double[] unit(double x, double y, double z) {
      double l = Math.sqrt(x * x + y * y + z * z);
      return new double[]{x / l, y / l, z / l};
   }

   // ------------------------------------------------------------ bodies: how far a point is from them

   /** A ring or a disc with round edges: {@code r} wide, from {@code a} to {@code b}. */
   private static double slab(double q, double y, double r, double a, double b, double round) {
      double dx = q - (r - round);
      double dy = Math.abs(y - (a + b) * 0.5) - ((b - a) * 0.5 - round);
      return Math.min(Math.max(dx, dy), 0.0) + Math.hypot(Math.max(dx, 0.0), Math.max(dy, 0.0)) - round;
   }

   private static double egg(double q, double y, double cy, double rx, double ry) {
      double k = Math.hypot(q / rx, (y - cy) / ry);
      double n = Math.hypot(q / (rx * rx), (y - cy) / (ry * ry));
      return n < 1.0E-9 ? -Math.min(rx, ry) : k * (k - 1.0) / n;
   }

   /** The stem: wide below, drawn in quickly, narrow above. */
   private static double stem(double q, double y, double a, double b, double wide, double narrow, double bend) {
      double t = Math.max(0.0, Math.min(1.0, (y - a) / (b - a)));
      double r = narrow + (wide - narrow) * Math.pow(1.0 - t, bend);
      return Math.max((q - r) * 0.72, Math.max(a - y, y - b));
   }

   private static double box(double x, double y, double z, double cy, double hx, double hy, double hz, double round) {
      double dx = Math.abs(x) - hx + round;
      double dy = Math.abs(y - cy) - hy + round;
      double dz = Math.abs(z) - hz + round;
      double ox = Math.max(dx, 0.0);
      double oy = Math.max(dy, 0.0);
      double oz = Math.max(dz, 0.0);
      return Math.min(Math.max(dx, Math.max(dy, dz)), 0.0) + Math.sqrt(ox * ox + oy * oy + oz * oz) - round;
   }

   private static double far(int kind, double x, double y, double z) {
      double q = Math.hypot(x, z);
      double foot = kind == Board.PAWN ? 20.0 : 23.0;
      double d = Math.min(slab(q, y, foot, 0.0, 6.5, 2.4), slab(q, y, foot - 3.6, 6.0, 10.5, 2.0));
      switch (kind) {
         case Board.PAWN -> {
            d = Math.min(d, stem(q, y, 9.0, 38.0, 14.5, 6.2, 2.3));
            d = Math.min(d, slab(q, y, 11.5, 36.0, 40.0, 1.9));
            d = Math.min(d, egg(q, y, 49.0, 11.2, 11.2));
         }
         case Board.ROOK -> {
            d = Math.min(d, stem(q, y, 9.0, 48.0, 17.0, 11.0, 2.2));
            d = Math.min(d, slab(q, y, 15.5, 44.0, 48.0, 1.8));
            double top = Math.max(slab(q, y, 17.0, 48.0, 64.0, 1.4), -Math.max(q - 10.5, 57.0 - y));
            // Gaps in the battlements.
            for (int i = 0; i < 3; i++) {
               double a = i * Math.PI / 3.0 + 0.0;
               top = Math.max(top, -Math.max(Math.abs(x * Math.cos(a) + z * Math.sin(a)) - 2.4, 57.5 - y));
            }

            d = Math.min(d, top);
         }
         case Board.BISHOP -> {
            d = Math.min(d, stem(q, y, 9.0, 48.0, 17.0, 6.4, 2.4));
            d = Math.min(d, slab(q, y, 12.5, 45.0, 49.0, 1.9));
            double head = egg(q, y, 61.0, 10.6, 14.5);
            double cut = (x * 0.80 + (y - 66.0) * 0.60);
            head = Math.max(head, -Math.max(Math.abs(cut - 3.2) - 1.25, -(x * -0.60 + (y - 66.0) * 0.80) - 1.5));
            d = Math.min(d, Math.min(head, egg(q, y, 77.5, 3.4, 3.4)));
         }
         case Board.QUEEN -> {
            d = Math.min(d, stem(q, y, 9.0, 55.0, 17.5, 6.8, 2.4));
            d = Math.min(d, Math.min(slab(q, y, 13.5, 50.0, 54.0, 1.9), slab(q, y, 10.5, 54.0, 57.5, 1.6)));
            double t = Math.max(0.0, Math.min(1.0, (y - 56.0) / 17.0));
            double cup = Math.max((q - (7.8 + 8.6 * t * t)) * 0.75, Math.max(56.0 - y, y - 73.0));
            d = Math.min(d, cup);
            double a = Math.atan2(z, x);
            double part = Math.PI / 4.0;
            a -= Math.round(a / part) * part;
            double px = q * Math.cos(a) - 14.2;
            double pz = q * Math.sin(a);
            d = Math.min(d, Math.sqrt(px * px + pz * pz + (y - 74.0) * (y - 74.0)) - 3.3);
            d = Math.min(d, Math.min(egg(q, y, 72.0, 10.0, 7.0), egg(q, y, 81.5, 3.7, 3.7)));
         }
         case Board.KING -> {
            d = Math.min(d, stem(q, y, 9.0, 55.0, 17.5, 7.4, 2.4));
            d = Math.min(d, Math.min(slab(q, y, 14.0, 50.0, 54.0, 1.9), slab(q, y, 11.0, 54.0, 57.5, 1.6)));
            double t = Math.max(0.0, Math.min(1.0, (y - 56.0) / 16.0));
            d = Math.min(d, Math.max((q - (8.2 + 7.0 * t)) * 0.85, Math.max(56.0 - y, y - 72.0)));
            d = Math.min(d, Math.min(slab(q, y, 16.0, 70.0, 73.5, 1.6), egg(q, y, 73.0, 12.5, 6.0)));
            d = Math.min(d, Math.min(box(x, y, z, 84.5, 2.3, 7.5, 2.3, 0.8), box(x, y, z, 86.0, 6.6, 2.2, 2.3, 0.8)));
         }
         default -> {
            d = Math.min(d, slab(q, y, 16.0, 10.0, 14.0, 1.8));
            // Turned a little, so that it is seen to be thick.
            double hx = x * 0.90 - z * 0.44;
            double hz = x * 0.44 + z * 0.90;
            double flat = polygon(hx, y);
            double thick = 8.6 - Math.max(0.0, y - 44.0) * 0.10 - Math.max(0.0, -hx - 8.0) * 0.18;
            double a = flat + 5.0;
            double b = Math.abs(hz) - thick + 5.0;
            double body = Math.min(Math.max(a, b), 0.0) + Math.hypot(Math.max(a, 0.0), Math.max(b, 0.0)) - 5.0;
            // Eyes, and a mane in locks.
            body = Math.max(body, 2.1 - Math.sqrt((hx + 9.0) * (hx + 9.0) + (y - 55.0) * (y - 55.0) + Math.pow(Math.abs(hz) - thick, 2.0)));
            if (hx > 5.0) {
               body += 0.45 * Math.max(0.0, Math.sin(y * 0.95 + hx * 0.5)) * Math.min(1.0, (hx - 5.0) / 4.0);
            }

            d = Math.min(d, body * 0.85);
         }
      }

      return d;
   }

   /** The outline of the horse's head, as corners. */
   private static double[][] horse() {
      java.awt.geom.Path2D.Double p = new java.awt.geom.Path2D.Double();
      p.moveTo(-14.5, 11.0);
      p.curveTo(-15.0, 26.0, -1.0, 30.0, -1.5, 42.0);
      p.curveTo(-6.0, 38.5, -10.0, 39.5, -13.5, 35.5);
      p.curveTo(-17.0, 31.5, -23.0, 34.0, -23.5, 39.5);
      p.curveTo(-23.5, 45.0, -17.5, 50.0, -15.5, 56.0);
      p.curveTo(-14.0, 61.5, -10.0, 65.0, -6.5, 67.5);
      p.lineTo(-4.0, 77.0);
      p.lineTo(1.5, 69.5);
      p.curveTo(17.0, 66.0, 23.0, 42.0, 15.0, 11.0);
      p.closePath();
      List<double[]> l = new ArrayList<>();
      double[] c = new double[6];
      for (PathIterator i = new Area(p).getPathIterator(null, 0.08); !i.isDone(); i.next()) {
         if (i.currentSegment(c) != PathIterator.SEG_CLOSE) {
            l.add(new double[]{c[0], c[1]});
         }
      }

      return l.toArray(new double[0][]);
   }

   private static double polygon(double x, double y) {
      double best = 1.0E9;
      boolean in = false;
      for (int i = 0, j = HORSE.length - 1; i < HORSE.length; j = i++) {
         double[] a = HORSE[i];
         double[] b = HORSE[j];
         double ex = b[0] - a[0];
         double ey = b[1] - a[1];
         double wx = x - a[0];
         double wy = y - a[1];
         double l = ex * ex + ey * ey;
         double t = l < 1.0E-12 ? 0.0 : Math.max(0.0, Math.min(1.0, (wx * ex + wy * ey) / l));
         double dx = wx - ex * t;
         double dy = wy - ey * t;
         best = Math.min(best, dx * dx + dy * dy);
         if (a[1] > y != b[1] > y && x < (b[0] - a[0]) * (y - a[1]) / (b[1] - a[1]) + a[0]) {
            in = !in;
         }
      }

      return in ? -Math.sqrt(best) : Math.sqrt(best);
   }

   // ------------------------------------------------------------ the picture

   /** Red, green, blue and how much covers; one ray. */
   private static void ray(int kind, boolean white, double sx, double sy, double[] out) {
      double u = (sx - 50.0) / 0.98;
      double v = (FOOT - sy) / 0.98;
      // Starts well before the piece and goes away from the player, downwards.
      double x = u;
      double y = v * UP + 70.0 * DOWN;
      double z = -v * DOWN + 70.0 * UP;
      double gone = 0.0;
      boolean hit = false;
      for (int i = 0; i < 70 && gone < 150.0; i++) {
         double d = far(kind, x, y, z);
         if (d < 0.05) {
            hit = true;
            break;
         }

         d *= 0.92;
         x += 0.0;
         y -= d * DOWN;
         z -= d * UP;
         gone += d;
         if (y < -0.5) {
            break;
         }
      }

      if (!hit) {
         // The board: a shadow close around the foot, longer away from the lamp.
         double gy = -v / DOWN;
         double gx = u;
         double away = Math.hypot(gx - 4.0, (gy + 3.0)) - (kind == Board.PAWN ? 19.0 : 22.0);
         double edge = Math.min(1.0, Math.min(Math.min(sx, 100.0 - sx), 100.0 - sy) / 6.0);
         out[0] = out[1] = out[2] = 0.0;
         out[3] = 0.52 * Math.max(0.0, Math.min(1.0, 1.0 - away / 11.0)) * Math.max(0.0, edge);
         return;
      }

      double e = 0.12;
      double nx = far(kind, x + e, y, z) - far(kind, x - e, y, z);
      double ny = far(kind, x, y + e, z) - far(kind, x, y - e, z);
      double nz = far(kind, x, y, z + e) - far(kind, x, y, z - e);
      double l = Math.max(1.0E-9, Math.sqrt(nx * nx + ny * ny + nz * nz));
      nx /= l;
      ny /= l;
      nz /= l;
      // How much of its surroundings a spot sees.
      double open = 1.0;
      for (int i = 1; i <= 3; i++) {
         double s = i * 2.2;
         open -= Math.max(0.0, s - far(kind, x + nx * s, y + ny * s, z + nz * s)) / s * 0.26;
      }

      double lit = Math.max(0.0, nx * LAMP[0] + ny * LAMP[1] + nz * LAMP[2]);
      if (lit > 0.0) {
         // Its own shadow, with a soft edge.
         double shade = 1.0;
         double t = 1.2;
         for (int i = 0; i < 18 && t < 45.0; i++) {
            double d = far(kind, x + nx * 0.3 + LAMP[0] * t, y + ny * 0.3 + LAMP[1] * t, z + nz * 0.3 + LAMP[2] * t);
            shade = Math.min(shade, 9.0 * d / t);
            if (d < 0.03) {
               shade = 0.0;
               break;
            }

            t += Math.max(0.6, d);
         }

         lit *= 0.25 + 0.75 * Math.max(0.0, shade);
      }

      double see = Math.max(0.0, ny * DOWN + nz * UP);
      double shine = Math.max(0.0, nx * HALF[0] + ny * HALF[1] + nz * HALF[2]);
      double rim = Math.pow(1.0 - see, 3.0);
      double sky = 0.5 + 0.5 * ny;
      double warm = Math.max(0.0, nx) * 0.16;
      if (white) {
         double k = (0.42 + 0.22 * sky + 0.74 * lit) * (0.25 + 0.75 * open);
         double s = 70.0 * Math.pow(shine, 46.0) * open + 26.0 * Math.pow(shine, 9.0);
         out[0] = 250.0 * k + s + 26.0 * warm;
         out[1] = 232.0 * k + s * 0.97;
         out[2] = 198.0 * k + s * 0.88;
         // The edge darkens a little, so that it stands out on the light squares.
         double dark = 1.0 - 0.62 * rim;
         out[0] *= dark;
         out[1] *= dark * 0.96;
         out[2] *= dark * 0.9;
      } else {
         double k = (0.34 + 0.30 * sky + 0.95 * lit) * open;
         double s = 165.0 * Math.pow(shine, 52.0) * open + 40.0 * Math.pow(shine, 8.0);
         out[0] = 54.0 * k + s + 50.0 * rim * sky + 40.0 * warm;
         out[1] = 43.0 * k + s * 0.94 + 38.0 * rim * sky + 20.0 * warm;
         out[2] = 42.0 * k + s * 0.90 + 35.0 * rim * sky;
      }

      out[3] = 1.0;
   }

   private static boolean even(double[] a, double[] b) {
      return Math.abs(a[3] - b[3]) < 0.01 && (a[3] < 0.004 || Math.abs(Math.min(255.0, a[0]) - Math.min(255.0, b[0])) + Math.abs(Math.min(255.0, a[1]) - Math.min(255.0, b[1])) < 14.0);
   }

   static BufferedImage picture(int piece, int size) {
      int kind = Math.abs(piece);
      int[] px = new int[size * size];
      Aside.rows(size, j -> {
         double[] c = new double[4];
         double[] first = new double[4];
         for (int i = 0; i < size; i++) {
            double r = 0.0;
            double g = 0.0;
            double b = 0.0;
            double a = 0.0;
            for (int n = 0; n < 4; n++) {
               // Two of the four corners tell whether there is anything to smooth.
               int k = n == 1 ? 3 : n == 3 ? 1 : n;
               if (n == 2 && even(first, c)) {
                  r *= 2.0;
                  g *= 2.0;
                  b *= 2.0;
                  a *= 2.0;
                  break;
               }

               ray(kind, piece > 0, (i + 0.25 + 0.5 * (k & 1)) * 100.0 / size, (j + 0.25 + 0.5 * (k >> 1)) * 100.0 / size, c);
               r += Math.min(255.0, c[0]) * c[3];
               g += Math.min(255.0, c[1]) * c[3];
               b += Math.min(255.0, c[2]) * c[3];
               a += c[3];
               if (n == 0) {
                  System.arraycopy(c, 0, first, 0, 4);
               }
            }

            if (a > 0.004) {
               px[j * size + i] = (int)(a * 63.75) << 24 | (int)(r / a) << 16 | (int)(g / a) << 8 | (int)(b / a);
            }
         }
      });
      BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
      img.setRGB(0, 0, size, size, px, 0, size);
      return img;
   }
}
