package dev.ossphone.beat;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.Closeable;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

/**
 * How the lanes look, from a skin file (.osk) of the player's own: a packed folder of pictures with a skin.ini. The file is
 * kept as it is and only read from, by the names in it, so nothing of it lands anywhere. What a skin lacks stays null, and the
 * game draws its own.
 */
public final class Skin {
   private static final long MOST_FILE = 400L << 20;
   private static final long MOST_PICTURE = 40L << 20;
   private static final long MOST_DOTS = 24_000_000L;
   private static final int MOST_ENTRIES = 20_000;
   private static final int MOST_FRAMES = 60;
   /** Of all pictures of one skin together; what moves stands still after that. */
   private static final long MOST_ALL = 60_000_000L;
   /** Of a held note's body, which may be made absurdly long so that it never repeats. */
   private static final int TALLEST = 4096;

   public record Info(Path file, String id, String name, String author) {
   }

   private Skin() {
   }

   // ------------------------------------------------------------------ the files

   public static List<Info> list(Path dir) {
      List<Info> out = new ArrayList<>();
      if (Files.isDirectory(dir)) {
         try (Stream<Path> all = Files.list(dir)) {
            for (Path p : all.filter(f -> f.getFileName().toString().endsWith(".osk")).toList()) {
               try (Pack k = new Pack(p)) {
                  out.add(info(p, k, ""));
               } catch (IOException | RuntimeException e) {
                  // One that can not be read is left out.
               }
            }
         } catch (IOException e) {
            // What was found so far.
         }
      }

      out.sort(Comparator.comparing(i -> i.name.toLowerCase(Locale.ROOT)));
      return List.copyOf(out);
   }

   private static Info info(Path file, Pack k, String other) {
      Map<String, String> g = k.section("general");
      String id = file.getFileName().toString().replaceFirst("\\.osk$", "");
      String name = g.getOrDefault("Name", "");
      return new Info(file, id, name.isBlank() ? other.isBlank() ? id.substring(0, Math.min(8, id.length())) : other : name, g.getOrDefault("Author", ""));
   }

