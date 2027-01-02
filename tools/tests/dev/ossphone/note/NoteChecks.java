package dev.ossphone.note;

import dev.ossphone.Offline;
import dev.ossphone.os.Keys;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Writing in a note, and keeping notes: also those of an older phone, and locked ones. */
public final class NoteChecks {
   private static int failed;

   private static void check(String what, boolean ok) {
      System.out.println((ok ? "PASS " : "FAIL ") + what);
      failed += ok ? 0 : 1;
   }

   private static void is(String what, Object got, Object want) {
      check(what + (want.equals(got) ? "" : ": " + String.valueOf(got).replace("\n", "\\n") + " and not " + String.valueOf(want).replace("\n", "\\n")), want.equals(got));
   }

   private static Page page(String text) {
      Page p = new Page(text, List.of());
      p.go(text.length(), false);
      return p;
   }

   private static void write(Page p, String s) {
      for (String c : s.split("")) {
         if (c.equals("\n")) {
            p.enter();
         } else {
            p.type(c);
         }
      }
   }

   private static String over(Page p, String kind) {
      StringBuilder s = new StringBuilder();
      p.marks().stream().filter(m -> m.kind().equals(kind)).forEach(m -> s.append('[').append(p.text(), m.from(), m.to()).append(']'));
      return s.toString();
   }

   private static void writing() {
      Page p = page("");
      write(p, "- a\nb\n\nc");
      is("a list goes on and ends", p.text(), "\u2022 a\n\u2022 b\nc");
      p = page("");
      write(p, "[] x\ny");
      is("boxes", p.text(), "\u2610 x\n\u2610 y");
      p.tick(0);
      is("ticked", p.text(), "\u2611 x\n\u2610 y");
      is("counted", Page.ticks(p.text())[0] + "/" + Page.ticks(p.text())[1], "1/2");
      p.clear(false);
      is("ticked ones go down", p.text(), "\u2610 y\n\u2611 x");
      p.clear(true);
      is("ticked ones go away", p.text(), "\u2610 y");
      p.undo();
      is("and come back", p.text(), "\u2610 y\n\u2611 x");
      p = page("1. a\n2. b\n3. c");
      p.go(4, false);
      write(p, "\nnew");
      is("numbers are counted again", p.text(), "1. a\n2. new\n3. b\n4. c");
      p = page("");
      write(p, "64*27=");
      is("a sum", p.text(), "64*27= 1728");
      p = page("");
      write(p, "2 chests 64x27=");
      is("a sum after words", p.text(), "2 chests 64x27= 1728");
      p = page("");
      write(p, "a=");
      is("no sum", p.text(), "a=");
      p = page("");
      write(p, "## Roof\nred");
      is("a heading is one line", p.style(0) + p.style(p.text().length()), "h2null");
      p = page("one two three");
      p.go(4, false);
      p.edit.go(7, true);
      p.toggle(Page.BOLD, null);
      is("bold", over(p, Page.BOLD), "[two]");
      p.go(0, false);
      write(p, "zero ");
      is("bold moves along", over(p, Page.BOLD), "[two]");
      p.go(12, false);
      write(p, "!");
      is("bold grows at its end", over(p, Page.BOLD), "[two!]");
      p.go(9, false);
      p.edit.go(11, true);
      p.toggle(Page.BOLD, null);
      is("bold is cut", over(p, Page.BOLD), "[o!]");
      p = page("a b a");
      is("found", p.find("A").size(), 2);
      is("replaced", p.replaceAll("a", "cc") + p.text(), "2cc b cc");
      p = page("x");
      p.put(Page.PICTURE, "0123456789abcdef.png|4|3|1");
      check("a picture stands in the text", p.text().indexOf(Page.THING) > 0 && p.marks().size() == 1);
      p.remove(p.marks().get(0));
      check("and can be taken out", p.text().indexOf(Page.THING) < 0 && p.marks().isEmpty());
      is("what is pasted has no pictures", Page.clean("a\uFFFCb\r\nc"), "ab\nc");
   }

