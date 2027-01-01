package dev.ossphone.maths;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * A formula in x: read from text, worked out, derived and integrated with letters. Everything is one of a few kinds of
 * parts; a − b is a + (−1)×b and a ÷ b is a×b^(−1), so that the rules below stay few.
 */
public final class Formula {
   /** What the text can be called wrong for. */
   public static final class Wrong extends RuntimeException {
      public Wrong(String why) {
         super(why, null, false, false);
      }
   }

   public sealed interface Part permits Num, Sign, Sum, Prod, Pow, Fn {
   }

   /** A number: v, and as a fraction p/q while that is known exactly (q is 0 if not). */
   public record Num(double v, long p, long q) implements Part {
   }

   /** x, π, e or the last answer. */
   public record Sign(String name, double v) implements Part {
   }

   public record Sum(List<Part> of) implements Part {
   }

   public record Prod(List<Part> of) implements Part {
   }

   public record Pow(Part base, Part exp) implements Part {
   }

   public record Fn(String name, Part of) implements Part {
   }

   public static final Sign X = new Sign("x", Double.NaN);
   public static final Sign PI = new Sign("π", Math.PI);
   public static final Sign E = new Sign("e", Math.E);
   private static final Num ZERO = whole(0L);
   private static final Num ONE = whole(1L);
   private static final Num MINUS = whole(-1L);
   private static final Num HALF = new Num(0.5, 1L, 2L);
   /** Longer names first: "sinh" is not "sin" and an h. */
   private static final String[] NAMES = {"asin", "acos", "atan", "sinh", "cosh", "tanh", "sqrt", "cbrt", "sin", "cos", "tan", "log", "abs", "exp", "ln", "√", "∛"};
   /** So deep that nobody types it, and not so deep that Java gives up. */
   private static final int DEEPEST = 400;

   private Formula() {
   }

   // ------------------------------------------------------------------ numbers

   static Num whole(long n) {
      return new Num(n, n, 1L);
   }

   static Num num(double v) {
      return v == Math.rint(v) && Math.abs(v) < 1.0E15 ? whole((long)v) : new Num(v, 0L, 0L);
   }

   private static Num fraction(long p, long q) {
      if (q < 0L) {
         p = Math.negateExact(p);
         q = Math.negateExact(q);
      }

      long a = Math.abs(p);
      long b = q;
      while (b != 0L) {
         long t = a % b;
         a = b;
         b = t;
      }

      return new Num((double)p / q, p / a, q / a);
   }

   private static Num plus(Num a, Num b) {
      if (a.q > 0L && b.q > 0L) {
         try {
            return fraction(Math.addExact(Math.multiplyExact(a.p, b.q), Math.multiplyExact(b.p, a.q)), Math.multiplyExact(a.q, b.q));
         } catch (ArithmeticException e) {
            // Too large for a fraction.
         }
      }

      return new Num(a.v + b.v, 0L, 0L);
   }

   private static Num times(Num a, Num b) {
      if (a.q > 0L && b.q > 0L) {
         try {
            return fraction(Math.multiplyExact(a.p, b.p), Math.multiplyExact(a.q, b.q));
         } catch (ArithmeticException e) {
            // Too large for a fraction.
         }
      }

      return new Num(a.v * b.v, 0L, 0L);
   }

   private static boolean is(Part p, long n) {
      return p instanceof Num m && m.q == 1L && m.p == n;
   }

   private static boolean isWhole(Part p) {
      return p instanceof Num m && m.q == 1L;
   }

   // ------------------------------------------------------------------ reading

   /** Reads one formula; brackets left open at the end are closed. */
   public static Part read(String text, double answer) {
      Reader r = new Reader(text, answer);
      Part p = r.sum();
      if (r.at < r.s.length()) {
         throw new Wrong("sign");
      }

      return p;
   }

   private static final class Reader {
      private final String s;
      private final double answer;
      private int at;
      private int deep;

      private Reader(String text, double answer) {
         this.s = text.replace(" ", "").replace('-', '−').replace('*', '×').replace('·', '×').replace('/', '÷');
         this.answer = answer;
      }

      private char now() {
         return this.at < this.s.length() ? this.s.charAt(this.at) : 0;
      }

      private boolean take(char c) {
         if (this.now() == c) {
            this.at++;
            return true;
         }

         return false;
      }

