package dev.ossphone.convert;

import dev.ossphone.maths.Numbers;

/** How the converter writes its numbers. */
public final class Shown {
   private static final String UP = "⁰¹²³⁴⁵⁶⁷⁸⁹";

   private Shown() {
   }

   /** 1,234,567.9 and 1.5×10⁻⁹ */
   public static String number(double v) {
      return number(v, 9);
   }

   public static String number(double v, int digits) {
      String s = Numbers.write(v == 0.0 ? 0.0 : v, digits);
      int ten = s.indexOf("10^");
      if (ten >= 0) {
         StringBuilder b = new StringBuilder(s.substring(0, ten + 2));
         for (char c : s.substring(ten + 3).toCharArray()) {
            if (c == '−' || c == '-') {
               b.append('⁻');
            } else if (c >= '0' && c <= '9') {
               b.append(UP.charAt(c - '0'));
            }
         }

         return b.toString();
      }

      int dot = s.indexOf('.');
      String whole = dot < 0 ? s : s.substring(0, dot);
      return whole.replaceAll("(?<=\\d)(?=(\\d{3})+$)", ",") + (dot < 0 ? "" : s.substring(dot));
   }

   /** As it can be typed again: 1234567.9 */
   public static String plain(double v) {
      return Numbers.write(v == 0.0 ? 0.0 : v, 9);
   }

   /** Seconds as the two largest parts: 3 h 20 min */
   public static String time(double seconds) {
      if (!(seconds >= 1.0)) {
         return number(seconds * 1000.0) + " ms";
      } else if (seconds >= 86400.0 * 100000.0) {
         return number(seconds / 31556952.0) + " yr";
      }

      long all = Math.round(seconds);
      long[] size = {86400L, 3600L, 60L, 1L};
      String[] sign = {"d", "h", "min", "s"};
      for (int i = 0; i < 3; i++) {
         if (all >= size[i]) {
            long rest = all % size[i] / size[i + 1];
            return all / size[i] + " " + sign[i] + (rest > 0L ? " " + rest + " " + sign[i + 1] : "");
         }
      }

      return all + " s";
   }
}
