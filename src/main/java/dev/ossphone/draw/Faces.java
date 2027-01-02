package dev.ossphone.draw;

import dev.ossphone.os.PhoneOS;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.List;

/** Words as a picture, in one of several kinds of letters. */
final class Faces {
   static final List<String> NAMES = List.of("Plain Letters", "Book Letters", "Typewriter", "Poster", "By Hand", "Comic Letters");
   /** What a computer may have for each, the first that is there. */
   private static final String[][] FAMILIES = {{}, {"Georgia", "Times New Roman", "Serif"}, {"Consolas", "Courier New", "Monospaced"}, {"Impact", "Arial Black"}, {"Segoe Script", "Bradley Hand ITC", "Ink Free", "Snell Roundhand"}, {"Comic Sans MS", "Chalkboard SE"}};
   private static final int TALL = 220;

   private Faces() {
   }

   private static Font font(PhoneOS os, int face, boolean bold, String text) {
      for (String name : FAMILIES[face]) {
         Font f = new Font(name, bold ? Font.BOLD : Font.PLAIN, 1).deriveFont((float)TALL);
         boolean there = name.equals("Serif") || name.equals("Monospaced") || !f.getFamily(java.util.Locale.ENGLISH).equals("Dialog");
         if (there && f.canDisplayUpTo(text) < 0) {
            return f;
         }
      }

      Font f = bold ? os.fonts.bold(TALL) : os.fonts.semibold(TALL);
      return f.canDisplayUpTo(text) < 0 ? f : os.fonts.thai(TALL).canDisplayUpTo(text) < 0 ? os.fonts.thai(TALL) : new Font(Font.DIALOG, bold ? Font.BOLD : Font.PLAIN, TALL);
   }

   /** @param rim 0 none, 1 thin, 2 wide: a line around it in the second color */
   static BufferedImage write(PhoneOS os, String text, int face, boolean bold, int rim, int color, int second) {
      FontRenderContext how = new FontRenderContext(null, true, true);
      Font f = font(os, face, bold, text);
      Path2D all = new Path2D.Float();
      char[] c = text.toCharArray();
      GlyphVector v = f.layoutGlyphVector(how, c, 0, c.length, Font.LAYOUT_LEFT_TO_RIGHT);
      all.append(v.getOutline(), false);
      Rectangle2D r = all.getBounds2D();
      float line = rim == 0 ? 0.0F : rim == 1 ? 14.0F : 34.0F;
      // Letters that stand for nothing (only spaces, or only what has no outline) still get a place.
      double w = Math.max(8.0, r.getWidth()) + line + 6.0;
      double h = Math.max(8.0, r.getHeight()) + line + 6.0;
      double k = Math.min(1.0, 2200.0 / w);
      BufferedImage img = Layer.picture((int)Math.ceil(w * k), (int)Math.ceil(h * k));
      Graphics2D g = img.createGraphics();
      Floating.fine(g);
      AffineTransform t = AffineTransform.getScaleInstance(k, k);
      t.translate(-r.getX() + line * 0.5 + 3.0, -r.getY() + line * 0.5 + 3.0);
      Shape s = t.createTransformedShape(all);
      if (rim > 0) {
         g.setColor(new Color(second));
         g.setStroke(new BasicStroke((float)(line * k), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
         g.draw(s);
      }

      g.setColor(new Color(color));
      g.fill(s);
      g.dispose();
      return img;
   }
}
