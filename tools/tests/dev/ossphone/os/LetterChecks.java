package dev.ossphone.os;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Checks that need no game: the phone writes the languages of the world, not empty boxes. Pictures go to build/tests/letters. */
public final class LetterChecks {
   private static int bad;
   private static final String[][] WORLD = {
      {"Japanese", "過去", "過去に残る音"}, {"Kana", "ろう", "だって「それ」は"}, {"Chinese", "们说", "你们说什么呢"}, {"Traditional Chinese", "體們", "這個身體"},
      {"Korean", "한국", "안녕하세요 친구"}, {"Thai", "สว", "สวัสดี เพื่อนที่นี่"}, {"Arabic", "مر", "مرحبا يا صديقي"}, {"Hebrew", "של", "שלום חבר"},
      {"Hindi", "नम", "नमस्ते दोस्त"}, {"Bengali", "বল", "বাংলা ভাষা"}, {"Tamil", "தம", "தமிழ் மொழி"}, {"Telugu", "తల", "తెలుగు"}, {"Sinhala", "සහ", "සිංහල"},
      {"Khmer", "ខម", "ខ្មែរ"}, {"Lao", "ລາ", "ພາສາລາວ"}, {"Burmese", "မန", "မြန်မာ"}, {"Tibetan", "བད", "བོད་སྐད"}, {"Georgian", "ქა", "ქართული"},
      {"Armenian", "Հա", "Հայերեն"}, {"Amharic", "አማ", "አማርኛ"}, {"Cherokee", "ᏣᎳ", "ᏣᎳᎩ"}, {"Russian", "Пр", "Привет"}, {"Greek", "Γε", "Γειά σου"},
      {"Vietnamese", "ếạ", "Tiếng Việt"}, {"Signs", "♪★", "♪ ★ ① →"}};

   /** Minecart Rush: a name that is Thai already must not come out as signs of the game's English sheet. */
   private static void rush() {
      BufferedImage sheet = new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB);
      for (int i = 0; i < 128 * 128; i++) {
         sheet.setRGB(i % 128, i / 128, i % 8 < 5 ? 0xFFFFFFFF : 0);
      }

      dev.ossphone.rush.Pixels px = new dev.ossphone.rush.Pixels();
      px.use(sheet, PhoneOS.FONTS::bold);
      BufferedImage[] out = new BufferedImage[2];
      String thai = "\u0e40\u0e2b\u0e21\u0e37\u0e2d\u0e07";
      for (int i = 0; i < 2; i++) {
         out[i] = new BufferedImage(300, 80, BufferedImage.TYPE_INT_ARGB);
         Graphics2D g = out[i].createGraphics();
         if (i == 0) {
            px.text(g, thai, 10.0F, 20.0F, 4.0F, Color.WHITE);
         } else {
            Ui.text(g, PhoneOS.FONTS.bold(4.0F * 8.4F), Color.WHITE, thai, 10.0F, 20.0F + 4.0F * 6.6F);
         }

         g.dispose();
      }

