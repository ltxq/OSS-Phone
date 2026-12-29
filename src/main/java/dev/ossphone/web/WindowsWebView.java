package dev.ossphone.web;

import com.google.gson.JsonObject;
import com.sun.jna.Callback;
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
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.ptr.LongByReference;
import com.sun.jna.ptr.PointerByReference;
import com.sun.jna.win32.StdCallLibrary;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A page process on Windows: a page in WebView2, the Edge engine that is part of Windows, in a window beyond the edge
 * of the screen, of which it takes pictures. Ends when its input ends.
 *
 * <p>Arguments: WebView2's library and a folder for its data.
 *
 * <p>WebView2 is a set of COM objects. The numbers in {@link #call} are places in their method tables, which never
 * change (WebView2.idl); a newer version of an object goes on counting where the older one ended.
 */
public final class WindowsWebView {
   private static final int AWAY = -30000;
   private static final int GIVE_UP_AFTER = 150;
   private static final long STILL_NANOS = 1_500_000_000L;
   private static final long STILL_FRAME_NANOS = 100_000_000L;
   private static final long STATE_NANOS = 100_000_000L;
   /** Also what the graphics card drew. */
   private static final int PW_RENDERFULLCONTENT = 2;
   private static final int E_NOINTERFACE = 0x80004002;
   private static final int ALLOW = 1;
   private static final int DENY = 2;
   private static final int SEVERAL_DOWNLOADS = 7;
   private static final int ABORTED = 9;
   private static final int CANCELED = 14;
   private static final long FILE_NANOS = 700_000_000L;
   private static final String IUNKNOWN = "00000000-0000-0000-C000-000000000046";
   private static final String ENVIRONMENT_DONE = "4E8A3389-C9D8-4BD2-B6B5-124FEE6CC14D";
   private static final String CONTROLLER_DONE = "6C4819F3-C9B7-4260-8127-C9F5BDE7F68C";
   private static final String SCRIPT_DONE = "B99369F3-9B11-47B5-BC6F-8E7895FCEA17";
   private static final String ON_MESSAGE = "57213F19-00E6-49FA-8E07-898EA01ECBD2";
   private static final String ON_PERMISSION = "15E1C6A3-C72A-4DF3-91D7-D097FBEC6BFD";
   private static final String ON_START = "9ADBE429-F36D-432B-9DDC-F8881FBD76E3";
   private static final String ON_COMPLETED = "D33A35BF-1C49-4F98-93AB-006E0533FE1C";
   private static final String ON_NEW_WINDOW = "D4C185FE-C81C-4989-97AF-2D3FA7AB5651";
   private static final String ON_DOWNLOAD = "EFEDC989-C396-41CA-83F7-07F845A55724";
   private static final String ON_DOWNLOAD_STATE = "81336594-7EDE-4BA9-BF71-ACF0A95B58DD";
   private static final int DOWNLOAD_INTERRUPTED = 1;
   private static final int DOWNLOAD_COMPLETED = 2;
   private static final int MOST_DOWNLOADS = 20;
   private static final String CONTROLLER_3 = "F9614724-5D2B-41DC-AEF7-73D62B51543B";
   private static final String SETTINGS_2 = "EE9A0F68-F46C-4E32-AC23-EF8CAC224D2A";
   private static final String WEBVIEW_4 = "20D02D59-6DF2-42DC-BD06-F98A694B1302";

   /** Windows calls these for as long as the program runs. */
   private static final List<Object> KEEP = new ArrayList<>();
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

   public interface Event extends StdCallLibrary.StdCallCallback {
      int invoke(Pointer self, Pointer sender, Pointer args);
   }

   private interface Result {
      void accept(Pointer object);
   }

   /** A file the page gives. Until the game answers, {@code args} and {@code wait} hold it back. */
   private static final class Given {
      Pointer args;
      Pointer wait;
      Pointer operation;
      long told = -1L;
      boolean over;
   }

   private final Map<Long, Given> given = new HashMap<>();
   private long lastGiven;
   /** An address that turns out to be a file ends as a page that could not be opened, just before the file is given. */
   private JsonObject aborted;
   private long abortedAt;
   private long lastFile;
   private final HostOut out;
   private final HostIn in;
   private final WinDef.HWND window;
   private int width;
   private int height;
   private double scale;
   private long frameNanos;
   private Screen screen;
   private Pointer controller;
   private Pointer web;
   private boolean active = true;
   private boolean down;
   private boolean loading;
   private String state = "";
   private long lastChange;
   private long nextFrame;
   private long nextState;
   private int empty;

   private WindowsWebView(HostIn in, HostOut out, WinDef.HWND window) {
      this.in = in;
      this.out = out;
      this.window = window;
   }

   public static void main(String[] args) throws Exception {
      HostIn in = new HostIn(() -> {
         ending = true;
         try {
            // Time to write the cookies.
            Thread.sleep(2000L);
         } catch (InterruptedException e) {
            // Ends now.
         }

         Runtime.getRuntime().halt(0);
      });
      HostOut out = new HostOut();
      check("CoInitializeEx", NativeLibrary.getInstance("ole32").getFunction("CoInitializeEx", Function.ALT_CONVENTION)
         .invokeInt(new Object[]{null, 2}));
      // No taskbar button, never in front, and it does not take the keyboard from the game.
      WinDef.HWND window = User32.INSTANCE.CreateWindowEx(0x00000080 | 0x08000000, "Static", "Phone page",
         WinUser.WS_POPUP | WinUser.WS_VISIBLE, AWAY, AWAY, 100, 100, null, null, null, null);
      if (window == null) {
         fail("no window, error " + Native.getLastError());
      }

      new WindowsWebView(in, out, window).run(args[0], args[1]);
   }

   private void run(String library, String data) throws InterruptedException {
      this.size(this.in.options);
      this.setFps(HostIn.number(this.in.options, "fps"));
      Function create = NativeLibrary.getInstance(library).getFunction("CreateWebViewEnvironmentWithOptionsInternal", Function.ALT_CONVENTION);
      Pointer controllerDone = done("controller", CONTROLLER_DONE, this::start);
      Pointer environmentDone = done("environment", ENVIRONMENT_DONE,
         e -> check("CreateCoreWebView2Controller", call(e, 3, this.window, controllerDone)));
      // Any running one may be used (1), the installed kind (0).
      check("CreateWebViewEnvironmentWithOptionsInternal", create.invokeInt(new Object[]{1, 0, new WString(data), null, environmentDone}));

      WinUser.MSG msg = new WinUser.MSG();
      while (!ending) {
         while (User32.INSTANCE.PeekMessage(msg, null, 0, 0, 1)) {
            User32.INSTANCE.TranslateMessage(msg);
            User32.INSTANCE.DispatchMessage(msg);
         }

         if (this.web != null) {
            this.step();
         }

         Thread.sleep(this.active && this.frameNanos > 0L ? 2L : 20L);
      }

      if (this.controller != null) {
         call(this.controller, 24);
      }

      Runtime.getRuntime().halt(0);
   }

   /** The controller is there: set the page up and open the address. */
   private void start(Pointer c) {
      call(c, 1);
      this.controller = c;
      Pointer c3 = query(c, CONTROLLER_3);
      if (c3 != null) {
         // The picture's size does not follow the screen's zoom.
         call(c3, 31, 0);
      }

      this.fit();
      check("put_IsVisible", call(c, 4, 1));
      PointerByReference p = new PointerByReference();
      check("get_CoreWebView2", call(c, 25, p));
      Pointer page = p.getValue();
      check("get_Settings", call(page, 3, p));
      Pointer settings = p.getValue();
      // No script dialogs, status bar, menus or zoom keys: nothing of its own outside the page.
      for (int put : new int[]{8, 10, 14, 18}) {
         call(settings, put, 0);
      }

      String agent = HostIn.text(this.in.options, "agent");
      Pointer settings2 = query(settings, SETTINGS_2);
      if (!agent.isEmpty() && settings2 != null) {
         call(settings2, 22, new WString(agent));
      }

      listen(page, 34, ON_MESSAGE, args -> this.out.event("msg", "text", string(args, 5)));
      // Giving several files is the one thing pages may do: the game asks about each of them itself.
      listen(page, 23, ON_PERMISSION, args -> call(args, 7, HostIn.flag(this.in.options, "files") && number(args, 4) == SEVERAL_DOWNLOADS ? ALLOW : DENY));
      listen(page, 7, ON_START, args -> {
         if (Schemes.allowed(string(args, 3))) {
            this.loading = true;
            this.aborted = null;
         } else {
            call(args, 8, 1);
         }
      });
      listen(page, 15, ON_COMPLETED, args -> {
         this.loading = false;
         int error = number(args, 4);
         if (number(args, 3) == 0 && error != 0 && error != CANCELED) {
            JsonObject o = new JsonObject();
            o.addProperty("k", "fail");
            o.addProperty("text", "");
            o.addProperty("url", string(page, 4));
            long now = System.nanoTime();
            if (error != ABORTED) {
               this.out.event(o);
            } else if (this.lastFile == 0L || now - this.lastFile > FILE_NANOS) {
               this.aborted = o;
               this.abortedAt = now;
            }
         }
      });
      listen(page, 44, ON_NEW_WINDOW, args -> {
         String url = string(args, 3);
         call(args, 6, 1);
         if (Schemes.allowed(url)) {
            call(page, 5, new WString(url));
         }
      });
      Pointer page4 = query(page, WEBVIEW_4);
      if (page4 != null) {
         listen(page4, 75, ON_DOWNLOAD, args -> {
            this.lastFile = System.nanoTime();
            this.aborted = null;
            if (HostIn.flag(this.in.options, "files")) {
               this.give(args);
            } else {
               call(args, 5, 1);
               this.out.event("download", "url", "");
            }
         });
      }

      String script = "window.__dsSend=s=>window.chrome.webview.postMessage(String(s));\n" + HostIn.text(this.in.options, "script");
      check("AddScript", call(page, 27, new WString(script), done("script", SCRIPT_DONE, id -> {
         JsonObject on = new JsonObject();
         on.addProperty("enabled", true);
         this.web = page;
         this.cdp("Emulation.setFocusEmulationEnabled", on);
         check("Navigate", call(page, 5, new WString(HostIn.text(this.in.options, "url"))));
         System.err.println("WebView2 is running");
      })));
   }

   // ------------------------------------------------------------------ files

   private void give(Pointer args) {
      // Not Edge's own list of downloads.
      call(args, 9, 1);
      PointerByReference p = new PointerByReference();
      if (this.given.size() >= MOST_DOWNLOADS || call(args, 3, p) < 0) {
         call(args, 5, 1);
         return;
      }

      Given f = new Given();
      f.operation = p.getValue();
      p = new PointerByReference();
      if (call(args, 10, p) < 0) {
         call(args, 5, 1);
         call(f.operation, 2);
         return;
      }

      f.wait = p.getValue();
      f.args = args;
      // Kept until the answer.
      call(args, 1);
      long id = ++this.lastGiven;
      this.given.put(id, f);
      listen(f.operation, 7, ON_DOWNLOAD_STATE, a -> this.lastChange = System.nanoTime());
      String path = string(args, 6);
      JsonObject o = new JsonObject();
      o.addProperty("k", "download");
      o.addProperty("id", id);
      o.addProperty("url", string(f.operation, 9));
      o.addProperty("name", path.substring(Math.max(path.lastIndexOf('\\'), path.lastIndexOf('/')) + 1));
      o.addProperty("size", Math.max(0L, big(f.operation, 12)));
      this.out.event(o);
   }

   /** The game's answer: where it goes, or null for no. */
   private void answer(long id, String path) {
      Given f = this.given.get(id);
      if (f == null) {
         return;
      }

      if (f.wait != null) {
         if (path == null || call(f.args, 7, new WString(path)) < 0) {
            call(f.args, 5, 1);
            f.over = path == null;
         }

         call(f.wait, 3);
         call(f.wait, 2);
         call(f.args, 2);
         f.wait = null;
         f.args = null;
      } else if (path == null) {
         call(f.operation, 18);
         f.over = true;
      }

      if (f.over) {
         this.forget(id);
      }
   }

   private void forget(long id) {
      Given f = this.given.remove(id);
      if (f != null) {
         call(f.operation, 2);
      }
   }

   private void tellFiles() {
      for (Map.Entry<Long, Given> e : List.copyOf(this.given.entrySet())) {
         Given f = e.getValue();
         if (f.wait != null) {
            continue;
         }

         long got = big(f.operation, 13);
         int state = number(f.operation, 16);
         if (got != f.told) {
            f.told = got;
            JsonObject o = new JsonObject();
            o.addProperty("k", "downloading");
            o.addProperty("id", e.getKey());
            o.addProperty("got", got);
            o.addProperty("size", Math.max(0L, big(f.operation, 12)));
            this.out.event(o);
         }

         if (state == DOWNLOAD_COMPLETED || state == DOWNLOAD_INTERRUPTED) {
            JsonObject o = new JsonObject();
            o.addProperty("k", "downloaded");
            o.addProperty("id", e.getKey());
            o.addProperty("ok", state == DOWNLOAD_COMPLETED);
            if (state == DOWNLOAD_INTERRUPTED) {
               System.err.println("A download stopped, reason " + number(f.operation, 17));
               // Some could go on later; nobody will, so its beginning goes away.
               call(f.operation, 18);
            }

            this.out.event(o);
            this.forget(e.getKey());
         }
      }
   }

   // ------------------------------------------------------------------ commands

   private void size(JsonObject o) {
      this.scale = HostIn.number(o, "scale");
      this.width = (int)Math.round(HostIn.number(o, "w") * this.scale);
      this.height = (int)Math.round(HostIn.number(o, "h") * this.scale);
      User32.INSTANCE.MoveWindow(this.window, AWAY, AWAY, this.width, this.height, true);
      if (this.screen != null) {
         this.screen.close();
      }

      this.screen = new Screen(this.window, this.width, this.height);
      this.fit();
   }

   private void fit() {
      if (this.controller != null) {
         Pointer c3 = query(this.controller, CONTROLLER_3);
         if (c3 != null) {
            call(c3, 29, this.scale);
         } else {
            call(this.controller, 8, this.scale);
         }

         Bounds b = new Bounds();
         b.right = this.width;
         b.bottom = this.height;
         check("put_Bounds", call(this.controller, 6, b));
      }
   }

   private void setFps(double fps) {
      this.frameNanos = fps <= 0.0 ? 0L : (long)(1.0E9 / fps);
   }

   private void cdp(String method, JsonObject params) {
      call(this.web, 36, new WString(method), new WString(params.toString()), null);
   }

   private void mouse(String type, double x, double y, int clicks, double dx, double dy) {
      JsonObject o = new JsonObject();
      o.addProperty("type", type);
      o.addProperty("x", x);
      o.addProperty("y", y);
      boolean wheel = type.equals("mouseWheel");
      o.addProperty("button", !wheel && (clicks > 0 || this.down) ? "left" : "none");
      o.addProperty("buttons", this.down ? 1 : 0);
      o.addProperty("clickCount", clicks);
      if (wheel) {
         o.addProperty("deltaX", dx);
         o.addProperty("deltaY", dy);
      }

      this.cdp("Input.dispatchMouseEvent", o);
   }

   private void run(JsonObject c) {
      double x = HostIn.number(c, "x");
      double y = HostIn.number(c, "y");
      switch (HostIn.text(c, "c")) {
         case "go" -> {
            if (Schemes.allowed(HostIn.text(c, "url"))) {
               call(this.web, 5, new WString(HostIn.text(c, "url")));
            }
         }
         case "back" -> call(this.web, 40);
         case "forward" -> call(this.web, 41);
         case "reload" -> call(this.web, 31);
         case "stop" -> call(this.web, 43);
         case "js" -> call(this.web, 29, new WString("(()=>{" + HostIn.text(c, "s") + "\n})();0"), null);
         case "down" -> {
            this.mouse("mouseMoved", x, y, 0, 0.0, 0.0);
            this.down = true;
            this.mouse("mousePressed", x, y, 1, 0.0, 0.0);
         }
         case "move" -> this.mouse("mouseMoved", x, y, 0, 0.0, 0.0);
         case "up" -> {
            this.down = false;
            this.mouse("mouseReleased", x, y, 1, 0.0, 0.0);
         }
         case "wheel" -> this.mouse("mouseWheel", x, y, 0, HostIn.number(c, "dx"), HostIn.number(c, "dy"));
         case "text" -> this.cdp("Input.insertText", CdpInput.text(HostIn.text(c, "s")));
         case "key" -> CdpInput.key(HostIn.text(c, "s")).forEach(k -> this.cdp("Input.dispatchKeyEvent", k));
         case "save" -> this.answer((long)HostIn.number(c, "id"), HostIn.text(c, "path"));
         case "stopfile" -> this.answer((long)HostIn.number(c, "id"), null);
         case "size" -> this.size(c);
         case "fps" -> this.setFps(HostIn.number(c, "n"));
         case "active" -> {
            // Hidden, the page's script stops what plays (phone.js).
            this.active = HostIn.flag(c, "on");
            call(this.controller, 4, this.active ? 1 : 0);
         }
         default -> {
         }
      }

      this.lastChange = System.nanoTime();
   }

   private void tellState() {
      JsonObject o = new JsonObject();
      o.addProperty("k", "nav");
      o.addProperty("url", string(this.web, 4));
      o.addProperty("title", string(this.web, 48));
      o.addProperty("back", number(this.web, 38) != 0);
      o.addProperty("forward", number(this.web, 39) != 0);
      o.addProperty("loading", this.loading);
      o.addProperty("progress", 0.0);
      String now = o.toString();
      if (!now.equals(this.state)) {
         this.state = now;
         this.out.event(o);
      }
   }

   private void step() {
      JsonObject c;
      while ((c = this.in.next()) != null) {
         this.run(c);
      }

      long now = System.nanoTime();
      if (now >= this.nextState) {
         this.nextState = now + STATE_NANOS;
         this.tellState();
         this.tellFiles();
         if (this.aborted != null && now - this.abortedAt > FILE_NANOS) {
            this.out.event(this.aborted);
            this.aborted = null;
         }
      }

      if (this.active && this.frameNanos > 0L && now >= this.nextFrame) {
         boolean still = now - this.lastChange > STILL_NANOS;
         this.nextFrame = Math.max(this.nextFrame + (still ? STILL_FRAME_NANOS : this.frameNanos), now);
         byte[] pixels = this.screen.picture();
         this.empty = pixels != null ? 0 : this.empty + 1;
         if (this.empty > GIVE_UP_AFTER) {
            fail("Windows gives no picture of the window");
         }

         if (pixels != null && this.out.offer(pixels, this.width, this.height)) {
            this.lastChange = now;
         }
      }
   }

   // ------------------------------------------------------------------ COM

   private static void check(String what, int result) {
      if (result < 0) {
         fail(what + ": 0x" + Integer.toHexString(result));
      }
   }

   private static void fail(String why) {
      System.err.println(why);
      System.err.flush();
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

   /** What a method gives back as text, or "". */
   private static String string(Pointer object, int method) {
      PointerByReference p = new PointerByReference();
      if (call(object, method, p) < 0 || p.getValue() == null) {
         return "";
      }

      String s = p.getValue().getWideString(0L);
      NativeLibrary.getInstance("ole32").getFunction("CoTaskMemFree", Function.ALT_CONVENTION).invokeVoid(new Object[]{p.getValue()});
      return s;
   }

   private static long big(Pointer object, int method) {
      LongByReference n = new LongByReference();
      return call(object, method, n) < 0 ? 0L : n.getValue();
   }

   private static int number(Pointer object, int method) {
      IntByReference n = new IntByReference();
      return call(object, method, n) < 0 ? 0 : n.getValue();
   }

   /** The same object as a newer version of itself, or null if this WebView2 is too old for that. */
   private static Pointer query(Pointer object, String id) {
      Memory guid = new Memory(16L);
      String hex = id.replace("-", "");
      guid.setInt(0L, (int)Long.parseLong(hex.substring(0, 8), 16));
      guid.setShort(4L, (short)Integer.parseInt(hex.substring(8, 12), 16));
      guid.setShort(6L, (short)Integer.parseInt(hex.substring(12, 16), 16));
      for (int i = 0; i < 8; i++) {
         guid.setByte(8L + i, (byte)Integer.parseInt(hex.substring(16 + i * 2, 18 + i * 2), 16));
      }

      PointerByReference p = new PointerByReference();
      return call(object, 0, guid, p) < 0 ? null : p.getValue();
   }

   private static void listen(Pointer object, int add, String id, Result then) {
      Event event = (self, sender, args) -> {
         try {
            then.accept(args);
         } catch (RuntimeException e) {
            e.printStackTrace();
         }

         return 0;
      };
      Memory token = new Memory(8L);
      KEEP.add(token);
      call(object, add, handler(id, event), token);
   }

   private static Pointer done(String name, String id, Result then) {
      Done done = (self, error, object) -> {
         if (error < 0 || object == null) {
            fail("no " + name + ": 0x" + Integer.toHexString(error));
         } else {
            then.accept(object);
         }

         return 0;
      };
      return handler(id, done);
   }

   /** A COM object with the one method Invoke, as WebView2 wants for its answers. */
   private static Pointer handler(String id, Callback invoke) {
      QueryInterface query = (self, wanted, result) -> {
         String asked = guid(wanted);
         boolean known = asked.equals(IUNKNOWN) || asked.equals(id);
         result.setPointer(0L, known ? self : null);
         return known ? 0 : E_NOINTERFACE;
      };
      Count count = self -> 1;
      Memory table = new Memory(4L * Native.POINTER_SIZE);
      table.setPointer(0L, CallbackReference.getFunctionPointer(query));
      table.setPointer(Native.POINTER_SIZE, CallbackReference.getFunctionPointer(count));
      table.setPointer(2L * Native.POINTER_SIZE, CallbackReference.getFunctionPointer(count));
      table.setPointer(3L * Native.POINTER_SIZE, CallbackReference.getFunctionPointer(invoke));
      Memory object = new Memory(Native.POINTER_SIZE);
      object.setPointer(0L, table);
      KEEP.addAll(List.of(query, count, invoke, table, object));
      return object;
   }

   static String guid(Pointer p) {
      return String.format(Locale.ROOT, "%08X-%04X-%04X-%02X%02X-%02X%02X%02X%02X%02X%02X", p.getInt(0L), p.getShort(4L), p.getShort(6L),
         p.getByte(8L), p.getByte(9L), p.getByte(10L), p.getByte(11L), p.getByte(12L), p.getByte(13L), p.getByte(14L), p.getByte(15L));
   }

   /** Memory that Windows draws the window into. */
   private static final class Screen {
      private final WinDef.HWND window;
      private final WinDef.HDC dc;
      private final WinDef.HBITMAP bitmap;
      private final WinNT.HANDLE before;
      private final Pointer bits;
      private final int size;

      Screen(WinDef.HWND window, int width, int height) {
         this.window = window;
         this.size = width * height * 4;
         this.dc = GDI32.INSTANCE.CreateCompatibleDC(null);
         WinGDI.BITMAPINFO info = new WinGDI.BITMAPINFO();
         info.bmiHeader.biWidth = width;
         // Negative: the first line is the top one.
         info.bmiHeader.biHeight = -height;
         info.bmiHeader.biPlanes = 1;
         info.bmiHeader.biBitCount = 32;
         info.bmiHeader.biCompression = WinGDI.BI_RGB;
         PointerByReference memory = new PointerByReference();
         this.bitmap = GDI32.INSTANCE.CreateDIBSection(this.dc, info, WinGDI.DIB_RGB_COLORS, memory, null, 0);
         if (this.bitmap == null) {
            fail("no bitmap");
         }

         this.before = GDI32.INSTANCE.SelectObject(this.dc, this.bitmap);
         this.bits = memory.getValue();
      }

      byte[] picture() {
         return User32.INSTANCE.PrintWindow(this.window, this.dc, PW_RENDERFULLCONTENT) ? this.bits.getByteArray(0L, this.size) : null;
      }

      void close() {
         GDI32.INSTANCE.SelectObject(this.dc, this.before);
         GDI32.INSTANCE.DeleteObject(this.bitmap);
         GDI32.INSTANCE.DeleteDC(this.dc);
      }
   }
}
