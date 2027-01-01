package dev.ossphone.beat;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.ossphone.comms.LocalHttp;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.BooleanSupplier;
import dev.ossphone.tiktok.web.WebEngine;
import dev.ossphone.tiktok.web.WebEngineOptions;
import dev.ossphone.tiktok.web.WebPage;

/** NiaMania's rooms over the real network, from three pages of a real browser, in a hall of their own. Needs the internet. */
public final class RoomNetChecks {
   private static boolean bad;
   private static final long BEGAN = System.nanoTime();
   private static final String HALL = "ossnia1-check-" + Long.toHexString(new java.security.SecureRandom().nextLong());

   private static void check(String what, boolean ok) {
      System.out.printf("%s %s (%.1f s)%n", ok ? "PASS" : "FAIL", what, (System.nanoTime() - BEGAN) / 1.0E9);
      bad |= !ok;
   }

   private static final class End implements Rooms.Line {
      final String name;
      final WebPage page;
      final Rooms rooms = new Rooms(this);
      volatile boolean here;
      volatile boolean looks;

      End(WebEngine engine, LocalHttp http, String name) throws Exception {
         this.name = name;
         this.page = engine.createPage(new WebPage.Options(name, 64, 64, 1.0, WebPage.Format.JPEG, 88, "", http.url("comms.html")));
         this.page.onMessage(t -> {
            JsonObject o = JsonParser.parseString(t).getAsJsonObject();
            switch (o.get("t").getAsString()) {
               case "ready" -> this.here = true;
               case "rooms" -> this.rooms.onPage(o);
               default -> {
               }
            }
         });
         this.page.setFrameRate(1);
      }

      @Override
      public boolean ready() {
         return this.here;
      }

      @Override
      public void page(String f, Object... a) {
         StringBuilder b = new StringBuilder(f).append('(');
         for (int i = 0; i < a.length; i++) {
            b.append(i > 0 ? "," : "").append(a[i] instanceof JsonObject o ? o.toString() : new com.google.gson.Gson().toJson(a[i]));
         }

         this.page.eval(b.append(')').toString());
      }

      @Override
      public JsonObject setup() {
         JsonObject o = new JsonObject();
         o.addProperty("hall", HALL);
         JsonArray ice = new JsonArray();
         JsonObject s = new JsonObject();
         s.addProperty("urls", "stun:stun.l.google.com:19302");
         ice.add(s);
         o.add("iceServers", ice);
         return o;
      }

      @Override
      public String name() {
         return this.name;
      }
   }

   private static boolean until(int seconds, BooleanSupplier what, End... all) throws Exception {
      for (int i = 0; i < seconds * 20; i++) {
         for (End e : all) {
            if (e.looks) {
               e.rooms.look();
            }

            e.rooms.tick();
         }

         if (what.getAsBoolean()) {
            return true;
         }

         Thread.sleep(50L);
      }

      return false;
   }

