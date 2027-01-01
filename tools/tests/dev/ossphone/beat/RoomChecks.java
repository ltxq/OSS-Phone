package dev.ossphone.beat;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.ossphone.os.Device;
import dev.ossphone.os.Lang;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.apps.BeatApp;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** NiaMania's rooms without a network: phones side by side, then the pages, and a song played in a room. Give the picture's path and a language. */
public final class RoomChecks {
   private static boolean bad;
   static long time = 1000L;
   static final Queue<Runnable> POST = new ArrayDeque<>();
   /** Room id to whoever runs it. */
   private static final Map<String, End> OPEN = new HashMap<>();
   private static final Map<String, String> CARDS = new HashMap<>();
   private static int count;

   private static void check(String what, boolean ok) {
      System.out.println((ok ? "PASS " : "FAIL ") + what);
      bad |= !ok;
   }

   static final class End implements Rooms.Line {
      final String name;
      final String link = "ossnia1-p-" + ++count;
      final Rooms rooms;
      String room;
      final Map<String, End> to = new HashMap<>();
      boolean looks;

      End(String name) {
         this.name = name;
         this.rooms = new Rooms(this, () -> time, Runnable::run);
      }

      @Override
      public boolean ready() {
         return true;
      }

      @Override
      public JsonObject setup() {
         return new JsonObject();
      }

      @Override
      public String name() {
         return this.name;
      }

      void hear(String s, String id, JsonObject d) {
         JsonObject o = new JsonObject();
         o.addProperty("s", s);
         o.addProperty("id", id);
         if (d != null) {
            o.add("d", d);
         }

         POST.add(() -> this.rooms.onPage(o));
      }

      @Override
      public void page(String f, Object... a) {
         switch (f) {
            case "nia.make" -> {
               this.room = String.format("ossnia1-r-%020x", ++count);
               OPEN.put(this.room, this);
               this.hear("made", "", null);
            }
            case "nia.join" -> {
               End host = OPEN.get((String)a[0]);
               if (host == null) {
                  this.hear("shut", "", null);
                  return;
               }

               this.to.put((String)a[0], host);
               host.to.put(this.link, this);
               host.hear("in", this.link, null);
               this.hear("in", (String)a[0], null);
            }
            case "nia.say" -> {
               End e = this.to.get((String)a[0]);
               if (e != null) {
                  e.hear("said", this.room != null ? this.room : this.link, ((JsonObject)a[1]).deepCopy());
               }
            }
            case "nia.all" -> this.to.values().forEach(e -> e.hear("said", this.room, ((JsonObject)a[0]).deepCopy()));
            case "nia.drop" -> POST.add(() -> {
               End e = this.to.remove((String)a[0]);
               if (e != null) {
                  e.to.clear();
                  e.hear("out", this.room, null);
               }
            });
            case "nia.leave" -> {
               this.to.values().forEach(e -> {
                  e.to.remove(this.room != null ? this.room : this.link);
                  e.hear("out", this.room != null ? this.room : this.link, null);
               });
               this.to.clear();
               OPEN.remove(this.room);
               CARDS.remove(this.room);
               this.room = null;
            }
            case "nia.card" -> CARDS.put(this.room, (String)a[0]);
            case "nia.look" -> this.looks = (Boolean)a[0];
            default -> {
            }
         }
      }

      void list() {
         JsonObject o = new JsonObject();
         o.addProperty("s", "list");
         JsonArray all = new JsonArray();
         CARDS.forEach((id, card) -> {
            JsonObject r = new JsonObject();
            r.addProperty("id", id);
            r.addProperty("card", card);
            all.add(r);
         });
         o.add("rooms", all);
         this.rooms.onPage(o);
      }
   }

   static void run(int ms, End... all) {
      for (int i = 0; i < ms; i += 50) {
         time += 50L;
         for (End e : all) {
            e.rooms.tick();
         }

         while (!POST.isEmpty()) {
            POST.poll().run();
         }
      }
   }

   private static Rooms.Song song(char c) {
      return new Rooms.Song(String.valueOf(c).repeat(32), "Song " + c, "Artist & Co", "4K Hard", 4, c == 'a' ? 1234 : 0, 5, "", "");
   }

