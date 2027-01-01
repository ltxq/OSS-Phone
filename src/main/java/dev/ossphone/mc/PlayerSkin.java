package dev.ossphone.mc;

//? if <1.21 {
/*import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.Identifier;

/^* What a player looks like. The game has such a class from 1.20.2 on. ^/
public record PlayerSkin(Identifier texture, Model model) {
   public enum Model {
      SLIM,
      WIDE
   }

   public static PlayerSkin of(AbstractClientPlayer p) {
      return new PlayerSkin(p.getSkinTextureLocation(), p.getModelName().equals("slim") ? Model.SLIM : Model.WIDE);
   }
}
*///?}
