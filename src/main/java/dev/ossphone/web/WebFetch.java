package dev.ossphone.web;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Locale;

/**
 * Gets a file from the web without the page's engine, for those that can't hand one over. It is nobody there: no cookies
 * go along, so what needs signing in does not come this way.
 */
final class WebFetch {
   private static HttpClient client;

   private WebFetch() {
   }

   private static synchronized HttpClient client() {
      if (client == null) {
         // Never from a secure address to one that is not.
         client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(15L)).build();
      }

      return client;
   }

   static boolean can(String url) {
      String lower = url.strip().toLowerCase(Locale.ROOT);
      return lower.startsWith("https://") || lower.startsWith("http://");
   }

   /** The answer with its beginning; the rest comes as it is read. Close the body. */
   static HttpResponse<InputStream> open(String url, String from, String agent, String accept) throws IOException, InterruptedException {
      URI to;
      try {
         to = new URI(url.strip().replace(" ", "%20").replace("|", "%7C").replace("[", "%5B").replace("]", "%5D"));
      } catch (java.net.URISyntaxException e) {
         throw new IOException("not an address");
      }

      if (!can(url) || to.getHost() == null) {
         throw new IOException("not an address");
      }

      HttpRequest.Builder b = HttpRequest.newBuilder(to).timeout(Duration.ofSeconds(30L)).header("User-Agent", agent).header("Accept", accept);
      String origin = origin(from);
      if (origin != null && !(origin.startsWith("https:") && to.getScheme().equalsIgnoreCase("http"))) {
         // Some sites give their pictures only to their own pages. Not more of the address than browsers tell.
         b.header("Referer", origin + "/");
      }

      HttpResponse<InputStream> r = client().send(b.build(), HttpResponse.BodyHandlers.ofInputStream());
      if (r.statusCode() / 100 != 2) {
         r.body().close();
         throw new IOException("answered with " + r.statusCode());
      }

      return r;
   }

   private static String origin(String page) {
      try {
         URI u = URI.create(page);
         return u.getHost() == null || !can(page) ? null : u.getScheme() + "://" + u.getHost() + (u.getPort() < 0 ? "" : ":" + u.getPort());
      } catch (IllegalArgumentException e) {
         return null;
      }
   }

   /** All of it, or an error if it is more than {@code most} bytes or takes longer than a minute. */
   static byte[] all(String url, String from, String agent, String accept, int most) throws IOException, InterruptedException {
      long end = System.nanoTime() + 60_000_000_000L;
      try (InputStream in = open(url, from, agent, accept).body()) {
         java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
         byte[] part = new byte[1 << 16];
         int n;
         while ((n = in.read(part)) >= 0) {
            out.write(part, 0, n);
            if (out.size() > most || System.nanoTime() > end) {
               throw new IOException("too large or too slow");
            }
         }

         return out.toByteArray();
      }
   }
}
