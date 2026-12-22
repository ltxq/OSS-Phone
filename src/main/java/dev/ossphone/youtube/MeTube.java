package dev.ossphone.youtube;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.ossphone.tiktok.FrameImage;
import dev.ossphone.tiktok.web.WebEngine;
import dev.ossphone.tiktok.web.WebEngineOptions;
import dev.ossphone.tiktok.web.WebPage;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * YouTube's mobile site in a hidden Chrome/Edge (the same engine as TokTok, with its own browser profile). The
 * phone draws the page's frames and passes clicks on; the sound comes out of the browser.
 */
public final class MeTube {
   private static final Logger LOGGER = LoggerFactory.getLogger("ossphone-metube");
   private static final MeTube INSTANCE = new MeTube();
   private static final String SITE = "https://m.youtube.com/";
   private static final String SIGN_IN_URL =
      "https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fwww.youtube.com%2F";
   private static final Pattern VIDEO_LINK = Pattern.compile(
      "(?:https?://)?(?:(?:www\\.|m\\.|music\\.)?youtube\\.com/(?:watch\\?(?:\\S*&)?v=|(shorts/)|live/|embed/)|youtu\\.be/)([A-Za-z0-9_-]{11})\\S*");
   /** YouTube sends its mobile site only to phones. */
   private static final String USER_AGENT =
      "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Mobile Safari/537.36";
   /** The page upright: CSS pixels, and the canvas pixels it fills. */
   private static final int VIEW_W = 360;
   private static final int VIEW_H = 636;
   private static final double SCALE = 512.0 / VIEW_W;
   /** The page sideways (1092 x 512 on the canvas). */
   private static final int WIDE_W = 768;
   private static final int WIDE_H = 360;
   private static final double WIDE_SCALE = 1092.0 / WIDE_W;
   private static final int FPS = 30;
   private static final long IDLE_NANOS = 1_500_000_000L;
   /** The browser is closed after this long out of sight; the video is opened again where it was. */
   private static final long CLOSE_NANOS = 180_000_000_000L;

   private final Object lock = new Object();
   private final FrameImage image = new FrameImage();
   private volatile WebEngine engine;
   private volatile WebPage page;
   private volatile LongPlayer player;
   private Thread watcher;
   private boolean awake;
   private boolean closing;
   private boolean wide;
   private String startUrl = SITE;
   private volatile long lastShownNanos;
   private volatile int revision;
   private volatile boolean signingIn;
   private volatile boolean fullscreenAsked;
   private volatile boolean typingAsked;
   // Told by the page.
   private volatile boolean watching;
   private volatile boolean shorts;
   private volatile boolean longVideo;
   private String longId = "";
   private volatile boolean home = true;
   private volatile String videoId = "";
   private volatile int seconds;

   private MeTube() {
   }

   public static MeTube get() {
      return INSTANCE;
   }

   // ------------------------------------------------------------------ lifecycle

   /** Called every time the app is drawn, upright or sideways. Starts or wakes the browser. */
   public void shown(boolean sideways) {
      this.lastShownNanos = System.nanoTime();
      synchronized (this.lock) {
         if (this.closing) {
            return;
         }

         if (this.engine == null) {
            this.start();
         }

         if (!this.awake) {
            this.awake = true;
            this.page.setActive(true);
            if (this.longVideo) {
               this.player.setVisible(true);
            }
         }

         if (this.wide != sideways) {
            this.wide = sideways;
            this.page.resize(sideways ? WIDE_W : VIEW_W, sideways ? WIDE_H : VIEW_H, sideways ? WIDE_SCALE : SCALE);
            this.sendWide(sideways);
         }
      }
   }

   private void sendWide(boolean on) {
      this.eval("window.__metubeWide&&window.__metubeWide(" + on + ")");
   }

   private void start() {
      String override = System.getProperty("ossphone.metube.dir");
      Path dir = override != null && !override.isBlank()
         ? Path.of(override)
         : WebEngineOptions.defaultDataDir().resolveSibling("OssPhone").resolve("MeTube");
      WebEngine created = new WebEngine(new WebEngineOptions(dir, "", List.of("--user-agent=" + USER_AGENT)));
      created.addStatusListener(this::onStatus);
      created.start();
      WebPage p = created.createPage(
         new WebPage.Options("metube", VIEW_W, VIEW_H, SCALE, WebPage.Format.JPEG, 80, script(), this.startUrl)
      );
      p.onMessage(this::onMessage);
      p.setFrameRate(FPS);
      this.engine = created;
      this.player = new LongPlayer(created::browserPath, dir.resolveSibling(dir.getFileName() + "Player"),
         new EmbedFiles(dir.resolveSibling(dir.getFileName() + "Engine")),
         new SystemPlayer(dir.resolveSibling(dir.getFileName() + "System")));
      this.longVideo = false;
      this.longId = "";
      this.page = p;
      this.wide = false;
      this.awake = false;
      if (this.watcher == null) {
         this.watcher = Thread.ofPlatform().daemon(true).name("ossphone-metube-idle").start(this::watchIdle);
      }

      this.revision++;
   }

