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

/** What the Browser app shows: one page for all tabs, the bookmarks, where one has been, and where typed text leads. */
public final class PhoneBrowser {
   public record Bookmark(String title, String url) {
   }

   public record Visit(String title, String url, long at) {
   }

   private static final class Kept {
      List<Bookmark> tabs = new ArrayList<>();
      int now;
      List<Visit> visits = new ArrayList<>();
   }

   private static final int MOST_VISITS = 1000;
   public static final int MOST_TABS = 30;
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
   }, this::closing);
   private final java.util.Queue<News> news = new java.util.concurrent.ConcurrentLinkedQueue<>();
   private final Downloads downloads = new Downloads(this::tell);
   private final PagePictures pictures = new PagePictures(this::tell);
   private List<BrowserTab> tabs;
   private int now;
   private List<Visit> visits;
   /** Goes up with every change of tab, see {@link BrowserTab}. */
   private int stay;
   /** The address of the tab before: a last word of its page may still come. */
   private String left = "";
   private long leftAt;
   private int width = 360;
   private int height = 588;
   private double scale = 512.0 / 360.0;
   private List<Bookmark> bookmarks;
   private volatile boolean clearing;

   private PhoneBrowser() {
      this.keeper.neededWhile(() -> !this.downloads.running().isEmpty());
   }

   /** Something to tell the player. {@code about}: a site or a file; empty for the browser itself. */
   public record News(String about, String text) {
   }

   private void tell(String about, String text) {
      if (this.news.size() < 6) {
         this.news.add(new News(about, text));
      }
   }

   /** Files that sites give. */
   public Downloads downloads() {
      return this.downloads;
   }

   /** What a finger is held on. */
   public PagePictures pictures() {
      return this.pictures;
   }

   private void closing() {
      PhonePage page = this.keeper.page();
      if (page != null) {
         this.downloads.lost(page);
      }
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
      PhonePage page = new PhonePage(new PhonePage.Setup("browser", dir(), this.width, this.height, this.scale, FPS, this.url(), "", STORE, true, true));
      page.onMessage(o -> this.onMessage(page, o));
      return page;
   }

   private void onMessage(PhonePage page, JsonObject o) {
      switch (HostIn.text(o, "k")) {
         case "alert" -> this.tell(hostOf(page.url()), HostIn.text(o, "text"));
         case "held", "picture" -> this.pictures.onMessage(o);
         case "download" -> {
            String url = HostIn.text(o, "url");
            if (o.has("id")) {
               this.downloads.offer(HostIn.text(o, "name"), sourceOf(url, page.url()), (long)HostIn.number(o, "size"), new Downloads.FromPage(page, (long)HostIn.number(o, "id")));
            } else {
               this.downloads.fetch(url, page.url(), PhonePage.agent());
            }
         }
         case "downloading", "downloaded" -> {
            Downloads.Item item = this.downloads.of(page, (long)HostIn.number(o, "id"));
            if (item != null && HostIn.text(o, "k").equals("downloading")) {
               this.downloads.progress(item, (long)HostIn.number(o, "got"), (long)HostIn.number(o, "size"));
            } else if (item != null) {
               // Reading a picture for the photos takes a while.
               Thread.ofPlatform().daemon(true).name("ossphone-download").start(() -> this.downloads.done(item, HostIn.flag(o, "ok")));
            }
         }
         case "gone" -> this.downloads.lost(page);
         default -> {
         }
      }
   }

   /** Whose file it is. What a page made itself comes from that page. */
   private static String sourceOf(String url, String page) {
      return hostOf(WebFetch.can(url) ? url : url.startsWith("blob:") && WebFetch.can(url.substring(5)) ? url.substring(5) : page);
   }

   /** Something to tell the player, once; or null. */
   public News takeNews() {
      return this.news.poll();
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

      this.follow(page);
      return page;
   }

   private synchronized void follow(PhonePage page) {
      String at = page.url();
      if (at.isEmpty() || at.equals("about:blank") || at.equals(this.left) && System.currentTimeMillis() - this.leftAt < 3000L && !at.equals(this.url()) || page.failed() != null) {
         return;
      }

      if (this.tab().see(at, page.title(), page.loading(), this.stay)) {
         this.visits();
         this.visits.removeIf(v -> v.url().equals(at) && System.currentTimeMillis() - v.at() < 86_400_000L);
         this.visits.add(0, new Visit(this.tab().title(), at, System.currentTimeMillis()));
         if (this.visits.size() > MOST_VISITS) {
            this.visits.subList(MOST_VISITS, this.visits.size()).clear();
         }

         this.keep();
      } else if (!page.loading() && !this.visits().isEmpty() && this.visits.get(0).url().equals(at) && !this.visits.get(0).title().equals(this.tab().title())) {
         // Many pages find their title late.
         this.visits.set(0, new Visit(this.tab().title(), at, this.visits.get(0).at()));
      }
   }

   // ------------------------------------------------------------------ tabs

   private static Path keptFile() {
      return Device.get().dataDir().resolve("browser_tabs.json");
   }

   private synchronized void load() {
      if (this.tabs != null) {
         return;
      }

      Kept k = dev.ossphone.SafeFile.read(keptFile(), s -> GSON.fromJson(s, Kept.class));
      this.tabs = new ArrayList<>();
      this.visits = new ArrayList<>();
      if (k != null && k.tabs != null) {
         k.tabs.stream().filter(b -> b != null && b.url() != null && b.title() != null && Schemes.allowed(b.url())).limit(MOST_TABS).forEach(b -> this.tabs.add(new BrowserTab(b.url(), b.title())));
         this.now = Math.max(0, Math.min(k.now, this.tabs.size() - 1));
      }

      if (k != null && k.visits != null) {
         k.visits.stream().filter(v -> v != null && v.url() != null && v.title() != null && Schemes.allowed(v.url())).forEach(this.visits::add);
      }

      if (this.tabs.isEmpty()) {
         this.tabs.add(new BrowserTab("", ""));
      }
   }

   private synchronized void keep() {
      Kept k = new Kept();
      for (BrowserTab t : this.tabs) {
         if (!t.url().isEmpty()) {
            k.now = t == this.tab() ? k.tabs.size() : k.now;
            k.tabs.add(new Bookmark(t.title(), t.url()));
         }
      }

      k.visits = this.visits;
      try {
         dev.ossphone.SafeFile.write(keptFile(), GSON.toJson(k));
      } catch (IOException | RuntimeException e) {
         LOGGER.warn("Could not save the tabs");
      }
   }

   public synchronized List<BrowserTab> tabs() {
      this.load();
      return List.copyOf(this.tabs);
   }

   public synchronized BrowserTab tab() {
      this.load();
      return this.tabs.get(this.now);
   }

   /** Keeps what the tab looks like now, for the page of all tabs. */
   public void portrait() {
      PhonePage page = this.page();
      java.awt.image.BufferedImage from = page == null ? null : page.frame();
      if (from == null || from.getWidth() > from.getHeight() || this.url().isEmpty()) {
         return;
      }

      java.awt.image.BufferedImage to = new java.awt.image.BufferedImage(222, 196, java.awt.image.BufferedImage.TYPE_INT_RGB);
      java.awt.Graphics2D g = to.createGraphics();
      g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC);
      g.drawImage(from, 0, 0, 222, Math.round(from.getHeight() * 222.0F / from.getWidth()), null);
      g.dispose();
      this.tab().picture(to);
   }

   public synchronized void choose(BrowserTab t) {
      this.load();
      int i = this.tabs.indexOf(t);
      if (i < 0 || i == this.now) {
         return;
      }

      this.leave();
      this.now = i;
      this.arrive();
   }

   private void leave() {
      this.left = this.url();
      this.leftAt = System.currentTimeMillis();
   }

   private void arrive() {
      this.stay++;
      PhonePage page = this.page();
      if (page != null && !this.url().isEmpty()) {
         page.navigate(this.url());
      }

      this.keep();
   }

   /** A new empty tab after the others; the last one if there are too many. */
   public synchronized void newTab() {
      this.load();
      int empty = -1;
      for (int i = 0; i < this.tabs.size(); i++) {
         empty = this.tabs.get(i).url().isEmpty() ? i : empty;
      }

      if (empty < 0 && this.tabs.size() >= MOST_TABS) {
         return;
      }

      this.leave();
      if (empty < 0) {
         this.tabs.add(new BrowserTab("", ""));
      }

      this.now = empty < 0 ? this.tabs.size() - 1 : empty;
      this.stay++;
      this.keep();
   }

   /** The way back is in what it returns. */
   public synchronized Runnable closeTab(BrowserTab t) {
      this.load();
      int i = this.tabs.indexOf(t);
      if (i < 0) {
         return null;
      }

      boolean shown = i == this.now;
      if (shown) {
         this.leave();
      }

      this.tabs.remove(i);
      if (this.tabs.isEmpty()) {
         this.tabs.add(new BrowserTab("", ""));
      }

      if (i < this.now || this.now >= this.tabs.size()) {
         this.now = Math.max(0, this.now - 1);
      }

      if (shown) {
         this.arrive();
      } else {
         this.keep();
      }

      return () -> {
         synchronized (this) {
            this.tabs.add(Math.min(i, this.tabs.size()), t);
            if (i <= this.now) {
               this.now++;
            }

            this.keep();
         }
      };
   }

   public synchronized boolean canBack() {
      return this.tab().canBack();
   }

   public synchronized boolean canForward() {
      return this.tab().canForward();
   }

   /** One page back (-1) or forward (1) in this tab. */
   public synchronized void move(int by) {
      PhonePage page = this.page();
      BrowserTab t = this.tab();
      if (page == null || !(by < 0 ? t.canBack() : t.canForward())) {
         return;
      }

      String to = t.move(by, by < 0 ? page.canBack() : page.canForward(), this.stay);
      if (to != null) {
         page.navigate(to);
      } else if (by < 0) {
         page.back();
      } else {
         page.forward();
      }
   }

   // ------------------------------------------------------------------ where one has been

   private synchronized List<Visit> visits() {
      this.load();
      return this.visits;
   }

   /** The newest first. */
   public synchronized List<Visit> history() {
      return List.copyOf(this.visits());
   }

   public synchronized Runnable forget(Visit v) {
      List<Visit> before = this.history();
      this.visits.remove(v);
      this.keep();
      return () -> this.remember(before);
   }

   public synchronized Runnable forgetAll() {
      List<Visit> before = this.history();
      this.visits.clear();
      this.keep();
      return () -> this.remember(before);
   }

   private synchronized void remember(List<Visit> before) {
      List<Visit> all = new ArrayList<>(this.visits());
      before.stream().filter(v -> !all.contains(v)).forEach(all::add);
      all.sort(Comparator.comparingLong(Visit::at).reversed());
      this.visits = all;
      this.keep();
   }

   /** Thrown out of the open apps: the tabs stay, their pages are loaded again. A download goes on. */
   public void quit() {
      this.keeper.quit();
   }

   /** The app went out of sight. */
   public void hidden() {
      this.keeper.hidden();
   }

   /** The page if there is one now, on the screen or not. */
   public PhonePage page() {
      return this.keeper.page();
   }

   /** This tab shows a page. */
   public boolean visited() {
      return !this.url().isEmpty();
   }

   public String url() {
      return this.tab().url();
   }

   /** Opens what was typed: an address, or a search for anything else. */
   public void go(String text) {
      String to = addressOf(text);
      if (to == null) {
         return;
      }

      this.tab().see(to, "", true, this.stay);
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
         List<Bookmark> saved = dev.ossphone.SafeFile.read(file(), s -> GSON.fromJson(s, new TypeToken<List<Bookmark>>() {}));
         if (saved != null) {
            saved.stream().filter(b -> b != null && b.url() != null && b.title() != null && Schemes.allowed(b.url())).forEach(this.bookmarks::add);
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
         dev.ossphone.SafeFile.write(file(), GSON.toJson(this.bookmarks));
      } catch (IOException | RuntimeException e) {
         LOGGER.warn("Could not save the bookmarks");
      }
   }

   // ------------------------------------------------------------------ forgetting

   public boolean clearing() {
      return this.clearing;
   }

   /** Closes all tabs and removes cookies and everything else sites kept. Bookmarks and the history stay. */
   public void clear() {
      if (this.clearing) {
         return;
      }

      this.clearing = true;
      this.keeper.close();
      synchronized (this) {
         this.load();
         this.tabs.clear();
         this.tabs.add(new BrowserTab("", ""));
         this.now = 0;
         this.stay++;
         this.keep();
      }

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

            this.tell("", Files.exists(dir) ? "Some website data could not be removed." : "Website data removed.");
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
