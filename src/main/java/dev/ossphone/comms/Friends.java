package dev.ossphone.comms;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Nobody calls or writes before both sides said yes. Each phone has its own yes for the other (a contact in the
 * {@link CommsStore}); whoever has not got it gets no connection, and so can neither ring here nor see our address. What
 * gets through is a signed note: "ask" (we want to be friends), "yes" (you may), "no" (we take the question back) and
 * "got" (it arrived, which says nothing about the answer).
 */
final class Friends {
   /** The phone around it. */
   interface Host {
      CommsStore store();

      Identity identity();

      /** Our name on the network. */
      String id();

      String name();

      /** Our proof of the Minecraft account, or null. */
      JsonObject proof();

      AccountProof accounts();

      boolean onlyAccounts();

      /** A note to somebody, by their name on the network. */
      void note(String to, String note);

      /** Connects to a friend. */
      void dial(UUID friend);

      /** Tries somebody who does not know such notes: a phone from before 0.9. */
      void dialOld(UUID who);

      /** A server says somebody is found under another id. */
      void moved(UUID shown, JsonObject note);

      /** The name a server's list or Mojang has for them; not called if there is none. */
      void lookUp(UUID who, Consumer<String> done);

      /** Our yes to somebody is new: an open connection to them may be used from now on. */
      void befriended(UUID who);

      void keyChanged(UUID who, String key);

      void notify(String title, String body);

      void changed();
   }

   /** Until we ask again: while nothing came back at all, and when their phone has the question already. */
   private static final long AGAIN_MS = 60_000L;
   private static final long WAITING_MS = 600_000L;
   /** Without a sign for that long it is an older phone, or nobody is there. */
   private static final long OLD_MS = 8_000L;
   /** Fewer than these come one by one; more are told of together, once a minute. */
   private static final int SINGLE = 4;
   private static final long TOGETHER_MS = 60_000L;

   private static final class Asked {
      long at;
      String nonce = "";
      boolean answered;
      boolean triedOld;
   }

   private final Host host;
   private final Map<UUID, Asked> asked = new ConcurrentHashMap<>();
   private long toldAt = -TOGETHER_MS;

   Friends(Host host) {
      this.host = host;
   }

   // ------------------------------------------------------------ the player

   /** Adds somebody: a friend at once if they asked us, else they are asked. True if they are a friend now. */
   boolean add(UUID id, String name) {
      CommsStore store = this.host.store();
      if (store.friend(id)) {
         return true;
      }

      if (store.request(id) != null) {
         this.accept(id);
         return true;
      }

      store.ensure(id, name);
      this.asked.remove(store.now(id));
      this.host.changed();
      return false;
   }

   void accept(UUID id) {
      CommsStore store = this.host.store();
      CommsStore.Request r = store.take(id);
      if (r == null) {
         return;
      }

      store.befriend(id, r.name);
      if (r.key != null) {
         store.met(id, r.name, r.key, r.account);
      }

      this.host.befriended(id);
      this.say(store.now(id), "yes", null);
      if (r.key == null) {
         // Too old to understand that, but it lets us connect.
         this.host.dial(id);
      }

      this.host.changed();
   }

   /** They are not told, and asking again does not show for a week. */
   void decline(UUID id, long now) {
      this.host.store().decline(id, now);
      this.host.changed();
   }

   /** Before they are taken out of the contacts: whoever was only asked is not asked any more. */
   void removed(UUID id) {
      CommsStore store = this.host.store();
      CommsStore.Contact c = store.contact(id);
      if (c != null && !c.isFriend()) {
         this.say(store.now(id), "no", null);
      }

      this.asked.remove(store.now(id));
   }

   // ------------------------------------------------------------ asking

   /** While we are online: one question at a time, to those who have not answered. */
   void tick(long now) {
      CommsStore store = this.host.store();
      for (CommsStore.Contact c : store.contacts()) {
         UUID id = UUID.fromString(c.uuid);
         if (c.isFriend() || store.blocked(id)) {
            continue;
         }

         Asked a = this.asked.get(id);
         if (a == null || now - a.at >= (a.answered ? WAITING_MS : AGAIN_MS)) {
            a = new Asked();
            a.at = now;
            a.nonce = Identity.nonce();
            this.asked.put(id, a);
            this.say(id, "ask", a.nonce);
            return;
         }

         if (!a.answered && !a.triedOld && now - a.at >= OLD_MS) {
            a.triedOld = true;
            this.host.dialOld(id);
            return;
         }
      }
   }

   /** We were away: whom we asked may have answered meanwhile. */
   void again() {
      this.asked.clear();
   }

   private static String text(String what, String nonce, String from, String to, String name) {
      return "ossphone-friend|" + what + "|" + nonce + "|" + from + "|" + to + "|" + name;
   }

   private void say(UUID to, String what, String nonce) {
      String at = Comms.id(to);
      String n = nonce == null ? "" : nonce;
      JsonObject o = new JsonObject();
      o.addProperty("w", what);
      o.addProperty("n", n);
      o.addProperty("name", this.host.name());
      o.addProperty("pub", this.host.identity().publicKey());
      if (this.host.proof() != null) {
         o.add("account", this.host.proof());
      }

      if (this.host.identity().before() != null) {
         o.add("was", this.host.identity().before());
      }

      try {
         o.addProperty("sig", this.host.identity().signText(text(what, n, this.host.id(), at, this.host.name())));
         this.host.note(at, o.toString());
      } catch (Exception e) {
         Comms.LOGGER.warn("OSS Phone: could not sign a note", e);
      }
   }

