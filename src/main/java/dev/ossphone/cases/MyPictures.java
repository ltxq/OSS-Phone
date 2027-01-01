package dev.ossphone.cases;

import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;

/**
 * Pictures of the players' own on stickers and beads: small, and named after what is in them, so that one that somebody
 * has already need not be sent again and none can pass for another.
 */
public final class MyPictures {
   /** As a file and on the way to others. */
   public static final int MOST_BYTES = 7000;
   private static final int SIDE = 160;
   private static final int MOST_KEPT = 200;
   private static final int MOST_FOREIGN = 150;
   private static final Map<String, BufferedImage> SEEN = new ConcurrentHashMap<>();
   private static final Map<String, Boolean> MISSING = new ConcurrentHashMap<>();
   /** Those of others, only until the game ends. */
   private static final Map<String, byte[]> FOREIGN = java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<>() {
      @Override
      protected boolean removeEldestEntry(Map.Entry<String, byte[]> eldest) {
         boolean out = this.size() > MOST_FOREIGN;
         if (out) {
            SEEN.remove(eldest.getKey());
         }

         return out;
      }
   });

   private MyPictures() {
   }

   private static Path folder() {
      return net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("ossphone-stickers");
   }

   private static String name(byte[] data) {
      try {
         return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data)).substring(0, 16);
      } catch (java.security.NoSuchAlgorithmException e) {
         throw new IllegalStateException(e);
      }
   }

   /** The picture, or null if this computer does not have it. */
   public static BufferedImage get(String id) {
      BufferedImage has = SEEN.get(id);
      if (has != null || MISSING.containsKey(id)) {
         return has;
      }

      byte[] data = bytes(id);
      BufferedImage p = data == null ? null : read(data);
      if (p == null) {
         if (MISSING.size() > 2000) {
            MISSING.clear();
         }

         MISSING.put(id, true);
         return null;
      }

      SEEN.put(id, p);
      return p;
   }

   /** For the way to others; null if there is none. */
   public static byte[] bytes(String id) {
      byte[] theirs = FOREIGN.get(id);
      if (theirs != null || !id.matches("[0-9a-f]{16}")) {
         return theirs;
      }

      try {
         Path f = folder().resolve(id);
         return Files.isRegularFile(f) && Files.size(f) <= MOST_BYTES ? Files.readAllBytes(f) : null;
      } catch (IOException | RuntimeException e) {
         return null;
      }
   }

   public static boolean has(String id) {
      return get(id) != null;
   }

   /** The player's own, the newest first. */
   public static List<String> mine() {
      try (var s = Files.list(folder())) {
         return s.filter(p -> p.getFileName().toString().matches("[0-9a-f]{16}")).sorted(java.util.Comparator.comparingLong((Path p) -> p.toFile().lastModified()).reversed())
            .limit(MOST_KEPT).map(p -> p.getFileName().toString()).toList();
      } catch (IOException | RuntimeException e) {
         return List.of();
      }
   }

   public static void remove(String id) {
      if (id.matches("[0-9a-f]{16}")) {
         try {
            Files.deleteIfExists(folder().resolve(id));
         } catch (IOException | RuntimeException e) {
            // It stays, then.
         }
      }
   }

   /** One that came from somebody else; false if it is not the one it says it is, or no picture of the right size. */
   public static boolean take(String id, byte[] data) {
      if (data.length > MOST_BYTES || !name(data).equals(id)) {
         return false;
      }

      BufferedImage p = read(data);
      if (p == null) {
         return false;
      }

      FOREIGN.put(id, data);
      SEEN.put(id, p);
      MISSING.remove(id);
      Art.forget("i:" + id);
      return true;
   }

   /** Makes a sticker of any picture file and keeps it; its name, or null if this is no picture. */
   public static String add(Path file) {
      try {
         dev.ossphone.comms.Pictures.Picture known = dev.ossphone.comms.Pictures.read(Files.readAllBytes(file));
         BufferedImage in = known != null ? known.image() : ImageIO.read(file.toFile());
         if (in == null || in.getWidth() < 1 || in.getHeight() < 1) {
            return null;
         }

         byte[] data = pack(in);
         if (data == null) {
            return null;
         }

         String id = name(data);
         Files.createDirectories(folder());
         Files.write(folder().resolve(id), data);
         MISSING.remove(id);
         Art.forget("i:" + id);
         return get(id) == null ? null : id;
      } catch (IOException | RuntimeException | OutOfMemoryError e) {
         return null;
      }
   }

   private static byte[] pack(BufferedImage in) throws IOException {
      int side = SIDE;
      BufferedImage a = small(in, side);
      if (!clear(a)) {
         for (float q = 0.86F; q > 0.2F; q -= 0.12F) {
            byte[] d = jpeg(a, q);
            if (d.length <= MOST_BYTES) {
               return d;
            }
         }
      }

      // Cut out already: that has to stay, so rather fewer colors, and smaller.
      for (; side >= 48; side = side * 4 / 5) {
         a = small(in, side);
         for (int keep : new int[]{0xFF, 0xF0, 0xE0}) {
            byte[] d = png(a, keep);
            if (d.length <= MOST_BYTES) {
               return d;
            }
         }
      }

      return null;
   }

   private static BufferedImage small(BufferedImage in, int side) {
      double k = Math.min(1.0, (double)side / Math.max(in.getWidth(), in.getHeight()));
      BufferedImage a = in;
      // By halves, or fine lines are lost.
      while (true) {
         int w = Math.max(1, (int)Math.round(in.getWidth() * k));
         int h = Math.max(1, (int)Math.round(in.getHeight() * k));
         boolean last = a.getWidth() <= w * 2 && a.getHeight() <= h * 2;
         BufferedImage b = Art.canvas(last ? w : a.getWidth() / 2, last ? h : a.getHeight() / 2);
         Graphics2D g = Art.graphics(b);
         g.drawImage(a, 0, 0, b.getWidth(), b.getHeight(), null);
         g.dispose();
         a = b;
         if (last) {
            return a;
         }
      }
   }

   private static boolean clear(BufferedImage a) {
      int n = 0;
      for (int y = 0; y < a.getHeight(); y++) {
         for (int x = 0; x < a.getWidth(); x++) {
            if (a.getRGB(x, y) >>> 24 < 200) {
               n++;
            }
         }
      }

      return n * 100 > a.getWidth() * a.getHeight();
   }

   private static byte[] jpeg(BufferedImage a, float quality) throws IOException {
      BufferedImage rgb = new BufferedImage(a.getWidth(), a.getHeight(), BufferedImage.TYPE_INT_RGB);
      Graphics2D g = rgb.createGraphics();
      g.setColor(java.awt.Color.WHITE);
      g.fillRect(0, 0, a.getWidth(), a.getHeight());
      g.drawImage(a, 0, 0, null);
      g.dispose();
      ImageWriter w = ImageIO.getImageWritersByFormatName("jpeg").next();
      try {
         ImageWriteParam p = w.getDefaultWriteParam();
         p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
         p.setCompressionQuality(quality);
         ByteArrayOutputStream out = new ByteArrayOutputStream();
         try (var to = ImageIO.createImageOutputStream(out)) {
            w.setOutput(to);
            w.write(null, new IIOImage(rgb, null, null), p);
         }

         return out.toByteArray();
      } finally {
         w.dispose();
      }
   }

   private static byte[] png(BufferedImage a, int keep) throws IOException {
      BufferedImage b = Art.canvas(a.getWidth(), a.getHeight());
      for (int y = 0; y < a.getHeight(); y++) {
         for (int x = 0; x < a.getWidth(); x++) {
            int c = a.getRGB(x, y);
            int alpha = c >>> 24;
            alpha = alpha < 24 ? 0 : alpha > 232 ? 255 : alpha & 0xE0;
            b.setRGB(x, y, alpha == 0 ? 0 : alpha << 24 | c & (keep << 16 | keep << 8 | keep));
         }
      }

      ByteArrayOutputStream out = new ByteArrayOutputStream();
      ImageIO.write(b, "png", out);
      return out.toByteArray();
   }

   /** Looks at the size first: a small file may say that it is huge. */
   private static BufferedImage read(byte[] data) {
      try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(data))) {
         Iterator<ImageReader> it = ImageIO.getImageReaders(in);
         if (!it.hasNext()) {
            return null;
         }

         ImageReader r = it.next();
         try {
            String kind = r.getFormatName().toLowerCase(java.util.Locale.ROOT);
            if (!kind.equals("png") && !kind.equals("jpeg") && !kind.equals("jpg")) {
               return null;
            }

            r.setInput(in, true, true);
            int w = r.getWidth(0);
            int h = r.getHeight(0);
            if (w < 1 || h < 1 || w > SIDE || h > SIDE) {
               return null;
            }

            BufferedImage out = Art.canvas(w, h);
            Graphics2D g = Art.graphics(out);
            g.drawImage(r.read(0), 0, 0, null);
            if (!kind.equals("png")) {
               // A photo gets round corners.
               Path2D.Double p = new Path2D.Double(Path2D.WIND_EVEN_ODD);
               double c = Math.min(w, h) * 0.24;
               p.append(new Rectangle2D.Double(-1, -1, w + 2, h + 2), false);
               p.append(new java.awt.geom.RoundRectangle2D.Double(0, 0, w, h, c, c), false);
               g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
               g.setComposite(AlphaComposite.DstOut);
               g.fill(p);
            }

            g.dispose();
            return out;
         } finally {
            r.dispose();
         }
      } catch (IOException | RuntimeException e) {
         return null;
      }
   }
}
