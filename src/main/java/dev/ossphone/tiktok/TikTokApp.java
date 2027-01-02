package dev.ossphone.tiktok;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import dev.ossphone.OssConfig;
import dev.ossphone.tiktok.web.FrameSource;
import dev.ossphone.tiktok.web.WebEngine;
import dev.ossphone.tiktok.web.WebEngineOptions;
import dev.ossphone.tiktok.web.WebPage;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The TikTok app on the phone. A hidden Chrome/Edge (driven over the DevTools protocol) plays the
 * TikTok For You feed; its frames are drawn on the phone screen and its sound comes out of the browser.
 *
 * The browser engine (package dev.ossphone.tiktok.web), the page scripts (assets/ossphone/tiktok/bridge)
 * come from Doomscroll by FlxmeMC, MIT License.
 * See META-INF/LICENSE-doomscroll.txt.
 */
public final class TikTokApp {
   private static final Logger LOGGER = LoggerFactory.getLogger("ossphone-tiktok");
   private static final TikTokApp INSTANCE = new TikTokApp();
   public static final String FEED_URL = "https://www.tiktok.com/foryou";
   public static final String LOGIN_URL = "https://www.tiktok.com/login";
   public static final String QR_LOGIN_URL = "https://www.tiktok.com/login/qrcode";
   /** Clips and photo posts only, in full or shortened: a friend's link must not lead anywhere else on the site. */
   private static final Pattern VIDEO_URL = Pattern.compile(
      "https://(?:(?:www\\.|m\\.)?tiktok\\.com/(?:@[A-Za-z0-9._]*/(?:video|photo)/\\d{6,25}|t/[A-Za-z0-9]+)|v[mt]\\.tiktok\\.com/[A-Za-z0-9]+)/?(?:\\?[A-Za-z0-9._=&%\\-]*)?");
   /** Browser viewport in CSS pixels. Same shape as the 512x1092 phone screen. */
   static final int VIEW_W = 360;
   static final int VIEW_H = 768;
   static final String[] QUALITY_LABELS = new String[]{"Low", "Medium", "High"};
   private static final double[] QUALITY_SCALES = new double[]{0.75, 1.0, 640.0 / 360.0};
   private static final int FPS = 30;
   private static final long IDLE_NANOS = 1_500_000_000L;
   /** Out of sight for so long, the browser is closed: it takes a few hundred megabytes. */
   private static final long CLOSE_NANOS = Long.getLong("ossphone.tiktok.close", 180L) * 1_000_000_000L;
   private static final long STEP_COOLDOWN_NANOS = 120_000_000L;

   private final Object lock = new Object();
   private WebEngine engine;
   private WebPage page;
   private Thread idleWatcher;
   private volatile boolean awake;
   /** The last browser is still on its way out; a new one could not use its folder yet. */
   private boolean closing;
   private volatile long lastShownNanos;
   private volatile boolean signInStarted;
   private volatile int revision;
   private long lastStepNanos;
   private String pendingUrl;
   private final FrameImage feedImage = new FrameImage();
   private WebPage feedOf;

   // Video state reported by the page.
   volatile boolean paused;
   volatile boolean userPaused;
   volatile boolean muted;
   volatile boolean gate;
   /** The browser window is open for TikTok's check (not for signing in). */
   volatile boolean verifying;
   volatile boolean signedIn;
   volatile boolean stateSeen;
   volatile int photoCount;
   volatile int photoIndex;
   volatile String videoId = "";
   volatile String channel = "";

   // In-phone QR login.
   volatile boolean loginMode;
   private volatile boolean loginPageSeen;

   private TikTokApp() {
   }

   public static TikTokApp get() {
      return INSTANCE;
   }

   // ------------------------------------------------------------------ lifecycle

   /** Called every time the app is drawn while it is in front. Starts or wakes the browser. */
   public void shown() {
      this.lastShownNanos = System.nanoTime();
      synchronized (this.lock) {
         if (this.closing) {
            return;
         }

         if (this.engine == null) {
            this.startEngine();
         }

         if (!this.awake && this.page != null) {
            this.awake = true;
            this.page.setActive(true);
            if (!this.userPaused) {
               this.call("setPaused", false);
            }
         }
      }

      if (this.loginMode) {
         this.checkLoginDone();
      }
   }

