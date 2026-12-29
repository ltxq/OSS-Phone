package dev.ossphone.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import com.sun.net.httpserver.HttpServer;
import dev.ossphone.OssPhone;
import dev.ossphone.comms.Comms;
import dev.ossphone.comms.LocalHttp;
import dev.ossphone.comms.Remote;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.render.PhoneRenderer;
import dev.ossphone.tiktok.web.WebEngine;
import dev.ossphone.tiktok.web.WebPage;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/**
 * The app of OSS Link for a real phone, its page opened in a browser: pairing, screen, touch, typing, and a call on it.
 * OSSLINK_APP is the folder of that page (remote/web in OSS Link). RELAY=1, with OSS Link in the game and its calls-port
 * and calls-address set: everything has to go through that, as if the two could not reach each other.
 */
public class RemoteTest extends CallTest {
   private static final boolean RELAY = System.getenv("RELAY") != null;
   private WebPage app;

   @Override
   public void runTest(ClientGameTestContext context) {
      this.ctx = context;
      context.getInput().resizeWindow(1280, 720);
      String folder = System.getenv("OSSLINK_APP");
      if (folder == null) {
         OssPhone.LOGGER.info("[PHONETEST] RemoteTest needs OSSLINK_APP");
         return;
      }

      try (TestSingleplayerContext world = context.worldBuilder().create()) {
         world.getConnection().waitForChunksRender();
         world.getServer().runCommand("time set noon");
         this.look(20.0F, 5.0F);
         this.key(InputConstants.KEY_Y, 40);
         this.unlock();
         this.check("the phone is online", this.wait(600, () -> Comms.get().net() == Comms.Net.ONLINE));
         this.run(serve(Path.of(folder)));
      } catch (Exception e) {
         this.check("no exception: " + e, false);
      }
   }

   private static String serve(Path folder) throws java.io.IOException {
      HttpServer s = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
      s.createContext("/", x -> {
         Path f = folder.resolve(x.getRequestURI().getPath().substring(1)).normalize();
         byte[] b = f.startsWith(folder) && Files.isRegularFile(f) ? Files.readAllBytes(f) : null;
         String name = f.getFileName().toString();
         x.getResponseHeaders().add("Content-Type", name.endsWith("html") ? "text/html" : name.endsWith("css") ? "text/css" : "text/javascript");
         x.sendResponseHeaders(b == null ? 404 : 200, b == null ? -1 : b.length);
         if (b != null) {
            x.getResponseBody().write(b);
         }

         x.close();
      });
      LocalHttp.start(s);
      return "http://127.0.0.1:" + s.getAddress().getPort() + "/index.html";
   }

   protected String app(String code, boolean async) {
      try {
         String all = async ? "(async()=>{try{return String(await (" + code + "))}catch(e){return 'error '+e}})()" : "String((()=>{try{return " + code + "}catch(e){return 'error '+e}})())";
         return String.valueOf(this.app.evalString(all).get(8, TimeUnit.SECONDS));
      } catch (Exception e) {
         return "failed: " + e;
      }
   }

   protected void open(String url) {
      WebEngine engine = (WebEngine)field(Comms.class, Comms.get(), "engine");
      this.app = engine.createPage(new WebPage.Options("remoteapp", 400, 860, 1.0, WebPage.Format.JPEG, 10, "", url));
      this.app.setFrameRate(1);
      this.ctx.waitTicks(30);
      if (RELAY) {
         this.app.eval(only((com.google.gson.JsonObject)field(Comms.class, Comms.get(), "between")));
      }

      // No real microphone and no real camera: a tone and a green picture.
      // Nor is the app's page a page of the game.
      this.app.eval("window.__dsSend=undefined;navigator.mediaDevices.getUserMedia=async(w)=>{if(w.audio){const a=new AudioContext(),o=a.createOscillator(),g=a.createGain(),d=a.createMediaStreamDestination();o.frequency.value=880;g.gain.value=0.3;o.connect(g);g.connect(d);o.start();return d.stream}"
         + "const c=document.createElement('canvas');c.width=720;c.height=1280;const x=c.getContext('2d');let n=0;setInterval(()=>{x.fillStyle='rgb(0,200,0)';x.fillRect(0,0,720,1280);x.fillStyle='#fff';x.fillRect((n+=9)%700,20,20,20)},33);return c.captureStream(30)}");
   }

