package dev.ossphone.beat;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One difficulty of a song, read from a .osu text file. The format is plain text and open to anybody; this reader is our
 * own. Songs made for lanes are taken as they are, those of the other ways to play are dealt out to four lanes.
 */
public final class Chart {
   private static final int MOST_NOTES = 60_000;
   private static final int MOST_PULSES = 20_000;
   private static final double LONGEST = 3.0 * 3600.0 * 1000.0;

   /** {@code end} equals {@code at} for a tap, else the key is held until then. In milliseconds. */
   public record Note(int lane, double at, double end) {
      public boolean hold() {
         return this.end > this.at;
      }
   }

   private record Beat(double at, double length, double speed, int meter) {
   }

   public String title = "";
   public String artist = "";
   public String mapper = "";
   /** Everything it can be found by, in small letters. */
   public String find = "";
   public String version = "";
   /** The number of its set on the site it is from, or 0. */
   public int set;
   public String audio = "";
   public String picture = "";
   public String film = "";
   /** Where in the song its video begins; less than 0: it is on its way then. */
   public int filmAt;
   public int preview = -1;
   public int lanes = 4;
   /** Was not made for lanes. */
   public boolean dealt;
   /** How strict it is, 0 to 10. */
   public double strict = 5.0;
   public double bpm;
   public List<Note> notes = List.of();
   private List<Beat> beats = List.of();
   /** When the last note ends; below 0 until somebody asks. */
   private double length = -1.0;

   private Chart() {
   }

   static Chart empty(int lanes) {
      Chart c = new Chart();
      c.lanes = lanes;
      return c;
   }

   public double length() {
      // Asked at every picture, and a song can have thousands of notes, which stay as they are once it is read.
      if (this.length < 0.0) {
         this.length = Math.max(0.0, this.notes.stream().mapToDouble(Note::end).max().orElse(0.0));
      }

      return this.length;
   }

   /** Notes in a second, over the thickest eight seconds: how hard it is, roughly. */
   public double thick() {
      double most = 0.0;
      int from = 0;
      for (int i = 0; i < this.notes.size(); i++) {
         while (this.notes.get(i).at - this.notes.get(from).at > 8000.0) {
            from++;
         }

         most = Math.max(most, (i - from + 1) / 8.0);
      }

      return most;
   }

   /** The same song with other notes. */
   Chart with(List<Note> notes, int lanes, double strict) {
      Chart c = new Chart();
      c.title = this.title;
      c.artist = this.artist;
      c.mapper = this.mapper;
      c.find = this.find;
      c.version = this.version;
      c.set = this.set;
      c.audio = this.audio;
      c.picture = this.picture;
      c.film = this.film;
      c.filmAt = this.filmAt;
      c.preview = this.preview;
      c.dealt = this.dealt;
      c.bpm = this.bpm;
      c.beats = this.beats;
      c.lanes = lanes;
      c.strict = strict;
      c.notes = sorted(notes);
      return c;
   }

   private static List<Note> sorted(List<Note> notes) {
      List<Note> out = new ArrayList<>(notes);
      out.sort(Comparator.comparingDouble(Note::at).thenComparingInt(Note::lane));
      return Collections.unmodifiableList(out);
   }

   /** When the song's beats are, until a little after its last note. */
   public double[] pulses() {
      List<Beat> own = this.beats.stream().filter(b -> b.length >= 100.0).toList();
      double last = this.length() + 2000.0;
      List<Double> out = new ArrayList<>();
      for (int i = 0; i < own.size(); i++) {
         double until = i + 1 < own.size() ? Math.min(last, own.get(i + 1).at - 1.0) : last;
         for (double t = own.get(i).at; t < until && out.size() < MOST_PULSES; t += own.get(i).length) {
            out.add(t);
         }
      }

      return out.stream().mapToDouble(Double::doubleValue).toArray();
   }

