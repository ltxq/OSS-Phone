package dev.ossphone.voice;

import dev.ossphone.comms.Comms;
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
import dev.ossphone.os.apps.SendSheet;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.UUID;

/** The voice recorder: the recordings, one that is being made, and the page where one is cut. */
public final class RecorderApp implements PhoneApp {
   private static final Lang.Dates DAY = new Lang.Dates("d MMMM");
   private static final float TOP = 150.0F;
   private static final float END = 914.0F;
   private static final float ROW = 84.0F;
   private static final float OPEN = 166.0F;
   private static final float WAVE_X = 30.0F;
   private static final float WAVE_W = PhoneOS.W - WAVE_X * 2.0F;
   private static final float WAVE_Y = 300.0F;
   private static final float WAVE_H = 190.0F;
   private static final double[] SPEEDS = {1.0, 1.5, 2.0, 0.5};
   /** A friend gets at most so many messages of one recording. */
   private static final int MOST_PARTS = 5;

   private record Step(Opus sound, String levels) {
   }

   private final Hits hits = new Hits();
   private final SendSheet send = new SendSheet(null);
   private final Spring unfold = new Spring(0.34F, 0.9F, 0.002F);
   private final Spring panel = new Spring(0.4F, 0.88F, 0.002F);
   private String chosen;
   /** Where the chosen one stands while it does not play. */
   private double stands;
   private int speed;
   private float scroll;
   private float scrollMax;
   private String note;
   private long noteAt;
   // Cutting.
   private Takes.Take edits;
   private Opus sound;
   private String levels = "";
   private final Deque<Step> before = new ArrayDeque<>();
   private double from;
   private double to;
   /** What the finger has: 0 nothing, 1 the left handle, 2 the right one, 3 the place, 4 the place in the list, 5 the list. */
   private int holds;
   private float downX;
   private float downY;
   private float downScroll;
   private boolean moved;
   private float[] bar;
   private long last;

   private static Tape tape() {
      return Comms.get().tape();
   }

   private static Takes takes() {
      return Takes.get();
   }

   private Takes.Take chosen() {
      return takes().list().stream().filter(t -> t.id.equals(this.chosen)).findFirst().orElse(null);
   }

   private void say(String what) {
      this.note = what;
      this.noteAt = System.nanoTime();
      this.hits.bump();
   }

   private boolean says() {
      return this.note != null && System.nanoTime() - this.noteAt < 3_500_000_000L;
   }

   // ------------------------------------------------------------ what can be done

   private void choose(Takes.Take t) {
      tape().stop();
      this.stands = 0.0;
      if (t.id.equals(this.chosen)) {
         this.chosen = null;
         return;
      }

      this.chosen = t.id;
      this.unfold.snap(0.0F);
      this.unfold.target = 1.0F;
   }

   private double at(String id) {
      double at = tape().at(id);
      return at >= 0.0 ? at : this.stands;
   }

   private double lasts() {
      if (this.edits != null) {
         return this.sound.secs();
      }

      Takes.Take t = this.chosen();
      return t == null ? 0.0 : t.secs;
   }

   private String playing() {
      return this.edits != null ? "edit" : this.chosen;
   }

   private void playOrPause() {
      String id = this.playing();
      Tape tape = tape();
      if (id == null) {
         return;
      }

      if (tape.at(id) >= 0.0) {
         tape.still(tape.playing(id));
      } else {
         this.playFrom(this.stands >= this.lasts() - 0.15 ? 0.0 : this.stands);
      }
   }

   private void playFrom(double at) {
      try {
         Takes.Take t = this.chosen();
         Opus o = this.edits != null ? this.sound : t == null ? null : takes().sound(t);
         if (o != null) {
            this.stands = at;
            tape().play(this.playing(), o, at, SPEEDS[this.speed]);
            if (tape().problem() != null) {
               this.say(tape().problem());
            }
         }
      } catch (IOException e) {
         this.say("This recording can't be read");
      }
   }

   private void go(double at) {
      at = Math.max(0.0, Math.min(this.lasts(), at));
      if (tape().playing(this.playing())) {
         this.playFrom(at);
      } else {
         tape().stop();
         this.stands = at;
      }
   }

   private void record(Takes.Take onto) {
      this.chosen = null;
      tape().record(onto);
      if (tape().problem() != null) {
         this.say(tape().problem());
      }
   }