   /** Connections of a page go by way of this server only. */
   private static String only(com.google.gson.JsonObject server) {
      return "(()=>{const R=RTCPeerConnection;window.RTCPeerConnection=function(c,...a){return new R({...c,iceServers:[" + server + "],iceTransportPolicy:'relay'},...a)};window.RTCPeerConnection.prototype=R.prototype})()";
   }

   protected void finger(String kind, float x, float y) {
      this.app("(()=>{const s=ossLink.view(),v={videoWidth:s.videoWidth||s.width,videoHeight:s.videoHeight||s.height},r=s.getBoundingClientRect(),k=Math.min(r.width/v.videoWidth,r.height/v.videoHeight);document.getElementById('screen').dispatchEvent(new PointerEvent('pointer" + kind + "',{pointerId:1,bubbles:true,clientX:r.left+(r.width-v.videoWidth*k)/2+"
         + x / PhoneOS.W + "*v.videoWidth*k,clientY:r.top+(r.height-v.videoHeight*k)/2+" + y / PhoneOS.H + "*v.videoHeight*k}))})()", false);
   }

   private void touch(float x, float y) {
      this.finger("down", x, y);
      this.finger("up", x, y);
      this.ctx.waitTicks(15);
   }

   /** From a finger on the app to the picture that shows it, on both ways the screen can go. */
   private void speed() {
      this.ctx.runOnClient(mc -> PhoneRenderer.os().openApp("calculator"));
      this.ctx.waitTicks(40);
      this.check("the screen goes straight", this.wait(60, () -> this.app("ossLink.state().straight", false).equals("true")));
      int[] straight = this.taps();
      this.app("ossLink.video()", false);
      this.check("or as a video, if that fails", this.wait(100, () -> this.app("ossLink.state().straight+' '+ossLink.view().videoWidth", false).equals("false 640")));
      this.ctx.waitTicks(60);
      int[] video = this.taps();
      OssPhone.LOGGER.info("[PHONETEST] touch to picture: straight {} ms, {} pictures a second; video {} ms, {} a second", straight[0], straight[1], video[0], video[1]);
      this.check("straight is quick: " + straight[0] + " ms", straight[0] < 120);
      this.app("ossLink.again()", false);
      this.check("connected anew, straight again", this.wait(300, () -> this.app("ossLink.state().straight", false).equals("true")));
      this.ctx.runOnClient(mc -> PhoneRenderer.os().goHome());
      this.ctx.waitTicks(20);
   }

