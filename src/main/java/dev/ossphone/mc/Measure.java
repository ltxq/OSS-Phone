package dev.ossphone.mc;

//? if <1.21.6 {
/*import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.world.phys.AABB;

/^* Up to 1.21.5 an item does not know its size: it is drawn into this, which draws nothing and keeps the outermost corners. ^/
final class Measure implements MultiBufferSource {
   private float x0 = Float.MAX_VALUE;
   private float y0 = Float.MAX_VALUE;
   private float z0 = Float.MAX_VALUE;
   private float x1 = -Float.MAX_VALUE;
   private float y1 = -Float.MAX_VALUE;
   private float z1 = -Float.MAX_VALUE;

   AABB box() {
      return this.x1 < this.x0 ? new AABB(0.0, 0.0, 0.0, 0.0, 0.0, 0.0) : new AABB(this.x0, this.y0, this.z0, this.x1, this.y1, this.z1);
   }

   /^* Each time another one: the game does not accept the same one twice for things that shimmer. ^/
   @Override
   public VertexConsumer getBuffer(RenderType like) {
      return new VertexConsumer() {
         //? if >=1.21 {
         @Override
         public VertexConsumer addVertex(float x, float y, float z) {
            Measure.this.x0 = Math.min(Measure.this.x0, x);
            Measure.this.y0 = Math.min(Measure.this.y0, y);
            Measure.this.z0 = Math.min(Measure.this.z0, z);
            Measure.this.x1 = Math.max(Measure.this.x1, x);
            Measure.this.y1 = Math.max(Measure.this.y1, y);
            Measure.this.z1 = Math.max(Measure.this.z1, z);
            return this;
         }

         @Override
         public VertexConsumer setColor(int r, int g, int b, int a) {
            return this;
         }

         @Override
         public VertexConsumer setUv(float u, float v) {
            return this;
         }

         @Override
         public VertexConsumer setUv1(int u, int v) {
            return this;
         }

         @Override
         public VertexConsumer setUv2(int u, int v) {
            return this;
         }

         @Override
         public VertexConsumer setNormal(float x, float y, float z) {
            return this;
         }
         //?} else {
         /^@Override
         public VertexConsumer vertex(double x, double y, double z) {
            Measure.this.x0 = Math.min(Measure.this.x0, (float)x);
            Measure.this.y0 = Math.min(Measure.this.y0, (float)y);
            Measure.this.z0 = Math.min(Measure.this.z0, (float)z);
            Measure.this.x1 = Math.max(Measure.this.x1, (float)x);
            Measure.this.y1 = Math.max(Measure.this.y1, (float)y);
            Measure.this.z1 = Math.max(Measure.this.z1, (float)z);
            return this;
         }

         @Override
         public VertexConsumer color(int r, int g, int b, int a) {
            return this;
         }

         @Override
         public VertexConsumer uv(float u, float v) {
            return this;
         }

         @Override
         public VertexConsumer overlayCoords(int u, int v) {
            return this;
         }

         @Override
         public VertexConsumer uv2(int u, int v) {
            return this;
         }

         @Override
         public VertexConsumer normal(float x, float y, float z) {
            return this;
         }

         @Override
         public void endVertex() {
         }

         @Override
         public void defaultColor(int r, int g, int b, int a) {
         }

         @Override
         public void unsetDefaultColor() {
         }
         ^///?}
      };
   }
}
*///?}
