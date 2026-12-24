import dev.ossphone.os.Device;
import dev.ossphone.os.Keys;
import dev.ossphone.os.PhoneOS;
import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.file.*;
import java.util.Map;
import javax.imageio.ImageIO;
import javax.swing.*;

/** The phone in a window of its own, without Minecraft, to try an app. See simulate.sh. Not part of the mod. */
public class Simulator extends JPanel {
   private static final Map<Integer, Integer> KEYS = Map.ofEntries(Map.entry(KeyEvent.VK_LEFT, Keys.LEFT), Map.entry(KeyEvent.VK_RIGHT, Keys.RIGHT), Map.entry(KeyEvent.VK_UP, Keys.UP),
      Map.entry(KeyEvent.VK_DOWN, Keys.DOWN), Map.entry(KeyEvent.VK_SPACE, Keys.SPACE), Map.entry(KeyEvent.VK_ENTER, Keys.ENTER), Map.entry(KeyEvent.VK_BACK_SPACE, Keys.BACKSPACE),
      Map.entry(KeyEvent.VK_HOME, Keys.HOME), Map.entry(KeyEvent.VK_END, Keys.END), Map.entry(KeyEvent.VK_DELETE, Keys.DELETE));
   /** The keys that move the player, also as they come out of a Thai keyboard. */
   private static final Map<Integer, String> WALK = Map.of(Keys.UP, "wW\u0e44\"", Keys.LEFT, "aA\u0e1f\u0e24", Keys.DOWN, "sS\u0e2b\u0e06", Keys.RIGHT, "dD\u0e01\u0e0f");
   private static Path home;
   private static volatile Device.Skin skin;
   private final PhoneOS os = new PhoneOS();
   private BufferedImage shown;
   private BufferedImage next;
   private final java.util.Set<Integer> held = new java.util.HashSet<>();
   private volatile float mx = -1000.0F;
   private volatile float my = -1000.0F;
   private JFrame frame;
   /** The phone lies on its side, and so does the window. */
   private volatile boolean side;
   private boolean locked;
   private int fromX;
   private int fromY;

   public static void main(String[] args) throws Exception {
      home = Path.of(args[0]);
      Files.createDirectories(home.resolve("photos"));
      System.setProperty("ossphone.data", home.resolve("data").toString());
      System.setProperty("ossphone.photos", home.resolve("photos").toString());
      // Settings and best scores stay here too, away from the game's.
      Path config = Files.createDirectories(home.resolve("config"));
      Object loader = net.fabricmc.loader.api.FabricLoader.getInstance();
      for (var f : loader.getClass().getDeclaredFields()) {
         if (f.getType() == Path.class && f.getName().equals("configDir")) {
            f.setAccessible(true);
            f.set(loader, config);
         }
      }

      Device demo = Device.get();
      Device.set(device(demo));
      Path own = home.resolve("skin.png");
      if (!Files.exists(own) || !wear(ImageIO.read(own.toFile()))) {
         wear(picture("entity/player/wide/steve"));
      }

      friends(home.resolve("friends"));
      SwingUtilities.invokeAndWait(() -> open(args.length > 1 ? args[1] : null));
   }

   /** Two friends who are not there, so that chats and the inbox of TokTok can be tried. What is sent to them waits. */
   private static void friends(Path dir) throws Exception {
      var store = new dev.ossphone.comms.CommsStore(dir);
      if (store.contacts().isEmpty()) {
         var alex = java.util.UUID.randomUUID();
         store.ensure(alex, "Alex (demo)");
         store.ensure(java.util.UUID.randomUUID(), "Mint (demo)");
         var add = store.getClass().getDeclaredMethod("addTheirs", java.util.UUID.class, String.class, String.class, long.class, dev.ossphone.comms.CommsStore.Photo.class, String.class);
         add.setAccessible(true);
         add.invoke(store, alex, "demo1", "Look at this one!", System.currentTimeMillis() - 60_000L, null, null);
         add.invoke(store, alex, "demo2", "https://www.tiktok.com/@tiktok/video/7106594312292453675", System.currentTimeMillis() - 50_000L, null, null);
      }

      var field = dev.ossphone.comms.Comms.class.getDeclaredField("store");
      field.setAccessible(true);
      field.set(dev.ossphone.comms.Comms.get(), store);
   }

