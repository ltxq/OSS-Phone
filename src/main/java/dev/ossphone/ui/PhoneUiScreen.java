package dev.ossphone.ui;

import dev.ossphone.mc.Mc;
import dev.ossphone.os.Keys;

import dev.ossphone.OssPhone;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.render.PhoneRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.joml.Vector2f;

/**
 * Open while the player uses the phone: shows the mouse, sends clicks, drags, the wheel and typing to the
 * phone, and leaves the game visible behind it (no blur, no pause). The keys that move the player still do (see
 * {@link Walking}), and dragging beside the phone turns the view, so that one can walk while using it.
 */
public final class PhoneUiScreen extends dev.ossphone.mc.PhoneScreenBase {
   /** Taken from the game: SDL (26.3) numbers left/right 1 and 3, GLFW (26.2, 1.21.11) 0 and 1. */
   private static final int LEFT_BUTTON = com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT;
   private static final int RIGHT_BUTTON = com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT;
   private boolean pressed;
   /** Holding the left button on the camera's picture turns the view instead of tapping; the cursor hides. */
   private static boolean looking;
   private double lookFromX;
   private double lookFromY;
   private final Walking walking = walking();

   private static Walking walking() {
      net.minecraft.client.Options o = Minecraft.getInstance().options;
      return new Walking(o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyJump, o.keyShift, o.keySprint);
   }

   public PhoneUiScreen() {
      super(Component.translatable("ossphone.screen"));
   }

   @Override
   protected void init() {
      super.init();
      // 26.x only sends typed characters while text input is on (Notes, Calculator, App Store search).
      Mc.startTextInput(this);
   }

   /** True while the camera's picture is held: mouse motion turns the view (see MouseHandlerMixin). */
   /** The phone has the mouse right now (its screen is open). */
   public static boolean isOpen() {
      return Mc.screen() instanceof PhoneUiScreen;
   }

   public static boolean looking() {
      return looking;
   }

   private void startLooking() {
      Minecraft mc = Minecraft.getInstance();
      looking = true;
      this.lookFromX = mc.mouseHandler.xpos();
      this.lookFromY = mc.mouseHandler.ypos();
      // Hide the cursor and keep it where it is (relative motion, like playing).
      Mc.grabMouse(mc.getWindow(), this.lookFromX, this.lookFromY);
   }

   private void stopLooking() {
      if (looking) {
         looking = false;
         Mc.releaseMouse(Minecraft.getInstance().getWindow(), this.lookFromX, this.lookFromY);
      }
   }

   @Override
   public void removed() {
      this.stopLooking();
      if (this.pressed) {
         // Closed in the middle of a drag: let go where it is.
         this.pressed = false;
         os().release(-1000.0F, -1000.0F);
      }

      PhoneRenderer.steadyMouse(false);
      this.walking.stop();
      Mc.stopTextInput(this);
      super.removed();
   }

   private static PhoneOS os() {
      return PhoneRenderer.os();
   }

   private Vector2f canvas(double x, double y) {
      return PhoneRenderer.toCanvas(x, y, this.width, this.height);
   }

   /** Each frame, from the version's screen base: where the mouse is on the phone. */
   @Override
   protected void mouseAt(int mouseX, int mouseY) {
      Vector2f p = this.canvas(mouseX, mouseY);
      PhoneRenderer.setMouse(p.x, p.y);
      if (os().wantsText()) {
         this.walking.stop();
      }
   }

   @Override
   public boolean isPauseScreen() {
      return false;
   }

   @Override
   public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
      if (event.button() == LEFT_BUTTON) {
         Vector2f p = this.canvas(event.x(), event.y());
         if (p.x >= 0.0F && p.x <= PhoneOS.W && p.y >= 0.0F && p.y <= PhoneOS.H) {
            if (os().grabsLook(p.x, p.y)) {
               this.startLooking();
            } else {
               this.pressed = true;
               os().press(p.x, p.y);
            }
         } else {
            this.startLooking();
         }
      } else if (event.button() == RIGHT_BUTTON) {
         os().secondaryClick();
      }

      return true;
   }

   @Override
   public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
      if (looking && event.button() == LEFT_BUTTON) {
         // Turning is done from the raw mouse motion while looking (MouseHandlerMixin).
      } else if (this.pressed && event.button() == LEFT_BUTTON) {
         Vector2f p = this.canvas(event.x(), event.y());
         os().drag(p.x, p.y);
      }

      return true;
   }

   @Override
   public boolean mouseReleased(MouseButtonEvent event) {
      if (looking && event.button() == LEFT_BUTTON) {
         this.stopLooking();
      } else if (this.pressed && event.button() == LEFT_BUTTON) {
         this.pressed = false;
         Vector2f p = this.canvas(event.x(), event.y());
         os().release(p.x, p.y);
      }

      return true;
   }

   @Override
   public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
      Vector2f p = this.canvas(x, y);
      os().scroll(p.x, p.y, vertical);
      return true;
   }

   @Override
   public boolean keyPressed(KeyEvent event) {
      Minecraft mc = Minecraft.getInstance();
      if (OssPhone.DEVICE.takeKey(event)) {
         return true;
      } else if (event.key() == Keys.ESCAPE) {
         if (!os().back()) {
            this.putAway(mc);
         }

         return true;
      } else if (os().wantsText()) {
         if (event.isPaste()) {
            return os().typed(mc.keyboardHandler.getClipboard().replaceAll("\\R", " ")) || true;
         }

         return os().key(event.key()) || true;
      } else if (OssPhone.answerKey.matches(event) && dev.ossphone.comms.Comms.get().callState() == dev.ossphone.comms.Comms.CallState.RINGING) {
         dev.ossphone.comms.Comms.get().answer();
         return true;
      } else if (OssPhone.hangUpKey.matches(event) && dev.ossphone.comms.Comms.get().callState() != dev.ossphone.comms.Comms.CallState.IDLE) {
         dev.ossphone.comms.Comms.get().hangUp();
         return true;
      } else if (OssPhone.openKey.matches(event)) {
         this.putAway(mc);
         return true;
      } else if (OssPhone.holdKey.matches(event)) {
         // Keep the phone up and go back to playing; press the key again to use the phone.
         Mc.setScreen(null);
         return true;
      } else if (OssPhone.rotateKey.matches(event) && !PhoneRenderer.os().wantsText()) {
         PhoneRenderer.os().toggleLandscape();
         return true;
      } else if (OssPhone.zoomKey.matches(event)) {
         PhoneRenderer.state().toggleZoom();
         return true;
      } else {
         return this.walking.press(event) || os().key(event.key()) || super.keyPressed(event);
      }
   }

   @Override
   public boolean keyReleased(KeyEvent event) {
      return this.walking.release(event) || super.keyReleased(event);
   }

   @Override
   public boolean charTyped(CharacterEvent event) {
      return os().typed(event.codepointAsString());
   }

   @Override
   public boolean shouldCloseOnEsc() {
      return false;
   }

   private void putAway(Minecraft mc) {
      PhoneRenderer.state().putAway();
      Mc.setScreen(null);
   }
}
