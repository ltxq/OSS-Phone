package dev.ossphone.note;

import dev.ossphone.note.Note.Mark;
import dev.ossphone.os.Emoji;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.TextArea;
import dev.ossphone.os.Ui;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Rectangle2D;
import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Where everything of a note is on its page. A paragraph that did not change is not measured again. */
final class Lay {
   private static final float[] SIZES = {0.86F, 1.0F, 1.2F, 1.45F};
   private static final float STEP = 28.0F;
   private static final int KEEPS = 4000;
   static final Pattern LINK = Pattern.compile("https?://[^\\s<>\"']{3,}[^\\s<>\"'.,;:!?)\\]]");
   private static final Pattern PLACE = Pattern.compile("-?\\d{1,8}, -?\\d{1,4}, -?\\d{1,8} \\([^()\\n]{1,40}\\)");
   private static final Pattern TAG = Pattern.compile("(?<![\\p{L}\\p{N}#&/])#[\\p{L}\\p{N}][\\p{L}\\p{M}\\p{N}_-]{0,29}");

   /** What makes a paragraph look the way it does; its marks count from its own first letter. */
   private record Para(String text, List<Mark> marks, String style, boolean title, float wide, int size, int fonts) {
   }

   /** A part of a line that looks the same; {@code to}, {@code from}: letters of the paragraph. */
   private record Run(int from, int to, float x, float wide, Font font, String ink, boolean under, boolean strike, String marker, String link) {
   }

   private record Row(int from, int to, float left, float height, float base, float[] x, int[] at, List<Run> runs, Mark thing, boolean first) {
   }

   /** One line on the page. */
   record Line(Row row, int start, float y, String style, Page.Head head) {
      int from() {
         return this.start + this.row.from;
      }

      int to() {
         return this.start + this.row.to;
      }

      float height() {
         return this.row.height;
      }

      /** Where the caret is before this letter of the whole text. */
      float place(int index) {
         return TextArea.place(this.row.x, this.row.at, index - this.start);
      }

      float end() {
         return this.row.x[this.row.x.length - 1];
      }

      int letter(float px) {
         return this.start + TextArea.letter(this.row.x, this.row.at, px);
      }

      /** The last letter but one: a place that is surely on this line. */
      int before() {
         return this.start + this.row.at[Math.max(0, this.row.at.length - 2)];
      }

      /** The picture or recording that stands here, where it is in the whole text. */
      Mark thing() {
         Mark m = this.row.thing;
         return m == null ? null : new Mark(m.from() + this.start, m.to() + this.start, m.kind(), m.value());
      }

      boolean first() {
         return this.row.first;
      }

      float left() {
         return this.row.left;
      }
   }

   /** Something in the text that can be tapped. */
   record Spot(float x, float y, float w, float h, String what) {
   }

   /** Draws what is no text; it is {@code w} wide and {@code h} high. */
   interface Things {
      void draw(Graphics2D g, Mark m, float x, float y, float w, float h);
   }

   private final Map<Para, List<Row>> made = new LinkedHashMap<>(64, 0.75F, true) {
      @Override
      protected boolean removeEldestEntry(Map.Entry<Para, List<Row>> e) {
         return this.size() > KEEPS;
      }
   };
   private List<Line> lines = List.of();
   private float height;
   private long of = Long.MIN_VALUE;

   List<Line> lines() {
      return this.lines;
   }

   float height() {
      return this.height;
   }

   static float scale(int size) {
      return SIZES[size];
   }

   static float step(int size) {
      return Math.round(31.0F * SIZES[size]);
   }

   /** {@code ruled}: the lines of the text keep to those of the paper. */
   void make(Graphics2D g, PhoneOS.Fonts fonts, Page page, float wide, int size, boolean ruled) {
      long now = ((page.revision() * 31L + fonts.revision()) * 31L + Float.hashCode(wide)) * 31L + size * 2L + (ruled ? 1L : 0L);
      if (now == this.of) {
         return;
      }

      this.of = now;
      List<Line> out = new ArrayList<>();
      List<Mark> marks = page.marks();
      int start = 0;
      float y = 0.0F;
      for (String text : page.text().split("\n", -1)) {
         int s = start;
         int e = start + text.length();
         List<Mark> mine = new ArrayList<>();
         for (Mark m : marks) {
            if (m.from() < e && m.to() > s) {
               mine.add(m.at(Math.max(s, m.from()) - s, Math.min(e, m.to()) - s));
            }
         }

         String style = page.style(start);
         mine.removeIf(m -> m.kind().equals(style));
         Page.Head h = Page.head(text);
         boolean title = start == 0 && style == null && h.kind() == Page.Kind.NONE && text.indexOf(Page.THING) < 0;
         Para p = new Para(text, mine, style, title, wide, size, fonts.revision());
         List<Row> rows = this.made.get(p);
         if (rows == null) {
            rows = rows(g, fonts, p, h);
            this.made.put(p, rows);
         }

         if (!ruled && style != null && !style.equals(Page.QUOTE) && start > 0) {
            y += 10.0F * SIZES[size];
         }

         for (Row r : rows) {
            float tall = ruled ? (float)Math.ceil(r.height / step(size) - 0.02F) * step(size) : r.height;
            out.add(new Line(r, start, y + (tall - r.height) * 0.5F, style, h));
            y += tall;
         }

         start = e + 1;
      }

      this.lines = out;
      this.height = y;
   }

