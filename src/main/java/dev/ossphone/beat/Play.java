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

   public Play(Chart chart, boolean watch) {
      this.chart = chart;
      this.watch = watch;
      this.next = new int[chart.lanes];
      double od = chart.strict;
      this.windows = new double[]{22.0, 64.0 - 3.0 * od, 97.0 - 3.0 * od, 127.0 - 3.0 * od, 158.0 - 3.0 * od};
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

   private Mark judge(double off, double soft) {
      double d = Math.abs(off) / soft;
      for (int i = 0; i < 4; i++) {
         if (d <= this.windows[i]) {
            return Mark.values()[i];
         }
      }

      return Mark.MISS;
   }

   private void mark(Mark m, double now, double off) {
      this.marks[m.ordinal()]++;
      this.seen++;
      this.worth += WORTH[m.ordinal()];
      this.combo = m == Mark.MISS ? 0 : this.combo + 1;
      this.longest = Math.max(this.longest, this.combo);
      this.row += Math.min(this.combo, 400);
      this.last = m;
      this.lastAt = now;
      this.lastOff = off;
      if (m != Mark.MISS) {
         this.offSum += off;
         this.offs++;
      }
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
      if (off < -this.windows[4]) {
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
         s.dropped = s.tail == Mark.MISS;
         this.mark(s.tail, now, off);
      }
   }

   /** What was let pass by is missed. */
   public void step(double now) {
      for (int lane = 0; lane < this.next.length; lane++) {
         for (State s = this.first(lane); s != null; s = this.first(lane)) {
            Chart.Note n = s.note;
            if (s.head == null) {
               if (this.watch && now >= n.at()) {
                  s.head = Mark.PERFECT;
                  this.mark(Mark.PERFECT, n.at(), 0.0);
               } else if (now > n.at() + this.windows[3]) {
                  s.head = Mark.MISS;
                  this.mark(Mark.MISS, now, 0.0);
                  if (n.hold()) {
                     s.tail = Mark.MISS;
                     s.dropped = true;
                     this.mark(Mark.MISS, now, 0.0);
                  }
               } else {
                  break;
               }
            } else if (this.watch && now >= n.end()) {
               s.tail = Mark.PERFECT;
               this.mark(Mark.PERFECT, n.end(), 0.0);
            } else if (now > n.end() + this.windows[3] * SOFT) {
               // Held on for too long: it still counts a little.
               s.tail = Mark.OK;
               this.mark(Mark.OK, now, 0.0);
            } else {
               break;
            }
         }
      }
   }

   public boolean over() {
      return this.seen >= this.judged;
   }

   /** 0 to 1, of what came so far. */
   public double exact() {
      return this.seen == 0 ? 1.0 : this.worth / (this.seen * 100.0);
   }

   /** Up to a million. */
   public int score() {
      return this.judged == 0 ? 0 : (int)Math.round(EXACT * this.worth / (this.judged * 100.0) + (1.0E6 - EXACT) * this.row / this.rowMost);
   }

   /** On average, less than 0: too early. */
   public double off() {
      return this.offs == 0 ? 0.0 : this.offSum / this.offs;
   }

   public String grade() {
      return grade(this.exact());
   }

   public static String grade(double exact) {
      return exact >= 0.98 ? "S" : exact >= 0.93 ? "A" : exact >= 0.86 ? "B" : exact >= 0.75 ? "C" : "D";
   }
}
