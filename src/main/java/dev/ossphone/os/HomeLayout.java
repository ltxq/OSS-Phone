package dev.ossphone.os;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** What is on the home screen and where, in cells of four columns and six rows; kept in a file of its own. */
final class HomeLayout {
   static final int COLS = 4;
   static final int ROWS = 6;
   static final int DOCK = 4;
   static final int MOST_PAGES = 12;
   private static final int MOST_ITEMS = 80;
   private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
   static final List<String> KINDS = List.of("photo", "time", "clock", "calendar", "weather", "music", "notes", "coords");

   /** A picture and which part of it is seen: what lies in the middle (0 to 1) and how much larger than just covering. */
   static final class Pic {
      String img;
      double cx = 0.5;
      double cy = 0.5;
      double z = 1.0;

      Pic() {
      }

      Pic(String img, double cx, double cy, double z) {
         this.img = img;
         this.cx = cx;
         this.cy = cy;
         this.z = z;
      }

      int hash() {
         return ((this.img.hashCode() * 31 + Double.hashCode(this.cx)) * 31 + Double.hashCode(this.cy)) * 31 + Double.hashCode(this.z);
      }
   }

   /** The text on a widget; x and y (0 to 1) are its middle. */
   static final class Words {
      String s = "Hello";
      String font = "Heavy";
      float size = 40.0F;
      int color = 0xFFFFFFFF;
      int align = 1;
      float x = 0.5F;
      float y = 0.5F;

      int hash() {
         return ((((((this.s.hashCode() * 31 + this.font.hashCode()) * 31 + Float.hashCode(this.size)) * 31 + this.color) * 31 + this.align) * 31 + Float.hashCode(this.x))) * 31 + Float.hashCode(this.y);
      }
   }

   static final class Widget {
      String type = "photo";
      /** Two colors from top to bottom; null: the weather's own. */
      int[] bg;
      float op = 1.0F;
      float rad = 30.0F;
      float dim;
      int ink = 0xFFFFFFFF;
      boolean label;
      String name = "";
      Pic pic;
      Words text;
      /** A clock: 0 with hands, 1 in digits, 2 the time in the game. The large time: 0 in one line, 1 in two. */
      int face;
      /** Only the large time: its letters (empty: the phone's), size, side, where the date is (0 above, 1 below, 2 nowhere). */
      String font = "";
      float big = 1.0F;
      int align = 1;
      int day;
      boolean game;

      int hash() {
         int h = this.type.hashCode() * 31 + java.util.Arrays.hashCode(this.bg);
         h = ((h * 31 + Float.hashCode(this.op)) * 31 + Float.hashCode(this.rad)) * 31 + Float.hashCode(this.dim);
         h = (h * 31 + this.ink) * 31 + this.face;
         h = ((((h * 31 + this.font.hashCode()) * 31 + Float.hashCode(this.big)) * 31 + this.align) * 31 + this.day) * 31 + (this.game ? 1 : 0);
         return (h * 31 + (this.pic == null ? 0 : this.pic.hash())) * 31 + (this.text == null ? 0 : this.text.hash());
      }
   }

   /** One thing on a page: an app, a folder of apps, or a widget. */
   static final class Item {
      String app;
      String name;
      List<String> apps;
      Widget look;
      int w = 1;
      int h = 1;
      float x;
      float y;
      /** Where it is drawn, on its way to where it belongs. */
      transient float sx = Float.NaN;
      transient float sy;

      static Item app(String id) {
         Item i = new Item();
         i.app = id;
         return i;
      }

      static Item folder(String name, List<String> apps) {
         Item i = new Item();
         i.name = name;
         i.apps = new ArrayList<>(apps);
         return i;
      }

      static Item widget(int w, int h, Widget look) {
         Item i = new Item();
         i.w = w;
         i.h = h;
         i.look = look;
         return i;
      }

      Item at(float x, float y) {
         this.x = x;
         this.y = y;
         return this;
      }

      boolean folder() {
         return this.apps != null;
      }

      boolean widget() {
         return this.look != null;
      }

      boolean hits(Item o) {
         return this.x < o.x + o.w - 0.02F && o.x < this.x + this.w - 0.02F && this.y < o.y + o.h - 0.02F && o.y < this.y + this.h - 0.02F;
      }

