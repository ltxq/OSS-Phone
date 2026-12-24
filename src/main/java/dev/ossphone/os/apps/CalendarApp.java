package dev.ossphone.os.apps;

import dev.ossphone.os.Device;
import dev.ossphone.os.Hits;
import dev.ossphone.os.Icons;
import dev.ossphone.os.Menu;
import dev.ossphone.os.PhoneApp;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Reminders;
import dev.ossphone.os.TextEdit;
import dev.ossphone.os.Ui;
import dev.ossphone.os.Wheel;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;

/** Month view with the events of a day; those that are told beforehand are looked after by {@link Reminders}. */
public final class CalendarApp implements PhoneApp {
   private static final String[] WEEK = {"S", "M", "T", "W", "T", "F", "S"};
   private static final DateTimeFormatter LONG = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.ENGLISH);
   private final Hits hits = new Hits();
   private YearMonth month = YearMonth.now();
   private LocalDate selected = LocalDate.now();
   private static final String[] REPEAT = {"Never", "Every week", "Every month", "Every year"};
   private static final int[] BEFORE = {-1, 0, 10, 60, 1440};
   private static final String[] BEFORE_TEXT = {"Never", "When it starts", "10 minutes before", "1 hour before", "1 day before"};
   private float listTop;
   private float scrollY;
   private float pressX;
   /** The event that is written, and how it will be. */
   private Reminders.Event event;
   private boolean fresh;
   private final TextEdit title = new TextEdit("", 80);
   private boolean allDay;
   private LocalDate day;
   private int repeat;
   private int before;
   private final Wheel time = new Wheel(new String[]{"h", "min"}, new int[]{24, 60}, true);
   private boolean turning;

   private void edit(Reminders.Event e, boolean fresh) {
      this.event = e;
      this.fresh = fresh;
      this.title.set(e.title);
      this.allDay = e.at < 0 && !fresh;
      this.day = fresh ? this.selected : LocalDate.ofEpochDay(e.day);
      this.repeat = e.repeat;
      this.before = e.before;
      int at = fresh ? Math.min(23, java.time.LocalTime.now().getHour() + 1) * 60 : Math.max(0, e.at < 0 ? 540 : e.at);
      this.time.set(at / 60, at % 60);
   }

   private void delete(PhoneOS os, Reminders.Event e) {
      this.event = null;
      Reminders.events().remove(e);
      Reminders.save();
      os.undo("Event deleted", () -> {
         Reminders.events().add(e);
         Reminders.save();
      });
   }

   private static int beforeAt(int minutes) {
      for (int i = 0; i < BEFORE.length; i++) {
         if (BEFORE[i] == minutes) {
            return i;
         }
      }

      return 0;
   }

   private void editor(Graphics2D g, PhoneOS os) {
      g.setColor(Ui.GROUPED_BG);
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      Ui.text(g, os.fonts.regular(22.0F), Ui.RED, "Cancel", Ui.MARGIN, 102.0F);
      this.hits.add(0.0F, 66.0F, 130.0F, 58.0F, () -> this.event = null);
      Ui.center(g, os.fonts.semibold(21.0F), Ui.LABEL, this.fresh ? "New Event" : "Edit Event", PhoneOS.W * 0.5F, 102.0F);
      boolean can = !this.title.text().isBlank();
      Ui.right(g, os.fonts.semibold(22.0F), can ? Ui.RED : Ui.TERTIARY, this.fresh ? "Add" : "Save", PhoneOS.W - Ui.MARGIN, 102.0F);
      if (can) {
         this.hits.add(PhoneOS.W - 110.0F, 66.0F, 110.0F, 58.0F, this::keep);
      }

      Ui.card(g, 140.0F, 64.0F, Ui.CARD);
      this.title.line(g, os.fonts.thai(23.0F), Ui.LABEL, Ui.RED, "Title", Ui.INSET + 18.0F, 180.0F, PhoneOS.W - Ui.INSET * 2.0F - 36.0F, true);
      this.hits.add(0.0F, 140.0F, PhoneOS.W, 64.0F, () -> this.title.pressLine(this.pressX));
      float y = 224.0F;
      Ui.card(g, y, Ui.ROW * 2.0F, Ui.CARD);
      Ui.row(g, os, y, null, null, "Date", null, false, true, false);
      Ui.center(g, os.fonts.regular(20.0F), Ui.LABEL, Reminders.day(this.day), 338.0F, y + Ui.ROW * 0.5F + 7.0F);
      Icons.CHEVRON_LEFT.draw(g, 216.0F, y + Ui.ROW * 0.5F, 22.0F, Ui.RED);
      Icons.CHEVRON_RIGHT.draw(g, 460.0F, y + Ui.ROW * 0.5F, 22.0F, Ui.RED);
      this.hits.add(186.0F, y, 62.0F, Ui.ROW, () -> this.day = this.day.minusDays(1));
      this.hits.add(430.0F, y, 62.0F, Ui.ROW, () -> this.day = this.day.plusDays(1));
      y += Ui.ROW;
      Ui.row(g, os, y, null, null, "All day", null, false, false, false);
      Ui.toggle(g, PhoneOS.W - Ui.INSET - 84.0F, y + Ui.ROW * 0.5F - 20.0F, this.allDay);
      this.hits.add(0.0F, y, PhoneOS.W, Ui.ROW, () -> this.allDay = !this.allDay);
      y += Ui.ROW + 20.0F;
      if (!this.allDay) {
         this.time.draw(g, os, y + 150.0F, Ui.LABEL);
         y += 310.0F;
      }

      Ui.card(g, y, Ui.ROW * 2.0F, Ui.CARD);
      Ui.row(g, os, y, null, null, "Repeat", REPEAT[this.repeat], true, true, false);
      this.hits.add(0.0F, y, PhoneOS.W, Ui.ROW, () -> this.repeat = (this.repeat + 1) % REPEAT.length);
      Ui.row(g, os, y + Ui.ROW, null, null, "Notify me", BEFORE_TEXT[beforeAt(this.before)], true, false, false);
      this.hits.add(0.0F, y + Ui.ROW, PhoneOS.W, Ui.ROW, () -> this.before = BEFORE[(beforeAt(this.before) + 1) % BEFORE.length]);
      y += Ui.ROW * 2.0F + 20.0F;
      if (!this.fresh) {
         Ui.card(g, y, Ui.ROW, Ui.CARD);
         Ui.center(g, os.fonts.regular(22.0F), Ui.RED, "Delete Event", PhoneOS.W * 0.5F, y + Ui.ROW * 0.5F + 8.0F);
         this.hits.add(0.0F, y, PhoneOS.W, Ui.ROW, () -> this.delete(os, this.event));
      } else {
         Ui.center(g, os.fonts.regular(16.0F), Ui.SECONDARY, "You are notified while the game is open.", PhoneOS.W * 0.5F, y + 14.0F);
      }
   }

   private void keep() {
      Reminders.Event old = this.event;
      Reminders.Event e = new Reminders.Event();
      e.title = this.title.text().strip();
      e.day = this.day.toEpochDay();
      e.at = this.allDay ? -1 : this.time.get(0) * 60 + this.time.get(1);
      e.repeat = this.repeat;
      e.before = this.before;
      Reminders.events().remove(old);
      Reminders.events().add(e);
      Reminders.save();
      this.selected = this.day;
      this.month = YearMonth.from(this.day);
      this.event = null;
   }

   private static List<Reminders.Event> on(LocalDate d) {
      return Reminders.events().stream().filter(e -> e.on(d)).sorted(java.util.Comparator.comparingInt(e -> e.at)).toList();
   }

   @Override
   public void render(Graphics2D g, float mx, float my, PhoneOS os) {
      this.hits.clear();
      if (this.event != null) {
         this.editor(g, os);
         return;
      }

      g.setColor(Ui.PAGE);
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      LocalDate today = LocalDate.now();
      Icons.CHEVRON_LEFT.draw(g, 26.0F, 96.0F, 26.0F, Ui.RED);
      Ui.text(g, os.fonts.regular(22.0F), Ui.RED, String.valueOf(this.month.getYear()), 42.0F, 104.0F);
      Icons.CHEVRON_RIGHT.draw(g, PhoneOS.W - 30.0F, 96.0F, 26.0F, Ui.RED);
      this.hits.add(0.0F, 66.0F, 160.0F, 58.0F, () -> this.month = this.month.minusMonths(1));
      this.hits.add(PhoneOS.W - 120.0F, 66.0F, 120.0F, 58.0F, () -> this.month = this.month.plusMonths(1));
      Ui.text(g, os.fonts.bold(40.0F), Ui.LABEL, this.month.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH), Ui.MARGIN, 170.0F);
      float cell = (PhoneOS.W - 16.0F) / 7.0F;

      for (int i = 0; i < 7; i++) {
         Ui.center(g, os.fonts.regular(15.0F), Ui.SECONDARY, WEEK[i], 8.0F + cell * (i + 0.5F), 212.0F);
      }

      g.setColor(Ui.SEPARATOR);
      g.fillRect(0, 226, PhoneOS.W, 1);
      int offset = this.month.atDay(1).getDayOfWeek().getValue() % 7;
      int days = this.month.lengthOfMonth();
      float rowH = 76.0F;

      for (int d = 1; d <= days; d++) {
         int slot = offset + d - 1;
         float cx = 8.0F + cell * (slot % 7 + 0.5F);
         float cy = 270.0F + slot / 7 * rowH;
         LocalDate date = this.month.atDay(d);
         boolean isToday = date.equals(today);
         boolean isSelected = date.equals(this.selected);
         Color text = slot % 7 == 0 || slot % 7 == 6 ? Ui.SECONDARY : Ui.LABEL;
         if (isSelected) {
            g.setColor(isToday ? Ui.RED : Ui.LABEL);
            g.fill(new Ellipse2D.Float(cx - 24.0F, cy - 24.0F, 48.0F, 48.0F));
            text = isToday ? Color.WHITE : Ui.PAGE;
         } else if (isToday) {
            text = Ui.RED;
         }

         Ui.center(g, isToday || isSelected ? os.fonts.semibold(24.0F) : os.fonts.regular(24.0F), text, String.valueOf(d), cx, cy + 9.0F);
         if (Reminders.events().stream().anyMatch(e -> e.on(date))) {
            g.setColor(Ui.RED);
            g.fill(new Ellipse2D.Float(cx - 3.5F, cy + 27.0F, 7.0F, 7.0F));
         }

         this.hits.add(cx - cell * 0.5F, cy - rowH * 0.5F, cell, rowH, () -> {
            this.selected = date;
            this.scrollY = 0.0F;
         });
      }

      float y = 270.0F + ((offset + days + 6) / 7) * rowH - 20.0F;
      g.setColor(Ui.SEPARATOR);
      g.fillRect(0, (int)y, PhoneOS.W, 1);
      Ui.text(g, os.fonts.semibold(20.0F), Ui.LABEL, this.selected.format(LONG), Ui.MARGIN, y + 44.0F);
      this.listTop = y;
      List<Reminders.Event> events = on(this.selected);
      boolean game = this.selected.equals(today);
      float rowsTop = y + 60.0F;
      float rows = (events.size() + (game ? 1 : 0)) * 62.0F;
      this.scrollY = Math.max(0.0F, Math.min(this.scrollY, rowsTop + rows - 976.0F));
      java.awt.Shape clip = g.getClip();
      g.clip(new java.awt.geom.Rectangle2D.Float(0.0F, rowsTop - 2.0F, PhoneOS.W, 980.0F - rowsTop));
      float ry = rowsTop - this.scrollY;
      Font tf = os.fonts.thaiBold(20.0F);
      for (Reminders.Event e : events) {
         g.setColor(Ui.RED);
         g.fill(Ui.round(Ui.MARGIN, ry + 6.0F, 5.0F, 46.0F, 2.5F));
         Ui.text(g, tf, Ui.LABEL, Ui.fit(g, tf, e.title, PhoneOS.W - 70.0F), Ui.MARGIN + 18.0F, ry + 26.0F);
         Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, e.time() + (e.repeat > 0 ? "  \u00b7  " + REPEAT[e.repeat] : ""), Ui.MARGIN + 18.0F, ry + 49.0F);
         float hy = Math.max(ry, rowsTop);
         if (Math.min(ry + 62.0F, 978.0F) > hy) {
            float hh = Math.min(ry + 62.0F, 978.0F) - hy;
            this.hits.add(0.0F, hy, PhoneOS.W, hh, () -> this.edit(e, false));
            this.hits.hold(0.0F, hy, PhoneOS.W, hh, () -> new Menu().add("Edit", Icons.COMPOSE, () -> this.edit(e, false)).red("Delete", Icons.TRASH, () -> this.delete(os, e)));
         }

         ry += 62.0F;
      }

      if (game) {
         Device.World w = Device.get().world();
         g.setColor(Ui.GREEN);
         g.fill(Ui.round(Ui.MARGIN, ry + 6.0F, 5.0F, 46.0F, 2.5F));
         Ui.text(g, os.fonts.semibold(20.0F), Ui.LABEL, "Day " + w.day() + " in " + w.dimension(), Ui.MARGIN + 18.0F, ry + 26.0F);
         Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, "In-game time " + w.clock(), Ui.MARGIN + 18.0F, ry + 49.0F);
      } else if (events.isEmpty()) {
         Ui.text(g, os.fonts.regular(20.0F), Ui.SECONDARY, "No Events", Ui.MARGIN, ry + 30.0F);
      }

      g.setClip(clip);
      // Bottom bar: Today.
      g.setColor(Ui.BAR);
      g.fillRect(0, 980, PhoneOS.W, PhoneOS.H - 980);
      g.setColor(Ui.SEPARATOR);
      g.fillRect(0, 980, PhoneOS.W, 1);
      Ui.text(g, os.fonts.regular(22.0F), Ui.RED, "Today", Ui.MARGIN, 1020.0F);
      this.hits.add(0.0F, 980.0F, 140.0F, 60.0F, () -> {
         this.month = YearMonth.now();
         this.selected = LocalDate.now();
      });
      Icons.PLUS.draw(g, PhoneOS.W - 42.0F, 1012.0F, 28.0F, Ui.RED);
      this.hits.add(PhoneOS.W - 90.0F, 980.0F, 90.0F, 60.0F, () -> this.edit(new Reminders.Event(), true));
   }

   @Override
   public Menu menu(float x, float y, PhoneOS os) {
      return this.event != null || y < this.listTop ? null : this.hits.menu(x, y);
   }

   @Override
   public boolean press(float x, float y, PhoneOS os) {
      this.pressX = x;
      this.turning = !this.hits.press(x, y) && this.event != null && !this.allDay && this.time.press(x, y);
      return this.turning;
   }

   @Override
   public void drag(float x, float y, PhoneOS os) {
      if (this.turning) {
         this.time.drag(y);
         this.hits.bump();
      }
   }

   @Override
   public void release(float x, float y, PhoneOS os) {
      if (this.turning) {
         this.turning = false;
         this.time.release();
         this.hits.bump();
      }
   }

   @Override
   public void scroll(float x, float y, double amount, PhoneOS os) {
      if (this.event != null) {
         if (!this.allDay) {
            this.time.scroll(x, y, amount);
         }
      } else if (y > this.listTop && y < 980.0F) {
         this.scrollY -= (float)amount * 62.0F;
      } else {
         this.month = amount > 0.0 ? this.month.minusMonths(1) : this.month.plusMonths(1);
      }

      this.hits.bump();
   }

   @Override
   public boolean wantsText() {
      return this.event != null;
   }

   @Override
   public boolean typed(String text, PhoneOS os) {
      if (this.event != null) {
         this.title.insert(text);
      }

      return this.event != null;
   }

   @Override
   public boolean key(int key, PhoneOS os) {
      if (this.event == null) {
         return false;
      } else if (dev.ossphone.os.Keys.enter(key)) {
         if (!this.title.text().isBlank()) {
            this.keep();
         }

         return true;
      }

      return this.title.key(key);
   }

   @Override
   public boolean back(PhoneOS os) {
      boolean was = this.event != null;
      this.event = null;
      this.hits.bump();
      return was;
   }

   @Override
   public int stateHash() {
      return (this.hits.revision() * 31 + this.month.hashCode()) * 31 + Reminders.revision() + (this.event == null ? 0 : this.title.hashCode() * 31 + (int)(System.currentTimeMillis() / 530L));
   }
}
