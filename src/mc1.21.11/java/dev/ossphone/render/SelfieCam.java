package dev.ossphone.render;

import java.awt.image.BufferedImage;
import net.minecraft.client.Minecraft;

/**
 * Minecraft 1.21.11, first version: no offscreen front camera. Video calls then send the game view instead
 * (see Comms). The 26.x version is src/main/java/dev/ossphone/render/SelfieCam.java.
 */
public final class SelfieCam {
   public static final int W = 270;
   public static final int H = 480;

   private SelfieCam() {
   }

   public static void request() {
   }

   public static BufferedImage latest() {
      return null;
   }

   public static void renderFrame(Minecraft mc) {
   }
}
