package dev.ossphone.comms;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import dev.ossphone.SafeFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Contacts, call history and chats, saved as JSON in the phone's data folder. Messages stay here until the other side
 * acknowledges them, so nothing is lost while one of the two is offline. All methods are synchronized on this.
 */
public final class CommsStore {
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
   private static final int MAX_CALLS = 100;

   public static final int PENDING = 0;
   public static final int SENT = 1;
   public static final int DELIVERED = 2;

   public static final class Contact {
      public String uuid;
      public String name;
      /** Identity key seen the first time (base64 SPKI), or null before the first verified link. */
      public String key;
      /** A different key the contact showed later; set until the user accepts it. */
      public String newKey;
      /** The key was shown to belong to the owner of the Minecraft account (see {@link AccountProof}). */
      public boolean account;
      /** What the player calls them, only here; null: by their own name. */
      public String nick;
      /** False: we asked them to be our friend, and they have not said yes. Null: from before friends were asked. */
      public Boolean friend;

      public boolean isFriend() {
         return Boolean.TRUE.equals(this.friend);
      }

      public String shown() {
         return this.nick != null ? this.nick : this.name;
      }
   }

   /** Somebody who wants to be our friend. */
   public static final class Request {
      public String uuid;
      public String name;
      /** Null: a phone from before there were requests, which only tried to reach us. */
      public String key;
      /** They showed that the Minecraft account is theirs. */
      public boolean account;
      public long at;
   }

   public static final class Call {
      public String uuid;
      public long at;
      public boolean out;
      public int seconds;
      public boolean missed;
      public boolean video;
      /** The group that called or was called, and its name then; {@link #uuid} is one of its people. */
      public String group;
      public String groupName;
   }

   public static final class Message {
      public String id;
      public boolean mine;
      public String text;
      public long at;
      public int status;
      /** Null for text. */
      public Photo photo;
      /** With a link to a clip: a very small JPEG of it in Base64, or null. */
      public String cover;
      /** What each side put on the message (one emoji), or null. */
      public String myMark;
      public String theirMark;
      /** The other side may not know of my mark yet. */
      public boolean markWaits;
      /** What this answers, or null. */
      public Quote re;
      /** In a group: who wrote it (null: we did), who has got ours, how many it is for, and who put which emoji on it. */
      public String from;
      public List<String> got;
      public int people;
      public Map<String, Mark> marks;

      /** So many have ours. */
      public int gotBy() {
         return this.got == null ? 0 : this.got.size();
      }

      private Message copy() {
         Message c = new Message();
         c.id = this.id;
         c.mine = this.mine;
         c.text = this.text;
         c.at = this.at;
         c.status = this.status;
         c.cover = this.cover;
         c.myMark = this.myMark;
         c.theirMark = this.theirMark;
         c.re = this.re;
         c.from = this.from;
         c.people = this.people;
         c.got = this.got == null ? null : List.copyOf(this.got);
         c.marks = this.marks == null ? null : new LinkedHashMap<>(this.marks);
         if (this.photo != null) {
            c.photo = new Photo();
            c.photo.size = this.photo.size;
            c.photo.sha = this.photo.sha;
            c.photo.w = this.photo.w;
            c.photo.h = this.photo.h;
            c.photo.secs = this.photo.secs;
            c.photo.wave = this.photo.wave;
            c.photo.here = this.photo.here;
            c.photo.broken = this.photo.broken;
         }

         return c;
      }
   }

   /** The emoji of somebody in a group ("": taken off again), and since when. */
   public static final class Mark {
      public String e;
      public long at;
   }

   /** The beginning of a message that is answered: kept with the answer, so that it is there when the message is gone. */
   public static final class Quote {
      public String id;
      public boolean mine;
      /** In a group: who wrote it. */
      public String by;
      public String text;

      /** What came from outside is cut to what it may be; null if that is nothing. */
      static Quote of(String id, boolean mine, String by, String text) {
         String t = text.replaceAll("\\s+", " ").strip();
         if (!id.matches("[0-9a-f]{16}") || t.isEmpty()) {
            return null;
         }

         Quote q = new Quote();
         q.id = id;
         q.mine = mine;
         q.by = by;
         q.text = t.length() <= GroupChat.QUOTE ? t : t.substring(0, t.offsetByCodePoints(0, Math.min(t.codePointCount(0, t.length()), GroupChat.QUOTE))) + "\u2026";
         return q;
      }

