package dev.ossphone.draw;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** One line with a brush: from the points of a hand to dabs of color on a layer. */
final class Stroke {
   /** Screen pixels a second at which a line is as thin as it gets. */
   private static final float FAST = 2200.0F;
   private final Sheet sheet;
   private final Brush brush;
   private final Guide guide;
   private final Wet wet;
   private final Tiles tiles;
   private final Wet.Ink ink = new Wet.Ink();
   private final float size;
   private final int color;
   private final long seed;
   private final List<float[]> points = new ArrayList<>();
   private final float[] bristles = new float[64];
   /** Corners stay corners. */
   private boolean straight;
   private Random random;
   private float steady;
   private float handX;
   private float handY;
   private float[] handEnd;
   private float thin = 1.0F;
   private long lastAt;
   // A pen: how much it changes, and how hard it presses; below 0 it is a mouse.
   private float penSize;
   private float penFlow;
   private float force = -1.0F;
   private float held = -1.0F;
   private float flow = 1.0F;
   // The walk along the line.
   private float atX;
   private float atY;
   private float length;
   private float rest;
   private float total = -1.0F;
   private int count;
   private float way;
   private double chosenWay = Double.NaN;
   private int load;
   private Area direct = new Area();
   private float[][] carried;
   private int carriedSide;
   private float[][] dabbed;

   /** @param color 0xRRGGBB */
   Stroke(Sheet sheet, Brush brush, Guide guide, float size, float opacity, int color, boolean erase, long seed) {
      this(sheet, new Tiles(sheet.now()), brush, guide, size, opacity, color, erase, seed);
   }

   /** @param tiles where what was there before is kept */
   Stroke(Sheet sheet, Tiles tiles, Brush brush, Guide guide, float size, float opacity, int color, boolean erase, long seed) {
      this.sheet = sheet;
      this.brush = brush;
      this.guide = guide;
      this.size = Math.max(brush.act == Brush.Act.PIXEL ? 1.0F : 0.6F, size);
      this.color = color & 0xFFFFFF;
      this.seed = seed;
      this.wet = sheet.wet();
      this.wet.clear();
      this.wet.fresh.clear();
      this.tiles = tiles;
      this.ink.color = this.color;
      this.ink.many = (brush.many() || brush.core) && !erase;
      this.ink.opacity = opacity;
      this.ink.erase = erase;
      this.ink.mode = brush.mode;
      this.ink.grain = brush.grain;
      this.ink.depth = brush.depth;
      this.ink.rim = brush.rim;
      if (this.ink.many) {
         this.wet.rgb();
      }

      this.begin();
   }

   void steady(float much) {
      this.steady = much;
   }

   void pen(float size, float flow) {
      this.penSize = size;
      this.penFlow = flow;
   }

   /** Before each point: how hard the pen presses there. */
   void force(float force) {
      this.force = force;
   }

   private boolean pressed() {
      return this.held >= 0.0F;
   }

   private float pale() {
      return this.pressed() ? 1.0F - this.penFlow * (1.0F - this.held) : 1.0F;
   }

   private float small() {
      return 1.0F - this.penSize * (1.0F - this.held);
   }

   /** How much color one dab gives, so that all of them together give what the pressure says. */
   private float flow() {
      float f = this.brush.flow;
      if (this.flow >= 0.999F || this.brush.most) {
         return f * this.flow;
      }

      double n = Math.max(1.0, 1.0 / Math.max(0.02, this.brush.gap));
      double all = 1.0 - Math.pow(1.0 - Math.min(0.9999, f), n);
      return (float)(1.0 - Math.pow(1.0 - all * this.flow, 1.0 / n));
   }

   Tiles tiles() {
      return this.tiles;
   }

   private void begin() {
      this.random = new Random(this.seed);
      for (int i = 0; i < this.bristles.length; i++) {
         float v = this.random.nextFloat();
         this.bristles[i] = v < 0.28F ? 0.0F : 0.35F + 0.65F * this.random.nextFloat();
      }

      this.length = 0.0F;
      this.rest = 0.0F;
      this.count = 0;
      this.load = this.color;
   }

   // ------------------------------------------------------------ the hand

