package dev.ossphone.os;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.List;

/** What can be done with one thing: opened by holding it or with a right click. The phone draws it over the app. */
public final class Menu {
   private static final float ROW = 52.0F;
   private static final float MARGIN = 10.0F;

   private record Item(String label, Icons.Glyph glyph, boolean red, Runnable action) {
   }

   private final List<Item> items = new ArrayList<>();
   private float x;
   private float y;
   private float w = 232.0F;
   private boolean measured;
   private String[] faces;
   private String chosen;
   private java.util.function.Consumer<String> put;
   private static final float FACES = 62.0F;
   private final long since = System.nanoTime();

   public Menu add(String label, Icons.Glyph glyph, Runnable action) {
      this.items.add(new Item(label, glyph, false, action));
      return this;
   }

   /** Only if it makes sense here. */
   public Menu add(boolean when, String label, Icons.Glyph glyph, Runnable action) {
      return when ? this.add(label, glyph, action) : this;
   }

   /** Something that takes a thing away. */
   public Menu red(String label, Icons.Glyph glyph, Runnable action) {
      this.items.add(new Item(label, glyph, true, action));
      return this;
   }

   /** A row of emoji above the rest. */
   public Menu faces(String[] all, String now, java.util.function.Consumer<String> then) {
      this.faces = all;
      this.chosen = now;
      this.put = then;
      this.w = all.length * 52.0F + 16.0F;
      return this;
   }

   private float top() {
      return this.faces == null ? 0.0F : FACES;
   }

   boolean isEmpty() {
      return this.items.isEmpty();
   }

   void place(float atX, float atY) {
      this.x = atX;
      this.y = atY;
      this.measured = false;
   }

   boolean moving() {
      return System.nanoTime() - this.since < 160_000_000L;
   }

   /** Does what was chosen; the menu is over either way. */
   void press(float px, float py) {
      if (this.faces != null && py >= this.y && py < this.y + FACES - 6.0F) {
         int f = (int)Math.floor((px - this.x - 8.0F) / 52.0F);
         if (f >= 0 && f < this.faces.length) {
            this.put.accept(this.faces[f]);
         }

         return;
      }

      int i = (int)Math.floor((py - this.y - this.top()) / ROW);
      if (px >= this.x && px <= this.x + this.w && i >= 0 && i < this.items.size()) {
         this.items.get(i).action.run();
      }
   }

   /** Which line, or which of the faces, is under the mouse. */
   int hover(float mx, float my) {
      if (this.faces != null && my >= this.y && my < this.y + FACES - 8.0F) {
         return 100 + (int)Math.floor((mx - this.x - 8.0F) / 52.0F);
      }

      return mx >= this.x && mx <= this.x + this.w ? 1000 + (int)Math.floor((my - this.y - this.top()) / ROW) : 0;
   }

   void draw(Graphics2D g, PhoneOS os, float areaW, float areaH, float mx, float my) {
      Font f = os.fonts.thai(20.0F);
      if (!this.measured) {
         this.measured = true;
         for (Item i : this.items) {
            this.w = Math.max(this.w, Math.min(360.0F, Ui.width(g, f, i.label) + 86.0F));
         }

         // Beside the finger, and all of it on the screen.
         float tall = this.items.size() * ROW + this.top();
         this.x = Math.max(MARGIN, Math.min(areaW - this.w - MARGIN, this.x - (this.x > areaW * 0.55F ? this.w - 12.0F : 12.0F)));
         this.y = Math.max(70.0F, Math.min(areaH - tall - 62.0F, this.y + 8.0F));
      }

      float t = Math.min(1.0F, (System.nanoTime() - this.since) / 1.3E8F);
      float tall = this.items.size() * ROW;
      float listY = this.y + this.top();
      java.awt.Composite old = g.getComposite();
      g.setComposite(java.awt.AlphaComposite.getInstance(java.awt.AlphaComposite.SRC_OVER, t));
      g.setColor(new Color(0, 0, 0, 46));
      g.fill(new java.awt.geom.Rectangle2D.Float(0.0F, 0.0F, areaW, areaH));
      for (int i = 3; i >= 1; i--) {
         g.setColor(new Color(0, 0, 0, 14));
         g.fill(Ui.round(this.x - i * 3.0F, this.y - i * 2.0F + 5.0F, this.w + i * 6.0F, tall + this.top() + i * 5.0F, 18.0F + i * 2.0F));
      }

      if (this.faces != null) {
         g.setColor(Ui.shade(0xFFF9F9FB, 0xFF2A2A2D));
         g.fill(Ui.round(this.x, this.y, this.w, FACES - 8.0F, 27.0F));
         Font big = os.fonts.regular(31.0F);
         for (int i = 0; i < this.faces.length; i++) {
            float ex = this.x + 8.0F + i * 52.0F;
            if (this.faces[i].equals(this.chosen) || mx >= ex && mx < ex + 52.0F && my >= this.y && my < this.y + FACES - 8.0F) {
               g.setColor(this.faces[i].equals(this.chosen) ? Ui.SOFT_BLUE : Ui.FILL);
               g.fill(new java.awt.geom.Ellipse2D.Float(ex + 3.0F, this.y + 4.0F, 46.0F, 46.0F));
            }

            Ui.center(g, big, Ui.LABEL, this.faces[i], ex + 26.0F, this.y + 38.0F);
         }
      }

      g.setColor(Ui.shade(0xFFF9F9FB, 0xFF2A2A2D));
      g.fill(Ui.round(this.x, listY, this.w, tall, 16.0F));
      for (int i = 0; i < this.items.size(); i++) {
         Item it = this.items.get(i);
         float ry = listY + i * ROW;
         if (mx >= this.x && mx <= this.x + this.w && my >= ry && my < ry + ROW) {
            g.setColor(Ui.FILL);
            g.fill(Ui.round(this.x + 4.0F, ry + 3.0F, this.w - 8.0F, ROW - 6.0F, 12.0F));
         }

         Color c = it.red ? Ui.RED : Ui.LABEL;
         Ui.text(g, f, c, Ui.fit(g, f, it.label, this.w - 76.0F), this.x + 20.0F, ry + 33.0F);
         if (it.glyph != null) {
            it.glyph.draw(g, this.x + this.w - 30.0F, ry + ROW * 0.5F, 22.0F, c);
         }

         if (i > 0) {
            g.setColor(Ui.SEPARATOR);
            g.fill(new java.awt.geom.Rectangle2D.Float(this.x, ry, this.w, 1.0F));
         }
      }

      g.setComposite(old);
   }
}
