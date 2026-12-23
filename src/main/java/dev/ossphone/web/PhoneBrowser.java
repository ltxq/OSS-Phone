package dev.ossphone.web;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.reflect.TypeToken;
import dev.ossphone.os.Device;
import dev.ossphone.tiktok.web.WebEngineOptions;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** What the Browser app shows: one page, the bookmarks, and where typed text leads. */
public final class PhoneBrowser {
   public record Bookmark(String title, String url) {
   }

   private static final Logger LOGGER = LoggerFactory.getLogger("ossphone-web");
   private static final PhoneBrowser INSTANCE = new PhoneBrowser();
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
   private static final String SEARCH = "https://www.google.com/search?q=";
   /** Its cookies on macOS; other apps have other names. */
   private static final String STORE = "3f0c5a52-8d3b-4b55-9a4e-6a1f0b7c2d91";
   private static final Pattern ADDRESS = Pattern.compile("[^\\s/?#@:]+\\.[\\p{L}]{2,24}(:\\d{1,5})?([/?#]\\S*)?");
   private static final int FPS = 30;
   private static final long CLOSE_AFTER_SECONDS = 300L;

   private final PageKeeper keeper = new PageKeeper(CLOSE_AFTER_SECONDS, this::open, away -> {
   });
   private String url = "";
   private int width = 360;
   private int height = 588;
   private double scale = 512.0 / 360.0;
   private List<Bookmark> bookmarks;
   private volatile String news;
   private volatile boolean clearing;

   private PhoneBrowser() {
   }

   public static PhoneBrowser get() {
      return INSTANCE;
   }

   private static Path dir() {
      String override = System.getProperty("ossphone.web.dir");
      return override != null && !override.isBlank() ? Path.of(override)
         : WebEngineOptions.defaultDataDir().resolveSibling("OssPhone").resolve("Browser");
   }

   private PhonePage open() {
      PhonePage page = new PhonePage(new PhonePage.Setup("browser", dir(), this.width, this.height, this.scale, FPS, this.url, "", STORE, true));
      page.onMessage(o -> this.onMessage(page, o));
      return page;
   }

   private void onMessage(PhonePage page, JsonObject o) {
      switch (HostIn.text(o, "k")) {
         case "alert" -> this.news = HostIn.text(o, "text");
         case "download" -> this.news = "Files can't be downloaded on the phone.";
         default -> {
         }
      }
   }

   /** Something to tell the player, once; or null. */
   public String takeNews() {
      String n = this.news;
      this.news = null;
      return n;
   }

   // ------------------------------------------------------------------ the page

   /** Call every frame a page is on the screen. Null for a moment while the last one still closes. */
   public PhonePage shown(int w, int h, double k) {
      boolean changed = w != this.width || h != this.height || k != this.scale;
      this.width = w;
      this.height = h;
      this.scale = k;
      PhonePage page = this.keeper.shown();
      if (page == null) {
         return null;
      }

      if (changed) {
         page.resize(w, h, k);
      }

      String at = page.url();
      if (!at.isEmpty()) {
         this.url = at;
      }

      return page;
   }

   /** The app went out of sight. */
   public void hidden() {
      this.keeper.hidden();
   }

   /** The page if there is one now, on the screen or not. */
   public PhonePage page() {
      return this.keeper.page();
   }

   /** Something was opened since the game started. */
   public boolean visited() {
      return !this.url.isEmpty();
   }

   public String url() {
      return this.url;
   }

   /** Opens what was typed: an address, or a search for anything else. */
   public void go(String text) {
      String to = addressOf(text);
      if (to == null) {
         return;
      }

      this.url = to;
      PhonePage page = this.page();
      if (page != null) {
         page.navigate(to);
      }
   }

