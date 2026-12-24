package dev.ossphone.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.cases.Cases;
import dev.ossphone.cases.Decorator;
import dev.ossphone.cases.Look;
import dev.ossphone.mc.Mc;
import dev.ossphone.render.PhoneRenderer;
import dev.ossphone.ui.CaseScreen;
import dev.ossphone.ui.PhoneUiScreen;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;

/** The case, the stickers and the strap: decorated from Settings, in the hand, turned over, on the wrist, from outside. */
public final class CaseTest extends CallTest {
   private static final String FULL = "1;b;ffffff;ff8fb8;14;0;1;3;pearls;f4efe6,e8b64c,ef6f8e;efe6d6;66;75;STEVE;0;1;;v:rainbow,36,48,136,-10,1|p:heart,-68,-56,88,20,1|p:cat,-52,-184,112,-10,1|v:star,76,-216,68,30,3|";

   private Decorator window() {
      return Mc.screen() instanceof CaseScreen s ? s.decorator() : null;
   }

   private void click(String id) {
      this.check("can be clicked: " + id, this.ctx.computeOnClient(mc -> {
         float[] p = this.window() == null ? null : (float[])call(this.window(), "find", id);
         if (p == null) {
            return false;
         }

         this.window().press(p[0], p[1]);
         this.window().release(p[0], p[1]);
         return true;
      }));
      this.ctx.waitTicks(3);
   }

   private static Object call(Object on, String name, String with) {
      try {
         var m = on.getClass().getDeclaredMethod(name, String.class);
         m.setAccessible(true);
         return m.invoke(on, with);
      } catch (ReflectiveOperationException e) {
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
      this.ctx.waitTicks(25);
   }

   private void dress(boolean slim) {
      this.ctx.runOnClient(mc -> {
         try {
            Object info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
            java.lang.reflect.Field f = net.minecraft.client.multiplayer.PlayerInfo.class.getDeclaredField("skinLookup");
            f.setAccessible(true);
            net.minecraft.world.entity.player.PlayerSkin skin = null;
            for (int i = 0; skin == null || (skin.model() == net.minecraft.world.entity.player.PlayerModelType.SLIM) != slim; i++) {
               skin = net.minecraft.client.resources.DefaultPlayerSkin.get(new java.util.UUID(0L, i));
            }

            net.minecraft.world.entity.player.PlayerSkin found = skin;
            f.set(info, (java.util.function.Supplier<net.minecraft.world.entity.player.PlayerSkin>)() -> found);
            this.check(slim ? "a slim arm now" : "a wide arm now", mc.player.getSkin() == found);
         } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
         }
      });
   }

   private int fps(String what) {
      this.ctx.waitTicks(45);
      int fps = this.ctx.computeOnClient(Minecraft::getFps);
      Object rests = this.ctx.computeOnClient(mc -> {
         Object stage = field(dev.ossphone.render.CaseRender.class, field(PhoneRenderer.class, null, "CASE"), "held");
         return ((dev.ossphone.cases.Stage)stage).resting();
      });
      System.out.println("[PHONETEST] FPS " + what + " " + fps + ", strap rests: " + rests);
      return fps;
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
         this.wear("1;n;ffffff;ffffff;14;0;1;3;;f4efe6,e8b64c,ef6f8e;efe6d6;66;75;STEVE;0;1;;");
         this.key(InputConstants.KEY_Y, 30);
         this.unlock();
         this.fps("without a case");
         this.app("settings");
         context.waitTicks(20);
         this.shot("case_settings");
         this.tap(300.0F, 364.0F + 58.0F * 0.5F);
         context.waitTicks(50);
         this.check("opens from Settings", context.computeOnClient(mc -> Mc.screen() instanceof CaseScreen));
         this.shot("case_window");
         this.click("tab looks");
         this.click("look ready 1");
         context.waitTicks(30);
         this.shot("case_looks");
         this.click("tab stickers");
         this.click("add v:moon");
         context.waitTicks(20);
         this.shot("case_sticker");
         this.click("dock Turn over");
         context.waitTicks(30);
         this.shot("case_front");
         this.fps("decorating");
         this.click("tab strap");
         this.click("string");
         this.click("shape star");
         context.waitTicks(50);
         this.shot("case_beads");
         this.click("done");
         this.click("done");
         context.waitTicks(20);
         this.check("back to the phone", context.computeOnClient(mc -> Mc.screen() instanceof PhoneUiScreen));
         this.check("it is worn", context.computeOnClient(mc -> Cases.get().look().strap.equals("own") && Cases.get().look().stickers.size() == 6 && Cases.get().told().equals(Cases.get().look().told())));
         this.wear(FULL);
         this.shot("case_hand");
         this.fps("with a case");
         context.runOnClient(mc -> Mc.setScreen(null));
         this.key(InputConstants.KEY_Z, 20);
         this.shot("case_zoomed");
         this.key(InputConstants.KEY_Z, 20);
         context.runOnClient(mc -> PhoneRenderer.turnOver());
         context.waitTicks(25);
         this.shot("case_back");
         this.fps("turned over");
         context.runOnClient(mc -> PhoneRenderer.turnOver());
         context.waitTicks(20);
         this.wear(FULL.replace(";STEVE;0;", ";STEVE;1;"));
         this.shot("case_wrist");
         for (boolean slim : new boolean[]{true, false}) {
            // Steve's and Alex' arms: the strap lies close to both.
            this.dress(slim);
            context.waitTicks(40);
            this.shot(slim ? "case_wrist_slim" : "case_wrist_wide");
            this.fps(slim ? "on a slim arm" : "on a wide arm");
         }

         for (int i = 0; i < 3; i++) {
            // Looking about quickly: the strap flies, but never before the screen.
            context.runOnClient(mc -> mc.player.turn(320.0, -90.0));
            context.waitTicks(2);
            context.runOnClient(mc -> mc.player.turn(-420.0, 90.0));
            context.waitTicks(1);
            this.shot("case_swing_" + i);
         }
         context.runOnClient(mc -> PhoneRenderer.turnOver());
         context.waitTicks(25);
         this.shot("case_wrist_back");
         context.runOnClient(mc -> PhoneRenderer.turnOver());
         this.wear(FULL.replace(";14;0;", ";100;1;").replace("ffffff;ff8fb8", "2a3360;ffd23f"));
         context.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
         context.waitTicks(20);
         this.shot("case_me_front");
         context.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
         context.waitTicks(10);
         this.shot("case_me_back");
         context.runOnClient(mc -> {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            PhoneRenderer.state().putAway();
         });
      }
   }
}
