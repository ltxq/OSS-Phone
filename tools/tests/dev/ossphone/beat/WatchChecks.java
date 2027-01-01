package dev.ossphone.beat;

import com.google.gson.JsonParser;
import dev.ossphone.beat.RoomChecks.End;
import dev.ossphone.os.Device;
import dev.ossphone.os.Lang;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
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
import java.util.Random;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Looking on in NiaMania's rooms, without a network: "rules", or the pictures' path and a language. */
public final class WatchChecks {
   private static boolean bad;

   private static void check(String what, boolean ok) {
      System.out.println((ok ? "PASS " : "FAIL ") + what);
      bad |= !ok;
   }

   private static String map(int lanes, int notes, int step) {
      StringBuilder s = new StringBuilder("osu file format v14\n[General]\nAudioFilename: s.wav\nMode: 3\n[Metadata]\nTitle:Together\nArtist:Nobody\nVersion:4K Hard\nBeatmapSetID:77\n[Difficulty]\nCircleSize:" + lanes + "\nOverallDifficulty:7\n[TimingPoints]\n0,500,4,2,0,50,1,0\n[HitObjects]\n");
      Random r = new Random(2);
      int[] free = new int[lanes];
      for (int i = 0; i < notes; i++) {
         int t = 1000 + i * step;
         int l = r.nextInt(lanes);
         if (free[l] >= t) {
            continue;
         }

         boolean hold = r.nextInt(5) == 0;
         free[l] = hold ? t + 400 : t + 40;
         s.append((l * 2 + 1) * 256 / lanes).append(",192,").append(t).append(hold ? ",128,0," + free[l] + ":0:0:0:0:\n" : ",1,0,0:0:0:0:\n");
      }

      return s.toString();
   }

   /** Somebody who plays not too well, drawn so many times a second; told like the app tells it. */
   private static final class Player {
      final Play play;
      final Acts acts = new Acts();
      final Random random;
      final List<double[]> keys = new ArrayList<>();
      /** Score, row and marks as they were. */
      final TreeMap<Double, int[]> was = new TreeMap<>();
      double stepped = Double.NEGATIVE_INFINITY;

      Player(Play play, int seed) {
         this.play = play;
         this.random = new Random(seed);
         for (Chart.Note n : play.chart.notes) {
            if (this.random.nextInt(14) == 0) {
               continue;
            }

            double from = n.at() + this.random.nextGaussian() * 32.0;
            this.keys.add(new double[]{from, n.lane() * 2 + 1});
            this.keys.add(new double[]{Math.max(from + 15.0, n.end() + (n.hold() ? this.random.nextGaussian() * 60.0 : 30.0)), n.lane() * 2});
         }

         this.keys.sort(java.util.Comparator.comparingDouble(k -> k[0]));
      }

      void frame(double at) {
         double now = Acts.exact(at);
         this.play.rate(this.play.mods.tempo(this.play.chart).rate(now));
         // Some presses are only heard of after the picture that came later than them.
         boolean late = this.random.nextInt(6) == 0;
         if (late) {
            this.step(now);
         }

         while (!this.keys.isEmpty() && this.keys.get(0)[0] <= now) {
            double[] k = this.keys.remove(0);
            double t = Acts.exact(k[0]);
            if (this.stepped > t) {
               this.acts.add(Acts.STEP, this.stepped);
            }

            this.acts.add((int)k[1], t);
            this.play.rate(this.play.mods.tempo(this.play.chart).rate(t));
            if ((int)k[1] % 2 == 1) {
               this.play.down((int)k[1] / 2, t);
            } else {
               this.play.up((int)k[1] / 2, t);
            }
         }

         this.play.rate(this.play.mods.tempo(this.play.chart).rate(now));
         this.step(now);
         this.was.put(now, new int[]{this.play.score(), this.play.combo});
      }

      private void step(double now) {
         this.play.step(now);
         this.stepped = Math.max(this.stepped, now);
      }

      void tell(Rooms r) {
         r.live(this.play.score(), this.play.exact(), this.play.combo, this.play.over(), this.acts, this.stepped);
      }
   }