   private void edit(Takes.Take t) {
      tape().stop();
      try {
         this.sound = takes().sound(t);
         this.levels = t.levels;
         this.edits = t;
         this.before.clear();
         this.whole();
      } catch (IOException e) {
         this.say("This recording can't be read");
      }
   }

   private void whole() {
      this.from = 0.0;
      this.to = this.sound.secs();
      this.stands = 0.0;
   }

   /** Only what is between the handles stays, or only the rest. */
   private void cut(boolean keep) {
      tape().stop();
      double secs = this.sound.secs();
      Opus next = this.sound.part(this.from, this.to);
      String loud = Takes.levels(this.levels, this.from, this.to);
      if (!keep) {
         next = this.sound.part(0.0, this.from).with(this.sound.part(this.to, secs + 1.0));
         loud = Takes.levels(this.levels, 0.0, this.from) + Takes.levels(this.levels, this.to, secs + 1.0);
      }

      if (next.secs() < 0.3 || next.secs() > secs - 0.05) {
         this.say(next.secs() < 0.3 ? "Nothing would be left" : "Drag the yellow handles first");
         return;
      }

      this.before.push(new Step(this.sound, this.levels));
      this.sound = next;
      this.levels = loud;
      this.whole();
   }

   private void undo() {
      if (!this.before.isEmpty()) {
         tape().stop();
         Step s = this.before.pop();
         this.sound = s.sound;
         this.levels = s.levels;
         this.whole();
      }
   }

   private void save(boolean fresh) {
      tape().stop();
      try {
         if (fresh) {
            this.chosen = takes().add(this.sound, this.levels, null).id;
         } else if (!this.before.isEmpty()) {
            takes().change(this.edits, this.sound, this.levels);
         }

         this.leaveEdit();
      } catch (IOException e) {
         this.say("Could not save");
      }
   }

   private void leaveEdit() {
      tape().stop();
      this.edits = null;
      this.sound = null;
      this.levels = "";
      this.before.clear();
      this.stands = 0.0;
   }

   private void share(Takes.Take t) {
      if (t.secs > MOST_PARTS * Comms.LONGEST_VOICE) {
         this.say("Cut it to ten minutes to send it");
         return;
      }

      this.send.open(to -> this.sendTo(t, to));
   }

   private void sendTo(Takes.Take t, UUID to) {
      try {
         Opus all = takes().sound(t);
         List<Opus> parts = new ArrayList<>();
         List<String> waves = new ArrayList<>();
         // A rest of a moment would be a message of its own.
         int n = Math.max(1, (int)Math.ceil((all.secs() - 0.5) / Comms.LONGEST_VOICE));
         double each = all.secs() / n;
         for (int i = 0; i < n; i++) {
            parts.add(all.part(i * each, i == n - 1 ? all.secs() + 1.0 : (i + 1) * each));
            String w = Takes.steps(Takes.levels(t.levels, i * each, (i + 1) * each), 40);
            waves.add(w.isEmpty() ? "0" : w);
         }

         Comms.get().sendVoice(to, parts, waves, () -> this.say("Could not send it"));
      } catch (IOException e) {
         this.say("This recording can't be read");
      }
   }

   private void copy(Takes.Take t) {
      try {
         Path p = takes().copy(t, dev.ossphone.web.Downloads.folder());
         this.say(Lang.f("Saved as {}", p.getFileName()));
      } catch (IOException | RuntimeException e) {
         this.say("Could not save");
      }
   }

   private void delete(Takes.Take t, PhoneOS os) {
      tape().stop();
      this.chosen = null;
      takes().delete(t, true);
      os.undo("Recording deleted", () -> takes().delete(t, false));
   }

   private void rename(Takes.Take t, PhoneOS os) {
      os.ask("Name", "Name", t.name, s -> takes().rename(t, s));
   }

   private Menu more(Takes.Take t, PhoneOS os) {
      return new Menu().add("Rename", Icons.COMPOSE, () -> this.rename(t, os))
         .add("Edit", SCISSORS, () -> this.edit(t))
         .add("Record More", Icons.MIC, () -> this.record(t))
         .add("Send to a Friend", Icons.SHARE, () -> this.share(t))
         .add("Save to Downloads", Icons.ARROW_DOWN, () -> this.copy(t))
         .red("Delete", Icons.TRASH, () -> this.delete(t, os));
   }

   // ------------------------------------------------------------ drawing

