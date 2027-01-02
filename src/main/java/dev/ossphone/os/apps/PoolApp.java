package dev.ossphone.os.apps;

import dev.ossphone.os.Lang;
import dev.ossphone.OssConfig;
import dev.ossphone.comms.Comms;
import dev.ossphone.comms.CommsStore;
import dev.ossphone.os.Device;
import dev.ossphone.os.Fx;
import dev.ossphone.os.Hits;
import dev.ossphone.os.PhoneApp;
import dev.ossphone.os.Loading;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import dev.ossphone.pool.Ball;
import dev.ossphone.pool.Coach;
import dev.ossphone.pool.Game;
import dev.ossphone.pool.Hall;
import dev.ossphone.pool.Lesson;
import dev.ossphone.pool.Look;
import dev.ossphone.pool.Mode;
import dev.ossphone.pool.Pool;
import dev.ossphone.pool.Table;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.util.List;
import java.util.UUID;

/** Cue Sports: several games with balls and a cue, against the bot, a friend or the clock. The phone is turned sideways for it. */
public final class PoolApp implements PhoneApp {
   private static final Color INK = new Color(0xF4EFE6);
   private static final Color FAINT = new Color(255, 255, 255, 140);
   private static final Color GOLD = new Color(0xF2CF8D);
   private static final String[] LEVELS = {"Easy", "Normal", "Hard"};
   private static final int[] COUNTS = {5, 9, 15};
   private static final float MID = PhoneOS.LW / 2.0F;
   private static final float LEFT = 88.0F;
   /** The power groove, and what of the screen belongs to it. */
   private static final float GROOVE = 78.0F;
   private static final float GROOVE_END = 132.0F;
   private static final float KEYS = 1026.0F;
   private static final float SPIN_Y = 420.0F;
   private static final float FACE = 78.0F;
   private static final float LIST = 134.0F;
   private static final float ROW = 66.0F;

   private enum Page { HOME, FRIENDS, GAME }

   private enum Drag { NONE, POWER, AIM, PLACE, SPIN, LIST, MUSIC, PAGE }

   private final Hits hits = new Hits();
   private Look look;
   private Hall hall;
   /** The page that is turned to, and how far that has come. */
   private int at;
   private float place;
   private float placeFrom;
   private int left = -1;
   private float flightFrom;
   private long flightAt;
   private boolean sharp;
   private long sceneAt;
   private Loading loading = new Loading();
   private long scrolledAt;
   // The coach.
   private Lesson lessonWas;
   private Lesson spoken;
   private double spokeWas = -1.0;
   private long spokeAt;
   /** The ball the cue points at, or -1. */
   private int aimed = -1;
   private final int[] scoreWas = new int[2];
   private int bestWas;
   private Page page = Page.HOME;
   private int level = 1;
   /** Speed run: which of {@link #COUNTS}. */
   private int count = 1;
   private boolean spinOpen;
   private boolean leaving;
   /** The player has shot once: they know how. */
   private boolean learned;
   private float scroll;
   private float scrollMax;
   // The finger.
   private boolean turned;
   /** In the whole window the table stands in the middle: what is left beside it. */
   private float offX;
   private float offY;
   private Drag drag = Drag.NONE;
   private float pressX;
   private float pressY;
   private float lastX;
   private float lastY;
   private double lastAngle;
   private float moved;
   /** The finger went so far that it pulls the page or the list. Until then it is a tap, and the words stay where they are. */
   private boolean pulled;
   private static final float PULL = 20.0F;
   private boolean wasLandscape;
   private long soundAt;
   private final dev.ossphone.pool.Lounge lounge = new dev.ossphone.pool.Lounge();
   // What moves besides the balls.
   private final Fx under = new Fx();
   private final Fx fx = new Fx();
   private long awakeUntil;
   private long pageAt;
   private Page shown;
   private long rackAt;
   private Game racked;
   private Game.Phase phaseWas;
   private final boolean[] outWas = new boolean[16];
   private final double[][] was = new double[16][2];
   private String sheetWas;
   private boolean sheetSeen;
   private long sheetAt;
   private float rise;

   private static Color color(Game game, int n) {
      return Look.color(game.mode.face(n, game.turn));
   }

   /** Draws on for so long. */
   private void wake(double seconds) {
      this.awakeUntil = Math.max(this.awakeUntil, System.nanoTime() + (long)(seconds * 1.0E9));
   }

   /** Sparks at a pocket, trails behind quick balls, paper for the winner. */
   private void effects(Game game) {
      boolean fresh = this.racked != game || this.phaseWas == Game.Phase.OVER && game.phase != Game.Phase.OVER;
      if (fresh) {
         this.racked = game;
         this.rackAt = game.broken ? 0L : System.nanoTime();
         this.fx.clear();
         this.under.clear();
         this.wake(1.0);
      } else if (this.phaseWas != Game.Phase.OVER && game.phase == Game.Phase.OVER && game.winner == game.me) {
         this.fx.paper(PhoneOS.LW, PhoneOS.LH);
         if (game.mode.solo()) {
            this.bestWas = OssConfig.get().poolBest(game.level);
            OssConfig.get().poolDone(game.level, (int)(game.elapsed * 10.0));
         }
      }

      for (int p = 0; p < 2; p++) {
         int more = game.score[p] - this.scoreWas[p];
         if (!fresh && more != 0) {
            this.fx.text(0.0, p == game.me ? 250.0 : PhoneOS.LW - 250.0, 104.0, (more > 0 ? "+" : "\u2212") + Math.abs(more), more > 0 ? GOLD : new Color(0xFF8A7A));
         }

         this.scoreWas[p] = game.score[p];
      }

      this.phaseWas = game.phase;
      for (Ball b : game.balls()) {
         double x = screenX(b.y);
         double y = screenY(b.x);
         double[] w = this.was[b.n];
         if (!fresh) {
            double d = Math.hypot(x - w[0], y - w[1]);
            if (b.out && !this.outWas[b.n]) {
               Color c = color(game, b.n);
               this.fx.ring(0.05, x, y, 10.0, 46.0, 0.5, b.n == 0 ? new Color(0xFF5A4A) : c.brighter());
               this.fx.sparks(0.05, x, y, 18, 190.0, 5.0, c.brighter(), Color.WHITE, GOLD);
               if (b.n == 0) {
                  this.fx.text(0.1, x < MID ? x + 60.0 : x - 60.0, Math.max(120.0, y), "Oops", new Color(0xFF8A7A));
               }
            } else if (!b.out && game.phase == Game.Phase.ROLL && d > 4.0 && d < 90.0) {
               this.under.streak(w[0], w[1], x, y, Table.R * Look.K * 1.5, color(game, b.n));
            }
         }

         this.outWas[b.n] = b.out;
         w[0] = x;
         w[1] = y;
      }
   }

   /** The table's places on the screen turned sideways. */
   private static double screenX(double tableY) {
      return Look.SIDE + (Table.H - tableY) * Look.K;
   }

   private static double screenY(double tableX) {
      return Look.TOP + tableX * Look.K;
   }

   private static Pool pool() {
      return Comms.get().pool();
   }

   // ------------------------------------------------------------ life

   @Override
   public boolean landscape() {
      return true;
   }

   @Override
   public boolean canFull() {
      return true;
   }

   @Override
   public float fullScale(int w, int h) {
      return Math.min(w / PhoneOS.LW, h / PhoneOS.LH);
   }

   @Override
   public boolean darkStatusBar() {
      return true;
   }

   @Override
   public boolean drawsOwnStatusBar() {
      return true;
   }

   @Override
   public void opened(PhoneOS os) {
      this.wasLandscape = os.landscapeWanted();
      this.os = os;
      os.setLandscape(true);
      pool().listen(this::hear);
      if (pool().game() != null && !pool().game().bot()) {
         this.page = Page.GAME;
      }
   }

   private PhoneOS os;

   @Override
   public boolean quit(PhoneOS os) {
      if (pool().askingName() != null) {
         pool().stopAsking();
      }

      if (pool().game() != null) {
         pool().leave();
      }

      // It would hold on to this object and all its pictures.
      pool().listen((sound, loud) -> {
      });
      return true;
   }

   @Override
   public void closed() {
      this.drag = Drag.NONE;
      if (this.os != null) {
         this.os.setLandscape(this.wasLandscape);
      }
   }

