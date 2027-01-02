package dev.ossphone.note;

import dev.ossphone.note.Note.Mark;
import dev.ossphone.os.Keys;
import dev.ossphone.os.TextEdit;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The note that is being written: its text, how parts of it look, lists, and the way back.
 *
 * <p>Lists are signs in the text itself, so a note stays readable wherever its text goes: {@code ☐}, {@code ☑}, {@code •}
 * or {@code 1.} at the start of a line, three spaces before it for each step to the right. Everything else is a
 * {@link Mark} beside the text.
 */
public final class Page {
   /** Stands in the text for a picture or a recording. */
   public static final char THING = '\uFFFC';
   public static final int LONGEST = 100_000;
   public static final String BOLD = "b";
   public static final String ITALIC = "i";
   public static final String UNDER = "u";
   public static final String STRIKE = "s";
   public static final String INK = "ink";
   public static final String MARKER = "hl";
   /** Of a whole line. */
   public static final String TITLE = "h1";
   public static final String HEADING = "h2";
   public static final String SMALL_HEADING = "h3";
   public static final String QUOTE = "q";
   public static final String PICTURE = "pic";
   public static final String RECORDING = "rec";
   private static final Set<String> OF_LINES = Set.of(TITLE, HEADING, SMALL_HEADING, QUOTE);
   private static final Set<String> THINGS = Set.of(PICTURE, RECORDING);
   public static final String STEP = "   ";
   private static final int DEEPEST = 4;
   private static final int MOST_STEPS = 200;
   /** Steps to the right, and then the sign of the list. */
   private static final Pattern LIST = Pattern.compile("((?: {3}){0," + DEEPEST + "})(?:([\u2610\u2611\u2022]) |(\\d{1,4})\\. )");

   public enum Kind { NONE, TODO, DONE, BULLET, NUMBER }

   /** How a line begins: {@code length} letters of it are the steps and the sign. */
   public record Head(Kind kind, int step, int number, int length) {
   }

   private static final Head PLAIN = new Head(Kind.NONE, 0, 0, 0);

   private record State(String text, List<Mark> marks, int from, int to) {
   }

   public final TextEdit edit;
   private List<Mark> marks;
   private final Deque<State> back = new ArrayDeque<>();
   private final Deque<State> ahead = new ArrayDeque<>();
   /** Letters typed one after the other are one step back. */
   private long typedAt;
   private int typedTo = -1;
   /** What was switched on or off for the letters that come next, at this place. */
   private final Set<Mark> next = new HashSet<>();
   private final Set<String> off = new HashSet<>();
   private int nextAt = -1;
   private int revision;

   public Page(String text, List<Mark> marks) {
      this.edit = new TextEdit(text, LONGEST);
      this.marks = List.copyOf(marks);
      this.tidy();
   }

   public String text() {
      return this.edit.text();
   }

   public List<Mark> marks() {
      return this.marks;
   }

   /** Changes with the text and its marks. */
   public int revision() {
      return this.revision;
   }

   // ------------------------------------------------------------ lines

   public static Head head(String line) {
      Matcher m = LIST.matcher(line);
      if (!m.lookingAt()) {
         return PLAIN;
      }

      String sign = m.group(2);
      Kind k = sign == null ? Kind.NUMBER : sign.equals("\u2022") ? Kind.BULLET : sign.equals("\u2610") ? Kind.TODO : Kind.DONE;
      return new Head(k, m.group(1).length() / 3, sign == null ? Integer.parseInt(m.group(3)) : 0, m.end());
   }

   private static String sign(Kind k, int step, int number) {
      return STEP.repeat(step) + switch (k) {
         case TODO -> "\u2610 ";
         case DONE -> "\u2611 ";
         case BULLET -> "\u2022 ";
         case NUMBER -> number + ". ";
         case NONE -> "";
      };
   }

   public int start(int at) {
      return at <= 0 ? 0 : this.text().lastIndexOf('\n', at - 1) + 1;
   }

   public int end(int at) {
      int e = this.text().indexOf('\n', at);
      return e < 0 ? this.text().length() : e;
   }

   public String line(int at) {
      return this.text().substring(this.start(at), this.end(at));
   }

