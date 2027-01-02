package dev.ossphone.voice;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * A recording as the small pieces of sound it is made of, mostly 60 ms each. The browser packs them into a WebM file; here
 * they are taken out of it and packed again, so that a recording is cut and joined without being pressed a second time.
 */
public final class Opus {
   private static final int SEGMENT = 0x18538067;
   private static final int INFO = 0x1549A966;
   private static final int TRACKS = 0x1654AE6B;
   private static final int TRACK = 0xAE;
   private static final int CLUSTER = 0x1F43B675;
   private static final int GROUP = 0xA0;
   private static final int BLOCK = 0xA1;
   private static final int SIMPLE_BLOCK = 0xA3;
   private static final int CODEC = 0x63A2;
   private static final long CLUSTER_US = 5_000_000L;

   private final byte[] head;
   private final List<byte[]> pieces;
   private final long us;

   private Opus(byte[] head, List<byte[]> pieces) {
      this.head = head;
      this.pieces = pieces;
      this.us = pieces.stream().mapToLong(Opus::length).sum();
   }

   public double secs() {
      return this.us / 1.0E6;
   }

   /** How long a piece is, in millionths of a second: its first byte says so. */
   static long length(byte[] p) {
      if (p.length == 0) {
         return 0L;
      }

      int kind = (p[0] & 255) >> 3;
      int one = kind < 12 ? new int[]{10_000, 20_000, 40_000, 60_000}[kind & 3] : kind < 16 ? (kind & 1) == 0 ? 10_000 : 20_000 : 2500 << (kind & 3);
      int code = p[0] & 3;
      return (long)one * (code == 0 ? 1 : code < 3 ? 2 : p.length > 1 ? p[1] & 63 : 0);
   }

   // ------------------------------------------------------------ out of the file

   /** Also of a file that ends in the middle. */
   public static Opus read(byte[] d) throws IOException {
      byte[] head = null;
      List<byte[]> pieces = new ArrayList<>();
      int at = 0;
      while (at < d.length) {
         int idLong = Integer.numberOfLeadingZeros(d[at] & 255) - 23;
         if (idLong > 4 || at + idLong >= d.length) {
            break;
         }

         int id = 0;
         for (int i = 0; i < idLong; i++) {
            id = id << 8 | d[at + i] & 255;
         }

         at += idLong;
         int sizeLong = Integer.numberOfLeadingZeros(d[at] & 255) - 23;
         if (sizeLong > 8 || at + sizeLong > d.length) {
            break;
         }

         long size = d[at] & (1 << 8 - sizeLong) - 1;
         for (int i = 1; i < sizeLong; i++) {
            size = size << 8 | d[at + i] & 255;
         }

         at += sizeLong;
         if (id == SEGMENT || id == TRACKS || id == TRACK || id == CLUSTER || id == GROUP) {
            // What is in it comes next, however long it says it is.
            continue;
         }

         if (size < 0L || size > d.length - at) {
            break;
         }

         int end = at + (int)size;
         if (id == CODEC) {
            head = java.util.Arrays.copyOfRange(d, at, end);
         } else if ((id == SIMPLE_BLOCK || id == BLOCK) && size > 4L && (d[at + 3] & 6) == 0) {
            pieces.add(java.util.Arrays.copyOfRange(d, at + 4, end));
         }

         at = end;
      }

      if (head == null || head.length < 19 || !new String(head, 0, 8, StandardCharsets.US_ASCII).equals("OpusHead")) {
         throw new IOException("not a recording");
      }

      pieces.removeIf(p -> length(p) <= 0L);
      return new Opus(head, pieces);
   }

   // ------------------------------------------------------------ cutting

   /** From there to there, in seconds; to the next piece. */
   public Opus part(double from, double to) {
      List<byte[]> out = new ArrayList<>();
      long at = 0L;
      for (byte[] p : this.pieces) {
         long l = length(p);
         double mid = (at + l * 0.5) / 1.0E6;
         if (mid >= from && mid < to) {
            out.add(p);
         }

         at += l;
      }

      return new Opus(this.head, out);
   }

   /** One after the other. Null if they were not recorded alike. */
   public Opus with(Opus next) {
      if (this.head[9] != next.head[9]) {
         return null;
      }

      List<byte[]> all = new ArrayList<>(this.pieces);
      all.addAll(next.pieces);
      return new Opus(this.head, all);
   }

   // ------------------------------------------------------------ into a file

   public byte[] file() {
      ByteArrayOutputStream body = new ByteArrayOutputStream();
      put(body, INFO, join(whole(0x2AD7B1, 1_000_000L), real(0x4489, this.us / 1000.0), words(0x4D80, "OSS Phone"), words(0x5741, "OSS Phone")));
      byte[] sound = join(real(0xB5, 48000.0), whole(0x9F, this.head[9]));
      put(body, TRACKS, element(TRACK, join(whole(0xD7, 1L), whole(0x73C5, 1L), whole(0x83, 2L), words(0x86, "A_OPUS"), element(CODEC, this.head), element(0xE1, sound))));
      ByteArrayOutputStream cluster = new ByteArrayOutputStream();
      long at = 0L;
      long from = -1L;
      for (byte[] p : this.pieces) {
         if (from < 0L || at - from >= CLUSTER_US) {
            if (from >= 0L) {
               put(body, CLUSTER, cluster.toByteArray());
               cluster.reset();
            }

            // In whole thousandths: that is what the blocks count in.
            from = at / 1000L * 1000L;
            cluster.writeBytes(whole(0xE7, from / 1000L));
         }

         int after = (int)((at - from) / 1000L);
         cluster.writeBytes(element(SIMPLE_BLOCK, join(new byte[]{(byte)0x81, (byte)(after >> 8), (byte)after, (byte)0x80}, p)));
         at += length(p);
      }

      if (from >= 0L) {
         put(body, CLUSTER, cluster.toByteArray());
      }

      byte[] kind = element(0x1A45DFA3, join(whole(0x4286, 1L), whole(0x42F7, 1L), whole(0x42F2, 4L), whole(0x42F3, 8L), words(0x4282, "webm"), whole(0x4287, 4L), whole(0x4285, 2L)));
      return join(kind, element(SEGMENT, body.toByteArray()));
   }

   private static void put(ByteArrayOutputStream out, int id, byte[] data) {
      out.writeBytes(element(id, data));
   }

   private static byte[] element(int id, byte[] data) {
      int idLong = 4 - Integer.numberOfLeadingZeros(id) / 8;
      ByteBuffer b = ByteBuffer.allocate(idLong + 8 + data.length);
      for (int i = idLong - 1; i >= 0; i--) {
         b.put((byte)(id >> i * 8));
      }

      b.putLong(1L << 56 | data.length);
      b.put(data);
      return b.array();
   }

   private static byte[] whole(int id, long v) {
      int n = Math.max(1, 8 - Long.numberOfLeadingZeros(v) / 8);
      byte[] d = new byte[n];
      for (int i = 0; i < n; i++) {
         d[i] = (byte)(v >> (n - 1 - i) * 8);
      }

      return element(id, d);
   }

   private static byte[] real(int id, double v) {
      return element(id, ByteBuffer.allocate(8).putDouble(v).array());
   }

   private static byte[] words(int id, String s) {
      return element(id, s.getBytes(StandardCharsets.UTF_8));
   }

   private static byte[] join(byte[]... parts) {
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      for (byte[] p : parts) {
         out.writeBytes(p);
      }

      return out.toByteArray();
   }
}
