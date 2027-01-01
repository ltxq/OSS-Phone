package dev.ossphone.os.apps;

import java.awt.AlphaComposite;
import java.awt.Composite;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/** What NiaMania draws again and again while a song is played, painted once and then only copied: hundreds of notes cost little that way. */
final class BeatStamps {
   private static final int MOST = 700;

   /** {@code image} is null if there was nothing to see. */
   private record Stamp(BufferedImage image, int x, int y) {
   }

   private final Map<Object, Stamp> all = new HashMap<>();
   private double scale;

   void clear() {
      this.all.clear();
   }

   /**
    * @param key   everything the picture depends on
    * @param x     where its own zero is
    * @param left  how far it may reach from there, like the three after it
    * @param paint draws it around zero
    */
   void put(Graphics2D g, Object key, float x, float y, float left, float up, float right, float down, float alpha, Consumer<Graphics2D> paint) {
      AffineTransform at = g.getTransform();
      if (at.getShearX() != 0.0 || at.getShearY() != 0.0 || at.getScaleX() != at.getScaleY() || at.getScaleX() <= 0.0) {
         // Turned: seldom, and not for long.
         Composite was = g.getComposite();
         if (alpha < 1.0F) {
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
         }

         g.translate(x, y);
         paint.accept(g);
         g.setTransform(at);
         g.setComposite(was);
         return;
      }

      double k = at.getScaleX();
      if (k != this.scale || this.all.size() > MOST) {
         this.all.clear();
         this.scale = k;
      }

      Stamp s = this.all.get(key);
      if (s == null) {
         s = make(g, k, left, up, right, down, paint);
         this.all.put(key, s);
      }

      if (s.image == null) {
         return;
      }

      g.setTransform(new AffineTransform());
      int dx = (int)Math.round(at.getTranslateX() + x * k) + s.x;
      int dy = (int)Math.round(at.getTranslateY() + y * k) + s.y;
      if (alpha < 1.0F) {
         Composite was = g.getComposite();
         g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0.0F, alpha)));
         g.drawImage(s.image, dx, dy, null);
         g.setComposite(was);
      } else {
         g.drawImage(s.image, dx, dy, null);
      }

      g.setTransform(at);
   }

   private static Stamp make(Graphics2D like, double k, float left, float up, float right, float down, Consumer<Graphics2D> paint) {
      int x = (int)Math.floor(-left * k);
      int y = (int)Math.floor(-up * k);
      int w = Math.max(1, (int)Math.ceil(right * k) - x);
      int h = Math.max(1, (int)Math.ceil(down * k) - y);
      BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE);
      Graphics2D g = img.createGraphics();
      g.setRenderingHints(like.getRenderingHints());
      g.translate(-x, -y);
      g.scale(k, k);
      paint.accept(g);
      g.dispose();
      // Without its empty edges: they would be gone through each time.
      int[] dots = ((DataBufferInt)img.getRaster().getDataBuffer()).getData();
      int x0 = w;
      int x1 = -1;
      int y0 = -1;
      int y1 = -1;
      for (int i = 0; i < dots.length; i++) {
         if (dots[i] != 0) {
            x0 = Math.min(x0, i % w);
            x1 = Math.max(x1, i % w);
            y0 = y0 < 0 ? i / w : y0;
            y1 = i / w;
         }
      }

      if (x1 < 0) {
         return new Stamp(null, 0, 0);
      }

      BufferedImage cut = new BufferedImage(x1 - x0 + 1, y1 - y0 + 1, BufferedImage.TYPE_INT_ARGB_PRE);
      Graphics2D c = cut.createGraphics();
      c.drawImage(img, -x0, -y0, null);
      c.dispose();
      return new Stamp(cut, x + x0, y + y0);
   }
}
