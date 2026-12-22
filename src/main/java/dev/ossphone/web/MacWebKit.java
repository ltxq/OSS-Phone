package dev.ossphone.web;

import com.google.gson.JsonObject;
import com.sun.jna.Callback;
import com.sun.jna.CallbackReference;
import com.sun.jna.Function;
import com.sun.jna.Memory;
import com.sun.jna.NativeLibrary;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A page process on macOS: a page in the system's own WebKit, in a window beyond the edge of the screen, of which it
 * takes pictures. A program needs no permission for pictures of its own windows. Ends when its input ends.
 */
public final class MacWebKit {
   private static final double AWAY = -5000.0;
   private static final int GIVE_UP_AFTER = 150;
   /** After this long without a change fewer pictures are taken. */
   private static final long STILL_NANOS = 1_500_000_000L;
   private static final long STILL_FRAME_NANOS = 100_000_000L;
   private static final long STATE_NANOS = 100_000_000L;
   private static final int MOUSE_DOWN = 1;
   private static final int MOUSE_UP = 2;
   private static final int MOUSE_MOVED = 5;
   private static final int MOUSE_DRAGGED = 6;
   private static final long NOT_SECURE = -1022L;
   private static final long NOT_FOUND = Long.MAX_VALUE;

   private static final NativeLibrary OBJC = NativeLibrary.getInstance("objc");
   private static final NativeLibrary GRAPHICS = NativeLibrary.getInstance("/System/Library/Frameworks/CoreGraphics.framework/CoreGraphics");
   private static final NativeLibrary FOUNDATION = NativeLibrary.getInstance("/System/Library/Frameworks/CoreFoundation.framework/CoreFoundation");
   private static final Function SEND = OBJC.getFunction("objc_msgSend");
   /** WebKit calls these for as long as the program runs. */
   private static final List<Object> KEEP = new ArrayList<>();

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

   @Structure.FieldOrder({"x", "y"})
   public static class Point extends Structure implements Structure.ByValue {
      public double x;
      public double y;

      public Point() {
      }

      Point(double x, double y) {
         this.x = x;
         this.y = y;
      }
   }

   @Structure.FieldOrder({"location", "length"})
   public static class Range extends Structure implements Structure.ByValue {
      public long location = NOT_FOUND;
      public long length;
   }

   /** Methods of the object that answers WebKit's questions; the first two arguments are the object and the selector. */
   public interface Method2 extends Callback {
      void invoke(Pointer self, Pointer selector, Pointer a, Pointer b);
   }

   public interface Method3 extends Callback {
      void invoke(Pointer self, Pointer selector, Pointer a, Pointer b, Pointer c);
   }

   public interface Method1 extends Callback {
      void invoke(Pointer self, Pointer selector, Pointer a);
   }

   public interface Capture extends Callback {
      void invoke(Pointer self, Pointer selector, Pointer a, Pointer b, Pointer c, long type, Pointer decide);
   }

   public interface Yes extends Callback {
      byte invoke(Pointer self, Pointer selector);
   }

   private final HostOut out;
   private final HostIn in;
   private final Pointer app;
   private final Pointer view;
   private final Pointer window;
   private final Pointer mode;
   private int width;
   private int height;
   private double scale;
   private long frameNanos;
   private boolean active = true;
   private boolean down;
   private double wheelX;
   private double wheelY;
   private String state = "";
   private long lastChange;

