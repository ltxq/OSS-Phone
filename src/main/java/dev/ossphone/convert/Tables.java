package dev.ossphone.convert;

import dev.ossphone.convert.Tools.Field;
import dev.ossphone.convert.Tools.In;
import dev.ossphone.convert.Tools.Line;
import dev.ossphone.convert.Tools.Tool;
import dev.ossphone.os.Lang;
import java.awt.Color;
import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.Period;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.chrono.HijrahDate;
import java.time.chrono.JapaneseDate;
import java.time.format.TextStyle;
import java.time.temporal.ChronoField;
import java.time.temporal.ChronoUnit;
import java.time.temporal.IsoFields;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What has no unit to multiply with: dates, sizes of clothes, notes, colors, and what is looked up in a table. */
final class Tables {
   static final List<String> YEARS = List.of("CE", "Buddhist Era");
   private static final List<String> WHO = List.of("Men", "Women", "Children");

   private static final String[] CITIES = {"Honolulu", "Los Angeles", "Denver", "Chicago", "New York", "São Paulo", "UTC", "London", "Paris", "Cairo", "Moscow", "Dubai", "Karachi", "Delhi", "Dhaka", "Bangkok", "Singapore", "Beijing", "Tokyo", "Sydney", "Auckland"};
   private static final String[] ZONES = {"Pacific/Honolulu", "America/Los_Angeles", "America/Denver", "America/Chicago", "America/New_York", "America/Sao_Paulo", "UTC", "Europe/London", "Europe/Paris", "Africa/Cairo", "Europe/Moscow", "Asia/Dubai", "Asia/Karachi", "Asia/Kolkata", "Asia/Dhaka", "Asia/Bangkok", "Asia/Singapore", "Asia/Shanghai", "Asia/Tokyo", "Australia/Sydney", "Pacific/Auckland"};
   private static final String[] ANIMALS = {"Rat", "Ox", "Tiger", "Rabbit", "Dragon", "Snake", "Horse", "Goat", "Monkey", "Rooster", "Dog", "Pig"};

   private static final String[] FOOD = {"Water", "Flour", "Sugar", "Brown sugar", "Icing sugar", "Butter", "Oil", "Milk", "Coconut milk", "Condensed milk", "Honey", "Rice, uncooked", "Oats", "Cocoa powder", "Cornstarch", "Salt", "Baking powder", "Fish sauce", "Soy sauce", "Peanut butter"};
   /** Grams in a US cup. */
   private static final double[] CUP = {236.6, 120.0, 200.0, 213.0, 113.0, 227.0, 218.0, 244.0, 240.0, 306.0, 340.0, 190.0, 90.0, 85.0, 128.0, 288.0, 220.0, 288.0, 255.0, 258.0};
   private static final String[] SPOONS = {"Cups", "Tablespoons", "Teaspoons", "Milliliters", "Grams"};

   private static final String[] LETTERS = {"XS", "S", "M", "L", "XL", "2XL", "3XL"};
   /** Chest, waist, Europe, USA, UK, Japan. */
   private static final String[][] MEN = {{"86–90", "72–76", "44", "34", "34", "S"}, {"90–94", "76–80", "46", "36", "36", "M"}, {"94–102", "80–88", "48–50", "38–40", "38–40", "L"}, {"102–106", "88–92", "52", "42", "42", "XL"}, {"106–114", "92–100", "54–56", "44–46", "44–46", "2XL"}, {"114–118", "100–104", "58", "48", "48", "3XL"}, {"118–122", "104–108", "60", "50", "50", "4XL"}};
   private static final String[][] WOMEN = {{"78–82", "62–66", "34", "2", "6", "7"}, {"82–86", "66–70", "36", "4", "8", "9"}, {"86–94", "70–78", "38–40", "6–8", "10–12", "11"}, {"94–98", "78–82", "42", "10", "14", "13"}, {"98–102", "82–86", "44", "12", "16", "15"}, {"102–106", "86–90", "46", "14", "18", "17"}, {"106–112", "90–96", "48", "16", "20", "19"}};

   /** Copper with PVC on a wall, two wires that carry current: mm² and amperes (IEC 60364-5-52, method C). */
   private static final double[][] CABLES = {{1.5, 19.5}, {2.5, 27.0}, {4.0, 36.0}, {6.0, 46.0}, {10.0, 63.0}, {16.0, 85.0}, {25.0, 112.0}, {35.0, 138.0}, {50.0, 168.0}, {70.0, 213.0}, {95.0, 258.0}, {120.0, 299.0}};
   /** Of steel: Rockwell C, Vickers, Brinell, MPa it stands (ASTM E140 and A370). */
   private static final double[][] STEEL = {{20.0, 238.0, 226.0, 758.0}, {25.0, 266.0, 253.0, 848.0}, {30.0, 302.0, 286.0, 951.0}, {35.0, 345.0, 327.0, 1082.0}, {40.0, 392.0, 371.0, 1248.0}, {45.0, 446.0, 421.0, 1475.0}, {50.0, 513.0, 481.0, 1758.0}, {55.0, 595.0, 560.0, 2075.0}, {60.0, 697.0, 654.0, Double.NaN}, {65.0, 832.0, 739.0, Double.NaN}};

