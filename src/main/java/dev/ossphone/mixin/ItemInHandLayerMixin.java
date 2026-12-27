package dev.ossphone.mixin;

//? if <1.21.2 {
/*import com.mojang.blaze3d.vertex.PoseStack;
import dev.ossphone.OssConfig;
import dev.ossphone.render.SelfieCam;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.layers.PlayerItemInHandLayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/^* In the picture of a video call one hand is at the lens, holding the phone: nothing else is in it. ^/
@Mixin({ItemInHandLayer.class, PlayerItemInHandLayer.class})
public abstract class ItemInHandLayerMixin {
   @Inject(method = "renderArmWithItem", at = @At("HEAD"), cancellable = true)
   private void ossphone$emptyHand(LivingEntity who, ItemStack stack, ItemDisplayContext as, HumanoidArm arm, PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo ci) {
      if (SelfieCam.drawing() && arm == (OssConfig.get().leftHand() ? HumanoidArm.LEFT : HumanoidArm.RIGHT)) {
         ci.cancel();
      }
   }
}
*///?}
