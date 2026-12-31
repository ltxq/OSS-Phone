package dev.ossphone.os;

import dev.ossphone.OssConfig;
import dev.ossphone.os.HomeLayout.Icon;
import dev.ossphone.os.HomeLayout.Item;
import dev.ossphone.os.HomeLayout.State;
import dev.ossphone.os.HomeLayout.Theme;
import dev.ossphone.os.PhoneOS.AppEntry;
import dev.ossphone.os.icons.AppIcons;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The home screen: pages of apps, folders and widgets anywhere on them, and the dock. Held, it is arranged: everything
 * wiggles and is dragged, on the grid or freely, and a tap opens the page on which a thing is changed ({@link HomeSheet}).
 * The lock screen is another one of these, with one page and only widgets.
 */
final class HomeGrid {
   static final float ICON = PhoneOS.ICON;
   static final float PITCH_X = 122.667F;
   private static final float LEFT = PhoneOS.COL_X[0];
   private static final float DOCK_TOP = 934.0F;
   private static final long HOLD = 420_000_000L;
   private static final int MOST_UNDO = 60;
   private static final Color PILL = new Color(10, 20, 28, 125);

   private final PhoneOS os;
   /** It is the lock screen's. */
   final boolean lock;
   final HomeWall wall;
   private final String file;
   private final float topY;
   private final HomeSheet sheet;
   private final HomeOverview overview;
   private final HomeLibrary shelf;
   private final Map<String, AppEntry> apps = new LinkedHashMap<>();
   private final Map<String, HomeLayout.Was> was = new HashMap<>();
   private final List<Theme> themes = new ArrayList<>();
   private final Deque<String> undo = new ArrayDeque<>();
   private final Deque<String> redo = new ArrayDeque<>();
   private State state;
   private String last;
   private int revision;
   private int page;
   private float scroll;
   private boolean arranging;
   /** Past the last page: all apps. */
   private boolean library;
   /** Several are tapped, to be moved together. */
   private boolean choosing;
   private final Set<Item> chosen = Collections.newSetFromMap(new IdentityHashMap<>());

   private Item folder;
   private long folderAt;
   private TextEdit naming;

   HomeGrid(PhoneOS os, boolean lock) {
      this.os = os;
      this.lock = lock;
      this.wall = new HomeWall(lock);
      this.file = lock ? "ossphone-lock" : "ossphone-home";
      // The padlock is above it.
      this.topY = lock ? 117.0F : PhoneOS.TOP;
      this.sheet = new HomeSheet(this, os);
      this.overview = new HomeOverview(this, os);
      this.shelf = new HomeLibrary(this, os);
   }

   // ------------------------------------------------------------ what is where

   /** These apps are there: they stay where they were, and new ones find a gap. */
   void set(List<AppEntry> all) {
      if (this.drag != null) {
         this.edge = 0;
         this.drop();
      }

      this.apps.clear();
      all.forEach(e -> this.apps.put(e.id, e));
      List<String> ids = List.copyOf(this.apps.keySet());
      if (this.state == null) {
         this.state = HomeLayout.load(this.file, this.themes);
         if (this.state == null) {
            this.state = HomeLayout.clean(this.lock ? usualLock() : usual(ids, stored()));
         }

         if (this.lock) {
            this.state.pages.subList(1, this.state.pages.size()).clear();
            buttons(this.state);
         }
      }

      HomeLayout.match(this.state, ids, this.was);
      this.look(this.state);
      // Undo does not bring back an app that is gone.
      this.last = HomeLayout.write(this.state);
      this.undo.clear();
      this.redo.clear();
      this.folder = null;
      this.naming = null;
      this.drag = null;
      this.unchoose();
      this.page = Math.min(this.page, this.state.pages.size() - 1);
      this.spare();
      this.revision++;
   }

   /** Every picture that it or one of its themes shows. */
   void pictures(Set<String> to) {
      this.pictures(this.state, to);
      this.themes.forEach(t -> this.pictures(t.state, to));
   }

   private void pictures(State s, Set<String> to) {
      to.add(HomeWall.name(s.wall));
      for (List<List<Item>> pages : List.of(s.pages, s.off)) {
         pages.forEach(p -> p.forEach(i -> {
            if (i.widget() && i.look.pic != null) {
               to.add(i.look.pic.img);
            }
         }));
      }

      s.icons.values().forEach(i -> {
         if (i.pic != null) {
            to.add(i.pic.img);
         }
      });
   }

   private static List<List<String>> stored() {
      try {
         return OssConfig.get().home();
      } catch (RuntimeException | LinkageError e) {
         return List.of();
      }
   }

   private static HomeLayout.Widget weather() {
      HomeLayout.Widget d = new HomeLayout.Widget();
      d.type = "weather";
      d.label = true;
      d.name = "Weather";
      return d;
   }

   /** The lock screen as it always was. */
   static State usualLock() {
      HomeLayout.Widget d = new HomeLayout.Widget();
      d.type = "time";
      d.op = 0.0F;
      State s = new State();
      s.pages.add(new ArrayList<>(List.of(Item.widget(4, 2, d))));
      return buttons(s);
   }

   /** The flashlight and the camera, if nothing else was chosen. */
   static State buttons(State s) {
      s.left = s.left == null ? "torch" : s.left;
      s.right = s.right == null ? "camera" : s.right;
      return s;
   }

   /** As the home screen always was: the weather, and the apps in their order, which may be one of the player's own. */
   static State usual(List<String> ids, List<List<String>> order) {
      State s = new State();
      List<Item> first = new ArrayList<>();
      first.add(Item.widget(2, 2, weather()));
      s.pages.add(first);
      List<String> left = new ArrayList<>(ids);
      for (String a : List.of("store", "camera", "photos", "settings")) {
         if (left.remove(a)) {
            s.dock.add(a);
         }
      }

      List<Item> all = new ArrayList<>();
      for (List<String> kept : order) {
         if (kept.isEmpty()) {
            continue;
         }

         List<String> in = new ArrayList<>(kept.subList(1, kept.size()));
         in.removeIf(a -> !left.remove(a));
         if (in.size() > 1 || in.size() == 1 && !kept.get(0).isEmpty()) {
            all.add(Item.folder(kept.get(0).isEmpty() ? nameFor(in) : kept.get(0), in));
         } else if (in.size() == 1) {
            all.add(Item.app(in.get(0)));
         }
      }

      left.forEach(a -> all.add(Item.app(a)));
      for (int i = 0; i < all.size(); i++) {
         if (i < 4) {
            first.add(all.get(i).at(2 + i % 2, i / 2));
         } else {
            HomeLayout.later(s, s.pages.size() - 1, all.get(i));
         }
      }

      return s;
   }

   static String nameFor(List<String> ids) {
      return ids.stream().allMatch(Apps::game) ? "Games" : "Folder";
   }

   State state() {
      return this.state;
   }

   List<Theme> themes() {
      return this.themes;
   }

   Map<String, AppEntry> apps() {
      return this.apps;
   }

   /** Apps that are not on the home screen. */
   List<String> away() {
      Set<String> on = HomeLayout.shown(this.state);
      return this.apps.keySet().stream().filter(a -> !on.contains(a)).toList();
   }

   private void look(State s) {
      s.pack = this.lock ? 0 : AppIcons.pack().ordinal();
      s.wall = this.wall.now();
   }

   /** Something may have changed: remembers it for Undo and in the file. False if there was no room for it. */
   boolean keep() {
      if (this.lock && this.state.pages.size() > 1) {
         this.state = HomeLayout.read(this.last);
         this.last = HomeLayout.write(this.state);
         this.page = 0;
         this.revision++;
         this.os.undo("No room for that here", null);
         return false;
      }

      this.look(this.state);
      String now = HomeLayout.write(this.state);
      if (!now.equals(this.last)) {
         this.os.hush();
         this.undo.push(this.last);
         while (this.undo.size() > MOST_UNDO) {
            this.undo.removeLast();
         }

         this.redo.clear();
         this.last = now;
         this.save();
      }

      this.spare();
      this.revision++;
      return true;
   }

   void save() {
      HomeLayout.save(this.file, this.state, this.themes);
      this.revision++;
   }

   void changed() {
      this.revision++;
   }

   private void step(Deque<String> from, Deque<String> to) {
      if (from.isEmpty()) {
         return;
      }

      State before = HomeLayout.read(this.last);
      to.push(this.last);
      this.put(HomeLayout.read(from.pop()), before);
   }

