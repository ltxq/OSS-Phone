package dev.ossphone.beat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** The mods of one go, with what was chosen for each, and what they do to the notes and to the song. */
public final class Mods {
   private static final double SHORT = 60.0;
   private final Map<Mod, Double> on = new EnumMap<>(Mod.class);

   public static Mods of(Mod... all) {
      Mods m = new Mods();
      for (Mod x : all) {
         m.set(x, x.usual);
      }

      return m;
   }

   /** What {@link #toString} wrote. It may be from a stranger: what makes no sense is left out. */
   public static Mods read(String text) {
      Mods m = new Mods();
      for (String s : text == null || text.length() > 300 ? new String[0] : text.split(",")) {
         String[] p = s.split("=", 2);
         for (Mod x : Mod.values()) {
            if (x.code.equals(p[0]) && m.on.keySet().stream().noneMatch(x::against)) {
               double v = x.usual;
               try {
                  v = p.length > 1 ? Double.parseDouble(p[1]) : v;
               } catch (NumberFormatException e) {
                  // As usual, then.
               }

               m.set(x, v);
            }
         }
      }

      return m;
   }

   @Override
   public String toString() {
      List<String> all = new ArrayList<>();
      this.on.forEach((m, v) -> all.add(v == m.usual ? m.code : m.code + "=" + (v == Math.rint(v) ? String.valueOf(v.longValue()) : String.valueOf(v))));
      return String.join(",", all);
   }

   public Mods copy() {
      Mods m = new Mods();
      m.on.putAll(this.on);
      return m;
   }

   public boolean has(Mod m) {
      return this.on.containsKey(m);
   }

   public boolean none() {
      return this.on.isEmpty();
   }

   public List<Mod> all() {
      return List.copyOf(this.on.keySet());
   }

   public double amount(Mod m) {
      return this.on.getOrDefault(m, m.usual);
   }

   /** Puts it in, and out what does not go with it. */
   public void set(Mod m, double v) {
      this.on.keySet().removeIf(m::against);
      if (m == Mod.RANDOM) {
         // How they are shuffled; 0: not decided yet.
         v = Math.max(0.0, Math.min(999_999.0, Math.rint(v)));
      } else if (m.chosen()) {
         v = Double.isFinite(v) ? Math.round(Math.max(m.least, Math.min(m.most, v)) / m.step) * m.step : m.usual;
         v = Math.round(v * 100.0) / 100.0;
      } else {
         v = 0.0;
      }

      this.on.put(m, v);
   }

   public void remove(Mod m) {
      this.on.remove(m);
   }

   public void clear() {
      this.on.clear();
   }

   /** It plays by itself. */
   public boolean watch() {
      return this.has(Mod.AUTO) || this.has(Mod.CINEMA);
   }

   /** Not for a room. */
   public static boolean alone(Mod m) {
      return m == Mod.AUTO || m == Mod.CINEMA || m == Mod.ADAPTIVE;
   }

   /** Without those where everybody in a room would hear something else, and shuffled the same way for all. */
   public Mods shared() {
      Mods m = this.copy();
      m.on.keySet().removeIf(Mods::alone);
      return m.dealt(new Random());
   }

   /** Ready to play: how the lanes are shuffled is decided. */
   public Mods dealt(Random by) {
      Mods m = this.copy();
      if (m.has(Mod.RANDOM) && m.amount(Mod.RANDOM) == 0.0) {
         m.set(Mod.RANDOM, 1 + by.nextInt(999_999));
      }

      return m;
   }

   /** Without those that change nothing in this song, which is dealt out already. */
   public Mods fit(Chart c) {
      Mods m = this.copy();
      if (!c.dealt) {
         m.remove(Mod.LANES);
      }

      if (c.lanes > 4) {
         m.remove(Mod.TWO_STAGES);
      }

      return m;
   }

   /** How many lanes a song not made for them is dealt out to. */
   public int lanes() {
      return this.has(Mod.LANES) ? (int)this.amount(Mod.LANES) : 4;
   }

   // ------------------------------------------------------------------ the song

   private Mod speed() {
      return this.on.keySet().stream().filter(Mod::speed).findFirst().orElse(null);
   }

   /** How fast it runs, until something else is found out on the way. */
   public Tempo tempo(Chart c) {
      Mod m = this.speed();
      if (m == null || m == Mod.ADAPTIVE) {
         return Tempo.PLAIN;
      }

      double v = this.amount(m);
      if (m != Mod.WIND_UP && m != Mod.WIND_DOWN) {
         return Tempo.of(v);
      }

      double first = c.notes.isEmpty() ? 0.0 : Math.max(0.0, c.notes.get(0).at());
      // There after three quarters, so that it is felt.
      return new Tempo(1.0, v, first, first + Math.max(1000.0, (c.length() - first) * 0.75));
   }

