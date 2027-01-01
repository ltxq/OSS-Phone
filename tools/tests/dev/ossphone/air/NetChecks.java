package dev.ossphone.air;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.ossphone.cases.Look;
import dev.ossphone.comms.CommsStore;
import dev.ossphone.comms.Identity;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.UUID;

/**
 * Do players see each other's phones over a network as strict as the real one? The rules of the server here were measured on
 * 0.peerjs.com on 2027-01-01: a line that sends more than 16 notes in 10 seconds, or one note of more than some 4060
 * characters, is cut; a note to somebody who is not there waits 5 seconds for them and is then said to be for nobody.
 * Time is made up, so minutes pass at once.
 */
public final class NetChecks {
   /** As the page was before: what could not be sent for want of a line counted as "nobody there". */
   private static final boolean OLD_PAGE = Boolean.getBoolean("oldpage");
   private static final int MOST = 16;
   private static final long WINDOW = 10_000L;
   private static final int LONGEST = 4060;
   private static int bad;
   private static long now;
   private static long order;

   private record Event(long at, long nr, Runnable what) {
   }

   private static final PriorityQueue<Event> EVENTS = new PriorityQueue<>(java.util.Comparator.comparingLong(Event::at).thenComparingLong(Event::nr));
   private static final Map<String, Line> LINES = new HashMap<>();
   private static final Map<String, List<Runnable>> WAITING = new HashMap<>();
   private static final List<Phone> PHONES = new ArrayList<>();
   private static int cuts;

   private static void after(long ms, Runnable r) {
      EVENTS.add(new Event(now + ms, order++, r));
   }

   private static void check(String what, boolean ok) {
      System.out.println((ok ? "PASS " : "FAIL ") + what);
      bad += ok ? 0 : 1;
   }

   /** One name of one phone on the network. */
   private static final class Line {
      final Phone of;
      final String name;
      final boolean first;
      boolean open;
      boolean wanted = true;
      long wait = 2000L;
      final ArrayDeque<Long> sent = new ArrayDeque<>();

      Line(Phone of, String name, boolean first) {
         this.of = of;
         this.name = name;
         this.first = first;
         after(500L, this::connect);
      }

      void connect() {
         if (!this.wanted || this.open) {
            return;
         }

         this.open = true;
         this.sent.clear();
         LINES.put(this.name, this);
         if (this.first) {
            this.of.page("on", "id", this.name);
         }

         List<Runnable> w = WAITING.remove(this.name);
         if (w != null) {
            w.forEach(Runnable::run);
         }
      }

      void close() {
         this.wanted = false;
         this.open = false;
         LINES.remove(this.name, this);
      }

      void cut() {
         cuts++;
         this.open = false;
         LINES.remove(this.name, this);
         if (this.first) {
            this.of.page("off", "id", this.name);
         }

         after(this.wait, this::connect);
         this.wait = Math.min(60_000L, this.wait * 2L);
      }

      void say(String to, String note) {
         if (!this.open) {
            this.of.page(OLD_PAGE ? "nobody" : "late", "from", to);
            return;
         }

         this.of.sentNotes++;
         while (!this.sent.isEmpty() && now - this.sent.peek() >= WINDOW) {
            this.sent.poll();
         }

         this.sent.add(now);
         if (this.sent.size() > MOST || new JsonPrimitive(note).toString().length() > LONGEST) {
            this.cut();
            return;
         }

         Line there = LINES.get(to);
         if (there != null) {
            after(250L, () -> there.of.note(this.name, note));
            return;
         }

         boolean[] done = {false};
         WAITING.computeIfAbsent(to, k -> new ArrayList<>()).add(() -> {
            if (!done[0]) {
               done[0] = true;
               after(150L, () -> {
                  Line come = LINES.get(to);
                  if (come != null) {
                     come.of.note(this.name, note);
                  }
               });
            }
         });
         after(5200L, () -> {
            if (!done[0]) {
               done[0] = true;
               if (this.open) {
                  this.of.page("nobody", "from", to);
               }
            }
         });
      }
   }

