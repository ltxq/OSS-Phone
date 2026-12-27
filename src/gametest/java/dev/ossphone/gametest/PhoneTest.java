package dev.ossphone.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.OssPhone;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.render.PhoneRenderer;
import dev.ossphone.ui.PhoneUiScreen;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import org.joml.Vector2f;

/** Uses the phone with real key and mouse input in a real world, and saves a screenshot of each step. */
public class PhoneTest implements FabricClientGameTest {
   protected ClientGameTestContext ctx;
   private int shot;

   @Override
   public void runTest(ClientGameTestContext context) {
      this.ctx = context;
      context.getInput().resizeWindow(1280, 720);
      try (TestSingleplayerContext world = context.worldBuilder().create()) {
         world.getConnection().waitForChunksRender();
         world.getServer().runCommand("time set noon");
         context.waitTicks(20);
         this.look(0.0F, 0.0F);
         this.shot("before");

         this.key(InputConstants.KEY_Y, 40);
         this.check("Y opens the phone screen", context.computeOnClient(mc -> dev.ossphone.mc.Mc.screen() instanceof PhoneUiScreen));
         this.shot("open_locked");
         context.runOnClient(mc -> PhoneRenderer.os().goHome());
         this.unlock();
         this.shot("home_yaw0");

         // The phone must stay in place whichever way the player looks.
         this.look(137.0F, 35.0F);
         this.shot("home_yaw137_pitch35");
         this.look(-90.0F, -40.0F);
         this.shot("home_yaw-90_pitch-40");
         this.look(20.0F, 5.0F);

         this.key(InputConstants.KEY_Z, 30);
         this.shot("home_zoomed");

         this.app("calculator");
         this.shot("calculator");
         this.app("notes");
         this.shot("notes");
         this.app("settings");
         this.shot("settings");
         this.app("maps");
         this.shot("maps");

         this.app("camera");
         context.waitTicks(80);
         this.shot("camera_portrait");
         long before = this.photos();
         this.tap(PhoneOS.W * 0.5F, 960.0F);
         context.waitTicks(40);
         this.shot("camera_after_shutter");
         this.check("left click on the shutter saves a photo", this.photos() == before + 1);

         this.key(InputConstants.KEY_R, 40);
         this.check("R turns the phone", context.computeOnClient(mc -> PhoneRenderer.os().landscapeActive()));
         this.shot("camera_landscape_zoomed");
         this.key(InputConstants.KEY_Z, 30);
         this.shot("camera_landscape_hand");
         before = this.photos();
         this.tapLand(100.0F, PhoneOS.LH * 0.5F);
         context.waitTicks(40);
         this.check("shutter works sideways", this.photos() == before + 1);
         this.tapLand(100.0F, PhoneOS.LH - 80.0F);
         context.waitTicks(60);
         this.check("flip starts the selfie view", context.computeOnClient(mc -> PhoneRenderer.selfieView()));
         this.shot("selfie_landscape");
         this.key(InputConstants.KEY_R, 40);
         this.shot("selfie_portrait");

         // Holding the picture turns the view.
         float yaw = context.computeOnClient(mc -> mc.player.getYRot());
         Vector2f p = this.window(PhoneOS.W * 0.5F, 400.0F);
         context.getInput().setCursorPos(p.x, p.y);
         context.waitTicks(2);
         context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
         context.waitTicks(2);
         context.getInput().moveCursor(60.0, 0.0);
         context.waitTicks(3);
         context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
         context.waitTicks(3);
         float now = context.computeOnClient(mc -> mc.player.getYRot());
         this.check("dragging the picture turns the view (" + yaw + " to " + now + ")", Math.abs(now - yaw) > 0.5F);

         this.key(InputConstants.KEY_ESCAPE, 30);
         this.shot("after_escape");
         this.key(InputConstants.KEY_J, 20);
         this.check("J gives the controls back", context.computeOnClient(mc -> dev.ossphone.mc.Mc.screen() == null && PhoneRenderer.state().held()));
         this.shot("held_while_playing");
         this.key(InputConstants.KEY_Y, 40);
         this.check("Y puts the phone away", context.computeOnClient(mc -> !PhoneRenderer.state().held()));
         this.shot("put_away");
      }
   }

