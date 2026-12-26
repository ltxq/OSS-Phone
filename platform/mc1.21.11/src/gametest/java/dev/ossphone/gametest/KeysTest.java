package dev.ossphone.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.comms.Comms;
import dev.ossphone.mc.Mc;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.render.PhoneRenderer;
import dev.ossphone.ui.PhoneUiScreen;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;

/** F1, F3, F5 and keys of other mods while the phone is used, and a call's picture in the views from outside. */
public final class KeysTest extends PhoneTest {
   private boolean using() {
      return this.ctx.computeOnClient(mc -> PhoneUiScreen.isOpen());
   }

   private boolean held() {
      return this.ctx.computeOnClient(mc -> PhoneRenderer.state().held());
   }

   private CameraType view() {
      return this.ctx.computeOnClient(mc -> mc.options.getCameraType());
   }

   private boolean debug() {
      return this.ctx.computeOnClient(mc -> mc.debugEntries.isOverlayVisible());
   }

   @Override
   public void runTest(ClientGameTestContext context) {
      this.ctx = context;
      context.getInput().resizeWindow(1280, 720);
      try (TestSingleplayerContext world = context.worldBuilder().create()) {
         world.getClientWorld().waitForChunksRender();
         this.key(InputConstants.KEY_Y, 40);
         context.runOnClient(mc -> PhoneRenderer.os().goHome());
         this.unlock();
         this.check("the phone is used", this.using());

         this.key(InputConstants.KEY_F3, 10);
         this.check("F3 shows the debug page over the phone", this.debug() && this.using());
         this.shot("keys_f3");
         this.key(InputConstants.KEY_F3, 10);
         this.check("and takes it away", !this.debug() && this.using());
         boolean boxes = this.boxes();
         context.getInput().holdKey(InputConstants.KEY_F3);
         context.waitTicks(3);
         boolean down = context.computeOnClient(mc -> mc.options.keyDebugModifier.isDown());
         this.key(InputConstants.KEY_B, 3);
         boolean other = this.boxes() != boxes;
         context.getInput().releaseKey(InputConstants.KEY_F3);
         context.waitTicks(5);
         this.check("F3 and B are for the game (F3 down " + down + ", boxes " + other + ")", other && this.boxes() != boxes);
         this.check("without the debug page", this.using() && !this.debug());
         context.getInput().holdKey(InputConstants.KEY_F3);
         context.waitTicks(3);
         this.key(InputConstants.KEY_B, 3);
         context.getInput().releaseKey(InputConstants.KEY_F3);
         context.waitTicks(5);

         context.runOnClient(mc -> PhoneRenderer.os().openApp("notes"));
         context.waitTicks(30);
         this.key(InputConstants.KEY_F3, 10);
         this.check("in an app too", this.debug() && this.using());
         this.key(InputConstants.KEY_F3, 10);
         context.runOnClient(mc -> PhoneRenderer.os().goHome());
         context.waitTicks(20);

         this.key(InputConstants.KEY_F1, 10);
         this.check("F1 hides the HUD, and the phone stays in the hand", context.computeOnClient(mc -> Mc.hudHidden()) && !this.using() && this.held());
         this.key(InputConstants.KEY_F1, 10);
         this.check("and brings it back", !context.computeOnClient(mc -> Mc.hudHidden()) && this.held());
         this.key(InputConstants.KEY_J, 20);
         this.check("the phone is used again", this.using());

         this.key(InputConstants.KEY_F5, 10);
         this.check("F5 shows the player from outside, once", this.view() == CameraType.THIRD_PERSON_BACK && !this.using() && this.held());
         this.shot("keys_f5");
         this.key(InputConstants.KEY_J, 20);
         this.check("using it again goes back into the player", this.view() == CameraType.FIRST_PERSON && this.using());

         // A video call with the back camera, as far as the phone can tell.
         context.runOnClient(mc -> {
            put("call", Comms.CallState.ACTIVE);
            put("camOn", true);
            put("frontCam", false);
         });
         context.waitTicks(60);
         BufferedImage first = this.picture();
         this.key(InputConstants.KEY_F5, 40);
         BufferedImage before = this.picture();
         context.runOnClient(mc -> mc.player.setYRot(mc.player.getYRot() + 120.0F));
         context.waitTicks(40);
         BufferedImage after = this.picture();
         this.check("the call has a picture", first != null && before != null);
         this.check("and it goes on from outside", before != after);
         context.runOnClient(mc -> {
            put("camOn", false);
            put("call", Comms.CallState.IDLE);
         });
         this.key(InputConstants.KEY_F11, 10);
         this.key(InputConstants.KEY_F11, 10);
         this.key(InputConstants.KEY_J, 20);
         this.key(InputConstants.KEY_ESCAPE, 20);
         this.check("Escape puts it away as before", !this.using() && !this.held());
      }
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

   private BufferedImage picture() {
      return this.ctx.computeOnClient(mc -> PhoneRenderer.os() == null ? null : dev.ossphone.OssPhone.DEVICE.viewfinder());
   }

   private boolean boxes() {
      return this.ctx.computeOnClient(mc -> mc.debugEntries.isCurrentlyEnabled(net.minecraft.client.gui.components.debug.DebugScreenEntries.ENTITY_HITBOXES));
   }
}
