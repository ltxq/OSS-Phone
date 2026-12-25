package dev.ossphone.render;

import dev.ossphone.mc.Mc;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.ossphone.OssPhone;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * Minecraft 1.21.11: the phone body kept on the GPU, in a render pass of its own right before the hands and the phone
 * screen. The 26.x version is src/main/java/dev/ossphone/render/PhoneMesh.java. Here the light is worked out from
 * normals that are already turned, so the buffer is made again when the phone was turned, too.
 */
final class PhoneMesh {
   private static final int FULL_BRIGHT = 15728880;

   /** [0] = front and sides only (first person), [1] = everything (selfie view). */
   private final GpuBuffer[] buffers = new GpuBuffer[2];
   private final int[] vertexCounts = new int[2];
   private int builtFrame;
   private int builtBack;
   private int builtLight = Integer.MIN_VALUE;
   private final Matrix3f builtTurn = new Matrix3f();

   /** The draw asked for this frame (render thread): the full model-view matrix, or null. */
   private Matrix4f pending;
   private boolean pendingAll;
   private boolean failed;

   /** Called where the phone is submitted: remembers what to draw when the hand pass runs. */
   void request(Matrix4f modelView, boolean all, PhoneModel model, int frame, int back, int light) {
      if (this.failed) {
         return;
      }

      // Without the size of the phone: only how it is turned.
      Matrix3f turn = new Matrix3f(new Matrix4f(Mc.modelView()).invert().mul(modelView)).normal();
      Vector3f column = new Vector3f();
      boolean turned = false;
      for (int i = 0; i < 3; i++) {
         turn.setColumn(i, turn.getColumn(i, column).normalize());
         // Less than a degree is not seen.
         turned |= column.dot(this.builtTurn.getColumn(i, new Vector3f())) < 0.99985F;
      }

      if (turned || frame != this.builtFrame || back != this.builtBack || light != this.builtLight || this.buffers[0] == null) {
         this.rebuild(model, frame, back, light, turn);
      }

      this.pending = modelView;
      this.pendingAll = all;
   }

   /** A draw was asked for this frame. */
   boolean pending() {
      return this.pending != null && !this.failed;
   }

   /** True if the GPU path is working; otherwise the caller draws the body the old way. */
   boolean usable() {
      return !this.failed;
   }

