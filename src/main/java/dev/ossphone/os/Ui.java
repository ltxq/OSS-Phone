package dev.ossphone.os;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.Arc2D;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;

/**
 * Shared look for the apps: system colors, text helpers, list rows, switches, tab bars and small symbols.
 * One point of a real phone is 1.3 screen pixels here (512 px across).
 */
public final class Ui {
   public static final Color BLUE = new Color(0, 122, 255);
   public static final Color BLUE_DARK = new Color(10, 132, 255);
   public static final Color RED = new Color(255, 59, 48);
   public static final Color ORANGE = new Color(255, 149, 0);
   public static final Color YELLOW = new Color(255, 204, 0);
   public static final Color GREEN = new Color(52, 199, 89);
   public static final Color TEAL = new Color(48, 176, 199);
   public static final Color INDIGO = new Color(88, 86, 214);
   public static final Color PINK = new Color(255, 45, 85);
   public static final Color GRAY = new Color(142, 142, 147);
   public static final Color LABEL = shade(0xFF000000, 0xFFFFFFFF);
   public static final Color SECONDARY = shade(0x993C3C43, 0x99EBEBF5);
   public static final Color TERTIARY = shade(0x4C3C3C43, 0x4CEBEBF5);
   public static final Color SEPARATOR = shade(0x293C3C43, 0x96545458);
   public static final Color GROUPED_BG = shade(0xFFF2F2F7, 0xFF000000);
   public static final Color FILL = shade(0x1F767680, 0x3D767680);
   /** Behind a whole app, a card in a list, a sheet that comes up, and the bars at the top and bottom. */
   public static final Color PAGE = shade(0xFFFFFFFF, 0xFF000000);
   public static final Color CARD = shade(0xFFFFFFFF, 0xFF1C1C1E);
   public static final Color SHEET = shade(0xFFF7F7FA, 0xFF1C1C1E);
   public static final Color BAR = shade(0xF5F9F9F9, 0xF5161618);
   /** On a sheet: cards, grey buttons, and the little handle. */
   public static final Color RAISED = shade(0xFFFFFFFF, 0xFF2C2C2E);
   public static final Color BUTTON = shade(0xFFE4E4E9, 0xFF3A3A3C);
   public static final Color HANDLE = shade(0xFFC8C8CC, 0xFF5A5A5E);
   /** What slides in a bar, and the chosen part of a row of choices. */
   public static final Color TRACK = shade(0xFFE3E3E8, 0xFF3A3A3C);
   public static final Color CHOSEN = shade(0xFFFFFFFF, 0xFF636366);
   /** A light blue behind something blue. */
   public static final Color SOFT_BLUE = shade(0xFFE2EEFF, 0xFF14304F);
   /** Where a picture is still to come. */
   public static final Color BLANK = shade(0xFFE8E8EC, 0xFF242426);
   public static final Color DARK_SECONDARY = new Color(235, 235, 245, 153);
   public static final Color DARK_CARD = new Color(28, 28, 30);
   public static final Color DARK_FILL = new Color(118, 118, 128, 61);
   /** Margin of plain screens and of grouped lists. */
   public static final float MARGIN = 21.0F;
   public static final float INSET = 21.0F;
   public static final float ROW = 58.0F;

   private Ui() {
   }

   private static volatile boolean dark;

   /** The apps are drawn dark now. */
   public static boolean dark() {
      return dark;
   }

   static void dark(boolean on) {
      dark = on;
   }

   /** What the player chose: always one of them, or dark at night in the game. */
   static boolean wantsDark() {
      try {
         int look = dev.ossphone.OssConfig.get().look();
         return look == 1 || look == 2 && Device.get().world().night();
      } catch (RuntimeException | LinkageError e) {
         return false;
      }
   }

   /** A color that is another one while the phone is dark (both as ARGB). */
   public static Color shade(int light, int dark) {
      return new Shade(light, dark);
   }

   private static final class Shade extends Color {
      private final int night;

      private Shade(int light, int night) {
         super(light, true);
         this.night = night;
      }

      @Override
      public int getRGB() {
         return dark ? this.night : super.getRGB();
      }
   }

