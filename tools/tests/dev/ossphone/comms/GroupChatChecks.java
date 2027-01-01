package dev.ossphone.comms;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;

/** Group chats, answers and "is writing", with several phones, no network and made-up time. */
public final class GroupChatChecks {
   private static int bad;
   private static long now = 1_800_000_000_000L;
   private static final List<Phone> ALL = new ArrayList<>();
   private static final Queue<Runnable> WIRE = new java.util.concurrent.ConcurrentLinkedQueue<>();
   private static final Set<String> LINKS = new HashSet<>();
   private static int sent;
   /** Every so many-th note is lost; 0: none. */
   private static int loses;

   private static void check(String what, boolean ok) {
      System.out.println((ok ? "PASS " : "FAIL ") + what);
      bad += ok ? 0 : 1;
   }

   private static String link(UUID a, UUID b) {
      return a.compareTo(b) < 0 ? a + "|" + b : b + "|" + a;
   }

   private static Phone of(UUID id) {
      return ALL.stream().filter(p -> p.uuid.equals(id)).findFirst().orElse(null);
   }

   private static final class Phone implements Groups.Host, GroupChat.Host, PhotoPost.Rooms {
      final UUID uuid = UUID.randomUUID();
      final String name;
      final Path dir;
      final Identity identity;
      final CommsStore store;
      final Set<UUID> friends = new HashSet<>();
      final Groups groups;
      GroupChat chat;
      PhotoPost photos;
      final List<String> told = new ArrayList<>();
      final List<UUID> dialed = new ArrayList<>();

      Phone(String name) throws Exception {
         this.name = name;
         this.dir = Files.createTempDirectory("ossphone-groupchat");
         this.identity = Identity.load(this.dir.resolve("identity.json"));
         this.store = new CommsStore(this.dir);
         this.groups = new Groups(this, this.dir.resolve("groups.json"));
         this.begin();
         ALL.add(this);
      }

      /** As after a new start of the game. */
      void begin() {
         this.chat = new GroupChat(this, this.dir.resolve("groupchat.json"));
         this.photos = new PhotoPost(this.store, this::send, this);
      }

      public UUID me() {
         return this.uuid;
      }

      public String myName() {
         return this.name;
      }

      public Identity identity() {
         return this.identity;
      }

      public Groups groups() {
         return this.groups;
      }

      public CommsStore store() {
         return this.store;
      }

      public boolean friend(UUID who) {
         return this.friends.contains(who);
      }

      public boolean blocked(UUID who) {
         return this.store.blocked(who);
      }

      public String name(UUID who) {
         return this.friends.contains(who) ? of(who).name : null;
      }

      public String key(UUID who) {
         return this.friends.contains(who) ? of(who).identity.publicKey() : null;
      }

      public boolean linked(UUID who) {
         return LINKS.contains(link(this.uuid, who));
      }

      public void send(UUID who, JsonObject d) {
         String text = d.toString();
         sent++;
         if (Boolean.getBoolean("notes")) {
            System.out.println("  " + this.name + " > " + of(who).name + " " + text.substring(0, Math.min(90, text.length())));
         }

         if (loses > 0 && sent % loses == 0) {
            return;
         }

         WIRE.add(() -> {
            if (LINKS.contains(link(this.uuid, who))) {
               of(who).take(this.uuid, JsonParser.parseString(text).getAsJsonObject());
            }
         });
      }

      void take(UUID from, JsonObject d) {
         switch (d.get("k").getAsString()) {
            case "group" -> this.groups.onData(from, d, this.friends.contains(from));
            case "gchat" -> this.chat.onData(from, d, now);
            case "want" -> this.photos.onAsk(from, d);
            case "piece" -> this.photos.onPiece(from, d);
            default -> {
            }
         }
      }

      public void dial(UUID who) {
         this.dialed.add(who);
      }

      public void left(String group) {
         this.chat.left(group);
      }

      public void notify(String title, String body) {
      }

