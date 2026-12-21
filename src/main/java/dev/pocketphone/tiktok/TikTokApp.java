package dev.pocketphone.tiktok;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import dev.pocketphone.PocketConfig;
import dev.pocketphone.tiktok.web.FrameSource;
import dev.pocketphone.tiktok.web.WebEngine;
import dev.pocketphone.tiktok.web.WebEngineOptions;
import dev.pocketphone.tiktok.web.WebPage;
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
 * The browser engine (package dev.pocketphone.tiktok.web), the page scripts (assets/pocketphone/tiktok/bridge)
 * and the comments page (assets/pocketphone/tiktok/comments.html) come from Doomscroll by FlxmeMC, MIT License.
 * See META-INF/LICENSE-doomscroll.txt.
 */
public final class TikTokApp {
   private static final Logger LOGGER = LoggerFactory.getLogger("pocketphone-tiktok");
   private static final TikTokApp INSTANCE = new TikTokApp();
   public static final String FEED_URL = "https://www.tiktok.com/foryou";
   public static final String LOGIN_URL = "https://www.tiktok.com/login";
   public static final String QR_LOGIN_URL = "https://www.tiktok.com/login/qrcode";
   private static final Pattern VIDEO_URL = Pattern.compile("https://(?:www\\.|m\\.|vm\\.|vt\\.)?tiktok\\.com/[A-Za-z0-9@._/\\-?=&%]+");
   /** Browser viewport in CSS pixels. Same shape as the 512x1092 phone screen. */
   static final int VIEW_W = 360;
   static final int VIEW_H = 768;
   /** Comments sheet: canvas pixels and its CSS height at the same scale as the feed. */
   static final int SHEET_H = 720;
   static final int SHEET_CSS_H = 506;
   static final String[] QUALITY_LABELS = new String[]{"Low", "Medium", "High"};
   private static final double[] QUALITY_SCALES = new double[]{0.75, 1.0, 640.0 / 360.0};
   private static final int FPS = 30;
   private static final long IDLE_NANOS = 1_500_000_000L;
   private static final long STEP_COOLDOWN_NANOS = 120_000_000L;

   private final Object lock = new Object();
   private WebEngine engine;
   private WebPage page;
   private WebPage commentsPage;
   private Thread idleWatcher;
   private volatile boolean awake;
   private volatile long lastShownNanos;
   private volatile boolean signInStarted;
   private volatile int revision;
   private long lastStepNanos;
   private String pendingUrl;
   private final FrameImage feedImage = new FrameImage();
   private final FrameImage commentsImage = new FrameImage();

   // Video state reported by the page.
   volatile boolean paused;
   volatile boolean userPaused;
   volatile boolean liked;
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
   volatile String title = "";
   volatile String avatar = "";
   volatile String likes = "";
   volatile String commentsCount = "";
   private volatile long likeFlashNanos;

   // In-phone QR login.
   volatile boolean loginMode;
   private volatile boolean loginPageSeen;

   // Comments.
   volatile boolean commentsOpen;
   private volatile long commentsOpenedNanos;
   private final Object commentsLock = new Object();
   private String commentsJson = "";
   private String sentCommentsJson = "";
   private int commentsRevision;

   private TikTokApp() {
   }

   public static TikTokApp get() {
      return INSTANCE;
   }

   // ------------------------------------------------------------------ lifecycle

   /** Called every time the app is drawn. Starts or wakes the browser. */
   void shown() {
      this.lastShownNanos = System.nanoTime();
      synchronized (this.lock) {
         if (this.engine == null) {
            this.startEngine();
         }

         if (!this.awake && this.page != null) {
            this.awake = true;
            this.page.setActive(true);
            if (this.commentsPage != null && this.commentsOpen) {
               this.commentsPage.setActive(true);
            }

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
      String override = System.getProperty("pocketphone.tiktok.dir");
      Path dataDir = override != null && !override.isBlank()
         ? Path.of(override)
         : WebEngineOptions.defaultDataDir().resolveSibling("PocketPhone").resolve("TikTok");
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
         this.idleWatcher = Thread.ofPlatform().daemon(true).name("pocketphone-tiktok-idle").start(this::watchIdle);
         Runtime.getRuntime().addShutdownHook(new Thread(this::shutdown, "pocketphone-tiktok-shutdown"));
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
            if (this.awake && this.page != null && System.nanoTime() - this.lastShownNanos > IDLE_NANOS) {
               this.awake = false;
               this.call("setPaused", true);
               this.page.setActive(false);
               if (this.commentsPage != null) {
                  this.commentsPage.setActive(false);
               }
            }
         }
      }
   }

