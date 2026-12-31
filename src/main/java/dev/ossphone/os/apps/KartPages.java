package dev.ossphone.os.apps;

import dev.ossphone.os.Lang;
import dev.ossphone.OssConfig;
import dev.ossphone.kart.Kart;
import dev.ossphone.kart.Paddock;
import dev.ossphone.kart.Race;
import dev.ossphone.kart.Track;
import dev.ossphone.os.Aside;
import dev.ossphone.os.Fx;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import dev.ossphone.sport.Karts;
import dev.ossphone.sport.Match;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/** The pages of Sports Hub for kart races: the garage, what shows while driving, and who came in when. */
final class KartPages {
   private static final Color[] SPARK = {new Color(0xD8D8D8), new Color(0x5FD0FF), new Color(0xFF9A2E), new Color(0xD65CFF)};
   private static final Color[] COATS = {new Color(0xFF5A4E), new Color(0x35B56A), new Color(0xFFD23F), new Color(0x3E8BFF), new Color(0xB06CFF), new Color(0xFF8A3D)};
   private static final String[] NAMES = {"You", "Kai", "Noor", "Efe", "Makena", "Zuri"};
   private static final String[] TH = {"", "st", "nd", "rd", "th", "th", "th"};

   private final SportsApp app;
   private final Paddock[] stages = new Paddock[2];
   private double fine;
   Track.Place place = Track.Place.values()[OssConfig.get().kartPlace()];
   Kart.Model model = Kart.Model.values()[OssConfig.get().kartModel()];
   private boolean auto = OssConfig.get().kartAuto();
   private boolean help = OssConfig.get().kartHelp();
   private boolean pulled;
   /** The player has found out how to steer. */
   boolean steered;
   private long endAt;
   private double skid;
   private double wrong;
   private Path2D.Double map;
   private Track mapOf;

   KartPages(SportsApp app) {
      this.app = app;
   }

   /** Paints a circuit ahead of time, beside everything else. */
   static void prepare(Track.Place p) {
      Aside.later(() -> {
         Track.of(p).prepare();
         return null;
      });
   }

   /** Another race. */
   void fresh(Karts m) {
      this.place = m.place;
      this.model = m.model;
      this.endAt = 0L;
      this.wrong = 0.0;
      this.pulled = false;
      this.again();
   }

   private void again() {
      for (Paddock s : this.stages) {
         if (s != null) {
            s.refresh();
            s.cut();
            s.calm();
         }
      }
   }

   /** The app is closed: some megabytes less. */
   void rest() {
      this.stages[0] = this.stages[1] = null;
      Track.rest();
   }

   private Paddock stage() {
      double want = this.app.fine();
      if (want != this.fine) {
         this.fine = want;
         this.stages[0] = this.stages[1] = null;
      }

      int i = this.app.wide ? 1 : 0;
      if (this.stages[i] == null) {
         this.stages[i] = this.app.wide ? new Paddock(546, 256, want) : new Paddock(256, 546, want);
      }

      return this.stages[i];
   }

   /** The garage in 3D, or null while the circuit is not painted yet. */
   BufferedImage behind() {
      Track t = Track.of(this.place);
      if (!t.ready()) {
         return null;
      }

      Paddock s = this.stage();
      s.garage(t, this.model, this.app.now, this.app.dt);
      return s.image();
   }

   /** The race in 3D, or null before it can begin. */
   BufferedImage behind(Karts m) {
      if (m.race == null) {
         return null;
      }

      double go = this.app.menu && m.rival != Match.Rival.FRIEND ? 0.0 : this.app.dt;
      Kart k = m.race.me();
      this.skid -= go;
      if (k.drift != 0 && !k.air && this.skid <= 0.0 && go > 0.0 && !m.race.over()) {
         this.skid = 0.11;
         SportsApp.sound("block.sand.step", 0.35, 1.5 + k.sparks() * 0.15);
      }

      Paddock s = this.stage();
      s.friend(SportsApp.sports().friendSkin());
      s.race(m.race, this.app.now, go);
      return s.image();
   }

