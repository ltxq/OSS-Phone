package dev.ossphone.youtube;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import dev.ossphone.os.Device;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.imageio.ImageIO;

/** Videos put aside in MeTube, on this computer only: no account is needed. The newest first. */
public final class WatchLater {
   public record Video(String id, String title, boolean small) {
      public String link() {
         return "https://youtu.be/" + this.id;
      }
   }

   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
   private static final int W = 192;
   private static final int H = 108;
   private static final int MOST = 300;
   private static List<Video> list;
   private static final Map<String, BufferedImage> PICTURES = new ConcurrentHashMap<>();
   private static final BufferedImage NONE = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);

   private WatchLater() {
   }

   private static Path dir() {
      return Device.get().dataDir().resolve("metube_later");
   }

   private static Path picture(String id) {
      return dir().resolve(id + ".jpg");
   }

   public static synchronized List<Video> all() {
      if (list == null) {
         list = List.of();
         try {
            Path f = dir().resolve("list.json");
            if (Files.exists(f)) {
               List<Video> read = GSON.fromJson(Files.readString(f), new TypeToken<List<Video>>() {
               }.getType());
               if (read != null) {
                  // The id becomes part of an address and of a file's name.
                  list = read.stream().filter(v -> v != null && v.title() != null && v.id() != null && v.id().matches("[A-Za-z0-9_-]{1,20}")).toList();
               }
            }
         } catch (IOException | RuntimeException e) {
            // None, then.
         }
      }

      return list;
   }

   public static boolean has(String id) {
      return all().stream().anyMatch(v -> v.id().equals(id));
   }

   /** {@code frame}: what the video shows now, or null. */
   public static synchronized void add(Video v, BufferedImage frame) {
      if (v.id().isEmpty() || has(v.id())) {
         return;
      }

      List<Video> next = new ArrayList<>(all());
      next.add(0, v);
      list = List.copyOf(next.size() > MOST ? next.subList(0, MOST) : next);
      save();
      PICTURES.remove(v.id());
      if (frame != null) {
         BufferedImage small = small(frame);
         PICTURES.put(v.id(), small);
         try {
            ImageIO.write(small, "jpg", picture(v.id()).toFile());
         } catch (IOException e) {
            // Without one the next time.
         }
      }
   }

   /** The way back is in what it returns. Its picture (a few KB) stays, for that. */
   public static synchronized Runnable remove(Video v) {
      int at = all().indexOf(v);
      list = all().stream().filter(o -> !o.equals(v)).toList();
      save();
      return () -> {
         synchronized (WatchLater.class) {
            if (at >= 0 && !has(v.id())) {
               List<Video> next = new ArrayList<>(all());
               next.add(Math.min(at, next.size()), v);
               list = List.copyOf(next);
               save();
            }
         }
      };
   }

   /** Null while it is read, or if there is none. */
   public static BufferedImage pictureOf(Video v) {
      BufferedImage b = PICTURES.get(v.id());
      if (b == null) {
         PICTURES.put(v.id(), NONE);
         Thread.ofVirtual().start(() -> {
            try {
               BufferedImage read = Files.exists(picture(v.id())) ? ImageIO.read(picture(v.id()).toFile()) : null;
               if (read != null) {
                  PICTURES.put(v.id(), read);
               }
            } catch (IOException | RuntimeException e) {
               // None, then.
            }
         });
      }

      return b == NONE ? null : b;
   }

   private static BufferedImage small(BufferedImage from) {
      BufferedImage to = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = to.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
      double k = Math.max(W / (double)from.getWidth(), H / (double)from.getHeight());
      int w = (int)Math.ceil(from.getWidth() * k);
      int h = (int)Math.ceil(from.getHeight() * k);
      g.drawImage(from, (W - w) / 2, (H - h) / 2, w, h, null);
      g.dispose();
      return to;
   }

   private static void save() {
      try {
         Files.createDirectories(dir());
         Files.writeString(dir().resolve("list.json"), GSON.toJson(list));
      } catch (IOException | RuntimeException e) {
         // Kept until the game ends, then.
      }
   }
}
