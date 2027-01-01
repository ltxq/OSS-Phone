package dev.ossphone.mc;

//? if <1.21.9 {
/*import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderType;

/^*
 * Up to 1.21.8 the game does not collect what is to be drawn. The same calls as later, straight into its buffers: what is
 * sent first is drawn first, so the order is that of the calls.
 ^/
//? if >=1.21 {
public record SubmitNodeCollector(MultiBufferSource buffers) implements OrderedSubmitNodeCollector {
//?} else {
/^public record SubmitNodeCollector(MultiBufferSource buffers, org.joml.Matrix4f turned) implements OrderedSubmitNodeCollector {
   public SubmitNodeCollector(MultiBufferSource buffers) {
      this(buffers, null);
   }

   /^¹* For a player who is drawn in the world: {@code pose} becomes what it is in later versions, along the world's axes. ¹^/
   public static SubmitNodeCollector inWorld(MultiBufferSource buffers, PoseStack pose) {
      // In the inventory it is large, and no camera is turned; nor is it for the video call.
      org.joml.Matrix4f turned = dev.ossphone.render.SelfieCam.drawing() || pose.last().pose().getScale(new org.joml.Vector3f()).x > 10.0F ? null : Mc.turned;
      if (turned != null) {
         org.joml.Matrix4f back = new org.joml.Matrix4f(turned).invert();
         pose.last().pose().mulLocal(back);
         pose.last().normal().mulLocal(new org.joml.Matrix3f(back));
      }

      return new SubmitNodeCollector(buffers, turned);
   }

^///?}
   public OrderedSubmitNodeCollector order(int order) {
      return this;
   }

   @Override
   public void submitCustomGeometry(PoseStack pose, RenderType like, Shape shape) {
      //? if <1.21 {
      /^if (this.turned != null) {
         pose.pushPose();
         pose.last().pose().mulLocal(this.turned);
         pose.last().normal().mulLocal(new org.joml.Matrix3f(this.turned));
         shape.render(pose.last(), this.buffers.getBuffer(like));
         pose.popPose();
         return;
      }

      ^///?}
      shape.render(pose.last(), this.buffers.getBuffer(like));
   }
}
*///?}
