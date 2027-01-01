package dev.ossphone.brain;

import dev.ossphone.os.Motion;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;

/** The little picture of each game on its card, 74 wide and high: what the game does, once. */
final class Pictures {
   private static final Color WHITE = Color.WHITE;
   private static final Color PALE = new Color(255, 255, 255, 95);

   private Pictures() {
   }

   /** @param t from 0 to 1 while it moves, else -1 */
   static void draw(Graphics2D g, PhoneOS os, String game, double t) {
      double k = t < 0.0 ? 1.0 : t;
      switch (game) {
         case "sudoku" -> sudoku(g, os, k);
         case "merge" -> merge(g, os, k);
         case "blocks" -> blocks(g, k);
         case "mines" -> mines(g, k);
         case "pairs" -> pairs(g, k);
         case "tens" -> tens(g, os, k);
         case "maze" -> maze(g, k);
         default -> echo(g, t);
      }
   }

   private static void box(Graphics2D g, float x, float y, float s, Color c) {
      g.setColor(c);
      g.fill(Ui.round(x, y, s, s, s * 0.28F));
   }

   private static void sudoku(Graphics2D g, PhoneOS os, double k) {
      Font f = os.fonts.semibold(17.0F);
      int[] n = {5, 0, 3, 0, 7, 0, 2, 0, 9};
      for (int i = 0; i < 9; i++) {
         float x = i % 3 * 25.0F;
         float y = i / 3 * 25.0F;
         boolean mid = i == 4;
         box(g, x, y, 23.0F, mid ? WHITE : PALE);
         float s = mid ? Motion.over((k - 0.25) / 0.5) : 1.0F;
         if (n[i] != 0 && s > 0.01F) {
            Object[] still = Motion.scale(g, x + 11.5F, y + 11.5F, s, s, 1.0F);
            Ui.center(g, f, mid ? new Color(0x3E7BFA) : WHITE, Integer.toString(n[i]), x + 11.5F, y + 17.5F);
            Motion.back(g, still);
         }
      }
   }

   private static void merge(Graphics2D g, PhoneOS os, double k) {
      float go = Motion.ease(k / 0.4);
      float y = 20.0F;
      if (k < 0.4) {
         tile(g, os, "2", 0.0F + go * 19.0F, y, 1.0F);
         tile(g, os, "2", 38.0F - go * 19.0F, y, 1.0F);
      } else {
         float s = 1.25F + 0.25F * (float)(Math.sin(Math.min(1.0, (k - 0.4) / 0.4) * Math.PI));
         tile(g, os, "4", 19.0F, y, s);
      }
   }

   private static void tile(Graphics2D g, PhoneOS os, String n, float x, float y, float s) {
      Object[] still = Motion.scale(g, x + 18.0F, y + 18.0F, s, s, 1.0F);
      box(g, x, y, 36.0F, WHITE);
      Ui.center(g, os.fonts.semibold(23.0F), new Color(0xD9822B), n, x + 18.0F, y + 26.0F);
      Motion.back(g, still);
   }

   private static void blocks(Graphics2D g, double k) {
      float s = 18.0F;
      int[][] lie = {{0, 3}, {1, 3}, {3, 3}, {0, 2}, {3, 2}};
      for (int[] c : lie) {
         box(g, c[0] * s, c[1] * s, s - 1.5F, PALE);
      }

      // Falls faster and faster, and lands.
      float fall = k < 0.5 ? (float)(k * k / 0.25) : 1.0F;
      float[] f = k < 0.5 ? new float[]{1.0F, 1.0F} : Motion.land((k - 0.5) / 0.5, 0.2);
      Object[] still = Motion.scale(g, 2.5F * s, 4.0F * s, f[0], f[1], 1.0F);
      g.translate(0.0, (fall - 1.0F) * s * 1.6F);
      for (int[] c : new int[][]{{2, 3}, {2, 2}, {2, 1}, {1, 2}}) {
         box(g, c[0] * s, c[1] * s, s - 1.5F, WHITE);
      }

      Motion.back(g, still);
   }

