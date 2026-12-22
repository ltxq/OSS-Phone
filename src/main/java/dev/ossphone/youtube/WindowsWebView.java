package dev.ossphone.youtube;

import com.sun.jna.CallbackReference;
import com.sun.jna.Function;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.NativeLibrary;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import com.sun.jna.WString;
import com.sun.jna.platform.win32.GDI32;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.platform.win32.WinGDI;
import com.sun.jna.platform.win32.WinNT;
import com.sun.jna.platform.win32.WinUser;
import com.sun.jna.ptr.PointerByReference;
import com.sun.jna.win32.StdCallLibrary;
import java.util.ArrayList;
import java.util.List;

/**
 * The player process on Windows: a page in WebView2, the Edge engine that is part of Windows, in a window beyond the
 * edge of the screen, of which it takes pictures. Ends when its input ends.
 *
 * <p>Arguments: the page's address, the address that gets the pictures, WebView2's library, a folder for its data.
 *
 * <p>WebView2 is a set of COM objects. The numbers in {@link #call} are places in their method tables, which never
 * change (WebView2.idl).
 */
public final class WindowsWebView {
   private static final int WIDTH = 910;
   private static final int HEIGHT = 512;
   private static final long FRAME_NANOS = 1_000_000_000L / 30L;
   private static final int GIVE_UP_AFTER = 150;
   /** Also what the graphics card drew. */
   private static final int PW_RENDERFULLCONTENT = 2;
   private static final int E_NOINTERFACE = 0x80004002;
   private static final String IUNKNOWN = "00000000-0000-0000-C000-000000000046";
   private static final String ENVIRONMENT_DONE = "4E8A3389-C9D8-4BD2-B6B5-124FEE6CC14D";
   private static final String CONTROLLER_DONE = "6C4819F3-C9B7-4260-8127-C9F5BDE7F68C";

   /** Windows calls these for as long as the program runs. */
   private static final List<Object> KEEP = new ArrayList<>();
   private static volatile Pointer controller;
   private static volatile boolean ending;

   @Structure.FieldOrder({"left", "top", "right", "bottom"})
   public static class Bounds extends Structure implements Structure.ByValue {
      public int left;
      public int top;
      public int right;
      public int bottom;
   }

   public interface QueryInterface extends StdCallLibrary.StdCallCallback {
      int invoke(Pointer self, Pointer id, Pointer result);
   }

   public interface Count extends StdCallLibrary.StdCallCallback {
      int invoke(Pointer self);
   }

   public interface Done extends StdCallLibrary.StdCallCallback {
      int invoke(Pointer self, int error, Pointer result);
   }

   private interface Result {
      void accept(Pointer object);
   }

   private WindowsWebView() {
   }

   public static void main(String[] args) throws Exception {
      Thread.ofPlatform().daemon(true).name("end").start(() -> {
         try {
            while (System.in.read() >= 0) {
               // Nothing is sent; only the end matters.
            }
         } catch (java.io.IOException e) {
            // The game is gone.
         }

         ending = true;
         try {
            Thread.sleep(2000L);
         } catch (InterruptedException e) {
            // Ends now.
         }

         Runtime.getRuntime().halt(0);
      });
      PictureSender out = new PictureSender(args[1]);
      check("CoInitializeEx", NativeLibrary.getInstance("ole32").getFunction("CoInitializeEx", Function.ALT_CONVENTION)
         .invokeInt(new Object[]{null, 2}));
      // No taskbar button, never in front, and it does not take the keyboard from the game.
      WinDef.HWND window = User32.INSTANCE.CreateWindowEx(0x00000080 | 0x08000000, "Static", "MeTube player",
         WinUser.WS_POPUP | WinUser.WS_VISIBLE, -30000, -30000, WIDTH, HEIGHT, null, null, null, null);
      if (window == null) {
         fail("no window, error " + Native.getLastError());
      }

      Function create = NativeLibrary.getInstance(args[2]).getFunction("CreateWebViewEnvironmentWithOptionsInternal", Function.ALT_CONVENTION);
      Pointer controllerDone = handler("controller", CONTROLLER_DONE, c -> {
         call(c, 1);
         Bounds b = new Bounds();
         b.right = WIDTH;
         b.bottom = HEIGHT;
         check("put_Bounds", call(c, 6, b));
         check("put_IsVisible", call(c, 4, 1));
         PointerByReference web = new PointerByReference();
         check("get_CoreWebView2", call(c, 25, web));
         check("Navigate", call(web.getValue(), 5, new WString(args[0])));
         controller = c;
         System.out.println("WebView2 is running");
      });
      Pointer environmentDone = handler("environment", ENVIRONMENT_DONE,
         e -> check("CreateCoreWebView2Controller", call(e, 3, window, controllerDone)));
      // Any running one may be used (1), the installed kind (0).
      check("CreateWebViewEnvironmentWithOptionsInternal", create.invokeInt(new Object[]{1, 0, new WString(args[3]), null, environmentDone}));

      Screen screen = new Screen(window);
      WinUser.MSG msg = new WinUser.MSG();
      long next = System.nanoTime();
      int empty = 0;
      while (!ending) {
         while (User32.INSTANCE.PeekMessage(msg, null, 0, 0, 1)) {
            User32.INSTANCE.TranslateMessage(msg);
            User32.INSTANCE.DispatchMessage(msg);
         }

         long now = System.nanoTime();
         if (controller != null && now >= next) {
            next = Math.max(next + FRAME_NANOS, now);
            empty = screen.picture(out) ? 0 : empty + 1;
            if (empty > GIVE_UP_AFTER) {
               fail("Windows gives no picture of the window");
            }
         }

         Thread.sleep(2L);
      }

      if (controller != null) {
         call(controller, 24);
      }

      Runtime.getRuntime().halt(0);
   }

