package dev.ossphone.os;

import dev.ossphone.beat.Chart;
import dev.ossphone.beat.Mod;
import dev.ossphone.beat.Mods;
import dev.ossphone.beat.Play;
import dev.ossphone.beat.Shelf;
import dev.ossphone.beat.Tempo;
import dev.ossphone.music.BeatSound;
import dev.ossphone.os.apps.BeatApp;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** The mods of NiaMania without Minecraft. "rules": what they do; else the pictures' path, a language and mods to play with the real player, without sound. */
public final class ModChecks {
   private static boolean bad;
   private static PhoneOS os;
   private static BeatApp app;
   private static final List<BufferedImage> SHOTS = new ArrayList<>();

   private static void check(String what, boolean ok) {
      System.out.println((ok ? "PASS " : "FAIL ") + what);
      bad |= !ok;
   }

   /** So many lanes, a note every 50 ms from 1 to 7 s, and held ones at the end. */
   private static String map(int mode, int lanes) {
      StringBuilder s = new StringBuilder("osu file format v14\n[General]\nAudioFilename: song.wav\nPreviewTime: 1000\nMode: " + mode + "\n[Metadata]\nTitle:Plain\nArtist:Nobody\nCreator:Music\nVersion:Test\n[Difficulty]\nCircleSize:" + lanes
         + "\nOverallDifficulty:5\nSliderMultiplier:1\n[Events]\n0,0,\"bg.png\",0,0\n[TimingPoints]\n0,500,4,2,0,50,1,0\n[HitObjects]\n");
      for (int i = 0; i < 120; i++) {
         s.append((i * 3 % lanes * 2 + 1) * 256 / lanes).append(",192,").append(1000 + i * 50).append(",1,0,0:0:0:0:\n");
      }

      for (int i = 0; i < lanes && mode == 3; i++) {
         s.append((i * 2 + 1) * 256 / lanes).append(",192,").append(7100 + i * 20).append(",128,0,7700:0:0:0:0:\n");
      }

      return s.toString();
   }

   private static boolean near(double a, double b) {
      return Math.abs(a - b) < 1.0E-6 * Math.max(1.0, Math.abs(b));
   }

   private static Play go(Chart c, Mods m, double off) {
      Play p = new Play(m.chart(c), m);
      // Like a player who is late by this much, and lets go in time.
      List<double[]> acts = new ArrayList<>();
      for (Chart.Note n : p.chart.notes) {
         acts.add(new double[]{n.at() + off, n.lane(), 1});
         acts.add(new double[]{n.hold() ? n.end() : n.at() + off + 20.0, n.lane(), 0});
      }

      acts.sort(java.util.Comparator.comparingDouble(a -> a[0]));
      for (double[] a : acts) {
         if (a[2] == 1) {
            p.down((int)a[1], a[0]);
         } else {
            p.up((int)a[1], a[0]);
         }
      }

      p.step(p.chart.length() + 3000.0);
      return p;
   }

