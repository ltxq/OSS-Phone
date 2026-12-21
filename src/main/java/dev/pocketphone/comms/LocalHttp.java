package dev.pocketphone.comms;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.Map;

/**
 * Serves the comms page on 127.0.0.1 only: the browser treats localhost as secure, so the page may use the mic
 * (a page set from markup may not). Only the listed files are served.
 */
final class LocalHttp {
   private static final Map<String, String> FILES = Map.of(
      "/comms.html", "text/html; charset=utf-8",
      "/comms.js", "text/javascript; charset=utf-8",
      "/peerjs.min.js", "text/javascript; charset=utf-8",
      "/tester.html", "text/html; charset=utf-8"
   );
   private final HttpServer server;

   LocalHttp() throws IOException {
      this.server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 8);
      this.server.createContext("/", this::serve);
      this.server.setExecutor(null);
      this.server.start();
   }

   int port() {
      return this.server.getAddress().getPort();
   }

   String url(String file) {
      return "http://127.0.0.1:" + this.port() + "/" + file;
   }

   void close() {
      this.server.stop(0);
   }

   private void serve(HttpExchange ex) throws IOException {
      try (ex) {
         String path = ex.getRequestURI().getPath();
         String type = FILES.get(path);
         byte[] body = null;
         if (type != null) {
            try (InputStream in = LocalHttp.class.getResourceAsStream("/assets/pocketphone/comms" + path)) {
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
