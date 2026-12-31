package dev.ossphone.os;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What the phone draws in every picture while something moves, made once in the size it is needed in: the wallpaper, and names
 * with their shadow. Having Java make a picture larger or smaller each time took longer than all the rest together.
 */
final class Smooth {
   private Smooth() {
   }

   // ------------------------------------------------------------ the wallpaper

   private record Sized(BufferedImage of, Color tint, BufferedImage image) {
   }

   /** The home and the lock screen's, each sharp and blurred, and one or two behind a page of its own. */
   private static final int MOST_WALLS = 5;
   private static final List<Sized> WALLS = new ArrayList<>();

   /** A picture over the whole phone. It must have no holes. */
   static void cover(Graphics2D g, BufferedImage image) {
      cover(g, image, null);
   }

   /** @param tint a color over it, or null */
   static void cover(Graphics2D g, BufferedImage image, Color tint) {
      AffineTransform t = g.getTransform();
      double k = t.getScaleX();
      if (t.getShearX() != 0.0 || t.getShearY() != 0.0 || k <= 0.0 || k != t.getScaleY() || k < 0.5) {
         g.drawImage(image, 0, 0, PhoneOS.W, PhoneOS.H, null);
         if (tint != null) {
            g.setColor(tint);
            g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
         }

         return;
      }

      g.setTransform(AffineTransform.getTranslateInstance(Math.round(t.getTranslateX()), Math.round(t.getTranslateY())));
      g.drawImage(sized(image, tint, (int)Math.ceil(PhoneOS.W * k), (int)Math.ceil(PhoneOS.H * k)), 0, 0, null);
      g.setTransform(t);
   }

   private static synchronized BufferedImage sized(BufferedImage of, Color tint, int w, int h) {
      for (int i = 0; i < WALLS.size(); i++) {
         Sized s = WALLS.get(i);
         if (s.of == of && java.util.Objects.equals(s.tint, tint) && s.image.getWidth() == w && s.image.getHeight() == h) {
            if (i > 0) {
               WALLS.add(0, WALLS.remove(i));
            }

            return s.image;
         }
      }

      BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = image.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      g.drawImage(of, 0, 0, w, h, null);
      if (tint != null) {
         g.setColor(tint);
         g.fillRect(0, 0, w, h);
      }

      g.dispose();
      WALLS.removeIf(s -> s.of == of && java.util.Objects.equals(s.tint, tint));
      WALLS.add(0, new Sized(of, tint, image));
      while (WALLS.size() > MOST_WALLS) {
         WALLS.remove(WALLS.size() - 1);
      }

      return image;
   }

   // ------------------------------------------------------------ names with a shadow

   private record Name(String text, Font font, double k) {
   }

   private static final int MOST_NAMES = 160;
   private static final Map<Name, BufferedImage> NAMES = new LinkedHashMap<>(64, 0.75F, true) {
      @Override
      protected boolean removeEldestEntry(Map.Entry<Name, BufferedImage> eldest) {
         return this.size() > MOST_NAMES;
      }
   };
   private static int lettersOf;

   private record Fit(String text, Font font, float most) {
   }

   private static final Map<Fit, String> FITS = new java.util.HashMap<>();

   /** What {@link Ui#fit} makes of a name. */
   static synchronized String fit(Graphics2D g, Font f, String s, float most) {
      Fit key = new Fit(Lang.t(s), f, most);
      String had = FITS.get(key);
      if (had == null) {
         had = Ui.fit(g, f, s, most);
         if (FITS.size() > 500) {
            FITS.clear();
         }

         FITS.put(key, had);
      }

      return had;
   }

   /** Names are drawn anew once the letters or emojis there are have changed. */
   static synchronized void letters(int revision) {
      if (revision != lettersOf) {
         lettersOf = revision;
         NAMES.clear();
         FITS.clear();
      }
   }

   static void name(Graphics2D g, Font f, String s, float cx, float y) {
      AffineTransform t = g.getTransform();
      double k = Math.hypot(t.getScaleX(), t.getShearY());
      boolean straight = t.getShearX() == 0.0 && t.getShearY() == 0.0 && t.getScaleX() > 0.0 && t.getScaleX() == t.getScaleY();
      if (!straight && Math.abs(t.getDeterminant() - k * k) > 0.001) {
         written(g, f, s, cx, y);
         return;
      }

      // Turned by a finger's shake the scale is the same but for the last digits.
      k = Math.round(k * 1000.0) / 1000.0;
      float size = f.getSize2D();
      BufferedImage image;
      synchronized (Smooth.class) {
         Name key = new Name(Lang.t(s), f, k);
         image = NAMES.get(key);
         if (image == null) {
            float wide = Math.max(Ui.wide(g, f, s), Ui.wide(g, f, key.text)) + size;
            image = new BufferedImage(Math.max(1, (int)Math.ceil(wide * k)), Math.max(1, (int)Math.ceil(size * 3.0F * k)), BufferedImage.TYPE_INT_ARGB_PRE);
            Graphics2D to = image.createGraphics();
            to.setRenderingHints(g.getRenderingHints());
            to.scale(k, k);
            // In the middle of the phone: there a name has all the room that there is.
            to.translate(image.getWidth() * 0.5 / k - PhoneOS.W * 0.5, 0.0);
            written(to, f, s, PhoneOS.W * 0.5F, size * 2.0F);
            to.dispose();
            NAMES.put(key, image);
         }
      }

      double left = cx - image.getWidth() * 0.5 / k;
      double top = y - size * 2.0;
      if (straight) {
         g.setTransform(AffineTransform.getTranslateInstance(Math.round(t.getTranslateX() + left * k), Math.round(t.getTranslateY() + top * k)));
         g.drawImage(image, 0, 0, null);
         g.setTransform(t);
      } else {
         g.drawImage(image, new AffineTransform(1.0 / k, 0.0, 0.0, 1.0 / k, left, top), null);
      }
   }

