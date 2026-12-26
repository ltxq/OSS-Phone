package dev.ossphone.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.ossphone.camera.Beat;
import dev.ossphone.camera.Lens;
import dev.ossphone.camera.Shot;
import dev.ossphone.comms.VideoQuality;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import net.minecraft.client.Minecraft;

/** When the front camera of a call takes its next picture, and what becomes of it. */
final class SelfieShots {
   /** Cleared to this colour, then keyed out: the copy back from the graphics card comes without transparency. */
   static final int KEY_RGB = 0xFF00FF;
   /** A picture takes some frames to come back; the next one does not wait for it. */
   private static final int MOST = 4;
   private static final Beat BEAT = new Beat();
   private static volatile boolean wanted;
   /** Counts what is on its way; render thread, as the graphics card's answers are. */
   private static int under;
   private static long asked;
   private static Shot newest;

   private SelfieShots() {
   }

   static void want() {
      wanted = true;
   }

   static synchronized Shot newest() {
      return newest;
   }

   private static synchronized void done(Shot s) {
      if (newest == null || s.at() > newest.at()) {
         newest = s;
      }
   }

   /** Render thread, each frame: the time of the picture to be drawn now, or -1. */
   static long due(Minecraft mc) {
      if (!wanted || mc.player == null || mc.level == null) {
         return -1L;
      }

      wanted = false;
      long now = System.nanoTime();
      if (under > 0 && now - asked > 1_500_000_000L) {
         // They never came back (should not happen).
         under = 0;
      }

      long at = BEAT.due(now, VideoQuality.now().fps);
      return under >= MOST ? -1L : at;
   }

   /** Render thread: brings back what was drawn. */
   static void take(RenderTarget from, long at) {
      under++;
      asked = System.nanoTime();
      Lens.pixels(from, () -> under = Math.max(0, under - 1), (rgb, w, h) -> {
         BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
         int[] to = ((DataBufferInt)img.getRaster().getDataBuffer()).getData();
         for (int i = 0; i < to.length; i++) {
            int v = rgb[i];
            to[i] = v == KEY_RGB ? 0 : 0xFF000000 | v;
         }

         dev.ossphone.camera.Spare.back(rgb);

         done(new Shot(img, at));
      });
   }
}
