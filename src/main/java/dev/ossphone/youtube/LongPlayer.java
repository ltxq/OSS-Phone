package dev.ossphone.youtube;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.ossphone.tiktok.web.PlainBrowser;
import dev.ossphone.web.PageOptions;
import dev.ossphone.web.SystemWeb;
import dev.ossphone.web.WebHost;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Plays full videos with YouTube's own embedded player (assets/ossphone/youtube/player.html). YouTube stops a video
 * after a minute in the hidden browser, so that page runs in one of three other places, the first that works here:
 * <ul>
 * <li>the browser engine that is part of Windows and macOS, in a window out of sight (SystemWeb);
 * <li>an embedded Chromium without a window (EmbedMain), fetched once when the player agrees (EmbedFiles);
 * <li>an ordinary browser window behind the game, which needs no download. The page there asks the user once to share
 * its tab, crops it to the video and sends the pictures.
 * </ul>
 */
public final class LongPlayer {
   public enum Phase { OFFER, DOWNLOADING, UNPACKING, CLOSED, STARTING, ASKING, LOADING, SHOWING, NOT_ALLOWED, ERROR }

   private static final Logger LOGGER = LoggerFactory.getLogger("ossphone-metube");
   private static final int WIDTH = 910;
   private static final int HEIGHT = 512;
   private static final int FPS = 30;
   private static final Pattern RAW = Pattern.compile("n=(\\d{1,12})&w=(\\d{1,4})&h=(\\d{1,4})");
   private static final int MAX_BODY = 4 * 1024 * 1024;
   private static final int PLAYING = 1;
   private static final int BUFFERING = 3;
   private static final int ENDED = 0;
   /** How long the page waits for something to do before it tells its state again. */
   private static final long ANSWER_NANOS = 150_000_000L;
   private static final int HTML5_ERROR = 5;
   private static final long NO_PAGE_NANOS = 30_000_000_000L;
   private static final long NO_PICTURE_NANOS = 40_000_000_000L;

   private final Supplier<Path> browserPath;
   private final Path profile;
   private final Object lock = new Object();
   private HttpServer server;
   private ExecutorService workers;
   private PlainBrowser window;
   private final EmbedFiles files;
   /** Where the system's engine keeps its log. */
   private final Path systemDir;
   /** YouTube did not play in the system's engine; tried again the next time the game runs. */
   private static volatile boolean systemFailed;
   private WebHost host;
   private Process embedded;
   private boolean onSystem;
   /** When the player process started or got its video, whichever is later. */
   private volatile long since;
   private volatile boolean contact;
   /** Chosen on the phone instead of the download; asked again the next time the game runs. */
   private static volatile boolean useWindow;
   private volatile boolean visible = true;
   private boolean openWhenShown;
   /** What was asked last; the page may still be loading. */
   private volatile boolean wantsPlay;
   private boolean opening;
   private boolean failed;
   private boolean closed;
   private JsonArray commands = new JsonArray();
   private String id = "";
   /** A short: the picture is upright, and it starts again at its end. */
   private volatile boolean upright;
   private boolean hostUpright;
   private boolean resumeWhenShown;
   private long frameNumber;
   // Told by the page.
   private volatile boolean ready;
   private volatile boolean sharing;
   private volatile int error;
   private volatile String playingId = "";
   private volatile int state = -1;
   private volatile double time;
   private volatile double duration;
   private volatile BufferedImage frame;
   private volatile int revision;

   LongPlayer(Supplier<Path> browserPath, Path profile, EmbedFiles files, Path systemDir) {
      this.browserPath = browserPath;
      this.profile = profile;
      this.files = files;
      this.systemDir = systemDir;
   }

   // ------------------------------------------------------------------ actions

   /** Plays a video; opens the window when there is none. */
   void play(String videoId, double start, boolean isShort) {
      synchronized (this.lock) {
         this.upright = isShort;
         this.shape();
         this.id = videoId;
         this.frame = null;
         this.error = 0;
         this.time = start;
         this.duration = 0.0;
         this.resumeWhenShown = false;
         this.wantsPlay = true;
         this.since = System.nanoTime();
         this.command("load", videoId, start);
         this.command("volume", dev.ossphone.OssConfig.get().videoLoud());
         if (!this.alive() && !this.mustAsk()) {
            this.open();
         }
      }

      this.revision++;
   }

   /** Turns the page of the system's engine for what plays. */
   private void shape() {
      if (this.host != null && this.hostUpright != this.upright) {
         this.hostUpright = this.upright;
         JsonObject o = new JsonObject();
         o.addProperty("c", "size");
         o.addProperty("w", this.upright ? HEIGHT : WIDTH);
         o.addProperty("h", this.upright ? WIDTH : HEIGHT);
         o.addProperty("scale", 1.0);
         this.host.send(o);
      }
   }

