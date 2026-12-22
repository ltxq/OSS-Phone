package dev.ossphone.os.apps;

import dev.ossphone.comms.Comms;
import dev.ossphone.comms.CommsStore;
import dev.ossphone.os.Device;
import dev.ossphone.os.Hits;
import dev.ossphone.os.PhoneApp;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import dev.ossphone.pool.Ball;
import dev.ossphone.pool.Game;
import dev.ossphone.pool.Look;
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
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.UUID;

/** Eight-ball against the bot or a friend. The phone is turned sideways for it. */
public final class PoolApp implements PhoneApp {
   private static final Color INK = new Color(0xF4EFE6);
   private static final Color FAINT = new Color(255, 255, 255, 140);
   private static final Color GOLD = new Color(0xF2CF8D);
   private static final String[] LEVELS = {"Easy", "Normal", "Hard"};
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

   private enum Drag { NONE, POWER, AIM, PLACE, SPIN, LIST }

   private final Hits hits = new Hits();
   private Look look;
   private BufferedImage poster;
   private Page page = Page.HOME;
   private int level = 1;
   private boolean spinOpen;
   private boolean leaving;
   /** The player has shot once: they know how. */
   private boolean learned;
   private float scroll;
   private float scrollMax;
   // The finger.
   private boolean turned;
   private Drag drag = Drag.NONE;
   private float pressX;
   private float pressY;
   private float lastX;
   private float lastY;
   private double lastAngle;
   private float moved;
   private boolean onButton;
   private boolean wasLandscape;
   private long soundAt;

   private static Pool pool() {
      return Comms.get().pool();
   }

   // ------------------------------------------------------------ life

