package dev.ossphone.os;

import dev.ossphone.OssConfig;
import dev.ossphone.os.PhoneOS.AppEntry;
import dev.ossphone.os.icons.AppIcons;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The apps on the home screen: in the player's own order, some of them in folders. While they are arranged they wiggle
 * and are dragged: between two others, or onto one to make a folder.
 */
final class HomeGrid {
   private static final float ICON = PhoneOS.ICON;
   private static final int MOST = 20;
   private static final Set<String> GAMES = Set.of("rush", "pool", "chess", "sports");

   /** An app, or a folder with a name. */
   private static final class Slot {
      final List<AppEntry> apps = new ArrayList<>();
      /** Null for an app by itself. */
      String name;
      float x = Float.NaN;
      float y;

      Slot(String name) {
         this.name = name;
      }
   }

   private final PhoneOS os;
   private final List<Slot> slots = new ArrayList<>();
   private int revision;
   private boolean arranging;
   private Slot dragged;
   private float dragX;
   private float dragY;
   /** Dropped now, the dragged app would go into this one. */
   private Slot onto;
   private Slot folder;
   private long folderAt;
   private TextEdit naming;

   HomeGrid(PhoneOS os) {
      this.os = os;
   }

   // ------------------------------------------------------------ what is where

   /** These apps are to be seen: where they were, new ones at the end. */
   void set(List<AppEntry> apps) {
      List<AppEntry> left = new ArrayList<>(apps);
      List<Slot> next = new ArrayList<>();
      for (List<String> kept : stored()) {
         if (kept.isEmpty()) {
            continue;
         }

         Slot s = new Slot(kept.get(0).isEmpty() ? null : kept.get(0));
         for (String id : kept.subList(1, kept.size())) {
            left.stream().filter(e -> e.id.equals(id)).findFirst().ifPresent(e -> {
               left.remove(e);
               s.apps.add(e);
            });
         }

         if (s.name == null && s.apps.size() > 1) {
            s.name = nameFor(s.apps);
         }

         if (!s.apps.isEmpty()) {
            next.add(s);
         }
      }

      for (AppEntry e : left) {
         Slot s = new Slot(null);
         s.apps.add(e);
         next.add(s);
      }

      this.slots.clear();
      this.slots.addAll(next);
      this.folder = null;
      this.naming = null;
      this.dragged = null;
      this.revision++;
   }

   private static List<List<String>> stored() {
      try {
         return OssConfig.get().home();
      } catch (RuntimeException | LinkageError e) {
         return List.of();
      }
   }

   private void keep() {
      this.slots.removeIf(s -> s.apps.isEmpty());
      this.revision++;
      List<List<String>> out = new ArrayList<>();
      for (Slot s : this.slots) {
         List<String> one = new ArrayList<>();
         one.add(s.name == null ? "" : s.name);
         s.apps.forEach(e -> one.add(e.id));
         out.add(one);
      }

      try {
         OssConfig.get().setHome(out);
      } catch (RuntimeException | LinkageError e) {
         // Then it is as it was after the next start.
      }
   }

   private static String nameFor(List<AppEntry> apps) {
      return apps.stream().allMatch(e -> GAMES.contains(e.id)) ? "Games" : "Folder";
   }

   int hash() {
      return this.revision * 31 + this.slots.size() + (this.folder == null ? 0 : 1009) + (this.arranging ? 2003 : 0) + (this.naming == null ? 0 : this.naming.hashCode());
   }

   boolean moving() {
      return this.arranging || this.folder != null && System.nanoTime() - this.folderAt < 260_000_000L || this.slots.stream().anyMatch(s -> !Float.isNaN(s.x) && this.away(s));
   }

   private boolean away(Slot s) {
      int i = this.slots.indexOf(s);
      return Math.abs(s.x - cellX(i)) + Math.abs(s.y - cellY(i)) > 0.6F;
   }

   private static float cellX(int i) {
      return i < 4 ? PhoneOS.COL_X[2 + i % 2] : PhoneOS.COL_X[(i - 4) % 4];
   }

   private static float cellY(int i) {
      return PhoneOS.TOP + (i < 4 ? i / 2 : 2 + (i - 4) / 4) * PhoneOS.ROW_PITCH;
   }

   private Slot slotAt(float x, float y) {
      for (int i = 0; i < this.slots.size(); i++) {
         if (x >= cellX(i) && x <= cellX(i) + ICON && y >= cellY(i) && y <= cellY(i) + ICON) {
            return this.slots.get(i);
         }
      }

      return null;
   }

