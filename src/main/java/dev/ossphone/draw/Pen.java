package dev.ossphone.draw;

import com.sun.jna.Callback;
import com.sun.jna.Function;
import com.sun.jna.Memory;
import com.sun.jna.NativeLibrary;
import com.sun.jna.Pointer;
import java.util.Locale;

/**
 * How hard a pen presses. The game only hears of a mouse, so this asks the system: Windows for the pen messages that come
 * before the mouse's, then the tablet's own driver (Wintab), and on a Mac the event that is being handled. Only while
 * something is drawn on. All of it is called on the game's thread, where the mouse comes from.
 */
public final class Pen {
   /** There is no pen, or it does not touch. */
   public static final float NONE = -1.0F;

   private interface Way {
      float force();

      boolean rubs();

      void stop();
   }

   private static volatile long wanted;
   private static Way way;
   private static boolean broken;
   private static volatile boolean felt;

   private Pen() {
   }

   /** Something is drawn on: asked for again with every picture of it. From any thread. */
   static void want() {
      wanted = System.nanoTime() | 1L;
   }

   /** Each frame while the phone has the mouse. */
   public static void frame() {
      boolean on = wanted != 0L && System.nanoTime() - wanted < 3_000_000_000L;
      if (on && way == null && !broken) {
         try {
            way = start();
            broken = way == null;
         } catch (Throwable e) {
            // No JNA, or a system that is not what it says: a mouse draws as well.
            broken = true;
            Book.LOGGER.warn("OSS Phone: no pen pressure on this computer", e);
         }
      } else if (!on && way != null) {
         stop();
      }
   }

   public static void stop() {
      Way w = way;
      way = null;
      wanted = 0L;
      if (w != null) {
         try {
            w.stop();
         } catch (Throwable e) {
            Book.LOGGER.warn("OSS Phone: the pen was not let go", e);
         }
      }
   }

   /** 0 to 1, or {@link #NONE}. */
   public static float force() {
      if (way == null) {
         return NONE;
      }

      try {
         float f = way.force();
         felt |= f > 0.0F;
         return f;
      } catch (Throwable e) {
         Book.LOGGER.warn("OSS Phone: the pen does not answer", e);
         stop();
         broken = true;
         return NONE;
      }
   }

   /** A pen has pressed since the game was started. */
   static boolean felt() {
      return felt;
   }

   /** It is held the other way round, with its eraser down. */
   public static boolean rubs() {
      return way != null && way.rubs();
   }

   private static Way start() {
      String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
      return os.startsWith("windows") ? new Windows() : os.startsWith("mac") ? new Mac() : null;
   }

   // ------------------------------------------------------------ Windows

   private static final class Windows implements Way {
      private static final int WH_GETMESSAGE = 3;
      private static final int POINTER_UPDATE = 0x0245;
      private static final int POINTER_DOWN = 0x0246;
      private static final int POINTER_UP = 0x0247;
      private static final int IN_CONTACT = 4;
      private static final int MOUSE_MOVE = 0x0200;
      private static final int LEFT_DOWN = 0x0201;
      private static final int LEFT_UP = 0x0202;
      private static final int SIDE_BUTTON = 1;
      private static final long FROM_PEN = 0xFF515700L;
      /** POINTER_PEN_INFO: 96 bytes of POINTER_INFO, then flags, mask, pressure. */
      private static final int PEN_INFO = 120;
      /** Windows waits to see whether a pen that is held still means the right button, and draws rings round it. Not here. */
      private static final String HABITS = "MicrosoftTabletPenServiceProperty";
      private static final long NO_HABITS = 0x1L | 0x8L | 0x10L | 0x10000L;

      public interface Hook extends Callback {
         Pointer callback(int code, Pointer removed, Pointer message);
      }

      private final NativeLibrary user = NativeLibrary.getInstance("user32");
      private final Function next = this.user.getFunction("CallNextHookEx");
      private final Function info = this.user.getFunction("GetPointerPenInfo");
      private final Function toClient = this.user.getFunction("ScreenToClient");
      private final Memory pen = new Memory(PEN_INFO);
      private final Memory place = new Memory(8L);
      private final Function post = this.user.getFunction("PostMessageW");
      private final Function extra = this.user.getFunction("GetMessageExtraInfo");
      /** The newest game versions have a window that makes clicks of a pen by itself. */
      private final boolean own = sdl();
      /** The pen's touch is given on as the mouse's. */
      private boolean pressing;
      /** Windows' own clicks for it may still come. */
      private boolean late;
      /** Kept as long as Windows calls it. */
      private final Hook hook = this::message;
      private final Pointer hooked;
      private final Pointer window;
      private Tablet tablet;
      private float force = NONE;
      private boolean rubs;
      private boolean ink;

