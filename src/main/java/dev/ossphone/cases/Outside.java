package dev.ossphone.cases;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/**
 * A look as others see it from a few steps away: a plain shell, all stickers in one small picture, and beads as little
 * blocks. Millimetres, as in {@link Shapes}.
 *
 * @param shell pieces of the case: four corners and the way each looks, 15 numbers
 * @param paint what each piece is painted with: 0 the case, 1 a corner of a bumper
 * @param beads for each: how far down and to the side of the ring it hangs, half its size, and its color's bits
 * @param loop the same beads in a row, to go round a wrist: half as long as each is, half its size, and its color's bits;
 *    empty if the strap hangs
 * @param waiting a picture is still missing
 */
public record Outside(Look look, float[] shell, byte[] paint, Dress.Sheet stickers, float[] beads, float[] loop, float holeX, float holeY, float backZ, boolean waiting) {
   public static final float WIDE = (float)Art.WIDE;
   public static final float HIGH = (float)Art.HIGH;
   private static final int PIXELS = 128;

   /** Null if this is no look. */
   public static Outside of(String text) {
      Look l = Look.read(text);
      if (l == null) {
         return null;
      }

      List<float[]> shell = new ArrayList<>();
      List<Byte> paint = new ArrayList<>();
      float half = 3.95F;
      float back = -half;
      if (l.cased()) {
         back = -half - 0.9F;
         shell(l.style == 'b', back, shell, paint);
      }

      Dress.Sheet s = null;
      if (!l.stickers.isEmpty() || l.patterned()) {
         BufferedImage c = Art.canvas(PIXELS, PIXELS * 2);
         BufferedImage one = Art.canvas(PIXELS, PIXELS * 2);
         java.awt.Graphics2D g = Art.graphics(c);
         for (int i = 0; i < 2; i++) {
            boolean on = i == 1;
            if (Art.any(l, on) && (on || !l.cased() || !l.opaque())) {
               Art.bake(l, on, one);
               // What lies under a tinted case shows less.
               g.setComposite(java.awt.AlphaComposite.SrcOver.derive(on || !l.cased() ? 1.0F : 1.0F - l.solid * 0.85F));
               g.drawImage(one, 0, 0, null);
            }
         }

         g.dispose();
         s = Dress.sheet(c);
      }

      Shapes.Eye e = Shapes.eyeAt(l.style == 'b', l.loop);
      return new Outside(l, flat(shell), bytes(paint), s, l.strapped() ? beads(l) : new float[0], l.strapped() && l.worn ? loop(l) : new float[0], (float)e.at()[0], (float)e.at()[1], back,
         l.pictures().stream().anyMatch(p -> !MyPictures.has(p)));
   }

   private static float[] flat(List<float[]> of) {
      float[] out = new float[of.size() * 15];
      for (int i = 0; i < of.size(); i++) {
         System.arraycopy(of.get(i), 0, out, i * 15, 15);
      }

      return out;
   }

   private static byte[] bytes(List<Byte> of) {
      byte[] out = new byte[of.size()];
      for (int i = 0; i < out.length; i++) {
         out[i] = of.get(i);
      }

      return out;
   }

   private static void shell(boolean bumper, float back, List<float[]> to, List<Byte> paint) {
      List<double[]> ring = Shapes.outline(36.0, 74.0, 11.5, 2.6, 2, 2, 4);
      int n = ring.size();
      float front = 4.5F;
      float[][] in = new float[n][];
      float[][] out = new float[n][];
      for (int i = 0; i < n; i++) {
         double[] p = ring.get(i);
         float d = bumper ? 0.9F + 1.0F * (float)p[4] : 0.9F;
         in[i] = new float[]{(float)p[0], (float)p[1]};
         out[i] = new float[]{(float)(p[0] + p[2] * d), (float)(p[1] + p[3] * d)};
      }

      for (int i = 0; i < n; i++) {
         int j = (i + 1) % n;
         double[] a = ring.get(i);
         byte c = (byte)(bumper && a[4] > 0.5 && ring.get(j)[4] > 0.5 && i % (n / 4) < 5 ? 1 : 0);
         float nx = (float)(a[2] + ring.get(j)[2]) * 0.5F;
         float ny = (float)(a[3] + ring.get(j)[3]) * 0.5F;
         to.add(new float[]{out[i][0], out[i][1], front, out[i][0], out[i][1], back, out[j][0], out[j][1], back, out[j][0], out[j][1], front, nx, ny, 0});
         to.add(new float[]{in[i][0], in[i][1], front, out[i][0], out[i][1], front, out[j][0], out[j][1], front, in[j][0], in[j][1], front, 0, 0, 1});
         to.add(new float[]{0, 0, back, out[j][0], out[j][1], back, out[i][0], out[i][1], back, out[i][0], out[i][1], back, 0, 0, -1});
         paint.add(c);
         paint.add(c);
         paint.add((byte)0);
      }
   }

   private static float[] beads(Look l) {
      Strap s = new Strap();
      s.make(l, null, false);
      List<Float> out = new ArrayList<>();
      for (int way = 0; way < 2; way++) {
         float down = Strap.reach();
         for (int i = 0; i < (s.n + (way == 0 ? 1 : 0)) / 2; i++) {
            Strap.Hung b = s.beads.get(way == 0 ? i : s.n - 1 - i);
            down += b.half();
            float r = b.shape() == null ? 0.7F : b.r() * 0.8F;
            out.add(down);
            out.add((way == 0 ? -1.0F : 1.0F) * Math.min(3.2F * l.beadSize + 0.6F, 0.35F * down));
            out.add(r);
            out.add(Float.intBitsToFloat(0xFF000000 | b.color()));
            down += b.half();
         }
      }

      float[] f = new float[out.size()];
      for (int i = 0; i < f.length; i++) {
         f[i] = out.get(i);
      }

      return f;
   }

   private static float[] loop(Look l) {
      Strap s = new Strap();
      s.make(l, null, false);
      float[] f = new float[s.n * 3];
      for (int i = 0; i < s.n; i++) {
         Strap.Hung b = s.beads.get(i);
         f[i * 3] = Math.max(0.5F, b.half());
         f[i * 3 + 1] = b.shape() == null ? 0.9F : b.r() * 0.8F;
         f[i * 3 + 2] = Float.intBitsToFloat(0xFF000000 | b.color());
      }

      return f;
   }

   private static int mix(int under, int over, float a) {
      int out = 0xFF000000;
      for (int s = 0; s <= 16; s += 8) {
         out |= Math.round((under >> s & 255) * (1.0F - a) + (over >> s & 255) * a) << s;
      }

      return out;
   }

   /** The color of each piece, over a phone of this color. */
   public int[] colors(int phone) {
      int[] out = new int[this.paint.length];
      float a = 0.16F + 0.84F * this.look.solid;
      int plain = mix(phone, this.look.color, a);
      int corner = mix(phone, this.look.corner, Math.max(0.6F, a));
      for (int i = 0; i < out.length; i++) {
         out[i] = this.paint[i] == 1 ? corner : plain;
      }

      return out;
   }
}
