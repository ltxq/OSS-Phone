package dev.ossphone.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.comms.Comms;
import dev.ossphone.comms.Remote;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.render.PhoneRenderer;

/** The app on a real phone calls the player's friends by itself while the game is closed. As {@link RemoteTest}. */
public final class RemoteCallsTest extends RemoteTest {
   @Override
   protected void run(String url) {
      Remote r = Comms.get().remote();
      this.ctx.runOnClient(mc -> r.setOn(true));
      this.check("it can be found", this.wait(400, r::reachable));
      this.ctx.runOnClient(mc -> r.pair());
      this.open(url);
      this.app("ossLink.pair('" + r.code() + "')", false);
      this.check("the app is paired", this.wait(500, r::anyConnected));
      String begins = this.app("(async()=>{const a=new RTCPeerConnection(),b=new RTCPeerConnection();a.addTransceiver('video');await a.setLocalDescription();await b.setRemoteDescription(a.localDescription);const s=b.remoteDescription.sdp;a.close();b.close();return /^a=fmtp:\\d+ x-google-start-bitrate=1500/m.test(s)})()", true);
      this.check("a call's picture does not begin as if the line were slow", begins.equals("true"));
      this.friendComes();
      this.withoutGame(r);
      this.ctx.runOnClient(mc -> r.setOn(false));
   }

   /** The app calls the friend by itself while the phone of the game is off the network. */
   private void withoutGame(Remote r) {
      String has = "!!JSON.parse(localStorage.games)[0].calls";
      this.check("the app may not call by itself at first", this.app(has, false).equals("false"));
      this.ctx.runOnClient(mc -> r.setCalls(true));
      this.check("allowed: it gets what it needs", this.wait(60, () -> this.app(has, false).equals("true")));
      if (!this.ctx.computeOnClient(mc -> PhoneRenderer.state().held())) {
         this.key(InputConstants.KEY_Y, 40);
      }

      this.unlock();
      this.ctx.runOnClient(mc -> PhoneRenderer.os().goHome());
      this.app("settings");
      this.key(InputConstants.KEY_Z, 30);
      this.shot("settings_with_real_phone");
      try {
         java.lang.reflect.Field f = PhoneOS.class.getDeclaredField("open");
         f.setAccessible(true);
         java.lang.reflect.Method m = f.get(PhoneRenderer.os()).getClass().getDeclaredMethod("app");
         m.setAccessible(true);
         Object s = m.invoke(f.get(PhoneRenderer.os()));
         java.lang.reflect.Field page = s.getClass().getDeclaredField("page");
         page.setAccessible(true);
         page.set(s, "remote");
      } catch (ReflectiveOperationException e) {
         throw new IllegalStateException(e);
      }

      this.ctx.waitTicks(20);
      this.shot("remote_calls_allowed");
      this.key(InputConstants.KEY_Z, 20);
      this.key(InputConstants.KEY_Y, 30);

      String row = "JSON.parse(localStorage.games)[0].calls.contacts.findIndex(c=>c.id.endsWith('" + this.other.toString().replace("-", "") + "'))";
      String video = "(document.querySelectorAll('.person')[" + row + "].querySelectorAll('button')[1].click(),1)";
      this.whileItRuns(r, video);
      this.byTouch(r);
      this.leaving();
      this.unreachable(r, video);

      // As if the game were closed: its hidden page is gone.
      String page0 = ((dev.ossphone.comms.LocalHttp)field(Comms.class, Comms.get(), "http")).url("comms.html");
      this.phonePage().navigate("about:blank");
      this.ctx.waitTicks(20);
      // From the first page: tapped before there is any connection, the call goes out as soon as it can.
      this.js("($('log').textContent='',1)");
      this.app("(document.querySelector('.game .call').click(),1)", false);
      this.check("without the game there is the list of friends", this.wait(800, () -> this.app("!document.getElementById('calls').hidden&&document.querySelectorAll('.person').length>0", false).equals("true")));
      this.app(video, false);
      this.check("the friend's phone rings for a video call", this.wait(600, () -> this.js("$('callstate').textContent").contains("VIDEO ringing")));
      this.check("and knows that it is this phone", this.js("$('log').textContent").contains("VERIFIED"));
      this.js("$('cam').checked=true;$('answer').click()".replace(";", ","));
      this.check("the call is on", this.wait(300, () -> this.app("calls.state().s", false).equals("active")));
      this.check("they see the real camera", this.wait(200, () -> this.green()));
      this.ctx.waitTicks(20);
      String them = this.friend(pitch("document.getElementById('voice').srcObject"));
      this.check("they hear the real phone: " + them + " Hz", near(them, 880));
      String me = this.app(pitch("document.getElementById('voice').srcObject"), true);
      this.check("the real phone hears them: " + me + " Hz", near(me, 330));
      this.check("and sees them", this.wait(100, () -> this.app("document.getElementById('remote').videoWidth>100&&document.getElementById('remote').className===''", false).equals("true")));
      this.app("(document.getElementById('end').click(),1)", false);
      this.check("it ends for both", this.wait(100, () -> this.app("document.getElementById('talk').hidden", false).equals("true") && this.js("$('callstate').textContent").startsWith("ended")));
      this.ctx.waitTicks(10);
      this.js("$('call').click()");
      this.check("the friend can call the real phone", this.wait(300, () -> this.app("calls.state().s", false).equals("ringing")));
      this.app("(document.getElementById('yes').click(),1)", false);
      this.check("which answers", this.wait(200, () -> this.js("$('callstate').textContent").startsWith("active")));
      this.js("$('hangup').click()");
      this.check("and it is over", this.wait(100, () -> this.app("calls.state().s", false).equals("idle")));

      this.check("the app is online as this phone", this.app("calls.online()", false).equals("true"));
      this.app("goBack()", false);
      this.check("back leaves the list", this.app("document.getElementById('home').hidden", false).equals("false"));
      this.app("(document.querySelector('.game button').click(),1)", false);

      // The game is back.
      String before = key();
      this.phonePage().navigate(page0);
      this.check("the game is back: the app shows its phone again", this.wait(700, () -> r.anyConnected() && this.app("document.getElementById('calls').hidden", false).equals("true")));
      this.ctx.runOnClient(mc -> r.setCalls(false));
      this.check("not allowed any more: the app forgets the key", this.wait(300, () -> this.app(has, false).equals("false")));
      this.check("and the phone has a new one", !key().equals(before));
      this.check("the phone is online with it", this.wait(700, () -> Comms.get().net() == Comms.Net.ONLINE && r.anyConnected()));
   }

