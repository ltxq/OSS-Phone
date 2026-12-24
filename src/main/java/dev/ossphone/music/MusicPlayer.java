package dev.ossphone.music;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import dev.ossphone.os.Device;
import dev.ossphone.tiktok.web.WebEngineOptions;
import dev.ossphone.web.PhonePage;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The player's own songs. They stay where they are on the computer; the list only remembers their places. They play in
 * a page nobody sees (PhonePage), which knows MP3, M4A, FLAC and more, and go on while the phone is put away.
 */
public final class MusicPlayer {
   public static final String[] KINDS = {"mp3", "m4a", "aac", "flac", "wav", "ogg", "opus"};

   public enum Repeat { OFF, ALL, ONE }

   /** OWN: as the player put them. */
   public enum Sort { OWN, TITLE, ARTIST }

   /** A song of the list. */
   public static final class Song {
      private final int id;
      private final Path file;
      public final String title;
      public final String artist;
      /** Did not play the last time. */
      private volatile boolean bad;

      private Song(int id, Path file, Tags tags) {
         this.id = id;
         this.file = file;
         this.title = tags.title;
         this.artist = tags.artist;
      }

      public boolean bad() {
         return this.bad;
      }
   }

   /** What music.json holds. */
   private static final class Saved {
      List<String> songs = new ArrayList<>();
      /** Files of the music folder that were taken off the list. */
      List<String> hidden = new ArrayList<>();
      float volume = 1.0F;
      boolean shuffle;
      Repeat repeat = Repeat.ALL;
      Sort sort = Sort.OWN;
      /** All songs in the player's own order; new ones follow. */
      List<String> order = new ArrayList<>();
      /** Names and the files in them, in order. */
      java.util.Map<String, List<String>> playlists = new java.util.LinkedHashMap<>();
   }

   private static final Logger LOGGER = LoggerFactory.getLogger("ossphone-music");
   private static final MusicPlayer INSTANCE = new MusicPlayer();
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
   private static final int MAX_SONGS = 2000;
   private static final int COVER = 440;
   /** A paused player lets go of its page after this long. */
   private static final long CLOSE_NANOS = 120_000_000_000L;
   private static final long CLOCK_NANOS = 400_000_000L;

   private final Object lock = new Object();
   private Saved saved;
   private volatile List<Song> songs = List.of();
   private boolean scanning;
   private volatile boolean scanned;
   private int nextId = 1;
   private SongServer server;
   private PhonePage page;
   private boolean pageReady;
   private Thread watcher;
   private volatile Song current;
   private volatile boolean playing;
   private volatile double time;
   private volatile double duration;
   private volatile long toldNanos;
   private long pausedNanos;
   private int badInRow;
   private List<Song> order = List.of();
   /** The playlist that plays, or null for all songs. */
   private volatile String from;
   private volatile BufferedImage cover;
   private volatile int revision;

   private MusicPlayer() {
   }

   public static MusicPlayer get() {
      return INSTANCE;
   }

   // ------------------------------------------------------------------ the list

   private static Path file() {
      return Device.get().dataDir().resolve("music.json");
   }

   /** Files put here show up in the list by themselves. */
   public static Path folder() {
      return Device.get().dataDir().resolve("music");
   }

   private Saved saved() {
      synchronized (this.lock) {
         if (this.saved == null) {
            this.saved = new Saved();
            try {
               if (Files.exists(file())) {
                  Saved read = GSON.fromJson(Files.readString(file()), Saved.class);
                  if (read != null && read.songs != null && read.hidden != null) {
                     this.saved = read;
                     this.saved.repeat = read.repeat == null ? Repeat.ALL : read.repeat;
                     this.saved.sort = read.sort == null ? Sort.OWN : read.sort;
                     this.saved.order = read.order == null ? new ArrayList<>() : read.order;
                     this.saved.playlists = read.playlists == null ? new java.util.LinkedHashMap<>() : read.playlists;
                  }
               }
            } catch (IOException | RuntimeException e) {
               LOGGER.warn("Could not read music.json");
            }
         }

         return this.saved;
      }
   }

