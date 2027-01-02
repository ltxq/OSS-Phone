package dev.ossphone.os.icons;

import dev.ossphone.os.Device;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

/**
 * Blocky tiles with items on them. The items are the game's own, read from it as the resource pack has them; what the
 * game has no item for is drawn here dot by dot.
 */
final class CraftIcons {
   /** Dots along a side of the tile; an item is 16 of them. */
   private static final int SIDE = 24;
   private static final int EDGE = 0xFF14151B;
   /** App, colour of its tile, and its item (null: drawn here). */
   private static final Map<String, Look> LOOKS = new HashMap<>();
   private static final Map<String, BufferedImage> ITEMS = new java.util.concurrent.ConcurrentHashMap<>();
   private static volatile BufferedImage face;
   private static int revision;
   private static long asked;

   private record Look(int color, String item) {
   }

   static {
      look("weather", 0x4FA3E8, null);
      look("maps", 0x5E9A45, "item/filled_map");
      look("clock", 0x46506E, "item/clock_00");
      look("calendar", 0x8C95A8, null);
      look("notes", 0xB98A4B, "item/writable_book");
      look("calculator", 0xC46A2B, null);
      look("convert", 0x3C8D5A, null);
      look("atelier", 0xE8557A, null);
      look("recorder", 0x3A3E4C, null);
      look("brain", 0x5B3FC4, null);
      look("translate", 0x1F9A8E, "item/knowledge_book");
      look("phone", 0x3E9E4A, null);
      look("contacts", 0x9C7350, null);
      look("messages", 0x4767C9, null);
      look("tiktok", 0x2C2E38, null);
      look("metube", 0x9E2B30, null);
      look("browser", 0x3B8FA8, "item/compass_16");
      look("air", 0x74C9D6, "item/ender_pearl");
      look("music", 0xA83E5C, "item/music_disc_pigstep");
      look("rush", 0x6A4FA3, "item/minecart");
      look("pool", 0x2F74C4, null);
      look("chess", 0x7A5638, null);
      look("sports", 0xE8662E, null);
      look("niamania", 0x86CFF5, "block/note_block");
      look("store", 0xD9DCE4, "item/emerald");
      look("camera", 0x55606E, "item/spyglass");
      look("photos", 0xD6B25A, null);
      look("settings", 0x6B7078, null);
   }

   private CraftIcons() {
   }

   private static void look(String id, int color, String item) {
      LOOKS.put(id, new Look(color, item));
   }

   /** Every app that has an icon. */
   static java.util.Set<String> ids() {
      return LOOKS.keySet();
   }

   /** Whether all of the game's pictures are here. */
   static boolean complete() {
      return LOOKS.values().stream().allMatch(l -> l.item == null || ITEMS.containsKey(l.item)) && face != null;
   }

   /** Asks the game for its pictures now and then (they come a moment later); changes when there are new ones. */
   static int revision() {
      long now = System.currentTimeMillis();
      boolean all = ITEMS.size() >= 9 && face != null;
      if (now - asked > (all ? 3000L : 300L)) {
         asked = now;
         for (Look look : LOOKS.values()) {
            if (look.item != null) {
               BufferedImage image = Device.get().texture(look.item);
               // Empty for a moment while the game reads another resource pack: keep the old one.
               if (image != null && ITEMS.put(look.item, image) != image) {
                  revision++;
               }
            }
         }

         Device.Skin skin = Device.get().skin();
         if (skin != null && skin.image() != face) {
            face = skin.image();
            revision++;
         }
      }

      return revision;
   }

   /** The tile without its corner dots. */
   static Shape shape(float x, float y, float size) {
      float u = size / SIDE;
      Path2D.Float p = new Path2D.Float();
      float[][] corner = {{0, 2}, {1, 2}, {1, 1}, {2, 1}, {2, 0}};
      for (int side = 0; side < 4; side++) {
         for (int i = 0; i < 5; i++) {
            float a = corner[i][0];
            float b = corner[i][1];
            float px = switch (side) {
               case 0 -> a;
               case 1 -> SIDE - b;
               case 2 -> SIDE - a;
               default -> b;
            };
            float py = switch (side) {
               case 0 -> b;
               case 1 -> a;
               case 2 -> SIDE - b;
               default -> SIDE - a;
            };
            if (side == 0 && i == 0) {
               p.moveTo(x + px * u, y + py * u);
            } else {
               p.lineTo(x + px * u, y + py * u);
            }
         }
      }

      p.closePath();
      return p;
   }

