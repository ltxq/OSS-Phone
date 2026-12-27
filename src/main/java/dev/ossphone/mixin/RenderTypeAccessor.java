package dev.ossphone.mixin;

//? if >=1.21.6 <1.21.9 {
/*import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/^* What a render type is drawn with; the game tells it before 1.21.6 and from 1.21.9 on. ^/
@Mixin(targets = "net.minecraft.client.renderer.RenderType$CompositeRenderType")
public interface RenderTypeAccessor {
   @Accessor("renderPipeline")
   RenderPipeline ossphone$pipeline();
}
*///?}
