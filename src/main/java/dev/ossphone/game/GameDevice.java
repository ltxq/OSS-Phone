package dev.ossphone.game;

import dev.ossphone.camera.Lens;
import dev.ossphone.mc.Mc;
import dev.ossphone.OssPhone;
import dev.ossphone.os.Device;
import dev.ossphone.render.PhoneRenderer;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.function.Consumer;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;

import net.minecraft.world.level.biome.Biome;

/** The phone's view of the running game: weather, the ground for Maps, and the camera. */
public final class GameDevice implements Device {
   private volatile dev.ossphone.camera.Shot view;
   private long viewRequested;
   // Photo: hide the phone and HUD, wait for clean frames, then grab.
   private int photoStage;
   private boolean hudWasHidden;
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
   public int texturesComing() {
      return this.looks.coming();
   }

   @Override
   public byte[] file(String name) {
      try (java.io.InputStream in = mc().getResourceManager().open(Mc.id(name))) {
         return in.readAllBytes();
      } catch (java.io.IOException | RuntimeException e) {
         return null;
      }
   }

   @Override
   public void sound(String name, float volume, float pitch) {
      Minecraft mc = mc();
      var event = net.minecraft.sounds.SoundEvent.createVariableRangeEvent(Mc.id(name));
      //? if >=26.4 {
      /*mc.execute(() -> mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.core.Holder.direct(event), pitch, volume)));
      *///?} else {
      mc.execute(() -> mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(event, pitch, volume)));
      //?}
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
   public boolean quiet() {
      return Quiet.on();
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
         int temp = Climate.temp(biome.getBaseTemperature(), night, condition.equals("Clear"));
         return new World(
            condition, temp, prettyName(holder.getRegisteredName()), prettyName(level.dimension().identifier().toString()), ticks, time / 24000L,
            pos.getX(), pos.getY(), pos.getZ(), mc.player.getYRot(), player
         );
      }
   }

   @Override
   public Climate climate(int x, int y, int z) {
      try {
         ClientLevel level = mc().level;
         if (level == null || !level.hasChunk(x >> 4, z >> 4)) {
            return null;
         }

         BlockPos pos = new BlockPos(x, y, z);
         net.minecraft.core.Holder<Biome> holder = level.getBiome(pos);
         Biome biome = holder.value();
         return new Climate(prettyName(holder.getRegisteredName()), biome.getBaseTemperature(), biome.hasPrecipitation(), biome.coldEnoughToSnow(pos, level.getSeaLevel()));
      } catch (RuntimeException e) {
         return null;
      }
   }

   @Override
   public int storm() {
      ClientLevel level = mc().level;
      return level == null || !level.isRaining() ? 0 : level.isThundering() ? 2 : 1;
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
      this.recorder().atlas.fill(out, cx, cz, cols, rows, scale);
      return out;
   }

   @Override
   public boolean mapReady(int cx, int cz, int cols, int rows, int scale) {
      return this.recorder().atlas.ready(cx, cz, cols, rows, scale);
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
            int color = ground.color(cx + (c - cols / 2) * scale, z, r < 0 ? Integer.MIN_VALUE : heights[c]);
            heights[c] = ground.height;
            if (r >= 0) {
               out[r * cols + c] = dev.ossphone.maps.Atlas.kept(color);
            }
         }
      }

      return out;
   }

   private MapRecorder recorder;

   /** Made when first needed: the data folder is known only once the game runs. */
   private synchronized MapRecorder recorder() {
      if (this.recorder == null) {
         this.recorder = new MapRecorder(new dev.ossphone.maps.Atlas(this.dataDir().resolve("maps"), Ground.palette()));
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
   private volatile float viewZoom = 1.0F;
   private volatile long cameraAppAt;
   private volatile Film film;
   private final dev.ossphone.camera.Beat filmBeat = new dev.ossphone.camera.Beat();
   private final dev.ossphone.camera.Beat viewBeat = new dev.ossphone.camera.Beat();
   /** Pictures of the view on their way back from the graphics card. */
   private final java.util.concurrent.atomic.AtomicInteger viewing = new java.util.concurrent.atomic.AtomicInteger();
   private volatile Consumer<BufferedImage> snap;

   public GameDevice() {
      PhoneRenderer.setBeforePhone(this::capturePreview);
   }

   @Override
   public BufferedImage viewfinder() {
      dev.ossphone.camera.Shot s = this.viewShot();
      return s == null ? null : s.image();
   }

   @Override
   public dev.ossphone.camera.Shot viewShot() {
      this.viewWanted = true;
      return this.view;
   }

   /** One that comes late does not take the place of a newer one. */
   private synchronized void seen(BufferedImage image, long at) {
      if (this.view == null || at > this.view.at()) {
         this.view = new dev.ossphone.camera.Shot(image, at);
      }
   }

   @Override
   public BufferedImage viewfinder(float zoom) {
      this.viewZoom = zoom;
      this.cameraAppAt = System.currentTimeMillis();
      return this.viewfinder();
   }

   @Override
   public BufferedImage callPicture() {
      return dev.ossphone.comms.Comms.get().tryPicture();
   }

   @Override
   public dev.ossphone.camera.Lens.Depth depth() {
      return Lens.depth();
   }

   @Override
   public void snap(Consumer<BufferedImage> done) {
      this.snap = done;
   }

   @Override
   public void film(Film to) {
      this.film = to;
   }

   /** Render thread, before the phone is drawn, so the picture has the world but not the phone. */
   private void capturePreview() {
      dev.ossphone.comms.Comms.get().sendPicture();
      long now = System.currentTimeMillis();
      // A copy that never came back (should not happen) must not stop the preview for good.
      if (this.viewing.get() > 0 && now - this.viewRequested > 1500L) {
         this.viewing.set(0);
      }

      if (this.photoStage != 0) {
         return;
      }

      try {
         Consumer<BufferedImage> one = this.snap;
         if (one != null) {
            this.snap = null;
            Lens.grab(Integer.MAX_VALUE, one);
         }

         long nano = System.nanoTime();
         Film to = this.film;
         boolean app = now - this.cameraAppAt < 500L;
         dev.ossphone.comms.Comms comms = dev.ossphone.comms.Comms.get();
         if (to != null) {
            long at = this.filmBeat.due(nano, to.fps());
            Consumer<BufferedImage> taker = at < 0L ? null : to.next(at, this.filmBeat.pace());
            if (taker != null) {
               float zoom = app ? this.viewZoom : 1.0F;
               Consumer<BufferedImage> both = image -> {
                  this.seen(image, at);
                  taker.accept(image);
               };
               if (zoom == 1.0F && Lens.wideEnough((float)to.width() / to.height())) {
                  Lens.middle(to.width(), to.height(), both);
               } else if (Lens.wideEnough((float)to.width() / to.height())) {
                  // Zoomed: of the same shape already, with all the pixels the frame has. The rest is cut away later.
                  int high = Lens.high(Math.round(to.height() * zoom));
                  Lens.middle(Math.max(1, Math.round((float)high * to.width() / to.height())), high, both);
               } else {
                  Lens.grab(Math.round(Math.max(to.height(), 960) * zoom), both);
               }
            }
         } else {
            this.filmBeat.restart();
         }

         // What is filmed is seen as well; only a time-lapse is much too slow for that.
         if (this.viewWanted && (to == null || to.fps() < 10)) {
            // The back camera of a call is as smooth as its quality says; behind the front camera it is only a blur.
            boolean call = !app && comms.cameraOn();
            double fps = app ? (this.viewBeat.pace() > 85.0 ? 60.0 : 30.0) : !call ? 12.0 : comms.frontCamera() ? 10.0 : dev.ossphone.comms.VideoQuality.now().fps;
            long at = this.viewBeat.due(nano, fps);
            if (at >= 0L && this.viewing.get() < 4) {
               this.viewWanted = false;
               this.viewRequested = now;
               this.viewing.incrementAndGet();
               // 720 pixels tall is as sharp as the camera needs it; a zoomed view takes more.
               Consumer<BufferedImage> keep = image -> {
                  this.seen(image, at);
                  this.viewing.updateAndGet(n -> Math.max(0, n - 1));
               };
               if (call) {
                  Lens.upright(comms.viewHeight(), keep);
               } else {
                  Lens.grab(app ? Math.max(720, Math.round(720.0F * this.viewZoom)) : 720, keep);
               }
            }
         }
      } catch (RuntimeException e) {
         if (!this.viewErrorLogged) {
            this.viewErrorLogged = true;
            OssPhone.LOGGER.warn("Camera preview capture failed", e);
         }

         this.viewing.set(0);
      }
   }

   private boolean viewErrorLogged;
   private boolean mapErrorLogged;

   private static volatile float photoAspect = 0.75F;

   @Override
   public void photoAspect(float aspect) {
      photoAspect = aspect;
   }

   private Shot shot;
   private BufferedImage unlit;
   private volatile boolean unlitCame;
   private Lens.Depth unlitDepth;
   private int waited;
   private boolean lampOn;

   /** The phone hears of it on its own thread; the game does not wait for it. */
   private static void tell(Consumer<Path> done, Path file) {
      PhoneRenderer.os().post(() -> done.accept(file));
   }

   /** Taps arrive on the phone's thread; what changes something in the game has to be done on the game's. */
   private static void inGame(Runnable what) {
      if (mc().isSameThread()) {
         what.run();
      } else {
         mc().execute(what);
      }
   }

   private boolean beginPhoto(Consumer<Path> done) {
      Minecraft mc = mc();
      if (this.photoStage != 0 || mc.level == null || mc.player == null) {
         tell(done, null);
         return false;
      }

      this.photoDone = done;
      this.hudWasHidden = Mc.hudHidden();
      if (!this.hudWasHidden) {
         Mc.toggleHud();
      }

      this.waited = 0;
      PhoneRenderer.setPhotoMode(true);
      return true;
   }

   /** The picture is copied: the phone and HUD can come back for the next frame. */
   private void endPhoto() {
      this.photoStage = 0;
      Lens.zoom(1.0F);
      Lens.fixed(0.0F);
      this.lamp(false);
      PhoneRenderer.setPhotoMode(false);
      if (!this.hudWasHidden && Mc.hudHidden()) {
         Mc.toggleHud();
      }
   }

   @Override
   public void takePhoto(Shot shot, Consumer<Path> done) {
      inGame(() -> {
         if (this.beginPhoto(done)) {
            this.shot = shot;
            // A real zoom, for as long as the photo takes: it stays sharp.
            Lens.zoom(shot.zoom());
            this.photoStage = 1;
         }
      });
   }

   /** Full light for the player's own eyes, for the moment of the flash. */
   private void lamp(boolean on) {
      net.minecraft.client.player.LocalPlayer p = mc().player;
      var night = net.minecraft.world.effect.MobEffects.NIGHT_VISION;
      if (p != null && on && !p.hasEffect(night)) {
         p.getActiveEffectsMap().put(night, new net.minecraft.world.effect.MobEffectInstance(night, 1200));
         this.lampOn = true;
      } else if (!on && this.lampOn) {
         this.lampOn = false;
         if (p != null) {
            p.getActiveEffectsMap().remove(night);
         }
      }
   }

   private volatile float[] tint = {1.0F, 1.0F, 1.0F};

   /** The color of the light with night vision where the player is: that of the sky, unless a torch or a roof is near. */
   private static float[] tint(Minecraft mc) {
      float[] c = {1.0F, 1.0F, 1.0F};
      //? if >=1.21.11 {
      Object sky = mc.level.environmentAttributes().getValue(net.minecraft.world.attribute.EnvironmentAttributes.SKY_LIGHT_COLOR, mc.player.position());
      //?} elif >=1.21.9 {
      /*// As LightTexture works it out: bluer the darker the sky is.
      float day = 0.35F + 0.65F * mc.level.getSkyDarken(1.0F);
      Object sky = mc.level.effects().hasEndFlashes() ? new org.joml.Vector3f(0.9F, 0.5F, 1.0F) : new org.joml.Vector3f(day, day, 1.0F);
      *///?} else {
      /*// As LightTexture works it out: bluer the darker the sky is.
      float day = 0.35F + 0.65F * mc.level.getSkyDarken(1.0F);
      Object sky = new org.joml.Vector3f(day, day, 1.0F);
      *///?}
      if (sky instanceof Integer rgb) {
         c = new float[]{(rgb >> 16 & 255) / 255.0F, (rgb >> 8 & 255) / 255.0F, (rgb & 255) / 255.0F};
      } else if (sky instanceof org.joml.Vector3fc v) {
         c = new float[]{v.x(), v.y(), v.z()};
      }

      net.minecraft.core.BlockPos at = net.minecraft.core.BlockPos.containing(mc.player.getEyePosition());
      float up = mc.level.getBrightness(net.minecraft.world.level.LightLayer.SKY, at);
      float near = mc.level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, at);
      float share = up <= 0.0F ? 0.0F : up / (up + 2.0F * near);
      float most = Math.max(0.05F, Math.max(c[0], Math.max(c[1], c[2])));
      for (int i = 0; i < 3; i++) {
         c[i] = Math.max(0.35F, 1.0F + (c[i] / most - 1.0F) * share);
      }

      return c;
   }

   private void photoStep(Minecraft mc) {
      if (mc.level == null || mc.player == null) {
         this.endPhoto();
         tell(this.photoDone, null);
         return;
      }

      Shot s = this.shot;
      this.waited++;
      if (s.portrait() || s.flash() != FLASH_OFF) {
         Lens.depth();
      }

      switch (this.photoStage) {
         case 1 -> {
            // One frame without the phone; with depth its picture has to be back as well.
            if (this.waited >= (s.portrait() || s.flash() != FLASH_OFF ? 4 : 2)) {
               float crop = Lens.zoomed() && !Lens.used() ? s.zoom() : 1.0F;
               this.unlitDepth = s.portrait() || s.flash() != FLASH_OFF ? Lens.depth() : null;
               Lens.Depth depth = this.unlitDepth;
               float aspect = photoAspect;
               if (s.flash() == FLASH_OFF) {
                  Lens.grab(Integer.MAX_VALUE, img -> this.finish(s, img, null, depth, aspect, crop));
                  this.endPhoto();
               } else {
                  this.unlitCame = false;
                  Lens.grab(Integer.MAX_VALUE, img -> {
                     this.unlit = img;
                     this.unlitCame = true;
                  });
                  this.photoStage = 2;
                  this.waited = 0;
               }
            }
         }
         case 2 -> {
            if (this.unlitCame) {
               BufferedImage dark = this.unlit;
               this.unlit = null;
               if (s.flash() == FLASH_AUTO && dev.ossphone.camera.Looks.brightness(dark) > 62.0F) {
                  float crop = Lens.zoomed() && !Lens.used() ? s.zoom() : 1.0F;
                  Lens.Depth depth = this.unlitDepth;
                  float aspect = photoAspect;
                  Thread.ofVirtual().start(() -> this.finish(s, dark, null, depth, aspect, crop));
                  this.endPhoto();
               } else {
                  this.unlit = dark;
                  this.lamp(true);
                  this.tint = tint(mc);
                  this.photoStage = 3;
                  this.waited = 0;
               }
            } else if (this.waited > 40) {
               this.endPhoto();
               tell(this.photoDone, null);
            }
         }
         default -> {
            // The light needs a tick and a frame to get everywhere.
            if (this.waited >= 3) {
               BufferedImage dark = this.unlit;
               this.unlit = null;
               float crop = Lens.zoomed() && !Lens.used() ? s.zoom() : 1.0F;
               Lens.Depth depth = this.unlitDepth;
               float aspect = photoAspect;
               Lens.grab(Integer.MAX_VALUE, img -> this.finish(s, dark, img, depth, aspect, crop));
               this.endPhoto();
            }
         }
      }
   }

   private void finish(Shot s, BufferedImage all, BufferedImage lit, Lens.Depth depth, float aspect, float crop) {
      this.save(() -> {
         int[] part = dev.ossphone.camera.Looks.middle(all.getWidth(), all.getHeight(), aspect, crop);
         float[] share = dev.ossphone.camera.Looks.share(part, all.getWidth(), all.getHeight());
         BufferedImage img = dev.ossphone.camera.Looks.cut(all, part);
         if (lit != null) {
            img = dev.ossphone.camera.Looks.flash(img, dev.ossphone.camera.Looks.cut(lit, part), depth, share, this.tint);
         }

         if (s.portrait()) {
            img = dev.ossphone.camera.Looks.portrait(img, depth, share);
         }

         return s.look().apply(img);
      }, ".png", this.photoDone);
   }

   private void save(java.util.function.Supplier<BufferedImage> picture, String kind, Consumer<Path> done) {
      Path file = null;
      try {
         BufferedImage img = picture.get();
         file = dev.ossphone.os.PhotoRoll.fresh("ossphone_", kind);
         ImageIO.write(img, "png", file.toFile());
      } catch (Exception | OutOfMemoryError e) {
         OssPhone.LOGGER.warn("Could not save photo", e);
         file = null;
      }

      Path saved = file;
      tell(done, saved);
   }

   // ------------------------------------------------------------ panorama

   /** Each picture covers this many degrees of the horizon; together 180. */
   private static final int PANO_STEP = 20;
   private static final int PANO_SHOTS = 9;
   private static final float PANO_FOV = 60.0F;
   private static final int PANO_STAGE = 10;
   private java.util.function.UnaryOperator<BufferedImage> panoLook;
   private float panoYaw;
   private float panoPitch;
   private int panoAt;
   private BufferedImage[] panoShots;
   private final java.util.concurrent.atomic.AtomicInteger panoCame = new java.util.concurrent.atomic.AtomicInteger();

   @Override
   public void takePanorama(java.util.function.UnaryOperator<BufferedImage> look, Consumer<Path> done) {
      inGame(() -> {
         if (this.beginPhoto(done)) {
            this.panoLook = look;
            this.panoYaw = mc().player.getYRot();
            this.panoPitch = mc().player.getXRot();
            this.panoAt = 0;
            this.panoShots = new BufferedImage[PANO_SHOTS];
            this.panoCame.set(0);
            Lens.fixed(PANO_FOV);
            this.photoStage = PANO_STAGE;
            this.turn(mc(), (0 - PANO_SHOTS / 2) * PANO_STEP, 0.0F);
         }
      });
   }

   private void turn(Minecraft mc, float by, float pitch) {
      float yaw = this.panoYaw + by;
      mc.player.setYRot(yaw);
      mc.player.yRotO = yaw;
      mc.player.setXRot(pitch);
      mc.player.xRotO = pitch;
      mc.player.yHeadRot = yaw;
      mc.player.yHeadRotO = yaw;
   }

   private void panoStep(Minecraft mc) {
      if (mc.level == null || mc.player == null) {
         this.endPhoto();
         tell(this.photoDone, null);
         return;
      }

      // The ground in a new direction is not there in the first frame.
      if (++this.waited >= (this.panoAt == 0 ? 6 : 3)) {
         this.waited = 0;
         int at = this.panoAt++;
         BufferedImage[] shots = this.panoShots;
         boolean real = Lens.used();
         java.util.function.UnaryOperator<BufferedImage> look = this.panoLook;
         Consumer<Path> done = this.photoDone;
         float usual = mc.options.fov().get();
         Lens.grab(1080, img -> {
            shots[at] = img;
            if (this.panoCame.incrementAndGet() == PANO_SHOTS) {
               this.save(() -> look.apply(dev.ossphone.camera.Panorama.join(shots, PANO_STEP, real ? PANO_FOV : usual)), ".png", done);
            }
         });
         if (this.panoAt == PANO_SHOTS) {
            this.turn(mc, 0.0F, this.panoPitch);
            this.endPhoto();
            return;
         }
      }

      this.turn(mc, (this.panoAt - PANO_SHOTS / 2) * PANO_STEP, 0.0F);
   }

   /** Client tick: moves a photo along. */
   private volatile long selfieRequested;
   private net.minecraft.client.CameraType cameraBeforeSelfie;

   @Override
   public String callKey(String what) {
      net.minecraft.client.KeyMapping key = key(what);
      return key.isUnbound() ? null : ScreenAlerts.keyName(key);
   }

   private static net.minecraft.client.KeyMapping key(String what) {
      return switch (what) {
         case "answer" -> OssPhone.answerKey;
         case "reply" -> OssPhone.replyKey;
         case "show" -> OssPhone.showKey;
         case "lock" -> OssPhone.lockKey;
         case "open" -> OssPhone.openKey;
         case "hold" -> OssPhone.holdKey;
         case "rotate" -> OssPhone.rotateKey;
         case "zoom" -> OssPhone.zoomKey;
         default -> OssPhone.hangUpKey;
      };
   }

   private volatile String asked;

   @Override
   public void showScreen() {
      Minecraft mc = Minecraft.getInstance();
      mc.execute(() -> dev.ossphone.render.Showing.toggle(mc));
   }

   @Override
   public void decorate() {
      Minecraft mc = Minecraft.getInstance();
      mc.execute(() -> {
         if (mc.level != null && PhoneRenderer.state().held()) {
            Mc.setScreen(new dev.ossphone.ui.CaseScreen());
         }
      });
   }

   @Override
   public void fitHeadphones() {
      Minecraft mc = Minecraft.getInstance();
      mc.execute(() -> {
         if (mc.level != null && PhoneRenderer.state().held()) {
            Mc.setScreen(new dev.ossphone.ui.HeadScreen());
         }
      });
   }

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
      net.minecraft.client.KeyMapping key = key(what);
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

      dev.ossphone.camera.Clips.get().tick(mc);
      dev.ossphone.camera.ClipPlayer clip = dev.ossphone.camera.ClipPlayer.get();
      if (!PhoneRenderer.state().held() && clip.runs()) {
         clip.pause(true);
      }

      try {
         if (this.photoStage >= PANO_STAGE) {
            this.panoStep(mc);
         } else if (this.photoStage > 0) {
            this.photoStep(mc);
         }
      } catch (RuntimeException e) {
         OssPhone.LOGGER.warn("Could not take photo", e);
         this.endPhoto();
         tell(this.photoDone, null);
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
   public void paste(Consumer<String> done) {
      inGame(() -> done.accept(mc().keyboardHandler.getClipboard()));
   }

   @Override
   public void copy(String text) {
      inGame(() -> mc().keyboardHandler.setClipboard(text));
   }

   @Override
   public void openLink(String url) {
      inGame(() -> dev.ossphone.mc.Mc.openLink(url));
   }
}
