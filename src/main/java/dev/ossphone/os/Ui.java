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
      return wide(g, f, Lang.t(s));
   }

   static float wide(Graphics2D g, Font f, String s) {
      if (Emoji.on() && Emoji.maybe(s)) {
         float w = 0.0F;
         for (Emoji.Part p : Emoji.parts(s)) {
            w += p.emoji() ? emojiSize(f) : plainWidth(g, f, p.text());
         }

         return w;
      }

      return plainWidth(g, f, s);
   }

   private record Letter(Font font, String letter) {
   }

   private static final java.util.Map<Letter, Float> ADVANCES = new java.util.LinkedHashMap<>(256, 0.75F, true) {
      @Override
      protected boolean removeEldestEntry(java.util.Map.Entry<Letter, Float> e) {
         return this.size() > 4000;
      }
   };

   /** How far one letter moves the next one on: for long texts, where measuring whole lines again and again takes long. */
   public static float advance(Graphics2D g, Font f, String letter) {
      Letter key = new Letter(f, letter);
      synchronized (ADVANCES) {
         Float known = ADVANCES.get(key);
         if (known == null) {
            // Slanted letters stand as far apart as upright ones; their outlines would say more.
            f = f.isTransformed() ? f.deriveFont(new java.awt.geom.AffineTransform()) : f;
            boolean plain = !(Emoji.on() && Emoji.maybe(letter)) && Letters.parts(f, letter) == null;
            known = plain ? (float)f.getStringBounds(letter, g.getFontRenderContext()).getWidth() : wide(g, f, letter);
            ADVANCES.put(key, known);
         }

         return known;
      }
   }

   private static float emojiSize(Font f) {
      return f.getSize2D() * 1.24F;
   }

   private static float plainWidth(Graphics2D g, Font f, String s) {
      java.util.List<Letters.Part> parts = Letters.parts(f, s);
      return parts == null ? g.getFontMetrics(f).stringWidth(s) : Letters.width(g, parts, s);
   }

   /** The menus are made for English words; longer ones of another language get smaller letters instead of running over. */
   private static final float SMALLEST = 0.66F;

   public static java.util.List<String> wrap(Graphics2D g, Font f, String text, float max) {
      java.util.List<String> out = new java.util.ArrayList<>();
      for (String para : text.split("\n", -1)) {
         StringBuilder line = new StringBuilder();
         for (String letter : Emoji.letters(para)) {
            line.append(letter);
            if (width(g, f, line.toString()) > max) {
               int cut = line.lastIndexOf(" ");
               if (cut <= 0) {
                  cut = line.length() - letter.length();
               }

               if (cut > 0) {
                  out.add(line.substring(0, cut));
                  line = new StringBuilder(line.substring(cut).stripLeading());
               }
            }
         }

         out.add(line.toString());
      }

      return out;
   }

   /** Several lines of one of our own texts, in the player's language; returns where the next would be. */
   public static float lines(Graphics2D g, Font f, Color c, String text, float x, float y, float max, float step) {
      for (String line : wrap(g, f, Lang.t(text), max)) {
         letters(g, f, c, line, x, y);
         y += step;
      }

      return y;
   }

   public static Font smaller(Graphics2D g, Font f, String s, float most) {
      float w = wide(g, f, s);
      if (w <= most || most <= 0.0F) {
         return f;
      }

      // In steps, for what is kept of every font.
      float k = Math.max(SMALLEST, (float)Math.floor(most / w * 50.0F) / 50.0F);
      return f.deriveFont(f.getSize2D() * k);
   }

   /** How wide a text in the middle of something may get when the English one had room there. */
   public static float room(Graphics2D g, Font f, String english) {
      return wide(g, f, english) * 1.25F + 22.0F;
   }

   public static void text(Graphics2D g, Font f, Color c, String s, float x, float y) {
      String t = Lang.t(s);
      if (t != s && x < PhoneOS.W && x + wide(g, f, s) <= PhoneOS.W) {
         f = smaller(g, f, t, PhoneOS.W - 14.0F - x);
      }

      letters(g, f, c, t, x, y);
   }

   private static void letters(Graphics2D g, Font f, Color c, String s, float x, float y) {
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
      java.util.List<Letters.Part> parts = Letters.parts(f, s);
      if (parts != null) {
         Letters.draw(g, parts, s, x, y);
         return;
      }

      g.setFont(f);
      g.drawString(s, x, y);
   }

   /** The sign for the whole window: four corners, and turned inwards to leave it. */
   public static void corners(Graphics2D g, float cx, float cy, float r, Color c, boolean in) {
      Path2D.Float p = new Path2D.Float();
      float a = in ? r * 0.35F : r;
      float b = in ? r : r * 0.35F;
      for (int sx = -1; sx <= 1; sx += 2) {
         for (int sy = -1; sy <= 1; sy += 2) {
            p.moveTo(cx + sx * a, cy + sy * b);
            p.lineTo(cx + sx * a, cy + sy * a);
            p.lineTo(cx + sx * b, cy + sy * a);
         }
      }

      g.setStroke(new BasicStroke(3.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.setColor(c);
      g.draw(p);
   }

   public static void center(Graphics2D g, Font f, Color c, String s, float cx, float y) {
      String t = Lang.t(s);
      if (t != s) {
         float most = room(g, f, s);
         float half = Math.min(cx, PhoneOS.W - cx) - 8.0F;
         if (half * 2.0F >= wide(g, f, s)) {
            most = Math.min(most, half * 2.0F);
         }

         f = smaller(g, f, t, most);
      }

      letters(g, f, c, t, cx - wide(g, f, t) * 0.5F, y);
   }

   public static void right(Graphics2D g, Font f, Color c, String s, float rx, float y) {
      String t = Lang.t(s);
      if (t != s) {
         f = smaller(g, f, t, room(g, f, s));
      }

      letters(g, f, c, t, rx - wide(g, f, t), y);
   }

   /** Cuts text with "..." to fit a width. */
   public static String fit(Graphics2D g, Font f, String s, float max) {
      s = Lang.t(s);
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
      return HomeWidgets.lines(g, f, Lang.t(s), max);
   }

   public static void largeTitle(Graphics2D g, PhoneOS os, String title, float y, Color c) {
      text(g, os.fonts.bold(44.0F), c, title, MARGIN, y);
   }

   /** "< Back" at the top left; returns nothing, hit test with {@link #backHit}. */
   public static void back(Graphics2D g, PhoneOS os, String label, Color c) {
      g.setColor(c);
      g.setStroke(new BasicStroke(4.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.draw(PhoneOS.chevron(14.0F, 94.0F, 26.0F));
      String t = Lang.t(label);
      letters(g, t == label ? os.fonts.regular(22.0F) : smaller(g, os.fonts.regular(22.0F), t, 136.0F), c, t, 36.0F, 102.0F);
   }

   public static boolean backHit(float x, float y) {
      return x < 220.0F && y > 66.0F && y < 124.0F;
   }

   // ------------------------------------------------------------------ shapes

   private record Fade(int h, int top, int bottom) {
   }

   private static final int MOST_FADES = 12;
   private static final java.util.Map<Fade, java.awt.image.BufferedImage> FADES = new java.util.LinkedHashMap<>(16, 0.75F, true) {
      @Override
      protected boolean removeEldestEntry(java.util.Map.Entry<Fade, java.awt.image.BufferedImage> e) {
         return this.size() > MOST_FADES;
      }
   };

   /**
    * From one color at the top to another at the bottom, over the whole width of the screen. Java works a gradient out for
    * every dot each time; here it is one narrow strip that is kept, laid beside itself.
    */
   public static void fade(Graphics2D g, int y, int h, Color top, Color bottom) {
      java.awt.geom.AffineTransform t = g.getTransform();
      double k = t.getScaleY();
      if (t.getShearX() != 0.0 || t.getShearY() != 0.0 || k <= 0.0 || t.getScaleX() <= 0.0) {
         g.setPaint(new java.awt.GradientPaint(0.0F, y, top, 0.0F, y + h, bottom));
         g.fillRect(0, y, PhoneOS.W, h);
         return;
      }

      int y0 = (int)Math.round(t.getTranslateY() + y * k);
      int high = (int)Math.round(t.getTranslateY() + (y + h) * k) - y0;
      int x0 = (int)Math.floor(t.getTranslateX());
      int x1 = (int)Math.ceil(t.getTranslateX() + PhoneOS.W * t.getScaleX());
      if (high < 1 || x1 <= x0) {
         return;
      }

      java.awt.image.BufferedImage strip;
      synchronized (FADES) {
         strip = FADES.computeIfAbsent(new Fade(high, top.getRGB(), bottom.getRGB()), f -> {
            boolean full = top.getAlpha() == 255 && bottom.getAlpha() == 255;
            java.awt.image.BufferedImage to = new java.awt.image.BufferedImage(FADE_W, high, full ? java.awt.image.BufferedImage.TYPE_INT_RGB : java.awt.image.BufferedImage.TYPE_INT_ARGB_PRE);
            Graphics2D own = to.createGraphics();
            own.setPaint(new java.awt.GradientPaint(0.0F, 0.0F, top, 0.0F, high, bottom));
            own.fillRect(0, 0, FADE_W, high);
            own.dispose();
            return to;
         });
      }

      java.awt.Shape clip = g.getClip();
      g.clipRect(0, y, PhoneOS.W, h);
      g.setTransform(new java.awt.geom.AffineTransform());
      for (int x = x0; x < x1; x += FADE_W) {
         g.drawImage(strip, x, y0, null);
      }

      g.setTransform(t);
      g.setClip(clip);
   }

   private static final int FADE_W = 128;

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

      float rx = PhoneOS.W - INSET - 18.0F;
      Font left = os.fonts.regular(22.0F);
      Font end = left;
      String says = Lang.t(title);
      String is = value == null ? null : Lang.t(value);
      if (says != title || is != value) {
         // Both share the row: the one that needs less keeps its size.
         float room = rx - x - (chevron ? 22.0F : 0.0F) - (is == null ? 0.0F : 14.0F);
         float a = wide(g, left, says);
         float b = is == null ? 0.0F : wide(g, end, is);
         if (a + b > room) {
            left = smaller(g, left, says, Math.max(room - b, room * 0.62F));
            end = is == null ? end : smaller(g, end, is, Math.max(room - wide(g, left, says), room * 0.3F));
         }
      }

      letters(g, left, dark ? Color.WHITE : LABEL, says, x, y + ROW * 0.5F + 8.0F);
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
         letters(g, end, dark ? DARK_SECONDARY : SECONDARY, is, rx - wide(g, end, is), y + ROW * 0.5F + 8.0F);
      }

      if (separator) {
         g.setColor(dark ? new Color(84, 84, 88, 150) : SEPARATOR);
         g.fill(new java.awt.geom.Rectangle2D.Float(x, y + ROW - 1.0F, PhoneOS.W - INSET - x, 1.0F));
      }
   }

   /** Small grey caption above a group. */
   public static void caption(Graphics2D g, PhoneOS os, String text, float y, boolean dark) {
      String t = Lang.t(text).toUpperCase(Lang.locale());
      letters(g, smaller(g, os.fonts.regular(17.0F), t, PhoneOS.W - INSET * 2.0F - 24.0F), dark ? DARK_SECONDARY : SECONDARY, t, INSET + 18.0F, y);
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
         String t = Lang.t(labels[i]);
         Font f = smaller(g, os.fonts.semibold(13.5F), t, w - 6.0F);
         letters(g, f, c, t, cx - wide(g, f, t) * 0.5F, top + 66.0F);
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
      String t = Lang.t(label);
      Font f = smaller(g, os.fonts.regular(22.0F), t, r * 1.8F);
      letters(g, f, textColor, t, cx - wide(g, f, t) * 0.5F, cy + 8.0F);
   }

   /** How long something lasts, or how far it is: 3:07, or 1:02:09. */
   public static String clock(double seconds) {
      int s = (int)Math.max(0.0, seconds);
      return s >= 3600 ? String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format("%d:%02d", s / 60, s % 60);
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
