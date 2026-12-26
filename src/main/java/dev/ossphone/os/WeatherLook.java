package dev.ossphone.os;

import java.awt.Color;

/** Colors, symbols and words for the in-game weather. */
public final class WeatherLook {
   private WeatherLook() {
   }

   private static boolean wet(Device.World w) {
      return !w.condition().equals("Clear");
   }

   public static Color top(Device.World w) {
      if (w.night()) {
         return wet(w) ? new Color(40, 46, 60) : new Color(16, 28, 66);
      } else {
         return wet(w) ? new Color(96, 110, 128) : new Color(40, 120, 220);
      }
   }

   public static Color bottom(Device.World w) {
      if (w.night()) {
         return wet(w) ? new Color(70, 78, 92) : new Color(52, 70, 120);
      } else {
         return wet(w) ? new Color(140, 152, 166) : new Color(110, 180, 245);
      }
   }

   public static Icons.Glyph glyph(Device.World w) {
      return switch (w.condition()) {
         case "Thunder" -> Icons.BOLT;
         case "Rain" -> Icons.RAIN;
         case "Snow" -> Icons.SNOW;
         default -> w.night() ? Icons.MOON : Icons.SUN;
      };
   }

   public static Color glyphColor(Device.World w) {
      return w.condition().equals("Clear") ? (w.night() ? new Color(235, 235, 245) : new Color(255, 214, 10)) : Color.WHITE;
   }

   public static String label(Device.World w) {
      return Lang.t(switch (w.condition()) {
         case "Thunder" -> "Thunderstorms";
         case "Rain" -> "Rain";
         case "Snow" -> "Snow";
         default -> w.night() ? "Clear" : "Sunny";
      });
   }
}
