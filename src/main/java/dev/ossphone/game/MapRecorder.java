package dev.ossphone.game;

import dev.ossphone.OssConfig;
import dev.ossphone.maps.Atlas;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.storage.LevelResource;

/** Writes the ground the game has loaded into the {@link Atlas} while the player walks, a chunk or two per tick. */
final class MapRecorder {
   private static final int RADIUS = 20;
   private static final int ROOFED_RADIUS = 4;
   private static final int LOOK = 48;
   private static final long BUDGET_NANOS = 400_000L;
   private static final int[][] SPIRAL = spiral();
   final Atlas atlas;
   private ClientLevel level;
   private final Map<Long, Integer> seen = new HashMap<>();
   private int ticks;
   private int cursor;
   private int atX;
   private int atZ;
   private volatile String world;

   MapRecorder(Atlas atlas) {
      this.atlas = atlas;
   }

   /** Every chunk around the player, nearest first. */
   private static int[][] spiral() {
      List<int[]> all = new ArrayList<>();
      for (int z = -RADIUS; z <= RADIUS; z++) {
         for (int x = -RADIUS; x <= RADIUS; x++) {
            if (x * x + z * z <= RADIUS * RADIUS) {
               all.add(new int[]{x, z});
            }
         }
      }

      all.sort(java.util.Comparator.comparingInt(o -> o[0] * o[0] + o[1] * o[1]));
      return all.toArray(new int[0][]);
   }

   /** The world the player is in: a name for its folder, or null outside a world. */
   String world() {
      return this.world;
   }

   void forget() {
      this.atlas.forget();
      this.seen.clear();
      this.cursor = 0;
   }

   void tick(Minecraft mc) {
      if (mc.level != this.level) {
         this.level = mc.level;
         this.seen.clear();
         this.cursor = 0;
         this.world = this.level == null ? null : worldName(mc, this.level);
         this.atlas.open(this.world, this.level == null ? null : this.level.dimension().identifier().toString());
      }

      if (this.level == null || mc.player == null || !OssConfig.get().installed("maps")) {
         return;
      }

      this.ticks++;
      this.atlas.tick();
      int px = mc.player.getBlockX() >> 4;
      int pz = mc.player.getBlockZ() >> 4;
      if (px != this.atX || pz != this.atZ) {
         this.atX = px;
         this.atZ = pz;
         this.cursor = 0;
         if (this.seen.size() > 30_000) {
            this.seen.clear();
         }
      }

      Ground ground = new Ground(this.level, mc.player.getBlockY());
      int radius = this.level.dimensionType().hasCeiling() ? ROOFED_RADIUS : RADIUS;
      long began = System.nanoTime();
      for (int i = 0; i < LOOK && System.nanoTime() - began < BUDGET_NANOS; i++) {
         int[] o = SPIRAL[this.cursor];
         int far = o[0] * o[0] + o[1] * o[1];
         this.cursor = far > radius * radius ? 0 : (this.cursor + 1) % SPIRAL.length;
         if (far > radius * radius) {
            continue;
         }

         long key = (long)(px + o[0]) << 32 | pz + o[1] & 0xFFFFFFFFL;
         Integer last = this.seen.get(key);
         // Close by the player builds and digs; further away little changes.
         if (last == null || this.ticks - last > (far <= 4 ? 100 : (far <= 36 ? 600 : 2400))) {
            byte[] colors = ground.chunk(px + o[0], pz + o[1]);
            if (colors != null) {
               this.atlas.put(px + o[0], pz + o[1], colors);
               this.seen.put(key, this.ticks);
            }
         }
      }
   }

   private static String worldName(Minecraft mc, ClientLevel level) {
      // The seed's fingerprint keeps apart the worlds behind one address, and a new world with an old one's name.
      String seed = Long.toHexString(fingerprint(level));
      IntegratedServer own = mc.getSingleplayerServer();
      if (own != null) {
         return "local " + own.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().getFileName() + " " + seed;
      }

      ServerData server = mc.getCurrentServer();
      return (server == null ? "server" : (server.isLan() ? "lan" : (server.isRealm() ? "realm" : server.ip))) + " " + seed;
   }

   //? if >=26.4 {
   /*/^*
    * The hashed seed, for the player's own worlds. A server does not tell it any more: then 0, and the maps of two worlds behind one
    * address are one.
    ^/
   static long fingerprint(ClientLevel level) {
      IntegratedServer own = Minecraft.getInstance().getSingleplayerServer();
      return own == null ? 0L : BiomeManager.obfuscateSeed(own.overworld().getSeed());
   }
   *///?} else {
   /** The hashed seed every client in a world is given (it is the only number a BiomeManager holds); 0 if it can't be read. */
   static long fingerprint(ClientLevel level) {
      try {
         for (Field f : BiomeManager.class.getDeclaredFields()) {
            if (f.getType() == long.class && !Modifier.isStatic(f.getModifiers())) {
               f.setAccessible(true);
               return f.getLong(level.getBiomeManager());
            }
         }
      } catch (ReflectiveOperationException | RuntimeException e) {
         dev.ossphone.OssPhone.LOGGER.warn("OSS Phone: could not tell worlds apart", e);
      }

      return 0L;
   }
   //?}

   /** The same for everybody in this world, for finding each other; other worlds mostly have another. */
   static String room(ClientLevel level) {
      //? if >=26.4 {
      /*// The seed is not told any more: where the world's spawn is.
      return "spawn " + level.getRespawnData().dimension().identifier() + " " + level.getRespawnData().pos().asLong();
      *///?} else {
      return Long.toHexString(fingerprint(level));
      //?}
   }

   /** What {@link #room} is in the version that is not told the seed, for finding each other from one version to another. */
   static String spawn(ClientLevel level) {
      //? if >=26.4 {
      /*return "";
      *///?} else if >=1.21.9 {
      return "spawn " + level.getRespawnData().dimension().identifier() + " " + level.getRespawnData().pos().asLong();
      //?} else {
      /*return "spawn minecraft:overworld " + level.getLevelData().getSpawnPos().asLong();
      *///?}
   }
}