      check("Rush writes Thai names with Thai letters", Arrays.equals(((DataBufferInt)out[0].getRaster().getDataBuffer()).getData(), ((DataBufferInt)out[1].getRaster().getDataBuffer()).getData()));
   }

   private static void check(String what, boolean ok) {
      System.out.println((ok ? "PASS " : "FAIL ") + what);
      bad += ok ? 0 : 1;
   }

   public static void main(String[] args) throws Exception {
      Path home = Files.createTempDirectory("ossphone-letters");
      System.setProperty("ossphone.data", home.resolve("data").toString());
      System.setProperty("ossphone.photos", Files.createDirectories(home.resolve("photos")).toString());
      Object loader = net.fabricmc.loader.api.FabricLoader.getInstance();
      for (Field f : loader.getClass().getDeclaredFields()) {
         if (f.getType() == Path.class && f.getName().equals("configDir")) {
            f.setAccessible(true);
            f.set(loader, Files.createDirectories(home.resolve("config")));
         }
      }

      // Pictures of the game's letters that are made up here; -Dossphone.unifont=file takes the game's own.
      String real = System.getProperty("ossphone.unifont");
      byte[] fine = real == null ? madeUp() : Files.readAllBytes(Path.of(real));
      byte[] sheet = sheet();
      Device.set(new DemoDevice() {
         @Override
         public byte[] file(String name) {
            return switch (name) {
               case "font/unifont.zip" -> fine;
               case "font/include/default.json" -> "{\"providers\":[{\"type\":\"bitmap\",\"file\":\"minecraft:font/a.png\",\"ascent\":7,\"chars\":[\"a.\"]}]}".getBytes(StandardCharsets.UTF_8);
               case "textures/font/a.png" -> sheet;
               default -> null;
            };
         }
      });
      all("the phone's letters", false);
      var parts = Letters.parts(PhoneOS.FONTS.bold(20.0F), "\u0e2a\u0e15\u0e34\u0e01\u0e40\u0e01\u0e2d\u0e23\u0e4c 12 ok");
      check("Thai has the letters that come with the phone, the rest stays", parts != null && parts.get(0).font().getFamily(java.util.Locale.ENGLISH).startsWith("Kanit") && parts.get(0).font().isBold()
         && parts.get(parts.size() - 1).text().contains("12 ok") && !parts.get(parts.size() - 1).font().getFamily(java.util.Locale.ENGLISH).startsWith("Kanit"));
      check("English alone is not touched", Letters.parts(PhoneOS.FONTS.bold(20.0F), "12 ok") == null);
      rush();
      dev.ossphone.OssConfig.get().setFont(1);
      PhoneOS.FONTS.regular(23.0F);
      long end = System.currentTimeMillis() + 15000L;
      while (PixelFont.faces() == null && System.currentTimeMillis() < end) {
         Thread.sleep(20L);
      }

      check("Minecraft's letters are made", PixelFont.faces() != null);
      all("Minecraft's letters", true);
      more();
      System.exit(bad == 0 ? 0 : 1);
   }

   private static void all(String name, boolean pixels) throws Exception {
      picture(name);
      if (pixels) {
         // What is made of the game's letters comes a moment later.
         Thread.sleep(2500L);
      }

      StringBuilder no = new StringBuilder();
      StringBuilder width = new StringBuilder();
      Graphics2D g = new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB).createGraphics();
      Ui.quality(g);
      for (Font f : new Font[]{PhoneOS.FONTS.regular(29.0F), PhoneOS.FONTS.semibold(29.0F), PhoneOS.FONTS.thai(23.0F), PhoneOS.FONTS.thaiBold(29.0F)}) {
         for (String[] w : WORLD) {
            // Two letters look the same only if both are the empty box.
            int cut = w[1].offsetByCodePoints(0, 1);
            int[] a = drawn(f, w[1].substring(0, cut));
            int[] b = drawn(f, w[1].substring(cut));
            if (Arrays.equals(a, b) || blank(a) || blank(b)) {
               no.append(' ').append(w[0]).append(f.isBold() ? " bold" : "");
            }

            if (!(Ui.width(g, f, w[2]) > f.getSize2D())) {
               width.append(' ').append(w[0]);
            }
         }
      }

      check(name + ": every language has letters" + (no.isEmpty() ? "" : ", but not" + no), no.isEmpty());
      check(name + ": and a width" + width, width.isEmpty());
      picture(name);
   }

   /** Mixed text, words from right to left, a cut that fits, lines, and how long it takes. */
   private static void more() throws Exception {
      Graphics2D g = new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB).createGraphics();
      Ui.quality(g);
      for (int font = 0; font < 2; font++) {
         dev.ossphone.OssConfig.get().setFont(font);
         Font f = PhoneOS.FONTS.regular(23.0F);
         String s = "TUYU - 過去に囚われている (안녕) 你们说";
         check("a cut text fits", Ui.width(g, f, Ui.fit(g, f, s, 160.0F)) <= 160.0F);
         boolean fits = true;
         StringBuilder back = new StringBuilder();
         for (String line : Ui.lines(g, f, s.repeat(3), 200.0F)) {
            fits &= Ui.width(g, f, line) <= 200.0F;
            back.append(line);
         }

         check("no line is too wide, and nothing is lost", fits && back.toString().replace(" ", "").equals(s.repeat(3).replace(" ", "")));
         // The first word of Arabic is the one on the right, also between the letters of another font.
         int[] one = drawn(f, "\u0928\u092e \u0645\u0631\u062d\u0628\u0627");
         check("letters of two kinds in one line", !blank(one));
         int[] first = ink("\u0645\u0645\u0645 \u0627 \u904e", f);
         int[] turned = ink("\u0627 \u0645\u0645\u0645 \u904e", f);
         check("words from right to left stand in that order", first[0] != turned[0] || first[1] != turned[1]);
         long t = System.nanoTime();
         for (int i = 0; i < 2000; i++) {
            Ui.width(g, f, s);
         }

         check("known text is quick: " + (System.nanoTime() - t) / 2000 / 1000 + " us", System.nanoTime() - t < 400_000_000L);
      }
   }

   private static int[] ink(String s, Font f) {
      int[] p = drawn(f, s);
      int left = 0;
      int right = 0;
      for (int i = 0; i < p.length; i++) {
         if ((p[i] & 0xFF) > 40) {
            if (i % 300 < 40) {
               left++;
            } else {
               right++;
            }
         }
      }

      return new int[]{left, right};
   }

   private static int[] drawn(Font f, String s) {
      BufferedImage b = new BufferedImage(300, 70, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = b.createGraphics();
      Ui.quality(g);
      Ui.text(g, f, Color.WHITE, s, 10.0F, 45.0F);
      g.dispose();
      return ((DataBufferInt)b.getRaster().getDataBuffer()).getData();
   }

   private static boolean blank(int[] p) {
      return Arrays.stream(p).allMatch(v -> (v & 0xFFFFFF) == 0);
   }

   private static void picture(String name) throws Exception {
      BufferedImage b = new BufferedImage(1040, 13 * 48 + 20, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = b.createGraphics();
      Ui.quality(g);
      for (int i = 0; i < WORLD.length; i++) {
         Ui.text(g, PhoneOS.FONTS.thaiBold(26.0F), Color.WHITE, WORLD[i][0] + ": " + WORLD[i][2], 16.0F + i / 13 * 520.0F, 42.0F + i % 13 * 48.0F);
      }

      g.dispose();
      Path to = Files.createDirectories(Path.of("build/tests/letters")).resolve(name.replaceAll("[^A-Za-z]+", "-") + ".png");
      javax.imageio.ImageIO.write(b, "png", to.toFile());
   }

   private static byte[] sheet() throws Exception {
      BufferedImage b = new BufferedImage(16, 8, BufferedImage.TYPE_INT_ARGB);
      for (int i = 2; i < 7; i++) {
         b.setRGB(i - 2, i, -1);
      }

      b.setRGB(8, 6, -1);
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      javax.imageio.ImageIO.write(b, "png", out);
      return out.toByteArray();
   }

   /** A picture for every letter of the lower 65536, its number as dots. */
   private static byte[] madeUp() throws Exception {
      StringBuilder s = new StringBuilder();
      for (int c = 0x21; c < 0xFFFE; c++) {
         if (c < 0xD800 || c > 0xF8FF) {
            s.append(String.format("%04X:%04X8001%04X%s\n", c, c, c ^ 0xFFFF, "8001".repeat(13)));
         }
      }

      ByteArrayOutputStream out = new ByteArrayOutputStream();
      try (ZipOutputStream zip = new ZipOutputStream(out)) {
         zip.putNextEntry(new ZipEntry("made.hex"));
         zip.write(s.toString().getBytes(StandardCharsets.US_ASCII));
         zip.closeEntry();
      }

      return out.toByteArray();
   }
}
