package dev.ossphone.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.OssConfig;
import dev.ossphone.comms.Comms;
import dev.ossphone.comms.CommsStore;
import dev.ossphone.comms.LocalHttp;
import dev.ossphone.os.Emoji;
import dev.ossphone.os.apps.MessagesApp;
import dev.ossphone.render.PhoneRenderer;
import dev.ossphone.tiktok.web.WebEngine;
import dev.ossphone.tiktok.web.WebPage;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import org.joml.Vector2f;

/** Emoji, voice messages and emoji on messages, with a second (pretended) player. */
public final class ChatTest extends CallTest {
   private List<CommsStore.Message> chat() {
      return Comms.get().store().messages(this.other);
   }

   private CommsStore.Message last() {
      return this.chat().getLast();
   }

   private void rightClick(float x, float y) {
      Vector2f p = this.window(x, y);
      this.ctx.getInput().setCursorPos(p.x, p.y);
      this.ctx.waitTicks(4);
      this.ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
      this.ctx.waitTicks(6);
   }

   @Override
   public void runTest(ClientGameTestContext context) {
      this.ctx = context;
      context.getInput().resizeWindow(1280, 720);
      try (TestSingleplayerContext world = context.worldBuilder().create()) {
         world.getConnection().waitForChunksRender();
         world.getServer().runCommand("time set noon");
         context.runOnClient(mc -> OssConfig.get().setAlerts(0));
         this.key(InputConstants.KEY_Y, 40);
         context.runOnClient(mc -> PhoneRenderer.os().goHome());
         this.unlock();
         dev.ossphone.comms.Comms.get().wake();
         this.check("the phone is online", this.wait(400, () -> Comms.get().net() == Comms.Net.ONLINE));
         context.runOnClient(mc -> {
            WebEngine engine = (WebEngine)field(Comms.class, Comms.get(), "engine");
            LocalHttp http = (LocalHttp)field(Comms.class, Comms.get(), "http");
            UUID me = (UUID)field(Comms.class, Comms.get(), "me");
            // Nobody else gets through.
            Comms.get().store().ensure(this.other, "Alex");
            this.tester = engine.createPage(new WebPage.Options("tester", 700, 900, 1.0, WebPage.Format.JPEG, 10, "", http.url("tester.html")));
            this.tester.setFrameRate(1);
            this.tester.eval("window.__dsSend=undefined;setTimeout(()=>{$('me').value='" + this.other + "';$('them').value='" + me + "';$('name').value='Alex';$('tone').checked=true;$('start').click();},1500)");
         });
         // A tone that swells instead of the microphone of this computer.
         this.phonePage().eval("navigator.mediaDevices.getUserMedia=async()=>{const a=new AudioContext(),o=a.createOscillator(),g=a.createGain(),l=a.createOscillator(),d=a.createMediaStreamDestination();o.connect(g);g.connect(d);g.gain.value=0.3;l.frequency.value=1.5;const k=a.createGain();k.gain.value=0.3;l.connect(k);k.connect(g.gain);o.start();l.start();return d.stream}");
         this.check("the second player is online", this.wait(400, () -> this.js("$('status').textContent").startsWith("online")));
         this.tester.eval(PhotoTest.SECOND);
         this.js("$('connect').click()");
         this.check("they are linked", this.wait(300, () -> this.js("$('log').textContent").contains("VERIFIED")));
         context.runOnClient(mc -> MessagesApp.openThread(this.other));
         this.app("messages");
         this.key(InputConstants.KEY_Z, 30);

         // Emoji: from the panel, typed, and large ones.
         this.tap(407.0F, 998.0F);
         this.check("the emoji are painted", this.wait(100, () -> Emoji.made() > 30));
         context.waitTicks(20);
         this.shot("chat_emoji_panel");
         this.tap(40.0F, 757.0F);
         this.tap(100.0F, 757.0F);
         this.tap(256.0F + 28.0F, 695.0F);
         context.waitTicks(30);
         this.shot("chat_emoji_other_tab");
         this.tap(467.0F, 632.0F);
         this.check("two emoji go out", this.wait(100, () -> this.chat().size() == 1 && this.last().text.equals("😀😃") && this.last().status == CommsStore.DELIVERED));
         this.check("they get them", this.js("$('chat').textContent").contains("😀😃"));
         this.key(InputConstants.KEY_ESCAPE, 10);
         context.runOnClient(mc -> Comms.get().send(this.other, "ไปขุดเพชรกัน 💎⛏️ เจอกันที่หมู่บ้านนะ 🏠🔥 แล้วเอาอาหารมาด้วย 🍖🍞"));
         this.js("$('msg').value='Sure 👍🏽 bringing the 👨‍👩‍👧 too ❤️';$('send').click()");
         this.check("theirs arrives", this.wait(100, () -> this.chat().size() == 3));
         context.waitTicks(30);
         this.check("no banner over the chat that is open", field(dev.ossphone.os.PhoneOS.class, PhoneRenderer.os(), "banner") == null);
         this.shot("chat_emoji_text");

         // An emoji on their message.
         this.rightClick(80.0F, 926.0F);
         context.waitTicks(20);
         this.shot("chat_marks");
         // The second of the row of emoji above the menu.
         Object menu = field(dev.ossphone.os.PhoneOS.class, PhoneRenderer.os(), "menu");
         this.tap((Float)field(dev.ossphone.os.Menu.class, menu, "x") + 86.0F, (Float)field(dev.ossphone.os.Menu.class, menu, "y") + 26.0F);
         this.check("a thumb is on it", "👍".equals(this.last().myMark));
         this.check("they see it: " + this.js("JSON.stringify(window.__marks)"), this.wait(60, () -> this.js("JSON.stringify(window.__marks)").contains("yours 👍")));
         String mine = this.chat().get(1).id;
         this.js("pp.send(peerId($('them').value),{k:'mark',id:'" + mine + "',own:false,e:'😂'})");
         this.check("theirs is on mine", this.wait(60, () -> "😂".equals(this.chat().get(1).theirMark)));
         this.js("pp.send(peerId($('them').value),{k:'mark',id:'" + mine + "',own:false,e:'not an emoji'})");
         context.waitTicks(20);
         this.check("only emoji can be put on a message", "😂".equals(this.chat().get(1).theirMark));
         this.shot("chat_marked");

         // A voice message.
         this.noMicrophone();
         this.tap(467.0F, 998.0F);
         this.check("it records", this.wait(60, () -> Comms.get().noteSecs() > 0.3F));
         context.waitTicks(60);
         this.shot("chat_recording");
         this.tap(467.0F, 998.0F);
         this.check("a voice message goes out", this.wait(200, () -> this.last().mine && this.last().photo != null && this.last().photo.secs > 0 && this.last().status == CommsStore.DELIVERED));
         this.js("__play()");
         this.check("they can hear it: " + this.wait(40, () -> !this.js("window.__heard").equals("undefined")) + " " + this.js("__heard") + " " + this.js("__about"), this.js("__heard").contains("loudest 0."));
         this.js("__voice()");
         this.check("one of theirs arrives", this.wait(300, () -> !this.last().mine && this.last().photo != null && this.last().photo.here));
         context.waitTicks(20);
         this.shot("chat_voices");
         String id = this.last().id;
         this.tap(60.0F, 915.0F);
         this.check("it plays", this.wait(60, () -> Comms.get().notePlayed(id) > 1.0F));
         this.shot("chat_playing");
         this.tap(60.0F, 915.0F);
         context.waitTicks(5);
         float at = Comms.get().notePlayed(id);
         context.waitTicks(20);
         this.check("it pauses", !Comms.get().notePlaying(id) && Comms.get().notePlayed(id) == at && at > 0.0F);
         this.tap(60.0F, 915.0F);
         this.check("goes on, and ends", this.wait(120, () -> !Comms.get().notePlaying(id) && Comms.get().notePlayed(id) == 0.0F));

         int n = this.chat().size();
         this.tap(467.0F, 998.0F);
         context.waitTicks(20);
         this.tap(36.0F, 998.0F);
         context.waitTicks(10);
         this.check("one that is thrown away is not sent", !Comms.get().recordingNote() && this.chat().size() == n);
         this.tap(467.0F, 998.0F);
         context.waitTicks(20);
         context.runOnClient(mc -> {
            dev.ossphone.mc.Mc.setScreen(null);
            PhoneRenderer.state().putAway();
         });
         context.waitTicks(10);
         this.check("putting the phone away stops the recording", !Comms.get().recordingNote() && this.chat().size() == n);
         this.js("$('msg').value='Are you there? 👀';$('send').click()");
         // It drops down at once if the phone is still on its way down, and otherwise when it is taken out.
         this.check("a banner comes when the phone is away", this.wait(100, () -> field(dev.ossphone.os.PhoneOS.class, PhoneRenderer.os(), "banner") != null
            || !((java.util.Collection<?>)field(dev.ossphone.os.PhoneOS.class, PhoneRenderer.os(), "notes")).isEmpty()));
         context.runOnClient(mc -> this.tester.close());
      }
   }
}