   /** The demo device, plus pictures from the Minecraft jar on the class path. */
   static Device device(Device demo) {
      return (Device)Proxy.newProxyInstance(Simulator.class.getClassLoader(), new Class<?>[]{Device.class}, (p, m, a) -> {
         if (m.getName().equals("skin")) {
            return skin;
         } else if (m.getName().equals("texture")) {
            return picture((String)a[0]);
         } else if (m.getName().equals("file")) {
            return Sounds.gameFile((String)a[0]);
         } else if (m.getName().equals("sound")) {
            Sounds.play((String)a[0], (Float)a[1], (Float)a[2]);
            return null;
         } else if (m.getName().equals("music")) {
            Sounds.music((String)a[0], (Float)a[1]);
            return null;
         }

         try {
            m.setAccessible(true);
            return m.invoke(demo, a);
         } catch (InvocationTargetException e) {
            throw e.getCause();
         }
      });
   }

   static BufferedImage picture(String name) throws Exception {
      try (InputStream in = Simulator.class.getResourceAsStream("/assets/minecraft/textures/" + name + ".png")) {
         return in == null ? null : ImageIO.read(in);
      }
   }

   /** False if the picture is not a skin. Old skins (64 x 32) use one arm and leg for both sides. */
   static boolean wear(BufferedImage from) {
      if (from == null || from.getWidth() != 64 || from.getHeight() != 64 && from.getHeight() != 32) {
         return false;
      }

      BufferedImage image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
      Graphics2D g = image.createGraphics();
      g.drawImage(from, 0, 0, null);
      if (from.getHeight() == 32) {
         g.drawImage(from.getSubimage(0, 16, 16, 16), 16, 48, null);
         g.drawImage(from.getSubimage(40, 16, 16, 16), 32, 48, null);
      }

      g.dispose();
      // Thin arms leave the last columns of the arm empty.
      skin = new Device.Skin(image, from.getHeight() == 64 && image.getRGB(54, 25) >>> 24 == 0);
      return true;
   }

   /** The skin a player wears, or null if there is nobody of that name. */
   static byte[] skinOf(String who) throws Exception {
      if (!who.matches("[A-Za-z0-9_]{1,16}")) {
         return null;
      }

      byte[] id = get("https://api.mojang.com/users/profiles/minecraft/" + who);
      if (id == null) {
         return null;
      }

      String uuid = com.google.gson.JsonParser.parseString(new String(id)).getAsJsonObject().get("id").getAsString();
      byte[] profile = get("https://sessionserver.mojang.com/session/minecraft/profile/" + uuid);
      if (profile == null) {
         return null;
      }

      String packed = com.google.gson.JsonParser.parseString(new String(profile)).getAsJsonObject().getAsJsonArray("properties").get(0).getAsJsonObject().get("value").getAsString();
      var textures = com.google.gson.JsonParser.parseString(new String(java.util.Base64.getDecoder().decode(packed))).getAsJsonObject().getAsJsonObject("textures");
      if (!textures.has("SKIN")) {
         return null;
      }

      String url = textures.getAsJsonObject("SKIN").get("url").getAsString().replaceFirst("^http:", "https:");
      return url.startsWith("https://textures.minecraft.net/") ? get(url) : null;
   }