   Area down(float x, float y) {
      this.handX = x;
      this.handY = y;
      this.lastAt = System.nanoTime();
      this.held = this.force;
      this.thin = this.pressed() ? this.small() : 1.0F;
      this.flow = this.pale();
      this.points.add(new float[]{x, y, this.thin, this.flow});
      this.atX = x;
      this.atY = y;
      this.dab(x, y, this.thin);
      return this.lay();
   }

   /** @param zoom screen pixels for one of the picture */
   Area move(float x, float y, float zoom) {
      if (this.guide.ruler != Guide.Ruler.NONE) {
         float[] p = this.points.get(0);
         if (Double.isNaN(this.chosenWay)) {
            if (Math.hypot(x - p[0], y - p[1]) * zoom < 9.0) {
               return new Area();
            }

            this.chosenWay = this.guide.way(x - p[0], y - p[1]);
         }

         float[] q = this.guide.lead(p[0], p[1], x, y, this.sheet.w, this.sheet.h, this.chosenWay);
         x = q[0];
         y = q[1];
      }

      float k = this.brush.act == Brush.Act.PIXEL ? 1.0F : 1.0F / (1.0F + this.steady * 1.3F);
      this.handX += (x - this.handX) * k;
      this.handY += (y - this.handY) * k;
      this.point(this.handX, this.handY, zoom);
      if (this.force >= 0.0F) {
         // A little behind, or every tremble of the hand is a knot in the line.
         this.held = this.held < 0.0F ? this.force : this.held + (this.force - this.held) * Math.max(0.45F, k);
      }

      this.handEnd = new float[]{x, y};
      return this.lay();
   }


   private void point(float x, float y, float zoom) {
      float[] last = this.points.get(this.points.size() - 1);
      double far = Math.hypot(x - last[0], y - last[1]);
      if (far * zoom < (this.brush.act == Brush.Act.PIXEL ? 0.0 : 0.8) || far <= 0.0) {
         return;
      }

      long now = System.nanoTime();
      if (this.pressed()) {
         this.thin = this.small();
      } else if (this.brush.speed > 0.0F) {
         float v = (float)(far * zoom / Math.max(0.002, (now - this.lastAt) / 1.0E9));
         float to = 1.0F - this.brush.speed * Math.min(1.0F, v / FAST);
         this.thin += (to - this.thin) * 0.3F;
      }

      this.lastAt = now;
      this.points.add(new float[]{x, y, this.thin, this.pale()});
      this.piece(this.points.size() - 1);
   }

   Area up(float zoom) {
      if (this.handEnd != null && this.steady > 0.0F) {
         this.point(this.handEnd[0], this.handEnd[1], zoom);
      }

      this.tail();
      if (this.brush.taper && this.brush.act == Brush.Act.PAINT && !this.pressed()) {
         // Now that it is known where it ends, once more with a thin end.
         this.total = this.length;
         this.again();
      }

      return this.lay();
   }

   private void again() {
      this.wet.clear();
      this.begin();
      float[] p = this.points.get(0);
      this.atX = p[0];
      this.atY = p[1];
      this.dab(p[0], p[1], p[2]);
      for (int i = 1; i < this.points.size(); i++) {
         this.piece(i);
      }

      this.tail();
   }

   /** A finished line in one go, its corners as they are. */
   void path(List<float[]> line) {
      this.straight = true;
      float[] p = line.get(0);
      this.atX = p[0];
      this.atY = p[1];
      this.rest = 0.0F;
      this.dab(p[0], p[1], 1.0F);
      for (int i = 1; i < line.size(); i++) {
         this.line(line.get(i)[0], line.get(i)[1], 1.0F, 1.0F);
      }
   }

   Area lay() {
      if (!this.brush.paints()) {
         Area a = this.direct;
         this.direct = new Area();
         return a;
      }

      return this.wet.lay(this.sheet, this.tiles, this.ink);
   }

   /** As if it had never been. */
   Area cancel() {
      Area a = this.tiles.restore();
      this.wet.clear();
      this.wet.fresh.clear();
      return a;
   }

   // ------------------------------------------------------------ along the line