   /** Null while the game's picture for it is missing. */
   static BufferedImage make(String id, int px) {
      Look look = LOOKS.get(id);
      BufferedImage item = null;
      if (look == null) {
         return null;
      } else if (look.item != null) {
         item = ITEMS.get(look.item);
      } else if (id.equals("contacts")) {
         item = head();
      } else {
         item = new Dots().draw(id);
      }

      if (item == null) {
         return null;
      }

      // Items of finer resource packs keep all their dots.
      int side = Math.min(item.getWidth(), item.getHeight());
      int k = Math.max(1, side / 16);
      int n = SIDE * k;
      int[] out = new int[n * n];
      for (int y = 0; y < n; y++) {
         for (int x = 0; x < n; x++) {
            out[y * n + x] = tile(x / k, y / k, look.color);
         }
      }

      int[] dots = item.getRGB(0, 0, side, side, null, 0, side);
      int at = (n - side) / 2;
      for (int pass = 0; pass < 2; pass++) {
         int d = pass == 0 ? k : 0;
         for (int y = 0; y < side; y++) {
            for (int x = 0; x < side; x++) {
               int c = dots[y * side + x];
               int to = (at + y + d) * n + at + x + d;
               if (c >>> 24 > 20) {
                  out[to] = pass == 0 ? mix(out[to], 0xFF000000, 0.42F) : mix(out[to], c | 0xFF000000, (c >>> 24) / 255.0F);
               }
            }
         }
      }

      return fit(out, n, px);
   }

   /** One dot of the tile: a dark line around, lit above and on the left, dark below, a few specks. */
   private static int tile(int x, int y, int color) {
      int m = SIDE - 1;
      int cx = Math.min(x, m - x);
      int cy = Math.min(y, m - y);
      if (cx + cy < 2) {
         return 0;
      } else if (cx == 0 || cy == 0 || cx + cy == 2) {
         return EDGE;
      }

      int full = 0xFF000000 | color;
      if (y >= m - 2) {
         return mix(full, 0xFF000000, 0.42F);
      } else if (y == 1) {
         return mix(full, 0xFFFFFFFF, 0.5F);
      } else if (x == 1) {
         return mix(full, 0xFFFFFFFF, 0.28F);
      } else if (x == m - 1) {
         return mix(full, 0xFF000000, 0.24F);
      }

      int speck = (x * 73 ^ y * 151 ^ x * y * 31) % 11;
      int c = mix(mix(full, 0xFFFFFFFF, 0.12F), mix(full, 0xFF000000, 0.14F), y / (float)m);
      return speck == 0 ? mix(c, 0xFF000000, 0.09F) : speck == 1 ? mix(c, 0xFFFFFFFF, 0.09F) : c;
   }

