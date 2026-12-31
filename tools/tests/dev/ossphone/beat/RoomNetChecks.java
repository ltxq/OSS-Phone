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
         b.rooms.add(new Rooms.Song("a".repeat(32), "One", "", "", 4, 0, 5, ""));
         check("a song goes there and back", until(5, () -> b.rooms.songs().size() == 1 && a.rooms.songs().size() == 1, a, b, c));
         c.rooms.join(card, "no");
         check("a wrong password stays out", until(20, () -> c.rooms.problem().equals("Wrong password"), a, b, c));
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
