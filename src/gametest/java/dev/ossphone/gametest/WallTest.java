package dev.ossphone.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.OssConfig;
import dev.ossphone.render.PhoneRenderer;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import org.joml.Vector2f;

/** The lock and the home screen each with a wallpaper of their own. */
public final class WallTest extends CallTest {
   private long wall(boolean lock) {
      return this.ctx.computeOnClient(mc -> OssConfig.get().wallpaperKey(lock));
   }

   private void drag(float x, float y, float tx, float ty) {
      Vector2f a = this.window(x, y);
      this.ctx.getInput().setCursorPos(a.x, a.y);
      this.ctx.waitTicks(3);
      this.ctx.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
      this.ctx.waitTicks(2);
      for (int i = 1; i <= 8; i++) {
         Vector2f p = this.window(x + (tx - x) * i / 8.0F, y + (ty - y) * i / 8.0F);
         this.ctx.getInput().setCursorPos(p.x, p.y);
         this.ctx.waitTick();
      }

      this.ctx.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
      this.ctx.waitTicks(3);
   }

   /** Color of the home screen's wallpaper picture at a place from 0 to 1. */
   private Color at(double x, double y) throws java.io.IOException {
      Path file = this.ctx.computeOnClient(mc -> OssConfig.get().customWallpaperFile(false));
      BufferedImage img = ImageIO.read(file.toFile());
      return new Color(img.getRGB((int)(x * (img.getWidth() - 1)), (int)(y * (img.getHeight() - 1))));
   }

   private void locked(String name) {
      this.ctx.runOnClient(mc -> {
         PhoneRenderer.os().goHome();
         PhoneRenderer.os().lock();
      });
      this.ctx.waitTicks(30);
      this.shot("wall_lock_" + name);
      this.unlock();
      this.ctx.waitTicks(20);
      this.shot("wall_home_" + name);
   }

   @Override
   public void runTest(ClientGameTestContext context) {
      this.ctx = context;
      context.getInput().resizeWindow(1280, 720);
      try (TestSingleplayerContext world = context.worldBuilder().create()) {
         world.getConnection().waitForChunksRender();
         world.getServer().runCommand("time set noon");
         Path dir = context.computeOnClient(mc -> dev.ossphone.os.Device.get().photoDir());
         Files.createDirectories(dir);
         BufferedImage img = new BufferedImage(900, 1600, BufferedImage.TYPE_INT_RGB);
         Graphics2D g = img.createGraphics();
         g.setColor(new Color(30, 150, 70));
         g.fillRect(0, 0, 900, 1600);
         g.setColor(new Color(255, 220, 60));
         g.fillOval(200, 500, 500, 500);
         g.dispose();
         ImageIO.write(img, "png", dir.resolve("wall.png").toFile());

         context.runOnClient(mc -> OssConfig.get().setWallpaper(0, true, true));
         this.key(InputConstants.KEY_Y, 40);
         context.runOnClient(mc -> PhoneRenderer.os().goHome());
         this.unlock();
         this.app("settings");
         this.key(InputConstants.KEY_Z, 30);
         this.tap(256.0F, 364.0F + 58.0F * 4.5F);
         context.waitTicks(15);
         this.shot("wall_page");
         // Lock Screen, then Graphite.
         this.tap(256.0F, 461.0F);
         context.waitTicks(5);
         this.tap(325.0F, 620.0F);
         context.waitTicks(15);
         this.check("only the lock screen changes", this.wall(true) == 2 && this.wall(false) == 0);
         this.shot("wall_page_lock");
         this.locked("graphite");

         // The photo, from Photos, on the home screen.
         this.app("photos");
         context.waitTicks(20);
         this.ctx.runOnClient(mc -> PhoneRenderer.os().goHome());
         dir.resolve("wall.png").toFile().setLastModified(System.currentTimeMillis() + 60_000L);
         context.waitTicks(20);
         this.app("photos");
         context.waitTicks(20);
         this.tap(85.0F, 250.0F);
         context.waitTicks(20);
         this.tap(256.0F, 984.0F);
         context.waitTicks(20);
         this.shot("wall_crop");
         // Cancel leaves everything as it was.
         this.tap(60.0F, 104.0F);
         context.waitTicks(10);
         this.check("Cancel sets nothing", this.wall(false) == 0L && this.wall(true) == 2);
         this.tap(256.0F, 984.0F);
         context.waitTicks(20);
         // Twice as large by the slider, then the wheel; then to the top left corner of the picture.
         this.drag(97.0F, 926.0F, 200.0F, 926.0F);
         this.shot("wall_crop_slider");
         context.getInput().scroll(1.0);
         context.waitTicks(5);
         this.drag(120.0F, 400.0F, 480.0F, 800.0F);
         this.drag(120.0F, 400.0F, 480.0F, 800.0F);
         this.drag(120.0F, 400.0F, 480.0F, 800.0F);
         this.shot("wall_crop_moved");
         this.tap(256.0F, 988.0F);
         this.check("a photo only on the home screen", this.wait(100, () -> OssConfig.get().wallpaperKey(false) < 0L) && this.wall(true) == 2);
         // Back to the library: the next test starts there.
         this.tap(34.0F, 100.0F);
         Color corner = this.at(0.03, 0.03);
         Color far = this.at(0.97, 0.94);
         this.check("it is the corner that was chosen: " + corner + ", " + far, corner.getRed() < 90 && far.getRed() > 200);
         context.waitTicks(10);
         this.locked("photo");

         // The other way round: the lock screen keeps the photo while the home screen changes.
         context.runOnClient(mc -> {
            try {
               OssConfig.get().setCustomWallpaper(img, true, true);
            } catch (java.io.IOException e) {
               throw new IllegalStateException(e);
            }
         });
         this.check("both show the photo", this.wall(true) < 0L && this.wall(true) == this.wall(false));
         context.runOnClient(mc -> OssConfig.get().setWallpaper(1, false, true));
         this.check("the lock screen keeps the photo when the home screen changes", this.wall(true) < 0L && this.wall(false) == 1);
         this.locked("kept");
         this.app("settings");
         context.waitTicks(20);
         this.shot("wall_page_end");
         context.runOnClient(mc -> OssConfig.get().setWallpaper(0, true, true));
         this.check("Both makes them alike again", this.wall(true) == 0 && this.wall(false) == 0);
         context.runOnClient(mc -> {
            PhoneRenderer.os().goHome();
            dev.ossphone.mc.Mc.setScreen(null);
            PhoneRenderer.state().putAway();
         });
      } catch (java.io.IOException e) {
         throw new IllegalStateException(e);
      }
   }
}
