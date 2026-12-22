package dev.ossphone.chess;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;

/** How the pieces look: our own shapes, in a box of 100 x 100 standing on y = 90. */
public final class Pieces {
   private static final Area[] SHAPES = new Area[7];
   private final Map<Integer, BufferedImage> made = new HashMap<>();

   private static Shape disc(double x, double y, double r) {
      return new Ellipse2D.Double(x - r, y - r, r * 2.0, r * 2.0);
   }

   private static Shape oval(double x, double y, double w, double h) {
      return new Ellipse2D.Double(x - w, y - h, w * 2.0, h * 2.0);
   }

   private static Shape box(double x, double y, double w, double h, double r) {
      return new RoundRectangle2D.Double(x, y, w, h, r * 2.0, r * 2.0);
   }

   private static Shape poly(double... p) {
      Path2D.Double path = new Path2D.Double();
      path.moveTo(p[0], p[1]);
      for (int i = 2; i < p.length; i += 2) {
         path.lineTo(p[i], p[i + 1]);
      }

      path.closePath();
      return path;
   }

   /** A body between two widths, drawn in at the waist. */
   private static Shape body(double top, double topHalf, double bottom, double bottomHalf) {
      Path2D.Double p = new Path2D.Double();
      p.moveTo(50.0 - topHalf, top);
      p.curveTo(50.0 - topHalf + 1.0, top + (bottom - top) * 0.6, 50.0 - bottomHalf + 4.0, bottom - 10.0, 50.0 - bottomHalf, bottom);
      p.lineTo(50.0 + bottomHalf, bottom);
      p.curveTo(50.0 + bottomHalf - 4.0, bottom - 10.0, 50.0 + topHalf - 1.0, top + (bottom - top) * 0.6, 50.0 + topHalf, top);
      p.closePath();
      return p;
   }

   private static Area all(Shape... shapes) {
      Area a = new Area();
      for (Shape s : shapes) {
         a.add(new Area(s));
      }

      return a;
   }

   /** The outline of a kind of piece. */
   public static synchronized Area shape(int kind) {
      if (SHAPES[kind] == null) {
         SHAPES[kind] = switch (kind) {
            case Board.PAWN -> all(disc(50.0, 35.0, 13.5), oval(50.0, 50.0, 16.0, 4.5), body(50.0, 8.0, 79.0, 21.0), box(25.0, 78.0, 50.0, 12.0, 4.5));
            case Board.ROOK -> {
               Area a = all(box(27.0, 18.0, 46.0, 20.0, 2.5), body(36.0, 16.0, 78.0, 21.0), box(23.0, 78.0, 54.0, 12.0, 4.5));
               a.subtract(new Area(new Rectangle2D.Double(37.5, 10.0, 7.0, 17.0)));
               a.subtract(new Area(new Rectangle2D.Double(55.5, 10.0, 7.0, 17.0)));
               yield a;
            }
            case Board.BISHOP -> {
               Path2D.Double head = new Path2D.Double();
               head.moveTo(50.0, 18.0);
               head.curveTo(63.0, 28.0, 70.0, 43.0, 60.0, 55.0);
               head.lineTo(40.0, 55.0);
               head.curveTo(30.0, 43.0, 37.0, 28.0, 50.0, 18.0);
               Area a = all(head, disc(50.0, 15.0, 5.0), oval(50.0, 56.5, 16.0, 4.5), body(56.0, 9.0, 79.0, 21.0), box(23.0, 78.0, 54.0, 12.0, 4.5));
               a.subtract(new Area(poly(56.0, 24.0, 60.5, 28.0, 52.0, 42.0, 48.5, 40.0)));
               yield a;
            }
            case Board.QUEEN -> all(poly(22.0, 31.0, 36.0, 49.0, 36.5, 24.0, 46.5, 46.0, 50.0, 20.0, 53.5, 46.0, 63.5, 24.0, 64.0, 49.0, 78.0, 31.0, 69.0, 64.0, 31.0, 64.0),
               disc(21.5, 29.0, 4.6), disc(36.0, 21.5, 4.6), disc(50.0, 17.0, 4.6), disc(64.0, 21.5, 4.6), disc(78.5, 29.0, 4.6), box(30.0, 61.0, 40.0, 7.0, 3.0), body(66.0, 17.0, 79.0, 22.0), box(22.0, 78.0, 56.0, 12.0, 4.5));
            case Board.KING -> {
               Path2D.Double crown = new Path2D.Double();
               crown.moveTo(50.0, 38.0);
               crown.curveTo(54.0, 28.0, 74.0, 26.0, 76.0, 40.0);
               crown.curveTo(77.0, 50.0, 69.0, 56.0, 67.0, 65.0);
               crown.lineTo(33.0, 65.0);
               crown.curveTo(31.0, 56.0, 23.0, 50.0, 24.0, 40.0);
               crown.curveTo(26.0, 26.0, 46.0, 28.0, 50.0, 38.0);
               yield all(crown, box(46.8, 8.0, 6.4, 34.0, 1.6), box(39.5, 14.0, 21.0, 6.4, 1.6), box(30.0, 62.0, 40.0, 7.0, 3.0), body(67.0, 17.0, 79.0, 22.0), box(22.0, 78.0, 56.0, 12.0, 4.5));
            }
            case Board.KNIGHT -> {
               Path2D.Double horse = new Path2D.Double();
               horse.moveTo(31.0, 79.0);
               horse.curveTo(31.0, 64.0, 47.0, 58.0, 48.0, 46.0);
               horse.curveTo(43.0, 50.0, 38.0, 50.0, 34.0, 55.0);
               horse.curveTo(30.0, 60.0, 23.0, 59.0, 21.0, 53.0);
               horse.curveTo(20.0, 47.0, 28.0, 41.0, 31.0, 33.0);
               horse.curveTo(33.0, 28.0, 36.0, 25.0, 40.0, 22.0);
               horse.lineTo(40.0, 11.0);
               horse.lineTo(49.0, 18.5);
               horse.curveTo(70.0, 21.0, 79.0, 46.0, 71.0, 79.0);
               horse.closePath();
               Area a = all(horse, box(23.0, 78.0, 54.0, 12.0, 4.5));
               a.subtract(new Area(disc(41.0, 32.5, 2.9)));
               yield a;
            }
            default -> new Area();
         };
      }

      return SHAPES[kind];
   }