   private static byte[] get(String url) throws Exception {
      try (var http = java.net.http.HttpClient.newBuilder().connectTimeout(java.time.Duration.ofSeconds(8L)).build()) {
         var r = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(url)).timeout(java.time.Duration.ofSeconds(12L)).build(), java.net.http.HttpResponse.BodyHandlers.ofByteArray());
         return r.statusCode() == 200 ? r.body() : null;
      }
   }

   private static void open(String app) {
      JFrame frame = new JFrame("OSS Phone");
      Simulator phone = new Simulator();
      phone.frame = frame;
      phone.fit();
      JButton choose = new JButton("ใส่สกินจากไฟล์ .png…");
      choose.setFocusable(false);
      choose.addActionListener(e -> {
         FileDialog d = new FileDialog(frame, "Skin", FileDialog.LOAD);
         d.setFilenameFilter((dir, name) -> name.toLowerCase().endsWith(".png"));
         d.setVisible(true);
         if (d.getFile() != null) {
            File f = new File(d.getDirectory(), d.getFile());
            try {
               if (wear(ImageIO.read(f))) {
                  Files.copy(f.toPath(), home.resolve("skin.png"), StandardCopyOption.REPLACE_EXISTING);
               } else {
                  JOptionPane.showMessageDialog(frame, "ไฟล์นี้ไม่ใช่สกิน Minecraft (ต้องเป็น 64 x 64)");
               }
            } catch (Exception x) {
               JOptionPane.showMessageDialog(frame, "เปิดไฟล์นี้ไม่ได้");
            }
         }

         phone.requestFocusInWindow();
      });
      JButton name = new JButton("ใส่สกินจากชื่อผู้เล่น…");
      name.setFocusable(false);
      name.addActionListener(e -> {
         String who = JOptionPane.showInputDialog(frame, "ชื่อใน Minecraft (จะถามสกินจากเซิร์ฟเวอร์ของ Mojang)", "Skin", JOptionPane.PLAIN_MESSAGE);
         if (who != null && !who.isBlank()) {
            name.setEnabled(false);
            Thread.ofVirtual().start(() -> {
               String wrong = null;
               try {
                  byte[] png = skinOf(who.trim());
                  if (png == null) {
                     wrong = "ไม่พบผู้เล่นชื่อนี้ (ต้องเป็นบัญชีแท้)";
                  } else if (wear(ImageIO.read(new ByteArrayInputStream(png)))) {
                     Files.write(home.resolve("skin.png"), png);
                  } else {
                     wrong = "อ่านสกินนี้ไม่ได้";
                  }
               } catch (Exception x) {
                  wrong = "โหลดสกินไม่ได้ ลองเช็กอินเทอร์เน็ต";
               }

               String say = wrong;
               SwingUtilities.invokeLater(() -> {
                  name.setEnabled(true);
                  if (say != null) {
                     JOptionPane.showMessageDialog(frame, say);
                  }

                  phone.requestFocusInWindow();
               });
            });
         } else {
            phone.requestFocusInWindow();
         }
      });
      JPanel bar = new JPanel(new GridLayout(1, 2));
      bar.add(name);
      bar.add(choose);
      frame.add(bar, BorderLayout.NORTH);
      frame.add(phone);
      frame.pack();
      frame.setResizable(false);
      frame.setLocationRelativeTo(null);
      frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
      frame.addWindowListener(new WindowAdapter() {
         @Override
         public void windowClosing(WindowEvent e) {
            Runtime.getRuntime().halt(0);
         }
      });
      frame.setVisible(true);
      phone.requestFocusInWindow();
      Thread t = new Thread(() -> phone.loop(app), "phone");
      t.setDaemon(true);
      t.start();
   }

   private void fit() {
      Rectangle most = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
      float k = this.side ? Math.min(1.0F, Math.min((most.width - 40) / 1092.0F, (most.height - 90) / 512.0F)) : Math.min(1.0F, (most.height - 90) / 1092.0F);
      this.setPreferredSize(new Dimension(Math.round((this.side ? 1092 : 512) * k), Math.round((this.side ? 512 : 1092) * k)));
   }

   /** Turns the window with the phone, and takes or gives back the mouse. */
   private void follow() {
      boolean turned = this.os.landscapeActive();
      if (turned != this.side) {
         this.side = turned;
         this.fit();
         this.frame.pack();
         this.frame.setLocationRelativeTo(null);
      }

      boolean lock = this.os.locksMouse() && this.isFocusOwner();
      if (lock != this.locked) {
         this.locked = lock;
         this.setCursor(lock ? this.getToolkit().createCustomCursor(new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB), new Point(), "none") : Cursor.getDefaultCursor());
         if (lock) {
            this.center();
         }
      }
   }

   private void center() {
      Point p = this.getLocationOnScreen();
      this.fromX = this.getWidth() / 2;
      this.fromY = this.getHeight() / 2;
      Pointer.to(p.x + this.fromX, p.y + this.fromY);
   }

   private Simulator() {
      this.setFocusable(true);
      this.enableInputMethods(false);
      MouseAdapter mouse = new MouseAdapter() {
         @Override
         public void mousePressed(MouseEvent e) {
            Simulator.this.requestFocusInWindow();
            this.mouseMoved(e);
            if (SwingUtilities.isRightMouseButton(e)) {
               Simulator.this.post(os -> os.secondaryClick());
               return;
            }

            float x = Simulator.this.mx;
            float y = Simulator.this.my;
            Simulator.this.post(os -> os.press(x, y));
         }

         @Override
         public void mouseReleased(MouseEvent e) {
            if (SwingUtilities.isRightMouseButton(e)) {
               return;
            }

            float x = Simulator.this.mx;
            float y = Simulator.this.my;
            Simulator.this.post(os -> os.release(x, y));
         }

         @Override
         public void mouseDragged(MouseEvent e) {
            this.mouseMoved(e);
            if (SwingUtilities.isRightMouseButton(e)) {
               return;
            }

            float x = Simulator.this.mx;
            float y = Simulator.this.my;
            Simulator.this.post(os -> os.drag(x, y));
         }

         @Override
         public void mouseMoved(MouseEvent e) {
            Simulator s = Simulator.this;
            if (s.locked) {
               // Only how far it moves counts; the pointer goes back to the middle before it can leave the window.
               s.os.moved(e.getX() - s.fromX, e.getY() - s.fromY);
               s.fromX = e.getX();
               s.fromY = e.getY();
               s.mx = 256.0F;
               s.my = 546.0F;
               if (Math.abs(e.getX() - s.getWidth() / 2) > s.getWidth() / 5 || Math.abs(e.getY() - s.getHeight() / 2) > s.getHeight() / 5) {
                  s.center();
               }
            } else if (s.side) {
               s.mx = e.getY() * 512.0F / s.getHeight();
               s.my = 1092.0F - e.getX() * 1092.0F / s.getWidth();
            } else {
               s.mx = e.getX() * 512.0F / s.getWidth();
               s.my = e.getY() * 1092.0F / s.getHeight();
            }
         }

         @Override
         public void mouseWheelMoved(MouseWheelEvent e) {
            float x = Simulator.this.mx;
            float y = Simulator.this.my;
            double by = -e.getPreciseWheelRotation();
            Simulator.this.post(os -> os.scroll(x, y, by));
         }
      };
      this.addMouseListener(mouse);
      this.addMouseMotionListener(mouse);
      this.addMouseWheelListener(mouse);
      this.addFocusListener(new FocusAdapter() {
         @Override
         public void focusLost(FocusEvent e) {
            if (Simulator.this.locked) {
               // The window went to the back: the game waits.
               Simulator.this.post(os -> os.back());
            }

            Simulator.this.letGo();
         }
      });
      this.addKeyListener(new KeyAdapter() {
         @Override
         public void keyPressed(KeyEvent e) {
            if (e.getKeyCode() == KeyEvent.VK_ESCAPE) {
               Simulator.this.post(os -> os.back());
            } else if (Simulator.this.os.walked() && walk(e) != null) {
               // Held keys repeat.
               int code = walk(e);
               if (Simulator.this.held.add(code)) {
                  Simulator.this.post(os -> os.held(code, true));
               }
            } else if (e.isControlDown() || e.isMetaDown()) {
               int code = switch (e.getKeyCode()) {
                  case KeyEvent.VK_C -> Keys.COPY;
                  case KeyEvent.VK_X -> Keys.CUT;
                  case KeyEvent.VK_A -> Keys.ALL;
                  default -> 0;
               };
               if (code != 0) {
                  Simulator.this.post(os -> os.key(code));
               } else if (e.getKeyCode() == KeyEvent.VK_V) {
                  try {
                     String text = (String)Toolkit.getDefaultToolkit().getSystemClipboard().getData(java.awt.datatransfer.DataFlavor.stringFlavor);
                     Simulator.this.post(os -> os.pasted(text));
                  } catch (Exception x) {
                     // Nothing to paste.
                  }
               }
            } else if (KEYS.containsKey(e.getKeyCode())) {
               int code = KEYS.get(e.getKeyCode());
               boolean chosen = e.isShiftDown() && code != Keys.ENTER && code != Keys.SPACE && code != Keys.BACKSPACE && code != Keys.DELETE;
               Simulator.this.post(os -> os.key(chosen ? code | Keys.SHIFTED : code));
            }
         }

         @Override
         public void keyReleased(KeyEvent e) {
            Integer code = walk(e);
            if (code != null && Simulator.this.held.remove(code)) {
               Simulator.this.post(os -> os.held(code, false));
            }
         }

         @Override
         public void keyTyped(KeyEvent e) {
            if (!e.isControlDown() && !e.isMetaDown() && !Simulator.this.os.walked() && e.getKeyChar() >= ' ' && e.getKeyChar() != 127) {
               Simulator.this.post(os -> os.typed(String.valueOf(e.getKeyChar())));
            }
         }
      });
   }

   private static Integer walk(KeyEvent e) {
      int k = e.getKeyCode();
      if (k == KeyEvent.VK_SHIFT || k == KeyEvent.VK_CONTROL) {
         return Keys.DASH;
      }

      for (Map.Entry<Integer, String> w : WALK.entrySet()) {
         if (k == w.getValue().charAt(1) || w.getValue().indexOf(e.getKeyChar()) >= 0) {
            return w.getKey();
         }
      }

      Integer code = KEYS.get(k);
      return code == null || code != Keys.LEFT && code != Keys.RIGHT && code != Keys.UP && code != Keys.DOWN && code != Keys.SPACE ? null : code;
   }

   /** As in the mod: the window does not wait for the picture that is being painted. */
   private void post(java.util.function.Consumer<PhoneOS> input) {
      this.os.post(() -> input.accept(this.os));
   }

   private void letGo() {
      this.held.forEach(code -> this.post(os -> os.held(code, false)));
      this.held.clear();
   }

   private static int[] pixels(BufferedImage image) {
      return ((java.awt.image.DataBufferInt)image.getRaster().getDataBuffer()).getData();
   }

   private void loop(String app) {
      if (app != null) {
         // Whatever the Store would load first.
         this.os.setInstalled(app, true);
         this.os.openApp(app);
      }

      BufferedImage upright = null;
      while (true) {
         long start = System.nanoTime();
         SwingUtilities.invokeLater(this::follow);
         boolean flat = this.os.landscapeActive();
         double k = this.getGraphicsConfiguration().getDefaultTransform().getScaleX();
         int w = Math.max(1, (int)(this.getWidth() * k));
         int h = Math.max(1, (int)(this.getHeight() * k));
         if (flat != w > h) {
            // The window has not turned yet.
            try {
               Thread.sleep(10L);
            } catch (InterruptedException e) {
               return;
            }

            continue;
         }

         // As in the game: the phone is always drawn upright, and what is ready is turned.
         int uw = flat ? h : w;
         int uh = flat ? w : h;
         if (upright == null || upright.getWidth() != uw || upright.getHeight() != uh) {
            upright = new BufferedImage(uw, uh, BufferedImage.TYPE_INT_RGB);
         }

         if (this.next == null || this.next.getWidth() != w || this.next.getHeight() != h) {
            this.next = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
         }

         // Before every picture the phone is asked whether anything changed. Music goes on only while it is.
         this.os.takeInput();
         this.os.stateHash();
         Graphics2D g = upright.createGraphics();
         try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.scale(uw / 512.0, uh / 1092.0);
            this.os.render(g, this.mx, this.my);
         } finally {
            g.dispose();
         }

         int[] from = pixels(upright);
         int[] to = pixels(this.next);
         if (flat) {
            for (int y = 0; y < uh; y++) {
               for (int x = 0; x < uw; x++) {
                  to[x * w + w - 1 - y] = from[y * uw + x];
               }
            }
         } else {
            System.arraycopy(from, 0, to, 0, to.length);
         }

         BufferedImage done = this.next;
         this.next = this.shown;
         this.shown = done;
         this.repaint();
         long left = 16_000_000L - (System.nanoTime() - start);
         try {
            Thread.sleep(Math.max(1L, left / 1_000_000L));
         } catch (InterruptedException e) {
            return;
         }
      }
   }

   @Override
   protected void paintComponent(Graphics g) {
      BufferedImage image = this.shown;
      if (image != null) {
         g.drawImage(image, 0, 0, this.getWidth(), this.getHeight(), null);
      }
   }
}