      Windows() {
         int thread = NativeLibrary.getInstance("kernel32").getFunction("GetCurrentThreadId").invokeInt(new Object[0]);
         this.hooked = this.user.getFunction("SetWindowsHookExW").invokePointer(new Object[]{WH_GETMESSAGE, this.hook, null, thread});
         if (this.hooked == null) {
            throw new IllegalStateException("no hook");
         }

         this.window = this.user.getFunction("GetActiveWindow").invokePointer(new Object[0]);
         if (this.window != null) {
            this.user.getFunction("SetPropA").invokeInt(new Object[]{this.window, HABITS, new Pointer(NO_HABITS)});
            this.tablet = Tablet.open(this.window);
         }
      }

      private Pointer message(int code, Pointer removed, Pointer message) {
         if (code >= 0 && message != null) {
            int what = message.getInt(8L);
            if (what >= POINTER_UPDATE && what <= POINTER_UP) {
               int id = (int)(message.getLong(16L) & 0xFFFFL);
               // It says no for a finger or a mouse.
               if (this.info.invokeInt(new Object[]{id, this.pen}) != 0) {
                  int flags = this.pen.getInt(96L);
                  boolean down = what != POINTER_UP && (this.pen.getInt(12L) & IN_CONTACT) != 0;
                  boolean tells = (this.pen.getInt(100L) & 1) != 0;
                  this.force = down && tells ? this.pen.getInt(104L) / 1024.0F : NONE;
                  this.rubs = (flags & 6) != 0;
                  this.ink = true;
                  this.click(message, what, (flags & SIDE_BUTTON) != 0);
               } else {
                  this.force = NONE;
                  this.rubs = false;
               }
            } else if (what >= MOUSE_MOVE && what <= LEFT_UP) {
               this.drop(message, what);
            }
         }

         return this.next.invokePointer(new Object[]{this.hooked, code, removed, message});
      }

      /**
       * Left to itself, Windows waits for what becomes of a touch before it tells of a click, often until the pen is lifted:
       * lines would begin late, and dots come after the fact. So the window gets the mouse's messages right away, and what
       * Windows makes of the pen later is dropped. With the pen's side button held it is left to Windows: a right click.
       */
      private void click(Pointer message, int what, boolean side) {
         if (this.own || !this.pressing && (side || what != POINTER_DOWN)) {
            return;
         }

         Pointer window = message.getPointer(0L);
         this.place.setInt(0L, this.pen.getInt(32L));
         this.place.setInt(4L, this.pen.getInt(36L));
         if (this.toClient.invokeInt(new Object[]{window, this.place}) == 0) {
            return;
         }

         this.pressing = what != POINTER_UP;
         this.late = true;
         this.post.invokeInt(new Object[]{window, what == POINTER_DOWN ? LEFT_DOWN : what == POINTER_UP ? LEFT_UP : MOUSE_MOVE, new Pointer(this.pressing ? 1L : 0L),
            new Pointer((this.place.getInt(4L) & 0xFFFFL) << 16 | this.place.getInt(0L) & 0xFFFFL)});
      }

      /** What Windows made of a touch that was told already. */
      private void drop(Pointer message, int what) {
         if (this.late && (this.extra.invokeLong(new Object[0]) & 0xFFFFFF00L) == FROM_PEN) {
            message.setInt(8L, 0);
            this.late = this.pressing || what != LEFT_UP;
         }
      }

      private static boolean sdl() {
         try {
            Class.forName("org.lwjgl.sdl.SDLEvents", false, Pen.class.getClassLoader());
            return true;
         } catch (ClassNotFoundException | LinkageError e) {
            return false;
         }
      }

      @Override
      public float force() {
         if (!this.ink && this.tablet != null) {
            this.tablet.read();
            return this.tablet.force;
         }

         return this.force;
      }

      @Override
      public boolean rubs() {
         return !this.ink && this.tablet != null ? this.tablet.rubs : this.rubs;
      }

