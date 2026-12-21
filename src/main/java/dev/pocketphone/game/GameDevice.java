package dev.pocketphone.game;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import dev.pocketphone.PocketPhone;
import dev.pocketphone.os.Device;
import dev.pocketphone.render.PhoneRenderer;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.function.Consumer;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;

import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;

/** The phone's view of the running game: weather, the ground for Maps, and the camera. */
public final class GameDevice implements Device {
   private static final DateTimeFormatter FILE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH.mm.ss", Locale.ENGLISH);
   private volatile BufferedImage view;
   private long viewRequested;
   private volatile boolean viewPending;
   // Photo: hide the phone and HUD, wait for clean frames, then grab.
   private int photoStage;
   private boolean hudWasHidden;
   private float photoZoom;
   private Consumer<Path> photoDone;

   private static Minecraft mc() {
      return Minecraft.getInstance();
   }

   private volatile World world = new World("Clear", 20, "Nowhere", "Menu", 6000L, 0L, 0, 0, 0, 0.0F, "Player");

   /** The phone draws on its own thread, so world facts are read on the game thread (each tick) and kept here. */
   @Override
   public World world() {
      return this.world;
   }

   private World readWorld() {
      Minecraft mc = mc();
      ClientLevel level = mc.level;
      String player = mc.getUser().getName();
      if (level == null || mc.player == null) {
         return new World("Clear", 20, "Nowhere", "Menu", 6000L, 0L, 0, 0, 0, 0.0F, player);
      } else {
         BlockPos pos = mc.player.blockPosition();
         net.minecraft.core.Holder<Biome> holder = level.getBiome(pos);
         Biome biome = holder.value();
         String condition = "Clear";
         if (level.isRaining() && biome.hasPrecipitation()) {
            condition = level.isThundering() ? "Thunder" : (biome.coldEnoughToSnow(pos, level.getSeaLevel()) ? "Snow" : "Rain");
         }

         long time = level.getOverworldClockTime();
         long ticks = Math.floorMod(time, 24000L);
         boolean night = ticks >= 12800L && ticks < 23200L;
         int temp = Math.round(Math.max(-20.0F, Math.min(42.0F, -12.0F + biome.getBaseTemperature() * 30.0F)));
         temp += night ? -4 : 0;
         temp += condition.equals("Clear") ? 0 : -3;
         return new World(
            condition, temp, prettyName(holder.getRegisteredName()), prettyName(level.dimension().identifier().toString()), ticks, time / 24000L,
            pos.getX(), pos.getY(), pos.getZ(), mc.player.getYRot(), player
         );
      }
   }

   /** "minecraft:dark_forest" to "Dark Forest", "the_nether" to "Nether". */
   private static String prettyName(String id) {
      String path = id.substring(id.indexOf(':') + 1).replace("the_", "");
      StringBuilder b = new StringBuilder();

      for (String word : path.split("_")) {
         if (!word.isEmpty()) {
            if (!b.isEmpty()) {
               b.append(' ');
            }

            b.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
         }
      }

      return b.toString();
   }

   @Override
   public int[] map(int cx, int cz, int cols, int rows, int scale) {
      int[] out = new int[cols * rows];

      try {
         return this.readMap(out, cx, cz, cols, rows, scale);
      } catch (RuntimeException var8) {
         // Chunks can change while the map is read from the phone's thread; try again next refresh.
         return out;
      }
   }

   private int[] readMap(int[] out, int cx, int cz, int cols, int rows, int scale) {
      ClientLevel level = mc().level;
      if (level == null) {
         return out;
      } else {
         BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
         int[] heights = new int[cols];

         for (int r = -1; r < rows; r++) {
            int z = cz + (r - rows / 2) * scale;

            for (int c = 0; c < cols; c++) {
               int x = cx + (c - cols / 2) * scale;
               if (!level.hasChunk(x >> 4, z >> 4)) {
                  heights[c] = Integer.MIN_VALUE;
                  if (r >= 0) {
                     out[r * cols + c] = 0;
                  }
               } else {
                  int h = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
                  int north = heights[c];
                  heights[c] = h;
                  if (r >= 0) {
                     out[r * cols + c] = color(level, pos, x, h, z, north);
                  }
               }
            }
         }

         return out;
      }
   }