   private static void written(Graphics2D g, Font f, String s, float cx, float y) {
      Ui.center(g, f, new Color(0, 0, 0, 46), s, cx, y + 2.2F);
      Ui.center(g, f, new Color(0, 0, 0, 40), s, cx - 1.0F, y + 1.4F);
      Ui.center(g, f, new Color(0, 0, 0, 40), s, cx + 1.0F, y + 1.4F);
      Ui.center(g, f, new Color(0, 0, 0, 70), s, cx, y + 1.0F);
      Ui.center(g, f, Color.WHITE, s, cx, y);
   }

   // ------------------------------------------------------------ windows that grow and shrink

   private static BufferedImage room;
   private static int[] above = new int[0];
   private static int[] below = new int[0];
   private static int[] from = new int[0];
   private static int[] part = new int[0];

   /**
    * An app's picture without holes, smaller or larger, in the clip of {@code g}: the same as Java's own way, in a fraction of the
    * time. False if it can not be done here.
    */
   static synchronized boolean window(Graphics2D g, BufferedImage image, float x, float y, float w, float h) {
      AffineTransform t = g.getTransform();
      double k = t.getScaleX();
      if (t.getShearX() != 0.0 || t.getShearY() != 0.0 || k <= 0.0 || k != t.getScaleY() || image.getType() != BufferedImage.TYPE_INT_ARGB_PRE) {
         return false;
      }

      int left = (int)Math.round(t.getTranslateX() + x * k);
      int top = (int)Math.round(t.getTranslateY() + y * k);
      int dw = (int)Math.round(w * k);
      int dh = (int)Math.round(h * k);
      g.setTransform(new AffineTransform());
      java.awt.Rectangle clip = g.getClipBounds();
      java.awt.Rectangle seen = new java.awt.Rectangle(left, top, dw, dh);
      seen = seen.intersection(new java.awt.Rectangle(0, 0, (int)Math.ceil(PhoneOS.H * k), (int)Math.ceil(PhoneOS.H * k)));
      seen = clip == null ? seen : seen.intersection(clip);
      if (!seen.isEmpty()) {
         if (room == null || room.getWidth() < seen.width || room.getHeight() < seen.height) {
            room = new BufferedImage(Math.max(seen.width, image.getWidth()), Math.max(seen.height, image.getHeight()), BufferedImage.TYPE_INT_RGB);
         }

         scale(pixels(image), image.getWidth(), image.getHeight(), pixels(room), room.getWidth(), seen.x - left, seen.y - top, seen.width, seen.height, dw, dh);
         g.drawImage(room, seen.x, seen.y, seen.x + seen.width, seen.y + seen.height, 0, 0, seen.width, seen.height, null);
      }

      g.setTransform(t);
      return true;
   }

   private static int[] pixels(BufferedImage b) {
      return ((DataBufferInt)b.getRaster().getDataBuffer()).getData();
   }

   /** The part of the scaled picture (dw x dh) that begins at (x, y), w x h large. */
   private static void scale(int[] src, int sw, int sh, int[] to, int stride, int x, int y, int w, int h, int dw, int dh) {
      if (above.length < w) {
         above = new int[w];
         below = new int[w];
         from = new int[w];
         part = new int[w];
      }

      for (int i = 0; i < w; i++) {
         double at = Math.max(0.0, Math.min(sw - 1.0, (x + i + 0.5) * sw / dw - 0.5));
         from[i] = Math.min(sw - 2, (int)at);
         part[i] = (int)((at - from[i]) * 256.0);
      }

      int has = -5;
      for (int j = 0; j < h; j++) {
         double at = Math.max(0.0, Math.min(sh - 1.0, (y + j + 0.5) * sh / dh - 0.5));
         int row = Math.min(sh - 2, (int)at);
         int p = (int)((at - row) * 256.0);
         if (row != has) {
            if (row == has + 1) {
               int[] keep = above;
               above = below;
               below = keep;
            } else {
               across(src, row * sw, above, w);
            }

            across(src, (row + 1) * sw, below, w);
            has = row;
         }

         mix(above, below, p, to, j * stride, w);
      }
   }

   private static void across(int[] src, int row, int[] to, int w) {
      int[] f = from;
      int[] p = part;
      for (int i = 0; i < w; i++) {
         int a = src[row + f[i]];
         int b = src[row + f[i] + 1];
         int q = p[i];
         int rb = (a & 0xFF00FF) * (256 - q) + (b & 0xFF00FF) * q >>> 8 & 0xFF00FF;
         int gr = (a & 0xFF00) * (256 - q) + (b & 0xFF00) * q >>> 8 & 0xFF00;
         to[i] = rb | gr;
      }
   }

   private static void mix(int[] a, int[] b, int q, int[] to, int at, int w) {
      if (q == 0) {
         System.arraycopy(a, 0, to, at, w);
         return;
      }

      int r = 256 - q;
      for (int i = 0; i < w; i++) {
         int m = a[i];
         int n = b[i];
         to[at + i] = (m & 0xFF00FF) * r + (n & 0xFF00FF) * q >>> 8 & 0xFF00FF | (m & 0xFF00) * r + (n & 0xFF00) * q >>> 8 & 0xFF00;
      }
   }

   /** The phone is away for a while. */
   static synchronized void rest() {
      WALLS.clear();
      NAMES.clear();
      room = null;
   }
}
