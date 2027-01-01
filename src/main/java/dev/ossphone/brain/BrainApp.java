package dev.ossphone.brain;

import dev.ossphone.os.Device;
import dev.ossphone.os.Fx;
import dev.ossphone.os.Hits;
import dev.ossphone.os.Icons;
import dev.ossphone.os.Keys;
import dev.ossphone.os.Lang;
import dev.ossphone.os.Menu;
import dev.ossphone.os.Motion;
import dev.ossphone.os.PhoneApp;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Spring;
import dev.ossphone.os.Ui;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;
import java.time.LocalDate;
import java.util.List;
import java.util.function.Supplier;

/**
 * Brain Box: eight games for the head in one app. Here are the shelf with the games, the top of a game, its end, and what
 * is remembered ({@link Book}); each game itself is a {@link Table} over rules that know nothing of the screen.
 */
public final class BrainApp implements PhoneApp {
   private static final List<String> THREE = List.of("Easy", "Medium", "Hard");
   private static final float GRID = 306.0F;
   private static final float GAP = 14.0F;
   private static final float CARD_W = (PhoneOS.W - Table.LEFT * 2.0F - GAP) * 0.5F;
   private static final float CARD_H = 172.0F;
   private static final double SAVE_EACH = 15.0;
   /** After so many seconds without a finger the shelf is still. */
   private static final double IDLES = 48.0;
   private static final float SHEET = 430.0F;

   /** @param less the best is the lowest; then only a game that was won counts */
   private record Game(String id, String title, String about, int color, List<String> levels, boolean less, Supplier<Table> maker) {
   }

   private static final List<Game> GAMES = List.of(
      new Game("sudoku", "Sudoku", "Every digit once", 0x3E7BFA, THREE, true, SudokuTable::new),
      new Game("merge", "2048", "Two alike become one", 0xE8963A, List.of(), false, MergeTable::new),
      new Game("blocks", "Falling Blocks", "Fill whole rows", 0x8B5CF0, List.of(), false, BlocksTable::new),
      new Game("mines", "Minesweeper", "Don't dig there", 0x35A56B, THREE, true, MinesTable::new),
      new Game("pairs", "Pairs", "Which two match?", 0xE6548C, THREE, true, PairsTable::new),
      new Game("tens", "Make Ten", "100 seconds", 0x17A2B0, List.of(), false, TensTable::new),
      new Game("maze", "Maze", "Find the way out", 0x5867D8, List.of(), false, MazeTable::new),
      new Game("echo", "Echo", "Remember the order", 0xE55B52, List.of(), false, EchoTable::new));

   private final Hits hits = new Hits();
   private final Fx fx = new Fx();
   private Book book;
   private Game game;
   private Table table;
   /** The card that grows into its game, or shrinks back. */
   private int grown = -1;
   private boolean out;
   private long turnAt;
   private long cameAt = System.nanoTime();
   private int pressedCard = -1;
   private long pressedAt;
   private boolean ended;
   private boolean best;
   private long endAt;
   private final Spring sheet = new Spring(0.5F, 0.74F, 0.3F);
   private long last;
   private double unsaved;
   private boolean seen;

   private Book book() {
      if (this.book == null) {
         this.book = new Book(Device.get().dataDir().resolve("brain.json"));
      }

      return this.book;
   }

   private static long today() {
      return LocalDate.now().toEpochDay();
   }

   private String name(Game g, int level) {
      return g.levels.isEmpty() ? g.id : g.id + level;
   }

   // ------------------------------------------------------------ in and out

   private void play(int card) {
      this.game = GAMES.get(card);
      this.table = this.make();
      String kept = this.book().kept(this.game.id);
      boolean goes = false;
      if (kept != null) {
         try {
            goes = this.table.load(kept);
         } catch (RuntimeException e) {
            // What was kept is no good: a new one.
            this.table = this.make();
         }
      }

      if (!goes) {
         this.table.start(this.first());
      }

      this.ended = false;
      this.sheet.snap(0.0F);
      this.grown = card;
      this.out = false;
      this.turnAt = System.nanoTime();
      Table.sound("block.note_block.hat", 0.3, 1.5);
   }

