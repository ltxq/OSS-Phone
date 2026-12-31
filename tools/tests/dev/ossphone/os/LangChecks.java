package dev.ossphone.os;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;

/**
 * The menus in other languages: the lists fit together, and every app draws in each of them. With a folder as the
 * first word it leaves pictures there; with "missing" as the second it names what is still English.
 */
public final class LangChecks {
   private static final Path LISTS = Path.of("src/main/resources/assets/ossphone/menus");
   private static int bad;
   private static PhoneOS os;

   private static void check(String what, boolean ok) {
      System.out.println((ok ? "PASS " : "FAIL ") + what);
      bad += ok ? 0 : 1;
   }

   private static List<String> places(String s) {
      List<String> out = new ArrayList<>();
      Matcher m = Pattern.compile("#|\\{[^}]*}").matcher(s);
      while (m.find()) {
         out.add(m.group());
      }

      return out;
   }

   public static void main(String[] args) throws Exception {
      Path home = Files.createTempDirectory("ossphone-lang");
      System.setProperty("ossphone.data", home.resolve("data").toString());
      System.setProperty("ossphone.photos", Files.createDirectories(home.resolve("photos")).toString());
      Object loader = net.fabricmc.loader.api.FabricLoader.getInstance();
      for (Field f : loader.getClass().getDeclaredFields()) {
         if (f.getType() == Path.class && f.getName().equals("configDir")) {
            f.setAccessible(true);
            f.set(loader, Files.createDirectories(home.resolve("config")));
         }
      }

      lists();
      words();
      Path pictures = args.length > 0 ? Files.createDirectories(Path.of(args[0])) : null;
      screens(pictures, args.length > 1);
      System.exit(bad == 0 ? 0 : 1);
   }

   private static void lists() throws Exception {
      List<String> first = null;
      for (String c : Lang.CODES) {
         if (c.equals("en")) {
            continue;
         }

         JsonObject o = JsonParser.parseString(Files.readString(LISTS.resolve(c + ".json"))).getAsJsonObject();
         List<String> keys = new ArrayList<>(o.keySet());
         first = first == null ? keys : first;
         check(c + ": the same texts as the others", keys.equals(first));
         List<String> wrong = new ArrayList<>();
         for (String k : keys) {
            String v = o.get(k).getAsString();
            if (v.isBlank() || places(k).size() != places(v).size()) {
               wrong.add(k);
            }
         }

         check(c + ": nothing empty, nothing left out " + wrong, wrong.isEmpty());
      }
   }

   private static void words() {
      Lang.use("en");
      check("English is left as it is", Lang.t("Settings").equals("Settings") && Lang.f("Delete {} for Good", 3).equals("Delete 3 for Good"));
      check("the language of the game", Lang.nearest("th_th").equals("th") && Lang.nearest("es_mx").equals("es") && Lang.nearest("pt_br").equals("pt") && Lang.nearest("zh_cn").equals("en") && Lang.nearest(null).equals("en"));
      Lang.follow("", "de_de");
      check("comes by itself", Lang.t("Settings").equals("Einstellungen"));
      Lang.follow("fr", "de_de");
      check("unless the player has chosen one", Lang.t("Settings").equals("Réglages"));
      Lang.use("th");
      check("a number in a text", Lang.t(new String("12 Photos")).equals("12 รูป"));
      check("a part that is looked up too", Lang.t("Let's play " + "Chess".toString()).contains("หมากรุก"));
      check("two parts, the other way round", Lang.f("{} of {}  ·  click to change, drag to move, pull off to remove", 3, 20).startsWith("3 จาก 20"));
      check("a word a player wrote stays", Lang.t(new String("Settings")).equals("Settings"));
      String[] own = new String[1];
      Lang.written(() -> own[0] = Lang.t(new String("12 Photos")));
      check("also one that looks like ours", own[0].equals("12 Photos"));
      check("a word that means two things", !Lang.of("Clear", "Clear (list)").equals(Lang.t("Clear")));
      check("dates", !new Lang.Dates("EEEE d MMMM").format(LocalDate.of(2026, 1, 5)).contains("January"));
      check("a name of something in the game", Lang.known(new String("Nether")).equals("เนเธอร์"));
   }

   private static void turn(Object app, String page) throws Exception {
      Field f = app.getClass().getDeclaredField("page");
      f.setAccessible(true);
      f.set(app, page);
   }

   private static BufferedImage draw(int times) throws Exception {
      BufferedImage b = new BufferedImage(PhoneOS.W, PhoneOS.H, BufferedImage.TYPE_INT_RGB);
      for (int i = 0; i < times; i++) {
         Graphics2D g = b.createGraphics();
         os.render(g, -1000.0F, -1000.0F);
         g.dispose();
         Thread.sleep(12L);
      }

      return b;
   }

   @SuppressWarnings("unchecked")
   private static void screens(Path to, boolean missing) throws Exception {
      TreeSet<String> english = new TreeSet<>();
      Lang.use("en");
      os = new PhoneOS();
      Field locked = PhoneOS.class.getDeclaredField("locked");
      Field all = PhoneOS.class.getDeclaredField("all");
      locked.setAccessible(true);
      all.setAccessible(true);
      List<PhoneOS.AppEntry> apps = (List<PhoneOS.AppEntry>)all.get(os);
      String[] pages = {"look", "lock", "quiet", "color", "hand", "position", "remote", "wallpaper", "quality", "icons", "font", "language", "alerts", "sounds", "reset", "about"};
      for (String c : Lang.CODES) {
         Lang.use(c);
         List<String> wrong = new ArrayList<>();
         locked.set(os, true);
         keep(to, c, "lock", draw(3));
         locked.set(os, false);
         os.goHome();
         keep(to, c, "home", draw(to == null ? 3 : 25));
         for (PhoneOS.AppEntry a : apps) {
            // Films, pages and the translator would start a browser.
            if (List.of("browser", "metube", "tiktok", "toktok", "translate").contains(a.id)) {
               continue;
            }

            try {
               os.openApp(a.id);
               keep(to, c, a.id, draw(to == null ? 2 : 14));
               if (a.id.equals("settings")) {
                  for (String p : pages) {
                     turn(a.app(), p);
                     keep(to, c, "settings_" + p, draw(3));
                  }

                  turn(a.app(), "main");
               }
            } catch (Exception | Error e) {
               e.printStackTrace();
               wrong.add(a.id);
            }

            os.goHome();
         }

         check(c + ": every app draws " + wrong, wrong.isEmpty());
         if (!c.equals("en")) {
            Field now = Lang.class.getDeclaredField("now");
            now.setAccessible(true);
            Object t = now.get(null);
            Method made = t.getClass().getDeclaredMethod("made");
            made.setAccessible(true);
            ((Map<String, String>)made.invoke(t)).forEach((k, v) -> {
               if (k.equals(v)) {
                  english.add(k);
               }
            });
         }
      }

      if (missing) {
         System.out.println("ENGLISH " + english);
      }
   }

   private static void keep(Path to, String code, String name, BufferedImage b) throws Exception {
      if (to != null) {
         ImageIO.write(b, "png", to.resolve(name + "_" + code + ".png").toFile());
      }
   }
}