   private MacWebKit(HostIn in, HostOut out) {
      this.in = in;
      this.out = out;
      JsonObject o = in.options;
      this.app = send(cls("NSApplication"), "sharedApplication");
      // 1: an app without an icon in the Dock.
      send(this.app, "setActivationPolicy:", 1L);
      send(this.app, "finishLaunching");
      // Keeps macOS from slowing down a program that shows nothing.
      Pointer activity = send(send(cls("NSProcessInfo"), "processInfo"), "beginActivityWithOptions:reason:", 0x00FFFFFFL, text("A page on the phone"));
      send(activity, "retain");

      Pointer helper = this.helper();
      Pointer config = send(send(cls("WKWebViewConfiguration"), "alloc"), "init");
      send(config, "setMediaTypesRequiringUserActionForPlayback:", 0L);
      send(config, "setWebsiteDataStore:", store(HostIn.text(o, "store")));
      Pointer controller = send(config, "userContentController");
      send(controller, "addScriptMessageHandler:name:", helper, text("phone"));
      String script = "window.__dsSend=s=>window.webkit.messageHandlers.phone.postMessage(String(s));\n" + HostIn.text(o, "script");
      // 0: before the page's own scripts; also in frames.
      send(controller, "addUserScript:", send(send(cls("WKUserScript"), "alloc"),
         "initWithSource:injectionTime:forMainFrameOnly:", text(script), 0L, 0));
      this.view = send(send(cls("WKWebView"), "alloc"), "initWithFrame:configuration:", new Rect(0, 0, 100, 100), config);
      send(this.view, "setNavigationDelegate:", helper);
      send(this.view, "setUIDelegate:", helper);
      if (!HostIn.text(o, "agent").isEmpty()) {
         send(this.view, "setCustomUserAgent:", text(HostIn.text(o, "agent")));
      }

      this.window = send(send(windowClass(), "alloc"), "initWithContentRect:styleMask:backing:defer:",
         new Rect(AWAY, AWAY, 100, 100), 0L, 2L, 0);
      send(this.window, "setContentView:", this.view);
      this.occlusion(false);
      send(this.window, "setIgnoresMouseEvents:", 1);
      // On every desktop, also beside a full screen game, and in no list of windows.
      send(this.window, "setCollectionBehavior:", 1L | 16L | 64L | 256L);
      this.size(o);
      this.setFps(HostIn.number(o, "fps"));
      send(this.window, "orderBack:", (Object)null);
      send(this.window, "makeFirstResponder:", this.view);
      this.mode = send(text("kCFRunLoopDefaultMode"), "retain");
      this.go(HostIn.text(o, "url"));
   }

   // ------------------------------------------------------------------ Objective-C

   private static Pointer cls(String name) {
      Pointer c = OBJC.getFunction("objc_getClass").invokePointer(new Object[]{name});
      if (c == null) {
         throw new IllegalStateException("no class " + name);
      }

      return c;
   }

   private static Pointer selector(String name) {
      return OBJC.getFunction("sel_registerName").invokePointer(new Object[]{name});
   }

   private static Object[] args(Pointer to, String selector, Object... args) {
      Object[] all = new Object[args.length + 2];
      all[0] = to;
      all[1] = selector(selector);
      System.arraycopy(args, 0, all, 2, args.length);
      return all;
   }

   private static Pointer send(Pointer to, String selector, Object... args) {
      return SEND.invokePointer(args(to, selector, args));
   }

   private static boolean yes(Pointer to, String selector, Object... args) {
      return (SEND.invokeInt(args(to, selector, args)) & 0xFF) != 0;
   }

   private static boolean has(Pointer to, String selector) {
      return yes(to, "respondsToSelector:", selector(selector));
   }

   private static Pointer text(String s) {
      // Text as bytes: JNA's own strings follow the system's encoding.
      byte[] utf8 = s.getBytes(java.nio.charset.StandardCharsets.UTF_8);
      return send(send(send(cls("NSString"), "alloc"), "initWithBytes:length:encoding:", utf8, (long)utf8.length, 4L), "autorelease");
   }

   private static String string(Pointer nsString) {
      Pointer utf8 = nsString == null ? null : send(nsString, "UTF8String");
      return utf8 == null ? "" : utf8.getString(0L, "UTF-8");
   }

   private static void method(Pointer cls, String name, Callback code, String types) {
      KEEP.add(code);
      OBJC.getFunction("class_addMethod").invokeInt(new Object[]{cls, selector(name), CallbackReference.getFunctionPointer(code), types});
   }

   private static Pointer subclass(String of, String name) {
      return OBJC.getFunction("objc_allocateClassPair").invokePointer(new Object[]{cls(of), name, 0L});
   }