   /** Middle of ten taps on a key of the calculator, and the pictures in a second while a page is dragged. */
   private int[] taps() {
      this.app("(window.felt='',(async()=>{const s=document.getElementById('screen'),c=document.createElement('canvas');c.width=64;c.height=136;const g=c.getContext('2d',{willReadFrequently:true}),q=()=>{g.drawImage(ossLink.view(),0,0,64,136);return g.getImageData(0,60,64,70).data},z=(ms)=>new Promise(r=>setTimeout(r,ms)),r=s.getBoundingClientRect(),"
         + "p=(k,y)=>s.dispatchEvent(new PointerEvent('pointer'+k,{pointerId:1,clientX:r.left+r.width*.4,clientY:r.top+r.height*y})),d=(a,b)=>{let n=0;for(let i=0;i<a.length;i+=4)n+=Math.abs(a[i]-b[i])>24;return n};"
         + "const all=[];for(let k=0;k<10;k++){await z(350);const a=q(),t=performance.now();p('down',.66);while(performance.now()-t<1500&&d(a,q())<4)await z(2);all.push(Math.round(performance.now()-t));p('up',.66)}"
         + "all.sort((a,b)=>a-b);window.felt=all.join(' ')})(),1)", false);
      this.check("ten taps are seen", this.wait(400, () -> !this.app("window.felt", false).isEmpty()));
      String all = this.app("window.felt", false);
      OssPhone.LOGGER.info("[PHONETEST] taps: {}", all);
      // A page that moves all the time.
      this.ctx.runOnClient(mc -> PhoneRenderer.os().openApp("settings"));
      this.ctx.waitTicks(20);
      String count = "(async()=>{let n=0;(await ossLink.state().pc.getStats()).forEach(x=>{if(x.type==='inbound-rtp'&&x.kind==='video')n=x.framesDecoded});return ossLink.state().straight?ossLink.state().shown:n})()";
      int before = Integer.parseInt(this.app(count, true));
      // When each picture is drawn, to see how evenly they come.
      this.app("(window.shows=[],window.comes=[],1)", false);
      long t = System.nanoTime();
      this.app("(async()=>{const s=document.getElementById('screen'),r=s.getBoundingClientRect(),p=(k,y)=>s.dispatchEvent(new PointerEvent('pointer'+k,{pointerId:1,clientX:r.left+r.width/2,clientY:r.top+r.height*y}));p('down',.7);const b=performance.now();while(performance.now()-b<2000){p('move',.5+.25*Math.sin((performance.now()-b)/150));await new Promise(r=>setTimeout(r,8))}p('up',.5)})()", true);
      int fps = (int)Math.round((Integer.parseInt(this.app(count, true)) - before) * 1.0E9 / (System.nanoTime() - t));
      // Drawn in the game, arrived in the app, shown there; and how evenly the way from the one to the other goes.
      String even = "(()=>{const u=(n,g)=>{if(g.length<9)return n+' none; ';g.sort((a,b)=>a-b);const m=g.reduce((a,b)=>a+b,0)/g.length;return n+' '+g.length+': '+m.toFixed(1)+' ms, uneven by '+Math.sqrt(g.reduce((a,b)=>a+(b-m)**2,0)/g.length).toFixed(1)+', 5% '+g[g.length*.05|0].toFixed(1)+', 95% '+g[g.length*.95|0].toFixed(1)+', worst '+g.at(-1).toFixed(1)+'; '},"
         + "d=(a,k)=>a.slice(1).map((x,i)=>x[k]-a[i][k]),s=shows.filter(x=>x[0]!==undefined),c=comes;return u('drawn',d(s,0))+u('come',d(c,1))+u('shown',d(s,1))+u('way here',c.map(x=>x[1]-x[0]))+u('way to the eye',s.map(x=>x[1]-x[0]))})()";
      OssPhone.LOGGER.info("[PHONETEST] while a page is dragged: {}", this.app(even, false).replace("; ", "\n[PHONETEST] dragged "));
      this.ctx.runOnClient(mc -> PhoneRenderer.os().scroll(256.0F, 600.0F, 40.0));
      this.ctx.waitTicks(10);
      this.ctx.runOnClient(mc -> PhoneRenderer.os().openApp("calculator"));
      this.ctx.waitTicks(20);
      return new int[]{Integer.parseInt(all.split(" ")[5]), fps};
   }

   private void picture(String name) {
      String s = this.app("(()=>{const v=ossLink.view(),c=document.createElement('canvas');c.width=v.videoWidth||v.width;c.height=v.videoHeight||v.height;c.getContext('2d').drawImage(v,0,0);return c.toDataURL('image/png').split(',')[1]})()", false);
      try {
         Files.write(Files.createDirectories(Path.of("remote")).resolve(name + ".png"), java.util.Base64.getDecoder().decode(s));
      } catch (Exception e) {
         this.check("a picture of the app: " + e + " " + s.substring(0, Math.min(80, s.length())), false);
      }
   }

   /** How strong the voice is there. */
   private double loud(String stream) {
      return Double.parseDouble(this.app("(async()=>{const a=new AudioContext(),n=a.createAnalyser();n.fftSize=8192;a.createMediaStreamSource(" + stream + ").connect(n);await new Promise(r=>setTimeout(r,500));const d=new Float32Array(8192);n.getFloatTimeDomainData(d);let s=0;for(const v of d)s+=v*v;a.close();return Math.sqrt(s/8192).toFixed(5)})()", true));
   }

   /** The strongest tone in there, in Hz. */
   protected static String pitch(String stream) {
      return "(async()=>{const a=new AudioContext(),n=a.createAnalyser();n.fftSize=8192;a.createMediaStreamSource(" + stream + ").connect(n);await new Promise(r=>setTimeout(r,1200));const d=new Float32Array(n.frequencyBinCount);n.getFloatFrequencyData(d);let b=0;d.forEach((v,i)=>{if(v>d[b])b=i});const l=d[b];a.close();return l<-90?0:Math.round(b*a.sampleRate/8192)})()";
   }

