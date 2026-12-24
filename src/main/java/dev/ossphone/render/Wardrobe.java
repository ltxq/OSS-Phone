package dev.ossphone.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ossphone.OssPhone;
import dev.ossphone.cases.Outside;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.LinkedBlockingQueue;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix3f;
import org.joml.Vector3f;

/**
 * The cases of phones seen in others' hands (and in this player's from outside): simple ones, each with all its
 * stickers in one small picture. Only the last few are kept.
 */
final class Wardrobe {
   private static final int MOST = 24;
   private static final double STRAP = 12.0 * 12.0;
   private static final LinkedBlockingQueue<Worn> TO_MAKE = new LinkedBlockingQueue<>();
   private static final Map<String, Worn> WORN = new LinkedHashMap<>(16, 0.75F, true) {
      @Override
      protected boolean removeEldestEntry(Map.Entry<String, Worn> eldest) {
         if (this.size() > MOST && System.nanoTime() - eldest.getValue().usedAt > 1_000_000_000L) {
            eldest.getValue().skin.drop();
            return true;
         }

         return false;
      }
   };
   private static Thread worker;
   private static int number;

   /** One look; how it looks from outside is worked out on a thread of its own. */
   private static final class Worn {
      final String look;
      final CaseRender.Skin skin;
      volatile Outside outside;
      volatile boolean asked;
      long madeAt;
      /** One that is still being drawn must not go. */
      long usedAt = System.nanoTime();

      Worn(String look) {
         this.look = look;
         this.skin = new CaseRender.Skin("case_of_" + number++);
      }
   }

   private Wardrobe() {
   }

   private static Worn get(String look) {
      if (look.isEmpty()) {
         return null;
      }

      Worn w = WORN.get(look);
      if (w == null) {
         w = new Worn(look);
         WORN.put(look, w);
      }

      long now = System.nanoTime();
      w.usedAt = now;
      Outside o = w.outside;
      // Pictures that were still on their way may be here now.
      if (!w.asked && (o == null ? w.madeAt == 0L : o.waiting() && now - w.madeAt > 1_500_000_000L)) {
         w.asked = true;
         w.madeAt = now;
         TO_MAKE.add(w);
         if (worker == null) {
            worker = new Thread(Wardrobe::work, "OSS Phone cases");
            worker.setDaemon(true);
            worker.setPriority(Thread.MIN_PRIORITY);
            worker.start();
         }
      }

      return w;
   }

   private static void work() {
      while (true) {
         try {
            Worn w = TO_MAKE.take();
            try {
               w.outside = Outside.of(w.look);
            } finally {
               w.asked = false;
            }
         } catch (InterruptedException e) {
            return;
         } catch (RuntimeException | LinkageError | OutOfMemoryError e) {
            OssPhone.LOGGER.warn("OSS Phone: could not draw somebody's case", e);
         }
      }
   }