      private Part sum() {
         List<Part> all = new ArrayList<>();
         all.add(this.product());
         while (this.now() == '+' || this.now() == '−') {
            boolean minus = this.s.charAt(this.at++) == '−';
            Part p = this.product();
            all.add(minus ? new Prod(List.of(MINUS, p)) : p);
         }

         return all.size() == 1 ? all.get(0) : new Sum(all);
      }

      private Part product() {
         List<Part> all = new ArrayList<>();
         all.add(this.signed());
         while (true) {
            if (this.take('×')) {
               all.add(this.signed());
            } else if (this.take('÷')) {
               all.add(new Pow(this.signed(), MINUS));
            } else if (this.now() != 0 && "+−)^!%=|".indexOf(this.now()) < 0) {
               // 2x, 3(x+1), x sin(x)
               all.add(this.power());
            } else {
               return all.size() == 1 ? all.get(0) : new Prod(all);
            }
         }
      }

      private Part signed() {
         this.deeper();
         Part p = this.take('+') ? this.signed() : this.take('−') ? new Prod(List.of(MINUS, this.signed())) : this.power();
         this.deep--;
         return p;
      }

      private void deeper() {
         if (++this.deep > DEEPEST) {
            throw new Wrong("deep");
         }
      }

      /** −x^2 is −(x^2), 2^3^2 is 2^(3^2), and after ^ comes one thing only: x^2x is x^2 × x. */
      private Part power() {
         Part base = this.single();
         while (true) {
            if (this.take('!')) {
               base = new Fn("!", base);
            } else if (this.take('%')) {
               base = new Prod(List.of(base, fraction(1L, 100L)));
            } else {
               break;
            }
         }

         return this.take('^') ? new Pow(base, this.signed()) : base;
      }

      private Part single() {
         this.deeper();
         Part p = this.one();
         this.deep--;
         return p;
      }

      private Part one() {
         char c = this.now();
         if (this.take('(')) {
            Part p = this.sum();
            if (!this.take(')') && this.now() != 0) {
               throw new Wrong("bracket");
            }

            return p;
         } else if (c >= '0' && c <= '9' || c == '.') {
            return this.number();
         }

         for (String name : NAMES) {
            if (this.s.startsWith(name, this.at)) {
               this.at += name.length();
               // cos(x)^2 is the square of cos(x), and only a root can do without brackets: "sin 2x" could mean two things.
               if (this.now() != '(' && !name.equals("√") && !name.equals("∛")) {
                  throw new Wrong(this.now() == 0 ? "end" : "bracket");
               }

               Part of = this.single();
               return switch (name) {
                  case "√", "sqrt" -> new Pow(of, HALF);
                  case "∛", "cbrt" -> new Fn("∛", of);
                  case "exp" -> new Pow(E, of);
                  default -> new Fn(name, of);
               };
            }
         }

         if (this.s.startsWith("Ans", this.at)) {
            this.at += 3;
            return num(this.answer);
         } else if (this.s.startsWith("pi", this.at)) {
            this.at += 2;
            return PI;
         }

         this.at++;
         return switch (c) {
            case 'x', 'X' -> X;
            case 'π' -> PI;
            case 'e' -> E;
            case '∞' -> new Num(Double.POSITIVE_INFINITY, 0L, 0L);
            default -> throw new Wrong(c == 0 ? "end" : "sign");
         };
      }

      private Part number() {
         int from = this.at;
         int point = -1;
         while (this.now() >= '0' && this.now() <= '9' || this.now() == '.' && point < 0) {
            if (this.now() == '.') {
               point = this.at;
            }

            this.at++;
         }

         String t = this.s.substring(from, this.at);
         if (t.equals(".") || this.now() == '.') {
            throw new Wrong("number");
         }

         int after = point < 0 ? 0 : this.at - point - 1;
         String digits = t.replace(".", "");
         if (digits.length() <= 17 && after <= 15) {
            long q = 1L;
            for (int i = 0; i < after; i++) {
               q *= 10L;
            }

            Num n = fraction(Long.parseLong(digits), q);
            return new Num(Double.parseDouble(t), n.p, n.q);
         }

         return new Num(Double.parseDouble(t), 0L, 0L);
      }
   }

   // ------------------------------------------------------------------ working out

   public static boolean hasX(Part p) {
      if (p instanceof Num) {
         return false;
      }

      if (p instanceof Sign s) {
         return s == X;
      }

      if (p instanceof Sum s) {
         return s.of.stream().anyMatch(Formula::hasX);
      }

      if (p instanceof Prod s) {
         return s.of.stream().anyMatch(Formula::hasX);
      }

      if (p instanceof Pow w) {
         return hasX(w.base) || hasX(w.exp);
      }

      Fn f = (Fn)p;
      return hasX(f.of);
   }

