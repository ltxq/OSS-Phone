package dev.ossphone.mixin;

import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.ossphone.mc.Mc;
import dev.ossphone.render.PhoneRenderer;
import net.minecraft.client.CameraType;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Minecraft 26.2: steady hand view, the phone in the selfie view, and the phone body drawn before the hands. */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
   @Shadow
   private void bobHurt(CameraRenderState camera, PoseStack pose) {
   }

   /** Remembers the hand view before any bobbing or hurt shake: the phone is drawn from there, square on. */
   @Redirect(
      method = "renderItemInHand",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;bobHurt(Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;)V")
   )
   private void ossphone$rememberSteadyPose(GameRenderer self, CameraRenderState camera, PoseStack pose) {
      PhoneRenderer.STEADY.set(pose.last().pose());
      this.bobHurt(camera, pose);
   }

   /** In the selfie view the hands are still submitted (the arm holding the phone is hidden), so the phone shows. */
   @Redirect(method = "renderItemInHand", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/CameraType;isFirstPerson()Z"))
   private boolean ossphone$phoneInSelfie(CameraType type) {
      return type.isFirstPerson() || PhoneRenderer.selfieView();
   }

   /** The phone body is drawn from its GPU buffer before the hands: a clear case lies over it. */
   @Redirect(
      method = "renderItemInHand",
      at = @At(
         value = "INVOKE",
         target = "Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher;renderAllFeatures(Lnet/minecraft/client/renderer/SubmitNodeStorage;)V"
      )
   )
   private void ossphone$drawPhoneBody(FeatureRenderDispatcher dispatcher, SubmitNodeStorage storage) {
      if (PhoneRenderer.meshPending()) {
         try (RenderPass pass = Mc.openOutputPass("ossphone body")) {
            PhoneRenderer.drawMesh(pass);
         }
      }

      dispatcher.renderAllFeatures(storage);
   }

   /** Before the frame: what is behind the player, for the front camera of a video call. */
   @Inject(method = "update", at = @At("HEAD"))
   private void ossphone$behind(CallbackInfo ci) {
      dev.ossphone.render.BehindCam.beforeFrame(net.minecraft.client.Minecraft.getInstance());
   }

   /** After the whole frame: the video call's front camera draws the player into its own small picture. */
   @Inject(method = "render", at = @At("TAIL"))
   private void ossphone$selfieCam(CallbackInfo ci) {
      dev.ossphone.render.SelfieCam.renderFrame(net.minecraft.client.Minecraft.getInstance());
   }

   /** The world is drawn and its depth still there: the hands clear it. */
   @Inject(method = "renderLevel", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/CommandEncoder;clearDepthTexture(Lcom/mojang/blaze3d/textures/GpuTexture;D)V"), require = 0)
   private void ossphone$depth(CallbackInfo ci) {
      dev.ossphone.camera.Lens.worldDrawn();
   }
}
