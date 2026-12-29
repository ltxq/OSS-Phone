package dev.ossphone.mixin;

import dev.ossphone.OssConfig;
import dev.ossphone.render.HandPhone;
import dev.ossphone.render.PhoneRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** In third person whoever has the phone out holds the phone up; in the selfie view the arm reaches toward the camera. */
@Mixin(PlayerModel.class)
public abstract class PlayerModelMixin {
   //? if <1.21.2 {
   /*/^* Not put back by the game, as nothing of it changes that. ^/
   @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("HEAD"))
   private void ossphone$usual(CallbackInfo ci) {
      PlayerModel<?> self = (PlayerModel<?>)(Object)this;
      self.leftArm.yScale = 1.0F;
      self.rightArm.yScale = 1.0F;
      for (ModelPart p : new ModelPart[]{self.body, self.head}) {
         p.x = 0.0F;
         p.z = 0.0F;
         p.zRot = 0.0F;
      }
   }

   @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
   private void ossphone$holdPhone(net.minecraft.world.entity.LivingEntity who, float walked, float walks, float age, float yRot, float xRot, CallbackInfo ci) {
      if (HandPhone.bare || !(who instanceof net.minecraft.client.player.AbstractClientPlayer player)) {
         return;
      }

      this.ossphone$hold(new AvatarRenderState(player, Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false), yRot, xRot, walks));
      // What is worn over the skin is not part of the arms and the head yet.
      PlayerModel<?> self = (PlayerModel<?>)(Object)this;
      self.leftSleeve.copyFrom(self.leftArm);
      self.rightSleeve.copyFrom(self.rightArm);
      self.hat.copyFrom(self.head);
      self.jacket.copyFrom(self.body);
      self.leftPants.copyFrom(self.leftLeg);
      self.rightPants.copyFrom(self.rightLeg);
   }
   *///?} else {
   @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at = @At("TAIL"))
   private void ossphone$holdPhone(AvatarRenderState state, CallbackInfo ci) {
      this.ossphone$hold(state);
   }
   //?}

   @org.spongepowered.asm.mixin.Unique
   private void ossphone$hold(AvatarRenderState state) {
      Minecraft mc = Minecraft.getInstance();
      boolean call = dev.ossphone.render.SelfieCam.drawing();
      if (call || mc.player != null && state.id == mc.player.getId() && PhoneRenderer.holdingPose() && PhoneRenderer.selfieView()) {
         PlayerModel self = (PlayerModel)(Object)this;
         boolean left = OssConfig.get().leftHand();
         ModelPart arm = left ? self.leftArm : self.rightArm;
         float side = left ? -1.0F : 1.0F;
         // Selfie: the real arm (still on the shoulder) reaches straight at the lens, which is an arm's length
         // away (CameraMixin), so it runs off the bottom corner of the picture as if it held the camera.
         // It follows the head both up/down and left/right, so it stays aimed at the lens when the player
         // looks around (the body turns later than the head).
         float pitch = state.xRot * ((float)Math.PI / 180.0F);
         float headYaw = state.yRot * ((float)Math.PI / 180.0F);
         arm.xRot = -((float)Math.PI / 2.0F) + pitch + dev.ossphone.render.Tune.get("axr", 0.12F);
         arm.yRot = headYaw + dev.ossphone.render.Tune.get("ayr", -0.05F) * side;
         arm.zRot = dev.ossphone.render.Tune.get("azr", 0.0F) * side;
         // Stretched along its length (the sleeve is a child and stretches with it) so the hand reaches
         // the lens: the arm stays on the shoulder and runs off the edge of the picture.
         arm.yScale = dev.ossphone.render.Tune.get("als", 1.8F);
         if (call) {
            // The lens of a call stays where the player wants it while the head turns: the arm goes to it and past it, out
            // of the picture.
            float[] to = dev.ossphone.render.SelfieCam.angle().arm(arm.x, arm.y, arm.z, -side);
            arm.xRot = to[0];
            arm.yRot = to[1];
            arm.yScale = to[2];
         }

         return;
      }

      // Everybody else with a phone in the hand, and this player: held in front of the chest, looking at it.
      HandPhone.pose((PlayerModel)(Object)this, state);
   }
}
