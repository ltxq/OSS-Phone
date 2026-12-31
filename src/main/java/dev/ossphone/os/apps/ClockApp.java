package dev.ossphone.os.apps;

import dev.ossphone.os.Lang;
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
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** World clock, alarms by the real or the Minecraft clock, stopwatch with laps, and timers. What rings is in {@link Reminders}. */
public final class ClockApp implements PhoneApp {
   private static final String[] TABS = {"World Clock", "Alarms", "Stopwatch", "Timers"};
   private static final Icons.Glyph[] TAB_ICONS = {Icons.GLOBE, Icons.ALARM, Icons.STOPWATCH, Icons.TIMER};
   /** Zones that can be chosen; the name is the last part, unless it is a different one. */
   private static final String[] ZONES = ("Asia/Bangkok Asia/Tokyo Europe/London America/New_York Asia/Seoul Asia/Shanghai Asia/Hong_Kong Asia/Taipei Asia/Singapore Asia/Kuala_Lumpur Asia/Jakarta "
      + "Asia/Manila Asia/Ho_Chi_Minh Asia/Yangon Asia/Phnom_Penh Asia/Vientiane Asia/Dhaka Asia/Kolkata Asia/Kathmandu Asia/Karachi Asia/Dubai Asia/Riyadh Asia/Tehran Asia/Jerusalem Asia/Tashkent "
      + "Europe/Istanbul Europe/Moscow Europe/Athens Europe/Helsinki Europe/Kiev Europe/Paris Europe/Berlin Europe/Madrid Europe/Rome Europe/Amsterdam Europe/Brussels Europe/Vienna Europe/Zurich "
      + "Europe/Stockholm Europe/Oslo Europe/Copenhagen Europe/Warsaw Europe/Prague Europe/Budapest Europe/Lisbon Europe/Dublin Atlantic/Reykjavik Africa/Cairo Africa/Lagos Africa/Nairobi "
      + "Africa/Johannesburg Africa/Casablanca America/Chicago America/Denver America/Los_Angeles America/Anchorage Pacific/Honolulu America/Toronto America/Vancouver America/Mexico_City America/Bogota "
      + "America/Lima America/Santiago America/Sao_Paulo America/Argentina/Buenos_Aires America/Caracas Australia/Sydney Australia/Melbourne Australia/Brisbane Australia/Perth Pacific/Auckland Pacific/Fiji").split(" ");
   private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH);
   private static final Color GREEN_BG = new Color(10, 42, 18);
   private static final Color RED_BG = new Color(52, 14, 12);
   private static final Color ORANGE_BG = new Color(52, 32, 8);
   private static final Color GRAY_BG = new Color(51, 51, 53);
   private final Hits hits = new Hits();
   private int tab = 2;
   private static volatile boolean wantTimers;

   /** It opens with the timers the next time. */
   public static void openTimers() {
      wantTimers = true;
   }

   // Stopwatch.
   private long swStart;
   private long swElapsed;
   private boolean swRunning;
   private final List<Long> laps = new ArrayList<>();
   private long lapMark;
   // World clock.
   private boolean editing;
   private boolean adding;
   private final TextEdit search = new TextEdit("", 40);
   private float scrollY;
   // Alarms.
   private Reminders.Alarm alarm;
   private boolean newAlarm;
   private boolean alarmGame;
   private boolean alarmDaily;
   private String alarmLabel = "";
   private final Wheel time = new Wheel(new String[]{"h", "min"}, new int[]{24, 60}, true);
   // Timers.
   private final Wheel length = new Wheel(new String[]{"hours", "min", "sec"}, new int[]{24, 60, 60}, false);
   private boolean setting;
   private String timerLabel = "";
   /** The one that fills the page. */
   private Reminders.Timer shown;
   private Wheel turned;
   private float pressX;

   public ClockApp() {
      this.length.set(0, 5, 0);
   }

   @Override
   public void render(Graphics2D g, float mx, float my, PhoneOS os) {
      this.hits.clear();
      g.setColor(Color.BLACK);
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      switch (this.tab) {
         case 0 -> this.world(g, os);
         case 1 -> this.alarms(g, os);
         case 3 -> this.timers(g, os);
         default -> this.stopwatch(g, os);
      }

      if (this.adding || this.alarm != null) {
         return;
      }

      Ui.tabBar(g, os, TABS, TAB_ICONS, this.tab, Ui.ORANGE, true);

      for (int i = 0; i < TABS.length; i++) {
         int index = i;
         this.hits.add((float)PhoneOS.W / TABS.length * i, 958.0F, (float)PhoneOS.W / TABS.length, 82.0F, () -> {
            this.tab = index;
            this.scrollY = 0.0F;
            this.editing = false;
         });
      }
   }

   // ------------------------------------------------------------------ world clock

   private static String city(String zone) {
      return switch (zone) {
         case "Asia/Kolkata" -> "New Delhi";
         case "Europe/Kiev" -> "Kyiv";
         default -> zone.substring(zone.lastIndexOf('/') + 1).replace('_', ' ');
      };
   }

   private static String apart(ZonedDateTime t, ZonedDateTime local) {
      int min = (t.getOffset().getTotalSeconds() - local.getOffset().getTotalSeconds()) / 60;
      String s = (min < 0 ? "-" : "+") + Math.abs(min) / 60;
      return min % 60 == 0 ? s + "HRS" : s + ":" + String.format("%02d", Math.abs(min) % 60) + "HRS";
   }

   /** Scrolling as far as the list goes. */
   private float listTop(float top, float height) {
      this.scrollY = Math.max(0.0F, Math.min(this.scrollY, top + height - 950.0F));
      return top - this.scrollY;
   }

   private void header(Graphics2D g, PhoneOS os, String title, String left, Runnable onLeft, Runnable plus) {
      g.setColor(Color.BLACK);
      g.fillRect(0, 0, PhoneOS.W, 180);
      this.hits.add(0.0F, 0.0F, PhoneOS.W, 180.0F, () -> {
      });
      if (left != null) {
         Ui.text(g, os.fonts.regular(22.0F), Ui.ORANGE, left, Ui.MARGIN, 102.0F);
         this.hits.add(0.0F, 66.0F, 150.0F, 58.0F, onLeft);
      }

      if (plus != null) {
         Icons.PLUS.draw(g, PhoneOS.W - 40.0F, 96.0F, 26.0F, Ui.ORANGE);
         this.hits.add(PhoneOS.W - 84.0F, 62.0F, 84.0F, 66.0F, plus);
      }

      Ui.largeTitle(g, os, title, 160.0F, Color.WHITE);
   }

   private void world(Graphics2D g, PhoneOS os) {
      if (this.adding) {
         this.chooser(g, os);
         return;
      }

      ZonedDateTime local = ZonedDateTime.now();
      List<String> cities = Reminders.cities();
      float y = this.listTop(186.0F, 116.0F * (cities.size() + 1));
      Device.World w = Device.get().world();
      this.cityRow(g, os, y, "This World", Lang.f("Day {}", w.day()) + ", " + w.biome(), w.clock());
      y += 116.0F;
      for (String zone : List.copyOf(cities)) {
         ZonedDateTime t = ZonedDateTime.now(ZoneId.of(zone));
         LocalDate day = t.toLocalDate();
         String when = day.isEqual(local.toLocalDate()) ? "Today" : (day.isAfter(local.toLocalDate()) ? "Tomorrow" : "Yesterday");
         if (y > 60.0F && y < 960.0F) {
            java.awt.geom.AffineTransform at = g.getTransform();
            if (this.editing) {
               this.minus(g, Ui.MARGIN + 16.0F, y + 62.0F, () -> this.removeCity(os, zone));
               g.translate(48.0, 0.0);
            }

            this.cityRow(g, os, y, city(zone), when + ", " + apart(t, local), this.editing ? "" : t.format(HM));
            g.setTransform(at);
            int i = cities.indexOf(zone);
            if (this.editing) {
               this.arrow(g, PhoneOS.W - 96.0F, y + 62.0F, true, i > 0, () -> this.moveCity(zone, -1));
               this.arrow(g, PhoneOS.W - 42.0F, y + 62.0F, false, i < cities.size() - 1, () -> this.moveCity(zone, 1));
            } else {
               this.hits.hold(0.0F, y, PhoneOS.W, 116.0F, () -> new Menu().add(i > 0, "Move Up", Icons.ARROW_UP, () -> this.moveCity(zone, -1))
                  .add(i < cities.size() - 1, "Move Down", Icons.ARROW_DOWN, () -> this.moveCity(zone, 1)).red("Remove", Icons.TRASH, () -> this.removeCity(os, zone)));
            }
         }

         y += 116.0F;
      }

      this.header(g, os, "World Clock", this.editing ? "Done" : "Edit", () -> this.editing = !this.editing, () -> {
         this.adding = true;
         this.search.set("");
         this.scrollY = 0.0F;
      });
   }

   private void minus(Graphics2D g, float cx, float cy, Runnable run) {
      g.setColor(new Color(255, 69, 58));
      g.fill(new Ellipse2D.Float(cx - 14.0F, cy - 14.0F, 28.0F, 28.0F));
      g.setColor(Color.WHITE);
      g.fill(Ui.round(cx - 7.0F, cy - 1.5F, 14.0F, 3.0F, 1.5F));
      this.hits.add(cx - 30.0F, cy - 34.0F, 62.0F, 68.0F, run);
   }

   private void arrow(Graphics2D g, float cx, float cy, boolean up, boolean can, Runnable run) {
      (up ? Icons.ARROW_UP : Icons.ARROW_DOWN).draw(g, cx, cy, 26.0F, can ? Ui.ORANGE : new Color(70, 70, 72));
      if (can) {
         this.hits.add(cx - 27.0F, cy - 34.0F, 54.0F, 68.0F, run);
      }
   }

   private void moveCity(String zone, int by) {
      List<String> all = Reminders.cities();
      int i = all.indexOf(zone);
      if (i >= 0 && i + by >= 0 && i + by < all.size()) {
         all.set(i, all.get(i + by));
         all.set(i + by, zone);
         Reminders.save();
      }
   }

   private void removeCity(PhoneOS os, String zone) {
      int i = Reminders.cities().indexOf(zone);
      Reminders.cities().remove(zone);
      Reminders.save();
      os.undo(Lang.f("{} removed", city(zone)), () -> {
         Reminders.cities().add(Math.min(i, Reminders.cities().size()), zone);
         Reminders.save();
      });
   }

   private void chooser(Graphics2D g, PhoneOS os) {
      String q = this.search.text().strip().toLowerCase(Locale.ROOT);
      List<String> found = java.util.Arrays.stream(ZONES).filter(z -> !Reminders.cities().contains(z) && (city(z) + " " + z).toLowerCase(Locale.ROOT).contains(q))
         .sorted(java.util.Comparator.comparing(ClockApp::city)).toList();
      float y = this.listTop(184.0F, found.size() * 60.0F - 80.0F);
      for (String z : found) {
         if (y > 110.0F && y < 1040.0F) {
            Ui.text(g, os.fonts.regular(22.0F), Color.WHITE, city(z), Ui.MARGIN, y + 38.0F);
            Ui.right(g, os.fonts.regular(20.0F), Ui.DARK_SECONDARY, ZonedDateTime.now(ZoneId.of(z)).format(HM), PhoneOS.W - Ui.MARGIN, y + 38.0F);
            g.setColor(new Color(56, 56, 58));
            g.fillRect((int)Ui.MARGIN, (int)y + 59, PhoneOS.W, 1);
            this.hits.add(0.0F, y, PhoneOS.W, 60.0F, () -> {
               Reminders.cities().add(z);
               Reminders.save();
               this.adding = false;
               this.scrollY = 100_000.0F;
            });
         }

         y += 60.0F;
      }

      if (found.isEmpty()) {
         Ui.center(g, os.fonts.semibold(23.0F), Color.WHITE, "No City Found", PhoneOS.W * 0.5F, 400.0F);
      }

      g.setColor(Color.BLACK);
      g.fillRect(0, 0, PhoneOS.W, 176);
      this.hits.add(0.0F, 0.0F, PhoneOS.W, 176.0F, () -> {
      });
      Ui.center(g, os.fonts.semibold(21.0F), Color.WHITE, "Choose a City", PhoneOS.W * 0.5F, 102.0F);
      Ui.right(g, os.fonts.regular(21.0F), Ui.ORANGE, "Cancel", PhoneOS.W - Ui.MARGIN, 102.0F);
      this.hits.add(PhoneOS.W - 120.0F, 66.0F, 120.0F, 54.0F, () -> this.adding = false);
      float fw = PhoneOS.W - Ui.INSET * 2.0F;
      g.setColor(Ui.DARK_FILL);
      g.fill(Ui.round(Ui.INSET, 122.0F, fw, 46.0F, 12.0F));
      Icons.MAGNIFIER.draw(g, Ui.INSET + 24.0F, 145.0F, 20.0F, Ui.DARK_SECONDARY);
      this.search.line(g, os.fonts.thai(21.0F), Color.WHITE, Ui.ORANGE, "Search", Ui.INSET + 44.0F, 153.0F, fw - 60.0F, true);
      this.hits.add(Ui.INSET, 122.0F, fw, 46.0F, () -> this.search.pressLine(this.pressX));
   }

   // ------------------------------------------------------------------ alarms

   private void alarms(Graphics2D g, PhoneOS os) {
      if (this.alarm != null) {
         this.alarmPage(g, os);
         return;
      }

      List<Reminders.Alarm> all = Reminders.alarms();
      float y = this.listTop(186.0F, 112.0F * all.size());
      for (Reminders.Alarm a : List.copyOf(all)) {
         if (y > 60.0F && y < 960.0F) {
            Color ink = a.on ? Color.WHITE : new Color(130, 130, 134);
            g.setColor(new Color(56, 56, 58));
            g.fillRect((int)Ui.MARGIN, (int)y, (int)(PhoneOS.W - Ui.MARGIN * 2.0F), 1);
            Ui.text(g, os.fonts.light(62.0F), ink, a.time(), Ui.MARGIN, y + 66.0F);
            Font f = os.fonts.thai(17.0F);
            String about = Lang.t(a.game ? a.daily ? "Minecraft time, every day" : "Minecraft time, once" : a.daily ? "Real time, every day" : "Real time, once") + (a.label.isEmpty() ? "" : "  \u00b7  " + a.label);
            Ui.text(g, f, a.on ? Ui.DARK_SECONDARY : new Color(110, 110, 114), Ui.fit(g, f, about, PhoneOS.W - 140.0F), Ui.MARGIN, y + 96.0F);
            this.hits.add(0.0F, y, PhoneOS.W - 110.0F, 112.0F, () -> this.edit(a, false));
            this.hits.hold(0.0F, y, PhoneOS.W, 112.0F, () -> new Menu().add("Edit", Icons.COMPOSE, () -> this.edit(a, false)).red("Delete", Icons.TRASH, () -> this.deleteAlarm(os, a)));
            Ui.toggle(g, PhoneOS.W - Ui.MARGIN - 66.0F, y + 36.0F, a.on);
            this.hits.add(PhoneOS.W - 110.0F, y, 110.0F, 112.0F, () -> {
               a.on = !a.on;
               Reminders.save();
            });
         }

         y += 112.0F;
      }

      if (all.isEmpty()) {
         Ui.center(g, os.fonts.semibold(24.0F), Color.WHITE, "No Alarms", PhoneOS.W * 0.5F, 470.0F);
         Ui.center(g, os.fonts.regular(18.0F), Ui.DARK_SECONDARY, "By the real clock, or the one of the world.", PhoneOS.W * 0.5F, 502.0F);
      }

      this.header(g, os, "Alarms", null, null, () -> this.edit(new Reminders.Alarm(), true));
   }

   private void edit(Reminders.Alarm a, boolean fresh) {
      this.alarm = a;
      this.newAlarm = fresh;
      this.alarmGame = a.game;
      this.alarmDaily = a.daily;
      this.alarmLabel = a.label;
      if (fresh) {
         java.time.LocalTime now = java.time.LocalTime.now();
         this.time.set(now.getHour(), now.getMinute());
      } else {
         this.time.set(a.hour, a.minute);
      }
   }

   private void deleteAlarm(PhoneOS os, Reminders.Alarm a) {
      int i = Reminders.alarms().indexOf(a);
      this.alarm = null;
      Reminders.alarms().remove(a);
      Reminders.save();
      os.undo("Alarm " + a.time() + " deleted", () -> {
         Reminders.alarms().add(Math.max(0, Math.min(i, Reminders.alarms().size())), a);
         Reminders.save();
      });
   }

   private void alarmPage(Graphics2D g, PhoneOS os) {
      Ui.text(g, os.fonts.regular(22.0F), Ui.ORANGE, "Cancel", Ui.MARGIN, 102.0F);
      this.hits.add(0.0F, 66.0F, 130.0F, 58.0F, () -> this.alarm = null);
      Ui.right(g, os.fonts.semibold(22.0F), Ui.ORANGE, "Save", PhoneOS.W - Ui.MARGIN, 102.0F);
      this.hits.add(PhoneOS.W - 110.0F, 66.0F, 110.0F, 58.0F, () -> {
         Reminders.Alarm a = this.alarm;
         a.hour = this.time.get(0);
         a.minute = this.time.get(1);
         a.game = this.alarmGame;
         a.daily = this.alarmDaily;
         a.label = this.alarmLabel;
         a.on = true;
         if (this.newAlarm) {
            Reminders.alarms().add(a);
         }

         Reminders.alarms().sort(java.util.Comparator.comparingInt(o -> o.hour * 60 + o.minute));
         Reminders.save();
         this.alarm = null;
      });
      Ui.center(g, os.fonts.semibold(21.0F), Color.WHITE, this.newAlarm ? "New Alarm" : "Edit Alarm", PhoneOS.W * 0.5F, 102.0F);
      this.time.draw(g, os, 320.0F, Color.WHITE);
      float y = 520.0F;
      Ui.card(g, y, Ui.ROW * 3.0F, Ui.DARK_CARD);
      Ui.row(g, os, y, null, null, "Minecraft time", null, false, true, true);
      Ui.toggle(g, PhoneOS.W - Ui.INSET - 84.0F, y + Ui.ROW * 0.5F - 20.0F, this.alarmGame);
      this.hits.add(0.0F, y, PhoneOS.W, Ui.ROW, () -> this.alarmGame = !this.alarmGame);
      Ui.row(g, os, y + Ui.ROW, null, null, "Every day", null, false, true, true);
      Ui.toggle(g, PhoneOS.W - Ui.INSET - 84.0F, y + Ui.ROW * 1.5F - 20.0F, this.alarmDaily);
      this.hits.add(0.0F, y + Ui.ROW, PhoneOS.W, Ui.ROW, () -> this.alarmDaily = !this.alarmDaily);
      this.labelRow(g, os, y + Ui.ROW * 2.0F, this.alarmLabel, "Alarm", to -> this.alarmLabel = to);
      Ui.text(g, os.fonts.regular(16.0F), Ui.DARK_SECONDARY, this.alarmGame ? "In this world it is " + Device.get().world().clock() + " now." : "It rings while the game is open.", Ui.INSET + 18.0F, y + Ui.ROW * 3.0F + 30.0F);
      if (!this.newAlarm) {
         float by = y + Ui.ROW * 3.0F + 60.0F;
         Ui.card(g, by, Ui.ROW, Ui.DARK_CARD);
         Ui.center(g, os.fonts.regular(22.0F), new Color(255, 69, 58), "Delete Alarm", PhoneOS.W * 0.5F, by + Ui.ROW * 0.5F + 8.0F);
         this.hits.add(0.0F, by, PhoneOS.W, Ui.ROW, () -> this.deleteAlarm(os, this.alarm));
      }
   }

   private void labelRow(Graphics2D g, PhoneOS os, float y, String now, String hint, java.util.function.Consumer<String> set) {
      Ui.row(g, os, y, null, null, "Label", null, true, false, true);
      Font f = os.fonts.thai(21.0F);
      Ui.right(g, f, Ui.DARK_SECONDARY, Ui.fit(g, f, now.isEmpty() ? hint : now, 260.0F), PhoneOS.W - Ui.INSET - 44.0F, y + Ui.ROW * 0.5F + 8.0F);
      this.hits.add(0.0F, y, PhoneOS.W, Ui.ROW, () -> os.ask("Label", hint, now, set));
   }

   private void cityRow(Graphics2D g, PhoneOS os, float y, String name, String detail, String time) {
      g.setColor(new Color(56, 56, 58));
      g.fillRect((int)Ui.MARGIN, (int)y, (int)(PhoneOS.W - Ui.MARGIN * 2.0F), 1);
      Ui.text(g, os.fonts.regular(17.0F), Ui.DARK_SECONDARY, detail, Ui.MARGIN, y + 40.0F);
      Ui.text(g, os.fonts.regular(30.0F), Color.WHITE, name, Ui.MARGIN, y + 82.0F);
      Ui.right(g, os.fonts.light(70.0F), Color.WHITE, time, PhoneOS.W - Ui.MARGIN, y + 88.0F);
   }

   // ------------------------------------------------------------------ stopwatch

   private long swNow() {
      return this.swElapsed + (this.swRunning ? System.nanoTime() - this.swStart : 0L);
   }

   private static String stopwatchText(long nanos) {
      long cs = nanos / 10_000_000L;
      return String.format(Locale.ENGLISH, "%02d:%02d.%02d", cs / 6000L, cs / 100L % 60L, cs % 100L);
   }

   private void stopwatch(Graphics2D g, PhoneOS os) {
      Ui.center(g, os.fonts.light(104.0F), Color.WHITE, stopwatchText(this.swNow()), PhoneOS.W * 0.5F, 380.0F);
      float by = 560.0F;
      Ui.circleButton(g, os, 92.0F, by, 54.0F, GRAY_BG, this.swElapsed == 0L && !this.swRunning ? new Color(150, 150, 152) : Color.WHITE, this.swRunning || this.swElapsed == 0L ? "Lap" : "Reset");
      Ui.circleButton(g, os, PhoneOS.W - 92.0F, by, 54.0F, this.swRunning ? RED_BG : GREEN_BG, this.swRunning ? new Color(255, 69, 58) : new Color(48, 209, 88), this.swRunning ? "Stop" : "Start");
      this.hits.add(38.0F, by - 54.0F, 108.0F, 108.0F, this::lapOrReset);
      this.hits.add(PhoneOS.W - 146.0F, by - 54.0F, 108.0F, 108.0F, this::startStop);
      float y = 660.0F;
      int count = this.laps.size();
      List<String> rows = new ArrayList<>();
      if (this.swRunning || this.swElapsed > 0L) {
         rows.add("Lap " + (count + 1) + "\t" + stopwatchText(this.swNow() - this.lapMark));
      }

      for (int i = count - 1; i >= 0; i--) {
         rows.add("Lap " + (i + 1) + "\t" + stopwatchText(this.laps.get(i)));
      }

      for (int i = 0; i < Math.min(5, rows.size()); i++) {
         String[] parts = rows.get(i).split("\t");
         g.setColor(new Color(56, 56, 58));
         g.fillRect((int)Ui.MARGIN, (int)y, (int)(PhoneOS.W - Ui.MARGIN * 2.0F), 1);
         Ui.text(g, os.fonts.regular(22.0F), Color.WHITE, parts[0], Ui.MARGIN, y + 37.0F);
         Ui.right(g, os.fonts.regular(22.0F), Color.WHITE, parts[1], PhoneOS.W - Ui.MARGIN, y + 37.0F);
         y += 56.0F;
      }
   }

   private void startStop() {
      if (this.swRunning) {
         this.swElapsed += System.nanoTime() - this.swStart;
      } else {
         this.swStart = System.nanoTime();
      }

      this.swRunning = !this.swRunning;
   }

   private void lapOrReset() {
      if (this.swRunning) {
         long now = this.swNow();
         this.laps.add(now - this.lapMark);
         this.lapMark = now;
      } else {
         this.swElapsed = 0L;
         this.laps.clear();
         this.lapMark = 0L;
      }
   }

   // ------------------------------------------------------------------ timer

   private static String left(long millis) {
      long s = (millis + 999L) / 1000L;
      return s >= 3600L ? String.format("%d:%02d:%02d", s / 3600L, s / 60L % 60L, s % 60L) : String.format("%02d:%02d", s / 60L, s % 60L);
   }

   private void timers(Graphics2D g, PhoneOS os) {
      List<Reminders.Timer> all = Reminders.timers();
      if (this.shown != null && !all.contains(this.shown)) {
         this.shown = null;
      }

      if (this.shown != null) {
         this.timer(g, os, this.shown);
      } else if (this.setting || all.isEmpty()) {
         this.setTimer(g, os, !all.isEmpty());
      } else {
         float y = this.listTop(186.0F, 112.0F * all.size());
         for (Reminders.Timer t : List.copyOf(all)) {
            if (y > 60.0F && y < 960.0F) {
               g.setColor(new Color(56, 56, 58));
               g.fillRect((int)Ui.MARGIN, (int)y, (int)(PhoneOS.W - Ui.MARGIN * 2.0F), 1);
               Ui.text(g, os.fonts.light(62.0F), t.running ? Color.WHITE : t.done() ? Ui.ORANGE : new Color(150, 150, 154), t.done() ? "Done" : left(t.left()), Ui.MARGIN, y + 66.0F);
               Font f = os.fonts.thai(17.0F);
               Ui.text(g, f, Ui.DARK_SECONDARY, Ui.fit(g, f, (t.label.isEmpty() ? "" : t.label + "  \u00b7  ") + left(t.total), PhoneOS.W - 140.0F), Ui.MARGIN, y + 96.0F);
               this.hits.add(0.0F, y, PhoneOS.W - 110.0F, 112.0F, () -> this.shown = t);
               this.hits.hold(0.0F, y, PhoneOS.W, 112.0F, () -> new Menu().add("Start Again", Icons.BACK, () -> this.start(t))
                  .add("Label", Icons.LETTERS, () -> os.ask("Label", "Timer", t.label, to -> {
                     t.label = to;
                     Reminders.save();
                  })).red("Delete", Icons.TRASH, () -> this.deleteTimer(os, t)));
               float cx = PhoneOS.W - Ui.MARGIN - 30.0F;
               float cy = y + 56.0F;
               g.setColor(t.running ? ORANGE_BG : GREEN_BG);
               g.fill(new Ellipse2D.Float(cx - 29.0F, cy - 29.0F, 58.0F, 58.0F));
               Color c = t.running ? Ui.ORANGE : new Color(48, 209, 88);
               if (t.running) {
                  g.setColor(c);
                  g.fill(Ui.round(cx - 9.0F, cy - 11.0F, 6.0F, 22.0F, 2.0F));
                  g.fill(Ui.round(cx + 3.0F, cy - 11.0F, 6.0F, 22.0F, 2.0F));
               } else {
                  (t.done() ? Icons.BACK : Icons.PLAY).draw(g, cx, cy, 24.0F, c);
               }

               this.hits.add(PhoneOS.W - 110.0F, y, 110.0F, 112.0F, () -> this.pause(t));
            }

            y += 112.0F;
         }

         this.header(g, os, "Timers", null, null, all.size() >= 20 ? null : () -> this.setting = true);
      }
   }

   private void setTimer(Graphics2D g, PhoneOS os, boolean others) {
      Ui.largeTitle(g, os, others ? "New Timer" : "Timers", 160.0F, Color.WHITE);
      this.length.draw(g, os, 350.0F, Color.WHITE);
      float by = 620.0F;
      Ui.circleButton(g, os, 92.0F, by, 54.0F, GRAY_BG, Color.WHITE, others ? "Cancel" : Lang.of("Clear", "Clear (list)"));
      this.hits.add(38.0F, by - 54.0F, 108.0F, 108.0F, () -> {
         if (others) {
            this.setting = false;
         } else {
            this.length.set(0, 0, 0);
         }

         this.timerLabel = "";
      });
      boolean can = this.length.get(0) + this.length.get(1) + this.length.get(2) > 0;
      Ui.circleButton(g, os, PhoneOS.W - 92.0F, by, 54.0F, GREEN_BG, can ? new Color(48, 209, 88) : new Color(40, 100, 55), "Start");
      if (can) {
         this.hits.add(PhoneOS.W - 146.0F, by - 54.0F, 108.0F, 108.0F, () -> {
            Reminders.Timer t = new Reminders.Timer();
            t.total = (this.length.get(0) * 3600L + this.length.get(1) * 60L + this.length.get(2)) * 1000L;
            t.label = this.timerLabel;
            this.timerLabel = "";
            this.setting = false;
            Reminders.timers().add(t);
            this.start(t);
            this.shown = others ? null : t;
         });
      }

      Ui.card(g, 710.0F, Ui.ROW, Ui.DARK_CARD);
      this.labelRow(g, os, 710.0F, this.timerLabel, "Timer", to -> this.timerLabel = to);
   }

   private void timer(Graphics2D g, PhoneOS os, Reminders.Timer t) {
      float by = 660.0F;
      long left = t.left();
      Ui.back(g, os, "Timers", Ui.ORANGE);
      this.hits.add(0.0F, 66.0F, 180.0F, 58.0F, () -> this.shown = null);
      float cx = PhoneOS.W * 0.5F;
      float cy = 370.0F;
      float r = 190.0F;
      g.setStroke(new BasicStroke(10.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.setColor(new Color(50, 50, 52));
      g.draw(new Ellipse2D.Float(cx - r, cy - r, r * 2.0F, r * 2.0F));
      g.setColor(Ui.ORANGE);
      g.draw(new Arc2D.Float(cx - r, cy - r, r * 2.0F, r * 2.0F, 90.0F, 360.0F * left / Math.max(1L, t.total), Arc2D.OPEN));
      Ui.center(g, os.fonts.light(left > 3_599_000L ? 70.0F : 92.0F), Color.WHITE, left == 0L ? "Done" : left(left), cx, cy + 30.0F);
      Font f = os.fonts.thai(20.0F);
      Ui.center(g, f, Ui.DARK_SECONDARY, Ui.fit(g, f, t.label, 280.0F), cx, cy + 80.0F);
      Ui.circleButton(g, os, 92.0F, by, 54.0F, GRAY_BG, Color.WHITE, "Delete");
      Ui.circleButton(g, os, PhoneOS.W - 92.0F, by, 54.0F, t.running ? ORANGE_BG : GREEN_BG, t.running ? Ui.ORANGE : new Color(48, 209, 88), left == 0L ? "Again" : (t.running ? "Pause" : "Resume"));
      this.hits.add(38.0F, by - 54.0F, 108.0F, 108.0F, () -> this.deleteTimer(os, t));
      this.hits.add(PhoneOS.W - 146.0F, by - 54.0F, 108.0F, 108.0F, () -> this.pause(t));
   }

   private void deleteTimer(PhoneOS os, Reminders.Timer t) {
      int i = Reminders.timers().indexOf(t);
      Reminders.timers().remove(t);
      Reminders.save();
      this.shown = null;
      os.undo("Timer deleted", () -> {
         Reminders.timers().add(Math.max(0, Math.min(i, Reminders.timers().size())), t);
         Reminders.save();
      });
   }

   private void start(Reminders.Timer t) {
      t.end = System.currentTimeMillis() + t.total;
      t.running = true;
      Reminders.save();
   }

   /** Stops it, goes on, or starts it again. */
   private void pause(Reminders.Timer t) {
      if (t.done()) {
         this.start(t);
         return;
      }

      if (t.running) {
         t.left = t.left();
         t.running = false;
      } else {
         t.end = System.currentTimeMillis() + t.left;
         t.running = true;
      }

      Reminders.save();
   }

   /** The numbers that can be turned now, or null. */
   private Wheel wheel() {
      return this.alarm != null ? this.time : this.tab == 3 && this.shown == null && (this.setting || Reminders.timers().isEmpty()) ? this.length : null;
   }

   @Override
   public void opened(PhoneOS os) {
      Reminders.hush();
      if (wantTimers) {
         wantTimers = false;
         this.tab = 3;
         this.adding = false;
      }
   }

   @Override
   public Menu menu(float x, float y, PhoneOS os) {
      return y < 180.0F || y >= 958.0F || this.alarm != null || this.adding ? null : this.hits.menu(x, y);
   }

   @Override
   public boolean press(float x, float y, PhoneOS os) {
      Reminders.hush();
      this.pressX = x;
      this.turned = null;
      if (!this.hits.press(x, y)) {
         Wheel w = this.wheel();
         if (w != null && w.press(x, y)) {
            this.turned = w;
            return true;
         }
      }

      return false;
   }

   @Override
   public void drag(float x, float y, PhoneOS os) {
      if (this.turned != null) {
         this.turned.drag(y);
         this.hits.bump();
      }
   }

   @Override
   public void release(float x, float y, PhoneOS os) {
      if (this.turned != null) {
         this.turned.release();
         this.hits.bump();
      }
   }

   @Override
   public void scroll(float x, float y, double amount, PhoneOS os) {
      Wheel w = this.wheel();
      if (w == null) {
         this.scrollY -= (float)amount * 90.0F;
      } else {
         w.scroll(x, y, amount);
      }

      this.hits.bump();
   }

   @Override
   public boolean wantsText() {
      return this.adding && this.tab == 0;
   }

   @Override
   public boolean typed(String text, PhoneOS os) {
      if (!this.wantsText()) {
         return false;
      }

      this.search.insert(text);
      this.scrollY = 0.0F;
      return true;
   }

   @Override
   public boolean key(int key, PhoneOS os) {
      return this.wantsText() && this.search.key(key);
   }

   @Override
   public boolean back(PhoneOS os) {
      if (this.adding || this.alarm != null || this.shown != null || this.setting || this.editing) {
         this.adding = false;
         this.alarm = null;
         this.shown = null;
         this.setting = false;
         this.editing = false;
         this.hits.bump();
         return true;
      }

      return false;
   }

   @Override
   public int stateHash() {
      boolean live = this.tab == 2 && this.swRunning || this.tab == 3 && Reminders.timers().stream().anyMatch(t -> t.running);
      int h = (this.hits.revision() * 31 + this.tab) * 31 + Reminders.revision() + (this.wantsText() ? this.search.hashCode() + (int)(System.currentTimeMillis() / 530L) : 0);
      return live ? h * 31 + (int)(System.nanoTime() / (this.tab == 2 ? 16_000_000L : 50_000_000L)) : h;
   }

   @Override
   public boolean darkStatusBar() {
      return true;
   }
}
