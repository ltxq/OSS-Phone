package dev.ossphone.headphones;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** The pictures of the headphones in some colors, big and as small as in their window. Arguments: a file. */
public final class PictureShots {
   public static void main(String[] a) throws Exception {
      int[][][] of = {
         {{0xF4F5F7, 0xC9CED6, 0xE8EAED, 0x888888}, {0x1B1C20, 0x3A3C42, 0x2A2B30, 0x333333}, {0xD9433B, 0x202124, 0x202124, 0xD9433B}, {0x2F8BE6, 0xF4F5F7, 0xF4F5F7, 0x2F8BE6}},
         {{0xC9CED6, 0x17181B, 0x202124, 0xC9CED6}, {0x55585F, 0x202124, 0xD9433B, 0x888888}, {0xD8B26A, 0x3A2A1C, 0x3A2A1C, 0xD8B26A}, {0xF3B6CB, 0xF4F5F7, 0xF4F5F7, 0xC9CED6}},
         {{0xF4F5F7, 0xC9CED6, 0, 0xE8EAED}, {0x1B1C20, 0x2A2B30, 0, 0x1B1C20}, {0xD9433B, 0x202124, 0, 0xD9433B}, {0x2F8BE6, 0xF4F5F7, 0, 0x2F8BE6}}};
      String[] kinds = {HeadLook.IN, HeadLook.CLIP, HeadLook.OVER};
      BufferedImage out = new BufferedImage(1240, 1080, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = out.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setColor(new Color(0x26272C));
      g.fillRect(0, 0, 1240, 1080);
      for (int r = 0; r < 3; r++) {
         long t = System.nanoTime();
         for (int c = 0; c < 4; c++) {
            int[] o = of[r][c];
            HeadPictures.draw(g, kinds[r], 130 + c * 250, 130 + r * 260, 230, o[0], o[1], o[2], o[3], true, c % 2 == 0);
            HeadPictures.draw(g, kinds[r], 1060, 50 + r * 260 + c * 64, 56, o[0], o[1], o[2], o[3], true, c % 2 == 0);
            HeadPictures.draw(g, kinds[r], 1160, 50 + r * 260 + c * 64, 56, o[0], o[1], o[2], o[3], false, c % 2 == 0);
            HeadPictures.draw(g, kinds[r], 130 + r * 330 + c * 80, 900, 80, o[0], o[1], o[2], o[3], true, c % 2 == 0);
         }

         System.out.println(kinds[r] + " " + (System.nanoTime() - t) / 8000000L + " ms each");
      }

      ImageIO.write(out, "png", new File(a[0]));
      System.exit(0);
   }
}
