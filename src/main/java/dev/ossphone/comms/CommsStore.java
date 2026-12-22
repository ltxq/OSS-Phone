package dev.ossphone.comms;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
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
   }

   public static final class Call {
      public String uuid;
      public long at;
      public boolean out;
      public int seconds;
      public boolean missed;
      public boolean video;
   }

   public static final class Message {
      public String id;
      public boolean mine;
      public String text;
      public long at;
      public int status;
   }

   private static final class Book {
      List<Contact> contacts = new ArrayList<>();
      List<Call> calls = new ArrayList<>();
   }

   private final Path dir;
   private Book book;
   private final Map<String, List<Message>> chats = new LinkedHashMap<>();

   public CommsStore(Path dir) {
      this.dir = dir;
   }

   private Book book() {
      if (this.book == null) {
         try {
            Path f = this.dir.resolve("contacts.json");
            this.book = Files.exists(f) ? GSON.fromJson(Files.readString(f), Book.class) : null;
         } catch (Exception e) {
            this.book = null;
         }

         if (this.book == null) {
            this.book = new Book();
         }

         if (this.book.contacts == null) {
            this.book.contacts = new ArrayList<>();
         }

         if (this.book.calls == null) {
            this.book.calls = new ArrayList<>();
         }
      }

      return this.book;
   }

   private void saveBook() {
      try {
         Files.createDirectories(this.dir);
         Files.writeString(this.dir.resolve("contacts.json"), GSON.toJson(this.book()));
      } catch (Exception e) {
         Comms.LOGGER.warn("OSS Phone: could not save contacts", e);
      }
   }

   // ------------------------------------------------------------ contacts

   public synchronized List<Contact> contacts() {
      List<Contact> list = new ArrayList<>(this.book().contacts);
      list.sort((a, b) -> String.CASE_INSENSITIVE_ORDER.compare(a.name, b.name));
      return list;
   }

   public synchronized Contact contact(UUID id) {
      String s = id.toString();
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
         c.uuid = id.toString();
         c.name = name != null ? name : id.toString().substring(0, 8);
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
      return c != null ? c.name : id.toString().substring(0, 8);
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

   /** Added face to face (Air): both players agreed, and the key came straight from their phone. */
   public synchronized void met(UUID id, String name, String key, boolean account) {
      Contact c = this.ensure(id, name);
      c.account = account || c.account && key.equals(c.key);
      c.key = key;
      c.newKey = null;
      this.saveBook();
   }

   /** Someone else among the contacts goes by the same name. */
   public synchronized boolean nameTaken(UUID id, String name) {
      String s = id.toString();
      return this.book().contacts.stream().anyMatch(c -> !c.uuid.equals(s) && c.name.equalsIgnoreCase(name));
   }

   public synchronized void remove(UUID id) {
      this.book().contacts.removeIf(c -> c.uuid.equals(id.toString()));
      this.saveBook();
   }

   // ------------------------------------------------------------ calls

   public synchronized List<Call> calls() {
      List<Call> list = new ArrayList<>(this.book().calls);
      list.sort((a, b) -> Long.compare(b.at, a.at));
      return list;
   }

   synchronized void logCall(UUID id, boolean out, int seconds, boolean missed, boolean video) {
      Call c = new Call();
      c.uuid = id.toString();
      c.at = System.currentTimeMillis();
      c.out = out;
      c.seconds = seconds;
      c.missed = missed;
      c.video = video;
      List<Call> calls = this.book().calls;
      calls.add(c);
      while (calls.size() > MAX_CALLS) {
         calls.removeFirst();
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
         Message c = new Message();
         c.id = m.id;
         c.mine = m.mine;
         c.text = m.text;
         c.at = m.at;
         c.status = m.status;
         out.add(c);
      }

      return out;
   }

   private List<Message> chat(UUID id) {
      String key = id.toString();
      List<Message> list = this.chats.get(key);
      if (list == null) {
         list = new ArrayList<>();
         try {
            Path f = this.chatFile(key);
            if (Files.exists(f)) {
               List<Message> read = GSON.fromJson(Files.readString(f), new TypeToken<List<Message>>() {}.getType());
               if (read != null) {
                  list.addAll(read);
               }
            }
         } catch (Exception e) {
            Comms.LOGGER.warn("OSS Phone: could not read chat {}", key, e);
         }

         this.chats.put(key, list);
      }

      return list;
   }

   private void saveChat(UUID id) {
      try {
         Path f = this.chatFile(id.toString());
         Files.createDirectories(f.getParent());
         Files.writeString(f, GSON.toJson(this.chat(id)));
      } catch (Exception e) {
         Comms.LOGGER.warn("OSS Phone: could not save chat", e);
      }
   }

   /** Every contact that has a chat, newest message first. */
   public synchronized List<UUID> threads() {
      List<UUID> ids = new ArrayList<>();
      for (Contact c : this.book().contacts) {
         UUID id = UUID.fromString(c.uuid);
         if (!this.chat(id).isEmpty()) {
            ids.add(id);
         }
      }

      ids.sort((a, b) -> Long.compare(this.chat(b).getLast().at, this.chat(a).getLast().at));
      return ids;
   }

   synchronized Message addMine(UUID id, String text) {
      Message m = new Message();
      m.id = Identity.nonce().substring(0, 16);
      m.mine = true;
      m.text = text;
      m.at = System.currentTimeMillis();
      m.status = PENDING;
      this.chat(id).add(m);
      this.saveChat(id);
      return m;
   }

   /** False if it was already here (sent again after a lost ack). */
   synchronized boolean addTheirs(UUID id, String msgId, String text, long at) {
      List<Message> chat = this.chat(id);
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
         if (!this.unacked(id).isEmpty()) {
            out.add(id);
         }
      }

      return out;
   }
}