   private void save() {
      synchronized (this.lock) {
         try {
            Files.createDirectories(file().getParent());
            Files.writeString(file(), GSON.toJson(this.saved()));
         } catch (IOException | RuntimeException e) {
            LOGGER.warn("Could not save music.json");
         }
      }
   }

   public static boolean isSong(Path p) {
      String name = p.getFileName().toString().toLowerCase(Locale.ROOT);
      for (String kind : KINDS) {
         if (name.endsWith("." + kind) && !name.startsWith("._")) {
            return true;
         }
      }

      return false;
   }

   /** Looks for the songs again; call when the app opens. */
   public void scan() {
      synchronized (this.lock) {
         if (this.scanning) {
            return;
         }

         this.scanning = true;
      }

      Thread.ofPlatform().daemon(true).name("ossphone-music-scan").start(() -> {
         try {
            List<Path> found = new ArrayList<>();
            Set<String> hidden;
            synchronized (this.lock) {
               this.saved().songs.forEach(s -> found.add(Path.of(s)));
               hidden = Set.copyOf(this.saved().hidden);
            }

            Path folder = folder().toAbsolutePath();
            Files.createDirectories(folder);
            try (Stream<Path> in = Files.walk(folder, 4)) {
               in.filter(p -> isSong(p) && !hidden.contains(p.toString())).sorted(Comparator.comparing(Path::toString)).forEach(found::add);
            }

            List<Song> before = this.songs;
            List<Song> now = new ArrayList<>();
            for (Path p : found.stream().distinct().limit(MAX_SONGS).toList()) {
               if (Files.isRegularFile(p)) {
                  Song known = before.stream().filter(s -> s.file.equals(p)).findFirst().orElse(null);
                  now.add(known != null ? known : new Song(this.nextId++, p, Tags.read(p)));
               }
            }

            synchronized (this.lock) {
               this.songs = this.sorted(now);
            }
         } catch (IOException | RuntimeException e) {
            LOGGER.warn("Could not look for songs", e);
         } finally {
            synchronized (this.lock) {
               this.scanning = false;
            }

            this.scanned = true;
            this.revision++;
         }
      });
   }

   /** Puts files on the list. */
   public void add(List<Path> files) {
      synchronized (this.lock) {
         for (Path p : files) {
            String s = p.toAbsolutePath().toString();
            if (isSong(p)) {
               this.saved().hidden.remove(s);
               if (!this.saved().songs.contains(s) && !p.toAbsolutePath().startsWith(folder().toAbsolutePath())) {
                  this.saved().songs.add(s);
               }
            }
         }
      }

      this.save();
      this.scan();
   }

   private List<Song> sorted(List<Song> all) {
      List<Song> out = new ArrayList<>(all);
      Comparator<Song> title = Comparator.comparing(s -> s.title, String.CASE_INSENSITIVE_ORDER);
      switch (this.saved().sort) {
         case TITLE -> out.sort(title);
         // Those without one at the end.
         case ARTIST -> out.sort(Comparator.comparing((Song s) -> s.artist.isEmpty()).thenComparing(s -> s.artist, String.CASE_INSENSITIVE_ORDER).thenComparing(title));
         default -> {
            java.util.Map<String, Integer> at = new java.util.HashMap<>();
            this.saved().order.forEach(f -> at.putIfAbsent(f, at.size()));
            out.sort(Comparator.comparingInt(s -> at.getOrDefault(s.file.toString(), Integer.MAX_VALUE)));
         }
      }

      return List.copyOf(out);
   }

   public Sort sort() {
      return this.saved().sort;
   }

   public void sort(Sort by) {
      synchronized (this.lock) {
         this.saved().sort = by;
         this.songs = this.sorted(this.songs);
      }

      this.save();
      this.revision++;
   }

