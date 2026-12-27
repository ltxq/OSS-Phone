package dev.ossphone.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.cases.Cases;
import dev.ossphone.cases.Look;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;

/** What the phone costs in frames: away, in the hand, and with a case and a strap; standing still and turning. Also where the time goes. */
public final class FpsTest extends CallTest {
   private static final String NONE = "1;n;ffffff;ffffff;14;0;1;3;;f4efe6,e8b64c,ef6f8e;efe6d6;66;75;STEVE;0;1;;";
   private static final String BEADS = "1;s;ff8fb8;ffffff;79;0;-1;4;own;ffaff5,ff83f1,3d4152;3d4152;60;76;Sora;0;0;+cube,ffaff5,100,S|cube,ffaff5,100,O|cube,ffaff5,100,R|cube,ffaff5,100,A"
      + "|ball,ef6f8e,100,".repeat(15) + "|;v:flower,63,177,113,24,1|v:heart,1,-17,202,0,1|";
   private final Map<String, List<Integer>> seen = new java.util.LinkedHashMap<>();
   private Map<String, Double> away;
   private Thread render;

   private void measure(String what, boolean turning, boolean where) {
      this.walk(10, turning);
      Map<String, Integer> within = new HashMap<>();
      Map<String, Integer> top = new HashMap<>();
      int[] all = new int[1];
      boolean[] on = {true};
      Thread t = Thread.ofPlatform().daemon(true).start(() -> {
         while (where && on[0]) {
            StackTraceElement[] s = this.render.getStackTrace();
            all[0]++;
            java.util.Set<String> once = new java.util.HashSet<>();
            for (StackTraceElement e : s) {
               String c = e.getClassName();
               if (c.startsWith("dev.ossphone") || c.startsWith("net.minecraft.client") || c.startsWith("com.mojang")) {
                  String n = c.replaceAll(".*\\.", "") + "." + e.getMethodName();
                  if (once.add(n)) {
                     within.merge(n, 1, Integer::sum);
                  }
               }
            }

            for (StackTraceElement e : s) {
               String c = e.getClassName();
               if (c.startsWith("net.minecraft.client.renderer") || c.startsWith("com.mojang.blaze3d") || c.startsWith("dev.ossphone")) {
                  top.merge(c.replaceAll(".*\\.", "") + "." + e.getMethodName(), 1, Integer::sum);
                  break;
               }
            }

            java.util.concurrent.locks.LockSupport.parkNanos(1_000_000L);
         }
      });
      List<Integer> fps = new ArrayList<>();
      for (int i = 0; i < 2; i++) {
         this.walk(20, turning);
         fps.add(this.ctx.computeOnClient(Minecraft::getFps));
      }

      on[0] = false;
      this.seen.computeIfAbsent(what + (turning ? " turning" : " still"), k -> new ArrayList<>()).addAll(fps);
      double mean = fps.stream().mapToInt(x -> x).average().orElse(1);
      System.out.printf(java.util.Locale.ROOT, "[PHONETEST] FPS %-28s %6.0f  %.2f ms %s%n", what + (turning ? " turning" : " still"), mean, 1000 / mean, fps);
      if (where) {
         // Milliseconds of a frame in each method, and what it was with the phone away.
         Map<String, Double> now = new HashMap<>();
         within.forEach((k, v) -> now.put(k, v * 1000.0 / mean / all[0]));
         if (this.away == null) {
            this.away = now;
         } else {
            StringBuilder b = new StringBuilder();
            now.entrySet().stream().sorted((x, y) -> Double.compare(y.getValue() - this.away.getOrDefault(y.getKey(), 0.0), x.getValue() - this.away.getOrDefault(x.getKey(), 0.0))).limit(45)
               .forEach(e -> b.append(String.format(java.util.Locale.ROOT, " %s +%.3f |", e.getKey(), e.getValue() - this.away.getOrDefault(e.getKey(), 0.0))));
            System.out.println("[PHONETEST] FPS    more:" + b);
         }
      }
   }

   private void walk(int ticks, boolean turning) {
      for (int i = 0; i < ticks; i++) {
         if (turning) {
            this.ctx.runOnClient(mc -> mc.player.setYRot(mc.player.getYRot() + 4.0F));
         }

         this.ctx.waitTick();
      }
   }

   private void wear(String look) {
      this.ctx.runOnClient(mc -> {
         Look l = Look.read(look);
         l.phone = dev.ossphone.OssConfig.get().color();
         Cases.get().wear(l);
         Cases.get().settle();
      });
      this.ctx.waitTicks(40);
   }

   @Override
   public void runTest(ClientGameTestContext context) {
      this.ctx = context;
      if (System.getenv("FPS_RESIZE") != null) {
         context.getInput().resizeWindow(1600, 900);
      }
      try (TestSingleplayerContext world = context.worldBuilder().create()) {
         world.getConnection().waitForChunksRender();
         world.getServer().runCommand("time set noon");
         context.runOnClient(mc -> {
            this.render = Thread.currentThread();
            mc.options.framerateLimit().set(260);
            mc.options.enableVsync().set(false);
            mc.options.renderDistance().set(5);
         });
         context.waitTicks(60);
         // By turns, so that a computer that gets warm does not count against one of them.
         for (int round = 0; round < 3; round++) {
            boolean where = round == 2;
            this.measure("away", false, where);
            this.measure("away", true, false);
            this.key(InputConstants.KEY_Y, 30);
            if (round == 0) {
               this.unlock();
            }

            context.runOnClient(mc -> dev.ossphone.render.PhoneRenderer.os().goHome());
            this.wear(NONE);
            this.measure("phone", false, where);
            this.measure("phone", true, where);
            this.wear(BEADS);
            this.measure("case and beads", false, where);
            this.measure("case and beads", true, where);
            this.key(InputConstants.KEY_ESCAPE, 30);
         }

         // To be looked at: its front and its back.
         this.key(InputConstants.KEY_Y, 40);
         context.takeScreenshot("fps-front");
         this.key(InputConstants.KEY_Z, 20);
         context.takeScreenshot("fps-small");
         this.wear(BEADS.replace("1;s;", "1;b;"));
         context.runOnClient(mc -> dev.ossphone.render.PhoneRenderer.turnOver());
         context.waitTicks(40);
         context.takeScreenshot("fps-back");
         this.seen.forEach((what, fps) -> {
            List<Integer> l = fps.stream().sorted().toList();
            double mid = (l.get(l.size() / 2) + l.get((l.size() - 1) / 2)) / 2.0;
            System.out.printf(java.util.Locale.ROOT, "[PHONETEST] FPS = %-26s middle %5.0f  %.2f ms, best %d %s%n", what, mid, 1000 / mid, l.get(l.size() - 1), l);
         });
      }
   }
}