   private static void rules() throws Exception {
      Mods m = Mods.of(Mod.HIDDEN, Mod.DOUBLE);
      check("they are written and read again", m.toString().equals("DT,HD") && Mods.read(m.toString()).equals(m));
      m.set(Mod.DOUBLE, 1.2);
      check("with what was chosen", m.toString().equals("DT=1.2,HD") && Mods.read("DT=1.2,HD").amount(Mod.DOUBLE) == 1.2 && m.codes().equals("DT 1.20\u00D7  HD"));
      m.set(Mod.HALF, Mod.HALF.usual);
      check("one pushes out what does not go with it", !m.has(Mod.DOUBLE) && m.has(Mod.HALF) && m.has(Mod.HIDDEN));
      check("nonsense is left out", Mods.read("DT=NaN,HT,XX,HD=5,,=,RD=-9e99,LANES,XK=77").toString().equals("DT,HD,RD,XK=9"));
      check("nothing is nothing", Mods.read(null).none() && Mods.read("").none() && Mods.read("x".repeat(9999)).none() && new Mods().worth() == 1.0);
      boolean pairs = true;
      double most = 1.0;
      for (Mod a : Mod.values()) {
         for (Mod b : Mod.values()) {
            pairs &= a.against(b) == b.against(a) && (a != b || !a.against(b));
         }
      }

      Random r = new Random(5);
      for (int i = 0; i < 20_000; i++) {
         Mods x = new Mods();
         for (int k = 0; k < 14; k++) {
            Mod o = Mod.values()[r.nextInt(Mod.values().length)];
            x.set(o, o.least + r.nextDouble() * (o.most - o.least));
         }

         most = Math.max(most, x.worth());
         pairs &= x.worth() > 0.0 && Mods.read(x.toString()).equals(x);
      }

      check("whatever is chosen is read again the same", pairs);
      check("no mods are worth more than a room takes: " + most, most < 2.0);

      Chart c = Chart.read(map(3, 4));
      check("mirrored", Mods.of(Mod.MIRROR).chart(c).notes.stream().filter(n -> n.at() == 1000.0).allMatch(n -> n.lane() == 3));
      Mods rd = Mods.of(Mod.RANDOM).dealt(new Random(1));
      check("shuffled the same for all with the same number, and really shuffled", rd.chart(c).notes.equals(Mods.read(rd.toString()).chart(c).notes) && !rd.chart(c).notes.equals(c.notes) && rd.chart(c).notes.size() == c.notes.size());
      check("no long ones left", Mods.of(Mod.HOLD_OFF).chart(c).notes.stream().noneMatch(Chart.Note::hold));
      Chart in = Mods.of(Mod.INVERT).chart(c);
      check("long ones everywhere, never into the next", in.notes.stream().filter(Chart.Note::hold).count() > 100 && apart(in));
      Chart ds = Mods.of(Mod.TWO_STAGES).chart(c);
      check("all lanes twice", ds.lanes == 8 && ds.notes.size() == c.notes.size() * 2);
      check("not with more than 4 lanes, and other lanes only where they were dealt out", Mods.of(Mod.TWO_STAGES, Mod.LANES).fit(Chart.read(map(3, 7))).none());
      Chart nine = Chart.read(map(0, 4), 7);
      check("dealt out to seven lanes", nine.lanes == 7 && nine.notes.stream().anyMatch(n -> n.lane() == 6) && Mods.of(Mod.LANES).fit(nine).has(Mod.LANES));
      check("the same song", nine.pulses().length == 18 && Mods.of(Mod.MIRROR).chart(c).pulses().length == c.pulses().length && Mods.of(Mod.MIRROR).chart(c).title.equals("Plain"));

      check("late is GOOD, with Easy GREAT, with Hard Rock worse", go(c, new Mods(), 60.0).marks[2] > 100 && go(c, Mods.of(Mod.EASY), 60.0).marks[1] > 100 && go(c, Mods.of(Mod.HARD_ROCK), 60.0).marks[3] > 100);
      check("how exact by hand", go(c, set(Mod.ADJUST, 0.0), 60.0).marks[1] > 100);
      Play fast = new Play(c, Mods.of(Mod.DOUBLE));
      fast.rate(1.5);
      fast.down(c.notes.get(0).lane(), 1000.0 + 21.0 * 1.5);
      check("a faster song leaves the hands their time", fast.last == Play.Mark.PERFECT && near(fast.lastOff, 21.0));
      Play all = go(c, new Mods(), 0.0);
      Play hd = go(c, Mods.of(Mod.HIDDEN), 0.0);
      check("the score is multiplied: " + all.score() + " " + hd.score(), all.score() == 1_000_000 && hd.score() == 1_060_000);
      Play none = new Play(c, Mods.of(Mod.SUDDEN));
      none.step(9000.0);
      check("one miss ends it", none.failed() && none.over() && none.marks[4] == 1 && none.grade().equals("F") && !none.down(0, 9001.0));
      check("less than great ends it", go(c, Mods.of(Mod.PERFECT), 60.0).failed() && !go(c, Mods.of(Mod.PERFECT), 30.0).failed());
      check("an accuracy that is out of reach ends it, one that is not does not", go(c, Mods.of(Mod.EXACT), 60.0).failed() && !go(c, set(Mod.EXACT, 60.0), 60.0).failed());
      Play life = new Play(c, Mods.of(Mod.LIFE));
      life.step(9000.0);
      Play more = new Play(c, Mods.of(Mod.LIFE, Mod.EASY));
      more.step(9000.0);
      check("without life it ends, easier after three: " + life.marks[4] + " " + more.marks[4], life.failed() && life.marks[4] == 14 && more.failed() && more.marks[4] == 42);
      check("without the life bar it goes on", !new Play(c, new Mods()).failed() && !go(c, new Mods(), 400.0).failed());
      Play w = new Play(c, Mods.of(Mod.AUTO, Mod.SUDDEN, Mod.LIFE));
      w.step(9000.0);
      check("by itself nothing is lost", w.score() == 1_000_000 && !w.failed());
      Play nr = new Play(c, Mods.of(Mod.NO_RELEASE));
      nr.step(7050.0);
      nr.down(0, 7100.0);
      nr.up(0, 7600.0);
      Play early = new Play(c, Mods.of(Mod.NO_RELEASE));
      early.step(7050.0);
      early.down(0, 7100.0);
      early.up(0, 7300.0);
      check("letting go need not be exact, but not far too early", nr.last == Play.Mark.PERFECT && early.last == Play.Mark.MISS);

      for (Tempo t : new Tempo[]{Tempo.PLAIN, Tempo.of(1.5), new Tempo(1.0, 1.5, 1000.0, 61_000.0), new Tempo(1.0, 0.5, 0.0, 30_000.0)}) {
         boolean same = true;
         double at = -2000.0;
         // Step by step, against the way in one go.
         for (int i = 0; i < 90_000; i++) {
            at += t.rate(at + t.rate(at) * 0.5);
            if (i % 10_000 == 0) {
               same &= Math.abs(t.after(-2000.0, i + 1.0) - at) < 0.05 && Math.abs(t.time(-2000.0, at) - i - 1.0) < 0.1 && Math.abs(t.after(at, -500.0) - t.after(-2000.0, i - 499.0)) < 0.05;
            }
         }

         check("the song's place and the real time fit: " + t, same);
      }

      Tempo up = Mods.of(Mod.WIND_UP).tempo(c);
      check("faster and faster", up.rate(0.0) == 1.0 && up.rate(c.length()) == 1.5 && up.rate(3000.0) > 1.0 && up.rate(3000.0) < 1.5);
      check("nobody in a room hears another song", !Mods.of(Mod.AUTO, Mod.RANDOM).shared().has(Mod.AUTO) && Mods.of(Mod.AUTO, Mod.RANDOM).shared().amount(Mod.RANDOM) > 0.0);
   }

