package dev.ossphone.rush;

import dev.ossphone.os.Lang;

/** Where a stretch of the track lies. The places follow each other, with a portal between two, and then start over. */
public enum Place {
   RAVINE("Ravine", 450, 0x5E9BE8, 0xC3DDF8, 45.0F, 90.0F, "block/gravel", "block.gravel.step", 0x6FC24A, "music_disc.cat", "music_disc.blocks", "music_disc.otherside"),
   MINE("Mine", 500, 0x15151C, 0x15151C, 22.0F, 88.0F, "block/tuff", "block.stone.step", 0xA6AEC2, "music_disc.creator", "music_disc.precipice", "music_disc.relic"),
   NETHER("Nether", 600, 0x4A1210, 0x4A1210, 30.0F, 90.0F, "block/soul_soil", "block.netherrack.step", 0xF0622F, "music_disc.pigstep"),
   END("The End", 600, 0x07050C, 0x2A1B3D, 45.0F, 92.0F, "block/end_stone", "block.stone.step", 0xC9A2F5, "music_disc.far", "music_disc.mall");

   private static final double LOOP = 2150.0;
   public final String label;
   public final int length;
   final int sky;
   final int haze;
   final float fogFrom;
   final float fogTo;
   final String ground;
   public final String step;
   /** Its colour in the numbers around the game. */
   public final java.awt.Color color;
   /** The game's own music that may play here. */
   public final String[] songs;

   Place(String label, int length, int sky, int haze, float fogFrom, float fogTo, String ground, String step, int color, String... songs) {
      this.label = label;
      this.length = length;
      this.sky = sky;
      this.haze = haze;
      this.fogFrom = fogFrom;
      this.fogTo = fogTo;
      this.ground = ground;
      this.step = step;
      this.color = new java.awt.Color(color);
      this.songs = songs;
   }

   /** Its name in the language of the menus. "Mine" alone would also mean "my own". */
   public String title() {
      return this == MINE ? Lang.of(this.label, "Mine (Rush)") : Lang.t(this.label);
   }

   /** Under a roof of rock. */
   boolean roofed() {
      return this == MINE || this == NETHER;
   }

   public static Place at(double z) {
      double in = Math.max(0.0, z) % LOOP;
      for (Place p : values()) {
         if (in < p.length) {
            return p;
         }

         in -= p.length;
      }

      return END;
   }

   /** Where the place that holds z ends: the next portal. */
   public static double end(double z) {
      double from = Math.floor(Math.max(0.0, z) / LOOP) * LOOP;
      for (Place p : values()) {
         from += p.length;
         if (z < from) {
            return from;
         }
      }

      return from + RAVINE.length;
   }
}
