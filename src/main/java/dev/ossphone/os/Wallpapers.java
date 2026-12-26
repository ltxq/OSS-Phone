package dev.ossphone.os;

import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;

/** Home screen wallpapers, painted in code: soft color fields split by sweeping curves. */
public final class Wallpapers {
   public static final String[] NAMES = new String[]{"Coral Tide", "Dusk", "Graphite"};

   private Wallpapers() {
   }

   public static BufferedImage make(int index, int w, int h) {
      BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = img.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
      switch (index) {
         case 1 -> dusk(g, w, h);
         case 2 -> graphite(g, w, h);
         default -> coral(g, w, h);
      }

      g.dispose();
      return img;
   }

   /** Warm peach and pink above, deep teal below, a pale band along the curve between them. */
   private static void coral(Graphics2D g, int w, int h) {
      g.setPaint(new GradientPaint(0.0F, 0.0F, new Color(255, 214, 170), w * 0.3F, h * 0.5F, new Color(246, 150, 150)));
      g.fillRect(0, 0, w, h);
      glow(g, w * 0.85F, h * 0.05F, w * 0.7F, new Color(255, 236, 170, 170));
      // Pale band.
      Path2D.Float band = sweep(w, h, 0.0F);
      g.setPaint(new GradientPaint(w, 0.0F, new Color(255, 240, 225), 0.0F, h, new Color(255, 225, 220)));
      g.fill(band);
      // Teal sheet.
      Path2D.Float sheet = sweep(w, h, 34.0F);
      g.setPaint(new GradientPaint(w * 0.9F, h * 0.2F, new Color(120, 190, 205), w * 0.2F, h, new Color(10, 52, 88)));
      g.fill(sheet);
      // A second fold inside the teal.
      Path2D.Float fold = new Path2D.Float();
      fold.moveTo(w, h * 0.42F);
      fold.curveTo(w * 0.55F, h * 0.55F, w * 0.45F, h * 0.8F, w * 0.1F, h);
      fold.lineTo(w, h);
      fold.closePath();
      g.setPaint(new GradientPaint(w, h * 0.45F, new Color(40, 120, 150, 200), w * 0.4F, h, new Color(6, 40, 72, 230)));
      g.fill(fold);
      glow(g, w * 0.95F, h * 0.36F, w * 0.5F, new Color(170, 225, 235, 90));
   }

   private static Path2D.Float sweep(int w, int h, float shift) {
      Path2D.Float p = new Path2D.Float();
      p.moveTo(w, h * 0.13F + shift);
      p.curveTo(w * 0.62F + shift, h * 0.3F, w * 0.48F + shift, h * 0.52F, -10.0F, h * 0.86F + shift);
      p.lineTo(-10.0F, h + 10.0F);
      p.lineTo(w + 10.0F, h + 10.0F);
      p.closePath();
      return p;
   }

   private static void dusk(Graphics2D g, int w, int h) {
      g.setPaint(new GradientPaint(0.0F, 0.0F, new Color(30, 40, 110), 0.0F, h, new Color(130, 50, 110)));
      g.fillRect(0, 0, w, h);
      glow(g, w * 0.15F, h * 0.2F, w * 0.9F, new Color(80, 130, 255, 150));
      glow(g, w * 0.9F, h * 0.55F, w * 0.9F, new Color(255, 110, 150, 120));
      glow(g, w * 0.3F, h * 0.9F, w * 0.8F, new Color(255, 180, 100, 100));
   }

   private static void graphite(Graphics2D g, int w, int h) {
      g.setPaint(new GradientPaint(0.0F, 0.0F, new Color(44, 46, 52), 0.0F, h, new Color(12, 12, 14)));
      g.fillRect(0, 0, w, h);
      Path2D.Float p = sweep(w, h, 0.0F);
      g.setPaint(new GradientPaint(w, h * 0.2F, new Color(255, 140, 60, 150), 0.0F, h, new Color(120, 40, 20, 60)));
      g.fill(p);
      Path2D.Float q = sweep(w, h, 40.0F);
      g.setPaint(new GradientPaint(w, h * 0.2F, new Color(30, 30, 34), 0.0F, h, new Color(8, 8, 10)));
      g.fill(q);
   }

   private static void glow(Graphics2D g, float x, float y, float r, Color c) {
      g.setPaint(new RadialGradientPaint(x, y, r, new float[]{0.0F, 1.0F}, new Color[]{c, new Color(c.getRed(), c.getGreen(), c.getBlue(), 0)}));
      g.fill(new Ellipse2D.Float(x - r, y - r, r * 2.0F, r * 2.0F));
   }

   /** A strong blur (scale down, then up smoothly) for frosted glass. */
   /** Scales and centre-crops a picture to exactly w x h (cover), for a photo used as wallpaper. */
   public static BufferedImage fit(BufferedImage src, int w, int h) {
      BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = out.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
      g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
      float s = Math.max((float)w / src.getWidth(), (float)h / src.getHeight());
      int dw = Math.round(src.getWidth() * s);
      int dh = Math.round(src.getHeight() * s);
      g.drawImage(src, (w - dw) / 2, (h - dh) / 2, dw, dh, null);
      g.dispose();
      return out;
   }

   public static BufferedImage blur(BufferedImage src) {
      BufferedImage img = src;

      for (int div : new int[]{4, 4}) {
         BufferedImage small = new BufferedImage(Math.max(1, img.getWidth() / div), Math.max(1, img.getHeight() / div), BufferedImage.TYPE_INT_RGB);
         Graphics2D g = small.createGraphics();
         g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
         g.drawImage(img, 0, 0, small.getWidth(), small.getHeight(), null);
         g.dispose();
         img = small;
      }

      // Softer still, or an edge in the picture has steps when it is made large again.
      img = soften(soften(img));
      BufferedImage out = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_RGB);
      Graphics2D g = out.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
      g.drawImage(img, 0, 0, out.getWidth(), out.getHeight(), null);
      g.dispose();
      return out;
   }

   /** Every pixel gets something of its neighbours; at the border the last one counts again. */
   private static BufferedImage soften(BufferedImage in) {
      int w = in.getWidth();
      int h = in.getHeight();
      BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
      for (int y = 0; y < h; y++) {
         for (int x = 0; x < w; x++) {
            int r = 8;
            int g = 8;
            int b = 8;
            for (int k = 0; k < 9; k++) {
               int c = in.getRGB(Math.max(0, Math.min(w - 1, x + k % 3 - 1)), Math.max(0, Math.min(h - 1, y + k / 3 - 1)));
               int much = (k % 3 == 1 ? 2 : 1) * (k / 3 == 1 ? 2 : 1);
               r += (c >> 16 & 255) * much;
               g += (c >> 8 & 255) * much;
               b += (c & 255) * much;
            }

            out.setRGB(x, y, r / 16 << 16 | g / 16 << 8 | b / 16);
         }
      }

      return out;
   }
}
