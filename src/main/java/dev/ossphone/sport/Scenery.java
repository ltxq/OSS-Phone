package dev.ossphone.sport;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

/** Views of the golf courses as pictures for the home screen: drawn on this computer, so nobody has to download them. */
public final class Scenery {
   public static final int COUNT = 4;
   /** Which course, and how far along the flight over its first hole. */
   private static final double[][] VIEWS = {{0, 14.0}, {1, 9.0}, {2, 4.0}, {2, 17.0}};

   private Scenery() {
   }

   /** Takes a second or two: on a thread of its own. Null if it could not be drawn. */
   public static BufferedImage make(int index) {
      double[] v = VIEWS[Math.floorMod(index, COUNT)];
      Hole.Course c = Hole.Course.values()[(int)v[0]];
      Hole h = Hole.of(c, 0);
      for (int i = 0; !h.ready(); i++) {
         if (i > 600) {
            return null;
         }

         try {
            Thread.sleep(50L);
         } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
         }
      }

      Stage s = new Stage(546, 320, 1.6);
      // The first pictures are still finding their light and their animals.
      for (int i = 0; i < 12; i++) {
         s.view(c, v[1] + i * 0.03, 20.0 + i * 0.03, 0.03);
      }

      BufferedImage from = s.image();
      BufferedImage out = new BufferedImage(from.getWidth(), from.getHeight(), BufferedImage.TYPE_INT_RGB);
      Graphics2D g = out.createGraphics();
      g.drawImage(from, 0, 0, null);
      g.dispose();
      return out;
   }
}