   /** The voice stays as high as it was. */
   public boolean keepsPitch() {
      return this.has(Mod.HALF) || this.has(Mod.DOUBLE);
   }

   /** The score is multiplied with this. */
   public double worth() {
      double w = 1.0;
      for (Map.Entry<Mod, Double> e : this.on.entrySet()) {
         double v = e.getValue();
         w *= switch (e.getKey()) {
            case EASY, ADAPTIVE -> 0.5;
            case HALF, DAYCORE -> 1.0 - (1.0 - v) * 2.0 + Math.max(0.0, 0.7 - v) * 1.5;
            case WIND_DOWN -> v;
            case NO_RELEASE, HOLD_OFF -> 0.9;
            case HARD_ROCK, HIDDEN, FADE_IN -> 1.06;
            case DOUBLE, NIGHTCORE -> 1.0 + (v - 1.0) * 0.24;
            case WIND_UP -> 1.0 + (v - 1.0) * 0.12;
            case COVER -> 1.0 + v / 1000.0;
            case FLASHLIGHT, BLINDS -> 1.12;
            case ADJUST -> v >= 8.0 ? 1.0 : 0.5 + v / 16.0;
            default -> 1.0;
         };
      }

      return w;
   }

   // ------------------------------------------------------------------ the notes

   public Chart chart(Chart c) {
      List<Chart.Note> notes = new ArrayList<>(c.notes);
      int lanes = c.lanes;
      if (this.has(Mod.HOLD_OFF)) {
         notes.replaceAll(n -> new Chart.Note(n.lane(), n.at(), n.at()));
      }

      if (this.has(Mod.INVERT)) {
         notes = invert(notes, lanes, c);
      }

      if (this.has(Mod.RANDOM)) {
         List<Integer> to = new ArrayList<>();
         for (int i = 0; i < lanes; i++) {
            to.add(i);
         }

         Random r = new Random((long)this.amount(Mod.RANDOM));
         List<Integer> was = List.copyOf(to);
         do {
            Collections.shuffle(to, r);
         } while (lanes > 1 && to.equals(was));

         notes.replaceAll(n -> new Chart.Note(to.get(n.lane()), n.at(), n.end()));
      }

      if (this.has(Mod.MIRROR)) {
         int last = lanes - 1;
         notes.replaceAll(n -> new Chart.Note(last - n.lane(), n.at(), n.end()));
      }

      if (this.has(Mod.TWO_STAGES) && lanes <= 4) {
         List<Chart.Note> more = new ArrayList<>(notes);
         for (Chart.Note n : notes) {
            more.add(new Chart.Note(n.lane() + lanes, n.at(), n.end()));
         }

         notes = more;
         lanes *= 2;
      }

      double strict = this.has(Mod.ADJUST) ? this.amount(Mod.ADJUST) : c.strict;
      return c.with(notes, lanes, strict);
   }

   /** What was empty is held: from each note to a little before the next one in its lane. */
   private static List<Chart.Note> invert(List<Chart.Note> notes, int lanes, Chart c) {
      List<Chart.Note> out = new ArrayList<>();
      double gap = c.bpm > 0.0 ? Math.max(40.0, Math.min(150.0, 60000.0 / c.bpm / 4.0)) : 100.0;
      for (int lane = 0; lane < lanes; lane++) {
         int which = lane;
         double[] at = notes.stream().filter(n -> n.lane() == which).mapToDouble(Chart.Note::at).sorted().toArray();
         for (int i = 0; i < at.length; i++) {
            double end = i + 1 < at.length ? Math.max((at[i] + at[i + 1]) * 0.5, at[i + 1] - gap) : at[i];
            out.add(new Chart.Note(lane, at[i], end - at[i] < SHORT ? at[i] : end));
         }
      }

      return out;
   }

   /** Short, for where there is little room: "HD DT 1.20\u00D7". */
   public String codes() {
      StringBuilder s = new StringBuilder();
      this.on.forEach((m, v) -> {
         s.append(s.isEmpty() ? "" : "  ").append(m == Mod.LANES ? m.say(v) : m.code);
         if (m.chosen() && m != Mod.LANES && v != m.usual) {
            s.append(' ').append(m.say(v));
         }
      });
      return s.toString();
   }

   @Override
   public boolean equals(Object o) {
      return o instanceof Mods m && m.on.equals(this.on);
   }

   @Override
   public int hashCode() {
      return this.on.hashCode();
   }
}