/** Puts the mouse pointer somewhere. On a Mac without the rights that a {@link Robot} would ask for. */
final class Pointer {
   private static java.lang.invoke.MethodHandle warp;
   private static java.lang.invoke.MethodHandle join;
   private static Robot robot;

   static {
      try {
         if (System.getProperty("os.name").toLowerCase().contains("mac")) {
            var linker = java.lang.foreign.Linker.nativeLinker();
            var lib = java.lang.foreign.SymbolLookup.libraryLookup("/System/Library/Frameworks/CoreGraphics.framework/CoreGraphics", java.lang.foreign.Arena.global());
            var point = java.lang.foreign.MemoryLayout.structLayout(java.lang.foreign.ValueLayout.JAVA_DOUBLE, java.lang.foreign.ValueLayout.JAVA_DOUBLE);
            warp = linker.downcallHandle(lib.findOrThrow("CGWarpMouseCursorPosition"), java.lang.foreign.FunctionDescriptor.of(java.lang.foreign.ValueLayout.JAVA_INT, point));
            join = linker.downcallHandle(lib.findOrThrow("CGAssociateMouseAndMouseCursorPosition"), java.lang.foreign.FunctionDescriptor.of(java.lang.foreign.ValueLayout.JAVA_INT, java.lang.foreign.ValueLayout.JAVA_INT));
         } else {
            robot = new Robot();
         }
      } catch (Exception e) {
         System.err.println("the mouse cannot be held here: " + e);
      }
   }

