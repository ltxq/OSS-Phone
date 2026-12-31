package dev.ossphone.os.apps;

import com.google.gson.Gson;
import dev.ossphone.SafeFile;
import dev.ossphone.convert.Shown;
import dev.ossphone.convert.Tools;
import dev.ossphone.convert.Units;
import dev.ossphone.maths.Formula;
import dev.ossphone.os.Device;
import dev.ossphone.os.Hits;
import dev.ossphone.os.Icons;
import dev.ossphone.os.Keys;
import dev.ossphone.os.Lang;
import dev.ossphone.os.Menu;
import dev.ossphone.os.PhoneApp;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.TextEdit;
import dev.ossphone.os.Ui;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.geom.Rectangle2D;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Everything into everything: a number is typed once and stands there in all units of its kind. */
public final class ConvertApp implements PhoneApp {
   private static final Color ACCENT = new Color(255, 128, 32);
   private static final Gson GSON = new Gson();
   private static final float X = 21.0F;
   private static final float W = PhoneOS.W - 2.0F * X;
   private static final float TOP = 130.0F;
   private static final float BOTTOM = 1050.0F;
   private static final float TILE = 74.0F;
   private static final float LINE = 62.0F;
   private static final int RECENT = 4;

   /** @param badge what stands in its corner */
   private record Subject(String name, String badge, Color color) {
   }

   /** Units and calculations of the same subject are in one place. */
   private static final List<Subject> SUBJECTS = List.of(new Subject("Every Day", "kg", new Color(255, 128, 32)), new Subject("Date and Time", "31", new Color(235, 64, 70)), new Subject("Sizes", "XL", new Color(214, 74, 150)), new Subject("Kitchen", "tsp", new Color(196, 120, 40)),
      new Subject("Electricity", "V", new Color(226, 166, 0)), new Subject("Files and Internet", "GB", new Color(20, 122, 230)), new Subject("Colors and Pictures", "RGB", new Color(140, 84, 222)), new Subject("Sound and Music", "Hz", new Color(86, 92, 224)),
      new Subject("Machines and Building", "N⋅m", new Color(96, 110, 128)), new Subject("Heat and Light", "lx", new Color(240, 96, 40)), new Subject("Weather and Nature", "°C", new Color(24, 156, 190)), new Subject("Science", "mol", new Color(30, 160, 96)),
      new Subject("For No Good Reason", "?", new Color(120, 120, 130)));

   private static final class Saved {
      List<String> recent = new ArrayList<>();
      /** By kind: the sign of the unit that was typed last. */
      Map<String, String> from = new HashMap<>();
   }

   private final Hits hits = new Hits();
   private final TextEdit search = new TextEdit("", 80);
   private final TextEdit value = new TextEdit("1", 60);
   private Saved saved;
   private boolean writing;
   private Subject subject;
   private Units.Kind kind;
   private Units.Unit from;
   /** The one that was asked for ("5 ft to cm"): stands first. */
   private Units.Unit to;
   private Tools.Tool tool;
   private int way;
   private int field;
   private TextEdit[] fields = new TextEdit[0];
   /** Of a tool that takes only some of its fields: those that count, the oldest first. */
   private final List<Integer> filled = new ArrayList<>();
   private float scroll;
   private float scrollMax;
   private float mainScroll;
   private float subjectScroll;
   /** The field whose list of choices is open, or -1. */
   private int picking = -1;

   // ------------------------------------------------------------ what is kept

   private static Path file() {
      return Device.get().dataDir().resolve("convert.json");
   }

   private Saved saved() {
      if (this.saved == null) {
         Saved s = SafeFile.read(file(), t -> GSON.fromJson(t, Saved.class));
         this.saved = s == null ? new Saved() : s;
         if (this.saved.recent == null) {
            this.saved.recent = new ArrayList<>();
         }

         if (this.saved.from == null) {
            this.saved.from = new HashMap<>();
         }

         this.saved.recent.removeIf(n -> n == null || Units.kind(n) == null && tool(n) == null);
      }

      return this.saved;
   }

   private void used(String name) {
      List<String> r = this.saved().recent;
      r.remove(name);
      r.add(0, name);
      while (r.size() > RECENT) {
         r.remove(r.size() - 1);
      }

      this.save();
   }

