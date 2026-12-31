package dev.ossphone.maths;

import dev.ossphone.maths.Formula.Part;
import java.util.List;

/** The scientific calculator's sums: precedence, derivatives, integrals, limits and roots against known answers. */
public final class MathsChecks {
   private static boolean bad;

   private static void check(String what, boolean ok) {
      System.out.println((ok ? "PASS " : "FAIL ") + what);
      bad |= !ok;
   }

   private static boolean same(double a, double b) {
      return Double.isNaN(a) ? Double.isNaN(b) : a == b || Math.abs(a - b) <= 1.0E-9 * (1.0 + Math.abs(b));
   }

   private static void value(String s, boolean degrees, double want) {
      double v = Formula.at(Formula.read(s, 7.0), Double.NaN, degrees);
      check((s.length() > 40 ? s.substring(0, 40) + "..." : s) + " = " + Numbers.plain(v), same(v, want));
   }

   private static void wrong(String s) {
      boolean ok = false;
      try {
         Formula.read(s, 0.0);
      } catch (Formula.Wrong e) {
         ok = true;
      }

      check("\"" + (s.length() > 20 ? s.substring(0, 20) + "..." : s) + "\" is not a formula", ok);
   }

   private static void derive(String s) {
      Part f = Formula.read(s, 0.0);
      Part d = Formula.derive(f);
      String text = Formula.write(d);
      Part again = Formula.read(text, 0.0);
      int seen = 0;
      boolean ok = true;
      for (double x : new double[]{0.31, 0.77, 1.43, 2.9, -0.6, -1.9}) {
         double h = 1.0E-4;
         double n = (8.0 * (Formula.at(f, x + h, false) - Formula.at(f, x - h, false)) - Formula.at(f, x + 2 * h, false) + Formula.at(f, x - 2 * h, false)) / (12.0 * h);
         double v = Formula.at(again, x, false);
         if (Double.isFinite(n) && Double.isFinite(v)) {
            seen++;
            ok &= Math.abs(n - v) < 1.0E-5 * (1.0 + Math.abs(n));
         }
      }

      check("d/dx " + s + " = " + text, ok && seen >= 2);
   }

   private static void integral(String s, boolean known) {
      Part i = Formula.integrate(Formula.read(s, 0.0));
      boolean ok = i != null == known;
      if (i != null) {
         Part f = Formula.read(s, 0.0);
         Part again = Formula.read(Formula.write(i), 0.0);
         ok &= same(Calculus.area(f, 0.2, 0.9), Formula.at(again, 0.9, false) - Formula.at(again, 0.2, false));
      }

      check("∫ " + s + " = " + (i == null ? "none" : Formula.write(i)), ok);
   }

   private static double bound(String s) {
      return Formula.at(Formula.read(s, 0.0), Double.NaN, false);
   }

   private static void area(String s, String a, String b, double want) {
      double v = Calculus.area(Formula.read(s, 0.0), bound(a), bound(b));
      check("∫ " + s + " from " + a + " to " + b + " = " + v, same(v, want));
   }

   private static void limit(String s, String a, double left, double right) {
      Calculus.Limit l = Calculus.limit(Formula.read(s, 0.0), bound(a));
      check("lim " + s + ", x → " + a + ": " + l, Math.abs(l.left() - left) < 1.0E-6 || same(l.left(), left) ? Math.abs(l.right() - right) < 1.0E-6 || same(l.right(), right) : false);
   }

   private static void roots(String s, double... want) {
      List<Double> r = Calculus.roots(Formula.read(s, 0.0), 6);
      boolean ok = r.size() == want.length;
      for (int i = 0; ok && i < want.length; i++) {
         ok = Math.abs(r.get(i) - want[i]) < 1.0E-7 * (1.0 + Math.abs(want[i]));
      }

      check(s + " = 0: " + r, ok);
   }

