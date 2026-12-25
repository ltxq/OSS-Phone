package dev.ossphone.gametest;


import dev.ossphone.comms.Comms;
import dev.ossphone.comms.CommsStore;
import dev.ossphone.tiktok.web.WebPage;
import java.util.UUID;

/**
 * A real call between two games on one server (platform/talk-server.sh with TESTS=LineCallTest; NOLINK=1: a server
 * without OSS Link). Who is on the line is confirmed over the link the phones have, whichever way that goes.
 */
public final class LineCallTest extends ServerTest {
   @Override
   protected void phones() {
      Comms c = Comms.get();
      this.wait(3000, () -> this.them() != null);
      UUID other = this.them();
      this.wait(200, () -> c.config() != null);
      this.ctx.runOnClient(mc -> c.wake());
      boolean link = System.getenv("NOLINK") == null;
      this.check("online with the signaling server", this.until(40, () -> c.net() == Comms.Net.ONLINE && c.netHost().contains("peerjs")));
      this.check(link ? "the server carries for the phones" : "no server carries for the phones", this.until(link ? 20 : 1, c::throughServer) == link);
      // Not this computer's microphone: without one a call is silent, but a call.
      this.ctx.runOnClient(mc -> {
         ((WebPage)get(c, "page")).eval("navigator.mediaDevices.getUserMedia = () => Promise.reject(new Error('a test'))");
         c.store().ensure(other, this.theirs);
         c.send(other, "hello from " + this.mine);
      });
      this.check("their message is here", this.until(40, () -> c.store().messages(other).stream().anyMatch(m -> !m.mine && m.text.equals("hello from " + this.theirs))));
      this.check("mine has arrived", this.until(40, () -> c.store().messages(other).stream().anyMatch(m -> m.mine && m.status == CommsStore.DELIVERED)));
      Object s = ((java.util.Map<?, ?>)get(c, "sessions")).get(c.store().now(other));
      this.check("the way of the link", s != null && (Boolean)in(s, "relay") == link);
      this.check("the proof is for this very link", s != null && (Boolean)in(s, "bound"));
      if (this.first) {
         this.ctx.waitTicks(60);
         this.ctx.runOnClient(mc -> c.call(other));
         this.check("the call is answered", this.until(30, () -> c.callState() == Comms.CallState.ACTIVE));
         this.ctx.waitTicks(100);
         this.check("and stays", c.callState() == Comms.CallState.ACTIVE);
         this.ctx.runOnClient(mc -> c.hangUp());
         this.ctx.waitTicks(60);
      } else {
         this.check("the phone rings", this.until(30, () -> c.callState() == Comms.CallState.RINGING));
         this.ctx.runOnClient(mc -> c.answer());
         this.check("the call is on", this.until(20, () -> c.callState() == Comms.CallState.ACTIVE));
         this.check("and ends when they hang up", this.until(20, () -> c.callState() == Comms.CallState.IDLE));
      }
   }

   private static Object in(Object of, String name) {
      try {
         java.lang.reflect.Field f = of.getClass().getDeclaredField(name);
         f.setAccessible(true);
         return f.get(of);
      } catch (ReflectiveOperationException e) {
         throw new IllegalStateException(e);
      }
   }
}
