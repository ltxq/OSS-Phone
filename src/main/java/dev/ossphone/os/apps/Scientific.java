package dev.ossphone.os.apps;

import dev.ossphone.maths.Calculus;
import dev.ossphone.maths.Formula;
import dev.ossphone.maths.Numbers;
import dev.ossphone.os.Device;
import dev.ossphone.os.Hits;
import dev.ossphone.os.Icons;
import dev.ossphone.os.Keys;
import dev.ossphone.os.Lang;
import dev.ossphone.os.Menu;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

/** The calculator's scientific page: powers, roots and angles, and with x derivatives, integrals, limits, equations and graphs. */
final class Scientific {
   private static final Color ORANGE = new Color(255, 159, 10);
   private static final Color GRAY = new Color(150, 150, 155);
   private static final Color FIELD = new Color(28, 28, 30);
   private static final Color NUM_KEY = new Color(42, 42, 44);
   private static final Color TOP_KEY = new Color(92, 92, 94);
   private static final Color FN_KEY = new Color(30, 30, 33);
   private static final String DEL = "⌫";
   private static final String MODE = "mode";
   private static final String[][] KEYS = {
      {"2nd", "Deg", "‹", "›", MODE}, {"sin", "cos", "tan", "ln", "log"}, {"x^2", "x^y", "√", "(", ")"}, {"7", "8", "9", DEL, "AC"}, {"4", "5", "6", "×", "÷"},
      {"1", "2", "3", "+", "−"}, {"0", ".", "x", "π", "="}
   };
   private static final String[][] SECOND = {
      {"2nd", "Deg", "‹", "›", MODE}, {"asin", "acos", "atan", "e^x", "10^x"}, {"x^3", "1÷x", "∛", "abs", "!"}, {"7", "8", "9", DEL, "AC"}, {"4", "5", "6", "×", "÷"},
      {"1", "2", "3", "+", "−"}, {"∞", "%", "Ans", "e", "="}
   };
   private static final float KEY_W = 88.0F;
   private static final float KEY_H = 58.0F;
   private static final float GAP = 8.0F;
   private static final float LEFT = (PhoneOS.W - 5 * KEY_W - 4 * GAP) * 0.5F;
   private static final float TOP = 574.0F;
   private static final float BOTTOM = 562.0F;
   private static final int LONGEST = 200;
   /** Written as one: they go away and are stepped over in one piece. */
   private static final String[] WHOLE = {"asin(", "acos(", "atan(", "sinh(", "cosh(", "tanh(", "sin(", "cos(", "tan(", "log(", "abs(", "ln(", "√(", "∛(", "Ans"};

   private enum Tool {
      SUM("="), SLOPE("d/dx"), AREA("∫"), LIMIT("lim"), SOLVE("x = ?"), GRAPH("Graph");

      final String label;

      Tool(String label) {
         this.label = label;
      }
   }

   private static final class Field {
      String text = "";
      int at;

      Field(String text) {
         this.set(text);
      }

      void set(String t) {
         this.text = t;
         this.at = t.length();
      }

      void insert(String s) {
         if (this.text.length() + s.length() <= LONGEST) {
            this.text = this.text.substring(0, this.at) + s + this.text.substring(this.at);
            this.at += s.length();
         }
      }

      int before() {
         for (String w : WHOLE) {
            if (this.text.startsWith(w, this.at - w.length())) {
               return w.length();
            }
         }

         return Math.min(1, this.at);
      }

      int after() {
         for (String w : WHOLE) {
            if (this.text.startsWith(w, this.at)) {
               return w.length();
            }
         }

         return Math.min(1, this.text.length() - this.at);
      }

      void delete() {
         int n = this.before();
         this.text = this.text.substring(0, this.at - n) + this.text.substring(this.at);
         this.at -= n;
      }
   }

   /** One line of the answer: words, or a formula with something before it. */
   private record Line(String before, String formula, String words, boolean big) {
   }

   private final BiConsumer<String, Double> kept;
   private final Field sum = new Field("");
   private final Field f = new Field("");
   private final Field equation = new Field("");
   private final Field slopeAt = new Field("");
   private final Field from = new Field("0");
   private final Field to = new Field("1");
   private final Field near = new Field("0");
   private Tool tool = Tool.SUM;
   private Field now = this.sum;
   private boolean second;
   private boolean degrees = true;
   /** The sum was finished with "=": the next number starts another one. */
   private boolean done;
   /** The keyboard's letters are for the formula. */
   private boolean typing;
   private double answer;
   private String pressed = "";
   private List<Line> lines = List.of();
   private String linesOf;
   /** Pixels for 1, and what is in the middle of the graph. */
   private double unit = 46.0;
   private double midX;
   private double midY;
   private float dragX = Float.NaN;
   private float dragY;