   void undo() {
      this.step(this.undo, this.redo);
   }

   /** Shows that one instead; its icons and wallpaper only if they are not the same as {@code before}. */
   private void put(State next, State before) {
      if (!this.lock && next.pack != before.pack) {
         pack(next.pack);
      }

      if (next.wall != before.wall) {
         this.wall.keep();
         this.wall.set(next.wall);
      }

      this.os.hush();
      this.state = next;
      HomeLayout.match(next, List.copyOf(this.apps.keySet()), new HashMap<>());
      this.look(next);
      if (this.lock) {
         next.pages.subList(1, next.pages.size()).clear();
         buttons(next);
      }

      this.last = HomeLayout.write(next);
      this.folder = null;
      this.naming = null;
      this.unchoose();
      this.page = Math.min(this.page, next.pages.size() - 1);
      this.spare();
      this.save();
   }

   static void pack(int pack) {
      try {
         OssConfig.get().setIconPack(pack);
      } catch (RuntimeException | LinkageError e) {
         // It stays, then.
      }
   }

   void wear(State theme) {
      this.keep();
      this.undo.push(this.last);
      this.redo.clear();
      this.page = 0;
      this.put(theme.copy(), HomeLayout.read(this.last));
      this.os.undo("Theme applied", this::undo);
   }

   void rememberTheme() {
      this.keep();
      this.wall.keep();
      int n = 1;
      while (this.named("Mine " + n)) {
         n++;
      }

      this.themes.add(new Theme("Mine " + n, this.state.copy()));
      this.save();
   }

   private boolean named(String name) {
      return this.themes.stream().anyMatch(t -> t.name.equals(name));
   }

   // ------------------------------------------------------------ changes from the pages

   /** In the first gap of this page, or else on a later one. */
   boolean add(Item i) {
      if (i.app != null) {
         this.state.hidden.remove(i.app);
         takeOff(this.state.off, i.app);
      }

      this.library = false;

      this.page = HomeLayout.later(this.state, this.page, i);
      return this.keep();
   }

   void remove(Item i) {
      if (i.app != null) {
         this.state.hidden.add(i.app);
      } else if (i.folder()) {
         this.state.hidden.addAll(i.apps);
      }

      this.state.pages.forEach(p -> p.remove(i));
      this.sweep();
      this.keep();
   }

   /** Off the home screen, wherever it is; it stays installed. */
   void hide(String app) {
      this.state.dock.remove(app);
      takeOff(this.state.off, app);
      for (List<Item> p : this.state.pages) {
         for (Item i : new ArrayList<>(p)) {
            if (app.equals(i.app)) {
               p.remove(i);
            } else if (i.folder() && i.apps.remove(app)) {
               this.unfold(p, i);
            }
         }
      }

      this.state.hidden.add(app);
      this.sweep();
      this.keep();
   }

   /** A folder with one app or none is no folder. */
   private void unfold(List<Item> p, Item f) {
      if (f.apps.size() > 1) {
         return;
      }

      int at = p.indexOf(f);
      if (at >= 0) {
         if (f.apps.isEmpty()) {
            p.remove(at);
         } else {
            p.set(at, Item.app(f.apps.get(0)).at(f.x, f.y));
         }
      }

      if (this.folder == f) {
         this.folder = null;
         this.naming = null;
      }
   }

   void resize(Item i, int w, int h) {
      i.w = w;
      i.h = h;
      for (int n = 0; n < this.state.pages.size(); n++) {
         if (this.state.pages.get(n).contains(i)) {
            HomeLayout.settle(this.state, n, i);
            break;
         }
      }

      this.keep();
   }

   private void sweep() {
      List<Item> front = this.state.pages.get(this.page);
      HomeLayout.sweep(this.state);
      this.stay(front);
      this.spare();
   }

   /** That page stays in front, wherever it is now. */
   private void stay(List<Item> front) {
      int to = Math.max(0, Math.min(this.page, this.state.pages.size() - 1));
      for (int i = 0; i < this.state.pages.size(); i++) {
         if (this.state.pages.get(i) == front) {
            to = i;
            this.scroll += (to - this.page) * PhoneOS.W;
         }
      }

      this.page = to;
   }

   /** While it is arranged, a blank page waits after the last one. */
   private void spare() {
      List<List<Item>> pages = this.state.pages;
      if (this.arranging && !this.lock && !pages.get(pages.size() - 1).isEmpty() && pages.size() + this.state.off.size() < HomeLayout.MOST_PAGES) {
         pages.add(new ArrayList<>());
      }
   }

   private static void takeOff(List<List<Item>> pages, String app) {
      for (List<Item> p : pages) {
         p.removeIf(i -> app.equals(i.app) || i.folder() && i.apps.remove(app) && i.apps.isEmpty());
      }

      pages.removeIf(List::isEmpty);
   }

   // ------------------------------------------------------------ whole pages

   /** The pages, without the blank one at the end. */
   List<List<Item>> filled() {
      int n = this.state.pages.size();
      while (n > 1 && this.state.pages.get(n - 1).isEmpty()) {
         n--;
      }

      return this.state.pages.subList(0, n);
   }

   boolean here(List<Item> page) {
      return !this.library && this.state.pages.get(this.page) == page;
   }

   void go(int page) {
      this.library = false;
      this.shelf.stop();
      this.page = Math.max(0, Math.min(page, this.state.pages.size() - 1));
      this.revision++;
   }

   void movePage(int from, int to) {
      List<Item> front = this.state.pages.get(this.page);
      this.state.pages.add(to, this.state.pages.remove(from));
      this.stay(front);
      this.revision++;
   }

   private void outOfOrder(List<Item> page) {
      List<Item> front = this.state.pages.get(this.page);
      this.state.pages.removeIf(p -> p == page);
      this.state.off.removeIf(p -> p == page);
      if (this.state.pages.isEmpty()) {
         this.state.pages.add(new ArrayList<>());
      }

      this.stay(front);
   }

   void hidePage(List<Item> page) {
      if (page.isEmpty() || this.filled().size() < 2) {
         this.os.undo("One page has to stay", null);
         return;
      }

      this.outOfOrder(page);
      this.state.off.add(page);
      this.keep();
   }

   /** A hidden page comes back, as the last one. */
   void showPage(List<Item> page) {
      this.outOfOrder(page);
      this.state.pages.add(this.filled().size(), page);
      this.sweep();
      if (!this.state.free) {
         HomeLayout.tidy(this.state);
      }

      this.keep();
   }

   /** Its apps stay in the library. */
   void deletePage(List<Item> page) {
      this.outOfOrder(page);
      this.state.hidden.addAll(HomeLayout.apps(List.of(page)));
      this.keep();
      this.os.undo("Page deleted, its apps are in the library", this::undo);
   }

   void newPage() {
      this.arrange();
      this.go(this.state.pages.size() - 1);
   }

   void small(Graphics2D g, List<Item> page) {
      for (Item i : page) {
         this.item(g, this.state, i, left(i.x), this.top(i.y), false);
      }
   }

   void free(boolean on) {
      this.state.free = on;
      if (!on) {
         HomeLayout.tidy(this.state);
      }

      this.keep();
   }

   // ------------------------------------------------------------ state for the phone

   int hash() {
      int h = this.revision * 31 + this.page * 7 + Math.round(this.scroll) * 131 + (this.folder == null ? 0 : 1009) + (this.arranging ? 2003 : 0) + (this.naming == null ? 0 : this.naming.hashCode());
      h = h * 31 + HomePictures.made() + this.sheet.hash() + Badges.revision() * 8209;
      h = h * 31 + (this.library ? 1 : 0) + (this.overview.isOpen() ? 2 : 0) + this.shelf.hash() * 7;
      for (int n = Math.max(0, (int)Math.floor(this.scroll / PhoneOS.W)); n <= Math.min(this.state.pages.size() - 1, (int)Math.ceil(this.scroll / PhoneOS.W)); n++) {
         for (Item i : this.state.pages.get(n)) {
            if (i.widget()) {
               h = h * 31 + HomeWidgets.live(i.look);
            }
         }
      }

      return h;
   }

   boolean moving() {
      return this.arranging && !this.sheet.open() && !this.overview.isOpen() || this.overview.moving() || this.sheet.moving() || this.folder != null && System.nanoTime() - this.folderAt < 260_000_000L || this.swiping
         || Math.abs(this.scroll - this.at() * PhoneOS.W) > 0.4F || this.state.pages.get(this.page).stream().anyMatch(i -> !Float.isNaN(i.sx) && Math.abs(i.sx - i.x) + Math.abs(i.sy - i.y) > 0.004F);
   }

