package dev.ossphone.os;

import dev.ossphone.os.HomeLayout.Item;
import dev.ossphone.os.HomeLayout.State;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Set;

/** The home screen under a finger: its pages, all of them at once, the library, and several apps moved together. */
public final class HomeChecks {
   private static int bad;
   private static PhoneOS os;
   private static HomeGrid grid;
   private static Path file;
   /** With a folder as the first argument, pictures of the screens are put there. */
   private static Path shots;

   private static void check(String what, boolean ok) {
      System.out.println((ok ? "PASS " : "FAIL ") + what);
      bad += ok ? 0 : 1;
   }

   public static void main(String[] args) throws Exception {
      shots = args.length > 0 ? Files.createDirectories(Path.of(args[0])) : null;
      Path home = Files.createTempDirectory("ossphone-home");
      System.setProperty("ossphone.data", home.resolve("data").toString());
      System.setProperty("ossphone.photos", Files.createDirectories(home.resolve("photos")).toString());
      Object loader = net.fabricmc.loader.api.FabricLoader.getInstance();
      for (Field f : loader.getClass().getDeclaredFields()) {
         if (f.getType() == Path.class && f.getName().equals("configDir")) {
            f.setAccessible(true);
            f.set(loader, Files.createDirectories(home.resolve("config")));
         }
      }

      file = home.resolve("config").resolve("ossphone-home.json");
      for (String app : List.of("notes", "calculator", "tiktok", "metube", "browser", "air", "music", "rush", "pool", "chess", "sports", "niamania")) {
         dev.ossphone.OssConfig.get().setInstalled(app, true);
      }

      os = new PhoneOS();
      Field locked = PhoneOS.class.getDeclaredField("locked");
      locked.setAccessible(true);
      locked.set(os, false);
      grid = (HomeGrid)get(os, "grid");
      List<String> all = List.copyOf(grid.apps().keySet());
      pages(all);
      overview(all);
      library();
      together(all);
      layout();
      System.exit(bad == 0 ? 0 : 1);
   }

   private static Object get(Object of, String name) throws Exception {
      Field f = of.getClass().getDeclaredField(name);
      f.setAccessible(true);
      return f.get(of);
   }

