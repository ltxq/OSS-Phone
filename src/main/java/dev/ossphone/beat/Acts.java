package dev.ossphone.beat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Which keys somebody pressed in a song, and when, in very few bytes: whoever has the same song can play it again from
 * that and sees exactly what happened. A press takes about three bytes.
 */
public final class Acts {
   /** Nothing was pressed, but what was let pass by until then counted as missed. */
   public static final int STEP = 31;
   /** More than the longest song needs. */
   private static final int MOST = 400_000;
   private static final double MOST_TIME = 2.0E7;

   /** {@code what}: the lane times two, and one more if the key went down; or {@link #STEP}. */
   public record Act(double at, int what) {
      public int lane() {
         return this.what >> 1;
      }

      public boolean down() {
         return (this.what & 1) == 1;
      }
   }

   private byte[] bytes = new byte[256];
   private int size;
   private long last;
   // For reading.
   private int read;
   private long readAt;
   private boolean broken;

   /** As exact as a time is kept: whoever plays is judged by the same. */
   public static double exact(double ms) {
      return Math.round(ms * 10.0) / 10.0;
   }

   public synchronized void add(int what, double at) {
      long t = Math.round(at * 10.0);
      long by = t - this.last;
      long v = (by << 1 ^ by >> 63) << 5 | what;
      if (this.size + 10 > MOST) {
         return;
      }

      this.last = t;
      while ((v & ~0x7FL) != 0L) {
         this.put((byte)(v & 0x7F | 0x80));
         v >>>= 7;
      }

      this.put((byte)v);
   }

   private void put(byte b) {
      if (this.size == this.bytes.length) {
         this.bytes = Arrays.copyOf(this.bytes, this.size * 2);
      }

      this.bytes[this.size++] = b;
   }

   public synchronized int size() {
      return this.size;
   }

   public synchronized byte[] bytes(int from, int most) {
      return Arrays.copyOfRange(this.bytes, Math.min(from, this.size), Math.min(this.size, from + most));
   }

   /** More of somebody else's. */
   public synchronized void join(byte[] more) {
      if (this.size + more.length <= MOST) {
         for (byte b : more) {
            this.put(b);
         }
      }
   }

   /** What is whole of it since the last time. From a stranger: nothing more comes after something that cannot be. */
   public synchronized List<Act> read(int lanes) {
      List<Act> out = new ArrayList<>();
      while (!this.broken) {
         long v = 0L;
         int i = this.read;
         int shift = 0;
         while (i < this.size && this.bytes[i] < 0 && shift < 49) {
            v |= (long)(this.bytes[i++] & 0x7F) << shift;
            shift += 7;
         }

         if (i >= this.size) {
            break;
         }

         v |= (long)(this.bytes[i] & 0x7F) << shift;
         int what = (int)(v & 31L);
         long z = v >>> 5;
         this.readAt += z >>> 1 ^ -(z & 1L);
         if (this.bytes[i] < 0 || what != STEP && what >> 1 >= lanes || Math.abs(this.readAt) > MOST_TIME * 10.0) {
            this.broken = true;
            break;
         }

         this.read = i + 1;
         out.add(new Act(this.readAt / 10.0, what));
      }

      return out;
   }
}