   boolean folderOpen() {
      return this.folder != null;
   }

   AppEntry appAt(float x, float y) {
      if (this.folder != null) {
         for (int i = 0; i < this.folder.apps.size(); i++) {
            float ax = this.inX(i);
            float ay = this.inY(i);
            if (x >= ax && x <= ax + ICON && y >= ay && y <= ay + ICON) {
               return this.folder.apps.get(i);
            }
         }

         return null;
      }

      Slot s = this.slotAt(x, y);
      return s == null || s.name != null ? null : s.apps.get(0);
   }

   // ------------------------------------------------------------ drawing

   void draw(Graphics2D g, float mx, float my, float dt) {
      if (this.folder != null) {
         mx = -1000.0F;
      }

      this.settle(false);
      double now = System.nanoTime() / 1.0E9;
      for (int i = 0; i < this.slots.size(); i++) {
         Slot s = this.slots.get(i);
         float tx = cellX(i);
         float ty = cellY(i);
         if (Float.isNaN(s.x)) {
            s.x = tx;
            s.y = ty;
         }

         float k = Math.min(1.0F, dt * 16.0F);
         s.x += (tx - s.x) * k;
         s.y += (ty - s.y) * k;
         if (Math.abs(tx - s.x) + Math.abs(ty - s.y) < 0.6F) {
            s.x = tx;
            s.y = ty;
         }

         if (s != this.dragged) {
            AffineTransform old = g.getTransform();
            if (this.arranging) {
               g.rotate(Math.sin(now * 14.0 + i * 1.7) * 0.022, s.x + ICON * 0.5, s.y + ICON * 0.5);
            }

            if (s == this.onto) {
               g.setColor(new Color(255, 255, 255, 110));
               g.fill(Ui.round(s.x - 9.0F, s.y - 9.0F, ICON + 18.0F, ICON + 18.0F, 28.0F));
            }

            this.icon(g, s, s.x, s.y, mx, my);
            g.setTransform(old);
         }
      }

      if (this.arranging) {
         Font f = this.os.fonts.semibold(18.0F);
         g.setColor(new Color(0, 0, 0, 110));
         g.fill(Ui.round(40.0F, 846.0F, PhoneOS.W - 80.0F, 46.0F, 23.0F));
         Ui.text(g, f, Color.WHITE, "Drag to move, or onto another app", 62.0F, 875.0F);
         Ui.right(g, this.os.fonts.bold(18.0F), new Color(130, 200, 255), "Done", PhoneOS.W - 62.0F, 875.0F);
      }

      if (this.dragged != null) {
         AffineTransform old = g.getTransform();
         g.translate(this.dragX, this.dragY);
         g.scale(1.12, 1.12);
         this.icon(g, this.dragged, -ICON * 0.5F, -ICON * 0.5F, -1000.0F, -1000.0F);
         g.setTransform(old);
      }
   }

   private void icon(Graphics2D g, Slot s, float x, float y, float mx, float my) {
      if (s.name == null) {
         this.os.drawIcon(g, s.apps.get(0), x, y, true, mx, my);
         return;
      }

      g.setColor(new Color(255, 255, 255, mx >= x && mx <= x + ICON && my >= y && my <= y + ICON ? 130 : 95));
      g.fill(AppIcons.shape(x, y, ICON));
      for (int i = 0; i < Math.min(9, s.apps.size()); i++) {
         AppIcons.draw(g, s.apps.get(i).id, x + 11.0F + i % 3 * 22.0F, y + 11.0F + i / 3 * 22.0F, 18.0F);
      }

      Font f = this.os.fonts.thaiBold(15.5F);
      PhoneOS.shadowed(g, f, Ui.fit(g, f, s.name, 116.0F), x + ICON * 0.5F, y + ICON + 21.0F);
      for (AppEntry e : s.apps) {
         // Apps close into their folder.
         e.lastX = x;
         e.lastY = y;
      }
   }

   private static final float PANEL_X = 36.0F;

   private float panelTop() {
      int rows = (this.folder.apps.size() + 2) / 3;
      return 500.0F - rows * 62.0F;
   }

   private float inX(int i) {
      return PANEL_X + 36.0F + i % 3 * 142.0F;
   }

   private float inY(int i) {
      return this.panelTop() + 34.0F + i / 3 * PhoneOS.ROW_PITCH;
   }

