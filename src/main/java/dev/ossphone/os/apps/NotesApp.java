package dev.ossphone.os.apps;

import dev.ossphone.os.Keys;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import dev.ossphone.air.AirItem;
import dev.ossphone.os.Device;
import dev.ossphone.os.Hits;
import dev.ossphone.os.Emoji;
import dev.ossphone.os.Icons;
import dev.ossphone.os.Menu;
import dev.ossphone.os.PhoneApp;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.TextEdit;
import dev.ossphone.os.Ui;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Notes you type with the keyboard; saved in ossphone/notes.json. */
public final class NotesApp implements PhoneApp {
   private static final Color ACCENT = new Color(227, 168, 0);
   private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d/M/yy", Locale.ENGLISH);
   private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH);
   private static final Gson GSON = new Gson();
   private final Hits hits = new Hits();
   /** Shared with {@link #add}: a changed copy replaces the list, so it can be drawn meanwhile. */
   private static volatile List<Note> notes;
   private static final long KEPT = 30L * 24 * 3600 * 1000;
   private static final float LIST_TOP = 250.0F;
   private static final float ROW = 84.0F;
   private Note editing;
   private TextEdit edit;
   private float scrollY;
   private float textY;
   /** The caret moved: the text is scrolled to where it can be seen. */
   private boolean follow;
   private final TextEdit search = new TextEdit("", 60);
   private boolean searching;
   private boolean choosing;
   /** The folder that is shown; null: all notes. */
   private String folder;
   private boolean bin;
   private boolean selecting;

   static final class Note {
      String text = "";
      long edited = System.currentTimeMillis();
      boolean pinned;
      String folder;
      /** When it was deleted, or 0. */
      long gone;
   }

   /** Any thread: a note from somewhere else (Air). */
   public static synchronized void add(String text) {
      Note n = new Note();
      n.text = text;
      put(n);
      save();
   }

   private static synchronized void put(Note n) {
      List<Note> next = new ArrayList<>(notes());
      next.add(n);
      notes = next;
   }

   private static Path file() {
      return Device.get().dataDir().resolve("notes.json");
   }

   private static synchronized List<Note> notes() {
      if (notes == null) {
         List<Note> found = new ArrayList<>();

         try {
            Path f = file();
            if (Files.exists(f)) {
               List<Note> read = GSON.fromJson(Files.readString(f), new TypeToken<List<Note>>() {}.getType());
               if (read != null) {
                  found.addAll(read);
                  found.removeIf(n -> n.gone != 0L && System.currentTimeMillis() - n.gone > KEPT);
               }
            }
         } catch (IOException | RuntimeException var3) {
         }

         notes = found;
      }

      return notes;
   }

   /** Every note with text in it, newest first. */
   static List<String> texts() {
      List<Note> all = new ArrayList<>(notes());
      all.removeIf(n -> n.gone != 0L);
      all.sort((a, b) -> Long.compare(b.edited, a.edited));
      return all.stream().map(n -> n.text).filter(t -> !t.isBlank()).toList();
   }

   private static volatile String newest;
   private static volatile long newestAt;

   /** For the home screen: the pinned note, or else the newest; empty if there is none. Looks again twice a second. */
   public static String newest() {
      String now = newest;
      if (now == null || System.nanoTime() - newestAt > 500_000_000L) {
         newestAt = System.nanoTime();
         Note best = null;
         for (Note n : notes()) {
            if (n.gone == 0L && !n.text.isBlank() && (best == null || n.pinned && !best.pinned || n.pinned == best.pinned && n.edited > best.edited)) {
               best = n;
            }
         }

         newest = now = best == null ? "" : best.text;
      }

      return now;
   }

   private static synchronized void save() {
      try {
         Path f = file();
         Files.createDirectories(f.getParent());
         Files.writeString(f, GSON.toJson(notes()));
      } catch (IOException | RuntimeException var2) {
      }
   }

   @Override
   public void render(Graphics2D g, float mx, float my, PhoneOS os) {
      this.hits.clear();
      if (this.editing != null) {
         this.editor(g, os);
      } else if (this.choosing) {
         this.folders(g, os);
      } else {
         this.list(g, os);
      }
   }

   private static String title(Note n) {
      String t = n.text.strip();
      int nl = t.indexOf('\n');
      t = nl >= 0 ? t.substring(0, nl) : t;
      return t.isEmpty() ? "New Note" : t.replace('\t', ' ');
   }

   private static String preview(Note n) {
      String t = n.text.strip();
      int nl = t.indexOf('\n');
      return nl >= 0 ? t.substring(nl + 1).strip().replace('\n', ' ') : "No additional text";
   }

   private static String when(long millis) {
      var t = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault());
      return t.toLocalDate().equals(LocalDate.now()) ? t.format(TIME) : t.format(DAY);
   }

   private static List<String> folderNames() {
      return notes().stream().filter(n -> n.gone == 0L && n.folder != null).map(n -> n.folder).distinct().sorted(String.CASE_INSENSITIVE_ORDER).toList();
   }

   private static List<Note> in(String folder, boolean bin) {
      List<Note> all = new ArrayList<>(notes());
      all.removeIf(n -> n.gone != 0L != bin || !bin && folder != null && !folder.equals(n.folder));
      return all;
   }

   /** What the list shows now. */
   private List<Note> shown() {
      List<Note> all = in(this.folder, this.bin);
      String find = this.search.text().strip().toLowerCase(Locale.ROOT);
      all.removeIf(n -> !find.isEmpty() && !n.text.toLowerCase(Locale.ROOT).contains(find));
      all.sort((a, b) -> a.pinned != b.pinned && !this.bin ? (a.pinned ? -1 : 1) : Long.compare(this.bin ? b.gone : b.edited, this.bin ? a.gone : a.edited));
      return all;
   }

   private Menu noteMenu(PhoneOS os, Note n) {
      Menu m = new Menu();
      if (n.gone != 0L) {
         return m.add("Put Back", Icons.BACK, () -> {
            n.gone = 0L;
            save();
         }).red("Delete for Good", Icons.TRASH, () -> {
            drop(n);
            save();
         });
      }

      m.add(n.pinned ? "Unpin" : "Pin to Top", Icons.TACK, () -> {
         n.pinned = !n.pinned;
         save();
      });
      m.add("Move to Folder", Icons.FOLDER, () -> {
         Menu to = new Menu();
         for (String f : folderNames()) {
            if (!f.equals(n.folder)) {
               to.add(f, Icons.FOLDER, () -> move(n, f));
            }
         }

         to.add("New Folder", Icons.PLUS, () -> os.ask("New Folder", "Name", "", name -> {
            if (!name.isBlank()) {
               move(n, name);
            }
         }));
         to.add(n.folder != null, "Out of \u201c" + n.folder + "\u201d", Icons.BACK, () -> move(n, null));
         os.show(to, 150.0F, 330.0F);
      });
      m.add("Copy Text", Icons.COPY, () -> Device.get().copy(n.text));
      m.add("Share", Icons.SHARE, () -> {
         this.close();
         AirApp.share(os, AirItem.note(n.text));
      });
      return m.red("Delete", Icons.TRASH, () -> this.delete(os, n));
   }

   private static void move(Note n, String folder) {
      n.folder = folder;
      save();
   }

   private void delete(PhoneOS os, Note n) {
      String t = title(n);
      this.close();
      n.gone = System.currentTimeMillis();
      save();
      os.undo("\u201c" + (t.length() > 22 ? t.substring(0, 21) + "\u2026" : t) + "\u201d deleted", () -> {
         n.gone = 0L;
         save();
      });
   }

   private static synchronized void drop(Note gone) {
      notes = new ArrayList<>(notes().stream().filter(n -> n != gone).toList());
   }

   private void show(String folder, boolean bin) {
      this.folder = folder;
      this.bin = bin;
      this.choosing = false;
      this.scrollY = 0.0F;
   }

   private void folders(Graphics2D g, PhoneOS os) {
      g.setColor(Ui.GROUPED_BG);
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      List<String> names = folderNames();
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
               in(f, false).forEach(n -> n.folder = name);
               save();
            }
         })).add("Remove Folder, Keep Notes", Icons.BACK, () -> {
            List<Note> was = in(f, false);
            was.forEach(n -> n.folder = null);
            save();
            os.undo("Folder removed", () -> {
               was.forEach(n -> n.folder = f);
               save();
            });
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
      Ui.largeTitle(g, os, "Folders", 162.0F, Ui.LABEL);
   }

   private void list(Graphics2D g, PhoneOS os) {
      g.setColor(Ui.GROUPED_BG);
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      List<Note> all = this.shown();
      this.scrollY = Math.min(this.scrollY, Math.max(0.0F, LIST_TOP + all.size() * ROW - 940.0F));
      float y = LIST_TOP - this.scrollY;
      if (!all.isEmpty()) {
         Ui.card(g, y, ROW * all.size(), Ui.CARD);
      }

      for (int i = 0; i < all.size(); i++) {
         Note n = all.get(i);
         float ry = y + i * ROW;
         if (ry > 976.0F || ry + ROW < 170.0F) {
            continue;
         }

         Font tf = os.fonts.thaiBold(21.0F);
         Font pf = os.fonts.thai(18.0F);
         float tx = Ui.INSET + 18.0F;
         if (n.pinned && !this.bin) {
            Icons.TACK.draw(g, tx + 6.0F, ry + 29.0F, 18.0F, ACCENT);
            tx += 22.0F;
         }

         Ui.text(g, tf, Ui.LABEL, Ui.fit(g, tf, title(n), PhoneOS.W - 82.0F - tx), tx, ry + 36.0F);
         String stamp = this.bin ? Math.max(1L, (KEPT - System.currentTimeMillis() + n.gone) / 86_400_000L) + " days left" : when(n.edited);
         Ui.text(g, pf, Ui.LABEL, stamp, Ui.INSET + 18.0F, ry + 66.0F);
         float px = Ui.INSET + 30.0F + Ui.width(g, pf, stamp);
         Ui.text(g, pf, Ui.SECONDARY, Ui.fit(g, pf, preview(n), PhoneOS.W - Ui.INSET - 18.0F - px), px, ry + 66.0F);
         if (i < all.size() - 1) {
            g.setColor(Ui.SEPARATOR);
            g.fillRect((int)(Ui.INSET + 18.0F), (int)(ry + ROW - 1.0F), (int)(PhoneOS.W - Ui.INSET * 2.0F - 18.0F), 1);
         }

         float top = Math.max(ry, 236.0F);
         float h = Math.min(ry + ROW, 976.0F) - top;
         if (h > 0.0F) {
            boolean gone = this.bin;
            this.hits.add(Ui.INSET, top, PhoneOS.W - Ui.INSET * 2.0F, h, () -> {
               if (gone) {
                  os.show(this.noteMenu(os, n), 160.0F, top + 20.0F);
               } else {
                  this.open(n);
               }
            });
            this.hits.hold(Ui.INSET, top, PhoneOS.W - Ui.INSET * 2.0F, h, () -> this.noteMenu(os, n));
         }
      }

      g.setColor(Ui.GROUPED_BG);
      g.fillRect(0, 0, PhoneOS.W, 236);
      Icons.CHEVRON_LEFT.draw(g, 26.0F, 96.0F, 26.0F, ACCENT);
      Ui.text(g, os.fonts.regular(22.0F), ACCENT, "Folders", 42.0F, 104.0F);
      this.hits.add(0.0F, 66.0F, 160.0F, 58.0F, () -> {
         this.leaveSearch();
         this.choosing = true;
         this.scrollY = 0.0F;
      });
      Font big = os.fonts.thaiBold(44.0F);
      Ui.text(g, this.folder == null ? os.fonts.bold(44.0F) : big, Ui.LABEL, this.bin ? "Recently Deleted" : this.folder == null ? "Notes" : Ui.fit(g, big, this.folder, 460.0F), Ui.MARGIN, 162.0F);
      // Search.
      float w = PhoneOS.W - Ui.INSET * 2.0F;
      if (this.searching || !this.search.text().isEmpty()) {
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
      if (this.searching || !this.search.text().isEmpty()) {
         this.hits.add(Ui.INSET + w - 56.0F, 178.0F, 56.0F, 54.0F, this::leaveSearch);
      }

      if (all.isEmpty()) {
         boolean looked = !this.search.text().isBlank();
         Ui.center(g, os.fonts.semibold(24.0F), Ui.LABEL, looked ? "Nothing Found" : this.bin ? "Nothing Here" : "No Notes", PhoneOS.W * 0.5F, 470.0F);
         if (!looked && !this.bin) {
            Ui.center(g, os.fonts.regular(18.0F), Ui.SECONDARY, "Click the pencil to write one.", PhoneOS.W * 0.5F, 502.0F);
         }
      }

      // Bottom bar.
      g.setColor(Ui.BAR);
      g.fillRect(0, 976, PhoneOS.W, PhoneOS.H - 976);
      g.setColor(Ui.SEPARATOR);
      g.fillRect(0, 976, PhoneOS.W, 1);
      Ui.center(g, os.fonts.regular(15.0F), Ui.LABEL, all.size() + (all.size() == 1 ? " Note" : " Notes"), PhoneOS.W * 0.5F, 1016.0F);
      if (!this.bin) {
         Icons.COMPOSE.draw(g, PhoneOS.W - 44.0F, 1010.0F, 30.0F, ACCENT);
         this.hits.add(PhoneOS.W - 90.0F, 976.0F, 90.0F, 64.0F, () -> {
            this.leaveSearch();
            Note n = new Note();
            n.folder = this.folder;
            put(n);
            this.open(n);
         });
      }
   }

   static void cross(Graphics2D g, float cx, float cy) {
      g.setColor(Ui.GRAY);
      g.fill(new java.awt.geom.Ellipse2D.Float(cx - 11.0F, cy - 11.0F, 22.0F, 22.0F));
      g.setColor(Ui.PAGE);
      g.setStroke(new java.awt.BasicStroke(2.4F, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
      g.draw(new java.awt.geom.Line2D.Float(cx - 4.0F, cy - 4.0F, cx + 4.0F, cy + 4.0F));
      g.draw(new java.awt.geom.Line2D.Float(cx - 4.0F, cy + 4.0F, cx + 4.0F, cy - 4.0F));
   }

   private void leaveSearch() {
      this.searching = false;
      this.search.set("");
      this.scrollY = 0.0F;
   }

   // ------------------------------------------------------------ writing

   /** One line on the screen: which part of the text it is, and where its letters begin. */
   private record Line(int from, int to, float y, float height, boolean first, float[] x, int[] at) {
      float place(int index) {
         for (int i = 0; i < this.at.length; i++) {
            if (this.at[i] >= index) {
               return this.x[i];
            }
         }

         return this.x[this.x.length - 1];
      }

      int letter(float px) {
         int best = 0;
         for (int i = 1; i < this.x.length; i++) {
            if (Math.abs(this.x[i] - px) < Math.abs(this.x[best] - px)) {
               best = i;
            }
         }

         return this.at[best];
      }
   }

   private static final float TEXT_TOP = 174.0F;
   private static final float TEXT_END = 1024.0F;
   private List<Line> lines = List.of();
   private int linesOf;

   private void open(Note n) {
      this.editing = n;
      this.edit = new TextEdit(n.text, 20_000);
      this.textY = 0.0F;
      this.follow = true;
   }

   private void lay(Graphics2D g, PhoneOS os) {
      String text = this.edit.text();
      int hash = text.hashCode() * 31 + os.fonts.revision() + 1;
      if (hash == this.linesOf && !this.lines.isEmpty()) {
         return;
      }

      this.linesOf = hash;
      List<Line> out = new ArrayList<>();
      float max = PhoneOS.W - Ui.MARGIN * 2.0F;
      float y = 0.0F;
      int start = 0;
      // Word-wrapped text; the first line is the title.
      for (String para : text.split("\n", -1)) {
         boolean head = start == 0;
         Font f = head ? os.fonts.thaiBold(30.0F) : os.fonts.thai(22.0F);
         float height = head ? 40.0F : 31.0F;
         List<String> letters = Emoji.letters(para);
         int k = 0;
         int from = 0;
         do {
            // As many letters as fit, back to the last space if there is one.
            StringBuilder line = new StringBuilder();
            List<Float> xs = new ArrayList<>(List.of(0.0F));
            int n = 0;
            int space = -1;
            while (k + n < letters.size()) {
               line.append(letters.get(k + n));
               float w = Ui.width(g, f, line.toString());
               if (w > max && n > 0) {
                  break;
               }

               xs.add(w);
               if (letters.get(k + n).equals(" ")) {
                  space = n;
               }

               n++;
            }

            if (k + n < letters.size() && space > 0 && !letters.get(k + n).equals(" ")) {
               n = space + 1;
            } else if (k + n < letters.size() && letters.get(k + n).equals(" ")) {
               xs = new ArrayList<>(xs.subList(0, n + 1));
               xs.add(Math.min(max, xs.getLast() + 6.0F));
               n++;
            }

            float[] x = new float[n + 1];
            int[] at = new int[n + 1];
            int p = start + from;
            for (int i = 0; i <= n; i++) {
               x[i] = xs.get(i);
               at[i] = p;
               p += i < n ? letters.get(k + i).length() : 0;
            }

            out.add(new Line(start + from, at[n], y, height, head, x, at));
            from = at[n] - start;
            k += n;
            y += height;
         } while (k < letters.size());
         start += para.length() + 1;
      }

      this.lines = out;
   }

   private int lineOf(int index) {
      for (int i = this.lines.size() - 1; i > 0; i--) {
         if (this.lines.get(i).from <= index) {
            return i;
         }
      }

      return 0;
   }

   private int indexAt(float x, float y) {
      float ty = y - TEXT_TOP + this.textY;
      Line hit = this.lines.isEmpty() ? null : this.lines.getFirst();
      for (Line l : this.lines) {
         if (l.y <= ty) {
            hit = l;
         }
      }

      if (hit == null) {
         return 0;
      }

      int at = hit.letter(x - Ui.MARGIN);
      // The end of a wrapped line is the beginning of the next one.
      int i = this.lines.indexOf(hit);
      return at == hit.to && at > hit.from && i + 1 < this.lines.size() && this.lines.get(i + 1).from == at ? at - 1 : at;
   }

   private void editor(Graphics2D g, PhoneOS os) {
      g.setColor(Ui.PAGE);
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      this.lay(g, os);
      Line on = this.lines.get(this.lineOf(this.edit.caret()));
      Line end = this.lines.getLast();
      float room = TEXT_END - TEXT_TOP;
      if (this.follow) {
         this.follow = false;
         this.textY = Math.max(on.y + on.height + 20.0F - room, Math.min(this.textY, on.y));
      }

      this.textY = Math.max(0.0F, Math.min(this.textY, end.y + end.height + 60.0F - room));
      java.awt.Shape clip = g.getClip();
      g.clip(new java.awt.geom.Rectangle2D.Float(0.0F, TEXT_TOP - 8.0F, PhoneOS.W, PhoneOS.H));
      String text = this.edit.text();
      for (Line l : this.lines) {
         float base = TEXT_TOP + 28.0F + l.y - this.textY;
         if (base < TEXT_TOP - 20.0F || base > PhoneOS.H) {
            continue;
         }

         if (this.edit.chosen() && this.edit.from() < Math.max(l.to, l.from + 1) && this.edit.to() > l.from) {
            float a = l.place(Math.max(l.from, this.edit.from()));
            float b = this.edit.to() > l.to ? l.x[l.x.length - 1] + 6.0F : l.place(this.edit.to());
            g.setColor(Ui.alpha(ACCENT, 80));
            g.fill(new java.awt.geom.Rectangle2D.Float(Ui.MARGIN + a, base - l.height + 9.0F, b - a, l.height));
         }

         Ui.text(g, l.first ? os.fonts.thaiBold(30.0F) : os.fonts.thai(22.0F), Ui.LABEL, text.substring(l.from, l.to), Ui.MARGIN, base);
         if (l == on && System.currentTimeMillis() / 530L % 2L == 0L) {
            g.setColor(ACCENT);
            g.fill(new java.awt.geom.Rectangle2D.Float(Ui.MARGIN + l.place(this.edit.caret()) - 1.0F, base - (l.first ? 28.0F : 22.0F), 3.0F, l.first ? 35.0F : 29.0F));
         }
      }

      g.setClip(clip);
      if (text.isEmpty()) {
         Ui.text(g, os.fonts.regular(18.0F), Ui.TERTIARY, "Type with your keyboard. Enter for a new line.", Ui.MARGIN, 260.0F);
      }

      this.hits.hold(0.0F, TEXT_TOP - 8.0F, PhoneOS.W, PhoneOS.H, this::textMenu);
      g.setColor(Ui.PAGE);
      g.fillRect(0, 0, PhoneOS.W, (int)TEXT_TOP - 8);
      Icons.CHEVRON_LEFT.draw(g, 26.0F, 96.0F, 26.0F, ACCENT);
      Font back = os.fonts.thai(22.0F);
      Ui.text(g, back, ACCENT, this.folder == null ? "Notes" : Ui.fit(g, back, this.folder, 150.0F), 42.0F, 104.0F);
      Ui.right(g, os.fonts.semibold(22.0F), ACCENT, "Done", PhoneOS.W - Ui.MARGIN, 104.0F);
      this.hits.add(0.0F, 66.0F, 200.0F, 58.0F, this::close);
      this.hits.add(PhoneOS.W - 90.0F, 66.0F, 90.0F, 58.0F, this::close);
      Note n = this.editing;
      Icons.MORE.draw(g, PhoneOS.W - 116.0F, 96.0F, 28.0F, ACCENT);
      this.hits.add(PhoneOS.W - 144.0F, 66.0F, 54.0F, 58.0F, () -> os.show(this.noteMenu(os, n), PhoneOS.W - 60.0F, 112.0F));
      Ui.center(g, os.fonts.regular(15.0F), Ui.SECONDARY, DateTimeFormatter.ofPattern("d MMMM yyyy 'at' HH:mm", Locale.ENGLISH).format(Instant.ofEpochMilli(this.editing.edited).atZone(ZoneId.systemDefault())), PhoneOS.W * 0.5F, 150.0F);
   }

   private Menu textMenu() {
      boolean some = this.edit.chosen();
      return new Menu().add(some, "Copy", Icons.COPY, () -> this.edit.key(Keys.COPY)).add(some, "Cut", Icons.COPY, () -> {
         this.edit.key(Keys.CUT);
         this.changed();
      }).add(!this.edit.text().isEmpty(), "Select All", Icons.LIST, () -> this.edit.key(Keys.ALL));
   }

   private void changed() {
      if (!this.editing.text.equals(this.edit.text())) {
         this.editing.text = this.edit.text();
         this.editing.edited = System.currentTimeMillis();
      }

      this.follow = true;
      this.hits.bump();
   }

   private void close() {
      if (this.editing != null) {
         if (this.editing.text.isBlank()) {
            drop(this.editing);
         }

         this.editing = null;
         this.edit = null;
         this.lines = List.of();
         save();
      }
   }

   // ------------------------------------------------------------ input

   private float pressX;

   @Override
   public Menu menu(float x, float y, PhoneOS os) {
      return this.hits.menu(x, y);
   }

   @Override
   public boolean press(float x, float y, PhoneOS os) {
      this.pressX = x;
      this.selecting = false;
      if (this.hits.press(x, y)) {
         return false;
      }

      if (this.editing != null && y > TEXT_TOP - 8.0F) {
         this.edit.go(this.indexAt(x, y), false);
         this.selecting = true;
         this.hits.bump();
         return true;
      }

      this.searching = false;
      this.hits.bump();
      return false;
   }

   @Override
   public void drag(float x, float y, PhoneOS os) {
      if (this.selecting && this.editing != null) {
         this.edit.go(this.indexAt(x, y), true);
         this.hits.bump();
      }
   }

   @Override
   public void scroll(float x, float y, double amount, PhoneOS os) {
      if (this.editing != null) {
         this.textY -= (float)amount * 62.0F;
      } else {
         // How far it can go is seen to while drawing.
         this.scrollY = Math.max(0.0F, this.scrollY - (float)amount * ROW);
         if (this.choosing) {
            this.scrollY = Math.min(this.scrollY, Math.max(0.0F, 190.0F + (folderNames().size() + 2) * Ui.ROW - 940.0F));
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
      if (this.editing != null) {
         this.edit.insert(text.replaceAll("\\R", "\n").replace("\t", "   "));
         this.changed();
      } else if (this.searching) {
         this.search.insert(text.replaceAll("\\R", " "));
         this.scrollY = 0.0F;
         this.hits.bump();
      } else {
         return false;
      }

      return true;
   }

   @Override
   public boolean key(int key, PhoneOS os) {
      if (this.editing == null) {
         if (!this.searching) {
            return false;
         } else if (Keys.enter(key)) {
            this.searching = false;
         } else if (!this.search.key(key)) {
            return false;
         }

         this.hits.bump();
         return true;
      }

      boolean keep = key > 0 && (key & Keys.SHIFTED) != 0;
      int k = keep ? key & ~Keys.SHIFTED : key;
      if (Keys.enter(key)) {
         this.edit.insert("\n");
      } else if ((k == Keys.UP || k == Keys.DOWN) && !this.lines.isEmpty()) {
         int i = this.lineOf(this.edit.caret());
         float x = this.lines.get(i).place(this.edit.caret());
         int to = i + (k == Keys.UP ? -1 : 1);
         this.edit.go(to < 0 ? 0 : to >= this.lines.size() ? this.edit.text().length() : Math.min(this.lines.get(to).letter(x), Math.max(this.lines.get(to).from, this.lines.get(to).to - (to + 1 < this.lines.size() && this.lines.get(to + 1).from == this.lines.get(to).to ? 1 : 0))), keep);
      } else if (!this.edit.key(key)) {
         return false;
      }

      this.changed();
      return true;
   }

   @Override
   public boolean back(PhoneOS os) {
      if (this.editing != null) {
         this.close();
      } else if (this.searching || !this.search.text().isEmpty()) {
         this.leaveSearch();
      } else if (this.choosing || this.folder != null || this.bin) {
         this.show(null, false);
      } else {
         return false;
      }

      this.hits.bump();
      return true;
   }

   @Override
   public void closed() {
      this.close();
      this.searching = false;
   }

   @Override
   public int stateHash() {
      int h = this.hits.revision() * 31 + (this.edit == null ? this.search.hashCode() : this.edit.hashCode()) + notes().size();
      return this.wantsText() ? h * 31 + (int)(System.currentTimeMillis() / 530L) : h;
   }

   @Override
   public boolean wantsText() {
      return this.editing != null || this.searching;
   }
}
