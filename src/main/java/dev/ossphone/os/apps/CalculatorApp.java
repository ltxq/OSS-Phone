package dev.ossphone.os.apps;

import dev.ossphone.os.Lang;
import dev.ossphone.os.Keys;

import dev.ossphone.os.Device;
import dev.ossphone.os.Hits;
import dev.ossphone.os.Icons;
import dev.ossphone.os.Menu;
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

/** Calculator that shows the whole expression and respects × ÷ before + −; also counts stacks of items and finds the other end of a Nether portal. The scientific page is {@link Scientific}. */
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
   private static final Color GRAY = new Color(150, 150, 155);
   private static final int KEPT = 60;

   private enum Mode {
      BASIC, SCIENCE, STACKS, PORTAL
   }

   private record Sum(String text, String result) {
   }

   private final Hits hits = new Hits();
   private final Scientific science = new Scientific(this::keep);
   private Mode mode = Mode.BASIC;
   /** The newest first. */
   private List<Sum> sums;
   private boolean listing;
   private float scrollY;
   private int stack = 64;
   /** X and Z as typed. */
   private final String[] at = {"0", "0"};
   private int field;
   private boolean fresh = true;
   private boolean fromNether;

   private static java.nio.file.Path file() {
      return Device.get().dataDir().resolve("calculator.txt");
   }

   private List<Sum> sums() {
      if (this.sums == null) {
         List<Sum> read = new ArrayList<>();
         try {
            for (String line : java.nio.file.Files.readAllLines(file())) {
               int i = line.lastIndexOf('=');
               if (i > 0 && i < line.length() - 1) {
                  read.add(new Sum(line.substring(0, i), line.substring(i + 1)));
               }
            }
         } catch (java.io.IOException | RuntimeException e) {
            // None yet.
         }

         this.sums = read;
      }

      return this.sums;
   }

   private void keep(String text, double v) {
      List<Sum> next = new ArrayList<>(this.sums());
      next.add(0, new Sum(text, format(new BigDecimal(v))));
      this.keep(next.size() > KEPT ? new ArrayList<>(next.subList(0, KEPT)) : next);
   }

   private void keep(List<Sum> next) {
      this.sums = next;
      this.revision++;
      StringBuilder b = new StringBuilder();
      for (Sum s : next) {
         b.append(s.text).append('=').append(s.result).append('\n');
      }

      try {
         dev.ossphone.SafeFile.write(file(), b.toString());
      } catch (java.io.IOException | RuntimeException e) {
         // It stays until the game ends, then.
      }
   }

   /** What the display stands for, or null. */
   private BigDecimal value() {
      if (this.result != null) {
         return this.result.equals("Error") ? null : new BigDecimal(this.result);
      } else if (this.tokens.isEmpty()) {
         return BigDecimal.ZERO;
      }

      List<String> t = isOp(this.last()) ? this.tokens.subList(0, this.tokens.size() - 1) : this.tokens;
      return t.isEmpty() ? BigDecimal.ZERO : evaluate(t);
   }

   private void copy(PhoneOS os) {
      String s;
      if (this.mode == Mode.PORTAL) {
         s = this.other(0) + " " + this.other(1);
      } else {
         BigDecimal v = this.value();
         if (v == null) {
            return;
         }

         s = format(v);
      }

      Device.get().copy(s);
      os.undo(Lang.f("Copied {}", s), null);
   }

   private void modes(PhoneOS os) {
      os.show(new Menu().add(this.mode != Mode.BASIC, "Calculator", Icons.GRID, () -> this.mode(Mode.BASIC)).add(this.mode != Mode.SCIENCE, "Scientific", Icons.COMPOSE, () -> this.mode(Mode.SCIENCE)).add(this.mode != Mode.STACKS, "Stacks of Items", Icons.LAYERS, () -> this.mode(Mode.STACKS))
         .add(this.mode != Mode.PORTAL, "Nether Portal", Icons.GLOBE, () -> this.mode(Mode.PORTAL)), this.mode == Mode.SCIENCE ? PhoneOS.W - 60.0F : LEFT + 20.0F, this.mode == Mode.SCIENCE ? 640.0F : 900.0F);
   }

   private void mode(Mode to) {
      this.mode = to;
      this.fresh = true;
      this.pressedKey = "";
      this.science.typing(false);
      this.revision++;
   }

   private void stacks(Graphics2D g, PhoneOS os, String big) {
      fitText(g, os.fonts.light(84.0F), Color.WHITE, big, 206.0F, 28.0F);
      BigDecimal v = this.value();
      float y = 232.0F;
      Ui.card(g, y, 186.0F, Ui.DARK_CARD);
      this.hits.hold(0.0F, 130.0F, PhoneOS.W, 290.0F, () -> new Menu().add("Copy", Icons.COPY, () -> this.copy(os)));
      Ui.text(g, os.fonts.regular(20.0F), GRAY, "One stack is", Ui.INSET + 18.0F, y + 38.0F);
      int[] sizes = {64, 16, 1};
      for (int i = 0; i < 3; i++) {
         float x = PhoneOS.W - Ui.INSET - 196.0F + i * 62.0F;
         int n = sizes[i];
         g.setColor(n == this.stack ? OP_KEY : TOP_KEY);
         g.fill(Ui.round(x, y + 12.0F, 54.0F, 38.0F, 19.0F));
         Ui.center(g, os.fonts.semibold(19.0F), Color.WHITE, String.valueOf(n), x + 27.0F, y + 38.0F);
         this.hits.add(x - 4.0F, y, 62.0F, 60.0F, () -> this.stack = n);
      }

      if (v == null || v.signum() < 0 || v.compareTo(BigDecimal.valueOf(1_000_000_000L)) > 0) {
         Ui.text(g, os.fonts.regular(22.0F), Color.WHITE, "Type how many items.", Ui.INSET + 18.0F, y + 92.0F);
         return;
      }

      // Half an item still needs a whole one.
      long n = v.setScale(0, java.math.RoundingMode.CEILING).longValueExact();
      long full = n / this.stack;
      long rest = n % this.stack;
      Font f = os.fonts.semibold(24.0F);
      Ui.text(g, f, Color.WHITE, Ui.fit(g, f, this.stack == 1 ? count(n, "item") : count(full, "stack") + (rest > 0L ? " + " + rest : ""), PhoneOS.W - 90.0F), Ui.INSET + 18.0F, y + 88.0F);
      long slots = full + (rest > 0L ? 1L : 0L);
      long boxes = slots / 27L;
      long left = slots % 27L;
      Font s = os.fonts.regular(19.0F);
      Ui.text(g, s, Color.WHITE, count(slots, "slot") + " in all", Ui.INSET + 18.0F, y + 120.0F);
      Ui.text(g, s, GRAY, boxes == 0L ? "Shulker boxes or chests: less than 1" : "Shulker boxes or chests: " + boxes + (left > 0L ? " and " + count(left, "slot") : ""), Ui.INSET + 18.0F, y + 146.0F);
      Ui.text(g, s, GRAY, slots <= 54L ? "Double chests: 1 is enough" : "Double chests: " + (slots + 53L) / 54L, Ui.INSET + 18.0F, y + 172.0F);
   }

   private static String count(long n, String what) {
      return String.format(java.util.Locale.ENGLISH, "%,d ", n) + what + (n == 1L ? "" : "s");
   }

   private long number(int i) {
      return this.at[i].equals("-") ? 0L : Long.parseLong(this.at[i]);
   }

   /** The same place on the other side: 8 blocks there are one here. */
   private long other(int i) {
      return this.fromNether ? this.number(i) * 8L : Math.floorDiv(this.number(i), 8L);
   }

   private void portal(Graphics2D g, PhoneOS os) {
      float half = PhoneOS.W * 0.5F;
      for (int side = 0; side < 2; side++) {
         boolean nether = side == 0 == this.fromNether;
         float y = side == 0 ? 134.0F : 286.0F;
         g.setColor(nether ? new Color(74, 22, 24) : new Color(22, 58, 38));
         g.fill(Ui.round(Ui.INSET, y, PhoneOS.W - Ui.INSET * 2.0F, 134.0F, 20.0F));
         Ui.text(g, os.fonts.semibold(19.0F), Color.WHITE, nether ? "Nether" : "Overworld", Ui.INSET + 18.0F, y + 34.0F);
         for (int i = 0; i < 2; i++) {
            float x = Ui.INSET + 18.0F + i * 224.0F;
            Ui.text(g, os.fonts.semibold(20.0F), GRAY, i == 0 ? "X" : "Z", x, y + 94.0F);
            String s = side == 0 ? this.at[i] : String.valueOf(this.other(i));
            Font f = os.fonts.regular(40.0F);
            while (f.getSize2D() > 18.0F && Ui.width(g, f, s) > 176.0F) {
               f = f.deriveFont(f.getSize2D() - 2.0F);
            }

            Ui.text(g, f, side == 0 && i == this.field ? OP_KEY : Color.WHITE, s, x + 26.0F, y + 98.0F);
            if (side == 0) {
               int which = i;
               if (i == this.field) {
                  g.setColor(OP_KEY);
                  g.fill(Ui.round(x + 26.0F, y + 112.0F, 170.0F, 3.0F, 1.5F));
               }

               this.hits.add(x - 10.0F, y + 46.0F, 222.0F, 84.0F, () -> {
                  this.field = which;
                  this.fresh = true;
               });
            } else {
               this.hits.hold(Ui.INSET, y, PhoneOS.W - Ui.INSET * 2.0F, 134.0F, () -> new Menu().add("Copy", Icons.COPY, () -> this.copy(os)));
            }
         }
      }

      g.setColor(OP_KEY);
      g.fill(new Ellipse2D.Float(half - 25.0F, 252.0F, 50.0F, 50.0F));
      Icons.ARROW_UP.draw(g, half - 8.0F, 277.0F, 26.0F, Color.WHITE);
      Icons.ARROW_DOWN.draw(g, half + 8.0F, 277.0F, 26.0F, Color.WHITE);
      this.hits.add(half - 32.0F, 246.0F, 64.0F, 62.0F, () -> {
         String x = String.valueOf(this.other(0));
         this.at[1] = String.valueOf(this.other(1));
         this.at[0] = x;
         this.fromNether = !this.fromNether;
         this.fresh = true;
      });
      Ui.right(g, os.fonts.semibold(18.0F), OP_KEY, "I'm here", PhoneOS.W - Ui.INSET - 18.0F, 168.0F);
      this.hits.add(PhoneOS.W - 150.0F, 134.0F, 150.0F, 46.0F, () -> {
         Device.World w = Device.get().world();
         this.fromNether = w.dimension().equals("Nether");
         this.at[0] = String.valueOf(w.x());
         this.at[1] = String.valueOf(w.z());
         this.fresh = true;
      });
   }

   /** The keys while a portal is looked for. */
   private void portalKey(String key) {
      String now = this.at[this.field];
      switch (key) {
         case "AC" -> {
            this.at[this.field] = "0";
            this.fresh = true;
         }
         case BACKSPACE -> this.at[this.field] = now.length() < 2 || now.length() == 2 && now.startsWith("-") ? "0" : now.substring(0, now.length() - 1);
         case "+/-", "−" -> this.at[this.field] = now.startsWith("-") ? now.substring(1) : now.equals("0") ? now : "-" + now;
         case "=" -> {
            this.field = 1 - this.field;
            this.fresh = true;
         }
         default -> {
            if (key.length() == 1 && Character.isDigit(key.charAt(0)) && (this.fresh || now.length() < 9)) {
               this.at[this.field] = this.fresh || now.equals("0") ? key : now + key;
               this.fresh = false;
            }
         }
      }
   }

   private void history(Graphics2D g, PhoneOS os) {
      List<Sum> all = this.sums();
      float rowH = 88.0F;
      this.scrollY = Math.max(0.0F, Math.min(this.scrollY, 130.0F + all.size() * rowH - 1030.0F));
      float y = 130.0F - this.scrollY;
      Font f = os.fonts.regular(32.0F);
      for (Sum s : List.copyOf(all)) {
         if (y > 40.0F && y < PhoneOS.H) {
            Ui.right(g, os.fonts.regular(19.0F), GRAY, Ui.fit(g, os.fonts.regular(19.0F), s.text, PhoneOS.W - 50.0F), PhoneOS.W - Ui.MARGIN, y + 32.0F);
            Ui.right(g, f, Color.WHITE, s.result, PhoneOS.W - Ui.MARGIN, y + 68.0F);
            g.setColor(new Color(56, 56, 58));
            g.fillRect((int)Ui.MARGIN, (int)(y + rowH) - 1, PhoneOS.W, 1);
            this.hits.add(0.0F, y, PhoneOS.W, rowH, () -> {
               if (this.mode == Mode.SCIENCE) {
                  this.listing = false;
                  this.science.load(s.text);
                  return;
               }

               this.tokens.clear();
               this.history = s.text;
               this.result = s.result;
               this.tokens.add(s.result);
               this.listing = false;
               if (this.mode == Mode.PORTAL) {
                  this.mode = Mode.BASIC;
               }
            });
            this.hits.hold(0.0F, y, PhoneOS.W, rowH, () -> new Menu().add("Copy", Icons.COPY, () -> {
               Device.get().copy(s.result);
               os.undo(Lang.f("Copied {}", s.result), null);
            }).red("Delete", Icons.TRASH, () -> {
               List<Sum> next = new ArrayList<>(this.sums());
               next.remove(s);
               this.swap(os, next, "Deleted");
            }));
         }

         y += rowH;
      }

      if (all.isEmpty()) {
         Ui.center(g, os.fonts.semibold(23.0F), Color.WHITE, "No History", PhoneOS.W * 0.5F, 480.0F);
      }

      g.setColor(Color.BLACK);
      g.fillRect(0, 0, PhoneOS.W, 126);
      this.hits.add(0.0F, 0.0F, PhoneOS.W, 126.0F, () -> {
      });
      Ui.center(g, os.fonts.semibold(21.0F), Color.WHITE, "History", PhoneOS.W * 0.5F, 107.0F);
      Ui.right(g, os.fonts.semibold(21.0F), OP_KEY, "Done", PhoneOS.W - Ui.MARGIN, 107.0F);
      this.hits.add(PhoneOS.W - 110.0F, 70.0F, 110.0F, 56.0F, () -> this.listing = false);
      if (!all.isEmpty()) {
         Ui.text(g, os.fonts.regular(21.0F), OP_KEY, Lang.of("Clear", "Clear (list)"), Ui.MARGIN, 107.0F);
         this.hits.add(0.0F, 70.0F, 110.0F, 56.0F, () -> this.swap(os, new ArrayList<>(), "History cleared"));
      }
   }

   private void swap(PhoneOS os, List<Sum> next, String said) {
      List<Sum> old = this.sums();
      this.keep(next);
      os.undo(said, () -> this.keep(old));
   }

   @Override
   public Menu menu(float x, float y, PhoneOS os) {
      return this.hits.menu(x, y);
   }

   @Override
   public void scroll(float x, float y, double amount, PhoneOS os) {
      if (this.listing) {
         this.scrollY -= (float)amount * 88.0F;
         this.revision++;
      } else if (this.mode == Mode.SCIENCE && this.science.scroll(x, y, amount)) {
         this.revision++;
      }
   }

   @Override
   public void drag(float x, float y, PhoneOS os) {
      if (this.mode == Mode.SCIENCE && !this.listing && this.science.drag(x, y)) {
         this.revision++;
      }
   }

   @Override
   public boolean wantsText() {
      return this.mode == Mode.SCIENCE && !this.listing && this.science.typing();
   }

   @Override
   public void closed() {
      this.science.typing(false);
   }

   @Override
   public boolean back(PhoneOS os) {
      if (this.wantsText()) {
         this.science.typing(false);
         this.revision++;
         return true;
      }

      boolean was = this.listing;
      this.listing = false;
      this.revision++;
      return was;
   }

   @Override
   public boolean pasted(String text, PhoneOS os) {
      if (this.mode == Mode.SCIENCE) {
         this.revision++;
         return !this.listing && this.science.pasted(text);
      }

      // "1,234" and "x = 12" are numbers, too.
      java.util.regex.Matcher m = java.util.regex.Pattern.compile("-?\\d{1,9}(\\.\\d{1,9})?").matcher(text.replaceAll("(?<=\\d),(?=\\d{3})", ""));
      if (this.listing || !m.find()) {
         return false;
      }

      if (this.mode == Mode.PORTAL) {
         // Two of them: X and Z; three as F3+C and /tp write them: X Y Z.
         List<String> n = new ArrayList<>();
         do {
            n.add(new BigDecimal(m.group()).setScale(0, java.math.RoundingMode.FLOOR).toPlainString());
         } while (m.find());
         if (n.size() == 1) {
            this.at[this.field] = n.get(0);
         } else {
            this.at[0] = n.get(0);
            this.at[1] = n.get(n.size() == 2 ? 1 : 2);
         }

         this.fresh = true;
      } else {
         if (this.result != null) {
            this.tokens.clear();
            this.result = null;
            this.history = "";
         } else if (!this.tokens.isEmpty() && !isOp(this.last())) {
            this.tokens.remove(this.tokens.size() - 1);
         }

         this.tokens.add(m.group());
      }

      this.revision++;
      return true;
   }

   @Override
   public void render(Graphics2D g, float mx, float my, PhoneOS os) {
      this.hits.clear();
      g.setColor(Color.BLACK);
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      if (this.listing) {
         this.history(g, os);
         return;
      }

      Icons.LIST.draw(g, 44.0F, 100.0F, 26.0F, OP_KEY);
      this.hits.add(0.0F, 66.0F, 90.0F, 64.0F, () -> {
         this.listing = true;
         this.scrollY = 0.0F;
      });
      if (this.mode != Mode.BASIC) {
         Ui.center(g, os.fonts.semibold(21.0F), Color.WHITE, this.mode == Mode.SCIENCE ? "Scientific" : this.mode == Mode.STACKS ? "Stacks of Items" : "Nether Portal", PhoneOS.W * 0.5F, 107.0F);
      }

      if (this.mode == Mode.SCIENCE) {
         this.science.render(g, os, this.hits);
         return;
      }

      String big = this.result != null ? this.result : (this.tokens.isEmpty() ? "0" : this.expression());
      String small = this.result != null ? this.history : "";
      if (this.mode == Mode.BASIC) {
         fitText(g, os.fonts.light(104.0F), Color.WHITE, big, TOP - 34.0F, 30.0F);
         fitText(g, os.fonts.regular(44.0F), GRAY, small, TOP - 160.0F, 20.0F);
         this.hits.hold(0.0F, 132.0F, PhoneOS.W, TOP - 142.0F, () -> new Menu().add("Copy", Icons.COPY, () -> this.copy(os)));
      } else if (this.mode == Mode.STACKS) {
         this.stacks(g, os, big);
      } else {
         this.portal(g, os);
      }

      for (int r = 0; r < 5; r++) {
         for (int c = 0; c < 4; c++) {
            String key = KEYS[r][c];
            float x = LEFT + c * (SIZE + GAP);
            float y = TOP + r * (SIZE + GAP);
            Color fill = c == 3 ? OP_KEY : (r == 0 ? TOP_KEY : NUM_KEY);
            if (key.equals(this.pressedKey)) {
               fill = c == 3 ? new Color(252, 200, 140) : fill.brighter().brighter();
            }

            boolean idle = this.mode == Mode.PORTAL && (c == 3 && r < 4 || key.equals("%") || key.equals("."));
            g.setColor(idle ? Ui.alpha(fill, 90) : fill);
            g.fill(new Ellipse2D.Float(x, y, SIZE, SIZE));
            float cx = x + SIZE * 0.5F;
            float cy = y + SIZE * 0.5F;
            String label = key.equals("AC") && (this.mode == Mode.PORTAL ? !this.fresh : !this.tokens.isEmpty() && this.result == null) ? BACKSPACE : key;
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

   static void backspace(Graphics2D g, float cx, float cy) {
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

   static void calcGlyph(Graphics2D g, float cx, float cy) {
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

   static void opGlyph(Graphics2D g, String op, float cx, float cy) {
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
      boolean science = this.mode == Mode.SCIENCE && !this.listing;
      this.pressedKey = this.listing || science ? "" : this.keyAt(x, y);
      if (science) {
         this.science.press(x, y);
      }

      this.hits.press(x, y);
      if (science) {
         this.science.pressed(x, y);
      }

      this.revision++;
      return true;
   }

   @Override
   public void release(float x, float y, PhoneOS os) {
      String key = this.pressedKey;
      this.pressedKey = "";
      if (this.mode == Mode.SCIENCE && !this.listing && this.science.release(x, y)) {
         this.modes(os);
      }

      if (!key.isEmpty() && key.equals(this.keyAt(x, y))) {
         if (key.equals(MODE)) {
            this.modes(os);
         } else {
            this.input(key);
         }
      }

      this.revision++;
   }

   @Override
   public boolean typed(String text, PhoneOS os) {
      if (this.listing) {
         return false;
      } else if (this.mode == Mode.SCIENCE) {
         this.revision++;
         return this.science.typed(text);
      }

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
      if (this.listing) {
         return false;
      } else if (this.mode == Mode.SCIENCE) {
         this.revision++;
         return this.science.key(key, os);
      } else if (key == Keys.COPY) {
         this.copy(os);
      } else if (key == Keys.BACKSPACE) {
         this.input(this.mode == Mode.PORTAL ? BACKSPACE : this.tokens.isEmpty() || this.result != null ? "AC" : BACKSPACE);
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
      if (this.mode == Mode.PORTAL) {
         this.portalKey(key.equals("AC") && !this.fresh ? BACKSPACE : key);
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
               if (this.tokens.size() > 1 && !this.result.equals("Error")) {
                  List<Sum> next = new ArrayList<>(this.sums());
                  next.add(0, new Sum(this.history, this.result));
                  this.keep(next.size() > KEPT ? new ArrayList<>(next.subList(0, KEPT)) : next);
               }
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
      return this.revision * 31 + this.hits.revision();
   }

   @Override
   public boolean darkStatusBar() {
      return true;
   }
}
