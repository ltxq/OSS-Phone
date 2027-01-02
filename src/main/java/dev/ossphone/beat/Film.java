package dev.ossphone.beat;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The video behind a song. Browsers play MP4 and WebM; older songs have theirs in an AVI or FLV file. Mostly the pictures in
 * it are of a kind that browsers know (H.264), so they are put into an MP4 as they are, which takes no time and costs nothing.
 */
final class Film {
   private static final int MOST_PICTURES = 200_000;
   private static final int MOST_ONE = 16 << 20;

   private record Sample(long at, int size, long time, long shift, boolean key) {
   }

   private final List<Sample> samples = new ArrayList<>();
   private final RandomAccessFile in;
   private final RandomAccessFile out;
   private byte[] setup;
   private int width;
   private int height;
   private long scale = 1000L;

   private Film(RandomAccessFile in, RandomAccessFile out) {
      this.in = in;
      this.out = out;
   }

   /** Slow. Makes of the file one that a browser plays; false if that can not be: then there is none. */
   static boolean ready(Path from, Path to) throws IOException {
      byte[] head = new byte[12];
      try (RandomAccessFile in = new RandomAccessFile(from.toFile(), "r")) {
         if (in.length() < 64L) {
            return false;
         }

         in.readFully(head);
         String kind = new String(head, StandardCharsets.ISO_8859_1);
         boolean avi = kind.startsWith("RIFF") && kind.endsWith("AVI ");
         if (!avi && !kind.startsWith("FLV")) {
            if (kind.startsWith("ftyp", 4) || kind.startsWith("\u001AE\u00DF\u00A3")) {
               in.close();
               Files.copy(from, to);
               return true;
            }

            return false;
         }

         try (RandomAccessFile out = new RandomAccessFile(to.toFile(), "rw")) {
            Film f = new Film(in, out);
            f.begin();
            if (avi) {
               f.avi();
            } else {
               f.flv();
            }

            if (f.setup != null && !f.samples.isEmpty()) {
               f.end();
               return true;
            }
         }
      } catch (java.io.EOFException | IndexOutOfBoundsException e) {
         // Not what it says it is.
      }

      Files.deleteIfExists(to);
      return false;
   }

   // ------------------------------------------------------------------ out of the old files

   private int small() throws IOException {
      return Integer.reverseBytes(this.in.readInt());
   }

   private void put(byte[] data, int from, int size, long time, long shift, boolean key) throws IOException {
      if (this.samples.size() >= MOST_PICTURES) {
         throw new IOException("Too long");
      }

      this.samples.add(new Sample(this.out.getFilePointer(), size, time, shift, key));
      this.out.write(data, from, size);
   }

   private void flv() throws IOException {
      this.in.seek(5L);
      long at = Integer.toUnsignedLong(this.in.readInt()) + 4L;
      long end = this.in.length();
      while (at + 11L <= end) {
         this.in.seek(at);
         int type = this.in.readUnsignedByte() & 31;
         int size = this.in.readUnsignedShort() << 8 | this.in.readUnsignedByte();
         long time = this.in.readUnsignedShort() << 8 | this.in.readUnsignedByte();
         time |= (long)this.in.readUnsignedByte() << 24;
         this.in.skipBytes(3);
         at += 15L + size;
         if (type != 9 || size < 6 || at - 4L > end) {
            continue;
         }

         byte[] d = new byte[size];
         this.in.readFully(d);
         if ((d[0] & 15) != 7) {
            return;
         }

         if (d[1] == 0 && this.setup == null && size > 12) {
            this.setup = Arrays.copyOfRange(d, 5, size);
            this.size(Arrays.copyOfRange(this.setup, 8, 8 + ((this.setup[6] & 255) << 8 | this.setup[7] & 255)));
         } else if (d[1] == 1 && this.setup != null) {
            int shift = (d[2] << 16) | (d[3] & 255) << 8 | d[4] & 255;
            this.put(d, 5, size - 5, time, shift, d[0] >> 4 == 1);
         }
      }
   }

   /** One as it lies in the file, before it is known when it is shown. */
   private final List<Integer> order = new ArrayList<>();
   private int films = -1;
   private int slot;
   private long each = 1L;

   private void avi() throws IOException {
      long at = 0L;
      while (at + 12L <= this.in.length()) {
         this.in.seek(at);
         int id = this.in.readInt();
         long size = Integer.toUnsignedLong(this.small());
         if (id != 0x52494646) {
            break;
         }

         this.list(at + 12L, Math.min(this.in.length(), at + 8L + size), new int[]{0});
         at += 8L + size + (size & 1L);
      }

      this.sort();
   }

