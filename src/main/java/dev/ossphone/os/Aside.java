package dev.ossphone.os;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/**
 * Heavy work of the phone's games, kept out of Minecraft's way. Java's own pool takes every core the computer has, and
 * then the game stutters; here it is a few threads that give way to everybody else's.
 */
public final class Aside {
   /** Helpers besides the thread that asks: two at most, and none on a small computer. */
   private static final int HELP = Math.max(0, Math.min(2, Runtime.getRuntime().availableProcessors() / 4 - 1));
   private static final ExecutorService HANDS = pool(Math.max(1, HELP), "OSS Phone helper");
   /** One after the other, never two at once. */
   private static final ExecutorService LATER = pool(1, "OSS Phone painter");

   private Aside() {
   }

   private static ExecutorService pool(int threads, String name) {
      ThreadPoolExecutor p = new ThreadPoolExecutor(threads, threads, 20L, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), job -> {
         Thread t = new Thread(job, name);
         t.setDaemon(true);
         t.setPriority(Thread.MIN_PRIORITY);
         return t;
      });
      p.allowCoreThreadTimeOut(true);
      return p;
   }

   /** Works something out in the background, when what was asked for before is done. */
   public static <T> CompletableFuture<T> later(Supplier<T> work) {
      return CompletableFuture.supplyAsync(work, LATER);
   }

   /** Does the work for 0 to n - 1, a few of them at the same time, and comes back when all is done. */
   public static void rows(int n, IntConsumer work) {
      Rows r = new Rows(n, work);
      for (int i = 0; i < HELP; i++) {
         HANDS.execute(r);
      }

      r.run();
      r.await();
   }

   private static final class Rows implements Runnable {
      private final int n;
      private final IntConsumer work;
      private final AtomicInteger next = new AtomicInteger();
      private int done;
      private Throwable wrong;

      private Rows(int n, IntConsumer work) {
         this.n = n;
         this.work = work;
      }

      @Override
      public void run() {
         for (int from = this.next.getAndAdd(4); from < this.n; from = this.next.getAndAdd(4)) {
            int to = Math.min(this.n, from + 4);
            Throwable bad = null;
            try {
               for (int i = from; i < to; i++) {
                  this.work.accept(i);
               }
            } catch (RuntimeException | Error e) {
               bad = e;
            }

            synchronized (this) {
               this.done += to - from;
               this.wrong = bad == null ? this.wrong : bad;
               this.notifyAll();
            }
         }
      }

      private synchronized void await() {
         boolean stopped = false;
         while (this.done < this.n) {
            try {
               this.wait();
            } catch (InterruptedException e) {
               stopped = true;
            }
         }

         if (stopped) {
            Thread.currentThread().interrupt();
         }

         if (this.wrong != null) {
            throw new IllegalStateException(this.wrong);
         }
      }
   }
}
