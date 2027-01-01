package dev.ossphone;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;
import org.slf4j.LoggerFactory;

/** The notebook of faults: what gets in, what never does, and that it bears being flooded. */
public final class TroubleChecks {
   private static int bad;

   private static void check(String what, boolean ok) {
      System.out.println((ok ? "PASS " : "FAIL ") + what);
      bad += ok ? 0 : 1;
   }

   public static void main(String[] args) throws Exception {
      Path dir = Files.createTempDirectory("ossphone-troubles");
      Path file = dir.resolve("troubles.json");
      Troubles t = new Troubles();
      String home = System.getProperty("user.home");
      String user = System.getProperty("user.name");
      t.open(file, dir.resolve("none"));
      check("nothing at first", t.all().isEmpty() && t.grave() == 0 && t.fresh() == null);
      for (int i = 0; i < 500; i++) {
         t.note(Troubles.Kind.ERROR, "ossphone", "Could not draw row " + i, new IllegalStateException("no"));
      }

      check("the same fault is one, however often", t.all().size() == 1 && t.all().getFirst().count == 500 && t.all().getFirst().where.startsWith("TroubleChecks.main:"));
      check("told once", t.fresh() != null && t.fresh() == null);
      t.note(Troubles.Kind.WARNING, "ossphone-web", "x", null);
      check("a warning is no reason to tell", t.fresh() == null && t.grave() == 1 && t.all().size() == 2);
      String secret = "at " + home + "\\a.txt of " + user + " see https://example.com/?token=abc, me@example.com, 123e4567-e89b-42d3-a456-426614174000, 192.168.1.20:25565, MCowBQYDK2VwAyEAGb9ECWmEzf6FQbrBZ9w7lshQhqowtrbLDFw4rXAxZuE=";
      String hid = Troubles.hide(secret);
      check("nothing private is kept: " + hid, !hid.contains(user) && !hid.contains("token") && !hid.contains("me@") && !hid.contains("123e") && !hid.contains("192.") && !hid.contains("MCow"));
      check("code stays readable", Troubles.hide("at dev.ossphone.os.apps.MessagesApp.render(MessagesApp.java:120)").equals("at dev.ossphone.os.apps.MessagesApp.render(MessagesApp.java:120)")
         && Troubles.hide("java.lang.IllegalArgumentExceptionWithAVeryLongName: x").contains("VeryLong"));
      for (int i = 0; i < 100; i++) {
         t.note(Troubles.Kind.WARNING, "part" + (char)('a' + i % 26) + (char)('a' + i / 26), "w", null);
      }

      check("no more than it may hold, and errors stay", t.all().size() == Troubles.MOST && t.grave() == 1);
      Exception loop = new Exception("a");
      loop.initCause(new Exception("b", loop));
      t.note(Troubles.Kind.ERROR, "ossphone", null, loop);
      check("causes in a ring do no harm", t.grave() == 2);
      t.save();

      // The next start, after a crash.
      String ours = "---- Minecraft Crash Report ----\n// Oops\n\nTime: now\nDescription: Rendering screen\n\njava.lang.NullPointerException: no phone\n\tat net.minecraft.X.a(X.java:1)\n\tat dev.ossphone.render.Hold.draw(Hold.java:42)\n\n\nA detailed walkthrough\n";
      Path crashes = Files.createDirectories(dir.resolve("crash-reports"));
      long later = System.currentTimeMillis() + 60_000L;
      Files.writeString(crashes.resolve("crash-1.txt"), ours);
      Files.writeString(crashes.resolve("crash-2.txt"), ours.replace("dev.ossphone.render.Hold", "net.other.Mod") + "\tossphone: OSS Phone 1.0.0\n");
      Files.writeString(crashes.resolve("crash-3.txt"), "broken");
      Files.writeString(crashes.resolve("crash-old.txt"), ours.replace("Hold", "Old"));
      for (String n : List.of("crash-1.txt", "crash-2.txt", "crash-3.txt")) {
         Files.setLastModifiedTime(crashes.resolve(n), FileTime.fromMillis(later));
      }

      Files.setLastModifiedTime(crashes.resolve("crash-old.txt"), FileTime.fromMillis(later - 3_600_000L));
      Troubles next = new Troubles();
      next.open(file, crashes);
      List<Troubles.Trouble> found = next.all().stream().filter(o -> o.kind == Troubles.Kind.CRASH).toList();
      check("a crash in our code is found, others and old ones are not", found.size() == 1 && found.getFirst().where.equals("render.Hold.draw:42") && found.getFirst().what.contains("no phone"));
      check("what was noted is still there", next.all().stream().anyMatch(o -> o.count == 500));
      String report = next.report("OSS Phone 1.0.0");
      check("the report has it all", report.contains("[CRASH]") && report.contains("500x") && report.contains("render.Hold.draw"));
      next.clear();
      next.save();
      Troubles third = new Troubles();
      Files.writeString(file, "[{\"kind\":\"NEW\"},null,{}]");
      third.open(file, dir.resolve("none"));
      check("a strange file does no harm", third.all().isEmpty());

      // Through the log.
      TroubleTap.listen();
      int before = Troubles.get().all().size();
      LoggerFactory.getLogger("ossphone-test").warn("careful {}", 1);
      LoggerFactory.getLogger("ossphone-test").info("nothing");
      LoggerFactory.getLogger("other").error("not ours");
      LoggerFactory.getLogger("other").error("through us", new IllegalStateException("x"));
      List<Troubles.Trouble> got = Troubles.get().all();
      check("the log brings ours, and what runs through us " + got.stream().map(o -> o.what).toList(), got.size() == before + 2 && got.stream().anyMatch(o -> o.what.equals("careful 1") && o.kind == Troubles.Kind.WARNING)
         && got.stream().anyMatch(o -> o.what.equals("through us") && o.kind == Troubles.Kind.ERROR));
      System.out.println(bad == 0 ? "ALL PASS" : bad + " FAILED");
      System.exit(bad == 0 ? 0 : 1);
   }
}
