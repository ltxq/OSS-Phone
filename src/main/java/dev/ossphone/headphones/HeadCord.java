package dev.ossphone.headphones;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;

/** The cord in the pictures of headphones: soft and with slack, as it falls when one puts them down. In parts of the picture's side. */
final class HeadCord {
   private static final float THICK = 0.024F;
   /** Where the two come together. */
   private static final float MEET_X = 0.49F;
   private static final float MEET_Y = 0.77F;

   private HeadCord() {
   }

   /** Two cords from the ears (left x, right x, both at y) that meet, and one that goes on; no plug. Goes under the ear pieces. */
   static void draw(Graphics2D g, float size, float left, float right, float y, int cord, int part) {
      AffineTransform was = g.getTransform();
      g.scale(size, size);
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);

      // From where they meet on: a lazy bend, and out of the picture without an end.
      Path2D tail = new Path2D.Float();
      tail.moveTo(MEET_X, MEET_Y);
      tail.curveTo(MEET_X + 0.015, MEET_Y + 0.14, MEET_X - 0.21, MEET_Y + 0.03, MEET_X - 0.19, MEET_Y + 0.135);
      tail.curveTo(MEET_X - 0.17, MEET_Y + 0.235, MEET_X + 0.10, MEET_Y + 0.20, 0.76, 0.90);
      cord(g, tail, cord, 0.52F, 0.75F);

      // Both bow out before they come in, the right one more: no two cords fall alike.
      Path2D one = new Path2D.Float();
      one.moveTo(right, y - 0.03);
      one.curveTo(right + 0.10, y + 0.33, MEET_X + 0.035, MEET_Y - 0.19, MEET_X + 0.006, MEET_Y);
      cord(g, one, cord, 2.0F, 3.0F);
      Path2D two = new Path2D.Float();
      two.moveTo(left, y - 0.03);
      two.curveTo(left - 0.07, y + 0.27, MEET_X - 0.045, MEET_Y - 0.16, MEET_X - 0.006, MEET_Y);
      cord(g, two, cord, 2.0F, 3.0F);

      g.translate(MEET_X, MEET_Y);
      joint(g, new RoundRectangle2D.Float(-0.021F, -0.034F, 0.042F, 0.068F, 0.04F, 0.04F), part);
      g.setTransform(was);
   }

   /** Round: dark at its edges, a light line along the side the light comes from, and a shadow on what it lies on. Gone between from and to. */
   private static void cord(Graphics2D g, Shape path, int color, float from, float to) {
      line(g, path, THICK * 1.45F, 0.0F, new Color(0, 0, 0, 60), from, to);
      line(g, path, THICK, 0.0F, shade(color, 0.42F, 0.0F), from, to);
      line(g, path, THICK * 0.74F, -THICK * 0.07F, shade(color, 0.78F, 0.004F), from, to);
      line(g, path, THICK * 0.44F, -THICK * 0.13F, shade(color, 1.0F, 0.02F), from, to);
      line(g, path, THICK * 0.15F, -THICK * 0.18F, shade(color, 1.0F, 0.16F), from, to);
   }

   private static void line(Graphics2D g, Shape path, float wide, float off, Color c, float from, float to) {
      g.setPaint(new LinearGradientPaint(from, 0.0F, to, 0.0F, new float[]{0.0F, 1.0F}, new Color[]{c, new Color(c.getRGB() & 0xFFFFFF, true)}));
      g.setStroke(new BasicStroke(wide, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      AffineTransform t = g.getTransform();
      g.translate(off, off);
      g.draw(path);
      g.setTransform(t);
   }

   private static void joint(Graphics2D g, RoundRectangle2D.Float r, int color) {
      g.setColor(new Color(0, 0, 0, 60));
      g.fill(new RoundRectangle2D.Float(r.x - 0.005F, r.y - 0.005F, r.width + 0.01F, r.height + 0.01F, r.arcwidth, r.archeight));
      g.setPaint(new LinearGradientPaint(r.x, 0.0F, r.x + r.width, 0.0F, new float[]{0.0F, 0.22F, 0.6F, 1.0F}, new Color[]{
         shade(color, 0.85F, 0.02F), shade(color, 1.0F, 0.13F), shade(color, 0.85F, 0.008F), shade(color, 0.42F, 0.0F)
      }));
      g.fill(r);
   }

   private static Color shade(int color, float light, float shine) {
      return new Color(HeadPictures.lit(color >> 16 & 255, light, shine), HeadPictures.lit(color >> 8 & 255, light, shine), HeadPictures.lit(color & 255, light, shine));
   }
}
