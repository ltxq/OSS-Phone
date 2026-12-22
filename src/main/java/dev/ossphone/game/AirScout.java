package dev.ossphone.game;

import dev.ossphone.OssConfig;
import dev.ossphone.air.Air;
import dev.ossphone.render.PhoneRenderer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;

/** The players this game sees within reach of Air. */
public final class AirScout {
   private static final int MOST = 60;

   private AirScout() {
   }

   /** Null outside a world, without the app, or while this player is invisible or watching: then nobody finds them. */
   public static Air.Scene look(Minecraft mc) {
      if (mc.level == null || mc.player == null || mc.getConnection() == null || !OssConfig.get().installed("air")
         || mc.player.isInvisible() || mc.player.isSpectator()) {
         return null;
      }

      List<Air.Near> near = new ArrayList<>();
      for (AbstractClientPlayer p : mc.level.players()) {
         // Real players only (they are in the player list), and none who are hiding.
         if (p != mc.player && near.size() < MOST && !p.isInvisible() && !p.isSpectator() && p.distanceToSqr(mc.player) <= (double)Air.RANGE * Air.RANGE
            && mc.getConnection().getPlayerInfo(p.getUUID()) != null) {
            near.add(new Air.Near(p.getUUID(), p.getGameProfile().name()));
         }
      }

      return new Air.Scene(Long.toHexString(MapRecorder.fingerprint(mc.level)), mc.player.getUUID(), PhoneRenderer.state().held(), PhoneRenderer.inHand(), near);
   }
}
