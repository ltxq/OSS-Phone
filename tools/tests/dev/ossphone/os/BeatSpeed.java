package dev.ossphone.os;

import dev.ossphone.beat.Shelf;
import dev.ossphone.beat.Skin;
import dev.ossphone.os.apps.BeatApp;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * How long NiaMania takes for its pictures in a busy song, drawn like the phone's screen. Give a skin, or "-", and the
 * scale; then a file for the last picture or "-", the lanes, how many notes come in a second, and the shape and the
 * surface of one's own notes. With -Dwhere=1 it says what takes the time.
 */
public final class BeatSpeed {
   private static BeatApp app;

   private static Field of(Class<?> c, String name) throws Exception {
      Field f = c.getDeclaredField(name);
      f.setAccessible(true);
      return f;
   }

   private static byte[] wav(int seconds) {
      int n = seconds * 22050;
      ByteBuffer b = ByteBuffer.allocate(44 + n * 2).order(ByteOrder.LITTLE_ENDIAN);
      b.put("RIFF".getBytes()).putInt(36 + n * 2).put("WAVEfmt ".getBytes()).putInt(16).putShort((short)1).putShort((short)1).putInt(22050).putInt(44100).putShort((short)2).putShort((short)16);
      b.put("data".getBytes()).putInt(n * 2);
      return b.array();
   }

   private static String crowd(int lanes, int each) {
      StringBuilder s = new StringBuilder("osu file format v14\n[General]\nAudioFilename: song.wav\nMode: 3\n[Metadata]\nTitle:Crowd\nArtist:x\nCreator:x\nVersion:x\n[Difficulty]\nCircleSize:" + lanes + "\nOverallDifficulty:5\nSliderMultiplier:1\n[TimingPoints]\n0,500,4,2,0,50,1,0\n[HitObjects]\n");
      java.util.Random r = new java.util.Random(4);
      // Chords of up to all lanes, and one in six is held.
      double step = 1000.0 * (lanes + 1) / 2.0 / each;
      double[] free = new double[lanes];
      for (double t = 1500.0; t < 12_500.0; t += step) {
         int n = 1 + r.nextInt(lanes);
         for (int i = 0; i < n; i++) {
            int l = r.nextInt(lanes);
            if (free[l] >= t) {
               continue;
            }

            boolean hold = r.nextInt(6) == 0;
            free[l] = t + (hold ? step * 2.5 : 0.0);
            s.append((l * 2 + 1) * 256 / lanes).append(",192,").append((int)t).append(hold ? ",128,0," + (int)free[l] + ":0:0:0:0:\n" : ",1,0,0:0:0:0:\n");
         }
      }

      return s.toString();
   }

   private static String chart() {
      StringBuilder s = new StringBuilder("osu file format v14\n[General]\nAudioFilename: song.wav\nMode: 3\n[Metadata]\nTitle:Busy\nArtist:x\nCreator:x\nVersion:4K\n[Difficulty]\nCircleSize:4\nOverallDifficulty:5\nSliderMultiplier:1\n[TimingPoints]\n0,500,4,2,0,50,1,0\n[HitObjects]\n");
      int[] x = {64, 192, 320, 448};
      java.util.Random r = new java.util.Random(4);
      for (int t = 1500; t < 19000; t += 95) {
         int i = r.nextInt(4);
         if (t / 95 % 8 == 0) {
            s.append(x[i]).append(",192,").append(t).append(",128,0,").append(t + 80).append(":0:0:0:0:\n");
         } else {
            s.append(x[i]).append(",192,").append(t).append(",1,0,0:0:0:0:\n");
         }
      }

      return s.toString();
   }

