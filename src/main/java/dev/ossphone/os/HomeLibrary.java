package dev.ossphone.os;

import dev.ossphone.os.PhoneOS.AppEntry;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Behind the last page: every app there is, sorted by what it is for, and a search. */
final class HomeLibrary {
   private static final float FIELD_Y = 74.0F;
   private static final float LIST_Y = 136.0F;

   private record Group(String name, List<String> apps) {
   }

   private static final List<Group> GROUPS = List.of(
      new Group("Stay in Touch", List.of("phone", "contacts", "messages", "air")),
      new Group("Watch and Listen", List.of("tiktok", "metube", "music", "browser")),
      new Group("Games", List.of("rush", "pool", "chess", "sports")),
      new Group("Every Day", List.of("camera", "photos", "notes", "calculator", "translate", "clock", "calendar", "weather", "maps")),
      new Group("The Phone", List.of("store", "settings"))
   );

   /** An icon, or the title over a group ({@code app} is null). */
   private record Cell(String app, String title, float x, float y) {
   }

   private final HomeGrid grid;
   private final PhoneOS os;
   private TextEdit query;
   private float scroll;

   HomeLibrary(HomeGrid grid, PhoneOS os) {
      this.grid = grid;
      this.os = os;
   }

   // ------------------------------------------------------------ what is in it

   /** What the search finds: names that begin with it first. */
   List<String> found(String what) {
      String w = what.strip().toLowerCase(Locale.ROOT);
      List<String> first = new ArrayList<>();
      List<String> then = new ArrayList<>();
      for (AppEntry e : this.grid.apps().values()) {
         // By the name the player gave it, and by its own.
         String own = this.grid.name(this.grid.state(), e.id).toLowerCase(Locale.ROOT);
         String name = Lang.search(e.name());
         if (own.startsWith(w) || name.startsWith(w)) {
            first.add(e.id);
         } else if (own.contains(w) || name.contains(w)) {
            then.add(e.id);
         }
      }

      first.addAll(then);
      return first;
   }

   private boolean searches() {
      return this.query != null && !this.query.text().isBlank();
   }

   /** Where everything is, with the list at its top. */
   private List<Cell> cells() {
      List<Cell> cells = new ArrayList<>();
      if (this.searches()) {
         this.row(cells, this.found(this.query.text()), LIST_Y + 14.0F);
         return cells;
      }

      float y = LIST_Y + 8.0F;
      Set<String> left = new HashSet<>(this.grid.apps().keySet());
      List<Group> groups = new ArrayList<>();
      for (Group n : GROUPS) {
         groups.add(new Group(n.name, n.apps.stream().filter(left::remove).toList()));
      }

      groups.add(new Group("Other", this.grid.apps().keySet().stream().filter(left::contains).toList()));
      for (Group n : groups) {
         if (!n.apps.isEmpty()) {
            cells.add(new Cell(null, n.name, HomeGrid.left(0.0F), y + 24.0F));
            y = this.row(cells, n.apps, y + 40.0F) + 4.0F;
         }
      }

      return cells;
   }

   private float row(List<Cell> to, List<String> apps, float y) {
      for (int i = 0; i < apps.size(); i++) {
         to.add(new Cell(apps.get(i), null, HomeGrid.left(i % HomeLayout.COLS), y + i / HomeLayout.COLS * PhoneOS.ROW_PITCH));
      }

      return y + (apps.size() + HomeLayout.COLS - 1) / HomeLayout.COLS * PhoneOS.ROW_PITCH;
   }

   private float most() {
      List<Cell> cells = this.cells();
      return cells.isEmpty() ? 0.0F : Math.max(0.0F, cells.get(cells.size() - 1).y + PhoneOS.ROW_PITCH - PhoneOS.HOME_BAR_ZONE + 6.0F);
   }

   String appAt(float x, float y) {
      if (y < LIST_Y) {
         return null;
      }

      for (Cell c : this.cells()) {
         if (c.app != null && HomeGrid.over(x, y, c.x, c.y - this.scroll, HomeGrid.ICON, HomeGrid.ICON)) {
            return c.app;
         }
      }

      return null;
   }

