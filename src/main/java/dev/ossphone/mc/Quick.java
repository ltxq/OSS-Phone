package dev.ossphone.mc;

import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicLong;

/**
 * What Thread.ofVirtual() and Thread.ofPlatform() give, for 1.20.1: players run it with Java 17, which has neither. None
 * of these threads keeps the game open.
 */
public final class Quick {
   private String name = "ossphone";
   private AtomicLong count;

   private Quick() {
   }

   public static Quick thread() {
      return new Quick();
   }

   public Quick daemon(boolean yes) {
      return this;
   }

   public Quick name(String name) {
      this.name = name;
      return this;
   }

   public Quick name(String name, long first) {
      this.count = new AtomicLong(first);
      return this.name(name);
   }

   public Thread unstarted(Runnable what) {
      Thread t = new Thread(what, this.count == null ? this.name : this.name + this.count.getAndIncrement());
      t.setDaemon(true);
      return t;
   }

   public Thread start(Runnable what) {
      Thread t = this.unstarted(what);
      t.start();
      return t;
   }

   public ThreadFactory factory() {
      return this::unstarted;
   }
}
