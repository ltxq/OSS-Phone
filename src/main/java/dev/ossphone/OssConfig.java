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
   /** Up to 0.7.5, where 0 (friends) was what everybody had who never chose. Only "nobody" is still taken from it. */
   private int shownTo = 0;
   private int looksAt = 1;
   private boolean hideHeadphones;
   private boolean hideBadges;
   /** What nobody has looked at yet, by app, or by app and chat. */
   private java.util.Map<String, Integer> badges;
   /** How much darker the screen is, 0 to 100. */
   private int dim;
   /** It stays as it was when it is put away, and is not locked. */
   private boolean staysOpen;
   /** Who sees the phone in the player's hand: 0 = friends, 1 = everyone near, 2 = nobody (Air.Shown); null: not chosen. */
   private Integer handSeenBy;
   public static final int RING = 0;
   public static final int VIBRATE = 1;
   public static final int SILENT = 2;
   private int soundMode = RING;
   /** The language of the menus (os/Lang), empty: the one Minecraft is in. */
   private String language = "";
   /** The key to hang up was looked at: it has one, or the player wants none. */
   private boolean hangUpKeyGiven;
   /** The apps' colors: 0 = light, 1 = dark, 2 = dark at night in the game. */
   private int look = 0;
   /** Do Not Disturb: 0 = off, 1 = on, 2 = during fights (game/Quiet). */
   private int quiet = 0;
   /** Who may call all the same, by account id. */
   private java.util.List<String> quietCallers;
   /** 0 to 10; and the ids of the tones (see os/Tones), null = the usual one. */
   private int ringLoud = 8;
   private int alertLoud = 7;
   private int tapLoud = 5;
   /** MeTube's volume, 0 to 100. */
   private int videoLoud = 50;
   private String ringTone;
   private String messageTone;
   private String alertTone;
   private String tapTone;
   /** Tones of their own for some people, by account id. */
   private java.util.Map<String, String> peopleTones;
   /**
    * The front camera of a video call shows the world behind the player as it is, and not blurred. Off for everyone who
    * has not asked for it since: it draws the world twice.
    */
   private boolean sharpBackground;
   /** How loud the music of Pool is, 0 to 10. */
   private int poolMusic = 6;
   private transient int poolMusicBefore = 6;
   private long inboxSeen;
   /** Does not look for newer versions of the mod. */
   private boolean noUpdateCheck;
   /** 1: the phone is new and has not shown its first pages to the end. */
   private int welcome;
   /** There was no file. */
   private transient boolean fresh;
   /** Says nothing when the phone notes a fault of its own. */
   private boolean quietFaults;
   /** The newest version the player was told of. */
   private String updateTold;
   /** Sports Hub: the best in Bowling, Archery and Golf (0 for none), and matches won in Tennis and Karts. */
   private int[] sportsBest;
   /** The golf lessons that were passed, one bit each. */
   private int golfLessons;
   /** Karts: the best lap of each circuit in hundredths of a second, 0 for none; the kart, the circuit, and gas by itself. */
   private int[] kartLaps;
   private int kartModel = 1;
   private int kartPlace;
   private boolean kartAuto = true;
   /** Easy driving. */
   private boolean kartHelp = true;
   /** Speed Run: the best times with 5, 9 and 15 balls in tenths of a second, 0 for none. */
   private int[] poolBest;
   /** The newest first. */
   private java.util.List<String> recentEmoji;
   /** The 3D picture of Sports Hub: 0 = low, 1 = medium, 2 = high. */
   private int sportsQuality = 2;
   /** Video calls: 0 = low, 1 = medium, 2 = high (see comms/VideoQuality). */
   private int callQuality = 2;
   /** How the phone is held, upright and sideways (see render/Hold); null = as it always was. */
   private float[] upright;
   private float[] sideways;
   private transient dev.ossphone.render.Hold.Way[] ways;
   /** The home screen in order: each a folder's name ("" for an app by itself) and the ids of the apps. Null = the usual. */
   private java.util.List<java.util.List<String>> home;
   /** How much of the view the zoomed screen covers, upright and sideways; null = the usual. */
   private Float coverUpright;
   /** What is in the hand with the phone is not drawn; a shield only while it blocks. */
   private boolean hideHeld;
   /** The phone is flat on the screen, without a hand. */
   private boolean stuck;
   /** Where it is then, upright and sideways (see render/Hold.Spot); null = the usual. */
   private float[] spotUpright;
   private float[] spotSideways;
   private Float coverSideways;
   /** Where the lens of a video call is (see render/SelfieAngle); null = the usual. */
   private float[] selfie;
   private transient dev.ossphone.render.SelfieAngle selfieAngle;
   /** A picture (from Photos or the computer) is the wallpaper; it is kept in {@link #customWallpaperFile()}. */
   private boolean customWallpaper;
   private long wallpaperStamp;
   /** The lock screen has a wallpaper of its own (the three below); otherwise it shows the home screen's. */
   private boolean ownLock;
   private int lockWallpaper;
   private boolean lockCustom;
   private long lockStamp;
   /** Apps that were installed from the App Store. */
   private java.util.List<String> installed;
   /** Apps that come with the phone and stay on it, also for those who once removed one; the rest are installed from the App Store. */
   public static final java.util.List<String> DEFAULT_APPS = java.util.List.of("weather", "maps", "notes", "calculator", "translate", "air");

   public static OssConfig get() {
      if (instance == null) {
         instance = load();
      }

      return instance;
   }

   /** What {@link #reset} leaves alone: scores, the apps that were installed, who may call, and what the player never set. */
   private static final java.util.Set<String> LASTING = java.util.Set.of("sportsBest", "golfLessons", "kartLaps", "poolBest", "installed", "home",
      "quietCallers", "peopleTones", "recentEmoji", "inboxSeen", "hangUpKeyGiven", "badges");

   /** All settings as they were at first. */
   public synchronized void reset() {
      OssConfig fresh = new OssConfig();
      for (java.lang.reflect.Field f : OssConfig.class.getDeclaredFields()) {
         if (java.lang.reflect.Modifier.isStatic(f.getModifiers()) || LASTING.contains(f.getName())) {
            continue;
         }

         try {
            f.set(this, f.get(fresh));
         } catch (IllegalAccessException e) {
            OssPhone.LOGGER.warn("Could not reset {}", f.getName());
         }
      }

      this.save();
   }

   private static Path file() {
      return FabricLoader.getInstance().getConfigDir().resolve("ossphone.json");
   }

   private static OssConfig load() {
      // One that cannot be read is no new phone; it is moved away when that is found out.
      boolean fresh = false;
      try {
         fresh = !java.nio.file.Files.exists(file());
         OssConfig loaded = SafeFile.read(file(), s -> GSON.fromJson(s, OssConfig.class));
         if (loaded != null) {
            return loaded;
         }
      } catch (RuntimeException | LinkageError var2) {
         OssPhone.LOGGER.warn("Could not read ossphone.json, using defaults");
      }

      OssConfig c = new OssConfig();
      c.fresh = fresh;
      return c;
   }

   /** At the game's start: a phone that was never used shows its first pages. */
   public synchronized void meet() {
      if (this.fresh) {
         this.fresh = false;
         this.welcome = 1;
         this.save();
      }
   }

   public boolean welcomes() {
      return this.welcome == 1;
   }

   public void welcomed() {
      this.welcome = 0;
      this.save();
   }

   /** Once more, asked for in Settings. */
   public void welcomeAgain() {
      this.welcome = 1;
      this.save();
   }

   public void save() {
      try {
         SafeFile.write(file(), GSON.toJson(this));
      } catch (IOException | RuntimeException | LinkageError var2) {
         OssPhone.LOGGER.warn("Could not save ossphone.json");
      }
   }

   private dev.ossphone.headphones.HeadLook headphones;
   private transient boolean headphonesRead;

   /** What the player wears on their ears, and how. */
   public synchronized dev.ossphone.headphones.HeadLook headphones() {
      if (this.headphones == null) {
         this.headphones = new dev.ossphone.headphones.HeadLook();
      }

      if (!this.headphonesRead) {
         this.headphonesRead = true;
         this.headphones.fixed();
      }

      return this.headphones;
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

   public boolean locksAway() {
      return !this.staysOpen;
   }

   public void setLocksAway(boolean on) {
      this.staysOpen = !on;
      this.save();
   }

   public String language() {
      return this.language == null ? "" : this.language;
   }

   public void setLanguage(String code) {
      this.language = code;
      this.save();
   }

   /** Once, and never again. */
   public boolean firstHangUpKey() {
      boolean first = !this.hangUpKeyGiven;
      if (first) {
         this.hangUpKeyGiven = true;
         this.save();
      }

      return first;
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

   public int videoLoud() {
      return Math.max(0, Math.min(100, this.videoLoud));
   }

   /** {@code keep} also writes it to the settings file (not on every step of a drag). */
   public void setVideoLoud(int loud, boolean keep) {
      this.videoLoud = Math.max(0, Math.min(100, loud));
      if (keep) {
         this.save();
      }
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

   public int look() {
      return this.look >= 0 && this.look <= 2 ? this.look : 0;
   }

   public void setLook(int look) {
      this.look = look;
      this.save();
   }

   public int quiet() {
      return this.quiet >= 0 && this.quiet <= 2 ? this.quiet : 0;
   }

   public void setQuiet(int quiet) {
      this.quiet = quiet;
      this.save();
   }

   public synchronized boolean mayCall(java.util.UUID who) {
      return who != null && this.quietCallers != null && this.quietCallers.contains(who.toString());
   }

   public synchronized void setMayCall(java.util.UUID who, boolean may) {
      if (this.quietCallers == null) {
         this.quietCallers = new java.util.ArrayList<>();
      }

      this.quietCallers.remove(who.toString());
      if (may) {
         this.quietCallers.add(who.toString());
      }

      this.save();
   }

   /** A contact is kept under another id from now on: their ringtone and their leave to call go along. */
   public synchronized void moved(java.util.UUID from, java.util.UUID to) {
      if (from.equals(to)) {
         return;
      }

      String tone = this.peopleTones == null ? null : this.peopleTones.remove(from.toString());
      if (tone != null) {
         this.peopleTones.putIfAbsent(to.toString(), tone);
      }

      boolean may = this.quietCallers != null && this.quietCallers.remove(from.toString());
      if (may && !this.quietCallers.contains(to.toString())) {
         this.quietCallers.add(to.toString());
      }

      if (tone != null || may) {
         this.save();
      }
   }

   public int shownTo() {
      if (this.handSeenBy == null) {
         return this.shownTo == 2 ? 2 : 1;
      }

      return this.handSeenBy >= 0 && this.handSeenBy <= 2 ? this.handSeenBy : 0;
   }

   public void setShownTo(int who) {
      this.handSeenBy = who;
      this.save();
   }

   /** Whose screen is seen when they hold their phone out: as {@link #shownTo}. */
   public int looksAt() {
      return this.looksAt >= 0 && this.looksAt <= 2 ? this.looksAt : 1;
   }

   public void setLooksAt(int whom) {
      this.looksAt = whom;
      this.save();
   }

   public boolean updateCheck() {
      return !this.noUpdateCheck;
   }

   public void setUpdateCheck(boolean on) {
      this.noUpdateCheck = !on;
      this.save();
   }

   public boolean tellsFaults() {
      return !this.quietFaults;
   }

   public void setTellsFaults(boolean on) {
      this.quietFaults = !on;
      this.save();
   }

   /** True once for each version. */
   public synchronized boolean tellOf(String version) {
      if (version.equals(this.updateTold)) {
         return false;
      }

      this.updateTold = version;
      this.save();
      return true;
   }

   /** Are the headphones on other players drawn? */
   public boolean othersHeadphones() {
      return !this.hideHeadphones;
   }

   public void setOthersHeadphones(boolean on) {
      this.hideHeadphones = !on;
      this.save();
   }

   /** The red numbers on the icons. */
   public boolean badgesShown() {
      return !this.hideBadges;
   }

   public void setBadgesShown(boolean on) {
      this.hideBadges = !on;
      this.save();
   }

   /** Only for {@link dev.ossphone.os.Badges}, which looks after it. */
   public java.util.Map<String, Integer> badges() {
      if (this.badges == null) {
         this.badges = new java.util.concurrent.ConcurrentHashMap<>();
      } else if (!(this.badges instanceof java.util.concurrent.ConcurrentMap)) {
         this.badges = new java.util.concurrent.ConcurrentHashMap<>(this.badges);
      }

      return this.badges;
   }

   /** How bright the screen is, 0 to 1. */
   public float brightness() {
      return 1.0F - Math.max(0, Math.min(100, this.dim)) / 100.0F;
   }

   /** {@code keep} also writes it to the settings file (not on every step of a drag). */
   public void setBrightness(float to, boolean keep) {
      this.dim = Math.round(100.0F * (1.0F - Math.max(0.0F, Math.min(1.0F, to))));
      if (keep) {
         this.save();
      }
   }

   public int alerts() {
      return this.alerts == 1 ? 1 : 0;
   }

   public void setAlerts(int where) {
      this.alerts = where == 1 ? 1 : 0;
      this.save();
   }

   public int poolBest(int which) {
      return this.poolBest == null || which < 0 || which >= this.poolBest.length ? 0 : Math.max(0, this.poolBest[which]);
   }

   /** The table was cleared; kept if it was quicker than ever. */
   public void poolDone(int which, int tenths) {
      int best = this.poolBest(which);
      if (which >= 0 && which < 3 && tenths > 0 && (best == 0 || tenths < best)) {
         int[] all = {this.poolBest(0), this.poolBest(1), this.poolBest(2)};
         all[which] = tenths;
         this.poolBest = all;
         this.save();
      }
   }

   public int sportsBest(int sport) {
      return this.sportsBest == null || sport >= this.sportsBest.length ? 0 : this.sportsBest[sport];
   }

   public void setSportsBest(int sport, int value) {
      int[] all = new int[5];
      for (int i = 0; i < all.length; i++) {
         all[i] = this.sportsBest(i);
      }

      all[sport] = value;
      this.sportsBest = all;
      this.save();
   }

   public int kartLap(int place) {
      return this.kartLaps == null || place >= this.kartLaps.length ? 0 : this.kartLaps[place];
   }

   /** A lap in hundredths of a second; kept if it is the best one there. */
   public void kartLap(int place, int time) {
      int best = this.kartLap(place);
      if (time > 0 && (best == 0 || time < best)) {
         int[] all = {this.kartLap(0), this.kartLap(1), this.kartLap(2)};
         all[place] = time;
         this.kartLaps = all;
         this.save();
      }
   }

   public int kartModel() {
      return Math.max(0, Math.min(2, this.kartModel));
   }

   public int kartPlace() {
      return Math.max(0, Math.min(2, this.kartPlace));
   }

   public boolean kartAuto() {
      return this.kartAuto;
   }

   public boolean kartHelp() {
      return this.kartHelp;
   }

   public void setKart(int model, int place, boolean auto, boolean help) {
      this.kartHelp = help;
      this.kartModel = model;
      this.kartPlace = place;
      this.kartAuto = auto;
      this.save();
   }

   public int golfLessons() {
      return this.golfLessons;
   }

   public void golfLesson(int which) {
      if ((this.golfLessons & 1 << which) == 0) {
         this.golfLessons |= 1 << which;
         this.save();
      }
   }

   /** When the inbox of TokTok was last looked at. */
   public long inboxSeen() {
      return this.inboxSeen;
   }

   public void setInboxSeen(long at) {
      this.inboxSeen = at;
      this.save();
   }

   public int poolMusic() {
      return Math.max(0, Math.min(10, this.poolMusic));
   }

   /** {@code keep} also writes it to the settings file (not on every step of a drag). */
   public void setPoolMusic(int volume, boolean keep) {
      this.poolMusic = Math.max(0, Math.min(10, volume));
      if (keep) {
         this.save();
      }
   }

   /** Off, or back to as loud as it was. */
   public synchronized void switchPoolMusic() {
      int loud = this.poolMusic();
      if (loud > 0) {
         this.poolMusicBefore = loud;
      }

      this.setPoolMusic(loud > 0 ? 0 : this.poolMusicBefore, true);
   }

   public boolean blurBackground() {
      return !this.sharpBackground;
   }

   public void setBlurBackground(boolean on) {
      this.sharpBackground = !on;
      this.save();
   }

   /** Where the player wants the lens of a video call. */
   public synchronized dev.ossphone.render.SelfieAngle selfieAngle() {
      if (this.selfieAngle == null) {
         this.selfieAngle = dev.ossphone.render.SelfieAngle.of(this.selfie);
      }

      return this.selfieAngle;
   }

   /** Takes effect at once; {@code keep} also writes it to the settings file (not on every step of a drag). */
   public synchronized void setSelfieAngle(dev.ossphone.render.SelfieAngle angle, boolean keep) {
      this.selfieAngle = angle;
      this.selfie = angle.equals(dev.ossphone.render.SelfieAngle.USUAL) ? null : angle.numbers();
      if (keep) {
         this.save();
      }
   }

   /** How the player wants to hold the phone. */
   public synchronized dev.ossphone.render.Hold.Way way(boolean side) {
      if (this.ways == null) {
         this.ways = new dev.ossphone.render.Hold.Way[]{dev.ossphone.render.Hold.Way.of(this.upright), dev.ossphone.render.Hold.Way.of(this.sideways)};
      }

      return this.ways[side ? 1 : 0];
   }

   public synchronized java.util.List<java.util.List<String>> home() {
      return this.home == null ? java.util.List.of() : java.util.List.copyOf(this.home);
   }

   /** How much of the view the zoomed screen covers, 1 from edge to edge. */
   public synchronized float cover(boolean side) {
      Float c = side ? this.coverSideways : this.coverUpright;
      float usual = side ? dev.ossphone.render.Hold.USUAL_COVER_SIDEWAYS : dev.ossphone.render.Hold.USUAL_COVER;
      return c == null || !Float.isFinite(c) ? usual : Math.max(dev.ossphone.render.Hold.LEAST_COVER, Math.min(1.0F, c));
   }

   public synchronized boolean hideHeld() {
      return this.hideHeld;
   }

   public synchronized void setHideHeld(boolean on) {
      this.hideHeld = on;
      this.save();
   }

   public synchronized boolean stuck() {
      return this.stuck;
   }

   public synchronized void setStuck(boolean on) {
      this.stuck = on;
      this.save();
   }

   public synchronized dev.ossphone.render.Hold.Spot spot(boolean side) {
      return dev.ossphone.render.Hold.Spot.of(side ? this.spotSideways : this.spotUpright, side);
   }

   /** Takes effect at once; {@code keep} also writes it to the settings file (not on every step of a drag). */
   public synchronized void setSpot(boolean side, dev.ossphone.render.Hold.Spot spot, boolean keep) {
      float[] numbers = spot.equals(dev.ossphone.render.Hold.Spot.usual(side)) ? null : spot.numbers();
      if (side) {
         this.spotSideways = numbers;
      } else {
         this.spotUpright = numbers;
      }

      if (keep) {
         this.save();
      }
   }

   /** Null: the usual. */
   public synchronized void setCover(boolean side, Float c, boolean keep) {
      if (side) {
         this.coverSideways = c;
      } else {
         this.coverUpright = c;
      }

      if (keep) {
         this.save();
      }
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

   public synchronized java.util.List<String> recentEmoji() {
      return this.recentEmoji == null ? java.util.List.of() : java.util.List.copyOf(this.recentEmoji);
   }

   public synchronized void usedEmoji(String emoji) {
      java.util.List<String> now = new java.util.ArrayList<>(this.recentEmoji());
      if (!now.isEmpty() && now.get(0).equals(emoji)) {
         return;
      }

      now.remove(emoji);
      now.add(0, emoji);
      this.recentEmoji = now.size() > 40 ? new java.util.ArrayList<>(now.subList(0, 40)) : now;
      this.save();
   }

   public int callQuality() {
      return Math.max(0, Math.min(2, this.callQuality));
   }

   public void setCallQuality(int quality) {
      this.callQuality = Math.max(0, Math.min(2, quality));
      this.save();
   }

   public int tiktokQuality() {
      return Math.max(0, Math.min(2, this.tiktokQuality));
   }

   public void setTiktokQuality(int quality) {
      this.tiktokQuality = Math.max(0, Math.min(2, quality));
      this.save();
   }

   public int sportsQuality() {
      return Math.max(0, Math.min(2, this.sportsQuality));
   }

   public void setSportsQuality(int quality) {
      this.sportsQuality = Math.max(0, Math.min(2, quality));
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

   /** The painted wallpaper of the lock or the home screen. */
   public int wallpaper(boolean lock) {
      return Math.floorMod(lock && this.ownLock ? this.lockWallpaper : this.wallpaper, 3);
   }

   public int wallpaper() {
      return this.wallpaper(false);
   }

   /** The file of a picture as wallpaper; the lock screen's own, or the home screen's (which the lock screen may share). */
   public Path customWallpaperFile(boolean lock) {
      return FabricLoader.getInstance().getConfigDir().resolve(lock && this.ownLock ? "ossphone-wallpaper-lock.png" : "ossphone-wallpaper.png");
   }

   public boolean customWallpaper(boolean lock) {
      return (lock && this.ownLock ? this.lockCustom : this.customWallpaper) && Files.exists(this.customWallpaperFile(lock));
   }

   /** Different for every wallpaper there was, so the phone knows when to load it again. */
   public long wallpaperKey(boolean lock) {
      return this.customWallpaper(lock) ? -1L - (lock && this.ownLock ? this.lockStamp : this.wallpaperStamp) : this.wallpaper(lock);
   }

   /** From now on a change of the home screen leaves the lock screen as it is. */
   private void splitLock() throws IOException {
      if (this.ownLock) {
         return;
      }

      boolean custom = this.customWallpaper(true);
      Path home = this.customWallpaperFile(false);
      this.ownLock = true;
      this.lockWallpaper = this.wallpaper;
      this.lockCustom = custom;
      this.lockStamp = this.wallpaperStamp;
      if (custom) {
         try {
            Files.copy(home, this.customWallpaperFile(true), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
         } catch (IOException e) {
            this.ownLock = false;
            throw e;
         }
      }
   }

   /** Any thread: makes a picture the wallpaper of one screen or both (cropped to the screen and saved). */
   public synchronized void setCustomWallpaper(java.awt.image.BufferedImage picture, boolean lock, boolean home) throws IOException {
      java.awt.image.BufferedImage fitted = dev.ossphone.os.Wallpapers.fit(picture, 1024, 2184);
      long stamp = Math.max(System.currentTimeMillis(), Math.max(this.wallpaperStamp, this.lockStamp) + 1L);
      if (lock && home) {
         this.ownLock = false;
      } else {
         this.splitLock();
      }

      javax.imageio.ImageIO.write(fitted, "png", this.customWallpaperFile(!home).toFile());
      if (home) {
         this.customWallpaper = true;
         this.wallpaperStamp = stamp;
      } else {
         this.lockCustom = true;
         this.lockStamp = stamp;
      }

      this.save();
   }

   public synchronized void setWallpaper(int wallpaper, boolean lock, boolean home) {
      if (lock && home) {
         this.ownLock = false;
      } else {
         try {
            this.splitLock();
         } catch (IOException e) {
            OssPhone.LOGGER.warn("Could not give the lock screen its own wallpaper", e);
            return;
         }
      }

      if (home) {
         this.customWallpaper = false;
         this.wallpaper = Math.floorMod(wallpaper, 3);
      } else {
         this.lockCustom = false;
         this.lockWallpaper = Math.floorMod(wallpaper, 3);
      }

      this.save();
   }

   public boolean installed(String id) {
      return DEFAULT_APPS.contains(id) || this.installed != null && this.installed.contains(id);
   }

   public void setInstalled(String id, boolean on) {
      if (DEFAULT_APPS.contains(id)) {
         return;
      }

      if (this.installed == null) {
         this.installed = new java.util.ArrayList<>();
      }

      this.installed.remove(id);
      if (on) {
         this.installed.add(id);
      }

      this.save();
   }
}
