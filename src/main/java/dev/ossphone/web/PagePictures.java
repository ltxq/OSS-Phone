package dev.ossphone.web;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.ossphone.air.AirInbox;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BiConsumer;
import javax.imageio.ImageIO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** What lies under a finger that is held on a page, and how a picture there gets to the phone's photos (phone.js). */
public final class PagePictures {
   static final int MOST_BYTES = 30_000_000;
   /** So much is given back to the page, to turn it into a kind that the phone can read. */
   private static final int MOST_TURNED = 12_000_000;
   private static final String ACCEPT = "image/png,image/jpeg,image/webp;q=0.8,image/*;q=0.5";
   private static final Logger LOGGER = LoggerFactory.getLogger("ossphone-web");
   private static final SecureRandom RANDOM = new SecureRandom();

   /** The addresses of a picture and a link there; empty if there is none. A picture made by the page itself has "page:". */
   public record Held(String picture, String link) {
   }

   private final Map<String, CompletableFuture<String>> waiting = new ConcurrentHashMap<>();
   private final BiConsumer<String, String> say;
   private volatile String asked = "";
   private volatile Held held;
   private volatile boolean saving;
   private volatile long askedAt;

   PagePictures(BiConsumer<String, String> say) {
      this.say = say;
   }

   private static String ticket() {
      return Long.toHexString(RANDOM.nextLong());
   }

   /** Asks the page what is there (CSS pixels); see {@link #take}. */
   public void ask(PhonePage page, double x, double y) {
      this.held = null;
      this.asked = ticket();
      this.askedAt = System.nanoTime();
      page.js("window.__phoneHold&&__phoneHold(" + x + "," + y + ",\"" + this.asked + "\")");
   }

   /** The answer is not wanted any more. */
   public void forget() {
      this.asked = "";
      this.held = null;
   }

   /** An answer may still come. */
   public boolean asking() {
      return !this.asked.isEmpty() && System.nanoTime() - this.askedAt < 2_000_000_000L;
   }

   /** The answer, once; null as long as there is none. */
   public Held take() {
      Held h = this.held;
      if (h != null) {
         this.forget();
      }

      return h;
   }

   /** A script of the page can send these too, so only what was asked for counts. */
   void onMessage(JsonObject o) {
      String t = HostIn.text(o, "t");
      if (t.isEmpty()) {
         return;
      }

      if (HostIn.text(o, "k").equals("held")) {
         if (t.equals(this.asked)) {
            String picture = HostIn.text(o, "img");
            String link = HostIn.text(o, "link");
            this.held = new Held(picture.equals("page:") || WebFetch.can(picture) ? picture : "", WebFetch.can(link) ? link : "");
         }
      } else {
         CompletableFuture<String> f = this.waiting.remove(t);
         if (f != null) {
            f.complete(HostIn.text(o, "data"));
         }
      }
   }

   /** Any thread; tells the player how it went. */
   public void save(PhonePage page, String picture) {
      if (this.saving) {
         return;
      }

      this.saving = true;
      String at = page.url();
      String title = PhoneBrowser.hostOf(at);
      Thread.ofPlatform().daemon(true).name("ossphone-picture").start(() -> {
         try {
            boolean ok = this.keep(this.get(page, picture, at), page);
            this.say.accept(title, ok ? "Saved in Photos." : "This picture can't be saved.");
         } catch (IOException | InterruptedException | RuntimeException | OutOfMemoryError e) {
            LOGGER.debug("Could not save a picture", e);
            this.say.accept(title, "This picture can't be saved.");
         } finally {
            this.saving = false;
         }
      });
   }

   private byte[] get(PhonePage page, String picture, String at) throws IOException, InterruptedException {
      boolean made = picture.equals("page:");
      // The page itself may have it already, and may see what needs signing in.
      byte[] data = this.fromPage(page, "__phonePicture", made ? "\"\"" : new JsonPrimitive(picture).toString());
      if (data.length == 0 && !made) {
         data = WebFetch.all(picture, at, PhonePage.agent(), ACCEPT, MOST_BYTES);
      }

      return data;
   }

   private byte[] fromPage(PhonePage page, String function, String more) throws InterruptedException {
      String t = ticket();
      CompletableFuture<String> f = new CompletableFuture<>();
      this.waiting.put(t, f);
      page.js("if(window." + function + ")" + function + "(\"" + t + "\"," + more + ")");
      try {
         String s = f.get(12L, TimeUnit.SECONDS);
         return s.length() > MOST_BYTES * 2L ? new byte[0] : Base64.getDecoder().decode(s);
      } catch (TimeoutException | ExecutionException | IllegalArgumentException e) {
         return new byte[0];
      } finally {
         this.waiting.remove(t);
      }
   }

   private boolean keep(byte[] data, PhonePage page) throws IOException, InterruptedException {
      if (data.length == 0 || data.length > MOST_BYTES) {
         return false;
      } else if (AirInbox.savePhoto(data, "web_") != null) {
         return true;
      }

      String kind = kind(data);
      if (kind.equals("image/gif") || kind.equals("image/bmp")) {
         BufferedImage image = ImageIO.read(new ByteArrayInputStream(data));
         ByteArrayOutputStream png = new ByteArrayOutputStream();
         return image != null && ImageIO.write(image, "png", png) && AirInbox.savePhoto(png.toByteArray(), "web_") != null;
      } else if (!kind.isEmpty() && data.length <= MOST_TURNED) {
         // Java can't read these, but the page can.
         byte[] png = this.fromPage(page, "__phoneTurn", "\"" + Base64.getEncoder().encodeToString(data) + "\",\"" + kind + "\"");
         return png.length > 0 && AirInbox.savePhoto(png, "web_") != null;
      }

      return false;
   }

   private static boolean has(byte[] d, int at, String s) {
      for (int i = 0; i < s.length(); i++) {
         if (at + i >= d.length || d[at + i] != (byte)s.charAt(i)) {
            return false;
         }
      }

      return true;
   }

   /** By its first bytes: servers often say something else. Empty if it is no picture the phone or the page knows. */
   static String kind(byte[] d) {
      if (has(d, 0, "GIF8")) {
         return "image/gif";
      } else if (has(d, 0, "BM")) {
         return "image/bmp";
      } else if (has(d, 0, "RIFF") && has(d, 8, "WEBP")) {
         return "image/webp";
      } else {
         return has(d, 4, "ftypavif") || has(d, 4, "ftypavis") ? "image/avif" : "";
      }
   }
}
