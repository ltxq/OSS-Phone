package dev.ossphone.ui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ossphone.headphones.Fitting;
import dev.ossphone.mc.Mc;
import dev.ossphone.render.CaseRender;
import dev.ossphone.render.PhoneRenderer;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Putting on headphones: opened from Settings. What it shows and does is in {@link Fitting}. */
public final class HeadScreen extends dev.ossphone.mc.PhoneScreenBase {
   private Fitting fitting;
   private CameraType before;
   private long last = System.nanoTime();

   public HeadScreen() {
      super(Component.translatable("ossphone.screen"));
   }

   public Fitting fitting() {
      return this.fitting;
   }

   @Override
   protected void init() {
      super.init();
      if (this.fitting == null) {
         Minecraft mc = Minecraft.getInstance();
         this.before = mc.options.getCameraType();
         mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
         this.fitting = new Fitting();
      }

      this.fit();
   }

   private void fit() {
      com.mojang.blaze3d.platform.Window w = Minecraft.getInstance().getWindow();
      this.fitting.size(w.getWidth(), w.getHeight());
   }

   @Override
   public void removed() {
      if (this.fitting != null) {
         this.fitting.close();
         this.fitting = null;
         CaseRender.dropPanes();
         Minecraft.getInstance().options.setCameraType(this.before);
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

   private boolean follow() {
      if (this.fitting != null && this.fitting.closed()) {
         Mc.setScreen(new PhoneUiScreen());
      }

      return true;
   }

   @Override
   public void onClose() {
      Mc.setScreen(new PhoneUiScreen());
   }

   @Override
   public boolean isPauseScreen() {
      return false;
   }

   private float across(double x) {
      return (float)(x / Math.max(1, this.width) * this.fitting.width());
   }

   private float down(double y) {
      return (float)(y / Math.max(1, this.height) * this.fitting.height());
   }

   @Override
   protected void mouseAt(int mouseX, int mouseY) {
      if (this.fitting == null) {
         return;
      }

      this.fit();
      Minecraft mc = Minecraft.getInstance();
      com.mojang.blaze3d.platform.Window w = mc.getWindow();
      this.fitting.mouse((float)(Mc.mouseX() / Math.max(1, w.getScreenWidth()) * this.fitting.width()), (float)(Mc.mouseY() / Math.max(1, w.getScreenHeight()) * this.fitting.height()));
      long now = System.nanoTime();
      this.fitting.frame(Math.max(0.0005, Math.min(0.05, (now - this.last) / 1.0E9)));
      this.last = now;
   }

   @Override
   protected void over(CaseRender.Blitter to) {
      if (this.fitting != null) {
         CaseRender.panes(this.fitting.panes(), this.fitting.scale(), to);
      }
   }

   @Override
   public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
      if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && this.fitting != null) {
         this.fitting.press(this.across(event.x()), this.down(event.y()));
      }

      return this.follow();
   }

   @Override
   public boolean mouseReleased(MouseButtonEvent event) {
      if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && this.fitting != null) {
         this.fitting.release(this.across(event.x()), this.down(event.y()));
      }

      return this.follow();
   }

   @Override
   public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
      if (this.fitting != null) {
         this.fitting.wheel(this.across(x), this.down(y), vertical);
      }

      return true;
   }

   @Override
   public boolean keyPressed(KeyEvent event) {
      int k = event.key();
      if (this.fitting != null && event.hasControlDown() && k == InputConstants.KEY_Z) {
         this.fitting.undo(event.hasShiftDown());
         return true;
      }

      if (this.fitting != null && (k == InputConstants.KEY_UP || k == InputConstants.KEY_DOWN || k == InputConstants.KEY_LEFT || k == InputConstants.KEY_RIGHT)) {
         this.fitting.key(k == InputConstants.KEY_UP ? 1 : k == InputConstants.KEY_DOWN ? -1 : 0, k == InputConstants.KEY_RIGHT ? 1 : k == InputConstants.KEY_LEFT ? -1 : 0);
         return true;
      }

      return super.keyPressed(event);
   }
}