   private Table make() {
      Table t = this.game.maker.get();
      t.hits = this.hits;
      t.accent = new Color(this.game.color);
      return t;
   }

   /** The level that a new game begins with: the chosen one, or how far one has come. */
   private int first() {
      return this.game.id.equals("maze") ? (int)Math.min(99L, Math.max(0L, this.book().best("maze")) + 1L) : this.book().level(this.game.id, Math.max(0, this.game.levels.size() - 1));
   }

   private void fresh(int level) {
      if (!this.game.levels.isEmpty()) {
         this.book().chose(this.game.id, level);
      }

      this.book().keep(this.game.id, null);
      this.table = this.make();
      this.table.start(level);
      this.ended = false;
      this.sheet.target = 0.0F;
      this.fx.clear();
      this.save();
      Table.sound("item.book.page_turn", 0.6, 1.1);
   }

   private void home() {
      if (this.table == null) {
         return;
      }

      this.keep();
      this.save();
      this.fx.clear();
      this.grown = GAMES.indexOf(this.game);
      this.table = null;
      this.ended = false;
      this.sheet.snap(0.0F);
      this.out = true;
      this.turnAt = System.nanoTime();
   }

   private void keep() {
      if (this.table != null) {
         this.book().keep(this.game.id, this.ended ? null : this.table.keep());
      }
   }

   private void save() {
      this.unsaved = 0.0;
      this.book().save();
   }

   private void end() {
      this.ended = true;
      this.endAt = System.nanoTime();
      this.book().keep(this.game.id, null);
      this.book().played(today());
      boolean counts = this.table.record() && (this.table.won() || !this.game.less);
      this.best = counts && this.book().offer(this.name(this.game, this.table.level()), this.table.score(), this.game.less);
      this.sheet.target = 1.0F;
      this.save();
      if (this.best || this.table.won()) {
         this.fx.paper(PhoneOS.W, PhoneOS.H);
         Table.sound("ui.toast.challenge_complete", 0.35, 1.2);
      } else {
         Table.sound("block.note_block.didgeridoo", 0.4, 1.0);
      }
   }

   // ------------------------------------------------------------ drawing

   private double turning() {
      return this.turnAt == 0L ? 1.0 : Math.min(1.0, Fx.since(this.turnAt) / (this.out ? 0.34 : Motion.COME));
   }

   @Override
   public void render(Graphics2D g, float mx, float my, PhoneOS os) {
      long now = System.nanoTime();
      double dt = this.last == 0L ? 0.0 : (now - this.last) / 1.0E9;
      this.last = now;
      this.seen = true;
      this.sheet.step((float)Math.min(0.05, dt));
      this.hits.clear();
      double t = this.turning();
      boolean turns = t < 1.0 && this.grown >= 0;
      if (this.table == null || turns) {
         this.shelf(g, os);
      }

      if (turns) {
         // Only one thing is to be touched at a time, and now none.
         this.hits.clear();
      }

      if (this.table != null || turns) {
         java.awt.Shape clip = g.getClip();
         Object[] still = null;
         if (turns) {
            float k = this.out ? 1.0F - Motion.ease(t) : Motion.ease(t);
            float[] c = this.card(this.grown);
            float x = c[0] * (1.0F - k);
            float y = c[1] * (1.0F - k);
            float w = CARD_W + (PhoneOS.W - CARD_W) * k;
            float h = CARD_H + (PhoneOS.H - CARD_H) * k;
            g.setColor(new Color(GAMES.get(this.grown).color));
            g.fill(Ui.round(x, y, w, h, 24.0F + 30.0F * k));
            g.clip(Ui.round(x, y, w, h, 24.0F + 30.0F * k));
            float clear = Math.max(0.0F, (k - 0.45F) / 0.55F);
            still = Motion.scale(g, x + w * 0.5F, y + h * 0.5F, 0.86F + 0.14F * k, 0.86F + 0.14F * k, clear);
         }

         g.setColor(Ui.GROUPED_BG);
         g.fillRect(-60, -60, (int)PhoneOS.W + 120, (int)PhoneOS.H + 120);
         if (this.table != null) {
            this.top(g, os);
            this.table.render(g, os, mx, my, dt);
         }

         if (still != null) {
            Motion.back(g, still);
            g.setClip(clip);
            this.hits.clear();
         }
      }

      if (this.table != null) {
         if (!this.ended && this.table.over()) {
            this.end();
         }

         if (this.sheet.x > 0.002F) {
            this.sheet(g, os);
         }

         this.unsaved += Math.min(1.0, dt);
         if (this.unsaved > SAVE_EACH && !this.ended) {
            this.keep();
            this.save();
         }
      }

      this.fx.draw(g, os.fonts.semibold(30.0F));
   }

