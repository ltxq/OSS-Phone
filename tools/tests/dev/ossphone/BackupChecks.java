package dev.ossphone;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/** The backup: out of one computer, into another, and what must never get in. */
public final class BackupChecks {
   private static int bad;

   private static void check(String what, boolean ok) {
      System.out.println((ok ? "PASS " : "FAIL ") + what);
      bad += ok ? 0 : 1;
   }

   private static void put(Path root, String name, String text) throws IOException {
      Path f = root.resolve(name);
      Files.createDirectories(f.getParent());
      Files.writeString(f, text);
   }

   private static String get(Path root, String name) throws IOException {
      Path f = root.resolve(name);
      return Files.exists(f) ? Files.readString(f) : null;
   }

   private static List<String> names(Path zip) throws IOException {
      try (ZipFile z = new ZipFile(zip.toFile())) {
         return z.stream().map(ZipEntry::getName).sorted().toList();
      }
   }

   private static Path zip(Path to, Map<String, String> files, String about) throws IOException {
      try (OutputStream o = Files.newOutputStream(to); ZipOutputStream z = new ZipOutputStream(o)) {
         for (Map.Entry<String, String> e : files.entrySet()) {
            z.putNextEntry(new ZipEntry(e.getKey()));
            z.write(e.getValue().getBytes(StandardCharsets.UTF_8));
            z.closeEntry();
         }

         if (about != null) {
            z.putNextEntry(new ZipEntry("ossphone-backup.json"));
            z.write(about.getBytes(StandardCharsets.UTF_8));
            z.closeEntry();
         }
      }

      return to;
   }

   private static String why(Backup b, Path f) {
      try {
         b.stage(f, "me", d -> { });
         return null;
      } catch (Backup.Trouble e) {
         return e.getMessage();
      } catch (IOException | RuntimeException e) {
         return "!" + e;
      }
   }

   private static void fill(Path game) throws IOException {
      Path c = game.resolve("config");
      Path d = game.resolve("ossphone");
      put(c, "ossphone.json", "{\"color\":3}");
      put(c, "ossphone-case.json", "case");
      put(c, "ossphone-stickers/a.png", "sticker");
      put(c, "sodium.json", "not ours");
      put(c, "othermod/ossphone.txt", "not ours");
      put(d, "comms/identity.json", "KEY");
      put(d, "comms/chats/1.json", "สวัสดี");
      put(d, "comms/in-use.lock", "");
      put(d, "comms/contacts.json.broken", "x");
      put(d, "music/a.mp3", "song");
      put(d, "maps/w/places.json", "home");
      put(d, "maps/w/r.0.0.map", "tiles");
      put(d, "notes.json", "note");
      put(d, "deleted_photos/a.png", "gone");
   }

