package dev.ossphone.os.apps;

import dev.ossphone.os.Lang;
import dev.ossphone.air.AirItem;
import dev.ossphone.maps.GroundView;
import dev.ossphone.maps.PinLook;
import dev.ossphone.maps.Places;
import dev.ossphone.os.Device;
import dev.ossphone.os.Hits;
import dev.ossphone.os.Icons;
import dev.ossphone.os.Keys;
import dev.ossphone.os.Menu;
import dev.ossphone.os.PhoneApp;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.util.List;

/**
 * A top-down map of the world around the player, like a held map item but live and zoomable. Ground the player has
 * been to stays on it (see {@link dev.ossphone.maps.Atlas}), and pins mark places, the player's own or sent with Air.
 */
public final class MapsApp implements PhoneApp {
   private static final int CELL = 4;
   private static final int ROWS = PhoneOS.H / CELL;
   private static final int[] SCALES = {1, 2, 4, 8};
   private static final float SHEET_Y = 880.0F;
   private final Hits hits = new Hits();
   /** How wide the map is: in the whole window more than the phone. What lies on it keeps its width. */
   private int w = PhoneOS.W;
   private final GroundView ground = new GroundView(new GroundView.Source() {
      @Override
      public int[] read(int cx, int cz, int cols, int rows, int scale) {
         return Device.get().map(cx, cz, cols, rows, scale);
      }

      @Override
      public boolean ready(int cx, int cz, int cols, int rows, int scale) {
         return Device.get().mapReady(cx, cz, cols, rows, scale);
      }
   });
   private String where = "";
   private int[] colors = new int[0];
   private int zoom = 1;
   /** Blocks a cell is wide right now: on its way to what {@link #zoom} says. */
   private double scale = SCALES[1];
   /** Where the player is on the map: it glides from block to block. */
   private double atX;
   private double atZ;
   private boolean glides;
   private long movedAt;
   private double panX;
   private double panZ;
   private boolean dragging;
   private float dragX;
   private float dragY;
   private double dragPanX;
   private double dragPanZ;
   private int revision;
   private static final Color PIN = new Color(234, 67, 53);
   private Places.Place selected;
   /** Colors and signs are shown under the pin. */
   private boolean looking;
   private boolean renaming;
   /** The list of places over the map. */
   private boolean listing;
   private float listScroll;
   private String typed = "";
   private boolean askForget;
   private volatile long savedBytes = -1L;
   private long savedAsked;

