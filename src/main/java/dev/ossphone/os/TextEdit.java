package dev.ossphone.os;

import dev.ossphone.os.apps.MessagesApp;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.List;

/** A text one writes in: with a place where the next letter goes, and a part that is chosen. */
public final class TextEdit {
   private final int longest;
   private String text;
   private int caret;
   private int anchor;

   public TextEdit(String text, int longest) {
      this.longest = longest;
      this.set(text);
   }

   public String text() {
      return this.text;
   }

   public void set(String to) {
      this.text = to;
      this.caret = this.anchor = to.length();
   }

   public int caret() {
      return this.caret;
   }

   public int from() {
      return Math.min(this.caret, this.anchor);
   }

   public int to() {
      return Math.max(this.caret, this.anchor);
   }

   public boolean chosen() {
      return this.caret != this.anchor;
   }

   public String selected() {
      return this.text.substring(this.from(), this.to());
   }

   /** Puts the caret there; {@code keep}: what is between belongs to the chosen part. */
   public void go(int to, boolean keep) {
      this.caret = Math.max(0, Math.min(this.text.length(), to));
      if (this.caret > 0 && this.caret < this.text.length() && Character.isLowSurrogate(this.text.charAt(this.caret))) {
         this.caret--;
      }

      if (!keep) {
         this.anchor = this.caret;
      }
   }

   public void insert(String more) {
      int from = this.from();
      int room = this.longest - (this.text.length() - (this.to() - from));
      String in = more.length() > room ? more.substring(0, Math.max(0, room)) : more;
      this.text = this.text.substring(0, from) + in + this.text.substring(this.to());
      this.caret = this.anchor = from + in.length();
   }

   private int back() {
      return MessagesApp.shorter(this.text.substring(0, this.caret)).length();
   }

   private int ahead() {
      return this.caret >= this.text.length() ? this.caret : this.text.offsetByCodePoints(this.caret, 1);
   }

   /** The keys that every field knows. True if the text or the caret changed or could have. */
   public boolean key(int key) {
      boolean keep = (key & Keys.SHIFTED) != 0 && key > 0;
      int k = keep ? key & ~Keys.SHIFTED : key;
      if (k == Keys.BACKSPACE || k == Keys.DELETE) {
         if (!this.chosen()) {
            this.anchor = k == Keys.BACKSPACE ? this.back() : this.ahead();
         }

         this.insert("");
      } else if (k == Keys.LEFT) {
         this.go(this.chosen() && !keep ? this.from() : this.back(), keep);
      } else if (k == Keys.RIGHT) {
         this.go(this.chosen() && !keep ? this.to() : this.ahead(), keep);
      } else if (k == Keys.HOME) {
         this.go(this.text.lastIndexOf('\n', this.caret - 1) + 1, keep);
      } else if (k == Keys.END) {
         int end = this.text.indexOf('\n', this.caret);
         this.go(end < 0 ? this.text.length() : end, keep);
      } else if (k == Keys.ALL) {
         this.anchor = 0;
         this.caret = this.text.length();
      } else if (k == Keys.COPY || k == Keys.CUT) {
         if (this.chosen()) {
            Device.get().copy(this.selected());
            if (k == Keys.CUT) {
               this.insert("");
            }
         }
      } else {
         return false;
      }

      return true;
   }

   // ------------------------------------------------------------ a field of one line

   private float lineX;
   private float[] places = {0.0F};
   private int[] letters = {0};
   private int first;

   /** Draws it as one line, moved along so that the caret can be seen. */
   public void line(Graphics2D g, Font f, Color ink, Color accent, String hint, float x, float y, float w, boolean writing) {
      if (this.text.isEmpty() && hint != null) {
         Ui.text(g, f, Ui.alpha(ink, 95), Ui.fit(g, f, hint, w), x, y);
      }

      if (!writing) {
         this.first = 0;
         Ui.text(g, f, ink, Ui.fit(g, f, this.text, w), x, y);
      }

      this.first = Math.min(this.first, this.caret);
      while (this.first < this.caret && Ui.width(g, f, this.text.substring(this.first, this.caret)) > w - 4.0F) {
         this.first = this.text.offsetByCodePoints(this.first, 1);
      }

      List<Integer> at = new ArrayList<>();
      List<Float> where = new ArrayList<>();
      int i = this.first;
      at.add(i);
      where.add(0.0F);
      for (String letter : Emoji.letters(this.text.substring(this.first))) {
         float to = Ui.width(g, f, this.text.substring(this.first, i + letter.length()));
         if (to > w) {
            break;
         }

         i += letter.length();
         at.add(i);
         where.add(to);
      }

      this.lineX = x;
      this.letters = at.stream().mapToInt(Integer::intValue).toArray();
      this.places = new float[where.size()];
      for (int k = 0; k < this.places.length; k++) {
         this.places[k] = where.get(k);
      }

      if (writing) {
         if (this.chosen()) {
            float a = Ui.width(g, f, this.text.substring(this.first, Math.max(this.first, Math.min(i, this.from()))));
            float b = Ui.width(g, f, this.text.substring(this.first, Math.max(this.first, Math.min(i, this.to()))));
            g.setColor(Ui.alpha(accent, 70));
            g.fill(new java.awt.geom.Rectangle2D.Float(x + a, y - 24.0F, b - a, 32.0F));
         }

         Ui.text(g, f, ink, this.text.substring(this.first, i), x, y);
         if (System.currentTimeMillis() / 530L % 2L == 0L) {
            g.setColor(accent);
            g.fill(new java.awt.geom.Rectangle2D.Float(x + Ui.width(g, f, this.text.substring(this.first, this.caret)), y - 23.0F, 2.5F, 30.0F));
         }
      }
   }

   /** A click on that line puts the caret there. */
   public void pressLine(float x) {
      int best = 0;
      for (int k = 1; k < this.places.length; k++) {
         if (Math.abs(this.lineX + this.places[k] - x) < Math.abs(this.lineX + this.places[best] - x)) {
            best = k;
         }
      }

      this.go(this.letters[best], false);
   }

   @Override
   public int hashCode() {
      return (this.text.hashCode() * 31 + this.caret) * 31 + this.anchor;
   }

   @Override
   public boolean equals(Object other) {
      return this == other;
   }
}
