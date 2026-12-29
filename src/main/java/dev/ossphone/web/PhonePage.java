package dev.ossphone.web;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.ossphone.tiktok.FrameImage;
import dev.ossphone.tiktok.web.WebEngine;
import dev.ossphone.tiktok.web.WebEngineOptions;
import dev.ossphone.tiktok.web.WebPage;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * One web page for an app of the phone: pictures of it, and taps, typing and commands for it. It runs in the browser
 * engine of the system (SystemWeb), or, where that is missing or does not work, in a hidden Chrome or Edge (WebEngine).
 * Neither can be seen beside the game. The page gets phone.js, which among others keeps it from the camera.
 */
public final class PhonePage implements AutoCloseable {
   public enum Status { STARTING, READY, NO_BROWSER, INSTALLING, SIGN_IN, FAILED }

   /** A list the page wants to open; the phone draws it. */
   public record Choice(List<String> options, List<Boolean> off, int selected) {
   }

   /**
    * @param dir where cookies and logs are kept
    * @param store the name (a UUID) of the page's cookies on macOS
    * @param system false to go straight to the hidden Chrome
    * @param files the listener asks the player about files the page gives (see Downloads); otherwise they are refused
    */
   public record Setup(String name, Path dir, int width, int height, double scale, int fps, String url, String script, String store, boolean system, boolean files) {
      public Setup(String name, Path dir, int width, int height, double scale, int fps, String url, String script, String store, boolean system) {
         this(name, dir, width, height, scale, fps, url, script, store, system, false);
      }
   }

   private static final Logger LOGGER = LoggerFactory.getLogger("ossphone-web");
   /** Sites have a layout for phones, which they send only to phones. */
   private static final String IPHONE =
      "Mozilla/5.0 (iPhone; CPU iPhone OS 18_6 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.6 Mobile/15E148 Safari/604.1";
   private static final String ANDROID =
      "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Mobile Safari/537.36";
   private static final long NO_ANSWER_NANOS = 25_000_000_000L;
   private static final long NO_PICTURE_NANOS = 30_000_000_000L;
   private static final long CRASH_AGAIN_NANOS = 60_000_000_000L;

   private final Setup setup;
   private final String script;
   private final Object lock = new Object();
   private final FrameImage chromeImage = new FrameImage();
   private final List<Consumer<JsonObject>> listeners = new ArrayList<>();
   private WebHost host;
   private WebEngine engine;
   private WebPage page;
   private boolean closed;
   private boolean active = true;
   private int width;
   private int height;
   private double scale;
   private long since;
   private long crashed;
   private volatile boolean answered;
   private volatile BufferedImage frame;
   private volatile int revision;
   // Told by the page.
   private volatile String url;
   private volatile String title = "";
   private volatile boolean canBack;
   private volatile boolean canForward;
   private volatile boolean loading = true;
   private volatile double progress;
   private volatile String failed;
   private volatile String failedUrl = "";
   private volatile boolean typing;
   private volatile Choice choice;
   private volatile boolean full;
   private volatile boolean fullChanged;

   public PhonePage(Setup setup) {
      this.setup = setup;
      this.script = resource("web/phone.js") + "\n" + setup.script();
      this.width = setup.width();
      this.height = setup.height();
      this.scale = setup.scale();
      this.url = setup.url();
      this.since = System.nanoTime();
      synchronized (this.lock) {
         if (!setup.system() || !SystemWeb.usable() || !this.openHost()) {
            this.openChrome();
         }
      }
   }

   /** Text of one of the mod's own files under assets/ossphone. */
   public static String resource(String name) {
      try (InputStream in = PhonePage.class.getResourceAsStream("/assets/ossphone/" + name)) {
         return new String(in.readAllBytes(), StandardCharsets.UTF_8);
      } catch (IOException e) {
         throw new UncheckedIOException(e);
      }
   }

   // ------------------------------------------------------------------ the two engines

   private boolean openHost() {
      this.answered = false;
      this.since = System.nanoTime();
      try {
         this.host = SystemWeb.open(this.setup.dir().resolve("system"),
            new PageOptions(this.url, this.width, this.height, this.scale, this.setup.fps(), HelperProcess.MAC ? IPHONE : ANDROID, this.script, this.setup.store(), this.setup.files()),
            new FromHost());
         return true;
      } catch (IOException | RuntimeException | LinkageError e) {
         LOGGER.warn("Could not start the system's browser engine", e);
         SystemWeb.giveUp("it did not start");
         return false;
      }
   }

