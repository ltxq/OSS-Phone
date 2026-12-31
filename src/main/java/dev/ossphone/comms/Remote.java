package dev.ossphone.comms;

import dev.ossphone.camera.Spare;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.ossphone.SafeFile;
import dev.ossphone.os.Keys;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.render.PhoneRenderer;
import java.nio.ByteOrder;
import java.nio.ByteBuffer;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The game's side of the app for a real phone (OSS Link Remote, see remote.js): which phones may connect, the screen on
 * its way to them, and what they touch and type. Off until the player switches it on.
 */
public final class Remote {
   private static final Logger LOGGER = LoggerFactory.getLogger("ossphone-remote");
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
   private static final String PREFIX = "ossr";
   /** For how long a QR code is good. */
   public static final long PAIR_MS = 120_000L;
   private static final long PICTURE_NS = 6_000_000L;
   /** For how long a phone stays paired. */
   private static final long PAIRED_MS = 24L * 60 * 60 * 1000;

   public static final class Device {
      public String id = "";
      public String name = "";
      String key = "";
      public long last;
      long paired;
      /** It was given a copy of the phone's own key. */
      boolean hasKey;
   }

   private static final class Saved {
      boolean on;
      /** Paired phones may call the contacts while the game is closed: they get a copy of the phone's key. */
      boolean calls;
      /** The random name under which the apps find this phone. */
      String id = "";
      List<Device> devices = new ArrayList<>();
   }

   private final Comms comms;
   private final Path file;
   private final SecureRandom random = new SecureRandom();
   private Saved saved = new Saved();
   private volatile String connected;
   private volatile boolean reachable;
   private volatile String code;
   private volatile long codeUntil;
   private volatile boolean mic;
   private volatile boolean camera;
   private boolean cameraBefore;
   private String told = "";
   private boolean typing;
   private int ticks;
   private static final long DIAL_MS = 15_000L;

   /** A call that an app of an older version asked for. */
   private record Dial(UUID who, boolean video, long at) {
   }

   private volatile Dial dial;

   Remote(Comms comms, Path dir) {
      this.comms = comms;
      this.file = dir.resolve("remote.json");
      Saved s = SafeFile.read(this.file, t -> GSON.fromJson(t, Saved.class));
      if (s != null && s.id != null && s.devices != null) {
         this.saved = s;
         s.devices.removeIf(d -> d == null || d.id == null || d.key == null || d.key.length() != 64);
         // Paired by a version that did not note when: their day starts now.
         boolean old = false;
         for (Device d : s.devices) {
            if (d.paired == 0L) {
               d.paired = System.currentTimeMillis();
               old = true;
            }
         }

         if (old) {
            this.save();
         }
      }
   }

   private synchronized void save() {
      try {
         // The keys of the paired phones: for nobody else on this computer.
         SafeFile.write(this.file, GSON.toJson(this.saved), true);
      } catch (Exception e) {
         LOGGER.warn("OSS Phone: could not save remote.json", e);
      }
   }

   private String hex(int bytes) {
      byte[] b = new byte[bytes];
      this.random.nextBytes(b);
      return HexFormat.of().formatHex(b);
   }

   // ------------------------------------------------------------ for Settings

   public synchronized boolean on() {
      return this.saved.on;
   }

   public void setOn(boolean on) {
      synchronized (this) {
         this.saved.on = on;
         if (on && this.saved.id.isEmpty()) {
            this.saved.id = this.hex(16);
         }

         this.save();
      }

      this.stopPairing();
      this.start();
      this.comms.changed();
   }

   public synchronized List<Device> devices() {
      return List.copyOf(this.saved.devices);
   }

   public boolean connected(Device d) {
      return d.id.equals(this.connected);
   }

   public boolean anyConnected() {
      return this.connected != null;
   }

   /** Other devices can find us: the signaling server answers. */
   public boolean reachable() {
      return this.reachable;
   }

   /** The real microphone or the real camera of the phone is in the call. */
   public boolean microphone() {
      return this.mic;
   }

   public boolean camera() {
      return this.camera;
   }