   /** Opens the window again after it was closed, at the same place in the video. */
   public void reopen() {
      this.play(this.id, this.time, this.upright);
   }

   /** No window-less player yet, and the player has not chosen the window either. */
   private boolean mustAsk() {
      return !useWindow && !systemUsable() && this.files.supported() && !this.files.installed();
   }

   private static boolean systemUsable() {
      return !systemFailed && SystemWeb.usable();
   }

   private boolean alive() {
      return this.window != null && this.window.alive() || this.host != null && this.host.alive()
         || this.embedded != null && this.embedded.isAlive();
   }

   /** Agreed to the download; the video starts by itself when it is done. */
   public void download() {
      this.files.install(() -> {
         synchronized (this.lock) {
            if (this.visible && !this.closed) {
               this.reopen();
            } else {
               this.openWhenShown = true;
            }
         }
      });
      this.revision++;
   }

   /** Plays in a browser window behind the game, without the download. */
   public void useWindow() {
      useWindow = true;
      this.reopen();
   }

   public long downloadSize() {
      return this.files.size();
   }

   public float downloadProgress() {
      return this.files.progress();
   }

   public boolean downloadFailed() {
      return this.files.failed();
   }

   private void open() {
      if (this.opening) {
         return;
      }

      this.opening = true;
      this.failed = false;
      this.ready = false;
      this.sharing = false;
      this.contact = false;
      this.onSystem = false;
      Thread.ofPlatform().daemon(true).name("ossphone-metube-player").start(() -> {
         PlainBrowser opened = null;
         Process process = null;
         WebHost page = null;
         boolean system = !useWindow && systemUsable();
         try {
            Path browser = this.browserPath.get();
            if (system) {
               page = SystemWeb.open(this.systemDir, new PageOptions(this.serve() + "?embed", WIDTH, HEIGHT, 1.0, FPS, "", "", ""), new Pictures());
            } else if (!useWindow && this.files.installed()) {
               String url = this.serve();
               process = this.files.open(url + "?embed", url.replace("player.html", "frame"));
            } else if (browser != null) {
               opened = PlainBrowser.open(browser, this.profile, this.serve(), 880, 700);
            }
         } catch (IOException | RuntimeException e) {
            LOGGER.warn("Could not open the MeTube player window", e);
         }

         synchronized (this.lock) {
            this.opening = false;
            if (this.closed) {
               // The app was closed while this started.
               end(opened, page, process);
               return;
            }

            this.failed = opened == null && page == null && process == null;
            this.window = opened;
            this.host = page;
            this.hostUpright = false;
            this.shape();
            this.embedded = process;
            this.onSystem = system;
            this.since = System.nanoTime();
         }

         this.revision++;
      });
   }

   /** When the system's engine turns out not to work on this computer: on to the next way. */
   private void checkSystem() {
      String why = null;
      if (this.opening || this.closed || !this.onSystem) {
         return;
      } else if (this.host == null) {
         why = "it did not start";
      } else if (this.frame == null && !this.host.alive()) {
         why = "it ended, see player.log";
      } else if (this.error == HTML5_ERROR) {
         why = "YouTube stopped the video";
      } else if (this.frame == null && this.visible && this.wantsPlay) {
         long waited = System.nanoTime() - this.since;
         // Not being online yet is not its fault: then the page is there but the player in it is not ready.
         if (!this.contact && waited > NO_PAGE_NANOS) {
            why = "the page did not open";
         } else if (this.ready && waited > NO_PICTURE_NANOS) {
            why = "no picture came";
         }
      }

      if (why != null) {
         LOGGER.warn("MeTube: the system's browser engine does not play here ({})", why);
         systemFailed = true;
         end(null, this.host, null);
         this.host = null;
         this.onSystem = false;
         this.reopen();
      }
   }

   public void toggle() {
      this.setPlaying(!this.playing());
   }

   private static void end(PlainBrowser window, WebHost host, Process process) {
      if (window != null) {
         window.close();
      }

      if (host != null) {
         host.close();
      }

      if (process != null) {
         try {
            // It ends by itself when its input ends.
            process.getOutputStream().close();
         } catch (IOException e) {
            process.destroy();
         }
      }
   }

   private void setPlaying(boolean on) {
      this.wantsPlay = on;
      synchronized (this.lock) {
         this.command(on ? "play" : "pause");
      }

      // Shown at once; the page confirms it a moment later.
      this.state = on ? PLAYING : 2;
      this.revision++;
   }

   public void seek(double seconds) {
      synchronized (this.lock) {
         this.command("seek", seconds);
      }

      this.time = seconds;
      this.revision++;
   }

