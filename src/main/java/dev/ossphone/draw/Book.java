package dev.ossphone.draw;

import com.google.gson.Gson;
import dev.ossphone.comms.Pictures;
import dev.ossphone.os.Aside;
import dev.ossphone.os.Device;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The drawings on the disk: one file for each, with all its layers, a small picture beside it, and one of how it was made. */
final class Book {
   static final Logger LOGGER = LoggerFactory.getLogger("ossphone-atelier");
   private static final Gson GSON = new Gson();
   private static final int MAGIC = 0x0A7E11E5;
   private static final long KEEP_DELETED = 30L * 24L * 3600L * 1000L;
   private static final int SMALL = 420;

   private static final class About {
      String name = "";
      int w;
      int h;
      int paper;
      int at;
      List<Layer.Look> layers = new ArrayList<>();
      List<Sheet.Folder> folders = new ArrayList<>();
   }

   /** One drawing in the gallery. */
   static final class Entry {
      final String id;
      String name;
      int w;
      int h;
      long changed;
      BufferedImage small;
      boolean looked;

      Entry(String id, String name, int w, int h) {
         this.id = id;
         this.name = name;
         this.w = w;
         this.h = h;
         this.changed = System.currentTimeMillis();
      }
   }

   /** How a drawing came to be: pictures of it on the way, never too many. */
   static final class Film {
      private static final int MOST = 240;
      final List<byte[]> frames = new ArrayList<>();
      private int every = 1;
      private int since;
      private boolean fresh;

      /** After every step. */
      void step(Sheet s) {
         if (++this.since < this.every) {
            return;
         }

         this.since = 0;
         BufferedImage img = new BufferedImage(Math.max(1, Math.round(s.w * part(s))), Math.max(1, Math.round(s.h * part(s))), BufferedImage.TYPE_INT_RGB);
         Graphics2D g = img.createGraphics();
         g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
         g.drawImage(s.flat(part(s) < 0.7F), 0, 0, img.getWidth(), img.getHeight(), null);
         g.dispose();
         Aside.later(() -> {
            try {
               byte[] data = Pictures.jpeg(img, 0.72F);
               synchronized (this) {
                  this.frames.add(data);
                  this.fresh = true;
                  if (this.frames.size() > MOST) {
                     for (int i = this.frames.size() - 2; i > 0; i -= 2) {
                        this.frames.remove(i);
                     }

                     this.every *= 2;
                  }
               }
            } catch (IOException | RuntimeException e) {
               LOGGER.warn("OSS Phone: no picture of this step", e);
            }

            return null;
         });
      }

      private static float part(Sheet s) {
         return Math.min(1.0F, 480.0F / Math.max(s.w, s.h));
      }

      synchronized List<byte[]> all() {
         return new ArrayList<>(this.frames);
      }
   }

   private final Path dir = Device.get().dataDir().resolve("atelier");

   Path folder() {
      return this.dir;
   }

   private Path file(String id, String kind) {
      return this.dir.resolve(id + kind);
   }

   private Path gone() {
      return this.dir.resolve("deleted");
   }

   // ------------------------------------------------------------ the gallery

   /** Newest first. Reads only the beginnings of the files. */
   List<Entry> list() {
      List<Entry> out = new ArrayList<>();
      for (Path p : in(this.dir)) {
         String name = p.getFileName().toString();
         try (DataInputStream d = new DataInputStream(new BufferedInputStream(Files.newInputStream(p)))) {
            About a = about(d);
            Entry e = new Entry(name.substring(0, name.length() - 5), a.name, a.w, a.h);
            e.changed = Files.getLastModifiedTime(p).toMillis();
            out.add(e);
         } catch (IOException | RuntimeException e) {
            LOGGER.warn("OSS Phone: could not look into the drawing {}", name, e);
         }
      }

      out.sort(Comparator.comparingLong((Entry e) -> e.changed).reversed());
      return out;
   }

   private static List<Path> in(Path dir) {
      if (!Files.isDirectory(dir)) {
         return List.of();
      }

      try (Stream<Path> s = Files.list(dir)) {
         return s.filter(p -> p.getFileName().toString().endsWith(".draw")).toList();
      } catch (IOException e) {
         LOGGER.warn("OSS Phone: could not list the drawings", e);
         return List.of();
      }
   }

   BufferedImage small(String id) {
      try {
         return Files.exists(this.file(id, ".png")) ? javax.imageio.ImageIO.read(this.file(id, ".png").toFile()) : null;
      } catch (IOException | RuntimeException e) {
         return null;
      }
   }