      /** To answer this one. */
      public static Quote to(Message m) {
         return of(m.id, m.mine, m.from, m.text);
      }
   }

   /** The chat of a group. */
   private static final class Room {
      String group;
      String name;
   }

   /** The photo or the voice of a message; what it shows or says is a file of its own. */
   public static final class Photo {
      public int size;
      public String sha;
      public int w;
      public int h;
      /** Longer than 0: no photo but a voice. How loud it is along the way: a hex digit for each step. */
      public int secs;
      public String wave;
      /** The file is here. */
      public boolean here;
      /** It came, but not as it was sent. */
      public boolean broken;
   }

   private static final class Book {
      List<Contact> contacts = new ArrayList<>();
      List<Call> calls = new ArrayList<>();
      /** Ids a server without account checks gave to players, and the ids their phones really have. */
      Map<String, String> moved = new LinkedHashMap<>();
      /** Who may not call or write any more, and by which name they were known. */
      Map<String, String> blocked = new LinkedHashMap<>();
      /** Messages that were deleted: they do not come back if they are sent again. */
      List<String> gone = new ArrayList<>();
      /** The newest last. */
      List<Request> requests = new ArrayList<>();
      /** Whose request was declined, and when. */
      Map<String, Long> declined = new LinkedHashMap<>();
      /** Who was a friend and was removed: their phone may still think so, and that is no request. */
      List<String> left = new ArrayList<>();
      /** The chats of groups, by {@link GroupChat#room}; one stays when its group is gone. */
      Map<String, Room> rooms = new LinkedHashMap<>();
   }

   private final Path dir;
   private Book book;
   private final Map<String, List<Message>> chats = new LinkedHashMap<>();

   public CommsStore(Path dir) {
      this.dir = dir;
   }

   private Book book() {
      if (this.book == null) {
         this.book = SafeFile.read(this.dir.resolve("contacts.json"), s -> GSON.fromJson(s, Book.class));
         if (this.book == null) {
            this.book = new Book();
         }

         if (this.book.contacts == null) {
            this.book.contacts = new ArrayList<>();
         }

         if (this.book.calls == null) {
            this.book.calls = new ArrayList<>();
         }

         if (this.book.moved == null) {
            this.book.moved = new LinkedHashMap<>();
         }

         if (this.book.blocked == null) {
            this.book.blocked = new LinkedHashMap<>();
         }

         if (this.book.gone == null) {
            this.book.gone = new ArrayList<>();
         }

         if (this.book.requests == null) {
            this.book.requests = new ArrayList<>();
         }

         if (this.book.declined == null) {
            this.book.declined = new LinkedHashMap<>();
         }

         if (this.book.left == null) {
            this.book.left = new ArrayList<>();
         }

         if (this.book.rooms == null) {
            this.book.rooms = new LinkedHashMap<>();
         }

         if (this.book.contacts.stream().anyMatch(c -> c.friend == null)) {
            this.sortOut();
         }
      }

      return this.book;
   }

   private int changes;

   /** Another number whenever something about the contacts changed. */
   synchronized int changes() {
      return this.changes;
   }

   private void saveBook() {
      this.changes++;
      try {
         SafeFile.write(this.dir.resolve("contacts.json"), GSON.toJson(this.book()));
      } catch (Exception e) {
         Comms.LOGGER.warn("OSS Phone: could not save contacts", e);
      }
   }

   // ------------------------------------------------------------ friends

   private static final int MAX_REQUESTS = 50;
   private static final int MAX_TURNED = 500;
   static final long DECLINED_MS = 7L * 24 * 60 * 60 * 1000;

   /**
    * Once, for contacts from before friends were asked: anybody could become one by calling. Whom the player wrote to or
    * talked with stays a friend; whom they only added is asked; the others have to be accepted.
    */
   private void sortOut() {
      List<Contact> strangers = new ArrayList<>();
      for (Contact c : this.book.contacts) {
         if (c.friend != null) {
            continue;
         }

         boolean known = c.nick != null || this.chat(UUID.fromString(c.uuid)).stream().anyMatch(m -> m.mine)
            || this.book.calls.stream().anyMatch(k -> k.uuid.equals(c.uuid) && (k.out || k.seconds > 0));
         c.friend = known;
         if (!known && c.key != null) {
            strangers.add(c);
         }
      }

      for (Contact c : strangers) {
         this.book.contacts.remove(c);
         if (!this.book.blocked.containsKey(c.uuid)) {
            Request r = new Request();
            r.uuid = c.uuid;
            r.name = c.name;
            r.key = c.key;
            r.account = c.account;
            r.at = System.currentTimeMillis();
            this.book.requests.add(r);
         }
      }

      this.saveBook();
   }

