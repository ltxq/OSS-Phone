package dev.ossphone.render;

import com.mojang.blaze3d.systems.RenderPass;
import org.joml.Matrix4f;

/**
 * Minecraft 1.21.11, first version: no GPU-kept phone body; PhoneRenderer draws the body per frame instead
 * (slower, same look). The 26.x version is src/main/java/dev/ossphone/render/PhoneMesh.java.
 */
final class PhoneMesh {
   void request(Matrix4f modelView, boolean all, PhoneModel model, int frame, int back, int light) {
   }

   boolean pending() {
      return false;
   }

   boolean usable() {
      return false;
   }

   void draw(RenderPass pass) {
   }
}