   private void startEngine() {
      String override = System.getProperty("ossphone.tiktok.dir");
      Path dataDir = override != null && !override.isBlank()
         ? Path.of(override)
         : WebEngineOptions.defaultDataDir().resolveSibling("OssPhone").resolve("TikTok");
      WebEngine created = new WebEngine(new WebEngineOptions(dataDir, "", List.of()));
      created.addStatusListener(this::onEngineStatus);
      this.engine = created;
      created.start();
      String url = this.pendingUrl != null ? this.pendingUrl : FEED_URL;
      this.pendingUrl = null;
      WebPage feed = created.createPage(
         new WebPage.Options("tiktok", VIEW_W, VIEW_H, QUALITY_SCALES[quality()], WebPage.Format.JPEG, 80, this.initScript(), url)
      );
      feed.onMessage(this::onPageMessage);
      feed.setFrameRate(FPS);
      this.page = feed;
      this.awake = true;
      if (this.idleWatcher == null) {
         this.idleWatcher = Thread.ofPlatform().daemon(true).name("ossphone-tiktok-idle").start(this::watchIdle);
         Runtime.getRuntime().addShutdownHook(new Thread(this::shutdown, "ossphone-tiktok-shutdown"));
      }

      this.revision++;
   }

   /** Pauses video and stops the screencast when the app has not been on screen for a moment. */
   private void watchIdle() {
      while (true) {
         try {
            Thread.sleep(500L);
         } catch (InterruptedException var2) {
            return;
         }

         synchronized (this.lock) {
            long away = System.nanoTime() - this.lastShownNanos;
            if (away > IDLE_NANOS) {
               this.rest();
            }

            if (this.engine == null || away <= dev.ossphone.web.PageKeeper.patience(CLOSE_NANOS) || this.busy()) {
               continue;
            }
         }

         this.shutdown();
      }
   }

   /** Something goes on that must not be cut off: signing in or TikTok's check in a window, or a download. */
   private boolean busy() {
      WebEngine.Status s = this.status();
      return this.signInStarted || s == WebEngine.Status.SIGN_IN || s == WebEngine.Status.INSTALLING;
   }

   /** The app went out of sight: the sound stops now, not only once it was not drawn for a while. */
   public void hidden() {
      synchronized (this.lock) {
         this.rest();
      }
   }

   private void rest() {
      if (this.awake && this.page != null) {
         this.awake = false;
         this.call("setPaused", true);
         this.page.setActive(false);
      }
   }

   /** Thrown out of the open apps. */
   public void quit() {
      synchronized (this.lock) {
         if (this.engine == null || this.busy()) {
            return;
         }
      }

      Thread.ofPlatform().daemon(true).name("ossphone-tiktok-quit").start(this::shutdown);
   }

   /** Closes the browser. The next time the app opens it starts again. */
   public void shutdown() {
      WebPage oldPage;
      WebEngine oldEngine;
      synchronized (this.lock) {
         oldPage = this.page;
         oldEngine = this.engine;
         this.page = null;
         this.engine = null;
         this.awake = false;
         this.loginMode = false;
         // What the page said of itself is not true of the next one.
         this.stateSeen = this.gate = this.paused = this.userPaused = this.visiting = false;
         this.videoId = this.channel = "";
         this.photoCount = this.photoIndex = 0;
         this.closing = oldEngine != null;
         this.revision++;
      }

      try {
         if (oldPage != null) {
            oldPage.close();
         }

         if (oldEngine != null) {
            oldEngine.close();
         }
      } catch (Throwable var5) {
         LOGGER.warn("Error closing the TikTok browser", var5);
      } finally {
         synchronized (this.lock) {
            this.closing = false;
            this.revision++;
         }
      }
   }

   private void onEngineStatus(WebEngine.Status status) {
      this.revision++;
      if (status == WebEngine.Status.READY && this.signInStarted) {
         this.signInStarted = false;
         this.verifying = false;
         WebPage p = this.page;
         if (p != null) {
            p.navigate(FEED_URL);
         }
      }
   }