   /** Until the circuit is painted, here and at the friend's. */
   void loading(Graphics2D g, PhoneOS os, Track.Place p, String more) {
      g.setPaint(new GradientPaint(0.0F, 0.0F, new Color(p.color), 0.0F, this.app.vh, SportsApp.INK));
      g.fill(new Rectangle2D.Float(0.0F, 0.0F, this.app.vw, this.app.vh));
      SportsApp.loud(g, os.fonts.bold(44.0F), Color.WHITE, p.label, this.app.vw * 0.5F, this.app.vh * 0.42F, 1.0);
      if (more != null) {
         Font f = os.fonts.thaiBold(24.0F);
         SportsApp.loud(g, f, SportsApp.GOLD, Ui.fit(g, f, more, 440.0F), this.app.vw * 0.5F, this.app.vh * 0.42F + 48.0F, 1.0);
      }
   }

   void game(Graphics2D g, PhoneOS os, Karts m) {
      if (m.race == null) {
         return;
      }

      if (m.race.over()) {
         this.results(g, os, m);
      } else {
         this.hud(g, os, m.race);
      }
   }

   // ------------------------------------------------------------ driving

   /** What the keys and the finger do goes to the kart. */
   void drive(Karts m) {
      Race race = m.race;
      if (race == null || race.over()) {
         return;
      }

      Kart k = race.me();
      boolean finger = this.app.wheeling();
      boolean[] keys = this.app.keys;

      double steer = (keys[1] ? 1.0 : 0.0) - (keys[0] ? 1.0 : 0.0);
      boolean hop = keys[4];
      boolean brake = keys[3];
      if (!finger) {
         this.pulled = false;
      } else {
         // The finger is a wheel: to the side steers, far to the side drifts, down brakes.
         double dx = this.app.lastX - this.app.pressX;
         steer = Math.max(-1.0, Math.min(1.0, dx / 85.0));
         this.pulled = this.pulled ? Math.abs(dx) > 45.0 : Math.abs(dx) > 115.0;
         hop |= this.pulled;
         brake |= this.app.lastY - this.app.pressY > 130.0;
      }

      this.steered |= Math.abs(steer) > 0.2;
      k.steer = steer;
      k.hop = hop;
      k.brake = brake;
      k.gas = keys[2] || finger || (this.auto || this.help) && race.time >= 0.0 && !this.app.menu;
   }

   void happened(Karts m, int who, int what) {
      Race race = m.race;
      boolean me = who == 0;
      Kart k = race.karts.get(who);
      double far = Math.hypot(k.x - race.me().x, k.z - race.me().z);
      double near = me ? 1.0 : Math.max(0.0, 0.5 - far / 40.0);
      if (what < 10 || what == 16) {
         this.stage().happened(k, what, race.track);
      }

      if (near <= 0.0) {
         return;
      }

      switch (what) {
         case 1, 2, 3 -> {
            SportsApp.sound("entity.firework_rocket.launch", 0.5 * near, 0.9 + what * 0.2);
            if (me) {
               this.app.say(what == 3 ? "Super boost!" : what == 2 ? "Boost!" : "Mini boost", SPARK[what]);
            }
         }
         case 4 -> SportsApp.sound("block.wood.break", 0.8 * near, 0.7);
         case 5 -> SportsApp.sound("block.copper.hit", 0.8 * near, 0.8);
         case 6 -> SportsApp.sound("entity.firework_rocket.launch", 0.6 * near, 1.4);
         case 7 -> {
            SportsApp.sound("entity.breeze.shoot", 0.4 * near, 1.2);
            if (me) {
               this.app.say("Slipstream!", SportsApp.GOOD);
            }
         }
         case 8 -> SportsApp.sound("block.wool.step", 0.6 * near, 1.4);
         case 9 -> {
            SportsApp.sound("entity.player.big_fall", 0.6 * near, 0.8);
            if (me) {
               this.app.say("Too slow!", SportsApp.BAD);
            }
         }
         case 16 -> {
            SportsApp.sound("entity.player.levelup", 0.3 * near, 1.6);
            if (me) {
               this.app.say("Trick!", SportsApp.GOLD);
            }
         }
         case 10, 11, 12 -> SportsApp.sound("block.note_block.pling", 0.7, 0.8);
         case 13 -> {
            SportsApp.sound("block.note_block.pling", 0.9, 1.6);
            this.app.say(race.start > 0 ? "Perfect start!" : race.start < 0 ? "Too early!" : "GO!", race.start > 0 ? SportsApp.GOOD : race.start < 0 ? SportsApp.BAD : SportsApp.GOLD);
         }
         case 14 -> {
            SportsApp.sound("block.note_block.chime", 0.8, 1.3);
            this.app.say(race.lap == Race.LAPS - 1 ? "Final lap!" : clock(race.last), SportsApp.GOLD);
         }
         case 15 -> {
            this.endAt = System.nanoTime();
            int p = race.place(race.me());
            boolean good = race.alone ? race.record : p <= 3;
            SportsApp.sound(good ? "ui.toast.challenge_complete" : "block.note_block.bass", 0.6, 1.0);
            if (good) {
               this.app.fx.paper(this.app.vw, this.app.vh);
            }
         }
         default -> {
         }
      }
   }

