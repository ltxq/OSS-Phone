package dev.ossphone.web;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.ossphone.os.PhoneOS;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;
import javax.imageio.ImageIO;

/**
 * Pictures and files out of web pages, with a real engine and two small servers on this computer. Arguments: nothing for
 * the names only, "system" or "chrome" for an engine, and a folder for pictures of the phone.
 */
public final class SaveChecks {
   private static final double K = 512.0 / 360.0;
   private static int bad;
   private static PhoneOS os;
   private static Path pictures;
   private static byte[] webp = new byte[0];

   private static void check(String what, boolean ok) {
      System.out.println((ok ? "PASS " : "FAIL ") + what);
      bad += ok ? 0 : 1;
   }

   private static void name(String wished, String is) {
      String got = SafeName.of(wished);
      check("name " + wished.replace("\u202e", "<turned>") + " -> " + got, got.equals(is));
   }

   private static void names() throws Exception {
      name("map.zip", "map.zip");
      name("../../../evil.zip", "evil.zip");
      name("C:\\Windows\\a.png", "a.png");
      name("..", "download");
      name("a.exe. . ", "a.exe");
      name("photo\u202egnp.exe", "photognp.exe");
      name("a:b.txt", "a_b.txt");
      name("CON.txt", "_CON.txt");
      name("\u0e23\u0e39\u0e1b.png", "\u0e23\u0e39\u0e1b.png");
      check("a long name keeps its end", SafeName.of("a".repeat(400) + ".tar.gz").endsWith(".gz") && SafeName.of("a".repeat(400) + ".gz").length() <= 100);
      check("programs", SafeName.program("x.EXE") && SafeName.program(SafeName.of("a.bat. ")) && SafeName.program("a.zip.scr") && !SafeName.program("a.zip") && !SafeName.program("exe"));
      check("mods come with a word of warning", SafeName.care("mod.jar") && !SafeName.program("mod.jar") && !SafeName.care("a.png"));
      check("names from servers", SafeName.of("attachment; filename=\"a b.zip\"", "https://x/y", "").equals("a b.zip")
         && SafeName.of("attachment; filename=x; filename*=UTF-8''%E0%B8%81.pdf", "https://x/y", "").equals("\u0e01.pdf")
         && SafeName.of("", "https://x/a/pic?w=3", "image/png").equals("pic.png") && SafeName.of("", "https://x/", "").equals("download"));
      Path dir = Files.createTempDirectory("ossphone-names");
      Files.createFile(dir.resolve("a.zip"));
      check("never over another file", SafeName.free(dir, "a.zip").getFileName().toString().equals("a (2).zip"));
   }

   // ------------------------------------------------------------------ servers

