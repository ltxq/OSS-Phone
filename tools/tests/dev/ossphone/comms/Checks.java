package dev.ossphone.comms;

import dev.ossphone.SafeFile;
import dev.ossphone.os.Reminders;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/** Checks that need no game: sh test.sh */
public final class Checks {
   private static int bad;

   private static void check(String what, boolean ok) {
      System.out.println((ok ? "PASS " : "FAIL ") + what);
      bad += ok ? 0 : 1;
   }

   private static List<String> names(Path dir) throws Exception {
      try (var s = Files.list(dir)) {
         return s.map(p -> p.getFileName().toString()).sorted().toList();
      }
   }

   public static void main(String[] args) throws Exception {
      files(Files.createTempDirectory("ossphone-files"));
      contacts(Files.createTempDirectory("ossphone-contacts"));
      calendar();
      marks(Files.createTempDirectory("ossphone-marks"));
      identity(Files.createTempDirectory("ossphone-keys"));
      plug();
      pairing();
      rows();
      System.exit(bad == 0 ? 0 : 1);
   }

   private static void rows() {
      // Two rows of one pixel, red in the lowest byte as the graphics card has them.
      int[] gl = {0x0000FF, 0xFF0000};
      dev.ossphone.camera.Lens.order(gl, 1, 2, true);
      check("rows from the bottom are turned over", gl[0] == 0x0000FF && gl[1] == 0xFF0000);
      int[] vulkan = {0x0000FF, 0xFF0000};
      dev.ossphone.camera.Lens.order(vulkan, 1, 2, false);
      check("rows from the top stay where they are", vulkan[0] == 0xFF0000 && vulkan[1] == 0x0000FF);
      int[] odd = {0x000001, 0x000002, 0x000003};
      dev.ossphone.camera.Lens.order(odd, 1, 3, false);
      check("the middle row gets its colours too", odd[1] == 0x020000 && odd[2] == 0x030000);
   }

   private static void pairing() {
      Remote.Device d = new Remote.Device();
      d.paired = 1_000_000_000_000L;
      long day = 24L * 60 * 60 * 1000;
      check("a paired phone stays for a day", !Remote.expired(d, d.paired) && !Remote.expired(d, d.paired + day - 1));
      check("after a day it has to be paired again", Remote.expired(d, d.paired + day));
      check("a clock set far back does not keep it for ever", Remote.expired(d, d.paired - day - 1));
   }

   private static void files(Path dir) throws Exception {
      Path f = dir.resolve("sub").resolve("a.json");
      SafeFile.write(f, "one");
      SafeFile.write(f, "two");
      check("a saved file holds the newest text", Files.readString(f).equals("two"));
      check("saving leaves no other files", names(f.getParent()).equals(List.of("a.json")));
      check("a file that is not there reads as null", SafeFile.read(dir.resolve("none"), s -> s) == null);
      for (int i = 0; i < 2; i++) {
         SafeFile.write(f, "broken" + i);
         String read = SafeFile.read(f, s -> {
            throw new IllegalStateException("not JSON");
         });
         check("a damaged file reads as null", read == null);
      }

      SafeFile.write(f, "new");
      check("every damaged file is kept beside the new one", names(f.getParent()).equals(List.of("a.json", "a.json.broken", "a.json.broken-2"))
         && Files.readString(f.resolveSibling("a.json.broken")).equals("broken0") && Files.readString(f.resolveSibling("a.json.broken-2")).equals("broken1"));
      Thread[] all = new Thread[8];
      for (int i = 0; i < all.length; i++) {
         String text = String.valueOf(i).repeat(50_000);
         all[i] = new Thread(() -> {
            try {
               for (int k = 0; k < 10; k++) {
                  SafeFile.write(f, text);
               }
            } catch (Exception e) {
               check("threads can save at once: " + e, false);
            }
         });
         all[i].start();
      }

      for (Thread t : all) {
         t.join();
      }

      String s = Files.readString(f);
      check("saved by many threads it is still one whole text", s.length() == 50_000 && s.chars().distinct().count() == 1L);
   }

