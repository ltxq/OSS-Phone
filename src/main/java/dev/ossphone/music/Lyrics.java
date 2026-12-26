package dev.ossphone.music;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The words of a song. {@code timed}: each line knows its second. */
public record Lyrics(List<Line> lines, boolean timed) {
   public record Line(double at, String text) {
   }

   private static final Pattern TIME = Pattern.compile("\\G\\s*\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?]");
   private static final Pattern NOTE = Pattern.compile("^\\s*\\[([a-zA-Z#]+):(.*)]\\s*$");
   /** Times of single words, which some files have. */
   private static final Pattern WORD = Pattern.compile("<\\d{1,3}:\\d{1,2}(?:[.:]\\d{1,3})?>");
   private static final int MOST = 2000;

   /** Reads an LRC file, or just words. Null if there is nothing in it. */
   public static Lyrics parse(String text) {
      if (text == null) {
         return null;
      }

      List<Line> timed = new ArrayList<>();
      List<Line> plain = new ArrayList<>();
      double offset = 0.0;
      for (String l : text.replace("\ufeff", "").split("\\R", -1)) {
         Matcher m = TIME.matcher(l);
         List<Double> at = new ArrayList<>();
         int end = 0;
         while (m.find()) {
            String part = m.group(3);
            at.add(Integer.parseInt(m.group(1)) * 60.0 + Integer.parseInt(m.group(2)) + (part == null ? 0.0 : Integer.parseInt(part) / Math.pow(10.0, part.length())));
            end = m.end();
         }

         Matcher note = NOTE.matcher(l);
         if (at.isEmpty() && note.matches()) {
            if (note.group(1).equalsIgnoreCase("offset")) {
               try {
                  // Thousandths; more of them: the words come earlier.
                  offset = Integer.parseInt(note.group(2).strip().replace("+", "")) / 1000.0;
               } catch (NumberFormatException e) {
                  // As if it were not there.
               }
            }

            continue;
         }

         String words = WORD.matcher(l.substring(end)).replaceAll("").replaceAll("\\s+", " ").strip();
         at.forEach(t -> timed.add(new Line(t, words)));
         plain.add(new Line(0.0, words));
         if (plain.size() >= MOST || timed.size() >= MOST) {
            break;
         }
      }

      if (!timed.isEmpty()) {
         double by = offset;
         List<Line> out = new ArrayList<>(timed.stream().map(x -> new Line(Math.max(0.0, x.at - by), x.text)).sorted(Comparator.comparingDouble(Line::at)).toList());
         return out.stream().allMatch(x -> x.text.isEmpty()) ? null : new Lyrics(List.copyOf(out), true);
      }

      while (!plain.isEmpty() && plain.get(plain.size() - 1).text.isEmpty()) {
         plain.remove(plain.size() - 1);
      }

      while (!plain.isEmpty() && plain.get(0).text.isEmpty()) {
         plain.remove(0);
      }

      return plain.isEmpty() ? null : new Lyrics(List.copyOf(plain), false);
   }

   /** The same words without their times. */
   public Lyrics untimed() {
      return new Lyrics(this.lines.stream().map(l -> new Line(0.0, l.text)).toList(), false);
   }

   /** The line that is sung then, or -1 before the first one. */
   public int at(double seconds) {
      int i = -1;
      while (this.timed && i + 1 < this.lines.size() && this.lines.get(i + 1).at <= seconds) {
         i++;
      }

      return i;
   }
}
