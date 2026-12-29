package dev.ossphone.comms;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Who is in the call of a group. There is nobody in the middle: whoever is in it says so to all the others, now and then
 * again, and says goodbye. A call begins with the first one and lasts as long as two are in it; anybody in the group may
 * come in later. The voices themselves go from page to page (comms.js), between all who are named here.
 */
public final class GroupCalls {
   /** How long the others ring. */
   static final long RING_MS = 40_000L;
   private static final long BEAT_MS = 10_000L;
   /** Not heard of for so long: their game is gone. */
   private static final long GONE_MS = 35_000L;
   private static final long DIAL_MS = 8_000L;
   private static final long LOOK_MS = 30_000L;

   /** The phone around it. None of these may call back in here at once: the lock of this is held. */
   interface Host {
      /** Those of a group who can be in its calls, without us. */
      List<UUID> others(String group);

      boolean linked(UUID who);

      void dial(UUID who);

      void send(UUID who, JsonObject d);

      /** The page opens the microphone. {@code first}: we begin the call, and hear it ring. */
      void enter(String group, boolean first);

      /** From now on the page keeps a connection to each of these. */
      void with(List<UUID> who);

      void out();

      void rings(String group, UUID from);

      /** The first voice is there. */
      void begun();

      /** Over without our doing: all the others have gone, or nobody rings any more. */
      void over(String group);

      void changed();
   }

   /** {@code voice}: we hear each other. */
   public record Person(UUID id, boolean voice) {
   }

   private static final class Talk {
      String call;
      final long since;
      final Map<UUID, Long> there = new LinkedHashMap<>();

      Talk(String call, long since) {
         this.call = call;
         this.since = since;
      }
   }

   private final Host host;
   private final Map<String, Talk> talks = new HashMap<>();
   private final Set<UUID> voices = new HashSet<>();
   private final Map<UUID, Long> dialed = new HashMap<>();
   /** Calls that have rung here, or that we were in: they don't ring again. */
   private final Set<String> heard = new LinkedHashSet<>();
   private String in;
   private boolean met;
   private String ringing;
   private long ringAt;
   private long beatAt;

   GroupCalls(Host host) {
      this.host = host;
   }

   // ------------------------------------------------------------ for the phone

   /** Begins the call of this group, or comes into the one that is on. */
   synchronized void join(String group, long now) {
      if (this.in != null) {
         return;
      }

      this.ringing = null;
      Talk t = this.talks.computeIfAbsent(group, g -> new Talk(UUID.randomUUID().toString(), now));
      this.in = group;
      this.met = !t.there.isEmpty();
      this.voices.clear();
      this.dialed.clear();
      this.heard(t.call);
      this.host.enter(group, t.there.isEmpty());
      this.host.with(List.copyOf(t.there.keySet()));
      this.beat(now);
      this.call(now);
   }

   /** Out of the call, or no to the one that rings. */
   synchronized void leave() {
      this.ringing = null;
      String group = this.in;
      if (group == null) {
         return;
      }

      for (UUID who : this.host.others(group)) {
         if (this.host.linked(who)) {
            this.host.send(who, word("off", group));
         }
      }

      this.in = null;
      this.voices.clear();
      this.host.out();
      if (this.talks.get(group).there.isEmpty()) {
         this.talks.remove(group);
      }

      this.host.changed();
   }

   /** We are not in this group any more. True if its call was ours. */
   synchronized boolean left(String group) {
      boolean ours = group.equals(this.in) || group.equals(this.ringing);
      if (group.equals(this.in)) {
         this.in = null;
         this.voices.clear();
         this.host.out();
      }

      if (group.equals(this.ringing)) {
         this.ringing = null;
      }

      this.talks.remove(group);
      return ours;
   }

   /** The phone can't ring now. */
   synchronized void quiet(String group) {
      if (group.equals(this.ringing)) {
         this.ringing = null;
      }
   }

   /** The others in the call we are in, or that rings. */
   public synchronized List<Person> people() {
      Talk t = this.talks.get(this.in != null ? this.in : this.ringing);
      return t == null ? List.of() : t.there.keySet().stream().map(id -> new Person(id, this.voices.contains(id))).toList();
   }

   /** The others in the call of a group; empty: there is none. */
   public synchronized Set<UUID> there(String group) {
      Talk t = this.talks.get(group);
      return t == null ? Set.of() : Set.copyOf(t.there.keySet());
   }

   /** The group is on the screen: whoever is in a call tells us, once there is a link. */
   public synchronized void look(String group, long now) {
      if (this.in == null) {
         for (UUID who : this.host.others(group)) {
            this.dial(who, now, LOOK_MS);
         }
      }
   }

   // ------------------------------------------------------------ what the others say

