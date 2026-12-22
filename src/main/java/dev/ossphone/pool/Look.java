package dev.ossphone.pool;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

/** How the game looks: balls as real spheres whose stripe and number roll with them, and the table in a dark room. */
public final class Look {
   /** Phone pixels for one of the table, and where its corner is on the upright screen. */
   public static final double K = 0.96;
   public static final double TOP = 87.0;
   /** Of the screen turned sideways: where the table's far end is. */
   public static final double SIDE = 170.0;
   private static final int[] COLORS = {0xF6F4EC, 0xF6BF1A, 0x1E62D8, 0xE23A30, 0x7340B5, 0xF27D1E, 0x12804A, 0x97263A, 0x17181C};
   private static final int SHINE = 0x4F8FD8;
   private static final int[] WHITE = {246, 244, 236};

   private record Still(int n, int size, double lx, double ly, String lie) {
   }

   private final Function<Float, Font> bold;
   private final Map<Integer, int[]> digits = new HashMap<>();
   private final Map<Still, BufferedImage> stills = new HashMap<>();
   private final BufferedImage[] rolling = new BufferedImage[16];
   private final long[] drawn = new long[16];
   private BufferedImage table;

   public Look(Function<Float, Font> bold) {
      this.bold = bold;
   }

   // ------------------------------------------------------------ balls

   private static int[] rgb(int c) {
      return new int[]{c >> 16 & 255, c >> 8 & 255, c & 255};
   }

   /** Black number on white, z x z, as 0 to 255. */
   private int[] digit(int n, int z) {
      return this.digits.computeIfAbsent(n * 1000 + z, k -> {
         BufferedImage img = new BufferedImage(z, z, BufferedImage.TYPE_INT_RGB);
         Graphics2D g = img.createGraphics();
         g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
         g.setColor(Color.WHITE);
         g.fillRect(0, 0, z, z);
         g.setColor(Color.BLACK);
         Font f = this.bold.apply((n > 9 ? 28.0F : 35.0F) * z / 48.0F);
         g.setFont(f);
         String s = Integer.toString(n);
         java.awt.geom.Rectangle2D b = f.createGlyphVector(g.getFontRenderContext(), s).getVisualBounds();
         g.drawString(s, (float)(z / 2.0 - b.getCenterX()), (float)(z / 2.0 - b.getCenterY()));
         g.dispose();
         int[] p = img.getRGB(0, 0, z, z, null, 0, z);
         for (int i = 0; i < p.length; i++) {
            p[i] &= 255;
         }

         return p;
      });
   }

