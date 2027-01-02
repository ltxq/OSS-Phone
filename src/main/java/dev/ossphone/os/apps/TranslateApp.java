package dev.ossphone.os.apps;

import dev.ossphone.os.Lang;
import com.google.gson.Gson;
import dev.ossphone.SafeFile;
import dev.ossphone.os.Device;
import dev.ossphone.os.Hits;
import dev.ossphone.os.Icons;
import dev.ossphone.os.Keys;
import dev.ossphone.os.Menu;
import dev.ossphone.os.PhoneApp;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.TextArea;
import dev.ossphone.os.Ui;
import dev.ossphone.translate.ChromeTranslator;
import dev.ossphone.translate.Language;
import dev.ossphone.translate.Translator;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** Write in one language, read it in another. */
public final class TranslateApp implements PhoneApp {
   private static final Color ACCENT = new Color(13, 142, 160);
   private static final Color LEFT = new Color(20, 170, 160);
   private static final Color RIGHT = new Color(16, 104, 176);
   private static final Gson GSON = new Gson();
   private static final int LONGEST = 1000;
   private static final int KEPT = 50;
   /** After the last letter, before it is translated. */
   private static final long PAUSE = 350_000_000L;
   private static final int MEGABYTES = 80;
   private static final float X = 21.0F;
   private static final float W = PhoneOS.W - 2.0F * X;
   private static final float BAR = 160.0F;
   private static final float TOP = 236.0F;
   private static final float MIDDLE = 604.0F;
   private static final float END = 1040.0F;
   private static final float LIST = 160.0F;

   private enum Page {
      MAIN, FROM, TO, PAST
   }

   private static final class Entry {
      String from;
      String to;
      String text;
      String result;

      boolean same(Entry e) {
         return this.text.equals(e.text) && this.from.equals(e.from) && this.to.equals(e.to);
      }
   }

   private static final class Saved {
      String from;
      String to;
      List<Entry> past = new ArrayList<>();
   }

   private final Supplier<Translator> translator;
   private final Hits hits = new Hits();
   private final TextArea area = new TextArea(LONGEST);
   private Saved saved;
   private Language from;
   private Language to;
   private Page page = Page.MAIN;
   private boolean writing;
   private boolean selecting;
   private boolean open;
   /** The text changed, and is asked for at this time; 0: it is asked already. */
   private long due;
   /** The last translation, shown dimmed until the next one is there. */
   private String shown = "";
   private float scroll;
   private float resultScroll;
   private float scrollMax;
   private long copied;

   public TranslateApp() {
      this(ChromeTranslator::get);
   }

   TranslateApp(Supplier<Translator> translator) {
      this.translator = translator;
   }

   private static Path file() {
      return Device.get().dataDir().resolve("translate.json");
   }

   private void load() {
      if (this.saved != null) {
         return;
      }

      Saved s = SafeFile.read(file(), t -> GSON.fromJson(t, Saved.class));
      this.saved = s == null ? new Saved() : s;
      if (this.saved.past == null) {
         this.saved.past = new ArrayList<>();
      }

      this.saved.past.removeIf(e -> e == null || e.text == null || e.result == null || Language.of(e.from) == null || Language.of(e.to) == null);
      this.from = Language.of(this.saved.from);
      this.to = Language.of(this.saved.to);
      if (this.from == null || this.to == null || this.from == this.to) {
         Language own = Language.ofComputer();
         this.from = own;
         this.to = own == Language.ENGLISH ? Language.SPANISH : Language.ENGLISH;
      }
   }

   private void save() {
      this.saved.from = this.from.code;
      this.saved.to = this.to.code;
      try {
         SafeFile.write(file(), GSON.toJson(this.saved));
      } catch (IOException e) {
         // Kept until the game ends.
      }
   }

   // ------------------------------------------------------------ translating

   private String text() {
      return this.area.edit.text().strip();
   }

   private Translator.State state() {
      Translator.State s = this.translator.get().state();
      return s.about(this.from, this.to, this.text()) ? s : Translator.State.IDLE;
   }

