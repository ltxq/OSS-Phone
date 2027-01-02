package dev.ossphone.os;

import dev.ossphone.beat.Chart;
import dev.ossphone.beat.Play;
import dev.ossphone.beat.Shelf;
import dev.ossphone.music.BeatSound;
import dev.ossphone.os.apps.BeatApp;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** NiaMania without Minecraft: reading songs, scoring, and a whole go with the real player, without sound. Give the pictures' path. */
public final class BeatChecks {
   private static final String HEAD = "osu file format v14\r\n\r\n[General]\r\nAudioFilename: Song.WAV\r\nPreviewTime: 1000\r\nMode: %d\r\n\r\n[Metadata]\r\nTitle:Plain\r\nTitleUnicode:\u0E40\u0E1E\u0E25\u0E07\u0E17\u0E14\u0E2A\u0E2D\u0E1A\r\nArtist:Nobody\r\nCreator:Music\r\nVersion:%s\r\n\r\n[Difficulty]\r\nCircleSize:%d\r\nOverallDifficulty:5\r\nSliderMultiplier:1\r\n\r\n[Events]\r\n//Background\r\n0,0,\"bg.png\",0,0\r\n\r\n[TimingPoints]\r\n0,500,4,2,0,50,1,0\r\n4000,-50,4,2,0,50,0,0\r\n\r\n[HitObjects]\r\n";
   private static PhoneOS os;
   private static BeatApp app;
   private static boolean bad;
   private static final List<BufferedImage> SHOTS = new ArrayList<>();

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

   private static void tap(float x, float y) {
      os.press(x, y);
      os.release(x, y);
   }

   private static Object field(String name) throws Exception {
      Field f = BeatApp.class.getDeclaredField(name);
      f.setAccessible(true);
      return f.get(app);
   }

   private static byte[] wav(int seconds) {
      int n = seconds * 22050;
      ByteBuffer b = ByteBuffer.allocate(44 + n * 2).order(ByteOrder.LITTLE_ENDIAN);
      b.put("RIFF".getBytes()).putInt(36 + n * 2).put("WAVEfmt ".getBytes()).putInt(16).putShort((short)1).putShort((short)1).putInt(22050).putInt(44100).putShort((short)2).putShort((short)16);
      b.put("data".getBytes()).putInt(n * 2);
      return b.array();
   }

