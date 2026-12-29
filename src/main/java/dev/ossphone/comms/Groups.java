package dev.ossphone.comms;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.ossphone.SafeFile;
import dev.ossphone.os.Lang;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Groups of friends who call each other together. Whoever makes a group is its owner and the only one who changes it; the
 * others are asked, and are in it once they said yes. Not all of them have to be friends: the owner, who is everybody's
 * friend, signs a list with the key of each, and by that list the others know each other's phones. Being on the list opens
 * nothing but the calls of the group ({@link GroupCalls}), and only for those who said yes.
 *
 * <p>Any member hands the newest list on to the next, so nobody has to wait for the owner to be there.
 */
public final class Groups {
   /** With the owner. Everybody in a call sends their voice to everybody else. */
   public static final int MOST = 8;
   private static final int MOST_GROUPS = 40;
   private static final int MOST_NAME = 30;
   private static final long AGAIN_MS = 60_000L;
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

   /** The phone around it. None of these may call back in here at once: the lock of this is held. */
   interface Host {
      UUID me();

      String myName();

      Identity identity();

      boolean friend(UUID who);

      boolean blocked(UUID who);

      /** What we call them, or null if we don't know them. */
      String name(UUID who);

      /** The key a friend showed, or null. */
      String key(UUID who);

      /** There is a link to them, and we know that it is them. */
      boolean linked(UUID who);

      void send(UUID who, JsonObject d);

      /** Connects to a friend. */
      void dial(UUID who);

      /** We are not in this group any more; called without the lock. */
      void left(String group);

      void notify(String title, String body);

      void changed();
   }

   public static final class Member {
      public String uuid;
      public String name;
      /** Their identity key, as the owner knows it. */
      public String key;
      /** They said yes. */
      public boolean in;

      public UUID id() {
         return UUID.fromString(this.uuid);
      }
   }

   public static final class Group {
      public String id;
      public String name;
      public String owner;
      public int rev;
      public List<Member> members = new ArrayList<>();
      /** We said yes; always so in our own. */
      public boolean joined;
      /** The owner has deleted it: kept until everybody heard of that. */
      boolean gone;
      String ownerKey;
      /** The list as the owner signed it. */
      String text;
      String sig;
      /** Only in our own: who has not confirmed the newest list yet. */
      Set<String> untold = new LinkedHashSet<>();

      public boolean mine(UUID me) {
         return me != null && me.toString().equals(this.owner);
      }

      public Member member(UUID who) {
         for (Member m : this.members) {
            if (m.uuid.equals(who.toString())) {
               return m;
            }
         }

         return null;
      }
   }

   private static final class Book {
      List<Group> groups = new ArrayList<>();
      /** Groups we have left, and their owners, who do not know yet. */
      Map<String, String> left = new LinkedHashMap<>();
   }

   private final Host host;
   private final Path file;
   private Book book;
   private int changes;
   private final Map<UUID, Long> dialed = new ConcurrentHashMap<>();

   Groups(Host host, Path file) {
      this.host = host;
      this.file = file;
   }

   private Book book() {
      if (this.book == null) {
         this.book = SafeFile.read(this.file, s -> GSON.fromJson(s, Book.class));
         if (this.book == null) {
            this.book = new Book();
         }
      }

      return this.book;
   }

   private void save() {
      this.changes++;
      try {
         SafeFile.write(this.file, GSON.toJson(this.book()));
      } catch (Exception e) {
         Comms.LOGGER.warn("OSS Phone: could not save the groups", e);
      }

      this.host.changed();
   }

   /** Another number whenever something changed. */
   synchronized int changes() {
      return this.changes;
   }

   // ------------------------------------------------------------ for the apps

   /** Those we are in, and those we are asked to join: these first. */
   public synchronized List<Group> all() {
      List<Group> out = new ArrayList<>();
      for (Group g : this.book().groups) {
         if (!g.gone && !g.joined) {
            out.add(g);
         }
      }

      for (Group g : this.book().groups) {
         if (!g.gone && g.joined) {
            out.add(g);
         }
      }

      return out;
   }

