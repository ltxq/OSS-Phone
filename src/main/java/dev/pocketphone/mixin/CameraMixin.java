package dev.pocketphone.mixin;

import dev.pocketphone.PocketConfig;
import dev.pocketphone.render.PhoneRenderer;
import dev.pocketphone.render.Tune;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The selfie view is where the phone is: an arm's length in front of the shoulder that holds it, a little
 * lower than the eyes, so the arm reaches straight into the lens like a real selfie.
 */
@Mixin(Camera.class)
public abstract class CameraMixin {
   @Shadow
   protected abstract void move(float zoom, float dy, float dx);

   @ModifyVariable(method = "getMaxZoom", at = @At("HEAD"), argsOnly = true)
   private float pocketphone$armLength(float distance) {
      return PhoneRenderer.selfieView() ? Math.min(distance, Tune.get("sd", 0.72F)) : distance;
   }

   @Inject(method = "alignWithEntity", at = @At("TAIL"))
   private void pocketphone$toTheHand(float partialTicks, CallbackInfo ci) {
      if (PhoneRenderer.selfieView()) {
         float side = PocketConfig.get().leftHand() ? -1.0F : 1.0F;
         this.move(0.0F, Tune.get("sy", -0.05F), Tune.get("sx", 0.2F) * side);
      }
   }
}
