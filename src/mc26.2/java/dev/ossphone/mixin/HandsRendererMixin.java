package dev.ossphone.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ossphone.render.PhoneRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Minecraft 26.2: replaces the item in the phone's hand with the phone (26.2 calls the hand renderer ItemInHandRenderer). */
@Mixin(ItemInHandRenderer.class)
public abstract class HandsRendererMixin {
   private int ossphone$light = 15728880;

   @Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true)
   private void ossphone$hidePhoneArm(
      AbstractClientPlayer player,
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
      this.ossphone$light = light;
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
   private void ossphone$submitPhone(float partialTick, PoseStack pose, SubmitNodeCollector queue, LocalPlayer player, int light, CallbackInfo ci) {
      // A fresh pose: no view bobbing or sway, so the screen always faces the camera square on.
      PhoneRenderer.submit(PhoneRenderer.steadyPose(), queue, (p, right) -> ossphone$hand(p, queue, this.ossphone$light, right, player));
   }

   /** The bare arm, with no swing or equip motion (the phone code places it). */
   private static void ossphone$hand(PoseStack pose, SubmitNodeCollector queue, int light, boolean right, AbstractClientPlayer player) {
      AvatarRenderer<AbstractClientPlayer> renderer = Minecraft.getInstance().getEntityRenderDispatcher().getPlayerRenderer(player);
      Identifier skin = player.getSkin().body().texturePath();
      if (right) {
         renderer.renderRightHand(pose, queue, light, skin, player.isModelPartShown(PlayerModelPart.RIGHT_SLEEVE));
      } else {
         renderer.renderLeftHand(pose, queue, light, skin, player.isModelPartShown(PlayerModelPart.LEFT_SLEEVE));
      }
   }
}