   private static void logic() {
      Rooms.Song with = new Rooms.Song("a".repeat(32), "Song", "", "", 4, 0, 5, "Alice", "DT=1.3,HD,AT,RD=7,XX");
      Rooms.Song got = Rooms.Song.read(with.write());
      check("the mods of a song come with it, without playing by itself: " + got.mods(), got.mods().equals("DT=1.3,HD,RD=7"));
      End a = new End("Alice");
      End b = new End("Bob");
      End c = new End("Alice");
      a.rooms.make("My\u0000 \u202Eroom that has a name much too long", "");
      run(3000, a, b, c);
      check("a room is open, its name cleaned and cut", a.rooms.state() == Rooms.State.IN && a.rooms.name().startsWith("My room") && a.rooms.name().length() <= 24);
      b.list();
      check("it is in the list", b.rooms.cards().size() == 1 && b.rooms.cards().get(0).host().equals("Alice") && !b.rooms.cards().get(0).locked());
      b.rooms.join(b.rooms.cards().get(0), "");
      c.list();
      c.rooms.join(c.rooms.cards().get(0), "");
      run(200, a, b, c);
      check("both are in, no name twice", b.rooms.state() == Rooms.State.IN && c.rooms.people().stream().map(p -> p.name).toList().equals(List.of("Alice", "Bob", "Alice 2")));
      b.rooms.add(song('a'));
      b.rooms.add(song('b'));
      run(100, a, b, c);
      c.rooms.add(song('a'));
      c.rooms.add(song('c'));
      run(200, a, b, c);
      check("anybody adds songs, none twice", a.rooms.songs().size() == 3 && c.rooms.songs().equals(a.rooms.songs()) && a.rooms.songs().get(0).by().equals("Bob"));
      b.rooms.take(song('c'));
      c.rooms.take(a.rooms.songs().get(2));
      b.rooms.first(song('b'));
      run(200, a, b, c);
      check("only one's own is taken away", a.rooms.songs().size() == 2 && a.rooms.songs().get(0).key().startsWith("a"));
      check("links are ours", song('a').link().equals("https://osu.ppy.sh/beatmapsets/1234") && song('b').link().equals("https://osu.ppy.sh/beatmapsets?m=3&s=any&q=Artist%20%26%20Co%20Song%20b"));
      check("nobody has it: no beginning", !a.rooms.canBegin());
      a.rooms.has(true);
      b.rooms.has(true);
      run(200, a, b, c);
      check("everybody sees who has the song", c.rooms.people().stream().map(p -> p.has).toList().equals(List.of(true, true, false)));
      a.rooms.begin();
      run(100, a, b, c);
      check("the song is loaded by those who have it", b.rooms.now() != null && !b.rooms.goes() && b.rooms.table().size() == 2 && c.rooms.table().size() == 2);
      a.rooms.set();
      run(1000, a, b, c);
      check("it waits for all", !a.rooms.goes());
      b.rooms.set();
      run(100, a, b, c);
      check("and begins for all", a.rooms.goes() && b.rooms.goes());
      for (int i = 0; i < 20; i++) {
         a.rooms.live(i * 1000, 0.9, i, false, new Acts(), i);
         b.rooms.live(i * 2000, 0.95, i, false, new Acts(), i);
         run(100, a, b, c);
      }

      check("scores go round", c.rooms.table().get(0).name.equals("Bob") && c.rooms.table().get(0).score >= 24000 && a.rooms.table().get(0).name.equals("Bob"));
      a.rooms.live(500_000, 0.97, 9, true, new Acts(), 1.0);
      run(300, a, b, c);
      check("not over before the last one is", a.rooms.now() != null);
      b.rooms.live(400_000, 0.95, 9, true, new Acts(), 1.0);
      run(300, a, b, c);
      check("over for all, with the last scores", c.rooms.now() == null && c.rooms.table().stream().map(p -> p.score).toList().equals(List.of(500_000, 400_000)) && c.rooms.songs().size() == 1);
      a.rooms.has(true);
      b.rooms.has(true);
      run(200, a, b, c);
      a.rooms.begin();
      a.rooms.set();
      run(16_000, a, b, c);
      check("who is not ready in time does not hold it up", a.rooms.goes() && a.rooms.table().stream().filter(p -> p.over).count() == 1);
      a.rooms.live(1, 1.0, 1, true, new Acts(), 1.0);
      run(300, a, b, c);
      check("over again", a.rooms.now() == null);
      a.rooms.out(b.rooms.me());
      run(200, a, b, c);
      check("somebody is sent out", b.rooms.state() == Rooms.State.OUT && b.rooms.problem().equals("You were sent out of the room") && a.rooms.people().size() == 2);
      JsonObject junk = com.google.gson.JsonParser.parseString("{\"s\":\"said\",\"id\":\"" + c.link + "\",\"d\":{\"k\":\"add\",\"song\":{\"key\":\"../../x\",\"title\":[1],\"set\":\"x\"}}}").getAsJsonObject();
      a.rooms.onPage(junk);
      a.rooms.onPage(com.google.gson.JsonParser.parseString("{\"s\":\"said\",\"id\":\"nobody\",\"d\":{\"k\":\"add\",\"song\":{\"key\":\"" + "d".repeat(32) + "\"}}}").getAsJsonObject());
      check("nonsense, and those who were not let in, change nothing", a.rooms.songs().isEmpty());
      a.rooms.leave();
      run(200, a, b, c);
      check("the room closes for all", c.rooms.state() == Rooms.State.OUT && c.rooms.problem().equals("The room is closed"));
      a.rooms.make("Secret", "p\u00E4ss \u0E23\u0E2B\u0E31\u0E2A");
      run(3000, a, b, c);
      b.list();
      check("the list shows the lock", b.rooms.cards().get(0).locked());
      b.rooms.join(b.rooms.cards().get(0), "wrong");
      run(200, a, b, c);
      check("a wrong password stays out", b.rooms.state() == Rooms.State.OUT && b.rooms.problem().equals("Wrong password") && a.rooms.people().size() == 1);
      b.rooms.join(b.rooms.cards().get(0), "p\u00E4ss \u0E23\u0E2B\u0E31\u0E2A");
      run(200, a, b, c);
      check("the right one comes in", b.rooms.state() == Rooms.State.IN && a.rooms.people().size() == 2);
      b.rooms.leave();
      run(200, a, b, c);
      JsonObject older = com.google.gson.JsonParser.parseString("{\"s\":\"said\",\"id\":\"" + a.room + "\",\"d\":{\"k\":\"ask\",\"salt\":\"00\",\"lock\":false}}").getAsJsonObject();
      b.list();
      b.rooms.join(b.rooms.cards().get(0), "");
      b.rooms.onPage(older);
      check("a room of another version is not entered, and says why", b.rooms.state() == Rooms.State.OUT && b.rooms.problem().equals("This room has another version of OSS Phone"));
      run(200, a, b, c);
      a.rooms.onPage(com.google.gson.JsonParser.parseString("{\"s\":\"in\",\"id\":\"old\"}").getAsJsonObject());
      a.rooms.onPage(com.google.gson.JsonParser.parseString("{\"s\":\"said\",\"id\":\"old\",\"d\":{\"k\":\"in\",\"name\":\"Old\",\"proof\":\"\"}}").getAsJsonObject());
      run(200, a, b, c);
      check("a phone of another version is not let in", a.rooms.people().size() == 1);
      a.rooms.leave();
      run(200, a, b, c);
      b.rooms.problem();
   }

