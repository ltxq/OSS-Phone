package dev.ossphone.os.apps;

import dev.ossphone.os.Lang;
import dev.ossphone.chess.Board;
import dev.ossphone.chess.Chess;
import dev.ossphone.chess.Match;
import dev.ossphone.chess.Pieces;
import dev.ossphone.comms.Comms;
import dev.ossphone.comms.CommsStore;
import dev.ossphone.os.Device;
import dev.ossphone.os.Fx;
import dev.ossphone.os.Hits;
import dev.ossphone.os.PhoneApp;
import dev.ossphone.os.Loading;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import dev.ossphone.os.Wood;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.geom.AffineTransform;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Rectangle2D;
import java.util.List;
import java.util.UUID;

/** Chess against the bot or a friend. */
public final class ChessApp implements PhoneApp {
   private static final Color FAINT = new Color(255, 255, 255, 140);
   private static final Color GOLD = new Color(0xF2CF8D);
   private static final String[] LEVELS = {"Easy", "Normal", "Hard"};
   private static final String[] SIDES = {"White", "Black", "Random"};
   private static final float LEFT = 40.0F;
   private static final float SQ = 58.0F;
   private static final float BX = 24.0F;
   private static final float BY = 252.0F;
   private static final float LIST = 190.0F;
   private static final float ROW = 66.0F;
   private static final long SLIDE = 240_000_000L;

   private enum Page { HOME, FRIENDS, GAME }

   private final Hits hits = new Hits();
   private Pieces pieces = new Pieces();
   private Page page = Page.HOME;
   private int level = 1;
   private int side;
   private boolean leaving;
   private boolean givingUp;
   private float scroll;
   private float scrollMax;
   /** The square whose piece is chosen, and the one a pawn wants to become something on. */
   private int chosen = -1;
   private int crowning = -1;
   private int count = -1;
   // The finger.
   private boolean dragging;
   private boolean list;
   private boolean wasChosen;
   private float pressX;
   private float pressY;
   private float x;
   private float y;
   private float moved;
   // What moves besides the pieces.
   private final Fx fx = new Fx();
   private long awakeUntil;
   private long pageAt;
   private Page shown;
   private Match laid;
   private long laidAt;
   private Match.End endWas = Match.End.NONE;
   private long endAt;
   private int chosenWas = -1;
   private long chosenAt;
   private String sheetWas;
   private boolean sheetSeen;
   private long sheetAt;

   /** Draws on for so long. */
   private void wake(double seconds) {
      this.awakeUntil = Math.max(this.awakeUntil, System.nanoTime() + (long)(seconds * 1.0E9));
   }

   /** Something happened on the board: {@code before} moves had been made when it was last drawn. */
   private void effects(Match m, int before) {
      if (this.laid != m || before > 0 && m.count() == 0) {
         // A new game: the pieces are put up.
         this.laid = m;
         this.laidAt = m.count() == 0 ? System.nanoTime() : 0L;
         this.endWas = m.end();
         this.endAt = 0L;
         this.fx.clear();
         this.wake(1.2);
      }

      if (before >= 0 && m.count() == before + 1 && m.last() >= 0) {
         double wait = m.movedAt() == 0L ? 0.0 : SLIDE / 1.0E9 * 0.8;
         int to = Board.to(m.last());
         float cx = left(m, to) + SQ * 0.5F;
         float cy = top(m, to) + SQ * 0.5F;
         if (m.lastTaken() != 0) {
            int at = m.wasPassing() ? Board.from(m.last()) / 8 * 8 + to % 8 : to;
            boolean white = m.lastTaken() > 0;
            float ax = left(m, at) + SQ * 0.5F;
            float ay = top(m, at) + SQ * 0.5F;
            Color[] wood = white ? new Color[]{new Color(0xF6EBD4), new Color(0xE2CDA4), new Color(0xC9AE80)} : new Color[]{new Color(0x3B2F2B), new Color(0x5A463C), new Color(0x7A6152)};
            this.fx.chips(wait, ax, ay, 12 + Math.min(4, Math.abs(m.lastTaken())) * 3, 150.0, 11.0, wood);
            this.fx.ring(wait, ax, ay, 14.0, 52.0, 0.4, new Color(255, 236, 190));
         } else {
            this.fx.ring(wait, cx, cy + 14.0F, 12.0, 32.0, 0.3, new Color(255, 255, 255, 120));
         }

         if (Board.becomes(m.last()) != 0) {
            this.fx.sparks(wait, cx, cy, 30, 230.0, 5.0, GOLD, Color.WHITE);
         }

         if (m.board().check()) {
            int k = m.board().kingSquare(m.board().whiteToMove());
            this.fx.ring(wait, left(m, k) + SQ * 0.5F, top(m, k) + SQ * 0.5F, 20.0, 74.0, 0.6, new Color(0xFF4A3A));
            this.fx.ring(wait + 0.14, left(m, k) + SQ * 0.5F, top(m, k) + SQ * 0.5F, 20.0, 74.0, 0.6, new Color(0xFF4A3A));
         }
      }

      if (m.end() != this.endWas) {
         this.endWas = m.end();
         this.endAt = m.end() == Match.End.NONE ? 0L : System.nanoTime();
         this.wake(2.0);
         if (m.end() == Match.End.WON) {
            this.fx.paper(PhoneOS.W, PhoneOS.H);
         }
      }

      if (this.chosen != this.chosenWas) {
         this.chosenWas = this.chosen;
         this.chosenAt = System.nanoTime();
         this.wake(0.4);
      }
   }

   private static Chess chess() {
      return Comms.get().chess();
   }

   // ------------------------------------------------------------ life

   @Override
   public boolean darkStatusBar() {
      return true;
   }

   @Override
   public void opened(PhoneOS os) {
      chess().listen(ChessApp::hear);
      if (chess().match() != null && !chess().match().bot()) {
         this.page = Page.GAME;
      }
   }

   @Override
   public boolean quit(PhoneOS os) {
      if (chess().askingName() != null) {
         chess().stopAsking();
      }

      if (chess().match() != null) {
         chess().leave();
      }

      return true;
   }

