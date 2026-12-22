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
      List<Found> found = new ArrayList<>();
      try (Stream<Path> s = Files.list(Device.get().photoDir())) {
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