   static void to(int x, int y) {
      try {
         if (warp != null) {
            try (var arena = java.lang.foreign.Arena.ofConfined()) {
               var p = arena.allocate(16L, 8L);
               p.set(java.lang.foreign.ValueLayout.JAVA_DOUBLE, 0L, x);
               p.set(java.lang.foreign.ValueLayout.JAVA_DOUBLE, 8L, y);
               int a = (int)warp.invokeExact(p);
               // Without this the pointer stands still for a moment.
               int b = (int)join.invokeExact(1);
            }
         } else if (robot != null) {
            robot.mouseMove(x, y);
         }
      } catch (Throwable e) {
         System.err.println("the mouse cannot be held here: " + e);
      }
   }
}

/** The sounds of the Minecraft that is installed on this computer; silent where there is none. */
final class Sounds {
   private static final float RATE = 44100.0F;
   private static final java.util.concurrent.LinkedBlockingQueue<Voice> NEW = new java.util.concurrent.LinkedBlockingQueue<>();
   private static final Map<String, float[][]> READY = new java.util.concurrent.ConcurrentHashMap<>();
   private static com.google.gson.JsonObject events;
   private static com.google.gson.JsonObject files;
   private static Path objects;
   private static boolean started;
   private static volatile String wanted;
   private static volatile float wantedVolume;
   private static volatile long asked;