   // ------------------------------------------------------------------ playlists

   public List<String> playlists() {
      synchronized (this.lock) {
         return List.copyOf(this.saved().playlists.keySet());
      }
   }

   /** Songs of a playlist, or all of them for null. */
   public List<Song> songs(String playlist) {
      if (playlist == null) {
         return this.songs;
      }

      synchronized (this.lock) {
         List<String> files = this.saved().playlists.get(playlist);
         if (files == null) {
            return List.of();
         }

         java.util.Map<String, Song> known = new java.util.HashMap<>();
         this.songs.forEach(s -> known.put(s.file.toString(), s));
         return files.stream().map(known::get).filter(java.util.Objects::nonNull).toList();
      }
   }

   /** False if there is one of that name. */
   public boolean create(String playlist) {
      synchronized (this.lock) {
         if (playlist.isBlank() || this.saved().playlists.putIfAbsent(playlist, new ArrayList<>()) != null) {
            return false;
         }
      }

      this.changed();
      return true;
   }

   /** False if there is another one of that name. */
   public boolean rename(String playlist, String to) {
      synchronized (this.lock) {
         java.util.Map<String, List<String>> all = this.saved().playlists;
         if (to.isBlank() || all.containsKey(to) || !all.containsKey(playlist)) {
            return false;
         }

         java.util.Map<String, List<String>> next = new java.util.LinkedHashMap<>();
         all.forEach((k, v) -> next.put(k.equals(playlist) ? to : k, v));
         this.saved().playlists = next;
         if (playlist.equals(this.from)) {
            this.from = to;
         }
      }

      this.changed();
      return true;
   }

   /** Deletes a playlist, not its songs. The way back is in what it returns. */
   public Runnable delete(String playlist) {
      java.util.Map<String, List<String>> before;
      synchronized (this.lock) {
         before = this.saved().playlists;
         java.util.Map<String, List<String>> next = new java.util.LinkedHashMap<>(before);
         next.remove(playlist);
         this.saved().playlists = next;
      }

      this.changed();
      return () -> {
         synchronized (this.lock) {
            this.saved().playlists = before;
         }

         this.changed();
      };
   }

   /** Puts a song at the end of a playlist, once. */
   public void put(String playlist, Song song) {
      synchronized (this.lock) {
         List<String> files = this.saved().playlists.get(playlist);
         if (files != null && !files.contains(song.file.toString())) {
            files.add(song.file.toString());
         }
      }

      this.changed();
   }

   public Runnable takeOut(String playlist, Song song) {
      String file = song.file.toString();
      int at;
      synchronized (this.lock) {
         List<String> files = this.saved().playlists.get(playlist);
         at = files == null ? -1 : files.indexOf(file);
         if (at >= 0) {
            files.remove(at);
         }
      }

      this.changed();
      return () -> {
         synchronized (this.lock) {
            List<String> files = this.saved().playlists.get(playlist);
            if (files != null && at >= 0 && !files.contains(file)) {
               files.add(Math.min(at, files.size()), file);
            }
         }

         this.changed();
      };
   }

   /** Puts a song where another one is now, in a playlist or (null) among all songs. */
   public void move(String playlist, Song song, Song to) {
      synchronized (this.lock) {
         List<String> files;
         if (playlist == null) {
            files = new ArrayList<>(this.songs.stream().map(s -> s.file.toString()).toList());
         } else {
            files = this.saved().playlists.get(playlist);
         }

         if (files == null || !files.contains(song.file.toString()) || !files.contains(to.file.toString())) {
            return;
         }

         int at = files.indexOf(to.file.toString());
         files.remove(song.file.toString());
         files.add(at, song.file.toString());
         if (playlist == null) {
            this.saved().order = files;
            this.saved().sort = Sort.OWN;
            this.songs = this.sorted(this.songs);
         }
      }

      this.changed();
   }

   private void changed() {
      this.save();
      this.revision++;
   }