   private static void check(String what, int result) {
      if (result < 0) {
         fail(what + ": 0x" + Integer.toHexString(result));
      }
   }

   private static void fail(String why) {
      System.out.println(why);
      System.out.flush();
      Runtime.getRuntime().halt(3);
   }

   /** Calls the method at a place in a COM object's table. */
   private static int call(Pointer object, int method, Object... args) {
      Object[] all = new Object[args.length + 1];
      all[0] = object;
      System.arraycopy(args, 0, all, 1, args.length);
      Pointer code = object.getPointer(0L).getPointer((long)method * Native.POINTER_SIZE);
      return Function.getFunction(code, Function.ALT_CONVENTION).invokeInt(all);
   }

   /** A COM object with the one method Invoke, as WebView2 wants for its answers. */
   private static Pointer handler(String name, String id, Result then) {
      QueryInterface query = (self, wanted, result) -> {
         String asked = guid(wanted);
         boolean known = asked.equals(IUNKNOWN) || asked.equals(id);
         result.setPointer(0L, known ? self : null);
         return known ? 0 : E_NOINTERFACE;
      };
      Count count = self -> 1;
      Done done = (self, error, object) -> {
         if (error < 0 || object == null) {
            fail("no " + name + ": 0x" + Integer.toHexString(error));
         } else {
            then.accept(object);
         }

         return 0;
      };
      Memory table = new Memory(4L * Native.POINTER_SIZE);
      table.setPointer(0L, CallbackReference.getFunctionPointer(query));
      table.setPointer(Native.POINTER_SIZE, CallbackReference.getFunctionPointer(count));
      table.setPointer(2L * Native.POINTER_SIZE, CallbackReference.getFunctionPointer(count));
      table.setPointer(3L * Native.POINTER_SIZE, CallbackReference.getFunctionPointer(done));
      Memory object = new Memory(Native.POINTER_SIZE);
      object.setPointer(0L, table);
      KEEP.addAll(List.of(query, count, done, table, object));
      return object;
   }

   static String guid(Pointer p) {
      return String.format("%08X-%04X-%04X-%02X%02X-%02X%02X%02X%02X%02X%02X", p.getInt(0L), p.getShort(4L), p.getShort(6L),
         p.getByte(8L), p.getByte(9L), p.getByte(10L), p.getByte(11L), p.getByte(12L), p.getByte(13L), p.getByte(14L), p.getByte(15L));
   }

   /** Memory that Windows draws the window into. */
   private static final class Screen {
      private final WinDef.HWND window;
      private final WinDef.HDC dc;
      private final Pointer bits;

      Screen(WinDef.HWND window) {
         this.window = window;
         this.dc = GDI32.INSTANCE.CreateCompatibleDC(null);
         WinGDI.BITMAPINFO info = new WinGDI.BITMAPINFO();
         info.bmiHeader.biWidth = WIDTH;
         // Negative: the first line is the top one.
         info.bmiHeader.biHeight = -HEIGHT;
         info.bmiHeader.biPlanes = 1;
         info.bmiHeader.biBitCount = 32;
         info.bmiHeader.biCompression = WinGDI.BI_RGB;
         PointerByReference memory = new PointerByReference();
         WinDef.HBITMAP bitmap = GDI32.INSTANCE.CreateDIBSection(this.dc, info, WinGDI.DIB_RGB_COLORS, memory, null, 0);
         if (bitmap == null) {
            fail("no bitmap");
         }

         GDI32.INSTANCE.SelectObject(this.dc, bitmap);
         this.bits = memory.getValue();
      }

      boolean picture(PictureSender out) {
         if (!User32.INSTANCE.PrintWindow(this.window, this.dc, PW_RENDERFULLCONTENT)) {
            return false;
         }

         out.offerIfNew(this.bits.getByteArray(0L, WIDTH * HEIGHT * 4), WIDTH, HEIGHT);
         return true;
      }
   }
}
