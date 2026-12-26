package dev.ossphone.gametest;

import dev.ossphone.OssPhone;
import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.os.Device;
import dev.ossphone.render.PhoneRenderer;
import dev.ossphone.translate.ChromeTranslator;
import dev.ossphone.translate.Language;
import dev.ossphone.translate.Translator;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/** The Translate app in the game. Translates for real if Thai is on this computer; it never loads a language. */
public final class TranslateTest extends PhoneTest {
   @Override
   public void runTest(ClientGameTestContext context) {
      this.ctx = context;
      context.getInput().resizeWindow(1280, 720);
      try {
         Path file = context.computeOnClient(mc -> Device.get().dataDir()).resolve("translate.json");
         Files.createDirectories(file.getParent());
         Files.writeString(file, "{\"from\":\"th\",\"to\":\"en\",\"past\":[]}");
      } catch (IOException e) {
         throw new UncheckedIOException(e);
      }

      try (TestSingleplayerContext world = context.worldBuilder().create()) {
         world.getClientWorld().waitForChunksRender();
         this.key(InputConstants.KEY_Y, 30);
         this.unlock();
         context.runOnClient(mc -> {
            PhoneRenderer.os().setInstalled("translate", true);
            PhoneRenderer.os().goHome();
         });
         context.waitTicks(30);
         this.shot("home");
         this.app("translate");
         this.shot("translate");
         this.tap(200.0F, 420.0F);
         context.getInput().typeChars("ช่วยเอาไม้มาให้หน่อย เดี๋ยวจะสร้างบ้าน");
         context.waitTicks(5);
         this.check("the keys write", context.computeOnClient(mc -> PhoneRenderer.state().held() && PhoneRenderer.os().wantsText()));
         if (ChromeTranslator.get().has(Language.THAI)) {
            int ticks = 0;
            while (ChromeTranslator.get().state().stage() != Translator.Stage.DONE && ticks++ < 400) {
               context.waitTicks(1);
            }

            Translator.State s = ChromeTranslator.get().state();
            OssPhone.LOGGER.info("[PHONETEST] translated after {} ticks: {} {}", ticks, s.stage(), s.result());
            this.check("translated", s.result().contains("house"));
         } else {
            context.waitTicks(20);
            this.check("no language is loaded unasked", ChromeTranslator.get().state().stage() == Translator.Stage.IDLE);
         }

         context.waitTicks(5);
         this.shot("translated");
         context.runOnClient(mc -> PhoneRenderer.os().goHome());
         context.waitTicks(20);
      }
   }
}