   private static void register(Pointer cls) {
      OBJC.getFunction("objc_registerClassPair").invokeVoid(new Object[]{cls});
   }

   /** Calls a block (a function object) that takes a number. */
   private static void answer(Pointer block, long value) {
      Function.getFunction(block.getPointer(16L)).invokeVoid(new Object[]{block, value});
   }

   /** A window that tells its page to be in front, so that the page shows its caret. The game keeps the keyboard. */
   private static Pointer windowClass() {
      Pointer c = subclass("NSWindow", "OssPhoneWindow");
      Yes yes = (self, selector) -> 1;
      method(c, "isKeyWindow", yes, "c@:");
      method(c, "isMainWindow", yes, "c@:");
      register(c);
      return c;
   }

   /** Answers WebKit's questions about where the page may go and gets the page's messages. */
   private Pointer helper() {
      Pointer c = subclass("NSObject", "OssPhoneHelper");
      Method3 action = (self, sel, web, what, decide) -> {
         long allow = 0L;
         try {
            Pointer request = send(what, "request");
            Pointer url = send(request, "URL");
            if (Schemes.allowed(string(send(url, "absoluteString")))) {
               // Without a target the page wants a new window: it opens here instead.
               if (send(what, "targetFrame") == null) {
                  send(web, "loadRequest:", request);
               } else {
                  allow = 1L;
               }
            }
         } catch (RuntimeException e) {
            e.printStackTrace();
         }

         answer(decide, allow);
      };
      method(c, "webView:decidePolicyForNavigationAction:decisionHandler:", action, "v@:@@@?");
      Method3 response = (self, sel, web, what, decide) -> {
         boolean show = yes(what, "canShowMIMEType");
         if (!show && yes(what, "isForMainFrame")) {
            this.out.event("download", "url", string(send(send(send(what, "response"), "URL"), "absoluteString")));
         }

         answer(decide, show ? 1L : 0L);
      };
      method(c, "webView:decidePolicyForNavigationResponse:decisionHandler:", response, "v@:@@@?");
      Method3 failed = (self, sel, web, navigation, error) -> {
         // -999: another page was opened meanwhile; 102: refused above.
         long code = SEND.invokeLong(args(error, "code"));
         if (code != -999L && code != 102L) {
            String url = string(send(send(error, "userInfo"), "objectForKey:", text("NSErrorFailingURLStringKey")));
            if (code == NOT_SECURE && url.startsWith("http://")) {
               // macOS only opens secure addresses, which nearly every site has by now.
               this.go("https://" + url.substring(7));
               return;
            }

            JsonObject o = new JsonObject();
            o.addProperty("k", "fail");
            o.addProperty("text", string(send(error, "localizedDescription")));
            o.addProperty("url", url);
            this.out.event(o);
         }
      };
      method(c, "webView:didFailProvisionalNavigation:withError:", failed, "v@:@@@");
      Method1 died = (self, sel, web) -> send(web, "reload");
      method(c, "webViewWebContentProcessDidTerminate:", died, "v@:@");
      Capture capture = (self, sel, web, origin, frame, type, decide) -> answer(decide, 2L);
      method(c, "webView:requestMediaCapturePermissionForOrigin:initiatedByFrame:type:decisionHandler:", capture, "v@:@@@q@?");
      Method2 message = (self, sel, controller, what) -> this.out.event("msg", "text", string(send(what, "body")));
      method(c, "userContentController:didReceiveScriptMessage:", message, "v@:@@");
      register(c);
      return send(send(c, "alloc"), "init");
   }

   /** Cookies of their own for each app, where macOS can do that (14); before, they share one jar. */
   private static Pointer store(String name) {
      Pointer c = cls("WKWebsiteDataStore");
      if (name.isEmpty()) {
         return send(c, "nonPersistentDataStore");
      } else if (has(c, "dataStoreForIdentifier:")) {
         return send(c, "dataStoreForIdentifier:", send(send(cls("NSUUID"), "alloc"), "initWithUUIDString:", text(UUID.fromString(name).toString())));
      } else {
         return send(c, "defaultDataStore");
      }
   }

