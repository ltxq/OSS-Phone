package dev.ossphone.music;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.ossphone.SafeFile;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Finds the words of a song, and keeps them on this computer: what the player gave it first, then the song's own file, then
 * LRCLIB (lrclib.net), which is free and needs no account. It is told the title, the artist, the album and the length of the
 * song, and only when somebody opens the words.
 */
public final class LyricsBook {
   public enum State { LOOKING, FOUND, NONE, INSTRUMENTAL, FAILED }

   /** @param file the song's own file, or null */
   public record Want(String title, String artist, String album, double duration, Path file) {
      String key() {
         return plain(this.title) + "\n" + plain(first(this.artist));
      }
   }

   /** @param shift seconds the words come later  @param own given by the player */
   public record Page(State state, Lyrics lyrics, double shift, boolean own) {
   }

   /** Asks the service: the answer, or null if it knows nothing. */
   interface Source {
      String get(String pathAndQuery) throws IOException, InterruptedException;
   }

   /** What is kept of a song. */
   private static final class Saved {
      String title = "";
      String artist = "";
      String text;
      String own;
      boolean instrumental;
      double shift;
      long asked;
   }

   private static final Logger LOGGER = LoggerFactory.getLogger("ossphone-music");
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
   private static final String HOST = "https://lrclib.net/api/";
   private static final long AGAIN_MS = 7L * 24L * 3600L * 1000L;
   private static final int MOST = 4 * 1024 * 1024;
   public static final double MOST_SHIFT = 30.0;
   private static final Page LOOKING = new Page(State.LOOKING, null, 0.0, false);
   private static LyricsBook instance;

