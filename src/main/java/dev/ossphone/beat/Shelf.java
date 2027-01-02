package dev.ossphone.beat;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import dev.ossphone.SafeFile;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;

/**
 * The songs the player put in, each in a folder of its own: its charts, its music, its picture and its video, and nothing else of
 * the file. Nothing comes with the phone and nothing is fetched from anywhere.
 */
public final class Shelf {
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
   private static final long MOST_TEXT = 12L << 20;
   private static final long MOST_MUSIC = 200L << 20;
   private static final long MOST_PICTURE = 30L << 20;
   private static final long MOST_FILM = 400L << 20;
   private static final int MOST_ENTRIES = 5000;
   private static final int MOST_CHARTS = 60;
   private static final List<String> MUSIC = List.of("mp3", "ogg", "wav", "m4a", "flac", "opus");
   private static final List<String> PICTURES = List.of("jpg", "jpeg", "png", "bmp");

   /** The best go at one chart. */
   public static final class Best {
      public int score;
      public double exact;
      public int row;
      public boolean full;
      /** With which mods; null: none, or from before there were any. */
      public String mods;
   }

   /** One chart as the list needs it; its notes are read when it is played. */
   public record Level(Path file, String key, String version, int lanes, double thick, double length, double bpm, boolean dealt, Path music, int preview, int set, Path film, int filmAt) {
   }

   public record Song(Path dir, String title, String artist, String mapper, Path picture, List<Level> levels, String find, long added) {
      public String id() {
         return this.dir.getFileName().toString();
      }

      public boolean has(int lanes) {
         return this.levels.stream().anyMatch(l -> l.lanes == lanes);
      }

      /** Every word is somewhere in it. */
      public boolean found(String words) {
         for (String w : words.toLowerCase(Locale.ROOT).strip().split("\\s+")) {
            if (!this.find.contains(w)) {
               return false;
            }
         }

         return true;
      }
   }

   private final Path dir;
   private final Path bestFile;
   private volatile List<Song> songs = List.of();
   private volatile boolean read;
   private Map<String, Best> best;

   public Shelf(Path dir) {
      this.dir = dir.resolve("songs");
      this.bestFile = dir.resolve("best.json");
   }

   public List<Song> songs() {
      return this.songs;
   }

   /** One that has exactly these notes, or null. */
   public Level level(String key) {
      for (Song s : this.songs) {
         for (Level l : s.levels) {
            if (l.key.equals(key)) {
               return l;
            }
         }
      }

      return null;
   }

   /** The song a level belongs to. */
   public Song song(Level of) {
      return this.songs.stream().filter(s -> s.levels.contains(of)).findFirst().orElse(null);
   }

   public boolean read() {
      return this.read;
   }

   /** Slow. */
   public synchronized void scan() {
      List<Song> found = new ArrayList<>();
      if (Files.isDirectory(this.dir)) {
         try (Stream<Path> all = Files.list(this.dir)) {
            for (Path p : all.filter(Files::isDirectory).toList()) {
               Song s = song(p);
               if (s != null) {
                  found.add(s);
               }
            }
         } catch (IOException e) {
            // What was found so far.
         }
      }

      found.sort(Comparator.comparing(s -> s.title.toLowerCase(Locale.ROOT)));
      this.songs = List.copyOf(found);
      this.read = true;
   }

   private static Song song(Path dir) {
      List<Level> levels = new ArrayList<>();
      Chart one = null;
      Path picture = null;
      List<Path> files;
      try (Stream<Path> all = Files.list(dir)) {
         files = all.filter(p -> kind(p.getFileName().toString()).equals("osu")).toList();
      } catch (IOException e) {
         return null;
      }

      for (Path f : files) {
         try {
            byte[] data = Files.readAllBytes(f);
            Chart c = Chart.read(new String(data, StandardCharsets.UTF_8));
            Path music = beside(dir, c.audio);
            if (c.notes.isEmpty() || music == null) {
               continue;
            }

            one = one == null ? c : one;
            picture = picture == null ? beside(dir, c.picture) : picture;
            levels.add(new Level(f, hash(data), c.version, c.lanes, c.thick(), c.length(), c.bpm, c.dealt, music, c.preview, c.set, beside(dir, c.film), c.filmAt));
         } catch (IOException | RuntimeException e) {
            // One that can not be read is left out.
         }
      }

      if (one == null) {
         return null;
      }

      levels.sort(Comparator.comparingInt(Level::lanes).thenComparingDouble(Level::thick));
      long added = 0L;
      try {
         added = Files.getLastModifiedTime(dir).toMillis();
      } catch (IOException e) {
         // Then it is an old one.
      }

      StringBuilder find = new StringBuilder(one.find).append(dir.getFileName());
      levels.forEach(l -> find.append(' ').append(l.version));
      return new Song(dir, one.title.isBlank() ? dir.getFileName().toString() : one.title, one.artist, one.mapper, picture, List.copyOf(levels), find.toString().toLowerCase(Locale.ROOT), added);
   }

