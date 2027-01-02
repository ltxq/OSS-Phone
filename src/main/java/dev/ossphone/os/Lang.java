package dev.ossphone.os;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.ossphone.OssPhone;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAccessor;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The languages of the menus. In the code everything is English; the functions that draw text (Ui) look it up here, in
 * assets/ossphone/menus/&lt;code&gt;.json: English on the left, the other language on the right. What is missing there
 * stays English.
 * <p>
 * What somebody wrote (messages, names, notes, titles of songs) must never be translated. So a text counts only if it is
 * the very object that stands in the code: the virtual machine keeps one of each, and what is read or typed is another
 * one, even with the same letters. Texts that are put together have a line with places in it: # is a number, {} is
 * something that stays as it is, {*} something that is looked up as well. Where such a line would be too easy to hit by
 * chance, the code uses {@link #f} instead; and where people's own words are drawn they don't count at all
 * ({@link #written}).
 */
public final class Lang {
   public static final String[] CODES = {"en", "th", "ru", "es", "pt", "de", "fr", "ja"};
   /** Everyone finds their own: these are never translated. */
   public static final String[] NAMES = {"English", "\u0e44\u0e17\u0e22", "\u0420\u0443\u0441\u0441\u043a\u0438\u0439", "Espa\u00f1ol", "Portugu\u00eas", "Deutsch", "Fran\u00e7ais", "\u65e5\u672c\u8a9e"};
   private static final int MOST = 4000;
   private static final Pattern WORD = Pattern.compile("[A-Za-z]{2}");

   private record Line(Pattern looks, String says, List<Boolean> translate) {
   }

   private record Table(String code, Locale locale, IdentityHashMap<String, String> exact, Map<String, String> byText, List<Line> lines, Map<String, String> made) {
   }

   private static volatile Table now;
   private static volatile String code = "en";
   private static volatile int changes;

   private Lang() {
   }

   /** chosen: one of CODES, or empty for the language of the game (such as "th_th"). Cheap enough for every tick. */
   public static void follow(String chosen, String game) {
      String to = chosen.isEmpty() ? nearest(game) : nearest(chosen);
      if (!to.equals(code)) {
         use(to);
      }
   }

   public static String nearest(String game) {
      String g = game == null ? "" : game.toLowerCase(Locale.ROOT);
      for (String c : CODES) {
         if (g.equals(c) || g.startsWith(c + "_")) {
            return c;
         }
      }

      return "en";
   }

   public static synchronized void use(String to) {
      Table t = null;
      if (!to.equals("en")) {
         try {
            t = read(to);
         } catch (Exception e) {
            OssPhone.LOGGER.warn("OSS Phone: the menus in {} can't be read: {}", to, e.toString());
         }
      }

      now = t;
      code = to;
      changes++;
   }

   private static Table read(String to) throws Exception {
      try (InputStream in = Lang.class.getResourceAsStream("/assets/ossphone/menus/" + to + ".json")) {
         JsonObject o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
         IdentityHashMap<String, String> exact = new IdentityHashMap<>();
         Map<String, String> byText = new HashMap<>();
         List<Line> lines = new ArrayList<>();
         for (String k : o.keySet()) {
            String v = o.get(k).getAsString();
            byText.put(k, v);
            if (k.contains("#") || k.contains("{")) {
               lines.add(line(k, v));
            } else {
               exact.put(k.intern(), v);
            }
         }

         return new Table(to, Locale.forLanguageTag(to), exact, byText, lines, new ConcurrentHashMap<>());
      }
   }

   private static final Pattern PLACE = Pattern.compile("#|\\{\\*?}");

   private static Line line(String english, String says) {
      StringBuilder b = new StringBuilder();
      List<Boolean> translate = new ArrayList<>();
      Matcher m = PLACE.matcher(english);
      int from = 0;
      while (m.find()) {
         b.append(Pattern.quote(english.substring(from, m.start())));
         b.append(m.group().equals("#") ? "([0-9][0-9.,:]*|[0-9])" : "(.+?)");
         translate.add(m.group().equals("{*}"));
         from = m.end();
      }

      b.append(Pattern.quote(english.substring(from)));
      return new Line(Pattern.compile(b.toString(), Pattern.DOTALL), says, translate);
   }

   /** Which language is on; and a number that is another one after every change, for what keeps finished pictures. */
   public static String code() {
      return code;
   }

   public static int changes() {
      return changes;
   }

   public static Locale locale() {
      Table t = now;
      return t == null ? Locale.ENGLISH : t.locale;
   }

   /** A text of the menus in the language of the player; anything else as it is, and then the very same object. */
   public static String t(String s) {
      Table t = now;
      if (t == null || s == null || s.isEmpty()) {
         return s;
      }

      String is = t.exact.get(s);
      if (is != null) {
         return WRITTEN.get() == Boolean.FALSE ? s : is;
      }

      if (s.length() > 200 || WRITTEN.get() != null) {
         return s;
      }

      String made = t.made.get(s);
      if (made == null) {
         made = WORD.matcher(s).find() ? put(t, s) : s;
         if (t.made.size() > MOST) {
            t.made.clear();
         }

         t.made.put(s, made);
      }

      return made.equals(s) ? s : made;
   }

   private static final ThreadLocal<Boolean> WRITTEN = new ThreadLocal<>();

   /** Draws something with words in it that somebody wrote: only what stands in the code is translated there. */
   public static void written(Runnable draw) {
      if (now == null || WRITTEN.get() != null) {
         draw.run();
         return;
      }

      WRITTEN.set(true);
      try {
         draw.run();
      } finally {
         WRITTEN.remove();
      }
   }

   /** Draws names that somebody gave, of songs for example: they stay as they are, also if a menu has the same word. */
   public static void names(Runnable draw) {
      Boolean was = WRITTEN.get();
      WRITTEN.set(Boolean.FALSE);
      try {
         draw.run();
      } finally {
         if (was == null) {
            WRITTEN.remove();
         } else {
            WRITTEN.set(was);
         }
      }
   }

   private static String put(Table t, String s) {
      for (Line l : t.lines) {
         Matcher m = l.looks.matcher(s);
         if (m.matches()) {
            String[] parts = new String[m.groupCount()];
            for (int i = 0; i < parts.length; i++) {
               String p = m.group(i + 1);
               parts[i] = l.translate.get(i) ? t.byText.getOrDefault(p, p) : p;
            }

            return fill(l.says, parts);
         }
      }

      return s;
   }

   /** Puts the parts where the places are, one after the other; {2} is the second one, wherever it stands. */
   private static String fill(String says, String... parts) {
      Matcher m = FILL.matcher(says);
      StringBuilder b = new StringBuilder();
      int next = 0;
      while (m.find()) {
         String at = m.group(1);
         int i = at == null ? next++ : Integer.parseInt(at) - 1;
         m.appendReplacement(b, Matcher.quoteReplacement(i < parts.length ? parts[i] : ""));
      }

      return m.appendTail(b).toString();
   }

   private static final Pattern FILL = Pattern.compile("#|\\{(?:\\*|([1-9]))?}");

   /** A text with places ({}) for what stands in it, by its English words. */
   public static String f(String english, Object... parts) {
      Table t = now;
      String[] all = new String[parts.length];
      for (int i = 0; i < all.length; i++) {
         all[i] = String.valueOf(parts[i]);
      }

      return fill(t == null ? english : t.byText.getOrDefault(english, english), all);
   }

   /** For an English word that means two things: what the list calls this one, such as "Clear (list)". */
   public static String of(String english, String name) {
      Table t = now;
      return t == null ? english : t.byText.getOrDefault(name, english);
   }

   /** For what comes from a file or from the game and is known not to be somebody's words. */
   public static String known(String s) {
      Table t = now;
      return t == null || s == null ? s : t.byText.getOrDefault(s, s);
   }

   /** Do these letters stand in the English text, or in the one that is shown? For searching. Both in lower case. */
   public static String search(String s) {
      String t = known(s);
      return (t.equals(s) ? s : t + " " + s).toLowerCase(Locale.ROOT);
   }

   /** The first letter of a day; 0 is Sunday. */
   public static String letter(int day) {
      return code.equals("en") ? String.valueOf("SMTWTFS".charAt(day)) : java.time.DayOfWeek.of(day == 0 ? 7 : day).getDisplayName(java.time.format.TextStyle.NARROW_STANDALONE, locale());
   }

   /** Dates, the way each language puts them; written as for English. */
   public static final class Dates {
      private final String english;
      private volatile String for_;
      private volatile DateTimeFormatter is;

      public Dates(String english) {
         this.english = english;
      }

      public String format(TemporalAccessor at) {
         String c = code;
         DateTimeFormatter f = this.is;
         if (f == null || !c.equals(this.for_)) {
            this.is = f = DateTimeFormatter.ofPattern(pattern(this.english, c), locale());
            this.for_ = c;
         }

         String s = f.format(at);
         // Several languages write months and days small; here they mostly stand alone or first.
         return s.isEmpty() || !Character.isLowerCase(s.charAt(0)) ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
      }

      static String pattern(String p, String code) {
         if (code.equals("en")) {
            return p;
         }

         if (code.equals("ja")) {
            return switch (p) {
               case "EEEE d MMMM", "EEEE, MMMM d" -> "M\u6708d\u65e5 EEEE";
               case "EEEE d MMMM yyyy" -> "yyyy\u5e74M\u6708d\u65e5 EEEE";
               case "d MMMM yyyy" -> "yyyy\u5e74M\u6708d\u65e5";
               case "d MMMM yyyy  HH:mm", "d MMMM yyyy 'at' HH:mm" -> "yyyy\u5e74M\u6708d\u65e5 HH:mm";
               case "d MMM 'at' HH:mm" -> "M\u6708d\u65e5 HH:mm";
               case "EEE d MMM yyyy" -> "yyyy\u5e74M\u6708d\u65e5 (EEE)";
               case "MMMM yyyy" -> "yyyy\u5e74M\u6708";
               case "d MMM", "d MMMM" -> "M\u6708d\u65e5";
               default -> p.replace("MMMM", "LLLL");
            };
         }

         p = p.equals("EEEE, MMMM d") ? "EEEE d MMMM" : p.replace(" 'at'", "");
         if (!p.contains("d")) {
            p = p.replace("MMMM", "LLLL");
         }

         return switch (code) {
            case "es", "pt" -> p.replace("d MMMM", "d 'de' MMMM");
            case "de" -> p.replace("d MMM", "d. MMM");
            default -> p;
         };
      }
   }
}
