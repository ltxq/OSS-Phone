package dev.ossphone.comms;

import dev.ossphone.air.Air;
import dev.ossphone.air.AirInbox;
import dev.ossphone.air.AirItem;
import dev.ossphone.mc.Mc;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.ossphone.os.Device;
import dev.ossphone.chess.Chess;
import dev.ossphone.pool.Pool;
import dev.ossphone.render.PhoneRenderer;
import dev.ossphone.tiktok.web.WebEngine;
import dev.ossphone.tiktok.web.WebEngineOptions;
import dev.ossphone.tiktok.web.WebPage;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Calls and chat between players who have OSS Phone, anywhere (not only on the same server).
 *
 * <p>A hidden Chrome page (comms.js) holds a PeerJS peer named after this player's UUID: the free PeerJS server
 * only introduces the two sides, then voice (WebRTC, Opus, echo cancelling) and chat (a data channel) go straight
 * between the two computers. Google's free STUN finds the way through home routers; a TURN server can be added in
 * Phone ▸ Network for networks that need one.
 *
 * <p>Every link is checked both ways with the players' Ed25519 keys (see {@link Identity}) before a call or a
 * message is accepted. Messages wait in {@link CommsStore} until the other side acknowledges them.
 */
public final class Comms {
   public static final Logger LOGGER = LoggerFactory.getLogger("ossphone-comms");
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
   /** Peer id prefix on the call network. Kept from the mod's old name so every version can still reach each other. */
   private static final String PREFIX = "pocketphone-";
   private static final long FLUSH_MS = 30_000L;
   /** Mojang's certificates last two days; a fresh one is asked for well before. */
   private static final long PROOF_MS = 3_600_000L;
   private static final long NO_ANSWER_MS = 40_000L;
   private static final Comms INSTANCE = new Comms();

   public enum Net { OFF, STARTING, CONNECTING, ONLINE, OFFLINE, ID_TAKEN, NO_BROWSER }

   public enum CallState { IDLE, OUTGOING, RINGING, ACTIVE }

   /** Saved in comms.json; the user changes TURN in Phone ▸ Network. */
   public static final class Config {
      public List<Host> hosts = new ArrayList<>(List.of(new Host()));
      public List<String> stun = new ArrayList<>(List.of("stun:stun.l.google.com:19302", "stun:stun1.l.google.com:19302"));
      public String turnUrl = "";
      public String turnUser = "";
      public String turnPass = "";
      /** The microphone's name, or empty for the computer's usual one. */
      public String mic = "";
      /** Takes steady noise (fans, keys) out of our voice. */
      public boolean quietNoise = true;
      /** Turns away friend requests from people who can't show a real Minecraft account. */
      public boolean onlyAccounts;
      /** Who sees this phone in Air: OFF, OPEN (while Air is open; friends always) or EVERYONE. */
      public String air = "OPEN";

      public static final class Host {
         public String host = "0.peerjs.com";
         public int port = 443;
         public boolean secure = true;
         public String path = "/";
      }
   }

   /** One data link and how far its two-way identity check got. */
   private static final class Session {
      final String nonce = Identity.linkNonce();
      /** Goes through the server (OSS Link). */
      final boolean relay;
      /**
       * The certificates of this link's encryption, ours and the one the other end showed; empty: not known. A link through
       * the server has none: there both are what the two phones' keys for this very link make ({@link ServerLine#binding}).
       */
      final String mine;
      final String theirs;
      String theirKey;
      String theirName;
      boolean proofOk;
      /** They showed the certificate of the Minecraft account they say they are. */
      boolean account;
      boolean verified;
      /** What a server without account checks calls them (see {@link #followServerId}). */
      JsonObject shown;
      /** Their proof of the account, as long as it could not be checked (Mojang's keys are not here yet). */
      JsonObject unchecked;
      /** The key we knew signed for the one they have now. */
      boolean handedOver;
      /** Their proof was for this very link. Phones before 0.7.5 can't do that, nor confirm a reaction. */
      boolean bound;
      /** No friend, but in a group with us: good for that and nothing else. */
      boolean near;
      /** Takes what Air has to say, too. */
      boolean air;
      /** Whether we are their friend: "yes", "ask" (they want us to be) or "no". Null: a phone from before 0.9, for which everybody is. */
      String friend;

      Session(boolean relay, String mine, String theirs) {
         this.relay = relay;
         this.mine = mine;
         this.theirs = theirs;
      }
   }

   private WebEngine engine;
   private WebPage page;
   private LocalHttp http;
   private volatile Identity identity;
   private final AccountProof accounts = new dev.ossphone.game.MojangAccount();
   private volatile JsonObject myProof;
   private final Air air = new Air(new AirHost());
   private final ServerLine line = new ServerLine(dev.ossphone.game.ServerWire::send, new LineEvents());
   private boolean wasShown;
   private boolean wasOut;
   private final Pool pool = new Pool(new GameLine("pool"));
   private final Chess chess = new Chess(new GameLine("chess"));
   private final dev.ossphone.sport.Sports sports = new dev.ossphone.sport.Sports(new GameLine("sports"));
   private final dev.ossphone.beat.Rooms rooms = new dev.ossphone.beat.Rooms(new RoomLine());
   private final dev.ossphone.voice.Tape tape = new dev.ossphone.voice.Tape(new TapeHost());
   private boolean inWorld;
   private int airTicks;
   private long proofAt;
   /** Until the next try to get one, after a try that brought none. */
   private long proofWait = 30_000L;
   private CommsStore store;
   private Config config;
   private Path dir;
   private PhotoPost photos;
   private UUID me;
   private String myId;
   private String myName;
   private final Map<UUID, Session> sessions = new ConcurrentHashMap<>();
   private final AtomicInteger revision = new AtomicInteger();
   private final HttpClient web = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
   private volatile Net net = Net.OFF;
   private volatile String netHost = "";
   private volatile CallState call = CallState.IDLE;
   private volatile UUID callPeer;
   private volatile boolean callOut;
   private volatile long callBegan;
   private volatile long callStart;
   private volatile boolean muted;
   private volatile String notice;
   private volatile long noticeAt;
   private long lastFlush;
   // Video.
   /** What the page was last told; null: nothing yet. */
   private VideoQuality quality;
   private volatile boolean camOn;
   private volatile boolean raisedForCall;
   private volatile boolean frontCam = true;
   private volatile boolean remoteCam;
   private volatile boolean callVideo;
   private volatile boolean incomingVideo;
   private final java.util.concurrent.atomic.AtomicBoolean encoding = new java.util.concurrent.atomic.AtomicBoolean();
   private Object lastSent;
   private volatile java.awt.image.BufferedImage localPreview;
   private boolean bigPage;
   /** The friend's picture in this call; each call begins with none. */
   private volatile FriendPicture friend = new FriendPicture();
   private String friendUrl;
   /** This browser can't hand over the pictures of a video themselves: its window is filmed instead. */
   private volatile boolean filmPage;

   private Comms() {
   }

   public static Comms get() {
      return INSTANCE;
   }

   // ------------------------------------------------------------ life

   /** Client tick: starts once a world is open, then keeps going (calls and messages arrive in menus too). */
   public void tick(Minecraft mc) {
      if (this.store == null) {
         if (mc.player != null && this.net == Net.OFF) {
            this.start(mc);
         }

         return;
      }

      // First of all: whatever else goes wrong below, hanging up works.
      this.sureItIsOver();
      for (Runnable r = this.soon.poll(); r != null; r = this.soon.poll()) {
         r.run();
      }

      dev.ossphone.game.Quiet.tick(mc);
      dev.ossphone.game.Quiet.due().forEach(n -> this.show(n.app(), n.title(), n.body(), n.with()));
      if (this.engine == null) {
         if (this.net == Net.OFF && mc.player != null && this.needed(mc)) {
            this.connect();
         }

         return;
      }

      this.followBrowser(mc);
      // Left the server (or was thrown out): that ends the call too. A server that only passes the player on to another
      // one shows its own screen meanwhile, and there the call goes on.
      //? if >=1.21 {
      boolean here = mc.level != null || this.inWorld && Mc.screen() instanceof net.minecraft.client.gui.screens.multiplayer.ServerReconfigScreen;
      //?} else {
      /*boolean here = mc.level != null;
      *///?}
      if (this.inWorld && !here) {
         this.hangUp();
      }

      this.inWorld = here;
      if (this.airTicks % 20 == 0) {
         this.followServerId(mc.player == null || mc.getSingleplayerServer() != null && !mc.getSingleplayerServer().isPublished() ? null : mc.player.getUUID());
      }

      boolean out = PhoneRenderer.state().held();
      boolean shows = dev.ossphone.render.Showing.on();
      if (++this.airTicks % (shows ? 5 : 10) == 0 || out != this.wasOut || shows != this.wasShown) {
         // At once when the phone is taken out or put away: others see it in the hand.
         this.wasOut = out;
         this.wasShown = shows;
         this.air.tick(dev.ossphone.game.AirScout.look(mc));
      }

      long now = System.currentTimeMillis();
      if (now - this.proofAt > (this.myProof != null ? PROOF_MS : this.proofWait)) {
         this.proofAt = now;
         this.proofWait = Math.min(PROOF_MS, this.proofWait * 2L);
         this.prove();
      }

      this.line.tick(this.pageReady() && dev.ossphone.game.ServerWire.here(mc), this.me, this.shownNote == null ? null : this.shownNote.toString());
      this.tickGames();
      this.remote.tick();

      if (this.airTicks % 100 == 0) {
         this.sessions.forEach(this::checkAccount);
         this.sessions.forEach(this::checkNear);
      }

      if (this.net == Net.ONLINE && now - this.lastFlush > FLUSH_MS) {
         this.lastFlush = now;
         for (UUID id : this.store.waiting()) {
            Session s = this.sessions.get(id);
            if ((s == null || !s.verified) && this.store.friend(id)) {
               this.js("pp.open", this.at(id));
            }
         }
      }

      this.tellKnown();
      this.lookAround(now);
      if (this.airTicks % 20 == 0) {
         this.photos.tick(this::near);
         if (this.net == Net.ONLINE && this.pageReady()) {
            this.friends.tick(now);
            this.groups.tick(now);
            this.groupChat.tick(now);
         }

         this.groupCalls.tick(now);
      }

      this.followMic();
      this.followNote();
      this.tape.tick();
      this.pumpVideo();
      if (this.call == CallState.OUTGOING && now - this.callBegan > NO_ANSWER_MS) {
         this.say("No answer");
         this.hangUp();
      }

      UUID with = this.callPeer;
      if (this.airTicks % 40 == 0 && with != null && this.callGroup == null && this.call != CallState.IDLE && now - this.callBegan > 3000L) {
         // Should the two ever disagree, the phone would ring or be in a call forever.
         this.js("pp.still", this.at(with));
      }
   }

   private final Friends friends = new Friends(new FriendsHost());
   private int toldKnown = -1;
   private int toldGroups = -1;

   /** Whom the page lets near. */
   private JsonArray known() {
      JsonArray all = new JsonArray();
      this.toldKnown = this.store.changes();
      for (CommsStore.Contact c : this.store.contacts()) {
         UUID id = UUID.fromString(c.uuid);
         if (!this.store.blocked(id)) {
            all.add(id(id));
         }
      }

      this.groupies().forEach(all::add);
      return all;
   }

   /** Those of them who are no friends, but in a group with us. */
   private JsonArray groupies() {
      JsonArray all = new JsonArray();
      this.toldGroups = this.groups.changes();
      for (UUID id : this.groups.near()) {
         if (this.store.contact(id) == null) {
            all.add(id(id));
         }
      }

      return all;
   }

   private void tellKnown() {
      if (this.page != null && (this.toldKnown != this.store.changes() || this.toldGroups != this.groups.changes())) {
         this.page.eval("pp.know(" + this.known() + "," + this.groupies() + ")");
      }
   }

   // ------------------------------------------------------------ groups

   private Groups groups;
   private final GroupCalls groupCalls = new GroupCalls(new GroupCallsHost());
   /** What groups want of the phone: they are locked while they say so, and the phone may be locked while it asks them. */
   private final java.util.Queue<Runnable> soon = new java.util.concurrent.ConcurrentLinkedQueue<>();
   /** The group of the call there is, or null: it is one with a single friend. */
   private volatile String callGroup;
   private volatile String callGroupName = "";

   /** Null until a world was joined. */
   public Groups groups() {
      return this.groups;
   }

   private GroupChat groupChat;
   private final Typing typing = new Typing();

   /** The group whose chat this is, or null: it is the chat of a friend. */
   private String groupOf(UUID chat) {
      return this.store == null ? null : this.store.group(chat);
   }

   /** Opens the chat of a group; it is there from the first time on. */
   public UUID groupRoom(Groups.Group g) {
      UUID room = GroupChat.room(g.id);
      this.store.room(room, g.id, g.name);
      return room;
   }

   /** The group of this chat, if we are still in it. */
   public Groups.Group groupIn(UUID chat) {
      String id = this.groupOf(chat);
      Groups.Group g = id == null || this.groups == null ? null : this.groups.get(id);
      return g != null && g.joined ? g : null;
   }

   /** Something written in this chat would get to somebody. */
   public boolean canWrite(UUID chat) {
      if (this.store == null) {
         return false;
      }

      Groups.Group g = this.groupIn(chat);
      return g != null ? !this.groups.others(g.id).isEmpty() : this.store.friend(chat);
   }

   /** The chat is on the screen now: its people are looked for. */
   public void lookAt(UUID chat) {
      String group = this.groupOf(chat);
      if (group == null) {
         this.reach(chat);
      } else if (this.net == Net.ONLINE && this.groupChat != null) {
         this.groupChat.look(group, System.currentTimeMillis());
      }
   }

   /** Something changed in what is being written; {@code on} false: there is nothing (any more). */
   public void typing(UUID chat, boolean on) {
      if (this.store == null || this.net != Net.ONLINE || !this.typing.write(chat, on, System.currentTimeMillis())) {
         return;
      }

      String group = this.groupOf(chat);
      if (group != null) {
         this.groupChat.typing(group, on);
      } else if (this.verified(chat)) {
         JsonObject d = new JsonObject();
         d.addProperty("k", "typing");
         d.addProperty("on", on);
         this.sendData(this.store.now(chat), d);
      }
   }

   /** Those who are writing in this chat now. */
   public List<UUID> writing(UUID chat) {
      return this.store == null ? List.of() : this.typing.in(this.store.now(chat), System.currentTimeMillis());
   }

   private final class GroupChatHost implements GroupChat.Host {
      @Override
      public UUID me() {
         return Comms.this.me;
      }

      @Override
      public Identity identity() {
         return Comms.this.identity;
      }

      @Override
      public Groups groups() {
         return Comms.this.groups;
      }

