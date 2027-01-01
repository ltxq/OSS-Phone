package dev.ossphone;

/** A few faults to look at on the screen. */
public final class TroubleShots {
   public static void fill(org.slf4j.Logger log) {
      TroubleTap.listen();
      log.warn("The page did not answer in 20 s");
      for (int i = 0; i < 12; i++) {
         log.error("Could not draw the song list, which has a rather long title", new IllegalStateException("no list"));
      }

      Troubles.get().slow("music", 612L);
   }

   private TroubleShots() {
   }
}
