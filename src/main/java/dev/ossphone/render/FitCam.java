package dev.ossphone.render;

import dev.ossphone.camera.Lens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** The view while headphones are fitted: goes round the player, who stands to the left of the panel. Render thread. */
public final class FitCam {
   /** The game's camera, as far as it is needed here. */
   public interface Mover {
      void turn(float yaw, float pitch);

      void put(double x, double y, double z);

      /** How far back it can go before a wall. */
      float room(float distance);

      void move(float ahead, float up, float right);
   }

   private static final float VIEW = 30.0F;
   private static final float TAN = (float)Math.tan(Math.toRadians(VIEW * 0.5));
   /** Blocks in one pixel of a player's skin. */
   private static final float PIXEL = 0.9375F / 16.0F;
   private static boolean on;
   private static float side;
   private static float yaw;
   private static float pitch;
   private static float high;
   private static float at;
   private static float wantYaw;
   private static float wantPitch;
   private static float wantHigh;
   private static float wantAt;
   private static final Vector3f AHEAD = new Vector3f(0.0F, 0.0F, 1.0F);
   private static final Vector3f RIGHT = new Vector3f(1.0F, 0.0F, 0.0F);
   private static final Vector3f UP = new Vector3f(0.0F, 1.0F, 0.0F);

   private FitCam() {
   }

   public static void start() {
      on = true;
      Lens.behind(VIEW);
      yaw = wantYaw = 0.5F;
      pitch = wantPitch = 0.08F;
      high = wantHigh = 40.0F;
      at = wantAt = 18.0F;
   }

   public static void stop() {
      on = false;
      Lens.behind(0.0F);
   }

   public static boolean on() {
      return on;
   }

   /** @param side how far to the left of the window's middle the player stands, of half its width */
   public static void frame(double dt, float side) {
      FitCam.side = side;
      float k = 1.0F - (float)Math.exp(-dt * 7.0);
      yaw += (wantYaw - yaw) * k;
      pitch += (wantPitch - pitch) * k;
      high += (wantHigh - high) * k;
      at += (wantAt - at) * k;
   }

   /** yaw: radians to the player's left from the front; high: so many pixels of them are seen, around this height. */
   public static void look(float yaw, float pitch, float high, float at) {
      float turn = (float)Math.PI * 2.0F;
      wantYaw = yaw - Math.round((yaw - FitCam.yaw) / turn) * turn;
      wantPitch = pitch;
      wantHigh = high;
      wantAt = at;
   }

   public static void drag(float x, float y) {
      wantYaw -= x * 0.008F;
      wantPitch = Math.max(-0.35F, Math.min(1.2F, wantPitch + y * 0.006F));
   }

   public static void zoom(float by) {
      wantHigh = Math.max(10.0F, Math.min(56.0F, wantHigh * by));
   }

   /** The camera, in the middle of the game placing it. */
   public static void place(Mover camera, float partial) {
      Minecraft mc = Minecraft.getInstance();
      LocalPlayer p = mc.player;
      if (p == null) {
         return;
      }

      Vec3 feet = p.getPosition(partial);
      float body = Mth.rotLerp(partial, p.yBodyRotO, p.yBodyRot);
      float turn = body - (float)Math.toDegrees(yaw) + 180.0F;
      float down = (float)Math.toDegrees(pitch);
      camera.turn(turn, down);
      camera.put(feet.x, feet.y + at * PIXEL, feet.z);
      float back = high * PIXEL * 0.5F / TAN;
      back = Math.max(0.6F, camera.room(back));
      camera.move(-back, 0.0F, 0.0F);
      camera.move(0.0F, 0.0F, back * TAN * aspect(mc) * side);
      double a = Math.toRadians(turn);
      double b = Math.toRadians(down);
      AHEAD.set((float)(-Math.sin(a) * Math.cos(b)), (float)-Math.sin(b), (float)(Math.cos(a) * Math.cos(b)));
      AHEAD.cross(0.0F, 1.0F, 0.0F, RIGHT).normalize();
      RIGHT.cross(AHEAD, UP).normalize();
   }

   private static float aspect(Minecraft mc) {
      return (float)mc.getWindow().getWidth() / Math.max(1, mc.getWindow().getHeight());
   }

   /** From the eye through a point of the window (-1 to 1, up is 1), in the world. */
   public static Vector3f ray(float x, float y) {
      return new Vector3f(AHEAD).fma(x * TAN * aspect(Minecraft.getInstance()), RIGHT).fma(y * TAN, UP).normalize();
   }
}
