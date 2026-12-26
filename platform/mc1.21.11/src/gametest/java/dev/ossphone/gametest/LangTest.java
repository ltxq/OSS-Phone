package dev.ossphone.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.OssConfig;
import dev.ossphone.os.Lang;
import dev.ossphone.render.PhoneRenderer;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/** The language of the menus: the one of the game, or the one chosen in Settings. */
public final class LangTest extends PhoneTest {
   @Override
   public void runTest(ClientGameTestContext context) {
      this.ctx = context;
      context.getInput().resizeWindow(1280, 720);
      try (TestSingleplayerContext w = context.worldBuilder().create()) {
         w.getClientWorld().waitForChunksRender();
         String before = context.computeOnClient(mc -> mc.options.languageCode);
         context.runOnClient(mc -> OssConfig.get().setLanguage(""));
         this.key(InputConstants.KEY_Y, 40);
         this.unlock();
         this.is("en");
         context.runOnClient(mc -> mc.options.languageCode = "ru_ru");
         this.is("ru");
         context.waitTicks(40);
         this.shot("lang_home_ru");
         context.runOnClient(mc -> mc.options.languageCode = "zh_cn");
         this.is("en");
         context.runOnClient(mc -> mc.options.languageCode = before);
         this.key(InputConstants.KEY_Z, 30);
         this.app("settings");
         this.shot("lang_settings");
         this.tap(240.0F, 800.0F);
         context.waitTicks(10);
         this.shot("lang_page");
         this.tap(240.0F, 300.0F);
         this.is("th");
         this.check("and it is remembered", OssConfig.get().language().equals("th"));
         context.waitTicks(20);
         this.shot("lang_page_th");
         context.runOnClient(mc -> PhoneRenderer.os().goHome());
         context.waitTicks(60);
         this.shot("lang_home_th");
         for (String app : new String[]{"rush", "sports", "pool", "chess"}) {
            this.app(app);
            context.waitTicks(60);
            this.shot("lang_" + app + "_th");
            context.runOnClient(mc -> PhoneRenderer.os().goHome());
            context.waitTicks(20);
         }

         context.runOnClient(mc -> OssConfig.get().setLanguage(""));
         this.is("en");
      }
   }

   private void is(String code) {
      this.ctx.waitTicks(3);
      this.check("the menus are in " + code, Lang.code().equals(code));
   }
}