   /** @param r radius in real pixels; lx, ly: where the lamp is, seen from the ball */
   private BufferedImage sphere(int n, double[] q, double r, double lx, double ly, BufferedImage into) {
      int d = (int)Math.ceil(2 * r) + 2;
      BufferedImage img = into != null && into.getWidth() == d ? into : new BufferedImage(d, d, BufferedImage.TYPE_INT_ARGB);
      int[] px = new int[d * d];
      int z = r > 60 ? 320 : 48;
      int[] tex = n == 0 ? null : this.digit(n, z);
      int[] base = rgb(COLORS[n > 8 ? n - 8 : n]);
      int[] back = rgb(SHINE);
      double w = q[0];
      double a = q[1];
      double b = q[2];
      double e = q[3];
      double[] m = {1 - 2 * (b * b + e * e), 2 * (a * b + w * e), 2 * (a * e - w * b), 2 * (a * b - w * e), 1 - 2 * (a * a + e * e), 2 * (b * e + w * a), 2 * (a * e + w * b), 2 * (b * e - w * a), 1 - 2 * (a * a + b * b)};
      double mid = d / 2.0;
      for (int j = 0; j < d; j++) {
         for (int i = 0; i < d; i++) {
            double nx = (i + 0.5 - mid) / r;
            double ny = (j + 0.5 - mid) / r;
            double l = Math.sqrt(nx * nx + ny * ny);
            double cover = Math.max(0.0, Math.min(1.0, (1.0 - l) * r + 0.5));
            if (cover == 0.0) {
               continue;
            }

            if (l > 0.999) {
               nx *= 0.999 / l;
               ny *= 0.999 / l;
            }

            double nz = Math.sqrt(1 - nx * nx - ny * ny);
            // The same point on the ball itself.
            double ox = m[0] * nx + m[1] * ny + m[2] * nz;
            double oy = m[3] * nx + m[4] * ny + m[5] * nz;
            double oz = m[6] * nx + m[7] * ny + m[8] * nz;
            double cr = base[0];
            double cg = base[1];
            double cb = base[2];
            if (n > 8) {
               double k = Math.max(0.0, Math.min(1.0, (Math.abs(oy) - 0.56) * r + 0.5));
               cr += (WHITE[0] - cr) * k;
               cg += (WHITE[1] - cg) * k;
               cb += (WHITE[2] - cb) * k;
            }

            if (n == 0) {
               if (ox * ox + oy * oy < 0.0256 && oz > 0 || ox * ox + oz * oz < 0.0169) {
                  cr = 214;
                  cg = 60;
                  cb = 52;
               }
            } else {
               double s = Math.sqrt(ox * ox + oy * oy);
               if (s < 0.5) {
                  int tx = (int)Math.floor((0.5 + (oz > 0 ? ox : -ox) * 0.96) * z);
                  int ty = (int)Math.floor((0.5 + oy * 0.96) * z);
                  double v = tx >= 0 && tx < z && ty >= 0 && ty < z ? tex[ty * z + tx] / 255.0 : 1.0;
                  double k = Math.min(1.0, (0.5 - s) * r);
                  cr += (250 * v + 14 * (1 - v) - cr) * k;
                  cg += (249 * v + 14 * (1 - v) - cg) * k;
                  cb += (244 * v + 18 * (1 - v) - cb) * k;
               }
            }

            double light = Math.max(0.0, lx * nx + ly * ny + 0.8 * nz);
            double hx = Math.max(0.0, lx * 0.55 * nx + ly * 0.55 * ny + 0.943 * nz);
            double h2 = hx * hx;
            double h8 = h2 * h2 * h2 * h2;
            double h14 = h8 * h2 * h2 * h2;
            double h90 = h14 * h14 * h14 * h14 * h14 * h14 * h2 * h2 * h2;
            double sp = 255 * (h90 * 0.8 + h14 * 0.09);
            double k = 0.3 + 0.78 * light;
            double rim = (1 - nz) * (1 - nz) * 0.16;
            px[j * d + i] = (int)(255 * cover) << 24 | byteOf(cr * k + sp + back[0] * rim) << 16 | byteOf(cg * k + sp + back[1] * rim) << 8 | byteOf(cb * k + sp + back[2] * rim);
         }
      }

      img.setRGB(0, 0, d, d, px, 0, d);
      return img;
   }

   private static int byteOf(double v) {
      return v <= 0 ? 0 : v >= 255 ? 255 : (int)v;
   }

   /** Draws an image with its middle at a point of g, neither turned nor scaled. */
   private static void stamp(Graphics2D g, BufferedImage img, double x, double y) {
      AffineTransform t = g.getTransform();
      double[] p = {x, y};
      t.transform(p, 0, p, 0, 1);
      g.setTransform(AffineTransform.getTranslateInstance(p[0] - img.getWidth() / 2.0, p[1] - img.getHeight() / 2.0));
      g.drawImage(img, 0, 0, null);
      g.setTransform(t);
   }

   private static double scale(Graphics2D g) {
      return Math.sqrt(Math.abs(g.getTransform().getDeterminant()));
   }