   private void list(long at, long end, int[] streams) throws IOException {
      int kind = 0;
      while (at + 8L <= end) {
         this.in.seek(at);
         int id = this.in.readInt();
         long size = Integer.toUnsignedLong(this.small());
         long next = at + 8L + size + (size & 1L);
         if (id == 0x4C495354) {
            int what = this.in.readInt();
            if (what == 0x6864726C || what == 0x7374726C || what == 0x6D6F7669 || what == 0x72656320) {
               this.list(at + 12L, Math.min(end, at + 8L + size), streams);
            }
         } else if (id == 0x73747268 && size >= 28L) {
            kind = this.in.readInt();
            this.in.skipBytes(16);
            long scale = Integer.toUnsignedLong(this.small());
            long rate = Integer.toUnsignedLong(this.small());
            if (kind == 0x76696473 && this.films < 0) {
               this.films = streams[0];
               this.each = Math.max(1L, scale);
               this.scale = Math.max(1L, rate);
            }

            streams[0]++;
         } else if (this.films >= 0 && (id >>> 24) - '0' == this.films / 10 && (id >>> 16 & 255) - '0' == this.films % 10 && ((id & 0xFFFF) == 0x6463 || (id & 0xFFFF) == 0x6462)) {
            if (size > 0L && size <= MOST_ONE) {
               byte[] d = new byte[(int)size];
               this.in.readFully(d);
               this.picture(d);
            }

            this.slot++;
         }

         at = next;
      }
   }

   private H264 known;

   /** In such a file the parts of a picture stand between marks; an MP4 says how long each is. */
   private void picture(byte[] d) throws IOException {
      ByteArrayOutputStream to = new ByteArrayOutputStream(d.length + 16);
      DataOutputStream o = new DataOutputStream(to);
      boolean key = false;
      boolean any = false;
      int order = 0;
      int from = mark(d, 0);
      while (from < d.length) {
         int next = mark(d, from);
         int end = next;
         if (next < d.length) {
            end = next - 3;
         }

         while (end > from && d[end - 1] == 0) {
            end--;
         }

         if (end > from) {
            int type = d[from] & 31;
            byte[] part = Arrays.copyOfRange(d, from, end);
            if (type == 7 && this.known == null) {
               this.known = new H264(part);
               this.size(part);
            } else if (type == 8 && this.known != null && this.setup == null) {
               this.setup = this.known.setup(part);
            }

            if (type == 1 || type == 5) {
               if (!any && this.known != null) {
                  order = this.known.order(part);
               }

               any = true;
               key |= type == 5;
            }

            if (type < 7 || type > 9) {
               o.writeInt(part.length);
               o.write(part);
            }
         }

         from = next;
      }

      if (any && this.setup != null) {
         if (this.samples.isEmpty() && !key) {
            return;
         }

         this.put(to.toByteArray(), 0, to.size(), this.slot, 0L, key);
         this.order.add(order);
      }
   }

   /** Behind the next 0 0 1. */
   private static int mark(byte[] d, int from) {
      for (int i = from; i + 3 <= d.length; i++) {
         if (d[i] == 0 && d[i + 1] == 0 && d[i + 2] == 1) {
            return i + 3;
         }
      }

      return d.length;
   }

   /** Such a file tells in which order pictures are read, not in which they are shown: that is in the pictures themselves. */
   private void sort() {
      int from = 0;
      while (from < this.samples.size()) {
         int to = from + 1;
         while (to < this.samples.size() && !this.samples.get(to).key) {
            to++;
         }

         int first = from;
         Integer[] shown = new Integer[to - from];
         Arrays.setAll(shown, i -> first + i);
         Arrays.sort(shown, java.util.Comparator.comparingInt(this.order::get));
         long[] slots = new long[to - from];
         Arrays.setAll(slots, i -> this.samples.get(first + i).time);
         for (int i = 0; i < shown.length; i++) {
            Sample s = this.samples.get(shown[i]);
            long read = slots[shown[i] - first];
            this.samples.set(shown[i], new Sample(s.at, s.size, read * this.each, (slots[i] - read) * this.each, s.key));
         }

         from = to;
      }
   }

   private void size(byte[] sps) {
      H264 h = new H264(sps);
      this.width = h.width;
      this.height = h.height;
   }

   // ------------------------------------------------------------------ into the new one

   private void begin() throws IOException {
      this.out.setLength(0L);
      this.out.writeInt(24);
      this.out.writeBytes("ftypisom");
      this.out.writeInt(512);
      this.out.writeBytes("isomavc1");
      // How long the next part is, is known in the end.
      this.out.writeInt(1);
      this.out.writeBytes("mdat");
      this.out.writeLong(0L);
   }