   private void save() {
      try {
         SafeFile.write(file(), GSON.toJson(this.saved()));
      } catch (IOException e) {
         // Kept until the game ends.
      }
   }

   private static Tools.Tool tool(String name) {
      for (Tools.Tool t : Tools.ALL) {
         if (t.name().equals(name)) {
            return t;
         }
      }

      return null;
   }

   // ------------------------------------------------------------ going around

   private void open(Units.Kind k, Units.Unit from, Units.Unit to, String value) {
      this.leaveMain();
      this.kind = k;
      Units.Unit last = k.unit(this.saved().from.getOrDefault(k.name(), ""));
      this.from = from != null ? from : last != null ? last : k.units().get(0);
      this.to = to;
      this.set(this.value, value);
      this.used(k.name());
   }

   private void open(Tools.Tool t) {
      this.leaveMain();
      this.tool = t;
      // Years are counted from the Buddha in Thailand.
      this.way = t.years() && Lang.code().equals("th") ? 1 : 0;
      this.field = 0;
      this.filled.clear();
      this.fields = new TextEdit[t.fields().size()];
      for (int i = 0; i < this.fields.length; i++) {
         this.fields[i] = new TextEdit(t.first(i, this.way), t.fields().get(i).words() ? 300 : 40);
         if (this.shares(i) && !this.fields[i].text().isEmpty()) {
            this.filled.add(i);
         }
      }

      int i = 0;
      while (i < this.fields.length - 1 && t.fields().get(i).picks() != null) {
         i++;
      }

      if (t.fields().get(i).picks() == null) {
         this.choose(i);
      } else {
         // Nothing to write: its choices open with a click.
         this.writing = false;
      }

      this.used(t.name());
   }

   private void leaveMain() {
      if (this.kind == null && this.tool == null) {
         if (this.subject == null) {
            this.mainScroll = this.scroll;
         } else {
            this.subjectScroll = this.scroll;
         }
      }

      this.kind = null;
      this.tool = null;
      this.picking = -1;
      this.scroll = 0.0F;
      this.writing = true;
      this.hits.bump();
   }

   /** Back to the subject it was opened from, or to the first page. */
   private void home() {
      if (this.picking >= 0) {
         this.picking = -1;
         this.scroll = 0.0F;
         this.hits.bump();
         return;
      } else if (this.kind == null && this.tool == null) {
         this.subject = null;
      }

      this.kind = null;
      this.tool = null;
      this.writing = false;
      this.scroll = this.subject == null ? this.mainScroll : this.subjectScroll;
      this.hits.bump();
   }

   private void open(Subject s) {
      this.mainScroll = this.scroll;
      this.subject = s;
      this.scroll = 0.0F;
      this.writing = false;
      this.hits.bump();
   }

   private boolean onMain() {
      return this.kind == null && this.tool == null && this.subject == null;
   }

   private void set(TextEdit t, String to) {
      // All of it is chosen, so the first key replaces it.
      t.set(to);
      t.key(Keys.ALL);
      this.hits.bump();
   }

   private void choose(int i) {
      this.field = i;
      if (this.tool.fields().get(i).picks() != null) {
         this.picking = i;
         this.writing = false;
         this.scroll = 0.0F;
      } else {
         this.writing = true;
         this.fields[i].key(Keys.ALL);
      }

      this.hits.bump();
   }

   /** Is it one of the fields of which only some can be filled in? The power factor always counts. */
   private boolean shares(int i) {
      return this.tool.most() > 0 && this.tool.fields().get(i).picks() == null && !this.tool.fields().get(i).name().equals("Power factor");
   }

   /** The power factor is nothing for direct current. */
   private boolean hasField(int i) {
      return !(this.tool.fields().get(i).name().equals("Power factor") && this.way == 0);
   }

   private TextEdit edit() {
      return this.kind != null ? this.value : this.tool != null ? this.fields[this.field] : this.search;
   }

   /** A number, or a sum such as 3*12+4. */
   private static double number(String s) {
      double v = Units.value(s);
      if (Double.isNaN(v) && !s.isBlank()) {
         try {
            Formula.Part p = Formula.read(s.replace(",", ""), 0.0);
            return Formula.hasX(p) ? Double.NaN : Formula.at(p, 0.0, true);
         } catch (RuntimeException e) {
            return Double.NaN;
         }
      }

      return v;
   }

