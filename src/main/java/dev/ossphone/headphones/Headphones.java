package dev.ossphone.headphones;

import dev.ossphone.OssConfig;
import dev.ossphone.mc.Mc;
import dev.ossphone.music.MusicPlayer;
import dev.ossphone.music.NowPlaying;
import dev.ossphone.os.Device;
import dev.ossphone.render.PhoneRenderer;
import java.awt.image.BufferedImage;
import net.minecraft.client.Minecraft;

/**
 * The headphones of this player, and where the plug is: one clock runs from 0 (it is in the pocket) to {@link #DONE} (it
 * is in the phone), and back when the music is over. Render thread.
 */
public final class Headphones {
   public static final float GRAB = 0.35F;
   public static final float THERE = 1.0F;
   public static final float IN = 1.35F;
   public static final float DONE = 1.8F;
   private static final float CARRY = 0.45F;
   /** The phone's own music, paused so long, is over. */
   private static final long OWN_PAUSE = 60_000L;

   private static HeadLook look;
   private static float plugged;
   private static float carry;
   private static double clock;
   private static double blinkAt = -9.0;
   private static long last;
   private static NowPlaying.State song = NowPlaying.State.OFF;
   private static long ownAt;
   /** Tried out in the window where they are fitted. */
   private static NowPlaying.State tried;
   private static boolean fitting;
   private static boolean away;
   private static Object skin;
   private static boolean slim;
   private static final boolean[] OUTER = new boolean[128];

   private Headphones() {
   }

   public static HeadLook look() {
      if (look == null) {
         look = OssConfig.get().headphones();
      }

      return look;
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
      plugged = wants() ? DONE : 0.0F;
      blinkAt = clock;
   }

   public static void unplug() {
      plugged = 0.0F;
      blinkAt = clock;
   }

   // ------------------------------------------------------------ the clock

   /** Client tick. */
   public static void tick(Minecraft mc) {
      if (mc.level == null || mc.player == null) {
         plugged = 0.0F;
         song = NowPlaying.State.OFF;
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

      song(tried != null ? tried : now);
      step();
      // Never in the way of what the player does with their hands.
      boolean hands = mc.options.keyAttack.isDown() || mc.options.keyUse.isDown() || mc.player.hurtTime > 0 || Mc.screen() != null;
      if (moving() && !fitting && !PhoneRenderer.state().held() && hands) {
         plugged = wants() ? DONE : 0.0F;
      }

      Device.Skin s = Device.get().skin();
      if (s != null && s != skin) {
         skin = s;
         read(s);
      }
   }

   private static void song(NowPlaying.State now) {
      if (song == NowPlaying.State.OFF && now != NowPlaying.State.OFF) {
         blinkAt = clock;
      }

      song = now;
   }

   /** Any number of times a picture. */
   public static void step() {
      long now = System.nanoTime();
      float dt = Math.min(0.1F, (now - last) / 1.0E9F);
      last = now;
      clock += dt;
      boolean held = held();
      carry = clamp(carry + (held ? dt : -dt) / CARRY);
      if (!look().wired()) {
         plugged = 0.0F;
      } else if (carry >= 1.0F || !moving()) {
         plugged = Math.max(0.0F, Math.min(DONE, plugged + (wants() ? dt : -dt)));
      }
   }

   /** The phone is out, or comes out for the plug. */
   public static boolean held() {
      return PhoneRenderer.holdingPose() && !away || moving();
   }

   private static boolean wants() {
      return look().wired() && song != NowPlaying.State.OFF;
   }

   public static boolean moving() {
      return look().wired() && (wants() ? plugged < DONE : plugged > 0.0F);
   }

   public static boolean playing() {
      return song == NowPlaying.State.PLAYING;
   }

   public static float plugged() {
      return plugged;
   }

   /** 0 put away, 1 in the hand. */
   public static float hold() {
      return smooth(0.0F, 1.0F, carry);
   }

   /** How much the other hand is at the plug, and the phone held over to it. */
   public static float busy() {
      return smooth(0.0F, GRAB, plugged) * (1.0F - smooth(IN, DONE, plugged));
   }

   /** The same as the player sees it: the hand comes from out of the picture. */
   public static float hand() {
      return smooth(GRAB * 0.4F, GRAB, plugged) * (1.0F - smooth(IN, DONE, plugged));
   }

   /** The little push at the end. */
   public static float nudge() {
      return smooth(IN - 0.1F, IN, plugged) * (1.0F - smooth(IN, IN + 0.18F, plugged));
   }

   /** The blue light of those without a cord: quick while they find the phone, then a glimpse now and then. */
   public static boolean lit() {
      double s = clock - blinkAt;
      return !look().wired() && (s < 1.6 ? (int)(s * 6.0) % 2 == 0 : playing() && clock % 3.0 < 0.12);
   }

   public static float smooth(float a, float b, float x) {
      float t = clamp((x - a) / (b - a));
      return t * t * (3.0F - 2.0F * t);
   }

   private static float clamp(float v) {
      return Math.max(0.0F, Math.min(1.0F, v));
   }

   // ------------------------------------------------------------ the skin

   private static void read(Device.Skin s) {
      BufferedImage i = s.image();
      slim = s.slim();
      int k = Math.max(1, i.getWidth() / 64);
      for (int y = 0; y < 8; y++) {
         for (int z = 0; z < 8; z++) {
            OUTER[y * 8 + z] = (i.getRGB((48 + z) * k, (8 + y) * k) >>> 24) > 25;
            OUTER[64 + y * 8 + z] = (i.getRGB((39 - z) * k, (8 + y) * k) >>> 24) > 25;
         }
      }
   }

   public static boolean slim() {
      return slim;
   }

   private static boolean outer(boolean left, int y, int z) {
      return y >= 0 && y < 8 && z >= 0 && z < 8 && OUTER[(left ? 0 : 64) + y * 8 + z];
   }

   /** How far the skin's outer layer stands out where this one sits. */
   public static float lift(boolean left) {
      HeadLook l = look();
      HeadLook.Set s = l.set();
      HeadLook.Ear e = s.ear(left);
      boolean on = false;
      if (l.over()) {
         for (int y = 0; y < 8 && !on; y++) {
            for (int z = 0; z < 8 && !on; z++) {
               float a = Math.max(0.0F, Math.abs(8.0F - e.up - y - 0.5F) - 0.5F) / (HeadShapes.RY * s.size);
               float b = Math.max(0.0F, Math.abs(4.0F - e.front - z - 0.5F) - 0.5F) / (HeadShapes.RZ * s.size);
               on = a * a + b * b < 1.0F && outer(left, y, z);
            }
         }
      } else if (l.clip()) {
         for (int a = 0; a < 12 && !on; a++) {
            for (float d : new float[]{0.0F, 1.1F, 2.1F}) {
               double t = a * Math.PI / 6.0;
               on |= outer(left, (int)Math.floor(8.0F - e.up - d * Math.sin(t) * s.size), (int)Math.floor(4.0F - e.front + d * Math.cos(t) * s.size));
            }
         }
      } else {
         on = outer(left, Math.max(0, Math.min(7, (int)Math.floor(8.0F - e.up))), Math.max(0, Math.min(7, (int)Math.floor(4.0F - e.front))));
      }

      return on ? 0.5F : 0.0F;
   }
}