   /** What still has to be loaded for these two languages. */
   private List<Language> missing() {
      List<Language> out = new ArrayList<>();
      for (Language l : List.of(this.from, this.to)) {
         if (!this.translator.get().has(l)) {
            out.add(l);
         }
      }

      return out;
   }

   private void changed() {
      this.due = System.nanoTime() + PAUSE;
      if (this.text().isEmpty()) {
         this.shown = "";
      }

      this.resultScroll = 0.0F;
      this.hits.bump();
   }

   private void ask(boolean load) {
      this.due = 0L;
      String text = this.text();
      if (text.isEmpty()) {
         return;
      }

      if (!this.from.fits(text) && this.to.fits(text)) {
         // Written in the other one of the two.
         Language l = this.from;
         this.from = this.to;
         this.to = l;
         this.shown = "";
         this.save();
      }

      if (load || this.missing().isEmpty()) {
         this.translator.get().ask(this.from, this.to, text);
      }

      this.hits.bump();
   }

   /** Puts what is translated on the list, before it goes away. */
   private void remember() {
      Translator.State s = this.state();
      if (s.stage() != Translator.Stage.DONE) {
         return;
      }

      Entry e = new Entry();
      e.from = this.from.code;
      e.to = this.to.code;
      e.text = this.text();
      e.result = s.result();
      this.saved.past.removeIf(e::same);
      this.saved.past.add(0, e);
      while (this.saved.past.size() > KEPT) {
         this.saved.past.remove(this.saved.past.size() - 1);
      }

      this.save();
   }

   private void choose(Language from, Language to) {
      this.remember();
      this.from = from;
      this.to = to;
      this.shown = "";
      this.changed();
      this.due = System.nanoTime();
      this.save();
   }

   private void swap() {
      Translator.State s = this.state();
      String result = s.stage() == Translator.Stage.DONE ? s.result() : null;
      this.choose(this.to, this.from);
      if (result != null) {
         this.area.set(result);
      }
   }

   private void clear() {
      this.remember();
      this.area.set("");
      this.changed();
      this.writing = true;
   }

   private void copy(String text) {
      Device.get().copy(text);
      this.copied = System.currentTimeMillis();
      this.hits.bump();
   }

   @Override
   public void background(PhoneOS os) {
      if (this.open && this.due != 0L && System.nanoTime() >= this.due) {
         this.ask(false);
      }

      if (this.open || this.saved != null) {
         this.translator.get().tick();
      }
   }

   // ------------------------------------------------------------ the pages

   @Override
   public void render(Graphics2D g, float mx, float my, PhoneOS os) {
      this.load();
      this.hits.clear();
      g.setColor(Ui.GROUPED_BG);
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      switch (this.page) {
         case MAIN -> this.main(g, os);
         case PAST -> this.past(g, os);
         default -> this.languages(g, os);
      }
   }

   private void main(Graphics2D g, PhoneOS os) {
      Ui.text(g, os.fonts.bold(40.0F), Ui.LABEL, "Translate", X, 134.0F);
      if (!this.saved.past.isEmpty()) {
         g.setColor(Ui.FILL);
         g.fill(new Ellipse2D.Float(PhoneOS.W - X - 48.0F, 94.0F, 48.0F, 48.0F));
         Icons.CLOCK_SMALL.draw(g, PhoneOS.W - X - 24.0F, 118.0F, 26.0F, ACCENT);
         this.hits.add(PhoneOS.W - X - 58.0F, 84.0F, 68.0F, 66.0F, () -> this.show(Page.PAST));
      }

      this.bar(g, os);
      this.source(g, os);
      this.target(g, os);
   }

