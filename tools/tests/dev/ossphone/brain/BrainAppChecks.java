package dev.ossphone.brain;

import dev.ossphone.Offline;
import dev.ossphone.OssConfig;
import dev.ossphone.os.Keys;
import dev.ossphone.os.PhoneApp;
import dev.ossphone.os.PhoneOS;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Random;

/** Brain Box with fingers: each game is opened, played, left and ended; with a folder it also draws pictures to look at. */
public final class BrainAppChecks {
   private static int bad;
   private static File out;
   private static PhoneOS os;
   private static PhoneApp app;

   private static void check(String what, boolean ok) {
      System.out.println((ok ? "PASS " : "FAIL ") + what);
      bad += ok ? 0 : 1;
   }

   private static void shot(String name) throws Exception {
      if (out != null) {
         Offline.save(Offline.draw(os, -1000.0F, -1000.0F), out, name);
      }
   }

   private static void film(String name, int n, double every) throws Exception {
      if (out != null) {
         Offline.save(Offline.film(os, n, every), out, name);
      } else {
         Offline.run(os, n * every);
      }
   }

   private static void tap(float x, float y) throws Exception {
      app.press(x, y, os);
      Offline.draw(os, -1000.0F, -1000.0F);
      app.release(x, y, os);
   }

   private static void swipe(float x, float y, float x2, float y2) throws Exception {
      app.press(x, y, os);
      for (int i = 1; i <= 6; i++) {
         app.drag(x + (x2 - x) * i / 6.0F, y + (y2 - y) * i / 6.0F, os);
      }

      app.release(x2, y2, os);
      Offline.draw(os, -1000.0F, -1000.0F);
   }

   private static Table table() throws Exception {
      return (Table)Offline.get(app, "table");
   }

   private static <T> T rules() throws Exception {
      @SuppressWarnings("unchecked")
      T t = (T)Offline.get(table(), "game");
      return t;
   }

   private static void open(int card) throws Exception {
      tap(Table.LEFT + card % 2 * 242.0F + 60.0F, 306.0F + card / 2 * 186.0F + 120.0F);
      Offline.run(os, 1.3);
   }

   private static void back() throws Exception {
      app.back(os);
      Offline.run(os, 0.6);
   }

   private static boolean ended() throws Exception {
      return (boolean)Offline.get(app, "ended");
   }