   private static About about(DataInputStream d) throws IOException {
      if (d.readInt() != MAGIC) {
         throw new IOException("not a drawing");
      }

      int n = d.readInt();
      if (n < 2 || n > 4_000_000) {
         throw new IOException("a broken drawing");
      }

      About a = GSON.fromJson(new String(d.readNBytes(n), StandardCharsets.UTF_8), About.class);
      if (a == null || a.layers == null || a.w < 1 || a.h < 1 || a.w > Sheet.MOST_SIDE || a.h > Sheet.MOST_SIDE) {
         throw new IOException("a broken drawing");
      }

      a.name = a.name == null ? "" : a.name;
      return a;
   }

   private void swap(Path dir, Path to, String id) throws IOException {
      Files.createDirectories(to);
      for (String kind : new String[]{".png", ".film", ".draw"}) {
         Path p = dir.resolve(id + kind);
         if (Files.exists(p)) {
            Files.move(p, to.resolve(id + kind), StandardCopyOption.REPLACE_EXISTING);
            if (kind.equals(".draw") && to.equals(this.gone())) {
               // From now on it waits to be gone for good.
               Files.setLastModifiedTime(to.resolve(id + kind), FileTime.fromMillis(System.currentTimeMillis()));
            }
         }
      }
   }

   boolean delete(String id) {
      try {
         this.swap(this.dir, this.gone(), id);
         this.count();
         return true;
      } catch (IOException e) {
         LOGGER.warn("OSS Phone: could not delete a drawing", e);
         return false;
      }
   }

   void putBack(String id) {
      try {
         this.swap(this.gone(), this.dir, id);
         this.count();
      } catch (IOException e) {
         LOGGER.warn("OSS Phone: could not put a drawing back", e);
      }
   }

   /** How many wait to be put back. */
   volatile int deletedKnown;

   private void count() {
      this.deletedKnown = in(this.gone()).size();
   }

   void putAllBack() {
      for (Path p : in(this.gone())) {
         String n = p.getFileName().toString();
         this.putBack(n.substring(0, n.length() - 5));
      }
   }

   /** What was deleted a month ago. */
   void clean() {
      for (Path p : in(this.gone())) {
         try {
            if (System.currentTimeMillis() - Files.getLastModifiedTime(p).toMillis() > KEEP_DELETED) {
               String n = p.getFileName().toString();
               String id = n.substring(0, n.length() - 5);
               for (String kind : new String[]{".png", ".film", ".draw"}) {
                  Files.deleteIfExists(this.gone().resolve(id + kind));
               }
            }
         } catch (IOException e) {
            LOGGER.warn("OSS Phone: could not clear a deleted drawing", e);
         }
      }

      this.count();
   }

   String id() {
      String id = Long.toString(System.currentTimeMillis(), 36);
      while (Files.exists(this.file(id, ".draw"))) {
         id += "a";
      }

      return id;
   }

   /** The id of the new one, or null. */
   String duplicate(Entry e, String name) {
      String id = this.id();
      try {
         for (String kind : new String[]{".png", ".film"}) {
            if (Files.exists(this.file(e.id, kind))) {
               Files.copy(this.file(e.id, kind), this.file(id, kind));
            }
         }

         Files.copy(this.file(e.id, ".draw"), this.file(id, ".draw"));
         this.rename(id, name);
         return id;
      } catch (IOException x) {
         LOGGER.warn("OSS Phone: could not copy a drawing", x);
         return null;
      }
   }

   void rename(String id, String name) {
      Path p = this.file(id, ".draw");
      try {
         FileTime when = Files.getLastModifiedTime(p);
         Path part = this.file(id, ".draw.part");
         try (DataInputStream d = new DataInputStream(new BufferedInputStream(Files.newInputStream(p))); DataOutputStream o = out(part)) {
            About a = about(d);
            a.name = name;
            head(o, a);
            d.transferTo(o);
         }

         Files.move(part, p, StandardCopyOption.REPLACE_EXISTING);
         Files.setLastModifiedTime(p, when);
      } catch (IOException | RuntimeException e) {
         LOGGER.warn("OSS Phone: could not rename a drawing", e);
      }
   }

