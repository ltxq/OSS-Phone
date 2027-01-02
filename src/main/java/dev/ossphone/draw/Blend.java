package dev.ossphone.draw;

/** How one color lies on another. All colors here are ARGB with the alpha multiplied in, as the pictures keep them. */
final class Blend {
   enum Mode {
      NORMAL("Normal"), MULTIPLY("Multiply"), SCREEN("Screen"), OVERLAY("Overlay"), DARKEN("Darken"), LIGHTEN("Lighten"), DODGE("Color Dodge"), BURN("Color Burn"),
      HARD("Hard Light"), SOFT("Soft Light"), ADD("Add"), SUBTRACT("Subtract"), DIFFERENCE("Difference"), EXCLUSION("Exclusion"), DIVIDE("Divide"), VIVID("Vivid Light"),
      HUE("Hue"), SATURATION("Saturation"), COLOR("Color"), LUMINOSITY("Luminosity");

      final String title;

      Mode(String title) {
         this.title = title;
      }
   }

   private Blend() {
   }

   static int mul(int a, int b) {
      int t = a * b + 128;
      return t + (t >> 8) >> 8;
   }

   /** All four parts times k (0 to 255). */
   static int scale(int c, int k) {
      if (k >= 255) {
         return c;
      }

      return mul(c >>> 24, k) << 24 | mul(c >> 16 & 255, k) << 16 | mul(c >> 8 & 255, k) << 8 | mul(c & 255, k);
   }

   static int pre(int argb) {
      int a = argb >>> 24;
      return a == 255 ? argb : a << 24 | mul(argb >> 16 & 255, a) << 16 | mul(argb >> 8 & 255, a) << 8 | mul(argb & 255, a);
   }

   static int plain(int pre) {
      int a = pre >>> 24;
      if (a == 255 || a == 0) {
         return a == 0 ? 0 : pre;
      }

      int h = a >> 1;
      return a << 24 | Math.min(255, ((pre >> 16 & 255) * 255 + h) / a) << 16 | Math.min(255, ((pre >> 8 & 255) * 255 + h) / a) << 8 | Math.min(255, ((pre & 255) * 255 + h) / a);
   }

   static int lerp(int a, int b, int k) {
      int i = 255 - k;
      return Math.min(255, mul(a >>> 24, i) + mul(b >>> 24, k)) << 24 | Math.min(255, mul(a >> 16 & 255, i) + mul(b >> 16 & 255, k)) << 16
         | Math.min(255, mul(a >> 8 & 255, i) + mul(b >> 8 & 255, k)) << 8 | Math.min(255, mul(a & 255, i) + mul(b & 255, k));
   }

   /** @param atop only where there is something already; how clear it is stays */
   static int one(int under, int over, Mode mode, boolean atop) {
      int as = over >>> 24;
      if (as == 0) {
         return under;
      }

      int ab = under >>> 24;
      if (ab == 0) {
         return atop ? under : over;
      }

      int is = 255 - as;
      if (mode == Mode.NORMAL) {
         if (!atop) {
            return as == 255 ? over : Math.min(255, as + mul(ab, is)) << 24 | Math.min(255, (over >> 16 & 255) + mul(under >> 16 & 255, is)) << 16
               | Math.min(255, (over >> 8 & 255) + mul(under >> 8 & 255, is)) << 8 | Math.min(255, (over & 255) + mul(under & 255, is));
         }

         return ab << 24 | Math.min(ab, mul(over >> 16 & 255, ab) + mul(under >> 16 & 255, is)) << 16
            | Math.min(ab, mul(over >> 8 & 255, ab) + mul(under >> 8 & 255, is)) << 8 | Math.min(ab, mul(over & 255, ab) + mul(under & 255, is));
      }

      int s = plain(over);
      int b = plain(under);
      int m = mode.ordinal() >= Mode.HUE.ordinal() ? tint(b, s, mode) : part(b >> 16 & 255, s >> 16 & 255, mode) << 16 | part(b >> 8 & 255, s >> 8 & 255, mode) << 8 | part(b & 255, s & 255, mode);
      int both = mul(as, ab);
      int onlyB = ab - both;
      int onlyS = atop ? 0 : as - both;
      int a = both + onlyB + onlyS;
      int out = a << 24;
      for (int sh = 16; sh >= 0; sh -= 8) {
         out |= Math.min(a, (both * (m >> sh & 255) + onlyB * (b >> sh & 255) + onlyS * (s >> sh & 255) + 127) / 255) << sh;
      }

      return out;
   }

