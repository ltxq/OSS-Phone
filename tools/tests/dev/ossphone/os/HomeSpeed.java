package dev.ossphone.os;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/** How long the home screen takes for its pictures while it is swiped, drawn like the phone's screen. Give the scale, a language, and a path for pictures or "-"; "where" tells where the time goes. */
public final class HomeSpeed {
   private static PhoneOS os;
   private static HomeGrid grid;
   private static BufferedImage b;
   private static float scale;
   private static boolean where;

   private static Field of(Class<?> c, String name) throws Exception {
      Field f = c.getDeclaredField(name);
      f.setAccessible(true);
      return f;
   }

   private static void draw() {
      Graphics2D g = b.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
      g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      g.scale(scale, scale);
      os.render(g, -1000.0F, -1000.0F);
      g.dispose();
   }

   private interface Step {
      void at(int i) throws Exception;
   }

   private static void run(String name, int n, Step step) throws Exception {
      for (int i = 0; i < 60; i++) {
         step.at(i);
         draw();
      }

      Map<String, Integer> seen = new HashMap<>();
      Thread me = Thread.currentThread();
      boolean[] end = new boolean[1];
      Thread spy = new Thread(() -> {
         while (!end[0]) {
            java.util.Set<String> once = new java.util.HashSet<>();
            for (StackTraceElement e : me.getStackTrace()) {
               if (e.getClassName().startsWith("dev.ossphone") && !e.getClassName().endsWith("HomeSpeed")) {
                  once.add(e.getClassName().replaceAll(".*\\.", "") + "." + e.getMethodName());
               }
            }

            once.forEach(o -> seen.merge(o, 1, Integer::sum));
            seen.merge("*", 1, Integer::sum);
            try {
               Thread.sleep(1L);
            } catch (InterruptedException e) {
               return;
            }
         }
      });
      if (where) {
         spy.start();
      }

      long[] took = new long[n];
      var threads = (com.sun.management.ThreadMXBean)java.lang.management.ManagementFactory.getThreadMXBean();
      long had = threads.getCurrentThreadAllocatedBytes();
      for (int i = 0; i < n; i++) {
         step.at(i);
         long t = System.nanoTime();
         draw();
         took[i] = System.nanoTime() - t;
      }

      long bytes = threads.getCurrentThreadAllocatedBytes() - had;
      end[0] = true;
      Arrays.sort(took);
      System.out.printf("%-9s x%.2f: middle %.2f ms, 99%% %.2f, slowest %.1f, %d KB each%n", name, scale, took[n / 2] / 1.0E6, took[n * 99 / 100] / 1.0E6, took[n - 1] / 1.0E6, bytes / n / 1024);
      if (where) {
         spy.join();
         int all = seen.get("*");
         seen.entrySet().stream().sorted((x, y) -> y.getValue() - x.getValue()).limit(22).forEach(e -> System.out.printf("   %3d%% %s%n", e.getValue() * 100 / all, e.getKey()));
      }
   }

   private static void save(String to, String name) throws Exception {
      if (!to.equals("-")) {
         javax.imageio.ImageIO.write(b, "png", new java.io.File(to + "-" + name + ".png"));
      }
   }

   public static void main(String[] a) throws Exception {
      Path home = Files.createTempDirectory("ossphone-home");
      System.setProperty("ossphone.data", home.resolve("data").toString());
      System.setProperty("ossphone.photos", Files.createDirectories(home.resolve("photos")).toString());
      Object l = net.fabricmc.loader.api.FabricLoader.getInstance();
      for (Field f : l.getClass().getDeclaredFields()) {
         if (f.getType() == Path.class && f.getName().equals("configDir")) {
            f.setAccessible(true);
            f.set(l, Files.createDirectories(home.resolve("config")));
         }
      }

      scale = Float.parseFloat(a[0]);
      Lang.use(a[1]);
      where = a.length > 3;
      os = new PhoneOS();
      Method u = PhoneOS.class.getDeclaredMethod("unlock");
      u.setAccessible(true);
      u.invoke(os);
      for (PhoneOS.AppEntry e : os.optionalApps()) {
         os.setInstalled(e.id, true);
      }

      grid = (HomeGrid)of(PhoneOS.class, "grid").get(os);
      b = new BufferedImage(Math.round(PhoneOS.W * scale), Math.round(PhoneOS.H * scale), BufferedImage.TYPE_INT_ARGB);
      for (int i = 0; i < 250; i++) {
         draw();
         Thread.sleep(8L);
      }

      Field scroll = of(HomeGrid.class, "scroll");
      Field swiping = of(HomeGrid.class, "swiping");
      int pages = ((HomeLayout.State)of(HomeGrid.class, "state").get(grid)).pages.size();
      System.out.println(pages + " pages, " + a[1]);
      save(a[2], "still");
      run("still", 200, i -> {
      });
      swiping.setBoolean(grid, true);
      if (pages > 1) {
         run("pages", 400, i -> scroll.setFloat(grid, (float)(256.0 - 250.0 * Math.cos(i * 0.07))));
         scroll.setFloat(grid, 173.3F);
         draw();
         save(a[2], "pages");
      }

      float last = (pages - 1) * PhoneOS.W;
      run("library", 400, i -> scroll.setFloat(grid, last + (float)(256.0 - 250.0 * Math.cos(i * 0.07))));
      scroll.setFloat(grid, last + 173.3F);
      draw();
      save(a[2], "library");
      scroll.setFloat(grid, 0.0F);
      swiping.setBoolean(grid, false);
      Object spring = of(PhoneOS.class, "appSpring").get(os);
      Field x = of(spring.getClass(), "x");
      os.openApp("calculator");
      x.setFloat(spring, 0.6F);
      draw();
      save(a[2], "app");
      run("app", 300, i -> x.setFloat(spring, (float)(0.5 - 0.48 * Math.cos(i * 0.09))));
      System.exit(0);
   }
}
