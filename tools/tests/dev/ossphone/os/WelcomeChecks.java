package dev.ossphone.os;

import dev.ossphone.Offline;
import dev.ossphone.OssConfig;
import dev.ossphone.cases.Cases;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

/** The first pages of a new phone. Arguments: a folder for pictures, a language. */
public final class WelcomeChecks {
   private static int bad;
   private static File to;
   private static PhoneOS os;

   private static void check(String what, boolean ok) {
      System.out.println((ok ? "PASS " : "FAIL ") + what);
      bad += ok ? 0 : 1;
   }

   private static void shoot(String name) throws Exception {
      if (to != null) {
         Offline.save(Offline.draw(os, -1000.0F, -1000.0F), to, name);
      }
   }

   private static void tap(float x, float y, double wait) throws Exception {
      os.press(x, y);
      os.release(x, y);
      Offline.run(os, wait);
   }

   private static int page() throws Exception {
      return (int)Offline.get(Offline.get(os, "welcome"), "page");
   }

   private static OssConfig again() throws Exception {
      java.lang.reflect.Field f = OssConfig.class.getDeclaredField("instance");
      f.setAccessible(true);
      f.set(null, null);
      return OssConfig.get();
   }

   public static void main(String[] a) throws Exception {
      Path home = Offline.home();
      Path file = home.resolve("config").resolve("ossphone.json");
      to = a.length > 0 ? new File(a[0]) : null;
      Files.writeString(file, "{\"color\": 2}");
      again().meet();
      check("a phone used before does not show them", !OssConfig.get().welcomes());
      Files.writeString(file, "not json");
      again().meet();
      check("nor one whose settings cannot be read", !OssConfig.get().welcomes());
      for (File f : file.getParent().toFile().listFiles((d, n) -> n.startsWith("ossphone.json"))) {
         f.delete();
      }

      again().meet();
      check("a new one does", OssConfig.get().welcomes());
      again().meet();
      check("and still after a restart halfway", OssConfig.get().welcomes());
      if (a.length > 1) {
         OssConfig.get().setLanguage(a[1]);
         Lang.use(a[1]);
      }

      os = new PhoneOS();
      os.lock();
      Offline.run(os, 0.35);
      shoot("welcome-0a");
      Offline.run(os, 1.2);
      shoot("welcome-0");
      check("it stands before the lock screen", !os.locked() && page() == 0);
      check("escape puts the phone away on the first page", !os.back());
      int still = 0;
      int last = os.stateHash();
      tap(256.0F, 950.0F, 0.12);
      shoot("welcome-1a");
      Offline.run(os, 1.6);
      shoot("welcome-1");
      check("Continue goes on", page() == 1);
      for (int i = 0; i < 40; i++) {
         int h = os.stateHash();
         still += h == last ? 1 : 0;
         last = h;
         Thread.sleep(16L);
      }

      check("nothing is drawn while nothing moves", still > 35);
      if (a.length < 2) {
         tap(200.0F, 286.0F + 64.0F * 2 + 20.0F, 0.5);
         check("a language is chosen", OssConfig.get().language().equals("th"));
         tap(200.0F, 286.0F + 20.0F, 0.1);
      }

      os.key(Keys.RIGHT);
      Offline.run(os, 0.6);
      tap(410.0F, 460.0F, 1.2);
      check("the look is chosen", page() == 2 && OssConfig.get().look() == 2);
      tap(256.0F, 460.0F, 0.6);
      shoot("welcome-2");
      check("dark is dark at once", Ui.dark());
      tap(102.0F, 460.0F, 0.2);
      os.key(Keys.RIGHT);
      Offline.run(os, 0.3);
      shoot("welcome-3a");
      Offline.run(os, 1.2);
      tap(256.0F + 31.0F, 300.0F, 0.2);
      check("the phone's color is chosen", OssConfig.get().color() == 3);
      tap(320.0F, 480.0F, 0.7);
      check("a case is put on, and the color stays", Cases.get().look().cased() && Cases.get().look().phone == 3);
      shoot("welcome-3");
      check("it is in the file", Files.readString(home.resolve("config").resolve("ossphone-case.json")).contains("look"));
      os.key(Keys.RIGHT);
      Offline.run(os, 1.8);
      shoot("welcome-4");
      os.back();
      Offline.run(os, 0.6);
      check("one can go back", page() == 3);
      os.key(Keys.RIGHT);
      Offline.run(os, 0.3);
      os.key(Keys.RIGHT);
      Offline.run(os, 0.35);
      shoot("welcome-5a");
      Offline.run(os, 1.5);
      shoot("welcome-5");
      check("the home screen is not reached through them", !os.showing("settings") && !os.wantsText());
      os.press(256.0F, 950.0F);
      os.release(256.0F, 950.0F);
      Offline.run(os, 0.2);
      shoot("welcome-6a");
      Offline.run(os, 0.6);
      shoot("welcome-6");
      check("then the phone is there, and they do not come back", !OssConfig.get().welcomes() && !again().welcomes() && !os.locked());
      OssConfig.get().welcomeAgain();
      Offline.run(os, 0.3);
      check("unless one asks for them", page() == 0);
      tap(450.0F, 100.0F, 0.7);
      check("they can be skipped", !OssConfig.get().welcomes());
      System.out.println(bad == 0 ? "ALL PASS" : bad + " FAILED");
      System.exit(bad == 0 ? 0 : 1);
   }
}
