package dev.ossphone.draw;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;

/** How long a line takes on a large picture with many layers, and how much memory they need. By hand, no check. */
public final class DrawSpeed {
   private DrawSpeed() {
   }

   private static long memory() {
      for (int i = 0; i < 4; i++) {
         System.gc();
      }

      return Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
   }

   private static Sheet sheet(int side, int layers) {
      Sheet s = new Sheet(side, side, 0xFFFFFFFF);
      for (int i = 0; i < layers; i++) {
         Layer l = new Layer(side, side, Integer.toString(i + 1));
         Graphics2D g = l.image().createGraphics();
         g.setColor(new Color(40 + i * 10 % 200, 90, 200 - i * 9, i == 0 ? 255 : 190));
         if (i == 0) {
            g.fillRect(0, 0, side, side);
         } else {
            g.fill(new Ellipse2D.Float(side * (0.1F + i * 0.05F % 0.5F), side * (0.15F + i * 0.037F % 0.5F), side * 0.35F, side * 0.35F));
         }

         g.dispose();
         l.rest();
         s.layers.add(l);
      }

      return s;
   }

   public static void main(String[] args) {
      int layers = args.length > 0 ? Integer.parseInt(args[0]) : 6;
      long before = memory();
      Sheet s = sheet(2048, layers);
      s.at = 3;
      s.redraw();
      s.settle();
      System.out.println(layers + " layers of 2048: " + (memory() - before >> 20) + " MB");
      for (int size : new int[]{20, 120, 400}) {
         double[] took = new double[3];
         for (int r = 0; r < 3; r++) {
            Stroke q = new Stroke(s, Brush.of("Ink Pen"), new Guide(), size, 1.0F, 0x3366CC, false, 1L);
            s.redraw(q.down(300, 300));
            long t = System.nanoTime();
            int n = 120;
            for (int i = 1; i <= n; i++) {
               s.redraw(q.move(300 + i * 11, 300 + (float)Math.sin(i * 0.1) * 300 + i * 6, 1.0F));
            }

            took[r] = (System.nanoTime() - t) / 1.0E6 / n;
            s.redraw(q.up(1.0F));
            s.done(q.tiles());
            s.undo();
         }

         System.out.printf("brush %d: %.2f ms a move%n", size, took[2]);
      }

      long t = System.nanoTime();
      for (int i = 0; i < 5; i++) {
         s.redraw();
      }

      System.out.printf("all of it: %.1f ms%n", (System.nanoTime() - t) / 5.0E6);
   }
}
