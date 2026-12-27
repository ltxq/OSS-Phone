package dev.ossphone.mixin;

//? if <1.21.4 {
/*import net.minecraft.client.renderer.texture.HttpTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/^* Whether a player's skin has arrived. ^/
@Mixin(HttpTexture.class)
public interface HttpTextureAccessor {
   @Accessor("uploaded")
   boolean ossphone$uploaded();
}
*///?}