   private void onPageMessage(String json) {
      try {
         JsonObject msg = JsonParser.parseString(json).getAsJsonObject();
         String kind = str(msg, "k");
         if (!"state".equals(kind)) {
            return;
         }

         this.paused = bool(msg, "p");
         this.muted = bool(msg, "m");
         this.gate = bool(msg, "bg");
         this.signedIn = bool(msg, "s");
         this.photoCount = num(msg, "pc");
         this.photoIndex = num(msg, "pi");
         this.videoId = str(msg, "id");
         this.channel = str(msg, "channel");
         this.stateSeen = true;
         this.revision++;
      } catch (RuntimeException var5) {
      }
   }

   // ------------------------------------------------------------------ feed actions

   public void next() {
      this.step("next");
   }

   public void prev() {
      this.step("prev");
   }

   private void step(String method) {
      long now = System.nanoTime();
      if (this.visiting) {
         // From the one clip a friend sent back to one's own.
         if (!this.arriving()) {
            this.visiting = false;
            this.go(FEED_URL);
         }

         return;
      }

      if (now - this.lastStepNanos >= STEP_COOLDOWN_NANOS) {
         this.lastStepNanos = now;
         this.userPaused = false;
         this.call(method);
      }
   }

   /** Left/right inside a photo post. */
   public void photoStep(int direction) {
      this.call("photoStep", direction);
   }

   /** True while the page has not drawn the video it was asked to switch to after the given time. */
   boolean waitingForSwitch(long sinceNanos) {
      WebPage p = this.page;
      if (p == null) {
         return false;
      } else if (System.nanoTime() - sinceNanos < 90_000_000L) {
         return true;
      } else {
         FrameSource.Transition t = p.frames().transition();
         return t != null && t.startedNanos() >= sinceNanos - 5_000_000L && !t.arrived();
      }
   }

   public void togglePause() {
      this.userPaused = !this.paused;
      this.call("setPaused", this.userPaused);
   }

   public void toggleMute() {
      boolean next = !this.muted;
      this.muted = next;
      WebPage p = this.page;
      if (p != null) {
         JsonObject c = new JsonObject();
         c.addProperty("muted", next);
         p.eval("(function(c){window.__dsConfig=Object.assign(window.__dsConfig||{},c);if(window.__doomscrolling)window.__doomscrolling.configure(c);})(" + c + ")");
         p.setInitScript(this.initScript());
      }

      this.revision++;
   }

   /** Opens a TikTok link (from a friend's message) in the app. */
   public void openUrl(String url) {
      if (url != null && VIDEO_URL.matcher(url).matches()) {
         this.loginMode = false;
         this.visiting = true;
         this.go(url);
      }
   }

   /** A clip that a friend sent is on, not the feed. */
   private volatile boolean visiting;
   private volatile long wentAt;

   private void go(String url) {
      this.userPaused = false;
      synchronized (this.lock) {
         if (this.page == null) {
            this.pendingUrl = url;
         } else {
            this.videoId = "";
            this.wentAt = System.nanoTime();
            this.page.navigate(url);
         }
      }

      this.revision++;
   }

   /** Another page was opened and has no clip to show yet. */
   boolean arriving() {
      long at = this.wentAt;
      if (at == 0L) {
         return false;
      }

      long gone = System.nanoTime() - at;
      // The old page may tell about its clip once more.
      if (gone > 12_000_000_000L || gone > 700_000_000L && !this.videoId.isEmpty()) {
         this.wentAt = 0L;
         return false;
      }

      return true;
   }

   /** The first TikTok link inside a chat message, or null. */
   public static String findLink(String text) {
      if (text != null && text.contains("tiktok.com/")) {
         Matcher m = VIDEO_URL.matcher(text);
         return m.find() ? m.group() : null;
      } else {
         return null;
      }
   }

   /** A link to the current post, or null when the page has not told which one it is. */
   String shareUrl() {
      String id = this.videoId;
      String handle = this.channel;
      if (id != null && id.matches("\\d{6,25}")) {
         return handle != null && handle.startsWith("@") && handle.length() > 1
            ? "https://www.tiktok.com/" + handle + (this.photoCount > 0 ? "/photo/" : "/video/") + id
            : "https://www.tiktok.com/@/video/" + id;
      } else {
         return null;
      }
   }

