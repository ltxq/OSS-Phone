package dev.ossphone.comms;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * Photos and voices in chats. The message says that there is one; the phone that gets it then asks for it piece by piece over the
 * same link, a few pieces ahead. So a photo gets through wherever messages do, a slow line only takes longer, calls and
 * messages are not held up behind it, and after a break it goes on where it was. The message counts as delivered when
 * the photo is there.
 */
final class PhotoPost {
   /** Every piece is one message of the link, which takes up to 16 KB. */
   private static final int PIECE = 9000;
   private static final int AHEAD = 8;
   private static final int MAX_BYTES = 3 << 20;
   private static final int MAX_SIDE = 1600;
   /** The longest voice message; the page stops there. */
   static final int MAX_SECS = 120;
   private static final int MAX_WAITING = 60;
   private static final long QUIET_MS = 15_000L;

   private static final class Coming {
      final UUID from;
      final String id;
      final CommsStore.Photo photo;
      byte[] data;
      int got;
      int asked;
      long at;

      Coming(UUID from, String id, CommsStore.Photo photo) {
         this.from = from;
         this.id = id;
         this.photo = photo;
      }
   }

   private final CommsStore store;
   private final BiConsumer<UUID, JsonObject> send;
   private final BiConsumer<UUID, CommsStore.Photo> arrived;
   private final Map<String, Coming> coming = new LinkedHashMap<>();
   /** How much of my photos the others have asked for. */
   private final Map<String, Float> going = new java.util.concurrent.ConcurrentHashMap<>();
   private String readId;
   private byte[] readData;

   /** {@code arrived}: a new photo of this contact is there. */
   PhotoPost(CommsStore store, BiConsumer<UUID, JsonObject> send, BiConsumer<UUID, CommsStore.Photo> arrived) {
      this.store = store;
      this.send = send;
      this.arrived = arrived;
   }

   private static String sha256(byte[] data) {
      try {
         return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
      } catch (java.security.NoSuchAlgorithmException e) {
         throw new IllegalStateException(e);
      }
   }

   // ------------------------------------------------------------ out

   /** Makes the photo small enough and puts it into the chat. Slow: not on the game's or the phone's thread. */
   CommsStore.Message add(UUID to, Path file) throws IOException {
      java.awt.image.BufferedImage image = javax.imageio.ImageIO.read(file.toFile());
      if (image == null) {
         throw new IOException("not a picture");
      }

      java.awt.image.BufferedImage fit = Pictures.fit(image, MAX_SIDE);
      byte[] data = Pictures.jpeg(fit, 0.85F);
      if (data.length > MAX_BYTES) {
         data = Pictures.jpeg(fit, 0.6F);
      }

      if (data.length > MAX_BYTES) {
         throw new IOException("too large");
      }

      CommsStore.Photo p = new CommsStore.Photo();
      p.size = data.length;
      p.sha = sha256(data);
      p.w = fit.getWidth();
      p.h = fit.getHeight();
      return this.save(to, "Photo", p, data);
   }

   /** Puts a recorded voice into the chat. */
   CommsStore.Message addVoice(UUID to, byte[] data, int secs, String wave) throws IOException {
      if (data.length > MAX_BYTES || !voice(data)) {
         throw new IOException("not a recording");
      }

      CommsStore.Photo p = new CommsStore.Photo();
      p.size = data.length;
      p.sha = sha256(data);
      p.secs = Math.max(1, Math.min(MAX_SECS, secs));
      p.wave = wave;
      return this.save(to, "Voice message", p, data);
   }

   /** WebM, which is what the browser records. */
   private static boolean voice(byte[] d) {
      return d.length > 64 && (d[0] & 255) == 0x1A && (d[1] & 255) == 0x45 && (d[2] & 255) == 0xDF && (d[3] & 255) == 0xA3;
   }

   private CommsStore.Message save(UUID to, String text, CommsStore.Photo p, byte[] data) throws IOException {
      CommsStore.Message m = this.store.addMine(to, text, p, data);
      if (m == null) {
         throw new IOException("not saved");
      }

      return m;
   }

   static JsonObject describe(CommsStore.Photo p) {
      JsonObject o = new JsonObject();
      o.addProperty("size", p.size);
      o.addProperty("sha", p.sha);
      if (p.secs > 0) {
         o.addProperty("secs", p.secs);
         o.addProperty("wave", p.wave);
      } else {
         o.addProperty("w", p.w);
         o.addProperty("h", p.h);
      }

      return o;
   }

   /** The other side asks for a piece of one of my photos. */
   synchronized void onAsk(UUID peer, JsonObject d) {
      String id = d.get("id").getAsString();
      int at = d.get("at").getAsInt();
      if (!id.equals(this.readId)) {
         byte[] data = this.store.myPhoto(peer, id);
         if (data == null) {
            return;
         }

         this.readId = id;
         this.readData = data;
      } else if (!this.store.isMine(peer, id)) {
         return;
      }

      if (at < 0 || at >= this.readData.length) {
         return;
      }

      int to = Math.min(this.readData.length, at + PIECE);
      JsonObject o = new JsonObject();
      o.addProperty("k", "piece");
      o.addProperty("id", id);
      o.addProperty("at", at);
      o.addProperty("b", Base64.getEncoder().encodeToString(java.util.Arrays.copyOfRange(this.readData, at, to)));
      this.send.accept(peer, o);
      this.going.put(id, (float)at / this.readData.length);
   }

