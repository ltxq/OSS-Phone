package dev.ossphone.gametest.mixin;

import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
//? if <26.3 {
/*import com.mojang.blaze3d.vertex.PoseStack;
import dev.ossphone.gametest.LeftOutTest;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
*///?}

/** Leaves the game's hands out of its hand step, as Iris does with a shader pack on (LeftOutTest). */
@Mixin(GameRenderer.class)
public abstract class LeaveHandsOutMixin {
   //? if >=26.2 <26.3 {
   /*@Redirect(
      method = "renderItemInHand",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;submitHandsWithItems(FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/player/LocalPlayer;I)V")
   )
   private void ossphone$hands(ItemInHandRenderer hands, float partialTick, PoseStack pose, net.minecraft.client.renderer.SubmitNodeCollector queue, LocalPlayer player, int light) {
      if (LeftOutTest.leaveOut) {
         LeftOutTest.times++;
      } else {
         hands.submitHandsWithItems(partialTick, pose, queue, player, light);
      }
   }
   *///?}
   //? if >=1.21.9 <26.2 {
   /*@Redirect(
      method = "renderItemInHand",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;renderHandsWithItems(FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/player/LocalPlayer;I)V")
   )
   private void ossphone$hands(ItemInHandRenderer hands, float partialTick, PoseStack pose, net.minecraft.client.renderer.SubmitNodeCollector queue, LocalPlayer player, int light) {
      if (LeftOutTest.leaveOut) {
         LeftOutTest.times++;
      } else {
         hands.renderHandsWithItems(partialTick, pose, queue, player, light);
      }
   }
   *///?}
   //? if <1.21.9 {
   /*@Redirect(
      method = "renderItemInHand",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;renderHandsWithItems(FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;Lnet/minecraft/client/player/LocalPlayer;I)V")
   )
   private void ossphone$hands(ItemInHandRenderer hands, float partialTick, PoseStack pose, net.minecraft.client.renderer.MultiBufferSource.BufferSource buffers, LocalPlayer player, int light) {
      if (LeftOutTest.leaveOut) {
         LeftOutTest.times++;
      } else {
         hands.renderHandsWithItems(partialTick, pose, buffers, player, light);
      }
   }
   *///?}
}
