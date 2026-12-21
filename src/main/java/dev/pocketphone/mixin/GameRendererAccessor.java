package dev.pocketphone.mixin;

import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.Projection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The projection used for first-person hands, needed to map the mouse onto the phone. */
@Mixin(GameRenderer.class)
public interface GameRendererAccessor {
   @Accessor("hudProjection")
   Projection pocketphone$hudProjection();
}
