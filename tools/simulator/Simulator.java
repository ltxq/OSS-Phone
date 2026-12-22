import dev.ossphone.os.Device;
import dev.ossphone.os.Keys;
import dev.ossphone.os.PhoneOS;
import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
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
      Map.entry(KeyEvent.VK_DOWN, Keys.DOWN), Map.entry(KeyEvent.VK_SPACE, Keys.SPACE), Map.entry(KeyEvent.VK_ENTER, Keys.ENTER), Map.entry(KeyEvent.VK_BACK_SPACE, Keys.BACKSPACE));
   private static Path home;
   private static volatile Device.Skin skin;
   private final PhoneOS os = new PhoneOS();
   private BufferedImage shown;
   private BufferedImage next;
   private volatile float mx = -1000.0F;
   private volatile float my = -1000.0F;

   public static void main(String[] args) throws Exception {
      home = Path.of(args[0]);
      Files.createDirectories(home.resolve("photos"));
      System.setProperty("ossphone.data", home.resolve("data").toString());
      System.setProperty("ossphone.photos", home.resolve("photos").toString());
      Device demo = Device.get();
      Device.set(device(demo));
      Path own = home.resolve("skin.png");
      if (!Files.exists(own) || !wear(ImageIO.read(own.toFile()))) {
         wear(picture("entity/player/wide/steve"));
      }

      SwingUtilities.invokeAndWait(() -> open(args.length > 1 ? args[1] : null));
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

   private static void open(String app) {
      JFrame frame = new JFrame("OSS Phone");
      Simulator phone = new Simulator();
      int h = Math.min(1092, GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds().height - 90);
      phone.setPreferredSize(new Dimension(Math.round(h * 512.0F / 1092.0F), h));
      JButton choose = new JButton("ใช้สกินของฉัน (ไฟล์ .png)…");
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
      frame.add(choose, BorderLayout.NORTH);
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

   private Simulator() {
      this.setFocusable(true);
      this.enableInputMethods(false);
      MouseAdapter mouse = new MouseAdapter() {
         @Override
         public void mousePressed(MouseEvent e) {
            Simulator.this.requestFocusInWindow();
            this.mouseMoved(e);
            Simulator.this.os.press(Simulator.this.mx, Simulator.this.my);
         }

         @Override
         public void mouseReleased(MouseEvent e) {
            Simulator.this.os.release(Simulator.this.mx, Simulator.this.my);
         }

         @Override
         public void mouseDragged(MouseEvent e) {
            this.mouseMoved(e);
            Simulator.this.os.drag(Simulator.this.mx, Simulator.this.my);
         }

         @Override
         public void mouseMoved(MouseEvent e) {
            Simulator.this.mx = e.getX() * 512.0F / Simulator.this.getWidth();
            Simulator.this.my = e.getY() * 1092.0F / Simulator.this.getHeight();
         }

         @Override
         public void mouseWheelMoved(MouseWheelEvent e) {
            Simulator.this.os.scroll(Simulator.this.mx, Simulator.this.my, -e.getPreciseWheelRotation());
         }
      };
      this.addMouseListener(mouse);
      this.addMouseMotionListener(mouse);
      this.addMouseWheelListener(mouse);
      this.addKeyListener(new KeyAdapter() {
         @Override
         public void keyPressed(KeyEvent e) {
            if (e.getKeyCode() == KeyEvent.VK_ESCAPE) {
               Simulator.this.os.back();
            } else if (KEYS.containsKey(e.getKeyCode())) {
               Simulator.this.os.key(KEYS.get(e.getKeyCode()));
            }
         }

         @Override
         public void keyTyped(KeyEvent e) {
            if (e.getKeyChar() >= ' ' && e.getKeyChar() != 127) {
               Simulator.this.os.typed(String.valueOf(e.getKeyChar()));
            }
         }
      });
   }

   private void loop(String app) {
      if (app != null) {
         this.os.openApp(app);
      }

      double k = this.getGraphicsConfiguration().getDefaultTransform().getScaleX();
      int w = (int)(this.getWidth() * k);
      int h = (int)(this.getHeight() * k);
      this.next = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
      BufferedImage other = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
      while (true) {
         long start = System.nanoTime();
         Graphics2D g = this.next.createGraphics();
         g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
         g.scale(w / 512.0, h / 1092.0);
         this.os.render(g, this.mx, this.my);
         g.dispose();
         BufferedImage done = this.next;
         this.next = this.shown == null ? other : this.shown;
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
      v.stream = one == null ? null : new net.minecraft.client.sounds.JOrbisAudioStream(Files.newInputStream((Path)one[0]));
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