   static String clock(double s) {
      if (s >= Race.OUT) {
         return "Not in";
      }

      return String.format("%d:%05.2f", (int)(s / 60.0), s % 60.0);
   }

   /** Which circuit and which kart. */
   void garage(Graphics2D g, PhoneOS os, Match.Rival with) {
      boolean wide = this.app.wide;
      float w = wide ? 440.0F : this.app.vw - 60.0F;
      float x = (wide ? this.app.vw - w - 34.0F : 30.0F) + (1.0F - this.app.in(0.05)) * 640.0F;
      float cx = x + w * 0.5F;
      float h = wide ? 62.0F : 74.0F;
      float gap = wide ? 13.0F : 16.0F;
      float y = wide ? 46.0F : 600.0F;
      float mapY = wide ? 292.0F : 190.0F;
      this.map(g, Track.of(this.place), wide ? this.app.left + 20.0F : 40.0F, mapY, wide ? 170.0F : 190.0F, null);
      int best = OssConfig.get().kartLap(this.place.ordinal());
      if (best > 0) {
         SportsApp.loud(g, os.fonts.bold(21.0F), Color.WHITE, "Best lap " + clock(best / 100.0), wide ? this.app.left + 106.0F : 380.0F, wide ? mapY - 24.0F : 222.0F, 1.0);
      }

      this.pick(g, os, this.place.label, this.place.line, new Color(this.place.color), x, y, w, h, d -> {
         this.place = next(Track.Place.values(), this.place.ordinal() + d);
         this.keep();
      });
      y += h + gap;
      this.pick(g, os, this.model.label, this.model.line, new Color(this.model.color), x, y, w, h, d -> {
         this.model = next(Kart.Model.values(), this.model.ordinal() + d);
         this.keep();
      });
      y += h + gap;
      float half = (w - 10.0F) * 0.5F;
      float s = wide ? 52.0F : 58.0F;
      boolean bots = with == Match.Rival.BOT;
      if (bots) {
         this.app.choice(g, os, Lang.f("Rivals: {}", Lang.t(SportsApp.LEVELS[this.app.level])), null, x, y, half, s, SportsApp.PAPER, () -> this.app.level = (this.app.level + 1) % 3);
      }

      this.app.choice(g, os, this.help ? "Driving: Easy" : this.auto ? "Gas: Auto" : "Gas: W key", null, bots ? x + half + 10.0F : x, y, bots ? half : w, s, SportsApp.PAPER, () -> {
         // Easy driving, then without help, then with the gas in one's own hand too.
         boolean easy = this.help;
         this.help = !easy && !this.auto;
         this.auto = easy || this.help;
         this.keep();
      });
      y += s + gap;
      this.app.choice(g, os, with == Match.Rival.FRIEND ? "Pick a friend" : bots ? "Race" : "Start", null, x, y, w, wide ? 76.0F : 90.0F, SportsApp.GOLD, this.app::race);
      y += (wide ? 76.0F : 90.0F) + 34.0F;
      Font f = os.fonts.semibold(wide ? 15.0F : 16.5F);
      Ui.center(g, f, Color.WHITE, this.help ? "Steers along and slows down for bends \u00b7 hold Space in a bend to drift" : "Walk keys steer and brake \u00b7 hold Space in a bend to drift", cx, y);
      Ui.center(g, f, Color.WHITE, "Mouse: hold and pull to the side, far to drift", cx, y + 23.0F);
   }