   /** Null if there is none (any more). */
   public synchronized Group get(String id) {
      for (Group g : this.book().groups) {
         if (g.id.equals(id) && !g.gone) {
            return g;
         }
      }

      return null;
   }

   /** So many groups wait for our yes. */
   public synchronized int invitations() {
      return (int)this.book().groups.stream().filter(g -> !g.gone && !g.joined).count();
   }

   /** How somebody in a group is called here. */
   public synchronized String name(UUID who) {
      String known = this.host.name(who);
      if (known != null) {
         return known;
      }

      for (Group g : this.book().groups) {
         Member m = g.member(who);
         if (m != null) {
            return m.name;
         }
      }

      return who.toString().substring(0, 8);
   }

   private static String clean(String name, int most) {
      String s = name == null ? "" : name.replaceAll("\\p{C}", "").strip();
      return s.length() <= most ? s : s.substring(0, s.offsetByCodePoints(0, Math.min(most, s.codePointCount(0, s.length()))));
   }

   /** A new group of ours; null if we have too many. */
   public synchronized Group create(String name, List<UUID> friends) {
      if (this.host.me() == null || this.book().groups.size() >= MOST_GROUPS) {
         return null;
      }

      Group g = new Group();
      g.id = UUID.randomUUID().toString().replace("-", "");
      g.name = clean(name, MOST_NAME);
      if (g.name.isEmpty()) {
         g.name = clean(this.host.myName(), MOST_NAME);
      }

      g.owner = this.host.me().toString();
      g.joined = true;
      Member me = new Member();
      me.uuid = g.owner;
      me.name = this.host.myName();
      me.in = true;
      g.members.add(me);
      friends.forEach(f -> this.put(g, f));
      this.book().groups.add(g);
      this.publish(g);
      return g;
   }

   private boolean put(Group g, UUID friend) {
      if (g.members.size() >= MOST || g.member(friend) != null || !this.host.friend(friend)) {
         return false;
      }

      Member m = new Member();
      m.uuid = friend.toString();
      m.name = this.host.name(friend);
      m.key = this.host.key(friend);
      g.members.add(m);
      return true;
   }

   private Group own(String id) {
      Group g = this.get(id);
      return g != null && g.mine(this.host.me()) ? g : null;
   }

   public synchronized void add(String id, List<UUID> friends) {
      Group g = this.own(id);
      if (g != null) {
         boolean any = false;
         for (UUID f : friends) {
            any |= this.put(g, f);
         }

         if (any) {
            this.publish(g);
         }
      }
   }

   public synchronized void remove(String id, UUID who) {
      Group g = this.own(id);
      if (g != null && !who.equals(this.host.me()) && g.members.removeIf(m -> m.uuid.equals(who.toString()))) {
         g.untold.add(who.toString());
         this.publish(g);
      }
   }

   public synchronized void rename(String id, String name) {
      Group g = this.own(id);
      String to = clean(name, MOST_NAME);
      if (g != null && !to.isEmpty() && !to.equals(g.name)) {
         g.name = to;
         this.publish(g);
      }
   }

   /** Yes to an invitation. */
   public synchronized void join(String id) {
      Group g = this.get(id);
      if (g != null && !g.joined) {
         g.joined = true;
         this.save();
         this.answer(g);
      }
   }

   /** Out of a group, or no to an invitation; our own is deleted for everybody. */
   public void leave(String id) {
      synchronized (this) {
         Group g = this.get(id);
         if (g == null) {
            return;
         }

         if (g.mine(this.host.me())) {
            g.gone = true;
            g.members.forEach(m -> g.untold.add(m.uuid));
            g.members.clear();
            this.publish(g);
         } else {
            this.book().groups.remove(g);
            this.book().left.put(g.id, g.owner);
            this.save();
            this.out(g.id, UUID.fromString(g.owner));
         }
      }

      this.host.left(id);
   }

