package dev.pocketphone.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.pocketphone.render.PhoneRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Replaces the item in the phone's hand with the phone. */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class HandsRendererMixin {
   private int pocketphone$light = 15728880;

   @Shadow
   private void renderPlayerHand(PoseStack pose, SubmitNodeCollector queue, int light, HumanoidArm arm, PlayerRenderState player) {
   }

   @Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true)
   private void pocketphone$hidePhoneArm(
      PlayerRenderState player,
      FirstPersonHandsAndItemsRenderState state,
      float partialTick,
      float pitch,
      InteractionHand hand,
      float swing,
      ItemStack stack,
      float equip,
      PoseStack pose,
      SubmitNodeCollector queue,
      int light,
      CallbackInfo ci
   ) {
      PhoneRenderer.rememberLight(light);
      this.pocketphone$light = light;
      if (PhoneRenderer.photoMode() || PhoneRenderer.selfieView()) {
         ci.cancel();
         return;
      }

      HumanoidArm mainArm = Minecraft.getInstance().options.mainHand().get();
      HumanoidArm arm = hand == InteractionHand.MAIN_HAND ? mainArm : mainArm.getOpposite();
      if (PhoneRenderer.coversArm(arm == HumanoidArm.RIGHT)) {
         ci.cancel();
      }
   }

   @Inject(method = "submitHandsWithItems", at = @At("TAIL"))
   private void pocketphone$submitPhone(
      float partialTick, PoseStack pose, SubmitNodeCollector queue, PlayerRenderState player, FirstPersonHandsAndItemsRenderState state, CallbackInfo ci
   ) {
      // A fresh pose: no view bobbing or sway, so the screen always faces the camera square on.
      PhoneRenderer.submit(PhoneRenderer.steadyPose(), queue, (p, right) -> this.renderPlayerHand(p, queue, this.pocketphone$light, right ? HumanoidArm.RIGHT : HumanoidArm.LEFT, player));
   }
}
