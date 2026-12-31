package dev.ossphone.convert;

import dev.ossphone.os.Apps;
import dev.ossphone.os.Device;
import dev.ossphone.os.Keys;
import dev.ossphone.os.Lang;
import dev.ossphone.os.PhoneApp;
import dev.ossphone.os.PhoneOS;
import dev.ossphone.os.Ui;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.imageio.ImageIO;

/** The converter against numbers from elsewhere, and its pages. With a folder and a language: pictures of them. */
public final class ConvertChecks {
   private static boolean bad;
   private static Path shots;

   private static void check(String what, boolean ok) {
      System.out.println((ok ? "PASS " : "FAIL ") + what);
      bad |= !ok;
   }

   private static void is(String kind, double v, String from, String to, double want) {
      Units.Kind k = Units.kind(kind);
      double got = Units.convert(v, k.unit(from), k.unit(to));
      check(v + " " + from + " = " + want + " " + to + (Math.abs(got - want) <= Math.abs(want) * 1.0E-5 ? "" : ", not " + got), Math.abs(got - want) <= Math.abs(want) * 1.0E-5);
   }

   private static String asked(String s) {
      Units.Asked a = Units.read(s);
      return a == null ? "-" : Shown.plain(a.value()) + a.from().sign + ">" + (a.to() == null ? "" : a.to().sign);
   }

   private static double of(String tool, int way, String line, double... f) {
      Tools.Tool t = Tools.ALL.stream().filter(x -> x.name().equals(tool)).findFirst().orElseThrow();
      List<Tools.Line> all = t.sum().apply(new Tools.In(new String[f.length], f, way));
      return all == null ? Double.NaN : all.stream().filter(l -> l.name().equals(line)).mapToDouble(l -> Units.value(l.value())).findFirst().orElseThrow();
   }

   /** The fields as they are written; what stands in that line, or null. */
   private static String said(String tool, int way, String line, String... text) {
      Tools.Tool t = Tools.ALL.stream().filter(x -> x.name().equals(tool)).findFirst().orElseThrow();
      double[] n = new double[text.length];
      for (int i = 0; i < n.length; i++) {
         n[i] = text[i].isEmpty() ? Double.NaN : Units.value(text[i]);
      }

      List<Tools.Line> all = t.sum().apply(new Tools.In(text, n, way));
      return all == null ? null : all.stream().filter(l -> l.name().equals(line)).map(Tools.Line::value).findFirst().orElse("none");
   }

   private static void says(String want, String tool, int way, String line, String... text) {
      String got = said(tool, way, line, text);
      check(tool + " " + String.join(" ", text) + ": " + line + " " + want + (want.equals(got) ? "" : ", not " + got), want.equals(got));
   }

   private static boolean near(double a, double b) {
      return Math.abs(a - b) <= Math.abs(b) * 0.001;
   }

