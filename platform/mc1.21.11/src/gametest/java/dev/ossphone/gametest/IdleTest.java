package dev.ossphone.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.comms.Comms;
import dev.ossphone.comms.CommsStore;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/** Alone and without friends nothing runs hidden until the phone is taken out. */
public class IdleTest extends CallTest {
   @Override
   public void runTest(ClientGameTestContext context) {
      this.ctx = context;
      try (TestSingleplayerContext world = context.worldBuilder().create()) {
         world.getClientWorld().waitForChunksRender();
         context.waitTicks(100);
         CommsStore store = Comms.get().store();
         boolean friends = !store.contacts().isEmpty();
         this.check("the browser " + (friends ? "is there for friends " : "waits ") + Comms.get().net(), friends == (Comms.get().net() != Comms.Net.OFF));
         this.key(InputConstants.KEY_Y, 20);
         this.check("it starts with the phone", this.wait(400, () -> Comms.get().net() == Comms.Net.ONLINE));
         this.key(InputConstants.KEY_ESCAPE, 20);
      }
   }
}
