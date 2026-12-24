package dev.ossphone.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.cases.Cases;
import dev.ossphone.cases.Look;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;

/** What a case costs: with and without it by turns, so that a computer that gets warm does not count against either. */
public final class CaseSpeedTest extends CallTest {
   private static final String NONE = "1;n;ffffff;ffffff;14;0;1;3;;f4efe6,e8b64c,ef6f8e;efe6d6;66;75;STEVE;0;1;;";
   private static final String CASE = "1;b;ffffff;ff8fb8;14;0;1;3;;f4efe6,e8b64c,ef6f8e;efe6d6;66;75;STEVE;0;1;;v:rainbow,36,48,136,-10,1|p:heart,-68,-56,88,20,1|";
   private static final String WORN = CASE.replace(";3;;", ";3;pearls;").replace(";STEVE;0;", ";STEVE;1;");

   @Override
   public void runTest(ClientGameTestContext context) {
      this.ctx = context;
      context.getInput().resizeWindow(1280, 720);
      try (TestSingleplayerContext world = context.worldBuilder().create()) {
         world.getClientWorld().waitForChunksRender();
         context.runOnClient(mc -> mc.options.framerateLimit().set(260));
         context.runOnClient(mc -> mc.options.enableVsync().set(false));
         this.key(InputConstants.KEY_Y, 30);
         this.unlock();
         for (int i = 0; i < 2; i++) {
            StringBuilder line = new StringBuilder("[PHONETEST] SPEED");
            for (String look : "none".equals(System.getenv("LOOKS")) ? new String[]{NONE, NONE, NONE} : "worn".equals(System.getenv("LOOKS")) ? new String[]{WORN, CASE, NONE} : new String[]{NONE, CASE, WORN}) {
               context.runOnClient(mc -> {
                  Look l = Look.read(look);
                  l.phone = dev.ossphone.OssConfig.get().color();
                  Cases.get().wear(l);
                  Cases.get().settle();
               });
               context.waitTicks(100);
               line.append(look == NONE ? " none " : look == CASE ? " case " : " worn ").append((int)context.computeOnClient(Minecraft::getFps));
            }

            Runtime r = Runtime.getRuntime();
            System.out.println(line + " memory " + (r.totalMemory() - r.freeMemory() >> 20) + " MB");
         }
      }
   }
}
