package dev.ossphone.mc;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** The phone's screen base for 1.21.11: no background, and the mouse position each frame. */
public abstract class PhoneScreenBase extends Screen {
   protected PhoneScreenBase(Component title) {
      super(title);
   }

   protected abstract void mouseAt(int mouseX, int mouseY);

   @Override
   public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
      this.mouseAt(mouseX, mouseY);
   }

   @Override
   public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
   }
}
