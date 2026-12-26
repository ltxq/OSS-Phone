package dev.ossphone.comms;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.HexFormat;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * This player's Ed25519 key, made on first use and kept in identity.json. Each link is checked both ways: the other
 * side signs our random nonce (with both ids, so a proof can't be replayed elsewhere, and with the link's certificates, so it can't be passed on) and we check it against the key
 * we saved for that contact the first time (trust on first use, like SSH).
 */
public final class Identity {
   private static final SecureRandom RANDOM = new SecureRandom();
   private final PrivateKey secret;
   private final String publicKey;
   /** Keys this player's phone had before in other game folders; each signed that this one is the same person. */
   private JsonArray before = new JsonArray();

   private Identity(PrivateKey secret, String publicKey) {
      this.secret = secret;
      this.publicKey = publicKey;
   }

   /**
    * One key for an account, whichever game folder it plays from: launchers give each Minecraft version its own, and
    * friends would take the other version for another phone. A folder that already has a key of its own hands over to
    * the common one: the old key signs for it, which friends who know the old one accept.
    */
   public static Identity load(Path file, Path common, UUID account) throws Exception {
      Files.createDirectories(common);
      Path shared = common.resolve(account + ".json");
      try (FileChannel c = FileChannel.open(common.resolve("keys.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE); FileLock lock = c.lock()) {
         if (!Files.exists(shared)) {
            Identity own = load(file);
            own.save(shared);
            return own;
         }

         Identity one = load(shared);
         if (!Files.exists(file)) {
            one.save(file);
            return one;
         }

         Identity own = load(file);
         if (!own.publicKey.equals(one.publicKey)) {
            JsonObject o = new JsonObject();
            o.addProperty("pub", own.publicKey);
            o.addProperty("sig", own.signText(handOver(own.publicKey, one.publicKey)));
            JsonArray all = new JsonArray();
            all.add(o);
            for (JsonElement e : one.before) {
               if (all.size() < MOST_BEFORE && !e.getAsJsonObject().get("pub").getAsString().equals(own.publicKey)) {
                  all.add(e);
               }
            }

            one.before = all;
            one.save(shared);
            Files.move(file, file.resolveSibling("identity-before.json"), StandardCopyOption.REPLACE_EXISTING);
            one.save(file);
         }

         return one;
      }
   }

   private static final int MOST_BEFORE = 6;

   /**
    * A new key in place of this one, which signs for it: for when another device has had a copy and should not any more.
    * Friends take the new one over at the next link, and from then on the old one is a stranger's.
    */
   Identity renew(Path file, Path common, UUID account) throws Exception {
      KeyPair pair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
      Identity one = new Identity(pair.getPrivate(), Base64.getEncoder().encodeToString(pair.getPublic().getEncoded()));
      JsonObject o = new JsonObject();
      o.addProperty("pub", this.publicKey);
      o.addProperty("sig", this.signText(handOver(this.publicKey, one.publicKey)));
      one.before.add(o);
      // Friends who were away meanwhile know one from before that: it signed for this one, and this one for the next.
      for (JsonElement e : this.before) {
         if (one.before.size() < MOST_BEFORE) {
            one.before.add(e);
         }
      }

      try (FileChannel c = FileChannel.open(common.resolve("keys.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE); FileLock lock = c.lock()) {
         one.save(common.resolve(account + ".json"));
         one.save(file);
      }

      return one;
   }

   /** For the player's own phone, over the link that was paired (see {@link Remote}): the key itself. */
   String secret() {
      return Base64.getEncoder().encodeToString(this.secret.getEncoded());
   }

   private static String handOver(String from, String to) {
      return "ossphone-newkey|" + from + "|" + to;
   }

   /** For a greeting: the keys from before, or null if there are none. */
   public JsonArray before() {
      return this.before.isEmpty() ? null : this.before;
   }

   /** True if the greeting shows that the holder of {@code known} went over to {@code now}. */
   public static boolean handedOver(JsonObject greeting, String known, String now) {
      if (known == null || !greeting.has("was") || !greeting.get("was").isJsonArray()) {
         return false;
      }

      List<String[]> was = new ArrayList<>();
      for (JsonElement e : greeting.getAsJsonArray("was")) {
         if (was.size() < MOST_BEFORE && e.isJsonObject() && e.getAsJsonObject().has("pub") && e.getAsJsonObject().has("sig")) {
            was.add(new String[]{e.getAsJsonObject().get("pub").getAsString(), e.getAsJsonObject().get("sig").getAsString()});
         }
      }

      // From the one we know to the next, and so on: each was signed for by the one before it.
      Set<String> reached = new HashSet<>();
      reached.add(known);
      for (boolean more = true; more; ) {
         more = false;
         for (String[] w : was) {
            if (!reached.contains(w[0])) {
               continue;
            }

            if (verifyText(w[0], w[1], handOver(w[0], now))) {
               return true;
            }

            for (String[] next : was) {
               if (!reached.contains(next[0]) && verifyText(w[0], w[1], handOver(w[0], next[0]))) {
                  reached.add(next[0]);
                  more = true;
               }
            }
         }
      }

      return false;
   }

   private void save(Path file) throws Exception {
      JsonObject o = new JsonObject();
      o.addProperty("public", this.publicKey);
      o.addProperty("private", Base64.getEncoder().encodeToString(this.secret.getEncoded()));
      if (!this.before.isEmpty()) {
         o.add("before", this.before);
      }

      Path part = file.resolveSibling(file.getFileName() + ".part");
      Files.deleteIfExists(part);
      if (Files.getFileStore(file.getParent()).supportsFileAttributeView("posix")) {
         Files.createFile(part, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
      }

      Files.writeString(part, o.toString());
      Files.move(part, file, StandardCopyOption.REPLACE_EXISTING);
   }

   public static Identity load(Path file) throws Exception {
      if (Files.exists(file)) {
         JsonObject o = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
         byte[] priv = Base64.getDecoder().decode(o.get("private").getAsString());
         PrivateKey key = KeyFactory.getInstance("Ed25519").generatePrivate(new PKCS8EncodedKeySpec(priv));
         Identity me = new Identity(key, o.get("public").getAsString());
         if (o.has("before")) {
            me.before = o.getAsJsonArray("before");
         }

         return me;
      }

      KeyPair pair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
      String pub = Base64.getEncoder().encodeToString(pair.getPublic().getEncoded());
      Files.createDirectories(file.getParent());
      Identity me = new Identity(pair.getPrivate(), pub);
      me.save(file);
      return me;
   }

   /** Base64 of the X.509 (SPKI) encoding: the same bytes a browser exports with crypto.subtle "spki". */
   public String publicKey() {
      return this.publicKey;
   }

   public static String nonce() {
      byte[] b = new byte[24];
      RANDOM.nextBytes(b);
      return HexFormat.of().formatHex(b);
   }

   private static final String LINK = "link-";

   /**
    * The question of a phone that wants the proof made for this very link (see {@link #signLink}). A phone that knows
    * such questions never answers one in the old way, so nobody in between can have it fall back to that.
    */
   static String linkNonce() {
      return LINK + nonce();
   }

   static boolean linked(String nonce) {
      return nonce.startsWith(LINK);
   }

   /** With the certificates both ends of the encrypted link see: passed on over another link it is worth nothing. */
   private static String linkText(String nonce, String signer, String verifier, String signerPrint, String verifierPrint) {
      return "ossphone-link|" + nonce + "|" + signer + "|" + verifier + "|" + signerPrint + "|" + verifierPrint;
   }

   String signLink(String nonce, String me, String them, String myPrint, String theirPrint) throws Exception {
      if (!known(myPrint) || !known(theirPrint)) {
         throw new java.security.GeneralSecurityException("the link's certificates are not known");
      }

      return this.signText(linkText(nonce, me, them, myPrint, theirPrint));
   }

   static boolean verifyLink(String publicKey, String signature, String nonce, String signer, String verifier, String signerPrint, String verifierPrint) {
      return known(signerPrint) && known(verifierPrint) && verifyText(publicKey, signature, linkText(nonce, signer, verifier, signerPrint, verifierPrint));
   }

   private static boolean known(String print) {
      return print != null && !print.isEmpty();
   }

   /** What is signed to prove a key. The "pocketphone" tag is from the mod's old name; changing it would break calls with older versions. */
   private static byte[] proofText(String nonce, String signer, String verifier) {
      return ("pocketphone-proof|" + nonce + "|" + signer + "|" + verifier).getBytes(StandardCharsets.UTF_8);
   }

   /** Signs a nonce the other side sent: proves we hold the key for {@code me}. */
   String sign(String nonce, String me, String them) throws Exception {
      if (linked(nonce)) {
         throw new java.security.GeneralSecurityException("asks for the proof of a link");
      }

      Signature s = Signature.getInstance("Ed25519");
      s.initSign(this.secret);
      s.update(proofText(nonce, me, them));
      return Base64.getEncoder().encodeToString(s.sign());
   }

   static boolean verify(String publicKey, String signature, String nonce, String signer, String verifier) {
      try {
         PublicKey key = KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(publicKey)));
         Signature s = Signature.getInstance("Ed25519");
         s.initVerify(key);
         s.update(proofText(nonce, signer, verifier));
         return s.verify(Base64.getDecoder().decode(signature));
      } catch (Exception e) {
         return false;
      }
   }

   /** Signs any text of the phone's own (Air); the text has to say what it is for. */
   public String signText(String text) throws Exception {
      Signature s = Signature.getInstance("Ed25519");
      s.initSign(this.secret);
      s.update(text.getBytes(StandardCharsets.UTF_8));
      return Base64.getEncoder().encodeToString(s.sign());
   }

   public static boolean verifyText(String publicKey, String signature, String text) {
      try {
         Signature s = Signature.getInstance("Ed25519");
         s.initVerify(KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(publicKey))));
         s.update(text.getBytes(StandardCharsets.UTF_8));
         return s.verify(Base64.getDecoder().decode(signature));
      } catch (Exception e) {
         return false;
      }
   }

   /** 8 groups of 4 digits from both keys; the same on both phones, so the two players can compare it. */
   public static String safetyCode(String keyA, String keyB) {
      try {
         String first = keyA.compareTo(keyB) <= 0 ? keyA : keyB;
         String second = first == keyA ? keyB : keyA;
         byte[] h = MessageDigest.getInstance("SHA-256").digest((first + "|" + second).getBytes(StandardCharsets.UTF_8));
         StringBuilder sb = new StringBuilder();

         for (int i = 0; i < 8; i++) {
            int v = ((h[i * 2] & 0xFF) << 8 | h[i * 2 + 1] & 0xFF) % 10000;
            if (i > 0) {
               sb.append(i == 4 ? "\n" : " ");
            }

            sb.append(String.format("%04d", v));
         }

         return sb.toString();
      } catch (Exception e) {
         return "-";
      }
   }
}
