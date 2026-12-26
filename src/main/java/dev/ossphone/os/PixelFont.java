package dev.ossphone.os;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.ossphone.OssConfig;
import java.awt.Font;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.imageio.ImageIO;

/**
 * Minecraft's letters as a font the phone can write with. Nothing of it comes with the mod: the letters are read from
 * the running game (and its resource packs), and a TrueType font is made of them in memory.
 */
public final class PixelFont {
   /** Units of one dot; the letters are 11 dots to the size of the font, close to how large other fonts look. */
   private static final int DOT = 128;
   private static final int EM = DOT * 11;
   /** The game's font for all other languages has twice as many dots; the game shows it at half the size, here a little larger. */
   private static final int FINE = DOT * 3 / 4;
   private static final int[][] FROM_FINE = {{0x20, 0x2FF}, {0x370, 0x58F}, {0xE01, 0xE5B}, {0x1E00, 0x1FFF}, {0x2010, 0x205E}, {0x2070, 0x209C}, {0x20A0, 0x20BF}, {0x2100, 0x23FF}, {0x2460, 0x27BF}, {0x3000, 0x30FF}, {0xFF01, 0xFF5E}};
   private static volatile Font[] faces;
   private static volatile boolean making;
   private static volatile long failed;
   private static volatile int made;

   private record Letter(int[] rows, int width, int top, int dot, int advance, int shift) {
   }

   private PixelFont() {
   }

   static boolean chosen() {
      try {
         return OssConfig.get().font() == 1;
      } catch (RuntimeException | LinkageError e) {
         return false;
      }
   }

   /** Changes when the phone's letters look different. */
   static int revision() {
      return (chosen() && faces() != null ? made : 0) + more * 127;
   }

   static boolean is(Font f) {
      return f.getFamily(java.util.Locale.ENGLISH).startsWith(FAMILY);
   }

   // ------------------------------------------------------------ the letters of the other languages

