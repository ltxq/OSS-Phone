package dev.ossphone.headphones;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;
import org.joml.Matrix4f;

/** The wireless headphones on a head, with the real band, from four sides and in two finenesses. Argument: the picture to write. */
public final class WornShots {
   public static void main(String[] a) throws Exception {
      BufferedImage out = new BufferedImage(1600, 800, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = out.createGraphics();
      g.setColor(new Color(0x7C93A8));
      g.fillRect(0, 0, 1600, 800);
      float[][] views = {{0.1F, 0.0F}, {0.15F, 0.6F}, {0.0F, 1.57F}, {0.3F, 2.5F}};
      for (int level = 0; level < 2; level++) {
         HeadLook look = new HeadLook();
         look.kind = HeadLook.OVER;
         Wearer who = new Wearer();
         who.look = look;
         float[][] band = Band.get(who, level);
         HeadLook.Set s = look.over;
         for (int v = 0; v < 4; v++) {
            Studio to = new Studio(new Matrix4f().rotateX(views[v][0]).rotateY(views[v][1]), null);
            cube(to, 4.0F, 0xC49A7C);
            to.put(band[0], new Matrix4f(), s.part, Studio.GLOSS);
            to.put(band[1], new Matrix4f(), s.left.tip, Studio.SOFT);
            HeadShapes h = HeadShapes.get(level);
            for (int i = 0; i < 2; i++) {
               HeadLook.Ear e = s.ear(i == 0);
               Matrix4f m = new Matrix4f().translate((i == 0 ? 1 : -1) * (4.0F + e.out), e.up, e.front);
               if (i == 1) {
                  m.rotateY((float)Math.PI);
               }

               m.scale(s.size);
               Matrix4f o = new Matrix4f(m).scale(1.0F, HeadShapes.RY, HeadShapes.RZ);
               to.put(h.cushion, o, e.tip, Studio.SOFT);
               to.put(h.cup, o, e.bud, Studio.GLOSS);
               to.put(h.groove, o, (e.bud >> 1) & 0x7F7F7F, Studio.SOFT);
               to.put(h.lid, o, e.bud, Studio.GLOSS);
            }

            g.drawImage(to.shoot(380), v * 400 + 10, level * 400 + 10, null);
         }
      }

      ImageIO.write(out, "png", new File(a[0]));
      System.exit(0);
   }

   private static void cube(Studio to, float half, int color) {
      double[][] ring = {{1, 1}, {-1, 1}, {-1, -1}, {1, -1}, {1, 1}};
      java.util.List<float[]> f = new java.util.ArrayList<>();
      for (int k = 0; k < 4; k++) {
         double[] p = ring[k];
         double[] q = ring[k + 1];
         double nx = (p[0] + q[0]) / 2;
         double nz = (p[1] + q[1]) / 2;
         HeadShapes.quad(f, new double[]{p[0] * half, 0, p[1] * half, nx, 0, nz, 0, 0}, new double[]{q[0] * half, 0, q[1] * half, nx, 0, nz, 0, 0}, new double[]{q[0] * half, 8, q[1] * half, nx, 0, nz, 0, 0}, new double[]{p[0] * half, 8, p[1] * half, nx, 0, nz, 0, 0});
      }

      for (int y = 0; y <= 8; y += 8) {
         double n = y == 0 ? -1 : 1;
         HeadShapes.quad(f, new double[]{half, y, half, 0, n, 0, 0, 0}, new double[]{-half, y, half, 0, n, 0, 0, 0}, new double[]{-half, y, -half, 0, n, 0, 0, 0}, new double[]{half, y, -half, 0, n, 0, 0, 0});
      }

      for (float[] q : f) {
         to.put(q, new Matrix4f(), color, Studio.SOFT);
      }
   }
}