   private static int color(ClientLevel level, BlockPos.MutableBlockPos pos, int x, int h, int z, int north) {
      int y = h - 1;
      pos.set(x, y, z);
      BlockState state = level.getBlockState(pos);
      MapColor color = state.getMapColor(level, pos);
      if (color == MapColor.WATER) {
         // Deeper water is darker, as on paper maps.
         int depth = 0;

         while (depth < 12 && level.getBlockState(pos.set(x, y - depth - 1, z)).getMapColor(level, pos) == MapColor.WATER) {
            depth++;
         }

         MapColor.Brightness b = depth > 7 ? MapColor.Brightness.LOW : (depth > 2 ? MapColor.Brightness.NORMAL : MapColor.Brightness.HIGH);
         return color.calculateARGBColor(b) | 0xFF000000;
      } else if (color == MapColor.NONE) {
         return 0xFF000000;
      } else {
         MapColor.Brightness b = north == Integer.MIN_VALUE || north == h ? MapColor.Brightness.NORMAL : (h > north ? MapColor.Brightness.HIGH : MapColor.Brightness.LOW);
         return color.calculateARGBColor(b) | 0xFF000000;
      }
   }

   private volatile boolean viewWanted;

   public GameDevice() {
      PhoneRenderer.setBeforePhone(this::capturePreview);
   }

   @Override
   public BufferedImage viewfinder() {
      this.viewWanted = true;
      return this.view;
   }

   /** Render thread, before the phone is drawn, so the picture has the world but not the phone. */
   private void capturePreview() {
      long now = System.currentTimeMillis();
      // A copy that never came back (should not happen) must not stop the preview for good.
      if (this.viewPending && now - this.viewRequested > 1500L) {
         this.viewPending = false;
      }

      if (this.viewWanted && !this.viewPending && this.photoStage == 0 && now - this.viewRequested > 80L) {
         this.viewWanted = false;
         this.viewRequested = now;
         this.viewPending = true;
         RenderTarget target = mc().gameRenderer.mainRenderTarget();

         try {
            Screenshot.takeScreenshot(target, image -> {
               int w = image.getWidth();
               int h = image.getHeight();
               int[] px;

               try (image) {
                  px = image.getPixels();
               }

               // Shrink off the render thread: about 360 pixels tall is plenty for the viewfinder.
               Thread.ofVirtual().start(() -> {
                  try {
                     BufferedImage all = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
                     all.setRGB(0, 0, w, h, px, 0, w);
                     int th = Math.min(h, 360);
                     int tw = Math.max(1, Math.round((float)w * th / h));
                     BufferedImage small = new BufferedImage(tw, th, BufferedImage.TYPE_INT_RGB);
                     Graphics2D g = small.createGraphics();
                     g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                     g.drawImage(all, 0, 0, tw, th, null);
                     g.dispose();
                     this.view = small;
                  } finally {
                     this.viewPending = false;
                  }
               });
            });
         } catch (RuntimeException var6) {
            if (!this.viewErrorLogged) {
               this.viewErrorLogged = true;
               PocketPhone.LOGGER.warn("Camera preview capture failed", var6);
            }

            this.viewPending = false;
         }
      }
   }

   private boolean viewErrorLogged;

