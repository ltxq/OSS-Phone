package dev.ossphone.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
//? if >=1.21.5 {
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
//?}
import java.util.function.Consumer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
//? if >=26.2 {
import com.mojang.renderpearl.api.pipeline.IndexType;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import dev.ossphone.mc.Mc;
import net.minecraft.client.renderer.rendertype.PreparedRenderType;
//?}
//? if >=1.21.5 <26.2 {
/*import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
*///?}
//? if >=1.21.6 <26.2 {
/*import com.mojang.renderpearl.api.textures.FilterMode;
import org.joml.Vector3f;
import org.joml.Vector4f;
*///?}

/**
 * A shape that stays on the graphics card and is only sent again when it changed, instead of corner by corner in every
 * frame. Before 26.2 each is drawn in a render pass of its own.
 */
final class Kept {
   //? if <1.21.5 {
   /*private final dev.ossphone.mc.GlShape shape = new dev.ossphone.mc.GlShape();

   Kept(String name) {
   }

   /^* @param order three corners for each triangle, or null: every four corners are a piece ^/
   void put(RenderType like, int[] order, Consumer<VertexConsumer> fill) {
      this.shape.put(like, order, fill);
   }

   /^*
    * @param pass there is none in this version
    * @param skin the picture on it, the same as the type's
    * @param place from its own measure to the eye's
    ^/
   void draw(Object pass, RenderType like, Identifier skin, Matrix4f place) {
      this.shape.draw(like, place);
   }

   void drop() {
      this.shape.drop();
   }
   *///?} else {
   /** Used again and again by all of them (render thread). */
   private static ByteBufferBuilder room;

   private final String name;
   private GpuBuffer corners;
   private GpuBuffer order;
   private int count;

   Kept(String name) {
      this.name = name;
   }

   /**
    * Outside a render pass.
    *
    * @param like what it is drawn as
    * @param order three corners for each triangle, or null: every four corners are a piece
    */
   void put(RenderType like, int[] order, Consumer<VertexConsumer> fill) {
      this.drop();
      if (room == null) {
         room = new ByteBufferBuilder(1 << 20);
      }

      //? if >=26.2 {
      BufferBuilder to = new BufferBuilder(room, order == null ? PrimitiveTopology.QUADS : PrimitiveTopology.TRIANGLES, like.format());
      //?} else {
      /*BufferBuilder to = new BufferBuilder(room, order == null ? VertexFormat.Mode.QUADS : VertexFormat.Mode.TRIANGLES, like.format());
      *///?}
      fill.accept(to);
      try (MeshData mesh = to.build()) {
         if (mesh != null) {
            //? if >=1.21.6 {
            this.corners = RenderSystem.getDevice().createBuffer(() -> this.name, GpuBuffer.USAGE_VERTEX, mesh.vertexBuffer());
            //?} else {
            /*this.corners = RenderSystem.getDevice().createBuffer(() -> this.name, com.mojang.blaze3d.buffers.BufferType.VERTICES, com.mojang.blaze3d.buffers.BufferUsage.STATIC_WRITE, mesh.vertexBuffer());
            *///?}
            this.count = order == null ? mesh.drawState().vertexCount() / 4 * 6 : order.length;
            if (order != null) {
               ByteBuffer b = ByteBuffer.allocateDirect(order.length * 4).order(ByteOrder.nativeOrder());
               b.asIntBuffer().put(order);
               //? if >=1.21.6 {
               this.order = RenderSystem.getDevice().createBuffer(() -> this.name, GpuBuffer.USAGE_INDEX, b);
               //?} else {
               /*this.order = RenderSystem.getDevice().createBuffer(() -> this.name, com.mojang.blaze3d.buffers.BufferType.INDICES, com.mojang.blaze3d.buffers.BufferUsage.STATIC_WRITE, b);
               *///?}
            }
         }
      }
   }

