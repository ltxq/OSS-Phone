package dev.ossphone;

import dev.ossphone.os.PhoneApp;
import dev.ossphone.os.PhoneOS;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;

/** A phone without the game, with folders of its own: for checks and for pictures to look at. */
public final class Offline {
   private Offline() {
   }

   /** Before anything else of the phone is touched. */
   public static Path home() throws Exception {
      Path home = Files.createTempDirectory("ossphone-offline");
      System.setProperty("ossphone.data", home.resolve("data").toString());
      System.setProperty("ossphone.photos", Files.createDirectories(home.resolve("photos")).toString());
      Object loader = net.fabricmc.loader.api.FabricLoader.getInstance();
      for (Field f : loader.getClass().getDeclaredFields()) {
         if (f.getType() == Path.class && f.getName().equals("configDir")) {
            f.setAccessible(true);
            f.set(loader, Files.createDirectories(home.resolve("config")));
         } else if (f.getType() == Path.class && f.getName().equals("gameDir")) {
            f.setAccessible(true);
            f.set(loader, home);
         }
      }

      return home;
   }

   public static Object get(Object of, String name) throws Exception {
      Field f = of.getClass().getDeclaredField(name);
      f.setAccessible(true);
      return f.get(of);
   }

   public static void set(Object of, String name, Object to) throws Exception {
      Field f = of.getClass().getDeclaredField(name);
      f.setAccessible(true);
      f.set(of, to);
   }

   public static PhoneOS phone() throws Exception {
      PhoneOS os = new PhoneOS();
      set(os, "locked", false);
      return os;
   }

   /** The app that is open. */
   public static PhoneApp app(PhoneOS os) throws Exception {
      Object entry = get(os, "open");
      Method m = entry.getClass().getDeclaredMethod("app");
      m.setAccessible(true);
      return (PhoneApp)m.invoke(entry);
   }

   public static BufferedImage draw(PhoneOS os, float mx, float my) {
      BufferedImage img = new BufferedImage(PhoneOS.W, PhoneOS.H, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = img.createGraphics();
      dev.ossphone.os.Ui.quality(g);
      os.render(g, mx, my);
      g.dispose();
      return img;
   }

   /** Goes on for so long, as the game would. */
   public static void run(PhoneOS os, double seconds) throws Exception {
      for (long end = System.nanoTime() + (long)(seconds * 1.0E9); System.nanoTime() < end;) {
         draw(os, -1000.0F, -1000.0F);
         Thread.sleep(8L);
      }
   }

   public static void save(BufferedImage img, File folder, String name) throws Exception {
      folder.mkdirs();
      javax.imageio.ImageIO.write(img, "png", new File(folder, name + ".png"));
   }

   public static void shot(PhoneOS os, File folder, String name) throws Exception {
      run(os, 0.8);
      save(draw(os, -1000.0F, -1000.0F), folder, name);
   }

   /** Several pictures side by side, half as large. */
   public static BufferedImage film(PhoneOS os, int pictures, double every) throws Exception {
      BufferedImage all = new BufferedImage(pictures * PhoneOS.W / 2, PhoneOS.H / 2, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = all.createGraphics();
      g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      long from = System.nanoTime();
      for (int i = 0; i < pictures; i++) {
         while ((System.nanoTime() - from) / 1.0E9 < i * every) {
            draw(os, -1000.0F, -1000.0F);
         }

         g.drawImage(draw(os, -1000.0F, -1000.0F), i * PhoneOS.W / 2, 0, PhoneOS.W / 2, PhoneOS.H / 2, null);
      }

      g.dispose();
      return all;
   }
}
