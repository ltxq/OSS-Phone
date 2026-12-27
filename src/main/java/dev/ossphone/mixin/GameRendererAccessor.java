package dev.ossphone.mixin;

import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
//? if >=26 {
import net.minecraft.client.renderer.Projection;
import org.spongepowered.asm.mixin.gen.Accessor;
//?}
//? if <26 {
/*import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.gen.Invoker;
*///?}

//? if >=26 {
/** The projection used for first-person hands, needed to map the mouse onto the phone. */
@Mixin(GameRenderer.class)
public interface GameRendererAccessor {
   @Accessor("hudProjection")
   Projection ossphone$hudProjection();

   //? if <26.2 {
   /*@Accessor("fogRenderer")
   net.minecraft.client.renderer.fog.FogRenderer ossphone$fog();
   *///?}
}
//?} else {
/*/^* Up to 1.21.11: the hands' field of view (it changes underwater and while dying), for the hand projection in Mc. ^/
@Mixin(GameRenderer.class)
public interface GameRendererAccessor {
   @Invoker("getFov")
   //? if >=1.21.2 {
   float ossphone$fov(Camera camera, float partialTick, boolean useFovSetting);
   //?} else {
   /^double ossphone$fov(Camera camera, float partialTick, boolean useFovSetting);
   ^///?}

   //? if >=1.21.6 {
   @org.spongepowered.asm.mixin.gen.Accessor("fogRenderer")
   net.minecraft.client.renderer.fog.FogRenderer ossphone$fog();
   //?}
}
*///?}
