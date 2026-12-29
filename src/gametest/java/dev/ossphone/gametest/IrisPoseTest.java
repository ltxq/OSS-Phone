package dev.ossphone.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.render.PhoneRenderer;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;

/** Pictures of the phone turned over, close, in the selfie view and seen from outside, with each of PACKS (see IrisTest). */
public final class IrisPoseTest extends IrisTest {
   private void picture(String pack, String what) {
      this.ctx.takeScreenshot("pose_" + pack + "_" + what);
   }

   @Override
   public void runTest(ClientGameTestContext context) {
      this.ctx = context;
      context.getInput().resizeWindow(1280, 720);
      try (TestSingleplayerContext world = context.worldBuilder().create()) {
         world.getConnection().waitForChunksRender();
         world.getServer().runCommand("time set noon");
         world.getServer().runCommand("gamemode creative @a");
         world.getServer().runCommand("item replace entity @a weapon.mainhand with minecraft:diamond_sword");
         this.key(InputConstants.KEY_Y, 40);
         this.unlock();
         for (String pack : ("off," + System.getenv("PACKS")).split(",")) {
            String n = pack.replaceAll("[^A-Za-z]", "");
            n = n.substring(0, Math.min(14, n.length()));
            this.pack(pack.equals("off") ? null : pack);
            this.look(20.0F, 5.0F);
            this.key(InputConstants.KEY_J, 10);
            context.runOnClient(mc -> PhoneRenderer.turnOver());
            context.waitTicks(4);
            this.picture(n, "1over");
            context.waitTicks(20);
            this.picture(n, "2back");
            context.runOnClient(mc -> PhoneRenderer.turnOver());
            context.waitTicks(20);
            context.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
            context.waitTicks(10);
            this.picture(n, "3front");
            context.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
            context.waitTicks(2);
            this.key(InputConstants.KEY_J, 10);
            this.app("camera");
            this.key(InputConstants.KEY_Z, 30);
            this.picture(n, "4near");
            this.tap(PhoneOS.W - 80.0F, 960.0F);
            context.waitTicks(50);
            this.picture(n, "5selfie");
            this.look(75.0F, 30.0F);
            this.picture(n, "6selfieturned");
            this.tap(PhoneOS.W - 80.0F, 960.0F);
            context.waitTicks(40);
            this.key(InputConstants.KEY_Z, 30);
            this.picture(n, "7after");
            context.runOnClient(mc -> PhoneRenderer.os().goHome());
            context.waitTicks(20);
         }
      }
   }
}