   /** From the middle of the last two points to the middle of the next two, round the one between. */
   private void piece(int i) {
      float[] b = this.points.get(i);
      float[] a = this.points.get(i - 1);
      if (this.brush.act == Brush.Act.PIXEL) {
         this.line(b[0], b[1], 1.0F, 1.0F);
         return;
      }

      float sx = this.atEndX(i - 1);
      float sy = this.atEndY(i - 1);
      float ex = (a[0] + b[0]) * 0.5F;
      float ey = (a[1] + b[1]) * 0.5F;
      int n = (int)Math.max(1.0, Math.min(40.0, Math.ceil((Math.hypot(a[0] - sx, a[1] - sy) + Math.hypot(ex - a[0], ey - a[1])) / 3.0)));
      float k0 = a[2];
      for (int s = 1; s <= n; s++) {
         float t = s / (float)n;
         float u = 1.0F - t;
         this.flow = a[3] + (b[3] - a[3]) * t;
         this.line(u * u * sx + 2.0F * u * t * a[0] + t * t * ex, u * u * sy + 2.0F * u * t * a[1] + t * t * ey, k0 + (b[2] - k0) * (s - 1) / n, k0 + (b[2] - k0) * t);
      }
   }

   private float atEndX(int i) {
      return i == 0 ? this.points.get(0)[0] : (this.points.get(i - 1)[0] + this.points.get(i)[0]) * 0.5F;
   }

   private float atEndY(int i) {
      return i == 0 ? this.points.get(0)[1] : (this.points.get(i - 1)[1] + this.points.get(i)[1]) * 0.5F;
   }

   private void tail() {
      float[] p = this.points.get(this.points.size() - 1);
      if (this.points.size() > 1 && this.brush.act != Brush.Act.PIXEL) {
         this.line(p[0], p[1], p[2], p[2]);
      }
   }

   private void line(float x, float y, float k0, float k1) {
      float dx = x - this.atX;
      float dy = y - this.atY;
      float d = (float)Math.hypot(dx, dy);
      if (d <= 0.0F) {
         return;
      }

      if (this.brush.act == Brush.Act.PIXEL) {
         int steps = Math.max(Math.abs((int)Math.floor(x) - (int)Math.floor(this.atX)), Math.abs((int)Math.floor(y) - (int)Math.floor(this.atY)));
         for (int i = 1; i <= steps; i++) {
            this.dab(this.atX + dx * i / steps, this.atY + dy * i / steps, 1.0F);
         }

         this.atX = x;
         this.atY = y;
         return;
      }

      float to = (float)Math.atan2(dy, dx);
      if (this.count <= 1 || this.straight) {
         this.way = to;
      } else {
         float turn = (float)Math.IEEEremainder(to - this.way, Math.PI * 2.0);
         this.way += turn * Math.min(1.0F, d / Math.max(2.0F, this.size * 0.25F));
      }

      float done = 0.0F;
      while (true) {
         float k = k0 + (k1 - k0) * done / d;
         float step = Math.max(this.brush.tip == Brush.Tip.STAMP ? 2.0F : 0.5F, this.size * (this.brush.gap * (0.3F + 0.7F * k)));
         float need = step - this.rest;
         if (done + need > d) {
            this.rest += d - done;
            this.length += d - done;
            break;
         }

         done += need;
         this.length += need;
         this.rest = 0.0F;
         this.dab(this.atX + dx * done / d, this.atY + dy * done / d, k0 + (k1 - k0) * done / d);
      }

      this.atX = x;
      this.atY = y;
   }

   private float taper() {
      if (!this.brush.taper || this.straight || this.pressed()) {
         return 1.0F;
      }

      float over = this.size * 2.2F + 14.0F;
      if (this.total >= 0.0F) {
         if (this.total < this.size * 0.4F + 2.0F) {
            return 1.0F;
         }

         over = Math.min(over, this.total * 0.45F);
      }

      float k = Math.min(1.0F, this.length / over);
      if (this.total >= 0.0F) {
         k = Math.min(k, Math.max(0.0F, (this.total - this.length) / over));
      }

      return 0.08F + 0.92F * (float)Math.sqrt(k) * (1.6F - 0.6F * (float)Math.sqrt(k));
   }

   // ------------------------------------------------------------ dabs

   private static int lerp(int a, int b, float k) {
      int out = 0;
      for (int s = 16; s >= 0; s -= 8) {
         int v = a >> s & 255;
         out |= Blend.clamp(v + ((b >> s & 255) - v) * k) << s;
      }

      return out;
   }

