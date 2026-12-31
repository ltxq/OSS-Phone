package dev.ossphone.os.apps;

import dev.ossphone.os.Aside;
import dev.ossphone.os.Ui;
import dev.ossphone.sport.Club;
import dev.ossphone.sport.Golf;
import dev.ossphone.sport.Hole;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.concurrent.CompletableFuture;

/**
 * A hole seen from above: the ground as it is painted, light and lines of the same height for its hills, the wind that
 * moves over it, and where the ball goes. Upright the hole goes up the picture, sideways it goes to the right.
 */
final class GolfMap {
   /** Metres in one point, painted ground. */
   private static final class Ground {
      Hole hole;
      double midX;
      double midZ;
      double k;
      int w;
      int h;
      boolean wide;
      CompletableFuture<BufferedImage> image;

      boolean same(Ground o) {
         return this.hole == o.hole && this.w == o.w && this.h == o.h && this.wide == o.wide && Math.abs(this.k / o.k - 1.0) < 1.0E-6 && Math.abs(this.midX - o.midX) < 1.0E-6 && Math.abs(this.midZ - o.midZ) < 1.0E-6;
      }

      double sx(double x, double z) {
         return this.w * 0.5 + (this.wide ? z - this.midZ : x - this.midX) * this.k;
      }

      double sy(double x, double z) {
         return this.h * 0.5 + (this.wide ? x - this.midX : this.midZ - z) * this.k;
      }

      double x(double sx, double sy) {
         return this.midX + (this.wide ? sy - this.h * 0.5 : sx - this.w * 0.5) / this.k;
      }

      double z(double sx, double sy) {
         return this.midZ + (this.wide ? sx - this.w * 0.5 : this.h * 0.5 - sy) / this.k;
      }

      /** Several rows at the same time: a whole picture has half a million points. */
      BufferedImage paint() {
         BufferedImage out = new BufferedImage(this.w, this.h, BufferedImage.TYPE_INT_RGB);
         int[] to = ((DataBufferInt)out.getRaster().getDataBuffer()).getData();
         // One line for each of so many metres, fewer the more is seen.
         double span = this.h / this.k;
         double lines = span > 220.0 ? 1.0 : span > 90.0 ? 0.5 : span > 40.0 ? 0.2 : 0.05;
         double steep = span > 90.0 ? 5.0 : 9.0;
         int n = this.w + 1;
         float[] up = new float[n * (this.h + 1)];
         Aside.rows(this.h + 1, j -> {
            for (int i = 0; i < n; i++) {
               up[j * n + i] = (float)this.hole.height(this.x(i, j), this.z(i, j));
            }
         });
         Aside.rows(this.h, j -> {
            for (int i = 0; i < this.w; i++) {
               double x = this.x(i, j);
               double z = this.z(i, j);
               int c = this.hole.paint(x, z) & 0xFFFFFF;
               if (this.hole.ground(x, z) != Hole.Ground.WATER) {
                  float y = up[j * n + i];
                  float right = up[j * n + i + 1];
                  float down = up[(j + 1) * n + i];
                  // Light from the upper left.
                  double lit = Math.max(-1.0, Math.min(1.0, (right - y + down - y) * this.k * steep * 0.5));
                  c = blend(c, lit > 0.0 ? 0xFFF8D8 : 0x14304A, Math.abs(lit) * (lit > 0.0 ? 0.34 : 0.42));
                  double at = Math.floor(y / lines);
                  if (at != Math.floor(right / lines) || at != Math.floor(down / lines)) {
                     c = blend(c, 0x10301A, 0.2);
                  }
               }

               to[j * this.w + i] = c;
            }
         });
         return out;
      }
   }

   private static int blend(int a, int b, double t) {
      int r = (int)((a >> 16 & 255) * (1.0 - t) + (b >> 16 & 255) * t);
      int g = (int)((a >> 8 & 255) * (1.0 - t) + (b >> 8 & 255) * t);
      return r << 16 | g << 8 | (int)((a & 255) * (1.0 - t) + (b & 255) * t);
   }

   private Ground now;
   /** What was seen before, until the new one is painted. */
   private Ground last;
   private String flownFor = "";
   private double[][] flown = new double[0][];
   private float ox;
   private float oy;