   /** 0 to 100. */
   void volume(int loud) {
      synchronized (this.lock) {
         // While the slider is dragged only the newest counts.
         int last = this.commands.size() - 1;
         if (last >= 0 && this.commands.get(last).getAsJsonArray().get(0).getAsString().equals("volume")) {
            this.commands.remove(last);
         }

         this.command("volume", loud);
      }
   }

   /** The phone went out of sight or came back: pause, and go on if it was playing. */
   void setVisible(boolean visible) {
      this.visible = visible;
      if (visible) {
         if (this.openWhenShown) {
            this.openWhenShown = false;
            this.reopen();
         } else if (this.resumeWhenShown) {
            this.resumeWhenShown = false;
            this.since = System.nanoTime();
            this.setPlaying(true);
         }
      } else if (this.playing() || this.wantsPlay && this.state != ENDED) {
         this.resumeWhenShown = true;
         this.setPlaying(false);
      }
   }

   /** Another page is open on the phone. */
   void stop() {
      this.resumeWhenShown = false;
      this.openWhenShown = false;
      if (this.playing() || this.wantsPlay) {
         this.setPlaying(false);
      }
   }

   /** Opens the video's own YouTube page in the player's browser (for videos that may not be embedded). */
   public void openOnYouTube() {
      String url = "https://www.youtube.com/watch?v=" + this.id;
      Thread.ofPlatform().daemon(true).name("ossphone-metube-open").start(() -> {
         try {
            // The running browser takes this over; the process started here ends by itself.
            PlainBrowser.open(this.browserPath.get(), this.profile, url, 1000, 720);
         } catch (IOException | RuntimeException e) {
            LOGGER.warn("Could not open the video in the browser", e);
         }
      });
   }

   void close() {
      synchronized (this.lock) {
         this.closed = true;
         end(this.window, this.host, this.embedded);
         this.window = null;
         this.host = null;
         this.embedded = null;

         if (this.server != null) {
            this.server.stop(0);
            this.server = null;
            this.workers.shutdownNow();
         }

         this.ready = false;
         this.sharing = false;
         this.frame = null;
         this.state = -1;
         this.commands = new JsonArray();
      }

      this.revision++;
   }

   private void command(String name, Object... args) {
      // A new video makes everything asked before it pointless.
      if (name.equals("load")) {
         this.commands = new JsonArray();
      }

      JsonArray c = new JsonArray();
      c.add(name);
      for (Object a : args) {
         if (a instanceof Number n) {
            c.add(n);
         } else {
            c.add(String.valueOf(a));
         }
      }

      this.commands.add(c);
      this.lock.notifyAll();
   }

   // ------------------------------------------------------------------ the page's side