   // ------------------------------------------------------------ one paragraph

   private static float size(Para p) {
      float k = SIZES[p.size];
      return (p.title || Page.TITLE.equals(p.style) ? 30.0F : Page.HEADING.equals(p.style) ? 26.0F : Page.SMALL_HEADING.equals(p.style) ? 23.0F : 22.0F) * k;
   }

   private static Font font(PhoneOS.Fonts fonts, Para p, int at) {
      boolean heavy = p.title || p.style != null && !p.style.equals(Page.QUOTE);
      boolean bold = heavy;
      boolean italic = false;
      for (Mark m : p.marks) {
         if (m.from() <= at && m.to() > at) {
            bold |= m.kind().equals(Page.BOLD);
            italic |= m.kind().equals(Page.ITALIC);
         }
      }

      Font f = bold ? fonts.thaiBold(size(p)) : fonts.thai(size(p));
      return italic ? f.deriveFont(AffineTransform.getShearInstance(-0.22, 0.0)) : f;
   }

   private static String value(Para p, String kind, int at) {
      for (Mark m : p.marks) {
         if (m.kind().equals(kind) && m.from() <= at && m.to() > at) {
            return m.value() == null ? "" : m.value();
         }
      }

      return null;
   }

   /** What a letter belongs to by what is written there: a link, a place or a tag. */
   private static String[] links(Para p) {
      String[] out = new String[p.text.length()];
      for (Pattern of : new Pattern[]{TAG, PLACE, LINK}) {
         Matcher m = of.matcher(p.text);
         while (m.find()) {
            java.util.Arrays.fill(out, m.start(), m.end(), m.group());
         }
      }

      return out;
   }

   private static List<Row> rows(Graphics2D g, PhoneOS.Fonts fonts, Para p, Page.Head head) {
      float k = SIZES[p.size];
      float size = size(p);
      float height = Math.round(size * (size > 28.0F * k ? 1.34F : 1.41F));
      float base = Math.round(height * 0.5F + size * 0.36F);
      float left = head.kind() == Page.Kind.NONE ? Page.QUOTE.equals(p.style) ? 20.0F : 0.0F : (head.step() * STEP + 32.0F) * k;
      String text = p.text;
      String[] links = links(p);
      List<Row> out = new ArrayList<>();
      BreakIterator words = BreakIterator.getLineInstance(Locale.forLanguageTag("th"));
      words.setText(text);
      // Only at these places something may look different than before.
      BitSet turns = new BitSet(text.length() + 1);
      p.marks.forEach(m -> {
         turns.set(m.from());
         turns.set(m.to());
      });
      for (int i = 1; i < links.length; i++) {
         if (links[i] != links[i - 1]) {
            turns.set(i);
         }
      }

      int from = head.length();
      List<String> letters = letters(text, from);
      int next = 0;
      boolean first = true;
      do {
         if (from < text.length() && text.charAt(from) == Page.THING) {
            int f = from;
            Mark thing = p.marks.stream().filter(m -> m.from() == f && (m.kind().equals(Page.PICTURE) || m.kind().equals(Page.RECORDING))).findFirst().orElse(null);
            float[] box = thing == null ? new float[]{8.0F, height} : box(thing, p.wide);
            int begin = first ? 0 : from;
            out.add(new Row(begin, from + 1, 0.0F, box[1] + 14.0F, base, new float[]{0.0F, box[0] + 4.0F}, new int[]{from, from + 1}, List.of(), thing, first));
            from++;
            next++;
            first = false;
            continue;
         }

         // As many letters as fit, then back to the last place where a line may break.
         int stop = text.indexOf(Page.THING, from);
         stop = stop < 0 ? text.length() : stop;
         List<Run> runs = new ArrayList<>();
         List<Float> x = new ArrayList<>(List.of(left));
         List<Integer> at = new ArrayList<>(List.of(from));
         Run look = null;
         int i = from;
         for (; next < letters.size() && i < stop; next++) {
            String letter = letters.get(next);
            look = look == null || turns.get(i) ? look(fonts, p, links, i, head) : look;
            float end = x.get(x.size() - 1) + Ui.advance(g, look.font, letter);
            if (end > p.wide && i > from && !letter.isBlank()) {
               break;
            }

            i += letter.length();
            x.add(Math.min(end, p.wide + 4.0F));
            at.add(i);
         }

         int to = i;
         if (i < stop) {
            int nice = words.isBoundary(i) ? i : words.preceding(i);
            to = nice > from ? nice : i;
         }

         int n = at.indexOf(to);
         if (n < 0) {
            n = at.size() - 1;
            to = at.get(n);
         }

         // The letters after the break come again on the next line.
         next -= at.size() - 1 - n;
         // What looks the same is drawn together.
         int a = 0;
         while (a < n) {
            Run r = look(fonts, p, links, at.get(a), head);
            int b = a + 1;
            while (b < n && (!turns.get(at.get(b)) || same(r, look(fonts, p, links, at.get(b), head)))) {
               b++;
            }

            runs.add(new Run(at.get(a), at.get(b), x.get(a), x.get(b) - x.get(a), r.font, r.ink, r.under, r.strike, r.marker, r.link));
            a = b;
         }

         float[] xs = new float[n + 1];
         int[] as = new int[n + 1];
         for (int j = 0; j <= n; j++) {
            xs[j] = x.get(j);
            as[j] = at.get(j);
         }

         out.add(new Row(first ? 0 : from, to, left, height, base, xs, as, runs, null, first));
         first = false;
         from = to;
      } while (from < text.length());
      return out;
   }

