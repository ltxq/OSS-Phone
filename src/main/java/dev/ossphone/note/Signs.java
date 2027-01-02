package dev.ossphone.note;

import dev.ossphone.os.Icons;
import java.awt.BasicStroke;
import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;

/** The little pictures on the buttons of the notes. */
final class Signs {
   private Signs() {
   }

   private static BasicStroke line(float s, float w) {
      return new BasicStroke(s * w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
   }

   static final Icons.Glyph UNDO = (g, cx, cy, s, c) -> turn(g, cx, cy, s, c, 1.0F);
   static final Icons.Glyph REDO = (g, cx, cy, s, c) -> turn(g, cx, cy, s, c, -1.0F);

   private static void turn(Graphics2D g, float cx, float cy, float s, java.awt.Color c, float way) {
      g.setColor(c);
      g.setStroke(line(s, 0.09F));
      Path2D.Float p = new Path2D.Float();
      p.moveTo(cx - way * s * 0.38F, cy - s * 0.14F);
      p.lineTo(cx + way * s * 0.14F, cy - s * 0.14F);
      p.curveTo(cx + way * s * 0.5F, cy - s * 0.14F, cx + way * s * 0.5F, cy + s * 0.34F, cx + way * s * 0.14F, cy + s * 0.34F);
      p.lineTo(cx - way * s * 0.1F, cy + s * 0.34F);
      p.moveTo(cx - way * s * 0.16F, cy - s * 0.36F);
      p.lineTo(cx - way * s * 0.38F, cy - s * 0.14F);
      p.lineTo(cx - way * s * 0.16F, cy + s * 0.08F);
      g.draw(p);
   }

   static final Icons.Glyph TODO = (g, cx, cy, s, c) -> {
      g.setColor(c);
      g.setStroke(line(s, 0.08F));
      g.draw(new Ellipse2D.Float(cx - s * 0.42F, cy - s * 0.42F, s * 0.84F, s * 0.84F));
      Icons.CHECK.draw(g, cx, cy, s * 0.62F, c);
   };

   static final Icons.Glyph BULLETS = Icons.LIST;

   static final Icons.Glyph QUOTE = (g, cx, cy, s, c) -> {
      g.setColor(c);
      g.fill(new Rectangle2D.Float(cx - s * 0.44F, cy - s * 0.36F, s * 0.1F, s * 0.72F));
      g.setStroke(line(s, 0.08F));
      for (int i = -1; i <= 1; i++) {
         g.draw(new Line2D.Float(cx - s * 0.16F, cy + i * s * 0.26F, cx + s * (i == 1 ? 0.2F : 0.44F), cy + i * s * 0.26F));
      }
   };

   static final Icons.Glyph LEFT = (g, cx, cy, s, c) -> shift(g, cx, cy, s, c, -1.0F);
   static final Icons.Glyph RIGHT = (g, cx, cy, s, c) -> shift(g, cx, cy, s, c, 1.0F);

   private static void shift(Graphics2D g, float cx, float cy, float s, java.awt.Color c, float way) {
      g.setColor(c);
      g.setStroke(line(s, 0.08F));
      g.draw(new Line2D.Float(cx - s * 0.44F, cy - s * 0.34F, cx + s * 0.44F, cy - s * 0.34F));
      g.draw(new Line2D.Float(cx - s * 0.44F, cy + s * 0.34F, cx + s * 0.44F, cy + s * 0.34F));
      g.draw(new Line2D.Float(cx + s * 0.02F, cy, cx + s * 0.44F, cy));
      Path2D.Float p = new Path2D.Float();
      p.moveTo(cx - s * 0.28F - way * s * 0.08F, cy - s * 0.14F);
      p.lineTo(cx - s * 0.28F + way * s * 0.08F, cy);
      p.lineTo(cx - s * 0.28F - way * s * 0.08F, cy + s * 0.14F);
      g.draw(p);
   }

   static final Icons.Glyph PEN = (g, cx, cy, s, c) -> {
      g.setColor(c);
      g.setStroke(line(s, 0.08F));
      Path2D.Float p = new Path2D.Float();
      p.moveTo(cx + s * 0.18F, cy - s * 0.4F);
      p.lineTo(cx + s * 0.4F, cy - s * 0.18F);
      p.lineTo(cx - s * 0.16F, cy + s * 0.36F);
      p.lineTo(cx - s * 0.42F, cy + s * 0.42F);
      p.lineTo(cx - s * 0.36F, cy + s * 0.16F);
      p.closePath();
      g.draw(p);
      g.draw(new Line2D.Float(cx + s * 0.06F, cy - s * 0.28F, cx + s * 0.28F, cy - s * 0.06F));
   };

   static final Icons.Glyph RUBBER = (g, cx, cy, s, c) -> {
      g.setColor(c);
      g.setStroke(line(s, 0.08F));
      Path2D.Float p = new Path2D.Float();
      p.moveTo(cx + s * 0.08F, cy - s * 0.38F);
      p.lineTo(cx + s * 0.4F, cy - s * 0.06F);
      p.lineTo(cx, cy + s * 0.34F);
      p.lineTo(cx - s * 0.2F, cy + s * 0.34F);
      p.lineTo(cx - s * 0.4F, cy + s * 0.12F);
      p.closePath();
      g.draw(p);
      g.draw(new Line2D.Float(cx - s * 0.16F, cy - s * 0.14F, cx + s * 0.16F, cy + s * 0.18F));
      g.draw(new Line2D.Float(cx + s * 0.1F, cy + s * 0.38F, cx + s * 0.42F, cy + s * 0.38F));
   };

   static final Icons.Glyph BELL = (g, cx, cy, s, c) -> {
      g.setColor(c);
      Path2D.Float p = new Path2D.Float();
      p.moveTo(cx - s * 0.38F, cy + s * 0.24F);
      p.curveTo(cx - s * 0.2F, cy + s * 0.06F, cx - s * 0.34F, cy - s * 0.38F, cx, cy - s * 0.4F);
      p.curveTo(cx + s * 0.34F, cy - s * 0.38F, cx + s * 0.2F, cy + s * 0.06F, cx + s * 0.38F, cy + s * 0.24F);
      p.closePath();
      g.fill(p);
      g.fill(new Ellipse2D.Float(cx - s * 0.1F, cy + s * 0.26F, s * 0.2F, s * 0.16F));
   };

   /** Cards beside each other. */
   static final Icons.Glyph CARDS = (g, cx, cy, s, c) -> {
      g.setColor(c);
      g.setStroke(line(s, 0.08F));
      for (int i = 0; i < 4; i++) {
         g.draw(new java.awt.geom.RoundRectangle2D.Float(cx + (i % 2 == 0 ? -s * 0.42F : s * 0.08F), cy + (i < 2 ? -s * 0.42F : s * 0.08F), s * 0.34F, s * 0.34F, s * 0.1F, s * 0.1F));
      }
   };
}
