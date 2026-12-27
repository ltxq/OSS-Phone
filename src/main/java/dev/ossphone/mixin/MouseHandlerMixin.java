package dev.ossphone.mixin;

import dev.ossphone.ui.PhoneUiScreen;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//? if <26.3 {
/*import org.spongepowered.asm.mixin.Shadow;
*///?}

/**
 * While the mouse is held (cursor hidden), its motion turns the view, the same as playing, or plays a game on the phone,
 * and the phone screen gets no drag. Before 26.3 the game sends only the new cursor position, so the motion is worked out here.
 */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
   //? if >=26.3 {
   @Inject(method = "onMove", at = @At("HEAD"), cancellable = true)
   private void ossphone$lookWithCamera(long window, double x, double y, double dx, double dy, CallbackInfo ci) {
      if (PhoneUiScreen.holdsMouse()) {
         PhoneUiScreen.moved(dx, dy);
         ci.cancel();
      }
   }
   //?} else {
   /*@Shadow
   private double xpos;
   @Shadow
   private double ypos;
   /^* Set while looking, so the first move afterwards re-bases on the real cursor (it jumps back when shown). ^/
   @org.spongepowered.asm.mixin.Unique
   private boolean ossphone$wasLooking;
   *///?}

   //? if <26.3 {
   /*@Inject(method = "onMove", at = @At("HEAD"), cancellable = true)
   private void ossphone$lookWithCamera(long window, double x, double y, CallbackInfo ci) {
      if (PhoneUiScreen.holdsMouse()) {
         PhoneUiScreen.moved(x - this.xpos, y - this.ypos);
         this.xpos = x;
         this.ypos = y;
         this.ossphone$wasLooking = true;
         ci.cancel();
      } else if (this.ossphone$wasLooking) {
         this.ossphone$wasLooking = false;
         this.xpos = x;
         this.ypos = y;
      }
   }
   *///?}
}