   private int mixed(float x, float y, float r) {
      int[] px = this.sheet.now().px();
      float sr = 0.0F;
      float sg = 0.0F;
      float sb = 0.0F;
      float sa = 0.0F;
      for (int i = 0; i < 5; i++) {
         int ix = Math.round(x + (i == 1 ? r : i == 2 ? -r : 0.0F) * 0.5F);
         int iy = Math.round(y + (i == 3 ? r : i == 4 ? -r : 0.0F) * 0.5F);
         if (ix >= 0 && iy >= 0 && ix < this.sheet.w && iy < this.sheet.h) {
            int c = px[iy * this.sheet.w + ix];
            sa += c >>> 24;
            sr += c >> 16 & 255;
            sg += c >> 8 & 255;
            sb += c & 255;
         }
      }

      float mix = this.brush.mix;
      if (sa > 8.0F) {
         int there = Blend.clamp(sr * 255.0F / sa) << 16 | Blend.clamp(sg * 255.0F / sa) << 8 | Blend.clamp(sb * 255.0F / sa);
         this.load = this.count == 0 && mix > 0.9F ? there : lerp(this.load, there, mix * 0.35F * Math.min(1.0F, sa / 700.0F));
      }

      this.load = lerp(this.load, this.color, (1.0F - mix) * 0.18F);
      return this.load;
   }

   private int varied(float x, float y, float size) {
      int c = this.brush.mix > 0.0F ? this.mixed(x, y, size * 0.5F) : this.color;
      if (this.brush.hue > 0.0F) {
         float[] hsb = java.awt.Color.RGBtoHSB(c >> 16 & 255, c >> 8 & 255, c & 255, null);
         float more = this.brush.hue >= 1.0F ? 0.75F : 0.0F;
         c = java.awt.Color.HSBtoRGB(hsb[0] + (this.random.nextFloat() - 0.5F) * 2.0F * this.brush.hue, Math.max(more, hsb[1]), Math.max(more, hsb[2])) & 0xFFFFFF;
      }

      if (this.brush.shade > 0.0F) {
         c = Stamps.light(c, (this.random.nextFloat() - 0.5F) * 2.0F * this.brush.shade);
      }

      return c;
   }

   private void dab(float x, float y, float k) {
      Brush b = this.brush;
      if (b.act == Brush.Act.PIXEL) {
         int c = this.ink.many ? this.varied(x, y, 1.0F) : this.color;
         for (int i = 0; i < this.guide.copies(); i++) {
            float[] at = {(float)Math.floor(x) + 0.5F, (float)Math.floor(y) + 0.5F, 0.0F};
            this.guide.copy(i, at, this.sheet.w, this.sheet.h);
            this.pixels(at[0], at[1], c);
         }

         this.count++;
         return;
      }

      float size = this.size * Math.max(0.04F, k) * this.taper() * (1.0F - b.vary * this.random.nextFloat());
      float ox = b.scatter > 0.0F ? (this.random.nextFloat() - 0.5F) * 2.0F * b.scatter * this.size : 0.0F;
      float oy = b.scatter > 0.0F ? (this.random.nextFloat() - 0.5F) * 2.0F * b.scatter * this.size : 0.0F;
      float turn = (float)Math.toRadians(b.angle) + (b.follow ? this.way : 0.0F) + b.turn * (this.random.nextFloat() - 0.5F) * 6.2832F;
      long each = this.random.nextLong();
      int c = this.ink.many ? this.varied(x, y, size) : this.color;
      int copies = this.guide.copies();
      if (!b.paints() && this.dabbed == null) {
         this.dabbed = new float[copies][];
         this.carried = new float[copies][];
      }

      for (int i = 0; i < copies; i++) {
         float[] at = {x + ox, y + oy, turn};
         this.guide.copy(i, at, this.sheet.w, this.sheet.h);
         if (!b.paints()) {
            this.work(i, at[0], at[1], size);
         } else if (b.tip == Brush.Tip.STAMP) {
            this.stamp(at[0], at[1], size, at[2], c, each);
         } else if (b.tip == Brush.Tip.SPRAY) {
            this.spray(at[0], at[1], size, c, each);
         } else {
            this.soft(at[0], at[1], size * 0.5F, at[2], this.flow(), c);
         }
      }

      this.count++;
   }

