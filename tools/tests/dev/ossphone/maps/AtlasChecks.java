package dev.ossphone.maps;

import dev.ossphone.Offline;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.zip.GZIPOutputStream;

/** The remembered map: colors that come back as they were, and the files of older versions. */
public final class AtlasChecks {
   private static int failed;

   private static void check(String what, boolean ok) {
      System.out.println((ok ? "PASS " : "FAIL ") + what);
      failed += ok ? 0 : 1;
   }

   /** The 32 x 32 blocks from the corner of the world on. */
   private static int[] look(Atlas a) {
      a.fill(new int[1024], 16, 16, 32, 32, 1);
      a.flush();
      int[] out = new int[1024];
      a.fill(out, 16, 16, 32, 32, 1);
      return out;
   }

   public static void main(String[] args) throws Exception {
      Path root = Offline.home().resolve("atlas");
      int[] old = new int[256];
      for (int i = 1; i < 256; i++) {
         old[i] = i < 4 ? 0xFF000000 : 0xFF000000 | i * 0x010203;
      }

      check("nothing stays nothing, black stays black", Atlas.kept(0) == 0 && Atlas.kept(0xFF000000) == 0xFF000000 && Atlas.kept(0xFFFFFFFF) == 0xFFFFFFFF);
      boolean near = true;
      for (int c = 0; c < 0x1000000; c += 977) {
         int k = Atlas.kept(0xFF000000 | c);
         for (int s = 0; s < 24; s += 8) {
            near &= Math.abs((k >> s & 255) - (c >> s & 255)) < 9;
         }

         near &= k >>> 24 == 255 && Atlas.kept(k) == k;
      }

      check("every color comes back nearly the same", near);

      Atlas a = new Atlas(root, old);
      a.open("w", "overworld");
      int[] savanna = new int[256];
      Arrays.fill(savanna, 0xFF9C9545);
      savanna[0] = 0;
      savanna[1] = 0xFF000000;
      look(a);
      a.put(0, 0, savanna);
      a.save();
      a.close();
      a = new Atlas(root, old);
      a.open("w", "overworld");
      int[] seen = look(a);
      check("the ground is there again the next time", seen[2] == Atlas.kept(0xFF9C9545) && seen[1] == 0xFF000000 && seen[0] == 0 && seen[16] == 0 && seen[15 * 32 + 15] == seen[2] && a.bytes() > 0L);
      a.close();

      Path dir = root.resolve(Atlas.folder("old")).resolve(Atlas.folder("overworld"));
      Files.createDirectories(dir);
      byte[] cells = new byte[Atlas.SIZE * Atlas.SIZE];
      Arrays.fill(cells, (byte)200);
      cells[0] = 0;
      try (OutputStream out = new GZIPOutputStream(Files.newOutputStream(dir.resolve("r.0.0.map")))) {
         out.write(cells);
      }

      a = new Atlas(root, old);
      a.open("old", "overworld");
      seen = look(a);
      check("a map of an older version is still there", seen[0] == 0 && seen[1] == Atlas.kept(old[200]));
      a.put(0, 0, savanna);
      a.save();
      a.flush();
      seen = look(a);
      check("new ground over it, and one file in place of the old one", seen[2] == Atlas.kept(0xFF9C9545) && seen[20] == Atlas.kept(old[200]) && Files.exists(dir.resolve("r.0.0.ground")) && !Files.exists(dir.resolve("r.0.0.map")));
      a.forget();
      a.flush();
      seen = look(a);
      check("forgotten is forgotten", seen[2] == 0 && seen[20] == 0 && a.bytes() == 0L);
      Files.write(dir.resolve("r.0.0.ground"), new byte[]{1, 2, 3});
      a.close();
      a = new Atlas(root, old);
      a.open("old", "overworld");
      check("a damaged file is empty ground", look(a)[2] == 0);
      a.close();
      System.out.println(failed == 0 ? "ALL OK" : failed + " FAILED");
      System.exit(failed == 0 ? 0 : 1);
   }
}