   /** Where typed text leads, or null for nothing. */
   public static String addressOf(String text) {
      String t = text == null ? "" : text.strip();
      if (t.isEmpty()) {
         return null;
      }

      String lower = t.toLowerCase(Locale.ROOT);
      if (lower.startsWith("https://") || lower.startsWith("http://")) {
         return t.replace(" ", "%20");
      } else if (ADDRESS.matcher(t).matches()) {
         return "https://" + t;
      } else {
         return SEARCH + URLEncoder.encode(t, StandardCharsets.UTF_8);
      }
   }

   /** "minecraft.wiki" from a full address. */
   public static String hostOf(String address) {
      try {
         String host = URI.create(address).getHost();
         return host == null ? address : host.startsWith("www.") ? host.substring(4) : host;
      } catch (IllegalArgumentException e) {
         return address;
      }
   }

   // ------------------------------------------------------------------ bookmarks

   private static Path file() {
      return Device.get().dataDir().resolve("browser.json");
   }

   public synchronized List<Bookmark> bookmarks() {
      if (this.bookmarks == null) {
         this.bookmarks = new ArrayList<>();
         try {
            if (Files.exists(file())) {
               List<Bookmark> saved = GSON.fromJson(Files.readString(file()), new TypeToken<List<Bookmark>>() {
               }.getType());
               if (saved != null) {
                  saved.stream().filter(b -> b != null && b.url() != null && b.title() != null && Schemes.allowed(b.url())).forEach(this.bookmarks::add);
               }
            }
         } catch (IOException | RuntimeException e) {
            LOGGER.warn("Could not read the bookmarks");
         }
      }

      return List.copyOf(this.bookmarks);
   }

   public boolean bookmarked(String address) {
      return this.bookmarks().stream().anyMatch(b -> b.url().equals(address));
   }

   public synchronized void toggleBookmark(String title, String address) {
      this.bookmarks();
      if (!this.bookmarks.removeIf(b -> b.url().equals(address))) {
         this.bookmarks.add(new Bookmark(title.isBlank() ? hostOf(address) : title, address));
      }

      try {
         Files.createDirectories(file().getParent());
         Files.writeString(file(), GSON.toJson(this.bookmarks));
      } catch (IOException | RuntimeException e) {
         LOGGER.warn("Could not save the bookmarks");
      }
   }

   // ------------------------------------------------------------------ forgetting

   public boolean clearing() {
      return this.clearing;
   }

   /** Closes the page and removes cookies and everything else sites kept. Bookmarks stay. */
   public void clear() {
      if (this.clearing) {
         return;
      }

      this.clearing = true;
      this.keeper.close();
      this.url = "";
      Thread.ofPlatform().daemon(true).name("ossphone-browser-clear").start(() -> {
         try {
            if (HelperProcess.MAC && SystemWeb.usable()) {
               this.clearMac();
            }

            Path dir = dir();
            // The browser needs a moment to let go of its files.
            for (int i = 0; i < 20 && !delete(dir); i++) {
               Thread.sleep(500L);
            }

            this.news = Files.exists(dir) ? "Some website data could not be removed." : "Website data removed.";
         } catch (InterruptedException | IOException | RuntimeException e) {
            LOGGER.warn("Could not remove the browser's data", e);
         } finally {
            this.clearing = false;
         }
      });
   }

   private void clearMac() throws IOException, InterruptedException {
      java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
      try (PhonePage page = new PhonePage(new PhonePage.Setup("clear", dir(), 100, 100, 1.0, 0, "about:blank", "", STORE, true))) {
         page.onMessage(o -> {
            if (HostIn.text(o, "k").equals("cleared")) {
               done.countDown();
            }
         });
         page.clear();
         done.await(15L, java.util.concurrent.TimeUnit.SECONDS);
      }
   }

   private static boolean delete(Path dir) {
      if (!Files.exists(dir)) {
         return true;
      }

      try (Stream<Path> all = Files.walk(dir)) {
         for (Path p : all.sorted(Comparator.reverseOrder()).toList()) {
            Files.deleteIfExists(p);
         }

         return true;
      } catch (IOException | java.io.UncheckedIOException e) {
         return false;
      }
   }
}
