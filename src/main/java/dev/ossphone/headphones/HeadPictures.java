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
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.imageio.ImageIO;

/**
 * The kinds of headphones as small pictures in their own colors: what one picks from, instead of their names. The
 * files hold no colors but which part each point belongs to and how light it is; tools/art/headphones.py makes them.
 * The cord is not in them: {@link HeadCord} lays it.
 */
final class HeadPictures {
   private static final int SIZE = 256;
   private static final int MOST = 40;
   private static final float[] LINEAR = new float[256];
   private static final int[] SCREEN = new int[1025];

   static {
      for (int i = 0; i < 256; i++) {
         LINEAR[i] = (float)Math.pow(i / 255.0, 2.2);
      }

      for (int i = 0; i <= 1024; i++) {
         SCREEN[i] = (int)Math.round(Math.pow(i / 1024.0, 1.0 / 2.2) * 255.0);
      }
   }

   private record Key(String kind, int bud, int tip, int cord, int part, boolean plugged, boolean mark) {
   }

   /** Each in three sizes, the biggest first. */
   private static final Map<Key, BufferedImage[]> MADE = new LinkedHashMap<>(16, 0.75F, true) {
      @Override
      protected boolean removeEldestEntry(Map.Entry<Key, BufferedImage[]> eldest) {
         return this.size() > MOST;
      }
   };
   private static final Map<String, int[]> FILES = new HashMap<>();

   private HeadPictures() {
   }

   /** Around cx, cy, {@code size} high. bud, tip, cord and part are the colors as {@link HeadLook} names them. */
   static void draw(Graphics2D g, String kind, float cx, float cy, float size, int bud, int tip, int cord, int part, boolean plugged, boolean mark) {
      if (kind.equals(HeadLook.NONE)) {
         none(g, cx, cy, size);
         return;
      }

      boolean over = kind.equals(HeadLook.OVER);
      BufferedImage[] made = get(new Key(kind, bud & 0xFFFFFF, tip & 0xFFFFFF, over ? 0 : cord & 0xFFFFFF, part & 0xFFFFFF, over || plugged, mark));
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
      return MADE.computeIfAbsent(k, n -> {
         BufferedImage big = paint(n, FILES.computeIfAbsent(n.kind, HeadPictures::read));
         BufferedImage half = half(big);
         return new BufferedImage[]{big, half, half(half)};
      });
   }

   /** Empty if it can't be read: then there is no picture, and the name under it has to do. */
   private static int[] read(String kind) {
      try (InputStream in = HeadPictures.class.getResourceAsStream("/assets/ossphone/headphones/" + kind + ".png")) {
         return ImageIO.read(in).getRGB(0, 0, SIZE * 2, SIZE, null, 0, SIZE * 2);
      } catch (Exception e) {
         OssPhone.LOGGER.warn("OSS Phone: the picture of the headphones \"{}\" can't be read: {}", kind, e.toString());
         return new int[0];
      }
   }

   /** One color of a point of {@code v} with so much light and shine on it, never quite black. */
   static int lit(int v, float light, float shine) {
      return SCREEN[Math.round(Math.min(1.0F, (LINEAR[v] + 0.022F) * light + shine) * 1024.0F)];
   }

   private static float light(int color) {
      return 0.21F * LINEAR[color >> 16 & 255] + 0.72F * LINEAR[color >> 8 & 255] + 0.07F * LINEAR[color & 255];
   }

   private static BufferedImage paint(Key k, int[] file) {
      int[] out = new int[SIZE * SIZE];
      int x0 = SIZE;
      int y0 = SIZE;
      int x1 = -1;
      int y1 = -1;
      // In the last plane: the sleeves that go with the cord; where there are none, the engraved mark.
      boolean in = k.kind.equals(HeadLook.IN);
      float ink = light(k.bud) < 0.17F ? 0.62F : 0.07F;
      for (int i = 0; i < out.length && file.length > 0; i++) {
         int x = i % SIZE;
         int y = i / SIZE;
         int a = file[y * SIZE * 2 + x];
         int b = file[y * SIZE * 2 + SIZE + x];
         float there = (a >>> 24) / 255.0F * (k.plugged || !in ? 1.0F : 1.0F - (b & 255) / 255.0F);
         if (there < 0.01F) {
            continue;
         }

         float body = LINEAR[a >> 16 & 255] * 1.15F;
         float tip = LINEAR[a >> 8 & 255] * 1.15F;
         float cord = LINEAR[a & 255] * 1.15F;
         float part = LINEAR[b >> 16 & 255] * 1.15F;
         float shine = LINEAR[b >> 8 & 255];
         // Black ones must stand out from a dark page.
         float least = (body + tip + cord + part) * 0.022F;
         int c = Math.round(there * 255.0F) << 24;
         float cut = k.mark && !in ? (b & 255) / 255.0F * 0.85F : 0.0F;
         for (int s = 0; s < 24; s += 8) {
            float v = body * LINEAR[k.bud >> s & 255] + tip * LINEAR[k.tip >> s & 255] + cord * LINEAR[k.cord >> s & 255] + part * LINEAR[k.part >> s & 255] + shine * 0.8F + least;
            v += (ink * (body + tip + cord + part) - v) * cut;
            c |= SCREEN[Math.round(Math.min(1.0F, v) * 1024.0F)] << s;
         }

         out[i] = c;
         x0 = Math.min(x0, x);
         y0 = Math.min(y0, y);
         x1 = Math.max(x1, x);
         y1 = Math.max(y1, y);
      }

      BufferedImage all = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB_PRE);
      all.setRGB(0, 0, SIZE, SIZE, out, 0, SIZE);
      if (k.kind.equals(HeadLook.OVER) || x1 < x0) {
         return all;
      }

      if (k.plugged) {
         BufferedImage with = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB_PRE);
         Graphics2D g = with.createGraphics();
         HeadCord.draw(g, SIZE, in ? 0.305F : 0.293F, in ? 0.697F : 0.714F, in ? 0.505F : 0.535F, k.cord, k.part);
         g.drawImage(all, 0, 0, null);
         g.dispose();
         return with;
      }

      // Without the cord what is left gets its room.
      BufferedImage near = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB_PRE);
      Graphics2D g = near.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
      double scale = (SIZE - 4.0) / Math.max(x1 - x0 + 1, y1 - y0 + 1);
      g.translate(SIZE * 0.5, SIZE * 0.5);
      g.scale(scale, scale);
      g.translate(-(x0 + x1 + 1) * 0.5, -(y0 + y1 + 1) * 0.5);
      g.drawImage(all, 0, 0, null);
      g.dispose();
      return near;
   }

   /** Half as big, each point the mean of four. */
   private static BufferedImage half(BufferedImage of) {
      int w = of.getWidth() / 2;
      BufferedImage out = new BufferedImage(w, w, BufferedImage.TYPE_INT_ARGB_PRE);
      Graphics2D g = out.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      g.drawImage(of, 0, 0, w, w, null);
      g.dispose();
      return out;
   }
}
