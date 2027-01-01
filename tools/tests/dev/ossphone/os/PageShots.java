package dev.ossphone.os;

import dev.ossphone.Offline;
import dev.ossphone.OssConfig;
import java.io.File;
import java.lang.reflect.Method;

/** Pictures of pages of Settings, to look at: a folder, a language, and the pages. */
public final class PageShots {
   public static void main(String[] args) throws Exception {
      Offline.home();
      OssConfig.get().setLanguage(args[1]);
      dev.ossphone.os.Lang.use(args[1]);
      File out = new File(args[0]);
      PhoneOS os = Offline.phone();
      os.openApp("settings");
      Object app = Offline.app(os);
      Method go = app.getClass().getDeclaredMethod("go", String.class, String.class);
      go.setAccessible(true);
      for (int i = 2; i < args.length; i++) {
         if (args[i].equals("main")) {
            Offline.shot(os, out, "main");
            continue;
         }

         if (args[i].equals("faults")) {
            org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger("ossphone-web");
            dev.ossphone.TroubleShots.fill(log);
         }

         go.invoke(app, args[i], null);
         if (args[i].equals("health")) {
            Offline.save(Offline.film(os, 7, 0.17), out, "health-film");
            Offline.run(os, 4.0);
         }

         Offline.shot(os, out, args[i]);
      }

      System.exit(0);
   }
}
