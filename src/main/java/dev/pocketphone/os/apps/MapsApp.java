package dev.pocketphone.os.apps;

import dev.pocketphone.os.Device;
import dev.pocketphone.os.Hits;
import dev.pocketphone.os.Icons;
import dev.pocketphone.os.PhoneApp;
import dev.pocketphone.os.PhoneOS;
import dev.pocketphone.os.Ui;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;

/** A top-down map of the world around the player, like a held map item but live and zoomable. */
public final class MapsApp implements PhoneApp {
   private static final int CELL = 4;
   private static final int COLS = PhoneOS.W / CELL;
   private static final int ROWS = PhoneOS.H / CELL;
   private static final int[] SCALES = {1, 2, 4, 8};
   private static final float SHEET_Y = 880.0F;
   private final Hits hits = new Hits();
   private final BufferedImage image = new BufferedImage(COLS, ROWS, BufferedImage.TYPE_INT_ARGB);
   private int zoom = 1;
   private int panX;
   private int panZ;
   private int builtX = Integer.MIN_VALUE;
   private int builtZ;
   private int builtScale;
   private long builtAt;
   private boolean dragging;
   private float dragX;
   private float dragY;
   private int dragPanX;
   private int dragPanZ;
   private int revision;

   @Override
   public void render(Graphics2D g, float mx, float my, PhoneOS os) {
      this.hits.clear();
      Device.World w = Device.get().world();
      int scale = SCALES[this.zoom];
      int cx = w.x() + this.panX;
      int cz = w.z() + this.panZ;
      long now = System.currentTimeMillis();
      if (cx != this.builtX || cz != this.builtZ || scale != this.builtScale || now - this.builtAt > 2000L) {
         int[] colors = Device.get().map(cx, cz, COLS, ROWS, scale);
         this.image.setRGB(0, 0, COLS, ROWS, colors, 0, COLS);
         this.builtX = cx;
         this.builtZ = cz;
         this.builtScale = scale;
         this.builtAt = now;
      }

      g.setColor(new Color(222, 222, 214));
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
      g.drawImage(this.image, 0, 0, PhoneOS.W, ROWS * CELL, null);
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      // The player: blue dot with a heading cone. Map up is north (-Z); yaw 0 faces south.
      float px = PhoneOS.W * 0.5F - (float)this.panX / scale * CELL;
      float py = ROWS * CELL * 0.5F - (float)this.panZ / scale * CELL;
      AffineTransform saved = g.getTransform();
      g.translate(px, py);
      g.rotate(Math.toRadians(w.yaw() + 180.0F));
      Path2D.Float cone = new Path2D.Float();
      cone.moveTo(0.0F, 0.0F);
      cone.lineTo(-26.0F, -58.0F);
      cone.quadTo(0.0F, -70.0F, 26.0F, -58.0F);
      cone.closePath();
      g.setPaint(new java.awt.RadialGradientPaint(0.0F, 0.0F, 66.0F, new float[]{0.0F, 1.0F}, new Color[]{new Color(0, 122, 255, 150), new Color(0, 122, 255, 0)}));
      g.fill(cone);
      g.setTransform(saved);
      g.setColor(new Color(0, 0, 0, 40));
      g.fill(new Ellipse2D.Float(px - 15.0F, py - 13.0F, 30.0F, 30.0F));
      g.setColor(Color.WHITE);
      g.fill(new Ellipse2D.Float(px - 15.0F, py - 15.0F, 30.0F, 30.0F));
      g.setColor(Ui.BLUE);
      g.fill(new Ellipse2D.Float(px - 11.0F, py - 11.0F, 22.0F, 22.0F));
      // Map buttons, top right.
      float bx = PhoneOS.W - 74.0F;
      g.setColor(new Color(250, 250, 250, 235));
      g.fill(Ui.round(bx, 80.0F, 56.0F, 168.0F, 12.0F));
      g.setColor(Ui.SEPARATOR);
      g.fillRect((int)bx, 136, 56, 1);
      g.fillRect((int)bx, 192, 56, 1);
      Icons.LOCATION.draw(g, bx + 28.0F, 108.0F, 22.0F, this.panX == 0 && this.panZ == 0 ? Ui.BLUE : Ui.GRAY);
      Icons.PLUS.draw(g, bx + 28.0F, 164.0F, 22.0F, Ui.GRAY);
      g.setColor(Ui.GRAY);
      g.setStroke(new BasicStroke(2.6F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.draw(new java.awt.geom.Line2D.Float(bx + 17.0F, 220.0F, bx + 39.0F, 220.0F));
      this.hits.add(bx, 80.0F, 56.0F, 56.0F, () -> {
         this.panX = 0;
         this.panZ = 0;
      });
      this.hits.add(bx, 136.0F, 56.0F, 56.0F, () -> this.zoom = Math.max(0, this.zoom - 1));
      this.hits.add(bx, 192.0F, 56.0F, 56.0F, () -> this.zoom = Math.min(SCALES.length - 1, this.zoom + 1));
      // Compass.
      g.setColor(new Color(250, 250, 250, 235));
      g.fill(new Ellipse2D.Float(bx + 4.0F, 262.0F, 48.0F, 48.0F));
      Ui.center(g, os.fonts.semibold(18.0F), Ui.RED, "N", bx + 28.0F, 293.0F);
      // Scale bar.
      int blocks = 100 * scale;
      float barW = (float)blocks / scale * CELL / 4.0F;
      Ui.text(g, os.fonts.semibold(14.0F), Color.BLACK, blocks / 4 + " blocks", Ui.MARGIN, 96.0F);
      g.setColor(Color.BLACK);
      g.fillRect((int)Ui.MARGIN, 104, (int)barW, 3);
      // Bottom sheet.
      g.setColor(new Color(0, 0, 0, 30));
      g.fill(Ui.round(0.0F, SHEET_Y - 2.0F, PhoneOS.W, PhoneOS.H - SHEET_Y + 40.0F, 24.0F));
      g.setColor(new Color(247, 247, 247));
      g.fill(Ui.round(0.0F, SHEET_Y, PhoneOS.W, PhoneOS.H - SHEET_Y + 40.0F, 24.0F));
      g.setColor(new Color(200, 200, 204));
      g.fill(Ui.round(PhoneOS.W * 0.5F - 24.0F, SHEET_Y + 8.0F, 48.0F, 6.0F, 3.0F));
      Ui.search(g, os, Ui.MARGIN, SHEET_Y + 26.0F, PhoneOS.W - Ui.MARGIN * 2.0F - 66.0F, "Search Maps", false, true);
      g.setColor(new Color(160, 164, 172));
      g.fill(new Ellipse2D.Float(PhoneOS.W - Ui.MARGIN - 50.0F, SHEET_Y + 24.0F, 50.0F, 50.0F));
      Ui.center(g, os.fonts.semibold(22.0F), Color.WHITE, w.player().isEmpty() ? "?" : w.player().substring(0, 1).toUpperCase(), PhoneOS.W - Ui.MARGIN - 25.0F, SHEET_Y + 57.0F);
      Ui.text(g, os.fonts.semibold(20.0F), Ui.LABEL, w.biome(), Ui.MARGIN, SHEET_Y + 110.0F);
      Ui.right(g, os.fonts.regular(18.0F), Ui.SECONDARY, "X " + w.x() + "   Y " + w.y() + "   Z " + w.z(), PhoneOS.W - Ui.MARGIN, SHEET_Y + 110.0F);
   }

   @Override
   public boolean press(float x, float y, PhoneOS os) {
      if (this.hits.press(x, y)) {
         this.revision++;
         return false;
      } else if (y < SHEET_Y) {
         this.dragging = true;
         this.dragX = x;
         this.dragY = y;
         this.dragPanX = this.panX;
         this.dragPanZ = this.panZ;
         return true;
      } else {
         return false;
      }
   }

   @Override
   public void drag(float x, float y, PhoneOS os) {
      if (this.dragging) {
         int scale = SCALES[this.zoom];
         this.panX = this.dragPanX - Math.round((x - this.dragX) / CELL * scale);
         this.panZ = this.dragPanZ - Math.round((y - this.dragY) / CELL * scale);
         this.revision++;
      }
   }

   @Override
   public void release(float x, float y, PhoneOS os) {
      this.dragging = false;
   }

   @Override
   public void scroll(float x, float y, double amount, PhoneOS os) {
      this.zoom = Math.max(0, Math.min(SCALES.length - 1, this.zoom + (amount > 0.0 ? -1 : 1)));
      this.revision++;
   }

   @Override
   public int stateHash() {
      Device.World w = Device.get().world();
      return ((this.revision * 31 + w.x()) * 31 + w.z()) * 31 + Math.round(w.yaw() / 3.0F) + (int)(System.currentTimeMillis() / 2000L);
   }
}
