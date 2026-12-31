package dev.ossphone.os.apps;

import java.awt.Font;
import java.awt.FontFormatException;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** NiaMania's own letters, Kanit: leaning strong ones and plain ones. What they lack is written with the phone's. */
final class BeatLetters {
   private Font strong;
   private Font plain;
   private final Map<Float, Font> strongs = new ConcurrentHashMap<>();
   private final Map<Float, Font> plains = new ConcurrentHashMap<>();

   private synchronized void read() {
      if (this.strong == null) {
         this.strong = read("kanit-strong.ttf", Font.BOLD | Font.ITALIC);
         this.plain = read("kanit.ttf", Font.PLAIN);
      }
   }

   private static Font read(String name, int style) {
      try (InputStream in = BeatLetters.class.getResourceAsStream("/assets/ossphone/niamania/" + name)) {
         if (in != null) {
            return Font.createFont(Font.TRUETYPE_FONT, in);
         }
      } catch (IOException | FontFormatException | RuntimeException e) {
         // The computer's, then.
      }

      return new Font("SansSerif", style, 12);
   }

   Font strong(float size) {
      this.read();
      return this.strongs.computeIfAbsent(size, s -> this.strong.deriveFont(s));
   }

   Font plain(float size) {
      this.read();
      return this.plains.computeIfAbsent(size, s -> this.plain.deriveFont(s));
   }
}
