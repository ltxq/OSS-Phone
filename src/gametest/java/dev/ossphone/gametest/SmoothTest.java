package dev.ossphone.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.OssConfig;
import dev.ossphone.OssPhone;
import dev.ossphone.camera.Clips;
import dev.ossphone.comms.Comms;
import dev.ossphone.comms.LocalHttp;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.render.PhoneRenderer;
import dev.ossphone.render.SelfieCam;
import dev.ossphone.tiktok.web.WebEngine;
import dev.ossphone.tiktok.web.WebPage;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/** How evenly the pictures come while the player walks and turns: the game's own, those of a video and those of a call. */
public final class SmoothTest extends CallTest {
   private static final int SECS = 6;
   private volatile List<Long> frames;
   private volatile List<Long> costs;

   private void log(String what, Object... with) {
      OssPhone.LOGGER.info("[PHONETEST] {}", String.format(Locale.ROOT, what, with));
   }

   /** Times from one to the next, in milliseconds. */
   private static String gaps(List<Double> at) {
      if (at.size() < 3) {
         return "only " + at.size();
      }

      double[] d = new double[at.size() - 1];
      for (int i = 0; i < d.length; i++) {
         d[i] = at.get(i + 1) - at.get(i);
      }

      double mean = Arrays.stream(d).average().orElse(0);
      double off = Math.sqrt(Arrays.stream(d).map(x -> (x - mean) * (x - mean)).average().orElse(0));
      Arrays.sort(d);
      return String.format(Locale.ROOT, "%.1f a second, every %.1f ms (uneven by %.1f), 95%% %.1f, 99%% %.1f, worst %.1f", 1000 / mean, d[d.length / 2], off, d[(int)(d.length * 0.95)], d[(int)(d.length * 0.99)], d[d.length - 1]);
   }

   private static List<Double> ms(List<Long> nanos) {
      return new ArrayList<>(nanos).stream().map(x -> x / 1.0E6).toList();
   }

   /** Every frame of the game with the phone in it goes through here. */
   private void watchFrames() {
      try {
         Field f = PhoneRenderer.class.getDeclaredField("beforePhone");
         f.setAccessible(true);
         Runnable was = (Runnable)f.get(null);
         PhoneRenderer.setBeforePhone(() -> {
            long t = System.nanoTime();
            was.run();
            List<Long> a = this.frames;
            List<Long> c = this.costs;
            if (a != null && c != null) {
               a.add(t);
               c.add(System.nanoTime() - t);
            }
         });
      } catch (ReflectiveOperationException e) {
         throw new IllegalStateException(e);
      }
   }

   /** Walks in a circle for so long. */
   private void walk(int ticks) {
      for (int i = 0; i < ticks; i++) {
         this.ctx.runOnClient(mc -> {
            mc.options.keyUp.setDown(true);
            mc.player.setYRot(mc.player.getYRot() + 4.0F);
         });
         this.ctx.waitTick();
      }
   }

   private static long[] rubbish() {
      long n = 0L;
      long ms = 0L;
      for (var gc : java.lang.management.ManagementFactory.getGarbageCollectorMXBeans()) {
         if (!gc.getName().contains("Concurrent") && !gc.getName().contains("Cycles")) {
            n += gc.getCollectionCount();
            ms += gc.getCollectionTime();
         }
      }

      return new long[]{n, ms};
   }

   private void game(String what, Runnable during) {
      var os = (com.sun.management.OperatingSystemMXBean)java.lang.management.ManagementFactory.getOperatingSystemMXBean();
      os.getCpuLoad();
      long[] gc = rubbish();
      long own = os.getProcessCpuTime();
      this.costs = new ArrayList<>();
      this.frames = new ArrayList<>();
      during.run();
      List<Long> a = this.frames;
      List<Long> c = this.costs;
      this.frames = null;
      long[] after = rubbish();
      this.log("%s: %d times stopped to tidy the memory, %d ms; computer %.0f%% busy, the game takes %.1f cores", what, after[0] - gc[0], after[1] - gc[1], os.getCpuLoad() * 100.0, (os.getProcessCpuTime() - own) / 1.0E9 / SECS);
      // Where in time the long ones are: at the beginning, all along, or all at once.
      double[] when = ms(a).stream().mapToDouble(x -> x).toArray();
      StringBuilder slow = new StringBuilder();
      for (int i = 1; i < when.length; i++) {
         if (when[i] - when[i - 1] > 16.0) {
            slow.append(String.format(java.util.Locale.ROOT, " %.1fs:%.0f", (when[i] - when[0]) / 1000.0, when[i] - when[i - 1]));
         }
      }

      this.log("%s: long ones at%s", what, slow);
      double[] cost = c.stream().mapToDouble(x -> x / 1.0E6).sorted().toArray();
      this.log("%s: the game %s; the camera's part of a frame 95%% %.2f ms, worst %.2f", what, gaps(ms(a)), cost.length == 0 ? -1 : cost[(int)(cost.length * 0.95)], cost.length == 0 ? -1 : cost[cost.length - 1]);
   }