   @Override
   public void closed() {
      this.letGo();
   }

   private void letGo() {
      this.dragging = false;
      this.chosen = -1;
      this.crowning = -1;
   }

   @Override
   public boolean back(PhoneOS os) {
      if (chess().askerName() != null) {
         chess().answer(false);
      } else if (chess().askingName() != null) {
         chess().stopAsking();
      } else if (this.crowning >= 0) {
         this.letGo();
      } else if (this.leaving || this.givingUp) {
         this.leaving = this.givingUp = false;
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

   /** Off the board: a friend is asked about first, a game with the bot can be gone on with. */
   private void goBack() {
      Match m = chess().match();
      this.letGo();
      if (m != null && !m.bot() && m.end() == Match.End.NONE && !chess().friendLeft()) {
         this.leaving = true;
      } else {
         if (m != null && (!m.bot() || m.end() != Match.End.NONE)) {
            chess().leave();
         }

         this.page = Page.HOME;
      }
   }

   @Override
   public int stateHash() {
      Match m = chess().match();
      boolean slides = m != null && System.nanoTime() - m.movedAt() < SLIDE + 60_000_000L;
      int h = 31 * (31 * chess().stateHash() + this.hits.revision()) + this.page.ordinal() * 7 + Math.round(this.scroll) * 131 + (this.leaving ? 2 : 0) + (this.givingUp ? 4 : 0);
      h = 31 * h + this.chosen + this.crowning * 67 + (this.dragging ? Math.round(this.x) * 997 + Math.round(this.y) : 0);
      // Check and thinking move slowly: a few pictures a second less will do.
      boolean calm = this.page == Page.GAME && m != null && m.end() == Match.End.NONE && (m.board().check() || !m.mine());
      h = 31 * h + (calm ? (int)(System.nanoTime() / 40_000_000L) : 0);
      slides |= this.fx.busy() || System.nanoTime() < this.awakeUntil;
      return 31 * h + (slides ? (int)(System.nanoTime() / 8_000_000L) : 0) + (Comms.get().net() == Comms.Net.ONLINE ? 1 : 0);
   }

   @Override
   public void rest() {
      if (chess().match() == null) {
         this.pieces = new Pieces();
         Pieces.rest();
         this.floor = null;
         synchronized (this.boards) {
            if (!this.carving) {
               this.boards[0] = this.boards[1] = null;
            }
         }

         this.loading = new Loading();
      }
   }

   private static void hear(Chess.Sound s) {
      switch (s) {
         case MOVE -> Device.get().sound("block.wood.place", 0.6F, 1.4F);
         case TAKE -> Device.get().sound("block.wood.break", 0.6F, 1.3F);
         case CHECK -> Device.get().sound("block.note_block.bell", 0.6F, 1.0F);
         case WIN -> Device.get().sound("entity.player.levelup", 0.6F, 1.2F);
         case LOSE -> Device.get().sound("block.note_block.bass", 0.7F, 0.6F);
         case DRAW -> Device.get().sound("block.note_block.bell", 0.6F, 0.7F);
      }
   }

   // ------------------------------------------------------------ picture

   @Override
   public void render(Graphics2D g, float mx, float my, PhoneOS os) {
      Chess chess = chess();
      synchronized (chess) {
         this.hits.clear();
         Match m = chess.match();
         if (m == null && this.page == Page.GAME) {
            this.page = Page.HOME;
         } else if (m != null && !m.bot()) {
            // Begins on both phones when the friend says yes.
            this.page = Page.GAME;
         }

         if (this.page != this.shown) {
            this.shown = this.page;
            this.pageAt = System.nanoTime();
            this.wake(1.0);
         }

         if (this.loading.on()) {
            Pieces.prepare();
            this.prepare(g, os);
            int boards;
            synchronized (this.boards) {
               boards = (this.boards[0] == null ? 0 : 1) + (this.boards[1] == null ? 0 : 1);
            }

            if (this.loading.show(g, os, PhoneOS.W, PhoneOS.H, "Chess", new Color(0x4A3A34), new Color(0x120F16), Pieces.part() * 0.85 + boards * 0.075)) {
               this.pageAt = System.nanoTime();
               this.wake(1.0);
               return;
            }
         }

         int before = this.count;
         this.sheetSeen = false;
         if (m == null || m.count() != this.count) {
            // Something moved: what was being chosen may not be there any more.
            this.count = m == null ? -1 : m.count();
            this.letGo();
         }

         if (this.page != Page.HOME) {
            dark(g);
         }

         switch (this.page) {
            case HOME -> this.home(g, os, chess);
            case FRIENDS -> this.friends(g, os);
            case GAME -> {
               this.effects(m, before);
               this.game(g, os, chess, m);
               this.fx.draw(g, os.fonts.bold(24.0F));
            }
         }

         this.questions(g, os, chess);
         if (!this.sheetSeen) {
            this.sheetWas = null;
         }
      }
   }

   private static void dark(Graphics2D g) {
      Ui.fade(g, 0, PhoneOS.H, new Color(0x2A2430), new Color(0x120F16));
   }

   /** What stands still behind the menu, made once in the size it is needed in. */
   private BufferedImage floor;

   private void floor(Graphics2D g) {
      AffineTransform t = g.getTransform();
      double k = t.getScaleX();
      if (t.getShearX() != 0.0 || k <= 0.0 || k != t.getScaleY()) {
         this.paintFloor(g);
         return;
      }

      int w = (int)Math.ceil(PhoneOS.W * k);
      int h = (int)Math.ceil(PhoneOS.H * k);
      if (this.floor == null || this.floor.getWidth() != w || this.floor.getHeight() != h) {
         this.floor = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
         Graphics2D own = this.floor.createGraphics();
         own.setRenderingHints(g.getRenderingHints());
         own.scale(k, k);
         this.paintFloor(own);
         own.dispose();
      }

      g.setTransform(AffineTransform.getTranslateInstance(Math.round(t.getTranslateX()), Math.round(t.getTranslateY())));
      g.drawImage(this.floor, 0, 0, null);
      g.setTransform(t);
   }

   private void paintFloor(Graphics2D g) {
      dark(g);
      // A board that runs away from the player, with two pieces on it.
      Shape clip = g.getClip();
      float top = 700.0F;
      g.clip(new Rectangle2D.Float(0.0F, top, PhoneOS.W, PhoneOS.H));
      for (int r = 0; r < 5; r++) {
         float y0 = top + (float)Math.pow(r / 5.0, 1.5) * 400.0F;
         float y1 = top + (float)Math.pow((r + 1) / 5.0, 1.5) * 400.0F;
         for (int c = -5; c < 5; c++) {
            java.awt.geom.Path2D.Float p = new java.awt.geom.Path2D.Float();
            float a = 64.0F + (y0 - top) * 0.22F;
            float b = 64.0F + (y1 - top) * 0.22F;
            p.moveTo(256.0F + c * a, y0);
            p.lineTo(256.0F + (c + 1) * a, y0);
            p.lineTo(256.0F + (c + 1) * b, y1);
            p.lineTo(256.0F + c * b, y1);
            p.closePath();
            g.setColor((r + c & 1) == 0 ? new Color(0x8B6A4D) : new Color(0x4A3629));
            g.fill(p);
         }
      }

      g.setPaint(new GradientPaint(0.0F, top, new Color(0x201B25), 0.0F, top + 170.0F, new Color(32, 27, 37, 0)));
      g.fillRect(0, (int)top, PhoneOS.W, 172);
      g.setClip(clip);
      g.setPaint(new RadialGradientPaint(330.0F, 900.0F, 260.0F, new float[]{0.0F, 1.0F}, new Color[]{new Color(255, 214, 150, 60), new Color(255, 214, 150, 0)}));
      g.fillRect(0, 600, PhoneOS.W, PhoneOS.H - 600);
   }

   private void home(Graphics2D g, PhoneOS os, Chess chess) {
      Pieces.prepare();
      this.prepare(g, os);
      this.floor(g);
      // They come up from below.
      double t = Fx.since(this.pageAt);
      double in = Fx.over(t / 0.7);
      double in2 = Fx.over((t - 0.12) / 0.7);
      this.pieces.draw(g, -Board.QUEEN, 300.0, 690.0 + (1.0 - in2) * 260.0, 220.0);
      this.pieces.draw(g, Board.KNIGHT, 80.0, 728.0 + (1.0 - in) * 300.0, 270.0);

      Ui.text(g, os.fonts.bold(76.0F), Color.WHITE, "Chess", LEFT - 3.0F, 190.0F);
      this.line(g, os, 290.0F, "Play the bot", () -> {
         chess.playBot(this.level, this.side == 0 || this.side == 2 && Math.random() < 0.5);
         this.page = Page.GAME;
      });
      this.options(g, os, 332.0F, LEVELS, this.level, i -> this.level = i);
      this.options(g, os, 372.0F, SIDES, this.side, i -> this.side = i);
      this.line(g, os, 456.0F, "Play a friend", () -> {
         this.page = Page.FRIENDS;
         this.scroll = 0.0F;
      });
      Ui.text(g, os.fonts.regular(18.0F), FAINT, "Someone from your contacts", LEFT, 488.0F);
      if (chess.match() != null) {
         this.line(g, os, 566.0F, "Go on", () -> this.page = Page.GAME);
      }
   }

   private void options(Graphics2D g, PhoneOS os, float y, String[] names, int on, java.util.function.IntConsumer pick) {
      float x = LEFT;
      for (int i = 0; i < names.length; i++) {
         Font f = i == on ? os.fonts.semibold(20.0F) : os.fonts.regular(20.0F);
         float w = Ui.width(g, f, names[i]);
         Ui.text(g, f, i == on ? GOLD : FAINT, names[i], x, y);
         int which = i;
         this.hits.add(x - 12.0F, y - 25.0F, w + 24.0F, 38.0F, () -> pick.accept(which));
         x += w + 28.0F;
      }
   }

   private void line(Graphics2D g, PhoneOS os, float y, String text, Runnable action) {
      // The lines come in from the left, one after the other.
      float in = Fx.out((Fx.since(this.pageAt) - y * 0.0005) / 0.4);
      Ui.text(g, os.fonts.semibold(31.0F), new Color(255, 255, 255, Math.round(255.0F * in)), text, LEFT - 70.0F * (1.0F - in), y);
      this.hits.add(LEFT - 18.0F, y - 40.0F, 380.0F, 54.0F, action);
   }

   private void chevron(Graphics2D g, float y, Runnable action) {
      g.setColor(new Color(244, 239, 230, 200));
      g.setStroke(new BasicStroke(3.4F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.draw(new Line2D.Float(36.0F, y - 11.0F, 25.0F, y));
      g.draw(new Line2D.Float(25.0F, y, 36.0F, y + 11.0F));
      this.hits.add(0.0F, y - 34.0F, 76.0F, 68.0F, action);
   }

   private void friends(Graphics2D g, PhoneOS os) {
      this.chevron(g, 118.0F, () -> this.page = Page.HOME);
      Ui.text(g, os.fonts.bold(34.0F), Color.WHITE, "Play a friend", 56.0F, 130.0F);
      Comms comms = Comms.get();
      CommsStore store = comms.store();
      List<CommsStore.Contact> all = store == null ? List.of() : store.friends();
      if (all.isEmpty()) {
         Ui.text(g, os.fonts.regular(20.0F), FAINT, "Friends you add in Contacts or Air", LEFT, 210.0F);
         Ui.text(g, os.fonts.regular(20.0F), FAINT, "show here.", LEFT, 238.0F);
         return;
      }

      if (comms.net() != Comms.Net.ONLINE) {
         Ui.text(g, os.fonts.regular(18.0F), GOLD, "This phone is offline", 57.0F, 160.0F);
      }

      Shape clip = g.getClip();
      g.clip(new Rectangle2D.Float(0.0F, LIST - 10.0F, PhoneOS.W, PhoneOS.H));
      this.scrollMax = Math.max(0.0F, all.size() * ROW - (PhoneOS.HOME_BAR_ZONE - LIST));
      this.scroll = Math.max(0.0F, Math.min(this.scrollMax, this.scroll));
      float y = LIST - this.scroll;
      for (CommsStore.Contact c : all) {
         UUID id = UUID.fromString(c.uuid);
         Font f = os.fonts.thai(24.0F);
         Ui.text(g, f, Color.WHITE, Ui.fit(g, f, c.name, 320.0F), LEFT, y + 40.0F);
         if (comms.verified(id)) {
            Ui.right(g, os.fonts.regular(18.0F), new Color(0x7FE0A0), "Online", PhoneOS.W - LEFT, y + 39.0F);
         }

         g.setColor(new Color(255, 255, 255, 30));
         g.fill(new Rectangle2D.Float(LEFT, y + ROW - 1.0F, PhoneOS.W - LEFT * 2.0F, 1.0F));
         if (y > LIST - ROW && y < PhoneOS.H) {
            this.hits.add(0.0F, Math.max(LIST - 10.0F, y), PhoneOS.W, ROW, () -> chess().ask(id));
         }

         y += ROW;
      }

      g.setClip(clip);
   }

   // ------------------------------------------------------------ the board

   private static float left(Match m, int sq) {
      return BX + (m.white ? sq % 8 : 7 - sq % 8) * SQ;
   }

   private static float top(Match m, int sq) {
      return BY + (m.white ? 7 - sq / 8 : sq / 8) * SQ;
   }

   private static int square(Match m, float x, float y) {
      int c = (int)Math.floor((x - BX) / SQ);
      int r = (int)Math.floor((y - BY) / SQ);
      if (c < 0 || c > 7 || r < 0 || r > 7) {
         return -1;
      }

      return m.white ? (7 - r) * 8 + c : r * 8 + 7 - c;
   }

   /** The empty board as White sees it, and as Black. */
   private final BufferedImage[] boards = new BufferedImage[2];
   private boolean carving;
   private Loading loading = new Loading();

   /** The empty board: squares of maple and walnut in a frame that carries the letters and numbers. */
   private void wood(Graphics2D g, PhoneOS os, Match m) {
      AffineTransform t = g.getTransform();
      double s = Math.sqrt(Math.abs(t.getDeterminant()));
      float all = SQ * 8.0F;
      int w = (int)Math.round(PhoneOS.W * s);
      int h = (int)Math.round((all + 70.0F) * s);
      int side = m.white ? 0 : 1;
      BufferedImage img;
      synchronized (this.boards) {
         img = this.boards[side];
      }

      if (img == null || img.getWidth() != w) {
         img = empty(os, m.white, s, w, h);
         synchronized (this.boards) {
            this.boards[side] = img;
         }
      }

      g.drawImage(img, new AffineTransform(1.0 / s, 0.0, 0.0, 1.0 / s, 0.0, BY - 30.0F), null);
   }

   private static BufferedImage empty(PhoneOS os, boolean white, double s, int w, int h) {
      BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
      Graphics2D q = img.createGraphics();
      q.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      q.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      q.scale(s, s);
      q.translate(0.0, 30.0F - BY);
      carve(q, os, white, s);
      q.dispose();
      return img;
   }

   /** Makes both boards ahead of time, away from the screen, while the first page is shown. */
   private void prepare(Graphics2D g, PhoneOS os) {
      double s = Math.sqrt(Math.abs(g.getTransform().getDeterminant()));
      int w = (int)Math.round(PhoneOS.W * s);
      int h = (int)Math.round((SQ * 8.0F + 70.0F) * s);
      synchronized (this.boards) {
         if (this.carving || this.boards[0] != null && this.boards[0].getWidth() == w && this.boards[1] != null && this.boards[1].getWidth() == w) {
            return;
         }

         this.carving = true;
      }

      Thread t = new Thread(() -> {
         try {
            for (int i = 0; i < 2; i++) {
               BufferedImage img = empty(os, i == 0, s, w, h);
               synchronized (this.boards) {
                  this.boards[i] = img;
               }
            }
         } finally {
            synchronized (this.boards) {
               this.carving = false;
            }
         }
      }, "OSS Phone chess board");
      t.setDaemon(true);
      t.start();
   }

   private static void carve(Graphics2D g, PhoneOS os, boolean white, double s) {
      float all = SQ * 8.0F;
      float rim = 20.0F;
      for (int i = 12; i > 0; i--) {
         g.setColor(new Color(0, 0, 0, 16));
         g.fill(Ui.round(BX - rim - i * 0.4F, BY - rim + 6.0F - i * 0.5F, all + rim * 2.0F + i * 0.8F, all + rim * 2.0F + i, 12.0F + i));
      }

      java.awt.Shape clip = g.getClip();
      java.awt.Shape frame = Ui.round(BX - rim, BY - rim, all + rim * 2.0F, all + rim * 2.0F, 12.0F);
      int fw = (int)((all + rim * 2.0F) * s);
      Color d = new Color(0x2E180F);
      Color l = new Color(0x6B3D26);
      BufferedImage across = Wood.make(fw, fw, s, 31, d, l, false);
      BufferedImage along = Wood.make(fw, fw, s, 47, d, l, true);
      AffineTransform place = new AffineTransform(1.0 / s, 0.0, 0.0, 1.0 / s, BX - rim, BY - rim);
      g.clip(frame);
      g.drawImage(across, place, null);
      java.awt.geom.Path2D.Float sides = new java.awt.geom.Path2D.Float();
      sides.moveTo(BX - rim, BY - rim);
      sides.lineTo(BX + all + rim, BY + all + rim);
      sides.lineTo(BX + all + rim, BY - rim);
      sides.lineTo(BX - rim, BY + all + rim);
      sides.closePath();
      g.clip(sides);
      g.drawImage(along, place, null);
      g.setClip(clip);
      // Light on the edge towards the lamp, shadow on the other.
      g.setStroke(new BasicStroke(1.6F));
      g.setPaint(new GradientPaint(BX, BY - rim, new Color(255, 214, 160, 170), BX + 60.0F, BY + all + rim, new Color(0, 0, 0, 130)));
      g.draw(Ui.round(BX - rim + 1.0F, BY - rim + 1.0F, all + rim * 2.0F - 2.0F, all + rim * 2.0F - 2.0F, 11.0F));
      g.setColor(new Color(0x120906));
      g.fill(new Rectangle2D.Float(BX - 2.2F, BY - 2.2F, all + 4.4F, all + 4.4F));
      g.setColor(new Color(226, 180, 104, 210));
      g.setStroke(new BasicStroke(1.1F));
      g.draw(new Rectangle2D.Float(BX - 3.4F, BY - 3.4F, all + 6.8F, all + 6.8F));
      int side = (int)Math.ceil(SQ * s);
      BufferedImage maple = Wood.make(side * 4, side * 8, s * 1.3, 3, new Color(0xD2AE7C), new Color(0xF2DDB6), false);
      BufferedImage walnut = Wood.make(side * 4, side * 8, s * 1.3, 9, new Color(0x6A412A), new Color(0xA06C47), false);
      for (int r = 0; r < 8; r++) {
         for (int c = 0; c < 8; c++) {
            // Each square is another piece of the plank.
            BufferedImage from = (r + c) % 2 == 0 ? maple : walnut;
            BufferedImage tile = from.getSubimage((c * 3 + r) % 4 * side, (r * 5 + c) % 8 * side, side, side);
            float x = BX + c * SQ;
            float y = BY + r * SQ;
            g.drawImage(tile, new AffineTransform(SQ / side, 0.0, 0.0, SQ / side, x, y), null);
            g.setStroke(new BasicStroke(0.8F));
            g.setColor(new Color(0, 0, 0, 50));
            g.draw(new Rectangle2D.Float(x, y, SQ, SQ));
         }
      }

      // The lamp stands at the top left.
      g.setPaint(new RadialGradientPaint(BX + all * 0.32F, BY + all * 0.28F, all * 0.95F, new float[]{0.0F, 0.5F, 1.0F}, new Color[]{new Color(255, 240, 205, 56), new Color(255, 240, 205, 0), new Color(20, 8, 4, 105)}));
      g.fill(new Rectangle2D.Float(BX, BY, all, all));
      Font f = os.fonts.semibold(12.0F);
      Color ink = new Color(236, 200, 140, 215);
      for (int i = 0; i < 8; i++) {
         Ui.center(g, f, ink, String.valueOf(white ? 8 - i : i + 1), BX - 11.5F, BY + (i + 0.5F) * SQ + 4.5F);
         Ui.center(g, f, ink, String.valueOf((char)('a' + (white ? i : 7 - i))), BX + (i + 0.5F) * SQ, BY + all + 15.5F);
      }
   }

   /** A piece with its foot in the square; what is tall reaches over the square behind. */
   private void put(Graphics2D g, int piece, double x, double y, double size) {
      this.pieces.draw(g, piece, x - size * 0.13, y - size * 0.215, size * 1.26);
   }

   private void game(Graphics2D g, PhoneOS os, Chess chess, Match m) {
      Board b = m.board();
      this.chevron(g, 104.0F, this::goBack);
      this.player(g, os, m, false, 170.0F, m.bot() ? "Bot" : m.friend, m.bot() ? LEVELS[m.level] : chess.friendAway() ? "Away: waiting for them" : null);
      this.player(g, os, m, true, BY + SQ * 8.0F + 32.0F, "You", null);
      this.wood(g, os, m);
      int last = m.last();
      for (int sq = 0; sq < 64; sq++) {
         float x = left(m, sq);
         float y = top(m, sq);
         boolean dark = (sq / 8 + sq) % 2 == 0;
         if (last >= 0 && (sq == Board.from(last) || sq == Board.to(last))) {
            g.setColor(new Color(240, 200, 70, dark ? 110 : 130));
            g.fill(new Rectangle2D.Float(x, y, SQ, SQ));
         }

         if (sq == this.chosen) {
            g.setColor(new Color(110, 175, 90, 170));
            g.fill(new Rectangle2D.Float(x, y, SQ, SQ));
         }
      }

      if (b.check()) {
         int k = b.kingSquare(b.whiteToMove());
         float cx = left(m, k) + SQ * 0.5F;
         float cy = top(m, k) + SQ * 0.5F;
         float beat = m.end() == Match.End.NONE ? 0.62F + 0.12F * (float)Math.sin(System.nanoTime() / 1.0E9 % 1000.0 * 5.0) : 0.62F;
         g.setPaint(new RadialGradientPaint(cx, cy, SQ * beat, new float[]{0.0F, 0.45F, 1.0F}, new Color[]{new Color(235, 40, 30, 240), new Color(225, 40, 30, 180), new Color(225, 40, 30, 0)}));
         g.fill(new Rectangle2D.Float(left(m, k), top(m, k), SQ, SQ));
      }

      float t = Math.min(1.0F, (System.nanoTime() - m.movedAt()) / (float)SLIDE);
      float ease = t * t * (3.0F - 2.0F * t);
      int slides = last >= 0 && t < 1.0F ? Board.to(last) : -1;
      // The rook comes along when the king castles.
      int rook = slides >= 0 && Math.abs(b.piece(slides)) == Board.KING && Math.abs(Board.to(last) - Board.from(last)) == 2 ? (Board.from(last) + Board.to(last)) / 2 : -1;
      if (slides >= 0 && m.lastTaken() != 0 && b.piece(slides) != 0) {
         Composite c = g.getComposite();
         g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0.0F, Math.min(1.0F, (1.0F - ease) * 4.0F))));
         // Taken in passing: that pawn stood beside, not under.
         int at = m.wasPassing() ? Board.from(last) / 8 * 8 + slides % 8 : slides;
         this.put(g, m.lastTaken(), left(m, at), top(m, at), SQ);
         g.setComposite(c);
      }

      for (int i = 0; i < 64; i++) {
         // The far rows first.
         int sq = m.white ? 63 - i : i;
         int p = b.piece(sq);
         if (p != 0 && sq != slides && sq != rook && !(m.end() != Match.End.NONE && beaten(m, p)) && !(this.dragging && sq == this.chosen) && !(this.crowning >= 0 && sq == this.chosen)) {
            this.stand(g, m, sq, p);
         }
      }

      for (int sq = 0; sq < 64 && m.end() != Match.End.NONE; sq++) {
         // Last, for it falls over its neighbour.
         if (beaten(m, b.piece(sq)) && sq != slides) {
            this.stand(g, m, sq, b.piece(sq));
         }
      }

      if (rook >= 0) {
         int from = rook > Board.from(last) ? rook / 8 * 8 + 7 : rook / 8 * 8;
         this.slide(g, m, b.piece(rook), from, rook, ease);
      }

      if (slides >= 0) {
         this.slide(g, m, b.piece(slides), Board.from(last), slides, ease);
      }

      if (this.chosen >= 0 && this.crowning < 0) {
         for (int move : b.moves()) {
            if (Board.from(move) == this.chosen) {
               float cx = left(m, Board.to(move)) + SQ * 0.5F;
               float cy = top(m, Board.to(move)) + SQ * 0.5F;
               // The nearest squares first.
               int from = this.chosen;
               double steps = Math.hypot(Board.to(move) % 8 - from % 8, Board.to(move) / 8 - from / 8);
               float grown = Fx.over((Fx.since(this.chosenAt) - steps * 0.022) / 0.16);
               if (grown <= 0.0F) {
                  continue;
               }

               g.setColor(new Color(40, 90, 40, 120));
               if (b.takes(move) != 0) {
                  g.setStroke(new BasicStroke(5.0F));
                  g.draw(new Ellipse2D.Float(cx - 25.0F * grown, cy - 25.0F * grown, 50.0F * grown, 50.0F * grown));
               } else {
                  g.fill(new Ellipse2D.Float(cx - 9.0F * grown, cy - 9.0F * grown, 18.0F * grown, 18.0F * grown));
               }
            }
         }
      }

      if (this.dragging && this.chosen >= 0) {
         int over = square(m, this.x, this.y);
         if (over >= 0) {
            g.setStroke(new BasicStroke(4.0F));
            g.setColor(new Color(255, 255, 255, 200));
            g.draw(new Rectangle2D.Float(left(m, over) + 2.0F, top(m, over) + 2.0F, SQ - 4.0F, SQ - 4.0F));
         }

         this.put(g, b.piece(this.chosen), this.x - SQ * 0.68F, this.y - SQ * 0.95F, SQ * 1.36F);
      }

      this.below(g, os, chess, m);
      if (this.crowning >= 0) {
         this.crown(g, m);
      }
   }

   private void slide(Graphics2D g, Match m, int piece, int from, int to, float ease) {
      float x = left(m, from) + (left(m, to) - left(m, from)) * ease;
      float y = top(m, from) + (top(m, to) - top(m, from)) * ease;
      // Lifted off the board on the way; its shadow stays below.
      float up = (float)Math.sin(Math.PI * ease);
      g.setColor(new Color(0, 0, 0, (int)(70.0F * up)));
      g.fill(new Ellipse2D.Float(x + 10.0F, y + SQ - 17.0F, SQ - 20.0F, 13.0F));
      float size = SQ * (1.0F + 0.2F * up);
      this.put(g, piece, x - (size - SQ) * 0.5F, y - (size - SQ) * 0.5F - 15.0F * up, size);
   }

   private static boolean beaten(Match m, int p) {
      return Math.abs(p) == Board.KING && (m.end() == Match.End.WON ? p > 0 != m.white : m.end() == Match.End.LOST && p > 0 == m.white);
   }

   /** A piece on its square: put up at the start of a game, raised when chosen, and the beaten king falls over. */
   private void stand(Graphics2D g, Match m, int sq, int p) {
      float x = left(m, sq);
      float y = top(m, sq);
      double laid = Fx.since(this.laidAt);
      if (laid < 1.1) {
         int row = Math.round((y - BY) / SQ);
         float in = Fx.out((laid - Math.round((x - BX) / SQ) * 0.035 - (row < 4 ? row : 7 - row) * 0.09) / 0.38);
         if (in > 0.0F) {
            Composite c = g.getComposite();
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, in));
            this.put(g, p, x, y - 70.0F * (1.0F - in), SQ);
            g.setComposite(c);
         }

         return;
      }

