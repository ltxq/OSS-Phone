package dev.ossphone.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.OssConfig;
import dev.ossphone.camera.ClipPlayer;
import dev.ossphone.camera.Clips;
import dev.ossphone.camera.Looks;
import dev.ossphone.comms.Comms;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.PhotoRoll;
import dev.ossphone.render.PhoneRenderer;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import org.joml.Vector2f;

/** Everything the camera app takes, and the changes Photos makes to it. */
public final class CameraTest extends CallTest {
   private static final float MID = PhoneOS.W * 0.5F;
   private int kept;

   private List<Path> mine() {
      return this.ctx.computeOnClient(mc -> PhotoRoll.library().stream().filter(p -> p.getFileName().toString().startsWith("ossphone_")).toList());
   }

   /** Opens the newest file of a kind: the test's own screenshots are in the library as well. */
   private void open(String kind, double longer) {
      this.ctx.runOnClient(mc -> PhoneRenderer.os().goHome());
      this.ctx.waitTicks(20);
      this.app("photos");
      int i = this.ctx.computeOnClient(mc -> {
         List<Path> all = PhotoRoll.library();
         for (int k = 0; k < all.size(); k++) {
            String name = all.get(k).getFileName().toString();
            if (name.startsWith("ossphone_") && name.endsWith(kind) && (!kind.equals(".mp4") || PhotoRoll.length(all.get(k)) > longer)) {
               return k;
            }
         }

         return -1;
      });
      this.log("opens " + kind + " at " + i);
      this.tap(85.0F + i % 3 * 171.0F, 250.0F + i / 3 * 171.0F);
      this.ctx.waitTicks(20);
   }

   private void log(String what) {
      dev.ossphone.OssPhone.LOGGER.info("[PHONETEST] {}", what);
   }

   private double length() {
      Path p = this.mine().get(0);
      return this.ctx.computeOnClient(mc -> PhotoRoll.length(p));
   }

   private boolean more(int before) {
      return this.wait(120, () -> {
         List<Path> now = this.mine();
         if (now.size() <= before) {
            return false;
         }

         try {
            return Files.size(now.get(0)) > 0L && (PhotoRoll.video(now.get(0)) || ImageIO.read(now.get(0).toFile()) != null);
         } catch (Exception e) {
            return false;
         }
      });
   }

   /** Copies the newest file to a name that says what it is, for looking at it afterwards. */
   private BufferedImage keep(String name) {
      try {
         Path p = this.mine().get(0);
         String kind = p.toString().substring(p.toString().lastIndexOf('.'));
         Path to = Path.of("taken").toAbsolutePath();
         Files.createDirectories(to);
         Files.copy(p, to.resolve(String.format("%02d_%s%s", ++this.kept, name, kind)), StandardCopyOption.REPLACE_EXISTING);
         return kind.equals(".mp4") ? null : ImageIO.read(p.toFile());
      } catch (java.io.IOException e) {
         throw new IllegalStateException(e);
      }
   }

