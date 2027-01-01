package dev.ossphone.rush;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

/** Blocky letters, panels and buttons. The letters are the game's own, read from it like the pictures on the blocks. */
public final class Pixels {
   /** One dot of the panels. */
   private static final float U = 4.0F;
   private static final Color LINE = new Color(14, 15, 20);
   public static final Color GLASS = new Color(10, 12, 18, 150);
   public static final Color WHITE = new Color(255, 255, 255);
   public static final Color SOFT = new Color(176, 184, 204);
   public static final Color GOLD = new Color(255, 206, 58);

   /** The colour of a panel, its lit edge and its dark one. */
   public enum Style {
      GREEN(0x58A83C, 0x8FDD62, 0x35701F), STONE(0x5A6175, 0x858EA6, 0x383D4C), RED(0xB8433A, 0xE8776A, 0x742520), PANEL(0x262B38, 0x3C4356, 0x181B24), SLOT(0x171A22, 0x0E1016, 0x343A4A), OFF(0x343946, 0x434959, 0x252934);

      private final Color fill;
      private final Color light;
      private final Color dark;
      private final Color bright;

      Style(int fill, int light, int dark) {
         this.fill = new Color(fill);
         this.light = new Color(light);
         this.dark = new Color(dark);
         this.bright = mix(this.fill, this.light);
      }

      private static Color mix(Color a, Color b) {
         return new Color((a.getRed() * 2 + b.getRed()) / 3, (a.getGreen() * 2 + b.getGreen()) / 3, (a.getBlue() * 2 + b.getBlue()) / 3);
      }
   }

   public static final String[] NOTE = {"..xxxxxx", "..xxxxxx", "..x....x", "..x....x", "..x....x", "xxx..xxx", "xxx..xxx", "xx...xx."};
   public static final String[] SPEAKER = {"...x....", "..xx..x.", "xxxx...x", "xxxx.x.x", "xxxx.x.x", "xxxx...x", "..xx..x.", "...x...."};

   private BufferedImage sheet;
   private int cell;
   private final float[] wide = new float[128];
   private final Map<Integer, BufferedImage[]> letters = new HashMap<>();
   private Function<Float, Font> plain;
   /** How wide the next text may be at most, or 0. */
   private float room;

   /** @param sheet the game's letters (16 x 16 of them), or null while they are not there; plain: used until then */
   public void use(BufferedImage sheet, Function<Float, Font> plain) {
      this.plain = plain;
      if (sheet == null || sheet == this.sheet || sheet.getWidth() < 128 || sheet.getHeight() < sheet.getWidth()) {
         return;
      }

      this.sheet = sheet;
      this.cell = sheet.getWidth() / 16;
      this.letters.clear();
      for (int c = 0; c < 128; c++) {
         int last = -1;
         for (int x = 0; x < this.cell; x++) {
            for (int y = 0; y < this.cell; y++) {
               if (sheet.getRGB(c % 16 * this.cell + x, c / 16 * this.cell + y) >>> 24 > 127) {
                  last = x;
               }
            }
         }

         this.wide[c] = c == ' ' ? 4.0F : (last + 1) * 8.0F / this.cell + 1.0F;
      }
   }

   private BufferedImage[] letters(Color color) {
      return this.letters.computeIfAbsent(color.getRGB(), rgb -> {
         BufferedImage all = new BufferedImage(this.cell * 16, this.cell * 8, BufferedImage.TYPE_INT_ARGB);
         for (int y = 0; y < all.getHeight(); y++) {
            for (int x = 0; x < all.getWidth(); x++) {
               all.setRGB(x, y, this.sheet.getRGB(x, y) >>> 24 > 127 ? rgb : 0);
            }
         }

         BufferedImage[] out = new BufferedImage[128];
         for (int c = 0; c < 128; c++) {
            out[c] = all.getSubimage(c % 16 * this.cell, c / 16 * this.cell, this.cell, this.cell);
         }

         return out;
      });
   }

   // ------------------------------------------------------------ letters

   /** @param k the size of one dot; capitals are 7 dots high */
   public float width(Graphics2D g, String text, float k) {
      String other = dev.ossphone.os.Lang.t(text);
      if (smooth(text, other)) {
         return dev.ossphone.os.Ui.width(g, this.smooth(g, text, other, k), other);
      }

      return this.dots(g, text, k);
   }

   /** The sheet has only English letters. What {@link dev.ossphone.os.Lang#t} gives back may be equal and still another object. */
   private static boolean smooth(String text, String other) {
      return !other.equals(text) || !english(other);
   }

   private static boolean thai(String s) {
      return s.chars().anyMatch(c -> c > 0xE00 && c < 0xE7F);
   }

   private static boolean english(String s) {
      for (int i = 0; i < s.length(); i++) {
         if (s.charAt(i) > 126) {
            return false;
         }
      }

      return true;
   }