   void drawFolder(Graphics2D g, float mx, float my) {
      if (this.folder == null) {
         return;
      }

      float t = Math.min(1.0F, (System.nanoTime() - this.folderAt) / 2.0E8F);
      t = 1.0F - (1.0F - t) * (1.0F - t);
      java.awt.Composite old = g.getComposite();
      AffineTransform at = g.getTransform();
      g.setComposite(java.awt.AlphaComposite.getInstance(java.awt.AlphaComposite.SRC_OVER, t));
      g.setColor(new Color(0, 0, 0, 90));
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      g.translate(this.folder.x + ICON * 0.5F, this.folder.y + ICON * 0.5F);
      double k = 0.7 + 0.3 * t;
      g.scale(k, k);
      g.translate(-this.folder.x - ICON * 0.5F, -this.folder.y - ICON * 0.5F);
      int rows = (this.folder.apps.size() + 2) / 3;
      float top = this.panelTop();
      this.os.frostHome(g, Ui.round(PANEL_X, top, PhoneOS.W - PANEL_X * 2.0F, rows * PhoneOS.ROW_PITCH + 40.0F, 44.0F), new Color(255, 255, 255, 70));
      Font f = this.os.fonts.thaiBold(32.0F);
      if (this.naming != null) {
         g.setColor(new Color(255, 255, 255, 60));
         g.fill(Ui.round(PANEL_X, top - 78.0F, PhoneOS.W - PANEL_X * 2.0F, 54.0F, 16.0F));
         String shown = dev.ossphone.os.apps.MessagesApp.tail(g, f, this.naming.text(), 360.0F);
         Ui.center(g, f, Color.WHITE, shown, PhoneOS.W * 0.5F, top - 40.0F);
         if (System.currentTimeMillis() / 530L % 2L == 0L) {
            g.setColor(Color.WHITE);
            g.fillRect((int)(PhoneOS.W * 0.5F + Ui.width(g, f, shown) * 0.5F) + 3, (int)top - 68, 3, 34);
         }
      } else {
         Ui.center(g, f, Color.WHITE, Ui.fit(g, f, this.folder.name, 420.0F), PhoneOS.W * 0.5F, top - 40.0F);
      }

      for (int i = 0; i < this.folder.apps.size(); i++) {
         this.os.drawIcon(g, this.folder.apps.get(i), this.inX(i), this.inY(i), true, mx, my);
      }

      g.setTransform(at);
      g.setComposite(old);
   }

   // ------------------------------------------------------------ input

   /** While arranging, every press is for that. */
   boolean press(float x, float y) {
      if (!this.arranging) {
         return false;
      }

      Slot s = this.slotAt(x, y);
      if (s == null) {
         this.arranging = false;
         this.revision++;
      } else {
         this.dragged = s;
         this.dragX = x;
         this.dragY = y;
      }

      return true;
   }

   /** Where the dragged one would push another away, and since when: only after a moment, or no app could be dropped on. */
   private Slot beside;
   private long besideAt;
   private static final long WAIT_NANOS = 240_000_000L;

   private void settle(boolean now) {
      if (this.beside != null && this.dragged != null && (now || System.nanoTime() - this.besideAt > WAIT_NANOS)) {
         int i = this.slots.indexOf(this.beside);
         this.beside = null;
         if (i >= 0) {
            this.slots.remove(this.dragged);
            this.slots.add(Math.min(i, this.slots.size()), this.dragged);
            this.revision++;
         }
      }
   }

   void drag(float x, float y) {
      if (this.dragged == null) {
         return;
      }

      this.dragX = x;
      this.dragY = y;
      this.onto = null;
      Slot was = this.beside;
      this.beside = null;
      for (int i = 0; i < this.slots.size(); i++) {
         float dx = x - cellX(i) - ICON * 0.5F;
         float dy = y - cellY(i) - ICON * 0.5F;
         if (Math.abs(dx) > 62.0F || Math.abs(dy) > 62.0F || this.slots.get(i) == this.dragged) {
            continue;
         }

         if (Math.hypot(dx, dy) < 32.0 && this.dragged.name == null) {
            this.onto = this.slots.get(i);
         } else {
            this.beside = this.slots.get(i);
            this.besideAt = this.beside == was ? this.besideAt : System.nanoTime();
            this.settle(false);
         }

         return;
      }

      // Below the last one: to the end.
      int last = this.slots.size() - 1;
      if (y > cellY(last) + ICON + 30.0F || y > cellY(last) && x > cellX(last) + ICON + 20.0F) {
         this.slots.remove(this.dragged);
         this.slots.add(this.dragged);
      }
   }