   public void forget(Device d) {
      boolean had = d.hasKey;
      synchronized (this) {
         this.saved.devices.removeIf(x -> x.id.equals(d.id));
         this.save();
      }

      this.comms.js("ppr.forget", d.id);
      if (had) {
         this.comms.renewIdentity();
      }

      this.comms.changed();
   }

   /** Its day is over. A clock far behind the pairing counts as well. */
   static boolean expired(Device d, long now) {
      return Math.abs(now - d.paired) >= PAIRED_MS;
   }

   /** Paired phones may call by themselves. */
   public synchronized boolean calls() {
      return this.saved.calls;
   }

   public void setCalls(boolean on) {
      boolean had = false;
      synchronized (this) {
         this.saved.calls = on;
         if (!on) {
            for (Device d : this.saved.devices) {
               had |= d.hasKey;
               d.hasKey = false;
            }
         }

         this.save();
      }

      this.sentCalls = "";
      this.tellCalls();
      if (had) {
         this.comms.renewIdentity();
      }

      this.comms.changed();
   }

   /** Until when the app shows the list of friends; it says so again and again. */
   private volatile long friendsUntil;
   private String sentThere = "";
   private static final long FRIENDS_MS = 10_000L;

   boolean showsFriends() {
      return this.connected != null && System.currentTimeMillis() < this.friendsUntil;
   }

   private String sentCalls = "";

   /** The connected phone gets what it needs to call by itself, or hears that it may not. */
   private void tellCalls() {
      String id = this.connected;
      if (id == null) {
         return;
      }

      JsonObject o = this.calls() ? this.comms.forCalls() : new JsonObject();
      String now = o.toString();
      if (now.equals(this.sentCalls)) {
         return;
      }

      this.sentCalls = now;
      this.comms.eval("ppr.calls(" + now + ")");
      if (o.has("key")) {
         synchronized (this) {
            for (Device d : this.saved.devices) {
               if (d.id.equals(id) && !d.hasKey) {
                  d.hasKey = true;
                  this.save();
               }
            }
         }
      }
   }

   /** As many as Settings can show: none may be left that can't be removed. */
   public static final int MOST = 4;

   /** A new code for the app to read; it lets in one phone. */
   public void pair() {
      if (this.devices().size() >= MOST) {
         return;
      }

      String secret = this.hex(16);
      Base64.Encoder b64 = Base64.getUrlEncoder().withoutPadding();
      HexFormat hex = HexFormat.of();
      String c;
      synchronized (this) {
         c = "OSSLINK1." + b64.encodeToString(hex.parseHex(this.saved.id)) + "." + b64.encodeToString(hex.parseHex(secret));
      }

      Comms.Config.Host h = this.host();
      if (!h.host.equals(new Comms.Config.Host().host)) {
         c += "." + b64.encodeToString((h.host + "|" + h.port + "|" + (h.secure ? 1 : 0) + "|" + h.path).getBytes(StandardCharsets.UTF_8));
      }

      this.codeUntil = System.currentTimeMillis() + PAIR_MS;
      this.code = c;
      this.comms.js("ppr.pair", secret);
      this.comms.changed();
   }

   public void stopPairing() {
      if (this.code != null) {
         this.code = null;
         this.comms.eval("ppr.pair(null)");
         this.comms.changed();
      }
   }

   /** What the QR code says, or null if none is shown. */
   public String code() {
      return this.code;
   }

   public int codeSeconds() {
      return (int)Math.max(0L, (this.codeUntil - System.currentTimeMillis() + 999L) / 1000L);
   }

   // ------------------------------------------------------------ the page

   private Comms.Config.Host host() {
      Comms.Config c = this.comms.config();
      return c == null || c.hosts == null || c.hosts.isEmpty() ? new Comms.Config.Host() : c.hosts.get(0);
   }