   /** @param near only the ground between the ball and the flag, or the whole hole */
   private Ground look(Golf m, int w, int h, boolean wide, boolean near) {
      Hole hole = m.hole();
      double[] b = hole.bounds();
      double x = m.lie[0][0];
      double z = m.lie[0][1];
      double far = m.left(0);
      if (near && far < hole.length() * 0.6) {
         double room = Math.max(4.0, far * 0.38);
         b = new double[]{Math.min(x, hole.cupX) - room, Math.min(z, hole.cupZ) - room, Math.max(x, hole.cupX) + room, Math.max(z, hole.cupZ) + room};
      }

      Ground g = new Ground();
      g.hole = hole;
      g.w = w;
      g.h = h;
      g.wide = wide;
      // Filling the screen, the hole lies between what is written above and below it.
      double above = !near ? 0.0 : wide ? 74.0 : 215.0;
      double below = !near ? 0.0 : wide ? 185.0 : 245.0;
      double beside = near && wide ? 70.0 : 0.0;
      double fw = w - beside;
      double fh = h - above - below;
      g.k = Math.min((wide ? fw : fh) / (b[3] - b[1]), (wide ? fh : fw) / (b[2] - b[0]));
      double right = beside * 0.5 / g.k;
      double down = (above - below) * 0.5 / g.k;
      g.midX = (b[0] + b[2]) * 0.5 - (wide ? down : right);
      g.midZ = (b[1] + b[3]) * 0.5 + (wide ? -right : down);
      if (this.now == null || !this.now.same(g)) {
         if (this.now != null && this.now.image.isDone()) {
            this.last = this.now;
         }

         g.image = Aside.later(g::paint);
         this.now = g;
      }

      if (this.now.image.isDone()) {
         this.last = null;
         return this.now;
      }

      return this.last != null && this.last.hole == hole && this.last.w == w && this.last.wide == wide ? this.last : null;
   }

   /** Small, as a picture in a frame: the whole hole, the ball, the flag and the wind. */
   void small(Graphics2D g, Golf m, float x, float y, int w, int h, boolean wide, double t) {
      Shape clip = g.getClip();
      float round = Math.min(22.0F, w * 0.16F);
      g.setColor(new Color(0x17, 0x20, 0x3A, 110));
      g.fill(Ui.round(x - 2.0F, y - 1.0F, w + 12.0F, h + 12.0F, round));
      g.setColor(Color.WHITE);
      g.fill(Ui.round(x - 5.0F, y - 5.0F, w + 10.0F, h + 10.0F, round));
      g.clip(Ui.round(x, y, w, h, round - 4.0F));
      Ground v = this.look(m, w, h, wide, false);
      if (v == null) {
         g.setColor(new Color(0x6CBE4B));
         g.fill(Ui.round(x, y, w, h, round - 4.0F));
      } else {
         this.ground(g, m, v, x, y);
         float s = Math.min(1.0F, w / 200.0F + 0.25F);
         this.wind(g, m, v, w > 180 ? 9 : 4, 0.35F + s * 0.4F, t);
         this.flag(g, v, s);
         this.ball(g, m, v, s);
      }

      g.setClip(clip);
   }

   /** The whole screen. */
   boolean full(Graphics2D g, Golf m, int w, int h, boolean wide, double t) {
      this.ox = 0.0F;
      this.oy = 0.0F;
      g.setColor(new Color(0x3C7A3A));
      g.fillRect(0, 0, w, h);
      Ground v = this.look(m, w, h, wide, true);
      if (v == null) {
         return false;
      }

      this.ground(g, m, v, 0.0F, 0.0F);
      this.wind(g, m, v, 26, 1.0F, t);
      if (m.mine()) {
         this.path(g, m, v, t);
      }

      this.flag(g, v, 1.5F);
      this.ball(g, m, v, 1.35F);
      return true;
   }

   private void ground(Graphics2D g, Golf m, Ground v, float x, float y) {
      this.ox = x;
      this.oy = y;
      g.drawImage(v.image.join(), Math.round(x), Math.round(y), null);
      for (Hole.Tree tree : v.hole.trees) {
         double tx = x + v.sx(tree.x(), tree.z());
         double ty = y + v.sy(tree.x(), tree.z());
         double r = Math.max(1.5, 2.0 * tree.size() * v.k);
         if (tx < x - r * 2.0 || ty < y - r * 2.0 || tx > x + v.w + r * 2.0 || ty > y + v.h + r * 2.0) {
            continue;
         }

         if (r > 3.0) {
            g.setColor(new Color(0x10, 0x28, 0x1C, 80));
            g.fill(new Ellipse2D.Double(tx - r * 0.7, ty - r * 0.7, r * 2.0, r * 2.0));
         }

         g.setColor(new Color(0x2C5F2C));
         g.fill(new Ellipse2D.Double(tx - r, ty - r, r * 2.0, r * 2.0));
         if (r > 3.0) {
            g.setColor(new Color(0x4C8A3E));
            g.fill(new Ellipse2D.Double(tx - r * 0.75, ty - r * 0.8, r * 1.2, r * 1.2));
         }
      }
   }

