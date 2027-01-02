package dev.ossphone.youtube;

import com.google.gson.JsonObject;
import dev.ossphone.tiktok.web.WebEngine;
import dev.ossphone.tiktok.web.WebEngineOptions;
import dev.ossphone.web.PageKeeper;
import dev.ossphone.web.PhonePage;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * YouTube's mobile site for the MeTube app. Without an account it runs in the system's browser engine (PhonePage) and
 * every video plays in LongPlayer. Google does not let people sign in there, so with an account it runs in the hidden
 * Chrome or Edge, where the page plays Shorts and clips of up to a minute itself.
 */
public final class MeTube {
   private static final Logger LOGGER = LoggerFactory.getLogger("ossphone-metube");
   private static final String SITE = "https://m.youtube.com/";
   private static final String SIGN_IN_URL =
      "https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fwww.youtube.com%2F";
   private static final Pattern VIDEO_LINK = Pattern.compile(
      "(?:https?://)?(?:(?:www\\.|m\\.|music\\.)?youtube\\.com/(?:watch\\?(?:\\S*&)?v=|(shorts/)|live/|embed/)|youtu\\.be/)([A-Za-z0-9_-]{11})\\S*");
   /** The page's cookies on macOS; other apps have other names. */
   private static final String STORE = "b1c7e0de-5f0a-4c3f-8a57-2d8e94f1a6c3";
   /** Says whether the last visit was with an account ("chrome") or without ("system"). */
   private static final String ACCOUNT = "account.txt";
   /** The page upright: CSS pixels, and the canvas pixels it fills. */
   private static final int VIEW_W = 360;
   private static final int VIEW_H = 636;
   private static final double SCALE = 512.0 / VIEW_W;
   /** The page sideways (1092 x 512 on the canvas). */
   private static final int WIDE_W = 768;
   private static final double WIDE_SCALE = 1092.0 / WIDE_W;
   private static final int FPS = 30;
   /** The page is closed after this long out of sight; the video is opened again where it was. */
   private static final long CLOSE_AFTER_SECONDS = 180L;
   private static final MeTube INSTANCE = new MeTube();

   private enum SignIn { NONE, WANTED, OPEN }

   private final PageKeeper keeper = new PageKeeper(CLOSE_AFTER_SECONDS, this::open, this::rest, this::leave);
   private volatile PhonePage page;
   private volatile boolean fresh;
   private volatile LongPlayer player;
   private volatile SignIn signIn = SignIn.NONE;
   private volatile boolean wide;
   private int pageW = VIEW_W;
   private int pageH = VIEW_H;
   private String startUrl = SITE;
   private String account = "";
   private volatile int revision;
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

   /** Called every time the app is drawn, upright or sideways, so large on the screen. Opens or wakes the page. */
   public void shown(boolean sideways, float w, float h) {
      PhonePage p = this.keeper.shown();
      if (p == null) {
         return;
      }

      WebEngine chrome = p.chrome();
      if (chrome != null && p.status() == PhonePage.Status.READY) {
         if (this.signIn == SignIn.WANTED) {
            this.signIn = chrome.openSignInWindow(SIGN_IN_URL) ? SignIn.OPEN : SignIn.NONE;
            this.revision++;
         } else if (this.signIn == SignIn.OPEN) {
            this.signIn = SignIn.NONE;
            p.navigate(SITE);
         }
      }

      // Only a page that plays by itself has to turn with the phone.
      boolean turn = sideways && chrome != null;
      int pw = turn ? (int)Math.round(w / WIDE_SCALE) : VIEW_W;
      int ph = turn ? (int)Math.round(h / WIDE_SCALE) : VIEW_H;
      if (this.wide != turn || this.pageW != pw || this.pageH != ph) {
         boolean other = this.wide != turn;
         this.wide = turn;
         this.pageW = pw;
         this.pageH = ph;
         p.resize(pw, ph, turn ? WIDE_SCALE : SCALE);
         if (other) {
            this.sendWide(turn);
         }
      }
   }

   /** Thrown out of the open apps: the next time it begins at the front page, not in the video. */
   public void quit() {
      if (this.page == null) {
         this.startUrl = SITE;
      } else {
         this.fresh = true;
         this.keeper.quit();
      }
   }

   /** The app went out of sight. */
   public void hidden() {
      this.keeper.hidden();
   }

   private void sendWide(boolean on) {
      this.js("window.__metubeWide&&window.__metubeWide(" + on + ")");
   }

   private static Path dir() {
      String override = System.getProperty("ossphone.metube.dir");
      return override != null && !override.isBlank()
         ? Path.of(override)
         : WebEngineOptions.defaultDataDir().resolveSibling("OssPhone").resolve("MeTube");
   }

