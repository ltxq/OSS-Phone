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
            near.add(new Air.Near(p.getUUID(), p.getGameProfile().name(), Math.sqrt(p.distanceToSqr(mc.player))));
         }
      }

      return new Air.Scene(MapRecorder.room(mc.level), mc.player.getUUID(), PhoneRenderer.state().held(), PhoneRenderer.inHand(), near, dev.ossphone.headphones.Headphones.told(), server(mc), MapRecorder.spawn(mc.level));
   }

   /**
    * As the player wrote it, and the number behind it, for those who came by another name. None in a world of one's own or in
    * the home network, where others come by another one.
    */
   private static List<String> server(Minecraft mc) {
      net.minecraft.client.multiplayer.ServerData server = mc.getSingleplayerServer() != null ? null : mc.getCurrentServer();
      if (server != null && (server.isLan() || server.isRealm())) {
         return List.of();
      }

      java.util.LinkedHashSet<String> all = new java.util.LinkedHashSet<>();
      if (server != null && server.ip != null && !server.ip.isBlank()) {
         all.add(address(server.ip));
      }

      if (mc.getSingleplayerServer() == null && mc.getConnection().getConnection().getRemoteAddress() instanceof java.net.InetSocketAddress at
         && at.getAddress() != null && !at.getAddress().isLoopbackAddress() && !at.getAddress().isSiteLocalAddress()) {
         all.add(address(at.getAddress().getHostAddress() + ":" + at.getPort()));
      }

      return new ArrayList<>(all);
   }

   static String address(String ip) {
      String s = ip.trim().toLowerCase(java.util.Locale.ROOT);
      if (s.endsWith(":25565")) {
         s = s.substring(0, s.length() - 6);
      }

      return s.endsWith(".") ? s.substring(0, s.length() - 1) : s;
   }
}