   private static void corner(VertexConsumer vc, PoseStack.Pose entry, float x, float y, float z, float u, float v, int color, int light, float nx, float ny, float nz) {
      vc.addVertex(entry, x, y, z).setColor(color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(entry, nx, ny, nz);
   }

   /**
    * On the phone as it lies in a hand, in its millimetres.
    *
    * @param speed how fast its owner walks: the strap swings
    */
   static void submit(PoseStack pose, SubmitNodeCollector queue, String look, int back, int light, double distance, float speed) {
      Worn worn = get(look);
      Outside o = worn == null ? null : worn.outside;
      if (o == null) {
         return;
      }

      CaseRender.Skin skin = o.stickers() == null ? null : worn.skin;
      if (skin != null) {
         skin.put(o.stickers());
      }

      float[] shell = o.shell();
      int[] colors = o.colors(back);
      if (shell.length > 0) {
         queue.submitCustomGeometry(pose, RenderTypes.entityCutout(ScreenCanvas.WHITE), (entry, vc) -> {
            for (int q = 0; q < colors.length; q++) {
               int at = q * 15;
               for (int k = 0; k < 4; k++) {
                  corner(vc, entry, shell[at + k * 3], shell[at + k * 3 + 1], shell[at + k * 3 + 2], 0.5F, 0.5F, colors[q], light, shell[at + 12], shell[at + 13], shell[at + 14]);
               }
            }
         });
      }

      if (skin != null) {
         float w = Outside.WIDE * 0.5F;
         float h = Outside.HIGH * 0.5F;
         float z = o.backZ() - 0.5F;
         queue.order(1).submitCustomGeometry(pose, RenderTypes.text(skin.id), (entry, vc) -> {
            corner(vc, entry, w, h, z, 0.0F, 0.0F, 0xFFE4E4E4, light, 0.0F, 0.0F, -1.0F);
            corner(vc, entry, w, -h, z, 0.0F, 1.0F, 0xFFE4E4E4, light, 0.0F, 0.0F, -1.0F);
            corner(vc, entry, -w, -h, z, 1.0F, 1.0F, 0xFFE4E4E4, light, 0.0F, 0.0F, -1.0F);
            corner(vc, entry, -w, h, z, 1.0F, 0.0F, 0xFFE4E4E4, light, 0.0F, 0.0F, -1.0F);
         });
      }

      if (o.beads().length > 0 && distance < STRAP) {
         // Down in the world, as the phone sees it; walking, it swings.
         Matrix3f turn = new Matrix3f(pose.last().pose());
         float t = (float)(System.nanoTime() % 1_000_000_000_000L / 1.0E9);
         float sway = Math.min(1.0F, speed) * 0.42F * (float)Math.sin(t * 7.5F) + 0.02F * (float)Math.sin(t * 1.7F);
         Vector3f down = new Vector3f(sway, -1.0F, sway * 0.4F).normalize();
         turn.invert().transform(down).normalize();
         Vector3f side = new Vector3f(1.0F, 0.0F, 0.0F);
         side.sub(new Vector3f(down).mul(side.dot(down)));
         if (side.lengthSquared() < 0.05F) {
            side.set(0.0F, 0.0F, 1.0F).sub(new Vector3f(down).mul(down.z));
         }

         side.normalize();
         Vector3f front = new Vector3f(side).cross(down).normalize();
         queue.submitCustomGeometry(pose, RenderTypes.entityCutout(ScreenCanvas.WHITE), (entry, vc) -> {
            float[] b = o.beads();
            Vector3f c = new Vector3f();
            for (int i = 0; i < b.length; i += 4) {
               c.set(o.holeX(), o.holeY(), 0.0F).fma(b[i], down).fma(b[i + 1], side);
               box(vc, entry, c, side, down, front, b[i + 2], Float.floatToRawIntBits(b[i + 3]), light);
            }
         });
      }
   }

   /** A small block along these three ways. */
   private static void box(VertexConsumer vc, PoseStack.Pose entry, Vector3f c, Vector3f x, Vector3f y, Vector3f z, float r, int color, int light) {
      for (int f = 0; f < 6; f++) {
         float s = f % 2 == 0 ? r : -r;
         Vector3f n = f < 2 ? x : f < 4 ? y : z;
         Vector3f a = f < 2 ? y : f < 4 ? z : x;
         Vector3f b = f < 2 ? z : f < 4 ? x : y;
         for (int k = 0; k < 4; k++) {
            float p = k == 1 || k == 2 ? r : -r;
            float q = (k >= 2) == s > 0.0F ? r : -r;
            corner(vc, entry, c.x + n.x * s + a.x * p + b.x * q, c.y + n.y * s + a.y * p + b.y * q, c.z + n.z * s + a.z * p + b.z * q, 0.5F, 0.5F, color, light, n.x * s / r, n.y * s / r, n.z * s / r);
         }
      }
   }
}
