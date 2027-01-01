package dev.ossphone.beat;

import java.util.Locale;

/** Ways to make a go easier, harder or stranger, as players of such games know them. What they do is in {@link Mods} and {@link Play}. */
public enum Mod {
   EASY("EZ", "Easy", Kind.EASIER, "You may be less exact. With a life bar you get two more lives", Mod.STRICT),
   HALF("HT", "Half Time", Kind.EASIER, "The song is slower", Mod.SPEED, 0.5, 0.95, 0.05, 0.75),
   DAYCORE("DC", "Daycore", Kind.EASIER, "The song is slower and sounds deeper", Mod.SPEED, 0.5, 0.95, 0.05, 0.75),
   NO_RELEASE("NR", "No Release", Kind.EASIER, "Long notes need no exact end", Mod.ENDS),
   HARD_ROCK("HR", "Hard Rock", Kind.HARDER, "You have to be more exact", Mod.STRICT),
   DOUBLE("DT", "Double Time", Kind.HARDER, "The song is faster", Mod.SPEED, 1.05, 2.0, 0.05, 1.5),
   NIGHTCORE("NC", "Nightcore", Kind.HARDER, "The song is faster, higher and gets a beat", Mod.SPEED, 1.05, 2.0, 0.05, 1.5),
   LIFE("LB", "Life Bar", Kind.HARDER, "Misses cost life. Without life it is over", 0),
   SUDDEN("SD", "Sudden Death", Kind.HARDER, "One miss and it is over", Mod.DEATH),
   PERFECT("PF", "Perfect", Kind.HARDER, "Anything less than great and it is over", Mod.DEATH),
   EXACT("AC", "Accuracy Challenge", Kind.HARDER, "Over as soon as you can no longer reach this", 0, 60.0, 99.0, 1.0, 90.0),
   HIDDEN("HD", "Hidden", Kind.HARDER, "Notes vanish before they reach the line", Mod.VIEW),
   FADE_IN("FI", "Fade In", Kind.HARDER, "Notes show up late", Mod.VIEW),
   COVER("CO", "Cover", Kind.HARDER, "The upper part of the lanes is covered", Mod.VIEW, 20.0, 80.0, 5.0, 50.0),
   FLASHLIGHT("FL", "Flashlight", Kind.HARDER, "You only see a strip of the lanes", Mod.DARK),
   BLINDS("BL", "Blinds", Kind.HARDER, "The longer your row, the less you see. A miss opens the blinds", Mod.DARK),
   MIRROR("MR", "Mirror", Kind.OTHER, "Left and right change places", 0),
   RANDOM("RD", "Random", Kind.OTHER, "The lanes are shuffled", 0),
   INVERT("IN", "Invert", Kind.OTHER, "Long notes where there was nothing", Mod.HOLDS),
   HOLD_OFF("HO", "Hold Off", Kind.OTHER, "Long notes become short ones", Mod.HOLDS | Mod.ENDS),
   TWO_STAGES("DS", "Dual Stages", Kind.OTHER, "All lanes twice, one set for each hand. For songs with up to 4 lanes", 0),
   LANES("XK", "Lanes", Kind.OTHER, "Another number of lanes, for songs that were not made for lanes", 0, 1.0, 9.0, 1.0, 7.0),
   ADJUST("DA", "Difficulty Adjust", Kind.OTHER, "How exact you have to be, from 0 to 10", Mod.STRICT, 0.0, 10.0, 0.5, 8.0),
   WIND_UP("WU", "Wind Up", Kind.FUN, "The song gets faster and faster", Mod.SPEED, 1.05, 2.0, 0.05, 1.5),
   WIND_DOWN("WD", "Wind Down", Kind.FUN, "The song gets slower and slower", Mod.SPEED, 0.5, 0.95, 0.05, 0.75),
   ADAPTIVE("AS", "Adaptive Speed", Kind.FUN, "The song follows you: early makes it faster, late slower", Mod.SPEED | Mod.PLAYED),
   MUTED("MU", "Muted", Kind.FUN, "The longer your row, the quieter the song", 0),
   AUTO("AT", "Autoplay", Kind.FUN, "It plays by itself", Mod.ITSELF | Mod.PLAYED),
   CINEMA("CN", "Cinema", Kind.FUN, "Only the picture and the song", Mod.ITSELF | Mod.PLAYED | Mod.VIEW | Mod.DARK);

   public enum Kind { EASIER, HARDER, OTHER, FUN }

   // Two that share one of these do not go together.
   private static final int SPEED = 1;
   private static final int STRICT = 2;
   private static final int DEATH = 4;
   private static final int VIEW = 8;
   private static final int DARK = 16;
   private static final int HOLDS = 32;
   private static final int ENDS = 64;
   private static final int ITSELF = 128;
   private static final int PLAYED = 256;

   public final String code;
   /** The same in every language. */
   public final String title;
   public final Kind kind;
   public final String about;
   private final int parts;
   /** What can be chosen with it; all 0 where there is nothing. */
   public final double least;
   public final double most;
   public final double step;
   public final double usual;

   Mod(String code, String title, Kind kind, String about, int parts) {
      this(code, title, kind, about, parts, 0.0, 0.0, 0.0, 0.0);
   }

   Mod(String code, String title, Kind kind, String about, int parts, double least, double most, double step, double usual) {
      this.code = code;
      this.title = title;
      this.kind = kind;
      this.about = about;
      this.parts = parts;
      this.least = least;
      this.most = most;
      this.step = step;
      this.usual = usual;
   }

   public boolean against(Mod o) {
      return o != this && (this.parts & o.parts) != 0;
   }

   public boolean chosen() {
      return this.step > 0.0;
   }

   public boolean speed() {
      return (this.parts & SPEED) != 0;
   }

   /** How such an amount is written. */
   public String say(double v) {
      return this.speed() ? String.format(Locale.ROOT, "%.2f\u00D7", v) : switch (this) {
         case EXACT, COVER -> Math.round(v) + "%";
         case LANES -> Math.round(v) + "K";
         default -> String.format(Locale.ROOT, "%.1f", v);
      };
   }
}
