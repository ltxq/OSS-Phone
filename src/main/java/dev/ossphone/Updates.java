package dev.ossphone;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Whether there is a newer OSS Phone for this Minecraft. Asks the public list of releases, at most once in half a day,
 * says nothing of the player, and is silent about whatever goes wrong. Downloads nothing: it only shows the page.
 */
public final class Updates {
   public static final String PAGE = "https://github.com/ltxq/OSS-Phone/releases/latest";
   private static final URI LIST = URI.create("https://api.github.com/repos/ltxq/OSS-Phone/releases/latest");
   private static final long EVERY_MS = 12L * 3_600_000L;
   private static final long AGAIN_MS = 15L * 60_000L;
   /** Not while the game is still busy with starting. */
   private static final long FIRST_MS = 60_000L;
   private static final int MOST = 1 << 20;
   private static final Pattern VERSION = Pattern.compile("v?(\\d{1,4})\\.(\\d{1,4})(?:\\.(\\d{1,4}))?");

   public enum State { UNKNOWN, ASKING, NEWEST, NEWER, FAILED }

   private static final long BEGAN = System.currentTimeMillis();
   private static volatile State state = State.UNKNOWN;
   private static volatile String newest;
   private static volatile long nextAt;

   private Updates() {
   }

   public static State state() {
      return state;
   }

   /** The newer version, or null if this is the newest as far as we know. */
   public static String newer() {
      return state == State.ASKING || state == State.NEWER ? newest : null;
   }

   public static String version() {
      try {
         String v = net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer("ossphone").orElseThrow().getMetadata().getVersion().getFriendlyString();
         return v.contains("+") ? v.substring(0, v.indexOf('+')) : v;
      } catch (RuntimeException | LinkageError e) {
         return "-";
      }
   }

   /** Of the game, as the names of our files have it. */
   public static String game() {
      try {
         return net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer("minecraft").orElseThrow().getMetadata().getVersion().getFriendlyString();
      } catch (RuntimeException | LinkageError e) {
         return "";
      }
   }

   /** Every now and then: asks if it is time to. */
   public static void tick() {
      long now = System.currentTimeMillis();
      if (OssConfig.get().updateCheck() && now - BEGAN > FIRST_MS && now >= nextAt) {
         ask();
      }
   }

   public static synchronized void ask() {
      if (state == State.ASKING) {
         return;
      }

      state = State.ASKING;
      nextAt = System.currentTimeMillis() + AGAIN_MS;
      Thread.ofVirtual().name("ossphone-updates").start(() -> {
         State then = State.FAILED;
         try (dev.ossphone.web.Once http = new dev.ossphone.web.Once(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8L)))) {
            HttpRequest ask = HttpRequest.newBuilder(LIST).timeout(Duration.ofSeconds(12L)).header("Accept", "application/vnd.github+json").header("User-Agent", "OSS-Phone").build();
            HttpResponse<java.io.InputStream> r = http.send(ask, HttpResponse.BodyHandlers.ofInputStream());
            try (java.io.InputStream in = r.body()) {
               if (r.statusCode() == 200) {
                  String found = read(new String(in.readNBytes(MOST), java.nio.charset.StandardCharsets.UTF_8), version(), game());
                  newest = found;
                  then = found == null ? State.NEWEST : State.NEWER;
                  nextAt = System.currentTimeMillis() + EVERY_MS;
               }
            }
         } catch (java.io.IOException | RuntimeException e) {
            OssPhone.LOGGER.debug("OSS Phone: could not ask for updates", e);
         } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
         } finally {
            state = then;
         }
      });
   }

   /** The version in an answer if it is newer than {@code mine} and there is a file of it for this game; else null. */
   static String read(String answer, String mine, String game) {
      JsonObject o = JsonParser.parseString(answer).getAsJsonObject();
      String tag = o.get("tag_name").getAsString();
      if (compare(tag, mine) <= 0) {
         return null;
      }

      for (JsonElement a : o.getAsJsonArray("assets")) {
         if (a.getAsJsonObject().get("name").getAsString().endsWith("+mc" + game + ".jar")) {
            return tag.startsWith("v") ? tag.substring(1) : tag;
         }
      }

      return null;
   }

   /** Above 0 if {@code a} is the newer one; 0 also if one of them is no version. */
   static int compare(String a, String b) {
      Matcher x = VERSION.matcher(a.strip());
      Matcher y = VERSION.matcher(b.strip());
      if (!x.matches() || !y.matches()) {
         return 0;
      }

      for (int i = 1; i <= 3; i++) {
         int d = Integer.compare(number(x.group(i)), number(y.group(i)));
         if (d != 0) {
            return d;
         }
      }

      return 0;
   }

   private static int number(String s) {
      return s == null ? 0 : Integer.parseInt(s);
   }
}
