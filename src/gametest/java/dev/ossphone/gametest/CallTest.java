package dev.ossphone.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.OssConfig;
import dev.ossphone.OssPhone;
import dev.ossphone.comms.Comms;
import dev.ossphone.comms.LocalHttp;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.render.PhoneRenderer;
import dev.ossphone.tiktok.web.WebEngine;
import dev.ossphone.tiktok.web.WebPage;
import java.lang.reflect.Field;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.KeyMapping;

/** Real calls from a second (pretended) player: where they show, how they ring, and the keys for them. */
public class CallTest extends PhoneTest {
   protected final List<String> heard = new CopyOnWriteArrayList<>();
   protected final UUID other = UUID.randomUUID();
   protected WebPage tester;

   @Override
   public void runTest(ClientGameTestContext context) {
      this.ctx = context;
      context.getInput().resizeWindow(1280, 720);
      try (TestSingleplayerContext world = context.worldBuilder().create()) {
         world.getConnection().waitForChunksRender();
         world.getServer().runCommand("time set noon");
         this.look(20.0F, 5.0F);
         //? if >=26.4 {
         /*context.runOnClient(mc -> mc.getSoundManager().addListener((sound, events, range, loaded) -> this.heard.add(sound.getIdentifier().getPath())));
         *///?} else {
         context.runOnClient(mc -> mc.getSoundManager().addListener((sound, events, range) -> this.heard.add(sound.getIdentifier().getPath())));
         //?}

         this.key(InputConstants.KEY_Y, 40);
         context.runOnClient(mc -> PhoneRenderer.os().goHome());
         this.unlock();

         // What people type on the server stays off the phone.
         world.getServer().runCommand("say hello everyone");
         world.getServer().runCommand("tellraw @a \"<Alex> hello\"");
         context.waitTicks(20);
         this.check("server chat stays off the phone", context.computeOnClient(mc -> field(PhoneOS.class, PhoneRenderer.os(), "banner") == null));
         this.shot("server_chat");
         this.pages();
         this.key(InputConstants.KEY_Y, 30);
         this.check("the phone is put away", context.computeOnClient(mc -> !PhoneRenderer.state().held()));
         this.calls();
         context.runOnClient(mc -> {
            OssConfig.get().setAlerts(0);
            OssConfig.get().setSoundMode(OssConfig.RING);
            if (PhoneRenderer.state().held()) {
               PhoneRenderer.state().putAway();
            }
         });
      }
   }

