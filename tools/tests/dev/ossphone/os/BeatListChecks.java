package dev.ossphone.os;

import dev.ossphone.beat.Shelf;
import dev.ossphone.os.apps.BeatApp;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** NiaMania's list with many songs: looking for them, their order, favourites, and the lines to slide on. Give the pictures' path and a language. */
public final class BeatListChecks {
   private static final List<BufferedImage> SHOTS = new ArrayList<>();
   private static PhoneOS os;
   private static BeatApp app;
   private static boolean bad;

   private static void check(String what, boolean ok) {
      System.out.println((ok ? "PASS " : "FAIL ") + what);
      bad |= !ok;
   }

   private static BufferedImage draw(int n) throws Exception {
      BufferedImage b = new BufferedImage(PhoneOS.W, PhoneOS.H, BufferedImage.TYPE_INT_RGB);
      for (int i = 0; i < n; i++) {
         os.stateHash();
         Graphics2D g = b.createGraphics();
         os.render(g, -1000.0F, -1000.0F);
         g.dispose();
         Thread.sleep(6L);
      }

      return b;
   }

   private static void tap(float x, float y) throws Exception {
      os.press(x, y);
      os.release(x, y);
      draw(3);
   }

   private static Object of(Object o, String name) throws Exception {
      Field f = o.getClass().getDeclaredField(name);
      f.setAccessible(true);
      return f.get(o);
   }

   private static Object saved(String name) throws Exception {
      return of(of(app, "saved"), name);
   }

   private static String chart(String title, String unicode, String artist, String version, int lanes, int gap) {
      StringBuilder s = new StringBuilder("osu file format v14\n\n[General]\nAudioFilename: s.wav\nMode: 3\n\n[Metadata]\nTitle:" + title + "\nTitleUnicode:" + unicode + "\nArtist:" + artist
         + "\nCreator:Mapper\nVersion:" + version + "\nTags:summer beach\n\n[Difficulty]\nCircleSize:" + lanes + "\nOverallDifficulty:5\n\n[TimingPoints]\n0,500,4,2,0,50,1,0\n\n[HitObjects]\n");
      for (int i = 0; i < 160; i++) {
         s.append((i % lanes * 512 + 256) / lanes).append(",192,").append(1000 + i * gap).append(",1,0,0:0:0:0:\n");
      }

      return s.toString();
   }

   private static void pack(Shelf to, Path dir, String name, long day, String... charts) throws Exception {
      Path osz = dir.resolve(name + ".osz");
      try (ZipOutputStream z = new ZipOutputStream(Files.newOutputStream(osz))) {
         for (int i = 0; i < charts.length; i++) {
            z.putNextEntry(new ZipEntry(i + ".osu"));
            z.write(charts[i].getBytes(StandardCharsets.UTF_8));
            z.closeEntry();
         }

         z.putNextEntry(new ZipEntry("s.wav"));
         z.write(new byte[]{1});
         z.closeEntry();
      }

      java.util.Set<Path> had = to.songs().stream().map(Shelf.Song::dir).collect(java.util.stream.Collectors.toSet());
      to.add(osz);
      to.scan();
      Path in = to.songs().stream().map(Shelf.Song::dir).filter(d -> !had.contains(d)).findFirst().orElseThrow();
      Files.setLastModifiedTime(in, java.nio.file.attribute.FileTime.fromMillis(day * 86_400_000L));
      to.scan();
   }

   /** The names as they are listed. */
   private static String listed() throws Exception {
      Method m = BeatApp.class.getDeclaredMethod("shown", List.class);
      m.setAccessible(true);
      StringBuilder s = new StringBuilder();
      for (Object o : (List<?>)m.invoke(app, ((Shelf)of(app, "shelf")).songs())) {
         s.append(((Shelf.Song)o).title().charAt(0));
      }

      return s.toString();
   }