   private static void mines(Graphics2D g, double k) {
      for (int i = 0; i < 9; i++) {
         box(g, i % 3 * 25.0F, i / 3 * 25.0F, 23.0F, PALE);
      }

      double u = (k - 0.3) / 0.7;
      float drop = k < 0.3 ? (float)(1.0 - k * k / 0.09) * 30.0F : 0.0F;
      java.awt.geom.AffineTransform at = g.getTransform();
      g.translate(0.0, -drop);
      g.rotate(u > 0.0 && u < 1.0 ? Math.sin(u * 15.0) * 0.3 * (1.0 - u) : 0.0, 36.0, 58.0);
      g.setColor(WHITE);
      g.fill(Ui.round(31.0F, 14.0F, 5.0F, 46.0F, 2.5F));
      java.awt.geom.Path2D.Float p = new java.awt.geom.Path2D.Float();
      p.moveTo(36.0F, 14.0F);
      p.lineTo(64.0F, 26.0F);
      p.lineTo(36.0F, 38.0F);
      p.closePath();
      g.setColor(new Color(0xFF6B5E));
      g.fill(p);
      g.setTransform(at);
   }

   private static void pairs(Graphics2D g, double k) {
      for (int i = 0; i < 2; i++) {
         float turn = Motion.ease((k - i * 0.2) / 0.45);
         boolean face = turn > 0.5F;
         float w = Math.max(0.03F, (float)Math.abs(Math.cos(turn * Math.PI)));
         float cx = 18.0F + i * 38.0F;
         Object[] still = Motion.scale(g, cx, 36.0F, w, 1.0F, 1.0F);
         g.rotate(i == 0 ? -0.08 : 0.08, cx, 36.0F);
         g.setColor(face ? WHITE : PALE);
         g.fill(Ui.round(cx - 17.0F, 12.0F, 34.0F, 48.0F, 9.0F));
         if (face) {
            dev.ossphone.os.Icons.HEART.draw(g, cx, 36.0F, 22.0F, new Color(0xE6548C));
         }

         Motion.back(g, still);
      }
   }

   private static void tens(Graphics2D g, PhoneOS os, double k) {
      Font f = os.fonts.semibold(20.0F);
      float grow = Motion.ease(k / 0.5);
      g.setColor(PALE);
      g.fill(Ui.round(0.0F, 18.0F, 36.0F + 38.0F * grow, 38.0F, 14.0F));
      for (int i = 0; i < 2; i++) {
         float s = k > 0.55 && k < 1.0 ? 1.0F + 0.2F * (float)Math.sin((k - 0.55) / 0.45 * Math.PI) : 1.0F;
         float cx = 18.0F + i * 38.0F;
         Object[] still = Motion.scale(g, cx, 37.0F, s, s, 1.0F);
         g.setColor(WHITE);
         g.fill(new Ellipse2D.Float(cx - 15.0F, 22.0F, 30.0F, 30.0F));
         Ui.center(g, f, new Color(0x128592), i == 0 ? "3" : "7", cx, 44.0F);
         Motion.back(g, still);
      }
   }

   private static void maze(Graphics2D g, double k) {
      g.setColor(WHITE);
      g.setStroke(new java.awt.BasicStroke(4.0F, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
      for (float[] l : new float[][]{{2, 2, 72, 2}, {2, 2, 2, 72}, {2, 72, 48, 72}, {72, 2, 72, 72}, {25, 2, 25, 48}, {48, 25, 48, 72}}) {
         g.draw(new Line2D.Float(l[0], l[1], l[2], l[3]));
      }

      float[][] way = {{13, 14}, {13, 60}, {36, 60}, {36, 14}, {60, 14}, {60, 64}};
      float go = Motion.ease(k) * (way.length - 1);
      int i = Math.min(way.length - 2, (int)go);
      float u = go - i;
      float x = way[i][0] + (way[i + 1][0] - way[i][0]) * u;
      float y = way[i][1] + (way[i + 1][1] - way[i][1]) * u;
      g.setColor(new Color(0xFFD257));
      g.fill(new Ellipse2D.Float(x - 7.0F, y - 7.0F, 14.0F, 14.0F));
   }

   private static void echo(Graphics2D g, double t) {
      int[] order = {0, 3, 1};
      for (int i = 0; i < 4; i++) {
         float lit = 0.0F;
         for (int j = 0; j < 3 && t >= 0.0; j++) {
            double u = (t - j * 0.28) / 0.34;
            lit = order[j] == i && u > 0.0 && u < 1.0 ? (float)Math.sin(u * Math.PI) : lit;
         }

         float s = 34.0F + lit * 4.0F;
         box(g, i % 2 * 38.0F - lit * 2.0F, i / 2 * 38.0F - lit * 2.0F, s, new Color(255, 255, 255, (int)(95 + 160 * Math.max(lit, t < 0.0 && i == 0 ? 1.0F : 0.0F))));
      }
   }
}