   protected void check(String what, boolean ok) {
      OssPhone.LOGGER.info("[PHONETEST] {} {}", ok ? "PASS" : "FAIL", what);
   }

   protected void shot(String name) {
      this.ctx.takeScreenshot(String.format("%02d_%s", ++this.shot, name));
      OssPhone.LOGGER.info("[PHONETEST] shot {} fps={}", name, this.ctx.computeOnClient(mc -> mc.getFps()));
   }

   protected void key(int key, int ticks) {
      this.ctx.getInput().pressKey(key);
      this.ctx.waitTicks(ticks);
   }

   protected void look(float yaw, float pitch) {
      this.ctx.runOnClient(mc -> {
         mc.player.setYRot(yaw);
         mc.player.setXRot(pitch);
      });
      this.ctx.waitTicks(10);
   }

   protected void unlock() {
      this.ctx.waitTicks(20);
      if (this.ctx.computeOnClient(mc -> PhoneRenderer.os().locked())) {
         Vector2f from = this.window(PhoneOS.W * 0.5F, PhoneOS.H - 20.0F);
         this.ctx.getInput().setCursorPos(from.x, from.y);
         this.ctx.waitTicks(2);
         this.ctx.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
         this.ctx.waitTicks(1);
         for (int i = 1; i <= 6; i++) {
            Vector2f to = this.window(PhoneOS.W * 0.5F, PhoneOS.H - 20.0F - i * 110.0F);
            this.ctx.getInput().setCursorPos(to.x, to.y);
            this.ctx.waitTicks(1);
         }
         this.ctx.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
         this.ctx.waitTicks(30);
      }
      this.check("swipe up unlocks", this.ctx.computeOnClient(mc -> !PhoneRenderer.os().locked()));
   }

   protected void app(String id) {
      this.ctx.runOnClient(mc -> PhoneRenderer.os().openApp(id));
      this.ctx.waitTicks(30);
   }

   protected void tap(float x, float y) {
      Vector2f p = this.window(x, y);
      this.ctx.getInput().setCursorPos(p.x, p.y);
      this.ctx.waitTicks(3);
      this.ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
      this.ctx.waitTicks(3);
   }

   /** A tap in sideways coordinates. */
   protected void tapLand(float u, float v) {
      this.tap(v, PhoneOS.H - u);
   }

   private long photos() {
      return this.ctx.computeOnClient(mc -> {
         Path dir = mc.gameDirectory.toPath().resolve("screenshots");
         if (!Files.isDirectory(dir)) {
            return 0L;
         }
         try (Stream<Path> files = Files.list(dir)) {
            return files.filter(f -> f.getFileName().toString().startsWith("ossphone_")).count();
         } catch (java.io.IOException e) {
            return -1L;
         }
      });
   }

   /** Window pixels where a point of the phone screen is drawn: the mod's own mouse mapping, inverted. */
   protected Vector2f window(float x, float y) {
      return this.ctx.computeOnClient(mc -> {
         int w = mc.getWindow().getGuiScaledWidth();
         int h = mc.getWindow().getGuiScaledHeight();
         double gx = w * 0.5;
         double gy = h * 0.5;
         for (int i = 0; i < 40; i++) {
            Vector2f c = PhoneRenderer.toCanvas(gx, gy, w, h);
            Vector2f cx = PhoneRenderer.toCanvas(gx + 0.5, gy, w, h).sub(c).mul(2.0F);
            Vector2f cy = PhoneRenderer.toCanvas(gx, gy + 0.5, w, h).sub(c).mul(2.0F);
            float det = cx.x * cy.y - cy.x * cx.y;
            float ex = x - c.x;
            float ey = y - c.y;
            gx += (ex * cy.y - ey * cy.x) / det;
            gy += (ey * cx.x - ex * cx.y) / det;
         }
         double s = (double)mc.getWindow().getScreenWidth() / w;
         return new Vector2f((float)(gx * s), (float)(gy * s));
      });
   }
}
