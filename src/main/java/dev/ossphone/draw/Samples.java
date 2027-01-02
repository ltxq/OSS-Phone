package dev.ossphone.draw;

import dev.ossphone.os.Aside;
import dev.ossphone.os.Ui;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** A stroke with each brush, drawn by the brush itself, for the brush box. */
final class Samples {
   static final int W = 300;
   static final int H = 64;
   private static final Map<String, BufferedImage> DONE = new HashMap<>();
   private static final Set<String> ASKED = new HashSet<>();
   private static int rev;

   private Samples() {
   }

   static synchronized int rev() {
      return rev;
   }

   /** Null until it is drawn. */
   static synchronized BufferedImage of(Brush b) {
      boolean dark = Ui.dark();
      String key = b.name + dark;
      BufferedImage img = DONE.get(key);
      if (img == null && ASKED.add(key)) {
         Aside.later(() -> {
            BufferedImage made;
            try {
               made = make(b, dark);
            } catch (RuntimeException e) {
               Book.LOGGER.warn("OSS Phone: no sample of {}", b.name, e);
               made = Layer.picture(W, H);
            }

            synchronized (Samples.class) {
               DONE.put(key, made);
               rev++;
            }

            return null;
         });
      }

      return img;
   }

   static synchronized void forget() {
      DONE.clear();
      ASKED.clear();
   }

   static BufferedImage make(Brush b, boolean dark) {
      Sheet s = new Sheet(W, H, 0);
      s.layers.add(new Layer(W, H, ""));
      int color = b.tip == Brush.Tip.STAMP || b.group == Brush.Group.LIGHT ? 0x2F86FF : dark ? 0xF0F1F5 : 0x24262D;
      if (b.group == Brush.Group.NATURE && (b.stamp.equals("grass") || b.stamp.equals("leaf"))) {
         color = 0x3FA650;
      } else if (b.group == Brush.Group.NATURE && (b.stamp.equals("petal") || b.stamp.equals("flower"))) {
         color = 0xFF7FAE;
      } else if (b.name.equals("Hearts")) {
         color = 0xFF4F72;
      } else if (b.name.equals("Stars") || b.name.equals("Sparkles")) {
         color = 0xFFB52E;
      }

      if (!b.paints()) {
         // Something to work on.
         int[] px = s.now().px();
         int[] c = {0xFF2F86FF, 0xFFFFC23A, 0xFFEF5A86, 0xFF35C48B};
         for (int i = 0; i < px.length; i++) {
            px[i] = c[(i % W / 15 + (b.act == Brush.Act.MOSAIC ? i / W / 9 : 0)) % 4];
         }
      }

      float size = b.act == Brush.Act.PIXEL ? 5.0F : b.paints() ? Math.min(b.tip == Brush.Tip.STAMP ? 30.0F : b.tip == Brush.Tip.SPRAY ? 46.0F : 24.0F, b.size) : 44.0F;
      Stroke k = new Stroke(s, b, new Guide(), size, 1.0F, color, false, 3L);
      k.down(24.0F, 40.0F);
      for (int i = 1; i <= 50; i++) {
         double t = i / 50.0;
         k.move((float)(24.0 + 252.0 * t), (float)(32.0 + Math.cos(t * Math.PI * 2.0) * 9.0 * (b.paints() ? 1.0 : 1.4)), 1.0F);
      }

      k.up(1.0F);
      return s.now().image();
   }
}
