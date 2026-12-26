package dev.ossphone.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** What the game does with the keys that were pressed; it leaves that out while a screen is open. */
@Mixin(Minecraft.class)
public interface MinecraftInvoker {
   @Invoker("handleKeybinds")
   void ossphone$handleKeybinds();
}
