package dev.ossphone.web;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.LinkedBlockingQueue;

/** The game's side of a page process: commands go to it as lines of JSON, pictures and news come back (HostOut). */
public final class WebHost implements AutoCloseable {
   public interface Listener {
      /** A new picture of the page. The image is used again a few pictures later. */
      void picture(BufferedImage image);

      /** "nav": where the page is; "msg": text from the page's script; "fail": it could not be opened. */
      void event(JsonObject event);
   }

   private static final int MAX_PART = 64 * 1024 * 1024;
   private static final byte[] END = new byte[0];

   private final Process process;
   private final Listener listener;
   private final LinkedBlockingQueue<byte[]> lines = new LinkedBlockingQueue<>();
   private final BufferedImage[] images = new BufferedImage[4];
   private int image;

   WebHost(Process process, PageOptions options, Listener listener) {
      this.process = process;
      this.listener = listener;
      this.send(options.json());
      Thread.ofPlatform().daemon(true).name("ossphone-web-out").start(this::write);
      Thread.ofPlatform().daemon(true).name("ossphone-web-in").start(this::read);
   }

   public boolean alive() {
      return this.process.isAlive();
   }

   public void send(JsonObject command) {
      this.lines.add((command + "\n").getBytes(StandardCharsets.UTF_8));
   }

   /** The process ends by itself when its input ends. */
   @Override
   public void close() {
      this.lines.add(END);
   }

   private void write() {
      try (OutputStream out = this.process.getOutputStream()) {
         byte[] line;
         while ((line = this.lines.take()) != END) {
            out.write(line);
            if (this.lines.isEmpty()) {
               out.flush();
            }
         }
      } catch (IOException | InterruptedException e) {
         // It ended; whoever opened it sees that.
      }

      this.lines.clear();
   }

   private void read() {
      byte[] body = new byte[0];
      try (DataInputStream in = new DataInputStream(new BufferedInputStream(this.process.getInputStream(), 1 << 16))) {
         while (true) {
            int kind = in.readByte();
            int length = in.readInt();
            if (length < 0 || length > MAX_PART) {
               throw new IOException("bad length");
            }

            if (kind == HostOut.PICTURE) {
               int w = in.readInt();
               int h = in.readInt();
               if (body.length < length - 8) {
                  body = new byte[length - 8];
               }

               in.readFully(body, 0, length - 8);
               if (w > 0 && h > 0 && (long)w * h * 4L == length - 8L) {
                  this.listener.picture(this.toImage(body, w, h));
               }
            } else {
               byte[] text = in.readNBytes(length);
               if (kind == HostOut.EVENT) {
                  try {
                     this.listener.event(JsonParser.parseString(new String(text, StandardCharsets.UTF_8)).getAsJsonObject());
                  } catch (RuntimeException e) {
                     // Not something this version knows.
                  }
               }
            }
         }
      } catch (IOException e) {
         // It ended.
      }
   }

   private BufferedImage toImage(byte[] body, int w, int h) {
      this.image = (this.image + 1) % this.images.length;
      BufferedImage to = this.images[this.image];
      if (to == null || to.getWidth() != w || to.getHeight() != h) {
         to = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
         this.images[this.image] = to;
      }

      ByteBuffer.wrap(body).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().get(((DataBufferInt)to.getRaster().getDataBuffer()).getData(), 0, w * h);
      return to;
   }
}
