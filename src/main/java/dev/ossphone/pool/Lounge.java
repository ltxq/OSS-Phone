package dev.ossphone.pool;

import java.util.concurrent.ThreadLocalRandom;

/** What plays while pool is played: a few jazz pieces by Kevin MacLeod, one after the other (see sounds/pool/CREDITS.txt). */
public final class Lounge {
   /** Its sound, its name, and how long it is in seconds. */
   public record Piece(String sound, String title, double length) {
   }

   private static final Piece[] PIECES = {
      new Piece("ossphone:pool.local_forecast", "Local Forecast", 188.0),
      new Piece("ossphone:pool.lobby_time", "Lobby Time", 188.0),
      new Piece("ossphone:pool.bossa_antigua", "Bossa Antigua", 281.0)
   };
   private int at = ThreadLocalRandom.current().nextInt(PIECES.length);
   private double played;
   private long last;

   public synchronized Piece now() {
      return PIECES[this.at];
   }

   public synchronized void skip() {
      this.at = (this.at + 1) % PIECES.length;
      this.played = 0.0;
   }

   /** Called again and again while the music is on; {@code nanos} is the time. The next piece comes when one is over. */
   public synchronized Piece play(long nanos) {
      double dt = this.last == 0L ? 0.0 : (nanos - this.last) / 1.0E9;
      this.last = nanos;
      if (dt > 0.7) {
         // It has faded away meanwhile, and would begin again.
         this.skip();
      } else {
         this.played += Math.max(0.0, dt);
         if (this.played > PIECES[this.at].length - 0.15) {
            this.skip();
         }
      }

      return PIECES[this.at];
   }
}
