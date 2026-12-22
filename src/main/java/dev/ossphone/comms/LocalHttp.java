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
      "/peerjs.min.js", "text/javascript; charset=utf-8",
      "/tester.html", "text/html; charset=utf-8"
   );
   private final HttpServer server;

   public LocalHttp() throws IOException {
      this.server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 8);
      this.server.createContext("/", this::serve);
      this.server.setExecutor(null);
      this.server.start();
   }

   int port() {
      return this.server.getAddress().getPort();
   }

   public String url(String file) {
      return "http://127.0.0.1:" + this.port() + "/" + file;
   }

   public void close() {
      this.server.stop(0);
   }

   /** Files on their way in or out with Air, each under a random name that works once. */
   private final Map<String, byte[]> outgoing = new java.util.concurrent.ConcurrentHashMap<>();
   private final Map<String, Incoming> incoming = new java.util.concurrent.ConcurrentHashMap<>();

   private record Incoming(int size, java.util.function.Predicate<byte[]> done) {
   }

   public String offer(byte[] data) {
      String path = "/air/" + Identity.nonce();
      this.outgoing.put(path, data);
      return this.url(path.substring(1));
   }

   /** {@code done} gets the file and says whether it is what was announced. */
   public String expect(int size, java.util.function.Predicate<byte[]> done) {
      String path = "/air/" + Identity.nonce();
      this.incoming.put(path, new Incoming(size, done));
      return this.url(path.substring(1));
   }

   public void forget(String url) {
      if (url != null) {
         String path = URI.create(url).getPath();
         this.outgoing.remove(path);
         this.incoming.remove(path);
      }
   }

   private void transfer(HttpExchange ex, String path) throws IOException {
      byte[] data = ex.getRequestMethod().equals("GET") ? this.outgoing.remove(path) : null;
      Incoming in = ex.getRequestMethod().equals("POST") ? this.incoming.remove(path) : null;
      if (data != null) {
         ex.getResponseHeaders().set("Cache-Control", "no-store");
         ex.sendResponseHeaders(200, data.length);
         try (OutputStream out = ex.getResponseBody()) {
            out.write(data);
         }
      } else if (in != null) {
         byte[] got = ex.getRequestBody().readNBytes(in.size + 1);
         ex.sendResponseHeaders(got.length == in.size && in.done.test(got) ? 204 : 422, -1);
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