   @Override
   public boolean landscape() {
      return true;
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
         if (g != null && (!g.bot() || g.phase == Game.Phase.OVER)) {
            pool().leave();
         }

         this.page = Page.HOME;
      }
   }

   @Override
   public int stateHash() {
      return 31 * (31 * pool().stateHash() + this.hits.revision()) + this.page.ordinal() * 7 + (this.spinOpen ? 1 : 0) + (this.leaving ? 2 : 0) + Math.round(this.scroll) * 131;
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
         case CUE -> Device.get().sound("block.bamboo_wood.hit", 0.5F + 0.4F * v, 1.5F);
         case BALL -> Device.get().sound("block.bone_block.place", 0.75F * v, 1.75F + 0.2F * v);
         case RAIL -> Device.get().sound("block.wool.hit", 0.6F * v, 0.7F);
         case POT -> Device.get().sound("block.decorated_pot.insert", 0.8F, 0.8F);
         case WIN -> Device.get().sound("entity.player.levelup", 0.6F, 1.2F);
         case LOSE -> Device.get().sound("block.note_block.bass", 0.7F, 0.6F);
      }
   }

   // ------------------------------------------------------------ picture

   @Override
   public void render(Graphics2D g, float mx, float my, PhoneOS os) {
      if (this.look == null) {
         this.look = new Look(os.fonts::bold);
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

      synchronized (pool) {
         if (this.page == Page.GAME) {
            this.game(g, os, game, up, side);
         } else {
            this.poster(g, up, side);
            g.setTransform(side);
            if (this.page == Page.HOME) {
               this.home(g, os);
            } else {
               this.friends(g, os);
            }
         }

         g.setTransform(side);
         this.questions(g, os, pool);
      }

      g.setTransform(was);
      g.setClip(clip);
      if (pure != null) {
         g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, pure);
      }
   }

   private void poster(Graphics2D g, AffineTransform up, AffineTransform side) {
      double s = Math.sqrt(Math.abs(up.getDeterminant()));
      int w = (int)Math.round(PhoneOS.W * s);
      int h = (int)Math.round(PhoneOS.H * s);
      if (this.poster == null || this.poster.getWidth() != w || this.poster.getHeight() != h) {
         this.poster = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
         Graphics2D q = this.poster.createGraphics();
         q.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
         q.scale(s, s);
         q.translate(0.0, PhoneOS.H);
         q.rotate(-Math.PI / 2.0);
         this.look.poster(q);
         q.dispose();
      }

      g.setTransform(AffineTransform.getTranslateInstance(Math.round(up.getTranslateX()), Math.round(up.getTranslateY())));
      g.drawImage(this.poster, 0, 0, null);
   }

   private void home(Graphics2D g, PhoneOS os) {
      Pool pool = pool();
      Ui.text(g, os.fonts.bold(92.0F), Color.WHITE, "Pool", LEFT - 4.0F, 150.0F);
      this.line(g, os, 238.0F, "Play the bot", () -> {
         pool.playBot(this.level);
         this.page = Page.GAME;
      });
      float x = LEFT;
      for (int i = 0; i < 3; i++) {
         Font f = i == this.level ? os.fonts.semibold(21.0F) : os.fonts.regular(21.0F);
         float w = Ui.width(g, f, LEVELS[i]);
         Ui.text(g, f, i == this.level ? GOLD : FAINT, LEVELS[i], x, 277.0F);
         int l = i;
         this.hits.add(x - 12.0F, 253.0F, w + 24.0F, 38.0F, () -> this.level = l);
         x += w + 28.0F;
      }

      this.line(g, os, 352.0F, "Play a friend", () -> {
         this.page = Page.FRIENDS;
         this.scroll = 0.0F;
      });
      Ui.text(g, os.fonts.regular(18.0F), FAINT, "Someone from your contacts", LEFT, 384.0F);
      if (pool.game() != null) {
         this.line(g, os, 452.0F, "Go on", () -> this.page = Page.GAME);
      }
   }

   private void line(Graphics2D g, PhoneOS os, float y, String text, Runnable action) {
      Ui.text(g, os.fonts.semibold(31.0F), Color.WHITE, text, LEFT, y);
      this.hits.add(LEFT - 18.0F, y - 40.0F, 380.0F, 54.0F, action);
   }

   private void friends(Graphics2D g, PhoneOS os) {
      g.setColor(new Color(6, 12, 24, 190));
      g.fill(new java.awt.geom.Rectangle2D.Float(-1.0F, -1.0F, PhoneOS.LW + 2.0F, PhoneOS.LH + 2.0F));
      this.chevron(g, LEFT + 6.0F, 74.0F);
      this.hits.add(LEFT - 20.0F, 40.0F, 60.0F, 64.0F, () -> this.page = Page.HOME);
      Ui.text(g, os.fonts.bold(38.0F), Color.WHITE, "Play a friend", LEFT + 36.0F, 88.0F);
      Comms comms = Comms.get();
      CommsStore store = comms.store();
      List<CommsStore.Contact> all = store == null ? List.of() : store.contacts();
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
            this.hits.add(LEFT - 20.0F, Math.max(LIST - 14.0F, y), 960.0F, ROW, () -> pool().ask(id));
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
      this.look.room(g);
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
      if (aiming) {
         this.guide(g, game, white);
      }

      g.setTransform(up);
      for (Ball b : balls) {
         if (!b.out || b.gone < 1.0) {
            this.look.ball(g, b);
         }
      }

      Look.onTable(g);
      if (game.hand && game.mine()) {
         g.setColor(new Color(255, 255, 255, 190));
         g.setStroke(new BasicStroke(2.0F));
         g.draw(disc(white.x, white.y, Table.R + 7.0));
      }

      double since = game.clock - game.hitAt;
      if (aiming) {
         this.cueX = white.x;
         this.cueY = white.y;
         Look.cue(g, white.x, white.y, game.aim, Table.R + 5.0 + game.power * 92.0);
      } else if (game.phase == Game.Phase.ROLL && since < 0.28) {
         java.awt.Composite c = g.getComposite();
         g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float)(1.0 - since / 0.28)));
         Look.cue(g, this.cueX, this.cueY, game.aim, Table.R - 4.0);
         g.setComposite(c);
      }

      g.setTransform(side);
      this.hud(g, os, game);
      if (this.spinOpen && game.mine()) {
         this.spin(g, os, game);
      }

      if (pool.friendLeft()) {
         this.sheet(g, os, game.friend + " left", null, 58.0F);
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

   private void hud(Graphics2D g, PhoneOS os, Game game) {
      Pool pool = pool();
      boolean live = game.mine();
      java.awt.Composite full = g.getComposite();
      for (int p = 0; p < 2; p++) {
         // The player of this phone is always on the left.
         int who = p == 0 ? game.me : 1 - game.me;
         float side = p == 0 ? 1.0F : -1.0F;
         float x = p == 0 ? 154.0F : PhoneOS.LW - 154.0F;
         float alpha = game.turn == who && game.phase != Game.Phase.OVER ? 1.0F : 0.42F;
         g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
         Font f = os.fonts.thaiBold(21.0F);
         String name = Ui.fit(g, f, game.name(who), 150.0F);
         if (p == 0) {
            Ui.text(g, f, INK, name, x, 39.0F);
         } else {
            Ui.right(g, f, INK, name, x, 39.0F);
         }

         float from = x + side * (Ui.width(g, f, name) + 20.0F);
         int[] left = game.left(who);
         for (int i = 0; i < 7; i++) {
            float bx = from + side * (10.0F + i * 25.0F);
            if (left != null && i < left.length && left[i] > 0) {
               this.look.small(g, left[i], bx, 32.0, 10.0);
            } else if (left == null || left.length > 1) {
               g.setColor(new Color(244, 239, 230, 56));
               g.fill(disc(bx, 32.0, 3.0));
            }
         }
      }

      g.setComposite(full);
      Ui.center(g, os.fonts.bold(21.0F), INK, game.wins[game.me] + " : " + game.wins[1 - game.me], MID, 39.0F);
      g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, live ? 1.0F : 0.35F));
      Look.power(g, GROOVE, game.power);
      g.setColor(new Color(0xF3F1E8));
      g.fill(disc(KEYS, SPIN_Y, 20.0));
      g.setColor(new Color(0xD9483C));
      g.fill(disc(KEYS + game.spinX * 12.0, SPIN_Y - game.spinY * 12.0, 4.5));
      g.setComposite(full);
      if (live) {
         this.hits.add(KEYS - 36.0F, SPIN_Y - 36.0F, 72.0F, 72.0F, () -> this.spinOpen = true);
      }

      this.chevron(g, KEYS, 106.0F);
      this.hits.add(KEYS - 36.0F, 70.0F, 72.0F, 72.0F, this::goBack);
      if (game.phase == Game.Phase.OVER || pool.friendLeft()) {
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

   /** Said once, over the middle of the table. */
   private void words(Graphics2D g, PhoneOS os, String a, String b, float alpha) {
      boolean two = !b.isEmpty();
      Font big = os.fonts.thaiBold(40.0F);
      for (int i = 0; i < 2; i++) {
         Color c = i == 0 ? new Color(0, 0, 0, (int)(110 * alpha)) : new Color(255, 255, 255, (int)(255 * alpha));
         float d = i == 0 ? 2.5F : 0.0F;
         Ui.center(g, big, c, a, MID, (two ? 262.0F : 275.0F) + d);
         if (two) {
            Ui.center(g, os.fonts.regular(20.0F), c, b, MID, 295.0F + d * 0.6F);
         }
      }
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
      this.sheet(g, os, game.winner == game.me ? "You win" : game.name(game.winner) + " wins", game.wins[game.me] + " : " + game.wins[1 - game.me], 66.0F);
      int again = pool.again();
      if (!game.bot() && again == 1) {
         Ui.center(g, os.fonts.regular(21.0F), INK, "Waiting for " + game.friend, MID, 311.0F);
      } else {
         this.button(g, os, "Play again", 270.0F, true, pool::playAgain);
      }

      this.button(g, os, "Done", 354.0F, false, this::goBack);
      if (!game.bot() && again == 2) {
         Ui.center(g, os.fonts.regular(18.0F), GOLD, game.friend + " wants to play again", MID, 452.0F);
      }
   }

   // ------------------------------------------------------------ questions

   private void questions(Graphics2D g, PhoneOS os, Pool pool) {
      String asker = pool.askerName();
      if (asker != null) {
         this.sheet(g, os, asker + " wants to play", null, 48.0F);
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
      this.shade(g, 205);
      Font f = os.fonts.thaiBold(size);
      Ui.center(g, f, INK, Ui.fit(g, f, title, 900.0F), MID, more == null ? 206.0F : 182.0F);
      if (more != null) {
         Ui.center(g, os.fonts.semibold(26.0F), GOLD, more, MID, 230.0F);
      }
   }

   private void button(Graphics2D g, PhoneOS os, String text, float y, boolean filled, Runnable action) {
      if (filled) {
         g.setColor(INK);
         g.fill(Ui.round(MID - 150.0F, y, 300.0F, 66.0F, 22.0F));
      }

      Ui.center(g, os.fonts.semibold(23.0F), filled ? new Color(0x17110F) : INK, text, MID, y + 41.0F);
      this.hits.add(MID - 150.0F, y, 300.0F, 66.0F, action);
   }

   // ------------------------------------------------------------ input

   /** Of the screen turned sideways, whichever way it is shown. */
   private float sideX(float x, float y) {
      return this.turned ? x : PhoneOS.H - y;
   }

   private float sideY(float x, float y) {
      return this.turned ? y : x;
   }

   private static double tableX(float y) {
      return (y - Look.TOP) / Look.K;
   }

   private static double tableY(float x) {
      return Table.H - (x - Look.SIDE) / Look.K;
   }

   @Override
   public boolean press(float px, float py, PhoneOS os) {
      this.turned = os.landscapeActive();
      float x = this.sideX(px, py);
      float y = this.sideY(px, py);
      this.pressX = this.lastX = x;
      this.pressY = this.lastY = y;
      this.moved = 0.0F;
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

         if (this.page == Page.FRIENDS && !asked && y > LIST - 14.0F) {
            // A tap asks, a pull moves the list.
            this.drag = Drag.LIST;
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
      if (this.drag == Drag.LIST) {
         this.scroll = Math.max(0.0F, Math.min(this.scrollMax, this.scroll - (y - this.lastY)));
      }

      this.lastX = x;
      this.lastY = y;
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
      if (d == Drag.LIST && this.moved < 8.0F) {
         this.hits.press(this.pressX, this.pressY);
         return;
      }

      Pool pool = pool();
      synchronized (pool) {
         Game game = pool.game();
         if (game == null || !game.mine()) {
            return;
         }

         if (d == Drag.POWER) {
            if (game.power > 0.03) {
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
         if (this.page == Page.FRIENDS) {
            this.scroll = Math.max(0.0F, Math.min(this.scrollMax, this.scroll + (float)amount * 40.0F));
         } else if (this.page == Page.GAME && game != null && game.mine() && this.drag == Drag.NONE) {
            game.aim += Math.signum(amount) * 0.0035;
         }
      }
   }
}
