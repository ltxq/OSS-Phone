package dev.ossphone.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.air.Air;
import dev.ossphone.air.Glimpse;
import dev.ossphone.comms.Comms;
import dev.ossphone.mc.Mc;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.render.Moves;
import dev.ossphone.render.PhoneRenderer;
import dev.ossphone.render.Showing;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.player.RemotePlayer;

/** Films of the phone held out to others: as the player sees it, from outside, and in the hands of others. FILM, FPS as in ReachTest. */
public final class ShowTest extends CallTest {
   private static final String ONLY = System.getenv("FILM");
   private static final int FPS = System.getenv("FPS") == null ? 60 : Integer.parseInt(System.getenv("FPS"));

   private void pictures(String name, double seconds, Runnable each) {
      for (int i = 0; i < seconds * FPS; i++) {
         this.ctx.runOnClient(mc -> each.run());
         this.ctx.takeScreenshot(String.format("film_%s_%03d", name, i));
         this.ctx.runOnClient(mc -> Moves.on(1.0 / FPS));
      }
   }

   private static boolean wanted(String name) {
      return ONLY == null || java.util.List.of(ONLY.split(",")).contains(name);
   }

   /** Out after a moment and back after 1.9 seconds, by the key's own way. */
   private void mine(String name) {
      if (!wanted(name)) {
         return;
      }

      double[] t = {0.0};
      this.ctx.runOnClient(mc -> Moves.hold(true));
      this.pictures(name, 3.0, () -> {
         double before = t[0];
         t[0] += 1.0 / FPS;
         if (before < 0.1 && t[0] >= 0.1 || before < 1.9 && t[0] >= 1.9) {
            Showing.toggle(net.minecraft.client.Minecraft.getInstance());
         }
      });
      this.ctx.runOnClient(mc -> {
         Moves.hold(false);
         Showing.stop();
      });
      this.ctx.waitTicks(20);
   }

   private static Glimpse.Seen screen() throws Exception {
      BufferedImage b = new BufferedImage(384, 819, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = b.createGraphics();
      g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
      g.scale(384.0 / PhoneOS.W, 819.0 / PhoneOS.H);
      PhoneRenderer.os().render(g, -1000.0F, -1000.0F);
      g.dispose();
      Method jpeg = Glimpse.class.getDeclaredMethod("jpeg", BufferedImage.class, int.class);
      Method read = Glimpse.class.getDeclaredMethod("read", long.class, byte[].class);
      jpeg.setAccessible(true);
      read.setAccessible(true);
      return (Glimpse.Seen)read.invoke(null, 1L, jpeg.invoke(null, b, 27200));
   }

   @SuppressWarnings("unchecked")
   private void others(String name) {
      if (!wanted(name)) {
         return;
      }

      float[] turns = {0.0F, 40.0F, 90.0F};
      boolean[] left = {false, true, false};
      boolean[] side = {false, false, true};
      UUID[] who = new UUID[3];
      this.ctx.runOnClient(mc -> {
         for (int i = 0; i < 3; i++) {
            who[i] = UUID.nameUUIDFromBytes(("shows" + i).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            RemotePlayer p = HandTest.stand(mc, who[i], "P" + i, 4.0, turns[i]);
            double a = Math.toRadians(mc.player.getYRot());
            double off = (i - 1) * 1.6;
            p.setPos(p.getX() - Math.cos(a) * off, p.getY(), p.getZ() - Math.sin(a) * off);
            p.setOldPosAndRot();
            try {
               ((Map<UUID, Glimpse.Seen>)field(Air.class, Comms.get().air(), "screens")).put(who[i], screen());
            } catch (Exception e) {
               throw new IllegalStateException(e);
            }
         }
      });
      double[] t = {0.0};
      Runnable say = () -> {
         for (int i = 0; i < 3; i++) {
            HandTest.says(who[i], new Air.Held(left[i], side[i], 0xFFC9CCD2, 0xFF3A5A8C, "", "", t[0] > 0.1 && t[0] < 1.9));
         }
      };
      this.ctx.runOnClient(mc -> say.run());
      this.ctx.waitTicks(40);
      this.ctx.runOnClient(mc -> Moves.hold(true));
      this.pictures(name, 3.0, () -> {
         t[0] += 1.0 / FPS;
         say.run();
      });
      this.ctx.runOnClient(mc -> {
         Moves.hold(false);
         for (UUID w : who) {
            HandTest.gone(mc, w);
         }
      });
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
         this.look(20.0F, 4.0F);
         this.key(InputConstants.KEY_Y, 40);
         this.unlock();
         context.runOnClient(mc -> PhoneRenderer.os().post(() -> PhoneRenderer.os().openApp("weather")));
         context.waitTicks(30);
         // By the key, out of the phone in use and back into it.
         this.key(InputConstants.KEY_U, 30);
         this.check("the key holds it out", context.computeOnClient(mc -> Showing.on() && Mc.screen() == null));
         this.key(InputConstants.KEY_U, 30);
         this.check("and brings it back into use", context.computeOnClient(mc -> !Showing.on() && Mc.screen() instanceof dev.ossphone.ui.PhoneUiScreen));
         context.runOnClient(mc -> Mc.setScreen(null));
         context.waitTicks(10);
         this.mine("eye");
         context.runOnClient(mc -> PhoneRenderer.os().post(() -> PhoneRenderer.os().toggleLandscape()));
         context.waitTicks(30);
         this.mine("eyeside");
         context.runOnClient(mc -> PhoneRenderer.os().post(() -> PhoneRenderer.os().toggleLandscape()));
         context.waitTicks(30);
         this.view(CameraType.THIRD_PERSON_FRONT, 45);
         this.mine("mine");
         this.view(CameraType.FIRST_PERSON, 45);
         context.runOnClient(mc -> Comms.get().wake());
         this.check("Air has started", this.wait(600, () -> context.computeOnClient(mc -> field(Air.class, Comms.get().air(), "room") != null)));
         context.runOnClient(mc -> PhoneRenderer.state().putAway());
         context.waitTicks(20);
         context.runOnClient(mc -> Mc.toggleHud());
         this.others("others");
         context.runOnClient(mc -> Mc.toggleHud());
         this.view(CameraType.FIRST_PERSON, 70);
      }
   }
}