   /** The game runs: it lends the app its number, and has it back afterwards. */
   private void whileItRuns(Remote r, String video) {
      this.check("there is a button to call", this.wait(60, () -> this.app("document.getElementById('dial').hidden", false).equals("false")));
      this.app("(document.getElementById('dial').click(),1)", false);
      this.check("it shows the friends", this.app("document.getElementById('calls').hidden", false).equals("false"));
      this.app("goBack()", false);
      this.check("back closes them again", this.app("document.getElementById('calls').hidden+' '+document.getElementById('phone').hidden", false).equals("true false"));
      this.app("(document.getElementById('dial').click(),1)", false);
      long from = System.nanoTime();
      this.app(video, false);
      this.check("the friend sees a video call from the app", this.wait(400, () -> this.js("$('callstate').textContent").contains("VIDEO ringing")));
      this.check("it took " + (System.nanoTime() - from) / 100_000_000L / 10.0 + " s", System.nanoTime() - from < 12_000_000_000L);
      this.check("the phone of the game knows where its number is, and is in no call", Comms.get().net() == Comms.Net.ID_TAKEN && Comms.get().callState() == Comms.CallState.IDLE);
      this.check("the app shows its own call", this.app("document.getElementById('talk').hidden", false).equals("false"));
      this.check("and is still connected to the game", r.anyConnected());
      this.js("($('cam').checked=true,$('answer').click())");
      this.check("it is on", this.wait(300, () -> this.app("calls.state().s", false).equals("active")));
      this.check("they see the real camera", this.wait(200, () -> this.green()));
      this.ctx.waitTicks(20);
      String them = this.friend(pitch("document.getElementById('voice').srcObject"));
      this.check("they hear the real phone: " + them + " Hz", near(them, 880));
      this.app("(document.getElementById('end').click(),1)", false);
      this.check("hung up in the app: over for both", this.wait(100, () -> this.app("document.getElementById('talk').hidden", false).equals("true") && this.js("$('callstate').textContent").startsWith("ended")));
      this.check("the phone of the game has its number back", this.wait(300, () -> Comms.get().net() == Comms.Net.ONLINE));
      this.check("the app is as before", this.app("calls.on()+' '+document.getElementById('phone').hidden", false).equals("false false"));
      this.app("(document.getElementById('calls').hidden||goBack(),1)", false);
      this.js("$('connect').click()");
      this.check("the friend finds the phone of the game again", this.wait(400, () -> this.linked()));
   }

   private boolean linked() {
      return this.ctx.computeOnClient(mc -> ((java.util.Map<?, ?>)field(Comms.class, Comms.get(), "sessions")).containsKey(this.other));
   }