   private void openChrome() {
      this.engine = new WebEngine(new WebEngineOptions(this.setup.dir(), "", List.of("--user-agent=" + ANDROID)));
      this.engine.addStatusListener(s -> this.revision++);
      if (this.setup.files()) {
         // It lets nothing through by itself; only says that there was something.
         this.engine.onDownload(to -> {
            JsonObject o = new JsonObject();
            o.addProperty("k", "download");
            o.addProperty("url", to);
            this.tell(o);
         });
      }

      this.engine.start();
      this.page = this.engine.createPage(new WebPage.Options(this.setup.name(), this.width, this.height, this.scale, WebPage.Format.JPEG, 80, this.script, this.url));
      this.page.onMessage(this::onText);
      this.page.setFrameRate(Math.max(1, this.setup.fps()));
      this.page.setActive(this.active);
      this.revision++;
   }

   private final class FromHost implements WebHost.Listener {
      @Override
      public void picture(BufferedImage image) {
         PhonePage.this.frame = image;
         PhonePage.this.revision++;
      }

      @Override
      public void event(JsonObject e) {
         PhonePage.this.answered = true;
         switch (HostIn.text(e, "k")) {
            case "nav" -> {
               PhonePage.this.onPlace(e);
               PhonePage.this.canBack = HostIn.flag(e, "back");
               PhonePage.this.canForward = HostIn.flag(e, "forward");
            }
            case "msg" -> PhonePage.this.onText(HostIn.text(e, "text"));
            case "fail" -> {
               PhonePage.this.failed = HostIn.text(e, "text");
               PhonePage.this.failedUrl = HostIn.text(e, "url");
            }
            default -> PhonePage.this.tell(e);
         }

         PhonePage.this.revision++;
      }
   }

   /** Goes on with the hidden Chrome when the system's engine turns out not to work on this computer. */
   private void check() {
      synchronized (this.lock) {
         if (this.host == null || this.closed) {
            return;
         }

         long now = System.nanoTime();
         String why = null;
         if (!this.host.alive()) {
            if ((this.frame != null || this.setup.fps() == 0 && this.answered) && (this.crashed == 0L || now - this.crashed > CRASH_AGAIN_NANOS)) {
               LOGGER.warn("The page of {} ended; opening it again", this.setup.name());
               this.crashed = now;
               this.typing = false;
               this.tellGone();
               if (this.openHost()) {
                  return;
               }
            }

            why = "it ended, see player.log";
         } else if (!this.answered && now - this.since > NO_ANSWER_NANOS) {
            why = "no answer";
         } else if (this.frame == null && this.setup.fps() > 0 && this.active && !this.loading && now - this.since > NO_PICTURE_NANOS) {
            why = "no picture came";
         }

         if (why != null) {
            SystemWeb.giveUp(why);
            this.tellGone();
            this.host.close();
            this.host = null;
            this.frame = null;
            this.openChrome();
         }
      }
   }

   private void onPlace(JsonObject o) {
      String to = HostIn.text(o, "url");
      if (!to.isEmpty()) {
         if (!to.equals(this.url)) {
            this.typing = false;
            this.choice = null;
         }

         this.url = to;
      }

      this.title = HostIn.text(o, "title");
      boolean was = this.loading;
      this.loading = HostIn.flag(o, "loading");
      this.progress = HostIn.number(o, "progress");
      if (this.loading && !was) {
         this.failed = null;
         if (this.full) {
            this.full = false;
            this.fullChanged = true;
         }
      }
   }

   private void onText(String json) {
      JsonObject o;
      try {
         o = JsonParser.parseString(json).getAsJsonObject();
         switch (HostIn.text(o, "k")) {
            case "doc" -> {
               this.onPlace(o);
               this.askHistory();
            }
            case "field" -> this.typing = HostIn.flag(o, "on");
            case "full" -> {
               this.full = HostIn.flag(o, "on");
               this.fullChanged = true;
            }
            case "select" -> {
               List<String> texts = new ArrayList<>();
               List<Boolean> off = new ArrayList<>();
               for (JsonElement e : o.getAsJsonArray("options")) {
                  texts.add(HostIn.text(e.getAsJsonObject(), "t"));
                  off.add(HostIn.flag(e.getAsJsonObject(), "off"));
               }

               this.choice = new Choice(texts, off, (int)HostIn.number(o, "at"));
            }
            case "download", "downloading", "downloaded", "gone" -> {
               // Only the engine itself can say so, not a script on the page.
            }
            default -> this.tell(o);
         }
      } catch (RuntimeException e) {
         LOGGER.debug("Unexpected message from a page");
      }

      this.revision++;
   }