      @Override
      public CommsStore store() {
         return Comms.this.store;
      }

      @Override
      public boolean linked(UUID who) {
         return Comms.this.near(who);
      }

      @Override
      public void send(UUID who, JsonObject d) {
         Comms.this.sendData(who, d);
      }

      @Override
      public void dial(UUID who) {
         if (Comms.this.net == Net.ONLINE) {
            Comms.this.soon.add(() -> {
               Comms.this.tellKnown();
               Comms.this.js("pp.open", Comms.this.at(who));
            });
         }
      }

      @Override
      public void came(UUID room, CommsStore.Message m) {
         String what = m.photo != null ? dev.ossphone.os.Lang.t(m.photo.secs > 0 ? "Sent a voice message" : "Sent a photo") : isClip(m.text) ? dev.ossphone.os.Lang.t("Sent a clip") : m.text;
         String by = Comms.this.groups.name(UUID.fromString(m.from));
         Comms.this.typing.heard(room, UUID.fromString(m.from), false, 0L);
         Comms.this.soon.add(() -> Comms.this.notifyChat(room, by + ": " + what));
      }

      @Override
      public void marked(UUID room, UUID by, String emoji) {
         String name = Comms.this.groups.name(by);
         Comms.this.soon.add(() -> Comms.this.notifyChat(room, name + ": " + dev.ossphone.os.Lang.f("Reacted {} to your message", emoji)));
      }

      @Override
      public void fetch(UUID from, UUID room, String id, CommsStore.Photo photo) {
         Comms.this.photos.expect(from, room, id, photo);
      }

      @Override
      public void changed() {
         Comms.this.revision.incrementAndGet();
      }
   }

   /** What becomes of photos and voices that have come. */
   private final class PhotoRooms implements PhotoPost.Rooms {
      @Override
      public boolean mayHave(UUID who, UUID room) {
         return Comms.this.groupChat.mayHave(who, room);
      }

      @Override
      public void came(UUID from, UUID chat, String id, CommsStore.Photo photo, boolean kept) {
         if (chat.equals(from)) {
            Comms.this.acknowledge(from, id);
            if (kept) {
               Comms.this.notifyChat(from, photo.secs > 0 ? "Sent a voice message" : "Sent a photo");
            }
         } else {
            Comms.this.groupChat.photoCame(chat, id);
         }

         Comms.this.revision.incrementAndGet();
      }
   }

   private void acknowledge(UUID peer, String id) {
      JsonObject ack = new JsonObject();
      ack.addProperty("k", "ack");
      ack.addProperty("id", id);
      this.sendData(peer, ack);
   }

   public GroupCalls groupCalls() {
      return this.groupCalls;
   }

   /** So many groups ask us in. */
   public int groupInvitations() {
      return this.groups == null ? 0 : this.groups.invitations();
   }

   public String callGroup() {
      return this.callGroup;
   }

   public UUID me() {
      return this.me;
   }

   /** Who is on the line: a friend, or a group. */
   public String callName() {
      UUID peer = this.callPeer;
      return this.callGroup != null ? this.callGroupName : peer == null || this.store == null ? "" : this.store.name(peer);
   }

   /** Friends, by the ids they are found under now. */
   private List<UUID> found(java.util.Collection<UUID> who) {
      return who.stream().map(this.store::now).distinct().toList();
   }

   public Groups.Group createGroup(String name, java.util.Collection<UUID> friends) {
      Groups.Group g = this.groups.create(name, this.found(friends));
      this.tellKnown();
      return g;
   }

   public void addToGroup(String id, java.util.Collection<UUID> friends) {
      this.groups.add(id, this.found(friends));
      this.tellKnown();
   }

   /** Calls everybody in the group, or comes into the call it has already. */
   public void callGroup(String id) {
      Groups.Group g = this.groups == null ? null : this.groups.get(id);
      if (g == null || !g.joined || this.call != CallState.IDLE) {
         return;
      }

      if (this.net != Net.ONLINE) {
         this.say(this.net == Net.ID_TAKEN ? "Your number is in use elsewhere" : "You're offline — calls need the internet");
         return;
      }

      List<UUID> others = this.groups.others(id);
      if (others.isEmpty()) {
         this.say("Nobody has joined this group yet");
         return;
      }

      java.util.Set<UUID> there = this.groupCalls.there(id);
      synchronized (this.callLock) {
         this.newGroupCall(g, there.isEmpty() ? others.get(0) : there.iterator().next());
         this.callOut = there.isEmpty();
         this.call = CallState.OUTGOING;
      }

      this.tellKnown();
      this.groupCalls.join(id, System.currentTimeMillis());
      this.revision.incrementAndGet();
   }

   private void newGroupCall(Groups.Group g, UUID with) {
      this.callGroup = g.id;
      this.callGroupName = g.name;
      this.callPeer = with;
      this.callBegan = System.currentTimeMillis();
      this.hungUpAt = 0L;
      this.muted = false;
      this.camOn = false;
      this.remoteCam = false;
      this.incomingVideo = false;
      this.callVideo = false;
   }

   private boolean near(UUID who) {
      Session s = this.sessions.get(this.store.now(who));
      return s != null && (s.verified || s.near) && s.bound;
   }

   /** Groups change: who may come near for one, and who no longer. */
   private void checkNear(UUID peer, Session s) {
      if (s.verified || s.theirKey == null || !s.proofOk) {
         return;
      }

      boolean may = s.bound && this.groups.knows(peer, s.theirKey, s.account);
      if (may && !s.near) {
         s.near = true;
         this.js("pp.verified", id(peer), true, true, true);
         this.groupLink(peer);
      } else if (!may && s.near) {
         this.cut(peer);
      }
   }

   /** A link that is good for groups. */
   private void groupLink(UUID peer) {
      this.groups.linked(peer);
      this.groupCalls.linked(peer, System.currentTimeMillis());
      this.groupChat.linked(peer, System.currentTimeMillis());
   }

   private final class GroupsHost implements Groups.Host {
      @Override
      public UUID me() {
         return Comms.this.me;
      }

      @Override
      public String myName() {
         return Comms.this.myName;
      }

      @Override
      public Identity identity() {
         return Comms.this.identity;
      }

      @Override
      public boolean friend(UUID who) {
         return Comms.this.store.friend(who);
      }

      @Override
      public boolean blocked(UUID who) {
         return Comms.this.store.blocked(who);
      }

      @Override
      public String name(UUID who) {
         CommsStore.Contact c = Comms.this.store.contact(who);
         return c == null ? null : c.shown();
      }

      @Override
      public String key(UUID who) {
         CommsStore.Contact c = Comms.this.store.contact(who);
         return c == null ? null : c.key;
      }

      @Override
      public boolean linked(UUID who) {
         return Comms.this.near(who);
      }

      @Override
      public void send(UUID who, JsonObject d) {
         Comms.this.sendData(who, d);
      }

      @Override
      public void dial(UUID who) {
         Comms.this.reach(who);
      }

      @Override
      public void left(String group) {
         Comms.this.groupChat.left(group);
         if (Comms.this.groupCalls.left(group)) {
            Comms.this.soon.add(() -> Comms.this.groupOver(group));
         }
      }

      @Override
      public void notify(String title, String body) {
         Comms.this.soon.add(() -> Comms.this.notifyPhone("phone", title, body));
      }

      @Override
      public void changed() {
         Comms.this.revision.incrementAndGet();
      }
   }

   private final class GroupCallsHost implements GroupCalls.Host {
      @Override
      public List<UUID> others(String group) {
         return Comms.this.groups == null ? List.of() : Comms.this.groups.others(group);
      }

      @Override
      public boolean linked(UUID who) {
         return Comms.this.near(who);
      }

      @Override
      public void dial(UUID who) {
         if (Comms.this.net == Net.ONLINE) {
            Comms.this.tellKnown();
            Comms.this.js("pp.open", Comms.this.at(who));
         }
      }

      @Override
      public void send(UUID who, JsonObject d) {
         Comms.this.sendData(who, d);
      }

      @Override
      public void enter(String group, boolean first) {
         Comms.this.js("pp.groupIn", group, first);
      }

      @Override
      public void with(List<UUID> who) {
         Comms.this.js("pp.groupWith", who.stream().map(Comms.this::at).toList());
      }

      @Override
      public void out() {
         Comms.this.js("pp.groupOut");
      }

      @Override
      public void rings(String group, UUID from) {
         Comms.this.soon.add(() -> Comms.this.groupRings(group, from));
      }

      @Override
      public void begun() {
         Comms.this.soon.add(Comms.this::groupBegun);
      }

      @Override
      public void over(String group) {
         Comms.this.soon.add(() -> Comms.this.groupOver(group));
      }

      @Override
      public void changed() {
         Comms.this.revision.incrementAndGet();
      }
   }

   private void groupRings(String id, UUID from) {
      Groups.Group g = this.groups.get(id);
      boolean rings;
      synchronized (this.callLock) {
         rings = g != null && g.joined && this.call == CallState.IDLE;
         if (rings) {
            this.hushed = dev.ossphone.game.Quiet.hushes(from);
            this.newGroupCall(g, from);
            this.callOut = false;
            this.call = CallState.RINGING;
         }
      }

      if (!rings) {
         this.groupCalls.quiet(id);
         if (g != null) {
            this.notifyPhone("phone", g.name, "A group call has started");
         }

         return;
      }

      this.raise();
      this.revision.incrementAndGet();
   }

   private void groupBegun() {
      synchronized (this.callLock) {
         if (this.callGroup == null || this.call != CallState.OUTGOING) {
            return;
         }

         this.call = CallState.ACTIVE;
      }

      this.connected();
      this.revision.incrementAndGet();
   }

   private void groupOver(String id) {
      if (id.equals(this.callGroup)) {
         this.endCall(this.call == CallState.RINGING ? "missed" : "hangup");
         this.revision.incrementAndGet();
      }
   }

   /** The way of {@link Friends} to the page, the contacts and the player. */
   private final class FriendsHost implements Friends.Host {
      @Override
      public CommsStore store() {
         return Comms.this.store;
      }

      @Override
      public Identity identity() {
         return Comms.this.identity;
      }

      @Override
      public String id() {
         return Comms.this.myId;
      }

      @Override
      public String name() {
         return Comms.this.myName;
      }

      @Override
      public JsonObject proof() {
         return Comms.this.myProof;
      }

      @Override
      public AccountProof accounts() {
         return Comms.this.accounts;
      }

      @Override
      public boolean onlyAccounts() {
         return Comms.this.config != null && Comms.this.config.onlyAccounts;
      }

      @Override
      public void note(String to, String note) {
         Comms.this.js("pp.friendNote", to, note);
      }

      @Override
      public void dial(UUID friend) {
         Comms.this.tellKnown();
         Comms.this.reach(friend);
      }

      @Override
      public void dialOld(UUID who) {
         Comms.this.tellKnown();
         Comms.this.js("pp.open", Comms.this.at(who));
      }

      @Override
      public void moved(UUID shown, JsonObject note) {
         Comms.this.onMoved(shown, note);
      }

      @Override
      public void lookUp(UUID who, Consumer<String> done) {
         for (PlayerInfo p : Comms.this.serverPlayers()) {
            if (p.getProfile().id().equals(who)) {
               done.accept(p.getProfile().name());
               return;
            }
         }

         if (!AccountProof.offline(who)) {
            Comms.this.accountName(who, name -> Minecraft.getInstance().execute(() -> done.accept(name)));
         }
      }

      @Override
      public void befriended(UUID who) {
         Comms.this.tellKnown();
         UUID id = Comms.this.store.now(who);
         Session s = Comms.this.sessions.get(id);
         if (s == null || s.verified || s.theirKey == null || !s.proofOk) {
            return;
         }

         if (s.friend == null) {
            // It thinks that we had everything it said: on a new connection it says it again.
            Comms.this.cut(id);
            Comms.this.reach(id);
            return;
         }

         JsonObject d = new JsonObject();
         d.addProperty("k", "friend");
         d.addProperty("w", "yes");
         Comms.this.sendData(id, d);
         Comms.this.checkVerified(id, s);
      }

      @Override
      public void keyChanged(UUID who, String key) {
         Comms.this.keyChanged(who, key);
      }

      @Override
      public void notify(String title, String body) {
         Comms.this.notifyPhone("contacts", title, body);
      }

      @Override
      public void changed() {
         Comms.this.revision.incrementAndGet();
      }
   }

   private void cut(UUID now) {
      this.sessions.remove(now);
      this.js("pp.verified", id(now), false);
   }

   private void keyChanged(UUID who, String key) {
      this.store.setKey(who, key, false);
      this.notifyPhone("phone", this.store.name(who), "Identity key changed — check before talking");
   }

   public void acceptFriend(UUID id) {
      this.friends.accept(id);
   }

   public void declineFriend(UUID id) {
      this.friends.decline(id, System.currentTimeMillis());
   }

   /** Out of the contacts, and out of reach for them. Returns what brings them back. */
   public Runnable remove(UUID id) {
      UUID now = this.store.now(id);
      this.friends.removed(id);
      Runnable back = this.store.remove(id);
      if (this.callGroup == null && now.equals(this.callPeer)) {
         this.hangUp();
      }

      this.cut(now);
      this.tellKnown();
      this.revision.incrementAndGet();
      return () -> {
         back.run();
         this.revision.incrementAndGet();
      };
   }

   private final Presence presence = new Presence();

   /** Asks after the friends whose names are on the screen, so that it can say who is online. */
   private void lookAround(long now) {
      if (this.net != Net.ONLINE) {
         this.presence.forget();
         return;
      }

      if (this.call == CallState.IDLE) {
         UUID id = this.presence.next(who -> this.verified(who) || this.store.blocked(who) || !this.store.friend(who), now);
         if (id != null) {
            this.js("pp.open", this.at(id));
         }
      }

      if (this.airTicks % 20 == 0 && this.presence.watched(now)) {
         this.revision.incrementAndGet();
      }
   }

   /** These friends are on the screen now: {@link #presence(UUID)} will know about them soon. */
   public void showing(java.util.Collection<UUID> who) {
      if (this.store != null) {
         java.util.Set<UUID> all = new java.util.LinkedHashSet<>();
         who.forEach(id -> all.add(this.store.now(id)));
         if (this.remote != null && this.remote.showsFriends()) {
            this.store.friends().forEach(c -> all.add(UUID.fromString(c.uuid)));
         }

         this.presence.shown(all, System.currentTimeMillis());
      }
   }

   /** Who is there, by their names on the network: for the list on the player's real phone. */
   JsonObject whoIsThere() {
      JsonObject o = new JsonObject();
      for (CommsStore.Contact c : this.store.friends()) {
         UUID id = UUID.fromString(c.uuid);
         Presence.State s = this.presence(id);
         if (s != Presence.State.UNKNOWN) {
            o.addProperty(this.at(id), s == Presence.State.ONLINE);
         }
      }

      return o;
   }

