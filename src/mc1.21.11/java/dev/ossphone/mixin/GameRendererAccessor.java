package dev.ossphone.mixin;

import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** 1.21.11: the hands' field of view (it changes underwater and while dying), for the hand projection in Mc. */
@Mixin(GameRenderer.class)
public interface GameRendererAccessor {
   @Invoker("getFov")
   float ossphone$fov(Camera camera, float partialTick, boolean useFovSetting);

   @org.spongepowered.asm.mixin.gen.Accessor("fogRenderer")
   net.minecraft.client.renderer.fog.FogRenderer ossphone$fog();
}