   private float[] card(int i) {
      return new float[]{Table.LEFT + i % 2 * (CARD_W + GAP), GRID + i / 2 * (CARD_H + GAP)};
   }

   private void shelf(Graphics2D g, PhoneOS os) {
      double since = Fx.since(this.cameAt);
      float in = Motion.out(since / 0.45);
      g.setColor(Ui.GROUPED_BG);
      g.fillRect(0, 0, (int)PhoneOS.W, (int)PhoneOS.H);
      Ui.text(g, os.fonts.semibold(42.0F), Ui.LABEL, "Brain Box", Table.LEFT + 3.0F, 124.0F);
      this.days(g, os, since);
      Font title = os.fonts.semibold(22.0F);
      Font small = os.fonts.regular(15.5F);
      for (int i = 0; i < GAMES.size(); i++) {
         Game game = GAMES.get(i);
         double t = Motion.late(since, i, 0.05, 0.5);
         if (t <= 0.0) {
            continue;
         }

         float[] c = this.card(i);
         double down = this.pressedCard == i && this.pressedAt != 0L ? Fx.since(this.pressedAt) : 9.0;
         float press = down < 9.0 ? 1.0F - 0.05F * Motion.out(down / Motion.TAP) : 1.0F;
         Object[] still = Motion.scale(g, c[0] + CARD_W * 0.5F, c[1] + CARD_H * 0.5F, press, press, Motion.out(t * 1.6));
         g.translate(0.0, (1.0F - Motion.over(t)) * 70.0F);
         Color color = new Color(game.color);
         g.setPaint(new java.awt.GradientPaint(c[0], c[1], BlocksTable.mix(color, Color.WHITE, 0.16F), c[0], c[1] + CARD_H, BlocksTable.mix(color, Color.BLACK, 0.1F)));
         g.fill(Ui.round(c[0], c[1], CARD_W, CARD_H, 24.0F));
         java.awt.geom.AffineTransform at = g.getTransform();
         g.translate(c[0] + CARD_W - 88.0F, c[1] + 14.0F);
         Pictures.draw(g, os, game.id, this.idle(i, since));
         g.setTransform(at);
         Ui.text(g, Ui.smaller(g, title, Lang.t(game.title), CARD_W - 32.0F), Color.WHITE, game.title, c[0] + 16.0F, c[1] + CARD_H - 42.0F);
         String says = this.says(game);
         Ui.text(g, Ui.smaller(g, small, says, CARD_W - 32.0F), new Color(255, 255, 255, 215), says, c[0] + 16.0F, c[1] + CARD_H - 18.0F);
         Motion.back(g, still);
         int k = i;
         this.hits.add(c[0], c[1], CARD_W, CARD_H, () -> {
            this.pressedCard = k;
            this.pressedAt = System.nanoTime();
         });
      }
   }

   /** One picture after the other does its little thing; the rest hold still. -1: it rests. */
   private double idle(int i, double since) {
      double round = since - 1.2;
      int which = (int)Math.floor(round / 2.4);
      double t = (round - which * 2.4) / 1.3;
      // Left and right in turn, so that the eye does not run down a list.
      return round >= 0.0 && round < IDLES && t < 1.0 && which * 3 % GAMES.size() == i ? t : -1.0;
   }

   private boolean idles() {
      double round = Fx.since(this.cameAt) - 1.2;
      return round < 0.0 || round < IDLES && round % 2.4 < 1.35;
   }

