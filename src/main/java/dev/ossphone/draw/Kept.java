package dev.ossphone.draw;

import com.google.gson.Gson;
import dev.ossphone.SafeFile;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** What the player chose last: colors, and how each brush is set. */
final class Kept {
   private static final Gson GSON = new Gson();
   int color = 0x1B1D23;
   int second = 0xFFFFFF;
   String brush = "Ink Pen";
   String eraser = "Felt Tip";
   int steady = 2;
   /** A pen that tells how hard it presses: how much that changes the size and the strength, and how soon it is hard. */
   boolean pen = true;
   float penSize = 0.85F;
   float penFlow = 0.25F;
   float penFeel;
   List<Integer> recent = new ArrayList<>();
   List<Integer> mine = new ArrayList<>();
   /** By name: see {@link #tune}. */
   Map<String, float[]> tuned = new HashMap<>();
   /** Brushes that are always at hand, by name. */
   List<String> favourites = new ArrayList<>(FIRST);
   Shortcuts keys = new Shortcuts();
   /** In the whole window: how large everything is (0 to 2), and what is shown. */
   int ui;
   boolean dock = true;
   boolean map = true;
   /** The short lesson about layers was read. */
   boolean knowsLayers;
   static final int HISTORY = 40;
   static final int SLOTS = 8;
   private static final List<String> FIRST = List.of("Ink Pen", "Pencil", "Felt Tip", "Airbrush", "Watercolor");
   private transient Path file;

   static Kept read(Path file) {
      Kept k = SafeFile.read(file, t -> GSON.fromJson(t, Kept.class));
      k = k == null ? new Kept() : k;
      k.file = file;
      k.recent = k.recent == null ? new ArrayList<>() : k.recent;
      k.mine = k.mine == null ? new ArrayList<>() : k.mine;
      k.tuned = k.tuned == null ? new HashMap<>() : k.tuned;
      k.keys = k.keys == null ? new Shortcuts() : k.keys;
      k.keys.tidy();
      k.ui = Math.max(0, Math.min(2, k.ui));
      k.favourites = k.favourites == null ? new ArrayList<>() : new ArrayList<>(new java.util.LinkedHashSet<>(k.favourites));
      // A brush that is not there any more.
      k.favourites.removeIf(n -> n == null || !Brush.of(n).name.equals(n));
      k.penSize = Math.max(0.0F, Math.min(1.0F, k.penSize));
      k.penFlow = Math.max(0.0F, Math.min(1.0F, k.penFlow));
      k.penFeel = Math.max(-1.0F, Math.min(1.0F, k.penFeel));
      k.recent.removeIf(java.util.Objects::isNull);
      k.mine.removeIf(java.util.Objects::isNull);
      k.tuned.values().removeIf(v -> v == null || v.length != 10);
      return k;
   }

   void save() {
      try {
         SafeFile.write(this.file, GSON.toJson(this));
      } catch (IOException e) {
         Book.LOGGER.warn("OSS Phone: could not keep the brushes", e);
      }
   }

   /** What a pen's pressure counts for, or -1 if it is none. */
   float force(float raw) {
      return !this.pen || raw < 0.0F ? -1.0F : (float)Math.pow(raw, Math.pow(2.0, this.penFeel * 1.3));
   }

   void used(int color) {
      this.recent.remove((Integer)color);
      this.recent.add(0, color);
      while (this.recent.size() > HISTORY) {
         this.recent.remove(this.recent.size() - 1);
      }
   }

   /** The brush as the player has set it. */
   Brush brush(String name) {
      Brush b = Brush.of(name).copy();
      float[] t = this.tuned.get(name);
      if (t != null) {
         b.size = t[0];
         b.opacity = t[1];
         b.hard = t[2];
         b.flow = t[3];
         b.gap = t[4];
         b.scatter = t[5];
         b.vary = t[6];
         b.hue = t[7];
         b.depth = t[8];
         b.taper = t[9] > 0.5F;
      }

      return b;
   }

   void tune(Brush b) {
      this.tuned.put(b.name, new float[]{b.size, b.opacity, b.hard, b.flow, b.gap, b.scatter, b.vary, b.hue, b.depth, b.taper ? 1.0F : 0.0F});
   }
}