   private static final class Phone {
      final UUID id = UUID.randomUUID();
      final String name;
      final Air air;
      final Identity identity;
      final CommsStore store;
      final List<Line> lines = new ArrayList<>();
      final Map<UUID, Phone> links = new HashMap<>();
      List<String> server = List.of("play.example.net", "1.2.3.4");
      String room = "seed 1";
      Air.Held held;
      boolean out;
      String head = "";
      boolean here = true;
      int sentNotes;
      String spawn = "";
      final Map<String, byte[]> pictures = new HashMap<>();
      /** Who this one sees, and nobody else. */
      final List<Air.Near> crowd = new ArrayList<>();

      Phone(String name) throws Exception {
         this.name = name;
         Path dir = Files.createTempDirectory("ossphone-net");
         Constructor<CommsStore> made = CommsStore.class.getDeclaredConstructor(Path.class);
         made.setAccessible(true);
         this.store = made.newInstance(dir);
         Method load = Identity.class.getDeclaredMethod("load", Path.class);
         load.setAccessible(true);
         this.identity = (Identity)load.invoke(null, dir.resolve("identity.json"));
         this.air = new Air((Air.Host)Proxy.newProxyInstance(NetChecks.class.getClassLoader(), new Class<?>[]{Air.Host.class}, (o, m, a) -> switch (m.getName()) {
            case "page" -> {
               this.asked((String)a[0], (Object[])a[1]);
               yield null;
            }
            case "identity" -> this.identity;
            case "store" -> this.store;
            case "account" -> this.id;
            case "mode" -> Air.Mode.OPEN;
            case "shown", "looksAt" -> Air.Shown.EVERYONE;
            case "keep" -> false;
            case "hasPicture" -> this.pictures.containsKey((String)a[0]);
            case "picture" -> this.pictures.get((String)a[0]);
            case "takePicture" -> {
               this.pictures.put((String)a[0], (byte[])a[1]);
               yield null;
            }
            case "linked" -> this.links.containsKey((UUID)a[0]);
            case "direct" -> {
               Phone to = this.links.get((UUID)a[0]);
               if (to != null) {
                  JsonObject d = ((JsonObject)a[1]).deepCopy();
                  after(60L, () -> to.direct(this, d));
               }

               yield to != null;
            }
            default -> null;
         }));
         PHONES.add(this);
      }

      /** By name: the check has to run with an Air that has no such thing yet. */
      void direct(Phone from, JsonObject b) {
         try {
            Air.class.getMethod("onDirect", UUID.class, String.class, JsonObject.class).invoke(this.air, from.id, from.identity.publicKey(), b);
         } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
         }
      }

      private void asked(String what, Object[] a) {
         switch (what) {
            case "pp.airStart" -> {
               // As the page does it: names that stay keep their line.
               List<Line> old = List.copyOf(this.lines);
               this.lines.clear();
               for (int i = 0; i < a.length; i++) {
                  String n = (String)a[i];
                  Line kept = OLD_PAGE ? null : old.stream().filter(l -> l.name.equals(n)).findFirst().orElse(null);
                  this.lines.add(kept != null ? kept : new Line(this, n, i == 0));
                  if (kept != null && i == 0 && kept.open) {
                     after(1L, () -> this.page("on", "id", n));
                  }
               }

               old.stream().filter(l -> !this.lines.contains(l)).forEach(Line::close);
            }
            case "pp.airStop" -> {
               this.lines.forEach(Line::close);
               this.lines.clear();
            }
            case "pp.airSay" -> {
               String from = (String)a[2];
               for (Line l : List.copyOf(this.lines)) {
                  if (from.isEmpty() ? l.first : l.name.equals(from)) {
                     l.say((String)a[0], (String)a[1]);
                  }
               }
            }
            default -> {
            }
         }
      }

      void page(String s, String key, String value) {
         JsonObject o = new JsonObject();
         o.addProperty("s", s);
         o.addProperty(key, value);
         this.air.onPage(o);
      }

