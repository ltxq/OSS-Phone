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
//? if >=26 {
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.state.level.CameraRenderState;
//?}
//? if >=26.3 {
import com.mojang.renderpearl.api.textures.GpuTextureView;
import org.spongepowered.asm.mixin.Final;
//?}
//? if <1.21.5 {
/*import dev.ossphone.mc.Mc;
*///?}
//? if >=26.2 <26.3 {
/*import com.mojang.renderpearl.api.commands.RenderPass;
import dev.ossphone.mc.Mc;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
*///?}

/** Steady hand view, the phone in the selfie view (where the game draws no hands), and the phone body drawn before the hands. */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
   //? if >=26.3 {
   @Shadow
   @Final
   private SubmitNodeStorage handAndScreenSubmitNodeStorage;
   //?}

   @Shadow
   //? if >=26 {
   private void bobHurt(CameraRenderState camera, PoseStack pose) {
   }
   //?} else {
   /*private void bobHurt(PoseStack pose, float partialTick) {
   }
   *///?}

   /** Remembers the hand view before any bobbing or hurt shake: the phone is drawn from there, square on. */
   //? if >=26 {
   @Redirect(
      method = "renderItemInHand",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;bobHurt(Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;)V")
   )
   private void ossphone$rememberSteadyPose(GameRenderer self, CameraRenderState camera, PoseStack pose) {
      PhoneRenderer.STEADY.set(pose.last().pose());
      this.bobHurt(camera, pose);
   }
   //?} else {
   /*@Redirect(method = "renderItemInHand", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;bobHurt(Lcom/mojang/blaze3d/vertex/PoseStack;F)V"))
   private void ossphone$rememberSteadyPose(GameRenderer self, PoseStack pose, float partialTick) {
      PhoneRenderer.STEADY.set(pose.last().pose());
      this.bobHurt(pose, partialTick);
   }
   *///?}

   /** In the selfie view the hands are still submitted (the arm holding the phone is hidden), so the phone shows. */
   @Redirect(method = "renderItemInHand", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/CameraType;isFirstPerson()Z"))
   private boolean ossphone$phoneInSelfie(CameraType type) {
      return type.isFirstPerson() || PhoneRenderer.selfieView();
   }

   //? if >=26.3 {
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
      if (PhoneRenderer.overPending()) {
         PhoneRenderer.drawOver(pass);
      }
   }
   //?} elif >=26.2 {
   /*/^* The phone body is drawn from its GPU buffer before the hands: a clear case lies over it. ^/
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
      if (PhoneRenderer.overPending()) {
         try (RenderPass pass = Mc.openOutputPass("ossphone screen")) {
            PhoneRenderer.drawOver(pass);
         }
      }
   }
   *///?}

   //? if >=26.3 {
   @Inject(
      method = "renderItemInHand",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher;prepareFrame(Lnet/minecraft/client/renderer/SubmitNodeStorage;)Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;")
   )
   private void ossphone$submitPhoneAlone(CameraRenderState camera, net.minecraft.client.renderer.state.level.PlayerRenderState player, GpuTextureView target, CallbackInfo ci) {
      if (player.firstPersonHandsAndItems == null && PhoneRenderer.selfieView()) {
         PhoneRenderer.submit(new PoseStack(), this.handAndScreenSubmitNodeStorage, null);
      }
   }
   //?}

   /** Before the frame: what is behind the player, for the front camera of a video call. */
   //? if >=26 {
   @Inject(method = "update", at = @At("HEAD"))
   //?} else {
   /*@Inject(method = "render", at = @At("HEAD"))
   *///?}
   private void ossphone$behind(CallbackInfo ci) {
      dev.ossphone.render.BehindCam.beforeFrame(net.minecraft.client.Minecraft.getInstance());
   }

   /** After the whole frame: the video call's front camera draws the player into its own small picture. */
   @Inject(method = "render", at = @At("TAIL"))
   private void ossphone$selfieCam(CallbackInfo ci) {
      //? if <1.21.5 {
      /*Mc.poll();
      *///?}
      dev.ossphone.render.SelfieCam.renderFrame(net.minecraft.client.Minecraft.getInstance());
   }

   /** The world is drawn and its depth still there: the hands clear it. */
   //? if >=26.3 {
   @Inject(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;render3dHud(Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lnet/minecraft/client/renderer/state/level/PlayerRenderState;Lnet/minecraft/client/renderer/state/OptionsRenderState;Z)V"), require = 0)
   //?} elif >=26 {
   /*@Inject(method = "renderLevel", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/CommandEncoder;clearDepthTexture(Lcom/mojang/blaze3d/textures/GpuTexture;D)V"), require = 0)
   *///?} elif >=1.21.5 {
   /*@Inject(method = "renderLevel", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/CommandEncoder;clearDepthTexture(Lcom/mojang/blaze3d/textures/GpuTexture;D)V"))
   *///?} elif >=1.21.2 {
   /*@Inject(method = "renderLevel", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;clear(I)V"))
   *///?} else {
   /*@Inject(method = "renderLevel", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;clear(IZ)V"))
   *///?}
   private void ossphone$depth(CallbackInfo ci) {
      dev.ossphone.camera.Lens.worldDrawn();
   }

   //? if <1.21.2 {
   /*@Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
   private void ossphone$zoom(net.minecraft.client.Camera camera, float partialTick, boolean ofWorld, org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Double> cir) {
      if (ofWorld && dev.ossphone.camera.Lens.zoomed()) {
         cir.setReturnValue((double)dev.ossphone.camera.Lens.fov(cir.getReturnValue().floatValue()));
      }
   }
   *///?}

   //? if >=1.21.2 <26 {
   /*@Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
   private void ossphone$zoom(net.minecraft.client.Camera camera, float partialTick, boolean ofWorld, org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Float> cir) {
      if (ofWorld && dev.ossphone.camera.Lens.zoomed()) {
         cir.setReturnValue(dev.ossphone.camera.Lens.fov(cir.getReturnValue()));
      }
   }
   *///?}
}