   //? if >=26.2 {
   /**
    * @param skin the picture on it, the same as the type's
    * @param place from its own measure to the eye's
    */
   void draw(RenderPass pass, RenderType like, Identifier skin, Matrix4f place) {
      if (this.corners == null) {
         return;
      }

      // The render type gives the textures in the slots the pipeline expects.
      PreparedRenderType prepared = like.prepare();
      //? if >=26.4 {
      /*Mc.setPipeline(pass, prepared.pipelineProvider().apply(null));
      *///?} else {
      Mc.setPipeline(pass, like.pipeline());
      //?}
      RenderSystem.bindDefaultUniforms(pass);
      pass.setUniform("DynamicTransforms", RenderSystem.getDynamicUniforms().writeTransform(place));
      pass.setVertexBuffer(0, this.corners.slice());
      Mc.bindTextures(pass, prepared);
      if (this.order != null) {
         pass.setIndexBuffer(this.order, IndexType.INT);
      } else {
         RenderSystem.AutoStorageIndexBuffer quads = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
         pass.setIndexBuffer(quads.getBuffer(this.count), quads.type());
      }

      pass.drawIndexed(this.count, 1, 0, 0, 0);
   }
   //?} elif <1.21.6 {
   /*/^*
    * @param pass there is none in this version
    * @param skin the picture on it, the same as the type's
    * @param place from its own measure to the eye's
    ^/
   void draw(RenderPass pass, RenderType like, Identifier skin, Matrix4f place) {
      if (this.corners == null) {
         return;
      }

      RenderSystem.AutoStorageIndexBuffer quads = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS);
      GpuBuffer index = this.order != null ? this.order : quads.getBuffer(this.count);
      RenderTarget to = Minecraft.getInstance().getMainRenderTarget();
      // The game takes the fog from the size of the model in the buffer, 150 blocks high: none.
      var fog = RenderSystem.getShaderFog();
      RenderSystem.setShaderFog(net.minecraft.client.renderer.FogParameters.NO_FOG);
      RenderSystem.getModelViewStack().pushMatrix().set(place);
      like.setupRenderState();
      try (RenderPass own = RenderSystem.getDevice().createCommandEncoder().createRenderPass(to.getColorTexture(), java.util.OptionalInt.empty(), to.getDepthTexture(), java.util.OptionalDouble.empty())) {
         own.setPipeline(like.getRenderPipeline());
         own.setVertexBuffer(0, this.corners);
         for (int i = 0; i < 12; i++) {
            var picture = RenderSystem.getShaderTexture(i);
            if (picture != null) {
               own.bindSampler("Sampler" + i, picture);
            }
         }

         own.setIndexBuffer(index, this.order != null ? VertexFormat.IndexType.INT : quads.type());
         own.drawIndexed(0, this.count);
      } finally {
         like.clearRenderState();
         RenderSystem.getModelViewStack().popMatrix();
         RenderSystem.setShaderFog(fog);
      }
   }
   *///?} else {
   /*/^*
    * @param pass there is none in this version
    * @param skin the picture on it
    * @param place from its own measure to the eye's
    ^/
   void draw(RenderPass pass, RenderType like, Identifier skin, Matrix4f place) {
      if (this.corners == null) {
         return;
      }

      Minecraft mc = Minecraft.getInstance();
      RenderSystem.AutoStorageIndexBuffer quads = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS);
      GpuBuffer index = this.order != null ? this.order : quads.getBuffer(this.count);
      //? if >=1.21.11 {
      var where = RenderSystem.getDynamicUniforms().writeTransform(place, new Vector4f(1.0F, 1.0F, 1.0F, 1.0F), new Vector3f(), new Matrix4f());
      //?} else {
      /^var where = RenderSystem.getDynamicUniforms().writeTransform(place, new Vector4f(1.0F, 1.0F, 1.0F, 1.0F), new Vector3f(), new Matrix4f(), RenderSystem.getShaderLineWidth());
      ^///?}
      RenderTarget to = mc.getMainRenderTarget();
      var color = RenderSystem.outputColorTextureOverride != null ? RenderSystem.outputColorTextureOverride : to.getColorTextureView();
      var depth = RenderSystem.outputDepthTextureOverride != null ? RenderSystem.outputDepthTextureOverride : to.getDepthTextureView();
      //? if >=1.21.11 {
      var smooth = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
      //?}
      var picture = mc.getTextureManager().getTexture(skin);
      try (RenderPass own = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> this.name, color, java.util.OptionalInt.empty(), depth, java.util.OptionalDouble.empty())) {
         //? if >=1.21.9 {
         own.setPipeline(like.pipeline());
         //?} else {
         /^own.setPipeline(((dev.ossphone.mixin.RenderTypeAccessor)like).ossphone$pipeline());
         ^///?}
         RenderSystem.bindDefaultUniforms(own);
         // The game takes the fog from the size of the model in the buffer, 150 blocks high: none.
         own.setUniform("Fog", ((dev.ossphone.mixin.GameRendererAccessor)mc.gameRenderer).ossphone$fog().getBuffer(net.minecraft.client.renderer.fog.FogRenderer.FogMode.NONE));
         own.setUniform("DynamicTransforms", where);
         own.setVertexBuffer(0, this.corners);
         //? if >=1.21.11 {
         own.bindTexture("Sampler0", picture.getTextureView(), skin == ScreenCanvas.WHITE ? smooth : picture.getSampler());
         own.bindTexture("Sampler1", mc.gameRenderer.overlayTexture().getTextureView(), smooth);
         //?} else {
         /^// How a picture is smoothed is up to the picture itself.
         own.bindSampler("Sampler0", picture.getTextureView());
         mc.gameRenderer.overlayTexture().setupOverlayColor();
         own.bindSampler("Sampler1", RenderSystem.getShaderTexture(1));
         mc.gameRenderer.overlayTexture().teardownOverlayColor();
         own.bindSampler("Sampler2", mc.gameRenderer.lightTexture().getTextureView());
         ^///?}
         //? if >=26 {
         own.bindTexture("Sampler2", mc.gameRenderer.lightmap(), smooth);
         //?} elif >=1.21.11 {
         /^own.bindTexture("Sampler2", mc.gameRenderer.lightTexture().getTextureView(), smooth);
         ^///?}
         own.setIndexBuffer(index, this.order != null ? VertexFormat.IndexType.INT : quads.type());
         own.drawIndexed(0, 0, this.count, 1);
      }
   }
   *///?}

   void drop() {
      if (this.corners != null) {
         this.corners.close();
      }

      if (this.order != null) {
         this.order.close();
      }

      this.corners = null;
      this.order = null;
      this.count = 0;
   }
   //?}
}
