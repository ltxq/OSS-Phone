package dev.ossphone.web;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Keeps an app's page only as long as it is needed: out of sight it rests at once, after some minutes it is closed, and
 * the next time the app is drawn it is opened again.
 */
public final class PageKeeper {
   private static final long REST_NANOS = 1_500_000_000L;
   private static final List<PageKeeper> ALL = new CopyOnWriteArrayList<>();

   private final Object lock = new Object();
   private final Supplier<PhonePage> open;
   private final Consumer<Boolean> resting;
   private final Runnable leaving;
   private final long closeNanos;
   private boolean closing;
   private PhonePage page;
   private boolean awake;
   private volatile long shown;
   private Thread watcher;
   private volatile java.util.function.BooleanSupplier needed = () -> false;

   /** @param resting told when the page goes out of sight (true) and comes back (false) */
   public PageKeeper(long closeAfterSeconds, Supplier<PhonePage> open, Consumer<Boolean> resting) {
      this(closeAfterSeconds, open, resting, () -> {
      });
   }

   /** @param leaving called just before the page closes; must be quick */
   public PageKeeper(long closeAfterSeconds, Supplier<PhonePage> open, Consumer<Boolean> resting, Runnable leaving) {
      this.leaving = leaving;
      this.closeNanos = closeAfterSeconds * 1_000_000_000L;
      this.open = open;
      this.resting = resting;
      ALL.add(this);
   }

   /** As long as this is true the page is not closed, however long it was out of sight. */
   public void neededWhile(java.util.function.BooleanSupplier needed) {
      this.needed = needed;
   }

   /** Call every time the app is drawn with its page; opens or wakes it. Null for a moment while the last one still closes. */
   public PhonePage shown() {
      this.shown = System.nanoTime();
      synchronized (this.lock) {
         if (this.closing) {
            return null;
         }

         if (this.page == null) {
            this.page = this.open.get();
            this.awake = true;
            if (this.watcher == null) {
               this.watcher = Thread.ofPlatform().daemon(true).name("ossphone-page-idle").start(this::watch);
            }
         } else if (!this.awake) {
            this.awake = true;
            this.page.setActive(true);
            this.resting.accept(false);
         }

         return this.page;
      }
   }

   /** The page if there is one now. */
   public PhonePage page() {
      synchronized (this.lock) {
         return this.page;
      }
   }

   /** The app is known to be out of sight: rests now, not only once it was not drawn for a while. */
   public void hidden() {
      synchronized (this.lock) {
         this.rest();
      }
   }

   private void rest() {
      if (this.page != null && this.awake) {
         this.awake = false;
         this.page.setActive(false);
         this.resting.accept(true);
      }
   }

   private void watch() {
      while (true) {
         try {
            Thread.sleep(400L);
         } catch (InterruptedException e) {
            return;
         }

         long hidden = System.nanoTime() - this.shown;
         boolean close;
         synchronized (this.lock) {
            if (hidden > REST_NANOS) {
               this.rest();
            }

            close = this.page != null && hidden > this.closeNanos && !this.needed.getAsBoolean() && this.page.status() != PhonePage.Status.SIGN_IN;
         }

         if (close) {
            this.close();
         }
      }
   }

   public void close() {
      PhonePage old;
      synchronized (this.lock) {
         old = this.page;
         if (old == null) {
            return;
         }

         this.leaving.run();
         this.page = null;
         this.awake = false;
         this.closing = true;
      }

      try {
         old.close();
      } finally {
         synchronized (this.lock) {
            this.closing = false;
         }
      }
   }

   /** The game ends. */
   public static void closeAll() {
      ALL.forEach(PageKeeper::close);
   }
}
