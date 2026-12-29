package dev.ossphone.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.render.PhoneRenderer;
import java.awt.image.BufferedImage;
import java.io.IOException;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import org.joml.Vector2f;

/**
 * The phone shows when a shader mod leaves the game's own hands out of its hand step, as Iris does. Here without Iris,
 * for the Minecraft versions before 26.3; there IrisTest does it with Iris itself.
 */
public class LeftOutTest extends PhoneTest {
   /** While this is true the game's hands are left out (LeaveHandsOutMixin). */
   public static volatile boolean leaveOut;
   /** How often they were. */
   public static volatile int times;

   BufferedImage picture(String name) throws IOException {
      return ImageIO.read(this.ctx.takeScreenshot(name).toFile());
   }

   /** The colors down the middle of the phone's screen, away from the clock. */
   int[] screen(BufferedImage img) {
      int[] colors = new int[8];
      int[] gui = this.ctx.computeOnClient(mc -> new int[]{mc.getWindow().getScreenWidth(), mc.getWindow().getScreenHeight()});
      for (int i = 0; i < colors.length; i++) {
         Vector2f p = this.window(PhoneOS.W * (i % 2 == 0 ? 0.2F : 0.8F), PhoneOS.H * (0.4F + 0.06F * i));
         int x = Math.round(p.x * img.getWidth() / gui[0]);
         int y = Math.round(p.y * img.getHeight() / gui[1]);
         colors[i] = img.getRGB(Math.max(0, Math.min(img.getWidth() - 1, x)), Math.max(0, Math.min(img.getHeight() - 1, y)));
      }

      return colors;
   }

   static int apart(int[] a, int[] b) {
      int most = 0;
      for (int i = 0; i < a.length; i++) {
         for (int s = 0; s <= 16; s += 8) {
            most = Math.max(most, Math.abs((a[i] >> s & 255) - (b[i] >> s & 255)));
         }
      }

      return most;
   }

   @Override
   public void runTest(ClientGameTestContext context) {
      this.ctx = context;
      context.getInput().resizeWindow(1280, 720);
      try (TestSingleplayerContext world = context.worldBuilder().create()) {
         world.getConnection().waitForChunksRender();
         world.getServer().runCommand("time set noon");
         world.getServer().runCommand("gamemode creative @a");
         this.key(InputConstants.KEY_Y, 40);
         int[] hand = this.screen(this.picture("left_with_hands"));
         leaveOut = true;
         context.waitTicks(10);
         this.check("the game's hands are left out", times > 0);
         int[] alone = this.screen(this.picture("left_out_hand"));
         this.key(InputConstants.KEY_Z, 30);
         int[] nearAlone = this.screen(this.picture("left_out_near"));
         leaveOut = false;
         context.waitTicks(10);
         int[] near = this.screen(this.picture("left_with_hands_near"));
         this.check("the phone's screen looks the same, " + apart(hand, alone) + " apart in the hand and " + apart(near, nearAlone) + " near", apart(hand, alone) <= 12 && apart(near, nearAlone) <= 12);
         leaveOut = true;
         context.runOnClient(mc -> PhoneRenderer.os().goHome());
         this.unlock();
         this.picture("left_out_home");
      } catch (IOException e) {
         throw new IllegalStateException(e);
      } finally {
         leaveOut = false;
      }
   }
}
