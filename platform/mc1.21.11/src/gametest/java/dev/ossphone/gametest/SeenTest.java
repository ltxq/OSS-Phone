package dev.ossphone.gametest;

import dev.ossphone.OssConfig;
import dev.ossphone.OssPhone;
import dev.ossphone.air.Air;
import dev.ossphone.comms.Comms;
import dev.ossphone.render.PhoneRenderer;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/**
 * Two games in one world (platform/talk-server.sh with TESTS=SeenTest NOLINK=1): each player sees the phone in the other's
 * hand, with nothing told by the test about who stands where.
 */
public final class SeenTest extends ServerTest {
   private void timed(String what, int seconds, BooleanSupplier b) {
      long t = System.nanoTime();
      boolean ok = this.until(seconds, b);
      this.check(what + " (" + (System.nanoTime() - t) / 100_000_000L / 10.0 + " s)", ok);
   }

   private Object person(Air air) {
      return ((Map<?, ?>)field(Air.class, air, "people")).values().stream().findFirst().orElse(null);
   }

   @Override
   protected void phones() {
      Comms c = Comms.get();
      this.wait(3000, () -> this.them() != null);
      UUID other = this.them();
      this.check("the other player is here", other != null);
      this.wait(200, () -> c.config() != null);
      Air air = c.air();
      this.ctx.runOnClient(mc -> {
         c.wake();
         PhoneRenderer.state().raise();
      });
      this.check("online", this.until(40, () -> c.net() == Comms.Net.ONLINE));
      OssPhone.LOGGER.info("[PHONETEST] room {} shown to {}", field(Air.class, air, "room"), OssConfig.get().shownTo());
      this.timed("a player who is no friend yet sees the phone in the hand", 45, () -> air.heldBy(other) != null);
      this.ctx.waitTicks(200);
      this.shot("seen_other");
      Object p = this.person(air);
      this.check("who that is, is known", p != null && LineCallTest.in(p, "id") != null && LineCallTest.in(p, "key") != null);
      if (p == null || LineCallTest.in(p, "id") == null) {
         return;
      }

      UUID id = (UUID)LineCallTest.in(p, "id");
      String key = (String)LineCallTest.in(p, "key");
      this.ctx.runOnClient(mc -> OssConfig.get().setShownTo(0));
      this.timed("for friends only: strangers see nothing", 20, () -> air.heldBy(other) == null);
      this.ctx.waitTicks(200);
      // Friends since another day: both start to play again, and nobody has said anything yet.
      this.ctx.runOnClient(mc -> {
         c.store().met(id, this.theirs, key, false);
         ((Map<?, ?>)field(Air.class, air, "people")).clear();
      });
      this.timed("friends see each other's phone by themselves", 40, () -> air.heldBy(other) != null);
      this.ctx.waitTicks(200);
   }
}
