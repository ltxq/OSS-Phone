package dev.ossphone.comms;

import dev.ossphone.tiktok.FrameImage;
import dev.ossphone.tiktok.web.FrameSource;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * The other side's picture in a video call. The call page hands over each picture of the video as the browser decoded
 * it, the moment it is there. Filming the page's window instead costs a JPEG for every picture and shows them unevenly.
 */
public final class FriendPicture {
   /** Before the pixels: width, height, number, kind of pixels, matrix of the colours, full range. */
   static final int HEAD = 24;
   static final int I420 = 0;
   static final int NV12 = 1;
   static final int RGBA = 2;
   private static final int MOST = 4096;
   private final FrameSource frames = new FrameSource();
   private final FrameImage image = new FrameImage();
   private int last;
   private byte[] pixels = new byte[0];

   /** Any thread: one from the page. One that comes after a newer one is left out. */
   public synchronized void take(byte[] got) {
      if (got.length < HEAD) {
         return;
      }

      ByteBuffer head = ByteBuffer.wrap(got).order(ByteOrder.LITTLE_ENDIAN);
      int w = head.getInt();
      int h = head.getInt();
      int number = head.getInt();
      int kind = head.getInt();
      boolean hd = head.getInt() == 1;
      boolean full = head.getInt() == 1;
      if (w <= 0 || h <= 0 || w > MOST || h > MOST || number <= this.last) {
         return;
      }

      int half = (w + 1) / 2;
      int size = kind == RGBA ? w * h * 4 : w * h + half * ((h + 1) / 2) * 2;
      if (kind < I420 || kind > RGBA || got.length != HEAD + size) {
         return;
      }

      this.last = number;
      if (kind == RGBA) {
         this.frames.publish(ByteBuffer.wrap(got, HEAD, size), w, h);
         return;
      }

      if (this.pixels.length != w * h * 4) {
         this.pixels = new byte[w * h * 4];
      }

      colours(got, w, h, kind == NV12, hd, full, this.pixels);
      this.frames.publish(ByteBuffer.wrap(this.pixels), w, h);
   }

   private static void colours(byte[] from, int w, int h, boolean pairs, boolean hd, boolean full, byte[] to) {
      int half = (w + 1) / 2;
      int blue = HEAD + w * h;
      int red = pairs ? blue + 1 : blue + half * ((h + 1) / 2);
      int step = pairs ? 2 : 1;
      // How brightness and colour are weighed, times 65536.
      int black = full ? 0 : 16;
      int light = full ? 65536 : 76309;
      double wide = full ? 65536.0 : 65536.0 * 255.0 / 224.0;
      int rv = (int)Math.round(wide * (hd ? 1.5748 : 1.402));
      int gu = (int)Math.round(wide * (hd ? 0.1873 : 0.344136));
      int gv = (int)Math.round(wide * (hd ? 0.4681 : 0.714136));
      int bu = (int)Math.round(wide * (hd ? 1.8556 : 1.772));
      for (int y = 0; y < h; y++) {
         int at = HEAD + y * w;
         int c = (y >> 1) * half * step;
         int k = y * w * 4;
         for (int x = 0; x < w; x += 2, c += step) {
            int u = (from[blue + c] & 255) - 128;
            int v = (from[red + c] & 255) - 128;
            int r = rv * v + 32768;
            int g = 32768 - gu * u - gv * v;
            int b = bu * u + 32768;
            for (int i = x; i < x + 2 && i < w; i++, k += 4) {
               int l = ((from[at + i] & 255) - black) * light;
               to[k] = clamp(l + r >> 16);
               to[k + 1] = clamp(l + g >> 16);
               to[k + 2] = clamp(l + b >> 16);
               to[k + 3] = -1;
            }
         }
      }
   }

   private static byte clamp(int v) {
      return (byte)(v < 0 ? 0 : Math.min(v, 255));
   }

   long count() {
      return this.frames.sequence();
   }

   /** The newest, or null. {@code filmed}: take that instead. The phone's drawing thread only. */
   BufferedImage latest(FrameSource filmed) {
      return this.image.latest(filmed == null ? this.frames : filmed);
   }

   /** For tests: as the phone draws it. */
   public BufferedImage latest() {
      return this.latest(null);
   }
}
