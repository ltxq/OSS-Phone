package dev.ossphone.os.apps;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.ossphone.SafeFile;
import dev.ossphone.beat.Acts;
import dev.ossphone.beat.Chart;
import dev.ossphone.beat.Mod;
import dev.ossphone.beat.Mods;
import dev.ossphone.beat.Play;
import dev.ossphone.beat.Rooms;
import dev.ossphone.beat.Shelf;
import dev.ossphone.beat.Skin;
import dev.ossphone.beat.Tempo;
import dev.ossphone.music.BeatSound;
import dev.ossphone.music.MusicPlayer;
import dev.ossphone.os.Device;
import dev.ossphone.os.Hits;
import dev.ossphone.os.Icons;
import dev.ossphone.os.Keys;
import dev.ossphone.os.Lang;
import dev.ossphone.os.Menu;
import dev.ossphone.os.PhoneApp;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** NiaMania: press the keys as the notes of a song come down to the line. The songs are files the player puts in. */
public final class BeatApp implements PhoneApp {
   static final Color GROUND = new Color(0x1A0B24);
   private static final Color SOFT = new Color(0xC9A9DE);
   static final Color PLATE = new Color(0x34184A);
   private static final Color RAISED = new Color(0x4A2466);
   private static final Color PINK = new Color(0xFF3D7F);
   static final Color SUN = new Color(0xFFC93D);
   private static final Color[] MARKS = {new Color(0xFF7FAA), SUN, new Color(0x7DF0A2), new Color(0x8FB4FF), new Color(0x9A86AA)};
   private static final String[] WORDS = {"PERFECT", "GREAT", "GOOD", "OK", "MISS"};
   private static final String[] SHAPES = {"Slanted", "Bar", "Circle", "Diamond", "Arrow"};
   private static final String[] SURFACES = {"Flat", "Shiny", "Outline"};
   private static final String[] PAINTS = {"Stage", "Sky", "Candy", "White", "Rainbow"};
   private static final String[] FLASHES = {"Ripple", "Beam", "Off"};
   /** Outer lanes, inner lanes, the one in the middle. */
   private static final Color[][] SETS = {
      {PINK, SUN, new Color(0x8FE3FF)}, {new Color(0x46D7F2), new Color(0xF2C14E), new Color(0xA98BFF)},
      {new Color(0xFF9EC4), new Color(0xB9A6FF), new Color(0xFFE1A6)}, {Color.WHITE, new Color(0xC9C3D4), new Color(0xFFE27A)}
   };
   /** How far a slanted thing leans, for each point of its height. */
   private static final float LEAN = 0.176F;
   private static final BeatLetters LETTERS = new BeatLetters();
   /** The usual keys for one to nine lanes. */
   private static final String[] USUAL = {" ", "FJ", "F J", "DFJK", "DF JK", "SDFJKL", "SDF JKL", "ASDFJKL;", "ASDF JKL;"};
   private static final float LINE = 890.0F;
   private static final float LIST = 302.0F;
   private static final float ROW = 122.0F;
   /** So high is what stands below the last song. */
   private static final float MORE = 186.0F;
   private static final String SONGS = "https://osu.ppy.sh/beatmapsets?m=3";
   /** Quiet before the first note, and when a pause ends. */
   private static final double LEAD = 2200.0;
   private static final long FALL_NANOS = 1_150_000_000L;
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
   private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> Thread.ofPlatform().daemon(true).name("ossphone-beat").unstarted(r));

   private static final String[] SORTS = {"Name", "Artist", "Easiest first", "Just played", "Just added"};
   /** From one row that is slid to the next. */
   private static final float SLIDE = 94.0F;

   private enum Page { SHELF, SONG, MODS, PLAY, SETTINGS, SKINS, ROOMS, MAKE, ROOM, GUIDE }

   private enum Stage { WAITS, RUNS, PAUSED, FALLS, OVER }

   private static final class Saved {
      /** Before 0.9.1 the speed, the volume and the click had few steps: only read when the finer ones are not there. */
      int speed = 5;
      int volume = 8;
      boolean ticks;
      /** 1 to 15. */
      double pace;
      /** 0 to 100. */
      int loud = -1;
      int click = -1;
      int delay;
      /** How dark what is behind the song is made, in percent, and whether its video is played. */
      int dark = 60;
      boolean still;
      int shape;
      int surface;
      int paint;
      int size = 100;
      int flash;
      /** The skin's id, or empty for the look of our own. */
      String skin = "";
      Map<String, String> keys = new HashMap<>();
      int sort;
      /** Only songs with so many lanes, or 0. */
      int only;
      Set<String> loved = new HashSet<>();
      String mods = "";
      /** When a song was played last. */
      Map<String, Long> played = new HashMap<>();
   }

   final Hits hits = new Hits();
   private final BeatSound sound = new BeatSound();
   /** The song of the room that is heard now, by its key; empty: none. */
   private String heard = "";
   /** The one that was tapped to be heard; empty: the one that is up next. */
   private String asked = "";
   private boolean quiet;
   private volatile boolean shown = true;
   private Shelf shelf;
   private Saved saved;
   private Page page = Page.SHELF;
   private Page before = Page.SHELF;
   private Shelf.Song song;
   private Shelf.Level level;
   private Play play;
   private Stage stage = Stage.WAITS;
   private boolean record;
   /** Everything that was pressed in this go, for others who look on; and up to where what was let pass by is counted. */
   private Acts acts = new Acts();
   private double stepped;
   /** Somebody else plays, and is looked at. */
   private BeatSeat seat;
   private Mods mods;
   private Tempo tempo = Tempo.PLAIN;
   private final BeatModsPage modsPage = new BeatModsPage(this);
   private final BeatVeil veil = new BeatVeil();
   private final BeatStamps stamps = new BeatStamps();
   /** How wide a letter of a size is. */
   private final Map<Object, Float> wide = new java.util.HashMap<>();

   // What their pictures depend on.
   private record Head(int lane, int lanes, float w, int shape, int surface, int paint, int size) {
   }

   private record Burst(Head of, int step) {
   }

   private record Glow(Color look, float w) {
   }

   private record Key(Head of, char letter, boolean on) {
   }

   private record Words(String text, float size, Color ink) {
   }
   /** When it was lost. */
   private long fellAt;
   /** The song's beats, where something is played to them, and the one that was last. */
   private double[] pulses = new double[0];
   private int pulse;
   /** How fast the song runs to follow the player, how far off they were lately, and when that was looked at. */
   private double follows = 1.0;
   private double strays;
   private int strayed;
   private long followedAt;
   private volatile String note = "";
   private volatile long noteAt;
   private final java.util.concurrent.atomic.AtomicInteger busy = new java.util.concurrent.atomic.AtomicInteger();
   private volatile int revision;
   /** Where the song is while it does not run. */
   private double stood;
   private double resumeAt;
   private final boolean[] down = new boolean[9];
   private final long[] flash = new long[9];
   private int mouseLane = -1;
   private final Map<Path, BufferedImage> small = new ConcurrentHashMap<>();
   private volatile BufferedImage large;
   private volatile Path largeOf;
   /** Behind the lanes: the picture dimmed, as large as it is drawn. */
   private BufferedImage back;
   private BufferedImage backOf;
   private float scroll;
   private float most;
   private float pressY;
   private float pressScroll;
   private boolean moved;

   /** A line to slide on; {@code to} gets 0 to 1. */
   private record Track(float x, float y, float h, java.util.function.DoubleConsumer to) {
   }

   private static final float TRACK_X = 96.0F;
   private static final String[] ONOFF = {"Off", "On"};
   private static final float TRACK_W = 320.0F;
   private final List<Track> tracks = new java.util.ArrayList<>();
   private Track sliding;
   /** So far to the side the lines to slide on are drawn. */
   private float beside;
   /** The look the lanes were laid out for. */
   private String laidOf = "";
   private boolean typing;
   private long clickedAt;
   private String query = "";
   private boolean onlyLoved;
   /** Of the open song only these, or 0. */
   private int songLanes;
   private int setLanes = 4;
   private int setting = -1;
   private float top;
   private volatile List<Skin.Info> skins = List.of();
   /** The skin for so many lanes; null while it is not read, or none is chosen. */
   private volatile Skin.Stage look;
   private volatile String lookOf = "";
   private volatile boolean reading;
   private boolean waits;
   /** How wide the screen is: in the whole window more than the phone. */
   private int w = PhoneOS.W;
   /** Where a page of the phone's width begins in it. */
   private float off;
   /** The song's picture as large as the window. */
   private volatile BufferedImage broad;
   private volatile String broadOf = "";
   private Chart barsOf;
   private double[] bars = new double[0];
   private int hundreds;
   private int bursts;
   private long burstAt;
   private float[] laneX = new float[0];
   private float[] laneW = new float[0];
   private float line = LINE;
   /** Where the skin has the lower edge of its screen. */
   private float foot = PhoneOS.H;
   /** Points on the screen for one of the skin's own. */
   private float scale = 1.0F;
   /** When a lane was pressed last. */
   private final long[] litAt = new long[9];
   private long watchedAt;
   /** The rooms where others play along; something else in checks. */
   public static java.util.function.Supplier<Rooms> source = () -> dev.ossphone.comms.Comms.get().rooms();
   /** What is played now is played in the room. */
   private boolean online;
   /** The last song of the room that this app has seen begin. */
   private int round;
   /** A song is looked for to put it in the room's line. */
   private boolean picking;
   private String roomName = "";
   private String roomWord = "";
   private String askWord = "";
   private Rooms.Card asks;
   /** 0: the name of a new room, 1: its password, 2: the password of the one to go into. */
   private int writing = -1;
   private long backAt;

   // ------------------------------------------------------------------ life

   private Shelf shelf() {
      if (this.shelf == null) {
         this.shelf = new Shelf(Device.get().dataDir().resolve("niamania"));
         this.work(() -> {
            this.shelf.scan();
            this.skins = Skin.list(skinDir());
         });
      }

      return this.shelf;
   }

   private void work(Runnable what) {
      this.busy.incrementAndGet();
      WORKER.execute(() -> {
         try {
            what.run();
         } catch (RuntimeException e) {
            this.say("That did not work");
         } finally {
            this.busy.decrementAndGet();
            this.revision++;
         }
      });
   }

   private void say(String text) {
      this.note = text;
      this.noteAt = System.nanoTime();
      this.revision++;
   }

   private static Path file() {
      return Device.get().dataDir().resolve("niamania").resolve("settings.json");
   }

   private static Path skinDir() {
      return Device.get().dataDir().resolve("niamania").resolve("skins");
   }

   private Saved cfg() {
      if (this.saved == null) {
         this.saved = SafeFile.read(file(), t -> GSON.fromJson(t, Saved.class));
         this.saved = this.saved == null ? new Saved() : this.saved;
         this.saved.keys = this.saved.keys == null ? new HashMap<>() : this.saved.keys;
         this.saved.pace = this.saved.pace >= 1.0 ? Math.min(15.0, this.saved.pace) : Math.max(1, Math.min(10, this.saved.speed));
         this.saved.delay = Math.max(-300, Math.min(300, this.saved.delay));
         this.saved.loud = Math.max(0, Math.min(100, this.saved.loud < 0 ? this.saved.volume * 10 : this.saved.loud));
         this.saved.click = Math.max(0, Math.min(100, this.saved.click < 0 ? this.saved.ticks ? 50 : 0 : this.saved.click));
         this.saved.sort = Math.floorMod(this.saved.sort, SORTS.length);
         this.saved.loved = this.saved.loved == null ? new HashSet<>() : this.saved.loved;
         this.saved.played = this.saved.played == null ? new HashMap<>() : this.saved.played;
         this.saved.shape = Math.floorMod(this.saved.shape, SHAPES.length);
         this.saved.surface = Math.floorMod(this.saved.surface, SURFACES.length);
         this.saved.paint = Math.floorMod(this.saved.paint, PAINTS.length);
         this.saved.flash = Math.floorMod(this.saved.flash, FLASHES.length);
         this.saved.size = Math.max(50, Math.min(150, this.saved.size));
         this.saved.skin = this.saved.skin == null ? "" : this.saved.skin;
         this.sound.volume(this.saved.loud / 100.0F);
      }

      return this.saved;
   }

   private void save() {
      try {
         Files.createDirectories(file().getParent());
         SafeFile.write(file(), GSON.toJson(this.cfg()));
      } catch (IOException | RuntimeException e) {
         // It counts until the game is closed.
      }
   }

   /** What is chosen for the next go. */
   Mods mods() {
      if (this.mods == null) {
         this.mods = Mods.read(this.cfg().mods);
      }

      return this.mods;
   }

   void keepMods() {
      this.cfg().mods = this.mods().toString();
      this.save();
      this.revision++;
   }

   private String keysOf(int lanes) {
      String own = this.cfg().keys.get(String.valueOf(lanes));
      return own != null && own.length() == lanes ? own : USUAL[lanes - 1];
   }

   @Override
   public void opened(PhoneOS os) {
      this.shown = true;
      this.shelf();
      this.cfg();
      if (this.page == Page.SONG) {
         this.listen();
      }
   }

   @Override
   public void hidden() {
      this.shown = false;
      this.heard = "";
      if (this.online) {
         this.giveUp();
      }

      this.lookAway();
      this.pause();
      if (this.page != Page.PLAY) {
         this.sound.stop();
      }
   }

   /** The game has the whole window. */
   private boolean roomy() {
      return this.w > PhoneOS.W && this.page == Page.PLAY;
   }

   private String want(int lanes) {
      String id = this.cfg().skin;
      return id.isEmpty() ? "" : id + "/" + lanes + (this.roomy() ? "/all" : "");
   }

   /** Has the skin read for so many lanes. True when that is done, or none is needed. */
   private boolean ready(int lanes) {
      String id = this.cfg().skin;
      boolean all = this.roomy();
      String want = this.want(lanes);
      if (this.lookOf.equals(want)) {
         return true;
      }

      if (id.isEmpty()) {
         this.look = null;
         this.lookOf = "";
         return true;
      }

      if (!this.reading) {
         this.reading = true;
         WORKER.execute(() -> {
            Skin.Stage got = null;
            try {
               // Only a name of our own making.
               got = id.matches("[0-9a-f]{32}") ? Skin.stage(skinDir().resolve(id + ".osk"), lanes, all) : null;
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
               this.say("This skin can't be read");
            }

            if (got != null && !got.any()) {
               // Made for something else, or for another number of lanes.
               got = null;
               if (this.page != Page.PLAY) {
                  this.say(Lang.f("This skin has no look for {} lanes", lanes));
               }
            }

            this.look = got;
            this.lookOf = want;
            this.reading = false;
            this.revision++;
         });
      }

      return false;
   }

   /** The skin as it was read last may be for another number of lanes, until the right one is there. */
   private Skin.Stage fits(int lanes) {
      Skin.Stage s = this.look;
      return s != null && s.lanes.size() == lanes ? s : null;
   }

   /** Where the lanes are. */
   private void lay(int lanes) {
      this.laidOf = this.lookOf;
      this.laneX = new float[lanes];
      this.laneW = new float[lanes];
      Skin.Stage s = this.fits(this.laneX.length);
      if (s == null || s.lanes.size() != lanes) {
         boolean roomy = this.roomy();
         float w = roomy ? Math.min(124.0F, 900.0F / lanes) : Math.min(112.0F, 488.0F / lanes);
         for (int i = 0; i < lanes; i++) {
            this.laneW[i] = w;
            this.laneX[i] = ((roomy ? this.w : PhoneOS.W) - w * lanes) * 0.5F + i * w;
         }

         this.line = LINE;
         this.foot = PhoneOS.H;
         this.scale = 1.0F;
         return;
      }

      if (this.roomy()) {
         // All as the skin has it: its screen is 480 high, and so is the window.
         this.scale = PhoneOS.H / 480.0F;
         this.line = s.line * this.scale;
         this.foot = PhoneOS.H;
         this.place(s, Math.max(0.0F, Math.min(this.w - s.width * this.scale, s.start * this.scale)));
         return;
      }

      // As wide as the phone, but with the line no higher than two thirds down; measured from the bottom like the keys.
      this.scale = Math.min(488.0F / s.width, s.line >= 479.0F ? 9.0F : 360.0F / (480.0F - s.line));
      this.line = Math.min(950.0F, PhoneOS.H - (480.0F - s.line) * this.scale);
      // Keys are drawn to fit the line: if that had to go up, so do they.
      this.foot = this.line + (480.0F - s.line) * this.scale;
      this.place(s, (PhoneOS.W - s.width * this.scale) * 0.5F);
   }

   private void place(Skin.Stage s, float x) {
      for (int i = 0; i < this.laneX.length; i++) {
         x += s.lanes.get(i).gap * this.scale;
         this.laneX[i] = x;
         this.laneW[i] = s.lanes.get(i).width * this.scale;
         x += this.laneW[i];
      }
   }

   @Override
   public boolean quit(PhoneOS os) {
      if (source.get().state() != Rooms.State.OUT) {
         source.get().leave();
      }

      this.sound.close();
      return true;
   }

   @Override
   public void rest() {
      this.heard = "";
      this.look = null;
      this.lookOf = "";
      this.sound.close();
      this.small.clear();
      this.back = null;
      this.front = null;
      this.over = null;
      this.overOf = null;
      this.mixed = null;
      this.spare = null;
      this.broad = null;
      this.broadOf = "";
   }

   /** The middle of the lanes. */
   private float mid() {
      int n = this.laneX.length;
      return !this.roomy() || n == 0 ? PhoneOS.W * 0.5F : (this.laneX[0] + this.laneX[n - 1] + this.laneW[n - 1]) * 0.5F;
   }

   private BufferedImage broad() {
      Shelf.Song s = this.seat != null && this.seat.blank ? null : this.song;
      if (s == null) {
         return null;
      }

      int w = this.w;
      String want = w + " " + s.dir();
      if (!want.equals(this.broadOf)) {
         this.broad = null;
         this.broadOf = want;
         WORKER.execute(() -> {
            BufferedImage p = want.equals(this.broadOf) ? Shelf.picture(s, w, PhoneOS.H) : null;
            if (want.equals(this.broadOf)) {
               this.broad = p;
               this.revision++;
            }
         });
      }

      return this.broad;
   }

   @Override
   public boolean canFull() {
      return true;
   }

   @Override
   public float fullScale(int w, int h) {
      return h / (float)PhoneOS.H;
   }

   @Override
   public void background(PhoneOS os) {
      long now = System.nanoTime();
      if (now - this.watchedAt > 1_000_000_000L) {
         this.watchedAt = now;
         this.sound.watch();
      }
   }

   // ------------------------------------------------------------------ playing

   /** A little of the song, while it is chosen. */
   private void listen() {
      MusicPlayer.get().pause();
      Shelf.Level l = this.song.levels().get(0);
      this.sound.load(l.music());
      this.sound.film(null, 0.0);
      this.sound.play(l.preview() > 0 ? l.preview() : l.length() * 0.4);
   }

   /** Out of a song that others still play. */
   private void giveUp() {
      if (this.play != null) {
         source.get().live(this.play.score(), this.play.exact(), this.play.combo, true, this.acts, this.stepped);
      }

      this.online = false;
      this.sound.stop();
      this.play = null;
      this.page = Page.ROOM;
      this.scroll = 0.0F;
      java.util.Arrays.fill(this.down, false);
      this.mouseLane = -1;
      this.revision++;
   }

   private static boolean seen(Rooms r, Rooms.Person p) {
      return r.now() != null && r.goes() && p.plays && !p.over && p.id != r.me();
   }

   /** Somebody in the room plays: from here on it is seen how. */
   private void lookOn(int id) {
      Rooms r = source.get();
      // From one to another in the same song: it goes on sounding.
      boolean on = this.seat != null && this.page == Page.PLAY && this.stage == Stage.RUNS;
      if (this.online) {
         this.giveUp();
      }

      Rooms.Seat s = r.watch(id);
      if (s == null) {
         return;
      }

      Mods m = Mods.read(s.song.mods());
      Shelf.Level l = this.shelf.read() ? this.shelf.level(s.song.key()) : null;
      Play p = null;
      try {
         p = l == null ? null : Shelf.play(l, m);
      } catch (IOException | RuntimeException e) {
         // Then only what is pressed is to be seen.
      }

      boolean blank = p == null;
      if (on && this.seat.blank == blank) {
         this.play = blank ? Play.shown(s.song.lanes(), m) : p;
         this.seat = new BeatSeat(s, blank, this.play.chart.lanes);
         java.util.Arrays.fill(this.down, false);
         this.veil.reset();
         return;
      }

      this.picking = false;
      this.typing = false;
      this.setting = -1;
      this.scroll = 0.0F;
      this.seat = new BeatSeat(s, blank, blank ? s.song.lanes() : p.chart.lanes);
      if (blank) {
         this.sound.stop();
         this.largeOf = null;
         this.large = null;
         this.begin(Play.shown(s.song.lanes(), m), BeatSeat.tempo(m));
      } else {
         this.song = this.shelf.song(l);
         this.picture(this.song);
         this.level = l;
         MusicPlayer.get().pause();
         this.begin(p, p.mods.tempo(p.chart));
         this.sound.load(l.music(), this.tempo, p.mods.keepsPitch(), p.mods.has(Mod.NIGHTCORE) ? this.pulses : null);
         this.film(l);
      }
   }

   private void lookAway() {
      if (this.seat != null) {
         source.get().watch(0);
         this.seat = null;
         this.sound.stop();
         this.play = null;
         this.page = Page.ROOM;
         this.scroll = 0.0F;
         java.util.Arrays.fill(this.down, false);
         this.revision++;
      }
   }

   /** The next one who plays, to the left or the right. */
   private void lookBeside(int by) {
      Rooms r = source.get();
      List<Rooms.Person> all = r.people().stream().filter(p -> seen(r, p)).toList();
      if (all.isEmpty()) {
         return;
      }

      int i = 0;
      while (i < all.size() && all.get(i).id != this.seat.of.id) {
         i++;
      }

      int to = i == all.size() ? 0 : Math.floorMod(i + by, all.size());
      if (to != i) {
         this.lookOn(all.get(to).id);
      }
   }

   private void lookStep() {
      BeatSeat s = this.seat;
      if (this.stage == Stage.WAITS) {
         double to = s.target(this.tempo.rate(Math.max(0.0, this.stood)));
         if (!this.ready(this.play.chart.lanes) || Double.isNaN(to)) {
            return;
         }

         if (this.waits && s.ended(this.stood)) {
            this.say("That player stopped playing");
            this.lookAway();
            return;
         }

         if (!s.blank && this.sound.state() == BeatSound.State.FAILED) {
            this.say("The song's sound can't be played");
            this.lookAway();
            return;
         }

         if (this.waits && (s.blank || this.sound.state() == BeatSound.State.READY || this.sound.state() == BeatSound.State.PLAYING)) {
            if (this.back == null || !s.blank && this.stood < 0.0) {
               this.back = null;
               this.lay(this.play.chart.lanes);
            }

            this.waits = false;
            this.stood = to;
            if (!s.blank) {
               this.sound.play(to);
               return;
            }
         }

         if (s.blank || this.sound.state() == BeatSound.State.PLAYING) {
            this.stage = Stage.RUNS;
         }
      }

      if (this.stage != Stage.RUNS) {
         return;
      }

      if (s.blank) {
         s.run(this.tempo.from());
      }

      double now = this.now(System.nanoTime());
      s.feed(this.play, now, this.tempo, this.down, lane -> {
         this.flash[lane] = System.nanoTime();
         this.click();
      });
      if (!s.blank) {
         this.sounds(now);
      }

      if (this.play.failed()) {
         this.fall(now);
      } else if (s.blank ? s.ended(now) : this.play.over() && now > this.play.chart.length() + 1000.0) {
         this.stage = Stage.OVER;
         this.stood = now;
         java.util.Arrays.fill(this.down, false);
      } else if (!this.play.over() && s.ended(now)) {
         this.say("That player stopped playing");
         this.lookAway();
      } else if (!this.play.over() && s.starved(now) || s.target(this.rate(now)) - now > 6000.0) {
         // Their line is slow: it goes on when there is something to be seen again.
         this.stood = now;
         this.sound.stop();
         this.stage = Stage.WAITS;
         this.waits = true;
      }
   }

   private void fall(double now) {
      this.stood = now;
      this.stage = Stage.FALLS;
      this.fellAt = System.nanoTime();
      this.sound.fall(FALL_NANOS / 1.0E9);
      java.util.Arrays.fill(this.down, false);
      this.mouseLane = -1;
   }

   /** What happened in the room since the last picture. */
   private void follow() {
      Rooms r = source.get();
      String why = r.problem();
      if (!why.isEmpty()) {
         this.say(why);
         this.picking = false;
         if (this.online) {
            this.giveUp();
         }

         this.lookAway();
         if (this.page == Page.ROOM) {
            this.page = Page.ROOMS;
            this.scroll = 0.0F;
         }
      }

      if (r.state() != Rooms.State.IN) {
         this.round = 0;
         return;
      }

      if (this.page == Page.ROOMS || this.page == Page.MAKE) {
         this.page = Page.ROOM;
         this.scroll = 0.0F;
         this.writing = -1;
      }

      List<Rooms.Song> next = r.songs();
      if (this.shelf.read()) {
         r.has(!next.isEmpty() && this.shelf.level(next.get(0).key()) != null);
      }

      Rooms.Song now = r.now();
      if (now != null && r.round() != this.round) {
         this.round = r.round();
         this.lookAway();
         Shelf.Level l = this.shelf.level(now.key());
         if (l != null && !r.goes() && r.table().stream().anyMatch(p -> p.id == r.me())) {
            this.song = this.shelf.song(l);
            this.picture(this.song);
            this.picking = false;
            this.typing = false;
            this.setting = -1;
            this.begin(l, Mods.read(now.mods()));
            this.online = this.page == Page.PLAY && this.play != null;
         }
      }
   }

   /** In a room, between two songs: the one that is up next is heard from its middle, if it is here. */
   private void sample() {
      if (!this.shown) {
         return;
      }

      Rooms r = source.get();
      if (this.page != Page.ROOM || r.state() != Rooms.State.IN) {
         // A page that plays something itself has already put it on.
         if (!this.heard.isEmpty() && (this.page == Page.ROOMS || this.page == Page.MAKE || this.page == Page.SHELF)) {
            this.sound.stop();
         }

         this.heard = "";
         return;
      }

      List<Rooms.Song> next = r.songs();
      if (next.stream().noneMatch(s -> s.key().equals(this.asked))) {
         this.asked = "";
      }

      String want = this.quiet || r.now() != null || next.isEmpty() ? "" : this.asked.isEmpty() ? next.get(0).key() : this.asked;
      Shelf.Level l = want.isEmpty() || !this.shelf.read() ? null : this.shelf.level(want);
      if (l == null) {
         if (!this.heard.isEmpty()) {
            this.heard = "";
            this.sound.stop();
         }

         return;
      }

      boolean other = !this.heard.equals(want);
      if (other) {
         this.heard = want;
         MusicPlayer.get().pause();
         this.sound.load(l.music());
      }

      if (other || this.sound.state() == BeatSound.State.PLAYING && this.sound.at(System.nanoTime()) > l.length() + 1000.0) {
         this.sound.play(l.length() * 0.5);
      }
   }

   /** A song in the room was tapped: it is heard, or no longer. */
   private void hear(String key) {
      this.quiet = this.heard.equals(key);
      this.asked = key;
   }

   private void begin(Shelf.Level l) {
      this.begin(l, this.mods());
   }

   private void begin(Shelf.Level l, Mods with) {
      Play p;
      try {
         p = Shelf.play(l, with);
      } catch (IOException | RuntimeException e) {
         this.say("This song can't be read");
         return;
      }

      MusicPlayer.get().pause();
      this.level = l;
      Mods m = p.mods;
      if (!m.watch()) {
         this.cfg().played.put(this.song.id(), System.currentTimeMillis());
         this.save();
      }

      this.begin(p, m.tempo(p.chart));
      this.sound.load(l.music(), this.tempo, m.keepsPitch(), m.has(Mod.NIGHTCORE) ? this.pulses : null);
      this.film(l);
   }

   private void begin(Play p, Tempo tempo) {
      Mods m = p.mods;
      this.play = p;
      this.tempo = tempo;
      this.page = Page.PLAY;
      this.acts = new Acts();
      this.stepped = Double.NEGATIVE_INFINITY;
      this.stage = Stage.WAITS;
      this.record = false;
      this.back = null;
      java.util.Arrays.fill(this.down, false);
      double first = p.chart.notes.isEmpty() ? 0.0 : p.chart.notes.get(0).at();
      this.stood = Math.min(0.0, first - LEAD * this.tempo.from());
      this.follows = 1.0;
      this.strays = 0.0;
      this.strayed = 0;
      this.hundreds = 0;
      this.burstAt = 0L;
      this.pulse = 0;
      this.pulses = m.has(Mod.NIGHTCORE) || m.has(Mod.MUTED) ? this.play.chart.pulses() : new double[0];
      this.veil.reset();
      this.stamps.clear();
      this.wide.clear();
      this.resumeAt = Double.NEGATIVE_INFINITY;
      java.util.Arrays.fill(this.litAt, 0L);
      // The skin may not be read yet: then the song waits for it.
      this.waits = true;
      this.lay(this.play.chart.lanes);
   }

   private double now(long nanos) {
      if (this.stage != Stage.RUNS) {
         return this.stood;
      }

      if (this.seat != null && this.seat.blank) {
         return this.seat.place();
      }

      double at = this.sound.at(nanos);
      return at - this.cfg().delay * this.sound.rateAt(at);
   }

   /** How fast the song runs there. */
   private double rate(double at) {
      return this.stage == Stage.RUNS && (this.seat == null || !this.seat.blank) ? this.sound.rateAt(at) : this.tempo.rate(at);
   }

   private void pause() {
      if (this.seat != null) {
         this.lookAway();
         return;
      }

      if (this.online) {
         // The others do not wait.
         if (System.nanoTime() - this.backAt < 3_000_000_000L) {
            this.giveUp();
         } else {
            this.backAt = System.nanoTime();
            this.say("Once more to give up");
         }

         return;
      }

      if (this.page == Page.PLAY && (this.stage == Stage.RUNS || this.stage == Stage.WAITS)) {
         // While it winds back after a pause it has not gone on yet.
         this.stood = Math.max(this.now(System.nanoTime()), this.resumeAt);
         this.stage = Stage.PAUSED;
         this.sound.stop();
         java.util.Arrays.fill(this.down, false);
         this.mouseLane = -1;
      }
   }

   private void resume() {
      this.stage = Stage.WAITS;
      this.waits = false;
      this.resumeAt = this.stood;
      this.stood -= LEAD * 0.8 * this.tempo.rate(this.stood);
      this.follows = 1.0;
      this.sound.play(this.stood + this.cfg().delay * this.tempo.rate(this.stood));
   }

   private void leave() {
      if (this.seat != null) {
         this.lookAway();
         return;
      }

      if (this.online) {
         this.giveUp();
         return;
      }

      this.sound.stop();
      this.page = Page.SONG;
      this.play = null;
      this.scroll = 0.0F;
      this.listen();
   }

   private void step() {
      if (this.seat != null && this.stage != Stage.FALLS) {
         this.lookStep();
         return;
      }

      if (this.online && this.waits && this.stage == Stage.WAITS) {
         if (this.sound.state() == BeatSound.State.FAILED) {
            this.say("The song's sound can't be played");
            this.giveUp();
            return;
         }

         if (this.sound.state() == BeatSound.State.READY && this.ready(this.play.chart.lanes)) {
            source.get().set();
         }
      }

      if (this.waits && this.stage == Stage.WAITS && this.ready(this.play.chart.lanes) && (!this.online || source.get().goes())) {
         this.waits = false;
         this.back = null;
         this.lay(this.play.chart.lanes);
         this.sound.play(this.stood);
      }

      if (this.stage == Stage.WAITS && this.sound.state() == BeatSound.State.PLAYING) {
         this.stage = Stage.RUNS;
      }

      if (this.stage == Stage.FALLS && System.nanoTime() - this.fellAt > FALL_NANOS) {
         this.stage = Stage.OVER;
      }

      if (this.stage != Stage.RUNS) {
         return;
      }

      double now = Acts.exact(this.now(System.nanoTime()));
      if (now < this.resumeAt) {
         return;
      }

      this.play.rate(this.rate(now));
      this.play.step(now);
      this.stepped = Math.max(this.stepped, now);
      this.sounds(now);
      if (this.online) {
         source.get().live(this.play.score(), this.play.exact(), this.play.combo, this.play.over(), this.acts, this.stepped);
      }

      if (this.play.failed()) {
         this.fall(now);
      } else if (this.play.over() && now > this.play.chart.length() + 1300.0) {
         this.stage = Stage.OVER;
         this.stood = now;
         this.record = !this.play.watch && this.shelf().done(this.level, this.play);
      }
   }

   /** What mods do to the song on the way. */
   private void sounds(double now) {
      Mods m = this.play.mods;
      if (m.has(Mod.MUTED)) {
         // In steps, so that the page is not asked at every note.
         this.sound.soft(1.0F - Math.min(20, this.play.combo / 5) / 20.0F);
         int i = java.util.Arrays.binarySearch(this.pulses, now);
         int past = i < 0 ? -i - 1 : i + 1;
         if (past > this.pulse && this.play.combo >= 10) {
            Device.get().sound("block.note_block.hat", 0.35F * this.cfg().loud / 100.0F, 0.9F);
         }

         this.pulse = past;
      }

      if (m.has(Mod.ADAPTIVE)) {
         int hit = this.play.marks[0] + this.play.marks[1] + this.play.marks[2] + this.play.marks[3];
         if (hit != this.strayed) {
            this.strayed = hit;
            this.strays += (this.play.lastOff - this.strays) * 0.25;
         }

         long t = System.nanoTime();
         if (t - this.followedAt > 400_000_000L) {
            this.followedAt = t;
            // A player who is 25 ms early all the time makes it a tenth faster in some seconds.
            double to = Math.max(0.5, Math.min(2.0, this.follows * (1.0 - this.strays * 0.0004)));
            if (Math.abs(to - this.follows) > 0.002) {
               this.follows = to;
               this.sound.rate(to);
            }
         }
      }
   }

   private void click() {
      if (this.cfg().click > 0) {
         Device.get().sound("block.note_block.hat", this.cfg().click / 100.0F, 1.4F);
      }
   }

   private void lane(int lane, boolean on, long nanos) {
      if (this.page != Page.PLAY || this.seat != null || lane < 0 || lane >= this.play.chart.lanes || this.down[lane] == on) {
         return;
      }

      this.down[lane] = on;
      double now = Acts.exact(this.now(nanos));
      if (this.stage != Stage.RUNS || this.play.watch || now < this.resumeAt) {
         return;
      }

      if (this.online) {
         if (this.stepped > now) {
            // Pressed just before the last picture, but heard of after it.
            this.acts.add(Acts.STEP, this.stepped);
         }

         this.acts.add(lane * 2 + (on ? 1 : 0), now);
      }

      this.play.rate(this.rate(now));

      if (!on) {
         this.play.up(lane, now);
      } else if (this.play.down(lane, now)) {
         this.flash[lane] = System.nanoTime();
         this.click();
      }
   }

   @Override
   public int[] keys() {
      if (this.page != Page.PLAY || this.seat != null || this.stage == Stage.OVER || this.stage == Stage.PAUSED || this.stage == Stage.FALLS) {
         return null;
      }

      return this.keysOf(this.play.chart.lanes).chars().map(c -> Keys.of((char)c)).toArray();
   }

   @Override
   public void held(int key, boolean on, PhoneOS os) {
      if (this.page == Page.PLAY) {
         String keys = this.keysOf(this.play.chart.lanes);
         for (int i = 0; i < keys.length(); i++) {
            if (Keys.of(keys.charAt(i)) == key) {
               this.lane(i, on, os.clock());
            }
         }
      }
   }

   // ------------------------------------------------------------------ touch

   @Override
   public boolean press(float x, float y, PhoneOS os) {
      x -= this.off;
      this.pressY = y;
      this.pressScroll = this.scroll;
      this.moved = false;
      this.sliding = null;
      if (!this.runs()) {
         for (Track t : this.tracks) {
            if (x >= t.x - 12.0F && x <= t.x + TRACK_W + 12.0F && y >= t.y && y < t.y + t.h) {
               this.sliding = t;
               this.slide(x);
               return true;
            }
         }
      }

      if (this.page == Page.PLAY && (this.stage == Stage.RUNS || this.stage == Stage.WAITS)) {
         if (this.hits.press(x, y)) {
            return true;
         }

         int lane = -1;
         for (int i = 0; i < this.laneX.length; i++) {
            if (x >= this.laneX[i] && x < this.laneX[i] + this.laneW[i]) {
               lane = i;
            }
         }

         if (y > 150.0F && lane >= 0) {
            this.mouseLane = lane;
            this.lane(lane, true, os.clock());
         }
      }

      return true;
   }

   @Override
   public void drag(float x, float y, PhoneOS os) {
      x -= this.off;
      if (this.sliding != null) {
         this.slide(x);
      } else if (this.page != Page.PLAY) {
         if (Math.abs(y - this.pressY) > 9.0F) {
            this.moved = true;
         }

         if (this.moved) {
            this.scroll = Math.max(0.0F, Math.min(this.most, this.pressScroll + this.pressY - y));
         }
      }
   }

   @Override
   public void release(float x, float y, PhoneOS os) {
      x -= this.off;
      if (this.sliding != null) {
         this.sliding = null;
         this.save();
      } else if (this.mouseLane >= 0) {
         this.lane(this.mouseLane, false, os.clock());
         this.mouseLane = -1;
      } else if (!this.moved && (this.page != Page.PLAY || this.stage == Stage.PAUSED || this.stage == Stage.OVER)) {
         // The field itself goes on with it.
         this.typing = false;
         this.writing = -1;
         this.revision++;
         this.hits.press(x, y);
      }
   }

   private void slide(float x) {
      this.sliding.to.accept(Math.max(0.0, Math.min(1.0, (x - this.sliding.x) / TRACK_W)));
      this.revision++;
   }

   @Override
   public void scroll(float x, float y, double amount, PhoneOS os) {
      if (this.page != Page.PLAY) {
         this.scroll = Math.max(0.0F, Math.min(this.most, this.scroll + (float)amount * 60.0F));
      }
   }

   @Override
   public Menu menu(float x, float y, PhoneOS os) {
      return this.page == Page.SHELF || this.page == Page.SKINS ? this.hits.menu(x - this.off, y) : null;
   }

   @Override
   public boolean wantsText() {
      return this.page == Page.SETTINGS && this.setting >= 0 || this.searches() || this.writes();
   }

   private boolean writes() {
      return this.writing >= 0 && (this.page == Page.MAKE || this.page == Page.ROOMS);
   }

   private String written(int n) {
      return n == 0 ? this.roomName : n == 1 ? this.roomWord : this.askWord;
   }

   private void write(int n, String text) {
      switch (n) {
         case 0 -> this.roomName = text;
         case 1 -> this.roomWord = text;
         default -> this.askWord = text;
      }

      this.revision++;
   }

   private boolean searches() {
      return this.page == Page.SHELF && this.typing;
   }

   @Override
   public boolean typed(String text, PhoneOS os) {
      if (this.writes()) {
         String now = this.written(this.writing) + text;
         if (now.codePointCount(0, now.length()) <= (this.writing == 0 ? 24 : 40)) {
            this.write(this.writing, now);
         }

         return true;
      }

      if (!this.searches()) {
         return false;
      }

      if (this.query.length() + text.length() <= 80) {
         this.query += text;
         this.scroll = 0.0F;
         this.revision++;
      }

      return true;
   }

   @Override
   public boolean key(int key, PhoneOS os) {
      if (!this.wantsText()) {
         return false;
      }

      if (this.writes()) {
         String now = this.written(this.writing);
         if (key == Keys.BACKSPACE && !now.isEmpty()) {
            this.write(this.writing, now.substring(0, now.offsetByCodePoints(now.length(), -1)));
         } else if (Keys.enter(key)) {
            if (this.writing == 0) {
               this.writing = 1;
            } else if (this.writing == 1) {
               this.openRoom();
            } else {
               this.enter();
            }
         }

         this.revision++;
         return true;
      }

      if (this.searches()) {
         if (Keys.enter(key)) {
            this.typing = false;
         } else if (key == Keys.BACKSPACE && !this.query.isEmpty()) {
            this.query = this.query.substring(0, this.query.offsetByCodePoints(this.query.length(), -1));
            this.scroll = 0.0F;
         }

         this.revision++;
         return true;
      }

      char c = Keys.letter(key);
      if (c != 0) {
         StringBuilder keys = new StringBuilder(this.keysOf(this.setLanes));
         int had = keys.indexOf(String.valueOf(c));
         if (had >= 0) {
            // The two change places.
            keys.setCharAt(had, keys.charAt(this.setting));
         }

         keys.setCharAt(this.setting, c);
         this.cfg().keys.put(String.valueOf(this.setLanes), keys.toString());
         this.save();
         this.setting = this.setting + 1 < this.setLanes ? this.setting + 1 : -1;
         this.revision++;
      }

      return true;
   }

   @Override
   public boolean back(PhoneOS os) {
      this.revision++;
      switch (this.page) {
         case PLAY -> {
            if (this.stage == Stage.RUNS || this.stage == Stage.WAITS) {
               this.pause();
            } else {
               this.leave();
            }
         }
         case SONG -> this.shelfPage();
         case MODS -> {
            this.page = Page.SONG;
            this.scroll = 0.0F;
         }
         case ROOMS -> {
            if (source.get().state() != Rooms.State.OUT) {
               source.get().leave();
            } else if (this.asks != null) {
               this.asks = null;
               this.writing = -1;
            } else {
               this.shelfPage();
            }
         }
         case MAKE -> {
            source.get().leave();
            this.page = Page.ROOMS;
            this.scroll = 0.0F;
         }
         case ROOM -> this.leaveRoom();
         case SETTINGS -> {
            if (this.setting >= 0) {
               this.setting = -1;
            } else {
               this.page = this.before;
               this.scroll = 0.0F;
            }
         }
         case SKINS -> {
            this.page = Page.SETTINGS;
            this.scroll = 0.0F;
         }
         case GUIDE -> {
            this.page = Page.SHELF;
            this.scroll = 0.0F;
         }
         default -> {
            if (this.picking && !this.typing) {
               this.picking = false;
               this.page = Page.ROOM;
               this.scroll = 0.0F;
               return true;
            }

            if (!this.typing && this.query.isEmpty()) {
               return false;
            }

            this.query = this.typing ? this.query : "";
            this.typing = false;
         }
      }

      return true;
   }

   private void shelfPage() {
      this.sound.stop();
      this.page = Page.SHELF;
      this.scroll = 0.0F;
   }

   // ------------------------------------------------------------------ files

   private void choose() {
      Device.get().pickFiles("Songs", new String[]{"osz", "osu"}, files -> this.work(() -> this.add(files)));
   }

   private void add(List<Path> files) {
      int bad = 0;
      for (Path f : files) {
         try {
            this.shelf.add(f);
         } catch (IOException | RuntimeException e) {
            bad++;
         }
      }

      this.shelf.scan();
      this.say(bad == 0 ? Lang.f("{} added", files.size()) : bad == files.size() ? Lang.t("Nothing in it that can be played") : Lang.f("{} could not be read", bad));
   }

   private void chooseSkin() {
      Device.get().pickFiles("Skins", new String[]{"osk"}, files -> this.work(() -> {
         int bad = 0;
         Skin.Info last = null;
         for (Path f : files) {
            try {
               last = Skin.add(skinDir(), f);
            } catch (IOException | RuntimeException e) {
               bad++;
            }
         }

         this.skins = Skin.list(skinDir());
         if (last != null) {
            this.cfg().skin = last.id();
            this.save();
         }

         this.say(bad == 0 ? Lang.f("{} added", files.size()) : bad == files.size() ? Lang.t("There is no skin in it") : Lang.f("{} could not be read", bad));
      }));
   }

   private BufferedImage thumb(Shelf.Song s) {
      BufferedImage had = this.small.get(s.dir());
      if (had == null) {
         BufferedImage none = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
         this.small.put(s.dir(), none);
         WORKER.execute(() -> {
            BufferedImage p = Shelf.picture(s, 108, 108);
            if (p != null) {
               this.small.put(s.dir(), p);
               this.revision++;
            }
         });
         return none;
      }

      return had;
   }

   private void picture(Shelf.Song s) {
      if (!s.dir().equals(this.largeOf)) {
         this.large = null;
         this.largeOf = s.dir();
         WORKER.execute(() -> {
            BufferedImage p = Shelf.picture(s, PhoneOS.W, PhoneOS.H);
            if (s.dir().equals(this.largeOf)) {
               this.large = p;
               this.revision++;
            }
         });
      }
   }

   private void open(Shelf.Song s) {
      this.song = s;
      this.page = Page.SONG;
      this.typing = false;
      this.songLanes = s.has(this.cfg().only) ? this.cfg().only : 0;
      this.scroll = 0.0F;
      this.picture(s);
      this.listen();
   }

   // ------------------------------------------------------------------ drawing

   static Font strong(float size) {
      return LETTERS.strong(size);
   }

   static Font plain(float size) {
      return LETTERS.plain(size);
   }

   /** A box that leans; {@code x} and {@code w} are at half its height. */
   static Shape slant(float x, float y, float w, float h) {
      float d = h * LEAN * 0.5F;
      java.awt.geom.Path2D.Float p = new java.awt.geom.Path2D.Float();
      p.moveTo(x + d, y);
      p.lineTo(x + w + d, y);
      p.lineTo(x + w - d, y + h);
      p.lineTo(x - d, y + h);
      p.closePath();
      return p;
   }

   @Override
   public void render(Graphics2D g, float mx, float my, PhoneOS os) {
      this.hits.clear();
      this.tracks.clear();
      this.top = 0.0F;
      this.shelf();
      this.cfg();
      int wide = os.big() ? Math.max(PhoneOS.W, Math.round(os.w())) : PhoneOS.W;
      boolean turned = wide != this.w;
      this.w = wide;
      if (turned) {
         this.back = null;
         this.mouseLane = -1;
         if (this.page == Page.PLAY) {
            this.lay(this.play.chart.lanes);
         }
      }

      this.follow();
      this.sample();
      if (this.page == Page.PLAY) {
         this.step();
      }

      float side = (this.w - PhoneOS.W) * 0.5F;
      this.off = this.page != Page.PLAY || this.stage == Stage.PAUSED || this.stage == Stage.OVER ? side : 0.0F;
      Shape whole = g.getClip();
      if (this.page != Page.PLAY) {
         if (side > 0.0F) {
            BufferedImage p = this.page == Page.SONG || this.page == Page.MODS ? this.broad() : null;
            g.setColor(new Color(0x12071A));
            g.fillRect(0, 0, this.w + 1, PhoneOS.H + 1);
            if (p != null) {
               g.drawImage(p, 0, 0, null);
               g.setColor(new Color(16, 6, 26, 150));
               g.fillRect(0, 0, this.w + 1, PhoneOS.H + 1);
            }

            g.translate(side, 0.0F);
            os.corners(g, this.hits, PhoneOS.W + side - 48.0F, 48.0F, Color.WHITE);
            g.clipRect(0, 0, PhoneOS.W, PhoneOS.H);
         }

         g.setColor(GROUND);
         g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      }

      switch (this.page) {
         case SHELF -> this.shelf(g, os);
         case SONG -> this.song(g, os);
         case MODS -> this.most = this.modsPage.draw(g, this.scroll, this.picking, () -> this.back(os));
         case SETTINGS -> this.settings(g, os);
         case SKINS -> this.skins(g, os);
         case PLAY -> this.game(g, os);
         case ROOMS -> this.rooms(g);
         case MAKE -> this.make(g);
         case ROOM -> this.room(g);
         case GUIDE -> this.guide(g, os);
      }

      if (side > 0.0F && this.page == Page.PLAY) {
         g.translate(side, 0.0F);
      }

      if (!this.note.isEmpty() && System.nanoTime() - this.noteAt < 3_200_000_000L) {
         Font f = strong(19.0F);
         String s = Ui.fit(g, f, Lang.t(this.note), 400.0F);
         float w = Ui.width(g, f, s) + 56.0F;
         g.setColor(SUN);
         // Above the buttons of a room.
         float y = this.page == Page.ROOM ? 892.0F : 966.0F;
         g.fill(slant((PhoneOS.W - w) * 0.5F, y, w, 50.0F));
         Ui.center(g, f, GROUND, s, PhoneOS.W * 0.5F, y + 32.0F);
      }

      if (side > 0.0F) {
         g.translate(-side, 0.0F);
         g.setClip(whole);
      }
   }

   /** Something to tap in a list: only as far as it is not under the page's head. */
   private boolean hit(float x, float y, float w, float h, Runnable run) {
      float from = Math.max(this.top, y);
      if (y + h - from <= 10.0F || from >= PhoneOS.H) {
         return false;
      }

      this.hits.add(x, from, w, y + h - from, run);
      return true;
   }

   private void round(Graphics2D g, float cx, float cy, Icons.Glyph glyph, Color fill, Color ink, Runnable run) {
      g.setColor(fill);
      g.fill(slant(cx - 27.0F, cy - 24.0F, 54.0F, 48.0F));
      glyph.draw(g, cx, cy, 24.0F, ink);
      this.hits.add(cx - 32.0F, cy - 30.0F, 64.0F, 60.0F, run);
   }

   void round(Graphics2D g, float cx, float cy, Icons.Glyph glyph, Runnable run) {
      this.round(g, cx, cy, glyph, PLATE, Color.WHITE, run);
   }

   private void button(Graphics2D g, String label, float x, float y, float w, boolean main, Runnable run) {
      g.setColor(main ? SUN : RAISED);
      g.fill(slant(x, y, w, 62.0F));
      String s = Lang.t(label);
      Ui.center(g, Ui.smaller(g, strong(24.0F), s, w - 30.0F), main ? GROUND : Color.WHITE, s, x + w * 0.5F, y + 40.0F);
      this.hits.add(x - 6.0F, y, w + 12.0F, 62.0F, run);
   }

   private void toggle(Graphics2D g, float x, float y, boolean on) {
      g.setColor(on ? PINK : GROUND);
      g.fill(slant(x, y, 72.0F, 34.0F));
      g.setColor(on ? Color.WHITE : SOFT);
      g.fill(slant(on ? x + 40.0F : x + 4.0F, y + 4.0F, 28.0F, 26.0F));
   }

   void head(Graphics2D g, String title, Runnable back) {
      this.round(g, 50.0F, 112.0F, Icons.CHEVRON_LEFT, back);
      String s = Lang.t(title);
      Ui.text(g, Ui.smaller(g, strong(34.0F), s, 330.0F), Color.WHITE, s, 100.0F, 124.0F);
   }

   private void settingsPage() {
      this.before = this.page;
      this.typing = false;
      this.page = Page.SETTINGS;
      this.scroll = 0.0F;
      this.setting = -1;
      if (this.song != null && this.before == Page.SONG) {
         this.setLanes = this.songLanes > 0 ? this.songLanes : this.song.levels().get(0).lanes();
      }
   }

   private void shelf(Graphics2D g, PhoneOS os) {
      List<Shelf.Song> every = this.shelf.songs();
      List<Integer> kinds = every.stream().flatMap(s -> s.levels().stream()).map(Shelf.Level::lanes).distinct().sorted().toList();
      if (this.shelf.read() && this.busy.get() == 0 && !kinds.contains(this.cfg().only)) {
         this.cfg().only = 0;
      }

      List<Shelf.Song> songs = this.shown(every);
      this.most = Math.max(0.0F, songs.size() * ROW + MORE - (PhoneOS.HOME_BAR_ZONE - LIST));
      this.scroll = Math.min(this.scroll, this.most);
      String name = this.picking ? Lang.t("Add a Song") : Lang.t("NiaMania");
      Ui.text(g, Ui.smaller(g, strong(48.0F), name, 250.0F), Color.WHITE, name, 26.0F, 156.0F);
      if (!every.isEmpty()) {
         this.finder(g, kinds);
      }

      if (songs.isEmpty() && !every.isEmpty()) {
         Ui.center(g, strong(30.0F), Color.WHITE, "No Results", PhoneOS.W * 0.5F, 520.0F);
         this.button(g, "Show All", PhoneOS.W * 0.5F - 120.0F, 560.0F, 240.0F, true, () -> {
            this.query = "";
            this.onlyLoved = false;
            this.cfg().only = 0;
            this.save();
         });
      } else if (songs.isEmpty()) {
         boolean wait = !this.shelf.read() || this.busy.get() > 0;
         float cx = PhoneOS.W * 0.5F;
         for (int i = 0; i < 4; i++) {
            g.setColor(i % 3 == 0 ? PINK : SUN);
            g.fill(slant(cx - 134.0F + i * 68.0F, 380.0F + new float[]{44.0F, 0.0F, 76.0F, 22.0F}[i], 60.0F, 24.0F));
         }

         Ui.center(g, strong(32.0F), Color.WHITE, wait ? "Getting ready\u2026" : "No Songs Yet", cx, 550.0F);
         if (!wait) {
            Ui.center(g, plain(20.0F), SOFT, "Put in song files you have:", cx, 590.0F);
            Ui.center(g, plain(20.0F), SOFT, ".osz / .osu", cx, 618.0F);
            this.button(g, "Add Files", cx - 120.0F, 652.0F, 240.0F, true, this::choose);
            this.sources(g, 760.0F);
         }
      } else {
         Shape clip = g.getClip();
         g.clipRect(0, (int)LIST - 8, PhoneOS.W, PhoneOS.H);
         this.top = LIST - 8.0F;
         for (int i = 0; i < songs.size(); i++) {
            float y = LIST + i * ROW - this.scroll;
            if (y + ROW < LIST || y > PhoneOS.H) {
               continue;
            }

            Shelf.Song s = songs.get(i);
            boolean on = this.song != null && s.dir().equals(this.song.dir());
            // The one that was played last comes in from the edge.
            float x = on ? -30.0F : 24.0F;
            g.setColor(on ? PINK : PLATE);
            g.fill(slant(x, y, PhoneOS.W + 60.0F - x, 106.0F));
            this.cover(g, this.thumb(s), 34.0F, y + 10.0F, 92.0F, 86.0F);
            float tx = 150.0F;
            Font tf = strong(25.0F);
            Font bf = plain(18.0F);
            Lang.names(() -> Ui.text(g, tf, Color.WHITE, Ui.fit(g, tf, s.title(), 270.0F), tx, y + 40.0F));
            Lang.names(() -> Ui.text(g, bf, on ? Color.WHITE : SOFT, Ui.fit(g, bf, s.artist(), 270.0F), tx - 4.0F, y + 65.0F));
            int from = s.levels().stream().mapToInt(Shelf.Level::lanes).min().orElse(4);
            int to = s.levels().stream().mapToInt(Shelf.Level::lanes).max().orElse(4);
            Ui.text(g, strong(16.0F), on ? Color.WHITE : SUN, (from == to ? from + "K" : from + "K - " + to + "K") + "  \u00B7  " + Lang.f("{} levels", s.levels().size()), tx - 8.0F, y + 90.0F);
            double best = s.levels().stream().map(this.shelf::best).filter(java.util.Objects::nonNull).mapToDouble(b -> b.exact).max().orElse(-1.0);
            if (best >= 0.0) {
               Ui.center(g, strong(52.0F), SUN, Play.grade(best), 460.0F, y + 71.0F);
            }

            boolean loved = this.cfg().loved.contains(s.id());
            if (loved) {
               g.setColor(on ? SUN : PINK);
               g.fill(slant(38.0F, y + 72.0F, 34.0F, 28.0F));
               Icons.HEART.draw(g, 38.0F + 17.0F, y + 86.0F, 18.0F, on ? GROUND : Color.WHITE);
            }

            if (this.hit(0.0F, y, PhoneOS.W, 106.0F, () -> this.open(s))) {
               float t = Math.max(this.top, y);
               this.hits.hold(0.0F, t, PhoneOS.W, y + 106.0F - t, () -> {
                  Menu m = new Menu();
                  m.add(loved ? "Remove from Favourites" : "Add to Favourites", Icons.HEART, () -> this.love(s));
                  m.red("Remove", Icons.TRASH, () -> {
                     this.cfg().loved.remove(s.id());
                     this.cfg().played.remove(s.id());
                     this.save();
                     this.work(() -> this.shelf.remove(s));
                  });
                  return m;
               });
            }
         }

         float y = LIST + songs.size() * ROW - this.scroll + 14.0F;
         if (y < PhoneOS.H) {
            this.sources(g, y);
         }

         g.setClip(clip);
      }

      boolean in = source.get().state() == Rooms.State.IN;
      this.round(g, PhoneOS.W - 192.0F, 140.0F, this.picking ? Icons.CHEVRON_LEFT : Icons.PERSON, in ? SUN : PLATE, in ? GROUND : Color.WHITE, () -> {
         this.picking = false;
         this.typing = false;
         this.page = Page.ROOMS;
         this.scroll = 0.0F;
      });
      this.round(g, PhoneOS.W - 122.0F, 140.0F, SLIDERS, this::settingsPage);
      this.round(g, PhoneOS.W - 52.0F, 140.0F, Icons.PLUS, PINK, Color.WHITE, this::choose);
      if (!os.big()) {
         os.corners(g, this.hits, PhoneOS.W - 50.0F, 86.0F, Color.WHITE);
      }
   }

   /** Where there are songs, for who has none yet or wants more. */
   private void sources(Graphics2D g, float y) {
      g.setColor(PLATE);
      g.fill(Ui.round(24.0F, y, 464.0F, 156.0F, 14.0F));
      String s = Lang.t("You can download songs here:");
      Ui.center(g, Ui.smaller(g, plain(20.0F), s, 410.0F), Color.WHITE, s, PhoneOS.W * 0.5F, y + 42.0F);
      String[] names = {"Song Website", "Guide"};
      for (int i = 0; i < 2; i++) {
         float x = 44.0F + i * 216.0F;
         g.setColor(i == 0 ? PINK : RAISED);
         g.fill(slant(x, y + 68.0F, 208.0F, 62.0F));
         String n = Lang.t(names[i]);
         Ui.center(g, Ui.smaller(g, strong(23.0F), n, 176.0F), Color.WHITE, n, x + 104.0F, y + 107.0F);
         this.hit(x, y + 64.0F, 208.0F, 70.0F, i == 0 ? BeatApp::website : this::guidePage);
      }
   }

   /** In the computer's browser: there the player is signed in, and there the files come to where they can be picked. */
   private static void website() {
      Device.get().openLink(SONGS);
   }

   private void guidePage() {
      this.typing = false;
      this.page = Page.GUIDE;
      this.scroll = 0.0F;
   }

   private record Step(String title, String text, String button) {
   }

   private static final List<Step> STEPS = List.of(
      new Step("Open the song website", "The songs come from osu!, a free music game by other people. Its website opens in your computer's browser.", "Song Website"),
      new Step("Sign in", "You need an osu! account to download. It is free; without signing in you can only look and listen.", null),
      new Step("Pick a song", "Choose osu!mania at the top: those songs are made for keys, and 4K means four lanes. Others work too and are dealt out to four lanes.", null),
      new Step("Download it", "Press Download on the song's page. You get a file that ends in .osz. Leave it as it is, don't unpack it.", null),
      new Step("Put it in here", "Press Add Files and pick the .osz file, usually in your Downloads folder. You can pick several at once.", "Add Files"),
      new Step("Play", "Tap the song and press the keys as the notes reach the line: D F J K for four lanes. You can change the keys in the settings.", null)
   );

   private void guide(Graphics2D g, PhoneOS os) {
      this.head(g, "How to Add Songs", () -> this.back(os));
      float top = 164.0F;
      this.top = top;
      Shape clip = g.getClip();
      g.clipRect(0, (int)top, PhoneOS.W, PhoneOS.H);
      Font title = strong(25.0F);
      Font body = plain(19.0F);
      float y = top + 8.0F - this.scroll;
      for (int i = 0; i < STEPS.size(); i++) {
         Step s = STEPS.get(i);
         List<String> lines = Ui.wrap(g, body, Lang.t(s.text), 356.0F);
         float h = 66.0F + lines.size() * 27.0F + (s.button == null ? 8.0F : 84.0F);
         g.setColor(PLATE);
         g.fill(Ui.round(24.0F, y, 464.0F, h, 14.0F));
         g.setColor(i % 2 == 0 ? PINK : SUN);
         g.fill(slant(36.0F, y + 16.0F, 50.0F, 44.0F));
         Ui.center(g, strong(27.0F), i % 2 == 0 ? Color.WHITE : GROUND, String.valueOf(i + 1), 60.0F, y + 47.0F);
         String t = Lang.t(s.title);
         Ui.text(g, Ui.smaller(g, title, t, 356.0F), Color.WHITE, t, 104.0F, y + 46.0F);
         float ty = y + 80.0F;
         for (String l : lines) {
            Ui.text(g, body, SOFT, l, 104.0F, ty);
            ty += 27.0F;
         }

         if (s.button != null) {
            float by = ty - 8.0F;
            boolean web = s.button.equals("Song Website");
            g.setColor(web ? PINK : SUN);
            g.fill(slant(104.0F, by, 250.0F, 56.0F));
            String n = Lang.t(s.button);
            Ui.center(g, Ui.smaller(g, strong(22.0F), n, 220.0F), web ? Color.WHITE : GROUND, n, 229.0F, by + 36.0F);
            this.hit(104.0F, by, 250.0F, 56.0F, web ? BeatApp::website : this::choose);
         }

         y += h + 14.0F;
      }

      for (String s : new String[]{"Do you play osu! already? Then pick an .osu file in its Songs folder.", "Skins work the same way: download an .osk file and add it under Settings, Skins.", "NiaMania does not belong to osu!. The songs belong to those who made them."}) {
         y += 18.0F;
         for (String l : Ui.wrap(g, plain(17.0F), Lang.t(s), 440.0F)) {
            Ui.text(g, plain(17.0F), SOFT, l, 36.0F, y);
            y += 24.0F;
         }
      }

      this.most = Math.max(0.0F, y + this.scroll - PhoneOS.HOME_BAR_ZONE);
      this.scroll = Math.min(this.scroll, this.most);
      g.setClip(clip);
   }

   private void love(Shelf.Song s) {
      Set<String> all = this.cfg().loved;
      if (!all.remove(s.id())) {
         all.add(s.id());
      }

      this.save();
      this.revision++;
   }

   /** What was looked for, in the order that was chosen. */
   private List<Shelf.Song> shown(List<Shelf.Song> every) {
      Saved c = this.cfg();
      Comparator<Shelf.Song> by = switch (c.sort) {
         case 1 -> Comparator.comparing(s -> s.artist().toLowerCase(Locale.ROOT));
         case 2 -> Comparator.comparingDouble(s -> s.levels().stream().filter(l -> c.only == 0 || l.lanes() == c.only).mapToDouble(Shelf.Level::thick).min().orElse(0.0));
         case 3 -> Comparator.comparingLong(s -> -c.played.getOrDefault(s.id(), 0L));
         case 4 -> Comparator.comparingLong(s -> -s.added());
         default -> null;
      };
      var some = every.stream().filter(s -> (c.only == 0 || s.has(c.only)) && (!this.onlyLoved || c.loved.contains(s.id())) && s.found(this.query));
      // They come by their names, and stay so where the rest is the same.
      return (by == null ? some : some.sorted(by)).toList();
   }

   private void finder(Graphics2D g, List<Integer> kinds) {
      float y = 186.0F;
      g.setColor(this.typing ? RAISED : PLATE);
      g.fill(slant(24.0F, y, 276.0F, 46.0F));
      Icons.MAGNIFIER.draw(g, 50.0F, y + 23.0F, 20.0F, SOFT);
      Font f = plain(19.0F);
      if (this.query.isEmpty() && !this.typing) {
         Ui.text(g, f, SOFT, "Search", 72.0F, y + 30.0F);
      } else {
         String shown = this.query;
         while (this.typing && !shown.isEmpty() && Ui.width(g, f, shown) > 176.0F) {
            shown = shown.substring(shown.offsetByCodePoints(0, 1));
         }

         String fits = this.typing ? shown : Ui.fit(g, f, shown, 180.0F);
         Lang.names(() -> Ui.text(g, f, Color.WHITE, fits, 72.0F, y + 30.0F));
         if (this.typing && System.currentTimeMillis() / 530L % 2L == 0L) {
            g.setColor(SUN);
            g.fillRect((int)(74.0F + Ui.width(g, f, fits)), (int)y + 12, 2, 23);
         }
      }

      this.hits.add(20.0F, y - 4.0F, 284.0F, 52.0F, () -> this.typing = true);
      if (!this.query.isEmpty()) {
         g.setStroke(new BasicStroke(2.6F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
         g.setColor(SOFT);
         g.draw(new java.awt.geom.Line2D.Float(270.0F, y + 17.0F, 282.0F, y + 29.0F));
         g.draw(new java.awt.geom.Line2D.Float(270.0F, y + 29.0F, 282.0F, y + 17.0F));
         this.hits.add(256.0F, y - 4.0F, 48.0F, 52.0F, () -> this.query = "");
      }

      g.setColor(PLATE);
      g.fill(slant(312.0F, y, 176.0F, 46.0F));
      Icons.LIST.draw(g, 338.0F, y + 23.0F, 20.0F, SUN);
      String sort = Lang.t(SORTS[this.cfg().sort]);
      Ui.text(g, Ui.smaller(g, strong(18.0F), sort, 118.0F), Color.WHITE, sort, 358.0F, y + 30.0F);
      this.hits.add(308.0F, y - 4.0F, 184.0F, 52.0F, () -> {
         this.cfg().sort = (this.cfg().sort + 1) % SORTS.length;
         this.scroll = 0.0F;
         this.save();
      });
      g.setColor(this.onlyLoved ? PINK : PLATE);
      g.fill(slant(24.0F, 244.0F, 54.0F, 40.0F));
      Icons.HEART.draw(g, 51.0F, 264.0F, 20.0F, this.onlyLoved ? Color.WHITE : SOFT);
      this.hits.add(20.0F, 240.0F, 60.0F, 48.0F, () -> {
         this.onlyLoved = !this.onlyLoved;
         this.scroll = 0.0F;
      });
      this.lanesBar(g, kinds, this.cfg().only, 90.0F, 244.0F, n -> {
         this.cfg().only = n;
         this.save();
      });
   }

   /** All, or only so many lanes. */
   private void lanesBar(Graphics2D g, List<Integer> kinds, int now, float x, float y, java.util.function.IntConsumer set) {
      if (kinds.size() < 2) {
         return;
      }

      float each = Math.min(92.0F, (488.0F - x) / (kinds.size() + 1));
      for (int i = 0; i <= kinds.size(); i++) {
         int n = i == 0 ? 0 : kinds.get(i - 1);
         g.setColor(n == now ? SUN : PLATE);
         g.fill(slant(x + i * each, y, each - 8.0F, 40.0F));
         String s = n == 0 ? Lang.t("All") : n + "K";
         Ui.center(g, Ui.smaller(g, strong(19.0F), s, each - 16.0F), n == now ? GROUND : Color.WHITE, s, x + i * each + (each - 8.0F) * 0.5F, y + 27.0F);
         this.hits.add(x + i * each - 4.0F, y - 4.0F, each, 48.0F, () -> {
            set.accept(n);
            this.scroll = 0.0F;
         });
      }
   }

   private static final Icons.Glyph SLIDERS = (g, cx, cy, s, c) -> {
      g.setColor(c);
      g.setStroke(new BasicStroke(2.6F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      for (int i = -1; i <= 1; i++) {
         float y = cy + i * s * 0.32F;
         float x = cx + (i == 0 ? -0.2F : 0.18F) * s;
         g.drawLine((int)(cx - s * 0.45F), (int)y, (int)(cx + s * 0.45F), (int)y);
         g.fill(new java.awt.geom.Ellipse2D.Float(x - 4.0F, y - 4.0F, 8.0F, 8.0F));
      }
   };

   private void cover(Graphics2D g, BufferedImage p, float x, float y, float w, float h) {
      Shape box = slant(x, y, w, h);
      if (p.getWidth() > 1) {
         float s = w + h * LEAN;
         g.setPaint(new java.awt.TexturePaint(p, new Rectangle2D.Float(x - h * LEAN * 0.5F, y + (h - s) * 0.5F, s, s)));
      } else {
         g.setColor(RAISED);
      }

      g.fill(box);
   }

   private static String time(double ms) {
      int s = (int)(ms / 1000.0);
      return String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
   }

   private void song(Graphics2D g, PhoneOS os) {
      Shelf.Song s = this.song;
      BufferedImage p = this.large;
      if (p != null) {
         g.drawImage(p, 0, -200, PhoneOS.W, PhoneOS.H, null);
         g.setPaint(new GradientPaint(0.0F, 60.0F, new Color(26, 11, 36, 90), 0.0F, 400.0F, GROUND));
         g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      }

      g.setColor(PINK);
      g.fill(slant(-40.0F, 218.0F, 600.0F, 116.0F));
      this.round(g, 50.0F, 112.0F, Icons.CHEVRON_LEFT, this::shelfPage);
      this.round(g, PhoneOS.W - 52.0F, 112.0F, SLIDERS, this::settingsPage);
      boolean loved = this.cfg().loved.contains(s.id());
      if (!os.big()) {
         os.corners(g, this.hits, PhoneOS.W - 190.0F, 112.0F, Color.WHITE);
      }

      this.round(g, PhoneOS.W - 122.0F, 112.0F, Icons.HEART, loved ? PINK : PLATE, Color.WHITE, () -> this.love(s));
      Font tf = strong(37.0F);
      Lang.names(() -> Ui.text(g, tf, Color.WHITE, Ui.fit(g, tf, s.title(), 452.0F), 30.0F, 268.0F));
      Font bf = plain(20.0F);
      Lang.names(() -> Ui.text(g, bf, Color.WHITE, Ui.fit(g, bf, s.artist(), 452.0F), 28.0F, 298.0F));
      Font by = plain(16.0F);
      Ui.text(g, by, new Color(0xFFE3EC), Ui.fit(g, by, Lang.f("Notes by {}", s.mapper()), 452.0F), 26.0F, 322.0F);
      float y = 352.0F;
      // In a room nobody can have it play by itself.
      float w = this.picking ? 464.0F : 276.0F;
      Mods mods = this.picking ? this.mods().shared() : this.mods();
      g.setColor(PLATE);
      g.fill(slant(24.0F, y, w, 58.0F));
      g.setColor(mods.none() ? RAISED : SUN);
      g.fill(slant(24.0F, y, 12.0F, 58.0F));
      Font mf = strong(21.0F);
      String word = Lang.t("Mods");
      Ui.text(g, mf, Color.WHITE, word, 52.0F, y + 37.0F);
      float used = 62.0F + Ui.width(g, mf, word);
      Lang.names(() -> Ui.right(g, mf, SUN, Ui.fit(g, mf, mods.codes(), w - used - 22.0F), 24.0F + w - 36.0F, y + 37.0F));
      Icons.CHEVRON_RIGHT.draw(g, 24.0F + w - 18.0F, y + 29.0F, 18.0F, Color.WHITE);
      this.hits.add(24.0F, y, w, 58.0F, () -> {
         this.page = Page.MODS;
         this.scroll = 0.0F;
      });
      if (!this.picking) {
         boolean watch = this.mods().watch();
         g.setColor(PLATE);
         g.fill(slant(312.0F, y, 176.0F, 58.0F));
         String auto = Lang.t("Auto");
         Ui.text(g, Ui.smaller(g, strong(20.0F), auto, 74.0F), Color.WHITE, auto, 326.0F, y + 37.0F);
         this.toggle(g, 406.0F, y + 12.0F, watch);
         this.hits.add(312.0F, y, 176.0F, 58.0F, () -> {
            if (watch) {
               this.mods().remove(Mod.AUTO);
               this.mods().remove(Mod.CINEMA);
            } else {
               this.mods().set(Mod.AUTO, 0.0);
            }

            this.keepMods();
         });
      }

      List<Integer> kinds = s.levels().stream().map(Shelf.Level::lanes).distinct().sorted().toList();
      this.lanesBar(g, kinds, this.songLanes, 24.0F, 424.0F, n -> this.songLanes = n);
      List<Shelf.Level> levels = s.levels().stream().filter(l -> this.songLanes == 0 || l.lanes() == this.songLanes).toList();
      float top = kinds.size() > 1 ? 478.0F : 428.0F;
      this.top = top;
      this.most = Math.max(0.0F, levels.size() * 98.0F - (PhoneOS.HOME_BAR_ZONE - top));
      this.scroll = Math.min(this.scroll, this.most);
      Shape clip = g.getClip();
      g.clipRect(0, (int)top, PhoneOS.W, PhoneOS.H);
      for (int i = 0; i < levels.size(); i++) {
         float ly = top + i * 98.0F - this.scroll;
         if (ly + 98.0F < top || ly > PhoneOS.H) {
            continue;
         }

         Shelf.Level l = levels.get(i);
         g.setColor(PLATE);
         g.fill(slant(24.0F, ly, 464.0F, 86.0F));
         g.setColor(hard(l.thick()));
         g.fill(slant(24.0F, ly, 14.0F, 86.0F));
         Font nf = strong(23.0F);
         Lang.names(() -> Ui.text(g, nf, Color.WHITE, Ui.fit(g, nf, l.version().isBlank() ? s.title() : l.version(), 326.0F), 58.0F, ly + 38.0F));
         String about = l.lanes() + "K  \u00B7  " + time(l.length()) + (l.bpm() > 0.0 ? "  \u00B7  " + Math.round(l.bpm()) + " BPM" : "") + "  \u00B7  " + Lang.f("{} a second", String.format(Locale.ROOT, "%.1f", l.thick()));
         Font af = plain(16.0F);
         Ui.text(g, af, SOFT, Ui.fit(g, af, about, 336.0F), 54.0F, ly + 65.0F);
         Shelf.Best b = this.shelf.best(l);
         if (b != null) {
            Ui.right(g, strong(40.0F), color(b.exact), Play.grade(b.exact), 466.0F, ly + 45.0F);
            Ui.right(g, plain(15.0F), SOFT, String.format(Locale.ROOT, "%.2f%%", b.exact * 100.0), 466.0F, ly + 65.0F);
            if (b.mods != null) {
               Font cf = strong(13.0F);
               Lang.names(() -> Ui.right(g, cf, SUN, Ui.fit(g, cf, Mods.read(b.mods).codes(), 200.0F), 462.0F, ly + 81.0F));
            }
         }

         this.hit(24.0F, ly, 464.0F, 86.0F, () -> {
            if (this.picking) {
               this.put(s, l);
            } else {
               this.begin(l);
            }
         });
      }

      g.setClip(clip);
   }

   private static Color hard(double thick) {
      return thick < 4.0 ? MARKS[2] : thick < 8.0 ? MARKS[3] : thick < 13.0 ? SUN : thick < 19.0 ? PINK : new Color(0xB06BFF);
   }

   private static Color color(double exact) {
      return exact >= 0.98 ? SUN : exact >= 0.93 ? MARKS[2] : exact >= 0.86 ? MARKS[3] : exact >= 0.75 ? MARKS[0] : SOFT;
   }

   // ------------------------------------------------------------------ settings

   private void row(Graphics2D g, String title, float y) {
      g.setColor(PLATE);
      g.fill(slant(24.0F, y, 464.0F, 62.0F));
      String s = Lang.t(title);
      Ui.text(g, Ui.smaller(g, strong(21.0F), s, 212.0F), Color.WHITE, s, 46.0F, y + 39.0F);
   }

   private void change(Graphics2D g, String title, String value, boolean signs, float y, Runnable less, Runnable more) {
      this.row(g, title, y);
      String s = Lang.t(value);
      Ui.center(g, Ui.smaller(g, strong(20.0F), s, 104.0F), SUN, s, 374.0F, y + 39.0F);
      if (signs) {
         Ui.center(g, strong(30.0F), Color.WHITE, "\u2212", 296.0F, y + 42.0F);
         Ui.center(g, strong(30.0F), Color.WHITE, "+", 454.0F, y + 42.0F);
      } else {
         Icons.CHEVRON_LEFT.draw(g, 296.0F, y + 31.0F, 20.0F, Color.WHITE);
         Icons.CHEVRON_RIGHT.draw(g, 454.0F, y + 31.0F, 20.0F, Color.WHITE);
      }

      this.hit(264.0F, y, 58.0F, 62.0F, () -> {
         less.run();
         this.save();
      });
      this.hit(426.0F, y, 66.0F, 62.0F, () -> {
         more.run();
         this.save();
      });
   }

   /** A line to slide on, and signs for one step. */
   void slider(Graphics2D g, String title, String value, double from, double to, double step, double now, float y, java.util.function.DoubleConsumer set) {
      g.setColor(PLATE);
      g.fill(slant(24.0F, y, 464.0F, 84.0F));
      String s = Lang.t(title);
      Ui.text(g, Ui.smaller(g, strong(21.0F), s, 290.0F), Color.WHITE, s, 48.0F, y + 33.0F);
      Ui.right(g, strong(21.0F), SUN, value, 466.0F, y + 33.0F);
      float at = (float)((now - from) / (to - from)) * TRACK_W;
      g.setColor(GROUND);
      g.fill(slant(TRACK_X, y + 55.0F, TRACK_W, 10.0F));
      g.setColor(PINK);
      g.fill(slant(TRACK_X, y + 55.0F, at, 10.0F));
      g.setColor(Color.WHITE);
      g.fill(slant(TRACK_X + at - 7.0F, y + 46.0F, 14.0F, 28.0F));
      Ui.center(g, strong(30.0F), Color.WHITE, "\u2212", 56.0F, y + 70.0F);
      Ui.center(g, strong(30.0F), Color.WHITE, "+", 456.0F, y + 70.0F);
      java.util.function.DoubleConsumer round = v -> set.accept(Math.max(from, Math.min(to, Math.round(v / step) * step)));
      this.hit(24.0F, y + 34.0F, 58.0F, 50.0F, () -> {
         round.accept(now - step);
         this.save();
      });
      this.hit(430.0F, y + 34.0F, 58.0F, 50.0F, () -> {
         round.accept(now + step);
         this.save();
      });
      float up = Math.max(this.top, y + 38.0F);
      if (y + 84.0F - up > 10.0F) {
         this.tracks.add(new Track(TRACK_X + this.beside, up, y + 84.0F - up, v -> round.accept(from + v * (to - from))));
      }
   }

   private float speedRow(Graphics2D g, float y) {
      Saved s = this.cfg();
      this.slider(g, "Speed of the notes", String.format(Locale.ROOT, "%.1f", s.pace), 1.0, 15.0, 0.1, s.pace, y, v -> s.pace = v);
      return y + SLIDE;
   }

   private float loudRows(Graphics2D g, float y) {
      Saved s = this.cfg();
      this.slider(g, "Loudness of the song", s.loud + "%", 0.0, 100.0, 1.0, s.loud, y, v -> {
         s.loud = (int)Math.round(v);
         this.sound.volume(s.loud / 100.0F);
      });
      this.slider(g, "Loudness of the click", s.click == 0 ? "Off" : s.click + "%", 0.0, 100.0, 1.0, s.click, y + SLIDE, v -> {
         int was = s.click;
         s.click = (int)Math.round(v);
         // Heard now and then on the way.
         if (was != s.click && System.nanoTime() - this.clickedAt > 90_000_000L) {
            this.clickedAt = System.nanoTime();
            this.click();
         }
      });
      return y + SLIDE * 2.0F;
   }

   private void choice(Graphics2D g, String title, String[] all, int now, float y, java.util.function.IntConsumer set) {
      this.change(g, title, all[now], false, y, () -> set.accept(Math.floorMod(now - 1, all.length)), () -> set.accept((now + 1) % all.length));
   }

   private Skin.Info chosen() {
      return this.skins.stream().filter(i -> i.id().equals(this.cfg().skin)).findFirst().orElse(null);
   }

   private void settings(Graphics2D g, PhoneOS os) {
      Saved s = this.cfg();
      this.head(g, "Settings", () -> this.back(os));
      this.preview(g, 160.0F, 210.0F);
      float top = 384.0F;
      this.top = top;
      Shape clip = g.getClip();
      g.clipRect(0, (int)top, PhoneOS.W, PhoneOS.H);
      float y = top + 4.0F - this.scroll;
      float from = y;
      this.row(g, "Skin", y);
      Skin.Info skin = this.chosen();
      Font f = strong(19.0F);
      String name = skin == null ? Lang.t("NiaMania's own") : skin.name();
      float at = y;
      Lang.names(() -> Ui.right(g, f, SUN, Ui.fit(g, f, name, 200.0F), 440.0F, at + 38.0F));
      Icons.CHEVRON_RIGHT.draw(g, 458.0F, y + 31.0F, 20.0F, Color.WHITE);
      this.hit(24.0F, y, 464.0F, 62.0F, () -> {
         this.page = Page.SKINS;
         this.scroll = 0.0F;
      });
      y += 72.0F;
      if (s.skin.isEmpty()) {
         this.choice(g, "Shape of the notes", SHAPES, s.shape, y, v -> s.shape = v);
         y += 72.0F;
         this.choice(g, "Finish", SURFACES, s.surface, y, v -> s.surface = v);
         y += 72.0F;
         this.choice(g, "Colors", PAINTS, s.paint, y, v -> s.paint = v);
         y += 72.0F;
         this.slider(g, "Size of the notes", s.size + "%", 50.0, 150.0, 1.0, s.size, y, v -> s.size = (int)Math.round(v));
         y += SLIDE;
         this.choice(g, "Flash when hit", FLASHES, s.flash, y, v -> s.flash = v);
         y += 72.0F;
      } else {
         Ui.text(g, plain(17.0F), SOFT, "The skin sets how the lanes look.", 44.0F, y + 16.0F);
         y += 40.0F;
      }

      y = this.loudRows(g, this.speedRow(g, y));
      this.slider(g, "Sound comes late by", s.delay + " ms", -300.0, 300.0, 1.0, s.delay, y, v -> s.delay = (int)Math.round(v));
      Ui.text(g, plain(16.0F), SOFT, "Raise it if the notes come before their sound.", 44.0F, y + 108.0F);
      y += SLIDE + 34.0F;
      this.slider(g, "Darkness of the background", s.dark + "%", 0.0, 100.0, 1.0, s.dark, y, v -> s.dark = (int)Math.round(v));
      y += SLIDE;
      this.choice(g, "Video behind the song", ONOFF, s.still ? 0 : 1, y, v -> s.still = v == 0);
      y += 72.0F;
      this.change(g, "Keys for lanes", this.setLanes + "K", true, y, () -> this.lanes(-1), () -> this.lanes(1));
      y += 78.0F;
      String keys = this.keysOf(this.setLanes);
      float w = Math.min(86.0F, 464.0F / this.setLanes);
      float x = (PhoneOS.W - w * this.setLanes) * 0.5F;
      for (int i = 0; i < this.setLanes; i++) {
         int which = i;
         g.setColor(i == this.setting ? SUN : RAISED);
         g.fill(slant(x + i * w + 4.0F, y, w - 8.0F, 74.0F));
         this.cap(g, keys.charAt(i), x + (i + 0.5F) * w, y + 46.0F, 27.0F, i == this.setting ? GROUND : Color.WHITE);
         this.hit(x + i * w, y, w, 74.0F, () -> this.setting = this.setting == which ? -1 : which);
      }

      y += 104.0F;
      Ui.center(g, plain(17.0F), SOFT, this.setting >= 0 ? "Press the key for this lane" : "Tap a lane, then press its key", PhoneOS.W * 0.5F, y);
      y += 20.0F;
      if (s.keys.containsKey(String.valueOf(this.setLanes))) {
         g.setColor(RAISED);
         g.fill(slant(156.0F, y, 200.0F, 54.0F));
         Ui.center(g, strong(20.0F), Color.WHITE, "Usual Keys", 256.0F, y + 35.0F);
         this.hit(156.0F, y, 200.0F, 54.0F, () -> {
            s.keys.remove(String.valueOf(this.setLanes));
            this.setting = -1;
            this.save();
         });
         y += 64.0F;
      }

      g.setClip(clip);
      this.most = Math.max(0.0F, y - from + top - PhoneOS.HOME_BAR_ZONE);
      this.scroll = Math.min(this.scroll, this.most);
   }

   /** How four lanes look with what is chosen. */
   private void preview(Graphics2D g, float y, float h) {
      Shape clip = g.getClip();
      g.setColor(new Color(0x10061A));
      g.fillRect(0, (int)y, PhoneOS.W, (int)h);
      g.clipRect(0, (int)y, PhoneOS.W, (int)h);
      boolean ready = this.ready(4);
      if (ready) {
         this.lay(4);
         AffineTransform was = g.getTransform();
         // The part around the line, with the notes just above it.
         g.translate(0.0, y + h - (this.look != null ? 30.0F : this.flat() ? 78.0F : 108.0F) - this.line);
         Skin.Stage s = this.fits(this.laneX.length);
         for (int i = 0; i < 4; i++) {
            this.ground(g, s, i, this.line - h, h * 2.0F);
         }

         if (s != null && s.keysUnder) {
            this.keys(g, s, "DFJK", i -> i == 1);
         }

         if (s != null) {
            this.aim(g, s);
         }

         float[] up = {56.0F, 4.0F, 30.0F, 86.0F};
         for (int i = 0; i < 4; i++) {
            boolean hold = i == 1;
            if (s != null) {
               this.skinned(g, s.lanes.get(i), i, this.line - (hold ? 0.0F : up[i] + 20.0F), hold ? this.line - 170.0F : Float.NaN, s, false);
            } else {
               this.own(g, i, 4, this.line - up[i], hold ? this.line - 92.0F : Float.NaN, false);
            }
         }

         if (s != null) {
            this.front(g, s, "DFJK", i -> i == 1);
         } else {
            this.line(g, "DFJK", i -> i == 1);
         }

         g.setTransform(was);
      } else {
         Ui.center(g, strong(22.0F), SOFT, "Getting ready\u2026", PhoneOS.W * 0.5F, y + h * 0.5F + 8.0F);
      }

      g.setClip(clip);
   }

   private void skins(Graphics2D g, PhoneOS os) {
      this.head(g, "Skins", () -> this.back(os));
      this.round(g, PhoneOS.W - 52.0F, 112.0F, Icons.PLUS, PINK, Color.WHITE, this::chooseSkin);
      this.preview(g, 160.0F, 210.0F);
      List<Skin.Info> all = this.skins;
      float top = 384.0F;
      this.top = top;
      this.most = Math.max(0.0F, (all.size() + 1) * 82.0F + 90.0F - (PhoneOS.HOME_BAR_ZONE - top));
      this.scroll = Math.min(this.scroll, this.most);
      Shape clip = g.getClip();
      g.clipRect(0, (int)top, PhoneOS.W, PhoneOS.H);
      float y = top + 4.0F - this.scroll;
      for (int i = -1; i < all.size(); i++) {
         Skin.Info k = i < 0 ? null : all.get(i);
         String id = k == null ? "" : k.id();
         boolean on = this.cfg().skin.equals(id);
         float ry = y;
         g.setColor(on ? PINK : PLATE);
         g.fill(slant(24.0F, y, 464.0F, 72.0F));
         Font f = strong(22.0F);
         Font b = plain(16.0F);
         String name = k == null ? Lang.t("NiaMania's own") : k.name();
         boolean two = k != null && !k.author().isBlank();
         Lang.names(() -> Ui.text(g, f, Color.WHITE, Ui.fit(g, f, name, 370.0F), 48.0F, ry + (two ? 33.0F : 44.0F)));
         if (two) {
            Lang.names(() -> Ui.text(g, b, on ? Color.WHITE : SOFT, Ui.fit(g, b, k.author(), 370.0F), 44.0F, ry + 57.0F));
         }

         if (on) {
            Icons.CHECK.draw(g, 456.0F, y + 36.0F, 24.0F, Color.WHITE);
         }

         boolean seen = this.hit(24.0F, y, 464.0F, 72.0F, () -> {
            this.cfg().skin = id;
            this.save();
         });
         if (seen && k != null) {
            float t = Math.max(top, y);
            this.hits.hold(24.0F, t, 464.0F, y + 72.0F - t, () -> {
               Menu m = new Menu();
               m.red("Remove", Icons.TRASH, () -> {
                  if (this.cfg().skin.equals(id)) {
                     this.cfg().skin = "";
                     this.save();
                  }

                  this.work(() -> {
                     Skin.remove(k);
                     this.skins = Skin.list(skinDir());
                  });
               });
               return m;
            });
         }

         y += 82.0F;
      }

      Ui.center(g, plain(18.0F), SOFT, "Put in skin files you have (.osk).", PhoneOS.W * 0.5F, y + 30.0F);
      g.setClip(clip);
   }

   private void lanes(int by) {
      this.setLanes = Math.max(1, Math.min(9, this.setLanes + by));
      this.setting = -1;
   }

   private void cap(Graphics2D g, char c, float cx, float y, float size, Color ink) {
      if (c == ' ') {
         g.setColor(ink);
         g.setStroke(new BasicStroke(2.6F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
         java.awt.geom.Path2D.Float p = new java.awt.geom.Path2D.Float();
         float r = size * 0.5F;
         p.moveTo(cx - r, y - 8.0F);
         p.lineTo(cx - r, y - 1.0F);
         p.lineTo(cx + r, y - 1.0F);
         p.lineTo(cx + r, y - 8.0F);
         g.draw(p);
      } else {
         Ui.center(g, strong(size), ink, String.valueOf(c), cx, y);
      }
   }

   // ------------------------------------------------------------------ the lanes, in the look of our own

   /** The same to the left and the right, and the one in the middle on its own. */
   private Color paint(int lane, int lanes) {
      int p = this.cfg().paint;
      if (p >= SETS.length) {
         return Color.getHSBColor(lane / (float)Math.max(4, lanes) * 0.86F + 0.96F, 0.58F, 1.0F);
      }

      return SETS[p][lanes % 2 == 1 && lane == lanes / 2 ? 2 : Math.min(lane, lanes - 1 - lane) % 2];
   }

   private boolean flat() {
      return this.cfg().shape < 2;
   }

   private float high(int lane) {
      return Math.max(14.0F, this.laneW[lane] * 0.22F * this.cfg().size / 100.0F);
   }

   /** A note whose lower edge, or middle if it is as high as wide, is at {@code y}. */
   private Shape shape(int lane, int lanes, float y, float grow) {
      float w = this.laneW[lane];
      float cx = this.laneX[lane] + w * 0.5F;
      float k = this.cfg().size / 100.0F * grow;
      float h = this.high(lane) * grow;
      float bw = Math.min(w - 2.0F, (w - 12.0F) * Math.min(1.0F, 0.4F + 0.6F * this.cfg().size / 100.0F)) * grow;
      float r = Math.min(w * 0.4F * k, w * 0.49F * grow);
      switch (this.cfg().shape) {
         case 0 -> {
            return slant(cx - bw * 0.5F, y - this.high(lane) * 0.5F - h * 0.5F, bw, h);
         }
         case 1 -> {
            return Ui.round(cx - bw * 0.5F, y - this.high(lane) * 0.5F - h * 0.5F, bw, h, 7.0F);
         }
         case 2 -> {
            return new java.awt.geom.Ellipse2D.Float(cx - r, y - r, r * 2.0F, r * 2.0F);
         }
         default -> {
            java.awt.geom.Path2D.Float p = new java.awt.geom.Path2D.Float();
            float[][] at = this.cfg().shape == 3 ? new float[][]{{1.0F, 0.0F}, {0.0F, -1.0F}, {-1.0F, 0.0F}, {0.0F, 1.0F}}
               : new float[][]{{1.0F, 0.0F}, {0.0F, -1.0F}, {0.0F, -0.42F}, {-1.0F, -0.42F}, {-1.0F, 0.42F}, {0.0F, 0.42F}, {0.0F, 1.0F}};
            for (int i = 0; i < at.length; i++) {
               if (i == 0) {
                  p.moveTo(at[i][0] * r, at[i][1] * r);
               } else {
                  p.lineTo(at[i][0] * r, at[i][1] * r);
               }
            }

            p.closePath();
            // To the left, down, up, to the right.
            int way = lanes == 1 ? 1 : Math.round(lane * 3.0F / (lanes - 1));
            AffineTransform t = AffineTransform.getTranslateInstance(cx, y);
            if (this.cfg().shape == 4) {
               t.rotate(new double[]{Math.PI, Math.PI * 0.5, -Math.PI * 0.5, 0.0}[way]);
            }

            return p.createTransformedShape(t);
         }
      }
   }

   /** {@code end}: where the end of a held one is, or NaN. */
   private void own(Graphics2D g, int lane, int lanes, float y, float end, boolean held) {
      Color c = this.paint(lane, lanes);
      float w = this.laneW[lane];
      if (!Float.isNaN(end)) {
         float up = this.flat() ? this.high(lane) : w * 0.16F;
         float low = this.flat() ? y - this.high(lane) * 0.5F : y;
         g.setColor(Ui.alpha(c, held ? 190 : 115));
         bar(g, this.laneX[lane] + w * 0.2F, end - up, w * 0.6F, Math.max(0.0F, low - end + up));
      }

      float x = this.laneX[lane];
      this.stamps.put(g, this.look(lane, lanes), x, y, 12.0F, w * 0.6F + 8.0F, w + 12.0F, w * 0.5F + 8.0F, 1.0F, q -> {
         q.translate(-x, 0.0);
         this.head(q, lane, lanes, 0.0F);
      });
   }

   /** All that the look of a note of ours depends on. */
   private Head look(int lane, int lanes) {
      Saved c = this.cfg();
      return new Head(lane, lanes, this.laneW[lane], c.shape, c.surface, c.paint, c.size);
   }

   private void head(Graphics2D g, int lane, int lanes, float y) {
      Color c = this.paint(lane, lanes);
      Shape s = this.shape(lane, lanes, y, 1.0F);
      if (this.cfg().surface == 2) {
         g.setColor(new Color(0x10061A));
         g.fill(s);
         g.setColor(c);
         g.setStroke(new BasicStroke(4.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
         g.draw(s);
         return;
      }

      g.setColor(c);
      g.fill(s);
      if (this.cfg().surface == 1) {
         java.awt.geom.Area shine = new java.awt.geom.Area(s);
         Rectangle2D b = s.getBounds2D();
         shine.intersect(new java.awt.geom.Area(new Rectangle2D.Double(b.getX(), b.getY(), b.getWidth(), b.getHeight() * 0.42)));
         g.setColor(new Color(255, 255, 255, 120));
         g.fill(shine);
      }
   }

   /** A box from dot to dot: no edges to be smoothed. */
   private static void bar(Graphics2D g, float x, float y, float w, float h) {
      AffineTransform at = g.getTransform();
      if (at.getShearX() != 0.0 || at.getShearY() != 0.0) {
         g.fill(new Rectangle2D.Float(x, y, w, h));
         return;
      }

      int x0 = (int)Math.round(at.getTranslateX() + x * at.getScaleX());
      int y0 = (int)Math.round(at.getTranslateY() + y * at.getScaleY());
      int x1 = (int)Math.round(at.getTranslateX() + (x + w) * at.getScaleX());
      int y1 = (int)Math.round(at.getTranslateY() + (y + h) * at.getScaleY());
      g.setTransform(new AffineTransform());
      g.fillRect(x0, y0, x1 - x0, y1 - y0);
      g.setTransform(at);
   }

   /** One line of words, in the middle of {@code cx}. */
   private void word(Graphics2D g, String s, float size, Color ink, float cx, float y, float alpha) {
      float w = this.wide.computeIfAbsent(new Words(s, size, null), k -> Ui.width(g, strong(size), s));
      this.stamps.put(g, new Words(s, size, ink), cx - w * 0.5F, y, size * 0.5F, size * 1.3F, w + size * 0.5F, size * 0.6F, alpha, q -> Lang.names(() -> Ui.text(q, strong(size), ink, s, 0.0F, 0.0F)));
   }

   /** A number, each of its signs a picture that is there already; {@code x} is its left end. */
   private void number(Graphics2D g, String n, float size, Color ink, float x, float y) {
      for (int i = 0; i < n.length(); i++) {
         String s = String.valueOf(n.charAt(i));
         this.stamps.put(g, new Words(s, size, ink), x, y, size * 0.5F, size * 1.3F, size * 1.5F, size * 0.6F, 1.0F, q -> Lang.names(() -> Ui.text(q, strong(size), ink, s, 0.0F, 0.0F)));
         x += this.sign(g, s, size);
      }
   }

   private float sign(Graphics2D g, String s, float size) {
      return this.wide.computeIfAbsent(new Words(s, size, null), k -> Ui.width(g, strong(size), s));
   }

   /** The line where notes are hit, and the keys. */
   private void line(Graphics2D g, String keys, java.util.function.IntPredicate lit) {
      int n = keys.length();
      if (this.flat()) {
         g.setColor(Color.WHITE);
         g.fill(new Rectangle2D.Float(this.laneX[0], this.line, this.laneX[n - 1] + this.laneW[n - 1] - this.laneX[0], 5.0F));
      }

      for (int i = 0; i < n; i++) {
         boolean on = lit.test(i);
         int lane = i;
         float x = this.laneX[i];
         this.stamps.put(g, new Key(this.look(i, n), keys.charAt(i), on), x, this.line, 20.0F, this.laneW[i] * 0.6F + 8.0F, this.laneW[i] + 20.0F, 110.0F, 1.0F, q -> {
            q.translate(-x, -this.line);
            this.key(q, lane, n, keys.charAt(lane), on);
         });
      }
   }

   private void key(Graphics2D g, int i, int n, char letter, boolean on) {
      Color c = this.paint(i, n);
      float x = this.laneX[i];
      float w = this.laneW[i];
      float down = 18.0F;
      if (!this.flat()) {
         g.setColor(on ? c : SOFT);
         g.setStroke(new BasicStroke(3.5F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
         g.draw(this.shape(i, n, this.line, 1.0F));
         down = Math.min(54.0F, w * 0.5F) + 6.0F;
      }

      g.setColor(on ? c : RAISED);
      g.fill(slant(x + 9.0F, this.line + down, w - 18.0F, 100.0F - down));
      this.cap(g, letter, x + w * 0.5F, this.line + (down + 100.0F) * 0.5F + Math.min(30.0F, w * 0.42F) * 0.36F, Math.min(30.0F, w * 0.42F), on ? GROUND : Color.WHITE);
   }

   // ------------------------------------------------------------------ the lanes, in the look of a skin

   /** A picture of a skin, dot for dot if the screen is not turned. */
   private static void put(Graphics2D g, Skin.Pic p, float x, float y, float w, float h) {
      AffineTransform at = g.getTransform();
      double kx = Math.hypot(at.getScaleX(), at.getShearY());
      double ky = Math.hypot(at.getScaleY(), at.getShearX());
      int dw = (int)Math.round(w * kx);
      int dh = (int)Math.round(h * ky);
      if (dw < 1 || dh < 1) {
         return;
      }

      if (at.getShearX() == 0.0 && at.getShearY() == 0.0) {
         Skin.Pic.Seen seen = p.seen(dw, dh);
         if (seen.image() != null) {
            g.setTransform(new AffineTransform());
            g.drawImage(seen.image(), (int)Math.round(at.getTranslateX() + x * at.getScaleX()) + seen.x(), (int)Math.round(at.getTranslateY() + y * at.getScaleY()) + seen.y(), null);
         }
      } else {
         // Only what there is to see of it: turning takes long, and some are empty but for a corner.
         Skin.Pic.Seen seen = p.seen(dw, dh);
         if (seen.image() != null && Math.abs(at.getScaleX()) < 1.0E-6 && Math.abs(at.getScaleY()) < 1.0E-6) {
            boolean down = at.getShearY() > 0.0;
            boolean right = at.getShearX() > 0.0;
            BufferedImage img = turned(seen.image(), down, right);
            double along = x * kx + seen.x();
            double across = y * ky + seen.y();
            g.setTransform(new AffineTransform());
            g.drawImage(img, (int)Math.round(at.getTranslateX() + (right ? across : -across - img.getWidth())), (int)Math.round(at.getTranslateY() + (down ? along : -along - img.getHeight())), null);
         } else if (seen.image() != null) {
            g.translate(x, y);
            g.scale(w / dw, h / dh);
            g.drawImage(seen.image(), seen.x(), seen.y(), null);
         }
      }

      g.setTransform(at);
   }

   private static final Map<BufferedImage, BufferedImage> TURNED = new java.util.WeakHashMap<>();

   /** Lying on its side, made once. */
   private static BufferedImage turned(BufferedImage img, boolean down, boolean right) {
      synchronized (TURNED) {
         return TURNED.computeIfAbsent(img, of -> {
            BufferedImage to = new BufferedImage(of.getHeight(), of.getWidth(), BufferedImage.TYPE_INT_ARGB_PRE);
            Graphics2D g = to.createGraphics();
            g.drawImage(of, new AffineTransform(0.0, down ? 1.0 : -1.0, right ? 1.0 : -1.0, 0.0, right ? 0.0 : of.getHeight(), down ? 0.0 : of.getWidth()), null);
            g.dispose();
            return to;
         });
      }
   }

   /** One whose height changes all the time: pulled from the copy of its {@code full} height, not a new copy for each. */
   private static void sink(Graphics2D g, Skin.Pic p, float x, float y, float w, float h, float full) {
      if (h >= full) {
         put(g, p, x, y, w, h);
         return;
      }

      AffineTransform at = g.getTransform();
      double kx = Math.hypot(at.getScaleX(), at.getShearY());
      double ky = Math.hypot(at.getScaleY(), at.getShearX());
      BufferedImage img = p.at((int)Math.round(w * kx), (int)Math.round(full * ky));
      g.translate(x, y);
      g.scale(w / img.getWidth(), h / img.getHeight());
      g.drawImage(img, 0, 0, null);
      g.setTransform(at);
   }

   /** Makes the copies in the sizes that are needed soon, on a thread of its own: made while playing, each would hold a picture up. */
   private void warm(Skin.Stage s, double k) {
      float u = this.scale / 1.6F;
      float[] wide = this.laneW.clone();
      java.util.function.Consumer<Object[]> one = o -> {
         float w = (Float)o[1];
         float h = (Float)o[2];
         for (Skin.Pic p : ((Skin.Pic)o[0]).each()) {
            int dw = (int)Math.round((w > 0.0F ? w : p.w * -w) * k);
            int dh = (int)Math.round((h > 0.0F ? h : p.h * -h) * k);
            if (dw > 0 && dh > 0) {
               p.seen(dw, dh);
            }
         }
      };
      List<Object[]> all = new ArrayList<>();
      for (int i = 0; i < wide.length; i++) {
         Skin.Lane l = s.lanes.get(i);
         for (Skin.Pic p : new Skin.Pic[]{l.note, l.head, l.tail}) {
            if (p != null) {
               all.add(new Object[]{p, wide[i], this.highOf(p, s)});
            }
         }

         for (Skin.Pic p : new Skin.Pic[]{l.key, l.keyDown, l.light}) {
            if (p != null) {
               all.add(new Object[]{p, wide[i], -u});
            }
         }

         for (Skin.Pic[] hits : new Skin.Pic[][]{s.hit, s.hold}) {
            for (Skin.Pic p : hits == null ? new Skin.Pic[0] : hits) {
               float size = (hits == s.hold ? l.holdSize : l.hitSize) * u;
               all.add(new Object[]{p, -size, -size});
            }
         }
      }

      for (Skin.Pic[] marks : s.marks) {
         for (Skin.Pic p : marks == null ? new Skin.Pic[0] : marks) {
            float size = this.size(p.w, 420.0F);
            all.add(new Object[]{p, -size, -size});
         }
      }

      for (Skin.Pic p : s.digits == null ? new Skin.Pic[0] : s.digits) {
         all.add(new Object[]{p, -1.42F, -1.42F});
      }

      WORKER.execute(() -> {
         try {
            all.forEach(one);
         } catch (RuntimeException | OutOfMemoryError e) {
            // Then they are made when they are needed.
         }
      });
   }

   /** How large a picture over the lanes is: in the window as the skin has it, on the phone so that it fits. */
   private float size(float wide, float most) {
      return this.roomy() ? PhoneOS.H / 768.0F : Math.min(1.42F, most / Math.max(1.0F, wide));
   }

   private void ground(Graphics2D g, Skin.Stage s, int lane, float y, float h) {
      float x = this.laneX[lane];
      float w = this.laneW[lane];
      g.setColor(s != null ? s.lanes.get(lane).ground : lane % 2 == 0 ? new Color(44, 20, 62, 235) : new Color(36, 16, 51, 235));
      g.fill(new Rectangle2D.Float(x, y, w, h));
      if (s != null) {
         g.setColor(s.between);
         float k = this.scale / 1.6F * 0.74F;
         float high = Math.min(h, this.line - y);
         g.fill(new Rectangle2D.Float(x, y, s.lanes.get(lane).lineLeft * k, high));
         g.fill(new Rectangle2D.Float(x + w, y, s.lanes.get(lane).lineRight * k, high));
      }
   }

   /** Where notes are hit: under the notes and the lights. */
   private void aim(Graphics2D g, Skin.Stage s) {
      float left = this.laneX[0];
      float wide = this.laneX[this.laneX.length - 1] + this.laneW[this.laneW.length - 1] - left;
      if (s.hint != null) {
         float h = s.hint.h * this.scale * 0.9F;
         put(g, s.hint, left, this.line - h * 0.5F, wide, h);
      }

      if (s.marksLine) {
         float h = Math.max(1.5F, this.scale / 1.6F);
         g.setColor(Ui.alpha(s.lineColor, s.lineColor.getAlpha() * 9 / 10));
         g.fill(new Rectangle2D.Float(left, this.line - h * 0.5F, wide, h));
      }
   }

   private float highOf(Skin.Pic p, Skin.Stage s) {
      return p.h / p.w * s.noteWide * this.scale;
   }

   /** What moves in a skin goes on with this. */
   private static double ticks() {
      return System.nanoTime() / 1.0E6 % 3.6E6;
   }

   private void skinned(Graphics2D g, Skin.Lane l, int lane, float y, float end, Skin.Stage s, boolean held) {
      double each = 1000.0 / 60.0;
      Skin.Pic head = Float.isNaN(end) ? l.note : l.head;
      head = head == null ? null : head.now(ticks(), each);
      if (head == null) {
         // It has none: one of our own.
         this.own(g, lane, this.laneX.length, y, end, held);
         return;
      }

      float x = this.laneX[lane];
      float w = this.laneW[lane];
      float h = this.highOf(head, s);
      if (!Float.isNaN(end)) {
         Skin.Pic tail = l.tail == null ? null : l.tail.now(ticks(), each);
         float th = tail == null ? h : this.highOf(tail, s);
         float from = end - th * 0.5F;
         float to = y - h * 0.5F;
         if (l.body != null && to > from) {
            this.body(g, held ? l.body.now(ticks(), 30.0) : l.body, x, from, w, to - from);
         }

         if (tail != null) {
            if (l.tailTurned) {
               AffineTransform was = g.getTransform();
               g.translate(x, end);
               g.scale(1.0, -1.0);
               BufferedImage img = tail.at(Math.max(1, Math.round(w)), Math.max(1, Math.round(th)));
               g.drawImage(img, 0, 0, Math.round(w), Math.round(th), null);
               g.setTransform(was);
            } else {
               put(g, tail, x, end - th, w, th);
            }
         }
      }

      put(g, head, x, y - h, w, h);
   }

   private void body(Graphics2D g, Skin.Pic p, float x, float y, float w, float h) {
      Shape clip = g.getClip();
      // Only what is on the screen: a held note may be many screens long.
      float top = Math.max(y, -60.0F);
      float low = Math.min(y + h, PhoneOS.H + 60.0F);
      if (low <= top) {
         return;
      }

      g.clip(new Rectangle2D.Float(x, top, w, low - top));
      Skin.Pic[] parts = p.parts();
      if (parts == null) {
         BufferedImage img = p.at(Math.max(1, Math.round(w)), Math.max(1, Math.round(p.h / p.w * w)));
         AffineTransform was = g.getTransform();
         g.translate(x, y);
         g.scale(w / img.getWidth(), h / img.getHeight());
         g.drawImage(img, 0, 0, null);
         g.setTransform(was);
      } else {
         float k = w / p.w;
         float all = 0.0F;
         for (Skin.Pic q : parts) {
            all += q.h * k;
         }

         float last = parts[parts.length - 1].h * k;
         int i = 0;
         float at = y;
         if (p.cut() && top > y + all) {
            i = parts.length - 1;
            at = y + all + (float)Math.floor((top - y - all) / last) * last;
         } else if (!p.cut()) {
            at += (float)Math.floor((top - y) / all) * all;
         }

         while (at < low) {
            float next = at + parts[i].h * k;
            if (next > top) {
               // From dot to dot, so that nothing is seen between two parts.
               join(g, parts[i], x, at, w, next);
            }

            at = next;
            i = i < parts.length - 1 ? i + 1 : p.cut() ? i : 0;
         }
      }

      g.setClip(clip);
   }

   private static void join(Graphics2D g, Skin.Pic p, float x, float y, float w, float to) {
      AffineTransform at = g.getTransform();
      if (at.getShearX() != 0.0 || at.getShearY() != 0.0) {
         put(g, p, x, y, w, to - y + 0.5F);
         return;
      }

      int dx = (int)Math.round(at.getTranslateX() + x * at.getScaleX());
      int dy = (int)Math.round(at.getTranslateY() + y * at.getScaleY());
      int dh = (int)Math.round(at.getTranslateY() + to * at.getScaleY()) - dy;
      int dw = (int)Math.round(w * at.getScaleX());
      if (dw > 0 && dh > 0) {
         g.setTransform(new AffineTransform());
         g.drawImage(p.at(dw, dh), dx, dy, null);
         g.setTransform(at);
      }
   }

   private void front(Graphics2D g, Skin.Stage s, String keys, java.util.function.IntPredicate lit) {
      if (!s.keysUnder) {
         this.keys(g, s, keys, lit);
      }
   }

   private void keys(Graphics2D g, Skin.Stage s, String keys, java.util.function.IntPredicate lit) {
      float k = this.scale / 1.6F;
      for (int i = 0; i < this.laneX.length; i++) {
         Skin.Lane l = s.lanes.get(i);
         Skin.Pic p = lit.test(i) && l.keyDown != null ? l.keyDown : l.key;
         if (p != null) {
            put(g, p, this.laneX[i], this.foot - p.h * k, this.laneW[i], p.h * k);
         } else {
            this.cap(g, keys.charAt(i), this.laneX[i] + this.laneW[i] * 0.5F, Math.min(this.line + 60.0F, 1040.0F), 26.0F, lit.test(i) ? SUN : SOFT);
         }
      }
   }

   // ------------------------------------------------------------------ the game

   private void film(Shelf.Level l) {
      this.mixed = null;
      this.sound.film(this.cfg().still ? null : l.film(), l.filmAt());
   }

   /** What lies behind the lanes now: {@link #back}, or the video's picture with the lanes' ground over it. */
   private BufferedImage front;
   /** Only the ground of the lanes and what the skin has beside them, and for which {@link #back} that was made. */
   private BufferedImage over;
   private BufferedImage overOf;
   private volatile BufferedImage mixed;
   private BufferedImage spare;
   private volatile boolean mixing;
   private long mixedOf;

   /** Aside, so that the notes do not wait for it. */
   private void mix(BufferedImage film, boolean only, double k) {
      int w = this.back.getWidth();
      int h = this.back.getHeight();
      if (this.overOf != this.back) {
         this.overOf = this.back;
         this.over = null;
         this.mixed = null;
         this.mixedOf = -1L;
         if (!only) {
            this.over = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE);
            Graphics2D b = this.over.createGraphics();
            Ui.quality(b);
            b.scale(k, k);
            this.beside(b, k);
            b.dispose();
         }
      }

      long n = this.sound.films();
      if (this.mixing || n == this.mixedOf) {
         return;
      }

      this.mixedOf = n;
      this.mixing = true;
      BufferedImage over = this.over;
      BufferedImage of = this.back;
      int dark = this.darkness(only);
      BufferedImage to = this.spare != null && this.spare.getWidth() == w && this.spare.getHeight() == h ? this.spare : new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
      dev.ossphone.os.Aside.later(() -> {
         try {
            dev.ossphone.camera.Scaler.cover(film, to);
            Graphics2D b = to.createGraphics();
            b.setColor(new Color(16, 6, 26, dark));
            b.fillRect(0, 0, w, h);
            if (over != null) {
               b.drawImage(over, 0, 0, null);
            }

            b.dispose();
            if (of == this.overOf) {
               this.spare = this.mixed;
               this.mixed = to;
            }
         } finally {
            this.mixing = false;
         }

         return null;
      });
   }

   private int darkness(boolean only) {
      return only ? 20 : Math.max(0, Math.min(255, Math.round(this.cfg().dark * 2.55F)));
   }

   /** The picture, dark enough to play on, dot for dot. */
   private void behind(Graphics2D g) {
      AffineTransform at = g.getTransform();
      double k = Math.hypot(at.getScaleX(), at.getShearY());
      int w = (int)Math.ceil(this.w * k);
      int h = (int)Math.ceil(PhoneOS.H * k);
      BufferedImage p = this.roomy() ? this.broad() : this.large;
      boolean only = this.play.mods.has(Mod.CINEMA);
      if (this.back == null || this.backOf != p || this.back.getWidth() != w) {
         this.backOf = p;
         this.back = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
         Graphics2D b = this.back.createGraphics();
         Ui.quality(b);
         b.scale(k, k);
         b.setColor(GROUND);
         b.fillRect(0, 0, this.w + 1, PhoneOS.H + 1);
         if (p != null) {
            b.drawImage(p, 0, 0, null);
            b.setColor(new Color(16, 6, 26, this.darkness(only)));
            b.fillRect(0, 0, this.w + 1, PhoneOS.H + 1);
         }

         if (!only) {
            this.beside(b, k);
         }

         b.dispose();
      }

      // On the phone the lanes leave nothing of it to be seen.
      boolean seen = (this.roomy() || only) && (this.seat == null || !this.seat.blank);
      this.sound.filmSeen(seen);
      BufferedImage film = seen ? this.sound.film(this.now(System.nanoTime())) : null;
      this.front = this.back;
      if (film != null) {
         this.mix(film, only, k);
         BufferedImage m = this.mixed;
         this.front = m == null ? this.back : m;
      }

      if (at.getShearX() == 0.0 && at.getShearY() == 0.0) {
         g.setTransform(AffineTransform.getTranslateInstance(at.getTranslateX(), at.getTranslateY()));
         g.drawImage(this.front, 0, 0, null);
         g.setTransform(at);
      } else {
         g.drawImage(this.front, 0, 0, PhoneOS.W, PhoneOS.H, null);
      }
   }

   private void beside(Graphics2D b, double k) {
      Skin.Stage s = this.fits(this.laneX.length);
      for (int i = 0; i < this.laneX.length; i++) {
         this.ground(b, s, i, 0.0F, PhoneOS.H);
      }

      if (s != null) {
         float left = this.laneX[0];
         float right = this.laneX[this.laneX.length - 1] + this.laneW[this.laneW.length - 1];
         if (s.left != null) {
            float sw = s.left.w * this.scale / 1.6F;
            put(b, s.left, left - sw, 0.0F, sw, PhoneOS.H);
         }

         if (s.right != null) {
            put(b, s.right, right, 0.0F, s.right.w * this.scale / 1.6F, PhoneOS.H);
         }

         this.aim(b, s);
         this.warm(s, k);
      }
   }

   private void game(Graphics2D g, PhoneOS os) {
      if (this.stage != Stage.WAITS && (!this.lookOf.equals(this.want(this.play.chart.lanes)) || !this.laidOf.equals(this.lookOf))) {
         // Its pictures were let go of while the game stood still.
         if (this.ready(this.play.chart.lanes)) {
            this.back = null;
            this.lay(this.play.chart.lanes);
         }
      }

      this.behind(g);
      long nanos = System.nanoTime();
      double now = this.now(nanos);
      if (this.play.mods.has(Mod.CINEMA)) {
         this.cinema(g, now);
      } else {
         this.lanes(g, nanos, now);
      }

      if (this.stage == Stage.FALLS) {
         // It gets dark while all falls, until the page with the marks is there.
         float k = Math.min(1.0F, (nanos - this.fellAt) / (float)FALL_NANOS);
         g.setColor(new Color(26, 11, 36, (int)(238.0F * k * k)));
         g.fillRect(0, 0, this.w + 1, PhoneOS.H);
      }

      switch (this.stage) {
         case PAUSED, OVER -> {
            g.translate(this.off, 0.0F);
            if (this.stage == Stage.PAUSED) {
               this.paused(g, os);
            } else {
               this.over(g);
            }

            g.translate(-this.off, 0.0F);
         }
         case FALLS -> {
         }
         default -> {
            if (this.seat != null) {
               this.looking(g);
            } else {
               this.round(g, this.keyX(), this.keyY(), (q, cx, cy, z, ink) -> {
                  q.setColor(ink);
                  q.fill(slant(cx - 9.0F, cy - 10.0F, 6.0F, 20.0F));
                  q.fill(slant(cx + 3.0F, cy - 10.0F, 6.0F, 20.0F));
               }, this::pause);
            }

            if (this.roomy()) {
               os.corners(g, this.hits, this.keyX() + (this.keyX() > this.w * 0.5F ? -66.0F : 66.0F), this.keyY(), Color.WHITE);
            }

            if (this.stage == Stage.WAITS) {
               boolean bad = this.sound.state() == BeatSound.State.FAILED;
               Ui.center(g, strong(26.0F), Color.WHITE, bad ? "The song's sound can't be played" : "Getting ready\u2026", this.mid(), 520.0F);
            }
         }
      }
   }

   /** Where the button to stop is: in the window at the side where no lanes are. */
   private float keyX() {
      return !this.roomy() ? PhoneOS.W - 50.0F : this.aside() ? 48.0F : this.w - 48.0F;
   }

   private float keyY() {
      return !this.roomy() ? 112.0F : this.aside() ? 48.0F : PhoneOS.H - 48.0F;
   }

   /** There is room to the left of the lanes. */
   private boolean aside() {
      return this.laneX.length > 0 && this.laneX[0] > 236.0F;
   }

   private static final Icons.Glyph EYE = (g, cx, cy, s, c) -> {
      java.awt.geom.Path2D.Float p = new java.awt.geom.Path2D.Float();
      p.moveTo(cx - s * 0.5F, cy);
      p.quadTo(cx, cy - s * 0.62F, cx + s * 0.5F, cy);
      p.quadTo(cx, cy + s * 0.62F, cx - s * 0.5F, cy);
      p.closePath();
      g.setColor(c);
      g.setStroke(new BasicStroke(s * 0.1F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.draw(p);
      g.fill(new java.awt.geom.Ellipse2D.Float(cx - s * 0.15F, cy - s * 0.15F, s * 0.3F, s * 0.3F));
   };

   private static final Icons.Glyph CROSS = (g, cx, cy, s, c) -> {
      g.setColor(c);
      g.setStroke(new BasicStroke(3.4F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.draw(new java.awt.geom.Line2D.Float(cx - 8.0F, cy - 8.0F, cx + 8.0F, cy + 8.0F));
      g.draw(new java.awt.geom.Line2D.Float(cx - 8.0F, cy + 8.0F, cx + 8.0F, cy - 8.0F));
   };

   /** Whose go it is, the way to the others, and out. */
   private void looking(Graphics2D g) {
      this.round(g, this.keyX(), this.keyY(), CROSS, this::lookAway);
      // Under the lanes, or in the window beside them.
      float dx = !this.roomy() ? 0.0F : this.mid() > this.w * 0.55F ? 0.0F : this.w - PhoneOS.W - 120.0F;
      Rooms r = source.get();
      boolean others = r.people().stream().filter(p -> seen(r, p)).count() > 1L;
      float y = 1002.0F;
      g.setColor(Ui.alpha(GROUND, 235));
      g.fill(slant(dx + 96.0F, y, 320.0F, 46.0F));
      g.setColor(SUN);
      g.fill(slant(dx + 96.0F, y, 8.0F, 46.0F));
      Font f = strong(21.0F);
      String name = Ui.fit(g, f, this.seat.of.name, 200.0F);
      float w = Ui.width(g, f, name);
      EYE.draw(g, dx + 256.0F - w * 0.5F - 8.0F, y + 23.0F, 26.0F, SUN);
      Lang.names(() -> Ui.text(g, f, Color.WHITE, name, dx + 256.0F - w * 0.5F + 14.0F, y + 30.0F));
      if (others) {
         this.round(g, dx + 58.0F, y + 23.0F, Icons.CHEVRON_LEFT, () -> this.lookBeside(-1));
         this.round(g, dx + 454.0F, y + 23.0F, Icons.CHEVRON_RIGHT, () -> this.lookBeside(1));
      }

      if (this.seat.blank) {
         String s = Lang.t("You don't have this song, so it can't be heard");
         Ui.center(g, Ui.smaller(g, plain(16.0F), s, 300.0F), SOFT, s, this.roomy() ? dx + 256.0F : 240.0F, this.roomy() ? y - 20.0F : 166.0F);
      }
   }

   /** Only the picture, with the song's name and how far it is. */
   private void cinema(Graphics2D g, double now) {
      if (!this.runs()) {
         return;
      }

      g.setPaint(new GradientPaint(0.0F, 760.0F, Ui.alpha(GROUND, 0), 0.0F, PhoneOS.H, GROUND));
      g.fillRect(0, 760, this.w + 1, PhoneOS.H - 760);
      float long0 = this.w - 72.0F;
      Font tf = strong(34.0F);
      Font bf = plain(20.0F);
      Lang.names(() -> {
         Ui.text(g, tf, Color.WHITE, Ui.fit(g, tf, this.song.title(), 440.0F), 36.0F, 950.0F);
         Ui.text(g, bf, SOFT, Ui.fit(g, bf, this.song.artist(), 440.0F), 34.0F, 982.0F);
      });
      double part = Math.max(0.0, Math.min(1.0, now / Math.max(1.0, this.play.chart.length())));
      g.setColor(RAISED);
      g.fill(slant(36.0F, 1006.0F, long0, 6.0F));
      g.setColor(PINK);
      g.fill(slant(36.0F, 1006.0F, (float)(long0 * part), 6.0F));
   }

   private void lanes(Graphics2D g, long nanos, double now) {
      Play p = this.play;
      Chart c = p.chart;
      Skin.Stage s = this.laneX.length == c.lanes ? this.fits(c.lanes) : null;
      // From the top to the line in this many milliseconds.
      double fall = 1250.0 / (1.0 + (this.cfg().pace - 1.0) * 0.28) * this.rate(now);
      String keys = this.keysOf(c.lanes);
      boolean[] lit = new boolean[c.lanes];
      for (int i = 0; i < c.lanes; i++) {
         List<Play.State> lane = p.lanes.get(i);
         int next = p.next(i);
         boolean busy = next < lane.size() && lane.get(next).held();
         lit[i] = this.down[i] || p.watch && busy;
         if (p.watch && next > 0 && p.lastAt > now - 60.0 && lane.get(next - 1).note.at() > now - 60.0) {
            this.flash[i] = nanos;
         }
      }

      // Where a mod covers the notes, only they are covered: the line, the keys and the light come after them.
      boolean veiled = BeatVeil.any(p.mods);
      if (veiled) {
         this.notes(g, s, p, now, fall, nanos);
         this.veil.draw(g, p, this.front, this.laneX[0], this.laneX[c.lanes - 1] + this.laneW[c.lanes - 1], this.line);
      }

      for (int i = 0; i < c.lanes; i++) {
         float x = this.laneX[i];
         float w = this.laneW[i];
         if (lit[i]) {
            this.litAt[i] = nanos;
         }

         double since = (nanos - this.litAt[i]) / 2.5E8;
         if (s != null && s.lanes.get(i).light != null && this.litAt[i] != 0L && since < 1.0) {
            Skin.Pic l = s.lanes.get(i).light.now(ticks(), s.lightEach);
            // It sinks and fades when the key is let go.
            float h = l.h * this.scale / 1.6F * (float)(1.0 - since);
            Composite was = g.getComposite();
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float)(1.0 - since)));
            sink(g, l, x, this.foot - (480.0F - s.lightY) * this.scale - h, w, h, l.h * this.scale / 1.6F);
            g.setComposite(was);
         } else if (!lit[i]) {
            continue;
         } else if (s == null && this.cfg().flash == 1) {
            Color look = this.paint(i, c.lanes);
            this.stamps.put(g, new Glow(look, w), x, this.line, 1.0F, 421.0F, w + 1.0F, 1.0F, 1.0F, q -> {
               q.setPaint(new GradientPaint(0.0F, -420.0F, Ui.alpha(look, 0), 0.0F, 0.0F, Ui.alpha(look, 110)));
               q.fill(new Rectangle2D.Float(0.0F, -420.0F, w, 420.0F));
            });
         }
      }

      if (s != null && s.keysUnder) {
         this.keys(g, s, keys, i -> lit[i]);
      }

      if (s == null && !this.flat()) {
         this.line(g, keys, i -> lit[i]);
      }

      if (!veiled) {
         this.notes(g, s, p, now, fall, nanos);
      }

      if (s != null) {
         this.front(g, s, keys, i -> lit[i]);
         if (s.bottom != null) {
            Skin.Pic b = s.bottom.now(ticks(), 1000.0 / 60.0);
            if (b.h >= 400.0F) {
               // As high as the screen, which is 480 in its measure: it covers the lanes' upper end, or frames them.
               float k = PhoneOS.H / 480.0F;
               put(g, b, this.mid() - b.w * this.scale * 0.5F, PhoneOS.H - b.h * k, b.w * this.scale, b.h * k);
            } else {
               put(g, b, this.mid() - b.w * this.scale * 0.5F, this.foot - b.h * this.scale, b.w * this.scale, b.h * this.scale);
            }
         }
      } else if (this.flat()) {
         this.line(g, keys, i -> lit[i]);
      }

      for (int i = 0; i < c.lanes; i++) {
         this.burst(g, s, i, c.lanes, nanos, p);
      }

      if (this.runs()) {
         this.numbers(g, s, p, now);
      }
   }

   private void notes(Graphics2D g, Skin.Stage s, Play p, double now, double fall, long nanos) {
      if (s != null && this.roomy() && s.barHigh > 0.0F && this.stage != Stage.FALLS) {
         this.barLines(g, s, p, now, fall);
      }

      AffineTransform was = g.getTransform();
      double t = this.stage == Stage.FALLS ? (nanos - this.fellAt) / 1.0E9 : 0.0;
      for (int i = 0; i < p.chart.lanes; i++) {
         List<Play.State> lane = p.lanes.get(i);
         for (int k = p.next(i); k < lane.size(); k++) {
            Play.State n = lane.get(k);
            float y = this.line - (float)((n.note.at() - now) / fall * this.line);
            if (y < -80.0F) {
               break;
            }

            if (n.over()) {
               continue;
            }

            y = n.held() ? this.line : y;
            float end = n.note.hold() ? Math.min(y, this.line - (float)((n.note.end() - now) / fall * this.line)) : Float.NaN;
            if (t > 0.0) {
               // Lost: each lets go a little after the one below it, and tumbles as it falls.
               double own = Math.max(0.0, t - (this.line - y) / this.line * 0.3 - i * 37 % 5 * 0.02);
               double x = this.laneX[i] + this.laneW[i] * 0.5;
               g.translate(x, y + 1700.0 * own * own);
               g.rotate(((i * 31 + k * 17) % 7 - 3) * 0.45 * own);
               g.translate(-x, -y);
            }

            if (s != null) {
               this.skinned(g, s.lanes.get(i), i, y, end, s, n.held());
            } else {
               this.own(g, i, p.chart.lanes, y, Float.isNaN(end) ? end : Math.max(-60.0F, end), n.held());
            }

            if (t > 0.0) {
               g.setTransform(was);
            }
         }
      }
   }

   private void barLines(Graphics2D g, Skin.Stage s, Play p, double now, double fall) {
      if (this.barsOf != p.chart) {
         this.barsOf = p.chart;
         this.bars = p.chart.bars();
      }

      int i = java.util.Arrays.binarySearch(this.bars, now);
      float left = this.laneX[0];
      float wide = this.laneX[this.laneX.length - 1] + this.laneW[this.laneW.length - 1] - left;
      float h = Math.max(1.0F, s.barHigh * this.scale);
      g.setColor(s.barColor);
      for (i = i < 0 ? -i - 1 : i; i < this.bars.length; i++) {
         float y = this.line - (float)((this.bars[i] - now) / fall * this.line);
         if (y < -h) {
            return;
         }

         bar(g, left, y - h, wide, h);
      }
   }

   /** What flashes at the line when something was hit there. */
   private void burst(Graphics2D g, Skin.Stage s, int lane, int lanes, long nanos, Play p) {
      List<Play.State> all = p.lanes.get(lane);
      int next = p.next(lane);
      boolean held = next < all.size() && all.get(next).held();
      float cx = this.laneX[lane] + this.laneW[lane] * 0.5F;
      float age = (nanos - this.flash[lane]) / 2.2E8F;
      boolean young = this.flash[lane] != 0L && age < 1.0F;
      if (s != null) {
         Skin.Pic[] pics = held && s.hold != null ? s.hold : s.hit;
         if (pics == null || !held && !young) {
            return;
         }

         // It comes in 80 ms and goes in 120, and moves through its pictures once; a held one goes on.
         double ms = held ? ticks() : (nanos - this.flash[lane]) / 1.0E6;
         double each = Math.max(1000.0 / 60.0, 170.0 / pics.length);
         int i = held ? (int)((long)(ms / each) % pics.length) : Math.min(pics.length - 1, (int)(ms / each));
         float size = (pics == s.hold ? s.lanes.get(lane).holdSize : s.lanes.get(lane).hitSize) * this.scale / 1.6F;
         float w = pics[i].w * size;
         float h = pics[i].h * size;
         float a = held ? 1.0F : (float)Math.max(0.0, ms < 80.0 ? ms / 80.0 : 1.0 - (ms - 80.0) / 120.0);
         Composite was = g.getComposite();
         g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, a));
         put(g, pics[i], cx - w * 0.5F, this.line - h * 0.5F, w, h);
         g.setComposite(was);
         return;
      }

      if (!young || this.cfg().flash != 0) {
         return;
      }

      // It grows in steps too small to be seen.
      int step = (int)(age * 24.0F);
      float grown = step / 24.0F;
      float x = this.laneX[lane];
      float w = this.laneW[lane];
      this.stamps.put(g, new Burst(this.look(lane, lanes), step), x, this.line, w * 0.5F + 8.0F, w + 8.0F, w * 1.5F + 8.0F, w + 8.0F, (1.0F - age) * 0.9F, q -> {
         q.translate(-x, 0.0);
         q.setColor(Color.WHITE);
         q.setStroke(new BasicStroke(5.0F * (1.0F - grown) + 1.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
         q.draw(this.shape(lane, lanes, 0.0F, 1.0F + grown * 0.45F));
      });
   }

   private void numbers(Graphics2D g, Skin.Stage s, Play p, double now) {
      double part = Math.max(0.0, Math.min(1.0, now / Math.max(1.0, p.chart.length())));
      boolean roomy = this.roomy();
      float above = roomy ? 0.0F : 66.0F;
      g.setColor(RAISED);
      bar(g, 0.0F, above, this.w, 5.0F);
      g.setColor(PINK);
      bar(g, 0.0F, above, (float)(this.w * part), 5.0F);
      String points = String.format(Locale.ROOT, "%07d", p.score());
      String exact = String.format(Locale.ROOT, "%.2f%%", p.exact() * 100.0);
      if (roomy) {
         this.corner(g, s, p, points, exact);
      } else {
         this.number(g, points, 33.0F, Color.WHITE, 24.0F, 112.0F);
         this.number(g, exact, 20.0F, SUN, 20.0F, 140.0F);
      }

      if (this.online) {
         // In the window where no lanes are.
         float dx = roomy && !this.aside() ? this.w - 240.0F : 0.0F;
         g.translate(dx, 0.0F);
         this.place(g, p);
         Rooms r = source.get();
         int eyes = r.people().stream().filter(o -> o.id == r.me()).mapToInt(o -> o.eyes).sum();
         if (eyes > 0) {
            EYE.draw(g, 32.0F, 220.0F, 24.0F, SOFT);
            Ui.text(g, strong(18.0F), SOFT, String.valueOf(eyes), 50.0F, 227.0F);
         }

         g.translate(-dx, 0.0F);
      }

      if (!p.mods.none() && !roomy) {
         Font cf = strong(17.0F);
         Lang.names(() -> Ui.right(g, cf, SUN, Ui.fit(g, cf, p.mods.codes(), 210.0F), 484.0F, 162.0F));
      }

      if (roomy && p.mods.has(Mod.LIFE)) {
         this.life(g, s, p);
      } else if (p.mods.has(Mod.LIFE)) {
         float full = 150.0F;
         float left = full * (float)p.life();
         g.setColor(RAISED);
         g.fill(slant(206.0F, 96.0F, full, 14.0F));
         g.setColor(p.life() < 0.3 ? PINK : MARKS[2]);
         if (left > 1.0F) {
            g.fill(slant(206.0F, 96.0F, left, 14.0F));
         }

         for (int i = 0; i < p.lives(); i++) {
            Icons.HEART.draw(g, 372.0F + i * 24.0F, 103.0F, 18.0F, PINK);
         }
      }

      float cx = this.mid();
      if (roomy && s != null && s.bursts != null) {
         this.cheer(g, s, p);
      }

      double age = (now - p.lastAt) / this.rate(now);
      boolean fresh = p.last != null && age >= 0.0 && age < 600.0;
      float comboY = 400.0F;
      if (s != null) {
         comboY = s.comboY / 480.0F * PhoneOS.H;
         comboY = roomy ? comboY : Math.max(210.0F, Math.min(this.line - 150.0F, comboY));
      }

      if (p.combo > 2) {
         String n = String.valueOf(p.combo);
         if (s != null && s.digits != null) {
            float w = 0.0F;
            for (char ch : n.toCharArray()) {
               w += s.digits[ch - '0'].w - s.overlap;
            }

            w += s.overlap;
            float k = this.size(w, 320.0F);
            float x = cx - w * k * 0.5F;
            for (char ch : n.toCharArray()) {
               Skin.Pic d = s.digits[ch - '0'];
               put(g, d, x, comboY - d.h * k * 0.5F, d.w * k, d.h * k);
               x += (d.w - s.overlap) * k;
            }
         } else {
            float jump = fresh && p.last != Play.Mark.MISS ? 10.0F * (float)Math.exp(-age / 50.0) : 0.0F;
            // In steps, for what is kept of every font.
            float size = 96.0F + Math.round(jump / 2.0F) * 2.0F;
            float w = 0.0F;
            for (int i = 0; i < n.length(); i++) {
               w += this.sign(g, n.substring(i, i + 1), size);
            }

            this.number(g, n, size, Color.WHITE, cx - w * 0.5F, comboY + 20.0F);
         }
      }

      if (!fresh) {
         return;
      }

      float a = (float)Math.min(1.0, (600.0 - age) / 250.0);
      int m = p.last.ordinal();
      float wordY = 480.0F;
      if (s != null && s.marks[m] != null) {
         Skin.Pic[] pics = s.marks[m];
         Skin.Pic d = pics[(int)(age / 50.0) % pics.length];
         float k = this.size(d.w, 420.0F);
         wordY = s.scoreY / 480.0F * PhoneOS.H;
         wordY = roomy ? wordY : Math.max(260.0F, Math.min(this.line - 80.0F, wordY));
         Composite was = g.getComposite();
         g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, a));
         put(g, d, cx - d.w * k * 0.5F, wordY - d.h * k * 0.5F, d.w * k, d.h * k);
         g.setComposite(was);
      } else {
         float size = 42.0F + Math.round(4.0F * (float)Math.exp(-age / 45.0)) * 2.0F;
         wordY = s != null ? comboY + 90.0F : wordY;
         this.word(g, WORDS[m], size, MARKS[m], cx, wordY, a);
      }

      if (s == null && p.last != Play.Mark.PERFECT && p.last != Play.Mark.MISS && Math.abs(p.lastOff) > 0.5) {
         this.word(g, Lang.t(p.lastOff < 0.0 ? "Early" : "Late"), 18.0F, Color.WHITE, cx, wordY + 30.0F, a * 0.8F);
      }
   }

   /** In the window the score is at the top right, in the numbers of the skin if it has them. */
   private void corner(Graphics2D g, Skin.Stage s, Play p, String points, String exact) {
      float right = this.w - 24.0F;
      float y = 16.0F;
      float k = PhoneOS.H / 768.0F * 0.96F;
      if (s != null && s.score != null) {
         this.digits(g, s, points, right, y, k);
         y += s.score[0].h * k + 6.0F;
      } else {
         this.ended(g, points, 54.0F, Color.WHITE, right, y + 50.0F);
         y += 64.0F;
      }

      if (s != null && s.score != null && s.score[10] != null && s.score[11] != null) {
         this.digits(g, s, exact, right, y, k * 0.6F);
         y += s.score[0].h * k * 0.6F + 6.0F;
      } else {
         this.ended(g, exact, 30.0F, SUN, right, y + 30.0F);
         y += 40.0F;
      }

      if (!p.mods.none()) {
         Font cf = strong(20.0F);
         float at = y + 26.0F;
         Lang.names(() -> Ui.right(g, cf, SUN, Ui.fit(g, cf, p.mods.codes(), 320.0F), right, at));
      }
   }

   private void ended(Graphics2D g, String n, float size, Color ink, float right, float y) {
      float w = 0.0F;
      for (int i = 0; i < n.length(); i++) {
         w += this.sign(g, n.substring(i, i + 1), size);
      }

      this.number(g, n, size, ink, right - w, y);
   }

   private void digits(Graphics2D g, Skin.Stage s, String n, float right, float y, float k) {
      float x = right;
      for (int i = n.length() - 1; i >= 0; i--) {
         char c = n.charAt(i);
         Skin.Pic d = s.score[c == '.' ? 10 : c == '%' ? 11 : c - '0'];
         x -= d.w * k;
         put(g, d, x, y, d.w * k, d.h * k);
         x += s.scoreOverlap * k;
      }
   }

   /** What is left of the life stands beside the lanes, from the bottom up. */
   private void life(Graphics2D g, Skin.Stage s, Play p) {
      int n = this.laneX.length;
      float x = this.laneX[n - 1] + this.laneW[n - 1] + 3.0F;
      float left = (float)p.life();
      if (s != null && s.lifeFill != null) {
         AffineTransform was = g.getTransform();
         Shape clip = g.getClip();
         float k = PhoneOS.H / 768.0F * 0.7F;
         g.translate(x, PhoneOS.H);
         g.rotate(-Math.PI / 2.0);
         if (s.lifeBack != null) {
            put(g, s.lifeBack, 0.0F, 0.0F, s.lifeBack.w * k, s.lifeBack.h * k);
         }

         Skin.Pic f = s.lifeFill.now(ticks(), 1000.0 / 60.0);
         g.clip(new Rectangle2D.Float(s.lifeX * k, s.lifeY * k, s.lifeFill.w * k * left, s.lifeFill.h * k));
         put(g, f, s.lifeX * k, s.lifeY * k, f.w * k, f.h * k);
         g.setTransform(was);
         g.setClip(clip);
         x += (s.lifeBack == null ? s.lifeFill.h + s.lifeY : s.lifeBack.h) * k;
      } else {
         float full = 420.0F;
         x += s != null && s.right != null ? s.right.w * this.scale / 1.6F : 0.0F;
         g.setColor(RAISED);
         bar(g, x + 10.0F, PhoneOS.H - 40.0F - full, 14.0F, full);
         g.setColor(p.life() < 0.3 ? PINK : MARKS[2]);
         bar(g, x + 10.0F, PhoneOS.H - 40.0F - full * left, 14.0F, full * left);
         x += 24.0F;
      }

      for (int i = 0; i < p.lives(); i++) {
         Icons.HEART.draw(g, x + 22.0F, PhoneOS.H - 50.0F - i * 30.0F, 22.0F, PINK);
      }
   }

   /** The skin's figure comes in at every hundred in a row. */
   private void cheer(Graphics2D g, Skin.Stage s, Play p) {
      long now = System.nanoTime();
      int hundreds = p.combo / 100;
      if (hundreds > this.hundreds) {
         this.burstAt = now;
         this.bursts++;
      }

      this.hundreds = hundreds;
      double t = (now - this.burstAt) / 1.0E9;
      if (this.burstAt == 0L || t > 1.5) {
         return;
      }

      Skin.Pic b = s.bursts[this.bursts % s.bursts.length];
      boolean left = s.burstSide == 0 || s.burstSide == 2 && this.bursts % 2 == 0;
      float k = Math.min(PhoneOS.H / 768.0F, PhoneOS.H / Math.max(1.0F, b.h));
      float w = b.w * k;
      float in = 1.0F - (float)Math.pow(1.0 - Math.min(1.0, t / 0.35), 3.0);
      float x = left ? -w * 0.4F * (1.0F - in) : this.w - w + w * 0.4F * (1.0F - in);
      Composite was = g.getComposite();
      g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.8F * in * (float)Math.min(1.0, (1.5 - t) / 0.6)));
      put(g, b, x, PhoneOS.H - b.h * k, w, b.h * k);
      g.setComposite(was);
   }

   // ------------------------------------------------------------------ rooms

   private void openRoom() {
      this.writing = -1;
      source.get().make(this.roomName, this.roomWord);
   }

   private void enter() {
      Rooms.Card c = this.asks;
      this.asks = null;
      this.writing = -1;
      if (c != null) {
         source.get().join(c, this.askWord);
      }
   }

   private void leaveRoom() {
      if (System.nanoTime() - this.backAt < 3_000_000_000L) {
         source.get().leave();
         this.page = Page.ROOMS;
         this.scroll = 0.0F;
      } else {
         this.backAt = System.nanoTime();
         this.say(source.get().own() ? "Once more to close the room" : "Once more to leave the room");
      }
   }

   private void put(Shelf.Song s, Shelf.Level l) {
      Mods m = this.mods().shared();
      int seconds;
      try {
         // As long as it takes with them, and only those that do something in it.
         Play p = Shelf.play(l, m);
         m = p.mods;
         seconds = (int)(m.tempo(p.chart).time(0.0, p.chart.length()) / 1000.0);
      } catch (IOException | RuntimeException e) {
         this.say("This song can't be read");
         return;
      }

      source.get().add(new Rooms.Song(l.key(), s.title(), s.artist(), l.version(), l.lanes(), l.set(), seconds, "", m.toString()));
      this.picking = false;
      this.sound.stop();
      this.page = Page.ROOM;
      this.scroll = 0.0F;
   }

   private void field(Graphics2D g, int n, String hint, float y) {
      boolean on = this.writing == n;
      g.setColor(on ? RAISED : PLATE);
      g.fill(slant(24.0F, y, 464.0F, 58.0F));
      Font f = plain(22.0F);
      String all = this.written(n);
      if (all.isEmpty() && !on) {
         Ui.text(g, f, SOFT, hint, 48.0F, y + 37.0F);
      } else {
         String shown = all;
         while (!shown.isEmpty() && Ui.width(g, f, shown) > 400.0F) {
            shown = shown.substring(shown.offsetByCodePoints(0, 1));
         }

         String fits = shown;
         Lang.names(() -> Ui.text(g, f, Color.WHITE, fits, 48.0F, y + 37.0F));
         if (on && System.currentTimeMillis() / 530L % 2L == 0L) {
            g.setColor(SUN);
            g.fillRect((int)(50.0F + Ui.width(g, f, fits)), (int)y + 16, 2, 27);
         }
      }

      this.hits.add(20.0F, y, 472.0F, 58.0F, () -> this.writing = n);
   }

   /** On the way in. True if there is nothing else to draw. */
   private boolean entering(Graphics2D g) {
      if (source.get().state() == Rooms.State.OUT) {
         return false;
      }

      Ui.center(g, strong(30.0F), Color.WHITE, "Getting ready\u2026", PhoneOS.W * 0.5F, 500.0F);
      this.button(g, "Cancel", 156.0F, 540.0F, 200.0F, false, () -> source.get().leave());
      return true;
   }

   private void rooms(Graphics2D g) {
      Rooms r = source.get();
      r.look();
      this.head(g, "Rooms", this::shelfPage);
      if (this.entering(g)) {
         return;
      }

      if (this.asks != null) {
         Rooms.Card c = this.asks;
         Font f = strong(32.0F);
         Lang.names(() -> Ui.center(g, f, Color.WHITE, Ui.fit(g, f, c.name(), 440.0F), PhoneOS.W * 0.5F, 250.0F));
         this.field(g, 2, "Password", 290.0F);
         this.button(g, "Join", 266.0F, 370.0F, 206.0F, true, this::enter);
         this.button(g, "Cancel", 40.0F, 370.0F, 206.0F, false, () -> this.asks = null);
         return;
      }

      this.button(g, "Open a Room", 40.0F, 160.0F, 432.0F, true, () -> {
         this.page = Page.MAKE;
         this.writing = 0;
      });
      String ip = Lang.t("In a room, you and whoever opened it can see each other's IP address.");
      float below = 248.0F;
      for (String l : Ui.lines(g, plain(16.0F), ip, 430.0F)) {
         Ui.center(g, plain(16.0F), SOFT, l, PhoneOS.W * 0.5F, below);
         below += 22.0F;
      }

      List<Rooms.Card> all = r.cards();
      float top = below + 4.0F;
      this.top = top;
      this.most = Math.max(0.0F, all.size() * 96.0F - (PhoneOS.HOME_BAR_ZONE - top));
      this.scroll = Math.min(this.scroll, this.most);
      if (all.isEmpty()) {
         Ui.center(g, strong(26.0F), Color.WHITE, r.listed() ? "No open rooms" : "Looking for rooms\u2026", PhoneOS.W * 0.5F, 520.0F);
         return;
      }

      Shape clip = g.getClip();
      g.clipRect(0, (int)top, PhoneOS.W, PhoneOS.H);
      for (int i = 0; i < all.size(); i++) {
         float y = top + i * 96.0F - this.scroll;
         if (y + 96.0F < top || y > PhoneOS.H) {
            continue;
         }

         Rooms.Card c = all.get(i);
         g.setColor(PLATE);
         g.fill(slant(24.0F, y, 464.0F, 84.0F));
         g.setColor(c.plays() ? PINK : SUN);
         g.fill(slant(24.0F, y, 12.0F, 84.0F));
         Font nf = strong(24.0F);
         Font bf = plain(17.0F);
         Lang.names(() -> Ui.text(g, nf, Color.WHITE, Ui.fit(g, nf, c.name(), 300.0F), 58.0F, y + 36.0F));
         String about = c.host() + (c.song().isEmpty() ? "" : "  \u00B7  " + c.song());
         Lang.names(() -> Ui.text(g, bf, SOFT, Ui.fit(g, bf, about, 390.0F), 54.0F, y + 64.0F));
         Ui.right(g, strong(20.0F), c.people() >= Rooms.MOST_PEOPLE ? PINK : SUN, c.people() + "/" + Rooms.MOST_PEOPLE, 466.0F, y + 34.0F);
         if (c.locked()) {
            Icons.LOCK.draw(g, 386.0F, y + 27.0F, 20.0F, SOFT);
         }

         this.hit(24.0F, y, 464.0F, 84.0F, () -> {
            if (c.locked()) {
               this.asks = c;
               this.askWord = "";
               this.writing = 2;
            } else {
               r.join(c, "");
            }
         });
      }

      g.setClip(clip);
   }

   private void make(Graphics2D g) {
      this.head(g, "Open a Room", () -> {
         source.get().leave();
         this.page = Page.ROOMS;
      });
      if (this.entering(g)) {
         return;
      }

      this.field(g, 0, "Name of the room", 170.0F);
      this.field(g, 1, "Password (if you want one)", 242.0F);
      this.button(g, "Open", 96.0F, 330.0F, 320.0F, true, this::openRoom);
   }

   private void cross(Graphics2D g, float cx, float cy, Runnable run) {
      g.setStroke(new BasicStroke(2.6F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.setColor(SOFT);
      g.draw(new java.awt.geom.Line2D.Float(cx - 6.0F, cy - 6.0F, cx + 6.0F, cy + 6.0F));
      g.draw(new java.awt.geom.Line2D.Float(cx - 6.0F, cy + 6.0F, cx + 6.0F, cy - 6.0F));
      this.hit(cx - 20.0F, cy - 20.0F, 40.0F, 40.0F, run);
   }

   private void room(Graphics2D g) {
      Rooms r = source.get();
      if (r.state() != Rooms.State.IN) {
         this.page = Page.ROOMS;
         return;
      }

      this.round(g, 50.0F, 112.0F, Icons.CHEVRON_LEFT, this::leaveRoom);
      Font hf = strong(32.0F);
      Lang.names(() -> Ui.text(g, hf, Color.WHITE, Ui.fit(g, hf, r.name(), r.locked() ? 320.0F : 360.0F), 100.0F, 124.0F));
      if (r.locked()) {
         Icons.LOCK.draw(g, 462.0F, 112.0F, 24.0F, SOFT);
      }

      boolean own = r.own();
      List<Rooms.Person> people = r.people();
      List<Rooms.Song> songs = r.songs();
      List<Rooms.Person> table = r.table();
      Rooms.Song now = r.now();
      this.top = 152.0F;
      Shape clip = g.getClip();
      g.clipRect(0, 152, PhoneOS.W, 796);
      float y = 160.0F - this.scroll;
      for (int i = 0; i < people.size(); i++) {
         Rooms.Person p = people.get(i);
         float x = 24.0F + i % 2 * 236.0F;
         float py = y + i / 2 * 48.0F;
         g.setColor(p.id == r.me() ? RAISED : PLATE);
         g.fill(slant(x, py, 228.0F, 40.0F));
         g.setColor(p.has ? MARKS[2] : SOFT);
         g.fill(slant(x, py, 10.0F, 40.0F));
         Font f = strong(19.0F);
         Lang.names(() -> Ui.text(g, f, i(people, p) == 0 ? SUN : Color.WHITE, Ui.fit(g, f, p.name, 160.0F), x + 24.0F, py + 27.0F));
         if (own && p.id != r.me()) {
            this.cross(g, x + 206.0F, py + 20.0F, () -> r.out(p.id));
         }
      }

      y += (people.size() + 1) / 2 * 48.0F + 16.0F;
      if (now != null) {
         Ui.text(g, strong(20.0F), SOFT, "Playing now", 30.0F, y + 18.0F);
         y = this.entry(g, now, y + 30.0F, PINK, null, null);
         y = this.board(g, table, y, Rooms.MOST_PEOPLE) + 8.0F;
         // The best of those who still play; a tap on a row looks at that one.
         Rooms.Person best = table.stream().filter(p -> seen(r, p)).findFirst().orElse(null);
         if (best != null) {
            float by = y;
            g.setColor(SUN);
            g.fill(slant(116.0F, by, 280.0F, 54.0F));
            String s = Lang.t("Watch");
            Font f = Ui.smaller(g, strong(23.0F), s, 190.0F);
            float w = Ui.width(g, f, s);
            EYE.draw(g, 256.0F - w * 0.5F - 10.0F, by + 27.0F, 28.0F, GROUND);
            Ui.text(g, f, GROUND, s, 256.0F - w * 0.5F + 14.0F, by + 35.0F);
            this.hit(110.0F, by, 292.0F, 54.0F, () -> this.lookOn(best.id));
            y += 72.0F;
         }
      }

      Ui.text(g, strong(20.0F), SOFT, "Up next", 30.0F, y + 18.0F);
      y += 30.0F;
      if (songs.isEmpty()) {
         Ui.center(g, plain(19.0F), SOFT, "No songs yet. Anybody can add one.", PhoneOS.W * 0.5F, y + 34.0F);
         y += 60.0F;
      }

      String mine = people.stream().filter(p -> p.id == r.me()).map(p -> p.name).findFirst().orElse("");
      for (int i = 0; i < songs.size(); i++) {
         Rooms.Song s = songs.get(i);
         Runnable gone = own || s.by().equals(mine) ? () -> r.take(s) : null;
         y = this.entry(g, s, y, i == 0 ? SUN : PLATE, gone, own && i > 0 ? () -> r.first(s) : null);
         if (this.shelf.read() && this.shelf.level(s.key()) == null) {
            this.missing(g, s, y - 6.0F);
            y += 76.0F;
         }
      }

      if (now == null && !table.isEmpty()) {
         Ui.text(g, strong(20.0F), SOFT, "Last song", 30.0F, y + 18.0F);
         y = this.board(g, table, y + 30.0F, Rooms.MOST_PEOPLE);
      }

      g.setClip(clip);
      this.most = Math.max(0.0F, y + this.scroll - 940.0F);
      this.scroll = Math.min(this.scroll, this.most);
      if (own) {
         this.button(g, "Add a Song", 40.0F, 960.0F, 206.0F, false, this::pick);
         boolean can = r.canBegin();
         this.button(g, now != null ? "Playing\u2026" : "Start", 266.0F, 960.0F, 206.0F, can, can ? r::begin : () -> this.say(songs.isEmpty() ? "Add a song first" : now != null ? "Wait until the song is over" : "Nobody has this song"));
      } else {
         this.button(g, "Add a Song", 96.0F, 960.0F, 320.0F, true, this::pick);
      }
   }

   private static int i(List<Rooms.Person> all, Rooms.Person p) {
      return all.indexOf(p);
   }

   private void pick() {
      this.picking = true;
      this.page = Page.SHELF;
      this.scroll = 0.0F;
   }

   /** A song in the room; returns where the next thing goes. */
   private float entry(Graphics2D g, Rooms.Song s, float y, Color edge, Runnable gone, Runnable first) {
      g.setColor(PLATE);
      g.fill(slant(24.0F, y, 464.0F, 74.0F));
      g.setColor(edge);
      g.fill(slant(24.0F, y, 12.0F, 74.0F));
      Font tf = strong(21.0F);
      Font bf = plain(16.0F);
      boolean here = edge != PINK && this.shelf.read() && this.shelf.level(s.key()) != null;
      float x = here ? 36.0F : 0.0F;
      if (here) {
         boolean on = this.heard.equals(s.key());
         (on ? Icons.SPEAKER : Icons.PLAY).draw(g, 62.0F, y + 37.0F, 22.0F, on ? SUN : SOFT);
         this.hit(24.0F, y, 366.0F, 74.0F, () -> this.hear(s.key()));
      }

      Lang.names(() -> Ui.text(g, tf, Color.WHITE, Ui.fit(g, tf, s.title(), 340.0F - x), 56.0F + x, y + 32.0F));
      String mods = s.mods().isEmpty() ? "" : Mods.read(s.mods()).codes() + "  \u00B7  ";
      String about = mods + s.lanes() + "K  \u00B7  " + s.version() + "  \u00B7  " + time(s.secs() * 1000.0) + (s.by().isEmpty() ? "" : "  \u00B7  " + s.by());
      Lang.names(() -> Ui.text(g, bf, SOFT, Ui.fit(g, bf, about, 340.0F - x), 52.0F + x, y + 57.0F));
      if (first != null) {
         Icons.ARROW_UP.draw(g, 416.0F, y + 37.0F, 22.0F, SUN);
         this.hit(396.0F, y + 10.0F, 40.0F, 54.0F, first);
      }

      if (gone != null) {
         this.cross(g, 458.0F, y + 37.0F, gone);
      }

      return y + 82.0F;
   }

   /** This phone does not have it: where it is to be had, and a way to put it in. */
   private void missing(Graphics2D g, Rooms.Song s, float y) {
      g.setColor(RAISED);
      g.fill(slant(24.0F, y, 464.0F, 66.0F));
      String t = Lang.t("You don't have this song");
      Ui.text(g, Ui.smaller(g, plain(17.0F), t, 190.0F), Color.WHITE, t, 44.0F, y + 39.0F);
      String[] names = {"Get It", "Add Files"};
      for (int i = 0; i < 2; i++) {
         float x = 246.0F + i * 116.0F;
         g.setColor(i == 0 ? SUN : PLATE);
         g.fill(slant(x, y + 11.0F, 108.0F, 44.0F));
         String n = Lang.t(names[i]);
         Ui.center(g, Ui.smaller(g, strong(18.0F), n, 90.0F), i == 0 ? GROUND : Color.WHITE, n, x + 54.0F, y + 39.0F);
         this.hit(x, y + 8.0F, 108.0F, 50.0F, i == 0 ? () -> Device.get().openLink(s.link()) : this::choose);
      }
   }

   private float board(Graphics2D g, List<Rooms.Person> table, float y, int most) {
      Rooms r = source.get();
      int me = r.me();
      for (int i = 0; i < Math.min(most, table.size()); i++) {
         Rooms.Person p = table.get(i);
         float py = y + i * 56.0F;
         boolean seen = seen(r, p);
         if (seen) {
            this.hit(24.0F, py, 464.0F, 48.0F, () -> this.lookOn(p.id));
         }

         g.setColor(p.id == me ? RAISED : PLATE);
         g.fill(slant(24.0F, py, 464.0F, 48.0F));
         Ui.center(g, strong(24.0F), i == 0 ? SUN : Color.WHITE, String.valueOf(i + 1), 52.0F, py + 33.0F);
         Font f = strong(20.0F);
         float x = seen ? 112.0F : 80.0F;
         if (seen) {
            EYE.draw(g, 92.0F, py + 24.0F, 24.0F, SUN);
         }

         Lang.names(() -> Ui.text(g, f, p.over ? SOFT : Color.WHITE, Ui.fit(g, f, p.name, 250.0F - x), x, py + 32.0F));
         Ui.right(g, plain(16.0F), SOFT, String.format(Locale.ROOT, "%.2f%%", p.exact * 100.0), 344.0F, py + 31.0F);
         Ui.right(g, strong(23.0F), i == 0 ? SUN : Color.WHITE, String.format(Locale.ROOT, "%07d", p.score), 466.0F, py + 33.0F);
      }

      return y + Math.min(most, table.size()) * 56.0F;
   }

   /** The player's place in the room, and how far it is to the next. */
   private void place(Graphics2D g, Play p) {
      List<Rooms.Person> table = source.get().table();
      int me = source.get().me();
      int at = 0;
      while (at < table.size() && table.get(at).id != me) {
         at++;
      }

      if (at >= table.size() || table.size() < 2) {
         return;
      }

      Ui.text(g, strong(26.0F), at == 0 ? SUN : Color.WHITE, (at + 1) + "/" + table.size(), 20.0F, 176.0F);
      Rooms.Person other = table.get(at == 0 ? 1 : at - 1);
      Font f = strong(16.0F);
      String far = other.name + "  " + String.format(Locale.ROOT, "%+d", other.score - p.score());
      Lang.names(() -> Ui.text(g, f, SOFT, Ui.fit(g, f, far, 190.0F), 18.0F, 198.0F));
   }

   private void paused(Graphics2D g, PhoneOS os) {
      Skin.Stage s = this.roomy() ? this.fits(this.laneX.length) : null;
      boolean own = s == null || s.pauseBack == null;
      g.setColor(new Color(16, 6, 26, own ? 225 : 120));
      g.fillRect(-(int)this.off - 1, 0, this.w + 2, PhoneOS.H);
      if (!own) {
         put(g, s.pauseBack, -this.off, 0.0F, this.w, PhoneOS.H);
      }

      os.corners(g, this.hits, PhoneOS.W + this.off - 48.0F, this.roomy() ? 48.0F : 112.0F, Color.WHITE);
      if (s != null && s.pauseGo != null && s.pauseAgain != null && s.pauseLeave != null) {
         // Where everybody has them: many skins write the words on the picture behind.
         this.choice(g, s.pauseGo, 313.0F, this::resume);
         this.choice(g, s.pauseAgain, 570.0F, () -> this.begin(this.level));
         this.choice(g, s.pauseLeave, 820.0F, this::leave);
         this.beside = -this.off;
         this.hits.shift(this.beside);
         g.translate(this.beside, 0.0F);
         this.loudRows(g, this.speedRow(g, 760.0F));
         g.translate(-this.beside, 0.0F);
         this.hits.shift(0.0F);
         this.beside = 0.0F;
         return;
      }

      g.setColor(PINK);
      g.fill(slant(-this.off - 40.0F, 312.0F, this.w + 88.0F, 92.0F));
      Ui.center(g, strong(50.0F), Color.WHITE, "Paused", PhoneOS.W * 0.5F, 376.0F);
      this.button(g, "Go on", 96.0F, 440.0F, 320.0F, true, this::resume);
      this.button(g, "Start again", 96.0F, 518.0F, 320.0F, false, () -> this.begin(this.level));
      this.button(g, "Leave", 96.0F, 596.0F, 320.0F, false, this::leave);
      this.loudRows(g, this.speedRow(g, 690.0F));
   }

   private void choice(Graphics2D g, Skin.Pic p, float cy, Runnable run) {
      float k = Math.min(PhoneOS.H / 768.0F, Math.min(1300.0F / Math.max(1.0F, p.w), 240.0F / Math.max(1.0F, p.h)));
      float w = p.w * k;
      float h = p.h * k;
      put(g, p, (PhoneOS.W - w) * 0.5F, cy - h * 0.5F, w, h);
      this.hits.add((PhoneOS.W - w) * 0.5F, cy - h * 0.5F, w, h, run);
   }

   private void over(Graphics2D g) {
      Play p = this.play;
      g.setColor(new Color(26, 11, 36, 238));
      g.fillRect(-(int)this.off - 1, 0, this.w + 2, PhoneOS.H);
      g.setColor(PINK);
      g.fill(slant(-this.off - 60.0F, 130.0F, this.w + 128.0F, 270.0F));
      Skin.Stage look = this.roomy() ? this.fits(this.laneX.length) : null;
      Skin.Pic letter = look == null ? null : look.grades.get(p.exact() >= 1.0 && !p.failed() && look.grades.containsKey("SS") ? "SS" : p.grade());
      if (letter != null) {
         float k = Math.min(230.0F / Math.max(1.0F, letter.w), 250.0F / Math.max(1.0F, letter.h));
         put(g, letter, 118.0F - letter.w * k * 0.5F, 265.0F - letter.h * k * 0.5F, letter.w * k, letter.h * k);
      } else {
         Ui.center(g, strong(270.0F), SUN, p.grade(), 128.0F, 360.0F);
      }

      float x = 246.0F;
      Font tf = strong(26.0F);
      Lang.names(() -> Ui.text(g, tf, Color.WHITE, Ui.fit(g, tf, this.seat != null ? this.seat.of.song.title() : this.song.title(), 230.0F), x + 14.0F, 190.0F));
      Font vf = plain(18.0F);
      Lang.names(() -> Ui.text(g, vf, new Color(0xFFE3EC), Ui.fit(g, vf, this.seat != null ? this.seat.of.name : this.level.version(), 230.0F), x + 9.0F, 218.0F));
      Ui.text(g, strong(52.0F), Color.WHITE, String.format(Locale.ROOT, "%07d", p.score()), x, 284.0F);
      Ui.text(g, strong(28.0F), Color.WHITE, String.format(Locale.ROOT, "%.2f%%", p.exact() * 100.0), x - 5.0F, 322.0F);
      String under = p.failed() ? "Failed" : this.seat != null ? "" : p.watch ? "It played by itself" : this.record ? "New record!" : p.marks[4] == 0 ? "Not one missed!" : "";
      if (!under.isEmpty()) {
         String s = Lang.t(under);
         Ui.text(g, Ui.smaller(g, strong(23.0F), s, 230.0F), SUN, s, x - 11.0F, 362.0F);
      }

      if (!p.mods.none()) {
         Font cf = strong(18.0F);
         String codes = p.mods.codes() + "   " + String.format(Locale.ROOT, "%.2f\u00D7", p.mods.worth());
         Lang.names(() -> Ui.right(g, cf, Color.WHITE, Ui.fit(g, cf, codes, 440.0F), 478.0F, 389.0F));
      }

      if (this.online || this.seat != null) {
         this.board(g, source.get().table(), 424.0F, 9);
         this.button(g, "To the Room", 96.0F, 960.0F, 320.0F, true, this::leave);
         return;
      }

      for (int i = 0; i < 6; i++) {
         float y = 424.0F + i * 56.0F;
         g.setColor(PLATE);
         g.fill(slant(36.0F, y, 440.0F, 46.0F));
         g.setColor(i < 5 ? MARKS[i] : Color.WHITE);
         g.fill(slant(36.0F, y, 10.0F, 46.0F));
         if (i < 5) {
            String word = WORDS[i];
            Lang.names(() -> Ui.text(g, strong(22.0F), Color.WHITE, word, 66.0F, y + 31.0F));
         } else {
            Ui.text(g, strong(22.0F), Color.WHITE, "Longest row", 66.0F, y + 31.0F);
         }

         Ui.right(g, strong(24.0F), i < 5 ? MARKS[i] : Color.WHITE, String.valueOf(i < 5 ? p.marks[i] : p.longest), 456.0F, y + 31.0F);
      }

      int off = (int)Math.round(p.off());
      float y = 780.0F;
      if (!p.watch && Math.abs(off) >= 5 && p.longest >= 10) {
         String s = Lang.f(off < 0 ? "You press {} ms early on average." : "You press {} ms late on average.", Math.abs(off));
         Ui.center(g, Ui.smaller(g, plain(18.0F), s, 440.0F), SOFT, s, PhoneOS.W * 0.5F, y + 10.0F);
         this.button(g, "Set the Sound to That", 96.0F, y + 26.0F, 320.0F, false, () -> {
            this.cfg().delay = Math.max(-300, Math.min(300, this.cfg().delay + off));
            this.save();
            this.say("Done");
            this.begin(this.level);
         });
         y += 106.0F;
      }

      this.button(g, "Play Again", 40.0F, y, 206.0F, true, () -> this.begin(this.level));
      this.button(g, "Leave", 266.0F, y, 206.0F, false, this::leave);
   }

   // ------------------------------------------------------------------ redrawing

   private boolean runs() {
      return this.page == Page.PLAY && (this.stage == Stage.RUNS || this.stage == Stage.WAITS);
   }

   @Override
   public boolean moving() {
      return this.runs() || this.page == Page.PLAY && this.stage == Stage.FALLS || this.page == Page.MODS && this.modsPage.moving();
   }

   @Override
   public int stateHash() {
      int h = source.get().revision() * 127 + this.hits.revision() * 31 + this.revision + this.busy.get() * 7 + Math.round(this.scroll) * 131 + this.page.ordinal() * 17 + this.stage.ordinal();
      if (this.moving()) {
         h = h * 31 + (int)(System.nanoTime() / 4_000_000L);
      }

      if (this.searches() || this.writes()) {
         h = h * 31 + (int)(System.currentTimeMillis() / 530L % 2L);
      }

      return h * 31 + (System.nanoTime() - this.noteAt < 3_200_000_000L ? 1 : 0);
   }

   @Override
   public boolean darkStatusBar() {
      return true;
   }
}