      void inside() {
         this.x = Math.max(0.0F, Math.min(COLS - this.w, this.x));
         this.y = Math.max(0.0F, Math.min(ROWS - this.h, this.y));
      }

      Item copy() {
         return GSON.fromJson(GSON.toJson(this), Item.class);
      }
   }

   /** How the player wants one app to look. */
   static final class Icon {
      String name = "";
      boolean hide;
      Pic pic;
      String sign;
      int[] bg;
      int ink = 0xFFFFFFFF;

      /** It has a look of its own, not only a name. */
      boolean drawn() {
         return this.pic != null || this.sign != null;
      }

      int hash() {
         return ((this.pic == null ? 0 : this.pic.hash()) * 31 + (this.sign == null ? 0 : this.sign.hashCode())) * 31 + java.util.Arrays.hashCode(this.bg) * 7 + this.ink;
      }
   }

   static final class State {
      List<List<Item>> pages = new ArrayList<>();
      /** Pages that are kept but not on the home screen. */
      List<List<Item>> off = new ArrayList<>();
      List<String> dock = new ArrayList<>();
      /** Apps that are there but were taken off the home screen. */
      List<String> hidden = new ArrayList<>();
      Map<String, Icon> icons = new java.util.TreeMap<>();
      boolean free;
      int pack;
      /** See {@link HomeWall}. */
      long wall;
      /** Only the lock screen: what its two buttons are, "torch", "none" or an app. */
      String left;
      String right;

      State copy() {
         return read(write(this));
      }
   }

   static final class Theme {
      String name;
      State state;

      Theme(String name, State state) {
         this.name = name;
         this.state = state;
      }
   }

   private static final class Kept {
      State now;
      List<Theme> themes;
   }

   private HomeLayout() {
   }

   static String write(State s) {
      return GSON.toJson(tree(s));
   }

   /** Without the blank page that waits at the end while the home screen is arranged. */
   private static JsonObject tree(State s) {
      JsonObject o = GSON.toJsonTree(s).getAsJsonObject();
      JsonArray pages = o.getAsJsonArray("pages");
      while (pages.size() > 1 && pages.get(pages.size() - 1).getAsJsonArray().isEmpty()) {
         pages.remove(pages.size() - 1);
      }

      return o;
   }

   static State read(String json) {
      return clean(GSON.fromJson(json, State.class));
   }

   // ------------------------------------------------------------ the file

   private static Path file(String name) {
      return net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve(name + ".json");
   }

   /** What was kept, or null if there is nothing (or nothing that can be read). */
   static State load(String name, List<Theme> themes) {
      try {
         Path f = file(name);
         if (!Files.exists(f)) {
            return null;
         }

         Kept k = GSON.fromJson(Files.readString(f), Kept.class);
         if (k == null) {
            return null;
         }

         if (k.themes != null) {
            for (Theme t : k.themes) {
               if (t != null && t.state != null && themes.size() < 30) {
                  themes.add(new Theme(t.name == null ? "Mine" : t.name, clean(t.state)));
               }
            }
         }

         return k.now == null ? null : clean(k.now);
      } catch (IOException | RuntimeException | LinkageError e) {
         dev.ossphone.OssPhone.LOGGER.warn("Could not read {}.json", name, e);
         setAside(name);
         return null;
      }
   }

   /** What cannot be read is not written over. */
   private static void setAside(String name) {
      try {
         Path f = file(name);
         Files.move(f, f.resolveSibling(name + ".broken.json"), StandardCopyOption.REPLACE_EXISTING);
      } catch (IOException | RuntimeException | LinkageError e) {
         // Then it is lost with the next change.
      }
   }

   static void save(String name, State now, List<Theme> themes) {
      try {
         JsonObject k = new JsonObject();
         k.add("now", tree(now));
         k.add("themes", GSON.toJsonTree(themes));
         dev.ossphone.SafeFile.write(file(name), GSON.toJson(k));
      } catch (IOException | RuntimeException | LinkageError e) {
         dev.ossphone.OssPhone.LOGGER.warn("Could not save {}.json", name);
      }
   }

   // ------------------------------------------------------------ making sure that it can be drawn

