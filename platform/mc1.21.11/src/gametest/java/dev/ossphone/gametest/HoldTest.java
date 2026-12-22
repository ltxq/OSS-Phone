package dev.ossphone.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.OssConfig;
import dev.ossphone.comms.Comms;
import dev.ossphone.render.Hold.Way;
import dev.ossphone.render.PhoneRenderer;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import org.joml.Vector2f;

/** Settings, Phone Position in the real game: the hand stays on the phone; and both cameras of a video call. */
public final class HoldTest extends PhoneTest {
   @Override
   public void runTest(ClientGameTestContext context) {
      this.ctx = context;
      context.getInput().resizeWindow(1280, 720);
      try (TestSingleplayerContext world = context.worldBuilder().create()) {
         world.getClientWorld().waitForChunksRender();
         world.getServer().runCommand("time set noon");
         this.look(20.0F, 5.0F);
         this.key(InputConstants.KEY_Y, 40);
         context.runOnClient(mc -> PhoneRenderer.os().goHome());
         this.unlock();
         Object[][] ways = {
            {"usual", Way.USUAL}, {"tilt_out", new Way(0, 0, 20, 0, 0, 1)}, {"tilt_in", new Way(0, 0, -20, 0, 0, 1)}, {"turn_out", new Way(0, 0, 0, 25, 0, 1)},
            {"turn_in", new Way(0, 0, 0, -25, 0, 1)}, {"lean_back", new Way(0, 0, 0, 0, 20, 1)}, {"lean_forward", new Way(0, 0, 0, 0, -20, 1)},
            {"high_small", new Way(-2, 2, 0, 0, 0, 0.8F)}, {"corner", new Way(0.3F, -0.3F, 0, 21, 0, 0.8F)}, {"big", new Way(-0.05F, 0, 0, 10, 0, 1.2F)},
            {"all_a", new Way(2, 0.15F, 20, 25, -20, 0.8F)}, {"all_b", new Way(-0.2F, 2, -20, 12, -20, 0.8F)}, {"all_c", new Way(-2, 2, 20, 25, -20, 1.2F)}
         };
         for (int hand = 1; hand <= 2; hand++) {
            this.ways(ways, hand, false);
         }

         // The page itself, with the real mouse, while the real phone moves along.
         this.set(2, false, Way.USUAL);
         this.app("settings");
         this.tap(256.0F, 364.0F + 58.0F * 2.5F);
         context.waitTicks(10);
         this.pull(256.0F, 657.0F, 400.0F, 657.0F, "page_dragging");
         float tilt = context.computeOnClient(mc -> OssConfig.get().way(false).tilt());
         this.check("the tilt slider follows the mouse while the phone moves (" + tilt + ")", tilt < -11.0F && tilt > -16.0F);
         context.waitTicks(10);
         this.shot("page_after");
         this.pull(130.0F, 320.0F, 200.0F, 290.0F, "page_moving");
         Way moved = context.computeOnClient(mc -> OssConfig.get().way(false));
         this.check("dragging the little phone moves the real one " + moved, moved.x() < -0.05F && moved.y() > 0.02F);

         this.app("camera");
         this.key(InputConstants.KEY_R, 40);
         this.ways(ways, 2, true);
         this.ways(ways, 1, true);
         this.key(InputConstants.KEY_R, 40);
         this.set(2, false, Way.USUAL);
         this.set(2, true, Way.USUAL);

         // A video call, as far as the phone can tell.
         context.runOnClient(mc -> {
            PhoneRenderer.os().goHome();
            put("call", Comms.CallState.ACTIVE);
            put("camOn", true);
            put("frontCam", true);
         });
         context.waitTicks(80);
         this.key(InputConstants.KEY_Z, 30);
         BufferedImage front = this.sent("call_front");
         this.tap(512.0F * 0.7F, 842.0F);
         context.waitTicks(40);
         this.check("flip changes to the back camera", context.computeOnClient(mc -> !Comms.get().frontCamera()));
         BufferedImage back = this.sent("call_back");
         this.check("the two cameras show different pictures", differs(front, back) > 0.05);
         this.tap(512.0F * 0.7F, 842.0F);
         context.waitTicks(40);
         BufferedImage again = this.sent("call_front_again");
         this.check("flip goes back to the front camera", differs(front, again) < differs(back, again));
         context.runOnClient(mc -> OssConfig.get().setBlurBackground(true));
         context.waitTicks(30);
         this.sent("call_front_blurred");
         context.runOnClient(mc -> {
            OssConfig.get().setBlurBackground(false);
            put("camOn", false);
            put("call", Comms.CallState.IDLE);
         });
      }
   }

   private void ways(Object[][] ways, int hand, boolean side) {
      for (Object[] w : ways) {
         this.set(hand, side, (Way)w[1]);
         this.ctx.waitTicks(14);
         this.shot((side ? "side_" : "up_") + (hand == 1 ? "right_" : "left_") + w[0]);
      }
   }

   private void set(int hand, boolean side, Way way) {
      this.ctx.runOnClient(mc -> {
         OssConfig.get().setHand(hand);
         OssConfig.get().setWay(side, way, false);
      });
   }

   private void pull(float x, float y, float x2, float y2, String name) {
      Vector2f from = this.window(x, y);
      Vector2f to = this.window(x2, y2);
      this.ctx.getInput().setCursorPos(from.x, from.y);
      this.ctx.waitTicks(3);
      this.ctx.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
      for (int i = 1; i <= 8; i++) {
         this.ctx.getInput().setCursorPos(from.x + (to.x - from.x) * i / 8.0F, from.y + (to.y - from.y) * i / 8.0F);
         this.ctx.waitTicks(2);
      }

      this.ctx.waitTicks(10);
      this.shot(name);
      this.ctx.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
      this.ctx.waitTicks(4);
   }

   /** The picture the other side gets. */
   private BufferedImage sent(String name) {
      this.shot(name);
      BufferedImage img = this.ctx.computeOnClient(mc -> Comms.get().localPreview());
      this.check(name + ": there is a picture", img != null);
      if (img != null) {
         try {
            javax.imageio.ImageIO.write(img, "png", this.ctx.computeOnClient(mc -> mc.gameDirectory.toPath().resolve("sent_" + name + ".png")).toFile());
         } catch (java.io.IOException e) {
            this.check("saved " + e, false);
         }
      }

      return img;
   }

   private static double differs(BufferedImage a, BufferedImage b) {
      if (a == null || b == null) {
         return 0.0;
      }

      int n = 0;
      for (int y = 0; y < a.getHeight(); y += 4) {
         for (int x = 0; x < a.getWidth(); x += 4) {
            n += Math.abs((a.getRGB(x, y) >> 8 & 255) - (b.getRGB(x, y) >> 8 & 255)) > 24 ? 1 : 0;
         }
      }

      return n / (a.getWidth() * a.getHeight() / 16.0);
   }

   private static void put(String field, Object value) {
      try {
         Field f = Comms.class.getDeclaredField(field);
         f.setAccessible(true);
         f.set(Comms.get(), value);
      } catch (ReflectiveOperationException e) {
         throw new IllegalStateException(e);
      }
   }
}
