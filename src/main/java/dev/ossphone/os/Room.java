package dev.ossphone.os;

import java.lang.management.ManagementFactory;
import java.lang.management.MemoryPoolMXBean;
import java.lang.management.MemoryType;
import java.lang.management.MemoryUsage;

/** Whether memory gets short, for the game itself or for the whole computer. Then the phone gives back what it can. */
final class Room {
   private static final double FULL = 0.8;
   private static final long LEAST = 1_200L << 20;
   private static boolean silent;

   private Room() {
   }

   /** What is left of the game's memory after it was cleaned up: what lies there in between says nothing. */
   static boolean gameShort() {
      if (silent) {
         return false;
      }

      try {
         long used = 0L;
         for (MemoryPoolMXBean p : ManagementFactory.getMemoryPoolMXBeans()) {
            MemoryUsage u = p.getType() == MemoryType.HEAP ? p.getCollectionUsage() : null;
            used += u == null ? 0L : u.getUsed();
         }

         return used > Runtime.getRuntime().maxMemory() * FULL;
      } catch (RuntimeException | LinkageError e) {
         silent = true;
         return false;
      }
   }

   /** Hardly any memory is free on the computer. */
   static boolean computerShort() {
      if (silent) {
         return false;
      }

      try {
         if (ManagementFactory.getOperatingSystemMXBean() instanceof com.sun.management.OperatingSystemMXBean os) {
            return few(os.getFreeMemorySize(), os.getTotalMemorySize());
         }
      } catch (RuntimeException | LinkageError e) {
         silent = true;
      }

      return false;
   }

   static boolean few(long free, long all) {
      // Only Windows tells what could be had; elsewhere "free" leaves out what the system merely borrows.
      return free > 0L && System.getProperty("os.name", "").startsWith("Windows") && free < Math.min(LEAST, all / 8L);
   }
}