   public static void main(String[] a) throws Exception {
      Path home = Files.createTempDirectory("ossphone-list");
      System.setProperty("ossphone.data", home.resolve("data").toString());
      System.setProperty("ossphone.beat.dir", home.resolve("web").toString());
      Object l = net.fabricmc.loader.api.FabricLoader.getInstance();
      for (Field f : l.getClass().getDeclaredFields()) {
         if (f.getType() == Path.class && f.getName().equals("configDir")) {
            f.setAccessible(true);
            f.set(l, Files.createDirectories(home.resolve("config")));
         }
      }

      Lang.use(a.length > 1 ? a[1] : "en");
      os = new PhoneOS();
      Path data = Files.createDirectories(Device.get().dataDir().resolve("niamania"));
      // From before there were finer steps.
      Files.writeString(data.resolve("settings.json"), "{\"speed\":7,\"volume\":3,\"ticks\":true,\"delay\":12}");
      Shelf first = new Shelf(data);
      pack(first, home, "a", 5, chart("Apple", "Apple", "Zed", "Hard", 4, 100));
      pack(first, home, "b", 9, chart("Bird", "Bird", "Yan", "Easy", 4, 400), chart("Bird", "Bird", "Yan", "Mad", 7, 60), chart("Bird", "Bird", "Yan", "Soft", 7, 300));
      pack(first, home, "c", 1, chart("Cat", "Cat", "Xu", "Normal", 7, 200));
      pack(first, home, "d", 3, chart("Natsu", "\u590F", "Aki", "Normal", 5, 250));
      Method u = PhoneOS.class.getDeclaredMethod("unlock");
      u.setAccessible(true);
      u.invoke(os);
      draw(60);
      os.setInstalled("niamania", true);
      os.openApp("niamania");
      draw(130);
      Object open = of(os, "open");
      Method m = open.getClass().getDeclaredMethod("app");
      m.setAccessible(true);
      app = (BeatApp)m.invoke(open);
      draw(20);
      check("old settings are taken over", (Double)saved("pace") == 7.0 && (Integer)saved("loud") == 30 && (Integer)saved("click") == 50 && (Integer)saved("delay") == 12);
      check("by name", listed().equals("ABC\u590F"));
      SHOTS.add(draw(3));
      String[] orders = {"\u590FCBA", "B\u590FCA", "ABC\u590F", "BA\u590FC", "ABC\u590F"};
      String[] names = {"by artist", "easiest first", "nothing played yet: by name", "just added", "and by name again"};
      for (int i = 0; i < orders.length; i++) {
         tap(400.0F, 208.0F);
         check(names[i] + " " + listed(), listed().equals(orders[i]));
      }

      tap(430.0F, 264.0F);
      check("only seven lanes " + listed(), (Integer)saved("only") == 7 && listed().equals("BC"));
      SHOTS.add(draw(3));
      tap(200.0F, 350.0F);
      check("the levels of the open song too", of(app, "page").toString().equals("SONG") && (Integer)of(app, "songLanes") == 7);
      tap(390.0F, 112.0F);
      SHOTS.add(draw(3));
      tap(60.0F, 444.0F);
      SHOTS.add(draw(3));
      check("all of its levels, lanes together, easiest first", (Integer)of(app, "songLanes") == 0
         && ((Shelf.Song)of(app, "song")).levels().stream().map(Shelf.Level::version).toList().equals(List.of("Easy", "Soft", "Mad")));
      os.back();
      draw(3);
      tap(110.0F, 264.0F);
      tap(50.0F, 264.0F);
      check("favourites " + listed(), listed().equals("B"));
      tap(50.0F, 264.0F);
      check("no typing before the field is tapped", !app.wantsText());
      tap(150.0F, 208.0F);
      check("typing", app.wantsText());
      os.typed("natsu");
      draw(3);
      check("found by the name in our letters " + listed(), listed().equals("\u590F"));
      SHOTS.add(draw(3));
      for (int i = 0; i < 5; i++) {
         os.key(Keys.BACKSPACE);
      }

      os.typed("BEACH yan");
      check("every word counts, also tags " + listed(), listed().equals("B"));
      os.typed("q");
      check("nothing found", listed().isEmpty());
      SHOTS.add(draw(3));
      os.back();
      draw(2);
      check("back ends typing first", !app.wantsText() && of(app, "query").equals("BEACH yanq"));
      os.back();
      draw(2);
      check("then the search", of(app, "query").equals("") && listed().length() == 4);

      tap(390.0F, 140.0F);
      SHOTS.add(draw(3));
      Field scroll = BeatApp.class.getDeclaredField("scroll");
      scroll.setAccessible(true);
      scroll.set(app, 440.0F);
      SHOTS.add(draw(3));
      // The speed's row is 454 down.
      float down = (Float)scroll.get(app);
      float y = 388.0F + 454.0F - down;
      tap(456.0F, y + 62.0F);
      check("one step up " + saved("pace"), Math.abs((Double)saved("pace") - 7.1) < 1.0E-9);
      os.press(150.0F, y + 60.0F);
      os.drag(416.0F, y + 200.0F);
      check("slid to its end, the list stays " + saved("pace"), (Double)saved("pace") == 15.0 && (Float)scroll.get(app) == down);
      os.drag(96.0F + 160.0F, y + 60.0F);
      os.release(96.0F + 160.0F, y + 60.0F);
      check("and back to the middle", (Double)saved("pace") == 8.0);
      tap(56.0F, y + 94.0F + 62.0F);
      check("the song's loudness in ones " + saved("loud"), (Integer)saved("loud") == 29);
      tap(96.0F, y + 188.0F + 60.0F);
      check("the click can be silent", (Integer)saved("click") == 0);
      tap(456.0F, y + 282.0F + 62.0F);
      check("the sound's delay in ones", (Integer)saved("delay") == 13);
      String file = Files.readString(data.resolve("settings.json"));
      check("it is kept", file.contains("\"pace\": 8.0") && file.contains("\"loud\": 29") && file.contains("\"click\": 0"));
      // The page of a pause, without a song that runs.
      os.back();
      draw(3);
      tap(200.0F, 350.0F);
      tap(200.0F, 480.0F);
      os.back();
      draw(3);
      check("a pause", of(app, "stage").toString().equals("PAUSED") && saved("played").toString().contains("="));
      SHOTS.add(draw(3));
      tap(416.0F, 690.0F + 94.0F + 60.0F);
      check("louder in the pause", (Integer)saved("loud") == 100 && of(app, "stage").toString().equals("PAUSED"));
      ((dev.ossphone.music.BeatSound)of(app, "sound")).close();
      BufferedImage out = new BufferedImage(PhoneOS.W * 5, PhoneOS.H * ((SHOTS.size() + 4) / 5), BufferedImage.TYPE_INT_RGB);
      for (int i = 0; i < SHOTS.size(); i++) {
         out.createGraphics().drawImage(SHOTS.get(i), i % 5 * PhoneOS.W, i / 5 * PhoneOS.H, null);
      }

      javax.imageio.ImageIO.write(out, "png", new java.io.File(a[0] + ".png"));
      System.exit(bad ? 1 : 0);
   }
}