   /** A ball that lies on the table (g: the upright screen). */
   public void ball(Graphics2D g, Ball b) {
      double s = scale(g);
      double r = Table.R * K * s;
      double sink = b.out ? 1.0 - 0.35 * b.gone : 1.0;
      if (b.out) {
         stampFading(g, this.sphere(b.n, b.lie, r * sink, -0.46, 0.38, null), b, (float)(1.0 - b.gone));
         return;
      }

      long key = b.turned * 1000003L + Math.round(r * 64);
      if (this.rolling[b.n] == null || this.drawn[b.n] != key) {
         // The lamp is at the top left of the screen turned sideways.
         this.rolling[b.n] = this.sphere(b.n, b.lie, r, -0.46, 0.38, this.rolling[b.n]);
         this.drawn[b.n] = key;
      }

      stamp(g, this.rolling[b.n], TOP + b.x * K, y(b.y));
   }

   private static void stampFading(Graphics2D g, BufferedImage img, Ball b, float alpha) {
      java.awt.Composite c = g.getComposite();
      g.setComposite(java.awt.AlphaComposite.getInstance(java.awt.AlphaComposite.SRC_OVER, Math.max(0.0F, Math.min(1.0F, alpha))));
      stamp(g, img, TOP + b.x * K, y(b.y));
      g.setComposite(c);
   }

   /** Table to upright screen. */
   public static double y(double y) {
      return 1092.0 - SIDE - Table.H * K + y * K;
   }

   /** A ball beside a name, upright for somebody who sees the screen sideways (g: the screen turned sideways). */
   public void small(Graphics2D g, int n, double x, double y, double r) {
      double s = scale(g);
      BufferedImage img = this.stills.computeIfAbsent(new Still(n, (int)Math.round(r * s * 16), 0, 0, ""), k -> turned(this.sphere(n, new double[]{1, 0, 0, 0}, r * s, -0.38, -0.46, null), g.getTransform()));
      stamp(g, img, x, y);
   }

   /** The picture as it must lie in the image so that it is upright after the turn that t makes. */
   private static BufferedImage turned(BufferedImage img, AffineTransform t) {
      if (Math.abs(t.getShearX()) < 1.0E-9) {
         return img;
      }

      int d = img.getWidth();
      boolean left = t.getShearX() > 0;
      BufferedImage to = new BufferedImage(d, d, BufferedImage.TYPE_INT_ARGB);
      for (int j = 0; j < d; j++) {
         for (int i = 0; i < d; i++) {
            to.setRGB(left ? j : d - 1 - j, left ? d - 1 - i : i, img.getRGB(i, j));
         }
      }

      return to;
   }

   /** The first page: big balls on blue cloth (g: the screen turned sideways). */
   public void poster(Graphics2D g) {
      g.setPaint(new RadialGradientPaint(764.0F, 260.0F, 690.0F, new float[]{0.0F, 0.45F, 1.0F}, new Color[]{new Color(0x3A86DC), new Color(0x1C4F92), new Color(0x0B1526)}));
      g.fillRect(-2, -2, 1096, 516);
      Object[][] balls = {{11, 940, 120, 88, new double[]{0.93, -0.22, 0.2, -0.16}}, {3, 640, 118, 62, new double[]{0.95, 0.2, 0.22, 0.1}}, {8, 800, 296, 168, new double[]{0.97, 0.12, -0.2, 0.05}}, {0, 1010, 430, 96, new double[]{0.93, -0.22, 0.2, -0.16}}};
      for (Object[] b : balls) {
         int x = (Integer)b[1];
         int y = (Integer)b[2];
         int r = (Integer)b[3];
         g.setColor(new Color(3, 12, 28, 97));
         AffineTransform t = g.getTransform();
         g.translate(x + r * 0.2, y + r * 0.34);
         g.rotate(0.3);
         g.fill(new Ellipse2D.Double(-r * 1.03, -r * 0.95, r * 2.06, r * 1.9));
         g.setTransform(t);
         stamp(g, turned(this.sphere((Integer)b[0], Ball.unit((double[])b[4]), r * scale(g), -0.38, -0.46, null), t), x, y);
      }
   }

   // ------------------------------------------------------------ table