   int hash() {
      return (this.query == null ? 0 : this.query.hashCode() + 1) * 31 + Math.round(this.scroll * 4.0F);
   }

   // ------------------------------------------------------------ drawing

   void draw(Graphics2D g, float off, float mx, float my, boolean front) {
      this.scroll = Math.max(0.0F, Math.min(this.most(), this.scroll));
      this.os.frostHome(g, new Rectangle2D.Float(off, 0.0F, PhoneOS.W, PhoneOS.H), new Color(0, 0, 0, 95));
      float x = off + 30.0F;
      float w = PhoneOS.W - 60.0F - (this.query == null ? 0.0F : 84.0F);
      g.setColor(new Color(255, 255, 255, 48));
      g.fill(Ui.round(x, FIELD_Y, w, 46.0F, 14.0F));
      Color pale = new Color(255, 255, 255, 190);
      Icons.MAGNIFIER.draw(g, x + 24.0F, FIELD_Y + 23.0F, 20.0F, pale);
      Font f = this.os.fonts.thai(21.0F);
      if (this.query == null) {
         Ui.text(g, f, pale, "Search Apps", x + 44.0F, FIELD_Y + 31.0F);
      } else {
         this.query.line(g, f, Color.WHITE, Color.WHITE, "Search Apps", x + 44.0F, FIELD_Y + 31.0F, w - 60.0F, true);
         Ui.right(g, this.os.fonts.semibold(19.0F), Color.WHITE, "Cancel", off + PhoneOS.W - 30.0F, FIELD_Y + 30.0F);
      }

      List<Cell> cells = this.cells();
      if (cells.isEmpty()) {
         Ui.center(g, this.os.fonts.semibold(22.0F), pale, "No app has that name", off + PhoneOS.W * 0.5F, 300.0F);
      }

      Shape clip = g.getClip();
      g.clip(new Rectangle2D.Float(off, LIST_Y, PhoneOS.W, PhoneOS.H - LIST_Y));
      for (Cell c : cells) {
         float y = c.y - this.scroll;
         if (y > PhoneOS.H || y + PhoneOS.ROW_PITCH < LIST_Y) {
            continue;
         }

         if (c.app == null) {
            Ui.text(g, this.os.fonts.semibold(18.0F), pale, c.title, c.x + off, y);
         } else {
            this.grid.app(g, this.grid.state(), c.app, c.x + off, y, true, my >= LIST_Y && HomeGrid.over(mx, my, c.x + off, y, HomeGrid.ICON, HomeGrid.ICON));
            if (front) {
               this.grid.place(c.app, c.x, y);
            }
         }
      }

      g.setClip(clip);
   }

   // ------------------------------------------------------------ fingers and keys

   boolean writing() {
      return this.query != null;
   }

   /** The search ends. False if there was none. */
   boolean stop() {
      boolean was = this.query != null;
      this.query = null;
      this.scroll = was ? 0.0F : this.scroll;
      return was;
   }

   /** A tap beside the icons. */
   void tap(float x, float y) {
      if (y < FIELD_Y - 10.0F || y > FIELD_Y + 56.0F) {
         return;
      }

      if (this.query == null) {
         this.query = new TextEdit("", 40);
         this.scroll = 0.0F;
      } else if (x > PhoneOS.W - 114.0F) {
         this.stop();
      } else {
         this.query.pressLine(x);
      }
   }

   float scrolled() {
      return this.scroll;
   }

   void scrollTo(float y) {
      this.scroll = Math.max(0.0F, Math.min(this.most(), y));
   }

   void typed(String text) {
      this.query.insert(text.replaceAll("\\R", " "));
      this.scroll = 0.0F;
   }

   void key(int key) {
      if (!Keys.enter(key)) {
         this.query.key(key);
         this.scroll = 0.0F;
      } else if (this.searches()) {
         this.found(this.query.text()).stream().findFirst().ifPresent(this.os::openApp);
      }
   }
}
