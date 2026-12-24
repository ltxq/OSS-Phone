package dev.ossphone.os;

import dev.ossphone.air.AirInbox;
import dev.ossphone.comms.Comms;
import dev.ossphone.comms.Pictures;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.stream.Stream;
import javax.imageio.ImageIO;

/** The phone's photos (a folder of the game), and bringing pictures of the computer into it. */
public final class PhotoRoll {
   private static final String[] KINDS = {"png", "jpg", "jpeg", "bmp", "gif"};

   private record Found(Path file, long at) {
   }

   private PhotoRoll() {
   }

   private static final java.time.format.DateTimeFormatter FILE_TIME = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd_HH.mm.ss", Locale.ENGLISH);

   /** A name in the photos folder that is not taken yet. */
   public static synchronized Path fresh(String before, String after) throws IOException {
      Path dir = Device.get().photoDir();
      Files.createDirectories(dir);
      String name = before + java.time.LocalDateTime.now().format(FILE_TIME);
      Path p = dir.resolve(name + after);
      for (int i = 2; Files.exists(p); i++) {
         p = dir.resolve(name + "_" + i + after);
      }

      return Files.createFile(p);
   }

   public static boolean video(Path p) {
      return p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".mp4");
   }

   private static Path about(Path video, String kind) {
      return Device.get().dataDir().resolve("videos").resolve(video.getFileName() + kind);
   }

   /** Keeps a picture of a video and its length: reading them out of the file would need the browser. */
   public static void remember(Path video, BufferedImage first, double secs) throws IOException {
      Path p = about(video, ".jpg");
      Files.createDirectories(p.getParent());
      if (first != null) {
         Files.write(p, Pictures.jpeg(first, 0.85F));
      }

      Files.writeString(about(video, ".txt"), String.format(Locale.ROOT, "%.2f", secs));
   }

   /** The first picture of a video, or null. */
   public static BufferedImage firstPicture(Path video) {
      try {
         return ImageIO.read(about(video, ".jpg").toFile());
      } catch (IOException e) {
         return null;
      }
   }

   /** 0 if it is not known. */
   public static double length(Path video) {
      try {
         return Double.parseDouble(Files.readString(about(video, ".txt")).strip());
      } catch (IOException | RuntimeException e) {
         return 0.0;
      }
   }

   /** Photos only, newest first. */
   public static List<Path> all() {
      return find(".*\\.(png|jpe?g)");
   }

   /** Photos and videos, newest first. */
   public static List<Path> library() {
      return find(".*\\.(png|jpe?g|mp4)");
   }

   private static List<Path> find(String names) {
      return find(Device.get().photoDir(), names);
   }

   // ------------------------------------------------------------ deleted ones and favourites

   /** Deleted photos wait here, as they are, until the player deletes them for good. */
   private static Path bin() {
      return Device.get().dataDir().resolve("deleted_photos");
   }

   /** The deleted ones, newest first. */
   public static List<Path> deleted() {
      return find(bin(), ".*\\.(png|jpe?g|mp4)");
   }

   private static synchronized Path move(Path file, Path dir) throws IOException {
      Files.createDirectories(dir);
      String name = file.getFileName().toString();
      int dot = name.lastIndexOf('.');
      Path to = dir.resolve(name);
      for (int i = 2; Files.exists(to); i++) {
         to = dir.resolve(name.substring(0, dot) + "_" + i + name.substring(dot));
      }

      Files.move(file, to);
      if (video(file) && !to.getFileName().toString().equals(name)) {
         // What is kept about a video goes by its name.
         for (String kind : new String[]{".jpg", ".txt"}) {
            if (Files.exists(about(file, kind))) {
               Files.move(about(file, kind), about(to, kind), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
         }
      }

      return to;
   }

   /** Puts them with the deleted ones. Returns where they are now; what could not be moved is left out. */
   public static List<Path> delete(List<Path> files) {
      return moveAll(files, bin());
   }

   public static List<Path> putBack(List<Path> files) {
      return moveAll(files, Device.get().photoDir());
   }

   private static List<Path> moveAll(List<Path> files, Path dir) {
      List<Path> out = new ArrayList<>();
      for (Path p : files) {
         try {
            out.add(move(p, dir));
         } catch (IOException | RuntimeException e) {
            Comms.LOGGER.warn("OSS Phone: could not move {}", p, e);
         }
      }

      return out;
   }

   /** Deletes the files themselves: only those that were deleted before. */
   public static void destroy(List<Path> files) {
      for (Path p : files) {
         try {
            if (p.getParent().equals(bin())) {
               Files.deleteIfExists(p);
               if (video(p)) {
                  Files.deleteIfExists(about(p, ".jpg"));
                  Files.deleteIfExists(about(p, ".txt"));
               }
            }
         } catch (IOException e) {
            Comms.LOGGER.warn("OSS Phone: could not delete {}", p, e);
         }
      }
   }

   private static java.util.Set<String> loved;

   private static synchronized java.util.Set<String> loved() {
      if (loved == null) {
         loved = new java.util.LinkedHashSet<>();
         try {
            loved.addAll(Files.readAllLines(Device.get().dataDir().resolve("favourite_photos.txt")));
         } catch (IOException e) {
            // None yet.
         }
      }

      return loved;
   }

   public static synchronized boolean favourite(Path p) {
      return loved().contains(p.getFileName().toString());
   }

   public static synchronized void favourite(Path p, boolean on) {
      if (on ? loved().add(p.getFileName().toString()) : loved().remove(p.getFileName().toString())) {
         try {
            Path f = Device.get().dataDir().resolve("favourite_photos.txt");
            Files.createDirectories(f.getParent());
            Files.write(f, loved());
         } catch (IOException e) {
            Comms.LOGGER.warn("OSS Phone: could not save the favourites", e);
         }
      }
   }

   private static List<Path> find(Path dir, String names) {
      List<Found> found = new ArrayList<>();
      try (Stream<Path> s = Files.list(dir)) {
         s.filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).matches(names))
            .forEach(p -> found.add(new Found(p, p.toFile().lastModified())));
      } catch (IOException | RuntimeException e) {
         // No photos yet.
      }

      found.sort((a, b) -> Long.compare(b.at, a.at));
      return found.stream().map(Found::file).toList();
   }

   /** Opens the computer's file picker; {@code done} gets the new photos (any thread), empty if none could be read. */
   public static void bring(Consumer<List<Path>> done) {
      Device.get().pickFiles("Pictures", KINDS, files -> done.accept(add(files)));
   }

   private static List<Path> add(List<Path> files) {
      List<Path> out = new ArrayList<>();
      for (Path f : files) {
         try {
            byte[] data = Files.readAllBytes(f);
            if (Pictures.read(data) == null) {
               BufferedImage other = ImageIO.read(f.toFile());
               if (other == null) {
                  continue;
               }

               data = Pictures.jpeg(other, 0.95F);
            }

            Path p = AirInbox.savePhoto(data, "photo_");
            if (p != null) {
               out.add(p);
            }
         } catch (IOException | RuntimeException | OutOfMemoryError e) {
            Comms.LOGGER.warn("OSS Phone: could not add a picture", e);
         }
      }

      return out;
   }
}
