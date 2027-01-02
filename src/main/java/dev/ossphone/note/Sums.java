package dev.ossphone.note;

import dev.ossphone.maths.Formula;
import dev.ossphone.maths.Numbers;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Works out what stands before a "=" in a note. */
final class Sums {
   private static final Pattern SUM = Pattern.compile("[-\u2212(]*\\d[\\d\\s+\\-*/\u00d7\u00f7\u2212^().,x]*$");

   private Sums() {
   }

   /** The result of the sum at the end of this, or null if there is none. */
   static String after(String before) {
      Matcher m = SUM.matcher(before);
      int from = 0;
      while (m.find(from)) {
         // "64x3" is how players write it.
         String s = m.group().strip().replace(",", "").replaceAll("(?<=[\\d)\\s])x(?=[\\d(\\s])", "*").replace('\u2212', '-');
         if (s.matches(".*\\d.*") && s.matches(".*[\\d)]\\s*[-+*/\u00d7\u00f7^(].*\\d.*")) {
            try {
               Formula.Part p = Formula.read(s, 0.0);
               double v = Formula.hasX(p) ? Double.NaN : Formula.at(p, 0.0, true);
               return Double.isFinite(v) ? Numbers.write(v, 10) : null;
            } catch (Formula.Wrong e) {
               // Perhaps without the words' own numbers in front: "2 chests 64*27".
            }
         }

         from = m.start() + 1;
      }

      return null;
   }
}