   private static final class Voice {
      private float[][] sound;
      private net.minecraft.client.sounds.JOrbisAudioStream stream;
      private String name;
      private double at;
      private double step;
      private float volume;
   }

   /** From the Minecraft jar, or from the files the launcher downloaded. */
   static byte[] gameFile(String name) {
      try (InputStream in = Simulator.class.getResourceAsStream("/assets/minecraft/" + name)) {
         if (in != null) {
            return in.readAllBytes();
         }

         start();
         return Files.readAllBytes(file("minecraft/" + name));
      } catch (Exception e) {
         return null;
      }
   }

   private static synchronized boolean start() {
      if (!started) {
         started = true;
         try {
            String home = System.getProperty("user.home");
            String os = System.getProperty("os.name").toLowerCase();
            Path game = os.contains("mac") ? Path.of(home, "Library/Application Support/minecraft") : os.contains("win") ? Path.of(System.getenv("APPDATA"), ".minecraft") : Path.of(home, ".minecraft");
            objects = game.resolve("assets/objects");
            File[] indexes = game.resolve("assets/indexes").toFile().listFiles((d, n) -> n.endsWith(".json"));
            java.util.Arrays.sort(indexes, java.util.Comparator.comparingLong(File::lastModified).reversed());
            files = com.google.gson.JsonParser.parseString(Files.readString(indexes[0].toPath())).getAsJsonObject().getAsJsonObject("objects");
            events = com.google.gson.JsonParser.parseString(Files.readString(file("minecraft/sounds.json"))).getAsJsonObject();
         } catch (Exception e) {
            System.err.println("no Minecraft sounds here: " + e);
         }

         if (events != null && !GraphicsEnvironment.isHeadless()) {
            Thread t = new Thread(Sounds::mix, "sounds");
            t.setDaemon(true);
            t.start();
         }
      }

      return events != null && !GraphicsEnvironment.isHeadless();
   }

