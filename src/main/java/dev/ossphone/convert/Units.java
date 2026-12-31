package dev.ossphone.convert;

import dev.ossphone.os.Lang;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What can be converted into what: the table in assets/ossphone/convert/units.txt, and the reading of "5 ft to cm". */
public final class Units {
   private enum How {
      TIMES, INVERSE, LEVEL, SQUARE
   }

   /** One unit; its base value is what all units of the same kind share. */
   public static final class Unit {
      public final String name;
      public final String sign;
      private final How how;
      private final double a;
      private final double b;
      private final List<String> also;

      private Unit(String name, String sign, How how, double a, double b, List<String> also) {
         this.name = name;
         this.sign = sign;
         this.how = how;
         this.a = a;
         this.b = b;
         this.also = also;
      }

      /** Its name in the player's language; the rare ones are known by their English name only. */
      public String label() {
         return names().getOrDefault(this.name, this.name);
      }

      double base(double v) {
         return switch (this.how) {
            case TIMES -> v * this.a + this.b;
            case INVERSE -> this.a / v;
            case LEVEL -> this.b * Math.pow(10.0, v / this.a);
            case SQUARE -> v < 0.0 ? Double.NaN : v * v;
         };
      }

      double of(double base) {
         return switch (this.how) {
            case TIMES -> (base - this.b) / this.a;
            case INVERSE -> this.a / base;
            case LEVEL -> base < 0.0 ? Double.NaN : this.a * Math.log10(base / this.b);
            case SQUARE -> Math.sqrt(base);
         };
      }

      private boolean plain() {
         return this.how == How.TIMES && this.b == 0.0;
      }

      /** For searching: its names in English and in the player's language. */
      private String words() {
         return this.name.toLowerCase(Locale.ROOT) + " " + this.label().toLowerCase(Locale.ROOT) + " " + String.join(" ", this.also) + " " + this.sign.toLowerCase(Locale.ROOT);
      }

      /** How well these letters name it: 4 its sign, 3 its sign in other letters, 2 another name, 1 its whole name, 0 not at all. */
      private int named(String s) {
         if (s.equals(this.sign)) {
            return 4;
         }

         String low = s.toLowerCase(Locale.ROOT);
         if (low.equals(this.sign.toLowerCase(Locale.ROOT))) {
            return 3;
         } else if (this.also.contains(low)) {
            return 2;
         }

         String own = this.label().toLowerCase(Locale.ROOT);
         String english = this.name.toLowerCase(Locale.ROOT);
         return low.equals(own) || low.equals(english) || low.length() > 2 && (low + "s").equals(english) ? 1 : 0;
      }
   }

   public record Kind(String name, String group, List<Unit> units) {
      public Unit unit(String sign) {
         for (Unit u : this.units) {
            if (u.sign.equals(sign)) {
               return u;
            }
         }

         return null;
      }

      public boolean matches(String words) {
         String all = Lang.search(this.name);
         for (Unit u : this.units) {
            all += " " + u.words();
         }

         for (String w : words.toLowerCase(Locale.ROOT).strip().split("\\s+")) {
            if (!all.contains(w)) {
               return false;
            }
         }

         return true;
      }
   }

   /** "5 ft to cm": {@code to} is null if it was not said. */
   public record Asked(Kind kind, double value, Unit from, Unit to) {
   }

   public static final List<Kind> ALL = load();

   private Units() {
   }

   public static double convert(double v, Unit from, Unit to) {
      if (from == to) {
         return v;
      } else if (from.plain() && to.plain()) {
         // One rounding less: 1 ft is 12 in, and not 12.000000000000002.
         return v * from.a / to.a;
      }

      return to.of(from.base(v));
   }

   public static Kind kind(String name) {
      for (Kind k : ALL) {
         if (k.name.equals(name)) {
            return k;
         }
      }

      return null;
   }

   public static boolean matches(Unit u, String words) {
      String all = u.words();
      for (String w : words.toLowerCase(Locale.ROOT).strip().split("\\s+")) {
         if (!all.contains(w)) {
            return false;
         }
      }

      return true;
   }

   // ------------------------------------------------------------ the table

   private static List<Kind> load() {
      List<Kind> all = new ArrayList<>();
      String text;
      try (InputStream in = Units.class.getResourceAsStream("/assets/ossphone/convert/units.txt")) {
         text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
      } catch (IOException e) {
         throw new IllegalStateException(e);
      }

      String group = "";
      List<Unit> units = List.of();
      for (String line : text.split("\\R")) {
         if (line.isBlank() || line.startsWith("#")) {
            continue;
         } else if (line.startsWith("== ")) {
            // The menus know their texts by the very same object.
            group = line.substring(3).strip().intern();
         } else if (line.startsWith("= ")) {
            units = new ArrayList<>();
            all.add(new Kind(line.substring(2).strip().intern(), group, units));
         } else {
            String[] p = line.split("\\|", -1);
            units.add(unit(p[0], p[1], p[2].strip(), p[3].isBlank() ? List.of() : List.of(p[3].strip().split(" "))));
         }
      }

      return List.copyOf(all);
   }

