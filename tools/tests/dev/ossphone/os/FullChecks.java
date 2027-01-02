package dev.ossphone.os;

import dev.ossphone.Offline;
import dev.ossphone.beat.Mod;
import dev.ossphone.beat.Mods;
import dev.ossphone.beat.Shelf;
import dev.ossphone.beat.Skin;
import dev.ossphone.os.apps.BeatApp;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * The apps in the whole window, without the game: each fills it, can be used and left again, and how long a picture takes.
 * Give a folder for pictures, then the part (apps or beat), then for beat a skin of one's own or nothing.
 */
public final class FullChecks {
   private static final int W = Integer.getInteger("w", 1920);
   private static final int H = Integer.getInteger("h", 1080);
   private static final BufferedImage IMAGE = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
   private static PhoneOS os;
   private static File out;
   private static boolean bad;

   private static void check(String what, boolean ok) {
      System.out.println((ok ? "PASS " : "FAIL ") + what);
      bad |= !ok;
   }

   private static int pull;

   /** Each column of the ground takes a little, as in the game. */
   private static final class World extends DemoDevice {
      private final Thread painter = Thread.currentThread();
      private volatile int read;

      @Override
      public int[] map(int cx, int cz, int cols, int rows, int scale) {
         long end = System.nanoTime() + cols * rows * 400L;
         if (Thread.currentThread() == this.painter) {
            this.read += cols * rows;
         }

         int[] out = super.map(cx, cz, cols, rows, scale);
         while (System.nanoTime() < end) {
            Thread.onSpinWait();
         }

         return out;
      }
   }

   private static double draw() {
      if (pull > 0) {
         pull++;
         os.dragFull(1000 - pull * 1.5F, 500 - pull);
      }

      long t = System.nanoTime();
      if (!os.full()) {
         Offline.draw(os, -1000.0F, -1000.0F);
         return 0.0;
      }

      float k = os.fullScale(W, H);
      os.stateHash();
      Graphics2D g = IMAGE.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
      g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      g.setClip(0, 0, W, H);
      g.scale(k, k);
      os.renderFull(g, W / k, H / k, -1000.0F, -1000.0F);
      g.dispose();
      return (System.nanoTime() - t) / 1.0E6;
   }

   private static void run(double secs) throws Exception {
      for (long end = System.nanoTime() + (long)(secs * 1.0E9); System.nanoTime() < end;) {
         draw();
         Thread.sleep(4L);
      }
   }

   private static volatile boolean drawing;

   /** With -Dwhere=1: where the drawing is, looked at every millisecond. */
   private static Runnable where() {
      if (System.getProperty("where") == null) {
         return () -> {
         };
      }

      Map<String, Integer> seen = new java.util.HashMap<>();
      Thread me = Thread.currentThread();
      int[] looks = new int[1];
      boolean[] end = new boolean[1];
      Thread spy = new Thread(() -> {
         while (!end[0]) {
            if (drawing) {
               java.util.Set<String> once = new java.util.HashSet<>();
               for (StackTraceElement e : me.getStackTrace()) {
                  if (e.getClassName().startsWith("dev.ossphone") && !e.getClassName().endsWith("FullChecks")) {
                     once.add(e.getClassName().replaceAll(".*\\.", "") + "." + e.getMethodName() + ":" + e.getLineNumber());
                  }
               }

               looks[0]++;
               once.forEach(s -> seen.merge(s, 1, Integer::sum));
            }

            try {
               Thread.sleep(1L);
            } catch (InterruptedException e) {
               return;
            }
         }
      });
      spy.setDaemon(true);
      spy.start();
      return () -> {
         end[0] = true;
         seen.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(Integer.getInteger("where", 1) > 1 ? 45 : 14).forEach(e -> System.out.printf("   %3d%% %s%n", e.getValue() * 100 / Math.max(1, looks[0]), e.getKey()));
      };
   }

   private static void time(String what, double secs) throws Exception {
      Runnable shown = where();
      var threads = java.lang.management.ManagementFactory.getThreadMXBean();
      long busy = threads.getCurrentThreadCpuTime();
      double[] all = new double[100000];
      int n = 0;
      for (long end = System.nanoTime() + (long)(secs * 1.0E9); System.nanoTime() < end;) {
         drawing = true;
         all[n++] = draw();
         drawing = false;
         Thread.sleep(2L);
      }

      double[] s = Arrays.copyOf(all, n);
      Arrays.sort(s);
      busy = threads.getCurrentThreadCpuTime() - busy;
      System.out.printf("TIME %-22s %4d pictures, work %.1f ms, middle %.1f ms, 95%% %.1f, slowest %.1f%n", what, n, busy / 1.0E6 / n, s[n / 2], s[n * 95 / 100], s[n - 1]);
      shown.run();
   }

   private static void shot(String name) throws Exception {
      draw();
      Offline.save(IMAGE, out, name);
   }

   private static void tap(double x, double y) throws Exception {
      float k = os.fullScale(W, H);
      os.pressFull((float)x / k, (float)y / k);
      os.releaseFull((float)x / k, (float)y / k);
      run(0.25);
   }

