package dev.ossphone.os;

import dev.ossphone.comms.FriendPicture;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/** Checks that need no game: banners under a finger, and the friend's picture in a video call. */
public final class PhoneChecks {
   private static int bad;
   private static PhoneOS os;

   private static void check(String what, boolean ok) {
      System.out.println((ok ? "PASS " : "FAIL ") + what);
      bad += ok ? 0 : 1;
   }

   /** What does not change is not worked out again, and comes out the same as if it were. */
   private static void frames() {
      var way = new dev.ossphone.render.Hold.Way(0.1F, 0.05F, 4.0F, 3.0F, 2.0F, 1.1F);
      var usual = dev.ossphone.render.Hold.Way.USUAL;
      var kept = new dev.ossphone.render.Hold();
      boolean same = true;
      for (float zoom : new float[]{0.0F, 0.0F, 0.4F, 0.4F, 1.0F, 0.0F}) {
         kept.solve(way, usual, 0.0F, zoom, -1, 1.2F, 0.7F);
         var anew = new dev.ossphone.render.Hold();
         anew.solve(way, usual, 0.0F, zoom, -1, 1.2F, 0.7F);
         same &= kept.phone.equals(anew.phone) && kept.hand.equals(anew.hand);
         // The headphones' cord pulls at it.
         kept.phone.translate(1.0F, 2.0F, 3.0F);
         kept.hand.scale(2.0F);
      }

      check("the phone is held the same whether or not that was worked out before", same);
      var dress = dev.ossphone.cases.Dress.seen(dev.ossphone.cases.Look.read("1;s;ff8fb8;ffffff;79;0;-1;4;own;ffaff5,ff83f1,3d4152;3d4152;60;76;Sora;0;0;+cube,ffaff5,100,S|ball,ef6f8e,100,|;v:heart,1,-17,202,0,1|"));
      var stage = new dev.ossphone.cases.Stage();
      float[] at = {0.0006F, 0, 0, 0, 0, 0.0006F, 0, 0, 0, 0, 0.0006F, 0, 0.03F, -0.02F, -0.35F, 1};
      int before = 0;
      int beads = 0;
      int shell = 0;
      for (int i = 0; i < 480; i++) {
         stage.hold(dress, at, null, null, null, 0, 0, 0, false, Math.sin(i * 0.02) * 6.0, 0, 1 / 480.0);
         if (i == 0) {
            before = made(stage, 2);
            shell = made(stage, 5);
         }
      }

      beads = made(stage, 2) - before;
      check("a second of swinging at 480 frames: the beads are made anew 260 times at most, not in every frame (" + beads + ")", beads > 100 && beads <= 260);
      check("the case itself is not made anew while only the strap swings", made(stage, 5) == shell && stage.batches().get(5).n > 0);
   }

   private static int made(dev.ossphone.cases.Stage s, int batch) {
      return s.batches().get(batch).made;
   }

   public static void main(String[] args) throws Exception {
      Path home = Files.createTempDirectory("ossphone-phone");
      System.setProperty("ossphone.data", home.resolve("data").toString());
      System.setProperty("ossphone.photos", Files.createDirectories(home.resolve("photos")).toString());
      Object loader = net.fabricmc.loader.api.FabricLoader.getInstance();
      for (Field f : loader.getClass().getDeclaredFields()) {
         if (f.getType() == Path.class && f.getName().equals("configDir")) {
            f.setAccessible(true);
            f.set(loader, Files.createDirectories(home.resolve("config")));
            Files.writeString(home.resolve("config").resolve("ossphone.json"), "{\"color\": 4, \"blurBackground\": false}");
         }
      }

      var cfg = dev.ossphone.OssConfig.get();
      check("a settings file from before is read", cfg.selfieAngle() != null && Files.readString(home.resolve("config").resolve("ossphone.json")).contains("4"));
      check("and the world is not drawn twice for a call", cfg.blurBackground());
      cfg.setBlurBackground(false);
      check("unless the player asks for it", !cfg.blurBackground());
      cfg.setBlurBackground(true);
      os = new PhoneOS();
      set("locked", false);
      banner();
      picture();
      scaler();
      frames();
      System.exit(bad == 0 ? 0 : 1);
   }