   @Override
   public void render(Graphics2D g, float mx, float my, PhoneOS os) {
      this.hits.clear();
      Device.World w = Device.get().world();
      this.w = Math.round(os.w());
      this.move(w);
      double scale = this.scale;
      double cx = this.atX + this.panX;
      double cz = this.atZ + this.panZ;
      this.ground(g, w, cx, cz);

      // The player: blue dot with a heading cone. Map up is north (-Z); yaw 0 faces south.
      float px = this.w * 0.5F - (float)(this.panX / scale * CELL);
      float py = ROWS * CELL * 0.5F - (float)(this.panZ / scale * CELL);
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
      this.way(g, w, px, py, cx, cz, scale);
      this.aim(g, os, cx, cz);
      this.pins(g, os, w, cx, cz, scale);
      // Map buttons, top right.
      float bx = this.w - 74.0F;
      g.setColor(Ui.BAR);
      g.fill(Ui.round(bx, 80.0F, 56.0F, 168.0F, 12.0F));
      g.setColor(Ui.SEPARATOR);
      g.fillRect((int)bx, 136, 56, 1);
      g.fillRect((int)bx, 192, 56, 1);
      Icons.LOCATION.draw(g, bx + 28.0F, 108.0F, 22.0F, this.panX == 0.0 && this.panZ == 0.0 ? Ui.BLUE : Ui.GRAY);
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
      g.setColor(Ui.BAR);
      g.fill(new Ellipse2D.Float(bx + 4.0F, 262.0F, 48.0F, 48.0F));
      Ui.center(g, os.fonts.semibold(18.0F), Ui.RED, "N", bx + 28.0F, 293.0F);
      // Scale bar.
      int blocks = 100 * SCALES[this.zoom];
      float barW = (float)(blocks / scale * CELL / 4.0);
      Ui.text(g, os.fonts.semibold(14.0F), Ui.LABEL, blocks / 4 + " blocks", Ui.MARGIN, 96.0F);
      g.setColor(Ui.LABEL);
      g.fillRect((int)Ui.MARGIN, 104, (int)barW, 3);
      // Mark this place.
      g.setColor(Ui.BAR);
      g.fill(new Ellipse2D.Float(bx + 4.0F, 322.0F, 48.0F, 48.0F));
      Icons.PIN.draw(g, bx + 28.0F, 346.0F, 26.0F, PIN);
      this.hits.add(bx, 318.0F, 56.0F, 56.0F, () -> this.mark(w));
      g.setColor(Ui.BAR);
      g.fill(new Ellipse2D.Float(bx + 4.0F, 382.0F, 48.0F, 48.0F));
      os.corners(g, this.hits, bx + 28.0F, 406.0F, Ui.GRAY);
      if (this.listing) {
         this.places(g, os, w);
         return;
      }

      // Bottom sheet.
      float sheet = this.sheet();
      g.setColor(new Color(0, 0, 0, 30));
      g.fill(Ui.round(0.0F, sheet - 2.0F, PhoneOS.W, PhoneOS.H - sheet + 40.0F, 24.0F));
      g.setColor(Ui.SHEET);
      g.fill(Ui.round(0.0F, sheet, PhoneOS.W, PhoneOS.H - sheet + 40.0F, 24.0F));
      g.setColor(Ui.HANDLE);
      g.fill(Ui.round(PhoneOS.W * 0.5F - 24.0F, sheet + 8.0F, 48.0F, 6.0F, 3.0F));
      // Presses on the sheet stay on the sheet.
      this.hits.add(0.0F, sheet, PhoneOS.W, PhoneOS.HOME_BAR_ZONE - sheet, () -> {
      });
      Places.Place p = this.selected;
      if (p != null) {
         this.placeSheet(g, os, w, p);
         return;
      }

      Ui.search(g, os, Ui.MARGIN, SHEET_Y + 26.0F, PhoneOS.W - Ui.MARGIN * 2.0F - 66.0F, "Search Places", false, false);
      this.hits.add(Ui.MARGIN, SHEET_Y + 20.0F, PhoneOS.W - Ui.MARGIN * 2.0F, 58.0F, this::openList);
      g.setColor(new Color(160, 164, 172));
      g.fill(new Ellipse2D.Float(PhoneOS.W - Ui.MARGIN - 50.0F, SHEET_Y + 24.0F, 50.0F, 50.0F));
      Ui.center(g, os.fonts.semibold(22.0F), Color.WHITE, w.player().isEmpty() ? "?" : w.player().substring(0, 1).toUpperCase(), PhoneOS.W - Ui.MARGIN - 25.0F, SHEET_Y + 57.0F);
      Ui.text(g, os.fonts.semibold(20.0F), Ui.LABEL, w.biome(), Ui.MARGIN, SHEET_Y + 110.0F);
      Ui.right(g, os.fonts.regular(18.0F), Ui.SECONDARY, "X " + w.x() + "   Y " + w.y() + "   Z " + w.z(), PhoneOS.W - Ui.MARGIN, SHEET_Y + 110.0F);
   }

   private void move(Device.World w) {
      long now = System.nanoTime();
      double dt = Math.min(0.05, (now - this.movedAt) / 1.0E9);
      this.movedAt = now;
      double to = SCALES[this.zoom];
      // In equal steps for the eye: each takes as long from 1 to 2 as from 4 to 8.
      double left = Math.log(to / this.scale) * Math.exp(-dt * 16.0);
      this.scale = Math.abs(left) < 0.004 ? to : to / Math.exp(left);
      String here = Device.get().worldName() + "/" + w.dimension();
      if (!here.equals(this.where)) {
         this.where = here;
         this.ground.clear();
         this.atX = w.x();
         this.atZ = w.z();
      }

      double dx = w.x() - this.atX;
      double dz = w.z() - this.atZ;
      double far = Math.hypot(dx, dz);
      double part = 1.0 - Math.exp(-dt * 9.0);
      this.glides = far > 0.06 * this.scale && far < 40.0;
      this.atX = this.glides ? this.atX + dx * part : w.x();
      this.atZ = this.glides ? this.atZ + dz * part : w.z();
   }

