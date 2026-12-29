package dev.ossphone.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.OssConfig;
import dev.ossphone.OssPhone;
import dev.ossphone.comms.Comms;
import dev.ossphone.comms.LocalHttp;
import dev.ossphone.render.PhoneRenderer;
import java.util.UUID;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import dev.ossphone.tiktok.web.WebEngine;
import dev.ossphone.tiktok.web.WebPage;

/** Every way to end a call, with the mouse on the phone's own buttons and at awkward moments. */
public final class HangTest extends CallTest {
   private static final float END = 860.0F;
   private static final float END_VIDEO = 962.0F;

   private boolean is(Comms.CallState s, int ticks) {
      return this.wait(ticks, () -> Comms.get().callState() == s);
   }

   /** Ended for us and for them; whatever is left over is cleared for the next one. */
   private void ended(String what) {
      boolean ok = this.is(Comms.CallState.IDLE, 60);
      this.ctx.waitTicks(30);
      ok &= Comms.get().callState() == Comms.CallState.IDLE;
      String them = this.js("$('callstate').textContent");
      this.check(what + " (they: " + them + ", we: " + Comms.get().callState() + ")", ok && !them.startsWith("active"));
      if (!ok) {
         this.shot("stuck_" + what.replace(' ', '_'));
         dev.ossphone.OssPhone.LOGGER.info("[PHONETEST] tester: {}", this.js("$('log').textContent"));
      }

      this.js("$('hangup').click()");
      if (!this.is(Comms.CallState.IDLE, 60)) {
         this.check(what + ": even their hanging up does not end it", false);
      }

      this.ctx.waitTicks(10);
   }

   /** The phone in the hand with the mouse on it. */
   private void use() {
      if (!this.ctx.computeOnClient(mc -> PhoneRenderer.state().held())) {
         this.key(InputConstants.KEY_Y, 30);
      } else if (this.ctx.computeOnClient(mc -> dev.ossphone.mc.Mc.screen() == null)) {
         this.key(InputConstants.KEY_J, 10);
      }
   }

   private static void set(Class<?> in, Object of, String name, Object to) {
      try {
         java.lang.reflect.Field f = in.getDeclaredField(name);
         f.setAccessible(true);
         f.set(of, to);
      } catch (ReflectiveOperationException e) {
         throw new IllegalStateException(e);
      }
   }

   private void out(boolean video) {
      this.ctx.runOnClient(mc -> Comms.get().call(this.other, video));
   }

   @Override
   public void runTest(ClientGameTestContext context) {
      this.ctx = context;
      context.getInput().resizeWindow(1280, 720);
      try (TestSingleplayerContext world = context.worldBuilder().create()) {
         world.getConnection().waitForChunksRender();
         context.runOnClient(mc -> OssConfig.get().setAlerts(0));
         this.key(InputConstants.KEY_Y, 40);
         Comms.get().wake();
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
         this.wait(400, () -> this.js("$('status').textContent").startsWith("online"));
         this.js("$('connect').click()");
         if (!this.wait(300, () -> this.js("$('log').textContent").contains("VERIFIED"))) {
            this.check("they are linked", false);
            return;
         }

         context.waitTicks(20);
         for (int locked = 1; locked >= 0; locked--) {
            String how = locked == 1 ? " locked" : " unlocked";
            if (locked == 0) {
               this.use();
               this.unlock();
            }

            this.ring(false);
            this.use();
            this.tap(512.0F * 0.27F, END);
            this.ended("decline" + how);

            this.ring(false);
            this.use();
            this.tap(512.0F * 0.73F, END);
            this.check("accept" + how, this.is(Comms.CallState.ACTIVE, 200));
            context.waitTicks(20);
            this.use();
            this.shot("active" + how.trim());
            this.tap(256.0F, END);
            this.ended("end answered" + how);

            this.ring(true);
            this.use();
            this.tap(512.0F * 0.73F, END);
            this.check("accept video" + how, this.is(Comms.CallState.ACTIVE, 200));
            context.waitTicks(20);
            this.use();
            this.shot("video" + how.trim());
            this.tap(256.0F, END_VIDEO);
            this.ended("end video" + how);
         }

         this.use();
         this.out(false);
         context.waitTicks(20);
         this.tap(256.0F, END);
         this.ended("end while it rings there");

         // The mouse belongs to the game: the red button can be seen, but only a key hangs up.
         context.runOnClient(mc -> {
            OssPhone.hangUpKey.setKey(InputConstants.UNKNOWN);
            set(OssConfig.class, OssConfig.get(), "hangUpKeyGiven", false);
            set(OssPhone.class, null, "keysLooked", false);
         });
         context.waitTicks(3);
         this.check("a player who had no key to hang up gets one", !OssPhone.hangUpKey.isUnbound());
         for (int video = 0; video < 2; video++) {
            this.ring(video == 1);
            context.runOnClient(mc -> Comms.get().answer());
            this.is(Comms.CallState.ACTIVE, 200);
            context.waitTicks(20);
            this.check("the game has the mouse", context.computeOnClient(mc -> dev.ossphone.mc.Mc.screen() == null && PhoneRenderer.state().held()));
            this.shot("keys_in_the_hand" + video);
            for (String c : new String[]{"th", "de"}) {
               context.runOnClient(mc -> OssConfig.get().setLanguage(c));
               context.waitTicks(10);
               this.shot("keys_in_the_hand" + video + "_" + c);
            }

            context.runOnClient(mc -> OssConfig.get().setLanguage(""));
            this.key(InputConstants.KEY_H, 5);
            this.ended("hang up with the key " + video);
         }

         // At once, while the microphone is being opened.
         for (int ticks = 0; ticks < 4; ticks++) {
            this.ring(false);
            int t = ticks;
            if (t == 0) {
               context.runOnClient(mc -> {
                  Comms.get().answer();
                  Comms.get().hangUp();
               });
            } else {
               context.runOnClient(mc -> Comms.get().answer());
               context.waitTicks(t);
               context.runOnClient(mc -> Comms.get().hangUp());
            }

            context.waitTicks(60);
            context.runOnClient(mc -> Comms.get().hangUp());
            this.ended("hang up " + ticks + " ticks after answering");
         }

         // The hidden page says nothing any more.
         this.ring(false);
         context.runOnClient(mc -> Comms.get().answer());
         this.is(Comms.CallState.ACTIVE, 200);
         this.phonePage().eval("window.__was=pp.hangup,pp.hangup=()=>{}");
         context.runOnClient(mc -> Comms.get().hangUp());
         this.check("hang up without the page", this.is(Comms.CallState.IDLE, 60));
         this.check("they are told as well", this.wait(900, () -> !this.js("$('callstate').textContent").startsWith("active")));
         this.check("the page is back", this.wait(400, () -> Comms.get().net() == Comms.Net.ONLINE));
         this.js("$('connect').click()");
         context.waitTicks(100);

         // It starts anew in the middle of a call.
         this.ring(false);
         context.runOnClient(mc -> Comms.get().answer());
         this.is(Comms.CallState.ACTIVE, 200);
         this.phonePage().eval("location.reload()");
         this.check("the call is over when the page starts anew", this.is(Comms.CallState.IDLE, 200));
         long from = System.nanoTime();
         boolean over = this.wait(900, () -> !this.js("$('callstate').textContent").startsWith("active"));
         this.check("they notice after " + (System.nanoTime() - from) / 1_000_000_000L + " s", over);
         if (!over) {
            dev.ossphone.OssPhone.LOGGER.info("[PHONETEST] tester: {}", this.js("$('log').textContent"));
         }

         context.runOnClient(mc -> this.tester.close());
      }
   }
}