   private String says(Game game) {
      if (this.book().kept(game.id) != null) {
         return Lang.t("Go on playing");
      }

      for (int level = Math.max(0, game.levels.size() - 1); level >= 0; level--) {
         long best = this.book().best(this.name(game, level));
         if (best >= 0L) {
            String shown = game.id.equals("sudoku") || game.id.equals("mines") ? Table.time(best) : Long.toString(best);
            return Lang.f("Best: {}", shown) + (game.levels.isEmpty() ? "" : " \u00b7 " + Lang.t(game.levels.get(level)));
         }
      }

      return Lang.t(game.about);
   }

   private void days(Graphics2D g, PhoneOS os, double since) {
      long today = today();
      int row = this.book().row(today);
      g.setColor(Ui.CARD);
      g.fill(Ui.round(Table.LEFT, 152.0F, PhoneOS.W - Table.LEFT * 2.0F, 132.0F, 24.0F));
      Ui.text(g, os.fonts.semibold(23.0F), Ui.LABEL, row == 0 ? Lang.t("Play one today") : row == 1 ? Lang.t("1 day in a row") : Lang.f("{} days in a row", row), Table.LEFT + 18.0F, 190.0F);
      if (this.book().longest() > 1) {
         Ui.right(g, os.fonts.regular(16.0F), Ui.SECONDARY, Lang.f("Longest: {}", this.book().longest()), PhoneOS.W - Table.LEFT - 18.0F, 189.0F);
      }

      Font f = os.fonts.regular(14.0F);
      LocalDate day = LocalDate.now();
      float gap = (PhoneOS.W - Table.LEFT * 2.0F - 36.0F) / 7.0F;
      for (int i = 0; i < 7; i++) {
         int back = 6 - i;
         float cx = Table.LEFT + 18.0F + (i + 0.5F) * gap;
         boolean on = this.book().on(today, back);
         float k = Motion.over(Motion.late(since - 0.15, i, 0.05, 0.4));
         g.setColor(on ? Ui.ORANGE : Ui.alpha(Ui.GRAY, 50));
         float r = 15.0F * k;
         g.fill(new Ellipse2D.Float(cx - r, 226.0F - r, r * 2.0F, r * 2.0F));
         if (on && k > 0.5F) {
            Icons.CHECK.draw(g, cx, 226.0F, 17.0F * k, Color.WHITE);
         } else if (back == 0) {
            g.setColor(Ui.ORANGE);
            g.setStroke(new java.awt.BasicStroke(2.5F));
            g.draw(new Ellipse2D.Float(cx - r, 226.0F - r, r * 2.0F, r * 2.0F));
         }

         Ui.center(g, f, back == 0 ? Ui.LABEL : Ui.SECONDARY, day.minusDays(back).getDayOfWeek().getDisplayName(java.time.format.TextStyle.SHORT, Lang.locale()), cx, 267.0F);
      }
   }

   private void top(Graphics2D g, PhoneOS os) {
      Ui.back(g, os, "Games", this.table.accent);
      Font f = os.fonts.semibold(22.0F);
      Ui.center(g, Ui.smaller(g, f, Lang.t(this.game.title), 210.0F), Ui.LABEL, this.game.title, PhoneOS.W * 0.5F, 102.0F);
      this.hits.add(0.0F, 62.0F, 150.0F, 60.0F, this::home);
      float right = PhoneOS.W - Table.LEFT;
      g.setColor(Ui.alpha(this.table.accent, 36));
      g.fill(Ui.round(right - 92.0F, 74.0F, 92.0F, 42.0F, 21.0F));
      Ui.center(g, Ui.smaller(g, os.fonts.semibold(18.0F), Lang.t("New"), 80.0F), this.table.accent, "New", right - 46.0F, 101.0F);
      this.hits.add(right - 92.0F, 66.0F, 92.0F, 56.0F, () -> this.choose(os));
      String[] also = this.table.also();
      int level = this.table.level();
      long best = this.book().best(this.name(this.game, level));
      int n = also == null ? 2 : 3;
      float w = (PhoneOS.W - Table.LEFT * 2.0F - 10.0F * (n - 1)) / n;
      box(g, os, 0, w, this.table.counts(), this.table.shown(this.table.score()), Ui.LABEL);
      if (also != null) {
         box(g, os, 1, w, also[0], also[1], Ui.LABEL);
      }

      box(g, os, n - 1, w, this.game.levels.isEmpty() ? Lang.t("Best") : Lang.t("Best") + " \u00b7 " + Lang.t(this.game.levels.get(level)), best < 0L ? "\u2013" : this.table.shown(best), this.table.accent);
   }