   private static Mods set(Mod m, double v) {
      Mods x = new Mods();
      x.set(m, v);
      return x;
   }

   private static boolean apart(Chart c) {
      double[] free = new double[c.lanes];
      for (Chart.Note n : c.notes) {
         if (n.at() <= free[n.lane()]) {
            return false;
         }

         free[n.lane()] = n.end();
      }

      return true;
   }

   // ------------------------------------------------------------------ played

   private static Object field(String name) throws Exception {
      Field f = BeatApp.class.getDeclaredField(name);
      f.setAccessible(true);
      return f.get(app);
   }

   private static BufferedImage draw(int n) throws Exception {
      BufferedImage b = new BufferedImage(PhoneOS.W, PhoneOS.H, BufferedImage.TYPE_INT_RGB);
      for (int i = 0; i < n; i++) {
         os.stateHash();
         Graphics2D g = b.createGraphics();
         os.render(g, -1000.0F, -1000.0F);
         g.dispose();
         Thread.sleep(5L);
      }

      return b;
   }

   private static void tap(float x, float y) {
      os.press(x, y);
      os.release(x, y);
   }

   private static byte[] wav(int seconds) {
      int n = seconds * 22050;
      ByteBuffer b = ByteBuffer.allocate(44 + n * 2).order(ByteOrder.LITTLE_ENDIAN);
      b.put("RIFF".getBytes()).putInt(36 + n * 2).put("WAVEfmt ".getBytes()).putInt(16).putShort((short)1).putShort((short)1).putInt(22050).putInt(44100).putShort((short)2).putShort((short)16);
      b.put("data".getBytes()).putInt(n * 2);
      return b.array();
   }

