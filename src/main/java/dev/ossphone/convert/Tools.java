package dev.ossphone.convert;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Stream;

/** Small sums with more than one number in them: volts and amperes to watts, what a machine costs, how long a file takes. */
public final class Tools {
   /**
    * @param first what stands there at the beginning
    * @param picks what can be chosen instead of written, or null
    * @param words it takes any text, not a number
    */
   public record Field(String name, String sign, String first, List<String> picks, boolean words) {
      Field(String name, String sign, String first) {
         this(name, sign, first, null, false);
      }

      Field(String name, String sign, String first, List<String> picks) {
         this(name, sign, first, picks, false);
      }

      Field(String name, String sign, String first, boolean words) {
         this(name, sign, first, null, words);
      }
   }

   public record Line(String name, String value, String sign) {
   }

   /** What was filled in, as it stands there and as numbers (NaN: empty or none), and the way. */
   public record In(String[] text, double[] n, int way) {
   }

   /**
    * @param group the subject it belongs to, the same as the units have
    * @param ways the kinds of it to choose from, or none
    * @param most only so many of the fields can be filled in, the others follow from them; 0: all of them
    * @param sum null as long as something is missing or makes no sense
    * @param note stands under the fields, or null
    */
   public record Tool(String name, String about, String group, List<String> ways, List<Field> fields, int most, Function<In, List<Line>> sum, String note) {
      /** The year is asked for, in the calendar of the way. */
      public boolean years() {
         return this.ways == Tables.YEARS;
      }

      public String first(int field, int way) {
         return Tables.first(this.fields.get(field), this.years() && way == 1);
      }
   }

   private static Function<In, List<Line>> of(BiFunction<double[], Integer, List<Line>> sum) {
      return in -> sum.apply(in.n, in.way);
   }

   private static final double ROOT = Math.sqrt(3.0);
   private static final List<String> SUPPLY = List.of("DC", "AC, 1 phase", "AC, 3 phases");

   public static final List<Tool> ALL = Stream.concat(Stream.of(
      new Tool("Volts, Amps and Watts", "Two of them give the rest", "Electricity", SUPPLY,
         List.of(new Field("Voltage", "V", "230"), new Field("Current", "A", "10"), new Field("Power", "W", ""), new Field("Resistance", "Ω", ""), new Field("Power factor", "cos φ", "1")), 2, of(Tools::ohm), "Fill in any two of them."),
      new Tool("Electricity Bill", "What a machine uses and costs", "Electricity", List.of(),
         List.of(new Field("Power", "W", "1000"), new Field("Hours a day", "h", "8"), new Field("Days", "d", "30"), new Field("Price per unit", "/kWh", "4.5")), 0, of(Tools::bill), null),
      new Tool("Voltage Drop", "What a long cable takes away", "Electricity", SUPPLY,
         List.of(new Field("Voltage", "V", "230"), new Field("Current", "A", "16"), new Field("Length, one way", "m", "30"), new Field("Cable", "mm²", "2.5"), new Field("Power factor", "cos φ", "1")), 0, of(Tools::drop), null),
      new Tool("Battery", "How long it lasts and loads", "Electricity", List.of(),
         List.of(new Field("Capacity", "mAh", "5000"), new Field("Voltage", "V", "3.7"), new Field("Used by the device", "W", "2"), new Field("Charger", "W", "20"), new Field("Efficiency", "%", "85")), 0, of(Tools::battery), null),
      new Tool("Resistor for an LED", "So that it does not burn", "Electricity", List.of(),
         List.of(new Field("Supply", "V", "5"), new Field("The LED needs", "V", "2"), new Field("Current", "mA", "20")), 0, of(Tools::led), null),
      new Tool("Two Resistors", "In a row, side by side, divider", "Electricity", List.of(),
         List.of(new Field("First", "Ω", "1000"), new Field("Second", "Ω", "2200"), new Field("Voltage", "V", "5")), 0, of(Tools::two), null),
      new Tool("Coil and Capacitor", "Filters and resonance", "Electricity", List.of(),
         List.of(new Field("Resistance", "Ω", "1000"), new Field("Capacitor", "µF", "0.1"), new Field("Coil", "mH", "10"), new Field("Frequency", "Hz", "50")), 0, of(Tools::filter), null),
      new Tool("Download Time", "How long a file takes", "Files and Internet", List.of(),
         List.of(new Field("File size", "GB", "50"), new Field("Internet speed", "Mbps", "300"), new Field("Really reached", "%", "90")), 0, of(Tools::download), null),
      new Tool("Video File Size", "By bit rate and length", "Files and Internet", List.of(),
         List.of(new Field("Bit rate", "Mbps", "12"), new Field("Length", "min", "10")), 0, of(Tools::video), null),
      new Tool("Number Bases", "Decimal, binary, hex, Roman", "Files and Internet", List.of(),
         List.of(new Field("Decimal", "10", "255", true), new Field("Hexadecimal", "16", "", true), new Field("Binary", "2", "", true), new Field("Octal", "8", "", true)), 1, Tools::bases, "Fill in any one of them.")),
      Tables.ALL.stream()).toList();