   /** The game runs, but nothing gets through to it from where the real phone is. */
   private void unreachable(Remote r, String video) {
      this.app("(window.__rtc=RTCPeerConnection,window.RTCPeerConnection=class extends __rtc{constructor(c){super({...c,iceTransportPolicy:calls.on()?'all':'relay'})}},1)", false);
      this.js("($('log').textContent='',1)");
      this.app("(document.querySelector('.game .call').click(),1)", false);
      this.app(video, false);
      this.check("no way to the game: the call goes out all the same", this.wait(900, () -> this.js("$('callstate').textContent").contains("VIDEO ringing")));
      this.check("the game has given its number away for that", Comms.get().net() == Comms.Net.ID_TAKEN && !r.anyConnected());
      this.js("$('answer').click()");
      this.check("the call is on", this.wait(300, () -> this.app("calls.state().s", false).equals("active")));
      this.app("(document.getElementById('end').click(),1)", false);
      this.wait(100, () -> this.app("calls.state().s", false).equals("idle"));
      this.app("(goBack(),window.RTCPeerConnection=__rtc,1)", false);
      this.check("and takes it back", this.wait(900, () -> Comms.get().net() == Comms.Net.ONLINE));
      this.app("(document.querySelector('.game button').click(),1)", false);
      this.check("connected again", this.wait(400, r::anyConnected));
      this.app("(goBack(),goBack(),1)", false);
      this.ctx.waitTicks(100);
   }

   /** Called by a finger on the phone's own screen: the app has to notice that this is a call of its own. */
   private void byTouch(Remote r) {
      this.ctx.runOnClient(mc -> PhoneRenderer.os().goHome());
      this.ctx.waitTicks(20);
      this.app("(localStorage.removeItem('talk'),1)", false);
      this.finger("down", 256.0F, 60.0F);
      this.finger("up", 256.0F, 60.0F);
      this.ctx.runOnClient(mc -> Comms.get().call(this.other, true));
      this.check("called on the screen: the friend's phone rings", this.wait(300, () -> this.js("$('callstate').textContent").contains("VIDEO ringing")));
      this.js("$('answer').click()");
      this.check("microphone and camera are on by themselves", this.wait(300, () -> r.microphone() && r.camera()));
      this.check("our own corner shows what the real camera sees", this.wait(200, () -> {
         java.awt.image.BufferedImage b = Comms.get().localPreview();
         if (b == null) {
            return false;
         }

         // The camera of the test is a green one with a clock; the sign that stands there before it is grey.
         int c = b.getRGB(b.getWidth() / 20, b.getHeight() / 20);
         return (c >> 8 & 255) - (c >> 16 & 255) > 60;
      }));
      this.ctx.waitTicks(100);
      this.ctx.runOnClient(mc -> Comms.get().setCamera(false));
      this.check("camera off on the screen is off here", this.wait(60, () -> !r.camera() && this.app("document.getElementById('cam').className", false).isEmpty()));
      this.finger("down", 256.0F, 60.0F);
      this.finger("up", 256.0F, 60.0F);
      this.ctx.runOnClient(mc -> Comms.get().setCamera(true));
      this.check("and on again with it", this.wait(100, r::camera));
      this.ctx.runOnClient(mc -> Comms.get().hangUp());
      this.wait(100, () -> Comms.get().callState() == Comms.CallState.IDLE);
      this.ctx.waitTicks(100);
      this.ctx.runOnClient(mc -> Comms.get().call(this.other, true));
      this.wait(300, () -> this.js("$('callstate').textContent").contains("VIDEO ringing"));
      this.js("$('answer').click()");
      this.wait(300, () -> Comms.get().callState() == Comms.CallState.ACTIVE);
      this.ctx.waitTicks(40);
      this.check("called on the computer nothing real comes on", !r.microphone() && !r.camera());
      this.ctx.runOnClient(mc -> Comms.get().hangUp());
      this.wait(100, () -> Comms.get().callState() == Comms.CallState.IDLE);
      this.ctx.waitTicks(20);
   }

   /** Back leaves an app first, and then the phone itself. */
   private void leaving() {
      this.ctx.waitTicks(20);
      this.ctx.runOnClient(mc -> PhoneRenderer.os().openApp("calculator"));
      this.ctx.waitTicks(20);
      this.app("goBack()", false);
      this.ctx.waitTicks(20);
      this.check("back closes the app on the phone", this.ctx.computeOnClient(mc -> field(PhoneOS.class, PhoneRenderer.os(), "open") == null) && this.app("document.getElementById('phone').hidden", false).equals("false"));
      this.app("goBack()", false);
      this.check("on the home screen back leaves the phone", this.wait(40, () -> this.app("document.getElementById('home').hidden+' '+document.getElementById('phone').hidden", false).equals("false true")));
      this.check("and one more leaves the app", this.app("goBack()", false).equals("false"));
      this.check("the first page has a button to call", this.app("document.querySelectorAll('.game .call').length", false).equals("1"));
   }

   private static String key() {
      return ((dev.ossphone.comms.Identity)field(Comms.class, Comms.get(), "identity")).publicKey();
   }
}
