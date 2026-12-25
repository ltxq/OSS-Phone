package dev.ossphone.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.air.Air;
import dev.ossphone.cases.Cases;
import dev.ossphone.cases.Look;
import dev.ossphone.comms.Comms;
import dev.ossphone.render.PhoneRenderer;
import java.lang.reflect.Constructor;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.RemotePlayer;

/** Cases and straps on phones seen from outside: the real case, and beads that hang, swing and come to rest. */
public final class NearTest extends CallTest {
   private static final String CLEAR = "1;s;ffffff;ffffff;14;0;1;3;pearls;d65fc0,e58fd6,c04fb0;20242e;66;75;STEVE;1;1;;v:rainbow,0,8,136,-10,1|";
   private static final String BUMPER = "1;b;ffffff;ff8fb8;14;0;1;3;pearls;f4efe6,e8b64c,ef6f8e;efe6d6;66;75;STEVE;0;1;;p:heart,-68,-56,88,20,1|";

   @SuppressWarnings("unchecked")
   private static void says(UUID who, Air.Held phone) {
      try {
         Constructor<?> c = Class.forName("dev.ossphone.air.Air$HeldNow").getDeclaredConstructors()[0];
         c.setAccessible(true);
         ((Map<UUID, Object>)field(Air.class, Comms.get().air(), "held")).put(who, c.newInstance(phone, 1L, System.currentTimeMillis()));
      } catch (ReflectiveOperationException e) {
         throw new IllegalStateException(e);
      }
   }

   private static Object part(Object on, String name) {
      try {
         var f = on.getClass().getDeclaredField(name);
         f.setAccessible(true);
         return f.get(on);
      } catch (ReflectiveOperationException e) {
         throw new IllegalStateException(e);
      }
   }

   /** The strap of the only one near: how long its links are at the worst (1: right), how often it was strung anew, whether it sleeps. */
   private void strap(String what, boolean worn) {
      this.ctx.runOnClient(mc -> {
         Map<?, ?> near = (Map<?, ?>)field(classOf("dev.ossphone.render.Wardrobe"), null, "NEAR");
         for (Object c : near.values()) {
            Object s = part(part(c, worn ? "worn" : "loose"), "strap");
            float[] p = (float[])part(s, "p");
            java.util.List<?> beads = (java.util.List<?>)part(s, "beads");
            float worst = 0.0F;
            for (int k = 0; k + 1 < beads.size(); k++) {
               float want = (float)part(beads.get(k), "half") + (float)part(beads.get(k + 1), "half");
               float d = (float)Math.sqrt(Math.pow(p[k * 3] - p[k * 3 + 3], 2) + Math.pow(p[k * 3 + 1] - p[k * 3 + 4], 2) + Math.pow(p[k * 3 + 2] - p[k * 3 + 5], 2));
               worst = Math.max(worst, d / want);
            }
            System.out.println("[PHONETEST] STRAP " + what + " beads " + beads.size() + " stretch " + worst + " awake " + part(s, "awake") + " moved " + part(s, "moved") + " fps " + mc.getFps());
         }
         if (near.isEmpty()) {
            System.out.println("[PHONETEST] STRAP " + what + " nobody near");
         }
      });
   }

   private static Class<?> classOf(String name) {
      try {
         return Class.forName(name);
      } catch (ClassNotFoundException e) {
         throw new IllegalStateException(e);
      }
   }

   private void wear(String look) {
      this.ctx.runOnClient(mc -> {
         Look l = Look.read(look);
         l.phone = dev.ossphone.OssConfig.get().color();
         Cases.get().wear(l);
         Cases.get().settle();
      });
      this.ctx.waitTicks(30);
   }

   @Override
   public void runTest(ClientGameTestContext context) {
      this.ctx = context;
      context.getInput().resizeWindow(1280, 720);
      UUID who = UUID.nameUUIDFromBytes("OfflinePlayer:Alex".getBytes(java.nio.charset.StandardCharsets.UTF_8));
      try (TestSingleplayerContext world = context.worldBuilder().create()) {
         world.getClientWorld().waitForChunksRender();
         world.getServer().runCommand("time set noon");
         context.runOnClient(mc -> mc.options.framerateLimit().set(260));
         context.runOnClient(mc -> mc.options.enableVsync().set(false));
         context.runOnClient(mc -> HandTest.stand(mc, who, "Alex", 1.3, 0.0F));
         this.key(InputConstants.KEY_F1, 2);
         context.waitTicks(20);
         for (String look : new String[]{CLEAR, BUMPER}) {
            String n = look == CLEAR ? "worn" : "loose";
            for (float turn : new float[]{-25.0F, 60.0F}) {
               context.runOnClient(mc -> {
                  RemotePlayer p = (RemotePlayer)mc.level.players().stream().filter(o -> o.getUUID().equals(who)).findFirst().orElseThrow();
                  HandTest.turn(p, mc.player.getYRot() + 180.0F + turn);
                  says(who, new Air.Held(false, false, 0xFFE8B9B9, 0xFFD9A9A9, look));
                  mc.player.setXRot(30.0F);
               });
               context.waitTicks(50);
               this.strap(n + turn + " at rest", look == CLEAR);
               this.shot("near_" + n + (turn < 0 ? "_a" : "_b"));
            }

            // A quick turn, and what the strap does after it.
            context.runOnClient(mc -> HandTest.turn((RemotePlayer)mc.level.players().stream().filter(o -> o.getUUID().equals(who)).findFirst().orElseThrow(), mc.player.getYRot() + 180.0F));
            for (int i = 0; i < 4; i++) {
               context.waitTicks(i == 0 ? 1 : 3);
               this.strap(n + " turned " + i, look == CLEAR);
               this.shot("near_" + n + "_turn_" + i);
            }
         }

         context.runOnClient(mc -> HandTest.gone(mc, who));
         this.wear(CLEAR);
         this.key(InputConstants.KEY_Y, 30);
         context.runOnClient(mc -> {
            dev.ossphone.mc.Mc.setScreen(null);
            mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
         });
         for (String look : new String[]{CLEAR, BUMPER}) {
            boolean worn = look == CLEAR;
            String n = worn ? "worn" : "loose";
            this.wear(look);
            context.waitTicks(20);
            this.strap("me " + n + " at rest", worn);
            this.shot("near_me_" + n);
            context.getInput().holdKey(o -> o.keyUp);
            for (int i = 0; i < 4; i++) {
               context.waitTicks(4);
               this.strap("me " + n + " walking " + i, worn);
               this.shot("near_me_" + n + "_walk_" + i);
            }

            context.getInput().releaseKey(o -> o.keyUp);
            context.waitTicks(2);
            context.getInput().holdKeyFor(o -> o.keyJump, 2);
            for (int i = 0; i < 4; i++) {
               context.waitTicks(3);
               this.strap("me " + n + " jumping " + i, worn);
               this.shot("near_me_" + n + "_jump_" + i);
            }

            context.waitTicks(60);
            this.strap("me " + n + " after it", worn);
         }

         context.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
         context.waitTicks(30);
         this.shot("near_me_back");
         context.runOnClient(mc -> {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            PhoneRenderer.state().putAway();
         });
      }
   }
}
