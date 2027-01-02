package dev.ossphone.maps;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The ground as the map shows it, kept in squares of {@link #SIZE} cells that always lie at the same places of the world. They are
 * read on a thread of their own, because reading a whole window of ground takes far longer than one picture may; the painter only
 * puts together what there is. Where a square is missing, one of another scale stands in.
 */
public final class GroundView {
   public static final int SIZE = 64;
   private static final int[] SCALES = {1, 2, 4, 8};
   /** 16 kilobytes each. */
   private static final int KEEP = 640;
   /** Around the player things change; elsewhere seldom. */
   private static final long NEAR_MS = 2000L;
   private static final long FAR_MS = 15_000L;

   /** Reads a square: cells row by row, 0 where nothing is known. The middle of it is at {@code cx}, {@code cz}. */
   public interface Source {
      int[] read(int cx, int cz, int cols, int rows, int scale);

      /** False while some of this ground still comes from the disk. */
      boolean ready(int cx, int cz, int cols, int rows, int scale);
   }

   private record Key(int scale, int x, int z) {
      int middleX() {
         return (this.x * SIZE + SIZE / 2) * this.scale;
      }

      int middleZ() {
         return (this.z * SIZE + SIZE / 2) * this.scale;
      }
   }

   private static final class Square {
      int[] cells;
      /** Some of it was not there yet. */
      boolean waits;
      /** Some of it is not known: the game may load it any moment. */
      boolean holes;
      long at;
   }

   private final Source source;
   private final Map<Key, Square> squares = new LinkedHashMap<>(256, 0.75F, true);
   private List<Key> wanted = List.of();
   private int nearX;
   private int nearZ;
   private boolean working;
   private int age;
   private volatile int made;

   public GroundView(Source source) {
      this.source = source;
   }

   /** Goes up with each square that looks different. */
   public int made() {
      return this.made;
   }

   /** Another world, or the map was erased. */
   public synchronized void clear() {
      this.squares.clear();
      this.wanted = List.of();
      this.age++;
      this.made++;
   }

   /** The painter needs these cells now and the next moments; {@code px}, {@code pz}: the player's block. Does not wait. */
   public synchronized void want(int scale, int firstX, int firstZ, int cols, int rows, int px, int pz) {
      this.nearX = px;
      this.nearZ = pz;
      int x0 = Math.floorDiv(firstX, SIZE);
      int x1 = Math.floorDiv(firstX + cols - 1, SIZE);
      int z0 = Math.floorDiv(firstZ, SIZE);
      int z1 = Math.floorDiv(firstZ + rows - 1, SIZE);
      List<Key> all = new ArrayList<>();
      for (int z = z0; z <= z1; z++) {
         for (int x = x0; x <= x1; x++) {
            all.add(new Key(scale, x, z));
         }
      }

      // From the middle outwards.
      double mx = (x0 + x1) * 0.5;
      double mz = (z0 + z1) * 0.5;
      all.sort(java.util.Comparator.comparingDouble(k -> (k.x - mx) * (k.x - mx) + (k.z - mz) * (k.z - mz)));
      this.wanted = all;
      if (!this.working && this.next() != null) {
         this.working = true;
         Thread t = new Thread(this::work, "ossphone-map-view");
         t.setDaemon(true);
         t.setPriority(Thread.NORM_PRIORITY - 1);
         t.start();
      }
   }

   /** What is missing comes first, then what is old. */
   private Key next() {
      for (Key k : this.wanted) {
         if (!this.squares.containsKey(k)) {
            return k;
         }
      }

      long now = System.currentTimeMillis();
      for (Key k : this.wanted) {
         Square s = this.squares.get(k);
         int wide = SIZE * k.scale;
         boolean near = Math.abs(k.x * (long)wide + wide / 2 - this.nearX) < wide / 2 + 48 && Math.abs(k.z * (long)wide + wide / 2 - this.nearZ) < wide / 2 + 48;
         if (s.waits && this.source.ready(k.middleX(), k.middleZ(), SIZE, SIZE, k.scale) || now - s.at > (near || s.holes ? NEAR_MS : FAR_MS)) {
            return k;
         }
      }

      return null;
   }

   private void work() {
      while (true) {
         Key k;
         int age;
         synchronized (this) {
            k = this.next();
            if (k == null) {
               this.working = false;
               return;
            }

            age = this.age;
         }

         int[] cells;
         boolean waits;
         try {
            cells = this.source.read(k.middleX(), k.middleZ(), SIZE, SIZE, k.scale);
            waits = !this.source.ready(k.middleX(), k.middleZ(), SIZE, SIZE, k.scale);
         } catch (RuntimeException | LinkageError e) {
            // The world went away meanwhile.
            cells = new int[SIZE * SIZE];
            waits = false;
         }

         synchronized (this) {
            if (age != this.age) {
               continue;
            }

            Square s = this.squares.computeIfAbsent(k, o -> new Square());
            if (s.cells != null) {
               // What was known stays, also while its file is read again.
               for (int i = 0; i < cells.length; i++) {
                  cells[i] = cells[i] == 0 ? s.cells[i] : cells[i];
               }
            }

            if (!java.util.Arrays.equals(cells, s.cells)) {
               this.made++;
            }

            s.cells = cells;
            s.waits = waits;
            s.holes = false;
            for (int c : cells) {
               s.holes |= c == 0;
            }

            s.at = System.currentTimeMillis();
            var it = this.squares.entrySet().iterator();
            while (this.squares.size() > KEEP && it.hasNext()) {
               it.next();
               it.remove();
            }
         }
      }
   }

   /** Puts together the cells from {@code firstX}, {@code firstZ} on (counted in cells of this scale); 0 where nothing is known. */
   public void cells(int[] out, int scale, int firstX, int firstZ, int cols, int rows) {
      Map<Key, int[]> had = new HashMap<>();
      for (int z = Math.floorDiv(firstZ, SIZE); z * SIZE < firstZ + rows; z++) {
         for (int x = Math.floorDiv(firstX, SIZE); x * SIZE < firstX + cols; x++) {
            int left = Math.max(firstX, x * SIZE);
            int right = Math.min(firstX + cols, (x + 1) * SIZE);
            int top = Math.max(firstZ, z * SIZE);
            int bottom = Math.min(firstZ + rows, (z + 1) * SIZE);
            int[] s = this.square(had, scale, x, z);
            for (int cz = top; cz < bottom; cz++) {
               int to = (cz - firstZ) * cols - firstX;
               if (s != null) {
                  System.arraycopy(s, (cz - z * SIZE) * SIZE + left - x * SIZE, out, to + left, right - left);
               } else {
                  for (int cx = left; cx < right; cx++) {
                     out[to + cx] = this.other(had, scale, cx * scale, cz * scale);
                  }
               }
            }
         }
      }
   }

   private int other(Map<Key, int[]> had, int not, int bx, int bz) {
      for (int scale : SCALES) {
         if (scale != not) {
            int x = Math.floorDiv(bx, scale);
            int z = Math.floorDiv(bz, scale);
            int[] s = this.square(had, scale, Math.floorDiv(x, SIZE), Math.floorDiv(z, SIZE));
            if (s != null) {
               return s[Math.floorMod(z, SIZE) * SIZE + Math.floorMod(x, SIZE)];
            }
         }
      }

      return 0;
   }

   private int[] square(Map<Key, int[]> had, int scale, int x, int z) {
      Key k = new Key(scale, x, z);
      int[] s = had.get(k);
      if (s == null && !had.containsKey(k)) {
         synchronized (this) {
            Square q = this.squares.get(k);
            s = q == null ? null : q.cells;
         }

         had.put(k, s);
      }

      return s;
   }
}