   protected static boolean near(String hz, int want) {
      try {
         return Math.abs(Integer.parseInt(hz) - want) < 25;
      } catch (NumberFormatException e) {
         return false;
      }
   }

   protected void run(String url) throws Exception {
      Remote r = Comms.get().remote();
      if (RELAY) {
         this.check("the server of this game carries calls", this.wait(100, () -> Comms.get().callsThroughServer()));
         this.phonePage().eval(only((com.google.gson.JsonObject)field(Comms.class, Comms.get(), "between")));
      }

      this.check("it is off at first", !r.on());
      this.ctx.runOnClient(mc -> PhoneRenderer.os().openApp("settings"));
      this.ctx.waitTicks(40);
      java.lang.reflect.Field f = PhoneOS.class.getDeclaredField("open");
      f.setAccessible(true);
      Object entry = f.get(PhoneRenderer.os());
      java.lang.reflect.Method m = entry.getClass().getDeclaredMethod("app");
      m.setAccessible(true);
      Object settings = m.invoke(entry);
      java.lang.reflect.Field page = settings.getClass().getDeclaredField("page");
      page.setAccessible(true);
      page.set(settings, "remote");
      this.key(InputConstants.KEY_Z, 30);
      this.shot("remote_off");
      java.lang.reflect.Field pages = settings.getClass().getDeclaredField("remotePage");
      pages.setAccessible(true);
      java.lang.reflect.Field browser = pages.get(settings).getClass().getDeclaredField("browser");
      browser.setAccessible(true);
      // Not in the browser of whoever runs the test.
      String[] went = new String[1];
      browser.set(pages.get(settings), (java.util.function.Consumer<String>)u -> went[0] = u);
      this.tap(256.0F, 1005.0F);
      this.check("the link at the bottom leads to the app: " + went[0], "https://github.com/ltxq/OSS-Link/releases".equals(went[0]));
      this.tap(256.0F, 169.0F);
      this.check("a tap switches it on", r.on());
      this.check("it can be found", this.wait(400, r::reachable));
      this.ctx.waitTicks(10);
      this.shot("remote_on");
      this.tap(256.0F, 140.0F + 58.0F + 28.0F + 29.0F);
      this.ctx.waitTicks(10);
      String code = r.code();
      this.check("there is a code", code != null);
      this.shot("remote_code");
      Files.writeString(Files.createDirectories(Path.of("remote")).resolve("code.txt"), code);

      this.open(url);
      this.app("ossLink.pair(" + dev.ossphone.comms.Comms.class.getSimpleName().length() + "+'x')", false);
      this.check("something else is no code", !this.app("document.getElementById('says').textContent", false).isEmpty());
      long start = System.nanoTime();
      this.app("ossLink.pair('" + code + "')", false);
      this.check("the app is paired", this.wait(500, () -> r.devices().size() == 1 && r.connected(r.devices().get(0))));
      this.check("and has a picture", this.wait(300, () -> this.app("document.getElementById('wait').hidden&&(ossLink.view().videoWidth||ossLink.view().width)", false).equals("640")));
      OssPhone.LOGGER.info("[PHONETEST] from the code to the picture: {} ms", (System.nanoTime() - start) / 1_000_000L);
      this.check("the code is used up", r.code() == null);
      this.ctx.waitTicks(40);
      this.shot("remote_paired");
      this.picture("settings");
      OssPhone.LOGGER.info("[PHONETEST] way: {}", this.app("(async()=>{const s=await ossLink.state().pc.getStats();let o='';s.forEach(x=>{if(x.type==='candidate-pair'&&x.nominated){const l=s.get(x.localCandidateId),r=s.get(x.remoteCandidateId);o=l.candidateType+' '+l.address+' > '+r.candidateType+' '+(r.address||'hidden')}if(x.type==='remote-candidate')o+=' | '+x.candidateType+':'+String(x.address).replace(/[0-9a-f-]{20,}/,'name')});return o})()", true));

      // The phone is put away in the game and still used from outside.
      this.ctx.runOnClient(mc -> {
         dev.ossphone.mc.Mc.setScreen(null);
         PhoneRenderer.os().goHome();
         PhoneRenderer.state().putAway();
      });
      this.ctx.waitTicks(40);
      this.picture("home_put_away");
      this.ctx.runOnClient(mc -> PhoneRenderer.os().lock());
      this.ctx.waitTicks(20);
      this.picture("locked");
      this.finger("down", 256.0F, 1070.0F);
      for (int i = 1; i <= 8; i++) {
         this.finger("move", 256.0F, 1070.0F - i * 90.0F);
         this.ctx.waitTicks(1);
      }

      this.finger("up", 256.0F, 300.0F);
      this.ctx.waitTicks(30);
      this.check("a swipe on the real phone unlocks", !PhoneRenderer.os().locked());
      this.speed();
      if (System.getenv("SPEED") != null) {
         return;
      }

      this.check("while it is put away in the game", this.ctx.computeOnClient(mc -> !PhoneRenderer.state().held()));
      // Typing.
      this.ctx.runOnClient(mc -> PhoneRenderer.os().openApp("settings"));
      this.ctx.waitTicks(30);
      page.set(settings, "main");
      this.ctx.waitTicks(10);
      this.touch(256.0F, 194.0F);
      this.check("the keyboard comes up", this.wait(60, () -> this.app("!document.getElementById('keys').hidden", false).equals("true")));
      String type = "(()=>{const f=document.getElementById('type');f.value%s;f.dispatchEvent(new Event('input'))})()";
      this.app(String.format(type, "+='มือถือจx'"), false);
      this.app(String.format(type, "=f.value.slice(0,-1)"), false);
      this.app(String.format(type, "+='ริง'"), false);
      java.lang.reflect.Field typed = settings.getClass().getDeclaredField("typed");
      typed.setAccessible(true);
      this.check("Thai is typed, and a mistake corrected", this.wait(40, () -> {
         try {
            return "มือถือจริง".equals(typed.get(settings));
         } catch (IllegalAccessException e) {
            return false;
         }
      }));
      this.ctx.waitTicks(10);
      this.picture("typed");
      this.app("goBack()", false);
      this.ctx.waitTicks(20);
      this.check("back is back", !(Boolean)field(settings.getClass(), settings, "searching"));

      if (RELAY) {
         String way = this.app("(async()=>{const s=await ossLink.state().pc.getStats();let o='';s.forEach(x=>{if(x.type==='candidate-pair'&&x.nominated)o=s.get(x.localCandidateId).candidateType+'>'+s.get(x.remoteCandidateId).candidateType});return o})()", true);
         this.check("all of it went through the server: " + way, way.equals("relay>relay"));
         return;
      }

      // Again without a code, after the app was closed.
      this.app.close();
      this.check("the game notices that the app is gone", this.wait(500, () -> !r.anyConnected()));
      this.open(url);
      this.check("the app finds the game again by itself", this.wait(500, r::anyConnected));
      this.wait(200, () -> this.app("document.getElementById('wait').hidden", false).equals("true"));
      this.calling(r);

      this.ctx.runOnClient(mc -> r.forget(r.devices().get(0)));
      this.check("a phone that is removed is out", this.wait(100, () -> !r.anyConnected()) && this.wait(100, () -> this.app("document.getElementById('phone').hidden", false).equals("true")));
      this.app("(document.querySelector('.game button').click(),1)", false);
      this.ctx.waitTicks(100);
      this.check("and stays out", !r.anyConnected() && this.app("document.getElementById('says').textContent.length>5", false).equals("true"));
      this.ctx.runOnClient(mc -> r.setOn(false));
      this.check("off is off", this.wait(60, () -> !r.reachable()));
   }

