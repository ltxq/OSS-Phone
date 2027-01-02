package dev.ossphone.music;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.IntFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Hands the page that plays its songs. Only this computer can reach it, and its address holds a secret so that other
 * web pages can not. It gives out nothing but the songs of the list, by number.
 */
final class SongServer implements AutoCloseable {
   private static final Pattern RANGE = Pattern.compile("bytes=(\\d{1,18})-(\\d{0,18})");
   private static final int MOST_FRAME = 8 << 20;
   private final HttpServer server;
   private final ExecutorService workers = Executors.newCachedThreadPool(r -> Thread.ofPlatform().daemon(true).name("ossphone-music-http").unstarted(r));
   private final String base;

   /** @param song the file of a song's number, or null */
   SongServer(IntFunction<Path> song) throws IOException {
      this(song, n -> null, d -> {
      });
   }

   /** @param film the same for the videos behind them, whose pictures come back to {@code frames} */
   SongServer(IntFunction<Path> song, IntFunction<Path> film, java.util.function.Consumer<byte[]> frames) throws IOException {
      String secret = "/" + UUID.randomUUID() + "/";
      this.server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 8);
      this.server.setExecutor(this.workers);
      this.server.createContext(secret + "page", ex -> {
         byte[] page = "<!doctype html><meta charset=utf-8><title>Music</title>".getBytes(StandardCharsets.UTF_8);
         try (ex) {
            ex.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
            ex.sendResponseHeaders(200, page.length);
            ex.getResponseBody().write(page);
         }
      });
      this.server.createContext(secret + "song/", ex -> {
         try (ex) {
            String name = ex.getRequestURI().getPath().substring((secret + "song/").length());
            Path file = name.matches("\\d{1,9}") ? song.apply(Integer.parseInt(name)) : null;
            send(ex, file, null);
         } catch (IOException e) {
            // The page has enough, or went on to another song.
         }
      });
      this.server.createContext(secret + "film/", ex -> {
         try (ex) {
            String name = ex.getRequestURI().getPath().substring((secret + "film/").length());
            send(ex, name.matches("\\d{1,9}") ? film.apply(Integer.parseInt(name)) : null, "video/mp4");
         } catch (IOException e) {
            // As above.
         }
      });
      this.server.createContext(secret + "frame", ex -> {
         try (ex) {
            byte[] got = ex.getRequestBody().readNBytes(MOST_FRAME);
            ex.sendResponseHeaders(204, -1L);
            frames.accept(got);
         } catch (IOException e) {
            // The next one comes soon.
         }
      });
      dev.ossphone.comms.LocalHttp.start(this.server);
      this.base = "http://127.0.0.1:" + this.server.getAddress().getPort() + secret;
   }

   String page() {
      return this.base + "page";
   }

   String film(int id) {
      return this.base + "film/" + id;
   }

   String frame() {
      return this.base + "frame";
   }

   String song(int id) {
      return this.base + "song/" + id;
   }

   private static void send(HttpExchange ex, Path file, String type) throws IOException {
      if (file == null || !Files.isRegularFile(file)) {
         ex.sendResponseHeaders(404, -1L);
         return;
      }

      try (RandomAccessFile in = new RandomAccessFile(file.toFile(), "r")) {
         long size = in.length();
         long from = 0L;
         long to = size - 1L;
         String range = ex.getRequestHeaders().getFirst("Range");
         Matcher m = RANGE.matcher(range == null ? "" : range);
         boolean some = m.matches();
         if (some) {
            from = Long.parseLong(m.group(1));
            to = m.group(2).isEmpty() ? to : Math.min(to, Long.parseLong(m.group(2)));
         }

         if (from > to) {
            ex.getResponseHeaders().set("Content-Range", "bytes */" + size);
            ex.sendResponseHeaders(416, -1L);
            return;
         }

         ex.getResponseHeaders().set("Content-Type", type != null ? type : type(file.getFileName().toString()));
         ex.getResponseHeaders().set("Accept-Ranges", "bytes");
         ex.getResponseHeaders().set("Cache-Control", "no-store");
         if (some) {
            ex.getResponseHeaders().set("Content-Range", "bytes " + from + "-" + to + "/" + size);
         }

         ex.sendResponseHeaders(some ? 206 : 200, to - from + 1L);
         in.seek(from);
         byte[] buffer = new byte[65536];
         long left = to - from + 1L;
         try (OutputStream out = ex.getResponseBody()) {
            int n;
            while (left > 0L && (n = in.read(buffer, 0, (int)Math.min(buffer.length, left))) > 0) {
               out.write(buffer, 0, n);
               left -= n;
            }
         }
      }
   }

   private static String type(String name) {
      return switch (name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT)) {
         case "mp3" -> "audio/mpeg";
         case "m4a", "mp4", "aac" -> "audio/mp4";
         case "flac" -> "audio/flac";
         case "ogg", "opus" -> "audio/ogg";
         default -> "audio/wav";
      };
   }

   @Override
   public void close() {
      this.server.stop(0);
      this.workers.shutdownNow();
   }
}
