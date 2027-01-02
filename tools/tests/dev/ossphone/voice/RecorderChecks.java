package dev.ossphone.voice;

import dev.ossphone.Offline;
import dev.ossphone.os.PhoneOS;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/** Cutting and joining what the browser recorded. Takes a recording of a browser (args 0) and a folder for what is made of it. */
public final class RecorderChecks {
   private static int failed;

   private static void check(String what, boolean ok) {
      System.out.println((ok ? "PASS " : "FAIL ") + what);
      failed += ok ? 0 : 1;
   }

   private static boolean near(double a, double b) {
      return Math.abs(a - b) < 0.05;
   }

   public static void main(String[] args) throws Exception {
      Path home = Offline.home();
      byte[] raw = args.length > 0 ? Files.readAllBytes(Path.of(args[0])) : null;
      if (raw == null) {
         System.out.println("no recording given");
         System.exit(0);
      }

      Path out = Files.createDirectories(Path.of(args[1]));
      Opus all = Opus.read(raw);
      double secs = all.secs();
      System.out.println("seconds " + secs);
      check("read whole", secs > 2.7 && secs < 3.6);
      Opus again = Opus.read(all.file());
      check("the same after it was written", near(again.secs(), secs) && Arrays.equals(again.file(), all.file()));
      Opus mid = all.part(1.0, 2.0);
      check("a part is as long as that", near(mid.secs(), 1.0));
      Opus joined = all.part(0.0, 1.0).with(all.part(2.0, secs));
      check("without its middle", joined != null && near(joined.secs(), secs - 1.0));
      Opus half = Opus.read(Arrays.copyOf(raw, raw.length * 6 / 10));
      check("a broken off file is read as far as it goes", half.secs() > 1.2 && half.secs() < secs);
      boolean no = false;
      try {
         Opus.read("nothing like it".getBytes());
      } catch (java.io.IOException e) {
         no = true;
      }

      check("something else is no recording", no);
      Files.write(out.resolve("all.webm"), all.file());
      Files.write(out.resolve("mid.webm"), mid.file());
      Files.write(out.resolve("joined.webm"), joined.file());

      // The store.
      Path dir = home.resolve("takes");
      Takes s = new Takes(dir);
      String levels = "0123456789abcdef".repeat(4);
      Takes.Take t = s.add(all, levels, null);
      check("kept", s.list().size() == 1 && near(s.sound(t).secs(), secs));
      s.rename(t, "Song");
      s.add(mid, levels, null);
      check("there the next time", new Takes(dir).list().stream().anyMatch(x -> x.name.equals("Song")) && new Takes(dir).list().size() == 2);
      s.delete(t, true);
      boolean gone = s.list().size() == 1;
      s.delete(t, false);
      check("deleted and taken back", gone && s.list().size() == 2);
      Path copy = s.copy(t, home);
      check("a copy for the computer", Files.size(copy) > 1000L && s.copy(t, home) != null && !s.copy(t, home).equals(copy));
      Path grows = s.growing();
      Files.write(grows, Arrays.copyOf(raw, raw.length / 2));
      check("what was being recorded when the game broke off is there", new Takes(dir).list().size() == 3);

      // And what it looks like.
      if (args.length > 2) {
         Takes real = Takes.get();
         StringBuilder b = new StringBuilder();
         for (int i = 0; i < 64; i++) {
            b.append(Integer.toHexString((int)(8 + 6 * Math.sin(i * 0.5) * Math.cos(i * 0.17))));
         }

         real.add(all, b.toString(), null);
         real.add(mid, b.toString(), "Band idea");
         PhoneOS os = Offline.phone();
         File to = new File(args[2]);
         os.openApp("recorder");
         Offline.shot(os, to, "r1");
         RecorderApp app = (RecorderApp)Offline.app(os);
         Offline.set(app, "chosen", real.list().get(0).id);
         ((dev.ossphone.os.Spring)Offline.get(app, "unfold")).snap(1.0F);
         Offline.shot(os, to, "r2");
         var edit = RecorderApp.class.getDeclaredMethod("edit", Takes.Take.class);
         edit.setAccessible(true);
         edit.invoke(app, real.list().get(1));
         Offline.shot(os, to, "r3");
      }

      System.out.println(failed == 0 ? "ALL OK" : failed + " FAILED");
      System.exit(failed == 0 ? 0 : 1);
   }
}
