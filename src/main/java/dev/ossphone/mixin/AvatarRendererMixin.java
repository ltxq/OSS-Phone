package dev.ossphone.mixin;

import dev.ossphone.render.HandPhone;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Players are drawn with the phone in their hand. */
@Mixin(AvatarRenderer.class)
public abstract class AvatarRendererMixin extends LivingEntityRenderer<AbstractClientPlayer, AvatarRenderState, PlayerModel> {
   private AvatarRendererMixin(EntityRendererProvider.Context context, PlayerModel model, float shadow) {
      super(context, model, shadow);
   }

   @Inject(method = "<init>", at = @At("TAIL"))
   private void ossphone$phoneInHand(EntityRendererProvider.Context context, boolean slim, CallbackInfo ci) {
      this.addLayer(new HandPhone(this));
   }
}