   /** When its bars begin. */
   public double[] bars() {
      List<Beat> own = this.beats.stream().filter(b -> b.length >= 20.0).toList();
      double last = this.length() + 2000.0;
      List<Double> out = new ArrayList<>();
      for (int i = 0; i < own.size(); i++) {
         Beat b = own.get(i);
         double until = i + 1 < own.size() ? Math.min(last, own.get(i + 1).at - 1.0) : last;
         for (double t = b.at; t < until && out.size() < MOST_PULSES; t += b.length * b.meter) {
            out.add(t);
         }
      }

      return out.stream().mapToDouble(Double::doubleValue).toArray();
   }

   public static Chart read(String text) throws IOException {
      return read(text, 4);
   }

   /** @param deal to how many lanes a song that was not made for them is dealt out */
   public static Chart read(String text, int deal) throws IOException {
      if (!text.stripLeading().replace("\uFEFF", "").stripLeading().startsWith("osu file format")) {
         throw new IOException("Not a map");
      }

      Chart c = new Chart();
      Map<String, String> keys = new HashMap<>();
      List<Beat> beats = new ArrayList<>();
      List<String> objects = new ArrayList<>();
      String part = "";
      for (String raw : text.split("\\R")) {
         String line = raw.strip();
         if (line.isEmpty() || line.startsWith("//")) {
            continue;
         }

         if (line.startsWith("[") && line.endsWith("]")) {
            part = line.substring(1, line.length() - 1);
            continue;
         }

         switch (part) {
            case "General", "Metadata", "Difficulty" -> {
               int i = line.indexOf(':');
               if (i > 0) {
                  keys.put(line.substring(0, i).strip(), line.substring(i + 1).strip());
               }
            }
            case "Events" -> {
               String[] p = line.split(",");
               if (p.length < 3) {
                  break;
               }

               String what = p[0].strip();
               if ((what.equals("0") || what.equalsIgnoreCase("Background")) && c.picture.isEmpty()) {
                  c.picture = p[2].strip().replace("\"", "");
               } else if ((what.equals("1") || what.equalsIgnoreCase("Video")) && c.film.isEmpty()) {
                  c.film = p[2].strip().replace("\"", "");
                  try {
                     c.filmAt = (int)Double.parseDouble(p[1].strip());
                  } catch (NumberFormatException e) {
                     // From the beginning, then.
                  }
               }
            }
            case "TimingPoints" -> beat(line, beats);
            case "HitObjects" -> {
               if (objects.size() < MOST_NOTES) {
                  objects.add(line);
               }
            }
            default -> {
            }
         }
      }

      c.title = name(keys, "TitleUnicode", "Title");
      StringBuilder find = new StringBuilder();
      for (String k : new String[]{"TitleUnicode", "Title", "ArtistUnicode", "Artist", "Creator", "Source", "Tags"}) {
         find.append(name(keys, k, k)).append(' ');
      }

      c.find = find.toString().toLowerCase(java.util.Locale.ROOT);
      c.artist = name(keys, "ArtistUnicode", "Artist");
      c.mapper = keys.getOrDefault("Creator", "");
      c.version = keys.getOrDefault("Version", "");
      c.set = (int)Math.max(0.0, Math.min(1.0E9, number(keys.get("BeatmapSetID"), 0.0)));
      c.audio = keys.getOrDefault("AudioFilename", "");
      c.preview = (int)number(keys.get("PreviewTime"), -1.0);
      c.strict = Math.max(0.0, Math.min(10.0, number(keys.get("OverallDifficulty"), 5.0)));
      int mode = (int)number(keys.get("Mode"), 0.0);
      c.dealt = mode != 3;
      c.lanes = c.dealt ? Math.max(1, Math.min(9, deal)) : Math.max(1, Math.min(9, (int)Math.round(number(keys.get("CircleSize"), 4.0))));
      beats.sort(Comparator.comparingDouble(Beat::at));
      c.bpm = beats.stream().filter(b -> b.length > 0.0).findFirst().map(b -> 60000.0 / b.length).orElse(0.0);
      c.beats = List.copyOf(beats);
      c.notes = c.notes(objects, beats, mode, Math.max(0.1, number(keys.get("SliderMultiplier"), 1.4)));
      return c;
   }