   private void keep() {
      OssConfig.get().setKart(this.model.ordinal(), this.place.ordinal(), this.auto, this.help);
   }

   private static <T> T next(T[] all, int i) {
      return all[Math.floorMod(i, all.length)];
   }

   private void pick(Graphics2D g, PhoneOS os, String name, String line, Color c, float x, float y, float w, float h, java.util.function.IntConsumer turn) {
      SportsApp.strip(g, x, y, w, h, c);
      boolean dark = c.getRed() * 0.3 + c.getGreen() * 0.59 + c.getBlue() * 0.11 < 175.0;
      Color ink = dark ? Color.WHITE : SportsApp.INK;
      SportsApp.lean(g, os.fonts.bold(h * 0.4F), ink, name, x + w * 0.5F, y + h * 0.46F, 0);
      SportsApp.lean(g, os.fonts.semibold(h * 0.24F), dark ? new Color(255, 255, 255, 230) : SportsApp.SOFT, line, x + w * 0.5F, y + h * 0.8F, 0);
      g.setColor(ink);
      g.setStroke(new BasicStroke(6.0F, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER));
      for (int s = -1; s <= 1; s += 2) {
         float ax = x + (s < 0 ? 38.0F : w - 38.0F);
         float ay = y + h * 0.5F;
         Path2D.Float p = new Path2D.Float();
         p.moveTo(ax - s * 7.0F, ay - 13.0F);
         p.lineTo(ax + s * 7.0F, ay);
         p.lineTo(ax - s * 7.0F, ay + 13.0F);
         g.draw(p);
         int d = s;
         this.app.hits.add(s < 0 ? x : x + w * 0.5F, y, w * 0.5F, h, () -> {
            SportsApp.sound("ui.button.click", 0.4, 1.3);
            turn.accept(d);
         });
      }
   }

