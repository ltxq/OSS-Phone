package dev.ossphone.draw;

/** What an area is filled with. */
enum Tone {
   FULL("Solid"), DOTS("Dots"), LINES("Lines"), CROSS("Crossed Lines"), GRID("Grid"), CHECKS("Checks"), SAND("Sand"), BRICKS("Bricks"), WAVES("Waves");

   final String title;

   Tone(String title) {
      this.title = title;
   }

   private static float edge(float v) {
      return Math.max(0.0F, Math.min(1.0F, v + 0.5F));
   }

   /** Near to the middle of every line, in pixels. */
   private static float line(float v, float size) {
      float m = v - (float)Math.floor(v / size) * size;
      return Math.min(m, size - m);
   }

   /** 0 to 1. @param s how far it is from one to the next */
   float at(int x, int y, float s) {
      float u = (x + y) * 0.70711F;
      float v = (x - y) * 0.70711F;
      switch (this) {
         case DOTS:
            return edge(s * 0.3F - (float)Math.hypot(line(u, s), line(v, s)));
         case LINES:
            return edge(s * 0.2F - line(u, s));
         case CROSS:
            return edge(s * 0.13F - Math.min(line(u, s), line(v, s)));
         case GRID:
            return edge(s * 0.08F + 0.4F - Math.min(line(x, s), line(y, s)));
         case CHECKS:
            return (Math.floor(x / s) + Math.floor(y / s)) % 2.0 == 0.0 ? 1.0F : 0.0F;
         case SAND:
            return Grain.SAND.noise()[(y & 255) << 8 | x & 255] > 0.35F + s * 0.012F ? 1.0F : 0.0F;
         case BRICKS: {
            float shift = Math.floor(y / s) % 2.0 == 0.0 ? 0.0F : s;
            return edge(Math.min(line(y, s), line(x + shift, s * 2.0F)) - s * 0.07F);
         }

         case WAVES:
            return edge(s * 0.14F - line(y + (float)Math.sin(x * 6.2832F / (s * 2.0F)) * s * 0.3F, s));
         default:
            return 1.0F;
      }
   }
}