   /** The page is there, or something about us changed. */
   void start() {
      JsonObject o = new JsonObject();
      synchronized (this) {
         if (!this.saved.on) {
            this.comms.eval("ppr.stop()");
            this.reachable = false;
            return;
         }

         o.addProperty("id", PREFIX + this.saved.id);
         JsonArray all = new JsonArray();
         for (Device d : this.saved.devices) {
            JsonObject e = new JsonObject();
            e.addProperty("id", d.id);
            e.addProperty("name", d.name);
            e.addProperty("key", d.key);
            all.add(e);
         }

         o.add("devices", all);
      }

      o.addProperty("name", this.comms.playerName());
      Comms.Config.Host h = this.host();
      JsonObject host = new JsonObject();
      host.addProperty("host", h.host);
      host.addProperty("port", h.port);
      host.addProperty("secure", h.secure);
      host.addProperty("path", h.path == null ? "/" : h.path);
      host.addProperty("key", "peerjs");
      o.add("host", host);
      o.add("iceServers", this.comms.iceServers());
      this.told = "";
      this.comms.eval("ppr.start(" + o + ")");
   }

   /** The page starts anew: whoever was connected is not any more. */
   void pageGone() {
      this.off();
   }

   void iceChanged() {
      if (this.on()) {
         this.comms.eval("ppr.ice(" + this.comms.iceServers() + ")");
      }
   }

   /** Client thread, every tick. */
   void tick() {
      long time = System.currentTimeMillis();
      for (Device d : this.devices()) {
         if (expired(d, time)) {
            if (this.connected(d)) {
               this.off();
            }

            this.forget(d);
         }
      }

      if (this.code != null && System.currentTimeMillis() > this.codeUntil) {
         this.stopPairing();
      }

      Dial d = this.dial;
      if (d != null && (this.comms.net() == Comms.Net.ONLINE || System.currentTimeMillis() - d.at > DIAL_MS)) {
         // The game may just have begun, and only be on its way to the network.
         this.dial = null;
         this.comms.callContact(d.who, d.video);
      }

      if (this.connected == null) {
         return;
      }

      if (this.camera && !this.comms.cameraOn()) {
         // Switched off on the phone in the game: the real one is off as well.
         this.camera = false;
         this.unmirror();
      }

      JsonObject o = new JsonObject();
      Comms.CallState s = this.comms.callState();
      o.addProperty("s", s.name().toLowerCase(java.util.Locale.ROOT));
      UUID with = this.comms.callPeer();
      o.addProperty("name", with == null ? "" : this.comms.callName());
      o.addProperty("real", this.camera);
      o.addProperty("cam", s != Comms.CallState.IDLE && this.comms.cameraOn());
      o.addProperty("muted", this.comms.muted());
      String now = o.toString();
      if (!now.equals(this.told)) {
         this.told = now;
         this.comms.eval("ppr.call(" + now + ")");
      }

      if (++this.ticks % 40 == 0) {
         // Contacts come and go.
         this.tellCalls();
      }

      if (this.ticks % 20 == 0 && this.showsFriends()) {
         this.comms.showing(List.of());
         String there = this.comms.whoIsThere().toString();
         if (!there.equals(this.sentThere)) {
            this.sentThere = there;
            this.comms.eval("ppr.there(" + there + ")");
         }
      }

      boolean t = PhoneRenderer.os().typing();
      if (t != this.typing) {
         this.typing = t;
         this.comms.eval("ppr.typing(" + t + ")");
      }
   }

