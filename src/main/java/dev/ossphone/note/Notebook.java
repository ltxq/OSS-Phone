package dev.ossphone.note;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import dev.ossphone.OssPhone;
import dev.ossphone.SafeFile;
import dev.ossphone.comms.Pictures;
import dev.ossphone.os.Device;
import dev.ossphone.os.Lang;
import dev.ossphone.os.Reminders;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.crypto.SecretKey;
import javax.imageio.ImageIO;

/** All notes: in {@code notes.json}, their pictures in {@code notes/}. Any thread. */
public final class Notebook {
   private static final Gson GSON = new Gson();
   /** So long a deleted note can be put back. */
   public static final long KEPT = 30L * 24 * 3600 * 1000;
   private static final int SIDE = 1600;
   private static final Pattern TAG = Pattern.compile("(?<![\\p{L}\\p{N}#&/])#([\\p{L}\\p{N}][\\p{L}\\p{M}\\p{N}_-]{0,29})");
   private static Notebook one;

   public enum Sort { EDITED, MADE, TITLE }

   /** How the player wants the list, and what the password is checked with. */
   private static final class Ways {
      Sort sort = Sort.EDITED;
      boolean cards;
      int size = 1;
      String salt;
      String check;
   }

   private static final class Sealed {
      String text;
      List<Note.Mark> marks;
   }

   private final Path dir;
   /** A changed copy replaces it, so it can be drawn meanwhile. */
   private volatile List<Note> all;
   private Ways ways;
   private SecretKey key;
   private volatile int revision;

   public Notebook(Path dir) {
      this.dir = dir;
      List<Note> read = SafeFile.read(dir.resolve("notes.json"), s -> GSON.fromJson(s, new TypeToken<List<Note>>() {}));
      List<Note> found = new ArrayList<>(read == null ? List.of() : read);
      found.removeIf(n -> n == null || !n.mend() || n.gone != 0L && System.currentTimeMillis() - n.gone > KEPT);
      this.all = found;
      this.ways = SafeFile.read(dir.resolve("notes/ways.json"), s -> GSON.fromJson(s, Ways.class));
      this.ways = this.ways == null ? new Ways() : this.ways;
      this.ways.sort = this.ways.sort == null ? Sort.EDITED : this.ways.sort;
      this.ways.size = Math.max(0, Math.min(3, this.ways.size));
      this.sweep();
   }

   public static synchronized Notebook get() {
      if (one == null) {
         one = new Notebook(Device.get().dataDir());
      }

      return one;
   }

   public List<Note> all() {
      return this.all;
   }

   public int revision() {
      return this.revision;
   }

   public synchronized void add(Note n) {
      List<Note> next = new ArrayList<>(this.all);
      next.add(n);
      this.all = next;
      this.revision++;
   }

   public synchronized void drop(Note n) {
      this.all = new ArrayList<>(this.all.stream().filter(o -> o != n).toList());
      this.revision++;
   }

   public synchronized void save() {
      this.revision++;
      try {
         SafeFile.write(this.dir.resolve("notes.json"), GSON.toJson(this.all));
      } catch (IOException | RuntimeException e) {
         OssPhone.LOGGER.warn("OSS Phone: could not save the notes", e);
      }
   }

   /** A copy, locked if the note is. Its pictures are its own: locking one of the two must not lock the other's. */
   public synchronized Note duplicate(Note n, Page p) {
      List<Note.Mark> marks = new ArrayList<>();
      for (Note.Mark m : p.marks()) {
         String value = m.value();
         Path f = m.kind().equals(Page.PICTURE) ? this.file(value) : null;
         if (f != null && Files.exists(f)) {
            String old = f.getFileName().toString();
            String name = UUID.randomUUID().toString().replace("-", "").substring(0, 16) + old.substring(old.length() - 4);
            try {
               Files.copy(f, f.resolveSibling(name));
               value = name + value.substring(old.length());
            } catch (IOException e) {
               OssPhone.LOGGER.warn("OSS Phone: a picture of a note could not be copied", e);
            }
         }

         marks.add(new Note.Mark(m.from(), m.to(), m.kind(), value));
      }

      Note c = n.copy();
      c.sealed = n.locked() ? "" : null;
      if (!this.write(c, new Page(p.text(), marks))) {
         return null;
      }

      this.add(c);
      this.save();
      return c;
   }

