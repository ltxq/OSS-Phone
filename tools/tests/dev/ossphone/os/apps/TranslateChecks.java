package dev.ossphone.os.apps;

import dev.ossphone.os.Keys;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.TextArea;
import dev.ossphone.os.Ui;
import dev.ossphone.translate.Language;
import dev.ossphone.translate.Translator;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import javax.imageio.ImageIO;

/** The Translate app with a translator that only pretends. With a folder as argument it leaves pictures there. */
public final class TranslateChecks {
   private static boolean failed;
   private static Path shots;
   private static PhoneOS os;

   /** Answers when it is told to. */
   private static final class Pretend implements Translator {
      final Set<Language> here = EnumSet.of(Language.ENGLISH, Language.THAI);
      State state = State.IDLE;
      int asked;

      @Override
      public void ask(Language from, Language to, String text) {
         this.asked++;
         this.state = new State(Stage.WORKING, from, to, text, "", 0.0F, null);
      }

      void is(Stage stage, String result, float got, Trouble why) {
         this.state = new State(stage, this.state.from(), this.state.to(), this.state.text(), result, got, why);
      }

      @Override
      public State state() {
         return this.state;
      }

      @Override
      public boolean has(Language language) {
         return this.here.contains(language);
      }

      @Override
      public void tick() {
      }
   }

   private static void check(String what, boolean ok) {
      System.out.println((ok ? "ok   " : "FAIL ") + what);
      failed |= !ok;
   }

   private static void draw(TranslateApp app, String name) throws Exception {
      BufferedImage img = new BufferedImage(PhoneOS.W, PhoneOS.H, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = img.createGraphics();
      Ui.quality(g);
      app.render(g, -1.0F, -1.0F, os);
      g.dispose();
      if (shots != null && name != null) {
         ImageIO.write(img, "png", shots.resolve(name + ".png").toFile());
      }
   }

   private static void click(TranslateApp app, float x, float y) throws Exception {
      draw(app, null);
      app.press(x, y, os);
   }

   private static void pause(TranslateApp app) throws Exception {
      Thread.sleep(380L);
      app.background(os);
   }

   private static Object get(Object of, String name) throws Exception {
      Field f = of.getClass().getDeclaredField(name);
      f.setAccessible(true);
      return f.get(of);
   }

   public static void main(String[] args) throws Exception {
      shots = args.length > 0 ? Files.createDirectories(Path.of(args[0])) : null;
      Locale.setDefault(Locale.of("th", "TH"));
      Path home = Files.createTempDirectory("ossphone-translate");
      System.setProperty("ossphone.data", home.resolve("data").toString());
      System.setProperty("ossphone.photos", Files.createDirectories(home.resolve("photos")).toString());
      Object loader = net.fabricmc.loader.api.FabricLoader.getInstance();
      for (Field f : loader.getClass().getDeclaredFields()) {
         if (f.getType() == Path.class && f.getName().equals("configDir")) {
            f.setAccessible(true);
            f.set(loader, Files.createDirectories(home.resolve("config")));
         }
      }

      os = new PhoneOS();
      languages();
      lines();
      app();
      System.exit(failed ? 1 : 0);
   }

   private static void languages() {
      check("Thai is Thai", Language.THAI.fits("สวัสดี steve") && !Language.ENGLISH.fits("สวัสดีครับ ok"));
      check("English is not Thai", Language.ENGLISH.fits("hello") && !Language.THAI.fits("hello"));
      check("Japanese may have Chinese letters", Language.JAPANESE.fits("明日一緒に遊ぶ") && !Language.CHINESE.fits("明日一緒に遊ぶ") && Language.CHINESE.fits("明天一起玩"));
      check("numbers fit any", Language.THAI.fits("123 !?") && Language.KOREAN.fits(""));
      check("the computer's language", Language.ofComputer() == Language.THAI);
   }

   private static void lines() {
      TextArea a = new TextArea(1000);
      Graphics2D g = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB).createGraphics();
      String text = "ช่วยเอาไม้มาให้หน่อยเดี๋ยวจะสร้างบ้านหลังใหญ่ริมน้ำ\n\n" + "w".repeat(80) + "\nand the last line of it all";
      a.set(text);
      a.draw(g, os.fonts.thai(28.0F), Ui.LABEL, Ui.BLUE, 0.0F, 0.0F, 300.0F, 200.0F, 40.0F, true);
      for (int i = 0; i < 40; i++) {
         a.key(Keys.UP);
      }

      check("up to the start", a.edit.caret() == 0);
      int steps = 0;
      int before = -1;
      boolean on = true;
      while (a.edit.caret() < text.length() && steps < 60) {
         a.key(Keys.DOWN);
         on &= a.edit.caret() > before;
         before = a.edit.caret();
         steps++;
      }

      check("down line by line to the end: " + steps, on && a.edit.caret() == text.length() && steps > 8);
      a.key(Keys.ALL);
      a.edit.insert("x");
      check("all of it replaced", a.edit.text().equals("x"));
   }