   /** What the page says. */
   void onPage(JsonObject o) {
      switch (o.get("s").getAsString()) {
         case "net" -> {
            this.reachable = o.get("on").getAsBoolean();
            this.comms.changed();
         }
         case "paired" -> {
            Device d = new Device();
            d.id = o.get("id").getAsString();
            d.name = o.get("name").getAsString().replaceAll("\\p{Cntrl}", "").strip();
            d.key = o.get("key").getAsString();
            d.last = System.currentTimeMillis();
            d.paired = d.last;
            synchronized (this) {
               this.saved.devices.add(d);
               this.save();
            }

            this.code = null;
            PhoneRenderer.os().post(() -> PhoneRenderer.os().notify("settings", "Real Phone", dev.ossphone.os.Lang.f("{} may now use this phone", d.name)));
            this.comms.changed();
         }
         case "on" -> this.on(o.get("id").getAsString());
         case "off" -> this.off();
         case "share" -> this.sharing(true, o.get("on").getAsBoolean(), o.get("hand").getAsBoolean());
         case "write" -> {
            this.writes = o.get("on").getAsBoolean();
            this.comms.changed();
         }
         case "see" -> {
            // While that phone shows its own screen nobody looks at ours there.
            boolean sees = o.get("on").getAsBoolean();
            if (this.connected != null) {
               Minecraft.getInstance().execute(() -> this.show(sees && this.connected != null));
            }
         }
         case "rate" -> this.rate = Math.max(30, Math.min(120, o.get("n").getAsInt()));
         case "d" -> {
            this.finger.clear();
            touch(o, (os, x, y) -> {
               os.press(x, y);
               this.finger.down();
            });
         }
         case "m" -> {
            if (o.has("at")) {
               this.finger.move(o.get("at").getAsDouble(), place(o, "x") * PhoneOS.W, place(o, "y") * PhoneOS.H, System.nanoTime() / 1.0E6);
            } else {
               touch(o, PhoneOS::drag);
            }
         }
         case "u" -> touch(o, (os, x, y) -> {
            this.finger.clear();
            os.release(x, y);
         });
         case "w" -> {
            float by = Math.max(-5.0F, Math.min(5.0F, o.get("by").getAsFloat()));
            touch(o, (os, x, y) -> os.scroll(x, y, by));
         }
         case "text" -> {
            String text = o.get("text").getAsString();
            post(os -> os.pasted(text));
         }
         case "key" -> {
            int key = switch (o.get("k").getAsString()) {
               case "backspace" -> Keys.BACKSPACE;
               case "enter" -> Keys.ENTER;
               case "left" -> Keys.LEFT;
               case "right" -> Keys.RIGHT;
               default -> 0;
            };
            if (o.get("k").getAsString().equals("back")) {
               post(os -> {
                  if (!os.back()) {
                     // Nothing to go back from: the app leaves this phone.
                     this.comms.eval("ppr.home()");
                  }
               });
            } else if (key != 0) {
               post(os -> os.key(key));
            }
         }
         case "mic" -> {
            this.mic = o.get("on").getAsBoolean();
            if (this.mic) {
               this.comms.say("Talking on your real phone");
            }
         }
         case "dial" -> {
            UUID who = Comms.uuid(o.get("id").getAsString());
            boolean video = o.get("video").getAsBoolean();
            if (who != null && this.calls()) {
               this.dial = new Dial(who, video, System.currentTimeMillis());
            }
         }
         case "hangup" -> this.comms.hangUp();
         case "friends" -> {
            if (!this.showsFriends()) {
               this.sentThere = "";
            }

            this.friendsUntil = this.calls() ? System.currentTimeMillis() + FRIENDS_MS : 0L;
         }
         case "cam" -> this.lens(o.get("on").getAsBoolean());
         default -> {
         }
      }
   }

   private void lens(boolean on) {
      if (on == this.camera) {
         return;
      }

      if (on) {
         this.cameraBefore = this.comms.cameraOn();
         this.camera = true;
         this.comms.setCamera(true);
         LocalHttp http = this.comms.http();
         if (http != null) {
            this.mirrorUrl = http.receive(this::mirrored);
            this.comms.js("ppr.mirror", this.mirrorUrl);
         }
      } else {
         this.camera = false;
         this.unmirror();
         this.comms.setCamera(this.cameraBefore);
      }
   }

   private volatile BufferedImage mirror;
   private volatile String mirrorUrl;

   /** What the real camera sees, small, for our own corner of the call; null: nothing yet. */
   BufferedImage mirror() {
      return this.mirror;
   }