   /** Smooth letters and edges, for drawing outside the phone's own screen. */
   public static void quality(Graphics2D g) {
      g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
      g.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      g.setRenderingHint(java.awt.RenderingHints.KEY_FRACTIONALMETRICS, java.awt.RenderingHints.VALUE_FRACTIONALMETRICS_ON);
      g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
   }

   // ------------------------------------------------------------------ text

   public static float width(Graphics2D g, Font f, String s) {
      if (Emoji.on() && Emoji.maybe(s)) {
         float w = 0.0F;
         for (Emoji.Part p : Emoji.parts(s)) {
            w += p.emoji() ? emojiSize(f) : plainWidth(g, f, p.text());
         }

         return w;
      }

      return plainWidth(g, f, s);
   }

   private static float emojiSize(Font f) {
      return f.getSize2D() * 1.24F;
   }

   private static float plainWidth(Graphics2D g, Font f, String s) {
      Font other = missing(f, s);
      if (other == null) {
         return g.getFontMetrics(f).stringWidth(s);
      }

      float w = 0.0F;
      for (int from = 0; from < s.length(); ) {
         int to = run(f, s, from);
         w += g.getFontMetrics(f.canDisplay(s.codePointAt(from)) ? f : other).stringWidth(s.substring(from, to));
         from = to;
      }

      return w;
   }

   /** The font for the letters that this one lacks, or null if it lacks none of them. */
   private static Font missing(Font f, String s) {
      Font other = PhoneOS.FONTS.instead(f);
      return other == null || f.canDisplayUpTo(s) == -1 ? null : other;
   }

   /** Where the letters end that the font has, or has not, like the one at "from". */
   private static int run(Font f, String s, int from) {
      boolean has = f.canDisplay(s.codePointAt(from));
      int to = from;
      while (to < s.length()) {
         int c = s.codePointAt(to);
         // What joins two emoji belongs to them.
         if (f.canDisplay(c) != has && c != 0x200D && c != 0xFE0F) {
            break;
         }

         to += Character.charCount(c);
      }

      return to;
   }

   public static void text(Graphics2D g, Font f, Color c, String s, float x, float y) {
      if (Emoji.on() && Emoji.maybe(s)) {
         float size = emojiSize(f);
         for (Emoji.Part p : Emoji.parts(s)) {
            if (p.emoji()) {
               java.awt.image.BufferedImage img = Emoji.picture(p.text());
               if (img != null) {
                  Object before = g.getRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION);
                  g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                  float d = size * 0.94F;
                  java.awt.geom.AffineTransform at = java.awt.geom.AffineTransform.getTranslateInstance(x + (size - d) * 0.5F, y - f.getSize2D() * 0.36F - d * 0.5F);
                  at.scale(d / img.getWidth(), d / img.getHeight());
                  g.drawImage(img, at, null);
                  if (before != null) {
                     g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, before);
                  }
               }

               x += size;
            } else {
               plainText(g, f, c, p.text(), x, y);
               x += plainWidth(g, f, p.text());
            }
         }