   private static Object get(String name) throws Exception {
      Field f = PhoneOS.class.getDeclaredField(name);
      f.setAccessible(true);
      return f.get(os);
   }

   private static void set(String name, Object to) throws Exception {
      Field f = PhoneOS.class.getDeclaredField(name);
      f.setAccessible(true);
      f.set(os, to);
   }

   private static void run(long ms) throws Exception {
      BufferedImage b = new BufferedImage(PhoneOS.W, PhoneOS.H, BufferedImage.TYPE_INT_RGB);
      long end = System.currentTimeMillis() + ms;
      do {
         Graphics2D g = b.createGraphics();
         os.render(g, -1000.0F, -1000.0F);
         g.dispose();
         Thread.sleep(10L);
      } while (System.currentTimeMillis() < end);
   }

   private static void show() throws Exception {
      os.goHome();
      os.notify("settings", "A title", "Some words");
      run(500L);
      check("a banner shows", get("banner") != null && get("bannerOutAt").equals(0L));
   }

   private static void pull(float x, float y, float dx, float dy, long ms) throws Exception {
      // As the game hands it over: each step with the time at which the mouse was there, however slow this computer is just now.
      long began = System.nanoTime();
      set("inputAt", began);
      os.press(x, y);
      check("pressing a banner opens nothing yet", get("open") == null && get("bannerOutAt").equals(0L));
      int steps = (int)(ms / 8L);
      for (int i = 1; i <= steps; i++) {
         set("inputAt", began + i * 8_000_000L);
         os.drag(x + dx * i / steps, y + dy * i / steps);
      }

      os.release(x + dx, y + dy);
      set("inputAt", 0L);
   }

   private static void banner() throws Exception {
      float[][] away = {{0.0F, -60.0F}, {200.0F, 0.0F}, {-200.0F, 0.0F}};
      for (float[] by : away) {
         show();
         pull(256.0F, 120.0F, by[0], by[1], 160L);
         run(450L);
         check("pulled by " + Arrays.toString(by) + " it is gone, and nothing opened", get("banner") == null && get("open") == null);
      }

      show();
      pull(256.0F, 120.0F, 0.0F, -22.0F, 40L);
      run(450L);
      check("a short flick up is enough", get("banner") == null && get("open") == null);

      show();
      pull(256.0F, 120.0F, 40.0F, 0.0F, 800L);
      run(500L);
      check("pulled a little and let go it slides back", get("banner") != null && get("open") == null && get("bannerX").equals(0.0F));
      pull(256.0F, 120.0F, 0.0F, 80.0F, 160L);
      check("pulled down it stays", get("banner") != null && get("bannerOutAt").equals(0L) && get("open") == null);
      run(500L);

      os.press(256.0F, 120.0F);
      run(4800L);
      check("held it does not leave", get("banner") != null && get("bannerOutAt").equals(0L));
      os.release(258.0F, 121.0F);
      check("a tap opens its app", get("open") != null);
      run(400L);
      run(400L);
      check("and the banner leaves", get("banner") == null);
   }

   private static byte[] frame(int number, int w, int h, int kind, int hd, int y, int u, int v) {
      int half = (w + 1) / 2 * ((h + 1) / 2);
      ByteBuffer b = ByteBuffer.allocate(32 + w * h + half * 2).order(ByteOrder.LITTLE_ENDIAN);
      b.putInt(w).putInt(h).putInt(number).putInt(kind).putInt(hd).putInt(0).putDouble(System.nanoTime() / 1.0E6);
      for (int i = 0; i < w * h; i++) {
         b.put((byte)y);
      }

      for (int i = 0; i < half * 2; i++) {
         b.put((byte)(kind == 1 ? i % 2 == 0 ? u : v : i < half ? u : v));
      }

      return b.array();
   }

   private static boolean near(BufferedImage img, int r, int g, int b) {
      for (int[] at : new int[][]{{0, 0}, {img.getWidth() - 1, img.getHeight() - 1}}) {
         int c = img.getRGB(at[0], at[1]);
         if (Math.abs((c >> 16 & 255) - r) > 2 || Math.abs((c >> 8 & 255) - g) > 2 || Math.abs((c & 255) - b) > 2) {
            return false;
         }
      }

      return true;
   }