   /** What the line there is: {@link #TITLE}, ... or null. */
   public String style(int at) {
      int s = this.start(at);
      for (Mark m : this.marks) {
         if (m.from() == s && OF_LINES.contains(m.kind())) {
            return m.kind();
         }
      }

      return null;
   }

   /** Where the lines of the chosen part begin, the last one first: they can be changed in this order. */
   private List<Integer> chosenLines() {
      List<Integer> out = new ArrayList<>();
      int last = this.edit.to();
      if (this.edit.chosen() && last > this.edit.from() && this.start(last) == last) {
         last--;
      }

      for (int s = this.start(last); ; s = this.start(s - 1)) {
         out.add(s);
         if (s <= this.edit.from() || s == 0) {
            return out;
         }
      }
   }

   // ------------------------------------------------------------ changing the text

   /** Everything goes through here: the marks move along. */
   private void swap(int from, int to, String with) {
      String t = this.text();
      int room = LONGEST - (t.length() - (to - from));
      String in = with.length() > room ? with.substring(0, Math.max(0, room)) : with;
      int a = this.edit.from();
      int b = this.edit.to();
      this.edit.go(from, false);
      this.edit.go(to, true);
      this.edit.insert(in);
      int n = in.length();
      this.edit.go(along(a, from, to, n), false);
      this.edit.go(along(b, from, to, n), true);
      this.move(from, to, n, in.indexOf('\n') >= 0);
   }

   private static int along(int at, int from, int to, int n) {
      return at >= to ? at + n - (to - from) : at > from ? from + n : at;
   }

   private void move(int from, int to, int n, boolean broken) {
      List<Mark> out = new ArrayList<>();
      int by = n - (to - from);
      for (Mark m : this.marks) {
         boolean line = OF_LINES.contains(m.kind());
         // What is put right before a mark is not in it; but a heading begins with its line, whatever is written there.
         boolean stays = line && from == to && m.from() == from && !broken;
         int f = stays ? m.from() : m.from() >= to ? m.from() + by : m.from() > from ? from + n : m.from();
         int t = m.to() >= to && !(m.to() == from) ? m.to() + by : m.to() > from ? from : m.to();
         if (line ? m.from() < to && m.from() > from && by < 0 && n == 0 : t <= f) {
            continue;
         }

         out.add(m.at(f, Math.max(f, t)));
      }

      this.marks = out;
      this.tidy();
   }

   /** Marks of lines are as long as their line, things have their letter, and what touches is one. */
   private void tidy() {
      this.revision++;
      String t = this.text();
      List<Mark> out = new ArrayList<>();
      Set<Integer> lines = new HashSet<>();
      for (Mark m : this.marks) {
         if (OF_LINES.contains(m.kind())) {
            if ((m.from() == 0 || t.charAt(m.from() - 1) == '\n') && lines.add(m.from())) {
               out.add(m.at(m.from(), this.end(m.from())));
            }
         } else if (THINGS.contains(m.kind())) {
            if (m.from() < t.length() && t.charAt(m.from()) == THING) {
               out.add(m.at(m.from(), m.from() + 1));
            }
         } else if (m.from() < m.to() && m.to() <= t.length()) {
            out.add(m);
         }
      }

      out.sort((a, b) -> a.kind().equals(b.kind()) ? Integer.compare(a.from(), b.from()) : a.kind().compareTo(b.kind()));
      for (int i = out.size() - 1; i > 0; i--) {
         Mark a = out.get(i - 1);
         Mark b = out.get(i);
         if (a.kind().equals(b.kind()) && Objects.equals(a.value(), b.value()) && a.to() >= b.from() && !OF_LINES.contains(a.kind()) && !THINGS.contains(a.kind())) {
            out.set(i - 1, a.at(a.from(), Math.max(a.to(), b.to())));
            out.remove(i);
         }
      }

      this.marks = List.copyOf(out);
   }

   /** Before a change that can be taken back. */
   private void step() {
      this.keep();
      this.typedTo = -1;
   }

   private void keep() {
      this.back.push(new State(this.text(), this.marks, this.edit.from(), this.edit.to()));
      if (this.back.size() > MOST_STEPS) {
         this.back.removeLast();
      }

      this.ahead.clear();
   }