   private static JsonObject word(String what, String group) {
      JsonObject o = new JsonObject();
      o.addProperty("k", "gcall");
      o.addProperty("w", what);
      o.addProperty("g", group);
      return o;
   }

   private void sayOn(UUID who, long now) {
      Talk t = this.talks.get(this.in);
      JsonObject o = word("on", this.in);
      o.addProperty("c", t.call);
      o.addProperty("age", Math.max(0L, now - t.since));
      this.host.send(who, o);
   }

   private void heard(String call) {
      this.heard.add(call);
      if (this.heard.size() > 200) {
         this.heard.remove(this.heard.iterator().next());
      }
   }

   synchronized void onData(UUID from, JsonObject d, long now) {
      String group = d.get("g").getAsString();
      if (!this.host.others(group).contains(from)) {
         return;
      }

      if (d.get("w").getAsString().equals("off")) {
         Talk t = this.talks.get(group);
         if (t != null && t.there.remove(from) != null) {
            this.voices.remove(from);
            this.fewer(group, t);
         }

         return;
      }

      if (!d.get("w").getAsString().equals("on")) {
         return;
      }

      String call = d.get("c").getAsString();
      long age = Math.max(0L, d.get("age").getAsLong());
      if (call.length() > 40) {
         return;
      }

      boolean ours = group.equals(this.in);
      Talk t = this.talks.get(group);
      if (t == null || !ours && !t.call.equals(call) && t.there.keySet().stream().allMatch(from::equals)) {
         // A new one; the end of the one before did not get here.
         t = new Talk(call, now - age);
         this.talks.put(group, t);
      } else if (call.compareTo(t.call) < 0) {
         // Two began at the same moment: that is one call, by the name that comes first.
         t.call = call;
      }

      boolean came = t.there.put(from, now) == null;
      if (ours) {
         this.met = true;
         this.heard(call);
         if (came) {
            this.sayOn(from, now);
            this.host.with(List.copyOf(t.there.keySet()));
         }
      } else if (this.ringing == null && age < RING_MS && !this.heard.contains(call)) {
         this.heard(call);
         this.ringing = group;
         this.ringAt = now;
         this.host.rings(group, from);
      }

      if (came) {
         this.host.changed();
      }
   }

   private void fewer(String group, Talk t) {
      boolean empty = t.there.isEmpty();
      if (group.equals(this.in)) {
         this.host.with(List.copyOf(t.there.keySet()));
         if (empty && this.met) {
            // Alone again.
            this.in = null;
            this.voices.clear();
            this.host.out();
            this.host.over(group);
         }
      } else if (group.equals(this.ringing) && empty) {
         this.ringing = null;
         this.host.over(group);
      }

      if (empty && !group.equals(this.in)) {
         this.talks.remove(group);
      }

      this.host.changed();
   }

   /** What the page says of the connection to one of them. */
   synchronized void voice(UUID who, boolean on) {
      if (this.in != null) {
         boolean first = on && this.voices.isEmpty();
         if (on) {
            this.voices.add(who);
         } else {
            this.voices.remove(who);
         }

         if (first) {
            this.host.begun();
         }
      }
   }

   /** There is a link to them from now on. */
   synchronized void linked(UUID who, long now) {
      if (this.in != null && this.host.others(this.in).contains(who)) {
         this.sayOn(who, now);
      }
   }

   private void beat(long now) {
      this.beatAt = now;
      for (UUID who : this.host.others(this.in)) {
         if (this.host.linked(who)) {
            this.sayOn(who, now);
         }
      }
   }

   private void dial(UUID who, long now, long every) {
      Long at = this.dialed.get(who);
      if (!this.host.linked(who) && (at == null || now - at >= every)) {
         this.dialed.put(who, now);
         this.host.dial(who);
      }
   }

   /** Looks for those who are not there yet: as long as it rings for all, later only for who is in the call. */
   private void call(long now) {
      Talk t = this.talks.get(this.in);
      for (UUID who : this.host.others(this.in)) {
         if (now - t.since < RING_MS || t.there.containsKey(who)) {
            this.dial(who, now, DIAL_MS);
         }
      }
   }

   /** Every second or so. */
   synchronized void tick(long now) {
      for (String group : new ArrayList<>(this.talks.keySet())) {
         Talk t = this.talks.get(group);
         List<UUID> may = this.host.others(group);
         if (t.there.entrySet().removeIf(e -> now - e.getValue() > GONE_MS || !may.contains(e.getKey()))) {
            this.voices.retainAll(t.there.keySet());
            this.fewer(group, t);
         }
      }

      if (this.ringing != null && now - this.ringAt > RING_MS) {
         String group = this.ringing;
         this.ringing = null;
         this.host.over(group);
      }

      if (this.in != null) {
         if (now - this.beatAt >= BEAT_MS) {
            this.beat(now);
         }

         this.call(now);
      }
   }
}
