package dev.ossphone.os;

import dev.ossphone.Offline;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * What each app costs, without the game: how long a picture takes, how much memory it leaves behind, and how many pictures a
 * second it asks for while nobody touches it (one is right: the clock). Give ids, or nothing for all of them.
 */
public final class AppSpeed {
   private static final float SCALE = 1.25F;
   private static final BufferedImage IMAGE = new BufferedImage(640, 1365, Integer.getInteger("type", BufferedImage.TYPE_INT_RGB));
   private static final com.sun.management.ThreadMXBean MEMORY = (com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();

   private static double draw(PhoneOS os) {
      long t = System.nanoTime();
      Graphics2D g = IMAGE.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
      g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      g.scale(SCALE, SCALE);
      os.render(g, -1000.0F, -1000.0F);
      g.dispose();
      return (System.nanoTime() - t) / 1.0E6;
   }

   /** Where the time goes: how often each of our methods was on the stack, and what it was waiting for. */
   private static void where(PhoneOS os) throws Exception {
      java.util.Map<String, Integer> seen = new java.util.HashMap<>();
      Thread me = Thread.currentThread();
      boolean[] end = new boolean[1];
      int[] looks = new int[1];
      Thread spy = new Thread(() -> {
         while (!end[0]) {
            java.util.Set<String> once = new java.util.HashSet<>();
            for (StackTraceElement e : me.getStackTrace()) {
               if (e.getClassName().startsWith("dev.ossphone") && !e.getClassName().endsWith("AppSpeed")) {
                  once.add(e.getClassName().replaceAll(".*\\.", "") + "." + e.getMethodName() + ":" + e.getLineNumber());
               }
            }

            looks[0]++;
            once.forEach(s -> seen.merge(s, 1, Integer::sum));
            try {
               Thread.sleep(1L);
            } catch (InterruptedException e) {
               return;
            }
         }
      });
      spy.start();
      for (long till = System.nanoTime() + 4_000_000_000L; System.nanoTime() < till;) {
         draw(os);
      }

      end[0] = true;
      spy.join();
      seen.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(26).forEach(e -> System.out.printf("   %5.1f%% %s%n", e.getValue() * 100.0 / looks[0], e.getKey()));
   }

   public static void main(String[] args) throws Exception {
      Offline.home();
      PhoneOS os = Offline.phone();
      boolean where = args.length > 0 && args[0].equals("where");
      args = where ? Arrays.copyOfRange(args, 1, args.length) : args;
      List<String> ids = args.length > 0 ? List.of(args) : Apps.ALL.stream().map(Apps.Info::id).toList();
      System.out.printf("%-12s %8s %8s %9s %10s%n", "app", "ms", "ms 95%", "KB", "idle /s");
      for (String id : ids) {
         if (id.equals("home")) {
            os.goHome();
         } else {
            os.openApp(id);
         }

         for (long end = System.nanoTime() + (long)(Double.parseDouble(System.getProperty("warm", "3")) * 1.0E9); System.nanoTime() < end;) {
            draw(os);
            Thread.sleep(4L);
         }

         int asked = 0;
         int last = os.stateHash();
         for (long end = System.nanoTime() + 2_000_000_000L; System.nanoTime() < end;) {
            Thread.sleep(8L);
            int now = os.stateHash();
            if (now != last) {
               last = now;
               asked++;
               draw(os);
            }
         }

         double[] all = new double[60];
         long bytes = MEMORY.getThreadAllocatedBytes(Thread.currentThread().threadId());
         for (int i = 0; i < all.length; i++) {
            all[i] = draw(os);
         }

         bytes = MEMORY.getThreadAllocatedBytes(Thread.currentThread().threadId()) - bytes;
         double sum = Arrays.stream(all).sum() / all.length;
         Arrays.sort(all);
         System.out.printf(Locale.ROOT, "%-12s %8.2f %8.2f %9d %10.1f%n", id, sum, all[56], bytes / all.length / 1024, asked / 2.0);
         if (where) {
            where(os);
         }
      }

      String to = System.getProperty("pictures");
      if (to != null) {
         for (String id : ids) {
            os.openApp(id);
            Offline.run(os, 4.5);
            Offline.save(Offline.draw(os, -1000.0F, -1000.0F), new java.io.File(to), id);
         }
      }

      System.exit(0);
   }
}
