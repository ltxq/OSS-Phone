package dev.ossphone.comms;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Makes a QR code of a short text: bytes, error correction M, versions 1 to 10. */
public final class QrCode {
   private static final int[] ECC = {0, 10, 16, 26, 18, 24, 16, 18, 22, 22, 26};
   private static final int[] BLOCKS = {0, 1, 1, 1, 2, 2, 4, 4, 4, 5, 5};

   private final int version;
   public final int size;
   private final boolean[][] dark;
   private final boolean[][] fixed;

   private QrCode(int version) {
      this.version = version;
      this.size = version * 4 + 17;
      this.dark = new boolean[this.size][this.size];
      this.fixed = new boolean[this.size][this.size];
   }

   public boolean dark(int x, int y) {
      return this.dark[y][x];
   }

   public static QrCode of(String text) {
      byte[] data = text.getBytes(StandardCharsets.UTF_8);
      for (int v = 1; v <= 10; v++) {
         int room = raw(v) / 8 - ECC[v] * BLOCKS[v];
         int count = v < 10 ? 8 : 16;
         if (4 + count + data.length * 8 <= room * 8) {
            QrCode q = new QrCode(v);
            q.patterns();
            q.place(blocks(v, words(data, room, count)));
            q.mask();
            return q;
         }
      }

      throw new IllegalArgumentException("too long for a QR code: " + data.length);
   }

   /** Bits for data and correction together. */
   private static int raw(int v) {
      int n = (16 * v + 128) * v + 64;
      if (v >= 2) {
         int k = v / 7 + 2;
         n -= (25 * k - 10) * k - 55;
         if (v >= 7) {
            n -= 36;
         }
      }

      return n;
   }

   private static byte[] words(byte[] data, int room, int count) {
      byte[] out = new byte[room];
      int at = put(out, 0, 4, 4);
      at = put(out, at, data.length, count);
      for (byte b : data) {
         at = put(out, at, b & 255, 8);
      }

      at += Math.min(4, room * 8 - at);
      for (int i = (at + 7) / 8, pad = 0xEC; i < room; i++, pad ^= 0xEC ^ 0x11) {
         out[i] = (byte)pad;
      }

      return out;
   }

   private static int put(byte[] out, int at, int value, int bits) {
      for (int i = bits - 1; i >= 0; i--, at++) {
         out[at >> 3] |= (byte)((value >> i & 1) << 7 - (at & 7));
      }

      return at;
   }

   private static byte[] blocks(int v, byte[] data) {
      int n = BLOCKS[v];
      int ecc = ECC[v];
      int small = data.length / n;
      int longer = data.length % n;
      byte[][] d = new byte[n][];
      byte[][] e = new byte[n][];
      for (int i = 0, at = 0; i < n; i++) {
         int len = small + (i >= n - longer ? 1 : 0);
         d[i] = Arrays.copyOfRange(data, at, at += len);
         e[i] = correction(d[i], ecc);
      }

      byte[] out = new byte[raw(v) / 8];
      int at = 0;
      for (int k = 0; k <= small; k++) {
         for (byte[] b : d) {
            if (k < b.length) {
               out[at++] = b[k];
            }
         }
      }

      for (int k = 0; k < ecc; k++) {
         for (byte[] b : e) {
            out[at++] = b[k];
         }
      }

      return out;
   }

   private static int times(int a, int b) {
      int r = 0;
      for (int i = 7; i >= 0; i--) {
         r = r << 1 ^ (r >> 7) * 0x11D;
         r ^= (b >> i & 1) * a;
      }

      return r;
   }

   private static byte[] correction(byte[] data, int n) {
      int[] by = new int[n];
      by[n - 1] = 1;
      for (int i = 0, root = 1; i < n; i++, root = times(root, 2)) {
         for (int j = 0; j < n; j++) {
            by[j] = times(by[j], root) ^ (j + 1 < n ? by[j + 1] : 0);
         }
      }

      byte[] rest = new byte[n];
      for (byte b : data) {
         int f = (b ^ rest[0]) & 255;
         System.arraycopy(rest, 1, rest, 0, n - 1);
         rest[n - 1] = 0;
         for (int j = 0; j < n; j++) {
            rest[j] ^= (byte)times(by[j], f);
         }
      }

      return rest;
   }

   private void set(int x, int y, boolean on) {
      this.dark[y][x] = on;
      this.fixed[y][x] = true;
   }

