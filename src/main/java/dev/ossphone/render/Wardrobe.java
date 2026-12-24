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
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * The cases of phones seen in others' hands (and in this player's from outside): simple ones, each with all its
 * stickers in one small picture. Only the last few are kept.
 */
final class Wardrobe {
   private static final int MOST = 24;
   private static final double STRAP = 20.0 * 20.0;
   /** Along the arm, in blocks: just past the fist with its sleeve, and where a strap is worn. */
   private static final float HAND = 0.655F;
   private static final float WRIST = 0.46F;
   /** Beads round a wrist are drawn larger than they are, or nobody would see them. */
   private static final float GROWN = 1.8F;
   private static final int AROUND = 72;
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

   /** On the phone as it lies in a hand, in its millimetres. */
   static void submit(PoseStack pose, SubmitNodeCollector queue, String look, int back, int light) {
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
   }

   /**
    * The strap: round the wrist, or down from the hand. The ring it hangs from lies inside the fist, so it starts where it
    * comes out of it.
    *
    * @param pose the arm, in blocks: the hand is at its end (y)
    * @param phone the phone's millimetres to the arm's blocks
    * @param side 1 for the right arm
    */
   static void strap(PoseStack pose, SubmitNodeCollector queue, String look, Matrix4f phone, float side, boolean slim, int light, double distance, float speed) {
      Worn worn = get(look);
      Outside o = worn == null ? null : worn.outside;
      if (o == null || o.beads().length == 0 || distance > STRAP) {
         return;
      }

      // Down in the world, as the arm sees it; walking, it swings.
      float t = (float)(System.nanoTime() % 1_000_000_000_000L / 1.0E9);
      float sway = Math.min(1.0F, speed) * 0.42F * (float)Math.sin(t * 7.5F) + 0.02F * (float)Math.sin(t * 1.7F);
      Vector3f down = new Vector3f(sway, -1.0F, sway * 0.4F).normalize();
      new Matrix3f(pose.last().pose()).invert().transform(down).normalize();
      float mid = -0.0625F * side;
      float wide = (slim ? 1.75F : 2.25F) / 16.0F;
      float deep = 2.25F / 16.0F;
      Vector3f hole = phone.transformPosition(new Vector3f(o.holeX(), o.holeY(), 0.0F));
      if (Math.abs(hole.x - mid) < wide && Math.abs(hole.z) < deep && hole.y < HAND) {
         hole.y = HAND;
      }

      float mm = phone.getScale(new Vector3f()).x;
      if (o.loop().length > 0) {
         round(pose, queue, o, hole, down, mid, wide, deep, mm, light);
         return;
      }

      Vector3f across = across(down);
      Vector3f front = new Vector3f(across).cross(down).normalize();
      queue.submitCustomGeometry(pose, RenderTypes.entityCutout(ScreenCanvas.WHITE), (entry, vc) -> {
         float[] b = o.beads();
         Vector3f c = new Vector3f();
         for (int i = 0; i < b.length; i += 4) {
            c.set(hole).fma(b[i] * mm, down).fma(b[i + 1] * mm, across);
            box(vc, entry, c, across, down, front, b[i + 2] * mm, Float.floatToRawIntBits(b[i + 3]), light);
         }
      });
   }

   /** Some way across this one. */
   private static Vector3f across(Vector3f d) {
      Vector3f a = new Vector3f(1.0F, 0.0F, 0.0F).fma(-d.x, d);
      if (a.lengthSquared() < 0.05F) {
         a.set(0.0F, 0.0F, 1.0F).fma(-d.z, d);
      }

      return a.normalize();
   }

   private static void round(PoseStack pose, SubmitNodeCollector queue, Outside o, Vector3f hole, Vector3f down, float mid, float wide, float deep, float mm, int light) {
      float[] b = o.loop();
      float thick = 0.0F;
      for (int i = 0; i < b.length; i += 3) {
         thick = Math.max(thick, b[i + 1]);
      }

      // Close to the arm above and loose below it.
      float size = mm * GROWN;
      float ax = wide + thick * size;
      float az = deep + thick * size;
      float slack = 0.05F + 0.06F * Math.max(0.0F, Math.min(1.0F, (o.look().length - 60.0F) / 110.0F));
      Vector3f[] ring = new Vector3f[AROUND + 1];
      float all = 0.0F;
      float out = hole.x < mid ? -1.0F : 1.0F;
      for (int i = 0; i <= AROUND; i++) {
         double a = Math.PI * 2.0 * i / AROUND;
         float x = out * ax * bent(Math.cos(a));
         float z = az * bent(Math.sin(a));
         float low = Math.max(0.0F, (x * down.x + z * down.z) / (float)Math.sqrt(x * x + z * z)) * slack;
         ring[i] = new Vector3f(mid + x + down.x * low, Math.min(HAND - 0.03F, WRIST + down.y * low), z + down.z * low);
         if (i > 0) {
            all += ring[i].distance(ring[i - 1]);
         }
      }

      float beads = 0.0F;
      int n = 0;
      while (beads < all && n < 160) {
         beads += b[n++ % (b.length / 3) * 3] * 2.0F * size;
      }

      int count = n;
      float fit = all / beads;
      Vector3f edge = new Vector3f(mid + out * ax, HAND, Math.max(-deep, Math.min(deep, hole.z)));
      int cord = 0xFF000000 | o.look().cord;
      queue.submitCustomGeometry(pose, RenderTypes.entityCutout(ScreenCanvas.WHITE), (entry, vc) -> {
         line(vc, entry, hole, edge, mm, cord, light);
         line(vc, entry, edge, ring[0], mm, cord, light);
         Vector3f c = new Vector3f();
         Vector3f along = new Vector3f();
         int at = 1;
         float gone = 0.0F;
         float to = 0.0F;
         for (int k = 0; k < count; k++) {
            int i = k % (b.length / 3) * 3;
            float half = b[i] * size * fit;
            to += half;
            float step = ring[at].distance(ring[at - 1]);
            while (at < AROUND && gone + step < to) {
               gone += step;
               at++;
               step = ring[at].distance(ring[at - 1]);
            }

            ring[at].sub(ring[at - 1], along);
            c.set(ring[at - 1]).fma(step < 1.0E-6F ? 0.0F : Math.min(1.0F, (to - gone) / step), along);
            if (along.lengthSquared() < 1.0E-12F) {
               along.set(0.0F, 0.0F, 1.0F);
            }

            along.normalize();
            Vector3f x = across(along);
            box(vc, entry, c, x, along, new Vector3f(x).cross(along).normalize(), b[i + 1] * size, Float.floatToRawIntBits(b[i + 2]), light);
            to += half;
         }
      });
   }

   /** Nearly a square, so that the beads go round the arm's corners and not through them. */
   private static float bent(double c) {
      return (float)(Math.signum(c) * Math.pow(Math.abs(c), 0.25));
   }

   /** A piece of cord. */
   private static void line(VertexConsumer vc, PoseStack.Pose entry, Vector3f a, Vector3f b, float mm, int color, int light) {
      Vector3f d = new Vector3f(b).sub(a);
      float r = 0.9F * mm * GROWN;
      int n = Math.min(60, (int)(d.length() / (r * 2.0F)) + 1);
      if (d.lengthSquared() < 1.0E-10F) {
         return;
      }

      Vector3f y = new Vector3f(d).normalize();
      Vector3f x = across(y);
      Vector3f z = new Vector3f(x).cross(y).normalize();
      for (int i = 0; i <= n; i++) {
         box(vc, entry, new Vector3f(a).fma((float)i / n, d), x, y, z, r, color, light);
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