   private static final String[] WIND = {"Calm", "Light air", "Light breeze", "Gentle breeze", "Moderate breeze", "Fresh breeze", "Strong breeze", "Near gale", "Gale", "Strong gale", "Storm", "Violent storm", "Hurricane"};
   /** m/s at which each of them begins. */
   private static final double[] FROM = {0.0, 0.3, 1.6, 3.4, 5.5, 8.0, 10.8, 13.9, 17.2, 20.8, 24.5, 28.5, 32.7};

   private static final String[] SENSORS = {"Full frame", "APS-C", "APS-C (Canon)", "Micro Four Thirds", "1 inch", "Medium format"};
   private static final double[] CROP = {1.0, 1.53, 1.61, 2.0, 2.73, 0.79};

   static final List<Tool> ALL = List.of(
      new Tool("Body Mass", "Weight for a height (BMI)", "Every Day", List.of(), List.of(new Field("Weight", "kg", "65"), new Field("Height", "cm", "170")), 0, Tables::body, "For adults. It says nothing about muscles."),

      new Tool("Calendars", "Buddhist, Japanese, Islamic", "Date and Time", YEARS, List.of(new Field("Day", "", "@day"), new Field("Month", "", "@month"), new Field("Year", "", "@year")), 0, Tables::calendars, null),
      new Tool("Days Between", "Between two dates, or an age", "Date and Time", YEARS,
         List.of(new Field("From: day", "", "1"), new Field("From: month", "", "1"), new Field("From: year", "", "@year"), new Field("To: day", "", "@day"), new Field("To: month", "", "@month"), new Field("To: year", "", "@year")), 0, Tables::between, null),
      new Tool("World Clock", "What time it is there", "Date and Time", List.of(), List.of(new Field("City", "", "@city", List.of(CITIES)), new Field("Hour", "h", "@hour"), new Field("Minute", "min", "@minute")), 0, Tables::world, null),
      new Tool("Unix Time", "Seconds since 1970", "Date and Time", List.of(), List.of(new Field("Unix time", "s", "@now")), 0, Tables::unix, null),

      new Tool("Shoe Size", "EU, US, UK and centimeters", "Sizes", WHO, List.of(new Field("System", "", "EU", List.of("EU", "US", "UK", "Foot in cm")), new Field("Size", "", "42")), 0, Tables::shoes, "Brands differ. Better measure and try them on."),
      new Tool("Clothes Size", "S, M, L in other countries", "Sizes", List.of("Men", "Women"), List.of(new Field("Size", "", "M", List.of(LETTERS))), 0, Tables::clothes, "Brands differ. Better measure and try them on."),
      new Tool("Ring Size", "By diameter or size", "Sizes", List.of(), List.of(new Field("Diameter inside", "mm", "17.3"), new Field("Around (EU, Thailand)", "mm", ""), new Field("US size", "", ""), new Field("Japanese size", "", "")), 1, Tables::ring, "Fill in any one of them."),

      new Tool("Cups to Grams", "By what is in the cup", "Kitchen", List.of(), List.of(new Field("What it is", "", "Flour", List.of(FOOD)), new Field("Measured in", "", "Cups", List.of(SPOONS)), new Field("How much", "", "1")), 0, Tables::food, "A US cup, filled loosely. Scales are more exact."),
      new Tool("Oven", "°C, °F, gas and fan", "Kitchen", List.of(), List.of(new Field("Celsius", "°C", "180"), new Field("Fahrenheit", "°F", ""), new Field("Gas mark", "", "")), 1, Tables::oven, "Fill in any one of them."),

      new Tool("Wire Gauge", "AWG, mm² and how many amps", "Electricity", List.of(), List.of(new Field("Gauge", "AWG", "14"), new Field("Area", "mm²", ""), new Field("Diameter", "mm", "")), 1, Tables::wire,
         "Fill in any one of them; 0 is 1/0, −3 is 4/0. The amps are a guide: the rules of your country count."),

      new Tool("Color Codes", "HEX, RGB, HSL and CMYK", "Colors and Pictures", List.of(), List.of(new Field("HEX", "", "#FF8020", true), new Field("RGB", "", "", true), new Field("HSL", "", "", true), new Field("CMYK", "", "", true)), 1, Tables::colors, "Fill in any one of them."),
      new Tool("Exposure", "Aperture, time and ISO", "Colors and Pictures", List.of(), List.of(new Field("Aperture", "f/", "2.8"), new Field("Shutter", "s", "1/125"), new Field("ISO", "", "100")), 0, Tables::exposure, null),
      new Tool("Focal Length", "As on a full frame camera", "Colors and Pictures", List.of(), List.of(new Field("Camera", "", "APS-C", List.of(SENSORS)), new Field("Lens", "mm", "35"), new Field("Aperture", "f/", "1.8")), 0, Tables::lens, null),

      new Tool("Musical Notes", "Notes, hertz and note blocks", "Sound and Music", List.of(), List.of(new Field("Musical note", "", "A4", true), new Field("Frequency", "Hz", ""), new Field("MIDI number", "", "")), 1, Tables::notes, "Fill in any one of them."),
      new Tool("Tempo", "BPM as milliseconds", "Sound and Music", List.of(), List.of(new Field("Tempo", "BPM", "120"), new Field("Beats in a bar", "", "4")), 0, Tables::tempo, null),

      new Tool("Steel Hardness", "Rockwell, Vickers, Brinell", "Machines and Building", List.of(), List.of(new Field("Rockwell", "HRC", "40"), new Field("Vickers", "HV", ""), new Field("Brinell", "HBW", "")), 1, Tables::steel, "Fill in any one of them. Steel from 20 to 65 HRC only."),

      new Tool("Feels Like", "Heat, damp and wind", "Weather and Nature", List.of(), List.of(new Field("Temperature", "°C", "35"), new Field("Humidity", "%", "60"), new Field("Wind", "km/h", "5")), 0, Tables::feels, null),
      new Tool("Wind Force", "Beaufort and hurricanes", "Weather and Nature", List.of(), List.of(new Field("Beaufort", "Bft", "8"), new Field("Kilometers per hour", "km/h", ""), new Field("Meters per second", "m/s", ""), new Field("Knots", "kn", "")), 1, Tables::wind, "Fill in any one of them."),
      new Tool("Earthquake", "Magnitude as energy", "Weather and Nature", List.of(), List.of(new Field("Magnitude", "Mw", "7"), new Field("Compared with", "Mw", "5")), 0, Tables::quake, null));

