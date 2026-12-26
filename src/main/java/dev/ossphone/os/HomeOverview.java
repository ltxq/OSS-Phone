package dev.ossphone.os;

import dev.ossphone.os.HomeLayout.Item;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** All pages of the home screen, made small: dragged into another order, hidden, deleted, or tapped to go there. */
final class HomeOverview {
   /** This part of a page is seen: without the status bar and the dock. */
   private static final float FROM = 76.0F;
   private static final float SEEN = 756.0F;
   private static final float TOP = 96.0F;

   private final HomeGrid grid;
   private final PhoneOS os;
   private final Map<List<Item>, float[]> places = new IdentityHashMap<>();
   private boolean open;
   private boolean settling;
   private boolean down;
   private float downX;
   private float downY;
   private List<Item> pressed;
   private List<Item> held;
   private boolean moved;
   private float dragX;
   private float dragY;

   HomeOverview(HomeGrid grid, PhoneOS os) {
      this.grid = grid;
      this.os = os;
   }

   boolean isOpen() {
      return this.open;
   }

   boolean moving() {
      return this.open && (this.held != null || this.settling);
   }

   void show() {
      this.open = true;
      this.down = false;
      this.held = null;
      this.places.clear();
   }

   void close() {
      this.open = false;
      this.down = false;
      this.held = null;
   }

   // ------------------------------------------------------------ places

   private List<List<Item>> all() {
      List<List<Item>> all = new ArrayList<>(this.grid.filled());
      all.addAll(this.grid.state().off);
      return all;
   }

   private boolean room() {
      return this.all().size() < HomeLayout.MOST_PAGES;
   }

   private int slots() {
      return this.all().size() + (this.room() ? 1 : 0);
   }

   private int columns() {
      int n = this.slots();
      return n <= 4 ? 2 : n <= 12 ? 3 : 4;
   }

   private float wide() {
      return switch (this.columns()) {
         case 2 -> 200.0F;
         case 3 -> 128.0F;
         default -> 98.0F;
      };
   }

   private float high() {
      return this.wide() * SEEN / PhoneOS.W;
   }

   private float x(int i) {
      int c = this.columns();
      float gap = (PhoneOS.W - c * this.wide()) / (c + 1);
      return gap + i % c * (this.wide() + gap);
   }

   private float y(int i) {
      return TOP + i / this.columns() * (this.high() + 44.0F);
   }

   private int slotAt(float x, float y) {
      for (int i = 0; i < this.slots(); i++) {
         if (x >= this.x(i) - 8.0F && x <= this.x(i) + this.wide() + 8.0F && y >= this.y(i) - 8.0F && y <= this.y(i) + this.high() + 36.0F) {
            return i;
         }
      }

      return -1;
   }

   private static int index(List<List<Item>> all, List<Item> page) {
      for (int i = 0; i < all.size(); i++) {
         // The same one: two pages may well be equal.
         if (all.get(i) == page) {
            return i;
         }
      }

      return -1;
   }

   // ------------------------------------------------------------ drawing

   void draw(Graphics2D g, float dt) {
      if (!this.open) {
         return;
      }

      this.os.frostHome(g, new java.awt.Rectangle(0, 0, PhoneOS.W, PhoneOS.H), new Color(0, 0, 0, 120));
      Ui.text(g, this.os.fonts.bold(30.0F), Color.WHITE, "Pages", 30.0F, 74.0F);
      g.setColor(new Color(255, 255, 255, 45));
      g.fill(Ui.round(PhoneOS.W - 118.0F, 41.0F, 88.0F, 44.0F, 22.0F));
      Ui.center(g, this.os.fonts.semibold(18.0F), Color.WHITE, "Done", PhoneOS.W - 74.0F, 69.5F);
      List<List<Item>> all = this.all();
      int shown = this.grid.filled().size();
      this.settling = false;
      float k = Math.min(1.0F, dt * 16.0F);
      for (int i = 0; i < all.size(); i++) {
         float x = this.x(i);
         float y = this.y(i);
         float[] at = this.places.computeIfAbsent(all.get(i), p -> new float[]{x, y});
         at[0] += (x - at[0]) * k;
         at[1] += (y - at[1]) * k;
         if (Math.abs(x - at[0]) + Math.abs(y - at[1]) < 0.4F) {
            at[0] = x;
            at[1] = y;
         } else {
            this.settling = true;
         }

         if (all.get(i) != this.held) {
            this.page(g, all.get(i), at[0], at[1], i < shown, all.size());
         }
      }

      if (this.room()) {
         Shape tile = Ui.round(this.x(all.size()), this.y(all.size()), this.wide(), this.high(), 20.0F);
         g.setColor(new Color(255, 255, 255, 30));
         g.fill(tile);
         g.setColor(new Color(255, 255, 255, 130));
         g.setStroke(new BasicStroke(2.5F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1.0F, new float[]{8.0F, 8.0F}, 0.0F));
         g.draw(tile);
         Icons.PLUS.draw(g, this.x(all.size()) + this.wide() * 0.5F, this.y(all.size()) + this.high() * 0.5F, 30.0F, Color.WHITE);
      }

      if (this.held != null) {
         this.page(g, this.held, this.dragX - this.wide() * 0.5F, this.dragY - this.high() * 0.5F, true, all.size());
      }
   }

