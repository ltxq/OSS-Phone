package dev.pocketphone.ui;

import dev.pocketphone.PocketPhone;
import dev.pocketphone.os.PhoneOS;
import dev.pocketphone.render.PhoneRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.joml.Vector2f;

/**
 * Open while the player uses the phone: shows the mouse, sends clicks, drags, the wheel and typing to the
 * phone, and leaves the game visible behind it (no blur, no pause).
 */
public final class PhoneUiScreen extends Screen {
   /** SDL scancode of Escape. */
   private static final int KEY_ESCAPE = 41;
   /** SDL numbers the left mouse button 1. */
   private static final int LEFT_BUTTON = 1;
   private static final int RIGHT_BUTTON = 3;
   private boolean pressed;
   /** Holding the left button on the camera's picture turns the view instead of tapping; the cursor hides. */
   private static boolean looking;
   private double lookFromX;
   private double lookFromY;

   public PhoneUiScreen() {
      super(Component.translatable("pocketphone.screen"));
   }

   @Override
   protected void init() {
      super.init();
      // 26.x only sends typed characters while text input is on (Notes, Calculator, App Store search).
      Minecraft.getInstance().textInputManager().startTextInput(this);
   }

   /** True while the camera's picture is held: mouse motion turns the view (see MouseHandlerMixin). */
   /** The phone has the mouse right now (its screen is open). */
   public static boolean isOpen() {
      return Minecraft.getInstance().gui.screen() instanceof PhoneUiScreen;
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
      com.mojang.blaze3d.platform.InputConstants.grabMouse(mc.getWindow(), this.lookFromX, this.lookFromY);
   }

   private void stopLooking() {
      if (looking) {
         looking = false;
         com.mojang.blaze3d.platform.InputConstants.releaseMouse(Minecraft.getInstance().getWindow(), this.lookFromX, this.lookFromY);
      }
   }

   @Override
   public void removed() {
      this.stopLooking();
      Minecraft.getInstance().textInputManager().stopTextInput(this);
      super.removed();
   }

   private static PhoneOS os() {
      return PhoneRenderer.os();
   }

   private Vector2f canvas(double x, double y) {
      return PhoneRenderer.toCanvas(x, y, this.width, this.height);
   }

   @Override
   public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
      Vector2f p = this.canvas(mouseX, mouseY);
      PhoneRenderer.setMouse(p.x, p.y);
   }

   @Override
   public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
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
      if (event.key() == KEY_ESCAPE) {
         if (!os().back()) {
            this.putAway(mc);
         }

         return true;
      } else if (os().wantsText()) {
         return os().key(event.key()) || true;
      } else if (PocketPhone.openKey.matches(event)) {
         this.putAway(mc);
         return true;
      } else if (PocketPhone.holdKey.matches(event)) {
         // Keep the phone up and go back to playing; press the key again to use the phone.
         mc.gui.setScreen(null);
         return true;
      } else if (PocketPhone.rotateKey.matches(event) && !PhoneRenderer.os().wantsText()) {
         PhoneRenderer.os().toggleLandscape();
         return true;
      } else if (PocketPhone.zoomKey.matches(event)) {
         PhoneRenderer.state().toggleZoom();
         return true;
      } else {
         return os().key(event.key()) || super.keyPressed(event);
      }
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
      mc.gui.setScreen(null);
   }
}
