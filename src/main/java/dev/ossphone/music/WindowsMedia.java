package dev.ossphone.music;

import com.sun.jna.Function;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.NativeLibrary;
import com.sun.jna.Pointer;
import com.sun.jna.WString;
import java.io.IOException;
import java.util.UUID;

/**
 * What Windows knows of the programs that play something, and its way to steer them: the same as its own little media
 * window has (GlobalSystemMediaTransportControlsSession, Windows 10 1809 and newer). Its objects are called directly, by
 * the place each function has in the interface, which Windows never changes. One thread only.
 */
final class WindowsMedia {
   private static final UUID SESSIONS = UUID.fromString("2050c4ee-11a0-57de-aed7-c97c70338245");
   private static final UUID ASYNC_INFO = UUID.fromString("00000036-0000-0000-c000-000000000046");
   private static final UUID STREAM = UUID.fromString("0000000c-0000-0000-c000-000000000046");
   private static final int RELEASE = 2;
   private static final long PATIENCE_MS = 3000L;
   private static final int MAX_COVER = 8 * 1024 * 1024;
   /** 100 nanoseconds, since 1601; as Java counts: since 1970. */
   private static final long EPOCH = 116_444_736_000_000_000L;
   private static final double TICKS = 1.0E7;

   private final NativeLibrary base = NativeLibrary.getInstance("combase");
   private final String app;
   private Pointer manager;

   /** @param app part of the program's name, in small letters */
   WindowsMedia(String app) throws IOException {
      this.app = app;
      // Whatever it says, the thread can be used: it is ready now, or somebody has done it before.
      this.base.getFunction("RoInitialize", Function.ALT_CONVENTION).invokeInt(new Object[]{1});
      Pointer name = this.string("Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager");
      try {
         Memory out = out();
         check(this.base.getFunction("RoGetActivationFactory", Function.ALT_CONVENTION).invokeInt(new Object[]{name, id(SESSIONS), out}));
         Pointer all = out.getPointer(0L);
         try {
            this.manager = this.wait(get(all, 6));
         } finally {
            release(all);
         }
      } finally {
         this.free(name);
      }

      if (this.manager == null) {
         throw new IOException("Windows has no media sessions");
      }
   }

   /** What the program plays, or OFF. */
   Spotify.Now look() throws IOException {
      Pointer s = this.session();
      if (s == null) {
         return Spotify.NOTHING;
      }

      try {
         Pointer info = get(s, 9);
         int status;
         boolean shuffle;
         int repeat;
         try {
            status = number(info, 7);
            Pointer r = get(info, 9);
            repeat = r == null ? 0 : number(r, 6);
            release(r);
            Pointer m = get(info, 11);
            shuffle = m != null && flag(m, 6);
            release(m);
         } finally {
            release(info);
         }

         // Closed or stopped is all the same here: there is nothing to go on with.
         NowPlaying.State state = status == 4 ? NowPlaying.State.PLAYING : NowPlaying.State.PAUSED;
         double length;
         double at;
         long told;
         Pointer line = get(s, 8);
         try {
            long start = big(line, 6);
            length = (big(line, 7) - start) / TICKS;
            at = (big(line, 10) - start) / TICKS;
            told = (big(line, 11) - EPOCH) / 10_000L;
            if (state == NowPlaying.State.PLAYING) {
               double since = (System.currentTimeMillis() - told) / 1000.0;
               at += since > 0.0 && since < 86_400.0 ? since : 0.0;
            }
         } finally {
            release(line);
         }

         Pointer song;
         try {
            song = this.wait(get(s, 7));
         } catch (java.io.InterruptedIOException e) {
            throw e;
         } catch (IOException e) {
            // Open, but without a song yet.
            song = null;
         }

         if (song == null) {
            return Spotify.NOTHING;
         }

         try {
            String artist = this.text(song, 9);
            return new Spotify.Now(state, this.text(song, 6), artist.isEmpty() ? this.text(song, 8) : artist, this.text(song, 10), Math.max(0.0, length), Math.max(0.0, at), System.nanoTime(),
               shuffle, repeat == 1 ? MusicPlayer.Repeat.ONE : repeat == 2 ? MusicPlayer.Repeat.ALL : MusicPlayer.Repeat.OFF, "", told);
         } finally {
            release(song);
         }
      } finally {
         release(s);
      }
   }

   void next() throws IOException {
      this.tell(16);
   }

   void previous() throws IOException {
      this.tell(17);
   }

   void play(boolean on) throws IOException {
      this.tell(on ? 10 : 11);
   }

   void shuffle(boolean on) throws IOException {
      this.tell(23, (byte)(on ? 1 : 0));
   }

   void repeat(MusicPlayer.Repeat r) throws IOException {
      this.tell(21, r == MusicPlayer.Repeat.ONE ? 1 : r == MusicPlayer.Repeat.ALL ? 2 : 0);
   }

   void seek(double seconds) throws IOException {
      this.tell(24, (long)(seconds * TICKS));
   }

   private void tell(int slot, Object... with) throws IOException {
      Pointer s = this.session();
      if (s == null) {
         throw new IOException("It is not open");
      }

      try {
         Memory out = out();
         Object[] all = java.util.Arrays.copyOf(with, with.length + 1);
         all[with.length] = out;
         call(s, slot, all);
         Pointer job = out.getPointer(0L);
         try {
            this.finish(job);
            if (!flag(job, 8)) {
               throw new IOException("The program did not take the command");
            }
         } finally {
            release(job);
         }
      } finally {
         release(s);
      }
   }