   private Tables() {
   }

   /** What stands in a field at the beginning. */
   static String first(Field f, boolean buddhist) {
      LocalDateTime now = LocalDateTime.now();
      return switch (f.first()) {
         case "@day" -> String.valueOf(now.getDayOfMonth());
         case "@month" -> String.valueOf(now.getMonthValue());
         case "@year" -> String.valueOf(now.getYear() + (buddhist ? 543 : 0));
         case "@hour" -> String.valueOf(now.getHour());
         case "@minute" -> String.valueOf(now.getMinute());
         case "@now" -> String.valueOf(System.currentTimeMillis() / 1000L);
         case "@city" -> {
            int i = List.of(ZONES).indexOf(ZoneId.systemDefault().getId());
            yield CITIES[i < 0 ? 6 : i];
         }
         default -> f.first();
      };
   }

   private static Line line(String name, double v, String sign) {
      return new Line(name, Shown.number(v, 6), sign);
   }

   private static double round(double v, double step) {
      return Math.round(v / step) * step;
   }

   private static boolean whole(double v) {
      return v == Math.rint(v) && Math.abs(v) < 1.0E9;
   }

   private static int pick(String[] all, String s) {
      return List.of(all).indexOf(s);
   }

   private static List<Line> body(In in) {
      double kg = in.n()[0];
      double m = in.n()[1] / 100.0;
      if (!Tools.fine(kg, m)) {
         return null;
      }

      double bmi = kg / (m * m);
      return List.of(line("Body mass index", round(bmi, 0.1), "kg/m²"), new Line("It counts as", Lang.t(bmi < 18.5 ? "Underweight" : bmi < 25.0 ? "Normal" : bmi < 30.0 ? "Overweight" : "Obese"), ""),
         new Line("Normal for this height", Shown.number(round(18.5 * m * m, 0.1), 5) + "–" + Shown.number(round(25.0 * m * m, 0.1), 5), "kg"));
   }

   // ------------------------------------------------------------ dates

   private static LocalDate date(In in, int at) {
      double d = in.n()[at];
      double m = in.n()[at + 1];
      double y = in.n()[at + 2];
      if (!whole(d) || !whole(m) || !whole(y)) {
         return null;
      }

      try {
         LocalDate date = LocalDate.of((int)y - (in.way() == 1 ? 543 : 0), (int)m, (int)d);
         return date.getYear() < 1 || date.getYear() > 9999 ? null : date;
      } catch (DateTimeException e) {
         return null;
      }
   }