   Scientific(BiConsumer<String, Double> kept) {
      this.kept = kept;
   }

   boolean typing() {
      return this.typing;
   }

   void typing(boolean on) {
      this.typing = on;
   }

   /** A sum of the history, to go on with. */
   void load(String text) {
      this.tool(Tool.SUM);
      this.sum.set(text);
      this.done = false;
   }

   private void tool(Tool to) {
      this.tool = to;
      this.done = false;
      this.now = switch (to) {
         case SUM -> this.sum;
         case SOLVE -> this.equation;
         default -> this.f;
      };
   }

   private Field first() {
      return this.tool == Tool.SUM ? this.sum : this.tool == Tool.SOLVE ? this.equation : this.f;
   }

   private List<Field> fields() {
      return switch (this.tool) {
         case SLOPE -> List.of(this.f, this.slopeAt);
         case AREA -> List.of(this.f, this.from, this.to);
         case LIMIT -> List.of(this.f, this.near);
         default -> List.of(this.first());
      };
   }

   // ------------------------------------------------------------------ the answer

   private List<Line> lines() {
      StringBuilder b = new StringBuilder().append(this.tool).append(this.degrees).append(this.answer);
      for (Field x : this.fields()) {
         b.append('|').append(x.text);
      }

      String of = b.toString();
      if (!of.equals(this.linesOf)) {
         this.linesOf = of;
         try {
            this.lines = this.work();
         } catch (Formula.Wrong e) {
            // Something is still to come: no reason to complain yet.
            this.lines = "end".equals(e.getMessage()) ? List.of() : List.of(words("Check the formula"));
         } catch (RuntimeException | StackOverflowError e) {
            this.lines = List.of(words("Undefined"));
         }
      }

      return this.lines;
   }

   private static Line words(String s) {
      return new Line("", "", s, false);
   }

   private static Line big(String before, double v) {
      return new Line(before, Numbers.plain(v), "", true);
   }

   private double number(Field x) {
      Formula.Part p = Formula.read(x.text, this.answer);
      if (Formula.hasX(p)) {
         throw new Formula.Wrong("x");
      }

      return Formula.at(p, 0.0, false);
   }

   private List<Line> work() {
      List<Line> out = new ArrayList<>();
      if (this.first().text.isEmpty()) {
         return List.of(words(switch (this.tool) {
            case SUM -> "";
            case SOLVE -> "Type an equation such as x^2 = 4.";
            default -> "Type something with x, such as x^2.";
         }));
      }

      if (this.tool == Tool.SOLVE) {
         return this.solve();
      }

      Formula.Part p = Formula.read(this.first().text, this.answer);
      switch (this.tool) {
         case SUM -> {
            if (Formula.hasX(p)) {
               return List.of(words("There is an x in it: choose d/dx, ∫ or another tool above."));
            }

            double v = Formula.at(p, 0.0, this.degrees);
            if (!Double.isFinite(v)) {
               return List.of(words("Undefined"));
            }

            out.add(big("=", v));
            exact(out, v);
         }
         case SLOPE -> {
            Formula.Part d = Formula.derive(p);
            if (d == null) {
               return List.of(words("No derivative found"));
            }

            out.add(new Line("f′(x) =", Formula.write(d), "", true));
            if (!this.slopeAt.text.isEmpty()) {
               double v = Formula.at(d, this.number(this.slopeAt), false);
               out.add(Double.isFinite(v) ? big("=", v) : words("Undefined"));
            }
         }
         case AREA -> {
            Formula.Part i = Formula.integrate(p);
            if (!this.from.text.isEmpty() && !this.to.text.isEmpty()) {
               double v = Calculus.area(p, this.number(this.from), this.number(this.to));
               if (Double.isFinite(v)) {
                  // The last digits of an area are not certain.
                  double r = Math.abs(v - Math.rint(v)) < 1.0E-10 ? Math.rint(v) : v;
                  out.add(new Line("=", Numbers.write(r, 10), "", true));
                  exact(out, r);
               } else {
                  out.add(words("No number found: the area may have no end."));
               }
            }

            out.add(i == null ? words("No antiderivative found with letters.") : new Line("F(x) =", Formula.write(i) + "+C", "", out.isEmpty()));
         }
         case LIMIT -> {
            Calculus.Limit l = Calculus.limit(p, this.number(this.near));
            if (l.one() && !Double.isNaN(l.value())) {
               out.add(new Line("=", Numbers.write(l.value(), 8), "", true));
               exact(out, l.value());
            } else {
               out.add(words("There is no limit."));
               if (!Double.isNaN(l.left())) {
                  out.add(new Line(Lang.t("From the left:"), Numbers.write(l.left(), 8), "", false));
                  out.add(new Line(Lang.t("From the right:"), Numbers.write(l.right(), 8), "", false));
               }
            }
         }
         default -> {
         }
      }

      return out;
   }

