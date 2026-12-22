package dev.ossphone.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.OssConfig;
import dev.ossphone.OssPhone;
import dev.ossphone.os.icons.AppIcons;
import dev.ossphone.render.PhoneRenderer;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/** Icons are made beside the game: it never stands still for them. */
public final class IconTest extends PhoneTest {
   @Override
   public void runTest(ClientGameTestContext context) {
      this.ctx = context;
      context.getInput().resizeWindow(1280, 720);
      try (TestSingleplayerContext w = context.worldBuilder().create()) {
         w.getClientWorld().waitForChunksRender();
         this.longest();
         context.getInput().pressKey(InputConstants.KEY_Y);
         this.smooth("the phone is taken out for the first time");
         this.shot("icons_lock");
         this.unlock();
         this.smooth("the home screen comes up");
         this.shot("icons_home");
         for (int pack : new int[]{1, 2, 0}) {
            context.runOnClient(mc -> OssConfig.get().setIconPack(pack));
            context.waitTicks(1);
            this.shot("icons_just_changed_" + pack);
            this.smooth("icons change to " + AppIcons.Pack.values()[pack].label);
            this.shot("icons_changed_" + pack);
         }

         this.app("settings");
         this.smooth("Settings opens");
         context.runOnClient(mc -> PhoneRenderer.os().goHome());
         context.waitTicks(10);
         this.key(InputConstants.KEY_Z, 1);
         this.smooth("the phone gets bigger");
         this.shot("icons_zoomed");
         this.key(InputConstants.KEY_Z, 20);
         this.key(InputConstants.KEY_Y, 10);
      }
   }

   private void smooth(String what) {
      long ms = this.longest();
      this.check(what + ": the game waits for the phone at most " + ms + " ms", ms < 150);
   }

   /** The longest the game's own thread had to wait for the phone, over a second and a half. */
   private long longest() {
      long worst = 0L;
      for (int i = 0; i < 30; i++) {
         worst = Math.max(worst, this.ctx.computeOnClient(mc -> {
            long t = System.nanoTime();
            PhoneRenderer.os().wantsText();
            return System.nanoTime() - t;
         }));
         this.ctx.waitTicks(1);
      }

      return worst / 1_000_000L;
   }
}