   public static void main(String[] args) throws Exception {
      Path home = Offline.home();
      OssConfig.get().setLanguage(args.length > 1 ? args[1] : "en");
      dev.ossphone.os.Lang.use(args.length > 1 ? args[1] : "en");
      out = args.length > 0 ? new File(args[0]) : null;
      book(home);
      Path file = dev.ossphone.os.Device.get().dataDir().resolve("brain.json");
      Files.createDirectories(file.getParent());
      long today = LocalDate.now().toEpochDay();
      Files.writeString(file, "{\"best\":{\"merge\":5120,\"pairs1\":17,\"bad\":null},\"kept\":{\"merge\":\"rubbish\"},\"row\":3,\"longest\":8,\"week\":7,\"lastDay\":" + (today - 1) + "}");
      os = Offline.phone();
      os.openApp("brain");
      app = Offline.app(os);
      film("home-film", 8, 0.12);
      Offline.run(os, 0.6);
      shot("home");
      check("no keys taken on the shelf", !app.wantsKeys() && !app.wantsText());

      // 2048: what was kept is rubbish, so it begins anew.
      tap(Table.LEFT + 242.0F + 60.0F, 306.0F + 120.0F);
      film("open-film", 7, 0.07);
      Offline.run(os, 0.8);
      check("a broken kept game begins anew", table() instanceof MergeTable && app.wantsKeys());
      for (int i = 0; i < 60; i++) {
         app.held(new int[]{Keys.LEFT, Keys.DOWN, Keys.RIGHT, Keys.DOWN}[i % 4], true, os);
         Offline.run(os, 0.02);
      }

      swipe(250, 600, 100, 600);
      film("merge-film", 7, 0.05);
      shot("merge");
      long score = table().score();
      check("2048 is played with keys and fingers", score > 0L);
      back();
      check("back is the shelf", Offline.get(app, "table") == null);
      shot("home-kept");
      open(1);
      check("it goes on where it was", table().score() == score);
      back();

      // Sudoku.
      open(0);
      Sudoku s = rules();
      int[] done = solve(s);
      int free = first(s);
      cell(free);
      check("text goes to Sudoku", app.wantsText());
      app.typed(Integer.toString(done[free] % 9 + 1), os);
      Offline.run(os, 0.1);
      check("a wrong one counts", s.mistakes == 1 && s.wrong(free));
      shot("sudoku-wrong");
      app.typed(Integer.toString(done[free]), os);
      for (int i = 0; i < 81; i++) {
         if (!s.right(i) && left(s) > 1) {
            cell(i);
            app.typed(Integer.toString(done[i]), os);
         }
      }

      cell(first(s));
      Offline.run(os, 0.5);
      shot("sudoku");
      app.hidden();
      Offline.run(os, 0.4);
      check("kept when the phone is put away", Files.readString(file).contains("\"sudoku\":"));
      app.typed(Integer.toString(done[first(s)]), os);
      film("sudoku-end", 8, 0.3);
      Offline.run(os, 1.0);
      check("Sudoku solved ends, with a best time", ended() && (boolean)Offline.get(app, "best"));
      shot("sudoku-sheet");
      tap(250, 1092 - 430 + 244 + 30);
      Offline.run(os, 0.8);
      check("play again", !ended() && ((Sudoku)rules()).left(1) >= 0 && rules() != s);
      back();

      // Blocks.
      open(2);
      Blocks b = rules();
      for (int i = 0; i < 9; i++) {
         for (int k = 0; k < i % 5; k++) {
            app.held(i % 2 == 0 ? Keys.LEFT : Keys.RIGHT, true, os);
            app.held(i % 2 == 0 ? Keys.LEFT : Keys.RIGHT, false, os);
         }

         app.held(Keys.UP, true, os);
         app.held(Keys.SPACE, true, os);
         Offline.run(os, 0.35);
      }

      shot("blocks");
      // All but one column of four rows, and a long one.
      for (int r = Blocks.H - 4; r < Blocks.H; r++) {
         for (int c = 0; c < Blocks.W; c++) {
            b.field[r * Blocks.W + c] = 1 + (r + c) % 7;
         }
      }

      for (int i = 0; i < 8; i += 2) {
         int c = b.cells(0)[i];
         for (int r = 0; r < Blocks.H; r++) {
            b.field[r * Blocks.W + c] = 0;
         }
      }

      app.held(Keys.SPACE, true, os);
      film("blocks-clear", 8, 0.07);
      app.hidden();
      Offline.run(os, 0.3);
      int y = b.y;
      check("away with the phone, it pauses", (boolean)Offline.get(table(), "paused"));
      shot("blocks-paused");
      Offline.run(os, 1.5);
      check("and stays so", b.y == y);
      tap(150, 500);
      for (int i = 0; i < 60 && !b.over; i++) {
         app.held(Keys.SPACE, true, os);
         Offline.run(os, 0.03);
      }

      film("blocks-end", 7, 0.4);
      check("blocks end at the top", ended());
      shot("blocks-sheet");
      back();

      // Mines.
      open(3);
      Mines m = rules();
      MinesTable mt = (MinesTable)table();
      tap(256, 560);
      film("mines-open", 7, 0.06);
      check("the first tap opens a field", m.laid && !m.lost);
      int mine = 0;
      while (!m.mine[mine]) {
         mine++;
      }

      float cw = (float)Offline.get(mt, "cell");
      float mxx = (float)Offline.get(mt, "x") + (mine % m.w + 0.5F) * cw;
      float myy = (float)Offline.get(mt, "y") + (mine / m.w + 0.5F) * cw;
      app.menu(mxx, myy, os);
      check("the right button marks", app.secondaryClick(os) && m.flag[mine]);
      Offline.run(os, 0.5);
      shot("mines");
      tap(mxx, myy);
      check("a marked one is safe", !m.lost);
      app.secondaryClick(os);
      tap(mxx, myy);
      film("mines-lost", 8, 0.1);
      Offline.run(os, 2.0);
      check("a mine ends it, and is no best", m.lost && ended() && !(boolean)Offline.get(app, "best"));
      back();
      open(3);
      m = rules();
      tap(256, 560);
      for (int i = 0; i < m.mine.length; i++) {
         if (!m.mine[i]) {
            m.open[i] = true;
         }
      }

      int last = -1;
      for (int i = 0; i < m.mine.length; i++) {
         last = !m.mine[i] ? i : last;
      }

      m.open[last] = false;
      mt = (MinesTable)table();
      tap((float)Offline.get(mt, "x") + (last % m.w + 0.5F) * cw, (float)Offline.get(mt, "y") + (last / m.w + 0.5F) * cw);
      Offline.run(os, 2.2);
      check("all others open is won", m.won() && ended() && (boolean)Offline.get(app, "best"));
      back();

      // Pairs.
      open(4);
      Pairs p = rules();
      shot("pairs-down");
      int wrong = 1;
      while (p.face[wrong] == p.face[0]) {
         wrong++;
      }

      pair(0);
      pair(wrong);
      film("pairs-wrong", 7, 0.1);
      Offline.run(os, 0.8);
      check("a wrong pair is covered again", !p.up[0] && !p.up[wrong] && p.tries == 1);
      for (int i = 0; i < p.face.length; i++) {
         for (int k = i + 1; k < p.face.length; k++) {
            if (p.face[i] == p.face[k]) {
               pair(i);
               pair(k);
               if (i == 1) {
                  film("pairs-right", 8, 0.1);
                  shot("pairs");
               }
            }
         }
      }

      Offline.run(os, 2.3);
      check("all pairs end it", p.done() && ended());
      back();

      // Make ten.
      open(5);
      Tens ten = rules();
      int[] h = ten.hint();
      app.press(23 + h[0] * 52 + 20, 290 + h[1] * 52 + 20, os);
      app.drag(23 + h[2] * 52 + 20, 290 + h[3] * 52 + 20, os);
      Offline.run(os, 0.4);
      shot("tens");
      app.release(23 + h[2] * 52 + 20, 290 + h[3] * 52 + 20, os);
      film("tens-film", 7, 0.06);
      check("a ten goes", ten.score >= 2);
      Offline.set(table(), "left", 0.2);
      Offline.run(os, 1.6);
      check("the time ends it", ended());
      back();

      // Maze.
      open(6);
      Maze z = rules();
      check("the first maze first", z.number == 1);
      shot("maze");
      for (int i = 0; i < 200 && !z.done(); i++) {
         int to = z.lead(1).getFirst();
         int way = to == z.at - 1 ? Keys.LEFT : to == z.at + 1 ? Keys.RIGHT : to < z.at ? Keys.UP : Keys.DOWN;
         app.held(way, true, os);
         Offline.run(os, 0.08);
         if (i == 5) {
            shot("maze-way");
         }
      }

      Offline.run(os, 2.5);
      check("out of the maze", ended());
      tap(250, 1092 - 430 + 244 + 30);
      Offline.run(os, 1.0);
      check("the next is larger", ((Maze)rules()).number == 2);
      back();

      // Echo.
      open(7);
      Echo e = rules();
      for (int round = 0; round < 3; round++) {
         play();
         for (int pad : List.copyOf(e.order)) {
            echo(pad);
            Offline.run(os, 0.06);
         }

         if (round == 1) {
            shot("echo");
         }
      }

      check("three remembered", e.best == 3);
      for (int i = 0; i < 2; i++) {
         play();
         echo((e.order.getFirst() + 1) % 4);
         film("echo-wrong" + i, 6, 0.15);
      }

      Offline.run(os, 1.8);
      check("two mistakes end it", ended() && e.lives == 0);
      app.back(os);
      Offline.run(os, 1.2);
      shot("home-after");
      Thread.sleep(300L);
      Book again = new Book(file);
      check("all bests are in the file", again.best("echo") == 3 && again.best("maze") == 1 && again.best("sudoku0") >= 0 && again.best("mines0") >= 0 && again.best("merge") == 5120 && again.row(today) == 4 && again.on(today, 0));
      System.out.println(bad == 0 ? "ALL PASS" : bad + " FAILED");
      System.exit(bad == 0 ? 0 : 1);
   }