   // ------------------------------------------------------------ what comes in

   /** A note from {@code from}, which is only what the network calls them until the signature is checked. */
   void onNote(UUID from, String note, long now) {
      JsonObject o = JsonParser.parseString(note).getAsJsonObject();
      String what = o.get("w").getAsString();
      if (what.equals("got")) {
         Asked a = this.asked.get(from);
         if (a != null && !a.nonce.isEmpty() && a.nonce.equals(o.get("re").getAsString())) {
            a.answered = true;
         }

         return;
      }

      if (what.equals("moved")) {
         this.onMoved(from, o);
         return;
      }

      String key = o.get("pub").getAsString();
      String name = o.get("name").getAsString();
      if (!Identity.verifyText(key, o.get("sig").getAsString(), text(what, o.get("n").getAsString(), Comms.id(from), this.host.id(), name))) {
         Comms.LOGGER.warn("OSS Phone: a note of {} is not signed by them", from);
         return;
      }

      CommsStore store = this.host.store();
      if (what.equals("no")) {
         CommsStore.Request r = store.request(from);
         if (r != null && key.equals(r.key)) {
            store.take(from);
            this.host.changed();
         }

         return;
      }

      boolean ask = what.equals("ask");
      if (!ask && !what.equals("yes")) {
         return;
      }

      boolean account = o.has("account") && o.get("account").isJsonObject() && this.host.accounts().check(o.getAsJsonObject("account"), from, key);
      CommsStore.Contact c = store.contact(from);
      if (store.blocked(from) || c == null) {
         if (ask) {
            this.got(from, o);
            this.wants(from, name, key, account, true, now);
         }

         return;
      }

      if (c.key != null && !c.key.equals(key) && !account) {
         if (!Identity.handedOver(o, c.key, key)) {
            this.host.keyChanged(from, key);
            return;
         }

         store.renewed(from, key);
      }

      this.yes(from, key, account);
      if (ask) {
         this.say(store.now(from), "yes", null);
      } else {
         this.host.dial(from);
      }
   }

   private void got(UUID to, JsonObject question) {
      JsonObject o = new JsonObject();
      o.addProperty("w", "got");
      o.add("re", question.get("n"));
      this.host.note(Comms.id(to), o.toString());
   }

   /** Only who got our question knows its number: nobody else can send us somewhere. */
   private void onMoved(UUID from, JsonObject o) {
      JsonObject d = o.getAsJsonObject("d");
      UUID shown = Comms.uuid(d.get("shown").getAsString());
      Asked a = shown == null ? null : this.asked.get(shown);
      if (a != null && !a.nonce.isEmpty() && a.nonce.equals(o.get("re").getAsString()) && Comms.id(from).equals(d.get("id").getAsString())) {
         this.asked.remove(shown);
         this.host.moved(shown, d);
      }
   }

   /** Somebody we have among the contacts wants it too. */
   void yes(UUID who, String key, boolean account) {
      CommsStore store = this.host.store();
      boolean was = store.friend(who);
      if (was) {
         return;
      }

      String name = store.contact(who).name;
      store.met(who, name, key, account);
      this.asked.remove(store.now(who));
      this.host.befriended(who);
      this.host.notify(store.name(who), dev.ossphone.os.Lang.t("You are now friends"));
      this.host.changed();
   }

   /**
    * Somebody we do not know wants to be a friend. {@code asks}: they said so now; else their phone only tried to reach
    * us, as those from before 0.9 do, and those of friends we have removed.
    */
   void wants(UUID who, String name, String key, boolean account, boolean asks, long now) {
      CommsStore store = this.host.store();
      if (store.blocked(who) || store.declined(who, now) || !asks && store.left(who) || !account && this.host.onlyAccounts()) {
         return;
      }

      String clean = name == null ? "" : name.replaceAll("\\p{C}", "").strip();
      if (clean.isEmpty()) {
         clean = who.toString().substring(0, 8);
      } else if (clean.length() > 32) {
         clean = clean.substring(0, 32);
      }

      boolean first = store.asked(who, clean, key, account, now);
      this.host.changed();
      if (!first) {
         return;
      }

      int n = store.requests().size();
      if (n < SINGLE) {
         this.host.notify(clean, dev.ossphone.os.Lang.t("Wants to add you as a friend"));
      } else if (now - this.toldAt >= TOGETHER_MS) {
         this.toldAt = now;
         this.host.notify(dev.ossphone.os.Lang.t("Friend Requests"), dev.ossphone.os.Lang.f("{} people want to be your friend", n));
      }

      // The name in a note is what they say; the account has only one.
      this.host.lookUp(who, real -> {
         store.named(who, real);
         this.host.changed();
      });
   }

   /** The page turned somebody away who tried to connect. */
   void onStranger(UUID who, long now) {
      CommsStore store = this.host.store();
      if (store.contact(who) == null && store.request(who) == null && !store.blocked(who) && !store.left(who) && !store.declined(who, now) && !this.host.onlyAccounts()) {
         this.host.lookUp(who, name -> this.wants(who, name, null, false, false, System.currentTimeMillis()));
      }
   }
}