   /** Whether somebody has their game open now. */
   public Presence.State presence(UUID id) {
      if (this.store == null || this.store.blocked(id) || !this.store.friend(id)) {
         return Presence.State.UNKNOWN;
      }

      return this.presence.of(this.store.now(id), this.verified(id), System.currentTimeMillis());
   }

   private void sureItIsOver() {
      long hung = this.hungUpAt;
      if (hung == 0L || System.currentTimeMillis() - hung <= HANG_UP_MS) {
         return;
      }

      // The page does not answer: hanging up works all the same. It may still be in the call and send our voice, so it
      // begins anew.
      LOGGER.warn("OSS Phone: the call page did not end the call");
      this.endCall("local");
      WebPage p = this.page;
      if (p != null) {
         p.reload();
      }
   }

   private static final java.util.concurrent.ExecutorService GAMES = java.util.concurrent.Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon(true).name("OSS Phone games").factory());
   private final java.util.concurrent.atomic.AtomicBoolean ticking = new java.util.concurrent.atomic.AtomicBoolean();

   /** Not on the game's thread: a match is locked while the phone paints it. */
   private void tickGames() {
      if (this.ticking.compareAndSet(false, true)) {
         GAMES.execute(() -> {
            try {
               this.pool.tick();
               this.chess.tick();
               this.sports.tick();
               this.rooms.tick();
            } catch (RuntimeException | LinkageError e) {
               LOGGER.warn("OSS Phone: a game with a friend failed", e);
            } finally {
               this.ticking.set(false);
            }
         });
      }
   }

   private volatile boolean woken;

   /** Asks for the connection now. */
   public void wake() {
      this.woken = true;
   }

   /**
    * The hidden browser takes some 180 MB, so it waits until somebody could need it: the phone was taken out, there are
    * friends who may call, or somebody is near (to see each other's phones).
    */
   private boolean needed(Minecraft mc) {
      if (this.woken || PhoneRenderer.state().held()) {
         return true;
      }

      if (++this.airTicks % 20 != 0) {
         return false;
      }

      if (!this.store.contacts().isEmpty() || !this.store.waiting().isEmpty() || this.remote != null && this.remote.on()) {
         return true;
      }

      dev.ossphone.air.Air.Scene around = dev.ossphone.game.AirScout.look(mc);
      return around != null && !around.near().isEmpty();
   }

   private void prove() {
      this.accounts.mine(this.me, this.identity.publicKey(), proof -> {
         if (proof != null) {
            boolean late = this.myProof == null;
            this.myProof = proof;
            if (late) {
               // It took longer than the first links did: those who saw a phone without an account hear of it now.
               JsonObject d = new JsonObject();
               d.addProperty("k", "account");
               d.add("account", proof);
               this.sessions.keySet().forEach(to -> this.sendData(to, d));
            }
         } else if (this.myProof == null && !AccountProof.offline(this.me)) {
            LOGGER.info("OSS Phone: no account certificate; others will see this phone as not verified");
         }
      });
   }

   /** Sends our camera picture while the camera is on, and sizes the page for the other side's picture. */
   private void pumpVideo() {
      boolean inCall = this.call == CallState.OUTGOING || this.call == CallState.ACTIVE;
      boolean watching = this.call == CallState.ACTIVE && this.remoteCam;
      if (watching != (this.friendUrl != null) && this.http != null) {
         if (watching) {
            this.friendUrl = this.http.receive(this.friend::take);
            this.js("pp.frames", this.friendUrl);
         } else {
            this.http.forget(this.friendUrl);
            this.friendUrl = null;
            this.js("pp.frames", "");
         }
      }

      boolean wantBig = watching && this.filmPage;
      VideoQuality q = VideoQuality.now();
      if (inCall && q != this.quality) {
         // Before the first picture of a call, or changed in the middle of one.
         this.quality = q;
         this.js("pp.quality", q.w, q.h, q.rate);
         if (this.bigPage && this.page != null) {
            this.page.resize(q.w, q.h, 1.0);
            this.page.setFrameRate(q.fps);
         }
      }

      if (wantBig != this.bigPage && this.page != null) {
         this.bigPage = wantBig;
         if (wantBig) {
            this.page.resize(q.w, q.h, 1.0);
            this.page.setFrameRate(q.fps);
         } else {
            this.page.resize(64, 64, 1.0);
            this.page.setFrameRate(1);
         }
      }

      this.sendPicture();
   }

   /** The client thread, every tick and before each time the phone is drawn: a tick is too slow for a smooth picture. */
   public void sendPicture() {
      if (this.call != CallState.OUTGOING && this.call != CallState.ACTIVE || !this.camOn) {
         return;
      }

      if (this.remote.camera()) {
         // They see the real one.
         java.awt.image.BufferedImage real = this.remote.mirror();
         this.localPreview = real != null ? real : realCameraSign();
         this.lastSent = null;
         return;
      }

      VideoQuality q = VideoQuality.now();
      // Front camera: the character drawn on its own (the game view stays as it is); back camera: the game view.
      // Behind the player is not what the player sees.
      Scenery around = this.frontCam ? scenery() : null;
      dev.ossphone.camera.Shot taken = this.frontCam ? null : Device.get().viewShot();
      java.awt.image.BufferedImage view = taken == null ? null : taken.image();
      java.awt.image.BufferedImage face = null;
      if (this.frontCam) {
         dev.ossphone.render.SelfieCam.request();
         taken = dev.ossphone.render.SelfieCam.shot();
         face = taken == null ? null : taken.image();
      }

      // Nothing until the first selfie picture is there: the game view is not what the front camera sees.
      boolean front = this.frontCam;
      Object marker = front ? face : view;
      if (marker == null || marker == this.lastSent || !this.encoding.compareAndSet(false, true)) {
         return;
      }

      this.lastSent = marker;
      java.awt.image.BufferedImage faceNow = face;
      long at = taken.at();
      Thread.ofVirtual().start(() -> {
         try {
            java.awt.image.BufferedImage frame = front ? selfieFrame(faceNow, around, q) : portrait(view, q);
            this.localPreview = frame;
            LocalHttp http = this.http;
            if (http != null && this.camOn) {
               // With the time when it was taken: the way there takes now longer, now shorter.
               http.pipe().send(PagePipe.Kind.CALL, i420(frame), frame.getWidth(), frame.getHeight(), at / 1000L);
            }
         } catch (Exception e) {
            LOGGER.debug("video frame failed", e);
         } finally {
            this.encoding.set(false);
         }
      });
   }

   private static java.awt.image.BufferedImage realSign;

   /** Our own small picture until the first one of the real camera is here. */
   private static java.awt.image.BufferedImage realCameraSign() {
      if (realSign == null) {
         java.awt.image.BufferedImage b = new java.awt.image.BufferedImage(432, 768, java.awt.image.BufferedImage.TYPE_INT_RGB);
         java.awt.Graphics2D g = b.createGraphics();
         g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
         g.setColor(new java.awt.Color(44, 44, 46));
         g.fillRect(0, 0, 432, 768);
         dev.ossphone.os.Icons.VIDEO.draw(g, 216.0F, 384.0F, 150.0F, java.awt.Color.WHITE);
         g.dispose();
         realSign = b;
      }

      return realSign;
   }

   private final java.util.concurrent.atomic.AtomicBoolean trying = new java.util.concurrent.atomic.AtomicBoolean();
   private Object triedOf;
   private volatile java.awt.image.BufferedImage tried;

   /** The client thread: the picture the front camera would send, without a call too. Each time asks for the next one. */
   public java.awt.image.BufferedImage tryPicture() {
      boolean sending = (this.call == CallState.OUTGOING || this.call == CallState.ACTIVE) && this.camOn;
      if (sending && this.frontCam) {
         return this.localPreview;
      }

      VideoQuality q = VideoQuality.now();
      dev.ossphone.render.SelfieCam.request();
      java.awt.image.BufferedImage face = dev.ossphone.render.SelfieCam.latest();
      Scenery around = scenery();
      if (face != null && face != this.triedOf && this.trying.compareAndSet(false, true)) {
         this.triedOf = face;
         Thread.ofVirtual().start(() -> {
            try {
               this.tried = selfieFrame(face, around, q);
            } finally {
               this.trying.set(false);
            }
         });
      }

      return this.tried;
   }

   /** How tall a picture of the game's view a call needs now: behind the player's own picture it may be a blur. */
   public int viewHeight() {
      return this.frontCam ? VideoQuality.LOW.h : VideoQuality.now().h;
   }

   /** What goes behind the player: a picture, and by how much of its height it has moved to the left since. */
   record Scenery(java.awt.image.BufferedImage image, float moved, boolean blur) {
   }

   /** The client thread: the world behind the player. */
   private static Scenery scenery() {
      var mc = Minecraft.getInstance();
      boolean blur = dev.ossphone.OssConfig.get().blurBackground();
      if (mc.player == null) {
         return new Scenery(null, 0.0F, blur);
      }

      if (blur || !dev.ossphone.render.BehindCam.works()) {
         // The game's own view, which costs nothing more. Only its colours are right, so no more is shown of it.
         return new Scenery(Device.get().viewfinder(), 0.0F, true);
      }

      var look = dev.ossphone.render.BehindCam.look();
      if (look == null) {
         return new Scenery(null, 0.0F, blur);
      }

      // Turned since: the picture moves along until the next one is there.
      double by = Math.max(-40.0, Math.min(40.0, Math.IEEEremainder(dev.ossphone.render.BehindCam.yaw(mc.player) - look.yaw(), 360.0)));
      return new Scenery(look.image(), (float)(Math.tan(Math.toRadians(by)) * 0.5 / Math.tan(Math.toRadians(look.view() * 0.5))), blur);
   }

   private record Behind(java.awt.image.BufferedImage of, boolean blur, VideoQuality q, int w, int[] pixels) {
   }

   /** The surroundings change less often than the player's picture in front of them. */
   private static volatile Behind behind;

   private static int[] pixels(java.awt.image.BufferedImage img) {
      return ((java.awt.image.DataBufferInt)img.getRaster().getDataBuffer()).getData();
   }

   /** The character in front of what is behind it, as others see it: not turned over. */
   static synchronized java.awt.image.BufferedImage selfieFrame(java.awt.image.BufferedImage face, Scenery around, VideoQuality q) {
      Behind b = behind;
      if (around.blur && around.image != null) {
         b = soft(around.image, q);
         behind = b;
      } else if (b == null || b.of != around.image || b.blur != around.blur || b.q != q) {
         java.awt.image.BufferedImage wide = surroundings(around.image, q);
         b = new Behind(around.image, around.blur, q, wide.getWidth(), pixels(wide));
         behind = b;
      }

      java.awt.image.BufferedImage out = new java.awt.image.BufferedImage(q.w, q.h, java.awt.image.BufferedImage.TYPE_INT_RGB);
      int[] to = pixels(out);
      int from = Math.max(0, Math.min(b.w - q.w, (b.w - q.w) / 2 + Math.round(around.moved * q.h)));
      for (int y = 0; y < q.h; y++) {
         System.arraycopy(b.pixels, y * b.w + from, to, y * q.w, q.w);
      }

      if (face.getWidth() == q.w && face.getHeight() == q.h) {
         // Every pixel is the player's or it is not: no need to mix.
         int[] mine = pixels(face);
         for (int i = 0; i < to.length; i++) {
            if (mine[i] < 0) {
               to[i] = mine[i] & 0xFFFFFF;
            }
         }
      } else {
         java.awt.Graphics2D g = out.createGraphics();
         g.drawImage(face, 0, 0, q.w, q.h, null);
         g.dispose();
      }

      return out;
   }

   private static final int SOFT_H = 48;
   private static Object softOf;
   private static int[] softTo;
   private static float[] softNow;
   private static int softW;
   private static long softAt;

   /**
    * The blurred surroundings: they come only a few times a second, so each picture goes a part of the way to the newest
    * ones. Changed all at once they would jerk behind the player.
    */
   private static Behind soft(java.awt.image.BufferedImage around, VideoQuality q) {
      int w = Math.max(q.w, Math.round((float)around.getWidth() * q.h / around.getHeight()));
      int sw = Math.max(1, Math.round((float)SOFT_H * w / q.h));
      if (softOf != around || softW != sw) {
         java.awt.image.BufferedImage small = new java.awt.image.BufferedImage(sw, SOFT_H, java.awt.image.BufferedImage.TYPE_INT_RGB);
         java.awt.Graphics2D g = small.createGraphics();
         g.drawImage(around.getScaledInstance(sw, SOFT_H, java.awt.Image.SCALE_AREA_AVERAGING), 0, 0, null);
         g.dispose();
         softOf = around;
         softTo = pixels(small);
      }

      long now = System.nanoTime();
      boolean fresh = softNow == null || softW != sw || now - softAt > 1_000_000_000L;
      float part = fresh ? 1.0F : 1.0F - (float)Math.exp((softAt - now) / 1.1E8);
      softAt = now;
      softW = sw;
      if (softNow == null || softNow.length != softTo.length * 3) {
         softNow = new float[softTo.length * 3];
      }

      java.awt.image.BufferedImage small = new java.awt.image.BufferedImage(sw, SOFT_H, java.awt.image.BufferedImage.TYPE_INT_RGB);
      int[] px = pixels(small);
      for (int i = 0, k = 0; i < px.length; i++) {
         int out = 0;
         for (int s = 16; s >= 0; s -= 8, k++) {
            softNow[k] += ((softTo[i] >> s & 255) - softNow[k]) * part;
            out |= Math.round(softNow[k]) << s;
         }

         px[i] = out;
      }

      java.awt.image.BufferedImage wide = new java.awt.image.BufferedImage(w, q.h, java.awt.image.BufferedImage.TYPE_INT_RGB);
      java.awt.Graphics2D g = wide.createGraphics();
      g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      g.drawImage(small, 0, 0, w, q.h, null);
      g.dispose();
      return new Behind(around, true, q, w, pixels(wide));
   }

   /** As high as the call's picture, and at least as wide. */
   private static java.awt.image.BufferedImage surroundings(java.awt.image.BufferedImage around, VideoQuality q) {
      int w = around == null ? q.w : Math.max(q.w, Math.round((float)around.getWidth() * q.h / around.getHeight()));
      java.awt.image.BufferedImage out = new java.awt.image.BufferedImage(w, q.h, java.awt.image.BufferedImage.TYPE_INT_RGB);
      java.awt.Graphics2D g = out.createGraphics();
      if (around == null) {
         g.setPaint(new java.awt.GradientPaint(0, 0, new java.awt.Color(120, 168, 255), 0, q.h, new java.awt.Color(70, 110, 60)));
         g.fillRect(0, 0, w, q.h);
      } else {
         g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
         g.drawImage(around, 0, 0, w, q.h, null);
      }

      g.dispose();
      return out;
   }

   /** The middle of the game view, cut to a 9:16 portrait picture. */
   static java.awt.image.BufferedImage portrait(java.awt.image.BufferedImage src, VideoQuality q) {
      int w = src.getWidth();
      int h = src.getHeight();
      if (w == q.w && h == q.h) {
         return src;
      }

      float want = (float)q.w / q.h;
      int cw = Math.min(w, Math.round(h * want));
      int ch = Math.min(h, Math.round(cw / want));
      int sx = (w - cw) / 2;
      int sy = (h - ch) / 2;
      java.awt.image.BufferedImage out = new java.awt.image.BufferedImage(q.w, q.h, java.awt.image.BufferedImage.TYPE_INT_RGB);
      java.awt.Graphics2D g = out.createGraphics();
      g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      g.drawImage(src, 0, 0, q.w, q.h, sx, sy, sx + cw, sy + ch, null);
      g.dispose();
      return out;
   }

   /**
    * Brightness for each pixel, then blue and red for each four, as a video has them (I420, BT.601): the page puts that
    * into the call as it is. Less than half of what the plain colours are, which now and then did not arrive in time.
    */
   public static byte[] i420(java.awt.image.BufferedImage img) {
      return i420(pixels(img), img.getWidth(), img.getHeight());
   }

   static byte[] i420(int[] from, int w, int h) {
      int blue = w * h;
      int red = blue + w * h / 4;
      byte[] to = dev.ossphone.camera.Spare.bytes(w * h * 3 / 2);
      for (int y = 0; y < h; y += 2) {
         for (int x = 0; x < w; x += 2) {
            int r = 0;
            int g = 0;
            int b = 0;
            for (int k = 0; k < 4; k++) {
               int at = (y + (k >> 1)) * w + x + (k & 1);
               int v = from[at];
               int vr = v >> 16 & 255;
               int vg = v >> 8 & 255;
               int vb = v & 255;
               to[at] = (byte)((66 * vr + 129 * vg + 25 * vb + 128 >> 8) + 16);
               r += vr;
               g += vg;
               b += vb;
            }

            to[blue++] = (byte)((-38 * r - 74 * g + 112 * b + 512 >> 10) + 128);
            to[red++] = (byte)((112 * r - 94 * g - 18 * b + 512 >> 10) + 128);
         }
      }

      return to;
   }

   private synchronized void start(Minecraft mc) {
      try {
         this.me = mc.getUser().getProfileId();
         this.myName = mc.getUser().getName();
         this.myId = id(this.me);
         this.dir = this.ownFolder(Device.get().dataDir().resolve("comms"));
         this.identity = Identity.load(this.dir.resolve("identity.json"), WebEngineOptions.defaultDataDir().resolveSibling("OssPhone").resolve("Keys"), this.me);
         // Before the store: with that the phone counts as started.
         this.groups = new Groups(new GroupsHost(), this.dir.resolve("groups.json"));
         this.groupChat = new GroupChat(new GroupChatHost(), this.dir.resolve("groupchat.json"));
         CommsStore book = new CommsStore(this.dir);
         this.photos = new PhotoPost(book, this::sendData, new PhotoRooms());
         this.store = book;
         this.config = this.loadConfig();
         this.remote = new Remote(this, this.dir);
      } catch (Exception e) {
         LOGGER.error("OSS Phone calls could not start", e);
         this.net = Net.OFFLINE;
      }

      this.revision.incrementAndGet();
   }

   private synchronized void connect() {
      try {
         this.http = new LocalHttp();
         Path data = freeBrowser(WebEngineOptions.defaultDataDir().resolveSibling("OssPhone"));
         // The page asks for the mic; this flag answers yes without a prompt (the browser has no window to show one).
         this.engine = new WebEngine(new WebEngineOptions(data, "", List.of("--use-fake-ui-for-media-stream")));
         this.engine.addStatusListener(this::onEngine);
         this.net = Net.STARTING;
         this.engine.start();
         this.page = this.engine.createPage(new WebPage.Options("comms", 64, 64, 1.0, WebPage.Format.JPEG, 88, "", this.http.url("comms.html")));
         this.page.onMessage(this::onPage);
         this.page.setFrameRate(1);
         Runtime.getRuntime().addShutdownHook(new Thread(this::shutdown, "ossphone-comms-shutdown"));
         LOGGER.info("OSS Phone calls: starting as {} (tester: {})", this.myId, this.http.url("tester.html"));
      } catch (Exception e) {
         LOGGER.error("OSS Phone calls could not start", e);
         this.net = Net.OFFLINE;
      }

      this.revision.incrementAndGet();
   }

   /** Kept open as long as the game runs: it says that the folder is in use. */
   private java.nio.channels.FileChannel folderHeld;

   /** The phone's folder; a second game that runs from the same game folder meanwhile gets one for its account. */
   private Path ownFolder(Path usual) throws java.io.IOException {
      if (this.hold(usual)) {
         return usual;
      }

      Path own = usual.resolveSibling("comms-" + this.me);
      if (!Files.exists(own)) {
         Files.createDirectories(own);
         for (String f : List.of("identity.json", "comms.json", "contacts.json")) {
            if (Files.exists(usual.resolve(f))) {
               Files.copy(usual.resolve(f), own.resolve(f));
            }
         }
      }

      this.hold(own);
      LOGGER.info("OSS Phone: another Minecraft uses this phone's folder, so this one keeps its chats in {}", own.getFileName());
      return own;
   }

   private boolean hold(Path folder) {
      try {
         Files.createDirectories(folder);
         java.nio.channels.FileChannel c = java.nio.channels.FileChannel.open(folder.resolve("in-use.lock"), java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.WRITE);
         if (c.tryLock() != null) {
            this.folderHeld = c;
            return true;
         }

         c.close();
         return false;
      } catch (java.nio.channels.OverlappingFileLockException e) {
         return false;
      } catch (java.io.IOException e) {
         // No locks on this disk: as before.
         return true;
      }
   }

   /** Two games on one computer (say, two versions of Minecraft) can't share a browser: each takes the first free one. */
   static Path freeBrowser(Path in) {
      for (int i = 1; i <= 8; i++) {
         Path p = in.resolve(i == 1 ? "Comms" : "Comms-" + i);
         if (WebEngine.free(p)) {
            return p;
         }
      }

      return in.resolve("Comms");
   }

   // ------------------------------------------------------------ servers that give players other ids

   private UUID shownAs;
   private volatile JsonObject shownNote;
   private final Map<UUID, Long> askedBefore = new ConcurrentHashMap<>();

   private static String movedText(String shown, String real) {
      return "ossphone-moved|" + shown + "|" + real;
   }

   /**
    * A server without account checks makes up ids from the names. Whoever adds a player from its list knows only that
    * one, so the phone is there under it as well, and tells where it really is.
    */
   private void followServerId(UUID shown) {
      UUID as = shown == null || shown.equals(this.me) ? null : shown;
      if (java.util.Objects.equals(as, this.shownAs) || this.net != Net.ONLINE) {
         return;
      }

      this.shownAs = as;
      this.shownNote = null;
      if (as == null) {
         this.js("pp.alias", "", new JsonObject());
         return;
      }

      try {
         this.shownNote = movedNote(this.identity, as, this.me);
         this.js("pp.alias", id(as), this.shownNote);
      } catch (Exception e) {
         LOGGER.warn("OSS Phone: can't be found by this server's id", e);
      }
   }

   public static JsonObject movedNote(Identity identity, UUID shown, UUID real) throws Exception {
      JsonObject o = new JsonObject();
      o.addProperty("k", "moved");
      o.addProperty("shown", id(shown));
      o.addProperty("id", id(real));
      o.addProperty("pub", identity.publicKey());
      o.addProperty("sig", identity.signText(movedText(id(shown), id(real))));
      return o;
   }

   private void onMoved(UUID shown, JsonObject d) {
      UUID real = uuid(d.get("id").getAsString());
      String key = d.get("pub").getAsString();
      if (real == null || real.equals(this.me) || !Identity.verifyText(key, d.get("sig").getAsString(), movedText(id(shown), id(real)))) {
         return;
      }

      UUID old = this.store.now(shown);
      if (!this.store.move(shown, real, key)) {
         LOGGER.warn("OSS Phone: {} says it is {}, but has another key", shown, real);
         return;
      }

      LOGGER.info("OSS Phone: the player this server calls {} is found as {}", shown, real);
      this.groups.moved(old, real);
      dev.ossphone.OssConfig.get().moved(shown, real);
      dev.ossphone.OssConfig.get().moved(old, real);
      this.sessions.remove(shown);
      if (shown.equals(this.callPeer) || old.equals(this.callPeer)) {
         this.callPeer = real;
      }

      this.js("pp.moved", id(shown), id(real));
      if (!old.equals(shown) && !old.equals(real)) {
         this.js("pp.moved", id(old), id(real));
      }

      if (this.verified(real)) {
         // We were linked all along: what was written to them under the other id can go now.
         this.sendWaiting(real);
      } else {
         this.tellKnown();
         this.reach(real);
      }
   }

   /** Not found: perhaps they have a new id since, which the one the server gave them still leads to. */
   private void onUnavailable(UUID peer) {
      long now = System.currentTimeMillis();
      if (!this.store.friend(peer)) {
         return;
      }

      for (UUID shown : this.store.before(peer)) {
         Long asked = this.askedBefore.get(shown);
         if (asked == null || now - asked > 60_000L) {
            this.askedBefore.put(shown, now);
            this.js("pp.open", id(shown));
         }
      }
   }

   public void shutdown() {
      if (this.call != CallState.IDLE && this.page != null) {
         // The game is being closed during a call: say so, or the other side sits in a dead call for half a minute.
         try {
            this.groupCalls.leave();
            this.page.evalString("pp.hangup(),'ok'").get(500, java.util.concurrent.TimeUnit.MILLISECONDS);
            Thread.sleep(200L);
         } catch (Exception ignored) {
         }
      }

      try {
         if (this.engine != null) {
            this.engine.close();
         }

         if (this.http != null) {
            this.http.close();
         }
      } catch (RuntimeException ignored) {
      }
   }

   private void onEngine(WebEngine.Status status) {
      if (status == WebEngine.Status.NO_BROWSER || status == WebEngine.Status.FAILED) {
         this.net = Net.NO_BROWSER;
         this.revision.incrementAndGet();
         if (status == WebEngine.Status.NO_BROWSER) {
            this.lacksBrowser = true;
         }

         this.browserAt = System.currentTimeMillis();
      }
   }

   private volatile boolean lacksBrowser;
   private volatile long browserAt;
   private long browserWait = 30_000L;
   private boolean browserTold;

   /**
    * Without a browser nobody sees this player's phone, nor they anybody's. A Mac has none that will do unless one was
    * installed: the player is told once, and it is looked for again, as it may have been installed or only failed to start.
    */
   private void followBrowser(Minecraft mc) {
      if (this.net != Net.NO_BROWSER || mc.player == null) {
         return;
      }

      if (this.lacksBrowser && !this.browserTold) {
         this.browserTold = true;
         this.notifyPhone("air", "Others can't see your phone", "This computer needs Chrome or Edge for it. Open Air to get it.");
      }

      if (System.currentTimeMillis() - this.browserAt > this.browserWait) {
         this.browserAt = System.currentTimeMillis();
         this.browserWait = Math.min(600_000L, this.browserWait * 2L);
         this.engine.start();
      }
   }

   /** Whether the browser is missing; and while one is being downloaded, how much of it is here (else -1). */
   public boolean lacksBrowser() {
      return this.net == Net.NO_BROWSER;
   }

   public float browserComes() {
      WebEngine e = this.engine;
      return e != null && e.status() == WebEngine.Status.INSTALLING ? e.installProgress() : -1.0F;
   }

   /** The player does not want to wait for the next try: starts the browser, or asks the network once more. */
   public void tryAgain() {
      if (this.engine == null) {
         return;
      }

      if (this.net == Net.NO_BROWSER) {
         this.browserAt = System.currentTimeMillis();
         this.engine.start();
      } else if (this.net != Net.ONLINE && this.net != Net.STARTING && this.call == CallState.IDLE && this.pageReady()) {
         this.sendStart();
      }
   }

   /** What the hidden browser of the calls is doing, or null if there is none yet. */
   public WebEngine.Status browser() {
      WebEngine e = this.engine;
      return e == null ? null : e.status();
   }

   /** Whether this player is in a world at all: outside of one nobody can be seen. */
   public boolean inWorld() {
      return this.inWorld;
   }

   /** The player wants Chrome to be downloaded for the phone. */
   public void getBrowser() {
      if (this.engine != null) {
         this.engine.installBrowser();
      }
   }

   // ------------------------------------------------------------ config

   private Config loadConfig() {
      Config c = dev.ossphone.SafeFile.read(this.dir.resolve("comms.json"), s -> GSON.fromJson(s, Config.class));
      if (c != null) {
         return c;
      }

      c = new Config();
      this.saveConfig(c);
      return c;
   }

   private void saveConfig(Config c) {
      try {
         dev.ossphone.SafeFile.write(this.dir.resolve("comms.json"), GSON.toJson(c));
      } catch (Exception e) {
         LOGGER.warn("OSS Phone: could not save comms.json", e);
      }
   }

   public Config config() {
      return this.config;
   }

   /** Saves TURN settings and reconnects with them. */
   public void setTurn(String url, String user, String pass) {
      if (this.config == null) {
         return;
      }

      this.config.turnUrl = url.strip();
      this.config.turnUser = user.strip();
      this.config.turnPass = pass;
      this.saveConfig(this.config);
      this.sendStart();
      this.say("Network settings saved");
   }

   public void setOnlyAccounts(boolean on) {
      if (this.config != null) {
         this.config.onlyAccounts = on;
         this.saveConfig(this.config);
         this.revision.incrementAndGet();
      }
   }

   private JsonObject startArgs() {
      JsonObject o = new JsonObject();
      o.addProperty("id", this.myId);
      o.add("hosts", GSON.toJsonTree(this.config.hosts));
      o.add("iceServers", this.ownServers());
      o.add("friends", this.known());
      o.add("group", this.groupies());
      o.addProperty("mic", this.config.mic == null ? "" : this.config.mic);
      o.addProperty("noise", this.config.quietNoise);
      return o;
   }

   private JsonArray ownServers() {
      JsonArray ice = new JsonArray();
      for (String s : this.config.stun) {
         JsonObject e = new JsonObject();
         e.addProperty("urls", s);
         ice.add(e);
      }

      if (!this.config.turnUrl.isBlank()) {
         JsonObject t = new JsonObject();
         t.addProperty("urls", this.config.turnUrl);
         t.addProperty("username", this.config.turnUser);
         t.addProperty("credential", this.config.turnPass);
         ice.add(t);
      }

      return ice;
   }

   /** All that help to find a way to somebody now, the server of the game among them. */
   JsonArray iceServers() {
      JsonArray all = this.ownServers();
      JsonObject b = this.between;
      if (b != null) {
         all.add(b);
      }

      return all;
   }

   /** What the app on the player's own phone needs to call their contacts while the game is closed. */
   JsonObject forCalls() {
      JsonObject o = new JsonObject();
      o.addProperty("id", this.myId);
      o.addProperty("name", this.myName);
      o.addProperty("pub", this.identity.publicKey());
      o.addProperty("key", this.identity.secret());
      if (this.identity.before() != null) {
         o.add("was", this.identity.before());
      }

      // Not the proof of the account: with it a phone that was removed could go on as this one until the proof runs out.
      // Friends know the key already.
      JsonArray all = new JsonArray();
      for (CommsStore.Contact c : this.store.friends()) {
         UUID who = UUID.fromString(c.uuid);
         if (this.store.blocked(who)) {
            continue;
         }

         JsonObject e = new JsonObject();
         e.addProperty("id", this.at(who));
         e.addProperty("name", c.shown());
         if (c.key != null) {
            e.addProperty("key", c.key);
         }

         all.add(e);
      }

      o.add("contacts", all);
      o.add("iceServers", this.ownServers());
      o.add("hosts", GSON.toJsonTree(this.config.hosts));
      return o;
   }

   /** Whoever had a copy of this phone's key can't use it any longer with friends who have met the new one. */
   void renewIdentity() {
      try {
         this.identity = this.identity.renew(this.dir.resolve("identity.json"), WebEngineOptions.defaultDataDir().resolveSibling("OssPhone").resolve("Keys"), this.me);
         this.myProof = null;
         this.shownNote = null;
         this.shownAs = null;
         this.proofAt = 0L;
         this.proofWait = 5000L;
         if (this.page != null && this.call == CallState.IDLE) {
            this.sendStart();
         }
      } catch (Exception e) {
         LOGGER.error("OSS Phone: could not make a new key", e);
      }
   }

   private volatile Remote remote;

   /** The app on a real phone; null until calls have started. */
   public Remote remote() {
      return this.remote;
   }

   String playerName() {
      return this.myName;
   }

   String nameOf(UUID who) {
      return this.store.name(who);
   }

   void changed() {
      this.revision.incrementAndGet();
   }

   void eval(String code) {
      if (this.page != null) {
         this.page.eval(code);
      }
   }

   private void sendStart() {
      this.sessions.clear();
      this.shownAs = null;
      this.quality = null;
      dev.ossphone.os.Emoji.paintedBy(e -> this.js("pp.emoji", e));
      this.line.reset();
      this.page.eval("pp.start(" + this.startArgs() + ")");
      this.js("pp.relay", this.line.ready());
      this.page.eval("pp.between(" + this.between + ")");
      this.remote.start();
   }

   // ------------------------------------------------------------ a server that carries for the phones (OSS Link)

   /** What came on its channel. */
   public void fromServer(byte[] frame) {
      this.line.receive(frame);
   }

   public void joinedServer() {
      this.line.joined();
   }

   /** The server we are on carries what phones say to each other. */
   public boolean throughServer() {
      return this.line.ready();
   }

   /** The server that carries calls, as the page wants it; or null. */
   private volatile JsonObject between;

   public boolean callsThroughServer() {
      return this.between != null;
   }

   private final class LineEvents implements ServerLine.Events {
      @Override
      public void note(String from, String note) {
         JsonObject o = new JsonObject();
         o.addProperty("s", "note");
         o.addProperty("from", from);
         o.addProperty("note", note);
         try {
            Comms.this.air.onPage(o);
         } catch (RuntimeException e) {
            LOGGER.warn("OSS Phone: bad note through the server", e);
         }
      }

      @Override
      public void nobody(String to, String note) {
         // An older phone, perhaps, that doesn't know this way.
         Comms.this.js("pp.airSay", to, note);
      }

      @Override
      public void ready(boolean on) {
         LOGGER.info(on ? "OSS Phone: this server carries for the phones" : "OSS Phone: no server carries for the phones any more");
         Comms.this.js("pp.relay", on);
         if (on) {
            Comms.this.line.askCalls(dev.ossphone.game.ServerWire.address());
         } else {
            this.calls(null, "", "");
         }

         Comms.this.revision.incrementAndGet();
      }

      @Override
      public void calls(java.net.InetSocketAddress at, String name, String password) {
         JsonObject o = null;
         if (at != null) {
            String host = at.getAddress().getHostAddress();
            o = new JsonObject();
            o.addProperty("urls", "turn:" + (host.contains(":") ? "[" + host.replaceAll("%.*", "") + "]" : host) + ":" + at.getPort() + "?transport=udp");
            o.addProperty("username", name);
            o.addProperty("credential", password);
            LOGGER.info("OSS Phone: this server carries calls too");
         }

         Comms.this.between = o;
         Comms.this.page.eval("pp.between(" + o + ")");
         Comms.this.remote.iceChanged();
         Comms.this.revision.incrementAndGet();
      }

      @Override
      public void up(UUID who) {
         Comms.this.js("pp.relayUp", id(who));
      }

      @Override
      public void down(UUID who) {
         Comms.this.js("pp.relayDown", id(who));
      }

      @Override
      public void gone(UUID who) {
         Comms.this.js("pp.relayGone", id(who));
      }

      @Override
      public void data(UUID who, String json) {
         Comms.this.js("pp.relayed", id(who), json);
      }

      @Override
      public void moved(UUID shown, String note) {
         try {
            Comms.this.onMoved(shown, JsonParser.parseString(note).getAsJsonObject());
         } catch (RuntimeException e) {
            LOGGER.warn("OSS Phone: the server has a bad note about {}", shown);
         }

         // Not true, or not to be read: perhaps the old way finds them.
         Comms.this.js("pp.relayGone", id(shown));
      }
   }

   // ------------------------------------------------------------ the page

   /** Where on the call network somebody is found. */
   private String at(UUID id) {
      return id(this.store.now(id));
   }

   static String id(UUID uuid) {
      return PREFIX + uuid.toString().replace("-", "");
   }

   static UUID uuid(String peerId) {
      if (peerId == null || !peerId.startsWith(PREFIX) || peerId.length() != PREFIX.length() + 32) {
         return null;
      }

      String h = peerId.substring(PREFIX.length());
      try {
         return UUID.fromString(h.substring(0, 8) + "-" + h.substring(8, 12) + "-" + h.substring(12, 16) + "-" + h.substring(16, 20) + "-" + h.substring(20));
      } catch (IllegalArgumentException e) {
         return null;
      }
   }

   /** Calls a function of window.pp with JSON arguments. */
   // ------------------------------------------------------------ the camera uses the page too

   /** There is a page, and a browser that shows it. */
   public boolean pageReady() {
      return this.page != null && this.http != null && this.net != Net.NO_BROWSER && this.engine.status() == WebEngine.Status.READY;
   }

   public void page(String fn, Object... args) {
      this.js(fn, args);
   }

   public LocalHttp http() {
      return this.http;
   }

   void js(String fn, Object... args) {
      WebPage p = this.page;
      if (p == null) {
         return;
      }

      StringBuilder sb = new StringBuilder(fn).append('(');
      for (int i = 0; i < args.length; i++) {
         if (i > 0) {
            sb.append(',');
         }

         Object a = args[i];
         sb.append(a instanceof JsonObject j ? j.toString() : GSON.toJson(a));
      }

      p.eval(sb.append(')').toString());
   }

   private void sendData(UUID to, JsonObject d) {
      this.js("pp.send", this.at(to), d);
   }

   private void onPage(String text) {
      try {
         JsonObject o = JsonParser.parseString(text).getAsJsonObject();
         String t = o.get("t").getAsString();
         UUID peer = o.has("peer") ? uuid(o.get("peer").getAsString()) : null;
         switch (t) {
            case "ready" -> {
               // A page that starts anew knows nothing of a call the old one had.
               this.endCall("hangup");
               this.js("pp.pipe", this.http.pipeUrl());
               this.remote.pageGone();
               this.pageHere = true;
               this.rooms.pageGone();
               this.sendStart();
               this.air.pageReady();
            }
            case "air" -> this.air.onPage(o);
            case "remote" -> this.remote.onPage(o);
            case "rooms" -> this.rooms.onPage(o);
            case "status" -> this.onStatus(o.get("s").getAsString(), o.has("host") ? o.get("host").getAsString() : "");
            case "open" -> {
               if (peer != null) {
                  if (o.has("relay")) {
                     String link = this.line.binding(peer);
                     this.onOpen(peer, new Session(true, link, link));
                  } else {
                     this.onOpen(peer, new Session(false, o.has("mine") ? o.get("mine").getAsString() : "", o.has("theirs") ? o.get("theirs").getAsString() : ""));
                  }
               }
            }
            case "relayopen" -> this.line.open(uuid(o.get("to").getAsString()));
            case "relayclose" -> this.line.close(uuid(o.get("to").getAsString()));
            case "relay" -> {
               JsonObject d = o.getAsJsonObject("d");
               this.line.send(uuid(o.get("to").getAsString()), d.toString(), d.has("k") && d.get("k").getAsString().equals("piece"));
            }
            case "unavailable" -> {
               if (peer != null) {
                  this.presence.absent(this.store.now(peer));
                  this.onUnavailable(peer);
               }
            }
            case "closed" -> {
               if (peer != null) {
                  this.sessions.remove(peer);
               }
            }
            case "unsent" -> {
               JsonObject d = o.getAsJsonObject("d");
               if (peer != null && d.get("k").getAsString().equals("mark")) {
                  this.store.markWaits(peer, d.get("id").getAsString(), d.get("own").getAsBoolean());
               }
            }
            case "data" -> {
               if (peer != null) {
                  this.onData(peer, o.getAsJsonObject("d"));
               }
            }
            case "friend" -> {
               if (peer != null && !peer.equals(this.me)) {
                  this.friends.onNote(peer, o.get("note").getAsString(), System.currentTimeMillis());
               }
            }
            case "stranger" -> {
               if (peer != null && !peer.equals(this.me)) {
                  this.friends.onStranger(peer, System.currentTimeMillis());
               }
            }
            case "incoming" -> {
               if (peer != null) {
                  this.incomingVideo = o.has("video") && o.get("video").getAsBoolean();
                  this.onIncoming(peer);
               }
            }
            case "group" -> {
               if (o.get("s").getAsString().equals("over")) {
                  // The page can't: no network, or it is in another call.
                  String group = this.callGroup;
                  if (group != null) {
                     this.groupCalls.leave();
                     this.soon.add(() -> this.groupOver(group));
                  }
               } else if (peer != null) {
                  this.groupCalls.voice(peer, o.get("on").getAsBoolean());
               }
            }
            case "noframes" -> this.filmPage = true;
            case "remotecam" -> {
               if (peer != null && peer.equals(this.callPeer)) {
                  this.remoteCam = o.get("on").getAsBoolean();
               }
            }
            case "callstate" -> {
               if (peer != null) {
                  this.onCallState(peer, o.get("s").getAsString(), o.has("reason") ? o.get("reason").getAsString() : "");
               }
            }
            case "mics" -> {
               List<String> names = new ArrayList<>();
               o.getAsJsonArray("list").forEach(n -> names.add(n.getAsString()));
               this.mics = List.copyOf(names);
               this.micUsed = o.get("using").getAsString();
               this.revision.incrementAndGet();
            }
            case "nomic" -> this.say("No microphone — they can't hear you");
            case "miclevel" -> this.micLevel = o.get("v").getAsFloat();
            case "mictest" -> this.micTest = o.get("s").getAsString();
            case "note" -> this.onNote(o);
            case "tape" -> this.tape.onPage(o);
            case "film" -> dev.ossphone.camera.Clips.get().onPage(o);
            case "clip" -> dev.ossphone.camera.ClipPlayer.get().onPage(o);
            case "emoji" -> dev.ossphone.os.Emoji.put(o.get("e").getAsString(), Pictures.whole(java.util.Base64.getDecoder().decode(o.get("png").getAsString())));
            case "log" -> LOGGER.info("[comms page] {}", o.get("m").getAsString());
            default -> {
            }
         }
      } catch (RuntimeException e) {
         LOGGER.warn("OSS Phone: bad message from the comms page: {}", text, e);
      }

      this.revision.incrementAndGet();
   }

   private void onStatus(String s, String host) {
      this.netHost = host;
      Net before = this.net;
      this.net = switch (s) {
         case "online" -> Net.ONLINE;
         case "connecting" -> Net.CONNECTING;
         case "idtaken" -> Net.ID_TAKEN;
         default -> Net.OFFLINE;
      };
      if (this.net == Net.ONLINE && before != Net.ONLINE) {
         // Back online: try the outbox right away.
         this.lastFlush = 0L;
         this.friends.again();
         LOGGER.info("OSS Phone calls: online via {}", host);
      }
   }

   private void onOpen(UUID peer, Session s) {
      this.sessions.put(peer, s);
      JsonObject hello = new JsonObject();
      hello.addProperty("k", "hello");
      hello.addProperty("pub", this.identity.publicKey());
      hello.addProperty("nonce", s.nonce);
      hello.addProperty("name", this.myName);
      hello.addProperty("air", 1);
      CommsStore.Contact c = this.store.contact(peer);
      hello.addProperty("friend", c == null || this.store.blocked(peer) ? "no" : c.isFriend() ? "yes" : "ask");
      JsonObject proof = this.myProof;
      if (proof != null) {
         hello.add("account", proof);
      }

      if (this.identity.before() != null) {
         hello.add("was", this.identity.before());
      }

      if (this.shownNote != null) {
         hello.add("shown", this.shownNote);
      }

      this.sendData(peer, hello);
   }

   private void onData(UUID peer, JsonObject d) {
      Session s = this.sessions.get(peer);
      if (s == null || d == null || !d.has("k")) {
         return;
      }

      switch (d.get("k").getAsString()) {
         case "hello" -> this.onHello(peer, s, d);
         case "friend" -> {
            if (!s.verified && s.friend != null && d.get("w").getAsString().equals("yes")) {
               s.friend = "yes";
               this.checkVerified(peer, s);
            }
         }
         case "moved" -> this.onMoved(peer, d);
         case "air" -> {
            if (s.verified && d.has("b") && d.get("b").isJsonObject()) {
               this.air.onDirect(peer, s.theirKey, d.getAsJsonObject("b"));
            }
         }
         case "account" -> {
            if (d.has("account") && d.get("account").isJsonObject()) {
               s.unchecked = d.getAsJsonObject("account");
               this.checkAccount(peer, s);
            }
         }
         case "proof" -> {
            // Every phone that knows the way through the server knows the proof of a link: no other counts there.
            boolean link = s.relay || d.has("link");
            if (s.theirKey != null && (link ? d.has("link") && Identity.verifyLink(s.theirKey, d.get("link").getAsString(), s.nonce, id(peer), this.myId, s.theirs, s.mine)
               : d.has("sig") && Identity.verify(s.theirKey, d.get("sig").getAsString(), s.nonce, id(peer), this.myId))) {
               s.proofOk = true;
               s.bound = link;
               this.checkVerified(peer, s);
            } else {
               LOGGER.warn("OSS Phone: {} failed the identity check", peer);
               this.js("pp.verified", id(peer), false);
            }
         }
         case "msg" -> {
            if (!s.verified) {
               return;
            }

            String msgId = d.get("id").getAsString();
            String text = d.get("text").getAsString();
            if (text.length() > 2000) {
               text = text.substring(0, 2000);
            }

            CommsStore.Photo photo = PhotoPost.read(d);
            if (this.store.addTheirs(peer, msgId, photo == null ? text : photo.secs > 0 ? "Voice message" : "Photo", d.get("at").getAsLong(), photo, photo == null ? cover(d, text) : null, quote(d)) && photo == null) {
               this.notifyChat(peer, isClip(text) ? "Sent a clip" : text);
            }

            if (photo != null && this.store.lacksPhoto(peer, msgId)) {
               // It is acknowledged when the picture is here.
               this.photos.expect(peer, peer, msgId, photo);
               return;
            }

            this.typing.heard(peer, peer, false, 0L);
            this.acknowledge(peer, msgId);
         }
         case "typing" -> {
            if (s.verified && !this.store.blocked(peer)) {
               this.typing.heard(peer, peer, d.get("on").getAsBoolean(), System.currentTimeMillis());
            }
         }
         case "gchat" -> {
            if (!s.bound || !s.verified && !s.near) {
               return;
            }

            if (d.get("w").getAsString().equals("typing")) {
               UUID room = GroupChat.room(d.get("g").getAsString());
               if (this.groupChat.mayHave(peer, room) && !this.store.blocked(peer)) {
                  this.typing.heard(room, peer, d.get("on").getAsBoolean(), System.currentTimeMillis());
               }
            } else {
               this.groupChat.onData(peer, d, System.currentTimeMillis());
            }
         }
         case "group" -> {
            if (s.bound && (s.verified || s.near)) {
               this.groups.onData(peer, d, s.verified);
            }
         }
         case "gcall" -> {
            if (s.bound && (s.verified || s.near)) {
               this.groupCalls.onData(peer, d, System.currentTimeMillis());
            }
         }
         case "want" -> {
            if (s.verified || s.near && d.has("room")) {
               this.photos.onAsk(peer, d);
            }
         }
         case "piece" -> {
            if (s.verified || s.near && d.has("room")) {
               this.photos.onPiece(peer, d);
            }
         }
         case "mark" -> {
            String e = d.get("e").getAsString();
            // "own": the message is theirs.
            boolean mine = !d.get("own").getAsBoolean();
            if (s.verified && (e.isEmpty() || dev.ossphone.os.Emoji.is(e)) && this.store.mark(peer, d.get("id").getAsString(), mine, e.isEmpty() ? null : e, false) && mine && !e.isEmpty()) {
               this.notifyChat(peer, dev.ossphone.os.Lang.f("Reacted {} to your message", e));
            }

            if (s.verified && s.bound) {
               // Also of a message that is gone here, or they would go on sending it.
               JsonObject ack = new JsonObject();
               ack.addProperty("k", "markack");
               ack.add("id", d.get("id"));
               ack.add("own", d.get("own"));
               ack.add("e", d.get("e"));
               this.sendData(peer, ack);
            }
         }
         case "markack" -> {
            if (s.verified) {
               String e = d.get("e").getAsString();
               this.store.markCame(peer, d.get("id").getAsString(), d.get("own").getAsBoolean(), e.isEmpty() ? null : e);
            }
         }
         case "chess" -> {
            if (s.verified) {
               this.chess.onData(peer, d);
            }
         }
         case "sports" -> {
            if (s.verified) {
               this.sports.onData(peer, d);
            }
         }
         case "pool" -> {
            if (s.verified) {
               this.pool.onData(peer, d);
            }
         }
         case "ack" -> {
            if (s.verified) {
               this.store.setStatus(peer, d.get("id").getAsString(), CommsStore.DELIVERED);
            }
         }
         default -> {
         }
      }
   }

   /** Their proof came late, or Mojang's keys did, with which it is checked. */
   private void checkAccount(UUID peer, Session s) {
      if (s.unchecked != null && !s.account && s.theirKey != null && this.accounts.check(s.unchecked, peer, s.theirKey)) {
         s.account = true;
         s.unchecked = null;
         if (s.verified) {
            this.store.proven(peer, s.theirKey);
            this.revision.incrementAndGet();
         } else if (s.proofOk && this.store.request(peer) != null) {
            this.friends.wants(peer, s.theirName, s.theirKey, true, true, System.currentTimeMillis());
         }
      }
   }

   private void onHello(UUID peer, Session s, JsonObject d) {
      String key = d.get("pub").getAsString();
      CommsStore.Contact c = this.store.contact(peer);
      s.account = d.has("account") && d.get("account").isJsonObject() && this.accounts.check(d.getAsJsonObject("account"), peer, key);
      if (!s.account && d.has("account") && d.get("account").isJsonObject()) {
         s.unchecked = d.getAsJsonObject("account");
      }

      s.handedOver = c != null && Identity.handedOver(d, c.key, key);
      if (c != null && c.key != null && !c.key.equals(key) && !s.account && !s.handedOver) {
         // Not the key this contact had before: someone else may be using their id. Stop until the user decides.
         this.keyChanged(peer, key);
         this.js("pp.verified", id(peer), false);
         return;
      }

      s.friend = d.has("friend") ? d.get("friend").getAsString() : null;

      s.shown = d.has("shown") && d.get("shown").isJsonObject() ? d.getAsJsonObject("shown") : null;
      s.theirKey = key;
      s.air = d.has("air");
      s.theirName = d.has("name") ? d.get("name").getAsString() : null;
      try {
         JsonObject proof = new JsonObject();
         proof.addProperty("k", "proof");
         String nonce = d.get("nonce").getAsString();
         if (s.relay || Identity.linked(nonce)) {
            proof.addProperty("link", this.identity.signLink(nonce, this.myId, id(peer), s.mine, s.theirs));
         } else {
            proof.addProperty("sig", this.identity.sign(nonce, this.myId, id(peer)));
         }

         this.sendData(peer, proof);
      } catch (Exception e) {
         LOGGER.warn("OSS Phone: could not sign", e);
      }

      this.checkVerified(peer, s);
   }

   private void checkVerified(UUID peer, Session s) {
      if (s.verified || s.theirKey == null || !s.proofOk) {
         return;
      }

      if (this.store.blocked(peer)) {
         this.js("pp.verified", id(peer), false);
         return;
      }

      CommsStore.Contact c = this.store.contact(peer);
      if (c == null || "no".equals(s.friend)) {
         this.checkNear(peer, s);
      }

      if (c == null) {
         // A stranger. Only a server or a group lets them come this far.
         if (!"no".equals(s.friend)) {
            this.friends.wants(peer, s.theirName, s.theirKey, s.account, "ask".equals(s.friend), System.currentTimeMillis());
         }

         if (!s.relay && !s.near) {
            this.cut(peer);
         }

         return;
      }

      if ("no".equals(s.friend)) {
         // Not yet, for them; they say so if that changes.
         return;
      }

      s.verified = true;
      if (!c.isFriend()) {
         this.friends.yes(peer, s.theirKey, s.account);
      }

      if (s.account) {
         // Mojang vouches for them. A key that differs is their new install, or shows the old one was somebody else.
         if (c.key != null && !c.key.equals(s.theirKey) && !s.handedOver) {
            this.notifyPhone("phone", c.name, "New phone — confirmed by their Minecraft account");
         }

         this.store.proven(peer, s.theirKey);
      } else if (s.handedOver) {
         this.store.renewed(peer, s.theirKey);
      } else {
         this.store.setKey(peer, s.theirKey, false);
      }

      if (s.shown != null) {
         // Added from a server's list before, under the id it made up: that is this very contact.
         UUID shown = uuid(s.shown.get("shown").getAsString());
         if (shown != null && this.store.contact(shown) != null && !this.store.now(shown).equals(peer) && s.theirKey.equals(s.shown.get("pub").getAsString())
            && id(peer).equals(s.shown.get("id").getAsString()) && Identity.verifyText(s.theirKey, s.shown.get("sig").getAsString(), movedText(id(shown), id(peer)))) {
            UUID old = this.store.now(shown);
            this.store.move(shown, peer, s.theirKey);
            this.groups.moved(old, peer);
            if (shown.equals(this.callPeer) || old.equals(this.callPeer)) {
               // The call goes on under the real id, or its picture and its end would be taken for somebody else's.
               this.callPeer = peer;
            }

            this.js("pp.moved", id(shown), id(peer));
         }
      }

      this.js("pp.verified", id(peer), true, s.bound);
      this.sendWaiting(peer);
      if (s.bound) {
         this.groupLink(peer);
      }
   }

   /** What waited for them. */
   private void sendWaiting(UUID peer) {
      for (CommsStore.Message m : this.store.unacked(peer)) {
         this.sendMessage(peer, m);
      }

      this.sendMarks(peer);
   }

   private void sendMarks(UUID to) {
      Session s = this.sessions.get(this.store.now(to));
      for (CommsStore.Message m : this.store.marksWaiting(to)) {
         JsonObject d = new JsonObject();
         d.addProperty("k", "mark");
         d.addProperty("id", m.id);
         d.addProperty("own", m.mine);
         d.addProperty("e", m.myMark == null ? "" : m.myMark);
         this.sendData(to, d);
         if (s == null || !s.bound) {
            // An older phone does not say that it came.
            this.store.markSent(to, m);
         }
      }
   }

   /** Puts an emoji on a message, or takes it off again if it is the one that is there. */
   public void mark(UUID with, CommsStore.Message m, String emoji) {
      String group = this.groupOf(with);
      if (group != null) {
         this.groupChat.mark(group, m, emoji.equals(m.myMark) ? null : emoji, System.currentTimeMillis());
         this.revision.incrementAndGet();
         return;
      }

      if (this.store != null && this.store.mark(with, m.id, m.mine, emoji.equals(m.myMark) ? null : emoji, true)) {
         if (this.verified(with)) {
            this.sendMarks(with);
         } else {
            this.reach(with);
         }

         this.revision.incrementAndGet();
      }
   }

   // ------------------------------------------------------------ voice messages

   private static final int MAX_NOTE = 3 << 20;
   private volatile UUID noteTo;
   private volatile float noteSecs;
   private volatile String noteWave = "";
   private volatile String noteProblem;
   private volatile byte[] noteData;
   private String noteUrl;
   private volatile String playing;
   private volatile boolean playingNow;
   private volatile float playedTo;

   /** Starts recording a voice message for a contact; false while that is not possible. */
   public synchronized boolean recordNote(UUID to) {
      this.noteProblem = null;
      if (this.page == null || this.store == null) {
         return false;
      }

      if (this.call != CallState.IDLE) {
         this.noteProblem = "Not during a call";
         return false;
      }

      this.noteTo = to;
      this.noteSecs = 0.0F;
      this.noteWave = "";
      this.js("pp.noteRecord", PhotoPost.MAX_SECS);
      this.revision.incrementAndGet();
      return true;
   }

   public boolean recordingNote() {
      return this.noteTo != null;
   }

   public float noteSecs() {
      return this.noteSecs;
   }

   /** The loudness up to now, a hex digit for each step. */
   public String noteWave() {
      return this.noteWave;
   }

   /** Why there is no recording, or null. */
   public String noteProblem() {
      return this.noteProblem;
   }

   public synchronized void dropNote() {
      if (this.noteTo != null) {
         this.noteTo = null;
         this.js("pp.noteDrop");
         this.revision.incrementAndGet();
      }
   }

   public synchronized void sendNote() {
      if (this.noteTo != null && this.noteSecs >= 0.5F) {
         this.noteData = null;
         this.noteUrl = this.http.expectUpTo(MAX_NOTE, data -> {
            this.noteData = data;
            return true;
         });
         this.js("pp.noteFinish", this.noteUrl);
      }
   }

   private synchronized void onNote(JsonObject o) {
      switch (o.get("s").getAsString()) {
         case "level" -> {
            if (this.noteTo != null) {
               this.noteSecs = o.get("secs").getAsFloat();
               this.noteWave += o.get("v").getAsString();
            }
         }
         case "nomic" -> {
            this.noteTo = null;
            this.noteProblem = "No microphone";
         }
         case "done" -> {
            UUID to = this.noteTo;
            byte[] data = this.noteData;
            this.noteTo = null;
            this.noteData = null;
            this.http.forget(this.noteUrl);
            if (to == null) {
               return;
            }

            try {
               if (data == null) {
                  throw new java.io.IOException("it did not get here");
               }

               this.post(to, this.photos.addVoice(to, data, Math.round(o.get("secs").getAsFloat()), o.get("wave").getAsString()));
            } catch (java.io.IOException e) {
               LOGGER.warn("OSS Phone: no voice message", e);
               this.noteProblem = "Could not record";
            }
         }
         case "play" -> {
            if (o.get("id").getAsString().equals(this.playing)) {
               this.playedTo = o.get("at").getAsFloat();
            }
         }
         case "end" -> {
            if (o.get("id").getAsString().equals(this.playing)) {
               this.playing = null;
               this.playingNow = false;
            }
         }
         default -> {
         }
      }
   }

   private void post(UUID to, CommsStore.Message m) {
      String group = this.groupOf(to);
      if (group != null) {
         this.groupChat.send(group, m, System.currentTimeMillis());
      } else if (this.verified(to)) {
         this.sendMessage(to, m);
      } else {
         this.reach(to);
      }
   }

   /** Plays a voice message, pauses it, or goes on with it. */
   public void playNote(UUID with, CommsStore.Message m) {
      if (m.id.equals(this.playing)) {
         this.playingNow = !this.playingNow;
         this.js("pp.notePause", !this.playingNow);
      } else {
         try {
            byte[] data = java.nio.file.Files.readAllBytes(this.store.file(with, m.id, true));
            this.playing = m.id;
            this.playingNow = true;
            this.playedTo = 0.0F;
            this.js("pp.notePlay", m.id, this.http.offer(data));
         } catch (java.io.IOException e) {
            LOGGER.warn("OSS Phone: a voice message is gone", e);
         }
      }

      this.revision.incrementAndGet();
   }

   public void stopNote() {
      if (this.playing != null) {
         this.playing = null;
         this.playingNow = false;
         this.js("pp.noteStop");
      }
   }

   public boolean notePlaying(String id) {
      return this.playingNow && id.equals(this.playing);
   }

   /** Seconds played of this message, 0 if it is not the one that plays. */
   public float notePlayed(String id) {
      return id.equals(this.playing) ? this.playedTo : 0.0F;
   }

   private void followNote() {
      // The microphone is let go when the phone goes away or somebody calls.
      if (this.noteTo != null && (this.call != CallState.IDLE || !PhoneRenderer.state().held())) {
         this.dropNote();
      }

      if (this.playing != null && this.call != CallState.IDLE) {
         this.stopNote();
      }
   }

   private void sendMessage(UUID to, CommsStore.Message m) {
      JsonObject d = new JsonObject();
      d.addProperty("k", "msg");
      d.addProperty("id", m.id);
      // Older versions show only the text.
      boolean voice = m.photo != null && m.photo.secs > 0;
      d.addProperty("text", voice ? "Voice message (update OSS Phone to hear it)" : m.photo != null ? "Photo (update OSS Phone to see it)" : m.text);
      if (m.photo != null) {
         d.add(voice ? "voice" : "photo", PhotoPost.describe(m.photo));
      }

      if (m.re != null) {
         // Older versions show only the answer.
         JsonObject re = new JsonObject();
         re.addProperty("id", m.re.id);
         re.addProperty("own", m.re.mine);
         re.addProperty("text", m.re.text);
         d.add("re", re);
      }

      if (m.cover != null) {
         // Older versions show the link.
         d.addProperty("cover", m.cover);
      }

      d.addProperty("at", m.at);
      this.sendData(to, d);
      this.store.setStatus(to, m.id, CommsStore.SENT);
   }

   /** The call that comes in now came during Do Not Disturb: it only shows on a phone that is out already. */
   private volatile boolean hushed;

   public boolean hushed() {
      return this.hushed && this.call == CallState.RINGING;
   }

   private void onIncoming(UUID peer) {
      if (this.callGroup != null) {
         // A group rings, or we are on our way into its call.
         this.js("pp.hangup");
         return;
      }

      // First of all: from RINGING on the game thread rings.
      this.hushed = dev.ossphone.game.Quiet.hushes(peer);
      this.hungUpAt = 0L;
      this.call = CallState.RINGING;
      this.callPeer = peer;
      this.callOut = false;
      this.callBegan = System.currentTimeMillis();
      this.muted = false;
      this.camOn = false;
      this.remoteCam = this.incomingVideo;
      this.callVideo = this.incomingVideo;
      this.raise();
   }

   private void raise() {
      if (!this.hushed && !dev.ossphone.game.ScreenAlerts.on()) {
         // The phone comes up in the hand by itself, so that a call is not missed; the mouse stays with the game.
         Minecraft mc = Minecraft.getInstance();
         mc.execute(() -> {
            if (mc.level != null && this.call == CallState.RINGING && !PhoneRenderer.state().held()) {
               this.raisedForCall = true;
               PhoneRenderer.state().raise();
            }
         });
      }
   }

   private void onCallState(UUID peer, String state, String reason) {
      if (this.callGroup != null) {
         // About a single friend who was turned away meanwhile.
         return;
      }

      switch (state) {
         case "outgoing" -> {
         }
         case "active" -> {
            synchronized (this.callLock) {
               if (this.call == CallState.IDLE) {
                  // It is over for the player already.
                  this.js("pp.hangup");
                  return;
               }

               this.call = CallState.ACTIVE;
            }

            this.connected();
         }
         case "ended" -> this.endCall(reason);
         default -> {
         }
      }
   }

   private void connected() {
      this.callStart = System.currentTimeMillis();
      // Connected: give the mouse and keys back to the game. The phone stays up showing the call.
      Minecraft mc = Minecraft.getInstance();
      mc.execute(() -> {
         if (Mc.screen() instanceof dev.ossphone.ui.PhoneUiScreen) {
            Mc.setScreen(null);
         }
      });
   }

   private final Object callLock = new Object();
   /** When the player hung up, while the page has not said yet that it is over; else 0. */
   private volatile long hungUpAt;
   /** How long the page may take to end a call. */
   private static final long HANG_UP_MS = 1500L;

   /** Whatever call there is, is over. */
   private void endCall(String reason) {
      if (this.callGroup != null) {
         this.groupCalls.leave();
      }

      synchronized (this.callLock) {
         CallState was = this.call;
         UUID peer = this.callPeer;
         this.hungUpAt = 0L;
         if (was == CallState.IDLE) {
            return;
         }

         if (this.raisedForCall) {
            this.raisedForCall = false;
            Minecraft game = Minecraft.getInstance();
            game.execute(() -> {
               // It only came up for this call: down again, unless it is being used by now.
               if (!(Mc.screen() instanceof dev.ossphone.ui.PhoneUiScreen)) {
                  PhoneRenderer.state().putAway();
               }
            });
         }

         int secs = was == CallState.ACTIVE ? (int)((System.currentTimeMillis() - this.callStart) / 1000L) : 0;
         boolean missed = !this.callOut && was == CallState.RINGING && !reason.equals("local");
         String name = this.callName();
         this.store.logCall(peer, this.callOut, secs, missed, this.callVideo, this.callGroup, this.callGroup == null ? null : name);
         this.call = CallState.IDLE;
         this.callPeer = null;
         this.callGroup = null;
         this.muted = false;
         this.camOn = false;
         this.remoteCam = false;
         this.frontCam = true;
         this.lastSent = null;
         this.localPreview = null;
         this.friend = new FriendPicture();
         if (missed) {
            this.notifyPhone("phone", name, "Missed call");
         }

         String why = switch (reason) {
            case "offline" -> "Not available right now";
            case "busy" -> "Busy";
            case "decline" -> "Declined";
            case "ice" -> this.config.turnUrl.isBlank()
               ? "This network can't connect directly — add a TURN server in Phone ▸ Network"
               : "Couldn't connect (check the TURN server)";
            case "mic" -> "Microphone unavailable";
            case "error" -> "Call failed";
            case "away" -> "Your real phone is using your number";
            case "missed" -> "Missed call";
            default -> "Call ended";
         };
         if (this.notice == null || System.currentTimeMillis() - this.noticeAt > 1000L) {
            this.say(why);
         }
      }
   }

   public Air air() {
      return this.air;
   }

   public Pool pool() {
      return this.pool;
   }

   public dev.ossphone.sport.Sports sports() {
      return this.sports;
   }

   public Chess chess() {
      return this.chess;
   }

   /** The Recorder app's microphone and speaker. */
   public dev.ossphone.voice.Tape tape() {
      return this.tape;
   }

   private final class TapeHost implements dev.ossphone.voice.Tape.Host {
      @Override
      public boolean ready() {
         if (Comms.this.pageReady() && Comms.this.page != null && Comms.this.pageHere) {
            return true;
         }

         Comms.this.wake();
         return false;
      }

      @Override
      public void page(String function, Object... args) {
         Comms.this.js(function, args);
      }

      @Override
      public String receive(java.util.function.Consumer<byte[]> each) {
         return Comms.this.http.receive(each);
      }

      @Override
      public String offer(byte[] data) {
         return Comms.this.http.offer(data);
      }

      @Override
      public void forget(String url) {
         Comms.this.http.forget(url);
      }

      @Override
      public boolean calling() {
         return Comms.this.call != CallState.IDLE;
      }

      @Override
      public boolean held() {
         return PhoneRenderer.state().held();
      }
   }

   /** The longest voice message, in seconds. */
   public static final int LONGEST_VOICE = PhotoPost.MAX_SECS;

   /** Sends something that was recorded before, as voice messages one after the other. */
   public void sendVoice(UUID to, java.util.List<dev.ossphone.voice.Opus> parts, java.util.List<String> waves, Runnable failed) {
      if (this.store == null) {
         return;
      }

      Thread.ofVirtual().start(() -> {
         try {
            for (int i = 0; i < parts.size(); i++) {
               dev.ossphone.voice.Opus o = parts.get(i);
               this.post(to, this.photos.addVoice(to, o.file(), (int)Math.round(o.secs()), waves.get(i)));
            }
         } catch (Exception | OutOfMemoryError e) {
            LOGGER.warn("OSS Phone: could not send a recording", e);
            failed.run();
         }

         this.revision.incrementAndGet();
      });
   }

   /** NiaMania's rooms, open to everybody. */
   public dev.ossphone.beat.Rooms rooms() {
      return this.rooms;
   }

   private final class RoomLine implements dev.ossphone.beat.Rooms.Line {
      @Override
      public boolean ready() {
         if (Comms.this.pageReady() && Comms.this.page != null && Comms.this.pageHere) {
            return true;
         }

         Comms.this.wake();
         return false;
      }

      @Override
      public void page(String function, Object... args) {
         Comms.this.js(function, args);
      }

      @Override
      public JsonObject setup() {
         JsonObject o = new JsonObject();
         o.add("hosts", GSON.toJsonTree(Comms.this.config.hosts));
         o.add("iceServers", Comms.this.iceServers());
         return o;
      }

      @Override
      public String name() {
         return Comms.this.myName;
      }
   }

   private volatile boolean pageHere;

   /** How a game reaches the friends' phones. */
   private final class GameLine implements Pool.Line {
      private final String app;

      private GameLine(String app) {
         this.app = app;
      }

      @Override
      public void send(UUID to, JsonObject d) {
         Comms.this.sendData(to, d);
      }

      @Override
      public void quick(UUID to, JsonObject d) {
         Comms.this.js("pp.quick", Comms.this.at(to), d);
      }

      @Override
      public boolean linked(UUID id) {
         return Comms.this.verified(id);
      }

      @Override
      public void reach(UUID id) {
         Comms.this.reach(id);
      }

      @Override
      public UUID now(UUID id) {
         return Comms.this.store.now(id);
      }

      @Override
      public String name(UUID id) {
         return Comms.this.store.name(id);
      }

      @Override
      public void notify(String title, String body) {
         Comms.this.notifyPhone(this.app, title, body);
      }

      @Override
      public boolean watching() {
         return PhoneRenderer.state().held() && PhoneRenderer.os().showing(this.app);
      }
   }

   /** Air's way to the page, the contacts and the other apps. */
   private final class AirHost implements Air.Host {
      @Override
      public void page(String function, Object... args) {
         switch (function) {
            case "pp.airStart" -> Comms.this.line.near((String)args[0]);
            case "pp.airStop" -> Comms.this.line.near(null);
            case "pp.airSay" -> {
               // The OSS Link server knows this player by the first name only.
               if (args[2].equals("") && Comms.this.line.note((String)args[0], (String)args[1])) {
                  return;
               }
            }
            default -> {
            }
         }

         Comms.this.js(function, args);
      }

      @Override
      public LocalHttp files() {
         return Comms.this.http;
      }

      @Override
      public Identity identity() {
         return Comms.this.identity;
      }

      @Override
      public UUID account() {
         return Comms.this.me;
      }

      @Override
      public JsonObject proof() {
         return Comms.this.myProof;
      }

      @Override
      public AccountProof accounts() {
         return Comms.this.accounts;
      }

      @Override
      public void accountName(UUID id, Consumer<String> done) {
         Comms.this.accountName(id, done);
      }

      @Override
      public boolean linked(UUID who) {
         Session s = Comms.this.sessions.get(Comms.this.store.now(who));
         return s != null && s.verified && s.air;
      }

      @Override
      public boolean direct(UUID who, JsonObject body) {
         if (!this.linked(who)) {
            return false;
         }

         JsonObject d = new JsonObject();
         d.addProperty("k", "air");
         d.add("b", body);
         Comms.this.sendData(who, d);
         return true;
      }

      @Override
      public CommsStore store() {
         return Comms.this.store;
      }

      @Override
      public Air.Mode mode() {
         try {
            return Comms.this.config == null ? Air.Mode.OPEN : Air.Mode.valueOf(Comms.this.config.air);
         } catch (RuntimeException e) {
            return Air.Mode.OPEN;
         }
      }

      @Override
      public Air.Shown shown() {
         return Air.Shown.values()[dev.ossphone.OssConfig.get().shownTo()];
      }

      @Override
      public Air.Shown looksAt() {
         return Air.Shown.values()[dev.ossphone.OssConfig.get().looksAt()];
      }

      @Override
      public void saveMode(Air.Mode mode) {
         if (Comms.this.config != null) {
            Comms.this.config.air = mode.name();
            Comms.this.saveConfig(Comms.this.config);
         }
      }

      @Override
      public void notify(String title, String body) {
         Comms.this.notifyPhone("air", title, body);
      }

      @Override
      public boolean keep(AirItem.Kind kind, byte[] data, String from) {
         return AirInbox.keep(Comms.this.store, Comms.this.me, kind, data, from);
      }

      @Override
      public void changed() {
         Comms.this.revision.incrementAndGet();
      }
   }

   /** About a message: nothing if the player is looking at that very chat. */
   private void notifyChat(UUID with, String body) {
      if (!(PhoneRenderer.state().held() && dev.ossphone.os.apps.MessagesApp.looksAt(PhoneRenderer.os(), with))) {
         this.notifyPhone("messages", this.store.name(with), body, with);
      }
   }

   private void notifyPhone(String app, String title, String body) {
      this.notifyPhone(app, title, body, null);
   }

   /** {@code with}: whose message it is, who can be answered right there. */
   private void notifyPhone(String app, String title, String body, UUID with) {
      // Counted once, also while Do Not Disturb puts it aside.
      dev.ossphone.os.Badges.add(app, with);
      this.show(app, title, body, with);
   }

   private void show(String app, String title, String body, UUID with) {
      try {
         if (dev.ossphone.game.Quiet.holds(app, title, body, with)) {
            return;
         }

         if (dev.ossphone.game.ScreenAlerts.on()) {
            dev.ossphone.game.ScreenAlerts.show(title, body, with);
            dev.ossphone.os.Device.get().alert(app);
            return;
         }

         PhoneRenderer.os().notify(app, title, body, with);
      } catch (RuntimeException | LinkageError ignored) {
      }
   }

   void say(String text) {
      this.notice = text;
      this.noticeAt = System.currentTimeMillis();
      this.revision.incrementAndGet();
   }

   // ------------------------------------------------------------ names

   /** The name Mojang has for an account; not called when there is no such account. */
   public void accountName(UUID id, Consumer<String> done) {
      URI uri = URI.create("https://sessionserver.mojang.com/session/minecraft/profile/" + id.toString().replace("-", ""));
      this.web.sendAsync(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10)).GET().build(), HttpResponse.BodyHandlers.ofString())
         .thenAccept(r -> {
            if (r.statusCode() == 200) {
               done.accept(JsonParser.parseString(r.body()).getAsJsonObject().get("name").getAsString());
            }
         })
         .exceptionally(e -> null);
   }

   /** {@code friend}: they had asked us already; else they are asked now. */
   public record Added(String name, boolean friend) {
   }

   private Added add(UUID id, String name) {
      return id.equals(this.me) ? null : new Added(name, this.friends.add(id, name));
   }

   /** Finds a player by name (on this server first, then Mojang) and asks them to be a friend. done gets null if not found. */
   public void addByName(String name, Consumer<Added> done) {
      String wanted = name.strip();
      Minecraft mc = Minecraft.getInstance();
      if (!mc.isSameThread()) {
         // The list of players belongs to the game's thread.
         mc.execute(() -> this.addByName(name, done));
         return;
      }

      if (mc.getConnection() != null) {
         for (PlayerInfo p : mc.getConnection().getOnlinePlayers()) {
            if (p.getProfile().name().equalsIgnoreCase(wanted)) {
               done.accept(this.add(p.getProfile().id(), p.getProfile().name()));
               return;
            }
         }
      }

      URI uri = URI.create("https://api.mojang.com/users/profiles/minecraft/" + java.net.URLEncoder.encode(wanted, java.nio.charset.StandardCharsets.UTF_8));
      this.web.sendAsync(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10)).GET().build(), HttpResponse.BodyHandlers.ofString())
         .thenAccept(r -> {
            if (r.statusCode() != 200) {
               done.accept(null);
               return;
            }

            JsonObject o = JsonParser.parseString(r.body()).getAsJsonObject();
            UUID id = uuid(PREFIX + o.get("id").getAsString());
            if (id == null) {
               done.accept(null);
               return;
            }

            String found = o.get("name").getAsString();
            mc.execute(() -> done.accept(this.add(id, found)));
         })
         .exceptionally(e -> {
            done.accept(null);
            return null;
         });
   }

   /** Players on this server (not me), for adding with one tap. */
   public List<PlayerInfo> serverPlayers() {
      Minecraft mc = Minecraft.getInstance();
      List<PlayerInfo> out = new ArrayList<>();
      if (mc.getConnection() != null) {
         for (PlayerInfo p : mc.getConnection().getOnlinePlayers()) {
            if (!p.getProfile().id().equals(this.me) && (mc.player == null || !p.getProfile().id().equals(mc.player.getUUID()))) {
               out.add(p);
            }
         }
      }

      return out;
   }

   // ------------------------------------------------------------ for the apps

   /** Null until the first world was opened. */
   public CommsStore store() {
      return this.store;
   }

   public int revision() {
      return this.revision.get();
   }

   public Net net() {
      return this.net;
   }

   public String netHost() {
      return this.netHost;
   }

   public CallState callState() {
      return this.call;
   }

   public UUID callPeer() {
      return this.callPeer;
   }

   public boolean callOut() {
      return this.callOut;
   }

   public int callSeconds() {
      return this.call == CallState.ACTIVE ? (int)((System.currentTimeMillis() - this.callStart) / 1000L) : 0;
   }

   public boolean muted() {
      return this.muted;
   }

   /** A short message for the user (call ended, offline...), shown for a few seconds. */
   public String notice() {
      return this.notice != null && System.currentTimeMillis() - this.noticeAt < 4000L ? this.notice : null;
   }

   public boolean verified(UUID id) {
      Session s = this.store == null ? null : this.sessions.get(this.store.now(id));
      return s != null && s.verified;
   }

   public void call(UUID id) {
      this.call(id, false);
   }

   /** Asked for by the player's real phone, which only knows the contacts by the names on the network. */
   void callContact(UUID at, boolean video) {
      for (CommsStore.Contact c : this.store.contacts()) {
         UUID id = UUID.fromString(c.uuid);
         if (this.at(id).equals(id(at))) {
            this.call(id, video);
            return;
         }
      }
   }

   public void call(UUID id, boolean video) {
      if (this.store == null || this.call != CallState.IDLE) {
         return;
      }

      if (this.net == Net.ID_TAKEN) {
         this.say("Your number is in use elsewhere");
         return;
      }

      if (this.net != Net.ONLINE) {
         this.say("You're offline — calls need the internet");
         return;
      }

      if (this.store.blocked(id)) {
         this.say(dev.ossphone.os.Lang.f("Unblock {} first", this.store.name(id)));
         return;
      }

      CommsStore.Contact c = this.store.contact(id);
      if (c == null || !c.isFriend()) {
         this.say(dev.ossphone.os.Lang.f(c == null ? "Add {} as a friend first" : "{} has not accepted your request yet", this.store.name(id)));
         return;
      }

      if (c != null && c.newKey != null) {
         this.say(dev.ossphone.os.Lang.f("Check {}'s new identity key first", c.name));
         return;
      }

      this.callPeer = this.store.now(id);
      this.callOut = true;
      this.callBegan = System.currentTimeMillis();
      this.muted = false;
      this.camOn = video;
      this.callVideo = video;
      this.remoteCam = false;
      this.frontCam = true;
      this.hungUpAt = 0L;
      this.call = CallState.OUTGOING;
      this.revision.incrementAndGet();
      this.js("pp.call", this.at(id), video);
   }

   public void answer() {
      String group = this.callGroup;
      if (group != null) {
         synchronized (this.callLock) {
            if (this.call != CallState.RINGING) {
               return;
            }

            this.callBegan = System.currentTimeMillis();
            this.call = CallState.OUTGOING;
         }

         this.groupCalls.join(group, System.currentTimeMillis());
         this.revision.incrementAndGet();
         return;
      }

      if (this.call == CallState.RINGING) {
         this.camOn = this.incomingVideo;
         this.js("pp.answer", this.incomingVideo);
      }
   }

   public void hangUp() {
      if (this.callGroup != null) {
         this.endCall("local");
         return;
      }

      synchronized (this.callLock) {
         if (this.call == CallState.IDLE) {
            return;
         }

         if (this.hungUpAt == 0L) {
            this.hungUpAt = System.currentTimeMillis();
         }
      }

      this.js("pp.hangup");
   }

   // ------------------------------------------------------------ video

   /** Our camera is on (sending pictures). */
   public boolean cameraOn() {
      return this.camOn;
   }

   public void setCamera(boolean on) {
      if (this.call == CallState.IDLE || this.callGroup != null) {
         return;
      }

      this.camOn = on;
      if (on) {
         this.callVideo = true;
      }

      this.lastSent = null;
      this.js("pp.camera", on);
      this.revision.incrementAndGet();
   }

   public boolean frontCamera() {
      return this.frontCam;
   }

   public void flipCamera() {
      this.frontCam = !this.frontCam;
      this.lastSent = null;
      this.revision.incrementAndGet();
   }

   /** What we are sending right now (for the small picture of ourselves), or null. */
   public java.awt.image.BufferedImage localPreview() {
      return this.camOn ? this.localPreview : null;
   }

   /** The other side's camera is on. */
   public boolean remoteCamera() {
      return this.remoteCam;
   }

   /** This ringing call is a video call. */
   public boolean incomingVideo() {
      return this.incomingVideo;
   }

   /** Newest picture from the other side, or null. Render thread only. */
   public java.awt.image.BufferedImage remoteFrame() {
      WebPage p = this.page;
      return p == null || !this.remoteCam ? null : this.friend.latest(this.filmPage && this.bigPage ? p.frames() : null);
   }

   /** Another number for each new picture from the other side. */
   public long remoteFrames() {
      WebPage p = this.page;
      return this.filmPage && p != null ? p.frames().sequence() : this.friend.count();
   }

   public void setMuted(boolean on) {
      this.muted = on;
      this.js("pp.mute", on);
      this.revision.incrementAndGet();
   }

   // ------------------------------------------------------------ the microphone

   private volatile List<String> mics = List.of();
   private volatile String micUsed = "";
   private volatile float micLevel;
   private volatile String micTest = "";

   /** Names of the microphones there are; known once {@link #tryMic} or a call opened one. */
   public List<String> mics() {
      return this.mics;
   }

   /** The one in use now. */
   public String micUsed() {
      return this.micUsed;
   }

   /** The one the player chose, or empty. */
   public String mic() {
      return this.config == null || this.config.mic == null ? "" : this.config.mic;
   }

   public boolean quietNoise() {
      return this.config == null || this.config.quietNoise;
   }

   public void setMic(String name, boolean quietNoise) {
      if (this.config != null) {
         this.config.mic = name;
         this.config.quietNoise = quietNoise;
         this.saveConfig(this.config);
         this.js("pp.mic", name, quietNoise);
      }
   }

   private volatile long micWatched;
   private boolean micOpen;

   /**
    * Called again and again while the microphone's page is on the screen. Only then is the microphone listened to: it
    * is let go as soon as the phone is put away. Nothing of it is sent anywhere.
    */
   public void watchMic() {
      this.micWatched = System.currentTimeMillis();
   }

   private void followMic() {
      boolean want = System.currentTimeMillis() - this.micWatched < 700L;
      if (want != this.micOpen) {
         this.micOpen = want;
         this.micLevel = 0.0F;
         this.micTest = "";
         this.js("pp.tryMic", want);
      }
   }

   /** 0 to 1, or below 0 if there is no microphone to use. */
   public float micLevel() {
      return this.micLevel;
   }

   /** Records a few seconds and plays them back: "recording", "playing" or empty. */
   public void hearMic() {
      this.js("pp.hearMic");
   }

   public String micTest() {
      return this.micTest;
   }

   /** Saves the message and sends it now, or as soon as the other side is online. */
   public void send(UUID to, String text) {
      if (this.store == null || text.isBlank()) {
         return;
      }

      this.goOut(to, this.store.addMine(to, text.strip()));
   }

   /** The same, as an answer to a message ({@code re} null: to none). */
   public void send(UUID to, String text, CommsStore.Quote re) {
      if (this.store != null && !text.isBlank()) {
         this.goOut(to, this.store.addAnswer(to, text.strip(), re));
      }
   }

   /** Whoever is to get what is written in this chat is there now, or one of them. */
   public boolean goesOutNow(UUID chat) {
      Groups.Group g = this.groupIn(chat);
      return g == null ? this.verified(chat) : this.groups.others(g.id).stream().anyMatch(this::near);
   }

   /** A message was deleted here: it does not go out any more if it has not yet. */
   public void dropFromGroup(CommsStore.Message m) {
      if (this.groupChat != null && m.mine) {
         this.groupChat.drop(m.id);
      }
   }

   /** What a message says it answers, or null. "own": it is theirs. */
   private static CommsStore.Quote quote(JsonObject d) {
      if (!d.has("re") || !d.get("re").isJsonObject()) {
         return null;
      }

      JsonObject re = d.getAsJsonObject("re");
      return CommsStore.Quote.of(re.get("id").getAsString(), !re.get("own").getAsBoolean(), null, re.get("text").getAsString());
   }

   /** Sends a link to a clip; {@code cover}: how it looks, or null. The clip itself plays from the web on the other side. */
   public void sendClip(UUID to, String link, java.awt.image.BufferedImage cover) {
      if (this.store == null || !isClip(link)) {
         return;
      }

      String small = null;
      try {
         // It has to fit into one message, together with the rest.
         for (float q = 0.75F; cover != null && small == null && q > 0.1F; q -= 0.15F) {
            byte[] data = Pictures.jpeg(Pictures.fit(cover, 236), q);
            small = data.length <= MAX_COVER / 4 * 3 ? java.util.Base64.getEncoder().encodeToString(data) : null;
         }
      } catch (java.io.IOException | RuntimeException e) {
         LOGGER.warn("OSS Phone: a clip goes without its cover", e);
      }

      this.goOut(to, this.store.addClip(to, link, small));
   }

   private static final int MAX_COVER = 9000;

   private static boolean isClip(String text) {
      return text.strip().equals(dev.ossphone.tiktok.TikTokApp.findLink(text));
   }

   /** Only with a link, and only what can be a small picture. */
   static String cover(JsonObject d, String text) {
      if (!isClip(text) || !d.has("cover") || !d.get("cover").isJsonPrimitive()) {
         return null;
      }

      String c = d.get("cover").getAsString();
      return c.length() <= MAX_COVER + 4 && c.matches("[A-Za-z0-9+/]+={0,2}") ? c : null;
   }

   private void goOut(UUID to, CommsStore.Message m) {
      this.typing.write(to, false, 0L);
      this.post(to, m);
      this.revision.incrementAndGet();
   }

   /** Sends a picture file as it is best sent; {@code failed} is called if it is none. Goes out like any message. */
   public void sendPhoto(UUID to, Path file, Runnable failed) {
      if (this.store == null) {
         return;
      }

      Thread.ofVirtual().start(() -> {
         try {
            this.post(to, this.photos.add(to, file));
         } catch (Exception | OutOfMemoryError e) {
            LOGGER.warn("OSS Phone: could not send a photo", e);
            failed.run();
         }

         this.revision.incrementAndGet();
      });
   }

   /** How much of a message's photo has gone over: 0 to 1, or -1 while it is not moving. */
   public float photoPart(UUID with, CommsStore.Message m) {
      return this.photos == null ? -1.0F : this.photos.part(with, m.id, m.mine);
   }

   /** Code to compare with the other player (same on both phones), or null before the first verified link. */
   public String safetyCode(UUID id) {
      CommsStore.Contact c = this.store == null ? null : this.store.contact(id);
      return c == null || c.key == null ? null : Identity.safetyCode(this.identity.publicKey(), c.key);
   }

   public void acceptNewKey(UUID id) {
      CommsStore.Contact c = this.store.contact(id);
      if (c != null && c.newKey != null) {
         this.store.setKey(id, c.newKey, true);
         this.sessions.remove(this.store.now(id));
         this.reach(id);
         this.revision.incrementAndGet();
      }
   }

   /** Blocked: they can neither call nor write, and are not told. */
   public void block(UUID id, boolean on) {
      if (this.store == null) {
         return;
      }

      UUID now = this.store.now(id);
      this.store.block(id, on);
      this.sessions.remove(now);
      if (on) {
         if (this.callGroup == null && now.equals(this.callPeer)) {
            this.hangUp();
         }

         this.js("pp.verified", id(now), false);
         this.tellKnown();
      } else {
         this.tellKnown();
         this.reach(id);
      }

      this.revision.incrementAndGet();
   }

   /** Tries to reach a friend now, to send what waits. */
   public void reach(UUID id) {
      if (this.net == Net.ONLINE && !this.verified(id) && !this.store.blocked(id) && this.store.friend(id)) {
         this.js("pp.open", this.at(id));
      }
   }
}
