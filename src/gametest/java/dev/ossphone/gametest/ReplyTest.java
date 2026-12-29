package dev.ossphone.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.OssConfig;
import dev.ossphone.OssPhone;
import dev.ossphone.comms.Comms;
import dev.ossphone.comms.CommsStore;
import dev.ossphone.comms.LocalHttp;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.render.PhoneRenderer;
import dev.ossphone.tiktok.web.WebEngine;
import dev.ossphone.tiktok.web.WebPage;
import dev.ossphone.ui.PhoneUiScreen;
import dev.ossphone.ui.ReplyScreen;
import java.lang.reflect.Field;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.KeyMapping;

/** Answering a message where it shows: in the card on the game's screen, and in the banner on the phone. */
public final class ReplyTest extends CallTest {
   @Override
   public void runTest(ClientGameTestContext context) {
      this.ctx = context;
      context.getInput().resizeWindow(1280, 720);
      try (TestSingleplayerContext world = context.worldBuilder().create()) {
         world.getConnection().waitForChunksRender();
         world.getServer().runCommand("time set noon");
         this.look(20.0F, 5.0F);
         this.key(InputConstants.KEY_Y, 40);
         context.runOnClient(mc -> PhoneRenderer.os().goHome());
         this.unlock();
         this.key(InputConstants.KEY_Y, 30);
         dev.ossphone.comms.Comms.get().wake();
         this.check("the phone is online", this.wait(400, () -> Comms.get().net() == Comms.Net.ONLINE));
         this.replies();
         context.runOnClient(mc -> OssConfig.get().setAlerts(0));
      }
   }

   private boolean mine(String text) {
      return this.ctx.computeOnClient(mc -> Comms.get().store().messages(this.other).stream().anyMatch(m -> m.mine && text.equals(m.text)));
   }

   private void write(String text) {
      this.ctx.getInput().typeChars(text);
      this.ctx.waitTicks(4);
   }

   private void replies() {
      this.ctx.runOnClient(mc -> {
         WebEngine engine = (WebEngine)field(Comms.class, Comms.get(), "engine");
         LocalHttp http = (LocalHttp)field(Comms.class, Comms.get(), "http");
         UUID me = (UUID)field(Comms.class, Comms.get(), "me");
         // Nobody else gets through.
         Comms.get().store().ensure(this.other, "Alex");
         this.tester = engine.createPage(new WebPage.Options("tester", 700, 900, 1.0, WebPage.Format.JPEG, 10, "", http.url("tester.html")));
         this.tester.setFrameRate(1);
         this.tester.eval("window.__dsSend=undefined;setTimeout(()=>{$('me').value='" + this.other + "';$('them').value='" + me + "';$('name').value='Alex';$('tone').checked=true;$('start').click();},1500)");
      });
      this.check("the second player is online", this.wait(400, () -> this.js("$('status').textContent").startsWith("online")));
      this.js("$('connect').click()");
      boolean linked = this.wait(300, () -> this.js("$('log').textContent").contains("VERIFIED"));
      this.check("they are linked", linked);
      if (!linked) {
         OssPhone.LOGGER.info("[PHONETEST] tester: {} {}", this.js("$('status').textContent"), this.js("$('log').textContent"));
         return;
      }

      this.ctx.waitTicks(20);
      this.ctx.runOnClient(mc -> OssConfig.get().setAlerts(1));
      this.js("$('msg').value='Meet me at the village';$('send').click()");
      this.check("the card can be answered", this.wait(100, () -> dev.ossphone.game.ScreenAlerts.canReply()));
      this.shot("card");
      this.key(InputConstants.KEY_RETURN, 5);
      this.check("Enter opens the field", this.ctx.computeOnClient(mc -> dev.ossphone.mc.Mc.screen() instanceof ReplyScreen));
      this.write("On my way \u0e41\u0e1b\u0e4a\u0e1a\u0e19\u0e36\u0e07X");
      this.key(InputConstants.KEY_BACKSPACE, 3);
      this.shot("card_writing");
      this.ctx.waitTicks(130);
      this.check("it stays while one writes", this.ctx.computeOnClient(mc -> dev.ossphone.mc.Mc.screen() instanceof ReplyScreen));
      this.key(InputConstants.KEY_RETURN, 4);
      this.shot("card_sent");
      this.check("sent, and back in the game", this.ctx.computeOnClient(mc -> dev.ossphone.mc.Mc.screen() == null) && this.mine("On my way \u0e41\u0e1b\u0e4a\u0e1a\u0e19\u0e36\u0e07"));
      this.check("the friend has it", this.wait(100, () -> this.js("$('chat').textContent").contains("On my way")));
      this.ctx.waitTicks(60);
      this.key(InputConstants.KEY_RETURN, 5);
      this.check("without a message Enter does nothing", this.ctx.computeOnClient(mc -> dev.ossphone.mc.Mc.screen() == null));

      // Esc: nothing is sent.
      this.js("$('msg').value='Hello?';$('send').click()");
      this.wait(100, () -> dev.ossphone.game.ScreenAlerts.canReply());
      this.key(InputConstants.KEY_RETURN, 5);
      this.write("never mind");
      this.key(InputConstants.KEY_ESCAPE, 5);
      this.check("Esc sends nothing", this.ctx.computeOnClient(mc -> dev.ossphone.mc.Mc.screen() == null) && !this.mine("never mind"));

      // On the phone, with the mouse.
      this.key(InputConstants.KEY_Y, 40);
      this.js("$('msg').value='Bring some torches please, it is dark here';$('send').click()");
      this.check("the banner can be answered", this.wait(100, () -> PhoneRenderer.os().canReply()));
      this.ctx.waitTicks(10);
      this.shot("banner");
      this.tap(446.0F, 135.0F);
      this.ctx.waitTicks(10);
      this.check("a tap on Reply opens the field", this.ctx.computeOnClient(mc -> PhoneRenderer.os().typing()));
      this.write("ok, 64 torches, y or n?");
      this.shot("banner_writing");
      this.check("letters that are keys do nothing else", this.ctx.computeOnClient(mc -> dev.ossphone.mc.Mc.screen() instanceof PhoneUiScreen));
      this.key(InputConstants.KEY_RETURN, 4);
      this.shot("banner_sent");
      this.check("sent from the banner", this.mine("ok, 64 torches, y or n?"));
      this.check("the friend has that too", this.wait(100, () -> this.js("$('chat').textContent").contains("64 torches")));
      this.ctx.waitTicks(50);

      // The phone in the hand while playing: by key.
      this.key(InputConstants.KEY_J, 5);
      this.check("playing with the phone in the hand", this.ctx.computeOnClient(mc -> dev.ossphone.mc.Mc.screen() == null && PhoneRenderer.state().held()));
      this.js("$('msg').value='Still there?';$('send').click()");
      this.wait(100, () -> PhoneRenderer.os().canReply());
      this.ctx.waitTicks(10);
      this.shot("banner_by_key");
      this.key(InputConstants.KEY_RETURN, 10);
      this.write("yes");
      this.key(InputConstants.KEY_RETURN, 4);
      this.check("the key opens the phone at the field", this.mine("yes"));
   }
}
