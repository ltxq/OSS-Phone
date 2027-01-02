package dev.ossphone.render;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ossphone.mc.Mc;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;

/**
 * What the player has in the hand that also holds the phone. A shield is strapped to that arm; anything else is held
 * together with the phone: it looks out from behind it, on the side towards the other hand. The phone hides neither
 * its own screen nor much of the item, and nothing is ever in front of the phone.
 */
final class HeldItem {
   private final ItemStackRenderState model = new ItemStackRenderState();
   private float block;
   private long blockAt;
   private SpriteContents seen;
   private float seenFrom = -0.5F;
   private float seenTo = 0.5F;

   /** After {@link Hold#solve}; the pose is the eye's. */
   void submit(PoseStack pose, SubmitNodeCollector queue, int light, Hold hold, boolean left) {
      Minecraft mc = Minecraft.getInstance();
      LocalPlayer player = mc.player;
      if (player == null) {
         return;
      }

      HumanoidArm arm = left ? HumanoidArm.LEFT : HumanoidArm.RIGHT;
      InteractionHand hand = player.getMainArm() == arm ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
      ItemStack stack = player.getItemInHand(hand);
      if (stack.isEmpty()) {
         return;
      }

      boolean shield = Mc.shield(stack);
      // Items as in the inventory: flat ones flat, blocks from their corner. The shield as it is made.
      Mc.look(this.model, stack, shield ? ItemDisplayContext.NONE : ItemDisplayContext.GUI, player);
      if (this.model.isEmpty()) {
         return;
      }

      AABB box = Mc.box(this.model);
      double size = Math.max(box.getXsize(), box.getYsize());
      if (!(size > 0.01) || !Double.isFinite(size)) {
         return;
      }

      boolean hides = dev.ossphone.OssConfig.get().hideHeld();
      Matrix4f at;
      if (shield) {
         float block = this.blocking(player.isUsingItem() && player.getUsedItemHand() == hand);
         if (hides && block < 0.05F) {
            return;
         }

         at = hold.strapped(block);
         // Seen from inside, by its handle, like the game shows it.
         at.scale((float)(1.0 / size)).rotateY((float)Math.PI);
      } else if (hides) {
         return;
      } else {
         boolean flat = !this.model.usesBlockLight();
         float scale = (float)(1.0 / Math.max(size, 0.9));
         float from = (float)box.getXsize() * -0.5F;
         float to = -from;
         if (flat) {
            // A torch is a thin line in the middle of its picture: what counts is what can be seen of it.
            this.look(Mc.picture(this.model));
            from = Math.max(from, this.seenFrom);
            to = Math.min(to, this.seenTo);
         }

         at = hold.beside((-from - (to - from) * 0.2F) * scale);
         // Its front is behind the phone's back, however thick it is.
         at.translate(0.0F, 0.0F, (float)box.getZsize() * -0.5F * scale).scale(scale);
         if (!left && flat) {
            // Handles are drawn at the lower left: from behind they are at the lower right, where the phone is.
            at.rotateY((float)Math.PI);
         }
      }

      at.translate((float)-box.getCenter().x, (float)-box.getCenter().y, (float)-box.getCenter().z);
      pose.pushPose();
      pose.mulPose(at);
      //? if >=1.21.9 {
      this.model.submit(pose, queue, light, OverlayTexture.NO_OVERLAY, 0);
      //?} else {
      /*this.model.render(pose, queue.buffers(), light, OverlayTexture.NO_OVERLAY);
      *///?}
      pose.popPose();
   }

   /** Finds the first and last column of a picture that has something in it, from -0.5 to 0.5. */
   private void look(SpriteContents picture) {
      if (picture == this.seen) {
         return;
      }

      this.seen = picture;
      this.seenFrom = -0.5F;
      this.seenTo = 0.5F;
      if (picture == null) {
         return;
      }

      int w = picture.width();
      int first = w;
      int last = -1;
      for (int x = 0; x < w; x++) {
         for (int y = 0; y < picture.height(); y++) {
            if (!picture.isTransparent(0, x, y)) {
               first = Math.min(first, x);
               last = x;
               break;
            }
         }
      }

      if (last >= 0) {
         this.seenFrom = (float)first / w - 0.5F;
         this.seenTo = (last + 1.0F) / w - 0.5F;
      }
   }

   /** 0 to 1, gliding: how far the shield is raised. */
   private float blocking(boolean on) {
      long now = System.nanoTime();
      float dt = Math.min(0.1F, (now - this.blockAt) / 1.0E9F);
      this.blockAt = now;
      float to = on ? 1.0F : 0.0F;
      this.block += (to - this.block) * (1.0F - (float)Math.exp(-dt * 16.0F));
      return this.block;
   }
}