   private static void contacts(Path dir) throws Exception {
      UUID friend = UUID.randomUUID();
      new CommsStore(dir).ensure(friend, "Friend");
      Path f = dir.resolve("contacts.json");
      String cut = Files.readString(f).substring(0, 60);
      Files.writeString(f, cut);
      new CommsStore(dir).ensure(UUID.randomUUID(), "Other");
      check("contacts cut off by a crash are not written over", Files.exists(dir.resolve("contacts.json.broken")) && Files.readString(dir.resolve("contacts.json.broken")).equals(cut));
   }

   private static void calendar() {
      LocalDate d = LocalDate.of(2026, 12, 27);
      Reminders.Event e = new Reminders.Event();
      e.day = d.toEpochDay();
      e.at = 23 * 60;
      e.before = 1440;
      check("a day before: not yet", e.due(d.minusDays(1).atTime(22, 59)) == null);
      check("a day before: the evening before", d.equals(e.due(d.minusDays(1).atTime(23, 0))));
      check("a day before: the game was opened only on the day", d.equals(e.due(d.atTime(10, 0))));
      check("a day before: half an hour after the start it is over", e.due(d.atTime(23, 30)) == null);
      e.at = -1;
      check("all day, a day before: also on the day", d.equals(e.due(d.atTime(8, 0))));
      e.at = 30;
      e.before = 60;
      check("an hour before, over midnight", d.equals(e.due(d.minusDays(1).atTime(23, 40))) && d.equals(e.due(d.atTime(0, 10))));
      e.before = -1;
      check("never", e.due(d.atTime(0, 30)) == null);
      e.before = 1440;
      e.at = 23 * 60;
      e.repeat = Reminders.WEEKLY;
      check("every week: the next one", d.plusDays(7).equals(e.due(d.plusDays(7).atTime(9, 0))));
   }

   private static void marks(Path dir) {
      CommsStore s = new CommsStore(dir);
      UUID friend = UUID.randomUUID();
      s.ensure(friend, "Friend");
      CommsStore.Message m = s.addMine(friend, "hello");
      s.setStatus(friend, m.id, CommsStore.DELIVERED);
      s.mark(friend, m.id, true, "A", true);
      check("a reaction waits until it is confirmed", new CommsStore(dir).marksWaiting(friend).size() == 1);
      s.mark(friend, m.id, true, "B", true);
      s.markCame(friend, m.id, true, "A");
      check("a confirmation of an older reaction does not count", s.marksWaiting(friend).size() == 1);
      s.markCame(friend, m.id, true, "B");
      check("a confirmed reaction is done", s.marksWaiting(friend).isEmpty() && new CommsStore(dir).marksWaiting(friend).isEmpty());
      s.mark(friend, m.id, true, null, true);
      s.markCame(friend, m.id, true, null);
      check("taking a reaction off is confirmed too", s.marksWaiting(friend).isEmpty());
      s.markWaits(friend, m.id, true);
      check("a reaction that did not go out waits again", s.marksWaiting(friend).size() == 1);
   }

