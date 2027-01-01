package dev.ossphone.os;

import java.awt.AlphaComposite;
import java.awt.Composite;
import java.awt.Graphics2D;
import java.util.HashMap;
import java.util.Map;

/**
 * How things on the screen move. The curves follow the twelve principles of animation, as far as a flat screen knows them:
 * squash and stretch ({@link #land}), anticipation ({@link #wind}), staging (one thing moves, the rest waits or dims),
 * poses ({@link Fx} and the games key them), follow through and overlap ({@link #late}, {@link #settle}), slow in and out
 * ({@link #ease}), arcs ({@link #arc}), secondary action ({@link Fx}), timing (lengths below), exaggeration (only in games),
 * solid drawing (a volume that is kept: {@link #land}), and appeal. All take a time from 0 to 1 and are still at its end.
 */
public final class Motion {
   /** Seconds. What answers a finger is short, what brings something new a little longer. */
   public static final double TAP = 0.14;
   public static final double COME = 0.42;
   public static final double GO = 0.22;
   private static final int MOST = 400;

   private Motion() {
   }

   private static double in(double t) {
      return Math.max(0.0, Math.min(1.0, t));
   }

   /** Slow in and slow out: still at both ends, without a jerk. */
   public static float ease(double t) {
      double k = in(t);
      return (float)(k * k * k * (k * (k * 6.0 - 15.0) + 10.0));
   }

   /** Comes in quickly and brakes. */
   public static float out(double t) {
      return Fx.out(t);
   }

   /** Goes away: slowly at first. */
   public static float away(double t) {
      double k = in(t);
      return (float)(k * k * k);
   }

   /** Goes past where it wants to be, and comes back once. */
   public static float over(double t) {
      return Fx.over(t);
   }

   /** Swings around where it wants to be and comes to rest: something light on something heavy. */
   public static float settle(double t) {
      double k = in(t);
      return k >= 1.0 ? 1.0F : (float)(1.0 - Math.exp(-6.0 * k) * Math.cos(k * 14.0) * (1.0 - k));
   }

   /** Draws back a little before it goes, by {@code back} of the way. */
   public static float wind(double t, double back) {
      double k = in(t);
      double turn = 0.28;
      return k < turn ? (float)(-back * Math.sin(k / turn * Math.PI * 0.5)) : (float)(-back + (1.0 + back) * over((k - turn) / (1.0 - turn)));
   }

   /**
    * How flat something is after it has hit the ground: how wide and how high, 1 being its own shape. It is as large as
    * before all the while: what it loses in height it gains in width.
    */
   public static float[] land(double t, double hard) {
      double k = in(t);
      double flat = k >= 1.0 ? 0.0 : hard * Math.exp(-4.5 * k) * Math.cos(k * 11.0) * (1.0 - k);
      double h = 1.0 - flat;
      return new float[]{(float)(1.0 / h), (float)h};
   }

   /** The time of the {@code i}-th of many that follow each other: it begins {@code gap} after the one before. All in seconds. */
   public static double late(double since, int i, double gap, double takes) {
      return in((since - i * gap) / takes);
   }

   /** From one place to another in an arc that is {@code lift} high. */
   public static float[] arc(double x, double y, double tx, double ty, double lift, double t) {
      double k = in(t);
      return new float[]{(float)(x + (tx - x) * k), (float)(y + (ty - y) * k - Math.sin(k * Math.PI) * lift)};
   }

   /** Something round a point, larger or smaller, and as clear as that. Give the result to {@link #back}. */
   public static Object[] scale(Graphics2D g, float cx, float cy, float w, float h, float alpha) {
      Object[] was = {g.getTransform(), g.getComposite()};
      g.translate(cx, cy);
      g.scale(Math.max(0.001F, w), Math.max(0.001F, h));
      g.translate(-cx, -cy);
      if (alpha < 0.999F) {
         g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0.0F, Math.min(1.0F, alpha))));
      }

      return was;
   }

   public static void back(Graphics2D g, Object[] was) {
      g.setTransform((java.awt.geom.AffineTransform)was[0]);
      g.setComposite((Composite)was[1]);
   }

   /** Changes with every picture while {@code on}, and stands still else: for what an app says of how it looks. */
   public static int beat(boolean on) {
      return on ? (int)(System.nanoTime() / 8_000_000L) | 1 : 0;
   }

   /** When things came, by their names: what was there from the start does not move. Any thread. */
   public static final class Came {
      private final Map<String, Long> at = new HashMap<>();
      private final double takes;
      private boolean begun;
      private long last;

      public Came(double takes) {
         this.takes = takes;
      }

      /** Everything that comes before the next {@link #begin} was there already. */
      public synchronized void clear() {
         this.at.clear();
         this.begun = false;
         this.last = 0L;
      }

      /** What is not known yet from now on is new. */
      public synchronized void begin() {
         this.begun = true;
         if (this.at.size() > MOST) {
            long old = System.nanoTime() - (long)(this.takes * 1.0E9);
            this.at.replaceAll((k, v) -> v < old ? 0L : v);
         }
      }

      /** How far this one has come: from 0 to 1. */
      public synchronized double of(String name) {
         long now = System.nanoTime();
         Long t = this.at.get(name);
         if (t == null) {
            t = this.begun ? now : 0L;
            this.at.put(name, t);
            this.last = Math.max(this.last, t);
         }

         return t == 0L ? 1.0 : Math.min(1.0, (now - t) / 1.0E9 / this.takes);
      }

      public synchronized boolean moving() {
         return this.last != 0L && (System.nanoTime() - this.last) / 1.0E9 < this.takes + 0.05;
      }
   }
}
