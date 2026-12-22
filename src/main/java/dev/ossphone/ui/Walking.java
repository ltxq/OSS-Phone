package dev.ossphone.ui;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.input.KeyEvent;

/** Keys that move the player keep doing so while the phone is used: they go to the game, never to the phone. */
final class Walking {
   private final KeyMapping[] keys;
   private final Set<InputConstants.Key> held = new HashSet<>();

   Walking(KeyMapping... keys) {
      this.keys = keys;
   }

   /** True if the key is one that moves the player. */
   boolean press(KeyEvent event) {
      for (KeyMapping k : this.keys) {
         if (k.matches(event)) {
            InputConstants.Key key = InputConstants.getKey(event);
            // Held keys repeat, and sneaking may be set to switch on and off with each press.
            if (this.held.add(key)) {
               KeyMapping.set(key, true);
            }

            return true;
         }
      }

      return false;
   }

   boolean release(KeyEvent event) {
      InputConstants.Key key = InputConstants.getKey(event);
      if (this.held.remove(key)) {
         KeyMapping.set(key, false);
         return true;
      }

      return false;
   }

   /** Lets go of everything: the phone closes, or the keys are needed for typing. */
   void stop() {
      for (InputConstants.Key key : this.held) {
         KeyMapping.set(key, false);
      }

      this.held.clear();
   }
}