   /** Angles matter in it. */
   public static boolean turns(Part p) {
      if (p instanceof Num) {
         return false;
      }

      if (p instanceof Sign) {
         return false;
      }

      if (p instanceof Sum s) {
         return s.of.stream().anyMatch(Formula::turns);
      }

      if (p instanceof Prod s) {
         return s.of.stream().anyMatch(Formula::turns);
      }

      if (p instanceof Pow w) {
         return turns(w.base) || turns(w.exp);
      }

      Fn f = (Fn)p;
      return f.name.matches("a?(sin|cos|tan)") || turns(f.of);
   }

   /** The value at this x; NaN where there is none. With degrees, sin and its like take and give them. */
   public static double at(Part p, double x, boolean degrees) {
      if (p instanceof Num n) {
         return n.v;
      }

      if (p instanceof Sign s) {
         return s == X ? x : s.v;
      }

      if (p instanceof Sum s) {
         double sum = 0.0;
         for (Part q : s.of) {
            sum += at(q, x, degrees);
         }

         return sum;
      }

      if (p instanceof Prod s) {
         // Divided once, at the end: 49 × 1/49 is 1 then.
         double up = 1.0;
         double down = 1.0;
         for (Part q : s.of) {
            if (q instanceof Pow w && is(w.exp, -1L)) {
               down *= at(w.base, x, degrees);
            } else if (q instanceof Num n && n.q > 1L) {
               up *= n.p;
               down *= n.q;
            } else {
               up *= at(q, x, degrees);
            }
         }

         return up / down;
      }

      if (p instanceof Pow w) {
         double base = at(w.base, x, degrees);
         if (w.exp instanceof Num n && n.q == 2L && Math.abs(n.p) == 1L) {
            return n.p > 0L ? Math.sqrt(base) : 1.0 / Math.sqrt(base);
         } else if (base == Math.E && w.base == E) {
            return Math.exp(at(w.exp, x, degrees));
         }

         double exp = at(w.exp, x, degrees);
         return base == 0.0 && exp == 0.0 ? Double.NaN : Math.pow(base, exp);
      }

      Fn f = (Fn)p;
      return call(f.name, at(f.of, x, degrees), degrees);
   }

   private static double call(String name, double v, boolean degrees) {
      return switch (name) {
         case "sin" -> clean(Math.sin(degrees ? Math.toRadians(v % 360.0) : v), v);
         case "cos" -> clean(Math.cos(degrees ? Math.toRadians(v % 360.0) : v), v);
         case "tan" -> call("sin", v, degrees) / call("cos", v, degrees);
         case "asin" -> degrees ? Math.toDegrees(Math.asin(v)) : Math.asin(v);
         case "acos" -> degrees ? Math.toDegrees(Math.acos(v)) : Math.acos(v);
         case "atan" -> degrees ? Math.toDegrees(Math.atan(v)) : Math.atan(v);
         case "sinh" -> Math.sinh(v);
         case "cosh" -> Math.cosh(v);
         case "tanh" -> Math.tanh(v);
         case "ln" -> v < 0.0 ? Double.NaN : Math.log(v);
         case "log" -> v < 0.0 ? Double.NaN : Math.log10(v);
         case "abs" -> Math.abs(v);
         case "∛" -> Math.cbrt(v);
         case "!" -> {
            if (v < 0.0 || v > 170.0 || v != Math.rint(v)) {
               yield Double.NaN;
            }

            double r = 1.0;
            for (int i = 2; i <= (int)v; i++) {
               r *= i;
            }

            yield r;
         }
         default -> Double.NaN;
      };
   }

   /** sin(π) is 0, though π in a computer is a little off. */
   private static double clean(double r, double v) {
      return Math.abs(r) < 4.0E-16 * Math.max(1.0, Math.abs(v)) && Math.abs(v) > 1.0E-3 ? 0.0 : r;
   }

   // ------------------------------------------------------------------ tidying up

   /** Puts together what belongs together: x + x is 2x, x × x is x^2. */
   public static Part tidy(Part p) {
      if (p instanceof Num n) {
         return n;
      }

      if (p instanceof Sign s) {
         return s;
      }

      if (p instanceof Sum s) {
         return sum(s.of.stream().map(Formula::tidy).toList());
      }

      if (p instanceof Prod s) {
         return prod(s.of.stream().map(Formula::tidy).toList());
      }

      if (p instanceof Pow w) {
         return pow(tidy(w.base), tidy(w.exp));
      }

      Fn f = (Fn)p;
      return fn(f.name, tidy(f.of));
   }