   private static void played(String with, double[] moments) throws Exception {
      Mods now = (Mods)field("mods");
      now.clear();
      for (Mod m : Mods.read(with).all()) {
         now.set(m, Mods.read(with).amount(m));
      }

      draw(3);
      tap(200.0F, 460.0F);
      BeatSound sound = (BeatSound)field("sound");
      Play play = (Play)field("play");
      Tempo tempo = play.mods.tempo(play.chart);
      int shot = 0;
      long from = 0L;
      double first = 0.0;
      List<Double> offs = new ArrayList<>();
      long slow = 0L;
      for (long end = System.nanoTime() + 25_000_000_000L; System.nanoTime() < end && !field("stage").toString().equals("OVER"); ) {
         long t = System.nanoTime();
         BufferedImage b = draw(1);
         if (field("stage").toString().equals("RUNS")) {
            double at = sound.at(System.nanoTime());
            if (from == 0L && at > 200.0) {
               from = System.nanoTime();
               first = at;
            } else if (from != 0L) {
               slow = Math.max(slow, System.nanoTime() - t - 5_000_000L);
               // Only if the song really runs as fast as it should.
               offs.add(Math.abs(at - tempo.after(first, (System.nanoTime() - from) / 1.0E6)));
            }

            if (shot < moments.length && at > moments[shot]) {
               shot++;
               SHOTS.add(b);
            }
         } else if (field("stage").toString().equals("FALLS") && SHOTS.size() % 4 != 3) {
            Thread.sleep(330L);
            SHOTS.add(draw(1));
         }
      }

      // All but the few where the computer itself was busy with something else.
      offs.sort(null);
      double worst = offs.isEmpty() ? 0.0 : offs.get(offs.size() * 9 / 10);
      System.out.printf("%s: %d points, song off by %.1f ms, slowest picture %.1f ms%n", with, play.score(), worst, slow / 1.0E6);
      check(with + " is played to its end, as fast as it should", field("stage").toString().equals("OVER") && worst < 25.0);
      check(with + (play.failed() ? " is lost" : " by itself is all there"), play.failed() ? !play.watch : play.exact() == 1.0);
      SHOTS.add(draw(3));
      os.back();
      draw(5);
   }

   /** A player who is always early: the song has to run away from them, and come back to what it was for the next go. */
   private static void follows() throws Exception {
      Mods now = (Mods)field("mods");
      now.clear();
      now.set(Mod.ADAPTIVE, 0.0);
      draw(3);
      tap(200.0F, 460.0F);
      BeatSound sound = (BeatSound)field("sound");
      Play play = (Play)field("play");
      int next = 0;
      double rate = 1.0;
      for (long end = System.nanoTime() + 15_000_000_000L; System.nanoTime() < end && next < 120; ) {
         draw(1);
         double at = sound.at(System.nanoTime());
         while (field("stage").toString().equals("RUNS") && next < 120 && at > play.chart.notes.get(next).at() - 35.0) {
            int lane = play.chart.notes.get(next++).lane();
            play.down(lane, at);
            play.up(lane, at);
            rate = sound.rateAt(at);
         }
      }

      System.out.printf("early all the time: %.2f times as fast%n", rate);
      check("the song follows the player", rate > 1.05 && rate <= 2.0);
      os.back();
      os.back();
      draw(5);
   }