   /** A picture is always a letter of its own, also with a mark right behind it. */
   private static List<String> letters(String text, int from) {
      List<String> out = new ArrayList<>();
      for (int at = text.indexOf(Page.THING, from); at >= 0; at = text.indexOf(Page.THING, from)) {
         out.addAll(Emoji.letters(text.substring(from, at)));
         out.add(String.valueOf(Page.THING));
         from = at + 1;
      }

      out.addAll(Emoji.letters(text.substring(from)));
      return out;
   }

   private static Run look(PhoneOS.Fonts fonts, Para p, String[] links, int at, Page.Head head) {
      boolean done = head.kind() == Page.Kind.DONE;
      return new Run(0, 0, 0.0F, 0.0F, font(fonts, p, at), value(p, Page.INK, at), value(p, Page.UNDER, at) != null,
         done || value(p, Page.STRIKE, at) != null, value(p, Page.MARKER, at), links[at]);
   }

   private static boolean same(Run a, Run b) {
      return a.font.equals(b.font) && Objects.equals(a.ink, b.ink) && a.under == b.under && a.strike == b.strike && Objects.equals(a.marker, b.marker) && Objects.equals(a.link, b.link);
   }

   static float[] box(Mark m, float wide) {
      if (m.kind().equals(Page.RECORDING)) {
         return new float[]{wide, 68.0F};
      }

      float w = 4.0F;
      float h = 3.0F;
      boolean large = true;
      String[] v = m.value() == null ? new String[0] : m.value().split("\\|");
      if (v.length >= 4) {
         try {
            w = Math.max(1.0F, Float.parseFloat(v[1]));
            h = Math.max(1.0F, Float.parseFloat(v[2]));
            large = !v[3].equals("0");
         } catch (NumberFormatException e) {
            // As if it were a photo.
         }
      }

      float k = Math.min((large ? wide : wide * 0.46F) / w, (large ? 640.0F : 300.0F) / h);
      return new float[]{Math.max(24.0F, w * k), Math.max(24.0F, h * k)};
   }

   // ------------------------------------------------------------ drawing

   private static Color ink(String value) {
      try {
         return Papers.ink(Integer.parseInt(value));
      } catch (NumberFormatException e) {
         return Ui.LABEL;
      }
   }

   private static Color marker(String value) {
      try {
         return Papers.marker(Integer.parseInt(value));
      } catch (NumberFormatException e) {
         return Papers.marker(0);
      }
   }