      if (beaten(m, p)) {
         double t = Math.max(0.0, Math.min(1.0, (Fx.since(this.endAt) - 0.45) / 0.6));
         // Slowly at first; it bounces once.
         double fall = t < 0.75 ? (t / 0.75) * (t / 0.75) : 1.0 - Math.sin((t - 0.75) / 0.25 * Math.PI) * 0.09;
         java.awt.geom.AffineTransform at = g.getTransform();
         int side = x < BX + SQ * 7.0F ? 1 : -1;
         g.rotate(side * fall * Math.PI * 0.46, x + SQ * (side > 0 ? 0.72F : 0.28F), y + SQ * 0.86F);
         this.put(g, p, x, y, SQ);
         g.setTransform(at);
         return;
      }

      float up = sq == this.chosen ? Fx.over(Fx.since(this.chosenAt) / 0.18) : 0.0F;
      if (up > 0.0F) {
         g.setColor(new Color(0, 0, 0, 60));
         g.fill(new Ellipse2D.Float(x + 11.0F, y + SQ - 15.0F, SQ - 22.0F, 11.0F));
      }

      float size = SQ * (1.0F + 0.1F * up);
      this.put(g, p, x - (size - SQ) * 0.5F, y - (size - SQ) * 0.5F - 6.0F * up, size);
   }

   /** Who plays, whose turn it is, and what they have taken. */
   private void player(Graphics2D g, PhoneOS os, Match m, boolean me, float y, String name, String more) {
      boolean white = me == m.white;
      boolean turn = m.end() == Match.End.NONE && m.board().whiteToMove() == white;
      g.setColor(turn ? new Color(242, 207, 141, 50) : new Color(255, 255, 255, 18));
      g.fill(Ui.round(BX, y, 46.0F, 46.0F, 13.0F));
      if (turn) {
         g.setColor(new Color(242, 207, 141, 200));
         g.setStroke(new BasicStroke(2.0F));
         g.draw(Ui.round(BX, y, 46.0F, 46.0F, 13.0F));
      }

      this.pieces.draw(g, white ? Board.KING : -Board.KING, BX - 1.0F, y + 0.0F, 48.0F);
      Font f = os.fonts.thaiBold(22.0F);
      String shown = Ui.fit(g, f, name, 170.0F);
      Ui.text(g, f, turn ? GOLD : Color.WHITE, shown, BX + 60.0F, y + (more == null ? 31.0F : 21.0F));
      if (more != null) {
         Ui.text(g, os.fonts.regular(15.0F), FAINT, more, BX + 60.0F, y + 42.0F);
      }

      List<Integer> taken = m.taken(!white);
      int lead = worth(taken) - worth(m.taken(white));
      float x = PhoneOS.W - BX;
      if (lead > 0) {
         Font lf = os.fonts.semibold(16.0F);
         Ui.right(g, lf, FAINT, "+" + lead, x, y + 30.0F);
         x -= Ui.width(g, lf, "+" + lead) + 6.0F;
      }

      float step = Math.min(15.0F, 190.0F / Math.max(1, taken.size()));
      for (int i = taken.size() - 1; i >= 0; i--) {
         x -= i == taken.size() - 1 ? 27.0F : step;
         this.pieces.draw(g, white ? -taken.get(i) : taken.get(i), x, y + 9.0F, 27.0F);
      }
   }

   private static int worth(List<Integer> pieces) {
      int[] worth = {0, 1, 3, 3, 5, 9, 0};
      return pieces.stream().mapToInt(p -> worth[p]).sum();
   }

   private void below(Graphics2D g, PhoneOS os, Chess chess, Match m) {
      float mid = PhoneOS.W * 0.5F;
      float y = 872.0F;
      if (chess.friendLeft()) {
         Ui.center(g, os.fonts.thaiBold(30.0F), Color.WHITE, Lang.f("{} left", m.friend), mid, y);
         this.button(g, os, "Done", mid - 90.0F, 920.0F, 180.0F, true, this::goBack);
      } else if (m.end() != Match.End.NONE) {
         String says = m.end() == Match.End.WON ? "You win" : m.end() == Match.End.LOST ? m.bot() ? "The bot wins" : Lang.f("{} wins", m.friend) : "A draw";
         float in = Fx.over(Fx.since(this.endAt) / 0.45);
         java.awt.geom.AffineTransform at = g.getTransform();
         g.translate(mid, y - 10.0F);
         g.scale(Math.max(0.01F, in), Math.max(0.01F, in));
         Ui.center(g, os.fonts.thaiBold(34.0F), m.end() == Match.End.WON ? GOLD : Color.WHITE, says, 0.0F, 10.0F);
         g.setTransform(at);
         int again = chess.again();
         Ui.center(g, os.fonts.thai(18.0F), FAINT, again == 2 ? Lang.f("{} wants to play again", m.friend) : m.why(), mid, y + 28.0F);
         this.button(g, os, "Done", 40.0F, 930.0F, 206.0F, false, this::goBack);
         this.button(g, os, again == 1 ? "Waiting…" : "Play again", 266.0F, 930.0F, 206.0F, again != 1, again == 1 ? () -> {
         } : chess::playAgain);
      } else {
         String says = m.mine() ? m.board().check() ? "Check! Your turn" : "Your turn" : m.bot() ? "Thinking…" : "Waiting for " + m.friend;
         Ui.center(g, os.fonts.thaiBold(22.0F), m.mine() ? Color.WHITE : FAINT, m.bot() && !m.mine() ? "Thinking" : says, mid, y + 8.0F);
         if (m.bot() && !m.mine()) {
            // Three dots take turns.
            for (int i = 0; i < 3; i++) {
               double wave = Math.max(0.0, Math.sin(System.nanoTime() / 1.0E9 % 1000.0 * 6.0 - i * 0.8));
               g.setColor(new Color(242, 207, 141, 70 + (int)(170.0 * wave)));
               g.fill(new Ellipse2D.Double(mid - 17.0F + i * 14.0F, y + 24.0F - 5.0 * wave, 6.0, 6.0));
            }
         }

         if (m.bot()) {
            boolean can = chess.canTakeBack();
            Composite c = g.getComposite();
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, can ? 1.0F : 0.4F));
            this.button(g, os, "Take back", 40.0F, 930.0F, 206.0F, false, chess::takeBack);
            g.setComposite(c);
            this.button(g, os, "Give up", 266.0F, 930.0F, 206.0F, false, () -> this.givingUp = true);
         } else {
            this.button(g, os, "Give up", mid - 103.0F, 930.0F, 206.0F, false, () -> this.givingUp = true);
         }
      }
   }

   private void button(Graphics2D g, PhoneOS os, String text, float x, float y, float w, boolean main, Runnable action) {
      g.setColor(main ? GOLD : new Color(255, 255, 255, 28));
      g.fill(Ui.round(x, y, w, 56.0F, 17.0F));
      Font f = os.fonts.semibold(21.0F);
      Ui.center(g, f, main ? new Color(0x2A1F12) : Color.WHITE, text, x + w * 0.5F, y + 35.5F);
      this.hits.add(x, y - 4.0F, w, 64.0F, action);
   }

   /** What the pawn becomes: a column of four at its square. */
   private void crown(Graphics2D g, Match m) {
      float x = left(m, this.crowning);
      g.setColor(new Color(10, 8, 12, 130));
      g.fill(new Rectangle2D.Float(BX, BY, SQ * 8.0F, SQ * 8.0F));
      this.hits.add(0.0F, 66.0F, PhoneOS.W, PhoneOS.HOME_BAR_ZONE - 66.0F, this::letGo);
      g.setColor(new Color(0xF7F1E6));
      g.fill(Ui.round(x, BY, SQ, SQ * 4.0F, 8.0F));
      int[] kinds = {Board.QUEEN, Board.KNIGHT, Board.ROOK, Board.BISHOP};
      for (int i = 0; i < 4; i++) {
         int kind = kinds[i];
         this.pieces.draw(g, m.white ? kind : -kind, x, BY + SQ * i, SQ);
         this.hits.add(x, BY + SQ * i, SQ, SQ, () -> {
            int move = this.chosen | this.crowning << 6 | kind << 12;
            this.letGo();
            chess().play(move);
         });
      }
   }

   // ------------------------------------------------------------ questions

   private void questions(Graphics2D g, PhoneOS os, Chess chess) {
      if (chess.askerName() != null) {
         this.sheet(g, os, chess.askerName(), "wants to play Chess with you", "Not now", "Play", () -> chess.answer(false), () -> {
            chess.answer(true);
            this.page = Page.GAME;
         });
      } else if (chess.askingName() != null) {
         this.sheet(g, os, chess.askingName(), chess.askingNote(), chess.askingOver() ? "OK" : "Cancel", null, chess::stopAsking, null);
      } else if (this.page == Page.GAME && chess.match() != null && this.leaving) {
         this.sheet(g, os, "Leave this game?", "It ends for both of you.", "Leave", "Stay", () -> {
            this.leaving = false;
            chess.leave();
            this.page = Page.HOME;
         }, () -> this.leaving = false);
      } else if (this.page == Page.GAME && chess.match() != null && this.givingUp) {
         if (chess.match().end() != Match.End.NONE) {
            this.givingUp = false;
            return;
         }

         this.sheet(g, os, "Give up?", chess.match().bot() ? "The bot wins this game then." : chess.match().friend + " wins this game then.", "Give up", "Play on", () -> {
            this.givingUp = false;
            chess.giveUp();
         }, () -> this.givingUp = false);
      }
   }

   private void sheet(Graphics2D g, PhoneOS os, String title, String text, String left, String right, Runnable no, Runnable yes) {
      this.sheetSeen = true;
      if (!title.equals(this.sheetWas)) {
         this.sheetWas = title;
         this.sheetAt = System.nanoTime();
         this.wake(0.5);
      }

      float in = Fx.out(Fx.since(this.sheetAt) / 0.3);
      g.setColor(new Color(8, 6, 10, Math.round(160.0F * in)));
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      this.hits.add(0.0F, 66.0F, PhoneOS.W, PhoneOS.HOME_BAR_ZONE - 66.0F, () -> {
      });
      float y = 400.0F + 50.0F * (1.0F - in);
      g.setColor(new Color(0x342D3B));
      g.fill(Ui.round(36.0F, y, PhoneOS.W - 72.0F, 214.0F, 28.0F));
      Font f = os.fonts.thaiBold(28.0F);
      Ui.center(g, f, Color.WHITE, Ui.fit(g, f, title, 390.0F), PhoneOS.W * 0.5F, y + 58.0F);
      Font tf = os.fonts.thai(19.0F);
      Ui.center(g, tf, FAINT, Ui.fit(g, tf, text, 400.0F), PhoneOS.W * 0.5F, y + 92.0F);
      if (right == null) {
         this.button(g, os, left, 156.0F, y + 128.0F, 200.0F, false, no);
      } else {
         this.button(g, os, left, 60.0F, y + 128.0F, 188.0F, false, no);
         this.button(g, os, right, 264.0F, y + 128.0F, 188.0F, true, yes);
      }
   }

   // ------------------------------------------------------------ finger

   @Override
   public boolean press(float x, float y, PhoneOS os) {
      if (this.loading.on()) {
         return false;
      }

      this.pressX = this.x = x;
      this.pressY = this.y = y;
      this.moved = 0.0F;
      this.dragging = false;
      this.list = false;
      Chess chess = chess();
      synchronized (chess) {
         Match m = chess.match();
         boolean asked = chess.askerName() != null || chess.askingName() != null || this.leaving || this.givingUp;
         if (this.page == Page.FRIENDS && !asked && y > LIST - 10.0F) {
            // A tap asks, a pull moves the list.
            this.list = true;
            return true;
         }

         int sq = this.page == Page.GAME && m != null && !asked && this.crowning < 0 ? square(m, x, y) : -1;
         if (sq < 0) {
            this.hits.press(x, y);
            return true;
         }

         this.hits.bump();
         if (!m.mine() || chess.friendLeft()) {
            return true;
         }

         int p = m.board().piece(sq);
         if (p != 0 && p > 0 == m.white) {
            this.wasChosen = sq == this.chosen;
            this.chosen = sq;
            this.dragging = true;
         } else if (this.chosen >= 0) {
            this.go(m, sq);
         }
      }

      return true;
   }

   /** The chosen piece goes there, if it may. */
   private void go(Match m, int sq) {
      int from = this.chosen;
      for (int move : m.board().moves()) {
         if (Board.from(move) == from && Board.to(move) == sq) {
            if (Board.becomes(move) != 0) {
               this.crowning = sq;
            } else {
               this.chosen = -1;
               chess().play(move);
            }

            return;
         }
      }

      this.chosen = -1;
   }

   @Override
   public void drag(float x, float y, PhoneOS os) {
      this.moved += Math.hypot(x - this.x, y - this.y);
      if (this.list) {
         this.scroll = Math.max(0.0F, Math.min(this.scrollMax, this.scroll - (y - this.y)));
      }

      this.x = x;
      this.y = y;
   }

   @Override
   public void release(float x, float y, PhoneOS os) {
      if (this.list) {
         this.list = false;
         if (this.moved < 8.0F) {
            this.hits.press(this.pressX, this.pressY);
         }

         return;
      }

      if (!this.dragging) {
         return;
      }

      this.dragging = false;
      this.hits.bump();
      Chess chess = chess();
      synchronized (chess) {
         Match m = chess.match();
         if (m == null || !m.mine() || this.chosen < 0) {
            return;
         }

         int sq = square(m, x, y);
         if (sq == this.chosen) {
            // Tapped: it stays chosen, a second tap lets it go.
            this.chosen = this.wasChosen && this.moved < 8.0F ? -1 : this.chosen;
         } else if (sq >= 0) {
            this.go(m, sq);
            m.still();
         }
      }
   }

   @Override
   public void scroll(float x, float y, double amount, PhoneOS os) {
      if (this.page == Page.FRIENDS) {
         this.scroll = Math.max(0.0F, Math.min(this.scrollMax, this.scroll - (float)amount * 40.0F));
      }
   }
}
