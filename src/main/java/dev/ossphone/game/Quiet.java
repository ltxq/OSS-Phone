package dev.ossphone.game;

import dev.ossphone.OssConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/** Do Not Disturb: always, or by itself while the player fights a boss or another player. */
public final class Quiet {
   public static final int OFF = 0;
   public static final int ON = 1;
   public static final int FIGHTS = 2;
   /** So long after the last blow (or the last sight of the boss) the fight is over. */
   private static final long AFTER_MS = 15_000L;
   /** An invitation to a game is of no use any more after this. */
   private static final long INVITE_MS = 60_000L;

   public record Note(String app, String title, String body, UUID with, long at) {
   }

   private static final List<Note> HELD = new ArrayList<>();
   private static volatile long fightAt;
   private static int ticks;

   private Quiet() {
   }

   /** Any thread. */
   public static boolean on() {
      int mode = OssConfig.get().quiet();
      return mode == ON || mode == FIGHTS && System.currentTimeMillis() - fightAt < AFTER_MS;
   }

   /** True if a call from this person should not ring. */
   public static boolean hushes(UUID caller) {
      return on() && !OssConfig.get().mayCall(caller);
   }

   /** True if this was put aside for later. */
   public static boolean holds(String app, String title, String body, UUID with) {
      if (!on()) {
         return false;
      }

      synchronized (HELD) {
         HELD.add(new Note(app, title, body, with, System.currentTimeMillis()));
         if (HELD.size() > 50) {
            HELD.remove(0);
         }
      }

      return true;
   }

   /** What was put aside, once it may be shown: each of a few, or one line about many. */
   public static List<Note> due() {
      synchronized (HELD) {
         if (HELD.isEmpty() || on()) {
            return List.of();
         }

         long now = System.currentTimeMillis();
         HELD.removeIf(n -> (n.app.equals("pool") || n.app.equals("chess") || n.app.equals("sports")) && now - n.at > INVITE_MS);
         List<Note> out = new ArrayList<>(HELD);
         HELD.clear();
         return out.size() <= 3 ? out : List.of(new Note(out.get(out.size() - 1).app, "While it was quiet", dev.ossphone.os.Lang.f("{} notifications", out.size()), null, now));
      }
   }

   /** Game thread, every tick. */
   public static void tick(Minecraft mc) {
      if (mc.level == null || mc.player == null || OssConfig.get().quiet() != FIGHTS) {
         return;
      }

      // A blow is a short click: looked at every tick. Bosses need no such hurry.
      if (duel(mc) || ++ticks % 10 == 0 && boss(mc)) {
         fightAt = System.currentTimeMillis();
      }
   }

   private static boolean duel(Minecraft mc) {
      var hurt = mc.player.getLastDamageSource();
      return hurt != null && hurt.getEntity() instanceof Player other && other != mc.player || mc.options.keyAttack.isDown() && mc.crosshairPickEntity instanceof Player;
   }

   private static boolean boss(Minecraft mc) {
      for (Entity e : mc.level.entitiesForRendering()) {
         double near = switch (BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath()) {
            case "ender_dragon" -> 200.0;
            case "wither" -> 80.0;
            case "warden" -> 40.0;
            case "elder_guardian" -> 30.0;
            default -> 0.0;
         };
         if (near > 0.0 && e.isAlive() && e.distanceToSqr(mc.player) < near * near) {
            return true;
         }
      }

      return false;
   }
}