   private static BufferedImage frame() {
      BufferedImage b = new BufferedImage(PhoneOS.W, PhoneOS.H, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = b.createGraphics();
      Ui.quality(g);
      os.render(g, -1000.0F, -1000.0F);
      g.dispose();
      return b;
   }

   private static void run(long ms) throws Exception {
      long end = System.currentTimeMillis() + ms;
      do {
         os.stateHash();
         frame();
         Thread.sleep(10L);
      } while (System.currentTimeMillis() < end);
   }

   private static void shot(String name) throws Exception {
      if (shots != null) {
         javax.imageio.ImageIO.write(frame(), "png", shots.resolve(name + ".png").toFile());
      }
   }

   private static void tap(float x, float y) throws Exception {
      os.press(x, y);
      Thread.sleep(20L);
      os.release(x, y);
      run(30L);
   }

   private static void pull(float x, float y, float x2, float y2) throws Exception {
      os.press(x, y);
      for (int i = 1; i <= 10; i++) {
         Thread.sleep(8L);
         os.drag(x + (x2 - x) * i / 10.0F, y + (y2 - y) * i / 10.0F);
      }

      os.release(x2, y2);
      run(600L);
   }

   private static void swipe(int way) throws Exception {
      pull(256.0F - way * 100.0F, 860.0F, 256.0F + way * 100.0F, 860.0F);
   }

   private static State s() {
      return grid.state();
   }

   private static int page() throws Exception {
      return (Integer)get(grid, "page");
   }

   private static boolean inLibrary() throws Exception {
      return (Boolean)get(grid, "library");
   }

   private static String opened() throws Exception {
      Object e = get(os, "open");
      return e == null ? null : ((PhoneOS.AppEntry)e).id;
   }

   private static float[] middle(String app) {
      Item i = s().pages.stream().flatMap(List::stream).filter(o -> app.equals(o.app)).findFirst().orElseThrow();
      return new float[]{HomeGrid.left(i.x) + 42.0F, PhoneOS.TOP + i.y * PhoneOS.ROW_PITCH + 42.0F};
   }

   private static void tapApp(String app) throws Exception {
      float[] at = middle(app);
      tap(at[0], at[1]);
   }

   private static int pageOf(String app) {
      for (int n = 0; n < s().pages.size(); n++) {
         if (HomeLayout.apps(List.of(s().pages.get(n))).contains(app)) {
            return n;
         }
      }

      return -1;
   }

   /** Every app exactly once: on a page, in a folder, in the dock, on a hidden page or taken off. */
   private static boolean whole(List<String> all) {
      List<String> on = new ArrayList<>(s().dock);
      on.addAll(s().hidden);
      for (List<List<Item>> pages : List.of(s().pages, s().off)) {
         pages.forEach(p -> p.forEach(i -> {
            if (i.app != null) {
               on.add(i.app);
            } else if (i.folder()) {
               on.addAll(i.apps);
            }
         }));
      }

      return on.size() == all.size() && Set.copyOf(on).equals(Set.copyOf(all));
   }

   private static State saved() {
      return HomeLayout.load("ossphone-home", new ArrayList<>());
   }

   private static void pages(List<String> all) throws Exception {
      run(200L);
      shot("1-home");
      check("one page at first", s().pages.size() == 1 && whole(all));
      grid.arrange();
      run(50L);
      check("arranged, a blank page waits at the end", s().pages.size() == 2 && s().pages.get(1).isEmpty());
      swipe(-1);
      check("and can be swiped to", page() == 1);
      shot("2-blank");
      os.back();
      run(700L);
      check("unused it is gone again", s().pages.size() == 1 && page() == 0);

      grid.arrange();
      float[] at = middle("maps");
      os.press(at[0], at[1]);
      os.drag(at[0] + 30.0F, at[1]);
      os.drag(500.0F - 40.0F, 400.0F);
      run(1000L);
      check("near the edge the page stays", page() == 0);
      os.drag(530.0F, 400.0F);
      check("over the edge it is the next one at once", page() == 1);
      os.drag(508.0F, 400.0F);
      os.drag(530.0F, 400.0F);
      check("only one for each time", page() == 1);
      os.drag(256.0F, 300.0F);
      os.release(256.0F, 300.0F);
      run(100L);
      check("an app carried over the edge makes a page", pageOf("maps") == 1 && s().pages.size() == 3 && s().pages.get(2).isEmpty());
      check("the file has only the two that are used", Files.exists(file) && saved().pages.size() == 2);
      os.back();
      run(100L);
      check("two pages stay", s().pages.size() == 2 && page() == 1 && whole(all));
   }

   private static void overview(List<String> all) throws Exception {
      HomeOverview o = (HomeOverview)get(grid, "overview");
      grid.arrange();
      grid.go(2);
      run(500L);
      // Three pages, so that there is an order.
      Item clock = Item.widget(4, 4, new HomeLayout.Widget());
      clock.look.type = "clock";
      clock.look.bg = new int[]{0xFF20242C, 0xFF101318};
      s().pages.get(2).add(clock.at(0.0F, 0.0F));
      grid.keep();
      os.back();
      run(500L);
      check("three pages", s().pages.size() == 3 && page() == 2);
      tap(256.0F, 884.0F);
      check("a tap on the dots shows all pages", o.isOpen());
      run(200L);
      shot("3-overview");
      List<Item> first = s().pages.get(0);
      List<Item> front = s().pages.get(2);
      // Four places in two columns: from the third to the first.
      pull(120.0F, 600.0F, 130.0F, 240.0F);
      check("dragged, a page changes its place", s().pages.get(0) == front && s().pages.get(1) == first && page() == 0);
      check("that is saved", HomeLayout.write(saved()).equals(HomeLayout.write(s())));
      grid.undo();
      check("and can be undone", s().pages.size() == 3 && pageOf("maps") == 1 && pageOf("phone") == 0);
      run(300L);

      // The check under the second one, the page with the map.
      tap(365.0F, 412.0F);
      check("a page is hidden, with its apps", s().pages.size() == 2 && s().off.size() == 1 && pageOf("maps") < 0 && whole(all));
      grid.set(List.copyOf(grid.apps().values()));
      check("its apps do not come back by themselves", pageOf("maps") < 0 && whole(all) && s().off.size() == 1);
      check("not even after a restart", saved().off.size() == 1);
      run(300L);
      shot("4-hidden");
      tap(120.0F, 600.0F);
      check("a tap brings it back", s().off.isEmpty() && pageOf("maps") == 2 && whole(all));
      run(300L);
      tap(41.0F, 439.0F);
      check("deleted, its apps are only off the home screen", s().pages.size() == 2 && s().hidden.contains("maps") && whole(all));
      grid.undo();
      check("deleting can be undone", s().pages.size() == 3 && pageOf("maps") == 2 && whole(all));
      run(300L);
      tap(365.0F, 240.0F);
      run(500L);
      check("a tap on a page goes there", !o.isOpen() && page() == 1);
      tap(256.0F, 884.0F);
      tap(365.0F, 600.0F);
      run(500L);
      check("the plus is a new page to put things on", !o.isOpen() && page() == 3 && s().pages.get(3).isEmpty());
      os.back();
      run(500L);
      check("left blank it goes", s().pages.size() == 3 && page() == 2);
   }

   private static void library() throws Exception {
      swipe(-1);
      check("behind the last page is the library", inLibrary() && page() == 2);
      shot("5-library");
      swipe(-1);
      check("and nothing behind that", inLibrary());
      tap(200.0F, 97.0F);
      check("a tap on the field writes", os.wantsText());
      os.typed("me");
      run(50L);
      HomeLibrary shelf = (HomeLibrary)get(grid, "shelf");
      List<String> found = shelf.found("me");
      check("names that begin so come first, others after", found.subList(0, 2).equals(List.of("messages", "metube")) && found.contains("camera"));
      shot("6-search");
      os.key(Keys.ENTER);
      run(700L);
      check("Enter opens the first", "messages".equals(opened()));
      os.goHome();
      run(900L);
      check("closed, the library is there again, without the search", inLibrary() && !os.wantsText());
      tap(HomeGrid.left(0.0F) + 40.0F, 226.0F);
      run(500L);
      check("a tap opens an app", "phone".equals(opened()));
      os.goHome();
      run(900L);
      pull(256.0F, 800.0F, 256.0F, 300.0F);
      check("it scrolls and stays", inLibrary() && opened() == null && shelf.scrolled() > 0.0F);
      float[] store = null;
      for (float y = 1020.0F; y > 200.0F && store == null; y -= 10.0F) {
         store = "store".equals(shelf.appAt(70.0F, y)) ? new float[]{70.0F, y} : null;
      }

      check("scrolled, the last ones are in reach", store != null);
      os.press(store[0], store[1]);
      run(600L);
      os.release(store[0], store[1]);
      check("held, an app has a menu", get(os, "menu") != null && !grid.takesTop() && opened() == null);
      os.back();
      os.back();
      run(500L);
      check("Escape goes back to the page", !inLibrary() && page() == 2);
      os.scroll(256.0F, 500.0F, -1.0);
      run(400L);
      boolean there = inLibrary();
      for (int i = 0; i < 6 && inLibrary(); i++) {
         os.scroll(256.0F, 500.0F, 1.0);
         run(300L);
      }

      check("the wheel goes there and back", there && !inLibrary() && page() == 2);
      grid.hide("rush");
      check("an app can be only in the library", pageOf("rush") < 0 && shelf.found("rush").contains("rush"));
      grid.add(Item.app("rush"));
      check("and be put back", pageOf("rush") >= 0 && !s().hidden.contains("rush"));
   }

   private static boolean choosing() throws Exception {
      return (Boolean)get(grid, "choosing");
   }

   private static void together(List<String> all) throws Exception {
      grid.go(pageOf("clock"));
      grid.arrange();
      run(500L);
      shot("7-arranging");
      int from = page();
      tap(280.0F, 881.0F);
      check("several can be chosen", choosing());
      for (String a : List.of("clock", "calendar", "notes")) {
         tapApp(a);
      }

      check("three are", ((Set<?>)get(grid, "chosen")).size() == 3);
      shot("8-chosen");
      float[] at = middle("calendar");
      os.press(at[0], at[1]);
      os.drag(at[0] + 20.0F, at[1] + 20.0F);
      os.drag(300.0F, 500.0F);
      run(100L);
      shot("9-dragged");
      for (int n = 0; n < 9 && !s().pages.get(page()).isEmpty(); n++) {
         os.drag(300.0F, 400.0F);
         os.drag(530.0F, 400.0F);
         run(30L);
      }

      int to = page();
      os.drag(200.0F, 300.0F);
      os.release(200.0F, 300.0F);
      run(300L);
      check("dragged one, all come along to another page", to != from && pageOf("clock") == to && pageOf("calendar") == to && pageOf("notes") == to && whole(all));
      List<Item> there = s().pages.get(to);
      check("and none lies on another", there.stream().noneMatch(a -> there.stream().anyMatch(b -> a != b && a.hits(b))));
      check("then nothing is chosen any more", !choosing());
      shot("10-moved");
      grid.undo();
      check("one Undo takes all of them back", pageOf("clock") == from && pageOf("calendar") == from && pageOf("notes") == from && whole(all));

      grid.go(from);
      run(500L);
      tap(280.0F, 881.0F);
      tapApp("clock");
      tapApp("calendar");
      float[] into = middle("notes");
      at = middle("clock");
      os.press(at[0], at[1]);
      os.drag(at[0] + 20.0F, at[1]);
      os.drag(into[0], into[1]);
      run(400L);
      os.release(into[0], into[1]);
      run(100L);
      check("dropped on an app they become one folder", s().pages.get(from).stream().anyMatch(i -> i.folder() && Set.copyOf(i.apps).equals(Set.of("clock", "calendar", "notes"))) && whole(all));

      tap(280.0F, 881.0F);
      tapApp("phone");
      tapApp("contacts");
      at = middle("phone");
      os.press(at[0], at[1]);
      os.drag(at[0] + 40.0F, at[1] + 40.0F);
      run(50L);
      os.openApp("notes");
      run(500L);
      check("interrupted by an app, nothing is lost", whole(all) && !choosing() && !grid.takesTop());
   }

   private static void layout() {
      State s = HomeLayout.clean(new State());
      List<String> many = new ArrayList<>();
      for (int i = 0; i < 60; i++) {
         many.add("app" + i);
      }

      HomeLayout.match(s, many, new HashMap<>());
      check("sixty apps make three pages by themselves", s.pages.size() == 3 && s.pages.get(0).size() == 24 && s.pages.get(2).size() == 12);
      check("a file from before has no hidden pages", HomeLayout.read("{\"pages\":[[{\"app\":\"maps\"}]]}").off.isEmpty());
      State twice = HomeLayout.read("{\"pages\":[[{\"app\":\"maps\"}]],\"off\":[[{\"app\":\"maps\"}],[{\"app\":\"clock\"}]]}");
      check("an app is not on a page and a hidden page at once", twice.off.size() == 1);
   }
}