      public void changed() {
      }

      public void came(UUID room, CommsStore.Message m) {
         this.told.add(m.text);
      }

      public void marked(UUID room, UUID by, String emoji) {
         this.told.add(of(by).name + emoji);
      }

      public void fetch(UUID from, UUID room, String id, CommsStore.Photo photo) {
         this.photos.expect(from, room, id, photo);
      }

      public boolean mayHave(UUID who, UUID room) {
         return this.chat.mayHave(who, room);
      }

      public void came(UUID from, UUID c, String id, CommsStore.Photo photo, boolean kept) {
         this.chat.photoCame(c, id);
      }

      List<CommsStore.Message> read(String group) {
         return this.store.messages(GroupChat.room(group));
      }

      CommsStore.Message write(Groups.Group g, String text, CommsStore.Quote re) {
         UUID room = GroupChat.room(g.id);
         this.store.room(room, g.id, g.name);
         CommsStore.Message m = this.store.addAnswer(room, text, re);
         m.at = now;
         this.chat.send(g.id, m, now);
         run();
         return m;
      }
   }

   private static void run() {
      for (int i = 0; i < 20_000 && !WIRE.isEmpty(); i++) {
         WIRE.poll().run();
      }
   }

   private static void meet(Phone a, Phone b) {
      LINKS.add(link(a.uuid, b.uuid));
      a.groups.linked(b.uuid);
      b.groups.linked(a.uuid);
      a.chat.linked(b.uuid, now);
      b.chat.linked(a.uuid, now);
      run();
   }

   private static void part(Phone a, Phone b) {
      LINKS.remove(link(a.uuid, b.uuid));
   }

   private static void pass(int seconds) {
      for (int i = 0; i < seconds; i++) {
         now += 1000L;
         ALL.forEach(p -> {
            p.groups.tick(now);
            p.chat.tick(now);
         });
         run();
      }
   }

   private static void friends(Phone a, Phone b) {
      a.friends.add(b.uuid);
      b.friends.add(a.uuid);
   }

