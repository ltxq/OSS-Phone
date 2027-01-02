package dev.ossphone.voice;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import dev.ossphone.SafeFile;
import dev.ossphone.os.Device;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The recordings that are kept: a list, and a file for each. Any thread. */
public final class Takes {
   private static final Logger LOGGER = LoggerFactory.getLogger("ossphone-voice");
   private static final Gson GSON = new Gson();
   private static final long DAY = 86_400_000L;
   private static Takes one;

   public static final class Take {
      public String id;
      public String name;
      public long made;
      public double secs;
      /** How loud it is, ten times a second: a hex digit each. */
      public String levels = "";
      /** When it was deleted, or 0. */
      long gone;
   }

   private final Path dir;
   private final List<Take> all = new ArrayList<>();
   private int revision;

   Takes(Path dir) {
      this.dir = dir;
      try {
         List<Take> kept = SafeFile.read(dir.resolve("list.json"), s -> GSON.fromJson(s, new TypeToken<List<Take>>() {
         }.getType()));
         if (kept != null) {
            kept.stream().filter(t -> t != null && t.id != null && t.id.matches("[0-9a-f]{12}") && t.name != null && Files.exists(this.file(t))).forEach(this.all::add);
         }
      } catch (RuntimeException e) {
         LOGGER.warn("The list of recordings could not be read", e);
      }

      for (Take t : this.all) {
         t.levels = t.levels != null && t.levels.matches("[0-9a-f]*") ? t.levels : "";
      }

      this.all.stream().filter(t -> t.gone != 0L && System.currentTimeMillis() - t.gone > DAY).toList().forEach(this::forget);
      this.rescue();
   }

   public static synchronized Takes get() {
      if (one == null) {
         one = new Takes(Device.get().dataDir().resolve("recordings"));
      }

      return one;
   }

   private Path file(Take t) {
      return this.dir.resolve(t.id + ".webm");
   }

   /** Where a recording grows while it is made. */
   Path growing() throws IOException {
      Files.createDirectories(this.dir);
      return this.dir.resolve(id() + ".part");
   }

   private static String id() {
      return UUID.randomUUID().toString().replace("-", "").substring(0, 12);
   }

   /** What was being recorded when the game ended. */
   private void rescue() {
      if (!Files.isDirectory(this.dir)) {
         return;
      }

      List<Path> left = new ArrayList<>();
      try (DirectoryStream<Path> s = Files.newDirectoryStream(this.dir, "*.part")) {
         s.forEach(left::add);
      } catch (IOException e) {
         LOGGER.warn("No look at the recordings", e);
      }

      for (Path p : left) {
         try {
            Opus o = Opus.read(Files.readAllBytes(p));
            if (o.secs() >= 0.5) {
               this.add(o, "", null);
            }
         } catch (IOException e) {
            LOGGER.warn("A recording that was broken off could not be saved", e);
         }

         try {
            Files.deleteIfExists(p);
         } catch (IOException e) {
            LOGGER.warn("A half recording stays", e);
         }
      }
   }

   private void forget(Take t) {
      this.all.remove(t);
      try {
         Files.deleteIfExists(this.file(t));
      } catch (IOException e) {
         LOGGER.warn("A deleted recording stays", e);
      }
   }

   private void save() {
      this.revision++;
      try {
         Files.createDirectories(this.dir);
         SafeFile.write(this.dir.resolve("list.json"), GSON.toJson(this.all));
      } catch (IOException e) {
         LOGGER.warn("The list of recordings could not be saved", e);
      }
   }

   public synchronized int revision() {
      return this.revision;
   }

   /** The newest first. */
   public synchronized List<Take> list() {
      return this.all.stream().filter(t -> t.gone == 0L).sorted((a, b) -> Long.compare(b.made, a.made)).toList();
   }

   /** The next name that is free: "Recording 7". */
   public synchronized String fresh() {
      int most = 0;
      for (Take t : this.all) {
         String n = t.name.replaceAll("\\D", "");
         if (t.name.equals(title(n)) && n.length() < 7 && !n.isEmpty()) {
            most = Math.max(most, Integer.parseInt(n));
         }
      }

      return title(Integer.toString(most + 1));
   }

   private static String title(String n) {
      return dev.ossphone.os.Lang.f("Recording {}", n);
   }

   /** @param name null for the next free one */
   public synchronized Take add(Opus sound, String levels, String name) throws IOException {
      Take t = new Take();
      t.id = id();
      t.name = name == null ? this.fresh() : name;
      t.made = System.currentTimeMillis();
      this.put(t, sound, levels);
      this.all.add(t);
      this.save();
      return t;
   }

   public synchronized void change(Take t, Opus sound, String levels) throws IOException {
      this.put(t, sound, levels);
      this.save();
   }

   private void put(Take t, Opus sound, String levels) throws IOException {
      Files.createDirectories(this.dir);
      // Beside it first: a full disk must not cost the old one.
      Path next = this.dir.resolve(t.id + ".new");
      Files.write(next, sound.file());
      Files.move(next, this.file(t), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
      t.secs = sound.secs();
      t.levels = levels;
   }

   public synchronized Opus sound(Take t) throws IOException {
      return Opus.read(Files.readAllBytes(this.file(t)));
   }

   public synchronized void rename(Take t, String name) {
      if (!name.isBlank()) {
         t.name = name.strip();
         this.save();
      }
   }

   /** It is really gone a day later. */
   public synchronized void delete(Take t, boolean yes) {
      t.gone = yes ? System.currentTimeMillis() : 0L;
      this.save();
   }

   /** Puts a copy into a folder of the computer and says what it is called there. */
   public synchronized Path copy(Take t, Path folder) throws IOException {
      Files.createDirectories(folder);
      String name = t.name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", " ").strip();
      name = name.isEmpty() || name.startsWith(".") ? "Recording" : name;
      Path to = folder.resolve(name + ".webm");
      for (int i = 2; Files.exists(to); i++) {
         to = folder.resolve(name + " (" + i + ").webm");
      }

      return Files.copy(this.file(t), to);
   }

   // ------------------------------------------------------------ how loud it is

   /** The levels from there to there, in seconds. */
   public static String levels(String all, double from, double to) {
      int a = Math.max(0, Math.min(all.length(), (int)Math.round(from * 10.0)));
      return all.substring(a, Math.max(a, Math.min(all.length(), (int)Math.round(to * 10.0))));
   }

   /** In so many steps at most, the loudest of each. */
   public static String steps(String all, int most) {
      int n = Math.max(1, Math.min(most, all.length()));
      StringBuilder s = new StringBuilder();
      for (int i = 0; i < n; i++) {
         int loud = 0;
         for (int k = i * all.length() / n; k < (i + 1) * all.length() / n; k++) {
            loud = Math.max(loud, Character.digit(all.charAt(k), 16));
         }

         s.append(Character.forDigit(loud, 16));
      }

      return s.toString();
   }
}
