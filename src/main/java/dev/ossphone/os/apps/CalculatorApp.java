package dev.ossphone.os.apps;

import dev.ossphone.os.Keys;

import dev.ossphone.os.Icons;
import dev.ossphone.os.PhoneApp;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.List;

/** Calculator that shows the whole expression and respects × ÷ before + −. */
public final class CalculatorApp implements PhoneApp {
   private static final String BACKSPACE = "⌫";
   private static final String MODE = "mode";
   private static final String[][] KEYS = new String[][]{
      {"AC", "+/-", "%", "÷"}, {"7", "8", "9", "×"}, {"4", "5", "6", "−"}, {"1", "2", "3", "+"}, {MODE, "0", ".", "="}
   };
   private static final float SIZE = 106.0F;
   private static final float GAP = 16.0F;
   private static final float LEFT = (PhoneOS.W - 4 * SIZE - 3 * GAP) * 0.5F;
   private static final float TOP = 1030.0F - 5 * SIZE - 4 * GAP;
   private static final Color TOP_KEY = new Color(92, 92, 94);
   private static final Color NUM_KEY = new Color(42, 42, 44);
   private static final Color OP_KEY = new Color(255, 159, 10);
   private final List<String> tokens = new ArrayList<>();
   private String history = "";
   private String result;
   private String pressedKey = "";
   private int revision;

   @Override
   public void render(Graphics2D g, float mx, float my, PhoneOS os) {
      g.setColor(Color.BLACK);
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      Icons.LIST.draw(g, 44.0F, 100.0F, 26.0F, OP_KEY);
      String big = this.result != null ? this.result : (this.tokens.isEmpty() ? "0" : this.expression());
      String small = this.result != null ? this.history : "";
      fitText(g, os.fonts.light(104.0F), Color.WHITE, big, TOP - 34.0F, 30.0F);
      fitText(g, os.fonts.regular(44.0F), new Color(150, 150, 155), small, TOP - 160.0F, 20.0F);

      for (int r = 0; r < 5; r++) {
         for (int c = 0; c < 4; c++) {
            String key = KEYS[r][c];
            float x = LEFT + c * (SIZE + GAP);
            float y = TOP + r * (SIZE + GAP);
            Color fill = c == 3 ? OP_KEY : (r == 0 ? TOP_KEY : NUM_KEY);
            if (key.equals(this.pressedKey)) {
               fill = c == 3 ? new Color(252, 200, 140) : fill.brighter().brighter();
            }

            g.setColor(fill);
            g.fill(new Ellipse2D.Float(x, y, SIZE, SIZE));
            float cx = x + SIZE * 0.5F;
            float cy = y + SIZE * 0.5F;
            String label = key.equals("AC") && !this.tokens.isEmpty() && this.result == null ? BACKSPACE : key;
            if (label.equals(BACKSPACE)) {
               backspace(g, cx, cy);
            } else if (label.equals(MODE)) {
               calcGlyph(g, cx, cy);
            } else if (c == 3) {
               opGlyph(g, label, cx, cy);
            } else {
               Font f = os.fonts.regular(r == 0 ? 40.0F : 46.0F);
               Ui.center(g, f, Color.WHITE, label, cx, cy + (r == 0 ? 14.0F : 16.0F));
            }
         }
      }
   }

   private static void fitText(Graphics2D g, Font font, Color c, String text, float baseline, float minSize) {
      Font f = font;

      while (f.getSize2D() > minSize && Ui.width(g, f, text) > PhoneOS.W - 56) {
         f = f.deriveFont(f.getSize2D() - 4.0F);
      }

      Ui.right(g, f, c, text, PhoneOS.W - 30.0F, baseline);
   }

