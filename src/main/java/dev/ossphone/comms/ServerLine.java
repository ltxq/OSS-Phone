package dev.ossphone.comms;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * The way to other phones through a Minecraft server that has OSS Link (its PROTOCOL.md describes the bytes). The server
 * only hands on what it can't read: the two phones agree on a key of their own for every link, and what both sign to show
 * who they are (Comms) includes {@link #binding}, so a server that put itself in between would be noticed.
 */
public final class ServerLine {
   public static final String CHANNEL = "osslink:main";
   static final int VERSION = 1;

   /** What becomes of links; called without a lock held. */
   public interface Events {
      /** The server carries for us, or no longer does. */
      void ready(boolean on);

      void up(UUID who);

      /** An open link is gone. */
      void down(UUID who);

      /** Not to be reached this way. */
      void gone(UUID who);

      void data(UUID who, String json);

      /** The server calls somebody {@code shown}; the note, which they signed, says who that is. */
      void moved(UUID shown, String note);

      /** Air: a note from somebody close by. */
      void note(String from, String note);

      /** Air: they have no phone here, or an older one. */
      void nobody(String to, String note);

      /** The server carries calls too, for devices that can't reach each other directly; null: it does not. */
      void calls(java.net.InetSocketAddress at, String name, String password);
   }

   public interface Wire {
      void send(byte[] frame);
   }

   private static final byte KEY = 1;
   private static final byte ANSWER = 2;
   private static final byte DATA = 3;
   private static final byte END = 4;
   private static final int KEY_LEN = 44;
   private static final int CHUNK = 30_000;
   private static final int MOST_WHOLE = 4 << 20;
   private static final int MOST_WAITING = 8 << 20;
   private static final long DIAL_NS = 4_000_000_000L;

   private static final class Link {
      final KeyPair mine;
      final long since = System.nanoTime();
      byte[] theirs;
      SecretKeySpec out;
      SecretKeySpec in;
      String binding = "";
      long sent;
      long seen;
      /** Long messages come in parts; big slow things have a lane of their own, so that small ones can pass them. */
      final ByteArrayOutputStream[] parts = {new ByteArrayOutputStream(), new ByteArrayOutputStream()};

      Link(KeyPair mine) {
         this.mine = mine;
      }

      boolean open() {
         return this.out != null;
      }

      byte[] pub() {
         return this.mine.getPublic().getEncoded();
      }
   }

   private record Part(UUID to, Link link, byte[] plain) {
   }

   private final Events events;
   private final Wire wire;
   private final Map<UUID, Link> links = new HashMap<>();
   private final List<ArrayDeque<Part>> lanes = List.of(new ArrayDeque<>(), new ArrayDeque<>());
   private final List<Runnable> news = new ArrayList<>();
   private int waiting;
   private boolean ready;
   private UUID me;
   private String note;
   private boolean greeted;
   /** What players close by know us as (Air), and what the server was told. */
   private String near;
   private String nearTold;
   private final Map<UUID, String[]> notes = new java.util.LinkedHashMap<>();
   private double rate = 200_000.0;
   private double budget;
   private long budgetAt = System.nanoTime();

   public ServerLine(Wire wire, Events events) {
      this.wire = wire;
      this.events = events;
   }

   public synchronized boolean ready() {
      return this.ready;
   }

   /** Proves, once signed by both, that nobody sits in the middle of this link. */
   public synchronized String binding(UUID who) {
      Link l = this.links.get(who);
      return l == null ? "" : l.binding;
   }

   /** Every client tick. {@code usable}: we are on a server that knows the channel, and the phone is on. */
   public void tick(boolean usable, UUID id, String myNote) {
      this.locked(() -> {
         if (!usable) {
            this.lose();
            return;
         }

         if (!this.greeted || !id.equals(this.me) || !Objects.equals(myNote, this.note)) {
            this.greeted = true;
            this.nearTold = null;
            this.me = id;
            this.note = myNote;
            byte[] n = myNote == null ? new byte[0] : myNote.getBytes(StandardCharsets.UTF_8);
            this.wire.send(ByteBuffer.allocate(18 + n.length).put((byte)1).put((byte)VERSION).putLong(id.getMostSignificantBits())
               .putLong(id.getLeastSignificantBits()).put(n).array());
         }

         if (this.ready && !Objects.equals(this.near, this.nearTold)) {
            this.tellNear();
         }

         long now = System.nanoTime();
         for (UUID who : List.copyOf(this.links.keySet())) {
            Link l = this.links.get(who);
            if (!l.open() && now - l.since > DIAL_NS) {
               this.links.remove(who);
               this.news.add(() -> this.events.gone(who));
            }
         }

         this.flush();
      });
   }

   /** Another server, or the same one anew: it knows nothing of us yet. */
   public void joined() {
      this.locked(this::lose);
   }

   /** The phone starts anew: says goodbye to everybody, without telling {@link Events}. */
   public void reset() {
      this.locked(() -> {
         this.links.keySet().forEach(who -> this.to(who, new byte[]{END}));
         this.links.clear();
         this.lanes.forEach(ArrayDeque::clear);
         this.waiting = 0;
      });
   }

   /** Asks whether the server carries calls. {@code server}: the address by which we reach it. */
   public void askCalls(java.net.InetAddress server) {
      this.locked(() -> {
         if (this.ready) {
            this.wire.send(join((byte)6, server == null ? new byte[0] : server.getAddress()));
         }
      });
   }

   private void calls(byte[] f) {
      try {
         ByteBuffer b = ByteBuffer.wrap(f, 1, f.length - 1);
         int port = b.getShort() & 0xFFFF;
         byte[][] parts = new byte[3][];
         for (int i = 0; i < 3; i++) {
            parts[i] = new byte[b.get() & 0xFF];
            b.get(parts[i]);
         }

         java.net.InetSocketAddress at = port == 0 ? null : new java.net.InetSocketAddress(java.net.InetAddress.getByAddress(parts[0]), port);
         this.news.add(() -> this.events.calls(at, new String(parts[1], StandardCharsets.UTF_8), new String(parts[2], StandardCharsets.UTF_8)));
      } catch (java.nio.BufferUnderflowException | java.net.UnknownHostException e) {
         // Nothing to use.
      }
   }

   /** Air: what players close by know us as; null: nothing. */
   public void near(String name) {
      this.locked(() -> {
         this.near = name;
         if (this.ready && !Objects.equals(name, this.nearTold)) {
            this.tellNear();
         }
      });
   }

   private void tellNear() {
      this.nearTold = this.near;
      this.wire.send(this.near == null ? new byte[]{4} : about((byte)4, name(this.near), new byte[0]));
   }

   /** Air: a note to somebody close by. False: not this way. The server could read it, as the signaling server could. */
   public boolean note(String to, String note) {
      boolean[] sent = {false};
      this.locked(() -> {
         byte[] from = this.near == null ? null : this.near.getBytes(StandardCharsets.UTF_8);
         byte[] text = note.getBytes(StandardCharsets.UTF_8);
         if (!this.ready || from == null || from.length > 200 || text.length > 16_000) {
            return;
         }

         if (!this.near.equals(this.nearTold)) {
            this.tellNear();
         }

         UUID name = name(to);
         this.notes.remove(name);
         this.notes.put(name, new String[]{to, note});
         if (this.notes.size() > 40) {
            this.notes.remove(this.notes.keySet().iterator().next());
         }

         this.wire.send(about((byte)5, name, join(new byte[]{(byte)from.length}, from, text)));
         sent[0] = true;
      });
      return sent[0];
   }

   private static UUID name(String air) {
      try {
         ByteBuffer b = ByteBuffer.wrap(MessageDigest.getInstance("SHA-256").digest(air.getBytes(StandardCharsets.UTF_8)));
         return new UUID(b.getLong(), b.getLong());
      } catch (GeneralSecurityException e) {
         throw new IllegalStateException(e);
      }
   }

   public void open(UUID who) {
      this.locked(() -> {
         if (!this.ready || who.equals(this.me)) {
            this.news.add(() -> this.events.gone(who));
            return;
         }

         Link l = this.links.get(who);
         if (l != null) {
            if (l.open()) {
               this.news.add(() -> this.events.up(who));
            }

            return;
         }

         l = new Link(pair());
         this.links.put(who, l);
         this.to(who, join(KEY, l.pub()));
      });
   }

   public void close(UUID who) {
      this.locked(() -> {
         if (this.links.remove(who) != null) {
            this.to(who, new byte[]{END});
         }
      });
   }

   /** @param bulk may wait behind everything else (pieces of pictures) */
   public void send(UUID who, String json, boolean bulk) {
      this.locked(() -> {
         Link l = this.links.get(who);
         if (l == null || !l.open()) {
            return;
         }

         byte[] all = json.getBytes(StandardCharsets.UTF_8);
         if (all.length > MOST_WHOLE || this.waiting + all.length > MOST_WAITING) {
            this.end(who, true);
            return;
         }

         int lane = bulk ? 1 : 0;
         for (int at = 0; at == 0 || at < all.length; at += CHUNK) {
            int n = Math.min(CHUNK, all.length - at);
            byte[] plain = new byte[1 + n];
            plain[0] = (byte)(lane | (at + n < all.length ? 2 : 0));
            System.arraycopy(all, at, plain, 1, n);
            this.lanes.get(lane).add(new Part(who, l, plain));
            this.waiting += plain.length;
         }

         this.flush();
      });
   }

   /** Something came from the server. */
   public void receive(byte[] f) {
      this.locked(() -> {
         if (f.length == 0 || !this.greeted) {
            return;
         }

         ByteBuffer b = ByteBuffer.wrap(f, 1, f.length - 1);
         switch (f[0]) {
            case 1 -> {
               if (f.length >= 10 && b.get() == VERSION) {
                  b.getInt();
                  this.rate = Math.max(8_000, b.getInt()) * 0.9;
                  if (!this.ready) {
                     this.ready = true;
                     this.budget = this.rate * 3.0;
                     this.budgetAt = System.nanoTime();
                     this.news.add(() -> this.events.ready(true));
                  }
               }
            }
            case 2 -> {
               if (f.length > 17) {
                  this.from(new UUID(b.getLong(), b.getLong()), Arrays.copyOfRange(f, 17, f.length));
               }
            }
            case 3 -> {
               if (f.length >= 17) {
                  UUID who = new UUID(b.getLong(), b.getLong());
                  this.end(who, false);
               }
            }
            case 4 -> {
               if (f.length > 17) {
                  UUID who = new UUID(b.getLong(), b.getLong());
                  String theirs = new String(f, 17, f.length - 17, StandardCharsets.UTF_8);
                  this.links.remove(who);
                  this.news.add(() -> this.events.moved(who, theirs));
               }
            }
            case 5 -> this.drop();
            case 6 -> {
               int n = f.length > 18 ? f[17] & 0xFF : 0;
               if (n > 0 && f.length > 18 + n) {
                  UUID name = new UUID(b.getLong(), b.getLong());
                  String from = new String(f, 18, n, StandardCharsets.UTF_8);
                  String text = new String(f, 18 + n, f.length - 18 - n, StandardCharsets.UTF_8);
                  // The server says who sent it; they can't give another's name.
                  if (name(from).equals(name)) {
                     this.news.add(() -> this.events.note(from, text));
                  }
               }
            }
            case 7 -> {
               String[] sent = f.length == 17 ? this.notes.remove(new UUID(b.getLong(), b.getLong())) : null;
               if (sent != null) {
                  this.news.add(() -> this.events.nobody(sent[0], sent[1]));
               }
            }
            case 8 -> this.calls(f);
            default -> {
            }
         }
      });
   }

   private void from(UUID who, byte[] p) {
      Link l = this.links.get(who);
      switch (p[0]) {
         case KEY -> {
            if (p.length != 1 + KEY_LEN) {
               return;
            }

            byte[] key = Arrays.copyOfRange(p, 1, p.length);
            if (l != null && l.open()) {
               if (Arrays.equals(l.theirs, key)) {
                  return;
               }

               // They lost the old link and begin a new one.
               this.links.remove(who);
               this.news.add(() -> this.events.down(who));
               l = null;
            }

            Link n = l == null ? new Link(pair()) : l;
            if (this.agree(n, key)) {
               this.links.put(who, n);
               this.to(who, join(ANSWER, n.pub(), key));
               this.news.add(() -> this.events.up(who));
            }
         }
         case ANSWER -> {
            if (p.length != 1 + 2 * KEY_LEN) {
               return;
            }

            byte[] key = Arrays.copyOfRange(p, 1, 1 + KEY_LEN);
            boolean mine = l != null && Arrays.equals(l.pub(), Arrays.copyOfRange(p, 1 + KEY_LEN, p.length));
            if (mine && l.open() && Arrays.equals(l.theirs, key)) {
               return;
            }

            if (mine && !l.open() && this.agree(l, key)) {
               this.news.add(() -> this.events.up(who));
            } else if (l == null) {
               this.to(who, new byte[]{END});
            }
         }
         case DATA -> {
            if (l == null || !l.open()) {
               if (l == null) {
                  this.to(who, new byte[]{END});
               }

               return;
            }

            this.data(who, l, p);
         }
         case END -> this.end(who, false);
         default -> {
         }
      }
   }

   private void data(UUID who, Link l, byte[] p) {
      if (p.length < 1 + 8 + 1 + 16) {
         return;
      }

      long n = ByteBuffer.wrap(p, 1, 8).getLong();
      byte[] plain;
      try {
         if (n <= l.seen) {
            throw new GeneralSecurityException("an old message again");
         }

         Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
         c.init(Cipher.DECRYPT_MODE, l.in, new GCMParameterSpec(128, iv(n)));
         plain = c.doFinal(p, 9, p.length - 9);
      } catch (GeneralSecurityException e) {
         this.end(who, true);
         return;
      }

      // One that is missing (the server dropped it) may have been part of something.
      if (n != l.seen + 1) {
         this.end(who, true);
         return;
      }

      l.seen = n;
      ByteArrayOutputStream all = l.parts[plain[0] & 1];
      all.write(plain, 1, plain.length - 1);
      if (all.size() > MOST_WHOLE) {
         this.end(who, true);
      } else if ((plain[0] & 2) == 0) {
         String json = all.toString(StandardCharsets.UTF_8);
         all.reset();
         this.news.add(() -> this.events.data(who, json));
      }
   }

   private void flush() {
      long now = System.nanoTime();
      this.budget = Math.min(this.rate * 3.0, this.budget + (now - this.budgetAt) / 1.0E9 * this.rate);
      this.budgetAt = now;
      for (ArrayDeque<Part> lane : this.lanes) {
         while (!lane.isEmpty()) {
            Part p = lane.peek();
            if (this.links.get(p.to) == p.link) {
               int size = p.plain.length + 64;
               if (this.budget < size) {
                  return;
               }

               this.budget -= size;
               this.seal(p);
            }

            lane.poll();
            this.waiting -= p.plain.length;
         }
      }
   }

   private void seal(Part p) {
      try {
         long n = ++p.link.sent;
         Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
         c.init(Cipher.ENCRYPT_MODE, p.link.out, new GCMParameterSpec(128, iv(n)));
         byte[] sealed = c.doFinal(p.plain);
         this.to(p.to, ByteBuffer.allocate(9 + sealed.length).put(DATA).putLong(n).put(sealed).array());
      } catch (GeneralSecurityException e) {
         throw new IllegalStateException(e);
      }
   }

   private static byte[] iv(long n) {
      return ByteBuffer.allocate(12).putInt(0).putLong(n).array();
   }

   private boolean agree(Link l, byte[] key) {
      try {
         KeyAgreement a = KeyAgreement.getInstance("X25519");
         a.init(l.mine.getPrivate());
         a.doPhase(KeyFactory.getInstance("X25519").generatePublic(new X509EncodedKeySpec(key)), true);
         byte[] secret = a.generateSecret();
         byte[] mine = l.pub();
         boolean first = Arrays.compareUnsigned(mine, key) < 0;
         byte[] both = first ? join(mine, key) : join(key, mine);
         l.out = key(secret, both, mine);
         l.in = key(secret, both, key);
         l.binding = "|osslink|" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(both));
         l.theirs = key;
         return true;
      } catch (GeneralSecurityException e) {
         return false;
      }
   }

   private static SecretKeySpec key(byte[] secret, byte[] both, byte[] sender) throws GeneralSecurityException {
      MessageDigest d = MessageDigest.getInstance("SHA-256");
      d.update("osslink-1".getBytes(StandardCharsets.US_ASCII));
      d.update(secret);
      d.update(both);
      return new SecretKeySpec(d.digest(sender), "AES");
   }

   private static KeyPair pair() {
      try {
         return KeyPairGenerator.getInstance("X25519").generateKeyPair();
      } catch (GeneralSecurityException e) {
         throw new IllegalStateException(e);
      }
   }

   private void end(UUID who, boolean tell) {
      Link l = this.links.remove(who);
      if (l == null) {
         return;
      }

      if (tell) {
         this.to(who, new byte[]{END});
      }

      this.news.add(() -> {
         if (l.open()) {
            this.events.down(who);
         } else {
            this.events.gone(who);
         }
      });
   }

   /** The server is no longer there, or was changed. */
   private void lose() {
      this.greeted = false;
      this.drop();
   }

   private void drop() {
      List.copyOf(this.links.keySet()).forEach(who -> this.end(who, false));
      this.lanes.forEach(ArrayDeque::clear);
      this.waiting = 0;
      this.nearTold = null;
      this.notes.clear();
      if (this.ready) {
         this.ready = false;
         this.news.add(() -> this.events.ready(false));
      }
   }

   private void to(UUID who, byte[] sealed) {
      this.wire.send(about((byte)2, who, sealed));
   }

   private static byte[] about(byte kind, UUID who, byte[] more) {
      return ByteBuffer.allocate(17 + more.length).put(kind).putLong(who.getMostSignificantBits()).putLong(who.getLeastSignificantBits()).put(more).array();
   }

   private static byte[] join(byte kind, byte[]... parts) {
      return join(new byte[]{kind}, join(parts));
   }

   private static byte[] join(byte[]... parts) {
      ByteArrayOutputStream o = new ByteArrayOutputStream();
      for (byte[] p : parts) {
         o.writeBytes(p);
      }

      return o.toByteArray();
   }

   private void locked(Runnable r) {
      List<Runnable> todo;
      synchronized (this) {
         r.run();
         todo = List.copyOf(this.news);
         this.news.clear();
      }

      todo.forEach(Runnable::run);
   }
}
