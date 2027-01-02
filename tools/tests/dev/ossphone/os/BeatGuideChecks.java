package dev.ossphone.os;

import dev.ossphone.Offline;
import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

/** NiaMania tells where there are songs and how they get in. Give a folder for the pictures and the languages. */
public final class BeatGuideChecks {
   private static boolean bad;

   private static void check(String what, boolean ok) {
      System.out.println((ok ? "PASS " : "FAIL ") + what);
      bad |= !ok;
   }

   public static void main(String[] a) throws Exception {
      Offline.home();
      List<String> links = new ArrayList<>();
      List<String> picks = new ArrayList<>();
      DemoDevice demo = new DemoDevice();
      Device.set((Device)Proxy.newProxyInstance(Device.class.getClassLoader(), new Class<?>[]{Device.class}, (p, m, args) -> {
         if (m.getName().equals("openLink")) {
            links.add((String)args[0]);
            return null;
         }

         if (m.getName().equals("pickFiles")) {
            picks.add(String.join(",", (String[])args[1]));
            return null;
         }

         try {
            m.setAccessible(true);
            return m.invoke(demo, args);
         } catch (InvocationTargetException e) {
            throw e.getCause();
         }
      }));
      for (int k = 1; k < Math.max(2, a.length); k++) {
         String lang = a.length > 1 ? a[k] : "en";
         Lang.use(lang);
         PhoneOS os = Offline.phone();
         os.setInstalled("niamania", true);
         os.openApp("niamania");
         Offline.run(os, 1.5);
         PhoneApp app = Offline.app(os);
         links.clear();
         picks.clear();
         Offline.shot(os, new File(a[0]), lang + "-empty");
         os.press(150.0F, 860.0F);
         os.release(150.0F, 860.0F);
         check(lang + " the website opens", links.size() == 1 && links.get(0).startsWith("https://osu.ppy.sh/beatmapsets"));
         os.press(360.0F, 860.0F);
         os.release(360.0F, 860.0F);
         Offline.run(os, 0.3);
         check(lang + " the guide opens", Offline.get(app, "page").toString().equals("GUIDE"));
         Offline.shot(os, new File(a[0]), lang + "-guide1");
         float most = (Float)Offline.get(app, "most");
         check(lang + " it can be scrolled " + most, most > 0.0F);
         for (int i = 0; i < 40; i++) {
            os.scroll(256.0F, 700.0F, 3.0);
            Offline.run(os, 0.02);
         }

         check(lang + " to its end", Math.abs((Float)Offline.get(app, "scroll") - most) < 1.0F);
         Offline.shot(os, new File(a[0]), lang + "-guide2");
         os.back();
         Offline.run(os, 0.2);
         check(lang + " and back to the songs", Offline.get(app, "page").toString().equals("SHELF") && (Float)Offline.get(app, "scroll") == 0.0F);
         os.press(256.0F, 682.0F);
         os.release(256.0F, 682.0F);
         check(lang + " files can be picked", picks.equals(List.of("osz,osu")));
      }

      System.out.println(bad ? "FAILED" : "ALL OK");
      System.exit(bad ? 1 : 0);
   }
}