   /** Out of sight the video pauses; after a few minutes the browser closes. */
   private void watchIdle() {
      while (true) {
         try {
            Thread.sleep(500L);
         } catch (InterruptedException e) {
            return;
         }

         long hidden = System.nanoTime() - this.lastShownNanos;
         boolean close;
         synchronized (this.lock) {
            if (this.awake && hidden > IDLE_NANOS) {
               this.awake = false;
               this.page.setActive(false);
               this.player.setVisible(false);
            }

            close = this.engine != null && hidden > CLOSE_NANOS && !this.signingIn;
         }

         if (close) {
            this.shutdown();
         }
      }
   }

   /** Closes the browser. It starts again the next time the app is drawn. */
   public void shutdown() {
      WebPage oldPage;
      WebEngine oldEngine;
      LongPlayer oldPlayer;
      synchronized (this.lock) {
         if (this.engine == null || this.closing) {
            return;
         }

         this.closing = true;
         this.startUrl = this.resumeUrl();
         oldPage = this.page;
         oldEngine = this.engine;
         oldPlayer = this.player;
         this.page = null;
         this.engine = null;
         this.awake = false;
      }

      try {
         oldPlayer.close();
         oldPage.close();
         oldEngine.close();
      } catch (RuntimeException e) {
         LOGGER.warn("Error closing the MeTube browser", e);
      } finally {
         synchronized (this.lock) {
            this.closing = false;
         }

         this.revision++;
      }
   }

   private String resumeUrl() {
      int at = this.longVideo ? (int)this.player.time() : this.seconds;
      return this.watching && !this.videoId.isEmpty() ? SITE + "watch?v=" + this.videoId + "&t=" + at + "s" : SITE;
   }

   private void onStatus(WebEngine.Status status) {
      this.revision++;
      if (status == WebEngine.Status.READY && this.signingIn) {
         this.signingIn = false;
         this.navigate(SITE);
      }
   }

   private void onMessage(String json) {
      try {
         JsonObject msg = JsonParser.parseString(json).getAsJsonObject();
         switch (msg.get("k").getAsString()) {
            case "login" -> this.signIn();
            case "fullscreen" -> {
               this.fullscreenAsked = true;
               this.revision++;
            }
            case "type" -> {
               this.typingAsked = true;
               this.revision++;
            }
            case "state" -> {
               String id = msg.get("id").getAsString();
               this.videoId = id.matches("[A-Za-z0-9_-]{1,20}") ? id : "";
               this.seconds = msg.get("t").getAsInt();
               this.shorts = msg.get("shorts").getAsBoolean();
               this.home = msg.get("home").getAsBoolean();
               this.watching = msg.get("watch").getAsBoolean();
               this.onLong(msg.get("long").getAsBoolean(), msg.get("start").getAsInt());
               this.revision++;
               // A page that was just loaded does not know yet that the phone is sideways.
               boolean sideways;
               synchronized (this.lock) {
                  sideways = this.wide;
               }

               if (msg.get("wide").getAsBoolean() != sideways) {
                  this.sendWide(sideways);
               }
            }
            default -> {
            }
         }
      } catch (RuntimeException e) {
         LOGGER.debug("Unexpected message from the page: {}", json);
      }
   }

   /** The page is on a full video (or not any more): hand it to the player window. */
   private void onLong(boolean now, int start) {
      LongPlayer p = this.player;
      if (p == null) {
         return;
      }

      if (now && !this.videoId.equals(this.longId)) {
         this.longId = this.videoId;
         p.play(this.videoId, start);
      } else if (!now && this.longVideo) {
         this.longId = "";
         p.stop();
      }

      this.longVideo = now;
   }

   // ------------------------------------------------------------------ actions

   /** Opens a YouTube link, or searches for anything else. */
   public void search(String text) {
      String url = urlFor(text);
      if (url != null) {
         this.navigate(url);
      }
   }

   /** The page for what was typed in the search field, or null for nothing. */
   static String urlFor(String text) {
      String q = text == null ? "" : text.strip();
      if (q.isEmpty()) {
         return null;
      }

      Matcher m = VIDEO_LINK.matcher(q);
      if (m.matches()) {
         return SITE + (m.group(1) != null ? "shorts/" : "watch?v=") + m.group(2);
      }

      return SITE + "results?search_query=" + URLEncoder.encode(q, StandardCharsets.UTF_8);
   }