   /** Somebody is found under another id. Those in the groups of others are put right by their owners. */
   synchronized void moved(UUID from, UUID to) {
      for (Group g : List.copyOf(this.book().groups)) {
         Member m = g.mine(this.host.me()) ? g.member(from) : null;
         if (m != null) {
            if (g.member(to) == null) {
               m.uuid = to.toString();
               m.key = this.host.key(to);
            } else {
               g.members.remove(m);
            }

            g.untold.remove(from.toString());
            this.publish(g);
         }
      }
   }

   // ------------------------------------------------------------ who may come near

   /** All who may connect to us for a group's calls. */
   synchronized Set<UUID> near() {
      Set<UUID> all = new HashSet<>();
      for (Group g : this.book().groups) {
         if (!g.gone && g.joined) {
            for (Member m : g.members) {
               if (m.in && m.key != null && !m.id().equals(this.host.me()) && !this.host.blocked(m.id())) {
                  all.add(m.id());
               }
            }
         }
      }

      return all;
   }

   /** Somebody with this key is in a group with us. {@code account}: they showed the Minecraft account, whatever the key. */
   synchronized boolean knows(UUID who, String key, boolean account) {
      if (this.host.blocked(who)) {
         return false;
      }

      for (Group g : this.book().groups) {
         Member m = g.gone || !g.joined ? null : g.member(who);
         if (m != null && m.in && m.key != null && (account || m.key.equals(key))) {
            return true;
         }
      }

      return false;
   }

   /** The members of a group we are in who said yes, without us. */
   synchronized List<UUID> others(String id) {
      List<UUID> all = new ArrayList<>();
      Group g = this.get(id);
      if (g != null && g.joined) {
         for (Member m : g.members) {
            if (m.in && !m.id().equals(this.host.me()) && !this.host.blocked(m.id())) {
               all.add(m.id());
            }
         }
      }

      return all;
   }

   // ------------------------------------------------------------ the list goes round

   private void sign(Group g) {
      JsonObject o = new JsonObject();
      o.addProperty("id", g.id);
      o.addProperty("name", g.name);
      o.addProperty("owner", g.owner);
      o.addProperty("rev", g.rev);
      o.addProperty("gone", g.gone);
      JsonArray all = new JsonArray();
      for (Member m : g.members) {
         JsonObject e = new JsonObject();
         e.addProperty("id", m.uuid);
         e.addProperty("name", m.name);
         if (m.key != null) {
            e.addProperty("key", m.key);
         }

         e.addProperty("in", m.in);
         all.add(e);
      }

      o.add("members", all);
      g.text = o.toString();
      try {
         g.sig = this.host.identity().signText(signed(g.text));
      } catch (Exception e) {
         Comms.LOGGER.warn("OSS Phone: could not sign a group", e);
      }
   }

   private static String signed(String text) {
      return "ossphone-group|" + text;
   }

   /** Our own group is another one now: signs it anew, and tells whoever is there. */
   private void publish(Group g) {
      g.rev++;
      g.ownerKey = this.host.identity().publicKey();
      Member me = g.member(this.host.me());
      if (me != null) {
         me.key = g.ownerKey;
      }

      this.sign(g);
      g.members.forEach(m -> g.untold.add(m.uuid));
      g.untold.remove(g.owner);
      if (g.gone && g.untold.isEmpty()) {
         this.book().groups.remove(g);
      }

      this.save();
      for (String s : List.copyOf(g.untold)) {
         UUID who = UUID.fromString(s);
         if (this.host.linked(who)) {
            this.give(who, g);
         } else if (this.host.friend(who)) {
            this.dialed.put(who, System.currentTimeMillis());
            this.host.dial(who);
         }
      }
   }

   private static JsonObject word(String what, String id) {
      JsonObject o = new JsonObject();
      o.addProperty("k", "group");
      o.addProperty("w", what);
      o.addProperty("id", id);
      return o;
   }

   private void give(UUID who, Group g) {
      if (g.text != null && g.sig != null) {
         JsonObject o = word("list", g.id);
         o.addProperty("text", g.text);
         o.addProperty("sig", g.sig);
         this.host.send(who, o);
      }
   }

   private void answer(Group g) {
      UUID owner = UUID.fromString(g.owner);
      if (this.host.linked(owner)) {
         this.host.send(owner, word("in", g.id));
      } else {
         this.host.dial(owner);
      }
   }