   private static Part sum(List<Part> of) {
      Num alone = ZERO;
      Map<String, Num> many = new TreeMap<>();
      Map<String, Part> what = new java.util.LinkedHashMap<>();
      List<Part> flat = new ArrayList<>();
      for (Part p : of) {
         if (p instanceof Sum s) {
            flat.addAll(s.of);
         } else {
            flat.add(p);
         }
      }

      for (Part p : flat) {
         if (p instanceof Num n) {
            alone = plus(alone, n);
            continue;
         }

         Num k = ONE;
         Part rest = p;
         if (p instanceof Prod s && s.of.get(0) instanceof Num n) {
            k = n;
            rest = s.of.size() == 2 ? s.of.get(1) : new Prod(s.of.subList(1, s.of.size()));
         }

         String key = write(rest);
         what.putIfAbsent(key, rest);
         many.merge(key, k, Formula::plus);
      }

      List<Part> out = new ArrayList<>();
      what.forEach((key, part) -> {
         Num k = many.get(key);
         if (!is(k, 0L) && k.v != 0.0) {
            out.add(is(k, 1L) ? part : prod(List.of(k, part)));
         }
      });
      if (alone.v != 0.0 || out.isEmpty()) {
         out.add(alone);
      }

      return out.size() == 1 ? out.get(0) : new Sum(List.copyOf(out));
   }

   private static Part prod(List<Part> of) {
      Num k = ONE;
      Map<String, Part> bases = new java.util.LinkedHashMap<>();
      Map<String, List<Part>> exps = new TreeMap<>();
      List<Part> flat = new ArrayList<>();
      for (Part p : of) {
         if (p instanceof Prod s) {
            flat.addAll(s.of);
         } else {
            flat.add(p);
         }
      }

      for (Part p : flat) {
         if (p instanceof Num n) {
            k = times(k, n);
         } else {
            Part base = p instanceof Pow w ? w.base : p;
            String key = write(base);
            bases.putIfAbsent(key, base);
            exps.computeIfAbsent(key, i -> new ArrayList<>()).add(p instanceof Pow w ? w.exp : ONE);
         }
      }

      if (k.v == 0.0) {
         return ZERO;
      }

      List<Part> out = new ArrayList<>();
      for (Map.Entry<String, Part> b : bases.entrySet()) {
         Part p = pow(b.getValue(), sum(exps.get(b.getKey())));
         if (p instanceof Num n) {
            k = times(k, n);
         } else if (p instanceof Prod s) {
            for (Part q : s.of) {
               if (q instanceof Num n) {
                  k = times(k, n);
               } else {
                  out.add(q);
               }
            }
         } else {
            out.add(p);
         }
      }

      if (k.v == 0.0) {
         return ZERO;
      }

      out.sort(java.util.Comparator.comparingInt(Formula::rank));
      if (!is(k, 1L) || out.isEmpty()) {
         out.add(0, k);
      }

      return out.size() == 1 ? out.get(0) : new Prod(List.copyOf(out));
   }

   /** The order that is usual on paper: 2 π x e^x ln(x) (x+1). */
   private static int rank(Part p) {
      Part b = p instanceof Pow w ? w.base : p;
      return b instanceof Num ? 0 : b == X ? 2 : b == E && p instanceof Pow w && hasX(w.exp) ? 3 : b instanceof Sign ? 1 : b instanceof Fn ? 4 : 5;
   }

   private static Part pow(Part base, Part exp) {
      if (is(exp, 1L)) {
         return base;
      } else if (is(exp, 0L)) {
         return ONE;
      } else if (is(base, 1L)) {
         return ONE;
      } else if (base instanceof Num b && exp instanceof Num n) {
         if (n.q == 1L && b.q > 0L && Math.abs(n.p) <= 64L && b.p != 0L) {
            Num r = ONE;
            for (int i = 0; i < Math.abs(n.p); i++) {
               r = times(r, b);
            }

            if (n.p > 0L) {
               return r;
            } else if (r.q > 0L) {
               return fraction(r.q, r.p);
            }
         } else if (n.q == 2L && b.q > 0L && b.p > 0L) {
            long p = Math.round(Math.sqrt(b.p));
            long q = Math.round(Math.sqrt(b.q));
            if (p * p == b.p && q * q == b.q) {
               return pow(fraction(p, q), whole(n.p));
            }
         }

         return new Pow(base, exp);
      } else if (isWhole(exp) && base instanceof Pow w) {
         return pow(w.base, prod(List.of(w.exp, exp)));
      } else if (isWhole(exp) && base instanceof Prod s) {
         return prod(s.of.stream().map(q -> pow(q, exp)).toList());
      } else if (base == E && exp instanceof Fn f && f.name.equals("ln")) {
         return f.of;
      }

      return new Pow(base, exp);
   }

