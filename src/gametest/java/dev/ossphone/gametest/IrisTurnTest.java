package dev.ossphone.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.render.PhoneRenderer;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/** Pictures of the phone sideways and while the view turns, with each of PACKS (see IrisTest). */
public final class IrisTurnTest extends IrisTest {
   @Override
   public void runTest(ClientGameTestContext context) {
      this.ctx = context;
      context.getInput().resizeWindow(1280, 720);
      try (TestSingleplayerContext world = context.worldBuilder().create()) {
         world.getConnection().waitForChunksRender();
         world.getServer().runCommand("time set noon");
         world.getServer().runCommand("gamemode creative @a");
         this.key(InputConstants.KEY_Y, 40);
         this.unlock();
         this.app("camera");
         for (String pack : ("off," + System.getenv("PACKS")).split(",")) {
            String n = pack.replaceAll("[^A-Za-z]", "");
            n = n.substring(0, Math.min(14, n.length()));
            this.pack(pack.equals("off") ? null : pack);
            this.look(20.0F, 5.0F);
            this.context(n, "1up");
            context.runOnClient(mc -> PhoneRenderer.os().setLandscape(true));
            context.waitTicks(4);
            this.context(n, "2turning");
            context.waitTicks(30);
            this.context(n, "3side");
            this.key(InputConstants.KEY_J, 10);
            this.look(140.0F, 60.0F);
            this.context(n, "4down");
            for (int i = 0; i < 4; i++) {
               int by = i;
               context.runOnClient(mc -> mc.player.setYRot(140.0F + 25.0F * by));
               context.waitTicks(1);
            }
            this.context(n, "5moving");
            this.look(20.0F, -50.0F);
            this.context(n, "6sky");
            context.runOnClient(mc -> PhoneRenderer.os().setLandscape(false));
            this.look(20.0F, 5.0F);
            context.waitTicks(20);
            this.context(n, "7back");
            this.key(InputConstants.KEY_J, 10);
         }
      }
   }

   private void context(String pack, String what) {
      this.ctx.takeScreenshot("turn_" + pack + "_" + what);
   }
}
