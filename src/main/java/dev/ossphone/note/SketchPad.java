package dev.ossphone.note;

import dev.ossphone.os.Hits;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.Consumer;

/** A quick drawing for a note: a few pens on a sheet of paper. For more there is the drawing app. */
final class SketchPad {
   static final int W = 944;
   static final int H = 1100;
   private static final float X = 20.0F;
   private static final float Y = 134.0F;
   private static final float SCALE = 0.5F;
   private static final int[] COLORS = {0x1B1D23, 0xE03A2E, 0xF08A1D, 0x2FA84F, 0x1F74E0, 0x8A4FD8, 0x8B5E3C};
   private static final float[] WIDTHS = {4.0F, 9.0F, 20.0F};
   private static final int PAPER = 0xFFFDFCF8;

   /** {@code tool}: 0 a pen, 1 a marker one can see through, 2 the rubber. */
   private record Line(List<float[]> points, int tool, int color, float width) {
   }

   private final List<Line> lines = new ArrayList<>();
   private final Deque<Line> gone = new ArrayDeque<>();
   private final BufferedImage sheet = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
   /** So many lines are on the sheet already. */
   private int painted = -1;
   private Line now;
   private int tool;
   private int color;
   private int width = 1;
   private final Hits hits = new Hits();
   private final Runnable leave;
   private final Consumer<BufferedImage> done;
   private int revision;

   SketchPad(Runnable leave, Consumer<BufferedImage> done) {
      this.leave = leave;
      this.done = done;
   }

   int revision() {
      return this.revision + this.hits.revision();
   }

