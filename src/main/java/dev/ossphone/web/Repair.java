package dev.ossphone.web;

import dev.ossphone.OssPhone;
import dev.ossphone.music.MusicPlayer;
import dev.ossphone.tiktok.TikTokApp;
import dev.ossphone.tiktok.web.WebEngine;
import dev.ossphone.tiktok.web.WebEngineOptions;
import dev.ossphone.youtube.MeTube;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * For when an app that runs in a hidden browser no longer works: closes those browsers and removes all they kept, so that
 * each starts as on the first day. Calls and the keys that friends know this phone by are not touched.
 */
public final class Repair {
   public enum State { IDLE, WORKING, DONE, IN_USE }

   private static final List<String> FOLDERS = List.of("TikTok", "MeTube", "MeTubePlayer", "MeTubeSystem", "Music", "Translate", "Translate-2", "Browser");
   /** The browser that was downloaded is no part of the trouble and takes long to get; the lock belongs to whoever runs. */
   private static final List<String> KEPT = List.of("browser", "engine.lock");
   private static final String OLD = ".old-";
   private static volatile State state = State.IDLE;

   private Repair() {
   }

   public static State state() {
      return state;
   }

   /** The page was left: the next time it asks anew. */
   public static void seen() {
      if (state != State.WORKING) {
         state = State.IDLE;
      }
   }

   public static synchronized void start() {
      if (state == State.WORKING) {
         return;
      }

      state = State.WORKING;
      Thread.ofPlatform().daemon(true).name("ossphone-repair").start(() -> {
         boolean all = false;
         try {
            close(TikTokApp.get()::shutdown);
            close(MeTube.get()::shutdown);
            close(MusicPlayer.get()::close);
            close(dev.ossphone.translate.ChromeTranslator::restart);
            close(PageKeeper::closeAll);
            Path base = WebEngineOptions.defaultDataDir().resolveSibling("OssPhone");
            all = true;
            for (String f : FOLDERS) {
               all &= empty(base.resolve(f), 16);
            }
         } catch (InterruptedException | RuntimeException e) {
            all = false;
            OssPhone.LOGGER.warn("OSS Phone: could not repair the apps", e);
         } finally {
            state = all ? State.DONE : State.IN_USE;
         }
      });
   }

   private static void close(Runnable what) {
      try {
         what.run();
      } catch (RuntimeException e) {
         OssPhone.LOGGER.warn("OSS Phone: a browser did not close", e);
      }
   }

   /** @param tries a browser needs a moment to let go of its files; so often, half a second apart */
   static boolean empty(Path dir, int tries) throws InterruptedException {
      if (!Files.isDirectory(dir)) {
         return true;
      }

      if (Files.exists(dir.resolve("engine.lock")) && !WebEngine.endLeftovers(dir)) {
         // Another game on this computer works with it.
         return false;
      }

      for (int i = 0; ; i++) {
         if (once(dir)) {
            return true;
         }

         if (i + 1 >= tries) {
            return false;
         }

         Thread.sleep(500L);
      }
   }

   private static boolean once(Path dir) {
      List<Path> children;
      try (Stream<Path> all = Files.list(dir)) {
         children = all.toList();
      } catch (IOException e) {
         return false;
      }

      boolean done = true;
      for (Path p : children) {
         String name = p.getFileName().toString();
         if (KEPT.contains(name)) {
            continue;
         }

         try {
            // Out of the way in one go: what is still in use stays whole, and is not half removed.
            Path old = name.startsWith(OLD) ? p : Files.move(p, dir.resolve(OLD + System.nanoTime() + "-" + name));
            try (Stream<Path> all = Files.walk(old)) {
               for (Path f : all.sorted(Comparator.reverseOrder()).toList()) {
                  Files.deleteIfExists(f);
               }
            }
         } catch (IOException | java.io.UncheckedIOException e) {
            done = false;
         }
      }

      return done;
   }
}