   /** Those who said yes to us, or we to them. */
   public synchronized List<Contact> friends() {
      return this.contacts().stream().filter(Contact::isFriend).toList();
   }

   public synchronized boolean friend(UUID id) {
      Contact c = this.contact(id);
      return c != null && c.isFriend();
   }

   /** Both want it. */
   synchronized void befriend(UUID id, String name) {
      Contact c = this.ensure(id, name);
      this.book().requests.removeIf(r -> r.uuid.equals(c.uuid));
      this.back(c.uuid);
      c.friend = true;
      this.saveBook();
   }

   private static <T> T last(List<T> of) {
      return of.get(of.size() - 1);
   }

   /** No longer one who was turned away or removed. */
   private void back(String uuid) {
      this.book().declined.remove(uuid);
      this.book().left.remove(uuid);
   }

   /** The newest first. */
   public synchronized List<Request> requests() {
      List<Request> all = new ArrayList<>(this.book().requests);
      java.util.Collections.reverse(all);
      return all;
   }

   public synchronized Request request(UUID id) {
      String s = this.now(id).toString();
      return this.book().requests.stream().filter(r -> r.uuid.equals(s)).findFirst().orElse(null);
   }

   /** True if it is a new one. {@code key} null: only their name is known. */
   synchronized boolean asked(UUID id, String name, String key, boolean account, long now) {
      Request r = this.request(id);
      List<Request> all = this.book().requests;
      if (r != null) {
         // Who can show less than the one before does not take its place.
         if (key != null && !key.equals(r.key) && (account || !r.account) || key != null && key.equals(r.key) && account && !r.account) {
            r.key = key;
            r.account = account;
            r.name = name;
            this.saveBook();
         }

         return false;
      }

      if (all.size() >= MAX_REQUESTS) {
         // Whoever makes up players by the dozen does not push out those with an account.
         Request least = all.stream().filter(x -> !x.account).findFirst().orElse(null);
         if (least == null) {
            return false;
         }

         all.remove(least);
      }

      r = new Request();
      r.uuid = this.now(id).toString();
      r.name = name;
      r.key = key;
      r.account = account;
      r.at = now;
      all.add(r);
      this.saveBook();
      return true;
   }

   synchronized void named(UUID id, String name) {
      Request r = this.request(id);
      if (r != null && !name.equals(r.name)) {
         r.name = name;
         this.saveBook();
      }
   }

   /** Takes a request out of the list, or returns null. */
   synchronized Request take(UUID id) {
      Request r = this.request(id);
      if (r != null) {
         this.book().requests.remove(r);
         this.saveBook();
      }

      return r;
   }

   synchronized void decline(UUID id, long now) {
      this.take(id);
      Map<String, Long> all = this.book().declined;
      all.put(this.now(id).toString(), now);
      while (all.size() > MAX_TURNED) {
         all.remove(all.keySet().iterator().next());
      }

      this.saveBook();
   }

   synchronized boolean declined(UUID id, long now) {
      Long at = this.book().declined.get(this.now(id).toString());
      return at != null && now - at < DECLINED_MS;
   }

   synchronized boolean left(UUID id) {
      return this.book().left.contains(this.now(id).toString());
   }

   // ------------------------------------------------------------ contacts

   /** Friends, and those who were asked and have not said yes. */
   public synchronized List<Contact> contacts() {
      List<Contact> list = new ArrayList<>(this.book().contacts);
      list.sort((a, b) -> String.CASE_INSENSITIVE_ORDER.compare(a.shown(), b.shown()));
      return list;
   }

   /** The id under which somebody is kept here now. */
   public synchronized UUID now(UUID id) {
      String to = this.book().moved.get(id.toString());
      return to == null ? id : UUID.fromString(to);
   }

   /** The other ids by which somebody was known. */
   synchronized List<UUID> before(UUID id) {
      List<UUID> out = new ArrayList<>();
      this.book().moved.forEach((from, to) -> {
         if (to.equals(id.toString())) {
            out.add(UUID.fromString(from));
         }
      });
      return out;
   }

