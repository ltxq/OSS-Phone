package dev.ossphone.os;

import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.font.FontRenderContext;
import java.awt.font.TextAttribute;
import java.awt.font.TextLayout;
import java.awt.geom.AffineTransform;
import java.awt.geom.PathIterator;
import java.text.AttributedString;
import java.text.Bidi;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Finds a font for the letters that the phone's own font lacks, for every language: a good one of the computer first, then any
 * of the computer that has the letter, then the game's own letters ({@link PixelFont}), which are there on every computer. With
 * Minecraft's letters chosen, those come first where single dots do for the script.
 */
final class Letters {
   /** Text that is written with one font. */
   record Part(String text, Font font) {
   }

   private record Key(Font font, String text, int made) {
   }

   private static final String[] JAPANESE = {"Yu Gothic UI", "Yu Gothic", "Meiryo UI", "Meiryo", "MS UI Gothic", "Hiragino Sans", "Hiragino Kaku Gothic ProN", "Noto Sans CJK JP", "Noto Sans JP", "IPAGothic", "TakaoPGothic"};
   private static final String[] CHINESE = {"Microsoft YaHei UI", "Microsoft YaHei", "PingFang SC", "Hiragino Sans GB", "Heiti SC", "Noto Sans CJK SC", "Noto Sans SC", "Source Han Sans SC", "WenQuanYi Micro Hei", "Microsoft JhengHei UI", "PingFang TC", "Noto Sans CJK TC", "SimSun-ExtB"};
   private static final String[] KOREAN = {"Malgun Gothic", "Apple SD Gothic Neo", "AppleGothic", "Noto Sans CJK KR", "Noto Sans KR", "NanumGothic"};
   private static final String[] OTHERS = {"Segoe UI", "Nirmala UI", "Leelawadee UI", "Ebrima", "Gadugi", "Myanmar Text", "Microsoft Himalaya", "Mongolian Baiti", "Segoe UI Symbol", "Segoe UI Historic", "Helvetica Neue", "Kohinoor Devanagari", "Kohinoor Bangla", "Kohinoor Telugu", "Tamil Sangam MN", "Myanmar Sangam MN", "Khmer Sangam MN", "Kefa", "Kailasa", "Apple Symbols", "Arial Unicode MS", "Noto Sans", "DejaVu Sans"};

   /** The fonts by name; empty if the computer does not have it. */
   private static final Map<String, Optional<Font>> FONTS = new HashMap<>();
   private static final Map<Font, Map<Integer, Boolean>> HAS = new HashMap<>();
   private static final Map<Integer, Optional<Font>> ANY = new HashMap<>();
   private static List<Font> all;
   /** What was written lately: the same words are painted again with every picture. */
   private static final Map<Key, List<Part>> KNOWN = new LinkedHashMap<>(256, 0.75F, true) {
      @Override
      protected boolean removeEldestEntry(Map.Entry<Key, List<Part>> eldest) {
         return this.size() > 800;
      }
   };

   private Letters() {
   }

   /** The text in pieces with a font for each, or null if the font has all of it. */
   static List<Part> parts(Font f, String s) {
      boolean thai = thai(s) && !own(f) && kanit() != null;
      if (!thai && f.canDisplayUpTo(s) == -1) {
         return null;
      }

      synchronized (Letters.class) {
         Key key = new Key(f, s, PixelFont.more());
         List<Part> known = KNOWN.get(key);
         if (known == null) {
            known = split(f, s);
            KNOWN.put(key, known);
         }

         return known;
      }
   }

   private static List<Part> split(Font f, String s) {
      List<Part> out = new ArrayList<>();
      Font east = east(f, s);
      Font thai = thai(s) && !own(f) && kanit() != null ? sized(kanit(), bold(f), f.getSize2D() * THAI) : null;
      Font now = f;
      int from = 0;
      for (int i = 0; i < s.length(); ) {
         int c = s.codePointAt(i);
         Font next;
         if (i > 0 && joins(c)) {
            // A mark belongs to its letter.
            next = now;
         } else if (thai != null && thai(c)) {
            next = thai;
         } else if (f.canDisplay(c) || blank(c)) {
            next = f;
         } else if (now != f && has(now, c)) {
            next = now;
         } else {
            next = find(f, east, c);
         }

         if (next != now) {
            if (i > from) {
               out.add(new Part(s.substring(from, i), now));
            }

            from = i;
            now = next;
         }

         i += Character.charCount(c);
      }

      out.add(new Part(s.substring(from), now));
      if (f.isTransformed()) {
         // Slanted letters are so in every script.
         out.replaceAll(p -> p.font == f ? p : new Part(p.text, p.font.deriveFont(f.getTransform())));
      }

      return List.copyOf(out);
   }

