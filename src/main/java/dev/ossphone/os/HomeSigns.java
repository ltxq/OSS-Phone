package dev.ossphone.os;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The symbols a player can put on an app's icon: our own drawings, 24 wide and high. */
final class HomeSigns {
   private static final Map<String, Path2D.Float> ALL = new LinkedHashMap<>();

   static {
      put("star", "M12 2L15 8.6L22.2 9.4L16.8 14.3L18.3 21.4L12 17.8L5.7 21.4L7.2 14.3L1.8 9.4L9 8.6Z");
      put("heart", "M12 21C12 21 2 14.5 2 8.2C2 5 4.4 3 7 3C9.2 3 11 4.3 12 6.2C13 4.3 14.8 3 17 3C19.6 3 22 5 22 8.2C22 14.5 12 21 12 21Z");
      put("moon", "M20 14.5C19.17 18.97 15.13 22.11 10.6 21.83C6.06 21.55 2.45 17.94 2.17 13.4C1.89 8.87 5.03 4.83 9.5 4C6.6 6.9 6.6 11.6 9.5 14.5C12.4 17.4 17.1 17.4 20 14.5Z");
      put("bolt", "M13.5 1.5L4 13.5L10.5 13.5L9 22.5L19 10L12.3 10Z");
      put("leaf", "M21 3C10 3 4 8 4 15C4 16.5 4.4 18 5 19L3 21L4.4 22.4L6.5 20C7.5 20.7 8.8 21 10 21C17.5 21 21 14 21 3Z");
      put("note", "M9 4L20 2L20 16.5C20.02 18.01 19.07 19.37 17.64 19.86C16.21 20.36 14.62 19.87 13.71 18.67C12.8 17.46 12.76 15.8 13.62 14.56C14.49 13.32 16.05 12.77 17.5 13.2L17.5 7L11.5 8.1L11.5 18.5C11.52 20.01 10.57 21.37 9.14 21.86C7.71 22.36 6.12 21.87 5.21 20.67C4.3 19.46 4.26 17.8 5.12 16.56C5.99 15.32 7.55 14.77 9 15.2Z");
      put("chat", "M12 3C17.8 3 22 6.6 22 11.2C22 15.8 17.8 19.4 12 19.4C10.8 19.4 9.7 19.3 8.7 19L4 21.5L5 17.3C3.1 15.8 2 13.7 2 11.2C2 6.6 6.2 3 12 3Z");
      put("home", "M12 2.5L1.5 11.5L4.5 11.5L4.5 21L10 21L10 15L14 15L14 21L19.5 21L19.5 11.5L22.5 11.5Z");
      put("flag", "M5 2L7 2L7 3.5L20 3.5L17 8.5L20 13.5L7 13.5L7 22L5 22Z");
      put("gem", "M6 3L18 3L22.5 9.5L12 22L1.5 9.5Z");
      put("drop", "M12 2C12 2 19.5 10 19.5 15C19.5 19.14 16.14 22.5 12 22.5C7.86 22.5 4.5 19.14 4.5 15C4.5 10 12 2 12 2Z");
      put("play", "M6 3L21 12L6 21Z");
      put("paw", "M12 11C15.3 11 18.5 14.7 18.5 18C18.5 20.2 16.8 21 15.2 21C13.9 21 13.2 20.4 12 20.4C10.8 20.4 10.1 21 8.8 21C7.2 21 5.5 20.2 5.5 18C5.5 14.7 8.7 11 12 11ZM4 8C5.22 8 6.2 9.21 6.2 10.7C6.2 12.19 5.22 13.4 4 13.4C2.78 13.4 1.8 12.19 1.8 10.7C1.8 9.21 2.78 8 4 8ZM20 8C21.22 8 22.2 9.21 22.2 10.7C22.2 12.19 21.22 13.4 20 13.4C18.78 13.4 17.8 12.19 17.8 10.7C17.8 9.21 18.78 8 20 8ZM8.5 2.5C9.77 2.5 10.8 3.84 10.8 5.5C10.8 7.16 9.77 8.5 8.5 8.5C7.23 8.5 6.2 7.16 6.2 5.5C6.2 3.84 7.23 2.5 8.5 2.5ZM15.5 2.5C16.77 2.5 17.8 3.84 17.8 5.5C17.8 7.16 16.77 8.5 15.5 8.5C14.23 8.5 13.2 7.16 13.2 5.5C13.2 3.84 14.23 2.5 15.5 2.5Z");
      put("cube", "M12 1.5L21.5 6.5L21.5 17.5L12 22.5L2.5 17.5L2.5 6.5ZM12 4L6 7.2L12 10.4L18 7.2Z");
   }

   static final List<String> NAMES = List.copyOf(ALL.keySet());

   private HomeSigns() {
   }

   /** Reads "M", "L", "C" and "Z" with numbers between them. */
   private static void put(String name, String shape) {
      Path2D.Float p = new Path2D.Float(Path2D.WIND_EVEN_ODD);
      for (String part : shape.split("(?=[MLCZ])")) {
         String[] s = part.substring(1).trim().split(" ");
         float[] n = new float[part.length() < 2 ? 0 : s.length];
         for (int i = 0; i < n.length; i++) {
            n[i] = Float.parseFloat(s[i]);
         }

         switch (part.charAt(0)) {
            case 'M' -> p.moveTo(n[0], n[1]);
            case 'L' -> p.lineTo(n[0], n[1]);
            case 'C' -> p.curveTo(n[0], n[1], n[2], n[3], n[4], n[5]);
            default -> p.closePath();
         }
      }

      ALL.put(name, p);
   }

   static void draw(Graphics2D g, String name, float x, float y, float size, Color c) {
      Path2D.Float p = ALL.get(name);
      if (p != null) {
         g.setColor(c);
         g.fill(new AffineTransform(size / 24.0, 0.0, 0.0, size / 24.0, x, y).createTransformedShape(p));
      }
   }
}