   /** Puts a link on the clipboard. */
   public static void copy(String link) {
      net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
      if (mc != null) {
         mc.execute(() -> mc.keyboardHandler.setClipboard(link));
      }
   }

   // ------------------------------------------------------------------ quality

   private static volatile int quality = -1;

   static int quality() {
      int q = quality;
      if (q < 0) {
         try {
            q = OssConfig.get().tiktokQuality();
         } catch (RuntimeException | LinkageError var2) {
            q = 2;
         }

         quality = q;
      }

      return q;
   }

   void cycleQuality() {
      this.setQuality((quality() + 1) % QUALITY_SCALES.length);
   }

   /** 0 low, 1 medium, 2 high. Saved, and applied to the open pages right away. */
   public void setQuality(int next) {
      next = Math.max(0, Math.min(QUALITY_SCALES.length - 1, next));
      quality = next;

      try {
         OssConfig.get().setTiktokQuality(next);
      } catch (RuntimeException | LinkageError var3) {
      }

      WebPage p = this.page;
      if (p != null) {
         p.resize(VIEW_W, VIEW_H, QUALITY_SCALES[next]);
      }

      this.revision++;
   }

   // ------------------------------------------------------------------ sign in

   /** Shows TikTok's QR login inside the phone: scan it with the TikTok app on a real phone. */
   public void startQrLogin() {
      WebPage p = this.page;
      if (p != null) {
         this.loginMode = true;
         this.loginPageSeen = false;
         this.call("setPaused", true);
         p.navigate(QR_LOGIN_URL);
      }

      this.revision++;
   }

   public void cancelLogin() {
      this.loginMode = false;
      WebPage p = this.page;
      if (p != null) {
         p.navigate(FEED_URL);
      }

      this.revision++;
   }

   private void checkLoginDone() {
      WebPage p = this.page;
      if (p != null) {
         String url = p.url();
         if (url != null && url.contains("/login")) {
            this.loginPageSeen = true;
         } else if (this.loginPageSeen && url != null && url.contains("tiktok.com") && !p.loading()) {
            this.loginMode = false;
            this.signedIn = true;
            if (!url.contains("/foryou")) {
               p.navigate(FEED_URL);
            }

            this.revision++;
         }
      }
   }

   private volatile String notice = "";
   private volatile long noticeNanos;

   private void notice(String text) {
      this.notice = text;
      this.noticeNanos = System.nanoTime();
      this.revision++;
   }

   /** A short message for the feed (taken once), or null. */
   String takeNotice() {
      String n = this.notice;
      if (n.isEmpty() || System.nanoTime() - this.noticeNanos > 3_000_000_000L) {
         return null;
      }

      this.notice = "";
      return n;
   }

   /**
    * TikTok asks a signed-in player to prove they are a person: opens TikTok in a normal browser window on the same
    * profile, where the player passes the check themselves, then comes back with Done.
    */
   public void verifyWithWindow() {
      this.loginMode = false;
      this.verifying = true;
      WebEngine e = this.engine;
      if (e != null && e.openSignInWindow(FEED_URL)) {
         this.signInStarted = true;
      } else {
         this.verifying = false;
      }

      this.revision++;
   }

   /** Fallback: TikTok's normal login in a separate browser window. */
   public void signInWithWindow() {
      this.loginMode = false;
      this.verifying = false;
      WebEngine e = this.engine;
      if (e != null && e.openSignInWindow(LOGIN_URL)) {
         this.signInStarted = true;
      }

      this.revision++;
   }

   public void finishSignIn() {
      WebEngine e = this.engine;
      if (e != null) {
         e.finishSignIn();
      }
   }

   public void downloadBrowser() {
      WebEngine e = this.engine;
      if (e != null) {
         e.installBrowser();
      }
   }

   public void retry() {
      WebEngine e = this.engine;
      if (e != null) {
         e.start();
      }
   }