         return;
      }

      plainText(g, f, c, s, x, y);
   }

   private static void plainText(Graphics2D g, Font f, Color c, String s, float x, float y) {
      g.setColor(c);
      Font other = missing(f, s);
      if (other == null) {
         g.setFont(f);
         g.drawString(s, x, y);
         return;
      }

      for (int from = 0; from < s.length(); ) {
         int to = run(f, s, from);
         g.setFont(f.canDisplay(s.codePointAt(from)) ? f : other);
         g.drawString(s.substring(from, to), x, y);
         x += g.getFontMetrics().stringWidth(s.substring(from, to));
         from = to;
      }
   }

   public static void center(Graphics2D g, Font f, Color c, String s, float cx, float y) {
      text(g, f, c, s, cx - width(g, f, s) * 0.5F, y);
   }

   public static void right(Graphics2D g, Font f, Color c, String s, float rx, float y) {
      text(g, f, c, s, rx - width(g, f, s), y);
   }

   /** Cuts text with "..." to fit a width. */
   public static String fit(Graphics2D g, Font f, String s, float max) {
      if (width(g, f, s) <= max) {
         return s;
      } else {
         String t = s;

         while (t.length() > 1 && width(g, f, t + "…") > max) {
            // Not half of an emoji.
            t = t.substring(0, t.offsetByCodePoints(t.length(), -1));
         }

         return t + "…";
      }
   }

   /** Big bold page title, left aligned. */
   /** The lines of a text, broken so that none is wider, also between Thai words. */
   public static java.util.List<String> lines(Graphics2D g, Font f, String s, float max) {
      return HomeWidgets.lines(g, f, s, max);
   }

   public static void largeTitle(Graphics2D g, PhoneOS os, String title, float y, Color c) {
      text(g, os.fonts.bold(44.0F), c, title, MARGIN, y);
   }

   /** "< Back" at the top left; returns nothing, hit test with {@link #backHit}. */
   public static void back(Graphics2D g, PhoneOS os, String label, Color c) {
      g.setColor(c);
      g.setStroke(new BasicStroke(4.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.draw(PhoneOS.chevron(14.0F, 94.0F, 26.0F));
      text(g, os.fonts.regular(22.0F), c, label, 36.0F, 102.0F);
   }

   public static boolean backHit(float x, float y) {
      return x < 220.0F && y > 66.0F && y < 124.0F;
   }

   // ------------------------------------------------------------------ shapes

   public static RoundRectangle2D.Float round(float x, float y, float w, float h, float r) {
      // More than half of a side would make the ends pointed instead of round.
      float d = Math.max(0.0F, Math.min(r * 2.0F, Math.min(w, h)));
      return new RoundRectangle2D.Float(x, y, w, h, d, d);
   }

   /** A white grouped-list card. */
   public static void card(Graphics2D g, float y, float h, Color fill) {
      g.setColor(fill);
      g.fill(round(INSET, y, PhoneOS.W - INSET * 2.0F, h, 14.0F));
   }

   /** One list row: optional colored icon square, title, value on the right, chevron, separator below. */
   public static void row(Graphics2D g, PhoneOS os, float y, Color iconColor, Icons.Glyph glyph, String title, String value, boolean chevron, boolean separator, boolean dark) {
      float x = INSET + 18.0F;
      if (iconColor != null) {
         g.setColor(iconColor);
         g.fill(round(x, y + (ROW - 38.0F) * 0.5F, 38.0F, 38.0F, 9.0F));
         if (glyph != null) {
            glyph.draw(g, x + 19.0F, y + ROW * 0.5F, 22.0F, Color.WHITE);
         }

         x += 54.0F;
      }

      text(g, os.fonts.regular(22.0F), dark ? Color.WHITE : LABEL, title, x, y + ROW * 0.5F + 8.0F);
      float rx = PhoneOS.W - INSET - 18.0F;
      if (chevron) {
         g.setColor(dark ? new Color(235, 235, 245, 76) : TERTIARY);
         g.setStroke(new BasicStroke(3.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
         Path2D.Float p = new Path2D.Float();
         p.moveTo(rx - 8.0F, y + ROW * 0.5F - 9.0F);
         p.lineTo(rx, y + ROW * 0.5F);
         p.lineTo(rx - 8.0F, y + ROW * 0.5F + 9.0F);
         g.draw(p);
         rx -= 22.0F;
      }

      if (value != null) {
         right(g, os.fonts.regular(22.0F), dark ? DARK_SECONDARY : SECONDARY, value, rx, y + ROW * 0.5F + 8.0F);
      }

      if (separator) {
         g.setColor(dark ? new Color(84, 84, 88, 150) : SEPARATOR);
         g.fill(new java.awt.geom.Rectangle2D.Float(x, y + ROW - 1.0F, PhoneOS.W - INSET - x, 1.0F));
      }
   }

   /** Small grey caption above a group. */
   public static void caption(Graphics2D g, PhoneOS os, String text, float y, boolean dark) {
      text(g, os.fonts.regular(17.0F), dark ? DARK_SECONDARY : SECONDARY, text.toUpperCase(), INSET + 18.0F, y);
   }

   /** On/off switch, 66 x 40, top-left at (x, y). */
   public static void toggle(Graphics2D g, float x, float y, boolean on) {
      g.setColor(on ? GREEN : new Color(120, 120, 128, dark ? 90 : 41));
      g.fill(round(x, y, 66.0F, 40.0F, 20.0F));
      g.setColor(new Color(0, 0, 0, 30));
      float kx = on ? x + 28.0F : x + 2.0F;
      g.fill(new Ellipse2D.Float(kx, y + 3.0F, 36.0F, 36.0F));
      g.setColor(Color.WHITE);
      g.fill(new Ellipse2D.Float(kx, y + 2.0F, 36.0F, 36.0F));
   }

   /** Search field with a magnifier. */
   public static void search(Graphics2D g, PhoneOS os, float x, float y, float w, String placeholder, boolean dark, boolean mic) {
      g.setColor(dark ? DARK_FILL : FILL);
      g.fill(round(x, y, w, 46.0F, 12.0F));
      Color c = dark ? DARK_SECONDARY : SECONDARY;
      Icons.MAGNIFIER.draw(g, x + 24.0F, y + 23.0F, 20.0F, c);
      text(g, os.fonts.regular(22.0F), c, placeholder, x + 44.0F, y + 31.0F);
      if (mic) {
         Icons.MIC.draw(g, x + w - 24.0F, y + 23.0F, 20.0F, c);
      }
   }

   /** Bottom tab bar with symbols and labels. */
   public static void tabBar(Graphics2D g, PhoneOS os, String[] labels, Icons.Glyph[] glyphs, int selected, Color accent, boolean dark) {
      float top = 958.0F;
      dark |= Ui.dark;
      g.setColor(dark ? new Color(18, 18, 18, 245) : new Color(249, 249, 249, 245));
      g.fillRect(0, (int)top, PhoneOS.W, PhoneOS.H - (int)top);
      g.setColor(dark ? new Color(255, 255, 255, 30) : new Color(0, 0, 0, 40));
      g.fillRect(0, (int)top, PhoneOS.W, 1);
      float w = (float)PhoneOS.W / labels.length;

      for (int i = 0; i < labels.length; i++) {
         Color c = i == selected ? accent : (dark ? new Color(152, 152, 157) : new Color(153, 153, 153));
         float cx = w * i + w * 0.5F;
         glyphs[i].draw(g, cx, top + 30.0F, 30.0F, c);
         center(g, os.fonts.semibold(13.5F), c, labels[i], cx, top + 66.0F);
      }
   }

   /** Which tab a point hits, or -1. */
   public static int tabAt(float x, float y, int count) {
      return y >= 958.0F && y < PhoneOS.HOME_BAR_ZONE ? Math.min(count - 1, (int)(x / ((float)PhoneOS.W / count))) : -1;
   }

   /** Round button with a label inside (Clock, Camera...). */
   public static void circleButton(Graphics2D g, PhoneOS os, float cx, float cy, float r, Color fill, Color textColor, String label) {
      g.setColor(fill);
      g.fill(new Ellipse2D.Float(cx - r, cy - r, r * 2.0F, r * 2.0F));
      g.setStroke(new BasicStroke(2.5F));
      g.setColor(Color.BLACK);
      g.draw(new Ellipse2D.Float(cx - r + 4.0F, cy - r + 4.0F, r * 2.0F - 8.0F, r * 2.0F - 8.0F));
      center(g, os.fonts.regular(22.0F), textColor, label, cx, cy + 8.0F);
   }

   public static Color alpha(Color c, int a) {
      return new Color(c.getRed(), c.getGreen(), c.getBlue(), a);
   }

   static Shape crescent(float cx, float cy, float r) {
      Area a = new Area(new Ellipse2D.Float(cx - r, cy - r, r * 2.0F, r * 2.0F));
      a.subtract(new Area(new Ellipse2D.Float(cx - r * 0.35F, cy - r * 1.25F, r * 2.0F, r * 2.0F)));
      return a;
   }

   static Shape arc(float cx, float cy, float r, float start, float extent) {
      return new Arc2D.Float(cx - r, cy - r, r * 2.0F, r * 2.0F, start, extent, Arc2D.OPEN);
   }

   static Line2D line(float x1, float y1, float x2, float y2) {
      return new Line2D.Float(x1, y1, x2, y2);
   }
}