   private static void book(Path home) throws Exception {
      Path f = home.resolve("book.json");
      Book b = new Book(f);
      check("less is better where it is", b.offer("a", 50, true) && !b.offer("a", 60, true) && b.offer("a", 40, true) && b.best("a") == 40);
      check("more is better else, and nothing is no best", !b.offer("b", 0, false) && b.offer("b", 5, false) && !b.offer("b", 5, false) && b.offer("b", 9, false));
      b.played(100);
      b.played(100);
      b.played(101);
      check("days in a row", b.row(101) == 2 && b.row(102) == 2 && b.row(103) == 0 && b.on(101, 0) && b.on(101, 1) && !b.on(101, 2) && b.on(103, 2));
      b.played(99);
      check("a clock set back takes nothing away", b.row(99) == 2);
      b.played(110);
      check("after a gap it begins again", b.row(110) == 1 && b.longest() == 2);
      for (int i = 0; i < 50; i++) {
         b.offer("c", i + 1, false);
         b.save();
      }

      b.write();
      Thread.sleep(200L);
      check("the last state is what is written", new Book(f).best("c") == 50);
      Files.writeString(f, "{\"best\":5}");
      check("a broken book is an empty one", new Book(f).best("c") == -1);
   }

   private static void play() throws Exception {
      for (int i = 0; i < 400 && !Offline.get(table(), "turn").toString().equals("PLAY"); i++) {
         Offline.run(os, 0.02);
      }
   }

   private static void echo(int pad) throws Exception {
      java.lang.reflect.Method m = EchoTable.class.getDeclaredMethod("place", int.class);
      m.setAccessible(true);
      float[] p = (float[])m.invoke(table(), pad);
      tap(p[0] + p[2] * 0.5F, p[1] + p[3] * 0.5F);
   }

   private static void pair(int i) throws Exception {
      java.lang.reflect.Method x = PairsTable.class.getDeclaredMethod("cx", int.class);
      java.lang.reflect.Method y = PairsTable.class.getDeclaredMethod("cy", int.class);
      x.setAccessible(true);
      y.setAccessible(true);
      tap((float)x.invoke(table(), i), (float)y.invoke(table(), i));
   }

   private static void cell(int i) throws Exception {
      tap(22 + (i % 9 + 0.5F) * 52, 220 + (i / 9 + 0.5F) * 52);
   }

   private static int first(Sudoku s) {
      for (int i = 0; i < 81; i++) {
         if (!s.right(i)) {
            return i;
         }
      }

      return -1;
   }

   private static int left(Sudoku s) {
      int n = 0;
      for (int i = 0; i < 81; i++) {
         n += s.right(i) ? 0 : 1;
      }

      return n;
   }

   private static int[] solve(Sudoku s) throws Exception {
      return (int[])Offline.get(s, "answer");
   }
}
