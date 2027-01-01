package dev.ossphone.os.apps;

import dev.ossphone.beat.Mod;
import dev.ossphone.beat.Mods;
import dev.ossphone.os.Icons;
import dev.ossphone.os.Lang;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/** Where the mods of NiaMania are chosen: all of them as tiles, and below what the last one does. */
final class BeatModsPage {
   private static final String[] KINDS = {"Easier", "Harder", "Other notes", "For fun"};
   private static final Color[] COLORS = {new Color(0x7DF0A2), new Color(0xFF6B8B), new Color(0xB98BFF), new Color(0x7FC4FF)};
   private static final float TOP = 152.0F;
   /** Above it the tiles are slid, below it is what the last one does. */
   private static final float SILL = 820.0F;
   private static final float EACH = 118.0F;
   private static final float ROW = 88.0F;
   private static final double POP = 0.45;
   private final BeatApp app;
   private final Map<Mod, Long> popped = new EnumMap<>(Mod.class);
   private Mod last = Mod.HIDDEN;

   BeatModsPage(BeatApp app) {
      this.app = app;
   }

   boolean moving() {
      long now = System.nanoTime();
      return this.popped.values().stream().anyMatch(t -> now - t < POP * 1.0E9);
   }

   private void tap(Mod m) {
      Mods on = this.app.mods();
      if (on.has(m)) {
         on.remove(m);
      } else {
         on.set(m, m.usual);
      }

      this.last = m;
      this.popped.put(m, System.nanoTime());
      this.app.keepMods();
   }

   /** Draws it; returns how far it can be slid. */
   float draw(Graphics2D g, float scroll, boolean room, Runnable back) {
      Mods on = this.app.mods();
      this.app.head(g, "Mods", back);
      if (!on.none()) {
         Ui.right(g, BeatApp.strong(25.0F), BeatApp.SUN, String.format(Locale.ROOT, "%.2f\u00D7", on.worth()), 414.0F, 121.0F);
         this.app.round(g, PhoneOS.W - 52.0F, 112.0F, Icons.TRASH, () -> {
            on.clear();
            this.app.keepMods();
         });
      }

      Shape clip = g.getClip();
      g.clipRect(0, (int)TOP, PhoneOS.W, (int)(SILL - TOP));
      float y = TOP + 8.0F - scroll;
      float from = y;
      for (Mod.Kind kind : Mod.Kind.values()) {
         // Not in a room: each would hear another song.
         List<Mod> all = Stream.of(Mod.values()).filter(m -> m.kind == kind && !(room && Mods.alone(m))).toList();
         Color c = COLORS[kind.ordinal()];
         Ui.text(g, BeatApp.strong(20.0F), c, KINDS[kind.ordinal()], 30.0F, y + 20.0F);
         y += 32.0F;
         for (int i = 0; i < all.size(); i++) {
            this.tile(g, all.get(i), c, on, 24.0F + i % 4 * EACH, y + i / 4 * ROW);
         }

         y += (all.size() + 3) / 4 * ROW + 14.0F;
      }

      g.setClip(clip);
      this.foot(g, on);
      return Math.max(0.0F, y - from + 8.0F - (SILL - TOP));
   }

   private void tile(Graphics2D g, Mod m, Color c, Mods on, float x, float y) {
      if (y + ROW < TOP || y > SILL) {
         return;
      }

      boolean is = on.has(m);
      AffineTransform was = g.getTransform();
      double t = (System.nanoTime() - this.popped.getOrDefault(m, 0L)) / 1.0E9;
      if (this.popped.containsKey(m) && t < POP) {
         // Pressed in first, then out past its size, and to rest.
         double k = 1.0 - 0.13 * Math.exp(-t * 9.0) * Math.cos(t * 26.0) * (1.0 - t / POP);
         g.translate(x + 55.0, y + 39.0);
         g.scale(k, k);
         g.translate(-x - 55.0, -y - 39.0);
      }

      if (m == this.last) {
         g.setColor(Ui.alpha(c, 150));
         g.fill(BeatApp.slant(x - 2.0F, y - 3.0F, 114.0F, 84.0F));
      }

      g.setColor(is ? c : BeatApp.PLATE);
      g.fill(BeatApp.slant(x, y, 110.0F, 78.0F));
      String big = m == Mod.LANES && is ? m.say(on.amount(m)) : m.code;
      Font small = BeatApp.strong(13.5F);
      Color ink = is ? BeatApp.GROUND : Color.WHITE;
      Lang.names(() -> {
         Ui.center(g, BeatApp.strong(32.0F), is ? BeatApp.GROUND : c, big, x + 56.0F, y + 41.0F);
         Ui.center(g, Ui.smaller(g, small, m.title, 100.0F), ink, m.title, x + 52.0F, y + 65.0F);
      });
      g.setTransform(was);
      float up = Math.max(TOP, y);
      float low = Math.min(SILL, y + 78.0F);
      if (low - up > 10.0F) {
         this.app.hits.add(x, up, 110.0F, low - up, () -> this.tap(m));
      }
   }

   private void foot(Graphics2D g, Mods on) {
      Mod m = this.last;
      Color c = COLORS[m.kind.ordinal()];
      g.setColor(c);
      g.fillRect(0, (int)SILL, PhoneOS.W, 3);
      Lang.names(() -> Ui.text(g, BeatApp.strong(25.0F), c, m.title, 34.0F, SILL + 40.0F));
      Font f = BeatApp.plain(17.0F);
      float y = SILL + 68.0F;
      for (String s : Ui.wrap(g, f, Lang.t(m.about), 448.0F).stream().limit(2L).toList()) {
         float at = y;
         Lang.names(() -> Ui.text(g, f, Color.WHITE, s, 34.0F, at));
         y += 23.0F;
      }

      if (m.chosen() && on.has(m)) {
         this.app.slider(g, this.what(m), m.say(on.amount(m)), m.least, m.most, m.step, on.amount(m), SILL + 120.0F, v -> {
            on.set(m, v);
            this.app.keepMods();
         });
      }
   }

   private String what(Mod m) {
      return switch (m) {
         case EXACT -> "Accuracy to reach";
         case COVER -> "How much is covered";
         case LANES -> "Lanes";
         case ADJUST -> "How exact";
         case WIND_UP, WIND_DOWN -> "Speed at the end";
         default -> "Speed of the song";
      };
   }
}