   private void pages() {
      this.app("settings");
      this.key(InputConstants.KEY_Z, 30);
      this.shot("settings_main");
      // The rows below the edge: the page is pulled up as far as it goes.
      this.ctx.runOnClient(mc -> PhoneRenderer.os().scroll(256.0F, 600.0F, -20.0));
      this.ctx.waitTicks(5);
      float sounds = 934.0F - 326.0F;
      this.tap(256.0F, 1016.0F - 326.0F + 58.0F * 0.5F);
      this.ctx.waitTicks(10);
      this.shot("settings_video");
      this.tap(256.0F, 194.0F + 58.0F * 0.5F);
      this.ctx.waitTicks(5);
      this.check("video calls can be set to Low", this.ctx.computeOnClient(mc -> OssConfig.get().callQuality()) == 0);
      this.tap(256.0F, 194.0F + 58.0F * 2.5F);
      this.ctx.waitTicks(5);
      this.check("and to High", this.ctx.computeOnClient(mc -> OssConfig.get().callQuality()) == 2);
      this.key(InputConstants.KEY_ESCAPE, 20);
      this.tap(256.0F, sounds - 58.0F * 0.5F);
      this.ctx.waitTicks(10);
      this.shot("settings_alerts");
      this.tap(256.0F, 160.0F + 58.0F * 1.5F);
      this.ctx.waitTicks(10);
      this.check("tapping On Screen chooses it", this.ctx.computeOnClient(mc -> OssConfig.get().alerts() == 1));
      this.shot("settings_alerts_screen");
      this.tap(256.0F, 160.0F + 116.0F + 32.0F + 66.0F + 14.0F + 30.0F);
      this.ctx.waitTicks(5);
      this.shot("key_asked");
      this.check("answer and hang up have no key at first", this.ctx.computeOnClient(mc -> OssPhone.answerKey.isUnbound() && OssPhone.hangUpKey.isUnbound()));
      this.key(InputConstants.KEY_Y, 10);
      //? if >=26.4 {
      /*var yes = new net.minecraft.client.input.KeyEvent(InputConstants.KEY_Y, 0, 0, false);
      *///?} else {
      var yes = new net.minecraft.client.input.KeyEvent(InputConstants.KEY_Y, 0, 0);
      //?}
      this.check("the key is taken, and does nothing else", this.ctx.computeOnClient(mc -> OssPhone.answerKey.matches(yes) && PhoneRenderer.state().held()));
      this.shot("key_set");
      this.tap(256.0F, 160.0F + 116.0F + 32.0F + 66.0F + 14.0F + 30.0F);
      this.ctx.waitTicks(5);
      this.key(InputConstants.KEY_ESCAPE, 10);
      this.check("Escape takes the key away", this.ctx.computeOnClient(mc -> OssPhone.answerKey.isUnbound() && PhoneRenderer.state().held()));
      this.ctx.runOnClient(mc -> OssConfig.get().setAlerts(0));
      this.ctx.runOnClient(mc -> PhoneRenderer.os().goHome());
      this.ctx.waitTicks(20);
      this.app("settings");
      this.sounds();
      this.ctx.waitTicks(10);
      this.shot("sounds_main");
      this.heard.clear();
      this.tap(45.0F + (512.0F - 90.0F) * 0.4F, 266.0F + 44.0F);
      this.ctx.waitTicks(20);
      this.check("the ringtone bar is set to 40% and is heard " + this.heard, this.ctx.computeOnClient(mc -> OssConfig.get().loud("ring")) == 4 && this.heard.contains("block.note_block.bell"));
      this.ctx.runOnClient(mc -> OssConfig.get().setLoud("ring", 8, true));
      float list = 266.0F + 74.0F * 3.0F + 30.0F;
      this.tap(256.0F, list + 29.0F);
      this.ctx.waitTicks(10);
      this.heard.clear();
      this.tap(256.0F, 160.0F + 58.0F * 3.5F);
      this.ctx.waitTicks(25);
      this.shot("sounds_ringtone");
      this.check("choosing Cat plays the disc " + this.heard, this.heard.contains("music_disc.cat") && this.ctx.computeOnClient(mc -> OssConfig.get().tone("ring").id()).equals("cat"));
      this.key(InputConstants.KEY_ESCAPE, 20);
      this.tap(256.0F, list + 58.0F * 4.5F);
      this.ctx.waitTicks(10);
      this.tap(256.0F, 160.0F + 58.0F * 2.5F);
      this.ctx.waitTicks(10);
      this.shot("sounds_taps");
      this.heard.clear();
      this.tap(500.0F, 1000.0F);
      this.ctx.waitTicks(5);
      this.check("a tap clicks now " + this.heard, this.heard.contains("block.wooden_button.click_on"));
      this.ctx.runOnClient(mc -> {
         OssConfig.get().setTone("tap", "none");
         OssConfig.get().setTone("ring", "classic");
      });
      this.key(InputConstants.KEY_ESCAPE, 20);
      this.key(InputConstants.KEY_Z, 30);
      this.ctx.runOnClient(mc -> PhoneRenderer.os().goHome());
   }

