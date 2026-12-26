package dev.ossphone.comms;

import dev.ossphone.camera.Beat;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Pictures and fingers that come unevenly must be shown evenly: calls, clips, the screen on a real phone. */
public final class SmoothChecks {
   private static int failed;

   private static void check(String what, boolean ok) {
      System.out.println((ok ? "ok   " : "FAIL ") + what);
      if (!ok) {
         failed++;
      }
   }

   public static void main(String[] args) throws Exception {
      beat();
      picture();
      finger();
      pipe();
      if (failed > 0) {
         System.out.println(failed + " failed");
         System.exit(1);
      }
   }

   private static double worst(List<Double> at, double gap) {
      double worst = 0.0;
      for (int i = 1; i < at.size(); i++) {
         worst = Math.max(worst, Math.abs(at.get(i) - at.get(i - 1) - gap));
      }

      return worst;
   }

   private static void beat() {
      for (int fps : new int[]{60, 75, 144, 240}) {
         Beat b = new Beat();
         Random r = new Random(4);
         List<Double> places = new ArrayList<>();
         double off = 0.0;
         long start = 5_000_000_000L;
         for (int i = 0; i < fps * 4; i++) {
            long now = start + (long)((i + r.nextDouble() * 0.2) * 1.0E9 / fps);
            long at = b.due(now, 30.0);
            if (at >= 0L) {
               places.add(at / 1.0E6);
               off = Math.max(off, Math.abs(at - now) / 1.0E6);
            }
         }

         check("30 even pictures a second of a game with " + fps, places.size() >= 118 && places.size() <= 121 && worst(places, 1000.0 / 30.0) < 0.01);
         check("each from a frame close by: " + off, off < 1000.0 / fps);
      }

      Beat same = new Beat();
      Random r = new Random(9);
      int n = 0;
      for (int i = 0; i < 598; i++) {
         n += same.due(5_000_000_000L + (long)((i / 59.8 + r.nextDouble() * 0.006) * 1.0E9), 60.0) >= 0L ? 1 : 0;
      }

      check("a game of 60 gives 60, unevenly as it may: " + n, n >= 594);
      Beat slow = new Beat();
      List<Double> places = new ArrayList<>();
      for (int i = 0; i < 80; i++) {
         long at = slow.due(1_000_000_000L + i * 50_000_000L, 30.0);
         if (at >= 0L) {
            places.add(at / 1.0E6);
         }
      }

      check("a slow game gives what it has, and never two for one place", places.size() == 80 && places.stream().distinct().count() == 80L);
      check("and its pace is known", Math.abs(slow.pace() - 20.0) < 1.0);
   }

   private static byte[] frame(int number, double time) {
      ByteBuffer b = ByteBuffer.allocate(FriendPicture.HEAD + 6).order(ByteOrder.LITTLE_ENDIAN);
      b.putInt(2).putInt(2).putInt(number).putInt(FriendPicture.I420).putInt(0).putInt(0).putDouble(time);
      return b.array();
   }

   /** When pictures of an even video are shown that take up to {@code jitter} ms longer now and then. */
   private static List<Double> shown(double jitter, int pictures) {
      FriendPicture p = new FriendPicture();
      Random r = new Random(7);
      double[] comes = new double[pictures];
      for (int i = 0; i < pictures; i++) {
         comes[i] = Math.max(i == 0 ? 0.0 : comes[i - 1] + 0.1, 40.0 + i * 100.0 / 3.0 + r.nextDouble() * jitter);
      }

      List<Double> at = new ArrayList<>();
      long count = 0L;
      int next = 0;
      for (double now = 0.0; now < pictures * 100.0 / 3.0; now += 1.0) {
         while (next < pictures && comes[next] <= now) {
            p.take(frame(next + 1, 9000.0 + next * 100.0 / 3.0), (long)(comes[next] * 1.0E6));
            next++;
         }

         long c = p.count((long)(now * 1.0E6));
         if (c != count) {
            count = c;
            at.add(now);
         }
      }

      return at;
   }

