package dev.ossphone.music;

import java.io.EOFException;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Locale;

/** Title, artist and cover of a song file: ID3v2 (MP3), MP4 (M4A) and FLAC. Anything odd simply gives less. */
final class Tags {
   private static final int MAX_PART = 16 * 1024 * 1024;
   private static final Charset THAI = Charset.isSupported("x-windows-874") ? Charset.forName("x-windows-874") : StandardCharsets.ISO_8859_1;

   String title = "";
   String artist = "";
   /** The words of the song, or null. */
   String lyrics;
   /** The picture as it is in the file (JPEG or PNG), or null. */
   byte[] cover;

   private Tags() {
   }

   static Tags read(Path file) {
      Tags t = new Tags();
      try (RandomAccessFile in = new RandomAccessFile(file.toFile(), "r")) {
         byte[] head = part(in, 12);
         if (head[0] == 'I' && head[1] == 'D' && head[2] == '3') {
            t.id3(in, head);
         } else if (new String(head, 0, 4, StandardCharsets.ISO_8859_1).equals("fLaC")) {
            in.seek(4L);
            t.flac(in);
         } else if (new String(head, 4, 4, StandardCharsets.ISO_8859_1).equals("ftyp")) {
            t.mp4(in, 0L, in.length(), 0);
         }
      } catch (IOException | RuntimeException e) {
         // Untagged, cut off or something else: the file's name is used.
      }

      t.title = t.title.strip();
      t.artist = t.artist.strip();
      if (t.title.isEmpty()) {
         t.fromName(file.getFileName().toString());
      }

      return t;
   }

   /** "Artist - Title.mp3" */
   private void fromName(String name) {
      int dot = name.lastIndexOf('.');
      String base = dot > 0 ? name.substring(0, dot) : name;
      int dash = base.indexOf(" - ");
      if (dash > 0 && this.artist.isEmpty()) {
         this.artist = base.substring(0, dash).strip();
         base = base.substring(dash + 3);
      }

      this.title = base.strip();
   }

   private static byte[] part(RandomAccessFile in, long length) throws IOException {
      if (length < 0L || length > MAX_PART) {
         throw new EOFException();
      }

      byte[] b = new byte[(int)length];
      in.readFully(b);
      return b;
   }

   private static int int32(byte[] b, int at) {
      return (b[at] & 0xFF) << 24 | (b[at + 1] & 0xFF) << 16 | (b[at + 2] & 0xFF) << 8 | b[at + 3] & 0xFF;
   }

   /** 7 bits a byte, as ID3 writes sizes. */
   private static int int28(byte[] b, int at) {
      return (b[at] & 0x7F) << 21 | (b[at + 1] & 0x7F) << 14 | (b[at + 2] & 0x7F) << 7 | b[at + 3] & 0x7F;
   }

   private void id3(RandomAccessFile in, byte[] head) throws IOException {
      int version = head[3];
      boolean old = version == 2;
      in.seek(10L);
      byte[] b = part(in, int28(head, 6));
      int at = 0;
      if ((head[5] & 0x40) != 0 && !old) {
         at = version == 4 ? int28(b, 0) : int32(b, 0) + 4;
      }

      int frame = old ? 6 : 10;
      while (at + frame < b.length && b[at] != 0) {
         String id = new String(b, at, old ? 3 : 4, StandardCharsets.ISO_8859_1);
         int size = old ? (b[at + 3] & 0xFF) << 16 | (b[at + 4] & 0xFF) << 8 | b[at + 5] & 0xFF : version == 4 ? int28(b, at + 4) : int32(b, at + 4);
         at += frame;
         if (size <= 0 || size > b.length - at) {
            return;
         }

         switch (id) {
            case "TIT2", "TT2" -> this.title = text(b, at, size);
            case "TPE1", "TP1" -> this.artist = text(b, at, size);
            case "USLT", "ULT" -> this.words(b, at, size);
            case "APIC" -> this.picture(b, at, size);
            default -> {
            }
         }

         at += size;
      }
   }

   private static String text(byte[] b, int at, int size) {
      Charset set = switch (b[at]) {
         case 1 -> StandardCharsets.UTF_16;
         case 2 -> StandardCharsets.UTF_16BE;
         case 3 -> StandardCharsets.UTF_8;
         // Meant to be Latin; what is above it is nearly always Thai here.
         default -> THAI;
      };
      String s = new String(b, at + 1, size - 1, set);
      int end = s.indexOf('\0');
      return end >= 0 ? s.substring(0, end) : s;
   }

