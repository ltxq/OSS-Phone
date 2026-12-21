package dev.pocketphone.mixin;

import dev.pocketphone.ui.PhoneUiScreen;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * While the camera's picture is held (cursor hidden), raw mouse motion turns the view, the same as playing,
 * and the phone screen gets no drag.
 */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
   @Inject(method = "onMove", at = @At("HEAD"), cancellable = true)
   private void pocketphone$lookWithCamera(long window, double x, double y, double dx, double dy, CallbackInfo ci) {
      if (PhoneUiScreen.looking()) {
         dev.pocketphone.os.Device.get().look(dx, dy);
         ci.cancel();
      }
   }
}
