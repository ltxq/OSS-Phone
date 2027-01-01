package dev.ossphone.air;

import com.google.gson.JsonObject;
import dev.ossphone.cases.Look;
import dev.ossphone.comms.CommsStore;
import dev.ossphone.comms.Identity;
import dev.ossphone.headphones.HeadLook;
import dev.ossphone.headphones.Wearer;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Headphones, cord and strap as other players see them: from one phone to the other, without the game or a network. */
public final class HeadChecks {
   private static int bad;

   private static void check(String what, boolean ok) {
      System.out.println((ok ? "PASS " : "FAIL ") + what);
      bad += ok ? 0 : 1;
   }

   private static final Map<String, Phone> NET = new HashMap<>();

   private static final class Phone {
      final UUID id = UUID.randomUUID();
      final Air air;
      String at;
      String last = "";
      Air.Shown shown = Air.Shown.EVERYONE;

      Phone() throws Exception {
         Path dir = Files.createTempDirectory("ossphone-head");
         Constructor<CommsStore> made = CommsStore.class.getDeclaredConstructor(Path.class);
         made.setAccessible(true);
         CommsStore store = made.newInstance(dir);
         Method load = Identity.class.getDeclaredMethod("load", Path.class);
         load.setAccessible(true);
         Identity identity = (Identity)load.invoke(null, dir.resolve("identity.json"));
         this.air = new Air((Air.Host)Proxy.newProxyInstance(HeadChecks.class.getClassLoader(), new Class<?>[]{Air.Host.class}, (o, m, a) -> switch (m.getName()) {
            case "page" -> {
               this.page((String)a[0], (Object[])a[1]);
               yield null;
            }
            case "identity" -> identity;
            case "store" -> store;
            case "account" -> this.id;
            case "mode" -> Air.Mode.EVERYONE;
            case "shown" -> this.shown;
            case "looksAt" -> Air.Shown.EVERYONE;
            case "keep", "linked", "direct", "hasPicture" -> false;
            default -> null;
         }));
      }

      private void page(String what, Object[] a) {
         if (what.equals("pp.airStart")) {
            this.at = (String)a[0];
            NET.put(this.at, this);
            for (Object name : a) {
               NET.put((String)name, this);
            }
         } else if (what.equals("pp.airSay") && NET.containsKey((String)a[0])) {
            JsonObject o = new JsonObject();
            o.addProperty("s", "note");
            o.addProperty("from", a[2].equals("") ? this.at : (String)a[2]);
            o.addProperty("note", (String)a[1]);
            this.last = (String)a[1];
            NET.get((String)a[0]).air.onPage(o);
         } else if (what.equals("pp.airSay")) {
            JsonObject o = new JsonObject();
            o.addProperty("s", "nobody");
            o.addProperty("from", (String)a[0]);
            this.air.onPage(o);
         }
      }

      void on() {
         JsonObject o = new JsonObject();
         o.addProperty("s", "on");
         o.addProperty("id", this.at);
         this.air.onPage(o);
      }
   }

   private static HeadLook look(String kind, float stiff) {
      HeadLook l = new HeadLook();
      l.kind = kind;
      l.stiff = stiff;
      l.set().cord = 0x123456;
      l.set().left.up = 3.2F;
      return l.fixed();
   }

   private static String told(HeadLook l) throws Exception {
      Method m = Wearer.class.getDeclaredMethod("told");
      m.setAccessible(true);
      Wearer w = new Wearer();
      w.look = l;
      return (String)m.invoke(w);
   }

   private static List<String> ways(String s) {
      return s.isEmpty() ? List.of() : List.of(s.split(" "));
   }

   /** Do both see each other's phone? */
   private static boolean meet(String worldA, String worldB, String serverA, String serverB) throws Exception {
      Phone a = new Phone();
      Phone b = new Phone();
      Air.Held held = new Air.Held(true, false, 0xFF112233, 0xFF445566, "", "");
      Air.Scene ofA = new Air.Scene(worldA, a.id, true, held, List.of(new Air.Near(b.id, "B")), "", ways(serverA));
      Air.Scene ofB = new Air.Scene(worldB, b.id, true, held, List.of(new Air.Near(a.id, "A")), "", ways(serverB));
      a.air.pageReady();
      b.air.pageReady();
      a.air.tick(ofA);
      b.air.tick(ofB);
      a.on();
      b.on();
      for (int i = 0; i < 8; i++) {
         a.air.tick(ofA);
         b.air.tick(ofB);
         Thread.sleep(600);
      }

      return held.equals(b.air.heldBy(a.id)) && held.equals(a.air.heldBy(b.id));
   }

