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

   /** Pictures over the game. */
   protected void over(dev.ossphone.render.CaseRender.Blitter to) {
   }

   @Override
   public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
      this.mouseAt(mouseX, mouseY);
      float scale = (float)net.minecraft.client.Minecraft.getInstance().getWindow().getGuiScale();
      this.over((id, x, y, w, h) -> {
         // In the window's own pixels, so that letters stay sharp.
         graphics.pose().pushMatrix();
         graphics.pose().scale(1.0F / scale, 1.0F / scale);
         graphics.blit(id, x, y, x + w, y + h, 0.0F, 1.0F, 0.0F, 1.0F);
         graphics.pose().popMatrix();
      });
   }

   @Override
   public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
   }
}
