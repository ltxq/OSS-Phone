package dev.ossphone.draw;

import dev.ossphone.os.Ui;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/** The page on which a color is chosen: by eye, by its numbers, from before, and what goes well with it. */
final class ColorPage {
   private static final String[][] PALETTES = {
      {"Basic", "000000 3C3F46 7A7E88 B9BDC6 FFFFFF E53935 F4511E FB8C00 FDD835 C0CA33 43A047 00897B 00ACC1 1E88E5 3949AB 5E35B1 8E24AA D81B60 6D4C41 A1887F"},
      {"Skin and Hair", "FFE9DC FFDCC7 FBCBB0 F2B793 E4A07A CF8660 B06C49 8F5236 6F3E29 4D2A1C 2A1A15 5B3A29 8B5A33 B98045 DDB271 F2D9A0 B03A2E 7F8C9B D9DEE6 F49AC1"},
      {"Pastel", "FFC9D6 FFD9C2 FFEFB8 E4F4BE C4EFCB BDEBE4 C1E3FA CAD2FB DDCDF8 F4CDEF F7F2E8 E8DCCB D3E0DC CDD6E8 E9CFD8 FFF7D6 DFF5FF EBDDFF FFE3F1 E6E8EF"},
      {"Bright", "FF0055 FF2D2D FF6A00 FFB300 FFE600 B6FF00 3DFF2E 00FF95 00F0FF 00A2FF 2E4BFF 7A2BFF C400FF FF00C8 FF5CA8 FFFFFF 101018 FFF35C 5CFFC9 5CB8FF"},
      {"Earth", "2F2A25 4B3F33 6B5744 8C7355 AE946F CFB892 E8DABF 3E4A32 586B42 7B8F58 A4B37C 2F4B4A 4B7170 7FA3A0 6B2E22 93442E B9653F D78E5B EBBF8E 9A9386"},
      {"Minecraft", "F9FFFE F9801D C74EBD 3AB3DA FED83D 80C71F F38BAA 474F52 9D9D97 169C9C 8932B8 3C44AA 835432 5E7C16 B02E26 1D1D21 7FB238 976D4D 707070 4AEDD9"}};

   private final Panels p;
   private final Editor e;
   private int palette;
   private int way;
   private boolean byRgb = true;
   private float hue;
   private float sat;
   private float bri;
   private BufferedImage field;
   private float fieldHue = -1.0F;

   ColorPage(Panels p) {
      this.p = p;
      this.e = p.e;
   }

   private void fromHsb() {
      this.e.color(Color.HSBtoRGB(this.hue, this.sat, this.bri));
   }

   private void read() {
      int c = this.e.kept.color;
      if ((Color.HSBtoRGB(this.hue, this.sat, this.bri) & 0xFFFFFF) != c) {
         float[] q = Color.RGBtoHSB(c >> 16 & 255, c >> 8 & 255, c & 255, null);
         // Black and grey have no color of their own: what was chosen stays.
         this.hue = q[1] > 0.0F && q[2] > 0.0F ? q[0] : this.hue;
         this.sat = q[2] > 0.0F ? q[1] : this.sat;
         this.bri = q[2];
      }
   }

   private void field() {
      if (this.field != null && this.fieldHue == this.hue) {
         return;
      }

      this.fieldHue = this.hue;
      this.field = this.field == null ? new BufferedImage(96, 64, BufferedImage.TYPE_INT_RGB) : this.field;
      int pure = Color.HSBtoRGB(this.hue, 1.0F, 1.0F);
      for (int i = 0; i < 64; i++) {
         for (int k = 0; k < 96; k++) {
            float s = k / 95.0F;
            float b = 1.0F - i / 63.0F;
            int rgb = 0;
            for (int q = 16; q >= 0; q -= 8) {
               rgb |= Blend.clamp((255.0F + ((pure >> q & 255) - 255.0F) * s) * b) << q;
            }

            this.field.setRGB(k, i, rgb);
         }
      }
   }

