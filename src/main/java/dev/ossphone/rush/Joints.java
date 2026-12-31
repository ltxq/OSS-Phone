package dev.ossphone.rush;

/** Bodies made of boxes that turn about their joints, with the pictures around each box the way Minecraft has them. */
abstract class Joints {
   private final Raster r;
   private final float[] v = new float[20];
   /** Size of one dot. */
   protected float dot = 0.9375F / 16.0F;
   protected float x;
   protected float y;
   protected float z;
   protected float pictureW = 64.0F;
   protected float pictureH = 64.0F;
   /** More than 0: as bright from every side, for what shines by itself. */
   protected float glow;
   /** The picture the other way round, for a left side that uses the picture of the right one. */
   protected boolean mirror;
   /** From a limb to the world, in dots: three rows of a turn and a shift. */
   protected float[] at = new float[12];

   Joints(Raster r) {
      this.r = r;
   }

   // ------------------------------------------------------------ turns

   /** First b, then a. */
   static float[] then(float[] a, float[] b) {
      float[] m = new float[12];
      for (int i = 0; i < 3; i++) {
         for (int j = 0; j < 4; j++) {
            m[i * 4 + j] = a[i * 4] * b[j] + a[i * 4 + 1] * b[4 + j] + a[i * 4 + 2] * b[8 + j] + (j == 3 ? a[i * 4 + 3] : 0.0F);
         }
      }

      return m;
   }

   static float[] shift(float x, float y, float z) {
      return new float[]{1, 0, 0, x, 0, 1, 0, y, 0, 0, 1, z};
   }

   /** Over forward. */
   static float[] pitch(float a) {
      float s = (float)Math.sin(a);
      float c = (float)Math.cos(a);
      return new float[]{1, 0, 0, 0, 0, c, -s, 0, 0, s, c, 0};
   }

   /** Around, to the right. */
   static float[] yaw(float a) {
      float s = (float)Math.sin(a);
      float c = (float)Math.cos(a);
      return new float[]{c, 0, s, 0, 0, 1, 0, 0, -s, 0, c, 0};
   }

   /** Over to the left. */
   static float[] roll(float a) {
      float s = (float)Math.sin(a);
      float c = (float)Math.cos(a);
      return new float[]{c, -s, 0, 0, s, c, 0, 0, 0, 0, 1, 0};
   }

   // ------------------------------------------------------------ boxes

   /** A box of a skin: its pictures lie around (tu, tv) the way every Minecraft skin has them. */
   protected void box(Tex skin, int tu, int tv, int w, int h, int d, float x0, float y0, float grow, float back) {
      this.part(skin, tu, tv, w, h, d, x0, y0, grow, back, 0, h);
   }

   /** Some rows of such a box: h of them from the row "skip" on, of "all". */
   protected void part(Tex skin, int tu, int tv, int w, int h, int d, float x0, float y0, float grow, float back, int skip, int all) {
      float l = x0 - grow;
      float rt = x0 + w + grow;
      float b = y0 - (skip + h == all ? grow : 0.0F);
      float t = y0 + h + (skip == 0 ? grow : 0.0F);
      float bk = back - d * 0.5F - grow;
      float f = back + d * 0.5F + grow;
      // back, front, right, left, top, bottom: clockwise from the top left as seen from outside
      this.side(skin, 0.86F, tu + d + w + d, tv + d + skip, w, h, l, t, bk, rt, t, bk, rt, b, bk, l, b, bk);
      this.side(skin, 0.95F, tu + d, tv + d + skip, w, h, rt, t, f, l, t, f, l, b, f, rt, b, f);
      this.side(skin, 0.7F, this.mirror ? tu + d + w : tu, tv + d + skip, d, h, rt, t, bk, rt, t, f, rt, b, f, rt, b, bk);
      this.side(skin, 0.7F, this.mirror ? tu : tu + d + w, tv + d + skip, d, h, l, t, f, l, t, bk, l, b, bk, l, b, f);
      // Where a limb is cut for its joint there is no picture: the rows beside the cut do.
      this.side(skin, 1.0F, skip == 0 ? tu + d : tu + d + w + d, skip == 0 ? tv : tv + d + skip + 1, w, d, rt, t, bk, l, t, bk, l, t, f, rt, t, f);
      this.side(skin, 0.55F, skip + h == all ? tu + d + w : tu + d + w + d, skip + h == all ? tv : tv + d + skip + h - d, w, d, rt, b, f, l, b, f, l, b, bk, rt, b, bk);
   }

   protected void side(Tex skin, float shade, float tu, float tv, float w, float h, float... c) {
      float[] m = this.at;
      for (int i = 0; i < 4; i++) {
         float a = c[i * 3];
         float b = c[i * 3 + 1];
         float d = c[i * 3 + 2];
         this.v[i * 5] = this.x + (m[0] * a + m[1] * b + m[2] * d + m[3]) * this.dot;
         this.v[i * 5 + 1] = this.y + (m[4] * a + m[5] * b + m[6] * d + m[7]) * this.dot;
         this.v[i * 5 + 2] = this.z + (m[8] * a + m[9] * b + m[10] * d + m[11]) * this.dot;
         this.v[i * 5 + 3] = (tu + ((i == 1 || i == 2) != this.mirror ? w : 0)) / this.pictureW;
         this.v[i * 5 + 4] = (tv + (i >= 2 ? h : 0)) / this.pictureH;
      }

      this.r.face(skin, this.glow > 0.0F ? this.glow : shade, false, false, this.v);
   }
}