   private void map(Graphics2D g, Track t, float x, float y, float size, Race r) {
      if (this.mapOf != t) {
         this.mapOf = t;
         this.map = new Path2D.Double();
         for (int i = 0; i < t.n; i += 4) {
            if (i == 0) {
               this.map.moveTo(t.road.x[i], -t.road.z[i]);
            } else {
               this.map.lineTo(t.road.x[i], -t.road.z[i]);
            }
         }

         this.map.closePath();
      }

      Rectangle2D b = this.map.getBounds2D();
      double k = size / Math.max(b.getWidth(), b.getHeight());
      AffineTransform at = g.getTransform();
      g.translate(x + size * 0.5, y + size * 0.5);
      g.scale(k, k);
      g.translate(-b.getCenterX(), -b.getCenterY());
      Path2D.Double cut = new Path2D.Double();
      for (int i = 0; i < t.cut.n; i += 3) {
         if (i == 0) {
            cut.moveTo(t.cut.x[i], -t.cut.z[i]);
         } else {
            cut.lineTo(t.cut.x[i], -t.cut.z[i]);
         }
      }

      g.setColor(new Color(0xE3, 0xB9, 0x78, 230));
      g.setStroke(new BasicStroke((float)(4.0 / k), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.draw(cut);
      g.setColor(new Color(0x17, 0x20, 0x3A, 170));
      g.setStroke(new BasicStroke((float)(11.0 / k), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.draw(this.map);
      g.setColor(Color.WHITE);
      g.setStroke(new BasicStroke((float)(5.5 / k), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.draw(this.map);
      double[] a = t.road.on(0, -9.0);
      double[] c = t.road.on(0, 9.0);
      g.setColor(new Color(0xFF5A4E));
      g.setStroke(new BasicStroke((float)(4.0 / k)));
      g.draw(new Line2D.Double(a[0], -a[2], c[0], -c[2]));
      if (r != null) {
         for (int i = r.karts.size() - 1; i >= 0; i--) {
            Kart o = r.karts.get(i);
            double q = (i == 0 ? 8.5 : 6.0) / k;
            g.setColor(SportsApp.INK);
            g.fill(new Ellipse2D.Double(o.x - q, -o.z - q, q * 2.0, q * 2.0));
            q *= 0.72;
            g.setColor(i == 0 ? Color.WHITE : COATS[i]);
            g.fill(new Ellipse2D.Double(o.x - q, -o.z - q, q * 2.0, q * 2.0));
         }
      }

      g.setTransform(at);
   }

   private void hud(Graphics2D g, PhoneOS os, Race r) {
      Kart k = r.me();
      if (k.boost > 0.0 && !this.app.menu) {
         this.rush(g, Math.min(1.0, k.boost * 2.0));
      }

      float right = this.app.vw - 26.0F;
      SportsApp.strip(g, right - 154.0F, this.app.top, 154.0F, 46.0F, SportsApp.PAPER);
      SportsApp.lean(g, os.fonts.bold(23.0F), SportsApp.INK, "Lap " + Math.min(Race.LAPS, r.lap + 1) + " / " + Race.LAPS, right - 77.0F, this.app.top + 31.0F, 0);
      SportsApp.loud(g, os.fonts.bold(24.0F), Color.WHITE, clock(Math.max(0.0, r.alone ? r.time - r.lapFrom : r.time)), right - 77.0F, this.app.top + 78.0F, 1.0);
      if (r.alone && r.best > 0.0) {
         SportsApp.loud(g, os.fonts.bold(17.0F), SportsApp.GOLD, "Best " + clock(r.best), right - 77.0F, this.app.top + 103.0F, 1.0);
      }

      float px = this.app.wide ? this.app.left + 122.0F : 128.0F;
      if (!r.alone) {
         int p = r.place(k);
         Color c = p == 1 ? SportsApp.GOLD : p <= 3 ? Color.WHITE : new Color(0xC9D3EA);
         Font f = os.fonts.bold(this.app.wide ? 66.0F : 78.0F);
         float py = this.app.top + (this.app.wide ? 58.0F : 66.0F);
         SportsApp.loud(g, f, c, "" + p, px, py, 1.0);
         SportsApp.loud(g, os.fonts.bold(28.0F), c, TH[p], px + (this.app.wide ? 36.0F : 42.0F), py - 26.0F, 1.0);
      }

      float size = this.app.wide ? 128.0F : 142.0F;
      this.map(g, r.track, this.app.wide ? this.app.left + 6.0F : 26.0F, this.app.low - size, size, r);
      float sx = right - 72.0F;
      float sy = this.app.low - 26.0F;
      SportsApp.loud(g, os.fonts.bold(54.0F), Color.WHITE, "" + (int)Math.round(Math.abs(k.speed) * 3.6), sx, sy, 1.0);
      SportsApp.loud(g, os.fonts.bold(17.0F), Color.WHITE, "km/h", sx, sy + 23.0F, 1.0);
      // What a drift has saved up, and the pull of somebody ahead.
      float w = 190.0F;
      float bx = this.app.vw * 0.5F - w * 0.5F;
      float by = this.app.wide ? this.app.low - 22.0F : this.app.low - 190.0F;
      if (k.drift != 0) {
         g.setColor(new Color(0x17, 0x20, 0x3A, 150));
         g.fill(SportsApp.slab(bx, by, w, 16.0F));
         g.setColor(SPARK[k.sparks()]);
         g.fill(SportsApp.slab(bx, by, (float)(w * Math.max(0.06, Math.min(1.0, k.charge / Kart.CHARGE[2]))), 16.0F));
         g.setColor(SportsApp.PAPER);
         for (int i = 0; i < 2; i++) {
            float m = bx + (float)(w * Kart.CHARGE[i] / Kart.CHARGE[2]);
            g.fill(SportsApp.slab(m - 2.0F, by - 2.0F, 5.0F, 20.0F));
         }
      } else if (k.tow > 0.05) {
         g.setColor(new Color(0x17, 0x20, 0x3A, 150));
         g.fill(SportsApp.slab(bx, by, w, 16.0F));
         g.setColor(SportsApp.GOOD);
         g.fill(SportsApp.slab(bx, by, (float)(w * Math.max(0.06, k.tow)), 16.0F));
         SportsApp.loud(g, os.fonts.bold(16.0F), SportsApp.GOOD, "Slipstream", this.app.vw * 0.5F, by - 8.0F, 1.0);
      }

      if (this.app.wheeling()) {
         float r0 = 46.0F;
         g.setColor(new Color(255, 255, 255, 90));
         g.setStroke(new BasicStroke(4.0F));
         g.draw(new Ellipse2D.Float(this.app.pressX - r0, this.app.pressY - r0, r0 * 2.0F, r0 * 2.0F));
         g.setColor(this.pulled ? SPARK[Math.max(1, k.sparks())] : new Color(255, 255, 255, 190));
         float dx = Math.max(-115.0F, Math.min(115.0F, this.app.lastX - this.app.pressX));
         g.fill(new Ellipse2D.Float(this.app.pressX + dx - 20.0F, this.app.pressY - 20.0F, 40.0F, 40.0F));
      }

      float my = this.app.wide ? 170.0F : 380.0F;
      if (r.time < 0.0) {
         int on = r.time > -1.0 ? 3 : r.time > -2.0 ? 2 : r.time > -3.0 ? 1 : 0;
         SportsApp.strip(g, this.app.vw * 0.5F - 125.0F, my - 60.0F, 250.0F, 78.0F, SportsApp.INK);
         for (int i = 0; i < 3; i++) {
            g.setColor(i < on ? new Color(0xFF4438) : new Color(0x3A4460));
            g.fill(new Ellipse2D.Float(this.app.vw * 0.5F - 98.0F + i * 72.0F, my - 47.0F, 52.0F, 52.0F));
         }

         SportsApp.loud(g, os.fonts.bold(20.0F), Color.WHITE, this.auto ? "Press W on the last light" : "Gas on the last light", this.app.vw * 0.5F, my + 52.0F, 1.0);
      }

      double off = Math.cos(k.way - r.track.road.way[k.at]);
      this.wrong = off < -0.3 && k.speed > 3.0 && !k.cut ? this.wrong + this.app.dt : 0.0;
      double since = Fx.since(this.app.wordAt);
      if (this.wrong > 0.7) {
         SportsApp.loud(g, os.fonts.bold(44.0F), SportsApp.BAD, "Wrong way", this.app.vw * 0.5F, my, 1.0);
      } else if (since < 1.3 && !this.app.word.isEmpty()) {
         SportsApp.loud(g, os.fonts.bold((this.app.wide ? 44.0F : 50.0F) * (0.6F + 0.4F * Fx.over(since / 0.25))), this.app.wordColor, this.app.word, this.app.vw * 0.5F, my, Math.min(1.0, (1.3 - since) * 4.0));
      }
   }

   /** Lines that shoot past at the edges. */
   private void rush(Graphics2D g, double a) {
      g.setColor(new Color(255, 255, 255, (int)(110 * a)));
      float cx = this.app.vw * 0.5F;
      float cy = this.app.vh * 0.45F;
      double far = Math.hypot(cx, this.app.vh * 0.55F);
      int seed = (int)(this.app.now * 30.0);
      for (int i = 0; i < 16; i++) {
         double t = (i + (seed * 7 + i * 13) % 10 * 0.1) / 16.0 * Math.PI * 2.0;
         double r = far * (0.72 + (seed * 3 + i * 5) % 7 * 0.03);
         double c = Math.cos(t);
         double s = Math.sin(t);
         Path2D.Double p = new Path2D.Double();
         p.moveTo(cx + c * r, cy + s * r);
         p.lineTo(cx + c * far * 1.3 - s * 7.0, cy + s * far * 1.3 + c * 7.0);
         p.lineTo(cx + c * far * 1.3 + s * 7.0, cy + s * far * 1.3 - c * 7.0);
         p.closePath();
         g.fill(p);
      }
   }

   private void results(Graphics2D g, PhoneOS os, Karts m) {
      Race r = m.race;
      double t = Fx.since(this.endAt);
      float w = this.app.wide ? 430.0F : this.app.vw - 70.0F;
      float x = this.app.wide ? this.app.vw - w - 40.0F : 35.0F;
      float cx = x + w * 0.5F;
      float y = this.app.wide ? 34.0F : 150.0F;
      if (r.alone) {
         SportsApp.loud(g, os.fonts.bold(56.0F), r.record ? SportsApp.GOLD : Color.WHITE, r.record ? "New record!" : "Finish!", cx, y + 60.0F, 1.0);
         SportsApp.loud(g, os.fonts.bold(30.0F), Color.WHITE, "Best lap " + clock(r.best), cx, y + 112.0F, 1.0);
         SportsApp.loud(g, os.fonts.bold(24.0F), Color.WHITE, "Together " + clock(r.me().done), cx, y + 150.0F, 1.0);
      } else {
         int p = r.place(r.me());
         SportsApp.loud(g, os.fonts.bold(this.app.wide ? 50.0F : 68.0F), p == 1 ? SportsApp.GOLD : Color.WHITE, p == 1 ? "You won!" : r.me().done >= Race.OUT ? "Too late!" : p + TH[p] + " place", cx, y + 44.0F, 1.0);
         List<Kart> all = new ArrayList<>(r.karts);
         all.sort(java.util.Comparator.comparingInt(r::place));
         float h = this.app.wide ? 38.0F : 50.0F;
         for (int i = 0; i < all.size(); i++) {
            Kart k = all.get(i);
            float in = Fx.out((t - 0.3 - i * 0.09) / 0.35);
            float ry = y + (this.app.wide ? 62.0F : 84.0F) + i * (h + 7.0F);
            float rx = x + (1.0F - in) * 700.0F;
            SportsApp.strip(g, rx, ry, w, h, k.who == 0 ? SportsApp.GOLD : k.who == 1 && k.remote ? new Color(0xBDEBCB) : SportsApp.PAPER);
            Font f = os.fonts.bold(h * 0.5F);
            Font nf = os.fonts.thaiBold(h * 0.5F);
            SportsApp.lean(g, f, SportsApp.INK, "" + (i + 1), rx + 34.0F, ry + h * 0.68F, 0);
            g.setColor(COATS[k.who]);
            g.fill(SportsApp.slab(rx + 56.0F, ry + h * 0.24F, 26.0F, h * 0.52F));
            SportsApp.lean(g, nf, SportsApp.INK, Ui.fit(g, nf, k.who == 1 && k.remote ? m.friend : NAMES[k.who], w - 230.0F), rx + 94.0F, ry + h * 0.68F, -1);
            SportsApp.lean(g, f, SportsApp.SOFT, k.done > 0.0 ? clock(k.done) : "\u2026", rx + w - 22.0F, ry + h * 0.68F, 1);
         }
      }

      float by = this.app.wide ? this.app.low - 76.0F : this.app.low - 180.0F;
      if (t > 0.8) {
         float half = (w - 12.0F) * 0.5F;
         boolean friend = m.rival == Match.Rival.FRIEND;
         int again = friend ? SportsApp.sports().again() : 0;
         this.app.choice(g, os, "Garage", null, x, by, half, 70.0F, SportsApp.PAPER, this.app::leave);
         if (m.over && !SportsApp.sports().friendLeft()) {
            this.app.choice(g, os, again == 1 ? "Waiting\u2026" : again == 2 ? "They're in!" : "Again", null, x + half + 12.0F, by, half, 70.0F, SportsApp.GOLD, () -> SportsApp.sports().playAgain());
         }
      }
   }
}