   /** From the page: width, height, and the pixels. */
   private void mirrored(byte[] got) {
      if (got.length < 8 || this.mirrorUrl == null) {
         return;
      }

      ByteBuffer b = ByteBuffer.wrap(got).order(ByteOrder.LITTLE_ENDIAN);
      int w = b.getInt();
      int h = b.getInt();
      if (w <= 0 || h <= 0 || w > 1024 || h > 1024 || got.length != 8 + w * h * 4) {
         return;
      }

      int[] rgb = new int[w * h];
      for (int i = 0, at = 8; i < rgb.length; i++, at += 4) {
         rgb[i] = (got[at] & 255) << 16 | (got[at + 1] & 255) << 8 | got[at + 2] & 255;
      }

      BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
      img.setRGB(0, 0, w, h, rgb, 0, w);
      this.mirror = img;
      this.comms.changed();
   }

   private void unmirror() {
      String url = this.mirrorUrl;
      this.mirrorUrl = null;
      this.mirror = null;
      if (url != null) {
         this.comms.js("ppr.mirror", "");
         LocalHttp http = this.comms.http();
         if (http != null) {
            http.forget(url);
         }
      }
   }

   // ------------------------------------------------------------ the real phone's own screen, in this one

   /** The longest one of its pictures waits for its turn, in ms: whoever touches it wants to see that. */
   private static final double MINE_WAIT = 25.0;
   private volatile FriendPicture mine = new FriendPicture(MINE_WAIT);
   private volatile boolean canShare;
   private volatile boolean shares;
   private volatile boolean hand;
   private volatile boolean writes;
   private boolean watches;
   private String mineUrl;

   /** The app that is connected can show its phone's screen: its owner decides there whether it does. */
   public boolean canShare() {
      return this.canShare;
   }

   public boolean shares() {
      return this.shares;
   }

   /** Its owner lets us touch it, too. */
   public boolean hand() {
      return this.shares && this.hand;
   }

   /** What is typed goes to the real phone: it is in a text field, or the player wants it so. */
   public boolean writes() {
      return this.hand() && this.writes;
   }

   public void setWrites(boolean on) {
      this.writes = on;
   }

   /** The newest picture of its screen, or null. The phone's drawing thread only. */
   public BufferedImage mine() {
      return this.mine.latest();
   }

   public long mineCount() {
      return this.mine.count();
   }

   /** Somebody looks at it: only then it is filmed and sent. */
   public synchronized void watchMine(boolean on) {
      if (this.watches != on) {
         this.watches = on;
         this.mineLine();
      }
   }

   private synchronized void mineLine() {
      boolean want = this.watches && this.shares;
      LocalHttp http = this.comms.http();
      if (want == (this.mineUrl != null) || http == null) {
         return;
      }

      if (want) {
         FriendPicture p = new FriendPicture(MINE_WAIT);
         this.mine = p;
         this.mineUrl = http.receive(p::take);
         this.comms.js("ppr.mine", this.mineUrl);
      } else {
         http.forget(this.mineUrl);
         this.mineUrl = null;
         this.mine = new FriendPicture(MINE_WAIT);
         this.comms.js("ppr.mine", "");
      }
   }

   private void sharing(boolean can, boolean on, boolean hand) {
      this.canShare = can;
      this.shares = on;
      this.hand = hand;
      if (!on || !hand) {
         this.writes = false;
      }

      this.mineLine();
      this.comms.changed();
   }

   private void tell(JsonObject o) {
      if (this.hand()) {
         this.comms.eval("ppr.hand(" + o + ")");
      }
   }

   /** {@code kind}: d down, m moves, u up; x and y from 0 to 1 over the real screen. */
   public void touch(String kind, float x, float y) {
      JsonObject o = new JsonObject();
      o.addProperty("k", kind);
      o.addProperty("x", x);
      o.addProperty("y", y);
      this.tell(o);
   }

   public void wheel(float x, float y, float by) {
      JsonObject o = new JsonObject();
      o.addProperty("k", "w");
      o.addProperty("x", x);
      o.addProperty("y", y);
      o.addProperty("by", by);
      this.tell(o);
   }

   /** back, home, recents, backspace, enter, left or right. */
   public void pressKey(String key) {
      JsonObject o = new JsonObject();
      o.addProperty("k", "key");
      o.addProperty("key", key);
      this.tell(o);
   }