   private void changed() {
      if (this.kind == null && this.tool == null) {
         this.scroll = 0.0F;
      } else if (this.tool != null && this.shares(this.field)) {
         this.filled.remove((Integer)this.field);
         if (!this.fields[this.field].text().isBlank()) {
            this.filled.add(this.field);
            while (this.filled.size() > this.tool.most()) {
               this.fields[this.filled.remove(0)].set("");
            }
         }
      }

      this.hits.bump();
   }

   private void copy(PhoneOS os, String s) {
      Device.get().copy(s);
      os.undo(Lang.f("Copied {}", s), null);
   }

   // ------------------------------------------------------------ drawing

   @Override
   public void render(Graphics2D g, float mx, float my, PhoneOS os) {
      this.hits.clear();
      g.setColor(Ui.GROUPED_BG);
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      if (this.kind != null) {
         this.units(g, os);
      } else if (this.tool != null && this.picking >= 0) {
         this.picks(g, os);
      } else if (this.tool != null) {
         this.sums(g, os);
      } else if (this.subject != null) {
         this.subject(g, os);
      } else {
         this.main(g, os);
      }
   }

   private void limit(float height) {
      this.scrollMax = Math.max(0.0F, height - BOTTOM);
      this.scroll = Math.max(0.0F, Math.min(this.scroll, this.scrollMax));
   }

   /** Covers what was scrolled under it. */
   private void head(Graphics2D g, PhoneOS os, String title, float height) {
      g.setColor(Ui.GROUPED_BG);
      g.fill(new Rectangle2D.Float(0.0F, 0.0F, PhoneOS.W, height));
      this.hits.add(0.0F, 0.0F, PhoneOS.W, height, () -> {
      });
      if (title != null) {
         Ui.back(g, os, "Back", ACCENT);
         Font f = os.fonts.semibold(23.0F);
         Ui.center(g, f, Ui.LABEL, Ui.fit(g, f, Lang.t(title), 270.0F), PhoneOS.W * 0.5F, 103.0F);
         this.hits.add(0.0F, 66.0F, 120.0F, 60.0F, this::home);
      }
   }

   private void main(Graphics2D g, PhoneOS os) {
      String asked = this.search.text().strip();
      float y = 226.0F - this.scroll;
      if (!asked.isEmpty()) {
         y = this.found(g, os, asked, y);
      } else {
         List<Object> recent = new ArrayList<>();
         for (String n : this.saved().recent) {
            Units.Kind k = Units.kind(n);
            recent.add(k != null ? k : tool(n));
         }

         y = this.tiles(g, os, "Recent", recent, y);
         y = this.subjects(g, os, y);
      }

      this.limit(y + this.scroll);
      this.head(g, os, null, 206.0F);
      Ui.text(g, os.fonts.bold(40.0F), Ui.LABEL, "Converter", X, 122.0F);
      g.setColor(Ui.FILL);
      g.fill(Ui.round(X, 142.0F, W, 50.0F, 14.0F));
      Icons.MAGNIFIER.draw(g, X + 26.0F, 167.0F, 21.0F, Ui.SECONDARY);
      this.search.line(g, os.fonts.regular(21.0F), Ui.LABEL, ACCENT, Lang.t("5 ft to cm, or a name"), X + 48.0F, 174.0F, W - 100.0F, this.writing);
      this.hits.add(X, 142.0F, W, 50.0F, () -> this.writing = true);
      if (!asked.isEmpty()) {
         Ui.center(g, os.fonts.semibold(22.0F), Ui.SECONDARY, "✕", X + W - 26.0F, 175.0F);
         this.hits.add(X + W - 54.0F, 142.0F, 54.0F, 50.0F, () -> {
            this.search.set("");
            this.changed();
         });
      }
   }

   /** The names of the subjects, in their order. */
   public static List<String> names() {
      return SUBJECTS.stream().map(Subject::name).toList();
   }

   private static List<Object> units(Subject s) {
      return new ArrayList<>(Units.ALL.stream().filter(k -> k.group().equals(s.name())).toList());
   }

   private static List<Object> tools(Subject s) {
      return new ArrayList<>(Tools.ALL.stream().filter(t -> t.group().equals(s.name())).toList());
   }

   private static String name(Object o) {
      return o instanceof Units.Kind k ? k.name() : ((Tools.Tool)o).name();
   }

