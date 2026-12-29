package dev.ossphone.mixin;

//? if >=1.21.9 {
import dev.ossphone.render.HandPhone;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Armor and capes are models of their own, which move as the player does: also with the phone. */
@Mixin(HumanoidModel.class)
public abstract class HumanoidModelMixin {
   @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("TAIL"))
   private void ossphone$wearsWith(HumanoidRenderState state, CallbackInfo ci) {
      HumanoidModel<?> self = (HumanoidModel<?>)(Object)this;
      if (!(self instanceof PlayerModel) && state instanceof AvatarRenderState player && !dev.ossphone.render.SelfieCam.drawing() && !dev.ossphone.render.PhoneRenderer.selfieView()) {
         HandPhone.pose(self, player);
      }
   }
}
//?}