   private static double in(double v, double least, double most, double usual) {
      return Double.isFinite(v) ? Math.max(least, Math.min(most, v)) : usual;
   }

   private static Pic clean(Pic p) {
      if (p == null || p.img == null || !HomePictures.named(p.img)) {
         return null;
      }

      p.cx = in(p.cx, 0.0, 1.0, 0.5);
      p.cy = in(p.cy, 0.0, 1.0, 0.5);
      p.z = in(p.z, 1.0, HomeCrop.MOST, 1.0);
      return p;
   }

   private static String shorter(String s, int most) {
      return s == null ? "" : s.length() > most ? s.substring(0, most) : s;
   }

   private static void clean(Widget d) {
      d.type = KINDS.contains(d.type) ? d.type : "photo";
      if (d.bg == null || d.bg.length != 2) {
         d.bg = d.type.equals("weather") ? null : new int[]{0xFF23262E, 0xFF101216};
      }

      d.op = (float)in(d.op, 0.0, 1.0, 1.0);
      d.rad = (float)in(d.rad, 0.0, 60.0, 30.0);
      d.dim = (float)in(d.dim, 0.0, 0.7, 0.0);
      d.face = (int)in(d.face, 0, 2, 0);
      d.name = shorter(d.name, 24);
      d.font = HomeWidgets.FONTS.contains(d.font) ? d.font : "";
      d.big = (float)in(d.big, 0.4, 1.6, 1.0);
      d.align = (int)in(d.align, 0, 2, 1);
      d.day = (int)in(d.day, 0, 2, 0);
      d.pic = clean(d.pic);
      if (d.text != null) {
         Words t = d.text;
         t.s = shorter(t.s, 160);
         t.font = HomeWidgets.FONTS.contains(t.font) ? t.font : "Regular";
         t.size = (float)in(t.size, 10.0, 160.0, 40.0);
         t.align = (int)in(t.align, 0, 2, 1);
         t.x = (float)in(t.x, 0.0, 1.0, 0.5);
         t.y = (float)in(t.y, 0.0, 1.0, 0.5);
      }
   }

   /** The file may have been written by hand, or by another version. */
   private static List<List<Item>> clean(List<List<Item>> from, Set<String> seen, int most) {
      List<List<Item>> pages = new ArrayList<>();
      if (from != null) {
         for (List<Item> p : from) {
            List<Item> next = new ArrayList<>();
            if (p != null && pages.size() < most) {
               for (Item i : p) {
                  if (i == null || next.size() >= MOST_ITEMS) {
                     continue;
                  }

                  if (i.look != null) {
                     i.app = null;
                     i.apps = null;
                     clean(i.look);
                     boolean known = i.w == 2 && i.h == 2 || i.w == 4 && (i.h == 1 || i.h == 2 || i.h == 4);
                     i.w = known ? i.w : 2;
                     i.h = known ? i.h : 2;
                  } else {
                     i.w = 1;
                     i.h = 1;
                     if (i.apps != null) {
                        i.app = null;
                        i.apps = new ArrayList<>(i.apps);
                        i.apps.removeIf(a -> a == null || !seen.add(a));
                        i.name = i.name == null || i.name.isBlank() ? "Folder" : shorter(i.name, 24);
                        if (i.apps.isEmpty()) {
                           continue;
                        }
                     } else if (i.app == null || !seen.add(i.app)) {
                        continue;
                     }
                  }

                  i.x = (float)in(i.x, 0.0, COLS, 0.0);
                  i.y = (float)in(i.y, 0.0, ROWS, 0.0);
                  i.inside();
                  next.add(i);
               }
            }

            if (pages.size() < most) {
               pages.add(next);
            }
         }
      }

      return pages;
   }

