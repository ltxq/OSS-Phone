package dev.ossphone.mc.state;

//? if <1.21.2 {
/*import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;

/^* What is to be known of a player that is being drawn. The game has such a class from 1.21.2 on; before, it draws the player itself. ^/
public final class AvatarRenderState {
   public final int id;
   public final double x;
   public final double y;
   public final double z;
   public final float xRot;
   public final float yRot;
   public final float walkAnimationSpeed;
   public final double distanceToCameraSq;
   public final boolean isInvisible;
   public final boolean isSpectator;
   public final PlayerSkin skin;
   public final ItemStack chestEquipment;
   public final ItemStack legsEquipment;
   public final ItemStack feetEquipment;
   private final Pose pose;

   /^*
    * @param yRot how far the head is turned against the body
    * @param walks how fast the player walks, as the game moves the legs
    ^/
   public AvatarRenderState(AbstractClientPlayer p, float partial, float yRot, float xRot, float walks) {
      this.id = p.getId();
      this.x = Mth.lerp(partial, p.xOld, p.getX());
      this.y = Mth.lerp(partial, p.yOld, p.getY());
      this.z = Mth.lerp(partial, p.zOld, p.getZ());
      this.xRot = xRot;
      this.yRot = yRot;
      this.walkAnimationSpeed = walks;
      this.distanceToCameraSq = Minecraft.getInstance().getEntityRenderDispatcher().distanceToSqr(p);
      this.isInvisible = p.isInvisible();
      this.isSpectator = p.isSpectator();
      this.skin = p.getSkin();
      this.chestEquipment = p.getItemBySlot(EquipmentSlot.CHEST);
      this.legsEquipment = p.getItemBySlot(EquipmentSlot.LEGS);
      this.feetEquipment = p.getItemBySlot(EquipmentSlot.FEET);
      this.pose = p.getPose();
   }

   public boolean hasPose(Pose pose) {
      return this.pose == pose;
   }
}
*///?}