   // ------------------------------------------------------------ how they are shown

   private void saveWays() {
      this.revision++;
      try {
         SafeFile.write(this.dir.resolve("notes/ways.json"), GSON.toJson(this.ways));
      } catch (IOException | RuntimeException e) {
         OssPhone.LOGGER.warn("OSS Phone: could not save how notes are shown", e);
      }
   }

   public Sort sort() {
      return this.ways.sort;
   }

   public void sort(Sort s) {
      this.ways.sort = s;
      this.saveWays();
   }

   public boolean cards() {
      return this.ways.cards;
   }

   public void cards(boolean on) {
      this.ways.cards = on;
      this.saveWays();
   }

   /** 0 to 3: how large the letters are. */
   public int size() {
      return this.ways.size;
   }

   public void size(int s) {
      this.ways.size = s;
      this.saveWays();
   }

   /** The notes of a folder (null: all) or the deleted ones, with what is looked for in them, in order. */
   public List<Note> in(String folder, boolean bin, String find, String tag) {
      List<Note> out = new ArrayList<>(this.all);
      String f = find.strip().toLowerCase(Locale.ROOT);
      out.removeIf(n -> n.gone != 0L != bin || !bin && folder != null && !folder.equals(n.folder)
         || !f.isEmpty() && !(n.locked() ? title(n) : n.text).toLowerCase(Locale.ROOT).contains(f) || tag != null && !tags(n).contains(tag));
      Comparator<Note> by = bin ? Comparator.comparingLong((Note n) -> n.gone).reversed() : switch (this.ways.sort) {
         case EDITED -> Comparator.comparingLong((Note n) -> n.edited).reversed();
         case MADE -> Comparator.comparingLong((Note n) -> n.made).reversed();
         case TITLE -> Comparator.comparing((Note n) -> title(n).toLowerCase(Locale.ROOT));
      };
      out.sort(bin ? by : Comparator.comparing((Note n) -> !n.pinned).thenComparing(by));
      return out;
   }

   public List<String> folders() {
      return this.all.stream().filter(n -> n.gone == 0L && n.folder != null).map(n -> n.folder).distinct().sorted(String.CASE_INSENSITIVE_ORDER).toList();
   }

   /** Every #word of a note, in small letters. */
   public static Set<String> tags(Note n) {
      Set<String> out = new HashSet<>();
      if (n.text.indexOf('#') >= 0) {
         Matcher m = TAG.matcher(n.text);
         while (m.find()) {
            out.add(m.group(1).toLowerCase(Locale.ROOT));
         }
      }

      return out;
   }

   /** The tags of these notes, the most used first. */
   public static List<String> tags(List<Note> of) {
      TreeMap<String, Integer> count = new TreeMap<>();
      of.forEach(n -> tags(n).forEach(t -> count.merge(t, 1, Integer::sum)));
      List<String> out = new ArrayList<>(count.keySet());
      out.sort(Comparator.comparingInt((String t) -> -count.get(t)));
      return out;
   }

   /** A line without the sign of its list. */
   static String bare(String line) {
      return line.substring(Page.head(line).length()).strip();
   }

   /** The first line with something in it; empty if there is none. */
   public static String title(Note n) {
      if (n.locked()) {
         return n.title == null ? "" : n.title;
      }

      return Page.plain(n.text).lines().map(Notebook::bare).filter(l -> !l.isEmpty()).findFirst().orElse("");
   }

