package dev.ossphone.os.icons;

import java.awt.BasicStroke;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;

/** Shapes the icons are put together from. An icon is 100 wide and 100 high. */
final class Forms {
   private Forms() {
   }

   static Shape disc(double cx, double cy, double r) {
      return new Ellipse2D.Double(cx - r, cy - r, r * 2.0, r * 2.0);
   }

   static Shape oval(double cx, double cy, double rx, double ry) {
      return new Ellipse2D.Double(cx - rx, cy - ry, rx * 2.0, ry * 2.0);
   }

   static Shape box(double x, double y, double w, double h, double r) {
      return new RoundRectangle2D.Double(x, y, w, h, r * 2.0, r * 2.0);
   }

   static Shape line(double x1, double y1, double x2, double y2) {
      return new Line2D.Double(x1, y1, x2, y2);
   }

   static Shape arc(double cx, double cy, double r, double start, double extent) {
      return new Arc2D.Double(cx - r, cy - r, r * 2.0, r * 2.0, start, extent, Arc2D.OPEN);
   }

   /** Straight lines from point to point: x, y, x, y, ... */
   static Path2D open(double... xy) {
      Path2D.Double p = new Path2D.Double();
      p.moveTo(xy[0], xy[1]);
      for (int i = 2; i < xy.length; i += 2) {
         p.lineTo(xy[i], xy[i + 1]);
      }

      return p;
   }

   static Path2D closed(double... xy) {
      Path2D p = open(xy);
      p.closePath();
      return p;
   }

   /** The same with round corners. */
   static Area soft(double r, double... xy) {
      Path2D p = closed(xy);
      return union(p, thick(r * 2.0, p));
   }

