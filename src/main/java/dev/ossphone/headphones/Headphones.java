package dev.ossphone.headphones;

import dev.ossphone.OssConfig;
import dev.ossphone.mc.Mc;
import dev.ossphone.music.MusicPlayer;
import dev.ossphone.music.NowPlaying;
import dev.ossphone.os.Device;
import dev.ossphone.render.HandPhone;
import dev.ossphone.render.PhoneRenderer;
import java.awt.image.BufferedImage;
import net.minecraft.client.Minecraft;

/** The headphones of this player (see {@link Wearer}): what they listen to, and the window where they are fitted. Render thread. */
public final class Headphones {
   public static final float GRAB = 0.2F;
   public static final float THERE = 0.76F;
   public static final float IN = 1.02F;
   public static final float DONE = 1.6F;
   /** The hand keeps hold of the plug so long after it is in. */
   static final float LET_GO = IN + 0.13F;
   private static final float CARRY = 0.45F;
   /** The phone's own music, paused so long, is over. */
   private static final long OWN_PAUSE = 60_000L;

   private static final Wearer ME = new Wearer();
   private static long ownAt;
   /** Tried out in the window where they are fitted. */
   private static NowPlaying.State tried;
   private static boolean fitting;
   private static boolean away;
   private static Object skin;

   private Headphones() {
   }

   /** This player as one who wears them. */
   public static Wearer me() {
      if (ME.look == null) {
         ME.look = OssConfig.get().headphones();
      }

      return ME;
   }

   public static HeadLook look() {
      return me().look;
   }

   public static void save() {
      OssConfig.get().save();
   }

   public static boolean worn() {
      return look().worn();
   }

   // ------------------------------------------------------------ the window

   public static void fitting(boolean on) {
      fitting = on;
      away = false;
      tried = null;
   }

   public static boolean fitting() {
      return fitting;
   }

   /** In the window: shows the phone put away. */
   public static void away(boolean on) {
      away = on;
   }

   public static boolean away() {
      return away;
   }

   public static void tryOut(NowPlaying.State state) {
      tried = state;
   }

   /** Another kind, or the cord on or off: as if it had always been so. */
   public static void settle() {
      me().settle();
   }

   public static void unplug() {
      ME.unplug();
   }

   // ------------------------------------------------------------ the clock

   /** Client tick. */
   public static void tick(Minecraft mc) {
      if (mc.level == null || mc.player == null) {
         ME.plugged = 0.0F;
         ME.hears(false, false);
         return;
      }

      if (!worn()) {
         return;
      }

      NowPlaying.State now = NowPlaying.get().state();
      MusicPlayer own = MusicPlayer.get();
      long ms = System.currentTimeMillis();
      if (own.playing()) {
         ownAt = ms;
         now = NowPlaying.State.PLAYING;
      } else if (now == NowPlaying.State.OFF && ms - ownAt < OWN_PAUSE && own.current() != null) {
         now = NowPlaying.State.PAUSED;
      }

      now = tried != null ? tried : now;
      ME.hears(now != NowPlaying.State.OFF, now == NowPlaying.State.PLAYING);
      step();
      // Never in the way of what the player does with their hands.
      boolean hands = mc.options.keyAttack.isDown() || mc.options.keyUse.isDown() || mc.player.hurtTime > 0 || Mc.screen() != null;
      if (moving() && !fitting && !PhoneRenderer.state().held() && hands) {
         ME.plugged = ME.wants() ? DONE : 0.0F;
      }

      Device.Skin s = Device.get().skin();
      if (s != null && s != skin) {
         skin = s;
         read(s);
      }
   }

   /** Any number of times a picture. */
   public static void step() {
      boolean own = own();
      me().step(PhoneRenderer.holdingPose() && !away, own ? CARRY : HandPhone.seconds(), own ? 0.7F : 0.88F);
   }

   /** The player looks with their own eyes: the phone just comes up, and nobody waits for a hand they do not see. */
   private static boolean own() {
      return !fitting && Minecraft.getInstance().options.getCameraType().isFirstPerson();
   }

   /** Where the phone is worn, for those who see this player; empty if they never chose. */
   public static String place() {
      HeadLook l = look();
      String at = l.phone.told();
      return l.worn() || !at.equals(new HeadLook.Place().told()) ? at : "";
   }

   /** The phone is out, or comes out for the plug. */
   public static boolean held() {
      return PhoneRenderer.holdingPose() && !away || moving();
   }

   /** All about them, for those who see this player; empty if there are none. */
   public static String told() {
      return worn() ? me().told() : "";
   }

   public static boolean moving() {
      return me().moving();
   }

   public static float plugged() {
      return ME.plugged();
   }

   /** 0 put away, 1 in the hand; evenly. */
   public static float carry() {
      return ME.carry();
   }

   /** How far the hand without the phone put down what it had, to be free for the plug. */
   public static float aside() {
      return ME.aside();
   }

   // ------------------------------------------------------------ the skin

   private static void read(Device.Skin s) {
      BufferedImage i = s.image();
      ME.slim = s.slim();
      int k = Math.max(1, i.getWidth() / 64);
      boolean[] outer = new boolean[128];
      for (int y = 0; y < 8; y++) {
         for (int z = 0; z < 8; z++) {
            outer[y * 8 + z] = (i.getRGB((48 + z) * k, (8 + y) * k) >>> 24) > 25;
            outer[64 + y * 8 + z] = (i.getRGB((39 - z) * k, (8 + y) * k) >>> 24) > 25;
         }
      }

      ME.outer = outer;
   }
}