   /** The bar at the top belongs to the arranging. */
   boolean takesTop() {
      return this.arranging || this.sheet.open() || this.overview.isOpen();
   }

   /** One of the pages from below is up. */
   boolean editing() {
      return this.sheet.open() || this.overview.isOpen();
   }

   boolean folderOpen() {
      return this.folder != null;
   }

   boolean writing() {
      return this.naming != null || this.sheet.writing() || this.library && this.shelf.writing();
   }

   // ------------------------------------------------------------ places

   /** How many there are to swipe through. */
   private int count() {
      return this.state.pages.size() + (this.lock || this.arranging ? 0 : 1);
   }

   private int at() {
      return this.library ? this.state.pages.size() : this.page;
   }

   private void swipeTo(int n) {
      if (n == this.state.pages.size() && this.count() > n) {
         this.library = true;
         this.page = n - 1;
      } else {
         this.go(n);
      }

      this.revision++;
   }

   static float left(float x) {
      return LEFT + x * PITCH_X;
   }

   private float top(float y) {
      return this.topY + y * PhoneOS.ROW_PITCH;
   }

   private static float wide(Item i) {
      return i.widget() ? HomeWidgets.width(i.w) : ICON;
   }

   private static float high(Item i) {
      return i.widget() ? HomeWidgets.height(i.h) : ICON;
   }

   private static float dockX(int i, int n) {
      return PhoneOS.W * 0.5F - (n * PITCH_X - 38.667F) * 0.5F + i * PITCH_X;
   }

   private Item itemAt(float x, float y) {
      List<Item> p = this.state.pages.get(this.page);
      // The last one lies on top.
      for (int k = p.size() - 1; k >= 0; k--) {
         Item i = p.get(k);
         if (x >= left(i.x) && x <= left(i.x) + wide(i) && y >= top(i.y) && y <= top(i.y) + high(i)) {
            return i;
         }
      }

      return null;
   }

   private Item badgeAt(float x, float y) {
      List<Item> p = this.state.pages.get(this.page);
      for (int k = p.size() - 1; k >= 0; k--) {
         if (Math.hypot(x - left(p.get(k).x) - 5.0F, y - top(p.get(k).y) - 5.0F) < 23.0) {
            return p.get(k);
         }
      }

      return null;
   }

   private int dockAt(float x, float y) {
      int n = this.state.dock.size();
      for (int i = 0; i < n; i++) {
         if (x >= dockX(i, n) && x <= dockX(i, n) + ICON && y >= DOCK_TOP && y <= DOCK_TOP + ICON) {
            return i;
         }
      }

      return -1;
   }

   private int inFolder(float x, float y) {
      for (int i = 0; i < this.folder.apps.size(); i++) {
         if (x >= this.inX(i) && x <= this.inX(i) + ICON && y >= this.inY(i) && y <= this.inY(i) + ICON) {
            return i;
         }
      }

      return -1;
   }

   /** The app whose icon is there: on the page, in the open folder or in the dock. */
   AppEntry appAt(float x, float y) {
      if (this.sheet.open() || this.overview.isOpen()) {
         return null;
      }

      if (this.library) {
         String a = this.shelf.appAt(x, y);
         return a == null ? null : this.apps.get(a);
      }

      if (this.folder != null) {
         int i = this.inFolder(x, y);
         return i < 0 ? null : this.apps.get(this.folder.apps.get(i));
      }

      int d = this.dockAt(x, y);
      Item i = d >= 0 ? null : this.itemAt(x, y);
      return d >= 0 ? this.apps.get(this.state.dock.get(d)) : i == null || i.app == null ? null : this.apps.get(i.app);
   }

   // ------------------------------------------------------------ icons

   private record Own(int look, int px) {
   }

   private static final Map<Own, BufferedImage> OWN = new LinkedHashMap<>(32, 0.75F, true) {
      @Override
      protected boolean removeEldestEntry(Map.Entry<Own, BufferedImage> eldest) {
         return this.size() > 80;
      }
   };

   /** An app's icon as the player wants it. */
   void icon(Graphics2D g, String id, float x, float y, float size) {
      this.icon(g, this.state, id, x, y, size, false);
   }

   /** For one that changes its size all the time. */
   void stretch(Graphics2D g, String id, float x, float y, float size) {
      this.icon(g, this.state, id, x, y, size, true);
   }

   void icon(Graphics2D g, State s, String id, float x, float y, float size, boolean stretch) {
      Icon own = s.icons.get(id);
      if (own == null || !own.drawn()) {
         if (stretch) {
            AppIcons.stretch(g, id, x, y, size);
         } else {
            AppIcons.draw(g, s == this.state ? AppIcons.pack() : AppIcons.Pack.values()[s.pack], id, x, y, size);
         }

         return;
      }

      AffineTransform t = g.getTransform();
      double k = Math.hypot(t.getScaleX(), t.getShearY());
      boolean straight = !stretch && t.getShearX() == 0.0 && t.getShearY() == 0.0;
      int px = straight ? Math.max(1, (int)Math.round(size * k)) : 160;
      BufferedImage image = own(own, px);
      if (straight) {
         g.setTransform(AffineTransform.getTranslateInstance(Math.round(t.getTranslateX() + x * k), Math.round(t.getTranslateY() + y * k)));
         g.drawImage(image, 0, 0, null);
         g.setTransform(t);
      } else {
         double f = size / (double)px;
         g.drawImage(image, new AffineTransform(f, 0.0, 0.0, f, x, y), null);
      }
   }

   private static BufferedImage own(Icon c, int px) {
      Own key = new Own(c.hash(), px);
      synchronized (OWN) {
         BufferedImage has = OWN.get(key);
         if (has != null) {
            return has;
         }
      }

      BufferedImage in = new BufferedImage(px, px, BufferedImage.TYPE_INT_ARGB_PRE);
      Graphics2D g = in.createGraphics();
      Ui.quality(g);
      boolean whole = true;
      if (c.pic != null) {
         whole = HomePictures.draw(g, c.pic, px, px);
         if (!whole) {
            whole = HomePictures.missing(c.pic.img);
            g.setColor(new Color(150, 156, 170));
            g.fillRect(0, 0, px, px);
         }
      } else {
         g.setPaint(new java.awt.GradientPaint(0.0F, 0.0F, new Color(c.bg[0]), px * 0.3F, px, new Color(c.bg[1])));
         g.fillRect(0, 0, px, px);
         HomeSigns.draw(g, c.sign, px * 0.2F, px * 0.2F, px * 0.6F, new Color(c.ink));
      }

      g.dispose();
      BufferedImage out = new BufferedImage(px, px, BufferedImage.TYPE_INT_ARGB_PRE);
      g = out.createGraphics();
      Ui.quality(g);
      g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
      g.setColor(Color.WHITE);
      g.fill(Icons.squircle(0.0F, 0.0F, px));
      g.setComposite(AlphaComposite.SrcIn);
      g.drawImage(in, 0, 0, null);
      g.dispose();
      if (whole) {
         synchronized (OWN) {
            OWN.put(key, out);
         }
      }

      return out;
   }

   /** The name under an app's icon; empty if the player wants none. */
   String name(State s, String id) {
      Icon own = s.icons.get(id);
      AppEntry e = this.apps.get(id);
      return own != null && own.hide ? "" : own != null && !own.name.isEmpty() ? own.name : e == null ? "" : e.name();
   }

   private void label(Graphics2D g, String s, float cx, float y, float most) {
      if (!s.isEmpty()) {
         boolean plain = s.chars().allMatch(c -> c < 0x250);
         Font f = plain ? this.os.fonts.semibold(15.5F) : this.os.fonts.thaiBold(15.5F);
         PhoneOS.shadowed(g, f, Smooth.fit(g, f, s, most), cx, y);
      }
   }

   // ------------------------------------------------------------ drawing