   private static Part fn(String name, Part of) {
      if (of instanceof Num n) {
         if (n.v == 0.0 && name.matches("a?(sin|tan)|sinh|tanh|abs|∛") || is(of, 1L) && name.matches("ln|log")) {
            return ZERO;
         } else if (n.v == 0.0 && name.matches("cosh?|!")) {
            return ONE;
         } else if (name.equals("abs")) {
            return n.v < 0.0 ? times(MINUS, n) : n;
         }
      } else if (name.equals("ln") && of == E) {
         return ONE;
      } else if (name.equals("ln") && of instanceof Pow w && w.base == E) {
         return w.exp;
      } else if (of == PI && name.matches("sin|tan")) {
         return ZERO;
      } else if (of == PI && name.equals("cos")) {
         return MINUS;
      }

      return new Fn(name, of);
   }

   // ------------------------------------------------------------------ d/dx

   /** The derivative, tidied up; null if there is none with letters (x!). */
   public static Part derive(Part p) {
      Part d = d(tidy(p));
      return d == null ? null : tidy(d);
   }

   private static Part d(Part p) {
      if (!hasX(p)) {
         return ZERO;
      }

      if (p instanceof Sum s) {
         List<Part> all = new ArrayList<>();
         for (Part q : s.of) {
            Part d = d(q);
            if (d == null) {
               return null;
            }

            all.add(d);
         }

         return sum(all);
      } else if (p instanceof Prod s) {
         List<Part> all = new ArrayList<>();
         for (int i = 0; i < s.of.size(); i++) {
            Part d = d(s.of.get(i));
            if (d == null) {
               return null;
            }

            List<Part> one = new ArrayList<>(s.of);
            one.set(i, d);
            all.add(prod(one));
         }

         return sum(all);
      } else if (p instanceof Pow w) {
         Part u = d(w.base);
         Part v = d(w.exp);
         if (u == null || v == null) {
            return null;
         } else if (!hasX(w.exp)) {
            return prod(List.of(w.exp, pow(w.base, sum(List.of(w.exp, MINUS))), u));
         } else if (!hasX(w.base)) {
            return prod(List.of(p, fn("ln", w.base), v));
         }

         return prod(List.of(p, sum(List.of(prod(List.of(v, fn("ln", w.base))), prod(List.of(w.exp, u, pow(w.base, MINUS)))))));
      } else if (p instanceof Fn f) {
         Part u = f.of;
         Part du = d(u);
         if (du == null) {
            return null;
         }

         Part square = pow(u, whole(2L));
         Part out = switch (f.name) {
            case "sin" -> fn("cos", u);
            case "cos" -> prod(List.of(MINUS, fn("sin", u)));
            case "tan" -> pow(fn("cos", u), whole(-2L));
            case "asin" -> pow(sum(List.of(ONE, prod(List.of(MINUS, square)))), new Num(-0.5, -1L, 2L));
            case "acos" -> prod(List.of(MINUS, pow(sum(List.of(ONE, prod(List.of(MINUS, square)))), new Num(-0.5, -1L, 2L))));
            case "atan" -> pow(sum(List.of(square, ONE)), MINUS);
            case "sinh" -> fn("cosh", u);
            case "cosh" -> fn("sinh", u);
            case "tanh" -> pow(fn("cosh", u), whole(-2L));
            case "ln" -> pow(u, MINUS);
            case "log" -> prod(List.of(pow(u, MINUS), pow(fn("ln", whole(10L)), MINUS)));
            case "abs" -> prod(List.of(u, pow(p, MINUS)));
            case "∛" -> prod(List.of(fraction(1L, 3L), pow(p, whole(-2L))));
            default -> null;
         };
         return out == null ? null : prod(List.of(out, du));
      } else {
         return ONE;
      }
   }

   // ------------------------------------------------------------------ ∫ with letters