   /** Runs before the hands are drawn, with their projection. {@code pass}: there is none in this version. */
   void draw(RenderPass pass) {
      Matrix4f mv = this.pending;
      this.pending = null;
      int which = this.pendingAll ? 1 : 0;
      GpuBuffer vb = this.buffers[which];
      if (mv == null || vb == null || this.failed) {
         return;
      }

      try {
         Minecraft mc = Minecraft.getInstance();
         int indices = this.vertexCounts[which] / 4 * 6;
         RenderSystem.AutoStorageIndexBuffer quads = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS);
         GpuBuffer order = quads.getBuffer(indices);
         var place = RenderSystem.getDynamicUniforms().writeTransform(mv, new Vector4f(1.0F, 1.0F, 1.0F, 1.0F), new Vector3f(), new Matrix4f());
         RenderTarget to = mc.getMainRenderTarget();
         var color = RenderSystem.outputColorTextureOverride != null ? RenderSystem.outputColorTextureOverride : to.getColorTextureView();
         var depth = RenderSystem.outputDepthTextureOverride != null ? RenderSystem.outputDepthTextureOverride : to.getDepthTextureView();
         var smooth = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
         try (RenderPass own = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "ossphone body", color, java.util.OptionalInt.empty(), depth, java.util.OptionalDouble.empty())) {
            own.setPipeline(RenderTypes.entityCutout(ScreenCanvas.WHITE).pipeline());
            RenderSystem.bindDefaultUniforms(own);
            // The game takes the fog from the size of the model in the buffer, 150 blocks high: none.
            own.setUniform("Fog", ((dev.ossphone.mixin.GameRendererAccessor)mc.gameRenderer).ossphone$fog().getBuffer(net.minecraft.client.renderer.fog.FogRenderer.FogMode.NONE));
            own.setUniform("DynamicTransforms", place);
            own.setVertexBuffer(0, vb);
            own.bindTexture("Sampler0", mc.getTextureManager().getTexture(ScreenCanvas.WHITE).getTextureView(), smooth);
            own.bindTexture("Sampler1", mc.gameRenderer.overlayTexture().getTextureView(), smooth);
            own.bindTexture("Sampler2", mc.gameRenderer.lightTexture().getTextureView(), smooth);
            own.setIndexBuffer(order, quads.type());
            own.drawIndexed(0, 0, indices, 1);
         }
      } catch (RuntimeException | LinkageError e) {
         this.failed = true;
         OssPhone.LOGGER.error("Phone mesh draw failed; falling back to per-frame geometry", e);
      }
   }

   private void rebuild(PhoneModel model, int frame, int back, int light, Matrix3f turn) {
      try {
         for (int which = 0; which < 2; which++) {
            boolean all = which == 1;
            try (ByteBufferBuilder bytes = new ByteBufferBuilder(1 << 20)) {
               BufferBuilder bb = new BufferBuilder(bytes, VertexFormat.Mode.QUADS, DefaultVertexFormat.NEW_ENTITY);
               fill(bb, model, all, frame, back, light, turn);
               try (MeshData mesh = bb.build()) {
                  GpuBuffer old = this.buffers[which];
                  if (old != null) {
                     old.close();
                  }

                  if (mesh == null) {
                     this.buffers[which] = null;
                     this.vertexCounts[which] = 0;
                  } else {
                     this.buffers[which] = RenderSystem.getDevice()
                        .createBuffer(() -> "ossphone body", GpuBuffer.USAGE_VERTEX, mesh.vertexBuffer());
                     this.vertexCounts[which] = mesh.drawState().vertexCount();
                  }
               }
            }
         }

         this.builtFrame = frame;
         this.builtBack = back;
         this.builtLight = light;
         this.builtTurn.set(turn);
      } catch (RuntimeException | LinkageError e) {
         this.failed = true;
         OssPhone.LOGGER.error("Phone mesh upload failed; falling back to per-frame geometry", e);
      }
   }

   /** Model-space vertices (millimetres); each triangle is a quad with its last corner repeated. */
   private static void fill(BufferBuilder bb, PhoneModel model, boolean all, int frame, int back, int light, Matrix3f turn) {
      Vector3f n = new Vector3f();
      int overlay = OverlayTexture.NO_OVERLAY;

      for (PhoneModel.Part part : PhoneModel.Part.values()) {
         float[] m = !all && PhoneRenderer.backSide(part) ? null : model.mesh(part);
         if (m == null) {
            continue;
         }

         int color = PhoneRenderer.colorOf(part, frame, back);
         int l = part == PhoneModel.Part.FLASH ? FULL_BRIGHT : light;

         for (int t = 0; t < m.length; t += 18) {
            for (int k = 0; k < 4; k++) {
               int o = t + Math.min(k, 2) * 6;
               turn.transform(n.set(m[o + 3], m[o + 4], m[o + 5])).normalize();
               bb.addVertex(m[o], m[o + 1], m[o + 2], color, 0.5F, 0.5F, overlay, l, n.x, n.y, n.z);
            }
         }
      }

      for (PhoneModel.Face face : model.faces()) {
         if (!all && PhoneRenderer.backSide(face.part())) {
            continue;
         }

         int color = PhoneRenderer.colorOf(face.part(), frame, back);
         int l = face.part() == PhoneModel.Part.FLASH ? FULL_BRIGHT : light;
         float[] v = face.v();

         for (int k = 0; k < 4; k++) {
            int o = k * 6;
            turn.transform(n.set(v[o + 3], v[o + 4], v[o + 5])).normalize();
            bb.addVertex(v[o], v[o + 1], v[o + 2], color, 0.5F, 0.5F, overlay, l, n.x, n.y, n.z);
         }
      }
   }
}
