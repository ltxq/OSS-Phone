package dev.ossphone.draw;

import java.util.Arrays;

/** What goes around everything on a layer, and along with it: a line, a shadow, a glow. Never changed, only replaced. */
final class Style {
   boolean line;
   int lineSize = 6;
   int lineColor = 0xFFFFFF;
   boolean shadow;
   int shadowFar = 12;
   int shadowAngle = 45;
   int shadowSoft = 12;
   int shadowColor;
   int shadowMuch = 55;
   boolean glow;
   int glowSize = 24;
   int glowColor = 0xFFE27A;
   int glowMuch = 90;

   Style copy() {
      Style s = new Style();
      s.line = this.line;
      s.lineSize = this.lineSize;
      s.lineColor = this.lineColor;
      s.shadow = this.shadow;
      s.shadowFar = this.shadowFar;
      s.shadowAngle = this.shadowAngle;
      s.shadowSoft = this.shadowSoft;
      s.shadowColor = this.shadowColor;
      s.shadowMuch = this.shadowMuch;
      s.glow = this.glow;
      s.glowSize = this.glowSize;
      s.glowColor = this.glowColor;
      s.glowMuch = this.glowMuch;
      return s;
   }

   /** What comes from a file may be anything. */
   void tidy() {
      this.lineSize = Math.max(1, Math.min(60, this.lineSize));
      this.shadowFar = Math.max(0, Math.min(100, this.shadowFar));
      this.shadowSoft = Math.max(0, Math.min(80, this.shadowSoft));
      this.shadowMuch = Math.max(0, Math.min(100, this.shadowMuch));
      this.glowSize = Math.max(1, Math.min(100, this.glowSize));
      this.glowMuch = Math.max(0, Math.min(100, this.glowMuch));
   }

   boolean any() {
      return this.line || this.shadow || this.glow;
   }

   /** How far from what is drawn it can be seen. */
   int reach() {
      int r = this.line ? this.lineSize + 2 : 0;
      r = Math.max(r, this.shadow ? this.shadowFar + this.shadowSoft * 2 + 2 : 0);
      return Math.max(r, this.glow ? this.glowSize * 2 + 2 : 0);
   }

   /** Makes what lies around a layer anew, in a part of the picture. */
   void draw(Layer of, Layer to, Area part) {
      int far = this.reach();
      Area in = new Area(part.x0 - far, part.y0 - far, part.x1 + far, part.y1 + far).in(of.w, of.h);
      int w = in.x1 - in.x0;
      int h = in.y1 - in.y0;
      byte[] has = new byte[w * h];
      boolean any = false;
      Layer.Held b = of.read();
      Layer m = of.look.mask;
      for (int y = Math.max(in.y0, b.y()); y < Math.min(in.y1, b.y() + b.h()); y++) {
         for (int x = Math.max(in.x0, b.x()); x < Math.min(in.x1, b.x() + b.w()); x++) {
            int a = b.px()[(y - b.y()) * b.w() + x - b.x()] >>> 24;
            if (a != 0) {
               a = m == null ? a : Blend.mul(a, 255 - (m.at(x, y) >>> 24));
               has[(y - in.y0) * w + x - in.x0] = (byte)a;
               any |= a != 0;
            }
         }
      }

      int pw = part.x1 - part.x0;
      int[] row = new int[pw];
      byte[] dark = any && this.shadow ? Flood.soft(has, w, h, (this.shadowSoft + 1) / 2) : null;
      byte[] light = any && this.glow ? Flood.soft(Flood.round(has, w, h, this.glowSize * 0.35F), w, h, (this.glowSize + 2) / 3) : null;
      byte[] rim = any && this.line ? Flood.round(has, w, h, this.lineSize) : null;
      int dx = (int)Math.round(Math.cos(Math.toRadians(this.shadowAngle)) * this.shadowFar);
      int dy = (int)Math.round(Math.sin(Math.toRadians(this.shadowAngle)) * this.shadowFar);
      int[] px = to.px();
      for (int y = part.y0; y < part.y1; y++) {
         Arrays.fill(row, 0);
         if (any) {
            int at = (y - in.y0) * w + part.x0 - in.x0;
            if (dark != null && y - dy >= in.y0 && y - dy < in.y1) {
               for (int x = 0; x < pw; x++) {
                  int from = part.x0 + x - dx - in.x0;
                  if (from >= 0 && from < w) {
                     row[x] = ink(dark[(y - dy - in.y0) * w + from] & 255, this.shadowMuch, this.shadowColor);
                  }
               }
            }

            for (int x = 0; x < pw; x++) {
               if (light != null) {
                  row[x] = Blend.one(row[x], ink(light[at + x] & 255, this.glowMuch, this.glowColor), Blend.Mode.NORMAL, false);
               }

               if (rim != null) {
                  row[x] = Blend.one(row[x], ink(rim[at + x] & 255, 100, this.lineColor), Blend.Mode.NORMAL, false);
               }
            }
         }

         System.arraycopy(row, 0, px, y * to.w + part.x0, pw);
      }

      to.rev++;
   }

   private static int ink(int a, int much, int color) {
      return a == 0 ? 0 : Blend.pre(a * much / 100 << 24 | color & 0xFFFFFF);
   }
}