   /** Pointer input for the page itself (login screen). Canvas coordinates. */
   void pageTap(float x, float y) {
      WebPage p = this.page;
      if (p != null) {
         double cx = x * VIEW_W / 512.0;
         double cy = y * VIEW_H / 1092.0;
         p.mouseMove(cx, cy);
         p.mouseDown(cx, cy, 0);
         p.mouseUp(cx, cy, 0);
      }
   }

   void pageWheel(float x, float y, double cssDelta) {
      WebPage p = this.page;
      if (p != null) {
         p.wheel(x * VIEW_W / 512.0, y * VIEW_H / 1092.0, 0.0, cssDelta);
      }
   }

   private static String quote(String value) {
      return new JsonPrimitive(value == null ? "" : value).toString().replace("<", "\\u003c").replace(">", "\\u003e").replace(String.valueOf((char)0x2028), "\\u2028").replace(String.valueOf((char)0x2029), "\\u2029");
   }

   // ------------------------------------------------------------------ state for the renderer

   private void call(String method, Object... args) {
      WebPage p = this.page;
      if (p != null) {
         StringBuilder sb = new StringBuilder("if(window.__doomscrolling)window.__doomscrolling.").append(method).append('(');

         for (int i = 0; i < args.length; i++) {
            if (i > 0) {
               sb.append(',');
            }

            sb.append(args[i] instanceof String s ? quote(s) : String.valueOf(args[i]));
         }

         p.eval(sb.append(");").toString());
      }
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

   /** Changes whenever the phone screen should be drawn again. */
   public int stateHash() {
      WebPage p = this.page;
      int h = (int)(p == null ? -1L : p.frames().sequence());
      h = 31 * h + this.revision;
      h = 31 * h + this.status().ordinal();
      // Keeps the app drawn (and the browser awake) while the video is paused and no frames arrive.
      return 31 * h + (int)(System.nanoTime() / 250_000_000L);
   }

   /** The newest feed frame as an image, or null before the first one. Render thread only. */
   BufferedImage latestFrame() {
      WebPage p = this.page;
      if (p != this.feedOf) {
         // The browser was closed and opened again: not the last picture of the one before.
         this.feedOf = p;
         this.feedImage.reset();
      }

      return p == null ? null : this.feedImage.latest(p.frames());
   }

   // ------------------------------------------------------------------ page scripts

   private String initScript() {
      JsonObject config = new JsonObject();
      config.addProperty("showCaption", true);
      config.addProperty("autoScroll", true);
      config.addProperty("autoScrollDelayMs", 250);
      config.addProperty("volume", 0.8);
      config.addProperty("muted", this.muted);
      config.addProperty("subtitles", false);
      StringBuilder sb = new StringBuilder(96 * 1024);
      sb.append("if(window.top===window){window.__dsConfig=").append(config.toString().replace("<", "\\u003c")).append(";}\n");

      for (String name : List.of("common.js", "tiktok.js")) {
         String source = readResource("/assets/ossphone/tiktok/bridge/" + name);
         if (source == null) {
            LOGGER.error("Missing TikTok page script {}", name);
         } else {
            sb.append("try{\n").append(source).append("\n}catch(e){try{console.error('[ossphone-tiktok] ").append(name).append("',e);}catch(_){}}\n");
         }
      }

      return sb.toString();
   }

   private static String readResource(String path) {
      try (InputStream in = TikTokApp.class.getResourceAsStream(path)) {
         return in == null ? null : new String(in.readAllBytes(), StandardCharsets.UTF_8);
      } catch (IOException var6) {
         return null;
      }
   }

   private static String str(JsonObject o, String key) {
      JsonElement e = o.get(key);
      return e != null && e.isJsonPrimitive() ? e.getAsString() : "";
   }

   private static int num(JsonObject o, String key) {
      JsonElement e = o.get(key);

      try {
         return e != null && e.isJsonPrimitive() ? e.getAsInt() : 0;
      } catch (RuntimeException var4) {
         return 0;
      }
   }

   private static boolean bool(JsonObject o, String key) {
      JsonElement e = o.get(key);
      return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isBoolean() && e.getAsBoolean();
   }
}