   private static DataOutputStream out(Path p) throws IOException {
      Files.createDirectories(p.getParent());
      return new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(p), 1 << 16));
   }

   private static void head(DataOutputStream o, About a) throws IOException {
      byte[] text = GSON.toJson(a).getBytes(StandardCharsets.UTF_8);
      o.writeInt(MAGIC);
      o.writeInt(text.length);
      o.write(text);
   }

   // ------------------------------------------------------------ one drawing

   Sheet load(String id) throws IOException {
      try (DataInputStream d = new DataInputStream(new BufferedInputStream(Files.newInputStream(this.file(id, ".draw")), 1 << 16))) {
         About a = about(d);
         if ((long)a.w * a.h > Sheet.MOST_PIXELS + 100_000L) {
            throw new IOException("too large");
         }

         Sheet s = new Sheet(a.w, a.h, a.paper);
         byte[] raw = new byte[a.w * 4];
         for (Layer.Look look : a.layers) {
            Layer l = new Layer(a.w, a.h, "");
            if (look != null) {
               look.name = look.name == null ? "" : look.name;
               look.mode = look.mode == null ? Blend.Mode.NORMAL : look.mode;
               look.opacity = Math.max(0, Math.min(100, look.opacity));
               look.words = look.words != null && look.words.fine() ? look.words : null;
               look.curve = look.curve != null && look.curve.fine() ? look.curve : null;
               look.adjust = look.adjust != null && look.adjust.fine() ? look.adjust : null;
               look.label = Math.max(0, Math.min(7, look.label));
               if (look.style != null) {
                  look.style.tidy();
               }

               l.look = look;
            }

            read(d, l, raw);
            if (l.look.masked) {
               l.look.mask = new Layer(a.w, a.h, "");
               read(d, l.look.mask, raw);
            }

            s.layers.add(l);
         }

         if (a.folders != null) {
            a.folders.stream().filter(f -> f != null && f.id > 0).forEach(f -> {
               f.name = f.name == null ? "" : f.name;
               f.opacity = Math.max(0, Math.min(100, f.opacity));
               s.folders.add(f);
            });
         }

         s.tidy();

         if (s.layers.isEmpty()) {
            s.layers.add(new Layer(a.w, a.h, "1"));
         }

         s.at = Math.max(0, Math.min(s.layers.size() - 1, a.at));
         s.redraw();
         return s;
      }
   }

   private static void read(DataInputStream d, Layer l, byte[] raw) throws IOException {
      int n = d.readInt();
      byte[] packed = n < 0 || n > l.w * l.h * 4 + 100_000 ? null : d.readNBytes(n);
      if (packed == null || packed.length != n) {
         throw new IOException("a broken drawing");
      }

      unpack(packed, l, raw);
      l.packed = packed;
      l.packedRev = l.rev;
      // Only what is drawn on it stays in memory.
      l.rest();
   }

   Film film(String id) {
      Film f = new Film();
      Path p = this.file(id, ".film");
      if (Files.exists(p)) {
         try (DataInputStream d = new DataInputStream(new BufferedInputStream(Files.newInputStream(p)))) {
            f.every = Math.max(1, d.readInt());
            int n = Math.min(1000, d.readInt());
            for (int i = 0; i < n; i++) {
               int size = d.readInt();
               if (size < 1 || size > 4_000_000) {
                  break;
               }

               f.frames.add(d.readNBytes(size));
            }
         } catch (IOException | RuntimeException e) {
            LOGGER.warn("OSS Phone: could not read how a drawing was made", e);
         }
      }

      return f;
   }

   /** As if the whole layer were there, with nothing around what it holds. */
   private static byte[] pack(Layer.Held b, int w, int h) {
      Deflater z = new Deflater(2);
      ByteArrayOutputStream out = new ByteArrayOutputStream(1 << 14);
      byte[] raw = new byte[w * 4];
      byte[] buf = new byte[1 << 15];
      try {
         for (int y = 0; y < h; y++) {
            java.util.Arrays.fill(raw, (byte)0);
            if (y >= b.y() && y < b.y() + b.h()) {
               for (int i = 0, at = b.x() * 4, from = (y - b.y()) * b.w(); i < b.w(); i++, at += 4) {
                  int c = b.px()[from + i];
                  raw[at] = (byte)(c >>> 24);
                  raw[at + 1] = (byte)(c >> 16);
                  raw[at + 2] = (byte)(c >> 8);
                  raw[at + 3] = (byte)c;
               }
            }

            z.setInput(raw);
            while (!z.needsInput()) {
               out.write(buf, 0, z.deflate(buf));
            }
         }

         z.finish();
         while (!z.finished()) {
            out.write(buf, 0, z.deflate(buf));
         }
      } finally {
         z.end();
      }

      return out.toByteArray();
   }

   private static void unpack(byte[] packed, Layer l, byte[] raw) throws IOException {
      Inflater z = new Inflater();
      z.setInput(packed);
      try {
         int[] px = l.px();
         for (int y = 0; y < l.h; y++) {
            int got = 0;
            while (got < raw.length) {
               int n = z.inflate(raw, got, raw.length - got);
               if (n <= 0 && (z.finished() || z.needsInput())) {
                  throw new IOException("a broken layer");
               }

               got += n;
            }

            for (int x = 0; x < l.w; x++) {
               px[y * l.w + x] = (raw[x * 4] & 255) << 24 | (raw[x * 4 + 1] & 255) << 16 | (raw[x * 4 + 2] & 255) << 8 | raw[x * 4 + 3] & 255;
            }
         }
      } catch (DataFormatException e) {
         throw new IOException(e);
      } finally {
         z.end();
      }
   }

   /** Takes what is there now and writes it in the background; {@code done} is called there, with false if it went wrong. */
   void save(Entry e, Sheet s, Film film, java.util.function.Consumer<Boolean> done) {
      About a = new About();
      a.name = e.name;
      a.w = s.w;
      a.h = s.h;
      a.paper = s.paper;
      a.at = s.at;
      s.folders.forEach(f -> a.folders.add(f.copy()));
      // Each layer, and behind it its mask.
      List<Layer> layers = new ArrayList<>();
      for (Layer l : s.layers) {
         a.layers.add(l.look.copy());
         layers.add(l);
         if (l.look.mask != null) {
            layers.add(l.look.mask);
         }
      }

      List<Layer.Held> copies = new ArrayList<>();
      List<Integer> revs = new ArrayList<>();
      for (Layer l : layers) {
         // Its pixels may change while they are packed.
         copies.add(l.packed != null && l.packedRev == l.rev ? null : l.snap());
         revs.add(l.rev);
      }

      BufferedImage small = preview(s);
      e.small = small;
      e.w = s.w;
      e.h = s.h;
      e.changed = System.currentTimeMillis();
      Aside.later(() -> {
         boolean ok = false;
         try {
            Path part = this.file(e.id, ".draw.part");
            try (DataOutputStream o = out(part)) {
               head(o, a);
               for (int i = 0; i < layers.size(); i++) {
                  Layer l = layers.get(i);
                  byte[] packed = copies.get(i) == null ? l.packed : pack(copies.set(i, null), l.w, l.h);
                  l.packed = packed;
                  l.packedRev = revs.get(i);
                  o.writeInt(packed.length);
                  o.write(packed);
               }
            }

            Files.move(part, this.file(e.id, ".draw"), StandardCopyOption.REPLACE_EXISTING);
            ByteArrayOutputStream png = new ByteArrayOutputStream();
            javax.imageio.ImageIO.write(small, "png", png);
            Files.write(this.file(e.id, ".png"), png.toByteArray());
            this.save(e.id, film);
            ok = true;
         } catch (IOException | RuntimeException | OutOfMemoryError x) {
            LOGGER.warn("OSS Phone: could not save a drawing", x);
         }

         done.accept(ok);
         return null;
      });
   }

   private void save(String id, Film film) throws IOException {
      List<byte[]> all;
      int every;
      synchronized (film) {
         if (!film.fresh) {
            return;
         }

         film.fresh = false;
         all = new ArrayList<>(film.frames);
         every = film.every;
      }

      Path part = this.file(id, ".film.part");
      try (DataOutputStream o = out(part)) {
         o.writeInt(every);
         o.writeInt(all.size());
         for (byte[] f : all) {
            o.writeInt(f.length);
            o.write(f);
         }
      }

      Files.move(part, this.file(id, ".film"), StandardCopyOption.REPLACE_EXISTING);
   }

   private static BufferedImage preview(Sheet s) {
      float k = Math.min(1.0F, (float)SMALL / Math.max(s.w, s.h));
      BufferedImage img = new BufferedImage(Math.max(1, Math.round(s.w * k)), Math.max(1, Math.round(s.h * k)), BufferedImage.TYPE_INT_RGB);
      Graphics2D g = img.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, k >= 1.0F ? RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR : RenderingHints.VALUE_INTERPOLATION_BICUBIC);
      g.drawImage(s.flat(k < 0.7F), 0, 0, img.getWidth(), img.getHeight(), null);
      g.dispose();
      return img;
   }

   static BufferedImage picture(byte[] data) {
      try {
         return javax.imageio.ImageIO.read(new ByteArrayInputStream(data));
      } catch (IOException | RuntimeException e) {
         return null;
      }
   }
}
