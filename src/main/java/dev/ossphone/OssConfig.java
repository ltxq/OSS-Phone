package dev.ossphone;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

/** Settings saved in config/ossphone.json. */
public final class OssConfig {
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
   private static OssConfig instance;

   /** Phone finishes, in the order the Settings app shows them. */
   public static final String[] COLOR_NAMES = new String[]{"Natural", "Black", "White", "Blue", "Pink", "Green"};
   private static final int[] FRAME_COLORS = new int[]{0xB9B3A8, 0x3A3B3F, 0xE6E4DF, 0x5E7891, 0xE3C4C7, 0x9DB0A0};
   private static final int[] BACK_COLORS = new int[]{0xCDC6BA, 0x2C2D31, 0xF1EFEA, 0x7C95AD, 0xF0D6D8, 0xB8C8B9};

   private int color = 0;
   /** 0 = the hand opposite the main hand (default), 1 = right, 2 = left. Old configs had leftHand. */
   private int hand = 0;
   private Boolean leftHand;
   private int tiktokQuality = 2;
   private int wallpaper = 0;
   /** The set of app icons: 0 = Glass, 1 = Craft, 2 = Neon. */
   private int iconPack = 0;
   /** The phone's letters: 0 = the system's, 1 = Minecraft's. */
   private int font = 0;
   /** Where calls and messages show: 0 = on the phone, 1 = on the game's own screen. */
   private int alerts = 0;
   public static final int RING = 0;
   public static final int VIBRATE = 1;
   public static final int SILENT = 2;
   private int soundMode = RING;
   /** 0 to 10; and the ids of the tones (see os/Tones), null = the usual one. */
   private int ringLoud = 8;
   private int alertLoud = 7;
   private int tapLoud = 5;
   private String ringTone;
   private String messageTone;
   private String alertTone;
   private String tapTone;
   /** Tones of their own for some people, by account id. */
   private java.util.Map<String, String> peopleTones;
   /** The front camera of a video call blurs what is behind the player. */
   private boolean blurBackground;
   /** How the phone is held, upright and sideways (see render/Hold); null = as it always was. */
   private float[] upright;
   private float[] sideways;
   private transient dev.ossphone.render.Hold.Way[] ways;
   /** A picture (from Photos or the computer) is the wallpaper; it is kept in {@link #customWallpaperFile()}. */
   private boolean customWallpaper;
   private long wallpaperStamp;
   /** App ids on the home screen; null means the default set (everything except TikTok). */
   private java.util.List<String> installed;
   /** Apps that come with the phone; the rest are installed from the App Store. */
   public static final java.util.List<String> DEFAULT_APPS = java.util.List.of("weather", "maps", "notes", "calculator", "air");

   public static OssConfig get() {
      if (instance == null) {
         instance = load();
      }

      return instance;
   }

   private static Path file() {
      return FabricLoader.getInstance().getConfigDir().resolve("ossphone.json");
   }

   private static OssConfig load() {
      try {
         Path path = file();
         if (Files.exists(path)) {
            OssConfig loaded = GSON.fromJson(Files.readString(path), OssConfig.class);
            if (loaded != null) {
               return loaded;
            }
         }
      } catch (IOException | RuntimeException | LinkageError var2) {
         OssPhone.LOGGER.warn("Could not read ossphone.json, using defaults");
      }

      return new OssConfig();
   }

   public void save() {
      try {
         Files.writeString(file(), GSON.toJson(this));
      } catch (IOException | RuntimeException | LinkageError var2) {
         OssPhone.LOGGER.warn("Could not save ossphone.json");
      }
   }

   public int color() {
      return Math.floorMod(this.color, COLOR_NAMES.length);
   }

   public void setColor(int color) {
      this.color = Math.floorMod(color, COLOR_NAMES.length);
      this.save();
   }

   public int frameColor() {
      return FRAME_COLORS[this.color()];
   }

   public int backColor() {
      return BACK_COLORS[this.color()];
   }

   public static int swatch(int index) {
      return BACK_COLORS[Math.floorMod(index, BACK_COLORS.length)];
   }

   /** True when the phone is held in the left hand. */
   public boolean leftHand() {
      if (this.hand == 1) {
         return false;
      } else if (this.hand == 2) {
         return true;
      }

      try {
         return net.minecraft.client.Minecraft.getInstance().options.mainHand().get() == net.minecraft.world.entity.HumanoidArm.RIGHT;
      } catch (RuntimeException | LinkageError var2) {
         return true;
      }
   }

   public int hand() {
      return this.hand;
   }

   public void setHand(int hand) {
      this.hand = hand;
      this.leftHand = null;
      this.save();
   }

   public int soundMode() {
      return Math.floorMod(this.soundMode, 3);
   }

   public void setSoundMode(int mode) {
      this.soundMode = Math.floorMod(mode, 3);
      this.save();
   }

   /** 0 to 10 for "ring", "alert" or "tap". */
   public int loud(String what) {
      int loud = what.equals("ring") ? this.ringLoud : what.equals("tap") ? this.tapLoud : this.alertLoud;
      return Math.max(0, Math.min(10, loud));
   }

   public float loudness(String what) {
      return this.loud(what) / 10.0F;
   }

   /** {@code keep} also writes it to the settings file (not on every step of a drag). */
   public void setLoud(String what, int loud, boolean keep) {
      switch (what) {
         case "ring" -> this.ringLoud = loud;
         case "tap" -> this.tapLoud = loud;
         default -> this.alertLoud = loud;
      }

      if (keep) {
         this.save();
      }
   }

