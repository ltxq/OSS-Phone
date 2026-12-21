package dev.pocketphone.os.apps;

import dev.pocketphone.os.Device;
import dev.pocketphone.os.Hits;
import dev.pocketphone.os.Icons;
import dev.pocketphone.os.PhoneApp;
import dev.pocketphone.os.PhoneOS;
import dev.pocketphone.os.Ui;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.Locale;

/** Month view; today in red, tap a day to see it. */
public final class CalendarApp implements PhoneApp {
   private static final String[] WEEK = {"S", "M", "T", "W", "T", "F", "S"};
   private static final DateTimeFormatter LONG = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.ENGLISH);
   private final Hits hits = new Hits();
   private YearMonth month = YearMonth.now();
   private LocalDate selected = LocalDate.now();

   @Override
   public void render(Graphics2D g, float mx, float my, PhoneOS os) {
      this.hits.clear();
      g.setColor(Color.WHITE);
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
            g.setColor(isToday ? Ui.RED : Color.BLACK);
            g.fill(new Ellipse2D.Float(cx - 24.0F, cy - 24.0F, 48.0F, 48.0F));
            text = Color.WHITE;
         } else if (isToday) {
            text = Ui.RED;
         }

         Ui.center(g, isToday || isSelected ? os.fonts.semibold(24.0F) : os.fonts.regular(24.0F), text, String.valueOf(d), cx, cy + 9.0F);
         this.hits.add(cx - cell * 0.5F, cy - rowH * 0.5F, cell, rowH, () -> this.selected = date);
      }

      float y = 270.0F + ((offset + days + 6) / 7) * rowH - 20.0F;
      g.setColor(Ui.SEPARATOR);
      g.fillRect(0, (int)y, PhoneOS.W, 1);
      Ui.text(g, os.fonts.semibold(20.0F), Ui.LABEL, this.selected.format(LONG), Ui.MARGIN, y + 44.0F);
      Device.World w = Device.get().world();
      if (this.selected.equals(today)) {
         g.setColor(Ui.GREEN);
         g.fill(Ui.round(Ui.MARGIN, y + 66.0F, 5.0F, 50.0F, 2.5F));
         Ui.text(g, os.fonts.semibold(20.0F), Ui.LABEL, "Day " + w.day() + " in " + w.dimension(), Ui.MARGIN + 18.0F, y + 88.0F);
         Ui.text(g, os.fonts.regular(17.0F), Ui.SECONDARY, "In-game time " + w.clock(), Ui.MARGIN + 18.0F, y + 112.0F);
      } else {
         Ui.text(g, os.fonts.regular(20.0F), Ui.SECONDARY, "No Events", Ui.MARGIN, y + 92.0F);
      }

      // Bottom bar: Today.
      g.setColor(new Color(249, 249, 249));
      g.fillRect(0, 980, PhoneOS.W, PhoneOS.H - 980);
      g.setColor(Ui.SEPARATOR);
      g.fillRect(0, 980, PhoneOS.W, 1);
      Ui.text(g, os.fonts.regular(22.0F), Ui.RED, "Today", Ui.MARGIN, 1020.0F);
      this.hits.add(0.0F, 980.0F, 140.0F, 60.0F, () -> {
         this.month = YearMonth.now();
         this.selected = LocalDate.now();
      });
   }

   @Override
   public boolean press(float x, float y, PhoneOS os) {
      this.hits.press(x, y);
      return false;
   }

   @Override
   public void scroll(float x, float y, double amount, PhoneOS os) {
      this.month = amount > 0.0 ? this.month.minusMonths(1) : this.month.plusMonths(1);
      this.hits.bump();
   }

   @Override
   public int stateHash() {
      return this.hits.revision() * 31 + this.month.hashCode();
   }
}