   private static String name(Map<String, String> keys, String own, String plain) {
      String s = keys.getOrDefault(own, "");
      return s.isEmpty() ? keys.getOrDefault(plain, "") : s;
   }

   private static double number(String s, double other) {
      if (s == null) {
         return other;
      }

      try {
         double d = Double.parseDouble(s.strip());
         return Double.isFinite(d) ? d : other;
      } catch (NumberFormatException e) {
         return other;
      }
   }

   private static void beat(String line, List<Beat> to) {
      String[] p = line.split(",");
      if (p.length < 2 || to.size() > MOST_NOTES) {
         return;
      }

      double at = number(p[0], Double.NaN);
      double length = number(p[1], 0.0);
      if (Double.isNaN(at) || length == 0.0) {
         return;
      }

      // A negative one is no beat of its own: it says how fast sliders are, in percent.
      int meter = (int)Math.max(1.0, Math.min(64.0, p.length > 2 ? number(p[2], 4.0) : 4.0));
      to.add(length > 0.0 ? new Beat(at, length, 1.0, meter) : new Beat(at, 0.0, Math.max(0.1, Math.min(10.0, -100.0 / length)), meter));
   }

   private List<Note> notes(List<String> lines, List<Beat> beats, int mode, double slide) {
      List<Note> out = new ArrayList<>();
      double[] free = new double[this.lanes];
      java.util.Arrays.fill(free, Double.NEGATIVE_INFINITY);
      int next = 0;
      double length = beats.stream().filter(b -> b.length > 0.0).findFirst().map(Beat::length).orElse(500.0);
      double speed = 1.0;
      List<String[]> parts = new ArrayList<>();
      for (String s : lines) {
         String[] p = s.split(",");
         double at = p.length < 4 ? Double.NaN : number(p[2], Double.NaN);
         if (!Double.isNaN(at) && at > -LONGEST && at < LONGEST) {
            parts.add(p);
         }
      }

      parts.sort(Comparator.comparingDouble(p -> number(p[2], 0.0)));
      boolean other = false;
      for (String[] p : parts) {
         double x = number(p[0], 0.0);
         double at = number(p[2], 0.0);
         int type = (int)number(p[3], 1.0);
         while (next < beats.size() && beats.get(next).at <= at + 1.0) {
            Beat b = beats.get(next++);
            length = b.length > 0.0 ? b.length : length;
            speed = b.speed;
         }

         double end = at;
         if ((type & 128) != 0 && p.length > 5) {
            end = number(p[5].split(":")[0], at);
         } else if ((type & 8) != 0 && p.length > 5) {
            end = number(p[5], at);
         } else if ((type & 2) != 0 && p.length > 7) {
            end = at + Math.max(1.0, number(p[6], 1.0)) * number(p[7], 0.0) / (slide * 100.0 * speed) * length;
         }

         // Shorter than this nobody holds a key; longer than a song it is nonsense.
         end = end - at < 60.0 || end - at > LONGEST ? at : end;
         int lane = Math.max(0, Math.min(this.lanes - 1, (int)Math.floor(x * this.lanes / 512.0)));
         if (mode == 1) {
            // Drums: the skin in the middle, the rim outside, the hands in turn.
            int sound = p.length > 4 ? (int)number(p[4], 0.0) : 0;
            boolean rim = (sound & 10) != 0;
            other = !other;
            lane = rim ? other ? 0 : this.lanes - 1 : other ? (this.lanes - 1) / 2 : this.lanes / 2;
         }

         if (this.dealt) {
            // Quick ones in the same place go on to a lane that is free.
            int tries = 0;
            while (tries++ < this.lanes && at - free[lane] < 110.0) {
               lane = (lane + 1) % this.lanes;
            }
         }

         if (at - free[lane] < 1.0) {
            continue;
         }

         free[lane] = end;
         out.add(new Note(lane, at, end));
      }

      return sorted(out);
   }
}