   @Override
   public void runTest(ClientGameTestContext context) {
      this.ctx = context;
      context.getInput().resizeWindow(1280, 720);
      try (TestSingleplayerContext world = context.worldBuilder().create()) {
         world.getConnection().waitForChunksRender();
         world.getServer().runCommand("time set noon");
         for (int i = 0; i < 12; i++) {
            double r = i * Math.PI / 6;
            world.getServer().runCommand("execute at @p run fill ~" + Math.round(Math.cos(r) * 14) + " ~ ~" + Math.round(Math.sin(r) * 14) + " ~" + Math.round(Math.cos(r) * 14) + " ~6 ~" + Math.round(Math.sin(r) * 14) + " minecraft:" + (i % 2 == 0 ? "bricks" : "bookshelf"));
         }

         String most = System.getenv("SMOOTH_FPS");
         if (most != null) {
            context.runOnClient(mc -> {
               mc.options.enableVsync().set(false);
               mc.options.framerateLimit().set(Integer.parseInt(most));
            });
         }

         this.watchFrames();
         context.runOnClient(mc -> OssConfig.get().setAlerts(0));
         this.key(InputConstants.KEY_Y, 40);
         context.runOnClient(mc -> PhoneRenderer.os().goHome());
         this.unlock();
         Comms.get().wake();
         this.check("the page is there", this.wait(400, () -> Comms.get().pageReady()));
         this.walk(20);
         this.game("walking only", () -> this.walk(SECS * 20));
         String only = System.getenv("SMOOTH");
         if (only == null || only.isEmpty() || only.contains("clip")) {
            this.clip();
         }

         if (only == null || only.isEmpty() || only.contains("call")) {
            this.call();
         }

         context.runOnClient(mc -> mc.options.keyUp.setDown(false));
      }
   }

   private void clip() {
      this.app("camera");
      this.tap(PhoneOS.W * 0.5F + 0.0F, 868.0F);
      this.ctx.waitTicks(20);
      this.tap(PhoneOS.W * 0.5F - 90.0F, 868.0F);
      this.ctx.waitTicks(20);
      this.game("camera open", () -> this.walk(SECS * 20));
      Path before = Clips.get().saved();
      this.tap(PhoneOS.W * 0.5F, 960.0F);
      this.check("it records", this.wait(20, () -> Clips.get().state() == Clips.State.RECORDING));
      this.game("recording", () -> this.walk(SECS * 20));
      this.shot("smooth_recording");
      this.ctx.runOnClient(mc -> Clips.get().stop());
      this.check("a video is saved", this.wait(300, () -> Clips.get().state() == Clips.State.IDLE && Clips.get().saved() != null && Clips.get().saved() != before));
      try {
         Path to = Path.of("taken").toAbsolutePath();
         Files.createDirectories(to);
         Files.copy(Clips.get().saved(), to.resolve("smooth.mp4"), StandardCopyOption.REPLACE_EXISTING);
         this.log("clip at %s", to.resolve("smooth.mp4"));
      } catch (Exception e) {
         this.check("the video can be copied: " + e, false);
      }

      // Played on the phone: how evenly its pictures change.
      List<Double> played = new ArrayList<>();
      var player = dev.ossphone.camera.ClipPlayer.get();
      this.ctx.runOnClient(mc -> player.play(Clips.get().saved()));
      this.check("it plays", this.wait(100, () -> player.picture() != null));
      long until = System.nanoTime() + 5_000_000_000L;
      Object last = null;
      while (System.nanoTime() < until) {
         Object now = player.picture();
         if (now != last) {
            last = now;
            played.add(System.nanoTime() / 1.0E6);
         }

         try {
            Thread.sleep(1L);
         } catch (InterruptedException e) {
            break;
         }
      }

      this.log("played %s", gaps(played));
      this.ctx.runOnClient(mc -> player.stop());
      this.key(InputConstants.KEY_ESCAPE, 10);
      this.ctx.runOnClient(mc -> PhoneRenderer.os().goHome());
   }

