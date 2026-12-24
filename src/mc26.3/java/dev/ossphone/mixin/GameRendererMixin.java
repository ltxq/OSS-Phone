package dev.ossphone.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.ossphone.render.PhoneRenderer;
import net.minecraft.client.CameraType;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps the phone on screen in the selfie (front) view, where the game draws no first-person hands. */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
   @Shadow
   @Final
   private SubmitNodeStorage handAndScreenSubmitNodeStorage;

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

   @Redirect(method = "renderItemInHand", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/CameraType;isFirstPerson()Z"))
   private boolean ossphone$phoneInSelfie(CameraType type) {
      return type.isFirstPerson() || PhoneRenderer.selfieView();
   }

   /** The phone body is drawn from its GPU buffer in the same pass as the hands, before them: a clear case lies over it. */
   @Redirect(
      method = "renderItemInHand",
      at = @At(
         value = "INVOKE",
         target = "Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher;renderAllFeatures(Lcom/mojang/renderpearl/api/commands/RenderPass;Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;)V"
      )
   )
   private void ossphone$drawPhoneBody(com.mojang.renderpearl.api.commands.RenderPass pass, net.minecraft.client.renderer.feature.FeatureRenderDispatcher.PreparedFrame frame) {
      PhoneRenderer.drawMesh(pass);
      net.minecraft.client.renderer.feature.FeatureRenderDispatcher.renderAllFeatures(pass, frame);
   }

   @Inject(
      method = "renderItemInHand",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher;prepareFrame(Lnet/minecraft/client/renderer/SubmitNodeStorage;)Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;")
   )
   private void ossphone$submitPhoneAlone(CameraRenderState camera, PlayerRenderState player, GpuTextureView target, CallbackInfo ci) {
      if (player.firstPersonHandsAndItems == null && PhoneRenderer.selfieView()) {
         PhoneRenderer.submit(new PoseStack(), this.handAndScreenSubmitNodeStorage, null);
      }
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
   @Inject(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;render3dHud(Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lnet/minecraft/client/renderer/state/level/PlayerRenderState;Lnet/minecraft/client/renderer/state/OptionsRenderState;Z)V"), require = 0)
   private void ossphone$depth(CallbackInfo ci) {
      dev.ossphone.camera.Lens.worldDrawn();
   }
}
