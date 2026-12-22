package dev.ossphone.comms;

import com.google.gson.JsonObject;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Proof that a phone belongs to the real owner of a Minecraft account. The game gives every signed-in player a key pair
 * whose public half Mojang signs together with the account's UUID (it is what signs chat). The phone signs its own
 * identity key with it, so anyone can check, without a server of ours, that the two belong together. A cracked game has
 * no such key and can't make one.
 */
public interface AccountProof {
   /** The proof for this player's phone, or null when there is none (a cracked game, or Mojang can't be reached). Any thread. */
   void mine(UUID me, String identityKey, Consumer<JsonObject> done);

   /** True if the proof is genuine and says that account {@code id} uses the phone with {@code identityKey}. */
   boolean check(JsonObject proof, UUID id, String identityKey);

   /** What the account's key signs. */
   static byte[] text(UUID id, String identityKey) {
      return ("ossphone-account|" + id + "|" + identityKey).getBytes(StandardCharsets.UTF_8);
   }

   /** UUIDs made from the name alone: what cracked games and servers without account checks use. Anyone can take the name. */
   static boolean offline(UUID id) {
      return id.version() == 3;
   }
}
