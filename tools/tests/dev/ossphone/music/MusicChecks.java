package dev.ossphone.music;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** The words of songs and what other computers say of Spotify, without the game and without the internet. Run by test.sh. */
public final class MusicChecks {
   private static int bad;

   private static void check(String what, boolean ok) {
      System.out.println((ok ? "PASS " : "FAIL ") + what);
      bad += ok ? 0 : 1;
   }

   private static LyricsBook.Want song(String title, String artist, double seconds, Path file) {
      return new LyricsBook.Want(title, artist, "", seconds, file);
   }

   private static LyricsBook.Page wait(LyricsBook book, LyricsBook.Want w) throws Exception {
      for (int i = 0; i < 500 && book.page(w).state() == LyricsBook.State.LOOKING; i++) {
         Thread.sleep(10L);
      }

      return book.page(w);
   }

   private static String found(String title, String artist, int seconds, String timed, String plain) {
      return "{\"trackName\":\"" + title + "\",\"artistName\":\"" + artist + "\",\"duration\":" + seconds + ",\"syncedLyrics\":" + (timed == null ? "null" : "\"" + timed + "\"") + ",\"plainLyrics\":" + (plain == null ? "null" : "\"" + plain + "\"") + "}";
   }

   public static void main(String[] args) throws Exception {
      words();
      choosing();
      book(Files.createTempDirectory("ossphone-lyrics"));
      files(Files.createTempDirectory("ossphone-songs"));
      told();
      System.exit(bad == 0 ? 0 : 1);
   }

   private static void words() {
      Lyrics l = Lyrics.parse("\ufeff[ar:Someone]\n[offset:+500]\n[00:12.50]one\n[00:10.00][01:00]<00:10.10>two <00:10.50>words\n[00:20.5]\n");
      check("lines come in the order of their times", l.timed() && l.lines().stream().map(Lyrics.Line::text).toList().equals(List.of("two words", "one", "", "two words")));
      check("the file's own offset counts", l.lines().get(0).at() == 9.5 && l.lines().get(1).at() == 12.0 && l.lines().get(2).at() == 20.0);
      check("the line that is sung", l.at(1.0) == -1 && l.at(9.5) == 0 && l.at(13.0) == 1 && l.at(500.0) == 3);
      Lyrics p = Lyrics.parse("\n[Chorus]\nhello\n\nthere\n\n");
      check("words without times", !p.timed() && p.lines().size() == 4 && p.lines().get(0).text().equals("[Chorus]") && p.at(10.0) == -1);
      check("nothing is nothing", Lyrics.parse(" \n\n") == null && Lyrics.parse(null) == null && Lyrics.parse("[00:01.00]\n[00:02.00] ") == null);
   }

   private static void choosing() {
      check("a title without its extras", LyricsBook.clean("Song (feat. X) - 2011 Remaster").equals("Song") && LyricsBook.clean("Song - Live at Y").equals("Song") && LyricsBook.clean("ซ่อน (ไม่) หา").equals("ซ่อน (ไม่) หา") && LyricsBook.clean("Live").equals("Live"));
      check("the first artist", LyricsBook.first("A B, C & D").equals("A B") && LyricsBook.first("INK WARUNTORN").equals("INK WARUNTORN") && LyricsBook.first("Lil Nas X").equals("Lil Nas X"));
      check("Thai marks are kept", !LyricsBook.plain("มา").equals(LyricsBook.plain("ม้า")) && LyricsBook.plain("Dont, STOP!").equals("dontstop"));
      String all = "[" + String.join(",", found("Other", "Band", 200, "[00:01.00]wrong", "wrong"), found("Song", "Somebody", 200, "[00:01.00]wrong", null), found("Song (Live)", "Band", 260, "[00:01.00]live", "live"),
         found("Song", "Band", 201, null, "plain"), found("song", "The Band", 202, "[00:01.00]right", "right")) + "]";
      check("the same song in the same length", LyricsBook.best(all, song("Song", "Band", 200, null)).get("artistName").getAsString().equals("The Band"));
      check("another song is none", LyricsBook.best(all, song("Nothing", "Band", 200, null)) == null && LyricsBook.best("[]", song("Song", "Band", 200, null)) == null);
      check("times of another recording are left out", LyricsBook.words(LyricsBook.best("[" + found("Song", "Band", 260, "[00:01.00]a\\n[00:02.00]b", null) + "]", song("Song", "Band", 200, null)), 200).equals("a\nb"));
   }