   private void pixels(float x, float y, int c) {
      int n = Math.max(1, Math.round(this.size));
      int x0 = (int)Math.floor(x - (n - 1) * 0.5F);
      int y0 = (int)Math.floor(y - (n - 1) * 0.5F);
      for (int py = Math.max(0, y0); py < Math.min(this.sheet.h, y0 + n); py++) {
         for (int px = Math.max(0, x0); px < Math.min(this.sheet.w, x0 + n); px++) {
            int i = py * this.sheet.w + px;
            if (this.wet.a[i] <= 0.0F && (!this.brush.checks || (px + py & 1) == 0)) {
               this.wet.put(i, 1.0F, true, this.ink.many, this.ink.many ? Stamps.light(c, 0.0F) : c);
            }
         }
      }

      this.wet.touch(x0, y0, x0 + n, y0 + n);
   }

   private void spray(float x, float y, float size, int c, long seed) {
      Random r = new Random(seed);
      boolean drops = this.brush.scatter > 0.0F;
      int n = drops ? 7 : (int)Math.max(4.0F, Math.min(70.0F, size * 0.35F));
      for (int i = 0; i < n; i++) {
         double a = r.nextDouble() * Math.PI * 2.0;
         double d = Math.sqrt(r.nextDouble()) * (r.nextDouble() * 0.4 + 0.6) * size * 0.5;
         float q = drops ? size * (0.01F + 0.13F * (float)Math.pow(r.nextDouble(), 3.0)) : Math.max(0.55F, size * 0.006F * (0.6F + r.nextFloat()));
         this.soft((float)(x + Math.cos(a) * d), (float)(y + Math.sin(a) * d), q, 0.0F, this.brush.flow * this.flow * (drops ? 1.0F : 0.35F + 0.65F * r.nextFloat()), c);
      }
   }

   private void soft(float x, float y, float r, float turn, float flow, int c) {
      Brush b = this.brush;
      if (r < 0.7F) {
         // Thinner than a pixel: paler instead.
         flow *= r * r / 0.49F;
         r = 0.7F;
      }

      int x0 = Math.max(0, (int)Math.floor(x - r - 1.0F));
      int y0 = Math.max(0, (int)Math.floor(y - r - 1.0F));
      int x1 = Math.min(this.sheet.w, (int)Math.ceil(x + r + 1.0F) + 1);
      int y1 = Math.min(this.sheet.h, (int)Math.ceil(y + r + 1.0F) + 1);
      if (x1 <= x0 || y1 <= y0) {
         return;
      }

      float cos = (float)Math.cos(turn);
      float sin = (float)Math.sin(turn);
      float hard = b.tip == Brush.Tip.SPRAY ? 1.0F : b.hard;
      float wide = Math.max(1.0F, r * (1.0F - hard));
      boolean round = b.flat >= 1.0F && b.tip != Brush.Tip.BRISTLE && b.tip != Brush.Tip.SPONGE && b.tip != Brush.Tip.SQUARE;
      float thinner = 1.0F / Math.max(0.02F, b.flat);
      // A flat tip is never thinner than a pixel.
      if (b.flat < 1.0F && r * b.flat < 0.7F) {
         thinner = r / 0.7F;
      }

      float[] sponge = b.tip == Brush.Tip.SPONGE ? Grain.CHALK.noise() : null;
      float[] a = this.wet.a;
      int w = this.sheet.w;
      boolean many = this.ink.many;
      int white = Stamps.light(c, 0.88F);
      for (int py = y0; py < y1; py++) {
         float dy = py + 0.5F - y;
         for (int px = x0; px < x1; px++) {
            float dx = px + 0.5F - x;
            float u = dx * cos + dy * sin;
            float v = dy * cos - dx * sin;
            float d;
            if (round) {
               d = (float)Math.sqrt(dx * dx + dy * dy);
            } else if (b.flat < 1.0F) {
               // How far it is from the rim of an oval, near enough.
               float q = v * thinner;
               float e = (float)Math.sqrt(u * u + q * q);
               float grow = e <= 0.0F ? 1.0F : (float)Math.sqrt(u * u + q * q * thinner * thinner) / e;
               d = r - (r - e) / Math.max(1.0F, grow);
            } else if (b.tip == Brush.Tip.SQUARE) {
               d = Math.max(Math.abs(u), Math.abs(v));
            } else {
               d = (float)Math.sqrt(dx * dx + dy * dy);
            }

            float s = (r + 0.5F - d) / wide;
            if (s <= 0.0F) {
               continue;
            }

            if (s >= 1.0F) {
               s = 1.0F;
            } else if (wide > 1.0F) {
               s = s * s * (3.0F - 2.0F * s);
            }

            if (b.tip == Brush.Tip.BRISTLE) {
               float at = (v / r * 0.5F + 0.5F) * 62.0F;
               int i = Math.max(0, Math.min(62, (int)at));
               float f = at - i;
               s *= this.bristles[i] * (1.0F - f) + this.bristles[i + 1] * f;
            } else if (sponge != null) {
               s *= sponge[((int)(v + turn * 40.0F) & 255) << 8 | (int)(u + turn * 90.0F) & 255] > 0.55F ? 1.0F : 0.0F;
            }

            s *= flow;
            if (s <= 0.0F) {
               continue;
            }

            int i = py * w + px;
            if (b.core) {
               // White in the middle, its color beside it, and a glow around.
               float in = d / r;
               float full = in < 0.16F ? 1.0F : in < 0.24F ? 1.0F : (float)Math.exp(-(in - 0.24F) * 5.0F) * 0.7F * s;
               if (full > a[i]) {
                  a[i] = full;
                  if (many) {
                     this.wet.rgb()[i] = in < 0.14F ? white : in < 0.24F ? lerp(white, c, (in - 0.14F) * 10.0F) : c;
                  }
               }
            } else {
               this.wet.put(i, s, b.most, many, c);
            }
         }
      }

      this.wet.touch(x0, y0, x1, y1);
   }

