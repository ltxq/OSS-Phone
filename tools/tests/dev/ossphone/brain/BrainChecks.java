package dev.ossphone.brain;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/** The rules of the brain games. */
public final class BrainChecks {
   private static int bad;

   private static void check(String what, boolean ok) {
      System.out.println((ok ? "PASS " : "FAIL ") + what);
      bad += ok ? 0 : 1;
   }

   private static int given(Sudoku s) {
      int n = 0;
      for (boolean b : s.given) {
         n += b ? 1 : 0;
      }

      return n;
   }

   private static void sudoku() {
      long slowest = 0L;
      boolean one = true;
      boolean sound = true;
      int[] most = new int[3];
      for (int i = 0; i < 60; i++) {
         long t = System.nanoTime();
         Sudoku s = Sudoku.make(i % 3, new Random(i));
         slowest = Math.max(slowest, System.nanoTime() - t);
         one &= Sudoku.answers(s.value, 3) == 1;
         sound &= Sudoku.sound(s.answer);
         most[i % 3] = Math.max(most[i % 3], given(s));
      }

      check("sudoku: each has one answer, and a right one", one && sound);
      check("sudoku: harder ones show less " + Arrays.toString(most), most[0] <= 44 && most[1] <= 38 && most[2] <= 33 && most[2] < most[0]);
      check("sudoku: made quickly, at worst " + slowest / 1_000_000L + " ms", slowest < 1_500_000_000L);
      Sudoku s = Sudoku.make(1, new Random(5));
      int cell = 0;
      while (s.given[cell]) {
         cell++;
      }

      int right = s.answer[cell];
      int wrong = right % 9 + 1;
      int givenCell = 0;
      while (!s.given[givenCell]) {
         givenCell++;
      }

      check("sudoku: what is given stays", !s.put(givenCell, wrong, false) && !s.erase(givenCell));
      s.put(cell, wrong, false);
      check("sudoku: a mistake counts", s.wrong(cell) && s.mistakes == 1);
      s.undo();
      check("sudoku: taken back", s.value[cell] == 0);
      int other = -1;
      for (int i = 0; i < 81; i++) {
         if (i != cell && !s.given[i] && Sudoku.sees(cell, i)) {
            other = i;
         }
      }

      s.put(other, right, true);
      s.put(other, right % 9 + 1, true);
      s.put(cell, right, false);
      check("sudoku: a right number crosses out its notes", s.notes[other] == 1 << right % 9);
      check("sudoku: and can't be lost", !s.erase(cell) && !s.put(cell, wrong, false));
      Sudoku back = Sudoku.read(s.write());
      check("sudoku: kept and read", back != null && Arrays.equals(back.value, s.value) && Arrays.equals(back.notes, s.notes) && Arrays.equals(back.given, s.given) && back.mistakes == 1);
      check("sudoku: nonsense is none", Sudoku.read("") == null && Sudoku.read("1;2;3") == null && Sudoku.read(s.write().replace("1;1;0", "9;1;0")) == null);
      Random r = new Random(1);
      while (!s.done()) {
         if (s.hint(-1, r) < 0) {
            break;
         }
      }

      check("sudoku: hints lead to the end", s.done() && s.hint(3, r) == -1 && s.left(4) == 0);
   }

   private static Merge board(int... v) {
      StringBuilder s = new StringBuilder("0;0");
      for (int i : v) {
         s.append(';').append(i);
      }

      return Merge.read(s.toString(), new Random(1));
   }

   private static int[] values(Merge m) {
      return Arrays.stream(m.cells).mapToInt(t -> t == null ? 0 : t.value).toArray();
   }