   /** What comes after the title, in one line. */
   public static String preview(Note n) {
      StringBuilder s = new StringBuilder();
      boolean first = true;
      for (String l : Page.plain(n.text.length() > 2000 ? n.text.substring(0, 2000) : n.text).split("\n")) {
         String b = bare(l);
         if (!b.isEmpty() && !first) {
            s.append(s.isEmpty() ? "" : " ").append(b);
         }

         first &= b.isEmpty();
      }

      return s.toString();
   }

   /** Nothing in it, not even a picture. */
   public static boolean empty(Note n) {
      return !n.locked() && n.text.isBlank();
   }

   public static int words(String text) {
      java.text.BreakIterator w = java.text.BreakIterator.getWordInstance(Locale.forLanguageTag("th"));
      w.setText(text);
      int n = 0;
      for (int from = w.first(), to = w.next(); to != java.text.BreakIterator.DONE; from = to, to = w.next()) {
         n += text.substring(from, to).codePoints().anyMatch(Character::isLetterOrDigit) ? 1 : 0;
      }

      return n;
   }

   /** For the home screen: the pinned note, or else the newest one with a text that everybody may see. */
   public Note newest() {
      Note best = null;
      for (Note n : this.all) {
         if (n.gone == 0L && !n.locked() && !Page.plain(n.text).isBlank() && (best == null || n.pinned && !best.pinned || n.pinned == best.pinned && n.edited > best.edited)) {
            best = n;
         }
      }

      return best;
   }

   // ------------------------------------------------------------ reminding

   /** The note that is to be opened: its notification was tapped. */
   private volatile Note asked;

   /** The game, several times a second. */
   public void tick(Reminders.Teller to) {
      long now = System.currentTimeMillis();
      for (Note n : this.all) {
         if (n.remind != 0L && now >= n.remind) {
            n.remind = 0L;
            this.save();
            if (n.gone == 0L) {
               this.asked = n;
               String t = title(n);
               to.tell("notes", t.isEmpty() ? "New Note" : t, "You wanted to be reminded of this note", false);
            }
         }
      }
   }

   /** The note of the last reminder, once. */
   public Note asked() {
      Note n = this.asked;
      this.asked = null;
      return n != null && n.gone == 0L ? n : null;
   }

   // ------------------------------------------------------------ locking

   public boolean hasPassword() {
      return this.ways.check != null && this.all.stream().anyMatch(Note::locked);
   }

   public synchronized boolean open() {
      return this.key != null;
   }

   /** The password is right, or it is the first one. */
   public synchronized boolean unlock(String password) {
      try {
         if (!this.hasPassword()) {
            this.ways.salt = Vault.salt();
            this.key = Vault.key(password, this.ways.salt);
            this.ways.check = Vault.seal(this.key, "open");
            this.saveWays();
            return true;
         }

         SecretKey k = Vault.key(password, this.ways.salt);
         Vault.open(k, this.ways.check);
         this.key = k;
         return true;
      } catch (GeneralSecurityException | RuntimeException e) {
         return false;
      }
   }

   public synchronized void shut() {
      this.key = null;
   }

   /** The text and the marks of a locked note, or null if it is not open. */
   public synchronized Page read(Note n) {
      if (!n.locked()) {
         return new Page(n.text, n.marks());
      }

      try {
         Sealed s = this.key == null ? null : GSON.fromJson(Vault.open(this.key, n.sealed), Sealed.class);
         return s == null ? null : new Page(s.text, s.marks == null ? List.of() : s.marks);
      } catch (GeneralSecurityException | RuntimeException e) {
         return null;
      }
   }

   /** Puts what was written into the note. */
   public synchronized boolean write(Note n, Page p) {
      if (!n.locked()) {
         n.text = p.text();
         n.marks = p.marks().isEmpty() ? null : p.marks();
         return true;
      }

      try {
         Sealed s = new Sealed();
         s.text = p.text();
         s.marks = p.marks();
         n.sealed = Vault.seal(this.key, GSON.toJson(s));
         n.title = title(Note.of(s.text));
         return true;
      } catch (GeneralSecurityException | RuntimeException e) {
         OssPhone.LOGGER.warn("OSS Phone: a locked note could not be saved", e);
         return false;
      }
   }

