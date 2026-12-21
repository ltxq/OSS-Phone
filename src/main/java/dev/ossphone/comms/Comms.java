package dev.ossphone.comms;

import dev.ossphone.mc.Mc;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.ossphone.os.Device;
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
      public float volume = 1.0F;

      public static final class Host {
         public String host = "0.peerjs.com";
         public int port = 443;
         public boolean secure = true;
         public String path = "/";
      }
   }

   /** One data link and how far its two-way identity check got. */
   private static final class Session {
      final String nonce = Identity.nonce();
      String theirKey;
      String theirName;
      boolean proofOk;
      boolean verified;
   }

   private WebEngine engine;
   private WebPage page;
   private LocalHttp http;
   private Identity identity;
   private CommsStore store;
   private Config config;
   private Path dir;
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
   private static final int VIDEO_W = 270;
   private static final int VIDEO_H = 480;
   private volatile boolean camOn;
   private volatile boolean frontCam = true;
   private volatile boolean remoteCam;
   private volatile boolean callVideo;
   private volatile boolean incomingVideo;
   private final java.util.concurrent.atomic.AtomicBoolean encoding = new java.util.concurrent.atomic.AtomicBoolean();
   private Object lastSent;
   private volatile java.awt.image.BufferedImage localPreview;
   private boolean bigPage;
   private final dev.ossphone.tiktok.FrameImage remoteImage = new dev.ossphone.tiktok.FrameImage();

   private Comms() {
   }

   public static Comms get() {
      return INSTANCE;
   }

   // ------------------------------------------------------------ life

   /** Client tick: starts once a world is open, then keeps going (calls and messages arrive in menus too). */
   public void tick(Minecraft mc) {
      if (this.engine == null) {
         if (mc.player != null && this.net == Net.OFF) {
            this.start(mc);
         }

         return;
      }

      long now = System.currentTimeMillis();
      if (this.net == Net.ONLINE && now - this.lastFlush > FLUSH_MS) {
         this.lastFlush = now;
         for (UUID id : this.store.waiting()) {
            Session s = this.sessions.get(id);
            if (s == null || !s.verified) {
               this.js("pp.open", id(id));
            }
         }
      }

      this.pumpVideo();
      if (this.call == CallState.OUTGOING && now - this.callBegan > NO_ANSWER_MS) {
         this.say("No answer");
         this.js("pp.hangup");
      }
   }

   /** Sends our camera picture while the camera is on, and sizes the page for the other side's picture. */
   private void pumpVideo() {
      boolean inCall = this.call == CallState.OUTGOING || this.call == CallState.ACTIVE;
      boolean wantBig = this.call == CallState.ACTIVE && this.remoteCam;
      if (wantBig != this.bigPage && this.page != null) {
         this.bigPage = wantBig;
         if (wantBig) {
            this.page.resize(VIDEO_W, VIDEO_H, 1.0);
            this.page.setFrameRate(15);
         } else {
            this.page.resize(64, 64, 1.0);
            this.page.setFrameRate(1);
         }
      }

      if (!inCall || !this.camOn) {
         return;
      }

      // Front camera: the character drawn on its own (the game view stays as it is); back camera: the game view.
      java.awt.image.BufferedImage view = Device.get().viewfinder();
      java.awt.image.BufferedImage face = null;
      if (this.frontCam) {
         dev.ossphone.render.SelfieCam.request();
         face = dev.ossphone.render.SelfieCam.latest();
      }

      // No selfie picture (1.21.11 has none) sends the game view instead of nothing.
      boolean front = this.frontCam && face != null;
      Object marker = front ? face : view;
      if (marker == null || marker == this.lastSent || !this.encoding.compareAndSet(false, true)) {
         return;
      }

      this.lastSent = marker;
      java.awt.image.BufferedImage faceNow = face;
      Thread.ofVirtual().start(() -> {
         try {
            java.awt.image.BufferedImage frame = front ? selfieFrame(faceNow, view) : portrait(view);
            this.localPreview = frame;
            String b64 = java.util.Base64.getEncoder().encodeToString(jpeg(frame));
            WebPage p = this.page;
            if (p != null && this.camOn) {
               p.eval("pp.frame('" + b64 + "')");
            }
         } catch (Exception e) {
            LOGGER.debug("video frame failed", e);
         } finally {
            this.encoding.set(false);
         }
      });
   }

   /** The character in front of a soft, blurred copy of the surroundings. */
   static java.awt.image.BufferedImage selfieFrame(java.awt.image.BufferedImage face, java.awt.image.BufferedImage around) {
      java.awt.image.BufferedImage out = new java.awt.image.BufferedImage(VIDEO_W, VIDEO_H, java.awt.image.BufferedImage.TYPE_INT_RGB);
      java.awt.Graphics2D g = out.createGraphics();
      g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      if (around != null) {
         // Blur: shrink a lot, then stretch back up.
         java.awt.image.BufferedImage small = new java.awt.image.BufferedImage(18, 32, java.awt.image.BufferedImage.TYPE_INT_RGB);
         java.awt.Graphics2D sg = small.createGraphics();
         sg.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
         java.awt.image.BufferedImage cut = portrait(around);
         sg.drawImage(cut, 18, 0, 0, 32, 0, 0, cut.getWidth(), cut.getHeight(), null);
         sg.dispose();
         g.drawImage(small, 0, 0, VIDEO_W, VIDEO_H, null);
      } else {
         g.setPaint(new java.awt.GradientPaint(0, 0, new java.awt.Color(120, 168, 255), 0, VIDEO_H, new java.awt.Color(70, 110, 60)));
         g.fillRect(0, 0, VIDEO_W, VIDEO_H);
      }

      g.setColor(new java.awt.Color(0, 0, 0, 40));
      g.fillRect(0, 0, VIDEO_W, VIDEO_H);
      g.drawImage(face, 0, 0, VIDEO_W, VIDEO_H, null);
      g.dispose();
      return out;
   }

   /** The middle of the game view, cut to a 9:16 portrait picture. */
   static java.awt.image.BufferedImage portrait(java.awt.image.BufferedImage src) {
      int w = src.getWidth();
      int h = src.getHeight();
      float want = (float)VIDEO_W / VIDEO_H;
      int cw = Math.min(w, Math.round(h * want));
      int ch = Math.min(h, Math.round(cw / want));
      int sx = (w - cw) / 2;
      int sy = (h - ch) / 2;
      java.awt.image.BufferedImage out = new java.awt.image.BufferedImage(VIDEO_W, VIDEO_H, java.awt.image.BufferedImage.TYPE_INT_RGB);
      java.awt.Graphics2D g = out.createGraphics();
      g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      g.drawImage(src, 0, 0, VIDEO_W, VIDEO_H, sx, sy, sx + cw, sy + ch, null);
      g.dispose();
      return out;
   }

   private static byte[] jpeg(java.awt.image.BufferedImage img) throws java.io.IOException {
      javax.imageio.ImageWriter w = javax.imageio.ImageIO.getImageWritersByFormatName("jpeg").next();
      java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream(20000);
      try (javax.imageio.stream.ImageOutputStream out = javax.imageio.ImageIO.createImageOutputStream(bytes)) {
         w.setOutput(out);
         javax.imageio.ImageWriteParam param = w.getDefaultWriteParam();
         param.setCompressionMode(javax.imageio.ImageWriteParam.MODE_EXPLICIT);
         param.setCompressionQuality(0.6F);
         w.write(null, new javax.imageio.IIOImage(img, null, null), param);
      } finally {
         w.dispose();
      }

      return bytes.toByteArray();
   }

   private synchronized void start(Minecraft mc) {
      try {
         this.me = mc.getUser().getProfileId();
         this.myName = mc.getUser().getName();
         this.myId = id(this.me);
         this.dir = Device.get().dataDir().resolve("comms");
         this.identity = Identity.load(this.dir.resolve("identity.json"));
         this.store = new CommsStore(this.dir);
         this.config = this.loadConfig();
         this.http = new LocalHttp();
         Path data = WebEngineOptions.defaultDataDir().resolveSibling("OssPhone").resolve("Comms");
         // The page asks for the mic; this flag answers yes without a prompt (the browser has no window to show one).
         this.engine = new WebEngine(new WebEngineOptions(data, "", List.of("--use-fake-ui-for-media-stream")));
         this.engine.addStatusListener(this::onEngine);
         this.net = Net.STARTING;
         this.engine.start();
         this.page = this.engine.createPage(new WebPage.Options("comms", 64, 64, 1.0, WebPage.Format.JPEG, 10, "", this.http.url("comms.html")));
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

   public void shutdown() {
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
      }
   }

   // ------------------------------------------------------------ config

   private Config loadConfig() {
      try {
         Path f = this.dir.resolve("comms.json");
         if (Files.exists(f)) {
            Config c = GSON.fromJson(Files.readString(f), Config.class);
            if (c != null) {
               return c;
            }
         }
      } catch (Exception e) {
         LOGGER.warn("OSS Phone: comms.json unreadable, using defaults", e);
      }

      Config c = new Config();
      this.saveConfig(c);
      return c;
   }

   private void saveConfig(Config c) {
      try {
         Files.createDirectories(this.dir);
         Files.writeString(this.dir.resolve("comms.json"), GSON.toJson(c));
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

   private JsonObject startArgs() {
      JsonObject o = new JsonObject();
      o.addProperty("id", this.myId);
      o.add("hosts", GSON.toJsonTree(this.config.hosts));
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

      o.add("iceServers", ice);
      o.addProperty("volume", this.config.volume);
      return o;
   }

   private void sendStart() {
      this.sessions.clear();
      this.page.eval("pp.start(" + this.startArgs() + ")");
   }

   // ------------------------------------------------------------ the page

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
   private void js(String fn, Object... args) {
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
      this.js("pp.send", id(to), d);
   }

   private void onPage(String text) {
      try {
         JsonObject o = JsonParser.parseString(text).getAsJsonObject();
         String t = o.get("t").getAsString();
         UUID peer = o.has("peer") ? uuid(o.get("peer").getAsString()) : null;
         switch (t) {
            case "ready" -> this.sendStart();
            case "status" -> this.onStatus(o.get("s").getAsString(), o.has("host") ? o.get("host").getAsString() : "");
            case "open" -> {
               if (peer != null) {
                  this.onOpen(peer);
               }
            }
            case "closed" -> {
               if (peer != null) {
                  this.sessions.remove(peer);
               }
            }
            case "data" -> {
               if (peer != null) {
                  this.onData(peer, o.getAsJsonObject("d"));
               }
            }
            case "incoming" -> {
               if (peer != null) {
                  this.incomingVideo = o.has("video") && o.get("video").getAsBoolean();
                  this.onIncoming(peer);
               }
            }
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
         LOGGER.info("OSS Phone calls: online via {}", host);
      }
   }

   private void onOpen(UUID peer) {
      Session s = new Session();
      this.sessions.put(peer, s);
      JsonObject hello = new JsonObject();
      hello.addProperty("k", "hello");
      hello.addProperty("pub", this.identity.publicKey());
      hello.addProperty("nonce", s.nonce);
      hello.addProperty("name", this.myName);
      this.sendData(peer, hello);
   }

   private void onData(UUID peer, JsonObject d) {
      Session s = this.sessions.get(peer);
      if (s == null || d == null || !d.has("k")) {
         return;
      }

      switch (d.get("k").getAsString()) {
         case "hello" -> this.onHello(peer, s, d);
         case "proof" -> {
            if (s.theirKey != null && Identity.verify(s.theirKey, d.get("sig").getAsString(), s.nonce, id(peer), this.myId)) {
               s.proofOk = true;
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

            if (this.store.addTheirs(peer, msgId, text, d.get("at").getAsLong())) {
               this.notifyPhone("messages", this.store.name(peer), text);
            }

            JsonObject ack = new JsonObject();
            ack.addProperty("k", "ack");
            ack.addProperty("id", msgId);
            this.sendData(peer, ack);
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

   private void onHello(UUID peer, Session s, JsonObject d) {
      String key = d.get("pub").getAsString();
      CommsStore.Contact c = this.store.contact(peer);
      if (c != null && c.key != null && !c.key.equals(key)) {
         // Not the key this contact had before: someone else may be using their id. Stop until the user decides.
         this.store.setKey(peer, key, false);
         this.notifyPhone("phone", c.name, "Identity key changed — check before talking");
         this.js("pp.verified", id(peer), false);
         return;
      }

      s.theirKey = key;
      s.theirName = d.has("name") ? d.get("name").getAsString() : null;
      try {
         JsonObject proof = new JsonObject();
         proof.addProperty("k", "proof");
         proof.addProperty("sig", this.identity.sign(d.get("nonce").getAsString(), this.myId, id(peer)));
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

      s.verified = true;
      boolean known = this.store.contact(peer) != null;
      this.store.ensure(peer, known ? null : s.theirName);
      this.store.setKey(peer, s.theirKey, false);
      if (!known) {
         this.lookUpName(peer);
      }

      this.js("pp.verified", id(peer), true);
      // Send what waited for them.
      for (CommsStore.Message m : this.store.unacked(peer)) {
         this.sendMessage(peer, m);
      }
   }

   private void sendMessage(UUID to, CommsStore.Message m) {
      JsonObject d = new JsonObject();
      d.addProperty("k", "msg");
      d.addProperty("id", m.id);
      d.addProperty("text", m.text);
      d.addProperty("at", m.at);
      this.sendData(to, d);
      this.store.setStatus(to, m.id, CommsStore.SENT);
   }

   private void onIncoming(UUID peer) {
      this.call = CallState.RINGING;
      this.callPeer = peer;
      this.callOut = false;
      this.callBegan = System.currentTimeMillis();
      this.muted = false;
      this.camOn = false;
      this.remoteCam = this.incomingVideo;
      this.callVideo = this.incomingVideo;
      this.notifyPhone("phone", this.store.name(peer), this.incomingVideo ? "Incoming video call" : "Incoming call");
   }

   private void onCallState(UUID peer, String state, String reason) {
      switch (state) {
         case "outgoing" -> this.call = CallState.OUTGOING;
         case "active" -> {
            this.call = CallState.ACTIVE;
            this.callStart = System.currentTimeMillis();
            // Connected: give the mouse and keys back to the game. The phone stays up showing the call.
            Minecraft mc = Minecraft.getInstance();
            mc.execute(() -> {
               if (Mc.screen() instanceof dev.ossphone.ui.PhoneUiScreen) {
                  Mc.setScreen(null);
               }
            });
         }
         case "ended" -> {
            CallState was = this.call;
            if (was == CallState.IDLE) {
               return;
            }

            int secs = was == CallState.ACTIVE ? (int)((System.currentTimeMillis() - this.callStart) / 1000L) : 0;
            boolean missed = !this.callOut && was == CallState.RINGING && !reason.equals("local");
            this.store.logCall(peer, this.callOut, secs, missed, this.callVideo);
            this.call = CallState.IDLE;
            this.callPeer = null;
            this.muted = false;
            this.camOn = false;
            this.remoteCam = false;
            this.frontCam = true;
            this.lastSent = null;
            this.localPreview = null;
            if (missed) {
               this.notifyPhone("phone", this.store.name(peer), "Missed call");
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
               case "missed" -> "Missed call";
               default -> "Call ended";
            };
            if (this.notice == null || System.currentTimeMillis() - this.noticeAt > 1000L) {
               this.say(why);
            }
         }
         default -> {
         }
      }
   }

   private void notifyPhone(String app, String title, String body) {
      try {
         PhoneRenderer.os().notify(app, title, body);
      } catch (RuntimeException | LinkageError ignored) {
      }
   }

   private void say(String text) {
      this.notice = text;
      this.noticeAt = System.currentTimeMillis();
      this.revision.incrementAndGet();
   }

   // ------------------------------------------------------------ names

   private void lookUpName(UUID id) {
      URI uri = URI.create("https://sessionserver.mojang.com/session/minecraft/profile/" + id.toString().replace("-", ""));
      this.web.sendAsync(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10)).GET().build(), HttpResponse.BodyHandlers.ofString())
         .thenAccept(r -> {
            if (r.statusCode() == 200) {
               String name = JsonParser.parseString(r.body()).getAsJsonObject().get("name").getAsString();
               this.store.ensure(id, name);
               this.revision.incrementAndGet();
            }
         })
         .exceptionally(e -> null);
   }

   /** Finds a player by name (on this server first, then Mojang) and adds them. done gets null if not found. */
   public void addByName(String name, Consumer<String> done) {
      String wanted = name.strip();
      Minecraft mc = Minecraft.getInstance();
      if (mc.getConnection() != null) {
         for (PlayerInfo p : mc.getConnection().getOnlinePlayers()) {
            if (p.getProfile().name().equalsIgnoreCase(wanted)) {
               this.store.ensure(p.getProfile().id(), p.getProfile().name());
               this.revision.incrementAndGet();
               done.accept(p.getProfile().name());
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

            this.store.ensure(id, o.get("name").getAsString());
            this.revision.incrementAndGet();
            done.accept(o.get("name").getAsString());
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
            if (!p.getProfile().id().equals(this.me)) {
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
      Session s = this.sessions.get(id);
      return s != null && s.verified;
   }

   public void call(UUID id) {
      this.call(id, false);
   }

   public void call(UUID id, boolean video) {
      if (this.store == null || this.call != CallState.IDLE) {
         return;
      }

      if (this.net != Net.ONLINE) {
         this.say("You're offline — calls need the internet");
         return;
      }

      CommsStore.Contact c = this.store.contact(id);
      if (c != null && c.newKey != null) {
         this.say("Check " + c.name + "'s new identity key first");
         return;
      }

      this.callPeer = id;
      this.callOut = true;
      this.callBegan = System.currentTimeMillis();
      this.muted = false;
      this.camOn = video;
      this.callVideo = video;
      this.remoteCam = false;
      this.frontCam = true;
      this.call = CallState.OUTGOING;
      this.revision.incrementAndGet();
      this.js("pp.call", id(id), video);
   }

   public void answer() {
      if (this.call == CallState.RINGING) {
         this.camOn = this.incomingVideo;
         this.js("pp.answer", this.incomingVideo);
      }
   }

   public void hangUp() {
      if (this.call != CallState.IDLE) {
         this.js("pp.hangup");
      }
   }

   // ------------------------------------------------------------ video

   /** Our camera is on (sending pictures). */
   public boolean cameraOn() {
      return this.camOn;
   }

   public void setCamera(boolean on) {
      if (this.call == CallState.IDLE) {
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
      return p == null || !this.remoteCam || !this.bigPage ? null : this.remoteImage.latest(p.frames());
   }

   public void setMuted(boolean on) {
      this.muted = on;
      this.js("pp.mute", on);
      this.revision.incrementAndGet();
   }

   public float volume() {
      return this.config == null ? 1.0F : this.config.volume;
   }

   public void setVolume(float v) {
      if (this.config == null) {
         return;
      }

      this.config.volume = Math.max(0.0F, Math.min(1.0F, v));
      this.saveConfig(this.config);
      this.js("pp.volume", this.config.volume);
      this.revision.incrementAndGet();
   }

   /** Saves the message and sends it now, or as soon as the other side is online. */
   public void send(UUID to, String text) {
      if (this.store == null || text.isBlank()) {
         return;
      }

      CommsStore.Message m = this.store.addMine(to, text.strip());
      if (this.verified(to)) {
         this.sendMessage(to, m);
      } else if (this.net == Net.ONLINE) {
         this.js("pp.open", id(to));
      }

      this.revision.incrementAndGet();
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
         this.sessions.remove(id);
         this.js("pp.open", id(id));
         this.revision.incrementAndGet();
      }
   }

   /** Tries to reach a contact now (after adding them, or to send what waits). */
   public void reach(UUID id) {
      if (this.net == Net.ONLINE && !this.verified(id)) {
         this.js("pp.open", id(id));
      }
   }
}