   public static void main(String[] args) {
      double inf = Double.POSITIVE_INFINITY;
      double nan = Double.NaN;
      value("2+3×4", false, 14);
      value("−2^2", false, -4);
      value("(−2)^2", false, 4);
      value("2^3^2", false, 512);
      value("2^−1", false, 0.5);
      value("2(3+4)", false, 14);
      value("49÷49×3", false, 3);
      value("8÷2÷2", false, 2);
      value("50%", false, 0.5);
      value("200×15%", false, 30);
      value("5!", false, 120);
      value("3!^2", false, 36);
      value("sin(30)", true, 0.5);
      value("tan(90)", true, nan > 0 ? 0 : Formula.at(Formula.read("1÷0", 0), 0, false));
      value("sin(π)", false, 0);
      value("asin(1)", true, 90);
      value("√(2)^2", false, 2);
      value("√16", false, 4);
      value("∛(−27)", false, -3);
      value("log(1000)+ln(e^2)", false, 5);
      value("2π", false, 2 * Math.PI);
      value("Ans+1", false, 8);
      value("((1+2)×3", false, 9);
      value("cos(0)^2+√(9)^2", false, 10);
      value("0÷0", false, nan);
      value("1+".repeat(400) + "1", false, 401);
      value("√(−1)", false, nan);
      value("(−1)!", false, nan);
      value("171!", false, nan);
      value("0.1+0.2", false, 0.3);
      for (String s : new String[]{"", "2+", "×3", "2..5", "sin", "2)", "a+1", "^2", "(".repeat(5000), "−".repeat(5000), "√".repeat(5000)}) {
         wrong(s);
      }

      check("0.1+0.2 is written 0.3", Numbers.plain(0.1 + 0.2).equals("0.3"));
      check("large: " + Numbers.plain(123456789.0 * 987654321.0), Numbers.plain(123456789.0 * 987654321.0).equals("1.21932631113×10^17"));
      check("small: " + Numbers.plain(1.5E-9), Numbers.plain(1.5E-9).equals("1.5×10^(−9)"));
      check("a thousand million million: " + Numbers.plain(-1.0E20), Numbers.plain(-1.0E20).equals("−10^20"));
      check("known ones: " + Numbers.exact(1.0 / 3.0) + ", " + Numbers.exact(-Math.PI / 4) + ", " + Numbers.exact(Math.sqrt(2) / 2) + ", " + Numbers.exact(0.25) + ", " + Numbers.exact(0.123456), "1÷3".equals(Numbers.exact(1.0 / 3.0)) && "−π÷4".equals(Numbers.exact(-Math.PI / 4)) && "√(2)÷2".equals(Numbers.exact(Math.sqrt(2) / 2)) && Numbers.exact(0.25) == null && Numbers.exact(0.123456) == null);
      for (String s : new String[]{"x^3+2x^2−5x+1", "x^2×sin(x)", "sin(x^2)", "e^(2x)", "e^(−x^2÷2)", "ln(x)", "ln(x^2+1)", "log(x)", "√(x)", "1÷x", "1÷(3x+1)^2", "x^x", "2^x", "tan(x)", "sin(x)÷x", "asin(x)", "acos(x÷2)", "atan(3x)", "sinh(x)+cosh(2x)+tanh(x)", "abs(x−1)", "∛(x)", "(x+1)(x−2)÷(x^2+4)", "cos(x)^3", "√(1−x^2)", "x^(2÷3)", "e^x×ln(x)", "π×x^2", "5"}) {
         derive(s);
      }

      check("tidy: " + Formula.write(Formula.derive(Formula.read("x^3", 0))), Formula.write(Formula.derive(Formula.read("x^3", 0))).equals("3x^2"));
      check("tidy: " + Formula.write(Formula.tidy(Formula.read("x+x+2−2+0×x^2", 0))), Formula.write(Formula.tidy(Formula.read("x+x+2−2+0×x^2", 0))).equals("2x"));
      check("no derivative of x!", Formula.derive(Formula.read("x!", 0)) == null);
      for (String s : new String[]{"x^2", "3x^2+2x+1", "5", "1÷x", "√(x)", "sin(3x+1)", "e^(−2x)", "2^x", "x×e^x", "x^3×e^(2x)", "x^2×sin(x)", "ln(x)", "x^2×ln(x)", "x×e^(x^2)", "2x÷(x^2+1)", "1÷(1+x^2)", "1÷(9+4x^2)", "1÷√(1−x^2)", "sin(x)^2", "cos(x)^2", "tan(x)", "sin(x)×cos(x)", "ln(x)÷x", "(x+1)(x−2)", "(x^2+1)^2", "(2x+1)^5", "1÷cos(x)^2", "atan(x)", "∛(x)", "cosh(x)"}) {
         integral(s, true);
      }

      integral("e^(−x^2)", false);
      integral("sin(x)÷x", false);
      area("x^2", "0", "1", 1.0 / 3.0);
      area("x^2", "1", "0", -1.0 / 3.0);
      area("sin(x)", "0", "π", 2);
      area("sin(x)", "0", "2π", 0);
      area("e^(−x^2)", "−∞", "∞", Math.sqrt(Math.PI));
      area("1÷x^2", "1", "∞", 1);
      area("1÷√(x)", "0", "1", 2);
      area("ln(x)", "0", "1", -1);
      area("sin(x)÷x", "−1", "1", 1.8921661407343662);
      area("abs(x)", "−1", "2", 2.5);
      area("1÷x", "−1", "1", nan);
      area("1÷x", "0", "1", nan);
      area("1÷x", "1", "∞", nan);
      area("1÷(x−1)^2", "0", "2", nan);
      area("sin(x)", "0", "∞", nan);
      area("√(x)", "−1", "1", nan);
      limit("sin(x)÷x", "0", 1, 1);
      limit("(1−cos(x))÷x^2", "0", 0.5, 0.5);
      limit("(x^2−4)÷(x−2)", "2", 4, 4);
      limit("(1+1÷x)^x", "∞", Math.E, Math.E);
      limit("(3x^2+1)÷(2x^2−x)", "∞", 1.5, 1.5);
      limit("1÷x", "0", -inf, inf);
      limit("1÷x^2", "0", inf, inf);
      limit("abs(x)÷x", "0", -1, 1);
      limit("√(x)", "0", nan, 0);
      limit("x×ln(x)", "0", nan, 0);
      limit("ln(x)", "0", nan, -inf);
      limit("ln(x)", "∞", inf, inf);
      limit("e^x", "∞", inf, inf);
      limit("e^x", "−∞", 0, 0);
      limit("sin(x)", "∞", nan, nan);
      limit("sin(1÷x)", "0", nan, nan);
      limit("atan(x)", "∞", Math.PI / 2, Math.PI / 2);
      limit("x^3", "2", 8, 8);
      roots("x^2−4", -2, 2);
      roots("x^2−4x+4", 2);
      roots("x^2+1");
      roots("x^3−6x^2+11x−6", 1, 2, 3);
      roots("2x−7", 3.5);
      roots("e^x−5", Math.log(5));
      roots("x^2−2", -Math.sqrt(2), Math.sqrt(2));
      roots("1÷x");
      roots("x−250000", 250000);
      roots("cos(x)−x", 0.7390851332151607);
      roots("x^2−0.0001", -0.01, 0.01);
      List<Double> waves = Calculus.roots(Formula.read("sin(x)", 0), 6);
      check("sin(x) = 0: " + waves, waves.size() == 6 && waves.stream().allMatch(x -> Math.abs(x / Math.PI - Math.rint(x / Math.PI)) < 1.0E-9));
      roots("√(x)", 0);
      roots("ln(x)", 1);
      roots("e^x");
      roots("(x−1.01)(x−1.02)", 1.01, 1.02);
      long t = System.nanoTime();
      Calculus.area(Formula.read("sin(x)÷x", 0), 1, inf);
      Calculus.roots(Formula.read("sin(x^2)", 0), 6);
      Calculus.limit(Formula.read("sin(1÷x)", 0), 0);
      long ms = (System.nanoTime() - t) / 1_000_000L;
      check("the hard ones take " + ms + " ms", ms < 400L);
      if (bad) {
         System.exit(1);
      }
   }
}