   private static int[] few(BufferedImage b) {
      int[] out = new int[b.getWidth() / 8 * (b.getHeight() / 8)];
      int k = 0;
      for (int y = 0; y + 8 <= b.getHeight(); y += 8) {
         for (int x = 0; x + 8 <= b.getWidth(); x += 8) {
            out[k++] = b.getRGB(x, y);
         }
      }

      return out;
   }

   /** The pictures made for a call: how evenly, and how many are the same as the one before. */
   private void sending(String what) {
      List<Double> at = new ArrayList<>();
      List<int[]> seen = new ArrayList<>();
      List<Double> theirs = new ArrayList<>();
      boolean[] on = {true};
      Thread t = Thread.ofPlatform().daemon(true).start(() -> {
         Object last = null;
         long count = 0L;
         while (on[0]) {
            long c = Comms.get().remoteFrames();
            if (c != count) {
               count = c;
               theirs.add(System.nanoTime() / 1.0E6);
            }

            BufferedImage now = Comms.get().frontCamera() ? SelfieCam.latest() : Comms.get().localPreview();
            if (now != null && now != last) {
               last = now;
               at.add(System.nanoTime() / 1.0E6);
               seen.add(few(now));
            }

            java.util.concurrent.locks.LockSupport.parkNanos(1_000_000L);
         }
      });
      this.tester.eval("window.got=[];window.said=[];");
      this.game(what, () -> this.walk(SECS * 20));
      on[0] = false;
      try {
         t.join(1000);
      } catch (InterruptedException e) {
         throw new IllegalStateException(e);
      }

      int same = 0;
      for (int i = 1; i < seen.size(); i++) {
         if (Arrays.equals(seen.get(i), seen.get(i - 1))) {
            same++;
         }
      }

      this.log("%s: made %s; %d of %d the same as the one before", what, gaps(at), same, seen.size());
      String got = this.js("window.got.map((x)=>x.toFixed(1)).join(' ')");
      this.log("%s: they get %s", what, gaps(Arrays.stream(got.split(" ")).filter(s -> s.matches("[0-9.]+")).map(Double::valueOf).toList()));
      String said = this.js("window.said.map((x)=>x.toFixed(1)).join(' ')");
      this.log("%s: and these say they were taken %s", what, gaps(Arrays.stream(said.split(" ")).filter(s -> s.matches("[0-9.]+")).map(Double::valueOf).toList()));
      this.log("%s: theirs are shown %s", what, gaps(theirs));
      this.shot("smooth_" + what.replace(' ', '_'));
   }

   private void call() {
      this.check("the phone is online", this.wait(400, () -> Comms.get().net() == Comms.Net.ONLINE));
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
         return;
      }

      this.ring(true);
      this.ctx.runOnClient(mc -> Comms.get().answer());
      this.check("the call is on", this.wait(200, () -> Comms.get().callState() == Comms.CallState.ACTIVE));
      this.check("they get a picture", this.wait(300, () -> !this.js("$('remote').videoWidth").equals("0")));
      this.tester.eval("(async()=>{window.got=[];window.said=[];const r=new MediaStreamTrackProcessor({track:$('remote').srcObject.getVideoTracks()[0]}).readable.getReader();for(;;){const {done,value}=await r.read();if(done)return;window.said.push(value.timestamp/1000);value.close();window.got.push(performance.now());}})()");
      for (boolean blur : new boolean[]{true, false}) {
         this.ctx.runOnClient(mc -> OssConfig.get().setBlurBackground(blur));
         this.walk(80);
         this.sending(blur ? "front blurred" : "front sharp");
      }

      this.ctx.runOnClient(mc -> {
         OssConfig.get().setBlurBackground(true);
         Comms.get().flipCamera();
      });
      this.walk(60);
      this.sending("back");
      this.ctx.runOnClient(mc -> Comms.get().hangUp());
      this.wait(200, () -> Comms.get().callState() == Comms.CallState.IDLE);
      this.ctx.runOnClient(mc -> this.tester.close());
   }
}
