package dev.ossphone.mixin;

import dev.ossphone.render.PhoneRenderer;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** No crosshair or hotbar over the phone while it is zoomed to the middle of the screen. */
@Mixin(Hud.class)
public abstract class GuiMixin {
   @Inject(method = "extractCrosshair", at = @At("HEAD"), cancellable = true, require = 0)
   private void ossphone$hideCrosshair(GuiGraphicsExtractor graphics, DeltaTracker delta, CallbackInfo ci) {
      if (PhoneRenderer.hideCrosshair()) {
         ci.cancel();
      }
   }

   /** The hotbar with the hearts, food and experience above it. */
   @Inject(method = "extractHotbarAndDecorations", at = @At("HEAD"), cancellable = true, require = 0)
   private void ossphone$hideHotbar(GuiGraphicsExtractor graphics, DeltaTracker delta, CallbackInfo ci) {
      if (PhoneRenderer.hideHotbar()) {
         ci.cancel();
      }
   }
}