   protected void friendComes() {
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
      this.check("a friend is online", this.wait(400, () -> this.js("$('status').textContent").startsWith("online")));
      this.js("$('connect').click()");
      this.check("and linked", this.wait(300, () -> this.js("$('log').textContent").contains("VERIFIED")));
   }

   private void calling(Remote r) {
      this.friendComes();
      this.ctx.waitTicks(20);
      this.ring(false);
      this.check("the app knows that it rings", this.wait(40, () -> this.app("ossLink.state().call", false).equals("ringing")));
      this.picture("ringing");
      this.ctx.runOnClient(mc -> Comms.get().answer());
      this.check("the call is on", this.wait(200, () -> Comms.get().callState() == Comms.CallState.ACTIVE));
      this.check("the app offers to talk there", this.wait(40, () -> this.app("!document.getElementById('bar').hidden", false).equals("true")));
      this.check("but nothing real is on by itself", !r.microphone() && !r.camera());
      this.app("(document.getElementById('mic').click(),1)", false);
      this.check("talking on the real phone", this.wait(60, r::microphone));
      this.ctx.waitTicks(40);
      String them = this.friend(pitch("document.getElementById('voice').srcObject"));
      this.check("the friend hears the real phone: " + them + " Hz", near(them, 880));
      String me = this.app(pitch("document.getElementById('ear').srcObject"), true);
      double as = this.loud("ossLink.voice()");
      double heard = this.loud("document.getElementById('ear').srcObject");
      this.check("a quiet voice is a lot louder there: " + as + " to " + heard, as > 0 && heard > as * 2 && heard < 0.75);
      this.check("and there is no volume to set", this.app("document.querySelectorAll('input[type=range]').length", false).equals("0"));
      this.check("nothing lies on the picture", this.app("(()=>{const b=document.getElementById('bar').getBoundingClientRect(),s=document.getElementById('screen').getBoundingClientRect(),o=document.getElementById('over').getBoundingClientRect();return b.height>30&&s.bottom<=b.top+1&&b.bottom<=innerHeight+1&&o.right<=innerWidth&&o.height>30})()", false).equals("true"));
      this.picture("in_a_call");
      this.check("the real phone hears the friend: " + me + " Hz", near(me, 330));
      this.check("the computer is silent meanwhile", js(this.phonePage(), "document.getElementById('voice').muted").equals("true"));

      this.app("(document.getElementById('cam').click(),1)", false);
      this.check("the real camera is on", this.wait(60, () -> r.camera() && Comms.get().cameraOn()));
      this.check("the friend sees it", this.wait(200, () -> this.green()));
      this.ctx.waitTicks(20);
      this.key(InputConstants.KEY_Y, 40);
      this.shot("remote_real_camera");
      this.key(InputConstants.KEY_Y, 30);
      this.ctx.runOnClient(mc -> Comms.get().setCamera(false));
      this.check("the camera switched off in the game is off there too", this.wait(60, () -> !r.camera() && this.app("document.getElementById('cam').className", false).isEmpty()));
      this.ctx.runOnClient(mc -> Comms.get().setCamera(true));
      this.check("then my player is seen again", this.wait(200, () -> !this.green()));

      this.app("(document.getElementById('mic').click(),1)", false);
      this.check("back to the computer", this.wait(60, () -> !r.microphone() && js(this.phonePage(), "document.getElementById('voice').muted").equals("false")));
      this.ctx.waitTicks(40);
      them = this.friend(pitch("document.getElementById('voice').srcObject"));
      this.check("the friend hears the computer again: " + them + " Hz", near(them, 440));
      this.app("(document.getElementById('mic').click(),1)", false);
      this.wait(60, r::microphone);
      this.app("(document.getElementById('over').click(),1)", false);
      this.check("the red button in the app ends the call", this.wait(200, () -> Comms.get().callState() == Comms.CallState.IDLE));
      this.check("and nothing real is on any more", this.wait(60, () -> !r.microphone() && this.app("document.getElementById('mic').className", false).isEmpty()));
      this.ctx.waitTicks(20);
   }

   protected String friend(String code) {
      try {
         return String.valueOf(this.tester.evalString("(async()=>{try{return String(await (" + code + "))}catch(e){return 'error '+e}})()").get(8, TimeUnit.SECONDS));
      } catch (Exception e) {
         return "failed: " + e;
      }
   }

   protected boolean green() {
      return this.js("(()=>{const v=document.getElementById('remote'),c=document.createElement('canvas');c.width=c.height=8;const g=c.getContext('2d');g.drawImage(v,0,v.videoHeight/2,v.videoWidth,v.videoHeight/4,0,0,8,8);const d=g.getImageData(4,4,1,1).data;return d[1]>140&&d[0]<70&&d[2]<70})()").equals("true");
   }
}
