package dev.ossphone.os.apps;

import dev.ossphone.note.Note;
import dev.ossphone.note.Notebook;
import dev.ossphone.note.Page;
import dev.ossphone.note.Papers;
import dev.ossphone.note.Peek;
import dev.ossphone.note.Writer;
import dev.ossphone.os.Device;
import dev.ossphone.os.Hits;
import dev.ossphone.os.Icons;
import dev.ossphone.os.Keys;
import dev.ossphone.os.Lang;
import dev.ossphone.os.Menu;
import dev.ossphone.os.PhoneApp;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.TextEdit;
import dev.ossphone.os.Ui;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Notes: the list with its folders, and the page a password is asked on. One note is written in the {@link Writer}. */
public final class NotesApp implements PhoneApp {
   private static final Color ACCENT = new Color(227, 168, 0);
   private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d/M/yy", Locale.ENGLISH);
   private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH);
   private static final Lang.Dates SOON = new Lang.Dates("d MMM 'at' HH:mm");
   private static final Pattern CLOCK = Pattern.compile("([01]?\\d|2[0-3])[:.]([0-5]\\d)");
   private static final float ROW = 84.0F;
   private static final float CARD_W = (PhoneOS.W - Ui.INSET * 2.0F - 12.0F) * 0.5F;
   private static final float CARD_H = 224.0F;
   private static final float BAR = 976.0F;
   private static final int SHORTEST = 4;

   private final Hits hits = new Hits();
   private Writer writer;
   private float scrollY;
   private final TextEdit search = new TextEdit("", 60);
   private boolean searching;
   private boolean choosing;
   /** The folder that is shown; null: all notes. */
   private String folder;
   private boolean bin;
   private String tag;
   /** Several notes are picked; null: no. */
   private Set<Note> picked;
   private Gate gate;
   private float pressX;
   private boolean onWriter;

   /** What waits behind the password. */
   private static final class Gate {
      /** The first password is thought up, twice. */
      final boolean first;
      final Runnable then;
      final TextEdit[] word = {new TextEdit("", 60), new TextEdit("", 60)};
      int at;
      String wrong;

      Gate(boolean first, Runnable then) {
         this.first = first;
         this.then = then;
      }
   }

   private static Notebook book() {
      return Notebook.get();
   }

   // ------------------------------------------------------------ for the rest of the phone

   /** Any thread: a note from somewhere else (Air). */
   public static void add(String text) {
      book().add(Note.of(text));
      book().save();
   }

   /** Every note with text in it that is not locked, newest first. */
   static List<String> texts() {
      List<Note> all = new ArrayList<>(book().all());
      all.removeIf(n -> n.gone != 0L || n.locked());
      all.sort((a, b) -> Long.compare(b.edited, a.edited));
      return all.stream().map(n -> Page.plain(n.text)).filter(t -> !t.isBlank()).toList();
   }

   private static volatile String newest;
   private static volatile long newestAt;

   /** For the home screen: the pinned note, or else the newest; empty if there is none. Looks again twice a second. */
   public static String newest() {
      String now = newest;
      if (now == null || System.nanoTime() - newestAt > 500_000_000L) {
         newestAt = System.nanoTime();
         Note best = book().newest();
         newest = now = best == null ? "" : Page.plain(best.text);
      }

      return now;
   }

   static void cross(Graphics2D g, float cx, float cy) {
      g.setColor(Ui.GRAY);
      g.fill(new Ellipse2D.Float(cx - 11.0F, cy - 11.0F, 22.0F, 22.0F));
      g.setColor(Ui.PAGE);
      g.setStroke(new BasicStroke(2.4F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.draw(new Line2D.Float(cx - 4.0F, cy - 4.0F, cx + 4.0F, cy + 4.0F));
      g.draw(new Line2D.Float(cx - 4.0F, cy + 4.0F, cx + 4.0F, cy - 4.0F));
   }

   // ------------------------------------------------------------ one note

   private static String name(Note n) {
      String t = Notebook.title(n);
      return t.isEmpty() ? Lang.t("New Note") : t.replace('\t', ' ');
   }

   private static String when(long millis) {
      var t = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault());
      return t.toLocalDate().equals(LocalDate.now()) ? t.format(TIME) : t.format(DAY);
   }

   private void open(Note n, PhoneOS os) {
      this.withPage(n, page -> {
         this.close();
         this.searching &= !this.wide;
         String from = this.folder == null ? Lang.t("Notes") : this.folder;
         this.writer = new Writer(book(), n, page, ACCENT, from, new Writer.Host() {
            @Override
            public void leave() {
               NotesApp.this.close();
            }

            @Override
            public void more(Menu m, Note note) {
               NotesApp.this.more(m, os, note);
            }
         });
      });
   }

   /** With what is written in the note now; a locked one asks for the password first. */
   private void withPage(Note n, java.util.function.Consumer<Page> then) {
      if (this.writer != null && this.writer.note() == n) {
         this.writer.save();
         then.accept(this.writer.page());
         return;
      }

      Page p = book().read(n);
      if (p != null) {
         then.accept(p);
      } else {
         this.gate(() -> {
            Page now = book().read(n);
            if (now != null) {
               then.accept(now);
            }
         });
      }
   }

   private void gate(Runnable then) {
      if (book().open()) {
         then.run();
      } else {
         this.leaveSearch();
         this.gate = new Gate(!book().hasPassword(), then);
      }
   }

   private void close() {
      if (this.writer != null) {
         Writer w = this.writer;
         this.writer = null;
         w.save();
         if (w.empty()) {
            book().drop(w.note());
            book().save();
         }
      }
   }

   private Menu noteMenu(PhoneOS os, Note n) {
      Menu m = new Menu();
      if (n.gone != 0L) {
         return m.add("Put Back", Icons.BACK, () -> {
            n.gone = 0L;
            book().save();
         }).red("Delete for Good", Icons.TRASH, () -> {
            book().drop(n);
            book().save();
         });
      }

      this.more(m, os, n);
      return m;
   }

   private void more(Menu m, PhoneOS os, Note n) {
      m.add(n.pinned ? "Unpin" : "Pin to Top", Icons.TACK, () -> {
         n.pinned = !n.pinned;
         book().save();
      });
      m.add("Move to Folder", Icons.FOLDER, () -> os.show(this.folderMenu(os, List.of(n), n.folder), 150.0F, 330.0F));
      m.add(n.remind == 0L ? "Remind Me" : "Reminder", Icons.ALARM, () -> os.show(this.remindMenu(os, n), 150.0F, 330.0F));
      m.add(n.locked() ? "Remove Lock" : "Lock Note", Icons.LOCK, () -> this.lock(os, n));
      m.add("Duplicate", Icons.LAYERS, () -> this.withPage(n, p -> book().duplicate(n, p)));
      m.add("Copy Text", Icons.COPY, () -> this.withPage(n, p -> Device.get().copy(Page.plain(p.text()))));
      m.add("Share", Icons.SHARE, () -> this.withPage(n, p -> os.show(Writer.shareMenu(book(), n, p, os, ACCENT, this::close, says -> os.undo(says, null)), 150.0F, 330.0F)));
      m.red("Delete", Icons.TRASH, () -> this.delete(os, List.of(n)));
   }

   private void lock(PhoneOS os, Note n) {
      boolean on = !n.locked();
      this.withPage(n, p -> this.gate(() -> {
         if (book().lock(n, on)) {
            os.undo(on ? "The note is locked" : "The lock is off", null);
         } else {
            os.undo("That did not work", null);
         }
      }));
   }

   private Menu folderMenu(PhoneOS os, List<Note> of, String now) {
      Menu to = new Menu();
      for (String f : book().folders()) {
         if (!f.equals(now)) {
            to.add(f, Icons.FOLDER, () -> this.move(of, f));
         }
      }

      to.add("New Folder", Icons.PLUS, () -> os.ask("New Folder", "Name", "", name -> {
         if (!name.isBlank()) {
            this.move(of, name.strip());
         }
      }));
      return to.add(now != null, Lang.f("Out of \u201c{}\u201d", now), Icons.BACK, () -> this.move(of, null));
   }

   private void move(List<Note> of, String folder) {
      of.forEach(n -> n.folder = folder);
      this.picked = null;
      book().save();
   }

   private void delete(PhoneOS os, List<Note> of) {
      String t = of.size() == 1 ? name(of.get(0)) : "";
      String says = of.size() == 1 ? Lang.f("{} deleted", "\u201c" + (t.length() > 22 ? t.substring(0, 21) + "\u2026" : t) + "\u201d") : Lang.f("{} notes deleted", of.size());
      this.close();
      this.picked = null;
      long now = System.currentTimeMillis();
      of.forEach(n -> n.gone = now);
      book().save();
      os.undo(says, () -> {
         of.forEach(n -> n.gone = 0L);
         book().save();
      });
   }

   // ------------------------------------------------------------ reminders

   private Menu remindMenu(PhoneOS os, Note n) {
      LocalDateTime now = LocalDateTime.now();
      LocalDateTime evening = now.toLocalDate().atTime(20, 0);
      LocalDateTime morning = now.toLocalDate().plusDays(1L).atTime(9, 0);
      Menu m = new Menu();
      m.add("In 10 Minutes", Icons.TIMER, () -> this.remind(os, n, now.plusMinutes(10L)));
      m.add("In 1 Hour", Icons.TIMER, () -> this.remind(os, n, now.plusHours(1L)));
      m.add(now.isBefore(evening), "This Evening", Icons.MOON, () -> this.remind(os, n, evening));
      m.add("Tomorrow Morning", Icons.SUN, () -> this.remind(os, n, morning));
      m.add("Next Week", Icons.CLOCK_SMALL, () -> this.remind(os, n, morning.plusDays(6L)));
      m.add("At a Time", Icons.ALARM, () -> os.ask("Remind Me", "Like 18:30", "", s -> {
         LocalDateTime at = at(s, LocalDateTime.now());
         if (at == null) {
            os.undo("Write a time like 18:30", null);
         } else {
            this.remind(os, n, at);
         }
      }));
      if (n.remind != 0L) {
         m.red("No Reminder", Icons.TRASH, () -> {
            n.remind = 0L;
            book().save();
         });
      }

      return m;
   }

   /** The next time it is that late; null if it is no time. */
   static LocalDateTime at(String s, LocalDateTime now) {
      Matcher c = CLOCK.matcher(s.strip());
      if (!c.matches()) {
         return null;
      }

      LocalDateTime at = now.toLocalDate().atTime(LocalTime.of(Integer.parseInt(c.group(1)), Integer.parseInt(c.group(2))));
      return at.isAfter(now) ? at : at.plusDays(1L);
   }

   private void remind(PhoneOS os, Note n, LocalDateTime at) {
      n.remind = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
      book().save();
      os.undo(Lang.f("Reminder: {}", SOON.format(at)), () -> {
         n.remind = 0L;
         book().save();
      });
   }

   // ------------------------------------------------------------ drawing

   @Override
   public void render(Graphics2D g, float mx, float my, PhoneOS os) {
      if (this.wide) {
         this.wide = false;
         this.searching &= this.writer == null;
      }

      Note asked = book().asked();
      if (asked != null) {
         this.choosing = false;
         this.picked = null;
         this.open(asked, os);
      }

      this.hits.clear();
      if (this.gate != null) {
         this.password(g, os);
      } else if (this.writer != null) {
         this.writer.wide(PhoneOS.W);
         this.writer.render(g, os);
      } else if (this.choosing) {
         this.folders(g, os);
      } else {
         this.list(g, os);
      }
   }

   /** In the whole window: the notes on the left, and the one that is open beside them. */
   private static final float SIDE = PhoneOS.W + 1.0F;
   private boolean wide;

   @Override
   public void renderFull(Graphics2D g, float w, float h, float mx, float my, PhoneOS os) {
      Note asked = book().asked();
      if (asked != null) {
         this.choosing = false;
         this.picked = null;
         this.open(asked, os);
      }

      this.wide = true;
      this.hits.clear();
      java.awt.geom.AffineTransform at = g.getTransform();
      java.awt.Shape clip = g.getClip();
      g.clip(new Rectangle2D.Float(0.0F, 0.0F, PhoneOS.W, h));
      if (this.gate != null) {
         this.password(g, os);
      } else if (this.choosing) {
         this.folders(g, os);
      } else {
         this.list(g, os);
      }

      g.setClip(clip);
      g.setColor(Ui.SEPARATOR);
      g.fill(new Rectangle2D.Float(PhoneOS.W, 0.0F, SIDE - PhoneOS.W, h));
      g.translate(SIDE, 0.0F);
      g.clip(new Rectangle2D.Float(0.0F, 0.0F, w - SIDE, h));
      if (this.writer != null) {
         this.writer.wide(w - SIDE);
         this.writer.render(g, os);
      } else {
         g.setColor(Ui.PAGE);
         g.fill(new Rectangle2D.Float(0.0F, 0.0F, w - SIDE, h));
         Icons.COMPOSE.draw(g, (w - SIDE) * 0.5F, h * 0.5F - 40.0F, 64.0F, Ui.TERTIARY);
         Ui.center(g, os.fonts.regular(22.0F), Ui.SECONDARY, "Choose a note, or click the pencil", (w - SIDE) * 0.5F, h * 0.5F + 30.0F);
      }

      g.setTransform(at);
      g.setClip(clip);
   }

   /** The place is in the note that is open beside the list. */
   private boolean beside(float x) {
      return this.wide && x >= SIDE;
   }

   @Override
   public boolean canFull() {
      return true;
   }

   /** As high as on the phone, so that everything is as small as on a desk. */
   @Override
   public float fullScale(int w, int h) {
      return h / (float)PhoneOS.H;
   }

   private void password(Graphics2D g, PhoneOS os) {
      Gate at = this.gate;
      g.setColor(Ui.GROUPED_BG);
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      Ui.text(g, os.fonts.regular(22.0F), ACCENT, "Cancel", Ui.MARGIN, 104.0F);
      this.hits.add(0.0F, 66.0F, 160.0F, 58.0F, () -> this.gate = null);
      g.setColor(Ui.alpha(ACCENT, 45));
      g.fill(new Ellipse2D.Float(PhoneOS.W * 0.5F - 48.0F, 200.0F, 96.0F, 96.0F));
      Icons.LOCK.draw(g, PhoneOS.W * 0.5F, 248.0F, 48.0F, ACCENT);
      Ui.center(g, os.fonts.bold(30.0F), Ui.LABEL, at.first ? "Set a Password" : "Locked Notes", PhoneOS.W * 0.5F, 346.0F);
      float y = 384.0F;
      Font small = os.fonts.regular(18.0F);
      for (String line : Ui.wrap(g, small, Lang.t(at.first ? "One password for all locked notes. Nobody can bring them back if you forget it." : "Enter your password to read them."), PhoneOS.W - Ui.MARGIN * 2.0F - 20.0F)) {
         Ui.center(g, small, Ui.SECONDARY, line, PhoneOS.W * 0.5F, y);
         y += 25.0F;
      }

      y = Math.max(y, 430.0F) + 10.0F;
      String[] hints = {"Password", "Once More"};
      for (int i = 0; i < (at.first ? 2 : 1); i++) {
         int k = i;
         float w = PhoneOS.W - Ui.MARGIN * 2.0F;
         g.setColor(Ui.CARD);
         g.fill(Ui.round(Ui.MARGIN, y, w, 58.0F, 14.0F));
         if (at.at == i) {
            g.setColor(ACCENT);
            g.setStroke(new BasicStroke(2.4F));
            g.draw(Ui.round(Ui.MARGIN, y, w, 58.0F, 14.0F));
         }

         int n = at.word[i].text().codePointCount(0, at.word[i].text().length());
         float x = Ui.MARGIN + 22.0F;
         if (n == 0) {
            Ui.text(g, os.fonts.regular(21.0F), Ui.TERTIARY, hints[i], x + 6.0F, y + 37.0F);
         }

         g.setColor(Ui.LABEL);
         // Only dots, and no more than fit.
         int shown = Math.min(n, 24);
         for (int d = 0; d < shown; d++) {
            g.fill(new Ellipse2D.Float(x + d * 17.0F, y + 23.5F, 11.0F, 11.0F));
         }

         if (at.at == i && System.currentTimeMillis() / 530L % 2L == 0L) {
            g.setColor(ACCENT);
            g.fill(new Rectangle2D.Float(x + shown * 17.0F, y + 16.0F, 3.0F, 27.0F));
         }

         this.hits.add(Ui.MARGIN, y - 4.0F, w, 66.0F, () -> at.at = k);
         y += 72.0F;
      }

      if (at.wrong != null) {
         Font f = os.fonts.semibold(18.0F);
         Ui.center(g, Ui.smaller(g, f, Lang.t(at.wrong), PhoneOS.W - 40.0F), Ui.RED, at.wrong, PhoneOS.W * 0.5F, y + 16.0F);
      }

      y += 36.0F;
      g.setColor(ACCENT);
      g.fill(Ui.round(Ui.MARGIN, y, PhoneOS.W - Ui.MARGIN * 2.0F, 58.0F, 16.0F));
      Ui.center(g, os.fonts.semibold(22.0F), Color.WHITE, at.first ? "Set Password" : "Open", PhoneOS.W * 0.5F, y + 37.0F);
      this.hits.add(Ui.MARGIN, y, PhoneOS.W - Ui.MARGIN * 2.0F, 58.0F, this::enter);
   }

   private void enter() {
      Gate at = this.gate;
      String word = at.word[0].text();
      if (at.first && at.at == 0 && at.word[1].text().isEmpty()) {
         at.wrong = word.length() < SHORTEST ? "At least 4 letters" : null;
         at.at = at.wrong == null ? 1 : 0;
      } else if (at.first && word.length() < SHORTEST) {
         at.wrong = "At least 4 letters";
         at.at = 0;
      } else if (at.first && !word.equals(at.word[1].text())) {
         at.wrong = "The two are not the same";
         at.word[1].set("");
         at.at = 1;
      } else if (!book().unlock(word)) {
         at.wrong = "Wrong password";
         at.word[0].set("");
      } else {
         this.gate = null;
         at.then.run();
      }
   }

   private void show(String folder, boolean bin) {
      this.folder = folder;
      this.bin = bin;
      this.tag = null;
      this.picked = null;
      this.choosing = false;
      this.scrollY = 0.0F;
   }

   private static List<Note> in(String folder, boolean bin) {
      return book().in(folder, bin, "", null);
   }

   private void folders(Graphics2D g, PhoneOS os) {
      g.setColor(Ui.GROUPED_BG);
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      List<String> names = book().folders();
      int away = in(null, true).size();
      float y = 190.0F - this.scrollY;
      int rows = 1 + names.size() + (away > 0 ? 1 : 0);
      Ui.card(g, y, Ui.ROW * rows, Ui.CARD);
      Ui.row(g, os, y, ACCENT, Icons.LIST, "All Notes", String.valueOf(in(null, false).size()), true, rows > 1, false);
      this.hits.add(0.0F, y, PhoneOS.W, Ui.ROW, () -> this.show(null, false));
      for (int i = 0; i < names.size(); i++) {
         String f = names.get(i);
         float ry = y + Ui.ROW * (i + 1);
         Ui.row(g, os, ry, ACCENT, Icons.FOLDER, Ui.fit(g, os.fonts.thai(22.0F), f, 260.0F), String.valueOf(in(f, false).size()), true, i + 2 < rows, false);
         this.hits.add(0.0F, ry, PhoneOS.W, Ui.ROW, () -> this.show(f, false));
         this.hits.hold(0.0F, ry, PhoneOS.W, Ui.ROW, () -> new Menu().add("Rename", Icons.LETTERS, () -> os.ask("Rename Folder", "Name", f, name -> {
            if (!name.isBlank()) {
               this.move(in(f, false), name.strip());
            }
         })).add("Remove Folder, Keep Notes", Icons.BACK, () -> {
            List<Note> was = in(f, false);
            this.move(was, null);
            os.undo("Folder removed", () -> this.move(was, f));
         }));
      }

      if (away > 0) {
         float ry = y + Ui.ROW * (rows - 1);
         Ui.row(g, os, ry, Ui.GRAY, Icons.TRASH, "Recently Deleted", String.valueOf(away), true, false, false);
         this.hits.add(0.0F, ry, PhoneOS.W, Ui.ROW, () -> this.show(null, true));
      }

      Ui.center(g, os.fonts.regular(16.0F), Ui.SECONDARY, "Hold a note to put it in a folder.", PhoneOS.W * 0.5F, y + Ui.ROW * rows + 36.0F);
      g.setColor(Ui.GROUPED_BG);
      g.fillRect(0, 0, PhoneOS.W, 176);
      this.hits.add(0.0F, 0.0F, PhoneOS.W, 176.0F, () -> {
      });
      Ui.largeTitle(g, os, "Folders", 162.0F, Ui.LABEL);
   }

   private void tap(Note n, PhoneOS os, float y) {
      if (this.picked != null) {
         if (!this.picked.remove(n)) {
            this.picked.add(n);
         }
      } else if (this.bin) {
         os.show(this.noteMenu(os, n), 160.0F, y + 20.0F);
      } else {
         this.open(n, os);
      }
   }

   private static void tick(Graphics2D g, float cx, float cy, boolean on) {
      if (on) {
         g.setColor(ACCENT);
         g.fill(new Ellipse2D.Float(cx - 13.0F, cy - 13.0F, 26.0F, 26.0F));
         Icons.CHECK.draw(g, cx, cy, 18.0F, Color.WHITE);
      } else {
         g.setColor(Ui.CARD);
         g.fill(new Ellipse2D.Float(cx - 13.0F, cy - 13.0F, 26.0F, 26.0F));
         g.setColor(Ui.GRAY);
         g.setStroke(new BasicStroke(1.8F));
         g.draw(new Ellipse2D.Float(cx - 12.0F, cy - 12.0F, 24.0F, 24.0F));
      }
   }

   private void rows(Graphics2D g, PhoneOS os, List<Note> all, float top, float y) {
      if (!all.isEmpty()) {
         Ui.card(g, y, ROW * all.size(), Ui.CARD);
      }

      for (int i = 0; i < all.size(); i++) {
         Note n = all.get(i);
         float ry = y + i * ROW;
         if (ry > BAR || ry + ROW < top - 20.0F) {
            continue;
         }

         Font tf = os.fonts.thaiBold(21.0F);
         Font pf = os.fonts.thai(18.0F);
         float left = Ui.INSET + 18.0F;
         if (this.picked != null) {
            tick(g, Ui.INSET + 28.0F, ry + ROW * 0.5F, this.picked.contains(n));
            left += 38.0F;
         }

         float end = PhoneOS.W - Ui.INSET - 18.0F;
         BufferedImage p = Peek.picture(book(), n, 58, 58);
         if (p != null) {
            Peek.picture(g, p, end - 50.0F, ry + 13.0F, 58.0F, 58.0F, 10.0F);
            end -= 62.0F;
         }

         float tx = left;
         if (n.pinned && !this.bin) {
            Icons.TACK.draw(g, tx + 6.0F, ry + 29.0F, 18.0F, ACCENT);
            tx += 22.0F;
         }

         if (Papers.dot(n.paper) != null) {
            g.setColor(Papers.dot(n.paper));
            g.fill(new Ellipse2D.Float(tx, ry + 23.0F, 12.0F, 12.0F));
            tx += 20.0F;
         }

         float signs = Peek.signs(g, os.fonts, n, end, ry + 29.0F, ACCENT);
         String t = Ui.fit(g, tf, name(n), signs - 8.0F - tx);
         float fx = tx;
         Lang.names(() -> Ui.text(g, tf, Ui.LABEL, t, fx, ry + 36.0F));
         String stamp = this.bin ? Lang.f("{} days left", Math.max(1L, (Notebook.KEPT - System.currentTimeMillis() + n.gone) / 86_400_000L)) : when(this.sortedBy(n));
         Ui.text(g, pf, Ui.LABEL, stamp, left, ry + 66.0F);
         float px = left + 12.0F + Ui.width(g, pf, stamp);
         String more = n.locked() ? "" : Notebook.preview(n);
         String says = n.locked() ? Lang.t("Locked") : more.isEmpty() ? Lang.t("No additional text") : more;
         String fit = Ui.fit(g, pf, says, end - px);
         Lang.names(() -> Ui.text(g, pf, Ui.SECONDARY, fit, px, ry + 66.0F));
         if (i < all.size() - 1) {
            g.setColor(Ui.SEPARATOR);
            g.fill(new Rectangle2D.Float(left, ry + ROW - 1.0F, PhoneOS.W - Ui.INSET - left, 1.0F));
         }

         this.target(os, n, Ui.INSET, ry, PhoneOS.W - Ui.INSET * 2.0F, ROW, top);
      }
   }

   private long sortedBy(Note n) {
      return book().sort() == Notebook.Sort.MADE ? n.made : n.edited;
   }

   private void target(PhoneOS os, Note n, float x, float y, float w, float h, float top) {
      float from = Math.max(y, top);
      float tall = Math.min(y + h, BAR) - from;
      if (tall > 0.0F) {
         this.hits.add(x, from, w, tall, () -> this.tap(n, os, from));
         if (this.picked == null) {
            this.hits.hold(x, from, w, tall, () -> this.noteMenu(os, n).add(!this.bin, "Select Notes", Icons.CHECK, () -> this.pick(n)));
         }
      }
   }

   private void pick(Note n) {
      this.picked = new LinkedHashSet<>();
      if (n != null) {
         this.picked.add(n);
      }
   }

   private void cards(Graphics2D g, PhoneOS os, List<Note> all, float top, float y) {
      for (int i = 0; i < all.size(); i++) {
         Note n = all.get(i);
         float x = Ui.INSET + i % 2 * (PhoneOS.W - Ui.INSET * 2.0F - CARD_W);
         float cy = y + i / 2 * (CARD_H + 12.0F);
         if (cy > BAR || cy + CARD_H < top - 20.0F) {
            continue;
         }

         g.setColor(n.paper == 0 ? Ui.CARD : Papers.paper(n.paper));
         g.fill(Ui.round(x, cy, CARD_W, CARD_H, 18.0F));
         float in = x + 16.0F;
         float w = CARD_W - 32.0F;
         float ty = cy + 32.0F;
         Font tf = os.fonts.thaiBold(20.0F);
         float tx = in;
         if (n.pinned && !this.bin) {
            Icons.TACK.draw(g, tx + 6.0F, ty - 7.0F, 17.0F, ACCENT);
            tx += 20.0F;
         }

         String t = Ui.fit(g, tf, name(n), in + w - tx);
         float fx = tx;
         Lang.names(() -> Ui.text(g, tf, Ui.LABEL, t, fx, ty));
         float ly = ty + 26.0F;
         BufferedImage p = Peek.picture(book(), n, 202, 96);
         Font f = os.fonts.thai(16.0F);
         if (n.locked()) {
            Icons.LOCK.draw(g, x + CARD_W * 0.5F, cy + CARD_H * 0.5F + 4.0F, 42.0F, Ui.TERTIARY);
         } else {
            for (String line : Peek.lines(n, p == null ? 5 : 1)) {
               float at = ly;
               Lang.names(() -> Peek.line(g, os.fonts, f, Ui.SECONDARY, ACCENT, line, in, at, w));
               ly += 25.0F;
            }
         }

         if (p != null) {
            Peek.picture(g, p, in, cy + CARD_H - 136.0F, w, 96.0F, 10.0F);
         }

         Ui.text(g, os.fonts.regular(14.0F), Ui.SECONDARY, this.bin ? Lang.f("{} days left", Math.max(1L, (Notebook.KEPT - System.currentTimeMillis() + n.gone) / 86_400_000L)) : when(this.sortedBy(n)), in, cy + CARD_H - 15.0F);
         Peek.signs(g, os.fonts, n, in + w, cy + CARD_H - 20.0F, ACCENT);
         if (this.picked != null) {
            tick(g, x + CARD_W - 22.0F, cy + 22.0F, this.picked.contains(n));
         }

         this.target(os, n, x, cy, CARD_W, CARD_H, top);
      }
   }

   private Menu listMenu(PhoneOS os, List<Note> all) {
      Notebook.Sort by = book().sort();
      if (this.bin) {
         return new Menu().add(!all.isEmpty(), "Put All Back", Icons.BACK, () -> {
            all.forEach(n -> n.gone = 0L);
            book().save();
            this.show(null, false);
         }).red("Delete All for Good", Icons.TRASH, () -> os.show(new Menu().red(Lang.f("Delete {} for good", all.size()), Icons.TRASH, () -> {
            all.forEach(book()::drop);
            book().save();
            this.show(null, false);
         }).add("Cancel", Icons.BACK, () -> {
         }), 430.0F, 112.0F));
      }

      return new Menu().add(!all.isEmpty(), "Select Notes", Icons.CHECK, () -> this.pick(null))
         .add(book().cards() ? "Show as List" : "Show as Cards", book().cards() ? Icons.LIST : Icons.GRID, () -> {
            book().cards(!book().cards());
            this.scrollY = 0.0F;
         })
         .add(by != Notebook.Sort.EDITED, "Sort by Last Change", Icons.COMPOSE, () -> book().sort(Notebook.Sort.EDITED))
         .add(by != Notebook.Sort.MADE, "Sort by Creation", Icons.CLOCK_SMALL, () -> book().sort(Notebook.Sort.MADE))
         .add(by != Notebook.Sort.TITLE, "Sort by Title", Icons.LETTERS, () -> book().sort(Notebook.Sort.TITLE))
         .add(book().hasPassword() && book().open(), "Lock Again", Icons.LOCK, book()::shut);
   }

   private Menu shapeMenu(PhoneOS os) {
      Menu m = new Menu();
      Icons.Glyph[] signs = {Icons.CHECK, Icons.LAYERS, Icons.GRID, Icons.LOCATION, Icons.COMPOSE};
      for (int i = 0; i < Notebook.SHAPES.length; i++) {
         int k = i;
         m.add(Notebook.SHAPES[i], signs[i], () -> this.begin(Notebook.shape(k, this.folder), os));
      }

      return m;
   }

   private void begin(Note n, PhoneOS os) {
      this.leaveSearch();
      this.tag = null;
      n.folder = this.folder;
      book().add(n);
      this.open(n, os);
   }

   private void list(Graphics2D g, PhoneOS os) {
      g.setColor(Ui.GROUPED_BG);
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      List<Note> here = in(this.folder, this.bin);
      List<String> tags = this.bin ? List.of() : Notebook.tags(here);
      if (!tags.contains(this.tag)) {
         this.tag = null;
      }

      List<Note> all = book().in(this.folder, this.bin, this.search.text(), this.tag);
      float top = tags.isEmpty() ? 236.0F : 288.0F;
      boolean cards = book().cards();
      float tall = cards ? (all.size() + 1) / 2 * (CARD_H + 12.0F) : all.size() * ROW;
      this.scrollY = Math.max(0.0F, Math.min(this.scrollY, top + 14.0F + tall - 940.0F));
      float y = top + 14.0F - this.scrollY;
      if (cards) {
         this.cards(g, os, all, top, y);
      } else {
         this.rows(g, os, all, top, y);
      }

      g.setColor(Ui.GROUPED_BG);
      g.fill(new Rectangle2D.Float(0.0F, 0.0F, PhoneOS.W, top));
      if (this.picked != null) {
         this.picked.retainAll(all);
         boolean every = this.picked.size() == all.size();
         Ui.text(g, os.fonts.regular(22.0F), ACCENT, every ? "Select None" : "Select All", Ui.MARGIN, 104.0F);
         this.hits.add(0.0F, 66.0F, 250.0F, 58.0F, () -> {
            if (every) {
               this.picked.clear();
            } else {
               this.picked.addAll(all);
            }
         });
         Ui.right(g, os.fonts.semibold(22.0F), ACCENT, "Done", PhoneOS.W - Ui.MARGIN, 104.0F);
         this.hits.add(PhoneOS.W - 160.0F, 66.0F, 160.0F, 58.0F, () -> this.picked = null);
      } else {
         Icons.CHEVRON_LEFT.draw(g, 26.0F, 96.0F, 26.0F, ACCENT);
         Ui.text(g, os.fonts.regular(22.0F), ACCENT, "Folders", 42.0F, 104.0F);
         this.hits.add(0.0F, 66.0F, 200.0F, 58.0F, () -> {
            this.leaveSearch();
            this.choosing = true;
         });
         Icons.MORE.draw(g, PhoneOS.W - 36.0F, 96.0F, 28.0F, ACCENT);
         this.hits.add(PhoneOS.W - 80.0F, 66.0F, 80.0F, 58.0F, () -> os.show(this.listMenu(os, all), PhoneOS.W - 30.0F, 112.0F));
         os.corners(g, this.hits, PhoneOS.W - 92.0F, 96.0F, ACCENT);
      }

      Font big = os.fonts.thaiBold(44.0F);
      if (this.folder == null) {
         Ui.largeTitle(g, os, this.bin ? "Recently Deleted" : "Notes", 162.0F, Ui.LABEL);
      } else {
         Lang.names(() -> Ui.text(g, big, Ui.LABEL, Ui.fit(g, big, this.folder, 460.0F), Ui.MARGIN, 162.0F));
      }

      this.searchField(g, os);
      if (!tags.isEmpty()) {
         this.tags(g, os, tags);
      }

      if (all.isEmpty()) {
         boolean looked = !this.search.text().isBlank();
         Ui.center(g, os.fonts.semibold(24.0F), Ui.LABEL, looked ? "Nothing Found" : this.bin ? "Nothing Here" : "No Notes", PhoneOS.W * 0.5F, 470.0F);
         if (!looked && !this.bin) {
            Ui.center(g, os.fonts.regular(18.0F), Ui.SECONDARY, "Click the pencil to write one.", PhoneOS.W * 0.5F, 502.0F);
         }
      }

      this.bar(g, os, all);
   }

   private void searchField(Graphics2D g, PhoneOS os) {
      float w = PhoneOS.W - Ui.INSET * 2.0F;
      boolean on = this.searching || !this.search.text().isEmpty();
      if (on) {
         g.setColor(Ui.FILL);
         g.fill(Ui.round(Ui.INSET, 182.0F, w, 46.0F, 12.0F));
         Icons.MAGNIFIER.draw(g, Ui.INSET + 24.0F, 205.0F, 20.0F, Ui.SECONDARY);
         this.search.line(g, os.fonts.thai(21.0F), Ui.LABEL, ACCENT, "Search", Ui.INSET + 44.0F, 213.0F, w - 96.0F, this.searching);
         cross(g, Ui.INSET + w - 26.0F, 205.0F);
      } else {
         Ui.search(g, os, Ui.INSET, 182.0F, w, "Search", false, false);
      }

      this.hits.add(Ui.INSET, 178.0F, w, 54.0F, () -> {
         this.searching = true;
         this.search.pressLine(this.pressX);
      });
      if (on) {
         this.hits.add(Ui.INSET + w - 56.0F, 178.0F, 56.0F, 54.0F, this::leaveSearch);
      }
   }

   /** The words with a # in the notes that are shown; the one that was chosen comes first. */
   private void tags(Graphics2D g, PhoneOS os, List<String> all) {
      List<String> order = new ArrayList<>(all);
      if (this.tag != null) {
         order.remove(this.tag);
         order.add(0, this.tag);
      }

      Font f = os.fonts.thai(17.0F);
      float x = Ui.INSET;
      for (String t : order) {
         String s = "#" + t;
         float w = Ui.width(g, f, s) + 26.0F;
         if (x + w > PhoneOS.W - Ui.INSET) {
            break;
         }

         boolean on = t.equals(this.tag);
         g.setColor(on ? ACCENT : Ui.FILL);
         g.fill(Ui.round(x, 242.0F, w, 36.0F, 18.0F));
         float tx = x + 13.0F;
         Lang.names(() -> Ui.text(g, f, on ? Color.WHITE : Ui.LABEL, s, tx, 266.0F));
         this.hits.add(x - 3.0F, 236.0F, w + 6.0F, 48.0F, () -> {
            this.tag = on ? null : t;
            this.scrollY = 0.0F;
         });
         x += w + 8.0F;
      }
   }

   private void bar(Graphics2D g, PhoneOS os, List<Note> all) {
      g.setColor(Ui.BAR);
      g.fill(new Rectangle2D.Float(0.0F, BAR, PhoneOS.W, PhoneOS.H - BAR));
      g.setColor(Ui.SEPARATOR);
      g.fill(new Rectangle2D.Float(0.0F, BAR, PhoneOS.W, 1.0F));
      if (this.picked != null) {
         List<Note> some = List.copyOf(this.picked);
         boolean any = !some.isEmpty();
         Color c = any ? ACCENT : Ui.TERTIARY;
         Icons.FOLDER.draw(g, 56.0F, 1010.0F, 30.0F, c);
         Icons.TACK.draw(g, 136.0F, 1010.0F, 30.0F, c);
         Icons.TRASH.draw(g, PhoneOS.W - 56.0F, 1010.0F, 30.0F, any ? Ui.RED : Ui.TERTIARY);
         Ui.center(g, os.fonts.regular(17.0F), Ui.LABEL, Lang.f("{} selected", some.size()), PhoneOS.W * 0.5F + 20.0F, 1016.0F);
         if (any) {
            this.hits.add(10.0F, BAR, 86.0F, 64.0F, () -> os.show(this.folderMenu(os, some, some.stream().map(n -> n.folder).filter(java.util.Objects::nonNull).findFirst().orElse(null)), 56.0F, 700.0F));
            this.hits.add(96.0F, BAR, 80.0F, 64.0F, () -> {
               boolean on = some.stream().anyMatch(n -> !n.pinned);
               some.forEach(n -> n.pinned = on);
               this.picked = null;
               book().save();
            });
            this.hits.add(PhoneOS.W - 100.0F, BAR, 100.0F, 64.0F, () -> this.delete(os, some));
         }

         return;
      }

      Ui.center(g, os.fonts.regular(15.0F), Ui.LABEL, Lang.f(all.size() == 1 ? "{} Note" : "{} Notes", all.size()), PhoneOS.W * 0.5F, 1016.0F);
      if (!this.bin) {
         Icons.LAYERS.draw(g, 44.0F, 1010.0F, 30.0F, ACCENT);
         this.hits.add(0.0F, BAR, 90.0F, 64.0F, () -> os.show(this.shapeMenu(os), 44.0F, 690.0F));
         Icons.COMPOSE.draw(g, PhoneOS.W - 44.0F, 1010.0F, 30.0F, ACCENT);
         this.hits.add(PhoneOS.W - 90.0F, BAR, 90.0F, 64.0F, () -> this.begin(Note.of(""), os));
      }
   }

   private void leaveSearch() {
      this.searching = false;
      this.search.set("");
      this.scrollY = 0.0F;
   }

   // ------------------------------------------------------------ input

   /** What is typed is for the list although a note is open beside it. */
   private boolean searches() {
      return this.wide && this.searching;
   }

   private boolean writes() {
      return this.gate == null && this.writer != null;
   }

   @Override
   public Menu menu(float x, float y, PhoneOS os) {
      if (this.wide) {
         return !this.beside(x) ? this.hits.menu(x, y) : this.writes() ? this.writer.menu(x - SIDE, y) : null;
      }

      return this.writes() ? this.writer.menu(x, y) : this.hits.menu(x, y);
   }

   @Override
   public boolean press(float x, float y, PhoneOS os) {
      this.pressX = x;
      this.hits.bump();
      if (this.beside(x)) {
         this.searching = false;
         if (!this.writes()) {
            return false;
         }

         os.shift(SIDE);
         try {
            return this.onWriter = this.writer.press(x - SIDE, y);
         } finally {
            os.shift(0.0F);
         }
      }

      this.onWriter = false;
      if (this.writes() && !this.wide) {
         return this.writer.press(x, y);
      }

      if (!this.hits.press(x, y)) {
         this.searching = false;
      }

      return false;
   }

   @Override
   public void drag(float x, float y, PhoneOS os) {
      if (this.wide) {
         if (this.onWriter && this.writes()) {
            this.writer.drag(x - SIDE, y);
         }
      } else if (this.writes()) {
         this.writer.drag(x, y);
      }
   }

   @Override
   public void release(float x, float y, PhoneOS os) {
      if (this.writes()) {
         this.writer.release();
      }
   }

   @Override
   public void scroll(float x, float y, double amount, PhoneOS os) {
      if (this.writes() && (!this.wide || this.beside(x))) {
         this.writer.scroll(amount);
      } else if (this.gate == null) {
         // How far it can go is seen to while drawing.
         this.scrollY = Math.max(0.0F, this.scrollY - (float)amount * ROW);
         if (this.choosing) {
            this.scrollY = Math.min(this.scrollY, Math.max(0.0F, 190.0F + (book().folders().size() + 2) * Ui.ROW - 940.0F));
         }
      }

      this.hits.bump();
   }

   @Override
   public boolean typed(String text, PhoneOS os) {
      return this.pasted(text, os);
   }

   @Override
   public boolean pasted(String text, PhoneOS os) {
      if (this.gate != null) {
         this.gate.wrong = null;
         this.gate.word[this.gate.at].insert(text.replaceAll("\\R", ""));
      } else if (this.writer != null && !this.searches()) {
         this.writer.typed(text);
      } else if (this.searching) {
         this.search.insert(text.replaceAll("\\R", " "));
         this.scrollY = 0.0F;
      } else {
         return false;
      }

      this.hits.bump();
      return true;
   }

   @Override
   public boolean key(int key, PhoneOS os) {
      if (this.gate != null) {
         if (Keys.enter(key)) {
            this.enter();
         } else if (this.gate.first && (key == Keys.UP || key == Keys.DOWN)) {
            this.gate.at = key == Keys.UP ? 0 : 1;
         } else if (key == Keys.COPY || key == Keys.CUT) {
            // A password does not go to the clipboard.
            return true;
         } else if (!this.gate.word[this.gate.at].key(key)) {
            return false;
         }
      } else if (this.writer != null && !this.searches()) {
         return this.writer.key(key);
      } else if (!this.searching) {
         return false;
      } else if (Keys.enter(key)) {
         this.searching = false;
      } else if (!this.search.key(key)) {
         return false;
      }

      this.hits.bump();
      return true;
   }

   @Override
   public boolean back(PhoneOS os) {
      if (this.gate != null) {
         this.gate = null;
      } else if (this.writer != null && !this.searches()) {
         if (!this.writer.back()) {
            if (this.wide) {
               // The note stays open when the window is left.
               return false;
            }

            this.close();
         }
      } else if (this.picked != null) {
         this.picked = null;
      } else if (this.searching || !this.search.text().isEmpty()) {
         this.leaveSearch();
      } else if (this.tag != null) {
         this.tag = null;
      } else if (this.choosing || this.folder != null || this.bin) {
         this.show(null, false);
      } else {
         return false;
      }

      this.hits.bump();
      return true;
   }

   @Override
   public void hidden() {
      if (this.writer != null) {
         this.writer.hidden();
      }
   }

   @Override
   public void closed() {
      this.close();
      this.gate = null;
      this.picked = null;
      this.searching = false;
      book().shut();
   }

   @Override
   public boolean quit(PhoneOS os) {
      this.closed();
      return true;
   }

   @Override
   public boolean darkStatusBar() {
      return this.writes() && this.writer.dark();
   }

   @Override
   public int stateHash() {
      if (this.writes() && !this.wide) {
         return this.hits.revision() * 31 + this.writer.stateHash();
      }

      int h = (this.writes() ? this.writer.stateHash() * 127 : 0) + ((this.hits.revision() * 31 + this.search.hashCode()) * 31 + book().revision()) * 31 + Peek.loaded();
      return this.wantsText() ? h * 31 + (int)(System.currentTimeMillis() / 530L) : h;
   }

   @Override
   public boolean wantsText() {
      return this.gate != null || (this.writer != null && !this.searches() ? this.writer.writes() : this.searching);
   }
}
