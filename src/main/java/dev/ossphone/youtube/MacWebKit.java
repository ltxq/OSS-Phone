package dev.ossphone.youtube;

import com.sun.jna.Function;
import com.sun.jna.NativeLibrary;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;

/**
 * The player process on macOS: a page in the system's own WebKit, in a window beyond the edge of the screen, of which
 * it takes pictures. A program needs no permission for pictures of its own windows. Ends when its input ends.
 *
 * <p>Arguments: the page's address and the address that gets the pictures.
 */
public final class MacWebKit {
   private static final int WIDTH = 910;
   private static final int HEIGHT = 512;
   private static final long FRAME_NANOS = 1_000_000_000L / 30L;
   private static final int GIVE_UP_AFTER = 150;

   private static final NativeLibrary OBJC = NativeLibrary.getInstance("objc");
   private static final NativeLibrary GRAPHICS = NativeLibrary.getInstance("/System/Library/Frameworks/CoreGraphics.framework/CoreGraphics");
   private static final NativeLibrary FOUNDATION = NativeLibrary.getInstance("/System/Library/Frameworks/CoreFoundation.framework/CoreFoundation");
   private static final Function SEND = OBJC.getFunction("objc_msgSend");

   @Structure.FieldOrder({"x", "y", "w", "h"})
   public static class Rect extends Structure implements Structure.ByValue {
      public double x;
      public double y;
      public double w;
      public double h;

      public Rect() {
      }

      Rect(double x, double y, double w, double h) {
         this.x = x;
         this.y = y;
         this.w = w;
         this.h = h;
      }
   }

   private MacWebKit() {
   }

   private static Pointer cls(String name) {
      Pointer c = OBJC.getFunction("objc_getClass").invokePointer(new Object[]{name});
      if (c == null) {
         throw new IllegalStateException("no class " + name);
      }

      return c;
   }

   private static Pointer send(Pointer to, String selector, Object... args) {
      Object[] all = new Object[args.length + 2];
      all[0] = to;
      all[1] = OBJC.getFunction("sel_registerName").invokePointer(new Object[]{selector});
      System.arraycopy(args, 0, all, 2, args.length);
      return SEND.invokePointer(all);
   }

   private static Pointer text(String s) {
      return send(cls("NSString"), "stringWithUTF8String:", s);
   }

   public static void main(String[] args) {
      Thread.ofPlatform().daemon(true).name("end").start(() -> {
         try {
            while (System.in.read() >= 0) {
               // Nothing is sent; only the end matters.
            }
         } catch (java.io.IOException e) {
            // The game is gone.
         }

         Runtime.getRuntime().halt(0);
      });
      PictureSender out = new PictureSender(args[1]);
      NativeLibrary.getInstance("/System/Library/Frameworks/AppKit.framework/AppKit");
      NativeLibrary.getInstance("/System/Library/Frameworks/WebKit.framework/WebKit");
      Function push = OBJC.getFunction("objc_autoreleasePoolPush");
      Function pop = OBJC.getFunction("objc_autoreleasePoolPop");
      Pointer pool = push.invokePointer(new Object[0]);

      // 1: an app without an icon in the Dock.
      Pointer app = send(cls("NSApplication"), "sharedApplication");
      send(app, "setActivationPolicy:", 1L);
      send(app, "finishLaunching");
      // Keeps macOS from slowing down a program that shows nothing.
      Pointer activity = send(send(cls("NSProcessInfo"), "processInfo"), "beginActivityWithOptions:reason:", 0x00FFFFFFL, text("Playing a video"));
      send(activity, "retain");

      Pointer config = send(send(cls("WKWebViewConfiguration"), "alloc"), "init");
      send(config, "setMediaTypesRequiringUserActionForPlayback:", 0L);
      send(config, "setWebsiteDataStore:", send(cls("WKWebsiteDataStore"), "nonPersistentDataStore"));
      Pointer view = send(send(cls("WKWebView"), "alloc"), "initWithFrame:configuration:", new Rect(0, 0, WIDTH, HEIGHT), config);
      Pointer window = send(send(cls("NSWindow"), "alloc"), "initWithContentRect:styleMask:backing:defer:",
         new Rect(-5000, -5000, WIDTH, HEIGHT), 0L, 2L, 0);
      send(window, "setContentView:", view);
      send(window, "setIgnoresMouseEvents:", 1);
      // On every desktop, also beside a full screen game, and in no list of windows.
      send(window, "setCollectionBehavior:", 1L | 16L | 64L | 256L);
      send(window, "orderBack:", (Object)null);
      send(view, "loadRequest:", send(cls("NSURLRequest"), "requestWithURL:", send(cls("NSURL"), "URLWithString:", text(args[0]))));
      int number = (int)Pointer.nativeValue(send(window, "windowNumber"));
      Pointer mode = send(text("kCFRunLoopDefaultMode"), "retain");
      pop.invokeVoid(new Object[]{pool});

      long next = System.nanoTime();
      int empty = 0;
      while (true) {
         pool = push.invokePointer(new Object[0]);
         long now = System.nanoTime();
         if (now >= next) {
            next = Math.max(next + FRAME_NANOS, now);
            empty = picture(number, out) ? 0 : empty + 1;
            if (empty > GIVE_UP_AFTER) {
               System.out.println("macOS gives no picture of the window");
               Runtime.getRuntime().halt(3);
            }
         }

         // Runs WebKit's work until the next picture is due.
         double wait = Math.max(0.0, (next - System.nanoTime()) / 1.0E9);
         Pointer event = send(app, "nextEventMatchingMask:untilDate:inMode:dequeue:", -1L,
            send(cls("NSDate"), "dateWithTimeIntervalSinceNow:", wait), mode, 1);
         if (event != null) {
            send(app, "sendEvent:", event);
         }

         pop.invokeVoid(new Object[]{pool});
      }
   }

   private static boolean picture(int window, PictureSender out) {
      double inf = Double.POSITIVE_INFINITY;
      // Only this window (8), without its shadow (1), one pixel for a point (16).
      Pointer image = GRAPHICS.getFunction("CGWindowListCreateImage").invokePointer(new Object[]{new Rect(inf, inf, 0, 0), 8, window, 1 | 16});
      if (image == null) {
         return false;
      }

      Pointer data = GRAPHICS.getFunction("CGDataProviderCopyData")
         .invokePointer(new Object[]{GRAPHICS.getFunction("CGImageGetDataProvider").invokePointer(new Object[]{image})});
      boolean ok = false;
      if (data != null) {
         int w = (int)number("CGImageGetWidth", image);
         int h = (int)number("CGImageGetHeight", image);
         int row = (int)number("CGImageGetBytesPerRow", image);
         if (w > 0 && h > 0 && number("CGImageGetBitsPerPixel", image) == 32L) {
            Pointer bytes = FOUNDATION.getFunction("CFDataGetBytePtr").invokePointer(new Object[]{data});
            byte[] pixels = new byte[w * h * 4];
            for (int y = 0; y < h; y++) {
               bytes.read((long)y * row, pixels, y * w * 4, w * 4);
            }

            out.offerIfNew(pixels, w, h);
            ok = true;
         }

         FOUNDATION.getFunction("CFRelease").invokeVoid(new Object[]{data});
      }

      GRAPHICS.getFunction("CGImageRelease").invokeVoid(new Object[]{image});
      return ok;
   }

   private static long number(String function, Pointer image) {
      return GRAPHICS.getFunction(function).invokeLong(new Object[]{image});
   }
}
