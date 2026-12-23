package dev.ossphone.pool;

import java.awt.Color;

/** The games that can be played with a cue. The order is that of the pages. */
public enum Mode {
   EIGHT("8-Ball", "Solids or stripes, then the black", true, 0, 0x3B8BE0, 0x2465B4, 0x123B78),
   NINE("9-Ball", "Always the lowest ball first", true, 0, 0x2BB5AE, 0x15807F, 0x084848),
   SPEED("Speed Run", "Clear the table against the clock", true, 0, 0xD25563, 0x9C2F42, 0x561523),
   SNOOKER("Snooker", "Six reds, six colours, count the points", true, 0, 0x37A85A, 0x1F7B3E, 0x0D4421),
   FOUR("Four-Ball", "No pockets: hit both red balls", false, 5, 0x7284E2, 0x4757B0, 0x232C6C),
   THREE("Three-Cushion", "Three cushions before the last ball", false, 3, 0xC98A3C, 0x966022, 0x51300E);

   public final String label;
   public final String line;
   public final boolean pockets;
   /** Points that win, or 0. */
   public final int target;
   /** The cloth under the lamp, further out, and at the edge. */
   public final Color light;
   public final Color cloth;
   public final Color dark;

   Mode(String label, String line, boolean pockets, int target, int light, int cloth, int dark) {
      this.label = label;
      this.line = line;
      this.pockets = pockets;
      this.target = target;
      this.light = new Color(light);
      this.cloth = new Color(cloth);
      this.dark = new Color(dark);
   }

   /** Without another player. */
   public boolean solo() {
      return this == SPEED;
   }

   /** Points are counted. */
   public boolean points() {
      return this == SNOOKER || !this.pockets;
   }

   /** Begins with a hard shot into the rack. */
   boolean smash() {
      return this == EIGHT || this == NINE;
   }

   /** Each player has a cue ball of their own: number 0 is always that of the one who plays. */
   boolean ownCue() {
      return !this.pockets;
   }

   /** Which picture a ball has (see {@link Look}): 0 to 15 those of pool, then plain ones. */
   public int face(int n, int turn) {
      if (this == SNOOKER) {
         return n == 0 ? 0 : n <= 6 ? Look.RED : 10 + n;
      }

      if (this.ownCue()) {
         return n > 1 ? Look.SPOTTED : n == turn ? 0 : Look.SECOND;
      }

      return n;
   }

   /** From a friend's phone; phones that only know one game say nothing. */
   static Mode of(String name) {
      for (Mode m : values()) {
         if (m.name().equals(name) && !m.solo()) {
            return m;
         }
      }

      throw new IllegalArgumentException("mode");
   }
}
