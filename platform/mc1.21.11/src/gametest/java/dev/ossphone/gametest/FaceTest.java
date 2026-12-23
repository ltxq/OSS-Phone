package dev.ossphone.gametest;

import dev.ossphone.OssConfig;
import dev.ossphone.render.SelfieAngle;
import dev.ossphone.render.SelfieCam;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;

/** The player's own picture in a video call: the arm holds the lens, and no phone is in it. */
public final class FaceTest extends PhoneTest {
   @Override
   public void runTest(ClientGameTestContext context) {
      this.ctx = context;
      context.getInput().resizeWindow(1280, 720);
      try (TestSingleplayerContext world = context.worldBuilder().create()) {
         world.getClientWorld().waitForChunksRender();
         this.look(20.0F, 5.0F);
         this.key(com.mojang.blaze3d.platform.InputConstants.KEY_Y, 40);
         // The ends of what can be set: the arm goes to the lens everywhere.
         for (float[] n : new float[][]{{0, 0, 1.6F, 58}, {30, 12, 1.7F, 62}, {16, 0, 2.1F, 72}, {40, 35, 1.65F, 62}, {40, -35, 1.65F, 62}, {-15, 35, 1.65F, 62}, {-15, -35, 1.65F, 62}, {15, 0, 1.3F, 80}, {15, 0, 2.2F, 46}}) {
            this.ctx.runOnClient(mc -> OssConfig.get().setSelfieAngle(SelfieAngle.of(n), false));
            context.waitTicks(6);
            this.face("angle" + Math.round(n[0]) + "_" + Math.round(n[1]) + "_" + Math.round(n[2] * 100) + "_" + Math.round(n[3]));
         }

         this.ctx.runOnClient(mc -> OssConfig.get().setSelfieAngle(SelfieAngle.USUAL, false));
         context.waitTicks(6);
         this.face("straight");
         this.look(20.0F, 35.0F);
         this.face("down");
         this.look(20.0F, -30.0F);
         this.face("up");
         this.look(20.0F, 5.0F);
         world.getServer().runCommand("item replace entity @p weapon.mainhand with diamond_sword");
         world.getServer().runCommand("item replace entity @p weapon.offhand with shield");
         context.waitTicks(20);
         this.face("sword");
         context.runOnClient(mc -> OssConfig.get().setHand(1));
         context.waitTicks(20);
         this.face("right");
         context.runOnClient(mc -> OssConfig.get().setHand(0));
         this.page();
      } catch (java.io.IOException e) {
         throw new java.io.UncheckedIOException(e);
      }
   }

   /** Settings, Video Call Angle: the live picture, a preset, a slider and dragging the picture. */
   private void page() {
      this.unlock();
      this.app("settings");
      this.key(com.mojang.blaze3d.platform.InputConstants.KEY_Z, 30);
      // The rows below the edge: the page is pulled up as far as it goes.
      this.ctx.runOnClient(mc -> dev.ossphone.render.PhoneRenderer.os().scroll(256.0F, 600.0F, -20.0));
      this.ctx.waitTicks(5);
      this.shot("settings_angle_row");
      this.tap(256.0F, 1016.0F - 244.0F + 58.0F * 1.5F);
      this.ctx.waitTicks(25);
      this.shot("angle_page");
      BufferedImage one = this.ctx.computeOnClient(mc -> dev.ossphone.os.Device.get().callPicture());
      this.ctx.waitTicks(10);
      this.check("the page has a live picture", one != null && one != this.ctx.computeOnClient(mc -> dev.ossphone.os.Device.get().callPicture()));
      this.tap(390.0F, 132.0F + 92.0F * 2.0F + 40.0F);
      this.ctx.waitTicks(10);
      this.check("From Above is set", this.ctx.computeOnClient(mc -> OssConfig.get().selfieAngle()).up() == 30.0F);
      this.shot("angle_above");
      this.tap(464.0F, 612.0F + 72.0F * 2.0F + 46.0F);
      this.ctx.waitTicks(10);
      this.check("the distance goes to its most", this.ctx.computeOnClient(mc -> OssConfig.get().selfieAngle()).distance() > 2.15F);
      this.ctx.runOnClient(mc -> {
         var os = dev.ossphone.render.PhoneRenderer.os();
         os.press(150.0F, 300.0F);
         os.drag(70.0F, 260.0F);
         os.release(70.0F, 260.0F);
      });
      this.ctx.waitTicks(10);
      SelfieAngle now = this.ctx.computeOnClient(mc -> OssConfig.get().selfieAngle());
      this.check("dragging the picture turns the lens: " + now, Math.abs(now.up() - 22.0F) < 0.1F && Math.abs(now.side() + 8.0F) < 0.1F);
      this.shot("angle_dragged");
      this.tap(256.0F, 953.0F);
      this.ctx.waitTicks(10);
      this.check("and Reset brings the usual back", this.ctx.computeOnClient(mc -> OssConfig.get().selfieAngle()).equals(SelfieAngle.USUAL));
   }

   private void face(String name) throws java.io.IOException {
      BufferedImage before = SelfieCam.latest();
      for (int i = 0; i < 40 && (SelfieCam.latest() == before || i < 6); i++) {
         SelfieCam.request();
         this.ctx.waitTicks(1);
      }

      BufferedImage img = SelfieCam.latest();
      this.check("a picture of the player: " + name, img != null && img != before);
      Path dir = FabricLoader.getInstance().getGameDir().resolve("faces");
      Files.createDirectories(dir);
      BufferedImage out = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_RGB);
      java.awt.Graphics2D g = out.createGraphics();
      g.setColor(new java.awt.Color(120, 168, 255));
      g.fillRect(0, 0, out.getWidth(), out.getHeight());
      g.drawImage(img, 0, 0, null);
      g.dispose();
      ImageIO.write(out, "png", dir.resolve(name + ".png").toFile());
      // The arm runs out of the lower half at the side of the hand; as in a mirror it is turned over later.
      boolean left = this.ctx.computeOnClient(mc -> OssConfig.get().leftHand());
      int arm = 0;
      for (int y = img.getHeight() / 2; y < img.getHeight(); y++) {
         if (img.getRGB(left ? img.getWidth() - 3 : 2, y) >>> 24 != 0) {
            arm++;
         }
      }

      this.check("the arm goes to the lens: " + name + " " + arm * 200 / img.getHeight() + "%", arm > img.getHeight() / 10);
   }
}
