package dev.ossphone.comms;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/** Friends: who gets near whom, with several phones and no network. */
public final class FriendChecks {
   private static int bad;
   private static final long DAY = 24L * 60 * 60 * 1000;

   private static void check(String what, boolean ok) {
      System.out.println((ok ? "PASS " : "FAIL ") + what);
      bad += ok ? 0 : 1;
   }

   /** Notes go straight to whoever is there. */
   private static final Map<String, Phone> NET = new HashMap<>();
   private static long now = 1_800_000_000_000L;

   private static class Phone implements Friends.Host {
      final UUID uuid = UUID.randomUUID();
      final String name;
      final Path dir;
      CommsStore store;
      Identity identity;
      Friends friends = new Friends(this);
      final List<String> told = new ArrayList<>();
      final List<UUID> dialed = new ArrayList<>();
      final List<UUID> tried = new ArrayList<>();
      final List<UUID> changedKeys = new ArrayList<>();
      final List<String> notes = new ArrayList<>();
      boolean account = true;
      boolean onlyAccounts;
      /** As it is with one from before 0.9: notes mean nothing to it. */
      boolean old;

      Phone(String name) throws Exception {
         this.name = name;
         this.dir = Files.createTempDirectory("ossphone-friends");
         this.store = new CommsStore(this.dir);
         this.identity = Identity.load(this.dir.resolve("identity.json"));
         this.on(true);
      }

      void on(boolean there) {
         if (there) {
            NET.put(this.id(), this);
            this.friends.again();
         } else {
            NET.remove(this.id());
         }
      }

      @Override
      public CommsStore store() {
         return this.store;
      }

      @Override
      public Identity identity() {
         return this.identity;
      }

      @Override
      public String id() {
         return Comms.id(this.uuid);
      }

      @Override
      public String name() {
         return this.name;
      }

      @Override
      public JsonObject proof() {
         JsonObject o = new JsonObject();
         o.addProperty("of", this.uuid + this.identity.publicKey());
         return this.account ? o : null;
      }

      @Override
      public AccountProof accounts() {
         return new AccountProof() {
            @Override
            public void mine(UUID me, String identityKey, Consumer<JsonObject> done) {
            }

            @Override
            public boolean check(JsonObject proof, UUID id, String identityKey) {
               return proof.get("of").getAsString().equals(id + identityKey);
            }
         };
      }

      @Override
      public boolean onlyAccounts() {
         return this.onlyAccounts;
      }

      @Override
      public void note(String to, String note) {
         this.notes.add(note);
         Phone p = NET.get(to);
         if (p != null && !p.old) {
            p.friends.onNote(this.uuid, note, now);
         }
      }

      @Override
      public void dial(UUID friend) {
         this.dialed.add(friend);
      }

      @Override
      public void dialOld(UUID who) {
         this.tried.add(who);
      }

      @Override
      public void moved(UUID shown, JsonObject note) {
         this.store.move(shown, Comms.uuid(note.get("id").getAsString()), note.get("pub").getAsString());
      }

      @Override
      public void lookUp(UUID who, Consumer<String> done) {
         Phone p = NET.get(Comms.id(who));
         if (p != null) {
            done.accept(p.name);
         }
      }

      @Override
      public void befriended(UUID who) {
      }

      @Override
      public void keyChanged(UUID who, String key) {
         this.changedKeys.add(who);
      }

      @Override
      public void notify(String title, String body) {
         this.told.add(title + ": " + body);
      }

      @Override
      public void changed() {
      }

      /** Asks until everybody was asked who is due. */
      void run() {
         for (int i = 0; i < 100; i++) {
            this.friends.tick(now);
         }
      }

      void add(Phone p) {
         this.friends.add(p.uuid, p.name);
         this.run();
      }
   }

   private static boolean friends(Phone a, Phone b) {
      return a.store.friend(b.uuid) && b.store.friend(a.uuid);
   }

   public static void main(String[] args) throws Exception {
      asking();
      saying();
      away();
      lying();
      many();
      older();
      servers();
      before();
      System.exit(bad == 0 ? 0 : 1);
   }

   private static void asking() throws Exception {
      Phone a = new Phone("Ann");
      Phone b = new Phone("Bob");
      a.add(b);
      check("adding somebody only asks them", !a.store.friend(b.uuid) && b.store.contact(a.uuid) == null && b.store.requests().size() == 1);
      check("they are told once, by the name", b.told.equals(List.of("Ann: Wants to add you as a friend")));
      check("a request shows that the account is theirs", b.store.requests().getFirst().account);
      check("nobody connects before the yes", a.dialed.isEmpty() && b.dialed.isEmpty() && a.tried.isEmpty());
      now += 700_000L;
      a.run();
      check("asked again, they are not told again", b.told.size() == 1 && b.store.requests().size() == 1);
      b.friends.accept(a.uuid);
      check("after the yes both are friends", friends(a, b) && b.store.requests().isEmpty());
      check("and who asked hears of it and connects", a.told.equals(List.of("Bob: You are now friends")) && a.dialed.equals(List.of(b.uuid)));
      check("each knows the key of the other", b.identity.publicKey().equals(a.store.contact(b.uuid).key) && a.identity.publicKey().equals(b.store.contact(a.uuid).key));

      Phone c = new Phone("Cid");
      Phone d = new Phone("Dan");
      c.add(d);
      check("adding back is a yes", d.friends.add(c.uuid, "Cid") && friends(c, d));
      Phone e = new Phone("Eve");
      Phone f = new Phone("Fay");
      e.on(false);
      f.on(false);
      e.add(f);
      f.add(e);
      e.on(true);
      f.on(true);
      e.run();
      check("both asked: friends at once", friends(e, f) && e.store.requests().isEmpty() && f.store.requests().isEmpty());
   }