   private boolean go(Deque<State> from, Deque<State> to) {
      if (from.isEmpty()) {
         return false;
      }

      to.push(new State(this.text(), this.marks, this.edit.from(), this.edit.to()));
      State s = from.pop();
      this.edit.set(s.text);
      this.edit.go(s.from, false);
      this.edit.go(s.to, true);
      this.marks = s.marks;
      this.typedTo = -1;
      this.revision++;
      return true;
   }

   public boolean undo() {
      return this.go(this.back, this.ahead);
   }

   public boolean redo() {
      return this.go(this.ahead, this.back);
   }

   public boolean canUndo() {
      return !this.back.isEmpty();
   }

   public boolean canRedo() {
      return !this.ahead.isEmpty();
   }

   // ------------------------------------------------------------ typing

   /** Letters, or a text with several lines. */
   public void type(String s) {
      if (s.isEmpty()) {
         return;
      }

      boolean one = s.codePointCount(0, s.length()) == 1 && !this.edit.chosen();
      long now = System.nanoTime();
      if (!one || this.typedTo != this.edit.caret() || now - this.typedAt > 1_500_000_000L || s.equals(" ")) {
         this.keep();
      }

      int from = this.edit.from();
      Set<Mark> looks = this.looks();
      this.swap(from, this.edit.to(), s);
      int to = Math.min(this.text().length(), from + s.length());
      this.edit.go(to, false);
      this.dress(from, to, looks);
      if (one) {
         this.shorthand(s);
      }

      this.typedTo = this.edit.caret();
      this.typedAt = now;
      this.nextAt = -1;
   }

   /** The new letters look like this, and not like what is around them. */
   private void dress(int from, int to, Set<Mark> looks) {
      for (String kind : List.of(BOLD, ITALIC, UNDER, STRIKE, INK, MARKER)) {
         Mark want = looks.stream().filter(m -> m.kind().equals(kind)).findFirst().orElse(null);
         this.paint(from, to, kind, want == null ? null : want.value(), want != null);
      }
   }

   /** How the next letter will look. */
   private Set<Mark> looks() {
      int at = this.edit.from();
      Set<Mark> out = new HashSet<>();
      // Like the letter before, or like the first one that is written over.
      int of = this.edit.chosen() ? at : at - 1;
      if (of >= this.start(at)) {
         for (Mark m : this.marks) {
            if (m.from() <= of && m.to() > of && !OF_LINES.contains(m.kind()) && !THINGS.contains(m.kind())) {
               out.add(m.at(0, 0));
            }
         }
      }

      if (this.nextAt == at) {
         out.removeIf(m -> this.off.contains(m.kind()) || this.next.stream().anyMatch(o -> o.kind().equals(m.kind())));
         out.addAll(this.next);
      }

      return out;
   }

   /** What people type elsewhere to begin a list, and a sum that ends with "=". */
   private void shorthand(String s) {
      int at = this.edit.caret();
      int start = this.start(at);
      String before = this.text().substring(start, at);
      if (s.equals(" ") || s.equals("]")) {
         String sign = switch (before) {
            case "- ", "* " -> "\u2022 ";
            case "[] ", "[ ] " -> "\u2610 ";
            case "[x] ", "[X] " -> "\u2611 ";
            default -> null;
         };
         String style = switch (before) {
            case "# " -> TITLE;
            case "## " -> HEADING;
            case "### " -> SMALL_HEADING;
            case "> " -> QUOTE;
            default -> null;
         };
         if (sign != null || style != null) {
            this.keep();
            this.swap(start, at, sign == null ? "" : sign);
            this.edit.go(start + (sign == null ? 0 : sign.length()), false);
            if (style != null) {
               this.style(start, style);
            }
         }
      } else if (s.equals("=")) {
         String is = Sums.after(before.substring(0, before.length() - 1));
         if (is != null) {
            this.keep();
            this.swap(at, at, " " + is);
            this.edit.go(at + is.length() + 1, false);
         }
      }
   }