   /** The ground, as far as it is there; the rest comes a moment later. */
   private void ground(Graphics2D g, Device.World w, double cx, double cz) {
      int scale = SCALES[this.zoom];
      double high = PhoneOS.H / (double)CELL;
      double wide = this.w / (double)CELL;
      this.ground.want(scale, (int)Math.floor(cx / scale - wide * 0.5), (int)Math.floor(cz / scale - high * 0.5), (int)Math.ceil(wide) + 1, (int)Math.ceil(high) + 1, w.x(), w.z());
      // Cells of the scale it goes to; on the way there they are a little larger or smaller.
      double side = CELL * scale / this.scale;
      double left = cx / scale - this.w * 0.5 / side;
      double top = cz / scale - PhoneOS.H * 0.5 / side;
      // One more at each edge: what is half a pixel wide.
      int firstX = (int)Math.floor(left) - 1;
      int firstZ = (int)Math.floor(top) - 1;
      int cols = (int)Math.ceil(this.w / side) + 4;
      int rows = (int)Math.ceil(PhoneOS.H / side) + 4;
      if (this.colors.length < cols * rows) {
         this.colors = new int[cols * rows];
      }

      this.ground.cells(this.colors, scale, firstX, firstZ, cols, rows);
      int none = Ui.shade(0xFFDEDED6, 0xFF1E2024).getRGB() & 0xFFFFFF;
      boolean dark = Ui.dark();
      for (int i = 0, n = cols * rows; i < n; i++) {
         int c = this.colors[i] == 0 ? none : this.colors[i] & 0xFFFFFF;
         // Dimmed here, where it is a few cells and not each pixel of the window.
         this.colors[i] = dark ? dim(c >> 16, 8) << 16 | dim(c >> 8 & 255, 10) << 8 | dim(c & 255, 18) : c;
      }

      dev.ossphone.camera.Scaler.squares(g, this.colors, cols, rows, firstX, firstZ, left, top, side, this.w, PhoneOS.H);
   }

   private static int dim(int v, int to) {
      return (v * 145 + to * 110) / 255;
   }

   // ------------------------------------------------------------ places