   /** With the key at hand: seals it and its pictures, or opens them for good. */
   public synchronized boolean lock(Note n, boolean on) {
      Page p = this.read(n);
      if (this.key == null || p == null || on == n.locked()) {
         return false;
      }

      try {
         for (Note.Mark m : p.marks()) {
            Path f = m.kind().equals(Page.PICTURE) ? this.file(m.value()) : null;
            if (f != null && Files.exists(f)) {
               byte[] data = Files.readAllBytes(f);
               if (on != Vault.sealed(data)) {
                  Path next = f.resolveSibling(f.getFileName() + ".part");
                  Files.write(next, on ? Vault.seal(this.key, data) : Vault.open(this.key, data));
                  Files.move(next, f, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
               }
            }
         }
      } catch (IOException | GeneralSecurityException e) {
         OssPhone.LOGGER.warn("OSS Phone: a picture of a note could not be locked", e);
         return false;
      }

      if (on) {
         n.sealed = "";
         if (!this.write(n, p)) {
            n.sealed = null;
            return false;
         }

         n.text = "";
         n.marks = null;
      } else {
         n.sealed = null;
         n.title = null;
         this.write(n, p);
      }

      this.save();
      return true;
   }

   // ------------------------------------------------------------ pictures

   private Path file(String value) {
      String name = value == null ? "" : value.split("\\|", 2)[0];
      return name.matches("[0-9a-f]{16}\\.(png|jpg)") ? this.dir.resolve("notes").resolve(name) : null;
   }

   /** Keeps a copy of the picture with the notes; what stands for it in a mark, or null. */
   public String keep(BufferedImage img, boolean png, boolean locked) {
      try {
         String name = UUID.randomUUID().toString().replace("-", "").substring(0, 16) + (png ? ".png" : ".jpg");
         BufferedImage small = png || Math.max(img.getWidth(), img.getHeight()) <= SIDE ? img : Pictures.fit(img, SIDE);
         byte[] data;
         if (png) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(small, "png", out);
            data = out.toByteArray();
         } else {
            data = Pictures.jpeg(small, 0.9F);
         }

         synchronized (this) {
            if (locked) {
               data = Vault.seal(this.key, data);
            }
         }

         Path f = this.dir.resolve("notes").resolve(name);
         Files.createDirectories(f.getParent());
         Files.write(f, data);
         return name + "|" + small.getWidth() + "|" + small.getHeight() + "|1";
      } catch (IOException | GeneralSecurityException | RuntimeException e) {
         OssPhone.LOGGER.warn("OSS Phone: a picture could not be put into a note", e);
         return null;
      }
   }

   /** Null if it is gone, or locked. */
   public BufferedImage picture(String value) {
      try {
         Path f = this.file(value);
         byte[] data = f == null || !Files.exists(f) ? null : Files.readAllBytes(f);
         if (data != null && Vault.sealed(data)) {
            SecretKey k;
            synchronized (this) {
               k = this.key;
            }

            data = k == null ? null : Vault.open(k, data);
         }

         Pictures.Picture p = data == null ? null : Pictures.read(data);
         return p == null ? null : p.image();
      } catch (IOException | GeneralSecurityException e) {
         return null;
      }
   }