   private static void picture() {
      List<Double> calm = shown(1.0, 120);
      check("an even video is shown evenly", worst(calm.subList(10, calm.size()), 100.0 / 3.0) < 2.5);
      check("and at once: " + (calm.get(60) - 40.0 - 60 * 100.0 / 3.0), calm.get(60) - 40.0 - 60 * 100.0 / 3.0 < 4.0);
      List<Double> wild = shown(30.0, 240);
      List<Double> later = wild.subList(60, wild.size());
      check("one that comes in jerks too: off by " + worst(later, 100.0 / 3.0), worst(later, 100.0 / 3.0) < 8.0);
      FriendPicture p = new FriendPicture();
      p.take(frame(1, 5000.0), 1_000_000L);
      p.take(frame(2, 5033.0), 34_000_000L);
      long before = p.count(500_000_000L);
      p.take(frame(3, 100.0), 600_000_000L);
      check("a clip that begins again is shown at once", p.count(600_000_000L) == before + 1L);
   }

   private static void finger() {
      Finger f = new Finger();
      Random r = new Random(3);
      f.move(1000.0, 10.0F, 10.0F, 0.0);
      check("not before the phone knows of the touch", f.at(5.0) == null);
      f.clear();
      f.down();
      check("nothing to say before it moves", f.at(5.0) == null);
      double comes = 0.0;
      double nextMove = 0.0;
      int i = 0;
      List<Double> ys = new ArrayList<>();
      double[] moves = new double[400];
      for (int k = 0; k < moves.length; k++) {
         comes = Math.max(comes + 0.1, k * 1000.0 / 60.0 + 4.0 + r.nextDouble() * 6.0);
         moves[k] = comes;
      }

      for (double now = 0.0; now < 5000.0; now += 1000.0 / 60.0 + 0.11) {
         while (moves[i] <= now) {
            f.move(70_000.0 + i * 1000.0 / 60.0, 100.0F, i * 10.0F, moves[i]);
            i++;
         }

         float[] at = f.at(now);
         if (at != null) {
            ys.add((double)at[1]);
         }
      }

      double off = worst(ys.subList(20, ys.size()), 10.0);
      check("a finger that moves evenly moves the page evenly: off by " + off + " of 10", off < 2.0);
      double rest = i * 10.0 - 10.0;
      float[] still = f.at(9000.0);
      check("where it rests the page rests", Math.abs(still[1] - rest) < 0.01);
      f.clear();
      check("and nothing after it is gone", f.at(9001.0) == null);
   }

   private static void pipe() throws Exception {
      PagePipe p = new PagePipe();
      p.send(PagePipe.Kind.SCREEN, new byte[]{1}, 2, 2, 5L);
      p.send(PagePipe.Kind.FILM, new byte[]{2}, 2, 2, 6L);
      p.send(PagePipe.Kind.FILM, new byte[]{3}, 2, 2, 7L);
      p.send(PagePipe.Kind.SCREEN, new byte[]{4, 5}, 4, 2, 8L);
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      Thread t = Thread.ofVirtual().start(() -> {
         try {
            p.run(out);
         } catch (java.io.IOException e) {
            check("no exception: " + e, false);
         }
      });
      for (int i = 0; i < 200 && out.size() < 100; i++) {
         Thread.sleep(5L);
      }

      p.close();
      t.join(2000L);
      ByteBuffer b = ByteBuffer.wrap(out.toByteArray()).order(ByteOrder.LITTLE_ENDIAN);
      check("a clip loses no picture, of the screen only the newest goes", b.capacity() == 33 + 33 + 34 && b.get(32) == 2 && b.get(65) == 3 && b.get(98) == 4);
      check("each says what it is", b.getInt(0) == 29 && b.getInt(4) == 2 && b.getInt(66) == 30 && b.getInt(70) == 0 && b.getInt(74) == 4 && b.getDouble(82) == 8.0);
      check("no more once it is closed", !t.isAlive() && !p.send(PagePipe.Kind.FILM, new byte[1], 2, 2, 9L));
   }
}