   /** Slow. */
   public static Info add(Path dir, Path file) throws IOException {
      if (Files.size(file) > MOST_FILE) {
         throw new IOException("Too large");
      }

      try (Pack k = new Pack(file)) {
         if (!k.looksLikeSkin()) {
            throw new IOException("No skin");
         }
      }

      Files.createDirectories(dir);
      Path part = Files.createTempFile(dir, "new", ".part");
      try {
         Files.copy(file, part, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
         Path to = dir.resolve(print(part) + ".osk");
         Files.move(part, to, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
         try (Pack k = new Pack(to)) {
            return info(to, k, "");
         }
      } finally {
         Files.deleteIfExists(part);
      }
   }

   private static String print(Path file) throws IOException {
      try (java.io.InputStream in = Files.newInputStream(file)) {
         java.security.MessageDigest d = java.security.MessageDigest.getInstance("SHA-256");
         byte[] b = new byte[1 << 16];
         for (int n = in.read(b); n > 0; n = in.read(b)) {
            d.update(b, 0, n);
         }

         return java.util.HexFormat.of().formatHex(d.digest()).substring(0, 32);
      } catch (java.security.NoSuchAlgorithmException e) {
         throw new IOException(e);
      }
   }

   public static void remove(Info i) {
      try {
         Files.deleteIfExists(i.file);
      } catch (IOException e) {
         // It is found again the next time.
      }
   }

   /** The packed folder: names without capitals, from where its skin.ini lies. */
   private static final class Pack implements Closeable {
      private final ZipFile zip;
      private final Map<String, ZipEntry> all = new HashMap<>();
      private final List<Map<String, String>> lanes = new ArrayList<>();
      private final Map<String, Map<String, String>> sections = new HashMap<>();
      private long dots;

      Pack(Path file) throws IOException {
         ZipFile z;
         try {
            z = new ZipFile(file.toFile(), StandardCharsets.UTF_8);
         } catch (ZipException | IllegalArgumentException e) {
            z = new ZipFile(file.toFile(), Charset.isSupported("IBM437") ? Charset.forName("IBM437") : StandardCharsets.ISO_8859_1);
         }

         this.zip = z;
         try {
            if (z.size() > MOST_ENTRIES) {
               throw new IOException("Too many files");
            }

            String root = null;
            Map<String, ZipEntry> found = new HashMap<>();
            for (var e = z.entries(); e.hasMoreElements(); ) {
               ZipEntry x = e.nextElement();
               if (!x.isDirectory()) {
                  String n = x.getName().replace('\\', '/').toLowerCase(Locale.ROOT);
                  found.put(n, x);
                  if ((n.equals("skin.ini") || n.endsWith("/skin.ini")) && (root == null || n.length() < root.length() + 8)) {
                     root = n.substring(0, n.length() - 8);
                  }
               }
            }

            String from = root == null ? "" : root;
            found.forEach((n, x) -> {
               if (n.startsWith(from)) {
                  this.all.put(n.substring(from.length()), x);
               }
            });
            this.read();
         } catch (IOException | RuntimeException e) {
            z.close();
            throw e;
         }
      }

      private void read() throws IOException {
         ZipEntry e = this.all.get("skin.ini");
         if (e == null) {
            return;
         }

         Map<String, String> now = new HashMap<>();
         for (String raw : text(Shelf.limited(this.zip.getInputStream(e), 4L << 20)).split("\\R")) {
            String line = raw.replace("\uFEFF", "").strip();
            // A link in the name or the author is no comment.
            java.util.regex.Matcher c = java.util.regex.Pattern.compile("(?<!https?:)//").matcher(line);
            line = c.find() ? line.substring(0, c.start()).strip() : line;
            if (line.startsWith("[") && line.endsWith("]")) {
               String name = line.substring(1, line.length() - 1).toLowerCase(Locale.ROOT);
               now = new HashMap<>();
               if (name.equals("mania")) {
                  this.lanes.add(now);
               } else {
                  now = this.sections.computeIfAbsent(name, k -> new HashMap<>());
               }
            } else {
               int i = line.indexOf(':');
               if (i > 0) {
                  String key = line.substring(0, i).strip();
                  String value = line.substring(i + 1).strip();
                  if (key.equals("Keys") && now.containsKey("Keys")) {
                     // The next number of lanes without a heading of its own.
                     now = new HashMap<>();
                     this.lanes.add(now);
                  }

                  // The last one counts; of a list, a shorter one only changes the first ones.
                  String had = now.get(key);
                  if (had != null && LISTS.contains(key)) {
                     String[] old = had.split(",");
                     int n = value.split(",").length;
                     if (n < old.length) {
                        value += "," + String.join(",", java.util.Arrays.asList(old).subList(n, old.length));
                     }
                  }

                  now.put(key, value);
               }
            }
         }
      }

      private static final java.util.Set<String> LISTS = java.util.Set.of("ColumnWidth", "ColumnSpacing", "ColumnLineWidth", "LightingNWidth", "LightingLWidth");

      private static String text(byte[] b) {
         boolean two = b.length > 1 && (b[0] == -1 && b[1] == -2 || b[0] == -2 && b[1] == -1);
         return new String(b, two ? StandardCharsets.UTF_16 : StandardCharsets.UTF_8);
      }

      Map<String, String> section(String name) {
         return this.sections.getOrDefault(name, Map.of());
      }

      Map<String, String> lanes(int n) {
         for (Map<String, String> m : this.lanes) {
            if (m.getOrDefault("Keys", "").equals(String.valueOf(n))) {
               return m;
            }
         }

         return Map.of();
      }

      boolean looksLikeSkin() {
         return this.all.containsKey("skin.ini") || this.all.keySet().stream().anyMatch(n -> n.startsWith("mania-") || n.startsWith("score-"));
      }

      /** Null if there is none, or it can not be read. */
      Pic pic(String name, int tallest) {
         String n = name.strip().replace('\\', '/').replaceAll("/+", "/").replaceFirst("^/", "").toLowerCase(Locale.ROOT).replace("@2x", "").replaceFirst("\\.(png|jpg|jpeg)$", "");
         for (String end : new String[]{"@2x.png", ".png", "@2x.jpg", ".jpg", ".jpeg"}) {
            ZipEntry e = this.all.get(n + end);
            if (e != null) {
               try {
                  BufferedImage img = decode(Shelf.limited(this.zip.getInputStream(e), MOST_PICTURE), tallest);
                  if (img != null) {
                     float s = end.startsWith("@") ? 0.5F : 1.0F;
                     this.dots += (long)img.getWidth() * img.getHeight();
                     return new Pic(img, img.getWidth() * s, img.getHeight() * s);
                  }
               } catch (IOException | RuntimeException x) {
                  // The next one, then.
               }
            }
         }

         return null;
      }

      /** One that stands still. */
      Pic still(String name) {
         Pic p = this.pic(name, 0);
         return p != null ? p : this.pic(name + "-0", 0);
      }

      /** The first of its moving ones, which knows the others, or the one that stands still. */
      Pic first(String name, int tallest) {
         Pic[] all = this.moving(name, tallest);
         if (all == null) {
            return null;
         }

         all[0].all = all;
         return all[0];
      }

      /** Never empty but null. */
      Pic[] moving(String name, int tallest) {
         List<Pic> out = new ArrayList<>();
         for (int i = 0; i < MOST_FRAMES && (i == 0 || this.dots < MOST_ALL); i++) {
            Pic p = this.pic(name + "-" + i, tallest);
            if (p == null) {
               break;
            }

            out.add(p);
         }

         if (out.isEmpty()) {
            Pic p = this.pic(name, tallest);
            return p == null ? null : new Pic[]{p};
         }

         return out.toArray(new Pic[0]);
      }

      @Override
      public void close() throws IOException {
         this.zip.close();
      }
   }

   private static BufferedImage decode(byte[] data, int tallest) throws IOException {
      try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(data))) {
         var all = ImageIO.getImageReaders(in);
         if (!all.hasNext()) {
            return null;
         }

         ImageReader r = all.next();
         try {
            r.setInput(in);
            int w = r.getWidth(0);
            int h = r.getHeight(0);
            ImageReadParam p = r.getDefaultReadParam();
            if (tallest > 0 && h > tallest) {
               h = tallest;
               p.setSourceRegion(new Rectangle(0, 0, w, h));
            }

            if ((long)w * h > MOST_DOTS) {
               return null;
            }

            BufferedImage img = r.read(0, p);
            BufferedImage out = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_ARGB);
            if (img.getColorModel().getColorSpace().getType() == java.awt.color.ColorSpace.TYPE_GRAY) {
               gray(img, out);
               return out;
            }

            Graphics2D g = out.createGraphics();
            // As it is, not laid over nothing: that would round the colors of what is half clear.
            g.setComposite(java.awt.AlphaComposite.Src);
            g.drawImage(img, 0, 0, null);
            g.dispose();
            return out;
         } finally {
            r.dispose();
         }
      }
   }

   /** Java takes grays for linear ones and would make them lighter than they are. */
   private static void gray(BufferedImage in, BufferedImage out) {
      var from = in.getRaster();
      int most = (1 << in.getColorModel().getComponentSize(0)) - 1;
      boolean clear = in.getColorModel().hasAlpha() && from.getNumBands() > 1;
      for (int y = 0; y < out.getHeight(); y++) {
         for (int x = 0; x < out.getWidth(); x++) {
            int v = from.getSample(x, y, 0) * 255 / most;
            int a = clear ? from.getSample(x, y, 1) * 255 / most : 255;
            out.setRGB(x, y, a << 24 | v << 16 | v << 8 | v);
         }
      }
   }

   // ------------------------------------------------------------------ the pictures

   /** A picture with how large it is meant to be, and copies in the sizes it is drawn in. */
   public static final class Pic {
      private final BufferedImage img;
      public final float w;
      public final float h;
      private final Map<Long, BufferedImage> sizes = new HashMap<>();
      private Pic[] all;
      /** A body in parts from above, none much higher than wide; null if it is none. */
      private Pic[] parts;
      private boolean cut;

      Pic(BufferedImage img, float w, float h) {
         this.img = img;
         this.w = w;
         this.h = h;
      }

      /** Which one is seen after so many milliseconds, with so many for each. */
      public Pic now(double ms, double each) {
         return this.all == null || this.all.length < 2 ? this : this.all[(int)((long)(Math.max(0.0, ms) / each) % this.all.length)];
      }

      public Pic[] parts() {
         return this.parts;
      }

      /** It was longer than is kept of it: its last part goes on. */
      public boolean cut() {
         return this.cut;
      }

      BufferedImage image() {
         return this.img;
      }

      /** All of its moving ones, or itself. */
      public Pic[] each() {
         return this.all == null ? new Pic[]{this} : this.all;
      }

      /** For a body that repeats. */
      private void part(int tallest) {
         if (this.all != null) {
            for (Pic p : this.all) {
               p.split(tallest);
            }
         } else {
            this.split(tallest);
         }
      }

      private void split(int tallest) {
         BufferedImage from = this.img;
         int w = from.getWidth();
         int h = from.getHeight();
         if (h < w) {
            // Often a single row: many of them make one part.
            int n = (w + h - 1) / h;
            from = new BufferedImage(w, h * n, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = from.createGraphics();
            for (int i = 0; i < n; i++) {
               g.drawImage(this.img, 0, i * h, null);
            }

            g.dispose();
            h *= n;
         }

         int most = Math.min(h, w * 24);
         this.cut = most < h || h >= tallest;
         int high = Math.max(1, w * 4);
         int n = Math.max(1, (most + high / 2) / high);
         float s = this.w / w;
         this.parts = new Pic[n];
         for (int i = 0; i < n; i++) {
            int y = i * high;
            int to = i == n - 1 ? most : y + high;
            this.parts[i] = new Pic(from.getSubimage(0, y, w, to - y), this.w, (to - y) * s);
         }
      }

      /** In this many dots. */
      public synchronized BufferedImage at(int w, int h) {
         w = Math.max(1, Math.min(4000, w));
         h = Math.max(1, Math.min(9000, h));
         if (w == this.img.getWidth() && h == this.img.getHeight()) {
            return this.img;
         }

         long key = (long)w << 32 | h;
         BufferedImage had = this.sizes.get(key);
         if (had == null) {
            if (this.sizes.size() > 11) {
               this.sizes.clear();
            }

            BufferedImage now = this.img;
            // Halves first: one large step would skip dots.
            while (now.getWidth() > w * 2 || now.getHeight() > h * 2) {
               now = scaled(now, Math.max(w, (now.getWidth() + 1) / 2), Math.max(h, (now.getHeight() + 1) / 2));
            }

            had = scaled(now, w, h);
            this.sizes.put(key, had);
         }

         return had;
      }

      /** The part of a copy that is to be seen, and where in it that begins. */
      public record Seen(BufferedImage image, int x, int y) {
      }

      private final Map<Long, Seen> seen = new HashMap<>();

      /** Like {@link #at}, without the empty edges: many pictures are as high as the screen, with a little at their foot. */
      public synchronized Seen seen(int w, int h) {
         long key = (long)w << 32 | h;
         Seen had = this.seen.get(key);
         if (had == null) {
            BufferedImage all = this.at(w, h);
            int left = all.getWidth();
            int right = -1;
            int up = -1;
            int low = -1;
            int[] line = new int[all.getWidth()];
            for (int y = 0; y < all.getHeight(); y++) {
               all.getRGB(0, y, line.length, 1, line, 0, line.length);
               int a = 0;
               while (a < line.length && line[a] >>> 24 == 0) {
                  a++;
               }

               if (a == line.length) {
                  continue;
               }

               int b = line.length - 1;
               while (line[b] >>> 24 == 0) {
                  b--;
               }

               up = up < 0 ? y : up;
               low = y;
               left = Math.min(left, a);
               right = Math.max(right, b);
            }

            if (this.seen.size() > 11) {
               this.seen.clear();
            }

            had = up < 0 ? new Seen(null, 0, 0) : new Seen(all.getSubimage(left, up, right - left + 1, low - up + 1), left, up);
            this.seen.put(key, had);
         }

         return had;
      }

      private static BufferedImage scaled(BufferedImage in, int w, int h) {
         BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE);
         Graphics2D g = out.createGraphics();
         g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
         g.drawImage(in, 0, 0, w, h, null);
         g.dispose();
         return out;
      }

      /** All of its moving ones in this color. */
      Pic tinted(Color tint) {
         Pic[] of = this.all == null ? new Pic[]{this} : this.all;
         Pic[] to = new Pic[of.length];
         for (int i = 0; i < of.length; i++) {
            to[i] = tint.getRGB() == -1 ? new Pic(of[i].img, of[i].w, of[i].h) : of[i].dyed(tint, false);
         }

         to[0].all = to;
         return to[0];
      }

      /** Lights are made to be added to what is behind them, often on black: black turns into nothing here. */
      Pic light() {
         return this.dyed(Color.WHITE, true);
      }

      private Pic dyed(Color tint, boolean light) {
         BufferedImage out = new BufferedImage(this.img.getWidth(), this.img.getHeight(), BufferedImage.TYPE_INT_ARGB);
         int[] line = new int[out.getWidth()];
         for (int y = 0; y < out.getHeight(); y++) {
            this.img.getRGB(0, y, line.length, 1, line, 0, line.length);
            for (int x = 0; x < line.length; x++) {
               int c = line[x];
               int r = (c >> 16 & 255) * tint.getRed() / 255;
               int g = (c >> 8 & 255) * tint.getGreen() / 255;
               int b = (c & 255) * tint.getBlue() / 255;
               int a = (c >>> 24) * tint.getAlpha() / 255;
               if (!light) {
                  line[x] = a << 24 | r << 16 | g << 8 | b;
                  continue;
               }

               int m = Math.max(r, Math.max(g, b));
               line[x] = m == 0 ? 0 : (c >>> 24) * m / 255 << 24 | r * 255 / m << 16 | g * 255 / m << 8 | b * 255 / m;
            }

            out.setRGB(0, y, line.length, 1, line, 0, line.length);
         }

         return new Pic(out, this.w, this.h);
      }
   }

   /** One lane. Null is what the skin does not have. */
   public static final class Lane {
      public float width;
      /** Before this lane. */
      public float gap;
      public Color ground;
      /** How thick the lines at its left and right are. */
      public float lineLeft;
      public float lineRight;
      public Pic key;
      public Pic keyDown;
      public Pic note;
      public Pic head;
      public Pic body;
      public Pic tail;
      public Pic light;
      /** The body is pulled to its length, instead of beginning at the end of the note and repeating. */
      public boolean pulled;
      public boolean tailTurned;
      /** How large the lights of a hit and of a held note are. */
      public float hitSize;
      public float holdSize;
   }

   /** The skin for one number of lanes. Lengths are in its own measure, in which the screen is 480 high. */
   public static final class Stage {
      public final List<Lane> lanes = new ArrayList<>();
      public float width;
      /** Where notes are hit, from the top. */
      public float line;
      public float scoreY;
      public float comboY;
      /** How wide a note is taken to be for its height: all are as high, also in lanes of several widths. */
      public float noteWide;
      public boolean keysUnder;
      public boolean marksLine;
      public Color lineColor;
      public Color between;
      /** Where the light of a pressed lane stands. */
      public float lightY;
      public double lightEach;
      public Pic left;
      public Pic right;
      public Pic bottom;
      public Pic hint;
      public Pic[] hit;
      public Pic[] hold;
      /** By {@link Play.Mark}. */
      public final Pic[][] marks = new Pic[Play.Mark.values().length][];
      /** 0 to 9, or null if one is missing. */
      public Pic[] digits;
      public float overlap;
      // What is only seen in the whole window: on the phone there is no room for it.
      /** Where the lanes begin, from the left. */
      public float start;
      public float barHigh;
      public Color barColor;
      /** 0 to 9, the point and the percent sign, for the score; null if a number is missing. */
      public Pic[] score;
      public float scoreOverlap;
      public Pic lifeBack;
      public Pic lifeFill;
      /** Where the filling lies in it. */
      public float lifeX;
      public float lifeY;
      public Pic[] bursts;
      /** 0: from the left, 1: from the right, 2: in turn. */
      public int burstSide;
      public Pic pauseBack;
      public Pic pauseGo;
      public Pic pauseAgain;
      public Pic pauseLeave;
      /** By {@link Play#grade}. */
      public final Map<String, Pic> grades = new HashMap<>();

      /** Has at least something for the lanes. */
      public boolean any() {
         return this.lanes.stream().anyMatch(l -> l.note != null || l.key != null);
      }
   }

   private static float number(String s, float other) {
      try {
         float f = s == null ? other : Float.parseFloat(s.strip());
         return Float.isFinite(f) ? f : other;
      } catch (NumberFormatException e) {
         return other;
      }
   }

   /** What is no number in a list counts as 0; what is not there is as usual. */
   private static float nth(String list, int i, float other) {
      String[] p = list == null ? new String[0] : list.split(",");
      return i < p.length ? number(p[i], 0.0F) : other;
   }

   private static Color color(String s, Color other) {
      String[] p = s == null ? new String[0] : s.split(",");
      if (p.length != 3 && p.length != 4) {
         return other;
      }

      int[] c = {0, 0, 0, 255};
      for (int i = 0; i < p.length; i++) {
         float v = number(p[i], -1.0F);
         if (v < 0.0F || v > 255.0F) {
            return other;
         }

         c[i] = (int)v;
      }

      return new Color(c[0], c[1], c[2], c[3]);
   }

   /** Grounds and the lines between lanes let through twice what they say. */
   private static Color twice(Color c) {
      return new Color(c.getRed(), c.getGreen(), c.getBlue(), c.getAlpha() * c.getAlpha() / 255);
   }

   /** Where nothing at all can not be meant. */
   private static Color seen(Color c) {
      return c.getAlpha() == 0 ? new Color(c.getRed(), c.getGreen(), c.getBlue()) : c;
   }

   /** Slow. */
   public static Stage stage(Path file, int n) throws IOException {
      return stage(file, n, false);
   }

   /** @param all also what is only for the whole window */
   public static Stage stage(Path file, int n, boolean all) throws IOException {
      try (Pack k = new Pack(file)) {
         Map<String, String> m = k.lanes(n);
         String says = k.section("general").get("Version");
         // Without a skin.ini it is like the newest, without a number in it like the first.
         float version = !k.all.containsKey("skin.ini") || "latest".equalsIgnoreCase(says) ? 2.7F : number(says, 1.0F);
         Stage s = new Stage();
         Map<String, Pic> had = new HashMap<>();
         Pic light = k.first(m.getOrDefault("StageLight", "mania-stage-light"), 0);
         Map<Color, Pic> lit = new HashMap<>();
         float least = Float.MAX_VALUE;
         for (int i = 0; i < n; i++) {
            Lane l = new Lane();
            // From the outside in the two kinds take turns; the one in the middle is on its own.
            String kind = n % 2 == 1 && i == n / 2 ? "S" : Math.min(i, n - 1 - i) % 2 == 0 ? "1" : "2";
            l.width = Math.max(4.0F, Math.min(400.0F, nth(m.get("ColumnWidth"), i, 30.0F)));
            least = Math.min(least, l.width);
            l.gap = i == 0 ? 0.0F : Math.max(-l.width, Math.min(200.0F, nth(m.get("ColumnSpacing"), i - 1, 0.0F)));
            l.ground = twice(color(m.get("Colour" + (i + 1)), Color.BLACK));
            l.lineLeft = Math.max(0.0F, Math.min(40.0F, nth(m.get("ColumnLineWidth"), i, 2.0F)));
            l.lineRight = version < 2.4F && i < n - 1 ? 0.0F : Math.max(0.0F, Math.min(40.0F, nth(m.get("ColumnLineWidth"), i + 1, 2.0F)));
            l.key = still(k, had, m.getOrDefault("KeyImage" + i, "mania-key" + kind));
            l.keyDown = still(k, had, m.getOrDefault("KeyImage" + i + "D", "mania-key" + kind + "D"));
            l.note = get(k, had, m.getOrDefault("NoteImage" + i, "mania-note" + kind));
            l.head = get(k, had, m.getOrDefault("NoteImage" + i + "H", "mania-note" + kind + "H"));
            l.head = l.head == null ? l.note : l.head;
            l.tail = get(k, had, m.getOrDefault("NoteImage" + i + "T", "mania-note" + kind + "T"));
            l.tail = l.tail == null ? l.head : l.tail;
            String style = m.getOrDefault("NoteBodyStyle" + i, m.get("NoteBodyStyle"));
            l.pulled = style == null ? version < 2.5F : style.equals("0") || style.equalsIgnoreCase("Stretch");
            String body = m.getOrDefault("NoteImage" + i + "L", "mania-note" + kind + "L");
            String as = "body " + l.pulled + body;
            if (!had.containsKey(as)) {
               Pic p = k.first(body, TALLEST);
               if (p != null && !l.pulled) {
                  p.part(TALLEST);
               }

               had.put(as, p);
            }

            l.body = had.get(as);
            l.tailTurned = version >= 2.5F && !m.getOrDefault("NoteFlipWhenUpsideDown" + i + "T", m.getOrDefault("NoteFlipWhenUpsideDownT", "1")).equals("0");
            l.light = light == null ? null : lit.computeIfAbsent(seen(color(m.get("ColourLight" + (i + 1)), Color.WHITE)), light::tinted);
            float wide = nth(m.get("LightingNWidth"), i, 0.0F);
            l.hitSize = version < 2.5F ? 1.0F : (wide > 0.0F ? wide : l.width) / 30.0F;
            wide = nth(m.get("LightingLWidth"), i, 0.0F);
            l.holdSize = version < 2.5F ? 1.0F : (wide > 0.0F ? wide : l.width) / 30.0F;
            s.width += l.width + l.gap;
            s.lanes.add(l);
         }

         s.line = Math.max(240.0F, Math.min(480.0F, number(m.get("HitPosition"), 402.0F)));
         s.lightY = number(m.get("LightPosition"), 413.0F);
         float each = m.containsKey("LightFramePerSecond") ? number(m.get("LightFramePerSecond"), 60.0F) : 60.0F;
         s.lightEach = 1000.0 / (each > 0.0F ? each : 24.0F);
         s.scoreY = number(m.get("ScorePosition"), 300.0F);
         s.comboY = number(m.get("ComboPosition"), 111.0F);
         s.noteWide = number(m.get("WidthForNoteHeightScale"), 0.0F);
         s.noteWide = s.noteWide > 0.0F ? s.noteWide : least;
         s.keysUnder = m.getOrDefault("KeysUnderNotes", "0").equals("1");
         s.lineColor = seen(color(m.get("ColourJudgementLine"), Color.WHITE));
         s.between = twice(color(m.get("ColourColumnLine"), Color.WHITE));
         s.left = k.still(m.getOrDefault("StageLeft", "mania-stage-left"));
         s.right = k.still(m.getOrDefault("StageRight", "mania-stage-right"));
         s.bottom = k.first(m.getOrDefault("StageBottom", "mania-stage-bottom"), 0);
         s.hint = k.still(m.getOrDefault("StageHint", "mania-stage-hint"));
         s.marksLine = m.getOrDefault("JudgementLine", "1").equals("1");
         s.hit = lights(k.moving(m.getOrDefault("LightingN", "lightingN"), 0));
         s.hold = lights(k.moving(m.getOrDefault("LightingL", "lightingL"), 0));
         String[] names = {"300g", "300", "200", "100", "0"};
         for (int i = 0; i < names.length; i++) {
            s.marks[i] = k.moving(m.getOrDefault("Hit" + names[i], "mania-hit" + names[i]), 0);
         }

         Map<String, String> f = k.section("fonts");
         s.overlap = number(f.get("ComboOverlap"), 0.0F);
         Pic[] digits = new Pic[10];
         boolean whole = true;
         for (int i = 0; i < 10; i++) {
            digits[i] = k.pic(f.getOrDefault("ComboPrefix", "score") + "-" + i, 0);
            whole &= digits[i] != null;
         }

         s.digits = whole ? digits : null;
         if (all) {
            more(k, m, f, s);
         }

         return s;
      }
   }

   private static void more(Pack k, Map<String, String> m, Map<String, String> f, Stage s) {
      s.start = number(m.get("ColumnStart"), 136.0F);
      s.barHigh = Math.max(0.0F, Math.min(20.0F, number(m.get("BarlineHeight"), 1.2F)));
      s.barColor = color(m.get("ColourBarline"), Color.WHITE);
      String prefix = f.getOrDefault("ScorePrefix", "score");
      s.scoreOverlap = number(f.get("ScoreOverlap"), 0.0F);
      s.score = new Pic[12];
      for (int i = 0; i < 12 && s.score != null; i++) {
         s.score[i] = k.pic(prefix + "-" + (i == 10 ? "dot" : i == 11 ? "percent" : String.valueOf(i)), 0);
         if (i < 10 && s.score[i] == null) {
            s.score = null;
         }
      }

      s.lifeBack = k.still("scorebar-bg");
      s.lifeFill = k.first("scorebar-colour", 0);
      boolean fresh = k.pic("scorebar-marker", 0) != null;
      s.lifeX = fresh ? 12.0F : 5.0F;
      s.lifeY = fresh ? 12.5F : 16.0F;
      s.bursts = k.moving("comboburst-mania", 0);
      s.burstSide = Math.max(0, Math.min(2, (int)number(m.get("ComboBurstStyle"), 1.0F)));
      s.pauseBack = k.still("pause-overlay");
      s.pauseGo = k.still("pause-continue");
      s.pauseAgain = k.still("pause-retry");
      s.pauseLeave = k.still("pause-back");
      for (String g : new String[]{"SS", "S", "A", "B", "C", "D"}) {
         Pic p = k.still("ranking-" + (g.equals("SS") ? "X" : g));
         if (p != null) {
            s.grades.put(g, p);
         }
      }
   }

   private static Pic get(Pack k, Map<String, Pic> had, String name) {
      // Lanes share pictures, and what was made smaller of them.
      if (!had.containsKey(name)) {
         had.put(name, k.first(name, 0));
      }

      return had.get(name);
   }

   private static Pic still(Pack k, Map<String, Pic> had, String name) {
      if (!had.containsKey("key " + name)) {
         had.put("key " + name, k.still(name));
      }

      return had.get("key " + name);
   }

   private static Pic[] lights(Pic[] all) {
      if (all == null) {
         return null;
      }

      Pic[] out = new Pic[all.length];
      for (int i = 0; i < all.length; i++) {
         out[i] = all[i].light();
      }

      return out;
   }
}