   private static void exact(List<Line> out, double v) {
      String s = Numbers.exact(v);
      if (s != null) {
         out.add(new Line("=", s, "", false));
      }
   }

   private List<Line> solve() {
      String[] sides = this.equation.text.split("=", -1);
      if (sides.length > 2) {
         return List.of(words("Check the formula"));
      }

      Formula.Part p = Formula.read(sides[0], this.answer);
      if (sides.length == 2) {
         p = new Formula.Sum(List.of(p, new Formula.Prod(List.of(Formula.read("−1", 0.0), Formula.read(sides[1], this.answer)))));
      }

      Formula.Part tidy = Formula.tidy(p);
      if (!Formula.hasX(tidy)) {
         return List.of(words(Formula.hasX(p) || sides.length == 2 ? Math.abs(Formula.at(tidy, 0.0, false)) < 1.0E-12 ? "True for every x" : "No answer found" : "Type something with x, such as x^2."));
      }

      List<Double> r = Calculus.roots(p, 7);
      if (r.isEmpty()) {
         return List.of(words("No answer found"));
      }

      List<Line> out = new ArrayList<>();
      for (double x : r.subList(0, Math.min(6, r.size()))) {
         String exact = Numbers.exact(x);
         out.add(new Line("x =", Numbers.plain(x) + (exact == null ? "" : "=" + exact), "", r.size() < 4));
      }

      if (r.size() > 6) {
         out.add(words("There are more."));
      }

      return out;
   }

   /** What Copy takes and "Use as f(x)" goes on with, or null. */
   private String result() {
      for (Line l : this.lines()) {
         if (!l.formula.isEmpty()) {
            String s = l.formula.replace("+C", "");
            return s.contains("=") ? s.substring(0, s.indexOf('=')) : s;
         }
      }

      return null;
   }

   boolean copy(PhoneOS os) {
      String s = this.result();
      if (s == null) {
         return false;
      }

      Device.get().copy(s);
      os.undo(Lang.f("Copied {}", s), null);
      return true;
   }

   // ------------------------------------------------------------------ writing with real powers

   /** Where each letter of a formula goes: its place, its size (1 is full) and how far up. */
   private static final class Laid {
      final String s;
      final float[] x;
      final float[] size;
      final float[] up;
      final boolean[] hidden;

      Laid(Graphics2D g, PhoneOS os, String s, float points, boolean pretty) {
         this.s = s;
         int n = s.length();
         this.x = new float[n + 1];
         this.size = new float[n + 1];
         this.up = new float[n + 1];
         this.hidden = new boolean[n];
         this.level(0, n, 1.0F, 0.0F, pretty);
         this.size[n] = n == 0 ? 1.0F : this.size[n - 1];
         this.up[n] = n == 0 ? 0.0F : this.up[n - 1];
         float w = 0.0F;
         for (int i = 0; i < n; i++) {
            this.x[i] = w;
            char c = s.charAt(i);
            if (!this.hidden[i]) {
               w += Ui.width(g, os.fonts.regular(points * this.size[i]), String.valueOf(c));
               if ("+−×÷=".indexOf(c) >= 0) {
                  w += points * 0.1F * this.size[i];
               }
            } else if (c == '^' && i + 1 == n) {
               // An empty box where the power goes.
               w += points * 0.36F;
            }
         }

         this.x[n] = w;
      }

      private void level(int from, int to, float size, float up, boolean pretty) {
         for (int i = from; i < to; i++) {
            this.size[i] = size;
            this.up[i] = up;
            if (this.s.charAt(i) == '^') {
               int end = Math.min(to, end(this.s, i + 1));
               float small = Math.max(0.44F, size * 0.64F);
               this.hidden[i] = true;
               this.size[i] = small;
               this.up[i] = up + size * 0.4F;
               this.level(i + 1, end, small, up + size * 0.4F, pretty);
               if (pretty && end > i + 2 && this.s.charAt(i + 1) == '(' && close(this.s, i + 1) == end - 1) {
                  this.hidden[i + 1] = true;
                  this.hidden[end - 1] = true;
               }

               i = end - 1;
            }
         }
      }

      /** The bracket that closes this one, or the end. */
      private static int close(String s, int open) {
         int deep = 0;
         for (int i = open; i < s.length(); i++) {
            deep += s.charAt(i) == '(' ? 1 : s.charAt(i) == ')' ? -1 : 0;
            if (deep == 0) {
               return i;
            }
         }

         return s.length();
      }