   private PhonePage open() {
      Path dir = dir();
      this.player = new LongPlayer(this::browserPath, dir.resolveSibling(dir.getFileName() + "Player"),
         new EmbedFiles(dir.resolveSibling(dir.getFileName() + "Engine")),
         dir.resolveSibling(dir.getFileName() + "System"));
      this.longVideo = false;
      this.longId = "";
      this.wide = false;
      boolean chrome = this.signIn != SignIn.NONE || withAccount(dir);
      PhonePage p = new PhonePage(new PhonePage.Setup("metube", dir, VIEW_W, VIEW_H, SCALE, FPS, this.startUrl,
         PhonePage.resource("youtube/page.js"), STORE, !chrome));
      this.page = p;
      p.onMessage(o -> this.onMessage(p, o));
      this.revision++;
      return p;
   }

   /** Whether there is (or may be) an account in the hidden Chrome. */
   private static boolean withAccount(Path dir) {
      try {
         Path file = dir.resolve(ACCOUNT);
         // Versions before this one always used Chrome and kept no note: its profile may hold an account.
         return Files.exists(file) ? Files.readString(file).strip().equals("chrome") : Files.isDirectory(dir.resolve("profile"));
      } catch (IOException e) {
         return false;
      }
   }

   /** The site told whether someone is signed in. That decides where the page opens the next time. */
   private void onUser(PhonePage p, boolean in) {
      String now = in ? "chrome" : "system";
      if (p.chrome() == null || this.signIn != SignIn.NONE || now.equals(this.account)) {
         return;
      }

      try {
         Files.createDirectories(dir());
         Files.writeString(dir().resolve(ACCOUNT), now);
         this.account = now;
      } catch (IOException e) {
         LOGGER.warn("Could not note how MeTube was used", e);
      }
   }

   private Path browserPath() {
      PhonePage p = this.page;
      WebEngine running = p == null ? null : p.chrome();
      if (running != null) {
         return running.browserPath();
      }

      try (WebEngine asked = new WebEngine(new WebEngineOptions(dir(), "", List.of()))) {
         return asked.browserPath();
      }
   }

   /** Out of sight the video pauses. */
   private void rest(boolean away) {
      LongPlayer p = this.player;
      if (p != null && (away || this.longVideo)) {
         p.setVisible(!away);
      }
   }

   /** The page is about to close; it opens again the next time the app is drawn. */
   private void leave() {
      this.startUrl = this.fresh ? SITE : this.resumeUrl();
      this.fresh = false;
      LongPlayer old = this.player;
      this.player = null;
      this.page = null;
      this.revision++;
      if (old != null) {
         // Not at the end of the game: then nothing would wait for it.
         old.close();
      }
   }

   public void shutdown() {
      this.keeper.close();
   }

   private String resumeUrl() {
      LongPlayer p = this.player;
      int at = this.longVideo && p != null ? (int)p.time() : this.seconds;
      return this.watching && !this.videoId.isEmpty() ? SITE + "watch?v=" + this.videoId + "&t=" + at + "s" : SITE;
   }

   private void onMessage(PhonePage from, JsonObject msg) {
      if (from != this.page) {
         return;
      }

      switch (msg.get("k").getAsString()) {
         case "login" -> this.signIn();
         case "fullscreen" -> this.fullscreenAsked = true;
         case "type" -> this.typingAsked = true;
         case "state" -> {
            String id = msg.get("id").getAsString();
            this.videoId = id.matches("[A-Za-z0-9_-]{1,20}") ? id : "";
            this.seconds = msg.get("t").getAsInt();
            this.shorts = msg.get("shorts").getAsBoolean();
            this.home = msg.get("home").getAsBoolean();
            this.watching = msg.get("watch").getAsBoolean();
            this.onLong(msg.get("long").getAsBoolean(), msg.get("start").getAsInt());
            // A page that was just loaded does not know yet that the phone is sideways.
            if (msg.get("wide").getAsBoolean() != this.wide) {
               this.sendWide(this.wide);
            }

            if (msg.get("vol").getAsInt() != dev.ossphone.OssConfig.get().videoLoud()) {
               this.sendVolume();
            }

            if (!msg.get("user").isJsonNull()) {
               this.onUser(from, msg.get("user").getAsBoolean());
            }
         }
         default -> {
         }
      }

      this.revision++;
   }