   /** Starts the server for the page if needed; the address holds a secret so that other web pages can not talk to it. */
   private String serve() throws IOException {
      synchronized (this.lock) {
         if (this.server != null) {
            this.server.stop(0);
            this.workers.shutdownNow();
         }

         String secret = "/" + UUID.randomUUID() + "/";
         HttpServer s = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 8);
         this.workers = Executors.newFixedThreadPool(3, r -> Thread.ofPlatform().daemon(true).name("ossphone-metube-http").unstarted(r));
         s.setExecutor(this.workers);
         s.createContext(secret + "player.html", ex -> file(ex, "player.html", "text/html; charset=utf-8"));
         s.createContext(secret + "player.js", ex -> file(ex, "player.js", "text/javascript; charset=utf-8"));
         s.createContext(secret + "state", this::onState);
         s.createContext(secret + "frame", this::onFrame);
         dev.ossphone.comms.LocalHttp.start(s);
         this.server = s;
         this.frameNumber = 0L;
         // By name: from a bare 127.0.0.1 YouTube refuses most music videos (error 150), as if they were not to be embedded.
         return "http://localhost:" + s.getAddress().getPort() + secret + "player.html";
      }
   }

   private static void file(HttpExchange ex, String name, String type) throws IOException {
      try (InputStream in = LongPlayer.class.getResourceAsStream("/assets/ossphone/youtube/" + name)) {
         answer(ex, in.readAllBytes(), type);
      }
   }

   private static void answer(HttpExchange ex, byte[] body, String type) throws IOException {
      try (ex) {
         ex.getResponseHeaders().set("Content-Type", type);
         ex.getResponseHeaders().set("Cache-Control", "no-store");
         ex.sendResponseHeaders(200, body.length == 0 ? -1 : body.length);
         if (body.length > 0) {
            ex.getResponseBody().write(body);
         }
      }
   }

   private void onState(HttpExchange ex) throws IOException {
      byte[] body = ex.getRequestBody().readNBytes(65536);
      JsonArray send;
      try {
         JsonObject s = JsonParser.parseString(new String(body, StandardCharsets.UTF_8)).getAsJsonObject();
         synchronized (this.lock) {
            long until = System.nanoTime() + ANSWER_NANOS;
            long left;
            while (this.commands.isEmpty() && !this.closed && (left = (until - System.nanoTime()) / 1_000_000L) > 0L) {
               this.lock.wait(left);
            }

            send = this.commands;
            this.commands = new JsonArray();
            this.contact = true;
            boolean wasReady = this.ready;
            this.ready = s.get("ready").getAsBoolean();
            if (this.ready && !wasReady) {
               this.since = System.nanoTime();
            }

            this.sharing = s.get("sharing").getAsBoolean();
            // What the page says is older than commands it is only now getting.
            if (send.isEmpty()) {
               this.playingId = s.get("id").getAsString();
               this.error = s.get("error").getAsInt();
               this.state = s.get("st").getAsInt();
               if (this.playingId.equals(this.id)) {
                  this.time = s.get("t").getAsDouble();
                  this.duration = s.get("d").getAsDouble();
                  if (this.upright && this.state == ENDED && this.wantsPlay) {
                     this.command("seek", 0.0);
                     this.command("play");
                     this.state = BUFFERING;
                     this.time = 0.0;
                  }
               }
            }
         }
      } catch (RuntimeException e) {
         send = new JsonArray();
      } catch (InterruptedException e) {
         // Closing.
         ex.close();
         return;
      }

      this.revision++;
      answer(ex, send.toString().getBytes(StandardCharsets.UTF_8), "application/json");
   }

   private void onFrame(HttpExchange ex) throws IOException {
      byte[] body = ex.getRequestBody().readNBytes(MAX_BODY);
      String query = ex.getRequestURI().getQuery();
      Matcher raw = RAW.matcher(query == null ? "" : query);
      if (raw.matches()) {
         this.show(raw(body, Integer.parseInt(raw.group(2)), Integer.parseInt(raw.group(3))), Long.parseLong(raw.group(1)));
         answer(ex, new byte[0], "text/plain");
         return;
      }

      long n = query != null && query.matches("n=\\d{1,12}") ? Long.parseLong(query.substring(2)) : 0L;
      BufferedImage image = null;
      try (MemoryCacheImageInputStream in = new MemoryCacheImageInputStream(new ByteArrayInputStream(body))) {
         image = ImageIO.read(in);
      } catch (IOException | RuntimeException e) {
         LOGGER.debug("Bad picture from the player");
      }

      this.show(image, n);
      answer(ex, new byte[0], "text/plain");
   }

   /** A picture from the embedded player: 4 bytes for a pixel, blue first. */
   private static BufferedImage raw(byte[] body, int w, int h) {
      if (w < 1 || h < 1 || body.length != w * h * 4) {
         return null;
      }

      BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
      ByteBuffer.wrap(body).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().get(((DataBufferInt)image.getRaster().getDataBuffer()).getData());
      return image;
   }

   /** What the page process of the system's engine sends. */
   private final class Pictures implements WebHost.Listener {
      private long number;

      @Override
      public void picture(BufferedImage image) {
         if (image.getHeight() > image.getWidth() != LongPlayer.this.upright) {
            // From before it turned.
            return;
         }

         LongPlayer.this.show(image, ++this.number);
      }

      @Override
      public void event(JsonObject event) {
         // The page itself tells its state (onState).
      }
   }

   private void show(BufferedImage image, long n) {
      synchronized (this.lock) {
         // Two may be decoded at once. Pictures of the video before this one are not shown.
         if (image != null && (n > this.frameNumber || n == 1L) && this.playingId.equals(this.id)) {
            this.frameNumber = n;
            this.frame = image;
            this.revision++;
         }
      }
   }

   // ------------------------------------------------------------------ state for drawing

   public Phase phase() {
      synchronized (this.lock) {
         this.checkSystem();
         if (!this.alive() && !this.opening && this.mustAsk()) {
            return !this.files.busy() ? Phase.OFFER : this.files.unpacking() ? Phase.UNPACKING : Phase.DOWNLOADING;
         } else if (this.failed) {
            return Phase.ERROR;
         } else if (this.opening) {
            return Phase.STARTING;
         } else if (!this.alive()) {
            return Phase.CLOSED;
         } else if (!this.ready) {
            return Phase.STARTING;
         } else if (!this.sharing) {
            return Phase.ASKING;
         } else if (this.error == 101 || this.error == 150 || this.error == 153) {
            return Phase.NOT_ALLOWED;
         } else if (this.error != 0) {
            return Phase.ERROR;
         } else {
            return this.frame == null ? Phase.LOADING : Phase.SHOWING;
         }
      }
   }

   public BufferedImage frame() {
      return this.frame;
   }

   public boolean playing() {
      return this.state == PLAYING || this.state == BUFFERING;
   }

   public boolean buffering() {
      return this.state == BUFFERING;
   }

   public double time() {
      return this.time;
   }

   public double duration() {
      return this.duration;
   }

   int revision() {
      return this.revision;
   }
}