      /** Where the power that starts here ends, the same way as {@link Formula} reads it. */
      private static int end(String s, int i) {
         int n = s.length();
         while (i < n && "+−".indexOf(s.charAt(i)) >= 0) {
            i++;
         }

         while (i < n && "√∛".indexOf(s.charAt(i)) >= 0) {
            i++;
         }

         if (i < n && (Character.isDigit(s.charAt(i)) || s.charAt(i) == '.')) {
            while (i < n && (Character.isDigit(s.charAt(i)) || s.charAt(i) == '.')) {
               i++;
            }
         } else if (i < n) {
            for (String w : WHOLE) {
               if (s.startsWith(w, i)) {
                  i += w.length() - 1;
                  break;
               }
            }

            i = i < n && s.charAt(i) == '(' ? Math.min(n, close(s, i) + 1) : i + 1;
         }

         while (i < n && "!%".indexOf(s.charAt(i)) >= 0) {
            i++;
         }

         return i < n && s.charAt(i) == '^' ? end(s, i + 1) : Math.min(n, i);
      }

      void draw(Graphics2D g, PhoneOS os, float points, int from, int to, float x0, float y, Color c) {
         for (int i = from; i < to; i++) {
            float x = x0 + this.x[i] - this.x[from];
            if (!this.hidden[i]) {
               char ch = this.s.charAt(i);
               float pad = "+−×÷=".indexOf(ch) >= 0 ? points * 0.05F * this.size[i] : 0.0F;
               Ui.text(g, os.fonts.regular(points * this.size[i]), c, String.valueOf(ch), x + pad, y - points * this.up[i]);
            } else if (this.s.charAt(i) == '^' && i + 1 == this.s.length()) {
               g.setColor(GRAY);
               g.setStroke(new BasicStroke(1.5F));
               g.draw(new Rectangle2D.Float(x + 3.0F, y - points * 0.88F, points * 0.26F, points * 0.36F));
            }
         }
      }
   }

   /** A formula over at most so many lines, smaller if it has to be. Returns how high it got. */
   private static float formula(Graphics2D g, PhoneOS os, String s, float points, float x, float y, float most, int rows, Color c) {
      float size = points;
      Laid l = new Laid(g, os, s, size, true);
      while (size > 21.0F && l.x[s.length()] > most) {
         size -= size > 30.0F ? 3.0F : 1.5F;
         l = new Laid(g, os, s, size, true);
      }

      int from = 0;
      float line = size * 1.42F;
      for (int row = 0; row < rows; row++) {
         int to = s.length();
         if (l.x[to] - l.x[from] > most) {
            int cut = -1;
            int fits = from + 1;
            for (int i = from + 1; i < s.length() && l.x[i] - l.x[from] <= most - 18.0F; i++) {
               fits = i;
               if (l.up[i] == 0.0F && "+−×÷=".indexOf(s.charAt(i)) >= 0) {
                  cut = i;
               }
            }

            to = cut > from ? cut : fits;
         }

         l.draw(g, os, size, from, to, x, y + row * line, c);
         if (to == s.length()) {
            return (row + 1) * line;
         } else if (row == rows - 1) {
            Ui.text(g, os.fonts.regular(size), GRAY, "…", x + l.x[to] - l.x[from] + 2.0F, y + row * line);
         }

         from = to;
      }

      return rows * line;
   }

   // ------------------------------------------------------------------ drawing

