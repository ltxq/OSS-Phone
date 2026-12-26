package dev.ossphone.camera;

import java.util.Random;

/** A clip has 60 pictures a second, or an even 30 while the game is slower. */
public final class ClipChecks {
   private static boolean failed;
   private static final Beat BEAT = new Beat();
   private static final Speed SPEED = new Speed(60);
   private static final Random RANDOM = new Random(5);
   private static double now = 1.0E9;
   private static int fps = 60;

   private static void check(String what, boolean ok) {
      System.out.println((ok ? "ok   " : "FAIL ") + what);
      failed |= !ok;
   }

   /** So many seconds of a game with frames of so many ms, one after the other. */
   private static int play(double secs, double... frames) {
      double end = now + secs * 1.0E9;
      for (int i = 0; now < end; i++) {
         now += (frames[i % frames.length] + RANDOM.nextDouble() * 0.5) * 1.0E6;
         long at = BEAT.due((long)now, fps);
         if (at >= 0L) {
            fps = SPEED.next(at, BEAT.pace());
         }
      }

      return fps;
   }

   public static void main(String[] args) {
      check("60 with a fast game", play(5.0, 8.0) == 60);
      check("60 with a game of 60", play(5.0, 16.4) == 60);
      check("one long frame changes nothing", play(1.0, 8.0) == 60 && play(0.07, 70.0) == 60 && play(1.0, 8.0) == 60);
      check("30 while it only makes 42", play(1.5, 23.5) == 30);
      check("not at once back", play(1.0, 8.0) == 30);
      check("but after a while", play(4.0, 8.0) == 60);
      check("30 with a slow one, and it stays", play(10.0, 28.0) == 30);
      if (failed) {
         System.exit(1);
      }
   }
}
