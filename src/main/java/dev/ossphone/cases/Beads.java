package dev.ossphone.cases;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The beads and the ready-made straps. */
public final class Beads {
   /**
    * r: radius in millimetres; half: half its length on the cord, in radii; fx, fy, fz: how the shape is stretched;
    * face: how much of its front a letter or a picture may fill, 0 for none.
    */
   public record Shape(String name, float r, float half, float fx, float fy, float fz, float face) {
   }

   /** One bead of a pattern: its shape, which of the three colors, and its radius. */
   public record Step(String shape, int color, float r) {
   }

   public record Kind(String name, int[] colors, int cord, List<Step> steps) {
   }

   public static final Map<String, Shape> SHAPES = new LinkedHashMap<>();
   public static final Map<String, Kind> STRAPS = new LinkedHashMap<>();
   /** Bare cord between beads. */
   static final Shape GAP = new Shape("", 0.9F, 1.55F, 1.0F, 1.0F, 1.0F, 0.0F);

   private Beads() {
   }

   private static void shape(String id, String name, double r, double half, double fx, double fy, double fz, double face) {
      SHAPES.put(id, new Shape(name, (float)r, (float)half, (float)fx, (float)fy, (float)fz, (float)face));
   }

   static {
      shape("ball", "Round", 4.3, 1, 1, 1, 1, .66);
      shape("oval", "Oval", 3.9, 1.35, 1, 1.35, 1, .66);
      shape("cube", "Cube", 4.1, 1, 1, 1, 1, .99);
      shape("disc", "Spacer", 3.4, .42, 1, .45, 1, 0);
      shape("coin", "Coin", 5.4, 1, 1, 1, .6, .88);
      shape("heart", "Heart", 5.4, .85, 1, 1, .8, .62);
      shape("star", "Star", 6, .85, 1, 1, .8, .55);
      shape("flower", "Flower", 5.6, .92, 1, 1, .8, .6);
      shape("gem", "Gem", 5, .96, .9, 1, .9, 0);
      shape("bow", "Bow", 6, .5, 1, 1, .7, 0);
      shape("cat", "Cat", 5.2, .95, 1, 1, .8, .72);
      shape("clover", "Clover", 5.4, .8, 1, 1, .8, .6);
      Step pearl = new Step("ball", 0, 4.3F);
      Step ring = new Step("disc", 1, 3.4F);
      STRAPS.put("pearls", new Kind("Pearls", new int[]{0xF4EFE6, 0xE8B64C, 0xEF6F8E}, 0xEFE6D6, List.of(pearl, pearl, pearl, pearl, ring, new Step("heart", 2, 5.4F), ring)));
      STRAPS.put("blocks", new Kind("Blocks", new int[]{0x57B55C, 0x8A5B36, 0x9AA3AD}, 0x2D2F33, List.of(new Step("cube", 0, 4), new Step("cube", 1, 4), new Step("cube", 0, 4), new Step("cube", 2, 4))));
      STRAPS.put("candy", new Kind("Candy", new int[]{0xFF8FB8, 0x7FD1FF, 0xFFE066}, 0xFFFFFF, List.of(new Step("ball", 0, 4.4F), new Step("ball", 1, 4.4F), new Step("ball", 2, 4.4F), new Step("ball", 0, 4.4F), new Step("ball", 1, 4.4F), new Step("star", 2, 6))));
      STRAPS.put("stars", new Kind("Stars", new int[]{0x2F3A75, 0xFFD23F, 0xDFE6FF}, 0x1D2347, List.of(new Step("ball", 0, 3.4F), new Step("ball", 2, 3.4F), new Step("ball", 0, 3.4F), new Step("star", 1, 6.2F))));
      STRAPS.put("name", new Kind("Name", new int[]{0xFFFFFF, 0xFF7A59, 0x3D4152}, 0x3D4152, List.of(new Step("ball", 1, 3.7F))));
      STRAPS.put("rope", new Kind("Rope", new int[]{0xFF6A3D, 0x24262B, 0x24262B}, 0xFF6A3D, List.of(new Step("ball", 0, 2.5F), new Step("ball", 0, 2.5F), new Step("ball", 0, 2.5F), new Step("ball", 1, 2.5F))));
   }

   /** A ready-made strap as beads one can change; {@code colors}: those of the strap worn now, or its own. */
   public static List<Look.Bead> pattern(String id, int[] colors, String name) {
      Kind k = STRAPS.get(id);
      List<Look.Bead> out = new ArrayList<>();
      if (id.equals("name")) {
         Look.letters(name.toUpperCase(java.util.Locale.ROOT)).forEach(c -> out.add(new Look.Bead("cube", colors[0], 1.0F, c)));
         for (int i = 0; i < 3; i++) {
            out.add(new Look.Bead("ball", colors[1], 0.85F, ""));
         }

         return out;
      }

      for (Step s : k.steps()) {
         float size = Math.round(s.r() / SHAPES.get(s.shape()).r() * 20.0F) / 20.0F;
         out.add(new Look.Bead(s.shape(), colors[s.color()], Math.max(0.5F, size), ""));
      }

      return out;
   }
}