   private void field(Graphics2D g, PhoneOS os, Hits hits, Field x, String label, float left, float y, float w, float h) {
      boolean on = x == this.now;
      Shape box = Ui.round(left, y, w, h, 16.0F);
      g.setColor(FIELD);
      g.fill(box);
      if (on) {
         g.setColor(this.typing ? ORANGE : new Color(110, 78, 24));
         g.setStroke(new BasicStroke(2.0F));
         g.draw(box);
      }

      float points = h > 60.0F ? 38.0F : 25.0F;
      float base = y + h * 0.5F + points * 0.36F;
      Font small = os.fonts.regular(h > 60.0F ? 22.0F : 20.0F);
      float tx = left + 16.0F;
      if (!label.isEmpty()) {
         Ui.text(g, small, GRAY, label, tx, base - (h > 60.0F ? 3.0F : 1.0F));
         tx += Ui.width(g, small, label) + 10.0F;
      }

      float most = left + w - 16.0F - tx;
      Laid l = new Laid(g, os, x.text, points, false);
      while (points > 24.0F && l.x[x.text.length()] > most) {
         points -= 2.0F;
         l = new Laid(g, os, x.text, points, false);
      }

      float caret = l.x[x.at];
      float off = Math.max(0.0F, Math.min(caret - most * 0.7F, l.x[x.text.length()] - most));
      Shape clip = g.getClip();
      g.clip(new Rectangle2D.Float(tx - 2.0F, y, most + 6.0F, h));
      l.draw(g, os, points, 0, x.text.length(), tx - off, base, Color.WHITE);
      if (on && !this.done) {
         int i = x.at == 0 ? 0 : x.at - 1;
         float size = points * l.size[i];
         float up = points * l.up[i];
         g.setColor(ORANGE);
         g.fill(Ui.round(tx - off + caret - 0.5F, base - up - size * 0.86F, 2.5F, size * 1.08F, 1.2F));
      }

      g.setClip(clip);
      float start = tx - off;
      Laid laid = l;
      hits.add(left, y, w, h, () -> {
         this.now = x;
         this.typing = true;
         this.done = false;
      });
      hits.hold(left, y, w, h, () -> new Menu().add(!x.text.isEmpty(), "Copy", Icons.COPY, () -> {
         Device.get().copy(x.text);
         os.undo(Lang.f("Copied {}", x.text), null);
      }));
      if (on) {
         // A tap between two letters puts the mark there.
         this.place = px -> {
            int best = 0;
            for (int i = 1; i <= x.text.length(); i++) {
               if (Math.abs(start + laid.x[i] - px) < Math.abs(start + laid.x[best] - px)) {
                  best = i;
               }
            }

            for (int i = 0; i < x.text.length(); i++) {
               for (String s : WHOLE) {
                  if (x.text.startsWith(s, i) && best > i && best < i + s.length()) {
                     best = i + s.length();
                  }
               }
            }

            x.at = best;
         };
         this.placeAt = new Rectangle2D.Float(tx - 6.0F, y, most + 12.0F, h);
      }
   }

   private java.util.function.Consumer<Float> place;
   private Rectangle2D.Float placeAt;

   void render(Graphics2D g, PhoneOS os, Hits hits) {
      Tool[] tools = Tool.values();
      float w = (PhoneOS.W - 2 * LEFT + 6.0F) / tools.length;
      for (int i = 0; i < tools.length; i++) {
         Tool t = tools[i];
         float x = LEFT + i * w;
         g.setColor(t == this.tool ? ORANGE : NUM_KEY);
         g.fill(Ui.round(x, 130.0F, w - 6.0F, 40.0F, 20.0F));
         Ui.center(g, Ui.smaller(g, os.fonts.semibold(19.0F), Lang.t(t.label), w - 14.0F), Color.WHITE, t.label, x + w * 0.5F - 3.0F, 157.0F);
         hits.add(x, 124.0F, w, 52.0F, () -> this.tool(t));
      }

      float wide = PhoneOS.W - LEFT * 2.0F;
      this.field(g, os, hits, this.first(), this.tool == Tool.SUM || this.tool == Tool.SOLVE ? "" : "f(x) =", LEFT, 182.0F, wide, 72.0F);
      float y = 264.0F;
      float half = (wide - 8.0F) * 0.5F;
      if (this.tool == Tool.AREA) {
         this.field(g, os, hits, this.from, "a =", LEFT, y, half, 48.0F);
         this.field(g, os, hits, this.to, "b =", LEFT + half + 8.0F, y, half, 48.0F);
         y += 56.0F;
      } else if (this.tool == Tool.LIMIT || this.tool == Tool.SLOPE) {
         this.field(g, os, hits, this.tool == Tool.LIMIT ? this.near : this.slopeAt, this.tool == Tool.LIMIT ? "x →" : "x =", LEFT, y, wide, 48.0F);
         y += 56.0F;
      }

      if (this.tool == Tool.GRAPH) {
         this.graph(g, os, hits, LEFT, y, wide, BOTTOM - y);
      } else {
         this.answer(g, os, y);
         hits.hold(0.0F, y, PhoneOS.W, BOTTOM - y, () -> {
            String s = this.result();
            return s == null ? null : new Menu().add("Copy", Icons.COPY, () -> this.copy(os)).add(this.tool == Tool.SLOPE || this.tool == Tool.AREA, "Use as f(x)", Icons.ARROW_UP, () -> {
               this.f.set(s);
               this.now = this.f;
            });
         });
      }

      this.keys(g, os);
   }

   private void answer(Graphics2D g, PhoneOS os, float top) {
      float y = top + 12.0F;
      float left = LEFT + 6.0F;
      for (Line l : this.lines()) {
         if (y > BOTTOM - 24.0F) {
            return;
         } else if (!l.words.isEmpty()) {
            Font f = os.fonts.regular(22.0F);
            for (String s : Ui.lines(g, f, Lang.t(l.words), PhoneOS.W - left * 2.0F)) {
               Ui.text(g, f, GRAY, s, left, y + 26.0F);
               y += 30.0F;
            }
         } else if (!l.formula.isEmpty()) {
            float points = l.big ? 42.0F : 26.0F;
            Font f = os.fonts.regular(l.big ? 24.0F : 21.0F);
            Ui.text(g, f, GRAY, l.before, left, y + points);
            float x = left + Ui.width(g, f, l.before) + 12.0F;
            int rows = Math.max(1, (int)((BOTTOM - y - 8.0F) / 30.0F));
            y += Math.max(points * 1.3F, formula(g, os, l.formula, points, x, y + points, PhoneOS.W - LEFT - x, rows, l.big ? Color.WHITE : new Color(205, 205, 210))) + 4.0F;
         }
      }
   }

