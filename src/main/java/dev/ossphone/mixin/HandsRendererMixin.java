package dev.ossphone.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ossphone.render.PhoneHands;
import dev.ossphone.render.PhoneRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//? if >=26.3 {
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import org.spongepowered.asm.mixin.Shadow;
//?}
//? if <26.3 {
/*import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelPart;
*///?}

/** Replaces the item in the phone's hand with the phone. */
//? if >=26.3 {
@Mixin(FirstPersonHandsAndItemsRenderer.class)
//?} else {
/*@Mixin(ItemInHandRenderer.class)
*///?}
public abstract class HandsRendererMixin implements PhoneHands {
   private int ossphone$light = 15728880;

   //? if >=26.3 {
   @Shadow
   //? if >=26.4 {
   /*private void submitPlayerHand(PoseStack pose, SubmitNodeCollector queue, int light, HumanoidArm arm, net.minecraft.client.renderer.state.level.PlayerRenderState player) {
   *///?} else {
   private void renderPlayerHand(PoseStack pose, SubmitNodeCollector queue, int light, HumanoidArm arm, net.minecraft.client.renderer.state.level.PlayerRenderState player) {
   //?}
   }
   //?}

   //? if >=26.3 {
   @Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true)
   private void ossphone$hidePhoneArm(
      net.minecraft.client.renderer.state.level.PlayerRenderState player,
      FirstPersonHandsAndItemsRenderState state,
   //?} elif >=26.2 {
   /*@Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true)
   private void ossphone$hidePhoneArm(
      AbstractClientPlayer player,
   *///?} else {
   /*@Inject(method = "renderArmWithItem", at = @At("HEAD"), cancellable = true)
   private void ossphone$hidePhoneArm(
      AbstractClientPlayer player,
   *///?}
      float partialTick,
      float pitch,
      InteractionHand hand,
      float swing,
      ItemStack stack,
      float equip,
      PoseStack pose,
      //? if >=1.21.9 {
      SubmitNodeCollector queue,
      //?} else {
      /*net.minecraft.client.renderer.MultiBufferSource queue,
      *///?}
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

   /** The hand that is needed for the plug goes down with what it holds, as when another item is chosen, and comes back. */
   @org.spongepowered.asm.mixin.injection.ModifyVariable(
      //? if >=26.2 {
      method = "submitArmWithItem",
      //?} else {
      /*method = "renderArmWithItem",
      *///?}
      at = @At("HEAD"),
      ordinal = 3,
      argsOnly = true
   )
   private float ossphone$aside(float down) {
      return dev.ossphone.headphones.Headphones.worn() ? Math.max(down, dev.ossphone.headphones.Headphones.aside()) : down;
   }

   /** A fresh pose: no view bobbing or sway, so the screen always faces the camera square on. */
   @Override
   //? if >=26.3 {
   public void ossphone$sendPhone(SubmitNodeCollector queue, net.minecraft.client.renderer.state.level.PlayerRenderState player) {
      if (PhoneRenderer.takeTurn()) {
         //? if >=26.4 {
         /*PhoneRenderer.submit(PhoneRenderer.steadyPose(), queue, (p, right) -> this.submitPlayerHand(p, queue, this.ossphone$light, right ? HumanoidArm.RIGHT : HumanoidArm.LEFT, player));
         *///?} else {
         PhoneRenderer.submit(PhoneRenderer.steadyPose(), queue, (p, right) -> this.renderPlayerHand(p, queue, this.ossphone$light, right ? HumanoidArm.RIGHT : HumanoidArm.LEFT, player));
         //?}
      }
   }
   //?} else {
   /*public void ossphone$sendPhone(SubmitNodeCollector queue, AbstractClientPlayer player) {
      if (PhoneRenderer.takeTurn()) {
         PhoneRenderer.submit(PhoneRenderer.steadyPose(), queue, (p, right) -> ossphone$hand(p, queue, this.ossphone$light, right, player));
         //? if <26.2 {
         if (PhoneRenderer.meshPending()) {
            PhoneRenderer.drawMesh(null);
         }
         //?}
      }
   }
   *///?}

   //? if >=1.21.9 <26.2 {
   /*/^*
    * Before 26.2 the game draws the hands itself (renderAllFeatures) before this method returns, while the hand model-view
    * is still set; submitting at TAIL would miss that and draw the phone later with the level's model-view.
    ^/
   @Inject(
      method = "renderHandsWithItems",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher;renderAllFeatures()V")
   )
   private void ossphone$submitPhone(float partialTick, PoseStack pose, SubmitNodeCollector queue, LocalPlayer player, int light, CallbackInfo ci) {
      this.ossphone$sendPhone(queue, player);
   }
   *///?}

   //? if <1.21.9 {
   /*/^* Before 1.21.9 the hands go into the game's buffers, which are drawn at the end of this method. ^/
   @Inject(method = "renderHandsWithItems", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;endBatch()V"))
   private void ossphone$submitPhone(float partialTick, PoseStack pose, net.minecraft.client.renderer.MultiBufferSource.BufferSource buffers, LocalPlayer player, int light, CallbackInfo ci) {
      this.ossphone$sendPhone(new SubmitNodeCollector(buffers), player);
   }

   @Inject(method = "renderHandsWithItems", at = @At("TAIL"))
   private void ossphone$drawOver(float partialTick, PoseStack pose, net.minecraft.client.renderer.MultiBufferSource.BufferSource buffers, LocalPlayer player, int light, CallbackInfo ci) {
      if (PhoneRenderer.overPending()) {
         PhoneRenderer.drawOver(null);
      }
   }
   *///?}

   //? if >=1.21.9 <26.2 {
   /*/^* The hands are drawn: now what lies over them. ^/
   @Inject(method = "renderHandsWithItems", at = @At("TAIL"))
   private void ossphone$drawOver(float partialTick, PoseStack pose, SubmitNodeCollector queue, LocalPlayer player, int light, CallbackInfo ci) {
      if (PhoneRenderer.overPending()) {
         PhoneRenderer.drawOver(null);
      }
   }
   *///?}

   //? if >=26.3 {
   @Inject(method = "submitHandsWithItems", at = @At("TAIL"))
   private void ossphone$submitPhone(
      float partialTick, PoseStack pose, SubmitNodeCollector queue, net.minecraft.client.renderer.state.level.PlayerRenderState player, FirstPersonHandsAndItemsRenderState state, CallbackInfo ci
   ) {
      this.ossphone$sendPhone(queue, player);
   }
   //?} elif >=26.2 {
   /*@Inject(method = "submitHandsWithItems", at = @At("TAIL"))
   private void ossphone$submitPhone(float partialTick, PoseStack pose, SubmitNodeCollector queue, LocalPlayer player, int light, CallbackInfo ci) {
      this.ossphone$sendPhone(queue, player);
   }
   *///?}

   //? if <26.3 {
   /*/^* The bare arm, with no swing or equip motion (the phone code places it). ^/
   private static void ossphone$hand(PoseStack pose, SubmitNodeCollector queue, int light, boolean right, AbstractClientPlayer player) {
      //? if >=1.21.9 {
      AvatarRenderer<AbstractClientPlayer> renderer = Minecraft.getInstance().getEntityRenderDispatcher().getPlayerRenderer(player);
      Identifier skin = player.getSkin().body().texturePath();
      if (right) {
         renderer.renderRightHand(pose, queue, light, skin, player.isModelPartShown(PlayerModelPart.RIGHT_SLEEVE));
      } else {
         renderer.renderLeftHand(pose, queue, light, skin, player.isModelPartShown(PlayerModelPart.LEFT_SLEEVE));
      }
      //?} else {
      /^AvatarRenderer renderer = (AvatarRenderer)Minecraft.getInstance().getEntityRenderDispatcher().<AbstractClientPlayer>getRenderer(player);
      //? if <1.21.2 {
      /^if (right) {
         renderer.renderRightHand(pose, queue.buffers(), light, player);
      } else {
         renderer.renderLeftHand(pose, queue.buffers(), light, player);
      }
      ^///?} else {
      Identifier skin = player.getSkin().texture();
      if (right) {
         renderer.renderRightHand(pose, queue.buffers(), light, skin, player.isModelPartShown(PlayerModelPart.RIGHT_SLEEVE));
      } else {
         renderer.renderLeftHand(pose, queue.buffers(), light, skin, player.isModelPartShown(PlayerModelPart.LEFT_SLEEVE));
      }
      //?}
      ^///?}
   }
   *///?}
}
