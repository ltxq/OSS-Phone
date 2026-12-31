package dev.ossphone.comms;

import dev.ossphone.tiktok.FrameImage;
import dev.ossphone.tiktok.web.FrameSource;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;

/**
 * The pictures of a video: the other side's in a call, or those of a clip. The page hands over each one as the browser
 * decoded it, with the time it belongs to. They arrive now early, now late; shown at once they would jerk, so each waits
 * until it is its turn: as short as the line allows, and longer only where pictures really come late.
 */
public final class FriendPicture {
   /** Before the pixels: width, height, number, kind of pixels, matrix of the colours, full range, time in ms (8 bytes). */
   static final int HEAD = 32;
   static final int I420 = 0;
   static final int NV12 = 1;
   static final int RGBA = 2;
   private static final int MOST = 4096;
   /** The longest a picture waits, and how many do. */
   private static final double MOST_WAIT = 110.0;
   private static final int MOST_WAITING = 8;
   private final double mostWait;
   private final FrameImage filmedImage = new FrameImage();
   private final ArrayDeque<Waiting> waiting = new ArrayDeque<>();
   private final ArrayDeque<BufferedImage> free = new ArrayDeque<>();
   private BufferedImage shown;
   /** Somebody may still be drawing it. */
   private BufferedImage before;
   private long count;
   private int last;
   private int lastShown;
   /** Our clock minus theirs, for the quickest picture lately. */
   private double quickest = Double.NaN;
   /** How much later than that the slow ones are. */
   private double late;
   private double lastTime = Double.NaN;

   public FriendPicture() {
      this(MOST_WAIT);
   }

   /** {@code mostWait}: in ms; short where somebody waits for the answer to a finger. */
   public FriendPicture(double mostWait) {
      this.mostWait = mostWait;
   }

   private record Waiting(BufferedImage image, double time, int number) {
   }

   /** Any thread: one from the page. One that comes after a newer one was shown is left out. */
   public void take(byte[] got) {
      this.take(got, System.nanoTime());
   }

   void take(byte[] got, long now) {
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
      double time = head.getDouble();
      if (w <= 0 || h <= 0 || w > MOST || h > MOST || !Double.isFinite(time)) {
         return;
      }

      int half = (w + 1) / 2;
      int size = kind == RGBA ? w * h * 4 : w * h + half * ((h + 1) / 2) * 2;
      if (kind < I420 || kind > RGBA || got.length != HEAD + size) {
         return;
      }

      BufferedImage img = null;
      synchronized (this) {
         if (number <= this.lastShown) {
            return;
         }

         while (img == null && !this.free.isEmpty()) {
            img = this.free.poll();
            if (img.getWidth() != w || img.getHeight() != h) {
               img = null;
            }
         }
      }

      if (img == null) {
         img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
      }

      int[] to = ((DataBufferInt)img.getRaster().getDataBuffer()).getData();
      if (kind == RGBA) {
         for (int i = 0, at = HEAD; i < to.length; i++, at += 4) {
            to[i] = (got[at] & 255) << 16 | (got[at + 1] & 255) << 8 | got[at + 2] & 255;
         }
      } else {
         colours(got, w, h, kind == NV12, hd, full, to);
      }

      synchronized (this) {
         if (number <= this.lastShown) {
            this.free.add(img);
            return;
         }

         this.expect(time, now / 1.0E6, number > this.last);
         this.last = Math.max(this.last, number);
         // Two on their way at the same time can overtake each other.
         ArrayDeque<Waiting> after = new ArrayDeque<>();
         while (!this.waiting.isEmpty() && this.waiting.peekLast().number > number) {
            after.push(this.waiting.pollLast());
         }

         this.waiting.add(new Waiting(img, time, number));
         this.waiting.addAll(after);
         while (this.waiting.size() > MOST_WAITING) {
            this.show(this.waiting.poll());
         }
      }
   }

   /** Learns from a picture how long they have to wait. */
   private void expect(double time, double now, boolean newer) {
      double way = now - time;
      if (Double.isNaN(this.quickest) || newer && time < this.lastTime || Math.abs(way - this.quickest) > 1000.0) {
         // The first, or another beginning: a clip that goes on somewhere else.
         this.quickest = way;
         this.late = 0.0;
         while (!this.waiting.isEmpty()) {
            this.show(this.waiting.poll());
         }
      } else {
         // Two clocks never run quite alike: the quickest one is slowly forgotten.
         this.quickest = Math.min(way, this.quickest + 0.05);
         double by = way - this.quickest;
         this.late = by > this.late ? Math.min(this.mostWait, by) : this.late - (this.late - by) * 0.006;
      }

      if (newer) {
         this.lastTime = time;
      }
   }

   private void show(Waiting next) {
      if (this.before != null && this.free.size() < MOST_WAITING) {
         this.free.add(this.before);
      }

      this.before = this.shown;
      this.shown = next.image;
      this.lastShown = next.number;
      this.count++;
   }

   /** Every picture whose turn it is by now; of several only the newest is seen. */
   private void turn(double now) {
      while (!this.waiting.isEmpty() && now >= this.waiting.peek().time + this.quickest + this.late) {
         this.show(this.waiting.poll());
      }
   }

   private static void colours(byte[] from, int w, int h, boolean pairs, boolean hd, boolean full, int[] to) {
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
         int k = y * w;
         for (int x = 0; x < w; x += 2, c += step) {
            int u = (from[blue + c] & 255) - 128;
            int v = (from[red + c] & 255) - 128;
            int r = rv * v + 32768;
            int g = 32768 - gu * u - gv * v;
            int b = bu * u + 32768;
            for (int i = x; i < x + 2 && i < w; i++, k++) {
               int l = ((from[at + i] & 255) - black) * light;
               to[k] = clamp(l + r >> 16) << 16 | clamp(l + g >> 16) << 8 | clamp(l + b >> 16);
            }
         }
      }
   }

   private static int clamp(int v) {
      return v < 0 ? 0 : Math.min(v, 255);
   }

   /** Another number as soon as another picture is to be seen. */
   public long count() {
      return this.count(System.nanoTime());
   }

   synchronized long count(long now) {
      this.turn(now / 1.0E6);
      return this.count;
   }

   /** The one to be seen now, or null. {@code filmed}: take that instead. The phone's drawing thread only. */
   BufferedImage latest(FrameSource filmed) {
      if (filmed != null) {
         return this.filmedImage.latest(filmed);
      }

      return this.latest();
   }

   /** The same, from the page's pictures. It is drawn on again as soon as the one after the next is asked for. */
   public synchronized BufferedImage latest() {
      this.turn(System.nanoTime() / 1.0E6);
      return this.shown;
   }
}
