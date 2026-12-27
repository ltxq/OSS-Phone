package dev.ossphone.mc;

//? if <1.21.4 {
/*import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/^* What an item looks like, as the game has it from 1.21.4 on. ^/
public final class ItemStackRenderState {
   private ItemStack stack = ItemStack.EMPTY;
   private ItemDisplayContext as = ItemDisplayContext.NONE;
   private BakedModel model;

   void update(ItemStack stack, ItemDisplayContext as, LivingEntity who) {
      this.stack = stack;
      this.as = as;
      this.model = stack.isEmpty() ? null : Minecraft.getInstance().getItemRenderer().getModel(stack, who.level(), who, 0);
   }

   public boolean isEmpty() {
      return this.model == null;
   }

   public boolean usesBlockLight() {
      return this.model.usesBlockLight();
   }

   TextureAtlasSprite picture() {
      return this.model.getParticleIcon();
   }

   public void render(PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
      Minecraft.getInstance().getItemRenderer().render(this.stack, this.as, false, pose, buffers, light, overlay, this.model);
   }
}
*///?}
