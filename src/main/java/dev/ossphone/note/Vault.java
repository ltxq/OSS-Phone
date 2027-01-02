package dev.ossphone.note;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * One password for all locked notes. They are really sealed with it (AES-GCM, the key made by PBKDF2), not only hidden:
 * whoever does not know it cannot read them in the file either, and nobody can bring them back once it is forgotten.
 */
final class Vault {
   private static final int ROUNDS = 210_000;
   private static final byte[] MAGIC = {'o', 's', 'n', '1'};
   private static final SecureRandom RANDOM = new SecureRandom();

   private Vault() {
   }

   static String salt() {
      byte[] b = new byte[16];
      RANDOM.nextBytes(b);
      return Base64.getEncoder().encodeToString(b);
   }

   /** Takes a moment, as it should. */
   static SecretKey key(String password, String salt) throws GeneralSecurityException {
      PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), Base64.getDecoder().decode(salt), ROUNDS, 128);
      try {
         return new SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded(), "AES");
      } finally {
         spec.clearPassword();
      }
   }

   static byte[] seal(SecretKey key, byte[] data) throws GeneralSecurityException {
      byte[] iv = new byte[12];
      RANDOM.nextBytes(iv);
      Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
      c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, iv));
      byte[] sealed = c.doFinal(data);
      byte[] out = Arrays.copyOf(MAGIC, MAGIC.length + iv.length + sealed.length);
      System.arraycopy(iv, 0, out, MAGIC.length, iv.length);
      System.arraycopy(sealed, 0, out, MAGIC.length + iv.length, sealed.length);
      return out;
   }

   static boolean sealed(byte[] data) {
      return data.length > 32 && Arrays.equals(data, 0, MAGIC.length, MAGIC, 0, MAGIC.length);
   }

   /** Fails if the key is another one or a single bit was changed. */
   static byte[] open(SecretKey key, byte[] sealed) throws GeneralSecurityException {
      if (!sealed(sealed)) {
         throw new GeneralSecurityException("not sealed");
      }

      Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
      c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, sealed, MAGIC.length, 12));
      return c.doFinal(sealed, MAGIC.length + 12, sealed.length - MAGIC.length - 12);
   }

   static String seal(SecretKey key, String text) throws GeneralSecurityException {
      return Base64.getEncoder().encodeToString(seal(key, text.getBytes(StandardCharsets.UTF_8)));
   }

   static String open(SecretKey key, String sealed) throws GeneralSecurityException {
      try {
         return new String(open(key, Base64.getDecoder().decode(sealed)), StandardCharsets.UTF_8);
      } catch (IllegalArgumentException e) {
         throw new GeneralSecurityException("not sealed", e);
      }
   }
}