   float draw(Graphics2D g, float y) {
      this.read();
      this.field();
      float w = this.p.w;
      float fw = w - 42.0F;
      int high = this.p.docked() ? 132 : 180;
      Shape clip = g.getClip();
      g.clip(Ui.round(21, y, fw, high, 14));
      Object hint = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      g.drawImage(this.field, 21, Math.round(y), Math.round(fw), high, null);
      g.setClip(clip);
      this.dot(g, 21 + this.sat * fw, y + (1.0F - this.bri) * high, new Color(this.e.kept.color));
      this.p.touch.grab(21, y, fw, high, 0, (fx, fy) -> {
         this.sat = Math.max(0.0F, Math.min(1.0F, fx));
         this.bri = 1.0F - Math.max(0.0F, Math.min(1.0F, fy));
         this.fromHsb();
      }, null);
      y += high + 14.0F;
      g.clip(Ui.round(21, y, fw, 24, 12));
      for (int i = 0; i < 60; i++) {
         g.setColor(Color.getHSBColor((i + 0.5F) / 60.0F, 1.0F, 1.0F));
         g.fill(new Rectangle2D.Float(21 + fw * i / 60.0F, y, fw / 60.0F + 1.0F, 24));
      }

      g.setClip(clip);
      this.dot(g, 21 + this.hue * fw, y + 12, Color.getHSBColor(this.hue, 1.0F, 1.0F));
      this.p.touch.grab(13, y - 6, fw + 16, 36, 8, (fx, fy) -> {
         this.hue = Math.max(0.0F, Math.min(0.9999F, fx));
         if (this.sat <= 0.0F || this.bri <= 0.0F) {
            this.sat = Math.max(this.sat, 0.8F);
            this.bri = Math.max(this.bri, 0.9F);
         }

         this.fromHsb();
      }, null);
      if (hint != null) {
         g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, hint);
      }

