package dev.pocketphone.render;

import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Optional fine-tuning of the phone and hand placement from config/pocketphone-tune.properties,
 * re-read while the game runs (handy for adjusting poses without restarting). Missing keys use defaults.
 */
public final class Tune {
   private static Properties values = new Properties();
   private static long checked;
   private static long modified = -1L;

   private Tune() {
   }

   public static float get(String key, float fallback) {
      refresh();
      String v = values.getProperty(key);
      if (v == null) {
         return fallback;
      }

      try {
         return Float.parseFloat(v.trim());
      } catch (NumberFormatException var4) {
         return fallback;
      }
   }

   private static void refresh() {
      long now = System.currentTimeMillis();
      if (now - checked >= 500L) {
         checked = now;

         try {
            Path file = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("pocketphone-tune.properties");
            long m = Files.exists(file) ? Files.getLastModifiedTime(file).toMillis() : 0L;
            if (m != modified) {
               modified = m;
               Properties p = new Properties();
               if (m != 0L) {
                  try (Reader r = Files.newBufferedReader(file)) {
                     p.load(r);
                  }
               }

               values = p;
            }
         } catch (Exception | LinkageError var7) {
         }
      }
   }
}