   // ------------------------------------------------------------------ commands

   private void go(String url) {
      if (!Schemes.allowed(url)) {
         return;
      }

      Pointer to = send(cls("NSURL"), "URLWithString:", text(url));
      if (to != null) {
         send(this.view, "loadRequest:", send(cls("NSURLRequest"), "requestWithURL:", to));
      }
   }

   private void size(JsonObject o) {
      this.scale = HostIn.number(o, "scale");
      this.width = (int)Math.round(HostIn.number(o, "w") * this.scale);
      this.height = (int)Math.round(HostIn.number(o, "h") * this.scale);
      send(this.window, "setFrame:display:", new Rect(AWAY, AWAY, this.width, this.height), 1);
      send(this.view, "setPageZoom:", this.scale);
   }

   private void setFps(double fps) {
      this.frameNanos = fps <= 0.0 ? 0L : (long)(1.0E9 / fps);
   }

   private void js(String code) {
      send(this.view, "evaluateJavaScript:completionHandler:", text("(()=>{" + code + "\n})();0"), null);
   }

   private void mouse(int type, double x, double y) {
      Pointer event = send(cls("NSEvent"), "mouseEventWithType:location:modifierFlags:timestamp:windowNumber:context:eventNumber:clickCount:pressure:",
         (long)type, new Point(x * this.scale, this.height - y * this.scale), 0L, now(), this.number(), null, 0L,
         type == MOUSE_MOVED ? 0L : 1L, type == MOUSE_DOWN || type == MOUSE_DRAGGED ? 1.0F : 0.0F);
      if (type == MOUSE_MOVED) {
         send(this.view, "mouseMoved:", event);
      } else {
         send(this.window, "sendEvent:", event);
      }
   }

   private void wheel(double x, double y, double dx, double dy) {
      this.wheelX += dx * this.scale;
      this.wheelY += dy * this.scale;
      int px = (int)this.wheelX;
      int py = (int)this.wheelY;
      if (px == 0 && py == 0) {
         return;
      }

      this.wheelX -= px;
      this.wheelY -= py;
      // 0: in pixels. Up and left are positive.
      Pointer event = GRAPHICS.getFunction("CGEventCreateScrollWheelEvent2").invokePointer(new Object[]{null, 0, 2, -py, -px, 0});
      if (event == null) {
         return;
      }

      // Its place counts from the top of the main screen, a window's from the bottom.
      double screen = GRAPHICS.getFunction("CGDisplayPixelsHigh").invokeLong(new Object[]{GRAPHICS.getFunction("CGMainDisplayID").invokeInt(new Object[0])});
      GRAPHICS.getFunction("CGEventSetLocation").invokeVoid(new Object[]{event,
         new Point(AWAY + x * this.scale, screen - (AWAY + this.height - y * this.scale))});
      Pointer ns = send(cls("NSEvent"), "eventWithCGEvent:", event);
      if (ns != null) {
         send(this.view, "scrollWheel:", ns);
      }

      FOUNDATION.getFunction("CFRelease").invokeVoid(new Object[]{event});
   }

   private void key(String name) {
      int code;
      String chars;
      switch (name) {
         case "Backspace" -> {
            code = 51;
            chars = "\u007f";
         }
         case "Enter" -> {
            code = 36;
            chars = "\r";
         }
         case "ArrowLeft" -> {
            code = 123;
            chars = "\uf702";
         }
         case "ArrowRight" -> {
            code = 124;
            chars = "\uf703";
         }
         case "ArrowDown" -> {
            code = 125;
            chars = "\uf701";
         }
         case "ArrowUp" -> {
            code = 126;
            chars = "\uf700";
         }
         default -> {
            return;
         }
      }

      // Arrow keys carry the "function" and "keypad" marks.
      long flags = name.startsWith("Arrow") ? 0xA00000L : 0L;
      for (long type = 10L; type <= 11L; type++) {
         Pointer event = send(cls("NSEvent"),
            "keyEventWithType:location:modifierFlags:timestamp:windowNumber:context:characters:charactersIgnoringModifiers:isARepeat:keyCode:",
            type, new Point(0, 0), flags, now(), this.number(), null, text(chars), text(chars), 0, (short)code);
         send(this.view, type == 10L ? "keyDown:" : "keyUp:", event);
      }
   }

