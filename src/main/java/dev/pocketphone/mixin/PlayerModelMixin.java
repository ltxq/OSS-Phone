package dev.pocketphone.mixin;

import dev.pocketphone.PocketConfig;
import dev.pocketphone.render.PhoneRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** In third person the player holds the phone up; in the selfie view the arm reaches toward the camera. */
@Mixin(PlayerModel.class)
public abstract class PlayerModelMixin {
   @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at = @At("TAIL"))
   private void pocketphone$holdPhone(AvatarRenderState state, CallbackInfo ci) {
      Minecraft mc = Minecraft.getInstance();
      if (mc.player != null && state.id == mc.player.getId() && PhoneRenderer.holdingPose()) {
         PlayerModel self = (PlayerModel)(Object)this;
         boolean left = PocketConfig.get().leftHand();
         ModelPart arm = left ? self.leftArm : self.rightArm;
         float side = left ? -1.0F : 1.0F;
         if (PhoneRenderer.selfieView()) {
            // Selfie: the real arm (still on the shoulder) reaches straight at the lens, which is an arm's length
            // away (CameraMixin), so it runs off the bottom edge of the picture as if it held the camera.
            // It follows the head both up/down and left/right, so it stays aimed at the lens when the player
            // looks around (the body turns later than the head).
            float pitch = state.xRot * ((float)Math.PI / 180.0F);
            float headYaw = state.yRot * ((float)Math.PI / 180.0F);
            arm.xRot = -((float)Math.PI / 2.0F) + pitch + dev.pocketphone.render.Tune.get("axr", 0.3F);
            arm.yRot = headYaw + dev.pocketphone.render.Tune.get("ayr", 0.0F) * side;
            arm.zRot = dev.pocketphone.render.Tune.get("azr", 0.0F) * side;
            // Stretched along its length (the sleeve is a child and stretches with it) so the hand reaches
            // the lens: the arm stays on the shoulder and runs off the edge of the picture.
            arm.yScale = dev.pocketphone.render.Tune.get("als", 1.7F);
         } else {
            // Phone held in front of the chest, looking at it.
            arm.xRot = -1.05F;
            arm.yRot = 0.42F * side;
            arm.zRot = 0.0F;
         }
      }
   }
}
