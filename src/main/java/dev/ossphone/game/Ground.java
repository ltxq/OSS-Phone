package dev.ossphone.game;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SlimeBlock;
import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.TallGrassBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;

/**
 * Reads the ground from above, one column at a time: with the colors of a held map, but grass, leaves and water as their biome
 * has them, which a held map does not know.
 */
final class Ground {
   /** Open sky below, or nothing with a color: drawn black. Differs from 0, which is "not seen yet". */
   private static final int VOID = 0xFF000000;
   /** How dark the leaves are against their bare tint, in parts of 256: a tree has shade in it. */
   private static final int LEAVES = 175;
   private static final int GRASS = 242;
   private static final int SPRUCE = 0x619961;
   private static final int BIRCH = 0x80A755;
   private final ClientLevel level;
   private final int feet;
   private final boolean roofed;
   private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
   private LevelChunk chunk;
   private int chunkX = Integer.MIN_VALUE;
   private int chunkZ;
   /** Height of the column read last; MIN_VALUE when it is not loaded. */
   int height;

   Ground(ClientLevel level, int feet) {
      this.level = level;
      this.feet = feet;
      this.roofed = level.dimensionType().hasCeiling();
   }

   /** What the numbers of a held map mean: older files have them. */
   static int[] palette() {
      int[] p = new int[256];
      for (int i = 0; i < p.length; i++) {
         p[i] = i == 0 ? 0 : (i < 4 ? 0xFF000000 : 0xFF000000 | MapColor.getColorFromPackedId(i));
      }

      return p;
   }

   /** Null while the server has not sent it (the level itself says yes to every chunk). */
   static LevelChunk loaded(ClientLevel level, int cx, int cz) {
      return level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
   }

   /** The color at a column, shaded against the height of its north neighbour; 0 if it is not loaded. */
   int color(int x, int z, int north) {
      if (x >> 4 != this.chunkX || z >> 4 != this.chunkZ) {
         this.chunkX = x >> 4;
         this.chunkZ = z >> 4;
         this.chunk = loaded(this.level, this.chunkX, this.chunkZ);
      }

      if (this.chunk == null) {
         this.height = Integer.MIN_VALUE;
         return 0;
      }

      int bottom = this.level.getMinY();
      boolean wall = false;
      int y;
      if (this.roofed) {
         // Under a roof (the Nether) the map shows the floor around the player, not the roof.
         y = this.feet + 2;
         if (this.air(x, y, z)) {
            int stop = Math.max(bottom, y - 80);
            while (y > stop && this.air(x, y, z)) {
               y--;
            }
         } else {
            int stop = y + 20;
            int up = y;
            while (up < stop && !this.air(x, up, z)) {
               up++;
            }

            wall = up == stop;
            y = wall ? y : up - 1;
         }
      } else {
         y = this.chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15);
      }

      MapColor color = MapColor.NONE;
      // Glass and the like have no color of their own: what is below shows.
      while (y >= bottom && (color = this.mapColor(x, y, z)) == MapColor.NONE) {
         y--;
      }

      this.height = y;
      if (color == MapColor.NONE) {
         return VOID;
      }

      MapColor.Brightness shade;
      if (color == MapColor.WATER) {
         // Deeper water is darker, as on paper maps.
         int depth = 0;
         while (depth < 12 && this.mapColor(x, y - depth - 1, z) == MapColor.WATER) {
            depth++;
         }

         shade = depth > 7 ? MapColor.Brightness.LOW : (depth > 2 ? MapColor.Brightness.NORMAL : MapColor.Brightness.HIGH);
      } else if (wall) {
         shade = MapColor.Brightness.LOWEST;
      } else if (north == Integer.MIN_VALUE || north == y) {
         shade = MapColor.Brightness.NORMAL;
      } else {
         shade = y > north ? MapColor.Brightness.HIGH : MapColor.Brightness.LOW;
      }

      return shaded(this.tinted(color, x, y, z), shade.modifier);
   }

   private static int shaded(int rgb, int by) {
      return 0xFF000000 | (rgb >> 16 & 255) * by / 255 << 16 | (rgb >> 8 & 255) * by / 255 << 8 | (rgb & 255) * by / 255;
   }

   /** The color of what lies there, in the tint of its biome if it has one. */
   private int tinted(MapColor color, int x, int y, int z) {
      if (color != MapColor.GRASS && color != MapColor.PLANT && color != MapColor.WATER) {
         return color.col;
      }

      BlockState state = this.chunk.getBlockState(this.pos.set(x, y, z));
      Block block = state.getBlock();
      if (color == MapColor.WATER) {
         return this.biome().getWaterColor();
      }

      if (color == MapColor.GRASS ? !(block instanceof SlimeBlock) : block instanceof TallGrassBlock || block instanceof DoublePlantBlock || block instanceof SugarCaneBlock) {
         return shaded(this.biome().getGrassColor(x, z), GRASS);
      }

      if (block instanceof LeavesBlock || block instanceof VineBlock) {
         // These two are the same everywhere.
         int tint = block == Blocks.SPRUCE_LEAVES ? SPRUCE : block == Blocks.BIRCH_LEAVES ? BIRCH : block == Blocks.AZALEA_LEAVES || block == Blocks.FLOWERING_AZALEA_LEAVES ? 0 : this.biome().getFoliageColor();
         return tint == 0 ? color.col : shaded(tint, LEAVES);
      }

      return color.col;
   }

   private Biome biome() {
      return this.level.getBiome(this.pos).value();
   }

   private boolean air(int x, int y, int z) {
      return this.chunk.getBlockState(this.pos.set(x, y, z)).isAir();
   }

   private MapColor mapColor(int x, int y, int z) {
      BlockState state = this.chunk.getBlockState(this.pos.set(x, y, z));
      return state.getMapColor(this.level, this.pos);
   }

   /** All 256 columns of a chunk, row by row, or null if it is not loaded. */
   int[] chunk(int cx, int cz) {
      if (loaded(this.level, cx, cz) == null) {
         return null;
      }

      int[] out = new int[256];
      for (int c = 0; c < 16; c++) {
         int x = (cx << 4) + c;
         this.color(x, (cz << 4) - 1, Integer.MIN_VALUE);
         int north = this.height;
         // One column at a time from north to south crosses into the neighbour only once.
         for (int r = 0; r < 16; r++) {
            out[r * 16 + c] = this.color(x, (cz << 4) + r, north);
            north = this.height;
         }
      }

      return out;
   }
}