   /** One plays, another comes in the middle of the song and sees all of it, from the beginning on. */
   private static void watch(End a, End b, End c, Rooms.Card card) throws Exception {
      a.rooms.has(true);
      b.rooms.has(true);
      check("both have the song", until(5, () -> a.rooms.people().stream().allMatch(p -> p.has), a, b, c));
      a.rooms.begin();
      check("it is loaded", until(5, () -> b.rooms.now() != null, a, b, c));
      a.rooms.set();
      b.rooms.set();
      check("and begins", until(5, () -> b.rooms.goes(), a, b, c));
      Acts acts = new Acts();
      java.util.Random r = new java.util.Random(4);
      java.util.List<Acts.Act> did = new java.util.ArrayList<>();
      double[] at = {0.0};
      // Far more than one message holds.
      for (int i = 0; i < 9000; i++) {
         press(acts, did, at, r);
      }

      b.rooms.live(1000, 0.9, 5, false, acts, at[0]);
      until(1, () -> false, a, b, c);
      c.rooms.join(card, "word");
      check("somebody comes in while they play", until(20, () -> c.rooms.state() == Rooms.State.IN && c.rooms.goes(), a, b, c));
      Rooms.Seat seat = c.rooms.watch(b.rooms.me());
      check("and may look on", seat != null);
      if (seat == null) {
         return;
      }

      java.util.List<Acts.Act> seen = new java.util.ArrayList<>();
      long[] last = {System.nanoTime(), 0L};
      until(6, () -> {
         for (int i = 0; i < 3; i++) {
            press(acts, did, at, r);
         }

         b.rooms.live(2000, 0.9, 5, false, acts, at[0]);
         java.util.List<Acts.Act> more = seat.fresh();
         seen.addAll(more);
         long now = System.nanoTime();
         if (!more.isEmpty()) {
            last[1] = seen.size() > 9000 ? Math.max(last[1], now - last[0]) : 0L;
            last[0] = now;
         }

         return false;
      }, a, b, c);
      b.rooms.live(3000, 0.95, 7, true, acts, at[0]);
      check("they see it to its end", until(5, () -> {
         seen.addAll(seat.fresh());
         return seat.over();
      }, a, b, c));
      check("every press of " + did.size() + " came, in " + acts.size() + " bytes", seen.equals(did));
      System.out.println("longest wait for more: " + last[1] / 1_000_000L + " ms");
      a.rooms.live(1, 0.5, 1, true, new Acts(), 1.0);
      check("the song is over", until(5, () -> c.rooms.now() == null, a, b, c));
      c.rooms.leave();
      check("who looked on is gone", until(8, () -> a.rooms.people().size() == 2, a, b, c));
   }

   private static void press(Acts acts, java.util.List<Acts.Act> did, double[] at, java.util.Random r) {
      at[0] = Acts.exact(at[0] + r.nextInt(200) / 10.0);
      int what = r.nextInt(8);
      acts.add(what, at[0]);
      did.add(new Acts.Act(at[0], what));
   }

   public static void main(String[] args) throws Exception {
      Path home = Files.createTempDirectory("ossphone-roomnet");
      LocalHttp http = new LocalHttp();
      WebEngine engine = new WebEngine(new WebEngineOptions(home, "", List.of()));
      engine.start();
      End a = new End(engine, http, "Alice");
      End b = new End(engine, http, "Bob");
      End c = new End(engine, http, "Carl");
      check("the pages are there", until(25, () -> a.here && b.here && c.here, a, b, c));
      a.rooms.make("Net", "word");
      check("a room is open", until(12, () -> a.rooms.state() == Rooms.State.IN, a, b, c));
      b.looks = true;
      check("another phone finds it in the hall", until(35, () -> b.rooms.cards().size() == 1, a, b, c));
      if (b.rooms.cards().size() == 1) {
         Rooms.Card card = b.rooms.cards().get(0);
         b.rooms.join(card, "word");
         check("and is in, straight from computer to computer", until(20, () -> b.rooms.state() == Rooms.State.IN && b.rooms.people().size() == 2, a, b, c));
         b.rooms.add(new Rooms.Song("a".repeat(32), "One", "", "", 4, 0, 60, "", ""));
         check("a song goes there and back", until(5, () -> b.rooms.songs().size() == 1 && a.rooms.songs().size() == 1, a, b, c));
         c.rooms.join(card, "no");
         check("a wrong password stays out", until(20, () -> c.rooms.problem().equals("Wrong password"), a, b, c));
         watch(a, b, c, card);
      }

      b.rooms.leave();
      check("leaving is seen", until(8, () -> a.rooms.people().size() == 1, a, b, c));
      a.rooms.leave();
      b.looks = false;
      c.looks = true;
      check("the room is gone from the list, whoever keeps it", until(5, () -> false, a, b, c) || until(25, () -> c.rooms.listed() && c.rooms.cards().isEmpty(), a, b, c));
      engine.close();
      System.exit(bad ? 1 : 0);
   }
}
