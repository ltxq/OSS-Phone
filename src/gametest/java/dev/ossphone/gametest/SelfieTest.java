package dev.ossphone.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.OssConfig;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.PhotoRoll;
import dev.ossphone.render.PhoneRenderer;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/** The arm that holds the phone is in the selfie, as it is while aiming. */
public final class SelfieTest extends PhoneTest {
   private boolean sideways;
   private int taken;

   private void selfie(String name) throws java.io.IOException {
      this.shot("aim_" + name);
      if (this.sideways) {
         this.tapLand(100.0F, PhoneOS.LH * 0.5F);
      } else {
         this.tap(PhoneOS.W * 0.5F, 960.0F);
      }

      this.ctx.waitTicks(40);
      Path file = this.ctx.computeOnClient(mc -> PhotoRoll.all().stream().filter(p -> p.getFileName().toString().startsWith("ossphone_")).findFirst().orElse(null));
      this.check("a selfie is saved: " + name, file != null);
      Files.copy(file, file.resolveSibling(String.format("selfie_%02d_%s.png", ++this.taken, name)), StandardCopyOption.REPLACE_EXISTING);
      BufferedImage img = ImageIO.read(file.toFile());
      // The arm leaves the picture low on the other side of the hand that holds the phone (it is seen from the
      // front); behind it is only grass or sky.
      boolean left = this.ctx.computeOnClient(mc -> OssConfig.get().leftHand());
      int x = left ? img.getWidth() - 4 : 3;
      int arm = 0;
      for (int y = img.getHeight() / 2; y < img.getHeight(); y++) {
         int c = img.getRGB(x, y);
         int r = c >> 16 & 255;
         int green = c >> 8 & 255;
         int b = c & 255;
         if (!(green > r + 12 && green > b + 12) && !(b > r + 40)) {
            arm++;
         }
      }

      // Sideways it is out at the bottom before it gets to the side.
      int low = 0;
      for (int i = 0; i < img.getWidth() / 3; i++) {
         int c = img.getRGB(left ? img.getWidth() - 1 - i : i, img.getHeight() - 4);
         if (!((c >> 8 & 255) > (c >> 16 & 255) + 12 && (c >> 8 & 255) > (c & 255) + 12)) {
            low++;
         }
      }

      int part = Math.max(arm * 200 / img.getHeight(), low * 300 / img.getWidth());
      this.check("the arm is in the selfie " + name + ": " + part + "% of the lower side", part >= 15);
   }

   //? if >=26.4 {
   /*/^* Another color for each pixel, clear at the right. ^/
   private static int skin(int x, int y) {
      return x > 48 ? 0 : 0xFF000000 | x * 4 << 16 | y * 4 << 8 | 40;
   }
   *///?}

   @Override
   public void runTest(ClientGameTestContext context) {
      this.ctx = context;
      context.getInput().resizeWindow(1280, 720);
      try (TestSingleplayerContext world = context.worldBuilder().create()) {
         world.getConnection().waitForChunksRender();
         world.getServer().runCommand("time set noon");
         this.look(20.0F, 0.0F);
         this.key(InputConstants.KEY_Y, 40);
         context.runOnClient(mc -> PhoneRenderer.os().goHome());
         this.unlock();
         //? if >=26.4 {
         /*// A skin from Mojang is only on the graphics card: it is read back from there.
         var id = net.minecraft.resources.Identifier.fromNamespaceAndPath("ossphone", "test_skin");
         java.util.concurrent.atomic.AtomicReference<java.awt.image.BufferedImage> got = new java.util.concurrent.atomic.AtomicReference<>();
         context.runOnClient(mc -> {
            try (var made = new com.mojang.blaze3d.platform.NativeImage(64, 64, true)) {
               for (int i = 0; i < 4096; i++) {
                  made.setPixel(i % 64, i / 64, skin(i % 64, i / 64));
               }

               mc.getTextureManager().registerProvider(id, new net.minecraft.client.renderer.texture.ExternalTextureProvider(net.minecraft.client.renderer.texture.TextureResources.from2dImage(() -> "test skin", made)));
            }

            dev.ossphone.mc.Mc.picture(id, got::set);
         });
         context.waitTicks(20);
         int wrong = got.get() == null ? -1 : 0;
         for (int i = 0; i < 4096 && got.get() != null; i++) {
            wrong += got.get().getRGB(i % 64, i / 64) == skin(i % 64, i / 64) ? 0 : 1;
         }

         this.check("a skin comes back from the graphics card as it was: " + wrong + " wrong", wrong == 0);
         *///?}
         this.app("camera");
         this.key(InputConstants.KEY_Z, 30);
         context.waitTicks(20);
         this.tap(PhoneOS.W - 80.0F, 960.0F);
         context.waitTicks(50);
         this.check("flip starts the selfie view", context.computeOnClient(mc -> PhoneRenderer.selfieView()));
         this.selfie("straight");
         this.look(20.0F, 35.0F);
         this.selfie("down");
         this.look(20.0F, -35.0F);
         this.selfie("up");
         this.look(75.0F, 0.0F);
         this.selfie("turned");
         context.runOnClient(mc -> OssConfig.get().setHand(1));
         context.waitTicks(20);
         this.selfie("other_hand");
         context.runOnClient(mc -> OssConfig.get().setHand(0));
         this.key(InputConstants.KEY_R, 40);
         this.sideways = true;
         this.look(20.0F, 0.0F);
         this.selfie("sideways");
         // As it was, for the tests after this one.
         this.tapLand(100.0F, dev.ossphone.os.PhoneOS.LH - 80.0F);
         context.waitTicks(40);
         this.key(InputConstants.KEY_R, 40);
         this.check("back to the other camera, upright", context.computeOnClient(mc -> !PhoneRenderer.selfieView() && !PhoneRenderer.os().landscapeActive()));
         this.key(InputConstants.KEY_ESCAPE, 30);
         context.runOnClient(mc -> {
            dev.ossphone.mc.Mc.setScreen(null);
            PhoneRenderer.state().putAway();
         });
         context.waitTicks(20);
      } catch (java.io.IOException e) {
         throw new IllegalStateException(e);
      }
   }
}