   /** The file a chart names, as it is called in its folder here; null if it is not there. */
   private static Path beside(Path dir, String name) {
      if (name.isBlank()) {
         return null;
      }

      Path p = dir.resolve(plain(name));
      return Files.isRegularFile(p) ? p : null;
   }

   /** A name of our own for what a file calls something: it can lead nowhere else. */
   static String plain(String name) {
      String k = kind(name);
      return hash(name.replace('\\', '/').toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8)).substring(0, 16) + "." + (k.matches("[a-z0-9]{1,5}") ? k : "x");
   }

   private static String kind(String name) {
      return name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
   }

   static String hash(byte[] data) {
      try {
         return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data)).substring(0, 32);
      } catch (NoSuchAlgorithmException e) {
         throw new IllegalStateException(e);
      }
   }

   private interface Source {
      /** Null if there is no such file. */
      InputStream open(String name) throws IOException;

      default byte[] get(String name, long most) throws IOException {
         InputStream in = this.open(name);
         return in == null ? null : limited(in, most);
      }
   }

   /** Slow. Puts in a packed song (.osz) or a single chart (.osu) with what lies beside it. */
   public synchronized void add(Path file) throws IOException {
      if (kind(file.getFileName().toString()).equals("osu")) {
         byte[] data = limited(Files.newInputStream(file), MOST_TEXT);
         Path from = file.toAbsolutePath().getParent();
         this.put(Map.of("a.osu", data), name -> {
            // Only what lies in the same folder.
            Path p = from.resolve(name.replace('\\', '/')).normalize();
            return p.startsWith(from) && Files.isRegularFile(p) ? Files.newInputStream(p) : null;
         }, hash(data));
         return;
      }

      try {
         this.unpack(file, StandardCharsets.UTF_8);
      } catch (ZipException | IllegalArgumentException e) {
         // Names in the letters of an old Windows.
         this.unpack(file, Charset.isSupported("IBM437") ? Charset.forName("IBM437") : StandardCharsets.ISO_8859_1);
      }
   }

   private void unpack(Path file, Charset names) throws IOException {
      try (ZipFile zip = new ZipFile(file.toFile(), names)) {
         if (zip.size() > MOST_ENTRIES) {
            throw new IOException("Too many files");
         }

         Map<String, ZipEntry> all = new LinkedHashMap<>();
         zip.stream().filter(e -> !e.isDirectory()).forEach(e -> all.put(e.getName().replace('\\', '/').toLowerCase(Locale.ROOT), e));
         Map<String, byte[]> charts = new LinkedHashMap<>();
         StringBuilder id = new StringBuilder();
         for (Map.Entry<String, ZipEntry> e : all.entrySet()) {
            if (e.getKey().endsWith(".osu") && charts.size() < MOST_CHARTS) {
               byte[] data = limited(zip.getInputStream(e.getValue()), MOST_TEXT);
               charts.put(e.getKey(), data);
               id.append(hash(data));
            }
         }

         this.put(charts, name -> {
            ZipEntry e = all.get(name.replace('\\', '/').toLowerCase(Locale.ROOT));
            return e == null ? null : zip.getInputStream(e);
         }, hash(id.toString().getBytes(StandardCharsets.US_ASCII)));
      }
   }

   static byte[] limited(InputStream in, long most) throws IOException {
      try (in) {
         byte[] data = in.readNBytes((int)most + 1);
         if (data.length > most) {
            throw new IOException("Too large");
         }

         return data;
      }
   }

   private void put(Map<String, byte[]> charts, Source source, String id) throws IOException {
      Path to = this.dir.resolve(id);
      Path part = this.dir.resolve(id + ".part");
      Files.createDirectories(part);
      int n = 0;
      java.util.Set<String> films = new java.util.HashSet<>();
      try {
         for (byte[] data : charts.values()) {
            Chart c;
            try {
               c = Chart.read(new String(data, StandardCharsets.UTF_8));
            } catch (IOException | RuntimeException e) {
               continue;
            }

            if (c.notes.isEmpty() || !MUSIC.contains(kind(c.audio)) || !fetch(source, part, c.audio, MOST_MUSIC)) {
               continue;
            }

            if (PICTURES.contains(kind(c.picture))) {
               try {
                  fetch(source, part, c.picture, MOST_PICTURE);
               } catch (IOException e) {
                  // Without a picture, then.
               }
            }

            if (!c.film.isBlank() && films.add(plain(c.film))) {
               film(source, part, c.film);
            }

            Files.write(part.resolve(n++ + ".osu"), data);
         }

         if (n == 0) {
            throw new IOException("Nothing to play in it");
         }

         delete(to);
         Files.move(part, to);
      } finally {
         delete(part);
      }
   }

   /** The song's video, if there is one that can be played; without it the picture is seen. */
   private static void film(Source from, Path dir, String name) throws IOException {
      Path raw = dir.resolve("film.part");
      try (InputStream in = from.open(name)) {
         if (in == null) {
            return;
         }

         long size = 0L;
         try (java.io.OutputStream to = Files.newOutputStream(raw)) {
            byte[] some = new byte[1 << 16];
            for (int n; (n = in.read(some)) > 0 && size <= MOST_FILM; size += n) {
               to.write(some, 0, n);
            }
         }

         if (size <= MOST_FILM) {
            Film.ready(raw, dir.resolve(plain(name)));
         }
      } catch (IOException e) {
         Files.deleteIfExists(dir.resolve(plain(name)));
      } finally {
         Files.deleteIfExists(raw);
      }
   }

   private static boolean fetch(Source from, Path dir, String name, long most) throws IOException {
      Path to = dir.resolve(plain(name));
      if (Files.exists(to)) {
         return true;
      }

      byte[] data = from.get(name, most);
      if (data == null) {
         return false;
      }

      Files.write(to, data);
      return true;
   }

   /** One of our own folders: there are only files in it. */
   private static void delete(Path dir) throws IOException {
      if (!Files.isDirectory(dir)) {
         return;
      }

      try (Stream<Path> all = Files.list(dir)) {
         for (Path p : all.toList()) {
            Files.deleteIfExists(p);
         }
      }

      Files.deleteIfExists(dir);
   }

   public synchronized void remove(Song s) {
      try {
         if (s.dir.getParent().equals(this.dir)) {
            delete(s.dir);
         }
      } catch (IOException e) {
         // It is found again the next time.
      }

      this.songs = this.songs.stream().filter(o -> o != s).toList();
   }

   /** A go at it with these mods, as far as they do something there. */
   public static Play play(Level l, Mods mods) throws IOException {
      Chart c = Chart.read(Files.readString(l.file, StandardCharsets.UTF_8), mods.lanes());
      Mods m = mods.fit(c).dealt(new java.util.Random());
      return new Play(m.chart(c), m);
   }

   /** Slow. The song's picture, w x h, cut to fit. */
   public static BufferedImage picture(Song s, int w, int h) {
      if (s.picture == null) {
         return null;
      }

      try (javax.imageio.stream.ImageInputStream from = javax.imageio.ImageIO.createImageInputStream(s.picture.toFile())) {
         java.util.Iterator<javax.imageio.ImageReader> all = javax.imageio.ImageIO.getImageReaders(from);
         if (!all.hasNext()) {
            return null;
         }

         javax.imageio.ImageReader r = all.next();
         BufferedImage in;
         try {
            r.setInput(from);
            if ((long)r.getWidth(0) * r.getHeight(0) > 40_000_000L) {
               return null;
            }

            in = r.read(0);
         } finally {
            r.dispose();
         }

         double k = Math.max(w / (double)in.getWidth(), h / (double)in.getHeight());
         int pw = (int)Math.ceil(in.getWidth() * k);
         int ph = (int)Math.ceil(in.getHeight() * k);
         BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
         Graphics2D g = out.createGraphics();
         g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
         g.drawImage(in, (w - pw) / 2, (h - ph) / 2, pw, ph, null);
         g.dispose();
         return out;
      } catch (IOException | RuntimeException e) {
         return null;
      }
   }

   private Map<String, Best> bests() {
      if (this.best == null) {
         this.best = new LinkedHashMap<>();
         Map<String, Best> had = SafeFile.read(this.bestFile, t -> GSON.fromJson(t, new TypeToken<LinkedHashMap<String, Best>>() {
         }.getType()));
         if (had != null) {
            this.best.putAll(had);
         }
      }

      return this.best;
   }

   public Best best(Level l) {
      synchronized (this.bestFile) {
         return this.bests().get(l.key);
      }
   }

   /** True if it is better than ever before. */
   public boolean done(Level l, Play p) {
      synchronized (this.bestFile) {
         Best was = this.bests().get(l.key);
         if (was != null && was.score >= p.score()) {
            return false;
         }

         Best b = new Best();
         b.score = p.score();
         b.exact = p.exact();
         b.row = p.longest;
         b.mods = p.mods.none() ? null : p.mods.toString();
         b.full = p.marks[Play.Mark.MISS.ordinal()] == 0;
         this.bests().put(l.key, b);
         try {
            Files.createDirectories(this.bestFile.getParent());
            SafeFile.write(this.bestFile, GSON.toJson(this.bests()));
         } catch (IOException | RuntimeException e) {
            // It counts until the game is closed.
         }

         return true;
      }
   }
}
