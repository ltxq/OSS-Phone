package dev.ossphone.mc;

//? if <1.21.9 {
/*import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderType;

/^*
 * Up to 1.21.8 the game does not collect what is to be drawn. The same calls as later, straight into its buffers: what is
 * sent first is drawn first, so the order is that of the calls.
 ^/
public record SubmitNodeCollector(MultiBufferSource buffers) implements OrderedSubmitNodeCollector {
   public OrderedSubmitNodeCollector order(int order) {
      return this;
   }

   @Override
   public void submitCustomGeometry(PoseStack pose, RenderType like, Shape shape) {
      shape.render(pose.last(), this.buffers.getBuffer(like));
   }
}
*///?}
