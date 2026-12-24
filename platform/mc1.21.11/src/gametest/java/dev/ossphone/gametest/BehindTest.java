package dev.ossphone.gametest;

import dev.ossphone.OssConfig;
import dev.ossphone.OssPhone;
import dev.ossphone.comms.Comms;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;

/** What is behind the player in a video call: red wall ahead, blue behind, lime to the west, yellow to the east. */
public final class BehindTest extends PhoneTest {
   @Override
   public void runTest(ClientGameTestContext context) {
      this.ctx = context;
      context.getInput().resizeWindow(1280, 720);
      try (TestSingleplayerContext world = context.worldBuilder().create()) {
         world.getClientWorld().waitForChunksRender();
         world.getServer().runCommand("time set noon");
         String at = "execute at @p run fill ";
         world.getServer().runCommand(at + "~-12 ~ ~12 ~12 ~9 ~12 red_concrete");
         world.getServer().runCommand(at + "~-12 ~ ~-12 ~12 ~5 ~-12 blue_concrete");
         world.getServer().runCommand(at + "~-12 ~ ~-12 ~-12 ~5 ~12 lime_concrete");
         world.getServer().runCommand(at + "~12 ~ ~-12 ~12 ~5 ~12 yellow_concrete");
         this.look(0.0F, 5.0F);
         context.waitTicks(20);
         context.runOnClient(mc -> OssConfig.get().setBlurBackground(false));
         this.shot("ahead");
         BufferedImage south = this.picture("south");
         this.check("behind is blue", is(south, 0.5, 'b') );
         this.look(45.0F, 5.0F);
         BufferedImage turned = this.picture("southwest");
         float edge = edge(turned, 0.08);
         this.check("turned to the south west: blue left, yellow right, the corner in the middle " + edge, Math.abs(edge - 0.5F) < 0.03F);
         this.look(35.0F, 5.0F);
         edge = edge(this.picture("less"), 0.08);
         this.check("ten degrees less: it is further right, by what the lens sees " + edge, Math.abs(edge - 0.79F) < 0.05F);
         this.look(-135.0F, 5.0F);
         BufferedImage back = this.back();
         edge = edge(back, 0.4);
         this.check("the back camera, not smeared or turned over: " + edge + ", " + back.getWidth() + "x" + back.getHeight(), Math.abs(edge - 0.5F) < 0.03F);
         this.look(0.0F, 5.0F);
         this.shot("ahead_still_the_same");
         float[] rot = context.computeOnClient(mc -> new float[]{mc.player.getYRot(), mc.player.getXRot()});
         this.check("the player still looks ahead", rot[0] == 0.0F && rot[1] == 5.0F);
         context.runOnClient(mc -> OssConfig.get().setBlurBackground(true));
         this.picture("blur");
         context.runOnClient(mc -> OssConfig.get().setBlurBackground(false));
         this.times("without", false);
         this.times("with", true);
      } catch (java.io.IOException e) {
         throw new java.io.UncheckedIOException(e);
      }
   }

   private void times(String name, boolean on) {
      int[] fps = new int[1];
      for (int i = 0; i < 60; i++) {
         float yaw = i * 3.0F;
         this.ctx.runOnClient(mc -> {
            mc.player.setYRot(yaw);
            if (on) {
               Comms.get().tryPicture();
            }
            fps[0] += mc.getFps();
         });
         this.ctx.waitTicks(1);
      }
      OssPhone.LOGGER.info("[PHONETEST] fps {} {}", name, fps[0] / 60);
   }

   private static int at(BufferedImage i, double x) {
      return i.getRGB((int)(i.getWidth() * x), (int)(i.getHeight() * 0.18));
   }

   private static String hex(BufferedImage i, double x) {
      return Integer.toHexString(at(i, x) & 0xFFFFFF);
   }

   private static boolean is(BufferedImage i, double x, char c) {
      // Beside the head, somewhat above the shoulders.
      for (double y = 0.02; y < 0.6; y += 0.02) {
         int p = i.getRGB(Math.min(i.getWidth() - 1, (int)(i.getWidth() * (x == 0.5 ? 0.04 : x))), (int)(i.getHeight() * y));
         int r = p >> 16 & 255;
         int g = p >> 8 & 255;
         int b = p & 255;
         if (c == 'b' && b > 90 && r < 70 && g < 70 || c == 'y' && r > 90 && g > 60 && b < 40) {
            return true;
         }
      }
      return false;
   }

   /** Where blue ends and yellow begins, so far down; -1 if they do not. */
   private static float edge(BufferedImage img, double down) {
      int y = (int)(img.getHeight() * down);
      int last = -1;
      for (int x = 0; x < img.getWidth(); x++) {
         int c = img.getRGB(x, y);
         boolean blue = (c & 255) > (c >> 16 & 255);
         if (blue) {
            last = x;
         }
      }

      int c = img.getRGB(img.getWidth() - 2, y);
      return last <= 0 || (c >> 16 & 255) < 80 ? -1.0F : (float)last / img.getWidth();
   }

   /** What the back camera of a call takes. */
   private BufferedImage back() throws java.io.IOException {
      BufferedImage[] got = new BufferedImage[1];
      this.ctx.runOnClient(mc -> dev.ossphone.camera.Lens.upright(1024, img -> got[0] = img));
      this.ctx.waitTicks(20);
      ImageIO.write(got[0], "png", FabricLoader.getInstance().getGameDir().resolve("faces/back_camera.png").toFile());
      return got[0];
   }

   private BufferedImage picture(String name) throws java.io.IOException {
      for (int i = 0; i < 30; i++) {
         this.ctx.runOnClient(mc -> Comms.get().tryPicture());
         this.ctx.waitTicks(1);
      }
      BufferedImage img = this.ctx.computeOnClient(mc -> Comms.get().tryPicture());
      Path dir = FabricLoader.getInstance().getGameDir().resolve("faces");
      Files.createDirectories(dir);
      ImageIO.write(img, "png", dir.resolve("behind_" + name + ".png").toFile());
      return img;
   }
}