   /** Closes the browser. The next time the app opens it starts again. */
   public void shutdown() {
      WebPage oldPage;
      WebPage oldComments;
      WebEngine oldEngine;
      synchronized (this.lock) {
         oldPage = this.page;
         oldComments = this.commentsPage;
         oldEngine = this.engine;
         this.page = null;
         this.commentsPage = null;
         this.engine = null;
         this.awake = false;
         this.commentsOpen = false;
         this.loginMode = false;
         this.revision++;
      }

      try {
         if (oldComments != null) {
            oldComments.close();
         }

         if (oldPage != null) {
            oldPage.close();
         }

         if (oldEngine != null) {
            oldEngine.close();
         }
      } catch (Throwable var5) {
         LOGGER.warn("Error closing the TikTok browser", var5);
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
         if ("comments".equals(kind)) {
            this.onBridgeComments(msg);
            return;
         }

         if ("event".equals(kind)) {
            String name = str(msg, "name");
            if ("like_failed".equals(name)) {
               this.notice("The like didn't go through");
            } else if ("like_verify".equals(name)) {
               this.notice("TikTok wants a check: tap Verify");
            } else if ("signin_required".equals(name)) {
               this.notice("Sign in to like videos");
            }

            return;
         }

         if (!"state".equals(kind)) {
            return;
         }

         this.paused = bool(msg, "p");
         this.liked = bool(msg, "l");
         this.muted = bool(msg, "m");
         this.gate = bool(msg, "bg");
         this.signedIn = bool(msg, "s");
         this.photoCount = num(msg, "pc");
         this.photoIndex = num(msg, "pi");
         String id = str(msg, "id");
         if (!id.equals(this.videoId)) {
            this.videoId = id;
            this.pushCommentsVideo();
         }

         this.channel = str(msg, "channel");
         this.title = str(msg, "title");
         this.avatar = str(msg, "avatar");
         this.likes = str(msg, "likes");
         this.commentsCount = str(msg, "commentsCount");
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

   public void toggleLike() {
      if (!this.liked) {
         this.likeFlashNanos = System.nanoTime();
      }

      this.call("toggleLike");
   }

   void flashLike() {
      this.likeFlashNanos = System.nanoTime();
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
         this.closeComments();
         this.loginMode = false;
         this.userPaused = false;
         synchronized (this.lock) {
            if (this.page == null) {
               this.pendingUrl = url;
            } else {
               this.page.navigate(url);
            }
         }

         this.revision++;
      }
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

   /** Puts a link to the current post on the clipboard. Returns false when there is nothing to share. */
   boolean copyLink() {
      String url = this.shareUrl();
      if (url == null) {
         return false;
      } else {
         net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
         mc.execute(() -> mc.keyboardHandler.setClipboard(url));
         return true;
      }
   }

   // ------------------------------------------------------------------ quality

   private static volatile int quality = -1;

   static int quality() {
      int q = quality;
      if (q < 0) {
         try {
            q = PocketConfig.get().tiktokQuality();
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
         PocketConfig.get().setTiktokQuality(next);
      } catch (RuntimeException | LinkageError var3) {
      }

      WebPage p = this.page;
      if (p != null) {
         p.resize(VIEW_W, VIEW_H, QUALITY_SCALES[next]);
      }

      WebPage c = this.commentsPage;
      if (c != null) {
         c.resize(VIEW_W, SHEET_CSS_H, QUALITY_SCALES[next]);
      }

      this.revision++;
   }

   public boolean commentsOpen() {
      return this.commentsOpen;
   }

   // ------------------------------------------------------------------ sign in

   /** Shows TikTok's QR login inside the phone: scan it with the TikTok app on a real phone. */
   public void startQrLogin() {
      this.closeComments();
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
      this.closeComments();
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

   // ------------------------------------------------------------------ comments

   public void openComments() {
      if (!this.commentsOpen) {
         WebEngine e = this.engine;
         if (e != null && e.status() == WebEngine.Status.READY) {
            synchronized (this.commentsLock) {
               this.commentsJson = this.emptyComments(true, "");
               this.sentCommentsJson = "";
            }

            this.commentsOpen = true;
            this.commentsOpenedNanos = System.nanoTime();
            synchronized (this.lock) {
               if (this.commentsPage == null) {
                  WebPage c = e.createPage(
                     new WebPage.Options("comments", VIEW_W, SHEET_CSS_H, QUALITY_SCALES[quality()], WebPage.Format.JPEG, 88, "", "about:blank")
                  );
                  c.onMessage(this::onCommentsPageMessage);
                  c.setFrameRate(FPS);
                  String html = readResource("/assets/pocketphone/tiktok/comments.html");
                  c.setHtml(html != null ? html : "<!doctype html><meta charset=utf-8><body style=background:#121212>");
                  this.commentsPage = c;
               } else {
                  this.commentsPage.setActive(true);
               }
            }

            this.pushCommentsAll();
            this.call("setCommentsOpen", true);
            this.revision++;
         }
      }
   }

   public void closeComments() {
      if (this.commentsOpen) {
         this.commentsOpen = false;
         this.call("setCommentsOpen", false);
         WebPage c = this.commentsPage;
         if (c != null) {
            c.setActive(false);
         }

         this.revision++;
      }
   }

   float commentsProgress() {
      float t = Math.min(1.0F, (float)(System.nanoTime() - this.commentsOpenedNanos) / 220_000_000.0F);
      return this.commentsOpen ? 1.0F - (1.0F - t) * (1.0F - t) * (1.0F - t) : 0.0F;
   }

   BufferedImage latestCommentsFrame() {
      WebPage c = this.commentsPage;
      return c != null && this.commentsOpen && c.frames().sequence() > 0L ? this.commentsImage.latest(c.frames()) : null;
   }

   /** Pointer input for the comments sheet. Coordinates inside the sheet, in canvas pixels. */
   void commentsTap(float x, float y) {
      WebPage c = this.commentsPage;
      if (c != null) {
         double cx = x * VIEW_W / 512.0;
         double cy = y * SHEET_CSS_H / (double)SHEET_H;
         c.mouseMove(cx, cy);
         c.mouseDown(cx, cy, 0);
         c.mouseUp(cx, cy, 0);
      }
   }

   void commentsWheel(float x, float y, double cssDelta) {
      WebPage c = this.commentsPage;
      if (c != null) {
         c.wheel(x * VIEW_W / 512.0, y * SHEET_CSS_H / (double)SHEET_H, 0.0, cssDelta);
      }
   }

   private void onBridgeComments(JsonObject msg) {
      if (this.commentsOpen && bool(msg, "open")) {
         synchronized (this.commentsLock) {
            this.commentsJson = msg.toString();
         }

         this.pushCommentsState(false);
      }
   }

   private void onCommentsPageMessage(String raw) {
      try {
         JsonObject msg = JsonParser.parseString(raw).getAsJsonObject();
         if ("ui".equals(str(msg, "k"))) {
            String action = str(msg, "a");
            String id = str(msg, "id");
            switch (action) {
               case "close":
                  this.closeComments();
                  break;
               case "loadMore":
                  this.call("loadMoreComments");
                  break;
               case "replies":
                  this.call("loadReplies", id);
                  break;
               case "sort":
                  this.call("setCommentsSort", id);
                  break;
               case "retry":
                  this.call("retryComments");
                  break;
               case "signIn":
                  this.startQrLogin();
                  break;
               case "verify":
                  this.verifyWithWindow();
            }
         }
      } catch (RuntimeException var5) {
      }
   }

   private void pushCommentsAll() {
      WebPage c = this.commentsPage;
      if (c != null) {
         JsonObject theme = new JsonObject();
         theme.addProperty("accent", "#fe2c55");
         theme.addProperty("platform", "tiktok");
         c.eval(commentsCall("setTheme", theme.toString(), 0));
         this.pushCommentsVideo();
         this.pushCommentsState(true);
      }
   }

   private void pushCommentsVideo() {
      WebPage c = this.commentsPage;
      if (c != null && this.commentsOpen) {
         JsonObject video = new JsonObject();
         video.addProperty("title", this.title);
         video.addProperty("channel", this.channel);
         video.addProperty("avatar", this.avatar);
         c.eval(commentsCall("setVideo", video.toString(), 0));
         synchronized (this.commentsLock) {
            this.commentsJson = this.emptyComments(true, "");
         }

         this.pushCommentsState(false);
      }
   }

   private void pushCommentsState(boolean force) {
      WebPage c = this.commentsPage;
      if (c != null && this.commentsOpen) {
         synchronized (this.commentsLock) {
            if (!this.commentsJson.isEmpty() && (force || !this.commentsJson.equals(this.sentCommentsJson))) {
               this.sentCommentsJson = this.commentsJson;
               c.eval(commentsCall("setState", this.commentsJson, ++this.commentsRevision));
            }
         }
      }
   }

   private String emptyComments(boolean loading, String error) {
      JsonObject obj = new JsonObject();
      obj.addProperty("k", "comments");
      obj.addProperty("id", this.videoId);
      obj.addProperty("open", true);
      obj.addProperty("loading", loading);
      obj.addProperty("signIn", false);
      obj.addProperty("disabled", false);
      obj.addProperty("error", error);
      obj.addProperty("total", "");
      obj.addProperty("sort", "");
      obj.add("sorts", new com.google.gson.JsonArray());
      obj.addProperty("hasMore", false);
      obj.add("items", new com.google.gson.JsonArray());
      return obj.toString();
   }

   /** Same as Doomscroll's BridgeScripts.commentsCall: waits for the comments page, newest call per method wins. */
   private static String commentsCall(String method, String json, int revision) {
      return "(function(){const q=window.__dsPending=window.__dsPending||{};q."
         + method
         + "="
         + quote(json)
         + ";let n=0;(function run(){const c=window.__dsComments;if(!c){if(n++<100)setTimeout(run,60);return;}const j=q."
         + method
         + ";if(j===undefined)return;delete q."
         + method
         + ";c."
         + method
         + "(JSON.parse(j));"
         + (revision > 0 ? "window.__dsRev=" + revision + ";" : "")
         + "})();})()";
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

   boolean likeFlashing() {
      return System.nanoTime() - this.likeFlashNanos < 700_000_000L;
   }

   /** Changes whenever the phone screen should be drawn again. */
   public int stateHash() {
      WebPage p = this.page;
      WebPage c = this.commentsPage;
      int h = (int)(p == null ? -1L : p.frames().sequence());
      h = 31 * h + (int)(c == null || !this.commentsOpen ? -1L : c.frames().sequence());
      h = 31 * h + this.revision;
      h = 31 * h + this.status().ordinal();
      h = 31 * h + (this.likeFlashing() ? 1 : 0);
      if (this.commentsOpen && this.commentsProgress() < 1.0F) {
         h = 31 * h + (int)(System.nanoTime() / 8_000_000L);
      }

      // Keeps the app drawn (and the browser awake) while the video is paused and no frames arrive.
      return 31 * h + (int)(System.nanoTime() / 250_000_000L);
   }

   /** The newest feed frame as an image, or null before the first one. Render thread only. */
   BufferedImage latestFrame() {
      WebPage p = this.page;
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
         String source = readResource("/assets/pocketphone/tiktok/bridge/" + name);
         if (source == null) {
            LOGGER.error("Missing TikTok page script {}", name);
         } else {
            sb.append("try{\n").append(source).append("\n}catch(e){try{console.error('[pocketphone-tiktok] ").append(name).append("',e);}catch(_){}}\n");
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