   static Area thick(double width, Shape... lines) {
      Area a = new Area();
      BasicStroke pen = new BasicStroke((float)width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
      for (Shape s : lines) {
         a.add(new Area(pen.createStrokedShape(s)));
      }

      return a;
   }

   static Area union(Shape... all) {
      Area a = new Area();
      for (Shape s : all) {
         a.add(new Area(s));
      }

      return a;
   }

   static Area minus(Shape from, Shape... cuts) {
      Area a = new Area(from);
      for (Shape s : cuts) {
         a.subtract(new Area(s));
      }

      return a;
   }

   static Area inside(Shape a, Shape b) {
      Area both = new Area(a);
      both.intersect(new Area(b));
      return both;
   }

   static Shape turn(Shape s, double degrees, double cx, double cy) {
      return AffineTransform.getRotateInstance(Math.toRadians(degrees), cx, cy).createTransformedShape(s);
   }

   static Shape move(Shape s, double dx, double dy) {
      return AffineTransform.getTranslateInstance(dx, dy).createTransformedShape(s);
   }

   /** Bigger or smaller around the middle of the icon. */
   static Shape zoom(Shape s, double k) {
      AffineTransform t = AffineTransform.getTranslateInstance(50.0, 50.0);
      t.scale(k, k);
      t.translate(-50.0, -50.0);
      return t.createTransformedShape(s);
   }

   // ------------------------------------------------------------ things

   static Area cloud(double cx, double base, double w) {
      double u = w / 60.0;
      return union(box(cx - 30.0 * u, base - 23.0 * u, 60.0 * u, 23.0 * u, 11.5 * u), disc(cx - 11.0 * u, base - 22.0 * u, 13.0 * u), disc(cx + 8.0 * u, base - 27.0 * u, 17.0 * u));
   }

   static Area handset() {
      return union(
         new BasicStroke(13.0F, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND).createStrokedShape(arc(72.0, 28.0, 42.0, 176.0, 98.0)),
         turn(box(22.5, 21.0, 24.0, 21.0, 7.0), -8.0, 34.0, 31.0),
         turn(box(58.0, 53.5, 21.0, 24.0, 7.0), 8.0, 69.0, 66.0)
      );
   }

   /** Head and shoulders. */
   static Area person(double cx, double cy, double k) {
      return union(disc(cx, cy - 13.0 * k, 11.5 * k), inside(box(cx - 21.0 * k, cy + 2.5 * k, 42.0 * k, 44.0 * k, 19.0 * k), box(cx - 30.0 * k, cy, 60.0 * k, 23.0 * k, 5.0 * k)));
   }

   static Area bubble(double x, double y, double w, double h, boolean right) {
      double tx = right ? x + w - 10.0 : x + 10.0;
      double d = right ? 1.0 : -1.0;
      Path2D.Double tail = new Path2D.Double();
      tail.moveTo(tx - d * 9.0, y + h - 5.0);
      tail.quadTo(tx - d * 2.0, y + h + 6.0, tx + d * 9.0, y + h + 7.0);
      tail.quadTo(tx + d * 3.0, y + h, tx + d * 4.0, y + h - 9.0);
      tail.closePath();
      return union(box(x, y, w, h, Math.min(h * 0.5, 16.0)), tail);
   }

   /** A single note with a flag. */
   static Area note() {
      Path2D.Double flag = new Path2D.Double();
      flag.moveTo(48.0, 20.0);
      flag.lineTo(54.5, 20.0);
      flag.curveTo(56.0, 32.0, 76.0, 35.0, 67.0, 56.0);
      flag.curveTo(67.5, 45.0, 60.0, 42.0, 54.5, 41.0);
      flag.lineTo(54.5, 68.0);
      flag.lineTo(48.0, 68.0);
      flag.closePath();
      return union(flag, thick(2.0, flag), turn(oval(41.5, 69.0, 13.5, 10.5), -20.0, 41.5, 69.0));
   }

   /** Two notes under one beam. */
   static Area notes() {
      return union(
         turn(oval(32.0, 70.0, 11.5, 9.0), -18.0, 32.0, 70.0),
         turn(oval(65.0, 63.0, 11.5, 9.0), -18.0, 65.0, 63.0),
         closed(36.5, 32.0, 76.0, 22.5, 76.0, 63.0, 69.5, 63.0, 69.5, 38.0, 43.0, 44.5, 43.0, 70.0, 36.5, 70.0)
      );
   }

   static Area gear(double r, int teeth) {
      Area a = union(disc(50.0, 50.0, r));
      for (int i = 0; i < teeth; i++) {
         a.add(new Area(turn(soft(2.4, 45.2, 50.0 - r - 4.6, 54.8, 50.0 - r - 4.6, 57.6, 50.0 - r + 4.0, 42.4, 50.0 - r + 4.0), 360.0 * i / teeth, 50.0, 50.0)));
      }

      return a;
   }

   /** Pointing at (cx, tip). */
   static Area pin(double cx, double tip, double r) {
      double cy = tip - r * 2.25;
      Path2D.Double p = new Path2D.Double();
      p.moveTo(cx - r * 0.97, cy + r * 0.25);
      p.quadTo(cx - r * 0.75, cy + r * 1.1, cx, tip);
      p.quadTo(cx + r * 0.75, cy + r * 1.1, cx + r * 0.97, cy + r * 0.25);
      p.closePath();
      return union(p, disc(cx, cy, r));
   }

   /** A sign of the calculator: + - x =. */
   static Area sign(int which, double cx, double cy, double r, double width) {
      return switch (which) {
         case 0 -> thick(width, line(cx - r, cy, cx + r, cy), line(cx, cy - r, cx, cy + r));
         case 1 -> thick(width, line(cx - r, cy, cx + r, cy));
         case 2 -> thick(width, line(cx - r * 0.8, cy - r * 0.8, cx + r * 0.8, cy + r * 0.8), line(cx + r * 0.8, cy - r * 0.8, cx - r * 0.8, cy + r * 0.8));
         default -> thick(width, line(cx - r, cy - r * 0.55, cx + r, cy - r * 0.55), line(cx - r, cy + r * 0.55, cx + r, cy + r * 0.55));
      };
   }

   /** An A, {@code r} from its middle to the top. */
   static Area letterA(double cx, double cy, double r, double width) {
      double w = r * 0.82;
      return thick(width, line(cx - w, cy + r, cx, cy - r), line(cx, cy - r, cx + w, cy + r), line(cx - w * 0.6, cy + r * 0.3, cx + w * 0.6, cy + r * 0.3));
   }

   /** The first letter of the Thai alphabet, a bird with its beak to the left. */
   static Area letterThai(double cx, double cy, double r, double width) {
      double l = cx - r * 0.75;
      double e = cx + r * 0.75;
      double top = cy - r;
      double end = cy + r;
      return thick(width, line(l, end, l, cy), line(l, cy, l + r * 0.35, cy - r * 0.25), line(l + r * 0.35, cy - r * 0.25, l - r * 0.05, cy - r * 0.5),
         line(l - r * 0.05, cy - r * 0.5, l + r * 0.45, top), line(l + r * 0.45, top, e - r * 0.4, top), line(e - r * 0.4, top, e, cy - r * 0.55), line(e, cy - r * 0.55, e, end));
   }
}