   static State clean(State s) {
      State out = s == null ? new State() : s;
      for (List<List<Item>> all : java.util.Arrays.asList(out.pages, out.off)) {
         if (all != null) {
            // Of an app that is gone: a picture in its place would only be empty.
            all.forEach(page -> {
               if (page != null) {
                  page.removeIf(it -> it != null && it.look != null && "pets".equals(it.look.type));
               }
            });
         }
      }

      Set<String> seen = new HashSet<>();
      List<List<Item>> pages = clean(out.pages, seen, MOST_PAGES);
      if (pages.isEmpty()) {
         pages.add(new ArrayList<>());
      }

      out.pages = pages;
      out.off = clean(out.off, seen, MOST_PAGES);
      out.off.removeIf(List::isEmpty);
      out.dock = out.dock == null ? new ArrayList<>() : new ArrayList<>(out.dock);
      out.dock.removeIf(a -> a == null || !seen.add(a));
      while (out.dock.size() > DOCK) {
         seen.remove(out.dock.remove(out.dock.size() - 1));
      }

      out.hidden = out.hidden == null ? new ArrayList<>() : new ArrayList<>(out.hidden);
      out.hidden.removeIf(a -> a == null || !seen.add(a));
      Map<String, Icon> icons = new java.util.TreeMap<>();
      if (out.icons != null) {
         out.icons.forEach((id, c) -> {
            if (id != null && c != null) {
               c.name = shorter(c.name, 24);
               c.pic = clean(c.pic);
               c.sign = c.pic != null || !HomeSigns.NAMES.contains(c.sign == null ? "" : c.sign) ? null : c.sign;
               c.bg = c.bg != null && c.bg.length == 2 ? c.bg : new int[]{0xFF7CC4FF, 0xFF2F6FE0};
               icons.put(id, c);
            }
         });
      }

      out.icons = icons;
      out.pack = Math.floorMod(out.pack, 3);
      if (!out.free) {
         tidy(out);
      }

      return out;
   }

   // ------------------------------------------------------------ room on the grid

   /** The nearest gap for it on that page, or without {@code near} the first one; null if there is none. */
   static float[] gap(List<Item> page, Item it, float[] near) {
      float[] best = null;
      double least = Double.MAX_VALUE;
      Item t = new Item();
      t.w = it.w;
      t.h = it.h;
      for (int y = 0; y <= ROWS - it.h; y++) {
         for (int x = 0; x <= COLS - it.w; x++) {
            t.x = x;
            t.y = y;
            if (page.stream().anyMatch(o -> o != it && o.hits(t))) {
               continue;
            }

            double d = near == null ? y * 10.0 + x : Math.hypot(x - near[0], (y - near[1]) * 1.01);
            if (d < least) {
               least = d;
               best = new float[]{x, y};
            }
         }
      }

      return best;
   }

   private static final Comparator<Item> BIG_FIRST = Comparator.<Item>comparingInt(i -> -i.w * i.h).thenComparingDouble(i -> i.y).thenComparingDouble(i -> i.x);

   /** Puts it in the first gap from that page on. Returns the page. */
   static int later(State s, int page, Item it) {
      for (int n = page; ; n++) {
         while (s.pages.size() <= n) {
            s.pages.add(new ArrayList<>());
         }

         float[] at = gap(s.pages.get(n), it, null);
         if (at != null) {
            it.at(at[0], at[1]);
            s.pages.get(n).add(it);
            return n;
         }
      }
   }

   /** It was put there. On the grid, what is in its way goes to the nearest gap, or else to the next page. */
   static void settle(State s, int page, Item it) {
      if (s.free) {
         it.inside();
         return;
      }

      it.x = Math.round(it.x);
      it.y = Math.round(it.y);
      it.inside();
      List<Item> p = s.pages.get(page);
      List<Item> out = new ArrayList<>(p.stream().filter(o -> o != it && o.hits(it)).sorted(BIG_FIRST).toList());
      if (out.isEmpty()) {
         return;
      }

      p.removeAll(out);
      List<Item> far = new ArrayList<>();
      for (Item o : out) {
         float[] at = gap(p, o, new float[]{o.x, o.y});
         if (at == null) {
            far.add(o);
         } else {
            p.add(o.at(at[0], at[1]));
         }
      }

      for (Item o : far) {
         later(s, page + 1, o);
      }
   }

