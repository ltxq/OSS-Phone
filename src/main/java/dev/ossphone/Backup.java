package dev.ossphone;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.DoubleConsumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Everything the phone keeps, in one file, and back from it.
 *
 * <p>A running phone holds much of it in memory and would write over what comes back. So {@link #stage} only checks the
 * file and unpacks it beside the rest; {@link #apply} puts it in place at the next start of the game, before anything is
 * read. What was there until then is moved to a folder of its own, never deleted. Both steps may be cut off at any point.
 */
public final class Backup {
   public static final int FORMAT = 1;
   private static final String ABOUT = "ossphone-backup.json";
   private static final String CONFIG = "config/";
   private static final String DATA = "data/";
   private static final String WAITING = "ossphone-restore";
   private static final String BEFORE = "ossphone-before-restore";
   /** Says that what was there has been moved away, and to where. */
   private static final String CLEARED = "cleared.txt";
   private static final int MOST_FILES = 60_000;
   private static final long MOST_BYTES = 16L << 30;
   private static final long MOST_ABOUT = 64L << 10;
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

   /** What a file says of itself. */
   public static final class About {
      public int format;
      public String version;
      public long at;
      /** Whose phone it was. */
      public String account;
      public String name;
      public boolean big;
      public int files;
      public long bytes;
   }

   /** Why it did not work, in words for the player. */
   public static final class Trouble extends IOException {
      Trouble(String says) {
         super(says);
      }
   }

   private record Kept(Path file, String as, long size) {
   }

   private final Path config;
   private final Path data;
   private final Path game;

   /** @param data the phone's folder, @param game where the folders of a restore are made: on the same disk as the others */
   public Backup(Path config, Path data, Path game) {
      this.config = config.toAbsolutePath().normalize();
      this.data = data.toAbsolutePath().normalize();
      this.game = game.toAbsolutePath().normalize();
   }

   /** Of the running game. */
   public static Backup here() {
      net.fabricmc.loader.api.FabricLoader fabric = net.fabricmc.loader.api.FabricLoader.getInstance();
      return new Backup(fabric.getConfigDir(), fabric.getGameDir().resolve("ossphone"), fabric.getGameDir());
   }

   // ------------------------------------------------------------ what belongs to it

   /** Songs, maps and videos: they can be had again, and are most of the size. */
   static boolean big(String as) {
      return as.startsWith("data/music/") || as.startsWith("data/niamania/songs/") || as.startsWith("data/niamania/skins/")
         || as.startsWith("data/videos/") || as.startsWith("data/metube_later/") && !as.endsWith("/list.json")
         || as.startsWith("data/maps/") && !as.endsWith("/places.json");
   }

   static boolean belongs(String as) {
      String name = as.substring(as.lastIndexOf('/') + 1);
      if (name.isEmpty() || name.endsWith(".lock") || name.endsWith(".part") || name.contains(".broken")) {
         return false;
      }

      return as.startsWith(DATA) ? !as.startsWith("data/deleted_photos/") && !as.equals("data/troubles.json") : as.startsWith("config/ossphone");
   }

   private List<Kept> kept(boolean all) throws IOException {
      List<Kept> out = new ArrayList<>();
      this.gather(this.config, CONFIG, all, out);
      this.gather(this.data, DATA, all, out);
      return out;
   }

   private void gather(Path root, String as, boolean all, List<Kept> out) throws IOException {
      if (!Files.isDirectory(root)) {
         return;
      }

      Files.walkFileTree(root, new SimpleFileVisitor<>() {
         @Override
         public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes a) {
            // The folder for settings is everybody's: only what is ours is looked at.
            return as.equals(CONFIG) && dir.getParent().equals(root) && !dir.getFileName().toString().startsWith("ossphone") ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
         }

         @Override
         public FileVisitResult visitFile(Path f, BasicFileAttributes a) {
            String name = as + root.relativize(f).toString().replace('\\', '/');
            if (a.isRegularFile() && belongs(name) && (all || !big(name))) {
               out.add(new Kept(f, name, a.size()));
            }

            return FileVisitResult.CONTINUE;
         }

         @Override
         public FileVisitResult visitFileFailed(Path f, IOException e) {
            return FileVisitResult.CONTINUE;
         }
      });
   }

   /** How many bytes there are to keep, without and with the big things. */
   public long[] size() {
      long[] n = new long[2];
      try {
         for (Kept k : this.kept(true)) {
            n[0] += big(k.as) ? 0L : k.size;
            n[1] += k.size;
         }
      } catch (IOException | RuntimeException e) {
         OssPhone.LOGGER.warn("OSS Phone: could not look at its files", e);
      }

      return n;
   }

   // ------------------------------------------------------------ out

   public static String fileName(LocalDateTime now) {
      return "OSS-Phone-backup-" + now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm", Locale.ROOT)) + ".zip";
   }

   /** Writes the file into a folder; it only has its name once it is whole and was read again. */
   public Path make(Path folder, String version, String account, String name, boolean all, DoubleConsumer how) throws IOException {
      List<Kept> what = this.kept(all);
      if (what.isEmpty()) {
         throw new Trouble("There is nothing to back up yet.");
      }

      long bytes = what.stream().mapToLong(Kept::size).sum();
      Files.createDirectories(folder);
      if (Files.getFileStore(folder).getUsableSpace() < bytes + (8L << 20)) {
         throw new Trouble("There is not enough room on the disk.");
      }

      Path to = free(folder.resolve(fileName(LocalDateTime.now())));
      Path part = to.resolveSibling(to.getFileName() + ".part");
      About about = new About();
      about.format = FORMAT;
      about.version = version;
      about.at = System.currentTimeMillis();
      about.account = account;
      about.name = name;
      about.big = all;
      try {
         try (ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(part)), StandardCharsets.UTF_8)) {
            long done = 0L;
            for (Kept k : what) {
               try (InputStream in = Files.newInputStream(k.file)) {
                  zip.putNextEntry(new ZipEntry(k.as));
                  about.bytes += in.transferTo(zip);
                  about.files++;
                  zip.closeEntry();
               } catch (NoSuchFileException e) {
                  // Gone since we looked: a chat that was deleted meanwhile.
                  continue;
               }

               done += k.size;
               how.accept(0.9 * done / Math.max(1L, bytes));
            }

            zip.putNextEntry(new ZipEntry(ABOUT));
            zip.write(GSON.toJson(about).getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
         }

         this.look(part);
         Files.move(part, to);
      } finally {
         Files.deleteIfExists(part);
      }

      how.accept(1.0);
      return to;
   }

   private static Path free(Path file) {
      String name = file.getFileName().toString();
      Path to = file;
      for (int i = 2; Files.exists(to); i++) {
         to = file.resolveSibling(name.replace(".zip", "-" + i + ".zip"));
      }

      return to;
   }

   // ------------------------------------------------------------ back in

   /** Reads what a file says of itself and checks every name in it; {@link Trouble} if it is none of ours. */
   public About look(Path file) throws IOException {
      try (ZipFile zip = new ZipFile(file.toFile(), StandardCharsets.UTF_8)) {
         return check(zip);
      } catch (ZipException | IllegalArgumentException e) {
         throw new Trouble("That is not a backup of OSS Phone, or it is damaged.");
      }
   }

   private static About check(ZipFile zip) throws IOException {
      ZipEntry e = zip.getEntry(ABOUT);
      About about = null;
      if (e != null) {
         try (InputStream in = zip.getInputStream(e)) {
            about = GSON.fromJson(new String(in.readNBytes((int)MOST_ABOUT), StandardCharsets.UTF_8), About.class);
         } catch (com.google.gson.JsonParseException bad) {
            // Said below.
         }
      }

      if (about == null || about.format < 1) {
         throw new Trouble("That is not a backup of OSS Phone, or it is damaged.");
      }

      if (about.format > FORMAT) {
         throw new Trouble("A newer OSS Phone made this backup. Update the mod first.");
      }

      int files = 0;
      long bytes = 0L;
      Set<String> names = new HashSet<>();
      for (Enumeration<? extends ZipEntry> all = zip.entries(); all.hasMoreElements();) {
         ZipEntry one = all.nextElement();
         if (one.getName().equals(ABOUT)) {
            continue;
         }

         if (one.isDirectory() || !sound(one.getName()) || !names.add(one.getName().toLowerCase(Locale.ROOT))) {
            throw new Trouble("That is not a backup of OSS Phone, or it is damaged.");
         }

         files++;
         bytes += Math.max(0L, one.getSize());
      }

      if (files == 0 || files != about.files || files > MOST_FILES || bytes != about.bytes || bytes > MOST_BYTES) {
         throw new Trouble("That is not a backup of OSS Phone, or it is damaged.");
      }

      return about;
   }

   /** A name that stays inside of our two folders on every system, and is one we would have written. */
   static boolean sound(String name) {
      if (name.length() > 400 || !belongs(name)) {
         return false;
      }

      for (String part : name.split("/", -1)) {
         if (part.isEmpty() || part.equals(".") || part.equals("..") || part.endsWith(".") || part.endsWith(" ") || part.chars().anyMatch(c -> c < 32 || "\\:*?\"<>|".indexOf(c) >= 0)) {
            return false;
         }
      }

      return true;
   }

   /**
    * Unpacks a file to be put in place at the next start.
    *
    * @param account who plays now: the key of somebody else's phone is left out, friends would take the two for one
    */
   public About stage(Path file, String account, DoubleConsumer how) throws IOException {
      this.cancel();
      Path waiting = this.game.resolve(WAITING);
      if (Files.exists(waiting)) {
         throw new Trouble("Another restore is not finished. Restart the game first.");
      }

      Path part = this.game.resolve(WAITING + ".part");
      wipe(part);
      boolean whole = false;
      try (ZipFile zip = new ZipFile(file.toFile(), StandardCharsets.UTF_8)) {
         About about = check(zip);
         Files.createDirectories(part);
         if (Files.getFileStore(part).getUsableSpace() < about.bytes + (32L << 20)) {
            throw new Trouble("There is not enough room on the disk.");
         }

         boolean other = about.account != null && account != null && !about.account.equals(account);
         long done = 0L;
         for (Enumeration<? extends ZipEntry> all = zip.entries(); all.hasMoreElements();) {
            ZipEntry one = all.nextElement();
            String name = one.getName();
            if (name.equals(ABOUT) || other && name.matches("data/comms[^/]*/(identity|identity-before|remote)\\.json")) {
               continue;
            }

            Path to = part.resolve(name).normalize();
            if (!to.startsWith(part)) {
               throw new Trouble("That is not a backup of OSS Phone, or it is damaged.");
            }

            Files.createDirectories(to.getParent());
            // The size in the list was checked: more than that is not read, whatever the file holds.
            try (InputStream in = zip.getInputStream(one); OutputStream out = Files.newOutputStream(to)) {
               long left = one.getSize();
               byte[] some = new byte[1 << 16];
               for (int n; (n = in.read(some)) > 0;) {
                  left -= n;
                  if (left < 0L) {
                     throw new Trouble("That is not a backup of OSS Phone, or it is damaged.");
                  }

                  out.write(some, 0, n);
               }

               if (left != 0L) {
                  throw new Trouble("That is not a backup of OSS Phone, or it is damaged.");
               }
            }

            done += one.getSize();
            how.accept((double)done / Math.max(1L, about.bytes));
         }

         Files.writeString(part.resolve(ABOUT), GSON.toJson(about));
         Files.move(part, waiting);
         whole = true;
         return about;
      } catch (ZipException e) {
         throw new Trouble("That is not a backup of OSS Phone, or it is damaged.");
      } finally {
         if (!whole) {
            wipe(part);
         }
      }
   }

   /** Something is unpacked and waits for the next start. */
   public boolean waits() {
      return Files.exists(this.game.resolve(WAITING).resolve(ABOUT));
   }

   /** Not after all. One that was begun already is not taken back: half of it would be missing. */
   public void cancel() throws IOException {
      if (!this.waits() || !Files.exists(this.game.resolve(WAITING).resolve(CLEARED))) {
         this.done();
      }
   }

   /** Its description goes first: without that nobody takes the rest for something that waits. */
   private void done() throws IOException {
      Files.deleteIfExists(this.game.resolve(WAITING).resolve(ABOUT));
      wipe(this.game.resolve(WAITING));
   }

   private static volatile String restored;

   /** Once: what became of a restore at this start, in words for the player; null if there was none. */
   public static synchronized String restored() {
      String r = restored;
      restored = null;
      return r;
   }

   /** At the very start of the game. Never throws: the phone works without it. */
   public void apply() {
      if (!this.waits()) {
         return;
      }

      try {
         this.putInPlace();
         restored = "Your phone is as it was in the backup.";
         OssPhone.LOGGER.info("OSS Phone: restored from a backup");
      } catch (IOException | RuntimeException e) {
         // What is not in place yet still waits, and is tried again at the next start.
         restored = "Not everything could be restored. It goes on at the next start.";
         OssPhone.LOGGER.error("OSS Phone: could not restore everything", e);
      }
   }

   private void putInPlace() throws IOException {
      Path waiting = this.game.resolve(WAITING);
      Path cleared = waiting.resolve(CLEARED);
      if (!Files.exists(cleared)) {
         Path where = waiting.resolve("before.txt");
         if (!Files.exists(where)) {
            SafeFile.write(where, LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss", Locale.ROOT)));
         }

         Path before = this.game.resolve(BEFORE).resolve(Files.readString(where).strip().replaceAll("[^0-9-]", ""));
         // All of the small things go, also those the backup has none of: a mix of two phones would fit neither.
         Set<String> coming = new HashSet<>();
         for (String root : List.of(CONFIG, DATA)) {
            for (Path f : files(waiting.resolve(root))) {
               coming.add(root + waiting.resolve(root).relativize(f).toString().replace('\\', '/'));
            }
         }

         for (Kept k : this.kept(true)) {
            if (!big(k.as) || coming.contains(k.as)) {
               Path to = before.resolve(k.as);
               Files.createDirectories(to.getParent());
               Files.move(k.file, to, StandardCopyOption.REPLACE_EXISTING);
            }
         }

         SafeFile.write(cleared, before.toString());
      }

      for (String root : List.of(CONFIG, DATA)) {
         Path from = waiting.resolve(root);
         Path home = root.equals(CONFIG) ? this.config : this.data;
         for (Path f : files(from)) {
            Path to = home.resolve(from.relativize(f).toString()).normalize();
            if (to.startsWith(home)) {
               Files.createDirectories(to.getParent());
               Files.move(f, to, StandardCopyOption.REPLACE_EXISTING);
            }
         }
      }

      this.done();
   }

   private static List<Path> files(Path root) throws IOException {
      if (!Files.isDirectory(root)) {
         return List.of();
      }

      try (java.util.stream.Stream<Path> all = Files.walk(root)) {
         return all.filter(Files::isRegularFile).toList();
      }
   }

   private static void wipe(Path dir) throws IOException {
      if (Files.exists(dir)) {
         try (java.util.stream.Stream<Path> all = Files.walk(dir)) {
            for (Path p : all.sorted(java.util.Comparator.reverseOrder()).toList()) {
               Files.deleteIfExists(p);
            }
         }
      }
   }
}