   void release() {
      if (this.dragged == null) {
         return;
      }

      this.settle(true);
      Slot s = this.dragged;
      this.dragged = null;
      if (this.onto != null) {
         this.join(s, this.onto);
         this.onto = null;
      } else {
         s.x = this.dragX - ICON * 0.5F;
         s.y = this.dragY - ICON * 0.5F;
      }

      this.keep();
   }

   private void join(Slot from, Slot to) {
      to.apps.addAll(from.apps);
      from.apps.clear();
      if (to.name == null) {
         to.name = nameFor(to.apps);
      }
   }

   /** A tap that hit no app. */
   boolean tap(float x, float y) {
      if (this.folder != null) {
         float top = this.panelTop();
         if (y > top - 84.0F && y < top - 20.0F) {
            this.rename();
         } else {
            this.leave();
         }

         return true;
      }

      Slot s = this.slotAt(x, y);
      if (s != null && s.name != null) {
         this.folder = s;
         this.folderAt = System.nanoTime();
         return true;
      }

      return false;
   }

   void leave() {
      this.named();
      this.folder = null;
   }

   /** An app opens: nothing is arranged any more. */
   void stop() {
      this.arranging = false;
      this.dragged = null;
      this.onto = null;
      this.leave();
   }

   boolean back() {
      if (this.naming != null) {
         this.naming = null;
      } else if (this.folder != null) {
         this.leave();
      } else if (this.arranging) {
         this.arranging = false;
         this.revision++;
      } else {
         return false;
      }

      return true;
   }

   void menu(Menu m, float x, float y, AppEntry app) {
      Slot s = this.folder != null ? this.folder : this.slotAt(x, y);
      if (this.folder != null) {
         if (app != null) {
            m.add("Take out of Folder", Icons.FOLDER, () -> this.takeOut(s, app));
         }
      } else if (s != null && s.name != null) {
         m.add("Rename", Icons.LETTERS, () -> {
            this.folder = s;
            this.folderAt = System.nanoTime();
            this.rename();
         });
         m.add(this.slots.size() + s.apps.size() - 1 <= MOST, "Take All Apps Out", Icons.GRID, () -> {
            int at = this.slots.indexOf(s);
            this.slots.remove(s);
            for (AppEntry e : s.apps) {
               Slot one = new Slot(null);
               one.apps.add(e);
               this.slots.add(at++, one);
            }

            this.keep();
         });
      } else if (s != null && this.slots.size() > 1) {
         m.add("Add to Folder", Icons.FOLDER, () -> {
            Menu which = new Menu();
            for (Slot f : this.slots) {
               if (f.name != null) {
                  which.add(f.name, Icons.FOLDER, () -> {
                     this.join(s, f);
                     this.keep();
                  });
               }
            }

            which.add("New Folder", Icons.PLUS, () -> {
               s.name = nameFor(s.apps);
               this.keep();
               this.folder = s;
               this.folderAt = System.nanoTime();
               this.rename();
            });
            this.os.show(which, x, y);
         });
      }

      if (this.folder == null) {
         m.add("Edit Home Screen", Icons.GRID, () -> {
            this.arranging = true;
            this.revision++;
         });
      }
   }

   private void takeOut(Slot from, AppEntry app) {
      from.apps.remove(app);
      Slot one = new Slot(null);
      one.apps.add(app);
      this.slots.add(this.slots.indexOf(from) + 1, one);
      if (from.apps.isEmpty()) {
         this.folder = null;
         this.naming = null;
      }

      this.keep();
   }

   // ------------------------------------------------------------ a folder's name

   boolean writing() {
      return this.naming != null;
   }

   private void rename() {
      this.naming = new TextEdit(this.folder.name, 24);
      this.naming.key(Keys.ALL);
   }

   private void named() {
      if (this.naming != null && this.folder != null && !this.naming.text().isBlank()) {
         this.folder.name = this.naming.text().strip();
         this.keep();
      }

      this.naming = null;
   }

   void typed(String text) {
      this.naming.insert(text);
   }

   void key(int key) {
      if (Keys.enter(key)) {
         this.named();
      } else {
         this.naming.key(key);
      }
   }
}
