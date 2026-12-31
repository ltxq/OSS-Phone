package dev.ossphone.os;

import dev.ossphone.maths.Formula;
import dev.ossphone.os.apps.CalculatorApp;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import javax.imageio.ImageIO;

/** The calculator's scientific page, used by its keys. With a folder and a language as arguments it leaves pictures there. */
public final class ScienceChecks {
   private static boolean bad;
   private static PhoneOS os;
   private static CalculatorApp app;
   private static Object science;
   private static Path shots;

   private static void check(String what, boolean ok) {
      System.out.println((ok ? "PASS " : "FAIL ") + what);
      bad |= !ok;
   }

   private static BufferedImage draw(String name) throws Exception {
      BufferedImage b = new BufferedImage(PhoneOS.W, PhoneOS.H, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = b.createGraphics();
      Ui.quality(g);
      app.render(g, -1000.0F, -1000.0F, os);
      g.dispose();
      if (shots != null && name != null) {
         ImageIO.write(b, "png", shots.resolve(name + ".png").toFile());
      }

      return b;
   }

   private static Object get(Object of, String name) throws Exception {
      Field f = of.getClass().getDeclaredField(name);
      f.setAccessible(true);
      return f.get(of);
   }

   private static void tap(float x, float y) throws Exception {
      draw(null);
      app.press(x, y, os);
      app.release(x, y, os);
   }

   /** Keys by their place: row and column. */
   private static void keys(int... at) throws Exception {
      for (int k : at) {
         tap(20.0F + (k % 10) * 96.0F + 44.0F, 574.0F + (k / 10) * 66.0F + 29.0F);
      }
   }

   private static void tool(int i) throws Exception {
      tap(20.0F + i * 79.0F + 30.0F, 150.0F);
   }

   private static String text() throws Exception {
      return (String)get(get(science, "now"), "text");
   }

   private static String lines() throws Exception {
      Method m = science.getClass().getDeclaredMethod("lines");
      m.setAccessible(true);
      StringBuilder b = new StringBuilder();
      for (Object l : (List<?>)m.invoke(science)) {
         b.append(get(l, "before")).append(get(l, "formula")).append(get(l, "words")).append('|');
      }

      return b.toString();
   }

   private static void is(String what, String got, String want) {
      check(what + ": " + got, got.equals(want));
   }

   private static void type(String s) {
      app.pasted(s, os);
   }

   public static void main(String[] args) throws Exception {
      shots = args.length > 0 ? Files.createDirectories(Path.of(args[0])) : null;
      System.setProperty("ossphone.data", Files.createTempDirectory("ossphone-science").toString());
      Object loader = net.fabricmc.loader.api.FabricLoader.getInstance();
      for (Field f : loader.getClass().getDeclaredFields()) {
         if (f.getType() == Path.class && f.getName().equals("configDir")) {
            f.setAccessible(true);
            f.set(loader, Files.createTempDirectory("ossphone-config"));
         }
      }

      os = new PhoneOS();
      if (args.length > 1) {
         Lang.use(args[1]);
      }

      app = new CalculatorApp();
      Method mode = null;
      for (Method m : CalculatorApp.class.getDeclaredMethods()) {
         if (m.getName().equals("mode")) {
            mode = m;
         }
      }

      mode.setAccessible(true);
      Object[] modes = mode.getParameterTypes()[0].getEnumConstants();
      mode.invoke(app, modes[1]);
      science = get(app, "science");
      draw("empty");
      // 2 x^y 1 0 =
      keys(51, 21, 50, 60, 64);
      is("2^10 by its keys", lines(), "=1024|");
      draw("power");
      keys(53, 52);
      is("goes on with the answer", text() + " " + lines(), "Ans+3 =1027|");
      keys(64);
      is("and writes it out", text(), "(1024)+3");
      keys(50);
      is("a digit starts another one", text(), "1");
      keys(34, 10, 52, 60, 24, 64);
      is("sin(30) in degrees", text() + " " + lines(), "sin(30) =0.5|");
      keys(1);
      check("in radians: " + lines(), lines().startsWith("=−0.988031624093"));
      keys(1, 34, 10, 33);
      is("sin( goes in one piece", text(), "");
      keys(0, 10, 50, 24);
      is("the second meaning, once", text() + " " + lines(), "asin(1) =90|");
      keys(34, 50, 44, 60);
      is("1÷0", lines(), "Undefined|");
      keys(34, 62);
      check("an x says where to go: " + lines(), lines().startsWith("There is an x"));
      keys(34);
      type("√(2)^2+3!+e^(2x)");
      draw("mixed");
      check("the history has them", get(app, "sums").toString().contains("(1024)+3"));

      tool(1);
      type("x^3×sin(2x)");
      is("d/dx", lines(), "f′(x) =3x^2×sin(2x)+2x^3×cos(2x)|");
      draw("slope");
      keys(64);
      type("0");
      check("d/dx at 0: " + lines(), lines().endsWith("|=0|"));
      keys(64, 34);
      type("(x+1)(x−2)(x^2+4)÷(x^3+x+1)×e^(2x)×sin(x)");
      draw("long");
      tool(2);
      keys(34);
      type("x^2");
      is("the area", lines(), "=0.3333333333|=1÷3|F(x) =x^3÷3+C|");
      draw("area");
      keys(34);
      type("e^(-x^2)");
      keys(64, 34);
      type("-inf");
      keys(64, 34);
      type("∞");
      is("the bell", lines(), "=1.772453851|=√(π)|No antiderivative found with letters.|");
      draw("bell");
      tool(3);
      keys(34);
      type("abs(x)/x");
      check("no limit: " + lines(), lines().startsWith("There is no limit."));
      draw("limit");
      keys(34);
      type("sin(x)/x");
      is("the limit", lines(), "=1|");
      tool(4);
      type("x^2");
      keys(64, 40);
      is("x^2=4", text() + " " + lines(), "x^2=4 x =−2|x =2|");
      draw("solve");
      keys(34);
      type("sin(x)");
      check("many answers: " + lines(), lines().endsWith("There are more.|"));
      draw("many");
      keys(34);
      type("x");
      keys(64);
      type("x");
      is("x=x", lines(), "True for every x|");
      tool(5);
      keys(34);
      type("tan(x)");
      draw("graph");
      keys(34);
      type("x^3÷4−2x");
      BufferedImage a = draw("graph2");
      app.press(200.0F, 400.0F, os);
      app.drag(260.0F, 430.0F, os);
      app.release(260.0F, 430.0F, os);
      app.scroll(200.0F, 400.0F, 2.0, os);
      BufferedImage b = draw("graph3");
      boolean moved = false;
      for (int x = 20; x < 490; x++) {
         moved |= a.getRGB(x, 330) != b.getRGB(x, 330);
      }

      check("the graph moves", moved);
      check("letters only go to the formula once it was tapped", !app.wantsText());
      tap(480.0F, 215.0F);
      check("then they do", app.wantsText());
      app.typed("+", os);
      app.typed("p", os);
      app.typed("i", os);
      is("pi is π", text(), "x^3÷4−2x+π");
      app.key(Keys.LEFT, os);
      app.key(Keys.BACKSPACE, os);
      is("the mark moves", text(), "x^3÷4−2xπ");
      check("Escape first ends typing", app.back(os) && !app.wantsText() && !app.back(os));

      // Whatever is typed: no crash, and never long.
      Random r = new Random(7L);
      String[] bits = {"x", "x", "x", "2", "3", ".", "0", "+", "−", "×", "÷", "^", "^2", "(", ")", "sin(", "cos(", "ln(", "√(", "e^", "!", "%", "π", "∞", "tan(", "abs(", "atan(", "1÷", "=", "Ans"};
      long worst = 0L;
      String slow = "";
      int answers = 0;
      for (int i = 0; i < 4000; i++) {
         StringBuilder s = new StringBuilder();
         for (int n = r.nextInt(14) + 1; n > 0; n--) {
            s.append(bits[r.nextInt(bits.length)]);
         }

         Object field = get(science, new String[]{"sum", "f", "equation"}[i % 3]);
         Method set = field.getClass().getDeclaredMethod("set", String.class);
         set.setAccessible(true);
         set.invoke(field, s.toString());
         Method to = null;
         for (Method m : science.getClass().getDeclaredMethods()) {
            if (m.getName().equals("tool")) {
               to = m;
            }
         }

         to.setAccessible(true);
         to.invoke(science, to.getParameterTypes()[0].getEnumConstants()[i % 3 == 0 ? 0 : i % 3 == 2 ? 4 : new int[]{1, 2, 3, 5}[i / 3 % 4]]);
         long t = System.nanoTime();
         String l = lines();
         t = System.nanoTime() - t;
         answers += l.contains("=") ? 1 : 0;
         if (t > worst && i > 200) {
            worst = t;
            slow = s.toString();
         }

         if (i % 20 == 0) {
            draw(null);
         }
      }

      check("4000 made up formulas, " + answers + " with an answer; the slowest took " + worst / 1_000_000L + " ms: " + slow, worst < 150_000_000L && answers > 150);
      // Long but fair ones.
      long t = System.nanoTime();
      StringBuilder s = new StringBuilder("x");
      while (s.length() < 180) {
         s.append("×sin(x)^2+x×e^x");
      }

      Formula.integrate(Formula.read(s.toString(), 0.0));
      Formula.derive(Formula.read("sin(cos(".repeat(20) + "x", 0.0));
      Formula.derive(Formula.read("x^".repeat(30) + "x", 0.0));
      Formula.integrate(Formula.read("(x+1)(x+2)(x^2+3)(x^3+1)(x+5)(x^4+x)(x+7)(x^2+x+1)", 0.0));
      check("long ones: " + (System.nanoTime() - t) / 1_000_000L + " ms", System.nanoTime() - t < 1_500_000_000L);
      System.exit(bad ? 1 : 0);
   }
}
