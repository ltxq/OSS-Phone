package dev.ossphone.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.headphones.HeadLook;
import dev.ossphone.headphones.Headphones;
import dev.ossphone.music.NowPlaying;
import dev.ossphone.render.Moves;
import dev.ossphone.render.PhoneRenderer;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;

/** Films of the phone coming up and going away and of the plug, 60 pictures for each second whatever the computer does. */
public final class MoveTest extends PhoneTest {
   /** Only these are filmed, the others just happen. */
   private static final String ONLY = System.getenv("FILM");

   private void film(String name, double seconds, Runnable begin) {
      if (ONLY != null && !ONLY.contains(name)) {
         this.ctx.runOnClient(mc -> begin.run());
         this.ctx.waitTicks((int)(seconds * 20.0) + 20);
         return;
      }

      this.ctx.runOnClient(mc -> Moves.hold(true));
      this.ctx.runOnClient(mc -> begin.run());
      this.ctx.waitTicks(2);
      for (int i = 0; i < seconds * 60.0; i++) {
         this.ctx.takeScreenshot(String.format("film_%s_%03d", name, i));
         this.ctx.runOnClient(mc -> Moves.on(1.0 / 60.0));
      }

      this.ctx.runOnClient(mc -> Moves.hold(false));
      this.ctx.waitTicks(30);
   }

   private void view(CameraType t, int fov) {
      this.ctx.runOnClient(mc -> {
         mc.options.setCameraType(t);
         mc.options.fov().set(fov);
      });
      this.ctx.waitTicks(10);
   }

   @Override
   public void runTest(ClientGameTestContext context) {
      this.ctx = context;
      context.getInput().resizeWindow(1280, 720);
      try (TestSingleplayerContext world = context.worldBuilder().create()) {
         world.getConnection().waitForChunksRender();
         world.getServer().runCommand("time set noon");
         this.look(20.0F, 5.0F);
         this.key(InputConstants.KEY_Y, 40);
         this.unlock();
         context.runOnClient(mc -> dev.ossphone.mc.Mc.setScreen(null));
         context.runOnClient(mc -> PhoneRenderer.state().putAway());
         context.waitTicks(30);
         this.film("up", 0.9, () -> PhoneRenderer.state().raise());
         this.film("down", 0.7, () -> PhoneRenderer.state().putAway());
         context.runOnClient(mc -> {
            HeadLook l = Headphones.look();
            l.kind = "in";
            l.plug = true;
            Headphones.tryOut(NowPlaying.State.OFF);
         });
         context.waitTicks(60);
         this.film("in", 3.2, () -> Headphones.tryOut(NowPlaying.State.PLAYING));
         this.film("out", 3.0, () -> Headphones.tryOut(NowPlaying.State.OFF));
         this.view(CameraType.THIRD_PERSON_FRONT, 38);
         this.film("seen", 3.2, () -> Headphones.tryOut(NowPlaying.State.PLAYING));
         this.view(CameraType.FIRST_PERSON, 70);
         context.runOnClient(mc -> {
            Headphones.look().kind = "none";
            Headphones.tryOut(null);
         });
      }
   }
}
