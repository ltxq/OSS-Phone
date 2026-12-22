package dev.ossphone.rush;

/** Things to pick up that help for a while (the totem: until it is needed). */
public enum Power {
   MAGNET("Magnet", "Gold comes to you", "rush/magnet", 8.0, 2.0),
   BOOTS("Jump Boots", "Jump onto the trains", "item/golden_boots", 8.0, 2.0),
   DOUBLE("Nether Star", "Twice the points", "item/nether_star", 10.0, 2.5),
   ELYTRA("Elytra", "Fly over everything", "item/elytra", 5.0, 1.0),
   TOTEM("Totem", "Survive one crash", "item/totem_of_undying", 0.0, 0.0);

   public static final int LEVELS = 5;
   public final String label;
   public final String text;
   public final String picture;
   private final double seconds;
   private final double more;

   Power(String label, String text, String picture, double seconds, double more) {
      this.label = label;
      this.text = text;
      this.picture = picture;
      this.seconds = seconds;
      this.more = more;
   }

   public double seconds(int level) {
      return this.seconds + this.more * level;
   }
}