   private BufferedImage scratch;

   private void stamp(float x, float y, float size, float turn, int c, long seed) {
      int side = (int)Math.ceil(size * 1.45F) + 4;
      if (this.scratch == null || this.scratch.getWidth() < side) {
         this.scratch = Layer.picture(side + 16, side + 16);
      }

      int sw = this.scratch.getWidth();
      int[] px = Layer.pixels(this.scratch);
      for (int i = 0; i < side; i++) {
         java.util.Arrays.fill(px, i * sw, i * sw + side, 0);
      }

      int x0 = (int)Math.floor(x - side * 0.5F);
      int y0 = (int)Math.floor(y - side * 0.5F);
      Graphics2D g = this.scratch.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
      g.translate(x - x0, y - y0);
      g.rotate(turn);
      g.scale(size * 0.5, size * 0.5);
      Stamps.draw(g, this.brush.stamp, c, new Random(seed), this.count);
      g.dispose();
      for (int sy = Math.max(0, -y0); sy < side && y0 + sy < this.sheet.h; sy++) {
         for (int sx = Math.max(0, -x0); sx < side && x0 + sx < this.sheet.w; sx++) {
            int p = px[sy * sw + sx];
            if (p >>> 24 != 0) {
               this.wet.put((y0 + sy) * this.sheet.w + x0 + sx, (p >>> 24) / 255.0F * this.brush.flow * this.flow, false, this.ink.many, Blend.plain(p) & 0xFFFFFF);
            }
         }
      }

      this.wet.touch(x0, y0, x0 + side, y0 + side);
   }

   // ------------------------------------------------------------ brushes that work on what is there

   private float mask(float dx, float dy, float r) {
      float d = (float)Math.sqrt(dx * dx + dy * dy);
      float s = (r + 0.5F - d) / Math.max(1.0F, r * (1.0F - this.brush.hard));
      return s <= 0.0F ? 0.0F : s >= 1.0F ? 1.0F : s * s * (3.0F - 2.0F * s);
   }

   private static int sample(int[] px, int w, int h, float x, float y) {
      float fx = Math.max(0.0F, Math.min(w - 1.001F, x));
      float fy = Math.max(0.0F, Math.min(h - 1.001F, y));
      int ix = (int)fx;
      int iy = (int)fy;
      int kx = (int)((fx - ix) * 255.0F);
      int ky = (int)((fy - iy) * 255.0F);
      int i = iy * w + ix;
      int r = ix + 1 < w ? 1 : 0;
      int d = iy + 1 < h ? w : 0;
      return Blend.lerp(Blend.lerp(px[i], px[i + r], kx), Blend.lerp(px[i + d], px[i + d + r], kx), ky);
   }