   /** Takes a song off the list. The file stays. The way back is in what it returns. */
   public Runnable remove(Song song) {
      List<Song> before = this.songs;
      boolean listed;
      synchronized (this.lock) {
         String s = song.file.toString();
         listed = this.saved().songs.remove(s);
         if (!listed) {
            this.saved().hidden.add(s);
         }

         List<Song> left = new ArrayList<>(this.songs);
         left.remove(song);
         this.songs = List.copyOf(left);
         this.order = List.of();
      }

      if (song == this.current) {
         this.pause();
         this.current = null;
      }

      this.save();
      this.revision++;
      return () -> {
         synchronized (this.lock) {
            this.saved().hidden.remove(song.file.toString());
            if (listed) {
               this.saved().songs.add(song.file.toString());
            }

            if (!this.songs.contains(song)) {
               List<Song> back = new ArrayList<>(this.songs);
               back.add(Math.max(0, Math.min(before.indexOf(song), back.size())), song);
               this.songs = List.copyOf(back);
               this.saved().order = new ArrayList<>(back.stream().map(o -> o.file.toString()).toList());
            }
         }

         this.changed();
      };
   }

   public List<Song> songs() {
      return this.songs;
   }

   /** The first look for songs is over. */
   public boolean scanned() {
      return this.scanned;
   }

   // ------------------------------------------------------------------ playing

   public void play(Song song) {
      this.play(song, null);
   }

   /** Plays it, and then what follows it in that playlist (null: in all songs). */
   public void play(Song song, String playlist) {
      this.from = playlist;
      this.badInRow = 0;
      this.start(song, 0.0, true);
   }

   private void start(Song song, double at, boolean on) {
      synchronized (this.lock) {
         boolean other = song != this.current;
         this.current = song;
         this.time = at;
         this.toldNanos = System.nanoTime();
         this.playing = on;
         this.pausedNanos = System.nanoTime();
         if (other) {
            this.duration = 0.0;
            this.cover = null;
            this.loadCover(song);
         }

         if (this.page == null) {
            this.open();
         }

         if (this.pageReady) {
            this.load();
         }
      }

      this.revision++;
   }

   private void loadCover(Song song) {
      Thread.ofPlatform().daemon(true).name("ossphone-music-cover").start(() -> {
         byte[] data = Tags.read(song.file).cover;
         if (data == null) {
            return;
         }

         try {
            BufferedImage read = ImageIO.read(new ByteArrayInputStream(data));
            if (read != null && song == this.current) {
               this.cover = square(read);
               this.revision++;
            }
         } catch (IOException | RuntimeException e) {
            // Without a cover, then.
         }
      });
   }