   private Tools() {
   }

   private static Line line(String name, double v, String sign) {
      return new Line(name, Shown.number(v, 6), sign);
   }

   static boolean fine(double... all) {
      for (double v : all) {
         if (!(v > 0.0) || Double.isInfinite(v)) {
            return false;
         }
      }

      return true;
   }

   private static double factor(double v) {
      return v > 0.0 && v <= 1.0 ? v : Double.NaN;
   }

   private static List<Line> ohm(double[] f, int way) {
      double v = f[0];
      double i = f[1];
      double p = f[2];
      double r = f[3];
      double phases = way == 2 ? ROOT : 1.0;
      double cos = way == 0 ? 1.0 : factor(f[4]);
      // P = V·I·k, and between two phases V = I·R·√3.
      double k = phases * cos;
      if (fine(v, i)) {
      } else if (fine(v, p)) {
         i = p / (v * k);
      } else if (fine(i, p)) {
         v = p / (i * k);
      } else if (fine(v, r)) {
         i = v / (r * phases);
      } else if (fine(i, r)) {
         v = i * r * phases;
      } else if (fine(p, r)) {
         i = Math.sqrt(p / (r * phases * k));
         v = i * r * phases;
      } else {
         return null;
      }

      p = v * i * k;
      if (!fine(v, i, p)) {
         return null;
      }

      List<Line> all = new ArrayList<>(List.of(line("Voltage", v, "V"), line("Current", i, "A"), line("Power", p, "W"), line("Resistance", v / (i * phases), "Ω")));
      if (way > 0) {
         all.add(line("Apparent power", v * i * phases, "VA"));
         all.add(line("Reactive power", v * i * phases * Math.sqrt(1.0 - cos * cos), "var"));
      }

      all.add(line("In horsepower", p / 745.6998715822702, "hp"));
      all.add(line("As heat", p * 3600.0 / 1055.05585262, "BTU/h"));
      all.add(line("Units in an hour", p / 1000.0, "kWh"));
      return all;
   }

   private static List<Line> bill(double[] f, int way) {
      if (!fine(f[0], f[1], f[2]) || !(f[3] >= 0.0) || f[1] > 24.0) {
         return null;
      }

      double day = f[0] * f[1] / 1000.0;
      return List.of(line("Units in a day", day, "kWh"), line("Units in all", day * f[2], "kWh"), line("Price of a day", day * f[3], ""), line("Price in all", day * f[2] * f[3], ""), line("Price of a year", day * 365.0 * f[3], ""));
   }

   private static List<Line> drop(double[] f, int way) {
      double cos = way == 0 ? 1.0 : factor(f[4]);
      if (!fine(f[0], f[1], f[2], f[3], cos)) {
         return null;
      }

      // There and back again; with three phases the ways back cancel out. Ω·mm²/m at 20 °C.
      double ways = way == 2 ? ROOT : 2.0;
      List<Line> all = new ArrayList<>();
      double[] metals = {0.017241, 0.028264};
      for (int m = 0; m < 2; m++) {
         double ohms = metals[m] * f[2] / f[3];
         double lost = ways * f[1] * ohms * cos;
         if (lost >= f[0]) {
            return null;
         }

         all.add(line(m == 0 ? "Copper: lost" : "Aluminum: lost", lost, "V"));
         all.add(line("Of the voltage", lost / f[0] * 100.0, "%"));
         all.add(line("Left at the end", f[0] - lost, "V"));
         all.add(line("Heat in the cable", (way == 2 ? 3.0 : 2.0) * f[1] * f[1] * ohms, "W"));
      }

      return all;
   }

   private static List<Line> battery(double[] f, int way) {
      if (!fine(f[0], f[1], f[2], f[3], f[4]) || f[4] > 100.0) {
         return null;
      }

      double wh = f[0] * f[1] / 1000.0;
      double good = f[4] / 100.0;
      return List.of(line("Energy", wh, "Wh"), new Line("Lasts", Shown.time(wh * good / f[2] * 3600.0), ""), new Line("Full again after", Shown.time(wh / good / f[3] * 3600.0), ""), line("Current while in use", f[2] / f[1], "A"));
   }

   private static final double[] E12 = {1.0, 1.2, 1.5, 1.8, 2.2, 2.7, 3.3, 3.9, 4.7, 5.6, 6.8, 8.2, 10.0};

   /** The next resistor that is really sold, not below this one. */
   static double sold(double ohms) {
      double ten = Math.pow(10.0, Math.floor(Math.log10(ohms)));
      for (double e : E12) {
         if (e * ten >= ohms * (1.0 - 1.0E-9)) {
            return e * ten;
         }
      }

      return 10.0 * ten;
   }

   private static List<Line> led(double[] f, int way) {
      if (!fine(f[0], f[1], f[2]) || f[0] <= f[1]) {
         return null;
      }

      double ohms = (f[0] - f[1]) / (f[2] / 1000.0);
      double real = sold(ohms);
      double amps = (f[0] - f[1]) / real;
      return List.of(line("Resistor", ohms, "Ω"), line("Next one sold", real, "Ω"), line("Current with it", amps * 1000.0, "mA"), line("Heat in the resistor", amps * amps * real * 1000.0, "mW"));
   }