   private interface Part {
      void write(DataOutputStream o) throws IOException;
   }

   private static byte[] box(String name, Part... parts) throws IOException {
      ByteArrayOutputStream all = new ByteArrayOutputStream();
      DataOutputStream o = new DataOutputStream(all);
      for (Part p : parts) {
         p.write(o);
      }

      ByteArrayOutputStream box = new ByteArrayOutputStream();
      DataOutputStream to = new DataOutputStream(box);
      to.writeInt(all.size() + 8);
      to.writeBytes(name);
      all.writeTo(to);
      return box.toByteArray();
   }

   private static Part ints(int... all) {
      return o -> {
         for (int i : all) {
            o.writeInt(i);
         }
      };
   }

   private static Part bytes(byte[] b) {
      return o -> o.write(b);
   }

   private static final int[] STRAIGHT = {0x10000, 0, 0, 0, 0x10000, 0, 0, 0, 0x40000000};

   private void end() throws IOException {
      long stop = this.out.getFilePointer();
      if (stop > 0xFFFFFFF0L) {
         throw new IOException("Too large");
      }

      List<Sample> all = this.samples;
      int n = all.size();
      long[] lasts = new long[n];
      for (int i = 0; i < n; i++) {
         lasts[i] = i + 1 < n ? Math.max(0L, all.get(i + 1).time - all.get(i).time) : i > 0 ? lasts[i - 1] : this.each;
      }

      // The first may not begin at 0.
      long wait = all.get(0).time;
      long length = all.get(n - 1).time - wait + lasts[n - 1];
      int ms = (int)Math.min(Integer.MAX_VALUE, length * 1000L / this.scale);
      byte[] entry = box("avc1", o -> {
         o.write(new byte[6]);
         o.writeShort(1);
         o.write(new byte[16]);
         o.writeShort(this.width);
         o.writeShort(this.height);
         o.writeInt(0x480000);
         o.writeInt(0x480000);
         o.writeInt(0);
         o.writeShort(1);
         o.write(new byte[32]);
         o.writeShort(24);
         o.writeShort(-1);
      }, bytes(box("avcC", bytes(this.setup))));
      byte[] table = box("stbl", bytes(box("stsd", ints(0, 1), bytes(entry))), bytes(box("stts", ints(0, n), o -> {
         for (long l : lasts) {
            o.writeInt(1);
            o.writeInt((int)l);
         }
      })), bytes(box("ctts", ints(1 << 24, n), o -> {
         for (Sample s : all) {
            o.writeInt(1);
            o.writeInt((int)(s.shift + wait));
         }
      })), bytes(box("stss", ints(0, (int)all.stream().filter(Sample::key).count()), o -> {
         for (int i = 0; i < n; i++) {
            if (all.get(i).key) {
               o.writeInt(i + 1);
            }
         }
      })), bytes(box("stsc", ints(0, 1, 1, 1, 1))), bytes(box("stsz", ints(0, 0, n), o -> {
         for (Sample s : all) {
            o.writeInt(s.size);
         }
      })), bytes(box("stco", ints(0, n), o -> {
         for (Sample s : all) {
            o.writeInt((int)s.at);
         }
      })));
      byte[] media = box("mdia", bytes(box("mdhd", ints(0, 0, 0, (int)this.scale, (int)length, 0x55C40000))),
         bytes(box("hdlr", ints(0, 0, 0x76696465, 0, 0, 0), o -> o.write(0))),
         bytes(box("minf", bytes(box("vmhd", ints(1, 0, 0))), bytes(box("dinf", bytes(box("dref", ints(0, 1), bytes(box("url ", ints(1))))))), bytes(table))));
      byte[] track = box("trak", bytes(box("tkhd", ints(3, 0, 0, 1, 0, ms, 0, 0, 0, 0), ints(STRAIGHT), ints(this.width << 16, this.height << 16))), bytes(media));
      this.out.write(box("moov", bytes(box("mvhd", ints(0, 0, 0, 1000, ms, 0x10000, 0x1000000, 0, 0), ints(STRAIGHT), ints(0, 0, 0, 0, 0, 0, 2))), bytes(track)));
      this.out.seek(32L);
      this.out.writeLong(stop - 24L);
   }

   /** What has to be known of the pictures: how large they are, and in which order they are shown. */
   private static final class H264 {
      private final byte[] sps;
      private final int numbers;
      private final int kind;
      private int digits;
      private final boolean whole;
      private boolean planes;
      private final int width;
      private final int height;
      private int lastHigh;
      private int lastLow;