   private void calls() {
      dev.ossphone.comms.Comms.get().wake();
      this.check("the phone is online", this.wait(400, () -> Comms.get().net() == Comms.Net.ONLINE));
      this.microphone();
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

      // On the phone: it comes up by itself, and goes down again when they give up.
      this.ring(false);
      this.check("the phone comes up for a call", this.wait(60, () -> PhoneRenderer.state().held()));
      this.ctx.waitTicks(20);
      this.check("the game keeps the mouse", this.ctx.computeOnClient(mc -> dev.ossphone.mc.Mc.screen() == null));
      this.check("it rings " + this.heard, this.heard.contains("block.note_block.bell"));
      this.shot("call_on_phone");
      this.check("the key's own name shows whatever the layout", this.ctx.computeOnClient(mc -> dev.ossphone.game.ScreenAlerts.keyName(OssPhone.openKey)).equals("Y"));
      this.js("$('hangup').click()");
      this.check("the call ends", this.wait(200, () -> Comms.get().callState() == Comms.CallState.IDLE));
      this.ctx.waitTicks(20);
      this.check("the phone goes down again", this.ctx.computeOnClient(mc -> !PhoneRenderer.state().held()));
      this.shot("after_missed_call");

      // On the game's screen, before any key is set.
      this.ctx.runOnClient(mc -> {
         OssConfig.get().setAlerts(1);
         OssConfig.get().setRingtone(this.other, "cat");
      });
      this.ring(false);
      this.ctx.waitTicks(40);
      this.check("the phone stays away", this.ctx.computeOnClient(mc -> !PhoneRenderer.state().held()));
      this.check("this person has a tone of their own " + this.heard, this.heard.contains("music_disc.cat") && !this.heard.contains("block.note_block.bell"));
      this.shot("call_on_screen_no_keys");
      this.bind(OssPhone.answerKey, InputConstants.KEY_G);
      this.bind(OssPhone.hangUpKey, InputConstants.KEY_H);
      this.ctx.waitTicks(5);
      this.shot("call_on_screen_keys");
      this.key(InputConstants.KEY_G, 5);
      this.check("the answer key answers", this.wait(200, () -> Comms.get().callState() == Comms.CallState.ACTIVE));
      this.ctx.waitTicks(30);
      this.shot("in_call_on_screen");
      this.check("they hear that it was answered: " + this.js("$('callstate').textContent"), this.js("$('callstate').textContent").startsWith("active"));
      // Both cameras are off: the voice must not wait for a picture.
      String heard = "document.getElementById('voice').currentTime>1&&!document.getElementById('voice').muted";
      this.check("they hear me with the cameras off", this.wait(100, () -> this.js(heard).equals("true")));
      this.check("I hear them with the cameras off", this.wait(100, () -> js(this.phonePage(), heard).equals("true")));
      this.key(InputConstants.KEY_H, 5);
      this.check("the hang-up key ends it", this.wait(200, () -> Comms.get().callState() == Comms.CallState.IDLE));
      this.ctx.waitTicks(20);

      // Declining.
      this.ring(false);
      this.key(InputConstants.KEY_H, 5);
      this.check("the hang-up key declines", this.wait(200, () -> Comms.get().callState() == Comms.CallState.IDLE));
      this.ctx.waitTicks(20);

      // A message.
      this.heard.clear();
      this.js("$('msg').value='Meet me at the village';$('send').click()");
      this.ctx.waitTicks(40);
      this.check("a message chimes " + this.heard, this.heard.contains("block.note_block.chime"));
      this.shot("message_on_screen");

      // Quiet ways.
      this.ctx.runOnClient(mc -> {
         OssConfig.get().setAlerts(0);
         OssConfig.get().setSoundMode(OssConfig.VIBRATE);
      });
      this.ring(true);
      boolean shook = this.wait(60, () -> OssPhone.device().shaking() > 0.0F);
      this.ctx.waitTicks(30);
      this.check("it shakes and only buzzes " + this.heard, shook && this.heard.contains("block.note_block.didgeridoo") && !this.heard.contains("music_disc.cat"));
      this.shot("video_call_vibrate");
      // The keys work with the phone's screen open too.
      this.key(InputConstants.KEY_J, 20);
      this.key(InputConstants.KEY_G, 5);
      this.check("the answer key answers a video call", this.wait(200, () -> Comms.get().callState() == Comms.CallState.ACTIVE));
      this.check("the camera is on", this.ctx.computeOnClient(mc -> Comms.get().cameraOn()));
      this.check("they get a picture", this.wait(300, () -> !this.js("$('remote').videoWidth").equals("0")));
      // It begins smaller, so that it moves at once, and grows as soon as the line turns out to be good.
      String first = this.js("$('remote').videoWidth");
      long began = System.nanoTime();
      boolean sharp = this.wait(160, () -> this.js("$('remote').videoWidth").equals("576"));
      this.check("sharp within seconds: from " + first + " after " + (System.nanoTime() - began) / 1000000L + " ms", sharp);
      this.ctx.waitTicks(20);
      this.shot("video_call_start");
      this.key(InputConstants.KEY_J, 20);
      this.tap(512.0F - 22.0F - 66.0F, 70.0F + 234.0F + 10.0F + 27.0F);
      this.ctx.waitTicks(5);
      this.check("a tap under the own picture changes what we send", this.ctx.computeOnClient(mc -> OssConfig.get().callQuality()) == 0);
      this.key(InputConstants.KEY_J, 20);
      for (int q : new int[]{2, 0, 1, 2}) {
         dev.ossphone.comms.VideoQuality want = dev.ossphone.comms.VideoQuality.values()[q];
         this.ctx.runOnClient(mc -> OssConfig.get().setCallQuality(want.ordinal()));
         this.check("quality " + want.label + ": they get " + want.w + " wide", this.wait(500, () -> this.js("$('remote').videoWidth").equals("" + want.w)));
         this.check("quality " + want.label + ": we see them", this.wait(100, () -> {
            java.awt.image.BufferedImage f = Comms.get().remoteFrame();
            return f != null && f.getWidth() > 64;
         }));
         this.ctx.waitTicks(30);
         this.pace("front " + want.label);
         this.shot("video_call_" + want.label);
      }

      this.ctx.waitTicks(60);
      this.shot("video_call_front");
      this.look(120.0F, 10.0F);
      this.ctx.runOnClient(mc -> Comms.get().flipCamera());
      this.ctx.waitTicks(60);
      this.pace("back High");
      this.pace("back High again");
      this.shot("video_call_back");
      this.key(InputConstants.KEY_H, 5);
      this.check("the hang-up key ends the video call", this.wait(200, () -> Comms.get().callState() == Comms.CallState.IDLE));
      this.ctx.runOnClient(mc -> {
         OssConfig.get().setSoundMode(OssConfig.SILENT);
         dev.ossphone.mc.Mc.setScreen(null);
         PhoneRenderer.state().putAway();
      });
      this.ctx.waitTicks(30);
      this.ring(false);
      this.ctx.waitTicks(40);
      this.check("silent is silent " + this.heard, this.heard.stream().noneMatch(s -> s.contains("note_block") || s.contains("music_disc")) && OssPhone.device().shaking() == 0.0F);
      this.js("$('hangup').click()");
      this.wait(200, () -> Comms.get().callState() == Comms.CallState.IDLE);
      this.bind(OssPhone.answerKey, InputConstants.UNKNOWN.getValue());
      this.bind(OssPhone.hangUpKey, InputConstants.UNKNOWN.getValue());
      this.ctx.runOnClient(mc -> this.tester.close());
   }