   private void out(String id, UUID owner) {
      if (this.host.linked(owner)) {
         this.host.send(owner, word("out", id));
      } else {
         this.host.dial(owner);
      }
   }

   /** Our yes has not come to the owner yet. */
   private boolean unanswered(Group g) {
      Member me = g.joined && !g.gone && !g.mine(this.host.me()) ? g.member(this.host.me()) : null;
      return me != null && !me.in;
   }

   /** A link to somebody is good from now on: both say what the other may have missed. */
   synchronized void linked(UUID who) {
      String s = who.toString();
      for (Group g : List.copyOf(this.book().groups)) {
         Member m = g.member(who);
         if (g.mine(this.host.me())) {
            String key = this.host.key(who);
            if (m != null && key != null && !key.equals(m.key) && this.host.friend(who)) {
               // Their first link, or they have a new key.
               m.key = key;
               this.publish(g);
            } else if (m != null || g.untold.contains(s)) {
               this.give(who, g);
            }
         } else if (this.unanswered(g) && g.owner.equals(s)) {
            this.host.send(who, word("in", g.id));
         } else if (g.joined && m != null && m.in) {
            this.give(who, g);
         }
      }

      this.book().left.forEach((id, owner) -> {
         if (owner.equals(s)) {
            this.host.send(who, word("out", id));
         }
      });
   }

   /** Now and then, while we are online: looks for one of those who have to hear something. */
   synchronized void tick(long now) {
      Set<UUID> wanted = new LinkedHashSet<>();
      for (Group g : this.book().groups) {
         g.untold.forEach(s -> wanted.add(UUID.fromString(s)));
         if (this.unanswered(g)) {
            wanted.add(UUID.fromString(g.owner));
         }
      }

      this.book().left.values().forEach(s -> wanted.add(UUID.fromString(s)));
      for (UUID who : wanted) {
         if (this.host.friend(who) && !this.host.blocked(who) && !this.host.linked(who) && now - this.dialed.getOrDefault(who, 0L) >= AGAIN_MS) {
            this.dialed.put(who, now);
            this.host.dial(who);
            return;
         }
      }
   }

   /** {@code friend}: from a friend; else from somebody who is only in a group with us, who may hand on lists and no more. */
   void onData(UUID from, JsonObject d, boolean friend) {
      String id = d.get("id").getAsString();
      String gone = null;
      synchronized (this) {
         switch (d.get("w").getAsString()) {
            case "list" -> gone = this.onList(from, id, d.get("text").getAsString(), d.get("sig").getAsString(), friend);
            case "got" -> {
               Group g = this.find(id);
               if (g != null && g.mine(this.host.me()) && d.get("rev").getAsInt() == g.rev && g.untold.remove(from.toString())) {
                  if (g.gone && g.untold.isEmpty()) {
                     this.book().groups.remove(g);
                  }

                  this.save();
               }
            }
            case "in" -> {
               Group g = this.find(id);
               if (friend && g != null && g.mine(this.host.me())) {
                  Member m = g.member(from);
                  if (m != null && !m.in) {
                     m.in = true;
                     m.key = this.host.key(from);
                     this.publish(g);
                     this.host.notify(g.name, Lang.f("{} joined the group", this.name(from)));
                  } else {
                     this.give(from, g);
                  }
               }
            }
            case "out" -> {
               Group g = this.find(id);
               if (friend && g != null && g.mine(this.host.me()) && g.members.removeIf(m -> m.uuid.equals(from.toString()))) {
                  this.publish(g);
               }

               if (g == null || g.mine(this.host.me())) {
                  if (g != null) {
                     g.untold.remove(from.toString());
                  }

                  this.host.send(from, word("bye", id));
               }
            }
            case "bye" -> {
               if (from.toString().equals(this.book().left.get(id))) {
                  this.book().left.remove(id);
                  this.save();
               }
            }
            default -> {
            }
         }
      }

      if (gone != null) {
         this.host.left(gone);
      }
   }

   private Group find(String id) {
      for (Group g : this.book().groups) {
         if (g.id.equals(id)) {
            return g;
         }
      }

      return null;
   }