   private static void picture() throws Exception {
      FriendPicture p = new FriendPicture();
      check("no picture before the first", p.latest() == null);
      p.take(frame(1, 5, 3, 0, 1, 63, 102, 240));
      check("red of HD colours, at an odd size", p.latest().getWidth() == 5 && near(p.latest(), 255, 0, 0));
      p.take(frame(2, 6, 4, 1, 0, 81, 90, 240));
      check("red of the older colours, in pairs", p.latest().getWidth() == 6 && near(p.latest(), 255, 0, 0));
      p.take(frame(4, 6, 4, 0, 1, 235, 128, 128));
      p.take(frame(3, 6, 4, 0, 1, 16, 128, 128));
      check("one that comes late is left out", near(p.latest(), 255, 255, 255));
      byte[] cut = Arrays.copyOf(frame(5, 6, 4, 0, 1, 16, 128, 128), 40);
      p.take(cut);
      p.take(new byte[3]);
      check("half a picture is left out", near(p.latest(), 255, 255, 255));
      BufferedImage mine = new BufferedImage(6, 4, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = mine.createGraphics();
      g.setColor(new java.awt.Color(200, 60, 40));
      g.fillRect(0, 0, 6, 4);
      g.dispose();
      var make = Class.forName("dev.ossphone.comms.Comms").getDeclaredMethod("i420", BufferedImage.class);
      make.setAccessible(true);
      byte[] sent = (byte[])make.invoke(null, mine);
      byte[] got = Arrays.copyOf(frame(6, 6, 4, 0, 0, 0, 0, 0), 32 + sent.length);
      System.arraycopy(sent, 0, got, 32, sent.length);
      p.take(got);
      check("what we send has the colours it had", near(p.latest(), 200, 60, 40));
   }

   /** Our own way to draw a picture in another size looks like the one of Java. */
   private static void scaler() {
      BufferedImage img = new BufferedImage(90, 160, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = img.createGraphics();
      g.setPaint(new java.awt.GradientPaint(0.0F, 0.0F, java.awt.Color.RED, 90.0F, 160.0F, java.awt.Color.CYAN));
      g.fillRect(0, 0, 90, 160);
      g.setPaint(new java.awt.GradientPaint(10.0F, 0.0F, java.awt.Color.WHITE, 60.0F, 0.0F, java.awt.Color.BLUE));
      g.fillOval(10, 20, 50, 70);
      g.dispose();
      double worst = 0.0;
      for (boolean mirrored : new boolean[]{false, true}) {
         for (double k : new double[]{0.7, 1.0, 1.25, 2.0}) {
            BufferedImage[] both = new BufferedImage[2];
            for (int i = 0; i < 2; i++) {
               both[i] = new BufferedImage(300, 400, BufferedImage.TYPE_INT_ARGB);
               Graphics2D to = both[i].createGraphics();
               to.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
               to.scale(k, k);
               int x1 = mirrored ? 120 : 20;
               int x2 = mirrored ? 20 : 120;
               if (i == 0) {
                  to.drawImage(img, x1, 20, x2, 180, 5, 10, 85, 150, null);
               } else {
                  dev.ossphone.camera.Scaler.draw(to, img, x1, 20, x2, 180, 5, 10, 85, 150);
               }

               check("it leaves the drawing as it was", to.getTransform().getScaleX() == k);
               to.dispose();
            }

            long sum = 0L;
            for (int y = 0; y < 400; y++) {
               for (int x = 0; x < 300; x++) {
                  int a = both[0].getRGB(x, y);
                  int b = both[1].getRGB(x, y);
                  sum += Math.abs((a >> 16 & 255) - (b >> 16 & 255)) + Math.abs((a >> 8 & 255) - (b >> 8 & 255)) + Math.abs((a & 255) - (b & 255));
               }
            }

            worst = Math.max(worst, sum / (100.0 * 160.0 * k * k * 3.0));
         }
      }

      check("a picture in another size looks the same: off by " + worst, worst < 2.0);
   }
}