   /**
    * The phone of the player a server calls {@code shown} says that its real id is {@code real}, and has shown that it
    * holds {@code key}. Everything kept goes over to that id. False if it does not fit what is known.
    */
   synchronized boolean move(UUID shown, UUID real, String key) {
      UUID old = this.now(shown);
      if (old.equals(real)) {
         return !shown.equals(real);
      }

      Contact from = this.contact(old);
      Contact to = this.contact(real);
      if (from != null && from.key != null && !from.key.equals(key) || to != null && to.key != null && !to.key.equals(key)) {
         return false;
      }

      List<Message> chat = new ArrayList<>(this.chat(old));
      for (Message m : chat) {
         if (m.photo != null) {
            try {
               Path f = this.file(old, m.id, m.photo.secs > 0);
               if (Files.exists(f)) {
                  Files.move(f, this.dir.resolve(f.getParent().getFileName()).resolve(real + f.getFileName().toString().substring(36)), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
               }
            } catch (java.io.IOException e) {
               Comms.LOGGER.warn("OSS Phone: could not move a photo", e);
            }
         }
      }

      for (Message m : this.chat(real)) {
         if (chat.stream().noneMatch(o -> o.id.equals(m.id) && o.mine == m.mine)) {
            chat.add(m);
         }
      }

      chat.sort((a, b) -> Long.compare(a.at, b.at));
      this.chats.remove(old.toString());
      this.chats.put(real.toString(), chat);
      if (!chat.isEmpty()) {
         this.saveChat(real);
         try {
            Files.deleteIfExists(this.chatFile(old.toString()));
         } catch (java.io.IOException e) {
            Comms.LOGGER.warn("OSS Phone: an old chat is still there", e);
         }
      }

      Book b = this.book();
      for (Call c : b.calls) {
         if (c.uuid.equals(old.toString())) {
            c.uuid = real.toString();
         }
      }

      if (from != null) {
         if (to == null) {
            from.uuid = real.toString();
            from.key = key;
         } else {
            b.contacts.remove(from);
         }
      }

      if (to != null && to.key == null) {
         to.key = key;
      }

      if (to != null && from != null && from.isFriend()) {
         to.friend = true;
      }

      b.moved.replaceAll((k, v) -> v.equals(old.toString()) ? real.toString() : v);
      b.moved.put(shown.toString(), real.toString());
      // A chat that is open goes on under its old id.
      b.moved.put(old.toString(), real.toString());
      b.moved.remove(real.toString());
      this.saveBook();
      return true;
   }

   public synchronized Contact contact(UUID id) {
      String s = this.now(id).toString();
      for (Contact c : this.book().contacts) {
         if (c.uuid.equals(s)) {
            return c;
         }
      }

      return null;
   }

   /** The contact, added (with a placeholder name until it is known) if it was not there. */
   public synchronized Contact ensure(UUID id, String name) {
      Contact c = this.contact(id);
      if (c == null) {
         c = new Contact();
         c.uuid = this.now(id).toString();
         c.name = name != null ? name : id.toString().substring(0, 8);
         c.friend = false;
         this.back(c.uuid);
         this.book().contacts.add(c);
         this.saveBook();
      } else if (name != null && !name.equals(c.name)) {
         c.name = name;
         this.saveBook();
      }

      return c;
   }

   public synchronized String name(UUID id) {
      Contact c = this.contact(id);
      if (c != null) {
         return c.shown();
      }

      Room room = this.book().rooms.get(id.toString());
      if (room != null) {
         return room.name;
      }

      Request r = this.request(id);
      return r != null ? r.name : id.toString().substring(0, 8);
   }

   synchronized void setKey(UUID id, String key, boolean replace) {
      Contact c = this.ensure(id, null);
      if (replace || c.key == null) {
         c.account &= key.equals(c.key);
         c.key = key;
         c.newKey = null;
      } else if (!key.equals(c.key)) {
         c.newKey = key;
      }

      this.saveBook();
   }

   /** The key comes with proof of the account: it is theirs, whatever was there before. */
   synchronized void proven(UUID id, String key) {
      Contact c = this.ensure(id, null);
      if (!c.account || !key.equals(c.key) || c.newKey != null) {
         c.key = key;
         c.newKey = null;
         c.account = true;
         this.saveBook();
      }
   }

   /** The phone we know says that it goes by another key from now on (see Identity.handedOver). */
   public synchronized void renewed(UUID id, String key) {
      Contact c = this.contact(id);
      if (c != null) {
         c.key = key;
         c.newKey = null;
         this.saveBook();
      }
   }

   /** Added face to face (Air): both players agreed, and the key came straight from their phone. */
   public synchronized void met(UUID id, String name, String key, boolean account) {
      Contact c = this.ensure(id, name);
      c.account = account || c.account && key.equals(c.key);
      c.key = key;
      c.newKey = null;
      this.befriend(id, name);
   }

   /** Someone else among the contacts goes by the same name. */
   public synchronized boolean nameTaken(UUID id, String name) {
      String s = this.now(id).toString();
      return this.book().contacts.stream().anyMatch(c -> !c.uuid.equals(s) && c.name.equalsIgnoreCase(name));
   }

   /** Returns what brings them back. */
   public synchronized Runnable remove(UUID id) {
      Contact c = this.contact(id);
      this.book().contacts.remove(c);
      if (c != null && c.isFriend()) {
         List<String> left = this.book().left;
         left.add(c.uuid);
         while (left.size() > MAX_TURNED) {
            left.remove(0);
         }
      }

      this.saveBook();
      return () -> {
         synchronized (this) {
            if (c != null && this.contact(id) == null) {
               this.back(c.uuid);
               this.book().contacts.add(c);
               this.saveBook();
            }
         }
      };
   }

   /** Blank: their own name again. */
   public synchronized void nick(UUID id, String to) {
      Contact c = this.contact(id);
      if (c != null) {
         c.nick = to.isBlank() || to.equals(c.name) ? null : to.strip();
         this.saveBook();
      }
   }

   public synchronized boolean blocked(UUID id) {
      return this.book().blocked.containsKey(this.now(id).toString());
   }

   /** Ids and names of those who are blocked. */
   public synchronized Map<UUID, String> blocked() {
      Map<UUID, String> out = new LinkedHashMap<>();
      this.book().blocked.forEach((id, name) -> out.put(UUID.fromString(id), name));
      return out;
   }

   synchronized void block(UUID id, boolean on) {
      if (on) {
         this.book().blocked.put(this.now(id).toString(), this.name(id));
         this.take(id);
      } else {
         this.book().blocked.remove(this.now(id).toString());
      }

      this.saveBook();
   }

   // ------------------------------------------------------------ calls

   public synchronized List<Call> calls() {
      List<Call> list = new ArrayList<>(this.book().calls);
      list.sort((a, b) -> Long.compare(b.at, a.at));
      return list;
   }

   /** Takes calls out of the list. Returns what brings them back. */
   public synchronized Runnable forget(List<Call> which) {
      List<Call> away = this.book().calls.stream().filter(c -> which.stream().anyMatch(w -> w == c)).toList();
      this.book().calls.removeAll(away);
      this.saveBook();
      return () -> {
         synchronized (this) {
            this.book().calls.addAll(away);
            this.book().calls.sort((a, b) -> Long.compare(a.at, b.at));
            this.saveBook();
         }
      };
   }

   synchronized void logCall(UUID id, boolean out, int seconds, boolean missed, boolean video) {
      this.logCall(id, out, seconds, missed, video, null, null);
   }

   synchronized void logCall(UUID id, boolean out, int seconds, boolean missed, boolean video, String group, String groupName) {
      Call c = new Call();
      c.uuid = this.now(id).toString();
      c.at = System.currentTimeMillis();
      c.out = out;
      c.seconds = seconds;
      c.missed = missed;
      c.video = video;
      c.group = group;
      c.groupName = groupName;
      List<Call> calls = this.book().calls;
      calls.add(c);
      while (calls.size() > MAX_CALLS) {
         calls.remove(0);
      }

      this.saveBook();
   }

   // ------------------------------------------------------------ chats

   private Path chatFile(String uuid) {
      return this.dir.resolve("chats").resolve(uuid + ".json");
   }

   /** A copy, safe to draw while messages arrive. */
   public synchronized List<Message> messages(UUID id) {
      List<Message> out = new ArrayList<>();
      for (Message m : this.chat(id)) {
         out.add(m.copy());
      }

      return out;
   }

   private List<Message> chat(UUID id) {
      String key = this.now(id).toString();
      List<Message> list = this.chats.get(key);
      if (list == null) {
         list = new ArrayList<>();
         List<Message> read = SafeFile.read(this.chatFile(key), s -> GSON.fromJson(s, new TypeToken<List<Message>>() {}));
         if (read != null) {
            list.addAll(read);
         }

         this.chats.put(key, list);
      }

      return list;
   }

   private void saveChat(UUID id) {
      try {
         SafeFile.write(this.chatFile(this.now(id).toString()), GSON.toJson(this.chat(id)));
      } catch (Exception e) {
         Comms.LOGGER.warn("OSS Phone: could not save chat", e);
      }
   }

   // ------------------------------------------------------------ the chats of groups

   /** This group has a chat, and is called so. */
   public synchronized void room(UUID room, String group, String name) {
      Room r = this.book().rooms.get(room.toString());
      if (r == null || !name.equals(r.name)) {
         r = new Room();
         r.group = group;
         r.name = name;
         this.book().rooms.put(room.toString(), r);
         this.saveBook();
      }
   }

   /** The group whose chat this is, or null: it is the chat of a player. */
   public synchronized String group(UUID room) {
      Room r = room == null ? null : this.book().rooms.get(room.toString());
      return r == null ? null : r.group;
   }

   /** False if it was here already, or was deleted. Every message of a group has an id of its own: photos are kept under it. */
   synchronized boolean addToRoom(UUID room, Message m) {
      if (this.book().gone.contains("-" + m.id) || this.inRoom(room, m.id) != null) {
         return false;
      }

      m.status = DELIVERED;
      List<Message> chat = this.chat(room);
      // It may have been on its way for days, behind others.
      int at = chat.size();
      while (at > 0 && chat.get(at - 1).at > m.at) {
         at--;
      }

      chat.add(at, m);
      this.saveChat(room);
      return true;
   }

   /** The message with this id, whoever wrote it, or null. */
   synchronized Message inRoom(UUID room, String id) {
      for (Message m : this.chat(room)) {
         if (m.id.equals(id)) {
            return m;
         }
      }

      return null;
   }

   synchronized boolean lacksPhoto(UUID room, String by, String id) {
      Message m = this.inRoom(room, id);
      return m != null && by.equals(m.from) && m.photo != null && !m.photo.here && !m.photo.broken;
   }

   /** Ours went out to so many people. */
   synchronized void sentTo(UUID room, String id, int people) {
      Message m = this.find(room, id, true);
      if (m != null) {
         m.people = people;
         m.status = SENT;
         this.saveChat(room);
      }
   }

   /** {@code who} has our message. */
   synchronized void arrived(UUID room, String id, String who) {
      Message m = this.find(room, id, true);
      if (m != null && (m.got == null || !m.got.contains(who))) {
         if (m.got == null) {
            m.got = new ArrayList<>();
         }

         m.got.add(who);
         m.status = m.got.size() >= m.people ? DELIVERED : SENT;
         this.saveChat(room);
      }
   }

   /** Somebody's emoji on the message that {@code by} wrote; an older one than there is counts no more. False if nothing changes. */
   synchronized boolean markInRoom(UUID room, String id, String by, String who, String me, String emoji, long at) {
      Message m = this.inRoom(room, id);
      if (m == null || !by.equals(m.mine ? me : m.from)) {
         return false;
      }

      Mark old = m.marks == null ? null : m.marks.get(who);
      String e = emoji == null ? "" : emoji;
      if (old != null && (old.at >= at || old.e.equals(e)) || old == null && e.isEmpty()) {
         return false;
      }

      if (m.marks == null) {
         m.marks = new LinkedHashMap<>();
      }

      Mark now = new Mark();
      now.e = e;
      now.at = at;
      m.marks.put(who, now);
      if (who.equals(me)) {
         m.myMark = emoji;
      }

      this.saveChat(room);
      return true;
   }

   /** Every contact and group that has a chat, newest message first. */
   public synchronized List<UUID> threads() {
      List<UUID> ids = new ArrayList<>();
      for (Contact c : this.book().contacts) {
         UUID id = UUID.fromString(c.uuid);
         if (!this.chat(id).isEmpty()) {
            ids.add(id);
         }
      }

      for (String s : this.book().rooms.keySet()) {
         UUID id = UUID.fromString(s);
         if (!this.chat(id).isEmpty()) {
            ids.add(id);
         }
      }

      ids.sort((a, b) -> Long.compare(last(this.chat(b)).at, last(this.chat(a)).at));
      return ids;
   }

   private static String mark(Message m) {
      return (m.mine ? "+" : "-") + m.id;
   }

   /** Takes messages away on this phone only ({@code which} null: the whole chat). Returns what brings them back. */
   public synchronized Runnable delete(UUID id, Message which) {
      List<Message> chat = this.chat(id);
      List<Message> away = chat.stream().filter(m -> which == null || m.mine == which.mine && m.id.equals(which.id)).toList();
      chat.removeAll(away);
      List<String> gone = this.book().gone;
      away.stream().filter(m -> !m.mine).forEach(m -> gone.add(mark(m)));
      while (gone.size() > 500) {
         gone.remove(0);
      }

      this.saveChat(id);
      this.saveBook();
      boolean[] back = new boolean[1];
      Thread.ofVirtual().start(() -> {
         try {
            // As long as it can be undone, their photos and voices stay.
            Thread.sleep(15_000L);
            synchronized (this) {
               if (!back[0]) {
                  for (Message m : away) {
                     if (m.photo != null) {
                        Files.deleteIfExists(this.file(id, m.id, m.photo.secs > 0));
                     }
                  }
               }

               back[0] = true;
            }
         } catch (InterruptedException | java.io.IOException e) {
            Comms.LOGGER.debug("OSS Phone: a photo of a deleted message is still there", e);
         }
      });
      return () -> {
         synchronized (this) {
            if (!back[0]) {
               back[0] = true;
               List<Message> now = this.chat(id);
               now.addAll(away);
               now.sort((a, b) -> Long.compare(a.at, b.at));
               away.forEach(m -> gone.remove(mark(m)));
               this.saveChat(id);
               this.saveBook();
            }
         }
      };
   }

   public Path photoFile(UUID id, String msgId) {
      return this.file(id, msgId, false);
   }

   public Path file(UUID id, String msgId, boolean voice) {
      return this.dir.resolve(voice ? "voices" : "photos").resolve(this.now(id) + "_" + msgId + (voice ? ".webm" : ".jpg"));
   }

   private boolean writePhoto(UUID id, String msgId, boolean voice, byte[] data) {
      try {
         Path f = this.file(id, msgId, voice);
         Files.createDirectories(f.getParent());
         Files.write(f, data);
         return true;
      } catch (java.io.IOException e) {
         Comms.LOGGER.warn("OSS Phone: could not save a photo", e);
         return false;
      }
   }

   private Message find(UUID id, String msgId, boolean mine) {
      for (Message m : this.chat(id)) {
         if (m.mine == mine && m.id.equals(msgId)) {
            return m;
         }
      }

      return null;
   }

   synchronized boolean isMine(UUID id, String msgId) {
      Message m = this.find(id, msgId, true);
      return m != null && m.photo != null;
   }

   /** The photo of a message in a group, whoever sent it, or null. */
   synchronized byte[] roomPhoto(UUID room, String msgId) {
      Message m = this.inRoom(room, msgId);
      try {
         return m != null && m.photo != null && m.photo.here ? Files.readAllBytes(this.file(room, msgId, m.photo.secs > 0)) : null;
      } catch (java.io.IOException e) {
         return null;
      }
   }

   /** A photo I sent to this contact, or null. */
   synchronized byte[] myPhoto(UUID id, String msgId) {
      try {
         return this.isMine(id, msgId) ? Files.readAllBytes(this.file(id, msgId, this.find(id, msgId, true).photo.secs > 0)) : null;
      } catch (java.io.IOException e) {
         return null;
      }
   }

   /** True if the photo of a message from this contact is still to come. */
   synchronized boolean lacksPhoto(UUID id, String msgId) {
      Message m = this.find(id, msgId, false);
      return m != null && m.photo != null && !m.photo.here && !m.photo.broken;
   }

   /** {@code data} null: it came broken. False if it could not be kept. */
   synchronized boolean photoCame(UUID id, String msgId, byte[] data) {
      Message m = this.find(id, msgId, false);
      if (m == null || m.photo == null) {
         return false;
      }

      m.photo.here = data != null && this.writePhoto(id, msgId, m.photo.secs > 0, data);
      m.photo.broken = data == null;
      this.saveChat(id);
      return m.photo.here;
   }

   /** Puts an emoji on a message (null: takes it off). False if there is no such message, or nothing changes. */
   synchronized boolean mark(UUID id, String msgId, boolean mine, String emoji, boolean byMe) {
      Message m = this.find(id, msgId, mine);
      if (m == null || java.util.Objects.equals(emoji, byMe ? m.myMark : m.theirMark)) {
         return false;
      }

      if (byMe) {
         m.myMark = emoji;
         m.markWaits = true;
      } else {
         m.theirMark = emoji;
      }

      this.saveChat(id);
      return true;
   }

   synchronized void markSent(UUID id, Message m) {
      m.markWaits = false;
      this.saveChat(id);
   }

   /** The other side has this mark of mine (null: knows that it is gone); a newer one still waits. */
   synchronized void markCame(UUID id, String msgId, boolean mine, String emoji) {
      Message m = this.find(id, msgId, mine);
      if (m != null && m.markWaits && java.util.Objects.equals(emoji, m.myMark)) {
         this.markSent(id, m);
      }
   }

   /** It did not go out after all. */
   synchronized void markWaits(UUID id, String msgId, boolean mine) {
      Message m = this.find(id, msgId, mine);
      if (m != null && !m.markWaits) {
         m.markWaits = true;
         this.saveChat(id);
      }
   }

   /** Messages with a mark of mine that the other side does not know of. */
   synchronized List<Message> marksWaiting(UUID id) {
      return this.chat(id).stream().filter(m -> m.markWaits).toList();
   }

   synchronized Message addMine(UUID id, String text) {
      return this.addMine(id, text, null, null);
   }

   synchronized Message addAnswer(UUID id, String text, Quote re) {
      Message m = this.addMine(id, text);
      m.re = re;
      this.saveChat(id);
      return m;
   }

   synchronized Message addClip(UUID id, String link, String cover) {
      Message m = this.addMine(id, link);
      m.cover = cover;
      this.saveChat(id);
      return m;
   }

   /** So many friends wrote after that time, and were not answered yet. */
   public synchronized int since(long at) {
      int n = 0;
      for (Contact c : this.book().contacts) {
         List<Message> chat = this.chat(UUID.fromString(c.uuid));
         if (!chat.isEmpty() && !last(chat).mine && last(chat).at > at) {
            n++;
         }
      }

      return n;
   }

   synchronized Message addMine(UUID id, String text, Photo photo, byte[] data) {
      Message m = new Message();
      m.id = Identity.nonce().substring(0, 16);
      m.mine = true;
      m.text = text;
      m.at = System.currentTimeMillis();
      m.status = PENDING;
      if (photo != null) {
         if (!this.writePhoto(id, m.id, photo.secs > 0, data)) {
            return null;
         }

         photo.here = true;
         m.photo = photo;
      }

      this.chat(id).add(m);
      this.saveChat(id);
      return m;
   }

   /** False if it was already here (sent again after a lost ack). */
   synchronized boolean addTheirs(UUID id, String msgId, String text, long at, Photo photo, String cover) {
      return this.addTheirs(id, msgId, text, at, photo, cover, null);
   }

   synchronized boolean addTheirs(UUID id, String msgId, String text, long at, Photo photo, String cover, Quote re) {
      List<Message> chat = this.chat(id);
      if (this.book().gone.contains("-" + msgId)) {
         return false;
      }

      for (Message m : chat) {
         if (!m.mine && m.id.equals(msgId)) {
            return false;
         }
      }

      Message m = new Message();
      m.id = msgId;
      m.mine = false;
      m.text = text;
      m.at = Math.min(at, System.currentTimeMillis());
      m.status = DELIVERED;
      m.photo = photo;
      m.cover = cover;
      m.re = re;
      chat.add(m);
      this.saveChat(id);
      return true;
   }

   synchronized void setStatus(UUID id, String msgId, int status) {
      for (Message m : this.chat(id)) {
         if (m.mine && m.id.equals(msgId) && m.status < status) {
            m.status = status;
            this.saveChat(id);
            return;
         }
      }
   }

   /** My messages the other side has not acknowledged yet. */
   synchronized List<Message> unacked(UUID id) {
      List<Message> out = new ArrayList<>();
      for (Message m : this.chat(id)) {
         if (m.mine && m.status < DELIVERED) {
            out.add(m);
         }
      }

      return out;
   }

   /** Contacts with messages still waiting to go out. */
   synchronized List<UUID> waiting() {
      List<UUID> out = new ArrayList<>();
      for (Contact c : this.book().contacts) {
         UUID id = UUID.fromString(c.uuid);
         if (!this.unacked(id).isEmpty() || !this.marksWaiting(id).isEmpty()) {
            out.add(id);
         }
      }

      return out;
   }
}