   @Override
   public boolean back(PhoneOS os) {
      if (pool().askerName() != null) {
         pool().answer(false);
      } else if (pool().askingName() != null) {
         pool().stopAsking();
      } else if (this.spinOpen) {
         this.spinOpen = false;
      } else if (this.leaving) {
         this.leaving = false;
      } else if (this.page == Page.GAME) {
         this.goBack();
      } else if (this.page == Page.FRIENDS) {
         this.page = Page.HOME;
      } else {
         return false;
      }

      this.hits.bump();
      return true;
   }

   /** Off the table: a friend is asked about first, a game with the bot can be gone on with. */
   private void goBack() {
      Game g = pool().game();
      if (g != null && !g.bot() && g.phase != Game.Phase.OVER && !pool().friendLeft()) {
         this.leaving = true;
      } else {
         if (g != null && (!g.bot() || g.phase == Game.Phase.OVER || g.lesson != null)) {
            pool().leave();
         }

         this.page = Page.HOME;
      }
   }

   @Override
   public int stateHash() {
      // Asked for all the time the app is to be seen; a table on which nothing moves is not drawn.
      this.music();
      return 31 * (31 * pool().stateHash() + this.hits.revision()) + this.page.ordinal() * 7 + (this.spinOpen ? 1 : 0) + (this.leaving ? 2 : 0) + Math.round(this.scroll) * 131 + this.at * 37 + OssConfig.get().poolMusic() * 1009 + this.lounge.now().hashCode()
         + (this.fx.busy() || this.under.busy() || System.nanoTime() < this.awakeUntil ? (int)(System.nanoTime() / 8_000_000L) : 0);
   }

   @Override
   public void rest() {
      if (pool().game() == null) {
         this.look = null;
         this.hall = null;
         this.loading = new Loading();
      }
   }

   /** A puff where the cue hits. */
   private void chalk(double force) {
      Game game = pool().game();
      if (game != null) {
         Ball white = game.balls().get(0);
         double x = screenX(white.y);
         double y = screenY(white.x);
         this.fx.sparks(0.0, x, y, 6 + (int)(10.0 * force), 60.0 + 120.0 * force, 4.0, new Color(0x9CC8FF), Color.WHITE);
         this.fx.ring(0.0, x, y, 8.0, 20.0 + 26.0 * force, 0.3, new Color(255, 255, 255, 170));
      }
   }

   private void music() {
      int loud = OssConfig.get().poolMusic();
      if (loud > 0) {
         var piece = this.lounge.play(System.nanoTime());
         Device.get().music(piece.sound(), piece.volume(loud / 10.0F));
      } else {
         Device.get().music(null, 0.0F);
      }
   }

   private void hear(Table.Sound s, double force) {
      long now = System.nanoTime();
      boolean end = s == Table.Sound.WIN || s == Table.Sound.LOSE;
      if (force < 0.015 || !end && s != Table.Sound.POT && now - this.soundAt < 14_000_000L) {
         return;
      }

      this.soundAt = now;
      float v = (float)Math.sqrt(Math.min(1.0, force));
      switch (s) {
         case CUE -> {
            this.chalk(force);
            Device.get().sound("block.bamboo_wood.hit", 0.5F + 0.4F * v, 1.5F);
         }
         case BALL -> Device.get().sound("block.bone_block.place", 0.75F * v, 1.75F + 0.2F * v);
         case RAIL -> Device.get().sound("block.wool.hit", 0.6F * v, 0.7F);
         case POT -> Device.get().sound("block.decorated_pot.insert", 0.8F, 0.8F);
         case WIN -> Device.get().sound("entity.player.levelup", 0.6F, 1.2F);
         case TICK -> Device.get().sound("block.note_block.hat", 0.6F, 1.0F);
         case LOSE -> Device.get().sound("block.note_block.bass", 0.7F, 0.6F);
      }
   }

   // ------------------------------------------------------------ picture

   @Override
   public void render(Graphics2D g, float mx, float my, PhoneOS os) {
      boolean big = os.big();
      this.offX = big ? (os.lw() - PhoneOS.LW) * 0.5F : 0.0F;
      this.offY = big ? (os.lh() - PhoneOS.LH) * 0.5F : 0.0F;
      if (!big) {
         this.stage = null;
         this.turnedStage = null;
         this.turnedOf = null;
         this.paint(g, os);
         return;
      }

      this.around(g, os);
      this.stage(g, os);
   }

   /** What is beside the hall: a little lighter at the top. Row by row and only where it is seen, for Java's own way took as long as all the rest. */
   private void around(Graphics2D g, PhoneOS os) {
      AffineTransform at = g.getTransform();
      double s = at.getScaleX();
      int w = (int)Math.ceil(os.lw() * s) + 1;
      int h = (int)Math.ceil(os.lh() * s) + 1;
      int left = (int)Math.round(this.offX * s);
      int top = (int)Math.round(this.offY * s);
      int right = left + (int)Math.round(PhoneOS.H * s);
      int bottom = top + (int)Math.round(PhoneOS.W * s);
      g.setTransform(new AffineTransform());
      for (int y = 0; y < h; y++) {
         float k = y / (float)h;
         g.setColor(new Color(Math.round(0x1B - 0x11 * k), Math.round(0x14 - 0x0C * k), Math.round(0x13 - 0x0B * k)));
         if (y < top || y >= bottom) {
            g.fillRect(0, y, w, 1);
         } else {
            g.fillRect(0, y, left, 1);
            g.fillRect(right, y, Math.max(0, w - right), 1);
         }
      }

      g.setTransform(at);
   }

   /** As the phone's upright screen has it, and the same turned for the window. */
   private java.awt.image.BufferedImage stage;
   private java.awt.image.BufferedImage turnedStage;
   /** The dots of the stage that {@link #turnedStage} shows. */
   private int[] turnedOf;

   /** In the whole window: all pictures are made for the upright screen of a phone that is held sideways, so it is painted like that and then turned. */
   private void stage(Graphics2D g, PhoneOS os) {
      AffineTransform at = g.getTransform();
      double s = at.getScaleX();
      int w = (int)Math.round(PhoneOS.W * s);
      int h = (int)Math.round(PhoneOS.H * s);
      if (this.stage == null || this.stage.getWidth() != w || this.stage.getHeight() != h) {
         this.stage = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB);
         this.turnedStage = new java.awt.image.BufferedImage(h, w, java.awt.image.BufferedImage.TYPE_INT_RGB);
         this.turnedOf = new int[w * h];
      }

      Graphics2D q = this.stage.createGraphics();
      try {
         q.setRenderingHints(g.getRenderingHints());
         q.scale(s, s);
         q.translate(0.0, PhoneOS.H);
         q.rotate(-Math.PI / 2.0);
         this.paint(q, os);
      } finally {
         q.dispose();
      }