   public static void main(String[] args) throws Exception {
      for (String kind : new String[]{"in", "clip", "over"}) {
         Wearer w = new Wearer();
         String said = told(look(kind, 0.35F));
         check(kind + ": what is said can be read", w.hear(said, new HeadLook.Place()) && told(w.look).equals(said) && w.look.stiff == 0.35F);
      }

      HeadLook plain = look("over", 0.5F);
      plain.over.mark = false;
      Wearer other = new Wearer();
      String without = told(plain);
      plain.over.mark = true;
      String with = told(plain);
      check("others see whether the logo is there", other.hear(without, new HeadLook.Place()) && !other.look.marked() && other.hear(with, new HeadLook.Place()) && other.look.marked());
      check("with the logo it is said as phones before 1.0.0 say it", with.split(",").length == 26 && without.equals(with + ",0"));
      boolean none = true;
      for (String s : new String[]{"", "1", "0,0,0,0,none" + ",1".repeat(30), "0,0,0,0,in,1,1,x" + ",1".repeat(30), "9".repeat(900), ",".repeat(50)}) {
         none &= !new Wearer().hear(s, new HeadLook.Place());
      }

      check("nonsense is no headphones", none);
      Wearer wild = new Wearer();
      check("too much is made less", wild.hear("1,1,1,1,in,1,1,99999,99999,9,9,99999,1,1" + ",99999,99999,99999,99999,1,1".repeat(2), new HeadLook.Place()) && wild.look.stiff == 1.0F && wild.look.set().size <= 1.8F && wild.look.set().length <= 1.5F);

      Look l = new Look();
      l.style = 's';
      l.strap = "pearls";
      l.stiff = 0.8F;
      String s = l.write();
      check("the strap's stiffness is kept", Look.read(s).stiff == 0.8F && l.copy().stiff == 0.8F);
      check("a look from before has the usual one", Look.read(s.substring(0, s.lastIndexOf(';'))).stiff == 0.5F);

      Phone a = new Phone();
      Phone b = new Phone();
      Air.Held held = new Air.Held(true, false, 0xFF112233, 0xFF445566, s, "right,0.0,-15.0,0.0,0.0,0.0,0.0,1,1");
      String head = told(look("in", 0.9F));
      Air.Scene none2 = new Air.Scene("here", b.id, false, List.of(new Air.Near(a.id, "A")));
      Runnable both = () -> b.air.tick(none2);
      a.air.pageReady();
      b.air.pageReady();
      Air.Scene[] shows = {new Air.Scene("here", a.id, false, held, List.of(new Air.Near(b.id, "B")), head)};
      a.air.tick(shows[0]);
      both.run();
      a.on();
      b.on();
      a.air.tick(shows[0]);
      Air.Worn worn = b.air.wornBy(a.id);
      check("headphones are seen with the phone put away", worn != null && worn.head().equals(head) && worn.phone().equals(held) && b.air.heldBy(a.id) == null);
      check("an older phone is told that the hand is empty", a.last.contains("\\\"out\\\":false"));
      Thread.sleep(1100);
      a.air.tick(new Air.Scene("here", a.id, true, held, List.of(new Air.Near(b.id, "B")), head));
      check("and with the phone in the hand", held.equals(b.air.heldBy(a.id)) && b.air.wornBy(a.id) != null);
      Thread.sleep(1100);
      a.air.tick(new Air.Scene("here", a.id, true, held, List.of(new Air.Near(b.id, "B")), ""));
      check("taken off: only the phone is left", held.equals(b.air.heldBy(a.id)) && b.air.wornBy(a.id) == null);
      // The screen, held out.
      Air.Held out = new Air.Held(true, false, 0xFF112233, 0xFF445566, s, held.at(), true);
      Air.Scene shown = new Air.Scene("here", a.id, true, out, List.of(new Air.Near(b.id, "B")), "");
      int[] red = new int[640 * 1366];
      java.util.Arrays.fill(red, 0xFFE02010);
      check("nobody looks: no picture is wanted", !a.air.mine().wants());
      Thread.sleep(1100);
      a.air.tick(shown);
      both.run();
      check("held out: somebody close by looks", b.air.heldBy(a.id).shown() && a.air.mine().wants());
      a.air.mine().picture(red, 640, 1366);
      Glimpse.Seen seen = null;
      for (int i = 0; i < 20 && (seen = b.air.screenOf(a.id)) == null; i++) {
         Thread.sleep(100);
         a.air.tick(shown);
      }

      int px = seen == null ? 0 : seen.levels()[0][seen.w() * seen.h() / 2];
      check("and sees what is on it", (px & 0xFF) > 200 && (px >> 16 & 0xFF) < 60);
      for (int i = 0; i < 30 && seen.w() < 384; i++) {
         Thread.sleep(100);
         a.air.tick(shown);
         seen = b.air.screenOf(a.id);
      }

      check("sharp once it rests", seen.w() == 384);
      String before = a.last;
      Thread.sleep(600);
      a.air.tick(shown);
      check("nothing new: nothing is sent", a.last.equals(before));
      a.air.tick(new Air.Scene("here", a.id, true, held, List.of(new Air.Near(b.id, "B")), ""));
      both.run();
      check("taken back: gone, and no more pictures", b.air.screenOf(a.id) == null && !a.air.mine().wants());
      Thread.sleep(1100);
      a.shown = Air.Shown.NOBODY;
      a.air.tick(shows[0]);
      check("nobody sees them who shall not", b.air.heldBy(a.id) == null && b.air.wornBy(a.id) == null);
      check("two versions that name the world differently", meet("seed 1", "spawn 2", "play.example.net", "play.example.net"));
      check("other versions, one by name and one by number", meet("seed 1", "spawn 2", "play.example.net 1.2.3.4", "1.2.3.4"));
      check("one world, two addresses", meet("seed 1", "seed 1", "play.example.net", "10.0.0.7"));
      check("one at home, one from outside", meet("seed 1", "seed 1", "", "play.example.net"));
      check("two servers", !meet("seed 1", "seed 2", "play.example.net", "other.example.net"));
      System.out.println(bad == 0 ? "ALL PASS" : bad + " FAILED");
      System.exit(bad == 0 ? 0 : 1);
   }
}
