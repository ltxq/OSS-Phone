package dev.ossphone.mixin;

import dev.ossphone.render.PhoneRenderer;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** No crosshair over the phone while it is zoomed to the middle of the screen (1.21.11). */
@Mixin(Gui.class)
public abstract class GuiMixin {
   @Inject(method = "renderCrosshair", at = @At("HEAD"), cancellable = true, require = 0)
   private void ossphone$hideCrosshair(GuiGraphics graphics, DeltaTracker delta, CallbackInfo ci) {
      if (PhoneRenderer.hideCrosshair()) {
         ci.cancel();
      }
   }
}