   private static String language;
   private static Map<String, String> names = Map.of();

   private static synchronized Map<String, String> names() {
      String now = Lang.code();
      if (!now.equals(language)) {
         language = now;
         names = new HashMap<>();
         try (InputStream in = Units.class.getResourceAsStream("/assets/ossphone/convert/names_" + now + ".txt")) {
            for (String line : in == null ? new String[0] : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\\R")) {
               int at = line.indexOf('|');
               if (at > 0) {
                  names.put(line.substring(0, at), line.substring(at + 1).strip());
               }
            }
         } catch (IOException e) {
            // In English, then.
         }
      }

      return names;
   }

   private static Unit unit(String name, String sign, String how, List<String> also) {
      if (how.equals("sq")) {
         return new Unit(name, sign, How.SQUARE, 1.0, 0.0, also);
      } else if (how.startsWith("inv ")) {
         return new Unit(name, sign, How.INVERSE, number(how.substring(4)), 0.0, also);
      } else if (how.startsWith("log ")) {
         String[] p = how.split(" ");
         return new Unit(name, sign, How.LEVEL, number(p[1]), number(p[2]), also);
      }

      String[] p = how.split(" \\+ ");
      return new Unit(name, sign, How.TIMES, number(p[0]), p.length > 1 ? number(p[1]) : 0.0, also);
   }

   /** Numbers with * and /, from left to right. */
   private static double number(String s) {
      double v = 1.0;
      char op = '*';
      int from = 0;
      for (int i = 0; i <= s.length(); i++) {
         if (i == s.length() || s.charAt(i) == '*' || s.charAt(i) == '/') {
            double n = Double.parseDouble(s.substring(from, i).strip());
            v = op == '*' ? v * n : v / n;
            op = i < s.length() ? s.charAt(i) : op;
            from = i + 1;
         }
      }

      return v;
   }

   // ------------------------------------------------------------ reading what was asked

   private static final Pattern ASKED = Pattern.compile("([-−+]?(?:\\d[\\d,]*\\.?\\d*|\\.\\d+)(?:[eE][-+]?\\d{1,3}|\\s*[x×*]\\s*10\\^[-−]?\\d{1,3})?)\\s*(\\S.*)");
   private static final Pattern INTO = Pattern.compile("\\s+(?:to|in|into|as|เป็น|=|->|→)\\s+|\\s*(?:=|->|→|เป็น)\\s*");

   /** A number as people write it, or NaN. */
   public static double value(String s) {
      String n = s.replace(",", "").replace('−', '-').replaceAll("\\s*[x×*]\\s*10\\^", "e").strip();
      try {
         return n.matches("[-+]?(\\d+\\.?\\d*|\\.\\d+)([eE][-+]?\\d+)?") ? Double.parseDouble(n) : Double.NaN;
      } catch (NumberFormatException e) {
         return Double.NaN;
      }
   }

   /** What such a text asks for, or null. */
   public static Asked read(String text) {
      Matcher m = ASKED.matcher(text.strip());
      if (!m.matches()) {
         return null;
      }

      double v = value(m.group(1));
      if (Double.isNaN(v)) {
         return null;
      }

      String rest = m.group(2).strip();
      Matcher into = INTO.matcher(rest);
      while (into.find()) {
         if (into.start() > 0 && into.end() < rest.length()) {
            Asked a = find(v, rest.substring(0, into.start()).strip(), rest.substring(into.end()).strip());
            if (a != null) {
               return a;
            }
         }
      }

      Asked whole = find(v, rest, null);
      if (whole != null) {
         return whole;
      }

      // "5 ft cm"
      for (int i = rest.indexOf(' '); i > 0; i = rest.indexOf(' ', i + 1)) {
         Asked a = find(v, rest.substring(0, i).strip(), rest.substring(i + 1).strip());
         if (a != null) {
            return a;
         }
      }

      return null;
   }

   /** Some signs mean several things: the kind that has both counts, and the first one of the table. */
   private static Asked find(double v, String from, String to) {
      if (to == null && from.matches("[cCfF]")) {
         // Nobody who asks for 30 C alone means coulombs.
         from = "°" + from;
      }

      Asked best = null;
      int most = 0;
      for (Kind k : ALL) {
         for (Unit a : k.units) {
            int one = a.named(from);
            if (one == 0) {
               continue;
            } else if (to == null) {
               if (one > most) {
                  most = one;
                  best = new Asked(k, v, a, null);
               }

               continue;
            }

            for (Unit b : k.units) {
               int two = b.named(to);
               if (two > 0 && a != b && one + two > most) {
                  most = one + two;
                  best = new Asked(k, v, a, b);
               }
            }
         }
      }

      return best;
   }
}
