package dev.ossphone.mc;

//? if >=1.21 <1.21.5 {
/*import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.function.Consumer;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryUtil;

/^* A shape that stays on the graphics card, up to 1.21.4: see render/Kept, which is this from 1.21.5 on. Render thread. ^/
public final class GlShape {
   private static ByteBufferBuilder room;
   private VertexBuffer kept;

   /^* @param order three corners for each triangle, or null: every four corners are a piece ^/
   public void put(RenderType like, int[] order, Consumer<VertexConsumer> fill) {
      this.drop();
      if (room == null) {
         room = new ByteBufferBuilder(1 << 20);
      }

      BufferBuilder to = new BufferBuilder(room, order == null ? VertexFormat.Mode.QUADS : VertexFormat.Mode.TRIANGLES, like.format());
      fill.accept(to);
      MeshData mesh = to.build();
      if (mesh == null) {
         return;
      }

      //? if >=1.21.2 {
      this.kept = new VertexBuffer(com.mojang.blaze3d.buffers.BufferUsage.STATIC_WRITE);
      //?} else {
      /^this.kept = new VertexBuffer(VertexBuffer.Usage.STATIC);
      ^///?}
      this.kept.bind();
      if (order == null) {
         this.kept.upload(mesh);
      } else {
         // The corners once each, and an order of our own.
         try (mesh; ByteBufferBuilder corners = new ByteBufferBuilder(mesh.vertexBuffer().remaining()); ByteBufferBuilder which = new ByteBufferBuilder(order.length * 4)) {
            int bytes = mesh.vertexBuffer().remaining();
            MemoryUtil.memCopy(MemoryUtil.memAddress(mesh.vertexBuffer()), corners.reserve(bytes), bytes);
            this.kept.upload(new MeshData(corners.build(), new MeshData.DrawState(like.format(), mesh.drawState().vertexCount(), order.length, VertexFormat.Mode.TRIANGLES, VertexFormat.IndexType.INT)));
            MemoryUtil.memIntBuffer(which.reserve(order.length * 4), order.length).put(order);
            this.kept.uploadIndexBuffer(which.build());
         }
      }

      VertexBuffer.unbind();
   }

   /^* @param place from its own measure to the eye's ^/
   public void draw(RenderType like, Matrix4f place) {
      if (this.kept == null) {
         return;
      }

      // The game takes the fog from the size of the model in the buffer, 150 blocks high: none.
      //? if >=1.21.2 {
      var fog = RenderSystem.getShaderFog();
      RenderSystem.setShaderFog(net.minecraft.client.renderer.FogParameters.NO_FOG);
      //?} else {
      /^float fog = RenderSystem.getShaderFogStart();
      RenderSystem.setShaderFogStart(Float.MAX_VALUE);
      ^///?}
      like.setupRenderState();
      try {
         this.kept.bind();
         this.kept.drawWithShader(place, RenderSystem.getProjectionMatrix(), RenderSystem.getShader());
         VertexBuffer.unbind();
      } finally {
         like.clearRenderState();
         //? if >=1.21.2 {
         RenderSystem.setShaderFog(fog);
         //?} else {
         /^RenderSystem.setShaderFogStart(fog);
         ^///?}
      }
   }

   public void drop() {
      if (this.kept != null) {
         this.kept.close();
         this.kept = null;
      }
   }
}
*///?} elif <1.21 {
/*import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import java.nio.ByteBuffer;
import java.util.function.Consumer;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.joml.Matrix4f;

/^* A shape that stays on the graphics card. Here a buffer takes no order of our own: its corners are repeated instead. ^/
public final class GlShape {
   private static BufferBuilder room;
   private static BufferBuilder repeated;
   private VertexBuffer kept;

   /^* @param order three corners for each triangle, or null: every four corners are a piece ^/
   public void put(RenderType like, int[] order, Consumer<VertexConsumer> fill) {
      this.drop();
      if (room == null) {
         room = new BufferBuilder(1 << 20);
      }

      VertexFormat format = like.format();
      room.begin(order == null ? VertexFormat.Mode.QUADS : VertexFormat.Mode.TRIANGLES, format);
      fill.accept(room);
      BufferBuilder.RenderedBuffer made = room.endOrDiscardIfEmpty();
      if (made == null) {
         return;
      }

      if (order != null) {
         made = repeat(made, format, order);
      }

      this.kept = new VertexBuffer(VertexBuffer.Usage.STATIC);
      this.kept.bind();
      this.kept.upload(made);
      VertexBuffer.unbind();
   }

   private static BufferBuilder.RenderedBuffer repeat(BufferBuilder.RenderedBuffer once, VertexFormat format, int[] order) {
      if (repeated == null) {
         repeated = new BufferBuilder(1 << 20);
      }

      repeated.begin(VertexFormat.Mode.TRIANGLES, format);
      ByteBuffer from = once.vertexBuffer();
      int start = from.position();
      for (int corner : order) {
         int at = start + corner * format.getVertexSize();
         for (VertexFormatElement e : format.getElements()) {
            if (e.getUsage() != VertexFormatElement.Usage.PADDING) {
               for (int i = 0; i < e.getByteSize(); i++) {
                  repeated.putByte(i, from.get(at + i));
               }

               repeated.nextElement();
            }

            at += e.getByteSize();
         }

         repeated.endVertex();
      }

      once.release();
      return repeated.end();
   }

   /^* @param place from its own measure to the eye's ^/
   public void draw(RenderType like, Matrix4f place) {
      if (this.kept == null) {
         return;
      }

      // The game takes the fog from the size of the model in the buffer, 150 blocks high: none.
      float fog = RenderSystem.getShaderFogStart();
      RenderSystem.setShaderFogStart(Float.MAX_VALUE);
      like.setupRenderState();
      try {
         this.kept.bind();
         this.kept.drawWithShader(place, RenderSystem.getProjectionMatrix(), RenderSystem.getShader());
         VertexBuffer.unbind();
      } finally {
         like.clearRenderState();
         RenderSystem.setShaderFogStart(fog);
      }
   }

   public void drop() {
      if (this.kept != null) {
         this.kept.close();
         this.kept = null;
      }
   }
}
*///?}