   /** The tone chosen for "ring", "message", "alert" or "tap". */
   public dev.ossphone.os.Tones.Tone tone(String what) {
      return switch (what) {
         case "ring" -> dev.ossphone.os.Tones.of(dev.ossphone.os.Tones.RINGS, this.ringTone, "classic");
         case "message" -> dev.ossphone.os.Tones.of(dev.ossphone.os.Tones.ALERTS, this.messageTone, "chime");
         case "tap" -> dev.ossphone.os.Tones.of(dev.ossphone.os.Tones.TAPS, this.tapTone, "none");
         default -> dev.ossphone.os.Tones.of(dev.ossphone.os.Tones.ALERTS, this.alertTone, "pling");
      };
   }

   public void setTone(String what, String id) {
      switch (what) {
         case "ring" -> this.ringTone = id;
         case "message" -> this.messageTone = id;
         case "tap" -> this.tapTone = id;
         default -> this.alertTone = id;
      }

      this.save();
   }

   /** What rings when this person calls (null: anyone). */
   public synchronized dev.ossphone.os.Tones.Tone ringtone(java.util.UUID who) {
      String own = this.ownRingtone(who);
      return own == null ? this.tone("ring") : dev.ossphone.os.Tones.of(dev.ossphone.os.Tones.RINGS, own, "classic");
   }

   /** The id of the tone this person has to themselves, or null. */
   public synchronized String ownRingtone(java.util.UUID who) {
      return who == null || this.peopleTones == null ? null : this.peopleTones.get(who.toString());
   }

   public synchronized void setRingtone(java.util.UUID who, String id) {
      if (this.peopleTones == null) {
         this.peopleTones = new java.util.TreeMap<>();
      }

      if (id == null) {
         this.peopleTones.remove(who.toString());
      } else {
         this.peopleTones.put(who.toString(), id);
      }

      this.save();
   }

   public int alerts() {
      return this.alerts == 1 ? 1 : 0;
   }

   public void setAlerts(int where) {
      this.alerts = where == 1 ? 1 : 0;
      this.save();
   }

   public boolean blurBackground() {
      return this.blurBackground;
   }

   public void setBlurBackground(boolean on) {
      this.blurBackground = on;
      this.save();
   }

   /** How the player wants to hold the phone. */
   public synchronized dev.ossphone.render.Hold.Way way(boolean side) {
      if (this.ways == null) {
         this.ways = new dev.ossphone.render.Hold.Way[]{dev.ossphone.render.Hold.Way.of(this.upright), dev.ossphone.render.Hold.Way.of(this.sideways)};
      }

      return this.ways[side ? 1 : 0];
   }

   /** Takes effect at once; {@code keep} also writes it to the settings file (not on every step of a drag). */
   public synchronized void setWay(boolean side, dev.ossphone.render.Hold.Way way, boolean keep) {
      this.way(side);
      this.ways[side ? 1 : 0] = way;
      float[] numbers = way.equals(dev.ossphone.render.Hold.Way.USUAL) ? null : way.numbers();
      if (side) {
         this.sideways = numbers;
      } else {
         this.upright = numbers;
      }

      if (keep) {
         this.save();
      }
   }

   public int tiktokQuality() {
      return Math.max(0, Math.min(2, this.tiktokQuality));
   }

   public void setTiktokQuality(int quality) {
      this.tiktokQuality = Math.max(0, Math.min(2, quality));
      this.save();
   }

   public int iconPack() {
      return Math.floorMod(this.iconPack, 3);
   }

   public void setIconPack(int pack) {
      this.iconPack = Math.floorMod(pack, 3);
      this.save();
   }

   public int font() {
      return this.font == 1 ? 1 : 0;
   }

   public void setFont(int font) {
      this.font = font == 1 ? 1 : 0;
      this.save();
   }

   public int wallpaper() {
      return Math.floorMod(this.wallpaper, 3);
   }

   public static Path customWallpaperFile() {
      return FabricLoader.getInstance().getConfigDir().resolve("ossphone-wallpaper.png");
   }

   public boolean customWallpaper() {
      return this.customWallpaper && java.nio.file.Files.exists(customWallpaperFile());
   }

   /** Changes whenever a new picture is set, so the phone reloads it. */
   public long wallpaperStamp() {
      return this.wallpaperStamp;
   }

   /** Any thread: makes a picture the wallpaper (cropped to the screen and saved). */
   public synchronized void setCustomWallpaper(java.awt.image.BufferedImage picture) throws java.io.IOException {
      java.awt.image.BufferedImage fitted = dev.ossphone.os.Wallpapers.fit(picture, 1024, 2184);
      javax.imageio.ImageIO.write(fitted, "png", customWallpaperFile().toFile());
      this.customWallpaper = true;
      this.wallpaperStamp = System.currentTimeMillis();
      this.save();
   }

   public void setWallpaper(int wallpaper) {
      this.customWallpaper = false;
      this.wallpaper = Math.floorMod(wallpaper, 3);
      this.save();
   }

   public boolean installed(String id) {
      return this.installed == null ? DEFAULT_APPS.contains(id) : this.installed.contains(id);
   }

   public void setInstalled(String id, boolean on) {
      if (this.installed == null) {
         this.installed = new java.util.ArrayList<>(DEFAULT_APPS);
      }

      this.installed.remove(id);
      if (on) {
         this.installed.add(id);
      }

      this.save();
   }
}
