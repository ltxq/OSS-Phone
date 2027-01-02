package dev.ossphone.os;

import dev.ossphone.cases.Cases;
import dev.ossphone.os.apps.BeatApp;
import dev.ossphone.os.apps.RushApp;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** What nobody sees until it goes wrong: an app that fails, files that are broken, the list of apps, and pictures scaled our own way. */
public final class BackChecks {
   private static boolean bad;

   private static void check(String what, boolean ok) {
      System.out.println((ok ? "PASS " : "FAIL ") + what);
      bad |= !ok;
   }

   private static Object get(Object of, Class<?> c, String name) throws Exception {
      Field f = c.getDeclaredField(name);
      f.setAccessible(true);
      return f.get(of);
   }

   private static BufferedImage draw(PhoneOS os) {
      BufferedImage b = new BufferedImage(PhoneOS.W, PhoneOS.H, BufferedImage.TYPE_INT_ARGB);
      Graphics2D g = b.createGraphics();
      os.stateHash();
      os.render(g, -1000.0F, -1000.0F);
      g.dispose();
      return b;
   }

   private static final class Broken implements PhoneApp {
      boolean draws = true;
      int behind;

      @Override
      public void render(Graphics2D g, float mx, float my, PhoneOS os) {
         g.translate(300.0, 300.0);
         g.clipRect(0, 0, 5, 5);
         if (this.draws) {
            throw new IllegalStateException("on purpose");
         }

         g.setTransform(new java.awt.geom.AffineTransform());
         g.setClip(null);
         g.setColor(Color.GREEN);
         g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      }

      @Override
      public void background(PhoneOS os) {
         this.behind++;
         throw new NoClassDefFoundError("on purpose");
      }

      @Override
      public int stateHash() {
         throw new IllegalStateException("on purpose");
      }
   }

   private static final class Counts implements PhoneApp {
      int n;

      @Override
      public void render(Graphics2D g, float mx, float my, PhoneOS os) {
      }

      @Override
      public void background(PhoneOS os) {
         this.n++;
      }
   }

   private static boolean kept(Path f, String text) throws Exception {
      Path to = f.resolveSibling(f.getFileName() + ".broken");
      return Files.exists(to) && Files.readString(to).equals(text);
   }

   private static void files(Path config) throws Exception {
      String junk = "{\"half\": [1, 2";
      Path data = Device.get().dataDir();
      Path beat = Files.createDirectories(data.resolve("niamania")).resolve("settings.json");
      Files.writeString(beat, junk);
      BeatApp app = new BeatApp();
      Method cfg = BeatApp.class.getDeclaredMethod("cfg");
      cfg.setAccessible(true);
      check("NiaMania's settings: broken ones are kept, the usual ones used", cfg.invoke(app) != null && kept(beat, junk));
      Method save = BeatApp.class.getDeclaredMethod("save");
      save.setAccessible(true);
      save.invoke(app);
      check("and new ones can be saved beside them", Files.readString(beat).contains("pace") && kept(beat, junk));

      Method shelf = BeatApp.class.getDeclaredMethod("shelf");
      shelf.setAccessible(true);
      shelf.invoke(app);
      Object s = get(app, BeatApp.class, "shelf");
      Path best = (Path)get(s, s.getClass(), "bestFile");
      Files.createDirectories(best.getParent());
      Files.writeString(best, junk);
      Method bests = s.getClass().getDeclaredMethod("bests");
      bests.setAccessible(true);
      check("NiaMania's scores", ((java.util.Map<?, ?>)bests.invoke(s)).isEmpty() && kept(best, junk));

      Method file = RushApp.class.getDeclaredMethod("file");
      file.setAccessible(true);
      Path rush = (Path)file.invoke(null);
      Files.createDirectories(rush.getParent());
      Files.writeString(rush, "{\"best\":123,\"gold\":45,\"levels\":[2,1]}");
      RushApp one = new RushApp();
      Method load = RushApp.class.getDeclaredMethod("load");
      load.setAccessible(true);
      load.invoke(one);
      check("Rush reads what was saved before", (int)get(one, RushApp.class, "gold") == 45 && ((int[])get(one, RushApp.class, "levels"))[0] == 2);
      Files.writeString(rush, junk);
      load.invoke(one);
      check("Rush's gold", kept(rush, junk));

      Path look = config.resolve("ossphone-case.json");
      Files.writeString(look, junk);
      Cases.get().save();
      check("the case and strap", kept(look, junk) && Files.exists(look) && !Files.readString(look).equals(junk));
      Path home = config.resolve("checked.json");
      HomeLayout.save("checked", HomeLayout.read("{}"), List.of());
      check("the home screen is saved and read", Files.exists(home) && HomeLayout.load("checked", new java.util.ArrayList<>()) != null);
   }