   public static void main(String[] args) throws Exception {
      Offline.home();
      Class.forName("dev.ossphone.OssPhone");
      var read = OssConfig.class.getDeclaredField("instance");
      read.setAccessible(true);
      check("the start of the mod reads no settings before a backup is in place", read.get(null) == null);
      Path root = Files.createTempDirectory("ossphone-backup");
      Path old = root.resolve("old");
      fill(old);
      Backup from = new Backup(old.resolve("config"), old.resolve("ossphone"), old);
      Path small = from.make(root.resolve("out"), "1.0.0", "me", "Me", false, d -> { });
      check("small: ours, without the big things and what is not needed " + names(small), names(small).equals(List.of("config/ossphone-case.json", "config/ossphone-stickers/a.png", "config/ossphone.json",
         "data/comms/chats/1.json", "data/comms/identity.json", "data/maps/w/places.json", "data/notes.json", "ossphone-backup.json")));
      List<Double> steps = new ArrayList<>();
      Path all = from.make(root.resolve("out"), "1.0.0", "me", "Me", true, steps::add);
      check("all: songs and maps too, under a name of its own", names(all).containsAll(List.of("data/music/a.mp3", "data/maps/w/r.0.0.map")) && !all.equals(small));
      check("it goes forward only, to the end", steps.getLast() == 1.0 && steps.stream().sorted().toList().equals(steps));
      try (Stream<Path> left = Files.list(root.resolve("out"))) {
         check("nothing half written is left", left.noneMatch(p -> p.toString().endsWith(".part")));
      }

      Backup.About a = from.look(all);
      check("says what it is", a.name.equals("Me") && a.version.equals("1.0.0") && a.big && a.files == 9);

      // Another computer that has a phone already.
      Path neu = root.resolve("new");
      put(neu, "config/ossphone.json", "NEW");
      put(neu, "config/ossphone-home.json", "NEWHOME");
      put(neu, "config/sodium.json", "stays");
      put(neu, "ossphone/comms/groups.json", "NEWGROUPS");
      put(neu, "ossphone/music/b.mp3", "other song");
      put(neu, "ossphone/music/a.mp3", "old a");
      Backup to = new Backup(neu.resolve("config"), neu.resolve("ossphone"), neu);
      to.stage(all, "me", d -> { });
      check("staged: nothing has changed yet", to.waits() && get(neu, "config/ossphone.json").equals("NEW") && get(neu, "ossphone/comms/identity.json") == null);
      to.apply();
      check("applied: all of it is there", get(neu, "config/ossphone.json").equals("{\"color\":3}") && get(neu, "ossphone/comms/chats/1.json").equals("สวัสดี") && get(neu, "ossphone/comms/identity.json").equals("KEY")
         && get(neu, "config/ossphone-stickers/a.png").equals("sticker") && get(neu, "ossphone/music/a.mp3").equals("song"));
      check("no mix: small things the backup has none of are gone", get(neu, "config/ossphone-home.json") == null && get(neu, "ossphone/comms/groups.json") == null);
      check("songs of here and other mods stay", get(neu, "ossphone/music/b.mp3").equals("other song") && get(neu, "config/sodium.json").equals("stays"));
      List<String> kept;
      try (Stream<Path> w = Files.walk(neu.resolve("ossphone-before-restore"))) {
         kept = w.filter(Files::isRegularFile).map(p -> p.getFileName().toString()).sorted().toList();
      }

      check("what was there is kept " + kept, kept.equals(List.of("a.mp3", "groups.json", "ossphone-home.json", "ossphone.json")));
      check("tells it once", Backup.restored() != null && Backup.restored() == null && !to.waits() && !Files.exists(neu.resolve("ossphone-restore")));
      to.apply();
      check("a second start changes nothing", get(neu, "config/ossphone.json").equals("{\"color\":3}"));

      // Cut off while it is put in place: after the old things were moved, half of the new ones there.
      Path cut = root.resolve("cut");
      put(cut, "config/ossphone.json", "NEW");
      put(cut, "ossphone/notes.json", "NEWNOTE");
      Backup c = new Backup(cut.resolve("config"), cut.resolve("ossphone"), cut);
      c.stage(small, "me", d -> { });
      Path wait = cut.resolve("ossphone-restore");
      Files.createDirectories(cut.resolve("ossphone-before-restore/1"));
      Files.move(cut.resolve("config/ossphone.json"), cut.resolve("ossphone-before-restore/1/ossphone.json"));
      Files.move(cut.resolve("ossphone/notes.json"), cut.resolve("ossphone-before-restore/1/notes.json"));
      Files.writeString(wait.resolve("before.txt"), "1");
      Files.writeString(wait.resolve("cleared.txt"), "1");
      Files.move(wait.resolve("config/ossphone.json"), cut.resolve("config/ossphone.json"));
      c.cancel();
      check("half done: can't be called off", c.waits());
      check("half done: nor another one begun", why(c, small) != null && c.waits());
      c.apply();
      check("half done: goes on where it stopped", get(cut, "config/ossphone.json").equals("{\"color\":3}") && get(cut, "ossphone/notes.json").equals("note") && !c.waits());

      // Called off.
      c.stage(small, "me", d -> { });
      c.cancel();
      check("called off: gone", !c.waits() && !Files.exists(wait));

      // Somebody else's phone.
      Path friend = root.resolve("friend");
      Backup f = new Backup(friend.resolve("config"), friend.resolve("ossphone"), friend);
      f.stage(small, "somebody", d -> { });
      f.apply();
      check("another account: without the key, with the rest", get(friend, "ossphone/comms/identity.json") == null && get(friend, "ossphone/comms/chats/1.json") != null);

      // What must not get in.
      String ok = "{\"format\":1,\"files\":1,\"bytes\":1}";
      Path t = root.resolve("t.zip");
      Backup b = new Backup(root.resolve("v/config"), root.resolve("v/ossphone"), root.resolve("v"));
      Files.createDirectories(root.resolve("v"));
      for (String evil : List.of("../x", "data/../../x", "config/sodium.json", "config/../mods/x.jar", "mods/evil.jar", "/data/x", "data//x", "data/C:/x", "data\\..\\..\\x", "data/x.", "data/a\u0000b", "data/./x")) {
         check("refused: " + evil.replace('\u0000', '?'), why(b, zip(t, Map.of(evil, "x"), ok)) != null && !b.waits());
      }

      check("refused: no description", why(b, zip(t, Map.of("data/x", "x"), null)) != null);
      check("refused: nonsense for one", why(b, zip(t, Map.of("data/x", "x"), "[]")) != null);
      check("refused: other numbers", why(b, zip(t, Map.of("data/x", "xy"), ok)) != null);
      check("refused: from the future", String.valueOf(why(b, zip(t, Map.of("data/x", "x"), ok.replace("\"format\":1", "\"format\":2")))).contains("newer"));
      Map<String, String> twice = new LinkedHashMap<>();
      twice.put("data/x", "x");
      twice.put("data/X", "x");
      check("refused: two that are one on Windows", why(b, zip(t, twice, ok.replace("\"files\":1,\"bytes\":1", "\"files\":2,\"bytes\":2"))) != null);
      Files.writeString(t, "this is no zip");
      check("refused: no zip", why(b, t) != null && !why(b, t).startsWith("!"));
      byte[] whole = Files.readAllBytes(small);
      for (int i = 60; i < 90; i++) {
         whole[i] ^= 0x55;
      }

      Files.write(t, whole);
      check("refused: damaged " + why(b, t), why(b, t) != null && !b.waits() && !Files.exists(root.resolve("v/ossphone-restore.part")));
      check("a good one still gets in", why(b, small) == null && b.waits());

      // Versions.
      check("versions", Updates.compare("v1.0.0", "0.9.5") > 0 && Updates.compare("0.9.10", "0.9.9") > 0 && Updates.compare("1.0", "1.0.0") == 0 && Updates.compare("latest", "1.0.0") == 0);
      String answer = "{\"tag_name\":\"v1.0.1\",\"assets\":[{\"name\":\"ossphone-1.0.1+mc26.3.jar\"}]}";
      check("a newer one for this game", "1.0.1".equals(Updates.read(answer, "1.0.0", "26.3")) && Updates.read(answer, "1.0.1", "26.3") == null && Updates.read(answer, "1.0.0", "1.21.1") == null && Updates.read(answer, "-", "26.3") == null);
      System.out.println(bad == 0 ? "ALL PASS" : bad + " FAILED");
      System.exit(bad == 0 ? 0 : 1);
   }
}