   /** Anything in any order: the marks always fit the text, and everything can be taken back. */
   private static void anything() {
      Random r = new Random(5L);
      String[] bits = {"a", "\u0e01\u0e33", " ", "- ", "[] ", "1. ", "## ", "x=", "3*4=", "\uD83D\uDE00", "line\nline", "#tag"};
      int[] keys = {Keys.BACKSPACE, Keys.LEFT, Keys.RIGHT, Keys.HOME, Keys.END, Keys.UNDO, Keys.REDO, Keys.BOLD, Keys.ITALIC, Keys.UNDERLINE, Keys.ALL};
      String wrong = null;
      for (int round = 0; round < 300 && wrong == null; round++) {
         Page p = page("");
         for (int i = 0; i < 120 && wrong == null; i++) {
            String did;
            switch (r.nextInt(9)) {
               case 0, 1, 2 -> p.type(bits[r.nextInt(bits.length)]);
               case 3 -> p.enter();
               case 4, 5 -> p.key(keys[r.nextInt(keys.length)]);
               case 6 -> p.list(Page.Kind.values()[1 + r.nextInt(4)]);
               case 7 -> {
                  p.go(r.nextInt(p.text().length() + 1), false);
                  p.edit.go(r.nextInt(p.text().length() + 1), true);
                  p.toggle(Page.MARKER, "1");
               }
               default -> {
                  p.line(r.nextBoolean() ? Page.HEADING : Page.QUOTE);
                  p.shift(r.nextBoolean() ? 1 : -1);
                  if (r.nextInt(4) == 0) {
                     p.put(Page.RECORDING, "x");
                  }
               }
            }

            String t = p.text();
            for (Note.Mark m : p.marks()) {
               if (m.from() < 0 || m.to() > t.length() || m.from() > m.to()) {
                  wrong = "a mark outside of the text";
               }
            }

            if (p.edit.caret() > t.length() || t.codePoints().anyMatch(c -> c < 0x10000 && Character.isSurrogate((char)c))) {
               wrong = "half a letter";
            }
         }

         String end = p.text();
         List<Note.Mark> marks = p.marks();
         int n = 0;
         while (p.undo()) {
            n++;
         }

         for (int i = 0; i < n; i++) {
            p.redo();
         }

         if (!end.equals(p.text()) || !marks.equals(p.marks())) {
            wrong = "back and forth is something else";
         }
      }

      check("anything in any order" + (wrong == null ? "" : ": " + wrong), wrong == null);
   }