   /** The picture of the song as a file, or null. */
   byte[] cover() throws IOException {
      Pointer s = this.session();
      if (s == null) {
         return null;
      }

      Pointer song = null;
      Pointer from = null;
      Pointer opened = null;
      Pointer in = null;
      try {
         song = this.wait(get(s, 7));
         from = song == null ? null : get(song, 15);
         opened = from == null ? null : this.wait(get(from, 6));
         if (opened == null) {
            return null;
         }

         Memory out = out();
         check(NativeLibrary.getInstance("shcore").getFunction("CreateStreamOverRandomAccessStream", Function.ALT_CONVENTION).invokeInt(new Object[]{opened, id(STREAM), out}));
         in = out.getPointer(0L);
         java.io.ByteArrayOutputStream all = new java.io.ByteArrayOutputStream();
         Memory part = new Memory(65536L);
         Memory read = out();
         while (all.size() < MAX_COVER) {
            read.setInt(0L, 0);
            call(in, 3, part, 65536, read);
            int n = read.getInt(0L);
            if (n <= 0) {
               break;
            }

            all.write(part.getByteArray(0L, n), 0, n);
         }

         return all.size() == 0 ? null : all.toByteArray();
      } finally {
         release(in);
         release(opened);
         release(from);
         release(song);
         release(s);
      }
   }

   private Pointer session() throws IOException {
      Pointer all = get(this.manager, 7);
      Pointer found = null;
      try {
         int n = number(all, 7);
         for (int i = 0; i < n; i++) {
            Memory out = out();
            call(all, 6, i, out);
            Pointer s = out.getPointer(0L);
            if (found == null && this.text(s, 6).toLowerCase(java.util.Locale.ROOT).contains(this.app)) {
               found = s;
            } else {
               release(s);
            }
         }
      } finally {
         release(all);
      }

      return found;
   }

   // ------------------------------------------------------------ how such objects are talked to

   private static Memory out() {
      Memory m = new Memory(8L);
      m.clear();
      return m;
   }

   private static Memory id(UUID u) {
      Memory m = new Memory(16L);
      m.setInt(0L, (int)(u.getMostSignificantBits() >>> 32));
      m.setShort(4L, (short)(u.getMostSignificantBits() >>> 16));
      m.setShort(6L, (short)u.getMostSignificantBits());
      for (int i = 0; i < 8; i++) {
         m.setByte(8L + i, (byte)(u.getLeastSignificantBits() >>> 56 - i * 8));
      }

      return m;
   }

   private static void check(int result) throws IOException {
      if (result < 0) {
         throw new IOException("Windows says " + Integer.toHexString(result));
      }
   }

   private static int raw(Pointer of, int slot, Object... with) {
      Object[] all = new Object[with.length + 1];
      all[0] = of;
      System.arraycopy(with, 0, all, 1, with.length);
      return Function.getFunction(of.getPointer(0L).getPointer((long)slot * Native.POINTER_SIZE), Function.ALT_CONVENTION).invokeInt(all);
   }

   private static void call(Pointer of, int slot, Object... with) throws IOException {
      check(raw(of, slot, with));
   }

   private static Pointer get(Pointer of, int slot) throws IOException {
      Memory out = out();
      call(of, slot, out);
      return out.getPointer(0L);
   }

   private static int number(Pointer of, int slot) throws IOException {
      Memory out = out();
      call(of, slot, out);
      return out.getInt(0L);
   }

   private static long big(Pointer of, int slot) throws IOException {
      Memory out = out();
      call(of, slot, out);
      return out.getLong(0L);
   }

   private static boolean flag(Pointer of, int slot) throws IOException {
      Memory out = out();
      call(of, slot, out);
      return out.getByte(0L) != 0;
   }

   private static void release(Pointer p) {
      if (p != null) {
         raw(p, RELEASE);
      }
   }

   private Pointer string(String s) throws IOException {
      Memory out = out();
      check(this.base.getFunction("WindowsCreateString", Function.ALT_CONVENTION).invokeInt(new Object[]{new WString(s), s.length(), out}));
      return out.getPointer(0L);
   }

   private void free(Pointer string) {
      this.base.getFunction("WindowsDeleteString", Function.ALT_CONVENTION).invokeInt(new Object[]{string});
   }

   private String text(Pointer of, int slot) throws IOException {
      Pointer s = get(of, slot);
      // No string at all is how it writes an empty one.
      if (s == null) {
         return "";
      }

      try {
         Memory length = out();
         Pointer at = this.base.getFunction("WindowsGetStringRawBuffer", Function.ALT_CONVENTION).invokePointer(new Object[]{s, length});
         return new String(at.getCharArray(0L, length.getInt(0L)));
      } finally {
         this.free(s);
      }
   }

   /** Until the job is done. */
   private void finish(Pointer job) throws IOException {
      Memory out = out();
      call(job, 0, id(ASYNC_INFO), out);
      Pointer info = out.getPointer(0L);
      try {
         long end = System.currentTimeMillis() + PATIENCE_MS;
         int status;
         while ((status = number(info, 7)) == 0) {
            if (System.currentTimeMillis() > end) {
               raw(info, 9);
               throw new IOException("Windows takes too long");
            }

            Thread.sleep(4L);
         }

         if (status != 1) {
            throw new IOException("It did not work: " + Integer.toHexString(number(info, 8)));
         }
      } catch (InterruptedException e) {
         throw new java.io.InterruptedIOException();
      } finally {
         release(info);
      }
   }

   /** What the job brings. Lets go of the job. */
   private Pointer wait(Pointer job) throws IOException {
      if (job == null) {
         return null;
      }

      try {
         this.finish(job);
         return get(job, 8);
      } finally {
         release(job);
      }
   }
}