   private static Path2D path(double[] p) {
      Path2D.Double s = new Path2D.Double();
      s.moveTo(p[0], p[1]);
      for (int i = 2; i < p.length; i += 2) {
         s.lineTo(p[i], p[i + 1]);
      }

      s.closePath();
      return s;
   }

   private static Ellipse2D disc(double x, double y, double r) {
      return new Ellipse2D.Double(x - r, y - r, r * 2, r * 2);
   }

   private static RoundRectangle2D round(double x, double y, double w, double h, double r) {
      return new RoundRectangle2D.Double(x, y, w, h, r * 2, r * 2);
   }

   /** Moves g (the upright screen) to the table's own numbers. */
   public static void onTable(Graphics2D g) {
      g.translate(TOP, y(0.0));
      g.scale(K, K);
   }

   /** The room and the empty table (g: the upright screen). */
   public void room(Graphics2D g) {
      AffineTransform t = g.getTransform();
      double s = scale(g);
      int w = (int)Math.round(512 * s);
      int h = (int)Math.round(1092 * s);
      if (this.table == null || this.table.getWidth() != w || this.table.getHeight() != h) {
         this.table = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
         Graphics2D q = this.table.createGraphics();
         q.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
         q.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
         q.scale(s, s);
         paint(q);
         q.dispose();
      }

      g.setTransform(AffineTransform.getTranslateInstance(Math.round(t.getTranslateX()), Math.round(t.getTranslateY())));
      g.drawImage(this.table, 0, 0, null);
      g.setTransform(t);
   }