   public static void main(String[] a) throws Exception {
      Path home = Files.createTempDirectory("ossphone-speed");
      System.setProperty("ossphone.data", home.resolve("data").toString());
      System.setProperty("ossphone.photos", Files.createDirectories(home.resolve("photos")).toString());
      System.setProperty("ossphone.beat.dir", home.resolve("web").toString());
      Object l = net.fabricmc.loader.api.FabricLoader.getInstance();
      for (Field f : l.getClass().getDeclaredFields()) {
         if (f.getType() == Path.class && f.getName().equals("configDir")) {
            f.setAccessible(true);
            f.set(l, Files.createDirectories(home.resolve("config")));
         }
      }

      float scale = Float.parseFloat(a[1]);
      Path osz = home.resolve("busy.osz");
      try (ZipOutputStream z = new ZipOutputStream(Files.newOutputStream(osz))) {
         z.putNextEntry(new ZipEntry("a.osu"));
         z.write((a.length > 4 ? crowd(Integer.parseInt(a[3]), Integer.parseInt(a[4])) : chart()).getBytes(StandardCharsets.UTF_8));
         z.closeEntry();
         z.putNextEntry(new ZipEntry("song.wav"));
         z.write(wav(21));
         z.closeEntry();
      }

      PhoneOS os = new PhoneOS();
      Path data = Files.createDirectories(Device.get().dataDir().resolve("niamania"));
      String skin = a[0].equals("-") ? "" : Skin.add(data.resolve("skins"), Path.of(a[0])).id();
      Files.writeString(data.resolve("settings.json"), new com.google.gson.Gson().toJson(java.util.Map.of("pace", Double.parseDouble(System.getProperty("pace", "6")), "loud", 0, "click", 0, "skin", skin, "shape", a.length > 5 ? Integer.parseInt(a[5]) : 0, "surface", a.length > 6 ? Integer.parseInt(a[6]) : 0)));
      Method u = PhoneOS.class.getDeclaredMethod("unlock");
      u.setAccessible(true);
      u.invoke(os);
      os.setInstalled("niamania", true);
      os.openApp("niamania");
      BufferedImage b = new BufferedImage(Math.round(PhoneOS.W * scale), Math.round(PhoneOS.H * scale), BufferedImage.TYPE_INT_RGB);
      for (int i = 0; i < 150; i++) {
         draw(os, b, scale);
         Thread.sleep(5L);
      }

      Object open = of(PhoneOS.class, "open").get(os);
      Method m = open.getClass().getDeclaredMethod("app");
      m.setAccessible(true);
      app = (BeatApp)m.invoke(open);
      Shelf shelf = (Shelf)of(BeatApp.class, "shelf").get(app);
      shelf.add(osz);
      shelf.scan();
      Shelf.Song song = shelf.songs().get(0);
      of(BeatApp.class, "song").set(app, song);
      Method begin = BeatApp.class.getDeclaredMethod("begin", Shelf.Level.class, dev.ossphone.beat.Mods.class);
      begin.setAccessible(true);
      begin.invoke(app, song.levels().get(0), dev.ossphone.beat.Mods.of(dev.ossphone.beat.Mod.AUTO));
      where();
      int[] before = new int[b.getWidth() * b.getHeight()];
      int[] now = ((DataBufferInt)b.getRaster().getDataBuffer()).getData();
      long[] took = new long[20000];
      int n = 0;
      long rows = 0L;
      var threads = (com.sun.management.ThreadMXBean)java.lang.management.ManagementFactory.getThreadMXBean();
      long bytes = 0L;
      long busy = 0L;
      for (int i = 0; i < 20000 && !of(BeatApp.class, "stage").get(app).toString().equals("OVER"); i++) {
         boolean runs = of(BeatApp.class, "stage").get(app).toString().equals("RUNS");
         long had = threads.getCurrentThreadAllocatedBytes();
         long cpu = threads.getCurrentThreadCpuTime();
         long t = System.nanoTime();
         draw(os, b, scale);
         t = System.nanoTime() - t;
         // Whatever else the computer does is not in it.
         busy += runs ? threads.getCurrentThreadCpuTime() - cpu : 0L;
         if (runs) {
            bytes += threads.getCurrentThreadAllocatedBytes() - had;
            took[n++] = t;
         }

         int w = b.getWidth();
         for (int y = 0; y + 16 <= b.getHeight(); y += 16) {
            if (Arrays.mismatch(before, y * w, (y + 16) * w, now, y * w, (y + 16) * w) >= 0) {
               System.arraycopy(now, y * w, before, y * w, 16 * w);
               rows += runs ? 16 : 0;
            }
         }

         Thread.sleep(3L);
      }

      long[] s = Arrays.copyOf(took, n);
      int over = 0;
      for (long v : s) {
         over += v > 7_000_000L ? 1 : 0;
      }

      Arrays.sort(s);
      System.out.printf("%s x%.2f: %d pictures, %.2f ms of work each, middle %.2f ms, 99%% %.2f, 99.9%% %.2f, slowest %.1f, over 7 ms: %d, %d KB each, %.0f%% of the rows are new%n", a[0].equals("-") ? "own" : "skin", scale, n, busy / 1.0E6 / n, s[n / 2] / 1.0E6, s[n * 99 / 100] / 1.0E6, s[n * 999 / 1000] / 1.0E6, s[n - 1] / 1.0E6, over, bytes / n / 1024, 100.0 * rows / n / b.getHeight());
      SEEN.entrySet().stream().sorted((x, y) -> y.getValue() - x.getValue()).limit(26).forEach(e -> System.out.printf("  %3d%% %s%n", e.getValue() * 100 / Math.max(1, samples), e.getKey()));
      if (a.length > 2 && !a[2].equals("-")) {
         javax.imageio.ImageIO.write(b, "png", new java.io.File(a[2]));
      }

      System.exit(0);
   }

   private static final java.util.Map<String, Integer> SEEN = new java.util.concurrent.ConcurrentHashMap<>();
   private static volatile boolean drawing;
   private static volatile int samples;

   /** Looks every other millisecond at where the drawing is. */
   private static void where() {
      if (System.getProperty("where") == null) {
         return;
      }

      Thread main = Thread.currentThread();
      Thread t = new Thread(() -> {
         while (true) {
            try {
               Thread.sleep(2L);
            } catch (InterruptedException e) {
               return;
            }

            if (!drawing) {
               continue;
            }

            java.util.Set<String> in = new java.util.LinkedHashSet<>();
            for (StackTraceElement e : main.getStackTrace()) {
               if (e.getClassName().startsWith("dev.ossphone.") && !e.getClassName().endsWith("BeatSpeed")) {
                  in.add(e.getClassName().replaceAll(".*\\.", "") + "." + e.getMethodName() + ":" + e.getLineNumber());
               }
            }

            if (!in.isEmpty()) {
               samples++;
               in.forEach(s -> SEEN.merge(s, 1, Integer::sum));
            }
         }
      });
      t.setDaemon(true);
      t.start();
   }

   private static void draw(PhoneOS os, BufferedImage b, float scale) {
      os.stateHash();
      Graphics2D g = b.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
      g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      g.scale(scale, scale);
      drawing = true;
      os.render(g, -1000.0F, -1000.0F);
      drawing = false;
      g.dispose();
   }
}
