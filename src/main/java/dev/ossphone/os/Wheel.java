package dev.ossphone.os;

import java.awt.Color;
import java.awt.Graphics2D;

/** Numbers that are chosen by turning a column: with the mouse wheel, by dragging, or a click above or below. */
public final class Wheel {
   private static final float STEP = 62.0F;
   private final String[] units;
   private final int[] sizes;
   private final int[] values;
   private final boolean two;
   private float y;
   private int held = -1;
   private float heldY;
   private int heldValue;
   private boolean moved;

   /** {@code sizes}: how many numbers each column has, from 0. {@code two}: always two digits. */
   public Wheel(String[] units, int[] sizes, boolean two) {
      this.units = units;
      this.sizes = sizes;
      this.values = new int[sizes.length];
      this.two = two;
   }

   public int get(int column) {
      return this.values[column];
   }

   public void set(int... to) {
      System.arraycopy(to, 0, this.values, 0, to.length);
   }

   private float x(int column) {
      return PhoneOS.W * (column + 0.5F) / this.sizes.length * 0.86F + PhoneOS.W * 0.07F;
   }

   /** {@code cy}: the middle of the chosen line. */
   public void draw(Graphics2D g, PhoneOS os, float cy, Color ink) {
      this.y = cy;
      g.setColor(Ui.alpha(ink, 26));
      g.fill(Ui.round(Ui.MARGIN, cy - 31.0F, PhoneOS.W - Ui.MARGIN * 2.0F, 62.0F, 13.0F));
      for (int c = 0; c < this.sizes.length; c++) {
         float x = this.x(c);
         for (int d = -2; d <= 2; d++) {
            int v = Math.floorMod(this.values[c] + d, this.sizes[c]);
            String s = this.two ? String.format("%02d", v) : String.valueOf(v);
            Ui.right(g, os.fonts.regular(d == 0 ? 36.0F : 29.0F), Ui.alpha(ink, d == 0 ? 255 : Math.abs(d) == 1 ? 120 : 45), s, x + 8.0F, cy + 13.0F + d * STEP);
         }

         Ui.text(g, os.fonts.semibold(19.0F), ink, this.units[c], x + 16.0F, cy + 11.0F);
      }
   }

   private int column(float x, float py) {
      if (Math.abs(py - this.y) > STEP * 2.6F) {
         return -1;
      }

      int best = 0;
      for (int c = 1; c < this.sizes.length; c++) {
         if (Math.abs(this.x(c) + 12.0F - x) < Math.abs(this.x(best) + 12.0F - x)) {
            best = c;
         }
      }

      return best;
   }

   private void turn(int column, int by) {
      this.values[column] = Math.floorMod(this.values[column] + by, this.sizes[column]);
   }

   public boolean press(float x, float py) {
      this.held = this.column(x, py);
      this.heldY = py;
      this.moved = false;
      this.heldValue = this.held < 0 ? 0 : this.values[this.held];
      return this.held >= 0;
   }

   public void drag(float py) {
      if (this.held >= 0 && (this.moved || Math.abs(py - this.heldY) > 10.0F)) {
         this.moved = true;
         this.values[this.held] = Math.floorMod(this.heldValue + Math.round((this.heldY - py) / 24.0F), this.sizes[this.held]);
      }
   }

   public void release() {
      if (this.held >= 0 && !this.moved) {
         this.turn(this.held, Math.round((this.heldY - this.y) / STEP));
      }

      this.held = -1;
   }

   public boolean scroll(float x, float py, double amount) {
      int c = this.column(x, py);
      if (c < 0) {
         return false;
      }

      this.turn(c, amount > 0.0 ? -1 : 1);
      return true;
   }
}
