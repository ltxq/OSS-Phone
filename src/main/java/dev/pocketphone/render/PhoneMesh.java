package dev.pocketphone.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import dev.pocketphone.PocketPhone;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.PreparedRenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix4f;

/**
 * The phone body kept on the GPU. The model never changes shape, so its vertices are uploaded once (again only
 * when the colour or the light changes) and each frame just draws that buffer with the phone's transform,
 * instead of sending some 50,000 vertices through the CPU every frame.
 *
 * <p>Drawn inside the game's own hand pass (see GameRendererMixin), right after the hands and the phone screen,
 * so it shares their projection and depth buffer.
 */
final class PhoneMesh {
   private static final int FULL_BRIGHT = 15728880;

   /** [0] = front and sides only (first person), [1] = everything (selfie view). */
   private final GpuBuffer[] buffers = new GpuBuffer[2];
   private final int[] vertexCounts = new int[2];
   private int builtFrame;
   private int builtBack;
   private int builtLight = Integer.MIN_VALUE;

   /** The draw asked for this frame (render thread): the full model-view matrix, or null. */
   private Matrix4f pending;
   private boolean pendingAll;
   private boolean failed;

   /** Called where the phone is submitted: remembers what to draw when the hand pass runs. */
   void request(Matrix4f modelView, boolean all, PhoneModel model, int frame, int back, int light) {
      if (this.failed) {
         return;
      }

      if (frame != this.builtFrame || back != this.builtBack || light != this.builtLight || this.buffers[0] == null) {
         this.rebuild(model, frame, back, light);
      }

      this.pending = modelView;
      this.pendingAll = all;
   }

   /** True if the GPU path is working; otherwise the caller draws the body the old way. */
   boolean usable() {
      return !this.failed;
   }

   /** Runs in the hand render pass after everything else was drawn. */
   void draw(RenderPass pass) {
      Matrix4f mv = this.pending;
      this.pending = null;
      int which = this.pendingAll ? 1 : 0;
      GpuBuffer vb = this.buffers[which];
      if (mv == null || vb == null || this.failed) {
         return;
      }

      try {
         // The render type gives the textures (white, overlay, lightmap) in the slots the pipeline expects.
         PreparedRenderType prepared = RenderTypes.entityCutout(ScreenCanvas.WHITE).prepare();
         int vertices = this.vertexCounts[which];
         int indices = vertices / 4 * 6;
         RenderSystem.AutoStorageIndexBuffer quads = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
         pass.setPipeline(RenderSystem.getCompiledPipeline(RenderPipelines.ENTITY_CUTOUT));
         RenderSystem.bindDefaultUniforms(pass);
         pass.setUniform("DynamicTransforms", RenderSystem.getDynamicUniforms().writeTransform(mv));
         pass.setVertexBuffer(0, vb.slice());

         for (PreparedRenderType.Texture t : prepared.textures()) {
            pass.setUniform(t.name(), t.textureView(), t.sampler());
         }

         pass.setIndexBuffer(quads.getBuffer(indices), quads.type());
         pass.drawIndexed(indices, 1, 0, 0, 0);
      } catch (RuntimeException | LinkageError e) {
         this.failed = true;
         PocketPhone.LOGGER.error("Phone mesh draw failed; falling back to per-frame geometry", e);
      }
   }

   private void rebuild(PhoneModel model, int frame, int back, int light) {
      try {
         for (int which = 0; which < 2; which++) {
            boolean all = which == 1;
            try (ByteBufferBuilder bytes = new ByteBufferBuilder(1 << 20)) {
               BufferBuilder bb = new BufferBuilder(bytes, PrimitiveTopology.QUADS, DefaultVertexFormat.ENTITY);
               fill(bb, model, all, frame, back, light);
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
                        .createBuffer(() -> "pocketphone body", GpuBuffer.USAGE_VERTEX, mesh.vertexBuffer());
                     this.vertexCounts[which] = mesh.drawState().vertexCount();
                  }
               }
            }
         }

         this.builtFrame = frame;
         this.builtBack = back;
         this.builtLight = light;
      } catch (RuntimeException | LinkageError e) {
         this.failed = true;
         PocketPhone.LOGGER.error("Phone mesh upload failed; falling back to per-frame geometry", e);
      }
   }

   /** Model-space vertices (millimetres); each triangle is a quad with its last corner repeated. */
   private static void fill(BufferBuilder bb, PhoneModel model, boolean all, int frame, int back, int light) {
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
               bb.addVertex(m[o], m[o + 1], m[o + 2], color, 0.5F, 0.5F, overlay, l, m[o + 3], m[o + 4], m[o + 5]);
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
            bb.addVertex(v[o], v[o + 1], v[o + 2], color, 0.5F, 0.5F, overlay, l, v[o + 3], v[o + 4], v[o + 5]);
         }
      }
   }
}