   /** Draws a piece into a square. */
   public void draw(Graphics2D g, int piece, double x, double y, double size) {
      AffineTransform t = g.getTransform();
      double s = Math.sqrt(Math.abs(t.getDeterminant()));
      int px = Math.max(8, (int)Math.round(size * s));
      BufferedImage img = this.made.computeIfAbsent((piece + 6) * 4096 + px, k -> paint(piece, px));
      if (this.made.size() > 60) {
         this.made.clear();
      }

      if (t.getShearX() == 0.0 && t.getShearY() == 0.0) {
         g.setTransform(AffineTransform.getTranslateInstance(Math.round(t.getTranslateX() + x * s), Math.round(t.getTranslateY() + y * s)));
         g.drawImage(img, 0, 0, null);
         g.setTransform(t);
      } else {
         g.drawImage(img, new AffineTransform(size / px, 0.0, 0.0, size / px, x, y), null);
      }
   }

   private static BufferedImage paint(int piece, int px) {
      BufferedImage img = new BufferedImage(px, px, BufferedImage.TYPE_INT_ARGB);
      Graphics2D g = img.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
      g.scale(px / 100.0, px / 100.0);
      g.translate(0.0, 2.0);
      Area shape = shape(Math.abs(piece));
      boolean white = piece > 0;
      AffineTransform t = g.getTransform();
      g.translate(0.0, 2.6);
      g.setColor(new Color(0, 0, 0, 70));
      g.setStroke(new BasicStroke(5.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.draw(shape);
      g.setTransform(t);
      g.setColor(white ? new Color(0x3B2A1E) : new Color(0x0E0D10));
      g.setStroke(new BasicStroke(6.4F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.draw(shape);
      g.setPaint(white ? new GradientPaint(30.0F, 10.0F, new Color(0xFFFDF7), 70.0F, 92.0F, new Color(0xE3D3B8)) : new GradientPaint(30.0F, 10.0F, new Color(0x5B5660), 70.0F, 92.0F, new Color(0x2B282F)));
      g.fill(shape);
      // Light along the left edge, and the line above the foot.
      Shape clip = g.getClip();
      g.clip(shape);
      g.setColor(white ? new Color(255, 255, 255, 220) : new Color(255, 255, 255, 60));
      g.setStroke(new BasicStroke(3.0F));
      g.translate(1.6, 1.6);
      g.draw(shape);
      g.setTransform(t);
      g.setColor(white ? new Color(59, 42, 30, 150) : new Color(255, 255, 255, 70));
      g.setStroke(new BasicStroke(2.2F));
      g.draw(new java.awt.geom.Line2D.Double(20.0, 78.0, 80.0, 78.0));
      g.setClip(clip);
      g.dispose();
      return img;
   }
}
