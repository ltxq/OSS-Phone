package dev.ossphone.mixin;

//? if <1.21.5 {
/*import com.mojang.blaze3d.platform.NativeImage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/^* Where a picture is in memory; from 1.21.5 on the game tells it. ^/
@Mixin(NativeImage.class)
public interface NativeImageAccessor {
   @Accessor("pixels")
   long ossphone$pixels();
}
*///?}
