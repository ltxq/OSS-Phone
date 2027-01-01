package dev.ossphone.mixin;

import dev.ossphone.render.PhoneRenderer;
//? if >=1.21 {
import net.minecraft.client.DeltaTracker;
//?}
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//? if >=26 {
import net.minecraft.client.gui.GuiGraphicsExtractor;
//?} else {
/*import net.minecraft.client.gui.GuiGraphics;
*///?}
//? if >=26.2 {
import net.minecraft.client.gui.Hud;
//?} else {
/*import net.minecraft.client.gui.Gui;
*///?}

/** No crosshair or hotbar over the phone while it is zoomed to the middle of the screen. */
//? if >=26.2 {
@Mixin(Hud.class)
//?} else {
/*@Mixin(Gui.class)
*///?}
public abstract class GuiMixin {
   //? if >=26.4 {
   /*@Inject(method = "extractCrosshair", at = @At("HEAD"), cancellable = true, require = 0)
   private void ossphone$hideCrosshair(GuiGraphicsExtractor graphics, CallbackInfo ci) {
   *///?} elif >=26 {
   @Inject(method = "extractCrosshair", at = @At("HEAD"), cancellable = true, require = 0)
   private void ossphone$hideCrosshair(GuiGraphicsExtractor graphics, DeltaTracker delta, CallbackInfo ci) {
   //?} elif <1.21 {
   /*@Inject(method = "renderCrosshair", at = @At("HEAD"), cancellable = true, require = 0)
   private void ossphone$hideCrosshair(GuiGraphics graphics, CallbackInfo ci) {
   *///?} else {
   /*@Inject(method = "renderCrosshair", at = @At("HEAD"), cancellable = true, require = 0)
   private void ossphone$hideCrosshair(GuiGraphics graphics, DeltaTracker delta, CallbackInfo ci) {
   *///?}
      if (PhoneRenderer.hideCrosshair()) {
         ci.cancel();
      }
   }

   /** The hotbar with the hearts, food and experience above it. */
   //? if >=26.4 {
   /*@Inject(method = "extractHotbarAndDecorations", at = @At("HEAD"), cancellable = true, require = 0)
   private void ossphone$hideHotbar(GuiGraphicsExtractor graphics, CallbackInfo ci) {
   *///?} elif >=26 {
   @Inject(method = "extractHotbarAndDecorations", at = @At("HEAD"), cancellable = true, require = 0)
   private void ossphone$hideHotbar(GuiGraphicsExtractor graphics, DeltaTracker delta, CallbackInfo ci) {
   //?} elif <1.21 {
   /*@Inject(method = {"renderHotbar", "renderPlayerHealth", "renderVehicleHealth", "renderExperienceBar", "renderJumpMeter", "renderSelectedItemName"}, at = @At("HEAD"), cancellable = true, require = 0)
   private void ossphone$hideHotbar(CallbackInfo ci) {
   *///?} else {
   /*@Inject(method = "renderHotbarAndDecorations", at = @At("HEAD"), cancellable = true, require = 0)
   private void ossphone$hideHotbar(GuiGraphics graphics, DeltaTracker delta, CallbackInfo ci) {
   *///?}
      if (PhoneRenderer.hideHotbar()) {
         ci.cancel();
      }
   }

   /** Calls and messages on the game's screen, for players who chose that. */
   //? if >=26.4 {
   /*@Inject(method = "extractHotbarAndDecorations", at = @At("TAIL"), require = 0)
   private void ossphone$alerts(GuiGraphicsExtractor graphics, CallbackInfo ci) {
   *///?} elif >=26 {
   @Inject(method = "extractHotbarAndDecorations", at = @At("TAIL"), require = 0)
   private void ossphone$alerts(GuiGraphicsExtractor graphics, DeltaTracker delta, CallbackInfo ci) {
   //?} elif <1.21 {
   /*@Inject(method = "render", at = @At("TAIL"), require = 0)
   private void ossphone$alerts(GuiGraphics graphics, float partialTick, CallbackInfo ci) {
      if (PhoneRenderer.hideHotbar() || net.minecraft.client.Minecraft.getInstance().options.hideGui) {
         return;
      }

   *///?} else {
   /*@Inject(method = "renderHotbarAndDecorations", at = @At("TAIL"), require = 0)
   private void ossphone$alerts(GuiGraphics graphics, DeltaTracker delta, CallbackInfo ci) {
   *///?}
      dev.ossphone.game.ScreenAlerts.draw(new dev.ossphone.game.ScreenAlerts.Painter() {
         @Override
         public void fill(int x0, int y0, int x1, int y1, int color) {
            graphics.fill(x0, y0, x1, y1, color);
         }

         @Override
         public void text(String text, int x, int y, int color) {
            //? if >=26 {
            graphics.text(net.minecraft.client.Minecraft.getInstance().font, text, x, y, color);
            //?} else {
            /*graphics.drawString(net.minecraft.client.Minecraft.getInstance().font, text, x, y, color);
            *///?}
         }
      }, graphics.guiWidth());
   }
}