   private static int mix(int a, int b, float k) {
      int r = Math.round((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * k);
      int g = Math.round((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * k);
      int l = Math.round((a & 255) + ((b & 255) - (a & 255)) * k);
      return 0xFF000000 | r << 16 | g << 8 | l;
   }

   /** Any size, each dot of the result the average of what it covers: even dots, whatever the size. */
   private static BufferedImage fit(int[] from, int n, int px) {
      BufferedImage out = new BufferedImage(px, px, BufferedImage.TYPE_INT_ARGB);
      double step = n / (double)px;
      for (int y = 0; y < px; y++) {
         for (int x = 0; x < px; x++) {
            double a = 0.0;
            double r = 0.0;
            double g = 0.0;
            double b = 0.0;
            for (int j = (int)(y * step); j < Math.min(n, (y + 1) * step); j++) {
               double h = Math.min(j + 1, (y + 1) * step) - Math.max(j, y * step);
               for (int i = (int)(x * step); i < Math.min(n, (x + 1) * step); i++) {
                  int c = from[j * n + i];
                  double part = h * (Math.min(i + 1, (x + 1) * step) - Math.max(i, x * step)) * (c >>> 24);
                  a += part;
                  r += part * (c >> 16 & 255);
                  g += part * (c >> 8 & 255);
                  b += part * (c & 255);
               }
            }

            if (a > 0.0) {
               int alpha = (int)Math.min(255L, Math.round(a / (step * step)));
               out.setRGB(x, y, alpha << 24 | (int)Math.round(r / a) << 16 | (int)Math.round(g / a) << 8 | (int)Math.round(b / a));
            }
         }
      }

      return out;
   }

   /** The player's own face, with the hat. */
   private static BufferedImage head() {
      BufferedImage out = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
      if (face == null) {
         return new Dots().draw("contacts");
      }

      Graphics2D g = out.createGraphics();
      g.drawImage(face, 0, 0, 16, 16, 8, 8, 16, 16, null);
      g.drawImage(face, 0, 0, 16, 16, 40, 8, 48, 16, null);
      g.dispose();
      return out;
   }

   /** Small drawings of 16 x 16 dots with a dark line around them, like the game's items. */
   private static final class Dots {
      private final int[] dots = new int[256];

      private void dot(int x, int y, int rgb) {
         if (x >= 0 && x < 16 && y >= 0 && y < 16) {
            this.dots[y * 16 + x] = 0xFF000000 | rgb;
         }
      }

      private void box(int x, int y, int w, int h, int rgb) {
         for (int i = 0; i < w * h; i++) {
            this.dot(x + i % w, y + i / w, rgb);
         }
      }

      private void disc(double cx, double cy, double r, int rgb) {
         for (int i = 0; i < 256; i++) {
            if (Math.hypot(i % 16 + 0.5 - cx, i / 16 + 0.5 - cy) <= r) {
               this.dot(i % 16, i / 16, rgb);
            }
         }
      }

      private void rows(int x, int y, Map<Character, Integer> colors, String... rows) {
         for (int r = 0; r < rows.length; r++) {
            for (int c = 0; c < rows[r].length(); c++) {
               Integer rgb = colors.get(rows[r].charAt(c));
               if (rgb != null) {
                  this.dot(x + c, y + r, rgb);
               }
            }
         }
      }

      private void around(int rgb) {
         int[] was = this.dots.clone();
         for (int i = 0; i < 256; i++) {
            int x = i % 16;
            int y = i / 16;
            if (was[i] == 0 && (x > 0 && was[i - 1] != 0 || x < 15 && was[i + 1] != 0 || y > 0 && was[i - 16] != 0 || y < 15 && was[i + 16] != 0)) {
               this.dot(x, y, rgb);
            }
         }
      }

      BufferedImage draw(String id) {
         switch (id) {
            case "weather" -> {
               this.disc(10.5, 5.5, 4.3, 0xFFD23B);
               this.disc(10.0, 5.0, 2.6, 0xFFF08A);
               this.box(1, 10, 13, 4, 0xF4F8FF);
               this.box(3, 8, 8, 2, 0xFFFFFF);
               this.box(4, 7, 4, 1, 0xFFFFFF);
               this.box(1, 13, 13, 1, 0xB9CBE4);
               this.around(0x24406B);
            }
            case "calendar" -> {
               this.box(2, 2, 12, 12, 0xF6F3EA);
               this.box(2, 2, 12, 3, 0xD8392F);
               this.box(2, 2, 12, 1, 0xF26A5C);
               this.box(2, 13, 12, 1, 0xCFC8B6);
               this.box(4, 1, 1, 2, 0xE8ECF4);
               this.box(11, 1, 1, 2, 0xE8ECF4);
               String day = String.valueOf(LocalDate.now().getDayOfMonth());
               int x = 8 - (day.length() * 4 - 1) / 2 - (day.length() == 1 ? 0 : 1);
               for (char c : day.toCharArray()) {
                  int bits = new int[]{0x7B6F, 0x2C97, 0x73E7, 0x73CF, 0x5BC9, 0x79CF, 0x79EF, 0x7249, 0x7BEF, 0x7BCF}[c - '0'];
                  for (int i = 0; i < 15; i++) {
                     if ((bits >> 14 - i & 1) == 1) {
                        this.dot(x + i % 3, 7 + i / 3, 0x2B2C36);
                     }
                  }

                  x += 4;
               }

               this.around(0x33201F);
            }
            case "brain" -> {
               // Three pieces lie, the fourth is on its way down.
               this.box(3, 8, 5, 5, 0x3FB4F0);
               this.box(3, 8, 5, 1, 0x8FDCFF);
               this.box(8, 8, 5, 5, 0xFFC23A);
               this.box(8, 8, 5, 1, 0xFFE58C);
               this.box(3, 3, 5, 5, 0xEF5A86);
               this.box(3, 3, 5, 1, 0xFF9DB8);
               this.box(9, 1, 5, 5, 0xF2F0FF);
               this.box(9, 5, 5, 1, 0xC4BCEB);
               this.around(0x241650);
            }
            case "atelier" -> {
               // A brush across, and the line it has just drawn.
               for (int i = 0; i < 6; i++) {
                  this.box(8 + i, 7 - i, 2, 2, i < 1 ? 0xC9CED8 : 0xB9743A);
                  this.box(8 + i, 7 - i, 1, 1, i < 1 ? 0xF2F5FA : 0xDB9A5B);
               }

               this.box(5, 8, 4, 3, 0xFFD24A);
               this.box(4, 10, 3, 2, 0xFFD24A);
               this.box(5, 8, 2, 1, 0xFFE99A);
               this.box(2, 12, 11, 2, 0xFFFFFF);
               this.box(11, 11, 3, 1, 0xFFFFFF);
               this.around(0x5A1530);
            }
            case "recorder" -> {
               // What a voice looks like, and where it is now.
               int[] high = {2, 4, 8, 5, 10, 6, 3};
               for (int i = 0; i < high.length; i++) {
                  this.box(1 + i * 2, 8 - high[i] / 2, 1, high[i], i == 4 ? 0xFF4B4B : 0xFFFFFF);
               }

               this.box(9, 2, 1, 1, 0xFF9A8A);
               this.around(0x14161E);
            }
            case "convert" -> {
               // One arrow there, one back, over a ruler.
               this.box(2, 3, 9, 2, 0xFFFFFF);
               this.box(10, 1, 1, 6, 0xFFFFFF);
               this.box(11, 2, 1, 4, 0xFFFFFF);
               this.box(12, 3, 2, 2, 0xE4E8F0);
               this.box(5, 8, 9, 2, 0xFFD24A);
               this.box(5, 6, 1, 6, 0xFFD24A);
               this.box(4, 7, 1, 4, 0xFFD24A);
               this.box(2, 8, 2, 2, 0xE0A92C);
               this.around(0x1E3A28);
            }
            case "calculator" -> {
               this.box(3, 1, 10, 14, 0x5A6072);
               this.box(3, 1, 10, 1, 0x8088A0);
               this.box(3, 14, 10, 1, 0x3C4152);
               this.box(4, 3, 8, 2, 0x9CE58A);
               this.box(4, 3, 8, 1, 0x6FB868);
               for (int i = 0; i < 9; i++) {
                  int x = 4 + i % 3 * 3;
                  int y = 6 + i / 3 * 3;
                  this.box(x, y, 2, 2, i % 3 == 2 ? 0xFFA52E : 0xEDEFF5);
                  this.box(x, y + 1, 2, 1, i % 3 == 2 ? 0xD97A12 : 0xB9BECC);
               }

               this.around(0x1E202A);
            }
            case "phone" -> {
               this.rows(1, 1, Map.of('w', 0xFFFFFF, 'g', 0xC5CDD8, 'd', 0x8E98A8),
                  ".www..........",
                  "wwwwg.........",
                  "wwwwg.........",
                  "wwwwg.........",
                  "wwwgg.........",
                  "wwwg..........",
                  "wwwg..........",
                  ".wwwg.........",
                  ".wwwwg........",
                  "..wwwwg..ww...",
                  "...wwwwwwwwww.",
                  "....wwwwwwwwwg",
                  ".....gwwwwwwgd",
                  ".......gggggd.");
               this.around(0x173C1E);
            }
            case "contacts" -> {
               this.box(4, 1, 8, 8, 0xC58C6A);
               this.box(4, 1, 8, 3, 0x4A2F1C);
               this.box(5, 5, 2, 1, 0xFFFFFF);
               this.box(9, 5, 2, 1, 0xFFFFFF);
               this.dot(6, 5, 0x4A3FA8);
               this.dot(9, 5, 0x4A3FA8);
               this.box(2, 10, 12, 5, 0x2BA7A7);
               this.around(0x2A1D14);
            }
            case "messages" -> {
               this.box(2, 2, 12, 8, 0xFFFFFF);
               this.box(1, 3, 14, 6, 0xFFFFFF);
               this.box(2, 9, 12, 1, 0xC3CFEE);
               this.box(3, 10, 4, 1, 0xFFFFFF);
               this.box(3, 11, 3, 1, 0xFFFFFF);
               this.box(3, 12, 1, 1, 0xC3CFEE);
               for (int i = 0; i < 3; i++) {
                  this.box(4 + i * 3, 5, 2, 2, 0x4767C9);
               }

               this.around(0x1B2650);
            }
            case "tiktok" -> {
               for (int i = 0; i < 3; i++) {
                  int d = i == 0 ? -1 : i == 1 ? 1 : 0;
                  int c = i == 0 ? 0x25F4EE : i == 1 ? 0xFE2C55 : 0xFFFFFF;
                  this.box(8 + d, 2 + d, 2, 9, c);
                  this.box(10 + d, 4 + d, 1, 2, c);
                  this.box(11 + d, 5 + d, 2, 2, c);
                  this.box(4 + d, 9 + d, 5, 4, c);
                  this.box(5 + d, 8 + d, 4, 6, c);
               }
            }
            case "photos" -> {
               this.box(1, 2, 14, 12, 0x9A6A3A);
               this.box(1, 2, 14, 1, 0xC08F55);
               this.box(1, 13, 14, 1, 0x6B4524);
               this.box(2, 3, 12, 10, 0x7CC4F5);
               this.box(2, 3, 12, 3, 0x5AAEEE);
               this.box(10, 4, 2, 2, 0xFFE066);
               this.rows(2, 6, Map.of('w', 0xF4F8FF, 's', 0x8A93A5, 'g', 0x4E9B3C, 'd', 0x35752B),
                  "...ww.......",
                  "..swws......",
                  ".ssssss..g..",
                  "sssssss.ggg.",
                  "ggsssgggggdg",
                  "ggggggggddgg",
                  "gdggddgggggg");
               this.around(0x2E1C10);
            }
            case "chess" -> {
               this.rows(3, 1, Map.of('x', 0xF3E9D6, 'l', 0xFFFFFF, 's', 0xC9B795, 'e', 0x2A1D14),
                  "...x......",
                  "...xxx....",
                  "..xxxxxx..",
                  ".lxexxxxs.",
                  "lxxxxxxxs.",
                  "xxxxxxxxxs",
                  "xx..xxxxxs",
                  "...xxxxxxs",
                  "..xxxxxxxs",
                  "..xxxxxxs.");
               this.box(4, 11, 9, 1, 0xC9B795);
               this.box(3, 12, 11, 2, 0xF3E9D6);
               this.box(3, 13, 11, 1, 0xC9B795);
               this.around(0x24170E);
            }
            case "pool" -> {
               this.disc(8.0, 8.0, 6.6, 0x191A20);
               this.disc(7.0, 6.6, 4.6, 0x2B2D37);
               this.disc(8.0, 8.4, 3.7, 0xF4F1E6);
               this.rows(6, 6, Map.of('x', 0x14151A), ".xx.", "x..x", ".xx.", "x..x", ".xx.");
               this.box(4, 3, 2, 1, 0xC9D3E6);
               this.box(3, 4, 1, 2, 0x8E98AD);
               this.around(0x06070A);
            }
            case "sports" -> {
               // A bowling pin and a tennis ball.
               this.rows(3, 1, Map.of('x', 0xF6F4EC, 's', 0xC3C6D2, 'r', 0xD8362C),
                  ".xxs..",
                  ".xxs..",
                  ".xxs..",
                  ".rrr..",
                  ".xxs..",
                  ".rrr..",
                  "xxxxs.",
                  "xxxxxs",
                  "xxxxxs",
                  "xxxxxs",
                  "xxxxxs",
                  "xxxxs.",
                  ".xxs..");
               this.disc(11.0, 11.0, 3.2, 0xD6EE3E);
               this.box(9, 9, 2, 1, 0xF2FF8E);
               this.box(9, 11, 1, 2, 0xFFFFFF);
               this.box(12, 10, 1, 2, 0xFFFFFF);
               this.around(0x401408);
            }
            case "metube" -> {
               this.rows(4, 1, Map.of('x', 0xD7DBE4), "x......x", ".x....x.", "..x..x..");
               this.box(1, 4, 14, 10, 0xE9ECF2);
               this.box(1, 13, 14, 1, 0xA9AFBF);
               this.box(2, 5, 12, 7, 0xE23A3A);
               this.box(2, 5, 12, 1, 0xF56A5E);
               this.rows(6, 6, Map.of('x', 0xFFFFFF), "xx...", "xxxx.", "xxxxx", "xxxx.", "xx...");
               this.around(0x350F12);
            }
            default -> {
               // A gear.
               this.disc(8.0, 8.0, 5.1, 0xC9CED8);
               for (int i = 0; i < 4; i++) {
                  this.box(new int[]{7, 7, 1, 13}[i], new int[]{1, 13, 7, 7}[i], 2, 2, 0xC9CED8);
                  this.box(i % 2 == 0 ? 3 : 11, i < 2 ? 3 : 11, 2, 2, 0xC9CED8);
               }

               for (int i = 0; i < 256; i++) {
                  // Lit from above, dark below.
                  if (this.dots[i] != 0) {
                     this.dots[i] = mix(this.dots[i], i / 16 < 8 ? 0xFFFFFFFF : 0xFF5A6072, Math.abs(i / 16 - 7.5F) * 0.075F);
                  }
               }

               this.disc(8.0, 8.0, 2.6, 0x3A3F4B);
               this.around(0x24272F);
            }
         }

         BufferedImage image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
         image.setRGB(0, 0, 16, 16, this.dots, 0, 16);
         return image;
      }
   }
}