   private static double now() {
      return SEND.invokeDouble(args(send(cls("NSProcessInfo"), "processInfo"), "systemUptime"));
   }

   private long number() {
      return SEND.invokeLong(args(this.window, "windowNumber"));
   }

   private void setActive(boolean on) {
      if (this.active == on) {
         return;
      }

      this.active = on;
      // Without its window the page knows that it is hidden, and rests.
      this.occlusion(!on);
      send(this.window, on ? "orderBack:" : "orderOut:", (Object)null);
      if (has(this.view, "setAllMediaPlaybackSuspended:completionHandler:")) {
         // Stops everything that plays, also in frames, and later goes on with just that.
         send(this.view, "setAllMediaPlaybackSuspended:completionHandler:", on ? 0 : 1, null);
      } else {
         this.js(on ? "(window.__phonePaused||[]).forEach(m=>m.play());window.__phonePaused=null"
            : "window.__phonePaused=[...document.querySelectorAll('video,audio')].filter(m=>!m.paused);window.__phonePaused.forEach(m=>m.pause())");
      }
   }

   /** The window is always out of sight: when WebKit minds that, pages take themselves for hidden and stop moving. */
   private void occlusion(boolean minds) {
      if (has(this.view, "_setWindowOcclusionDetectionEnabled:")) {
         send(this.view, "_setWindowOcclusionDetectionEnabled:", minds ? 1 : 0);
      }
   }

   /** Removes cookies and everything else pages kept. */
   private void clear() {
      Pointer c = cls("WKWebsiteDataStore");
      Pointer data = send(send(this.view, "configuration"), "websiteDataStore");
      Yes done = (block, nothing) -> {
         this.out.event("cleared", "text", "");
         return 0;
      };
      // A block (a function object) by hand: its class, "global", its code and its size.
      Memory size = new Memory(16L);
      size.setLong(0L, 0L);
      size.setLong(8L, 32L);
      Memory block = new Memory(32L);
      block.setPointer(0L, NativeLibrary.getInstance("System").getGlobalVariableAddress("_NSConcreteGlobalBlock"));
      block.setInt(8L, 1 << 28);
      block.setInt(12L, 0);
      block.setPointer(16L, CallbackReference.getFunctionPointer(done));
      block.setPointer(24L, size);
      KEEP.addAll(List.of(done, size, block));
      send(data, "removeDataOfTypes:modifiedSince:completionHandler:", send(c, "allWebsiteDataTypes"), send(cls("NSDate"), "distantPast"), block);
   }

   private void run(JsonObject c) {
      double x = HostIn.number(c, "x");
      double y = HostIn.number(c, "y");
      switch (HostIn.text(c, "c")) {
         case "go" -> this.go(HostIn.text(c, "url"));
         case "back" -> send(this.view, "goBack");
         case "forward" -> send(this.view, "goForward");
         case "reload" -> send(this.view, "reload");
         case "stop" -> send(this.view, "stopLoading");
         case "js" -> this.js(HostIn.text(c, "s"));
         case "down" -> {
            send(this.window, "makeFirstResponder:", this.view);
            this.mouse(MOUSE_MOVED, x, y);
            this.down = true;
            this.mouse(MOUSE_DOWN, x, y);
         }
         case "move" -> this.mouse(this.down ? MOUSE_DRAGGED : MOUSE_MOVED, x, y);
         case "up" -> {
            this.down = false;
            this.mouse(MOUSE_UP, x, y);
         }
         case "wheel" -> this.wheel(x, y, HostIn.number(c, "dx"), HostIn.number(c, "dy"));
         case "text" -> {
            send(this.window, "makeFirstResponder:", this.view);
            send(this.view, "insertText:replacementRange:", text(HostIn.text(c, "s")), new Range());
         }
         case "key" -> {
            send(this.window, "makeFirstResponder:", this.view);
            this.key(HostIn.text(c, "s"));
         }
         case "size" -> this.size(c);
         case "fps" -> this.setFps(HostIn.number(c, "n"));
         case "clear" -> this.clear();
         case "active" -> this.setActive(HostIn.flag(c, "on"));
         default -> {
         }
      }

      this.lastChange = System.nanoTime();
   }

