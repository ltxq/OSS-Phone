package dev.ossphone.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.OssConfig;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.render.PhoneRenderer;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import org.joml.Vector2f;

/** The zoomed phone, upright and sideways: how much of the window it covers, and that a tap still lands where it looks. */
public final class ZoomTest extends PhoneTest {
   @Override
   public void runTest(ClientGameTestContext context) {
      this.ctx = context;
      context.getInput().resizeWindow(1280, 720);
      try (TestSingleplayerContext world = context.worldBuilder().create()) {
         world.getClientWorld().waitForChunksRender();
         world.getServer().runCommand("time set noon");
         this.look(20.0F, 5.0F);
         this.key(InputConstants.KEY_Y, 40);
         context.runOnClient(mc -> PhoneRenderer.os().goHome());
         this.unlock();
         this.key(InputConstants.KEY_Z, 30);
         this.edges("upright", 0.78F, 0.86F);
         this.shot("zoom_upright");
         context.runOnClient(mc -> PhoneRenderer.os().setInstalled("sports", true));
         this.app("sports");
         context.waitTicks(60);
         context.runOnClient(mc -> PhoneRenderer.os().setLandscape(true));
         context.waitTicks(40);
         this.edges("sideways", 0.94F, 0.98F);
         this.shot("zoom_sideways");
         context.runOnClient(mc -> OssConfig.get().setCover(true, 1.0F, false));
         context.waitTicks(10);
         this.edges("sideways, all of it", 0.99F, 1.01F);
         this.shot("zoom_sideways_full");
         context.runOnClient(mc -> OssConfig.get().setCover(true, null, false));
         this.key(InputConstants.KEY_Z, 30);
         this.shot("sideways_in_hand");
      }
   }

   private void edges(String name, float least, float most) {
      Vector2f a = this.window(0.0F, 0.0F);
      Vector2f b = this.window(PhoneOS.W, PhoneOS.H);
      float across = Math.abs(a.x - b.x) / 1280.0F;
      float up = Math.abs(a.y - b.y) / 720.0F;
      float c = Math.max(across, up);
      this.check(name + " covers " + Math.round(across * 100) + "% x " + Math.round(up * 100) + "%", c >= least && c <= most);
   }
}
