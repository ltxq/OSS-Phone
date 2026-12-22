package dev.ossphone.youtube;

import dev.ossphone.web.HelperProcess;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The embeddable Chromium (JCEF, from Maven Central) that plays full videos. It is not part of the mod: it is fetched
 * once, when the player agrees, and goes on where it stopped when the connection breaks. Every file must have the
 * hash written here.
 */
final class EmbedFiles {
   private record Item(String path, String sha1, long size) {
      String name() {
         return this.path.substring(this.path.lastIndexOf('/') + 1);
      }
   }

   private static final Logger LOGGER = LoggerFactory.getLogger("ossphone-metube");
   private static final String CENTRAL = "https://repo1.maven.org/maven2/";
   private static final String VERSION = "152.0.6";
   private static final String BUILD = "jcef-17e805a+cef-152.0.6+g708dc14+chromium-152.0.7977.83";
   private static final List<Item> JARS = List.of(
      new Item("me/friwi/jcefmaven/152.0.6/jcefmaven-152.0.6.jar", "a166b9008da3252b9d77a88fce2cc7c877b37e5e", 30936L),
      new Item("me/friwi/jcef-api/" + BUILD + "/jcef-api-" + BUILD + ".jar", "bc5eb41a96043102202a64852cb50fdfddc97f55", 223438L),
      new Item("org/apache/commons/commons-compress/1.28.0/commons-compress-1.28.0.jar", "e482f2c7a88dac3c497e96aa420b6a769f59c8d7", 1117221L),
      new Item("commons-io/commons-io/2.20.0/commons-io-2.20.0.jar", "36f3474daec2849c149e877614e7f979b2082cd2", 563971L),
      new Item("org/apache/commons/commons-lang3/3.18.0/commons-lang3-3.18.0.jar", "fb14946f0e39748a6571de0635acbe44e7885491", 702952L),
      new Item("commons-codec/commons-codec/1.19.0/commons-codec-1.19.0.jar", "8c0dbe3ae883fceda9b50a6c76e745e548073388", 374716L),
      new Item("com/google/code/gson/gson/2.11.0/gson-2.11.0.jar", "527175ca6d81050b53bdd4c457a6d6e017626b0e", 298435L)
   );

   private final Path dir;
   private final Item natives = natives();
   private Thread worker;
   private volatile long done;
   private volatile boolean unpacking;
   private volatile boolean failed;

   EmbedFiles(Path parent) {
      this.dir = parent.resolve(VERSION);
   }

   private static Item natives() {
      String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
      String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
      boolean arm = arch.equals("aarch64") || arch.equals("arm64");
      if (!arm && !arch.equals("amd64") && !arch.equals("x86_64")) {
         return null;
      } else if (os.startsWith("windows")) {
         return arm ? natives("windows-arm64", "9883241e2f62d58bc42aa341d02c871156c4aee3", 168690639L)
            : natives("windows-amd64", "155379d5d8397d4faca5c19dbaae73253f941640", 171200308L);
      } else if (os.startsWith("mac")) {
         return arm ? natives("macosx-arm64", "14761b45bfccaf63266ddeb866dd3a5c8546a817", 142331980L)
            : natives("macosx-amd64", "a23bfa28db884911863512ce4eef4bbc42f30c9d", 153880493L);
      } else if (os.startsWith("linux")) {
         return arm ? natives("linux-arm64", "325fabed7096d2e305194c6871dc6623a6ccf630", 167953639L)
            : natives("linux-amd64", "3411d93947d14bf18be08ce7b0c5f90b007d06ed", 152141475L);
      } else {
         return null;
      }
   }

   private static Item natives(String platform, String sha1, long size) {
      String a = "jcef-natives-" + platform;
      return new Item("me/friwi/" + a + "/" + BUILD + "/" + a + "-" + BUILD + ".jar", sha1, size);
   }

   /** False where there is no Chromium for this computer. */
   boolean supported() {
      return this.natives != null;
   }

   boolean installed() {
      return Files.isRegularFile(this.dir.resolve("ready"));
   }

   synchronized boolean busy() {
      return this.worker != null;
   }

   boolean failed() {
      return this.failed;
   }

   boolean unpacking() {
      return this.unpacking;
   }

   long size() {
      long all = this.natives == null ? 0L : this.natives.size;
      for (Item i : JARS) {
         all += i.size;
      }

      return all;
   }

   float progress() {
      return Math.min(1.0F, (float)this.done / Math.max(1L, this.size()));
   }

