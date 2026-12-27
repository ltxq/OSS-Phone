package dev.ossphone.game;

import com.google.gson.JsonObject;
import dev.ossphone.OssPhone;
import dev.ossphone.comms.AccountProof;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
//? if >=26.4 {
/*import net.minecraft.util.crypto.SigningCryptoUtils;
*///?} else {
import net.minecraft.util.Crypt;
//?}
import net.minecraft.util.SignatureValidator;
import net.minecraft.world.entity.player.ProfileKeyPair;
import net.minecraft.world.entity.player.ProfilePublicKey;

/** {@link AccountProof} with the game's own certificate (the one that signs chat). */
public final class MojangAccount implements AccountProof {
   @Override
   public void mine(UUID me, String identityKey, Consumer<JsonObject> done) {
      Minecraft.getInstance().getProfileKeyPairManager().prepareKeyPair().whenComplete((pair, error) -> {
         JsonObject proof = null;
         try {
            if (error == null && pair.isPresent()) {
               proof = make(pair.get(), me, identityKey);
            }
         } catch (Exception e) {
            OssPhone.LOGGER.warn("OSS Phone: could not prove the account", e);
         }

         done.accept(proof);
      });
   }

   static JsonObject make(ProfileKeyPair pair, UUID me, String identityKey) throws Exception {
      ProfilePublicKey.Data data = pair.publicKey().data();
      return make(pair.privateKey(), data, me, identityKey);
   }

   public static JsonObject make(PrivateKey secret, ProfilePublicKey.Data data, UUID me, String identityKey) throws Exception {
      Signature s = Signature.getInstance("SHA256withRSA");
      s.initSign(secret);
      s.update(AccountProof.text(me, identityKey));
      Base64.Encoder b64 = Base64.getEncoder();
      JsonObject o = new JsonObject();
      o.addProperty("until", data.expiresAt().toEpochMilli());
      o.addProperty("key", b64.encodeToString(data.key().getEncoded()));
      o.addProperty("cert", b64.encodeToString(data.keySignature()));
      o.addProperty("sig", b64.encodeToString(s.sign()));
      return o;
   }

   @Override
   public boolean check(JsonObject proof, UUID id, String identityKey) {
      return check(Minecraft.getInstance().services().profileKeySignatureValidator(), proof, id, identityKey);
   }

   public static boolean check(SignatureValidator mojang, JsonObject proof, UUID id, String identityKey) {
      if (mojang == null || proof == null) {
         return false;
      }

      try {
         Base64.Decoder b64 = Base64.getDecoder();
         //? if >=26.4 {
         /*PublicKey key = SigningCryptoUtils.byteToPublicKey(b64.decode(proof.get("key").getAsString()));
         *///?} else {
         PublicKey key = Crypt.byteToPublicKey(b64.decode(proof.get("key").getAsString()));
         //?}
         ProfilePublicKey.Data data = new ProfilePublicKey.Data(Instant.ofEpochMilli(proof.get("until").getAsLong()), key, b64.decode(proof.get("cert").getAsString()));
         if (data.hasExpired(ProfilePublicKey.EXPIRY_GRACE_PERIOD)) {
            return false;
         }

         // Throws unless Mojang signed this key for this very account.
         ProfilePublicKey.createValidated(mojang, id, data);
         Signature s = Signature.getInstance("SHA256withRSA");
         s.initVerify(key);
         s.update(AccountProof.text(id, identityKey));
         return s.verify(b64.decode(proof.get("sig").getAsString()));
      } catch (Exception e) {
         return false;
      }
   }
}
