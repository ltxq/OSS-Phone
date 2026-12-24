package dev.ossphone.sport;

/** The games of the Sports Hub. */
public enum Sport {
   BOWLING("Bowling", "Ten frames, ten pins", 0xFF7A3D),
   ARCHERY("Archery", "Mind the wind, hold your breath", 0xE8B12E),
   GOLF("Golf", "Three holes, nine clubs, one wind", 0x35B56A),
   TENNIS("Tennis", "The whole court is yours", 0x3E8BFF),
   KARTS("Karts", "Three laps, three circuits, no brakes", 0x9A5BE8);

   public final String label;
   public final String line;
   public final int color;

   Sport(String label, String line, int color) {
      this.label = label;
      this.line = line;
      this.color = color;
   }

   /** By its name in what friends' phones send, or null. */
   public static Sport of(String name) {
      for (Sport s : values()) {
         if (s.name().equals(name)) {
            return s;
         }
      }

      return null;
   }
}