   private static void book(Path dir) throws Exception {
      List<String> asked = new ArrayList<>();
      LyricsBook.Source from = q -> {
         asked.add(q);
         if (q.contains("Broken")) {
            throw new java.io.IOException("no net");
         } else if (q.contains("Quiet")) {
            return q.startsWith("get?") ? null : "[" + found("Quiet", "Band", 100, null, null) + "]";
         }

         return q.startsWith("get?") && q.contains("Song") ? found("Song", "Band", 100, "[00:01.00]hi\\n[00:03.00]you", "hi") : q.startsWith("get?") ? null : "[]";
      };
      LyricsBook b = new LyricsBook(dir, from);
      LyricsBook.Want w = song("Song", "Band", 100, null);
      check("words are found", wait(b, w).state() == LyricsBook.State.FOUND && b.page(w).lyrics().timed() && asked.size() == 1);
      b.shift(0.5);
      check("they can come later", b.page(w).shift() == 0.5);
      b = new LyricsBook(dir, from);
      check("the next time they are here already", wait(b, w).state() == LyricsBook.State.FOUND && b.page(w).shift() == 0.5 && asked.size() == 1);
      LyricsBook.Want none = song("Unknown", "Band", 100, null);
      check("there may be none", wait(b, none).state() == LyricsBook.State.NONE);
      int n = asked.size();
      check("which is remembered", wait(new LyricsBook(dir, from), none).state() == LyricsBook.State.NONE && asked.size() == n);
      check("a song without words", wait(b, song("Quiet", "Band", 100, null)).state() == LyricsBook.State.INSTRUMENTAL);
      LyricsBook.Want broken = song("Broken", "Band", 100, null);
      check("no internet is not the same as no words", wait(b, broken).state() == LyricsBook.State.FAILED);
      n = asked.size();
      b.again(broken);
      check("so it asks again", wait(b, broken).state() == LyricsBook.State.FAILED && asked.size() > n);
      wait(b, none);
      check("own words", b.give(none, "[00:05.00]mine") && b.page(none).own() && wait(new LyricsBook(dir, from), none).lyrics().lines().get(0).text().equals("mine"));
      check("empty ones are not taken", !b.give(none, " \n "));
      b.takeAway(none);
      check("and away again", wait(b, none).state() == LyricsBook.State.NONE);
   }

   private static byte[] tagged(byte[] frame) {
      byte[] b = new byte[20 + frame.length + 10];
      b[0] = 'I';
      b[1] = 'D';
      b[2] = '3';
      b[3] = 3;
      int size = frame.length + 20;
      b[8] = (byte)(size >> 7);
      b[9] = (byte)(size & 127);
      System.arraycopy("USLT".getBytes(StandardCharsets.ISO_8859_1), 0, b, 10, 4);
      b[17] = (byte)frame.length;
      System.arraycopy(frame, 0, b, 20, frame.length);
      return b;
   }

   private static void files(Path dir) throws Exception {
      LyricsBook b = new LyricsBook(dir.resolve("book"), q -> null);
      Path mp3 = dir.resolve("a.mp3");
      Files.write(mp3, tagged("\u0003engx\0first\nsecond".getBytes(StandardCharsets.UTF_8)));
      check("words inside an MP3", wait(b, song("A", "", 0, mp3)).lyrics().lines().get(1).text().equals("second"));
      byte[] wide = "\ufeffย\0\ufeffรัก".getBytes(StandardCharsets.UTF_16LE);
      byte[] f = new byte[wide.length + 4];
      f[0] = 1;
      System.arraycopy(wide, 0, f, 4, wide.length);
      Files.write(mp3, tagged(f));
      check("also in UTF-16", "รัก".equals(Tags.read(mp3).lyrics));
      Files.write(dir.resolve("a.lrc"), "[00:01.00]รักเธอ".getBytes(Charset.forName("x-windows-874")));
      check("a file beside it comes first, also an old Thai one", wait(b, song("B", "", 0, mp3)).lyrics().lines().get(0).text().equals("รักเธอ"));
   }

   private static void told() {
      String c = "\u001f";
      Spotify.Now mac = Spotify.parse(String.join(c, "playing", "Song", "Band", "Album", "200000", "12,5", "true", "true", "https://i.scdn.co/image/a") + "\n", 1000.0, 1.0);
      check("what a Mac says", mac.playing() && mac.duration() == 200.0 && mac.at() == 12.5 && mac.shuffle() && mac.repeat() == MusicPlayer.Repeat.ALL);
      Spotify.Now linux = Spotify.parse(String.join(c, "Paused", "Song", "Band", "Album", "200000000", "12500000", "false", "Track", ""), 1.0E6, 1.0E6);
      check("what Linux says", !linux.playing() && linux.open() && linux.duration() == 200.0 && linux.at() == 12.5 && linux.repeat() == MusicPlayer.Repeat.ONE);
      Spotify.Now moved = mac.with(mac.state(), 100.0, mac.nanos(), true, mac.repeat());
      check("an old place does not undo a move", Spotify.fresh(mac, moved, mac.told() + 5L, mac.told() + 900L).at() == 100.0);
      check("a new one counts, and so does an old one in the end", Spotify.fresh(mac, moved, mac.told() - 5L, mac.told() + 900L).at() == 12.5 && Spotify.fresh(mac, moved, mac.told() + 5L, mac.told() + 60_000L).at() == 12.5);
      check("not open", !Spotify.parse("No players found", 1.0, 1.0).open() && !Spotify.parse("", 1.0, 1.0).open());
      check("its time goes on, up to the end", Math.abs(mac.time(mac.nanos() + 2_000_000_000L) - 14.5) < 1.0E-6 && mac.time(mac.nanos() + 900_000_000_000L) == 200.0 && linux.time(linux.nanos() + 2_000_000_000L) == 12.5);
   }
}