   private static void box(Graphics2D g, PhoneOS os, int i, float w, String title, String value, Color ink) {
      float x = Table.LEFT + i * (w + 10.0F);
      g.setColor(Ui.CARD);
      g.fill(Ui.round(x, 130.0F, w, 66.0F, 16.0F));
      String t = Lang.t(title);
      Ui.center(g, Ui.smaller(g, os.fonts.regular(14.0F), t, w - 12.0F), Ui.SECONDARY, t, x + w * 0.5F, 151.0F);
      Ui.center(g, Ui.smaller(g, os.fonts.semibold(26.0F), value, w - 12.0F), ink, value, x + w * 0.5F, 184.0F);
   }

   private void choose(PhoneOS os) {
      if (this.game.levels.isEmpty()) {
         this.fresh(this.game.id.equals("maze") ? this.table.level() : 0);
         return;
      }

      Menu m = new Menu();
      for (int i = 0; i < this.game.levels.size(); i++) {
         int level = i;
         m.add(this.game.levels.get(i), i == this.table.level() ? Icons.CHECK : Icons.PLUS, () -> this.fresh(level));
      }

      os.show(m, PhoneOS.W - 260.0F, 126.0F);
   }

   private void sheet(Graphics2D g, PhoneOS os) {
      float k = this.sheet.x;
      g.setColor(new Color(0, 0, 0, (int)(110 * Math.max(0.0F, Math.min(1.0F, k)))));
      g.fillRect(0, 0, (int)PhoneOS.W, (int)PhoneOS.H);
      this.hits.add(0.0F, 0.0F, PhoneOS.W, PhoneOS.H, () -> {
      });
      if (!this.ended) {
         return;
      }

      float y = PhoneOS.H - SHEET * k;
      g.setColor(Ui.CARD);
      g.fill(Ui.round(0.0F, y, PhoneOS.W, SHEET + 120.0F, 40.0F));
      double t = Fx.since(this.endAt);
      boolean won = this.table.won();
      float pop = Motion.over(Motion.late(t, 1, 0.22, 0.45));
      float cx = PhoneOS.W * 0.5F;
      if (pop > 0.01F) {
         // The star comes last of all and swings out.
         Object[] still = Motion.scale(g, cx, y + 6.0F, pop, pop, 1.0F);
         g.rotate((1.0F - Motion.settle((t - 0.22) / 1.1)) * 0.7, cx, y + 6.0F);
         MazeTable.star(g, cx, y + 6.0F, 52.0F, Ui.CARD);
         MazeTable.star(g, cx, y + 6.0F, 42.0F, this.best ? new Color(0xFFB800) : won ? this.table.accent : Ui.GRAY);
         Motion.back(g, still);
      }

      String title = this.best ? "New Best!" : this.game.id.equals("maze") ? "Out of the maze!" : won ? "Solved!" : "Game Over";
      Ui.center(g, os.fonts.semibold(32.0F), Ui.LABEL, title, cx, y + 100.0F);
      long score = this.table.score();
      // The number counts up to what it is.
      long shown = (long)(score * (double)Motion.out((t - 0.25) / 0.8));
      Ui.center(g, os.fonts.semibold(62.0F), this.table.accent, this.table.shown(t < 1.1 ? shown : score), cx, y + 176.0F);
      long best = this.book().best(this.name(this.game, this.table.level()));
      Ui.center(g, os.fonts.regular(18.0F), Ui.SECONDARY, Lang.t(this.table.counts()) + (best < 0L || this.best ? "" : "  \u00b7  " + Lang.f("Best: {}", this.table.shown(best))), cx, y + 212.0F);
      this.wide(g, os, y + 244.0F, this.game.id.equals("maze") ? "Next Maze" : "Play Again", this.table.accent, Color.WHITE, this::again);
      this.wide(g, os, y + 318.0F, "All Games", Ui.alpha(this.table.accent, 36), this.table.accent, this::home);
   }