   private void tellState() {
      JsonObject o = new JsonObject();
      o.addProperty("k", "nav");
      Pointer url = send(this.view, "URL");
      o.addProperty("url", url == null ? "" : string(send(url, "absoluteString")));
      o.addProperty("title", string(send(this.view, "title")));
      o.addProperty("back", yes(this.view, "canGoBack"));
      o.addProperty("forward", yes(this.view, "canGoForward"));
      o.addProperty("loading", yes(this.view, "isLoading"));
      o.addProperty("progress", Math.round(SEND.invokeDouble(args(this.view, "estimatedProgress")) * 50.0) / 50.0);
      String now = o.toString();
      if (!now.equals(this.state)) {
         this.state = now;
         this.out.event(o);
      }
   }

   // ------------------------------------------------------------------ running

   public static void main(String[] ignored) throws Exception {
      HostIn in = new HostIn(() -> Runtime.getRuntime().halt(0));
      HostOut out = new HostOut();
      NativeLibrary.getInstance("/System/Library/Frameworks/AppKit.framework/AppKit");
      NativeLibrary.getInstance("/System/Library/Frameworks/WebKit.framework/WebKit");
      Function push = OBJC.getFunction("objc_autoreleasePoolPush");
      Function pop = OBJC.getFunction("objc_autoreleasePoolPop");
      Pointer pool = push.invokePointer(new Object[0]);
      MacWebKit page = new MacWebKit(in, out);
      pop.invokeVoid(new Object[]{pool});
      while (true) {
         pool = push.invokePointer(new Object[0]);
         page.step();
         pop.invokeVoid(new Object[]{pool});
      }
   }

   private long nextFrame;
   private long nextState;
   private int empty;

   private void step() {
      JsonObject c;
      while ((c = this.in.next()) != null) {
         this.run(c);
      }

      long now = System.nanoTime();
      if (now >= this.nextState) {
         this.nextState = now + STATE_NANOS;
         this.tellState();
      }

      if (this.active && this.frameNanos > 0L && now >= this.nextFrame) {
         boolean still = now - this.lastChange > STILL_NANOS;
         this.nextFrame = Math.max(this.nextFrame + (still ? STILL_FRAME_NANOS : this.frameNanos), now);
         this.empty = this.picture() ? 0 : this.empty + 1;
         if (this.empty > GIVE_UP_AFTER) {
            System.err.println("macOS gives no picture of the window");
            Runtime.getRuntime().halt(3);
         }
      }

      // Runs WebKit's work until something is due; new commands are looked for every few milliseconds.
      double wait = this.active && this.frameNanos > 0L ? Math.max(0.0, Math.min(0.008, (this.nextFrame - System.nanoTime()) / 1.0E9)) : 0.05;
      Pointer event = send(this.app, "nextEventMatchingMask:untilDate:inMode:dequeue:", -1L,
         send(cls("NSDate"), "dateWithTimeIntervalSinceNow:", wait), this.mode, 1);
      if (event != null) {
         send(this.app, "sendEvent:", event);
      }
   }

   private boolean picture() {
      double inf = Double.POSITIVE_INFINITY;
      // Only this window (8), without its shadow (1), one pixel for a point (16).
      Pointer image = GRAPHICS.getFunction("CGWindowListCreateImage").invokePointer(new Object[]{new Rect(inf, inf, 0, 0), 8, (int)this.number(), 1 | 16});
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

            if (this.out.offer(pixels, w, h)) {
               this.lastChange = System.nanoTime();
            }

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
