package dev.pocketphone.os.apps;

import dev.pocketphone.os.Device;
import dev.pocketphone.os.Hits;
import dev.pocketphone.os.Icons;
import dev.pocketphone.os.PhoneApp;
import dev.pocketphone.os.PhoneOS;
import dev.pocketphone.os.Ui;
import java.awt.BasicStroke;
import java.awt.Color;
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

/** World clock, stopwatch with laps, and a countdown timer. */
public final class ClockApp implements PhoneApp {
   private static final String[] TABS = {"World Clock", "Stopwatch", "Timers"};
   private static final Icons.Glyph[] TAB_ICONS = {Icons.GLOBE, Icons.STOPWATCH, Icons.TIMER};
   private static final String[][] CITIES = {{"Bangkok", "Asia/Bangkok"}, {"Tokyo", "Asia/Tokyo"}, {"London", "Europe/London"}, {"New York", "America/New_York"}};
   private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH);
   private static final Color GREEN_BG = new Color(10, 42, 18);
   private static final Color RED_BG = new Color(52, 14, 12);
   private static final Color ORANGE_BG = new Color(52, 32, 8);
   private static final Color GRAY_BG = new Color(51, 51, 53);
   private final Hits hits = new Hits();
   private int tab = 1;
   // Stopwatch.
   private long swStart;
   private long swElapsed;
   private boolean swRunning;
   private final List<Long> laps = new ArrayList<>();
   private long lapMark;
   // Timer.
   private int pickH = 0;
   private int pickM = 5;
   private int pickS = 0;
   private long timerTotal;
   private long timerLeftAtPause;
   private long timerEnd;
   private boolean timerActive;
   private boolean timerRunning;

   @Override
   public void render(Graphics2D g, float mx, float my, PhoneOS os) {
      this.hits.clear();
      g.setColor(Color.BLACK);
      g.fillRect(0, 0, PhoneOS.W, PhoneOS.H);
      switch (this.tab) {
         case 0 -> this.world(g, os);
         case 2 -> this.timer(g, os, mx, my);
         default -> this.stopwatch(g, os);
      }

      Ui.tabBar(g, os, TABS, TAB_ICONS, this.tab, Ui.ORANGE, true);

      for (int i = 0; i < TABS.length; i++) {
         int index = i;
         this.hits.add((float)PhoneOS.W / TABS.length * i, 958.0F, (float)PhoneOS.W / TABS.length, 82.0F, () -> this.tab = index);
      }
   }

   // ------------------------------------------------------------------ world clock

   private void world(Graphics2D g, PhoneOS os) {
      Ui.text(g, os.fonts.regular(22.0F), Ui.ORANGE, "Edit", Ui.MARGIN, 102.0F);
      Ui.largeTitle(g, os, "World Clock", 160.0F, Color.WHITE);
      ZonedDateTime local = ZonedDateTime.now();
      float y = 186.0F;
      Device.World w = Device.get().world();
      this.cityRow(g, os, y, "This World", "Day " + w.day() + ", " + w.biome(), w.clock());
      y += 116.0F;

      for (String[] city : CITIES) {
         ZonedDateTime t = ZonedDateTime.now(ZoneId.of(city[1]));
         long hours = (t.getOffset().getTotalSeconds() - local.getOffset().getTotalSeconds()) / 3600L;
         LocalDate day = t.toLocalDate();
         String when = day.isEqual(local.toLocalDate()) ? "Today" : (day.isAfter(local.toLocalDate()) ? "Tomorrow" : "Yesterday");
         this.cityRow(g, os, y, city[0], when + ", " + (hours >= 0 ? "+" : "") + hours + "HRS", t.format(HM));
         y += 116.0F;
      }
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

   private boolean timerNotified;

   @Override
   public void background(PhoneOS os) {
      if (this.timerActive && this.timerRunning && this.timerLeft() == 0L) {
         if (!this.timerNotified) {
            this.timerNotified = true;
            os.notify("clock", "Timer", "Time's up!");
         }
      } else {
         this.timerNotified = false;
      }
   }

   private long timerLeft() {
      if (!this.timerActive) {
         return 0L;
      } else {
         return this.timerRunning ? Math.max(0L, this.timerEnd - System.nanoTime()) : this.timerLeftAtPause;
      }
   }

   private void timer(Graphics2D g, PhoneOS os, float mx, float my) {
      float by = 620.0F;
      if (!this.timerActive) {
         // Three columns: hours, minutes, seconds. Scroll or click the arrows to change.
         g.setColor(new Color(40, 40, 42));
         g.fill(Ui.round(Ui.MARGIN, 300.0F, PhoneOS.W - Ui.MARGIN * 2.0F, 64.0F, 12.0F));
         String[] units = {"hours", "min", "sec"};
         int[] values = {this.pickH, this.pickM, this.pickS};
         int[] max = {23, 59, 59};

         for (int c = 0; c < 3; c++) {
            float cx = 110.0F + c * 146.0F;

            for (int d = -2; d <= 2; d++) {
               int v = Math.floorMod(values[c] + d, max[c] + 1);
               int alpha = d == 0 ? 255 : (Math.abs(d) == 1 ? 120 : 50);
               Ui.right(g, os.fonts.regular(d == 0 ? 36.0F : 30.0F), new Color(255, 255, 255, alpha), String.valueOf(v), cx + 10.0F, 344.0F + d * 66.0F);
            }

            Ui.text(g, os.fonts.semibold(20.0F), Color.WHITE, units[c], cx + 18.0F, 342.0F);
            int col = c;
            this.hits.add(cx - 60.0F, 160.0F, 140.0F, 140.0F, () -> this.adjust(col, -1));
            this.hits.add(cx - 60.0F, 364.0F, 140.0F, 140.0F, () -> this.adjust(col, 1));
         }

         Ui.circleButton(g, os, 92.0F, by, 54.0F, GRAY_BG, new Color(150, 150, 152), "Cancel");
         Ui.circleButton(g, os, PhoneOS.W - 92.0F, by, 54.0F, GREEN_BG, new Color(48, 209, 88), "Start");
         this.hits.add(PhoneOS.W - 146.0F, by - 54.0F, 108.0F, 108.0F, this::startTimer);
      } else {
         long left = this.timerLeft();
         if (left == 0L && this.timerRunning) {
            this.timerRunning = false;
            this.timerLeftAtPause = 0L;
         }

         float cx = PhoneOS.W * 0.5F;
         float cy = 340.0F;
         float r = 190.0F;
         g.setStroke(new BasicStroke(10.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
         g.setColor(new Color(50, 50, 52));
         g.draw(new Ellipse2D.Float(cx - r, cy - r, r * 2.0F, r * 2.0F));
         g.setColor(Ui.ORANGE);
         float frac = this.timerTotal == 0L ? 0.0F : (float)left / this.timerTotal;
         g.draw(new Arc2D.Float(cx - r, cy - r, r * 2.0F, r * 2.0F, 90.0F, 360.0F * frac, Arc2D.OPEN));
         long s = (left + 999_999_999L) / 1_000_000_000L;
         String text = s >= 3600L ? String.format("%d:%02d:%02d", s / 3600L, s / 60L % 60L, s % 60L) : String.format("%02d:%02d", s / 60L, s % 60L);
         Ui.center(g, os.fonts.light(s >= 3600L ? 70.0F : 92.0F), Color.WHITE, left == 0L ? "Done" : text, cx, cy + 30.0F);
         Ui.circleButton(g, os, 92.0F, by, 54.0F, GRAY_BG, Color.WHITE, "Cancel");
         boolean done = left == 0L;
         Ui.circleButton(g, os, PhoneOS.W - 92.0F, by, 54.0F, this.timerRunning ? ORANGE_BG : GREEN_BG,
            this.timerRunning ? Ui.ORANGE : new Color(48, 209, 88), done ? "Again" : (this.timerRunning ? "Pause" : "Resume"));
         this.hits.add(38.0F, by - 54.0F, 108.0F, 108.0F, () -> this.timerActive = false);
         this.hits.add(PhoneOS.W - 146.0F, by - 54.0F, 108.0F, 108.0F, done ? this::startTimer : this::pauseTimer);
      }
   }

   private void adjust(int column, int delta) {
      switch (column) {
         case 0 -> this.pickH = Math.floorMod(this.pickH + delta, 24);
         case 1 -> this.pickM = Math.floorMod(this.pickM + delta, 60);
         default -> this.pickS = Math.floorMod(this.pickS + delta, 60);
      }
   }

   private void startTimer() {
      long total = (this.pickH * 3600L + this.pickM * 60L + this.pickS) * 1_000_000_000L;
      if (total > 0L) {
         this.timerTotal = total;
         this.timerEnd = System.nanoTime() + total;
         this.timerActive = true;
         this.timerRunning = true;
      }
   }

   private void pauseTimer() {
      if (this.timerRunning) {
         this.timerLeftAtPause = this.timerLeft();
         this.timerRunning = false;
      } else {
         this.timerEnd = System.nanoTime() + this.timerLeftAtPause;
         this.timerRunning = true;
      }
   }

   @Override
   public boolean press(float x, float y, PhoneOS os) {
      this.hits.press(x, y);
      return false;
   }

   @Override
   public void scroll(float x, float y, double amount, PhoneOS os) {
      if (this.tab == 2 && !this.timerActive && y > 160.0F && y < 504.0F) {
         int col = x < 183.0F ? 0 : (x < 329.0F ? 1 : 2);
         this.adjust(col, amount > 0.0 ? -1 : 1);
         this.hits.bump();
      }
   }

   @Override
   public int stateHash() {
      boolean live = this.tab == 1 && this.swRunning || this.tab == 2 && this.timerRunning;
      int h = this.hits.revision() * 31 + this.tab;
      return live ? h * 31 + (int)(System.nanoTime() / 16_000_000L) : h;
   }

   @Override
   public boolean darkStatusBar() {
      return true;
   }
}