   private static List<Line> two(double[] f, int way) {
      if (!fine(f[0], f[1], f[2])) {
         return null;
      }

      double row = f[0] + f[1];
      double side = f[0] * f[1] / row;
      return List.of(line("In a row", row, "Ω"), line("Side by side", side, "Ω"), line("Divider: over the second", f[2] * f[1] / row, "V"), line("Current in a row", f[2] / row * 1000.0, "mA"), line("Current side by side", f[2] / side * 1000.0, "mA"));
   }

   private static List<Line> filter(double[] f, int way) {
      if (!fine(f[0], f[1], f[2], f[3])) {
         return null;
      }

      double r = f[0];
      double c = f[1] / 1.0E6;
      double l = f[2] / 1000.0;
      double turns = 2.0 * Math.PI * f[3];
      return List.of(line("Time constant (RC)", r * c * 1000.0, "ms"), line("Cutoff frequency (RC)", 1.0 / (2.0 * Math.PI * r * c), "Hz"), line("Cutoff frequency (RL)", r / (2.0 * Math.PI * l), "Hz"),
         line("Resonance (LC)", 1.0 / (2.0 * Math.PI * Math.sqrt(l * c)), "Hz"), line("Reactance of the capacitor", 1.0 / (turns * c), "Ω"), line("Reactance of the coil", turns * l, "Ω"));
   }

   private static List<Line> download(double[] f, int way) {
      if (!fine(f[0], f[1], f[2]) || f[2] > 100.0) {
         return null;
      }

      double speed = f[1] * f[2] / 100.0;
      return List.of(new Line("Takes", Shown.time(f[0] * 8000.0 / speed), ""), line("Per second", speed / 8.0, "MB/s"), line("In an hour", speed / 8.0 * 3.6, "GB"), line("Shown by Windows as", f[0] * 1.0E9 / 1073741824.0, "GiB"));
   }

   private static List<Line> video(double[] f, int way) {
      if (!fine(f[0], f[1])) {
         return null;
      }

      double mb = f[0] / 8.0 * f[1] * 60.0;
      return List.of(line("File size", mb, "MB"), line("File size", mb / 1000.0, "GB"), line("In an hour", f[0] / 8.0 * 3.6, "GB"), line("On a 128 GB card", 128000.0 / (f[0] / 8.0 * 60.0), "min"));
   }

   // ------------------------------------------------------------ number bases

   private static final int[] BASE = {10, 16, 2, 8};

   /** What the field of that base says, or null. */
   public static BigInteger whole(String s, int field) {
      String n = s.replaceAll("[\\s,_]", "").replace('−', '-').toLowerCase(Locale.ROOT).replaceFirst("^(-?)(0x|#|0b|0o)", "$1");
      try {
         return n.isEmpty() || n.length() > 300 ? null : new BigInteger(n, BASE[field]);
      } catch (NumberFormatException e) {
         return null;
      }
   }

   private static List<Line> bases(In in) {
      for (int i = 0; i < BASE.length; i++) {
         if (!in.text[i].isBlank()) {
            BigInteger n = whole(in.text[i], i);
            return n == null ? null : bases(n);
         }
      }

      return null;
   }

   public static List<Line> bases(BigInteger n) {
      List<Line> all = new ArrayList<>(List.of(new Line("Decimal", n.toString(), "10"), new Line("Hexadecimal", n.toString(16).toUpperCase(Locale.ROOT), "16"), new Line("Binary", parts(n.toString(2)), "2"), new Line("Octal", n.toString(8), "8"),
         new Line("Base 36", n.toString(36).toUpperCase(Locale.ROOT), "36")));
      if (n.signum() > 0 && n.bitLength() < 13 && n.intValue() < 4000) {
         all.add(new Line("Roman", roman(n.intValue()), ""));
      }

      if (n.signum() >= 0 && n.bitLength() <= 21 && Character.isDefined(n.intValue()) && !Character.isISOControl(n.intValue()) && !(n.intValue() >= 0xD800 && n.intValue() < 0xF900)) {
         all.add(new Line("Letter", Character.toString(n.intValue()), "Unicode"));
      }

      all.add(new Line("Bits", String.valueOf(Math.max(1, n.abs().bitLength())), "bit"));
      return all;
   }

   /** 1111 0000 */
   private static String parts(String bits) {
      boolean less = bits.startsWith("-");
      String b = less ? bits.substring(1) : bits;
      b = "0".repeat((4 - b.length() % 4) % 4) + b;
      return (less ? "−" : "") + b.replaceAll("(.{4})(?=.)", "$1 ");
   }

   static String roman(int n) {
      int[] v = {1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1};
      String[] s = {"M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I"};
      StringBuilder b = new StringBuilder();
      for (int i = 0; i < v.length; i++) {
         for (; n >= v[i]; n -= v[i]) {
            b.append(s[i]);
         }
      }

      return b.toString();
   }
}
