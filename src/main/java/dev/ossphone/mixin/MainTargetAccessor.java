package dev.ossphone.mixin;

//? if <1.21.6 {
/*import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/^* The picture the game draws in: for the moment of a call's picture it is the call's. From 1.21.6 on the game has a way for that. ^/
@Mixin(Minecraft.class)
public interface MainTargetAccessor {
   @Mutable
   @Final
   @Accessor("mainRenderTarget")
   void ossphone$mainRenderTarget(RenderTarget target);
}
*///?}
