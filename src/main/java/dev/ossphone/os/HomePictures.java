package dev.ossphone.os;

import dev.ossphone.comms.Pictures;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;

/**
 * Pictures on the home screen. The player's own are copied into a folder of the mod and never leave the computer. They
 * are read and drawn on a thread of their own: until one is there, {@link #get} says null and later {@link #made} changes.
 * Names: "u..." the player's, "k..." wallpapers that a theme goes back to, "s0" to "s3" views of the golf courses, "c0"
 * to "c2" the painted wallpapers.
 */
final class HomePictures {
   private static final int SIDE = 1100;
   /** So many pictures stay in memory; each has up to five megabytes. */
   private static final int KEPT = 10;
   private static final int SMALL_KEPT = 140;
   /** So many of the player's own that nothing uses any more are kept to choose from. */
   private static final int SPARE = 12;
   static final List<String> OURS = List.of("s0", "s1", "s2", "s3", "c0", "c1", "c2");
   private static final Map<String, BufferedImage> FULL = kept(KEPT);
   private static final Map<String, BufferedImage> SMALL = kept(SMALL_KEPT);
   private static final Set<String> COMING = ConcurrentHashMap.newKeySet();
   private static final Set<String> MISSING = ConcurrentHashMap.newKeySet();
   private static final ExecutorService READER = pool("OSS Phone pictures");
   /** Drawing a view takes a second or two; nothing else has to wait for that. */
   private static final ExecutorService PAINTER = pool("OSS Phone views");
   private static volatile int made;
   private static volatile List<String> mine;

   private HomePictures() {
   }