   private static void draw(Graphics2D g, Line l) {
      Color c = l.tool == 2 ? new Color(PAPER) : new Color(l.color);
      g.setColor(l.tool == 1 ? Ui.alpha(c, 90) : c);
      float w = l.width * (l.tool == 1 ? 3.0F : l.tool == 2 ? 4.0F : 1.0F);
      float[] a = l.points.get(0);
      if (l.points.size() == 1) {
         g.fill(new Ellipse2D.Float(a[0] - w * 0.5F, a[1] - w * 0.5F, w, w));
         return;
      }

      // Round through the middle of every two points.
      Path2D.Float p = new Path2D.Float();
      p.moveTo(a[0], a[1]);
      for (int i = 1; i < l.points.size() - 1; i++) {
         float[] b = l.points.get(i);
         float[] n = l.points.get(i + 1);
         p.quadTo(b[0], b[1], (b[0] + n[0]) * 0.5F, (b[1] + n[1]) * 0.5F);
      }

      float[] e = l.points.get(l.points.size() - 1);
      p.lineTo(e[0], e[1]);
      g.setStroke(new BasicStroke(w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.draw(p);
   }

   private void paint() {
      if (this.painted == this.lines.size()) {
         return;
      }

      Graphics2D g = this.sheet.createGraphics();
      Ui.quality(g);
      if (this.painted < 0 || this.painted > this.lines.size()) {
         this.painted = 0;
         g.setColor(new Color(PAPER));
         g.fillRect(0, 0, W, H);
      }

      while (this.painted < this.lines.size()) {
         draw(g, this.lines.get(this.painted++));
      }

      g.dispose();
   }

   void render(Graphics2D g, PhoneOS os, Color accent) {
      this.hits.clear();
      this.paint();
      g.setColor(Ui.GROUPED_BG);
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      Ui.text(g, os.fonts.regular(22.0F), accent, "Cancel", Ui.MARGIN, 104.0F);
      this.hits.add(0.0F, 66.0F, 130.0F, 58.0F, this.leave);
      Ui.center(g, os.fonts.semibold(22.0F), Ui.LABEL, "Sketch", PhoneOS.W * 0.5F, 104.0F);
      boolean some = !this.lines.isEmpty();
      Ui.right(g, os.fonts.semibold(22.0F), some ? accent : Ui.TERTIARY, "Insert", PhoneOS.W - Ui.MARGIN, 104.0F);
      if (some) {
         this.hits.add(PhoneOS.W - 130.0F, 66.0F, 130.0F, 58.0F, () -> this.done.accept(this.sheet));
      }

      float w = W * SCALE;
      float h = H * SCALE;
      java.awt.Shape clip = g.getClip();
      g.clip(Ui.round(X, Y, w, h, 18.0F));
      java.awt.geom.AffineTransform at = g.getTransform();
      g.translate(X, Y);
      g.scale(SCALE, SCALE);
      g.drawImage(this.sheet, 0, 0, null);
      if (this.now != null) {
         draw(g, this.now);
      }

      g.setTransform(at);
      g.setClip(clip);
      // Tools.
      float y = Y + h + 48.0F;
      dev.ossphone.os.Icons.Glyph[] tools = {Signs.PEN, null, Signs.RUBBER};
      for (int i = 0; i < 3; i++) {
         int t = i;
         float cx = 56.0F + i * 62.0F;
         this.button(g, cx, y, this.tool == i, accent, () -> this.tool = t);
         if (i == 1) {
            // A broad, pale line.
            g.setColor(Ui.alpha(new Color(COLORS[this.color]), 120));
            g.setStroke(new BasicStroke(11.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(new java.awt.geom.Line2D.Float(cx - 9.0F, y + 7.0F, cx + 9.0F, y - 7.0F));
         } else {
            tools[i].draw(g, cx, y, 27.0F, this.tool == i ? accent : Ui.LABEL);
         }
      }

      for (int i = 0; i < 3; i++) {
         int s = i;
         float cx = 268.0F + i * 50.0F;
         this.button(g, cx, y, this.width == i, accent, () -> this.width = s);
         float d = 6.0F + i * 6.0F;
         g.setColor(Ui.LABEL);
         g.fill(new Ellipse2D.Float(cx - d * 0.5F, y - d * 0.5F, d, d));
      }

      Signs.UNDO.draw(g, 426.0F, y, 28.0F, some ? accent : Ui.TERTIARY);
      this.hits.add(402.0F, y - 26.0F, 48.0F, 52.0F, this::undo);
      Signs.REDO.draw(g, 474.0F, y, 28.0F, this.gone.isEmpty() ? Ui.TERTIARY : accent);
      this.hits.add(450.0F, y - 26.0F, 48.0F, 52.0F, this::redo);
      y += 74.0F;
      for (int i = 0; i < COLORS.length; i++) {
         int c = i;
         float cx = 52.0F + i * 68.0F;
         g.setColor(new Color(COLORS[i]));
         g.fill(new Ellipse2D.Float(cx - 19.0F, y - 19.0F, 38.0F, 38.0F));
         g.setStroke(new BasicStroke(i == this.color ? 3.5F : 1.0F));
         g.setColor(i == this.color ? accent : Ui.SEPARATOR);
         float r = i == this.color ? 25.0F : 19.0F;
         g.draw(new Ellipse2D.Float(cx - r, y - r, r * 2.0F, r * 2.0F));
         this.hits.add(cx - 32.0F, y - 30.0F, 64.0F, 60.0F, () -> {
            this.color = c;
            this.tool = this.tool == 2 ? 0 : this.tool;
         });
      }
   }

   private void button(Graphics2D g, float cx, float cy, boolean on, Color accent, Runnable what) {
      if (on) {
         g.setColor(Ui.alpha(accent, 50));
         g.fill(Ui.round(cx - 23.0F, cy - 23.0F, 46.0F, 46.0F, 13.0F));
      }

      this.hits.add(cx - 25.0F, cy - 26.0F, 50.0F, 52.0F, what);
   }

   private void undo() {
      if (!this.lines.isEmpty()) {
         this.gone.push(this.lines.remove(this.lines.size() - 1));
         this.painted = -1;
      }
   }

   private void redo() {
      if (!this.gone.isEmpty()) {
         this.lines.add(this.gone.pop());
      }
   }

   boolean key(int key) {
      if (key == dev.ossphone.os.Keys.UNDO) {
         this.undo();
      } else if (key == dev.ossphone.os.Keys.REDO) {
         this.redo();
      } else {
         return false;
      }

      this.revision++;
      return true;
   }

   private static float[] on(float x, float y) {
      return new float[]{(x - X) / SCALE, (y - Y) / SCALE};
   }

   boolean press(float x, float y) {
      if (this.hits.press(x, y)) {
         return false;
      }

      if (x >= X && y >= Y && x <= X + W * SCALE && y <= Y + H * SCALE) {
         List<float[]> p = new ArrayList<>();
         p.add(on(x, y));
         this.now = new Line(p, this.tool, COLORS[this.color], WIDTHS[this.width]);
         this.revision++;
         return true;
      }

      return false;
   }

   void drag(float x, float y) {
      if (this.now != null) {
         float[] p = on(x, y);
         float[] last = this.now.points.get(this.now.points.size() - 1);
         if (Math.hypot(p[0] - last[0], p[1] - last[1]) >= 2.0) {
            this.now.points.add(p);
            this.revision++;
         }
      }
   }

   void release() {
      if (this.now != null) {
         this.lines.add(this.now);
         this.gone.clear();
         this.now = null;
         this.revision++;
      }
   }
}
