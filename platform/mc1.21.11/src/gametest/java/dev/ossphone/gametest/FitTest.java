package dev.ossphone.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.headphones.Fitting;
import dev.ossphone.headphones.HeadLook;
import dev.ossphone.headphones.Headphones;
import dev.ossphone.mc.Mc;
import dev.ossphone.render.FitCam;
import dev.ossphone.render.HeadRender;
import dev.ossphone.ui.HeadScreen;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/** The window in which headphones are fitted. */
public final class FitTest extends CallTest {
   private static volatile boolean watching;
   private static final java.util.Map<String, Integer> SEEN = new java.util.TreeMap<>();

   /** What the render thread is busy with, looked at 50 times a second. */
   private static void watch(ClientGameTestContext context) {
      Thread render = context.computeOnClient(mc -> Thread.currentThread());
      watching = true;
      Thread t = new Thread(() -> {
         int n = 0;
         while (watching) {
            StackTraceElement[] st = render.getStackTrace();
            synchronized (SEEN) {
               StringBuilder top = new StringBuilder();
               for (int i = 0; i < Math.min(3, st.length); i++) {
                  top.append(st[i].getClassName().replaceAll(".*[.]", "")).append('.').append(st[i].getMethodName()).append(" < ");
               }

               SEEN.merge("top " + top, 1, Integer::sum);
               for (StackTraceElement e : st) {
                  if (e.getClassName().startsWith("dev.ossphone")) {
                     SEEN.merge("own " + e.getClassName().replaceAll(".*[.]", "") + "." + e.getMethodName(), 1, Integer::sum);
                     break;
                  }
               }

               SEEN.merge("all", 1, Integer::sum);
            }

            if (++n % 500 == 0) {
               told(5);
            }

            try {
               Thread.sleep(20L);
            } catch (InterruptedException e) {
               return;
            }
         }
      });
      t.setDaemon(true);
      t.start();
   }

   private static void told(int most) {
      synchronized (SEEN) {
         Runtime r = Runtime.getRuntime();
         System.out.println("[PHONETEST] FITBUSY memory " + (r.totalMemory() - r.freeMemory() >> 20) + " of " + (r.maxMemory() >> 20) + " fps " + net.minecraft.client.Minecraft.getInstance().getFps() + " " + SEEN.remove("all"));
         SEEN.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(most * 2L).forEach(e -> System.out.println("[PHONETEST] FITBUSY   " + e.getValue() + " " + e.getKey()));
         SEEN.clear();
      }
   }

   private interface With {
      void run(Fitting f);
   }

   private void with(With w, int ticks) {
      this.ctx.runOnClient(mc -> {
         if (Mc.screen() instanceof HeadScreen s) {
            w.run(s.fitting());
         } else {
            System.out.println("[PHONETEST] FIT FAIL no window: " + Mc.screen());
         }
      });
      this.ctx.waitTicks(ticks);
   }

   private void click(String id, int ticks) {
      this.with(f -> {
         float[] at = f.find(id);
         if (at == null) {
            System.out.println("[PHONETEST] FIT FAIL no " + id);
            return;
         }

         f.press(at[0], at[1]);
         f.release(at[0], at[1]);
      }, ticks);
   }

   private static String told() {
      HeadLook l = Headphones.look();
      HeadLook.Set s = l.set();
      return l.kind + " R " + s.right.up + "/" + s.right.front + " L " + s.left.up + "/" + s.left.front + " phone " + l.phone.spot + " " + l.phone.x + "/" + l.phone.y + " hold " + Headphones.hold() + " plugged " + Headphones.plugged();
   }

   /** Takes hold of the ear's (or the phone) wherever it is in the window and pulls it so far. */
   private void pull(String what, float dx, float dy) {
      this.with(f -> {
         float mx = 0.0F;
         float my = 0.0F;
         int n = 0;
         for (float y = 20.0F; y < f.height(); y += 4.0F) {
            for (float x = 170.0F; x < f.width() - 330.0F; x += 4.0F) {
               var ray = FitCam.ray(x / f.width() * 2.0F - 1.0F, 1.0F - y / f.height() * 2.0F);
               if (what.equals("ear") ? HeadRender.earAt(ray) != 0 : HeadRender.phoneAt(ray) && HeadRender.earAt(ray) == 0) {
                  mx += x;
                  my += y;
                  n++;
               }
            }
         }

         if (n == 0) {
            System.out.println("[PHONETEST] FIT FAIL found no " + what);
            return;
         }

         mx /= n;
         my /= n;
         String was = told();
         f.press(mx, my);
         f.mouse(mx + dx, my + dy);
         f.release(mx + dx, my + dy);
         System.out.println("[PHONETEST] FIT " + (was.equals(told()) ? "FAIL still " : "pulled ") + what + " at " + mx + "," + my + " " + was);
         System.out.println("[PHONETEST] FIT    to " + told());
      }, 5);
   }

   @Override
   public void runTest(ClientGameTestContext context) {
      this.ctx = context;
      context.getInput().resizeWindow(1280, 720);
      try (TestSingleplayerContext world = context.worldBuilder().create()) {
         world.getClientWorld().waitForChunksRender();
         world.getServer().runCommand("time set noon");
         context.runOnClient(mc -> mc.options.framerateLimit().set(260));
         context.runOnClient(mc -> mc.options.enableVsync().set(false));
         this.key(InputConstants.KEY_Y, 30);
         watch(context);
         this.app("settings");
         context.waitTicks(25);
         this.shot("fit_settings");
         context.runOnClient(mc -> dev.ossphone.os.Device.get().fitHeadphones());
         context.waitTicks(25);
         this.shot("fit_none");
         for (int i = 1; i < 4; i++) {
            String kind = HeadLook.KINDS[i];
            this.click("kind" + i, 30);
            this.shot("fit_" + kind);
            this.pull("ear", 14.0F, -10.0F);
            this.click("ear1", 25);
            this.shot("fit_" + kind + "_left");
            this.click("tab colors", 25);
            this.click("set 3", 5);
            this.shot("fit_" + kind + "_colors");
            this.click("tab phone", 30);
            this.pull("phone", 4.0F, 14.0F);
            this.shot("fit_" + kind + "_phone");
            this.click("spot " + (i == 1 ? "back" : i == 2 ? "armR" : "front"), 25);
            this.shot("fit_" + kind + "_spot");
            this.click("tab music", 25);
            this.click("try0", 18);
            this.shot("fit_" + kind + "_music");
            context.waitTicks(30);
            context.runOnClient(mc -> System.out.println("[PHONETEST] FIT " + told() + " fps " + mc.getFps()));
            if (i < 3) {
               this.click("toggle Plug in when music plays", 12);
               this.shot("fit_" + kind + "_cordless");
               context.runOnClient(mc -> System.out.println("[PHONETEST] FIT cordless: " + told() + " wired " + Headphones.look().wired()));
               this.click("toggle Plug in when music plays", 5);
            }

            this.click("tab colors", 10);
            this.click("set 0", 2);
            this.click("tab fit", 20);
         }

         this.click("done", 10);
         context.waitTicks(60);
         watching = false;
         context.runOnClient(mc -> System.out.println("[PHONETEST] FIT " + (Mc.screen() instanceof dev.ossphone.ui.PhoneUiScreen && !FitCam.on() && !Headphones.fitting() ? "PASS" : "FAIL") + " back on the phone: " + Mc.screen()));
         this.shot("fit_done");
      }
   }
}