   private static final String FAMILY = "OSS Phone Pixel";
   /** 4096 letters each, made when one of them is needed first: all at once would take much memory. */
   private static final Map<Integer, Font[]> BLOCKS = new java.util.concurrent.ConcurrentHashMap<>();
   private static final Map<Integer, Long> ASKED = new java.util.concurrent.ConcurrentHashMap<>();
   private static final java.util.concurrent.ExecutorService MAKER = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
      Thread t = new Thread(r, "ossphone-letters");
      t.setDaemon(true);
      return t;
   });
   private static volatile int more;

   /** Changes when there are letters of another block. */
   static int more() {
      return more;
   }

   /** The font with this letter that is not in {@link #faces}, or null if the game has none or it is still being made. */
   static Font more(int c, boolean bold) {
      if (c < 0x21 || c > 0xFFFD || c >= 0xD800 && c < 0xF900) {
         return null;
      }

      int block = c >> 12;
      Font[] has = BLOCKS.get(block);
      if (has != null) {
         return has.length > 0 && has[0].canDisplay(c) ? has[bold ? 1 : 0] : null;
      }

      long now = System.currentTimeMillis();
      Long asked = ASKED.get(block);
      if (asked == null || now - asked > 10000L) {
         ASKED.put(block, now);
         MAKER.execute(() -> {
            if (BLOCKS.containsKey(block)) {
               return;
            }

            try {
               Map<Integer, Letter> letters = new TreeMap<>();
               fine(file("font/unifont.zip"), letters, k -> k >> 12 == block);
               String name = FAMILY + " " + Integer.toHexString(block);
               BLOCKS.put(block, letters.isEmpty() ? new Font[0] : new Font[]{font(letters, false, name), font(letters, true, name)});
               more++;
            } catch (Exception | LinkageError e) {
               // Asked again later.
            }
         });
      }

      return null;
   }

   /** Plain and bold, or null while they are being made. */
   static Font[] faces() {
      Font[] now = faces;
      if (now == null && !making && System.currentTimeMillis() - failed > 5000L) {
         making = true;
         Thread t = new Thread(PixelFont::make, "ossphone-font");
         t.setDaemon(true);
         t.start();
      }

      return now;
   }

   /** The size next to this one at which every dot is a whole number of halves of the phone's own dots. */
   static float size(float size) {
      return Math.max(1.0F, Math.round(size / 11.0F * 2.0F) * 0.5F) * 11.0F;
   }

   private static void make() {
      try {
         Map<Integer, Letter> letters = read();
         faces = new Font[]{font(letters, false, FAMILY), font(letters, true, FAMILY)};
         made++;
      } catch (Exception | LinkageError e) {
         failed = System.currentTimeMillis();
      } finally {
         making = false;
      }
   }

   // ------------------------------------------------------------ the game's letters

   private static byte[] file(String name) throws IOException {
      byte[] b = Device.get().file(name);
      if (b == null) {
         throw new IOException("not there: " + name);
      }

      return b;
   }

   private static Map<Integer, Letter> read() throws IOException {
      Map<Integer, Letter> out = new TreeMap<>();
      try {
         fine(file("font/unifont.zip"), out, PixelFont::wanted);
      } catch (IOException e) {
         // Without it there are only the letters of the pictures; the system's font has the others.
         out.clear();
      }

      JsonArray sheets = JsonParser.parseString(new String(file("font/include/default.json"), StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("providers");
      // The first sheet that has a letter is the one the game takes.
      for (int i = sheets.size() - 1; i >= 0; i--) {
         JsonObject o = sheets.get(i).getAsJsonObject();
         if (o.get("type").getAsString().equals("bitmap")) {
            sheet(o, out);
         }
      }

      if (!out.containsKey((int)'a')) {
         throw new IOException("no letters");
      }

      Letter space = new Letter(new int[0], 0, 0, DOT, 4 * DOT, 0);
      out.put(0x20, space);
      out.put(0xA0, space);
      Letter dot = out.get((int)'.');
      if (dot.dot * 8 == DOT * 8 && dot.rows.length <= 32) {
         int[] rows = new int[dot.rows.length];
         for (int i = 0; i < rows.length; i++) {
            rows[i] = dot.rows[i] | dot.rows[i] << 3 | dot.rows[i] << 6;
         }

         out.put(0x2026, new Letter(rows, 7, dot.top, dot.dot, 8 * DOT, 0));
      }

      return out;
   }

   private static void sheet(JsonObject o, Map<Integer, Letter> out) throws IOException {
      String name = o.get("file").getAsString();
      BufferedImage image = ImageIO.read(new ByteArrayInputStream(file("textures/" + name.substring(name.indexOf(':') + 1))));
      JsonArray lines = o.getAsJsonArray("chars");
      int height = o.has("height") ? o.get("height").getAsInt() : 8;
      int ascent = o.get("ascent").getAsInt();
      int across = lines.get(0).getAsString().codePointCount(0, lines.get(0).getAsString().length());
      int w = image.getWidth() / across;
      int h = image.getHeight() / lines.size();
      if (w > 31) {
         throw new IOException("letters too fine: " + w);
      }

      int dot = DOT * height / h;
      int y = 0;
      for (JsonElement line : lines) {
         int x = 0;
         for (int c : line.getAsString().codePoints().toArray()) {
            if (c != 0 && c < 0x10000) {
               int[] rows = new int[h];
               int wide = 0;
               for (int i = 0; i < h; i++) {
                  for (int k = 0; k < w; k++) {
                     if (image.getRGB(x + k, y + i) >>> 24 > 127) {
                        rows[i] |= 1 << k;
                        wide = Math.max(wide, k + 1);
                     }
                  }
               }

               if (wide > 0) {
                  out.put(c, new Letter(rows, wide, ascent * DOT, dot, wide * dot + DOT, 0));
               }
            }

            x += w;
         }

         y += h;
      }
   }

   /** Lines like "0E01:0000…", 16 rows of 8 or 16 dots. */
   private static void fine(byte[] zip, Map<Integer, Letter> out, java.util.function.IntPredicate which) throws IOException {
      try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
         for (ZipEntry e = in.getNextEntry(); e != null; e = in.getNextEntry()) {
            if (e.getName().endsWith(".hex")) {
               for (String line : new String(in.readAllBytes(), StandardCharsets.US_ASCII).split("\n")) {
                  int at = line.indexOf(':');
                  int c = at < 0 || at > 4 ? -1 : Integer.parseInt(line.substring(0, at), 16);
                  if (c >= 0 && which.test(c)) {
                     String hex = line.substring(at + 1).trim();
                     if (hex.length() == 32 || hex.length() == 64) {
                        out.put(c, fine(c, hex));
                     }
                  }
               }
            }
         }
      }
   }

   private static boolean wanted(int c) {
      for (int[] range : FROM_FINE) {
         if (c >= range[0] && c <= range[1]) {
            return true;
         }
      }

      return false;
   }

   private static Letter fine(int c, String hex) {
      int w = hex.length() / 4;
      int[] rows = new int[16];
      int ink = 0;
      for (int i = 0; i < 16; i++) {
         int bits = Integer.parseInt(hex.substring(i * w / 4, (i + 1) * w / 4), 16);
         for (int k = 0; k < w; k++) {
            if ((bits >> w - 1 - k & 1) != 0) {
               rows[i] |= 1 << k;
            }
         }

         ink |= rows[i];
      }

      int left = ink == 0 ? 0 : Integer.numberOfTrailingZeros(ink);
      int wide = ink == 0 ? w / 2 : 32 - Integer.numberOfLeadingZeros(ink) - left;
      if (c == 0xE30 || c == 0xE32 || c >= 0xE40 && c <= 0xE45) {
         // Vowels beside a letter are narrow.
         return new Letter(rows, w, 14 * FINE, FINE, (wide + 2) * FINE, -left * FINE);
      }

      if (c >= 0xE00 && c < 0xE80) {
         // Thai vowels and tone marks stand above or below the letter before them.
         boolean mark = c == 0xE31 || c >= 0xE34 && c <= 0xE3A || c >= 0xE47 && c <= 0xE4E;
         return new Letter(rows, w, 14 * FINE, FINE, mark ? 0 : w * FINE, mark ? -w * FINE : 0);
      }

      return new Letter(rows, w, 14 * FINE, FINE, c >= 0x3000 ? w * FINE : wide * FINE + DOT, c >= 0x3000 ? 0 : -left * FINE);
   }

   // ------------------------------------------------------------ a TrueType font

   private static final class Out extends DataOutputStream {
      private final ByteArrayOutputStream bytes;

      Out() {
         this(new ByteArrayOutputStream());
      }

      private Out(ByteArrayOutputStream bytes) {
         super(bytes);
         this.bytes = bytes;
      }

      Out shorts(int... all) throws IOException {
         for (int v : all) {
            this.writeShort(v);
         }

         return this;
      }

      byte[] done() {
         return this.bytes.toByteArray();
      }
   }

   private static Font font(Map<Integer, Letter> letters, boolean bold, String family) throws Exception {
      Out glyf = new Out();
      Out loca = new Out();
      Out hmtx = new Out();
      List<Integer> chars = new ArrayList<>(letters.keySet());
      int points = 0;
      int contours = 0;
      loca.writeInt(0);
      // The first is what is shown for a missing letter: nothing, the system's font steps in before.
      hmtx.shorts(6 * DOT, 0);
      loca.writeInt(0);
      for (int c : chars) {
         Letter l = letters.get(c);
         int wide = l.advance == 0 ? 0 : l.advance + (bold && l.rows.length > 0 ? l.dot : 0);
         List<int[]> boxes = boxes(l, bold);
         int left = 0;
         if (!boxes.isEmpty()) {
            left = draw(glyf, boxes);
            contours = Math.max(contours, boxes.size());
            points = Math.max(points, boxes.size() * 4);
         }

         loca.writeInt(glyf.size());
         hmtx.shorts(wide, left);
      }

      int count = chars.size() + 1;
      int up = DOT * 10;
      int down = -DOT * 3;
      Map<String, byte[]> tables = new TreeMap<>();
      Out head = new Out();
      head.writeInt(0x00010000);
      head.writeInt(0x00010000);
      head.writeInt(0);
      head.writeInt(0x5F0F3CF5);
      head.shorts(0x000B, EM);
      head.writeLong(0L);
      head.writeLong(0L);
      head.shorts(-12 * DOT, -4 * DOT, 16 * DOT, 11 * DOT, bold ? 1 : 0, 8, 2, 1, 0);
      tables.put("head", head.done());
      Out hhea = new Out();
      hhea.writeInt(0x00010000);
      hhea.shorts(up, down, 0, 16 * DOT, -12 * DOT, 0, 16 * DOT, 1, 0, 0, 0, 0, 0, 0, 0, count);
      tables.put("hhea", hhea.done());
      Out maxp = new Out();
      maxp.writeInt(0x00010000);
      maxp.shorts(count, points, contours, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0, 0);
      tables.put("maxp", maxp.done());
      Out os2 = new Out();
      os2.shorts(4, 6 * DOT, bold ? 700 : 400, 5, 0, 700, 700, 0, 140, 700, 700, 0, 480, 100, 300, 0);
      os2.write(new byte[10]);
      os2.write(new byte[16]);
      os2.write("OSSP".getBytes(StandardCharsets.US_ASCII));
      os2.shorts(bold ? 0x20 : 0x40, chars.get(0), chars.get(chars.size() - 1), up, down, 0, up, -down);
      os2.write(new byte[8]);
      os2.shorts(5 * DOT, 7 * DOT, 0, 0x20, 1);
      tables.put("OS/2", os2.done());
      Out post = new Out();
      post.writeInt(0x00030000);
      post.write(new byte[28]);
      tables.put("post", post.done());
      tables.put("name", name(bold, family));
      tables.put("cmap", cmap(chars));
      tables.put("glyf", glyf.done());
      tables.put("loca", loca.done());
      tables.put("hmtx", hmtx.done());
      return Font.createFont(Font.TRUETYPE_FONT, new ByteArrayInputStream(together(tables)));
   }

   /** The dots of a letter as few boxes: left, bottom, right, top. */
   private static List<int[]> boxes(Letter l, boolean bold) {
      List<int[]> out = new ArrayList<>();
      Map<Long, int[]> open = new TreeMap<>();
      for (int y = 0; y < l.rows.length; y++) {
         long row = l.rows[y] & 0xFFFFFFFFL;
         if (bold) {
            row |= row << 1;
         }

         Map<Long, int[]> next = new TreeMap<>();
         for (int x = 0; x < 40; x++) {
            if ((row >> x & 1L) != 0L) {
               int from = x;
               while ((row >> x & 1L) != 0L) {
                  x++;
               }

               long key = from * 100L + x;
               int bottom = l.top - (y + 1) * l.dot;
               int[] above = open.get(key);
               if (above != null) {
                  above[1] = bottom;
               } else {
                  above = new int[]{l.shift + from * l.dot, bottom, l.shift + x * l.dot, bottom + l.dot};
                  out.add(above);
               }

               next.put(key, above);
            }
         }

         open = next;
      }

      return out;
   }

   /** Writes one letter; returns its left edge. */
   private static int draw(Out out, List<int[]> boxes) throws IOException {
      int x0 = Integer.MAX_VALUE;
      int y0 = Integer.MAX_VALUE;
      int x1 = Integer.MIN_VALUE;
      int y1 = Integer.MIN_VALUE;
      for (int[] b : boxes) {
         x0 = Math.min(x0, b[0]);
         y0 = Math.min(y0, b[1]);
         x1 = Math.max(x1, b[2]);
         y1 = Math.max(y1, b[3]);
      }

      out.shorts(boxes.size(), x0, y0, x1, y1);
      for (int i = 0; i < boxes.size(); i++) {
         out.writeShort(i * 4 + 3);
      }

      out.writeShort(0);
      for (int i = 0; i < boxes.size() * 4; i++) {
         out.writeByte(1);
      }

      int at = 0;
      for (int[] b : boxes) {
         out.shorts(b[0] - at, 0, b[2] - b[0], 0);
         at = b[2];
      }

      at = 0;
      for (int[] b : boxes) {
         out.shorts(b[1] - at, b[3] - b[1], 0, b[1] - b[3]);
         at = b[1];
      }

      while (out.size() % 4 != 0) {
         out.writeByte(0);
      }

      return x0;
   }

   private static byte[] cmap(List<Integer> chars) throws IOException {
      List<int[]> runs = new ArrayList<>();
      for (int i = 0; i < chars.size(); i++) {
         int c = chars.get(i);
         int[] last = runs.isEmpty() ? null : runs.get(runs.size() - 1);
         if (last != null && last[1] == c - 1) {
            last[1] = c;
         } else {
            runs.add(new int[]{c, c, i + 1 - c});
         }
      }

      runs.add(new int[]{0xFFFF, 0xFFFF, 1});
      int n = runs.size();
      int high = Integer.highestOneBit(n);
      Out out = new Out();
      out.shorts(0, 1, 3, 1);
      out.writeInt(12);
      out.shorts(4, 16 + n * 8, 0, n * 2, high * 2, Integer.numberOfTrailingZeros(high), (n - high) * 2);
      for (int[] r : runs) {
         out.writeShort(r[1]);
      }

      out.writeShort(0);
      for (int[] r : runs) {
         out.writeShort(r[0]);
      }

      for (int[] r : runs) {
         out.writeShort(r[2]);
      }

      for (int i = 0; i < n; i++) {
         out.writeShort(0);
      }

      return out.done();
   }

   private static byte[] name(boolean bold, String family) throws IOException {
      String style = bold ? "Bold" : "Regular";
      String[] names = {family, style, family + " " + style, family + " " + style, "Version 1", family.replace(" ", "") + "-" + style};
      Out out = new Out();
      Out text = new Out();
      out.shorts(0, names.length, 6 + names.length * 12);
      for (int i = 0; i < names.length; i++) {
         byte[] b = names[i].getBytes(StandardCharsets.UTF_16BE);
         out.shorts(3, 1, 0x409, i + 1, b.length, text.size());
         text.write(b);
      }

      out.write(text.done());
      return out.done();
   }

   private static byte[] together(Map<String, byte[]> tables) throws IOException {
      int n = tables.size();
      int high = Integer.highestOneBit(n);
      Out out = new Out();
      out.writeInt(0x00010000);
      out.shorts(n, high * 16, Integer.numberOfTrailingZeros(high), (n - high) * 16);
      int at = 12 + n * 16;
      for (Map.Entry<String, byte[]> t : tables.entrySet()) {
         byte[] b = t.getValue();
         long sum = 0L;
         for (int i = 0; i < b.length; i++) {
            sum += (long)(b[i] & 0xFF) << 24 - i % 4 * 8;
         }

         out.write(t.getKey().getBytes(StandardCharsets.US_ASCII));
         out.writeInt((int)sum);
         out.writeInt(at);
         out.writeInt(b.length);
         at += b.length + 3 & ~3;
      }

      for (byte[] b : tables.values()) {
         out.write(b);
         out.write(new byte[(b.length + 3 & ~3) - b.length]);
      }

      return out.done();
   }
}