   /** Something whose derivative is this, or null if the rules here do not find one. What they find was proved by deriving it. */
   public static Part integrate(Part p) {
      Part f = tidy(p);
      Part i = integral(f, 6);
      if (i == null) {
         return null;
      }

      i = tidy(i);
      Part back = derive(i);
      if (back == null) {
         return null;
      }

      int same = 0;
      for (double x : new double[]{0.137, 0.61, 1.37, 2.71, 5.3, -0.37, -0.83, -2.9}) {
         double a = at(f, x, false);
         double b = at(back, x, false);
         if (Double.isFinite(a) && Double.isFinite(b)) {
            if (Math.abs(a - b) > 1.0E-7 * (1.0 + Math.abs(a))) {
               return null;
            }

            same++;
         }
      }

      return same < 2 ? null : i;
   }

   private static Part integral(Part f, int deep) {
      if (!hasX(f)) {
         return prod(List.of(f, X));
      } else if (deep == 0) {
         return null;
      } else if (f instanceof Sum s) {
         List<Part> all = new ArrayList<>();
         for (Part q : s.of) {
            Part i = integral(q, deep - 1);
            if (i == null) {
               return null;
            }

            all.add(i);
         }

         return sum(all);
      }

      List<Part> of = f instanceof Prod s ? s.of : List.of(f);
      List<Part> fixed = new ArrayList<>(of.stream().filter(q -> !hasX(q)).toList());
      List<Part> rest = of.stream().filter(Formula::hasX).toList();
      if (!fixed.isEmpty()) {
         Part i = integral(prod(rest), deep - 1);
         if (i == null) {
            return null;
         }

         fixed.add(i);
         return prod(fixed);
      }

      // f(u) × u' in any of its parts; with u = ax + b the rest is only a number.
      for (int i = 0; i < rest.size(); i++) {
         Part q = rest.get(i);
         List<Part> others = new ArrayList<>(rest);
         others.remove(i);
         for (Part[] found : outer(q)) {
            Part du = derive(found[0]);
            if (du != null && !is(du, 0L)) {
               others.add(pow(du, MINUS));
               Part k = prod(others);
               others.remove(others.size() - 1);
               if (!hasX(k)) {
                  return prod(List.of(k, found[1]));
               }
            }
         }
      }

      Part parts = byParts(rest, deep);
      if (parts != null) {
         return parts;
      }

      // Multiplied out.
      Part wide = expand(prod(rest));
      return wide instanceof Sum ? integral(wide, deep - 1) : null;
   }

   /** Pairs of an inside u and what f(u) comes from. */
   private static List<Part[]> outer(Part f) {
      List<Part[]> out = new ArrayList<>();
      if (f instanceof Pow w && !hasX(w.exp)) {
         Part u = w.base;
         Part up = sum(List.of(w.exp, ONE));
         out.add(new Part[]{u, is(w.exp, -1L) ? fn("ln", fn("abs", u)) : prod(List.of(pow(u, up), pow(up, MINUS)))});
         if (u instanceof Fn g && is(w.exp, 2L) && (g.name.equals("sin") || g.name.equals("cos"))) {
            Part turn = prod(List.of(fraction(g.name.equals("sin") ? -1L : 1L, 4L), fn("sin", prod(List.of(whole(2L), g.of)))));
            out.add(new Part[]{g.of, sum(List.of(prod(List.of(HALF, g.of)), turn))});
         } else if (u instanceof Fn g && is(w.exp, -2L) && (g.name.equals("cos") || g.name.equals("cosh"))) {
            out.add(new Part[]{g.of, fn(g.name.equals("cos") ? "tan" : "tanh", g.of)});
         }

         Num[] square = square(u);
         if (square != null && is(w.exp, -1L) && square[0].v > 0.0 && square[1].v > 0.0) {
            Part a = pow(times(square[0], square[1]), HALF);
            Part b = pow(prod(List.of(square[0], pow(square[1], MINUS))), HALF);
            out.add(new Part[]{X, prod(List.of(pow(a, MINUS), fn("atan", prod(List.of(X, b)))))});
         } else if (square != null && w.exp instanceof Num n && n.p == -1L && n.q == 2L && square[0].v < 0.0 && square[1].v > 0.0) {
            Part a = pow(times(MINUS, square[0]), HALF);
            Part b = pow(prod(List.of(times(MINUS, square[0]), pow(square[1], MINUS))), HALF);
            out.add(new Part[]{X, prod(List.of(pow(a, MINUS), fn("asin", prod(List.of(X, b)))))});
         }
      } else if (f instanceof Pow w && !hasX(w.base)) {
         out.add(new Part[]{w.exp, prod(List.of(f, pow(fn("ln", w.base), MINUS)))});
      } else if (f instanceof Fn g) {
         Part u = g.of;
         Part i = switch (g.name) {
            case "sin" -> prod(List.of(MINUS, fn("cos", u)));
            case "cos" -> fn("sin", u);
            case "tan" -> prod(List.of(MINUS, fn("ln", fn("abs", fn("cos", u)))));
            case "sinh" -> fn("cosh", u);
            case "cosh" -> fn("sinh", u);
            case "tanh" -> fn("ln", fn("cosh", u));
            case "ln" -> sum(List.of(prod(List.of(u, f)), prod(List.of(MINUS, u))));
            case "log" -> prod(List.of(pow(fn("ln", whole(10L)), MINUS), sum(List.of(prod(List.of(u, fn("ln", u))), prod(List.of(MINUS, u))))));
            case "atan" -> sum(List.of(prod(List.of(u, f)), prod(List.of(fraction(-1L, 2L), fn("ln", sum(List.of(pow(u, whole(2L)), ONE)))))));
            case "asin" -> sum(List.of(prod(List.of(u, f)), pow(sum(List.of(ONE, prod(List.of(MINUS, pow(u, whole(2L)))))), HALF)));
            case "∛" -> prod(List.of(fraction(3L, 4L), u, f));
            default -> null;
         };
         if (i != null) {
            out.add(new Part[]{u, i});
         }

         // ln(x) ÷ x
         out.add(new Part[]{f, prod(List.of(HALF, pow(f, whole(2L))))});
      } else if (f == X) {
         out.add(new Part[]{X, prod(List.of(HALF, pow(X, whole(2L))))});
      }

      return out;
   }

