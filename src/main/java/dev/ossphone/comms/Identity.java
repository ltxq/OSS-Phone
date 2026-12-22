package dev.ossphone.comms;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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

/**
 * This player's Ed25519 key, made on first use and kept in identity.json. Each link is checked both ways: the other
 * side signs our random nonce (with both ids, so a proof can't be replayed elsewhere) and we check it against the key
 * we saved for that contact the first time (trust on first use, like SSH).
 */
public final class Identity {
   private static final SecureRandom RANDOM = new SecureRandom();
   private final PrivateKey secret;
   private final String publicKey;

   private Identity(PrivateKey secret, String publicKey) {
      this.secret = secret;
      this.publicKey = publicKey;
   }

   public static Identity load(Path file) throws Exception {
      if (Files.exists(file)) {
         JsonObject o = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
         byte[] priv = Base64.getDecoder().decode(o.get("private").getAsString());
         PrivateKey key = KeyFactory.getInstance("Ed25519").generatePrivate(new PKCS8EncodedKeySpec(priv));
         return new Identity(key, o.get("public").getAsString());
      }

      KeyPair pair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
      String pub = Base64.getEncoder().encodeToString(pair.getPublic().getEncoded());
      JsonObject o = new JsonObject();
      o.addProperty("public", pub);
      o.addProperty("private", Base64.getEncoder().encodeToString(pair.getPrivate().getEncoded()));
      Files.createDirectories(file.getParent());
      Files.writeString(file, o.toString());
      return new Identity(pair.getPrivate(), pub);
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

   /** What is signed to prove a key. The "pocketphone" tag is from the mod's old name; changing it would break calls with older versions. */
   private static byte[] proofText(String nonce, String signer, String verifier) {
      return ("pocketphone-proof|" + nonce + "|" + signer + "|" + verifier).getBytes(StandardCharsets.UTF_8);
   }

   /** Signs a nonce the other side sent: proves we hold the key for {@code me}. */
   String sign(String nonce, String me, String them) throws Exception {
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
