package dev.ossphone.draw;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

/** Colors by what they are called, and those that go well with one. */
final class Tints {
   static final String[] WAYS = {"Opposite", "Neighbors", "Three", "Split", "Light and Dark"};

   private Tints() {
   }

   /** #FF8800, F80, 255,136,0 or rgb(255 136 0); -1 if it is none of these. */
   static int read(String s) {
      String t = s.strip().toLowerCase(java.util.Locale.ROOT).replace("#", "").replace("0x", "");
      if (t.matches("[0-9a-f]{6}")) {
         return Integer.parseInt(t, 16);
      } else if (t.matches("[0-9a-f]{3}")) {
         int v = Integer.parseInt(t, 16);
         return (v >> 8) * 0x110000 | (v >> 4 & 15) * 0x1100 | (v & 15) * 0x11;
      }

      t = t.replaceAll("^rgb\\s*\\(|\\)$", "").strip();
      if (!t.matches("\\d{1,3}[\\s,;]+\\d{1,3}[\\s,;]+\\d{1,3}")) {
         return -1;
      }

      int c = 0;
      for (String p : t.split("[\\s,;]+")) {
         int v = Integer.parseInt(p);
         if (v > 255) {
            return -1;
         }

         c = c << 8 | v;
      }

      return c;
   }

   private static int turned(float[] q, float by) {
      return Color.HSBtoRGB(q[0] + by / 360.0F, q[1], q[2]) & 0xFFFFFF;
   }

   static List<Integer> with(int c, int way) {
      float[] q = Color.RGBtoHSB(c >> 16 & 255, c >> 8 & 255, c & 255, null);
      float[] by = switch (way) {
         case 0 -> new float[]{0, 180};
         case 1 -> new float[]{-60, -30, 0, 30, 60};
         case 2 -> new float[]{0, 120, 240};
         case 3 -> new float[]{0, 150, 210};
         default -> new float[0];
      };
      List<Integer> all = new ArrayList<>();
      if (by.length == 0) {
         for (int i = -4; i <= 5; i++) {
            // Toward white and toward black, as paint would be mixed.
            int to = i > 0 ? 255 : 0;
            float k = Math.abs(i) / (i > 0 ? 6.0F : 5.0F);
            int v = 0;
            for (int p = 16; p >= 0; p -= 8) {
               int a = c >> p & 255;
               v |= Blend.clamp(a + (to - a) * k) << p;
            }

            all.add(v);
         }

         return all;
      }

      for (float b : by) {
         all.add(b == 0.0F ? c : turned(q, b));
         all.add(Color.HSBtoRGB(q[0] + b / 360.0F, q[1] * 0.45F, Math.min(1.0F, q[2] * 0.5F + 0.5F)) & 0xFFFFFF);
      }

      return all;
   }
}