   private static byte[] png(int w, int h, Color a, Color b) throws Exception {
      BufferedImage p = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = p.createGraphics();
      g.setPaint(new GradientPaint(0, 0, a, w, h, b));
      g.fillRect(0, 0, w, h);
      g.dispose();
      ByteArrayOutputStream to = new ByteArrayOutputStream();
      javax.imageio.ImageIO.write(p, "png", to);
      return to.toByteArray();
   }

   private static void open(String id) throws Exception {
      os.goHome();
      run(0.6);
      os.setInstalled(id, true);
      os.openApp(id);
      run(1.2);
      os.setBig(true);
      run(1.2);
      check(id + " fills the window", os.big());
   }

   private static void leave(String id, int steps) throws Exception {
      for (int i = 0; i < steps && os.big(); i++) {
         os.back();
         run(0.1);
      }

      check(id + " is left again, and still open", !os.big() && Offline.get(os, "open") != null);
   }

   private static void apps(Path home) throws Exception {
      for (int i = 0; i < 40; i++) {
         Files.write(home.resolve("photos").resolve(String.format("2026-12-%02d_12.00.%02d.png", 1 + i % 28, i)), png(960, 540, Color.getHSBColor(i / 40.0F, 0.5F, 0.9F), Color.getHSBColor(i / 30.0F, 0.9F, 0.4F)));
      }

      open("photos");
      run(1.5);
      time("photos", 1.5);
      shot("photos");
      tap(W * 0.3, H * 0.6);
      run(0.8);
      shot("photo");
      time("photo", 1.5);
      os.pressFull(300, 500);
      os.dragFull(120, 500);
      run(0.1);
      os.releaseFull(60, 500);
      run(0.5);
      check("photos still works", os.big());
      leave("photos", 3);

      World world = new World();
      Device.set(world);
      open("maps");
      run(1.0);
      world.read = 0;
      time("maps", 1.0);
      shot("maps");
      os.pressFull(1000, 500);
      pull = 1;
      time("maps pulled", 2.0);
      pull = 0;
      os.releaseFull(900, 400);
      shot("maps-pulled");
      for (int i = 0; i < 2; i++) {
         os.scrollFull(800, 500, -1.0F);
         time("maps to a wider view", 1.0);
      }

      shot("maps-wide");
      System.out.println("columns of the world read by the painter: " + world.read);
      check("the painter never reads the world itself", world.read == 0);
      leave("maps", 3);

      for (String t : new String[]{"Shopping\n- milk\n- bread\nA longer line of text that goes on for a while so that one can see where it ends on a wide page, and a bit more after that.", "Second note\nhello", "Third\nworld"}) {
         dev.ossphone.os.apps.NotesApp.add(t);
      }

      open("notes");
      shot("notes-list");
      tap(W * 0.12, H * 0.33);
      run(0.5);
      shot("notes");
      time("notes", 1.5);
      os.typed("typed here ");
      run(0.3);
      shot("notes-typed");
      leave("notes", 4);

      pool();
   }

   private static void pool() throws Exception {
      open("pool");
      time("pool first page", 3.0);
      shot("pool-home");
      tap(W * 0.157, H * 0.477);
      run(5.0);
      shot("pool");

      time("pool", 2.0);
      leave("pool", 6);
   }

   private static byte[] wav(int seconds) {
      int n = seconds * 22050;
      ByteBuffer b = ByteBuffer.allocate(44 + n * 2).order(ByteOrder.LITTLE_ENDIAN);
      b.put("RIFF".getBytes()).putInt(36 + n * 2).put("WAVEfmt ".getBytes()).putInt(16).putShort((short)1).putShort((short)1).putInt(22050).putInt(44100).putShort((short)2).putShort((short)16);
      b.put("data".getBytes()).putInt(n * 2);
      return b.array();
   }

   private static String chart() {
      StringBuilder s = new StringBuilder("osu file format v14\n[General]\nAudioFilename: song.wav\nMode: 3\n[Metadata]\nTitle:Busy\nArtist:x\nCreator:x\nVersion:4K\n[Difficulty]\nCircleSize:4\nOverallDifficulty:5\n[Events]\n0,0,\"bg.png\",0,0\nVideo,1000,\"film.avi\"\n[TimingPoints]\n0,500,4,2,0,50,1,0\n[HitObjects]\n");
      java.util.Random r = new java.util.Random(4);
      for (int t = 1500; t < 14000; t += 70) {
         int x = new int[]{64, 192, 320, 448}[t / 70 * 3 % 4];
         s.append(x).append(",192,").append(t).append(t / 70 % 8 == 0 ? ",128,0," + (t + 180) + ":0:0:0:0:\n" : ",1,0,0:0:0:0:\n");
      }

      return s.toString();
   }

   private static Object field(Object of, String name) throws Exception {
      Field f = BeatApp.class.getDeclaredField(name);
      f.setAccessible(true);
      return f.get(of);
   }

