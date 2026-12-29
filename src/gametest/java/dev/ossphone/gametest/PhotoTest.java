package dev.ossphone.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.OssPhone;
import dev.ossphone.air.AirInbox;
import dev.ossphone.air.AirItem;
import dev.ossphone.comms.Comms;
import dev.ossphone.comms.CommsStore;
import dev.ossphone.comms.LocalHttp;
import dev.ossphone.os.Device;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.apps.MessagesApp;
import dev.ossphone.render.PhoneRenderer;
import dev.ossphone.tiktok.web.WebEngine;
import dev.ossphone.tiktok.web.WebPage;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.function.Consumer;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/** Pictures: from the computer into the phone, both ways in a chat; and a call ends with the world. */
public final class PhotoTest extends CallTest {
   private volatile List<Path> picked = List.of();

   @Override
   public void runTest(ClientGameTestContext context) {
      this.ctx = context;
      context.getInput().resizeWindow(1280, 720);
      try {
         this.pictures();
      } catch (Exception e) {
         throw new IllegalStateException(e);
      }
   }

   private static Path make(Path dir, String name, String kind, int w, int h, boolean noise) throws Exception {
      BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = img.createGraphics();
      g.setPaint(new GradientPaint(0, 0, new Color(255, 120, 60), w, h, new Color(40, 90, 220)));
      g.fillRect(0, 0, w, h);
      g.setColor(Color.WHITE);
      g.fillOval(w / 4, h / 4, w / 2, h / 2);
      g.dispose();
      if (noise) {
         Random r = new Random(5);
         for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
               img.setRGB(x, y, img.getRGB(x, y) ^ r.nextInt(64) * 0x010101);
            }
         }
      }

      Path f = dir.resolve(name + "." + kind);
      ImageIO.write(img, kind, f.toFile());
      return f;
   }

   private long count(String prefix) throws Exception {
      Path dir = this.ctx.computeOnClient(mc -> Device.get().photoDir());
      if (!Files.isDirectory(dir)) {
         return 0L;
      }

      try (var s = Files.list(dir)) {
         return s.filter(p -> p.getFileName().toString().startsWith(prefix)).count();
      }
   }

   private List<CommsStore.Message> chat() {
      return Comms.get().store().messages(this.other);
   }

   private boolean delivered(int n) {
      List<CommsStore.Message> c = this.chat();
      return c.size() == n && c.getLast().mine && c.getLast().photo != null && c.getLast().status == CommsStore.DELIVERED;
   }

   private void pictures() throws Exception {
      Path dir = Files.createTempDirectory("ossphone-pictures");
      Path png = make(dir, "wide", "png", 1600, 900, false);
      Path bmp = make(dir, "old", "bmp", 400, 600, false);
      Path big = make(dir, "big", "png", 2600, 1800, true);
      Path bad = Files.writeString(dir.resolve("bad.png"), "not a picture");
      Device real = Device.get();
      // The computer's own window cannot be clicked from here: everything after the choice is real.
      Device.set((Device)Proxy.newProxyInstance(Device.class.getClassLoader(), new Class<?>[]{Device.class}, (p, m, a) -> {
         if (m.getName().equals("pickFiles")) {
            @SuppressWarnings("unchecked")
            Consumer<List<Path>> done = (Consumer<List<Path>>)a[2];
            Thread.ofVirtual().start(() -> done.accept(this.picked));
            return null;
         }

         try {
            return m.invoke(real, a);
         } catch (InvocationTargetException e) {
            throw e.getCause();
         }
      }));
      this.ctx.runOnClient(mc -> dev.ossphone.OssConfig.get().setAlerts(0));
      try (TestSingleplayerContext world = this.ctx.worldBuilder().create()) {
         world.getConnection().waitForChunksRender();
         world.getServer().runCommand("time set noon");
         this.key(InputConstants.KEY_Y, 40);
         this.ctx.runOnClient(mc -> PhoneRenderer.os().goHome());
         this.unlock();
         this.app("photos");
         this.key(InputConstants.KEY_Z, 30);
         long before = count("photo_");
         this.picked = List.of(png, bmp);
         this.tap(PhoneOS.W - 100.0F, 114.0F);
         this.ctx.waitTicks(40);
         this.check("two pictures of the computer are in Photos", count("photo_") == before + 2);
         this.shot("photos_added");
         this.picked = List.of(bad);
         this.tap(PhoneOS.W - 100.0F, 114.0F);
         this.ctx.waitTicks(20);
         this.check("a broken file is not added", count("photo_") == before + 2);
         this.shot("photos_bad");

         Method bytes = AirItem.class.getDeclaredMethod("bytes");
         bytes.setAccessible(true);
         byte[] air = (byte[])bytes.invoke(AirItem.photo(big));
         this.check("Air makes " + Files.size(big) / 1024 + " KB into " + air.length / 1024 + " KB", air.length < Files.size(big) / 2);
         this.check("and it is a picture for the other phone", this.ctx.computeOnClient(mc -> AirInbox.keep(null, null, AirItem.Kind.PHOTO, air, "Alex")));

         dev.ossphone.comms.Comms.get().wake();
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
         // The second player's half of photos in a chat.
         this.tester.eval(SECOND);
         this.js("$('connect').click()");
         this.check("they are linked", this.wait(300, () -> this.js("$('log').textContent").contains("VERIFIED")));
         this.ctx.waitTicks(20);

         // Air's own way to choose one (nobody is near: it has nobody to go to).
         this.ctx.runOnClient(mc -> PhoneRenderer.os().goHome());
         this.ctx.waitTicks(20);
         this.app("air");
         this.ctx.waitTicks(20);
         this.ctx.runOnClient(mc -> {
            try {
               Object open = field(PhoneOS.class, PhoneRenderer.os(), "open");
               Method app = open.getClass().getDeclaredMethod("app");
               app.setAccessible(true);
               Object air2 = app.invoke(open);
               Method pick = air2.getClass().getDeclaredMethod("pick", AirItem.Kind.class);
               pick.setAccessible(true);
               pick.invoke(air2, AirItem.Kind.PHOTO);
            } catch (ReflectiveOperationException e) {
               throw new IllegalStateException(e);
            }
         });
         this.ctx.waitTicks(20);
         this.shot("air_choose");
         long had = this.count("photo_");
         this.picked = List.of(png);
         this.tap(85.0F, 310.0F);
         this.ctx.waitTicks(30);
         this.check("Air takes one from the computer", this.count("photo_") == had + 1);

         this.ctx.runOnClient(mc -> {
            MessagesApp.openThread(this.other);
            PhoneRenderer.os().goHome();
         });
         this.ctx.waitTicks(20);
         this.app("messages");
         this.ctx.waitTicks(20);
         this.shot("chat_empty");
         this.tap(36.0F, 998.0F);
         this.ctx.waitTicks(30);
         this.shot("chat_choose");
         this.tap(256.0F, 560.0F);
         this.check("a photo of the phone gets to the other player", this.wait(400, () -> this.delivered(1)));
         this.check("as it was sent: " + this.js("__got[0]"), this.js("__got[0]").startsWith("intact"));

         this.picked = List.of(big);
         this.tap(36.0F, 998.0F);
         this.ctx.waitTicks(10);
         long t = System.currentTimeMillis();
         this.tap(85.0F, 560.0F);
         this.check("one straight from the computer too", this.wait(600, () -> this.delivered(2)));
         this.check("as it was sent, " + (System.currentTimeMillis() - t) + " ms: " + this.js("__got[1]"), this.js("__got[1]").startsWith("intact"));
         this.shot("chat_sent");

         this.heard.clear();
         this.js("__send(0)");
         this.check("a photo of theirs arrives", this.wait(400, () -> this.chat().size() == 3 && this.chat().getLast().photo.here));
         this.check("they learn that it is here", this.wait(60, () -> this.js("__acks").equals("1")));
         this.ctx.waitTicks(20);
         this.shot("chat_received");
         long saved = count("chat_");
         this.tap(120.0F, 860.0F);
         this.ctx.waitTicks(20);
         this.shot("chat_viewer");
         this.tap(256.0F, 984.0F);
         this.ctx.waitTicks(20);
         this.check("it can be kept in Photos", count("chat_") == saved + 1);
         this.shot("chat_saved");
         this.key(InputConstants.KEY_ESCAPE, 10);

         this.js("__send(5)");
         this.ctx.waitTicks(60);
         this.shot("chat_half");
         this.check("a photo that stops half way is not shown as here", this.chat().size() == 4 && !this.chat().getLast().photo.here);
         this.check("and goes on by itself", this.wait(500, () -> this.chat().getLast().photo.here));
         this.js("$('msg').value='Nice!';$('send').click()");
         this.check("text still works", this.wait(100, () -> this.chat().getLast().text.equals("Nice!")));
         this.ctx.waitTicks(10);
         this.shot("chat_all");

         this.ring(false);
         this.ctx.runOnClient(mc -> Comms.get().answer());
         this.check("a call is on", this.wait(200, () -> Comms.get().callState() == Comms.CallState.ACTIVE && this.js("$('callstate').textContent").startsWith("active")));
         this.ctx.waitTicks(20);
      }

      this.check("leaving the world ends the call", this.wait(20, () -> Comms.get().callState() == Comms.CallState.IDLE));
      this.check("the other side is told: " + this.js("$('callstate').textContent"), this.wait(60, () -> this.js("$('callstate').textContent").startsWith("ended")));
      this.ctx.runOnClient(mc -> this.tester.close());
      Device.set(real);
      OssPhone.LOGGER.info("[PHONETEST] photos done");
   }

   static final String SECOND = """
      (() => {
        const hex = async (b) => [...new Uint8Array(await crypto.subtle.digest('SHA-256', b))].map((x) => x.toString(16).padStart(2, '0')).join('');
        const old = window.ppLocal;
        const coming = {};
        const mine = {};
        window.__got = [];
        window.__acks = 0;
        const want = (to, c) => { while (c.asked < c.size && c.asked < c.got + 72000) { pp.send(to, { k: 'want', id: c.id, at: c.asked }); c.asked += 9000; } };
        window.ppLocal = async (o) => {
          const d = o.t === 'data' ? o.d : {};
          if (d.k === 'msg' && (d.photo || d.voice)) {
            const f = d.photo || d.voice;
            const c = coming[d.id] = { id: d.id, size: f.size, sha: f.sha, about: JSON.stringify(f), got: 0, asked: 0, parts: [] };
            want(o.peer, c);
          } else if (d.k === 'piece') {
            const c = coming[d.id];
            if (d.at !== c.got) return;
            const b = unb64(d.b);
            c.parts.push(b); c.got += b.length;
            if (c.got < c.size) { want(o.peer, c); return; }
            const all = await new Blob(c.parts).arrayBuffer();
            __got.push((await hex(all) === c.sha ? 'intact ' : 'BROKEN ') + c.size);
            window.__about = c.about; window.__last = all; window.__lastId = c.id;
            pp.send(o.peer, { k: 'ack', id: c.id });
          } else if (d.k === 'mark') {
            (window.__marks = window.__marks || []).push((d.own ? 'own ' : 'yours ') + d.e);
          } else if (d.k === 'want') {
            const m = mine[d.id];
            if (m.quiet && d.at >= m.quiet * 9000) { if (!m.till) m.till = Date.now() + 8000; if (Date.now() < m.till) return; }
            pp.send(o.peer, { k: 'piece', id: d.id, at: d.at, b: b64(m.data.slice(d.at, d.at + 9000)) });
          } else {
            if (d.k === 'ack' && mine[d.id]) __acks++;
            return old(o);
          }
        };
        window.__voice = () => {
          const ac = new AudioContext(); const o = ac.createOscillator(); const d = ac.createMediaStreamDestination();
          o.connect(d); o.start();
          const r = new MediaRecorder(d.stream, { mimeType: 'audio/webm;codecs=opus' }); const parts = [];
          r.ondataavailable = (e) => parts.push(e.data);
          r.onstop = async () => {
            const data = await new Blob(parts).arrayBuffer();
            const id = newNonce().slice(0, 16);
            mine[id] = { data, quiet: 0 };
            pp.send(peerId($('them').value), { k: 'msg', id, text: 'Voice', at: Date.now(), voice: { size: data.byteLength, sha: await hex(data), secs: 3, wave: '3579bdfdb97531135' } });
          };
          r.start(); setTimeout(() => r.stop(), 3000);
          return 'ok';
        };
        window.__play = async () => { const b = await new AudioContext().decodeAudioData(__last.slice(0)); let top = 0; for (const v of b.getChannelData(0)) top = Math.max(top, Math.abs(v)); window.__heard = b.duration.toFixed(1) + ' s, loudest ' + top.toFixed(2); };
        window.__send = (quiet) => {
          const c = document.createElement('canvas'); c.width = 900; c.height = 1200;
          const g = c.getContext('2d');
          for (let i = 0; i < 4000; i++) { g.fillStyle = `hsl(${i * 7 % 360} 80% 60%)`; g.fillRect(Math.random() * 900, Math.random() * 1200, 60, 60); }
          c.toBlob(async (b) => {
            const data = await b.arrayBuffer();
            const id = newNonce().slice(0, 16);
            mine[id] = { data, quiet };
            pp.send(peerId($('them').value), { k: 'msg', id, text: 'Photo', at: Date.now(), photo: { size: data.byteLength, sha: await hex(data), w: 900, h: 1200 } });
          }, 'image/jpeg', 0.8);
          return 'ok';
        };
      })()
      """;
}
