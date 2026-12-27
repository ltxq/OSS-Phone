package dev.ossphone.mc;

//? if <1.21.9 {
/*import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.rendertype.RenderType;

/^* Up to 1.21.8 whatever is drawn goes to the game at once: see {@link SubmitNodeCollector}. ^/
public interface OrderedSubmitNodeCollector {
   void submitCustomGeometry(PoseStack pose, RenderType like, Shape shape);

   interface Shape {
      void render(PoseStack.Pose entry, VertexConsumer to);
   }
}
*///?}