   private static void identity(Path dir) throws Exception {
      Identity a = Identity.load(dir.resolve("a.json"));
      UUID who = UUID.randomUUID();
      Path both = Files.createDirectories(dir.resolve("common"));
      Identity n = a.renew(dir.resolve("a.json"), both, who);
      com.google.gson.JsonObject hi = new com.google.gson.JsonObject();
      hi.add("was", n.before());
      check("a new key is another one, and is kept", !n.publicKey().equals(a.publicKey()) && Identity.load(dir.resolve("a.json"), both, who).publicKey().equals(n.publicKey()));
      check("friends of the old key take the new one over", Identity.handedOver(hi, a.publicKey(), n.publicKey()));
      check("but not for somebody else's", !Identity.handedOver(hi, a.publicKey(), Identity.load(dir.resolve("x.json")).publicKey()));
      check("and the old key is nobody to friends of the new one", !Identity.handedOver(hi, n.publicKey(), a.publicKey()));
      Identity third = n.renew(dir.resolve("a.json"), both, who);
      com.google.gson.JsonObject later = new com.google.gson.JsonObject();
      later.add("was", third.before());
      check("two new keys in a row: friends of the first follow too", Identity.handedOver(later, a.publicKey(), third.publicKey()) && Identity.handedOver(later, n.publicKey(), third.publicKey()));
      check("but not friends of a stranger", !Identity.handedOver(later, Identity.load(dir.resolve("x.json")).publicKey(), third.publicKey()));
      Presence p = new Presence();
      UUID on = UUID.randomUUID();
      UUID off = UUID.randomUUID();
      check("nobody is asked after while no list is on the screen", p.next(x -> false, 10_000L) == null);
      p.shown(java.util.List.of(on, off), 10_000L);
      check("one after the other", on.equals(p.next(x -> false, 10_000L)) && p.next(x -> false, 10_100L) == null && off.equals(p.next(x -> false, 10_500L)));
      check("nothing is said before there is an answer", p.of(off, false, 11_000L) == Presence.State.UNKNOWN);
      p.absent(off);
      check("then who is there and who is not", p.of(on, true, 11_000L) == Presence.State.ONLINE && p.of(off, false, 11_000L) == Presence.State.OFFLINE);
      p.shown(java.util.List.of(on, off), 41_000L);
      check("later again, but not those who are there", off.equals(p.next(on::equals, 41_000L)) && p.next(on::equals, 41_900L) == null);
      check("who leaves is offline at once", p.of(on, false, 41_000L) == Presence.State.OFFLINE);
      p.forget();
      check("without the network nothing is known", p.of(on, false, 41_000L) == Presence.State.UNKNOWN);
      String nonce = Identity.linkNonce();
      String mine = "aa";
      String theirs = "bb";
      String sig = a.signLink(nonce, "A", "B", mine, theirs);
      check("a proof fits its own link", Identity.verifyLink(a.publicKey(), sig, nonce, "A", "B", mine, theirs));
      check("a proof passed on over another link does not", !Identity.verifyLink(a.publicKey(), sig, nonce, "A", "B", "cc", theirs) && !Identity.verifyLink(a.publicKey(), sig, nonce, "A", "B", mine, "cc"));
      check("a proof does not hold for a link that is not known", !Identity.verifyLink(a.publicKey(), sig, nonce, "A", "B", null, null));
      boolean refused = false;
      try {
         a.sign(nonce, "A", "B");
      } catch (java.security.GeneralSecurityException e) {
         refused = true;
      }

      check("nobody is talked into the old proof by a new phone's question", refused);
      String old = Identity.nonce();
      check("an old phone's question gets the old proof", !Identity.linked(old) && Identity.verify(a.publicKey(), a.sign(old, "A", "B"), old, "A", "B"));
   }

   /** The phone is 5.1 high, and 7.8 mm of 146.7 mm thick. The plug's 0 is at its end, z runs into it, y out of its screen. */
   private static void plug() {
      float half = 5.1F * 7.8F / 146.7F / 2.0F;
      for (int level = 0; level < 3; level++) {
         float[] v = dev.ossphone.headphones.HeadShapes.get(level).plug;
         float y = 0.0F;
         float top = -9.0F;
         float bottom = 9.0F;
         for (int i = 0; i < v.length; i += dev.ossphone.headphones.HeadShapes.STEP) {
            y = Math.max(y, Math.abs(v[i + 1]));
            top = Math.max(top, v[i + 2]);
            bottom = Math.min(bottom, v[i + 2]);
         }

         check("the plug is flatter than the phone " + level, y > 0.0F && y < half * 0.8F);
         check("the plug ends before the phone begins " + level, top < 0.0F);
         check("the plug holds the end of the cord " + level, bottom < -0.6F);
      }
   }
}
