package dev.ossphone.comms;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.util.Map;

/**
 * Serves the comms page on 127.0.0.1 only: the browser treats localhost as secure, so the page may use the mic
 * (a page set from markup may not). Only the listed files are served.
 */
public final class LocalHttp {
   private static final Map<String, String> FILES = Map.of(
      "/comms.html", "text/html; charset=utf-8",
      "/comms.js", "text/javascript; charset=utf-8",
      "/remote.js", "text/javascript; charset=utf-8",
      "/rooms.js", "text/javascript; charset=utf-8",
      "/peerjs.min.js", "text/javascript; charset=utf-8",
      "/tester.html", "text/html; charset=utf-8",
      "/translate.html", "text/html; charset=utf-8"
   );
   private final HttpServer server;

   public LocalHttp() throws IOException {
      if (System.getProperty("sun.net.httpserver.nodelay") == null) {
         // The last piece of a picture goes at once, too.
         System.setProperty("sun.net.httpserver.nodelay", "true");
      }

      this.server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 8);
      this.server.createContext("/", this::serve);
      // Pictures go both ways at the same time: on one thread each would wait for all the others.
      this.server.setExecutor(java.util.concurrent.Executors.newCachedThreadPool(Thread.ofPlatform().daemon(true).name("ossphone-http-", 1L).factory()));
      start(this.server);
   }

   /**
    * Starts a server that does not keep the game from closing. Its thread is a daemon only if the one that starts it is;
    * otherwise the game waits for it at the end, and Minecraft 26.2 and later report that as a crash.
    */
   public static void start(HttpServer server) {
      Thread t = Thread.ofPlatform().daemon(true).name("ossphone-http").start(server::start);
      try {
         t.join();
      } catch (InterruptedException e) {
         Thread.currentThread().interrupt();
      }
   }

   int port() {
      return this.server.getAddress().getPort();
   }

   public String url(String file) {
      return "http://127.0.0.1:" + this.port() + "/" + file;
   }

   /** Pictures for the page. */
   public PagePipe pipe() {
      return this.pipe;
   }

   String pipeUrl() {
      return this.url(this.pipePath.substring(1));
   }

   private final PagePipe pipe = new PagePipe();
   private final String pipePath = "/air/" + Identity.nonce();

   public void close() {
      this.pipe.close();
      this.server.stop(0);
   }

   /** Files on their way in or out with Air, each under a random name that works once. */
   private final Map<String, byte[]> outgoing = new java.util.concurrent.ConcurrentHashMap<>();
   private final Map<String, Incoming> incoming = new java.util.concurrent.ConcurrentHashMap<>();

   private record Incoming(int size, boolean exact, java.util.function.Predicate<byte[]> done) {
   }

   public String offer(byte[] data) {
      String path = "/air/" + Identity.nonce();
      this.outgoing.put(path, data);
      return this.url(path.substring(1));
   }

   /** {@code done} gets the file and says whether it is what was announced. */
   public String expect(int size, java.util.function.Predicate<byte[]> done) {
      String path = "/air/" + Identity.nonce();
      this.incoming.put(path, new Incoming(size, true, done));
      return this.url(path.substring(1));
   }

   /** For something whose size is not known before. */
   public String expectUpTo(int most, java.util.function.Predicate<byte[]> done) {
      String path = "/air/" + Identity.nonce();
      this.incoming.put(path, new Incoming(most, false, done));
      return this.url(path.substring(1));
   }

   private final Map<String, java.util.function.Consumer<byte[]>> streams = new java.util.concurrent.ConcurrentHashMap<>();

   /** For many small things one after the other, until it is forgotten. */
   public String receive(java.util.function.Consumer<byte[]> each) {
      String path = "/air/" + Identity.nonce();
      this.streams.put(path, each);
      return this.url(path.substring(1));
   }

   public void forget(String url) {
      if (url != null) {
         String path = URI.create(url).getPath();
         this.streams.remove(path);
         this.outgoing.remove(path);
         this.incoming.remove(path);
      }
   }

   /** All of it in one piece if its length is known: many come one after the other. */
   private static byte[] body(HttpExchange ex) throws IOException {
      int most = 8 << 20;
      String said = ex.getRequestHeaders().getFirst("Content-Length");
      int size = said != null && said.matches("\\d{1,7}") ? Integer.parseInt(said) : -1;
      if (size < 0 || size > most) {
         return ex.getRequestBody().readNBytes(most);
      }

      byte[] all = new byte[size];
      int n = ex.getRequestBody().readNBytes(all, 0, size);
      return n == size ? all : java.util.Arrays.copyOf(all, n);
   }

   private void transfer(HttpExchange ex, String path) throws IOException {
      if (path.equals(this.pipePath)) {
         ex.getResponseHeaders().set("Cache-Control", "no-store");
         // Longer than it will ever get: without a length it would go in pieces of 4 kB.
         ex.sendResponseHeaders(200, 1L << 50);
         this.pipe.run(ex.getResponseBody());
         return;
      }

      byte[] data = ex.getRequestMethod().equals("GET") ? this.outgoing.remove(path) : null;
      Incoming in = ex.getRequestMethod().equals("POST") ? this.incoming.remove(path) : null;
      java.util.function.Consumer<byte[]> stream = ex.getRequestMethod().equals("POST") ? this.streams.get(path) : null;
      if (stream != null) {
         byte[] got = body(ex);
         ex.sendResponseHeaders(204, -1);
         stream.accept(got);
      } else if (data != null) {
         ex.getResponseHeaders().set("Cache-Control", "no-store");
         ex.sendResponseHeaders(200, data.length);
         try (OutputStream out = ex.getResponseBody()) {
            out.write(data);
         }
      } else if (in != null) {
         byte[] got = ex.getRequestBody().readNBytes(in.size + 1);
         ex.sendResponseHeaders((in.exact ? got.length == in.size : got.length <= in.size) && in.done.test(got) ? 204 : 422, -1);
      } else {
         ex.sendResponseHeaders(404, -1);
      }
   }

   private void serve(HttpExchange ex) throws IOException {
      try (ex) {
         String path = ex.getRequestURI().getPath();
         if (path.startsWith("/air/")) {
            this.transfer(ex, path);
            return;
         }

         String type = FILES.get(path);
         byte[] body = null;
         if (type != null) {
            try (InputStream in = LocalHttp.class.getResourceAsStream("/assets/ossphone/comms" + path)) {
               body = in == null ? null : in.readAllBytes();
            }
         }

         if (body == null) {
            ex.sendResponseHeaders(404, -1);
            return;
         }

         ex.getResponseHeaders().set("Content-Type", type);
         ex.getResponseHeaders().set("Cache-Control", "no-store");
         ex.sendResponseHeaders(200, body.length);
         try (OutputStream out = ex.getResponseBody()) {
            out.write(body);
         }
      }
   }
}
