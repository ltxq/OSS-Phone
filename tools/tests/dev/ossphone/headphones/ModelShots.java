package dev.ossphone.headphones;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** The pieces that are worn in the world as pictures, each part in a color of its own: what tools/art was drawn after. Arguments: a folder. */
public final class ModelShots {
   public static void main(String[] a) throws Exception {
      ModelPictures.BIG = 1000;
      for (String kind : new String[]{HeadLook.IN, HeadLook.CLIP, HeadLook.OVER}) {
         BufferedImage out = new BufferedImage(1040, 1040, BufferedImage.TYPE_INT_RGB);
         Graphics2D g = out.createGraphics();
         g.setColor(Color.BLACK);
         g.fillRect(0, 0, 1040, 1040);
         ModelPictures.draw(g, kind, 520, 520, 1000, 0xF01818, 0x20C030, 0x2050F0, 0x2050F0, true);
         ImageIO.write(out, "png", new File(a[0], "model-" + kind + ".png"));
      }

      System.exit(0);
   }
}