   // ------------------------------------------------------------ in

   /** Null if what a message says about its photo makes no sense. */
   static CommsStore.Photo read(JsonObject d) {
      String kind = d.has("voice") ? "voice" : "photo";
      if (!d.has(kind) || !d.get(kind).isJsonObject() || !d.get("id").getAsString().matches("[0-9a-f]{16}")) {
         return null;
      }

      JsonObject o = d.getAsJsonObject(kind);
      CommsStore.Photo p = new CommsStore.Photo();
      p.size = o.get("size").getAsInt();
      p.sha = o.get("sha").getAsString();
      boolean fine = p.size > 0 && p.size <= MAX_BYTES && p.sha.matches("[0-9a-f]{64}");
      if (kind.equals("voice")) {
         p.secs = o.get("secs").getAsInt();
         p.wave = o.get("wave").getAsString();
         return fine && p.secs > 0 && p.secs <= MAX_SECS && p.wave.matches("[0-9a-f]{1,48}") ? p : null;
      }

      p.w = o.get("w").getAsInt();
      p.h = o.get("h").getAsInt();
      return fine && p.w > 0 && p.h > 0 && p.w <= 4096 && p.h <= 4096 ? p : null;
   }

   /** A message with a photo came, for the first time or again after a break. */
   synchronized void expect(UUID from, String id, CommsStore.Photo photo) {
      Coming c = this.coming.get(from + id);
      if (c == null) {
         if (this.coming.size() >= MAX_WAITING) {
            // The rest is announced again the next time the two phones meet.
            return;
         }

         c = new Coming(from, id, photo);
         this.coming.put(from + id, c);
      }

      c.asked = c.got;
      this.ask(from);
   }

   /** One photo after the other for each contact. */
   private void ask(UUID from) {
      Coming c = this.first(from);
      if (c == null) {
         return;
      }

      if (c.data == null) {
         c.data = new byte[c.photo.size];
      }

      c.at = System.currentTimeMillis();
      while (c.asked < c.photo.size && c.asked < c.got + PIECE * AHEAD) {
         JsonObject o = new JsonObject();
         o.addProperty("k", "want");
         o.addProperty("id", c.id);
         o.addProperty("at", c.asked);
         this.send.accept(from, o);
         c.asked = Math.min(c.photo.size, c.asked + PIECE);
      }
   }

   private Coming first(UUID from) {
      return this.coming.values().stream().filter(c -> c.from.equals(from)).findFirst().orElse(null);
   }

   synchronized void onPiece(UUID from, JsonObject d) {
      Coming c = this.coming.get(from + d.get("id").getAsString());
      if (c == null || c.data == null || d.get("at").getAsInt() != c.got) {
         return;
      }

      byte[] b = Base64.getDecoder().decode(d.get("b").getAsString());
      if (b.length != Math.min(PIECE, c.photo.size - c.got)) {
         return;
      }

      System.arraycopy(b, 0, c.data, c.got, b.length);
      c.got += b.length;
      if (c.got < c.photo.size) {
         this.ask(from);
         return;
      }

      this.coming.remove(from + c.id);
      this.ask(from);
      Thread.ofVirtual().start(() -> {
         boolean good = sha256(c.data).equals(c.photo.sha) && (c.photo.secs > 0 ? voice(c.data) : Pictures.read(c.data) != null);
         boolean kept = this.store.photoCame(from, c.id, good ? c.data : null);
         // One that is broken would be so again: do not ask for it for ever.
         if (kept || !good) {
            JsonObject ack = new JsonObject();
            ack.addProperty("k", "ack");
            ack.addProperty("id", c.id);
            this.send.accept(from, ack);
         }

         if (kept) {
            this.arrived.accept(from, c.photo);
         }
      });
   }

   /** Now and then: asks again where nothing came for a while. */
   synchronized void tick(java.util.function.Predicate<UUID> linked) {
      long now = System.currentTimeMillis();
      for (UUID from : this.coming.values().stream().map(c -> c.from).distinct().toList()) {
         Coming c = this.first(from);
         if (now - c.at > QUIET_MS && linked.test(from)) {
            c.asked = c.got;
            // To the end of the line: one that they no longer have must not hold up the others.
            this.coming.remove(from + c.id);
            this.coming.put(from + c.id, c);
            this.ask(from);
         }
      }
   }

   /** From 0 to 1, or -1 if nothing is known about it. */
   synchronized float part(UUID with, String id, boolean mine) {
      if (mine) {
         return this.going.getOrDefault(id, -1.0F);
      }

      Coming c = this.coming.get(with + id);
      return c == null ? -1.0F : (float)c.got / c.photo.size;
   }
}
