package dev.ossphone.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.headphones.HeadLook;
import dev.ossphone.headphones.Headphones;
import dev.ossphone.music.NowPlaying;
import dev.ossphone.render.PhoneRenderer;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;

/** Headphones on the player: each kind, the cord, the plug going in and out, and the phone put away. */
public final class HeadTest extends CallTest {
   private void wear(String kind, boolean plug) {
      this.ctx.runOnClient(mc -> {
         HeadLook l = Headphones.look();
         l.kind = kind;
         l.plug = plug;
      });
   }

   private void music(NowPlaying.State s) {
      this.ctx.runOnClient(mc -> Headphones.tryOut(s));
   }

   private void view(CameraType t, int fov) {
      this.ctx.runOnClient(mc -> {
         mc.options.setCameraType(t);
         mc.options.fov().set(fov);
      });
   }

   private void say(String what) {
      this.ctx.runOnClient(mc -> System.out.println("[PHONETEST] HEAD " + what + " plugged " + Headphones.plugged() + " hold " + Headphones.carry() + " moving " + Headphones.moving() + " fps " + mc.getFps()));
   }

   @Override
   public void runTest(ClientGameTestContext context) {
      this.ctx = context;
      context.getInput().resizeWindow(1280, 720);
      try (TestSingleplayerContext world = context.worldBuilder().create()) {
         world.getConnection().waitForChunksRender();
         world.getServer().runCommand("time set noon");
         context.runOnClient(mc -> mc.options.framerateLimit().set(260));
         context.runOnClient(mc -> mc.options.enableVsync().set(false));
         context.runOnClient(mc -> mc.player.setXRot(5.0F));
         this.key(InputConstants.KEY_F1, 2);
         this.view(CameraType.THIRD_PERSON_FRONT, 38);
         context.waitTicks(20);
         for (String kind : new String[]{"in", "clip", "over"}) {
            this.music(NowPlaying.State.OFF);
            this.wear(kind, true);
            context.waitTicks(50);
            this.say(kind + " off");
            this.shot("head_" + kind + "_off");
            this.music(NowPlaying.State.PLAYING);
            if (!kind.equals("over")) {
               for (int i = 0; i < 7; i++) {
                  context.waitTicks(6);
                  this.say(kind + " in " + i);
                  this.shot("head_" + kind + "_plug_" + i);
               }
            }

            context.waitTicks(40);
            this.say(kind + " on");
            this.shot("head_" + kind + "_on");
         }

         // With the player's own eyes; without the rest of the HUD there are no hands either.
         this.key(InputConstants.KEY_F1, 2);
         this.music(NowPlaying.State.OFF);
         this.wear("in", true);
         this.view(CameraType.FIRST_PERSON, 70);
         context.waitTicks(60);
         this.music(NowPlaying.State.PLAYING);
         for (int i = 0; i < 9; i++) {
            context.waitTicks(5);
            this.say("own " + i);
            this.shot("head_own_" + i);
         }

         this.key(InputConstants.KEY_Y, 30);
         context.runOnClient(mc -> dev.ossphone.mc.Mc.setScreen(null));
         context.waitTicks(20);
         this.say("held");
         this.shot("head_own_held");
         this.view(CameraType.THIRD_PERSON_FRONT, 38);
         context.waitTicks(20);
         this.shot("head_held");
         context.getInput().holdKey(o -> o.keyUp);
         for (int i = 0; i < 3; i++) {
            context.waitTicks(5);
            this.shot("head_walk_" + i);
         }

         context.getInput().releaseKey(o -> o.keyUp);
         context.runOnClient(mc -> PhoneRenderer.state().putAway());
         context.waitTicks(30);
         context.runOnClient(mc -> dev.ossphone.mc.Mc.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player)));
         context.waitTicks(20);
         this.shot("head_inventory");
         context.runOnClient(mc -> dev.ossphone.mc.Mc.setScreen(null));
         this.wear("none", true);
         context.waitTicks(10);
         this.shot("head_none");
      }
   }
}