   /** k and c of k x² + c, or null. */
   private static Num[] square(Part u) {
      if (u instanceof Sum s && s.of.size() == 2 && s.of.get(1) instanceof Num c) {
         Part p = s.of.get(0);
         Num k = ONE;
         if (p instanceof Prod m && m.of.size() == 2 && m.of.get(0) instanceof Num n) {
            k = n;
            p = m.of.get(1);
         }

         return p instanceof Pow w && w.base == X && is(w.exp, 2L) ? new Num[]{k, c} : null;
      }

      return u instanceof Sum s && s.of.size() == 2 && s.of.get(0) instanceof Num ? square(new Sum(List.of(s.of.get(1), s.of.get(0)))) : null;
   }

   /** x^n × e^x, sin or cos: n gets smaller each time. x^n × ln(x): the logarithm goes. */
   private static Part byParts(List<Part> of, int deep) {
      if (of.size() != 2) {
         return null;
      }

      for (int i = 0; i < 2; i++) {
         Part x = of.get(i);
         Part g = of.get(1 - i);
         boolean power = x == X || x instanceof Pow w && w.base == X && isWhole(w.exp);
         if (!power) {
            continue;
         }

         boolean log = g instanceof Fn f && f.name.equals("ln");
         long n = x instanceof Pow w ? ((Num)w.exp).p : 1L;
         boolean wave = g instanceof Fn f && f.name.matches("sinh?|cosh?") || g instanceof Pow w && !hasX(w.base);
         if (!log && !(wave && n > 0L && n <= 8L)) {
            continue;
         }

         Part whole = integral(log ? x : g, deep);
         Part small = derive(log ? g : x);
         if (whole == null || small == null) {
            return null;
         }

         // Every step takes one from n, so this ends.
         Part left = integral(prod(List.of(whole, small)), Math.max(deep, 3));
         return left == null ? null : sum(List.of(prod(List.of(whole, log ? g : x)), prod(List.of(MINUS, left))));
      }

      return null;
   }

   private static Part expand(Part p) {
      List<Part> out = new ArrayList<>(List.of(ONE));
      boolean any = false;
      for (Part q : p instanceof Prod s ? s.of : List.of(p)) {
         int times = 1;
         Part of = q;
         if (q instanceof Pow w && w.base instanceof Sum && w.exp instanceof Num n && n.q == 1L && n.p >= 2L && n.p <= 8L) {
            times = (int)n.p;
            of = w.base;
         }

         for (int i = 0; i < times; i++) {
            List<Part> next = new ArrayList<>();
            List<Part> by = of instanceof Sum s ? s.of : List.of(of);
            any |= by.size() > 1;
            for (Part a : out) {
               for (Part b : by) {
                  next.add(prod(List.of(a, b)));
               }
            }

            Part sum = sum(next);
            out = sum instanceof Sum s ? s.of : List.of(sum);
            if (out.size() > 60) {
               return p;
            }
         }
      }

      return any ? sum(out) : p;
   }

