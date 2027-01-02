package dev.ossphone.draw;

import java.awt.geom.AffineTransform;

/** What is written on a layer, as long as nobody has drawn on it: it can be written anew. Never changed, only replaced. */
final class Words {
   String text = "";
   int face;
   boolean thick;
   int rim;
   int color;
   int second;
   boolean smooth = true;
   /** Its corners on the picture, clockwise from the top left. */
   float[][] at;

   /** The same on a picture that was made larger, turned or cut. */
   Words put(AffineTransform t) {
      Words w = new Words();
      w.text = this.text;
      w.face = this.face;
      w.thick = this.thick;
      w.rim = this.rim;
      w.color = this.color;
      w.second = this.second;
      w.smooth = this.smooth;
      w.at = new float[4][2];
      for (int i = 0; i < 4; i++) {
         t.transform(this.at[i], 0, w.at[i], 0, 1);
      }

      return w;
   }

   /** What comes from a file may be anything. */
   boolean fine() {
      if (this.text == null || this.text.isBlank() || this.at == null || this.at.length != 4 || this.face < 0 || this.face >= Faces.NAMES.size()) {
         return false;
      }

      for (float[] p : this.at) {
         if (p == null || p.length != 2 || !(Math.abs(p[0]) < 1.0E6F) || !(Math.abs(p[1]) < 1.0E6F)) {
            return false;
         }
      }

      this.rim = Math.max(0, Math.min(2, this.rim));
      return true;
   }
}