   public void enter() {
      this.step();
      if (this.edit.chosen()) {
         this.swap(this.edit.from(), this.edit.to(), "");
      }

      int at = this.edit.caret();
      int start = this.start(at);
      Head h = head(this.line(at));
      if (h.kind == Kind.NONE || at < start + h.length) {
         this.swap(at, at, "\n");
         this.edit.go(at + 1, false);
         return;
      }

      if (this.line(at).length() == h.length) {
         // An empty line of a list: a step back to the left, and then out of the list.
         String less = h.step > 0 ? sign(h.kind, h.step - 1, h.number) : "";
         this.swap(start, start + h.length, less);
         this.edit.go(start + less.length(), false);
         this.count();
         return;
      }

      String sign = sign(h.kind == Kind.DONE ? Kind.TODO : h.kind, h.step, h.number + 1);
      this.swap(at, at, "\n" + sign);
      this.edit.go(at + 1 + sign.length(), false);
      this.count();
   }

   /** The keys of a text, and the ways back. False if it does nothing here. */
   public boolean key(int key) {
      if (key == Keys.UNDO) {
         this.undo();
         return true;
      } else if (key == Keys.REDO) {
         this.redo();
         return true;
      } else if (key == Keys.BOLD || key == Keys.ITALIC || key == Keys.UNDERLINE) {
         this.toggle(key == Keys.BOLD ? BOLD : key == Keys.ITALIC ? ITALIC : UNDER, null);
         return true;
      } else if (Keys.enter(key)) {
         this.enter();
         return true;
      }

      boolean keep = key > 0 && (key & Keys.SHIFTED) != 0;
      int k = keep ? key & ~Keys.SHIFTED : key;
      int was = this.edit.caret();
      if (k == Keys.BACKSPACE || k == Keys.DELETE || k == Keys.CUT) {
         this.erase(k);
         return true;
      } else if (!this.edit.key(key)) {
         return false;
      }

      this.snap(this.edit.caret() < was, keep);
      return true;
   }

   private void erase(int k) {
      if (k == Keys.CUT) {
         if (!this.edit.chosen()) {
            return;
         }

         dev.ossphone.os.Device.get().copy(plain(this.edit.selected()));
      }

      int at = this.edit.caret();
      if (!this.edit.chosen()) {
         int start = this.start(at);
         Head h = head(this.line(at));
         if (k == Keys.BACKSPACE && h.kind != Kind.NONE && at == start + h.length) {
            this.step();
            String less = h.step > 0 ? sign(h.kind, h.step - 1, h.number) : "";
            this.swap(start, at, less);
            this.edit.go(start + less.length(), false);
            this.count();
            return;
         } else if (k == Keys.BACKSPACE && at == start && this.style(at) != null) {
            // First it is no heading any more.
            this.step();
            this.style(start, null);
            return;
         }

         // Where the field itself would delete: what one letter is, it knows.
         String t = this.text();
         int from = k == Keys.BACKSPACE ? dev.ossphone.os.apps.MessagesApp.shorter(t.substring(0, at)).length() : at;
         int to = k == Keys.BACKSPACE || at >= t.length() ? at : t.offsetByCodePoints(at, 1);
         if (k == Keys.DELETE && to > at && t.charAt(at) == '\n') {
            // The sign of a list goes with the line break.
            to += head(t.substring(to, this.end(to))).length;
         }

         if (from == to) {
            return;
         }

         boolean same = this.typedTo == -2 - at && System.nanoTime() - this.typedAt < 1_500_000_000L;
         if (!same) {
            this.keep();
         }

         this.swap(from, to, "");
         this.edit.go(from, false);
         this.typedTo = -2 - from;
         this.typedAt = System.nanoTime();
      } else {
         this.step();
         int from = this.edit.from();
         this.swap(from, this.edit.to(), "");
         this.edit.go(from, false);
      }

      this.count();
   }

   /** The caret does not stand in the sign of a list. */
   public void snap(boolean left, boolean keep) {
      int at = this.edit.caret();
      int start = this.start(at);
      int past = start + head(this.line(at)).length;
      if (at < past) {
         this.edit.go(left && start > 0 && at != start ? start - 1 : past, keep);
      }
   }

   public void go(int at, boolean keep) {
      this.edit.go(at, keep);
      this.snap(false, keep);
      this.typedTo = -1;
   }

