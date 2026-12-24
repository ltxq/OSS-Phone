package dev.ossphone.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ossphone.render.PhoneRenderer;
import net.minecraft.client.CameraType;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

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

   /** Before the frame: what is behind the player, for the front camera of a video call. */
   @Inject(method = "render", at = @At("HEAD"))
   private void ossphone$behind(CallbackInfo ci) {
      dev.ossphone.render.BehindCam.beforeFrame(net.minecraft.client.Minecraft.getInstance());
   }

   /** After the whole frame: the video call's front camera draws the player into its own small picture. */
   @Inject(method = "render", at = @At("TAIL"))
   private void ossphone$selfieCam(CallbackInfo ci) {
      dev.ossphone.render.SelfieCam.renderFrame(net.minecraft.client.Minecraft.getInstance());
   }

   /** The world is drawn and its depth still there: the hands clear it. */
   @Inject(method = "renderLevel", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/CommandEncoder;clearDepthTexture(Lcom/mojang/blaze3d/textures/GpuTexture;D)V"))
   private void ossphone$depth(CallbackInfo ci) {
      dev.ossphone.camera.Lens.worldDrawn();
   }

   @Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
   private void ossphone$zoom(net.minecraft.client.Camera camera, float partialTick, boolean ofWorld, org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Float> cir) {
      if (ofWorld && dev.ossphone.camera.Lens.zoomed()) {
         cir.setReturnValue(dev.ossphone.camera.Lens.fov(cir.getReturnValue()));
      }
   }
}