   private void got(UUID to, Group g) {
      JsonObject o = word("got", g.id);
      o.addProperty("rev", g.rev);
      this.host.send(to, o);
   }

   /** Null if that is no list as it has to be. */
   private static Group read(String id, String text) {
      try {
         JsonObject o = JsonParser.parseString(text).getAsJsonObject();
         Group g = new Group();
         g.id = o.get("id").getAsString();
         g.name = clean(o.get("name").getAsString(), MOST_NAME);
         g.owner = UUID.fromString(o.get("owner").getAsString()).toString();
         g.rev = o.get("rev").getAsInt();
         g.gone = o.get("gone").getAsBoolean();
         Set<String> seen = new HashSet<>();
         for (JsonElement e : o.getAsJsonArray("members")) {
            JsonObject m = e.getAsJsonObject();
            Member one = new Member();
            one.uuid = UUID.fromString(m.get("id").getAsString()).toString();
            one.name = clean(m.get("name").getAsString(), 32);
            one.key = m.has("key") ? m.get("key").getAsString() : null;
            one.in = m.get("in").getAsBoolean();
            if (!seen.add(one.uuid)) {
               return null;
            }

            g.members.add(one);
         }

         return g.id.equals(id) && id.matches("[0-9a-f]{32}") && !g.name.isEmpty() && g.members.size() <= MOST ? g : null;
      } catch (RuntimeException e) {
         return null;
      }
   }

   /** Returns the id of a group we are not in any more. */
   private String onList(UUID from, String id, String text, String sig, boolean friend) {
      Group now = text.length() > 12_000 ? null : read(id, text);
      if (now == null) {
         return null;
      }

      boolean owner = friend && from.toString().equals(now.owner);
      String me = this.host.me().toString();
      Group had = this.find(id);
      if (now.owner.equals(me)) {
         // An old list of a group of ours.
         if (had == null) {
            // We know nothing of it any more (deleted long ago, or the phone's data is gone): then it is over for all.
            had = now;
            had.gone = true;
            had.members.clear();
            had.rev++;
            this.sign(had);
         }

         if (had.rev >= now.rev) {
            this.give(from, had);
         }

         return null;
      }

      if (this.book().left.containsKey(id)) {
         if (owner) {
            this.host.send(from, word("out", id));
         }

         return null;
      }

      String key = had != null ? had.ownerKey : owner ? this.host.key(from) : null;
      boolean good = key != null && Identity.verifyText(key, sig, signed(text));
      if (!good && owner && had != null) {
         // The owner has a new key, and we have checked that on the link already.
         key = this.host.key(from);
         good = key != null && Identity.verifyText(key, sig, signed(text));
      }

      if (!good) {
         return null;
      }

      now.ownerKey = key;
      now.text = text;
      now.sig = sig;
      Member mine = now.member(this.host.me());
      if (had == null) {
         if (owner && mine != null && !now.gone) {
            if (this.book().groups.size() >= MOST_GROUPS) {
               return null;
            }

            this.book().groups.add(now);
            this.save();
            this.host.notify(now.name, Lang.f("{} invites you to this group", this.name(from)));
         }

         if (owner) {
            this.got(from, now);
         }

         return null;
      }

      if (now.rev < had.rev) {
         this.give(from, had);
         return null;
      }

      if (now.rev > had.rev || !now.text.equals(had.text)) {
         int at = this.book().groups.indexOf(had);
         if (now.gone || mine == null) {
            this.book().groups.remove(at);
            this.save();
            if (had.joined) {
               this.host.notify(had.name, Lang.t(now.gone ? "This group was deleted" : "You were removed from this group"));
            }

            if (owner) {
               this.got(from, now);
            }

            return id;
         }

         // Our yes may still be on its way; and whoever is said to be in it by the owner has said yes.
         now.joined = had.joined || mine.in;
         this.book().groups.set(at, now);
         this.save();
         if (owner && this.unanswered(now)) {
            this.host.send(from, word("in", id));
         }
      }

      if (owner) {
         this.got(from, now);
      }

      return null;
   }
}