   private void graph(Graphics2D g, PhoneOS os, Hits hits, float x0, float y0, float w, float h) {
      Shape clip = g.getClip();
      Shape box = Ui.round(x0, y0, w, h, 18.0F);
      g.setColor(FIELD);
      g.fill(box);
      g.clip(box);
      double cx = x0 + w * 0.5 - this.midX * this.unit;
      double cy = y0 + h * 0.5 + this.midY * this.unit;
      double step = Math.pow(10.0, Math.floor(Math.log10(52.0 / this.unit)));
      for (int by : new int[]{2, 5, 10}) {
         if (step * this.unit < 52.0) {
            step = Math.pow(10.0, Math.floor(Math.log10(52.0 / this.unit))) * by;
         }
      }

      Font f = os.fonts.regular(15.0F);
      g.setStroke(new BasicStroke(1.0F));
      float axisY = (float)Math.max(y0 + 2.0, Math.min(y0 + h - 22.0, cy));
      float axisX = (float)Math.max(x0 + 4.0, Math.min(x0 + w - 48.0, cx));
      for (long i = (long)Math.ceil((x0 - cx) / this.unit / step); i * step * this.unit + cx < x0 + w; i++) {
         float x = (float)(cx + i * step * this.unit);
         g.setColor(i == 0L ? GRAY : new Color(56, 56, 60));
         g.fill(new Rectangle2D.Float(x, y0, i == 0L ? 1.6F : 1.0F, h));
         if (i != 0L) {
            Ui.center(g, f, GRAY, Numbers.write(i * step, 6), x, axisY + 18.0F);
         }
      }

      for (long i = (long)Math.ceil((cy - y0 - h) / this.unit / step); cy - i * step * this.unit > y0; i++) {
         float y = (float)(cy - i * step * this.unit);
         g.setColor(i == 0L ? GRAY : new Color(56, 56, 60));
         g.fill(new Rectangle2D.Float(x0, y, w, i == 0L ? 1.6F : 1.0F));
         if (i != 0L) {
            Ui.text(g, f, GRAY, Numbers.write(i * step, 6), axisX + 6.0F, y + 5.0F);
         }
      }

      String trouble = "";
      try {
         if (this.f.text.isEmpty()) {
            trouble = "Type something with x, such as x^2.";
         } else {
            Formula.Part p = Formula.read(this.f.text, this.answer);
            Path2D.Float path = new Path2D.Float();
            boolean drawing = false;
            double last = 0.0;
            for (float x = x0; x <= x0 + w; x += 1.0F) {
               double v = Formula.at(p, (x - cx) / this.unit, false);
               double y = cy - v * this.unit;
               if (!Double.isFinite(y)) {
                  drawing = false;
                  continue;
               }

               // From far above to far below in one step: a pole, not a line.
               boolean jump = drawing && Math.abs(y - last) > h * 1.5F && (y < y0) != (last < y0) && (y > y0 + h || last > y0 + h);
               float to = (float)Math.max(y0 - 4000.0, Math.min(y0 + h + 4000.0, y));
               if (drawing && !jump) {
                  path.lineTo(x, to);
               } else {
                  path.moveTo(x, to);
               }

               drawing = true;
               last = y;
            }

            g.setColor(ORANGE);
            g.setStroke(new BasicStroke(3.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(path);
         }
      } catch (Formula.Wrong e) {
         trouble = "end".equals(e.getMessage()) ? "" : "Check the formula";
      }

      if (!trouble.isEmpty()) {
         Ui.center(g, os.fonts.regular(20.0F), GRAY, trouble, x0 + w * 0.5F, y0 + 34.0F);
      }

      g.setClip(clip);
      String[] signs = {"−", "+"};
      hits.add(x0, y0, w, h, () -> this.dragX = Float.NEGATIVE_INFINITY);
      for (int i = 0; i < 2; i++) {
         float bx = x0 + w - 96.0F + i * 46.0F;
         g.setColor(TOP_KEY);
         g.fill(Ui.round(bx, y0 + h - 48.0F, 40.0F, 40.0F, 20.0F));
         Ui.center(g, os.fonts.regular(28.0F), Color.WHITE, signs[i], bx + 20.0F, y0 + h - 18.0F);
         double by = i == 0 ? 1.0 / 1.6 : 1.6;
         hits.add(bx - 3.0F, y0 + h - 52.0F, 46.0F, 52.0F, () -> this.zoom(by));
      }

      if (this.midX != 0.0 || this.midY != 0.0 || this.unit != 46.0) {
         g.setColor(TOP_KEY);
         g.fill(Ui.round(x0 + 8.0F, y0 + h - 48.0F, 40.0F, 40.0F, 20.0F));
         Ui.center(g, os.fonts.semibold(20.0F), Color.WHITE, "0", x0 + 28.0F, y0 + h - 21.0F);
         hits.add(x0, y0 + h - 52.0F, 52.0F, 52.0F, () -> {
            this.midX = this.midY = 0.0;
            this.unit = 46.0;
         });
      }
   }

   private void zoom(double by) {
      this.unit = Math.max(1.0E-4, Math.min(1.0E6, this.unit * by));
   }

   private void keys(Graphics2D g, PhoneOS os) {
      String[][] all = this.second ? SECOND : KEYS;
      for (int r = 0; r < 7; r++) {
         for (int c = 0; c < 5; c++) {
            String key = all[r][c];
            float x = LEFT + c * (KEY_W + GAP);
            float y = TOP + r * (KEY_H + GAP);
            boolean op = key.equals("=") || r > 2 && c > 2 && r < 6 && !key.equals(DEL) && !key.equals("AC");
            Color fill = op ? ORANGE : r < 3 || r == 6 && c > 1 ? FN_KEY : r == 3 && c > 2 ? TOP_KEY : NUM_KEY;
            if (key.equals("2nd") && this.second) {
               fill = TOP_KEY;
            }

            if (key.equals(this.pressed)) {
               fill = op ? new Color(252, 200, 140) : new Color(130, 130, 134);
            }

            g.setColor(fill);
            g.fill(Ui.round(x, y, KEY_W, KEY_H, KEY_H * 0.5F));
            float cx = x + KEY_W * 0.5F;
            float cy = y + KEY_H * 0.5F;
            switch (key) {
               case DEL -> CalculatorApp.backspace(g, cx, cy);
               case MODE -> CalculatorApp.calcGlyph(g, cx, cy);
               case "+", "−", "×", "÷", "=" -> CalculatorApp.opGlyph(g, key, cx, cy);
               case "Deg" -> {
                  // Calculus only works with radians.
                  boolean fixed = this.tool != Tool.SUM;
                  Ui.center(g, os.fonts.regular(23.0F), fixed ? GRAY : Color.WHITE, fixed || !this.degrees ? "Rad" : "Deg", cx, cy + 8.0F);
               }
               default -> {
                  boolean digit = Character.isDigit(key.charAt(0)) && key.length() == 1 || key.equals(".");
                  float points = digit ? 32.0F : key.equals("‹") || key.equals("›") ? 36.0F : 25.0F;
                  Laid l = new Laid(g, os, key, points, true);
                  l.draw(g, os, points, 0, key.length(), cx - l.x[key.length()] * 0.5F, cy + points * 0.34F, Color.WHITE);
               }
            }
         }
      }
   }

   private String keyAt(float x, float y) {
      int c = (int)Math.floor((x - LEFT + GAP * 0.5F) / (KEY_W + GAP));
      int r = (int)Math.floor((y - TOP + GAP * 0.5F) / (KEY_H + GAP));
      return c < 0 || c > 4 || r < 0 || r > 6 ? "" : (this.second ? SECOND : KEYS)[r][c];
   }

   // ------------------------------------------------------------------ input

   void press(float x, float y) {
      this.pressed = this.keyAt(x, y);
      if (this.placeAt != null && this.placeAt.contains(x, y) && !this.done) {
         this.place.accept(x);
      }
   }

   /** After the taps on what is above the keys. */
   void pressed(float x, float y) {
      if (this.dragX == Float.NEGATIVE_INFINITY) {
         this.dragX = x;
         this.dragY = y;
      }
   }

   boolean drag(float x, float y) {
      if (Float.isNaN(this.dragX)) {
         return false;
      }

      this.midX -= (x - this.dragX) / this.unit;
      this.midY += (y - this.dragY) / this.unit;
      this.dragX = x;
      this.dragY = y;
      return true;
   }

   boolean scroll(float x, float y, double amount) {
      if (this.tool != Tool.GRAPH || y < 254.0F || y > BOTTOM) {
         return false;
      }

      this.zoom(Math.pow(1.2, amount));
      return true;
   }

   /** True when the key for the other modes was let go. */
   boolean release(float x, float y) {
      this.dragX = Float.NaN;
      String key = this.pressed;
      this.pressed = "";
      if (key.isEmpty() || !key.equals(this.keyAt(x, y))) {
         return false;
      } else if (key.equals(MODE)) {
         return true;
      }

      this.input(key);
      return false;
   }

   private void input(String key) {
      switch (key) {
         case "2nd" -> {
            this.second = !this.second;
            return;
         }
         case "Deg" -> {
            if (this.tool == Tool.SUM) {
               this.degrees = !this.degrees;
            }

            return;
         }
         case "‹" -> {
            this.done = false;
            this.now.at -= this.now.before();
         }
         case "›" -> {
            this.done = false;
            this.now.at += this.now.after();
         }
         case DEL -> {
            this.done = false;
            this.now.delete();
         }
         case "AC" -> {
            this.done = false;
            this.now.set("");
         }
         case "=" -> this.equals();
         case "sin", "cos", "tan", "ln", "log", "asin", "acos", "atan", "abs", "√", "∛" -> this.insert(key + "(");
         case "x^2" -> this.insert("^2");
         case "x^3" -> this.insert("^3");
         case "x^y" -> this.insert("^");
         case "1÷x" -> this.insert("^(−1)");
         case "e^x" -> this.insert("e^");
         case "10^x" -> this.insert("10^");
         default -> this.insert(key);
      }

      this.second = false;
   }

   private void insert(String s) {
      if (this.done && this.now == this.sum) {
         this.sum.set("+−×÷^!%".indexOf(s.charAt(0)) >= 0 ? "Ans" : "");
      }

      this.done = false;
      this.now.insert(s);
   }

   private void equals() {
      List<Field> all = this.fields();
      if (this.tool == Tool.SOLVE) {
         if (!this.equation.text.contains("=")) {
            this.equation.insert("=");
         }
      } else if (all.size() > 1) {
         this.now = all.get((all.indexOf(this.now) + 1) % all.size());
         this.now.at = this.now.text.length();
      } else if (this.tool == Tool.SUM && !this.done && !this.sum.text.isEmpty()) {
         double v;
         try {
            Formula.Part p = Formula.read(this.sum.text, this.answer);
            v = Formula.hasX(p) ? Double.NaN : Formula.at(p, 0.0, this.degrees);
         } catch (Formula.Wrong e) {
            return;
         }

         if (Double.isFinite(v)) {
            // Written out, so that it says the same when Ans is another number.
            String text = this.sum.text.replace("Ans", "(" + Numbers.plain(this.answer) + ")");
            this.sum.set(text.length() <= LONGEST ? text : this.sum.text);
            this.lines();
            List<Line> now = this.lines;
            this.answer = v;
            this.linesOf = null;
            this.lines();
            this.lines = now;
            this.done = true;
            this.kept.accept(text, v);
         }
      }
   }

   boolean typed(String text) {
      boolean any = false;
      for (int i = 0; i < text.length(); i++) {
         char c = text.charAt(i);
         String s = switch (c) {
            case '*', '·' -> "×";
            case '/' -> "÷";
            case '-' -> "−";
            case ',' -> ".";
            case 'X' -> "x";
            default -> String.valueOf(c);
         };
         if (s.equals("=")) {
            this.equals();
            any = true;
         } else if ("0123456789.+−×÷^()!%π∞√∛".contains(s) || s.matches("[a-z]") && this.typing || c == 'A' && text.startsWith("Ans", i)) {
            this.insert(s);
            any = true;
            String[] from = {"pi", "sqrt", "cbrt", "inf"};
            String[] to = {"π", "√(", "∛(", "∞"};
            for (int k = 0; k < from.length; k++) {
               int start = this.now.at - from[k].length();
               if (this.now.text.startsWith(from[k], start)) {
                  this.now.text = this.now.text.substring(0, start) + to[k] + this.now.text.substring(this.now.at);
                  this.now.at = start + to[k].length();
               }
            }
         }
      }

      return any;
   }

   boolean pasted(String text) {
      boolean was = this.typing;
      this.typing = true;
      boolean any = this.typed(text.strip().replaceAll("(?<=\\d),(?=\\d{3})", "").replace("²", "^2").replace("³", "^3"));
      this.typing = was;
      return any;
   }

   boolean key(int key, PhoneOS os) {
      if (key == Keys.COPY) {
         return this.copy(os);
      } else if (key == Keys.BACKSPACE) {
         this.input(DEL);
      } else if (key == Keys.LEFT) {
         this.input("‹");
      } else if (key == Keys.RIGHT) {
         this.input("›");
      } else if (key == Keys.HOME) {
         this.now.at = 0;
      } else if (key == Keys.END) {
         this.now.at = this.now.text.length();
      } else if (Keys.enter(key)) {
         this.input("=");
      } else {
         return false;
      }

      return true;
   }
}
