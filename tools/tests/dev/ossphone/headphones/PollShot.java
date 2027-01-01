package dev.ossphone.headphones;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** The wireless headphones on a head of our own, as good as the studio can. Works with the shapes of 0.9.5 too. Arguments: folder, name. */
public final class PollShot {
   private static final float PI = (float)Math.PI;
   private static final int SKIN = 0xD9A57E;
   private static final int HAIR = 0x4A3226;
   private static final String[] FACE = {"hhhhhhhh", "hhhhhhhh", "hsssssss", "ssssssss", "swbssbws", "ssssssss", "sssmmsss", "ssssssss"};
   private static final String[] SIDE = {"hhhhhhhh", "hhhhhhhh", "hhhhhhhs", "hhhhhsss", "hhhhssss", "hhhsssss", "hhssssss", "ssssssss"};

   public static void main(String[] a) throws Exception {
      float[][] views = {{0.16F, -0.6F}, {0.06F, 0.0F}, {0.04F, -PI / 2.0F}};
      int[] size = {700, 420, 420};
      for (int v = 0; v < 3; v++) {
         BufferedImage b = scene(views[v]).photo(size[v], 14.5F, new Vector3f(0.0F, 4.6F, 0.0F));
         ImageIO.write(b, "png", new File(a[0], a[1] + "-" + v + ".png"));
      }

      System.exit(0);
   }

   private static float[] shape(String name) throws Exception {
      try {
         return (float[])HeadShapes.class.getField(name).get(HeadShapes.get(0));
      } catch (NoSuchFieldException e) {
         return null;
      }
   }

   private static Studio scene(float[] view) throws Exception {
      Studio to = new Studio(new Matrix4f().rotateX(view[0]).rotateY(view[1]), ModelPictures.mark());
      head(to);
      HeadLook look = new HeadLook();
      look.kind = HeadLook.OVER;
      Wearer who = new Wearer();
      who.look = look;
      HeadLook.Set s = look.over;
      float[][] band = Band.get(who, 0);
      to.put(band[0], new Matrix4f(), s.part, Studio.GLOSS);
      to.put(band[1], new Matrix4f(), s.left.tip, Studio.SOFT);
      HeadShapes h = HeadShapes.get(0);
      for (int i = 0; i < 2; i++) {
         HeadLook.Ear e = s.ear(i == 0);
         Matrix4f m = new Matrix4f().translate((i == 0 ? 1 : -1) * (4.0F + e.out), e.up, e.front);
         if (i == 1) {
            m.rotateY(PI);
         }

         m.scale(s.size);
         Matrix4f o = new Matrix4f(m).scale(1.0F, HeadShapes.RY, HeadShapes.RZ);
         to.put(h.cushion, o, e.tip, Studio.SOFT);
         to.put(h.cup, o, e.bud, Studio.GLOSS);
         to.put(h.lid, o, e.bud, Studio.GLOSS);
         if (shape("groove") != null) {
            to.put(shape("groove"), o, 0x6E6F72, Studio.SOFT);
            to.decal(m, 1.71F, 0.85F);
         } else {
            to.put(shape("ring"), o, e.tip, Studio.GLOSS);
            to.put(shape("hinge"), new Matrix4f(m).translate(1.65F, 0.0F, 0.0F), s.part, Studio.GLOSS);
         }
      }

      return to;
   }

   private static void head(Studio to) {
      for (int r = 0; r < 8; r++) {
         for (int c = 0; c < 8; c++) {
            float u = c - 4.0F;
            float y = 7.0F - r;
            dot(to, new Matrix4f().translate(u, y, 4.0F), FACE[r].charAt(c));
            dot(to, new Matrix4f().rotateY(PI).translate(u, y, 4.0F), 'h');
            dot(to, new Matrix4f().rotateY(-PI / 2.0F).translate(u, y, 4.0F), SIDE[r].charAt(c));
            dot(to, new Matrix4f().rotateY(PI / 2.0F).translate(u, y, 4.0F), SIDE[r].charAt(7 - c));
            dot(to, new Matrix4f().translate(0.0F, 8.0F, 0.0F).rotateX(-PI / 2.0F).translate(u, r - 4.0F, 0.0F), 'h');
            dot(to, new Matrix4f().rotateX(PI / 2.0F).translate(u, r - 4.0F, 0.0F), 's');
         }
      }
   }

   private static void dot(Studio to, Matrix4f at, char c) {
      int color = switch (c) {
         case 'h' -> HAIR;
         case 'w' -> 0xF2F2F2;
         case 'b' -> 0x3E6FA8;
         case 'm' -> 0xB0705A;
         default -> SKIN;
      };
      List<float[]> f = new ArrayList<>();
      HeadShapes.quad(f, p(0, 0), p(1, 0), p(1, 1), p(0, 1));
      to.put(f.get(0), at, color, Studio.SOFT);
   }

   private static double[] p(double x, double y) {
      return new double[]{x, y, 0, 0, 0, 1, 0, 0};
   }
}