   public static void main(String[] a) throws Exception {
      if (a[0].equals("rules")) {
         rules();
         System.exit(bad ? 1 : 0);
      }

      Path home = Files.createTempDirectory("ossphone-mods");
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

      Lang.use(a[1]);
      os = new PhoneOS();
      Path data = Files.createDirectories(Device.get().dataDir().resolve("niamania"));
      Files.writeString(data.resolve("settings.json"), "{\"speed\":5,\"volume\":0}");
      Method u = PhoneOS.class.getDeclaredMethod("unlock");
      u.setAccessible(true);
      u.invoke(os);
      draw(60);
      os.setInstalled("niamania", true);
      os.openApp("niamania");
      draw(100);
      Field open = PhoneOS.class.getDeclaredField("open");
      open.setAccessible(true);
      Method m = open.get(os).getClass().getDeclaredMethod("app");
      m.setAccessible(true);
      app = (BeatApp)m.invoke(open.get(os));
      Path dir = Files.createDirectories(home.resolve("files"));
      Path osz = dir.resolve("song.osz");
      BufferedImage p = new BufferedImage(640, 360, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = p.createGraphics();
      g.setPaint(new java.awt.GradientPaint(0, 0, new java.awt.Color(0xE8508A), 640, 360, new java.awt.Color(0x3050D0)));
      g.fillRect(0, 0, 640, 360);
      java.io.ByteArrayOutputStream png = new java.io.ByteArrayOutputStream();
      javax.imageio.ImageIO.write(p, "png", png);
      try (var z = new java.util.zip.ZipOutputStream(Files.newOutputStream(osz))) {
         for (Object[] e : new Object[][]{{"a.osu", map(3, 4).getBytes(StandardCharsets.UTF_8)}, {"song.wav", wav(9)}, {"bg.png", png.toByteArray()}}) {
            z.putNextEntry(new java.util.zip.ZipEntry((String)e[0]));
            z.write((byte[])e[1]);
            z.closeEntry();
         }
      }

      Shelf shelf = (Shelf)field("shelf");
      shelf.add(osz);
      shelf.scan();
      draw(60);
      tap(200.0F, 350.0F);
      draw(40);
      tap(150.0F, 380.0F);
      draw(3);
      check("the page of the mods", field("page").toString().equals("MODS"));
      if (a.length == 2) {
         SHOTS.add(draw(2));
         // The first two of the easier ones: they go together; then the third, which does not go with the second.
         tap(78.0F, 230.0F);
         draw(2);
         tap(196.0F, 230.0F);
         draw(2);
         tap(314.0F, 230.0F);
         draw(130);
         check("taps choose them, one against another", ((Mods)field("mods")).toString().equals("EZ,DC") && Files.readString(data.resolve("settings.json")).contains("\"mods\": \"EZ,DC\""));
         SHOTS.add(draw(1));
         os.scroll(200.0F, 500.0F, 30.0);
         draw(3);
         SHOTS.add(draw(2));
         tap(462.0F, 110.0F);
         draw(2);
         check("all off again", ((Mods)field("mods")).none());
         os.back();
         draw(3);
         tap(400.0F, 380.0F);
         draw(3);
         check("the switch for playing by itself", ((Mods)field("mods")).toString().equals("AT"));
         ((Mods)field("mods")).set(Mod.DOUBLE, 1.3);
         ((Mods)field("mods")).set(Mod.HIDDEN, 0.0);
         SHOTS.add(draw(2));
      } else {
         os.back();
         draw(3);
         for (int i = 2; i < a.length; i++) {
            if (a[i].equals("AS")) {
               follows();
               continue;
            }

            played(a[i], new double[]{1700.0, 5600.0, 7300.0});
         }
      }

      ((BeatSound)field("sound")).close();
      int n = SHOTS.size();
      BufferedImage out = new BufferedImage(PhoneOS.W * 4 / 2, PhoneOS.H / 2 * ((n + 3) / 4), BufferedImage.TYPE_INT_RGB);
      Graphics2D o = out.createGraphics();
      Ui.quality(o);
      for (int i = 0; i < n; i++) {
         o.drawImage(SHOTS.get(i), i % 4 * PhoneOS.W / 2, i / 4 * (PhoneOS.H / 2), PhoneOS.W / 2, PhoneOS.H / 2, null);
      }

      javax.imageio.ImageIO.write(out, "png", new java.io.File(a[0] + ".png"));
      System.exit(bad ? 1 : 0);
   }
}