   private static void app() throws Exception {
      Pretend t = new Pretend();
      TranslateApp app = new TranslateApp(() -> t);
      app.opened(os);
      draw(app, "1_empty");
      check("does not take the keys at first", !app.wantsText() && !app.typed("e", os));
      click(app, 200.0F, 400.0F);
      check("a click, and it is written in", app.wantsText() && app.typed("ช่วยเอาไม้มาให้หน่อย เดี๋ยวจะสร้างบ้าน", os));
      app.background(os);
      check("not asked in the middle of writing", t.asked == 0);
      pause(app);
      check("asked after a pause, once", t.asked == 1 && t.state.from() == Language.THAI && t.state.to() == Language.ENGLISH);
      app.background(os);
      check("and not again", t.asked == 1);
      t.is(Translator.Stage.DONE, "Please bring some wood. I'll build a house", 1.0F, null);
      draw(app, "2_done");

      click(app, 256.0F, 188.0F);
      check("swapped, with what was translated", ((TextArea)get(app, "area")).edit.text().startsWith("Please bring") && get(app, "from") == Language.ENGLISH);
      pause(app);
      check("and asked the other way", t.state.from() == Language.ENGLISH && t.state.to() == Language.THAI);
      t.is(Translator.Stage.DONE, "กรุณานำไม้มาให้ ฉันจะสร้างบ้าน", 1.0F, null);

      click(app, 200.0F, 400.0F);
      app.key(Keys.ALL, os);
      app.typed("มีเพชรกี่เม็ด", os);
      pause(app);
      check("written in the other language: turned round", t.state.from() == Language.THAI && t.state.to() == Language.ENGLISH);
      t.is(Translator.Stage.DONE, "How many diamonds do you have?", 1.0F, null);

      click(app, 410.0F, 188.0F);
      draw(app, "3_languages");
      app.scroll(200.0F, 500.0F, -8.0, os);
      draw(app, "4_languages_down");
      app.scroll(200.0F, 500.0F, 50.0, os);
      // The first two are here; then the title, and the languages from Arabic on: Japanese is the 19th.
      app.scroll(200.0F, 500.0F, -10.0, os);
      draw(app, null);
      float down = (float)get(app, "scroll");
      float y = 160.0F - down + 38.0F + 2 * Ui.ROW + 12.0F + 38.0F + 18 * Ui.ROW + 20.0F;
      app.press(200.0F, y, os);
      check("Japanese chosen: " + get(app, "to"), get(app, "to") == Language.JAPANESE);
      int asked = t.asked;
      app.background(os);
      check("nothing is loaded without asking", t.asked == asked);
      draw(app, "5_get");
      click(app, 110.0F, 1000.0F);
      check("the button gets it", t.asked == asked + 1);
      t.is(Translator.Stage.GETTING, "", 0.43F, null);
      draw(app, "6_getting");
      t.is(Translator.Stage.FAILED, "", 0.0F, Translator.Trouble.NO_BROWSER);
      draw(app, "7_no_browser");
      click(app, 70.0F, 1000.0F);
      check("tries again", t.asked == asked + 2);
      t.here.add(Language.JAPANESE);
      t.is(Translator.Stage.DONE, "ダイヤモンドは何個ありますか？", 1.0F, null);
      draw(app, null);
      click(app, 200.0F, 400.0F);
      app.key(Keys.ALL, os);
      app.typed("พรุ่งนี้เล่นด้วยกันไหม เราจะไปเนเธอร์กัน เอาหินออบซิเดียนมาด้วยนะ แล้วก็อย่าลืมเกราะเพชรกับแอปเปิลทอง เจอกันหน้าบ้านตอนสองทุ่ม ถ้ามาช้าจะไม่รอแล้ว", os);
      draw(app, "8_long");
      app.key(Keys.ENTER, os);
      check("Enter asks at once", t.state.text().startsWith("พรุ่งนี้") && !app.wantsText());
      t.is(Translator.Stage.DONE, "明日一緒に遊びませんか？", 1.0F, null);
      app.closed();

      TranslateApp again = new TranslateApp(() -> t);
      again.opened(os);
      click(again, 465.0F, 118.0F);
      draw(again, "9_history");
      click(again, 200.0F, 210.0F);
      check("languages and history are kept", get(again, "to") == Language.JAPANESE && ((TextArea)get(again, "area")).edit.text().startsWith("พรุ่งนี้"));
      check("back leaves the app", !again.back(os));
   }
}