      @Override
      public void stop() {
         this.user.getFunction("UnhookWindowsHookEx").invokeInt(new Object[]{this.hooked});
         if (this.window != null) {
            this.user.getFunction("RemovePropA").invokePointer(new Object[]{this.window, HABITS});
         }

         if (this.tablet != null) {
            this.tablet.close();
         }
      }
   }

   /** The driver of a drawing tablet, for those whose pens are not given to Windows ("Windows Ink" is off). */
   private static final class Tablet {
      private static final int DEFAULT_CONTEXT = 4;
      private static final int DEVICES = 100;
      private static final int PRESSURE_AXIS = 15;
      private static final int STATUS = 0x2;
      private static final int CURSOR = 0x20;
      private static final int PRESSURE = 0x400;
      private static final int TURNED = 0x10;
      private static final int PACKETS = 64;
      private final NativeLibrary lib;
      private final Pointer context;
      private final float most;
      private final Memory packets = new Memory(PACKETS * 12L);
      private float force = NONE;
      private boolean rubs;

      private Tablet(NativeLibrary lib, Pointer context, float most) {
         this.lib = lib;
         this.context = context;
         this.most = most;
      }

      /** Null without a tablet. */
      static Tablet open(Pointer window) {
         NativeLibrary lib;
         try {
            lib = NativeLibrary.getInstance("Wintab32");
         } catch (UnsatisfiedLinkError e) {
            return null;
         }

         Function info = lib.getFunction("WTInfoA");
         Memory c = new Memory(512L);
         c.clear();
         if (info.invokeInt(new Object[]{DEFAULT_CONTEXT, 0, c}) == 0) {
            return null;
         }

         Memory axis = new Memory(16L);
         axis.clear();
         int device = Math.max(0, c.getInt(56L));
         if (info.invokeInt(new Object[]{DEVICES + device, PRESSURE_AXIS, axis}) == 0 || axis.getInt(4L) <= 0) {
            return null;
         }

         int data = STATUS | CURSOR | PRESSURE;
         c.setInt(64L, data);
         c.setInt(68L, 0);
         c.setInt(72L, data);
         Pointer opened = lib.getFunction("WTOpenA").invokePointer(new Object[]{window, c, 1});
         return opened == null ? null : new Tablet(lib, opened, axis.getInt(4L));
      }

      void read() {
         Function get = this.lib.getFunction("WTPacketsGet");
         int n;
         do {
            n = get.invokeInt(new Object[]{this.context, PACKETS, this.packets});
            if (n > 0) {
               int p = this.packets.getInt((n - 1) * 12L + 8L);
               this.force = p > 0 ? Math.min(1.0F, p / this.most) : NONE;
               this.rubs = (this.packets.getInt((n - 1) * 12L) & TURNED) != 0;
            }
         } while (n == PACKETS);
      }

      void close() {
         this.lib.getFunction("WTClose").invokeInt(new Object[]{this.context});
      }
   }

   // ------------------------------------------------------------ Mac

   private static final class Mac implements Way {
      private static final int TABLET_POINT = 1;
      private final NativeLibrary objc = NativeLibrary.getInstance("objc");
      private final Function send = this.objc.getFunction("objc_msgSend");
      private final Pointer app = this.send.invokePointer(new Object[]{this.objc.getFunction("objc_getClass").invokePointer(new Object[]{"NSApplication"}), this.name("sharedApplication")});
      private final Pointer event = this.name("currentEvent");
      private final Pointer type = this.name("type");
      private final Pointer subtype = this.name("subtype");
      private final Pointer pressure = this.name("pressure");

      private Pointer name(String s) {
         return this.objc.getFunction("sel_registerName").invokePointer(new Object[]{s});
      }

      @Override
      public float force() {
         Pointer e = this.send.invokePointer(new Object[]{this.app, this.event});
         if (e == null) {
            return NONE;
         }

         // Only these have a pressure at all: pressed, and pulled. A trackpad's is not meant for drawing.
         long t = this.send.invokeLong(new Object[]{e, this.type});
         if (t != 1L && t != 6L || (this.send.invokeInt(new Object[]{e, this.subtype}) & 0xFFFF) != TABLET_POINT) {
            return NONE;
         }

         return Math.max(0.0F, Math.min(1.0F, this.send.invokeFloat(new Object[]{e, this.pressure})));
      }

      @Override
      public boolean rubs() {
         return false;
      }

      @Override
      public void stop() {
      }
   }
}