   private void patterns() {
      int s = this.size;
      for (int i = 0; i < s; i++) {
         this.set(6, i, i % 2 == 0);
         this.set(i, 6, i % 2 == 0);
      }

      for (int[] c : new int[][]{{3, 3}, {s - 4, 3}, {3, s - 4}}) {
         for (int dy = -4; dy <= 4; dy++) {
            for (int dx = -4; dx <= 4; dx++) {
               int far = Math.max(Math.abs(dx), Math.abs(dy));
               int x = c[0] + dx;
               int y = c[1] + dy;
               if (x >= 0 && x < s && y >= 0 && y < s) {
                  this.set(x, y, far != 2 && far != 4);
               }
            }
         }
      }

      if (this.version >= 2) {
         int k = this.version / 7 + 2;
         int step = (this.version * 4 + k * 2 + 1) / (k * 2 - 2) * 2;
         int[] at = new int[k];
         at[0] = 6;
         for (int i = k - 1, p = s - 7; i >= 1; i--, p -= step) {
            at[i] = p;
         }

         for (int i = 0; i < k; i++) {
            for (int j = 0; j < k; j++) {
               if (i == 0 && j == 0 || i == 0 && j == k - 1 || i == k - 1 && j == 0) {
                  continue;
               }

               for (int dy = -2; dy <= 2; dy++) {
                  for (int dx = -2; dx <= 2; dx++) {
                     this.set(at[i] + dx, at[j] + dy, Math.max(Math.abs(dx), Math.abs(dy)) != 1);
                  }
               }
            }
         }
      }

      this.format(0);
      if (this.version >= 7) {
         int r = this.version;
         for (int i = 0; i < 12; i++) {
            r = r << 1 ^ (r >> 11) * 0x1F25;
         }

         int bits = this.version << 12 | r;
         for (int i = 0; i < 18; i++) {
            boolean on = (bits >> i & 1) != 0;
            this.set(s - 11 + i % 3, i / 3, on);
            this.set(i / 3, s - 11 + i % 3, on);
         }
      }
   }

   /** Error correction M has the number 0. */
   private void format(int mask) {
      int r = mask;
      for (int i = 0; i < 10; i++) {
         r = r << 1 ^ (r >> 9) * 0x537;
      }

      int bits = (mask << 10 | r) ^ 0x5412;
      int s = this.size;
      for (int i = 0; i < 15; i++) {
         boolean on = (bits >> i & 1) != 0;
         if (i < 6) {
            this.set(8, i, on);
         } else if (i < 8) {
            this.set(8, i + 1, on);
         } else if (i == 8) {
            this.set(7, 8, on);
         } else {
            this.set(14 - i, 8, on);
         }

         if (i < 8) {
            this.set(s - 1 - i, 8, on);
         } else {
            this.set(8, s - 15 + i, on);
         }
      }

      this.set(8, s - 8, true);
   }

   private void place(byte[] all) {
      int i = 0;
      for (int right = this.size - 1; right >= 1; right -= 2) {
         if (right == 6) {
            right = 5;
         }

         for (int v = 0; v < this.size; v++) {
            for (int j = 0; j < 2; j++) {
               int x = right - j;
               int y = (right + 1 & 2) == 0 ? this.size - 1 - v : v;
               if (!this.fixed[y][x] && i < all.length * 8) {
                  this.dark[y][x] = (all[i >> 3] >> 7 - (i & 7) & 1) != 0;
                  i++;
               }
            }
         }
      }
   }

   private void mask() {
      int best = 0;
      int least = Integer.MAX_VALUE;
      for (int m = 0; m < 8; m++) {
         this.flip(m);
         this.format(m);
         int p = this.penalty();
         if (p < least) {
            least = p;
            best = m;
         }

         this.flip(m);
      }

      this.flip(best);
      this.format(best);
   }

   private void flip(int m) {
      for (int y = 0; y < this.size; y++) {
         for (int x = 0; x < this.size; x++) {
            boolean f = switch (m) {
               case 0 -> (x + y) % 2 == 0;
               case 1 -> y % 2 == 0;
               case 2 -> x % 3 == 0;
               case 3 -> (x + y) % 3 == 0;
               case 4 -> (x / 3 + y / 2) % 2 == 0;
               case 5 -> x * y % 2 + x * y % 3 == 0;
               case 6 -> (x * y % 2 + x * y % 3) % 2 == 0;
               default -> ((x + y) % 2 + x * y % 3) % 2 == 0;
            };
            this.dark[y][x] ^= f && !this.fixed[y][x];
         }
      }
   }

   /** Long lines and blocks of one colour are hard to read. */
   private int penalty() {
      int p = 0;
      int count = 0;
      for (int a = 0; a < this.size; a++) {
         int across = 0;
         int down = 0;
         for (int b = 0; b < this.size; b++) {
            across = b > 0 && this.dark[a][b] == this.dark[a][b - 1] ? across + 1 : 1;
            down = b > 0 && this.dark[b][a] == this.dark[b - 1][a] ? down + 1 : 1;
            p += (across == 5 ? 3 : across > 5 ? 1 : 0) + (down == 5 ? 3 : down > 5 ? 1 : 0);
            count += this.dark[a][b] ? 1 : 0;
            if (a > 0 && b > 0 && this.dark[a][b] == this.dark[a - 1][b] && this.dark[a][b] == this.dark[a][b - 1] && this.dark[a][b] == this.dark[a - 1][b - 1]) {
               p += 3;
            }
         }
      }

      return p + Math.abs(count * 20 - this.size * this.size * 10) / (this.size * this.size) * 10;
   }
}