   /** How many pictures a second reach the other side, and what the game still manages. */
   private void pace(String what) {
      String count = "$('remote').getVideoPlaybackQuality().totalVideoFrames+' '+performance.now()";
      String[] a = this.js(count).split(" ");
      java.util.concurrent.atomic.AtomicInteger sent = new java.util.concurrent.atomic.AtomicInteger();
      long end = System.nanoTime() + 5_000_000_000L;
      Thread.ofPlatform().daemon(true).start(() -> {
         Object last = null;
         while (System.nanoTime() < end) {
            Object now = Comms.get().localPreview();
            if (now != last) {
               last = now;
               sent.incrementAndGet();
            }

            java.util.concurrent.locks.LockSupport.parkNanos(3_000_000L);
         }
      });
      this.ctx.waitTicks(105);
      String[] b = this.js(count).split(" ");
      double rate = (Double.parseDouble(b[0]) - Double.parseDouble(a[0])) * 1000.0 / (Double.parseDouble(b[1]) - Double.parseDouble(a[1]));
      OssPhone.LOGGER.info("[PHONETEST] {}: {} pictures a second of {} made, computer {}% busy, the game runs at {} fps", what, Math.round(rate * 10.0) / 10.0, sent.get() / 5.0,
         Math.round(((com.sun.management.OperatingSystemMXBean)java.lang.management.ManagementFactory.getOperatingSystemMXBean()).getCpuLoad() * 100.0), this.ctx.computeOnClient(mc -> mc.getFps()));
   }

   /** Into the page Sounds & Mic; its row is just below the edge. */
   private void sounds() {
      this.ctx.runOnClient(mc -> PhoneRenderer.os().scroll(256.0F, 600.0F, 20.0));
      this.ctx.waitTicks(5);
      this.ctx.runOnClient(mc -> PhoneRenderer.os().scroll(256.0F, 600.0F, -58.0 / 60.0));
      this.ctx.waitTicks(5);
      this.tap(256.0F, 992.0F + 58.0F * 0.5F);
   }