   /** How far the video's pictures are from the song, and how many come. */
   private static void films(BeatApp app) throws Exception {
      dev.ossphone.music.BeatSound sound = (dev.ossphone.music.BeatSound)field(app, "sound");
      Field f = dev.ossphone.music.BeatSound.class.getDeclaredField("frames");
      f.setAccessible(true);
      Field last = dev.ossphone.comms.FriendPicture.class.getDeclaredField("lastTime");
      last.setAccessible(true);
      long from = sound.films();
      double[] off = new double[120];
      for (int i = 0; i < off.length; i++) {
         run(0.02);
         off[i] = sound.at(System.nanoTime()) - 1000.0 - last.getDouble(f.get(sound));
      }

      Arrays.sort(off);
      BufferedImage p = sound.film(sound.at(System.nanoTime()));
      System.out.printf("video %s: %d pictures in 2.4 s and more, behind the song by %.0f ms (%.0f to %.0f)%n", p == null ? "none" : p.getWidth() + "x" + p.getHeight(), sound.films() - from, off[60], off[3], off[116]);
      check("the video runs with the song", p != null && Math.abs(off[60]) < 90.0);
   }

   private static void beat(Path home, String skin) throws Exception {
      Path osz = home.resolve("busy.osz");
      String film = System.getProperty("film");
      try (ZipOutputStream z = new ZipOutputStream(Files.newOutputStream(osz))) {
         z.putNextEntry(new ZipEntry("film.avi"));
         z.write(film != null ? Files.readAllBytes(Path.of(film)) : "nothing that can be played, and longer than a beginning of sixty-four letters".getBytes());
         z.closeEntry();
         for (Object[] e : new Object[][]{{"a.osu", chart().getBytes(StandardCharsets.UTF_8)}, {"song.wav", wav(17)}, {"bg.png", png(1280, 720, new Color(0xE8508A), new Color(0x3050D0))}}) {
            z.putNextEntry(new ZipEntry((String)e[0]));
            z.write((byte[])e[1]);
            z.closeEntry();
         }
      }

      Path data = Files.createDirectories(Device.get().dataDir().resolve("niamania"));
      String id = skin.isEmpty() ? "" : Skin.add(data.resolve("skins"), Path.of(skin)).id();
      Files.writeString(data.resolve("settings.json"), new com.google.gson.Gson().toJson(Map.of("pace", 6.0, "loud", 0, "click", 0, "skin", id)));
      open("niamania");
      BeatApp app = (BeatApp)Offline.app(os);
      Shelf shelf = (Shelf)field(app, "shelf");
      shelf.add(osz);
      shelf.scan();
      run(0.5);
      shot("beat-shelf");
      Method go = BeatApp.class.getDeclaredMethod("open", Shelf.Song.class);
      go.setAccessible(true);
      go.invoke(app, shelf.songs().get(0));
      run(1.0);
      shot("beat-song");
      Method begin = BeatApp.class.getDeclaredMethod("begin", Shelf.Level.class, Mods.class);
      begin.setAccessible(true);
      begin.invoke(app, shelf.songs().get(0).levels().get(0), Mods.of(Mod.AUTO, Mod.LIFE));
      for (int i = 0; i < 1500 && !field(app, "stage").toString().equals("RUNS"); i++) {
         run(0.01);
      }

      check("a song runs", field(app, "stage").toString().equals("RUNS"));
      run(4.0);
      check("the video is there, if it can be played", shelf.songs().get(0).levels().get(0).film() != null == (film != null));
      if (film != null) {
         films(app);
      }

      shot("beat-play");
      time("beat", 3.0);
      os.setBig(false);
      run(0.6);
      check("it goes on on the phone", field(app, "stage").toString().equals("RUNS") && !os.full());
      os.setBig(true);
      run(0.8);
      double most = 0.0;
      for (long end = System.nanoTime() + 2_000_000_000L; System.nanoTime() < end; Thread.sleep(2L)) {
         most = Math.max(most, draw());
         if (((dev.ossphone.beat.Play)field(app, "play")).combo % 100 < 6) {
            Offline.save(IMAGE, out, "beat-hundred");
         }
      }

      os.back();
      run(0.3);
      check("it waits", field(app, "stage").toString().equals("PAUSED"));
      shot("beat-paused");
      Method on = BeatApp.class.getDeclaredMethod("resume");
      on.setAccessible(true);
      on.invoke(app);
      for (int i = 0; i < 3000 && !field(app, "stage").toString().equals("OVER"); i++) {
         run(0.01);
      }

      check("and is played to the end", field(app, "stage").toString().equals("OVER") && os.big());
      shot("beat-over");
      leave("niamania", 6);
   }

   public static void main(String[] a) throws Exception {
      out = new File(a[0]);
      Path home = Offline.home();
      os = Offline.phone();
      Thread.currentThread().setPriority(Thread.NORM_PRIORITY + 1);
      if (a[1].equals("apps")) {
         apps(home);
      } else if (a[1].equals("pool")) {
         pool();
      } else {
         beat(home, a.length > 2 ? a[2] : "");
      }

      System.exit(bad ? 1 : 0);
   }
}
