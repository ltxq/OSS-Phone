package dev.ossphone.cases;

import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The stickers: all drawn here, nobody else's pictures. And what is stuck on, as one picture of the back. */
public final class Art {
   private static final Map<String, String[]> PIX = new LinkedHashMap<>();
   private static final String[] VEC = {"star", "smile", "flower", "bolt", "rainbow", "moon", "crown", "clover"};
   public static final Map<String, String> NAMES = new LinkedHashMap<>();
   /** The bare picture, and the same with room for its edge and shadow. */
   static final int BARE = 160;
   static final int SPRITE = 224;

   static {
      // The first line: a letter for each color; k is the outline.
      PIX.put("heart", new String[]{"k5c0f1c ref3340 db81f33 wffd7dc", "..kkk.kkk..", ".krrrkrrrk.", "krwrrrrrrrk", "krwrrrrrrdk", "krrrrrrrrdk", ".krrrrrrdk.", "..krrrrdk..", "...krrdk...", "....kdk....", ".....k....."});
      PIX.put("gem", new String[]{"k0d4f5c c4fe0dd we6fffd b1fa7b8", "..kkkkkkk..", ".kwccwccbk.", "kwcccwcccbk", "kkkkkkkkkkk", "kcwccccccbk", ".kcwccccbk.", "..kcwccbk..", "...kcwbk...", "....kbk....", ".....k....."});
      PIX.put("sword", new String[]{"k26303f wf4fbff c8fc6e8 ge0a52b b7a4a24", "..........kkk", ".........kwck", "........kwck.", ".......kwck..", "......kwck...", ".....kwck....", ".kk.kwck.....", ".kgkwck......", "..kgkk.......", "..kkgk.......", ".kbkkgk......", "kbk..kk......", "kk..........."});
      PIX.put("pick", new String[]{"k26303f c8fc6e8 wf4fbff b8c5a2e", "...kkkkk.....", "..kwwccck....", "...kkkkcck...", "......kbkck..", ".....kbk.kck.", "....kbk..kck.", "...kbk...kck.", "..kbk....kck.", ".kbk......k..", "kbk..........", "kk..........."});
      PIX.put("shroom", new String[]{"k4a1712 re23a2e wfff6ea sf3dcbc e33201a", "...kkkkk...", "..krrwrrk..", ".krwwrrrrk.", "krrwwrrwwrk", "krrrrrrwwrk", "kwwrrrrrrrk", ".kkkkkkkkk.", "..ksesesk..", "..ksssssk..", "...kkkkk..."});
      PIX.put("ghost", new String[]{"k3a3f63 wffffff sd5daf2 pff9db5", "...kkkkk...", "..kwwwwwk..", ".kwwwwwwwk.", ".kwkwwkwwk.", ".kwkwwkwsk.", ".kpwwwwpsk.", ".kwwkkwwsk.", ".kwwwwwwsk.", ".kwswwswsk.", ".kskskskkk.", "..k.k.k...."});
      PIX.put("cat", new String[]{"k4b2c14 of29a3a wfff4e2 pf2788f e2b2b2b", ".kk.....kk.", "kook...kook", "kpookkkoopk", "koooooooook", "koeoooooeok", "koeoowooeok", "kowwwpwwwok", ".kowwwwwok.", "..kkkkkkk.."});
      PIX.put("cake", new String[]{"k5b2f1b wffffff ree4256 bc9793c cf0c48b", ".....k......", "....krk.....", "..kkkrkkkk..", ".kwwwwwwwwk.", "kwwrwwwrwwwk", "kwwwwrwwwwwk", "kbwbwwbwbbwk", "kbbbcbbbbcbk", "kcbbbbbcbbbk", ".kkkkkkkkkk."});
      String[] names = {"Heart", "Gem", "Sword", "Pickaxe", "Mushroom", "Ghost", "Cat", "Cake"};
      int i = 0;
      for (String id : PIX.keySet()) {
         NAMES.put("p:" + id, names[i++]);
      }

      for (String id : VEC) {
         NAMES.put("v:" + id, Character.toUpperCase(id.charAt(0)) + id.substring(1));
      }
   }

   private Art() {
   }

   /** One of the pictures that come with the phone. */
   static boolean comes(String art) {
      return NAMES.containsKey(art);
   }

   public static Graphics2D graphics(BufferedImage c) {
      Graphics2D g = c.createGraphics();
      Ui.quality(g);
      g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
      return g;
   }

   static BufferedImage canvas(int w, int h) {
      return new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
   }