   private static void keeping() throws Exception {
      Path dir = Files.createTempDirectory("notes");
      Files.writeString(dir.resolve("notes.json"), "[{\"text\":\"Old one\\nline #Farm\",\"edited\":1700000000000,\"pinned\":true,\"folder\":\"Base\",\"gone\":0},{\"text\":\"Second\",\"edited\":1700000001000,\"pinned\":false,\"gone\":0}]");
      Notebook b = new Notebook(dir);
      is("notes of an older phone", b.in(null, false, "", null).stream().map(Notebook::title).toList(), List.of("Old one", "Second"));
      is("its folder", b.folders(), List.of("Base"));
      is("its tag", Notebook.tags(b.all()), List.of("farm"));
      is("the preview", Notebook.preview(b.all().get(0)), "line #Farm");

      Note n = Note.of("Secret base\nat 10, 64, 20");
      n.marks = List.of(new Note.Mark(0, 6, Page.BOLD, null));
      b.add(n);
      Page p = b.read(n);
      BufferedImage img = new BufferedImage(40, 30, BufferedImage.TYPE_INT_RGB);
      String v = b.keep(img, true, false);
      p.go(p.text().length(), false);
      p.put(Page.PICTURE, v);
      b.write(n, p);
      b.save();
      check("no password yet", !b.hasPassword() && !b.open());
      check("the first password", b.unlock("letmein"));
      Note twin = b.duplicate(n, b.read(n));
      check("locked", b.lock(n, true) && n.locked());
      String file = Files.readString(dir.resolve("notes.json"));
      check("nothing of it can be read in the file", !file.contains("10, 64, 20 ") && count(file, "10, 64, 20") == 1 && file.contains("Secret base"));
      Path pic = dir.resolve("notes").resolve(v.split("\\|")[0]);
      check("its picture is locked as well", !new String(Files.readAllBytes(pic), StandardCharsets.ISO_8859_1).contains("PNG"));
      String other = twin.marks().stream().filter(m -> m.kind().equals(Page.PICTURE)).findFirst().get().value();
      check("the picture of a copy is not", !other.equals(v) && b.picture(other) != null);
      b.drop(twin);
      b.save();
      check("seen with the password", b.picture(v) != null);

      Notebook c = new Notebook(dir);
      Note again = c.all().stream().filter(Note::locked).findFirst().orElse(null);
      check("still locked the next time", again != null && c.read(again) == null && c.picture(v) == null && c.hasPassword());
      is("its title shows", Notebook.title(again), "Secret base");
      check("not on the home screen", !c.newest().locked());
      check("not with a wrong password", !c.unlock("letmeout") && c.read(again) == null);
      check("with the right one", c.unlock("letmein") && c.read(again).text().startsWith("Secret base\nat 10, 64, 20"));
      check("marks are kept", c.read(again).marks().size() == 2);
      c.shut();
      check("shut", c.read(again) == null);
      c.unlock("letmein");
      check("opened for good", c.lock(again, false) && !again.locked() && again.text.startsWith("Secret base\nat 10"));
      Notebook d = new Notebook(dir);
      check("and the picture too", d.picture(v) != null && !d.hasPassword());

      List<String> told = new ArrayList<>();
      Note soon = d.all().get(0);
      soon.remind = System.currentTimeMillis() + 3_600_000L;
      d.tick((app, title, body, loud) -> told.add(title));
      check("not before its time", told.isEmpty() && d.asked() == null);
      soon.remind = System.currentTimeMillis() - 1L;
      d.tick((app, title, body, loud) -> told.add(app + " " + title));
      d.tick((app, title, body, loud) -> told.add("twice"));
      is("reminded once", told, List.of("notes " + Notebook.title(soon)));
      check("that note is opened", d.asked() == soon && d.asked() == null);

      for (int i = 0; i < Notebook.SHAPES.length; i++) {
         Note s = Notebook.shape(i, null);
         check("a beginning: " + Notebook.SHAPES[i], s.text.lines().count() > 1 && new Page(s.text, s.marks()).marks().size() == s.marks().size());
      }

      var at = Notebook.place("Home 120, 64, -300 (Nether)", "Home");
      check("a place", at != null && at.x == 120 && at.y == 64 && at.z == -300 && at.dimension.equals("Nether"));
      check("no place", Notebook.place("1, 2, 3", "x") == null);
      Files.writeString(dir.resolve("notes.json"), "[null,{\"text\":null},{\"text\":\"ab\",\"paper\":99,\"lines\":-4,\"marks\":[null,{\"from\":1,\"to\":50,\"kind\":\"b\"}]}]");
      Notebook e = new Notebook(dir);
      check("a file that was changed by hand", e.all().size() == 2 && e.all().get(1).marks().isEmpty() && e.all().get(1).paper < Papers.COUNT);
   }

   private static int count(String in, String what) {
      return in.split(java.util.regex.Pattern.quote(what), -1).length - 1;
   }

   public static void main(String[] args) throws Exception {
      Offline.home();
      writing();
      anything();
      keeping();
      System.out.println(failed == 0 ? "ALL OK" : failed + " FAILED");
      System.exit(failed == 0 ? 0 : 1);
   }
}
