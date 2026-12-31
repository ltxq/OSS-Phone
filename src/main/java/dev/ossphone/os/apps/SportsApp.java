package dev.ossphone.os.apps;

import dev.ossphone.os.Lang;
import dev.ossphone.OssConfig;
import dev.ossphone.comms.Comms;
import dev.ossphone.comms.CommsStore;
import dev.ossphone.os.Device;
import dev.ossphone.os.Fx;
import dev.ossphone.os.Hits;
import dev.ossphone.os.Keys;
import dev.ossphone.os.PhoneApp;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import dev.ossphone.sport.Archery;
import dev.ossphone.sport.Bowling;
import dev.ossphone.sport.Club;
import dev.ossphone.sport.Golf;
import dev.ossphone.sport.Hole;
import dev.ossphone.sport.Karts;
import dev.ossphone.sport.Match;
import dev.ossphone.sport.Sport;
import dev.ossphone.sport.Sports;
import dev.ossphone.sport.Stage;
import dev.ossphone.sport.Tennis;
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
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Sports Hub: an island with a place for every sport. Upright and sideways; everything on it is a slanted paper strip. */
public final class SportsApp implements PhoneApp {
   static final Color INK = new Color(0x17203A);
   static final Color SOFT = new Color(0x17, 0x20, 0x3A, 165);
   static final Color PAPER = new Color(0xFFF6E2);
   static final Color GOLD = new Color(0xFFD23F);
   static final Color GOOD = new Color(0x8CF0A4);
   static final Color BAD = new Color(0xFF8A7A);
   static final String[] LEVELS = {"Easy", "Normal", "Hard"};
   /** How much a strip leans, per pixel of its height. */
   private static final float LEAN = 0.2F;
   private static final double YARD = 1.0936;
   private static final double TOUR = 4.6;

   private enum Page { TITLE, ISLAND, VENUE, COURSE, FRIENDS, SCHOOL, GAME }

   private enum Drag { NONE, LIST, THROW, BOW, TURN, PULL, WHEEL, MUSIC, MAP }

   final Hits hits = new Hits();
   final Fx fx = new Fx();
   private final Stage[] stages = new Stage[2];
   private final KartPages karts = new KartPages(this);
   /** Dots of the picture to one of its measure, for each quality. */
   private static final double[] FINE = {1.0, 1.5, 2.0};
   private static final String[] QUALITY = {"Low", "Medium", "High"};
   private dev.ossphone.rush.Enlarger enlarger = new dev.ossphone.rush.Enlarger();
   private int quality = -1;
   private Stage stage;
   private Page page = Page.TITLE;
   private Page shown;
   private Sport sport = Sport.BOWLING;
   int level = 1;
   private boolean six;
   /** Where golf is played, and who with once that is chosen. */
   private Hole.Course course = Hole.Course.PLAINS;
   private Match.Rival with = Match.Rival.BOT;
   private long courseAt;
   private long pageAt;
   private long lastNanos;
   double now;
   double dt;
   private int musicBefore = 6;
   private float scroll;
   private float scrollMax;
   boolean menu;
   private boolean sheetSeen;
   private String sheetWas;
   private long sheetAt;
   // The screen: 512 x 1092, or 1092 x 512 when the phone is turned.
   boolean wide;
   float vw = PhoneOS.W;
   float vh = PhoneOS.H;
   float left = 24.0F;
   float top = 74.0F;
   float low = 1030.0F;
   private PhoneOS phone;
   private boolean wasTurned;
   private boolean turned;
   // The match that shows.
   private Match was;
   private boolean counted;
   private boolean record;
   String word = "";
   Color wordColor = GOLD;
   long wordAt;
   private boolean touched;
   private boolean guide;
   private final Hints hints = new Hints(this);
   private boolean sheet;
   private int turnWas = -1;
   private long turnAt;
   // Golf.
   private boolean bag;
   private boolean head;
   private boolean bagFresh;
   private int tourHole = -1;
   private double tour;
   private boolean card;
   private final GolfMap map = new GolfMap();
   private final GolfMap atlas = new GolfMap();
   /** The map fills the screen. */
   private boolean mapped;
   // The finger.
   private Drag drag = Drag.NONE;
   float pressX;
   float pressY;
   float lastX;
   float lastY;
   private long pressAt;
   private double before;
   private final List<float[]> trail = new ArrayList<>();
   /** Left, right, up, down, and Space for karts. */
   final boolean[] keys = new boolean[5];
   private float barX;
   private float barY;
   private float barW;
   // Tennis: where the held mouse aims, -1 to 1.
   private double aimX;
   private double aimZ;

   static Sports sports() {
      return Comms.get().sports();
   }

   private static double since(long nanos) {
      return (System.nanoTime() - nanos) / 1.0E9;
   }

   // ------------------------------------------------------------ life

   @Override
   public boolean darkStatusBar() {
      return true;
   }

   @Override
   public boolean landscape() {
      return true;
   }

   @Override
   public void opened(PhoneOS os) {
      this.phone = os;
      this.wasTurned = os.landscapeWanted();
      os.setLandscape(this.turned);
      Match m = sports().match();
      this.page = m != null && m.rival == Match.Rival.FRIEND ? Page.GAME : Page.TITLE;
      this.shown = null;
      this.menu = false;
      for (Stage s : this.stages) {
         if (s != null) {
            s.refresh();
            s.arrive();
         }
      }
   }

   @Override
   public void closed() {
      this.letGo();
      if (!(sports().match() instanceof Karts)) {
         this.karts.rest();
      }

      if (this.phone != null) {
         this.turned = this.phone.landscapeWanted();
         this.phone.setLandscape(this.wasTurned);
      }
   }

   @Override
   public void hidden() {
      this.letGo();
   }

   private void letGo() {
      this.drag = Drag.NONE;
      java.util.Arrays.fill(this.keys, false);
      if (sports().match() instanceof Golf g && g.mine()) {
         g.pull = 0.0;
         g.bend = 0.0;
      }
   }

   @Override
   public boolean back(PhoneOS os) {
      Sports s = sports();
      if (s.askerName() != null) {
         s.answer(false);
      } else if (s.askingName() != null) {
         s.stopAsking();
      } else if (this.menu) {
         this.menu = false;
      } else if (this.bag) {
         this.bag = false;
      } else if (this.mapped) {
         this.mapped = false;
      } else {
         switch (this.page) {
            case GAME -> {
               Match m = s.match();
               if (m != null && !m.over && !s.friendLeft()) {
                  this.letGo();
                  this.menu = true;
               } else {
                  this.leave();
               }
            }
            case FRIENDS -> this.page = this.chooses() ? Page.COURSE : Page.VENUE;
            case COURSE, SCHOOL -> this.page = Page.VENUE;
            case VENUE -> this.page = Page.ISLAND;
            default -> {
               return false;
            }
         }
      }

      this.hits.bump();
      return true;
   }

   void leave() {
      Match m = sports().match();
      boolean school = m instanceof Golf g && g.lesson >= 0;
      sports().leave();
      this.menu = false;
      this.bag = false;
      this.page = school ? Page.SCHOOL : m instanceof Karts ? Page.COURSE : Page.VENUE;
      if (m instanceof Karts) {
         this.with = m.rival;
      }
   }

   /** Has a page where to pick the place. */
   private boolean chooses() {
      return this.sport == Sport.GOLF || this.sport == Sport.KARTS;
   }

   /** The finger is the steering wheel. */
   boolean wheeling() {
      return this.drag == Drag.WHEEL;
   }

   double fine() {
      return FINE[Math.max(0, this.quality)];
   }

   private void turn() {
      this.menu = false;
      this.letGo();
      this.phone.setLandscape(!this.phone.landscapeWanted());
   }

   @Override
   public int stateHash() {
      // Something always moves here: the sea, the flags, the players.
      this.music();
      return this.hits.revision() * 31 + (int)(System.nanoTime() / (this.calm() ? 33_000_000L : 12_000_000L));
   }

   private int touches;
   private long touchedAt;

   /** A page to choose from that nobody touched for a moment: half as many pictures look the same. */
   private boolean calm() {
      long t = System.nanoTime();
      if (this.hits.revision() != this.touches || this.drag != Drag.NONE || this.page == Page.GAME || this.fx.busy()) {
         this.touches = this.hits.revision();
         this.touchedAt = t;
      }

      return t - this.touchedAt > 2_500_000_000L && t - this.pageAt > 2_500_000_000L;
   }

   @Override
   public void rest() {
      if (sports().match() == null) {
         java.util.Arrays.fill(this.stages, null);
         this.stage = null;
         this.map.forget();
         this.atlas.forget();
         this.enlarger = new dev.ossphone.rush.Enlarger();
         this.karts.rest();
         dev.ossphone.sport.Hole.rest();
      }
   }

   private void music() {
      int loud = OssConfig.get().poolMusic();
      if (loud > 0) {
         // Every place has its own piece, which goes round and round (tools/music/compose.py).
         Device.get().music("ossphone:sports." + (this.abroad() ? "island" : this.sport.name().toLowerCase(java.util.Locale.ROOT)), loud / 10.0F);
      } else {
         Device.get().music(null, 0.0F);
      }
   }

   /** Not at one of the sports yet. */
   private boolean abroad() {
      return this.sport == null || this.page == Page.TITLE || this.page == Page.ISLAND;
   }

   private String piece() {
      return this.abroad() ? "Welcome to the Island" : switch (this.sport) {
         case BOWLING -> "Ten in a Row";
         case ARCHERY -> "Steady Hand";
         case GOLF -> "Fairway Breeze";
         case TENNIS -> "Rally";
         case KARTS -> "Flat Out";
      };
   }

   private void switchMusic() {
      int loud = OssConfig.get().poolMusic();
      if (loud > 0) {
         this.musicBefore = loud;
      }

      OssConfig.get().setPoolMusic(loud > 0 ? 0 : this.musicBefore, true);
   }

   static void sound(String name, double volume, double pitch) {
      Device.get().sound(name, (float)volume, (float)pitch);
   }

   private void happened(Match m, Match.Event e) {
      double f = e.force();
      switch (e.what()) {
         case "roll" -> sound("block.wood.place", 0.7, 0.6);
         case "pin" -> sound("block.bamboo_wood.hit", 0.3 + 0.5 * f, 1.0 + Math.random() * 0.5);
         case "gutter" -> {
            sound("block.wood.fall", 0.8, 0.5);
            this.say("Gutter", BAD);
         }
         case "pit" -> sound("block.wool.fall", 0.8, 0.5);
         case "strike" -> {
            this.say("Strike!", GOLD);
            sound("entity.player.levelup", 0.6, 1.3);
            this.fx.paper(this.vw, this.vh);
         }
         case "spare" -> {
            this.say("Spare!", GOOD);
            sound("block.note_block.chime", 0.8, 1.2);
         }
         case "count" -> this.say(Math.round(f) + (f == 1.0 ? " pin" : " pins"), INK);
         case "draw" -> sound("item.crossbow.loading_middle", 0.5, 1.1);
         case "shoot" -> sound("entity.arrow.shoot", 0.7, 1.0);
         case "hit" -> {
            if (m instanceof Archery) {
               sound("entity.arrow.hit", 0.8, 1.0);
               this.say(f == 10.0 ? "10!" : "" + Math.round(f), f >= 9.0 ? GOLD : f >= 7.0 ? BAD : INK);
               if (f >= 9.0) {
                  sound("entity.arrow.hit_player", 0.5, 1.0);
               }
            } else {
               sound("block.bamboo_wood.hit", 0.5 + 0.5 * f, 0.8 + 0.25 * f);
            }
         }
         case "miss" -> {
            sound("block.grass.hit", 0.7, 0.9);
            this.say("Miss", BAD);
         }
         case "far" -> this.say(m instanceof Archery a ? a.trick().label : "", INK);
         case "blocked" -> {
            sound("item.shield.block", 0.7, 1.0);
            this.say("Blocked!", BAD);
         }
         case "apple" -> {
            sound("entity.arrow.hit", 0.8, 1.2);
            sound("entity.player.levelup", 0.6, 1.4);
            this.say("Golden apple! 15", GOLD);
            this.fx.paper(this.vw, this.vh);
         }
         case "drive" -> sound("entity.player.attack.crit", 0.7, 1.4);
         case "iron" -> sound("entity.player.attack.strong", 0.6, 1.3);
         case "putt" -> sound("block.bamboo_wood.hit", 0.5, 1.6);
         case "bounce" -> {
            if (m instanceof Golf) {
               sound("block.grass.step", 0.3 + 0.6 * f, 1.2);
            } else {
               sound("block.wool.hit", 0.3 + 0.4 * f, 1.5);
            }
         }
         case "sand" -> sound("block.sand.fall", 0.8, 1.0);
         case "splash" -> sound("entity.generic.splash", 0.6, 1.1);
         case "leaves" -> sound("block.grass.break", 0.6, 0.8);
         case "lip" -> {
            sound("block.decorated_pot.hit", 0.7, 1.5);
            this.say("Lip out!", INK);
         }
         case "cup" -> {
            sound("block.decorated_pot.insert", 0.9, 1.1);
            sound("entity.player.levelup", 0.4, 1.4);
         }
         case "passed" -> {
            sound("entity.player.levelup", 0.6, 1.2);
            this.fx.paper(this.vw, this.vh);
            OssConfig.get().golfLesson(((Golf)m).lesson);
         }
         case "again" -> sound("block.note_block.bass", 0.5, 0.9);
         case "swing" -> sound("entity.player.attack.sweep", 0.35, 1.6);
         case "serve" -> sound("block.bamboo_wood.hit", 0.9, 0.9);
         case "smash" -> {
            sound("entity.player.attack.crit", 0.8, 1.1);
            this.say("Smash!", GOLD);
         }
         case "jump" -> sound("entity.player.attack.sweep", 0.25, 1.9);
         case "dash" -> sound("entity.breeze.jump", 0.35, 1.4);
         case "net" -> sound("block.wool.hit", 0.7, 0.6);
         case "fault" -> this.say("Fault", BAD);
         case "point" -> {
            this.hints.point(e.x() == 0.0);
            String why = ((Tennis)m).said;
            this.say(why.isEmpty() ? e.x() == 0.0 ? "Your point" : "Their point" : why, e.x() == 0.0 ? GOOD : BAD);
            sound(e.x() == 0.0 ? "block.note_block.chime" : "block.note_block.bass", 0.6, 1.0);
         }
         case "game" -> {
            this.say(e.x() == 0.0 ? "Game: you" : "Game: them", e.x() == 0.0 ? GOLD : BAD);
            sound("block.note_block.bell", 0.7, e.x() == 0.0 ? 1.2 : 0.8);
         }
         case "kart" -> this.karts.happened((Karts)m, (int)e.x(), (int)e.y());
         case "over" -> this.finished(m);
         default -> {
         }
      }
   }