   private static byte[] png() throws IOException {
      BufferedImage p = new BufferedImage(640, 360, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = p.createGraphics();
      g.setPaint(new GradientPaint(0, 0, new Color(0xE8508A), 640, 360, new Color(0x3050D0)));
      g.fillRect(0, 0, 640, 360);
      g.dispose();
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      javax.imageio.ImageIO.write(p, "png", out);
      return out.toByteArray();
   }

   private static String lanes() {
      StringBuilder s = new StringBuilder(String.format(HEAD, 3, "Four Lanes", 4));
      int[] x = {64, 192, 320, 448};
      for (int i = 0; i < 16; i++) {
         s.append(x[i * 3 % 4]).append(",192,").append(1500 + i * 180).append(",1,0,0:0:0:0:\r\n");
      }

      s.append("64,192,4700,128,0,5400:0:0:0:0:\r\n448,192,4700,1,0,0:0:0:0:\r\n");
      return s.toString();
   }

   private static void reading() throws Exception {
      Chart c = Chart.read(lanes());
      check("lanes are read", c.lanes == 4 && c.notes.size() == 18 && !c.dealt && c.notes.get(1).lane() == 3 && c.notes.get(1).at() == 1680.0);
      check("a held one is held until its end", c.notes.stream().anyMatch(n -> n.hold() && n.lane() == 0 && n.end() == 5400.0));
      check("beats in a minute", Math.round(c.bpm) == 120);
      Chart d = Chart.read(String.format(HEAD, 0, "Dealt", 4) + "10,10,1000,1,0\r\n10,10,1050,1,0\r\n10,10,2000,2,0,L|1:1,2,100\r\n500,10,4000,2,0,L|1:1,1,100\r\n256,192,6000,12,0,7000\r\n");
      check("the others are dealt out", d.dealt && d.notes.size() == 5 && d.notes.get(1).lane() != d.notes.get(0).lane());
      check("a slider is as long as it takes", d.notes.get(2).end() == 3000.0 && d.notes.get(3).end() == 4250.0);
      check("a spinner too", d.notes.get(4).end() == 7000.0);
      boolean no = false;
      try {
         Chart.read("hello");
      } catch (IOException e) {
         no = true;
      }

      check("other text is refused", no);
      check("nonsense in it is left out", Chart.read(String.format(HEAD, 3, "x", 4) + "a,b,c\r\n64,1,NaN,1,0\r\n64,1,1e99,1,0\r\n64,1,100,1,0\r\n").notes.size() == 1);
   }

   private static void scoring() throws Exception {
      Chart c = Chart.read(lanes());
      Play p = new Play(c, true);
      for (double t = 0.0; t < 6000.0; t += 7.0) {
         p.step(t);
      }

      check("by itself all is perfect", p.over() && p.score() == 1_000_000 && p.longest == 19 && p.exact() == 1.0);
      Play q = new Play(c, false);
      q.step(9000.0);
      check("nothing pressed, all missed", q.over() && q.score() == 0 && q.marks[Play.Mark.MISS.ordinal()] == 19 && q.grade().equals("D"));
      Play r = new Play(c, false);
      Chart.Note n = c.notes.get(0);
      check("far too early hits nothing", !r.down(n.lane(), n.at() - 400.0) && r.last == null);
      r.down(n.lane(), n.at() + 60.0);
      check("a little late is less", r.last == Play.Mark.GOOD && r.lastOff == 60.0);
      Play h = new Play(c, false);
      h.step(4600.0);
      h.down(0, 4700.0);
      h.up(0, 4900.0);
      check("let go too early", h.last == Play.Mark.MISS);
   }

   private static void files(Path dir) throws Exception {
      Path osz = dir.resolve("song.osz");
      try (ZipOutputStream z = new ZipOutputStream(Files.newOutputStream(osz), StandardCharsets.UTF_8)) {
         for (Object[] e : new Object[][]{{"a [Four].osu", lanes().getBytes(StandardCharsets.UTF_8)}, {"song.wav", wav(8)}, {"BG.png", png()}, {"../../evil.txt", "x".getBytes()},
            {"evil.osu", lanes().replace("Song.WAV", "../../evil.mp3").getBytes(StandardCharsets.UTF_8)}, {"../../evil.mp3", "x".getBytes()}}) {
            z.putNextEntry(new ZipEntry((String)e[0]));
            z.write((byte[])e[1]);
            z.closeEntry();
         }
      }

      Shelf s = new Shelf(dir.resolve("in/niamania"));
      s.add(osz);
      s.scan();
      check("a packed song is put in", s.songs().size() == 1 && s.songs().get(0).title().startsWith("\u0E40") && s.songs().get(0).picture() != null);
      Path root = dir.resolve("in/niamania/songs");
      try (var all = Files.walk(dir)) {
         check("nothing lands outside its folder", all.filter(Files::isRegularFile).filter(f -> !f.equals(osz)).allMatch(f -> f.startsWith(root)));
      }

      s.add(osz);
      s.scan();
      check("twice is once", s.songs().size() == 1);
      Path broken = Files.write(dir.resolve("bad.osz"), new byte[]{1, 2, 3});
      boolean no = false;
      try {
         s.add(broken);
      } catch (IOException e) {
         no = true;
      }

      check("a broken one is refused", no);
      s.remove(s.songs().get(0));
      s.scan();
      check("and it can be removed", s.songs().isEmpty());
   }

   private static byte[] shape(int w, int h, Color c, boolean round) throws IOException {
      BufferedImage p = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
      Graphics2D g = p.createGraphics();
      Ui.quality(g);
      g.setColor(c);
      if (round) {
         g.fillOval(2, h - w + 2, w - 4, w - 4);
      } else {
         g.fillRect(0, 0, w, h);
      }

      g.dispose();
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      javax.imageio.ImageIO.write(p, "png", out);
      return out.toByteArray();
   }

   private static Path osk(Path to) throws IOException {
      String ini = "\uFEFF[General]\r\nName: Test Skin // mine\r\nAuthor: Someone\r\nVersion: 2.5\r\n[Fonts]\r\nComboPrefix: num\\c\r\nComboOverlap: 2\r\n[Mania]\r\nKeys: 7\r\nColumnWidth: 20,20,20,20,20,20,20\r\n"
         + "[Mania]\r\nKeys: 4\r\nColumnWidth: 40,40,40,40\r\nColumnSpacing: 2,2,2\r\nHitPosition: 420\r\nColour1: 20,30,60,255\r\nNoteImage0: Notes\\Red.png\r\nNoteImage0L: notes/long\r\nNoteImage1: ../../../secret\r\n";
      try (ZipOutputStream z = new ZipOutputStream(Files.newOutputStream(to), StandardCharsets.UTF_8)) {
         List<Object[]> all = new ArrayList<>(List.of(new Object[]{"My Skin/skin.ini", ini.getBytes(StandardCharsets.UTF_8)},
            new Object[]{"My Skin/notes/red@2x.png", shape(160, 160, Color.RED, true)}, new Object[]{"My Skin/mania-note2.png", shape(80, 80, Color.GREEN, true)},
            new Object[]{"My Skin/Notes/Long.png", shape(80, 20000, new Color(255, 120, 120, 160), false)}, new Object[]{"My Skin/mania-key1.png", shape(80, 96, new Color(90, 90, 110), true)},
            new Object[]{"My Skin/mania-key1D.png", shape(80, 96, Color.WHITE, true)}, new Object[]{"My Skin/mania-hit300g-0.png", shape(150, 40, Color.CYAN, false)},
            new Object[]{"My Skin/lightingN.png", shape(120, 120, Color.WHITE, true)}, new Object[]{"My Skin/mania-key2.png", new byte[]{1, 2, 3}}));
         for (int i = 0; i < 10; i++) {
            all.add(new Object[]{"My Skin/num/c-" + i + ".png", shape(30, 50, Color.getHSBColor(i / 10.0F, 0.6F, 1.0F), false)});
         }

         for (Object[] e : all) {
            z.putNextEntry(new ZipEntry((String)e[0]));
            z.write((byte[])e[1]);
            z.closeEntry();
         }
      }

      return to;
   }

   private static void skins(Path dir) throws Exception {
      Path in = dir.resolve("skins");
      dev.ossphone.beat.Skin.Info i = dev.ossphone.beat.Skin.add(in, osk(dir.resolve("a.osk")));
      check("a skin is put in, by its name", i.name().equals("Test Skin") && i.author().equals("Someone") && dev.ossphone.beat.Skin.list(in).size() == 1);
      var four = dev.ossphone.beat.Skin.stage(i.file(), 4);
      check("its lanes are read", four.lanes.size() == 4 && four.width == 166.0F && four.line == 420.0F && four.lanes.get(0).ground.equals(new Color(20, 30, 60)));
      check("a picture of twice the dots is as large as the other", four.lanes.get(0).note.w == 80.0F && four.lanes.get(0).note.h == 80.0F);
      check("a very long one is cut", four.lanes.get(0).body.h == 4096.0F);
      check("what lies outside of it, or is broken, or missing, is left out", four.lanes.get(1).note == null && four.lanes.get(1).key == null && four.marks[4] == null);
      check("numbers from a folder", four.digits != null && four.overlap == 2.0F && four.marks[0] != null);
      var seven = dev.ossphone.beat.Skin.stage(i.file(), 7);
      check("other numbers of lanes have their own part", seven.width == 140.0F && seven.line == 402.0F && seven.lanes.get(1).note != null && seven.lanes.get(3).note == null);
      Path other = dir.resolve("b.osk");
      BufferedImage gray = new BufferedImage(40, 10, BufferedImage.TYPE_BYTE_GRAY);
      gray.getRaster().setSamples(0, 0, 40, 10, 0, java.util.Collections.nCopies(400, 128).stream().mapToInt(v -> v).toArray());
      ByteArrayOutputStream png = new ByteArrayOutputStream();
      javax.imageio.ImageIO.write(gray, "png", png);
      try (ZipOutputStream z = new ZipOutputStream(Files.newOutputStream(other))) {
         String ini = "[General]\nVersion: 2.4\n[Mania]\nKeys: 4\nColumnWidth: 60,50,x,30\nColumnWidth: 55,45\nHitPosition: 1000\nhitposition: 300\nNoteImage0: n@2x\n"
            + "NoteImage1: move\nColour1: 9,9\nColour2: 0,0,0,0\nKeys: 5\nColumnWidth: 20,20,20,20,20\n[Mania]\nKeys: 4\nHitPosition: 250\n";
         for (Object[] e : new Object[][]{{"skin.ini", ini.getBytes(StandardCharsets.UTF_16)}, {"n@2x.png", png.toByteArray()}, {"move.png", shape(9, 9, Color.RED, false)},
            {"move-0.png", shape(20, 10, Color.RED, false)}, {"move-1.png", shape(30, 10, Color.RED, false)}, {"mania-note1L.png", shape(40, 1, Color.RED, false)}}) {
            z.putNextEntry(new ZipEntry((String)e[0]));
            z.write((byte[])e[1]);
            z.closeEntry();
         }
      }

      var odd = dev.ossphone.beat.Skin.stage(other, 4);
      check("a list is changed from its start, no number is 0", odd.lanes.get(0).width == 55.0F && odd.lanes.get(1).width == 45.0F && odd.lanes.get(2).width == 4.0F && odd.lanes.get(3).width == 30.0F);
      check("notes are as high as in the narrowest lane", odd.noteWide == 4.0F);
      check("commands with their capitals, the first part for so many lanes", odd.line == 480.0F && dev.ossphone.beat.Skin.stage(other, 5).width == 100.0F);
      check("a name with @2x in it", odd.lanes.get(0).note.w == 20.0F);
      check("what moves goes before what stands still", odd.lanes.get(1).note.w == 20.0F && odd.lanes.get(1).note.now(17.0, 16.0).w == 30.0F);
      check("grays stay as they are", (odd.lanes.get(0).note.at(40, 10).getRGB(5, 5) & 255) == 128);
      check("a wrong color is left out", odd.lanes.get(0).ground.equals(Color.BLACK) && odd.lanes.get(1).ground.getAlpha() == 0);
      check("bodies are pulled before 2.5, and lines at the right are new in 2.4", odd.lanes.get(0).pulled && odd.lanes.get(0).lineRight == 2.0F);
      check("nothing for other numbers of lanes", !dev.ossphone.beat.Skin.stage(i.file(), 9).any() || dev.ossphone.beat.Skin.stage(i.file(), 9).lanes.size() == 9);
      boolean no = false;
      try {
         dev.ossphone.beat.Skin.add(in, dir.resolve("song.osz"));
      } catch (IOException e) {
         no = true;
      }

      check("a song is no skin", no && dev.ossphone.beat.Skin.list(in).size() == 1);
   }

   private static void set(String name, int v) throws Exception {
      Field f = field("saved").getClass().getDeclaredField(name);
      f.setAccessible(true);
      f.set(field("saved"), v);
   }

   /** Every shape on the page of the settings, and a go with a skin. */
   private static void looks(Path home) throws Exception {
      for (int i = 1; i < 5; i++) {
         set("shape", i);
         set("surface", i % 3);
         set("paint", i);
         SHOTS.add(draw(2));
      }

      set("shape", 0);
      set("surface", 0);
      set("paint", 0);
      Path skins = Device.get().dataDir().resolve("niamania/skins");
      String id = dev.ossphone.beat.Skin.add(skins, home.resolve("files/a.osk")).id();
      Field all = BeatApp.class.getDeclaredField("skins");
      all.setAccessible(true);
      all.set(app, dev.ossphone.beat.Skin.list(skins));
      tap(200.0F, 415.0F);
      draw(3);
      tap(200.0F, 388.0F + 82.0F + 30.0F);
      for (int i = 0; i < 300 && field("look") == null; i++) {
         draw(1);
      }

      check("a skin is chosen", field("look") != null && Files.readString(Device.get().dataDir().resolve("niamania/settings.json")).contains(id));
      SHOTS.add(draw(3));
      os.back();
      os.back();
      draw(3);
      tap(400.0F, 380.0F);
      draw(2);
      // The one that was read last is for another number of lanes.
      for (Object[] e : new Object[][]{{"look", dev.ossphone.beat.Skin.stage(home.resolve("files/a.osk"), 1)}, {"lookOf", "x/1"}}) {
         Field f = BeatApp.class.getDeclaredField((String)e[0]);
         f.setAccessible(true);
         f.set(app, e[1]);
      }

      tap(200.0F, 460.0F);
      Play play = (Play)field("play");
      boolean shot = false;
      long slow = 0L;
      BeatSound sound = (BeatSound)field("sound");
      for (int i = 0; i < 3000 && !field("stage").toString().equals("OVER"); i++) {
         long t = System.nanoTime();
         draw(1);
         slow = i > 60 ? Math.max(slow, System.nanoTime() - t - 6_000_000L) : 0L;
         if (!shot && field("stage").toString().equals("RUNS") && sound.at(System.nanoTime()) > 4000.0) {
            shot = true;
            SHOTS.add(draw(1));
         }

         if (SHOTS.size() == 15 && sound.at(System.nanoTime()) > 5000.0) {
            SHOTS.add(draw(1));
         }
      }

      System.out.printf("with a skin the slowest picture took %.1f ms%n", slow / 1.0E6);
      check("a song is played with the skin, by itself", play.score() == 1_000_000 && field("stage").toString().equals("OVER"));
      os.back();
      draw(2);
      tap(400.0F, 380.0F);
      Field f = field("saved").getClass().getDeclaredField("skin");
      f.setAccessible(true);
      f.set(field("saved"), "");
      tap(462.0F, 110.0F);
      draw(5);
   }

   public static void main(String[] a) throws Exception {
      Path home = Files.createTempDirectory("ossphone-beat");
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

      reading();
      scoring();
      files(Files.createDirectories(home.resolve("files")));
      skins(home.resolve("files"));
      check("keys and signs", Keys.of('D') == 7 && Keys.letter(7) == 'D' && Keys.of(';') == 51 && Keys.letter(Keys.SPACE) == ' ' && Keys.letter(Keys.ESCAPE) == 0);

      Lang.use(a.length > 1 ? a[1] : "en");
      os = new PhoneOS();
      Path data = Files.createDirectories(Device.get().dataDir().resolve("niamania"));
      // Without sound.
      Files.writeString(data.resolve("settings.json"), "{\"speed\":5,\"volume\":0}");
      Method u = PhoneOS.class.getDeclaredMethod("unlock");
      u.setAccessible(true);
      u.invoke(os);
      draw(60);
      os.setInstalled("niamania", true);
      os.openApp("niamania");
      draw(120);
      Field open = PhoneOS.class.getDeclaredField("open");
      open.setAccessible(true);
      Method m = open.get(os).getClass().getDeclaredMethod("app");
      m.setAccessible(true);
      app = (BeatApp)m.invoke(open.get(os));
      SHOTS.add(draw(3));
      Shelf shelf = (Shelf)field("shelf");
      shelf.add(home.resolve("files/song.osz"));
      shelf.scan();
      draw(60);
      SHOTS.add(draw(3));
      check("no lane keys in the list", !os.plays(Keys.of('D')));
      tap(200.0F, 350.0F);
      draw(60);
      SHOTS.add(draw(3));
      BeatSound sound = (BeatSound)field("sound");
      for (int i = 0; i < 1500 && sound.state() != BeatSound.State.PLAYING && sound.state() != BeatSound.State.FAILED; i++) {
         Thread.sleep(10L);
      }

      check("the song is heard as a sample: " + sound.state(), sound.state() == BeatSound.State.PLAYING);
      tap(200.0F, 460.0F);
      draw(3);
      check("lane keys while playing", os.plays(Keys.of('D')) && !os.plays(Keys.of('G')));
      Play play = (Play)field("play");
      java.util.Set<Chart.Note> pressed = new java.util.HashSet<>();
      Method lane = BeatApp.class.getDeclaredMethod("lane", int.class, boolean.class, long.class);
      lane.setAccessible(true);
      os.held(Keys.of('D'), true);
      check("a key presses its lane", ((boolean[])field("down"))[0]);
      os.held(Keys.of('D'), false);
      java.util.Set<Chart.Note> done = new java.util.HashSet<>();
      double was = Double.NaN;
      long wasAt = 0L;
      double worst = 0.0;
      long slow = 0L;
      boolean paused = false;
      for (int i = 0; i < 6000 && !field("stage").toString().equals("OVER"); i++) {
         long t = System.nanoTime();
         if (field("stage").toString().equals("RUNS")) {
            double now = sound.at(t);
            if (!Double.isNaN(was) && now > 300.0) {
               worst = Math.max(worst, Math.abs(now - was - (t - wasAt) / 1.0E6));
            }

            was = now;
            wasAt = t;
            // Like in the game, a press counts from when it was done, however long the computer was busy since. What
            // is heard once more after a pause is not played.
            double from = (Double)field("resumeAt");
            for (Chart.Note n : play.chart.notes) {
               double at = Math.max(n.at(), from);
               double end = Math.max(at + 1.0, n.end() + (n.hold() ? 0.0 : 70.0));
               if (now >= at && at < n.at() + 100.0 && done.add(n)) {
                  lane.invoke(app, n.lane(), true, t - (long)((now - at) * 1.0E6));
                  pressed.add(n);
               }

               if (now >= end && pressed.remove(n)) {
                  lane.invoke(app, n.lane(), false, t - (long)((now - end) * 1.0E6));
               }
            }

            if (!paused && now > 3300.0) {
               paused = true;
               SHOTS.add(draw(1));
               os.back();
               draw(20);
               check("Escape makes a pause", field("stage").toString().equals("PAUSED") && !os.plays(Keys.of('D')));
               SHOTS.add(draw(2));
               pressed.clear();
               tap(250.0F, 465.0F);
               was = Double.NaN;
            }

            if (now > 4950.0 && SHOTS.size() == 5) {
               SHOTS.add(draw(1));
            }
         }

         long f = System.nanoTime();
         BufferedImage b = new BufferedImage(PhoneOS.W, PhoneOS.H, BufferedImage.TYPE_INT_RGB);
         Graphics2D g = b.createGraphics();
         long from = System.nanoTime();
         os.stateHash();
         os.render(g, -1000.0F, -1000.0F);
         slow = Math.max(slow, i > 100 ? System.nanoTime() - from : 0L);
         g.dispose();
         Thread.sleep(1L);
      }

      System.out.printf("clock jumped at most %.2f ms, slowest picture %.1f ms, score %d, marks %s, off %.1f ms%n", worst, slow / 1.0E6, play.score(), java.util.Arrays.toString(play.marks), play.off());
      check("the song's clock is even", worst < 6.0);
      check("the whole song was played", field("stage").toString().equals("OVER") && play.marks[4] == 0 && play.exact() > 0.9);
      SHOTS.add(draw(3));
      String[] same = new String[2];
      Lang.names(() -> same[0] = Lang.t("OK"));
      Lang.written(() -> same[1] = Lang.t("Settings"));
      check("names are not translated", same[0].equals("OK") && (a.length < 2 || a[1].equals("en") || !same[1].equals("Settings")) && !(a.length > 1 && a[1].equals("th") && Lang.t("OK").equals("OK")));
      check("the best is kept", Files.isRegularFile(data.resolve("best.json")));
      os.back();
      draw(20);
      SHOTS.add(draw(3));
      tap(462.0F, 110.0F);
      draw(10);
      SHOTS.add(draw(3));
      looks(home);
      Field scroll = BeatApp.class.getDeclaredField("scroll");
      scroll.setAccessible(true);
      scroll.set(app, 2000.0F);
      draw(3);
      tap(126.0F, 388.0F + 1108.0F - (Float)scroll.get(app) + 30.0F);
      draw(3);
      SHOTS.add(draw(3));
      os.key(Keys.of('A'));
      os.key(Keys.of('F'));
      draw(3);
      check("keys are chosen, and change places", Files.readString(data.resolve("settings.json")).contains("\"4\": \"AFJK\""));
      sound.close();
      int n = SHOTS.size();
      BufferedImage out = new BufferedImage(PhoneOS.W * 5, PhoneOS.H * ((n + 4) / 5), BufferedImage.TYPE_INT_RGB);
      for (int i = 0; i < n; i++) {
         out.createGraphics().drawImage(SHOTS.get(i), i % 5 * PhoneOS.W, i / 5 * PhoneOS.H, null);
      }

      javax.imageio.ImageIO.write(out, "png", new java.io.File(a[0] + ".png"));
      System.exit(bad ? 1 : 0);
   }
}