   private int fromX = -22;
   private int fromY;
   /** All of the picture, if it is not taken from this layer alone. */
   private int[] fromAll;

   /** How far beside the brush lies what the clone brush takes. */
   void from(float dx, float dy, int[] all) {
      this.fromAll = all;
      this.fromX = Math.round(dx);
      this.fromY = Math.round(dy);
   }

   private void work(int copy, float x, float y, float size) {
      float r = size * 0.5F;
      float[] last = this.dabbed[copy];
      float gx = last == null ? 0.0F : x - last[0];
      float gy = last == null ? 0.0F : y - last[1];
      this.dabbed[copy] = new float[]{x, y};
      Brush.Act act = this.brush.act;
      int cell = Math.max(3, Math.round(size / 7.0F));
      int more = act == Brush.Act.PUSH ? (int)Math.ceil(Math.max(Math.abs(gx), Math.abs(gy))) + 2 : act == Brush.Act.MOSAIC ? cell + 1 : (int)Math.ceil(size / 20.0F) + 2;
      int w = this.sheet.w;
      int h = this.sheet.h;
      int x0 = Math.max(0, (int)Math.floor(x - r - 1.0F));
      int y0 = Math.max(0, (int)Math.floor(y - r - 1.0F));
      int x1 = Math.min(w, (int)Math.ceil(x + r + 1.0F) + 1);
      int y1 = Math.min(h, (int)Math.ceil(y + r + 1.0F) + 1);
      if (x1 <= x0 || y1 <= y0) {
         return;
      }

      // A little more than what changes: it is read from.
      int ax = Math.max(0, x0 - more);
      int ay = Math.max(0, y0 - more);
      int bx = Math.min(w, x1 + more);
      int by = Math.min(h, y1 + more);
      this.tiles.keep(ax, ay, bx, by);
      boolean clones = act == Brush.Act.CLONE;
      if (clones && this.fromAll == null) {
         int cx0 = Math.max(0, x0 + this.fromX);
         int cy0 = Math.max(0, y0 + this.fromY);
         int cx1 = Math.min(w, x1 + this.fromX);
         int cy1 = Math.min(h, y1 + this.fromY);
         if (cx1 <= cx0 || cy1 <= cy0) {
            return;
         }

         // What was there before the stroke: it never copies its own copy.
         this.tiles.keep(cx0, cy0, cx1, cy1);
      }

      int[] px = this.tiles.layer.px();
      int sw = bx - ax;
      int sh = by - ay;
      int[] src = new int[sw * sh];
      for (int i = 0; i < sh; i++) {
         System.arraycopy(px, (ay + i) * w + ax, src, i * sw, sw);
      }

      float much = this.ink.opacity * this.flow;
      float[] held = null;
      boolean first = false;
      if (act == Brush.Act.SMUDGE) {
         if (this.carried[copy] == null) {
            this.carriedSide = (int)Math.ceil(this.size) + 4;
            this.carried[copy] = new float[this.carriedSide * this.carriedSide * 4];
            first = true;
         }

         held = this.carried[copy];
      }

      int left = (int)Math.floor(x - this.carriedSide * 0.5F);
      int top = (int)Math.floor(y - this.carriedSide * 0.5F);
      float far = Math.max(1.0F, size / 20.0F);
      for (int py = y0; py < y1; py++) {
         for (int qx = x0; qx < x1; qx++) {
            float dx = qx + 0.5F - x;
            float dy = py + 0.5F - y;
            float m = this.mask(dx, dy, r);
            int i = py * w + qx;
            if (this.sheet.chosen != null) {
               m *= (this.sheet.chosen[i] & 255) / 255.0F;
            }

            int sx = qx - ax;
            int sy = py - ay;
            int c = src[sy * sw + sx];
            int out = c;
            if (act == Brush.Act.SMUDGE) {
               int hx = qx - left;
               int hy = py - top;
               if (hx < 0 || hy < 0 || hx >= this.carriedSide || hy >= this.carriedSide) {
                  continue;
               }

               int q = (hy * this.carriedSide + hx) * 4;
               int o = 0;
               for (int s = 0; s < 4; s++) {
                  float v = c >>> 24 - s * 8 & 255;
                  float k = first ? v : held[q + s];
                  o = o << 8 | Blend.clamp(v + (k - v) * m * much);
                  held[q + s] = first ? v : k * much + v * (1.0F - much);
               }

               out = o;
            } else if (m <= 0.0F) {
               continue;
            } else {
               switch (act) {
                  case BLUR:
                  case SHARPEN: {
                     int a = 0;
                     int rr = 0;
                     int gg = 0;
                     int bb = 0;
                     for (int k = 0; k < 9; k++) {
                        int p = sample(src, sw, sh, sx + (k % 3 - 1) * far, sy + (k / 3 - 1) * far);
                        a += p >>> 24;
                        rr += p >> 16 & 255;
                        gg += p >> 8 & 255;
                        bb += p & 255;
                     }

                     float q = act == Brush.Act.BLUR ? m * much : -m * much;
                     int na = Blend.clamp((c >>> 24) + (a / 9.0F - (c >>> 24)) * Math.max(0.0F, q));
                     out = na << 24 | Math.min(na, Blend.clamp((c >> 16 & 255) + (rr / 9.0F - (c >> 16 & 255)) * q)) << 16
                        | Math.min(na, Blend.clamp((c >> 8 & 255) + (gg / 9.0F - (c >> 8 & 255)) * q)) << 8 | Math.min(na, Blend.clamp((c & 255) + (bb / 9.0F - (c & 255)) * q));
                     break;
                  }

                  case LIGHTER:
                  case DARKER: {
                     int a = c >>> 24;
                     int to = act == Brush.Act.LIGHTER ? a << 24 | a << 16 | a << 8 | a : a << 24;
                     out = Blend.lerp(c, to, Math.round(m * much * 50.0F));
                     break;
                  }

                  case VIVID:
                  case PALE: {
                     int a = c >>> 24;
                     float l = Blend.light(c >> 16 & 255, c >> 8 & 255, c & 255);
                     float k = act == Brush.Act.VIVID ? 1.0F + m * much * 0.35F : 1.0F - m * much * 0.3F;
                     out = a << 24 | Math.min(a, Blend.clamp(l + ((c >> 16 & 255) - l) * k)) << 16 | Math.min(a, Blend.clamp(l + ((c >> 8 & 255) - l) * k)) << 8 | Math.min(a, Blend.clamp(l + ((c & 255) - l) * k));
                     break;
                  }

                  case MOSAIC: {
                     int mx = Math.max(ax, Math.min(bx - 1, qx / cell * cell + cell / 2));
                     int my = Math.max(ay, Math.min(by - 1, py / cell * cell + cell / 2));
                     out = Blend.lerp(c, this.tiles.was(mx, my), Math.round(m * much * 255.0F));
                     break;
                  }

                  case CLONE: {
                     int cx = qx + this.fromX;
                     int cy = py + this.fromY;
                     out = cx < 0 || cy < 0 || cx >= w || cy >= h ? c : Blend.lerp(c, this.fromAll != null ? this.fromAll[cy * w + cx] : this.tiles.was(cx, cy), Math.round(m * much * 255.0F));
                     break;
                  }

                  case PUSH:
                     out = sample(src, sw, sh, sx - gx * m * much, sy - gy * m * much);
                     break;
                  case GROW:
                  case SHRINK: {
                     float k = act == Brush.Act.GROW ? -m * much * 0.14F : m * much * 0.14F;
                     out = sample(src, sw, sh, sx + dx * k, sy + dy * k);
                     break;
                  }

                  default: {
                     double a = m * much * 0.2;
                     float nx = (float)(dx * Math.cos(a) - dy * Math.sin(a));
                     float ny = (float)(dx * Math.sin(a) + dy * Math.cos(a));
                     out = sample(src, sw, sh, sx + nx - dx, sy + ny - dy);
                     break;
                  }
               }
            }

            px[i] = out;
         }
      }

      this.tiles.layer.rev++;
      this.direct.add(x0, y0, x1, y1);
   }
}