   private static void backspace(Graphics2D g, float cx, float cy) {
      g.setColor(Color.WHITE);
      g.setStroke(new BasicStroke(3.2F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      Path2D.Float p = new Path2D.Float();
      p.moveTo(cx - 22.0F, cy);
      p.lineTo(cx - 10.0F, cy - 15.0F);
      p.lineTo(cx + 22.0F, cy - 15.0F);
      p.lineTo(cx + 22.0F, cy + 15.0F);
      p.lineTo(cx - 10.0F, cy + 15.0F);
      p.closePath();
      g.draw(p);
      g.draw(new Line2D.Float(cx - 1.0F, cy - 6.0F, cx + 11.0F, cy + 6.0F));
      g.draw(new Line2D.Float(cx + 11.0F, cy - 6.0F, cx - 1.0F, cy + 6.0F));
   }

   private static void calcGlyph(Graphics2D g, float cx, float cy) {
      g.setColor(Color.WHITE);
      g.setStroke(new BasicStroke(3.0F));
      g.draw(Ui.round(cx - 15.0F, cy - 21.0F, 30.0F, 42.0F, 5.0F));
      g.fill(Ui.round(cx - 9.0F, cy - 15.0F, 18.0F, 7.0F, 1.5F));

      for (int r = 0; r < 3; r++) {
         for (int c = 0; c < 3; c++) {
            g.fill(new Ellipse2D.Float(cx - 10.0F + c * 7.5F, cy - 3.0F + r * 7.5F, 4.5F, 4.5F));
         }
      }
   }

   private static void opGlyph(Graphics2D g, String op, float cx, float cy) {
      g.setColor(Color.WHITE);
      g.setStroke(new BasicStroke(4.4F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      float s = 17.0F;
      switch (op) {
         case "+" -> {
            g.draw(new Line2D.Float(cx - s, cy, cx + s, cy));
            g.draw(new Line2D.Float(cx, cy - s, cx, cy + s));
         }
         case "−" -> g.draw(new Line2D.Float(cx - s, cy, cx + s, cy));
         case "×" -> {
            g.draw(new Line2D.Float(cx - s * 0.75F, cy - s * 0.75F, cx + s * 0.75F, cy + s * 0.75F));
            g.draw(new Line2D.Float(cx + s * 0.75F, cy - s * 0.75F, cx - s * 0.75F, cy + s * 0.75F));
         }
         case "÷" -> {
            g.draw(new Line2D.Float(cx - s, cy, cx + s, cy));
            g.fill(new Ellipse2D.Float(cx - 4.0F, cy - 16.0F, 8.0F, 8.0F));
            g.fill(new Ellipse2D.Float(cx - 4.0F, cy + 8.0F, 8.0F, 8.0F));
         }
         default -> {
            g.draw(new Line2D.Float(cx - s, cy - 7.0F, cx + s, cy - 7.0F));
            g.draw(new Line2D.Float(cx - s, cy + 7.0F, cx + s, cy + 7.0F));
         }
      }
   }

   private String expression() {
      StringBuilder b = new StringBuilder();

      for (int i = 0; i < this.tokens.size(); i++) {
         String t = this.tokens.get(i);
         b.append(i > 0 && t.startsWith("-") ? "(" + t + ")" : t);
      }

      return b.toString();
   }

   private String keyAt(float x, float y) {
      for (int r = 0; r < 5; r++) {
         for (int c = 0; c < 4; c++) {
            float kx = LEFT + c * (SIZE + GAP) + SIZE * 0.5F;
            float ky = TOP + r * (SIZE + GAP) + SIZE * 0.5F;
            if (Math.hypot(x - kx, y - ky) <= SIZE * 0.5F) {
               return KEYS[r][c];
            }
         }
      }

      return "";
   }

   @Override
   public boolean press(float x, float y, PhoneOS os) {
      this.pressedKey = this.keyAt(x, y);
      this.revision++;
      return true;
   }

   @Override
   public void release(float x, float y, PhoneOS os) {
      String key = this.pressedKey;
      this.pressedKey = "";
      if (!key.isEmpty() && key.equals(this.keyAt(x, y))) {
         this.input(key);
      }

      this.revision++;
   }

   @Override
   public boolean typed(String text, PhoneOS os) {
      String key = switch (text) {
         case "*", "x" -> "×";
         case "/" -> "÷";
         case "-" -> "−";
         case "," -> ".";
         default -> text;
      };
      if (key.length() == 1 && "0123456789.+×÷−=%".contains(key)) {
         this.input(key);
         this.revision++;
         return true;
      } else {
         return false;
      }
   }

   @Override
   public boolean key(int key, PhoneOS os) {
      if (key == Keys.BACKSPACE) {
         this.input(this.tokens.isEmpty() || this.result != null ? "AC" : BACKSPACE);
      } else if (Keys.enter(key)) {
         this.input("=");
      } else {
         return false;
      }

      this.revision++;
      return true;
   }

   private static boolean isOp(String t) {
      return t.equals("+") || t.equals("−") || t.equals("×") || t.equals("÷");
   }

   private String last() {
      return this.tokens.isEmpty() ? null : this.tokens.get(this.tokens.size() - 1);
   }

   private void input(String key) {
      if (key.equals(MODE)) {
         return;
      }

      if (key.equals("AC")) {
         if (!this.tokens.isEmpty() && this.result == null) {
            key = BACKSPACE;
         } else {
            this.tokens.clear();
            this.result = null;
            this.history = "";
            return;
         }
      }

      String last = this.last();
      switch (key) {
         case BACKSPACE -> {
            if (last != null) {
               String cut = last.substring(0, last.length() - 1);
               this.tokens.remove(this.tokens.size() - 1);
               if (!cut.isEmpty() && !cut.equals("-")) {
                  this.tokens.add(cut);
               }
            }
         }
         case "+", "−", "×", "÷" -> {
            if (this.result != null) {
               this.tokens.clear();
               this.tokens.add(this.result.equals("Error") ? "0" : this.result);
               this.result = null;
            } else if (last == null) {
               this.tokens.add("0");
            } else if (isOp(last)) {
               this.tokens.remove(this.tokens.size() - 1);
            }

            this.tokens.add(key);
         }
         case "%" -> {
            if (last != null && !isOp(last) && !last.endsWith("%") && this.result == null) {
               this.tokens.set(this.tokens.size() - 1, last + "%");
            }
         }
         case "+/-" -> {
            if (this.result != null && !this.result.equals("Error")) {
               this.result = this.result.startsWith("-") ? this.result.substring(1) : "-" + this.result;
            } else if (last != null && !isOp(last)) {
               this.tokens.set(this.tokens.size() - 1, last.startsWith("-") ? last.substring(1) : "-" + last);
            }
         }
         case "=" -> {
            if (last != null && this.result == null) {
               if (isOp(last)) {
                  this.tokens.remove(this.tokens.size() - 1);
               }

               this.history = this.expression();
               this.result = format(evaluate(this.tokens));
            }
         }
         default -> {
            if (this.result != null) {
               this.tokens.clear();
               this.result = null;
               this.history = "";
               last = null;
            }

            if (last == null || isOp(last)) {
               this.tokens.add(key.equals(".") ? "0." : key);
            } else if (!last.endsWith("%")) {
               String digits = last.replace("-", "").replace(".", "");
               if (key.equals(".") && last.contains(".") || digits.length() >= 9) {
                  return;
               }

               this.tokens.set(this.tokens.size() - 1, last.equals("0") && !key.equals(".") ? key : (last.equals("-0") && !key.equals(".") ? "-" + key : last + key));
            }
         }
      }
   }

   private static BigDecimal number(String t) {
      boolean percent = t.endsWith("%");
      BigDecimal v = new BigDecimal(percent ? t.substring(0, t.length() - 1) : t);
      return percent ? v.divide(BigDecimal.valueOf(100)) : v;
   }

   /** × and ÷ first, then + and −. Null on division by zero. */
   static BigDecimal evaluate(List<String> tokens) {
      try {
         List<BigDecimal> terms = new ArrayList<>();
         List<String> adds = new ArrayList<>();
         BigDecimal current = number(tokens.get(0));

         for (int i = 1; i + 1 < tokens.size(); i += 2) {
            String op = tokens.get(i);
            BigDecimal next = number(tokens.get(i + 1));
            switch (op) {
               case "×" -> current = current.multiply(next);
               case "÷" -> {
                  if (next.signum() == 0) {
                     return null;
                  }

                  current = current.divide(next, MathContext.DECIMAL64);
               }
               default -> {
                  terms.add(current);
                  adds.add(op);
                  current = next;
               }
            }
         }

         terms.add(current);
         BigDecimal sum = terms.get(0);

         for (int i = 0; i < adds.size(); i++) {
            sum = adds.get(i).equals("+") ? sum.add(terms.get(i + 1)) : sum.subtract(terms.get(i + 1));
         }

         return sum;
      } catch (RuntimeException var8) {
         return null;
      }
   }

   private static String format(BigDecimal v) {
      if (v == null) {
         return "Error";
      } else {
         BigDecimal r = v.round(new MathContext(10)).stripTrailingZeros();
         String s = r.abs().compareTo(new BigDecimal("1e10")) >= 0 || r.scale() > 9 && r.abs().compareTo(new BigDecimal("1e-9")) < 0
            ? String.format("%.5e", r.doubleValue())
            : r.toPlainString();
         return s.equals("-0") ? "0" : s;
      }
   }

   @Override
   public int stateHash() {
      return this.revision;
   }

   @Override
   public boolean darkStatusBar() {
      return true;
   }
}