   private static boolean same(Play a, Play b) {
      return java.util.Arrays.equals(a.marks, b.marks) && a.score() == b.score() && a.combo == b.combo && a.longest == b.longest && a.failed() == b.failed() && Math.abs(a.life() - b.life()) < 1.0E-9;
   }

   /** Plays it again from what was sent, drawn at other times. */
   private static void again(Play p, List<Acts.Act> acts, double to, Random r) {
      Tempo tempo = p.mods.tempo(p.chart);
      int i = 0;
      for (double now = -500.0; ; now = Math.min(to, now + 3.0 + r.nextDouble() * 40.0)) {
         for (; i < acts.size() && acts.get(i).at() <= now; i++) {
            Acts.Act a = acts.get(i);
            p.rate(tempo.rate(a.at()));
            if (a.what() == Acts.STEP) {
               p.step(a.at());
            } else if (a.down()) {
               p.down(a.lane(), a.at());
            } else {
               p.up(a.lane(), a.at());
            }
         }

         p.rate(tempo.rate(now));
         p.step(now);
         if (now >= to) {
            break;
         }
      }
   }

   private static void rules() throws Exception {
      Random r = new Random(9);
      int wrong = 0;
      int size = 0;
      int presses = 0;
      Mod[] some = {Mod.EASY, Mod.HARD_ROCK, Mod.DOUBLE, Mod.HALF, Mod.NO_RELEASE, Mod.LIFE, Mod.SUDDEN, Mod.MIRROR, Mod.RANDOM, Mod.EXACT, Mod.INVERT, Mod.HIDDEN};
      for (int i = 0; i < 400; i++) {
         int lanes = 1 + r.nextInt(9);
         Chart c = Chart.read(map(lanes, 250, 40 + r.nextInt(80)));
         Mods m = new Mods();
         for (int k = r.nextInt(4); k > 0; k--) {
            Mod o = some[r.nextInt(some.length)];
            m.set(o, o.usual);
         }

         m = m.shared();
         Player p = new Player(new Play(m.chart(c), m), i);
         for (double now = -500.0; now < p.play.chart.length() + 1500.0 && !p.play.failed(); now += 4.0 + r.nextDouble() * 30.0) {
            p.frame(now);
         }

         Acts got = new Acts();
         List<Acts.Act> acts = new ArrayList<>();
         for (int at = 0; at < p.acts.size(); ) {
            byte[] more = p.acts.bytes(at, 1 + r.nextInt(50));
            at += more.length;
            got.join(more);
            acts.addAll(got.read(lanes));
         }

         size += p.acts.size();
         presses += acts.size();
         Mods n = Mods.read(m.toString());
         Play q = new Play(n.chart(c), n);
         again(q, acts, p.stepped, r);
         wrong += same(p.play, q) ? 0 : 1;
      }

      System.out.printf("%.1f bytes for a press%n", (double)size / presses);
      check("400 goes look the same to those who look on: " + wrong + " do not", wrong == 0);
      byte[] junk = new byte[5000];
      r.nextBytes(junk);
      boolean safe = true;
      for (int i = 0; i < 300; i++) {
         r.nextBytes(junk);
         Acts a = new Acts();
         a.join(junk);
         safe &= a.read(4).stream().allMatch(x -> (x.what() == Acts.STEP || x.lane() < 4) && Math.abs(x.at()) < 2.1E7);
      }

      check("nonsense is read without harm", safe);

      Chart c = Chart.read(map(4, 200, 60));
      End a = new End("Alice");
      End b = new End("Bob");
      End d = new End("Dora");
      End e = new End("Eve");
      a.rooms.make("Look", "");
      RoomChecks.run(3000, a, b, d, e);
      for (End x : List.of(b, d)) {
         x.list();
         x.rooms.join(x.rooms.cards().get(0), "");
      }

      RoomChecks.run(200, a, b, d, e);
      a.rooms.add(new Rooms.Song("a".repeat(32), "Song", "", "", 4, 0, 15, "", ""));
      RoomChecks.run(200, a, b, d, e);
      a.rooms.has(true);
      b.rooms.has(true);
      RoomChecks.run(200, a, b, d, e);
      check("nothing to be seen before a song", a.rooms.watch(b.rooms.me()) == null && d.rooms.watch(a.rooms.me()) == null);
      a.rooms.begin();
      a.rooms.set();
      RoomChecks.run(100, a, b, d, e);
      b.rooms.set();
      RoomChecks.run(200, a, b, d, e);
      Player pa = new Player(new Play(c, new Mods()), 1);
      Player pb = new Player(new Play(c, new Mods()), 2);
      Rooms.Seat da = d.rooms.watch(a.rooms.me());
      Rooms.Seat eb = null;
      Rooms.Seat ab = null;
      List<Acts.Act> first = new ArrayList<>();
      List<Acts.Act> second = new ArrayList<>();
      List<Acts.Act> third = new ArrayList<>();
      boolean counted = false;
      for (int i = 0; i < 300; i++) {
         double now = i * 50.0 - 500.0;
         pa.frame(now);
         pb.frame(now + 7.0);
         pa.tell(a.rooms);
         pb.tell(b.rooms);
         if (i == 100) {
            e.list();
            e.rooms.join(e.rooms.cards().get(0), "");
         } else if (i == 130) {
            eb = e.rooms.watch(b.rooms.me());
            ab = a.rooms.watch(b.rooms.me());
         } else if (i == 150) {
            counted = b.rooms.people().stream().anyMatch(p -> p.id == b.rooms.me() && p.eyes == 2) && a.rooms.people().get(0).eyes == 1;
         }

         RoomChecks.run(50, a, b, d, e);
         first.addAll(da.fresh());
         if (eb != null) {
            second.addAll(eb.fresh());
            third.addAll(ab.fresh());
         }
      }

      RoomChecks.run(1000, a, b, d, e);
      first.addAll(da.fresh());
      second.addAll(eb.fresh());
      third.addAll(ab.fresh());
      for (Object[] o : new Object[][]{{"a guest sees the host", first, da, pa}, {"one who came in the middle sees a guest, from the beginning", second, eb, pb}, {"the host sees a guest", third, ab, pb}}) {
         Play q = new Play(c, new Mods());
         @SuppressWarnings("unchecked") List<Acts.Act> acts = (List<Acts.Act>)o[1];
         again(q, acts, ((Rooms.Seat)o[2]).latest(), r);
         Play w = ((Player)o[3]).play;
         System.out.printf("  %s/%s %d/%d, %d acts, to %.1f/%.1f, over %b%n", java.util.Arrays.toString(q.marks), java.util.Arrays.toString(w.marks), q.score(), w.score(), acts.size(), ((Rooms.Seat)o[2]).latest(), ((Player)o[3]).stepped, ((Rooms.Seat)o[2]).over());
         check((String)o[0], same(q, ((Player)o[3]).play) && ((Rooms.Seat)o[2]).over());
      }

      check("players see how many look on", counted);
      check("the song is over as always", a.rooms.now() == null && e.rooms.table().size() == 2);
      check("nobody can be looked at any more", e.rooms.watch(b.rooms.me()) == null);
      a.rooms.onPage(JsonParser.parseString("{\"s\":\"said\",\"id\":\"" + d.link + "\",\"d\":{\"k\":\"eye\",\"id\":99999}}").getAsJsonObject());
      a.rooms.onPage(JsonParser.parseString("{\"s\":\"said\",\"id\":\"" + d.link + "\",\"d\":{\"k\":\"live\",\"d\":\"%%%\",\"t\":\"x\"}}").getAsJsonObject());
      RoomChecks.run(600, a, b, d, e);
      check("nonsense does no harm", a.rooms.people().size() == 4);
      a.rooms.leave();
      RoomChecks.run(200, a, b, d, e);
   }

