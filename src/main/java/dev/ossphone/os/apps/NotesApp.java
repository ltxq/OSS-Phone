package dev.ossphone.os.apps;

import dev.ossphone.os.Keys;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import dev.ossphone.air.AirItem;
import dev.ossphone.os.Device;
import dev.ossphone.os.Hits;
import dev.ossphone.os.Icons;
import dev.ossphone.os.PhoneApp;
import dev.ossphone.os.PhoneOS;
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
   private Note editing;
   private float scrollY;

   static final class Note {
      String text = "";
      long edited = System.currentTimeMillis();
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
      all.sort((a, b) -> Long.compare(b.edited, a.edited));
      return all.stream().map(n -> n.text).filter(t -> !t.isBlank()).toList();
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
      } else {
         this.list(g, os);
      }
   }

   private static String title(Note n) {
      String t = n.text.strip();
      int nl = t.indexOf('\n');
      t = nl >= 0 ? t.substring(0, nl) : t;
      return t.isEmpty() ? "New Note" : t;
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

   private void list(Graphics2D g, PhoneOS os) {
      g.setColor(Ui.GROUPED_BG);
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      List<Note> all = new ArrayList<>(notes());
      all.sort((a, b) -> Long.compare(b.edited, a.edited));
      float y = 190.0F - this.scrollY;
      if (!all.isEmpty()) {
         Ui.card(g, y, 84.0F * all.size(), Color.WHITE);
      }

      for (int i = 0; i < all.size(); i++) {
         Note n = all.get(i);
         float ry = y + i * 84.0F;
         Font tf = os.fonts.thaiBold(21.0F);
         Font pf = os.fonts.thai(18.0F);
         Ui.text(g, tf, Ui.LABEL, Ui.fit(g, tf, title(n), PhoneOS.W - 100.0F), Ui.INSET + 18.0F, ry + 36.0F);
         String stamp = when(n.edited);
         Ui.text(g, pf, Ui.LABEL, stamp, Ui.INSET + 18.0F, ry + 66.0F);
         float px = Ui.INSET + 30.0F + Ui.width(g, pf, stamp);
         Ui.text(g, pf, Ui.SECONDARY, Ui.fit(g, pf, preview(n), PhoneOS.W - Ui.INSET - 18.0F - px), px, ry + 66.0F);
         if (i < all.size() - 1) {
            g.setColor(Ui.SEPARATOR);
            g.fillRect((int)(Ui.INSET + 18.0F), (int)(ry + 83.0F), (int)(PhoneOS.W - Ui.INSET * 2.0F - 18.0F), 1);
         }

         this.hits.add(Ui.INSET, ry, PhoneOS.W - Ui.INSET * 2.0F, 84.0F, () -> this.editing = n);
      }

      g.setColor(Ui.GROUPED_BG);
      g.fillRect(0, 0, PhoneOS.W, 176);
      Icons.CHEVRON_LEFT.draw(g, 26.0F, 96.0F, 26.0F, ACCENT);
      Ui.text(g, os.fonts.regular(22.0F), ACCENT, "Folders", 42.0F, 104.0F);
      Ui.largeTitle(g, os, "Notes", 162.0F, Ui.LABEL);
      if (all.isEmpty()) {
         Ui.center(g, os.fonts.semibold(24.0F), Ui.LABEL, "No Notes", PhoneOS.W * 0.5F, 470.0F);
         Ui.center(g, os.fonts.regular(18.0F), Ui.SECONDARY, "Click the pencil to write one.", PhoneOS.W * 0.5F, 502.0F);
      }

      // Bottom bar.
      g.setColor(new Color(247, 247, 247, 245));
      g.fillRect(0, 976, PhoneOS.W, PhoneOS.H - 976);
      g.setColor(Ui.SEPARATOR);
      g.fillRect(0, 976, PhoneOS.W, 1);
      Ui.center(g, os.fonts.regular(15.0F), Ui.LABEL, all.size() + (all.size() == 1 ? " Note" : " Notes"), PhoneOS.W * 0.5F, 1016.0F);
      Icons.COMPOSE.draw(g, PhoneOS.W - 44.0F, 1010.0F, 30.0F, ACCENT);
      this.hits.add(PhoneOS.W - 90.0F, 976.0F, 90.0F, 64.0F, () -> {
         Note n = new Note();
         put(n);
         this.editing = n;
      });
   }

   private void editor(Graphics2D g, PhoneOS os) {
      g.setColor(Color.WHITE);
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      Icons.CHEVRON_LEFT.draw(g, 26.0F, 96.0F, 26.0F, ACCENT);
      Ui.text(g, os.fonts.regular(22.0F), ACCENT, "Notes", 42.0F, 104.0F);
      Ui.right(g, os.fonts.semibold(22.0F), ACCENT, "Done", PhoneOS.W - Ui.MARGIN, 104.0F);
      this.hits.add(0.0F, 66.0F, 160.0F, 58.0F, this::close);
      this.hits.add(PhoneOS.W - 90.0F, 66.0F, 90.0F, 58.0F, this::close);
      if (!this.editing.text.isBlank()) {
         Icons.SHARE.draw(g, PhoneOS.W - 118.0F, 94.0F, 28.0F, ACCENT);
         this.hits.add(PhoneOS.W - 148.0F, 66.0F, 56.0F, 58.0F, () -> {
            String text = this.editing.text;
            this.close();
            AirApp.share(os, AirItem.note(text));
         });
      }

      Ui.center(g, os.fonts.regular(15.0F), Ui.SECONDARY, DateTimeFormatter.ofPattern("d MMMM yyyy 'at' HH:mm", Locale.ENGLISH).format(Instant.ofEpochMilli(this.editing.edited).atZone(ZoneId.systemDefault())), PhoneOS.W * 0.5F, 150.0F);
      // Word-wrapped text; the first line is the title.
      float y = 200.0F;
      String[] paragraphs = this.editing.text.split("\n", -1);
      float lastX = Ui.MARGIN;
      float lastY = y;

      for (int p = 0; p < paragraphs.length; p++) {
         Font f = p == 0 ? os.fonts.thaiBold(30.0F) : os.fonts.thai(22.0F);
         float lineH = p == 0 ? 40.0F : 31.0F;
         List<String> lines = wrap(g, f, paragraphs[p], PhoneOS.W - Ui.MARGIN * 2.0F);

         for (String line : lines) {
            Ui.text(g, f, Ui.LABEL, line, Ui.MARGIN, y);
            lastX = Ui.MARGIN + Ui.width(g, f, line);
            lastY = y;
            y += lineH;
         }
      }

      if (System.currentTimeMillis() / 530L % 2L == 0L) {
         g.setColor(ACCENT);
         g.fillRect((int)lastX + 2, (int)lastY - 26, 3, 32);
      }

      if (this.editing.text.isEmpty()) {
         Ui.text(g, os.fonts.regular(18.0F), Ui.TERTIARY, "Type with your keyboard. Enter for a new line.", Ui.MARGIN, 260.0F);
      }
   }

   private static List<String> wrap(Graphics2D g, Font f, String text, float max) {
      List<String> out = new ArrayList<>();
      StringBuilder line = new StringBuilder();

      for (int i = 0; i < text.length(); i++) {
         char c = text.charAt(i);
         line.append(c);
         if (Ui.width(g, f, line.toString()) > max) {
            int cut = line.lastIndexOf(" ");
            if (cut <= 0) {
               cut = line.length() - 1;
            }

            out.add(line.substring(0, cut));
            line = new StringBuilder(line.substring(cut).stripLeading());
         }
      }

      out.add(line.toString());
      return out;
   }

   private void close() {
      if (this.editing != null) {
         if (this.editing.text.isBlank()) {
            Note gone = this.editing;
            synchronized (NotesApp.class) {
               notes = new ArrayList<>(notes().stream().filter(n -> n != gone).toList());
            }
         }

         this.editing = null;
         save();
      }
   }

   @Override
   public boolean press(float x, float y, PhoneOS os) {
      this.hits.press(x, y);
      return false;
   }

   @Override
   public void scroll(float x, float y, double amount, PhoneOS os) {
      if (this.editing == null) {
         float max = Math.max(0.0F, 190.0F + notes().size() * 84.0F - 940.0F);
         this.scrollY = Math.max(0.0F, Math.min(max, this.scrollY - (float)amount * 84.0F));
         this.hits.bump();
      }
   }

   @Override
   public boolean typed(String text, PhoneOS os) {
      if (this.editing == null) {
         return false;
      } else {
         this.editing.text = this.editing.text + text;
         this.editing.edited = System.currentTimeMillis();
         this.hits.bump();
         return true;
      }
   }

   @Override
   public boolean key(int key, PhoneOS os) {
      if (this.editing == null) {
         return false;
      } else if (key == Keys.BACKSPACE) {
         String t = this.editing.text;
         if (!t.isEmpty()) {
            int cut = Character.isLowSurrogate(t.charAt(t.length() - 1)) && t.length() >= 2 ? 2 : 1;
            this.editing.text = t.substring(0, t.length() - cut);
         }

         this.hits.bump();
         return true;
      } else if (Keys.enter(key)) {
         this.editing.text = this.editing.text + "\n";
         this.hits.bump();
         return true;
      } else {
         return false;
      }
   }

   @Override
   public boolean back(PhoneOS os) {
      if (this.editing != null) {
         this.close();
         this.hits.bump();
         return true;
      } else {
         return false;
      }
   }

   @Override
   public void closed() {
      this.close();
   }

   @Override
   public int stateHash() {
      int h = this.hits.revision() * 31 + (this.editing == null ? 0 : this.editing.text.hashCode());
      return this.editing != null ? h * 31 + (int)(System.currentTimeMillis() / 530L) : h;
   }

   @Override
   public boolean wantsText() {
      return this.editing != null;
   }
}