   private float subjects(Graphics2D g, PhoneOS os, float y) {
      Ui.text(g, os.fonts.semibold(17.0F), Ui.SECONDARY, "Categories", X + 6.0F, y + 18.0F);
      y += 30.0F;
      float row = 80.0F;
      for (Subject s : SUBJECTS) {
         float at = y;
         y += row + 10.0F;
         if (at > PhoneOS.H || at < 100.0F) {
            continue;
         }

         g.setColor(Ui.CARD);
         g.fill(Ui.round(X, at, W, row, 18.0F));
         g.setColor(s.color());
         g.fill(Ui.round(X + 14.0F, at + 14.0F, 52.0F, 52.0F, 15.0F));
         Lang.names(() -> Ui.center(g, Ui.smaller(g, os.fonts.semibold(22.0F), s.badge(), 44.0F), Color.WHITE, s.badge(), X + 40.0F, at + 47.0F));
         List<Object> all = tools(s);
         all.addAll(0, units(s));
         StringBuilder in = new StringBuilder();
         for (Object o : all) {
            in.append(in.isEmpty() ? "" : ", ").append(Lang.t(name(o)));
         }

         float room = W - 150.0F;
         String title = Lang.t(s.name());
         Font f = Ui.smaller(g, os.fonts.semibold(21.0F), title, room);
         Font small = os.fonts.regular(16.0F);
         Ui.text(g, f, Ui.LABEL, Ui.fit(g, f, title, room), X + 82.0F, at + 35.0F);
         Lang.names(() -> Ui.text(g, small, Ui.SECONDARY, Ui.fit(g, small, in.toString(), room), X + 82.0F, at + 60.0F));
         Lang.names(() -> Ui.right(g, os.fonts.regular(18.0F), Ui.SECONDARY, String.valueOf(all.size()), X + W - 38.0F, at + 47.0F));
         Icons.CHEVRON_RIGHT.draw(g, X + W - 22.0F, at + row * 0.5F, 16.0F, Ui.TERTIARY);
         this.hits.add(X, at, W, row, () -> this.open(s));
      }

      return y + 10.0F;
   }

   private void subject(Graphics2D g, PhoneOS os) {
      float y = TOP + 4.0F - this.scroll;
      List<Object> units = units(this.subject);
      List<Object> tools = tools(this.subject);
      y = this.tiles(g, os, "Units", units, y);
      y = this.tiles(g, os, "Calculate", tools, y);
      this.limit(y + this.scroll);
      this.head(g, os, this.subject.name(), 122.0F);
   }

   /** What can be chosen for a field. */
   private void picks(Graphics2D g, PhoneOS os) {
      List<String> all = this.tool.fields().get(this.picking).picks();
      TextEdit at = this.fields[this.picking];
      this.limit(TOP + all.size() * LINE + 20.0F);
      float y = TOP - this.scroll;
      g.setColor(Ui.CARD);
      g.fill(Ui.round(X, y, W, all.size() * LINE, 18.0F));
      for (int i = 0; i < all.size(); i++) {
         String s = all.get(i);
         float line = y + i * LINE;
         if (line > PhoneOS.H || line < 60.0F) {
            continue;
         }

         boolean chosen = s.equals(at.text());
         Ui.text(g, os.fonts.regular(20.0F), chosen ? ACCENT : Ui.LABEL, s, X + 18.0F, line + 38.0F);
         if (chosen) {
            Icons.CHECK.draw(g, X + W - 30.0F, line + LINE * 0.5F, 22.0F, ACCENT);
         }

         if (i + 1 < all.size()) {
            g.setColor(Ui.SEPARATOR);
            g.fill(new Rectangle2D.Float(X + 18.0F, line + LINE - 1.0F, W - 18.0F, 1.0F));
         }

         this.hits.add(X, line, W, LINE, () -> {
            at.set(s);
            this.home();
         });
      }

      this.head(g, os, this.tool.fields().get(this.picking).name(), 122.0F);
   }