   private void askHistory() {
      WebPage p;
      synchronized (this.lock) {
         p = this.page;
      }

      if (p != null) {
         p.history((back, forward) -> {
            this.canBack = back;
            this.canForward = forward;
            this.revision++;
         });
      }
   }

   private void tell(JsonObject o) {
      synchronized (this.listeners) {
         this.listeners.forEach(l -> l.accept(o));
      }
   }

   /** The engine ended, and all it was downloading. */
   private void tellGone() {
      JsonObject o = new JsonObject();
      o.addProperty("k", "gone");
      this.tell(o);
   }

   /** What a page takes the phone's browser for. */
   static String agent() {
      return HelperProcess.MAC ? IPHONE : ANDROID;
   }

   /** Gets what the page's own script sends (as JSON), "alert", what is told about files ("download" and so on) and "gone". Not on the render thread. */
   public void onMessage(Consumer<JsonObject> listener) {
      synchronized (this.listeners) {
         this.listeners.add(listener);
      }
   }

   // ------------------------------------------------------------------ commands

   private static JsonObject command(String name) {
      JsonObject o = new JsonObject();
      o.addProperty("c", name);
      return o;
   }

   private void send(JsonObject o, Consumer<WebPage> chrome) {
      synchronized (this.lock) {
         if (this.host != null) {
            this.host.send(o);
         } else if (this.page != null) {
            chrome.accept(this.page);
         }
      }
   }

   public void navigate(String to) {
      this.url = to;
      this.failed = null;
      this.loading = true;
      this.typing = false;
      this.revision++;
      JsonObject o = command("go");
      o.addProperty("url", to);
      this.send(o, p -> p.navigate(to));
   }

   public void back() {
      this.send(command("back"), p -> p.eval("history.back()"));
   }

   public void forward() {
      this.send(command("forward"), p -> p.eval("history.forward()"));
   }

   public void reload() {
      if (this.failed != null) {
         this.navigate(this.failedUrl.isEmpty() ? this.url : this.failedUrl);
      } else {
         this.send(command("reload"), WebPage::reload);
      }
   }

   public void js(String code) {
      JsonObject o = command("js");
      o.addProperty("s", code);
      this.send(o, p -> p.eval(code));
   }

   public void type(String text) {
      JsonObject o = command("text");
      o.addProperty("s", text);
      this.send(o, p -> p.insertText(text));
   }

   /** A key by its name in the DOM: Backspace, Enter or an arrow. */
   public void key(String name) {
      JsonObject o = command("key");
      o.addProperty("s", name);
      this.send(o, p -> p.key(name));
   }

   /** Ends typing in the page. */
   public void leaveField() {
      this.typing = false;
      this.js("window.__phoneBlur&&__phoneBlur()");
   }

   /** Removes what pages kept, on macOS; "cleared" is told when it is done. Elsewhere it is all in the folder. */
   public void clear() {
      this.send(command("clear"), p -> {
      });
   }

   public void choose(int index) {
      this.choice = null;
      this.revision++;
      if (index >= 0) {
         this.js("window.__phoneSelect&&__phoneSelect(" + index + ")");
      }
   }

   void saveDownload(long id, Path to) {
      JsonObject o = command("save");
      o.addProperty("id", id);
      o.addProperty("path", to.toString());
      this.send(o, p -> {
      });
   }

   void stopDownload(long id) {
      JsonObject o = command("stopfile");
      o.addProperty("id", id);
      this.send(o, p -> {
      });
   }

   public void leaveFull() {
      this.js("window.__phoneLeaveFull&&__phoneLeaveFull()");
   }

   // Pointer input in CSS pixels.

   public void mouseDown(double x, double y) {
      this.send(at("down", x, y), p -> p.mouseDown(x, y, 0));
   }

   public void mouseMove(double x, double y) {
      this.send(at("move", x, y), p -> p.mouseMove(x, y));
   }

   public void mouseUp(double x, double y) {
      this.send(at("up", x, y), p -> p.mouseUp(x, y, 0));
   }

