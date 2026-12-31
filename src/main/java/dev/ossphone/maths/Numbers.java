package dev.ossphone.maths;

import java.math.BigDecimal;
import java.math.MathContext;

/** How the calculator writes numbers. */
public final class Numbers {
   private Numbers() {
   }

   public static String plain(double v) {
      return write(v, 12);
   }

   /** Rounded to so many digits; very large and very small ones as 1.5×10^20, whole ones in full as long as they are exact. */
   public static String write(double v, int digits) {
      if (Double.isNaN(v)) {
         return "?";
      } else if (Double.isInfinite(v)) {
         return v > 0.0 ? "∞" : "−∞";
      } else if (v == Math.rint(v) && Math.abs(v) < 1.0E15) {
         return Long.toString((long)v).replace('-', '−');
      }

      BigDecimal d = new BigDecimal(v).round(new MathContext(digits)).stripTrailingZeros();
      int ten = d.precision() - d.scale() - 1;
      String s = ten >= -6 && ten < 15 ? d.toPlainString()
         : (d.unscaledValue().abs().equals(java.math.BigInteger.ONE) ? (d.signum() < 0 ? "-" : "") : d.movePointLeft(ten).stripTrailingZeros().toPlainString() + "×") + "10^" + (ten < 0 ? "(" + ten + ")" : ten);
      return s.replace('-', '−');
   }

   /** The same as a well known one: ⅓ as 1÷3, π÷4, √(2)÷2; null if it is none of them. */
   public static String exact(double v) {
      if (!Double.isFinite(v) || v == 0.0 || v == Math.rint(v) || Math.abs(v) > 1000.0) {
         return null;
      }

      String[] names = {"", "π", "√(2)", "√(3)", "e", "√(π)", "ln(2)", "√(5)"};
      double[] values = {1.0, Math.PI, Math.sqrt(2.0), Math.sqrt(3.0), Math.E, Math.sqrt(Math.PI), Math.log(2.0), Math.sqrt(5.0)};
      for (int i = 0; i < names.length; i++) {
         for (int q = 1; q <= (i == 0 ? 99 : 12); q++) {
            double p = v / values[i] * q;
            long n = Math.round(p);
            if (n != 0L && Math.abs(n) <= (i == 0 ? 999L : 60L) && Math.abs(p - n) < 1.0E-11 * Math.abs(p)) {
               // A short decimal needs no other name.
               if (i == 0 && new BigDecimal(v).round(new MathContext(12)).stripTrailingZeros().scale() <= 4) {
                  return null;
               }

               String top = i == 0 ? String.valueOf(Math.abs(n)) : (Math.abs(n) == 1L ? "" : String.valueOf(Math.abs(n))) + names[i];
               return (n < 0L ? "−" : "") + top + (q == 1 ? "" : "÷" + q);
            }
         }
      }

      return null;
   }
}