   private void item(Graphics2D g, State s, Item i, float x, float y, boolean hover) {
      if (i.widget()) {
         Lang.written(() -> HomeWidgets.draw(g, this.os, i.look, i.w, i.h, x, y));
         if (hover) {
            g.setColor(new Color(0, 0, 0, 26));
            g.fill(Ui.round(x, y, wide(i), high(i), Math.min(i.look.rad, high(i) * 0.5F)));
         }

         if (i.look.label) {
            this.label(g, i.look.name, x + wide(i) * 0.5F, y + high(i) + 21.0F, wide(i));
         }
      } else if (i.folder()) {
         g.setColor(new Color(255, 255, 255, hover ? 130 : 95));
         g.fill(AppIcons.shape(x, y, ICON));
         for (int k = 0; k < Math.min(9, i.apps.size()); k++) {
            this.icon(g, s, i.apps.get(k), x + 11.0F + k % 3 * 22.0F, y + 11.0F + k / 3 * 22.0F, 18.0F, false);
         }

         if (s == this.state) {
            Badges.draw(g, this.os.fonts, i.apps.stream().filter(this.apps::containsKey).mapToInt(Badges::shown).sum(), x, y, ICON);
         }

         this.label(g, i.name, x + ICON * 0.5F, y + ICON + 21.0F, 116.0F);
      } else {
         this.app(g, s, i.app, x, y, true, hover);
      }
   }

   void app(Graphics2D g, State s, String id, float x, float y, boolean label, boolean hover) {
      if (s != this.state || !this.os.zooming(id)) {
         this.icon(g, s, id, x, y, ICON, false);
         if (hover) {
            g.setColor(new Color(0, 0, 0, 45));
            Icon own = s.icons.get(id);
            g.fill(own != null && own.drawn() ? Icons.squircle(x, y, ICON) : AppIcons.shape(x, y, ICON));
         }

         if (s == this.state) {
            Badges.draw(g, this.os.fonts, Badges.shown(id), x, y, ICON);
         }
      }

      if (label) {
         this.label(g, this.name(s, id), x + ICON * 0.5F, y + ICON + 21.0F, 118.0F);
      }
   }

   /** Where an app's window goes when it closes. */
   void place(String id, float x, float y) {
      AppEntry e = this.apps.get(id);
      if (e != null) {
         e.lastX = x;
         e.lastY = y;
      }
   }

   void draw(Graphics2D g, float mx, float my, float dt) {
      this.sheet.tick();
      if (this.folder != null || this.sheet.open() || this.overview.isOpen()) {
         mx = -1000.0F;
      }

      this.watchEdge();
      if (!this.swiping) {
         float to = this.at() * PhoneOS.W;
         this.scroll += (to - this.scroll) * Math.min(1.0F, dt * 15.0F);
         if (Math.abs(to - this.scroll) < 0.5F) {
            this.scroll = to;
         }
      }

      // An app that is on no page closes into the middle.
      for (AppEntry e : this.apps.values()) {
         e.lastX = PhoneOS.W * 0.5F - ICON * 0.5F;
         e.lastY = 440.0F;
      }

      for (int n = 0; n < this.state.pages.size(); n++) {
         float off = n * PhoneOS.W - this.scroll;
         if (off > -PhoneOS.W && off < PhoneOS.W) {
            this.page(g, this.state.pages.get(n), off, mx, my, dt, n == this.page && !this.library);
         }
      }

      // The dock leaves together with the last page.
      float gone = this.lock ? 0.0F : Math.max(0.0F, this.scroll - (this.state.pages.size() - 1) * PhoneOS.W);
      if (gone > 0.0F && !this.arranging) {
         this.shelf.draw(g, PhoneOS.W - gone, this.library ? mx : -1000.0F, my, this.library);
      }

      AffineTransform still = g.getTransform();
      g.translate(this.arranging ? 0.0 : -gone, 0.0);
      this.dots(g);
      if (!this.lock) {
         this.dock(g, this.library ? -1000.0F : mx, my);
      }

      g.setTransform(still);

      if (this.arranging) {
         this.bars(g);
      }

      this.drawFolder(g, mx, my);
      if (this.drag != null) {
         AffineTransform old = g.getTransform();
         float w = wide(this.drag);
         float h = high(this.drag);
         // Over the edge half of it is still seen.
         g.translate(Math.max(0.0F, Math.min(PhoneOS.W, this.dragX - this.offX + w * 0.5F)), this.dragY - this.offY + h * 0.5F);
         g.scale(1.07, 1.07);
         Composite oc = g.getComposite();
         g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.92F));
         for (int i = Math.min(2, this.carried.size()); i > 0; i--) {
            Item b = this.carried.get(i - 1);
            float x = -w * 0.5F + i * 9.0F;
            float y = -h * 0.5F - i * 9.0F;
            if (b.app != null) {
               // Without its name, or they are written over each other.
               this.app(g, this.state, b.app, x, y, false, false);
            } else {
               this.item(g, this.state, b, x, y, false);
            }
         }

         this.item(g, this.state, this.drag, -w * 0.5F, -h * 0.5F, false);
         g.setComposite(oc);
         if (!this.carried.isEmpty()) {
            g.setColor(Ui.BLUE);
            g.fill(new Ellipse2D.Float(-w * 0.5F - 16.0F, -h * 0.5F - 16.0F, 34.0F, 34.0F));
            Ui.center(g, this.os.fonts.semibold(18.0F), Color.WHITE, String.valueOf(this.carried.size() + 1), -w * 0.5F + 1.0F, -h * 0.5F + 7.5F);
         }

