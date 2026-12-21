package dev.ossphone.mc;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** The phone's screen base for 26.x: no background, and the mouse position each frame. */
public abstract class PhoneScreenBase extends Screen {
   protected PhoneScreenBase(Component title) {
      super(title);
   }

   protected abstract void mouseAt(int mouseX, int mouseY);

   @Override
   public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
      this.mouseAt(mouseX, mouseY);
   }

   @Override
   public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
   }
}
