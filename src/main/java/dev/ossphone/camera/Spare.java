package dev.ossphone.camera;

import java.lang.ref.SoftReference;
import java.util.ArrayDeque;

/**
 * Pixels that are no longer needed, for the next picture. Many large ones a second, each made anew, keep Java busy
 * tidying up, and the game stands still for that now and then.
 */
public final class Spare {
   private static final int MOST = 5;
   private static SoftReference<ArrayDeque<int[]>> ints = new SoftReference<>(null);
   private static SoftReference<ArrayDeque<byte[]>> bytes = new SoftReference<>(null);

   private Spare() {
   }

   /** With whatever was in it. */
   public static synchronized int[] ints(int n) {
      ArrayDeque<int[]> all = ints.get();
      if (all != null) {
         for (int[] a : all) {
            if (a.length == n) {
               all.remove(a);
               return a;
            }
         }
      }

      return new int[n];
   }

   /** With whatever was in it. */
   public static synchronized byte[] bytes(int n) {
      ArrayDeque<byte[]> all = bytes.get();
      if (all != null) {
         for (byte[] a : all) {
            if (a.length == n) {
               all.remove(a);
               return a;
            }
         }
      }

      return new byte[n];
   }

   /** Nobody may look at it any more. */
   public static synchronized void back(int[] a) {
      ArrayDeque<int[]> all = ints.get();
      if (all == null) {
         ints = new SoftReference<>(all = new ArrayDeque<>());
      }

      all.addFirst(a);
      if (all.size() > MOST) {
         all.removeLast();
      }
   }

   /** Nobody may look at it any more. */
   public static synchronized void back(byte[] a) {
      ArrayDeque<byte[]> all = bytes.get();
      if (all == null) {
         bytes = new SoftReference<>(all = new ArrayDeque<>());
      }

      all.addFirst(a);
      if (all.size() > MOST) {
         all.removeLast();
      }
   }
}