      y = this.numbers(g, y + 38.0F);
      y = this.sliders(g, y);
      y = this.history(g, y + 8.0F);
      y = this.matching(g, y + 4.0F);
      return this.palettes(g, y + 6.0F);
   }

   /** The color and the other one, and what they are as HEX and RGB: touched, they can be typed. */
   private float numbers(Graphics2D g, float y) {
      float fw = this.p.w - 42.0F;
      int c = this.e.kept.color;
      float s = Math.min(74.0F, (fw - 120.0F) / 2.0F);
      this.p.swatch(g, 21, y, s, 44, c, false);
      this.p.swatch(g, 29 + s, y, s, 44, this.e.kept.second, false);
      this.p.touch.tap(29 + s, y, s, 44, this.e::swapColors);
      float kx = 37 + s * 2.0F;
      float kw = (this.p.w - 21 - kx - 8.0F) / 2.0F;
      this.p.key(g, kx, y, kw, Marks.SWAP, null, this.e::swapColors);
      this.p.key(g, kx + kw + 8.0F, y, kw, Marks.PICK, null, () -> {
         this.p.close();
         this.e.take(Editor.Tool.PICK);
      });
      y += 54.0F;
      String hex = String.format("#%06X", c);
      float copy = 48.0F;
      this.field(g, 21, y, fw - copy - 8.0F, "HEX", hex, () -> this.p.os.ask("Color", "FF8800 or 255, 136, 0", hex.substring(1), t -> {
         int v = Tints.read(t);
         if (v >= 0) {
            this.e.color(v);
            this.e.kept.used(v);
         } else if (!t.isBlank()) {
            this.p.os.undo("This is not a color", null);
         }
      }));
      this.p.key(g, this.p.w - 21 - copy, y, copy, dev.ossphone.os.Icons.COPY, null, () -> {
         dev.ossphone.os.Device.get().copy(hex);
         this.p.os.undo("Copied", null);
      });
      y += 52.0F;
      float cw = (fw - 16.0F) / 3.0F;
      String[] names = {"R", "G", "B"};
      for (int i = 0; i < 3; i++) {
         int shift = 16 - i * 8;
         int v = c >> shift & 255;
         this.field(g, 21 + i * (cw + 8.0F), y, cw, names[i], Integer.toString(v), () -> this.p.os.ask("Color", "0 to 255", Integer.toString(v), t -> {
            if (t.strip().matches("\\d{1,3}") && Integer.parseInt(t.strip()) < 256) {
               int to = this.e.kept.color & ~(255 << shift) | Integer.parseInt(t.strip()) << shift;
               this.e.color(to);
               this.e.kept.used(to);
            } else if (Tints.read(t) >= 0) {
               // All three at once do as well.
               this.e.color(Tints.read(t));
            } else if (!t.isBlank()) {
               this.p.os.undo("This is not a color", null);
            }
         }));
      }

      return y + 54.0F;
   }

   private void field(Graphics2D g, float x, float y, float w, String name, String value, Runnable action) {
      g.setColor(Ui.SEPARATOR);
      g.fill(Ui.round(x, y, w, 44, 11));
      g.setColor(Ui.RAISED);
      g.fill(Ui.round(x + 1.5F, y + 1.5F, w - 3, 41, 10));
      Ui.text(g, this.p.os.fonts.semibold(14.0F), Ui.SECONDARY, name, x + 12, y + 27);
      Ui.right(g, this.p.os.fonts.semibold(18.0F), Ui.LABEL, value, x + w - 12, y + 28.5F);
      this.p.touch.tap(x, y, w, 44, action);
   }

   private float sliders(Graphics2D g, float y) {
      y = this.p.pills(g, y, new String[]{"RGB", "HSB"}, this.byRgb ? 0 : 1, i -> this.byRgb = i == 0) - 4.0F;
      if (this.byRgb) {
         String[] names = {"Red", "Green", "Blue"};
         for (int i = 0; i < 3; i++) {
            int s = 16 - i * 8;
            y = this.p.knob(g, y, names[i], 0.0F, 255.0F, false, () -> (float)(this.e.kept.color >> s & 255), v -> this.e.color(this.e.kept.color & ~(255 << s) | Math.round(v) << s), () -> Integer.toString(this.e.kept.color >> s & 255)) - 8.0F;
         }

         return y;
      }

      y = this.p.knob(g, y, "Hue", 0.0F, 0.9999F, false, () -> this.hue, v -> {
         this.hue = v;
         this.fromHsb();
      }, () -> Math.round(this.hue * 360.0F) + "°") - 8.0F;
      y = this.p.knob(g, y, "Saturation", 0.0F, 1.0F, false, () -> this.sat, v -> {
         this.sat = v;
         this.fromHsb();
      }, () -> Panels.part(this.sat)) - 8.0F;
      return this.p.knob(g, y, "Brightness", 0.0F, 1.0F, false, () -> this.bri, v -> {
         this.bri = v;
         this.fromHsb();
      }, () -> Panels.part(this.bri)) - 8.0F;
   }

   private float history(Graphics2D g, float y) {
      List<Integer> before = this.e.kept.recent;
      float at = y;
      y = this.p.caption(g, "Color History", y);
      if (before.isEmpty()) {
         Ui.text(g, this.p.os.fonts.regular(15.0F), Ui.SECONDARY, "Colors you draw with are kept here", 22, y + 18);
         return y + 30.0F;
      }

      Ui.right(g, this.p.os.fonts.semibold(15.0F), Editor.ACCENT, "Clear", this.p.w - 22, at + 20);
      this.p.touch.tap(this.p.w - 110, at - 4, 110, 32, () -> {
         List<Integer> was = new ArrayList<>(before);
         before.clear();
         this.p.os.undo("History cleared", () -> before.addAll(was));
      });
      return this.p.swatches(g, y, new ArrayList<>(before), null);
   }

   private float matching(Graphics2D g, float y) {
      y = this.p.caption(g, "Goes Well with It", y);
      y = this.p.pills(g, y, Tints.WAYS, this.way, i -> this.way = i);
      return this.p.swatches(g, y, Tints.with(this.base(), this.way), null);
   }

   private int base = -1;
   private int shown = -1;

   /** One of those that go well with a color can be taken without all of them changing. */
   private int base() {
      int c = this.e.kept.color;
      if (c != this.shown) {
         if (this.base < 0 || !Tints.with(this.base, this.way).contains(c)) {
            this.base = c;
         }

         this.shown = c;
      }

      return this.base;
   }

   private float palettes(Graphics2D g, float y) {
      String[] names = new String[PALETTES.length + 1];
      for (int i = 0; i < PALETTES.length; i++) {
         names[i] = PALETTES[i][0];
      }

      names[PALETTES.length] = "My Colors";
      y = this.p.pills(g, this.p.caption(g, "Palettes", y), names, this.palette, i -> this.palette = i);
      if (this.palette < PALETTES.length) {
         List<Integer> all = new ArrayList<>();
         for (String s : PALETTES[this.palette][1].split(" ")) {
            all.add(Integer.parseInt(s, 16));
         }

         return this.p.swatches(g, y, all, null);
      }

      return this.p.swatches(g, y, this.e.kept.mine, this.e.kept.mine) + 4.0F;
   }

   private void dot(Graphics2D g, float x, float y, Color c) {
      g.setColor(new Color(0, 0, 0, 70));
      g.fill(new Ellipse2D.Float(x - 14, y - 13, 28, 28));
      g.setColor(Color.WHITE);
      g.fill(new Ellipse2D.Float(x - 13, y - 13, 26, 26));
      g.setColor(c);
      g.fill(new Ellipse2D.Float(x - 10, y - 10, 20, 20));
   }
}
