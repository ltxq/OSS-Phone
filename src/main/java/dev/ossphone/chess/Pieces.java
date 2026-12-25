package dev.ossphone.chess;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** The pictures of the pieces, in a square of 100 x 100: made once in a good size, then only made smaller. */
public final class Pieces {
   private static final int GOOD = 200;
   private static final int LARGE = 520;
   private static final Map<Integer, BufferedImage> CARVED = new ConcurrentHashMap<>();
   private final Map<Integer, BufferedImage> made = new HashMap<>();

   /** The knight's outline, for the app's icons. */
   public static Area knight() {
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
      Area a = new Area(horse);
      a.add(new Area(new RoundRectangle2D.Double(23.0, 78.0, 54.0, 12.0, 9.0, 9.0)));
      a.subtract(new Area(new Ellipse2D.Double(38.1, 29.6, 5.8, 5.8)));
      return a;
   }

   /** Makes the pictures ahead of time, away from the screen; the large ones are for the first page. */
   public static void prepare() {
      if (CARVED.putIfAbsent(0, new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB)) != null) {
         return;
      }

      Thread t = new Thread(() -> {
         carved(Board.KNIGHT, true);
         carved(-Board.QUEEN, true);
         // Those of the game, while the first page is being looked at.
         for (int kind = 1; kind <= 6; kind++) {
            carved(kind, false);
            carved(-kind, false);
         }
      }, "OSS Phone chess pieces");
      t.setDaemon(true);
      t.setPriority(Thread.MIN_PRIORITY);
      t.start();
   }

   /** How much of what the first page shows is there, 0 to 1. */
   public static double part() {
      return (CARVED.containsKey(key(Board.KNIGHT, true)) ? 0.5 : 0.0) + (CARVED.containsKey(key(-Board.QUEEN, true)) ? 0.5 : 0.0);
   }

   /** Lets go of them; {@link #prepare} makes them again. */
   public static void rest() {
      CARVED.clear();
   }

   private static int key(int piece, boolean large) {
      return piece + (large ? 200 : 100);
   }

   private static BufferedImage carved(int piece, boolean large) {
      return CARVED.computeIfAbsent(key(piece, large), k -> Carved.picture(piece, large ? LARGE : GOOD));
   }

   /** Draws a piece into a square. */
   public void draw(Graphics2D g, int piece, double x, double y, double size) {
      AffineTransform t = g.getTransform();
      double s = Math.sqrt(Math.abs(t.getDeterminant()));
      int px = Math.max(8, (int)Math.round(size * s));
      BufferedImage big = px > GOOD ? CARVED.get(key(piece, true)) : null;
      if (big == null) {
         big = carved(piece, false);
      }

      BufferedImage from = big;
      if (this.made.size() > 90) {
         this.made.clear();
      }

      BufferedImage img = this.made.computeIfAbsent(((piece + 6) * 4096 + px) * 2 + (from.getWidth() == LARGE ? 1 : 0), k -> sized(from, px));
      if (t.getShearX() == 0.0 && t.getShearY() == 0.0) {
         g.setTransform(AffineTransform.getTranslateInstance(Math.round(t.getTranslateX() + x * s), Math.round(t.getTranslateY() + y * s)));
         g.drawImage(img, 0, 0, null);
         g.setTransform(t);
      } else {
         g.drawImage(img, new AffineTransform(size / px, 0.0, 0.0, size / px, x, y), null);
      }
   }

   /** Halved as often as it can be, so that no edge gets rough. */
   private static BufferedImage sized(BufferedImage img, int px) {
      while (img.getWidth() != px) {
         int w = img.getWidth() / 2 >= px ? img.getWidth() / 2 : px;
         BufferedImage to = new BufferedImage(w, w, BufferedImage.TYPE_INT_ARGB);
         Graphics2D g = to.createGraphics();
         g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, w > img.getWidth() / 2 ? RenderingHints.VALUE_INTERPOLATION_BICUBIC : RenderingHints.VALUE_INTERPOLATION_BILINEAR);
         g.drawImage(img, 0, 0, w, w, null);
         g.dispose();
         img = to;
      }

      return img;
   }
}
