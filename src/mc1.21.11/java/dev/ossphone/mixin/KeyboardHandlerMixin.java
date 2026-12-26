package dev.ossphone.mixin;

import dev.ossphone.ui.PhoneUiScreen;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** F1, F3, F5 and the like work while the phone is used: for a key that it passes on, the game sees no screen (1.21.11). */
@Mixin(KeyboardHandler.class)
public abstract class KeyboardHandlerMixin {
   @Inject(method = "keyPress", at = @At("HEAD"))
   private void ossphone$nextKey(CallbackInfo ci) {
      PhoneUiScreen.nextKey();
   }

   @Redirect(method = "keyPress", at = @At(value = "FIELD", target = "Lnet/minecraft/client/Minecraft;screen:Lnet/minecraft/client/gui/screens/Screen;"))
   private Screen ossphone$screen(Minecraft mc) {
      return PhoneUiScreen.passesKey() ? null : mc.screen;
   }
}