   private void finished(Match m) {
      if (this.counted) {
         return;
      }

      this.counted = true;
      int which = m.sport.ordinal();
      int best = OssConfig.get().sportsBest(which);
      if (m.sport == Sport.KARTS) {
         // The race has cheered already; here it only counts.
         if (m.winner == 0 && m.rival != Match.Rival.NONE) {
            OssConfig.get().setSportsBest(which, best + 1);
         }

         return;
      }

      if (m.sport == Sport.TENNIS) {
         if (m.winner == 0) {
            OssConfig.get().setSportsBest(which, best + 1);
         }
      } else {
         int s = m.score(0);
         if (best == 0 && s > 0 || (m.sport == Sport.GOLF ? s < best : s > best)) {
            this.record = true;
            OssConfig.get().setSportsBest(which, s);
         }
      }

      boolean won = m.winner == 0;
      if (won) {
         this.fx.paper(this.vw, this.vh);
      }

      this.wordAt = System.nanoTime();
      sound(won ? "ui.toast.challenge_complete" : "block.note_block.bass", won ? 0.5 : 0.7, won ? 1.0 : 0.7);
   }

   /** The flick as a throw: how steep and fast it was, and how it bent. */
   private void bowl(Bowling b) {
      if (this.trail.size() < 3) {
         this.hints.wrong("Don't click: hold and swipe up");
         return;
      }

      float[] last = this.trail.get(this.trail.size() - 1);
      // Only the quick part at the end counts.
      int from = this.trail.size() - 1;
      while (from > 0 && last[2] - this.trail.get(from - 1)[2] < 0.32F && this.trail.get(from - 1)[1] > this.trail.get(from)[1] - 1.0F) {
         from--;
      }

      float[] first = this.trail.get(from);
      double up = first[1] - last[1];
      double time = Math.max(0.03, last[2] - first[2]);
      if (up < 60.0 || up / time < 260.0) {
         this.hints.wrong(up < 60.0 ? "Swipe up, towards the pins" : "Faster! One quick swipe up");
         return;
      }

      double dx = last[0] - first[0];
      // How far the middle of the way lies beside the straight line.
      double bend = 0.0;
      for (int i = from; i < this.trail.size(); i++) {
         float[] p = this.trail.get(i);
         double t = (first[1] - p[1]) / up;
         double off = p[0] - (first[0] + dx * t);
         if (Math.abs(off) > Math.abs(bend)) {
            bend = off;
         }
      }

      double curve = bend / up;
      // A hand never moves quite straight.
      curve = Math.abs(curve) < 0.035 ? 0.0 : curve - Math.signum(curve) * 0.035;
      double spin = Math.max(-1.6, Math.min(1.6, -curve * 8.0));
      double angle = Math.max(-0.07, Math.min(0.07, dx / up * 0.11));
      if (Math.abs(dx / up) < 0.045 && spin == 0.0) {
         angle = 0.0;
      }

      this.hints.done();
      double speed = 6.2 + Math.min(3.0, Math.max(0.0, up / time - 500.0) / 900.0);
      this.touched = true;
      // A ball that hooks starts out to the other side first, so that it comes back to the pins.
      b.play(new Bowling.Throw(this.stage.aimX, angle - spin * 0.285 / speed, speed, spin));
   }

   // ------------------------------------------------------------ picture

   @Override
   public void render(Graphics2D g, float mx, float my, PhoneOS os) {
      this.phone = os;
      long t = System.nanoTime();
      this.dt = this.lastNanos == 0L ? 0.0 : Math.min(0.1, (t - this.lastNanos) / 1.0E9);
      this.lastNanos = t;
      this.now += this.dt;
      this.hits.clear();
      this.sheetSeen = false;
      this.wide = os.landscapeLayout();
      this.vw = this.wide ? PhoneOS.H : PhoneOS.W;
      this.vh = this.wide ? PhoneOS.W : PhoneOS.H;
      // Sideways the bar of the phone is on the left.
      this.left = this.wide ? 70.0F : 24.0F;
      this.top = this.wide ? 22.0F : 74.0F;
      this.low = this.wide ? 490.0F : 1030.0F;
      Stage old = this.stage;
      int which = this.wide ? 1 : 0;
      if (this.quality != OssConfig.get().sportsQuality()) {
         this.quality = OssConfig.get().sportsQuality();
         Arrays.fill(this.stages, null);
      }

      if (this.stages[which] == null) {
         this.stages[which] = this.wide ? new Stage(546, 256, FINE[this.quality]) : new Stage(256, 546, FINE[this.quality]);
      }

      this.stage = this.stages[which];
      if (old != null && old != this.stage) {
         this.stage.settle(old);
         this.drag = Drag.NONE;
      }

      if (this.shown != this.page) {
         this.shown = this.page;
         this.pageAt = t;
         this.drag = Drag.NONE;
      }

      Sports s = sports();
      synchronized (s) {
         Match m = s.match();
         this.input(m);
         boolean friend = m != null && m.rival == Match.Rival.FRIEND;
         this.touring(m);
         if (friend || !this.menu && !this.guide && this.tour <= 0.0) {
            s.advance(this.dt);
         }

         m = s.match();
         if (m != this.was) {
            this.fresh(m);
         }

         if (m != null && m.rival == Match.Rival.FRIEND && this.page != Page.GAME) {
            // The friend said yes.
            this.page = Page.GAME;
            this.shown = this.page;
         }

         if (this.page == Page.GAME && m == null) {
            this.page = Page.VENUE;
         }

         if (this.page == Page.GAME) {
            BufferedImage race = m instanceof Karts k ? this.karts.behind(k) : null;
            for (Match.Event e = m.events.poll(); e != null; e = m.events.poll()) {
               if (!(m instanceof Karts)) {
                  this.stage.happened(e);
               }

               this.happened(m, e);
            }

            if (m instanceof Karts k) {
               if (race == null) {
                  this.karts.loading(g, os, k.place, k.friend == null ? null : "Waiting for " + k.friend + "\u2026");
               } else {
                  this.show(g, race);
               }
            } else if (this.mapped) {
               // The map covers everything.
            } else if (this.bag && m instanceof Golf golf) {
               this.stage.bag(golf.club, this.head, this.bagFresh, this.now, this.dt);
               this.bagFresh = false;
            } else if (m instanceof Golf golf && !golf.hole().ready()) {
               this.stage.island(Sport.GOLF, this.now, this.dt);
            } else {
               this.stage.target = m instanceof Tennis tennis && this.locksMouse() && tennis.phase != Tennis.Phase.POINT ? new double[]{(Math.abs(this.aimX) < 0.02 ? 0.02 : this.aimX) * 3.35, this.aimZ > 0.45 ? 9.9 : this.aimZ < -0.45 ? 2.9 : 8.3} : null;
               this.stage.friend(s.friendSkin());
               this.stage.play(m, this.now, this.dt);
               for (Object[] n = this.stage.noises.poll(); n != null; n = this.stage.noises.poll()) {
                  sound((String)n[0], (Double)n[1], (Double)n[2]);
               }
            }

            if (!(m instanceof Karts)) {
               this.show(g, this.stage.image());
            }
         } else if (this.sport == Sport.KARTS && this.page == Page.COURSE) {
            BufferedImage garage = this.karts.behind();
            if (garage == null) {
               this.karts.loading(g, os, this.karts.place, null);
            } else {
               this.show(g, garage);
            }
         } else if (Stage.ready()) {
            this.stage.title = this.page == Page.TITLE;
            boolean golf = this.sport == Sport.GOLF && (this.page == Page.COURSE || this.page == Page.FRIENDS);
            if (!golf || !this.stage.view(this.course, since(this.courseAt), this.now, this.dt)) this.stage.island(this.page == Page.TITLE || this.page == Page.ISLAND ? null : this.sport, this.now, this.dt);
            this.show(g, this.stage.image());
         } else {
            g.setPaint(new java.awt.GradientPaint(0.0F, 0.0F, new Color(0x4BA3F5), 0.0F, this.vh, new Color(0x9FE3F2)));
            g.fill(new Rectangle2D.Float(0.0F, 0.0F, this.vw, this.vh));
         }

         switch (this.page) {
            case TITLE -> this.title(g, os);
            case ISLAND -> this.island(g, os);
            case VENUE -> this.venue(g, os);
            case COURSE -> this.courses(g, os);
            case FRIENDS -> this.friends(g, os);
            case SCHOOL -> this.school(g, os);
            case GAME -> this.game(g, os, m);
         }

         this.fx.draw(g, os.fonts.bold(30.0F));
         this.questions(g, os, s);
      }

      if (!this.sheetSeen) {
         this.sheetWas = null;
      }
   }

   private void show(Graphics2D g, BufferedImage image) {
      this.enlarger.draw(g, image, (int)this.vw, (int)this.vh);
   }

   // ------------------------------------------------------------ paper strips

   private static Color alpha(Color c, double a) {
      return new Color(c.getRed(), c.getGreen(), c.getBlue(), (int)Math.round(c.getAlpha() * Math.max(0.0, Math.min(1.0, a))));
   }

   private static Color color(Sport s) {
      return new Color(s.color);
   }

   static Path2D.Float slab(float x, float y, float w, float h) {
      float k = h * LEAN;
      Path2D.Float p = new Path2D.Float();
      p.moveTo(x + k, y);
      p.lineTo(x + w, y);
      p.lineTo(x + w - k, y + h);
      p.lineTo(x, y + h);
      p.closePath();
      return p;
   }

   /** A slanted strip with a hard shadow. */
   static void strip(Graphics2D g, float x, float y, float w, float h, Color fill) {
      g.setColor(new Color(0x17, 0x20, 0x3A, 120));
      g.fill(slab(x + 5.0F, y + 6.0F, w, h));
      g.setColor(fill);
      g.fill(slab(x, y, w, h));
   }

   /** Leaning letters. {@code how}: -1 from the left, 0 in the middle, 1 to the right. */
   static void lean(Graphics2D g, Font f, Color c, String s, float x, float y, int how) {
      String english = s;
      s = Lang.t(s);
      f = s == english ? f : Ui.smaller(g, f, s, Ui.room(g, f, english));
      float w = Ui.width(g, f, s);
      AffineTransform at = g.getTransform();
      g.translate(how < 0 ? x : how == 0 ? x - w * 0.5F : x - w, y);
      g.shear(-LEAN, 0.0);
      Ui.text(g, f, c, s, 0.0F, 0.0F);
      g.setTransform(at);
   }

