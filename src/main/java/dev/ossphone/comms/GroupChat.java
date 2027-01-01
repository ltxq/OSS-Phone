package dev.ossphone.comms;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.ossphone.SafeFile;
import dev.ossphone.os.Emoji;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * What is written in a group. Not all of its people know each other, and seldom are all of them there at once, so everybody
 * carries: who has a message hands it on to those it is for and who have not said that they have it. Whoever wrote it signs
 * it, together with whom it is for; the key for that is in the group's list ({@link Groups}), so nobody who carries it can
 * change a word. A photo or a voice comes, like in other chats, piece by piece from somebody who has it ({@link PhotoPost}).
 *
 * <p>The chat itself is in the {@link CommsStore}, under {@link #room}. Here is only what still has to go out.
 */
public final class GroupChat {
   /** One message of a link takes up to 16 KB. */
   private static final int MOST_TEXT = 14_000;
   private static final int MOST_WAITING = 400;
   /** Not carried any further after this. */
   static final long KEEP_MS = 14L * 24 * 60 * 60 * 1000;
   /** So long others wait before they hand something on: mostly whoever wrote it has done it by then. */
   static final long CARRY_MS = 4_000L;
   static final long AGAIN_MS = 20_000L;
   private static final long DIAL_MS = 60_000L;
   private static final long NEXT_DIAL_MS = 5_000L;
   private static final int AT_ONCE = 20;
   static final int QUOTE = 160;
   private static final Gson GSON = new GsonBuilder().create();

   /** The phone around it. None of these may call back in here at once: the lock of this is held. */
   interface Host {
      UUID me();

      Identity identity();

      Groups groups();

      CommsStore store();

      boolean linked(UUID who);

      void send(UUID who, JsonObject d);

      void dial(UUID who);

      /** A new message that can be read now. */
      void came(UUID room, CommsStore.Message m);

      /** {@code by} put an emoji on a message of ours. */
      void marked(UUID room, UUID by, String emoji);

      /** The photo of this message has to be fetched from {@code from}. */
      void fetch(UUID from, UUID room, String id, CommsStore.Photo photo);

      void changed();
   }

   /** Something signed that goes round: a message, or an emoji on one. */
   private static final class Item {
      String group;
      String id;
      String by;
      long at;
      String raw;
      String sig;
      /** Those who have not said yet that they have it. */
      Set<String> need = new LinkedHashSet<>();
      /** When it was given to whom last, and since when it is here. */
      transient Map<String, Long> given = new HashMap<>();
      transient long here;
      /** For an emoji: on which message. */
      String on;
      /** There is a photo or a voice with it. */
      boolean photo;
   }

   private static final class Book {
      List<Item> items = new ArrayList<>();
   }

   private final Host host;
   private final Path file;
   private Book book;
   private boolean dirty;
   private final Map<UUID, Long> dialed = new HashMap<>();
   private long dialedAt;

   GroupChat(Host host, Path file) {
      this.host = host;
      this.file = file;
   }

   /** Where the chat of a group is in the store. Made from its id, so that nobody can make a group that lands in the chat of a player. */
   public static UUID room(String group) {
      return UUID.nameUUIDFromBytes(("ossphone-group:" + group).getBytes(StandardCharsets.UTF_8));
   }

   private Book book() {
      if (this.book == null) {
         this.book = SafeFile.read(this.file, s -> GSON.fromJson(s, Book.class));
         if (this.book == null || this.book.items == null) {
            this.book = new Book();
         }

         this.book.items.removeIf(i -> i == null || i.raw == null || i.sig == null || i.need == null || i.by == null || i.id == null || i.group == null);
         this.book.items.forEach(i -> {
            i.given = new HashMap<>();
         });
      }

      return this.book;
   }

   private void save() {
      this.dirty = false;
      try {
         SafeFile.write(this.file, GSON.toJson(this.book()));
      } catch (Exception e) {
         Comms.LOGGER.warn("OSS Phone: could not save what waits for groups", e);
      }
   }

   // ------------------------------------------------------------ out

   private JsonObject base(String group, String id, long at, List<UUID> to) {
      JsonObject o = new JsonObject();
      o.addProperty("g", group);
      o.addProperty("id", id);
      o.addProperty("by", this.host.me().toString());
      o.addProperty("at", at);
      JsonArray all = new JsonArray();
      to.forEach(u -> all.add(u.toString()));
      o.add("to", all);
      return o;
   }

   private static String signed(String raw) {
      return "ossphone-group-message|" + raw;
   }

   private boolean put(JsonObject o, List<UUID> to, String on, long now) {
      Item i = new Item();
      i.raw = o.toString();
      try {
         i.sig = this.host.identity().signText(signed(i.raw));
      } catch (Exception e) {
         Comms.LOGGER.warn("OSS Phone: could not sign for a group", e);
         return false;
      }

      i.group = o.get("g").getAsString();
      i.id = o.get("id").getAsString();
      i.by = this.host.me().toString();
      i.at = o.get("at").getAsLong();
      i.here = now;
      i.on = on;
      to.forEach(u -> i.need.add(u.toString()));
      this.keep(i);
      this.save();
      this.pass(now);
      return true;
   }

   private void keep(Item i) {
      List<Item> all = this.book().items;
      if (all.size() >= MOST_WAITING) {
         // What others wrote goes first: they still have it themselves.
         String me = this.host.me().toString();
         Item old = all.stream().filter(x -> !x.by.equals(me)).findFirst().orElse(all.get(0));
         all.remove(old);
      }

      all.add(i);
      this.dirty = true;
   }

   /** Whom something written now is for. */
   public List<UUID> others(String group) {
      return this.host.groups().others(group);
   }

   /** Sends a message that is in the store already. False if there is nobody to send it to. */
   synchronized boolean send(String group, CommsStore.Message m, long now) {
      List<UUID> to = this.others(group);
      if (to.isEmpty()) {
         return false;
      }

      JsonObject o = this.base(group, m.id, m.at, to);
      o.addProperty("text", m.text);
      if (m.re != null) {
         JsonObject re = new JsonObject();
         re.addProperty("id", m.re.id);
         re.addProperty("by", m.re.by == null ? this.host.me().toString() : m.re.by);
         re.addProperty("text", m.re.text);
         o.add("re", re);
      }

      if (m.photo != null) {
         o.add(m.photo.secs > 0 ? "voice" : "photo", PhotoPost.describe(m.photo));
      }

      if (m.cover != null) {
         o.addProperty("cover", m.cover);
      }

      this.host.store().sentTo(room(group), m.id, to.size());
      return this.put(o, to, null, now);
   }

   /** Puts an emoji on a message ({@code null}: takes ours off). */
   synchronized void mark(String group, CommsStore.Message m, String emoji, long now) {
      String me = this.host.me().toString();
      String by = m.mine ? me : m.from;
      List<UUID> to = this.others(group);
      if (by == null || !this.host.store().markInRoom(room(group), m.id, by, me, me, emoji, now)) {
         return;
      }

      // Only the last one counts.
      String on = by + m.id;
      this.book().items.removeIf(i -> i.by.equals(me) && on.equals(i.on));
      if (!to.isEmpty()) {
         JsonObject o = this.base(group, Identity.nonce().substring(0, 16), now, to);
         o.addProperty("m", m.id);
         o.addProperty("mb", by);
         o.addProperty("e", emoji == null ? "" : emoji);
         this.put(o, to, on, now);
      }
   }

   /** It was deleted here before it went out. */
   synchronized void drop(String id) {
      String me = this.host.me().toString();
      if (this.book().items.removeIf(i -> i.by.equals(me) && i.id.equals(id))) {
         this.save();
      }
   }

   /** We are not in this group any more. */
   synchronized void left(String group) {
      if (this.book().items.removeIf(i -> i.group.equals(group))) {
         this.save();
      }
   }

   private static JsonObject word(String what, String group) {
      JsonObject o = new JsonObject();
      o.addProperty("k", "gchat");
      o.addProperty("w", what);
      o.addProperty("g", group);
      return o;
   }

   /** We are writing just now. */
   void typing(String group, boolean on) {
      for (UUID who : this.others(group)) {
         if (this.host.linked(who)) {
            JsonObject o = word("typing", group);
            o.addProperty("on", on);
            this.host.send(who, o);
         }
      }
   }

   /** Gives everybody who is there what they have not got yet. */
   private void pass(long now) {
      String me = this.host.me().toString();
      Map<String, Integer> given = new HashMap<>();
      for (Item i : this.book().items) {
         boolean ours = i.by.equals(me);
         if (!ours && i.photo && this.host.store().lacksPhoto(room(i.group), i.by, i.id)) {
            // They would ask us for what we don't have ourselves.
            continue;
         }

         for (String s : i.need) {
            Long at = i.given.get(s);
            if (at != null ? now - at < AGAIN_MS : !ours && now - i.here < CARRY_MS) {
               continue;
            }

            if (given.getOrDefault(s, 0) >= AT_ONCE || !this.host.linked(UUID.fromString(s))) {
               continue;
            }

            given.merge(s, 1, Integer::sum);
            i.given.put(s, now);
            JsonObject o = word("item", i.group);
            o.addProperty("raw", i.raw);
            o.addProperty("sig", i.sig);
            this.host.send(UUID.fromString(s), o);
         }
      }
   }

   /** A link to somebody is good from now on. */
   synchronized void linked(UUID who, long now) {
      String s = who.toString();
      this.book().items.forEach(i -> {
         if (i.need.contains(s)) {
            // Whoever comes back has missed it: no need to wait for the others.
            i.given.put(s, now - AGAIN_MS);
         }
      });
      this.pass(now);
   }

   /** About once a second while the phone is online. */
   synchronized void tick(long now) {
      Groups groups = this.host.groups();
      String me = this.host.me().toString();
      this.dirty |= this.book().items.removeIf(i -> {
         Groups.Group g = groups.get(i.group);
         if (g == null || !g.joined || now - i.at > KEEP_MS) {
            return true;
         }

         // Who is out of the group gets nothing any more.
         i.need.removeIf(s -> g.member(UUID.fromString(s)) == null);
         return i.need.isEmpty();
      });
      this.pass(now);
      if (this.dirty) {
         this.save();
      }

      if (now - this.dialedAt < NEXT_DIAL_MS) {
         return;
      }

      for (Item i : this.book().items) {
         for (String s : i.need) {
            UUID who = UUID.fromString(s);
            // What others wrote waits until its people come by themselves.
            if (i.by.equals(me) && !this.host.linked(who) && now - this.dialed.getOrDefault(who, 0L) >= DIAL_MS) {
               this.dialed.put(who, now);
               this.dialedAt = now;
               this.host.dial(who);
               return;
            }
         }
      }
   }

   /** The chat is on the screen: whoever could be there is asked for soon. */
   synchronized void look(String group, long now) {
      for (UUID who : this.others(group)) {
         if (!this.host.linked(who) && now - this.dialed.getOrDefault(who, 0L) >= DIAL_MS) {
            this.dialed.put(who, now);
            this.host.dial(who);
         }
      }
   }

   // ------------------------------------------------------------ in

   /** From somebody who is in a group with us; the link is theirs beyond doubt. */
   synchronized void onData(UUID from, JsonObject d, long now) {
      String group = d.get("g").getAsString();
      Groups.Group g = this.host.groups().get(group);
      if (g == null || !g.joined || g.member(from) == null) {
         return;
      }

      switch (d.get("w").getAsString()) {
         case "item" -> this.onItem(from, g, d.get("raw").getAsString(), d.get("sig").getAsString(), now);
         case "got" -> this.onGot(from, g, d.get("by").getAsString(), d.get("id").getAsString(), d.has("who") ? d.get("who").getAsString() : from.toString());
         default -> {
         }
      }
   }

   private Item find(String by, String id) {
      for (Item i : this.book().items) {
         if (i.id.equals(id) && i.by.equals(by)) {
            return i;
         }
      }

      return null;
   }

   private void onItem(UUID from, Groups.Group g, String raw, String sig, long now) {
      if (raw.length() > MOST_TEXT) {
         return;
      }

      JsonObject o = JsonParser.parseString(raw).getAsJsonObject();
      String id = o.get("id").getAsString();
      UUID by = UUID.fromString(o.get("by").getAsString());
      Groups.Member m = g.member(by);
      String me = this.host.me().toString();
      if (!id.matches("[0-9a-f]{16}") || !o.get("g").getAsString().equals(g.id) || m == null || m.key == null || by.toString().equals(me)
         || !Identity.verifyText(m.key, sig, signed(raw))) {
         // Perhaps the group's newest list has not come yet: they try again.
         return;
      }

      Set<String> to = new LinkedHashSet<>();
      for (JsonElement e : o.getAsJsonArray("to")) {
         to.add(UUID.fromString(e.getAsString()).toString());
      }

      if (!to.contains(me) || to.size() > Groups.MOST) {
         return;
      }

      long at = Math.min(o.get("at").getAsLong(), now);
      if (now - at > KEEP_MS || this.host.store().blocked(by)) {
         this.got(g, by.toString(), id);
         return;
      }

      Item i = this.find(by.toString(), id);
      UUID room = room(g.id);
      boolean mark = o.has("m");
      // What was here already has been handed on, too, or is being so.
      boolean known = !mark && this.host.store().inRoom(room, id) != null;
      if (mark) {
         String mb = UUID.fromString(o.get("mb").getAsString()).toString();
         String e = o.get("e").getAsString();
         String on = o.get("m").getAsString();
         boolean changed = (e.isEmpty() || Emoji.is(e)) && this.host.store().markInRoom(room, on, mb, by.toString(), me, e.isEmpty() ? null : e, at);
         known = !changed;
         if (changed) {
            if (mb.equals(me) && !e.isEmpty()) {
               this.host.marked(room, by, e);
            }

            this.host.changed();
         }
      } else if (!this.message(from, room, g, m, o, id, by, at)) {
         // Its picture is still to come; it is confirmed when that is here.
         this.carry(i, known, g, o, id, by, from, to, raw, sig, at, now);
         return;
      }

      this.carry(i, known, g, o, id, by, from, to, raw, sig, at, now);
      this.got(g, by.toString(), id);
   }

   /** False while its photo or voice is missing. */
   private boolean message(UUID from, UUID room, Groups.Group g, Groups.Member m, JsonObject o, String id, UUID by, long at) {
      CommsStore store = this.host.store();
      CommsStore.Message made = new CommsStore.Message();
      made.id = id;
      made.from = by.toString();
      made.at = at;
      made.photo = PhotoPost.read(o);
      String text = o.get("text").getAsString();
      made.text = made.photo == null ? text.substring(0, Math.min(2000, text.length())) : made.photo.secs > 0 ? "Voice message" : "Photo";
      made.cover = made.photo == null ? Comms.cover(o, text) : null;
      if (o.has("re") && o.get("re").isJsonObject()) {
         JsonObject re = o.getAsJsonObject("re");
         String who = UUID.fromString(re.get("by").getAsString()).toString();
         made.re = CommsStore.Quote.of(re.get("id").getAsString(), who.equals(this.host.me().toString()), who, re.get("text").getAsString());
      }

      store.room(room, g.id, g.name);
      if (store.addToRoom(room, made)) {
         if (made.photo == null) {
            this.host.came(room, made);
         }

         this.host.changed();
      }

      if (made.photo != null && store.lacksPhoto(room, by.toString(), id)) {
         this.host.fetch(from, room, id, made.photo);
         return false;
      }

      return true;
   }

   /** From now on we hand it on, too. */
   private void carry(Item i, boolean known, Groups.Group g, JsonObject o, String id, UUID by, UUID from, Set<String> to, String raw, String sig, long at, long now) {
      if (i != null) {
         this.dirty |= i.need.remove(from.toString());
         return;
      }

      if (known) {
         return;
      }

      Item n = new Item();
      n.group = g.id;
      n.id = id;
      n.by = by.toString();
      n.at = at;
      n.raw = raw;
      n.sig = sig;
      n.here = now;
      n.photo = o.has("photo") || o.has("voice");
      n.on = o.has("m") ? o.get("mb").getAsString() + o.get("m").getAsString() : null;
      n.need = to.stream().filter(s -> !s.equals(this.host.me().toString()) && !s.equals(from.toString()) && !s.equals(n.by)).collect(Collectors.toCollection(LinkedHashSet::new));
      if (n.on != null) {
         this.book().items.removeIf(x -> x.by.equals(n.by) && n.on.equals(x.on) && x.at < at);
      }

      if (!n.need.isEmpty()) {
         this.keep(n);
      }
   }

   /** Tells everybody who is there that we have it, so that nobody else sends it. */
   private void got(Groups.Group g, String by, String id) {
      this.say(g, by, id, this.host.me().toString());
   }

   private void say(Groups.Group g, String by, String id, String who) {
      JsonObject o = word("got", g.id);
      o.addProperty("by", by);
      o.addProperty("id", id);
      if (!who.equals(this.host.me().toString())) {
         o.addProperty("who", who);
         // For somebody else: only whoever wrote it wants to know.
         if (this.host.linked(UUID.fromString(by))) {
            this.host.send(UUID.fromString(by), o);
         }

         return;
      }

      for (Groups.Member m : g.members) {
         if (!m.uuid.equals(who) && this.host.linked(m.id())) {
            this.host.send(m.id(), o);
         }
      }
   }

   /** The photo of a message is here. */
   synchronized void photoCame(UUID room, String id) {
      for (Groups.Group g : this.host.groups().all()) {
         if (room(g.id).equals(room)) {
            CommsStore.Message m = this.host.store().inRoom(room, id);
            if (m != null && m.from != null) {
               this.got(g, m.from, id);
               if (!m.photo.broken) {
                  this.host.came(room, m);
               }
            }

            return;
         }
      }
   }

   private void onGot(UUID from, Groups.Group g, String by, String id, String who) {
      String me = this.host.me().toString();
      boolean theirs = who.equals(from.toString());
      if (by.equals(me) && g.member(UUID.fromString(who)) != null) {
         // What is said for others is good for the ticks beside a message; we go on until they say it themselves.
         this.host.store().arrived(room(g.id), id, who);
         this.host.changed();
      }

      Item i = this.find(by, id);
      if (i != null && theirs && i.need.remove(who)) {
         boolean byUs = i.given.remove(who) != null;
         this.dirty = true;
         if (byUs && !by.equals(me)) {
            this.say(g, by, id, who);
         }
      }
   }

   /** May this one have the photo of a message? Only those it was for. */
   synchronized boolean mayHave(UUID who, UUID room) {
      for (Groups.Group g : this.host.groups().all()) {
         if (g.joined && room(g.id).equals(room)) {
            Groups.Member m = g.member(who);
            return m != null && m.in;
         }
      }

      return false;
   }

   synchronized int waiting() {
      return this.book().items.size();
   }
}
