package dev.ossphone.os;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.geom.Rectangle2D;
import java.util.function.Consumer;

/** Asks for one line of text, over whatever app is open. */
final class Ask {
   private static final float W = 420.0F;
   private static final float H = 206.0F;
   private final String title;
   private final String hint;
   private final Consumer<String> done;
   private final TextEdit text;
   private float x;
   private float y;

   Ask(String title, String hint, String now, int longest, Consumer<String> done) {
      this.title = title;
      this.hint = hint;
      this.done = done;
      this.text = new TextEdit(now, longest);
      this.text.key(Keys.ALL);
   }

   void draw(Graphics2D g, PhoneOS os, float areaW, float areaH) {
      this.x = (areaW - W) * 0.5F;
      this.y = areaH > areaW ? 300.0F : (areaH - H) * 0.5F;
      g.setColor(new Color(0, 0, 0, 110));
      g.fill(new Rectangle2D.Float(0.0F, 0.0F, areaW, areaH));
      g.setColor(Ui.shade(0xFFF9F9FB, 0xFF2A2A2D));
      g.fill(Ui.round(this.x, this.y, W, H, 24.0F));
      Font tf = os.fonts.semibold(22.0F);
      Ui.center(g, tf, Ui.LABEL, Ui.fit(g, tf, this.title, W - 40.0F), this.x + W * 0.5F, this.y + 44.0F);
      g.setColor(Ui.FILL);
      g.fill(Ui.round(this.x + 22.0F, this.y + 66.0F, W - 44.0F, 52.0F, 13.0F));
      this.text.line(g, os.fonts.thai(21.0F), Ui.LABEL, Ui.BLUE, this.hint, this.x + 38.0F, this.y + 100.0F, W - 76.0F, true);
      g.setColor(Ui.SEPARATOR);
      g.fill(new Rectangle2D.Float(this.x, this.y + H - 60.0F, W, 1.0F));
      g.fill(new Rectangle2D.Float(this.x + W * 0.5F, this.y + H - 60.0F, 1.0F, 60.0F));
      Ui.center(g, os.fonts.regular(21.0F), Ui.BLUE, "Cancel", this.x + W * 0.25F, this.y + H - 22.0F);
      Ui.center(g, os.fonts.semibold(21.0F), Ui.BLUE, "Done", this.x + W * 0.75F, this.y + H - 22.0F);
   }

   /** True when it is over. */
   boolean press(float px, float py) {
      if (px < this.x || px > this.x + W || py < this.y || py > this.y + H) {
         return true;
      } else if (py > this.y + H - 60.0F) {
         if (px > this.x + W * 0.5F) {
            this.finish();
         }

         return true;
      } else if (py > this.y + 60.0F && py < this.y + 124.0F) {
         this.text.pressLine(px);
      }

      return false;
   }

   void typed(String more) {
      this.text.insert(more.replaceAll("\\R", " "));
   }

   /** True when it is over. */
   boolean key(int key) {
      if (Keys.enter(key)) {
         this.finish();
         return true;
      }

      this.text.key(key);
      return false;
   }

   private void finish() {
      this.done.accept(this.text.text().strip());
   }

   int stateHash() {
      return this.text.hashCode() * 31 + (int)(System.currentTimeMillis() / 530L);
   }
}