   private static int part(int b, int s, Mode mode) {
      switch (mode) {
         case MULTIPLY:
            return mul(b, s);
         case SCREEN:
            return 255 - mul(255 - b, 255 - s);
         case OVERLAY:
            return hard(s, b);
         case DARKEN:
            return Math.min(b, s);
         case LIGHTEN:
            return Math.max(b, s);
         case DODGE:
            return b == 0 ? 0 : s == 255 ? 255 : Math.min(255, b * 255 / (255 - s));
         case BURN:
            return b == 255 ? 255 : s == 0 ? 0 : 255 - Math.min(255, (255 - b) * 255 / s);
         case HARD:
            return hard(b, s);
         case SOFT: {
            float x = b / 255.0F;
            float y = s / 255.0F;
            float d = x <= 0.25F ? ((16.0F * x - 12.0F) * x + 4.0F) * x : (float)Math.sqrt(x);
            return clamp((y <= 0.5F ? x - (1.0F - 2.0F * y) * x * (1.0F - x) : x + (2.0F * y - 1.0F) * (d - x)) * 255.0F);
         }

         case ADD:
            return Math.min(255, b + s);
         case SUBTRACT:
            return Math.max(0, b - s);
         case DIFFERENCE:
            return Math.abs(b - s);
         case EXCLUSION:
            return b + s - 2 * mul(b, s);
         case DIVIDE:
            return s == 0 ? 255 : Math.min(255, b * 255 / s);
         case VIVID:
            return s < 128 ? part(b, s * 2, Mode.BURN) : part(b, Math.min(255, (s - 128) * 2), Mode.DODGE);
         default:
            return s;
      }
   }

   private static int hard(int b, int s) {
      return s < 128 ? mul(b, s * 2) : 255 - mul(255 - b, 255 - Math.min(255, s * 2 - 255));
   }

   static int clamp(float v) {
      return v <= 0.0F ? 0 : v >= 255.0F ? 255 : (int)(v + 0.5F);
   }

   static float light(float r, float g, float b) {
      return 0.3F * r + 0.59F * g + 0.11F * b;
   }

   private static float spread(float[] c) {
      return Math.max(c[0], Math.max(c[1], c[2])) - Math.min(c[0], Math.min(c[1], c[2]));
   }

   private static float[] split(int c) {
      return new float[]{c >> 16 & 255, c >> 8 & 255, c & 255};
   }

   private static int lit(float[] c, float l) {
      float d = l - light(c[0], c[1], c[2]);
      float low = Math.min(c[0], Math.min(c[1], c[2])) + d;
      float high = Math.max(c[0], Math.max(c[1], c[2])) + d;
      int out = 0;
      for (int i = 0; i < 3; i++) {
         float v = c[i] + d;
         if (low < 0.0F) {
            v = l + (v - l) * l / (l - low);
         }

         if (high > 255.0F) {
            v = l + (v - l) * (255.0F - l) / (high - l);
         }

         out = out << 8 | clamp(v);
      }

      return out;
   }

   private static float[] spread(float[] c, float to) {
      float low = Math.min(c[0], Math.min(c[1], c[2]));
      float has = spread(c);
      for (int i = 0; i < 3; i++) {
         c[i] = has <= 0.0F ? 0.0F : (c[i] - low) * to / has;
      }

      return c;
   }

   private static int tint(int b, int s, Mode mode) {
      float[] cb = split(b);
      float[] cs = split(s);
      float lb = light(cb[0], cb[1], cb[2]);
      switch (mode) {
         case HUE:
            return lit(spread(cs, spread(cb)), lb);
         case SATURATION:
            return lit(spread(cb, spread(cs)), lb);
         case COLOR:
            return lit(cs, lb);
         default:
            return lit(cb, light(cs[0], cs[1], cs[2]));
      }
   }

   /** A row of a layer over a row of the picture. */
   static void row(int[] under, int at, int[] over, int from, int n, int opacity, Mode mode, boolean atop) {
      boolean plain = mode == Mode.NORMAL && !atop;
      for (int i = 0; i < n; i++) {
         int s = over[from + i];
         if (s >>> 24 == 0) {
            continue;
         }

         if (opacity < 255) {
            s = scale(s, opacity);
         }

         under[at + i] = plain && s >>> 24 == 255 ? s : one(under[at + i], s, mode, atop);
      }
   }
}