   private static Path file(String name) {
      String hash = files.getAsJsonObject(name).get("hash").getAsString();
      return objects.resolve(hash.substring(0, 2)).resolve(hash);
   }

   /** One of an event's sounds, by chance: its file and how loud it is; null if the game has none. */
   private static Object[] pick(String event) {
      if (event.startsWith("ossphone:")) {
         // The mod's own music.
         return new Object[]{Simulator.class.getResource("/assets/ossphone/sounds/" + event.substring(9).replace('.', '/') + ".ogg"), 1.0F};
      }

      if (!events.has(event)) {
         return null;
      }

      com.google.gson.JsonArray all = events.getAsJsonObject(event).getAsJsonArray("sounds");
      com.google.gson.JsonElement one = all.get((int)(Math.random() * all.size()));
      String name = one.isJsonObject() ? one.getAsJsonObject().get("name").getAsString() : one.getAsString();
      float volume = one.isJsonObject() && one.getAsJsonObject().has("volume") ? one.getAsJsonObject().get("volume").getAsFloat() : 1.0F;
      return new Object[]{file("minecraft/sounds/" + name.replace("minecraft:", "") + ".ogg"), volume};
   }

   static void play(String event, float volume, float pitch) {
      if (!start()) {
         return;
      }

      try {
         Object[] one = pick(event);
         if (one == null) {
            System.err.println("the game has no sound " + event);
            return;
         }

         Voice v = new Voice();
         v.sound = READY.computeIfAbsent(one[0].toString(), p -> {
            try (var in = new net.minecraft.client.sounds.JOrbisAudioStream(Files.newInputStream((Path)one[0]))) {
               var all = new it.unimi.dsi.fastutil.floats.FloatArrayList();
               while (in.readChunk(all::add)) {
               }

               return new float[][]{all.toFloatArray(), {in.getFormat().getChannels(), in.getFormat().getSampleRate()}};
            } catch (Exception e) {
               throw new IllegalStateException(e);
            }
         });
         v.step = v.sound[1][1] / RATE * pitch;
         v.volume = volume * (Float)one[1];
         NEW.add(v);
      } catch (RuntimeException e) {
         System.err.println("sound " + event + ": " + e);
      }
   }