   /** A text in another language is written with the phone's letters: the game's are hard to tell apart when they are small. */
   private Font smooth(Graphics2D g, String english, String other, float k) {
      // Thai has marks above and below: it needs more room to be read.
      boolean thai = thai(other);
      float most = this.room > 0.0F ? this.room : !english(english) ? 440.0F : this.dots(g, english, k) * (thai ? 1.3F : 1.15F) + (thai ? 24.0F : 10.0F);
      return dev.ossphone.os.Ui.smaller(g, this.plain.apply(k * (thai ? 8.4F : 7.6F)), other, most);
   }

   private float dots(Graphics2D g, String text, float k) {
      if (this.sheet == null) {
         return g.getFontMetrics(this.plain.apply(k * 8.4F)).stringWidth(text);
      }

      float w = 0.0F;
      for (int i = 0; i < text.length(); i++) {
         w += this.wide[text.charAt(i) & 127];
      }

      return Math.max(0.0F, w - 1.0F) * k;
   }

   public void text(Graphics2D g, String text, float x, float y, float k, Color color) {
      String other = dev.ossphone.os.Lang.t(text);
      if (smooth(text, other)) {
         dev.ossphone.os.Ui.text(g, this.smooth(g, text, other, k), color, other, x, y + k * 6.6F);
         return;
      }

      if (this.sheet == null) {
         g.setFont(this.plain.apply(k * 8.4F));
         g.setColor(color);
         g.drawString(text, x, y + k * 7.0F);
         return;
      }

      BufferedImage[] all = this.letters(color);
      Object was = sharp(g);
      double s = k * 8.0 / this.cell;
      for (int i = 0; i < text.length(); i++) {
         int c = text.charAt(i) & 127;
         if (c != ' ') {
            g.drawImage(all[c], new AffineTransform(s, 0.0, 0.0, s, x, y), null);
         }

         x += this.wide[c] * k;
      }

      soft(g, was);
   }

   /** With the shadow the game gives its letters. */
   public void shade(Graphics2D g, String text, float x, float y, float k, Color color) {
      this.text(g, text, x + k, y + k, k, new Color(color.getRed() / 4, color.getGreen() / 4, color.getBlue() / 4));
      this.text(g, text, x, y, k, color);
   }

   public void center(Graphics2D g, String text, float x, float y, float k, Color color) {
      this.shade(g, text, x - this.width(g, text, k) * 0.5F, y, k, color);
   }

   public void right(Graphics2D g, String text, float x, float y, float k, Color color) {
      this.shade(g, text, x - this.width(g, text, k), y, k, color);
   }

   /** In the middle of a button that is so wide. */
   public void center(Graphics2D g, String text, float x, float y, float k, Color color, float most) {
      this.room = most;
      this.center(g, text, x, y, k, color);
      this.room = 0.0F;
   }

   /** Centred, with a dark line all around: readable on anything. */
   public void outline(Graphics2D g, String text, float x, float y, float k, Color color) {
      x -= this.width(g, text, k) * 0.5F;
      float d = Math.max(2.0F, k * 0.75F);
      for (int i = 0; i < 9; i++) {
         if (i != 4) {
            this.text(g, text, x + (i % 3 - 1) * d, y + (i / 3 - 1) * d + (i >= 6 ? d * 0.6F : 0.0F), k, LINE);
         }
      }

      this.text(g, text, x, y, k, color);
   }

   private record Title(String text, String shown, float k, double scale, Color above, boolean sheet) {
   }

   private static final int MOST_TITLES = 6;
   private final Map<Title, BufferedImage> titles = new java.util.LinkedHashMap<>(8, 0.75F, true) {
      @Override
      protected boolean removeEldestEntry(Map.Entry<Title, BufferedImage> e) {
         return this.size() > MOST_TITLES;
      }
   };

   /** Thick letters for the title: lighter above, darker below. They are written some twenty times over each other, so that is done once and kept. */
   public void title(Graphics2D g, String text, float x, float y, float k, Color above, Color below, Color side) {
      float w = this.width(g, text, k);
      java.awt.geom.AffineTransform t = g.getTransform();
      double s = t.getScaleX();
      if (t.getShearX() != 0.0 || t.getShearY() != 0.0 || s <= 0.0 || s != t.getScaleY()) {
         this.letter(g, text, x - w * 0.5F, y, k, above, below, side);
         return;
      }

      float left = k * 3.0F;
      float over = k * 4.0F;
      BufferedImage image = this.titles.computeIfAbsent(new Title(text, dev.ossphone.os.Lang.t(text), k, s, above, this.sheet != null), n -> {
         BufferedImage to = new BufferedImage((int)Math.ceil((w + left * 2.0F) * s), (int)Math.ceil((k * 10.0F + over * 2.0F) * s), BufferedImage.TYPE_INT_ARGB_PRE);
         Graphics2D own = to.createGraphics();
         own.setRenderingHints(g.getRenderingHints());
         own.scale(s, s);
         this.letter(own, text, left, over, k, above, below, side);
         own.dispose();
         return to;
      });
      g.setTransform(java.awt.geom.AffineTransform.getTranslateInstance(Math.round(t.getTranslateX() + (x - w * 0.5F - left) * s), Math.round(t.getTranslateY() + (y - over) * s)));
      g.drawImage(image, 0, 0, null);
      g.setTransform(t);
   }