   /** How it is written, the language (3 letters), a name that ends with 0, and the words. */
   private void words(byte[] b, int start, int size) {
      int step = b[start] == 1 || b[start] == 2 ? 2 : 1;
      int end = start + size;
      int at = start + 4;
      while (at + step <= end && (b[at] != 0 || b[at + step - 1] != 0)) {
         at += step;
      }

      at += step;
      if (at < end) {
         byte[] rest = new byte[end - at + 1];
         rest[0] = b[start];
         System.arraycopy(b, at, rest, 1, end - at);
         this.lyrics = text(rest, 0, rest.length);
      }
   }

   private void picture(byte[] b, int start, int size) {
      int end = start + size;
      int at = start + 1;
      while (at < end && b[at] != 0) {
         at++;
      }

      // The kind of picture, then a description that ends with 0 (two of them for UTF-16).
      at += 2;
      int step = b[start] == 1 || b[start] == 2 ? 2 : 1;
      while (at + step <= end && (b[at] != 0 || b[at + step - 1] != 0)) {
         at += step;
      }

      at += step;
      if (at < end) {
         this.cover = java.util.Arrays.copyOfRange(b, at, end);
      }
   }

   private void flac(RandomAccessFile in) throws IOException {
      boolean last = false;
      while (!last) {
         byte[] h = part(in, 4L);
         last = (h[0] & 0x80) != 0;
         int kind = h[0] & 0x7F;
         int size = int32(h, 0) & 0xFFFFFF;
         if (kind == 4) {
            this.comments(part(in, size));
         } else if (kind == 6) {
            byte[] b = part(in, size);
            int at = 8 + int32(b, 4);
            at += 4 + int32(b, at) + 16;
            this.cover = java.util.Arrays.copyOfRange(b, at + 4, at + 4 + int32(b, at));
         } else {
            in.seek(in.getFilePointer() + size);
         }
      }
   }

   private void comments(byte[] b) {
      java.nio.ByteBuffer in = java.nio.ByteBuffer.wrap(b).order(java.nio.ByteOrder.LITTLE_ENDIAN);
      in.position(4 + in.getInt(0));
      for (int n = in.getInt(); n > 0; n--) {
         byte[] s = new byte[in.getInt()];
         in.get(s);
         String[] pair = new String(s, StandardCharsets.UTF_8).split("=", 2);
         if (pair.length == 2 && pair[0].toLowerCase(Locale.ROOT).equals("title")) {
            this.title = pair[1];
         } else if (pair.length == 2 && pair[0].toLowerCase(Locale.ROOT).equals("artist")) {
            this.artist = pair[1];
         } else if (pair.length == 2 && (pair[0].equalsIgnoreCase("syncedlyrics") || this.lyrics == null && (pair[0].equalsIgnoreCase("lyrics") || pair[0].equalsIgnoreCase("unsyncedlyrics")))) {
            this.lyrics = pair[1];
         }
      }
   }

   /** Boxes inside boxes: moov / udta / meta / ilst / (name) / data. */
   private void mp4(RandomAccessFile in, long from, long to, int depth) throws IOException {
      long at = from;
      while (at + 8L <= to && depth < 8) {
         in.seek(at);
         byte[] h = part(in, 8L);
         long size = int32(h, 0) & 0xFFFFFFFFL;
         String name = new String(h, 4, 4, StandardCharsets.ISO_8859_1);
         long body = at + 8L;
         if (size == 1L) {
            size = in.readLong();
            body += 8L;
         } else if (size == 0L) {
            size = to - at;
         }

         if (size < body - at || size > to - at) {
            return;
         }

         switch (name) {
            case "moov", "udta", "ilst" -> this.mp4(in, body, at + size, depth + 1);
            case "meta" -> this.mp4(in, body + 4L, at + size, depth + 1);
            case "\u00a9nam", "\u00a9ART", "\u00a9lyr", "covr" -> {
               in.seek(body);
               byte[] data = part(in, at + size - body);
               int length = int32(data, 0);
               byte[] value = java.util.Arrays.copyOfRange(data, 16, Math.min(length, data.length));
               if (name.equals("covr")) {
                  this.cover = value;
               } else if (name.equals("\u00a9nam")) {
                  this.title = new String(value, StandardCharsets.UTF_8);
               } else if (name.equals("\u00a9lyr")) {
                  this.lyrics = new String(value, StandardCharsets.UTF_8);
               } else {
                  this.artist = new String(value, StandardCharsets.UTF_8);
               }
            }
            default -> {
            }
         }

         at += size;
      }
   }
}