   static final Icons.Glyph SCISSORS = (g, cx, cy, s, c) -> {
      g.setColor(c);
      g.setStroke(new BasicStroke(s * 0.09F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      for (int i = -1; i <= 1; i += 2) {
         g.draw(new Ellipse2D.Float(cx - s * 0.42F, cy + i * s * 0.24F - s * 0.15F, s * 0.3F, s * 0.3F));
         g.draw(new Line2D.Float(cx - s * 0.15F, cy + i * s * 0.16F, cx + s * 0.42F, cy - i * s * 0.28F));
      }
   };

   @Override
   public void render(Graphics2D g, float mx, float my, PhoneOS os) {
      long now = System.nanoTime();
      float dt = this.last == 0L ? 0.0F : (float)Math.min(0.05, (now - this.last) / 1.0E9);
      this.last = now;
      this.unfold.step(dt);
      Tape tape = tape();
      this.panel.target = tape.state() != Tape.State.OFF ? 1.0F : 0.0F;
      this.panel.step(dt);
      this.hits.clear();
      this.bar = null;
      g.setColor(Ui.PAGE);
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      if (this.edits != null) {
         this.editPage(g, os);
      } else {
         this.list(g, os);
         this.bottom(g, os, tape);
      }

      if (this.says()) {
         this.toast(g, os);
      }

      if (this.send.open()) {
         this.hits.clear();
         this.send.render(g, os);
      }
   }

   private void toast(Graphics2D g, PhoneOS os) {
      float w = Math.min(PhoneOS.W - 40.0F, Ui.width(g, os.fonts.semibold(18.0F), this.note) + 44.0F);
      float y = this.edits != null ? 236.0F : 850.0F;
      g.setColor(new Color(40, 40, 44, 235));
      g.fill(Ui.round((PhoneOS.W - w) * 0.5F, y, w, 46.0F, 23.0F));
      String t = Lang.t(this.note);
      Ui.center(g, Ui.smaller(g, os.fonts.semibold(18.0F), t, w - 30.0F), Color.WHITE, t, PhoneOS.W * 0.5F, y + 30.0F);
   }

   private void list(Graphics2D g, PhoneOS os) {
      List<Takes.Take> all = takes().list();
      if (this.chosen != null && this.chosen() == null) {
         this.chosen = null;
      }

      float open = this.chosen == null ? 0.0F : OPEN * this.unfold.x;
      this.scrollMax = Math.max(0.0F, all.size() * ROW + (this.chosen == null ? 0.0F : OPEN) + 20.0F - (END - TOP));
      this.scroll = Math.max(0.0F, Math.min(this.scroll, this.scrollMax));
      if (all.isEmpty()) {
         Icons.MIC.draw(g, PhoneOS.W * 0.5F, 430.0F, 84.0F, Ui.TERTIARY);
         Ui.center(g, os.fonts.semibold(26.0F), Ui.LABEL, "No Recordings", PhoneOS.W * 0.5F, 530.0F);
         Ui.center(g, os.fonts.regular(18.0F), Ui.SECONDARY, "Tap the red button and speak.", PhoneOS.W * 0.5F, 564.0F);
      }

      Shape clip = g.getClip();
      g.clip(new Rectangle2D.Float(0.0F, TOP, PhoneOS.W, END - TOP));
      float y = TOP - this.scroll;
      for (Takes.Take t : all) {
         boolean is = t.id.equals(this.chosen);
         float h = ROW + (is ? open : 0.0F);
         if (y + h > TOP && y < END) {
            this.row(g, os, t, y, is);
            if (is) {
               Shape inner = g.getClip();
               g.clip(new Rectangle2D.Float(0.0F, y + ROW, PhoneOS.W, open));
               this.player(g, os, t, y + ROW);
               g.setClip(inner);
            }

            g.setColor(Ui.SEPARATOR);
            g.fill(new Rectangle2D.Float(Ui.MARGIN, y + h - 1.0F, PhoneOS.W - Ui.MARGIN, 1.0F));
         }

         y += h;
      }

      g.setClip(clip);
      g.setColor(Ui.PAGE);
      g.fillRect(0, 0, PhoneOS.W, (int)TOP);
      Ui.largeTitle(g, os, "Recorder", 126.0F, Ui.LABEL);
      // Not through the title or the button.
      this.hits.add(0.0F, 0.0F, PhoneOS.W, TOP, () -> {
      });
   }

   private static String day(Takes.Take t) {
      var at = Instant.ofEpochMilli(t.made).atZone(ZoneId.systemDefault());
      return DAY.format(at) + "  " + String.format(java.util.Locale.ROOT, "%02d:%02d", at.getHour(), at.getMinute());
   }

   private void row(Graphics2D g, PhoneOS os, Takes.Take t, float y, boolean is) {
      Lang.names(() -> Ui.text(g, os.fonts.semibold(22.0F), Ui.LABEL, Ui.fit(g, os.fonts.semibold(22.0F), t.name, 340.0F), Ui.MARGIN, y + 36.0F));
      Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, day(t), Ui.MARGIN, y + 63.0F);
      if (!is) {
         Ui.right(g, os.fonts.regular(17.0F), Ui.SECONDARY, Ui.clock(t.secs), PhoneOS.W - Ui.MARGIN, y + 63.0F);
      }

      this.hits.add(0.0F, y, PhoneOS.W, ROW, () -> this.choose(t));
      this.hits.hold(0.0F, y, PhoneOS.W, ROW, () -> this.more(t, os));
      if (is) {
         Icons.MORE.draw(g, PhoneOS.W - 42.0F, y + 42.0F, 30.0F, Ui.BLUE);
         this.hits.add(PhoneOS.W - 84.0F, y, 84.0F, ROW, () -> os.show(this.more(t, os), PhoneOS.W - 250.0F, Math.min(y + 60.0F, 620.0F)));
      }
   }

   private void player(Graphics2D g, PhoneOS os, Takes.Take t, float y) {
      Tape tape = tape();
      double at = Math.min(t.secs, this.at(t.id));
      if (tape.at(t.id) >= 0.0) {
         this.stands = at;
      }

      float x = Ui.MARGIN;
      float w = PhoneOS.W - Ui.MARGIN * 2.0F;
      wave(g, t.levels, x, y + 2.0F, w, 52.0F, (float)(at / Math.max(0.1, t.secs)), Ui.RED, Ui.TERTIARY);
      this.bar = new float[]{x, y - 4.0F, w, 62.0F};
      Ui.text(g, os.fonts.regular(15.0F), Ui.SECONDARY, Ui.clock(at), x, y + 76.0F);
      Ui.right(g, os.fonts.regular(15.0F), Ui.SECONDARY, "-" + Ui.clock(t.secs - at), x + w, y + 76.0F);
      this.controls(g, os, y + 116.0F, tape.playing(t.id));
      SCISSORS.draw(g, x + 20.0F, y + 116.0F, 32.0F, Ui.BLUE);
      this.hits.add(x - 10.0F, y + 86.0F, 66.0F, 62.0F, () -> this.edit(t));
      Icons.TRASH.draw(g, x + w - 20.0F, y + 116.0F, 30.0F, Ui.BLUE);
      this.hits.add(x + w - 56.0F, y + 86.0F, 66.0F, 62.0F, () -> this.delete(t, os));
   }

   /** Back, play, on, and how fast. */
   private void controls(Graphics2D g, PhoneOS os, float y, boolean plays) {
      float cx = PhoneOS.W * 0.5F;
      this.skip(g, os, cx - 82.0F, y, -15);
      this.skip(g, os, cx + 82.0F, y, 15);
      g.setColor(Ui.LABEL);
      if (plays) {
         g.fill(Ui.round(cx - 15.0F, y - 19.0F, 10.0F, 38.0F, 5.0F));
         g.fill(Ui.round(cx + 5.0F, y - 19.0F, 10.0F, 38.0F, 5.0F));
      } else {
         Path2D.Float p = new Path2D.Float();
         p.moveTo(cx - 13.0F, y - 20.0F);
         p.lineTo(cx + 21.0F, y);
         p.lineTo(cx - 13.0F, y + 20.0F);
         p.closePath();
         g.fill(p);
      }

      this.hits.add(cx - 40.0F, y - 34.0F, 80.0F, 68.0F, this::playOrPause);
      double v = SPEEDS[this.speed];
      float sx = cx + 142.0F;
      Ui.center(g, os.fonts.semibold(18.0F), this.speed == 0 ? Ui.SECONDARY : Ui.BLUE, (v == (int)v ? Integer.toString((int)v) : Double.toString(v)) + "x", sx, y + 7.0F);
      this.hits.add(sx - 24.0F, y - 30.0F, 50.0F, 60.0F, () -> {
         this.speed = (this.speed + 1) % SPEEDS.length;
         tape().speed(SPEEDS[this.speed]);
      });
   }

   private void skip(Graphics2D g, PhoneOS os, float cx, float cy, int secs) {
      float way = Math.signum(secs);
      g.setColor(Ui.LABEL);
      g.setStroke(new BasicStroke(2.6F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.draw(new java.awt.geom.Arc2D.Float(cx - 17.0F, cy - 17.0F, 34.0F, 34.0F, 90.0F, way * 300.0F, java.awt.geom.Arc2D.OPEN));
      Path2D.Float p = new Path2D.Float();
      p.moveTo(cx - way * 5.0F, cy - 23.5F);
      p.lineTo(cx + way * 3.0F, cy - 17.0F);
      p.lineTo(cx - way * 5.0F, cy - 10.5F);
      g.draw(p);
      Ui.center(g, os.fonts.semibold(13.0F), Ui.LABEL, Integer.toString(Math.abs(secs)), cx, cy + 5.0F);
      this.hits.add(cx - 32.0F, cy - 32.0F, 64.0F, 64.0F, () -> this.go((tape().at(this.playing()) >= 0.0 ? tape().at(this.playing()) : this.stands) + secs));
   }

   /** Bars, each as high as it is loud; those before {@code part} of the way in the first color. */
   private static void wave(Graphics2D g, String levels, float x, float y, float w, float h, float part, Color on, Color off) {
      int n = (int)(w / 5.0F);
      for (int i = 0; i < n; i++) {
         int loud = 0;
         int a = (int)((long)i * levels.length() / n);
         int b = Math.max(a + 1, (int)((long)(i + 1) * levels.length() / n));
         for (int k = a; k < b && k < levels.length(); k++) {
            loud = Math.max(loud, Character.digit(levels.charAt(k), 16));
         }

         bar(g, x + i * w / n, y + h * 0.5F, h, loud, (i + 0.5F) / n <= part ? on : off);
      }
   }

   private static void bar(Graphics2D g, float x, float cy, float h, int loud, Color c) {
      float high = Math.max(3.0F, h * (0.06F + 0.94F * (loud / 15.0F) * (loud / 15.0F)));
      g.setColor(c);
      g.fill(new java.awt.geom.RoundRectangle2D.Float(x + 1.0F, cy - high * 0.5F, 3.0F, high, 3.0F, 3.0F));
   }

   private void bottom(Graphics2D g, PhoneOS os, Tape tape) {
      float k = Math.max(0.0F, this.panel.x);
      float top = END - 420.0F * k;
      if (k > 0.01F) {
         g.setColor(new Color(0, 0, 0, (int)(70 * Math.min(1.0F, k))));
         g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      }

      g.setColor(Ui.SHEET);
      g.fill(Ui.round(0.0F, top, PhoneOS.W, PhoneOS.H - top + 60.0F, 34.0F));
      this.hits.add(0.0F, k > 0.5F ? 0.0F : top, PhoneOS.W, PhoneOS.H, () -> {
      });
      float cx = PhoneOS.W * 0.5F;
      Tape.State s = tape.state();
      if (k > 0.3F) {
         String levels = tape.levels();
         Ui.center(g, os.fonts.semibold(25.0F), Ui.LABEL, s == Tape.State.STARTS ? "One moment…" : s == Tape.State.ENDS ? "Saving…" : s == Tape.State.PAUSED ? "Paused" : "Recording", cx, top + 50.0F);
         Ui.center(g, os.fonts.regular(16.0F), Ui.SECONDARY, "It is saved when you put the phone away.", cx, top + 78.0F);
         // The newest in the middle; what was before runs out to the left.
         float mid = top + 168.0F;
         for (int i = 0; i < 48 && i < levels.length(); i++) {
            bar(g, cx - 6.0F - i * 5.0F, mid, 130.0F, Character.digit(levels.charAt(levels.length() - 1 - i), 16), s == Tape.State.PAUSED ? Ui.GRAY : Ui.RED);
         }

         for (int i = 0; i < 48; i++) {
            bar(g, cx + 6.0F + i * 5.0F, mid, 130.0F, 0, Ui.TERTIARY);
         }

         g.setColor(Ui.BLUE);
         g.fill(new Rectangle2D.Float(cx - 1.0F, mid - 76.0F, 2.0F, 152.0F));
         double secs = tape.secs();
         Ui.center(g, os.fonts.bold(50.0F), Ui.LABEL, Ui.clock(secs) + "." + (int)(secs * 10.0 + 0.001) % 10, cx, top + 304.0F);
      }

      float y = 988.0F;
      if (s == Tape.State.OFF) {
         g.setColor(Ui.TERTIARY);
         g.setStroke(new BasicStroke(4.0F));
         g.draw(new Ellipse2D.Float(cx - 42.0F, y - 42.0F, 84.0F, 84.0F));
         g.setColor(Ui.RED);
         g.fill(new Ellipse2D.Float(cx - 35.0F, y - 35.0F, 70.0F, 70.0F));
         this.hits.add(cx - 60.0F, y - 54.0F, 120.0F, 108.0F, () -> this.record(null));
         return;
      }

      if (s == Tape.State.RECORDS || s == Tape.State.PAUSED) {
         boolean paused = s == Tape.State.PAUSED;
         pill(g, os, 30.0F, y - 32.0F, 216.0F, paused ? "Resume" : "Pause", Ui.alpha(Ui.RED, 34), Ui.RED);
         this.hits.add(30.0F, y - 32.0F, 216.0F, 64.0F, () -> tape.pause(!paused));
         pill(g, os, 266.0F, y - 32.0F, 216.0F, "Done", Ui.RED, Color.WHITE);
         this.hits.add(266.0F, y - 32.0F, 216.0F, 64.0F, tape::finish);
      } else if (s == Tape.State.STARTS) {
         pill(g, os, 148.0F, y - 32.0F, 216.0F, "Cancel", Ui.BUTTON, Ui.LABEL);
         this.hits.add(148.0F, y - 32.0F, 216.0F, 64.0F, tape::drop);
      }
   }

   private static void pill(Graphics2D g, PhoneOS os, float x, float y, float w, String label, Color fill, Color ink) {
      g.setColor(fill);
      g.fill(Ui.round(x, y, w, 64.0F, 32.0F));
      String t = Lang.t(label);
      Ui.center(g, Ui.smaller(g, os.fonts.semibold(22.0F), t, w - 28.0F), ink, t, x + w * 0.5F, y + 40.0F);
   }

   private float placed(double secs) {
      return WAVE_X + (float)(secs / Math.max(0.1, this.sound.secs())) * WAVE_W;
   }

   private void editPage(Graphics2D g, PhoneOS os) {
      Tape tape = tape();
      Ui.back(g, os, "Cancel", Ui.BLUE);
      this.hits.add(0.0F, 66.0F, 200.0F, 60.0F, this::leaveEdit);
      boolean changed = !this.before.isEmpty();
      Ui.right(g, os.fonts.semibold(22.0F), changed ? Ui.BLUE : Ui.TERTIARY, "Save", PhoneOS.W - Ui.MARGIN, 102.0F);
      if (changed) {
         this.hits.add(PhoneOS.W - 150.0F, 66.0F, 150.0F, 60.0F, () -> os.show(
            new Menu().add("Save", Icons.CHECK, () -> this.save(false)).add("Save as New", Icons.PLUS, () -> this.save(true)), PhoneOS.W - 250.0F, 126.0F));
      }

      float cx = PhoneOS.W * 0.5F;
      Lang.names(() -> Ui.center(g, os.fonts.semibold(28.0F), Ui.LABEL, Ui.fit(g, os.fonts.semibold(28.0F), this.edits.name, 440.0F), cx, 180.0F));
      Ui.center(g, os.fonts.regular(18.0F), Ui.SECONDARY, Ui.clock(this.sound.secs()), cx, 212.0F);
      g.setColor(Ui.GROUPED_BG);
      g.fill(Ui.round(WAVE_X - 14.0F, WAVE_Y, WAVE_W + 28.0F, WAVE_H, 14.0F));
      float a = this.placed(this.from);
      float b = this.placed(this.to);
      Shape clip = g.getClip();
      wave(g, this.levels, WAVE_X, WAVE_Y + 12.0F, WAVE_W, WAVE_H - 24.0F, 0.0F, Ui.RED, Ui.TERTIARY);
      g.clip(new Rectangle2D.Float(a, WAVE_Y, b - a, WAVE_H));
      g.setColor(Ui.alpha(Ui.YELLOW, 46));
      g.fill(new Rectangle2D.Float(a, WAVE_Y, b - a, WAVE_H));
      wave(g, this.levels, WAVE_X, WAVE_Y + 12.0F, WAVE_W, WAVE_H - 24.0F, 1.0F, Ui.RED, Ui.TERTIARY);
      g.setClip(clip);
      g.setColor(Ui.YELLOW);
      g.fill(new Rectangle2D.Float(a, WAVE_Y, b - a, 4.0F));
      g.fill(new Rectangle2D.Float(a, WAVE_Y + WAVE_H - 4.0F, b - a, 4.0F));
      g.fill(Ui.round(a - 14.0F, WAVE_Y, 14.0F, WAVE_H, 7.0F));
      g.fill(Ui.round(b, WAVE_Y, 14.0F, WAVE_H, 7.0F));
      g.setColor(new Color(90, 70, 0));
      g.fill(Ui.round(a - 9.0F, WAVE_Y + WAVE_H * 0.5F - 16.0F, 4.0F, 32.0F, 2.0F));
      g.fill(Ui.round(b + 5.0F, WAVE_Y + WAVE_H * 0.5F - 16.0F, 4.0F, 32.0F, 2.0F));
      double at = Math.min(this.sound.secs(), this.at("edit"));
      if (tape.at("edit") >= 0.0) {
         this.stands = at;
      }

      float px = this.placed(at);
      g.setColor(Ui.BLUE);
      g.fill(new Rectangle2D.Float(px - 1.5F, WAVE_Y - 12.0F, 3.0F, WAVE_H + 24.0F));
      g.fill(new Ellipse2D.Float(px - 7.0F, WAVE_Y - 20.0F, 14.0F, 14.0F));
      Ui.text(g, os.fonts.semibold(17.0F), Ui.SECONDARY, Ui.clock(this.from), WAVE_X, WAVE_Y + WAVE_H + 36.0F);
      Ui.right(g, os.fonts.semibold(17.0F), Ui.SECONDARY, Ui.clock(this.to), WAVE_X + WAVE_W, WAVE_Y + WAVE_H + 36.0F);
      Ui.center(g, os.fonts.bold(50.0F), Ui.LABEL, Ui.clock(at) + "." + (int)(at * 10.0) % 10, cx, 610.0F);
      this.controls(g, os, 682.0F, tape.playing("edit"));
      pill(g, os, 30.0F, 760.0F, 216.0F, "Keep This Part", Ui.alpha(Ui.BLUE, 32), Ui.BLUE);
      this.hits.add(30.0F, 760.0F, 216.0F, 64.0F, () -> this.cut(true));
      pill(g, os, 266.0F, 760.0F, 216.0F, "Cut This Out", Ui.alpha(Ui.RED, 32), Ui.RED);
      this.hits.add(266.0F, 760.0F, 216.0F, 64.0F, () -> this.cut(false));
      if (changed) {
         pill(g, os, 148.0F, 844.0F, 216.0F, "Undo", Ui.BUTTON, Ui.LABEL);
         this.hits.add(148.0F, 844.0F, 216.0F, 64.0F, this::undo);
      } else {
         Ui.center(g, os.fonts.regular(17.0F), Ui.SECONDARY, "Drag the yellow handles to choose a part.", cx, 880.0F);
      }
   }

   // ------------------------------------------------------------ fingers and keys

   @Override
   public boolean press(float x, float y, PhoneOS os) {
      this.downX = x;
      this.downY = y;
      this.downScroll = this.scroll;
      this.moved = false;
      this.holds = 0;
      if (this.send.open() || tape().state() != Tape.State.OFF) {
         return true;
      }

      if (this.edits != null) {
         if (y > WAVE_Y - 30.0F && y < WAVE_Y + WAVE_H + 20.0F) {
            float a = Math.abs(x - this.placed(this.from) + 7.0F);
            float b = Math.abs(x - this.placed(this.to) - 7.0F);
            this.holds = Math.min(a, b) > 24.0F ? 3 : a <= b ? 1 : 2;
            this.drag(x, y, os);
         }
      } else if (this.bar != null && this.hits.over(x, y, this.bar[0] - 10.0F, this.bar[1], this.bar[2] + 20.0F, this.bar[3]) && y > TOP && y < END) {
         this.holds = 4;
         this.drag(x, y, os);
      } else if (y > TOP && y < END) {
         this.holds = 5;
      }

      return true;
   }

   @Override
   public void drag(float x, float y, PhoneOS os) {
      if (Math.hypot(x - this.downX, y - this.downY) > 8.0) {
         this.moved = true;
      }

      if (this.edits != null && this.holds > 0 && this.holds < 4) {
         double secs = this.sound.secs();
         double at = Math.max(0.0, Math.min(secs, (x - WAVE_X) / WAVE_W * secs));
         // Never so close that they can't be told apart.
         double least = Math.min(secs, Math.max(0.3, secs * 0.01));
         if (this.holds == 1) {
            this.from = Math.min(at, this.to - least);
         } else if (this.holds == 2) {
            this.to = Math.max(at, this.from + least);
         }

         tape().stop();
         this.stands = this.holds == 1 ? this.from : this.holds == 2 ? this.to : at;
         this.hits.bump();
      } else if (this.holds == 4 && this.bar != null) {
         tape().stop();
         this.stands = Math.max(0.0, Math.min(1.0, (x - this.bar[0]) / this.bar[2])) * this.lasts();
         this.hits.bump();
      } else if (this.holds == 5 && this.moved) {
         this.scroll = Math.max(0.0F, Math.min(this.scrollMax, this.downScroll + this.downY - y));
         this.hits.bump();
      }
   }

   @Override
   public void release(float x, float y, PhoneOS os) {
      boolean tap = !this.moved && (this.holds == 0 || this.holds == 5);
      this.holds = 0;
      if (!tap) {
         return;
      }

      if (this.send.open()) {
         this.send.hits.press(x, y);
      } else {
         this.hits.press(x, y);
      }
   }

   @Override
   public Menu menu(float x, float y, PhoneOS os) {
      return this.send.open() ? null : this.hits.menu(x, y);
   }

   @Override
   public void scroll(float x, float y, double amount, PhoneOS os) {
      if (this.send.open()) {
         this.send.scroll(amount);
      } else {
         this.scroll = Math.max(0.0F, Math.min(this.scrollMax, this.scroll - (float)amount * 70.0F));
         this.hits.bump();
      }
   }

   @Override
   public boolean wantsText() {
      return this.playing() != null && tape().state() == Tape.State.OFF && !this.send.open();
   }

   @Override
   public boolean typed(String text, PhoneOS os) {
      if (text.equals(" ") && this.wantsText()) {
         this.playOrPause();
         this.hits.bump();
         return true;
      }

      return false;
   }

   @Override
   public boolean key(int key, PhoneOS os) {
      if (!this.wantsText()) {
         return false;
      }

      int way = key == Keys.LEFT ? -5 : key == Keys.RIGHT ? 5 : 0;
      if (way == 0) {
         return false;
      }

      this.go((tape().at(this.playing()) >= 0.0 ? tape().at(this.playing()) : this.stands) + way);
      this.hits.bump();
      return true;
   }

   @Override
   public boolean back(PhoneOS os) {
      if (this.send.open()) {
         this.send.close();
      } else if (tape().state() != Tape.State.OFF) {
         tape().finish();
      } else if (this.edits != null) {
         this.leaveEdit();
      } else if (this.chosen != null) {
         tape().stop();
         this.chosen = null;
      } else {
         return false;
      }

      this.hits.bump();
      return true;
   }

   @Override
   public void background(PhoneOS os) {
      // It ends by itself as well: the time is up, a call, the phone was put away.
      Takes.Take t = tape().done();
      if (t != null) {
         this.chosen = t.id;
         this.stands = 0.0;
         this.scroll = 0.0F;
         this.unfold.snap(0.0F);
         this.unfold.target = 1.0F;
         if (!os.showing("recorder")) {
            os.notify("recorder", "Recorder", Lang.f("{} was saved", t.name));
         }
      }

      String problem = tape().state() == Tape.State.OFF ? tape().problem() : null;
      if (problem != null && !problem.equals(this.heard)) {
         this.say(problem);
      }

      this.heard = problem;
   }

   private String heard;

   @Override
   public void hidden() {
      tape().stop();
   }

   @Override
   public boolean quit(PhoneOS os) {
      tape().stop();
      tape().finish();
      return true;
   }

   @Override
   public int stateHash() {
      Tape tape = tape();
      boolean goes = tape.state() != Tape.State.OFF && tape.state() != Tape.State.PAUSED || this.playing() != null && tape.playing(this.playing()) || !this.unfold.settled() || !this.panel.settled();
      return ((((this.hits.revision() * 31 + this.send.hits.revision()) * 31 + tape.revision()) * 31 + takes().revision()) * 31 + (this.says() ? 1 : 0)) * 31 + Motion.beat(goes);
   }
}