   /** The numbers of every list in order, each beginning with what its first line says. */
   private void count() {
      int[] at = new int[DEEPEST + 1];
      String t = this.text();
      int start = 0;
      while (start <= t.length()) {
         int end = t.indexOf('\n', start);
         end = end < 0 ? t.length() : end;
         Head h = head(t.substring(start, end));
         if (h.kind == Kind.NUMBER) {
            int should = at[h.step] == 0 ? h.number : at[h.step] + 1;
            if (should != h.number && should <= 9999) {
               String sign = sign(Kind.NUMBER, h.step, should);
               this.swap(start, start + h.length, sign);
               t = this.text();
               end += sign.length() - h.length;
            }

            at[h.step] = should;
            java.util.Arrays.fill(at, h.step + 1, at.length, 0);
         } else {
            // Something deeper in between does not end a list.
            java.util.Arrays.fill(at, h.kind == Kind.NONE ? 0 : h.step, at.length, 0);
         }

         start = end + 1;
      }
   }

   // ------------------------------------------------------------ how it looks

   private void style(int start, String kind) {
      List<Mark> out = new ArrayList<>(this.marks);
      out.removeIf(m -> m.from() == start && OF_LINES.contains(m.kind()));
      if (kind != null) {
         out.add(new Mark(start, this.end(start), kind, null));
      }

      this.marks = out;
      this.tidy();
   }

   /** Makes the chosen lines a heading or a quote; null or the same again: plain ones. */
   public void line(String kind) {
      this.step();
      List<Integer> lines = this.chosenLines();
      boolean all = kind != null && lines.stream().allMatch(s -> kind.equals(this.style(s)));
      for (int s : lines) {
         int sign = head(this.line(s)).length;
         if (sign > 0 && kind != null && !kind.equals(QUOTE)) {
            this.swap(s, s + sign, "");
         }

         this.style(s, all ? null : kind);
      }
   }

   /** Makes the chosen lines a list of this kind, or plain ones if they are one. */
   public void list(Kind kind) {
      this.step();
      List<Integer> lines = this.chosenLines();
      boolean all = lines.stream().allMatch(s -> same(head(this.line(s)).kind, kind));
      for (int s : lines) {
         Head h = head(this.line(s));
         if (!all && lines.size() > 1 && this.line(s).isBlank()) {
            continue;
         }

         if (!QUOTE.equals(this.style(s))) {
            this.style(s, null);
         }

         boolean end = !this.edit.chosen() && this.edit.caret() == s + h.length;
         String sign = all ? "" : sign(kind, h.step, 1);
         this.swap(s, s + h.length, sign);
         if (end) {
            this.edit.go(s + sign.length(), false);
         }
      }

      this.count();
      this.snap(false, this.edit.chosen());
   }

   private static boolean same(Kind a, Kind b) {
      return a == b || a == Kind.DONE && b == Kind.TODO;
   }

   /** One step to the right or back. */
   public void shift(int by) {
      this.step();
      for (int s : this.chosenLines()) {
         Head h = head(this.line(s));
         int to = Math.max(0, Math.min(DEEPEST, h.step + by));
         if (h.kind == Kind.NONE) {
            if (by > 0) {
               this.swap(s, s, STEP);
            } else if (this.line(s).startsWith(STEP)) {
               this.swap(s, s + STEP.length(), "");
            }
         } else if (to != h.step) {
            boolean end = !this.edit.chosen() && this.edit.caret() == s + h.length;
            String sign = sign(h.kind, to, h.kind == Kind.NUMBER && by > 0 ? 1 : h.number);
            this.swap(s, s + h.length, sign);
            if (end) {
               this.edit.go(s + sign.length(), false);
            }
         }
      }

      this.count();
   }

   /** Ticks it, or takes the tick away. */
   public void tick(int start) {
      Head h = head(this.line(start));
      if (h.kind == Kind.TODO || h.kind == Kind.DONE) {
         this.step();
         this.swap(start + h.length - 2, start + h.length - 1, h.kind == Kind.TODO ? "\u2611" : "\u2610");
      }
   }

   public void tickAll(boolean on) {
      this.step();
      String t = this.text();
      for (int s = 0; s <= t.length(); s = this.end(s) + 1) {
         Head h = head(this.line(s));
         if (h.kind == (on ? Kind.TODO : Kind.DONE)) {
            this.swap(s + h.length - 2, s + h.length - 1, on ? "\u2611" : "\u2610");
         }
      }
   }

