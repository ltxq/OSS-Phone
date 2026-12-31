package dev.ossphone.os;

import dev.ossphone.comms.Comms;
import dev.ossphone.comms.Remote;
import dev.ossphone.os.apps.SettingsApp;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** The real phone's screen on this one: where the picture is, where a touch lands, and that nothing goes out that must not. */
public final class RealPhoneChecks {
   private static boolean bad;
   private static PhoneOS os;
   private static SettingsApp app;
   private static Object mirror;
   private static Remote remote;
   private static Path shots;

   private static void check(String what, boolean ok) {
      System.out.println((ok ? "PASS " : "FAIL ") + what);
      bad |= !ok;
   }

   private static BufferedImage draw(String name) throws Exception {
      BufferedImage b = new BufferedImage(PhoneOS.W, PhoneOS.H, BufferedImage.TYPE_INT_RGB);
      Graphics2D g = b.createGraphics();
      Ui.quality(g);
      app.render(g, -1000.0F, -1000.0F, os);
      g.dispose();
      if (shots != null) {
         ImageIO.write(b, "png", shots.resolve(name + ".png").toFile());
      }

      return b;
   }

   private static void set(String name, Object value) throws Exception {
      Field f = Remote.class.getDeclaredField(name);
      f.setAccessible(true);
      f.set(remote, value);
   }

   /** A picture as the page hands it over: red above, blue below. */
   private static byte[] picture(int w, int h, int number) {
      byte[] all = new byte[32 + w * h * 4];
      ByteBuffer b = ByteBuffer.wrap(all).order(ByteOrder.LITTLE_ENDIAN).putInt(w).putInt(h).putInt(number).putInt(2).putInt(0).putInt(0).putDouble(number * 20.0);
      b.position(32);
      for (int i = 0; i < w * h; i++) {
         b.putInt(i < w * h / 2 ? 0xFF0000FF : 0xFFFF0000);
      }

      return all;
   }

   private static float[] at(float x, float y, boolean out) throws Exception {
      Method m = mirror.getClass().getDeclaredMethod("at", float.class, float.class, boolean.class);
      m.setAccessible(true);
      return (float[])m.invoke(mirror, x, y, out);
   }

   private static boolean near(float a, float b) {
      return Math.abs(a - b) < 0.01F;
   }

   public static void main(String[] args) throws Exception {
      if (args.length > 0) {
         shots = Files.createDirectories(Path.of(args[0]));
         Lang.use(args.length > 1 ? args[1] : "en");
      }

      Constructor<Remote> made = Remote.class.getDeclaredConstructor(Comms.class, Path.class);
      made.setAccessible(true);
      remote = made.newInstance(Comms.get(), Files.createTempDirectory("ossphone-real"));
      Field f = Comms.class.getDeclaredField("remote");
      f.setAccessible(true);
      f.set(Comms.get(), remote);
      os = new PhoneOS();
      app = new SettingsApp();
      Field page = SettingsApp.class.getDeclaredField("page");
      page.setAccessible(true);
      page.set(app, "mirror");
      Field inside = SettingsApp.class.getDeclaredField("mirror");
      inside.setAccessible(true);
      mirror = inside.get(app);
      draw("setup");
      check("nothing is touched before it is shared", !app.press(256.0F, 500.0F, os) && !remote.hand() && !app.wantsText());
      Method share = Remote.class.getDeclaredMethod("sharing", boolean.class, boolean.class, boolean.class);
      share.setAccessible(true);
      share.invoke(remote, true, true, false);
      dev.ossphone.comms.FriendPicture mine = new dev.ossphone.comms.FriendPicture(25.0);
      set("mine", mine);
      mine.take(picture(576, 1280, 1));
      Thread.sleep(60L);
      BufferedImage b = draw("watching");
      check("the picture is there", (b.getRGB(256, 200) & 0xFFFFFF) == 0xFF0000 && (b.getRGB(256, 800) & 0xFFFFFF) == 0x0000FF);
      check("only looked at: no touch, no typing", !app.press(256.0F, 500.0F, os) && !app.wantsText());
      remote.setWrites(true);
      check("typing needs the owner's leave as well", !app.wantsText());
      share.invoke(remote, true, true, true);
      draw("control");
      check("with leave it is touched", app.press(256.0F, 500.0F, os));
      app.release(256.0F, 500.0F, os);
      float[] mid = at(256.0F, (58.0F + 966.0F) * 0.5F, false);
      check("the middle is the middle", mid != null && near(mid[0], 0.5F) && near(mid[1], 0.5F));
      float k = (966.0F - 58.0F) / 1280.0F;
      float left = 256.0F - 288.0F * k;
      float[] corner = at(left + 1.0F, 59.0F, false);
      check("the corner is the corner", corner != null && near(corner[0], 0.0F) && near(corner[1], 0.0F));
      check("beside the picture is no touch", at(left - 5.0F, 500.0F, false) == null && !app.press(left - 5.0F, 500.0F, os));
      float[] out = at(left - 50.0F, 1090.0F, true);
      check("a finger that leaves it stays at the edge", out != null && out[0] == 0.0F && out[1] == 1.0F);
      check("the buttons leave this phone's own home bar free", !app.press(256.0F, PhoneOS.HOME_BAR_ZONE + 5.0F, os));
      set("writes", true);
      check("typing goes there, and only then", app.wantsText() && app.typed("a", os));
      share.invoke(remote, true, false, true);
      check("the end of sharing ends all of it", !remote.hand() && !remote.writes() && !app.wantsText() && !app.press(256.0F, 500.0F, os));
      set("connected", "x");
      Field on = Remote.class.getDeclaredField("saved");
      on.setAccessible(true);
      Object saved = on.get(remote);
      Field yes = saved.getClass().getDeclaredField("on");
      yes.setAccessible(true);
      yes.set(saved, true);
      Field devices = saved.getClass().getDeclaredField("devices");
      devices.setAccessible(true);
      ((java.util.List<Object>)devices.get(saved)).add(new Remote.Device());
      draw("ask");
      Field looks = Remote.class.getDeclaredField("watches");
      looks.setAccessible(true);
      app.press(60.0F, 90.0F, os);
      check("Back at the top as well, and nobody looks any more", page.get(app).equals("remote") && !(boolean)looks.get(remote));
      page.set(app, "mirror");

      check("Escape goes back to the page it came from", app.back(os) && page.get(app).equals("remote") && !app.landscape() && !app.moving());
      while (((java.util.List<Object>)devices.get(saved)).size() < Remote.MOST) {
         ((java.util.List<Object>)devices.get(saved)).add(new Remote.Device());
      }

      draw("settings");
      System.exit(bad ? 1 : 0);
   }
}