   private static void merge() {
      Merge m = board(2, 2, 2, 2, 4, 0, 4, 8, 2, 0, 0, 0, 0, 0, 0, 0);
      List<Merge.Went> went = m.slide(0);
      check("2048: pairs join once, from the side they go to", Arrays.equals(values(m), new int[]{4, 4, 0, 0, 8, 8, 0, 0, 2, 0, 0, 0, 0, 0, 0, 0}) && m.score == 16);
      check("2048: says where each went", went.size() == 8 && went.stream().filter(Merge.Went::gone).count() == 3);
      m.undo();
      check("2048: one back", Arrays.equals(values(m), new int[]{2, 2, 2, 2, 4, 0, 4, 8, 2, 0, 0, 0, 0, 0, 0, 0}) && m.score == 0 && !m.undo());
      m.slide(1);
      check("2048: to the right", Arrays.equals(Arrays.copyOf(values(m), 8), new int[]{0, 0, 4, 4, 0, 0, 8, 8}));
      check("2048: nothing moves: no move", board(2, 0, 0, 0, 4, 0, 0, 0, 2, 0, 0, 0, 4, 0, 0, 0).slide(0).isEmpty());
      check("2048: stuck", board(2, 4, 2, 4, 4, 2, 4, 2, 2, 4, 2, 4, 4, 2, 4, 2).stuck() && !board(2, 4, 2, 4, 4, 2, 4, 2, 2, 4, 2, 4, 4, 2, 4, 4).stuck());
      check("2048: nonsense is none", Merge.read("0;0;3", new Random()) == null && board(3, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0) == null);
      boolean sound = true;
      for (int seed = 0; seed < 50; seed++) {
         Random r = new Random(seed);
         Merge g = new Merge(r);
         for (int i = 0; i < 3000 && !g.stuck(); i++) {
            int before = Arrays.stream(values(g)).sum();
            if (!g.slide(r.nextInt(4)).isEmpty()) {
               sound &= Arrays.stream(values(g)).sum() == before;
               sound &= g.add() >= 0;
            }
         }

         Set<Integer> ids = new HashSet<>();
         sound &= Arrays.stream(g.cells).filter(t -> t != null).allMatch(t -> ids.add(t.id)) && g.stuck();
      }

      check("2048: fifty games to the end, nothing lost or doubled", sound);
   }

   private static void blocks() {
      boolean sound = true;
      int cleared = 0;
      for (int seed = 0; seed < 40; seed++) {
         Random r = new Random(seed);
         Blocks b = new Blocks(r);
         for (int i = 0; i < 4000 && !b.over; i++) {
            int before = filled(b);
            Blocks.Landed l = null;
            switch (r.nextInt(7)) {
               case 0 -> b.move(-1);
               case 1 -> b.move(1);
               case 2 -> b.turn(r.nextBoolean());
               case 3 -> b.hold();
               case 4 -> l = b.drop();
               default -> l = b.tick(r.nextDouble() * 0.4, r.nextBoolean());
            }

            if (l != null && !b.over) {
               sound &= filled(b) == before + 4 - l.rows().size() * Blocks.W;
               cleared += l.rows().size();
            }

            int[] c = b.cells(b.room());
            for (int k = 0; k < 8 && !b.over; k += 2) {
               sound &= c[k] >= 0 && c[k] < Blocks.W && c[k + 1] < Blocks.H && (c[k + 1] < 0 || b.field[c[k + 1] * Blocks.W + c[k]] == 0);
            }
         }

         sound &= b.over;
      }

      check("blocks: forty wild games, no piece in another, " + cleared + " rows", sound);
      Blocks b = new Blocks(new Random(3));
      for (int c = 0; c < Blocks.W; c++) {
         for (int r = Blocks.H - 4; r < Blocks.H; r++) {
            b.field[r * Blocks.W + c] = c == Blocks.W - 1 ? 0 : 1;
         }
      }

      while (b.kind != 0) {
         b.hold();
         if (b.kind != 0) {
            b = with(b);
         }
      }

      b.turn(false);
      while (b.move(1)) {
      }

      Blocks.Landed l = b.drop();
      check("blocks: four rows at once", l != null && l.rows().size() == 4 && filled(b) == 0 && b.rows == 4 && b.score >= 800);
      Set<Integer> bag = new HashSet<>();
      Blocks n = new Blocks(new Random(9));
      bag.add(n.kind);
      for (int i = 0; i < 6; i++) {
         n.drop();
         bag.add(n.kind);
      }

      check("blocks: all seven before one comes again", bag.size() == 7);
      check("blocks: quicker from level to level", pace(0) > pace(8) && pace(8) > pace(80) && pace(800) >= 0.05);
   }

   private static double pace(int rows) {
      Blocks b = new Blocks(new Random(1));
      b.rows = rows;
      return b.pace();
   }

   /** Another with the same field, whose first piece differs. */
   private static Blocks with(Blocks b) {
      for (int seed = 0; ; seed++) {
         Blocks o = new Blocks(new Random(seed));
         if (o.kind == 0) {
            System.arraycopy(b.field, 0, o.field, 0, b.field.length);
            return o;
         }
      }
   }

   private static int filled(Blocks b) {
      return (int)Arrays.stream(b.field).filter(v -> v != 0).count();
   }