      private H264(byte[] sps) {
         this.sps = sps;
         Bits b = new Bits(sps, 1);
         int profile = b.get(8);
         b.get(16);
         b.ue();
         int colour = 1;
         if (profile == 100 || profile == 110 || profile == 122 || profile == 244 || profile == 44 || profile == 83 || profile == 86 || profile == 118 || profile == 128) {
            colour = b.ue();
            if (colour == 3) {
               this.planes = b.get(1) == 1;
            }

            b.ue();
            b.ue();
            b.get(1);
            if (b.get(1) == 1) {
               for (int i = 0; i < (colour == 3 ? 12 : 8); i++) {
                  if (b.get(1) == 1) {
                     int last = 8;
                     int next = 8;
                     for (int j = 0; j < (i < 6 ? 16 : 64); j++) {
                        if (next != 0) {
                           next = last + b.se() + 256 & 255;
                        }

                        last = next == 0 ? last : next;
                     }
                  }
               }
            }
         }

         this.numbers = b.ue() + 4;
         this.kind = b.ue();
         if (this.kind == 0) {
            this.digits = b.ue() + 4;
         } else if (this.kind == 1) {
            b.get(1);
            b.se();
            b.se();
            for (int i = b.ue(); i > 0; i--) {
               b.se();
            }
         }

         b.ue();
         b.get(1);
         int w = (b.ue() + 1) * 16;
         int h = (b.ue() + 1) * 16;
         this.whole = b.get(1) == 1;
         h = this.whole ? h : h * 2;
         if (!this.whole) {
            b.get(1);
         }

         b.get(1);
         if (b.get(1) == 1) {
            int x = colour == 1 || colour == 2 ? 2 : 1;
            int y = (colour == 1 ? 2 : 1) * (this.whole ? 1 : 2);
            w -= (b.ue() + b.ue()) * x;
            h -= (b.ue() + b.ue()) * y;
         }

         this.width = w;
         this.height = h;
      }

      private byte[] setup(byte[] pps) throws IOException {
         ByteArrayOutputStream all = new ByteArrayOutputStream();
         DataOutputStream o = new DataOutputStream(all);
         o.writeByte(1);
         o.write(this.sps, 1, 3);
         o.writeByte(255);
         o.writeByte(0xE1);
         o.writeShort(this.sps.length);
         o.write(this.sps);
         o.writeByte(1);
         o.writeShort(pps.length);
         o.write(pps);
         return all.toByteArray();
      }

      private int read;

      private int order(byte[] slice) {
         boolean key = (slice[0] & 31) == 5;
         if (this.kind != 0) {
            // Shown as they are read.
            return this.read++;
         }

         Bits b = new Bits(slice, 1);
         b.ue();
         b.ue();
         b.ue();
         if (this.planes) {
            b.get(2);
         }

         b.get(this.numbers);
         if (!this.whole && b.get(1) == 1) {
            b.get(1);
         }

         if (key) {
            b.ue();
            this.lastHigh = 0;
            this.lastLow = 0;
         }

         int low = b.get(this.digits);
         int all = 1 << this.digits;
         int high = low < this.lastLow && this.lastLow - low >= all / 2 ? this.lastHigh + all : low > this.lastLow && low - this.lastLow > all / 2 ? this.lastHigh - all : this.lastHigh;
         if ((slice[0] >> 5 & 3) != 0) {
            this.lastHigh = high;
            this.lastLow = low;
         }

         return high + low;
      }
   }

   private static final class Bits {
      private final byte[] data;
      private int at;

      private Bits(byte[] nal, int from) {
         // A 3 after two zeros is only there so that nothing looks like a mark.
         byte[] d = new byte[Math.min(nal.length, 512)];
         int n = 0;
         int zeros = 0;
         for (int i = from; i < nal.length && n < d.length; i++) {
            if (zeros >= 2 && nal[i] == 3) {
               zeros = 0;
               continue;
            }

            zeros = nal[i] == 0 ? zeros + 1 : 0;
            d[n++] = nal[i];
         }

         this.data = d;
      }

      private int get(int n) {
         int v = 0;
         for (int i = 0; i < n; i++, this.at++) {
            v = v << 1 | this.data[this.at >> 3] >> 7 - (this.at & 7) & 1;
         }

         return v;
      }

      private int ue() {
         int zeros = 0;
         while (this.get(1) == 0) {
            if (++zeros > 31) {
               throw new IndexOutOfBoundsException();
            }
         }

         return (1 << zeros) - 1 + this.get(zeros);
      }

      private int se() {
         int v = this.ue();
         return (v & 1) == 1 ? v + 1 >> 1 : -(v >> 1);
      }
   }
}
