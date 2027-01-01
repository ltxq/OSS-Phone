package dev.ossphone.mc;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
//? if >=26 {
import net.minecraft.client.gui.GuiGraphicsExtractor;
//?}
//? if <26 {
/*import net.minecraft.client.gui.GuiGraphics;
*///?}

/** The phone's screen base: no background, and the mouse position each frame. */
public abstract class PhoneScreenBase extends Screen {
   protected PhoneScreenBase(Component title) {
      super(title);
   }

   protected abstract void mouseAt(int mouseX, int mouseY);

   /** Pictures over the game. */
   protected void over(dev.ossphone.render.CaseRender.Blitter to) {
   }

   //? if <26 {
   /*@Override
   public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
      this.mouseAt(mouseX, mouseY);
      float scale = (float)net.minecraft.client.Minecraft.getInstance().getWindow().getGuiScale();
      this.over((id, x, y, w, h) -> {
         // In the window's own pixels, so that letters stay sharp.
         //? if >=1.21.6 {
         graphics.pose().pushMatrix();
         graphics.pose().scale(1.0F / scale, 1.0F / scale);
         graphics.blit(id, x, y, x + w, y + h, 0.0F, 1.0F, 0.0F, 1.0F);
         graphics.pose().popMatrix();
         //?} else {
         /^graphics.pose().pushPose();
         graphics.pose().scale(1.0F / scale, 1.0F / scale, 1.0F);
         //? if >=1.21.2 {
         graphics.blit(net.minecraft.client.renderer.RenderType::guiTextured, id, x, y, 0.0F, 0.0F, w, h, w, h);
         //?} else {
         /^com.mojang.blaze3d.systems.RenderSystem.enableBlend();
         com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
         graphics.blit(id, x, y, 0.0F, 0.0F, w, h, w, h);
         com.mojang.blaze3d.systems.RenderSystem.disableBlend();
         ^///?}
         graphics.pose().popPose();
         ^///?}
      });
   }
   *///?}

   //? if <26 {
   /*@Override
   //? if >=1.21 {
   public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
   //?} else {
   /^public void renderBackground(GuiGraphics graphics) {
   ^///?}
   }
   *///?}

   //? if <1.21.9 {
   /*private long clickedAt;
   private int clickedWith = -1;
   /^* The first half of a letter that takes two. ^/
   private char half;

   public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
      return super.keyPressed(event.key(), event.scancode(), event.modifiers());
   }

   public boolean keyReleased(net.minecraft.client.input.KeyEvent event) {
      return super.keyReleased(event.key(), event.scancode(), event.modifiers());
   }

   public boolean charTyped(net.minecraft.client.input.CharacterEvent event) {
      return false;
   }

   public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
      return super.mouseClicked(event.x(), event.y(), event.button());
   }

   public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
      return super.mouseReleased(event.x(), event.y(), event.button());
   }

   public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event, double dx, double dy) {
      return super.mouseDragged(event.x(), event.y(), event.button(), dx, dy);
   }

   @Override
   public final boolean keyPressed(int key, int scancode, int modifiers) {
      return this.keyPressed(new net.minecraft.client.input.KeyEvent(key, scancode, modifiers));
   }

   @Override
   public final boolean keyReleased(int key, int scancode, int modifiers) {
      return this.keyReleased(new net.minecraft.client.input.KeyEvent(key, scancode, modifiers));
   }

   @Override
   public final boolean charTyped(char letter, int modifiers) {
      if (Character.isHighSurrogate(letter)) {
         this.half = letter;
         return true;
      }

      return this.charTyped(new net.minecraft.client.input.CharacterEvent(Character.isLowSurrogate(letter) ? Character.toCodePoint(this.half, letter) : letter));
   }

   @Override
   public final boolean mouseClicked(double x, double y, int button) {
      long now = System.nanoTime();
      boolean twice = button == this.clickedWith && now - this.clickedAt < 250_000_000L;
      this.clickedAt = now;
      this.clickedWith = button;
      return this.mouseClicked(new net.minecraft.client.input.MouseButtonEvent(x, y, button), twice);
   }

   @Override
   public final boolean mouseReleased(double x, double y, int button) {
      return this.mouseReleased(new net.minecraft.client.input.MouseButtonEvent(x, y, button));
   }

   @Override
   public final boolean mouseDragged(double x, double y, int button, double dx, double dy) {
      return this.mouseDragged(new net.minecraft.client.input.MouseButtonEvent(x, y, button), dx, dy);
   }
   *///?}

   //? if >=26 {
   @Override
   //? if >=26.4 {
   /*public void extractRenderState(GuiGraphicsExtractor graphics) {
      this.mouseAt(graphics.mouseX(), graphics.mouseY());
   *///?} else {
   public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
      this.mouseAt(mouseX, mouseY);
   //?}
      float scale = (float)net.minecraft.client.Minecraft.getInstance().getWindow().getGuiScale();
      this.over((id, x, y, w, h) -> {
         // In the window's own pixels, so that letters stay sharp.
         graphics.pose().pushMatrix();
         graphics.pose().scale(1.0F / scale, 1.0F / scale);
         graphics.blit(id, x, y, x + w, y + h, 0.0F, 1.0F, 0.0F, 1.0F);
         graphics.pose().popMatrix();
      });
   }
   //?}

   //? if >=26 {
   @Override
   //? if >=26.4 {
   /*public void extractBackground(GuiGraphicsExtractor graphics) {
   *///?} else {
   public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
   //?}
   }
   //?}

   //? if <1.21 {
   /*@Override
   public final boolean mouseScrolled(double x, double y, double vertical) {
      return this.mouseScrolled(x, y, 0.0, vertical);
   }

   /^* As later versions ask it. ^/
   public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
      return false;
   }
   *///?}
}