   private void wide(Graphics2D g, PhoneOS os, float y, String label, Color fill, Color ink, Runnable run) {
      float w = PhoneOS.W - 72.0F;
      g.setColor(fill);
      g.fill(Ui.round(36.0F, y, w, 62.0F, 20.0F));
      Ui.center(g, os.fonts.semibold(22.0F), ink, label, PhoneOS.W * 0.5F, y + 39.0F);
      if (Fx.since(this.endAt) > 0.35) {
         // Not at once: the finger may still be playing.
         this.hits.add(36.0F, y, w, 62.0F, run);
      }
   }

   private void again() {
      if (this.ended) {
         this.fresh(this.game.id.equals("maze") ? this.table.level() + 1 : this.table.level());
      }
   }

   // ------------------------------------------------------------ fingers and keys

   private boolean plays() {
      return this.table != null && !this.ended && this.turning() >= 1.0;
   }

   @Override
   public boolean press(float x, float y, PhoneOS os) {
      if (!this.hits.press(x, y) && this.plays()) {
         this.table.press(x, y);
      }

      return true;
   }

   @Override
   public void drag(float x, float y, PhoneOS os) {
      if (this.plays()) {
         this.table.drag(x, y);
      } else if (this.pressedCard >= 0) {
         float[] c = this.card(this.pressedCard);
         if (!this.hits.over(x, y, c[0], c[1], CARD_W, CARD_H)) {
            this.pressedCard = -1;
         }
      }
   }

   @Override
   public void release(float x, float y, PhoneOS os) {
      int card = this.pressedCard;
      this.pressedCard = -1;
      if (this.table == null && card >= 0) {
         this.play(card);
      } else if (this.plays()) {
         this.table.release(x, y);
      }
   }

   private float atX;
   private float atY;

   /** Only remembers where: {@link #secondaryClick} comes after it without a place. */
   @Override
   public Menu menu(float x, float y, PhoneOS os) {
      this.atX = x;
      this.atY = y;
      return null;
   }

   @Override
   public boolean secondaryClick(PhoneOS os) {
      return this.plays() && this.table.other(this.atX, this.atY);
   }

   @Override
   public boolean wantsKeys() {
      return this.plays() && this.table.walks();
   }

   @Override
   public boolean wantsText() {
      return this.plays() && this.table.writes();
   }

   @Override
   public void held(int key, boolean down, PhoneOS os) {
      if (this.table != null && (this.plays() || !down)) {
         this.table.held(key, down);
      }
   }

   @Override
   public boolean key(int key, PhoneOS os) {
      if (this.ended && Keys.enter(key) && Fx.since(this.endAt) > 0.5) {
         this.again();
         return true;
      }

      return this.plays() && this.table.key(key);
   }

   @Override
   public boolean typed(String text, PhoneOS os) {
      return this.plays() && this.table.writes() && this.table.typed(text);
   }

   @Override
   public boolean back(PhoneOS os) {
      if (this.table == null) {
         return false;
      }

      this.home();
      return true;
   }

   @Override
   public void opened(PhoneOS os) {
      this.cameAt = System.nanoTime();
      this.last = 0L;
   }

   @Override
   public void hidden() {
      if (!this.seen) {
         return;
      }

      this.seen = false;
      this.last = 0L;
      this.pressedCard = -1;
      if (this.table != null) {
         this.table.rest();
         this.keep();
         this.save();
      }
   }

   @Override
   public void closed() {
      this.hidden();
   }

   @Override
   public int stateHash() {
      boolean moves = this.turning() < 1.0 || this.fx.busy() || !this.sheet.settled() || this.ended && Fx.since(this.endAt) < 1.8 || (this.table == null ? this.idles() : this.table.moving());
      return Motion.beat(moves) * 31 + (this.hits.revision() * 31 + (this.pressedCard >= 0 ? (int)(Fx.since(this.pressedAt) < 0.2 ? System.nanoTime() / 8_000_000L : 1L) : 0)) * 7 + (this.plays() ? (int)(System.nanoTime() / 1_000_000_000L) : 0) + (this.table == null ? 0 : this.table.fingers());
   }
}