   private static List<Line> calendars(In in) {
      LocalDate d = date(in, 0);
      if (d == null) {
         return null;
      }

      List<Line> all = new ArrayList<>();
      all.add(new Line("Day of the week", new Lang.Dates("EEEE").format(d), ""));
      all.add(new Line("CE", new Lang.Dates("d MMM").format(d) + " " + d.getYear(), ""));
      all.add(new Line("Buddhist Era", new Lang.Dates("d MMM").format(d) + " " + (d.getYear() + 543), ""));
      try {
         JapaneseDate j = JapaneseDate.from(d);
         all.add(new Line("Japanese year", j.getEra().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + j.get(ChronoField.YEAR_OF_ERA), ""));
      } catch (DateTimeException e) {
         // Before 1873.
      }

      try {
         HijrahDate h = HijrahDate.from(d);
         all.add(new Line("Islamic", h.get(ChronoField.DAY_OF_MONTH) + "/" + h.get(ChronoField.MONTH_OF_YEAR) + "/" + h.get(ChronoField.YEAR_OF_ERA), "AH"));
      } catch (DateTimeException e) {
         // Its table is only known for some centuries.
      }

      if (d.getYear() > 1911) {
         all.add(line("Taiwan", d.getYear() - 1911, "ROC"));
      }

      all.add(new Line("Animal of the year", Lang.t(ANIMALS[Math.floorMod(d.getYear() - 4, 12)]), ""));
      all.add(new Line("Day of the year", d.getDayOfYear() + " / " + d.lengthOfYear(), ""));
      all.add(new Line("Week", String.valueOf(d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)), "ISO"));
      all.add(new Line("Unix time", String.valueOf(d.atStartOfDay(ZoneOffset.UTC).toEpochSecond()), "UTC"));
      return all;
   }

   private static List<Line> between(In in) {
      LocalDate a = date(in, 0);
      LocalDate b = date(in, 3);
      if (a == null || b == null) {
         return null;
      } else if (a.isAfter(b)) {
         LocalDate c = a;
         a = b;
         b = c;
      }

      long days = ChronoUnit.DAYS.between(a, b);
      Period p = Period.between(a, b);
      long work = days / 7L * 5L;
      for (LocalDate d = a.plusDays(days / 7L * 7L); d.isBefore(b); d = d.plusDays(1L)) {
         work += d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY ? 0L : 1L;
      }

      return List.of(line("Days", days, "d"), line("Years", p.getYears(), "yr"), line("and months", p.getMonths(), "mo"), line("and days", p.getDays(), "d"), new Line("Weeks and days", days / 7L + " + " + days % 7L, ""), line("Monday to Friday", work, "d"), line("Hours", days * 24.0, "h"));
   }

   private static List<Line> world(In in) {
      int from = pick(CITIES, in.text()[0]);
      double h = in.n()[1];
      double m = in.n()[2];
      if (from < 0 || !whole(h) || !whole(m) || h < 0.0 || h > 23.0 || m < 0.0 || m > 59.0) {
         return null;
      }

      ZoneId here = ZoneId.of(ZONES[from]);
      ZonedDateTime at = ZonedDateTime.of(LocalDate.now(here), LocalTime.of((int)h, (int)m), here);
      List<Line> all = new ArrayList<>();
      for (int i = 0; i < CITIES.length; i++) {
         if (i != from) {
            ZonedDateTime there = at.withZoneSameInstant(ZoneId.of(ZONES[i]));
            long off = ChronoUnit.DAYS.between(at.toLocalDate(), there.toLocalDate());
            all.add(new Line(CITIES[i], String.format(Locale.ROOT, "%02d:%02d", there.getHour(), there.getMinute()), off == 0L ? "" : off > 0L ? "+1 d" : "−1 d"));
         }
      }

      return all;
   }

   private static List<Line> unix(In in) {
      double s = in.n()[0];
      if (!(Math.abs(s) < 2.5E14)) {
         return null;
      }

      // So large only with milliseconds.
      boolean ms = Math.abs(s) >= 1.0E11;
      Instant at = Instant.ofEpochMilli((long)(ms ? s : s * 1000.0));
      ZonedDateTime here = at.atZone(ZoneId.systemDefault());
      ZonedDateTime utc = at.atZone(ZoneOffset.UTC);
      List<Line> all = new ArrayList<>();
      for (ZonedDateTime z : new ZonedDateTime[]{here, utc}) {
         all.add(new Line(z == here ? "Date here" : "Date in UTC", new Lang.Dates("d MMM").format(z.toLocalDate()) + " " + z.getYear(), ""));
         all.add(new Line(z == here ? "Time here" : "Time in UTC", String.format(Locale.ROOT, "%02d:%02d:%02d", z.getHour(), z.getMinute(), z.getSecond()), ""));
      }

      all.add(new Line("Milliseconds", String.valueOf(at.toEpochMilli()), "ms"));
      all.add(new Line("From now", Shown.time(Math.abs(System.currentTimeMillis() - at.toEpochMilli()) / 1000.0), ""));
      return all;
   }

   // ------------------------------------------------------------ sizes

   private static final double BARLEYCORN = 2.54 / 3.0;

   /** The shoe is made over a last 1.5 cm longer than the foot; a size is a barleycorn (UK, US) or 2/3 cm (EU). */
   private static List<Line> shoes(In in) {
      double size = in.n()[1];
      boolean kid = in.way() == 2;
      double zero = kid ? 12.0 : 25.0;
      double more = in.way() == 1 ? 2.0 : 1.0;
      double last = switch (in.text()[0]) {
         case "EU" -> size / 1.5;
         case "UK" -> (size + zero) * BARLEYCORN;
         case "US" -> (size - more + zero) * BARLEYCORN;
         default -> size + 1.5;
      };
      double foot = last - 1.5;
      if (!(size > 0.0) || !(foot >= 8.0 && foot <= 35.0)) {
         return null;
      }

      double uk = last / BARLEYCORN - zero;
      return List.of(line("EU, Thailand", round(last * 1.5, 0.5), "EU"), child("US", uk + more, kid), child("UK", uk, kid), line("Japan, foot", round(foot, 0.5), "cm"), line("Foot", round(foot / 2.54, 0.1), "in"));
   }

   /** After 13½ for children it begins at 1 again. */
   private static Line child(String name, double size, boolean kid) {
      double s = round(size, 0.5);
      return kid && s > 13.5 ? line(name, s - 13.0, name) : line(name, s, name);
   }

   private static List<Line> clothes(In in) {
      int i = pick(LETTERS, in.text()[0]);
      if (i < 0) {
         return null;
      }

      String[] r = (in.way() == 0 ? MEN : WOMEN)[i];
      return List.of(new Line("Chest", r[0], "cm"), new Line("Waist", r[1], "cm"), new Line("Europe", r[2], "EU"), new Line("USA", r[3], "US"), new Line("United Kingdom", r[4], "UK"), new Line("Japan", r[5], "JP"));
   }

   private static List<Line> ring(In in) {
      double[] f = in.n();
      double d = !Double.isNaN(f[0]) ? f[0] : !Double.isNaN(f[1]) ? f[1] / Math.PI : !Double.isNaN(f[2]) ? 11.63 + 0.8128 * f[2] : 13.0 + (f[3] - 1.0) / 3.0;
      if (!(d >= 11.0 && d <= 26.0)) {
         return null;
      }

      double around = d * Math.PI;
      List<Line> all = new ArrayList<>(List.of(line("Diameter inside", round(d, 0.01), "mm"), line("Around (EU, Thailand)", round(around, 0.1), "mm"), line("US size", Math.max(0.0, round((d - 11.63) / 0.8128, 0.25)), "US"), line("Japanese size", Math.max(1.0, Math.round((d - 13.0) * 3.0 + 1.0)), "JP")));
      long uk = Math.round((around - 37.8) / 1.25);
      if (uk >= 0L && uk < 26L) {
         all.add(new Line("UK size", String.valueOf((char)('A' + uk)), "UK"));
      }

      return all;
   }

   // ------------------------------------------------------------ kitchen

   private static List<Line> food(In in) {
      int what = pick(FOOD, in.text()[0]);
      int how = pick(SPOONS, in.text()[1]);
      double v = in.n()[2];
      if (what < 0 || how < 0 || !Tools.fine(v)) {
         return null;
      }

      double[] cups = {1.0, 1.0 / 16.0, 1.0 / 48.0, 1.0 / 236.588, 1.0 / CUP[what]};
      double c = v * cups[how];
      double grams = c * CUP[what];
      return List.of(new Line("Grams", Shown.number(grams, 4), "g"), new Line("Ounces", Shown.number(grams / 28.349523, 3), "oz"), new Line("Cups", Shown.number(c, 3), "cup"), new Line("Tablespoons", Shown.number(c * 16.0, 3), "tbsp"), new Line("Teaspoons", Shown.number(c * 48.0, 3), "tsp"), new Line("Milliliters", Shown.number(c * 236.588, 4), "mL"));
   }

   private static List<Line> oven(In in) {
      double[] f = in.n();
      double c = !Double.isNaN(f[0]) ? f[0] : ((!Double.isNaN(f[1]) ? f[1] : 250.0 + 25.0 * f[2]) - 32.0) / 1.8;
      if (!(c >= 50.0 && c <= 500.0)) {
         return null;
      }

      double far = c * 1.8 + 32.0;
      List<Line> all = new ArrayList<>(List.of(line("Celsius", Math.round(c), "°C"), line("With a fan", Math.round(c - 20.0), "°C"), line("Fahrenheit", Math.round(far), "°F")));
      long gas = Math.round((far - 250.0) / 25.0);
      if (gas >= 1L && gas <= 10L) {
         all.add(line("Gas mark", gas, ""));
      }

      return all;
   }

   // ------------------------------------------------------------ wires and steel

   private static List<Line> wire(In in) {
      double[] f = in.n();
      double d = !Double.isNaN(f[0]) ? 0.127 * Math.pow(92.0, (36.0 - f[0]) / 39.0) : !Double.isNaN(f[1]) ? Math.sqrt(f[1] * 4.0 / Math.PI) : f[2];
      if (!(d > 0.01 && d < 40.0)) {
         return null;
      }

      double area = d * d * Math.PI / 4.0;
      long gauge = Math.round(36.0 - 39.0 * Math.log(d / 0.127) / Math.log(92.0));
      List<Line> all = new ArrayList<>(List.of(new Line("Nearest gauge", gauge < -3L ? "> 4/0" : gauge < 1L ? 1L - gauge + "/0" : String.valueOf(gauge), "AWG"), new Line("Area", Shown.number(area, 4), "mm²"), new Line("Diameter", Shown.number(d, 4), "mm"), new Line("Copper", Shown.number(17.241 / area, 4), "Ω/km")));
      double[] below = null;
      for (double[] c : CABLES) {
         if (c[0] <= area * 1.001) {
            below = c;
         }
      }

      if (below != null && area < 150.0) {
         all.add(line("Metric cable, not larger", below[0], "mm²"));
         all.add(line("That one carries about", below[1], "A"));
      }

      return all;
   }

   private static List<Line> steel(In in) {
      int by = !Double.isNaN(in.n()[0]) ? 0 : !Double.isNaN(in.n()[1]) ? 1 : 2;
      double v = in.n()[by];
      for (int i = 0; i + 1 < STEEL.length; i++) {
         double[] a = STEEL[i];
         double[] b = STEEL[i + 1];
         if (v >= a[by] && v <= b[by]) {
            double t = (v - a[by]) / (b[by] - a[by]);
            List<Line> all = new ArrayList<>(List.of(line("Rockwell", round(a[0] + (b[0] - a[0]) * t, 0.1), "HRC"), line("Vickers", Math.round(a[1] + (b[1] - a[1]) * t), "HV"), line("Brinell", Math.round(a[2] + (b[2] - a[2]) * t), "HBW")));
            double pull = t == 0.0 ? a[3] : a[3] + (b[3] - a[3]) * t;
            if (!Double.isNaN(pull)) {
               all.add(line("Tensile strength", round(pull, 10.0), "MPa"));
            }

            return all;
         }
      }

      return null;
   }

   // ------------------------------------------------------------ colors and cameras

   /** The numbers in a text: "rgb(255, 128, 32)". */
   private static double[] numbers(String s, int count) {
      Matcher m = Pattern.compile("\\d+(\\.\\d+)?").matcher(s);
      double[] n = new double[count];
      for (int i = 0; i < count; i++) {
         if (!m.find()) {
            return null;
         }

         n[i] = Double.parseDouble(m.group());
      }

      return m.find() ? null : n;
   }

   private static Color color(String[] t) {
      if (!t[0].isBlank()) {
         String h = t[0].strip().replaceFirst("^(#|0x)", "");
         if (h.matches("[0-9a-fA-F]{3}")) {
            h = h.replaceAll("(.)", "$1$1");
         }

         return h.matches("[0-9a-fA-F]{6}") ? new Color(Integer.parseInt(h, 16)) : null;
      } else if (!t[1].isBlank()) {
         double[] n = numbers(t[1], 3);
         return n == null || n[0] > 255.0 || n[1] > 255.0 || n[2] > 255.0 ? null : new Color((int)Math.round(n[0]), (int)Math.round(n[1]), (int)Math.round(n[2]));
      } else if (!t[2].isBlank()) {
         double[] n = numbers(t[2], 3);
         if (n == null || n[0] > 360.0 || n[1] > 100.0 || n[2] > 100.0) {
            return null;
         }

         double l = n[2] / 100.0;
         double a = n[1] / 100.0 * Math.min(l, 1.0 - l);
         int[] c = new int[3];
         for (int i = 0; i < 3; i++) {
            double k = (new double[]{0.0, 8.0, 4.0}[i] + n[0] / 30.0) % 12.0;
            c[i] = (int)Math.round(255.0 * (l - a * Math.max(-1.0, Math.min(Math.min(k - 3.0, 9.0 - k), 1.0))));
         }

         return new Color(c[0], c[1], c[2]);
      }

      double[] n = numbers(t[3], 4);
      if (n == null || n[0] > 100.0 || n[1] > 100.0 || n[2] > 100.0 || n[3] > 100.0) {
         return null;
      }

      double k = 1.0 - n[3] / 100.0;
      return new Color((int)Math.round(255.0 * k * (1.0 - n[0] / 100.0)), (int)Math.round(255.0 * k * (1.0 - n[1] / 100.0)), (int)Math.round(255.0 * k * (1.0 - n[2] / 100.0)));
   }

   private static double light(int c) {
      double v = c / 255.0;
      return v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
   }

   private static List<Line> colors(In in) {
      Color c = color(in.text());
      if (c == null) {
         return null;
      }

      double r = c.getRed() / 255.0;
      double g = c.getGreen() / 255.0;
      double b = c.getBlue() / 255.0;
      double max = Math.max(r, Math.max(g, b));
      double min = Math.min(r, Math.min(g, b));
      double by = max - min;
      double hue = by == 0.0 ? 0.0 : max == r ? (g - b) / by % 6.0 : max == g ? (b - r) / by + 2.0 : (r - g) / by + 4.0;
      long h = Math.floorMod(Math.round(hue * 60.0), 360L);
      double l = (max + min) / 2.0;
      double s = by == 0.0 ? 0.0 : by / (1.0 - Math.abs(2.0 * l - 1.0));
      double bright = 0.2126 * light(c.getRed()) + 0.7152 * light(c.getGreen()) + 0.0722 * light(c.getBlue());
      double k = max == 0.0 ? 1.0 : max;
      return List.of(new Line("HEX", String.format("#%06X", c.getRGB() & 0xFFFFFF), ""), new Line("RGB", c.getRed() + ", " + c.getGreen() + ", " + c.getBlue(), ""), new Line("HSL", h + "°, " + percent(s) + ", " + percent(l), ""), new Line("HSV", h + "°, " + percent(max == 0.0 ? 0.0 : by / max) + ", " + percent(max), ""),
         new Line("CMYK", percent(max == 0.0 ? 0.0 : (k - r) / k) + ", " + percent(max == 0.0 ? 0.0 : (k - g) / k) + ", " + percent(max == 0.0 ? 0.0 : (k - b) / k) + ", " + percent(1.0 - max), ""), line("As one number", c.getRGB() & 0xFFFFFF, ""),
         line("Contrast with white", round(1.05 / (bright + 0.05), 0.01), ": 1"), line("Contrast with black", round((bright + 0.05) / 0.05, 0.01), ": 1"));
   }

   private static String percent(double v) {
      return Math.round(v * 100.0) + "%";
   }

   private static String shutter(double s) {
      return s >= 0.4 ? Shown.number(s, 2) : "1/" + Shown.number(1.0 / s, 2);
   }

   private static List<Line> exposure(In in) {
      double f = in.n()[0];
      double t = in.n()[1];
      double iso = in.n()[2];
      if (!Tools.fine(f, t, iso)) {
         return null;
      }

      double ev = Math.log(f * f / t * 100.0 / iso) / Math.log(2.0);
      List<Line> all = new ArrayList<>(List.of(line("Exposure value", round(ev, 0.1), "EV 100"), new Line("Right for about", Shown.number(2.5 * Math.pow(2.0, ev), 3), "lx")));
      for (double stop : new double[]{1.4, 2.0, 2.8, 4.0, 5.6, 8.0, 11.0, 16.0}) {
         all.add(new Line("f/" + Shown.plain(stop), shutter(t * stop * stop / (f * f)), "s"));
      }

      return all;
   }

   private static List<Line> lens(In in) {
      int i = pick(SENSORS, in.text()[0]);
      double mm = in.n()[1];
      double f = in.n()[2];
      if (i < 0 || !Tools.fine(mm, f)) {
         return null;
      }

      double full = mm * CROP[i];
      return List.of(new Line("Looks like", Shown.number(full, 3), "mm"), new Line("Blur like", Shown.number(f * CROP[i], 2), "f/"), line("Crop factor", CROP[i], "×"), line("Angle, corner to corner", round(Math.toDegrees(2.0 * Math.atan(43.27 / (2.0 * full))), 0.1), "°"));
   }

   // ------------------------------------------------------------ music

   private static final String[] NOTES = {"C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"};

   private static List<Line> notes(In in) {
      double midi;
      if (!in.text()[0].isBlank()) {
         Matcher m = Pattern.compile("([A-Ga-g])([#♯b♭]?)\\s*(-?\\d)").matcher(in.text()[0].strip());
         if (!m.matches()) {
            return null;
         }

         midi = pick(NOTES, m.group(1).toUpperCase(Locale.ROOT)) + (m.group(2).isEmpty() ? 0 : "#♯".contains(m.group(2)) ? 1 : -1) + 12 * (Integer.parseInt(m.group(3)) + 1);
      } else {
         midi = Double.isNaN(in.n()[1]) ? in.n()[2] : 69.0 + 12.0 * Math.log(in.n()[1] / 440.0) / Math.log(2.0);
      }

      if (!(midi >= -12.0 && midi <= 150.0)) {
         return null;
      }

      int near = (int)Math.round(midi);
      double hz = 440.0 * Math.pow(2.0, (midi - 69.0) / 12.0);
      List<Line> all = new ArrayList<>(List.of(new Line("Nearest note", NOTES[Math.floorMod(near, 12)] + (Math.floorDiv(near, 12) - 1), ""), line("Off by", Math.round((midi - near) * 100.0), "cent"), line("Frequency", hz, "Hz"), line("MIDI number", near, ""), line("One swing", 1000.0 / hz, "ms"), line("Wave in the air", 343.0 / hz, "m")));
      if (near >= 54 && near <= 78) {
         all.add(line("Note block: clicks", near - 54, "×"));
      }

      return all;
   }

   private static List<Line> tempo(In in) {
      double bpm = in.n()[0];
      if (!Tools.fine(bpm, in.n()[1])) {
         return null;
      }

      double beat = 60000.0 / bpm;
      return List.of(line("Quarter note", beat, "ms"), line("Half note", beat * 2.0, "ms"), line("Eighth note", beat / 2.0, "ms"), line("Sixteenth note", beat / 4.0, "ms"), line("Eighth, dotted", beat * 0.75, "ms"), line("Eighth, triplet", beat / 3.0, "ms"), line("One bar", beat * in.n()[1], "ms"), line("Beats per second", bpm / 60.0, "Hz"), line("Redstone ticks in a beat", beat / 100.0, "rt"));
   }

   // ------------------------------------------------------------ weather

   private static List<Line> feels(In in) {
      double t = in.n()[0];
      double damp = in.n()[1];
      double wind = in.n()[2];
      if (!(t >= -90.0 && t <= 60.0) || !(damp > 0.0 && damp <= 100.0) || !(wind >= 0.0 && wind < 500.0)) {
         return null;
      }

      double feels = t;
      double f = t * 1.8 + 32.0;
      if (f >= 80.0 && damp >= 40.0) {
         // The heat index of the US weather service.
         feels = (-42.379 + 2.04901523 * f + 10.14333127 * damp - 0.22475541 * f * damp - 0.00683783 * f * f - 0.05481717 * damp * damp + 0.00122874 * f * f * damp + 0.00085282 * f * damp * damp - 0.00000199 * f * f * damp * damp - 32.0) / 1.8;
      } else if (t <= 10.0 && wind > 4.8) {
         double w = Math.pow(wind, 0.16);
         feels = 13.12 + 0.6215 * t - 11.37 * w + 0.3965 * t * w;
      }

      double g = Math.log(damp / 100.0) + 17.625 * t / (243.04 + t);
      double water = 6.112 * Math.exp(17.625 * t / (243.04 + t)) * damp / 100.0;
      List<Line> all = new ArrayList<>(List.of(line("Feels like", round(feels, 0.1), "°C"), line("Feels like", round(feels * 1.8 + 32.0, 0.1), "°F"), line("Dew point", round(243.04 * g / (17.625 - g), 0.1), "°C"), line("Water in the air", round(216.7 * water / (273.15 + t), 0.1), "g/m³")));
      if (feels >= 27.0) {
         all.add(new Line("In this heat", Lang.t(feels < 32.0 ? "Take breaks" : feels < 41.0 ? "Drink a lot" : feels < 54.0 ? "Danger" : "Great danger"), ""));
      }

      return all;
   }

   private static List<Line> wind(In in) {
      double[] f = in.n();
      double v = !Double.isNaN(f[0]) ? 0.836 * Math.pow(f[0], 1.5) : !Double.isNaN(f[1]) ? f[1] / 3.6 : !Double.isNaN(f[2]) ? f[2] : f[3] * 1852.0 / 3600.0;
      if (!(v >= 0.0 && v < 200.0) || f[0] > 12.0) {
         return null;
      }

      int force = 0;
      while (force < 12 && v >= FROM[force + 1]) {
         force++;
      }

      force = Double.isNaN(f[0]) ? force : (int)Math.round(f[0]);
      List<Line> all = new ArrayList<>(List.of(line("Beaufort", force, "Bft"), new Line("It is called", Lang.t(WIND[force]), ""), new Line("Kilometers per hour", Shown.number(v * 3.6, 3), "km/h"), new Line("Meters per second", Shown.number(v, 3), "m/s"), new Line("Knots", Shown.number(v * 3600.0 / 1852.0, 3), "kn")));
      if (v >= 33.0) {
         all.add(line("Hurricane category", v < 43.0 ? 1 : v < 50.0 ? 2 : v < 58.0 ? 3 : v < 70.0 ? 4 : 5, ""));
      }

      return all;
   }

   private static List<Line> quake(In in) {
      double a = in.n()[0];
      double b = in.n()[1];
      if (!(a >= -3.0 && a <= 12.0) || !(b >= -3.0 && b <= 12.0)) {
         return null;
      }

      double joules = Math.pow(10.0, 1.5 * a + 4.8);
      return List.of(new Line("Energy", Shown.number(joules, 3), "J"), new Line("Like TNT", Shown.number(joules / 4.184E9, 3), "t"), new Line("Ground moves", Shown.number(Math.pow(10.0, a - b), 3), "×"), new Line("Energy against the other", Shown.number(Math.pow(10.0, 1.5 * (a - b)), 3), "×"));
   }
}
