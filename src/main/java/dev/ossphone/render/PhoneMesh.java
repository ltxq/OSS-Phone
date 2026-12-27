package dev.ossphone.render;

//? if >=1.21.5 {
import com.mojang.renderpearl.api.commands.RenderPass;
//?}
import dev.ossphone.OssPhone;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix4f;
//? if <26.2 {
/*import dev.ossphone.mc.Mc;
import org.joml.Matrix3f;
import org.joml.Vector3f;
*///?}

/**
 * The phone body kept on the GPU. The model never changes shape, so its corners are uploaded once (again only
 * when the colour or the light changes) and each frame just draws that buffer with the phone's transform.
 *
 * <p>Drawn inside the game's own hand pass (see GameRendererMixin), right before the hands and the phone screen,
 * so it shares their projection and depth buffer. Before 26.2 it has a pass of its own there, and the light is worked
 * out from normals that are already turned: then the buffer is made again when the phone was turned, too.
 */
final class PhoneMesh {
   private static final int FULL_BRIGHT = 15728880;

   /** What is on the GPU, and what it was made for. */
   private static final class Shape {
      final Kept kept = new Kept("ossphone body");
      Welded of;
      int frame;
      int back;
      int light;
      //? if <26.2 {
      /*final Matrix3f turn = new Matrix3f();
      *///?}
   }

   /** [0] = front and sides only (first person), [1] = everything (selfie view). */
   private final Shape[] shapes = {new Shape(), new Shape()};

   /** The draw asked for this frame (render thread): the full model-view matrix, or null. */
   private Matrix4f pending;
   private boolean pendingAll;
   private boolean failed;

   /** Called where the phone is submitted: remembers what to draw when the hand pass runs. */
   void request(Matrix4f modelView, boolean all, PhoneModel model, int frame, int back, int light) {
      if (this.failed) {
         return;
      }

      //? if >=26.2 {
      Shape s = this.shapes[all ? 1 : 0];
      if (s.of == null || frame != s.frame || back != s.back || light != s.light) {
         this.rebuild(s, all, model, frame, back, light);
      }
      //?} else {
      /*// Without the size of the phone: only how it is turned.
      Matrix3f turn = new Matrix3f(new Matrix4f(Mc.modelView()).invert().mul(modelView)).normal();
      Shape s = this.shapes[all ? 1 : 0];
      Vector3f column = new Vector3f();
      boolean turned = false;
      for (int i = 0; i < 3; i++) {
         turn.setColumn(i, turn.getColumn(i, column).normalize());
         // Less than a degree is not seen.
         turned |= column.dot(s.turn.getColumn(i, new Vector3f())) < 0.99985F;
      }

      if (turned || s.of == null || frame != s.frame || back != s.back || light != s.light) {
         this.rebuild(s, all, model, frame, back, light, turn);
      }
      *///?}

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

   /** Runs right before the hands are drawn, with their projection. {@code pass}: null before 26.2. */
   //? if >=1.21.5 {
   void draw(RenderPass pass) {
   //?} else {
   /*void draw(Object pass) {
   *///?}
      Matrix4f mv = this.pending;
      this.pending = null;
      if (mv == null || this.failed) {
         return;
      }

      try {
         this.shapes[this.pendingAll ? 1 : 0].kept.draw(pass, RenderTypes.entityCutout(ScreenCanvas.WHITE), ScreenCanvas.WHITE, mv);
      } catch (RuntimeException | LinkageError e) {
         this.failed = true;
         OssPhone.LOGGER.error("Phone mesh draw failed; falling back to per-frame geometry", e);
      }
   }

   //? if >=26.2 {
   private void rebuild(Shape s, boolean all, PhoneModel model, int frame, int back, int light) {
   //?} else {
   /*private void rebuild(Shape s, boolean all, PhoneModel model, int frame, int back, int light, Matrix3f turn) {
   *///?}
      try {
         if (s.of == null) {
            s.of = new Welded(model, all);
         }

         Welded w = s.of;
         //? if <26.2 {
         /*Vector3f n = new Vector3f();
         *///?}
         // Model space (millimetres).
         s.kept.put(RenderTypes.entityCutout(ScreenCanvas.WHITE), w.order, to -> {
            for (int i = 0, o = 0; i < w.part.length; i++, o += 6) {
               int l = w.part[i] == PhoneModel.Part.FLASH ? FULL_BRIGHT : light;
               //? if >=26.2 {
               to.addVertex(w.v[o], w.v[o + 1], w.v[o + 2], PhoneRenderer.colorOf(w.part[i], frame, back), 0.5F, 0.5F, OverlayTexture.NO_OVERLAY, l, w.v[o + 3], w.v[o + 4], w.v[o + 5]);
               //?} else {
               /*turn.transform(n.set(w.v[o + 3], w.v[o + 4], w.v[o + 5])).normalize();
               to.addVertex(w.v[o], w.v[o + 1], w.v[o + 2], PhoneRenderer.colorOf(w.part[i], frame, back), 0.5F, 0.5F, OverlayTexture.NO_OVERLAY, l, n.x, n.y, n.z);
               *///?}
            }
         });
         s.frame = frame;
         s.back = back;
         s.light = light;
         //? if <26.2 {
         /*s.turn.set(turn);
         *///?}
      } catch (RuntimeException | LinkageError e) {
         this.failed = true;
         OssPhone.LOGGER.error("Phone mesh upload failed; falling back to per-frame geometry", e);
      }
   }
}