   private static void paint(Graphics2D g) {
      g.setPaint(new RadialGradientPaint(236.0F, 546.0F, 640.0F, new float[]{0.0F, 0.62F, 1.0F}, new Color[]{new Color(0x3A2F2A), new Color(0x191517), new Color(0x0C0B0D)}));
      g.fillRect(0, 0, 512, 1092);
      onTable(g);
      double e = 34;
      double w = Table.W;
      double h = Table.H;
      for (int i = 22; i > 0; i -= 2) {
         g.setColor(new Color(0, 0, 0, 16));
         g.fill(round(-e - i + 10, -e - i, w + 2 * e + 2 * i, h + 2 * e + 2 * i, 26 + i));
      }

      g.setPaint(new LinearGradientPaint((float)-e, (float)-e, (float)(w + e), (float)(h + e), new float[]{0.0F, 0.5F, 1.0F}, new Color[]{new Color(0x2A1A14), new Color(0x4B2D20), new Color(0x2A1A14)}));
      g.fill(round(-e, -e, w + 2 * e, h + 2 * e, 26));
      g.setColor(new Color(233, 196, 130, 140));
      g.setStroke(new BasicStroke(1.4F));
      g.draw(round(-e + 5, -e + 5, w + 2 * e - 10, h + 2 * e - 10, 21));
      g.setPaint(new RadialGradientPaint((float)(w / 2), (float)(h / 2), (float)(h * 0.6), new float[]{0.06F, 0.5F, 1.0F}, new Color[]{new Color(0x2F74C4), new Color(0x1F57A0), new Color(0x143C74)}));
      g.fill(round(-17, -17, w + 34, h + 34, 8));
      for (double[] p : Table.POCKETS) {
         g.setColor(new Color(0xC79F5E));
         g.fill(disc(p[0], p[1], p[2] + 3.5));
         g.setPaint(new RadialGradientPaint((float)p[0], (float)p[1], (float)p[2] + 1.0F, new float[]{0.0F, 0.8F, 1.0F}, new Color[]{Color.BLACK, new Color(0x060709), new Color(0x16181B)}));
         g.fill(disc(p[0], p[1], p[2] + 0.5));
      }

      for (double[] p : Table.CUSHIONS) {
         Path2D s = path(p);
         for (int i = 4; i > 0; i--) {
            g.setColor(new Color(0, 0, 0, 22));
            g.setStroke(new BasicStroke(i * 2.4F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(s);
         }

         g.setColor(new Color(0x1D5298));
         g.fill(s);
         g.setColor(new Color(170, 210, 255, 115));
         g.setStroke(new BasicStroke(1.5F));
         g.draw(new Line2D.Double(p[2], p[3], p[4], p[5]));
      }

      g.setColor(new Color(240, 210, 150, 230));
      for (double q : new double[]{0.25, 0.5, 0.75}) {
         g.fill(disc(w * q, -26, 2));
         g.fill(disc(w * q, h + 26, 2));
      }

      for (int q : new int[]{1, 2, 3, 5, 6, 7}) {
         g.fill(disc(-26, h * q / 8, 2));
         g.fill(disc(w + 26, h * q / 8, 2));
      }
   }

   /** The cue behind the white ball, its tip {@code gap} away (g: on the table). */
   public static void cue(Graphics2D g, double x, double y, double angle, double gap) {
      AffineTransform t = g.getTransform();
      Path2D.Double s = new Path2D.Double();
      s.moveTo(gap + 8, -2.3);
      s.lineTo(gap + 400, -5.4);
      s.lineTo(gap + 400, 5.4);
      s.lineTo(gap + 8, 2.3);
      s.closePath();
      g.translate(x + 5, y - 2);
      g.rotate(angle + Math.PI);
      g.setColor(new Color(0, 0, 0, 60));
      g.fill(s);
      g.setTransform(t);
      g.translate(x, y);
      g.rotate(angle + Math.PI);
      Color ivory = new Color(0xF4EFE2);
      g.setPaint(new LinearGradientPaint((float)gap, 0.0F, (float)gap + 400.0F, 0.0F, new float[]{0.0F, 0.62F, 0.625F, 0.64F, 0.645F, 1.0F}, new Color[]{new Color(0xF0D9AE), new Color(0xD2A868), ivory, ivory, new Color(0x2A1812), new Color(0x4A2A1D)}));
      g.fill(s);
      g.setColor(new Color(0xF7F3E8));
      g.fill(new java.awt.geom.Rectangle2D.Double(gap + 3, -2.3, 6, 4.6));
      g.setColor(new Color(0x3F8FD6));
      g.fill(new java.awt.geom.Rectangle2D.Double(gap, -2.2, 3.4, 4.4));
      g.setTransform(t);
   }

   /** How hard the shot is: a small cue in a groove, pulled back (g: the screen turned sideways). */
   public static void power(Graphics2D g, double x, double power) {
      java.awt.Shape clip = g.getClip();
      RoundRectangle2D groove = round(x, 96, 30, 360, 15);
      g.setColor(new Color(0, 0, 0, 115));
      g.fill(groove);
      g.setColor(new Color(233, 196, 130, 90));
      g.setStroke(new BasicStroke(1.2F));
      g.draw(groove);
      g.clip(groove);
      if (power > 0.0) {
         g.setPaint(new GradientPaint(0.0F, 96.0F, new Color(242, 207, 141, 38), 0.0F, 456.0F, new Color(0xE8684A)));
         g.fill(new java.awt.geom.Rectangle2D.Double(x, 96, 30, 14 + 250 * power));
      }

      double y = 108 + 250 * power;
      Path2D.Double s = new Path2D.Double();
      s.moveTo(x + 12, y + 8);
      s.lineTo(x + 18, y + 8);
      s.lineTo(x + 22, y + 420);
      s.lineTo(x + 8, y + 420);
      s.closePath();
      g.setPaint(new LinearGradientPaint((float)x + 8, 0.0F, (float)x + 22, 0.0F, new float[]{0.0F, 0.5F, 1.0F}, new Color[]{new Color(0xB98D55), new Color(0xF0D6A6), new Color(0xA87C46)}));
      g.fill(s);
      g.setColor(new Color(0xF7F2E6));
      g.fill(new java.awt.geom.Rectangle2D.Double(x + 11.6, y + 3, 6.8, 7));
      g.setColor(new Color(0x4B9BE0));
      g.fill(new java.awt.geom.Rectangle2D.Double(x + 11.6, y, 6.8, 4));
      g.setClip(clip);
   }
}
