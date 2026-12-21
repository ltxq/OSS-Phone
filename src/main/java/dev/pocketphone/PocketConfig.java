package dev.pocketphone;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

/** Settings saved in config/pocketphone.json. */
public final class PocketConfig {
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
   private static PocketConfig instance;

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
   /** A picture (from Photos or the computer) is the wallpaper; it is kept in {@link #customWallpaperFile()}. */
   private boolean customWallpaper;
   private long wallpaperStamp;
   /** App ids on the home screen; null means the default set (everything except TikTok). */
   private java.util.List<String> installed;
   /** Apps that come with the phone; the rest are installed from the App Store. */
   public static final java.util.List<String> DEFAULT_APPS = java.util.List.of("weather", "maps", "notes", "calculator");

   public static PocketConfig get() {
      if (instance == null) {
         instance = load();
      }

      return instance;
   }

   private static Path file() {
      return FabricLoader.getInstance().getConfigDir().resolve("pocketphone.json");
   }

   private static PocketConfig load() {
      try {
         Path path = file();
         if (Files.exists(path)) {
            PocketConfig loaded = GSON.fromJson(Files.readString(path), PocketConfig.class);
            if (loaded != null) {
               return loaded;
            }
         }
      } catch (IOException | RuntimeException | LinkageError var2) {
         PocketPhone.LOGGER.warn("Could not read pocketphone.json, using defaults");
      }

      return new PocketConfig();
   }

   public void save() {
      try {
         Files.writeString(file(), GSON.toJson(this));
      } catch (IOException | RuntimeException | LinkageError var2) {
         PocketPhone.LOGGER.warn("Could not save pocketphone.json");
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

   public int tiktokQuality() {
      return Math.max(0, Math.min(2, this.tiktokQuality));
   }

   public void setTiktokQuality(int quality) {
      this.tiktokQuality = Math.max(0, Math.min(2, quality));
      this.save();
   }

   public int wallpaper() {
      return Math.floorMod(this.wallpaper, 3);
   }

   public static Path customWallpaperFile() {
      return FabricLoader.getInstance().getConfigDir().resolve("pocketphone-wallpaper.png");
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
      java.awt.image.BufferedImage fitted = dev.pocketphone.os.Wallpapers.fit(picture, 1024, 2184);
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
