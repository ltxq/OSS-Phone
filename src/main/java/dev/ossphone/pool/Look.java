package dev.ossphone.pool;

import dev.ossphone.os.Aside;
import dev.ossphone.os.Wood;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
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

   /** Balls without a number, behind the sixteen of pool: snooker's red and colours (yellow to black), then those without pockets. */
   static final int RED = 16;
   static final int SECOND = 23;
   static final int SPOTTED = 24;
   private static final int[] PLAIN = {0xC4202B, 0xF4C52A, 0x15803F, 0x7E4A24, 0x1F5FD0, 0xF08DA6, 0x1B1C20, 0xF7C823, 0xD02A2E};
   private static final double[] UPRIGHT = {1, 0, 0, 0};

   public static Color color(int face) {
      return new Color(face >= RED ? PLAIN[face - RED] : COLORS[face > 8 ? face - 8 : face]);
   }

   private record Still(int n, int size, double lx, double ly, String lie) {
   }

   private final Function<Float, Font> bold;
   private final Map<Integer, int[]> digits = new HashMap<>();
   private final Map<Still, BufferedImage> stills = new HashMap<>();
   private final BufferedImage[] rolling = new BufferedImage[16];
   private final long[] drawn = new long[16];
   private final Map<Mode, BufferedImage> tables = new java.util.EnumMap<>(Mode.class);
   private volatile boolean painting;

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

   /** @param r radius in real pixels; lx, ly: where the lamp is, seen from the ball; turn: see below */
   private BufferedImage sphere(int n, double[] q, double r, double lx, double ly, int turn, BufferedImage into) {
      double w = q[0];
      double a = q[1];
      double b = q[2];
      double e = q[3];
      double[] m = {1 - 2 * (b * b + e * e), 2 * (a * b + w * e), 2 * (a * e - w * b), 2 * (a * b - w * e), 1 - 2 * (a * a + e * e), 2 * (b * e + w * a), 2 * (a * e + w * b), 2 * (b * e - w * a), 1 - 2 * (a * a + b * b)};
      return this.sphere(n, m, r, new double[]{lx, ly, 0.8, lx * 0.55, ly * 0.55, 0.943}, rgb(SHINE), turn, 0.0, 0.0, into);
   }

   /**
    * @param turn a quarter to the left (1) or to the right (-1), as it must lie in the picture to be upright on a screen
    *    turned the other way
    * @param right how far beside the middle of the picture it is, less than half a dot; down: and below it
    */
   private BufferedImage sphere(int n, double[] m, double r, double[] lamp, int[] back, int turn, double right, double down, BufferedImage into) {
      double lx = lamp[0];
      double ly = lamp[1];
      double lz = lamp[2];
      int d = across(r);
      BufferedImage img = into != null && into.getWidth() == d ? into : new BufferedImage(d, d, BufferedImage.TYPE_INT_ARGB);
      int[] px = ((java.awt.image.DataBufferInt)img.getRaster().getDataBuffer()).getData();
      if (img == into) {
         java.util.Arrays.fill(px, 0);
      }

      int z = r > 60 ? 320 : 48;
      boolean plain = n >= RED;
      boolean dots = n == 0 || n >= SECOND;
      int[] tex = dots || plain ? null : this.digit(n, z);
      int[] base = rgb(color(n).getRGB());
      double midX = d / 2.0 + (turn == 0 ? right : turn > 0 ? -down : down);
      double midY = d / 2.0 + (turn == 0 ? down : turn > 0 ? right : -right);
      java.util.function.IntConsumer row = j -> {
         for (int i = 0; i < d; i++) {
            double nx = (i + 0.5 - midX) / r;
            double ny = (j + 0.5 - midY) / r;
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
            if (n > 8 && !plain) {
               double k = Math.max(0.0, Math.min(1.0, (Math.abs(oy) - 0.56) * r + 0.5));
               cr += (WHITE[0] - cr) * k;
               cg += (WHITE[1] - cg) * k;
               cb += (WHITE[2] - cb) * k;
            }

            if (dots) {
               double in = Math.max(oz > 0 ? 0.16 - Math.sqrt(ox * ox + oy * oy) : -1.0, 0.13 - Math.sqrt(ox * ox + oz * oz));
               double k = Math.max(0.0, Math.min(1.0, in * r + 0.5));
               if (k > 0.0) {
                  cr += ((n == 0 ? 214 : cr * 0.45) - cr) * k;
                  cg += ((n == 0 ? 60 : cg * 0.4) - cg) * k;
                  cb += ((n == 0 ? 52 : cb * 0.4) - cb) * k;
               }
            } else if (!plain) {
               double s = Math.sqrt(ox * ox + oy * oy);
               if (s < 0.5) {
                  double v = ink(tex, z, (0.5 + (oz > 0 ? ox : -ox) * 0.96) * z - 0.5, (0.5 + oy * 0.96) * z - 0.5);
                  double k = Math.min(1.0, (0.5 - s) * r);
                  cr += (250 * v + 14 * (1 - v) - cr) * k;
                  cg += (249 * v + 14 * (1 - v) - cg) * k;
                  cb += (244 * v + 18 * (1 - v) - cb) * k;
               }
            }

            double light = Math.max(0.0, lx * nx + ly * ny + lz * nz);
            double hx = Math.max(0.0, lamp[3] * nx + lamp[4] * ny + lamp[5] * nz);
            double h2 = hx * hx;
            double h8 = h2 * h2 * h2 * h2;
            double h14 = h8 * h2 * h2 * h2;
            double h90 = h14 * h14 * h14 * h14 * h14 * h14 * h2 * h2 * h2;
            double sp = 255 * (h90 * 0.8 + h14 * 0.09);
            double k = 0.3 + 0.78 * light;
            double rim = (1 - nz) * (1 - nz) * 0.16;
            px[turn == 0 ? j * d + i : turn > 0 ? (d - 1 - i) * d + j : i * d + d - 1 - j] = (int)(255 * cover) << 24 | byteOf(cr * k + sp + back[0] * rim) << 16 | byteOf(cg * k + sp + back[1] * rim) << 8 | byteOf(cb * k + sp + back[2] * rim);
         }
      };
      if (d > 44) {
         Aside.rows(d, row);
      } else {
         for (int j = 0; j < d; j++) {
            row.accept(j);
         }
      }
      return img;
   }

   /** How white a number is there, 0 to 1, between its dots too. */
   private static double ink(int[] tex, int z, double x, double y) {
      int l = (int)Math.floor(x);
      int t = (int)Math.floor(y);
      if (l < 0 || t < 0 || l > z - 2 || t > z - 2) {
         return 1.0;
      }

      double a = x - l;
      double b = y - t;
      int o = t * z + l;
      return ((tex[o] * (1.0 - a) + tex[o + 1] * a) * (1.0 - b) + (tex[o + z] * (1.0 - a) + tex[o + z + 1] * a) * b) / 255.0;
   }

   /** How wide the picture of a ball is. */
   private static int across(double r) {
      return (int)Math.ceil(2 * r) + 2;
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
   public void ball(Graphics2D g, Ball b, int face) {
      double s = scale(g);
      double r = Table.R * K * s;
      double sink = b.out ? 1.0 - 0.35 * b.gone : 1.0;
      if (b.out) {
         stampFading(g, this.sphere(face, b.lie, r * sink, -0.46, 0.38, 0, null), b, (float)(1.0 - b.gone));
         return;
      }

      long key = (b.turned * 31L + face) * 1000003L + Math.round(r * 64);
      if (this.rolling[b.n] == null || this.drawn[b.n] != key) {
         // The lamp is at the top left of the screen turned sideways.
         this.rolling[b.n] = this.sphere(face, b.lie, r, -0.46, 0.38, 0, this.rolling[b.n]);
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
      if (this.stills.size() > 90) {
         this.stills.clear();
      }

      BufferedImage img = this.stills.computeIfAbsent(new Still(n, (int)Math.round(r * s * 16), 0, 0, Math.signum(g.getTransform().getShearX()) + ""), k -> this.sphere(n, UPRIGHT, r * s, -0.38, -0.46, turn(g.getTransform()), null));
      stamp(g, img, x, y);
   }

   /** How a picture must lie so that it is upright after the turn that t makes. */
   private static int turn(AffineTransform t) {
      return Math.abs(t.getShearX()) < 1.0E-9 ? 0 : t.getShearX() > 0.0 ? 1 : -1;
   }

   /** The pictures of the balls in the hall, by their size: each is painted over as soon as it has been put down. */
   private final Map<Integer, BufferedImage> used = new HashMap<>();

   /**
    * A ball in the hall: {@code m} takes a direction seen by the camera (right, down, towards it) to the ball's own.
    * {@code light}: where the light comes from and where it shines brightest; fine: below 1 it is worked out smaller.
    */
   void solid(Graphics2D g, int face, double[] m, double x, double y, double r, double[] light, Color back, double fine) {
      AffineTransform t = g.getTransform();
      double s = scale(g);
      double wide = r * s * fine;
      int d = across(wide);
      double[] p = {x, y};
      t.transform(p, 0, p, 0, 1);
      int[] shine = rgb(back.getRGB());
      if (this.used.size() > 60) {
         this.used.clear();
      }

      if (fine >= 1.0) {
         // Painted where it really is, between the dots, and then put down dot for dot: sharper than moved afterwards, and quicker.
         long left = Math.round(p[0] - d / 2.0);
         long top = Math.round(p[1] - d / 2.0);
         BufferedImage img = this.sphere(face, m, wide, light, shine, turn(t), p[0] - d / 2.0 - left, p[1] - d / 2.0 - top, this.used.get(d));
         this.used.put(d, img);
         g.setTransform(AffineTransform.getTranslateInstance(left, top));
         g.drawImage(img, 0, 0, null);
         g.setTransform(t);
         return;
      }

      BufferedImage img = this.sphere(face, m, wide, light, shine, turn(t), 0.0, 0.0, this.used.get(d));
      this.used.put(d, img);
      double k = 1.0 / fine;
      Object how = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      AffineTransform to = AffineTransform.getTranslateInstance(p[0] - img.getWidth() * k / 2.0, p[1] - img.getHeight() * k / 2.0);
      to.scale(k, k);
      g.setTransform(to);
      g.drawImage(img, 0, 0, null);
      g.setTransform(t);
      if (how != null) {
         g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, how);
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
   public void room(Graphics2D g, Mode mode) {
      AffineTransform t = g.getTransform();
      double s = scale(g);
      int w = (int)Math.round(512 * s);
      int h = (int)Math.round(1092 * s);
      BufferedImage img = this.table(mode);
      if (img == null || img.getWidth() != w || img.getHeight() != h) {
         img = empty(s, w, h, mode);
         this.keep(mode, img);
      }

      g.setTransform(AffineTransform.getTranslateInstance(Math.round(t.getTranslateX()), Math.round(t.getTranslateY())));
      g.drawImage(img, 0, 0, null);
      g.setTransform(t);
   }

   private BufferedImage table(Mode mode) {
      synchronized (this.tables) {
         return this.tables.get(mode);
      }
   }

   /** Two at most: they are big. */
   private void keep(Mode mode, BufferedImage img) {
      synchronized (this.tables) {
         if (this.tables.size() > 1 && !this.tables.containsKey(mode)) {
            this.tables.clear();
         }

         this.tables.put(mode, img);
      }
   }

   /** The table of this game is painted. */
   public boolean ready(Mode mode) {
      return this.table(mode) != null;
   }

   private static BufferedImage empty(double s, int w, int h, Mode mode) {
      BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
      Graphics2D q = img.createGraphics();
      q.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      q.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
      q.scale(s, s);
      paint(q, mode);
      q.dispose();
      return img;
   }

   /** Paints the table ahead of time, away from the screen, while the first page is shown. */
   public void prepare(double s, Mode mode) {
      int w = (int)Math.round(512 * s);
      int h = (int)Math.round(1092 * s);
      BufferedImage img = this.table(mode);
      if (this.painting || img != null && img.getWidth() == w && img.getHeight() == h) {
         return;
      }

      this.painting = true;
      Thread t = new Thread(() -> {
         try {
            this.keep(mode, empty(s, w, h, mode));
         } finally {
            this.painting = false;
         }
      }, "OSS Phone pool table");
      t.setDaemon(true);
      t.start();
   }

   private static void paint(Graphics2D g, Mode mode) {
      double s = scale(g);
      // Dark boards under the lamp.
      BufferedImage floor = Wood.make((int)(512 * s) + 1, (int)(1092 * s) + 1, s * 0.8, 5, new Color(0x1E1512), new Color(0x3A2A20), true);
      g.drawImage(floor, 0, 0, 513, 1093, null);
      for (int x = 0; x < 512; x += 46) {
         g.setColor(new Color(0, 0, 0, 120));
         g.fill(new Rectangle2D.Double(x, 0, 1.4, 1092));
         g.setColor(new Color(255, 220, 170, 10));
         g.fill(new Rectangle2D.Double(x + 1.4, 0, 1, 1092));
         for (int y = x * 37 % 300; y < 1092; y += 300) {
            g.setColor(new Color(0, 0, 0, 110));
            g.fill(new Rectangle2D.Double(x, y, 46, 1.3));
         }
      }

      g.setPaint(new RadialGradientPaint(268.0F, 540.0F, 660.0F, new float[]{0.0F, 0.55F, 1.0F}, new Color[]{new Color(10, 7, 8, 40), new Color(10, 7, 8, 150), new Color(6, 5, 8, 245)}));
      g.fillRect(0, 0, 513, 1093);
      onTable(g);
      double e = 34;
      double w = Table.W;
      double h = Table.H;
      for (int i = 30; i > 0; i -= 2) {
         g.setColor(new Color(0, 0, 0, 15));
         g.fill(round(-e - i + 12, -e - i - 2, w + 2 * e + 2 * i, h + 2 * e + 2 * i, 24 + i));
      }

      RoundRectangle2D frame = round(-e, -e, w + 2 * e, h + 2 * e, 24);
      Rectangle2D inside = new Rectangle2D.Double(-17, -17, w + 34, h + 34);
      rails(g, s, frame, inside);
      cloth(g, s, inside, mode);
      Area felt = new Area();
      for (double[] p : mode.pockets ? Table.CUSHIONS : Table.CLOSED) {
         cushion(g, p, mode);
         felt.add(new Area(path(p)));
      }

      for (double[] p : mode.pockets ? Table.POCKETS : new double[0][]) {
         pocket(g, p, frame, inside, felt, mode);
      }

      // Inlays of mother-of-pearl.
      for (double q : new double[]{0.25, 0.5, 0.75}) {
         inlay(g, w * q, -25.5);
         inlay(g, w * q, h + 25.5);
      }

      for (int q : new int[]{1, 2, 3, 5, 6, 7}) {
         inlay(g, -25.5, h * q / 8);
         inlay(g, w + 25.5, h * q / 8);
      }
   }

   private static void rails(Graphics2D g, double s, RoundRectangle2D frame, Rectangle2D inside) {
      double e = 34;
      double w = Table.W;
      double h = Table.H;
      Shape clip = g.getClip();
      Color dark = new Color(0x3A170E);
      Color light = new Color(0x86432A);
      BufferedImage along = Wood.make((int)(60 * s), (int)((h + 2 * e) * s), s, 11, dark, light, true);
      BufferedImage across = Wood.make((int)((w + 2 * e) * s), (int)(60 * s), s, 23, dark, light, false);
      g.clip(frame);
      g.drawImage(along, (int)-e, (int)-e, 60, (int)(h + 2 * e), null);
      g.drawImage(along, (int)(w + e) - 60, (int)-e, 60, (int)(h + 2 * e), null);
      Shape all = g.getClip();
      // The short sides, mitred at the corners.
      for (int side = 0; side < 2; side++) {
         double y = side == 0 ? -e : h + e;
         double in = side == 0 ? 60 : -60;
         g.setClip(all);
         g.clip(path(new double[]{-e, y, w + e, y, w + e - 60, y + in, -e + 60, y + in}));
         g.drawImage(across, (int)-e, (int)(side == 0 ? -e : h + e - 60), (int)(w + 2 * e), 60, null);
      }

      g.setClip(all);
      // Rounded off towards the outside, polished on top.
      for (int i = 0; i < 7; i++) {
         g.setColor(new Color(0, 0, 0, 120 - i * 17));
         g.setStroke(new BasicStroke(1.2F));
         g.draw(round(-e + i * 0.9, -e + i * 0.9, w + 2 * e - i * 1.8, h + 2 * e - i * 1.8, 24 - i * 0.9));
      }

      g.setColor(new Color(255, 214, 170, 90));
      g.setStroke(new BasicStroke(1.6F));
      g.draw(round(-e + 7.5, -e + 7.5, w + 2 * e - 15, h + 2 * e - 15, 17));
      g.setPaint(new RadialGradientPaint((float)(w * 0.5), (float)(h * 0.5), (float)(h * 0.62), new float[]{0.0F, 0.45F, 1.0F}, new Color[]{new Color(255, 205, 150, 60), new Color(255, 205, 150, 34), new Color(0, 0, 0, 90)}));
      g.fill(frame);
      // The strip that holds the cloth.
      g.setColor(new Color(0x160A07));
      g.fill(new Rectangle2D.Double(inside.getX() - 1.6, inside.getY() - 1.6, inside.getWidth() + 3.2, inside.getHeight() + 3.2));
      g.setClip(clip);
   }

   private static Color shade(Color c, double k, int alpha) {
      return new Color(byteOf(c.getRed() * k), byteOf(c.getGreen() * k), byteOf(c.getBlue() * k), alpha);
   }

   private static void cloth(Graphics2D g, double s, Rectangle2D inside, Mode mode) {
      double w = Table.W;
      double h = Table.H;
      g.setPaint(new RadialGradientPaint((float)(w / 2), (float)(h / 2), (float)(h * 0.58), new float[]{0.0F, 0.45F, 1.0F}, new Color[]{mode.light, mode.cloth, mode.dark}));
      g.fill(inside);
      // Fibres, too fine to be seen one by one.
      int pw = (int)(inside.getWidth() * s);
      int ph = (int)(inside.getHeight() * s);
      BufferedImage nap = new BufferedImage(pw, ph, BufferedImage.TYPE_INT_ARGB);
      java.util.Random r = new java.util.Random(7);
      int[] px = new int[pw * ph];
      for (int i = 0; i < px.length; i++) {
         int a = r.nextInt(34);
         px[i] = (a & 1) == 0 ? a >> 1 << 24 | 0xFFFFFF : a >> 1 << 24;
      }

      nap.setRGB(0, 0, pw, ph, px, 0, pw);

      g.drawImage(nap, new AffineTransform(inside.getWidth() / pw, 0, 0, inside.getHeight() / ph, inside.getX(), inside.getY()), null);
      g.setColor(new Color(255, 255, 255, 46));
      g.setStroke(new BasicStroke(1.5F));
      if (mode.pockets) {
         g.draw(new Line2D.Double(0, Table.LINE, w, Table.LINE));
      }

      if (mode == Mode.SNOOKER) {
         g.draw(new java.awt.geom.Arc2D.Double(w / 2 - 62, Table.LINE - 62, 124, 124, 180, 180, java.awt.geom.Arc2D.OPEN));
         g.setColor(new Color(255, 255, 255, 110));
         for (int n = 7; n <= 12; n++) {
            g.fill(disc(Rules.spot(n)[0], Rules.spot(n)[1], 2.4));
         }

         return;
      }

      g.setColor(new Color(255, 255, 255, 90));
      g.fill(disc(w / 2, mode.pockets ? Table.LINE : h * 0.76, 2.6));
      g.fill(disc(w / 2, h * 0.25, 2.6));
      if (!mode.pockets) {
         g.fill(disc(w / 2, h * 0.5, 2.6));
      }
   }

   /** One cushion: it rises from the frame to its nose, and throws a shadow on the cloth. */
   private static void cushion(Graphics2D g, double[] p, Mode mode) {
      Path2D shape = path(p);
      // p: the back, the nose, the nose, the back.
      double nx = Math.abs(p[2] - p[4]) < 0.01 ? Math.signum(p[2] - p[0]) : 0.0;
      double ny = nx == 0.0 ? Math.signum(p[3] - p[1]) : 0.0;
      Shape clip = g.getClip();
      for (int i = 6; i > 0; i--) {
         AffineTransform t = g.getTransform();
         g.translate(nx * i * 1.1 + 0.8, ny * i * 1.1 - 0.4);
         g.setColor(new Color(0, 8, 24, 26));
         g.fill(shape);
         g.setTransform(t);
      }

      float bx = (float)p[0];
      float by = (float)p[1];
      g.setPaint(new LinearGradientPaint(bx, by, bx + (float)(nx * 17.0), by + (float)(ny * 17.0), new float[]{0.0F, 0.18F, 0.7F, 0.86F, 1.0F}, new Color[]{shade(mode.dark, 0.84, 255), shade(mode.cloth, 0.8, 255), shade(mode.cloth, 1.12, 255), shade(mode.light, 1.12, 255), shade(mode.cloth, 0.77, 255)}));
      g.fill(shape);
      g.clip(shape);
      // The ends turn away from the lamp.
      g.setStroke(new BasicStroke(5.0F));
      g.setColor(shade(mode.dark, 0.35, 90));
      g.draw(new Line2D.Double(p[0], p[1], p[2], p[3]));
      g.draw(new Line2D.Double(p[4], p[5], p[6], p[7]));
      g.setClip(clip);
   }

   /** A hole cut through the cloth right where the cushions end, set in brass on the wooden side. */
   private static void pocket(Graphics2D g, double[] p, RoundRectangle2D frame, Rectangle2D inside, Area cushions, Mode mode) {
      double x = p[0];
      double y = p[1];
      double r = p[2];
      boolean corner = r > 20;
      double rim = corner ? 6.5 : 4.6;
      double dx = Table.W / 2 - x;
      double dy = corner ? Table.H / 2 - y : 0.0;
      dy = Math.signum(dy);
      dx = Math.signum(dx);
      double n = Math.hypot(dx, dy);
      dx /= n;
      dy /= n;
      Shape clip = g.getClip();
      // Cloth goes over the edge and down: darker the nearer to the hole.
      Area lip = new Area(disc(x, y, r + 5));
      lip.intersect(new Area(inside));
      lip.subtract(cushions);
      g.clip(lip);
      for (int i = 5; i > 0; i--) {
         g.setColor(shade(mode.dark, 0.35, 42));
         g.fill(disc(x, y, r + i));
      }

      g.setClip(clip);
      Area brass = new Area(disc(x, y, r + rim));
      brass.subtract(new Area(inside));
      brass.intersect(new Area(frame));
      g.setPaint(new LinearGradientPaint((float)(x - r - rim), (float)(y - r - rim), (float)(x + r + rim), (float)(y + r + rim), new float[]{0.0F, 0.3F, 0.5F, 0.72F, 1.0F}, new Color[]{new Color(0x8A6430), new Color(0xF3D491), new Color(0xB58743), new Color(0xF0CF8A), new Color(0x7A5526)}));
      g.fill(brass);
      g.setColor(new Color(40, 20, 8, 200));
      g.setStroke(new BasicStroke(1.0F));
      g.draw(brass);
      Ellipse2D hole = disc(x, y, r);
      g.setColor(new Color(0x2B1A12));
      g.fill(hole);
      g.clip(hole);
      // From above the far wall of the hole can be seen, and nothing below it.
      for (int i = 0; i < 6; i++) {
         g.setColor(new Color(0, 0, 0, 95));
         g.fill(disc(x + dx * (3.5 + i * 0.5), y + dy * (3.5 + i * 0.5), r - i * 0.6));
      }

      g.setClip(clip);
      g.setColor(new Color(0, 0, 0, 170));
      g.setStroke(new BasicStroke(1.3F));
      g.draw(hole);
   }

   private static void inlay(Graphics2D g, double x, double y) {
      Path2D d = path(new double[]{x, y - 4.2, x + 2.7, y, x, y + 4.2, x - 2.7, y});
      g.setColor(new Color(0, 0, 0, 120));
      g.setStroke(new BasicStroke(1.6F));
      g.draw(d);
      g.setPaint(new LinearGradientPaint((float)x - 3, (float)y - 4, (float)x + 3, (float)y + 4, new float[]{0.0F, 0.5F, 1.0F}, new Color[]{new Color(0xFFFFFF), new Color(0xDCE8F2), new Color(0xF6E6D8)}));
      g.fill(d);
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