   private static void saying() throws Exception {
      Phone a = new Phone("Ann");
      Phone b = new Phone("Bob");
      a.add(b);
      b.friends.decline(a.uuid, now);
      now += DAY;
      a.run();
      check("a declined request does not come back the next day", b.store.requests().isEmpty() && b.told.size() == 1);
      check("and who asked is not told", !a.store.friend(b.uuid) && a.told.isEmpty());
      now += 7 * DAY;
      a.run();
      check("after a week it may be asked again", b.store.requests().size() == 1);
      a.friends.removed(b.uuid);
      a.store.remove(b.uuid);
      check("taking the question back takes it off the other phone", b.store.requests().isEmpty());

      a.add(b);
      b.friends.accept(a.uuid);
      b.friends.removed(a.uuid);
      Runnable back = b.store.remove(a.uuid);
      b.friends.onStranger(a.uuid, now);
      check("a removed friend is out, and their phone looking for us is no request", b.store.contact(a.uuid) == null && b.store.requests().isEmpty());
      back.run();
      check("undone, they are a friend as before", b.store.friend(a.uuid));
      b.store.remove(a.uuid);
      a.friends.removed(b.uuid);
      a.store.remove(b.uuid);
      a.add(b);
      check("a removed friend can ask again", b.store.requests().size() == 1);

      b.store.block(a.uuid, true);
      check("blocking takes the request away", b.store.requests().isEmpty());
      int told = b.told.size();
      now += DAY;
      a.run();
      check("a blocked player asks in vain, and does not see why", b.store.requests().isEmpty() && b.told.size() == told && b.notes.getLast().contains("\"got\""));
   }

   private static void away() throws Exception {
      Phone a = new Phone("Ann");
      Phone b = new Phone("Bob");
      b.on(false);
      a.add(b);
      check("whoever is away gets nothing yet", b.store.requests().isEmpty());
      b.on(true);
      now += 61_000L;
      a.run();
      check("and is asked when they are back", b.store.requests().size() == 1);
      a.on(false);
      b.friends.accept(a.uuid);
      check("the yes finds nobody", !a.store.friend(b.uuid));
      a.on(true);
      a.run();
      check("back online, who asked asks again and hears it", friends(a, b));
      b.store = new CommsStore(b.dir);
      check("friends are kept on the disk", b.store.friend(a.uuid));
   }

   private static void lying() throws Exception {
      Phone a = new Phone("Ann");
      Phone b = new Phone("Bob");
      Phone m = new Phone("Mal");
      b.on(false);
      a.add(b);
      b.on(true);
      String note = a.notes.getFirst();
      b.friends.onNote(m.uuid, note, now);
      check("a note passed on by somebody else counts for nothing", b.store.requests().isEmpty());
      JsonObject o = JsonParser.parseString(note).getAsJsonObject();
      o.addProperty("w", "yes");
      a.friends.onNote(b.uuid, o.toString(), now);
      check("a yes that is not signed is none", !a.store.friend(b.uuid));
      m.friends.onNote(a.uuid, note, now);
      check("a note for somebody else counts for nothing", m.store.requests().isEmpty());
      a.friends.onStranger(m.uuid, now);
      a.store.take(m.uuid);

      a.add(b);
      now += 61_000L;
      a.run();
      b.friends.accept(a.uuid);
      // Another phone under the name of Bob on the network, with a key of its own.
      Phone two = new Phone("Bob") {
         @Override
         public String id() {
            return Comms.id(b.uuid);
         }
      };
      two.account = false;
      two.friends.add(a.uuid, "Ann");
      two.run();
      a.friends.onNote(b.uuid, two.notes.getFirst(), now);
      check("a friend's name with another key is told, and nothing given", a.changedKeys.equals(List.of(b.uuid)) && b.identity.publicKey().equals(a.store.contact(b.uuid).key));

      Phone c = new Phone("Cid");
      c.onlyAccounts = true;
      Phone d = new Phone("Dan");
      d.account = false;
      d.add(c);
      check("only accounts: without one there is no request", c.store.requests().isEmpty());
      d.account = true;
      now += 700_000L;
      d.run();
      check("with one there is", c.store.requests().size() == 1);
   }

