package dev.ossphone.mixin;

import dev.ossphone.OssConfig;
import dev.ossphone.render.PhoneRenderer;
import dev.ossphone.render.Tune;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The selfie view is where the phone is: a long arm away, nearly in front of the face and a little
 * lower than the eyes. Face and shoulders fit an upright photo, and the arm runs off its bottom corner.
 */
@Mixin(Camera.class)
public abstract class CameraMixin {
   //? if >=1.21 {
   @Shadow
   protected abstract void move(float zoom, float dy, float dx);

   @Shadow
   private float getMaxZoom(float distance) {
      return distance;
   }
   //?} else {
   /*@Shadow
   protected abstract void move(double zoom, double dy, double dx);

   @Shadow
   private double getMaxZoom(double distance) {
      return distance;
   }
   *///?}

   @Shadow
   protected abstract void setRotation(float yaw, float pitch);

   @Shadow
   protected abstract void setPosition(double x, double y, double z);

   /** Round the player while headphones are fitted. */
   private void ossphone$fitting(float partialTicks) {
      dev.ossphone.render.FitCam.place(new dev.ossphone.render.FitCam.Mover() {
         @Override
         public void turn(float yaw, float pitch) {
            CameraMixin.this.setRotation(yaw, pitch);
         }

         @Override
         public void put(double x, double y, double z) {
            CameraMixin.this.setPosition(x, y, z);
         }

         @Override
         public float room(float distance) {
            return (float)CameraMixin.this.getMaxZoom(distance);
         }

         @Override
         public void move(float ahead, float up, float right) {
            CameraMixin.this.move(ahead, up, right);
         }
      }, partialTicks);
   }

   @ModifyVariable(method = "getMaxZoom", at = @At("HEAD"), argsOnly = true)
   //? if >=1.21 {
   private float ossphone$armLength(float distance) {
   //?} else {
   /*private double ossphone$armLength(double distance) {
   *///?}
      return PhoneRenderer.selfieView() ? Math.min(distance, Tune.get("sd", 1.15F)) : distance;
   }

   //? if >=26 {
   @Inject(method = "alignWithEntity", at = @At("TAIL"))
   private void ossphone$toTheHand(float partialTicks, CallbackInfo ci) {
   //?} elif >=1.21.11 {
   /*/^* There is no alignWithEntity: the end of setup places the camera the same way. ^/
   @Inject(method = "setup", at = @At("TAIL"))
   private void ossphone$toTheHand(net.minecraft.world.level.Level level, net.minecraft.world.entity.Entity entity, boolean detached, boolean mirror, float partialTicks, CallbackInfo ci) {
   *///?} else {
   /*@Inject(method = "setup", at = @At("TAIL"))
   private void ossphone$toTheHand(net.minecraft.world.level.BlockGetter level, net.minecraft.world.entity.Entity entity, boolean detached, boolean mirror, float partialTicks, CallbackInfo ci) {
   *///?}
      if (dev.ossphone.render.BehindCam.drawing()) {
         // As far before the face as the lens, or up to the wall there.
         this.move(-this.getMaxZoom(dev.ossphone.render.BehindCam.back()), 0.0F, 0.0F);
         return;
      }

      if (dev.ossphone.render.FitCam.on()) {
         this.ossphone$fitting(partialTicks);
         return;
      }

      if (PhoneRenderer.selfieView()) {
         float side = OssConfig.get().leftHand() ? -1.0F : 1.0F;
         this.move(0.0F, Tune.get("sy", -0.07F), Tune.get("sx", 0.06F) * side);
      }
   }

   //? if >=26 {
   @Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true, require = 0)
   private void ossphone$zoom(float partialTicks, org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Float> cir) {
      if (dev.ossphone.camera.Lens.zoomed()) {
         cir.setReturnValue(dev.ossphone.camera.Lens.fov(cir.getReturnValue()));
      }
   }
   //?}
}