   private static void disc(Graphics2D g, double x, double y, double r, int c) {
      g.setColor(new Color(c));
      g.fill(new Ellipse2D.Double(x - r, y - r, r * 2, r * 2));
   }

   private static BasicStroke round(double w) {
      return new BasicStroke((float)w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
   }

   static Path2D star(double cx, double cy, double out, double in) {
      Path2D.Double p = new Path2D.Double();
      for (int k = 0; k < 10; k++) {
         double r = k % 2 == 1 ? in : out;
         double a = -Math.PI / 2 + k * Math.PI / 5;
         double x = cx + Math.cos(a) * r;
         double y = cy + Math.sin(a) * r;
         if (k == 0) {
            p.moveTo(x, y);
         } else {
            p.lineTo(x, y);
         }
      }

      p.closePath();
      return p;
   }

   private static Path2D path(double... at) {
      Path2D.Double p = new Path2D.Double();
      p.moveTo(at[0], at[1]);
      for (int i = 2; i < at.length; i += 2) {
         p.lineTo(at[i], at[i + 1]);
      }

      p.closePath();
      return p;
   }

   /** In a field from -54 to 54. */
   private static void vector(Graphics2D g, String id) {
      switch (id) {
         case "star" -> {
            Shape s = star(0, 0, 46, 21);
            g.setColor(new Color(0xFFC62E));
            g.setStroke(round(9));
            g.draw(s);
            g.fill(s);
            g.setColor(new Color(0xFFE38A));
            AffineTransform at = AffineTransform.getTranslateInstance(-12, -10);
            at.rotate(0.6);
            g.fill(at.createTransformedShape(new Ellipse2D.Double(-6, -10, 12, 20)));
         }
         case "smile" -> {
            disc(g, 0, 0, 47, 0xFFD23F);
            disc(g, -16, -10, 6.5, 0x40300A);
            disc(g, 16, -10, 6.5, 0x40300A);
            g.setColor(new Color(0x40300A));
            g.setStroke(round(7));
            g.draw(new Arc2D.Double(-24, -20, 48, 48, -20, -140, Arc2D.OPEN));
            disc(g, -31, 9, 7, 0xFF9F7A);
            disc(g, 31, 9, 7, 0xFF9F7A);
         }
         case "flower" -> {
            for (int k = 0; k < 6; k++) {
               disc(g, Math.cos(k * Math.PI / 3) * 28, Math.sin(k * Math.PI / 3) * 28, 19, k % 2 == 1 ? 0xFF9ECB : 0xFF86BD);
            }

            disc(g, 0, 0, 17, 0xFFE04D);
         }
         case "bolt" -> {
            Shape s = path(10, -50, -30, 8, -4, 8, -12, 50, 30, -12, 4, -12, 22, -50);
            g.setColor(new Color(0x7A5CFF));
            g.setStroke(round(7));
            g.draw(s);
            g.setColor(new Color(0xA996FF));
            g.fill(s);
         }
         case "rainbow" -> {
            int[] c = {0xFF5B5B, 0xFFA23E, 0xFFE04D, 0x53D17A, 0x4AA8FF};
            for (int i = 0; i < 5; i++) {
               double r = 46 - i * 8;
               g.setColor(new Color(c[i]));
               g.setStroke(new BasicStroke(8.5F, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
               g.draw(new Arc2D.Double(-r, 22 - r, r * 2, r * 2, 0, 180, Arc2D.OPEN));
            }

            for (int s = -1; s <= 1; s += 2) {
               disc(g, s * 42, 26, 11, 0xFFFFFF);
               disc(g, s * 30, 22, 13, 0xFFFFFF);
               disc(g, s * 20, 27, 10, 0xFFFFFF);
            }
         }
         case "moon" -> {
            Area a = new Area(new Ellipse2D.Double(-46, -46, 92, 92));
            a.subtract(new Area(new Ellipse2D.Double(-13, -37, 74, 74)));
            g.setColor(new Color(0x5468D4));
            g.fill(a);
            g.setColor(new Color(0xFFD23F));
            g.fill(star(24, -4, 13.8, 6.3));
         }
         case "crown" -> {
            Shape s = path(-44, 30, -48, -22, -22, 2, 0, -38, 22, 2, 48, -22, 44, 30);
            g.setColor(new Color(0xF0A81E));
            g.setStroke(round(6));
            g.draw(s);
            g.setColor(new Color(0xFFC93C));
            g.fill(s);
            disc(g, 0, 12, 7, 0xE5484D);
            disc(g, -24, 14, 5, 0x3AA0FF);
            disc(g, 24, 14, 5, 0x3AA0FF);
         }
         case "clover" -> {
            Path2D.Double stem = new Path2D.Double();
            stem.moveTo(0, 4);
            stem.quadTo(4, 30, 20, 46);
            g.setColor(new Color(0x2C8F4D));
            g.setStroke(round(7));
            g.draw(stem);
            AffineTransform before = g.getTransform();
            for (int k = 0; k < 4; k++) {
               disc(g, -10, -26, 14.5, 0x43BD68);
               disc(g, 10, -26, 14.5, 0x43BD68);
               g.fill(path(-23, -20, 0, 2, 23, -20));
               g.rotate(Math.PI / 2);
            }

            g.setTransform(before);
         }
         default -> {
         }
      }
   }

   /** The bare picture, {@link #BARE} pixels wide and high. */
   static BufferedImage bare(String art) {
      BufferedImage c = canvas(BARE, BARE);
      Graphics2D g = graphics(c);
      String name = art.substring(2);
      switch (art.charAt(0)) {
         case 'p' -> {
            String[] rows = PIX.get(name);
            int h = rows.length - 1;
            int w = 0;
            for (int y = 1; y <= h; y++) {
               w = Math.max(w, rows[y].length());
            }

            int s = BARE / Math.max(w, h);
            for (String color : rows[0].split(" ")) {
               g.setColor(new Color(Integer.parseInt(color.substring(1), 16)));
               for (int y = 0; y < h; y++) {
                  for (int x = 0; x < rows[y + 1].length(); x++) {
                     if (rows[y + 1].charAt(x) == color.charAt(0)) {
                        g.fillRect((BARE - w * s) / 2 + x * s, (BARE - h * s) / 2 + y * s, s, s);
                     }
                  }
               }
            }
         }
         case 'v' -> {
            g.translate(BARE / 2, BARE / 2);
            g.scale(BARE / 108.0, BARE / 108.0);
            vector(g, name);
         }
         case 't' -> {
            String text = name.substring(7);
            Font f = letters(96.0F);
            float w = Ui.width(g, f, text);
            float px = Math.min(96.0F, 96.0F * (BARE - 8) / Math.max(1.0F, w));
            f = letters(px);
            Ui.center(g, f, new Color(Integer.parseInt(name.substring(0, 6), 16)), text, BARE * 0.5F, BARE * 0.5F + px * 0.36F);
         }
         default -> {
            BufferedImage p = MyPictures.get(name);
            if (p != null) {
               double s = (double)BARE / Math.max(p.getWidth(), p.getHeight());
               AffineTransform at = AffineTransform.getTranslateInstance((BARE - p.getWidth() * s) / 2, (BARE - p.getHeight() * s) / 2);
               at.scale(s, s);
               g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
               g.drawImage(p, at, null);
            }
         }
      }

      g.dispose();
      return c;
   }

   static Font letters(float size) {
      return PhoneOS.FONTS.system().thaiBold(size);
   }

   private static final Map<String, BufferedImage> SPRITES = new LinkedHashMap<>(16, 0.75F, true) {
      @Override
      protected boolean removeEldestEntry(Map.Entry<String, BufferedImage> eldest) {
         return this.size() > 80;
      }
   };

   /** Cut out with a white edge and a soft shadow; made once and kept, so that moving a sticker only copies it. */
   static BufferedImage sprite(String art, boolean edge) {
      String key = art + (edge ? "|e" : "|");
      synchronized (SPRITES) {
         BufferedImage has = SPRITES.get(key);
         if (has != null) {
            return has;
         }
      }

      BufferedImage a = bare(art);
      BufferedImage c = canvas(SPRITE, SPRITE);
      Graphics2D g = graphics(c);
      int o = (SPRITE - BARE) / 2;
      if (edge) {
         BufferedImage w = canvas(SPRITE, SPRITE);
         Graphics2D q = graphics(w);
         for (int k = 0; k < 36; k++) {
            q.drawImage(a, AffineTransform.getTranslateInstance(o + Math.cos(k * Math.PI / 18) * 11, o + Math.sin(k * Math.PI / 18) * 11), null);
         }

         tint(q, SPRITE, Color.WHITE);
         q.dispose();
         g.drawImage(shadow(w), 0, 3, null);
         g.drawImage(w, 0, 0, null);
      }

      g.drawImage(a, o, o, null);
      g.dispose();
      // A picture that is still on its way is asked for again.
      if (!art.startsWith("i:") || MyPictures.get(art.substring(2)) != null) {
         synchronized (SPRITES) {
            SPRITES.put(key, c);
         }
      }

      return c;
   }

   private static void tint(Graphics2D g, int size, Color c) {
      g.setTransform(new AffineTransform());
      g.setComposite(AlphaComposite.SrcIn);
      g.setColor(c);
      g.fillRect(0, 0, size, size);
   }

   private static BufferedImage shadow(BufferedImage of) {
      int n = of.getWidth();
      int[] px = of.getRGB(0, 0, n, n, null, 0, n);
      float[] a = new float[n * n];
      for (int i = 0; i < a.length; i++) {
         a[i] = (px[i] >>> 24) * 0.42F;
      }

      float[] b = new float[n * n];
      for (int pass = 0; pass < 4; pass++) {
         int step = pass % 2 == 0 ? 1 : n;
         for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
               float sum = 0.0F;
               int at = pass % 2 == 0 ? x : y;
               for (int k = -4; k <= 4; k++) {
                  if (at + k >= 0 && at + k < n) {
                     sum += a[y * n + x + k * step];
                  }
               }

               b[y * n + x] = sum / 9.0F;
            }
         }

         float[] t = a;
         a = b;
         b = t;
      }

      for (int i = 0; i < px.length; i++) {
         px[i] = Math.round(a[i]) << 24;
      }

      BufferedImage out = canvas(n, n);
      out.setRGB(0, 0, n, n, px, 0, n);
      return out;
   }

   // ------------------------------------------------------------ the back as one picture

   /** The picture covers this much of the back, from edge to edge. */
   static final double WIDE = 75.0;
   static final double HIGH = 150.0;

   private static Path2D outside(List<double[]> ring, List<double[]> hole) {
      Path2D.Double p = new Path2D.Double(Path2D.WIND_EVEN_ODD);
      p.append(new Rectangle2D.Double(-1, -1, WIDE + 2, HIGH + 2), false);
      p.append(flat(ring), false);
      p.append(flat(hole), false);
      return p;
   }

   private static Path2D flat(List<double[]> ring) {
      Path2D.Double p = new Path2D.Double();
      for (int i = 0; i < ring.size(); i++) {
         double x = WIDE / 2 - ring.get(i)[0];
         double y = HIGH / 2 - ring.get(i)[1];
         if (i == 0) {
            p.moveTo(x, y);
         } else {
            p.lineTo(x, y);
         }
      }

      p.closePath();
      return p;
   }

   private static final Path2D PHONE = outside(Shapes.phoneOutline(-1.0), Shapes.rounded(4.2, 32.2, 42.2, 70.0, 7.0));
   private static final Path2D CASE = outside(Shapes.phoneOutline(Shapes.caseEdge() - 0.45), Shapes.opening(1.1));

   /** Which layers there are: true if something is under the case (or on the bare phone), and on it. */
   static boolean any(Look look, boolean on) {
      return on && look.patterned() || look.stickers.stream().anyMatch(s -> on(look, s) == on);
   }

   private static boolean on(Look look, Look.Sticker s) {
      return look.cased() && !s.under;
   }

   /** All stickers of a layer in one picture: one thing to draw, however many there are. */
   static void bake(Look look, boolean on, BufferedImage to) {
      Graphics2D g = graphics(to);
      g.setComposite(AlphaComposite.Clear);
      g.fillRect(0, 0, to.getWidth(), to.getHeight());
      g.setComposite(AlphaComposite.SrcOver);
      double s = to.getWidth() / WIDE;
      g.scale(s, s);
      if (on && look.patterned()) {
         Graphics2D print = (Graphics2D)g.create();
         Patterns.draw(print, look.pattern, look.ink);
         print.dispose();
      }

      for (Look.Sticker q : look.stickers) {
         if (on(look, q) == on) {
            double d = q.size / BARE;
            AffineTransform at = AffineTransform.getTranslateInstance(WIDE / 2 + q.u, HIGH / 2 - q.v);
            at.rotate(q.turn);
            at.scale(d, d);
            at.translate(-SPRITE / 2.0, -SPRITE / 2.0);
            BufferedImage from = sprite(q.art, q.edge);
            // Much smaller than the picture: by halves first, or its edges would be ragged.
            if (d * s < 0.5) {
               from = half(from);
               at.scale(2, 2);
            }

            g.drawImage(from, at, null);
         }
      }

      g.setComposite(AlphaComposite.DstOut);
      g.fill(on ? CASE : PHONE);
      g.dispose();
   }

   private static BufferedImage half(BufferedImage a) {
      BufferedImage b = canvas(a.getWidth() / 2, a.getHeight() / 2);
      Graphics2D g = graphics(b);
      g.drawImage(a, 0, 0, b.getWidth(), b.getHeight(), null);
      g.dispose();
      return b;
   }

   static void forget(String art) {
      synchronized (SPRITES) {
         SPRITES.remove(art + "|e");
         SPRITES.remove(art + "|");
      }
   }

   // ------------------------------------------------------------ beads, drawn flat

   private static final Map<String, BufferedImage> ICONS = new LinkedHashMap<>(16, 0.75F, true) {
      @Override
      protected boolean removeEldestEntry(Map.Entry<String, BufferedImage> eldest) {
         return this.size() > 300;
      }
   };

   /** The bead as it looks from the front, 96 pixels wide and high. */
   static BufferedImage bead(String shape, int color, String mark) {
      String key = shape + "|" + color + "|" + mark;
      synchronized (ICONS) {
         BufferedImage has = ICONS.get(key);
         if (has != null) {
            return has;
         }
      }

      int n = 96;
      BufferedImage c = canvas(n, n);
      Graphics2D g = graphics(c);
      g.translate(n / 2, n / 2);
      double r = n * 0.43;
      double[][] ring = Shapes.ring(shape);
      Shape s;
      if (ring != null) {
         Path2D.Double p = new Path2D.Double();
         for (int i = 0; i < ring.length; i++) {
            double x = ring[i][0] * r * 0.86;
            double y = -ring[i][1] * r * 0.86;
            if (i == 0) {
               p.moveTo(x, y);
            } else {
               p.lineTo(x, y);
            }
         }

         p.closePath();
         s = p;
      } else {
         s = switch (shape) {
            case "cube" -> Ui.round((float)(-r * 0.8), (float)(-r * 0.8), (float)(r * 1.6), (float)(r * 1.6), (float)(r * 0.3));
            case "disc" -> Ui.round((float)(-r * 0.34), (float)(-r * 0.8), (float)(r * 0.68), (float)(r * 1.6), (float)(r * 0.3));
            case "gem" -> path(0, -r, r * 0.8, 0, 0, r, -r * 0.8, 0);
            case "oval" -> new Ellipse2D.Double(-r * 0.68, -r * 0.95, r * 1.36, r * 1.9);
            default -> new Ellipse2D.Double(-r * 0.88, -r * 0.88, r * 1.76, r * 1.76);
         };
      }

      g.setColor(new Color(color));
      g.fill(s);
      g.setPaint(new java.awt.RadialGradientPaint(new java.awt.geom.Point2D.Double(-r * 0.3, -r * 0.42), (float)(r * 1.5), new float[]{0.0F, 0.42F, 1.0F}, new Color[]{new Color(255, 255, 255, 150), new Color(255, 255, 255, 0), new Color(0, 0, 0, 84)}));
      g.fill(s);
      if (shape.equals("coin")) {
         g.setColor(new Color(0, 0, 0, 46));
         g.setStroke(new BasicStroke(3.0F));
         g.draw(new Ellipse2D.Double(-r * 0.68, -r * 0.68, r * 1.36, r * 1.36));
      }

      float face = Beads.SHAPES.get(shape).face();
      if (!mark.isEmpty() && face > 0.0F) {
         double size = r * 1.75 * face;
         if (Look.picture(mark)) {
            BufferedImage a = half(bare(mark));
            g.drawImage(a, (int)Math.round(-size / 2), (int)Math.round(-size / 2), (int)Math.round(size), (int)Math.round(size), null);
         } else {
            letter(g, mark, dark(color) ? new Color(0xF2F3F5) : new Color(0x23262E), (float)size);
         }
      }

      g.dispose();
      synchronized (ICONS) {
         ICONS.put(key, c);
      }

      return c;
   }

   static boolean dark(int color) {
      double r = (color >> 16 & 255) / 255.0;
      double gr = (color >> 8 & 255) / 255.0;
      double b = (color & 255) / 255.0;
      return r * r * 0.3 + gr * gr * 0.6 + b * b * 0.1 < 0.16;
   }

   /** One letter in the middle of a field of this size. */
   static void letter(Graphics2D g, String mark, Color c, float size) {
      float px = size * 0.74F;
      float w = Ui.width(g, letters(px), mark);
      if (w > size * 0.95F) {
         px *= size * 0.95F / w;
      }

      Ui.center(g, letters(px), c, mark, 0.0F, px * 0.36F);
   }
}