   /** Fetches and unpacks everything in the background, then calls {@code then} if that worked. */
   synchronized void install(Runnable then) {
      if (this.worker != null || !this.supported()) {
         return;
      }

      this.failed = false;
      this.done = 0L;
      this.worker = Thread.ofPlatform().daemon(true).name("ossphone-metube-download").start(() -> {
         boolean ok = false;
         try {
            this.fetchAll();
            ok = true;
         } catch (IOException | GeneralSecurityException | RuntimeException e) {
            LOGGER.warn("Could not get the MeTube player", e);
         } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
         }

         synchronized (this) {
            this.unpacking = false;
            this.failed = !ok;
            this.worker = null;
         }

         if (ok) {
            then.run();
         }
      });
   }

   private void fetchAll() throws IOException, GeneralSecurityException, InterruptedException {
      Files.createDirectories(this.dir);
      List<Item> all = new ArrayList<>(JARS);
      all.add(this.natives);
      long before = 0L;
      for (Item i : all) {
         this.fetch(i, before);
         before += i.size;
      }

      this.unpacking = true;
      Path big = this.dir.resolve(this.natives.name());
      Process p = this.process(List.of(big), List.of(), "unpack.log").start();
      p.getOutputStream().close();
      if (!p.waitFor(10L, TimeUnit.MINUTES)) {
         p.destroyForcibly();
         throw new IOException("unpacking took too long");
      } else if (p.exitValue() != 0) {
         throw new IOException("unpacking failed, see " + this.dir.resolve("unpack.log"));
      }

      Files.writeString(this.dir.resolve("ready"), BUILD);
      Files.deleteIfExists(big);
   }

   private void fetch(Item item, long before) throws IOException, GeneralSecurityException, InterruptedException {
      Path target = this.dir.resolve(item.name());
      if (Files.isRegularFile(target) && sha1(target).equals(item.sha1)) {
         this.done = before + item.size;
         return;
      }

      Path part = this.dir.resolve(item.name() + ".part");
      IOException last = null;
      // A slow or broken connection goes on from where it was.
      for (int attempt = 0; attempt < 6; attempt++) {
         if (attempt > 0) {
            Thread.sleep(2000L * attempt);
         }

         try {
            this.download(item, part, before);
            if (sha1(part).equals(item.sha1)) {
               Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
               return;
            }

            Files.delete(part);
            last = new IOException("wrong hash for " + item.name());
         } catch (IOException e) {
            last = e;
         }
      }

      throw last;
   }

   private void download(Item item, Path part, long before) throws IOException {
      long have = Files.isRegularFile(part) ? Files.size(part) : 0L;
      if (have > item.size) {
         Files.delete(part);
         have = 0L;
      } else if (have == item.size) {
         return;
      }

      HttpURLConnection c = (HttpURLConnection)URI.create(CENTRAL + item.path.replace("+", "%2B")).toURL().openConnection();
      c.setConnectTimeout(20000);
      c.setReadTimeout(30000);
      c.setRequestProperty("User-Agent", "ossphone");
      if (have > 0L) {
         c.setRequestProperty("Range", "bytes=" + have + "-");
      }

      try {
         int code = c.getResponseCode();
         if (code != 200 && code != 206) {
            throw new IOException("HTTP " + code + " for " + item.name());
         }

         long at = code == 206 ? have : 0L;
         try (InputStream in = c.getInputStream();
              OutputStream out = Files.newOutputStream(part, StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                 code == 206 ? StandardOpenOption.APPEND : StandardOpenOption.TRUNCATE_EXISTING)) {
            byte[] buffer = new byte[65536];
            int n;
            while ((n = in.read(buffer)) >= 0) {
               at += n;
               if (at > item.size) {
                  throw new IOException("too much data for " + item.name());
               }

               out.write(buffer, 0, n);
               this.done = before + at;
            }
         }

         if (at < item.size) {
            throw new IOException("connection ended early for " + item.name());
         }
      } finally {
         c.disconnect();
      }
   }

   private static String sha1(Path file) throws IOException, GeneralSecurityException {
      MessageDigest md = MessageDigest.getInstance("SHA-1");
      try (InputStream in = Files.newInputStream(file)) {
         byte[] buffer = new byte[65536];
         int n;
         while ((n = in.read(buffer)) >= 0) {
            md.update(buffer, 0, n);
         }
      }

      return HexFormat.of().formatHex(md.digest());
   }

   /** Starts the player process on a page; its pictures go to {@code frames}. It ends when its input is closed. */
   Process open(String page, String frames) throws IOException {
      return this.process(List.of(), List.of(page, frames), "player.log").start();
   }

   private ProcessBuilder process(List<Path> moreJars, List<String> args, String log) throws IOException {
      List<String> options = new ArrayList<>(List.of("-Xmx256m"));
      if (HelperProcess.MAC) {
         // No icon in the Dock; and JCEF needs these parts of AWT.
         options.add("-Dapple.awt.UIElement=true");
         for (String p : List.of("sun.awt", "sun.lwawt", "sun.lwawt.macosx")) {
            options.add("--add-exports=java.desktop/" + p + "=ALL-UNNAMED");
            options.add("--add-opens=java.desktop/" + p + "=ALL-UNNAMED");
         }
      }

      List<Path> jars = new ArrayList<>();
      JARS.forEach(i -> jars.add(this.dir.resolve(i.name())));
      jars.addAll(moreJars);
      List<String> all = new ArrayList<>(List.of(this.dir.toString()));
      all.addAll(args);
      return HelperProcess.prepare(EmbedMain.class, options, jars, all, this.dir.resolve(log));
   }
}
