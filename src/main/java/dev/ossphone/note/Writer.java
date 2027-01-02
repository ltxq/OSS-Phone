package dev.ossphone.note;

import dev.ossphone.air.AirInbox;
import dev.ossphone.air.AirItem;
import dev.ossphone.comms.Comms;
import dev.ossphone.comms.Pictures;
import dev.ossphone.maps.Places;
import dev.ossphone.note.Note.Mark;
import dev.ossphone.os.Aside;
import dev.ossphone.os.Device;
import dev.ossphone.os.Hits;
import dev.ossphone.os.Icons;
import dev.ossphone.os.Keys;
import dev.ossphone.os.Lang;
import dev.ossphone.os.Menu;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.PhotoRoll;
import dev.ossphone.os.TextEdit;
import dev.ossphone.os.Ui;
import dev.ossphone.os.apps.AirApp;
import dev.ossphone.voice.Takes;
import dev.ossphone.voice.Tape;
import dev.ossphone.web.PhoneBrowser;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;

/** One note, open to be written in. */
public final class Writer {
   private static final Lang.Dates EDITED = new Lang.Dates("d MMMM yyyy 'at' HH:mm");
   private static final float TOP = 174.0F;
   private static final float BAR = 976.0F;
   private static final float PANEL = 752.0F;
   private static final float WIDE = PhoneOS.W - Ui.MARGIN * 2.0F;
   private static final BufferedImage NONE = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);

   /** What the list of notes does for this one. */
   public interface Host {
      void leave();

      /** The menu lines that are the same in the list. */
      void more(Menu m, Note n);
   }

   private enum Panel { NONE, LOOK, PAPER }

   private enum Over { NONE, PHOTOS, RECORDINGS, PICTURE, SKETCH }

   private final Notebook book;
   private final Note note;
   private final Page page;
   private final Color accent;
   private final String from;
   private final Host host;
   private final Lay lay = new Lay();
   private final Hits hits = new Hits();
   private final List<Lay.Spot> spots = new ArrayList<>();
   private final Map<String, BufferedImage> pictures = new ConcurrentHashMap<>();
   private final Set<String> asked = new HashSet<>();
   private final ConcurrentLinkedQueue<Runnable> soon = new ConcurrentLinkedQueue<>();
   private final SketchPad[] sketch = new SketchPad[1];
   private Panel panel = Panel.NONE;
   private Over over = Over.NONE;
   private Mark viewed;
   private List<Path> photos = List.of();
   private final Map<Path, BufferedImage> thumbs = new ConcurrentHashMap<>();
   private final Set<Path> coming = new HashSet<>();
   private float overY;
   private float textY;
   /** The caret moved: the text is scrolled to where it can be seen. */
   private boolean follow;
   private boolean selecting;
   private TextEdit search;
   private List<Integer> found = List.of();
   private int foundAt;
   private String foundOf = "";
   private boolean counts;
   private float pressX;
   /** How wide it is, and where the text begins: on a wide page the lines are not longer than one can read. */
   private int w = PhoneOS.W;
   private float left = Ui.MARGIN;
   private long pressedAt;
   private int presses;
   private int pressedOn = -1;
   /** When a recording was begun from here; 0: none is. */
   private long recordsSince;
   private String says;
   private long saysAt;
   private int loaded;

   /** {@code from}: what the way back is called. */
   public Writer(Notebook book, Note note, Page page, Color accent, String from, Host host) {
      this.book = book;
      this.note = note;
      this.page = page;
      this.accent = accent;
      this.from = from;
      this.host = host;
      this.page.snap(false, false);
   }

   public void wide(float w) {
      this.w = Math.round(w);
      this.left = Math.max(Ui.MARGIN, (this.w - 940.0F) * 0.5F);
   }

   private float aside() {
      return this.over == Over.SKETCH ? (this.w - PhoneOS.W) * 0.5F : 0.0F;
   }

   public Note note() {
      return this.note;
   }

   public Page page() {
      return this.page;
   }

   public boolean empty() {
      return this.page.text().isBlank();
   }

   private void say(String what) {
      this.says = what;
      this.saysAt = System.nanoTime();
      this.hits.bump();
   }

   private float top() {
      return this.search == null ? TOP : TOP + 50.0F;
   }

   private float bottom() {
      return (this.panel == Panel.NONE ? BAR : PANEL) - (this.recordsSince != 0L ? 64.0F : 0.0F);
   }

   // ------------------------------------------------------------ drawing

   public void render(Graphics2D g, PhoneOS os) {
      for (Runnable r = this.soon.poll(); r != null; r = this.soon.poll()) {
         r.run();
      }

      this.recorded();
      if (this.dirty && System.currentTimeMillis() - this.keptAt > 10_000L) {
         // Should the game end suddenly.
         this.keptAt = System.currentTimeMillis();
         this.store();
         Aside.later(() -> {
            this.book.save();
            return null;
         });
      }

      this.hits.clear();
      switch (this.over) {
         case SKETCH -> {
            float aside = this.aside();
            if (aside > 0.0F) {
               g.setColor(Ui.GROUPED_BG);
               g.fillRect(0, 0, this.w, PhoneOS.H);
            }

            g.translate(aside, 0.0F);
            this.sketch[0].render(g, os, this.accent);
            g.translate(-aside, 0.0F);
         }
         case PHOTOS -> this.photoPage(g, os);
         case RECORDINGS -> this.recordingPage(g, os);
         case PICTURE -> this.picturePage(g, os);
         case NONE -> this.paper(g, os);
      }

      if (this.says != null && System.nanoTime() - this.saysAt < 3_000_000_000L) {
         Font f = os.fonts.thai(18.0F);
         float w = Math.min(460.0F, Ui.width(g, f, this.says) + 44.0F);
         g.setColor(new Color(30, 30, 34, 225));
         g.fill(Ui.round((this.w - w) * 0.5F, this.bottom() - 62.0F, w, 44.0F, 22.0F));
         Ui.center(g, f, Color.WHITE, Ui.fit(g, f, this.says, w - 30.0F), this.w * 0.5F, this.bottom() - 33.0F);
      }
   }

   private int lineOf(int index) {
      List<Lay.Line> lines = this.lay.lines();
      for (int i = lines.size() - 1; i > 0; i--) {
         if (lines.get(i).from() <= index) {
            return i;
         }
      }

      return 0;
   }

   /** The end of a wrapped line is the beginning of the next one: a place on this line is before its last letter. */
   private int on(int line, int index) {
      List<Lay.Line> lines = this.lay.lines();
      Lay.Line l = lines.get(line);
      boolean wrapped = line + 1 < lines.size() && lines.get(line + 1).from() == l.to();
      return wrapped && index == l.to() && l.to() > l.from() ? l.before() : index;
   }

   private int indexAt(float x, float y) {
      List<Lay.Line> lines = this.lay.lines();
      float ty = y - this.top() + this.textY;
      int hit = 0;
      for (int i = 0; i < lines.size(); i++) {
         if (lines.get(i).y() <= ty) {
            hit = i;
         }
      }

      return lines.isEmpty() ? 0 : this.on(hit, lines.get(hit).letter(x - this.left));
   }

   private void paper(Graphics2D g, PhoneOS os) {
      int size = this.book.size();
      Lang.names(() -> this.lay.make(g, os.fonts, this.page, this.w - this.left * 2.0F, size, this.note.lines != 0));
      List<Lay.Line> lines = this.lay.lines();
      TextEdit edit = this.page.edit;
      int caretLine = this.lineOf(edit.caret());
      Lay.Line on = lines.get(caretLine);
      float top = this.top();
      float room = this.bottom() - top;
      if (this.follow) {
         this.follow = false;
         this.textY = Math.max(on.y() + on.height() + 16.0F - room, Math.min(this.textY, on.y()));
      }

      this.textY = Math.max(0.0F, Math.min(this.textY, this.lay.height() + 50.0F - room));
      Lay.paper(g, this.note.paper, this.note.lines, this.w, 0.0F, PhoneOS.H, top - this.textY, size);
      this.hits.hold(0.0F, top - 8.0F, this.w, room + 8.0F, () -> this.textMenu(os));
      Shape clip = g.getClip();
      g.clip(new Rectangle2D.Float(0.0F, top - 8.0F, this.w, room + 8.0F));
      String text = this.page.text();
      this.spots.clear();
      this.matches();
      for (int i = this.first(lines); i < lines.size(); i++) {
         Lay.Line l = lines.get(i);
         float y = top + l.y() - this.textY;
         if (y > top + room) {
            break;
         }

         int next = i + 1 < lines.size() ? lines.get(i + 1).from() : l.to();
         for (int k = 0; k < this.found.size(); k++) {
            int a = this.found.get(k);
            int b = a + this.foundOf.length();
            if (b > l.from() && a < l.to()) {
               g.setColor(k == this.foundAt ? new Color(255, 170, 30, 190) : new Color(255, 214, 60, 90));
               float x0 = l.place(Math.max(a, l.from()));
               g.fill(Ui.round(this.left + x0 - 1.0F, y + 2.0F, (b >= l.to() ? l.end() : l.place(b)) - x0 + 2.0F, l.height() - 4.0F, 6.0F));
            }
         }

         if (edit.chosen() && edit.from() < Math.max(l.to(), l.from() + 1) && edit.to() > l.from()) {
            float a = l.place(Math.max(l.from(), edit.from()));
            float b = edit.to() > l.to() || edit.to() == l.to() && next == l.to() ? l.end() + 6.0F : l.place(edit.to());
            g.setColor(Ui.alpha(this.accent, 80));
            g.fill(new Rectangle2D.Float(this.left + a, y, Math.max(3.0F, b - a), l.height()));
         }

         Lang.names(() -> Lay.draw(g, os.fonts, l, text, this.left, y, size, this.accent, (gg, m, x, ty, w, h) -> this.thing(gg, os, m, x, ty, w, h), this.spots));
         if (l.first() && (l.head().kind() == Page.Kind.TODO || l.head().kind() == Page.Kind.DONE)) {
            float ry = Math.max(y, top - 8.0F);
            float rh = Math.min(y + l.height(), top + room) - ry;
            int start = this.page.start(l.to());
            if (rh > 4.0F) {
               this.hits.add(this.left + l.left() - 42.0F * Lay.scale(size), ry, 42.0F * Lay.scale(size), rh, () -> {
                  this.page.tick(start);
                  this.changed(false);
               });
            }
         }

         if (i == caretLine && this.search == null && System.currentTimeMillis() / 530L % 2L == 0L) {
            float h = Math.min(l.height(), Lay.step(size) * 1.2F);
            g.setColor(this.accent);
            g.fill(new Rectangle2D.Float(this.left + l.place(edit.caret()) - 1.0F, y + (l.height() - h) * 0.5F + 2.0F, 3.0F, h - 4.0F));
         }
      }

      for (Lay.Spot s : this.spots) {
         float ry = Math.max(s.y(), top - 8.0F);
         float rh = Math.min(s.y() + s.h(), top + room) - ry;
         if (rh > 4.0F) {
            this.hits.add(s.x(), ry, s.w(), rh, () -> os.show(this.spotMenu(os, s.what()), s.x() + 20.0F, s.y() + s.h()));
         }
      }

      g.setClip(clip);
      if (text.isEmpty()) {
         Ui.text(g, os.fonts.regular(18.0F), Ui.TERTIARY, "Type with your keyboard. Enter for a new line.", this.left, top + 76.0F);
      }

      this.header(g, os);
      if (this.recordsSince != 0L) {
         this.recordBar(g, os, this.bottom());
      }

      switch (this.panel) {
         case NONE -> this.bar(g, os);
         case LOOK -> this.looks(g, os);
         case PAPER -> this.papers(g, os);
      }
   }

   /** The first line that can be seen. */
   private int first(List<Lay.Line> lines) {
      int a = 0;
      int b = lines.size() - 1;
      while (a < b) {
         int m = (a + b) / 2;
         if (lines.get(m).y() + lines.get(m).height() < this.textY - 10.0F) {
            a = m + 1;
         } else {
            b = m;
         }
      }

      return a;
   }

   private void header(Graphics2D g, PhoneOS os) {
      g.setColor(Papers.paper(this.note.paper));
      g.fill(new Rectangle2D.Float(0.0F, 0.0F, this.w, this.top() - 8.0F));
      Icons.CHEVRON_LEFT.draw(g, 26.0F, 96.0F, 26.0F, this.accent);
      Font back = os.fonts.thai(22.0F);
      Ui.text(g, back, this.accent, Ui.fit(g, back, this.from, 138.0F), 42.0F, 104.0F);
      this.hits.add(0.0F, 66.0F, 186.0F, 58.0F, this.host::leave);
      Signs.UNDO.draw(g, 214.0F, 96.0F, 28.0F, this.page.canUndo() ? this.accent : Ui.TERTIARY);
      this.hits.add(190.0F, 66.0F, 48.0F, 58.0F, () -> {
         if (this.page.undo()) {
            this.changed(true);
         }
      });
      Signs.REDO.draw(g, 264.0F, 96.0F, 28.0F, this.page.canRedo() ? this.accent : Ui.TERTIARY);
      this.hits.add(240.0F, 66.0F, 48.0F, 58.0F, () -> {
         if (this.page.redo()) {
            this.changed(true);
         }
      });
      Icons.MORE.draw(g, 314.0F, 96.0F, 28.0F, this.accent);
      os.corners(g, this.hits, 366.0F, 96.0F, this.accent);
      this.hits.add(290.0F, 66.0F, 48.0F, 58.0F, () -> os.show(this.noteMenu(os), 380.0F, 112.0F));
      Ui.right(g, os.fonts.semibold(22.0F), this.accent, "Done", this.w - Ui.MARGIN, 104.0F);
      this.hits.add(this.w - 112.0F, 66.0F, 112.0F, 58.0F, this.host::leave);
      String line = this.counts ? Lang.f("{} words", this.words()) + "  \u00b7  " + Lang.f("{} letters", this.letters)
         : EDITED.format(Instant.ofEpochMilli(this.note.edited).atZone(ZoneId.systemDefault()));
      Font f = os.fonts.regular(15.0F);
      Ui.center(g, f, Ui.SECONDARY, line, this.w * 0.5F, 150.0F);
      this.hits.add(100.0F, 130.0F, this.w - 200.0F, 30.0F, () -> this.counts = !this.counts);
      float x = this.w * 0.5F - Ui.width(g, f, line) * 0.5F - 16.0F;
      if (this.note.locked()) {
         Icons.LOCK.draw(g, x, 145.0F, 16.0F, Ui.SECONDARY);
         x -= 20.0F;
      }

      if (this.note.remind != 0L) {
         Signs.BELL.draw(g, x, 145.0F, 16.0F, this.accent);
      }

      if (this.search != null) {
         this.searchBar(g, os);
      }
   }

   private int wordsOf = -1;
   private int words;
   private int letters;

   private int words() {
      if (this.wordsOf != this.page.revision()) {
         this.wordsOf = this.page.revision();
         String plain = Page.plain(this.page.text());
         this.words = Notebook.words(plain);
         this.letters = (int)plain.codePoints().filter(c -> !Character.isWhitespace(c)).count();
      }

      return this.words;
   }

   private void button(Graphics2D g, float cx, float cy, Icons.Glyph glyph, boolean on, Runnable what) {
      if (on) {
         g.setColor(Ui.alpha(this.accent, 55));
         g.fill(Ui.round(cx - 27.0F, cy - 23.0F, 54.0F, 46.0F, 13.0F));
      }

      glyph.draw(g, cx, cy, 28.0F, this.accent);
      this.hits.add(cx - 36.0F, cy - 30.0F, 72.0F, 60.0F, what);
   }

   private void floor(Graphics2D g, float y) {
      g.setColor(Ui.BAR);
      g.fill(new Rectangle2D.Float(0.0F, y, this.w, PhoneOS.H - y));
      g.setColor(Ui.SEPARATOR);
      g.fill(new Rectangle2D.Float(0.0F, y, this.w, 1.0F));
      // What is under it is not to be tapped through it.
      this.hits.add(0.0F, y, this.w, PhoneOS.H - y, () -> {
      });
   }

   private void bar(Graphics2D g, PhoneOS os) {
      this.floor(g, BAR);
      float y = 1012.0F;
      Font f = os.fonts.system().semibold(27.0F);
      this.button(g, 48.0F, y, (gg, cx, cy, s, c) -> Ui.center(gg, f, c, "Aa", cx, cy + 9.0F), false, () -> this.panel = Panel.LOOK);
      this.button(g, 131.0F, y, Signs.TODO, false, () -> {
         this.page.list(Page.Kind.TODO);
         this.changed(true);
      });
      this.button(g, 214.0F, y, Icons.PHOTO, false, this::choosePhoto);
      this.button(g, 297.0F, y, Signs.PEN, false, this::draw);
      this.button(g, 380.0F, y, Icons.MIC, this.recordsSince != 0L, () -> {
         this.over = Over.RECORDINGS;
         this.overY = 0.0F;
      });
      this.button(g, 463.0F, y, Icons.PLUS, false, () -> os.show(this.insertMenu(os), 463.0F, 700.0F));
   }

   private void segment(Graphics2D g, float x, float y, float w, String label, Font f, boolean on, Runnable what) {
      g.setColor(on ? this.accent : Ui.FILL);
      g.fill(Ui.round(x, y - 21.0F, w, 42.0F, 11.0F));
      Font fit = Ui.smaller(g, f, Lang.t(label), w - 12.0F);
      String s = Lang.t(label);
      Ui.text(g, fit, on ? Color.WHITE : Ui.LABEL, s, x + (w - Ui.width(g, fit, s)) * 0.5F, y + fit.getSize2D() * 0.36F);
      this.hits.add(x, y - 25.0F, w, 50.0F, what);
   }

   private void sign(Graphics2D g, float x, float y, float w, Icons.Glyph glyph, boolean on, Runnable what) {
      g.setColor(on ? this.accent : Ui.FILL);
      g.fill(Ui.round(x, y - 21.0F, w, 42.0F, 11.0F));
      glyph.draw(g, x + w * 0.5F, y, 24.0F, on ? Color.WHITE : Ui.LABEL);
      this.hits.add(x, y - 25.0F, w, 50.0F, what);
   }

   private void closer(Graphics2D g, float x, float y) {
      g.setColor(this.accent);
      g.setStroke(new BasicStroke(3.6F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      java.awt.geom.Path2D.Float p = new java.awt.geom.Path2D.Float();
      p.moveTo(x - 10.0F, y - 5.0F);
      p.lineTo(x, y + 5.0F);
      p.lineTo(x + 10.0F, y - 5.0F);
      g.draw(p);
      this.hits.add(x - 28.0F, y - 26.0F, 56.0F, 52.0F, () -> {
         this.panel = Panel.NONE;
         this.follow = true;
      });
   }

   private void look(String kind, String value) {
      this.page.toggle(kind, value);
      this.changed(true);
   }

   /** Headings, weights, lists and colors. */
   private void looks(Graphics2D g, PhoneOS os) {
      this.floor(g, PANEL);
      float y = PANEL + 36.0F;
      String style = this.page.style(this.page.edit.from());
      String[] names = {"Title", "Heading", "Subheading", "Body"};
      String[] kinds = {Page.TITLE, Page.HEADING, Page.SMALL_HEADING, null};
      float w = 102.0F;
      for (int i = 0; i < 4; i++) {
         String k = kinds[i];
         this.segment(g, 16.0F + i * 108.0F, y, w, names[i], os.fonts.semibold(18.0F), k == null ? style == null : k.equals(style), () -> {
            this.page.line(k);
            this.changed(true);
         });
      }

      this.closer(g, 474.0F, y);
      y += 56.0F;
      Fontier[] looks = {
         new Fontier(Page.BOLD, "B", os.fonts.system().bold(23.0F)), new Fontier(Page.ITALIC, "I", os.fonts.system().regular(23.0F).deriveFont(java.awt.geom.AffineTransform.getShearInstance(-0.22, 0.0))),
         new Fontier(Page.UNDER, "U", os.fonts.system().regular(23.0F)), new Fontier(Page.STRIKE, "S", os.fonts.system().regular(23.0F))
      };
      for (int i = 0; i < looks.length; i++) {
         Fontier l = looks[i];
         boolean on = this.page.has(l.kind) != null;
         this.sign(g, 16.0F + i * 60.0F, y, 54.0F, (gg, cx, cy, s, c) -> {
            float lw = Ui.width(gg, l.font, l.letter);
            gg.setColor(c);
            gg.setFont(l.font);
            gg.drawString(l.letter, cx - lw * 0.5F, cy + 8.0F);
            if (l.kind.equals(Page.UNDER) || l.kind.equals(Page.STRIKE)) {
               float ly = l.kind.equals(Page.UNDER) ? cy + 12.0F : cy;
               gg.fill(new Rectangle2D.Float(cx - lw * 0.5F - 2.0F, ly, lw + 4.0F, 2.0F));
            }
         }, on, () -> this.look(l.kind, null));
      }

      this.sign(g, 262.0F, y, 54.0F, Signs.QUOTE, Page.QUOTE.equals(style), () -> {
         this.page.line(Page.QUOTE);
         this.changed(true);
      });
      this.segment(g, 322.0F, y, 174.0F, "Plain Text", os.fonts.regular(18.0F), false, () -> {
         this.page.plain();
         this.changed(true);
      });
      y += 56.0F;
      Page.Kind now = Page.head(this.page.line(this.page.edit.from())).kind();
      this.sign(g, 16.0F, y, 91.0F, Signs.TODO, now == Page.Kind.TODO || now == Page.Kind.DONE, () -> this.list(Page.Kind.TODO));
      this.sign(g, 113.0F, y, 91.0F, Signs.BULLETS, now == Page.Kind.BULLET, () -> this.list(Page.Kind.BULLET));
      this.sign(g, 210.0F, y, 91.0F, (gg, cx, cy, s, c) -> Ui.center(gg, os.fonts.system().semibold(20.0F), c, "1. 2.", cx, cy + 7.0F), now == Page.Kind.NUMBER, () -> this.list(Page.Kind.NUMBER));
      this.sign(g, 307.0F, y, 91.0F, Signs.LEFT, false, () -> this.shift(-1));
      this.sign(g, 405.0F, y, 91.0F, Signs.RIGHT, false, () -> this.shift(1));
      y += 54.0F;
      String ink = this.page.has(Page.INK);
      this.swatch(g, 40.0F, y, Ui.LABEL, ink == null, false, () -> this.uncolor(Page.INK));
      for (int i = 0; i < Papers.INKS; i++) {
         String v = Integer.toString(i);
         this.swatch(g, 40.0F + (i + 1) * 61.5F, y, Papers.ink(i), v.equals(ink), false, () -> this.look(Page.INK, v));
      }

      y += 50.0F;
      String hl = this.page.has(Page.MARKER);
      this.swatch(g, 40.0F, y, null, hl == null, true, () -> this.uncolor(Page.MARKER));
      for (int i = 0; i < Papers.MARKERS; i++) {
         String v = Integer.toString(i);
         this.swatch(g, 40.0F + (i + 1) * 61.5F, y, Papers.marker(i), v.equals(hl), true, () -> this.look(Page.MARKER, v));
      }

      Ui.text(g, os.fonts.regular(16.0F), Ui.SECONDARY, "Highlight", 388.0F, y + 6.0F);
   }

   private record Fontier(String kind, String letter, Font font) {
   }

   private void uncolor(String kind) {
      if (this.page.has(kind) != null) {
         this.look(kind, null);
      }
   }

   private void list(Page.Kind k) {
      this.page.list(k);
      this.changed(true);
   }

   private void shift(int by) {
      this.page.shift(by);
      this.changed(true);
   }

   /** {@code c}: null: none. */
   private void swatch(Graphics2D g, float cx, float cy, Color c, boolean on, boolean square, Runnable what) {
      float r = 15.0F;
      Shape s = square ? Ui.round(cx - r, cy - r, r * 2.0F, r * 2.0F, 8.0F) : new Ellipse2D.Float(cx - r, cy - r, r * 2.0F, r * 2.0F);
      g.setColor(c == null ? Ui.FILL : c);
      g.fill(s);
      g.setStroke(new BasicStroke(1.0F));
      g.setColor(Ui.SEPARATOR);
      g.draw(s);
      if (c == null) {
         g.setColor(Ui.RED);
         g.setStroke(new BasicStroke(2.4F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
         g.draw(new java.awt.geom.Line2D.Float(cx - 8.0F, cy + 8.0F, cx + 8.0F, cy - 8.0F));
      }

      if (on) {
         float o = r + 5.0F;
         g.setColor(this.accent);
         g.setStroke(new BasicStroke(3.0F));
         g.draw(square ? Ui.round(cx - o, cy - o, o * 2.0F, o * 2.0F, 11.0F) : new Ellipse2D.Float(cx - o, cy - o, o * 2.0F, o * 2.0F));
      }

      this.hits.add(cx - 30.0F, cy - 24.0F, 60.0F, 48.0F, what);
   }

   private void papers(Graphics2D g, PhoneOS os) {
      this.floor(g, PANEL);
      float y = PANEL + 40.0F;
      Ui.text(g, os.fonts.semibold(20.0F), Ui.LABEL, "Paper", Ui.MARGIN, y + 7.0F);
      this.closer(g, 474.0F, y);
      y += 54.0F;
      for (int i = 0; i < Papers.COUNT; i++) {
         int p = i;
         this.swatch(g, 42.0F + i * 61.0F, y, Papers.paper(i), this.note.paper == i, false, () -> {
            this.note.paper = p;
            this.book.save();
         });
      }

      y += 60.0F;
      for (int i = 0; i < Papers.LINES.length; i++) {
         int l = i;
         this.segment(g, 16.0F + i * 121.0F, y, 115.0F, Papers.LINES[i], os.fonts.semibold(18.0F), this.note.lines == i, () -> {
            this.note.lines = l;
            this.book.save();
         });
      }

      y += 62.0F;
      for (int i = 0; i < 4; i++) {
         int s = i;
         Font f = os.fonts.system().semibold(16.0F + i * 4.0F);
         boolean on = this.book.size() == i;
         this.sign(g, 16.0F + i * 121.0F, y, 115.0F, (gg, cx, cy, z, c) -> Ui.center(gg, f, c, "Aa", cx, cy + f.getSize2D() * 0.35F), on, () -> {
            this.book.size(s);
            this.follow = true;
         });
      }
   }

   // ------------------------------------------------------------ finding

   private void searchBar(Graphics2D g, PhoneOS os) {
      float y = 168.0F;
      float w = 320.0F;
      g.setColor(Ui.FILL);
      g.fill(Ui.round(Ui.INSET, y, w, 42.0F, 12.0F));
      Icons.MAGNIFIER.draw(g, Ui.INSET + 22.0F, y + 21.0F, 19.0F, Ui.SECONDARY);
      this.search.line(g, os.fonts.thai(20.0F), Ui.LABEL, this.accent, "Find", Ui.INSET + 42.0F, y + 28.0F, w - 130.0F, true);
      String n = this.found.isEmpty() ? this.search.text().isEmpty() ? "" : "0" : this.foundAt + 1 + " / " + this.found.size();
      Ui.right(g, os.fonts.regular(16.0F), Ui.SECONDARY, n, Ui.INSET + w - 12.0F, y + 27.0F);
      this.hits.add(Ui.INSET, y, w, 42.0F, () -> this.search.pressLine(this.pressX));
      Icons.ARROW_UP.draw(g, 368.0F, y + 21.0F, 24.0F, this.found.isEmpty() ? Ui.TERTIARY : this.accent);
      this.hits.add(346.0F, y - 4.0F, 44.0F, 50.0F, () -> this.next(-1));
      Icons.ARROW_DOWN.draw(g, 412.0F, y + 21.0F, 24.0F, this.found.isEmpty() ? Ui.TERTIARY : this.accent);
      this.hits.add(390.0F, y - 4.0F, 44.0F, 50.0F, () -> this.next(1));
      Icons.MORE.draw(g, 454.0F, y + 21.0F, 24.0F, this.accent);
      this.hits.add(434.0F, y - 4.0F, 40.0F, 50.0F, () -> os.show(new Menu().add(!this.found.isEmpty(), "Replace All", Icons.LETTERS, () -> os.ask("Replace All", "With", "", with -> {
         int k = this.page.replaceAll(this.search.text(), with);
         this.changed(false);
         this.say(Lang.f("{} replaced", k));
      })).add("Done", Icons.CHECK, this::endSearch), 454.0F, y + 40.0F));
      g.setColor(Ui.GRAY);
      g.setStroke(new BasicStroke(3.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.draw(new java.awt.geom.Line2D.Float(484.0F, y + 14.0F, 498.0F, y + 28.0F));
      g.draw(new java.awt.geom.Line2D.Float(484.0F, y + 28.0F, 498.0F, y + 14.0F));
      this.hits.add(474.0F, y - 4.0F, 38.0F, 50.0F, this::endSearch);
   }

   private int foundIn = -1;

   private void matches() {
      String what = this.search == null ? "" : this.search.text();
      if (!what.equals(this.foundOf) || this.foundIn != this.page.revision()) {
         boolean other = !what.equals(this.foundOf);
         this.foundOf = what;
         this.foundIn = this.page.revision();
         this.found = this.page.find(what);
         this.foundAt = other ? 0 : Math.max(0, Math.min(this.foundAt, this.found.size() - 1));
         if (other && !this.found.isEmpty()) {
            this.show(this.found.get(0));
         }
      }
   }

   /** Scrolls so that this letter can be seen. */
   private void show(int index) {
      Lay.Line l = this.lay.lines().get(this.lineOf(index));
      float room = this.bottom() - this.top();
      if (l.y() < this.textY || l.y() + l.height() > this.textY + room - 20.0F) {
         this.textY = Math.max(0.0F, l.y() - room * 0.35F);
      }
   }

   private void next(int by) {
      if (!this.found.isEmpty()) {
         this.foundAt = Math.floorMod(this.foundAt + by, this.found.size());
         this.show(this.found.get(this.foundAt));
      }
   }

   private void endSearch() {
      if (!this.found.isEmpty()) {
         this.page.go(this.found.get(this.foundAt), false);
      }

      this.search = null;
      this.follow = true;
   }

   // ------------------------------------------------------------ menus

   private Menu textMenu(PhoneOS os) {
      boolean some = this.page.edit.chosen();
      return new Menu().add(some, "Copy", Icons.COPY, () -> Device.get().copy(Page.plain(this.page.edit.selected()))).add(some, "Cut", Icons.COPY, () -> {
         this.page.key(Keys.CUT);
         this.changed(true);
      }).add("Paste", Icons.COMPOSE, () -> Device.get().paste(t -> this.soon.add(() -> {
         this.page.type(Page.clean(t));
         this.changed(true);
      }))).add(!this.page.text().isEmpty(), "Select All", Icons.LIST, () -> this.page.edit.key(Keys.ALL)).add(some, "Bold", Icons.LETTERS, () -> this.look(Page.BOLD, null)).add(some, "Highlight", Icons.PALETTE, () -> this.look(Page.MARKER, "0"))
         .add("Text Style", Icons.LETTERS, () -> {
            this.panel = Panel.LOOK;
            this.follow = true;
         });
   }

   private Menu spotMenu(PhoneOS os, String what) {
      Menu m = new Menu();
      if (what.startsWith("http")) {
         m.add("Open Link", Icons.GLOBE, () -> {
            PhoneBrowser.get().newTab();
            PhoneBrowser.get().go(what);
            os.openApp("browser");
         });
      } else {
         Places.Place p = Notebook.place(what, this.placeName(what));
         if (p != null) {
            m.add("Take Me There", Icons.LOCATION, () -> {
               if (Places.add(p)) {
                  Places.guide(p);
                  this.say(Places.way(p, Device.get().world()));
               } else {
                  this.say("Only inside a world");
               }
            });
            m.add("Add Pin to Map", Icons.PIN, () -> this.say(Places.add(p) ? "The pin is on the map" : "Only inside a world"));
         }
      }

      return m.add("Copy", Icons.COPY, () -> Device.get().copy(what));
   }

   /** What stands on the line before the place, or else the title of the note. */
   private String placeName(String what) {
      int at = this.page.text().indexOf(what);
      String line = at < 0 ? "" : Notebook.bare(this.page.line(at));
      int cut = line.indexOf(what);
      String name = cut > 0 ? line.substring(0, cut).replaceAll("[\\s:\\-\u2013]+$", "") : "";
      String title = Notebook.title(Note.of(this.page.text()));
      name = name.isBlank() ? title.equals(line) ? "" : title : name;
      return name.isBlank() ? "Note" : name.length() > 40 ? name.substring(0, 40) : name;
   }

   private Menu noteMenu(PhoneOS os) {
      Menu m = new Menu();
      int[] ticks = Page.ticks(this.page.text());
      m.add("Find in Note", Icons.MAGNIFIER, () -> {
         this.search = new TextEdit("", 60);
         this.foundOf = "";
      });
      m.add("Paper and Size", Icons.PALETTE, () -> {
         this.panel = Panel.PAPER;
         this.follow = true;
      });
      m.add(ticks[1] > 0, "Checklist", Signs.TODO, () -> os.show(new Menu().add(ticks[0] < ticks[1], "Tick All", Signs.TODO, () -> {
         this.page.tickAll(true);
         this.changed(false);
      }).add(ticks[0] > 0, "Untick All", Icons.BACK, () -> {
         this.page.tickAll(false);
         this.changed(false);
      }).add(ticks[0] > 0, "Move Ticked Down", Icons.ARROW_DOWN, () -> {
         this.page.clear(false);
         this.changed(false);
      }).red("Remove Ticked", Icons.TRASH, () -> {
         this.page.clear(true);
         this.changed(false);
      }), 430.0F, 112.0F));
      this.host.more(m, this.note);
      return m;
   }

   private Menu insertMenu(PhoneOS os) {
      return new Menu().add("Date and Time", Icons.CLOCK_SMALL, () -> this.type(EDITED.format(Instant.now().atZone(ZoneId.systemDefault()))))
         .add("Where I Am", Icons.LOCATION, () -> this.type(Notebook.here()))
         .add("Newest Photo", Icons.PHOTO, this::newest)
         .add("From Computer", Icons.FOLDER, this::bring)
         .add("Dividing Line", Icons.LIST, () -> this.type("\u2500".repeat(20)));
   }

   private void type(String s) {
      this.page.type(s);
      this.changed(true);
   }

   // ------------------------------------------------------------ pictures

   private void choosePhoto() {
      this.photos = PhotoRoll.all();
      this.over = Over.PHOTOS;
      this.overY = 0.0F;
   }

   private void newest() {
      List<Path> all = PhotoRoll.all();
      if (all.isEmpty()) {
         this.say("No photos yet");
      } else {
         this.insert(all.get(0));
      }
   }

   private void bring() {
      PhotoRoll.bring(files -> this.soon.add(() -> files.forEach(this::insert)));
   }

   /** Reads and shrinks it in the background. */
   private void insert(Path file) {
      this.over = Over.NONE;
      boolean locked = this.note.locked();
      Aside.later(() -> {
         try {
            Pictures.Picture p = Pictures.read(Files.readAllBytes(file));
            return p == null ? null : this.book.keep(p.image(), false, locked);
         } catch (IOException e) {
            return null;
         }
      }).thenAccept(v -> this.soon.add(() -> this.put(v)));
   }

   private void put(String value) {
      if (value == null) {
         this.say("This picture can't be read");
      } else {
         this.page.put(Page.PICTURE, value);
         this.changed(true);
      }
   }

   private void draw() {
      this.sketch[0] = new SketchPad(() -> this.over = Over.NONE, img -> {
         this.over = Over.NONE;
         this.put(this.book.keep(img, true, this.note.locked()));
      });
      this.over = Over.SKETCH;
   }

   /** As wide as it is shown; null while it is read, {@link #NONE} if it is gone. */
   private BufferedImage picture(String value, int w) {
      String key = value + "@" + w;
      BufferedImage img = this.pictures.get(key);
      if (img == null && this.asked.add(key)) {
         Aside.later(() -> {
            BufferedImage all = this.book.picture(value);
            return all == null ? NONE : all.getWidth() <= w ? all : Pictures.fit(all, Math.max(w, Math.round(w * (float)all.getHeight() / all.getWidth())));
         }).thenAccept(p -> {
            this.pictures.put(key, p);
            this.loaded++;
         });
      }

      return img;
   }

   private void thing(Graphics2D g, PhoneOS os, Mark m, float x, float y, float w, float h) {
      float top = Math.max(y, this.top() - 8.0F);
      float tall = Math.min(y + h, this.bottom()) - top;
      if (m.kind().equals(Page.RECORDING)) {
         this.recording(g, os, m, x, y, w, h);
         if (tall > 4.0F) {
            this.hits.add(x, top, w, tall, () -> this.playOrPause(m.value()));
            this.hits.hold(x, top, w, tall, () -> new Menu().add("Open in Recorder", Icons.MIC, () -> os.openApp("recorder")).red("Remove", Icons.TRASH, () -> this.remove(m)));
         }

         return;
      }

      BufferedImage img = this.picture(m.value(), Math.round(w));
      Shape clip = g.getClip();
      g.clip(Ui.round(x, y, w, h, 14.0F));
      if (img == null || img == NONE) {
         g.setColor(Ui.BLANK);
         g.fill(new Rectangle2D.Float(x, y, w, h));
         Icons.PHOTO.draw(g, x + w * 0.5F, y + h * 0.5F, Math.min(46.0F, h * 0.5F), Ui.TERTIARY);
      } else {
         java.awt.geom.AffineTransform at = java.awt.geom.AffineTransform.getTranslateInstance(x, y);
         at.scale(w / img.getWidth(), h / img.getHeight());
         g.drawImage(img, at, null);
      }

      g.setClip(clip);
      if (tall > 4.0F) {
         this.hits.add(x, top, w, tall, () -> {
            this.viewed = m;
            this.over = Over.PICTURE;
         });
         this.hits.hold(x, top, w, tall, () -> this.pictureMenu(m));
      }
   }

   private Menu pictureMenu(Mark m) {
      boolean large = !m.value().endsWith("|0");
      return new Menu().add(large ? "Smaller" : "Larger", Icons.PHOTO, () -> {
         this.page.value(m, m.value().substring(0, m.value().length() - 1) + (large ? "0" : "1"));
         this.changed(false);
      }).add("Save to Photos", Icons.ARROW_DOWN, () -> this.toPhotos(this.book.picture(m.value()))).red("Remove", Icons.TRASH, () -> this.remove(m));
   }

   private void remove(Mark m) {
      this.over = Over.NONE;
      this.page.remove(m);
      this.changed(false);
   }

   private Path toPhotos(BufferedImage img) {
      try {
         Path p = img == null ? null : AirInbox.savePhoto(Pictures.jpeg(img, 0.94F), "note_");
         this.say(p == null ? "This picture can't be read" : "Saved to Photos");
         return p;
      } catch (IOException e) {
         this.say("Could not save it");
         return null;
      }
   }

   /** The whole note as one picture. */
   public static BufferedImage portrait(Notebook book, Note note, Page page, PhoneOS os, Color accent) {
      BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
      Graphics2D pg = probe.createGraphics();
      Ui.quality(pg);
      Lay lay = new Lay();
      Lang.names(() -> lay.make(pg, os.fonts, page, WIDE, book.size(), note.lines != 0));
      pg.dispose();
      int k = 2;
      // No picture is taller than this: a very long note ends there.
      int h = Math.min(12_000, Math.round(lay.height()) + 96);
      BufferedImage img = new BufferedImage(PhoneOS.W * k, h * k, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = img.createGraphics();
      Ui.quality(g);
      g.scale(k, k);
      Lay.paper(g, note.paper, note.lines, PhoneOS.W, 0.0F, h, 48.0F, book.size());
      Map<String, BufferedImage> read = new HashMap<>();
      Lang.names(() -> {
         for (Lay.Line l : lay.lines()) {
            if (48.0F + l.y() + l.height() > h) {
               break;
            }

            Lay.draw(g, os.fonts, l, page.text(), Ui.MARGIN, 48.0F + l.y(), book.size(), accent, (gg, m, x, y, w, th) -> {
               BufferedImage p = m.kind().equals(Page.PICTURE) ? read.computeIfAbsent(m.value(), v -> java.util.Objects.requireNonNullElse(book.picture(v), NONE)) : NONE;
               gg.setColor(Ui.BLANK);
               gg.fill(Ui.round(x, y, w, th, 14.0F));
               if (p != NONE) {
                  BufferedImage fit = p.getWidth() <= w * 2.0F ? p : Pictures.fit(p, Math.round(Math.max(w, th) * 2.0F));
                  java.awt.geom.AffineTransform at = java.awt.geom.AffineTransform.getTranslateInstance(x, y);
                  at.scale(w / fit.getWidth(), th / fit.getHeight());
                  gg.drawImage(fit, at, null);
               } else if (m.kind().equals(Page.RECORDING)) {
                  Icons.MIC.draw(gg, x + 34.0F, y + th * 0.5F, 28.0F, accent);
               }
            }, null);
         }
      });
      g.dispose();
      return img;
   }

   /** The menu for sending a note elsewhere. */
   public static Menu shareMenu(Notebook book, Note n, Page page, PhoneOS os, Color accent, Runnable before, Consumer<String> says) {
      return new Menu().add(!Page.plain(page.text()).isBlank(), "Send as Text", Icons.SHARE, () -> {
         before.run();
         AirApp.share(os, AirItem.note(Page.plain(page.text())));
      }).add("Send as Picture", Icons.PHOTO, () -> {
         Path p = save(portrait(book, n, page, os, accent));
         if (p != null) {
            before.run();
            AirApp.share(os, AirItem.photo(p));
         }
      }).add("Save to Photos", Icons.ARROW_DOWN, () -> says.accept(save(portrait(book, n, page, os, accent)) == null ? "Could not save it" : "Saved to Photos"));
   }

   private static Path save(BufferedImage img) {
      try {
         return AirInbox.savePhoto(Pictures.jpeg(img, 0.94F), "note_");
      } catch (IOException e) {
         return null;
      }
   }

   private void top(Graphics2D g, PhoneOS os, String title, String right, Runnable then) {
      g.setColor(Ui.GROUPED_BG);
      g.fillRect(0, 0, this.w, 176);
      Ui.text(g, os.fonts.regular(22.0F), this.accent, "Cancel", Ui.MARGIN, 104.0F);
      this.hits.add(0.0F, 0.0F, this.w, 176.0F, () -> {
      });
      this.hits.add(0.0F, 66.0F, 150.0F, 58.0F, () -> this.over = Over.NONE);
      if (right != null) {
         Ui.right(g, os.fonts.regular(22.0F), this.accent, right, this.w - Ui.MARGIN, 104.0F);
         this.hits.add(this.w - 210.0F, 66.0F, 210.0F, 58.0F, then);
      }

      Ui.largeTitle(g, os, title, 160.0F, Ui.LABEL);
   }

   private void photoPage(Graphics2D g, PhoneOS os) {
      g.setColor(Ui.GROUPED_BG);
      g.fillRect(0, 0, this.w, PhoneOS.H);
      int across = Math.max(3, Math.round(this.w / 200.0F));
      float cell = this.w / (float)across;
      int rows = (this.photos.size() + across - 1) / across;
      this.overY = Math.max(0.0F, Math.min(this.overY, rows * cell + 240.0F - PhoneOS.H));
      for (int i = 0; i < this.photos.size(); i++) {
         Path p = this.photos.get(i);
         float x = i % across * cell;
         float y = 180.0F + i / across * cell - this.overY;
         if (y + cell < 150.0F || y > PhoneOS.H) {
            continue;
         }

         BufferedImage t = this.thumbs.get(p);
         if (t == null) {
            g.setColor(Ui.BLANK);
            g.fill(new Rectangle2D.Float(x + 1.0F, y + 1.0F, cell - 2.0F, cell - 2.0F));
            if (this.coming.add(p)) {
               Aside.later(() -> square(p)).thenAccept(b -> {
                  this.thumbs.put(p, b);
                  this.loaded++;
               });
            }
         } else {
            g.drawImage(t, (int)(x + 1.0F), (int)(y + 1.0F), (int)cell - 1, (int)cell - 1, null);
         }

         this.hits.add(x, y, cell, cell, () -> this.insert(p));
      }

      if (this.photos.isEmpty()) {
         Ui.center(g, os.fonts.semibold(24.0F), Ui.LABEL, "No photos yet", this.w * 0.5F, 470.0F);
      }

      this.top(g, os, "Photos", "From Computer", this::bring);
   }

   private static BufferedImage square(Path p) {
      try {
         Pictures.Picture all = Pictures.read(Files.readAllBytes(p));
         if (all != null) {
            BufferedImage i = all.image();
            int s = Math.min(i.getWidth(), i.getHeight());
            return Pictures.fit(i.getSubimage((i.getWidth() - s) / 2, (i.getHeight() - s) / 2, s, s), 171);
         }
      } catch (IOException | RuntimeException e) {
         // Shown as an empty one.
      }

      return NONE;
   }

   private void picturePage(Graphics2D g, PhoneOS os) {
      g.setColor(Color.BLACK);
      g.fillRect(0, 0, this.w, PhoneOS.H);
      BufferedImage img = this.picture(this.viewed.value(), 2 * this.w);
      if (img != null && img != NONE) {
         float k = Math.min(this.w / (float)img.getWidth(), 860.0F / img.getHeight());
         java.awt.geom.AffineTransform at = java.awt.geom.AffineTransform.getTranslateInstance((this.w - img.getWidth() * k) * 0.5F, 566.0F - img.getHeight() * k * 0.5F);
         at.scale(k, k);
         g.drawImage(img, at, null);
      }

      this.hits.add(0.0F, 0.0F, this.w, PhoneOS.H, () -> this.over = Over.NONE);
      Ui.right(g, os.fonts.semibold(22.0F), Color.WHITE, "Done", this.w - Ui.MARGIN, 104.0F);
      Icons.MORE.draw(g, 40.0F, 96.0F, 28.0F, Color.WHITE);
      this.hits.add(0.0F, 66.0F, 90.0F, 58.0F, () -> os.show(this.pictureMenu(this.viewed), 40.0F, 112.0F));
   }

   public boolean dark() {
      return this.over == Over.PICTURE;
   }

   // ------------------------------------------------------------ recordings

   private static Tape tape() {
      return Comms.get().tape();
   }

   private static Takes.Take take(String id) {
      return Takes.get().list().stream().filter(t -> t.id.equals(id)).findFirst().orElse(null);
   }

   private void playOrPause(String id) {
      Takes.Take t = take(id);
      Tape tape = tape();
      if (t == null) {
         this.say("This recording is gone");
      } else if (tape.at(id) >= 0.0) {
         tape.still(tape.playing(id));
      } else {
         try {
            tape.play(id, Takes.get().sound(t), 0.0, 1.0);
            if (tape.problem() != null) {
               this.say(tape.problem());
            }
         } catch (IOException e) {
            this.say("This recording can't be read");
         }
      }
   }

   private static String time(double secs) {
      int s = (int)Math.round(Math.max(0.0, secs));
      return s / 60 + ":" + (s % 60 < 10 ? "0" : "") + s % 60;
   }

   private void recording(Graphics2D g, PhoneOS os, Mark m, float x, float y, float w, float h) {
      g.setColor(Ui.shade(0xFFF0F0F4, 0xFF2A2A2D));
      g.fill(Ui.round(x, y, w, h, 16.0F));
      Takes.Take t = take(m.value());
      Tape tape = tape();
      double at = t == null ? -1.0 : tape.at(t.id);
      float cy = y + h * 0.5F;
      g.setColor(t == null ? Ui.GRAY : this.accent);
      g.fill(new Ellipse2D.Float(x + 12.0F, cy - 20.0F, 40.0F, 40.0F));
      g.setColor(Color.WHITE);
      if (t != null && tape.playing(t.id)) {
         g.fill(new Rectangle2D.Float(x + 25.0F, cy - 8.0F, 4.5F, 16.0F));
         g.fill(new Rectangle2D.Float(x + 34.5F, cy - 8.0F, 4.5F, 16.0F));
      } else {
         Icons.PLAY.draw(g, x + 33.0F, cy, 20.0F, Color.WHITE);
      }

      Font f = os.fonts.thai(18.0F);
      Ui.text(g, f, Ui.LABEL, Ui.fit(g, f, t == null ? Lang.t("This recording is gone") : t.name, w - 150.0F), x + 64.0F, cy - 6.0F);
      if (t == null) {
         return;
      }

      Ui.right(g, os.fonts.regular(16.0F), Ui.SECONDARY, time(at >= 0.0 ? at : t.secs), x + w - 14.0F, cy - 6.0F);
      float room = w - 78.0F;
      int n = (int)(room / 5.0F);
      String levels = Takes.steps(t.levels, n);
      for (int i = 0; i < n; i++) {
         int loud = levels.isEmpty() ? 0 : Math.max(0, Character.digit(levels.charAt(i * levels.length() / n), 16));
         float bar = Math.max(2.0F, 20.0F * loud / 15.0F);
         g.setColor(at >= 0.0 && i < n * at / Math.max(0.1, t.secs) ? this.accent : Ui.GRAY);
         g.fill(new Rectangle2D.Float(x + 64.0F + i * 5.0F, cy + 14.0F - bar * 0.5F, 2.6F, bar));
      }
   }

   private void record() {
      this.over = Over.NONE;
      Tape tape = tape();
      if (tape.state() != Tape.State.OFF) {
         this.say("Something is being recorded already");
         return;
      }

      tape.record(null);
      if (tape.problem() != null) {
         this.say(tape.problem());
      } else {
         this.recordsSince = System.currentTimeMillis();
      }
   }

   /** A recording that was begun here is over: it goes into the note. */
   private void recorded() {
      if (this.recordsSince == 0L || tape().state() != Tape.State.OFF) {
         return;
      }

      long since = this.recordsSince;
      this.recordsSince = 0L;
      Takes.Take t = Takes.get().list().stream().filter(o -> o.made >= since).findFirst().orElse(null);
      if (t != null) {
         this.page.put(Page.RECORDING, t.id);
         this.changed(true);
      } else if (tape().problem() != null) {
         this.say(tape().problem());
      }
   }

   private void recordBar(Graphics2D g, PhoneOS os, float y) {
      g.setColor(Ui.SHEET);
      g.fill(new Rectangle2D.Float(0.0F, y, this.w, 64.0F));
      Tape tape = tape();
      boolean on = System.currentTimeMillis() / 600L % 2L == 0L;
      g.setColor(Ui.alpha(Ui.RED, on ? 255 : 120));
      g.fill(new Ellipse2D.Float(24.0F, y + 24.0F, 16.0F, 16.0F));
      Ui.text(g, os.fonts.semibold(20.0F), Ui.LABEL, time(tape.secs()), 52.0F, y + 39.0F);
      String levels = tape.levels();
      for (int i = 0; i < 48; i++) {
         int k = levels.length() - 48 + i;
         float h = k < 0 ? 2.0F : Math.max(2.0F, 32.0F * Character.digit(levels.charAt(k), 16) / 15.0F);
         g.setColor(Ui.GRAY);
         g.fill(new Rectangle2D.Float(116.0F + i * 5.4F, y + 32.0F - h * 0.5F, 3.0F, h));
      }

      this.hits.add(0.0F, y, this.w, 64.0F, () -> {
      });
      Font f = os.fonts.semibold(19.0F);
      g.setColor(Ui.RED);
      g.fill(Ui.round(392.0F, y + 12.0F, 104.0F, 40.0F, 20.0F));
      String s = Lang.t("Stop");
      Font fit = Ui.smaller(g, f, s, 90.0F);
      Ui.text(g, fit, Color.WHITE, s, 444.0F - Ui.width(g, fit, s) * 0.5F, y + 39.0F);
      this.hits.add(384.0F, y, 128.0F, 64.0F, () -> tape().finish());
   }

   private void recordingPage(Graphics2D g, PhoneOS os) {
      g.setColor(Ui.GROUPED_BG);
      g.fillRect(0, 0, this.w, PhoneOS.H);
      List<Takes.Take> all = Takes.get().list();
      float row = 68.0F;
      this.overY = Math.max(0.0F, Math.min(this.overY, (all.size() + 1) * row + 260.0F - PhoneOS.H));
      float y = 190.0F - this.overY;
      Ui.card(g, y, row * (all.size() + 1), Ui.CARD);
      g.setColor(Ui.RED);
      g.fill(new Ellipse2D.Float(Ui.INSET + 18.0F, y + 20.0F, 28.0F, 28.0F));
      Ui.text(g, os.fonts.semibold(21.0F), Ui.LABEL, "New Recording", Ui.INSET + 62.0F, y + 41.0F);
      this.hits.add(0.0F, y, this.w, row, this::record);
      for (int i = 0; i < all.size(); i++) {
         Takes.Take t = all.get(i);
         float ry = y + (i + 1) * row;
         if (ry > PhoneOS.H || ry + row < 150.0F) {
            continue;
         }

         g.setColor(Ui.SEPARATOR);
         g.fill(new Rectangle2D.Float(Ui.INSET + 62.0F, ry, this.w - Ui.INSET * 2.0F - 62.0F, 1.0F));
         Icons.MIC.draw(g, Ui.INSET + 32.0F, ry + row * 0.5F, 26.0F, this.accent);
         Font f = os.fonts.thai(21.0F);
         Ui.text(g, f, Ui.LABEL, Ui.fit(g, f, t.name, 290.0F), Ui.INSET + 62.0F, ry + 41.0F);
         Ui.right(g, os.fonts.regular(18.0F), Ui.SECONDARY, time(t.secs), this.w - Ui.INSET - 18.0F, ry + 40.0F);
         this.hits.add(0.0F, ry, this.w, row, () -> {
            this.over = Over.NONE;
            this.page.put(Page.RECORDING, t.id);
            this.changed(true);
         });
      }

      this.top(g, os, "Recordings", null, null);
   }

   // ------------------------------------------------------------ input

   private long savedAt;

   /** The text or how it looks changed. */
   private void changed(boolean follow) {
      // A locked note is sealed again only now and then.
      if (!this.note.locked() || System.currentTimeMillis() - this.savedAt > 4000L) {
         this.store();
      }

      this.note.edited = System.currentTimeMillis();
      this.dirty = true;
      this.follow |= follow;
      this.hits.bump();
   }

   private boolean dirty;
   private long keptAt = System.currentTimeMillis();

   private void store() {
      if (this.book.write(this.note, this.page)) {
         this.savedAt = System.currentTimeMillis();
      }
   }

   /** Saves it; the page may go on. */
   public void save() {
      if (this.dirty) {
         this.dirty = false;
         this.store();
         this.book.save();
      }
   }

   public void hidden() {
      if (this.recordsSince == 0L) {
         tape().stop();
      }

      this.save();
   }

   public Menu menu(float x, float y) {
      return this.over == Over.SKETCH ? null : this.hits.menu(x, y);
   }

   public boolean press(float x, float y) {
      this.pressX = x;
      this.selecting = false;
      if (this.over == Over.SKETCH) {
         boolean more = this.sketch[0].press(x - this.aside(), y);
         this.hits.bump();
         return more;
      }

      if (this.hits.press(x, y) || this.over != Over.NONE) {
         this.presses = 0;
         return false;
      }

      if (y > this.top() - 8.0F && y < this.bottom()) {
         int at = this.indexAt(x, y);
         long now = System.nanoTime();
         this.presses = now - this.pressedAt < 400_000_000L && Math.abs(at - this.pressedOn) <= 1 ? this.presses + 1 : 1;
         this.pressedAt = now;
         this.pressedOn = at;
         if (this.search != null) {
            this.search = null;
         }

         this.page.go(at, false);
         if (this.presses == 2) {
            this.word(at);
         } else if (this.presses == 3) {
            this.page.go(this.page.start(at), false);
            this.page.edit.go(this.page.end(at), true);
         } else {
            this.selecting = true;
         }

         this.hits.bump();
         return this.selecting;
      }

      return false;
   }

   private void word(int at) {
      String t = this.page.text();
      java.text.BreakIterator w = java.text.BreakIterator.getWordInstance(java.util.Locale.forLanguageTag("th"));
      int start = this.page.start(at);
      String line = this.page.line(at);
      w.setText(line);
      int in = Math.min(at - start, Math.max(0, line.length() - 1));
      int to = line.isEmpty() ? 0 : w.following(in);
      int from = line.isEmpty() ? 0 : w.previous();
      if (to > from && !t.substring(start + from, start + to).isBlank()) {
         this.page.edit.go(start + from, false);
         this.page.edit.go(start + to, true);
      }
   }

   public void drag(float x, float y) {
      if (this.over == Over.SKETCH) {
         this.sketch[0].drag(x - this.aside(), y);
      } else if (this.selecting) {
         this.page.edit.go(this.indexAt(x, y), true);
         // At the edge the page goes along.
         this.follow = y < this.top() + 20.0F || y > this.bottom() - 30.0F;
      }

      this.hits.bump();
   }

   public void release() {
      if (this.over == Over.SKETCH) {
         this.sketch[0].release();
         this.hits.bump();
      }
   }

   public void scroll(double amount) {
      if (this.over == Over.NONE) {
         this.textY -= (float)amount * 62.0F;
      } else {
         this.overY -= (float)amount * 90.0F;
      }

      this.hits.bump();
   }

   public boolean writes() {
      return this.over == Over.NONE || this.over == Over.SKETCH;
   }

   public void typed(String text) {
      if (this.over != Over.NONE) {
         return;
      }

      if (this.search != null) {
         this.search.insert(text.replaceAll("\\R", " "));
         this.hits.bump();
      } else {
         this.page.type(Page.clean(text));
         this.changed(true);
      }
   }

   public boolean key(int key) {
      if (this.over == Over.SKETCH) {
         boolean used = this.sketch[0].key(key);
         this.hits.bump();
         return used;
      } else if (this.over != Over.NONE) {
         return false;
      }

      if (this.search != null) {
         if (Keys.enter(key)) {
            this.next(1);
         } else if (!this.search.key(key)) {
            return false;
         }

         this.hits.bump();
         return true;
      }

      boolean keep = key > 0 && (key & Keys.SHIFTED) != 0;
      int k = keep ? key & ~Keys.SHIFTED : key;
      List<Lay.Line> lines = this.lay.lines();
      if ((k == Keys.UP || k == Keys.DOWN) && !lines.isEmpty()) {
         TextEdit e = this.page.edit;
         int i = this.lineOf(e.caret());
         float x = lines.get(i).place(e.caret());
         int to = i + (k == Keys.UP ? -1 : 1);
         this.page.go(to < 0 ? 0 : to >= lines.size() ? this.page.text().length() : this.on(to, lines.get(to).letter(x)), keep);
         this.follow = true;
         this.hits.bump();
         return true;
      }

      if (key == Keys.COPY) {
         if (this.page.edit.chosen()) {
            Device.get().copy(Page.plain(this.page.edit.selected()));
         }

         return true;
      }

      int was = this.page.revision();
      if (!this.page.key(key)) {
         return false;
      }

      if (this.page.revision() != was) {
         this.changed(true);
      }

      this.follow = true;
      this.hits.bump();
      return true;
   }

   /** False if the note itself is to be left. */
   public boolean back() {
      if (this.over != Over.NONE) {
         this.over = Over.NONE;
      } else if (this.search != null) {
         this.endSearch();
      } else if (this.panel != Panel.NONE) {
         this.panel = Panel.NONE;
      } else {
         return false;
      }

      this.hits.bump();
      return true;
   }

   public int stateHash() {
      int h = (this.hits.revision() * 31 + this.page.edit.hashCode()) * 31 + this.page.revision();
      h = (h * 31 + this.loaded) * 31 + this.soon.size() + this.book.revision();
      if (this.search != null) {
         h = h * 31 + this.search.hashCode();
      }

      if (this.over == Over.SKETCH) {
         return h * 31 + this.sketch[0].revision();
      }

      boolean busy = this.recordsSince != 0L || this.page.marks().stream().anyMatch(m -> m.kind().equals(Page.RECORDING) && tape().playing(m.value()));
      boolean said = this.says != null && System.nanoTime() - this.saysAt < 3_200_000_000L;
      return h * 31 + (int)(System.currentTimeMillis() / (busy ? 100L : 530L)) + (said ? 7 : 0);
   }
}
