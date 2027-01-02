package dev.ossphone.maps;

import dev.ossphone.Offline;
import dev.ossphone.camera.Scaler;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.Path;

/** The ground under the map: it lies still while it is pulled, and comes from the disk just once. */
public final class GroundChecks {
   private static final int W = 1920;
   private static final int H = 1080;
   private static int failed;

   private static void check(String what, boolean ok) {
      System.out.println((ok ? "PASS " : "FAIL ") + what);
      failed += ok ? 0 : 1;
   }

   private static int color(int x, int z) {
      return 0xFF000000 | (x * 73856093 ^ z * 19349663) & 0xFFFFFF;
   }

   private static BufferedImage show(GroundView v, int scale, double atX, double atZ, double k) throws Exception {
      int cols = (int)(W / (4 * k)) + 4;
      int rows = (int)(H / (4 * k)) + 4;
      int fx = (int)Math.floor(atX) - 1;
      int fz = (int)Math.floor(atZ) - 1;
      for (int i = 0, last = -1; i < 400 && last != v.made(); i++) {
         last = v.made();
         v.want(scale, fx, fz, cols, rows, 1 << 24, 1 << 24);
         Thread.sleep(40L);
      }

      int[] cells = new int[cols * rows];
      v.cells(cells, scale, fx, fz, cols, rows);
      BufferedImage to = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = to.createGraphics();
      g.scale(k, k);
      Scaler.squares(g, cells, cols, rows, fx, fz, atX, atZ, 4.0, (int)Math.ceil(W / k), (int)Math.ceil(H / k));
      g.dispose();
      return to;
   }

   public static void main(String[] args) throws Exception {
      for (int scale : new int[]{1, 8}) {
         GroundView v = new GroundView(new GroundView.Source() {
            @Override
            public int[] read(int cx, int cz, int cols, int rows, int s) {
               int[] out = new int[cols * rows];
               for (int i = 0; i < out.length; i++) {
                  out[i] = color(cx + (i % cols - cols / 2) * s, cz + (i / cols - rows / 2) * s);
               }

               return out;
            }

            @Override
            public boolean ready(int cx, int cz, int cols, int rows, int s) {
               return true;
            }
         });
         double k = 1080.0 / 1024.0;
         double px = 1.0 / (4 * k);
         BufferedImage a = show(v, scale, -100.3, 55.2, k);
         int wrong = 0;
         for (int step : new int[]{1, 2, 7}) {
            BufferedImage b = show(v, scale, -100.3 + step * px, 55.2, k);
            for (int y = 0; y < H; y += 3) {
               for (int x = 0; x < W - 8; x++) {
                  wrong += a.getRGB(x + step, y) != b.getRGB(x, y) ? 1 : 0;
               }
            }
         }

         check("pulled by some pixels, the same ground is just some pixels further, scale " + scale + " (" + wrong + " wrong)", wrong == 0);
         int x = (int)Math.floor(-100.3 + 960.5 * px);
         int z = (int)Math.floor(55.2 + 540.5 * px);
         check("the right block is in the middle", (a.getRGB(960, 540) & 0xFFFFFF) == (color(x * scale, z * scale) & 0xFFFFFF));
      }

      Path root = Offline.home().resolve("wide");
      Atlas at = new Atlas(root, new int[256]);
      at.open("w", "overworld");
      int[] out = new int[490 * 260];
      at.fill(out, 130, 90, 490, 260, 8);
      check("it says that files are being read, or has read them", at.ready(130, 90, 490, 260, 8) || at.revision() < 60);
      at.flush();
      check("the widest view is there", at.ready(130, 90, 490, 260, 8));
      int had = at.revision();
      for (int i = 0; i < 5; i++) {
         at.fill(out, 130, 90, 490, 260, 8);
         at.flush();
      }

      check("and is not read from the disk again (" + (at.revision() - had) + " files)", at.revision() == had);
      at.close();
      System.out.println(failed == 0 ? "ALL OK" : failed + " FAILED");
      System.exit(failed == 0 ? 0 : 1);
   }
}
