package dev.ossphone.youtube;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import me.friwi.jcefmaven.CefAppBuilder;
import org.cef.CefApp;
import org.cef.browser.MemoryBrowser;

/**
 * The player process of MeTube: an embeddable Chromium (JCEF) that draws one page into memory. It is a process of its
 * own, started by EmbedFiles, so that it can not get in the way of the game's window. It ends when its input ends,
 * that is, when the game closes it or is gone.
 *
 * <p>Arguments: the folder with Chromium, then either nothing (unpack it and end) or the page's address and the address
 * that gets the pictures.
 */
public final class EmbedMain {
   private static final int WIDTH = 910;
   private static final int HEIGHT = 512;
   private static final int FPS = 30;

   private EmbedMain() {
   }

   public static void main(String[] args) throws Exception {
      Path dir = Path.of(args[0]);
      CefAppBuilder builder = new CefAppBuilder();
      builder.setInstallDir(dir.resolve("chromium").toFile());
      if (args.length == 1) {
         builder.install();
         Runtime.getRuntime().halt(0);
      }

      // Each run has its own folder: two games at once can not share one.
      sweep(dir);
      File run = dir.resolve("run-" + ProcessHandle.current().pid()).toFile();
      builder.getCefSettings().windowless_rendering_enabled = true;
      builder.getCefSettings().root_cache_path = run.getAbsolutePath();
      // The keychain switches keep macOS and Linux from asking for a password; nothing secret is kept here.
      builder.addJcefArgs("--autoplay-policy=no-user-gesture-required", "--use-mock-keychain", "--password-store=basic");
      CefApp app = builder.build();
      MemoryBrowser browser = new MemoryBrowser(app.createClient(), args[1], WIDTH, HEIGHT, FPS, new PictureSender(args[2])::offer);
      browser.createImmediately();

      while (System.in.read() >= 0) {
         // Nothing is sent; only the end matters.
      }

      app.dispose();
      Thread.sleep(700L);
      delete(run.toPath());
      Runtime.getRuntime().halt(0);
   }

   private static void sweep(Path dir) throws IOException {
      try (Stream<Path> files = Files.list(dir)) {
         for (Path p : (List<Path>)files.toList()) {
            String name = p.getFileName().toString();
            if (name.matches("run-\\d{1,18}") && ProcessHandle.of(Long.parseLong(name.substring(4))).isEmpty()) {
               delete(p);
            }
         }
      }
   }

   private static void delete(Path root) {
      try (Stream<Path> files = Files.walk(root)) {
         files.sorted(Comparator.reverseOrder()).map(Path::toFile).forEach(File::delete);
      } catch (IOException e) {
         // The next run tries again.
      }
   }
}