   /** Moves the page under a point; positive goes further down / right. */
   public void wheel(double x, double y, double dx, double dy) {
      JsonObject o = at("wheel", x, y);
      o.addProperty("dx", dx);
      o.addProperty("dy", dy);
      this.send(o, p -> p.wheel(x, y, dx, dy));
   }

   private static JsonObject at(String name, double x, double y) {
      JsonObject o = command(name);
      o.addProperty("x", x);
      o.addProperty("y", y);
      return o;
   }

   public void resize(int w, int h, double newScale) {
      synchronized (this.lock) {
         this.width = w;
         this.height = h;
         this.scale = newScale;
      }

      JsonObject o = command("size");
      o.addProperty("w", w);
      o.addProperty("h", h);
      o.addProperty("scale", newScale);
      this.send(o, p -> p.resize(w, h, newScale));
   }

   /** Out of sight nothing on the page plays and no pictures are taken. */
   public void setActive(boolean on) {
      synchronized (this.lock) {
         if (this.active == on) {
            return;
         }

         this.active = on;
         if (on) {
            // Time out of sight does not count as waiting.
            this.since = System.nanoTime();
         }
      }

      JsonObject o = command("active");
      o.addProperty("on", on);
      this.send(o, p -> p.setActive(on));
   }

   @Override
   public void close() {
      WebHost h;
      WebPage p;
      WebEngine e;
      synchronized (this.lock) {
         this.closed = true;
         h = this.host;
         p = this.page;
         e = this.engine;
         this.host = null;
         this.page = null;
         this.engine = null;
      }

      if (h != null) {
         h.close();
      }

      if (p != null) {
         p.close();
         e.close();
      }
   }

   // ------------------------------------------------------------------ state for drawing

   /** The newest picture of the page, or null before the first one. Render thread only. */
   public BufferedImage frame() {
      this.check();
      WebPage p;
      synchronized (this.lock) {
         if (this.host != null) {
            return this.frame;
         }

         p = this.page;
      }

      return p != null && this.status() == Status.READY ? this.chromeImage.latest(p.frames()) : null;
   }

   /** For a page that nobody draws: call now and then, so that a page that ended is noticed. */
   public void watch() {
      this.check();
   }

   public Status status() {
      WebEngine e = this.chrome();
      if (e == null) {
         return this.answered ? Status.READY : Status.STARTING;
      }

      return switch (e.status()) {
         case READY -> Status.READY;
         case NO_BROWSER -> Status.NO_BROWSER;
         case INSTALLING -> Status.INSTALLING;
         case SIGN_IN -> Status.SIGN_IN;
         case FAILED -> Status.FAILED;
         default -> Status.STARTING;
      };
   }

   /** The hidden Chrome, when the page runs in that. */
   public WebEngine chrome() {
      synchronized (this.lock) {
         return this.engine;
      }
   }

   public String statusDetail() {
      WebEngine e = this.chrome();
      return e == null ? "" : e.statusDetail();
   }

   public float installProgress() {
      WebEngine e = this.chrome();
      return e == null ? 0.0F : e.installProgress();
   }

   /** The button of a status page: done signing in, download Chrome, or try again. */
   public void statusButton() {
      WebEngine e = this.chrome();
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

   public String url() {
      return this.failed != null && !this.failedUrl.isEmpty() ? this.failedUrl : this.url;
   }

   public String title() {
      return this.title;
   }

   public boolean canBack() {
      return this.canBack;
   }

   public boolean canForward() {
      return this.canForward;
   }

   public boolean loading() {
      return this.loading;
   }

   /** 0..1, or 0 where the engine does not tell. */
   public double progress() {
      return this.progress;
   }

   /** Why the page could not be opened (may be empty), or null. */
   public String failed() {
      return this.failed;
   }

   /** A field on the page was tapped: what is typed goes there. */
   public boolean typing() {
      return this.typing;
   }

   public Choice choice() {
      return this.choice;
   }

   /** Something on the page fills the screen. */
   public boolean full() {
      return this.full;
   }

   /** True once after that changed. */
   public boolean takeFullChanged() {
      boolean changed = this.fullChanged;
      this.fullChanged = false;
      return changed;
   }

   public int revision() {
      WebPage p;
      synchronized (this.lock) {
         p = this.page;
      }

      return this.revision * 31 + (p == null ? 0 : Long.hashCode(p.frames().sequence()));
   }
}