      int[] from = ((java.awt.image.DataBufferInt)this.stage.getRaster().getDataBuffer()).getData();
      int[] to = ((java.awt.image.DataBufferInt)this.turnedStage.getRaster().getDataBuffer()).getData();
      int[] had = this.turnedOf;
      // In small squares: the memory gives rows quickly and columns slowly. Most of them are as they were: only balls and the cue move.
      dev.ossphone.os.Aside.rows((w + 31) / 32, part -> {
         int end = Math.min(w, part * 32 + 32);
         for (int left = 0; left < h; left += 32) {
            int right = Math.min(h, left + 32);
            boolean same = true;
            for (int x = left; x < right; x++) {
               int a = (h - 1 - x) * w + part * 32;
               int b = (h - 1 - x) * w + end;
               if (!java.util.Arrays.equals(from, a, b, had, a, b)) {
                  System.arraycopy(from, a, had, a, b - a);
                  same = false;
               }
            }

            if (same) {
               continue;
            }

            for (int y = part * 32; y < end; y++) {
               int i = y * h + left;
               int k = (h - 1 - left) * w + y;
               for (int x = left; x < right; x++, k -= w) {
                  to[i++] = from[k];
               }
            }
         }
      });
      g.setTransform(AffineTransform.getTranslateInstance(Math.round(this.offX * s), Math.round(this.offY * s)));
      g.drawImage(this.turnedStage, 0, 0, null);
      g.setTransform(at);
   }

   private void paint(Graphics2D g, PhoneOS os) {
      if (this.look == null) {
         this.look = new Look(os.fonts::bold);
         this.hall = new Hall(this.look, os.fonts::bold);
      }

      Pool pool = pool();
      pool.draw();
      this.hits.clear();
      AffineTransform was = g.getTransform();
      Shape clip = g.getClip();
      Object pure = g.getRenderingHint(RenderingHints.KEY_STROKE_CONTROL);
      g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      // The table lies along the upright screen; everything to read is for the screen turned sideways.
      AffineTransform up = new AffineTransform(was);
      AffineTransform side = new AffineTransform(was);
      if (os.landscapeLayout()) {
         up.rotate(Math.PI / 2.0);
         up.translate(0.0, -PhoneOS.H);
      } else {
         side.translate(0.0, PhoneOS.H);
         side.rotate(-Math.PI / 2.0);
      }

      Game game = pool.game();
      if (game == null && this.page == Page.GAME) {
         this.page = Page.HOME;
      } else if (game != null && !game.bot()) {
         // Begins on both phones when the friend says yes.
         this.page = Page.GAME;
      }

      if (this.page != this.shown) {
         this.shown = this.page;
         this.pageAt = System.nanoTime();
         this.wake(0.9);
         if (this.page == Page.HOME) {
            this.sceneAt = System.nanoTime();
            this.wake(Hall.LENGTH + 0.4);
         }
      }

      if (this.loading.on()) {
         double s = Math.sqrt(Math.abs(up.getDeterminant()));
         this.look.prepare(s, this.mode());
         g.setTransform(side);
         if (this.loading.show(g, os, PhoneOS.LW, PhoneOS.LH, "Cue Sports", new Color(0x17513F), new Color(0x0A0B0E), this.look.ready(this.mode()) ? 1.0 : 0.6)) {
            this.pageAt = this.sceneAt = System.nanoTime();
            this.wake(Hall.LENGTH + 0.4);
            g.setTransform(was);
            return;
         }

         g.setTransform(was);
      }

      this.sheetSeen = false;
      synchronized (pool) {
         if (this.page == Page.GAME) {
            this.effects(game);
            this.game(g, os, game, up, side);
         } else {
            this.pages(g, os, up, side);
            g.setTransform(side);
            if (this.page == Page.HOME) {
               this.home(g, os);
            } else {
               this.friends(g, os);
            }
         }

         g.setTransform(side);
         this.questions(g, os, pool);
         if (!this.sheetSeen) {
            this.sheetWas = null;
         }

         if (this.page == Page.GAME) {
            this.fx.draw(g, os.fonts.bold(24.0F));
         }
      }

      g.setTransform(was);
      g.setClip(clip);
      if (pure != null) {
         g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, pure);
      }
   }

   private static final Mode[] MODES = Mode.values();

   private Mode mode() {
      return MODES[this.at];
   }

   /** How long the camera takes from one table to the next. */
   private static final double FLIGHT = 1.15;

   /** To another table: what happens there begins when the camera is nearly there. */
   private void turn(int to) {
      to = Math.max(0, Math.min(MODES.length - 1, to));
      if (to != this.at) {
         this.left = this.at;
         this.at = to;
         this.sceneAt = System.nanoTime() + (long)(FLIGHT * 0.62E9);
         this.wake(FLIGHT + Hall.LENGTH + 0.6);
         Device.get().sound("entity.phantom.flap", 0.5F, 0.8F);
      }

      this.flightFrom = this.place;
      this.flightAt = System.nanoTime();
      this.wake(FLIGHT + 0.4);
   }

   private boolean resting() {
      return Math.abs(this.place - this.at) < 0.01F;
   }

   /** The hall with the tables; the camera flies to the one that was chosen. */
   private void pages(Graphics2D g, PhoneOS os, AffineTransform up, AffineTransform side) {
      if (this.drag != Drag.PAGE || !this.pulled) {
         double p = Math.min(1.0, Fx.since(this.flightAt) / FLIGHT);
         p = p * p * p * (p * (p * 6.0 - 15.0) + 10.0);
         this.place = p >= 1.0 ? this.at : this.flightFrom + (this.at - this.flightFrom) * (float)p;
      }

      g.setTransform(side);
      this.hall.draw(g, up, this.at, this.left, this.place, this.page == Page.HOME ? Fx.since(this.sceneAt) : 60.0);
      if (!this.hall.still()) {
         this.wake(0.12);
      } else if (!this.sharp) {
         // Once more, sharp.
         this.wake(0.1);
      }

      this.sharp = this.hall.still();
      // Like in the cinema while the camera is on its way.
      float bars = 40.0F * (float)Math.sin(Math.PI * Math.min(1.0, Math.abs(this.place - Math.rint(this.place)) * 2.0) / 2.0);
      if (bars > 0.5F) {
         g.setColor(Color.BLACK);
         g.fill(new java.awt.geom.Rectangle2D.Float(-1.0F, -1.0F, PhoneOS.LW + 2.0F, bars + 1.0F));
         g.fill(new java.awt.geom.Rectangle2D.Float(-1.0F, PhoneOS.LH - bars, PhoneOS.LW + 2.0F, bars + 1.0F));
      }

      this.look.prepare(Math.sqrt(Math.abs(up.getDeterminant())), this.mode());
   }

   private void title(Graphics2D g, PhoneOS os, Mode mode, float dx) {
      float size = Math.min(78.0F, 78.0F * 430.0F / Ui.width(g, os.fonts.bold(78.0F), mode.label));
      Ui.text(g, os.fonts.bold(size), new Color(0, 0, 0, 120), mode.label, LEFT + dx, 154.0F);
      Ui.text(g, os.fonts.bold(size), Color.WHITE, mode.label, LEFT - 3.0F + dx, 150.0F);
      Ui.text(g, os.fonts.regular(20.0F), new Color(255, 255, 255, 215), mode.line, LEFT + dx, 183.0F);
   }

   private void home(Graphics2D g, PhoneOS os) {
      Pool pool = pool();
      Mode mode = this.mode();
      // The words go away for the flight, and those of the new table come.
      float off = Math.min(1.0F, Math.abs(this.place - Math.round(this.place)) * 3.2F);
      java.awt.Composite full = g.getComposite();
      g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1.0F - off));
      this.title(g, os, MODES[Math.round(this.place)], (Math.round(this.place) - this.place) * 260.0F);
      Ui.text(g, os.fonts.semibold(20.0F), GOLD, "Cue Sports", LEFT, 66.0F);
      g.setComposite(full);
      if (this.resting() && !(this.drag == Drag.PAGE && this.pulled)) {
         boolean solo = mode.solo();
         this.line(g, os, 252.0F, solo ? "Start" : "Play the bot", () -> {
            pool.play(mode, solo ? this.count : this.level);
            this.page = Page.GAME;
         });
         float x = LEFT;
         for (int i = 0; i < 3; i++) {
            boolean on = i == (solo ? this.count : this.level);
            String text = solo ? COUNTS[i] + " balls" : LEVELS[i];
            Font f = on ? os.fonts.semibold(21.0F) : os.fonts.regular(21.0F);
            float w = Ui.width(g, f, text);
            Ui.text(g, f, on ? GOLD : FAINT, text, x, 289.0F);
            int l = i;
            this.hits.add(x - 12.0F, 266.0F, w + 24.0F, 36.0F, () -> {
               if (solo) {
                  this.count = l;
               } else {
                  this.level = l;
               }
            });
            x += w + 28.0F;
         }

         float y = 350.0F;
         if (solo) {
            int best = OssConfig.get().poolBest(this.count);
            Ui.text(g, os.fonts.semibold(24.0F), INK, best > 0 ? "Best " + clock(best / 10.0) : "No time yet", LEFT, y - 3.0F);
         } else {
            this.line(g, os, y, "Play a friend", () -> {
               this.page = Page.FRIENDS;
               this.scroll = 0.0F;
            });
         }

         this.line(g, os, 402.0F, "How to play", () -> this.learn(Lesson.of(mode)));
         if (pool.game() != null) {
            this.line(g, os, 454.0F, Lang.f("Go on with {}", Lang.t(pool.game().mode.label)), () -> this.page = Page.GAME);
         }
      }

      // Which page it is.
      for (int i = 0; i < MODES.length; i++) {
         float near = Math.max(0.0F, 1.0F - Math.abs(i - this.place));
         float w = 9.0F + 17.0F * near;
         float x = MID + (i - (MODES.length - 1) / 2.0F) * 25.0F;
         g.setColor(new Color(255, 255, 255, 90 + Math.round(165.0F * near)));
         g.fill(Ui.round(x - w / 2.0F, 483.0F, w, 9.0F, 9.0F));
      }

      if (this.at > 0) {
         this.arrow(g, MID - 106.0F, -1.0F);
         this.hits.add(MID - 150.0F, 462.0F, 76.0F, 50.0F, () -> this.turn(this.at - 1));
      }

      if (this.at < MODES.length - 1) {
         this.arrow(g, MID + 106.0F, 1.0F);
         this.hits.add(MID + 74.0F, 462.0F, 76.0F, 50.0F, () -> this.turn(this.at + 1));
      }

      if (off >= 1.0F) {
         return;
      }

      g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1.0F - off));
      g.setColor(new Color(6, 12, 24, 150));
      g.fill(Ui.round(772.0F, 18.0F, 270.0F, 56.0F, 24.0F));
      Ui.right(g, os.fonts.semibold(20.0F), INK, "Learn the basics", 960.0F, 52.0F);
      Coach.draw(g, 1006.0, 46.0, 50.0, 60.0, 0.0, false);
      this.hits.add(790.0F, 12.0F, 262.0F, 62.0F, () -> this.learn(Lesson.basics()));
      this.player(g, os);
      g.setColor(new Color(10, 12, 18, 130));
      g.fill(new java.awt.geom.Ellipse2D.Float(1020.0F, 88.0F, 48.0F, 48.0F));
      os.corners(g, this.hits, 1044.0F, 112.0F, INK);
      g.setComposite(full);
   }

   private void arrow(Graphics2D g, float x, float to) {
      g.setColor(INK);
      g.setStroke(new BasicStroke(3.4F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.draw(new Line2D.Float(x - 5.0F * to, 478.0F, x + 5.0F * to, 487.5F));
      g.draw(new Line2D.Float(x + 5.0F * to, 487.5F, x - 5.0F * to, 497.0F));
   }

   private void learn(Lesson lesson) {
      pool().learn(lesson);
      this.spinOpen = false;
      this.page = Page.GAME;
   }

   private static String clock(double seconds) {
      int tenths = (int)Math.floor(seconds * 10.0 + 1.0E-6);
      return tenths / 600 + (tenths / 10 % 60 < 10 ? ":0" : ":") + tenths / 10 % 60 + "." + tenths % 10;
   }

   // ------------------------------------------------------------ the coach

   private double talk() {
      Lesson l = pool().game() == null ? null : pool().game().lesson;
      return l == null ? 0.0 : l.text().length() / 62.0;
   }

   /** Chalky and what they say, above the table; what it is about has a ring around it. */
   private void coach(Graphics2D g, PhoneOS os, Game game) {
      Lesson lesson = game.lesson;
      if (this.spokeWas != lesson.spokeAt || this.lessonWas != lesson) {
         this.spokeWas = lesson.spokeAt;
         this.lessonWas = lesson;
         this.spokeAt = System.nanoTime();
         this.wake(Math.max(1.3, this.talk() + 0.4));
      }

      double t = Fx.since(this.spokeAt);
      float x = 176.0F;
      float w = 806.0F;
      float in = Fx.out(t / 0.25);
      g.setColor(new Color(0, 0, 0, 90));
      g.fill(Ui.round(x + 2.0F, 8.0F, w, 72.0F, 22.0F));
      Color paper = new Color(0xFBF7EC);
      g.setColor(paper);
      g.fill(Ui.round(x, 5.0F, w, 72.0F, 22.0F));
      Path2D.Float tip = new Path2D.Float();
      tip.moveTo(x + 4.0F, 30.0F);
      tip.lineTo(x - 15.0F, 42.0F);
      tip.lineTo(x + 4.0F, 52.0F);
      g.fill(tip);
      Font f = os.fonts.semibold(20.0F);
      Color ink = new Color(0x2A2226);
      String all = lesson.text();
      // Broken once for good, then written letter by letter.
      int cut = all.length();
      if (Ui.width(g, f, all) > w - 66.0F) {
         cut = 0;
         for (int i = all.indexOf(' '); i > 0; i = all.indexOf(' ', i + 1)) {
            if (Ui.width(g, f, all.substring(0, i)) <= w - 66.0F) {
               cut = i;
            }
         }
      }

      int seen = Math.min(all.length(), (int)(t * 62.0));
      boolean one = cut == all.length();
      Ui.text(g, f, ink, all.substring(0, Math.min(seen, cut)), x + 20.0F, one ? 48.0F : 35.0F);
      if (seen > cut + 1) {
         Ui.text(g, f, ink, all.substring(cut + 1, seen), x + 20.0F, 62.0F);
      }

      if (lesson.waits() && seen >= all.length()) {
         g.setColor(new Color(0xC98A2C));
         Path2D.Float next = new Path2D.Float();
         next.moveTo(x + w - 32.0F, 33.0F);
         next.lineTo(x + w - 18.0F, 41.0F);
         next.lineTo(x + w - 32.0F, 49.0F);
         next.closePath();
         g.fill(next);
      }

      Coach.draw(g, 122.0, 44.0 + 40.0 * (1.0F - in) * (this.spoken == lesson ? 0.0 : 1.0), 62.0, t, this.talk(), lesson.glad());
      if (in >= 1.0F) {
         this.spoken = lesson;
      }

      for (int i = 0; i < lesson.steps(); i++) {
         g.setColor(i <= lesson.step() ? GOLD : new Color(255, 255, 255, 80));
         g.fill(disc(MID + (i - (lesson.steps() - 1) / 2.0) * 20.0, 494.0, i == lesson.step() ? 5.0 : 3.5));
      }

      g.setColor(GOLD);
      g.setStroke(new BasicStroke(3.0F));
      switch (lesson.hint(game)) {
         case 2 -> g.draw(Ui.round(GROOVE - 7.0F, 89.0F, 44.0F, 374.0F, 22.0F));
         case 3 -> g.draw(disc(KEYS, SPIN_Y, 28.0));
         case 4 -> g.draw(disc(screenX(game.balls().get(0).y), screenY(game.balls().get(0).x), 27.0));
         default -> {
         }
      }

      if (lesson.waits()) {
         this.hits.add(140.0F, 0.0F, 850.0F, PhoneOS.LH, () -> {
            lesson.tap(game);
            if (lesson.over()) {
               pool().leave();
               this.page = Page.HOME;
               this.sceneAt = System.nanoTime();
               this.wake(Hall.LENGTH + 0.4);
            }
         });
      }
   }

   private static final float PLAYER_X = 712.0F;
   private static final float PLAYER_Y = 404.0F;
   private static final float BAR_X = PLAYER_X + 58.0F;
   private static final float BAR_W = 240.0F;

   /** What plays, the next piece, and how loud. */
   private void player(Graphics2D g, PhoneOS os) {
      int loud = OssConfig.get().poolMusic();
      g.setColor(new Color(6, 12, 24, 165));
      g.fill(Ui.round(PLAYER_X - 16.0F, PLAYER_Y - 14.0F, 330.0F, 100.0F, 24.0F));
      this.note(g, PLAYER_X + 20.0F, PLAYER_Y + 22.0F, loud > 0);
      this.hits.add(PLAYER_X - 16.0F, PLAYER_Y - 14.0F, 66.0F, 78.0F, OssConfig.get()::switchPoolMusic);
      Ui.text(g, os.fonts.semibold(20.0F), loud > 0 ? Color.WHITE : FAINT, loud > 0 ? this.lounge.now().title() : "Music off", BAR_X, PLAYER_Y + 15.0F);
      if (loud > 0) {
         float x = BAR_X + BAR_W - 10.0F;
         float y = PLAYER_Y + 8.0F;
         g.setColor(INK);
         java.awt.geom.Path2D.Float next = new java.awt.geom.Path2D.Float();
         next.moveTo(x - 9.0F, y - 8.0F);
         next.lineTo(x + 3.0F, y);
         next.lineTo(x - 9.0F, y + 8.0F);
         next.closePath();
         g.fill(next);
         g.fill(Ui.round(x + 4.0F, y - 8.0F, 3.5F, 16.0F, 2.0F));
         this.hits.add(BAR_X, PLAYER_Y - 14.0F, BAR_W + 14.0F, 40.0F, this.lounge::skip);
      }

      g.setColor(new Color(255, 255, 255, 60));
      g.fill(Ui.round(BAR_X, PLAYER_Y + 38.0F, BAR_W, 6.0F, 6.0F));
      g.setColor(GOLD);
      g.fill(Ui.round(BAR_X, PLAYER_Y + 38.0F, BAR_W * loud / 10.0F, 6.0F, 6.0F));
      g.setColor(Color.WHITE);
      g.fill(disc(BAR_X + BAR_W * loud / 10.0F, PLAYER_Y + 41.0F, 9.0));
      Ui.text(g, os.fonts.regular(13.0F), FAINT, "Kevin MacLeod (incompetech.com) \u00b7 CC BY 4.0", PLAYER_X, PLAYER_Y + 73.0F);
   }

   private void note(Graphics2D g, float x, float y, boolean on) {
      g.setColor(on ? GOLD : FAINT);
      g.fill(new Ellipse2D.Float(x - 11.0F, y + 4.0F, 11.0F, 8.5F));
      g.fill(new Ellipse2D.Float(x + 3.0F, y + 1.0F, 11.0F, 8.5F));
      g.setStroke(new BasicStroke(2.6F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.draw(new Line2D.Float(x - 1.6F, y + 7.0F, x - 1.6F, y - 10.0F));
      g.draw(new Line2D.Float(x + 12.4F, y + 4.0F, x + 12.4F, y - 13.0F));
      g.setStroke(new BasicStroke(4.6F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.draw(new Line2D.Float(x - 0.8F, y - 10.0F, x + 11.6F, y - 13.0F));
      if (!on) {
         g.setStroke(new BasicStroke(2.6F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
         g.draw(new Line2D.Float(x - 13.0F, y - 14.0F, x + 15.0F, y + 13.0F));
      }
   }

   private boolean onBar(float x, float y) {
      return this.page == Page.HOME && x > BAR_X - 14.0F && x < BAR_X + BAR_W + 14.0F && Math.abs(y - PLAYER_Y - 41.0F) < 15.0F;
   }

   private void loud(float x, boolean keep) {
      OssConfig.get().setPoolMusic(Math.round((x - BAR_X) / BAR_W * 10.0F), keep);
   }

   private void line(Graphics2D g, PhoneOS os, float y, String text, Runnable action) {
      // The lines come in from the left, one after the other.
      float in = Fx.out((Fx.since(this.pageAt) - y * 0.0007) / 0.4);
      Ui.text(g, os.fonts.semibold(31.0F), new Color(255, 255, 255, Math.round(255.0F * in)), text, LEFT - 70.0F * (1.0F - in), y);
      this.hits.add(LEFT - 18.0F, y - 40.0F, 380.0F, 54.0F, action);
   }

   private void friends(Graphics2D g, PhoneOS os) {
      g.setColor(new Color(6, 12, 24, 190));
      g.fill(new java.awt.geom.Rectangle2D.Float(-1.0F, -1.0F, PhoneOS.LW + 2.0F, PhoneOS.LH + 2.0F));
      this.chevron(g, LEFT + 6.0F, 74.0F);
      this.hits.add(LEFT - 20.0F, 40.0F, 60.0F, 64.0F, () -> this.page = Page.HOME);
      Ui.text(g, os.fonts.bold(38.0F), Color.WHITE, Lang.f("{} with a friend", Lang.t(this.mode().label)), LEFT + 36.0F, 88.0F);
      Comms comms = Comms.get();
      CommsStore store = comms.store();
      List<CommsStore.Contact> all = store == null ? List.of() : store.friends();
      if (all.isEmpty()) {
         Ui.text(g, os.fonts.regular(23.0F), FAINT, "Friends you add in Contacts or Air show here.", LEFT, 190.0F);
         return;
      }

      if (comms.net() != Comms.Net.ONLINE) {
         Ui.right(g, os.fonts.regular(19.0F), GOLD, "This phone is offline", 1010.0F, 86.0F);
      }

      Shape clip = g.getClip();
      g.clip(new java.awt.geom.Rectangle2D.Float(0.0F, LIST - 14.0F, PhoneOS.LW, PhoneOS.LH));
      this.scrollMax = Math.max(0.0F, all.size() * ROW - (PhoneOS.LH - LIST - 16.0F));
      this.scroll = Math.max(0.0F, Math.min(this.scrollMax, this.scroll));
      float y = LIST - this.scroll;
      for (CommsStore.Contact c : all) {
         UUID id = UUID.fromString(c.uuid);
         Font f = os.fonts.thai(26.0F);
         Ui.text(g, f, Color.WHITE, Ui.fit(g, f, c.name, 640.0F), LEFT, y + 40.0F);
         if (comms.verified(id)) {
            Ui.right(g, os.fonts.regular(19.0F), new Color(0x7FE0A0), "Online", 1010.0F, y + 39.0F);
         }

         g.setColor(new Color(255, 255, 255, 30));
         g.fill(new java.awt.geom.Rectangle2D.Float(LEFT, y + ROW - 1.0F, 1010.0F - LEFT, 1.0F));
         if (y > LIST - ROW && y < PhoneOS.LH) {
            this.hits.add(LEFT - 20.0F, Math.max(LIST - 14.0F, y), 960.0F, ROW, () -> pool().ask(id, this.mode()));
         }

         y += ROW;
      }

      g.setClip(clip);
   }

   private void chevron(Graphics2D g, float x, float y) {
      g.setColor(new Color(244, 239, 230, 190));
      g.setStroke(new BasicStroke(3.2F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.draw(new Line2D.Float(x + 5.0F, y - 10.0F, x - 5.0F, y));
      g.draw(new Line2D.Float(x - 5.0F, y, x + 5.0F, y + 10.0F));
   }

   // ------------------------------------------------------------ the table

   private static Ellipse2D disc(double x, double y, double r) {
      return new Ellipse2D.Double(x - r, y - r, r * 2.0, r * 2.0);
   }

   private void game(Graphics2D g, PhoneOS os, Game game, AffineTransform up, AffineTransform side) {
      Pool pool = pool();
      g.setTransform(up);
      this.look.room(g, game.mode);
      List<Ball> balls = game.balls();
      Ball white = balls.get(0);
      Look.onTable(g);
      g.setColor(new Color(0, 0, 0, 70));
      for (Ball b : balls) {
         if (!b.out) {
            g.fill(disc(b.x + 5.0, b.y - 2.0, Table.R * 1.02));
         }
      }

      boolean aiming = game.phase == Game.Phase.AIM && !white.out && (!game.bot() || game.mine() || game.botAims());
      this.aimed = -1;
      if (aiming) {
         this.guide(g, game, white);
      }

      g.setTransform(side);
      this.under.draw(g, null);
      g.setTransform(up);
      double since = Fx.since(this.rackAt);
      for (Ball b : balls) {
         if (!b.out || b.gone < 1.0) {
            if (since < 0.9 && b.n != 0) {
               // The rack is put up ball by ball, from the front.
               float in = Fx.over((since - (Table.H * 0.27 - b.y) * 0.0035) / 0.3);
               if (in <= 0.02F) {
                  continue;
               }

               double cx = Look.TOP + b.x * Look.K;
               double cy = Look.y(b.y);
               g.translate(cx, cy);
               g.scale(in, in);
               g.translate(-cx, -cy);
               this.look.ball(g, b, game.mode.face(b.n, game.turn));
               g.setTransform(up);
               continue;
            }

            this.look.ball(g, b, game.mode.face(b.n, game.turn));
         }
      }

      Look.onTable(g);
      if (game.hand && game.mine()) {
         g.setColor(new Color(255, 255, 255, 190));
         g.setStroke(new BasicStroke(2.0F));
         g.draw(disc(white.x, white.y, Table.R + 7.0));
      }

      double hit = game.clock - game.hitAt;
      if (aiming) {
         this.cueX = white.x;
         this.cueY = white.y;
         Look.cue(g, white.x, white.y, game.aim, Table.R + 5.0 + game.power * 92.0);
      } else if (game.phase == Game.Phase.ROLL && hit < 0.28) {
         java.awt.Composite c = g.getComposite();
         g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float)(1.0 - hit / 0.28)));
         Look.cue(g, this.cueX, this.cueY, game.aim, Table.R - 4.0);
         g.setComposite(c);
      }

      g.setTransform(side);
      this.hud(g, os, game);
      if (game.lesson != null) {
         game.lesson.watch(game, this.aimed, this.drag != Drag.NONE);
      }

      if (this.spinOpen && !game.mine()) {
         this.spinOpen = false;
      }

      if (this.spinOpen) {
         this.spin(g, os, game);
      }

      if (pool.friendLeft()) {
         this.sheet(g, os, Lang.f("{} left", game.friend), null, 58.0F);
         this.button(g, os, "Done", 270.0F, true, this::goBack);
      } else if (game.phase == Game.Phase.OVER) {
         this.over(g, os, game, pool);
      } else if (this.leaving) {
         this.sheet(g, os, "Leave this game?", null, 48.0F);
         this.button(g, os, "Stay", 270.0F, true, () -> this.leaving = false);
         this.button(g, os, "Leave", 354.0F, false, () -> {
            this.leaving = false;
            pool.leave();
            this.page = Page.HOME;
         });
      }
   }

   private double cueX;
   private double cueY;

   /** The way of the white ball up to what it hits, and where both go from there. */
   private void guide(Graphics2D g, Game game, Ball white) {
      double r = Table.R;
      double dx = Math.cos(game.aim);
      double dy = Math.sin(game.aim);
      double t = 1.0E9;
      Ball b = null;
      for (Ball o : game.balls()) {
         if (o.n == 0 || o.out) {
            continue;
         }

         double ex = o.x - white.x;
         double ey = o.y - white.y;
         double a = ex * dx + ey * dy;
         double q = ex * ex + ey * ey - a * a;
         if (a > 0.0 && q < 4 * r * r) {
            double d = a - Math.sqrt(4 * r * r - q);
            if (d < t) {
               t = d;
               b = o;
            }
         }
      }

      double wx = dx > 0 ? (Table.W - r - white.x) / dx : dx < 0 ? (r - white.x) / dx : 1.0E9;
      double wy = dy > 0 ? (Table.H - r - white.y) / dy : dy < 0 ? (r - white.y) / dy : 1.0E9;
      if (Math.min(wx, wy) < t) {
         t = Math.min(wx, wy);
         b = null;
      }

      this.aimed = b == null ? -1 : b.n;
      double x = white.x + dx * t;
      double y = white.y + dy * t;
      boolean own = b == null || game.allowed(b);
      BasicStroke pen = new BasicStroke(1.8F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
      g.setStroke(pen);
      g.setColor(new Color(255, 255, 255, 204));
      if (t > 2 * r + 4) {
         g.draw(new Line2D.Double(white.x + dx * (r + 4), white.y + dy * (r + 4), x - dx * r, y - dy * r));
      }

      g.setColor(own ? new Color(255, 255, 255, 217) : new Color(0xFF5A4A));
      g.draw(disc(x, y, r - 1));
      if (!own) {
         g.draw(new Line2D.Double(x - 5, y - 5, x + 5, y + 5));
         g.draw(new Line2D.Double(x + 5, y - 5, x - 5, y + 5));
      } else if (b != null) {
         double nx = (b.x - x) / (2 * r);
         double ny = (b.y - y) / (2 * r);
         double f = dx * nx + dy * ny;
         g.draw(new Line2D.Double(b.x + nx * r, b.y + ny * r, b.x + nx * (r + 16 + 58 * f), b.y + ny * (r + 16 + 58 * f)));
         double tx = dx - nx * f;
         double ty = dy - ny * f;
         double l = Math.hypot(tx, ty) * 52;
         if (l > r) {
            g.setColor(new Color(255, 255, 255, 107));
            g.draw(new Line2D.Double(x + tx / l * 52 * r, y + ty / l * 52 * r, x + tx * 52, y + ty * 52));
         }
      }
   }

   /** Where a player's row of balls ends. */
   private final float[] ends = new float[2];

   /** Dark glass behind both players and the score; the one whose turn it is has a gold edge. */
   private void glass(Graphics2D g, PhoneOS os, Game game) {
      if (game.mode.solo()) {
         g.setColor(new Color(24, 18, 18, 215));
         g.fill(Ui.round(138.0F, 9.0F, PhoneOS.LW - 276.0F, 43.0F, 15.0F));
         return;
      }

      Font f = os.fonts.thaiBold(21.0F);
      for (int p = 0; p < 2; p++) {
         int who = p == 0 ? game.me : 1 - game.me;
         float w = Ui.width(g, f, Ui.fit(g, f, game.name(who), 150.0F)) + 254.0F;
         float x = p == 0 ? 138.0F : PhoneOS.LW - 138.0F - w;
         boolean turn = game.turn == who && game.phase != Game.Phase.OVER;
         java.awt.Shape s = Ui.round(x, 9.0F, w, 43.0F, 15.0F);
         g.setPaint(new java.awt.GradientPaint(0.0F, 9.0F, new Color(58, 44, 38, 215), 0.0F, 52.0F, new Color(24, 18, 18, 215)));
         g.fill(s);
         g.setColor(turn ? new Color(242, 207, 141, 220) : new Color(255, 255, 255, 26));
         g.setStroke(new BasicStroke(turn ? 1.8F : 1.1F));
         g.draw(s);
      }

      g.setColor(new Color(12, 9, 10, 190));
      g.fill(Ui.round(MID - 44.0F, 13.0F, 88.0F, 35.0F, 17.0F));
   }

   private void hud(Graphics2D g, PhoneOS os, Game game) {
      Pool pool = pool();
      boolean live = game.mine() && (game.lesson == null || game.lesson.mayShoot());
      boolean two = game.lesson == null && !game.mode.solo();
      java.awt.Composite full = g.getComposite();
      if (game.lesson == null) {
         this.glass(g, os, game);
      }

      if (game.mode.solo() && game.lesson == null) {
         this.race(g, os, game);
      }

      for (int p = 0; two && p < 2; p++) {
         // The player of this phone is always on the left.
         int who = p == 0 ? game.me : 1 - game.me;
         float side = p == 0 ? 1.0F : -1.0F;
         float x = p == 0 ? 154.0F : PhoneOS.LW - 154.0F;
         float alpha = game.turn == who && game.phase != Game.Phase.OVER ? 1.0F : 0.42F;
         g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
         Font f = os.fonts.thaiBold(21.0F);
         String name = Ui.fit(g, f, game.name(who), 150.0F);
         if (p == 0) {
            Ui.text(g, f, INK, name, x, 36.0F);
         } else {
            Ui.right(g, f, INK, name, x, 36.0F);
         }

         float from = x + side * (Ui.width(g, f, name) + 20.0F);
         this.ends[p] = from + side * 178.0F;
         int[] left = game.left(who);
         if (!game.mode.pockets) {
            // Their own ball, and a place for every point that is needed.
            this.look.small(g, game.mode.face(who, 0), from + side * 10.0F, 28.5, 10.0);
            for (int i = 0; i < game.mode.target; i++) {
               g.setColor(i < game.score[who] ? GOLD : new Color(244, 239, 230, 56));
               g.fill(disc(from + side * (42.0F + i * 25.0F), 28.5, i < game.score[who] ? 7.5 : 4.0));
            }
         }

         for (int i = 0; game.mode.pockets && i < 7; i++) {
            float bx = from + side * (10.0F + i * 25.0F);
            if (left != null && i < left.length && left[i] > 0) {
               this.look.small(g, left[i], bx, 28.5, 10.0);
            } else if (left == null || left.length > 1) {
               g.setColor(new Color(244, 239, 230, 56));
               g.fill(disc(bx, 28.5, 3.0));
            }
         }
      }

      g.setComposite(full);
      if (game.timed() && !pool.starting() && !pool.friendLeft()) {
         this.time(g, os, game);
      }

      if (two) {
         int[] n = game.mode == Mode.SNOOKER ? game.score : game.wins;
         Ui.center(g, os.fonts.bold(21.0F), game.mode == Mode.SNOOKER ? GOLD : INK, n[game.me] + " : " + n[1 - game.me], MID, 38.0F);
      }

      g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, live ? 1.0F : 0.35F));
      Look.power(g, GROOVE, game.power);
      g.setColor(new Color(0xF3F1E8));
      g.fill(disc(KEYS, SPIN_Y, 20.0));
      g.setColor(new Color(0xD9483C));
      g.fill(disc(KEYS + game.spinX * 12.0, SPIN_Y - game.spinY * 12.0, 4.5));
      g.setComposite(full);
      if (game.lesson != null) {
         this.coach(g, os, game);
      }

      if (live) {
         this.hits.add(KEYS - 36.0F, SPIN_Y - 36.0F, 72.0F, 72.0F, () -> this.spinOpen = true);
      }

      this.note(g, KEYS - 1.0F, 192.0F, OssConfig.get().poolMusic() > 0);
      this.hits.add(KEYS - 36.0F, 156.0F, 72.0F, 72.0F, OssConfig.get()::switchPoolMusic);
      os.corners(g, this.hits, KEYS, 272.0F, INK);
      this.chevron(g, KEYS, 106.0F);
      this.hits.add(KEYS - 36.0F, 70.0F, 72.0F, 72.0F, this::goBack);
      if (game.phase == Game.Phase.OVER || pool.friendLeft() || game.lesson != null) {
         return;
      }

      double age = game.clock - game.saidAt;
      if (pool.starting()) {
         this.words(g, os, "Setting up the table", "", 1.0F);
      } else if (pool.friendAway()) {
         this.words(g, os, "Waiting for " + game.friend, "Their phone is not answering", 1.0F);
      } else if (age < 1.9) {
         this.words(g, os, game.said, game.saidMore, (float)Math.max(0.0, Math.min(1.0, Math.min(age / 0.16, (1.9 - age) / 0.35))));
      } else if (!this.learned && live && !this.spinOpen && this.drag == Drag.NONE) {
         Ui.center(g, os.fonts.semibold(23.0F), new Color(255, 255, 255, 235), "Drag to aim", MID, 262.0F);
         Ui.center(g, os.fonts.regular(18.0F), new Color(255, 255, 255, 215), "Pull the bar on the left, let go to shoot", MID, 290.0F);
      }
   }

   /** Alone against the clock: what is still on the table, the time, and the best one so far. */
   private void race(Graphics2D g, PhoneOS os, Game game) {
      int i = 0;
      for (Ball b : game.balls()) {
         if (b.n != 0 && !b.out) {
            this.look.small(g, b.n, 164.0F + i++ * 22.0F, 30.5, 9.5);
         }
      }

      Ui.center(g, os.fonts.bold(27.0F), game.broken ? GOLD : INK, clock(game.elapsed), MID + 8.0F, 40.0F);
      int best = OssConfig.get().poolBest(game.level);
      Ui.right(g, os.fonts.semibold(19.0F), FAINT, best > 0 ? "Best " + clock(best / 10.0) : "No best time yet", PhoneOS.LW - 158.0F, 37.0F);
   }

   /** What is left of the turn, under the name of the one whose turn it is. */
   private void time(Graphics2D g, PhoneOS os, Game game) {
      boolean own = game.turn == game.me;
      float w = Math.abs(this.ends[own ? 0 : 1] - (own ? 154.0F : PhoneOS.LW - 154.0F));
      float x = own ? 154.0F : PhoneOS.LW - 154.0F - w;
      float part = (float)Math.max(0.0, Math.min(1.0, game.left / Game.LIMIT));
      Color c = game.left < 5.0 ? new Color(0xFF5A4A) : game.left < 10.0 ? new Color(0xFFB347) : new Color(0x8FD3A8);
      g.setColor(new Color(255, 255, 255, 46));
      g.fill(Ui.round(x, 44.0F, w, 3.5F, 3.5F));
      g.setColor(c);
      g.fill(Ui.round(own ? x : x + w * (1.0F - part), 44.0F, w * part, 3.5F, 3.5F));
      String s = String.valueOf((int)Math.ceil(game.left));
      if (own) {
         Ui.center(g, os.fonts.semibold(18.0F), c, s, this.ends[0] + 16.0F, 37.0F);
      } else {
         Ui.center(g, os.fonts.semibold(18.0F), c, s, this.ends[1] - 16.0F, 37.0F);
      }
   }

   /** Said once, over the middle of the table. */
   private void words(Graphics2D g, PhoneOS os, String a, String b, float alpha) {
      boolean two = !b.isEmpty();
      AffineTransform at = g.getTransform();
      double k = 1.0 + 0.3 * Math.exp(-Math.max(0.0, pool().game() == null ? 1.0 : pool().game().clock - pool().game().saidAt) * 13.0);
      g.translate(MID, 270.0);
      g.scale(k, k);
      g.translate(-MID, -270.0);
      Font big = os.fonts.thaiBold(40.0F);
      for (int i = 0; i < 2; i++) {
         Color c = i == 0 ? new Color(0, 0, 0, (int)(110 * alpha)) : new Color(255, 255, 255, (int)(255 * alpha));
         float d = i == 0 ? 2.5F : 0.0F;
         Ui.center(g, big, c, a, MID, (two ? 262.0F : 275.0F) + d);
         if (two) {
            Ui.center(g, os.fonts.regular(20.0F), c, b, MID, 295.0F + d * 0.6F);
         }
      }

      g.setTransform(at);
   }

   private void spin(Graphics2D g, PhoneOS os, Game game) {
      this.shade(g, 165);
      float y = PhoneOS.LH / 2.0F;
      g.setColor(new Color(0xF5F2E9));
      g.fill(disc(MID, y, 120.0));
      g.setColor(new Color(0, 0, 0, 34));
      g.setStroke(new BasicStroke(2.0F));
      g.draw(disc(MID, y, FACE));
      g.draw(new Line2D.Float(MID - FACE, y, MID + FACE, y));
      g.draw(new Line2D.Float(MID, y - FACE, MID, y + FACE));
      g.setColor(new Color(0xD9483C));
      g.fill(disc(MID + game.spinX * FACE, y - game.spinY * FACE, 15.0));
      Ui.center(g, os.fonts.semibold(20.0F), new Color(255, 255, 255, 220), "Where the cue hits", MID, 104.0F);
   }

   private void over(Graphics2D g, PhoneOS os, Game game, Pool pool) {
      if (game.mode.solo()) {
         boolean best = this.bestWas == 0 || (int)(game.elapsed * 10.0) < this.bestWas;
         this.sheet(g, os, "Cleared in " + clock(game.elapsed), best ? "Your best time!" : "Best " + clock(this.bestWas / 10.0), 60.0F);
      } else {
         int[] n = game.mode.points() ? game.score : game.wins;
         this.sheet(g, os, game.winner == game.me ? "You win" : Lang.f("{} wins", game.name(game.winner)), n[game.me] + " : " + n[1 - game.me], 66.0F);
      }

      int again = pool.again();
      if (!game.bot() && again == 1) {
         Ui.center(g, os.fonts.regular(21.0F), INK, "Waiting for " + game.friend, MID, 311.0F);
      } else {
         this.button(g, os, "Play again", 270.0F, true, pool::playAgain);
      }

      this.button(g, os, "Done", 354.0F, false, this::goBack);
      if (!game.bot() && again == 2) {
         Ui.center(g, os.fonts.regular(18.0F), GOLD, Lang.f("{} wants to play again", game.friend), MID, 452.0F);
      }
   }

   // ------------------------------------------------------------ questions

   private void questions(Graphics2D g, PhoneOS os, Pool pool) {
      String asker = pool.askerName();
      if (asker != null) {
         this.sheet(g, os, Lang.f("{} wants to play", asker), pool.askerMode().label, 48.0F);
         this.button(g, os, "Play", 270.0F, true, () -> {
            this.leaving = false;
            this.spinOpen = false;
            pool.answer(true);
            this.page = Page.GAME;
         });
         this.button(g, os, "Not now", 354.0F, false, () -> pool.answer(false));
         return;
      }

      String asked = pool.askingName();
      if (asked != null) {
         this.sheet(g, os, asked, pool.askingNote(), 52.0F);
         this.button(g, os, pool.askingOver() ? "OK" : "Cancel", 290.0F, pool.askingOver(), pool::stopAsking);
      }
   }

   private void shade(Graphics2D g, int alpha) {
      g.setColor(new Color(8, 6, 7, alpha));
      g.fill(new java.awt.geom.Rectangle2D.Float(-1.0F, -1.0F, PhoneOS.LW + 2.0F, PhoneOS.LH + 2.0F));
   }

   private void sheet(Graphics2D g, PhoneOS os, String title, String more, float size) {
      this.hits.clear();
      this.sheetSeen = true;
      if (!title.equals(this.sheetWas)) {
         this.sheetWas = title;
         this.sheetAt = System.nanoTime();
         this.wake(0.5);
      }

      float in = Fx.out(Fx.since(this.sheetAt) / 0.35);
      this.rise = 46.0F * (1.0F - in);
      this.shade(g, Math.round(205.0F * in));
      Font f = os.fonts.thaiBold(size);
      Ui.center(g, f, INK, Ui.fit(g, f, title, 900.0F), MID, (more == null ? 206.0F : 182.0F) - this.rise);
      if (more != null) {
         Ui.center(g, os.fonts.semibold(26.0F), GOLD, more, MID, 230.0F - this.rise);
      }
   }

   private void button(Graphics2D g, PhoneOS os, String text, float y, boolean filled, Runnable action) {
      if (filled) {
         g.setColor(INK);
         g.fill(Ui.round(MID - 150.0F, y + this.rise, 300.0F, 66.0F, 22.0F));
      }

      Ui.center(g, os.fonts.semibold(23.0F), filled ? new Color(0x17110F) : INK, text, MID, y + 41.0F + this.rise);
      this.hits.add(MID - 150.0F, y, 300.0F, 66.0F, action);
   }

   // ------------------------------------------------------------ input

   /** Of the screen turned sideways, whichever way it is shown. */
   private float sideX(float x, float y) {
      return this.turned ? x - this.offX : PhoneOS.H - y;
   }

   private float sideY(float x, float y) {
      return this.turned ? y - this.offY : x;
   }

   private static double tableX(float y) {
      return (y - Look.TOP) / Look.K;
   }

   private static double tableY(float x) {
      return Table.H - (x - Look.SIDE) / Look.K;
   }

   @Override
   public boolean press(float px, float py, PhoneOS os) {
      if (this.loading.on()) {
         return false;
      }

      this.turned = os.sideways();
      float x = this.sideX(px, py);
      float y = this.sideY(px, py);
      this.pressX = this.lastX = x;
      this.pressY = this.lastY = y;
      this.moved = 0.0F;
      this.pulled = false;
      this.drag = Drag.NONE;
      Pool pool = pool();
      synchronized (pool) {
         Game game = pool.game();
         boolean asked = pool.askerName() != null || pool.askingName() != null;
         boolean live = this.page == Page.GAME && game != null && game.mine() && !asked && !this.leaving && !pool.friendLeft();
         if (live && this.spinOpen) {
            if (Math.hypot(x - MID, y - PhoneOS.LH / 2.0F) < 122.0) {
               this.drag = Drag.SPIN;
               this.spinTo(game, x, y);
            } else {
               this.spinOpen = false;
               this.hits.bump();
            }

            return true;
         }

         if (!asked && this.onBar(x, y)) {
            this.drag = Drag.MUSIC;
            this.loud(x, false);
            return true;
         }

         if (this.page == Page.FRIENDS && !asked && y > LIST - 14.0F) {
            // A tap asks, a pull moves the list.
            this.drag = Drag.LIST;
            return true;
         }

         if (this.page == Page.HOME && !asked) {
            // A tap does something, a pull turns the page.
            this.drag = Drag.PAGE;
            this.placeFrom = this.place;
            return true;
         }

         if (this.hits.press(x, y) || !live) {
            return true;
         }

         double tx = tableX(y);
         double ty = tableY(x);
         Ball white = game.balls().get(0);
         if (x < GROOVE_END) {
            this.drag = Drag.POWER;
         } else if (game.hand && Math.hypot(tx - white.x, ty - white.y) < 34.0) {
            this.drag = Drag.PLACE;
         } else if (tx > -36.0 && tx < Table.W + 36.0 && ty > -36.0 && ty < Table.H + 36.0) {
            this.drag = Drag.AIM;
            this.lastAngle = Math.atan2(ty - white.y, tx - white.x);
         }
      }

      return true;
   }

   private void spinTo(Game game, float x, float y) {
      double a = (x - MID) / FACE;
      double b = (PhoneOS.LH / 2.0F - y) / FACE;
      double l = Math.max(1.0, Math.hypot(a, b));
      game.spinX = a / l;
      game.spinY = b / l;
   }

   @Override
   public void drag(float px, float py, PhoneOS os) {
      float x = this.sideX(px, py);
      float y = this.sideY(px, py);
      this.moved += Math.hypot(x - this.lastX, y - this.lastY);
      this.pulled |= Math.hypot(x - this.pressX, y - this.pressY) >= PULL;
      if (this.drag == Drag.LIST && this.pulled) {
         this.scroll = Math.max(0.0F, Math.min(this.scrollMax, this.scroll - (y - this.lastY)));
      }

      if (this.drag == Drag.PAGE) {
         if (this.pulled) {
            float to = this.placeFrom - (x - this.pressX) / PhoneOS.LW;
            this.place = Math.max(-0.12F, Math.min(MODES.length - 0.88F, to));
            this.wake(0.2);
         }

         this.lastX = x;
         this.lastY = y;
         return;
      }

      this.lastX = x;
      this.lastY = y;
      if (this.drag == Drag.MUSIC) {
         this.loud(x, false);
         return;
      }

      Pool pool = pool();
      synchronized (pool) {
         Game game = pool.game();
         if (game == null || !game.mine()) {
            return;
         }

         double tx = tableX(y);
         double ty = tableY(x);
         Ball white = game.balls().get(0);
         switch (this.drag) {
            case SPIN -> this.spinTo(game, x, y);
            case POWER -> game.power = Math.max(0.0, Math.min(1.0, (y - this.pressY) / 250.0));
            case PLACE -> game.place(tx, ty);
            case AIM -> {
               // The cue turns by as much as the finger goes around the ball: far away it is slow and exact.
               double a = Math.atan2(ty - white.y, tx - white.x);
               if (this.moved > 5.0F) {
                  game.aim += Math.IEEEremainder(a - this.lastAngle, Math.PI * 2.0);
               }

               this.lastAngle = a;
            }
            default -> {
            }
         }
      }
   }

   @Override
   public void release(float px, float py, PhoneOS os) {
      Drag d = this.drag;
      this.drag = Drag.NONE;
      if (d == Drag.MUSIC) {
         this.loud(this.lastX, true);
         return;
      }

      if (d == Drag.PAGE && this.pulled) {
         float by = this.pressX - this.lastX;
         this.turn(this.at + (by > 60.0F ? 1 : by < -60.0F ? -1 : 0));
         this.hits.bump();
         return;
      }

      if (d == Drag.LIST || d == Drag.PAGE) {
         if (!this.pulled && px > -900.0F) {
            this.hits.press(this.pressX, this.pressY);
         }

         this.hits.bump();
         return;
      }

      Pool pool = pool();
      synchronized (pool) {
         Game game = pool.game();
         if (game == null || !game.mine()) {
            return;
         }

         if (d == Drag.POWER) {
            if (game.power > 0.03 && (game.lesson == null || game.lesson.mayShoot())) {
               this.learned = true;
               this.spinOpen = false;
               pool.shoot();
            } else {
               game.power = 0.0;
            }
         } else if (d == Drag.PLACE && this.moved > 3.0F && game.broken) {
            game.aimAtNearest();
         } else if (d == Drag.AIM && this.moved <= 5.0F) {
            game.aim = this.lastAngle;
         }
      }
   }

   @Override
   public void scroll(float x, float y, double amount, PhoneOS os) {
      Pool pool = pool();
      synchronized (pool) {
         Game game = pool.game();
         if (this.page == Page.HOME && System.nanoTime() - this.scrolledAt > 350_000_000L) {
            this.scrolledAt = System.nanoTime();
            this.turn(this.at + (amount < 0.0 ? 1 : -1));
         } else if (this.page == Page.FRIENDS) {
            this.scroll = Math.max(0.0F, Math.min(this.scrollMax, this.scroll - (float)amount * 40.0F));
         } else if (this.page == Page.GAME && game != null && game.mine() && this.drag == Drag.NONE) {
            game.aim += Math.signum(amount) * 0.0035;
         }
      }
   }
}
