package dev.ossphone.comms;

import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Who is online: whoever our phone is linked with. A link is only made when there is something to say, so while a list of
 * friends is on the screen those without one are asked after, one by one and again every half minute.
 */
public final class Presence {
   public enum State {
      ONLINE, OFFLINE, UNKNOWN
   }

   /** From one to the next, and until the same one is asked after again. */
   private static final long STEP_MS = 400L;
   private static final long AGAIN_MS = 30_000L;
   /** Without any answer for this long nobody is there. */
   private static final long ANSWER_MS = 8_000L;
   private static final long SHOWN_MS = 2_000L;
   private final Map<UUID, Long> asked = new ConcurrentHashMap<>();
   private final Map<UUID, Long> since = new ConcurrentHashMap<>();
   private final Set<UUID> away = ConcurrentHashMap.newKeySet();
   private volatile Collection<UUID> shown = Set.of();
   private volatile long shownAt = -SHOWN_MS;
   private long last = -STEP_MS;

   /** These are on the screen now. */
   void shown(Collection<UUID> who, long now) {
      this.shown = who;
      this.shownAt = now;
   }

   boolean watched(long now) {
      return now - this.shownAt < SHOWN_MS;
   }

   /** Whom to ask after now, or null. */
   UUID next(Predicate<UUID> linked, long now) {
      if (!this.watched(now) || now - this.last < STEP_MS) {
         return null;
      }

      for (UUID id : this.shown) {
         Long at = this.asked.get(id);
         if (!linked.test(id) && (at == null || now - at >= AGAIN_MS)) {
            this.last = now;
            this.asked.put(id, now);
            this.since.putIfAbsent(id, now);
            return id;
         }
      }

      return null;
   }

   /** The network knows of no such phone. */
   void absent(UUID id) {
      this.away.add(id);
   }

   /** We were not on the network ourselves: what we knew of the others is worth nothing. */
   void forget() {
      this.asked.clear();
      this.since.clear();
      this.away.clear();
   }

   State of(UUID id, boolean linked, long now) {
      if (linked) {
         // Once the link is gone they are too.
         this.away.add(id);
         return State.ONLINE;
      }

      Long at = this.since.get(id);
      return this.away.contains(id) || at != null && now - at >= ANSWER_MS ? State.OFFLINE : State.UNKNOWN;
   }
}