   private static PhoneOS os;
   private static BeatApp app;
   private static final List<BufferedImage> SHOTS = new ArrayList<>();

   private static BufferedImage draw(int n, End... all) throws Exception {
      BufferedImage b = new BufferedImage(PhoneOS.W, PhoneOS.H, BufferedImage.TYPE_INT_RGB);
      for (int i = 0; i < n; i++) {
         time = System.nanoTime() / 1_000_000L;
         for (End e : all) {
            e.rooms.tick();
         }

         while (!POST.isEmpty()) {
            POST.poll().run();
         }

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

   private static String field(String name) throws Exception {
      Field f = BeatApp.class.getDeclaredField(name);
      f.setAccessible(true);
      return String.valueOf(f.get(app));
   }

   static byte[] wav(int seconds) {
      int n = seconds * 22050;
      java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(44 + n * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN);
      b.put("RIFF".getBytes()).putInt(36 + n * 2).put("WAVEfmt ".getBytes()).putInt(16).putShort((short)1).putShort((short)1).putInt(22050).putInt(44100).putShort((short)2).putShort((short)16);
      b.put("data".getBytes()).putInt(n * 2);
      return b.array();
   }

   private static void pages(Path home, String lang) throws Exception {
      End me = new End("Steve");
      End you = new End("Alex");
      BeatApp.source = () -> me.rooms;
      Lang.use(lang);
      os = new PhoneOS();
      Path data = Files.createDirectories(Device.get().dataDir().resolve("niamania"));
      Files.writeString(data.resolve("settings.json"), "{\"pace\":5,\"loud\":0,\"click\":0}");
      Method u = PhoneOS.class.getDeclaredMethod("unlock");
      u.setAccessible(true);
      u.invoke(os);
      os.setInstalled("niamania", true);
      os.openApp("niamania");
      draw(90);
      Field open = PhoneOS.class.getDeclaredField("open");
      open.setAccessible(true);
      Method m = open.get(os).getClass().getDeclaredMethod("app");
      m.setAccessible(true);
      app = (BeatApp)m.invoke(open.get(os));
      Path osz = home.resolve("a.osz");
      try (ZipOutputStream z = new ZipOutputStream(Files.newOutputStream(osz))) {
         StringBuilder s = new StringBuilder("osu file format v14\n[General]\nAudioFilename: s.wav\nMode: 3\n[Metadata]\nTitle:Together\nArtist:Nobody\nVersion:4K Easy\nBeatmapSetID:77\n[Difficulty]\nCircleSize:4\n[TimingPoints]\n0,500,4,2,0,50,1,0\n[HitObjects]\n");
         for (int i = 0; i < 12; i++) {
            s.append(64 + i % 4 * 128).append(",192,").append(1000 + i * 150).append(",1,0,0:0:0:0:\n");
         }

         z.putNextEntry(new ZipEntry("a.osu"));
         z.write(s.toString().getBytes(StandardCharsets.UTF_8));
         z.closeEntry();
         z.putNextEntry(new ZipEntry("s.wav"));
         z.write(wav(4));
         z.closeEntry();
      }

      Field sf = BeatApp.class.getDeclaredField("shelf");
      sf.setAccessible(true);
      Shelf shelf = (Shelf)sf.get(app);
      shelf.add(osz);
      shelf.scan();
      Shelf.Level l = shelf.songs().get(0).levels().get(0);
      check("a song knows its set", l.set() == 77);
      SHOTS.add(draw(3, me));
      tap(320.0F, 140.0F);
      draw(3, me);
      check("the rooms' page looks for rooms", field("page").equals("ROOMS") && me.looks);
      you.rooms.make("\u0E2B\u0E49\u0E2D\u0E07\u0E0A\u0E34\u0E25\u0E46", "1234");
      End third = new End("Creeper");
      third.rooms.make("Anybody", "");
      draw(400, me, you, third);
      me.list();
      SHOTS.add(draw(3, me, you, third));
      float row = 0.0F;
      for (float y = 280.0F; y < 480.0F && field("asks").equals("null") && me.rooms.state() == Rooms.State.OUT; y += 96.0F) {
         tap(200.0F, y + 40.0F);
         draw(3, me, you, third);
         row = y;
         if (me.rooms.state() != Rooms.State.OUT) {
            // That was the open one.
            check("an open one is entered with one tap", me.rooms.state() == Rooms.State.IN && field("page").equals("ROOM"));
            me.rooms.leave();
            draw(3, me, you, third);
         }
      }

      if (field("asks").equals("null")) {
         tap(200.0F, 320.0F);
         draw(3, me, you, third);
         tap(200.0F, 416.0F);
         draw(3, me, you, third);
      }

      check("a locked one asks for its password", field("asks").contains("locked=true"));
      os.typed("1234");
      SHOTS.add(draw(3, me, you));
      tap(360.0F, 400.0F);
      draw(5, me, you);
      check("in with the password", me.rooms.state() == Rooms.State.IN && field("page").equals("ROOM"));
      you.rooms.add(new Rooms.Song("f".repeat(32), "A Song Only Alex Has", "x", "7K", 7, 5, 100, "", ""));
      draw(5, me, you);
      SHOTS.add(draw(3, me, you));
      tap(200.0F, 990.0F);
      draw(3, me, you);
      check("choosing a song for the room", field("page").equals("SHELF") && field("picking").equals("true"));
      tap(200.0F, 350.0F);
      draw(5, me, you);
      tap(200.0F, 460.0F);
      draw(5, me, you);
      check("it is in line for all", you.rooms.songs().size() == 2 && you.rooms.songs().get(1).set() == 77 && field("page").equals("ROOM"));
      you.rooms.first(you.rooms.songs().get(1));
      you.rooms.has(true);
      draw(5, me, you);
      check("the app says that it has the song", you.rooms.people().stream().allMatch(p -> p.has));
      Field pf = BeatApp.class.getDeclaredField("sound");
      pf.setAccessible(true);
      dev.ossphone.music.BeatSound sound = (dev.ossphone.music.BeatSound)pf.get(app);
      for (int i = 0; i < 1500 && sound.state() != dev.ossphone.music.BeatSound.State.PLAYING; i++) {
         draw(1, me, you);
      }

      double at = sound.at(System.nanoTime());
      check("the song that is up next is heard, from its middle", field("heard").equals(l.key()) && sound.state() == dev.ossphone.music.BeatSound.State.PLAYING && at > l.length() * 0.5 - 600.0 && at < l.length() * 0.5 + 900.0);
      SHOTS.add(draw(1, me, you));
      boolean again = false;
      double last = at;
      for (int i = 0; i < 600 && !again; i++) {
         draw(1, me, you);
         double n = sound.at(System.nanoTime());
         again = n < last - 500.0;
         last = n;
      }

      check("and again when it is over", again);
      tap(200.0F, 290.0F);
      draw(2, me, you);
      check("a tap makes it quiet", field("heard").isEmpty() && sound.state() != dev.ossphone.music.BeatSound.State.PLAYING);
      tap(200.0F, 290.0F);
      draw(2, me, you);
      check("another one brings it back", field("heard").equals(l.key()));
      app.hidden();
      draw(2, me, you);
      check("nothing is heard once the app is left", field("heard").isEmpty());
      app.opened(os);
      draw(2, me, you);
      check("and it goes on when one comes back", field("heard").equals(l.key()));
      you.rooms.begin();
      you.rooms.set();
      for (int i = 0; i < 1500 && !you.rooms.goes(); i++) {
         draw(1, me, you);
      }

      check("the song is loaded and all begin", you.rooms.goes() && field("page").equals("PLAY"));
      Rooms.Seat seat = you.rooms.watch(me.rooms.me());
      int eyes = 0;
      for (int i = 0; i < 1500 && !field("stage").equals("OVER"); i++) {
         you.rooms.live(Math.min(900_000, i * 1500), 0.98, 4, false, new Acts(), i);
         BufferedImage b = draw(1, me, you);
         eyes = Math.max(eyes, me.rooms.people().stream().filter(p -> p.id == me.rooms.me()).mapToInt(p -> p.eyes).sum());
         if (SHOTS.size() == 5 && field("stage").equals("RUNS") && i > 200) {
            SHOTS.add(b);
         }
      }

      you.rooms.live(900_000, 0.98, 4, true, new Acts(), 1.0);
      SHOTS.add(draw(60, me, you));
      check("who plays is told of those who look on, and can be seen", eyes == 1 && seat != null && seat.latest() > 1000.0);
      check("played to its end in the room", field("stage").equals("OVER") && you.rooms.now() == null && you.rooms.table().size() == 2);
      tap(200.0F, 990.0F);
      SHOTS.add(draw(5, me, you));
      check("back in the room", field("page").equals("ROOM") && me.rooms.state() == Rooms.State.IN);
      you.rooms.leave();
      draw(5, me, you);
      check("the room closed: back to the list", field("page").equals("ROOMS"));
      tap(200.0F, 190.0F);
      os.typed("Steve's place");
      SHOTS.add(draw(3, me, you));
      tap(200.0F, 360.0F);
      SHOTS.add(draw(5, me, you));
      check("a room of one's own", me.rooms.own() && field("page").equals("ROOM") && me.rooms.name().equals("Steve's place"));
      os.back();
      draw(2, me);
      check("not left by one press", me.rooms.state() == Rooms.State.IN);
      os.back();
      draw(2, me);
      check("but by two", me.rooms.state() == Rooms.State.OUT);
   }

   public static void main(String[] a) throws Exception {
      Path home = Files.createTempDirectory("ossphone-rooms");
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

      logic();
      try {
         pages(home, a.length > 1 ? a[1] : "en");
      } catch (Throwable t) {
         t.printStackTrace();
         bad = true;
      }

      int n = SHOTS.size();
      BufferedImage out = new BufferedImage(PhoneOS.W * 5, PhoneOS.H * Math.max(1, (n + 4) / 5), BufferedImage.TYPE_INT_RGB);
      for (int i = 0; i < n; i++) {
         out.createGraphics().drawImage(SHOTS.get(i), i % 5 * PhoneOS.W, i / 5 * PhoneOS.H, null);
      }

      javax.imageio.ImageIO.write(out, "png", new java.io.File(a[0] + ".png"));
      System.exit(bad ? 1 : 0);
   }
}