   private float found(Graphics2D g, PhoneOS os, String asked, float y) {
      Units.Asked a = Units.read(asked);
      if (a != null) {
         String typed = Shown.plain(a.value());
         g.setColor(Ui.CARD);
         g.fill(Ui.round(X, y, W, 150.0F, 20.0F));
         if (a.to() != null) {
            String answer = Shown.number(Units.convert(a.value(), a.from(), a.to()));
            Ui.text(g, os.fonts.regular(20.0F), Ui.SECONDARY, Shown.number(a.value()) + " " + a.from().sign + " =", X + 20.0F, y + 38.0F);
            String all = answer + " " + a.to().sign;
            Ui.text(g, Ui.smaller(g, os.fonts.semibold(44.0F), all, W - 40.0F), Ui.LABEL, all, X + 20.0F, y + 90.0F);
            Ui.text(g, os.fonts.regular(18.0F), ACCENT, "Click for all units", X + 20.0F, y + 128.0F);
            this.hits.hold(X, y, W, 150.0F, () -> new Menu().add("Copy", Icons.COPY, () -> this.copy(os, answer)));
         } else {
            Ui.text(g, os.fonts.regular(20.0F), Ui.SECONDARY, a.kind().name(), X + 20.0F, y + 38.0F);
            String all = Shown.number(a.value()) + " " + a.from().sign;
            Ui.text(g, Ui.smaller(g, os.fonts.semibold(44.0F), all, W - 40.0F), Ui.LABEL, all, X + 20.0F, y + 90.0F);
            Ui.text(g, os.fonts.regular(18.0F), ACCENT, "Click for all units", X + 20.0F, y + 128.0F);
         }

         this.hits.add(X, y, W, 150.0F, () -> this.open(a.kind(), a.from(), a.to(), typed));
         y += 174.0F;
      }

      List<Object> all = new ArrayList<>();
      for (Tools.Tool t : Tools.ALL) {
         String words = Lang.search(t.name()) + " " + Lang.search(t.about());
         if (java.util.Arrays.stream(asked.toLowerCase(Locale.ROOT).split("\\s+")).allMatch(words::contains)) {
            all.add(t);
         }
      }

      for (Units.Kind k : Units.ALL) {
         if (k.matches(asked)) {
            all.add(k);
         }
      }

      if (all.isEmpty() && a == null) {
         Ui.center(g, os.fonts.semibold(22.0F), Ui.SECONDARY, "Nothing Found", PhoneOS.W * 0.5F, 420.0F);
         Ui.center(g, os.fonts.regular(19.0F), Ui.SECONDARY, "Try 70 kg to lb, or 1500 W", PhoneOS.W * 0.5F, 456.0F);
      }

      return this.tiles(g, os, "Found", all, y);
   }

   /** Two in a row. */
   private float tiles(Graphics2D g, PhoneOS os, String title, List<Object> all, float y) {
      if (all.isEmpty()) {
         return y;
      }

      Ui.text(g, os.fonts.semibold(17.0F), Ui.SECONDARY, title, X + 6.0F, y + 18.0F);
      y += 30.0F;
      float w = (W - 12.0F) * 0.5F;
      for (int i = 0; i < all.size(); i++) {
         float x = X + i % 2 * (w + 12.0F);
         float at = y + i / 2 * (TILE + 12.0F);
         if (at > PhoneOS.H || at < 100.0F) {
            continue;
         }

         Object o = all.get(i);
         String name = name(o);
         g.setColor(Ui.CARD);
         g.fill(Ui.round(x, at, w, TILE, 18.0F));
         String shown = Lang.t(name);
         Font f = Ui.smaller(g, os.fonts.semibold(20.0F), shown, w - 32.0F);
         Ui.text(g, f, Ui.LABEL, Ui.fit(g, f, shown, w - 32.0F), x + 16.0F, at + 32.0F);
         Font s = os.fonts.regular(16.0F);
         if (o instanceof Units.Kind k) {
            StringBuilder signs = new StringBuilder();
            for (int n = 0; n < Math.min(4, k.units().size()); n++) {
               signs.append(n > 0 ? "  " : "").append(k.units().get(n).sign);
            }

            Lang.names(() -> Ui.text(g, s, ACCENT, Ui.fit(g, s, signs.toString(), w - 32.0F), x + 16.0F, at + 57.0F));
            this.hits.add(x, at, w, TILE, () -> this.open(k, null, null, "1"));
         } else {
            Ui.text(g, s, Ui.SECONDARY, Ui.fit(g, s, Lang.t(((Tools.Tool)o).about()), w - 32.0F), x + 16.0F, at + 57.0F);
            this.hits.add(x, at, w, TILE, () -> this.open((Tools.Tool)o));
         }
      }

      return y + (all.size() + 1) / 2 * (TILE + 12.0F) + 14.0F;
   }