   private static byte[] png(Color c) throws IOException {
      BufferedImage b = new BufferedImage(120, 60, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = b.createGraphics();
      g.setColor(c);
      g.fillRect(0, 0, 120, 60);
      g.dispose();
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      ImageIO.write(b, "png", out);
      return out.toByteArray();
   }

   private static void answer(HttpExchange e, int code, String type, byte[] body, String... more) throws IOException {
      e.getResponseHeaders().add("Content-Type", type);
      for (int i = 0; i < more.length; i += 2) {
         e.getResponseHeaders().add(more[i], more[i + 1]);
      }

      e.sendResponseHeaders(code, body.length);
      e.getResponseBody().write(body);
      e.close();
   }

   private static HttpServer server() throws IOException {
      HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
      s.setExecutor(Executors.newCachedThreadPool(r -> {
         Thread t = new Thread(r);
         t.setDaemon(true);
         return t;
      }));
      s.createContext("/", e -> {
         String path = e.getRequestURI().getPath();
         boolean known = String.valueOf(e.getRequestHeaders().getFirst("Cookie")).contains("who=me");
         switch (path) {
            case "/red.png" -> answer(e, 200, "image/png", png(Color.RED));
            case "/mine.png" -> answer(e, known ? 200 : 403, "image/png", png(Color.GREEN));
            case "/put" -> {
               webp = e.getRequestBody().readAllBytes();
               answer(e, 200, "text/plain", new byte[0]);
            }
            case "/made.webp" -> answer(e, 200, "image/webp", webp);
            case "/file" -> answer(e, 200, "application/zip", new byte[300_000], "Content-Disposition", "attachment; filename=\"some map.zip\"");
            case "/signed" -> answer(e, known ? 200 : 403, "application/zip", new byte[1234], "Content-Disposition", "attachment; filename=\"mine.zip\"");
            case "/mod" -> answer(e, 200, "application/java-archive", new byte[2000], "Content-Disposition", "attachment; filename=\"a-really-long-name-of-a-mod-for-the-game-1.21.11+fabric.jar\"");
            case "/prog" -> answer(e, 200, "application/octet-stream", new byte[2000], "Content-Disposition", "attachment; filename=\"setup.exe\"");
            case "/slow" -> {
               e.getResponseHeaders().add("Content-Disposition", "attachment; filename=\"big.zip\"");
               e.sendResponseHeaders(200, 40_000_000L);
               try {
                  for (int i = 0; i < 400; i++) {
                     e.getResponseBody().write(new byte[100_000]);
                     Thread.sleep(40L);
                  }
               } catch (IOException | InterruptedException x) {
                  // Cancelled.
               }

               e.close();
            }
            default -> answer(e, 404, "text/plain", new byte[0]);
         }
      });
      return s;
   }

   private static String page(String other) throws IOException {
      String blue = "data:image/png;base64," + Base64.getEncoder().encodeToString(png(Color.BLUE));
      String links = "";
      int y = 340;
      for (String l : new String[]{"/file", "/signed", "/mod", "/prog", "/slow"}) {
         links += "<a style='top:" + y + "px' href='" + l + "'>" + l + "</a>";
         y += 40;
      }

      return "<!doctype html><meta name=viewport content='width=device-width'><style>body{margin:0}img,div,a{position:absolute;left:20px;width:160px;height:70px}a{height:36px}</style>"
         + "<a style='top:0;height:70px' href='/next'><img style='left:0' src='" + other + "/red.png'></a>"
         + "<img id=w style='top:80px'><img style='top:160px' src='" + blue + "'><div style='top:240px;background-image:url(/mine.png)'></div>" + links
         + "<a id=b style='left:200px;top:100px' download='made.txt'>made</a><script>"
         + "document.getElementById('b').href=URL.createObjectURL(new Blob(['hello']));"
         + "const c=document.createElement('canvas');c.width=120;c.height=60;const g=c.getContext('2d');g.fillStyle='#ff00ff';g.fillRect(0,0,120,60);"
         + "c.toBlob(async b=>{await fetch('/put',{method:'POST',body:b});document.getElementById('w').src='" + other + "/made.webp';document.title='ready'},'image/webp',1)</script>";
   }

   // ------------------------------------------------------------------ the phone

   private static Object get(Object of, String field) throws Exception {
      Field f = of.getClass().getDeclaredField(field);
      f.setAccessible(true);
      return f.get(of);
   }

   private static BufferedImage draw() throws Exception {
      BufferedImage b = new BufferedImage(PhoneOS.W, PhoneOS.H, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = b.createGraphics();
      os.stateHash();
      os.render(g, -1000.0F, -1000.0F);
      g.dispose();
      return b;
   }

   private static boolean until(double seconds, BooleanSupplier done) throws Exception {
      long end = System.nanoTime() + (long)(seconds * 1.0E9);
      while (!done.getAsBoolean()) {
         if (System.nanoTime() > end) {
            return false;
         }

         draw();
         Thread.sleep(8L);
      }

      return true;
   }

   private static void run(double seconds) throws Exception {
      until(seconds, () -> false);
   }

   private static void keep(String name) throws Exception {
      if (pictures != null) {
         ImageIO.write(draw(), "png", pictures.resolve(name + ".png").toFile());
      }
   }

   private static List<String> labels(Object menu) throws Exception {
      List<String> out = new ArrayList<>();
      for (Object i : (List<?>)get(menu, "items")) {
         Method m = i.getClass().getDeclaredMethod("label");
         m.setAccessible(true);
         out.add((String)m.invoke(i));
      }

      return out;
   }

   private static Object menu() {
      try {
         return get(os, "menu");
      } catch (Exception e) {
         return null;
      }
   }

   private static void press(double x, double y) {
      os.press((float)x, (float)y);
   }

   private static void tap(int x, int y) throws Exception {
      press(x * K, 128 + y * K);
      draw();
      os.release((float)(x * K), (float)(128 + y * K));
   }

   private static List<String> hold(int y) throws Exception {
      press(80 * K, 128 + y * K);
      boolean came = until(2.5, () -> menu() != null);
      os.release((float)(80 * K), (float)(128 + y * K));
      run(0.25);
      return came && menu() != null ? labels(menu()) : List.of();
   }

   private static void choose(int i) throws Exception {
      Object m = menu();
      press((float)get(m, "x") + 40.0F, (float)get(m, "y") + 26.0F + 52.0F * i);
      os.release(10.0F, 10.0F);
   }

   private static List<Path> in(Path dir) {
      try (Stream<Path> s = Files.list(dir)) {
         return s.sorted().toList();
      } catch (IOException e) {
         return List.of();
      }
   }

   private static void picture(String what, int y, Path photos, Color is) throws Exception {
      int before = in(photos).size();
      List<String> all = hold(y);
      if (is == Color.RED) {
         keep("menu");
      }

      check(what + ": the menu is there " + all, !all.isEmpty() && all.get(0).equals("Save Picture"));
      if (all.isEmpty()) {
         return;
      }

      choose(0);
      boolean came = until(20.0, () -> in(photos).size() > before);
      run(0.3);
      BufferedImage b = came ? ImageIO.read(in(photos).stream().max(java.util.Comparator.comparingLong(p -> p.toFile().lastModified())).get().toFile()) : null;
      Color c = b == null ? null : new Color(b.getRGB(50, 30));
      boolean right = false;
      for (Path p : in(photos)) {
         BufferedImage one = ImageIO.read(p.toFile());
         Color d = new Color(one.getRGB(50, 30));
         right |= one.getWidth() == 120 && Math.abs(d.getRed() - is.getRed()) + Math.abs(d.getGreen() - is.getGreen()) + Math.abs(d.getBlue() - is.getBlue()) < 40;
      }

      check(what + ": is in the photos, right as it was " + c, came && right);
      run(0.6);
   }

   /** Taps a link and says yes; what then is in the folder. */
   private static boolean asked(int y) throws Exception {
      return asked(80, y);
   }

   private static boolean asked(int x, int y) throws Exception {
      tap(x, y);
      return until(8.0, () -> PhoneBrowser.get().downloads().question() != null);
   }

   private static void answer(boolean yes) throws Exception {
      run(0.75);
      Downloads.Item q = PhoneBrowser.get().downloads().question();
      float h = q.care() ? 264.0F : 226.0F;
      press(yes ? 366.0F : 146.0F, (PhoneOS.H + h) * 0.5F - 30.0F);
      os.release(1.0F, 1.0F);
   }

   private static void engine(boolean chrome) throws Exception {
      Path home = Files.createTempDirectory("ossphone-save");
      Path photos = Files.createDirectories(home.resolve("photos"));
      Path files = Files.createDirectories(home.resolve("files"));
      System.setProperty("ossphone.data", home.resolve("data").toString());
      System.setProperty("ossphone.photos", photos.toString());
      System.setProperty("ossphone.downloads", files.toString());
      System.setProperty("ossphone.web.dir", home.resolve("browser").toString());
      System.setProperty("ossphone.nosystemweb", String.valueOf(chrome));
      Object loader = net.fabricmc.loader.api.FabricLoader.getInstance();
      for (Field f : loader.getClass().getDeclaredFields()) {
         if (f.getType() == Path.class && f.getName().equals("configDir")) {
            f.setAccessible(true);
            f.set(loader, Files.createDirectories(home.resolve("config")));
         }
      }

      HttpServer mine = server();
      HttpServer other = server();
      byte[] page = page("http://127.0.0.1:" + other.getAddress().getPort()).getBytes(StandardCharsets.UTF_8);
      mine.createContext("/start", e -> answer(e, 200, "text/html; charset=utf-8", page, "Set-Cookie", "who=me; HttpOnly", "Content-Security-Policy", "default-src 'self' 'unsafe-inline' data: blob: http://127.0.0.1:*"));
      mine.start();
      other.start();

      os = new PhoneOS();
      Field locked = PhoneOS.class.getDeclaredField("locked");
      locked.setAccessible(true);
      locked.set(os, false);
      os.openApp("browser");
      run(0.6);
      Object app = get(get(os, "open"), "app");
      Method open = app.getClass().getDeclaredMethod("open", String.class);
      open.setAccessible(true);
      open.invoke(app, "http://127.0.0.1:" + mine.getAddress().getPort() + "/start");
      Downloads all = PhoneBrowser.get().downloads();
      check("the page opens", until(40.0, () -> PhoneBrowser.get().page() != null && PhoneBrowser.get().page().title().equals("ready") && PhoneBrowser.get().page().frame() != null));
      run(1.0);
      keep("page");

      picture("of another site, in a link", 30, photos, Color.RED);
      picture("webp of another site", 110, photos, Color.MAGENTA);
      picture("in the page itself", 190, photos, Color.BLUE);
      picture("behind other things, only when signed in", 270, photos, Color.GREEN);
      check("a link alone has a menu too", hold(355).equals(List.of("Open in New Tab", "Copy Link")));
      press(500.0F, 1000.0F);
      os.release(500.0F, 1000.0F);
      check("nothing there, no menu", hold(585).isEmpty());

      check("a file is asked about", asked(355));
      check("under its own name only: " + all.question().name(), all.question().name().equals("some map.zip") && all.question().size() == 300_000L && all.question().host().equals("127.0.0.1"));
      run(0.7);
      keep("question");
      check("and nothing is there yet", in(files).isEmpty());
      answer(false);
      run(0.6);
      check("no is no", in(files).isEmpty() && all.question() == null && !all.busy());
      check("asked about again", asked(355));
      answer(true);
      check("then it comes", until(10.0, () -> !all.busy()) && in(files).equals(List.of(files.resolve("some map.zip"))) && Files.size(files.resolve("some map.zip")) == 300_000L);
      asked(355);
      answer(true);
      check("a second one beside it", until(10.0, () -> !all.busy()) && Files.exists(files.resolve("some map (2).zip")) && in(files).size() == 2);

      asked(435);
      run(0.7);
      keep("question_mod");
      check("a mod has a warning", all.question() != null && all.question().care());
      answer(false);
      run(0.3);
      tap(80, 475);
      run(2.0);
      check("a program is refused", all.question() == null && !all.busy() && in(files).size() == 2);

      check("a large one is asked about", asked(515));
      answer(true);
      check("and is on its way", until(6.0, () -> !all.running().isEmpty() && all.running().get(0).got() > 1_000_000L));
      keep("coming");
      press(468.0F, 921.0F);
      os.release(468.0F, 921.0F);
      run(1.5);
      check("cancelled, nothing of it stays " + in(files), !all.busy() && in(files).size() == 2);

      if (!chrome) {
         check("one that needs signing in", asked(395));
         answer(true);
         check("comes too", until(10.0, () -> !all.busy()) && Files.size(files.resolve("mine.zip")) == 1234L);
         check("one that the page made", asked(220, 115));
         answer(true);
         check("comes as well", until(10.0, () -> !all.busy()) && Files.readString(files.resolve("made.txt")).equals("hello"));
      }

      PhoneBrowser.get().page().js("window.__dsSend(JSON.stringify({k:'download',id:7,url:'http://127.0.0.1/x',name:'x.zip',size:5}))");
      run(1.0);
      check("a page's script can't pretend", all.question() == null);
      PageKeeper.closeAll();
      Thread.sleep(1500L);
   }

   public static void main(String[] args) throws Exception {
      List<String> a = Arrays.asList(args);
      if (a.size() > 1) {
         pictures = Files.createDirectories(Path.of(a.get(1)));
      }

      if (a.isEmpty()) {
         names();
      } else {
         engine(a.get(0).equals("chrome"));
      }

      System.out.println(bad == 0 ? "ALL PASS" : bad + " FAILED");
      System.exit(bad == 0 ? 0 : 1);
   }
}
