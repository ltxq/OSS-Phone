package dev.ossphone.os;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.Rectangle2D;
import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** A {@link TextEdit} on several lines, in a box that scrolls. Lines also break between Thai words. */
public final class TextArea {
   /** Which part of the text it is, and where its letters begin. */
   private record Line(int from, int to, float[] x, int[] at) {
      float place(int index) {
         return TextArea.place(this.x, this.at, index);
      }

      int letter(float px) {
         return TextArea.letter(this.x, this.at, px);
      }
   }

   /** Where a place in the text is on its line: the letters begin at x, and are at these places in the text. */
   public static float place(float[] x, int[] at, int index) {
      for (int i = 0; i < at.length; i++) {
         if (at[i] >= index) {
            return x[i];
         }
      }

      return x[x.length - 1];
   }

   /** The place in the text that is nearest to px. */
   public static int letter(float[] x, int[] at, float px) {
      int best = 0;
      for (int i = 1; i < x.length; i++) {
         if (Math.abs(x[i] - px) < Math.abs(x[best] - px)) {
            best = i;
         }
      }

      return at[best];
   }

   public final TextEdit edit;
   private List<Line> lines = List.of();
   private String linesOf;
   private Font linesIn;
   private float linesWide;
   private float left;
   private float top;
   private float step = 1.0F;
   private float scroll;
   private boolean follow;

   public TextArea(int longest) {
      this.edit = new TextEdit("", longest);
   }

   public void set(String text) {
      this.edit.set(text);
      this.follow = true;
   }

   /** Scrolls to the caret the next time it is drawn. */
   public void follow() {
      this.follow = true;
   }

   private void lay(Graphics2D g, Font f, float w) {
      String text = this.edit.text();
      if (text.equals(this.linesOf) && f.equals(this.linesIn) && w == this.linesWide) {
         return;
      }

      this.linesOf = text;
      this.linesIn = f;
      this.linesWide = w;
      List<Line> out = new ArrayList<>();
      int start = 0;
      for (String para : text.split("\n", -1)) {
         BreakIterator words = BreakIterator.getLineInstance(Locale.forLanguageTag("th"));
         words.setText(para);
         int from = 0;
         do {
            int to = from;
            for (int next = para.isEmpty() ? BreakIterator.DONE : words.following(from); next != BreakIterator.DONE; next = words.next()) {
               if (Ui.width(g, f, para.substring(from, next).stripTrailing()) > w) {
                  break;
               }

               to = next;
               if (next == para.length()) {
                  break;
               }
            }

            if (to == from && !para.isEmpty()) {
               // One word that is wider than the box.
               for (String letter : Emoji.letters(para.substring(from))) {
                  if (to > from && Ui.width(g, f, para.substring(from, to + letter.length())) > w) {
                     break;
                  }

                  to += letter.length();
               }
            }

            out.add(line(g, f, para, start, from, to, w));
            from = to;
         } while (from < para.length());
         start += para.length() + 1;
      }

      this.lines = out;
   }

   private static Line line(Graphics2D g, Font f, String para, int start, int from, int to, float w) {
      List<String> letters = Emoji.letters(para.substring(from, to));
      float[] x = new float[letters.size() + 1];
      int[] at = new int[letters.size() + 1];
      int p = from;
      at[0] = start + from;
      for (int i = 0; i < letters.size(); i++) {
         p += letters.get(i).length();
         x[i + 1] = Math.min(w + 2.0F, Ui.width(g, f, para.substring(from, p)));
         at[i + 1] = start + p;
      }

      return new Line(start + from, start + to, x, at);
   }

   private int lineOf(int index) {
      for (int i = this.lines.size() - 1; i > 0; i--) {
         if (this.lines.get(i).from <= index) {
            return i;
         }
      }

      return 0;
   }

   /** The end of a wrapped line is the beginning of the next one: a place on this line is before its last letter. */
   private int on(int line, int index) {
      Line l = this.lines.get(line);
      boolean wrapped = line + 1 < this.lines.size() && this.lines.get(line + 1).from == l.to;
      return wrapped && index == l.to && l.at.length > 1 ? l.at[l.at.length - 2] : index;
   }

   /** {@code y}: the top of the box; {@code step}: from line to line. */
   public void draw(Graphics2D g, Font f, Color ink, Color accent, float x, float y, float w, float h, float step, boolean writing) {
      this.lay(g, f, w);
      this.left = x;
      this.top = y;
      this.step = step;
      int on = this.lineOf(this.edit.caret());
      if (this.follow) {
         this.follow = false;
         this.scroll = Math.max((on + 1) * step - h, Math.min(this.scroll, on * step));
      }

      this.scroll = Math.max(0.0F, Math.min(this.scroll, this.lines.size() * step - h));
      Shape clip = g.getClip();
      g.clip(new Rectangle2D.Float(x - 4.0F, y - 2.0F, w + 10.0F, h + 4.0F));
      String text = this.edit.text();
      float size = f.getSize2D();
      for (int i = 0; i < this.lines.size(); i++) {
         float top = y + i * step - this.scroll;
         if (top + step < y || top > y + h) {
            continue;
         }

         Line l = this.lines.get(i);
         float base = top + step * 0.5F + size * 0.36F;
         if (writing && this.edit.chosen() && this.edit.from() < Math.max(l.to, l.from + 1) && this.edit.to() > l.from) {
            float a = l.place(Math.max(l.from, this.edit.from()));
            float b = this.edit.to() > l.to ? l.x[l.x.length - 1] + 6.0F : l.place(this.edit.to());
            g.setColor(Ui.alpha(accent, 80));
            g.fill(new Rectangle2D.Float(x + a, top, b - a, step));
         }

         Ui.text(g, f, ink, text.substring(l.from, l.to), x, base);
         if (writing && i == on && System.currentTimeMillis() / 530L % 2L == 0L) {
            g.setColor(accent);
            g.fill(new Rectangle2D.Float(x + l.place(this.edit.caret()) - 1.0F, top + step * 0.5F - size * 0.62F, 3.0F, size * 1.24F));
         }
      }

      g.setClip(clip);
   }

   /** The mouse is there; {@code keep}: chooses the text up to it. */
   public void point(float x, float y, boolean keep) {
      if (!this.lines.isEmpty()) {
         int i = Math.max(0, Math.min(this.lines.size() - 1, (int)Math.floor((y - this.top + this.scroll) / this.step)));
         this.edit.go(this.on(i, this.lines.get(i).letter(x - this.left)), keep);
      }
   }

   public void scroll(double amount) {
      this.scroll -= (float)amount * this.step * 2.0F;
   }

   public boolean key(int key) {
      boolean keep = key > 0 && (key & Keys.SHIFTED) != 0;
      int k = keep ? key & ~Keys.SHIFTED : key;
      if ((k == Keys.UP || k == Keys.DOWN) && !this.lines.isEmpty()) {
         int i = this.lineOf(this.edit.caret());
         int to = i + (k == Keys.UP ? -1 : 1);
         float x = this.lines.get(i).place(this.edit.caret());
         this.edit.go(to < 0 ? 0 : to >= this.lines.size() ? this.edit.text().length() : this.on(to, this.lines.get(to).letter(x)), keep);
      } else if (!this.edit.key(key)) {
         return false;
      }

      this.follow = true;
      return true;
   }

   @Override
   public int hashCode() {
      return this.edit.hashCode() * 31 + Float.hashCode(this.scroll);
   }

   @Override
   public boolean equals(Object other) {
      return this == other;
   }
}