   /** The page is on a video for the phone's player (or not any more). */
   private void onLong(boolean now, int start) {
      LongPlayer p = this.player;
      if (p == null) {
         return;
      }

      if (now && !this.videoId.equals(this.longId)) {
         this.longId = this.videoId;
         p.play(this.videoId, start, this.shorts);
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

   /** The video that is open, for {@link WatchLater}, or null. */
   public WatchLater.Video video() {
      PhonePage p = this.page;
      if (p == null || this.videoId.isEmpty() || !this.watching && !this.shorts) {
         return null;
      }

      String title = p.title() == null ? "" : p.title().replaceFirst("^\\(\\d+\\) ", "").replaceFirst(" - YouTube$", "").strip();
      return new WatchLater.Video(this.videoId, title.isEmpty() || title.equals("YouTube") ? "Video" : title, this.shorts);
   }

   /** Opens a video that was put aside, also when there is no page yet. */
   public void open(WatchLater.Video v) {
      String url = SITE + (v.small() ? "shorts/" : "watch?v=") + v.id();
      this.startUrl = url;
      this.navigate(url);
   }

   private void navigate(String url) {
      PhonePage p = this.page;
      if (p != null) {
         p.navigate(url);
      }
   }

   /** One page back. Returns false on YouTube's home page (or with no page at all). */
   public boolean back() {
      PhonePage p = this.page;
      if (p == null) {
         return false;
      }

      if (p.status() != PhonePage.Status.READY) {
         if (this.signIn != SignIn.WANTED) {
            return false;
         }

         // No Chrome for signing in: back to the page that works without an account.
         this.signIn = SignIn.NONE;
         this.reopen();
         return true;
      }

      if (this.home) {
         return false;
      }

      // After the page was opened again on a video there is nothing to go back to.
      if (p.canBack()) {
         p.back();
      } else {
         p.navigate(SITE);
      }

      return true;
   }

   /** Google's sign-in in a normal browser window; the user types there, never here. */
   private void signIn() {
      if (this.signIn == SignIn.NONE) {
         this.signIn = SignIn.WANTED;
         PhonePage p = this.page;
         if (p != null && p.chrome() == null) {
            this.reopen();
         }
      }
   }

   /** Closes the page; the app opens the right one the next time it is drawn. */
   private void reopen() {
      Thread.ofPlatform().daemon(true).name("ossphone-metube-reopen").start(() -> {
         this.keeper.close();
         this.revision++;
      });
   }

   /** The button of the status page: done signing in, download Chrome, or try again. */
   public void statusButton() {
      PhonePage p = this.page;
      if (p != null) {
         if (p.failed() != null) {
            p.reload();
         } else {
            p.statusButton();
         }
      }
   }

   private void js(String code) {
      PhonePage p = this.page;
      if (p != null) {
         p.js(code);
      }
   }

   // Pointer input, in canvas pixels from the page's top left corner (the scale is the same both ways up).

   public void mouseDown(float x, float y) {
      PhonePage p = this.page;
      if (p != null) {
         p.mouseDown(x / SCALE, y / SCALE);
      }
   }

   public void mouseMove(float x, float y) {
      PhonePage p = this.page;
      if (p != null) {
         p.mouseMove(x / SCALE, y / SCALE);
      }
   }

   public void mouseUp(float x, float y) {
      PhonePage p = this.page;
      if (p != null) {
         p.mouseUp(x / SCALE, y / SCALE);
      }
   }

   /** Moves the page under (x, y) by canvas pixels; positive goes further down / right. */
   public void scrollBy(float x, float y, float dx, float dy) {
      PhonePage p = this.page;
      if (p != null) {
         p.wheel(x / SCALE, y / SCALE, dx / SCALE, dy / SCALE);
      }
   }

   private void sendVolume() {
      this.js("window.__metubeVolume&&window.__metubeVolume(" + dev.ossphone.OssConfig.get().videoLoud() + ")");
   }

   /** 0 to 100, for every video from now on. {@code keep} is false while a slider is still being dragged. */
   public void setVolume(int loud, boolean keep) {
      dev.ossphone.OssConfig.get().setVideoLoud(loud, keep);
      LongPlayer p = this.player;
      if (p != null) {
         p.volume(dev.ossphone.OssConfig.get().videoLoud());
      }

      this.sendVolume();
      this.revision++;
   }

   /** To the next (or previous) short. */
   public void swipe(boolean next) {
      this.js("window.__metubeSwipe&&window.__metubeSwipe(" + next + ")");
   }

   // ------------------------------------------------------------------ state for drawing

   /** The newest picture of the page, or null before the first one. Render thread only. */
   public BufferedImage frame() {
      PhonePage p = this.page;
      return p == null ? null : p.frame();
   }

   public PhonePage.Status status() {
      PhonePage p = this.page;
      return p == null ? PhonePage.Status.STARTING : p.status();
   }

   public String statusDetail() {
      PhonePage p = this.page;
      return p == null ? "" : p.statusDetail();
   }

   public float installProgress() {
      PhonePage p = this.page;
      return p == null ? 0.0F : p.installProgress();
   }

   /** YouTube could not be reached. */
   public boolean unreachable() {
      PhonePage p = this.page;
      return p != null && p.failed() != null;
   }

   /** Chrome is there (or asked for) only to sign in. */
   public boolean signingIn() {
      return this.signIn != SignIn.NONE;
   }

   /** A video page is open (that is what can be shown sideways). */
   public boolean watching() {
      return this.watching;
   }

   /** Plays the open video or short, unless the page does that itself: then null. */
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
      PhonePage p = this.page;
      LongPlayer video = this.longPlayer();
      return (this.revision + (video == null ? 0 : video.revision() * 17)) * 31 + (p == null ? 0 : p.revision());
   }
}