   private void page(Graphics2D g, List<Item> items, float x, float y, boolean on, int count) {
      float w = this.wide();
      float h = this.high();
      Shape tile = Ui.round(x, y, w, h, 20.0F);
      AffineTransform old = g.getTransform();
      Shape clip = g.getClip();
      Composite whole = g.getComposite();
      g.clip(tile);
      if (!on) {
         g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.4F));
      }

      double k = w / PhoneOS.W;
      g.translate(x, y);
      g.scale(k, k);
      g.translate(0.0, -FROM);
      BufferedImage wall = this.os.homeWall();
      if (wall != null) {
         g.drawImage(wall, 0, 0, PhoneOS.W, PhoneOS.H, null);
      }

      this.grid.small(g, items);
      g.setTransform(old);
      g.setClip(clip);
      g.setComposite(whole);
      boolean here = on && this.grid.here(items);
      g.setColor(new Color(255, 255, 255, here ? 255 : 70));
      g.setStroke(new BasicStroke(here ? 3.5F : 1.5F));
      g.draw(tile);
      // A check: it is on the home screen.
      float cx = x + w * 0.5F;
      float cy = y + h + 20.0F;
      Ellipse2D ring = new Ellipse2D.Float(cx - 12.0F, cy - 12.0F, 24.0F, 24.0F);
      if (on) {
         g.setColor(Ui.BLUE);
         g.fill(ring);
         Icons.CHECK.draw(g, cx, cy, 14.0F, Color.WHITE);
      } else {
         g.setColor(new Color(255, 255, 255, 170));
         g.setStroke(new BasicStroke(2.0F));
         g.draw(ring);
      }

      if (!on || this.grid.filled().size() > 1) {
         HomeGrid.badge(g, x + 4.0F, y + 4.0F);
      }
   }

   // ------------------------------------------------------------ fingers

   void press(float x, float y) {
      this.down = true;
      this.moved = false;
      this.downX = x;
      this.downY = y;
      int i = this.slotAt(x, y);
      List<List<Item>> all = this.all();
      this.pressed = i >= 0 && i < all.size() ? all.get(i) : null;
   }

   void drag(float x, float y) {
      if (!this.down) {
         return;
      }

      if (!this.moved && Math.hypot(x - this.downX, y - this.downY) > 10.0) {
         this.moved = true;
         // Hidden ones have no order.
         this.held = index(this.grid.filled(), this.pressed) >= 0 ? this.pressed : null;
      }

      this.dragX = x;
      this.dragY = y;
      if (this.held != null) {
         int from = index(this.grid.filled(), this.held);
         int to = this.slotAt(x, y);
         if (from >= 0 && to >= 0 && to != from && to < this.grid.filled().size()) {
            this.grid.movePage(from, to);
         }
      }

      this.grid.changed();
   }

   void release(float x, float y) {
      if (!this.down) {
         return;
      }

      this.down = false;
      if (this.held != null) {
         this.places.put(this.held, new float[]{this.dragX - this.wide() * 0.5F, this.dragY - this.high() * 0.5F});
         this.held = null;
         this.grid.keep();
      } else if (!this.moved) {
         this.tap(this.downX, this.downY);
      }

      this.grid.changed();
   }

   private void tap(float x, float y) {
      List<List<Item>> all = this.all();
      int shown = this.grid.filled().size();
      for (int i = 0; i < all.size(); i++) {
         if ((i >= shown || shown > 1) && Math.hypot(x - this.x(i) - 4.0F, y - this.y(i) - 4.0F) < 24.0) {
            this.grid.deletePage(all.get(i));
            return;
         }
      }

      int i = this.slotAt(x, y);
      if (y < TOP - 8.0F || i < 0) {
         this.close();
      } else if (i == all.size()) {
         this.close();
         this.grid.newPage();
      } else if (i >= shown) {
         this.grid.showPage(all.get(i));
      } else if (y > this.y(i) + this.high()) {
         this.grid.hidePage(all.get(i));
      } else {
         this.close();
         this.grid.go(i);
      }
   }
}