   /** How many of the list are ticked, and how many there are. */
   public static int[] ticks(String text) {
      int done = 0;
      int all = 0;
      if (text.indexOf('\u2610') >= 0 || text.indexOf('\u2611') >= 0) {
         for (String l : text.split("\n")) {
            Kind k = head(l).kind;
            done += k == Kind.DONE ? 1 : 0;
            all += k == Kind.DONE || k == Kind.TODO ? 1 : 0;
         }
      }

      return new int[]{done, all};
   }

   /** In every list the ticked ones go below the others, or away. */
   public void clear(boolean away) {
      this.step();
      String t = this.text();
      int s = 0;
      while (s <= this.text().length()) {
         // A list: lines with boxes, one right after the other. What is further right goes along with what it belongs to.
         List<int[]> blocks = new ArrayList<>();
         int at = s;
         while (at <= this.text().length() && boxed(head(this.line(at)))) {
            int step = head(this.line(at)).step;
            int end = this.end(at);
            while (end < this.text().length() && boxed(head(this.line(end + 1))) && head(this.line(end + 1)).step > step) {
               end = this.end(end + 1);
            }

            blocks.add(new int[]{at, end, head(this.line(at)).kind == Kind.DONE ? 1 : 0});
            at = end + 1;
         }

         if (blocks.isEmpty()) {
            s = this.end(s) + 1;
            continue;
         }

         s = at;
         if (away) {
            for (int i = blocks.size() - 1; i >= 0; i--) {
               int[] b = blocks.get(i);
               if (b[2] == 1) {
                  boolean last = b[1] >= this.text().length();
                  int from = last && b[0] > 0 ? b[0] - 1 : b[0];
                  int to = last ? b[1] : b[1] + 1;
                  this.swap(from, to, "");
                  s -= to - from;
               }
            }

            s = Math.max(0, s);
         } else {
            this.sink(blocks);
         }
      }

      if (t.equals(this.text())) {
         this.back.poll();
      }
   }

   private static boolean boxed(Head h) {
      return h.kind == Kind.TODO || h.kind == Kind.DONE;
   }

   /** The same lines in another order, with what they look like. */
   private void sink(List<int[]> blocks) {
      List<int[]> order = new ArrayList<>(blocks);
      order.sort((a, b) -> Integer.compare(a[2], b[2]));
      int from = blocks.get(0)[0];
      int to = blocks.get(blocks.size() - 1)[1];
      StringBuilder text = new StringBuilder();
      List<Mark> out = new ArrayList<>();
      this.marks.stream().filter(m -> m.to() < from || m.from() > to || m.from() < from || m.to() > to).forEach(out::add);
      for (int[] b : order) {
         if (!text.isEmpty()) {
            text.append('\n');
         }

         int by = from + text.length() - b[0];
         for (Mark m : this.marks) {
            int f = Math.max(m.from(), b[0]);
            int e = Math.min(m.to(), b[1]);
            if (m.from() >= from && m.to() <= to && f <= e && (f < e || OF_LINES.contains(m.kind()))) {
               out.add(m.at(f + by, e + by));
            }
         }

         text.append(this.text(), b[0], b[1]);
      }

      int caret = this.edit.caret();
      this.edit.go(from, false);
      this.edit.go(to, true);
      this.edit.insert(text.toString());
      this.edit.go(caret, false);
      this.marks = out;
      this.tidy();
      this.snap(false, false);
   }

   /** What the chosen part, or the next letter, looks like: the value of such a mark, "" if it has none; null: it has not. */
   public String has(String kind) {
      if (!this.edit.chosen()) {
         return this.looks().stream().filter(m -> m.kind().equals(kind)).findFirst().map(m -> m.value() == null ? "" : m.value()).orElse(null);
      }

      int at = this.edit.from();
      String value = null;
      for (Mark m : this.marks) {
         if (m.kind().equals(kind) && m.from() <= at && m.to() > at) {
            at = m.to();
            value = m.value() == null ? "" : m.value();
         }
      }

      return at >= this.edit.to() ? value : null;
   }

   /** Switches it for the chosen part or for what is typed next. */
   public void toggle(String kind, String value) {
      String is = this.has(kind);
      boolean on = is == null || value != null && !value.equals(is);
      if (this.edit.chosen()) {
         this.step();
         this.paint(this.edit.from(), this.edit.to(), kind, value, on);
         return;
      }

      int at = this.edit.caret();
      if (this.nextAt != at) {
         this.nextAt = at;
         this.next.clear();
         this.off.clear();
      }

      this.next.removeIf(m -> m.kind().equals(kind));
      this.off.remove(kind);
      if (on) {
         this.next.add(new Mark(0, 0, kind, value));
      } else {
         this.off.add(kind);
      }

      this.revision++;
   }