   /** Everything on whole cells, and nothing on top of another. */
   static void tidy(State s) {
      for (int n = 0; n < s.pages.size(); n++) {
         List<Item> all = new ArrayList<>(s.pages.get(n));
         boolean fine = true;
         for (int i = 0; i < all.size() && fine; i++) {
            Item a = all.get(i);
            fine = a.x == Math.rint(a.x) && a.y == Math.rint(a.y);
            for (int k = 0; k < i && fine; k++) {
               fine = !a.hits(all.get(k));
            }
         }

         if (fine) {
            continue;
         }

         all.sort(BIG_FIRST);
         List<Item> page = new ArrayList<>();
         s.pages.set(n, page);
         for (Item o : all) {
            float[] at = gap(page, o, new float[]{o.x, o.y});
            if (at == null) {
               later(s, n + 1, o);
            } else {
               page.add(o.at(at[0], at[1]));
            }
         }
      }
   }

   /** Empty pages go, but for the last one that is left. */
   static void sweep(State s) {
      s.off.removeIf(List::isEmpty);
      s.pages.removeIf(List::isEmpty);
      if (s.pages.isEmpty()) {
         s.pages.add(new ArrayList<>());
      }
   }

   // ------------------------------------------------------------ apps come and go

   /** Where an app was that is gone, so that it finds back: page (-1 the dock, -2 a folder), x, y. */
   record Was(int page, float x, float y, String folder) {
   }

   /** Only these apps are there: others go, and new ones are put in the first gap of the last page. */
   static void match(State s, List<String> there, Map<String, Was> was) {
      Set<String> has = new HashSet<>(there);
      Map<String, Was> gone = new HashMap<>();
      for (int i = 0; i < s.dock.size(); i++) {
         if (!has.contains(s.dock.get(i))) {
            gone.put(s.dock.get(i), new Was(-1, i, 0.0F, null));
         }
      }

      s.dock.removeAll(gone.keySet());
      for (int n = 0; n < s.pages.size(); n++) {
         for (Item i : new ArrayList<>(s.pages.get(n))) {
            if (i.app != null && !has.contains(i.app)) {
               gone.put(i.app, new Was(n, i.x, i.y, null));
               s.pages.get(n).remove(i);
            } else if (i.folder()) {
               for (String a : new ArrayList<>(i.apps)) {
                  if (!has.contains(a)) {
                     gone.put(a, new Was(-2, 0.0F, 0.0F, i.name));
                     i.apps.remove(a);
                  }
               }

               if (i.apps.isEmpty()) {
                  s.pages.get(n).remove(i);
               }
            }
         }
      }

      for (List<Item> p : s.off) {
         p.removeIf(i -> i.app != null && !has.contains(i.app) || i.folder() && i.apps.removeIf(a -> !has.contains(a)) && i.apps.isEmpty());
      }

      was.putAll(gone);
      s.hidden.removeIf(a -> !has.contains(a));
      Set<String> on = shown(s);
      on.addAll(apps(s.off));
      on.addAll(s.hidden);
      sweep(s);
      for (String a : there) {
         if (on.contains(a)) {
            continue;
         }

         Was w = was.remove(a);
         if (w != null && w.page == -1 && s.dock.size() < DOCK) {
            s.dock.add(Math.min((int)w.x, s.dock.size()), a);
            continue;
         }

         if (w != null && w.page == -2) {
            Item f = s.pages.stream().flatMap(List::stream).filter(i -> i.folder() && i.name.equals(w.folder)).findFirst().orElse(null);
            if (f != null) {
               f.apps.add(a);
               continue;
            }
         }

         Item i = Item.app(a);
         if (w != null && w.page >= 0 && w.page < s.pages.size()) {
            List<Item> p = s.pages.get(w.page);
            i.at(w.x, w.y);
            if (s.free || p.stream().noneMatch(o -> o.hits(i))) {
               p.add(i);
               continue;
            }
         }

         later(s, s.pages.size() - 1, i);
      }
   }

   /** Every app on a page, in a folder or in the dock. */
   static Set<String> shown(State s) {
      Set<String> on = apps(s.pages);
      on.addAll(s.dock);
      return on;
   }

   static Set<String> apps(List<List<Item>> pages) {
      Set<String> on = new HashSet<>();
      for (List<Item> p : pages) {
         for (Item i : p) {
            if (i.app != null) {
               on.add(i.app);
            } else if (i.folder()) {
               on.addAll(i.apps);
            }
         }
      }

      return on;
   }
}