   private void letter(Graphics2D g, String text, float x, float y, float k, Color above, Color below, Color side) {
      for (int i = 0; i < 9; i++) {
         this.text(g, text, x + (i % 3 - 1) * k * 0.5F, y + (i / 3 - 1) * k * 0.5F + (i >= 6 ? k * 1.1F : 0.0F), k, LINE);
      }

      for (float d = k * 1.1F; d > 0.0F; d -= 2.0F) {
         this.text(g, text, x, y + d, k, side);
      }

      this.text(g, text, x, y, k, below);
      java.awt.Shape clip = g.getClip();
      g.clip(new Rectangle2D.Float(x - k, y - k, 4000.0F, k * 4.0F));
      this.text(g, text, x, y, k, above);
      g.setClip(clip);
   }

   // ------------------------------------------------------------ shapes

   private static Object sharp(Graphics2D g) {
      Object was = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
      return was;
   }

   private static void soft(Graphics2D g, Object was) {
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, was != null ? was : RenderingHints.VALUE_INTERPOLATION_BILINEAR);
   }

   public static void picture(Graphics2D g, BufferedImage image, float x, float y, float size) {
      if (image != null) {
         Object was = sharp(g);
         // Animated pictures lie below each other: the first one.
         int side = Math.min(image.getWidth(), image.getHeight());
         g.drawImage(image.getSubimage(0, 0, side, side), new AffineTransform(size / side, 0.0, 0.0, size / side, x, y), null);
         soft(g, was);
      }
   }

   public static void icon(Graphics2D g, String[] rows, float x, float y, float k, Color color) {
      Path2D.Float p = new Path2D.Float();
      for (int r = 0; r < rows.length; r++) {
         for (int c = 0; c < rows[r].length(); c++) {
            if (rows[r].charAt(c) == 'x') {
               p.append(new Rectangle2D.Float(x + c * k, y + r * k, k + 0.2F, k + 0.2F), false);
            }
         }
      }

      p.setWindingRule(Path2D.WIND_NON_ZERO);
      g.setColor(color);
      g.fill(p);
   }

   /** A box without its corner dots. */
   public static void box(Graphics2D g, Color color, float x, float y, float w, float h) {
      Path2D.Float p = new Path2D.Float();
      p.moveTo(x + U, y);
      p.lineTo(x + w - U, y);
      p.lineTo(x + w - U, y + U);
      p.lineTo(x + w, y + U);
      p.lineTo(x + w, y + h - U);
      p.lineTo(x + w - U, y + h - U);
      p.lineTo(x + w - U, y + h);
      p.lineTo(x + U, y + h);
      p.lineTo(x + U, y + h - U);
      p.lineTo(x, y + h - U);
      p.lineTo(x, y + U);
      p.lineTo(x + U, y + U);
      p.closePath();
      g.setColor(color);
      g.fill(p);
   }

   public static void rect(Graphics2D g, Color color, float x, float y, float w, float h) {
      g.setColor(color);
      g.fill(new Rectangle2D.Float(x, y, w, h));
   }

   public static void panel(Graphics2D g, Style s, float x, float y, float w, float h) {
      box(g, LINE, x, y, w, h);
      face(g, s, s.fill, x, y, w, h);
   }

   private static void face(Graphics2D g, Style s, Color fill, float x, float y, float w, float h) {
      rect(g, fill, x + U, y + U, w - 2.0F * U, h - 2.0F * U);
      rect(g, s.dark, x + U, y + h - 2.0F * U, w - 2.0F * U, U);
      rect(g, s.dark, x + w - 2.0F * U, y + U, U, h - 2.0F * U);
      rect(g, s.light, x + U, y + U, w - 2.0F * U, U);
      rect(g, s.light, x + U, y + U, U, h - 3.0F * U);
   }

   /** A panel that stands out, on a thick edge; with the mouse over it, it lights up. */
   public static void button(Graphics2D g, Style s, float x, float y, float w, float h, boolean over) {
      box(g, LINE, x, y, w, h);
      rect(g, s.dark, x + U, y + h - 4.0F * U, w - 2.0F * U, 3.0F * U);
      face(g, s, over ? s.bright : s.fill, x, y, w, h - 1.5F * U);
   }
}
