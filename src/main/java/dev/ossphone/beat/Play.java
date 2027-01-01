package dev.ossphone.beat;

import java.util.ArrayList;
import java.util.List;

/** One go at a chart: what was hit, how well, and the score. All times are milliseconds of the song. */
public final class Play {
   public enum Mark { PERFECT, GREAT, GOOD, OK, MISS }

   private static final int[] WORTH = {100, 98, 65, 35, 0};
   /** Letting go is harder to time than pressing. */
   private static final double SOFT = 1.6;
   /** Of the score, this much is for how well, the rest for not breaking the row. */
   private static final double EXACT = 800_000.0;
   /** What each mark does to the life, of 1. */
   private static final double[] HEALS = {0.014, 0.010, 0.004, -0.015, -0.075};

   public static final class State {
      public final Chart.Note note;
      public Mark head;
      public Mark tail;
      /** The key was let go too early. */
      public boolean dropped;

      State(Chart.Note note) {
         this.note = note;
      }

      public boolean over() {
         return this.head != null && (!this.note.hold() || this.tail != null);
      }

      public boolean held() {
         return this.head != null && this.head != Mark.MISS && this.note.hold() && this.tail == null;
      }
   }

   public final Chart chart;
   /** By lane, in order. */
   public final List<List<State>> lanes = new ArrayList<>();
   private final int[] next;
   private final double[] windows;
   private final int judged;
   public final int[] marks = new int[Mark.values().length];
   public int combo;
   public int longest;
   private int seen;
   private long worth;
   private double row;
   private double rowMost;
   /** What the last one was, when, and how far off (less than 0: too early). */
   public Mark last;
   public double lastAt = -1.0E9;
   public double lastOff;
   private double offSum;
   private int offs;
   /** Plays by itself. */
   public final boolean watch;
   public final Mods mods;
   private final double times;
   /** How fast the song runs now: the player's hands stay as quick as they are, so the windows grow with it. */
   private double rate = 1.0;
   private double life = 1.0;
   private int lives;
   private boolean failed;

   /** Somebody else's go at a song that is not here: what they pressed is all there is to see, and they say how it goes. */
   private boolean shown;
   private int shownScore;
   private double shownExact = 1.0;

   public static Play shown(int lanes, Mods mods) {
      Play p = new Play(Chart.empty(lanes), mods, true);
      p.shown = true;
      return p;
   }

   /** They pressed a key. {@code to} is without end while it is still down; once more when it was let go. */
   public void shown(int lane, double from, double to) {
      List<State> l = this.lanes.get(lane);
      State s = new State(new Chart.Note(lane, from, to));
      if (!l.isEmpty() && l.get(l.size() - 1).note.at() == from) {
         s.head = l.get(l.size() - 1).head;
         l.set(l.size() - 1, s);
      } else {
         l.add(s);
      }
   }

   public void shown(int score, double exact, int combo) {
      this.shownScore = score;
      this.shownExact = exact;
      this.combo = combo;
   }

   public Play(Chart chart, boolean watch) {
      this(chart, watch ? Mods.of(Mod.AUTO) : new Mods());
   }

   /** @param chart what these mods have made of it already */
   public Play(Chart chart, Mods mods) {
      this(chart, mods, mods.watch());
   }

   private Play(Chart chart, Mods mods, boolean watch) {
      this.chart = chart;
      this.mods = mods;
      this.watch = watch;
      this.times = mods.worth();
      this.lives = mods.has(Mod.EASY) ? 2 : 0;
      this.next = new int[chart.lanes];
      double od = chart.strict;
      this.windows = new double[]{22.0, 64.0 - 3.0 * od, 97.0 - 3.0 * od, 127.0 - 3.0 * od, 158.0 - 3.0 * od};
      double wide = mods.has(Mod.EASY) ? 1.4 : mods.has(Mod.HARD_ROCK) ? 1.0 / 1.4 : 1.0;
      for (int i = 0; i < this.windows.length; i++) {
         this.windows[i] *= wide;
      }

      for (int i = 0; i < chart.lanes; i++) {
         this.lanes.add(new ArrayList<>());
      }

      int n = 0;
      for (Chart.Note note : chart.notes) {
         this.lanes.get(note.lane()).add(new State(note));
         n += note.hold() ? 2 : 1;
      }

      this.judged = n;
      for (int i = 1; i <= n; i++) {
         this.rowMost += Math.min(i, 400);
      }
   }

   public void rate(double rate) {
      this.rate = rate;
   }

   /** In the song's time. */
   private double window(int i) {
      return this.windows[i] * this.rate;
   }

   private Mark judge(double off, double soft) {
      double d = Math.abs(off) / soft / this.rate;
      for (int i = 0; i < 4; i++) {
         if (d <= this.windows[i]) {
            return Mark.values()[i];
         }
      }

      return Mark.MISS;
   }