   private static ExecutorService pool(String name) {
      ThreadPoolExecutor p = new ThreadPoolExecutor(1, 1, 20L, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), job -> {
         Thread t = new Thread(job, name);
         t.setDaemon(true);
         t.setPriority(Thread.MIN_PRIORITY + 1);
         return t;
      });
      p.allowCoreThreadTimeOut(true);
      return p;
   }

   private static Map<String, BufferedImage> kept(int most) {
      return java.util.Collections.synchronizedMap(new LinkedHashMap<>(32, 0.75F, true) {
         @Override
         protected boolean removeEldestEntry(Map.Entry<String, BufferedImage> eldest) {
            return this.size() > most;
         }
      });
   }

   private static Path folder() {
      return net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("ossphone-home");
   }

   static boolean named(String id) {
      return id.matches("u[0-9a-f]{16}|k[0-9]{1,20}|s[0-3]|c[0-2]");
   }

   /** Changes when a picture is ready to be shown. */
   static int made() {
      return made;
   }

   /** Null while it is being read, or if it is not there any more. */
   static BufferedImage get(String id) {
      BufferedImage has = FULL.get(id);
      if (has == null && !MISSING.contains(id) && COMING.add(id)) {
         (id.charAt(0) == 's' ? PAINTER : READER).execute(() -> {
            BufferedImage p = null;
            try {
               p = read(id);
            } catch (IOException | RuntimeException | LinkageError | OutOfMemoryError e) {
               dev.ossphone.OssPhone.LOGGER.warn("OSS Phone: no picture {}", id, e);
            }

            if (p == null) {
               MISSING.add(id);
            } else {
               FULL.put(id, p);
            }

            COMING.remove(id);
            made++;
         });
      }

      return has;
   }

   static boolean missing(String id) {
      return MISSING.contains(id);
   }

   private static BufferedImage read(String id) throws IOException {
      if (id.charAt(0) == 'c') {
         return Wallpapers.make(id.charAt(1) - '0', PhoneOS.W, PhoneOS.H);
      }

      Path f = folder().resolve(id);
      if (Files.isRegularFile(f)) {
         BufferedImage p = ImageIO.read(f.toFile());
         if (p != null) {
            return ready(p);
         }
      }

      if (id.charAt(0) == 's') {
         BufferedImage p = dev.ossphone.sport.Scenery.make(id.charAt(1) - '0');
         if (p != null) {
            write(id, Pictures.jpeg(p, 0.9F));
         }

         return p;
      }

      return null;
   }

   /** In a kind of picture that is drawn fast. */
   private static BufferedImage ready(BufferedImage p) {
      return p.getColorModel().hasAlpha() ? fit(p, p.getWidth(), p.getHeight(), BufferedImage.TYPE_INT_ARGB_PRE) : p.getType() == BufferedImage.TYPE_INT_RGB ? p : fit(p, p.getWidth(), p.getHeight(), BufferedImage.TYPE_INT_RGB);
   }

   private static void write(String id, byte[] data) throws IOException {
      Files.createDirectories(folder());
      Path next = folder().resolve(id + ".new");
      Files.write(next, data);
      Files.move(next, folder().resolve(id), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
   }

   private static BufferedImage fit(BufferedImage in, int w, int h, int type) {
      BufferedImage out = new BufferedImage(w, h, type);
      Graphics2D g = out.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      g.drawImage(in, 0, 0, w, h, null);
      g.dispose();
      return out;
   }

   /** So wide and high at most, by halves so that no fine line is lost. */
   private static BufferedImage shrink(BufferedImage in, int side) {
      double k = Math.min(1.0, (double)side / Math.max(in.getWidth(), in.getHeight()));
      int w = Math.max(1, (int)Math.round(in.getWidth() * k));
      int h = Math.max(1, (int)Math.round(in.getHeight() * k));
      int type = in.getColorModel().hasAlpha() ? BufferedImage.TYPE_INT_ARGB_PRE : BufferedImage.TYPE_INT_RGB;
      BufferedImage a = in;
      while (a.getWidth() > w * 2 && a.getHeight() > h * 2) {
         a = fit(a, a.getWidth() / 2, a.getHeight() / 2, type);
      }

      return fit(a, w, h, type);
   }

   // ------------------------------------------------------------ the player's own

   /** Not on the drawing thread. Any picture file, as it is; null if it is none. */
   static BufferedImage open(Path file) {
      try {
         byte[] data = Files.readAllBytes(file);
         Pictures.Picture known = Pictures.read(data);
         if (known != null) {
            return known.image();
         }

         // What the phone refused for its size is not tried in another way.
         String n = file.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
         return n.endsWith(".bmp") || n.endsWith(".gif") ? ImageIO.read(new java.io.ByteArrayInputStream(data)) : null;
      } catch (IOException | RuntimeException | OutOfMemoryError e) {
         return null;
      }
   }

   private static boolean clear(BufferedImage p) {
      if (!p.getColorModel().hasAlpha()) {
         return false;
      }

      for (int y = 0; y < p.getHeight(); y += 3) {
         for (int x = 0; x < p.getWidth(); x += 3) {
            if (p.getRGB(x, y) >>> 24 < 250) {
               return true;
            }
         }
      }

      return false;
   }

   /** Not on the drawing thread. Keeps a copy that is as large as it needs to be; its name, or null. */
   static String add(BufferedImage in) {
      try {
         BufferedImage p = shrink(in, SIDE);
         byte[] data;
         if (clear(p)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(fit(p, p.getWidth(), p.getHeight(), BufferedImage.TYPE_INT_ARGB), "png", out);
            data = out.toByteArray();
         } else {
            p = fit(p, p.getWidth(), p.getHeight(), BufferedImage.TYPE_INT_RGB);
            data = Pictures.jpeg(p, 0.88F);
         }

         String id = "u" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data)).substring(0, 16);
         write(id, data);
         MISSING.remove(id);
         FULL.put(id, p);
         mine = null;
         made++;
         return id;
      } catch (IOException | java.security.NoSuchAlgorithmException | RuntimeException | LinkageError | OutOfMemoryError e) {
         dev.ossphone.OssPhone.LOGGER.warn("OSS Phone: could not keep a picture", e);
         return null;
      }
   }

   /** Keeps a wallpaper that is about to be replaced. */
   static void keepWall(String id, Path from) {
      if (!Files.exists(folder().resolve(id))) {
         try {
            Files.createDirectories(folder());
            Path next = folder().resolve(id + ".new");
            Files.copy(from, next, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            Files.move(next, folder().resolve(id), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            MISSING.remove(id);
         } catch (IOException | RuntimeException e) {
            dev.ossphone.OssPhone.LOGGER.warn("OSS Phone: could not keep the wallpaper", e);
         }
      }
   }

   static boolean hasFile(String id) {
      return Files.isRegularFile(folder().resolve(id));
   }

   /** Not on the drawing thread. */
   static BufferedImage whole(String id) throws IOException {
      return read(id);
   }

   private static List<Path> files() {
      try (var s = Files.list(folder())) {
         return new ArrayList<>(s.filter(p -> p.getFileName().toString().matches("[uk][0-9a-f]+")).sorted(Comparator.comparingLong((Path p) -> p.toFile().lastModified()).reversed()).toList());
      } catch (IOException | RuntimeException | LinkageError e) {
         return List.of();
      }
   }

   /** The player's own, the newest first. */
   static List<String> mine() {
      List<String> m = mine;
      if (m == null) {
         mine = m = files().stream().map(p -> p.getFileName().toString()).filter(n -> n.charAt(0) == 'u').limit(24).toList();
      }

      return m;
   }

   /** At the start: old pictures that nothing shows any more go. */
   static void forget(Set<String> used) {
      READER.execute(() -> {
         int spare = 0;
         for (Path p : files()) {
            String n = p.getFileName().toString();
            if (!used.contains(n) && (n.charAt(0) == 'k' || ++spare > SPARE)) {
               try {
                  Files.deleteIfExists(p);
               } catch (IOException e) {
                  // The next time.
               }
            }
         }

         mine = null;
      });
   }

   // ------------------------------------------------------------ small ones to choose from

   /** Fills w x h; null while it is being made. */
   static BufferedImage small(String id, int w, int h) {
      String key = id + "/" + w + "x" + h;
      BufferedImage has = SMALL.get(key);
      if (has == null) {
         BufferedImage from = get(id);
         if (from != null) {
            has = cover(from, w, h);
            SMALL.put(key, has);
         }
      }

      return has;
   }

   /** The same of any photo. */
   static BufferedImage small(Path file, int w, int h) {
      String key = file + "/" + w + "x" + h;
      BufferedImage has = SMALL.get(key);
      if (has == null && !MISSING.contains(key) && COMING.add(key)) {
         READER.execute(() -> {
            BufferedImage p = open(file);
            if (p == null) {
               MISSING.add(key);
            } else {
               SMALL.put(key, cover(p, w, h));
            }

            COMING.remove(key);
            made++;
         });
      }

      return has;
   }

   private static BufferedImage cover(BufferedImage in, int w, int h) {
      double k = Math.max((double)w / in.getWidth(), (double)h / in.getHeight());
      BufferedImage a = shrink(in, (int)Math.ceil(Math.max(in.getWidth() * k, in.getHeight() * k)));
      BufferedImage out = new BufferedImage(w, h, a.getType());
      Graphics2D g = out.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      double s = Math.max((double)w / a.getWidth(), (double)h / a.getHeight());
      int pw = (int)Math.ceil(a.getWidth() * s);
      int ph = (int)Math.ceil(a.getHeight() * s);
      g.drawImage(a, (w - pw) / 2, (h - ph) / 2, pw, ph, null);
      g.dispose();
      return out;
   }

   // ------------------------------------------------------------ the chosen part of one

   /** Where the picture lies so that it covers w x h: x, y, width, height. */
   static double[] lay(BufferedImage p, HomeLayout.Pic part, double w, double h) {
      double k = Math.max(w / p.getWidth(), h / p.getHeight()) * part.z;
      double pw = p.getWidth() * k;
      double ph = p.getHeight() * k;
      return new double[]{Math.max(w - pw, Math.min(0.0, w * 0.5 - part.cx * pw)), Math.max(h - ph, Math.min(0.0, h * 0.5 - part.cy * ph)), pw, ph};
   }

   /** Draws it over w x h from (0, 0). False while it is not there. */
   static boolean draw(Graphics2D g, HomeLayout.Pic part, double w, double h) {
      BufferedImage p = get(part.img);
      if (p == null) {
         return false;
      }

      double[] at = lay(p, part, w, h);
      double k = at[2] / p.getWidth() * Math.hypot(g.getTransform().getScaleX(), g.getTransform().getShearY());
      // Much smaller than it is: by halves first, or it flickers.
      if (k < 0.5) {
         p = shrink(p, (int)Math.ceil(Math.max(p.getWidth(), p.getHeight()) * k));
      }

      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
      java.awt.geom.AffineTransform t = java.awt.geom.AffineTransform.getTranslateInstance(at[0], at[1]);
      t.scale(at[2] / p.getWidth(), at[3] / p.getHeight());
      g.drawImage(p, t, null);
      return true;
   }
}
