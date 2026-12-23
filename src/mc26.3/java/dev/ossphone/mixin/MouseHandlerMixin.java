package dev.ossphone.mixin;

import dev.ossphone.ui.PhoneUiScreen;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * While the mouse is held (cursor hidden), its raw motion turns the view, the same as playing, or plays a game on the phone,
 * and the phone screen gets no drag.
 */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
   @Inject(method = "onMove", at = @At("HEAD"), cancellable = true)
   private void ossphone$lookWithCamera(long window, double x, double y, double dx, double dy, CallbackInfo ci) {
      if (PhoneUiScreen.holdsMouse()) {
         PhoneUiScreen.moved(dx, dy);
         ci.cancel();
      }
   }
}
