package dev.pocketphone.mixin;

import dev.pocketphone.render.PhoneRenderer;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** No crosshair over the phone while it is zoomed to the middle of the screen. */
@Mixin(Hud.class)
public abstract class GuiMixin {
   @Inject(method = "extractCrosshair", at = @At("HEAD"), cancellable = true, require = 0)
   private void pocketphone$hideCrosshair(GuiGraphicsExtractor graphics, DeltaTracker delta, CallbackInfo ci) {
      if (PhoneRenderer.hideCrosshair()) {
         ci.cancel();
      }
   }
}
