package dev.ossphone.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ossphone.render.PhoneRenderer;
import net.minecraft.client.CameraType;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Minecraft 1.21.11: steady hand view, and the phone in the selfie view. */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
   @Shadow
   private void bobHurt(PoseStack pose, float partialTick) {
   }

   /** Remembers the hand view before any bobbing or hurt shake: the phone is drawn from there, square on. */
   @Redirect(method = "renderItemInHand", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;bobHurt(Lcom/mojang/blaze3d/vertex/PoseStack;F)V"))
   private void ossphone$rememberSteadyPose(GameRenderer self, PoseStack pose, float partialTick) {
      PhoneRenderer.STEADY.set(pose.last().pose());
      this.bobHurt(pose, partialTick);
   }

   @Redirect(method = "renderItemInHand", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/CameraType;isFirstPerson()Z"))
   private boolean ossphone$phoneInSelfie(CameraType type) {
      return type.isFirstPerson() || PhoneRenderer.selfieView();
   }
}
