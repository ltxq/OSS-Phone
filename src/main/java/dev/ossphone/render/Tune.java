package dev.ossphone.render;

import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Optional fine-tuning of the phone and hand placement from config/ossphone-tune.properties,
 * re-read while the game runs (handy for adjusting poses without restarting). Missing keys use defaults.
 */
public final class Tune {
   private static Properties values = new Properties();
   private static long checked;
   private static long modified = -1L;
   private static int version;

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

   /** Another number: something in the file may be different. */
   static int version() {
      refresh();
      return version;
   }

   private static void refresh() {
      long now = System.currentTimeMillis();
      if (now - checked >= 500L) {
         checked = now;

         try {
            Path file = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("ossphone-tune.properties");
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
               version++;
            }
         } catch (Exception | LinkageError var7) {
         }
      }
   }
}