   /** The cross in the middle: where a new pin goes. Around the player's dot while the map is not moved. */
   private void aim(Graphics2D g, PhoneOS os, double cx, double cz) {
      float x = this.w * 0.5F;
      float y = ROWS * CELL * 0.5F;
      boolean moved = this.panX != 0.0 || this.panZ != 0.0;
      float from = moved ? 7.0F : 21.0F;
      float to = from + 17.0F;
      Path2D.Float cross = new Path2D.Float();
      for (int i = 0; i < 4; i++) {
         int dx = i == 0 ? 1 : i == 1 ? -1 : 0;
         int dy = i == 2 ? 1 : i == 3 ? -1 : 0;
         cross.moveTo(x + dx * from, y + dy * from);
         cross.lineTo(x + dx * to, y + dy * to);
      }

      // White edges: it has to show on grass, water and snow alike.
      g.setColor(new Color(255, 255, 255, 235));
      g.setStroke(new BasicStroke(8.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.draw(cross);
      g.setColor(PIN);
      g.setStroke(new BasicStroke(3.6F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.draw(cross);
      if (moved && this.selected == null) {
         Font f = os.fonts.semibold(15.0F);
         String at = "X " + Math.round(cx) + "   Z " + Math.round(cz);
         float w = Ui.width(g, f, at) + 24.0F;
         g.setColor(new Color(20, 20, 24, 190));
         g.fill(Ui.round(x - w * 0.5F, y + 38.0F, w, 30.0F, 15.0F));
         Ui.center(g, f, Color.WHITE, at, x, y + 58.5F);
      }
   }

   /** Where the sheet starts: higher with a pin on it. */
   private float sheet() {
      return this.selected == null ? SHEET_Y : this.looking ? 642.0F : 810.0F;
   }

   /** From the player to the pin that leads. */
   private void way(Graphics2D g, Device.World w, float px, float py, double cx, double cz, double scale) {
      Places.Place p = Places.guide();
      if (p == null || !p.dimension.equals(w.dimension())) {
         return;
      }

      float x = this.w * 0.5F + (float)((p.x - cx) / scale * CELL);
      float y = ROWS * CELL * 0.5F + (float)((p.z - cz) / scale * CELL);
      double d = Math.hypot(x - px, y - py);
      if (d < 26.0) {
         return;
      }

      // Not longer than it can be seen: dots on a line of thousands of blocks take their time.
      double k = Math.min(1.0, 2600.0 / d);
      java.awt.geom.Line2D line = new java.awt.geom.Line2D.Double(px + (x - px) * 20.0 / d, py + (y - py) * 20.0 / d, px + (x - px) * k, py + (y - py) * k);
      g.setColor(new Color(255, 255, 255, 220));
      g.setStroke(new BasicStroke(10.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1.0F, new float[]{0.1F, 15.0F}, 0.0F));
      g.draw(line);
      g.setColor(Ui.BLUE);
      g.setStroke(new BasicStroke(7.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1.0F, new float[]{0.1F, 15.0F}, 0.0F));
      g.draw(line);
   }

   private Menu pinMenu(PhoneOS os, Places.Place p) {
      boolean led = p == Places.guide();
      return new Menu().add(led ? "Stop Guiding" : "Go There", Icons.LOCATION, () -> Places.guide(led ? null : p)).add("Color and Icon", Icons.PALETTE, () -> {
         this.select(p);
         this.looking = true;
      }).add("Name", Icons.LETTERS, () -> os.ask("Name", p.name, p.name, to -> {
         if (!to.isBlank()) {
            Places.rename(p, to.strip());
            this.revision++;
         }
      })).add("Copy Position", Icons.COPY, () -> {
         Device.get().copy(p.x + " " + p.y + " " + p.z);
         os.undo("Position copied", null);
      }).add("Share", Icons.SHARE, () -> AirApp.share(os, AirItem.place(p))).red("Delete", Icons.TRASH, () -> this.delete(os, p));
   }

   private void delete(PhoneOS os, Places.Place p) {
      Runnable back = Places.remove(p);
      this.renaming = false;
      if (this.selected == p) {
         this.selected = null;
      }

      this.revision++;
      os.undo("Pin deleted", () -> {
         back.run();
         this.revision++;
      });
   }

   @Override
   public Menu menu(float x, float y, PhoneOS os) {
      return this.hits.menu(x, y);
   }

   private void pins(Graphics2D g, PhoneOS os, Device.World w, double cx, double cz, double scale) {
      if (this.selected != null && !Places.all().contains(this.selected)) {
         this.select(null);
      }

      Font f = os.fonts.thaiBold(16.0F);
      for (Places.Place p : Places.all()) {
         if (!p.dimension.equals(w.dimension())) {
            continue;
         }

         float x = this.w * 0.5F + (float)((p.x - cx) / scale * CELL);
         float y = ROWS * CELL * 0.5F + (float)((p.z - cz) / scale * CELL);
         if (x < -20.0F || x > this.w + 20.0F || y < 60.0F || y > this.sheet() + 30.0F && x < PhoneOS.W) {
            continue;
         }

         float size = p == this.selected ? 54.0F : 38.0F;
         PinLook.pin(g, p, x, y, size);
         String name = Ui.fit(g, f, p.name, 170.0F);
         // White edges keep the name readable on any ground.
         for (int i = 0; i < 4; i++) {
            Ui.center(g, f, new Color(255, 255, 255, 200), name, x + (i < 2 ? -1.5F : 1.5F), y + 18.0F + (i % 2 == 0 ? -1.5F : 1.5F));
         }

         Ui.center(g, f, new Color(60, 20, 20), name, x, y + 18.0F);
         this.hits.add(x - 24.0F, y - 44.0F, 48.0F, 66.0F, () -> this.select(p));
         this.hits.hold(x - 24.0F, y - 44.0F, 48.0F, 66.0F, () -> this.pinMenu(os, p));
      }
   }

   private void select(Places.Place p) {
      this.finishRename();
      this.looking = this.looking && p != null && p == this.selected;
      this.selected = p;
      this.listing = false;
   }

   private void mark(Device.World w) {
      // The middle of the screen when the map was moved, else where the player stands.
      boolean here = this.panX == 0.0 && this.panZ == 0.0;
      String name = here ? w.biome() : "Pin " + (Places.all().size() + 1);
      Places.Place p = new Places.Place(name, w.x() + (int)Math.round(this.panX), w.y(), w.z() + (int)Math.round(this.panZ), w.dimension(), null);
      if (Places.add(p)) {
         this.select(p);
         this.renaming = true;
         this.typed = "";
      }
   }

   private void finishRename() {
      if (this.renaming && this.selected != null && !this.typed.isBlank()) {
         Places.rename(this.selected, this.typed.strip());
      }

      this.renaming = false;
      this.typed = "";
   }

   private static String away(Device.World w, Places.Place p) {
      if (!p.dimension.equals(w.dimension())) {
         return p.dimension;
      }

      long d = Math.round(Math.hypot(p.x - w.x(), p.z - w.z()));
      return d < 1000 ? d + " blocks" : String.format(java.util.Locale.ENGLISH, "%.1fk blocks", d / 1000.0);
   }

   private void placeSheet(Graphics2D g, PhoneOS os, Device.World w, Places.Place p) {
      Font nf = os.fonts.thaiBold(26.0F);
      float y = this.sheet() + 56.0F;
      String name = this.renaming ? this.typed : p.name;
      String shown = Ui.fit(g, nf, name.isEmpty() ? p.name : name, 270.0F);
      Ui.text(g, nf, this.renaming && name.isEmpty() ? Ui.TERTIARY : Ui.LABEL, shown, Ui.MARGIN, y);
      if (this.renaming && System.currentTimeMillis() / 530L % 2L == 0L) {
         g.setColor(Ui.BLUE);
         g.fillRect((int)(Ui.MARGIN + (name.isEmpty() ? 0 : Ui.width(g, nf, shown)) + 1), (int)y - 23, 2, 29);
      }

      this.hits.add(Ui.MARGIN, y - 34.0F, 290.0F, 46.0F, () -> {
         this.renaming = true;
         this.typed = p.name;
      });
      Ui.text(g, os.fonts.regular(18.0F), Ui.SECONDARY, Ui.fit(g, os.fonts.regular(18.0F), (p.from == null ? "" : Lang.f("From {}", p.from) + " · ") + Lang.t(away(w, p)), 270.0F), Ui.MARGIN, y + 28.0F);
      Ui.text(g, os.fonts.regular(18.0F), Ui.SECONDARY, "X " + p.x + "   Y " + p.y + "   Z " + p.z, Ui.MARGIN, y + 54.0F);
      float bx = PhoneOS.W - Ui.MARGIN - 28.0F;
      this.round(g, bx, y - 6.0F, Icons.PLUS, Ui.GRAY, true, () -> this.select(null));
      this.round(g, bx - 68.0F, y - 6.0F, Icons.TRASH, Ui.RED, false, () -> this.delete(os, p));
      this.round(g, bx - 136.0F, y - 6.0F, Icons.SHARE, Ui.BLUE, false, () -> {
         this.finishRename();
         AirApp.share(os, AirItem.place(p));
      });
      boolean led = p == Places.guide();
      float half = (PhoneOS.W - Ui.MARGIN * 2.0F - 12.0F) * 0.5F;
      this.pill(g, os, Ui.MARGIN, y + 74.0F, half, led ? "Stop" : "Go There", led ? Ui.RED : Ui.BLUE, Color.WHITE, () -> Places.guide(led ? null : p));
      this.pill(g, os, Ui.MARGIN + half + 12.0F, y + 74.0F, half, "Color and Icon", Ui.BUTTON, Ui.LABEL, () -> this.looking = !this.looking);
      if (!this.looking) {
         return;
      }

      float step = (PhoneOS.W - Ui.MARGIN * 2.0F) / PinLook.COLORS.length;
      for (int i = 0; i < PinLook.COLORS.length; i++) {
         int c = i;
         float x = Ui.MARGIN + step * (i + 0.5F);
         g.setColor(PinLook.COLORS[i]);
         g.fill(new Ellipse2D.Float(x - 19.0F, y + 148.0F, 38.0F, 38.0F));
         if (c == p.color) {
            g.setStroke(new BasicStroke(3.0F));
            g.draw(new Ellipse2D.Float(x - 24.5F, y + 142.5F, 49.0F, 49.0F));
         }

         this.hits.add(x - step * 0.5F, y + 138.0F, step, 58.0F, () -> Places.look(p, c, p.sign));
      }

      String now = p.sign == null ? "dot" : p.sign;
      for (int i = 0; i < PinLook.SIGNS.length; i++) {
         String sign = PinLook.SIGNS[i];
         float w5 = (PhoneOS.W - Ui.MARGIN * 2.0F) / 5.0F;
         float x = Ui.MARGIN + w5 * (i % 5 + 0.5F);
         float cy = y + 236.0F + i / 5 * 62.0F;
         boolean on = sign.equals(now);
         g.setColor(on ? PinLook.color(p) : Ui.BUTTON);
         g.fill(Ui.round(x - 40.0F, cy - 27.0F, 80.0F, 54.0F, 14.0F));
         PinLook.sign(g, sign, x, cy, 28.0F, on ? Color.WHITE : Ui.LABEL, on ? PinLook.color(p) : Ui.BUTTON);
         this.hits.add(x - w5 * 0.5F, cy - 31.0F, w5, 62.0F, () -> Places.look(p, p.color, sign));
      }
   }

   private void pill(Graphics2D g, PhoneOS os, float x, float y, float w, String label, Color fill, Color ink, Runnable run) {
      g.setColor(fill);
      g.fill(Ui.round(x, y, w, 48.0F, 24.0F));
      Ui.center(g, os.fonts.semibold(19.0F), ink, label, x + w * 0.5F, y + 31.0F);
      this.hits.add(x, y, w, 48.0F, run);
   }

   private void round(Graphics2D g, float cx, float cy, Icons.Glyph glyph, Color c, boolean turned, Runnable run) {
      g.setColor(Ui.BUTTON);
      g.fill(new Ellipse2D.Float(cx - 27.0F, cy - 27.0F, 54.0F, 54.0F));
      AffineTransform old = g.getTransform();
      if (turned) {
         g.rotate(Math.PI / 4.0, cx, cy);
      }

      glyph.draw(g, cx, cy, 24.0F, c);
      g.setTransform(old);
      this.hits.add(cx - 32.0F, cy - 32.0F, 64.0F, 64.0F, run);
   }

   private void openList() {
      this.listing = true;
      this.listScroll = 0.0F;
      this.typed = "";
      this.askForget = false;
      this.measure();
   }

   private void measure() {
      this.savedAsked = System.currentTimeMillis();
      Thread.ofVirtual().start(() -> {
         this.savedBytes = Device.get().mapBytes();
         this.revision++;
      });
   }

   private void places(Graphics2D g, PhoneOS os, Device.World w) {
      float top = 150.0F;
      if (this.w <= PhoneOS.W) {
         g.setColor(new Color(0, 0, 0, 90));
         g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      }

      g.setColor(Ui.SHEET);
      g.fill(Ui.round(0.0F, top, PhoneOS.W, PhoneOS.H, 24.0F));
      this.hits.add(0.0F, 0.0F, PhoneOS.W, top, () -> this.listing = false);
      this.hits.add(0.0F, top, PhoneOS.W, PhoneOS.HOME_BAR_ZONE - top, () -> {
      });
      String q = this.typed.strip().toLowerCase(java.util.Locale.ROOT);
      List<Places.Place> found = Places.all().stream().filter(p -> p.name.toLowerCase(java.util.Locale.ROOT).contains(q))
         .sorted(java.util.Comparator.comparingDouble(p -> (p.dimension.equals(w.dimension()) ? 0.0 : 1.0E9) + Math.hypot(p.x - w.x(), p.z - w.z()))).toList();
      float listTop = top + 90.0F;
      float listEnd = 940.0F;
      float rowH = 72.0F;
      this.listScroll = Math.max(0.0F, Math.min(this.listScroll, found.size() * rowH - (listEnd - listTop)));
      java.awt.Shape clip = g.getClip();
      g.clip(new java.awt.geom.Rectangle2D.Float(0.0F, listTop, PhoneOS.W, listEnd - listTop));
      float y = listTop - this.listScroll;
      Font nf = os.fonts.thaiBold(21.0F);
      for (Places.Place p : found) {
         if (y + rowH > listTop && y < listEnd) {
            PinLook.pin(g, p, Ui.MARGIN + 20.0F, y + 54.0F, 40.0F);
            Ui.text(g, nf, Ui.LABEL, Ui.fit(g, nf, p.name, PhoneOS.W - 230.0F), Ui.MARGIN + 52.0F, y + 32.0F);
            Ui.text(g, os.fonts.regular(16.0F), Ui.SECONDARY, "X " + p.x + "  Z " + p.z + (p.from == null ? "" : "  ·  " + Lang.f("From {}", p.from)), Ui.MARGIN + 52.0F, y + 56.0F);
            Ui.right(g, os.fonts.regular(17.0F), Ui.SECONDARY, away(w, p), PhoneOS.W - Ui.MARGIN, y + 32.0F);
            g.setColor(Ui.SEPARATOR);
            g.fillRect((int)Ui.MARGIN + 52, (int)(y + rowH - 1.0F), PhoneOS.W, 1);
            float hitY = Math.max(y, listTop);
            this.hits.add(0.0F, hitY, PhoneOS.W, Math.min(y + rowH, listEnd) - hitY, () -> {
               this.select(p);
               if (p.dimension.equals(w.dimension())) {
                  this.panX = p.x - w.x();
                  this.panZ = p.z - w.z();
               }
            });
            this.hits.hold(0.0F, hitY, PhoneOS.W, Math.min(y + rowH, listEnd) - hitY, () -> this.pinMenu(os, p));
         }

         y += rowH;
      }

      g.setClip(clip);
      if (found.isEmpty()) {
         Ui.center(g, os.fonts.semibold(23.0F), Ui.LABEL, q.isEmpty() ? "No Places" : "Nothing Found", PhoneOS.W * 0.5F, 480.0F);
         Ui.center(g, os.fonts.regular(18.0F), Ui.SECONDARY, "Click the pin on the map to mark where you are.", PhoneOS.W * 0.5F, 512.0F);
      }

      // Search field.
      float fx = Ui.MARGIN;
      float fw = PhoneOS.W - Ui.MARGIN * 2.0F - 90.0F;
      g.setColor(Ui.FILL);
      g.fill(Ui.round(fx, top + 24.0F, fw, 46.0F, 12.0F));
      Icons.MAGNIFIER.draw(g, fx + 24.0F, top + 47.0F, 20.0F, Ui.SECONDARY);
      Font sf = os.fonts.thai(21.0F);
      if (this.typed.isEmpty()) {
         Ui.text(g, sf, Ui.SECONDARY, "Search Places", fx + 46.0F, top + 55.0F);
      } else {
         Ui.text(g, sf, Ui.LABEL, Ui.fit(g, sf, this.typed, fw - 60.0F), fx + 46.0F, top + 55.0F);
      }

      if (System.currentTimeMillis() / 530L % 2L == 0L) {
         g.setColor(Ui.BLUE);
         g.fillRect((int)(fx + 46.0F + (this.typed.isEmpty() ? 0.0F : Ui.width(g, sf, Ui.fit(g, sf, this.typed, fw - 60.0F)))), (int)top + 35, 2, 25);
      }

      Ui.right(g, os.fonts.semibold(20.0F), Ui.BLUE, "Done", PhoneOS.W - Ui.MARGIN, top + 55.0F);
      this.hits.add(PhoneOS.W - 100.0F, top + 14.0F, 100.0F, 66.0F, () -> this.listing = false);
      // The saved map.
      g.setColor(Ui.SEPARATOR);
      g.fillRect(0, 952, PhoneOS.W, 1);
      if (System.currentTimeMillis() - this.savedAsked > 20_000L) {
         this.measure();
      }

      long b = this.savedBytes;
      String size = b < 0L ? "…" : (b < 1_048_576L ? Math.max(b > 0L ? 1L : 0L, b / 1024L) + " KB" : String.format(java.util.Locale.ENGLISH, "%.1f MB", b / 1048576.0));
      Ui.text(g, os.fonts.semibold(18.0F), Ui.LABEL, "Saved map of this world", Ui.MARGIN, 984.0F);
      Ui.text(g, os.fonts.regular(16.0F), Ui.SECONDARY, size + " · " + Lang.t("grows as you explore"), Ui.MARGIN, 1008.0F);
      if (b > 0L) {
         Ui.right(g, os.fonts.semibold(18.0F), Ui.RED, this.askForget ? "Erase it all?" : "Erase", PhoneOS.W - Ui.MARGIN, 996.0F);
         this.hits.add(PhoneOS.W - 150.0F, 960.0F, 150.0F, 62.0F, () -> {
            if (this.askForget) {
               Device.get().forgetMap();
               this.ground.clear();
               this.savedBytes = 0L;
               this.savedAsked = System.currentTimeMillis();
            }

            this.askForget = !this.askForget;
         });
      }
   }

   @Override
   public boolean canFull() {
      return true;
   }

   /** As high as on the phone, so that everything is as small as on a desk. */
   @Override
   public float fullScale(int w, int h) {
      return h / (float)PhoneOS.H;
   }

   @Override
   public boolean wantsText() {
      return this.listing || this.renaming;
   }

   @Override
   public boolean typed(String text, PhoneOS os) {
      if (!this.wantsText()) {
         return false;
      }

      if (this.typed.length() < 40) {
         this.typed += text;
      }

      this.revision++;
      return true;
   }

   @Override
   public boolean key(int key, PhoneOS os) {
      if (!this.wantsText()) {
         return false;
      } else if (key == Keys.BACKSPACE) {
         if (!this.typed.isEmpty()) {
            this.typed = this.typed.substring(0, this.typed.offsetByCodePoints(this.typed.length(), -1));
         }
      } else if (Keys.enter(key)) {
         if (this.renaming) {
            this.finishRename();
         }
      } else {
         return false;
      }

      this.revision++;
      return true;
   }

   @Override
   public boolean back(PhoneOS os) {
      this.revision++;
      if (this.listing) {
         this.listing = false;
         this.typed = "";
      } else if (this.renaming) {
         this.finishRename();
      } else if (this.looking) {
         this.looking = false;
      } else if (this.selected != null) {
         this.selected = null;
      } else {
         return false;
      }

      return true;
   }

   @Override
   public void closed() {
      this.finishRename();
      this.listing = false;
   }

   @Override
   public boolean press(float x, float y, PhoneOS os) {
      if (this.hits.press(x, y)) {
         this.revision++;
         return false;
      } else if (y < this.sheet() || x > PhoneOS.W) {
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
         this.panX = this.dragPanX - (x - this.dragX) / CELL * this.scale;
         this.panZ = this.dragPanZ - (y - this.dragY) / CELL * this.scale;
         this.revision++;
      }
   }

   @Override
   public void release(float x, float y, PhoneOS os) {
      this.dragging = false;
   }

   @Override
   public void scroll(float x, float y, double amount, PhoneOS os) {
      if (this.listing) {
         this.listScroll -= (float)amount * 72.0F;
         this.revision++;
         return;
      }

      this.zoom = Math.max(0, Math.min(SCALES.length - 1, this.zoom + (amount > 0.0 ? -1 : 1)));
      this.revision++;
   }

   @Override
   public boolean moving() {
      return this.scale != SCALES[this.zoom];
   }

   @Override
   public void rest() {
      this.ground.clear();
   }

   @Override
   public int stateHash() {
      Device.World w = Device.get().world();
      if (this.moving() || this.glides) {
         // Walking with the phone in the hand: thirty pictures a second are smooth enough there, and the game needs its time.
         return (int)(System.nanoTime() / (this.moving() || this.w > PhoneOS.W ? 4_000_000L : 33_000_000L));
      }

      return ((this.revision * 31 + w.x()) * 31 + w.z()) * 31 + this.ground.made() * 8191 + this.zoom * 17 + Math.round(w.yaw() / 3.0F) + (int)(System.currentTimeMillis() / (this.wantsText() ? 530L : 2000L)) + Device.get().mapRevision() * 7 + this.hits.revision() * 131;
   }
}