   private void mark(Mark m, double now, double off) {
      if (this.failed) {
         return;
      }

      if (this.shown) {
         this.lastAt = now;
         return;
      }

      this.marks[m.ordinal()]++;
      this.seen++;
      this.worth += WORTH[m.ordinal()];
      this.combo = m == Mark.MISS ? 0 : this.combo + 1;
      this.longest = Math.max(this.longest, this.combo);
      this.row += Math.min(this.combo, 400);
      this.last = m;
      this.lastAt = now;
      this.lastOff = off / this.rate;
      if (m != Mark.MISS) {
         this.offSum += this.lastOff;
         this.offs++;
      }

      this.life = Math.min(1.0, this.life + HEALS[m.ordinal()]);
      if (this.life <= 0.0 && this.lives > 0) {
         this.lives--;
         this.life = 1.0;
      }

      this.failed = !this.watch && (this.mods.has(Mod.LIFE) && this.life <= 0.0
         || this.mods.has(Mod.SUDDEN) && m == Mark.MISS
         || this.mods.has(Mod.PERFECT) && m.ordinal() > Mark.GREAT.ordinal()
         || this.mods.has(Mod.EXACT) && this.reach() * 100.0 < this.mods.amount(Mod.EXACT));
   }

   /** The best it can still become. */
   private double reach() {
      return (this.worth + (this.judged - this.seen) * 100.0) / (this.judged * 100.0);
   }

   /** It ended before the song did. */
   public boolean failed() {
      return this.failed;
   }

   /** 0 to 1. */
   public double life() {
      return Math.max(0.0, this.life);
   }

   /** How many times it is filled again. */
   public int lives() {
      return this.lives;
   }

   private State first(int lane) {
      List<State> l = this.lanes.get(lane);
      while (this.next[lane] < l.size() && l.get(this.next[lane]).over()) {
         this.next[lane]++;
      }

      return this.next[lane] < l.size() ? l.get(this.next[lane]) : null;
   }

   /** Where in its lane the first one is that is not over. */
   public int next(int lane) {
      return this.next[lane];
   }

   /** True if something was hit. */
   public boolean down(int lane, double now) {
      this.step(now);
      State s = this.first(lane);
      if (s == null || s.head != null) {
         return false;
      }

      double off = now - s.note.at();
      if (off < -this.window(4)) {
         return false;
      }

      Mark m = this.judge(off, 1.0);
      s.head = m;
      this.mark(m, now, off);
      if (m == Mark.MISS && s.note.hold()) {
         s.tail = Mark.MISS;
         s.dropped = true;
         this.mark(Mark.MISS, now, off);
      }

      return m != Mark.MISS;
   }

   public void up(int lane, double now) {
      this.step(now);
      State s = this.first(lane);
      if (s != null && s.held()) {
         double off = now - s.note.end();
         s.tail = this.judge(off, SOFT);
         if (s.tail != Mark.MISS && this.mods.has(Mod.NO_RELEASE)) {
            s.tail = Mark.PERFECT;
            off = 0.0;
         }

         s.dropped = s.tail == Mark.MISS;
         this.mark(s.tail, now, off);
      }
   }

   /** When the next thing happens to a note without a key. */
   private double due(State s) {
      Chart.Note n = s.note;
      if (s.head == null) {
         return this.watch ? n.at() : n.at() + this.window(3);
      }

      // Held on for too long: it still counts a little.
      return this.watch || this.mods.has(Mod.NO_RELEASE) ? n.end() : n.end() + this.window(3) * SOFT;
   }

   /**
    * What was let pass by is missed. One after the other as it happened, whatever its lane: the score must not depend
    * on how often this is asked.
    */
   public void step(double now) {
      while (!this.failed) {
         State s = null;
         double first = Double.POSITIVE_INFINITY;
         for (int lane = 0; lane < this.next.length; lane++) {
            State o = this.first(lane);
            double due = o == null ? Double.POSITIVE_INFINITY : this.due(o);
            if (due < first) {
               s = o;
               first = due;
            }
         }

         if (s == null || first > now) {
            return;
         }

         boolean good = this.watch || s.head != null && this.mods.has(Mod.NO_RELEASE);
         if (s.head == null) {
            s.head = good ? Mark.PERFECT : Mark.MISS;
            this.mark(s.head, good ? first : now, 0.0);
            if (!good && s.note.hold()) {
               s.tail = Mark.MISS;
               s.dropped = true;
               this.mark(Mark.MISS, now, 0.0);
            }
         } else {
            s.tail = good ? Mark.PERFECT : Mark.OK;
            this.mark(s.tail, good ? first : now, 0.0);
         }
      }
   }

   public boolean over() {
      return !this.shown && (this.failed || this.seen >= this.judged);
   }

   /** 0 to 1, of what came so far. */
   public double exact() {
      return this.shown ? this.shownExact : this.seen == 0 ? 1.0 : this.worth / (this.seen * 100.0);
   }

   /** Up to a million, times what the mods make it worth. */
   public int score() {
      return this.shown ? this.shownScore : this.judged == 0 ? 0 : (int)Math.round((EXACT * this.worth / (this.judged * 100.0) + (1.0E6 - EXACT) * this.row / this.rowMost) * this.times);
   }

   /** On average, less than 0: too early. */
   public double off() {
      return this.offs == 0 ? 0.0 : this.offSum / this.offs;
   }

   public String grade() {
      return this.failed ? "F" : grade(this.exact());
   }

   public static String grade(double exact) {
      return exact >= 0.98 ? "S" : exact >= 0.93 ? "A" : exact >= 0.86 ? "B" : exact >= 0.75 ? "C" : "D";
   }
}