   private static BufferedImage toImage(NativeImage image, float zoom, boolean crop) {
      try (image) {
         int w = image.getWidth();
         int h = image.getHeight();
         int[] px = image.getPixels();
         BufferedImage all = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
         all.setRGB(0, 0, w, h, px, 0, w);
         if (!crop) {
            return all;
         } else {
            float sw = w / zoom;
            float sh = h / zoom;
            float aspect = photoAspect;
            if (sw / sh > aspect) {
               sw = sh * aspect;
            } else {
               sh = sw / aspect;
            }

            int ch = Math.round(sh);
            int cw = Math.round(sw);
            BufferedImage out = new BufferedImage(cw, ch, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = out.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            int sx = (w - cw) / 2;
            int sy = (h - ch) / 2;
            g.drawImage(all, 0, 0, cw, ch, sx, sy, sx + cw, sy + ch, null);
            g.dispose();
            return out;
         }
      }
   }

   private static volatile float photoAspect = 0.75F;

   @Override
   public void photoAspect(float aspect) {
      photoAspect = aspect;
   }

   @Override
   public void takePhoto(float zoom, Consumer<Path> done) {
      Minecraft mc = mc();
      if (this.photoStage != 0 || mc.level == null) {
         done.accept(null);
      } else {
         this.photoZoom = zoom;
         this.photoDone = done;
         this.hudWasHidden = mc.gui.hud.isHidden();
         if (!this.hudWasHidden) {
            mc.gui.hud.toggle();
         }

         PhoneRenderer.setPhotoMode(true);
         this.photoStage = 1;
      }
   }

   /** Client tick: moves a photo along. */
   private volatile long selfieRequested;
   private net.minecraft.client.CameraType cameraBeforeSelfie;

   @Override
   public void requestSelfie() {
      this.selfieRequested = System.currentTimeMillis();
   }

   @Override
   public boolean selfieActive() {
      return this.cameraBeforeSelfie != null;
   }

   @Override
   public void pickImage(Consumer<Path> done) {
      Minecraft mc = Minecraft.getInstance();
      // SDL's own file dialog (the game's window library); asked from the main thread, answered on any thread.
      mc.execute(() -> {
         try {
            java.nio.ByteBuffer name = org.lwjgl.system.MemoryUtil.memUTF8("Images");
            java.nio.ByteBuffer pattern = org.lwjgl.system.MemoryUtil.memUTF8("png;jpg;jpeg;bmp;gif");
            org.lwjgl.sdl.SDL_DialogFileFilter.Buffer filters = org.lwjgl.sdl.SDL_DialogFileFilter.calloc(1);
            filters.get(0).name(name).pattern(pattern);
            org.lwjgl.sdl.SDL_DialogFileCallback[] callback = new org.lwjgl.sdl.SDL_DialogFileCallback[1];
            callback[0] = org.lwjgl.sdl.SDL_DialogFileCallback.create((userdata, list, filter) -> {
               Path chosen = null;
               if (list != 0L) {
                  long first = org.lwjgl.system.MemoryUtil.memGetAddress(list);
                  if (first != 0L) {
                     chosen = Path.of(org.lwjgl.system.MemoryUtil.memUTF8(first));
                  }
               }

               mc.execute(() -> {
                  callback[0].free();
                  filters.free();
                  org.lwjgl.system.MemoryUtil.memFree(name);
                  org.lwjgl.system.MemoryUtil.memFree(pattern);
               });
               if (chosen != null) {
                  Path file = chosen;
                  Thread.ofVirtual().start(() -> done.accept(file));
               }
            });
            org.lwjgl.sdl.SDLDialog.SDL_ShowOpenFileDialog(callback[0], 0L, mc.getWindow().handle(), filters, (CharSequence)null, false);
         } catch (Throwable t) {
            PocketPhone.LOGGER.warn("Pocket Phone: could not open the file picker", t);
         }
      });
   }

   @Override
   public void look(double dx, double dy) {
      Minecraft mc = mc();
      if (mc.player != null) {
         // Same curve as the game's mouse look.
         double s = mc.options.sensitivity().get() * 0.6 + 0.2;
         double f = s * s * s * 8.0;
         double sign = this.selfieActive() ? -1.0 : 1.0;
         mc.player.turn(dx * f * sign, dy * f * (mc.options.invertMouseY().get() ? -1.0 : 1.0));
      }
   }

   /** Front view while the camera app asks for it and the phone is up; back to the old view after. */
   private void updateSelfie(Minecraft mc) {
      boolean want = System.currentTimeMillis() - this.selfieRequested < 400L && PhoneRenderer.state().held() && mc.player != null;
      if (want && this.cameraBeforeSelfie == null) {
         this.cameraBeforeSelfie = mc.options.getCameraType();
         mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
      } else if (!want && this.cameraBeforeSelfie != null) {
         mc.options.setCameraType(this.cameraBeforeSelfie);
         this.cameraBeforeSelfie = null;
      }

      PhoneRenderer.setSelfie(this.cameraBeforeSelfie != null);
   }

   public void tick(Minecraft mc) {
      this.updateSelfie(mc);
      try {
         this.world = this.readWorld();
      } catch (RuntimeException var3) {
      }

      if (this.photoStage == 1) {
         this.photoStage = 2;
      } else if (this.photoStage == 2) {
         this.photoStage = 0;
         Consumer<Path> done = this.photoDone;
         float zoom = this.photoZoom;
         Path dir = this.photoDir();

         try {
            Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> {
               BufferedImage photo = toImage(image, zoom, true);
               Thread saver = new Thread(() -> {
                  Path file = null;

                  try {
                     Files.createDirectories(dir);
                     file = dir.resolve("pocketphone_" + LocalDateTime.now().format(FILE_TIME) + ".png");
                     ImageIO.write(photo, "png", file.toFile());
                  } catch (Exception var6) {
                     PocketPhone.LOGGER.warn("Could not save photo", var6);
                     file = null;
                  }

                  Path saved = file;
                  mc.execute(() -> {
                     synchronized (PhoneRenderer.os()) {
                        done.accept(saved);
                     }
                  });
               }, "pocketphone-photo");
               saver.setDaemon(true);
               saver.start();
            });
         } catch (RuntimeException var7) {
            PocketPhone.LOGGER.warn("Could not take photo", var7);
            done.accept(null);
         }

         // The copy above is already queued, so the phone and HUD can come back for the next frame.
         PhoneRenderer.setPhotoMode(false);
         if (!this.hudWasHidden && mc.gui.hud.isHidden()) {
            mc.gui.hud.toggle();
         }
      }
   }

   @Override
   public Path photoDir() {
      return mc().gameDirectory.toPath().resolve("screenshots");
   }

   @Override
   public Path dataDir() {
      return mc().gameDirectory.toPath().resolve("pocketphone");
   }

   @Override
   public void copy(String text) {
      mc().keyboardHandler.setClipboard(text);
   }
}