   private static void mines() {
      boolean first = true;
      boolean all = true;
      for (int i = 0; i < 300; i++) {
         Random r = new Random(i);
         Mines m = new Mines(i % 3, r);
         List<Integer> open = m.tap(r.nextInt(m.w * m.h));
         first &= !m.lost && open.size() > 1 && new HashSet<>(open).size() == open.size();
         // The rest by somebody who knows.
         for (int c = 0; c < m.mine.length; c++) {
            if (!m.mine[c]) {
               m.tap(c);
            }
         }

         all &= m.won() && !m.lost;
      }

      check("mines: the first tap opens a field", first);
      check("mines: won when all others are open", all);
      Mines m = new Mines(0, new Random(4));
      m.tap(0);
      int mine = 0;
      while (!m.mine[mine]) {
         mine++;
      }

      m.mark(mine);
      check("mines: a marked one is safe", m.tap(mine).isEmpty() && !m.lost && m.flags() == 1);
      Mines back = Mines.read(m.write(), new Random());
      check("mines: kept and read", back != null && Arrays.equals(back.mine, m.mine) && Arrays.equals(back.open, m.open) && Arrays.equals(back.flag, m.flag));
      check("mines: nonsense is none", Mines.read("0;0;1;000", new Random()) == null && Mines.read("x", new Random()) == null && Mines.read("7;0;0;", new Random()) == null);
      m.mark(mine);
      m.tap(mine);
      check("mines: lost, and then nothing goes on", m.lost && m.tap(1).isEmpty() && !m.mark(1));
   }

   private static void others() {
      Pairs p = new Pairs(2, new Random(2));
      int[] count = new int[15];
      for (int f : p.face) {
         count[f]++;
      }

      check("pairs: two of each", Arrays.stream(count).allMatch(c -> c == 2));
      int same = 1;
      while (p.face[same] != p.face[0]) {
         same++;
      }

      int not = same == 1 ? 2 : 1;
      check("pairs: wrong ones turn back", p.turn(0) == Pairs.Turned.FIRST && p.turn(0) == Pairs.Turned.NOTHING && p.turn(not) == Pairs.Turned.WRONG && p.turn(0) == Pairs.Turned.FIRST && !p.up[not]);
      check("pairs: right ones stay", p.turn(same) == Pairs.Turned.PAIR && p.found[0] && p.turn(0) == Pairs.Turned.NOTHING && p.tries == 2 && !p.done());

      boolean tens = true;
      for (int i = 0; i < 30; i++) {
         Tens t = new Tens(new Random(i));
         int went = 0;
         for (int[] h = t.hint(); h != null; h = t.hint()) {
            int n = t.take(h[2], h[3], h[0], h[1]);
            went += n;
            tens &= n >= 2;
         }

         tens &= went == t.score && Arrays.stream(t.cells).filter(c -> c == 0).count() == went;
         t.again();
         tens &= t.hint() != null && t.score == went;
      }

      check("tens: only tens go, and there always is one", tens && new Tens(new Random(1)).take(0, 0, 8, 12) == 0);

      boolean maze = true;
      for (int i = 0; i < 40; i++) {
         Maze m = new Maze(1 + i % 20, new Random(i));
         maze &= Arrays.stream(m.far(0)).allMatch(f -> f >= 0) && Arrays.stream(m.ways).map(Integer::bitCount).sum() == 2 * (m.w * m.h - 1);
         int n = m.shortest();
         for (int c : m.lead(10_000)) {
            for (int d = 0; d < 4; d++) {
               if (m.open(m.at, d) && m.to(m.at, d) == c) {
                  maze &= m.step(d);
                  break;
               }
            }
         }

         maze &= m.done() && m.steps == n && !m.step(0) && m.run(1).isEmpty();
      }

      check("maze: one way between any two places, and the hint knows it", maze);
      Maze m = new Maze(3, new Random(8));
      Random r = new Random(8);
      for (int i = 0; i < 20_000 && !m.done(); i++) {
         m.run(r.nextInt(4));
      }

      check("maze: even at random one gets out", m.done() && m.stars <= 3);

      boolean echo = true;
      Echo e = new Echo(new Random(3));
      for (int round = 1; round <= 30; round++) {
         for (int i = 0; i < round; i++) {
            echo &= e.tap(e.order.get(i)) == (i == round - 1 ? Echo.Heard.ROUND : Echo.Heard.RIGHT);
         }

         echo &= e.best == round && e.order.stream().allMatch(k -> k < e.pads());
         e.more();
      }

      check("echo: one more each time", echo && e.pace() >= 0.24);
      check("echo: a mistake costs a life and begins anew", e.tap((e.order.getFirst() + 1) % 9) == Echo.Heard.WRONG && e.lives == 1 && e.at == 0);
   }

   public static void main(String[] args) {
      sudoku();
      merge();
      blocks();
      mines();
      others();
      System.out.println(bad == 0 ? "ALL PASS" : bad + " FAILED");
      System.exit(bad == 0 ? 0 : 1);
   }
}