   private static void apps() throws Exception {
      Set<String> ids = new HashSet<>();
      boolean whole = true;
      for (Apps.Info i : Apps.ALL) {
         whole &= ids.add(i.id()) && !i.name().isBlank() && (!i.optional() || !i.kind().isBlank());
      }

      check("every app is there once, with its texts", whole && ids.size() == 28);
      check("the games", Apps.in(Apps.Group.GAMES).equals(List.of("rush", "pool", "chess", "sports", "niamania", "brain")));
      check("the library's order", Apps.in(Apps.Group.DAILY).equals(List.of("camera", "photos", "notes", "calculator", "translate", "clock", "calendar", "weather", "maps", "convert", "atelier", "recorder")) && Apps.in(Apps.Group.WATCH).equals(List.of("tiktok", "metube", "music", "browser")) && Apps.in(Apps.Group.TALK).equals(List.of("phone", "contacts", "messages", "air")));
      check("what can be removed", Apps.ALL.stream().filter(Apps.Info::optional).map(Apps.Info::id).toList().equals(List.of("tiktok", "metube", "browser", "music", "rush", "pool", "chess", "sports", "niamania", "brain", "convert", "atelier", "recorder")));
   }

   private static Object app(PhoneOS.AppEntry e) throws Exception {
      Method m = PhoneOS.AppEntry.class.getDeclaredMethod("app");
      m.setAccessible(true);
      return m.invoke(e);
   }

   /** Swiped away from the open apps, each app is over: another object, and nobody holds on to the old one. */
   private static void quits() throws Exception {
      PhoneOS os = new PhoneOS();
      Method u = PhoneOS.class.getDeclaredMethod("unlock");
      u.setAccessible(true);
      u.invoke(os);
      Method enter = PhoneOS.class.getDeclaredMethod("enterSwitcher");
      enter.setAccessible(true);
      @SuppressWarnings("unchecked")
      List<PhoneOS.AppEntry> all = (List<PhoneOS.AppEntry>)get(os, PhoneOS.class, "all");
      // Those that need the game, a browser or the internet to be drawn are thrown away without having been looked at.
      Set<String> far = Set.of("tiktok", "metube", "browser", "camera", "maps");
      java.util.Map<String, java.lang.ref.WeakReference<Object>> old = new java.util.LinkedHashMap<>();
      List<String> same = new java.util.ArrayList<>();
      dev.ossphone.comms.Comms.get().chess().playBot(1, true);
      dev.ossphone.comms.Comms.get().pool().playBot(1);
      for (PhoneOS.AppEntry e : all) {
         if (!far.contains(e.id)) {
            os.setInstalled(e.id, true);
            os.openApp(e.id);
            for (int i = 0; i < 12; i++) {
               draw(os);
               Thread.sleep(8L);
            }

            enter.invoke(os);
         } else {
            @SuppressWarnings("unchecked")
            List<PhoneOS.AppEntry> recents = (List<PhoneOS.AppEntry>)get(os, PhoneOS.class, "recents");
            recents.add(0, e);
            enter.invoke(os);
         }

         for (int i = 0; i < 70; i++) {
            draw(os);
            Thread.sleep(8L);
         }

         int id = System.identityHashCode(app(e));
         old.put(e.id, new java.lang.ref.WeakReference<>(app(e)));
         os.press(256.0F, 600.0F);
         for (int i = 1; i <= 10; i++) {
            os.drag(256.0F, 600.0F - i * 30.0F);
         }

         os.release(256.0F, 300.0F);
         if (e.id.equals("chess") && System.getProperty("picture") != null) {
            draw(os);
            Thread.sleep(60L);
            javax.imageio.ImageIO.write(draw(os), "png", new java.io.File(System.getProperty("picture") + "-thrown.png"));
         }

         for (int i = 0; i < 50; i++) {
            draw(os);
            Thread.sleep(8L);
         }

         if (System.identityHashCode(app(e)) == id) {
            same.add(e.id);
         }
      }

      check("an app that is swiped away begins anew " + same, same.isEmpty());
      check("the games in it are over", dev.ossphone.comms.Comms.get().chess().match() == null && dev.ossphone.comms.Comms.get().pool().game() == null);
      for (int i = 0; i < 20 && old.values().stream().anyMatch(r -> r.get() != null); i++) {
         System.gc();
         Thread.sleep(100L);
      }

      List<String> held = old.entrySet().stream().filter(r -> r.getValue().get() != null).map(java.util.Map.Entry::getKey).toList();
      check("and its memory is free " + held, held.isEmpty());
      check("nothing is open any more", ((List<?>)get(os, PhoneOS.class, "recents")).isEmpty() && !(Boolean)get(os, PhoneOS.class, "switcher"));
   }