   /** From, to, and the button that swaps them. */
   private void bar(Graphics2D g, PhoneOS os) {
      float half = (W - 64.0F) * 0.5F;
      this.pill(g, os, this.from, X, half, Page.FROM);
      this.pill(g, os, this.to, X + half + 64.0F, half, Page.TO);
      float cx = PhoneOS.W * 0.5F;
      float cy = BAR + 28.0F;
      g.setPaint(new GradientPaint(cx - 24.0F, cy, LEFT, cx + 24.0F, cy, RIGHT));
      g.fill(new Ellipse2D.Float(cx - 24.0F, cy - 24.0F, 48.0F, 48.0F));
      g.setColor(Color.WHITE);
      g.setStroke(new BasicStroke(2.8F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      for (int way : new int[]{-1, 1}) {
         float y = cy + way * 5.5F;
         Path2D.Float p = new Path2D.Float();
         p.moveTo(cx + way * 10.0F, y);
         p.lineTo(cx - way * 10.0F, y);
         // Each has half of its point, on the outer side.
         p.moveTo(cx - way * 4.0F, y + way * 6.0F);
         p.lineTo(cx - way * 10.0F, y);
         g.draw(p);
      }

      this.hits.add(cx - 32.0F, BAR - 4.0F, 64.0F, 64.0F, this::swap);
   }

   private void pill(Graphics2D g, PhoneOS os, Language l, float x, float w, Page page) {
      g.setColor(Ui.CARD);
      g.fill(Ui.round(x, BAR, w, 56.0F, 28.0F));
      Font f = os.fonts.semibold(20.0F);
      Ui.center(g, f, Ui.LABEL, Ui.fit(g, f, l.label, w - 28.0F), x + w * 0.5F, BAR + 35.0F);
      this.hits.add(x, BAR, w, 56.0F, () -> this.show(page));
   }

   private void source(Graphics2D g, PhoneOS os) {
      float h = MIDDLE - TOP - 14.0F;
      g.setColor(Ui.CARD);
      g.fill(Ui.round(X, TOP, W, h, 26.0F));
      if (this.writing) {
         g.setColor(Ui.alpha(ACCENT, 150));
         g.setStroke(new BasicStroke(2.5F));
         g.draw(Ui.round(X + 1.0F, TOP + 1.0F, W - 2.0F, h - 2.0F, 25.0F));
      }

      Ui.text(g, os.fonts.semibold(16.0F), ACCENT, this.from.own, X + 22.0F, TOP + 36.0F);
      String text = this.area.edit.text();
      float size = size(text);
      this.area.draw(g, os.fonts.thai(size), Ui.LABEL, ACCENT, X + 22.0F, TOP + 54.0F, W - 44.0F, h - 118.0F, size * 1.42F, this.writing);
      this.hits.add(X, TOP, W, h, () -> this.writing = true);
      this.hits.hold(X, TOP, W, h, this::textMenu);
      if (text.isEmpty()) {
         if (!this.writing) {
            Ui.text(g, os.fonts.regular(28.0F), Ui.TERTIARY, "Click to write", X + 22.0F, TOP + 84.0F);
         }

         this.button(g, os, "Paste", Icons.COPY, X + 16.0F, TOP + h - 56.0F, Ui.FILL, ACCENT, () -> Device.get().paste(t -> {
            if (t != null && !t.isBlank()) {
               this.pasted(t, os);
            }
         }));
      } else {
         Ui.text(g, os.fonts.regular(15.0F), text.length() >= LONGEST ? Ui.RED : Ui.SECONDARY, text.length() + " / " + LONGEST, X + 22.0F, TOP + h - 24.0F);
         NotesApp.cross(g, X + W - 30.0F, TOP + 30.0F);
         this.hits.add(X + W - 60.0F, TOP, 60.0F, 58.0F, this::clear);
      }
   }

   private static float size(String text) {
      return text.length() <= 70 ? 30.0F : text.length() <= 180 ? 25.0F : 21.0F;
   }

   private void target(Graphics2D g, PhoneOS os) {
      float h = END - MIDDLE;
      Shape card = Ui.round(X, MIDDLE, W, h, 26.0F);
      g.setPaint(new GradientPaint(X, MIDDLE, LEFT, X + W, END, RIGHT));
      g.fill(card);
      Color dim = new Color(255, 255, 255, 170);
      Ui.text(g, os.fonts.semibold(16.0F), new Color(255, 255, 255, 215), this.to.own, X + 22.0F, MIDDLE + 36.0F);
      Translator.State s = this.state();
      boolean empty = this.text().isEmpty();
      List<Language> missing = this.missing();
      if (s.stage() == Translator.Stage.DONE) {
         this.shown = s.result();
      }

      if (s.stage() == Translator.Stage.FAILED) {
         this.message(g, os, title(s.trouble()), about(s.trouble()));
         this.button(g, os, "Try Again", null, X + 16.0F, END - 62.0F, new Color(255, 255, 255, 235), RIGHT, () -> this.ask(true));
      } else if (!missing.isEmpty() && (s.stage() == Translator.Stage.STARTING || s.stage() == Translator.Stage.GETTING || s.stage() == Translator.Stage.WORKING)) {
         this.message(g, os, Lang.f("Getting {}", names(missing)), "This takes a moment, and only the first time.");
         float y = MIDDLE + 190.0F;
         g.setColor(new Color(255, 255, 255, 70));
         g.fill(Ui.round(X + 22.0F, y, W - 44.0F, 10.0F, 5.0F));
         float got = s.got();
         g.setColor(Color.WHITE);
         g.fill(Ui.round(X + 22.0F, y, 10.0F + (W - 54.0F) * got, 10.0F, 5.0F));
         Ui.text(g, os.fonts.semibold(16.0F), dim, got == 0.0F ? "Starting…" : Math.round(got * 100.0F) + "%", X + 22.0F, y + 38.0F);
      } else if (!missing.isEmpty()) {
         this.message(g, os, Lang.f(missing.size() == 1 ? "{} is not here yet" : "{} are not here yet", names(missing)),
            Lang.f("About {} MB from Google, only once. After that it works on your computer, and what you write stays there.", MEGABYTES * missing.size()));
         if (!empty) {
            this.button(g, os, Lang.f("Get {}", names(missing)), Icons.ARROW_DOWN, X + 16.0F, END - 62.0F, new Color(255, 255, 255, 235), RIGHT, () -> this.ask(true));
         }
      } else if (empty) {
         Ui.text(g, os.fonts.regular(28.0F), new Color(255, 255, 255, 120), "Translation", X + 22.0F, MIDDLE + 84.0F);
      } else {
         this.result(g, os, s.stage() == Translator.Stage.DONE);
      }
   }

   private void result(Graphics2D g, PhoneOS os, boolean done) {
      float h = END - MIDDLE;
      if (this.shown.isEmpty()) {
         Ui.text(g, os.fonts.regular(28.0F), new Color(255, 255, 255, 120), "Translating…", X + 22.0F, MIDDLE + 84.0F);
         return;
      }

      float size = size(this.shown);
      float step = size * 1.42F;
      Font f = os.fonts.thaiBold(size);
      List<String> lines = Ui.lines(g, f, this.shown, W - 44.0F);
      float top = MIDDLE + 54.0F;
      float room = h - 128.0F;
      this.resultScroll = Math.max(0.0F, Math.min(this.resultScroll, lines.size() * step - room));
      Shape clip = g.getClip();
      g.clip(new Rectangle2D.Float(X, top - 2.0F, W, room + 4.0F));
      Color ink = done ? Color.WHITE : new Color(255, 255, 255, 130);
      for (int i = 0; i < lines.size(); i++) {
         float y = top + i * step - this.resultScroll;
         if (y + step > top && y < top + room) {
            float base = y + step * 0.5F + size * 0.36F;
            if (this.to.leftwards()) {
               Ui.right(g, f, ink, lines.get(i), X + W - 22.0F, base);
            } else {
               Ui.text(g, f, ink, lines.get(i), X + 22.0F, base);
            }
         }
      }

      g.setClip(clip);
      if (done) {
         boolean just = System.currentTimeMillis() - this.copied < 1600L;
         String text = this.shown;
         this.button(g, os, just ? "Copied" : "Copy", just ? Icons.CHECK : Icons.COPY, X + 16.0F, END - 62.0F, new Color(255, 255, 255, 48), Color.WHITE, () -> {
            this.copy(text);
            this.remember();
         });
         this.hits.hold(X, MIDDLE, W, h - 70.0F, () -> new Menu().add("Copy", Icons.COPY, () -> this.copy(text)));
      }
   }

   private void message(Graphics2D g, PhoneOS os, String title, String about) {
      Font big = os.fonts.semibold(25.0F);
      float y = MIDDLE + 82.0F;
      for (String line : Ui.lines(g, big, title, W - 44.0F)) {
         Ui.text(g, big, Color.WHITE, line, X + 22.0F, y);
         y += 34.0F;
      }

      Font small = os.fonts.regular(18.0F);
      for (String line : Ui.lines(g, small, about, W - 44.0F)) {
         Ui.text(g, small, new Color(255, 255, 255, 215), line, X + 22.0F, y + 2.0F);
         y += 26.0F;
      }
   }

   private static String names(List<Language> all) {
      return all.size() == 1 ? all.get(0).label : all.get(0).label + " + " + all.get(all.size() - 1).label;
   }

   private static String title(Translator.Trouble why) {
      return switch (why) {
         case NO_BROWSER -> "Needs Google Chrome";
         case OLD_BROWSER -> "This browser cannot translate";
         case LANGUAGES -> "Not these two languages";
         case NOT_LOADED -> "The language did not arrive";
         case OTHER -> "That did not work";
      };
   }

   private static String about(Translator.Trouble why) {
      return switch (why) {
         case NO_BROWSER -> "The phone translates with a part of Chrome, hidden in the background. Install Chrome on this computer, then try again.";
         case OLD_BROWSER -> "It needs Google Chrome 138 or later. Update Chrome, then try again.";
         case LANGUAGES -> "Chrome cannot translate between them. Try it by way of English.";
         case NOT_LOADED -> "Check the internet, and that there is room on the disk.";
         case OTHER -> "Try again in a moment.";
      };
   }

   private void button(Graphics2D g, PhoneOS os, String label, Icons.Glyph glyph, float x, float y, Color fill, Color ink, Runnable then) {
      Font f = os.fonts.semibold(18.0F);
      float w = Ui.width(g, f, label) + (glyph == null ? 40.0F : 66.0F);
      g.setColor(fill);
      g.fill(Ui.round(x, y, w, 44.0F, 22.0F));
      if (glyph != null) {
         glyph.draw(g, x + 28.0F, y + 22.0F, 20.0F, ink);
      }

      Ui.text(g, f, ink, label, x + (glyph == null ? 20.0F : 46.0F), y + 28.5F);
      this.hits.add(x, y - 6.0F, w, 56.0F, then);
   }

   private Menu textMenu() {
      boolean some = this.area.edit.chosen();
      return new Menu().add(some, "Copy", Icons.COPY, () -> this.area.key(Keys.COPY)).add(!this.area.edit.text().isEmpty(), "Select All", Icons.LIST, () -> {
         this.writing = true;
         this.area.key(Keys.ALL);
      });
   }

   // ------------------------------------------------------------ choosing a language

   private void show(Page page) {
      this.page = page;
      this.writing = false;
      this.scroll = 0.0F;
      this.hits.bump();
   }

   private void head(Graphics2D g, PhoneOS os, String title) {
      g.setColor(Ui.GROUPED_BG);
      g.fillRect(0, 0, PhoneOS.W, (int)LIST - 14);
      Ui.back(g, os, "Back", ACCENT);
      Ui.center(g, os.fonts.semibold(22.0F), Ui.LABEL, title, PhoneOS.W * 0.5F, 102.0F);
      this.hits.add(0.0F, 66.0F, 130.0F, 58.0F, () -> this.show(Page.MAIN));
   }

   private void languages(Graphics2D g, PhoneOS os) {
      boolean first = this.page == Page.FROM;
      List<Language> here = new ArrayList<>();
      List<Language> rest = new ArrayList<>();
      for (Language l : Language.values()) {
         (this.translator.get().has(l) ? here : rest).add(l);
      }

      this.scrollMax = Math.max(0.0F, LIST + 104.0F + (here.size() + rest.size()) * Ui.ROW - 1030.0F);
      this.scroll = Math.max(0.0F, Math.min(this.scroll, this.scrollMax));
      float y = LIST - this.scroll;
      y = this.group(g, os, "On this computer", here, first, y);
      this.group(g, os, Lang.f("About {} MB each", MEGABYTES), rest, first, y + 12.0F);
      this.head(g, os, first ? "Translate From" : "Translate To");
   }

   private float group(Graphics2D g, PhoneOS os, String title, List<Language> all, boolean first, float y) {
      Ui.text(g, os.fonts.semibold(15.0F), Ui.SECONDARY, title, X + 16.0F, y + 24.0F);
      y += 38.0F;
      g.setColor(Ui.CARD);
      g.fill(Ui.round(X, y, W, all.size() * Ui.ROW, 18.0F));
      Font f = os.fonts.regular(20.0F);
      for (int i = 0; i < all.size(); i++) {
         Language l = all.get(i);
         float at = y + i * Ui.ROW;
         if (at < -Ui.ROW || at > PhoneOS.H) {
            continue;
         }

         Ui.text(g, f, Ui.LABEL, l.label, X + 20.0F, at + 36.0F);
         boolean chosen = l == (first ? this.from : this.to);
         if (l != Language.ENGLISH) {
            Font own = os.fonts.regular(18.0F);
            Ui.right(g, own, Ui.SECONDARY, l.own, X + W - (chosen ? 54.0F : 20.0F), at + 36.0F);
         }

         if (chosen) {
            Icons.CHECK.draw(g, X + W - 30.0F, at + Ui.ROW * 0.5F, 22.0F, ACCENT);
         }

         if (i + 1 < all.size()) {
            g.setColor(Ui.SEPARATOR);
            g.fill(new Rectangle2D.Float(X + 20.0F, at + Ui.ROW - 1.0F, W - 20.0F, 1.0F));
         }

         this.hits.add(X, at, W, Ui.ROW, () -> {
            this.show(Page.MAIN);
            Language other = first ? this.to : this.from;
            if (l == other) {
               this.swap();
            } else {
               this.choose(first ? l : this.from, first ? this.to : l);
            }
         });
      }

      return y + all.size() * Ui.ROW;
   }

   // ------------------------------------------------------------ what was translated before

   private void past(Graphics2D g, PhoneOS os) {
      float row = 108.0F;
      List<Entry> all = List.copyOf(this.saved.past);
      this.scrollMax = Math.max(0.0F, LIST + all.size() * (row + 12.0F) - 1030.0F);
      this.scroll = Math.max(0.0F, Math.min(this.scroll, this.scrollMax));
      Font top = os.fonts.thai(19.0F);
      Font under = os.fonts.thaiBold(19.0F);
      for (int i = 0; i < all.size(); i++) {
         Entry e = all.get(i);
         float y = LIST + i * (row + 12.0F) - this.scroll;
         if (y < -row || y > PhoneOS.H) {
            continue;
         }

         g.setColor(Ui.CARD);
         g.fill(Ui.round(X, y, W, row, 18.0F));
         Ui.text(g, os.fonts.regular(14.0F), Ui.SECONDARY, Language.of(e.from).label + "  \u2192  " + Language.of(e.to).label, X + 18.0F, y + 28.0F);
         Ui.text(g, top, Ui.LABEL, Ui.fit(g, top, e.text.replace('\n', ' '), W - 36.0F), X + 18.0F, y + 58.0F);
         Ui.text(g, under, ACCENT, Ui.fit(g, under, e.result.replace('\n', ' '), W - 36.0F), X + 18.0F, y + 89.0F);
         this.hits.add(X, y, W, row, () -> {
            this.show(Page.MAIN);
            this.choose(Language.of(e.from), Language.of(e.to));
            this.area.set(e.text);
            this.due = System.nanoTime();
         });
         this.hits.hold(X, y, W, row, () -> new Menu().add("Copy", Icons.COPY, () -> this.copy(e.result)).red("Delete", Icons.TRASH, () -> {
            this.saved.past.remove(e);
            this.save();
            this.hits.bump();
         }));
      }

      this.head(g, os, "History");
      if (all.isEmpty()) {
         Ui.center(g, os.fonts.semibold(22.0F), Ui.SECONDARY, "Nothing Here", PhoneOS.W * 0.5F, 500.0F);
      } else {
         Ui.right(g, os.fonts.regular(20.0F), Ui.RED, Lang.of("Clear", "Clear (list)"), PhoneOS.W - X, 102.0F);
         this.hits.add(PhoneOS.W - 110.0F, 66.0F, 110.0F, 58.0F, () -> {
            this.saved.past.clear();
            this.save();
            this.hits.bump();
         });
      }
   }

   // ------------------------------------------------------------ input

   @Override
   public Menu menu(float x, float y, PhoneOS os) {
      return this.hits.menu(x, y);
   }

   @Override
   public boolean press(float x, float y, PhoneOS os) {
      boolean before = this.writing;
      this.selecting = false;
      this.writing = false;
      boolean hit = this.hits.press(x, y);
      if (this.page == Page.MAIN && this.writing && y > TOP && y < MIDDLE) {
         this.area.point(x, y, false);
         this.selecting = true;
      } else if (!hit && before) {
         this.ask(false);
      }

      this.hits.bump();
      return this.selecting;
   }

   @Override
   public void drag(float x, float y, PhoneOS os) {
      if (this.selecting) {
         this.area.point(x, y, true);
         this.hits.bump();
      }
   }

   @Override
   public void scroll(float x, float y, double amount, PhoneOS os) {
      if (this.page != Page.MAIN) {
         this.scroll = Math.max(0.0F, Math.min(this.scrollMax, this.scroll - (float)amount * Ui.ROW));
      } else if (y > MIDDLE) {
         this.resultScroll -= (float)amount * 60.0F;
      } else {
         this.area.scroll(amount);
      }

      this.hits.bump();
   }

   @Override
   public boolean typed(String text, PhoneOS os) {
      if (this.page != Page.MAIN || !this.writing) {
         return false;
      }

      this.area.edit.insert(text);
      this.area.follow();
      this.changed();
      return true;
   }

   @Override
   public boolean pasted(String text, PhoneOS os) {
      if (this.page != Page.MAIN) {
         return false;
      }

      this.writing = true;
      return this.typed(text.replaceAll("\\R", "\n").replace("\t", "   ").strip(), os);
   }

   @Override
   public boolean key(int key, PhoneOS os) {
      if (this.page != Page.MAIN || !this.writing) {
         return false;
      }

      if (Keys.enter(key)) {
         this.writing = false;
         this.ask(false);
         return true;
      }

      String before = this.area.edit.text();
      if (!this.area.key(key)) {
         return false;
      }

      if (!before.equals(this.area.edit.text())) {
         this.changed();
      }

      this.hits.bump();
      return true;
   }

   @Override
   public boolean back(PhoneOS os) {
      if (this.page != Page.MAIN) {
         this.show(Page.MAIN);
      } else if (this.writing) {
         this.writing = false;
         this.hits.bump();
      } else {
         return false;
      }

      return true;
   }

   @Override
   public void opened(PhoneOS os) {
      this.load();
      this.open = true;
   }

   @Override
   public boolean quit(PhoneOS os) {
      this.translator.get().quit();
      return true;
   }

   @Override
   public void closed() {
      if (this.saved != null) {
         this.remember();
      }

      this.open = false;
      this.writing = false;
      this.page = Page.MAIN;
   }

   @Override
   public boolean wantsText() {
      return this.page == Page.MAIN && this.writing;
   }

   @Override
   public int stateHash() {
      int h = (this.hits.revision() * 31 + this.area.hashCode()) * 31 + this.translator.get().state().hashCode();
      h = h * 31 + (System.currentTimeMillis() - this.copied < 1600L ? 1 : 0);
      return this.wantsText() ? h * 31 + (int)(System.currentTimeMillis() / 530L) : h;
   }
}
