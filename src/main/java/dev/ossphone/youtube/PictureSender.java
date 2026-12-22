package dev.ossphone.youtube;

import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.ByteBuffer;

/** In the embedded Chromium's process (EmbedMain): sends its pictures to the game (LongPlayer). Only the newest one counts. */
final class PictureSender {
   private final String address;
   private byte[] newest;
   private int width;
   private int height;

   PictureSender(String address) {
      this.address = address;
      Thread.ofPlatform().daemon(true).name("pictures").start(this::send);
   }

   /** Takes a picture of 4 bytes for a pixel: blue, green, red, unused. */
   void offer(ByteBuffer pixels, int w, int h) {
      byte[] copy = new byte[w * h * 4];
      pixels.get(0, copy);
      this.offer(copy, w, h);
   }

   void offer(byte[] pixels, int w, int h) {
      synchronized (this) {
         this.newest = pixels;
         this.width = w;
         this.height = h;
         this.notifyAll();
      }
   }

   private void send() {
      long n = 0L;
      while (true) {
         byte[] body;
         int w;
         int h;
         synchronized (this) {
            while (this.newest == null) {
               try {
                  this.wait();
               } catch (InterruptedException e) {
                  return;
               }
            }

            body = this.newest;
            w = this.width;
            h = this.height;
            this.newest = null;
         }

         try {
            HttpURLConnection c = (HttpURLConnection)URI.create(this.address + "?n=" + ++n + "&w=" + w + "&h=" + h).toURL().openConnection();
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setFixedLengthStreamingMode(body.length);
            try (OutputStream out = c.getOutputStream()) {
               out.write(body);
            }

            c.getResponseCode();
            c.getInputStream().close();
         } catch (IOException e) {
            // The game is busy or closing; the next picture tries again.
         }
      }
   }
}
