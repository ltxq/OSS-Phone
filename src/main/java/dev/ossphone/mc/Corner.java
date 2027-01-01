package dev.ossphone.mc;

//? if <1.21 {
/*import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Vector3f;
import org.joml.Vector4f;

/^*
 * One corner of a shape, said as later versions say it: color, picture, overlay, light and the surface's direction, in that
 * order. Here it also has to be ended, after the light if it has no overlay (the game's format for texts), else after the
 * direction. Render thread; there is only one of them.
 ^/
public final class Corner {
   private static final Corner ONE = new Corner();
   private final Vector4f at = new Vector4f();
   private final Vector3f way = new Vector3f();
   private VertexConsumer to;
   private boolean lit;

   private Corner() {
   }

   public static Corner of(VertexConsumer to) {
      ONE.to = to;
      ONE.lit = false;
      return ONE;
   }

   public Corner addVertex(float x, float y, float z) {
      this.to.vertex(x, y, z);
      return this;
   }

   public Corner addVertex(PoseStack.Pose entry, float x, float y, float z) {
      entry.pose().transform(this.at.set(x, y, z, 1.0F));
      return this.addVertex(this.at.x, this.at.y, this.at.z);
   }

   public void addVertex(float x, float y, float z, int color, float u, float v, int overlay, int light, float nx, float ny, float nz) {
      this.to.vertex(x, y, z, (color >> 16 & 255) / 255.0F, (color >> 8 & 255) / 255.0F, (color & 255) / 255.0F, (color >>> 24) / 255.0F, u, v, overlay, light, nx, ny, nz);
   }

   public Corner setColor(int color) {
      this.to.color(color >> 16 & 255, color >> 8 & 255, color & 255, color >>> 24);
      return this;
   }

   public Corner setUv(float u, float v) {
      this.to.uv(u, v);
      return this;
   }

   public Corner setOverlay(int overlay) {
      this.to.overlayCoords(overlay);
      this.lit = true;
      return this;
   }

   public Corner setLight(int light) {
      this.to.uv2(light);
      if (!this.lit) {
         this.to.endVertex();
      }

      return this;
   }

   public void setNormal(float x, float y, float z) {
      this.to.normal(x, y, z);
      this.to.endVertex();
   }

   public void setNormal(PoseStack.Pose entry, float x, float y, float z) {
      entry.normal().transform(this.way.set(x, y, z));
      this.setNormal(this.way.x, this.way.y, this.way.z);
   }
}
*///?}