   private static BufferedImage square(BufferedImage from) {
      BufferedImage to = new BufferedImage(COVER, COVER, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = to.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
      double k = COVER / (double)Math.min(from.getWidth(), from.getHeight());
      int w = (int)Math.ceil(from.getWidth() * k);
      int h = (int)Math.ceil(from.getHeight() * k);
      g.drawImage(from, (COVER - w) / 2, (COVER - h) / 2, w, h, null);
      g.dispose();
      return to;
   }

   private void open() {
      try {
         this.server = new SongServer(id -> this.songs.stream().filter(s -> s.id == id).map(s -> s.file).findFirst().orElse(null));
      } catch (IOException e) {
         LOGGER.warn("Could not start the music player", e);
         return;
      }

      String override = System.getProperty("ossphone.music.dir");
      Path dir = override != null && !override.isBlank() ? Path.of(override)
         : WebEngineOptions.defaultDataDir().resolveSibling("OssPhone").resolve("Music");
      this.pageReady = false;
      PhonePage opened = new PhonePage(new PhonePage.Setup("music", dir, 200, 200, 1.0, 0, this.server.page(),
         "addEventListener('DOMContentLoaded',()=>{" + PhonePage.resource("music/player.js") + "\n});", "", true));
      this.page = opened;
      opened.onMessage(o -> this.onMessage(opened, o));
      if (this.watcher == null) {
         this.watcher = Thread.ofPlatform().daemon(true).name("ossphone-music-idle").start(this::watch);
      }
   }

   private void load() {
      Song s = this.current;
      if (s != null) {
         this.page.js("phoneMusic.volume(" + this.saved().volume + ");phoneMusic.load(" + s.id + "," + GSON.toJson(this.server.song(s.id)) + ","
            + this.time + "," + this.playing + "," + GSON.toJson(s.title) + "," + GSON.toJson(s.artist) + ")");
      }
   }

   private void onMessage(PhonePage from, JsonObject o) {
      String kind = o.get("k").getAsString();
      boolean ended = false;
      synchronized (this.lock) {
         if (from != this.page) {
            return;
         }

         Song now = this.current;
         boolean mine = now != null && o.has("id") && o.get("id").getAsInt() == now.id;
         switch (kind) {
            // Also after the page had to be opened again: go on where it was.
            case "ready" -> {
               this.pageReady = true;
               this.load();
            }
            case "music" -> {
               if (mine) {
                  this.time = o.get("t").getAsDouble();
                  this.duration = o.get("d").getAsDouble();
                  this.toldNanos = System.nanoTime();
                  boolean on = o.get("on").getAsBoolean();
                  if (on && this.time > 0.5) {
                     now.bad = false;
                     this.badInRow = 0;
                  }

                  if (this.playing && !on) {
                     this.pausedNanos = System.nanoTime();
                  }

                  this.playing = on;
               }
            }
            case "ended" -> ended = mine;
            case "bad" -> {
               if (mine) {
                  now.bad = true;
                  ended = true;
                  this.badInRow++;
                  LOGGER.warn("A song could not be played");
               }
            }
            case "next" -> ended = true;
            default -> {
            }
         }
      }

      if (kind.equals("previous")) {
         this.previous();
      } else if (ended) {
         boolean own = kind.equals("next");
         if (!own && kind.equals("ended") && this.saved().repeat == Repeat.ONE) {
            this.start(this.current, 0.0, true);
         } else if (this.badInRow < 5) {
            this.step(1, !own);
         } else {
            this.playing = false;
         }
      }

      this.revision++;
   }

   /** The order to play in: the list, or shuffled once and kept. */
   private List<Song> order() {
      List<Song> all = this.songs(this.from);
      if (all.isEmpty()) {
         all = this.songs;
      }

      if (!this.saved().shuffle) {
         return all;
      }

      if (this.order.size() != all.size() || !this.order.containsAll(all)) {
         List<Song> mixed = new ArrayList<>(all);
         Collections.shuffle(mixed);
         // The one that plays now comes first, so that all others follow.
         if (this.current != null && mixed.remove(this.current)) {
            mixed.add(0, this.current);
         }

         this.order = mixed;
      }

      return this.order;
   }

   private void step(int by, boolean byItself) {
      Song to;
      boolean on = true;
      synchronized (this.lock) {
         List<Song> list = this.order();
         if (list.isEmpty()) {
            this.playing = false;
            return;
         }

         int i = list.indexOf(this.current) + by;
         // At the end of the list it stops, unless it repeats.
         on = !byItself || i < list.size() || this.saved().repeat != Repeat.OFF;
         to = list.get(Math.floorMod(i, list.size()));
      }

      this.start(to, 0.0, on);
   }

   public void next() {
      this.badInRow = 0;
      this.step(1, false);
   }

   /** To the song before, or to the start of this one when it has been playing for a while. */
   public void previous() {
      this.badInRow = 0;
      if (this.time() > 4.0 && this.current != null) {
         this.seek(0.0);
      } else {
         this.step(-1, false);
      }
   }

   public void toggle() {
      if (this.playing) {
         this.pause();
         return;
      }

      synchronized (this.lock) {
         if (this.current == null) {
            if (!this.songs.isEmpty()) {
               this.play(this.order().get(0));
            }

            return;
         }

         if (this.page == null) {
            this.start(this.current, this.time, true);
            return;
         }

         this.playing = true;
         this.toldNanos = System.nanoTime();
         this.page.js("window.phoneMusic&&phoneMusic.play()");
      }

      this.revision++;
   }

   public void pause() {
      synchronized (this.lock) {
         this.time = this.time();
         this.playing = false;
         this.pausedNanos = System.nanoTime();
         if (this.page != null) {
            this.page.js("window.phoneMusic&&phoneMusic.pause()");
         }
      }

      this.revision++;
   }

   public void seek(double seconds) {
      synchronized (this.lock) {
         this.time = Math.max(0.0, seconds);
         this.toldNanos = System.nanoTime();
         if (this.page != null) {
            this.page.js("window.phoneMusic&&phoneMusic.seek(" + this.time + ")");
         }
      }

      this.revision++;
   }

   public void setVolume(float v) {
      synchronized (this.lock) {
         this.saved().volume = Math.max(0.0F, Math.min(1.0F, v));
         if (this.page != null) {
            this.page.js("window.phoneMusic&&phoneMusic.volume(" + this.saved().volume + ")");
         }
      }

      this.revision++;
   }

   /** Keeps the volume for the next time. */
   public void volumeChosen() {
      this.save();
   }

   public void toggleShuffle() {
      synchronized (this.lock) {
         this.saved().shuffle = !this.saved().shuffle;
         this.order = List.of();
      }

      this.save();
      this.revision++;
   }

   public void nextRepeat() {
      synchronized (this.lock) {
         this.saved().repeat = Repeat.values()[(this.saved().repeat.ordinal() + 1) % Repeat.values().length];
      }

      this.save();
      this.revision++;
   }

   /** Closes the page when nothing has played for a while; also keeps an eye on the page while nobody looks. */
   private void watch() {
      while (true) {
         try {
            Thread.sleep(1000L);
         } catch (InterruptedException e) {
            return;
         }

         PhonePage p;
         synchronized (this.lock) {
            p = this.page;
         }

         if (p != null) {
            p.watch();
            if (!this.playing && System.nanoTime() - this.pausedNanos > CLOSE_NANOS) {
               this.close();
            }
         }
      }
   }

   public void close() {
      PhonePage old;
      SongServer oldServer;
      synchronized (this.lock) {
         this.time = this.time();
         this.playing = false;
         old = this.page;
         oldServer = this.server;
         this.page = null;
         this.server = null;
         this.pageReady = false;
      }

      if (old != null) {
         old.close();
         oldServer.close();
      }
   }

   // ------------------------------------------------------------------ state for drawing

   public Song current() {
      return this.current;
   }

   public boolean playing() {
      return this.playing;
   }

   /** Nothing on this computer can play: no engine of the system, and no Chrome or Edge either. */
   public PhonePage.Status status() {
      PhonePage p;
      synchronized (this.lock) {
         p = this.page;
      }

      return p == null ? PhonePage.Status.READY : p.status();
   }

   public void statusButton() {
      PhonePage p;
      synchronized (this.lock) {
         p = this.page;
      }

      if (p != null) {
         p.statusButton();
      }
   }

   /** Seconds; between what the page tells, the clock goes on by itself. */
   public double time() {
      double t = this.time;
      if (this.playing && this.duration > 0.0) {
         long since = System.nanoTime() - this.toldNanos;
         t += Math.min(since, CLOCK_NANOS) / 1.0E9;
      }

      return this.duration > 0.0 ? Math.min(t, this.duration) : t;
   }

   public double duration() {
      return this.duration;
   }

   public BufferedImage cover() {
      return this.cover;
   }

   public float volume() {
      return this.saved().volume;
   }

   public boolean shuffle() {
      return this.saved().shuffle;
   }

   public Repeat repeat() {
      return this.saved().repeat;
   }

   public int revision() {
      return this.revision;
   }
}