   // ------------------------------------------------------------ Thai

   /** Beside the phone's letters the Thai ones look as large as those at a little less than their size. */
   private static final float THAI = 0.96F;
   private static Optional<Font> kanit;

   private static boolean thai(int c) {
      return c > 0xE00 && c < 0xE7F;
   }

   private static boolean thai(String s) {
      for (int i = 0; i < s.length(); i++) {
         if (thai(s.charAt(i))) {
            return true;
         }
      }

      return false;
   }

   /** Dots stay dots, and a font that was chosen for its Thai letters stays too. */
   private static boolean own(Font f) {
      return PixelFont.is(f) || f.getFamily(Locale.ENGLISH).startsWith("Kanit");
   }

   private static boolean bold(Font f) {
      return f.isBold() || f.getFontName(Locale.ENGLISH).contains("old");
   }

   /** Comes with the phone, for Thai on every computer: those of Windows put the marks too far to the right in Java. */
   private static synchronized Font kanit() {
      if (kanit == null) {
         try (java.io.InputStream in = Letters.class.getResourceAsStream("/assets/ossphone/niamania/kanit.ttf")) {
            kanit = in == null ? Optional.empty() : Optional.of(Font.createFont(Font.TRUETYPE_FONT, in));
         } catch (java.io.IOException | java.awt.FontFormatException | RuntimeException e) {
            kanit = Optional.empty();
         }
      }

      return kanit.orElse(null);
   }

   private static boolean joins(int c) {
      int t = Character.getType(c);
      return t == Character.NON_SPACING_MARK || t == Character.COMBINING_SPACING_MARK || t == Character.ENCLOSING_MARK || t == Character.FORMAT;
   }

   private static boolean blank(int c) {
      return Character.isWhitespace(c) || Character.isISOControl(c) || Character.getType(c) == Character.FORMAT;
   }

   private static boolean eastern(int c) {
      Character.UnicodeScript s = Character.UnicodeScript.of(c);
      return s == Character.UnicodeScript.HAN || s == Character.UnicodeScript.HIRAGANA || s == Character.UnicodeScript.KATAKANA || s == Character.UnicodeScript.HANGUL || s == Character.UnicodeScript.BOPOMOFO || c >= 0x3000 && c < 0x3040 || c >= 0xFF00 && c < 0xFFF0;
   }

   /** One font for all Chinese, Japanese and Korean letters of the text, so that a word does not mix two; null if none has all. */
   private static Font east(Font f, String s) {
      int[] need = s.codePoints().filter(c -> eastern(c) && !blank(c) && !f.canDisplay(c)).distinct().toArray();
      if (need.length == 0) {
         return null;
      }

      for (String[] names : order(s)) {
         for (String name : names) {
            Font x = named(name);
            if (x != null && Arrays.stream(need).allMatch(c -> has(x, c))) {
               return x;
            }
         }
      }

      return null;
   }

   private static String[][] order(String s) {
      boolean kana = s.codePoints().anyMatch(c -> c >= 0x3040 && c < 0x3100);
      String home = Locale.getDefault().getLanguage();
      if (!kana && home.equals("zh")) {
         return new String[][]{CHINESE, JAPANESE, KOREAN};
      }

      return !kana && home.equals("ko") ? new String[][]{KOREAN, JAPANESE, CHINESE} : new String[][]{JAPANESE, CHINESE, KOREAN};
   }

   private static Font find(Font f, Font east, int c) {
      boolean dots = PixelFont.is(f);
      boolean bold = bold(f);
      if (dots && !shaped(c)) {
         Font p = PixelFont.more(c, bold);
         if (p != null) {
            return p.deriveFont(f.getSize2D());
         }
      }

      Font x = east != null && eastern(c) ? east : system(c);
      if (x != null) {
         return sized(x, bold, f.getSize2D());
      }

      Font p = PixelFont.more(c, bold);
      return p == null ? f : p.deriveFont(PixelFont.size(f.getSize2D()));
   }

   /** Scripts whose letters change with their neighbors or run from right to left: single pictures of them are hard to read. */
   private static boolean shaped(int c) {
      return c >= 0x590 && c < 0xE00 || c >= 0xE80 && c < 0x10A0 || c >= 0x1700 && c < 0x18B0 || c >= 0x1900 && c < 0x1C80 || c >= 0xA800 && c < 0xAC00 || c >= 0xFB1D && c < 0xFE00 || c >= 0xFE70 && c < 0xFF00;
   }

