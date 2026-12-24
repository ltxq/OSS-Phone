package dev.ossphone.os;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Alarms, timers and events of the calendar. They are looked at all the time, also while the phone is in the pocket,
 * and kept in {@code reminders.json}.
 */
public final class Reminders {
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
   private static final long RINGS_MS = 15_000L;
   public static final int NEVER = 0;
   public static final int WEEKLY = 1;
   public static final int MONTHLY = 2;
   public static final int YEARLY = 3;

   public static final class Alarm {
      public int hour = 7;
      public int minute;
      /** By the clock of the Minecraft world instead of the real one. */
      public boolean game;
      public boolean daily;
      public boolean on = true;
      public String label = "";
      long fired;

      public String time() {
         return String.format(Locale.ROOT, "%02d:%02d", this.hour, this.minute);
      }
   }

   public static final class Timer {
      public String label = "";
      public long total;
      /** When it is over (computer's clock), while it runs. */
      public long end;
      public long left;
      public boolean running;

      public long left() {
         return this.running ? Math.max(0L, this.end - System.currentTimeMillis()) : this.left;
      }

      public boolean done() {
         return this.left() == 0L;
      }
   }

   public static final class Event {
      public String title = "";
      public long day;
      /** Minutes after midnight; -1: all day. */
      public int at = -1;
      public int repeat;
      /** So many minutes before; -1: no notification. */
      public int before = 10;
      /** The day for which it was told last. */
      long told = Long.MIN_VALUE;

      public boolean on(LocalDate d) {
         LocalDate first = LocalDate.ofEpochDay(this.day);
         if (d.isBefore(first)) {
            return false;
         }

         return switch (this.repeat) {
            case WEEKLY -> d.getDayOfWeek() == first.getDayOfWeek();
            // The 31st of a month without one is its last day.
            case MONTHLY -> d.getDayOfMonth() == Math.min(first.getDayOfMonth(), d.lengthOfMonth());
            case YEARLY -> d.getMonth() == first.getMonth() && d.getDayOfMonth() == Math.min(first.getDayOfMonth(), d.lengthOfMonth());
            default -> d.equals(first);
         };
      }

      public String time() {
         return this.at < 0 ? "All day" : String.format(Locale.ROOT, "%02d:%02d", this.at / 60, this.at % 60);
      }
   }

   private static final class Book {
      List<String> cities;
      List<Alarm> alarms;
      List<Timer> timers;
      List<Event> events;
   }

   /** Where it is told: {@code loud} also when the phone is in the pocket or wants quiet. */
   public interface Teller {
      void tell(String app, String title, String body, boolean loud);
   }

   private static Book book;
   private static long gameAt;
   private static long before = -1L;
   private static String beforeIn;
   private static volatile long ringUntil;
   private static long rangAt;
   private static volatile int revision;

   private Reminders() {
   }

   private static Path file() {
      return Device.get().dataDir().resolve("reminders.json");
   }

   private static synchronized Book book() {
      if (book == null) {
         try {
            Path f = file();
            book = Files.exists(f) ? GSON.fromJson(Files.readString(f), Book.class) : null;
         } catch (IOException | RuntimeException e) {
            book = null;
         }

         if (book == null) {
            book = new Book();
         }

         book.cities = new CopyOnWriteArrayList<>(book.cities == null ? List.of("Asia/Bangkok", "Asia/Tokyo", "Europe/London", "America/New_York") : book.cities);
         book.alarms = new CopyOnWriteArrayList<>(book.alarms == null ? List.of() : book.alarms);
         book.timers = new CopyOnWriteArrayList<>(book.timers == null ? List.of() : book.timers);
         book.events = new CopyOnWriteArrayList<>(book.events == null ? List.of() : book.events);
      }

      return book;
   }

   /** Time zones on the World Clock page, in order. */
   public static List<String> cities() {
      return book().cities;
   }

   public static List<Alarm> alarms() {
      return book().alarms;
   }

   public static List<Timer> timers() {
      return book().timers;
   }

   public static List<Event> events() {
      return book().events;
   }