   private BufferedImage photo(String name) {
      int before = this.mine().size();
      this.tap(MID, 960.0F);
      this.check(name + " is saved", this.more(before));
      BufferedImage img = this.keep(name);
      this.ctx.waitTicks(10);
      return img;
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

   /** How much changes from one pixel to the next: blurred pictures have little of it. */
   private static double detail(BufferedImage img, int x0, int y0, int w, int h) {
      double sum = 0.0;
      for (int y = y0; y < y0 + h; y++) {
         for (int x = x0; x < x0 + w; x++) {
            sum += Math.abs((img.getRGB(x, y) >> 8 & 255) - (img.getRGB(x + 1, y) >> 8 & 255));
         }
      }

      return sum / (w * h);
   }

   @Override
   public void runTest(ClientGameTestContext context) {
      this.ctx = context;
      context.getInput().resizeWindow(1280, 720);
      try (TestSingleplayerContext world = context.worldBuilder().create()) {
         world.getConnection().waitForChunksRender();
         var server = world.getServer();
         server.runCommand("time set noon");
         server.runCommand("gamerule minecraft:advance_time false");
         server.runCommand("execute as @a at @s run tp @s ~ ~ ~ 0 0");
         server.runCommand("execute at @p run fill ~-14 ~ ~16 ~14 ~9 ~16 minecraft:bookshelf");
         server.runCommand("execute at @p run fill ~-14 ~ ~-16 ~14 ~5 ~-16 minecraft:bricks");
         server.runCommand("execute at @p run fill ~16 ~ ~-14 ~16 ~7 ~14 minecraft:diamond_block");
         server.runCommand("execute at @p run fill ~-16 ~ ~-14 ~-16 ~3 ~14 minecraft:gold_block");
         server.runCommand("execute at @p run summon minecraft:villager ~ ~ ~3 {NoAI:1b,Silent:1b,Rotation:[180f,0f]}");
         context.runOnClient(mc -> OssConfig.get().setAlerts(0));
         this.key(InputConstants.KEY_Y, 40);
         context.runOnClient(mc -> PhoneRenderer.os().goHome());
         this.unlock();
         dev.ossphone.comms.Comms.get().wake();
         this.check("the page for videos is there", this.wait(400, () -> Comms.get().pageReady()));
         this.app("camera");
         this.key(InputConstants.KEY_Z, 40);
         context.waitTicks(60);
         this.shot("camera_photo");
         BufferedImage plain = this.photo("photo");
         this.check("a photo is 3 to 4", Math.abs(plain.getWidth() * 4 - plain.getHeight() * 3) <= 4);

         // Zoom: 10 times, and still sharp.
         this.tap(MID + 75.0F, 790.0F);
         context.waitTicks(30);
         this.shot("camera_zoomed");
         BufferedImage near = this.photo("zoomed");
         this.check("a zoomed photo keeps its size: " + near.getWidth() + " x " + near.getHeight(), near.getWidth() == plain.getWidth());
         this.tap(MID - 75.0F, 790.0F);

         // Portrait.
         this.tap(MID + 105.0F, 868.0F);
         context.waitTicks(40);
         this.shot("camera_portrait_mode");
         BufferedImage portrait = this.photo("portrait");
         int w = portrait.getWidth();
         int h = portrait.getHeight();
         double before = detail(plain, 4, h * 3 / 10, w / 4, h / 7);
         double after = detail(portrait, 4, h * 3 / 10, w / 4, h / 7);
         double face = detail(plain, w * 45 / 100, h * 44 / 100, w / 10, h / 8);
         double faceAfter = detail(portrait, w * 45 / 100, h * 44 / 100, w / 10, h / 8);
         this.check(String.format("the background is blurred (%.1f to %.1f), the face is not (%.1f to %.1f)", before, after, face, faceAfter), after < before * 0.4 && faceAfter > face * 0.8);

         // Panorama.
         this.tap(MID + 90.0F, 868.0F);
         context.waitTicks(20);
         this.shot("camera_pano_mode");
         BufferedImage pano = this.photo("pano");
         this.check("a panorama is wide: " + pano.getWidth() + " x " + pano.getHeight(), pano.getWidth() > pano.getHeight() * 5 / 2);
         this.check("the view is back", context.computeOnClient(mc -> Math.abs(mc.player.getYRot()) < 0.5F && Math.abs(mc.player.getXRot()) < 0.5F));

         // Back to photos: filter, HDR and the stamp.
         this.tap(MID - 180.0F, 868.0F);
         context.waitTicks(20);
         this.tap(256.0F, 104.0F);
         this.tap(360.0F, 104.0F);
         this.tap(464.0F, 104.0F);
         context.waitTicks(20);
         this.tap(MID - 27.0F - 55.0F + 25.0F, 700.0F);
         context.waitTicks(20);
         this.shot("camera_filters");
         this.photo("filter_hdr_stamp");
         this.tap(256.0F, 104.0F);
         this.tap(464.0F, 104.0F);

         // Many in a row.
         int n = this.mine().size();
         Vector2f s = this.window(MID, 960.0F);
         context.getInput().setCursorPos(s.x, s.y);
         context.waitTicks(3);
         context.getInput().holdMouseFor(InputConstants.MOUSE_BUTTON_LEFT, 40);
         context.waitTicks(40);
         int many = this.mine().size() - n;
         this.check("holding the shutter takes many: " + many, many >= 6);

         // The countdown.
         this.tap(152.0F, 104.0F);
         n = this.mine().size();
         this.tap(MID, 960.0F);
         context.waitTicks(20);
         this.shot("camera_countdown");
         int early = this.mine().size() - n;
         this.check("the timer waits, then takes one", early == 0 && this.more(n));
         this.tap(152.0F, 104.0F);
         this.tap(152.0F, 104.0F);

         // Night and flash.
         server.runCommand("time set midnight");
         context.waitTicks(40);
         BufferedImage dark = this.photo("night");
         this.tap(48.0F, 104.0F);
         this.tap(48.0F, 104.0F);
         context.waitTicks(10);
         BufferedImage lit = this.photo("flash");
         float a = Looks.brightness(Looks.cut(dark, new int[]{w * 4 / 10, h * 4 / 10, w / 5, h / 4}));
         float b = Looks.brightness(Looks.cut(lit, new int[]{w * 4 / 10, h * 4 / 10, w / 5, h / 4}));
         this.check(String.format("the flash lights what is near (%.0f to %.0f)", a, b), b > a * 1.6F);
         this.check("no night vision is left", context.computeOnClient(mc -> mc.player.getActiveEffectsMap().isEmpty()));
         this.tap(48.0F, 104.0F);
         server.runCommand("time set noon");
         context.waitTicks(20);

         // A video with the sounds of the game.
         this.tap(MID - 90.0F, 868.0F);
         context.waitTicks(20);
         this.shot("camera_video_mode");
         n = this.mine().size();
         this.tap(MID, 960.0F);
         this.check("it records", this.wait(20, () -> Clips.get().state() == Clips.State.RECORDING));
         for (int i = 0; i < 8; i++) {
            server.runCommand("execute as @a at @s run playsound minecraft:block.bell.use block @s ~" + (i % 2 == 0 ? 4 : -4) + " ~ ~ 1 1");
            int turn = i;
            context.runOnClient(mc -> mc.player.setYRot(turn * 6.0F));
            context.waitTicks(10);
         }

         this.shot("camera_recording");
         this.tap(MID, 960.0F);
         this.check("a video is saved: " + Clips.get().state(), this.wait(300, () -> Clips.get().state() == Clips.State.IDLE) && this.more(n));
         this.log("video says " + Clips.get().message() + ", " + this.length() + " s");
         this.keep("video");
         context.runOnClient(mc -> mc.player.setYRot(0.0F));

         // A time-lapse.
         this.tap(MID - 105.0F, 868.0F);
         context.waitTicks(20);
         n = this.mine().size();
         this.tap(MID, 960.0F);
         context.waitTicks(100);
         this.shot("camera_lapse");
         this.tap(MID, 960.0F);
         this.check("a time-lapse is saved", this.wait(300, () -> Clips.get().state() == Clips.State.IDLE) && this.more(n));
         double lapse = this.length();
         this.check("5 seconds become less than one: " + lapse, lapse > 0.2 && lapse < 0.8);
         this.keep("lapse");

         // Watching the video.
         this.tap(78.0F, 960.0F);
         context.waitTicks(40);
         this.shot("photos_library");
         this.open(".mp4", 2.0);
         this.tap(MID, 546.0F);
         this.check("the video plays", this.wait(120, () -> ClipPlayer.get().picture() != null && ClipPlayer.get().at() > 1.0));
         this.shot("photos_video");
         this.tap(MID, 546.0F);
         context.waitTicks(10);
         double at = ClipPlayer.get().at();
         context.waitTicks(20);
         this.check("it pauses", ClipPlayer.get().paused() && ClipPlayer.get().at() == at);
         this.tap(MID, 930.0F);
         context.waitTicks(10);
         this.shot("photos_video_paused");
         this.tap(MID, 546.0F);
         this.check("it plays to its end", this.wait(160, () -> ClipPlayer.get().paused() && ClipPlayer.get().at() > 3.0));
         this.key(InputConstants.KEY_ESCAPE, 10);

         // Changing a photo.
         this.open(".png", 0.0);
         this.tap(76.0F, 984.0F);
         context.waitTicks(10);
         this.drag(MID, 764.0F, 340.0F, 764.0F);
         this.drag(MID, 908.0F, 400.0F, 908.0F);
         this.shot("edit_light");
         this.tap(MID - 102.0F, 680.0F);
         this.tap(68.0F + 94.0F, 770.0F);
         this.shot("edit_filter");
         this.tap(MID, 680.0F);
         this.tap(14.0F + 81.0F + 37.0F, 758.0F);
         this.tap(80.0F, 852.0F);
         this.shot("edit_crop");
         this.tap(MID + 102.0F, 680.0F);
         this.drag(180.0F, 300.0F, 330.0F, 480.0F);
         this.drag(330.0F, 300.0F, 180.0F, 480.0F);
         this.shot("edit_draw");
         this.tap(MID + 204.0F, 680.0F);
         context.waitTicks(20);
         this.tap(100.0F, 800.0F);
         context.waitTicks(20);
         this.drag(MID, 397.0F, 150.0F, 250.0F);
         this.shot("edit_emoji");
         n = this.mine().size();
         this.tap(460.0F, 102.0F);
         this.check("the changed photo is a new one", this.more(n));
         BufferedImage changed = this.keep("edited");
         this.check("it is square: " + changed.getWidth() + " x " + changed.getHeight(), Math.abs(changed.getWidth() - changed.getHeight()) <= 2);
         context.waitTicks(20);
         this.shot("edit_saved");
         this.key(InputConstants.KEY_ESCAPE, 10);

         // Sideways.
         this.app("camera");
         context.waitTicks(20);
         this.key(InputConstants.KEY_R, 60);
         this.shot("camera_sideways");
         this.key(InputConstants.KEY_R, 40);
         context.runOnClient(mc -> {
            dev.ossphone.mc.Mc.setScreen(null);
            PhoneRenderer.state().putAway();
         });
         context.waitTicks(10);
      }
   }
}