   private static Font sized(Font x, boolean bold, float size) {
      return x.deriveFont(bold ? Font.BOLD : Font.PLAIN, size);
   }

   private static Font system(int c) {
      return ANY.computeIfAbsent(c, k -> Optional.ofNullable(look(k))).orElse(null);
   }

   private static Font look(int c) {
      Font thai = PhoneOS.FONTS.system().thai(12.0F);
      if (has(thai, c)) {
         return thai;
      }

      List<String[]> names = new ArrayList<>(List.<String[]>of(OTHERS));
      List<String[]> east = List.of(order(""));
      if (eastern(c)) {
         names.addAll(0, east);
      } else {
         names.addAll(east);
      }

      for (String[] some : names) {
         for (String name : some) {
            Font x = named(name);
            if (x != null && has(x, c)) {
               return x;
            }
         }
      }

      if (all == null) {
         try {
            all = new ArrayList<>(List.of(java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getAllFonts()));
            // Plain ones first, and those that are made for every language.
            all.sort(java.util.Comparator.comparingInt(x -> (x.getFamily(Locale.ENGLISH).startsWith("Noto Sans") ? 0 : 2) + (x.getFontName(Locale.ENGLISH).matches(".*(Bold|Italic|Light|Thin|Black).*") ? 1 : 0)));
         } catch (RuntimeException | LinkageError e) {
            all = List.of();
         }
      }

      for (Font x : all) {
         if (has(x, c)) {
            return x;
         }
      }

      Font last = new Font(Font.SANS_SERIF, Font.PLAIN, 12);
      return has(last, c) ? last : null;
   }

   private static Font named(String name) {
      return FONTS.computeIfAbsent(name, n -> {
         try {
            // Java gives another font for a name that it does not know.
            Font x = new Font(n, Font.PLAIN, 12);
            return x.getFamily(Locale.ENGLISH).equalsIgnoreCase(n) ? Optional.of(x) : Optional.empty();
         } catch (RuntimeException | LinkageError e) {
            return Optional.empty();
         }
      }).orElse(null);
   }

   /** The font really has a picture for it: some say so and draw the empty box. */
   private static boolean has(Font x, int c) {
      if (!x.canDisplay(c)) {
         return false;
      }

      return HAS.computeIfAbsent(x.getSize2D() == 12.0F && !x.isBold() ? x : x.deriveFont(Font.PLAIN, 12.0F), k -> new HashMap<>()).computeIfAbsent(c, k -> {
         try {
            double[] drawn = trace(x, Character.toString(c));
            return drawn.length > 0 && !Arrays.equals(drawn, trace(x, "\u0378"));
         } catch (RuntimeException | LinkageError e) {
            return false;
         }
      });
   }

   private static double[] trace(Font x, String s) {
      PathIterator it = x.createGlyphVector(new FontRenderContext(new AffineTransform(), true, true), s).getOutline().getPathIterator(null);
      double[] out = new double[256];
      double[] at = new double[6];
      int n = 0;
      for (; !it.isDone() && n + 6 <= out.length; it.next()) {
         Arrays.fill(at, 0.0);
         it.currentSegment(at);
         System.arraycopy(at, 0, out, n, 6);
         n += 6;
      }

      return Arrays.copyOf(out, n);
   }

   // ------------------------------------------------------------------ writing

   private static boolean turns(String s) {
      return Bidi.requiresBidi(s.toCharArray(), 0, s.length());
   }

   /** Text of several fonts with words from right to left has to be put in order as a whole. */
   private static TextLayout layout(Graphics2D g, List<Part> parts) {
      StringBuilder s = new StringBuilder();
      parts.forEach(p -> s.append(p.text));
      AttributedString a = new AttributedString(s.toString());
      int at = 0;
      for (Part p : parts) {
         a.addAttribute(TextAttribute.FONT, p.font, at, at + p.text.length());
         at += p.text.length();
      }

      return new TextLayout(a.getIterator(), g.getFontRenderContext());
   }

   static float width(Graphics2D g, List<Part> parts, String s) {
      if (turns(s)) {
         return layout(g, parts).getAdvance();
      }

      float w = 0.0F;
      for (Part p : parts) {
         w += g.getFontMetrics(p.font).stringWidth(p.text);
      }

      return w;
   }

   static void draw(Graphics2D g, List<Part> parts, String s, float x, float y) {
      if (turns(s)) {
         layout(g, parts).draw(g, x, y);
         return;
      }

      for (Part p : parts) {
         g.setFont(p.font);
         g.drawString(p.text, x, y);
         x += g.getFontMetrics().stringWidth(p.text);
      }
   }
}