   /** After something in the lists was changed. */
   public static synchronized void save() {
      revision++;
      try {
         Path f = file();
         Files.createDirectories(f.getParent());
         Files.writeString(f, GSON.toJson(book()));
      } catch (IOException | RuntimeException e) {
         // Kept until the game ends, then.
      }
   }

   public static int revision() {
      return revision;
   }

   // ------------------------------------------------------------ telling

   /** The game, several times a second. */
   public static void gameTick(Teller to) {
      gameAt = System.currentTimeMillis();
      tick(to);
   }

   /** The phone while it is painted: only where no game does it (tests, the simulator). */
   static void phoneTick(Teller to) {
      if (System.currentTimeMillis() - gameAt > 5000L) {
         tick(to);
      }
   }

   private static synchronized void tick(Teller to) {
      Book b = book();
      long now = System.currentTimeMillis();
      boolean changed = false;
      for (Timer t : b.timers) {
         if (t.running && now >= t.end) {
            t.running = false;
            t.left = 0L;
            changed = true;
            ring();
            to.tell("clock", t.label.isEmpty() ? "Timer" : t.label, "Time's up!", true);
         }
      }

      LocalDateTime at = LocalDateTime.now();
      long minute = now / 60_000L;
      Device.World w = Device.get().world();
      long world = w.day() * 24000L + w.dayTicks();
      String in = Device.get().worldName() + w.dimension();
      // Another world, or its time was turned back.
      boolean known = in.equals(beforeIn) && before >= 0L && world >= before;
      for (Alarm a : b.alarms) {
         if (!a.on) {
            continue;
         }

         boolean due;
         if (a.game) {
            long ticks = Math.floorMod(a.hour * 1000L + a.minute * 1000L / 60L - 6000L, 24000L);
            // The next such time after the last look: sleeping jumps over the night.
            long next = before + Math.floorMod(ticks - before, 24000L);
            due = known && world > before && (next == before ? false : next <= world);
         } else {
            due = at.getHour() == a.hour && at.getMinute() == a.minute && a.fired != minute;
         }

         if (due) {
            a.fired = minute;
            a.on = a.daily;
            changed = true;
            ring();
            to.tell("clock", a.label.isEmpty() ? "Alarm" : a.label, a.game ? "It is " + a.time() + " in the world" : "It is " + a.time(), true);
         }
      }

      before = world;
      beforeIn = in;
      for (Event e : b.events) {
         if (e.before < 0) {
            continue;
         }

         // The one of today, or of tomorrow if it is told that early.
         LocalDate day = at.plusMinutes(e.before).toLocalDate();
         if (!e.on(day) || e.told == day.toEpochDay()) {
            continue;
         }

         LocalDateTime when = day.atTime(e.at < 0 ? LocalTime.of(9, 0) : LocalTime.of(e.at / 60, e.at % 60));
         if (!at.isBefore(when.minusMinutes(e.before)) && at.isBefore(e.at < 0 ? day.plusDays(1).atStartOfDay() : when.plusMinutes(30))) {
            e.told = day.toEpochDay();
            changed = true;
            String said = day.equals(at.toLocalDate()) ? "Today" : "Tomorrow";
            to.tell("calendar", e.title, e.at < 0 ? said : said + " at " + e.time(), false);
         }
      }

      if (changed) {
         save();
      }

      if (now < ringUntil && now - rangAt >= 900L) {
         rangAt = now;
         Device.get().sound("block.note_block.bell", 1.0F, 1.2F);
         Device.get().sound("block.note_block.bell", 0.8F, 1.6F);
      }
   }

   private static void ring() {
      ringUntil = System.currentTimeMillis() + RINGS_MS;
   }

   public static boolean ringing() {
      return System.currentTimeMillis() < ringUntil;
   }

   public static void hush() {
      ringUntil = 0L;
   }

   /** "Today", "Tomorrow" or the day. */
   public static String day(LocalDate d) {
      LocalDate now = LocalDate.now(ZoneId.systemDefault());
      return d.equals(now) ? "Today" : d.equals(now.plusDays(1)) ? "Tomorrow" : d.format(DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.ENGLISH));
   }
}