   /** Pictures that no note has any more, since a day at least: a step back may still need them. */
   private void sweep() {
      Path notes = this.dir.resolve("notes");
      // Which ones a locked note has is not known here: then all stay.
      if (!Files.isDirectory(notes) || this.all.stream().anyMatch(Note::locked)) {
         return;
      }

      Set<String> used = new HashSet<>();
      this.all.forEach(n -> n.marks().stream().filter(m -> m.kind().equals(Page.PICTURE) && m.value() != null).forEach(m -> used.add(m.value().split("\\|", 2)[0])));
      try (DirectoryStream<Path> s = Files.newDirectoryStream(notes, "*.{png,jpg}")) {
         for (Path p : s) {
            String name = p.getFileName().toString();
            if (name.matches("[0-9a-f]{16}\\.(png|jpg)") && !used.contains(name) && System.currentTimeMillis() - Files.getLastModifiedTime(p).toMillis() > 86_400_000L) {
               Files.deleteIfExists(p);
            }
         }
      } catch (IOException | RuntimeException e) {
         OssPhone.LOGGER.warn("OSS Phone: no look at the pictures of the notes", e);
      }
   }

   // ------------------------------------------------------------ beginnings

   public static final String[] SHAPES = {"To-Do List", "Materials", "Build Plan", "Trip", "Diary"};

   /** A new note that is begun already. */
   public static Note shape(int i, String folder) {
      StringBuilder s = new StringBuilder(Lang.t(SHAPES[i]));
      List<Note.Mark> marks = new ArrayList<>();
      String box = "\u2610 ";
      switch (i) {
         case 0 -> s.append("\n").append(box);
         case 1 -> {
            for (String x : new String[]{"Oak Log \u00d7 64", "Cobblestone \u00d7 128", "Iron Ingot \u00d7 16"}) {
               s.append("\n").append(box).append(Lang.t(x));
            }
         }
         case 2 -> {
            head(s, marks, "Place");
            s.append("\n").append(here());
            head(s, marks, "Size");
            s.append("\n16*16*5= 1280");
            head(s, marks, "What to Do");
            for (String x : new String[]{"Clear the ground", "Walls and floor", "Roof", "Light it up"}) {
               s.append("\n").append(box).append(Lang.t(x));
            }
         }
         case 3 -> {
            head(s, marks, "From");
            s.append("\n").append(here());
            head(s, marks, "To Take Along");
            for (String x : new String[]{"Something to Eat", "Bed", "Torches", "Boat"}) {
               s.append("\n").append(box).append(Lang.t(x));
            }

            head(s, marks, "Found");
            s.append("\n\u2022 ");
         }
         default -> {
            s.setLength(0);
            s.append(new Lang.Dates("EEE d MMM yyyy").format(java.time.LocalDate.now()));
            head(s, marks, "Today");
            s.append("\n");
            head(s, marks, "Tomorrow");
            s.append("\n").append(box);
         }
      }

      Note n = Note.of(s.toString());
      n.folder = folder;
      n.marks = marks;
      return n;
   }

   private static void head(StringBuilder s, List<Note.Mark> marks, String title) {
      s.append("\n");
      int from = s.length();
      s.append(Lang.t(title));
      marks.add(new Note.Mark(from, s.length(), Page.HEADING, null));
   }

   private static final Pattern PLACE = Pattern.compile("(-?\\d{1,8}), (-?\\d{1,4}), (-?\\d{1,8}) \\((.{1,40}?)\\)");

   /** Where the player is, as it is written in notes: "120, 64, -300 (Overworld)". */
   public static String here() {
      Device.World w = Device.get().world();
      return w.x() + ", " + w.y() + ", " + w.z() + " (" + Lang.known(w.dimension()) + ")";
   }

   /** A place that is written in this line, or null. */
   public static dev.ossphone.maps.Places.Place place(String line, String name) {
      Matcher m = PLACE.matcher(line);
      if (!m.find()) {
         return null;
      }

      String in = Device.get().world().dimension();
      for (String d : new String[]{"Overworld", "Nether", "End", in}) {
         if (d.equals(m.group(4)) || Lang.known(d).equals(m.group(4))) {
            in = d;
         }
      }

      return new dev.ossphone.maps.Places.Place(name, Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)), in, null);
   }
}