   public void write(String text) {
      JsonObject o = new JsonObject();
      o.addProperty("k", "text");
      o.addProperty("s", text);
      this.tell(o);
   }

   private interface Touch {
      void at(PhoneOS os, float x, float y);
   }

   /** Where on the screen: 0 to 1, from its upper left corner. */
   private static float place(JsonObject o, String k) {
      return Math.max(0.0F, Math.min(1.0F, o.get(k).getAsFloat()));
   }

   private final Finger finger = new Finger();
   private float[] fingerWas;

   /** The screen's thread, just before a picture. */
   private void follow(PhoneOS os) {
      float[] at = this.finger.at(System.nanoTime() / 1.0E6);
      if (at != null && !java.util.Arrays.equals(at, this.fingerWas)) {
         os.drag(at[0], at[1]);
      }

      this.fingerWas = at;
   }

   private static void touch(JsonObject o, Touch what) {
      float x = place(o, "x") * PhoneOS.W;
      float y = place(o, "y") * PhoneOS.H;
      post(os -> what.at(os, x, y));
   }

   private static void post(Consumer<PhoneOS> what) {
      PhoneOS os = PhoneRenderer.os();
      os.post(() -> what.accept(os));
   }

   private void on(String id) {
      this.connected = id;
      this.rate = 60;
      this.told = "";
      this.sentCalls = "";
      this.friendsUntil = 0L;
      this.typing = false;
      synchronized (this) {
         for (Device d : this.saved.devices) {
            if (d.id.equals(id)) {
               d.last = System.currentTimeMillis();
               LOGGER.info("OSS Phone: {} shows this phone", d.name);
            }
         }

         this.save();
      }

      this.tellCalls();
      Minecraft.getInstance().execute(() -> this.show(true));
      this.comms.changed();
   }

   /** Client thread: whether the real phone gets our screen. */
   private void show(boolean on) {
      if (on) {
         PhoneRenderer.watch(this::picture, () -> this.rate, this::follow);
      } else {
         PhoneRenderer.watch(null, null, null);
      }
   }

   private void off() {
      if (this.connected != null) {
         this.connected = null;
         this.mic = false;
         this.lens(false);
         this.sharing(false, false, false);
         Minecraft.getInstance().execute(() -> this.show(false));
         this.comms.changed();
      }
   }

   // ------------------------------------------------------------ the screen

   /** Pictures a second the real phone shows and the way there takes. */
   private volatile int rate = 60;

   private record Picture(int[] argb, int w, int h, long at) {
   }

   private final AtomicReference<Picture> next = new AtomicReference<>();
   private final AtomicBoolean busy = new AtomicBoolean();

   /** The screen's thread. Only the newest picture counts, but that one always arrives. */
   private void picture(int[] argb, int w, int h) {
      // A video has colours for each two pixels: both sides even.
      int[] mine = Spare.ints(w * (h & ~1));
      System.arraycopy(argb, 0, mine, 0, mine.length);
      Picture was = this.next.getAndSet(new Picture(mine, w, h & ~1, System.nanoTime()));
      if (was != null) {
         Spare.back(was.argb);
      }

      if (this.busy.compareAndSet(false, true)) {
         Thread.ofVirtual().start(this::send);
      }
   }

   private void send() {
      while (true) {
         try {
            for (Picture p = this.next.getAndSet(null); p != null; p = this.next.getAndSet(null)) {
               long start = System.nanoTime();
               LocalHttp http = this.comms.http();
               if (http != null && this.connected != null) {
                  http.pipe().send(PagePipe.Kind.SCREEN, Comms.i420(p.argb, p.w, p.h), p.w, p.h, p.at / 1000L);
               }

               Spare.back(p.argb);

               long left = PICTURE_NS - (System.nanoTime() - start);
               if (left > 0L) {
                  Thread.sleep(left / 1_000_000L);
               }
            }
         } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
         } catch (RuntimeException e) {
            LOGGER.debug("picture for the real phone failed", e);
         } finally {
            this.busy.set(false);
         }

         if (this.next.get() == null || !this.busy.compareAndSet(false, true)) {
            return;
         }
      }
   }
}
