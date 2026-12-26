package dev.ossphone.comms;

import dev.ossphone.camera.Spare;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;

/**
 * Pictures from the game to its hidden page, one after the other in a single answer that never ends. Each asked for on
 * its own, some took five times as long as the others, and that is what a jerk is.
 */
public final class PagePipe {
   /** Before the pixels: how many bytes follow this number, what it is, width, height, time in millionths of a second (8 bytes), nothing (8). */
   private static final int HEAD = 32;
   private static final int MOST_FILM = 24;

   public enum Kind {
      /** The phone's screen, for a real phone. */
      SCREEN,
      /** The camera, for a call. */
      CALL,
      /** A clip that is recorded: none of these may be lost. */
      FILM
   }

   private record Picture(Kind kind, byte[] i420, int w, int h, long time) {
   }

   private final ArrayDeque<Picture> waiting = new ArrayDeque<>();
   private int reader;
   private boolean closed;

   /** Any thread; the pixels belong to the pipe from now on. Of screen and call only the newest one counts. False: there is no room for it. */
   public synchronized boolean send(Kind kind, byte[] i420, int w, int h, long time) {
      if (this.closed) {
         return false;
      }

      if (kind != Kind.FILM) {
         this.waiting.removeIf(p -> {
            if (p.kind == kind) {
               Spare.back(p.i420);
            }

            return p.kind == kind;
         });
      } else if (this.waiting.size() >= MOST_FILM) {
         return false;
      }

      this.waiting.add(new Picture(kind, i420, w, h, time));
      this.notifyAll();
      return true;
   }

   synchronized void close() {
      this.closed = true;
      this.waiting.clear();
      this.notifyAll();
   }

   private synchronized Picture next(int me) throws InterruptedException {
      while (this.waiting.isEmpty() && !this.closed && me == this.reader) {
         this.wait();
      }

      return this.closed || me != this.reader ? null : this.waiting.poll();
   }

   private synchronized int begin() {
      this.notifyAll();
      return ++this.reader;
   }

   /** Until the page is gone, or asks anew. */
   void run(OutputStream out) throws IOException {
      int me = this.begin();
      try {
         byte[] head = new byte[HEAD];
         for (Picture p = this.next(me); p != null; p = this.next(me)) {
            ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN)
               .putInt(HEAD - 4 + p.i420.length).putInt(p.kind.ordinal()).putInt(p.w).putInt(p.h).putLong(16, Double.doubleToRawLongBits(p.time));
            out.write(head);
            out.write(p.i420);
            out.flush();
            Spare.back(p.i420);
         }
      } catch (InterruptedException e) {
         Thread.currentThread().interrupt();
      }
   }
}
