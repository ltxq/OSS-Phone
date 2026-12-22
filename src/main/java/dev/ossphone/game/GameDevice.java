package dev.ossphone.game;

import dev.ossphone.mc.Mc;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import dev.ossphone.OssPhone;
import dev.ossphone.os.Device;
import dev.ossphone.render.PhoneRenderer;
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

   private final GameLooks looks = new GameLooks();
   private volatile float health = 20.0F;

   @Override
   public Skin skin() {
      return this.looks.skin();
   }

   @Override
   public BufferedImage texture(String name) {
      return this.looks.texture(name);
   }

   @Override
   public byte[] file(String name) {
      try (java.io.InputStream in = mc().getResourceManager().open(net.minecraft.resources.Identifier.withDefaultNamespace(name))) {
         return in.readAllBytes();
      } catch (java.io.IOException | RuntimeException e) {
         return null;
      }
   }

   @Override
   public void sound(String name, float volume, float pitch) {
      Minecraft mc = mc();
      mc.execute(() -> mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
         net.minecraft.sounds.SoundEvent.createVariableRangeEvent(net.minecraft.resources.Identifier.withDefaultNamespace(name)), pitch, volume)));
   }

   private final PhoneSounds sounds = new PhoneSounds(this::sound);

   @Override
   public void alert(String app) {
      this.sounds.alert(app);
   }

   @Override
   public void tapped() {
      this.sounds.tap();
   }

   @Override
   public void hear(dev.ossphone.os.Tones.Tone tone, float volume) {
      this.sounds.preview(tone, volume);
   }

   /** 0 to 1: how much the phone shakes in the hand now. */
   public float shaking() {
      return this.sounds.shaking();
   }

   private final GameMusic music = new GameMusic();

   @Override
   public void music(String name, float volume) {
      this.music.want(name, volume);
   }

   @Override
   public float health() {
      return this.health;
   }

   @Override
   public boolean usingPhone() {
      return dev.ossphone.mc.Mc.screen() instanceof dev.ossphone.ui.PhoneUiScreen;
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
         this.health = mc.player.getHealth() + mc.player.getAbsorptionAmount();
         BlockPos pos = mc.player.blockPosition();
         net.minecraft.core.Holder<Biome> holder = level.getBiome(pos);
         Biome biome = holder.value();
         String condition = "Clear";
         if (level.isRaining() && biome.hasPrecipitation()) {
            condition = level.isThundering() ? "Thunder" : (biome.coldEnoughToSnow(pos, level.getSeaLevel()) ? "Snow" : "Rain");
         }

         long time = Mc.dayTime(level);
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
         this.readMap(out, cx, cz, cols, rows, scale);
      } catch (RuntimeException var8) {
         // Chunks can change while the map is read from the phone's thread; try again next refresh.
      }

      // Everything the game no longer has loaded comes from the saved map.
      this.recorder().atlas.fill(out, cx, cz, cols, rows, scale, PALETTE);
      return out;
   }

   private int[] readMap(int[] out, int cx, int cz, int cols, int rows, int scale) {
      ClientLevel level = mc().level;
      if (level == null) {
         return out;
      }

      Ground ground = new Ground(level, this.world.y());
      int[] heights = new int[cols];
      for (int r = -1; r < rows; r++) {
         int z = cz + (r - rows / 2) * scale;
         for (int c = 0; c < cols; c++) {
            byte color = ground.color(cx + (c - cols / 2) * scale, z, r < 0 ? Integer.MIN_VALUE : heights[c]);
            heights[c] = ground.height;
            if (r >= 0) {
               out[r * cols + c] = PALETTE[color & 0xFF];
            }
         }
      }

      return out;
   }

   private static final int[] PALETTE = Ground.palette();
   private MapRecorder recorder;

   /** Made when first needed: the data folder is known only once the game runs. */
   private synchronized MapRecorder recorder() {
      if (this.recorder == null) {
         this.recorder = new MapRecorder(new dev.ossphone.maps.Atlas(this.dataDir().resolve("maps")));
      }

      return this.recorder;
   }

   @Override
   public int mapRevision() {
      return this.recorder().atlas.revision();
   }

   @Override
   public String worldName() {
      return this.recorder().world();
   }

   @Override
   public long mapBytes() {
      return this.recorder().atlas.bytes();
   }

   @Override
   public void forgetMap() {
      mc().execute(this.recorder()::forget);
   }

   /** When the game closes. */
   public synchronized void closeMap() {
      if (this.recorder != null) {
         this.recorder.atlas.close();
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
         RenderTarget target = Mc.mainTarget();

         try {
            Screenshot.takeScreenshot(target, image -> {
               int w = image.getWidth();
               int h = image.getHeight();
               int[] px;

               try (image) {
                  px = image.getPixels();
               }

               // Shrink off the render thread: 720 pixels tall is as sharp as the phone's screen shows it.
               Thread.ofVirtual().start(() -> {
                  try {
                     BufferedImage all = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
                     all.setRGB(0, 0, w, h, px, 0, w);
                     int th = Math.min(h, 720);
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
               OssPhone.LOGGER.warn("Camera preview capture failed", var6);
            }

            this.viewPending = false;
         }
      }
   }

   private boolean viewErrorLogged;
   private boolean mapErrorLogged;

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
         this.hudWasHidden = Mc.hudHidden();
         if (!this.hudWasHidden) {
            Mc.toggleHud();
         }

         PhoneRenderer.setPhotoMode(true);
         this.photoStage = 1;
      }
   }

   /** Client tick: moves a photo along. */
   private volatile long selfieRequested;
   private net.minecraft.client.CameraType cameraBeforeSelfie;

   @Override
   public String callKey(String what) {
      net.minecraft.client.KeyMapping key = what.equals("answer") ? OssPhone.answerKey : OssPhone.hangUpKey;
      return key.isUnbound() ? null : ScreenAlerts.keyName(key);
   }

   private volatile String asked;

   @Override
   public void askCallKey(String what) {
      this.asked = what;
   }

   @Override
   public String askedCallKey() {
      return this.asked;
   }

   /** True if this key was the one waited for; it is not used for anything else then. */
   public boolean takeKey(net.minecraft.client.input.KeyEvent event) {
      String what = this.asked;
      if (what == null) {
         return false;
      }

      this.asked = null;
      net.minecraft.client.KeyMapping key = what.equals("answer") ? OssPhone.answerKey : OssPhone.hangUpKey;
      key.setKey(event.key() == dev.ossphone.os.Keys.ESCAPE ? com.mojang.blaze3d.platform.InputConstants.UNKNOWN : com.mojang.blaze3d.platform.InputConstants.getKey(event));
      net.minecraft.client.KeyMapping.resetMapping();
      mc().options.save();
      return true;
   }

   @Override
   public float viewAspect() {
      com.mojang.blaze3d.platform.Window w = mc().getWindow();
      return w.getHeight() <= 0 ? 16.0F / 9.0F : (float)w.getWidth() / w.getHeight();
   }

   @Override
   public void steadyMouse(boolean on) {
      PhoneRenderer.steadyMouse(on);
   }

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
      Mc.pickFiles("Images", new String[]{"png", "jpg", "jpeg", "bmp", "gif"}, false, files -> done.accept(files.get(0)));
   }

   @Override
   public void pickFiles(String label, String[] kinds, Consumer<java.util.List<Path>> done) {
      Mc.pickFiles(label, kinds, true, done);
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
      this.music.tick(mc);
      this.sounds.tick(mc);
      try {
         this.world = this.readWorld();
      } catch (RuntimeException var3) {
      }

      try {
         this.recorder().tick(mc);
      } catch (RuntimeException e) {
         if (!this.mapErrorLogged) {
            this.mapErrorLogged = true;
            OssPhone.LOGGER.warn("OSS Phone: could not record the map", e);
         }
      }

      if (this.photoStage == 1) {
         this.photoStage = 2;
      } else if (this.photoStage == 2) {
         this.photoStage = 0;
         Consumer<Path> done = this.photoDone;
         float zoom = this.photoZoom;
         Path dir = this.photoDir();

         try {
            Screenshot.takeScreenshot(Mc.mainTarget(), image -> {
               BufferedImage photo = toImage(image, zoom, true);
               Thread saver = new Thread(() -> {
                  Path file = null;

                  try {
                     Files.createDirectories(dir);
                     file = dir.resolve("ossphone_" + LocalDateTime.now().format(FILE_TIME) + ".png");
                     ImageIO.write(photo, "png", file.toFile());
                  } catch (Exception var6) {
                     OssPhone.LOGGER.warn("Could not save photo", var6);
                     file = null;
                  }

                  Path saved = file;
                  mc.execute(() -> {
                     synchronized (PhoneRenderer.os()) {
                        done.accept(saved);
                     }
                  });
               }, "ossphone-photo");
               saver.setDaemon(true);
               saver.start();
            });
         } catch (RuntimeException var7) {
            OssPhone.LOGGER.warn("Could not take photo", var7);
            done.accept(null);
         }

         // The copy above is already queued, so the phone and HUD can come back for the next frame.
         PhoneRenderer.setPhotoMode(false);
         if (!this.hudWasHidden && Mc.hudHidden()) {
            Mc.toggleHud();
         }
      }
   }

   @Override
   public Path photoDir() {
      return mc().gameDirectory.toPath().resolve("screenshots");
   }

   @Override
   public Path dataDir() {
      return mc().gameDirectory.toPath().resolve("ossphone");
   }

   @Override
   public void copy(String text) {
      mc().keyboardHandler.setClipboard(text);
   }
}