   static void music(String event, float volume) {
      if (start()) {
         wanted = event;
         wantedVolume = volume;
         asked = System.nanoTime();
      }
   }

   private static Voice song(String event) throws Exception {
      Object[] one = pick(event);
      Voice v = new Voice();
      v.name = event;
      v.stream = one == null ? null : new net.minecraft.client.sounds.JOrbisAudioStream(one[0] instanceof java.net.URL u ? u.openStream() : Files.newInputStream((Path)one[0]));
      v.volume = one == null ? 0.0F : (Float)one[1];
      return v;
   }

   private static void mix() {
      java.util.List<Voice> on = new java.util.ArrayList<>();
      var tune = new it.unimi.dsi.fastutil.floats.FloatArrayList();
      Voice song = null;
      float loud = 0.0F;
      double at = 0.0;
      int frames = 512;
      byte[] out = new byte[frames * 4];
      float[] mixed = new float[frames * 2];
      try (var line = javax.sound.sampled.AudioSystem.getSourceDataLine(new javax.sound.sampled.AudioFormat(RATE, 16, 2, true, false))) {
         line.open(line.getFormat(), out.length * 4);
         line.start();
         while (true) {
            NEW.drainTo(on);
            java.util.Arrays.fill(mixed, 0.0F);
            for (Voice v : on) {
               int ch = (int)v.sound[1][0];
               for (int i = 0; i < frames; i++, v.at += v.step) {
                  int f = (int)v.at * ch;
                  if (f + ch > v.sound[0].length) {
                     break;
                  }

                  mixed[i * 2] += v.sound[0][f] * v.volume;
                  mixed[i * 2 + 1] += v.sound[0][f + ch - 1] * v.volume;
               }
            }

            on.removeIf(v -> (int)v.at * (int)v.sound[1][0] + v.sound[1][0] > v.sound[0].length);
            String name = System.nanoTime() - asked < 700_000_000L ? wanted : null;
            if (song != null && !song.name.equals(name) && loud < 0.01F) {
               song = null;
            }

            if (song == null && name != null) {
               song = song(name);
               tune.clear();
               at = 0.0;
               loud = wantedVolume;
            }

            if (song != null && song.stream != null) {
               int ch = song.stream.getFormat().getChannels();
               double step = song.stream.getFormat().getSampleRate() / RATE;
               while (tune.size() < (at + frames * step + 2) * ch) {
                  if (!song.stream.readChunk(tune::add)) {
                     // From the start again.
                     Voice again = song(song.name);
                     song.stream = again.stream;
                  }
               }

               float want = song.name.equals(name) ? wantedVolume : 0.0F;
               for (int i = 0; i < frames; i++, at += step) {
                  loud += (want - loud) * 0.0002F;
                  int f = (int)at * ch;
                  mixed[i * 2] += tune.getFloat(f) * loud * song.volume;
                  mixed[i * 2 + 1] += tune.getFloat(f + ch - 1) * loud * song.volume;
               }

               int used = (int)at * ch;
               if (used > 40000) {
                  tune.removeElements(0, used);
                  at -= (int)at;
               }
            }

            for (int i = 0; i < mixed.length; i++) {
               int n = (int)(Math.max(-1.0F, Math.min(1.0F, mixed[i])) * 30000.0F);
               out[i * 2] = (byte)n;
               out[i * 2 + 1] = (byte)(n >> 8);
            }

            line.write(out, 0, out.length);
         }
      } catch (Exception e) {
         System.err.println("no sound: " + e);
      }
   }
}