      void note(String from, String note) {
         JsonObject o = new JsonObject();
         o.addProperty("s", "note");
         o.addProperty("from", from);
         o.addProperty("note", note);
         this.air.onPage(o);
      }

      void tick() {
         if (!this.here) {
            this.air.tick(null);
            return;
         }

         List<Air.Near> near = new ArrayList<>(this.crowd);
         for (Phone p : PHONES) {
            if (p != this && p.here && p.room.equals(this.room)) {
               near.add(new Air.Near(p.id, p.name, 3.0));
            }
         }

         this.air.tick(new Air.Scene(this.room, this.id, this.out, this.held, near, this.head, this.server, this.spawn));
      }

      void crowd(int n) {
         for (int i = 0; i < n; i++) {
            this.crowd.add(new Air.Near(UUID.randomUUID(), "Nobody" + i, 10.0 + i));
         }
      }

      void holds(String look, boolean shown) {
         this.held = new Air.Held(false, false, 0xFF112233, 0xFF445566, look, "", shown);
         this.out = true;
      }

      boolean sees(Phone o) {
         return o.held.equals(this.air.heldBy(o.id));
      }
   }

   private static void run(long ms) {
      run(ms, () -> false);
   }

   /** @return after how many seconds it was so; -1: never */
   private static double run(long ms, java.util.function.BooleanSupplier until) {
      long from = now;
      while (now - from < ms) {
         now += 50L;
         while (!EVENTS.isEmpty() && EVENTS.peek().at() <= now) {
            EVENTS.poll().what().run();
         }

         if (now % 500L == 0L) {
            for (Phone p : List.copyOf(PHONES)) {
               p.tick();
            }
         }

         if (until.getAsBoolean()) {
            return (now - from) / 1000.0;
         }
      }

      return -1.0;
   }

   private static void fresh() {
      EVENTS.clear();
      LINES.clear();
      WAITING.clear();
      PHONES.clear();
      cuts = 0;
      now += 1_000_000L;
      now -= now % 500L;
   }

   private static Phone[] two() throws Exception {
      fresh();
      Phone a = new Phone("A");
      Phone b = new Phone("B");
      a.air.pageReady();
      b.air.pageReady();
      return new Phone[]{a, b};
   }

   private static void friends(Phone a, Phone b) {
      a.store.met(b.id, b.name, b.identity.publicKey(), true);
      b.store.met(a.id, a.name, a.identity.publicKey(), true);
   }

   private static void within(String what, double most, double took) {
      check(what + ": " + (took < 0.0 ? "never" : "after " + took + " s") + " (at most " + most + "), line cut " + cuts + "x", took >= 0.0 && took <= most && cuts == 0);
   }

   private static double both(Phone a, Phone b, long ms) {
      return run(ms, () -> a.sees(b) && b.sees(a));
   }

   /** How much of the time {@code a} is seen by {@code b}, in percent. */
   private static int seen(Phone a, Phone b, long ms) {
      int[] n = new int[2];
      run(ms, () -> {
         n[0]++;
         n[1] += b.sees(a) ? 1 : 0;
         return false;
      });
      return n[1] * 100 / n[0];
   }

   private static String stickers(String own) {
      Look l = new Look();
      l.style = 's';
      for (int i = 0; i < Look.MAX_STICKERS; i++) {
         l.stickers.add(new Look.Sticker(i == 0 && own != null ? "i:" + own : "p:heart", 10.0F + i, 20.0F + i * 8, 20.0F, 0.3F, false, true));
      }

      return l.write();
   }

   public static void main(String[] args) throws Exception {
      now = System.currentTimeMillis();
      Air.clock = () -> now;
      Phone[] p = two();
      Phone a = p[0];
      Phone b = p[1];
      a.holds("", false);
      b.holds("", false);
      within("two meet", 4.0, both(a, b, 60_000L));
      check("and go on seeing each other", seen(a, b, 180_000L) == 100);

      p = two();
      a = p[0];
      b = p[1];
      a.crowd(45);
      b.crowd(45);
      a.holds("", false);
      b.holds("", false);
      within("two among 45 without the phone", 6.0, both(a, b, 240_000L));
      check("and go on seeing each other in the crowd", seen(a, b, 180_000L) == 100 && cuts == 0);
      a.holds("", true);
      Phone a1 = a;
      Phone b1 = b;
      within("a change in a crowd is seen", 3.0, run(60_000L, () -> b1.sees(a1)));

      p = two();
      a = p[0];
      b = p[1];
      a.holds(stickers(null), false);
      b.holds("", false);
      a.head = "1,1,0,0,in,1,1";
      within("a case full of stickers", 4.0, both(a, b, 60_000L));

      p = two();
      a = p[0];
      b = p[1];
      Look words = new Look();
      words.style = 's';
      for (int i = 0; i < Look.MAX_STICKERS; i++) {
         words.stickers.add(new Look.Sticker("t:ff0000:" + "\u0e2a\u0e27\u0e31\u0e2a\u0e14\u0e35".repeat(20) + i, 1.0F, 2.0F, 20.0F, 0.0F, false, true));
      }

      a.holds(words.write(), false);
      b.holds("", false);
      check("that case is too much for one note", Air.pieces(words.write()).size() > 1);
      within("a case with much Thai on it, told in pieces", 4.0, both(a, b, 60_000L));
      String picture = "{\"b\":\"" + "Ab+/".repeat(2400) + "\"}";
      List<String> pieces = Air.pieces(picture);
      check("a picture of one's own: " + pieces.size() + " pieces, all small enough", pieces.size() <= 6 && pieces.stream().allMatch(x -> Air.weight(x) <= LONGEST));

      // Their page needs a while longer to start; nobody waits for the end of a long silence.
      fresh();
      a = new Phone("A");
      b = new Phone("B");
      a.air.pageReady();
      a.holds("", false);
      b.holds("", false);
      run(47_000L);
      b.air.pageReady();
      within("the other's phone starts 47 s later", 4.0, both(a, b, 90_000L));

      fresh();
      a = new Phone("A");
      b = new Phone("B");
      a.air.pageReady();
      a.holds("", false);
      run(47_000L);
      b.air.pageReady();
      Phone a2 = a;
      Phone b2 = b;
      within("and also if they hold nothing themselves", 4.0, run(90_000L, () -> b2.sees(a2)));

      for (int away : new int[]{2, 5, 20, 70}) {
         p = two();
         a = p[0];
         b = p[1];
         a.holds("", false);
         b.holds("", false);
         run(20_000L);
         b.here = false;
         run(away * 1000L);
         b.here = true;
         Phone a3 = a;
         Phone b3 = b;
         within("left the server and back after " + away + " s", 4.0, run(90_000L, () -> a3.sees(b3) && b3.sees(a3)));
      }

      p = two();
      a = p[0];
      b = p[1];
      a.holds("", false);
      b.holds("", false);
      run(20_000L);
      a.room = "seed 2";
      run(3_000L);
      b.room = "seed 2";
      within("both go through a portal, one after the other", 4.0, both(a, b, 90_000L));

      // The line goes down for reasons of its own.
      p = two();
      a = p[0];
      b = p[1];
      a.holds("", false);
      b.holds("", false);
      run(20_000L);
      a.lines.forEach(Line::cut);
      b.lines.get(0).cut();
      cuts = 0;
      a.holds(stickers(null), false);
      within("a change while the line is down", 6.0, both(a, b, 90_000L));
      check("the line was no reason to look elsewhere", seen(a, b, 60_000L) == 100);

      fresh();
      List<Phone> many = new ArrayList<>();
      for (int i = 0; i < 20; i++) {
         Phone m = new Phone("P" + i);
         m.air.pageReady();
         m.holds("", false);
         many.add(m);
      }

      within("twenty phones in one place, everybody sees everybody", 25.0, run(240_000L, () -> many.stream().allMatch(x -> many.stream().allMatch(y -> x == y || x.sees(y)))));
      int least = 100;
      for (int i = 0; i < 3; i++) {
         least = Math.min(least, seen(many.get(i), many.get(19 - i), 60_000L));
      }

      check("and that stays so: " + least + " %, line cut " + cuts + "x", least == 100 && cuts == 0);

      // Pictures of one's own on the case, as large as they get.
      for (int how = 0; how < 3; how++) {
         p = two();
         a = p[0];
         b = p[1];
         if (how > 0) {
            friends(a, b);
         }

         if (how == 2) {
            a.links.put(b.id, b);
            b.links.put(a.id, a);
         }

         Look l = new Look();
         l.style = 's';
         java.util.Random dots = new java.util.Random(3);
         for (int i = 0; i < 4; i++) {
            String id = "00112233445566" + (10 + i);
            byte[] d = new byte[7000];
            dots.nextBytes(d);
            a.pictures.put(id, d);
            l.stickers.add(new Look.Sticker("i:" + id, i * 5.0F, 2.0F, 20.0F, 0.0F, false, true));
         }

         a.holds(l.write(), false);
         Phone a5 = a;
         Phone b5 = b;
         within("four pictures of one's own on a case, " + new String[]{"strangers", "friends", "friends with a link"}[how], how == 2 ? 5.0 : 30.0,
            run(180_000L, () -> a5.pictures.entrySet().stream().allMatch(e -> java.util.Arrays.equals(e.getValue(), b5.pictures.get(e.getKey())))));
         check("and the phone is seen all the while", seen(a, b, 30_000L) == 100);
      }

      // The newest version knows the world by another name, and they came by other addresses.
      p = two();
      a = p[0];
      b = p[1];
      a.server = List.of("play.example.net", "1.2.3.4");
      b.server = List.of("asia.example.net", "5.6.7.8");
      a.spawn = "spawn minecraft:overworld 42";
      b.room = "spawn minecraft:overworld 42";
      Phone a6 = a;
      Phone b6 = b;
      a.crowd.add(new Air.Near(b.id, "B", 3.0));
      b.crowd.add(new Air.Near(a.id, "A", 3.0));
      a.holds("", false);
      b.holds("", false);
      within("two versions and two addresses", 25.0, run(90_000L, () -> a6.sees(b6) && b6.sees(a6)));
      // A plugin that lets the compass follow somebody moves the spawn all the time.
      int gone = 0;
      for (int i = 0; i < 60; i++) {
         b.room = "spawn minecraft:overworld " + (100 + i);
         run(1000L);
         gone += a.sees(b) && b.sees(a) ? 0 : 1;
      }

      check("a compass that follows somebody hides nobody: gone " + gone + " times", gone == 0 && cuts == 0);

      for (boolean link : new boolean[]{false, true}) {
         p = two();
         a = p[0];
         b = p[1];
         friends(a, b);
         String how = link ? ", friends with a link" : "";
         if (link) {
            a.links.put(b.id, b);
            b.links.put(a.id, a);
         }

         a.holds("", true);
         run(8_000L);
         Phone a4 = a;
         Phone b4 = b;
         int[] red = new int[640 * 1366];
         java.util.Random dots = new java.util.Random(7);
         for (int i = 0; i < red.length; i++) {
            red[i] = 0xFF000000 | dots.nextInt(0x1000000);
         }

         long last = now;
         int pictures = 0;
         long number = -1L;
         for (int i = 0; i < 60; i++) {
            if (a.air.mine().wants() || i % 4 == 0) {
               a.air.mine().picture(red, 640, 1366);
            }

            Thread.sleep(60);
            run(500L);
            Glimpse.Seen s = b4.air.screenOf(a4.id);
            if (s != null && s.number() != number) {
               number = s.number();
               pictures++;
            }
         }

         check("a held-out screen is seen" + how + ": " + pictures + " pictures in " + (now - last) / 1000 + " s, line cut " + cuts + "x", pictures >= (link ? 8 : 3) && cuts == 0);
         check("and so is the phone all the while" + how, seen(a, b, 30_000L) == 100);
      }

      System.out.println(bad == 0 ? "ALL PASS" : bad + " FAILED");
      System.exit(bad == 0 ? 0 : 1);
   }
}