   private void units(Graphics2D g, PhoneOS os) {
      double v = number(this.value.text());
      List<Units.Unit> all = new ArrayList<>(this.kind.units());
      if (this.to != null) {
         all.remove(this.to);
         all.add(0, this.to);
      }

      float top = 262.0F;
      this.limit(top + all.size() * LINE + 20.0F);
      float y = top - this.scroll;
      g.setColor(Ui.CARD);
      g.fill(Ui.round(X, y, W, all.size() * LINE, 18.0F));
      for (int i = 0; i < all.size(); i++) {
         Units.Unit u = all.get(i);
         double is = Units.convert(v, this.from, u);
         this.line(g, os, y + i * LINE, u.label(), u.sign, Double.isFinite(is) ? Shown.number(is) : "–", u == this.from, i + 1 < all.size(), () -> {
            this.from = u;
            this.to = null;
            this.saved().from.put(this.kind.name(), u.sign);
            this.save();
            this.writing = true;
            this.scroll = 0.0F;
            this.set(this.value, Double.isFinite(is) ? Shown.plain(is).replace("^(−", "^−").replace(")", "") : "1");
         });
      }

      this.head(g, os, this.kind.name(), 250.0F);
      g.setColor(Ui.CARD);
      g.fill(Ui.round(X, TOP, W, 108.0F, 20.0F));
      Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, Ui.fit(g, os.fonts.regular(17.0F), this.from.label(), W - 40.0F), X + 20.0F, TOP + 32.0F);
      Font big = os.fonts.semibold(36.0F);
      Font sign = Ui.smaller(g, os.fonts.semibold(28.0F), this.from.sign, 150.0F);
      float room = Ui.width(g, sign, this.from.sign);
      this.value.line(g, big, Double.isNaN(v) && !this.value.text().isBlank() ? Ui.RED : Ui.LABEL, ACCENT, "0", X + 20.0F, TOP + 82.0F, W - 56.0F - room, this.writing);
      Lang.names(() -> Ui.right(g, sign, ACCENT, this.from.sign, X + W - 20.0F, TOP + 80.0F));
      this.hits.add(X, TOP, W, 108.0F, () -> this.writing = true);
   }

   private void line(Graphics2D g, PhoneOS os, float y, String name, String sign, String value, boolean chosen, boolean more, Runnable action) {
      if (y > PhoneOS.H || y < 60.0F) {
         return;
      }

      // The number may need the whole line, then it is the name that gets short.
      Font f = os.fonts.semibold(21.0F);
      Font s = os.fonts.regular(17.0F);
      float signs = sign.isEmpty() ? 0.0F : Ui.width(g, s, sign) + 7.0F;
      Font v = Ui.smaller(g, f, value, W - 130.0F - signs);
      String shown = Ui.fit(g, v, value, W - 130.0F - signs);
      float used = Ui.width(g, v, shown) + signs;
      Font n = Ui.smaller(g, os.fonts.regular(19.0F), Lang.t(name), W - 52.0F - used);
      if (value.matches("#[0-9A-F]{6}")) {
         g.setColor(Color.decode(value));
         g.fill(Ui.round(X + W - 72.0F - used, y + 12.0F, 40.0F, 38.0F, 10.0F));
      }

      Ui.text(g, n, chosen ? ACCENT : Ui.LABEL, Ui.fit(g, n, Lang.t(name), W - 52.0F - used), X + 18.0F, y + 38.0F);
      Lang.names(() -> {
         Ui.right(g, s, Ui.SECONDARY, sign, X + W - 18.0F, y + 38.0F);
         Ui.right(g, v, chosen ? ACCENT : Ui.LABEL, shown, X + W - 18.0F - signs, y + 38.0F);
      });
      if (more) {
         g.setColor(Ui.SEPARATOR);
         g.fill(new Rectangle2D.Float(X + 18.0F, y + LINE - 1.0F, W - 18.0F, 1.0F));
      }

      if (action != null) {
         this.hits.add(X, y, W, LINE, action);
      }

      this.hits.hold(X, y, W, LINE, () -> new Menu().add("Copy", Icons.COPY, () -> this.copy(os, value)));
   }

   private void sums(Graphics2D g, PhoneOS os) {
      float y = TOP + 6.0F - this.scroll;
      List<String> ways = this.tool.ways();
      if (!ways.isEmpty()) {
         g.setColor(Ui.TRACK);
         g.fill(Ui.round(X, y, W, 46.0F, 14.0F));
         float w = W / ways.size();
         for (int i = 0; i < ways.size(); i++) {
            int n = i;
            if (i == this.way) {
               g.setColor(Ui.CHOSEN);
               g.fill(Ui.round(X + i * w + 3.0F, y + 3.0F, w - 6.0F, 40.0F, 12.0F));
            }

            String name = Lang.t(ways.get(i));
            Ui.center(g, Ui.smaller(g, os.fonts.semibold(18.0F), name, w - 16.0F), Ui.LABEL, name, X + (i + 0.5F) * w, y + 30.0F);
            this.hits.add(X + i * w, y, w, 46.0F, () -> {
               if (this.tool.years() && n != this.way) {
                  // The same year, counted the other way.
                  for (int k = 0; k < this.fields.length; k++) {
                     double year = number(this.fields[k].text());
                     if (this.tool.fields().get(k).first().equals("@year") && !Double.isNaN(year)) {
                        this.fields[k].set(Shown.plain(year + (n == 1 ? 543.0 : -543.0)));
                     }
                  }
               }

               this.way = n;
               if (!this.hasField(this.field)) {
                  this.choose(0);
               }
            });
         }

         y += 62.0F;
      }

      double[] v = new double[this.fields.length];
      String[] written = new String[v.length];
      List<Integer> show = new ArrayList<>();
      for (int i = 0; i < v.length; i++) {
         written[i] = this.fields[i].text();
         v[i] = this.tool.fields().get(i).words() || this.tool.fields().get(i).picks() != null ? Double.NaN : number(written[i]);
         if (this.hasField(i)) {
            show.add(i);
         }
      }

      List<Tools.Line> all = this.tool.sum().apply(new Tools.In(written, v, this.way));
      g.setColor(Ui.CARD);
      g.fill(Ui.round(X, y, W, show.size() * LINE, 18.0F));
      for (int n = 0; n < show.size(); n++) {
         int i = show.get(n);
         float at = y + n * LINE;
         Tools.Field f = this.tool.fields().get(i);
         boolean on = this.writing && i == this.field;
         if (on) {
            g.setColor(Ui.alpha(ACCENT, 26));
            g.fill(Ui.round(X + 4.0F, at + 4.0F, W - 8.0F, LINE - 8.0F, 14.0F));
         }

         String name = Lang.t(f.name());
         Font label = Ui.smaller(g, os.fonts.regular(19.0F), name, 180.0F);
         Ui.text(g, label, Ui.LABEL, Ui.fit(g, label, name, 180.0F), X + 18.0F, at + 38.0F);
         if (f.picks() != null) {
            String chosen = Lang.t(f.picks().get(Math.max(0, f.picks().indexOf(written[i]))));
            Font c = Ui.smaller(g, os.fonts.semibold(21.0F), chosen, W - 262.0F);
            Ui.text(g, c, Ui.LABEL, Ui.fit(g, c, chosen, W - 262.0F), X + 214.0F, at + 39.0F);
            Icons.CHEVRON_RIGHT.draw(g, X + W - 24.0F, at + LINE * 0.5F, 16.0F, Ui.TERTIARY);
         } else {
            boolean wrong = !written[i].isBlank() && (f.words() ? all == null : Double.isNaN(v[i]));
            this.fields[i].line(g, os.fonts.semibold(22.0F), wrong ? Ui.RED : Ui.LABEL, ACCENT, this.tool.most() > 0 ? "" : "0", X + 214.0F, at + 39.0F, W - 290.0F, on);
         }

         Lang.names(() -> Ui.right(g, os.fonts.regular(17.0F), Ui.SECONDARY, f.sign(), X + W - 18.0F, at + 38.0F));
         if (n + 1 < show.size()) {
            g.setColor(Ui.SEPARATOR);
            g.fill(new Rectangle2D.Float(X + 18.0F, at + LINE - 1.0F, W - 18.0F, 1.0F));
         }

         this.hits.add(X, at, W, LINE, () -> this.choose(i));
      }

      y += show.size() * LINE + 12.0F;
      if (this.tool.note() != null) {
         Font small = os.fonts.regular(16.0F);
         for (String part : Ui.lines(g, small, Lang.t(this.tool.note()), W - 12.0F)) {
            Ui.text(g, small, Ui.SECONDARY, part, X + 6.0F, y + 14.0F);
            y += 22.0F;
         }

         y += 4.0F;
      }

      y += 8.0F;
      if (all == null) {
         Ui.center(g, os.fonts.regular(20.0F), Ui.SECONDARY, "These numbers give no answer.", PhoneOS.W * 0.5F, y + 50.0F);
         y += 80.0F;
      } else {
         g.setColor(Ui.CARD);
         g.fill(Ui.round(X, y, W, all.size() * LINE, 18.0F));
         for (int i = 0; i < all.size(); i++) {
            Tools.Line l = all.get(i);
            this.line(g, os, y + i * LINE, l.name(), l.sign(), l.value(), false, i + 1 < all.size(), null);
         }

         y += all.size() * LINE;
      }

      this.limit(y + this.scroll + 20.0F);
      this.head(g, os, this.tool.name(), 122.0F);
   }

   // ------------------------------------------------------------ input

   @Override
   public Menu menu(float x, float y, PhoneOS os) {
      return this.hits.menu(x, y);
   }

   @Override
   public boolean press(float x, float y, PhoneOS os) {
      boolean was = this.writing;
      if (this.onMain()) {
         this.writing = false;
      }

      this.hits.press(x, y);
      TextEdit t = this.edit();
      boolean search = this.onMain() && y > 142.0F && y < 192.0F;
      if (was && this.writing && (search || this.kind != null && y > TOP && y < TOP + 108.0F)) {
         t.pressLine(x);
      }

      this.hits.bump();
      return true;
   }

   @Override
   public void scroll(float x, float y, double amount, PhoneOS os) {
      this.scroll = Math.max(0.0F, Math.min(this.scrollMax, this.scroll - (float)amount * LINE));
      this.hits.bump();
   }

   @Override
   public boolean typed(String text, PhoneOS os) {
      if (this.kind == null && this.tool == null) {
         // Whoever just starts to type is looking for something.
         if (this.subject != null) {
            this.home();
         }

         this.writing = true;
      } else if (!this.writing) {
         return false;
      }

      this.edit().insert(text);
      this.changed();
      return true;
   }

   @Override
   public boolean pasted(String text, PhoneOS os) {
      String s = text.replaceAll("\\R", " ").strip();
      Units.Asked a = this.tool == null ? Units.read(s) : null;
      if (a != null && this.kind != null) {
         this.open(a.kind(), a.from(), a.to(), Shown.plain(a.value()));
         return true;
      }

      return this.typed(s, os);
   }

   @Override
   public boolean key(int key, PhoneOS os) {
      if (!this.writing) {
         return false;
      } else if (this.tool != null && (Keys.enter(key) || key == Keys.DOWN || key == Keys.UP)) {
         int n = this.field;
         do {
            n = Math.floorMod(n + (key == Keys.UP ? -1 : 1), this.fields.length);
         } while (!this.hasField(n) || this.tool.fields().get(n).picks() != null);
         this.choose(n);
         return true;
      } else if (Keys.enter(key)) {
         Units.Asked a = this.kind == null ? Units.read(this.search.text()) : null;
         if (a != null) {
            this.open(a.kind(), a.from(), a.to(), Shown.plain(a.value()));
         }

         return true;
      }

      String before = this.edit().text();
      if (!this.edit().key(key)) {
         return false;
      }

      if (!before.equals(this.edit().text())) {
         this.changed();
      }

      this.hits.bump();
      return true;
   }

   @Override
   public boolean back(PhoneOS os) {
      if (this.kind != null || this.tool != null || this.subject != null) {
         this.home();
      } else if (this.writing || !this.search.text().isEmpty()) {
         this.writing = false;
         this.search.set("");
         this.changed();
      } else {
         return false;
      }

      return true;
   }

   @Override
   public void closed() {
      this.writing = false;
   }

   @Override
   public void opened(PhoneOS os) {
      this.writing = this.kind != null || this.tool != null && this.picking < 0;
   }

   @Override
   public boolean wantsText() {
      return this.writing;
   }

   @Override
   public int stateHash() {
      int h = this.hits.revision() * 31 + this.edit().hashCode();
      return this.writing ? h * 31 + (int)(System.currentTimeMillis() / 530L) : h;
   }
}