   /** Nobody looks any more. */
   void forget() {
      this.now = null;
      this.last = null;
   }

   private static double part(double v) {
      return v - Math.floor(v);
   }

   /** Lines that flow with the wind, each with a head that says which way: longer and quicker the stronger it blows. */
   private void wind(Graphics2D g, Golf m, Ground v, int count, float size, double t) {
      double force = m.wind();
      if (force < 0.05) {
         return;
      }

      double dx = (v.wide ? m.windZ : m.windX) / force;
      double dy = (v.wide ? m.windX : -m.windZ) / force;
      double len = (52.0 + force * 13.0) * size;
      double speed = (34.0 + force * 20.0) * size;
      double across = Math.abs(dy) * v.w + Math.abs(dx) * v.h;
      double along = Math.abs(dx) * v.w + Math.abs(dy) * v.h + len * 2.0;
      int lanes = Math.max(2, (int)Math.round(Math.sqrt(count * across / along)));
      int each = Math.max(1, Math.round((float)count / lanes));
      int bends = 9;
      double[] px = new double[bends + 1];
      double[] py = new double[bends + 1];
      for (int i = 0; i < lanes * each; i++) {
         int lane = i % lanes;
         // Each lane has its own beginning, so that they do not march in rows.
         double shift = part(lane * 0.618 + i / lanes * 0.5 / each);
         double way = part((double)(i / lanes) / each + shift + t * speed * (0.85 + 0.3 * part(lane * 0.37)) / along);
         double head = (way - 0.5) * along;
         double side = ((lane + 0.5 + 0.5 * (part(i * 0.7548) - 0.5)) / lanes - 0.5) * across;
         double seen = Math.min(1.0, Math.min(way, 1.0 - way) * 7.0);
         for (int n = 0; n <= bends; n++) {
            double far = head - len * n / bends;
            double wave = Math.sin(far * 0.021 / size + lane * 2.1) * 9.0 * size + Math.sin(far * 0.009 / size + i) * 7.0 * size;
            px[n] = this.ox + v.w * 0.5 + dx * far - dy * (side + wave);
            py[n] = this.oy + v.h * 0.5 + dy * far + dx * (side + wave);
         }

         // First dark and wider, so that it is seen on sand as well.
         for (int pass = 0; pass < 2; pass++) {
            if (pass == 0) {
               Path2D.Double all = new Path2D.Double();
               all.moveTo(px[0], py[0]);
               for (int n = 1; n < bends - 1; n++) {
                  all.lineTo(px[n], py[n]);
               }

               g.setColor(new Color(0.06F, 0.13F, 0.25F, (float)(0.2 * seen)));
               g.setStroke(new BasicStroke(5.0F * size, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
               g.draw(all);
            } else {
               for (int n = 0; n < bends; n++) {
                  double k = 1.0 - (double)n / bends;
                  g.setColor(new Color(1.0F, 1.0F, 1.0F, (float)(0.95 * k * seen)));
                  g.setStroke(new BasicStroke((float)((1.2 + 2.6 * k) * size), BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
                  g.draw(new Line2D.Double(px[n], py[n], px[n + 1], py[n + 1]));
               }
            }

            double hx = px[0] - px[1];
            double hy = py[0] - py[1];
            double hl = Math.max(1.0E-6, Math.hypot(hx, hy));
            hx /= hl;
            hy /= hl;
            double tip = (pass == 0 ? 15.5 : 13.0) * size;
            double wing = (pass == 0 ? 9.5 : 7.5) * size;
            double back = (pass == 0 ? 6.0 : 4.0) * size;
            Path2D.Double p = new Path2D.Double();
            p.moveTo(px[0] + hx * tip, py[0] + hy * tip);
            p.lineTo(px[0] - hx * back - hy * wing, py[0] - hy * back + hx * wing);
            p.lineTo(px[0], py[0]);
            p.lineTo(px[0] - hx * back + hy * wing, py[0] - hy * back - hx * wing);
            p.closePath();
            g.setColor(pass == 0 ? new Color(0.06F, 0.13F, 0.25F, (float)(0.35 * seen)) : new Color(1.0F, 1.0F, 1.0F, (float)seen));
            g.fill(p);
         }
      }
   }

   /** Where a full swing goes: the way through the air, where it comes down, and how it rolls on. */
   double[][] flown(Golf m) {
      String now = m.at + "/" + m.lie[0][0] + "/" + m.lie[0][1] + "/" + m.club + "/" + m.aim + "/" + m.strike;
      if (!now.equals(this.flownFor)) {
         this.flownFor = now;
         this.flown = m.flight();
      }

      return this.flown;
   }

   private void path(Graphics2D g, Golf m, Ground v, double t) {
      double[][] way = this.flown(m);
      if (way.length < 2) {
         return;
      }

      Path2D.Double air = new Path2D.Double();
      Path2D.Double roll = new Path2D.Double();
      double[] down = null;
      air.moveTo(this.ox + v.sx(way[0][0], way[0][1]), this.oy + v.sy(way[0][0], way[0][1]));
      for (double[] p : way) {
         double x = this.ox + v.sx(p[0], p[1]);
         double y = this.oy + v.sy(p[0], p[1]);
         if (down == null) {
            air.lineTo(x, y);
            if (p[2] > 0.0) {
               down = new double[]{x, y};
               roll.moveTo(x, y);
            }
         } else {
            roll.lineTo(x, y);
         }
      }

      Color line = new Color(0xFFD23E);
      boolean putt = m.club == Club.PUTTER;
      if (!putt) {
         g.setColor(new Color(0x17, 0x20, 0x3A, 120));
         g.setStroke(new BasicStroke(8.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
         g.draw(air);
         g.setColor(line);
         g.setStroke(new BasicStroke(4.5F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
         g.draw(air);
      }

      if (down != null) {
         g.setColor(line);
         g.setStroke(new BasicStroke(4.5F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1.0F, new float[]{1.0F, 10.0F}, 0.0F));
         g.draw(roll);
      }

      double[] end = way[way.length - 1];
      double ex = this.ox + v.sx(end[0], end[1]);
      double ey = this.oy + v.sy(end[0], end[1]);
      boolean lost = end[2] > 1.0;
      double beat = 1.0 + 0.08 * Math.sin(t * 5.0);
      double r = 17.0 * beat;
      g.setColor(new Color(0x17, 0x20, 0x3A, 120));
      g.setStroke(new BasicStroke(8.0F));
      g.draw(new Ellipse2D.Double(ex - r, ey - r, r * 2.0, r * 2.0));
      g.setColor(lost ? new Color(0xFF5A48) : line);
      g.setStroke(new BasicStroke(4.5F));
      g.draw(new Ellipse2D.Double(ex - r, ey - r, r * 2.0, r * 2.0));
      if (lost) {
         g.draw(new Line2D.Double(ex - 7.0, ey - 7.0, ex + 7.0, ey + 7.0));
         g.draw(new Line2D.Double(ex - 7.0, ey + 7.0, ex + 7.0, ey - 7.0));
      } else {
         g.fill(new Ellipse2D.Double(ex - 4.0, ey - 4.0, 8.0, 8.0));
      }
   }

   private void flag(Graphics2D g, Ground v, float s) {
      double fx = this.ox + v.sx(v.hole.cupX, v.hole.cupZ);
      double fy = this.oy + v.sy(v.hole.cupX, v.hole.cupZ);
      g.setColor(new Color(0x17203A));
      g.fill(new Ellipse2D.Double(fx - 5.0 * s, fy - 3.0 * s, 10.0 * s, 6.0 * s));
      g.setColor(Color.WHITE);
      g.setStroke(new BasicStroke(3.0F * s, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.draw(new Line2D.Double(fx, fy, fx, fy - 26.0 * s));
      Path2D.Double p = new Path2D.Double();
      p.moveTo(fx, fy - 27.0 * s);
      p.lineTo(fx + 17.0 * s, fy - 20.0 * s);
      p.lineTo(fx, fy - 13.0 * s);
      p.closePath();
      g.setColor(new Color(0xF2402E));
      g.fill(p);
   }

   private void ball(Graphics2D g, Golf m, Ground v, float s) {
      boolean flies = m.phase == Golf.Phase.FLY;
      double x = flies ? m.ballX() : m.lie[m.turn()][0];
      double z = flies ? m.ballZ() : m.lie[m.turn()][1];
      double bx = this.ox + v.sx(x, z);
      double by = this.oy + v.sy(x, z);
      g.setColor(new Color(0x17203A));
      g.fill(new Ellipse2D.Double(bx - 7.0 * s, by - 7.0 * s, 14.0 * s, 14.0 * s));
      g.setColor(Color.WHITE);
      g.fill(new Ellipse2D.Double(bx - 5.0 * s, by - 5.0 * s, 10.0 * s, 10.0 * s));
   }

   /** The direction from the ball to that point of the screen, or none when it is too close to tell. */
   Double aim(Golf m, float x, float y) {
      Ground v = this.now;
      if (v == null || !v.image.isDone()) {
         return null;
      }

      double dx = v.x(x, y) - m.lie[0][0];
      double dz = v.z(x, y) - m.lie[0][1];
      return Math.hypot(dx, dz) * v.k < 26.0 ? null : Double.valueOf(Math.atan2(dx, dz));
   }
}