   // ------------------------------------------------------------------ the app

   private static PhoneOS os;
   private static BeatApp app;
   private static final List<BufferedImage> SHOTS = new ArrayList<>();

   private static Object field(String name) throws Exception {
      Field f = BeatApp.class.getDeclaredField(name);
      f.setAccessible(true);
      return f.get(app);
   }

   private static BufferedImage draw(int n, Runnable each, End... all) throws Exception {
      BufferedImage b = new BufferedImage(PhoneOS.W, PhoneOS.H, BufferedImage.TYPE_INT_RGB);
      for (int i = 0; i < n; i++) {
         RoomChecks.time = System.nanoTime() / 1_000_000L;
         each.run();
         for (End e : all) {
            e.rooms.tick();
         }

         while (!RoomChecks.POST.isEmpty()) {
            RoomChecks.POST.poll().run();
         }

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

   private static void pages(Path home, String lang) throws Exception {
      End me = new End("Steve");
      End you = new End("Alex");
      End third = new End("Creeper");
      BeatApp.source = () -> me.rooms;
      Lang.use(lang);
      os = new PhoneOS();
      Path data = Files.createDirectories(Device.get().dataDir().resolve("niamania"));
      Files.writeString(data.resolve("settings.json"), "{\"pace\":4,\"loud\":0,\"click\":0}");
      Method u = PhoneOS.class.getDeclaredMethod("unlock");
      u.setAccessible(true);
      u.invoke(os);
      os.setInstalled("niamania", true);
      os.openApp("niamania");
      Runnable none = () -> {
      };
      draw(90, none);
      Field open = PhoneOS.class.getDeclaredField("open");
      open.setAccessible(true);
      Method m = open.get(os).getClass().getDeclaredMethod("app");
      m.setAccessible(true);
      app = (BeatApp)m.invoke(open.get(os));
      Path osz = home.resolve("a.osz");
      try (ZipOutputStream z = new ZipOutputStream(Files.newOutputStream(osz))) {
         z.putNextEntry(new ZipEntry("a.osu"));
         z.write(map(4, 130, 80).getBytes(StandardCharsets.UTF_8));
         z.closeEntry();
         z.putNextEntry(new ZipEntry("s.wav"));
         z.write(RoomChecks.wav(14));
         z.closeEntry();
      }

      Shelf shelf = (Shelf)field("shelf");
      shelf.add(osz);
      shelf.scan();
      Shelf.Level l = shelf.songs().get(0).levels().get(0);
      tap(320.0F, 140.0F);
      draw(3, none, me);
      check("the page of the rooms", field("page").toString().equals("ROOMS"));
      for (boolean has : new boolean[]{true, false}) {
         String key = has ? l.key() : "f".repeat(32);
         String mods = has ? "MR,HD" : "";
         you.rooms.make("Look on", "");
         draw(450, none, me, you, third);
         third.list();
         third.rooms.join(third.rooms.cards().get(0), "");
         draw(5, none, me, you, third);
         you.rooms.add(new Rooms.Song(key, "Together", "Nobody", "4K Hard", 4, 77, 13, "", mods));
         draw(5, none, me, you, third);
         you.rooms.has(true);
         third.rooms.has(true);
         draw(5, none, me, you, third);
         you.rooms.begin();
         you.rooms.set();
         draw(5, none, me, you, third);
         third.rooms.set();
         draw(5, none, me, you, third);
         Player a = new Player(Shelf.play(l, Mods.read(mods)), 5);
         Player b = new Player(Shelf.play(l, Mods.read(mods)), 6);
         long from = System.nanoTime();
         Runnable play = () -> {
            double now = (System.nanoTime() - from) / 1.0E6 - 1500.0;
            a.frame(now);
            b.frame(now);
            a.tell(you.rooms);
            b.tell(third.rooms);
         };
         draw(100, play, me, you, third);
         me.list();
         me.rooms.join(me.rooms.cards().get(0), "");
         draw(40, play, me, you, third);
         check("somebody comes in while the others play", field("page").toString().equals("ROOM") && me.rooms.goes());
         SHOTS.add(draw(1, play, me, you, third));
         tap(250.0F, 530.0F);
         draw(2, play, me, you, third);
         check("the button shows the best one's go", field("page").toString().equals("PLAY") && field("seat") != null);
         Player who = ((Rooms.Seat)of(field("seat"), "of")).name.equals("Alex") ? a : b;
         int seen = 0;
         int right = 0;
         double began = 0.0;
         // Without the song the first numbers that are known are shown until it has come to there.
         double known = has ? -1.0E9 : 0.0;
         boolean other = false;
         boolean count = false;
         for (int i = 0; i < 4000 && field("seat") != null && !field("stage").toString().equals("OVER"); i++) {
            BufferedImage shot = draw(1, play, me, you, third);
            if (field("stage") == null || !field("stage").toString().equals("RUNS") || field("seat") == null) {
               continue;
            }

            Method nm = BeatApp.class.getDeclaredMethod("now", long.class);
            nm.setAccessible(true);
            double now = (Double)nm.invoke(app, System.nanoTime());
            began = began == 0.0 ? now : began;
            Play p = (Play)field("play");
            var then = who.was.floorEntry(now);
            var soon = who.was.ceilingEntry(now - 560.0);
            if (now > known && then != null && soon != null && p.chart != null && !Double.isNaN(((Rooms.Seat)of(field("seat"), "of")).latest())) {
               seen++;
               // Between two pictures it may be one note more or less; without the song the numbers come two to four times a second.
               boolean is = false;
               for (var x : who.was.subMap(Math.min(soon.getKey(), then.getKey()), true, now + 60.0, true).values()) {
                  is |= x[0] == p.score() && x[1] == p.combo;
               }

               right += is ? 1 : 0;
            }

            if (i > 250 && SHOTS.size() % 5 == 1) {
               SHOTS.add(shot);
               count = (who == a ? you : third).rooms.people().stream().anyMatch(x -> x.eyes == 1);
            }

            if (!other && now > 5000.0) {
               other = true;
               tap(454.0F, 1025.0F);
               Player to = ((Rooms.Seat)of(field("seat"), "of")).name.equals("Alex") ? a : b;
               check("the arrow shows somebody else's go, without stopping", to != who && field("stage").toString().equals("RUNS"));
               who = to;
               known = has ? known : now + 1700.0;
               draw(90, play, me, you, third);
               SHOTS.add(draw(1, play, me, you, third));
            }
         }

         System.out.printf("%s: seen from %.0f ms on, %d of %d pictures as it was%n", has ? "with the song" : "without it", began, right, seen);
         check("it looks the same as it was for them", seen > 200 && right > seen * 0.97);
         check("they see that somebody looks on", count);
         check("seen to its end", field("stage").toString().equals("OVER") && field("seat") != null);
         Play p = (Play)field("play");
         check("with the same score", p != null && p.score() == who.play.score() && Math.abs(p.exact() - who.play.exact()) < 1.0E-3);
         SHOTS.add(draw(20, none, me, you, third));
         tap(200.0F, 990.0F);
         SHOTS.add(draw(5, none, me, you, third));
         check("back in the room", field("page").toString().equals("ROOM") && field("seat") == null && me.rooms.state() == Rooms.State.IN);
         you.rooms.leave();
         draw(5, none, me, you, third);
         third.rooms.problem();
      }
   }

   private static Object of(Object o, String name) throws Exception {
      Field f = o.getClass().getDeclaredField(name);
      f.setAccessible(true);
      return f.get(o);
   }

   public static void main(String[] a) throws Exception {
      if (a[0].equals("rules")) {
         rules();
         System.exit(bad ? 1 : 0);
      }

      Path home = Files.createTempDirectory("ossphone-watch");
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

      try {
         pages(home, a[1]);
      } catch (Throwable t) {
         t.printStackTrace();
         bad = true;
      }

      int n = Math.max(1, SHOTS.size());
      BufferedImage out = new BufferedImage(PhoneOS.W * 5 / 2, PhoneOS.H / 2 * ((n + 4) / 5), BufferedImage.TYPE_INT_RGB);
      Graphics2D g = out.createGraphics();
      Ui.quality(g);
      for (int i = 0; i < SHOTS.size(); i++) {
         g.drawImage(SHOTS.get(i), i % 5 * PhoneOS.W / 2, i / 5 * (PhoneOS.H / 2), PhoneOS.W / 2, PhoneOS.H / 2, null);
      }

      javax.imageio.ImageIO.write(out, "png", new java.io.File(a[0] + ".png"));
      System.exit(bad ? 1 : 0);
   }
}