   private void paint(int from, int to, String kind, String value, boolean on) {
      List<Mark> out = new ArrayList<>();
      for (Mark m : this.marks) {
         if (!m.kind().equals(kind) || m.to() <= from || m.from() >= to) {
            out.add(m);
            continue;
         }

         if (m.from() < from) {
            out.add(m.at(m.from(), from));
         }

         if (m.to() > to) {
            out.add(m.at(to, m.to()));
         }
      }

      if (on && from < to) {
         out.add(new Mark(from, to, kind, value));
      }

      this.marks = out;
      this.tidy();
   }

   /** Takes all colors and weights off the chosen part. */
   public void plain() {
      this.step();
      for (String kind : List.of(BOLD, ITALIC, UNDER, STRIKE, INK, MARKER)) {
         this.paint(this.edit.from(), this.edit.to(), kind, null, false);
      }
   }

   // ------------------------------------------------------------ things

   /** Puts a picture or a recording on a line of its own. */
   public void put(String kind, String value) {
      this.step();
      if (this.edit.chosen()) {
         this.edit.go(this.edit.to(), false);
      }

      int at = this.edit.caret();
      String line = this.line(at);
      if (!line.isBlank()) {
         at = this.end(at);
         this.swap(at, at, "\n");
         at++;
      } else {
         int s = this.start(at);
         this.swap(s, this.end(s), "");
         at = s;
      }

      this.swap(at, at, String.valueOf(THING));
      List<Mark> out = new ArrayList<>(this.marks);
      out.add(new Mark(at, at + 1, kind, value));
      this.marks = out;
      this.tidy();
      if (at + 1 >= this.text().length()) {
         this.swap(at + 1, at + 1, "\n");
      }

      this.edit.go(at + 2, false);
   }

   public void value(Mark of, String value) {
      this.step();
      this.marks = this.marks.stream().map(m -> m.equals(of) ? new Mark(m.from(), m.to(), m.kind(), value) : m).toList();
      this.tidy();
   }

   public void remove(Mark thing) {
      this.step();
      int from = thing.from();
      int to = thing.to();
      if (this.start(from) == from && this.end(to) == to && to < this.text().length()) {
         to++;
      }

      this.swap(from, to, "");
   }

   /** The text for other places: without pictures and recordings. */
   public static String plain(String text) {
      return text.indexOf(THING) < 0 ? text : text.replace(THING + "\n", "").replace(String.valueOf(THING), "");
   }

   /** What comes from elsewhere, with its lists as ours. */
   public static String clean(String text) {
      String t = text.replaceAll("\\R", "\n").replace("\t", STEP).replace(String.valueOf(THING), "");
      if (t.indexOf('\n') < 0) {
         return t;
      }

      return t.replaceAll("(?m)^((?: {3})*) {0,2}[-*+] \\[ ?\\] ", "$1\u2610 ").replaceAll("(?m)^((?: {3})*) {0,2}[-*+] \\[[xX]\\] ", "$1\u2611 ").replaceAll("(?m)^((?: {3})*) {0,2}[-*] ", "$1\u2022 ");
   }

   // ------------------------------------------------------------ finding

   public List<Integer> find(String what) {
      List<Integer> out = new ArrayList<>();
      String t = this.text().toLowerCase(java.util.Locale.ROOT);
      String w = what.toLowerCase(java.util.Locale.ROOT);
      if (!w.isEmpty() && t.length() == this.text().length()) {
         for (int i = t.indexOf(w); i >= 0 && out.size() < 2000; i = t.indexOf(w, i + w.length())) {
            out.add(i);
         }
      }

      return out;
   }

   public int replaceAll(String what, String with) {
      List<Integer> all = this.find(what);
      if (!all.isEmpty()) {
         this.step();
         for (int i = all.size() - 1; i >= 0; i--) {
            this.swap(all.get(i), all.get(i) + what.length(), with);
         }
      }

      return all.size();
   }
}
