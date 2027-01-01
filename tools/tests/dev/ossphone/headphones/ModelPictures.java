package dev.ossphone.headphones;

import dev.ossphone.OssPhone;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.imageio.ImageIO;
import org.joml.Matrix4f;

/**
 * The kinds of headphones as small pictures in their own colors: what one picks from, instead of their names. They are
 * photos of the pieces that are worn in the world ({@link HeadShapes}), laid out as in a shop.
 */
final class ModelPictures {
   private static final float PI = (float)Math.PI;
   static int BIG = 256;
   private static final int MOST = 40;

   private record Key(String kind, int bud, int tip, int cord, int part, boolean plugged) {
   }

   /** Each in three sizes, the biggest first. */
   private static final Map<Key, BufferedImage[]> MADE = new LinkedHashMap<>(16, 0.75F, true) {
      @Override
      protected boolean removeEldestEntry(Map.Entry<Key, BufferedImage[]> eldest) {
         return this.size() > MOST;
      }
   };
   private static int[] mark;

   private ModelPictures() {
   }

   /** Around cx, cy, {@code size} high. bud, tip, cord and part are the colors as {@link HeadLook} names them. */
   static void draw(Graphics2D g, String kind, float cx, float cy, float size, int bud, int tip, int cord, int part, boolean plugged) {
      if (kind.equals(HeadLook.NONE)) {
         none(g, cx, cy, size);
         return;
      }

      BufferedImage[] made = get(new Key(kind, bud & 0xFFFFFF, tip & 0xFFFFFF, cord & 0xFFFFFF, part & 0xFFFFFF, plugged || kind.equals(HeadLook.OVER)));
      AffineTransform t = g.getTransform();
      double dots = size * Math.hypot(t.getScaleX(), t.getShearY());
      BufferedImage b = made[0];
      for (BufferedImage m : made) {
         b = m.getWidth() >= dots ? m : b;
      }

      Object was = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      AffineTransform at = AffineTransform.getTranslateInstance(cx - size * 0.5F, cy - size * 0.5F);
      at.scale(size / b.getWidth(), size / b.getHeight());
      g.drawImage(b, at, null);
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, was == null ? RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR : was);
   }

   private static void none(Graphics2D g, float cx, float cy, float size) {
      float r = size * 0.27F;
      float d = r * 0.7F;
      g.setColor(new Color(235, 236, 245, 130));
      g.setStroke(new BasicStroke(size * 0.05F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.draw(new Ellipse2D.Float(cx - r, cy - r, r * 2.0F, r * 2.0F));
      g.draw(new Line2D.Float(cx - d, cy + d, cx + d, cy - d));
   }

   private static synchronized BufferedImage[] get(Key k) {
      BufferedImage[] made = MADE.get(k);
      if (made == null) {
         BufferedImage big = (switch (k.kind) {
            case HeadLook.IN -> in(k);
            case HeadLook.CLIP -> clip(k);
            default -> over(k);
         }).shoot(BIG);
         made = new BufferedImage[]{big};
         MADE.put(k, made);
      }

      return made;
   }

   static synchronized int[] mark() {
      if (mark == null) {
         mark = new int[128 * 128];
         try (InputStream in = ModelPictures.class.getResourceAsStream("/assets/ossphone/headphone_mark.png")) {
            BufferedImage i = ImageIO.read(in);
            i.getRGB(0, 0, 128, 128, mark, 0, 128);
         } catch (Exception e) {
            // Then there is none on them.
            OssPhone.LOGGER.warn("OSS Phone: the mark of the headphones can't be read: {}", e.toString());
         }
      }

      return mark;
   }

   // ------------------------------------------------------------ in the ear

   private static Studio in(Key k) {
      Studio to = new Studio(new Matrix4f().rotateX(0.12F), null);
      HeadShapes g = HeadShapes.get(0);
      for (int q = -1; q <= 1; q += 2) {
         // Both look at us a little with their tips; x is away from the head.
         Matrix4f m = new Matrix4f().translate(q * 1.5F, 1.3F, 0.0F);
         if (q < 0) {
            m.rotateY(PI);
         }

         m.rotateY(q * 0.62F).rotateZ(-0.2F).scale(2.15F);
         to.put(g.tip, m, k.tip == k.bud ? 0xD9DCE2 : k.tip, Studio.SOFT);
         Matrix4f o = new Matrix4f(m).scale(1.0F, 1.0F, 1.08F);
         to.put(g.shell, o, k.bud, Studio.GLOSS);
         to.put(g.cap, o, k.tip, Studio.GLOSS);
         Matrix4f d = new Matrix4f(m).translate(0.32F, -0.32F, 0.0F).rotateZ(-PI / 2.0F);
         to.put(g.stem, d, k.bud, Studio.GLOSS);
         if (k.plugged) {
            to.put(g.end, new Matrix4f(d).translate(0.78F, 0.0F, 0.0F), k.cord, Studio.SOFT);
            org.joml.Vector3f p = d.transformPosition(new org.joml.Vector3f(1.06F, 0.0F, 0.0F));
            org.joml.Vector3f e = d.transformDirection(new org.joml.Vector3f(1.0F, 0.0F, 0.0F)).normalize();
            to.cord(new float[][]{{p.x, p.y, p.z}, {p.x + e.x * 0.35F, p.y + e.y * 0.35F, p.z}, {q * 0.5F, -2.75F, 0.0F}, {q * 0.06F, -3.3F, 0.0F}}, 0.1F, 0.1F, k.cord, Studio.SOFT);
         } else {
            to.put(g.key, new Matrix4f(d).translate(0.78F, 0.0F, 0.0F).scale(0.08F, 0.2F, 0.2F), k.tip, Studio.GLOSS);
         }
      }

      if (k.plugged) {
         plug(to, g, k, -3.35F, 0.1F, 1.9F, Studio.GLOSS);
      }

      return to;
   }

   /** From where both cords meet, down to the metal end. */
   private static void plug(Studio to, HeadShapes g, Key k, float y, float thick, float size, int kind) {
      to.put(g.pill, new Matrix4f().translate(0.0F, y, 0.0F).rotateZ(PI / 2.0F).scale(0.62F, 0.36F, 0.36F), k.part, kind);
      to.cord(new float[][]{{0.0F, y - 0.1F, 0.0F}, {0.0F, y - 0.45F, 0.0F}, {0.0F, y - 0.8F, 0.0F}}, thick, thick, k.cord, Studio.SOFT);
      // Its metal end points down.
      Matrix4f m = new Matrix4f().translate(0.0F, y - 0.75F - 0.68F * size * 0.72F, 0.0F).rotateX(PI / 2.0F).scale(size, size, size * 0.72F);
      to.put(g.tongue, m, 0xCFD5DC, Studio.METAL);
      to.put(g.plug, m, k.part, kind);
   }

   // ------------------------------------------------------------ hooked over it

   private static Studio clip(Key k) {
      Studio to = new Studio(new Matrix4f().rotateX(0.1F), mark());
      HeadShapes g = HeadShapes.get(0);
      for (int q = -1; q <= 1; q += 2) {
         Matrix4f m = new Matrix4f().translate(q * 2.0F, 0.0F, 0.0F);
         if (q < 0) {
            m.rotateY(PI);
         }

         // Their lids are turned to us.
         m.rotateY(q * -1.0F);
         Matrix4f h = new Matrix4f(m).scale(1.0F, 1.0F, q);
         to.put(g.foam, m, 0x17181B, Studio.SOFT);
         to.put(g.milled, m, k.tip, Studio.GLOSS);
         to.lid(g.face, h, k.bud, q);
         to.put(g.edge, h, k.bud, Studio.METAL);
         for (double s : HeadShapes.SCREWS) {
            double a = Math.toRadians(s);
            Matrix4f w = new Matrix4f(h).translate(HeadShapes.FACE, 1.27F * (float)Math.sin(a), 1.27F * (float)Math.cos(a));
            to.put(g.sink, w, 0x5D6169, Studio.METAL);
            to.put(g.screw, w, k.part, Studio.METAL);
         }

         to.put(g.bracket, new Matrix4f(h).rotateX((float)Math.toRadians(-20.0)).translate(0.66F, 0.0F, 1.3F), k.part, Studio.METAL);
         Matrix4f b = new Matrix4f(h).translate(0.62F, 0.83F, 1.78F).rotateX((float)Math.toRadians(-18.0)).rotateZ(PI / 2.0F);
         to.put(g.barrel, b, k.part, Studio.METAL);
         to.put(g.boss, new Matrix4f(h).translate(0.82F, 0.6F, 1.86F), k.part, Studio.METAL);
         float[][] rings = {{0.86F, 0.25F, 0.2F}, {1.0F, 0.31F, 0.24F}, {1.14F, 0.27F, 0.2F}};
         for (float[] r : rings) {
            to.put(g.pill, new Matrix4f(b).translate(r[0], 0.0F, 0.0F).scale(r[2], r[1], r[1]), k.tip, Studio.GLOSS);
         }

         to.put(g.arm, h, k.tip, Studio.GLOSS);
         to.put(g.wire, h, k.tip, Studio.GLOSS);
         to.put(g.paddle, h, k.tip, Studio.SOFT);
         if (k.plugged) {
            Matrix4f d = new Matrix4f(h).translate(0.5F, -1.2F, 0.72F).rotateX(-0.07F).rotateZ(-PI / 2.0F);
            to.put(g.stem, new Matrix4f(d).scale(0.75F, 1.5F, 1.5F), k.tip, Studio.SOFT);
            to.put(g.end, new Matrix4f(d).translate(0.56F, 0.0F, 0.0F).scale(1.1F, 1.7F, 1.7F), k.tip, Studio.SOFT);
            org.joml.Vector3f p = d.transformPosition(new org.joml.Vector3f(0.85F, 0.0F, 0.0F));
            to.cord(new float[][]{{p.x, p.y, p.z}, {p.x, p.y - 0.4F, p.z}, {q * 0.55F, -3.2F, 0.2F}, {q * 0.06F, -3.6F, 0.0F}}, 0.11F, 0.11F, k.cord, Studio.SOFT);
         }
      }

      if (k.plugged) {
         plug(to, g, k, -3.65F, 0.11F, 2.1F, Studio.METAL);
      }

      return to;
   }

   // ------------------------------------------------------------ over the head

   private static Studio over(Key k) {
      return wireless(k.bud, (k.bud >> 1) & 0x7F7F7F, k.tip, k.part);
   }

   static Studio wireless(int bud, int groove, int tip, int part) {
      // From the front, a little from the side and above.
      Studio to = new Studio(new Matrix4f().rotateX(0.2F).rotateY(0.55F), mark());
      HeadShapes g = HeadShapes.get(0);
      float half = 3.1F;
      int rows = 72;
      double[][] line = new double[rows + 1][];
      double[] high = new double[rows + 1];
      double[] across = new double[rows + 1];
      double[] padHigh = new double[rows + 1];
      double[] padAcross = new double[rows + 1];
      double[][] under = new double[rows + 1][];
      for (int i = 0; i <= rows; i++) {
         double v = (double)i / rows;
         double a = Math.max(0.0, Math.min(1.0, (v - 0.14) / 0.72)) * Math.PI;
         double far = Math.pow(Math.pow(Math.abs(Math.cos(a)), 2.5) + Math.pow(Math.sin(a), 2.5), -0.4);
         // Straight legs, and one arch over them.
         double x = Math.cos(a) * far * (half + HeadShapes.ARM);
         double y = 2.5 * Math.min(1.0, Math.min(v, 1.0 - v) / 0.14) + Math.sin(a) * far * 3.5;
         double end = Math.min(v, 1.0 - v);
         line[i] = new double[]{x, y, 0.0};
         high[i] = 0.17;
         across[i] = HeadShapes.mix(0.36, 0.86, HeadShapes.smooth(0.08, 0.36, end));
         double soft = HeadShapes.smooth(0.2, 0.3, end);
         padHigh[i] = 0.01 + 0.22 * soft;
         padAcross[i] = 0.01 + 0.76 * soft;
         double in = 0.12 + 0.2 * soft;
         under[i] = new double[]{x - Math.cos(a) * in, y - Math.sin(a) * in, 0.0};
      }

      double[] side = {0.0, 0.0, 1.0};
      to.put(Studio.sweep(line, side, high, across, 0.7, 20), new Matrix4f(), part, Studio.GLOSS);
      to.put(Studio.sweep(under, side, padHigh, padAcross, 0.8, 20), new Matrix4f(), tip, Studio.SOFT);
      for (int q = -1; q <= 1; q += 2) {
         Matrix4f m = new Matrix4f().translate(q * half, -0.5F, 0.0F);
         if (q < 0) {
            m.rotateY(PI);
         }

         m.scale(1.16F);
         Matrix4f o = new Matrix4f(m).scale(1.0F, HeadShapes.RY, HeadShapes.RZ);
         to.put(g.cushion, o, tip, Studio.SOFT);
         // The cloth inside, over the speaker.
         to.put(g.sink, new Matrix4f(o).translate(0.12F, 0.0F, 0.0F).scale(1.0F, 4.6F, 4.6F), 0x303030, Studio.SOFT);
         to.put(g.cup, o, bud, Studio.GLOSS);
         to.put(g.groove, o, groove, Studio.SOFT);
         to.put(g.lid, o, bud, Studio.GLOSS);
         to.decal(m, HeadShapes.DEEP + 0.02F, 0.85F);
      }

      return to;
   }
}
