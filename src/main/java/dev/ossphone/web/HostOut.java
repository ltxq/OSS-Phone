package dev.ossphone.web;

import com.google.gson.JsonObject;
import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Arrays;

/**
 * In a page process: what goes to the game (WebHost), over the standard output. Each part is a kind, a length and that
 * many bytes. Of pictures only the newest counts; everything else arrives in order.
 */
final class HostOut {
   static final int PICTURE = 1;
   static final int EVENT = 2;

   private final DataOutputStream out;
   private final ArrayDeque<byte[]> events = new ArrayDeque<>();
   private byte[] picture;
   private int width;
   private int height;
   private byte[] last;
   private int lastWidth;
   private boolean started;

   HostOut() {
      this.out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(FileDescriptor.out), 1 << 16));
      // Whatever else is printed belongs in the log.
      System.setOut(System.err);
      Thread.ofPlatform().daemon(true).name("out").start(this::send);
   }

   synchronized void event(JsonObject event) {
      this.events.add(event.toString().getBytes(StandardCharsets.UTF_8));
      this.notifyAll();
   }

   void event(String kind, String key, String value) {
      JsonObject o = new JsonObject();
      o.addProperty("k", kind);
      o.addProperty(key, value);
      this.event(o);
   }

   /** The next picture is sent even if nothing changed. */
   void forgetLast() {
      this.last = null;
   }

   /**
    * A picture of the window: 4 bytes for a pixel, blue first. One like the last is left out, and so is black at the
    * start, which is what a window gives that can not be captured (the game notices that nothing comes).
    *
    * @return true if it was new
    */
   boolean offer(byte[] pixels, int w, int h) {
      if (this.last != null && this.lastWidth == w && Arrays.equals(this.last, pixels) || !this.started && black(pixels)) {
         return false;
      }

      this.started = true;
      this.last = pixels;
      this.lastWidth = w;
      synchronized (this) {
         this.picture = pixels;
         this.width = w;
         this.height = h;
         this.notifyAll();
      }

      return true;
   }

   private static boolean black(byte[] p) {
      for (int i = 0; i < p.length; i += 4) {
         if ((p[i] & 0xFF) > 8 || (p[i + 1] & 0xFF) > 8 || (p[i + 2] & 0xFF) > 8) {
            return false;
         }
      }

      return true;
   }

   private void send() {
      try {
         while (true) {
            byte[] event;
            byte[] pixels = null;
            int w = 0;
            int h = 0;
            synchronized (this) {
               while (this.events.isEmpty() && this.picture == null) {
                  this.wait();
               }

               event = this.events.poll();
               if (event == null) {
                  pixels = this.picture;
                  w = this.width;
                  h = this.height;
                  this.picture = null;
               }
            }

            if (event != null) {
               this.out.writeByte(EVENT);
               this.out.writeInt(event.length);
               this.out.write(event);
            } else {
               this.out.writeByte(PICTURE);
               this.out.writeInt(pixels.length + 8);
               this.out.writeInt(w);
               this.out.writeInt(h);
               this.out.write(pixels);
            }

            this.out.flush();
         }
      } catch (IOException | InterruptedException e) {
         // The game is gone; the page process ends with its input.
      }
   }
}