   private static void many() throws Exception {
      Phone a = new Phone("Ann");
      Phone real = new Phone("Real");
      real.add(a);
      for (int i = 0; i < 80; i++) {
         Phone x = new Phone("Bot" + i);
         x.account = false;
         x.add(a);
      }

      check("eighty at once do not ring eighty times", a.told.size() <= 4);
      check("the list has an end, and a real account stays in it", a.store.requests().size() == 50 && a.store.request(real.uuid) != null);
      Phone odd = new Phone("Odd");
      a.friends.wants(odd.uuid, "x\n\u202e" + "y".repeat(90), "k", true, true, now);
      check("a name can't spoil the page", a.store.requests().stream().noneMatch(r -> r.name.length() > 32 || r.name.contains("\n") || r.name.contains("\u202e")));
   }

   private static void older() throws Exception {
      Phone a = new Phone("Ann");
      Phone b = new Phone("Bob");
      b.old = true;
      a.friends.add(b.uuid, "Bob");
      a.friends.tick(now);
      a.friends.tick(now + 1000L);
      check("no answer at once: not tried yet", a.tried.isEmpty());
      a.friends.tick(now + 9000L);
      a.friends.tick(now + 10_000L);
      check("no answer for a while: tried once as an older phone", a.tried.equals(List.of(b.uuid)));
      a.friends.yes(b.uuid, b.identity.publicKey(), true);
      check("an older phone that lets us in is a friend", a.store.friend(b.uuid));

      Phone c = new Phone("Cid");
      c.old = true;
      a.friends.onStranger(c.uuid, now);
      a.friends.onStranger(c.uuid, now);
      check("an older phone that calls becomes a request", a.store.requests().size() == 1 && a.store.requests().getFirst().name.equals("Cid"));
      a.friends.accept(c.uuid);
      check("accepted, we connect to it", a.store.friend(c.uuid) && a.dialed.contains(c.uuid));
   }

   private static void servers() throws Exception {
      Phone a = new Phone("Ann");
      Phone b = new Phone("Bob");
      UUID shown = UUID.nameUUIDFromBytes("Bob on that server".getBytes());
      a.friends.add(shown, "Bob");
      a.friends.tick(now);
      JsonObject moved = new JsonObject();
      moved.addProperty("w", "moved");
      moved.addProperty("re", "guessed");
      moved.add("d", Comms.movedNote(b.identity, shown, b.uuid));
      a.friends.onNote(b.uuid, moved.toString(), now);
      check("nobody can say unasked where somebody is", a.store.now(shown).equals(shown));
      moved.addProperty("re", JsonParser.parseString(a.notes.getLast()).getAsJsonObject().get("n").getAsString());
      a.friends.onNote(b.uuid, moved.toString(), now);
      a.run();
      check("found by the id of a server, the real one is asked", a.store.now(shown).equals(b.uuid) && b.store.request(a.uuid) != null);
      b.friends.accept(a.uuid);
      check("and becomes a friend", friends(a, b) && a.store.friend(shown));
   }

   /** Contacts of 0.8. */
   private static void before() throws Exception {
      Path dir = Files.createTempDirectory("ossphone-friends-before");
      UUID wrote = UUID.randomUUID();
      UUID called = UUID.randomUUID();
      UUID added = UUID.randomUUID();
      UUID came = UUID.randomUUID();
      Files.createDirectories(dir.resolve("chats"));
      Files.writeString(dir.resolve("contacts.json"), "{\"contacts\":[{\"uuid\":\"" + wrote + "\",\"name\":\"Wrote\",\"key\":\"k1\"},{\"uuid\":\"" + called + "\",\"name\":\"Called\",\"key\":\"k2\"},{\"uuid\":\"" + added
         + "\",\"name\":\"Added\"},{\"uuid\":\"" + came + "\",\"name\":\"Came\",\"key\":\"k4\",\"account\":true}],\"calls\":[{\"uuid\":\"" + called + "\",\"at\":5,\"out\":true},{\"uuid\":\"" + came + "\",\"at\":6,\"missed\":true}]}");
      Files.writeString(dir.resolve("chats").resolve(wrote + ".json"), "[{\"id\":\"m1\",\"mine\":true,\"text\":\"hi\",\"at\":4,\"status\":2}]");
      Files.writeString(dir.resolve("chats").resolve(came + ".json"), "[{\"id\":\"m2\",\"mine\":false,\"text\":\"spam\",\"at\":4,\"status\":2}]");
      CommsStore s = new CommsStore(dir);
      check("0.8: whom we wrote to or called stays a friend", s.friend(wrote) && s.friend(called));
      check("0.8: whom we only added is asked", s.contact(added) != null && !s.friend(added));
      check("0.8: who only wrote to us has to be accepted", s.contact(came) == null && s.request(came) != null && s.request(came).account);
      check("0.8: and their chat is not in the list until then", s.threads().equals(List.of(wrote)));
      CommsStore again = new CommsStore(dir);
      check("0.8: that is sorted out once", again.friends().size() == 2 && again.contacts().size() == 3 && again.requests().size() == 1);
   }
}