         g.setTransform(old);
      }

      this.overview.draw(g, dt);
      this.sheet.draw(g);
   }

   /** Which thing lights up under the mouse. */
   int hover(float mx, float my) {
      if (this.lock || this.folder != null || this.sheet.open() || this.overview.isOpen()) {
         return 0;
      }

      if (this.library) {
         String a = this.shelf.appAt(mx, my);
         return a == null ? 0 : a.hashCode();
      }

      int h = 0;
      List<Item> items = this.state.pages.get(Math.min(this.page, this.state.pages.size() - 1));
      float off = this.page * PhoneOS.W - this.scroll;
      for (int n = 0; n < items.size(); n++) {
         Item i = items.get(n);
         if (over(mx, my, left(i.sx) + off, this.top(i.sy), wide(i), high(i))) {
            h = h * 31 + n + 1;
         }
      }

      int n = this.state.dock.size();
      for (int i = 0; i < n; i++) {
         if (over(mx, my, dockX(i, n), DOCK_TOP, ICON, ICON)) {
            h = h * 31 + 500 + i;
         }
      }

      return h;
   }

   private void dock(Graphics2D g, float mx, float my) {
      this.os.frostHome(g, Ui.round(12.0F, DOCK_TOP - 16.0F, PhoneOS.W - 24.0F, 116.0F, 44.0F), new Color(255, 255, 255, 60));
      double now = System.nanoTime() / 1.0E9;
      int n = this.state.dock.size();
      for (int i = 0; i < n; i++) {
         float x = dockX(i, n);
         AffineTransform old = g.getTransform();
         if (this.arranging) {
            g.rotate(Math.sin(now * 14.0 + i * 1.7) * 0.022, x + ICON * 0.5, DOCK_TOP + ICON * 0.5);
         }

         this.app(g, this.state, this.state.dock.get(i), x, DOCK_TOP, false, over(mx, my, x, DOCK_TOP, ICON, ICON));
         if (!this.library) {
            this.place(this.state.dock.get(i), x, DOCK_TOP);
         }

         g.setTransform(old);
      }
   }

   static boolean over(float mx, float my, float x, float y, float w, float h) {
      return mx >= x && mx <= x + w && my >= y && my <= y + h;
   }

   private void page(Graphics2D g, List<Item> items, float off, float mx, float my, float dt, boolean front) {
      double now = System.nanoTime() / 1.0E9;
      if (items.isEmpty() && this.arranging && !this.lock && this.drag == null) {
         float cx = PhoneOS.W * 0.5F + off;
         g.setColor(new Color(255, 255, 255, 50));
         g.fill(new Ellipse2D.Float(cx - 38.0F, BLANK_Y - 38.0F, 76.0F, 76.0F));
         Icons.PLUS.draw(g, cx, BLANK_Y, 32.0F, Color.WHITE);
         PhoneOS.shadowed(g, this.os.fonts.semibold(24.0F), "New Page", cx, BLANK_Y + 78.0F);
         PhoneOS.shadowed(g, this.os.fonts.semibold(17.0F), "Drag apps here, or tap + for widgets", cx, BLANK_Y + 108.0F);
      }

      if (front && this.drag != null && !this.state.free && !this.overDock && this.onto == null && this.at != null) {
         float x = left(this.at[0]) - 5.0F + off;
         float y = top(this.at[1]) - 5.0F;
         g.setColor(new Color(255, 255, 255, 34));
         g.fill(Ui.round(x, y, wide(this.drag) + 10.0F, high(this.drag) + 10.0F, 26.0F));
         g.setColor(new Color(255, 255, 255, 170));
         g.setStroke(new BasicStroke(3.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1.0F, new float[]{9.0F, 9.0F}, 0.0F));
         g.draw(Ui.round(x, y, wide(this.drag) + 10.0F, high(this.drag) + 10.0F, 26.0F));
      }

      float k = Math.min(1.0F, dt * 16.0F);
      for (int n = 0; n < items.size(); n++) {
         Item i = items.get(n);
         if (Float.isNaN(i.sx)) {
            i.sx = i.x;
            i.sy = i.y;
         }

         i.sx += (i.x - i.sx) * k;
         i.sy += (i.y - i.sy) * k;
         if (Math.abs(i.x - i.sx) + Math.abs(i.y - i.sy) < 0.004F) {
            i.sx = i.x;
            i.sy = i.y;
         }

         float x = left(i.sx) + off;
         float y = top(i.sy);
         float w = wide(i);
         float h = high(i);
         AffineTransform old = g.getTransform();
         if (this.arranging && !this.sheet.open()) {
            g.rotate(Math.sin(now * 14.0 + n * 1.7) * (i.widget() ? 0.006 : 0.022), x + w * 0.5, y + h * 0.5);
         }

         if (i == this.onto) {
            g.setColor(new Color(255, 255, 255, 110));
            g.fill(Ui.round(x - 9.0F, y - 9.0F, w + 18.0F, h + 18.0F, 28.0F));
         }

         this.item(g, this.state, i, x, y, over(mx, my, x, y, w, h));
         if (this.arranging && this.choosing) {
            check(g, x + 5.0F, y + 5.0F, this.chosen.contains(i));
         } else if (this.arranging) {
            badge(g, x + 5.0F, y + 5.0F);
         }

         g.setTransform(old);
         if (front) {
            if (i.app != null) {
               this.place(i.app, x, y);
            } else if (i.folder()) {
               // Apps close into their folder.
               i.apps.forEach(a -> this.place(a, x, y));
            }
         }
      }
   }

   private static final float BLANK_Y = 380.0F;

   private static void check(Graphics2D g, float cx, float cy, boolean on) {
      g.setColor(on ? Ui.BLUE : new Color(0, 0, 0, 70));
      g.fill(new Ellipse2D.Float(cx - 15.0F, cy - 15.0F, 30.0F, 30.0F));
      g.setColor(Color.WHITE);
      g.setStroke(new BasicStroke(2.4F));
      g.draw(new Ellipse2D.Float(cx - 15.0F, cy - 15.0F, 30.0F, 30.0F));
      if (on) {
         Icons.CHECK.draw(g, cx, cy, 16.0F, Color.WHITE);
      }
   }

   static void badge(Graphics2D g, float cx, float cy) {
      g.setColor(new Color(0, 0, 0, 60));
      g.fill(new Ellipse2D.Float(cx - 17.0F, cy - 15.0F, 34.0F, 34.0F));
      g.setColor(new Color(233, 235, 239));
      g.fill(new Ellipse2D.Float(cx - 16.0F, cy - 16.0F, 32.0F, 32.0F));
      g.setColor(new Color(34, 37, 43));
      g.fill(Ui.round(cx - 7.5F, cy - 1.6F, 15.0F, 3.2F, 1.6F));
   }

   private float dotsY() {
      return this.arranging ? 838.0F : 884.0F;
   }

   private void dots(Graphics2D g) {
      if (this.lock) {
         return;
      }

      int n = this.state.pages.size() + (this.arranging ? 0 : 1);
      float y = this.dotsY();
      g.setColor(new Color(10, 20, 28, 60));
      g.fill(Ui.round(PhoneOS.W * 0.5F - n * 9.5F - 10.0F, y - 13.0F, n * 19.0F + 20.0F, 26.0F, 13.0F));
      for (int i = 0; i < n; i++) {
         float x = PhoneOS.W * 0.5F + (i - (n - 1) * 0.5F) * 19.0F;
         g.setColor(new Color(255, 255, 255, i == this.at() ? 255 : 120));
         if (i == this.state.pages.size()) {
            // The library.
            for (int k = 0; k < 4; k++) {
               g.fill(Ui.round(x - 5.0F + k % 2 * 5.6F, y - 5.0F + k / 2 * 5.6F, 4.4F, 4.4F, 1.2F));
            }
         } else if (i > 0 && this.state.pages.get(i).isEmpty()) {
            g.fill(Ui.round(x - 5.0F, y - 1.2F, 10.0F, 2.4F, 1.2F));
            g.fill(Ui.round(x - 1.2F, y - 5.0F, 2.4F, 10.0F, 1.2F));
         } else {
            g.fill(new Ellipse2D.Float(x - 4.0F, y - 4.0F, 8.0F, 8.0F));
         }
      }
   }

   private static final float BAR_Y = 17.0F;
   private static final float TOOLS_Y = 858.0F;

   private void pill(Graphics2D g, float x, float y, float w) {
      g.setColor(PILL);
      g.fill(Ui.round(x, y, w, 46.0F, 23.0F));
   }

   private void bars(Graphics2D g) {
      this.pill(g, 40.0F, BAR_Y, 60.0F);
      Icons.PLUS.draw(g, 70.0F, BAR_Y + 23.0F, 22.0F, Color.WHITE);
      for (int i = 0; i < 2; i++) {
         float x = PhoneOS.W * 0.5F + (i == 0 ? -65.0F : 5.0F);
         this.pill(g, x, BAR_Y, 60.0F);
         turn(g, x + 30.0F, BAR_Y + 23.0F, i == 1, new Color(255, 255, 255, (i == 0 ? this.undo : this.redo).isEmpty() ? 90 : 255));
      }

      this.pill(g, PhoneOS.W - 128.0F, BAR_Y, 88.0F);
      Font f = this.os.fonts.semibold(18.0F);
      Ui.center(g, f, Color.WHITE, "Done", PhoneOS.W - 84.0F, BAR_Y + 29.5F);
      if (this.choosing) {
         int n = this.chosen.size();
         this.pill(g, 60.0F, TOOLS_Y, 284.0F);
         Ui.center(g, f, Color.WHITE, n == 0 ? "Tap what to move together" : n + " selected, drag one", 202.0F, TOOLS_Y + 29.5F);
         this.pill(g, 354.0F, TOOLS_Y, 98.0F);
         Ui.center(g, f, Color.WHITE, "Cancel", 403.0F, TOOLS_Y + 29.5F);
         return;
      }

      float x = this.toolsX();
      this.pill(g, x, TOOLS_Y, 176.0F);
      Ui.center(g, f, Color.WHITE, "Style and themes", x + 88.0F, TOOLS_Y + 29.5F);
      if (!this.lock) {
         this.pill(g, x + 186.0F, TOOLS_Y, 92.0F);
         Ui.center(g, f, Color.WHITE, "Select", x + 232.0F, TOOLS_Y + 29.5F);
      }

      x = this.freeX();
      this.pill(g, x, TOOLS_Y, 126.0F);
      Ui.text(g, f, Color.WHITE, "Free", x + 18.0F, TOOLS_Y + 29.5F);
      HomeSheet.toggle(g, x + 64.0F, TOOLS_Y + 9.5F, this.state.free);
   }

   private float toolsX() {
      return this.lock ? 98.0F : 49.0F;
   }

   private float freeX() {
      return this.toolsX() + (this.lock ? 190.0F : 288.0F);
   }

   /** The arrow of Undo, or of Redo. */
   private static void turn(Graphics2D g, float cx, float cy, boolean other, Color c) {
      AffineTransform at = g.getTransform();
      g.translate(cx, cy);
      g.scale(other ? -1.0 : 1.0, 1.0);
      java.awt.geom.Path2D.Float p = new java.awt.geom.Path2D.Float();
      p.moveTo(-3.5, -8.0);
      p.lineTo(-8.0, -3.5);
      p.lineTo(-3.5, 1.0);
      p.moveTo(-7.5, -3.5);
      p.lineTo(2.5, -3.5);
      p.curveTo(11.0, -3.5, 11.0, 8.5, 2.5, 8.5);
      p.lineTo(-0.5, 8.5);
      g.setColor(c);
      g.setStroke(new BasicStroke(2.6F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.draw(p);
      g.setTransform(at);
   }

   /** The first page as it would be with that theme. */
   void preview(Graphics2D g, State s, BufferedImage wall) {
      if (wall != null) {
         double k = Math.max((double)PhoneOS.W / wall.getWidth(), (double)PhoneOS.H / wall.getHeight());
         AffineTransform t = AffineTransform.getTranslateInstance((PhoneOS.W - wall.getWidth() * k) * 0.5, (PhoneOS.H - wall.getHeight() * k) * 0.5);
         t.scale(k, k);
         g.drawImage(wall, t, null);
      }

      for (Item i : s.pages.get(0)) {
         this.item(g, s, i, left(i.x), top(i.y), false);
      }

      if (this.lock) {
         this.os.lockButton(g, s.left, false);
         this.os.lockButton(g, s.right, true);
         return;
      }

      g.setColor(new Color(255, 255, 255, 80));
      g.fill(Ui.round(12.0F, DOCK_TOP - 16.0F, PhoneOS.W - 24.0F, 116.0F, 44.0F));
      for (int i = 0; i < s.dock.size(); i++) {
         this.app(g, s, s.dock.get(i), dockX(i, s.dock.size()), DOCK_TOP, false, false);
      }
   }

   // ------------------------------------------------------------ the open folder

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

   private void drawFolder(Graphics2D g, float mx, float my) {
      if (this.folder == null) {
         return;
      }

      float t = Math.min(1.0F, (System.nanoTime() - this.folderAt) / 2.0E8F);
      t = 1.0F - (1.0F - t) * (1.0F - t);
      Composite old = g.getComposite();
      AffineTransform at = g.getTransform();
      g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, t));
      g.setColor(new Color(0, 0, 0, 90));
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      float fx = left(this.folder.x) + ICON * 0.5F;
      float fy = top(this.folder.y) + ICON * 0.5F;
      g.translate(fx, fy);
      double k = 0.7 + 0.3 * t;
      g.scale(k, k);
      g.translate(-fx, -fy);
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
         String a = this.folder.apps.get(i);
         this.app(g, this.state, a, this.inX(i), this.inY(i), true, over(mx, my, this.inX(i), this.inY(i), ICON, ICON));
         this.place(a, this.inX(i), this.inY(i));
         if (this.arranging) {
            badge(g, this.inX(i) + 5.0F, this.inY(i) + 5.0F);
         }
      }

      g.setTransform(at);
      g.setComposite(old);
   }

   private void unfolded(Item f) {
      this.folder = f;
      this.folderAt = System.nanoTime();
   }

   // ------------------------------------------------------------ fingers

   private boolean down;
   private boolean held;
   private boolean swiping;
   private float downX;
   private float downY;
   private long downAt;
   private Item pressed;
   private int pressedDock = -1;
   /** What is being dragged, where the finger is and where in it. */
   private Item drag;
   private float dragX;
   private float dragY;
   private float offX;
   private float offY;
   private int fromPage;
   private float fromX;
   private float fromY;
   /** The cell it would go to, or the place. */
   private float[] at;
   private boolean overDock;
   private Item near;
   private long nearAt;
   /** Let go now, it would go into this one. */
   private Item onto;
   private int edge;
   /** Goes with what is dragged. */
   private final List<Item> carried = new ArrayList<>();
   private boolean listing;
   private float listFrom;
   private long edgeAt;

   void press(float x, float y) {
      if (this.sheet.open()) {
         this.sheet.press(x, y);
         return;
      }

      if (this.overview.isOpen()) {
         this.overview.press(x, y);
         return;
      }

      this.down = true;
      this.held = false;
      this.listing = false;
      this.downX = x;
      this.downY = y;
      this.downAt = this.os.clock();
      this.grab(x, y);
   }

   private void grab(float x, float y) {
      this.pressedDock = this.folder != null || this.library ? -1 : this.dockAt(x, y);
      this.pressed = this.folder != null || this.library || this.pressedDock >= 0 ? null : this.itemAt(x, y);
   }

   /** Asked again and again: a finger that stays where it is begins the arranging. */
   void watch() {
      if (this.down && !this.held && !this.arranging && !this.swiping && !this.listing && !this.overview.isOpen() && this.folder == null && System.nanoTime() - this.downAt > HOLD) {
         this.held = true;
         if (this.library) {
            this.os.homeMenuAt(this.downX, this.downY);
         } else {
            this.arrange();
         }
      }
   }

   void arrange() {
      if (this.library) {
         this.go(this.page);
      }

      this.arranging = true;
      this.spare();
      this.revision++;
   }

   void drag(float x, float y) {
      if (this.sheet.open()) {
         this.sheet.drag(x, y);
         return;
      }

      if (this.overview.isOpen()) {
         this.overview.drag(x, y);
         return;
      }

      if (!this.down) {
         return;
      }

      float dx = x - this.downX;
      if (this.drag == null && !this.swiping && !this.listing && Math.hypot(dx, y - this.downY) > 10.0) {
         if (this.folder != null) {
            this.held = true;
         } else if (this.library && !this.held && Math.abs(y - this.downY) > Math.abs(dx)) {
            this.listing = true;
            this.listFrom = this.shelf.scrolled();
         } else if (this.arranging && (this.pressed != null || this.pressedDock >= 0)) {
            this.lift();
         } else if (!this.held || this.arranging) {
            this.swiping = true;
         }
      }

      if (this.drag != null) {
         this.dragX = x;
         this.dragY = y;
         this.moved();
      } else if (this.swiping) {
         boolean end = this.at() == 0 && dx > 0.0F || this.at() == this.count() - 1 && dx < 0.0F;
         this.scroll = this.at() * PhoneOS.W - Math.max(-PhoneOS.W, Math.min(PhoneOS.W, end ? dx * 0.25F : dx));
         this.revision++;
      } else if (this.listing) {
         this.shelf.scrollTo(this.listFrom + this.downY - y);
         this.revision++;
      }
   }

   private void lift() {
      float x;
      float y;
      if (this.pressedDock >= 0) {
         int n = this.state.dock.size();
         x = dockX(this.pressedDock, n);
         y = DOCK_TOP;
         this.drag = Item.app(this.state.dock.remove(this.pressedDock));
         this.fromPage = -1;
         this.unchoose();
      } else {
         this.drag = this.pressed;
         this.fromPage = this.page;
         this.fromX = this.drag.x;
         this.fromY = this.drag.y;
         x = left(this.drag.x);
         y = top(this.drag.y);
         this.state.pages.get(this.page).remove(this.drag);
         if (this.choosing) {
            // The others come along, in the order in which they are seen.
            for (List<Item> p : this.state.pages) {
               p.stream().filter(i -> i != this.drag && this.chosen.contains(i))
                  .sorted(java.util.Comparator.<Item>comparingDouble(i -> i.y).thenComparingDouble(i -> i.x)).forEach(this.carried::add);
               p.removeIf(this.chosen::contains);
            }
         }
      }

      this.offX = this.downX - x;
      this.offY = this.downY - y;
      this.near = null;
      this.onto = null;
      this.edge = 0;
   }

   private void moved() {
      Item d = this.drag;
      float x = (this.dragX - this.offX - LEFT) / PITCH_X;
      float y = (this.dragY - this.offY - this.topY) / PhoneOS.ROW_PITCH;
      this.overDock = d.app != null && this.carried.isEmpty() && this.dragY > 902.0F;
      Item on = null;
      if (d.app != null && !this.overDock && this.carried.stream().allMatch(i -> i.app != null)) {
         // Only in its middle, or nothing could be put between two apps.
         for (Item i : this.state.pages.get(this.page)) {
            if (!i.widget() && Math.hypot(i.x - x, i.y - y) < (this.state.free ? 0.2 : 0.27)) {
               on = i;
            }
         }
      }

      if (on != this.near) {
         this.near = on;
         this.nearAt = System.nanoTime();
         this.onto = null;
      }

      Item place = new Item();
      place.w = d.w;
      place.h = d.h;
      place.at(this.state.free ? x : Math.round(x), this.state.free ? y : Math.round(y)).inside();
      this.at = new float[]{place.x, place.y};
      int side = this.lock ? 0 : this.over(0.0F);
      if (side != 0 && side != this.edge) {
         this.edge = side;
         this.edgeAt = System.nanoTime();
         this.turnPage();
      } else if (side == 0 && this.over(EDGE_BACK) == 0) {
         this.edge = 0;
      }
   }

   /** So far it has to come back before it can go over the edge again: a hand is never quite still. */
   private static final float EDGE_BACK = 12.0F;

   /** The finger, or the middle of what it drags, is past the left (-1) or the right (1) edge, or that near to it. */
   private int over(float near) {
      float middle = this.dragX - this.offX + wide(this.drag) * 0.5F;
      return Math.min(this.dragX, middle) < near ? -1 : Math.max(this.dragX, middle) > PhoneOS.W - near ? 1 : 0;
   }

   /** To the page beside, together with what is dragged. */
   private void turnPage() {
      int to = this.page + this.edge;
      if (to == this.state.pages.size() && !this.state.pages.get(this.page).isEmpty() && to < HomeLayout.MOST_PAGES) {
         this.state.pages.add(new ArrayList<>());
      }

      if (to >= 0 && to < this.state.pages.size()) {
         this.page = to;
         this.near = null;
         this.onto = null;
         this.revision++;
      }
   }

   /** What only waiting does while something is dragged: becoming a folder, and going on from page to page. */
   private void watchEdge() {
      if (this.drag == null) {
         return;
      }

      long now = System.nanoTime();
      if (this.near != null && this.onto == null && now - this.nearAt > 260_000_000L) {
         this.onto = this.near;
      }

      if (this.edge != 0 && now - this.edgeAt > 900_000_000L) {
         this.edgeAt = now;
         this.turnPage();
      }
   }

   /** True if it was a tap on something that opens. */
   boolean release(float x, float y) {
      if (this.sheet.open()) {
         this.sheet.release(x, y);
         return false;
      }

      if (this.overview.isOpen()) {
         this.overview.release(x, y);
         return false;
      }

      if (!this.down) {
         return false;
      }

      this.down = false;
      if (this.drag != null) {
         this.drop();
         return false;
      }

      if (this.swiping) {
         this.swiping = false;
         float dx = x - this.downX;
         if (dx < -70.0F && this.at() < this.count() - 1) {
            this.swipeTo(this.at() + 1);
         } else if (dx > 70.0F && this.at() > 0) {
            this.swipeTo(this.at() - 1);
         }

         this.revision++;
         return false;
      }

      if (this.held || this.listing) {
         return false;
      }

      if (!this.arranging) {
         return true;
      }

      this.tapWhileArranging(this.downX, this.downY);
      return false;
   }

   private void drop() {
      Item d = this.drag;
      this.drag = null;
      if (this.overDock) {
         int n = this.state.dock.size();
         float middle = this.dragX - this.offX + ICON * 0.5F;
         if (n < HomeLayout.DOCK) {
            int i = 0;
            while (i < n && dockX(i, n) + ICON * 0.5F < middle) {
               i++;
            }

            this.state.dock.add(i, d.app);
         } else {
            int best = 0;
            for (int i = 1; i < n; i++) {
               if (Math.abs(dockX(i, n) + ICON * 0.5F - middle) < Math.abs(dockX(best, n) + ICON * 0.5F - middle)) {
                  best = i;
               }
            }

            // The one that was there goes where this one came from.
            Item other = Item.app(this.state.dock.set(best, d.app)).at(this.fromX, this.fromY);
            int page = this.fromPage < 0 ? this.page : this.fromPage;
            this.state.pages.get(page).add(other);
            HomeLayout.settle(this.state, page, other);
         }
      } else if (this.onto != null) {
         Item o = this.onto;
         if (o.folder()) {
            o.apps.add(d.app);
            this.carried.forEach(i -> o.apps.add(i.app));
         } else {
            List<Item> p = this.state.pages.get(this.page);
            List<String> two = new ArrayList<>(List.of(o.app, d.app));
            this.carried.forEach(i -> two.add(i.app));
            p.set(p.indexOf(o), Item.folder(nameFor(two), two).at(o.x, o.y));
         }
      } else {
         if (this.at != null) {
            d.at(this.at[0], this.at[1]);
         }

         d.sx = (this.dragX - this.offX - LEFT) / PITCH_X;
         d.sy = (this.dragY - this.offY - this.topY) / PhoneOS.ROW_PITCH;
         this.state.pages.get(this.page).add(d);
         HomeLayout.settle(this.state, this.page, d);
         for (Item i : this.carried) {
            float[] gap = HomeLayout.gap(this.state.pages.get(this.page), i, new float[]{d.x, d.y});
            i.sx = d.sx;
            i.sy = d.sy;
            if (gap == null) {
               HomeLayout.later(this.state, this.page + 1, i);
            } else {
               this.state.pages.get(this.page).add(i.at(gap[0], gap[1]));
            }
         }
      }

      this.onto = null;
      this.near = null;
      this.at = null;
      this.overDock = false;
      this.carried.clear();
      this.unchoose();
      this.sweep();
      this.keep();
   }

   private void unchoose() {
      this.choosing = false;
      this.chosen.clear();
   }

   private void tapWhileArranging(float x, float y) {
      if (this.folder != null) {
         for (int i = 0; i < this.folder.apps.size(); i++) {
            if (Math.hypot(x - this.inX(i) - 5.0F, y - this.inY(i) - 5.0F) < 23.0) {
               this.takeOut(this.folder, this.folder.apps.get(i));
               return;
            }
         }

         int i = this.inFolder(x, y);
         if (i >= 0) {
            this.named();
            this.sheet.icon(this.folder.apps.get(i));
         } else {
            this.tapFolder(y);
         }

         return;
      }

      if (y < BAR_Y + 56.0F) {
         if (x > 30.0F && x < 110.0F) {
            this.sheet.gallery();
         } else if (x > 186.0F && x < 256.0F) {
            this.undo();
         } else if (x >= 256.0F && x < 326.0F) {
            this.step(this.redo, this.undo);
         } else if (x > PhoneOS.W - 140.0F) {
            this.finish();
         }

         return;
      }

      if (this.lock && y > PhoneOS.LOCK_BTN_Y - 12.0F) {
         if (x < 130.0F || x > PhoneOS.W - 130.0F) {
            this.sheet.button(x < 130.0F);
         } else {
            this.finish();
         }

         return;
      }

      if (this.choosing) {
         Item i = this.badgeAt(x, y);
         i = i != null ? i : this.dockAt(x, y) >= 0 ? null : this.itemAt(x, y);
         if (y > TOOLS_Y - 6.0F && y < TOOLS_Y + 52.0F) {
            if (x > 348.0F && x < 460.0F) {
               this.unchoose();
            }
         } else if (i != null && !this.chosen.remove(i)) {
            this.chosen.add(i);
         }

         this.revision++;
         return;
      }

      Item gone = this.badgeAt(x, y);
      if (gone != null) {
         this.remove(gone);
         this.os.undo(gone.widget() ? "Widget removed" : "Find it again under +", this::undo);
         return;
      }

      if (y > TOOLS_Y - 6.0F && y < TOOLS_Y + 52.0F) {
         if (x > this.toolsX() - 5.0F && x < this.toolsX() + 181.0F) {
            this.sheet.style();
            return;
         } else if (!this.lock && x > this.toolsX() + 181.0F && x < this.freeX() - 5.0F) {
            this.choosing = true;
            this.revision++;
            return;
         } else if (x >= this.freeX() - 5.0F && x < this.freeX() + 131.0F) {
            this.free(!this.state.free);
            return;
         }
      }

      if (this.tapDots(x, y)) {
         return;
      }

      int d = this.dockAt(x, y);
      Item i = d >= 0 ? null : this.itemAt(x, y);
      if (d >= 0) {
         this.sheet.icon(this.state.dock.get(d));
      } else if (i == null) {
         if (!this.lock && this.state.pages.get(this.page).isEmpty() && Math.hypot(x - PhoneOS.W * 0.5F, y - BLANK_Y) < 50.0) {
            this.sheet.gallery();
         } else if (y < 820.0F) {
            this.finish();
         }
      } else if (i.folder()) {
         this.unfolded(i);
      } else if (i.widget()) {
         this.sheet.widget(i);
      } else {
         this.sheet.icon(i.app);
      }
   }

   /** On the dots: all pages at once. */
   private boolean tapDots(float x, float y) {
      if (this.lock || Math.abs(y - this.dotsY()) > (this.arranging ? 13.0F : 20.0F) || Math.abs(x - PhoneOS.W * 0.5F) > this.count() * 9.5F + 24.0F) {
         return false;
      }

      this.pages();
      return true;
   }

   private void pages() {
      this.unchoose();
      this.overview.show();
      this.revision++;
   }

   private void finish() {
      this.arranging = false;
      this.unchoose();
      this.sweep();
      this.keep();
   }

   private void tapFolder(float y) {
      float top = this.panelTop();
      if (y > top - 84.0F && y < top - 20.0F) {
         this.rename();
      } else {
         this.leave();
      }
   }

   /** A widget and the app that belongs to it, or null. */
   record Tapped(String app, float x, float y, float size) {
   }

   /** A tap that hit no app. */
   Tapped tap(float x, float y) {
      if (this.library) {
         this.shelf.tap(x, y);
         this.revision++;
         return null;
      }

      if (this.folder != null) {
         this.tapFolder(y);
         return null;
      }

      if (this.tapDots(x, y)) {
         return null;
      }

      Item i = this.itemAt(x, y);
      if (i == null) {
         return null;
      }

      if (i.folder()) {
         this.unfolded(i);
         return null;
      }

      if (!i.widget()) {
         return null;
      }

      float ix = left(i.x);
      float iy = top(i.y);
      if (i.look.type.equals("music")) {
         float[] b = HomeWidgets.button(i.w, i.h);
         dev.ossphone.music.MusicPlayer m = dev.ossphone.music.MusicPlayer.get();
         if (m.current() != null && Math.hypot(x - ix - b[0], y - iy - b[1]) < 34.0) {
            m.toggle();
            this.revision++;
            return null;
         }
      }

      String app = switch (i.look.type) {
         case "photo" -> null;
         case "coords" -> "maps";
         default -> i.look.type;
      };
      float s = Math.min(wide(i), high(i));
      return app == null ? null : new Tapped(app, ix + (wide(i) - s) * 0.5F, iy + (high(i) - s) * 0.5F, s);
   }

   void scroll(float x, float y, double amount) {
      if (this.sheet.open()) {
         this.sheet.scroll(x, y, amount);
      } else if (this.overview.isOpen()) {
         return;
      } else if (this.library && (amount < 0.0 || this.shelf.scrolled() > 0.0F || this.shelf.writing())) {
         this.shelf.scrollTo(this.shelf.scrolled() - (float)amount * 70.0F);
         // The page before comes with a new turn of the wheel.
         this.wheelAt = System.nanoTime();
         this.revision++;
      } else if (this.folder == null && this.drag == null && amount != 0.0) {
         long now = System.nanoTime();
         if (now - this.wheelAt > 220_000_000L) {
            this.swipeTo(Math.max(0, Math.min(this.count() - 1, this.at() + (amount < 0.0 ? 1 : -1))));
            this.wheelAt = now;
            this.revision++;
         }
      }
   }

   private long wheelAt;

   void leave() {
      this.named();
      this.folder = null;
   }

   /** An app opens, or the phone is put away: nothing is arranged any more. */
   void stop() {
      if (this.drag != null) {
         this.edge = 0;
         this.drop();
      }

      this.down = false;
      this.swiping = false;
      this.listing = false;
      this.shelf.stop();
      this.overview.close();
      this.sheet.close();
      this.leave();
      if (this.arranging) {
         this.finish();
      }
   }

   boolean back() {
      if (this.sheet.open()) {
         this.sheet.back();
      } else if (this.overview.isOpen()) {
         this.overview.close();
         this.revision++;
      } else if (this.library) {
         if (!this.shelf.stop()) {
            this.go(this.page);
         }

         this.revision++;
      } else if (this.choosing) {
         this.unchoose();
         this.revision++;
      } else if (this.naming != null) {
         this.naming = null;
      } else if (this.folder != null) {
         this.leave();
      } else if (this.arranging) {
         this.finish();
      } else {
         return false;
      }

      return true;
   }

   // ------------------------------------------------------------ the menu of a right click

   void menu(Menu m, float x, float y, AppEntry app) {
      if (this.sheet.open() || this.overview.isOpen() || this.choosing) {
         return;
      }

      if (this.library) {
         if (app != null) {
            boolean on = HomeLayout.shown(this.state).contains(app.id);
            m.add("Edit Icon", Icons.PALETTE, () -> this.sheet.icon(app.id));
            m.add(on ? "Remove from Home" : "Add to Home Screen", on ? Icons.GRID : Icons.PLUS, () -> {
               if (on) {
                  this.hide(app.id);
               } else {
                  this.add(Item.app(app.id));
               }
            });
         }

         return;
      }

      if (this.folder != null) {
         if (app != null) {
            Item f = this.folder;
            m.add("Edit Icon", Icons.PALETTE, () -> this.sheet.icon(app.id));
            m.add("Take out of Folder", Icons.FOLDER, () -> this.takeOut(f, app.id));
            m.add("Remove from Home", Icons.GRID, () -> this.hide(app.id));
         }

         return;
      }

      Item i = this.dockAt(x, y) >= 0 ? null : this.itemAt(x, y);
      if (app != null) {
         m.add("Edit Icon", Icons.PALETTE, () -> this.sheet.icon(app.id));
      }

      if (i != null && i.folder()) {
         m.add("Rename", Icons.LETTERS, () -> {
            this.unfolded(i);
            this.rename();
         });
         m.add("Take All Apps Out", Icons.GRID, () -> {
            List<Item> p = this.state.pages.get(this.page);
            int n = this.page;
            p.remove(i);
            for (String a : i.apps) {
               Item one = Item.app(a);
               float[] gap = HomeLayout.gap(p, one, new float[]{i.x, i.y});
               if (gap == null) {
                  HomeLayout.later(this.state, n + 1, one);
               } else {
                  p.add(one.at(gap[0], gap[1]));
               }
            }

            this.keep();
         });
      } else if (i != null && i.widget()) {
         m.add("Edit Widget", Icons.PALETTE, () -> this.sheet.widget(i));
         m.add("Make a Copy", Icons.COPY, () -> this.add(i.copy()));
         m.red("Remove Widget", Icons.TRASH, () -> {
            this.remove(i);
            this.os.undo("Widget removed", this::undo);
         });
      } else if (i != null) {
         m.add("Add to Folder", Icons.FOLDER, () -> {
            Menu which = new Menu();
            for (Item f : this.state.pages.get(this.page)) {
               if (f.folder()) {
                  which.add(f.name, Icons.FOLDER, () -> {
                     this.state.pages.forEach(p -> p.remove(i));
                     f.apps.add(i.app);
                     this.sweep();
                     this.keep();
                  });
               }
            }

            which.add("New Folder", Icons.PLUS, () -> {
               List<Item> p = this.state.pages.get(this.page);
               int k = p.indexOf(i);
               if (k >= 0) {
                  Item f = Item.folder(nameFor(List.of(i.app)), List.of(i.app)).at(i.x, i.y);
                  p.set(k, f);
                  this.keep();
                  this.unfolded(f);
                  this.rename();
               }
            });
            this.os.show(which, x, y);
         });
      }

      if (app != null) {
         m.add("Remove from Home", Icons.GRID, () -> {
            this.hide(app.id);
            this.os.undo("Find it again under +", this::undo);
         });
      }

      if (!this.lock) {
         m.add("All Pages", Icons.COPY, this::pages);
      }

      m.add("Edit Home Screen", Icons.LAYERS, this::arrange);
   }

   private void takeOut(Item from, String app) {
      for (int n = 0; n < this.state.pages.size(); n++) {
         List<Item> p = this.state.pages.get(n);
         if (p.contains(from)) {
            from.apps.remove(app);
            Item one = Item.app(app);
            float[] gap = HomeLayout.gap(p, one, new float[]{from.x, from.y});
            if (gap == null) {
               HomeLayout.later(this.state, n + 1, one);
            } else {
               p.add(one.at(gap[0], gap[1]));
            }

            this.unfold(p, from);
            break;
         }
      }

      this.keep();
   }

   // ------------------------------------------------------------ writing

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
      if (this.sheet.writing()) {
         this.sheet.typed(text);
      } else if (this.library) {
         this.shelf.typed(text);
         this.revision++;
      } else {
         this.naming.insert(text.replaceAll("\\R", " "));
      }
   }

   void key(int key) {
      if (this.sheet.writing()) {
         this.sheet.key(key);
      } else if (this.library) {
         this.shelf.key(key);
         this.revision++;
      } else if (Keys.enter(key)) {
         this.named();
      } else {
         this.naming.key(key);
      }
   }
}