   private final Path dir;
   private final Source source;
   private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> Thread.ofPlatform().daemon(true).name("ossphone-lyrics").unstarted(r));
   private String wanted = "";
   private Saved saved;
   private volatile Page page = LOOKING;
   private volatile int revision;

   LyricsBook(Path dir, Source source) {
      this.dir = dir;
      this.source = source;
   }

   public static synchronized LyricsBook get() {
      if (instance == null) {
         instance = new LyricsBook(dev.ossphone.os.Device.get().dataDir().resolve("lyrics"), LyricsBook::ask);
      }

      return instance;
   }

   /** The words of this song; looks for them the first time. Called again and again. */
   public synchronized Page page(Want w) {
      if (!w.key().equals(this.wanted)) {
         this.look(w, false);
      }

      return this.page;
   }

   public int revision() {
      return this.revision;
   }

   /** Asks once more, also if it was not there the last time. */
   public synchronized void again(Want w) {
      this.look(w, true);
   }

   private void look(Want w, boolean fresh) {
      String key = w.key();
      this.wanted = key;
      this.saved = null;
      this.show(LOOKING);
      this.worker.execute(() -> {
         synchronized (this) {
            // Songs that were skipped meanwhile are not looked for.
            if (!key.equals(this.wanted)) {
               return;
            }
         }

         Saved s = this.load(key);
         Page found = null;
         try {
            found = this.find(w, key, s, fresh);
         } catch (InterruptedException e) {
            return;
         } catch (IOException | RuntimeException e) {
            LOGGER.info("The lyrics could not be asked for: {}", e.toString());
            found = new Page(State.FAILED, null, 0.0, false);
         }

         synchronized (this) {
            if (key.equals(this.wanted)) {
               this.saved = s;
               this.show(found);
            }
         }
      });
   }

   private void show(Page p) {
      this.page = p;
      this.revision++;
   }

   private Page find(Want w, String key, Saved s, boolean fresh) throws IOException, InterruptedException {
      s.title = w.title;
      s.artist = w.artist;
      Lyrics own = Lyrics.parse(s.own);
      if (own != null) {
         return new Page(State.FOUND, own, s.shift, true);
      }

      Lyrics beside = w.file == null ? null : beside(w.file);
      if (beside != null) {
         return new Page(State.FOUND, beside, s.shift, false);
      }

      if (fresh || s.asked == 0L || s.text == null && !s.instrumental && System.currentTimeMillis() - s.asked > AGAIN_MS) {
         JsonObject o = this.search(w);
         s.instrumental = o != null && text(o, "syncedLyrics").isEmpty() && text(o, "plainLyrics").isEmpty();
         s.text = o == null || s.instrumental ? null : words(o, w.duration);
         s.asked = System.currentTimeMillis();
         this.save(key, s);
      }

      Lyrics l = Lyrics.parse(s.text);
      return new Page(l != null ? State.FOUND : s.instrumental ? State.INSTRUMENTAL : State.NONE, l, s.shift, false);
   }

   // ------------------------------------------------------------ what the player changes

   /** The player's own words for it, as an LRC file or just text. False if there is nothing in them. */
   public synchronized boolean give(Want w, String text) {
      Lyrics l = Lyrics.parse(text);
      if (l == null || text.length() > MOST) {
         return false;
      }

      String key = w.key();
      Saved s = this.saved != null && key.equals(this.wanted) ? this.saved : this.load(key);
      s.title = w.title;
      s.artist = w.artist;
      s.own = text;
      s.shift = 0.0;
      this.wanted = key;
      this.saved = s;
      this.save(key, s);
      this.show(new Page(State.FOUND, l, 0.0, true));
      return true;
   }

   public boolean give(Want w, Path file) {
      try {
         return Files.size(file) <= MOST && this.give(w, decode(Files.readAllBytes(file)));
      } catch (IOException e) {
         return false;
      }
   }

   /** Without the player's own words again. */
   public synchronized void takeAway(Want w) {
      if (this.saved != null && w.key().equals(this.wanted)) {
         this.saved.own = null;
         this.saved.shift = 0.0;
         this.save(this.wanted, this.saved);
         this.look(w, false);
      }
   }

   /** The words come that much later (or earlier), from now on. */
   public synchronized void shift(double by) {
      if (this.saved != null && this.page.lyrics != null) {
         this.saved.shift = Math.max(-MOST_SHIFT, Math.min(MOST_SHIFT, this.saved.shift + by));
         this.save(this.wanted, this.saved);
         this.show(new Page(this.page.state, this.page.lyrics, this.saved.shift, this.page.own));
      }
   }

   // ------------------------------------------------------------ on this computer

   private Path file(String key) {
      try {
         byte[] h = MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
         return this.dir.resolve(HexFormat.of().formatHex(h, 0, 12) + ".json");
      } catch (NoSuchAlgorithmException e) {
         throw new IllegalStateException(e);
      }
   }

   private Saved load(String key) {
      Saved s = SafeFile.read(this.file(key), t -> GSON.fromJson(t, Saved.class));
      return s == null ? new Saved() : s;
   }

   private void save(String key, Saved s) {
      try {
         SafeFile.write(this.file(key), GSON.toJson(s));
      } catch (IOException e) {
         LOGGER.warn("Could not keep the lyrics");
      }
   }

   /** From a file of the same name that ends with .lrc, or from the song itself. */
   private static Lyrics beside(Path song) {
      String name = song.getFileName().toString();
      int dot = name.lastIndexOf('.');
      Path lrc = song.resolveSibling((dot > 0 ? name.substring(0, dot) : name) + ".lrc");
      try {
         Lyrics l = Files.isRegularFile(lrc) && Files.size(lrc) <= MOST ? Lyrics.parse(decode(Files.readAllBytes(lrc))) : null;
         return l != null ? l : Lyrics.parse(Tags.read(song).lyrics);
      } catch (IOException e) {
         return null;
      }
   }

   static String decode(byte[] b) {
      if (b.length > 1 && (b[0] == -1 && b[1] == -2 || b[0] == -2 && b[1] == -1)) {
         return new String(b, StandardCharsets.UTF_16);
      }

      try {
         return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(b)).toString();
      } catch (CharacterCodingException e) {
         // Older Thai files.
         return new String(b, Charset.isSupported("x-windows-874") ? Charset.forName("x-windows-874") : StandardCharsets.ISO_8859_1);
      }
   }

   // ------------------------------------------------------------ LRCLIB

   private JsonObject search(Want w) throws IOException, InterruptedException {
      String artist = first(w.artist);
      if (w.duration > 0.0 && !artist.isEmpty()) {
         String said = this.source.get("get?track_name=" + code(w.title) + "&artist_name=" + code(w.artist) + "&album_name=" + code(w.album) + "&duration=" + Math.round(w.duration));
         JsonObject o = said == null ? null : JsonParser.parseString(said).getAsJsonObject();
         if (o != null && !text(o, "syncedLyrics").isEmpty()) {
            return o;
         }
      }

      String title = clean(w.title);
      JsonObject best = artist.isEmpty() ? null : best(this.source.get("search?track_name=" + code(title) + "&artist_name=" + code(artist)), w);
      return best != null ? best : best(this.source.get("search?q=" + code((title + " " + artist).strip())), w);
   }

   /** The one that fits best, or null: the right name first, then with times, then the nearest length. */
   static JsonObject best(String said, Want w) {
      if (said == null) {
         return null;
      }

      JsonObject best = null;
      double most = -1.0E9;
      JsonArray all = JsonParser.parseString(said).getAsJsonArray();
      String title = plain(clean(w.title));
      String artist = plain(first(w.artist));
      for (JsonElement e : all) {
         JsonObject o = e.getAsJsonObject();
         String t = plain(clean(text(o, "trackName")));
         String a = plain(text(o, "artistName"));
         boolean named = t.equals(title) || t.contains(title) && t.contains(artist);
         if (title.isEmpty() || !named || !artist.isEmpty() && !a.contains(artist) && (a.isEmpty() || !artist.contains(a))) {
            continue;
         }

         double off = off(o, w.duration);
         double score = -Math.min(60.0, off);
         if (!text(o, "syncedLyrics").isEmpty()) {
            score += off <= 5.0 ? 200.0 : 40.0;
         } else if (!text(o, "plainLyrics").isEmpty()) {
            score += 100.0;
         }

         if (score > most) {
            most = score;
            best = o;
         }
      }

      return best;
   }

   private static double off(JsonObject o, double duration) {
      return duration <= 0.0 || !o.has("duration") || o.get("duration").isJsonNull() ? 0.0 : Math.abs(o.get("duration").getAsDouble() - duration);
   }

   /** With times only if they are those of this recording. */
   static String words(JsonObject o, double duration) {
      String timed = text(o, "syncedLyrics");
      String plain = text(o, "plainLyrics");
      if (!timed.isEmpty() && (off(o, duration) <= 5.0)) {
         return timed;
      } else if (!plain.isEmpty()) {
         return plain;
      }

      Lyrics l = Lyrics.parse(timed);
      return l == null ? null : String.join("\n", l.lines().stream().map(Lyrics.Line::text).toList());
   }

   private static String text(JsonObject o, String name) {
      return o.has(name) && o.get(name).isJsonPrimitive() ? o.get(name).getAsString() : "";
   }

   private static String code(String s) {
      return URLEncoder.encode(s, StandardCharsets.UTF_8);
   }

   /** Without what only says which recording it is. */
   static String clean(String title) {
      String s = title.replaceAll("(?i)\\s*[(\\[][^)\\]]*\\b(feat|ft|with|remaster(ed)?|version|edit|mix|live|official|audio|video|mv|lyrics?|ost)\\b[^)\\]]*[)\\]]", "")
         .replaceAll("(?i)\\s+-\\s+[^-]*\\b(remaster(ed)?|version|edit|mix|live|ost|soundtrack|from)\\b.*$", "")
         .replaceAll("(?i)\\s+(feat|ft)\\.?\\s+.*$", "").strip();
      return s.isEmpty() ? title.strip() : s;
   }

   /** The first of several artists. */
   static String first(String artist) {
      String s = artist.split("(?i)\\s*(,|;|\\s&\\s|\\s+x\\s+|\\s+feat\\.?\\s+|\\s+ft\\.?\\s+)\\s*", 2)[0].strip();
      return s.isEmpty() ? artist.strip() : s;
   }

   /** Only letters (with the marks on them) and digits, small. */
   static String plain(String s) {
      return Normalizer.normalize(s, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{M}\\p{N}]+", "");
   }

   private static String ask(String what) throws IOException, InterruptedException {
      try (dev.ossphone.web.Once http = new dev.ossphone.web.Once(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8L)).followRedirects(HttpClient.Redirect.NEVER))) {
         HttpResponse<InputStream> r = http.send(HttpRequest.newBuilder(URI.create(HOST + what)).timeout(Duration.ofSeconds(15L)).header("User-Agent", "minecraft-phone-mod").build(),
            HttpResponse.BodyHandlers.ofInputStream());
         try (InputStream in = r.body()) {
            if (r.statusCode() == 404) {
               return null;
            } else if (r.statusCode() != 200) {
               throw new IOException("LRCLIB says " + r.statusCode());
            }

            byte[] b = in.readNBytes(MOST + 1);
            if (b.length > MOST) {
               throw new IOException("Too much");
            }

            return new String(b, StandardCharsets.UTF_8);
         }
      }
   }
}