   private void navigate(String url) {
      WebPage p = this.page;
      if (p != null) {
         p.navigate(url);
      }
   }

   /** One page back. Returns false on YouTube's home page (or with no page at all). */
   public boolean back() {
      if (this.home || this.status() != WebEngine.Status.READY) {
         return false;
      }

      // After the browser was reopened on a video there may be nothing to go back to.
      this.eval("history.length>2?history.back():location.assign('" + SITE + "')");
      return true;
   }

   /** Google's sign-in in a normal browser window; the user types there, never here. */
   private void signIn() {
      WebEngine e = this.engine;
      if (e != null) {
         this.signingIn = true;
         if (!e.openSignInWindow(SIGN_IN_URL)) {
            this.signingIn = false;
         }

         this.revision++;
      }
   }

   /** The button of the status page: done signing in, download Chrome, or try again. */
   public void statusButton() {
      WebEngine e = this.engine;
      if (e != null) {
         switch (e.status()) {
            case SIGN_IN -> e.finishSignIn();
            case NO_BROWSER -> e.installBrowser();
            case FAILED -> e.start();
            default -> {
            }
         }
      }
   }

   private void eval(String js) {
      WebPage p = this.page;
      if (p != null) {
         p.eval(js);
      }
   }

   // Pointer input, in canvas pixels from the page's top left corner (the scale is the same both ways up).

   public void mouseDown(float x, float y) {
      WebPage p = this.page;
      if (p != null) {
         p.mouseDown(x / SCALE, y / SCALE, 0);
      }
   }

   public void mouseMove(float x, float y) {
      WebPage p = this.page;
      if (p != null) {
         p.mouseMove(x / SCALE, y / SCALE);
      }
   }

   public void mouseUp(float x, float y) {
      WebPage p = this.page;
      if (p != null) {
         p.mouseUp(x / SCALE, y / SCALE, 0);
      }
   }

   /** Moves the page under (x, y) by canvas pixels; positive goes further down / right. */
   public void scrollBy(float x, float y, float dx, float dy) {
      WebPage p = this.page;
      if (p != null) {
         p.wheel(x / SCALE, y / SCALE, dx / SCALE, dy / SCALE);
      }
   }

   /** To the next (or previous) short. */
   public void swipe(boolean next) {
      this.eval("window.__metubeSwipe&&window.__metubeSwipe(" + next + ")");
   }

   // ------------------------------------------------------------------ state for drawing

   /** The newest picture of the page, or null before the first one. Render thread only. */
   public BufferedImage frame() {
      WebPage p = this.page;
      if (p == null) {
         this.image.reset();
         return null;
      }

      return this.status() == WebEngine.Status.READY ? this.image.latest(p.frames()) : null;
   }

   public WebEngine.Status status() {
      WebEngine e = this.engine;
      return e == null ? WebEngine.Status.STOPPED : e.status();
   }

   public String statusDetail() {
      WebEngine e = this.engine;
      return e == null ? "" : e.statusDetail();
   }

   public float installProgress() {
      WebEngine e = this.engine;
      return e == null ? 0.0F : e.installProgress();
   }

   /** A video page is open (that is what can be shown sideways). */
   public boolean watching() {
      return this.watching;
   }

   /** Plays the open video when it is a full one; null for anything the page itself shows. */
   public LongPlayer longPlayer() {
      return this.longVideo ? this.player : null;
   }

   /** The Shorts player is open: it moves one clip at a time. */
   public boolean shorts() {
      return this.shorts;
   }

   /** True once after YouTube's own full screen button was used. */
   public boolean takeFullscreenAsked() {
      boolean asked = this.fullscreenAsked;
      this.fullscreenAsked = false;
      return asked;
   }

   /** True once after YouTube's own search box was tapped. */
   public boolean takeTypingAsked() {
      boolean asked = this.typingAsked;
      this.typingAsked = false;
      return asked;
   }

   public int stateHash() {
      WebPage p = this.page;
      LongPlayer long_ = this.longPlayer();
      return (this.revision + (long_ == null ? 0 : long_.revision() * 17)) * 31 + (p == null ? 0 : Long.hashCode(p.frames().sequence()));
   }

   private static String script() {
      try (InputStream in = MeTube.class.getResourceAsStream("/assets/ossphone/youtube/page.js")) {
         return new String(in.readAllBytes(), StandardCharsets.UTF_8);
      } catch (IOException e) {
         throw new java.io.UncheckedIOException(e);
      }
   }
}
