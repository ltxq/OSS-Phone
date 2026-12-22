package dev.ossphone.os;

import java.util.List;

/** The sounds the phone can make, all of them the game's own: nothing is added to the mod for them. */
public final class Tones {
   /** One note: {@code at} game ticks after the tone begins. */
   public record Note(String sound, int at, float pitch, float volume) {
   }

   /** Either a tune played by the game's record player, or notes that come again every {@code every} ticks. */
   public record Tone(String id, String label, String disc, List<Note> notes, int every) {
   }

   public static final Tone NONE = new Tone("none", "None", null, List.of(), 0);
   private static final String NOTE = "block.note_block.";

   public static final List<Tone> RINGS = List.of(
      tune("classic", "Classic", 32, NOTE + "bell", 0.9F, 0, 1.06F, 3, 1.41F, 8, 1.06F, 11, 1.41F),
      tune("marimba", "Marimba", 40, NOTE + "xylophone", 1.0F, 0, 0.84F, 3, 1.06F, 6, 1.26F, 9, 1.68F, 14, 1.26F, 17, 1.68F),
      tune("retro", "8-Bit", 36, NOTE + "bit", 0.6F, 0, 0.79F, 2, 0.94F, 4, 1.19F, 6, 1.59F, 10, 1.19F, 12, 1.59F),
      disc("cat", "Cat"), disc("blocks", "Blocks"), disc("chirp", "Chirp"), disc("mellohi", "Mellohi"), disc("otherside", "Otherside"), disc("pigstep", "Pigstep"),
      new Tone("horn", "Goat Horn", null, List.of(new Note("item.goat_horn.sound.0", 0, 1.0F, 0.8F)), 120),
      new Tone("bell", "Village Bell", null, List.of(new Note("block.bell.use", 0, 1.0F, 1.0F), new Note("block.bell.use", 12, 1.0F, 1.0F)), 50),
      new Tone("villager", "Villager", null, List.of(new Note("entity.villager.ambient", 0, 1.0F, 1.0F), new Note("entity.villager.yes", 18, 1.0F, 1.0F)), 50),
      new Tone("meow", "Cat Meow", null, List.of(new Note("entity.cat.ambient", 0, 1.1F, 1.0F), new Note("entity.cat.ambient", 14, 1.25F, 1.0F)), 44)
   );

   public static final List<Tone> ALERTS = List.of(
      NONE,
      tune("chime", "Chime", 0, NOTE + "chime", 0.8F, 0, 1.19F, 3, 1.59F),
      tune("pling", "Pling", 0, NOTE + "pling", 0.7F, 0, 1.41F),
      tune("ding", "Ding", 0, "entity.arrow.hit_player", 0.4F, 0, 1.0F),
      tune("orb", "Experience Orb", 0, "entity.experience_orb.pickup", 0.5F, 0, 1.0F),
      tune("level", "Level Up", 0, "entity.player.levelup", 0.5F, 0, 1.2F),
      tune("amethyst", "Amethyst", 0, "block.amethyst_block.chime", 1.0F, 0, 1.0F, 3, 1.3F),
      tune("allay", "Allay", 0, "entity.allay.ambient_with_item", 0.9F, 0, 1.0F),
      tune("hmm", "Villager", 0, "entity.villager.yes", 0.9F, 0, 1.0F),
      tune("meow", "Cat", 0, "entity.cat.ambient", 0.8F, 0, 1.2F),
      tune("woof", "Wolf", 0, "entity.wolf.ambient", 0.8F, 0, 1.2F),
      tune("pop", "Pop", 0, "entity.item.pickup", 0.5F, 0, 1.0F)
   );

   public static final List<Tone> TAPS = List.of(
      NONE,
      tune("click", "Click", 0, "ui.button.click", 0.2F, 0, 1.6F),
      tune("wood", "Wood", 0, "block.wooden_button.click_on", 0.35F, 0, 1.4F),
      tune("stone", "Stone", 0, "block.stone_button.click_on", 0.3F, 0, 1.6F),
      tune("bamboo", "Bamboo", 0, "block.bamboo_wood_button.click_on", 0.35F, 0, 1.4F),
      tune("tick", "Tick", 0, NOTE + "hat", 0.4F, 0, 1.6F),
      tune("bubble", "Pop", 0, "entity.item.pickup", 0.25F, 0, 1.8F)
   );

   /** A quiet buzz, for a phone that only shakes. */
   public static final Tone BUZZ = tune("buzz", "Buzz", 30, NOTE + "didgeridoo", 0.22F, 0, 0.5F, 2, 0.5F, 4, 0.5F, 6, 0.5F, 8, 0.5F);

   private Tones() {
   }

   /** The tone with this id, or {@code usual} for one that is unknown (or not chosen). */
   public static Tone of(List<Tone> tones, String id, String usual) {
      Tone found = tones.get(0);
      for (Tone tone : tones) {
         if (tone.id.equals(id)) {
            return tone;
         }

         if (tone.id.equals(usual)) {
            found = tone;
         }
      }

      return found;
   }

   private static Tone disc(String name, String label) {
      return new Tone(name, label, "music_disc." + name, List.of(), 0);
   }

   /** {@code when} holds pairs: ticks after the start, and pitch. */
   private static Tone tune(String id, String label, int every, String sound, float volume, float... when) {
      java.util.ArrayList<Note> notes = new java.util.ArrayList<>();
      for (int i = 0; i < when.length; i += 2) {
         notes.add(new Note(sound, (int)when[i], when[i + 1], volume));
      }

      return new Tone(id, label, null, List.copyOf(notes), every);
   }
}