   /** Big leaning letters with a thick dark edge. */
   static void loud(Graphics2D g, Font f, Color c, String s, float cx, float y, double a) {
      String english = s;
      s = Lang.t(s);
      f = s == english ? f : Ui.smaller(g, f, s, Ui.room(g, f, english));
      float w = Ui.width(g, f, s);
      AffineTransform at = g.getTransform();
      g.translate(cx - w * 0.5F, y);
      g.shear(-LEAN, 0.0);
      if (f.canDisplayUpTo(s) == -1) {
         Shape o = f.createGlyphVector(g.getFontRenderContext(), s).getOutline();
         g.setColor(alpha(INK, a));
         g.setStroke(new BasicStroke(f.getSize2D() * 0.17F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
         g.draw(o);
         g.translate(0.0, f.getSize2D() * 0.06F);
         g.draw(o);
         g.translate(0.0, -f.getSize2D() * 0.06F);
         g.setColor(alpha(c, a));
         g.fill(o);
      } else {
         Ui.text(g, f, alpha(INK, a), s, 2.0F, 4.0F);
         Ui.text(g, f, alpha(c, a), s, 0.0F, 0.0F);
      }

      g.setTransform(at);
   }

   /** A strip to press. */
   void choice(Graphics2D g, PhoneOS os, String text, String small, float x, float y, float w, float h, Color fill, Runnable action) {
      strip(g, x, y, w, h, fill);
      boolean dark = fill.getRed() * 0.3 + fill.getGreen() * 0.59 + fill.getBlue() * 0.11 < 175.0;
      Font f = os.fonts.bold(h * 0.44F);
      if (small == null) {
         lean(g, f, dark ? Color.WHITE : INK, text, x + w * 0.5F, y + h * 0.65F, 0);
      } else {
         lean(g, f, dark ? Color.WHITE : INK, text, x + h * 0.42F, y + h * 0.65F, -1);
         lean(g, os.fonts.semibold(h * 0.26F), dark ? new Color(255, 255, 255, 225) : SOFT, small, x + w - h * 0.42F, y + h * 0.61F, 1);
      }

      this.hits.add(x, y, w, h, () -> {
         sound("ui.button.click", 0.4, 1.3);
         action.run();
      });
   }

   /** A small square strip with a picture: 0 back, 1 menu. */
   private void small(Graphics2D g, float x, float y, int what, Runnable action) {
      strip(g, x, y, 54.0F, 46.0F, PAPER);
      g.setColor(INK);
      g.setStroke(new BasicStroke(5.0F, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER));
      float cx = x + 27.0F;
      float cy = y + 23.0F;
      if (what == 0) {
         Path2D.Float p = new Path2D.Float();
         p.moveTo(cx + 6.0F, cy - 11.0F);
         p.lineTo(cx - 6.0F, cy);
         p.lineTo(cx + 6.0F, cy + 11.0F);
         g.draw(p);
      } else {
         for (int i = -1; i <= 1; i++) {
            float k = -i * 9.0F * LEAN;
            g.draw(new Line2D.Float(cx - 11.0F + k, cy + i * 9.0F, cx + 11.0F + k, cy + i * 9.0F));
         }
      }

      this.hits.add(x - 14.0F, y - 14.0F, 82.0F, 74.0F, action);
   }

   float in(double wait) {
      return Fx.out((since(this.pageAt) - wait) / 0.38);
   }

   // ------------------------------------------------------------ title and island

   private void title(Graphics2D g, PhoneOS os) {
      double t = since(this.pageAt);
      boolean ready = Stage.ready() && t > 1.6 && (t > 5.0 || Device.get().texturesComing() == 0);
      float cx = this.vw * 0.5F + (this.wide ? 26.0F : 0.0F);
      float y = this.wide ? 150.0F : 300.0F;
      float a = (float)Fx.over(t / 0.5);
      float b = (float)Fx.over((t - 0.12) / 0.5);
      // Two strips that shoot in from both sides.
      strip(g, cx - 206.0F - (1.0F - a) * 700.0F, y - 96.0F, 392.0F, 104.0F, new Color(0xFF5A4E));
      lean(g, os.fonts.bold(90.0F), Color.WHITE, "SPORTS", cx - 10.0F - (1.0F - a) * 700.0F, y - 12.0F, 0);
      strip(g, cx - 34.0F + (1.0F - b) * 700.0F, y + 18.0F, 230.0F, 84.0F, GOLD);
      lean(g, os.fonts.bold(72.0F), INK, "HUB", cx + 81.0F + (1.0F - b) * 700.0F, y + 85.0F, 0);
      float ly = this.wide ? 400.0F : 850.0F;
      if (!ready) {
         float w = 260.0F;
         g.setColor(new Color(0x17, 0x20, 0x3A, 130));
         g.fill(slab(cx - w * 0.5F, ly, w, 18.0F));
         g.setColor(PAPER);
         g.fill(slab(cx - w * 0.5F, ly, w * (float)Math.max(0.03, Math.min(1.0, Stage.ready() ? t / 1.6 : t / (t + 0.8))), 18.0F));
         return;
      }

      double beat = 0.5 + 0.5 * Math.sin(this.now * 4.0);
      loud(g, os.fonts.bold(34.0F), Color.WHITE, "Tap to start", cx, ly + 16.0F, 0.65 + 0.35 * beat);
      this.hits.add(0.0F, 0.0F, this.vw, this.vh, () -> {
         this.page = Page.ISLAND;
         sound("entity.phantom.flap", 0.5, 0.8);
      });
   }

   private void island(Graphics2D g, PhoneOS os) {
      double t = since(this.pageAt);
      float size = this.wide ? 27.0F : 25.0F;
      Font f = os.fonts.bold(size);
      for (Sport s : Sport.values()) {
         double[] p = this.stage.sign(s);
         float in = (float)Fx.over((t - 0.7 - s.ordinal() * 0.09) / 0.35);
         if (p == null || in <= 0.0F) {
            continue;
         }

         float w = Ui.width(g, f, s.label) + size * 1.7F;
         float h = size * 1.7F;
         float x = (float)Math.max(w * 0.5 + 12.0, Math.min(this.vw - w * 0.5 - 12.0, p[0] * 2.0));
         float y = (float)(p[1] * 2.0 - 34.0 + Math.sin(this.now * 2.2 + s.ordinal() * 1.4) * 4.0);
         AffineTransform at = g.getTransform();
         g.translate(x, y);
         g.scale(in, in);
         Path2D.Float tip = new Path2D.Float();
         tip.moveTo(-10.0F, h * 0.5F - 1.0F);
         tip.lineTo(10.0F, h * 0.5F - 1.0F);
         tip.lineTo(-3.0F, h * 0.5F + 17.0F);
         tip.closePath();
         strip(g, -w * 0.5F, -h * 0.5F, w, h, color(s));
         g.setColor(color(s));
         g.fill(tip);
         lean(g, f, Color.WHITE, s.label, 0.0F, size * 0.35F, 0);
         g.setTransform(at);
         float reach = this.wide ? 90.0F : 84.0F;
         this.hits.add(x - Math.max(w * 0.5F, 60.0F), y - h * 0.5F - 8.0F, Math.max(w, 120.0F), h + reach, () -> this.go(s));
      }

      this.small(g, this.vw - 78.0F, this.top, 1, () -> this.menu = true);
      if (t > 1.2 && t < 6.0) {
         loud(g, os.fonts.bold(26.0F), Color.WHITE, "Where to?", this.vw * 0.5F + (this.wide ? 26.0F : 0.0F), this.wide ? 470.0F : 960.0F, Math.min(1.0, Math.min(t - 1.2, 6.0 - t) * 2.0));
      }
   }

   private void go(Sport s) {
      this.sport = s;
      this.page = Page.VENUE;
      if (s == Sport.GOLF) {
         Hole.of(this.course, 0).prepare();
      } else if (s == Sport.KARTS) {
         KartPages.prepare(this.karts.place);
      }

      sound("entity.phantom.flap", 0.5, 1.0);
   }

   // ------------------------------------------------------------ before a game

   private void venue(Graphics2D g, PhoneOS os) {
      Sport s = this.sport;
      this.small(g, this.left, this.top, 0, () -> this.page = Page.ISLAND);
      this.small(g, this.vw - 78.0F, this.top, 1, () -> this.menu = true);
      double t = since(this.pageAt);
      float cx = this.wide ? 810.0F : this.vw * 0.5F;
      float y0 = this.wide ? 118.0F : 640.0F;
      loud(g, os.fonts.bold(this.wide ? 66.0F : 78.0F), Color.WHITE, s.label, cx, y0 - (this.wide ? 18.0F : 30.0F), Math.min(1.0, t * 3.0));
      List<Object[]> all = new ArrayList<>();
      if (s == Sport.KARTS) {
         int won = OssConfig.get().sportsBest(s.ordinal());
         all.add(new Object[]{"Race", LEVELS[this.level], (Runnable)() -> this.pick(Match.Rival.BOT)});
         all.add(new Object[]{"Race a friend", won == 0 ? "" : won + " won", (Runnable)() -> this.pick(Match.Rival.FRIEND)});
         all.add(new Object[]{"Time trial", "", (Runnable)() -> this.pick(Match.Rival.NONE)});
      } else {
         all.add(new Object[]{"Play the bot", LEVELS[this.level], (Runnable)() -> this.pick(Match.Rival.BOT)});
         all.add(new Object[]{"Play a friend", "", (Runnable)() -> this.pick(Match.Rival.FRIEND)});
         if (s != Sport.TENNIS) {
            all.add(new Object[]{"Alone", s == Sport.GOLF ? "" : best(s), (Runnable)() -> this.pick(Match.Rival.NONE)});
         }

         all.add(s == Sport.GOLF ? new Object[]{"Golf school", Integer.bitCount(OssConfig.get().golfLessons()) + " of " + Golf.LESSONS.length, (Runnable)() -> this.page = Page.SCHOOL} : new Object[]{"Practice", "", (Runnable)() -> this.start(s == Sport.TENNIS ? Match.Rival.BOT : Match.Rival.NONE, true)});
      }

      float w = this.wide ? 420.0F : 420.0F;
      float h = this.wide ? 66.0F : 72.0F;
      float gap = this.wide ? 13.0F : 15.0F;
      for (int i = 0; i < all.size(); i++) {
         Object[] c = all.get(i);
         float in = this.in(0.35 + i * 0.07);
         // Each a little further in, along the slant.
         float x = cx - w * 0.5F + (1.5F - i) * (h + gap) * LEAN + (1.0F - in) * 640.0F;
         float y = y0 + 14.0F + i * (h + gap);
         this.choice(g, os, (String)c[0], (String)c[1], x, y, w, h, i == 0 ? color(s) : PAPER, (Runnable)c[2]);
         if (i == 0) {
            // How strong: tapped from one to the next.
            this.hits.add(x + w - 140.0F, y, 140.0F, h, () -> {
               this.level = (this.level + 1) % 3;
               sound("ui.button.click", 0.3, 1.5 + this.level * 0.15);
            });
         }
      }
   }

   /** Who to play with is known; golf asks where, too. */
   private void pick(Match.Rival rival) {
      if (since(this.pageAt) < 0.5) {
         return;
      }

      this.with = rival;
      if (this.sport == Sport.GOLF) {
         this.page = Page.COURSE;
         this.courseAt = System.nanoTime();
         for (Hole.Course c : Hole.Course.values()) {
            Hole.of(c, 0).prepare();
         }
      } else if (this.sport == Sport.KARTS) {
         this.page = Page.COURSE;
      } else if (rival == Match.Rival.FRIEND) {
         this.page = Page.FRIENDS;
         this.scroll = 0.0F;
      } else {
         this.start(rival, false);
      }
   }

   private static final Color[] COURSE_COLORS = {new Color(0xE2A62B), new Color(0x2F7A45), new Color(0x1FA3C9)};

   /** Three courses; the one that is chosen is seen behind. */
   private void courses(Graphics2D g, PhoneOS os) {
      this.small(g, this.left, this.top, 0, () -> this.page = Page.VENUE);
      if (this.sport == Sport.KARTS) {
         this.karts.garage(g, os, this.with);
         return;
      }

      Hole.Course[] all = Hole.Course.values();
      float w = this.wide ? 312.0F : 440.0F;
      float h = this.wide ? 104.0F : 92.0F;
      for (int i = 0; i < all.length; i++) {
         Hole.Course c = all[i];
         boolean on = c == this.course;
         float in = this.in(0.1 + i * 0.07);
         float x = this.wide ? 84.0F + i * 326.0F : 36.0F + (1 - i) * h * LEAN;
         float y = this.wide ? 292.0F : 620.0F + i * (h + 14.0F);
         x += (1.0F - in) * 700.0F;
         strip(g, x, y, w, h, on ? COURSE_COLORS[i] : PAPER);
         lean(g, os.fonts.bold(30.0F), on ? Color.WHITE : INK, c.label, x + 34.0F, y + h * 0.5F - 2.0F, -1);
         lean(g, os.fonts.semibold(18.0F), on ? new Color(255, 255, 255, 225) : SOFT, c.line, x + 30.0F, y + h * 0.5F + 26.0F, -1);
         this.hits.add(x, y, w, h, () -> {
            if (this.course != c) {
               this.course = c;
               this.courseAt = System.nanoTime();
               sound("ui.button.click", 0.3, 1.4);
            }
         });
      }

      float in = this.in(0.35);
      float y = this.wide ? 418.0F : 952.0F;
      float x = (this.wide ? 250.0F : 36.0F) + (1.0F - in) * 700.0F;
      for (int i = 0; i < 2; i++) {
         boolean on = this.six == (i == 1);
         float bx = x + i * 116.0F;
         strip(g, bx, y, 112.0F, 62.0F, on ? INK : new Color(0xFF, 0xF6, 0xE2, 200));
         lean(g, os.fonts.bold(20.0F), on ? Color.WHITE : INK, i == 0 ? "3 holes" : "6 holes", bx + 56.0F, y + 38.0F, 0);
         int which = i;
         this.hits.add(bx, y - 4.0F, 112.0F, 70.0F, () -> this.six = which == 1);
      }

      this.choice(g, os, this.with == Match.Rival.FRIEND ? "Pick a friend" : "Play", null, x + 244.0F, y, this.wide ? 330.0F : 196.0F, 62.0F, color(Sport.GOLF), () -> {
         if (this.with == Match.Rival.FRIEND) {
            this.page = Page.FRIENDS;
            this.scroll = 0.0F;
         } else {
            this.start(this.with, false);
         }
      });
   }

   /** From the garage onto the grid. */
   void race() {
      if (this.with == Match.Rival.FRIEND) {
         this.page = Page.FRIENDS;
         this.scroll = 0.0F;
      } else {
         this.start(this.with, false);
      }
   }

   private static String best(Sport s) {
      int b = OssConfig.get().sportsBest(s.ordinal());
      return b == 0 ? "" : "Best " + b;
   }

   private void start(Match.Rival rival, boolean practice) {
      if (since(this.pageAt) < 0.5) {
         return;
      }

      Match m = sports().play(this.sport, rival, practice ? 0 : this.level, practice);
      if (m instanceof Golf g) {
         g.on(this.course, this.six ? 6 : 3);
      } else if (m instanceof Karts k) {
         k.on(this.karts.place, this.karts.model);
      }

      this.page = Page.GAME;
   }

   private void dim(Graphics2D g, double a) {
      g.setColor(new Color(0x10, 0x18, 0x2E, (int)Math.round(150.0 * a)));
      g.fill(new Rectangle2D.Float(0.0F, 0.0F, this.vw, this.vh));
   }

   private void friends(Graphics2D g, PhoneOS os) {
      this.dim(g, this.in(0.0));
      this.small(g, this.left, this.top, 0, () -> this.page = this.chooses() ? Page.COURSE : Page.VENUE);
      loud(g, os.fonts.bold(38.0F), Color.WHITE, "Who's in?", this.vw * 0.5F, this.top + 38.0F, 1.0);
      Comms comms = Comms.get();
      CommsStore store = comms.store();
      List<CommsStore.Contact> all = store == null ? List.of() : store.friends();
      float cx = this.vw * 0.5F + (this.wide ? 20.0F : 0.0F);
      if (all.isEmpty()) {
         loud(g, os.fonts.bold(24.0F), PAPER, "Add friends in Contacts or Air", cx, this.vh * 0.5F, 1.0);
         return;
      }

      float y0 = this.top + 80.0F;
      float row = 78.0F;
      Shape clip = g.getClip();
      g.clip(new Rectangle2D.Float(0.0F, y0 - 8.0F, this.vw, this.vh));
      this.scrollMax = Math.max(0.0F, all.size() * row - (this.low - y0));
      this.scroll = Math.max(0.0F, Math.min(this.scrollMax, this.scroll));
      for (int i = 0; i < all.size(); i++) {
         CommsStore.Contact c = all.get(i);
         float y = y0 + i * row - this.scroll;
         if (y < y0 - row || y > this.vh) {
            continue;
         }

         UUID id = UUID.fromString(c.uuid);
         boolean here = comms.verified(id);
         float x = cx - 215.0F;
         strip(g, x, y, 430.0F, 62.0F, here ? PAPER : new Color(0xFF, 0xF6, 0xE2, 150));
         Font f = os.fonts.thaiBold(25.0F);
         lean(g, f, INK, Ui.fit(g, f, c.name, 260.0F), x + 30.0F, y + 40.0F, -1);
         if (here) {
            g.setColor(new Color(0x2FB868));
            g.fill(new Ellipse2D.Float(x + 384.0F, y + 23.0F, 16.0F, 16.0F));
         }

         this.hits.add(x, Math.max(y0 - 8.0F, y), 430.0F, 62.0F, () -> sports().ask(id, this.sport, this.sport == Sport.KARTS ? this.karts.place.ordinal() : this.course.ordinal() + (this.six ? 3 : 0)));
      }

      g.setClip(clip);
   }

   private void school(Graphics2D g, PhoneOS os) {
      this.dim(g, this.in(0.0));
      this.small(g, this.left, this.top, 0, () -> this.page = Page.VENUE);
      loud(g, os.fonts.bold(38.0F), Color.WHITE, "Golf school", this.vw * 0.5F, this.top + 38.0F, 1.0);
      int done = OssConfig.get().golfLessons();
      for (int i = 0; i < Golf.LESSONS.length; i++) {
         Golf.Lesson l = Golf.LESSONS[i];
         int col = this.wide ? i / 3 : 0;
         int line = this.wide ? i % 3 : i;
         float w = this.wide ? 466.0F : 452.0F;
         float h = 108.0F;
         float x = (this.wide ? 88.0F + col * 488.0F : 30.0F) + (1.0F - this.in(i * 0.05)) * 600.0F;
         float y = (this.wide ? 106.0F : 170.0F) + line * (h + 18.0F);
         boolean ok = (done & 1 << i) != 0;
         strip(g, x, y, w, h, PAPER);
         g.setColor(ok ? new Color(0x2FB868) : INK);
         g.fill(slab(x, y, 84.0F, h));
         lean(g, os.fonts.bold(46.0F), Color.WHITE, "" + (i + 1), x + 42.0F, y + 70.0F, 0);
         lean(g, os.fonts.bold(27.0F), INK, l.title(), x + 98.0F, y + 48.0F, -1);
         lean(g, os.fonts.semibold(18.0F), SOFT, l.goal(), x + 92.0F, y + 79.0F, -1);
         int which = i;
         this.hits.add(x, y, w, h, () -> this.teach(which));
      }
   }

   private void teach(int which) {
      Match m = sports().play(Sport.GOLF, Match.Rival.NONE, 0, true);
      ((Golf)m).teach(which);
      this.page = Page.GAME;
   }

   // ------------------------------------------------------------ a game

   private void fresh(Match m) {
      this.was = m;
      this.counted = false;
      this.record = false;
      this.touched = false;
      this.word = "";
      this.bag = false;
      this.menu = false;
      this.card = false;
      this.mapped = false;
      this.fx.clear();
      this.stage.aimX = 0.0;
      this.stage.windup = 0.0;
      this.stage.tour = -1.0;
      this.tour = 0.0;
      this.tourHole = -1;
      this.turnWas = -1;
      this.aimX = 0.0;
      this.aimZ = 0.0;
      this.drag = Drag.NONE;
      this.guide = m instanceof Tennis;
      this.hints.fresh();
      if (m != null) {
         this.sport = m.sport;
      }

      if (m instanceof Karts k) {
         this.karts.fresh(k);
      }
   }

   /** The flight over a hole before it is played. */
   private void touring(Match m) {
      if (!(m instanceof Golf g) || g.lesson >= 0 || g.over) {
         this.tour = 0.0;
         if (this.stage != null) {
            this.stage.tour = -1.0;
         }

         if (m instanceof Golf g) {
            g.hole().prepare();
         }

         return;
      }

      if (this.tourHole != g.at) {
         this.tourHole = g.at;
         this.tour = TOUR;
         g.hole().prepare();
         if (g.at + 1 < g.holes) {
            Hole.of(g.course, g.at + 1).prepare();
         }
      }

      if (this.tour > 0.0) {
         if (g.hole().ready() && !this.menu) {
            this.tour -= this.dt;
         }

         this.stage.tour = this.tour > 0.0 ? 1.0 - this.tour / TOUR : -1.0;
      }
   }

   void say(String text, Color c) {
      this.word = text;
      this.wordColor = c == INK ? Color.WHITE : c;
      this.wordAt = System.nanoTime();
   }

   /** What the keys do from picture to picture. */
   private void input(Match m) {
      if (m instanceof Karts k) {
         this.karts.drive(k);
         return;
      }

      if (m instanceof Tennis t) {
         t.walk((this.keys[1] ? 1.0 : 0.0) - (this.keys[0] ? 1.0 : 0.0), (this.keys[2] ? 1.0 : 0.0) - (this.keys[3] ? 1.0 : 0.0));
      } else if (m instanceof Bowling b) {
         boolean mine = b.phase == Bowling.Phase.AIM && b.turn() == 0;
         double w = mine && this.drag == Drag.THROW ? Math.min(1.0, since(this.pressAt) / 0.35) : 0.0;
         this.stage.windup += (w - this.stage.windup) * Math.min(1.0, this.dt * 10.0);
         if (mine && (this.keys[0] || this.keys[1])) {
            this.stage.aimX = Math.max(-0.45, Math.min(0.45, this.stage.aimX + this.dt * 0.5 * (this.keys[1] ? 1.0 : -1.0)));
         }
      } else if (m instanceof Golf g && g.mine() && !this.bag && (this.keys[0] || this.keys[1])) {
         g.aim += this.dt * (g.club == Club.PUTTER ? 0.16 : 0.3) * (this.keys[1] ? 1.0 : -1.0);
      }
   }

   private void game(Graphics2D g, PhoneOS os, Match m) {
      if (this.bag && m instanceof Golf golf) {
         this.bagPage(g, os, golf);
         return;
      }

      if (this.mapped && m instanceof Golf golf && !golf.over && golf.hole().ready() && this.tour <= 0.0) {
         this.mapPage(g, os, golf);
         return;
      }

      this.mapped = false;
      if (this.guide && m instanceof Tennis) {
         this.guide(g, os);
         return;
      }

      if (this.turnWas != m.turn()) {
         this.turnWas = m.turn();
         this.turnAt = System.nanoTime();
      }

      if (!m.over && !(m instanceof Karts r && r.race != null && r.race.over()) && !(m instanceof Tennis && this.locksMouse()) && this.tour <= 0.0 && !this.card) {
         this.small(g, this.left, this.top, 1, () -> {
            this.letGo();
            this.menu = true;
         });
      }

      if (!m.over) {
         switch (m) {
            case Bowling b -> this.bowling(g, os, b);
            case Archery a -> this.archery(g, os, a);
            case Golf golf -> this.golf(g, os, golf);
            case Tennis t -> this.tennis(g, os, t);
            case Karts k -> this.karts.game(g, os, k);
            default -> {
            }
         }
      }

      this.hints.draw(g, os, m);
      if (m instanceof Karts k) {
         if (m.over) {
            this.karts.game(g, os, k);
         }
      } else {
         this.words(g, os, m);
      }

      if (m.over) {
         if (!(m instanceof Karts)) {
            this.result(g, os, m);
         }
      } else if (sports().friendLeft()) {
         this.dim(g, 1.0);
         loud(g, os.fonts.thaiBold(34.0F), Color.WHITE, Ui.fit(g, os.fonts.thaiBold(34.0F), Lang.f("{} left", m.friend), 420.0F), this.vw * 0.5F, this.vh * 0.5F - 40.0F, 1.0);
         this.choice(g, os, "OK", null, this.vw * 0.5F - 100.0F, this.vh * 0.5F, 200.0F, 62.0F, color(m.sport), this::leave);
      } else if (sports().friendAway()) {
         this.note(g, os, "Waiting for " + m.friend + "\u2026");
      }
   }

   /** One line at the bottom, for as long as it is needed. */
   private void note(Graphics2D g, PhoneOS os, String text) {
      if (this.hints.shows()) {
         return;
      }

      Font f = os.fonts.thaiBold(this.wide ? 23.0F : 24.0F);
      loud(g, f, Color.WHITE, Ui.fit(g, f, text, 470.0F), this.vw * 0.5F, this.wide ? 474.0F : 990.0F, 0.95);
   }

   /** Name and score of both, side by side; whose turn it is stands out. */
   private float score(Graphics2D g, PhoneOS os, Match m, String[] value) {
      float x = this.left + 66.0F;
      float w = this.wide ? 190.0F : m.players() == 2 ? 180.0F : 200.0F;
      for (int i = 0; i < m.players(); i++) {
         boolean on = m.turn() == i && m.players() == 2;
         strip(g, x, this.top, w, 46.0F, on ? color(m.sport) : PAPER);
         Font f = os.fonts.thaiBold(20.0F);
         lean(g, f, on ? Color.WHITE : INK, Ui.fit(g, f, this.name(m, i), w - 96.0F), x + 20.0F, this.top + 30.0F, -1);
         lean(g, os.fonts.bold(26.0F), on ? Color.WHITE : INK, value[i], x + w - 18.0F, this.top + 32.0F, 1);
         x += w + 4.0F;
      }

      return x;
   }

   /** What just happened, in big letters. */
   private void words(Graphics2D g, PhoneOS os, Match m) {
      double t = since(this.wordAt);
      if (this.word.isEmpty() || t > 1.7 || m.over) {
         return;
      }

      double in = Fx.over(t / 0.25);
      double out = 1.0 - Math.max(0.0, Math.min(1.0, (t - 1.35) / 0.35));
      float size = this.word.length() > 11 ? 46.0F : 74.0F;
      loud(g, os.fonts.bold((float)(size * (0.6 + 0.4 * in))), this.wordColor, this.word, this.vw * 0.5F, this.wide ? 170.0F : m.sport == Sport.ARCHERY ? 860.0F : 330.0F, out);
   }

   private String name(Match m, int who) {
      return who == 0 ? "You" : m.rival == Match.Rival.FRIEND ? m.friend : "Bot";
   }

   private void result(Graphics2D g, PhoneOS os, Match m) {
      double t = since(this.wordAt) - 0.7;
      if (t < 0.0) {
         return;
      }

      float in = Fx.out(t / 0.4);
      this.dim(g, in);
      this.hits.add(0.0F, 0.0F, this.vw, this.vh, () -> {
      });
      float cx = this.vw * 0.5F + (this.wide ? 26.0F : 0.0F);
      float y = this.wide ? 120.0F : 380.0F;
      boolean two = m.players() == 2;
      Font big = os.fonts.thaiBold(62.0F);
      String title = !two ? "Well played!" : m.winner == 0 ? "You win!" : m.winner == 1 ? Lang.f("{} wins", this.name(m, 1)) : "A draw";
      loud(g, big, m.winner == 0 || !two ? GOLD : Color.WHITE, Ui.fit(g, big, title, 460.0F), cx - (1.0F - in) * 500.0F, y, 1.0);
      float sy = y + 40.0F;
      for (int i = 0; i < m.players(); i++) {
         float w = two ? 216.0F : 260.0F;
         float x = (two ? cx - 222.0F + i * 228.0F : cx - 130.0F) + (1.0F - in) * 500.0F;
         strip(g, x, sy, w, 118.0F, i == m.winner || !two ? color(m.sport) : PAPER);
         Color c = i == m.winner || !two ? Color.WHITE : INK;
         Font f = os.fonts.thaiBold(20.0F);
         lean(g, f, c, Ui.fit(g, f, this.name(m, i), 150.0F), x + w * 0.5F + 8.0F, sy + 32.0F, 0);
         String s = m instanceof Golf golf ? golf.score(i) + "  (" + par(golf.toPar(i)) + ")" : "" + m.score(i);
         lean(g, os.fonts.bold(m instanceof Golf ? 44.0F : 62.0F), c, s, x + w * 0.5F - 4.0F, sy + 94.0F, 0);
      }

      if (this.record) {
         loud(g, os.fonts.bold(26.0F), GOOD, "Your new best", cx, sy + 162.0F, 1.0);
      }

      float by = sy + (this.wide ? 184.0F : 200.0F);
      if (sports().friendLeft()) {
         this.choice(g, os, "Done", null, cx - 110.0F, by, 220.0F, 68.0F, PAPER, this::leave);
      } else {
         int again = m.rival == Match.Rival.FRIEND ? sports().again() : 0;
         this.choice(g, os, "Done", null, cx - 222.0F, by, 216.0F, 68.0F, PAPER, this::leave);
         this.choice(g, os, again == 1 ? "Waiting\u2026" : again == 2 ? "They're in!" : "Again", null, cx + 6.0F, by, 216.0F, 68.0F, color(m.sport), () -> {
            sports().playAgain();
         });
      }
   }

   private static String par(int d) {
      return d == 0 ? "E" : d > 0 ? "+" + d : "" + d;
   }

   // ------------------------------------------------------------ bowling

   private void bowling(Graphics2D g, PhoneOS os, Bowling b) {
      if (!b.practice) {
         this.score(g, os, b, b.players() == 2 ? new String[]{"" + b.score(0), "" + b.score(1)} : new String[]{"" + b.score(0)});
         this.hits.add(this.left + 66.0F, this.top, 370.0F, 50.0F, () -> this.sheet = !this.sheet);
         if (this.sheet || b.phase == Bowling.Phase.AIM && since(this.turnAt) < 1.8 && b.frameOf(b.turn()) > 0) {
            this.sheet(g, os, b, b.turn());
         }
      }

      if (b.phase != Bowling.Phase.AIM) {
         return;
      }

      if (Integer.bitCount(b.standing & 1023) < 10) {
         this.pins(g, b, this.wide ? this.vw - 70.0F : this.vw - 66.0F, this.wide ? this.top : this.top + 74.0F);
      }

      if (b.turn() != 0) {
         return;
      }

      if (this.drag == Drag.THROW && this.trail.size() > 1) {
         // The way the finger went: this is how the ball will turn.
         g.setStroke(new BasicStroke(12.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
         for (int i = 1; i < this.trail.size(); i++) {
            float[] p = this.trail.get(i - 1);
            float[] q = this.trail.get(i);
            g.setColor(alpha(color(Sport.BOWLING), 0.25 + 0.6 * i / this.trail.size()));
            g.draw(new Line2D.Float(p[0], p[1], q[0], q[1]));
         }
      }

      if (!this.touched) {
         this.note(g, os, "Flick up to bowl, bend it for spin");
      }
   }

   /** The ten frames of one player, on one strip. */
   private void sheet(Graphics2D g, PhoneOS os, Bowling b, int who) {
      float w = 452.0F;
      float x = this.wide ? this.left + 66.0F : 30.0F;
      float y = this.top + 58.0F;
      strip(g, x, y, w, 56.0F, PAPER);
      float c = (w - 24.0F) / 10.0F;
      for (int i = 0; i < 10; i++) {
         float fx = x + 10.0F + i * c;
         if (b.frameOf(who) == i) {
            g.setColor(new Color(0xFFD8C2));
            g.fill(slab(fx, y, c + 10.0F, 56.0F));
         }

         String[] t = b.frame(who, i);
         lean(g, os.fonts.bold(i == 9 ? 13.0F : 17.0F), INK, t[0] + (t[1].isEmpty() ? "" : " " + t[1]) + (t[2].isEmpty() ? "" : " " + t[2]), fx + c * 0.5F + 6.0F, y + 23.0F, 0);
         lean(g, os.fonts.semibold(14.0F), SOFT, t[3], fx + c * 0.5F, y + 46.0F, 0);
      }
   }

   /** Which pins stand, seen from above. */
   private void pins(Graphics2D g, Bowling b, float x, float y) {
      int i = 0;
      for (int row = 0; row < 4; row++) {
         for (int k = 0; k <= row; k++, i++) {
            float px = x + (k - row * 0.5F) * 21.0F;
            float py = y + 62.0F - row * 19.0F;
            boolean on = (b.standing & 1 << i) != 0;
            g.setColor(new Color(0x17, 0x20, 0x3A, on ? 200 : 80));
            g.fill(new Ellipse2D.Float(px - 9.0F, py - 9.0F, 18.0F, 18.0F));
            if (on) {
               g.setColor(Color.WHITE);
               g.fill(new Ellipse2D.Float(px - 6.5F, py - 6.5F, 13.0F, 13.0F));
            }
         }
      }
   }

   // ------------------------------------------------------------ archery

   private void archery(Graphics2D g, PhoneOS os, Archery a) {
      if (!a.practice) {
         this.score(g, os, a, a.players() == 2 ? new String[]{"" + a.score(0), "" + a.score(1)} : new String[]{"" + a.score(0)});
         // The twelve arrows of whoever shoots, as beads.
         int who = a.turn();
         for (int i = 0; i < 12; i++) {
            float x = this.left + 78.0F + i * 18.0F + i / 3 * 7.0F;
            float y = this.top + 68.0F;
            boolean done = i < a.shots(who);
            int p = a.points(who)[i];
            g.setColor(new Color(0x17, 0x20, 0x3A, done ? 220 : 90));
            g.fill(new Ellipse2D.Float(x - 8.0F, y - 8.0F, 16.0F, 16.0F));
            if (done) {
               g.setColor(p > 10 ? GOOD : p >= 9 ? GOLD : p >= 7 ? new Color(0xE0382E) : p >= 5 ? new Color(0x3F8FE0) : p >= 3 ? new Color(0x555B68) : new Color(0xD8DCE2));
               g.fill(new Ellipse2D.Float(x - 5.5F, y - 5.5F, 11.0F, 11.0F));
            }
         }
      }

      this.wind(g, os, a.wind, 0.0, Math.round(a.far()) + " m");
      if (a.phase != Archery.Phase.AIM || a.turn() != 0) {
         return;
      }

      if (a.drawing) {
         // The sight in the middle, and how far the bow is drawn.
         float cx = this.vw * 0.5F;
         float cy = this.vh * 0.5F;
         float r = 24.0F + (float)(1.0 - a.drawn) * 40.0F + (float)a.breath() * 22.0F;
         double tired = Math.max(0.0, Math.min(1.0, (a.held - Archery.CALM) / 2.2));
         Color c = tired > 0.0 ? new Color(255, (int)(210 - 120 * tired), (int)(87 + 20 * tired)) : a.drawn >= 1.0 && a.breath() < 0.22 ? GOOD : Color.WHITE;
         for (int pass = 0; pass < 2; pass++) {
            g.setStroke(new BasicStroke(pass == 0 ? 8.0F : 3.5F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(pass == 0 ? new Color(0x17, 0x20, 0x3A, 110) : c);
            g.draw(new Ellipse2D.Float(cx - r, cy - r, r * 2.0F, r * 2.0F));
            for (int i = 0; i < 4; i++) {
               double q = i * Math.PI / 2.0;
               g.draw(new Line2D.Double(cx + Math.cos(q) * (r + 4.0), cy + Math.sin(q) * (r + 4.0), cx + Math.cos(q) * (r + 18.0), cy + Math.sin(q) * (r + 18.0)));
            }
         }

         g.fill(new Ellipse2D.Float(cx - 3.5F, cy - 3.5F, 7.0F, 7.0F));
      } else if (!this.touched) {
         this.note(g, os, "Hold. Let go when it is green");
      } else if (a.golden()) {
         this.note(g, os, "Golden apple on the left: 15");
      }
   }

   /** Where the wind blows, seen in the direction one looks: x to the right, z ahead. A wind sock in one strip. */
   private void wind(Graphics2D g, PhoneOS os, double wx, double wz, String more) {
      float w = 154.0F;
      float x = this.vw - w - 20.0F;
      float y = this.wide ? this.top : this.top + 58.0F;
      strip(g, x, y, w, 46.0F, INK);
      double v = Math.hypot(wx, wz);
      float cx = x + 30.0F;
      float cy = y + 23.0F;
      if (v > 0.05) {
         Color c = v > 5.0 ? new Color(0xFF6A55) : v > 2.5 ? GOLD : GOOD;
         AffineTransform at = g.getTransform();
         g.translate(cx, cy);
         g.rotate(Math.atan2(wx, wz) + Math.sin(this.now * 5.0) * 0.05);
         double len = 15.0 + Math.sin(this.now * 6.0) * 1.2;
         Path2D.Double p = new Path2D.Double();
         p.moveTo(0.0, -len);
         p.lineTo(11.0, 3.0);
         p.lineTo(4.0, 1.0);
         p.lineTo(4.0, len);
         p.lineTo(-4.0, len);
         p.lineTo(-4.0, 1.0);
         p.lineTo(-11.0, 3.0);
         p.closePath();
         g.setColor(c);
         g.fill(p);
         g.setTransform(at);
      }

      lean(g, os.fonts.bold(18.0F), Color.WHITE, v > 0.05 ? String.format(Locale.ROOT, "%.1f m/s", v) : "Calm", x + w - 14.0F, y + 30.0F, 1);
      if (more != null) {
         loud(g, os.fonts.bold(20.0F), Color.WHITE, more, x + w * 0.5F, y + 74.0F, 1.0);
      }
   }

   // ------------------------------------------------------------ golf

   private static String yards(double metres) {
      return Math.round(metres * YARD) + " yd";
   }

   private static String rolls(double metres) {
      return String.format(Locale.ROOT, "%.1f yd", metres * YARD);
   }

   private void golf(Graphics2D g, PhoneOS os, Golf m) {
      Hole h = m.hole();
      if (this.tour > 0.0 || this.card) {
         this.holeCard(g, os, m, h);
         return;
      }

      double sin = Math.sin(m.aim);
      double cos = Math.cos(m.aim);
      boolean pulling = m.pull > 0.0 && m.turn() == 0;
      if (m.lesson >= 0) {
         Golf.Lesson l = Golf.LESSONS[m.lesson];
         if (!pulling && m.phase == Golf.Phase.AIM) {
            float x = this.left + 66.0F;
            float w = 392.0F;
            strip(g, x, this.top, w, 138.0F, PAPER);
            lean(g, os.fonts.bold(21.0F), new Color(0x1F8A4C), l.goal(), x + 30.0F, this.top + 32.0F, -1);
            for (int i = 0; i < 3; i++) {
               lean(g, os.fonts.semibold(17.0F), INK, l.text()[i], x + 25.0F - i * 5.0F, this.top + 62.0F + i * 25.0F, -1);
            }
         }
      } else {
         this.score(g, os, m, m.players() == 2 ? new String[]{m.strokes(0, m.at) + " (" + par(m.toPar(0)) + ")", m.strokes(1, m.at) + " (" + par(m.toPar(1)) + ")"} : new String[]{m.strokes(0, m.at) + " (" + par(m.toPar(0)) + ")"});
      }

      AffineTransform at = g.getTransform();
      if (m.lesson >= 0 && !this.wide) {
         g.translate(0.0, 96.0);
      }

      this.wind(g, os, m.windX * cos - m.windZ * sin, m.windX * sin + m.windZ * cos, null);
      g.setTransform(at);
      if (m.lesson < 0) {
         // Which hole; a tap shows its card again.
         float x = this.wide ? this.vw - 320.0F : this.left;
         float y = this.wide ? this.top : this.top + 58.0F;
         strip(g, x, y, 136.0F, 46.0F, PAPER);
         lean(g, os.fonts.bold(18.0F), INK, "Hole " + (m.at + 1), x + 18.0F, y + 30.0F, -1);
         lean(g, os.fonts.semibold(15.0F), SOFT, "Par " + h.par, x + 124.0F, y + 29.0F, 1);
         this.hits.add(x, y, 136.0F, 46.0F, () -> this.card = true);
         if (!pulling && h.ready()) {
            // The hole itself, small: a tap makes it as large as the screen.
            int mw = this.wide ? 116 : 104;
            int mh = this.wide ? 150 : 158;
            float mx = x + (this.wide ? 10.0F : 8.0F);
            float my = y + 64.0F;
            this.map.small(g, m, mx, my, mw, mh, false, this.now);
            this.hits.add(mx - 8.0F, my - 8.0F, mw + 16.0F, mh + 16.0F, () -> {
               this.letGo();
               this.mapped = true;
               this.touched = true;
            });
         }
      }

      if (m.phase == Golf.Phase.FLY || m.phase == Golf.Phase.REST) {
         float y = this.wide ? 466.0F : 960.0F;
         if (m.phase == Golf.Phase.FLY) {
            // Only how well it was measured. How far it went is said when it lies still.
            if (m.turn() == 0 && m.touch > 0 && m.t < 2.2) {
               double a = Math.min(1.0, (2.2 - m.t) / 0.4);
               loud(g, os.fonts.bold(m.touch == 1 ? 58.0F : 40.0F), m.touch == 1 ? GOLD : Color.WHITE, m.touch == 1 ? "Perfect!" : m.touch == 2 ? "Too hard" : "Too soft", this.vw * 0.5F, this.wide ? 190.0F : 400.0F, a);
            }
         } else {
            loud(g, os.fonts.bold(m.said.length() > 12 ? 44.0F : 60.0F), m.passed || m.in(m.turn()) ? GOLD : Color.WHITE, m.said, this.vw * 0.5F, this.wide ? 190.0F : 400.0F, 1.0);
            if (m.club != Club.PUTTER) {
               strip(g, this.vw * 0.5F - 120.0F, y - 48.0F, 240.0F, 66.0F, PAPER);
               lean(g, os.fonts.bold(42.0F), INK, yards(m.flew), this.vw * 0.5F, y, 0);
            }

            if (m.passed) {
               this.passed(g, os, m);
            }
         }

         return;
      }

      if (m.turn() == 1 || m.phase == Golf.Phase.SWING) {
         return;
      }

      this.flagMark(g, os, m);
      if (pulling) {
         this.power(g, os, m);
         return;
      }

      float y = this.clubs(g, os, m);
      if (!this.touched && !this.hints.shows()) {
         loud(g, os.fonts.bold(22.0F), Color.WHITE, "Pull down. Stop just right: dead straight", this.vw * 0.5F, y - 24.0F, 0.95);
      }
   }

   /** The strip with the club, and what can be changed about the stroke. Returns where it begins. */
   private float clubs(Graphics2D g, PhoneOS os, Golf m) {
      // The club in the hand, how far it goes from here, and where the ball is met.
      Club c = m.club;
      Hole.Ground ground = m.ground(0);
      boolean deep = ground == Hole.Ground.ROUGH || ground == Hole.Ground.SAND;
      float w = 330.0F;
      float x = this.wide ? this.vw * 0.5F - 190.0F : 26.0F;
      float y = this.wide ? 420.0F : 936.0F;
      strip(g, x, y, w, 64.0F, PAPER);
      this.arrow(g, x + 34.0F, y + 32.0F, -1);
      this.arrow(g, x + w - 32.0F, y + 32.0F, 1);
      lean(g, os.fonts.bold(24.0F), INK, c.label, x + w * 0.5F + 3.0F, y + 29.0F, 0);
      lean(g, os.fonts.semibold(17.0F), deep ? new Color(0xC2452B) : SOFT, yards(c == Club.PUTTER ? m.reach() : c.carry * m.lies(c, ground)) + (deep ? "  \u00b7  " + ground.label : ""), x + w * 0.5F - 3.0F, y + 52.0F, 0);
      this.hits.add(x + 62.0F, y, w - 124.0F, 64.0F, () -> {
         this.bag = true;
         this.head = false;
         this.bagFresh = true;
      });
      this.hits.add(x - 8.0F, y - 6.0F, 70.0F, 76.0F, () -> this.club(m, -1));
      this.hits.add(x + w - 62.0F, y - 6.0F, 70.0F, 76.0F, () -> this.club(m, 1));
      if (c != Club.PUTTER) {
         float bx = x + w + 62.0F;
         float by = y + 32.0F;
         g.setColor(new Color(0x17, 0x20, 0x3A, 120));
         g.fill(new Ellipse2D.Float(bx - 32.0F, by - 28.0F, 72.0F, 72.0F));
         g.setColor(Color.WHITE);
         g.fill(new Ellipse2D.Float(bx - 36.0F, by - 36.0F, 72.0F, 72.0F));
         g.setColor(new Color(0xF2402E));
         g.fill(new Ellipse2D.Float(bx - 9.0F, by - 9.0F + (float)m.strike * 20.0F, 18.0F, 18.0F));
         if (Math.abs(m.strike) > 0.3) {
            loud(g, os.fonts.bold(19.0F), Color.WHITE, m.strike > 0.3 ? "High" : "Low", bx + 62.0F, by + 7.0F, 1.0);
         }

         this.hits.add(bx - 42.0F, by - 42.0F, 84.0F, 84.0F, () -> m.strike = m.strike > 0.3 ? -0.8 : m.strike < -0.3 ? 0.0 : 0.8);
      }

      return y;
   }

   /** The hole from above and what one has to know about it, while the camera flies over it. */
   private void holeCard(Graphics2D g, PhoneOS os, Golf m, Hole h) {
      double t = this.card ? 1.0 : Math.min(1.0, (TOUR - this.tour) / 0.35);
      double out = this.card ? 1.0 : Math.min(1.0, this.tour / 0.3);
      float in = Fx.out(t) * (float)out;
      this.hits.add(0.0F, 0.0F, this.vw, this.vh, () -> {
         this.card = false;
      this.mapped = false;
         this.tour = 0.0;
         this.stage.tour = -1.0;
      });
      float w = this.wide ? 330.0F : 420.0F;
      float x = (this.wide ? 90.0F : 40.0F) - (1.0F - in) * 600.0F;
      float y = this.wide ? 44.0F : 116.0F;
      strip(g, x + 14.0F, y, 150.0F, 44.0F, color(Sport.GOLF));
      lean(g, os.fonts.bold(24.0F), Color.WHITE, "Hole " + (m.at + 1), x + 89.0F, y + 31.0F, 0);
      strip(g, x, y + 40.0F, w, 74.0F, PAPER);
      Font f = os.fonts.bold(36.0F);
      lean(g, f, INK, Ui.fit(g, f, h.name, w - 50.0F), x + 30.0F, y + 90.0F, -1);
      strip(g, x - 14.0F, y + 118.0F, 130.0F, 62.0F, INK);
      lean(g, os.fonts.bold(30.0F), Color.WHITE, "Par " + h.par, x + 51.0F, y + 160.0F, 0);
      strip(g, x + 108.0F, y + 118.0F, 170.0F, 62.0F, GOLD);
      lean(g, os.fonts.bold(34.0F), INK, yards(h.length()), x + 193.0F, y + 161.0F, 0);
      strip(g, x - 26.0F, y + 190.0F, 206.0F, 40.0F, PAPER);
      double v = m.wind();
      lean(g, os.fonts.bold(19.0F), INK, v > 0.05 ? String.format(Locale.ROOT, "Wind %.1f m/s", v) : "No wind", x + 77.0F, y + 217.0F, 0);
      if (h.ready()) {
         this.map.small(g, m, (this.wide ? this.vw - 326.0F : 232.0F) + (1.0F - in) * 400.0F, this.wide ? 40.0F : 580.0F, this.wide ? 280 : 250, this.wide ? 420 : 400, false, this.now);
      }
   }

   /** The hole from above, over the whole screen: the wind, the club, and where a full swing with it goes. */
   private void mapPage(Graphics2D g, PhoneOS os, Golf m) {
      Hole h = m.hole();
      boolean there = this.atlas.full(g, m, Math.round(this.vw), Math.round(this.vh), this.wide, this.now);
      // The top a little darker, for what is written there.
      g.setPaint(new java.awt.GradientPaint(0.0F, 0.0F, new Color(0x17, 0x20, 0x3A, 130), 0.0F, 150.0F, new Color(0x17, 0x20, 0x3A, 0)));
      g.fill(new Rectangle2D.Float(0.0F, 0.0F, this.vw, 150.0F));
      this.small(g, this.left, this.top, 0, () -> this.mapped = false);
      strip(g, this.left + 70.0F, this.top, 190.0F, 46.0F, PAPER);
      lean(g, os.fonts.bold(18.0F), INK, "Hole " + (m.at + 1), this.left + 88.0F, this.top + 30.0F, -1);
      lean(g, os.fonts.bold(20.0F), new Color(0xC2452B), m.left(0) < 20.0 ? rolls(m.left(0)) : yards(m.left(0)), this.left + 246.0F, this.top + 30.0F, 1);
      // The arrow points the way the wind goes on this map.
      this.wind(g, os, this.wide ? m.windZ : m.windX, this.wide ? -m.windX : m.windZ, null);
      if (!there || !m.mine()) {
         return;
      }

      float y = this.clubs(g, os, m);
      double[][] way = this.atlas.flown(m);
      double[] end = way[way.length - 1];
      double rest = Math.hypot(end[0] - h.cupX, end[1] - h.cupZ);
      boolean putt = m.club == Club.PUTTER;
      float cx = this.vw * 0.5F;
      strip(g, cx - 190.0F, y - 62.0F, 380.0F, 46.0F, INK);
      lean(g, os.fonts.semibold(17.0F), Color.WHITE, end[2] > 1.0 ? "Lost ball" : "Full swing", cx - 170.0F, y - 33.0F, -1);
      double far = Math.hypot(end[0] - m.lie[0][0], end[1] - m.lie[0][1]);
      lean(g, os.fonts.bold(19.0F), end[2] > 1.0 ? BAD : GOLD, putt ? rolls(far) : yards(far), cx + 40.0F, y - 32.0F, 1);
      lean(g, os.fonts.semibold(17.0F), Color.WHITE, "\u2691 " + (rest < 20.0 ? rolls(rest) : yards(rest)), cx + 172.0F, y - 33.0F, 1);
      if (this.drag != Drag.MAP) {
         loud(g, os.fonts.bold(20.0F), Color.WHITE, "Drag on the map to aim", cx, y - 80.0F, 0.95);
      }
   }

   private void arrow(Graphics2D g, float x, float y, int way) {
      g.setColor(INK);
      Path2D.Float p = new Path2D.Float();
      p.moveTo(x + way * 8.0F, y);
      p.lineTo(x - way * 6.0F, y - 11.0F);
      p.lineTo(x - way * 6.0F, y + 11.0F);
      p.closePath();
      g.fill(p);
   }

   private void club(Golf m, int by) {
      Club[] all = Club.values();
      int i = m.club.ordinal();
      do {
         i = Math.floorMod(i + by, all.length);
      } while (!m.usable(all[i], m.ground(0)));
      m.choose(all[i]);
      sound("item.armor.equip_iron", 0.4, 1.4);
   }

   private void passed(Graphics2D g, PhoneOS os, Golf m) {
      m.t = Math.min(m.t, 0.9);
      if (m.t < 0.85) {
         return;
      }

      int next = m.lesson + 1;
      boolean more = next < Golf.LESSONS.length;
      float cx = this.vw * 0.5F;
      float y = this.wide ? 250.0F : 780.0F;
      this.choice(g, os, "Lessons", null, cx - 222.0F, y, 216.0F, 68.0F, PAPER, this::leave);
      this.choice(g, os, more ? "Next" : "Play", null, cx + 6.0F, y, 216.0F, 68.0F, color(Sport.GOLF), () -> {
         if (more) {
            this.teach(next);
         } else {
            sports().play(Sport.GOLF, Match.Rival.BOT, this.level, false);
         }
      });
   }

   /** Over the flag: how far it is, and up or down. */
   private void flagMark(Graphics2D g, PhoneOS os, Golf m) {
      Hole h = m.hole();
      double far = m.left(0);
      double[] p = this.stage.project(h.cupX, h.height(h.cupX, h.cupZ) + 2.6 * Math.max(1.0, Math.min(3.2, far / 45.0) * 0.8), h.cupZ);
      if (p == null || p[0] * 2.0 < 20.0 || p[0] * 2.0 > this.vw - 20.0) {
         return;
      }

      float x = (float)Math.max(70.0, Math.min(this.vw - 70.0, p[0] * 2.0));
      float y = (float)Math.max(this.top + 140.0, p[1] * 2.0 - 12.0);
      double up = h.height(h.cupX, h.cupZ) - h.height(m.lie[0][0], m.lie[0][1]);
      String text = far < 20.0 ? rolls(far) : yards(far);
      if (Math.abs(up) > (far < 20.0 ? 0.05 : 0.9)) {
         text += (up > 0.0 ? " \u2191" : " \u2193") + (far < 20.0 ? String.format(Locale.ROOT, "%.0f cm", Math.abs(up) * 100.0) : Math.round(Math.abs(up)) + " m");
      }

      loud(g, os.fonts.bold(24.0F), Color.WHITE, text, x, y - 6.0F, 1.0);
   }

   private void power(Graphics2D g, PhoneOS os, Golf m) {
      float h = this.wide ? 300.0F : 380.0F;
      float x = this.vw - 66.0F - h * LEAN;
      float y = this.wide ? 130.0F : 520.0F;
      float w = 34.0F + h * LEAN;
      g.setColor(new Color(0x17, 0x20, 0x3A, 170));
      g.fill(slab(x, y, w, h));
      double p = Math.min(1.0, m.pull / 1.12);
      Color c = m.pull > 1.0 ? BAD : m.pull > 0.85 ? GOLD : GOOD;
      float len = (float)(h * p);
      Shape clip = g.getClip();
      g.clip(new Rectangle2D.Float(0.0F, y + h - len, this.vw, len));
      g.setColor(c);
      g.fill(slab(x, y, w, h));
      g.setClip(clip);
      // A quarter, a half, three quarters, all of it. How far that goes is for the player to judge.
      for (int i = 1; i <= 4; i++) {
         float ty = y + h - (float)(h * i * 0.25 / 1.12);
         float tx = x + (y + h - ty) * LEAN;
         g.setColor(new Color(255, 255, 255, i == 4 ? 255 : 190));
         g.fill(slab(tx - (i == 4 ? 8.0F : 0.0F), ty - 2.0F, i == 4 ? 50.0F : i == 2 ? 34.0F : 20.0F, 4.0F));
      }

      if (m.club != Club.PUTTER && Math.abs(m.bend) > 0.08) {
         loud(g, os.fonts.bold(24.0F), GOLD, m.bend < 0.0 ? "\u2190 Draw" : "Fade \u2192", x - 70.0F, y + h, 1.0);
      }
   }

   /** The clubs in 3D, and what each is for. */
   private void bagPage(Graphics2D g, PhoneOS os, Golf m) {
      Club c = m.club;
      this.small(g, this.left, this.top, 0, () -> this.bag = false);
      float cx = this.wide ? 800.0F : this.vw * 0.5F;
      float y = this.wide ? 96.0F : 690.0F;
      loud(g, os.fonts.bold(44.0F), Color.WHITE, c.label, cx, y, 1.0);
      Font f = os.fonts.semibold(19.0F);
      Ui.center(g, f, PAPER, Ui.fit(g, f, c.about, 460.0F), cx, y + 36.0F);
      boolean putt = c == Club.PUTTER;
      String[][] facts = {{putt ? "rolls" : yards(c.carry), "distance"}, {(c.loft == Math.rint(c.loft) ? "" + (int)c.loft : "" + c.loft) + "\u00b0", "loft"}, {putt ? "rolls" : c.spin > 0.75 ? "at once" : c.spin > 0.55 ? "soon" : "runs on", "stops"}};
      for (int i = 0; i < 3; i++) {
         float x = cx - 226.0F + i * 152.0F;
         strip(g, x, y + 62.0F, 146.0F, 76.0F, PAPER);
         lean(g, os.fonts.bold(25.0F), INK, facts[i][0], x + 76.0F, y + 98.0F, 0);
         lean(g, os.fonts.semibold(15.0F), SOFT, facts[i][1], x + 68.0F, y + 124.0F, 0);
      }

      float by = y + 158.0F;
      strip(g, cx - 226.0F, by, 70.0F, 64.0F, PAPER);
      this.arrow(g, cx - 192.0F, by + 32.0F, -1);
      strip(g, cx + 154.0F, by, 70.0F, 64.0F, PAPER);
      this.arrow(g, cx + 188.0F, by + 32.0F, 1);
      this.hits.add(cx - 232.0F, by, 80.0F, 70.0F, () -> this.club(m, -1));
      this.hits.add(cx + 150.0F, by, 80.0F, 70.0F, () -> this.club(m, 1));
      this.choice(g, os, "Take it", null, cx - 146.0F, by, 292.0F, 64.0F, color(Sport.GOLF), () -> this.bag = false);
      this.hits.add(this.wide ? 90.0F : 40.0F, this.wide ? 90.0F : 160.0F, this.wide ? 420.0F : 430.0F, this.wide ? 380.0F : 460.0F, () -> this.head = !this.head);
   }

   // ------------------------------------------------------------ tennis

   void key(Graphics2D g, PhoneOS os, String s, float x, float y, float w) {
      g.setColor(INK);
      g.fill(Ui.round(x, y + 5.0F, w, 44.0F, 10.0F));
      g.setColor(Color.WHITE);
      g.fill(Ui.round(x, y, w, 43.0F, 10.0F));
      Ui.center(g, os.fonts.bold(19.0F), INK, s, x + w * 0.5F, y + 29.0F);
   }

   void mouse(Graphics2D g, float x, float y, int button) {
      g.setColor(INK);
      g.fill(Ui.round(x - 3.0F, y - 3.0F, 40.0F, 56.0F, 38.0F));
      g.setColor(Color.WHITE);
      g.fill(Ui.round(x, y, 34.0F, 50.0F, 34.0F));
      Shape clip = g.getClip();
      if (button > 0) {
         g.clip(new Rectangle2D.Float(button == 1 ? x : x + 18.0F, y, 16.0F, 21.0F));
         g.setColor(new Color(0xFF5A4E));
         g.fill(Ui.round(x, y, 34.0F, 50.0F, 34.0F));
         g.setClip(clip);
      }

      g.setColor(INK);
      g.fill(new Rectangle2D.Float(x + 16.0F, y, 2.0F, 21.0F));
      g.fill(new Rectangle2D.Float(x, y + 21.0F, 34.0F, 2.0F));
   }

   /** What the keys do, before the first ball. */
   private void guide(Graphics2D g, PhoneOS os) {
      this.dim(g, this.in(0.0));
      float w = 432.0F;
      float cx = this.vw * 0.5F + (this.wide ? 26.0F : 0.0F);
      float row = this.wide ? 66.0F : 84.0F;
      float y0 = this.wide ? 88.0F : 270.0F;
      loud(g, os.fonts.bold(44.0F), Color.WHITE, "How to play", cx, y0 - 26.0F, 1.0);
      String[] what = {"Run", "Aim", "Hit and serve", "Jump, smash", "Dash"};
      for (int i = 0; i < 5; i++) {
         float x = cx - w * 0.5F + (2 - i) * row * LEAN + (1.0F - this.in(0.08 + i * 0.06)) * 700.0F;
         float y = y0 + i * row;
         strip(g, x, y, w, row - 8.0F, PAPER);
         float ky = y + (row - 8.0F) * 0.5F - 24.0F;
         switch (i) {
            case 0 -> {
               for (int k = 0; k < 4; k++) {
                  this.key(g, os, "WASD".substring(k, k + 1), x + 22.0F + k * 41.0F, ky, 37.0F);
               }
            }
            case 1 -> this.mouse(g, x + 87.0F, ky, 0);
            case 2 -> this.mouse(g, x + 87.0F, ky, 1);
            case 3 -> this.key(g, os, "Space", x + 44.0F, ky, 120.0F);
            default -> {
               this.key(g, os, "Shift", x + 28.0F, ky, 88.0F);
               this.mouse(g, x + 134.0F, ky, 2);
            }
         }

         lean(g, os.fonts.bold(25.0F), INK, what[i], x + 206.0F, y + (row - 8.0F) * 0.5F + 9.0F, -1);
      }

      loud(g, os.fonts.bold(28.0F), GOLD, "Click to start", cx, y0 + 5.0F * row + (this.wide ? 34.0F : 60.0F), 0.7 + 0.3 * Math.sin(this.now * 4.0));
      Ui.center(g, os.fonts.semibold(16.0F), PAPER, "Esc lets go of the mouse", cx, y0 + 5.0F * row + (this.wide ? 60.0F : 94.0F));
      this.hits.add(0.0F, 0.0F, this.vw, this.vh, () -> this.guide = false);
   }

   private void tennis(Graphics2D g, PhoneOS os, Tennis t) {
      if (t.practice || t.phase == Tennis.Phase.RALLY || t.phase == Tennis.Phase.TOSS) {
         // Nothing on the picture while the ball is in play.
         return;
      }

      float w = 186.0F;
      float x = this.vw * 0.5F - w;
      for (int i = 0; i < 2; i++) {
         boolean on = t.server() == i;
         strip(g, x + i * (w + 4.0F) - 2.0F, this.top, w, 50.0F, on ? color(Sport.TENNIS) : PAPER);
         Color c = on ? Color.WHITE : INK;
         Font f = os.fonts.thaiBold(19.0F);
         float bx = x + i * (w + 4.0F);
         lean(g, f, c, Ui.fit(g, f, this.name(t, i), 70.0F), bx + 18.0F, this.top + 32.0F, -1);
         lean(g, os.fonts.bold(18.0F), c, "" + t.score(i), bx + 104.0F, this.top + 32.0F, 0);
         lean(g, os.fonts.bold(28.0F), on ? GOLD : new Color(0x2E6FD8), t.points(i), bx + w - 16.0F, this.top + 34.0F, 1);
      }

      int ms = sports().trip();
      if (ms >= 0 && !t.over) {
         // How far away the friend's phone is.
         float px = this.vw * 0.5F - 44.0F;
         strip(g, px, this.top + 56.0F, 88.0F, 26.0F, PAPER);
         g.setColor(ms < 80 ? GOOD : ms <= 160 ? GOLD : BAD);
         g.fill(new java.awt.geom.Ellipse2D.Float(px + 12.0F, this.top + 64.0F, 10.0F, 10.0F));
         lean(g, os.fonts.bold(15.0F), INK, ms + " ms", px + 27.0F, this.top + 74.0F, -1);
      }
   }

   // ------------------------------------------------------------ questions

   private void questions(Graphics2D g, PhoneOS os, Sports s) {
      if (s.askerName() != null) {
         boolean far = Sports.far(s.askerSport(), s.askerPing());
         this.sheet(g, os, s.askerName(), Lang.t(s.askerSport().label) + "?" + (far ? "\n" + Lang.f("High ping ({} ms): it may lag", s.askerPing()) : ""), "Not now", far ? "Play anyway" : "Play", () -> s.answer(false), () -> {
            s.answer(true);
            this.page = Page.GAME;
         });
      } else if (s.askingUnsure()) {
         this.sheet(g, os, "High ping: " + s.ping() + " ms", Lang.f("You and {} are far apart.", s.askingName()) + "\n" + Lang.f("{} may lag. Play anyway?", Lang.t(s.askingSport().label)), "Cancel", "Play anyway", s::stopAsking, s::askAnyway);
      } else if (s.askingName() != null) {
         this.sheet(g, os, s.askingName(), s.askingNote(), s.askingOver() ? "OK" : "Cancel", null, s::stopAsking, null);
      } else if (this.menu) {
         this.menu(g, os);
      }
   }

   private float open(Graphics2D g, String what) {
      this.sheetSeen = true;
      if (!what.equals(this.sheetWas)) {
         this.sheetWas = what;
         this.sheetAt = System.nanoTime();
         this.drag = Drag.NONE;
      }

      float in = Fx.out(since(this.sheetAt) / 0.28);
      this.dim(g, in * 1.15);
      return in;
   }

   private void menu(Graphics2D g, PhoneOS os) {
      float in = this.open(g, "menu");
      this.hits.add(0.0F, 0.0F, this.vw, this.vh, () -> this.menu = false);
      boolean game = this.page == Page.GAME;
      float w = 400.0F;
      float h = this.wide ? 58.0F : 70.0F;
      float gap = this.wide ? 9.0F : 14.0F;
      float mid = (h - 70.0F) * 0.5F;
      float cx = this.vw * 0.5F + (this.wide ? 26.0F : 0.0F);
      float x = cx - w * 0.5F - (1.0F - in) * 500.0F;
      float y = this.wide ? 64.0F : 310.0F;
      this.choice(g, os, game ? "Go on" : "Back", null, x + 32.0F, y, w, h, color(this.sport), () -> this.menu = false);
      y += h + gap;
      this.choice(g, os, this.wide ? "Turn upright" : "Turn sideways", null, x + 16.0F, y, w, h, PAPER, this::turn);
      y += h + gap;
      // Music: how loud, and what plays.
      int loud = OssConfig.get().poolMusic();
      strip(g, x, y, w, h, PAPER);
      lean(g, os.fonts.bold(24.0F), INK, "Music", x + 34.0F, y + 42.0F + mid, -1);
      this.barX = x + 140.0F;
      this.barY = y;
      this.barW = 220.0F;
      g.setColor(new Color(0x17, 0x20, 0x3A, 50));
      g.fill(slab(this.barX, y + 27.0F + mid, this.barW, 16.0F));
      g.setColor(color(this.sport));
      g.fill(slab(this.barX, y + 27.0F + mid, Math.max(4.0F, this.barW * loud / 10.0F), 16.0F));
      g.setColor(INK);
      g.fill(slab(this.barX + this.barW * loud / 10.0F - 10.0F, y + 18.0F + mid, 20.0F, 34.0F));
      this.hits.add(x, y, w, h, () -> {
      });
      y += h + gap;
      // How sharp the picture is: a tap takes the next one.
      this.choice(g, os, "Picture", QUALITY[this.quality], x - 8.0F, y, w, h, PAPER, () -> OssConfig.get().setSportsQuality((this.quality + 1) % 3));
      y += h + gap;
      if (game && sports().match() instanceof Karts k && k.rival != Match.Rival.FRIEND) {
         this.choice(g, os, "Start again", null, x - 12.0F, y, w, h, PAPER, () -> {
            this.menu = false;
            this.start(k.rival, false);
         });
         y += h + gap;
      }

      if (game) {
         this.choice(g, os, "Leave", null, x - 16.0F, y, w, h, new Color(0xFF5A4E), this::leave);
         y += h + gap;
      }

      if (loud > 0) {
         Ui.center(g, os.fonts.semibold(16.0F), PAPER, "\u266a " + this.piece(), cx, y + 22.0F);
      }
   }

   private void sheet(Graphics2D g, PhoneOS os, String title, String text, String left, String right, Runnable no, Runnable yes) {
      float in = this.open(g, title);
      this.hits.add(0.0F, 0.0F, this.vw, this.vh, () -> {
      });
      float cx = this.vw * 0.5F + (this.wide ? 26.0F : 0.0F);
      float y = this.vh * 0.5F - 60.0F;
      Font f = os.fonts.thaiBold(46.0F);
      loud(g, f, Color.WHITE, Ui.fit(g, f, title, 440.0F), cx - (1.0F - in) * 500.0F, y, 1.0);
      Font tf = os.fonts.thaiBold(24.0F);
      String[] lines = text.split("\n");
      for (int i = 0; i < lines.length; i++) {
         loud(g, tf, GOLD, Ui.fit(g, tf, lines[i], 470.0F), cx - (1.0F - in) * 500.0F, y + 46.0F + i * 32.0F, 1.0);
      }

      y += (lines.length - 1) * 32.0F;
      if (right == null) {
         this.choice(g, os, left, null, cx - 110.0F, y + 84.0F, 220.0F, 68.0F, PAPER, no);
      } else {
         this.choice(g, os, left, null, cx - 222.0F, y + 84.0F, 216.0F, 68.0F, PAPER, no);
         this.choice(g, os, right, null, cx + 6.0F, y + 84.0F, 216.0F, 68.0F, color(this.sport), yes);
      }
   }

   // ------------------------------------------------------------ finger, mouse and keys

   /** Nothing lies over the game and no finger is on it: the player may be wondering what to do. */
   boolean waiting() {
      return this.drag == Drag.NONE && !this.asked() && !this.guide && !this.bag && !this.card && this.tour <= 0.0 && !sports().friendLeft() && !sports().friendAway() && !this.keys[0] && !this.keys[1];
   }

   /** The player is doing something just now. */
   boolean busy() {
      return this.drag != Drag.NONE || this.keys[0] || this.keys[1];
   }

   boolean asksNothing() {
      return !this.asked() && !sports().friendLeft();
   }

   boolean steers() {
      return this.karts.steered;
   }

   float across() {
      return this.vw;
   }

   float down() {
      return this.vh;
   }

   private boolean asked() {
      return sports().askerName() != null || sports().askingName() != null || this.menu;
   }

   @Override
   public boolean press(float x, float y, PhoneOS os) {
      this.pressX = this.lastX = x;
      this.pressY = this.lastY = y;
      this.pressAt = os.clock();
      this.drag = Drag.NONE;
      if (this.menu && x > this.barX - 24.0F && x < this.barX + this.barW + 24.0F && y > this.barY && y < this.barY + 70.0F) {
         this.drag = Drag.MUSIC;
         this.loud(x);
         return true;
      }

      if (this.locksMouse()) {
         this.hit();
         return true;
      }

      if (!this.asked() && this.page == Page.FRIENDS && y > this.top + 72.0F) {
         this.drag = Drag.LIST;
         return true;
      }

      if (this.hits.press(x, y) || this.asked()) {
         return true;
      }

      Match m = sports().match();
      if (this.page == Page.GAME && m != null && !this.bag) {
         this.hints.pressed();
         this.begin(m, x, y);
      }

      return true;
   }

   private void begin(Match m, float x, float y) {
      switch (m) {
         case Bowling b when b.phase == Bowling.Phase.AIM && b.turn() == 0 -> {
            this.drag = Drag.THROW;
            this.before = this.stage.aimX;
            this.trail.clear();
            this.trail.add(new float[]{x, y, 0.0F});
         }
         case Archery a when a.phase == Archery.Phase.AIM && a.turn() == 0 -> {
            this.drag = Drag.BOW;
            a.grip();
         }
         case Karts k -> this.drag = Drag.WHEEL;
         case Golf g when this.mapped -> {
            this.drag = Drag.MAP;
            this.aimAt(g, x, y);
         }
         case Golf g when g.mine() -> {
            this.drag = Drag.TURN;
            this.before = g.aim;
         }
         default -> {
            // Tapping hurries the other side along.
            if (m.rival == Match.Rival.BOT && !m.over && m.turn() == 1 && !(m instanceof Tennis)) {
               for (int i = 0; i < 40 && m.turn() == 1 && !m.over; i++) {
                  m.tick(0.05);
               }
            }
         }
      }
   }

   /** The finger on the map: the ball goes where it points. */
   private void aimAt(Match m, float x, float y) {
      if (m instanceof Golf g && g.mine() && this.mapped) {
         Double a = this.atlas.aim(g, x, y);
         if (a != null) {
            g.aim = a;
         }
      }
   }

   private void hit() {
      if (sports().match() instanceof Tennis t) {
         this.hints.done();
         t.swing(Math.abs(this.aimX) < 0.02 ? 0.02 : this.aimX, Math.abs(this.aimZ) < 0.05 ? 0.05 : this.aimZ);
      }
   }

   @Override
   public boolean locksMouse() {
      Match m = sports().match();
      return this.page == Page.GAME && m instanceof Tennis && !m.over && !this.guide && !this.asked() && !sports().friendLeft();
   }

   @Override
   public void moved(float dx, float dy) {
      this.aimX = Math.max(-1.0, Math.min(1.0, this.aimX + dx / 210.0));
      this.aimZ = Math.max(-1.0, Math.min(1.0, this.aimZ - dy / 190.0));
   }

   private void loud(float x) {
      OssConfig.get().setPoolMusic(Math.max(0, Math.min(10, Math.round((x - this.barX) / this.barW * 10.0F))), false);
   }

   @Override
   public void drag(float x, float y, PhoneOS os) {
      Match m = sports().match();
      switch (this.drag) {
         case MUSIC -> this.loud(x);
         case LIST -> this.scroll = Math.max(0.0F, Math.min(this.scrollMax, this.scroll - (y - this.lastY)));
         case THROW -> {
            float t = (float)((os.clock() - this.pressAt) / 1.0E9);
            this.trail.add(new float[]{x, y, t});
            if (this.trail.size() > 90) {
               this.trail.remove(0);
            }

            // Slowly to the side is walking along the line.
            if (Math.abs(y - this.pressY) < 46.0F) {
               this.stage.aimX = Math.max(-0.45, Math.min(0.45, this.before + (x - this.pressX) / 420.0));
            }
         }
         case BOW -> {
            if (m instanceof Archery a) {
               double k = 1.0 / 144.0 * Archery.FACE * 0.62;
               a.aim((x - this.lastX) * k, -(y - this.lastY) * k);
            }
         }
         case MAP -> this.aimAt(m, x, y);
         case TURN, PULL -> {
            if (m instanceof Golf g && g.mine()) {
               float dx = x - this.pressX;
               float dy = y - this.pressY;
               if (this.drag == Drag.TURN && dy > 22.0F && dy > Math.abs(dx)) {
                  this.drag = Drag.PULL;
               }

               if (this.drag == Drag.TURN) {
                  g.aim = this.before + dx * (g.club == Club.PUTTER ? 0.0007 : 0.0012);
               } else {
                  // From the start of the pull, however it was aimed before. Sideways there is less room.
                  g.pull = Math.max(0.0, Math.min(1.12, (dy - 22.0) / (this.wide ? 210.0 : 340.0)));
                  double b = dx / 170.0;
                  g.bend = g.club == Club.PUTTER || Math.abs(b) < 0.16 ? 0.0 : Math.max(-1.0, Math.min(1.0, (b - Math.signum(b) * 0.16) / 0.84));
               }
            } else {
               this.drag = Drag.NONE;
            }
         }
         default -> {
         }
      }

      this.lastX = x;
      this.lastY = y;
   }

   @Override
   public void release(float x, float y, PhoneOS os) {
      Drag d = this.drag;
      this.drag = Drag.NONE;
      Match m = sports().match();
      boolean off = x < -900.0F || y < -900.0F;
      switch (d) {
         case MUSIC -> OssConfig.get().setPoolMusic(OssConfig.get().poolMusic(), true);
         case LIST -> {
            if (Math.abs(y - this.pressY) < 10.0F && !off) {
               this.hits.press(x, y);
            }
         }
         case THROW -> {
            if (m instanceof Bowling b && !off) {
               this.trail.add(new float[]{x, y, (float)((os.clock() - this.pressAt) / 1.0E9)});
               this.bowl(b);
            }
         }
         case BOW -> {
            if (m instanceof Archery a) {
               this.touched = true;
               this.hints.done();
               a.loose();
            }
         }
         case PULL -> {
            if (m instanceof Golf g && g.mine()) {
               double p = g.pull;
               double b = g.bend;
               g.pull = 0.0;
               g.bend = 0.0;
               if (!off && p > 0.03) {
                  this.touched = true;
                  this.hints.done();
                  g.swing(p, b);
               }
            }
         }
         default -> {
         }
      }

      this.hits.bump();
   }

   @Override
   public void scroll(float x, float y, double amount, PhoneOS os) {
      if (this.page == Page.FRIENDS) {
         this.scroll = Math.max(0.0F, Math.min(this.scrollMax, this.scroll - (float)amount * 40.0F));
      } else if (this.page == Page.GAME && !this.asked() && sports().match() instanceof Golf g && g.mine() && amount != 0.0) {
         this.club(g, amount < 0.0 ? 1 : -1);
      }

      this.hits.bump();
   }

   @Override
   public boolean secondaryClick(PhoneOS os) {
      if (this.locksMouse() && sports().match() instanceof Tennis t) {
         t.dash();
         return true;
      }

      return false;
   }

   @Override
   public boolean wantsKeys() {
      Match m = sports().match();
      return this.page == Page.GAME && m != null && !m.over && !(m instanceof Karts k && (this.menu || k.race != null && k.race.over()));
   }

   @Override
   public void held(int key, boolean down, PhoneOS os) {
      int i = key == Keys.LEFT ? 0 : key == Keys.RIGHT ? 1 : key == Keys.UP ? 2 : key == Keys.DOWN ? 3 : -1;
      if (i >= 0) {
         this.keys[i] = down;
      } else if (sports().match() instanceof Karts) {
         this.keys[4] = down;
      } else if (down && this.page == Page.GAME && !this.asked() && sports().match() instanceof Tennis t) {
         if (this.guide) {
            this.guide = false;
         } else if (key == Keys.DASH) {
            t.dash();
         } else if (t.phase == Tennis.Phase.RALLY) {
            t.jump();
         } else {
            this.hit();
         }
      }

      this.hits.bump();
   }

   @Override
   public boolean key(int key, PhoneOS os) {
      if (this.page == Page.TITLE && Keys.enter(key)) {
         this.page = Page.ISLAND;
         return true;
      } else if (this.page == Page.COURSE && this.sport == Sport.KARTS && Keys.enter(key) && !this.asked()) {
         this.race();
         return true;
      }

      return false;
   }
}
