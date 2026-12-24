package dev.ossphone.ui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.cases.Decorator;
import dev.ossphone.mc.Mc;
import dev.ossphone.render.CaseRender;
import dev.ossphone.render.PhoneRenderer;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Dressing the phone: opened from Settings. What it shows and does is in {@link Decorator}. */
public final class CaseScreen extends dev.ossphone.mc.PhoneScreenBase {
   private final Decorator decorator = new Decorator();
   private CameraType before;
   private boolean open;
   private boolean writing;
   private long last = System.nanoTime();

   public CaseScreen() {
      super(Component.translatable("ossphone.screen"));
   }

   public Decorator decorator() {
      return this.decorator;
   }

   @Override
   protected void init() {
      super.init();
      if (!this.open) {
         this.open = true;
         // The phone is drawn with the hands, and those only from the player's own eyes.
         Minecraft mc = Minecraft.getInstance();
         this.before = mc.options.getCameraType();
         if (this.before != CameraType.FIRST_PERSON) {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
         }

         CaseRender.decorate(this.decorator);
      }

      this.fit();
   }

   private void fit() {
      com.mojang.blaze3d.platform.Window w = Minecraft.getInstance().getWindow();
      this.decorator.size(w.getWidth(), w.getHeight());
   }

   @Override
   public void removed() {
      if (this.open) {
         this.open = false;
         this.decorator.close();
         CaseRender.decorate(null);
         if (this.before != CameraType.FIRST_PERSON) {
            Minecraft.getInstance().options.setCameraType(this.before);
         }

         if (this.writing) {
            Mc.stopTextInput(this);
         }
      }

      super.removed();
   }

   @Override
   public void tick() {
      if (!PhoneRenderer.state().held()) {
         Mc.setScreen(null);
      } else {
         this.follow();
      }
   }

   /** After whatever the player did. */
   private boolean follow() {
      if (this.decorator.typing() != this.writing) {
         this.writing = !this.writing;
         if (this.writing) {
            Mc.startTextInput(this);
         } else {
            Mc.stopTextInput(this);
         }
      }

      if (this.decorator.closed() && this.open) {
         Mc.setScreen(new PhoneUiScreen());
      }

      return true;
   }

   @Override
   public boolean isPauseScreen() {
      return false;
   }

   private float across(double x) {
      return (float)(x / Math.max(1, this.width) * this.decorator.width());
   }

   private float down(double y) {
      return (float)(y / Math.max(1, this.height) * this.decorator.height());
   }

   @Override
   protected void mouseAt(int mouseX, int mouseY) {
      this.fit();
      Minecraft mc = Minecraft.getInstance();
      com.mojang.blaze3d.platform.Window w = mc.getWindow();
      // Finer than the game's own units.
      this.decorator.mouse((float)(mc.mouseHandler.xpos() / Math.max(1, w.getScreenWidth()) * this.decorator.width()), (float)(mc.mouseHandler.ypos() / Math.max(1, w.getScreenHeight()) * this.decorator.height()));
      long now = System.nanoTime();
      this.decorator.frame(Math.max(0.0005, Math.min(0.05, (now - this.last) / 1.0E9)));
      this.last = now;
   }

   @Override
   protected void over(CaseRender.Blitter to) {
      if (this.open) {
         CaseRender.panes(this.decorator, to);
      }
   }

   @Override
   public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
      if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
         this.decorator.press(this.across(event.x()), this.down(event.y()));
      }

      return this.follow();
   }

   @Override
   public boolean mouseReleased(MouseButtonEvent event) {
      if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
         this.decorator.release(this.across(event.x()), this.down(event.y()));
      }

      return this.follow();
   }

   @Override
   public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
      this.decorator.wheel(this.across(x), this.down(y), vertical, horizontal);
      return true;
   }

   @Override
   public boolean keyPressed(KeyEvent event) {
      boolean command = event.hasControlDown();
      if (command && event.key() == InputConstants.KEY_Z && !this.decorator.typing()) {
         this.decorator.undo(event.hasShiftDown());
      } else if (event.isPaste()) {
         this.decorator.write(Minecraft.getInstance().keyboardHandler.getClipboard().replaceAll("\\R", " "));
      } else {
         this.decorator.key(event.key(), command, event.hasShiftDown(), event.hasAltDown());
      }

      return this.follow();
   }

   @Override
   public boolean charTyped(CharacterEvent event) {
      this.decorator.write(event.codepointAsString());
      return true;
   }

   @Override
   public void onFilesDrop(List<Path> files) {
      this.decorator.dropped(files);
   }
}