   public static void main(String[] args) throws Exception {
      Phone a = new Phone("Ada");
      Phone b = new Phone("Bob");
      Phone c = new Phone("Cid");
      Phone d = new Phone("Dot");
      friends(a, b);
      friends(a, c);
      friends(a, d);
      Groups.Group g = a.groups.create("Miners", List.of(b.uuid, c.uuid));
      String id = g.id;
      check("nobody to write to before anybody joined", a.chat.others(id).isEmpty());
      meet(a, b);
      meet(a, c);
      b.groups.join(id);
      c.groups.join(id);
      run();
      check("two have joined", a.chat.others(id).size() == 2 && b.chat.others(id).size() == 2);

      CommsStore.Message first = a.write(a.groups.get(id), "hello all", null);
      check("a message comes to everybody at once", b.read(id).size() == 1 && c.read(id).size() == 1 && b.told.contains("hello all"));
      check("it says who wrote it", b.read(id).getFirst().from.equals(a.uuid.toString()) && !b.read(id).getFirst().mine);
      check("the writer sees that both have it", a.read(id).getFirst().gotBy() == 2 && a.read(id).getFirst().status == CommsStore.DELIVERED);
      pass(1);
      check("nothing waits any more", a.chat.waiting() == 0);

      // Bob and Cid are no friends and have no link: Ada carries.
      b.write(b.groups.get(id), "from bob", CommsStore.Quote.to(b.read(id).getFirst()));
      check("without a link it is not there yet", c.read(id).size() == 1);
      pass(6);
      check("somebody between carries it on", c.read(id).size() == 2 && c.read(id).get(1).text.equals("from bob"));
      check("an answer brings along what it answers", c.read(id).get(1).re != null && c.read(id).get(1).re.text.equals("hello all") && c.read(id).get(1).re.by.equals(a.uuid.toString()));
      check("for its writer the answered message is their own", a.read(id).get(1).re.mine);
      check("Bob hears that Cid has it", b.read(id).get(1).gotBy() == 2);

      // Everybody linked with everybody: no flood.
      meet(b, c);
      sent = 0;
      a.write(a.groups.get(id), "quiet please", null);
      pass(10);
      check("three phones need few notes for one message: " + sent, sent <= 8);
      check("and it is there once", b.read(id).stream().filter(m -> m.text.equals("quiet please")).count() == 1);

      // Away, and back.
      part(a, c);
      part(b, c);
      for (int i = 0; i < 60; i++) {
         a.write(a.groups.get(id), "missed " + i, null);
      }

      pass(60);
      check("Cid has missed them", c.read(id).stream().noneMatch(m -> m.text.startsWith("missed")));
      check("whoever is missing is dialed now and then, not all the time", a.dialed.stream().filter(c.uuid::equals).count() <= 2);
      a.begin();
      b.begin();
      part(a, b);
      meet(b, c);
      pass(8);
      List<String> got = c.read(id).stream().map(m -> m.text).filter(t -> t.startsWith("missed")).toList();
      check("Bob gives Cid all of them while Ada is away, also after a new start: " + got.size(), got.size() == 60);
      check("in their order", got.equals(java.util.stream.IntStream.range(0, 60).mapToObj(i -> "missed " + i).toList()));
      meet(a, b);
      meet(a, c);
      pass(3);
      check("Ada hears of it, and carries nothing any more", a.chat.waiting() == 0);

      // Emoji.
      CommsStore.Message atBob = b.read(id).getFirst();
      b.chat.mark(id, atBob, "👍", now);
      run();
      pass(2);
      check("an emoji comes to all", a.read(id).getFirst().marks.get(b.uuid.toString()).e.equals("👍") && c.read(id).getFirst().marks.get(b.uuid.toString()).e.equals("👍"));
      check("the writer is told", a.told.contains("Bob👍") && !c.told.contains("Bob👍"));
      now += 10;
      b.chat.mark(id, b.read(id).getFirst(), null, now);
      run();
      check("and it can be taken off", a.read(id).getFirst().marks.get(b.uuid.toString()).e.isEmpty() && b.read(id).getFirst().myMark == null);

      // A photo, for somebody who has no link to its sender.
      part(b, c);
      Path file = Files.createTempFile("ossphone", ".png");
      BufferedImage img = new BufferedImage(900, 700, BufferedImage.TYPE_INT_RGB);
      for (int i = 0; i < 900 * 700; i++) {
         img.setRGB(i % 900, i / 900, i * 2_654_435);
      }

      javax.imageio.ImageIO.write(img, "png", file.toFile());
      CommsStore.Message photo = b.photos.add(GroupChat.room(id), file);
      photo.at = now;
      b.chat.send(id, photo, now);
      for (int i = 0; i < 50 && (c.read(id).isEmpty() || c.read(id).getLast().photo == null || !c.read(id).getLast().photo.here); i++) {
         run();
         Thread.sleep(40L);
         pass(1);
      }

      System.out.println("  photo: Ada " + a.read(id).getLast().photo.here + ", Cid " + (c.read(id).getLast().photo == null ? "nothing" : c.read(id).getLast().photo.here));
      check("a photo comes by way of somebody else", c.read(id).getLast().photo != null && c.read(id).getLast().photo.here
         && Arrays.equals(Files.readAllBytes(b.store.photoFile(GroupChat.room(id), photo.id)), Files.readAllBytes(c.store.photoFile(GroupChat.room(id), photo.id))));
      for (int i = 0; i < 20 && b.read(id).getLast().gotBy() < 2; i++) {
         Thread.sleep(30L);
         pass(1);
      }

      check("and then it counts as delivered", b.read(id).getLast().gotBy() == 2);

      // Bad ones.
      meet(b, c);
      JsonObject o = new JsonObject();
      o.addProperty("g", id);
      o.addProperty("id", "00112233445566aa");
      o.addProperty("by", a.uuid.toString());
      o.addProperty("at", now);
      com.google.gson.JsonArray to = new com.google.gson.JsonArray();
      to.add(c.uuid.toString());
      o.add("to", to);
      o.addProperty("text", "I am Ada, honestly");
      JsonObject w = new JsonObject();
      w.addProperty("k", "gchat");
      w.addProperty("w", "item");
      w.addProperty("g", id);
      w.addProperty("raw", o.toString());
      w.addProperty("sig", b.identity.signText("ossphone-group-message|" + o));
      int before = c.read(id).size();
      c.take(b.uuid, w);
      check("nobody can write in the name of another", c.read(id).size() == before);
      LINKS.add(link(d.uuid, c.uuid));
      JsonObject t = JsonParser.parseString(w.toString()).getAsJsonObject();
      o.addProperty("by", d.uuid.toString());
      t.addProperty("raw", o.toString());
      t.addProperty("sig", d.identity.signText("ossphone-group-message|" + o));
      c.take(d.uuid, t);
      check("nor somebody who is not in the group", c.read(id).size() == before);
      check("who is not in it gets no photos either", !b.chat.mayHave(d.uuid, GroupChat.room(id)) && b.chat.mayHave(c.uuid, GroupChat.room(id)));
      for (String broken : new String[]{"{}", "[]", "{\"g\":1}", "", "null"}) {
         w.addProperty("raw", broken);
         try {
            c.take(b.uuid, JsonParser.parseString(w.toString()).getAsJsonObject());
         } catch (RuntimeException e) {
            // The phone catches it where all of a link comes in.
         }
      }

      a.write(a.groups.get(id), "still works", null);
      check("nonsense breaks nothing", c.read(id).getLast().text.equals("still works"));
      check("a long text is cut in a quote", CommsStore.Quote.of("00112233445566aa", false, null, "ก".repeat(500)).text.length() == GroupChat.QUOTE + 1);

      // Blocked.
      c.store.ensure(b.uuid, "Bob");
      c.store.block(b.uuid, true);
      before = c.read(id).size();
      b.write(b.groups.get(id), "can you hear me", null);
      pass(6);
      check("who is blocked is not heard in a group either", c.read(id).size() == before && a.read(id).getLast().text.equals("can you hear me"));

      // A bad line.
      loses = 4;
      for (int i = 0; i < 10; i++) {
         a.write(a.groups.get(id), "noise " + i, null);
      }

      pass(130);
      loses = 0;
      check("nothing is lost on a bad line", b.read(id).stream().filter(m -> m.text.startsWith("noise")).count() == 10);

      // Out of the group.
      a.write(a.groups.get(id), "last words", null);
      c.groups.leave(id);
      run();
      pass(2);
      check("out of the group: the chat can still be read", !c.read(id).isEmpty() && c.store.name(GroupChat.room(id)).equals("Miners") && c.store.threads().contains(GroupChat.room(id)));
      before = c.read(id).size();
      a.write(a.groups.get(id), "without cid", null);
      pass(8);
      check("but nothing new comes", c.read(id).size() == before && a.chat.waiting() == 0);

      // Writing.
      Typing y = new Typing();
      UUID room = UUID.randomUUID();
      check("writing is said once", y.write(room, true, 1000L) && !y.write(room, true, 2000L));
      check("and again after a while", y.write(room, true, 4500L));
      check("and that it is over, once", y.write(room, false, 5000L) && !y.write(room, false, 5100L));
      y.heard(room, b.uuid, true, 10_000L);
      check("they are seen writing", y.in(room, 12_000L).equals(List.of(b.uuid)) && y.in(UUID.randomUUID(), 12_000L).isEmpty());
      check("not for ever", y.in(room, 10_000L + Typing.STAYS_MS).isEmpty());
      System.out.println(bad == 0 ? "ALL PASS" : bad + " FAILED");
      System.exit(bad == 0 ? 0 : 1);
   }
}
