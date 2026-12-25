package dev.ossphone.os;

import dev.ossphone.OssConfig;
import java.awt.image.BufferedImage;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The wallpaper of the home or the lock screen as themes and Undo know it: 0 to 2 are the painted ones, a negative number is a picture,
 * of which a copy is kept as "k" and the number.
 */
final class HomeWall {
   /** A picture that was set again got a new number in the settings: that and the one it had. */
   private final Map<Long, Long> again = new ConcurrentHashMap<>();
   private volatile Long coming;
   private final boolean lock;

   HomeWall(boolean lock) {
      this.lock = lock;
   }

   long now() {
      Long c = this.coming;
      if (c != null) {
         return c;
      }

      try {
         long key = OssConfig.get().wallpaperKey(this.lock);
         return this.again.getOrDefault(key, key);
      } catch (RuntimeException | LinkageError e) {
         return 0L;
      }
   }

   static String name(long wall) {
      return wall >= 0L ? "c" + Math.min(2L, wall) : "k" + -wall;
   }

   /** Before it is replaced, or when a theme remembers it. */
   void keep() {
      long wall = now();
      if (wall < 0L && this.coming == null) {
         HomePictures.keepWall(name(wall), OssConfig.get().customWallpaperFile(this.lock));
      }
   }

   void set(long wall) {
      if (wall == now()) {
         return;
      }

      if (wall >= 0L) {
         try {
            OssConfig.get().setWallpaper((int)wall, this.lock, !this.lock);
         } catch (RuntimeException | LinkageError e) {
            // It stays, then.
         }

         return;
      }

      if (!HomePictures.hasFile(name(wall))) {
         return;
      }

      this.coming = wall;
      Thread.ofVirtual().start(() -> {
         try {
            BufferedImage p = HomePictures.whole(name(wall));
            if (p != null) {
               OssConfig.get().setCustomWallpaper(p, this.lock, !this.lock);
               this.again.put(OssConfig.get().wallpaperKey(this.lock), wall);
            }
         } catch (Exception | LinkageError | OutOfMemoryError e) {
            dev.ossphone.OssPhone.LOGGER.warn("Could not set the wallpaper", e);
         } finally {
            this.coming = null;
         }
      });
   }
}
