package dev.ossphone.maps;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * The ground the player has already seen, one byte of map color per block, kept in files of 512 x 512 blocks:
 * {@code maps/<world>/<dimension>/r.<x>.<z>.map}. Files are read and written on a thread of their own; asking for
 * ground that is not read yet gives "unknown" and the {@link #revision} goes up when it is there.
 */
public final class Atlas {
   public static final int SIZE = 512;
   private static final int BITS = 9;
   /** Regions in memory: a quarter megabyte each. The map at its widest shows 24. */
   private static final int KEEP = 40;
   private static final long SAVE_MS = 15_000L;

   private static final class Region {
      final int x;
      final int z;
      final byte[] cells = new byte[SIZE * SIZE];
      boolean ready;
      boolean dirty;

      Region(int x, int z) {
         this.x = x;
         this.z = z;
      }
   }

   private final Path root;
   private final ExecutorService files = Executors.newSingleThreadExecutor(r -> {
      Thread t = new Thread(r, "ossphone-maps");
      t.setDaemon(true);
      return t;
   });
   private final Map<Long, Region> regions = new LinkedHashMap<>(64, 0.75F, true);
   private final AtomicInteger revision = new AtomicInteger();
   private Path dir;
   private long savedAt = System.currentTimeMillis();

   public Atlas(Path root) {
      this.root = root;
   }

   /** A name that is safe as a folder: other characters become "_", and long names are cut. */
   public static String folder(String name) {
      StringBuilder b = new StringBuilder();
      for (char c : name.toLowerCase(java.util.Locale.ROOT).toCharArray()) {
         b.append(c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '-' || c == '.' && !b.isEmpty() ? c : '_');
      }

      String s = b.length() > 60 ? b.substring(0, 60) : b.toString();
      // Two different names must not end up in one folder.
      return s + "-" + Integer.toHexString(name.hashCode());
   }

   /** Where the player is now; null for nowhere. What was open is saved first. */
   public synchronized void open(String world, String dimension) {
      Path next = world == null ? null : this.root.resolve(folder(world)).resolve(folder(dimension));
      if (!java.util.Objects.equals(next, this.dir)) {
         this.save();
         this.regions.clear();
         this.dir = next;
         this.revision.incrementAndGet();
      }
   }

   public int revision() {
      return this.revision.get();
   }

   private static long key(int rx, int rz) {
      return (long)rx << 32 | rz & 0xFFFFFFFFL;
   }

   private Region region(int rx, int rz) {
      Region r = this.regions.get(key(rx, rz));
      if (r == null) {
         r = new Region(rx, rz);
         this.regions.put(key(rx, rz), r);
         Region wanted = r;
         Path file = this.file(this.dir, r);
         this.files.execute(() -> this.read(wanted, file));
         this.trim();
      }

      return r;
   }

   private Path file(Path dir, Region r) {
      return dir.resolve("r." + r.x + "." + r.z + ".map");
   }

   /** Lets go of the regions not used for longest; ones with news are written first. */
   private void trim() {
      Iterator<Region> it = this.regions.values().iterator();
      int extra = this.regions.size() - KEEP;
      while (extra > 0 && it.hasNext()) {
         Region r = it.next();
         if (r.ready) {
            if (r.dirty) {
               this.write(r);
            }

            it.remove();
            extra--;
         }
      }
   }

   private void read(Region r, Path file) {
      byte[] saved = null;
      if (Files.exists(file)) {
         try (InputStream in = new GZIPInputStream(Files.newInputStream(file))) {
            saved = in.readNBytes(SIZE * SIZE);
         } catch (IOException | RuntimeException e) {
            // A damaged file: the ground is drawn again as the player walks.
            saved = null;
         }
      }

      synchronized (this) {
         if (saved != null) {
            for (int i = 0; i < saved.length; i++) {
               // What was seen while the file was being read is newer.
               if (r.cells[i] == 0) {
                  r.cells[i] = saved[i];
               }
            }
         }

         r.ready = true;
      }

      this.revision.incrementAndGet();
   }

   /** Remembers a chunk: 256 map colors, row by row. 0 leaves what was there. */
   public synchronized void put(int chunkX, int chunkZ, byte[] colors) {
      if (this.dir == null) {
         return;
      }

      Region r = this.region(chunkX >> 5, chunkZ >> 5);
      int at = (chunkZ & 31) * 16 * SIZE + (chunkX & 31) * 16;
      for (int z = 0; z < 16; z++) {
         for (int x = 0; x < 16; x++) {
            byte c = colors[z * 16 + x];
            int i = at + z * SIZE + x;
            if (c != 0 && r.cells[i] != c) {
               r.cells[i] = c;
               r.dirty = true;
            }
         }
      }
   }

   /** Fills the cells that are still 0 with remembered ground. {@code palette} turns a map color into ARGB. */
   public synchronized void fill(int[] out, int cx, int cz, int cols, int rows, int scale, int[] palette) {
      if (this.dir == null) {
         return;
      }

      Region r = null;
      for (int row = 0; row < rows; row++) {
         int z = cz + (row - rows / 2) * scale;
         for (int col = 0; col < cols; col++) {
            int i = row * cols + col;
            if (out[i] == 0) {
               int x = cx + (col - cols / 2) * scale;
               if (r == null || r.x != x >> BITS || r.z != z >> BITS) {
                  r = this.region(x >> BITS, z >> BITS);
               }

               out[i] = palette[r.cells[(z & SIZE - 1) * SIZE + (x & SIZE - 1)] & 0xFF];
            }
         }
      }
   }

   /** Call now and then: writes what is new every 15 seconds. */
   public synchronized void tick() {
      if (System.currentTimeMillis() - this.savedAt > SAVE_MS) {
         this.save();
      }
   }

   public synchronized void save() {
      this.savedAt = System.currentTimeMillis();
      for (Region r : this.regions.values()) {
         if (r.dirty && r.ready) {
            this.write(r);
         }
      }
   }

   private void write(Region r) {
      r.dirty = false;
      byte[] copy = r.cells.clone();
      Path file = this.file(this.dir, r);
      this.files.execute(() -> {
         try {
            Files.createDirectories(file.getParent());
            Path part = file.resolveSibling(file.getFileName() + ".part");
            try (OutputStream out = new GZIPOutputStream(Files.newOutputStream(part))) {
               out.write(copy);
            }

            Files.move(part, file, StandardCopyOption.REPLACE_EXISTING);
         } catch (IOException e) {
            dev.ossphone.OssPhone.LOGGER.warn("OSS Phone: could not save the map", e);
         }
      });
   }

   /** Saves and waits a moment for the files: when the game closes. */
   public void close() {
      synchronized (this) {
         // Regions still being read hold news too; the reads are ahead in the queue.
         List<Region> late = new ArrayList<>();
         for (Region r : this.regions.values()) {
            if (r.dirty && !r.ready) {
               late.add(r);
            }
         }

         this.save();
         Path at = this.dir;
         if (at != null && !late.isEmpty()) {
            this.files.execute(() -> {
               synchronized (this) {
                  if (at.equals(this.dir)) {
                     this.save();
                  }
               }
            });
         }
      }

      this.flush();
      this.files.shutdown();
   }

   /** Waits until everything asked for so far is read and written. */
   public void flush() {
      try {
         this.files.submit(() -> {
         }).get(5, TimeUnit.SECONDS);
         this.files.submit(() -> {
         }).get(5, TimeUnit.SECONDS);
      } catch (InterruptedException e) {
         Thread.currentThread().interrupt();
      } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException | java.util.concurrent.RejectedExecutionException e) {
         dev.ossphone.OssPhone.LOGGER.warn("OSS Phone: the map took too long to save");
      }
   }

   /** Size on disk of this world's remembered map, in bytes. */
   public long bytes() {
      Path at;
      synchronized (this) {
         at = this.dir;
      }

      if (at == null || !Files.isDirectory(at.getParent())) {
         return 0L;
      }

      try (Stream<Path> s = Files.walk(at.getParent())) {
         return s.filter(p -> p.toString().endsWith(".map")).mapToLong(p -> p.toFile().length()).sum();
      } catch (IOException | RuntimeException e) {
         return 0L;
      }
   }

   /** Forgets the map of this world, in every dimension. */
   public synchronized void forget() {
      if (this.dir == null) {
         return;
      }

      Path world = this.dir.getParent();
      this.regions.clear();
      this.files.execute(() -> {
         if (Files.isDirectory(world)) {
            try (Stream<Path> s = Files.walk(world)) {
               for (Path p : s.filter(p -> p.toString().endsWith(".map")).toList()) {
                  Files.deleteIfExists(p);
               }
            } catch (IOException e) {
               dev.ossphone.OssPhone.LOGGER.warn("OSS Phone: could not clear the map", e);
            }
         }

         this.revision.incrementAndGet();
      });
   }
}