   private static void broken() throws Exception {
      PhoneOS os = new PhoneOS();
      Method u = PhoneOS.class.getDeclaredMethod("unlock");
      u.setAccessible(true);
      u.invoke(os);
      @SuppressWarnings("unchecked")
      List<PhoneOS.AppEntry> all = (List<PhoneOS.AppEntry>)get(os, PhoneOS.class, "all");
      Broken b = new Broken();
      Counts after = new Counts();
      all.add(0, new PhoneOS.AppEntry("broken", "Broken", () -> b, false));
      all.add(new PhoneOS.AppEntry("after", "After", () -> after, false));
      os.refreshApps();
      for (int i = 0; i < 60; i++) {
         draw(os);
         Thread.sleep(8L);
      }

      check("one that fails in the background does not stop the phone or the others", after.n == 60);
      check("and is left alone for a while", b.behind == 1);
      os.openApp("broken");
      BufferedImage p = null;
      for (int i = 0; i < 90; i++) {
         p = draw(os);
         Thread.sleep(8L);
      }

      javax.imageio.ImageIO.write(p, "png", new java.io.File(System.getProperty("picture", "build/broken.png")));
      check("one that can't be drawn says so", p.getRGB(20, 900) == Ui.PAGE.getRGB() && after.n == 150);
      b.draws = false;
      p = draw(os);
      check("and is there again once it can", p.getRGB(20, 900) == Color.GREEN.getRGB());
      b.draws = true;
      os.back();
      for (int i = 0; i < 90; i++) {
         draw(os);
         Thread.sleep(8L);
      }

      check("one gets back to the home screen from it", get(os, PhoneOS.class, "open") == null);
   }

   private static void pictures() {
      int w = PhoneOS.W;
      int h = PhoneOS.H;
      BufferedImage src = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE);
      Graphics2D g = src.createGraphics();
      g.setPaint(new java.awt.GradientPaint(0.0F, 0.0F, Color.ORANGE, w, h, Color.BLUE));
      g.fillRect(0, 0, w, h);
      g.setColor(Color.WHITE);
      g.fillOval(100, 200, 300, 300);
      g.dispose();
      boolean same = true;
      for (float k : new float[]{0.2F, 0.55F, 0.93F, 1.0F, 1.1F}) {
         BufferedImage[] two = new BufferedImage[2];
         for (int i = 0; i < 2; i++) {
            two[i] = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            g = two[i].createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            if (i == 0) {
               g.drawImage(src, 40, -30, Math.round(w * k), Math.round(h * k), null);
            } else {
               same &= Smooth.window(g, src, 40.0F, -30.0F, Math.round(w * k), Math.round(h * k));
            }

            g.dispose();
         }

         long off = 0L;
         for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
               int a = two[0].getRGB(x, y);
               int b = two[1].getRGB(x, y);
               off += Math.abs((a >>> 24) - (b >>> 24)) + Math.abs((a >> 16 & 255) - (b >> 16 & 255)) + Math.abs((a >> 8 & 255) - (b >> 8 & 255)) + Math.abs((a & 255) - (b & 255));
            }
         }

         same &= off / (double)(w * h) < 1.5;
      }

      check("windows look the same as Java's own scaling", same);
   }

   public static void main(String[] a) throws Exception {
      Path home = Files.createTempDirectory("ossphone-back");
      System.setProperty("ossphone.data", home.resolve("data").toString());
      System.setProperty("ossphone.photos", Files.createDirectories(home.resolve("photos")).toString());
      Path config = Files.createDirectories(home.resolve("config"));
      Object l = net.fabricmc.loader.api.FabricLoader.getInstance();
      for (Field f : l.getClass().getDeclaredFields()) {
         if (f.getType() == Path.class && f.getName().equals("configDir")) {
            f.setAccessible(true);
            f.set(l, config);
         }
      }

      apps();
      pictures();
      files(config);
      broken();
      quits();
      System.exit(bad ? 1 : 0);
   }
}