   private void microphone() {
      this.key(InputConstants.KEY_Y, 40);
      this.unlock();
      this.app("settings");
      this.key(InputConstants.KEY_Z, 30);
      this.sounds();
      this.ctx.waitTicks(10);
      this.shot("sounds_with_mic");
      this.check("the microphone rests while its page is closed", !(Boolean)field(Comms.class, Comms.get(), "micOpen"));
      this.tap(256.0F, 266.0F + 74.0F * 3.0F + 30.0F + 58.0F * 5.0F + 30.0F + 29.0F);
      this.check("the microphones are known", this.wait(100, () -> !Comms.get().mics().isEmpty()));
      OssPhone.LOGGER.info("[PHONETEST] {} microphones", Comms.get().mics().size());
      this.ctx.waitTicks(20);
      this.shot("mic_page");
      this.tap(256.0F, 146.0F + 156.0F + 40.0F + 14.0F + 58.0F * 1.5F);
      this.ctx.waitTicks(30);
      this.check("choosing one uses it", Comms.get().mic().equals(Comms.get().mics().get(0)) && Comms.get().micUsed().equals(Comms.get().mic()));
      this.shot("mic_chosen");
      this.ctx.runOnClient(mc -> Comms.get().setMic("", true));
      this.key(InputConstants.KEY_Z, 30);
      this.ctx.runOnClient(mc -> {
         dev.ossphone.mc.Mc.setScreen(null);
         PhoneRenderer.state().putAway();
      });
      this.ctx.waitTicks(40);
      this.check("putting the phone away lets go of the microphone", !(Boolean)field(Comms.class, Comms.get(), "micOpen"));
      this.key(InputConstants.KEY_Y, 40);
      this.ctx.runOnClient(mc -> PhoneRenderer.os().goHome());
      this.key(InputConstants.KEY_Y, 30);
   }

   /** A test does not listen to the room: the phone's page gets a tone instead of this computer's microphone. */
   protected void noMicrophone() {
      this.phonePage().eval("navigator.mediaDevices.getUserMedia=async()=>{const a=new AudioContext(),o=a.createOscillator(),g=a.createGain(),d=a.createMediaStreamDestination();g.gain.value=0.3;o.connect(g);g.connect(d);o.start();return d.stream}");
   }

   protected void ring(boolean video) {
      this.ctx.waitTicks(20);
      this.heard.clear();
      this.noMicrophone();
      this.js("$('" + (video ? "vcall" : "call") + "').click()");
      this.check("a call comes in", this.wait(300, () -> Comms.get().callState() == Comms.CallState.RINGING));
   }

   protected void bind(KeyMapping key, int code) {
      this.ctx.runOnClient(mc -> {
         key.setKey(InputConstants.Type.KEYBOARD.getOrCreate(code));
         KeyMapping.resetMapping();
      });
   }

   /** The page that makes the calls for the phone in the game. */
   protected WebPage phonePage() {
      try {
         java.lang.reflect.Field f = Comms.class.getDeclaredField("page");
         f.setAccessible(true);
         return (WebPage)f.get(Comms.get());
      } catch (ReflectiveOperationException e) {
         throw new IllegalStateException(e);
      }
   }

   protected String js(String code) {
      return js(this.tester, code);
   }

   protected static String js(WebPage page, String code) {
      try {
         return String.valueOf(page.evalString("String((()=>{try{return " + code.replace(";$", ",$") + "}catch(e){return e}})())").get(5, java.util.concurrent.TimeUnit.SECONDS));
      } catch (Exception e) {
         return "failed: " + e;
      }
   }

   protected boolean wait(int ticks, BooleanSupplier what) {
      for (int i = 0; i < ticks; i += 5) {
         if (what.getAsBoolean()) {
            return true;
         }

         this.ctx.waitTicks(5);
      }

      return what.getAsBoolean();
   }

   protected static Object field(Class<?> type, Object of, String name) {
      try {
         Field f = type.getDeclaredField(name);
         f.setAccessible(true);
         return f.get(of);
      } catch (ReflectiveOperationException e) {
         throw new IllegalStateException(e);
      }
   }
}