   /** One line, its top at y. The places that can be tapped are added to {@code spots}. */
   static void draw(Graphics2D g, PhoneOS.Fonts fonts, Line l, String text, float x, float y, int size, Color accent, Things things, List<Spot> spots) {
      Row r = l.row;
      float k = SIZES[size];
      float base = y + r.base;
      if (Page.QUOTE.equals(l.style)) {
         g.setColor(accent);
         g.fill(new Rectangle2D.Float(x + 2.0F, y, 4.0F, r.height));
      }

      if (r.first && l.head.kind() != Page.Kind.NONE) {
         sign(g, fonts, l.head, x + r.left - 32.0F * k, y + r.height * 0.5F, base, k, accent);
      }

      if (r.thing != null) {
         float[] box = box(r.thing, r.thing.kind().equals(Page.RECORDING) ? r.x[1] - 4.0F : PhoneOS.W);
         things.draw(g, l.thing(), x, y + 7.0F, r.thing.kind().equals(Page.RECORDING) ? box[0] : r.x[1] - 4.0F, r.height - 14.0F);
         return;
      }

      boolean done = l.head.kind() == Page.Kind.DONE;
      boolean quote = Page.QUOTE.equals(l.style);
      for (Run u : r.runs) {
         String s = text.substring(l.start + u.from, l.start + u.to);
         boolean link = u.link != null && !u.link.startsWith("#");
         Color c = done ? Ui.SECONDARY : link ? Ui.BLUE : u.ink != null ? ink(u.ink) : u.link != null ? accent : quote ? Ui.SECONDARY : Ui.LABEL;
         if (u.marker != null) {
            g.setColor(marker(u.marker));
            g.fill(Ui.round(x + u.x - 1.0F, y + 2.0F, u.wide + 2.0F, r.height - 4.0F, 7.0F));
         }

         Ui.text(g, u.font, c, s, x + u.x, base);
         float end = Math.max(0.0F, u.wide - (s.length() - s.stripTrailing().length()) * Ui.advance(g, u.font, " "));
         g.setColor(c);
         g.setStroke(new BasicStroke(Math.max(1.4F, u.font.getSize2D() * 0.065F)));
         if (u.under || link) {
            g.draw(new Line2D.Float(x + u.x, base + 4.0F * k, x + u.x + end, base + 4.0F * k));
         }

         if (u.strike) {
            float sy = base - u.font.getSize2D() * 0.29F;
            g.draw(new Line2D.Float(x + u.x, sy, x + u.x + end, sy));
         }

         if (link && spots != null) {
            spots.add(new Spot(x + u.x, y, u.wide, r.height, u.link));
         }
      }
   }

   private static void sign(Graphics2D g, PhoneOS.Fonts fonts, Page.Head h, float x, float cy, float base, float k, Color accent) {
      switch (h.kind()) {
         case BULLET -> {
            g.setColor(Ui.LABEL);
            float d = 7.0F * k;
            if (h.step() % 2 == 0) {
               g.fill(new Ellipse2D.Float(x + 9.0F * k, cy - d * 0.5F, d, d));
            } else {
               g.setStroke(new BasicStroke(1.6F * k));
               g.draw(new Ellipse2D.Float(x + 9.0F * k, cy - d * 0.5F, d, d));
            }
         }
         case NUMBER -> {
            Font f = fonts.thai(21.0F * k);
            String s = h.number() + ".";
            float w = Ui.width(g, f, s);
            Ui.text(g, f, Ui.SECONDARY, s, Math.max(x - 14.0F, x + 25.0F * k - w), base);
         }
         default -> box(g, x + 11.0F * k, cy, 22.0F * k, h.kind() == Page.Kind.DONE, accent, Ui.GRAY);
      }
   }

   /** The round box of a list, ticked or not. */
   static void box(Graphics2D g, float cx, float cy, float d, boolean on, Color accent, Color off) {
      if (!on) {
         g.setColor(off);
         g.setStroke(new BasicStroke(Math.max(1.3F, d * 0.08F)));
         g.draw(new Ellipse2D.Float(cx - d * 0.45F, cy - d * 0.45F, d * 0.9F, d * 0.9F));
         return;
      }

      g.setColor(accent);
      g.fill(new Ellipse2D.Float(cx - d * 0.5F, cy - d * 0.5F, d, d));
      dev.ossphone.os.Icons.CHECK.draw(g, cx, cy, d * 0.74F, Color.WHITE);
   }

   /** The paper under it: {@code top} is where the text begins now, scrolled. */
   static void paper(Graphics2D g, int paper, int lines, float y, float h, float top, int size) {
      g.setColor(Papers.paper(paper));
      g.fill(new Rectangle2D.Float(0.0F, y, PhoneOS.W, h));
      if (lines == 0) {
         return;
      }

      float step = step(size);
      g.setColor(Ui.shade(0x1E3C5078, 0x22B4C8F0));
      float first = top + (float)Math.ceil((y - top) / step) * step;
      for (float ly = first; ly < y + h; ly += step) {
         if (lines == 3) {
            for (float lx = Ui.MARGIN; lx < PhoneOS.W; lx += step) {
               g.fill(new Ellipse2D.Float(lx - 1.5F, ly - 1.5F, 3.0F, 3.0F));
            }
         } else {
            g.fill(new Rectangle2D.Float(0.0F, ly, PhoneOS.W, 1.2F));
         }
      }

      if (lines == 2) {
         for (float lx = Ui.MARGIN; lx < PhoneOS.W; lx += step) {
            g.fill(new Rectangle2D.Float(lx, y, 1.2F, h));
         }
      }
   }
}