   private static void draw(PhoneApp app, PhoneOS os, String name) throws Exception {
      BufferedImage b = new BufferedImage(PhoneOS.W, PhoneOS.H, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = b.createGraphics();
      Ui.quality(g);
      app.render(g, -1000.0F, -1000.0F, os);
      g.dispose();
      if (shots != null) {
         ImageIO.write(b, "png", shots.resolve(name + ".png").toFile());
      }
   }

   public static void main(String[] args) throws Exception {
      Set<String> kinds = new HashSet<>();
      List<String> wrong = new ArrayList<>();
      int units = 0;
      for (Units.Kind k : Units.ALL) {
         if (!kinds.add(k.name()) || k.units().size() < 2) {
            wrong.add(k.name());
         }

         Set<String> signs = new HashSet<>();
         for (Units.Unit u : k.units()) {
            units++;
            double there = Units.convert(7.0, k.units().get(0), u);
            double back = Units.convert(there, u, k.units().get(0));
            if (!signs.add(u.sign) || !Double.isFinite(there) || Math.abs(back - 7.0) > 1.0E-6) {
               wrong.add(k.name() + ": " + u.sign + " " + back);
            }
         }
      }

      check(kinds.size() + " kinds, " + units + " units, each there and back " + wrong, wrong.isEmpty() && units > 400);
      is("Length", 1.0, "mi", "km", 1.609344);
      is("Length", 1.0, "pc", "ly", 3.26156);
      is("Length", 1.0, "ft", "in", 12.0);
      is("Weight", 1.0, "st", "lb", 14.0);
      is("Weight", 1.0, "oz t", "g", 31.1034768);
      is("Temperature", 100.0, "°C", "°F", 212.0);
      is("Temperature", -40.0, "°F", "°C", -40.0);
      is("Temperature", 0.0, "K", "°C", -273.15);
      is("Temperature", 80.0, "°Ré", "°C", 100.0);
      is("Area", 1.0, "ac", "rai", 2.529285);
      is("Area", 1.0, "ha", "rai", 6.25);
      is("Volume", 1.0, "gal", "L", 3.785411784);
      is("Volume", 1.0, "imp gal", "imp pt", 8.0);
      is("Speed", 100.0, "km/h", "mph", 62.1371);
      is("Fuel Use", 5.0, "L/100km", "km/L", 20.0);
      is("Fuel Use", 30.0, "mpg", "L/100km", 7.84049);
      is("Fuel Use", 30.0, "mpg UK", "mpg", 24.9802);
      is("Power", 30.0, "dBm", "W", 1.0);
      is("Power", 1.0, "PS", "hp", 0.98632);
      is("Power", 12000.0, "BTU/h", "kW", 3.51685);
      is("Energy", 1.0, "kWh", "BTU", 3412.142);
      is("Resistance", 50.0, "Ω", "S", 0.02);
      is("Level", 3.0, "dB", "×", 1.995262);
      is("Level", 10.0, "×V", "dB", 20.0);
      is("Level", 1.0, "Np", "dB", 8.685889);
      is("File Size", 1.0, "TB", "TiB", 0.909495);
      is("Internet Speed", 1.0, "Gbps", "MB/s", 125.0);
      is("Pressure", 1.0, "atm", "psi", 14.69595);
      is("Torque", 100.0, "N⋅m", "lbf⋅ft", 73.75621);
      is("Density", 1.0, "g/cm³", "lb/ft³", 62.42796);
      is("Frequency", 100.0, "MHz", "m", 2.99792);
      is("Heat Loss of Walls", 1.0, "RSI", "R", 5.678263);
      is("Light as Energy", 500.0, "nm", "eV", 2.479684);
      is("Light as Energy", 500.0, "nm", "THz", 599.5849);
      is("Light as Energy", 500.0, "nm", "kJ/mol", 239.2531);
      is("Concentration", 0.001, "mol/L", "pH", 3.0);
      is("Blood Sugar", 100.0, "mg/dL", "mmol/L", 5.55075);
      is("Sound Pressure", 94.0, "dB SPL", "Pa", 1.002374);
      is("Radiation Taken In", 1.0, "Gy", "rad", 100.0);
      is("Minecraft Items", 1.0, "dcs", "stack", 1458.0);

      String[][] read = {{"5 ft to cm", "5ft>cm"}, {"5' to m", "5ft>m"}, {"70kg in lb", "70kg>lb"}, {"12 in to cm", "12in>cm"}, {"12 in in cm", "12in>cm"}, {"30 c to f", "30°C>°F"}, {"30 C", "30°C>"}, {"1,500 W", "1500W>"}, {"1500 W hp", "1500W>hp"},
         {"2e3 mAh to Ah", "2000mAh>Ah"}, {"1 GB = MiB", "1GB>MiB"}, {"5 miles to kilometers", "5mi>km"}, {"-40 °F to °C", "−40°F>°C"}, {"3 MW", "3MW>"}, {"3 mW", "3mW>"}, {"2 pc to ly", "2pc>ly"}, {"5 ฟุต to cm", "5ft>cm"}, {"hello", "-"}, {"5", "-"}, {"5 hello", "-"}, {"5 kg to cm", "-"}};
      Lang.use("th");
      for (String[] r : read) {
         check(r[0] + " is " + asked(r[0]), asked(r[0]).equals(r[1]));
      }

      check("3 ไร่ เป็น ตารางเมตร is " + asked("3 ไร่ เป็น ตารางเมตร"), asked("3 ไร่ เป็น ตารางเมตร").equals("3rai>m²"));
      check("every kind has a Thai name", Units.ALL.stream().allMatch(k -> !Lang.t(k.name()).equals(k.name()) && !Lang.t(k.group()).equals(k.group())));
      check("found by a Thai word", Units.kind("Area").matches("ไร่") && !Units.kind("Speed").matches("ไร่"));
      check("numbers", Shown.number(1234567.891).equals("1,234,567.89") && Shown.number(1.5E-9).equals("1.5×10⁻⁹") && Shown.number(-0.0).equals("0") && Shown.number(1.0E20).equals("10²⁰") && Double.isNaN(Units.value("1.2.3")));
      check("what is shown can be typed again", near(Units.value(Shown.plain(1.5E-9).replace("^(−", "^−").replace(")", "")), 1.5E-9));

      double no = Double.NaN;
      String ohm = "Volts, Amps and Watts";
      check("230 V and 10 A are 2300 W", near(of(ohm, 0, "Power", 230.0, 10.0, no, no, 1.0), 2300.0));
      check("every two of them give the same", near(of(ohm, 0, "Current", 230.0, no, 2300.0, no, 1.0), 10.0) && near(of(ohm, 0, "Voltage", no, 10.0, 2300.0, no, 1.0), 230.0) && near(of(ohm, 0, "Power", 230.0, no, no, 23.0, 1.0), 2300.0)
         && near(of(ohm, 0, "Voltage", no, 10.0, no, 23.0, 1.0), 230.0) && near(of(ohm, 0, "Voltage", no, no, 2300.0, 23.0, 1.0), 230.0));
      check("three phases", near(of(ohm, 2, "Power", 400.0, 10.0, no, no, 0.8), 5542.56) && near(of(ohm, 2, "Current", 400.0, no, 5542.56, no, 0.8), 10.0) && near(of(ohm, 2, "Reactive power", 400.0, 10.0, no, no, 0.8), 4156.92));
      check("a power factor of 2 is none", Double.isNaN(of(ohm, 1, "Power", 230.0, 10.0, no, no, 2.0)));
      check("bill", near(of("Electricity Bill", 0, "Price in all", 1000.0, 8.0, 30.0, 4.5), 1080.0));
      check("cable", near(of("Voltage Drop", 0, "Copper: lost", 230.0, 16.0, 30.0, 2.5, 1.0), 6.6205));
      check("LED", near(of("Resistor for an LED", 0, "Next one sold", 5.0, 2.0, 20.0), 150.0) && Tools.sold(151.0) == 180.0 && near(Tools.sold(8300.0), 10000.0));
      check("resonance", near(of("Coil and Capacitor", 0, "Resonance (LC)", 1000.0, 0.1, 10.0, 50.0), 5032.9));
      check("times", Shown.time(1481.0).equals("24 min 41 s") && Shown.time(90000.0).equals("1 d 1 h") && Shown.time(0.5).equals("500 ms") && Shown.time(3600.0).equals("1 h"));
      check("bases", Tools.bases(Tools.whole("0xFF", 1)).get(2).value().equals("1111 1111") && Tools.whole("12", 2) == null && Tools.whole("-ff", 1).equals(BigInteger.valueOf(-255L)) && Tools.roman(2026).equals("MMXXVI") && Tools.roman(3999).equals("MMMCMXCIX"));

      Lang.use("en");
      says("Thursday", "Calendars", 0, "Day of the week", "31", "12", "2026");
      says("Thursday", "Calendars", 1, "Day of the week", "31", "12", "2569");
      says("Reiwa 8", "Calendars", 0, "Japanese year", "31", "12", "2026");
      says("Horse", "Calendars", 0, "Animal of the year", "31", "12", "2026");
      says("53", "Calendars", 0, "Week", "31", "12", "2026");
      says("1/9/1445", "Calendars", 0, "Islamic", "11", "3", "2024");
      check("no 30th of February", said("Calendars", 0, "Week", "30", "2", "2026") == null);
      says("366", "Days Between", 0, "Days", "1", "1", "2024", "1", "1", "2025");
      says("261", "Days Between", 0, "Monday to Friday", "1", "1", "2026", "1", "1", "2027");
      says("26", "Days Between", 0, "Years", "31", "12", "2026", "1", "1", "2000");
      says("14:00", "World Clock", 0, "Tokyo", "Bangkok", "12", "0");
      says("05:00", "World Clock", 0, "UTC", "Bangkok", "12", "0");
      says("14 Nov 2023", "Unix Time", 0, "Date in UTC", "1700000000");
      says("22:13:20", "Unix Time", 0, "Time in UTC", "1700000000000");
      says("8", "Shoe Size", 0, "UK", "EU", "42");
      says("9", "Shoe Size", 0, "US", "EU", "42");
      says("26.5", "Shoe Size", 0, "Japan, foot", "EU", "42");
      says("42", "Shoe Size", 0, "EU, Thailand", "US", "9");
      says("38", "Shoe Size", 1, "EU, Thailand", "UK", "5");
      says("9.5", "Shoe Size", 2, "UK", "EU", "27.5");
      says("48–50", "Clothes Size", 0, "Europe", "M");
      says("7", "Ring Size", 0, "US size", "17.3", "", "", "");
      says("54.3", "Ring Size", 0, "Around (EU, Thailand)", "17.3", "", "", "");
      says("N", "Ring Size", 0, "UK size", "17.3", "", "", "");
      says("120", "Cups to Grams", 0, "Grams", "Flour", "Cups", "1");
      says("18", "Cups to Grams", 0, "Grams", "Salt", "Tablespoons", "1");
      says("4", "Oven", 0, "Gas mark", "180", "", "");
      says("191", "Oven", 0, "Celsius", "", "", "5");
      says("2.081", "Wire Gauge", 0, "Area", "14", "", "");
      says("4/0", "Wire Gauge", 0, "Nearest gauge", "-3", "", "");
      says("27", "Wire Gauge", 0, "That one carries about", "", "2.5", "");
      says("12", "Wire Gauge", 0, "Nearest gauge", "", "", "2.053");
      says("255, 128, 32", "Color Codes", 0, "RGB", "#ff8020", "", "", "");
      says("#FF8020", "Color Codes", 0, "HEX", "", "rgb(255, 128, 32)", "", "");
      says("#FF0000", "Color Codes", 0, "HEX", "", "", "0, 100, 50", "");
      says("#00FFFF", "Color Codes", 0, "HEX", "", "", "", "100 0 0 0");
      says("26°, 100%, 56%", "Color Codes", 0, "HSL", "#ff8020", "", "", "");
      says("21", "Color Codes", 0, "Contrast with black", "fff", "", "", "");
      check("no color", said("Color Codes", 0, "HEX", "#12", "", "", "") == null);
      says("9.9", "Exposure", 0, "Exposure value", "2.8", "0.008", "100");
      says("1/61", "Exposure", 0, "f/4", "2.8", "0.008", "100");
      says("53.6", "Focal Length", 0, "Looks like", "APS-C", "35", "1.8");
      says("440", "Musical Notes", 0, "Frequency", "A4", "", "");
      says("261.626", "Musical Notes", 0, "Frequency", "C4", "", "");
      says("0", "Musical Notes", 0, "Note block: clicks", "F#3", "", "");
      says("A#4", "Musical Notes", 0, "Nearest note", "Bb4", "", "");
      says("E2", "Musical Notes", 0, "Nearest note", "", "82.41", "");
      says("500", "Tempo", 0, "Quarter note", "120", "4");
      says("392", "Steel Hardness", 0, "Vickers", "40", "", "");
      says("30", "Steel Hardness", 0, "Rockwell", "", "", "286");
      check("no steel so hard", said("Steel Hardness", 0, "Vickers", "80", "", "") == null);
      says("45.1", "Feels Like", 0, "Feels like", "35", "60", "5");
      says("−19.5", "Feels Like", 0, "Feels like", "-10", "60", "30");
      says("Gale", "Wind Force", 0, "It is called", "8", "", "", "");
      says("12", "Wind Force", 0, "Beaufort", "", "120", "", "");
      says("5", "Wind Force", 0, "Hurricane category", "", "260", "", "");
      says("1,000", "Earthquake", 0, "Energy against the other", "7", "5");
      says("22.5", "Body Mass", 0, "Body mass index", "65", "170");

      Set<String> groups = new HashSet<>();
      Units.ALL.forEach(k -> groups.add(k.group()));
      Tools.ALL.forEach(t -> groups.add(t.group()));
      check("everything stands in a category, and none is empty", groups.equals(new HashSet<>(dev.ossphone.os.apps.ConvertApp.names())));
      for (String c : Lang.CODES) {
         if (!c.equals("en")) {
            Lang.use(c);
            Set<String> missing = new HashSet<>();
            for (Tools.Tool t : Tools.ALL) {
               List<String> texts = new ArrayList<>(List.of(t.name(), t.about(), t.group()));
               t.fields().forEach(f -> texts.add(f.name()));
               t.fields().stream().filter(f -> f.picks() != null).forEach(f -> texts.addAll(f.picks()));
               texts.addAll(t.ways());
               if (t.note() != null) {
                  texts.add(t.note());
               }

               texts.removeIf(s -> !Lang.t(s).equals(s) || s.matches("[A-Z0-9 ]{1,4}|APS-C.*|Micro Four Thirds"));
               missing.addAll(texts);
            }

            System.out.println("     the same as in English, " + c + ": " + missing);
            check(c + ": the texts of the calculations", missing.size() <= (c.equals("th") || c.equals("ja") || c.equals("ru") ? 0 : 30));
         }
      }

      if (args.length > 0) {
         shots = Files.createDirectories(Path.of(args[0]));
      }

      Lang.use(args.length > 1 ? args[1] : "en");
      PhoneOS os = new PhoneOS();
      PhoneApp app = Apps.of("convert").maker().get();
      app.opened(os);
      check("not writing at first", !app.wantsText());
      draw(app, os, "main");
      app.typed("5 ft to cm", os);
      draw(app, os, "found");
      app.key(Keys.ENTER, os);
      draw(app, os, "kind");
      check("the number can be typed at once", app.wantsText() && app.typed("12*2", os));
      draw(app, os, "sum");
      check("back to the search, then out of it, then out", app.back(os) && app.back(os) && !app.back(os));
      app.typed("dcs", os);
      app.back(os);
      for (Tools.Tool t : Tools.ALL) {
         app.typed(t.name(), os);
         draw(app, os, "search");
         app.press(100.0F, 290.0F, os);
         check(t.name() + " opens", app.wantsText() == t.fields().stream().anyMatch(f -> f.picks() == null));
         draw(app, os, "tool" + Tools.ALL.indexOf(t));
         if (t == Tools.ALL.get(0)) {
            app.key(Keys.DOWN, os);
            app.key(Keys.DOWN, os);
            app.typed("460", os);
            draw(app, os, "ohm");
         }

         app.scroll(200.0F, 600.0F, -50.0, os);
         draw(app, os, "toolend" + Tools.ALL.indexOf(t));
         while (app.back(os)) {
         }
      }

      draw(app, os, "all");
      app.press(200.0F, 700.0F, os);
      draw(app, os, "subject");
      check("a category opens, and back goes to all of them", app.back(os) && !app.back(os));
      app.typed("Shoe Size", os);
      draw(app, os, "search");
      app.press(100.0F, 290.0F, os);
      draw(app, os, "shoes");
      app.press(300.0F, 220.0F, os);
      draw(app, os, "picks");
      app.scroll(200.0F, 600.0F, 1.0, os);
      check("a choice needs no typing", !app.wantsText());
      app.press(200.0F, 220.0F, os);
      draw(app, os, "picked");
      while (app.back(os)) {
      }

      for (Units.Kind k : Units.ALL) {
         app.typed("1 " + k.units().get(0).name + " to " + k.units().get(1).name, os);
         app.key(Keys.ENTER, os);
         draw(app, os, "kind_" + k.name().replaceAll("\\W", ""));
         app.scroll(200.0F, 600.0F, -50.0, os);
         draw(app, os, "end");
         while (app.back(os)) {
         }
      }

      Path kept = Device.get().dataDir().resolve("convert.json");
      check("what was used is kept", Files.readString(kept).contains("Odd Speeds"));
      Files.delete(kept);
      System.exit(bad ? 1 : 0);
   }
}