   // ------------------------------------------------------------------ writing

   /** As it is typed: {@link #read} understands it again. */
   public static String write(Part p) {
      return write(p, 0);
   }

   /** level: 0 anything, 1 inside a product, 2 below a ^. */
   private static String write(Part p, int level) {
      String s;
      int own;
      if (p instanceof Num n) {
         if (n.q > 1L && !decimal(n.q)) {
            s = Numbers.plain(n.p) + "÷" + Numbers.plain(n.q);
            own = 1;
         } else {
            s = Numbers.plain(n.v);
            own = s.contains("×") ? 1 : 3;
         }

         if (n.v < 0.0) {
            own = Math.min(own, level == 1 ? 3 : 0);
         }
      } else if (p instanceof Sign x) {
         s = x.name;
         own = 3;
      } else if (p instanceof Sum m) {
         StringBuilder b = new StringBuilder();
         List<String> all = new ArrayList<>(m.of.stream().map(q -> write(q, 0)).toList());
         // 1−x^2 rather than −x^2+1.
         for (int i = 1; i < all.size() && all.get(0).startsWith("−"); i++) {
            if (!all.get(i).startsWith("−")) {
               all.add(0, all.remove(i));
            }
         }

         for (String t : all) {
            b.append(b.isEmpty() || t.startsWith("−") ? "" : "+").append(t);
         }

         s = b.toString();
         own = 0;
      } else if (p instanceof Prod m) {
         s = product(m);
         own = s.startsWith("−") ? 0 : 1;
      } else if (p instanceof Pow w) {
         if (w.exp instanceof Num n && n.p == 1L && n.q == 2L) {
            s = "√(" + write(w.base, 0) + ")";
            own = 3;
         } else if (w.exp instanceof Num n && n.v < 0.0) {
            s = product(new Prod(List.of(w)));
            own = 1;
         } else {
            s = write(w.base, 3) + "^" + write(w.exp, 3);
            own = 2;
         }
      } else {
         Fn f = (Fn)p;
         s = f.name.equals("!") ? write(f.of, 3) + "!" : f.name + "(" + write(f.of, 0) + ")";
         own = 3;
      }

      return own < level ? "(" + s + ")" : s;
   }

   /** 0.25 is written so, 1/3 as a fraction. */
   private static boolean decimal(long q) {
      return q == 10L || q == 100L || q == 1000L;
   }

   private static String product(Prod m) {
      List<String> up = new ArrayList<>();
      List<String> down = new ArrayList<>();
      String sign = "";
      for (Part q : m.of) {
         if (q instanceof Num n && n.q > 0L && !(n.q > 1L && decimal(n.q))) {
            sign = n.p < 0L ? "−" : "";
            if (Math.abs(n.p) != 1L) {
               up.add(Numbers.plain(Math.abs((double)n.p)));
            }

            if (n.q != 1L) {
               down.add(Numbers.plain(n.q));
            }
         } else if (q instanceof Num n) {
            sign = n.v < 0.0 ? "−" : "";
            up.add(Numbers.plain(Math.abs(n.v)));
         } else if (q instanceof Pow w && w.exp instanceof Num n && n.v < 0.0) {
            Part turned = is(n, -1L) ? w.base : new Pow(w.base, times(MINUS, n));
            down.add(write(turned, 1));
         } else {
            up.add(write(q, 1));
         }
      }

      String top = up.isEmpty() ? "1" : join(up);
      if (down.isEmpty()) {
         return sign + top;
      }

      String under = join(down);
      return sign + top + "÷" + (down.size() > 1 ? "(" + under + ")" : under);
   }

   /** 2 and x is 2x, but 2 and 3^x is 2×3^x. */
   private static String join(List<String> parts) {
      StringBuilder b = new StringBuilder();
      for (String s : parts) {
         if (!b.isEmpty()) {
            char last = b.charAt(b.length() - 1);
            boolean number = Character.isDigit(s.charAt(0)) || s.charAt(0) == '.';
            // After a power, a letter would look like part of it; two letters read well, "ee" and "xsin" do not.
            boolean plain = (Character.isDigit(last) || last == ')') && b.indexOf("^") < 0 && b.indexOf("×") < 0;
            b.append(!number && plain ? "" : "×");
         }

         b.append(s);
      }

      return b.toString();
   }
}
